from __future__ import annotations

import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PAGE = ROOT / "apps/admin/app/content/assessment-course/page.tsx"


class AssessmentAdminScoringProfileContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = PAGE.read_text(encoding="utf-8")

    def test_legacy_scoring_remains_the_default_and_selectable(self):
        self.assertIn("scoring_policy_code: 'LEGACY_FRACTIONAL'", self.source)
        self.assertIn('<option value="LEGACY_FRACTIONAL">QuantaEdge standard / सामान्य</option>', self.source)
        self.assertIn('<option value="BPSC_TRE_4_2026">BPSC TRE-4.0 · Class 11–12 Computer Science</option>', self.source)

    def test_selecting_bpsc_profile_applies_notification_configuration(self):
        self.assertIn("key === 'scoring_policy_code'", self.source)
        self.assertIn("value === 'BPSC_TRE_4_2026'", self.source)
        self.assertIn("next.duration_minutes = 150", self.source)
        self.assertIn("next.marks_per_question = 1", self.source)
        self.assertIn("next.negative_marking_fraction = 0.33", self.source)
        self.assertIn("next.unanswered_mark = 0", self.source)

    def test_bpsc_mandated_configuration_cannot_be_overridden_in_admin_form(self):
        for field_id in ("duration", "marks", "negative", "unanswered"):
            self.assertRegex(
                self.source,
                rf'<input id=\{{\'{field_id}-\' \+ index\}}[^>]*disabled=\{{config\.scoring_policy_code === \'BPSC_TRE_4_2026\'}}',
                f"{field_id} must remain locked for the BPSC policy.",
            )

    def test_switching_existing_questions_to_bpsc_normalizes_every_question_to_one_mark(self):
        self.assertIn("pkg.questions = pkg.questions.map((question: Record<string, any>) => ({", self.source)
        self.assertIn("marks: 1", self.source)

    def test_bpsc_question_level_marks_are_locked_to_one(self):
        self.assertIn(
            "id={'q-marks-' + index + '-' + questionIndex} disabled={config.scoring_policy_code === 'BPSC_TRE_4_2026'}",
            self.source,
            "The admin must not be able to edit individual BPSC questions away from one mark.",
        )

    def test_bpsc_source_option_count_is_locked_to_a_through_d(self):
        self.assertIn(
            "disabled={config.scoring_policy_code === 'BPSC_TRE_4_2026' || (question.options || []).length <= 2}",
            self.source,
        )
        self.assertIn(
            "disabled={config.scoring_policy_code === 'BPSC_TRE_4_2026' || (question.options || []).length >= 5}",
            self.source,
        )

    def test_admin_is_told_about_section_structure_skip_semantics_and_human_review(self):
        for required in (
            "150 minutes", "150 one-mark MCQs", "30 Language qualifying questions",
            "40 General Studies", "80 Computer Science",
            "option E (Not Attempted)", "one-third deduction",
            "human review before release",
        ):
            self.assertIn(required, self.source)


if __name__ == "__main__":
    unittest.main()
