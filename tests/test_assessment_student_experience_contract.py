"""Customer-facing contract checks for timed assessment entry and safe exit."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


class AssessmentStudentExperienceContractTests(unittest.TestCase):
    def test_student_catalogue_exposes_policy_for_pre_start_instructions(self):
        controller = (ROOT / "services/api/src/main/java/com/quantaedge/api/AssessmentController.java").read_text(encoding="utf-8")
        client = (ROOT / "apps/web/app/student/tests/TestsClient.tsx").read_text(encoding="utf-8")

        self.assertIn("a.scoring_policy_code", controller)
        self.assertIn("scoring_policy_code?:string", client)
        self.assertIn("pendingTestStart.scoring_policy_code==='BPSC_TRE_4_2026'", client)
        for text in ("150 questions in 150 minutes", "at least 9/30 required",
                     "out of 120", "wrong or truly blank: −1/3",
                     "E (Not Attempted)", "Leaving the response empty is different"):
            self.assertIn(text, client)

    def test_bpsc_skip_choice_and_result_breakdown_are_consistent_on_web_and_android(self):
        controller = (ROOT / "services/api/src/main/java/com/quantaedge/api/AssessmentController.java").read_text(encoding="utf-8")
        web = (ROOT / "apps/web/app/student/tests/TestsClient.tsx").read_text(encoding="utf-8")
        android = (ROOT / "apps/android/app/src/main/java/com/quantaedge/android/ui/QuantaEdgeApp.kt").read_text(encoding="utf-8")
        android_widgets = (ROOT / "apps/android/app/src/main/java/com/quantaedge/android/ui/Widgets.kt").read_text(encoding="utf-8")

        self.assertIn('"key","E","label","Not Attempted (प्रयास नहीं किया)","notAttempted",true', controller)
        self.assertIn("option.notAttempted?t('Not Attempted (E)','प्रयास नहीं किया (E)')", web)
        self.assertIn('option.optBoolean("notAttempted")', android_widgets)
        self.assertIn('"BPSC_TRE_4_2026"', android)
        self.assertIn('"qualifying_sections"', android)
        self.assertIn('"category_minimums"', android)
        self.assertIn('"not_attempted_count"', android)
        self.assertIn('question.optBoolean("isNotAttempted")', android)
        self.assertIn('question.optBoolean("isBlank")', android)
        self.assertIn('question.isNotAttempted===true', web)
        self.assertIn('not_attempted_count', web)
        self.assertIn('metric.notAttempted++', android)
        self.assertIn('t("Not Attempted (E): ", "E से छोड़े: ")', android)
        self.assertIn('question.isNotAttempted', web)
        self.assertIn('var showBpscStartConfirm', android)
        self.assertIn('150 questions · 150 minutes', android)
        self.assertIn('The timer starts only after you confirm.', android)
        self.assertIn('Leaving the response blank attracts a one-third deduction.', android)

    def test_bpsc_skip_and_result_breakdown_are_present_in_android_customer_ui(self):
        android = (ROOT / "apps/android/app/src/main/java/com/quantaedge/android/ui/QuantaEdgeApp.kt").read_text(encoding="utf-8")
        widgets = (ROOT / "apps/android/app/src/main/java/com/quantaedge/android/ui/Widgets.kt").read_text(encoding="utf-8")
        web = (ROOT / "apps/web/app/student/tests/TestsClient.tsx").read_text(encoding="utf-8")

        self.assertIn('language = language,', android)
        self.assertIn('if (language == "en") "Not Attempted (E)" else "प्रयास नहीं किया (E)"', widgets)
        self.assertIn('val bpscTreResult = attempt.textAny("scoring_policy_code") == "BPSC_TRE_4_2026"', android)
        self.assertIn('t("Merit score: ", "मेरिट अंक: ")', android)
        self.assertIn('attempt.textAny("merit_score")', android)
        self.assertIn('attempt.textAny("merit_max_score")', android)
        for field in ("language_qualifying_score", "language_qualifying_max_score",
                      "language_minimum_score", "language_qualifies", "section_results",
                      "qualifying_sections", "category_minimums", "category_minimums_basis_note"):
            self.assertIn('"' + field + '"', android)
        self.assertIn('option.notAttempted?t(\'Not Attempted (E)\',\'प्रयास नहीं किया (E)\')', web)

    def test_android_assessment_save_submit_and_resume_are_course_scoped(self):
        android = (ROOT / "apps/android/app/src/main/java/com/quantaedge/android/ui/QuantaEdgeApp.kt").read_text(encoding="utf-8")
        start = android.index("fun submitAssessment()")
        end = android.index("fun refreshParentData()", start)
        submit = android[start:end]
        save_start = android.index("fun saveAssessmentAnswer(")
        save_end = android.index("fun submitAssessment()", save_start)
        save = android[save_start:save_end]

        self.assertNotIn('"/answers?courseId=" + attemptCourseId', submit)
        self.assertIn('"/submit?courseId=" + attemptCourseId', submit)
        self.assertIn('val deletedQuestionIds = assessmentAttempt.optJSONArray("questions")?.objectItems()', submit)
        self.assertIn('deletedQuestionIds.forEach { answers.remove(it) }', submit)
        self.assertIn('val safeAnswers = answers.toMap()', submit)
        self.assertIn('persistPendingAssessmentAnswers(assessmentAttempt, safeAnswers)', submit)
        self.assertLess(submit.index('deletedQuestionIds.forEach'), submit.index('val safeAnswers = answers.toMap()'))
        self.assertLess(submit.index('val safeAnswers = answers.toMap()'), submit.index('persistPendingAssessmentAnswers(assessmentAttempt, safeAnswers)'))

        self.assertLess(submit.index('persistPendingAssessmentAnswers('), submit.index('"/submit?courseId="'))
        helper_start = android.index("suspend fun persistPendingAssessmentAnswers(")
        helper_end = android.index("fun goBack()", helper_start)
        helper = android[helper_start:helper_end]
        self.assertIn('JSONObject().put("answers", payload)', helper)
        self.assertIn('"/answers?courseId=" + courseId', helper)
        back_start = android.index("fun goBack()")
        back_end = android.index("// Orientation controls navigation placement", back_start)
        back = android[back_start:back_end]
        self.assertIn('assessmentAttempt.textAny("status") == "IN_PROGRESS"', back)
        self.assertIn('persistPendingAssessmentAnswers(attemptSnapshot, pendingAnswerSnapshot)', back)
        self.assertLess(back.index('persistPendingAssessmentAnswers('), back.index('route = AppRoute.ASSESSMENTS'))
        self.assertIn('"/answers/" + questionId +', save)
        self.assertIn('?courseId=" + attemptCourseId', save)
        self.assertIn('"?courseId=" + localCourseId', android)
        self.assertIn('"/offline-package-token?courseId=" + attemptCourseId', submit)

    def test_question_navigator_is_compact_on_tablets_and_phones_without_removing_jump_access(self):
        client = (ROOT / "apps/web/app/student/tests/TestsClient.tsx").read_text(encoding="utf-8")
        css = (ROOT / "apps/web/app/student/tests/Tests.module.css").read_text(encoding="utf-8")

        self.assertIn("const [showQuestionNavigator,setShowQuestionNavigator]=useState(false)", client)
        self.assertIn("aria-expanded={showQuestionNavigator}", client)
        self.assertIn("setShowQuestionNavigator(false)", client)
        self.assertIn("aria-current={i===index?'step':undefined}", client)
        self.assertIn("@media(max-width:820px)", css)
        self.assertIn(".questionRail:not(.questionRailExpanded) .questionNumbers", css)
        self.assertIn(".questionRailToggle { display:inline-flex", css)
        self.assertIn("grid-template-columns:repeat(8,minmax(0,1fr))", css)
        self.assertIn("@media(max-width:480px)", css)
        self.assertIn("grid-template-columns:repeat(6,minmax(0,1fr))", css)
        self.assertIn("max-height:164px", css)

    def test_mobile_exam_controls_and_dialogs_fit_small_viewports_and_support_touch(self):
        css = (ROOT / "apps/web/app/student/tests/Tests.module.css").read_text(encoding="utf-8")

        self.assertIn("min-height:44px", css)
        self.assertIn("max-height:92dvh", css)
        self.assertIn("overflow-y:auto", css)
        self.assertIn("overscroll-behavior:contain", css)
        self.assertIn(".questionNumbers button:focus-visible", css)
        self.assertIn(".questionCodeBlock,.optionCodeBlock", css)
        self.assertIn("overflow-x:auto", css)
        self.assertIn("@media(prefers-reduced-motion:reduce)", css)

    def test_leaving_an_active_attempt_flushes_answers_before_clearing_it(self):
        client = (ROOT / "apps/web/app/student/tests/TestsClient.tsx").read_text(encoding="utf-8")
        start = client.index("async function closeAttempt()")
        end = client.index("\n  const noEnrolledCourses", start)
        close = client[start:end]

        self.assertIn("await flushSavedAnswers()", close)
        self.assertLess(close.index("await flushSavedAnswers()"), close.index("setAttempt(null)"))
        self.assertIn("Your test has not been closed", close)
        self.assertIn("attemptRef.current=null", close)
