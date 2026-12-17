"""Exercise the dedicated client selector and require matching fresh evidence at both ends."""
import hashlib
import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch


SCRIPT = Path(__file__).parents[2] / "integration/fabric/run_acceptance.py"
SPEC = importlib.util.spec_from_file_location("fabric_acceptance", SCRIPT)
ACCEPTANCE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(ACCEPTANCE)


class FabricAcceptanceTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.home = self.root / "gradle home"
        self.enterContext(patch.dict(ACCEPTANCE.os.environ, GRADLE_USER_HOME=str(self.home)))

    def server_inputs(self):
        cache = self.home / "caches/fabric-loom/1.21"
        cache.mkdir(parents=True)
        jar = cache / "minecraft-server.jar"
        jar.write_bytes(b"bundle")
        (cache / "minecraft-extracted_server.jar").write_bytes(b"wrong")
        download = {"sha1": hashlib.sha1(jar.read_bytes()).hexdigest(), "size": jar.stat().st_size}
        metadata = cache / "mojang_minecraft_info.json"
        metadata.write_text(json.dumps({"id": "1.21", "downloads": {"server": download}}), encoding="utf-8")
        return jar, metadata

    def test_stages_only_the_original_distribution_and_keeps_each_server_independent(self):
        original, _ = self.server_inputs()
        for name in ("first", "second"):
            settings = self.root / name / "settings"
            self.assertTrue(ACCEPTANCE.stage_server_jar("1.21", settings))
            installed = settings / ".fabric/1.21-server.jar"
            self.assertEqual(installed.read_bytes(), b"bundle")
            installed.write_bytes(b"modified")
            self.assertEqual(original.read_bytes(), b"bundle")

    def test_absent_distribution_or_metadata_leaves_download_to_the_installer(self):
        jar, metadata = self.server_inputs()
        settings = self.root / "settings"
        self.assertFalse(ACCEPTANCE.stage_server_jar("1.21.1", settings))
        jar.unlink()
        self.assertFalse(ACCEPTANCE.stage_server_jar("1.21", settings))
        metadata.unlink()
        jar.write_bytes(b"bundle")
        self.assertFalse(ACCEPTANCE.stage_server_jar("1.21", settings))
        self.assertFalse(settings.exists())

    def test_launcher_receives_the_bundle_outside_its_disposable_output_directory(self):
        self.server_inputs()
        with patch.object(ACCEPTANCE, "ROOT", self.root), patch.object(sys, "argv", ["test", "1.21"]), \
             patch.object(ACCEPTANCE.subprocess, "Popen", side_effect=OSError("stop before launch")) as launch:
            with self.assertRaisesRegex(OSError, "stop before launch"):
                ACCEPTANCE.main()
        arguments = dict(value.split("=", 1) for value in launch.call_args.args[0] if value.startswith("-Pstrata.fabric."))
        settings = Path(arguments["-Pstrata.fabric.serverSettings"])
        self.assertEqual((settings / ".fabric/1.21-server.jar").read_bytes(), b"bundle")
        self.assertFalse(Path(arguments["-Pstrata.fabric.serverDirectory"]).exists())

    def test_wrong_release_size_or_digest_never_reaches_the_launcher(self):
        jar, metadata = self.server_inputs()
        valid = metadata.read_text(encoding="utf-8")
        for version, payload in (("1.20", b"bundle"), ("1.21", b"short"), ("1.21", b"broken")):
            with self.subTest(version=version, payload=payload), patch.object(ACCEPTANCE.subprocess, "Popen") as launch, \
                 patch.object(ACCEPTANCE, "ROOT", self.root), patch.object(sys, "argv", ["test", "1.21", "--transport-only"]):
                jar.write_bytes(payload)
                metadata.write_text(valid.replace("1.21", version), encoding="utf-8")
                with self.assertRaises(RuntimeError):
                    ACCEPTANCE.main()
                launch.assert_not_called()
                self.assertFalse(list((self.root / "build").rglob("1.21-server.jar")))

    def test_only_the_additional_transport_run_uses_the_bounded_client(self):
        for arguments, ci, expected in (([], True, ["runClientGameTest", "runProductionClientGameTest"]),
                                        (["--development-only"], True, ["runClientGameTest"]),
                                        (["--transport-only"], True, ["runClientGameTest"]),
                                        (["--transport-only"], False, ["runClientGameTest"])):
            environment = dict(ACCEPTANCE.os.environ, GITHUB_ACTIONS=str(ci).lower())
            with self.subTest(arguments=arguments, ci=ci), patch.object(ACCEPTANCE.os, "environ", environment):
                commands = []
                output = None

                def launch_server(command, **kwargs):
                    nonlocal output
                    reuse = ci and "--transport-only" in arguments
                    self.assertEqual("--daemon" in command, reuse)
                    self.assertEqual("--no-daemon" in command, not reuse)
                    output = Path(kwargs["stdout"].name).parent
                    kwargs["stdout"].write("Done (1s)!\n")
                    kwargs["stdout"].flush()
                    server.returncode = 0
                    return server

                def launch_client(command, **kwargs):
                    commands.append(command)
                    task = next(value.split(":")[-1] for value in command if value.startswith(":integration:"))
                    if "--transport-only" in arguments:
                        folder = "minecraft-canvas-terminal-default"
                    else:
                        folder = "minecraft-production-verification" if task == "runProductionClientGameTest" else "minecraft-verification"
                    client = self.root / "integration/minecraft-fabric-26.4/build" / folder / "fabric-client.properties"
                    client.parent.mkdir(parents=True, exist_ok=True)
                    shared = f"runId={output.name}\nserver=dedicated\ninput=confirmed\n"
                    count = 2 * len(commands)
                    client.write_text(shared + "reconnect=confirmed\nupdate=visible\n", encoding="utf-8")
                    (output / "server.properties").write_text(shared + f"connections={count}\ncompletions={count}\nshutdown=confirmed\n", encoding="utf-8")

                with patch.object(ACCEPTANCE, "ROOT", self.root), patch.object(sys, "argv", ["test", "26.4", *arguments]), \
                     patch.object(ACCEPTANCE.subprocess, "Popen", side_effect=launch_server) as server, \
                     patch.object(ACCEPTANCE.subprocess, "run", side_effect=launch_client):
                    ACCEPTANCE.main()
                self.assertTrue((output / "stop").is_file())
                self.assertEqual(len(commands), len(expected))
                for command, task in zip(commands, expected):
                    self.assertIn("--no-daemon", command)
                    self.assertNotIn("--daemon", command)
                    self.assertIn(f":integration:minecraft-fabric-26.4:{task}", command)
                    self.assertIn(f"-Pstrata.fabric.run={output.name}", command)
                    self.assertEqual("-Pstrata.fabric.transportOnly=true" in command, "--transport-only" in arguments)
                    self.assertEqual("-Pstrata.canvas.scope=terminal-only" in command, "--transport-only" in arguments)

    def test_missing_duplicate_stale_or_incomplete_evidence_is_rejected(self):
        receipt = self.root / "server"
        client = self.root / "client"
        shared = "runId=current\nserver=dedicated\ninput=confirmed\n"
        client_proof = shared + "update=visible\nreconnect=confirmed\n"
        server_proof = shared + "connections=2\ncompletions=2\n"
        for candidates, observed, recorded in (
            ([], client_proof, server_proof),
            ([client, client], client_proof, server_proof),
            ([client], client_proof.replace("current", "previous"), server_proof),
            ([client], client_proof.replace("visible", "missing"), server_proof),
            ([client], client_proof, server_proof.replace("connections=2", "connections=3")),
            ([client], client_proof, server_proof.replace("completions=2", "completions=1")),
            ([client], client_proof, server_proof.replace("current", "previous")),
        ):
            with self.subTest(observed=observed, recorded=recorded):
                client.write_text(observed, encoding="utf-8")
                receipt.write_text(recorded, encoding="utf-8")
                with self.assertRaises(RuntimeError):
                    ACCEPTANCE.verify_exchange(candidates, receipt, "current", 0)
