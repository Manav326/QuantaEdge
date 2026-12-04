import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class AndroidCiPathFilterTests(unittest.TestCase):
    def test_android_build_and_emulator_are_gated_by_android_changes(self):
        workflow = (ROOT / ".github/workflows/ci.yml").read_text(encoding="utf-8")
        self.assertIn("android: ${{ steps.detect.outputs.android }}", workflow)
        self.assertIn('echo "android=$android" >> "$GITHUB_OUTPUT"', workflow)
        self.assertNotIn("android=true; fi", workflow)
        self.assertIn("fetch-depth: 2", workflow)
        self.assertIn("git fetch --no-tags --depth=1 origin \"$BASE_REF\"", workflow)
        self.assertIn("git fetch --no-tags --depth=1 origin \"$BEFORE_SHA\"", workflow)
        self.assertIn("needs: changes\n    if: needs.changes.outputs.android == 'true'", workflow)
        self.assertIn("needs: build-android-apk\n    if: needs.build-android-apk.result == 'success'", workflow)
        self.assertIn("android=true; fi", workflow)

    def test_android_path_pattern_covers_app_and_gradle_inputs_not_textbook_scripts(self):
        pattern = re.compile(
            r"^(?:apps/android/|android/|gradle/|build\.gradle(?:\.kts)?$|"
            r"settings\.gradle(?:\.kts)?$|gradle\.properties$|gradlew(?:\.bat)?$)"
        )
        for path in (
            "apps/android/app/src/main/AndroidManifest.xml",
            "apps/android/app/src/androidTest/java/AssessmentTest.kt",
            "gradle/wrapper/gradle-wrapper.properties",
            "build.gradle.kts",
            "settings.gradle",
            "gradlew",
        ):
            with self.subTest(path=path):
                self.assertIsNotNone(pattern.search(path))
        for path in (
            "scripts/quantaedge_textbook_pipeline.py",
            "tests/test_textbook_pair_workflow_integration.py",
            ".github/workflows/textbook-visual-candidates-v3.yml",
        ):
            with self.subTest(path=path):
                self.assertIsNone(pattern.search(path))


if __name__ == "__main__":
    unittest.main()
