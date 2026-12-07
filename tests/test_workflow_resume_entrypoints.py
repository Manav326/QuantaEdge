import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
WORKFLOWS_DIR = ROOT / ".github" / "workflows"

RETIRED_WORKFLOWS = (
    "textbook-operations-control.yml",
    "textbook-content-pipeline.yml",
    "textbook-full-pipeline-continuation.yml",
    "textbook-cache.yml",
    "curriculum-pipeline-audit.yml",
    "textbook-extraction-pilot.yml",
    "mirror-textbook-extraction-artifact.yml",
    "textbook-visual-candidates-v3.yml",
    "resume-textbook-layers-4-5-automatically.yml",
    "textbook-visual-analysis.yml",
    "textbook-layers-6-8-matrix.yml",
    "quantaedge-layers-6-8.yml",
    "textbook-progress-report.yml",
    "ai-training-dataset-validation.yml",
    "ai-training-offline-dataset.yml",
    "audit-ai-training-dataset.yml",
    "audit-content-package-completeness.yml",
    "tre-source-inspection.yml",
)


class SingleTextbookWorkflowContractTests(unittest.TestCase):
    def test_only_one_textbook_workflow_exists_and_legacy_workflows_are_removed(self):
        self.assertTrue((WORKFLOWS_DIR / "textbook-pipeline.yml").is_file())
        for filename in RETIRED_WORKFLOWS:
            with self.subTest(retired=filename):
                self.assertFalse(
                    (WORKFLOWS_DIR / filename).exists(),
                    f"Legacy workflow {filename} must be removed; only textbook-pipeline.yml may exist.",
                )

    def test_unified_workflow_uses_manual_dispatch_and_explicit_lfs_pull(self):
        workflow = (WORKFLOWS_DIR / "textbook-pipeline.yml").read_text(encoding="utf-8")
        self.assertIn("workflow_dispatch:", workflow)
        self.assertIn("workflow_call:", workflow)
        self.assertNotIn("workflow_run:", workflow)
        self.assertNotIn("schedule:", workflow)
        self.assertIn("lfs: false", workflow)
        self.assertIn("git lfs pull --include=", workflow)
        self.assertIn("confirm_expensive_processing", workflow)
        self.assertIn("allow_experimental_model", workflow)
        self.assertIn("validate_structured_lesson_artifacts.py", workflow)


if __name__ == "__main__":
    unittest.main()
