import hashlib
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts import reconcile_textbook_layers_6_8_matrix as reconcile


class ReconcileTextbookLayers68MatrixTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.repo = Path(self.temp.name)
        self.book = {
            "class_no": "6",
            "book_id": "ncert-c6-english-fecu1",
            "book_slug": "class6-en-science-test",
        }
        self.source = {
            "class_no": 6,
            "book_id": self.book["book_id"],
            "source_pdf_sha256": "a" * 64,
            "manifest_path": self.repo / "source.manifest.json",
            "text_path": self.repo / "pages.jsonl",
            "pages": [{"page_number": 1, "text": "source text"}],
            "page_count": 1,
        }
        self.source["manifest_path"].write_text("{}", encoding="utf-8")
        self.source["text_path"].write_text('{"page_number":1}\n', encoding="utf-8")
        self.ledger_path = (
            self.repo / "data/textbook-content-pipeline/class-6/books"
            / self.book["book_slug"] / "coverage-ledger.v1.json"
        )
        self.ledger_path.parent.mkdir(parents=True, exist_ok=True)
        self.ledger_path.write_text('{"ledger":"source-bound"}', encoding="utf-8")
        self.model = "qwen3.5:4b"
        model_slug = "qwen3.5-4b"
        self.outdir = self.ledger_path.parent / "layers-6-8" / f"{model_slug}-sha{self.source['source_pdf_sha256'][:8]}-v5"
        self.outdir.mkdir(parents=True)
        self.checkpoint_path = self.outdir / "generation-checkpoints.v1.json"
        self.manifest_path = self.outdir / "layers-6-8-run-manifest.v1.json"

    def tearDown(self):
        self.temp.cleanup()

    def prepare_matching_inputs(self, statuses=("COMPLETE",)):
        segments = [
            {"segment_id": f"segment-{index}", "segment_sha256": f"{index:064x}"}
            for index in range(1, len(statuses) + 1)
        ]
        report = {"schema_version": "benchmark.v1", "production_model": None}
        visuals_fingerprint = "b" * 64
        layer5_sha = reconcile.sha_file(self.ledger_path)
        expected = reconcile.sha(json.dumps({
            "source_pdf_sha256": self.source["source_pdf_sha256"],
            "visual_fingerprint": visuals_fingerprint,
            "manifest_sha256": reconcile.sha_file(self.source["manifest_path"]),
            "pages_sha256": reconcile.sha_file(self.source["text_path"]),
            "layer5_coverage_ledger_sha256": layer5_sha,
            "benchmark_report_sha256": reconcile.sha(json.dumps(report, sort_keys=True)),
            "model": self.model,
            "prompt": reconcile.PROMPT_VERSION,
            "lesson_contract_version": reconcile.LESSON_CONTRACT_VERSION,
            "max_pages_per_segment": 2,
            "max_context_chars": 5000,
            "generation_parameters": {
                "temperature": 0.1, "num_ctx": 8192, "num_predict": 3072,
            },
        }, sort_keys=True))
        checkpoint = {
            "schema_version": "quantaedge.layers-6-8-checkpoint.v1",
            "source_book_id": self.book["book_id"],
            "source_pdf_sha256": self.source["source_pdf_sha256"],
            "model": self.model,
            "input_fingerprint": expected,
            "segments": {
                segment["segment_id"]: {
                    "status": statuses[index],
                    "segment_sha256": segment["segment_sha256"],
                }
                for index, segment in enumerate(segments)
            },
        }
        manifest = {
            "source_book_id": self.book["book_id"],
            "source_pdf_sha256": self.source["source_pdf_sha256"],
            "model": self.model,
            "input_fingerprint": expected,
            "overall_status": "DRAFT_REQUIRES_HUMAN_REVIEW",
            "publication_allowed": False,
            "human_review_required": True,
            "segments_total": len(segments),
            "segments_completed": sum(status == "COMPLETE" for status in statuses),
            "pending_segments": [],
        }
        self.checkpoint_path.write_text(json.dumps(checkpoint), encoding="utf-8")
        self.manifest_path.write_text(json.dumps(manifest), encoding="utf-8")
        return report, segments, visuals_fingerprint

    def audit_with_mocks(self, statuses=("COMPLETE",)):
        report, segments, visual_fingerprint = self.prepare_matching_inputs(statuses)
        patches = [
            patch.object(reconcile, "load_source", return_value=self.source),
            patch.object(reconcile, "load_layer5_evidence", return_value=(self.ledger_path, {}, {})),
            patch.object(reconcile, "benchmark_report", return_value=report),
            patch.object(reconcile, "segments_for", return_value=segments),
            patch.object(reconcile, "load_visual_candidates", return_value=({}, visual_fingerprint)),
            patch.object(reconcile, "bind_layer5_evidence_to_visual_candidates", return_value=None),
        ]
        with patches[0], patches[1], patches[2], patches[3], patches[4], patches[5]:
            return reconcile.audit_source(self.repo, self.book, self.model)

    def test_all_terminal_matching_segments_are_review_required_not_publishable(self):
        result = self.audit_with_mocks(("COMPLETE", "UNRESOLVED_SOURCE_TEXT"))
        self.assertTrue(result["terminal"])
        self.assertEqual("TERMINAL_REVIEW_REQUIRED", result["status"])
        self.assertFalse(result["publication_allowed"])
        self.assertTrue(result["human_review_required"])
        self.assertEqual(2, result["segments_terminal"])

    def test_error_segment_keeps_book_pending_for_resume(self):
        result = self.audit_with_mocks(("COMPLETE", "ERROR"))
        self.assertFalse(result["terminal"])
        self.assertIn("retryable or unprocessed", result["reason"])
        self.assertEqual(["segment-2"], result["pending_segments"])

    def test_source_bound_fingerprint_mismatch_fails_closed(self):
        self.prepare_matching_inputs(("COMPLETE",))
        doc = json.loads(self.checkpoint_path.read_text(encoding="utf-8"))
        doc["input_fingerprint"] = "f" * 64
        self.checkpoint_path.write_text(json.dumps(doc), encoding="utf-8")
        with patch.object(reconcile, "load_source", return_value=self.source), \
             patch.object(reconcile, "load_layer5_evidence", return_value=(self.ledger_path, {}, {})), \
             patch.object(reconcile, "benchmark_report", return_value={"schema_version":"benchmark.v1"}), \
             patch.object(reconcile, "segments_for", return_value=[{"segment_id":"segment-1","segment_sha256":f"{1:064x}"}]), \
             patch.object(reconcile, "load_visual_candidates", return_value=({}, "b" * 64)), \
             patch.object(reconcile, "bind_layer5_evidence_to_visual_candidates", return_value=None):
            result = reconcile.audit_source(self.repo, self.book, self.model)
        self.assertFalse(result["terminal"])
        self.assertIn("fingerprint is stale", result["reason"])

    def test_matrix_reconciliation_requires_every_selected_book_to_be_terminal(self):
        with patch.object(reconcile, "plan_sources", return_value=[self.book, {**self.book, "book_id":"other"}]), \
             patch.object(reconcile, "audit_source", side_effect=[
                 {"terminal":True, "status":"TERMINAL_REVIEW_REQUIRED"},
                 {"terminal":False, "status":"INCOMPLETE"},
             ]):
            result = reconcile.reconcile(self.repo, "all", self.model)
        self.assertFalse(result["all_terminal"])
        self.assertEqual(1, result["source_books_terminal"])
        self.assertEqual(1, result["source_books_pending"])
        self.assertFalse(result["publication_allowed"])


    def test_reconcile_can_be_limited_to_exact_source_book_id(self):
        with patch.object(reconcile, "plan_sources", return_value=[self.book]) as planner, patch.object(
            reconcile, "audit_source", return_value={
                "source_book_id": self.book["book_id"],
                "terminal": True,
                "status": "TERMINAL_REVIEW_REQUIRED",
            }
        ):
            result = reconcile.reconcile(
                self.repo, "all", self.model, source_book_id=self.book["book_id"]
            )
        planner.assert_called_once_with("all", self.book["book_id"])
        self.assertEqual(1, result["source_books_total"])
        self.assertEqual(self.book["book_id"], result["books"][0]["source_book_id"])



if __name__ == "__main__":
    unittest.main()
