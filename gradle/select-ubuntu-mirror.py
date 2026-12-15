"""Check the hosted runner's Ubuntu HTTPS mirror before a large or stalled download."""
import os
from pathlib import Path
import re
import subprocess

SAMPLE_BYTES = 1024 * 1024
MIRRORS = Path("/etc/apt/apt-mirrors.txt")
ARCHIVE = "https://archive.ubuntu.com/ubuntu/"


def select_mirror():
    """Change only the first two priorities on a disposable runner with the known mirror list."""
    if os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted" or os.environ.get("RUNNER_OS") != "Linux":
        return
    if MIRRORS.is_symlink() or not MIRRORS.is_file():
        return
    if MIRRORS.read_text().splitlines() != ["http://azure.archive.ubuntu.com/ubuntu/\tpriority:1", ARCHIVE + "\tpriority:2",
                                           "https://security.ubuntu.com/ubuntu/\tpriority:3"]:
        return
    # Use a path from the local index. The base release remains available after updates roll over.
    metadata = subprocess.check_output(["apt-cache", "show", "mesa-libgallium"], text=True, timeout=5)
    paths = re.findall(r"^Filename: (pool/main/m/mesa/mesa-libgallium_[\w.+~:-]+\.deb)$", metadata, re.MULTILINE)
    if not paths:
        print("No package sample in the local APT index. Keeping the runner mirror order.")
        return
    # The sample is discarded. APT resolves and verifies every package independently.
    result = subprocess.run(
        ["curl", "--disable", "--silent", "--fail", "--range", f"0-{SAMPLE_BYTES - 1}", "--max-filesize", str(SAMPLE_BYTES),
         "--output", os.devnull, "--write-out", "%{http_code} %{size_download}", ARCHIVE + paths[-1]],
        stdout=subprocess.PIPE, text=True, check=True, timeout=3,
    )
    if result.stdout != f"206 {SAMPLE_BYTES}":
        return
    subprocess.run(["sudo", "-n", "sed", "-i", "-e", "1s/priority:1$/priority:2/", "-e",
                    "2s/priority:2$/priority:1/", str(MIRRORS)], check=True, timeout=5)
    print("Ubuntu HTTPS archive passed the package transfer check. Keeping Azure as the fallback.")


def main():
    """The optimization is optional. The actual package installation must still succeed."""
    try:
        select_mirror()
    except (OSError, UnicodeError, subprocess.SubprocessError):
        print("Ubuntu mirror probe unavailable. Continuing with the runner configuration.")


if __name__ == "__main__":
    main()
