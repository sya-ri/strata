"""Compare the hosted runner's Ubuntu package mirrors before a large or stalled download."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import math
import os
from pathlib import Path
import re
import subprocess
import time

SAMPLE_BYTES = 1024 * 1024
MIRRORS = Path("/etc/apt/apt-mirrors.txt")
AZURE = "http://azure.archive.ubuntu.com/ubuntu/"
ARCHIVE = "https://archive.ubuntu.com/ubuntu/"


def transfer_seconds(url):
    """Discard the sample. APT resolves and verifies every real package independently."""
    start = time.monotonic()
    try:
        result = subprocess.run(
            ["curl", "--disable", "--silent", "--fail", "--range", f"0-{SAMPLE_BYTES - 1}", "--max-filesize", str(SAMPLE_BYTES),
             "--output", os.devnull, "--write-out", "%{http_code} %{size_download}", url],
            stdout=subprocess.PIPE, text=True, check=True, timeout=3,
        )
    except (OSError, UnicodeError, subprocess.SubprocessError):
        return math.inf
    return time.monotonic() - start if result.stdout == f"206 {SAMPLE_BYTES}" else math.inf


def select_mirror(after_timeout):
    """Change only the first two priorities on a disposable runner with the known mirror list."""
    if os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted" or os.environ.get("RUNNER_OS") != "Linux":
        return
    if MIRRORS.is_symlink() or not MIRRORS.is_file():
        return
    if MIRRORS.read_text().splitlines() != [AZURE + "\tpriority:1", ARCHIVE + "\tpriority:2",
                                           "https://security.ubuntu.com/ubuntu/\tpriority:3"]:
        return
    # The browser install can stall in universe even when main is fast. Native graphics need only main.
    packages = {"mesa-libgallium": "pool/main/m/mesa/mesa-libgallium"}
    if not after_timeout:
        packages["libflite1"] = "pool/universe/f/flite/libflite1"
    metadata = subprocess.check_output(["apt-cache", "show", *packages], text=True, timeout=5)
    samples = []
    for prefix in packages.values():
        paths = re.findall(r"^Filename: (" + re.escape(prefix) + r"_[\w.+~:-]+\.deb)$", metadata, re.MULTILINE)
        if not paths:
            print("Missing package sample in the local APT index. Keeping the runner mirror order.")
            return
        # The base release remains available after updates roll over.
        samples.append(paths[-1])

    # An interrupted native transfer has already tested Azure. Do not repeat it.
    mirrors = (ARCHIVE,) if after_timeout else (AZURE, ARCHIVE)
    with ThreadPoolExecutor(max_workers=len(mirrors) * len(samples)) as pool:
        probes = {mirror: [pool.submit(transfer_seconds, mirror + path) for path in samples] for mirror in mirrors}
        slowest = {mirror: max(task.result() for task in tasks) for mirror, tasks in probes.items()}
    for mirror, seconds in slowest.items():
        print(f"Slowest Ubuntu sample from {mirror} took {seconds:.3f}s." if math.isfinite(seconds)
              else f"Incomplete Ubuntu sample from {mirror}.")
    if slowest[ARCHIVE] < slowest.get(AZURE, math.inf):
        subprocess.run(["sudo", "-n", "sed", "-i", "-e", "1s/priority:1$/priority:2/", "-e",
                        "2s/priority:2$/priority:1/", str(MIRRORS)], check=True, timeout=5)
        print("Ubuntu HTTPS archive passed the package transfer check. Keeping Azure as the fallback.")


def main(after_timeout=False):
    """The optimization is optional. The actual package installation must still succeed."""
    try:
        select_mirror(after_timeout)
    except (OSError, UnicodeError, subprocess.SubprocessError):
        print("Ubuntu mirror probe unavailable. Continuing with the runner configuration.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--after-timeout", action="store_true", help="Check the graphics fallback after a timed-out native transfer.")
    main(parser.parse_args().after_timeout)
