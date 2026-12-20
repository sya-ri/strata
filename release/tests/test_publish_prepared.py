"""Exercise publication and partial retries without rebuilding or contacting a service."""
import importlib.util
from itertools import product
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, urlparse

spec = importlib.util.spec_from_file_location("publisher", Path(__file__).parents[1] / "publish-prepared.py")
publisher = importlib.util.module_from_spec(spec)
spec.loader.exec_module(publisher)


class PublishPreparedTest(unittest.TestCase):
    def test_central_upload_uses_the_reconciler_identity_and_never_retries_uncertain_writes(self):
        for uncertain in (False, True):
            with self.subTest(uncertain=uncertain), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary) / "prepared"
                root.mkdir()
                (root / "central-bundle.zip").write_bytes(b"original signed bundle")
                (root / "maven-coordinates.txt").write_text("dev.s7a.strata:strata-api\n")
                (root / "prepared.json").write_text(json.dumps({"tag": "v7.8.9"}))
                with patch.dict(os.environ, {"ORG_GRADLE_PROJECT_mavenCentralUsername": "user", "ORG_GRADLE_PROJECT_mavenCentralPassword": "test-token"}), patch.object(publisher, "verify_signatures"), patch.object(publisher, "reconcile", return_value={"state": "absent"}), patch.object(publisher.urllib.request, "build_opener") as opener:
                    upload = opener.return_value.open
                    upload.return_value.__enter__.return_value.read.return_value = b"00000000-0000-0000-0000-000000000001"
                    if uncertain:
                        upload.side_effect = TimeoutError("Unknown upload outcome")
                        with self.assertRaises(TimeoutError):
                            publisher.central(root, "release", True)
                    else:
                        publisher.central(root, "release", True)
                    upload.assert_called_once()
                    request = upload.call_args.args[0]
                    self.assertEqual({"publishingType": ["AUTOMATIC"], "name": ["dev.s7a.strata-7.8.9"]}, parse_qs(urlparse(request.full_url).query))
                    self.assertIn(b"original signed bundle", request.data)

    def test_central_verification_and_exact_retry_do_not_upload(self):
        for operation in ("release", "verify"):
            with patch.object(publisher, "verify_signatures"), patch.object(publisher, "reconcile", return_value={"state": "exact"}), patch.object(publisher.urllib.request, "build_opener") as opener:
                publisher.central(Path("prepared"), operation, False)
                opener.assert_not_called()

    def test_github_resumes_only_missing_assets_and_preserves_original_preparation_bytes(self):
        inventories = ((False, False), (True, False), (True, True))
        for (include_plugins, split), (already_exists, delayed_reads) in product(inventories, ((False, 0), (False, 2), (False, 5), (True, 0))):
            with self.subTest(plugins=include_plugins, split=split, exists=already_exists, delay=delayed_reads), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary) / "prepared"
                (root / "modrinth/artifacts").mkdir(parents=True)
                name = "strata-runtime-minecraft-fabric-1.20-7.8.9.jar"
                (root / "modrinth/artifacts" / name).write_bytes(b"canonical jar")
                canonical = root / ("modrinth/artifacts" if split else "maven/dev/s7a/strata/strata-runtime-minecraft-fabric-1.20/7.8.9")
                canonical.mkdir(parents=True, exist_ok=True)
                (canonical / name).write_bytes(b"canonical jar")
                (canonical / (name + ".asc")).write_bytes(b"original prepared signature")
                files = [canonical / name]
                plugins = {}
                for platform in ("paper", "velocity"):
                    parent = "hangar/artifacts" if split else f"maven/dev/s7a/strata/strata-runtime-{platform}/7.8.9"
                    plugin = root / parent / f"strata-runtime-{platform}-7.8.9-plugin.jar"
                    plugin.parent.mkdir(parents=True, exist_ok=True)
                    plugin.write_bytes((platform + " installable plugin").encode())
                    plugin.with_name(plugin.name + ".asc").write_bytes((platform + " original signature").encode())
                    plugins[platform.upper()] = {"path": plugin.relative_to(root).as_posix()}
                    if include_plugins:
                        files.append(plugin)
                publisher.prepared.write_json(root / "hangar/manifest.json", {"artifacts": plugins})
                if include_plugins:
                    (root / "github-files.txt").write_text("".join(path.relative_to(root).as_posix() + "\n" for path in files))
                (root.parent / "release-prepared.tar.gz").write_bytes(b"original archive")
                (root / "modrinth/manifest.json").write_text(json.dumps({"artifacts": [{"githubAssetName": name, "fileName": name, "mavenCoordinate": "dev.s7a.strata:strata-runtime-minecraft-fabric-1.20:7.8.9", "relativePath": "artifacts/" + name}]}))
                draft = {"id": 42, "draft": True, "assets": [{"name": name}] if already_exists else []}
                reads = [draft if already_exists else None] + ([] if already_exists else [None] * delayed_reads + [draft]) + [{"draft": False}]
                with patch.dict(os.environ, {"GITHUB_REPOSITORY": "owner/repo"}), patch.object(publisher, "verify_signatures"), patch.object(publisher.urllib.request, "urlopen") as download, patch.object(publisher.time, "sleep") as sleep, patch.object(publisher.subprocess, "check_output", side_effect=[json.dumps(value).encode() for value in reads]), patch.object(publisher.subprocess, "run") as run:
                    if delayed_reads == 5:
                        with self.assertRaisesRegex(ValueError, "draft is not yet visible"):
                            publisher.github_release(root, "release", {"tag": "v7.8.9"})
                    else:
                        publisher.github_release(root, "release", {"tag": "v7.8.9"})
                    download.assert_not_called()
                    self.assertEqual(min(delayed_reads, 4), sleep.call_count)
                commands = [call.args[0] for call in run.call_args_list]
                uploads = [Path(command[-1]).name for command in commands if command[:3] == ["gh", "release", "upload"]]
                expected = {path.name + suffix for path in files for suffix in ("", ".asc")} | {"SHA256SUMS", "release-prepared.tar.gz"}
                if already_exists:
                    expected.remove(name)
                self.assertEqual(set() if delayed_reads == 5 else expected, set(uploads))
                if delayed_reads == 5:
                    self.assertFalse(any(command[:4] == ["gh", "api", "--method", "PATCH"] for command in commands))
                self.assertEqual(b"original archive", (root.parent / "github-bundle/release-prepared.tar.gz").read_bytes())
                self.assertEqual(b"original prepared signature", (root.parent / "github-bundle" / (name + ".asc")).read_bytes())
                self.assertEqual(0 if already_exists else 1, sum(command[:3] == ["gh", "release", "create"] for command in commands))
                self.assertFalse(any("gradlew" in str(command) for command in commands))
                bundle = root.parent / "github-bundle"
                self.assertEqual({path.name + suffix for path in files for suffix in ("", ".asc")} | {"SHA256SUMS", "release-prepared.tar.gz"},
                                 {path.name for path in bundle.iterdir()})
                for path in files:
                    for suffix in ("", ".asc"):
                        saved = path.with_name(path.name + suffix)
                        self.assertEqual(saved.read_bytes(), (bundle / saved.name).read_bytes())
                        self.assertIn(f"{publisher.prepared.sha256(saved)}  {saved.name}\n", (bundle / "SHA256SUMS").read_text())
                if delayed_reads != 5:
                    with patch.object(publisher, "verify_signatures"), patch.object(publisher.subprocess, "check_output", return_value=b'{"draft": false}'), patch.object(publisher.subprocess, "run") as verify:
                        publisher.github_release(root, "verify", {"tag": "v7.8.9"})
                    self.assertEqual(1, verify.call_count)
                    self.assertIn("github-release-preflight.sh", verify.call_args.args[0][1])


if __name__ == "__main__":
    unittest.main()
