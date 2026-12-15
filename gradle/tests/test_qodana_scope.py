"""Require disjoint and exhaustive PR analysis without changing the full verification profile."""
import json
from pathlib import Path
import runpy
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]
SCOPE = runpy.run_path(str(ROOT / "gradle/prepare-qodana-scope.py"))


class QodanaScopeTest(unittest.TestCase):
    def test_every_source_is_inspected_once_with_original_rules(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            profile = (ROOT / "qodana.yaml").read_text(encoding="utf-8")
            (root / "qodana.yaml").write_text(profile, encoding="utf-8")
            sources = ["api/src/Main.kt", "runtime/shared/Test.kt", "settings.gradle.kts"]
            sources += [f"qodana-analysis-sources/{index:012x}/root/Source.kt" for index in range(71)]
            for source in sources:
                (root / source).parent.mkdir(parents=True, exist_ok=True)
                (root / source).touch()
            groups = ["project", *SCOPE["GROUPS"]]
            workflow = (ROOT / ".github/workflows/qodana.yml").read_text(encoding="utf-8")
            self.assertIn(json.dumps(groups, separators=(",", ":")), workflow)
            included = []
            for group in groups:
                config = SCOPE["configuration"](root, group)
                self.assertNotIn("bootstrap:", config)
                self.assertIn("failThreshold: 0", config)
                self.assertIn(profile.split("exclude:", 1)[1], config)
                paths = SCOPE["exclusions"](root, group)
                selected = [s for s in sources if not any(p == s or s.startswith(p + "/") for p in paths)]
                self.assertTrue(selected)
                included.extend(selected)
            self.assertCountEqual(included, sources)

    def test_missing_or_malformed_views_fail_closed(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            views = root / SCOPE["VIEWS"]
            views.mkdir()
            with self.assertRaises(ValueError):
                SCOPE["exclusions"](root, "views-0")
            (views / "unexpected").mkdir()
            with self.assertRaises(ValueError):
                SCOPE["exclusions"](root, "views-0")
