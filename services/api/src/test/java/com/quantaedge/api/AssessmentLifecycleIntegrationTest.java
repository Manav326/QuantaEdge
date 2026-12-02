package com.quantaedge.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Exercises the durable assessment-attempt path against the real migrated PostgreSQL schema.
 * Fixtures are transaction-scoped and are rolled back after each test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class AssessmentLifecycleIntegrationTest {
  
  private static final InstitutionTenantContext TEST_TENANT =
      new InstitutionTenantContext(1L, "TEST", "Test Institution");
@Autowired private JdbcTemplate jdbc;
  @Autowired private AssessmentController controller;

  @Test
  void trePublicationGateRequiresBothLanguagesOnlyForBilingualSourceQuestions() {
    String bilingualReady="""
      {
        "question_type":"MCQ",
        "source_exam_cycle":"TRE 1.0",
        "content_language_policy":"BILINGUAL_SOURCE_VARIANTS",
        "question_review_status":"APPROVED",
        "answer_review_status":"APPROVED",
        "answer_payload":{"kind":"OPTION","value":"A"},
        "options":[{"key":"A","label":"Option A"}],
        "explanation":"Option A is correct.",
        "explanation_i18n":{"en":"Option A is correct.","hi":"विकल्प A सही है।"}
      }
      """;
    String missingHindi=bilingualReady.replace(",\"hi\":\"विकल्प A सही है।\"","");
    String nativeLanguageOnly="""
      {
        "question_type":"MCQ",
        "source_exam_cycle":"TRE 1.0",
        "content_language_policy":"NATIVE_SOURCE_ONLY",
        "question_review_status":"APPROVED",
        "answer_review_status":"APPROVED",
        "answer_payload":{"kind":"OPTION","value":"A"},
        "options":[{"key":"A","label":"Option A"}],
        "explanation":"La opción A es correcta.",
        "explanation_i18n":{"es":"La opción A es correcta."}
      }
      """;

    assertEquals(true,jdbc.queryForObject(
        "select assessment_question_snapshot_publish_ready(?::jsonb)",Boolean.class,bilingualReady));
    assertEquals(false,jdbc.queryForObject(
        "select assessment_question_snapshot_publish_ready(?::jsonb)",Boolean.class,missingHindi));
    assertEquals(true,jdbc.queryForObject(
        "select assessment_question_snapshot_publish_ready(?::jsonb)",Boolean.class,nativeLanguageOnly));
  }

  @Test
  void topicTestCannotStartDirectlyUntilTheLessonIsCompleted() {
    Fixture fixture = fixture("IN_PROGRESS");

    ResponseStatusException error = assertThrows(ResponseStatusException.class,
        () -> controller.startOrResumeAttempt(fixture.assessmentId(), fixture.courseId(), "hi", false, fixture.student(), fixture.tenant()));

    assertEquals(409, error.getStatusCode().value());
    assertEquals(0L, jdbc.queryForObject(
        "select count(*) from student_assessment_attempt where assessment_id=? and student_id=?",
        Long.class, fixture.assessmentId(), fixture.studentId()));
  }

  @Test
  @SuppressWarnings("unchecked")
  void completedStudentCanStartSaveArchiveResumeSubmitAndFetchReleasedResult() {
    Fixture fixture = fixture("COMPLETED");

    Map<String,Object> started = controller.startOrResumeAttempt(fixture.assessmentId(), fixture.courseId(), "hi", false, fixture.student(), fixture.tenant());
    long attemptId = ((Number) started.get("attempt_id")).longValue();
    List<Map<String,Object>> activeQuestions=(List<Map<String,Object>>)started.get("questions");
    assertFalse(activeQuestions.getFirst().containsKey("explanation"),
        "Question explanations must remain hidden before result release.");
    long attemptQuestionId = jdbc.queryForObject("""
      select id from student_assessment_attempt_question where attempt_id=?
      """, Long.class, attemptId);
    Map<String,Object> firstQuestion=((List<Map<String,Object>>)started.get("questions")).getFirst();
    List<Map<String,Object>> safeOptions=(List<Map<String,Object>>)firstQuestion.get("options");
    assertEquals("Option A",safeOptions.getFirst().get("label"),
        "Public question options must accept legacy text labels without exposing correctness flags.");

    Map<String,Object> saved = controller.saveAnswer(
        attemptId, attemptQuestionId, fixture.courseId(), Map.of("answer", "B"), fixture.student(), fixture.tenant());
    assertEquals(true, saved.get("saved"));

    // A governance archive removes the old paper from new starts, but must not strand this
    // student's immutable in-progress paper or the answer already autosaved to it.
    jdbc.update("""
      update assessment set status='ARCHIVED',is_current=false,updated_at=now() where id=?
      """, fixture.assessmentId());
    Map<String,Object> catalogue = controller.studentAssessmentCatalog(
        null, fixture.courseId(), "hi", 24, 0, fixture.student(), fixture.tenant());
    List<Map<String,Object>> visible = (List<Map<String,Object>>) catalogue.get("items");
    assertTrue(visible.stream().anyMatch(row ->
        ((Number) row.get("assessment_id")).longValue() == fixture.assessmentId()));

    Map<String,Object> resumed = controller.startOrResumeAttempt(fixture.assessmentId(), fixture.courseId(), "hi", false, fixture.student(), fixture.tenant());
    assertEquals(attemptId, ((Number) resumed.get("attempt_id")).longValue());
    assertEquals("IN_PROGRESS", resumed.get("status"));

    Map<String,Object> submitted = controller.submitAttempt(attemptId, fixture.courseId(), Map.of(), fixture.student(), fixture.tenant());
    assertEquals("RELEASED", submitted.get("status"));
    assertEquals(true, submitted.get("resultReleased"));
    List<Map<String,Object>> releasedQuestions=(List<Map<String,Object>>)submitted.get("questions");
    assertEquals("The keyed answer is B.", releasedQuestions.getFirst().get("explanation"),
        "Question explanations should be returned for the released answer-review flow.");

    Map<String,Object> savedAnswer = jdbc.queryForMap("""
      select ans.answer_status,ans.is_correct,ans.awarded_marks
      from student_assessment_answer ans
      join student_assessment_attempt_question aq on aq.id=ans.attempt_question_id
      where aq.attempt_id=?
      """, attemptId);
    assertEquals("AUTO_GRADED", savedAnswer.get("answer_status"));
    assertEquals(true, savedAnswer.get("is_correct"));
    assertEquals(0, new BigDecimal(savedAnswer.get("awarded_marks").toString()).compareTo(BigDecimal.ONE));

    List<Map<String,Object>> afterSubmit = (List<Map<String,Object>>) controller
        .studentAssessmentCatalog(null, fixture.courseId(), "hi", 24, 0, fixture.student(), fixture.tenant()).get("items");
    assertFalse(afterSubmit.stream().anyMatch(row ->
        ((Number) row.get("assessment_id")).longValue() == fixture.assessmentId()),
        "An archived test must no longer appear as an actionable test after its attempt is submitted.");

    Map<String,Object> results = controller.studentResults("hi", fixture.courseId(), 25, 0, fixture.student(), fixture.tenant());
    List<Map<String,Object>> resultItems = (List<Map<String,Object>>) results.get("items");
    assertEquals(1, resultItems.size());
    assertEquals(fixture.assessmentId(),
        ((Number) resultItems.getFirst().get("assessment_id")).longValue());
    assertEquals("RELEASED", resultItems.getFirst().get("status"));
    assertEquals(0, new BigDecimal(resultItems.getFirst().get("best_score").toString()).compareTo(new BigDecimal("1.00")));
  }

  @Test
  @SuppressWarnings("unchecked")
  void explicitlyEnabledOfflineAttemptStoresNoAnswerKeyAndCanSyncAfterItsTimerWithinGrace() {
    Fixture fixture=fixture("COMPLETED",true);

    Map<String,Object> started=controller.startOrResumeAttempt(fixture.assessmentId(),fixture.courseId(),"hi",true,fixture.student(), fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    String packageToken=String.valueOf(started.get("offlinePackageToken"));
    assertFalse(packageToken.isBlank());
    assertEquals(true,started.get("offlineMode"));
    Map<String,Object> firstQuestion=((List<Map<String,Object>>)started.get("questions")).getFirst();
    assertFalse(firstQuestion.containsKey("answerKey"));
    assertFalse(firstQuestion.containsKey("correctAnswer"));
    assertEquals("OPTION",firstQuestion.get("response_mode"));
    jdbc.update("update student_assessment_attempt set deadline_at=now()-interval '1 hour' where id=?",attemptId);
    long attemptQuestionId=((Number)firstQuestion.get("attemptQuestionId")).longValue();
    Map<String,Object> saved=controller.saveAnswer(attemptId,attemptQuestionId,fixture.courseId(),
        Map.of("answer","B","offlinePackageToken",packageToken),fixture.student(), fixture.tenant());
    assertEquals(true,saved.get("saved"));
    Map<String,Object> submitted=controller.submitAttempt(attemptId,fixture.courseId(),
        Map.of("offlinePackageToken",packageToken),fixture.student(), fixture.tenant());
    assertEquals("RELEASED",submitted.get("status"));
    assertEquals(true,submitted.get("resultReleased"));
  }

  @Test
  @SuppressWarnings("unchecked")
  void courseAnalyticsUsesReleasedAttemptsAndExecutesAgainstTheMigratedSchema() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    long attemptQuestionId=jdbc.queryForObject("""
      select id from student_assessment_attempt_question where attempt_id=?
      """,Long.class,attemptId);
    controller.saveAnswer(attemptId,attemptQuestionId,fixture.courseId(),
        Map.of("answer","B"),fixture.student(),fixture.tenant());
    Map<String,Object> submitted=controller.submitAttempt(attemptId,fixture.courseId(),
        Map.of(),fixture.student(),fixture.tenant());
    assertEquals("RELEASED",submitted.get("status"));

    Long analyticsStaffId=jdbc.queryForObject("""
      insert into staff_account(public_id,mobile_e164,display_name,role,active)
      values(gen_random_uuid(),null,'Assessment analytics reviewer','ADMIN',true)
      returning id
      """,Long.class);
    jdbc.update("""
      insert into staff_permission_grant(staff_id,workspace_key,permission_key)
      values(?,'EDUCATION_ADMIN','CONTENT_VIEW')
      on conflict(staff_id,workspace_key,permission_key) do nothing
      """,analyticsStaffId);
    AuthContext reviewer=new AuthContext(null,null,analyticsStaffId,"ADMIN","Assessment analytics reviewer","EDUCATION_ADMIN");
    Map<String,Object> analytics=controller.courseAssessmentAnalytics(
        fixture.courseId(),null,reviewer,fixture.tenant());
    Map<String,Object> summary=(Map<String,Object>)analytics.get("summary");
    assertEquals(1L,((Number)summary.get("assessment_count")).longValue());
    assertEquals(1L,((Number)summary.get("attempt_count")).longValue());
    assertEquals(1L,((Number)summary.get("released_attempt_count")).longValue());
    assertEquals(1L,((Number)summary.get("learner_count")).longValue());
    assertTrue(new BigDecimal(String.valueOf(summary.get("average_released_score_percent")))
        .compareTo(new BigDecimal("100"))==0);
    assertEquals("RELEASED_ATTEMPTS_ONLY",
        ((Map<String,Object>)analytics.get("dataPolicy")).get("scoreAnalyticsStatus"));
    assertFalse(analytics.containsKey("student_id"));
    List<Map<String,Object>> questions=(List<Map<String,Object>>)analytics.get("questionPerformance");
    assertEquals(1,questions.size());
    assertEquals(1L,((Number)questions.getFirst().get("exposures")).longValue());
    assertEquals("Which option is correct?",questions.getFirst().get("prompt"));
    List<Map<String,Object>> selections=(List<Map<String,Object>>)analytics.get("optionSelections");
    assertTrue(selections.stream().anyMatch(row -> "B".equals(String.valueOf(row.get("selected_value")))));
  }


  @Test
  @SuppressWarnings("unchecked")
  void releasedIncorrectQuestionsCanBeRetriedWithoutChangingTheOfficialScore() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    ResponseStatusException beforeRelease=assertThrows(ResponseStatusException.class,
        ()->controller.studentIncorrectPracticeProgress(
            attemptId,fixture.courseId(),fixture.student(),fixture.tenant()));
    assertEquals(409,beforeRelease.getStatusCode().value(),
        "Incorrect-question practice must remain locked before result release.");
    List<Map<String,Object>> startedQuestions=(List<Map<String,Object>>)started.get("questions");
    long questionId=((Number)startedQuestions.getFirst().get("attemptQuestionId")).longValue();

    controller.saveAnswer(attemptId,questionId,fixture.courseId(),Map.of("answer","A"),
        fixture.student(),fixture.tenant());
    Map<String,Object> released=controller.submitAttempt(attemptId,fixture.courseId(),Map.of(),
        fixture.student(),fixture.tenant());
    assertEquals("RELEASED",released.get("status"));
    assertEquals(false,((List<Map<String,Object>>)released.get("questions")).getFirst().get("isCorrect"));
    assertEquals("Algorithms",((List<Map<String,Object>>)released.get("questions")).getFirst().get("topic"));
    assertEquals(List.of("Sorting"),((List<Map<String,Object>>)released.get("questions")).getFirst().get("subtopic_tags"));
    List<Map<String,Object>> releasedQuestions=(List<Map<String,Object>>)released.get("questions");
    Map<String,Object> officialQuestion=releasedQuestions.getFirst();
    Object officialAnswer=officialQuestion.get("answer");
    Object officialCorrectness=officialQuestion.get("isCorrect");
    Object officialAwardedMarks=officialQuestion.get("awardedMarks");
    Object officialPenaltyMarks=officialQuestion.get("penaltyMarks");
    Object officialScore=released.get("final_score");
    Object officialPenaltyScore=released.get("penalty_score");

    Long otherStudentId=jdbc.queryForObject("""
      insert into student(public_id,display_name,class_code,board,language,environment,active)
      values(?,?,?,'E2E Bihar Board','hi','PRODUCTION',true) returning id
      """,Long.class,UUID.randomUUID(),"Other assessment learner",
      jdbc.queryForObject("select class_code from student where id=?",String.class,fixture.studentId()));
    Long institutionId=fixture.tenant().institutionId();
    jdbc.update("""
      insert into institution_membership(
        institution_id,student_id,join_code_id,status,joined_at,left_at,created_at,updated_at)
      values(?,?,null,'ACTIVE',now(),null,now(),now())
      """,institutionId,otherStudentId);
    jdbc.update("""
      insert into student_program_enrollment(
        student_id,program_id,institution_id,status,enrolled_at,created_at,updated_at)
      values(?,?,?,'ACTIVE',now(),now(),now())
      """,otherStudentId,fixture.courseId(),institutionId);
    AuthContext otherStudent=new AuthContext(null,otherStudentId,"STUDENT","Other assessment learner");
    ResponseStatusException otherRead=assertThrows(ResponseStatusException.class,
        ()->controller.studentIncorrectPracticeProgress(
            attemptId,fixture.courseId(),otherStudent,fixture.tenant()));
    assertEquals(404,otherRead.getStatusCode().value(),
        "A different learner must not be able to inspect another learner's incorrect questions.");
    ResponseStatusException otherRetry=assertThrows(ResponseStatusException.class,
        ()->controller.submitIncorrectPracticeAnswer(attemptId,fixture.courseId(),
            Map.of("attemptQuestionId",questionId,"answer","B"),otherStudent,fixture.tenant()));
    assertEquals(404,otherRetry.getStatusCode().value(),
        "A different learner must not be able to submit retries against another learner's attempt.");

    Map<String,Object> progress=controller.studentIncorrectPracticeProgress(
        attemptId,fixture.courseId(),fixture.student(),fixture.tenant());
    List<Map<String,Object>> incorrect=(List<Map<String,Object>>)progress.get("items");
    assertEquals(1,incorrect.size());
    assertEquals(true,incorrect.getFirst().get("practiceable"));
    assertEquals(0L,((Number)incorrect.getFirst().get("practice_count")).longValue());

    Map<String,Object> retry=controller.submitIncorrectPracticeAnswer(attemptId,fixture.courseId(),
        Map.of("attemptQuestionId",questionId,"answer","B"),fixture.student(),fixture.tenant());
    assertEquals(true,retry.get("last_correct"));
    assertEquals(1L,((Number)retry.get("practice_count")).longValue());
    assertEquals(true,retry.get("ever_correct"));

    Map<String,Object> refreshed=controller.studentIncorrectPracticeProgress(
        attemptId,fixture.courseId(),fixture.student(),fixture.tenant());
    List<Map<String,Object>> updated=(List<Map<String,Object>>)refreshed.get("items");
    assertEquals(true,updated.getFirst().get("last_correct"));
    assertEquals(true,updated.getFirst().get("ever_correct"));
    assertEquals(1L,((Number)updated.getFirst().get("practice_count")).longValue());

    Map<String,Object> officialAfterPractice=controller.studentAttempt(
        attemptId,fixture.courseId(),fixture.student(),fixture.tenant());
    assertEquals(officialScore,officialAfterPractice.get("final_score"),
        "Practice answers must never change the released score.");
    assertEquals(officialPenaltyScore,officialAfterPractice.get("penalty_score"),
        "Practice answers must never change official negative-marking penalties.");
    List<Map<String,Object>> officialQuestionsAfterPractice=
        (List<Map<String,Object>>)officialAfterPractice.get("questions");
    Map<String,Object> officialQuestionAfterPractice=officialQuestionsAfterPractice.getFirst();
    assertEquals(officialAnswer,officialQuestionAfterPractice.get("answer"),
        "Retry answers must be stored outside the submitted paper.");
    assertEquals(officialCorrectness,officialQuestionAfterPractice.get("isCorrect"));
    assertEquals(officialAwardedMarks,officialQuestionAfterPractice.get("awardedMarks"));
    assertEquals(officialPenaltyMarks,officialQuestionAfterPractice.get("penaltyMarks"));
    assertEquals(1L,jdbc.queryForObject("""
      select count(*) from student_assessment_question_practice_attempt where source_attempt_id=?
      """,Long.class,attemptId));
  }


  @Test
  @SuppressWarnings("unchecked")
  void subjectlessAssessmentCourseCanOpenReleasedResultsAndIncorrectPractice() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    long questionId=((Number)((List<Map<String,Object>>)started.get("questions")).getFirst()
        .get("attemptQuestionId")).longValue();
    controller.saveAnswer(attemptId,questionId,fixture.courseId(),Map.of("answer","A"),
        fixture.student(),fixture.tenant());
    Map<String,Object> released=controller.submitAttempt(attemptId,fixture.courseId(),Map.of(),
        fixture.student(),fixture.tenant());
    assertEquals("RELEASED",released.get("status"));
    assertEquals(false,((List<Map<String,Object>>)released.get("questions")).getFirst().get("isCorrect"));

    Map<String,Object> resultPage=controller.studentResults(
        "hi",fixture.courseId(),null,25,0,fixture.student(),fixture.tenant());
    assertEquals(1L,((Number)resultPage.get("total")).longValue(),
        "Subjectless assessment-only courses must be counted in student result pagination.");
    List<Map<String,Object>> resultItems=(List<Map<String,Object>>)resultPage.get("items");
    assertEquals(1,resultItems.size());

    Map<String,Object> reopened=controller.studentAttempt(
        attemptId,fixture.courseId(),fixture.student(),fixture.tenant());
    assertEquals("RELEASED",reopened.get("status"));
    assertEquals("Algorithms",((List<Map<String,Object>>)reopened.get("questions")).getFirst().get("topic"));
    Map<String,Object> retry=controller.submitIncorrectPracticeAnswer(attemptId,fixture.courseId(),
        Map.of("attemptQuestionId",questionId,"answer","B"),fixture.student(),fixture.tenant());
    assertEquals(true,retry.get("last_correct"));
    assertEquals(0,new BigDecimal(String.valueOf(reopened.get("final_score"))).compareTo(BigDecimal.ZERO));
  }

  @Test
  @SuppressWarnings("unchecked")
  void bpscTreMockScoresOneThirdAndKeepsLanguageAndMeritResultsSeparate() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    Map<String,Object> catalog=controller.studentAssessmentCatalog(
        null,fixture.courseId(),"hi",24,0,fixture.student(),fixture.tenant());
    @SuppressWarnings("unchecked")
    List<Map<String,Object>> catalogItems=(List<Map<String,Object>>)catalog.get("items");
    Map<String,Object> catalogTest=catalogItems.stream()
        .filter(item->((Number)item.get("assessment_id")).longValue()==fixture.assessmentId())
        .findFirst().orElseThrow();
    assertEquals("BPSC_TRE_4_2026",catalogTest.get("scoring_policy_code"),
        "The learner must receive exam-specific instructions before starting the timed attempt.");
    assertEquals(150,((Number)catalogTest.get("duration_minutes")).intValue());
    assertEquals(150,((Number)catalogTest.get("question_count")).intValue());
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    List<Map<String,Object>> questions=(List<Map<String,Object>>)started.get("questions");
    assertEquals(150,questions.size(),"The fixture must reproduce the notification's complete 150-question paper.");
    assertEquals("BPSC_TRE_4_2026",started.get("scoring_policy_code"));
    assertTrue(questions.stream().allMatch(q->!q.containsKey("correctAnswer")&&!q.containsKey("answerKey")&&!q.containsKey("explanation")),
        "The correct answer and explanation must not leak during an active mock.");
    assertTrue(questions.stream().allMatch(q->((List<Map<String,Object>>)q.get("options")).stream()
        .noneMatch(option->option.containsKey("is_correct"))),
        "Option correctness must be hidden while the mock is active.");
    assertTrue(((List<Map<String,Object>>)questions.getFirst().get("options")).stream()
        .anyMatch(option->"E".equals(option.get("key"))),
        "BPSC's explicit Not Attempted response must be visible as option E.");
    assertEquals(9000,jdbc.queryForObject("""
        select extract(epoch from (deadline_at-started_at))::integer
        from student_assessment_attempt where id=?
        """,Integer.class,attemptId),"The stored timer must be 150 minutes.");
    Map<String,Object> resumed=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    assertEquals(attemptId,((Number)resumed.get("attempt_id")).longValue(),
        "Resume must continue the same immutable attempt.");
    assertEquals("BPSC_TRE_4_2026",resumed.get("scoring_policy_code"));

    // The scoring policy is copied into the attempt snapshot at start; subsequent attempt reads use that frozen copy.
    assertEquals("BPSC_TRE_4_2026",jdbc.queryForObject(
        "select assessment_snapshot->>'scoringPolicyCode' from student_assessment_attempt where id=?",
        String.class,attemptId));

    List<Map<String,Object>> answers=new java.util.ArrayList<>();
    for(Map<String,Object> question:questions) {
      int number=((Number)question.get("id")).intValue();
      String response;
      if(number<=10) response="A";                   // 10 correct language answers
      else if(number<=12) response="B";              // two wrong language answers: -2/3
      else if(number==13) response="";                // one blank language answer: -1/3
      else if(number<=30) response="E";              // 17 deliberate skips: no penalty
      else if(number<=33) response="B";              // three wrong GS answers: -1
      else if(number==71) response="";                // one blank CS answer: -1/3
      else if(number==72) response="E";              // one deliberate CS skip: no penalty
      else response="A";
      answers.add(Map.of("attemptQuestionId",question.get("attemptQuestionId"),"answer",response));
    }
    Map<String,Object> saved=controller.saveAnswers(attemptId,fixture.courseId(),
        Map.of("answers",answers),fixture.student(),fixture.tenant());
    assertEquals(150,saved.get("savedCount"));

    Map<String,Object> result=controller.submitAttempt(attemptId,fixture.courseId(),Map.of(),
        fixture.student(),fixture.tenant());
    assertEquals("RELEASED",result.get("status"));
    assertEquals(new BigDecimal("113.67"),new BigDecimal(String.valueOf(result.get("final_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("1.33"),new BigDecimal(String.valueOf(result.get("penalty_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("1.333333333333"),
        jdbc.queryForObject("select penalty_score from student_assessment_attempt where id=?",BigDecimal.class,attemptId)
            .setScale(12,java.math.RoundingMode.HALF_UP),
        "The aggregate penalty must retain one-third precision in PostgreSQL; only the UI rounds it.");
    assertEquals(new BigDecimal("120.00"),new BigDecimal(String.valueOf(result.get("merit_max_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("113.67"),new BigDecimal(String.valueOf(result.get("merit_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(true,result.get("language_qualifies"),
        "Exactly 9 net marks out of 30 must satisfy the inclusive 30% language threshold.");
    assertEquals(new BigDecimal("9.00"),new BigDecimal(String.valueOf(result.get("language_qualifying_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("9"),new BigDecimal(String.valueOf(result.get("language_minimum_score"))));
    assertEquals("BPSC_TRE_4_2026",result.get("scoring_policy_code"));
    assertFalse(result.containsKey("category_passed"),
        "The service must not infer a candidate's category or declare a category result without that verified profile.");

    Map<String,Object> history=controller.studentResults("hi",fixture.courseId(),25,0,
        fixture.student(),fixture.tenant());
    Map<String,Object> historyItem=((List<Map<String,Object>>)history.get("items")).getFirst();
    assertEquals(0,new BigDecimal(String.valueOf(historyItem.get("max_score"))).compareTo(new BigDecimal("120")),
        "The result history must use the 120-mark merit denominator, not the 150-mark paper total.");
    assertEquals("BPSC_TRE_4_2026",historyItem.get("scoring_policy_code"));
    List<Map<String,Object>> historyAttempts=(List<Map<String,Object>>)historyItem.get("attempts");
    assertEquals(0,new BigDecimal(String.valueOf(historyAttempts.getFirst().get("max_score"))).compareTo(new BigDecimal("120")));

    List<Map<String,Object>> scored=(List<Map<String,Object>>)result.get("section_results");
    Map<String,Object> gs=scored.stream().filter(s->"GENERAL_STUDIES".equals(s.get("section_code"))).findFirst().orElseThrow();
    Map<String,Object> cs=scored.stream().filter(s->"COMPUTER_SCIENCE".equals(s.get("section_code"))).findFirst().orElseThrow();
    assertEquals(new BigDecimal("36.00"),new BigDecimal(String.valueOf(gs.get("net_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(3,((Number)gs.get("incorrect_count")).intValue());
    assertEquals(new BigDecimal("77.67"),new BigDecimal(String.valueOf(cs.get("net_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    Map<String,Object> language=((List<Map<String,Object>>)result.get("qualifying_sections")).getFirst();
    assertEquals(new BigDecimal("9.00"),new BigDecimal(String.valueOf(language.get("net_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(2,((Number)language.get("incorrect_count")).intValue());
    assertEquals(1,((Number)language.get("blank_count")).intValue());
    assertEquals(17,((Number)language.get("not_attempted_count")).intValue());
    assertEquals(1,((Number)cs.get("blank_count")).intValue());
    assertEquals(1,((Number)cs.get("not_attempted_count")).intValue());
    assertEquals(1,((Number)cs.get("unanswered_count")).intValue());

    List<Map<String,Object>> reviewQuestions=(List<Map<String,Object>>)result.get("questions");
    Map<String,Object> explicitSkip=reviewQuestions.stream()
        .filter(q->"E".equals(q.get("answer"))).findFirst().orElseThrow();
    assertEquals(true,explicitSkip.get("isNotAttempted"));
    assertEquals(false,explicitSkip.get("isBlank"));
    assertEquals(new BigDecimal("0.000000000000"),
        new BigDecimal(String.valueOf(explicitSkip.get("penaltyMarks"))));
  }

  @Test
  @SuppressWarnings("unchecked")
  void bpscTreAllBlankResponsesApplyNegativeMarksAndPersistANegativeNetResult() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    List<Map<String,Object>> questions=(List<Map<String,Object>>)started.get("questions");
    List<Map<String,Object>> answers=new java.util.ArrayList<>();
    for(Map<String,Object> question:questions) {
      answers.add(Map.of("attemptQuestionId",question.get("attemptQuestionId"),"answer",""));
    }
    controller.saveAnswers(attemptId,fixture.courseId(),Map.of("answers",answers),fixture.student(),fixture.tenant());

    Map<String,Object> result=controller.submitAttempt(attemptId,fixture.courseId(),Map.of(),
        fixture.student(),fixture.tenant());
    assertEquals("RELEASED",result.get("status"));
    assertEquals(new BigDecimal("-40.00"),
        new BigDecimal(String.valueOf(result.get("final_score"))).setScale(2,java.math.RoundingMode.HALF_UP),
        "A 120-mark merit paper left entirely blank must score -40, not be floored at zero.");
    assertEquals(new BigDecimal("40.00"),
        new BigDecimal(String.valueOf(result.get("penalty_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("-10.00"),
        new BigDecimal(String.valueOf(result.get("language_qualifying_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(false,result.get("language_qualifies"));
    assertEquals(new BigDecimal("-40.00"),jdbc.queryForObject(
        "select final_score from student_assessment_attempt where id=?",BigDecimal.class,attemptId)
        .setScale(2,java.math.RoundingMode.HALF_UP),
        "The database must store, reload and return a negative BPSC score.");
  }

  @Test
  @SuppressWarnings("unchecked")
  void bpscTreAllIncorrectAndAllExplicitEAttemptsPersistDistinctNegativeAndZeroResults() {
    Fixture allWrongFixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    Map<String,Object> wrongStarted=controller.startOrResumeAttempt(
        allWrongFixture.assessmentId(),allWrongFixture.courseId(),"en",false,
        allWrongFixture.student(),allWrongFixture.tenant());
    long wrongAttemptId=((Number)wrongStarted.get("attempt_id")).longValue();
    List<Map<String,Object>> wrongQuestions=(List<Map<String,Object>>)wrongStarted.get("questions");
    List<Map<String,Object>> wrongAnswers=new java.util.ArrayList<>();
    for(Map<String,Object> question:wrongQuestions) {
      wrongAnswers.add(Map.of("attemptQuestionId",question.get("attemptQuestionId"),"answer","B"));
    }
    controller.saveAnswers(wrongAttemptId,allWrongFixture.courseId(),
        Map.of("answers",wrongAnswers),allWrongFixture.student(),allWrongFixture.tenant());
    Map<String,Object> allWrong=controller.submitAttempt(wrongAttemptId,allWrongFixture.courseId(),
        Map.of(),allWrongFixture.student(),allWrongFixture.tenant());
    assertEquals(new BigDecimal("-40.00"),
        new BigDecimal(String.valueOf(allWrong.get("merit_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("-10.00"),
        new BigDecimal(String.valueOf(allWrong.get("language_qualifying_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("-40.00"),jdbc.queryForObject(
        "select final_score from student_assessment_attempt where id=?",BigDecimal.class,wrongAttemptId)
        .setScale(2,java.math.RoundingMode.HALF_UP),
        "An all-wrong attempt must retain its negative merit score in PostgreSQL.");

    Fixture allSkipFixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    Map<String,Object> skipStarted=controller.startOrResumeAttempt(
        allSkipFixture.assessmentId(),allSkipFixture.courseId(),"en",false,
        allSkipFixture.student(),allSkipFixture.tenant());
    long skipAttemptId=((Number)skipStarted.get("attempt_id")).longValue();
    List<Map<String,Object>> skipQuestions=(List<Map<String,Object>>)skipStarted.get("questions");
    List<Map<String,Object>> skipAnswers=new java.util.ArrayList<>();
    for(Map<String,Object> question:skipQuestions) {
      skipAnswers.add(Map.of("attemptQuestionId",question.get("attemptQuestionId"),"answer","E"));
    }
    controller.saveAnswers(skipAttemptId,allSkipFixture.courseId(),
        Map.of("answers",skipAnswers),allSkipFixture.student(),allSkipFixture.tenant());
    Map<String,Object> allSkipped=controller.submitAttempt(skipAttemptId,allSkipFixture.courseId(),
        Map.of(),allSkipFixture.student(),allSkipFixture.tenant());
    assertEquals(new BigDecimal("0.00"),
        new BigDecimal(String.valueOf(allSkipped.get("merit_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("0.00"),
        new BigDecimal(String.valueOf(allSkipped.get("language_qualifying_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("0.00"),
        new BigDecimal(String.valueOf(allSkipped.get("penalty_score"))).setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(150,jdbc.queryForObject("""
        select count(*) from student_assessment_answer ans
        join student_assessment_attempt_question aq on aq.id=ans.attempt_question_id
        where aq.attempt_id=?
        """,Integer.class,skipAttemptId),
        "All 150 deliberate E responses must persist against their attempt questions.");
    List<Map<String,Object>> releasedSkipQuestions=(List<Map<String,Object>>)allSkipped.get("questions");
    assertEquals(150,releasedSkipQuestions.size());
    assertTrue(releasedSkipQuestions.stream().allMatch(q ->
        "E".equals(q.get("answer")) && Boolean.TRUE.equals(q.get("isNotAttempted"))
            && Boolean.FALSE.equals(q.get("isBlank"))),
        "Every deliberate E must remain distinguishable from a blank response after release.");
  }

  @Test
  @SuppressWarnings("unchecked")
  void institutionContentEditorValidatesReviewsAndReimportsARealDatabaseDraftIdempotently() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT");
    setCourseReleaseDraft(fixture);
    Long editorId=staffWithEducationPermissions(
        "Assessment package CI editor","CONTENT_AUTHOR","CONTENT_CREATE","CONTENT_EDIT");
    AuthContext editor=new AuthContext(
        null,null,editorId,"CONTENT_AUTHOR","Assessment package CI editor","EDUCATION_ADMIN");
    Map<String,Object> body=portableAssessmentBody(fixture.courseId(),"ci-real-db-assessment-01");

    Map<String,Object> validation=controller.validatePortableAssessmentPackage(
        body,editor,fixture.tenant());
    assertEquals(true,validation.get("valid"));
    assertEquals("DRAFT",validation.get("willCreateAs"));
    assertEquals(false,validation.get("publishesAutomatically"));
    assertEquals(0L,jdbc.queryForObject("""
      select count(*) from course_assessment_pack
      where course_id=? and pack_code='ci-real-db-assessment-01'
      """,Long.class,fixture.courseId()),
      "Validation must be read-only against the real PostgreSQL database.");

    Map<String,Object> imported=controller.importPortableAssessmentPackage(
        body,editor,fixture.tenant());
    assertEquals(true,imported.get("imported"));
    assertEquals(false,imported.get("idempotent"));
    long assessmentId=((Number)imported.get("assessment_id")).longValue();
    long packId=((Number)imported.get("packId")).longValue();
    assertEquals("DRAFT",imported.get("status"));
    assertEquals("DRAFT",jdbc.queryForObject(
        "select status from assessment where id=?",String.class,assessmentId));
    assertEquals("DRAFT",jdbc.queryForObject(
        "select status from course_assessment_pack where id=?",String.class,packId));
    assertEquals(1L,jdbc.queryForObject(
        "select count(*) from assessment_question where assessment_id=?",Long.class,assessmentId));
    assertEquals("PENDING_HUMAN_REVIEW",jdbc.queryForObject("""
      select question_snapshot->>'question_review_status'
      from assessment_question where assessment_id=? and sequence_no=1
      """,String.class,assessmentId));
    assertEquals("PENDING_HUMAN_REVIEW",jdbc.queryForObject("""
      select question_snapshot->>'answer_review_status'
      from assessment_question where assessment_id=? and sequence_no=1
      """,String.class,assessmentId),
      "The answer-key review state must be explicit, not merely inferred from question review.");

    Long reviewerId=staffWithEducationPermissions(
        "Assessment CI subject expert","CONTENT_AUTHOR","CONTENT_REVIEW");
    AuthContext subjectExpert=new AuthContext(
        null,null,reviewerId,"CONTENT_AUTHOR","Assessment CI subject expert","EDUCATION_ADMIN");
    controller.reviewImportedPackageQuestion(assessmentId,1,fixture.courseId(),Map.of(
        "reviewStatus","APPROVED",
        "answerPayload",Map.of("kind","OPTION","value","A"),
        "explanation","Option A is correct because it satisfies the stated condition.",
        "reviewerNote","Verified the imported source question and answer against the source."
    ),subjectExpert,fixture.tenant());
    assertEquals("APPROVED",jdbc.queryForObject("""
      select question_snapshot->>'question_review_status'
      from assessment_question where assessment_id=? and sequence_no=1
      """,String.class,assessmentId));
    assertEquals("APPROVED",jdbc.queryForObject("""
      select question_snapshot->>'answer_review_status'
      from assessment_question where assessment_id=? and sequence_no=1
      """,String.class,assessmentId));

    Map<String,Object> repeated=controller.importPortableAssessmentPackage(
        body,editor,fixture.tenant());
    assertEquals(true,repeated.get("idempotent"));
    assertEquals(assessmentId,((Number)repeated.get("assessment_id")).longValue());
    assertEquals(packId,((Number)repeated.get("packId")).longValue());
    assertEquals(1L,jdbc.queryForObject("""
      select count(*) from assessment where course_id=? and source_package_id='ci-real-db-assessment-01'
      """,Long.class,fixture.courseId()));
    assertEquals(1L,jdbc.queryForObject("""
      select count(*) from assessment_question where assessment_id=?
      """,Long.class,assessmentId));
    assertEquals("APPROVED",jdbc.queryForObject("""
      select question_snapshot->>'question_review_status'
      from assessment_question where assessment_id=? and sequence_no=1
      """,String.class,assessmentId),
      "An idempotent re-import must not overwrite a subject expert's review decision.");

    List<Map<String,Object>> catalogue=(List<Map<String,Object>>)controller.studentAssessmentCatalog(
        null,fixture.courseId(),"en",24,0,fixture.student(),fixture.tenant()).get("items");
    assertFalse(catalogue.stream().anyMatch(row ->
        ((Number)row.get("assessment_id")).longValue()==assessmentId),
        "A reviewed but unpublished assessment must remain hidden from learners.");
    ResponseStatusException unavailable=assertThrows(ResponseStatusException.class,
        ()->controller.startOrResumeAttempt(
            assessmentId,fixture.courseId(),"en",false,fixture.student(),fixture.tenant()));
    assertEquals(404,unavailable.getStatusCode().value());
  }

  @Test
  void staffWithOnlyContentCreateCannotImportAnAssessmentPackage() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT");
    setCourseReleaseDraft(fixture);
    Long createOnlyId=staffWithEducationPermissions(
        "Create-only assessment editor","CONTENT_AUTHOR","CONTENT_CREATE");
    AuthContext createOnly=new AuthContext(
        null,null,createOnlyId,"CONTENT_AUTHOR","Create-only editor","EDUCATION_ADMIN");

    assertThrows(SecurityException.class,
        ()->controller.importPortableAssessmentPackage(
            portableAssessmentBody(fixture.courseId(),"ci-create-only-must-not-import"),
            createOnly,fixture.tenant()),
        "Import requires CONTENT_EDIT as well as CONTENT_CREATE.");
    assertEquals(0L,jdbc.queryForObject("""
      select count(*) from course_assessment_pack
      where course_id=? and pack_code='ci-create-only-must-not-import'
      """,Long.class,fixture.courseId()),
      "A failed permission check must not write a test pack.");
  }

  @Test
  void subjectExpertCannotApproveAnAnswerKeyThatReferencesNoAuthoredOption() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT");
    setCourseReleaseDraft(fixture);
    Long editorId=staffWithEducationPermissions(
        "Assessment CI package editor","CONTENT_AUTHOR","CONTENT_CREATE","CONTENT_EDIT");
    AuthContext editor=new AuthContext(
        null,null,editorId,"CONTENT_AUTHOR","Assessment CI package editor","EDUCATION_ADMIN");
    Map<String,Object> imported=controller.importPortableAssessmentPackage(
        portableAssessmentBody(fixture.courseId(),"ci-invalid-key-review"),editor,fixture.tenant());
    long assessmentId=((Number)imported.get("assessment_id")).longValue();
    Long reviewerId=staffWithEducationPermissions(
        "Assessment CI subject expert","CONTENT_AUTHOR","CONTENT_REVIEW");
    AuthContext reviewer=new AuthContext(
        null,null,reviewerId,"CONTENT_AUTHOR","Assessment CI subject expert","EDUCATION_ADMIN");

    ResponseStatusException invalidKey=assertThrows(ResponseStatusException.class,
        ()->controller.reviewImportedPackageQuestion(assessmentId,1,fixture.courseId(),Map.of(
            "reviewStatus","APPROVED",
            "answerPayload",Map.of("kind","OPTION","value","Z"),
            "explanation","The proposed answer must match one of the actual options.",
            "reviewerNote","The answer key does not match an authored option."
        ),reviewer,fixture.tenant()));
    assertEquals(400,invalidKey.getStatusCode().value());
    assertEquals("PENDING_HUMAN_REVIEW",jdbc.queryForObject("""
      select question_snapshot->>'question_review_status'
      from assessment_question where assessment_id=? and sequence_no=1
      """,String.class,assessmentId),
      "An invalid key must not partially approve the question.");
    assertEquals("PENDING_HUMAN_REVIEW",jdbc.queryForObject("""
      select question_snapshot->>'answer_review_status'
      from assessment_question where assessment_id=? and sequence_no=1
      """,String.class,assessmentId));
  }

  @Test
  void publisherCannotPublishAnAssessmentWhileItsQuestionReviewIsPending() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT");
    setCourseReleaseDraft(fixture);
    Long editorId=staffWithEducationPermissions(
        "Assessment CI package editor","CONTENT_AUTHOR","CONTENT_CREATE","CONTENT_EDIT");
    AuthContext editor=new AuthContext(
        null,null,editorId,"CONTENT_AUTHOR","Assessment CI package editor","EDUCATION_ADMIN");
    Map<String,Object> imported=controller.importPortableAssessmentPackage(
        portableAssessmentBody(fixture.courseId(),"ci-pending-publication"),editor,fixture.tenant());
    long assessmentId=((Number)imported.get("assessment_id")).longValue();
    Long publisherId=staffWithEducationPermissions(
        "Assessment CI publisher","CONTENT_AUTHOR","CONTENT_PUBLISH");
    AuthContext publisher=new AuthContext(
        null,null,publisherId,"CONTENT_AUTHOR","Assessment CI publisher","EDUCATION_ADMIN");

    ResponseStatusException blocked=assertThrows(ResponseStatusException.class,
        ()->controller.changeAssessmentStatus(
            assessmentId,Map.of("status","PUBLISHED"),publisher,fixture.courseId(),fixture.tenant()));
    assertEquals(400,blocked.getStatusCode().value());
    assertEquals("DRAFT",jdbc.queryForObject(
        "select status from assessment where id=?",String.class,assessmentId),
        "CONTENT_PUBLISH must not bypass unresolved question/answer review.");
    assertEquals("DRAFT",jdbc.queryForObject("""
      select status from course_assessment_pack where course_id=? and pack_code='ci-pending-publication'
      """,String.class,fixture.courseId()));
  }

  @Test
  @SuppressWarnings("unchecked")
  void bpscManualGradingUsesTheFrozenPolicyAndSeparatesGradedFromReleasedResults() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    // This policy-version regression models an editable draft-stage assessment. Released course
    // graphs are intentionally immutable, so preserve that production guard in this test.
    setCourseReleaseDraft(fixture);
    ManualReviewFixture review=prepareBpscManualReviewAttempt(fixture);
    // The running attempt has frozen BPSC rules. Editing the current assessment must not
    // silently turn its manual grade into a legacy zero-floored score.
    jdbc.update("""
      update assessment
      set scoring_policy_code='LEGACY_FRACTIONAL',scoring_policy_version=1,
          negative_marking_fraction=0
      where id=?
      """,fixture.assessmentId());
    assertEquals("BPSC_TRE_4_2026",jdbc.queryForObject("""
      select assessment_snapshot->>'scoringPolicyCode'
      from student_assessment_attempt where id=?
      """,String.class,review.attemptId()));
    Long graderId=staffWithEducationPermissions(
        "Institution subject expert","CONTENT_AUTHOR","ASSESSMENT_GRADE");
    AuthContext subjectExpert=new AuthContext(
        null,null,graderId,"CONTENT_AUTHOR","Institution subject expert","EDUCATION_ADMIN");
    jdbc.update("""
      insert into assessment_staff_assignment(
        assessment_id,staff_id,assigned_by_staff_id,active,assigned_at)
      values(?,?,?,true,now())
      """,fixture.assessmentId(),graderId,graderId);

    Map<String,Object> graded=controller.gradeAttempt(review.attemptId(),Map.of(
        "answers",List.of(Map.of("answerId",review.answerId(),"marks",0)),
        "releaseResult",false
    ),subjectExpert,fixture.courseId(),fixture.tenant());
    assertEquals("GRADED",graded.get("status"));
    assertFalse(Boolean.TRUE.equals(graded.get("resultReleased")));
    assertFalse(graded.containsKey("final_score"),
        "The final score must remain hidden until the subject expert explicitly releases the result.");
    assertEquals("BPSC_TRE_4_2026",graded.get("scoring_policy_code"));
    assertEquals(new BigDecimal("9"),new BigDecimal(
        String.valueOf(graded.get("language_minimum_score"))));
    Map<String,Object> hiddenGraded=controller.studentAttempt(
        review.attemptId(),fixture.courseId(),fixture.student(),fixture.tenant());
    assertEquals("GRADED",hiddenGraded.get("status"));
    assertFalse(hiddenGraded.containsKey("final_score"));
    assertFalse(hiddenGraded.containsKey("language_qualifies"));
    assertFalse(((List<Map<String,Object>>)hiddenGraded.get("questions"))
        .getFirst().containsKey("correctAnswer"));

    Map<String,Object> released=controller.gradeAttempt(
        review.attemptId(),Map.of("answers",List.of(),"releaseResult",true),
        subjectExpert,fixture.courseId(),fixture.tenant());
    assertEquals("RELEASED",released.get("status"));
    assertEquals(true,released.get("resultReleased"));
    assertEquals(new BigDecimal("-40.00"),
        new BigDecimal(String.valueOf(released.get("final_score")))
            .setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(false,released.get("language_qualifies"));
    assertEquals(1L,jdbc.queryForObject("""
      select count(*) from assessment_audit_log
      where attempt_id=? and action='RESULT_RELEASED'
      """,Long.class,review.attemptId()));
    Map<String,Object> visibleToLearner=controller.studentAttempt(
        review.attemptId(),fixture.courseId(),fixture.student(),fixture.tenant());
    assertEquals(true,visibleToLearner.get("resultReleased"));
    assertEquals(new BigDecimal("-40.00"),
        new BigDecimal(String.valueOf(visibleToLearner.get("final_score")))
            .setScale(2,java.math.RoundingMode.HALF_UP));
    assertFalse(((List<Map<String,Object>>)visibleToLearner.get("questions"))
        .getFirst().containsKey("correctAnswer"),
        "A manual grade must not present an unresolved answer key as the correct answer.");
  }

  @Test
  void hrmsWorkspaceAdministratorCannotGradeAnInstitutionAssessmentAttempt() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    ManualReviewFixture review=prepareBpscManualReviewAttempt(fixture);
    Long hrmsAdminId=jdbc.queryForObject("""
      insert into staff_account(public_id,mobile_e164,display_name,role,active)
      values(gen_random_uuid(),null,'HRMS administrator must not grade institution papers','ADMIN',true)
      returning id
      """,Long.class);
    AuthContext hrmsAdmin=new AuthContext(
        null,null,hrmsAdminId,"ADMIN","HRMS administrator","HRMS");

    assertThrows(SecurityException.class,
        ()->controller.gradeAttempt(review.attemptId(),Map.of(
            "answers",List.of(Map.of("answerId",review.answerId(),"marks",0)),
            "releaseResult",true),hrmsAdmin,fixture.courseId(),fixture.tenant()),
        "An HRMS administrator identity is not an Education Admin grading bypass.");
    assertEquals("PENDING_REVIEW",jdbc.queryForObject(
        "select answer_status from student_assessment_answer where id=?",
        String.class,review.answerId()));
    assertEquals("AWAITING_REVIEW",jdbc.queryForObject(
        "select status from student_assessment_attempt where id=?",
        String.class,review.attemptId()));
  }

  @Test
  void subjectExpertWithGradingPermissionButNoAssessmentAssignmentCannotGrade() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    ManualReviewFixture review=prepareBpscManualReviewAttempt(fixture);
    Long graderId=staffWithEducationPermissions(
        "Unassigned institution subject expert","CONTENT_AUTHOR","ASSESSMENT_GRADE");
    AuthContext subjectExpert=new AuthContext(
        null,null,graderId,"CONTENT_AUTHOR","Unassigned institution subject expert","EDUCATION_ADMIN");

    assertThrows(SecurityException.class,
        ()->controller.gradeAttempt(review.attemptId(),Map.of(
            "answers",List.of(Map.of("answerId",review.answerId(),"marks",0)),
            "releaseResult",true),subjectExpert,fixture.courseId(),fixture.tenant()),
        "An education staff member needs an active assignment to this specific assessment.");
    assertEquals("PENDING_REVIEW",jdbc.queryForObject(
        "select answer_status from student_assessment_answer where id=?",
        String.class,review.answerId()));
    assertEquals("AWAITING_REVIEW",jdbc.queryForObject(
        "select status from student_assessment_attempt where id=?",
        String.class,review.attemptId()));
  }

  @Test
  @SuppressWarnings("unchecked")
  void bpscAttemptKeepsItsPinnedScoringPolicyAfterTheAssessmentIsEdited() {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    // Exercise allowed draft-stage edits without weakening released-course immutability.
    setCourseReleaseDraft(fixture);
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"en",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    assertEquals("BPSC_TRE_4_2026",started.get("scoring_policy_code"));

    jdbc.update("""
      update assessment
      set scoring_policy_code='LEGACY_FRACTIONAL',scoring_policy_version=1,
          negative_marking_fraction=0
      where id=?
      """,fixture.assessmentId());
    assertEquals("LEGACY_FRACTIONAL",jdbc.queryForObject(
        "select scoring_policy_code from assessment where id=?",String.class,fixture.assessmentId()));
    assertEquals("BPSC_TRE_4_2026",jdbc.queryForObject(
        "select assessment_snapshot->>'scoringPolicyCode' from student_assessment_attempt where id=?",
        String.class,attemptId));

    Map<String,Object> result=controller.submitAttempt(
        attemptId,fixture.courseId(),Map.of(),fixture.student(),fixture.tenant());
    assertEquals("RELEASED",result.get("status"));
    assertEquals("BPSC_TRE_4_2026",result.get("scoring_policy_code"));
    assertEquals(new BigDecimal("-40.00"),
        new BigDecimal(String.valueOf(result.get("final_score")))
            .setScale(2,java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("9"),new BigDecimal(
        String.valueOf(result.get("language_minimum_score"))));
    Map<String,Object> history=controller.studentResults(
        "en",fixture.courseId(),25,0,fixture.student(),fixture.tenant());
    Map<String,Object> historyItem=((List<Map<String,Object>>)history.get("items")).getFirst();
    assertEquals("BPSC_TRE_4_2026",historyItem.get("scoring_policy_code"));
    assertEquals(0,new BigDecimal(String.valueOf(historyItem.get("max_score")))
        .compareTo(new BigDecimal("120.00")));
  }

  @Test
  @SuppressWarnings("unchecked")
  void deletedQuestionRemainsVisibleReadOnlyAndDefersBpscScoringToPaperReview() throws Exception {
    Fixture fixture=fixture("COMPLETED",false,"ASSESSMENT",true);
    setCourseReleaseDraft(fixture);
    // TRE source papers retain deleted questions in their original sequence. The status comes
    // from the adopted final key, not from an inferred blank answer or an absent correct option.
    jdbc.update("""
      update assessment_question
      set question_snapshot=jsonb_set(
        jsonb_set(question_snapshot,'{answer_key_status}','"DELETED"'::jsonb,true),
        '{answer_key_value}','"DELETED"'::jsonb,true)
      where assessment_id=? and sequence_no=31
      """,fixture.assessmentId());

    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"en",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    List<Map<String,Object>> questions=(List<Map<String,Object>>)started.get("questions");
    assertEquals(150,questions.size(),"The deleted source item must stay in the paper's original sequence.");
    Map<String,Object> deleted=questions.get(30);
    Map<String,Object> next=questions.get(31);
    long deletedQuestionId=((Number)deleted.get("attemptQuestionId")).longValue();
    long nextQuestionId=((Number)next.get("attemptQuestionId")).longValue();

    assertEquals(true,deleted.get("isDeletedQuestion"));
    assertEquals("DELETED",deleted.get("answerStatus"));
    assertEquals(false,deleted.get("isBlank"),"A deleted question is not a learner blank response.");
    assertEquals(false,deleted.get("isNotAttempted"),"A deleted question is not the BPSC runtime E response.");
    assertEquals("BPSC integration question 31",deleted.get("prompt"));
    assertEquals("",deleted.get("answer"));
    assertEquals(0,new BigDecimal(String.valueOf(deleted.get("maxMarks"))).compareTo(BigDecimal.ONE));
    assertEquals(4,((List<?>)deleted.get("options")).size(),
        "The deleted source question shows exactly its four original options, without a synthetic runtime skip choice.");
    assertFalse(deleted.containsKey("correctAnswer"),
        "A deleted item must not reveal or imply a correct option.");
    assertEquals(120,new BigDecimal(String.valueOf(started.get("max_score"))).intValue(),
        "The denominator is preserved until the subject expert approves the deleted-question scoring treatment.");

    ResponseStatusException singleSave=assertThrows(ResponseStatusException.class,
        ()->controller.saveAnswer(attemptId,deletedQuestionId,fixture.courseId(),Map.of("answer","A"),
            fixture.student(),fixture.tenant()));
    assertEquals(409,singleSave.getStatusCode().value(),
        "The server must reject direct answer writes to a deleted question.");

    List<Map<String,Object>> mixedBatch=List.of(
        Map.of("attemptQuestionId",nextQuestionId,"answer","A"),
        Map.of("attemptQuestionId",deletedQuestionId,"answer","B"));
    ResponseStatusException batchSave=assertThrows(ResponseStatusException.class,
        ()->controller.saveAnswers(attemptId,fixture.courseId(),Map.of("answers",mixedBatch),
            fixture.student(),fixture.tenant()));
    assertEquals(409,batchSave.getStatusCode().value(),
        "Batch/offline-style answer sync must reject deleted items rather than silently persisting them.");
    // The test class already owns a test-managed transaction; a direct call to the proxied
    // @Transactional controller joins it, so rollback is observed at the test boundary. Keep
    // this test's later lifecycle assertions isolated and guard that the production endpoint
    // remains transactional for real HTTP invocations.
    assertTrue(AssessmentController.class.getMethod("saveAnswers",long.class,Long.class,Map.class,
        AuthContext.class,InstitutionTenantContext.class).isAnnotationPresent(Transactional.class),
        "The batch answer endpoint must execute as one transaction and roll back mixed valid/deleted batches.");
    jdbc.update("""
      update student_assessment_answer set response_payload='""'::jsonb
      where attempt_question_id=?
      """,nextQuestionId);
    assertEquals("\"\"",jdbc.queryForObject("""
      select response_payload::text from student_assessment_answer where attempt_question_id=?
      """,String.class,nextQuestionId));

    controller.saveAnswer(attemptId,nextQuestionId,fixture.courseId(),Map.of("answer","A"),
        fixture.student(),fixture.tenant());
    Map<String,Object> submitted=controller.submitAttempt(
        attemptId,fixture.courseId(),Map.of(),fixture.student(),fixture.tenant());
    assertEquals("AWAITING_REVIEW",submitted.get("status"),
        "Unresolved deleted-question treatment must hold the result for paper-level review, not invent a score.");
    assertEquals(false,submitted.get("resultReleased"));
    List<Map<String,Object>> pending=(List<Map<String,Object>>)submitted.get("questions");
    Map<String,Object> pendingDeleted=pending.get(30);
    assertEquals("DELETED",pendingDeleted.get("answerStatus"));
    assertEquals("",pendingDeleted.get("answer"));
    assertEquals(120,new BigDecimal(String.valueOf(submitted.get("max_score"))).intValue(),
        "Keep the original denominator until the adopted paper scoring rule is resolved.");
    Map<String,Object> deletedAnswer=jdbc.queryForMap("""
      select answer_status,response_payload::text,awarded_marks,penalty_marks
      from student_assessment_answer where attempt_question_id=?
      """,deletedQuestionId);
    assertEquals("PENDING_REVIEW",deletedAnswer.get("answer_status"));
    assertEquals("\"\"",deletedAnswer.get("response_payload"));
    assertEquals(0,new BigDecimal(String.valueOf(deletedAnswer.get("awarded_marks"))).compareTo(BigDecimal.ZERO));
    assertEquals(0,new BigDecimal(String.valueOf(deletedAnswer.get("penalty_marks"))).compareTo(BigDecimal.ZERO));
    assertEquals("\"\"",jdbc.queryForObject("""
      select response_payload::text from student_assessment_answer where attempt_question_id=?
      """,String.class,deletedQuestionId));
  }

  @Test
  @SuppressWarnings("unchecked")
  void anotherLearnerInTheSameInstitutionCannotReadAnOwnedAttempt() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"en",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    AuthContext otherStudent=anotherEnrolledStudent(fixture);

    ResponseStatusException read=assertThrows(ResponseStatusException.class,
        ()->controller.studentAttempt(attemptId,fixture.courseId(),otherStudent,fixture.tenant()));
    assertEquals(404,read.getStatusCode().value());
  }

  @Test
  @SuppressWarnings("unchecked")
  void anotherLearnerInTheSameInstitutionCannotSaveAnOwnedAttemptAnswer() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"en",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    long questionId=((Number)((List<Map<String,Object>>)started.get("questions"))
        .getFirst().get("attemptQuestionId")).longValue();
    AuthContext otherStudent=anotherEnrolledStudent(fixture);

    ResponseStatusException save=assertThrows(ResponseStatusException.class,
        ()->controller.saveAnswer(attemptId,questionId,fixture.courseId(),
            Map.of("answer","B"),otherStudent,fixture.tenant()));
    assertEquals(404,save.getStatusCode().value());
    assertEquals("\"\"",jdbc.queryForObject("""
      select ans.response_payload::text
      from student_assessment_answer ans where ans.attempt_question_id=?
      """,String.class,questionId));
    assertEquals("IN_PROGRESS",jdbc.queryForObject(
        "select status from student_assessment_attempt where id=?",String.class,attemptId));
  }

  @Test
  void anotherLearnerInTheSameInstitutionCannotSubmitAnOwnedAttempt() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"en",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    AuthContext otherStudent=anotherEnrolledStudent(fixture);

    ResponseStatusException submit=assertThrows(ResponseStatusException.class,
        ()->controller.submitAttempt(attemptId,fixture.courseId(),Map.of(),otherStudent,fixture.tenant()));
    assertEquals(404,submit.getStatusCode().value());
    assertEquals("IN_PROGRESS",jdbc.queryForObject(
        "select status from student_assessment_attempt where id=?",String.class,attemptId));
  }

  @Test
  @SuppressWarnings("unchecked")
  void legacyPaperTreatsOptionEAsTheAuthoredAnswerRatherThanTheBpscSkip() {
    Fixture fixture=fixture("COMPLETED",false,"K12",false,true);
    String snapshot="""
      {
        "id": 1,
        "question_type": "MCQ",
        "prompt": "Select the authored E option.",
        "explanation": "E is the correct authored option.",
        "answer_payload": "{\\"kind\\":\\"OPTION\\",\\"value\\":\\"E\\"}",
        "options": [
          {"option_key":"A","key":"A","label":"Choice A","is_correct":false},
          {"option_key":"E","key":"E","label":"None of the above","is_correct":true}
        ]
      }
      """;
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    List<Map<String,Object>> questions=(List<Map<String,Object>>)started.get("questions");
    assertEquals(2,((List<?>)questions.getFirst().get("options")).size(),
        "Legacy papers must not receive a synthetic Not Attempted option.");
    long attemptId=((Number)started.get("attempt_id")).longValue();
    long questionId=((Number)questions.getFirst().get("attemptQuestionId")).longValue();
    controller.saveAnswer(attemptId,questionId,fixture.courseId(),Map.of("answer","E"),
        fixture.student(),fixture.tenant());
    Map<String,Object> result=controller.submitAttempt(attemptId,fixture.courseId(),Map.of(),
        fixture.student(),fixture.tenant());
    assertEquals(true,((List<Map<String,Object>>)result.get("questions")).getFirst().get("isCorrect"));
    assertEquals(0,new BigDecimal(String.valueOf(result.get("final_score"))).compareTo(BigDecimal.ONE));
    assertEquals(0,new BigDecimal(String.valueOf(result.get("penalty_score"))).compareTo(BigDecimal.ZERO));
  }

  @Test
  void offlineAttemptCannotStartUnlessEditorExplicitlyEnabledIt() {
    Fixture fixture=fixture("COMPLETED");
    ResponseStatusException error=assertThrows(ResponseStatusException.class,
        ()->controller.startOrResumeAttempt(fixture.assessmentId(),fixture.courseId(),"hi",true,fixture.student(), fixture.tenant()));
    assertEquals(409,error.getStatusCode().value());
    assertEquals(0L,jdbc.queryForObject(
        "select count(*) from student_assessment_attempt where assessment_id=? and student_id=?",
        Long.class,fixture.assessmentId(),fixture.studentId()));
  }

  @Test
  @SuppressWarnings("unchecked")
  void resumingOfflineAttemptDoesNotRotateTokenButExplicitRecoveryDoes() {
    Fixture fixture=fixture("COMPLETED",true);


    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",true,fixture.student(), fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    String originalToken=String.valueOf(started.get("offlinePackageToken"));
    String originalHash=jdbc.queryForObject(
        "select offline_package_token_hash from student_assessment_attempt where id=?",
        String.class,attemptId);

    Map<String,Object> resumed=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",true,fixture.student(), fixture.tenant());
    assertEquals(attemptId,((Number)resumed.get("attempt_id")).longValue());
    assertEquals(originalHash,jdbc.queryForObject(
        "select offline_package_token_hash from student_assessment_attempt where id=?",
        String.class,attemptId));

    String refreshedToken=String.valueOf(
        controller.refreshOfflinePackageToken(attemptId,fixture.courseId(),fixture.student(), fixture.tenant()).get("offlinePackageToken"));
    assertFalse(refreshedToken.isBlank());
    assertFalse(originalToken.equals(refreshedToken));
    long attemptQuestionId=((Number)((List<Map<String,Object>>)started.get("questions")).getFirst()
        .get("attemptQuestionId")).longValue();

    ResponseStatusException rejected=assertThrows(ResponseStatusException.class,
        ()->controller.saveAnswer(attemptId,attemptQuestionId,fixture.courseId(),
            Map.of("answer","B","offlinePackageToken",originalToken),fixture.student(), fixture.tenant()));
    assertEquals(403,rejected.getStatusCode().value());

    Map<String,Object> saved=controller.saveAnswer(attemptId,attemptQuestionId,fixture.courseId(),
        Map.of("answer","B","offlinePackageToken",refreshedToken),fixture.student(), fixture.tenant());
    assertEquals(true,saved.get("saved"));
  }


  @Test
  @SuppressWarnings("unchecked")
  void anotherInstitutionCannotReadSaveOrSubmitAnAttemptFromThisInstitution() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    long attemptQuestionId=((Number)((List<Map<String,Object>>)started.get("questions"))
        .getFirst().get("attemptQuestionId")).longValue();
    InstitutionTenantContext foreignTenant=
        new InstitutionTenantContext(Long.MAX_VALUE,"FOREIGN-CI","Foreign CI institution");

    ResponseStatusException readError=assertThrows(ResponseStatusException.class,
        ()->controller.studentAttempt(attemptId,fixture.courseId(),fixture.student(),foreignTenant));
    assertEquals(403,readError.getStatusCode().value());

    ResponseStatusException saveError=assertThrows(ResponseStatusException.class,
        ()->controller.saveAnswer(attemptId,attemptQuestionId,fixture.courseId(),
            Map.of("answer","B"),fixture.student(),foreignTenant));
    assertEquals(403,saveError.getStatusCode().value());

    ResponseStatusException submitError=assertThrows(ResponseStatusException.class,
        ()->controller.submitAttempt(attemptId,fixture.courseId(),Map.of(),fixture.student(),foreignTenant));
    assertEquals(403,submitError.getStatusCode().value());

    assertEquals("IN_PROGRESS",jdbc.queryForObject(
        "select status from student_assessment_attempt where id=?",String.class,attemptId));
    assertEquals(0L,jdbc.queryForObject(
        "select count(*) from student_assessment_answer where attempt_question_id=? and response_payload<>'\"\"'::jsonb",
        Long.class,attemptQuestionId));
  }

  @Test
  @SuppressWarnings("unchecked")
  void onlineAttemptRejectsAnswerChangesAfterDeadlineButCanStillBeFinalized() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    long attemptQuestionId=((Number)((List<Map<String,Object>>)started.get("questions"))
        .getFirst().get("attemptQuestionId")).longValue();

    controller.saveAnswer(attemptId,attemptQuestionId,fixture.courseId(),
        Map.of("answer","B"),fixture.student(),fixture.tenant());
    jdbc.update("update student_assessment_attempt set deadline_at=now()-interval '1 second' where id=?",
        attemptId);

    ResponseStatusException expiredSave=assertThrows(ResponseStatusException.class,
        ()->controller.saveAnswer(attemptId,attemptQuestionId,fixture.courseId(),
            Map.of("answer","A"),fixture.student(),fixture.tenant()));
    assertEquals(409,expiredSave.getStatusCode().value());
    assertEquals("\"B\"",jdbc.queryForObject(
        "select response_payload::text from student_assessment_answer where attempt_question_id=?",
        String.class,attemptQuestionId),
        "An expired write must not overwrite the last successfully saved answer.");

    Map<String,Object> submitted=controller.submitAttempt(
        attemptId,fixture.courseId(),Map.of(),fixture.student(),fixture.tenant());
    assertEquals("RELEASED",submitted.get("status"));
    assertEquals(new BigDecimal("1.00"),
        new BigDecimal(String.valueOf(submitted.get("final_score"))).setScale(2));
  }

  @Test
  void submittingTheSameAttemptMoreThanOnceIsIdempotent() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    long attemptQuestionId=((Number)((List<Map<String,Object>>)started.get("questions"))
        .getFirst().get("attemptQuestionId")).longValue();
    controller.saveAnswer(attemptId,attemptQuestionId,fixture.courseId(),
        Map.of("answer","B"),fixture.student(),fixture.tenant());

    Map<String,Object> first=controller.submitAttempt(
        attemptId,fixture.courseId(),Map.of(),fixture.student(),fixture.tenant());
    Map<String,Object> repeated=controller.submitAttempt(
        attemptId,fixture.courseId(),Map.of(),fixture.student(),fixture.tenant());

    assertEquals("RELEASED",first.get("status"));
    assertEquals(first.get("attempt_id"),repeated.get("attempt_id"));
    assertEquals(first.get("final_score"),repeated.get("final_score"));
    assertEquals(first.get("penalty_score"),repeated.get("penalty_score"));
    assertEquals(1L,jdbc.queryForObject(
        "select count(*) from assessment_audit_log where attempt_id=? and action='ATTEMPT_SUBMITTED'",
        Long.class,attemptId),"A repeated submit must not create a second submission event.");
    assertEquals(1L,jdbc.queryForObject(
        "select count(*) from student_assessment_answer ans join student_assessment_attempt_question aq "
            + "on aq.id=ans.attempt_question_id where aq.attempt_id=?",
        Long.class,attemptId));
  }

  @Test
  void releasedAttemptsConsumeTheConfiguredLimitAndCannotBeReopenedAsNewAttempts() {
    Fixture fixture=fixture("COMPLETED");
    Map<String,Object> first=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long firstId=((Number)first.get("attempt_id")).longValue();
    controller.submitAttempt(firstId,fixture.courseId(),Map.of(),fixture.student(),fixture.tenant());

    Map<String,Object> second=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant());
    long secondId=((Number)second.get("attempt_id")).longValue();
    assertTrue(secondId!=firstId,"A completed first attempt must not be silently resumed.");
    controller.submitAttempt(secondId,fixture.courseId(),Map.of(),fixture.student(),fixture.tenant());

    ResponseStatusException exhausted=assertThrows(ResponseStatusException.class,
        ()->controller.startOrResumeAttempt(
            fixture.assessmentId(),fixture.courseId(),"hi",false,fixture.student(),fixture.tenant()));
    assertEquals(409,exhausted.getStatusCode().value());
    assertEquals(2L,jdbc.queryForObject(
        "select count(*) from student_assessment_attempt where assessment_id=? and student_id=? "
            + "and institution_id=? and status<>'ABANDONED'",
        Long.class,fixture.assessmentId(),fixture.studentId(),fixture.tenant().institutionId()));
  }

  private Fixture fixture(String progressStatus) { return fixture(progressStatus,false,"K12"); }

  private Fixture fixture(String progressStatus,boolean offlineEnabled) { return fixture(progressStatus,offlineEnabled,"K12"); }

  private Fixture fixture(String progressStatus,boolean offlineEnabled,String courseType) {
    return fixture(progressStatus,offlineEnabled,courseType,false);
  }

  private Fixture fixture(String progressStatus,boolean offlineEnabled,String courseType,boolean bpscTre) {
    return fixture(progressStatus,offlineEnabled,courseType,bpscTre,false);
  }

  private Fixture fixture(String progressStatus,boolean offlineEnabled,String courseType,boolean bpscTre,boolean legacyOptionE) {
    String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    String classCode = "E2E" + suffix;
    Long classId = jdbc.queryForObject("""
      insert into curriculum_class(code,display_name,board,sort_order,active)
      values(?,?,'E2E Bihar Board',9999,true) returning id
      """, Long.class, classCode, "Assessment lifecycle " + suffix);
    Long institutionId = jdbc.queryForObject("""
      select id from institution_tenant
      where tenant_code='QUANTA-EDGE' and status='ACTIVE'
      """, Long.class);
    Long subjectId = jdbc.queryForObject("""
      insert into curriculum_subject(class_id,code,display_name,sort_order,active)
      values(?,'maths','Mathematics',1,true) returning id
      """, Long.class, classId);
    // The current database contract requires the stable identity to exist before its graph.
    Long identityId = jdbc.queryForObject("""
      insert into institution_course_identity(
        source_institution_id,stable_course_key,display_name,course_type_code)
      values(?,?,?,?) returning id
      """, Long.class, institutionId, "assessment-lifecycle-" + suffix,
      "Assessment lifecycle course",courseType);
    Long courseId = jdbc.queryForObject("""
      insert into curriculum_program(
        class_id,code,display_name,curriculum_version,status,notes,public_id_prefix,
        course_type_code,course_identity_id,content_version_no)
      values(?,?,'Assessment lifecycle course','CURRENT','ACTIVE','CI fixture course','INS',?,?,1)
      returning id
      """, Long.class, classId, "ASSESSMENT_" + suffix.toUpperCase(Locale.ROOT),courseType,identityId);
    jdbc.update("""
      insert into curriculum_program_subject(program_id,class_id,subject_id,is_required,sort_order)
      values(?,?,?,true,1)
      """, courseId, classId, subjectId);
    Long chapterId = jdbc.queryForObject("""
      insert into curriculum_chapter(
        subject_id,code,display_name,description,sort_order,active,content_status)
      values(?,'assessment-topic','Assessment lifecycle topic','CI fixture',1,true,'PUBLISHED')
      returning id
      """, Long.class, subjectId);
    Long lessonId = jdbc.queryForObject("""
      insert into lesson(
        chapter_id,code,title,summary,estimated_minutes,status,sort_order,active)
      values(?,'assessment-lesson','Assessment lifecycle lesson','CI fixture',10,'PUBLISHED',1,true)
      returning id
      """, Long.class, chapterId);
    Long studentId = jdbc.queryForObject("""
      insert into student(public_id,display_name,class_code,board,language,environment,active)
      values(?,?,?,'E2E Bihar Board','hi','PRODUCTION',true) returning id
      """, Long.class, UUID.randomUUID(), "Assessment CI student", classCode);
    jdbc.update("""
      insert into institution_membership(
        institution_id,student_id,join_code_id,status,joined_at,left_at,created_at,updated_at)
      values(?,?,null,'ACTIVE',now(),null,now(),now())
      """, institutionId, studentId);
    jdbc.update("""
      insert into student_program_enrollment(
        student_id,program_id,institution_id,status,enrolled_at,created_at,updated_at)
      values(?,?,?,'ACTIVE',now(),now(),now())
      """, studentId, courseId, institutionId);
    jdbc.update("""
      insert into student_track_enrollment(institution_id,student_id,subject_id,status)
      values(?,?,?,'ACTIVE')
      """, institutionId, studentId, subjectId);
    jdbc.update("""
      insert into student_lesson_progress(
        institution_id,student_id,lesson_id,status,progress_percent)
      values(?,?,?,?,?)
      """, institutionId, studentId, lessonId, progressStatus,
      "COMPLETED".equals(progressStatus) ? 100 : 25);

    boolean subjectlessAssessment = "ASSESSMENT".equals(courseType);
    Long assessmentId = jdbc.queryForObject("""
      insert into assessment(
        title,description,course_id,subject_id,chapter_id,lesson_id,duration_minutes,max_attempts,status,
        assessment_type,is_generated,is_current,generation_version,published_at,offline_enabled)
      values('Assessment lifecycle test','CI fixture',?,?,?,?,?,2,'PUBLISHED',
        ?,?,true,1,now(),?) returning id
      """, Long.class, courseId, subjectlessAssessment ? null : subjectId,
      subjectlessAssessment ? null : chapterId,
      offlineEnabled || subjectlessAssessment ? null : lessonId,
      bpscTre ? 150 : 15,
      offlineEnabled || subjectlessAssessment ? "ADMIN_CREATED" : "TOPIC_END",
      !offlineEnabled && !subjectlessAssessment, offlineEnabled);
    if(bpscTre) jdbc.update("""
      update assessment
      set scoring_policy_code='BPSC_TRE_4_2026',scoring_policy_version=1,
          negative_marking_fraction=0.3333
      where id=?
      """,assessmentId);
    if(bpscTre) {
      for(int number=1;number<=150;number++) {
        String section=number<=30?"LANGUAGE_QUALIFYING":number<=70?"GENERAL_STUDIES":"COMPUTER_SCIENCE";
        String policy="LANGUAGE_QUALIFYING".equals(section)?"QUALIFYING_ONLY":"SCORED";
        String sectionName="LANGUAGE_QUALIFYING".equals(section)?"Language":
            "GENERAL_STUDIES".equals(section)?"General Studies":"Computer Science";
        String snapshot="""
          {
            "id": %d,
            "question_type": "MCQ",
            "section_code": "%s",
            "section_result_policy": "%s",
            "section_name": "%s",
            "topic": "TRE integration",
            "prompt": "BPSC integration question %d",
            "explanation": "Option A is correct.",
            "answer_payload": "{\\"kind\\":\\"OPTION\\",\\"value\\":\\"A\\"}",
            "options": [
              {"option_key":"A","key":"A","text":"Option A","is_correct":true},
              {"option_key":"B","key":"B","text":"Option B","is_correct":false},
              {"option_key":"C","key":"C","text":"Option C","is_correct":false},
              {"option_key":"D","key":"D","text":"Option D","is_correct":false}
            ]
          }
          """.formatted(number,section,policy,sectionName,number);
        jdbc.update("""
          insert into assessment_question(assessment_id,source_question_id,sequence_no,max_marks,question_snapshot)
          values(?,null,?,1,?::jsonb)
          """,assessmentId,number,snapshot);
      }
    } else {
      String legacyCorrectKey=legacyOptionE?"E":"B";
      String legacyCorrectLabel=legacyOptionE?"None of the above":"Option B";
      String snapshot = """
        {
          "id": 1,
          "question_type": "MCQ",
          "topic": "Algorithms",
          "topic_tags": ["Algorithms"],
          "subtopic_tags": ["Sorting"],
          "prompt": "Which option is correct?",
          "explanation": "The keyed answer is %s.",
          "answer_payload": "{\\"kind\\":\\"OPTION\\",\\"value\\":\\"%s\\"}",
          "options": [
            {"option_key":"A","text":"Option A","is_correct":false},
            {"option_key":"%s","label":"%s","is_correct":true}
          ]
        }
        """.formatted(legacyCorrectKey,legacyCorrectKey,legacyCorrectKey,legacyCorrectLabel);
      jdbc.update("""
        insert into assessment_question(assessment_id,source_question_id,sequence_no,max_marks,question_snapshot)
        values(?,null,1,1,?::jsonb)
        """, assessmentId, snapshot);
    }
    // Use explicit reviewer and source-owner identities: SHAREABLE releases must carry
    // both quality-review and source-origin approval evidence under the production constraints.
    Long reviewerStaffId = jdbc.queryForObject("""
      insert into staff_account(public_id,mobile_e164,display_name,role,active)
      values(gen_random_uuid(),null,'Assessment lifecycle CI reviewer','ADMIN',true)
      returning id
      """, Long.class);
    Long sourceAdminId = jdbc.queryForObject("""
      insert into institution_admin_account(institution_id,username,display_name,password_hash,active)
      values(?,?,?,'ci-test-password-hash',true)
      returning id
      """, Long.class, institutionId, "assessment_" + suffix, "Assessment lifecycle CI publisher");
    // Finish the graph before release: released course content is immutable in place.
    Long releaseId = jdbc.queryForObject("""
      insert into institution_course_release(
        source_institution_id,program_id,release_version,release_state,content_fingerprint,
        quality_reviewed_by_staff_id,quality_reviewed_at,quality_review_notes,
        origin_approved_by_admin_id,origin_approved_at,shareable_at)
      values(?,?,1,'SHAREABLE',course_content_fingerprint(?),?,now(),
        'Synthetic CI assessment content review',?,now(),now()) returning id
      """, Long.class, institutionId, courseId, courseId, reviewerStaffId, sourceAdminId);
    jdbc.update("""
      insert into institution_course_assignment(institution_id,course_release_id,status,assignment_source)
      values(?,?,'ASSIGNED','ORIGIN')
      """, institutionId, releaseId);
    return new Fixture(studentId, assessmentId, courseId,
        new AuthContext(null, studentId, "STUDENT", "Assessment CI student"),
        new InstitutionTenantContext(institutionId, "QUANTA-EDGE", "QuantaEdge"));
  }

  private void setCourseReleaseDraft(Fixture fixture) {
    // The common learner fixture creates a SHAREABLE release. Authoring a new test pack must
    // happen on a true DRAFT version; the production graph-immutability trigger stays enabled.
    jdbc.update("""
      update institution_course_release
      set release_state='DRAFT',submitted_at=null,
          quality_reviewed_by_staff_id=null,quality_reviewed_at=null,quality_review_notes=null,
          origin_approved_by_admin_id=null,origin_approved_at=null,shareable_at=null
      where program_id=? and source_institution_id=?
      """,fixture.courseId(),fixture.tenant().institutionId());
    assertEquals("DRAFT",jdbc.queryForObject("""
      select release_state from institution_course_release
      where program_id=? and source_institution_id=?
      order by release_version desc,id desc limit 1
      """,String.class,fixture.courseId(),fixture.tenant().institutionId()));
  }

  private Map<String,Object> portableAssessmentBody(Long courseId,String packageId) {
    Map<String,Object> question=Map.of(
        "id","ci-question-001",
        "question_type","MCQ",
        "prompt","Which option is correct?",
        "prompt_i18n",Map.of("en","Which option is correct?"),
        "options",List.of(Map.of("key","A","text","Option A"),Map.of("key","B","text","Option B")),
        "marks",1,
        "section_code","COMPUTER_SCIENCE",
        "section_result_policy","SCORED",
        "proposed_answer",Map.of(
            "option_key","A",
            "explanation","Option A is correct because it satisfies the stated condition.",
            "review_status","PENDING_HUMAN_REVIEW"));
    Map<String,Object> pkg=Map.of(
        "schema","quantaedge.portable-assessment-package.v1",
        "package_id",packageId,
        "package_version","1.0.0",
        "title","CI real database assessment draft",
        "assessment_type","MOCK_EXAM",
        "source",Map.of(
            "issuer","QuantaEdge CI",
            "exam_name","Assessment lifecycle verification",
            "cycle","CI-2026",
            "source_url","https://example.test/assessment-source.pdf",
            "repository_distribution_rights","CLEARED_FOR_INTERNAL_USE"),
        "configuration",Map.of(
            "duration_minutes",30,"marks_per_question",1,
            "negative_marking_fraction",0.25,"unanswered_mark",0,"max_attempts",1),
        "editorial",Map.of(
            "status","DRAFT","student_delivery_allowed",false,
            "review_status","PENDING_HUMAN_REVIEW"),
        "sections",List.of(Map.of(
            "code","COMPUTER_SCIENCE",
            "name_i18n",Map.of("en","Computer Science"),
            "question_count",1,"result_policy","SCORED")),
        "questions",List.of(question));
    Map<String,Object> body=new LinkedHashMap<>();
    body.put("courseId",courseId);
    body.put("package",pkg);
    return body;
  }

  private Long staffWithEducationPermissions(String name,String role,String... permissions) {
    Long staffId=jdbc.queryForObject("""
      insert into staff_account(public_id,mobile_e164,display_name,role,active)
      values(gen_random_uuid(),null,?,?,true) returning id
      """,Long.class,name,role);
    for(String permission:permissions) {
      jdbc.update("""
        insert into staff_permission_grant(staff_id,workspace_key,permission_key)
        values(?,'EDUCATION_ADMIN',?)
        on conflict(staff_id,workspace_key,permission_key) do nothing
        """,staffId,permission);
    }
    return staffId;
  }

  private AuthContext anotherEnrolledStudent(Fixture fixture) {
    String classCode=jdbc.queryForObject(
        "select class_code from student where id=?",String.class,fixture.studentId());
    Long studentId=jdbc.queryForObject("""
      insert into student(public_id,display_name,class_code,board,language,environment,active)
      values(?,?,?,'E2E Bihar Board','en','PRODUCTION',true) returning id
      """,Long.class,UUID.randomUUID(),"Different learner, same institution",classCode);
    jdbc.update("""
      insert into institution_membership(
        institution_id,student_id,join_code_id,status,joined_at,left_at,created_at,updated_at)
      values(?,?,null,'ACTIVE',now(),null,now(),now())
      """,fixture.tenant().institutionId(),studentId);
    jdbc.update("""
      insert into student_program_enrollment(
        student_id,program_id,institution_id,status,enrolled_at,created_at,updated_at)
      values(?,?,?,'ACTIVE',now(),now(),now())
      """,studentId,fixture.courseId(),fixture.tenant().institutionId());
    return new AuthContext(null,studentId,"STUDENT","Different learner, same institution");
  }

  private ManualReviewFixture prepareBpscManualReviewAttempt(Fixture fixture) {
    Map<String,Object> started=controller.startOrResumeAttempt(
        fixture.assessmentId(),fixture.courseId(),"en",false,fixture.student(),fixture.tenant());
    long attemptId=((Number)started.get("attempt_id")).longValue();
    Long firstQuestionId=jdbc.queryForObject("""
      select id from student_assessment_attempt_question
      where attempt_id=? and sequence_no=1
      """,Long.class,attemptId);
    jdbc.update("""
      update student_assessment_attempt_question
      set question_snapshot=jsonb_set(
        question_snapshot,'{answer_payload}','{"kind":"UNRESOLVED","value":""}'::jsonb,true)
      where id=?
      """,firstQuestionId);
    controller.saveAnswer(attemptId,firstQuestionId,fixture.courseId(),
        Map.of("answer","A"),fixture.student(),fixture.tenant());
    Map<String,Object> submitted=controller.submitAttempt(
        attemptId,fixture.courseId(),Map.of(),fixture.student(),fixture.tenant());
    assertEquals("AWAITING_REVIEW",submitted.get("status"));
    Long answerId=jdbc.queryForObject("""
      select ans.id
      from student_assessment_answer ans
      join student_assessment_attempt_question aq on aq.id=ans.attempt_question_id
      where aq.attempt_id=? and aq.sequence_no=1
      """,Long.class,attemptId);
    return new ManualReviewFixture(attemptId,answerId);
  }

  private record ManualReviewFixture(long attemptId,long answerId) {}

  private record Fixture(Long studentId, Long assessmentId, Long courseId, AuthContext student,
      InstitutionTenantContext tenant) {}
}
