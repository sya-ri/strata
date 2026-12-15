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

    def test_largest_contexts_are_distributed_even_when_their_ids_collide_modulo_group_count(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            weights = [9, 8, 7, 6, 4, 3, 2, 1]
            groups = SCOPE["GROUPS"]
            names = [f"{index * len(groups):012x}" for index in range(len(weights))]
            for name, count in reversed(list(zip(names, weights))):
                folder = root / SCOPE["VIEWS"] / name / "root"
                folder.mkdir(parents=True)
                for index in range(count):
                    (folder / f"Source{index}.kt").touch()
            assigned = SCOPE["assignments"](root)
            self.assertEqual([assigned[name] for name in names], [*groups, *reversed(groups)])
            self.assertEqual({sum(size for name, size in zip(names, weights) if assigned[name] == group)
                              for group in groups}, {10})

    def test_equal_weights_are_independent_of_creation_order_and_resources(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for index in reversed(range(len(SCOPE["GROUPS"]))):
                folder = root / SCOPE["VIEWS"] / f"{index:012x}"
                folder.mkdir(parents=True)
                (folder / "Source.java").touch()
                for resource in range(index):
                    (folder / f"{resource}.json").touch()
            expected = {f"{index:012x}": group for index, group in enumerate(SCOPE["GROUPS"])}
            self.assertEqual(SCOPE["assignments"](root), expected)
            (folder / "Source.java").unlink()
            with self.assertRaisesRegex(ValueError, "Empty compiler inspection scope"):
                SCOPE["assignments"](root)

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
