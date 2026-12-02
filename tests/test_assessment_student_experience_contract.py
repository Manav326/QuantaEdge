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
        self.assertIn('question.isNotAttempted', web)
        self.assertIn('var showBpscStartConfirm', android)
        self.assertIn('150 questions · 150 minutes', android)
        self.assertIn('The timer starts only after you confirm.', android)
        self.assertIn('Leaving the response blank attracts a one-third deduction.', android)

    def test_android_assessment_save_submit_and_resume_are_course_scoped(self):
        android = (ROOT / "apps/android/app/src/main/java/com/quantaedge/android/ui/QuantaEdgeApp.kt").read_text(encoding="utf-8")
        start = android.index("fun submitAssessment()")
        end = android.index("fun refreshParentData()", start)
        submit = android[start:end]
        save_start = android.index("fun saveAssessmentAnswer(")
        save_end = android.index("fun submitAssessment()", save_start)
        save = android[save_start:save_end]

        self.assertIn('"/answers?courseId=" + attemptCourseId', submit)
        self.assertIn('"/submit?courseId=" + attemptCourseId', submit)
        self.assertIn('JSONObject().put("answers", pendingAnswers)', submit)
        self.assertLess(submit.index('put("answers", pendingAnswers)'), submit.index('"/submit?courseId="'))
        self.assertIn('"/answers/" + questionId +', save)
        self.assertIn('?courseId=" + attemptCourseId', save)
        self.assertIn('"?courseId=" + localCourseId', android)
        self.assertIn('"/offline-package-token?courseId=" + attemptCourseId', submit)

    def test_leaving_an_active_attempt_flushes_answers_before_clearing_it(self):
        client = (ROOT / "apps/web/app/student/tests/TestsClient.tsx").read_text(encoding="utf-8")
        start = client.index("async function closeAttempt()")
        end = client.index("\n  const noEnrolledCourses", start)
        close = client[start:end]

        self.assertIn("await flushSavedAnswers()", close)
        self.assertLess(close.index("await flushSavedAnswers()"), close.index("setAttempt(null)"))
        self.assertIn("Your test has not been closed", close)
        self.assertIn("attemptRef.current=null", close)
