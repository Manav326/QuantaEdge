"""Smoke-test textbook workflow CLIs from outside the repository working directory."""
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ENTRYPOINTS = (
    "report_textbook_pair_progress.py",
    "plan_textbook_layers_6_8_matrix.py",
    "reconcile_textbook_layers_6_8_matrix.py",
    "register_structured_lesson_drafts.py",
    "quantaedge_textbook_pipeline.py",
    "quantaedge_layers_6_8.py",
)


class TextbookCliEntrypointTests(unittest.TestCase):
    def test_workflow_entrypoints_resolve_repository_imports_from_any_cwd(self):
        env = os.environ.copy()
        env.pop("PYTHONPATH", None)
        env.pop("PYTHONHOME", None)
        with tempfile.TemporaryDirectory() as outside_repo:
            for filename in ENTRYPOINTS:
                with self.subTest(entrypoint=filename):
                    script = ROOT / "scripts" / filename
                    result = subprocess.run(
                        [sys.executable, "-I", str(script), "--help"],
                        cwd=outside_repo,
                        env=env,
                        text=True,
                        encoding="utf-8",
                        errors="replace",
                        capture_output=True,
                        timeout=20,
                        check=False,
                    )
                    self.assertEqual(
                        0,
                        result.returncode,
                        f"{filename} failed as a standalone workflow command.\n"
                        f"stdout:\n{result.stdout}\nstderr:\n{result.stderr}",
                    )
                    self.assertIn("usage:", result.stdout.lower())


if __name__ == "__main__":
    unittest.main()
