"""Test the hosted APT preference without using the network, sudo or the host mirror list."""
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("mirror", Path(__file__).parents[1] / "select-ubuntu-mirror.py")
mirror = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mirror)

PACKAGE = "pool/main/m/mesa/mesa-libgallium_26.0.0-1ubuntu1_amd64.deb"
MIRRORS = ("http://azure.archive.ubuntu.com/ubuntu/\tpriority:1\n"
           "https://archive.ubuntu.com/ubuntu/\tpriority:2\n"
           "https://security.ubuntu.com/ubuntu/\tpriority:3\n")


class UbuntuMirrorTest(unittest.TestCase):
    def setUp(self):
        directory = self.enterContext(tempfile.TemporaryDirectory())
        self.mirrors = Path(directory) / "mirrors"
        self.mirrors.write_text(MIRRORS)
        self.enterContext(patch.object(mirror, "MIRRORS", self.mirrors))
        self.enterContext(patch.dict(os.environ, RUNNER_ENVIRONMENT="github-hosted", RUNNER_OS="Linux"))
        self.metadata = self.enterContext(patch.object(subprocess, "check_output", return_value="Filename: " + PACKAGE))
        self.run_command = self.enterContext(patch.object(subprocess, "run"))

    def test_only_a_complete_https_sample_switches_priorities(self):
        self.run_command.side_effect = [subprocess.CompletedProcess([], 0, "206 1048576"), subprocess.CompletedProcess([], 0)]
        mirror.main()
        request, change = self.run_command.call_args_list
        self.assertEqual("https://archive.ubuntu.com/ubuntu/" + PACKAGE, request.args[0][-1])
        self.assertEqual(3, request.kwargs["timeout"])
        self.assertIn("0-1048575", request.args[0])
        self.assertIn("--max-filesize", request.args[0])
        self.assertEqual(["sudo", "-n", "sed", "-i"], change.args[0][:4])
        self.assertEqual(str(self.mirrors), change.args[0][-1])

    def test_no_write_for_slow_unavailable_or_incomplete_samples(self):
        for response in (subprocess.CalledProcessError(22, "curl"), subprocess.TimeoutExpired("curl", 3),
                         subprocess.CompletedProcess([], 0, "206 17"), subprocess.CompletedProcess([], 0, "200 1048576")):
            with self.subTest(response=response):
                self.run_command.reset_mock()
                self.run_command.side_effect = [response]
                mirror.main()
                self.run_command.assert_called_once()
                self.assertEqual("curl", self.run_command.call_args.args[0][0])

    def test_unrelated_hosts_mirrors_and_paths_are_left_alone(self):
        with patch.dict(os.environ, RUNNER_ENVIRONMENT="self-hosted"):
            mirror.main()
        with patch.dict(os.environ, RUNNER_OS="Windows"):
            mirror.main()
        self.mirrors.write_text(MIRRORS.replace("priority:1", "priority:4"))
        mirror.main()
        self.metadata.assert_not_called()
        self.mirrors.write_text(MIRRORS)
        self.metadata.return_value = "Filename: https://example.invalid/other.deb"
        mirror.main()
        self.run_command.assert_not_called()
