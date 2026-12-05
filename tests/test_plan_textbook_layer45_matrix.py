import json
import tempfile
import unittest
from pathlib import Path

from scripts.plan_textbook_layer45_matrix import BOOKS, BOOK_PAIRS, pair_complete, plan_matrix


class TextbookLayer45MatrixTests(unittest.TestCase):
    def test_all_class_resume_creates_eight_paired_book_jobs_not_sixteen_language_jobs(self):
        planned = plan_matrix("push", "[resume-visual-layers-4-5-classes-6-8]")
        self.assertEqual(8, len(planned))
        self.assertEqual({"6": 2, "7": 3, "8": 3}, {
            grade: sum(row["class_no"] == grade for row in planned) for grade in ("6", "7", "8")
        })
        for row in planned:
            ids = row["book_ids_csv"].split(",")
            self.assertEqual(2, len(ids))
            self.assertEqual(2, len(row["source_slugs_csv"].split(",")))
            self.assertTrue(any("-english-" in item for item in ids))
            self.assertTrue(any("-hindi-" in item for item in ids))
            self.assertTrue(row["book_pair_id"].endswith("-bilingual"))

    def test_single_class_resume_only_schedules_that_class_as_language_pairs(self):
        planned = plan_matrix("workflow_dispatch", class_no="7", analysis_mode="resume_layers_4_5")
        self.assertEqual(3, len(planned))
        self.assertTrue(all(row["class_no"] == "7" and len(row["book_ids_csv"].split(",")) == 2 for row in planned))

    def test_coordinator_dispatches_one_all_class_run(self):
        planned = plan_matrix("workflow_dispatch", class_no="all", analysis_mode="resume_layers_4_5")
        self.assertEqual(8, len(planned))

    def test_class_specific_markers_are_pair_sharded(self):
        self.assertEqual(2, len(plan_matrix("push", "[resume-visual-layers-4-5-class-6]")))
        self.assertEqual(3, len(plan_matrix("push", "[resume-visual-layers-4-5-class-7]")))
        self.assertEqual(3, len(plan_matrix("push", "[resume-visual-layers-4-5-class-8]")))
        self.assertEqual(6, len(plan_matrix("push", "[resume-visual-layers-4-5-classes-7-8]")))

    def test_all_processing_modes_schedule_exact_bilingual_pairs(self):
        for mode in ("prepare_only", "analyze_all", "resume_preparation", "resume_layers_4_5"):
            with self.subTest(mode=mode):
                planned = plan_matrix("workflow_dispatch", class_no="8", analysis_mode=mode)
                self.assertEqual(3, len(planned))
                self.assertTrue(all(row["class_no"] == "8" for row in planned))
                self.assertTrue(all(len(row["book_ids_csv"].split(",")) == 2 for row in planned))
                self.assertTrue(all(row["book_pair_id"].endswith("-bilingual") for row in planned))
        rebuilt = plan_matrix("push", "[analyze-all-visual-layers-4-5-class-7]")
        self.assertEqual(3, len(rebuilt))
        self.assertTrue(all(row["class_no"] == "7" and len(row["book_ids_csv"].split(",")) == 2 for row in rebuilt))

    def test_pair_with_only_summary_ledgers_is_not_skipped_without_full_source_crosswalk(self):
        pair = next(item for item in BOOK_PAIRS if item["class_no"] == "6" and item["book_label"] == "Science")
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            for book_id, slug in zip(pair["book_ids_csv"].split(","), pair["source_slugs_csv"].split(","), strict=True):
                ledger_path = root / "data" / "textbook-content-pipeline" / "class-6" / "books" / slug / "coverage-ledger.v1.json"
                index_path = root / "data" / "textbook-visuals" / slug / "visual-pipeline-index.v1.json"
                ledger_path.parent.mkdir(parents=True)
                index_path.parent.mkdir(parents=True)
                rel = ledger_path.relative_to(root).as_posix()
                sha = "a" * 64
                ledger_path.write_text(json.dumps({
                    "schema_version": "quantaedge.textbook-coverage-ledger.v1",
                    "ledger_status": "COMPLETE",
                    "source": {"source_book_id": book_id, "source_pdf_sha256": sha},
                    "summary": {"unresolved_count": 0},
                }), encoding="utf-8")
                index_path.write_text(json.dumps({
                    "source_book_id": book_id, "source_pdf_sha256": sha,
                    "layers": {"5": "COMPLETE"}, "coverage_ledger_path": rel,
                }), encoding="utf-8")
            # A summary flag is insufficient: source extraction, raw/effective analysis,
            # asset hashes and the complete page/asset crosswalk must also validate.
            self.assertFalse(pair_complete(root, pair))
            remaining = plan_matrix(
                "workflow_dispatch", class_no="all", analysis_mode="resume_layers_4_5",
                repo_root=root, skip_completed=True,
            )
            self.assertEqual(8, len(remaining))
            self.assertIn(pair["book_pair_id"], {x["book_pair_id"] for x in remaining})

    def test_matrix_output_uses_github_include_envelope(self):
        planner = (Path(__file__).resolve().parents[1] / "scripts" / "plan_textbook_layer45_matrix.py").read_text(encoding="utf-8")
        self.assertIn('json.dumps({"include": matrix}, separators=(",", ":"))', planner)

    def test_unknown_events_do_not_start_workers(self):
        self.assertEqual([], plan_matrix("push", "unmarked commit"))
        self.assertEqual([], plan_matrix("schedule"))
        self.assertEqual(16, len(BOOKS))
        self.assertEqual(8, len(BOOK_PAIRS))


    def test_exact_pair_selection_returns_only_that_bilingual_pair(self):
        planned = plan_matrix(
            "workflow_dispatch",
            class_no="7",
            analysis_mode="analyze_all",
            book_pair_id="class7-maths-part2-bilingual",
        )
        self.assertEqual(1, len(planned))
        self.assertEqual("class7-maths-part2-bilingual", planned[0]["book_pair_id"])
        self.assertEqual(
            ["ncert-c7-english-gegp2", "ncert-c7-hindi-ghgp2"],
            planned[0]["book_ids_csv"].split(","),
        )

    def test_exact_pair_selection_rejects_a_pair_from_another_class(self):
        with self.assertRaisesRegex(ValueError, "not part of the selected class scope"):
            plan_matrix(
                "workflow_dispatch",
                class_no="7",
                analysis_mode="analyze_all",
                book_pair_id="class8-science-bilingual",
            )

    def test_all_pair_selection_preserves_all_pairs_in_selected_class(self):
        planned = plan_matrix(
            "workflow_dispatch",
            class_no="6",
            analysis_mode="prepare_only",
            book_pair_id="all",
        )
        self.assertEqual(2, len(planned))
        self.assertEqual(
            {"class6-science-bilingual", "class6-maths-bilingual"},
            {item["book_pair_id"] for item in planned},
        )


if __name__ == "__main__":
    unittest.main()
