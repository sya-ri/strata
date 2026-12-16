"""Check the boundary between current compiler outputs and reusable library bytes."""
import hashlib
import json
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import tempfile
import unittest
import zipfile


ROOT = Path(__file__).resolve().parents[2]
INPUTS = runpy.run_path(str(ROOT / "gradle/prepare-qodana-inputs.py"))
REVISION = "a" * 40
VIEW = "qodana-analysis-sources/000000000001/0000000000000002"


class QodanaInputsTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.directory = Path(folder.name).resolve()
        self.root = self.directory / "source"
        self.local = self.directory / "modules-2"
        self.cache = self.directory / "cache"
        self.archive = self.directory / "inputs.zip.zst"
        self.friend = self.root / "module/build/libs/friend.jar"
        self.output = "module/build/classes/kotlin/main"
        self.module = "module/strata-module.iml"
        self.library = self.local / "module/first.jar"
        self.library.parent.mkdir(parents=True)
        self.library.write_bytes(b"maven")
        self.digest = hashlib.sha256(b"maven").hexdigest()
        self.dependency = dict(kind="Library", path=str(self.library), sha256=self.digest)
        self.manifest = dict(
            revision=REVISION,
            projects=[dict(outputs=[dict(path=self.output, exists=True, files={self.output + "/A.class": "data"}),
                                    dict(path="module/build/resources/main", exists=False, files={})],
                           compiler=dict(friends=[dict(path=str(self.friend), exists=True)]))],
            auxiliary=[dict(outputs=[dict(path="docs/build/classes/java/test", exists=True, files={})],
                            dependencies=dict(compile=[self.dependency], runtime=[self.dependency]))])
        self.metadata = {
            INPUTS["INVENTORY"]: json.dumps(self.manifest).encode(),
            INPUTS["VIEWS"]: json.dumps(dict(revision=REVISION, roots=[dict(view=VIEW, files={"pkg/View.kt": "input"})])).encode(),
            INPUTS["MODULES"]: f'<modules><module filepath="$PROJECT_DIR$/{self.module}"/></modules>'.encode(),
        }

    def inputs(self):
        return INPUTS["model_paths"](self.root, self.metadata.__getitem__, REVISION)[1]

    def test_selection_omits_other_build_files_reports_and_external_jars(self):
        expected = INPUTS["MODEL"] | {VIEW + "/pkg/View.kt", self.module, self.output + "/", self.output + "/A.class",
                                      "module/build/libs/friend.jar", "docs/build/classes/java/test/"}
        self.assertEqual(self.inputs(), expected)
        self.assertNotIn(str(self.library), self.inputs())

    @unittest.skipUnless(shutil.which("zstd"), "Zstandard is required to transport Qodana inputs")
    def test_current_inputs_survive_a_clean_checkout_and_never_replace_files(self):
        files = self.inputs()
        for name in files | {"build/qodana/pr.yaml", "build/qodana/results/report", "module/build/secret"}:
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            if name.endswith("/"):
                path.mkdir(exist_ok=True)
            else:
                path.write_bytes(self.metadata.get(name, name.encode()))
        INPUTS["prepare"](self.root, self.archive, REVISION)
        self.root.rename(self.directory / "producer")
        self.root.mkdir()
        restore = INPUTS["restore"]
        with self.assertRaisesRegex(ValueError, "revision"):
            restore(self.root, self.archive, "f" * 40)
        self.assertEqual(restore(self.root, self.archive, REVISION), self.manifest)
        actual = {p.relative_to(self.root).as_posix() for p in self.root.rglob("*") if p.is_file()}
        self.assertEqual(actual, {name for name in files if not name.endswith("/")})
        self.assertTrue((self.root / "docs/build/classes/java/test").is_dir())
        self.assertEqual(self.friend.read_bytes(), b"module/build/libs/friend.jar")
        with self.assertRaisesRegex(ValueError, "replace"):
            restore(self.root, self.archive, REVISION)

    @unittest.skipUnless(shutil.which("zstd"), "Zstandard is required to transport Qodana inputs")
    def test_archive_with_unlisted_file_fails_before_extraction(self):
        raw = self.directory / "extra.zip"
        with zipfile.ZipFile(raw, "x") as bundle:
            for name in self.inputs() | {".git/config"}:
                bundle.writestr(name, self.metadata.get(name, b""))
        subprocess.run(["zstd", "-q", raw, "-o", self.archive], check=True)
        with self.assertRaisesRegex(ValueError, "membership"):
            INPUTS["restore"](self.root, self.archive, REVISION)
        self.assertFalse(self.root.exists())

    def test_invalid_model_paths_and_stale_views_are_rejected(self):
        for name in ["../outside.iml", ".git/private.iml", "/root.iml", r"sub\module.iml", "unexpected.txt"]:
            with self.subTest(name=name), self.assertRaises(ValueError):
                self.metadata[INPUTS["MODULES"]] = f'<module filepath="$PROJECT_DIR$/{name}"/>'.encode()
                self.inputs()
        self.metadata[INPUTS["VIEWS"]] = json.dumps(dict(revision="b" * 40, roots=[])).encode()
        with self.assertRaisesRegex(ValueError, "revision"):
            self.inputs()

    def test_only_libraries_outside_the_restored_snapshots_need_storage(self):
        shared = self.directory / "shared"
        extra = INPUTS["supplement"]
        key = INPUTS["library_key"]
        declarations = [self.manifest, dict(self.dependency, path=str(shared / "loom.jar"))]
        jars = INPUTS["libraries"](declarations, [shared, self.local])
        self.assertEqual(extra(jars, self.local), {self.library: self.digest})
        self.assertEqual(key(extra(jars, self.cache)), "")
        self.assertEqual(key(jars), key(extra(jars, self.local)))
        self.assertNotEqual(key(jars), key({self.library: "1" * 64}))

    def test_only_the_compiler_can_authorize_omitting_user_home_mappings(self):
        loom = self.directory / "fabric-loom"
        project = self.root / ".gradle/loom-cache/minecraftMaven/minecraft-merged-a.jar"
        libraries = [project, loom / "1.21/mappings.jar", self.library]
        only_project = INPUTS["project_mappings_only"]
        self.assertTrue(only_project(libraries, loom))
        self.assertFalse(only_project(libraries + [loom / "minecraftMaven/minecraft-merged.jar"], loom))

    def test_conflicting_or_unowned_library_is_rejected(self):
        for patch in (dict(sha256="1" * 64), dict(sha256="../bad"), dict(path=str(self.directory / "outside.jar")),
                      dict(path=str(self.local / "../outside.jar"))):
            with self.subTest(patch=patch), self.assertRaises(ValueError):
                INPUTS["libraries"]([self.manifest, dict(self.dependency, **patch)], [self.local])

    def test_declarations_own_each_destination_and_validation_precedes_installation(self):
        transfer = INPUTS["transfer"]
        transfer({self.library: self.digest}, self.cache, True)
        targets = {self.directory / name: self.digest for name in ["one.jar", "two.jar"]}
        self.assertEqual([p.name for p in self.cache.iterdir()], [self.digest])
        other = self.cache / ("0" * 64)
        with self.assertRaisesRegex(ValueError, "regular"):
            transfer({**targets, self.directory / "bad.jar": other.name}, self.cache, False)
        other.write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "checksum"):
            transfer({**targets, self.directory / "bad.jar": other.name}, self.cache, False)
        self.assertFalse(any(p.exists() for p in targets))
        transfer(targets, self.cache, False)
        for path in targets:
            self.assertEqual(path.read_bytes(), b"maven")
            self.assertEqual(os.stat(path).st_mtime_ns, os.stat(self.library).st_mtime_ns)
        with self.assertRaisesRegex(ValueError, "replace"):
            transfer(targets, self.cache, False)
