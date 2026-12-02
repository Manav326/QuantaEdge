from __future__ import annotations

import copy
import json
import sys
import unittest
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parents[1] / "scripts"
sys.path.insert(0, str(SCRIPT_DIR))

from tre_source_corrections import (  # noqa: E402
    DEFAULT_CORRECTIONS_PATH,
    SourceCorrectionError,
    apply_source_question_corrections,
    load_source_corrections,
)


TRE1_PDF_SHA256 = "dbe1ad2dec6ba8625911e2044361a6a5233b8fd80f39dd51e3fe1de38d7052b4"


def source_inventory() -> dict:
    """Minimal real-identity fixture for the three page-verified TRE1 corrections."""
    return {
        "schema": "quantaedge.tre-question-source-inventory.v1",
        "papers": {
            "TRE 1.0": {
                "source_file": {"sha256": TRE1_PDF_SHA256},
                "questions": [
                    {
                        "source_question_number": "2",
                        "source_variants": {
                            "en": {"prompt_raw": "The value of", "options": []},
                            "hi": {"prompt_raw": "legacy encoded formula", "options": []},
                        },
                        "review_flags": ["HINDI_FONT_DETECTION_UNCERTAIN"],
                        "question_review_status": "PENDING_HUMAN_REVIEW",
                    },
                    {
                        "source_question_number": "4",
                        "source_variants": {
                            "en": {"prompt_raw": "Parichha Select the correct answer", "options": []},
                            "hi": {"prompt_raw": "legacy encoded Parichha", "options": []},
                        },
                        "source_locations": {
                            "en": {"pdf_page": 8, "column": "right"},
                            "hi": {"pdf_page": 9, "column": "right"},
                        },
                        "review_flags": ["HINDI_FONT_DETECTION_UNCERTAIN"],
                        "question_review_status": "PENDING_HUMAN_REVIEW",
                    },
                    {
                        "source_question_number": "108",
                        "source_variants": {
                            "en": {"prompt_raw": "Which of the following statements is/are correct?", "options": []},
                            "hi": {"prompt_raw": "legacy encoded Q108 stem", "options": []}
                        },
                        "source_locations": {
                            "en": {"pdf_page": 40, "column": "left"},
                            "hi": {"pdf_page": 41, "column": "left"}
                        },
                        "review_flags": [
                            "OPTIONS_NEED_REVIEW_EN",
                            "OPTIONS_NEED_REVIEW_HI",
                            "HINDI_FONT_DETECTION_UNCERTAIN"
                        ],
                        "question_review_status": "PENDING_HUMAN_REVIEW"
                    },
                    {
                        "source_question_number": "25",
                        "source_variants": {
                            "en": {
                                "prompt_raw": "Arrange thermal projects",
                                "options": [],
                            },
                            "hi": {
                                "prompt_raw": "legacy encoded thermal projects",
                                "options": [],
                            },
                        },
                        "source_locations": {
                            "en": {"pdf_page": 8, "column": "right"},
                            "hi": {"pdf_page": 9, "column": "right"},
                        },
                        "review_flags": [
                            "OPTIONS_NEED_REVIEW_EN",
                            "OPTIONS_NEED_REVIEW_HI",
                            "HINDI_FONT_DETECTION_UNCERTAIN",
                        ],
                        "question_review_status": "PENDING_HUMAN_REVIEW",
                    },
                ],
            }
        },
        "publication_state": "SOURCE_INVENTORY_ONLY_NOT_READY_FOR_STUDENT_DELIVERY",
    }


class TreSourceCorrectionsTest(unittest.TestCase):
    def test_default_registry_is_hashable_and_references_exact_tre1_series_a_pdf(self):
        registry, digest = load_source_corrections()
        self.assertTrue(DEFAULT_CORRECTIONS_PATH.is_file())
        self.assertEqual(
            "quantaedge.tre-source-question-corrections.v1", registry["schema"]
        )
        self.assertEqual(64, len(digest))
        paper = registry["source_papers"][0]
        self.assertEqual("TRE 1.0", paper["cycle"])
        self.assertEqual("A", paper["booklet_series"])
        self.assertEqual(TRE1_PDF_SHA256, paper["source_pdf_sha256"])

    def test_restores_both_q108_option_sets_from_the_exact_booklet_pages_without_approving_them(self):
        inventory = apply_source_question_corrections(source_inventory())
        q108 = next(
            row for row in inventory["papers"]["TRE 1.0"]["questions"]
            if str(row["source_question_number"]) == "108"
        )

        self.assertEqual(
            ["A", "B", "C", "D", "E"],
            [row["key"] for row in q108["source_variants"]["en"]["options"]],
        )
        self.assertEqual(
            ["A", "B", "C", "D", "E"],
            [row["key"] for row in q108["source_variants"]["hi"]["options"]],
        )
        self.assertEqual("More than one of the above",
                         q108["source_variants"]["en"]["options"][3]["text_i18n"])
        self.assertEqual("उपर्युक्त में से एक से अधिक",
                         q108["source_variants"]["hi"]["options"][3]["text_i18n"])
        self.assertEqual(40, q108["source_locations"]["en"]["pdf_page"])
        self.assertEqual(41, q108["source_locations"]["hi"]["pdf_page"])
        self.assertIn(
            "SOURCE_OPTIONS_RECONSTRUCTED_FROM_PAGE_IMAGE_REQUIRES_HUMAN_REVIEW",
            q108["review_flags"],
        )
        self.assertEqual("PENDING_HUMAN_REVIEW", q108["question_review_status"])
        self.assertEqual("APPLIED_REQUIRES_HUMAN_REVIEW", q108["source_correction"]["status"])

    def test_repairs_misbound_q4_and_missing_q25_options_with_page_provenance(self):
        inventory = apply_source_question_corrections(source_inventory())
        questions = {
            str(row["source_question_number"]): row
            for row in inventory["papers"]["TRE 1.0"]["questions"]
        }

        q2 = questions["2"]
        self.assertIn("(1 + 1/2)", q2["source_variants"]["en"]["prompt_i18n"])
        self.assertIn("MATH_STEM_RECONSTRUCTED_FROM_SOURCE_PAGE_REQUIRES_HUMAN_REVIEW", q2["review_flags"])

        q4 = questions["4"]
        self.assertIn("10% loss on selling price", q4["source_variants"]["en"]["prompt_i18n"])
        self.assertEqual("9 1/11%", q4["source_variants"]["en"]["options"][0]["text_i18n"])
        self.assertEqual(2, q4["source_locations"]["en"]["pdf_page"])
        self.assertEqual(3, q4["source_locations"]["hi"]["pdf_page"])

        q25 = questions["25"]
        self.assertIn("thermal power projects", q25["source_variants"]["en"]["prompt_i18n"])
        self.assertEqual(
            ["A", "B", "C", "D", "E"],
            [row["key"] for row in q25["source_variants"]["en"]["options"]],
        )
        self.assertEqual("2, 3, 4, 1", q25["source_variants"]["en"]["options"][2]["text_i18n"])
        self.assertEqual(8, q25["source_locations"]["en"]["pdf_page"])

        for question in questions.values():
            self.assertEqual("PENDING_HUMAN_REVIEW", question["question_review_status"])
            self.assertEqual(
                "APPLIED_REQUIRES_HUMAN_REVIEW",
                question["source_correction"]["status"],
            )
        self.assertEqual(
            "SOURCE_INVENTORY_ONLY_NOT_READY_FOR_STUDENT_DELIVERY",
            inventory["publication_state"],
        )

    def test_corrections_are_idempotent_and_do_not_duplicate_review_flags(self):
        once = apply_source_question_corrections(source_inventory())
        twice = apply_source_question_corrections(copy.deepcopy(once))
        self.assertEqual(once, twice)
        q25 = next(
            row for row in twice["papers"]["TRE 1.0"]["questions"]
            if row["source_question_number"] == "25"
        )
        self.assertEqual(
            len(q25["review_flags"]), len(set(q25["review_flags"]))
        )

    def test_changed_source_pdf_hash_fails_closed(self):
        inventory = source_inventory()
        inventory["papers"]["TRE 1.0"]["source_file"]["sha256"] = "0" * 64
        with self.assertRaisesRegex(SourceCorrectionError, "source PDF hash changed"):
            apply_source_question_corrections(inventory)

    def test_missing_question_identity_fails_closed(self):
        inventory = source_inventory()
        inventory["papers"]["TRE 1.0"]["questions"] = [
            row for row in inventory["papers"]["TRE 1.0"]["questions"]
            if row["source_question_number"] != "25"
        ]
        with self.assertRaisesRegex(SourceCorrectionError, "resolved to 0 rows"):
            apply_source_question_corrections(inventory)

    def test_duplicate_source_identity_fails_closed(self):
        inventory = source_inventory()
        inventory["papers"]["TRE 1.0"]["questions"].append(
            copy.deepcopy(inventory["papers"]["TRE 1.0"]["questions"][0])
        )
        with self.assertRaisesRegex(SourceCorrectionError, "resolved to 2 rows"):
            apply_source_question_corrections(inventory)


if __name__ == "__main__":
    unittest.main()
