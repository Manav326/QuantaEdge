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

    def test_leaving_an_active_attempt_flushes_answers_before_clearing_it(self):
        client = (ROOT / "apps/web/app/student/tests/TestsClient.tsx").read_text(encoding="utf-8")
        start = client.index("async function closeAttempt()")
        end = client.index("\n  const noEnrolledCourses", start)
        close = client[start:end]

        self.assertIn("await flushSavedAnswers()", close)
        self.assertLess(close.index("await flushSavedAnswers()"), close.index("setAttempt(null)"))
        self.assertIn("Your test has not been closed", close)
        self.assertIn("attemptRef.current=null", close)
