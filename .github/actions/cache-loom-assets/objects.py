"""Keep only the extra content-addressed objects downloaded after a shared Loom cache hit."""
import hashlib
import os
from pathlib import Path
import re
import shutil
import sys


def objects(directory):
    """Ignore auxiliary files and never follow cache links."""
    if directory.is_symlink() or not directory.is_dir():
        return
    for bucket in directory.iterdir():
        if not re.fullmatch("[0-9a-f]{2}", bucket.name) or bucket.is_symlink() or not bucket.is_dir():
            continue
        for item in bucket.iterdir():
            if (re.fullmatch("[0-9a-f]{40}", item.name) and item.name.startswith(bucket.name)
                    and not item.is_symlink() and item.is_file()):
                yield item


def copy_objects(source, destination, exclude=()):
    """Copy only verified additions into fresh paths. Loom still resolves the index and checks the client."""
    count = 0
    if destination.is_symlink():
        return count
    for item in objects(source):
        if item.name in exclude:
            continue
        target = destination / item.name[:2] / item.name
        if target.parent.is_symlink() or target.is_symlink() or target.exists():
            continue
        with item.open("rb") as stream:
            if hashlib.file_digest(stream, "sha1").hexdigest() != item.name:
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            stream.seek(0)
            with target.open("xb") as output:
                shutil.copyfileobj(stream, output)
        count += 1
    return count


def update(mode, directory, temporary):
    """Snapshot the base on a miss and stage a delta only after a successful check."""
    extra = temporary / "loom-extra-objects"
    baseline = temporary / "loom-shared-objects.txt"
    if mode == "restore":
        print(f"Restored {copy_objects(extra, directory)} additional Loom objects.")
    elif mode == "record":
        baseline.write_text("".join(item.name + "\n" for item in objects(directory)), encoding="ascii")
    elif mode == "stage":
        before = set(baseline.read_text(encoding="ascii").splitlines())
        if before:
            print(f"Staged {copy_objects(directory, extra, before)} additional Loom objects.")
    else:
        raise ValueError("Expected restore, record or stage")


if __name__ == "__main__":
    home = Path(os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle")
    update(sys.argv[1], home / "caches/fabric-loom/assets/objects", Path(os.environ["RUNNER_TEMP"]))
