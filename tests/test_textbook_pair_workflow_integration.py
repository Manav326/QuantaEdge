import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
WORKFLOWS_DIR = ROOT / ".github" / "workflows"


class TextbookPairWorkflowIntegrationTests(unittest.TestCase):
    def test_matrix_selects_exact_english_hindi_pair_and_stages_only_assigned_sources(self):
        workflow = (WORKFLOWS_DIR / "textbook-pipeline.yml").read_text(encoding="utf-8")
        self.assertIn("BOOK_IDS_CSV: ${{ matrix.book_ids_csv || '' }}", workflow)
        self.assertIn("SOURCE_SLUGS_CSV: ${{ matrix.source_slugs_csv || '' }}", workflow)
        self.assertIn("BOOK_PAIR_ID: ${{ matrix.book_pair_id || '' }}", workflow)
        self.assertIn("BOOK_LABEL: ${{ matrix.book_label || '' }}", workflow)
        self.assertIn("from scripts.select_textbook_source_pair import build_selection", workflow)

    def test_pair_workers_are_bounded_and_scoped(self):
        workflow = (WORKFLOWS_DIR / "textbook-pipeline.yml").read_text(encoding="utf-8")
        self.assertIn("max-parallel: ${{ fromJSON(inputs.max_parallel || '2') }}", workflow)
        self.assertIn('"1"', workflow)
        self.assertIn("textbook-layer45-pair-${{ matrix.book_pair_id || matrix.book_slug }}", workflow)

    def test_progress_report_is_read_only_and_never_starts_inference(self):
        workflow = (WORKFLOWS_DIR / "textbook-pipeline.yml").read_text(encoding="utf-8")
        progress_section = workflow.split("  progress_report:", maxsplit=1)[1]
        self.assertIn("report_textbook_pair_progress.py", progress_section)
        self.assertNotIn("ollama", progress_section.lower())
        self.assertNotIn("docker", progress_section.lower())
        self.assertNotIn("quantaedge_layers_6_8.py", progress_section)


if __name__ == "__main__":
    unittest.main()
