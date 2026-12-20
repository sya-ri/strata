"""Exercise immutable preparation reuse and archive boundaries without network writes."""
import hashlib
import importlib.util
import io
import json
import os
from pathlib import Path
import tarfile
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

spec = importlib.util.spec_from_file_location("prepared", Path(__file__).parents[1] / "prepared-release.py")
prepared = importlib.util.module_from_spec(spec)
spec.loader.exec_module(prepared)


class PreparedReleaseTest(unittest.TestCase):
    def test_signed_destinations_follow_the_tagged_module_selection(self):
        for with_hangar, split in ((False, False), (True, False), (True, True)):
            with self.subTest(with_hangar=with_hangar, split=split), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                product, repository, output = root / "product", root / "repository", root / "prepared"
                release = product / "build/release"
                release.mkdir(parents=True)
                fabric = "strata-runtime-minecraft-fabric-1.20"
                coordinates = [fabric, "strata-api", "strata-runtime-paper", "strata-runtime-velocity"]
                records, plugins = [], {}
                for coordinate in coordinates:
                    suffixes = [".jar", "-sources.jar", "-javadoc.jar", ".pom", ".module"]
                    if coordinate != fabric:
                        suffixes.append("-plugin.jar")
                    for suffix in suffixes:
                        records.append(f"dev.s7a.strata:{coordinate}:{suffix}")
                        artifact = repository / f"dev/s7a/strata/{coordinate}/7.8.9/{coordinate}-7.8.9{suffix}"
                        artifact.parent.mkdir(parents=True, exist_ok=True)
                        contents = {".pom": "<project/>", ".module": '{"variants":[]}'}
                        artifact.write_text(contents.get(suffix, artifact.name), encoding="utf-8")
                        artifact.with_name(artifact.name + ".asc").write_bytes((artifact.name + " original signature").encode())
                        if suffix == "-plugin.jar" and coordinate != "strata-api":
                            plugins[coordinate.removeprefix("strata-runtime-").upper()] = {
                                "fileName": artifact.name, "sha256": prepared.sha256(artifact), "size": artifact.stat().st_size}
                (release / "maven-coordinates.txt").write_text("\n".join("dev.s7a.strata:" + name for name in coordinates) + "\n")
                (release / "maven-files.txt").write_text("\n".join(records) + "\n")
                distribution = release / f"modrinth/artifacts/{fabric}-7.8.9.jar"
                distribution.parent.mkdir(parents=True)
                distribution.write_bytes(distribution.name.encode())
                prepared.write_json(release / "modrinth/manifest.json", {"artifacts": [{
                    "gameVersion": "1.20", "versionNumber": "7.8.9+mc1.20", "githubAssetName": distribution.name,
                    "mavenCoordinate": f"dev.s7a.strata:{fabric}:7.8.9", "fileName": distribution.name,
                    "relativePath": "artifacts/" + distribution.name, "sha256": prepared.sha256(distribution),
                    "size": distribution.stat().st_size}]})
                if with_hangar:
                    prepared.write_json(release / "hangar/manifest.json", {"version": "7.8.9", "artifacts": plugins})
                expected_modules = release / "maven-coordinates.txt"
                if split:
                    expected_modules = product / "release/central-modules.txt"
                    expected_modules.parent.mkdir()
                    expected_modules.write_text("".join(f"dev.s7a.strata:{name}\n" for name in coordinates if name != fabric))
                notes = root / "notes.md"
                notes.write_text("Release notes")
                environment = {"ORG_GRADLE_PROJECT_signingInMemoryKey": "fixture key", "GITHUB_SHA": "b" * 40,
                               "GITHUB_RUN_ID": "123", "GITHUB_RUN_ATTEMPT": "1"}
                with patch.dict(os.environ, environment), patch.object(prepared.subprocess, "run") as run, patch.object(prepared.subprocess, "check_output", return_value=b"public key"):
                    prepared.prepare(product, repository, output, "v7.8.9", "a" * 40, "c" * 40, notes=notes)
                files = (output / "github-files.txt").read_text().splitlines()
                expected = {distribution.name} | ({plugin["fileName"] for plugin in plugins.values()} if with_hangar else set())
                self.assertEqual(expected, {Path(path).name for path in files})
                identity = prepared.validate(output, "v7.8.9", "a" * 40)
                self.assertIn("github-files.txt", identity["files"])
                moved = {"dev.s7a.strata:strata-runtime-paper:-plugin.jar",
                         "dev.s7a.strata:strata-runtime-velocity:-plugin.jar"} if with_hangar else set()
                central_records = [record for record in records if record not in moved and
                                   not (split and record.startswith(f"dev.s7a.strata:{fabric}:"))]
                self.assertEqual(expected_modules.read_bytes(), (output / "maven-coordinates.txt").read_bytes())
                self.assertEqual(central_records, (output / "maven-files.txt").read_text().splitlines())
                with ZipFile(output / "central-bundle.zip") as central:
                    self.assert_central_files(central, repository, central_records)
                    self.assertCountEqual(central.namelist(), (path.removeprefix("maven/") for path in identity["files"] if path.startswith("maven/")))
                verified = {Path(call.args[0][-1]) for call in run.call_args_list if "--verify" in call.args[0]}
                self.assertEqual(len(central_records) + len(moved) + int(split), len(verified))
                if split:
                    self.assertIn(f"modrinth/artifacts/{distribution.name}", files)
                    self.assertFalse(any(path.startswith(f"maven/dev/s7a/strata/{fabric}/") for path in identity["files"]))
                if with_hangar:
                    for item in prepared.read_json(output / "hangar/manifest.json")["artifacts"].values():
                        self.assertEqual(item["path"], item["canonicalPath"])
                        self.assertIn(item["path"], files)
                        self.assertFalse(item["path"].startswith("maven/"))
                for path in files:
                    original, = repository.rglob(Path(path).name)
                    self.assertIn(output / path, verified)
                    self.assertEqual(original.read_bytes(), (output / path).read_bytes())
                    self.assertEqual(original.with_name(original.name + ".asc").read_bytes(),
                                     (output / path).with_name(original.name + ".asc").read_bytes())
                (output / "github-files.txt").write_text("")
                with self.assertRaisesRegex(ValueError, "files differ"):
                    prepared.validate(output, "v7.8.9", "a" * 40)
                if split:
                    jar, = repository.rglob(distribution.name)
                    jar.with_suffix(".jar.asc").unlink()
                    with self.assertRaisesRegex(ValueError, "Missing Fabric signature"):
                        prepared.prepare(product, repository, root / "unsigned", "v7.8.9", "a" * 40, "c" * 40, notes=notes)
                    jar.write_bytes(b"changed binary")
                    with self.assertRaisesRegex(ValueError, "signed Maven artifact differ"):
                        prepared.prepare(product, repository, root / "changed", "v7.8.9", "a" * 40, "c" * 40, notes=notes)

    def test_new_modules_and_inconsistent_fabric_targets_require_review(self):
        policy = Path(__file__).parents[1] / "central-modules.txt"
        public = policy.read_text(encoding="utf-8").splitlines()
        self.assertIn("dev.s7a.strata:strata-api", public)
        fabric = "dev.s7a.strata:strata-runtime-minecraft-fabric-1.20"
        name = "strata-runtime-minecraft-fabric-1.20-7.8.9.jar"
        target = {"gameVersion": "1.20", "versionNumber": "7.8.9+mc1.20", "mavenCoordinate": f"{fabric}:7.8.9",
                  "fileName": name, "githubAssetName": name, "relativePath": f"artifacts/{name}"}
        with tempfile.TemporaryDirectory() as temporary:
            release = Path(temporary)
            manifest = release / "modrinth/manifest.json"

            def select(modules, targets):
                (release / "maven-coordinates.txt").write_text("\n".join(modules))
                prepared.write_json(manifest, {"artifacts": targets})
                return prepared.central_inventory(policy, release, [f"{m}:.jar" for m in modules], "7.8.9")

            modules = public + [fabric]
            self.assertEqual(set(public), select(modules, [target]))
            for changed in (modules + ["dev.s7a.strata:strata-experiment"], modules[1:]):
                with self.assertRaisesRegex(ValueError, "Review Central module selection"):
                    select(changed, [target])
            for targets in ([], [target, target], [{**target, "relativePath": "../other.jar"}],
                            [{**target, "versionNumber": "other"}], [{**target, "mavenCoordinate": public[0] + ":7.8.9"}]):
                with self.subTest(targets=targets), self.assertRaisesRegex(ValueError, "Fabric"):
                    select(modules, targets)

    def test_central_metadata_cannot_refer_to_an_omitted_strata_module(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            pom = directory / "example.pom"
            pom.write_text('<project xmlns="http://maven.apache.org/POM/4.0.0"><dependencies><dependency>'
                           '<groupId>dev.s7a.strata</groupId><artifactId>strata-api</artifactId>'
                           '</dependency></dependencies></project>')
            module = directory / "example.module"
            ref = {"group": "dev.s7a.strata", "module": "strata-api"}
            for metadata in ({"variants": [{"dependencies": [ref]}]}, {"variants": [{"available-at": ref}]},
                             {"component": ref, "variants": []}):
                prepared.write_json(module, metadata)
                for path in (pom, module):
                    prepared.check_central_dependencies(path, {"dev.s7a.strata:strata-api"})
                    with self.assertRaisesRegex(ValueError, "missing Central module strata-api"):
                        prepared.check_central_dependencies(path, set())

    def assert_central_files(self, central, repository, records):
        expected = {}
        for record in records:
            group, artifact, suffix = record.split(":")
            name = f"{group.replace('.', '/')}/{artifact}/7.8.9/{artifact}-7.8.9{suffix}"
            expected[name] = (repository / name).read_bytes()
            expected[name + ".asc"] = (repository / (name + ".asc")).read_bytes()
            for algorithm in ("md5", "sha1", "sha256", "sha512"):
                expected[name + "." + algorithm] = hashlib.new(algorithm, expected[name]).hexdigest().encode("ascii")
        self.assertCountEqual(expected.keys(), central.namelist())
        for name, data in expected.items():
            self.assertEqual(data, central.read(name), name)

    def test_installers_require_the_matching_pair_and_signed_payloads(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            repository = root / "repository"
            artifacts, records = {}, []
            for platform in ("paper", "velocity"):
                artifact = f"strata-runtime-{platform}"
                records.append(f"dev.s7a.strata:{artifact}:-plugin.jar")
                plugin = repository / f"dev/s7a/strata/{artifact}/7.8.9/{artifact}-7.8.9-plugin.jar"
                plugin.parent.mkdir(parents=True)
                plugin.write_bytes(platform.encode())
                plugin.with_name(plugin.name + ".asc").write_bytes(b"signature")
                artifacts[platform.upper()] = {"fileName": plugin.name, "size": plugin.stat().st_size,
                                               "sha256": prepared.sha256(plugin)}
            (root / "maven-coordinates.txt").write_text("dev.s7a.strata:strata-runtime-paper\ndev.s7a.strata:strata-runtime-velocity\n")
            (root / "maven-files.txt").write_text("\n".join(records))
            for case, override in (("missing", None), ("library", {"fileName": "strata-runtime-paper-7.8.9.jar"}),
                                   ("size", {"size": 0}), ("hash", {"sha256": "0" * 64})):
                with self.subTest(case=case):
                    changed = {"VELOCITY": artifacts["VELOCITY"]}
                    if override is not None:
                        changed["PAPER"] = {**artifacts["PAPER"], **override}
                    prepared.write_json(root / "hangar/manifest.json", {"version": "7.8.9", "artifacts": changed})
                    output = root / case
                    output.mkdir()
                    with self.assertRaisesRegex(ValueError, "Hangar"):
                        prepared.stage_publications(root, repository, output, "7.8.9")
            prepared.write_json(root / "hangar/manifest.json", {"version": "7.8.9", "artifacts": artifacts})
            with self.assertRaisesRegex(ValueError, "release inventory"):
                prepared.installable_plugins(root, "7.8.9", records[:-1])

    def test_reuse_requires_every_original_byte_and_source_identity(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            (root / "runtime.jar").write_bytes(b"published bytes")
            prepared.write_json(root / "prepared.json", {"schemaVersion": 1, "tag": "v7.8.9", "sourceCommit": "a" * 40,
                                                         "files": prepared.inventory(root)})
            prepared.validate(root, "v7.8.9", "a" * 40)
            with self.assertRaises(ValueError):
                prepared.validate(root, "v7.8.9", "b" * 40)
            (root / "runtime.jar").write_bytes(b"different bytes")
            with self.assertRaises(ValueError):
                prepared.validate(root, "v7.8.9", "a" * 40)

    def test_archive_rejects_traversal_and_links_before_extraction(self):
        for name, kind in (("../escape", tarfile.REGTYPE), ("link", tarfile.SYMTYPE)):
            with self.subTest(name=name), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                archive = root / "release.tar.gz"
                with tarfile.open(archive, "w:gz") as stream:
                    entry = tarfile.TarInfo(name)
                    entry.type = kind
                    entry.linkname = "../escape"
                    stream.addfile(entry, io.BytesIO())
                with self.assertRaises(ValueError):
                    prepared.unpack(archive, root / "restored", "v7.8.9", "a" * 40)
                self.assertFalse((root / "restored").exists())

    def test_failed_preparation_and_expired_inputs_never_rebuild(self):
        run = {"event": "workflow_dispatch", "head_branch": "master", "path": ".github/workflows/publish-release.yml"}
        for artifacts in ([], [{"name": "prepared-v7.8.9-1", "expired": True}]):
            with patch.dict(os.environ, {"GITHUB_REPOSITORY": "owner/repo"}), patch.object(prepared, "github", side_effect=[run, {"artifacts": artifacts}, {"immutable": False}]):
                with self.assertRaises(ValueError):
                    prepared.restore(123, "v7.8.9", "a" * 40, Path("unused"))

    def test_failed_destination_reuses_successful_preparation_and_original_archive(self):
        self.restore_fixture(expired=False)

    def test_expired_actions_artifact_uses_immutable_release_from_the_same_producer(self):
        self.restore_fixture(expired=True)

    def test_unsuccessful_preparation_and_changed_tag_are_rejected(self):
        for conclusion, tag_object in (("failure", "c" * 40), ("success", "d" * 40)):
            with self.subTest(conclusion=conclusion), self.assertRaises(ValueError):
                self.restore_fixture(expired=False, conclusion=conclusion, tag_object=tag_object)

    def restore_fixture(self, expired, conclusion="success", tag_object="c" * 40):
        """Simulate a failed publication run whose immutable preparation was retained."""
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source = root / "source"
            source.mkdir()
            (source / "runtime.jar").write_bytes(b"signed once")
            prepared.write_json(source / "prepared.json", {
                "schemaVersion": 1, "tag": "v7.8.9", "sourceCommit": "a" * 40, "tagObject": "c" * 40,
                "runId": 123, "runAttempt": 1, "controllerCommit": "b" * 40, "files": prepared.inventory(source),
            })
            archive = root / "original.tar.gz"
            with tarfile.open(archive, "w:gz") as stream:
                for file in source.iterdir():
                    stream.add(file, arcname=file.name)
            wrapper = root / "artifact.zip"
            with ZipFile(wrapper, "w") as files:
                files.write(archive, "release-prepared.tar.gz")
                files.writestr("release-prepared.sha256", prepared.sha256(archive))
            run = {"event": "workflow_dispatch", "head_branch": "master", "head_sha": "b" * 40,
                   "path": ".github/workflows/publish-release.yml", "conclusion": "failure"}
            artifact = {"name": "prepared-v7.8.9-1", "expired": expired, "id": 456,
                        "workflow_run": {"id": 123, "head_sha": "b" * 40},
                        "size_in_bytes": wrapper.stat().st_size, "digest": "sha256:" + prepared.sha256(wrapper)}
            responses = [run, {"artifacts": [artifact]}]
            if expired:
                responses.append({"immutable": True, "tag_name": "v7.8.9", "draft": False,
                                  "assets": [{"name": "release-prepared.tar.gz", "digest": "sha256:" + prepared.sha256(archive)}]})
            responses.append({"jobs": [{"name": "Prepare release", "conclusion": conclusion}]})

            def download(command, **kwargs):
                self.assertEqual("gh", command[0])
                if command[1] == "api":
                    self.assertTrue(command[2].endswith("/artifacts/456/zip"))
                    kwargs["stdout"].write(wrapper.read_bytes())
                    return
                self.assertIn("download", command)
                target = Path(command[command.index("--dir") + 1])
                (target / "release-prepared.tar.gz").write_bytes(archive.read_bytes())
                (target / "release-prepared.sha256").write_text(prepared.sha256(archive))

            with patch.dict(os.environ, {"GITHUB_REPOSITORY": "owner/repo"}), patch.object(prepared, "github", side_effect=responses), patch.object(prepared.subprocess, "run", side_effect=download):
                restored = prepared.restore(123, "v7.8.9", "a" * 40, root / "restored", tag_object)
            self.assertEqual(123, restored["runId"])
            self.assertEqual(archive.read_bytes(), (root / "release-prepared.tar.gz").read_bytes())


if __name__ == "__main__":
    unittest.main()
