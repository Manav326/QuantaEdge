import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class TextbookPairWorkflowIntegrationTests(unittest.TestCase):
    def test_matrix_selects_exact_english_hindi_pair_and_stages_only_assigned_sources(self):
        workflow = (ROOT / ".github/workflows/textbook-visual-candidates-v3.yml").read_text(encoding="utf-8")
        self.assertIn("BOOK_IDS_CSV: ${{ matrix.book_ids_csv || '' }}", workflow)
        self.assertIn("SOURCE_SLUGS_CSV: ${{ matrix.source_slugs_csv || '' }}", workflow)
        self.assertIn("BOOK_PAIR_ID: ${{ matrix.book_pair_id || '' }}", workflow)
        self.assertIn("BOOK_LABEL: ${{ matrix.book_label || '' }}", workflow)
        self.assertIn("target_book_ids = {item.strip() for item in os.environ.get(\"BOOK_IDS_CSV\", \"\").split(\",\")", workflow)
        self.assertIn("from scripts.select_textbook_source_pair import build_selection", workflow)
        self.assertIn("book_ids_csv=pair_ids", workflow)
        self.assertIn("source_slugs_csv=pair_slugs", workflow)
        self.assertIn("book_pair_id=pair_id", workflow)
        self.assertIn("len(worker_selection[\"sources\"]) != 2", workflow)

    def test_pair_workers_are_bounded_and_shared_catalog_finalizer_is_retained(self):
        workflow = (ROOT / ".github/workflows/textbook-visual-candidates-v3.yml").read_text(encoding="utf-8")
        self.assertIn("max-parallel: ${{ fromJSON(inputs.max_parallel || '2') }}", workflow)
        self.assertIn('options: ["1", "2", "4", "8"]', workflow)
        self.assertIn("textbook-layer45-pair-${{ matrix.book_pair_id || matrix.book_slug }}", workflow)
        self.assertIn("Rebuild the shared visual catalog index after all book-pair workers", workflow)
        self.assertIn("DEFERRED_TO_COORDINATOR", workflow)

    def test_pair_handoffs_are_written_and_committed_after_processing(self):
        workflow = (ROOT / ".github/workflows/textbook-visual-candidates-v3.yml").read_text(encoding="utf-8")
        self.assertIn("Persist source-bound bilingual pair handoffs", workflow)
        self.assertIn("env.BOOK_PAIR_ID != '' && (env.ANALYSIS_MODE == 'analyze_all' || env.ANALYSIS_MODE == 'resume_layers_4_5')", workflow)
        self.assertIn("record_book_checkpoint(root, slug)", workflow)
        self.assertIn("validate_pair_completion(root, pair)", workflow)
        self.assertIn("git_checkpoint(root, unique_paths", workflow)
        self.assertIn('"publication_allowed": False', workflow)

    def test_progress_report_is_event_driven_read_only_and_never_starts_inference(self):
        workflow = (ROOT / ".github/workflows/textbook-progress-report.yml").read_text(encoding="utf-8")
        self.assertIn("workflow_run:", workflow)
        self.assertIn("workflow_dispatch:", workflow)
        self.assertNotIn("schedule:", workflow)
        self.assertIn("contents: read", workflow)
        self.assertIn("cancel-in-progress: true", workflow)
        self.assertNotIn("QuantaEdge Textbook Content Pipeline", workflow)
        self.assertIn("report_textbook_pair_progress.py", workflow)
        self.assertNotIn("ollama pull", workflow.lower())
        self.assertNotIn("ollama run", workflow.lower())
        self.assertNotIn("docker run", workflow.lower())
        self.assertNotIn("quantaedge_layers_6_8.py run", workflow)


if __name__ == "__main__":
    unittest.main()
