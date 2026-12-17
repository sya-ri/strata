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
        self.sources = Path(directory) / "ubuntu.sources"
        self.sources.touch()
        self.enterContext(patch.object(mirror, "UBUNTU", self.sources))
        self.cli = Path(directory) / "cli.js"
        self.cli.touch()
        self.missing = subprocess.CompletedProcess([], 1, "Missing system dependencies (2):\n  libflite1\n  libstdc++6:amd64\n")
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

    def test_release_prefetch_replaces_samples_and_bounds_only_the_ubuntu_download(self):
        self.run_command.side_effect = [self.missing, subprocess.CompletedProcess([], 0)]
        mirror.main(playwright=self.cli)
        self.metadata.assert_not_called()
        probe, download = self.run_command.call_args_list
        self.assertEqual(["node", str(self.cli), "install-deps", "--dry-run", "chromium", "firefox", "webkit"], probe.args[0])
        self.assertEqual(15, probe.kwargs["timeout"])
        self.assertEqual([
            "sudo", "-n", "timeout", "--kill-after=5s", "40s", "apt-get", "-o", f"Dir::Etc::SourceList={self.sources}",
            "-o", "Dir::Etc::SourceParts=-", "--download-only", "install", "--no-remove", "--yes",
            "--no-install-recommends", "libflite1", "libstdc++6:amd64",
        ], download.args[0])

    def test_release_timeout_requires_both_archive_sections_before_switching(self):
        self.metadata.return_value += "\nFilename: " + SPEECH
        for slowest in (0.2, math.inf):
            with self.subTest(slowest=slowest):
                self.run_command.reset_mock()
                self.run_command.side_effect = [self.missing, subprocess.CompletedProcess([], 124), subprocess.CompletedProcess([], 0)]
                samples = {mirror.ARCHIVE + PACKAGE: 0.1, mirror.ARCHIVE + SPEECH: slowest}
                with patch.object(mirror, "transfer_seconds", side_effect=samples.__getitem__) as transfer:
                    mirror.main(playwright=self.cli)
                self.assertCountEqual([call.args[0] for call in transfer.call_args_list], samples.keys())
                if math.isfinite(slowest):
                    self.assertEqual(self.run_command.call_args.args[0][:4], ["sudo", "-n", "sed", "-i"])
                else:
                    self.assertEqual(2, self.run_command.call_count)

    def test_unknown_cli_output_never_reaches_the_privileged_download(self):
        for code, result in [
                (0, self.missing.stdout), (2, self.missing.stdout), (1, ""), (1, "apt-get failed"),
                (1, "Missing system dependencies (0):"), (1, "Missing system dependencies (1):\n  foo\n  bar"),
                *((1, "Missing system dependencies (1):\n  " + name)
                  for name in ("--no-download", "-oDPkg::Options::", "foo bar", "foo-", "foo+", "lib=1", "../x.deb", "x;id"))]:
            with self.subTest(code=code, result=result):
                self.run_command.reset_mock()
                self.run_command.return_value = subprocess.CompletedProcess([], code, result)
                self.assertIsNone(mirror.prefetch_browsers(self.cli))
                self.run_command.assert_called_once()
                self.assertEqual("node", self.run_command.call_args.args[0][0])

    def test_stale_package_lists_keep_the_normal_mirror_comparison(self):
        self.metadata.return_value += "\nFilename: " + SPEECH
        for commands in ([self.missing, subprocess.CompletedProcess([], 100)], [subprocess.TimeoutExpired("node", 15)]):
            with self.subTest(commands=commands):
                self.run_command.reset_mock()
                self.run_command.side_effect = commands
                with patch.object(mirror, "transfer_seconds", return_value=0.1) as transfer:
                    mirror.main(playwright=self.cli)
                self.assertEqual(4, transfer.call_count)
                self.assertEqual(len(commands), self.run_command.call_count)

    def test_release_does_not_preload_on_unrecognized_runners_or_missing_inputs(self):
        with patch.dict(os.environ, RUNNER_ENVIRONMENT="self-hosted"):
            mirror.main(playwright=self.cli)
        self.mirrors.write_text(MIRRORS.replace("priority:1", "priority:4"))
        mirror.main(playwright=self.cli)
        self.mirrors.write_text(MIRRORS)
        self.assertIsNone(mirror.prefetch_browsers(self.cli.with_suffix(".missing")))
        with patch.object(mirror, "UBUNTU", self.sources.with_suffix(".missing")):
            self.assertIsNone(mirror.prefetch_browsers(self.cli))
        self.run_command.assert_not_called()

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
