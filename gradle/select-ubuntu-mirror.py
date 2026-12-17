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
UBUNTU = Path("/etc/apt/sources.list.d/ubuntu.sources")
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


def prefetch_browsers(cli):
    """Test the real transfer against the runner's existing index without installing any packages."""
    if not cli.is_file() or not UBUNTU.is_file() or UBUNTU.is_symlink():
        return None
    result = subprocess.run(
        ["node", str(cli), "install-deps", "--dry-run", "chromium", "firefox", "webkit"],
        capture_output=True, text=True, timeout=15,
    )
    # Playwright exits with 1 for missing packages. Do not interpret other diagnostics as APT arguments.
    lines = result.stdout.splitlines()
    if result.returncode != 1 or len(lines) < 2 or lines[0] != f"Missing system dependencies ({len(lines) - 1}):":
        return None
    if not all(re.fullmatch(r"  [a-z0-9][a-z0-9+.-]*[a-z0-9](?::[a-z0-9]+)?", line) for line in lines[1:]):
        return None
    packages = [line[2:] for line in lines[1:]]
    print(f"Preloading {len(packages)} browser packages from the runner's configured mirrors.", flush=True)
    return subprocess.run([
        "sudo", "-n", "timeout", "--kill-after=5s", "40s", "apt-get", "-o", f"Dir::Etc::SourceList={UBUNTU}",
        "-o", "Dir::Etc::SourceParts=-", "--download-only", "install", "--no-remove", "--yes",
        "--no-install-recommends", *packages,
    ]).returncode


def select_mirror(after_timeout, playwright=None):
    """Change only the first two priorities on a disposable runner with the known mirror list."""
    if os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted" or os.environ.get("RUNNER_OS") != "Linux":
        return
    if MIRRORS.is_symlink() or not MIRRORS.is_file():
        return
    if MIRRORS.read_text().splitlines() != [AZURE + "\tpriority:1", ARCHIVE + "\tpriority:2",
                                           "https://security.ubuntu.com/ubuntu/\tpriority:3"]:
        return
    # The release already has its own Playwright CLI. A fast download replaces four speculative samples.
    browser_timeout = False
    if playwright is not None:
        try:
            status = prefetch_browsers(playwright)
        except (OSError, UnicodeError, subprocess.SubprocessError):
            status = None
        if status == 0:
            return
        browser_timeout = status == 124
        if browser_timeout:
            print("Browser package download exceeded 40s. Checking the alternate mirror.")
        else:
            print("Browser preload unavailable. Comparing the configured mirrors before installation.")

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

    # An interrupted transfer has already tested Azure. Do not repeat it.
    mirrors = (ARCHIVE,) if after_timeout or browser_timeout else (AZURE, ARCHIVE)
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


def main(after_timeout=False, playwright=None):
    """The optimization is optional. The actual package installation must still succeed."""
    try:
        select_mirror(after_timeout, playwright)
    except (OSError, UnicodeError, subprocess.SubprocessError):
        print("Ubuntu mirror probe unavailable. Continuing with the runner configuration.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--after-timeout", action="store_true", help="Check the graphics fallback after a timed-out native transfer.")
    mode.add_argument("--playwright", type=Path, help="Preload browser dependencies using the resolved product CLI.")
    args = parser.parse_args()
    main(args.after_timeout, args.playwright)
