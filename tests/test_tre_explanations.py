from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "scripts" / "import_tre4_course.py"
SPEC = importlib.util.spec_from_file_location("import_tre4_course_explanations_test", SCRIPT)
assert SPEC and SPEC.loader
import_tre4_course = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(import_tre4_course)


class TreExplanationRegistryTests(unittest.TestCase):
    def setUp(self):
        self.registry, self.registry_sha256 = import_tre4_course.load_explanation_registry()

    def key(self, question_number: str, answer: str):
        return {
            "answer": answer,
            "question_number": question_number,
            "cycle": "TRE 1.0",
            "booklet_series": "A",
            "document_title": "TRE 1.0 adopted final key, Series A",
            "document_status": "FINAL",
            "source_url": "https://example.invalid/final-key",
            "adopted_as_final": True,
            "note": "",
        }

    def test_verified_tre1_page_two_explanations_are_bilingual_and_linked_to_final_keys(self):
        entries = self.registry["entries"]
        self.assertGreaterEqual(len(entries), 6, "The six source-verified baseline proposals must remain present; the registry is expected to grow.")
        self.assertEqual(
            ["1", "2", "3", "4", "5", "6"],
            [entry["source_question_number"] for entry in entries[:6]],
        )
        for entry in entries[:6]:
            proposal = import_tre4_course.explanation_for(
                self.registry,
                "TRE 1.0",
                entry["source_question_number"],
                entry["source_pdf_sha256"],
                self.key(entry["source_question_number"], entry["final_key_answer"]),
            )
            self.assertIsNotNone(proposal)
            self.assertTrue(proposal["explanation"]["en"].strip())
            self.assertTrue(proposal["explanation"]["hi"].strip())
            self.assertEqual("PROPOSED_PENDING_HUMAN_REVIEW", proposal["status"])
            self.assertEqual(2, proposal["source_pages"]["en"])
            self.assertEqual(3, proposal["source_pages"]["hi"])
        self.assertEqual(64, len(self.registry_sha256))

    def test_explanation_is_rejected_when_it_does_not_match_the_official_key(self):
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "does not match the adopted final key"):
            import_tre4_course.explanation_for(
                self.registry, "TRE 1.0", "4",
                "dbe1ad2dec6ba8625911e2044361a6a5233b8fd80f39dd51e3fe1de38d7052b4",
                self.key("4", "B"),
            )

    def test_explanation_is_rejected_when_the_paper_hash_changes(self):
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "different source PDF"):
            import_tre4_course.explanation_for(
                self.registry, "TRE 1.0", "4", "0" * 64, self.key("4", "A")
            )

    def test_snapshot_contains_explanation_but_keeps_approval_pending(self):
        proposal = import_tre4_course.explanation_for(
            self.registry,
            "TRE 1.0",
            "4",
            "dbe1ad2dec6ba8625911e2044361a6a5233b8fd80f39dd51e3fe1de38d7052b4",
            self.key("4", "A"),
        )
        question = {
            "source_question_number": "4",
            "section_code": "GENERAL_STUDIES",
            "source_variants": {
                "en": {
                    "prompt_i18n": "10% loss on selling price is what percent loss on cost price?",
                    "options": [
                        {"key": "A", "raw_text": "9 1/11%", "text_i18n": "9 1/11%"},
                        {"key": "B", "raw_text": "9 2/11%", "text_i18n": "9 2/11%"},
                    ],
                },
                "hi": {
                    "prompt_i18n": "विक्रय मूल्य पर 10% की हानि, लागत मूल्य पर कितने प्रतिशत की हानि है?",
                    "options": [
                        {"key": "A", "raw_text": "9 1/11%", "text_i18n": "9 1/11%"},
                        {"key": "B", "raw_text": "9 2/11%", "text_i18n": "9 2/11%"},
                    ],
                },
            },
            "source_locations": {"en": {"pdf_page": 2}, "hi": {"pdf_page": 3}},
            "review_flags": ["HINDI_FONT_DETECTION_UNCERTAIN"],
        }
        snapshot = import_tre4_course.build_question_snapshot(
            question,
            "TRE 1.0",
            "data/TRE-Papres/sources/BPSC_TRE1_0_COMPUTER_11_12 by csestudy247.pdf",
            "dbe1ad2dec6ba8625911e2044361a6a5233b8fd80f39dd51e3fe1de38d7052b4",
            self.key("4", "A"),
            proposal,
        )
        self.assertIn("cost price", snapshot["explanation"])
        self.assertIn("लागत मूल्य", snapshot["explanation_i18n"]["hi"])
        self.assertEqual("STEPWISE", snapshot["explanation_solution_mode"])
        self.assertEqual("PENDING_HUMAN_REVIEW", snapshot["explanation_review_status"])
        self.assertEqual("PROPOSED_PENDING_HUMAN_REVIEW", snapshot["explanation_provenance"]["status"])
        self.assertEqual("A", snapshot["answer_payload"]["value"])
        self.assertEqual("PENDING_HUMAN_REVIEW", snapshot["question_review_status"])


if __name__ == "__main__":
    unittest.main()
