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

    def test_only_a_timeout_and_a_complete_fallback_sample_switch_priorities(self):
        timeout = subprocess.TimeoutExpired("curl", 3)
        success = subprocess.CompletedProcess([], 0, "206 524288")
        self.run_command.side_effect = [timeout, success, subprocess.CompletedProcess([], 0)]
        mirror.main()
        first, second, change = self.run_command.call_args_list
        for request, base in ((first, mirror.PRIMARY), (second, mirror.FALLBACK)):
            self.assertEqual(base + PACKAGE, request.args[0][-1])
            self.assertEqual(3, request.kwargs["timeout"])
            self.assertIn("--range", request.args[0])
            self.assertIn("--max-filesize", request.args[0])
        self.assertEqual(["sudo", "-n", "sed", "-i"], change.args[0][:4])
        self.assertEqual(str(self.mirrors), change.args[0][-1])

    def test_no_write_for_fast_primary_unavailable_or_incomplete_samples(self):
        timeout = subprocess.TimeoutExpired("curl", 3)
        for responses in ([subprocess.CompletedProcess([], 0)], [subprocess.CalledProcessError(22, "curl")],
                          [timeout, timeout], [timeout, subprocess.CompletedProcess([], 0, "206 17")]):
            with self.subTest(responses=responses):
                self.run_command.reset_mock()
                self.run_command.side_effect = responses
                mirror.main()
                self.assertEqual(len(responses), self.run_command.call_count)
                self.assertTrue(all(call.args[0][0] == "curl" for call in self.run_command.call_args_list))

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
