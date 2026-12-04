import hashlib
import json
import tempfile
import unittest
from pathlib import Path

from scripts.plan_textbook_layer45_matrix import BOOKS, BOOK_PAIRS
from scripts.report_textbook_pair_progress import build_report, read_json_fields, render_markdown


class TextbookPairProgressReportTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.pair = next(item for item in BOOK_PAIRS if item["class_no"] == "6" and item["book_label"] == "Science")

    def write_json(self, path, value):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    def mark_book_complete(self, book_id, slug, sha="a" * 64):
        source = next(item for item in BOOKS if item["book_id"] == book_id)
        grade = source["class_no"]
        language = "english" if "english" in book_id else "hindi"
        visual = self.root / "data" / "textbook-visuals" / slug
        layer = self.root / "data" / "textbook-content-pipeline" / f"class-{grade}" / "books" / slug
        extraction = self.root / "data" / "textbook-extractions" / f"class-{grade}" / language / "pages"
        extraction.mkdir(parents=True)
        text_name = f"{sha}.jsonl"
        self.write_json(extraction / f"{sha}.manifest.json", {
            "schema_version": 1, "book_id": book_id, "class": grade, "language": language,
            "scope": "SUBJECT_BOOK", "content_state": "DRAFT_EXTRACTION_ONLY_REQUIRES_REVIEW",
            "original_book_sha256": sha, "asset_pdf_sha256": sha, "page_count": 1, "completed_pages": 1, "text_jsonl": text_name,
        })
        (extraction / text_name).write_text(json.dumps({
            "schema_version": 1, "book_id": book_id, "original_book_sha256": sha, "asset_pdf_sha256": sha,
            "source_book_page_number": 1, "language": language, "scope": "SUBJECT_BOOK", "text": "source page",
        }) + "\n", encoding="utf-8")

        asset_rows = [
            {"asset_id": f"asset-{i}", "kind": "page_preview", "asset_sha256": str(i) * 64,
             "source_pdf_sha256": sha, "source_pdf_page_number": 1, "asset_path": f"page-{i}.jpg"}
            for i in range(1, 6)
        ]
        raw_rel = f"data/textbook-visuals/{slug}/visual-analysis-qwen2.5vl-3b.v1.json"
        effective_rel = f"data/textbook-content-pipeline/class-{grade}/books/{slug}/visual-analysis-effective.v1.json"
        ledger_rel = f"data/textbook-content-pipeline/class-{grade}/books/{slug}/coverage-ledger.v1.json"
        raw_results = [
            {"asset_id": a["asset_id"], "asset_sha256": a["asset_sha256"], "source_book_id": book_id,
             "source_pdf_sha256": sha, "source_pdf_page_number": 1, "model": "qwen2.5vl:3b",
             "prompt_version": "visual-analysis-prompt-v2", "analysis_status": "DRAFT_REQUIRES_REVIEW",
             "analysis": {"visual_summary": "review-only draft"}, "human_review_required": True, "publication_allowed": False}
            for a in asset_rows
        ]
        raw = {
            "schema_version": "quantaedge.visual-analysis.v1", "source_book_id": book_id,
            "source_pdf_sha256": sha, "model": "qwen2.5vl:3b", "prompt_version": "visual-analysis-prompt-v2",
            "summary": {"assets_eligible": 5, "assets_analyzed": 5, "assets_failed": 0, "assets_remaining": 0, "assets_completion_percent": 100.0},
            "results": raw_results,
        }
        raw_path = self.root / raw_rel
        self.write_json(visual / "visual-inventory.v1.json", {
            "schema_version": "quantaedge.visual-inventory.v1",
            "source": {"book_id": book_id, "pdf_sha256": sha, "class": grade, "language": language},
            "assets": asset_rows,
        })
        self.write_json(raw_path, raw)
        raw_digest = hashlib.sha256(raw_path.read_bytes()).hexdigest()
        self.write_json(self.root / effective_rel, {
            "schema_version": "quantaedge.visual-analysis-effective.v1", "source_book_id": book_id,
            "source_pdf_sha256": sha, "raw_analysis_path": raw_rel, "raw_analysis_sha256": raw_digest,
            "model": "qwen2.5vl:3b", "prompt_version": "visual-analysis-prompt-v2",
            "results": [
                {"asset_id": a["asset_id"], "asset_sha256": a["asset_sha256"],
                 "analysis_status": "ANALYZED_REQUIRES_HUMAN_REVIEW",
                 "effective_analysis": {"visual_summary": "review-only draft"}}
                for a in asset_rows
            ],
        })
        self.write_json(self.root / ledger_rel, {
            "schema_version": "quantaedge.textbook-coverage-ledger.v1", "ledger_status": "COMPLETE",
            "source": {"source_book_id": book_id, "source_pdf_sha256": sha},
            "summary": {
                "source_pdf_page_count": 1, "pages_with_unresolved_text": 0, "unresolved_count": 0,
                "missing_visual_analyses": 0, "failed_visual_analyses": 0, "orphan_analysis_results": 0,
                "eligible_visual_asset_rows": 5, "successful_visual_analyses": 5,
                "analysis_model": "qwen2.5vl:3b", "analysis_prompt_version": "visual-analysis-prompt-v2",
            },
            "pages": [{"source_pdf_page_number": 1}],
            "visuals": [{"asset_id": a["asset_id"], "asset_sha256": a["asset_sha256"],
                         "analysis_status": "ANALYZED_REQUIRES_HUMAN_REVIEW"} for a in asset_rows],
        })
        self.write_json(visual / "visual-pipeline-index.v1.json", {
            "schema_version": "quantaedge.textbook-content-pipeline-index.v1",
            "source_book_id": book_id, "book_slug": slug, "source_pdf_sha256": sha,
            "layers": {"1": "COMPLETE", "2": "COMPLETE", "3": "COMPLETE", "4": "COMPLETE", "5": "COMPLETE"},
            "analysis_path": raw_rel, "effective_analysis_path": effective_rel, "coverage_ledger_path": ledger_rel,
        })

    def test_large_checkpoint_summary_can_be_read_without_decoding_the_result_payload(self):
        path = self.root / "large-checkpoint.json"
        expected = {
            "schema_version": "quantaedge.visual-analysis.v1",
            "source_book_id": "book-id",
            "source_pdf_sha256": "a" * 64,
            "summary": {"assets_eligible": 100, "assets_analyzed": 25, "assets_failed": 2},
        }
        path.write_text(json.dumps({**expected, "results": [], "unused_payload": "x" * 500_000}), encoding="utf-8")
        fields, error = read_json_fields(
            path, ["schema_version", "source_book_id", "source_pdf_sha256", "summary"],
            max_prefix_bytes=128 * 1024,
        )
        self.assertIsNone(error)
        self.assertEqual(expected["source_book_id"], fields["source_book_id"])
        self.assertEqual(expected["summary"], fields["summary"])

    def test_report_groups_classes_and_pairs_and_never_claims_empty_repo_complete(self):
        report = build_report(self.root)
        self.assertEqual("NOT_STARTED", report["overall"]["status"])
        self.assertTrue(report.get("as_of", "").endswith("Z"))
        self.assertEqual(8, report["overall"]["subject_book_pairs_total"])
        self.assertEqual(["6", "7", "8"], [item["class_no"] for item in report["classes"]])
        class6 = report["classes"][0]
        self.assertEqual(2, class6["subject_book_pairs_total"])
        self.assertEqual("Science", class6["pairs"][0]["subject_book_label"])
        markdown = render_markdown(report)
        self.assertIn("## Class 6", markdown)
        self.assertIn("English edition", markdown)
        self.assertIn("Hindi edition", markdown)
        self.assertIn("Completion rule", markdown)
        self.assertIn("Per-source-book, per-layer timing", markdown)
        self.assertIn("Started (UTC)", markdown)
        self.assertIn("Completed (UTC)", markdown)
        first_edition = class6["pairs"][0]["languages"][0]
        self.assertEqual(list(range(9)), [row["layer"] for row in first_edition["layer_timings"]])
        self.assertTrue(all("started_at" in row and "completed_at" in row for row in first_edition["layer_timings"]))
        self.assertIs(report["publication_allowed"], False)

    def test_pair_only_completes_when_both_language_ledgers_and_indexes_match(self):
        ids = self.pair["book_ids_csv"].split(",")
        slugs = self.pair["source_slugs_csv"].split(",")
        for book_id, slug in zip(ids, slugs, strict=True):
            self.mark_book_complete(book_id, slug)
        report = build_report(self.root)
        pair = next(item for item in report["classes"][0]["pairs"] if item["book_pair_id"] == self.pair["book_pair_id"])
        self.assertEqual("COMPLETE", pair["status"])
        self.assertEqual(2, pair["verified_language_editions"])
        self.assertEqual(10, pair["combined_analysis"]["eligible_assets"])
        self.assertEqual(10, pair["combined_analysis"]["analyzed_assets"])
        self.assertEqual(100.0, pair["combined_analysis"]["completion_percent"])
        self.assertTrue(all(item["coverage"]["verified_complete"] for item in pair["languages"]))

    def test_each_source_book_reports_all_nine_layers_and_never_invents_legacy_durations(self):
        ids = self.pair["book_ids_csv"].split(",")
        slugs = self.pair["source_slugs_csv"].split(",")
        for book_id, slug in zip(ids, slugs, strict=True):
            self.mark_book_complete(book_id, slug)
        report = build_report(self.root)
        pair = next(item for item in report["classes"][0]["pairs"] if item["book_pair_id"] == self.pair["book_pair_id"])
        self.assertEqual(2, len(pair["languages"]))
        for edition in pair["languages"]:
            rows = edition.get("layer_timings")
            self.assertEqual(list(range(9)), [row["layer"] for row in rows])
            self.assertEqual("COMPLETE", rows[0]["status"], "A valid whole-book extraction manifest must report Layer 0 as COMPLETE.")
            for row in rows:
                self.assertIn("actual_elapsed_seconds", row)
                self.assertIn("estimated_total_seconds", row)
                self.assertIn("estimated_remaining_seconds", row)
                self.assertIn("last_progress_at", row)
                # This fixture has no historical timers; file creation dates are not runtime.
                self.assertIsNone(row["actual_elapsed_seconds"])
                self.assertIsNone(row["estimated_total_seconds"])
                self.assertIsNone(row["estimated_remaining_seconds"])
        markdown = render_markdown(report)
        self.assertIn("Per-source-book, per-layer timing", markdown)
        self.assertIn("Not recorded", markdown)
        self.assertIn("model-seconds, not wall-clock time", markdown)

    def test_running_layer_uses_median_of_two_completed_same_class_samples(self):
        ids = self.pair["book_ids_csv"].split(",")
        slugs = self.pair["source_slugs_csv"].split(",")
        for elapsed, book_id, slug in zip((10, 20), ids, slugs, strict=True):
            self.mark_book_complete(book_id, slug)
            extraction = self.root / "data" / "textbook-extractions" / "class-6" / (
                "english" if "english" in book_id else "hindi"
            ) / "pages"
            manifest_path = next(extraction.glob(f"*.manifest.json"))
            manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
            manifest["timing"] = {
                "layer": 0,
                "status": "COMPLETE",
                "started_at": "2026-12-04T10:00:00Z",
                "completed_at": "2026-12-04T10:00:20Z",
                "total_elapsed_seconds": elapsed,
                "timing_basis": "measured extraction",
            }
            self.write_json(manifest_path, manifest)

        maths_source = next(
            item for item in BOOKS
            if item["class_no"] == "6"
            and item["book_id"] == "ncert-c6-english-fegp1"
        )
        running_dir = self.root / "data" / "textbook-extractions" / "class-6" / "english" / "pages"
        running_sha = "c" * 64
        self.write_json(running_dir / f"{running_sha}.manifest.json", {
            "schema_version": 1,
            "book_id": maths_source["book_id"],
            "class": 6,
            "language": "english",
            "scope": "SUBJECT_BOOK",
            "content_state": "DRAFT_EXTRACTION_ONLY_REQUIRES_REVIEW",
            "original_book_sha256": running_sha,
            "page_count": 2,
            "completed_pages": 0,
            "text_jsonl": f"{running_sha}.jsonl",
            "timing": {
                "layer": 0,
                "status": "RUNNING",
                "started_at": "2026-12-04T10:00:00Z",
                "timing_basis": "measured extraction in progress",
            },
        })

        report = build_report(self.root)
        maths_pair = next(
            item for item in report["classes"][0]["pairs"]
            if item["subject_book_label"] == "Maths"
        )
        english = next(item for item in maths_pair["languages"] if item["language"] == "english")
        extraction_timing = english["layer_timings"][0]
        self.assertEqual("RUNNING", extraction_timing["status"])
        self.assertEqual(2, extraction_timing["historical_sample_count"])
        self.assertEqual(15.0, extraction_timing["estimated_total_seconds"])
        self.assertEqual(15.0, extraction_timing["estimated_remaining_seconds"])
        self.assertIn("Median of 2 measured completed runs", extraction_timing["estimate_basis"])

    def test_measured_timing_is_reported_for_all_nine_layers(self):
        book_id = self.pair["book_ids_csv"].split(",")[0]
        slug = self.pair["source_slugs_csv"].split(",")[0]
        self.mark_book_complete(book_id, slug)
        source = next(item for item in BOOKS if item["book_id"] == book_id)
        grade = source["class_no"]
        language = "english"
        extraction = self.root / "data" / "textbook-extractions" / f"class-{grade}" / language / "pages"
        manifest_path = next(extraction.glob("*.manifest.json"))
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        manifest["timing"] = {"layer": 0, "status": "COMPLETE", "started_at": "2026-12-04T10:00:00Z",
                              "completed_at": "2026-12-04T10:00:10Z", "attempt_elapsed_seconds": 10,
                              "total_elapsed_seconds": 20, "timing_basis": "measured extraction"}
        self.write_json(manifest_path, manifest)

        visual = self.root / "data" / "textbook-visuals" / slug
        inventory_path = visual / "visual-inventory.v1.json"
        inventory = json.loads(inventory_path.read_text(encoding="utf-8"))
        inventory = {"schema_version": inventory["schema_version"],
                     "timing": {"layer": 1, "status": "COMPLETE", "started_at": "2026-12-04T10:00:10Z",
                                "completed_at": "2026-12-04T10:00:15Z", "attempt_elapsed_seconds": 5,
                                "total_elapsed_seconds": 5, "timing_basis": "measured inventory"},
                     "source": inventory.get("source"),
                     "summary": {"pages_scanned": 1}, "assets": inventory.get("assets", [])}
        self.write_json(inventory_path, inventory)

        candidate_dir = self.root / "data" / "textbook-visual-candidates-v3" / slug
        self.write_json(candidate_dir / "summary.v3.json", {"summary": {"candidate_pool_count": 5, "selected_candidate_count": 5}})
        bundle_index_path = candidate_dir / "bundle-index.v3.json"
        self.write_json(bundle_index_path, {"layer_timings": {
            "2": {"layer": 2, "status": "COMPLETE", "attempt_elapsed_seconds": 4, "cumulative_elapsed_seconds": 4, "timing_basis": "measured candidates"},
            "3": {"layer": 3, "status": "COMPLETE", "attempt_elapsed_seconds": 3, "cumulative_elapsed_seconds": 3, "timing_basis": "measured catalogue"},
        }})

        raw_path = visual / "visual-analysis-qwen2.5vl-3b.v1.json"
        raw = json.loads(raw_path.read_text(encoding="utf-8"))
        raw_results = raw.pop("results")
        # Keep root timing metadata before the potentially large results array, matching
        # the production checkpoint's bounded-prefix reader contract.
        raw = {
            **{key: value for key, value in raw.items() if key not in {"results", "summary"}},
            "layer_status": "COMPLETE", "started_at": "2026-12-04T10:00:22Z",
            "attempt_started_at": "2026-12-04T10:00:22Z", "completed_at": "2026-12-04T10:00:30Z",
            "elapsed_seconds_this_attempt": 8,
            "summary": {**raw["summary"], "duration_sample_count": 5, "total_model_seconds_recorded": 7,
                        "estimated_model_seconds_remaining": 0},
            "results": raw_results,
        }
        self.write_json(raw_path, raw)

        ledger_path = self.root / "data" / "textbook-content-pipeline" / f"class-{grade}" / "books" / slug / "coverage-ledger.v1.json"
        ledger = json.loads(ledger_path.read_text(encoding="utf-8"))
        ledger = {"schema_version": ledger["schema_version"],
                  "timing": {"layer": 5, "status": "COMPLETE", "started_at": "2026-12-04T10:00:30Z",
                             "completed_at": "2026-12-04T10:00:32Z", "attempt_elapsed_seconds": 2,
                             "total_elapsed_seconds": 2, "timing_basis": "measured ledger"},
                  **{key: value for key, value in ledger.items() if key != "schema_version"}}
        self.write_json(ledger_path, ledger)

        l68_dir = ledger_path.parent / "layers-6-8" / "qwen3.5-4b-sha1234-v5"
        self.write_json(l68_dir / "layers-6-8-run-manifest.v1.json", {
            "source_book_id": book_id, "source_pdf_sha256": "a" * 64,
            "layers": {"6": "NEEDS_REVIEW", "7": "NEEDS_REVIEW", "8": "NEEDS_REVIEW"},
            "segments_total": 4, "segments_completed": 4,
            "layer_timings": {
                str(layer): {"layer": layer, "status": "NEEDS_REVIEW", "attempt_elapsed_seconds": 11,
                             "cumulative_elapsed_seconds": 11, "model_runtime_seconds": 9,
                             "shared_runtime_across_layers_6_8": True,
                             "timing_basis": "shared measured generation wall time"}
                for layer in (6, 7, 8)
            },
        })

        report = build_report(self.root)
        pair = next(item for item in report["classes"][0]["pairs"] if item["book_pair_id"] == self.pair["book_pair_id"])
        edition = next(item for item in pair["languages"] if item["language"] == "english")
        rows = edition["layer_timings"]
        self.assertEqual(list(range(9)), [row["layer"] for row in rows])
        self.assertEqual([20, 5, 4, 3, 8, 2, 11, 11, 11], [row["actual_elapsed_seconds"] for row in rows])
        self.assertEqual(7, rows[4]["model_runtime_seconds"])
        self.assertTrue(all(row["timing_available"] for row in rows))

    def test_mismatched_language_ledger_hash_blocks_pair_completion(self):
        ids = self.pair["book_ids_csv"].split(",")
        slugs = self.pair["source_slugs_csv"].split(",")
        for book_id, slug in zip(ids, slugs, strict=True):
            self.mark_book_complete(book_id, slug)
        hindi_ledger = self.root / "data" / "textbook-content-pipeline" / "class-6" / "books" / slugs[1] / "coverage-ledger.v1.json"
        value = json.loads(hindi_ledger.read_text(encoding="utf-8"))
        value["source"]["source_pdf_sha256"] = "b" * 64
        self.write_json(hindi_ledger, value)
        report = build_report(self.root)
        pair = next(item for item in report["classes"][0]["pairs"] if item["book_pair_id"] == self.pair["book_pair_id"])
        self.assertEqual("BLOCKED", pair["status"])
        self.assertEqual(1, pair["verified_language_editions"])
        self.assertTrue(pair["blockers"])

    def test_report_tracks_english_progress_separately_when_hindi_has_not_started(self):
        english_id, _ = self.pair["book_ids_csv"].split(",")
        english_slug = self.pair["source_slugs_csv"].split(",")[0]
        self.mark_book_complete(english_id, english_slug)
        report = build_report(self.root)
        pair = next(item for item in report["classes"][0]["pairs"] if item["book_pair_id"] == self.pair["book_pair_id"])
        self.assertEqual("IN_PROGRESS", pair["status"])
        editions = {item["language"]: item for item in pair["languages"]}
        self.assertEqual("COMPLETE", editions["english"]["status"])
        self.assertEqual("NOT_STARTED", editions["hindi"]["status"])
        self.assertEqual(1, pair["verified_language_editions"])


if __name__ == "__main__":
    unittest.main()
