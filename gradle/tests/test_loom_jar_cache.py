"""Exercise Loom archive ownership and fail-closed restoration using tiny local fixtures."""
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import sys
import tarfile
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / "loom-jar-cache.py"
CACHE = runpy.run_path(str(SCRIPT))


class LoomJarCacheTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.base = Path(directory.name).resolve()
        self.roots = {name: self.base / name for name in ("global", "project")}

    def jar(self, name):
        path = self.base / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(name.encode())
        return path

    def test_distribution_excludes_extracted_servers_and_keeps_related_releases_together(self):
        expected = [f"global/{v}/minecraft-server.jar" for v in ("1.20.2", "1.20.10")]
        expected += [f"global/{v}/minecraft-{kind}.jar" for v in ("1.20.2", "1.20.10") for kind in ("client", "merged")]
        for name in reversed(expected):
            self.jar(name)
        self.jar("global/1.20.2/minecraft-extracted_server.jar")
        self.jar("project/1.20.2/minecraft-server.jar")
        selected = CACHE["inventory"]("distribution", self.roots)
        self.assertEqual(expected, sorted(selected, key=lambda name: CACHE["order"]("distribution", name)))

    def test_rejects_unrelated_paths_and_crossed_owners(self):
        for group, name in (("distribution", "global/../minecraft-client.jar"),
                            ("distribution", "global/1.21/minecraft-client.jar.backup"),
                            ("distribution", "project/1.21/minecraft-client.jar"),
                            ("mapped", "global/1.21/minecraft-server.jar"),
                            ("mapped", "project/minecraftMaven/net/minecraft/minecraft-merged/26.4/minecraft-merged-26.4.jar"),
                            ("mapped", "global/minecraftMaven/net/minecraft/minecraft-merged/26.4/minecraft-merged-26.3.jar")):
            with self.subTest(name=name), self.assertRaises(ValueError):
                CACHE["order"](group, name)

    @unittest.skipUnless(shutil.which("zstd"), "The Linux cache action requires the Zstandard CLI")
    def test_rebuilds_only_declared_jars_after_verifying_the_complete_frame(self):
        self.jar("global/1.21/minecraft-client.jar")
        for owner, kind, version in (("global", "", "1.21-loom.mappings.1_21.layered+hash.42-v2"),
                                     ("global", "-intermediary", "1.21-intermediary"),
                                     ("global", "-deobf", "26.4"), ("project", "-af00112233", "26.4")):
            name = f"minecraft-merged{kind}"
            path = self.jar(f"{owner}/minecraftMaven/net/minecraft/{name}/{version}/{name}-{version}.jar")
            path.with_suffix(".jar.backup").write_bytes(b"backup")
            path.with_suffix(".pom").write_bytes(b"metadata")
        for group, count in (("distribution", 1), ("mapped", 4)):
            with self.subTest(group=group):
                archive = self.base / f"{group}.tar.zst"
                CACHE["pack"](group, self.roots, archive)
                destination = {name: self.base / group / name for name in self.roots}
                broken = archive.with_suffix(".truncated")
                broken.write_bytes(archive.read_bytes()[:-2])
                with self.assertRaises((ValueError, tarfile.TarError)):
                    CACHE["restore"](group, destination, broken)
                self.assertFalse((self.base / group).exists())
                CACHE["restore"](group, destination, archive)
                expected = CACHE["inventory"](group, self.roots)
                restored = CACHE["inventory"](group, destination)
                self.assertEqual(count, len(expected))
                self.assertEqual(set(expected), set(restored))
                self.assertEqual(count, len([p for p in (self.base / group).rglob("*") if p.is_file()]))
                for name in expected:
                    self.assertEqual(expected[name].read_bytes(), restored[name].read_bytes())

        analysis = {name: self.base / "analysis" / name for name in self.roots}
        with self.assertRaises((ValueError, tarfile.TarError)):
            CACHE["restore"]("mapped", analysis, self.base / "mapped.tar.truncated", project_only=True)
        self.assertFalse((self.base / "analysis").exists())
        CACHE["restore"]("mapped", analysis, self.base / "mapped.tar.zst", project_only=True)
        mapped = CACHE["inventory"]("mapped", analysis)
        self.assertFalse(analysis["global"].exists())
        self.assertEqual(1, len(mapped))
        name, restored = next(iter(mapped.items()))
        self.assertEqual((self.base / name).read_bytes(), restored.read_bytes())

    @unittest.skipUnless(shutil.which("zstd"), "The Linux cache action requires the Zstandard CLI")
    def test_only_a_complete_new_archive_reports_ready_to_actions(self):
        output = self.base / "outputs"
        env = dict(os.environ, RUNNER_TEMP=str(self.base), GITHUB_OUTPUT=str(output),
                   GRADLE_USER_HOME=str(self.base / "home"))

        def invoke(operation):
            return subprocess.run([sys.executable, "-B", SCRIPT, operation, "distribution"], cwd=self.base,
                                  env=env, capture_output=True, text=True, check=True).stdout

        archive = self.base / "loom-distribution.tar.zst"
        invoke("pack")
        self.assertFalse(output.exists() or archive.exists())
        jar = self.jar("home/caches/fabric-loom/1.21/minecraft-client.jar")
        original = jar.read_bytes()
        invoke("pack")
        self.assertEqual(["ready=true"], output.read_text().splitlines())
        jar.unlink()
        invoke("restore")
        self.assertEqual(original, jar.read_bytes())
        self.assertFalse(archive.exists())
        archive.write_bytes(b"broken")
        self.assertIn("::warning::", invoke("restore"))
        self.assertEqual(original, jar.read_bytes())

    @unittest.skipUnless(shutil.which("zstd"), "The Linux cache action requires the Zstandard CLI")
    def test_tampered_archives_cannot_install_links_or_duplicate_an_input(self):
        path = self.jar("global/1.21/minecraft-server.jar")
        name = path.relative_to(self.base).as_posix()
        for kind in (tarfile.SYMTYPE, tarfile.LNKTYPE, tarfile.REGTYPE):
            with self.subTest(kind=kind):
                archive = self.base / "malformed.tar"
                with tarfile.open(archive, "w") as bundle:
                    bundle.add(path, arcname=name)
                    extra = tarfile.TarInfo(name if kind == tarfile.REGTYPE else "global/1.21/minecraft-client.jar")
                    extra.type = kind
                    extra.linkname = name
                    bundle.addfile(extra)
                compressed = archive.with_suffix(".zst")
                subprocess.run(["zstd", "-q", "-f", archive, "-o", compressed], check=True)
                with self.assertRaises(ValueError):
                    CACHE["restore"]("distribution", {"global": self.base / "target"}, compressed)
                self.assertFalse((self.base / "target").exists())
