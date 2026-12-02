package com.quantaedge.api.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.quantaedge.api.QuestionAnswerService;

class AssessmentScoringPolicyTest {
  private final LegacyFractionalScoringPolicy legacy = new LegacyFractionalScoringPolicy();
  private final BpscTre2026ScoringPolicy bpsc = new BpscTre2026ScoringPolicy();

  @Test
  void legacyPolicyKeepsOptionEAsAnOrdinaryAnswerAndDoesNotPenalizeBlank() {
    assertFalse(legacy.isExplicitNotAttempted("E"));
    assertEquals(new BigDecimal("0.00"),
        legacy.incorrectPenalty(Map.of(), BigDecimal.ONE, BigDecimal.ZERO));
    assertEquals(BigDecimal.ZERO, legacy.unansweredPenalty(BigDecimal.ONE));
    assertEquals(0,
        legacy.finalScore(BigDecimal.ZERO, new BigDecimal("1.00")).compareTo(BigDecimal.ZERO));
  }

  @Test
  void bpscCorrectWrongExplicitEAndBlankHaveDistinctRules() {
    assertFalse(bpsc.isExplicitNotAttempted("A"));
    assertTrue(bpsc.isExplicitNotAttempted("e"));
    assertTrue(bpsc.isExplicitNotAttempted(Map.of("option_key", "E")));
    assertEquals(BpscTre2026ScoringPolicy.ONE_THIRD,
        bpsc.incorrectPenalty(Map.of(), BigDecimal.ONE, BigDecimal.ZERO));
    assertEquals(BpscTre2026ScoringPolicy.ONE_THIRD, bpsc.unansweredPenalty(BigDecimal.ONE));
    assertEquals(0, bpsc.finalScore(BigDecimal.ZERO, BigDecimal.ZERO).compareTo(BigDecimal.ZERO));
  }

  @Test
  void bpscKeepsSubCentPrecisionUntilTheAggregateIsRounded() {
    BigDecimal threeWrong = bpsc.incorrectPenalty(Map.of(), BigDecimal.ONE, BigDecimal.ZERO)
        .multiply(new BigDecimal("3"));
    assertEquals(new BigDecimal("1.00"), threeWrong.setScale(2, java.math.RoundingMode.HALF_UP));
    assertEquals(new BigDecimal("-1.000000000000"),
        bpsc.finalScore(BigDecimal.ZERO, threeWrong));
  }

  @Test
  void languageQualifiesAtNineOutOfThirtyAndNotAtEight() {
    assertEquals(new BigDecimal("9"), bpsc.minimumLanguageScore(new BigDecimal("30")));
    assertTrue(new BigDecimal("9").compareTo(bpsc.minimumLanguageScore(new BigDecimal("30"))) >= 0);
    assertFalse(new BigDecimal("8").compareTo(bpsc.minimumLanguageScore(new BigDecimal("30"))) >= 0);
  }

  @Test
  void bpscMockRequiresNotificationStructureAndReservesE() {
    List<Map<String, Object>> paper = new java.util.ArrayList<>();
    for (int number = 1; number <= 150; number++) {
      String section = number <= 30 ? "LANGUAGE_QUALIFYING"
          : number <= 70 ? "GENERAL_STUDIES" : "COMPUTER_SCIENCE";
      String policy = number <= 30 ? "QUALIFYING_ONLY" : "SCORED";
      paper.add(Map.of(
          "question_type", "MCQ",
          "section_code", section,
          "section_result_policy", policy,
          "options", List.of(
              Map.of("key", "A"), Map.of("key", "B"),
              Map.of("key", "C"), Map.of("key", "D")),
          "marks", 1
      ));
    }

    assertEquals(150, paper.size());
    bpsc.validateAssessment(paper, 150);

    List<Map<String, Object>> withReservedE = new java.util.ArrayList<>(paper);
    withReservedE.set(149, Map.of(
        "question_type", "MCQ",
        "section_code", "COMPUTER_SCIENCE",
        "section_result_policy", "SCORED",
        "options", List.of(
            Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"),
            Map.of("key", "D"), Map.of("key", "E")
        ),
        "marks", 1
    ));
    IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(withReservedE, 150));
    assertTrue(error.getMessage().contains("exactly options A-D"));
  }

  @Test
  void bpscRejectsWrongDurationAndUnbalancedSectionCounts() {
    List<Map<String, Object>> paper = new java.util.ArrayList<>();
    for (int number = 1; number <= 150; number++) {
      String section = number <= 30 ? "LANGUAGE_QUALIFYING"
          : number <= 70 ? "GENERAL_STUDIES" : "COMPUTER_SCIENCE";
      paper.add(Map.of(
          "question_type", "MCQ",
          "section_code", section,
          "section_result_policy", number <= 30 ? "QUALIFYING_ONLY" : "SCORED",
          "options", List.of(Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"), Map.of("key", "D")),
          "marks", 1
      ));
    }
    assertThrows(IllegalArgumentException.class, () -> bpsc.validateAssessment(paper, 120));
    paper.set(0, Map.of(
        "question_type", "MCQ",
        "section_code", "GENERAL_STUDIES",
        "section_result_policy", "SCORED",
        "options", List.of(Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"), Map.of("key", "D")),
        "marks", 1
    ));
    assertThrows(IllegalArgumentException.class, () -> bpsc.validateAssessment(paper, 150));
  }

  @Test
  void bpscCategoryMinimumPercentagesAreShownWithoutAssumingAMarkDenominator() {
    List<Map<String, Object>> thresholds = bpsc.categoryMinimums();
    assertEquals(new BigDecimal("40"), thresholds.get(0).get("minimum_percent"));
    assertEquals(new BigDecimal("36.5"), thresholds.get(1).get("minimum_percent"));
    assertEquals(new BigDecimal("34"), thresholds.get(2).get("minimum_percent"));
    assertEquals(new BigDecimal("32"), thresholds.get(3).get("minimum_percent"));
    assertEquals(new BigDecimal("48.00"), thresholds.get(0).get("minimum_marks"));
    assertEquals(new BigDecimal("43.80"), thresholds.get(1).get("minimum_marks"));
    assertEquals(new BigDecimal("40.80"), thresholds.get(2).get("minimum_marks"));
    assertEquals(new BigDecimal("38.40"), thresholds.get(3).get("minimum_marks"));
    assertEquals(new BigDecimal("120"), thresholds.get(0).get("denominator_marks"));
    assertTrue(String.valueOf(thresholds.get(3).get("domicile_note")).contains("Bihar-domiciled"));
  }

  @Test
  void legacyPolicyKeepsAnEAnswerAsAnOrdinaryCorrectOption() {
    QuestionAnswerService answers = new QuestionAnswerService(new tools.jackson.databind.ObjectMapper());
    QuestionAnswerService.Evaluation result = answers.evaluate(
        "{\"kind\":\"OPTION\",\"value\":\"E\"}", "E");
    assertTrue(result.autoGraded());
    assertEquals(true, result.correct());
    assertFalse(legacy.isExplicitNotAttempted("E"));
  }

  @Test
  void bpscExplicitSkipRecognizesSupportedPayloadShapesButNotBlankOrOtherOptions() {
    assertTrue(bpsc.isExplicitNotAttempted("E"));
    assertTrue(bpsc.isExplicitNotAttempted("e"));
    assertTrue(bpsc.isExplicitNotAttempted(Map.of("option_key", "E")));
    assertTrue(bpsc.isExplicitNotAttempted(Map.of("key", "e")));
    assertTrue(bpsc.isExplicitNotAttempted(Map.of("answer", "E")));
    assertFalse(bpsc.isExplicitNotAttempted("A"));
    assertFalse(bpsc.isExplicitNotAttempted("D"));
    assertFalse(bpsc.isExplicitNotAttempted(""));
    assertFalse(bpsc.isExplicitNotAttempted(Map.of()));
  }

  @Test
  void bpscOneThirdPenaltyScalesWithQuestionMarksAndCanProduceNegativeScores() {
    BigDecimal twoMarkQuestionPenalty = bpsc.incorrectPenalty(
        Map.of(), new BigDecimal("2"), BigDecimal.ZERO);
    assertEquals(BpscTre2026ScoringPolicy.ONE_THIRD.multiply(new BigDecimal("2")),
        twoMarkQuestionPenalty);
    BigDecimal threeWrong = bpsc.incorrectPenalty(Map.of(), BigDecimal.ONE, BigDecimal.ZERO)
        .multiply(new BigDecimal("3"));
    assertEquals(new BigDecimal("-1.000000000000"),
        bpsc.finalScore(BigDecimal.ZERO, threeWrong));
    assertEquals(new BigDecimal("-40.000000000000"),
        bpsc.finalScore(BigDecimal.ZERO, new BigDecimal("40")));
  }

  @Test
  void bpscNegativeMarkingScenarioMatrixDistinguishesWrongBlankAndExplicitSkip() {
    BigDecimal one = BigDecimal.ONE;
    BigDecimal zero = BigDecimal.ZERO;
    BigDecimal wrong = bpsc.incorrectPenalty(Map.of(), one, zero);
    BigDecimal blank = bpsc.unansweredPenalty(one);

    // Full-paper arithmetic: correct +1, wrong -1/3, blank -1/3, explicit E 0.
    assertEquals(0, bpsc.finalScore(new BigDecimal("150"), zero).compareTo(new BigDecimal("150")));
    assertEquals(0, bpsc.finalScore(BigDecimal.ZERO, wrong.multiply(new BigDecimal("150")))
        .compareTo(new BigDecimal("-50")));
    assertEquals(0, bpsc.finalScore(BigDecimal.ZERO, blank.multiply(new BigDecimal("150")))
        .compareTo(new BigDecimal("-50")));
    assertEquals(0, bpsc.finalScore(zero, zero).compareTo(zero),
        "Explicit E is not a blank response and carries no penalty.");

    assertEquals(0, bpsc.finalScore(new BigDecimal("75"), wrong.multiply(new BigDecimal("75")))
        .compareTo(new BigDecimal("50")));
    assertEquals(0, bpsc.finalScore(new BigDecimal("75"), blank.multiply(new BigDecimal("75")))
        .compareTo(new BigDecimal("50")));
    assertEquals(0, bpsc.finalScore(new BigDecimal("75"), zero)
        .compareTo(new BigDecimal("75")));

    BigDecimal mixedPenalty = wrong.multiply(new BigDecimal("50"))
        .add(blank.multiply(new BigDecimal("50")));
    assertEquals(0, bpsc.finalScore(new BigDecimal("50"), mixedPenalty)
        .compareTo(new BigDecimal("16.666666666667")));
  }

  @Test
  void bpscLanguageQualificationHasInclusiveBoundaryAndNoMeritCredit() {
    BigDecimal minimum = bpsc.minimumLanguageScore(new BigDecimal("30"));
    assertEquals(new BigDecimal("9"), minimum);
    assertTrue(new BigDecimal("9.00").compareTo(minimum) >= 0);
    assertFalse(new BigDecimal("8.99").compareTo(minimum) >= 0);
  }

  @Test
  void bpscMockRejectsWrongDurationQuestionCountAndWrongSectionDistribution() {
    List<Map<String, Object>> paper = validBpscPaper();
    assertThrows(IllegalArgumentException.class, () -> bpsc.validateAssessment(paper, 149));
    assertThrows(IllegalArgumentException.class, () -> bpsc.validateAssessment(paper.subList(0, 149), 150));
    List<Map<String, Object>> wrongDistribution = new java.util.ArrayList<>(paper);
    wrongDistribution.set(0, bpscQuestion("GENERAL_STUDIES", "SCORED"));
    assertThrows(IllegalArgumentException.class, () -> bpsc.validateAssessment(wrongDistribution, 150));
  }

  @Test
  void bpscMockRejectsWrongQuestionTypeSectionPolicyAndUnsupportedSection() {
    List<Map<String, Object>> wrongType = new java.util.ArrayList<>(validBpscPaper());
    wrongType.set(0, Map.of(
        "question_type", "NUMERICAL",
        "section_code", "LANGUAGE_QUALIFYING",
        "section_result_policy", "QUALIFYING_ONLY",
        "options", List.of(Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"), Map.of("key", "D")),
        "marks", 1
    ));
    assertTrue(assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(wrongType, 150)).getMessage().contains("must be an MCQ"));

    List<Map<String, Object>> wrongPolicy = new java.util.ArrayList<>(validBpscPaper());
    wrongPolicy.set(0, bpscQuestion("LANGUAGE_QUALIFYING", "SCORED"));
    assertTrue(assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(wrongPolicy, 150)).getMessage().contains("QUALIFYING_ONLY"));

    List<Map<String, Object>> wrongSection = new java.util.ArrayList<>(validBpscPaper());
    wrongSection.set(0, bpscQuestion("OTHER", "SCORED"));
    assertTrue(assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(wrongSection, 150)).getMessage().contains("unsupported section"));
  }

  @Test
  void bpscMockRejectsMalformedOptionsAndNonOneMarkQuestions() {
    List<Map<String, Object>> extraOption = new java.util.ArrayList<>(validBpscPaper());
    extraOption.set(149, Map.of(
        "question_type", "MCQ",
        "section_code", "COMPUTER_SCIENCE",
        "section_result_policy", "SCORED",
        "options", List.of(Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"),
            Map.of("key", "D"), Map.of("key", "E")),
        "marks", 1
    ));
    assertTrue(assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(extraOption, 150)).getMessage().contains("exactly options A-D"));

    List<Map<String, Object>> missingOption = new java.util.ArrayList<>(validBpscPaper());
    missingOption.set(149, Map.of(
        "question_type", "MCQ",
        "section_code", "COMPUTER_SCIENCE",
        "section_result_policy", "SCORED",
        "options", List.of(Map.of("key", "A"), Map.of("key", "B"), Map.of("key", "C"),
            Map.of("key", "C")),
        "marks", 1
    ));
    assertTrue(assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(missingOption, 150)).getMessage().contains("choices A, B, C and D"));

    List<Map<String, Object>> wrongMarks = new java.util.ArrayList<>(validBpscPaper());
    wrongMarks.set(149, bpscQuestion("COMPUTER_SCIENCE", "SCORED", 2));
    assertTrue(assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(wrongMarks, 150)).getMessage().contains("one mark"));
  }

  @Test
  void bpscMockRequiresAnExplicitValidNumericOneMarkValueForEveryQuestion() {
    List<Map<String, Object>> missingMarks = new java.util.ArrayList<>(validBpscPaper());
    Map<String, Object> withoutMarks = new java.util.HashMap<>(missingMarks.get(149));
    withoutMarks.remove("marks");
    missingMarks.set(149, withoutMarks);
    assertTrue(assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(missingMarks, 150)).getMessage().contains("explicitly carry one mark"));

    List<Map<String, Object>> nullMarks = new java.util.ArrayList<>(validBpscPaper());
    Map<String, Object> withNullMarks = new java.util.HashMap<>(nullMarks.get(149));
    withNullMarks.put("marks", null);
    nullMarks.set(149, withNullMarks);
    assertTrue(assertThrows(IllegalArgumentException.class,
        () -> bpsc.validateAssessment(nullMarks, 150)).getMessage().contains("explicitly carry one mark"));

    for (Object invalid : List.of("", " ", "not-a-number", "NaN", "Infinity", 0, -1, 0.5, 1.01, 2)) {
      List<Map<String, Object>> invalidMarks = new java.util.ArrayList<>(validBpscPaper());
      Map<String, Object> question = new java.util.HashMap<>(invalidMarks.get(149));
      question.put("marks", invalid);
      invalidMarks.set(149, question);
      assertThrows(IllegalArgumentException.class,
          () -> bpsc.validateAssessment(invalidMarks, 150), "Must reject marks value: " + invalid);
    }

    List<Map<String, Object>> numericString = new java.util.ArrayList<>(validBpscPaper());
    Map<String, Object> validStringMarks = new java.util.HashMap<>(numericString.get(149));
    validStringMarks.put("marks", "1.000");
    numericString.set(149, validStringMarks);
    bpsc.validateAssessment(numericString, 150);
  }

  @Test
  void categoryMinimumsAreInformationalPercentagesAndDoNotInferCandidateCategoryOrPassFail() {
    List<Map<String, Object>> thresholds = bpsc.categoryMinimums();
    assertEquals(new BigDecimal("40"), thresholds.get(0).get("minimum_percent"));
    assertEquals(new BigDecimal("36.5"), thresholds.get(1).get("minimum_percent"));
    assertEquals(new BigDecimal("34"), thresholds.get(2).get("minimum_percent"));
    assertEquals(new BigDecimal("32"), thresholds.get(3).get("minimum_percent"));
    assertEquals(new BigDecimal("48.00"), thresholds.get(0).get("minimum_marks"));
    assertEquals(new BigDecimal("43.80"), thresholds.get(1).get("minimum_marks"));
    assertEquals(new BigDecimal("40.80"), thresholds.get(2).get("minimum_marks"));
    assertEquals(new BigDecimal("38.40"), thresholds.get(3).get("minimum_marks"));
    assertFalse(thresholds.get(0).containsKey("qualified"));
    assertFalse(thresholds.get(0).containsKey("candidate_category"));
  }

  @Test
  void resolverKeepsLegacyAsTheDefaultAndResolvesTheExactFrozenPolicyVersion() {
    AssessmentScoringPolicy bpscV2 = new AssessmentScoringPolicy() {
      @Override public String code() { return BpscTre2026ScoringPolicy.CODE; }
      @Override public int version() { return 2; }
      @Override public boolean isExplicitNotAttempted(Object response) { return false; }
      @Override public BigDecimal incorrectPenalty(Map<String,Object> question,BigDecimal marks,BigDecimal fraction) { return BigDecimal.ZERO; }
      @Override public BigDecimal unansweredPenalty(BigDecimal marks) { return BigDecimal.ZERO; }
      @Override public BigDecimal finalScore(BigDecimal earned,BigDecimal penalty) { return earned.subtract(penalty); }
    };
    AssessmentScoringPolicyResolver resolver =
        new AssessmentScoringPolicyResolver(List.of(legacy, bpsc, bpscV2));
    assertEquals(LegacyFractionalScoringPolicy.CODE, resolver.resolve(null).code());
    assertEquals(2,resolver.resolve("bpsc_tre_4_2026").version(),
        "New assessments should use the newest registered version.");
    assertEquals(1,resolver.resolve("bpsc_tre_4_2026",1).version(),
        "Existing attempts must continue using their pinned version.");
    assertEquals(2,resolver.resolve("bpsc_tre_4_2026",2).version());
    assertThrows(IllegalArgumentException.class, () -> resolver.resolve("bpsc_tre_4_2026",3),
        "An unavailable pinned version must fail closed, not silently use another version.");
    assertThrows(IllegalArgumentException.class, () -> resolver.resolve("UNKNOWN"));
  }


  @Test
  void resultMetadataComesFromTheExactResolvedScoringPolicyVersion() {
    AssessmentScoringPolicy bpscV2 = new AssessmentScoringPolicy() {
      @Override public String code() { return BpscTre2026ScoringPolicy.CODE; }
      @Override public int version() { return 2; }
      @Override public boolean isExplicitNotAttempted(Object response) { return false; }
      @Override public BigDecimal incorrectPenalty(
          Map<String,Object> question,BigDecimal marks,BigDecimal fraction) { return BigDecimal.ZERO; }
      @Override public BigDecimal unansweredPenalty(BigDecimal marks) { return BigDecimal.ZERO; }
      @Override public BigDecimal finalScore(BigDecimal earned,BigDecimal penalty) {
        return earned.subtract(penalty);
      }
      @Override public void populateResultMetadata(
          Map<String,Object> attempt,List<Map<String,Object>> scored,
          List<Map<String,Object>> qualifying) {
        attempt.put("language_minimum_score",new BigDecimal("12"));
      }
    };
    AssessmentScoringPolicyResolver resolver =
        new AssessmentScoringPolicyResolver(List.of(legacy,bpsc,bpscV2));
    Map<String,Object> attemptV1=new java.util.LinkedHashMap<>();
    attemptV1.put("final_score",new BigDecimal("90"));
    List<Map<String,Object>> qualifying=List.of(Map.of(
        "net_score",new BigDecimal("9"),"max_score",new BigDecimal("30")));
    resolver.resolve(BpscTre2026ScoringPolicy.CODE,1)
        .populateResultMetadata(attemptV1,List.of(),qualifying);
    assertEquals(new BigDecimal("9"),attemptV1.get("language_minimum_score"));
    Map<String,Object> attemptV2=new java.util.LinkedHashMap<>();
    resolver.resolve(BpscTre2026ScoringPolicy.CODE,2)
        .populateResultMetadata(attemptV2,List.of(),qualifying);
    assertEquals(new BigDecimal("12"),attemptV2.get("language_minimum_score"));
  }

  @Test
  void resolverRejectsDuplicateCodeAndVersionRegistrations() {
    IllegalStateException error=assertThrows(IllegalStateException.class,
        ()->new AssessmentScoringPolicyResolver(List.of(legacy,bpsc,bpsc)));
    assertTrue(error.getMessage().contains("Duplicate assessment scoring policy registered"));
  }

  private List<Map<String, Object>> validBpscPaper() {
    List<Map<String, Object>> paper = new java.util.ArrayList<>();
    for (int number = 1; number <= 150; number++) {
      String section = number <= 30 ? "LANGUAGE_QUALIFYING"
          : number <= 70 ? "GENERAL_STUDIES" : "COMPUTER_SCIENCE";
      paper.add(bpscQuestion(section, number <= 30 ? "QUALIFYING_ONLY" : "SCORED"));
    }
    return paper;
  }

  private Map<String, Object> bpscQuestion(String section, String policy) {
    return bpscQuestion(section, policy, 1);
  }

  private Map<String, Object> bpscQuestion(String section, String policy, int marks) {
    return Map.of(
        "question_type", "MCQ",
        "section_code", section,
        "section_result_policy", policy,
        "options", List.of(
            Map.of("key", "A"), Map.of("key", "B"),
            Map.of("key", "C"), Map.of("key", "D")),
        "marks", marks
    );
  }
}
