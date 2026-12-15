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
            for name in groups:
                self.assertIn(name + ": ${{ steps.receipt.outputs." + name + " }}", workflow)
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

    def test_actual_inspections_include_every_root_even_when_qodana_collapses_directories(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            scope = SCOPE["GROUPS"][0]
            paths = [f"qodana-analysis-sources/000000000001/{i:016x}" for i in (1, 2)]
            allocation = dict.fromkeys(paths, scope)
            log = root / "log/qodana_directories_inspection_groups.csv"
            log.parent.mkdir()
            verify = SCOPE["verify_activity"]

            def statistics(*entries):
                log.write_text("Directory;Times Inspection from Group 'all' was Performed\n"
                               + "".join(f"{root / path};{count}\n" for path, count in entries), encoding="utf-8")

            with self.assertRaises(ValueError):
                verify(root, root, scope, allocation)
            ready = [(paths[0], 12), (paths[1] + "/dev/package", 5)]
            statistics(*ready, (paths[0] + "/dev", 12))
            verify(root, root, scope, allocation)
            with self.assertRaises(ValueError):
                verify(root, root, "project", allocation)
            for entries in (ready[:1], [ready[0], (paths[1], 0)], [*ready, ("runtime/core", 4)],
                            [*ready, (paths[1] + "0", 8)], [*ready, ("../foreign", 3)], [*ready, (paths[0], -1)]):
                with self.subTest(entries=entries), self.assertRaises(ValueError):
                    statistics(*entries)
                    verify(root, root, scope, allocation)
            statistics(("runtime/core", 3))
            verify(root, root, "project", allocation)

    def test_scope_receipts_bind_the_revision_and_identical_allocation_in_each_job(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = "a" * 40
            views = [f"qodana-analysis-sources/{i:012x}/0000000000000000" for i in range(len(SCOPE["GROUPS"]))]
            for name in views:
                (root / name).mkdir(parents=True)
                (root / name / "Test.kt").touch()
            verified = root / "build/qodana/source-views.json"
            verified.parent.mkdir(parents=True)
            verified.write_text(json.dumps(dict(revision=source, roots=[dict(view=x, files={"Test.kt": "digest"}) for x in views])), encoding="utf-8")
            log = root / "log/qodana_directories_inspection_groups.csv"
            log.parent.mkdir()
            outputs = {}
            for i, (scope, path) in enumerate(zip(SCOPE["SCOPES"], ["api/src", *views])):
                log.write_text(f"Directory;Times Inspection from Group 'all' was Performed\n{root / path};11\n", encoding="utf-8")
                receipt = SCOPE["scope_receipt"](root, root, scope, source, str(i + 1), str(i) * 64, 1)
                outputs[scope] = json.dumps(receipt)
            index = SCOPE["report_index"](outputs, source, 1)
            self.assertEqual(len(views), sum(report["roots"] for report in index["reports"]))
            with self.assertRaisesRegex(ValueError, "revision"):
                SCOPE["scope_receipt"](root, root, scope, "b" * 40, "1", "d" * 64, 1)

    def test_index_requires_a_single_source_model_and_every_distinct_report_across_attempts(self):
        source = "f" * 40
        outputs = {scope: json.dumps(dict(scope=scope, source=source, artifact_id=str(i + 1), digest=str(i) * 64,
                                         attempt=2 if i == 1 else 1, allocation="a" * 64, roots=int(0 < i),
                                         total=len(SCOPE["GROUPS"]))) for i, scope in enumerate(SCOPE["SCOPES"])}
        index = SCOPE["report_index"]
        reports = index(outputs, source, 2)["reports"]
        self.assertEqual([r["scope"] for r in reports], list(SCOPE["SCOPES"]))
        key = SCOPE["GROUPS"][1]
        with self.assertRaisesRegex(ValueError, "Missing Qodana"):
            index({k: v for k, v in outputs.items() if k != key}, source, 2)
        for patch in (dict(scope="project"), dict(source="e" * 40), dict(attempt=0), dict(attempt=3),
                      dict(artifact_id="1"), dict(digest="0" * 64), dict(artifact_id=""), dict(digest="bad"),
                      dict(allocation="b" * 64), dict(roots=0), dict(roots=2), dict(total=5)):
            with self.subTest(patch=patch), self.assertRaises(ValueError):
                changed = dict(json.loads(outputs[key]), **patch)
                index({**outputs, key: json.dumps(changed)}, source, 2)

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
