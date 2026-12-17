"""Regression tests for changed sources, compiler view projections and the Qodana activity gate."""
from contextlib import chdir, redirect_stdout
import io
import json
from pathlib import Path
import runpy
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch


ROOT = Path(__file__).resolve().parents[2]
SCAN = runpy.run_path(str(ROOT / "gradle/prepare-qodana-changes.py"))
SAMPLE = "main/pkg/Main.kt"
SHARED = "shared/pkg/Render.kt"
OTHER = "shared/pkg/Old.kt"
FIRST = "qodana-analysis-sources/first/shared"
SECOND = "qodana-analysis-sources/second/shared"


def owner(module, directory, path, *inputs, kind="Source"):
    """Declare an ordinary or filtered source root using the same fields as the compiler inventory."""
    source = dict(path=path, inputs=list(inputs), generated=False, exists=True, kind=kind)
    return dict(directory=directory, module=module, iml=module + ".iml", roots=[source])


class SelectionTest(unittest.TestCase):
    def setUp(self):
        self.owners = [owner("app", "app", "main", SAMPLE),
                       owner("first", "one", "shared", SHARED, OTHER, kind="TestSource"),
                       owner("second", "two", "shared", SHARED)]
        self.views = [dict(module="first", path="shared", view=FIRST, files=["pkg/Render.kt", "pkg/Old.kt"]),
                      dict(module="second", path="shared", view=SECOND, files=["pkg/Render.kt"])]
        self.tracked = {SAMPLE, SHARED, OTHER, "one/build.gradle.kts"}
        self.shared = {FIRST + "/pkg/Render.kt", SECOND + "/pkg/Render.kt"}
        self.first = {FIRST + "/pkg/Render.kt", FIRST + "/pkg/Old.kt"}
        self.all = self.shared | self.first | {SAMPLE}

    def check_scope(self, changed, expected=None):
        """Check exact target membership and require an explanation for a full scan."""
        all_inputs, selected, full = SCAN["select"](self.owners, self.views, self.tracked, changed)
        self.assertEqual(self.all, all_inputs)
        self.assertEqual(expected if expected is not None else self.all, selected)
        self.assertEqual(expected is None, bool(full))

    def test_shared_inputs_follow_exact_production_and_test_filters(self):
        self.check_scope({SAMPLE}, {SAMPLE})
        self.check_scope({SHARED}, self.shared)
        self.check_scope({SAMPLE, OTHER}, {SAMPLE, FIRST + "/pkg/Old.kt"})
        self.check_scope({"one/build.gradle.kts"}, self.first)
        self.check_scope({SAMPLE, "gradle/libs.versions.toml"}, {SAMPLE})

    def test_removed_sources_inspect_surviving_siblings_or_force_full_analysis(self):
        self.check_scope({"shared/Unused.kt"}, self.first | self.shared)
        self.check_scope({"main/Removed.java", SHARED}, {SAMPLE} | self.shared)
        self.check_scope({"vanished/Removed.kt", SHARED})
        self.check_scope({"qodana.yaml"})
        self.check_scope(set())

    def test_untracked_inputs_or_inconsistent_projections_cannot_reduce_inspections(self):
        with self.assertRaisesRegex(ValueError, "Untracked"):
            SCAN["select"](self.owners, self.views, self.tracked - {OTHER}, {SAMPLE})
        for invalid in [self.views * 2, [*self.views, dict(self.views[0], module="stale")],
                        [self.views[0], dict(self.views[1], files=[])]]:
            with self.subTest(views=invalid), self.assertRaisesRegex(ValueError, "view"):
                SCAN["select"](self.owners, invalid, self.tracked, {SAMPLE})

    def test_reuses_profile_and_zero_threshold_after_a_single_bootstrap(self):
        original = (ROOT / "qodana.yaml").read_text(encoding="utf-8")
        prepared = SCAN["configuration"](original)
        self.assertIn("failThreshold: 0\n", prepared)
        self.assertNotIn("bootstrap:", prepared)
        self.assertEqual(original.replace(SCAN["BOOTSTRAP"], ""), prepared)
        for invalid in [original + "\n" + SCAN["BOOTSTRAP"], prepared]:
            with self.assertRaisesRegex(ValueError, "Unexpected"):
                SCAN["configuration"](invalid)

    def test_scoped_runner_receives_every_line_of_each_real_file(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp).resolve()
            files = {"src/with spaces [a].kt": b"first\r\nsecond", FIRST + "/pkg/Old.kt": b"one\n",
                     "empty.txt": b"", "icon.png": b"\x00\x01"}
            for name, data in files.items():
                path = root / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(data)
            settings = dict(targets=list(files)[:2], additional=list(files)[2:])
            expected = [dict(path=str(root / path), added=[dict(firstLine=1, count=count)] if count else [], deleted=[])
                        for path, count in sorted(zip(files, [2, 1, 0, 0]))]
            self.assertEqual(dict(files=expected), SCAN["scope"](root, settings))
            with self.assertRaisesRegex(ValueError, "Invalid analysis input"):
                SCAN["scope"](root, dict(targets=["src/../icon.png"], additional=[]))


class ReportFixture(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name).resolve()
        self.report = self.root / "report"
        (self.report / "log").mkdir(parents=True)
        self.stats = self.report / "log/qodana_directories_inspection_groups.csv"
        self.selection = dict(targets=[SAMPLE, FIRST + "/pkg/Render.kt"])

    def write_stats(self, rows):
        """Emit native Qodana directory counters including collapsed parent rows."""
        self.stats.write_text("Directory;Times Inspection from Group 'all' was Performed\n" +
                              "".join(f"{self.root / path};{count}\n" for path, count in rows), encoding="utf-8-sig")


class LibraryDigestTest(unittest.TestCase):
    def test_index_key_tracks_jar_contents_in_every_compiler_classpath(self):
        for name in ("productionCompilations", "testCompilations", "owners", "auxiliary"):
            with self.subTest(owner=name):
                jar = dict(kind="Library", path="/cache/game.jar", sha256="a" * 64)
                inventory = dict(projects=[{}])
                owner = inventory["projects"][0] if name.endswith("Compilations") else inventory
                owner[name] = [dict(dependencies={"compile": [jar]})]
                original = SCAN["library_digest"](inventory)
                jar["sha256"] = "b" * 64
                self.assertNotEqual(original, SCAN["library_digest"](inventory))

    def test_repeated_libraries_and_changed_project_outputs_reuse_the_same_indexes(self):
        jars = [dict(kind="Library", path=f"/cache/{name}.jar", sha256=name * 64) for name in ("a", "b")]
        compilation = dict(dependencies={"compile": jars})
        inventory = dict(projects=[dict(productionCompilations=[compilation])])
        key = SCAN["library_digest"](inventory)
        compilation["dependencies"]["runtime"] = [
            *reversed(jars), dict(kind="Module", identity="other"), dict(kind="Library", path="/build/classes", sha256="c" * 64)
        ]
        jars.reverse()
        self.assertEqual(key, SCAN["library_digest"](inventory))
        jars[0]["path"] = "/cache/renamed.jar"
        self.assertNotEqual(key, SCAN["library_digest"](inventory))


class ActivityTest(ReportFixture):
    def test_requires_each_selected_directory_and_rejects_unrelated_views(self):
        rows = [("main/pkg", 1), (FIRST + "/pkg", 55)]
        self.write_stats([(".", 56), *rows, (SECOND, 0)])
        with redirect_stdout(io.StringIO()):
            SCAN["verify_activity"](self.root, self.report, self.selection)
        for invalid in [rows[:1], rows[1:], [*rows[:1], (FIRST + "/pkg", 0)], [*rows, (SECOND, 1)],
                        [*rows, (SECOND, -1)], [*rows, ("../outside", 1)]]:
            self.write_stats(invalid)
            with self.subTest(rows=invalid), self.assertRaises(ValueError):
                SCAN["verify_activity"](self.root, self.report, self.selection)

    def test_missing_evidence_is_fatal(self):
        with self.assertRaisesRegex(ValueError, "Missing"):
            SCAN["verify_activity"](self.root, self.report, self.selection)


class CheckoutTest(ReportFixture):
    def git(self, *args):
        """Use only local test identities and leave the user's signing configuration intact."""
        return subprocess.check_output(["git", "-c", "user.name=Fixture", "-c", "user.email=test@example.invalid",
                                        "-c", "commit.gpgSign=false", *args], cwd=self.root, text=True).strip()

    def setUp(self):
        super().setUp()
        self.git("init", "-q", "-b", "base")
        (self.root / "main/pkg").mkdir(parents=True)
        old = self.root / "main/pkg/Before.kt"
        old.write_text("class Example\n", encoding="utf-8")
        (self.root / "main/Else.kt").write_text("class Elsewhere\n", encoding="utf-8")
        self.git("add", "main")
        self.git("commit", "-qm", "Initial")
        self.ancestor = self.git("rev-parse", "HEAD")
        (self.root / "base.txt").write_text("base only", encoding="utf-8")
        self.git("add", "base.txt")
        self.git("commit", "-qm", "Advance base")
        self.base = self.git("rev-parse", "HEAD")
        self.git("checkout", "-qb", "topic", self.ancestor)
        old.rename(self.root / SAMPLE)
        self.git("add", "-A")
        self.git("commit", "-qm", "Rename")
        self.head = self.git("rev-parse", "HEAD")
        self.model = self.root / "build/qodana"
        self.model.mkdir(parents=True)
        (self.root / ".idea").mkdir()
        for path in ("app.iml", ".idea/misc.xml", ".idea/modules.xml", "strata.ipr"):
            (self.root / path).write_text(path, encoding="utf-8")
        (self.root / "qodana.yaml").write_bytes((ROOT / "qodana.yaml").read_bytes())
        self.inputs = dict(revision=self.head, tracked=[SAMPLE, "main/Else.kt", "qodana.yaml"],
                           projects=[owner("app", "app", "main", SAMPLE, "main/Else.kt")])
        self.inventory()
        (self.model / "source-views.json").write_text(json.dumps(dict(revision=self.head, roots=[])), encoding="utf-8")

    def inventory(self):
        (self.model / "declarations.json").write_text(json.dumps(self.inputs), encoding="utf-8")

    def test_diff_uses_the_merge_base_and_both_sides_of_a_rename(self):
        selection = SCAN["plan"](self.root, self.base)
        self.assertEqual(self.ancestor, selection["merge_base"])
        self.assertEqual(["main/pkg/Before.kt", SAMPLE], selection["changed"])
        self.assertEqual(["main/Else.kt", SAMPLE], selection["targets"])
        self.assertFalse(selection["full"])

    def test_unknown_base_or_manual_run_keeps_full_analysis(self):
        self.assertEqual("full verification", SCAN["plan"](self.root, None)["full"])
        unrelated = self.git("commit-tree", self.git("rev-parse", "HEAD^{tree}"), "-m", "Other history")
        self.assertEqual("no unique merge base", SCAN["plan"](self.root, unrelated)["full"])
        with self.assertRaisesRegex(ValueError, "immutable"):
            SCAN["changes"](self.root, "--help", self.head)

    def test_both_planners_keep_full_checks_without_a_unique_merge_base(self):
        tree = self.git("rev-parse", "HEAD^{tree}")
        # The two merges resolve the same parents independently. Any single-base diff looks empty.
        sibling = self.git("commit-tree", tree, "-p", self.ancestor, "-m", "Same rename")
        left = self.git("commit-tree", tree, "-p", self.head, "-p", sibling, "-m", "First merge")
        right = self.git("commit-tree", tree, "-p", sibling, "-p", self.head, "-m", "Concurrent merge")
        self.assertEqual({self.head, sibling}, set(self.git("merge-base", "--all", left, right).splitlines()))
        unrelated = self.git("commit-tree", tree, "-m", "Separate history")
        planner = [sys.executable, "-B", str(ROOT / "gradle/plan-ci.py")]
        with patch.dict("os.environ", {"GITHUB_OUTPUT": ""}):
            full = json.loads(subprocess.check_output([*planner, "--full"], cwd=self.root))
            for base, head in ((left, right), (unrelated, self.head)):
                with self.subTest(base=base):
                    self.assertEqual((None, set()), SCAN["changes"](self.root, base, head))
                    result = subprocess.run([*planner, "--base", base, "--head", head], cwd=self.root, capture_output=True)
                    self.assertEqual(0, result.returncode, result.stderr)
                    self.assertEqual(full, json.loads(result.stdout))

    def test_full_run_uses_the_same_model_key_without_a_scope(self):
        output = self.root / "outputs"
        with chdir(self.root), redirect_stdout(io.StringIO()), patch.object(sys, "argv", ["planner", "--base", "", "--output", str(output)]):
            SCAN["main"]()
        expected = SCAN["plan"](self.root, self.base)
        self.assertEqual([f"model={expected['model']}", f"libraries={expected['libraries']}", "scoped=false"],
                         output.read_text(encoding="utf-8").splitlines())
        self.assertFalse((self.model / "changes.json").exists())
        self.assertTrue((self.model / "ci.yaml").exists())

    def test_rejects_stale_models_and_modified_profiles(self):
        with chdir(self.root), redirect_stdout(io.StringIO()):
            args = ["planner", "--base", self.base]
            output = self.root / "outputs"
            with patch.object(sys, "argv", [*args, "--output", str(output)]):
                SCAN["main"]()
            self.assertIn("scoped=true", output.read_text(encoding="utf-8"))
            self.write_stats([("main", 1), ("main/pkg", 1)])
            with patch.object(sys, "argv", [*args, "--report", str(self.report)]):
                SCAN["main"]()
                for path in [self.model / "ci.yaml", self.model / "changes.json", self.model / "inspection-paths.json",
                             self.root / ".idea/misc.xml", self.root / "app.iml"]:
                    content = path.read_bytes()
                    path.write_text("changed", encoding="utf-8")
                    with self.subTest(path=path), self.assertRaisesRegex(ValueError, "changed during"):
                        SCAN["main"]()
                    path.write_bytes(content)
                replacement = dict(kind="Library", path="/cache/game.jar", sha256="a" * 64)
                self.inputs["auxiliary"] = [dict(dependencies={"compile": [replacement]})]
                self.inventory()
                with self.assertRaisesRegex(ValueError, "changed during"):
                    SCAN["main"]()
        self.inputs["revision"] = self.base
        self.inventory()
        with self.assertRaisesRegex(ValueError, "another revision"):
            SCAN["plan"](self.root, self.base)
