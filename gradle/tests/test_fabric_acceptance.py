"""Exercise the dedicated client selector and require matching fresh evidence at both ends."""
import importlib.util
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
