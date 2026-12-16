"""Test the hosted APT preference without using the network, sudo or the host mirror list."""
import importlib.util
import math
import os
from pathlib import Path
import subprocess
import threading
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("mirror", Path(__file__).parents[1] / "select-ubuntu-mirror.py")
mirror = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mirror)

PACKAGE = "pool/main/m/mesa/mesa-libgallium_26.0.0-1ubuntu1_amd64.deb"
SPEECH = "pool/universe/f/flite/libflite1_2.2-7build1_amd64.deb"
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
        mirror.main(after_timeout=True)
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
                mirror.main(after_timeout=True)
                self.run_command.assert_called_once()
                self.assertEqual("curl", self.run_command.call_args.args[0][0])

    def test_browsers_compare_both_archive_sections_before_switching(self):
        self.metadata.return_value += "\nFilename: " + SPEECH
        for azure, archive, switch in (
                ((0.1, 0.2), (0.3, 0.4), False),
                ((0.4, 0.2), (0.1, 0.4), False),
                ((0.2, 0.3), (0.1, 2.0), False),
                ((0.1, 2.0), (0.2, 0.3), True),
                ((math.inf, 0.5), (0.6, 0.2), True),
                ((0.2, math.inf), (math.inf, 0.2), False)):
            with self.subTest(azure=azure, archive=archive):
                self.run_command.reset_mock()
                expected = {base + path: seconds for base, times in ((mirror.AZURE, azure), (mirror.ARCHIVE, archive))
                            for path, seconds in zip((PACKAGE, SPEECH), times)}
                with patch.object(mirror, "transfer_seconds", side_effect=expected.__getitem__) as transfer:
                    mirror.main()
                self.assertCountEqual([call.args[0] for call in transfer.call_args_list], expected.keys())
                self.assertEqual(self.run_command.call_count, int(switch))
        self.metadata.assert_called_with(["apt-cache", "show", "mesa-libgallium", "libflite1"], text=True, timeout=5)

    def test_four_transfers_start_together_and_one_slow_origin_cannot_win(self):
        self.metadata.return_value += "\nFilename: " + SPEECH
        start = threading.Barrier(4, timeout=5)

        def respond(command, **kwargs):
            if command[0] == "curl":
                start.wait()
                if command[-1] == mirror.AZURE + SPEECH:
                    raise subprocess.TimeoutExpired(command, kwargs["timeout"])
            return subprocess.CompletedProcess(command, 0, "206 1048576")

        self.run_command.side_effect = respond
        mirror.main()
        self.assertEqual(self.run_command.call_count, 5)
        self.assertEqual(self.run_command.call_args.args[0][:4], ["sudo", "-n", "sed", "-i"])

    def test_missing_or_untrusted_second_package_keeps_the_original_order(self):
        for sample in ("", "pool/universe/f/flite/libflite1_../other.deb", "https://example.invalid/" + SPEECH):
            with self.subTest(sample=sample):
                self.metadata.return_value = "Filename: " + PACKAGE + "\nFilename: " + sample
                mirror.main()
                self.run_command.assert_not_called()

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
