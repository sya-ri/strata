"""Share a fresh Gradle model within one run and cache only its external library bytes."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile


INVENTORY = "build/qodana/declarations.json"
VIEWS = "build/qodana/source-views.json"
MODULES = ".idea/modules.xml"
MODEL = {INVENTORY, VIEWS, MODULES, ".idea/misc.xml", "strata.ipr", "build/qodana/compiler-sdks.json",
         "build/qodana/ide-config/options/jdk.table.xml", "build/qodana/gradle.log"}


def records(value):
    """Visit compiler friends and dependencies in every compilation, including auxiliary owners."""
    if isinstance(value, dict):
        yield value
        for child in value.values():
            yield from records(child)
    elif isinstance(value, list):
        for child in value:
            yield from records(child)


def model_paths(root, read, revision):
    """Select only generated metadata, compiler outputs and projected sources for this checkout."""
    inventory = json.loads(read(INVENTORY))
    views = json.loads(read(VIEWS))
    if inventory["revision"] != revision or views["revision"] != revision:
        raise ValueError("Qodana inputs belong to another revision")
    files = MODEL.copy()
    for module in ET.fromstring(read(MODULES)).iter("module"):
        prefix = "$PROJECT_DIR$/"
        path = module.attrib["filepath"]
        if not path.startswith(prefix) or not path.endswith(".iml"):
            raise ValueError("Unexpected IDEA module path")
        files.add(path[len(prefix):])
    for source in views["roots"]:
        if not re.fullmatch("qodana-analysis-sources/[a-f0-9]{12}/[a-f0-9]{16}", source["view"]):
            raise ValueError("Unexpected compiler view path")
        files.update(source["view"] + "/" + name for name in source["files"])
    for owner in inventory["projects"] + inventory["auxiliary"]:
        for output in owner["outputs"]:
            if output["exists"]:
                directory = output["path"] + "/"
                if (not re.fullmatch(r"[\w./-]+/build/(classes|resources|processedResources)/[\w./-]+/", directory)
                        or any(not name.startswith(directory) for name in output["files"])):
                    raise ValueError("Unexpected compiler output path")
                files.add(directory)
                files.update(output["files"])
    for record in records(inventory):
        for friend in record.get("friends", []):
            if friend["exists"] and friend["path"].endswith(".jar"):
                name = Path(friend["path"]).relative_to(root).as_posix()
                if not re.fullmatch(r"[\w./-]+/build/(devlibs|libs)/[^/]+\.jar", name):
                    raise ValueError("Unexpected compiler friend path")
                files.add(name)
    if any(not name or name.startswith("/") or "\\" in name or ":" in name
           or {"", ".", "..", ".git"}.intersection(name.removesuffix("/").split("/")) for name in files):
        raise ValueError("Unsafe Qodana input path")
    directories = {root / name for name in files if name.endswith("/")}
    directories.update((root / name).parent for name in files)
    if any(path.resolve() != path for path in directories):
        raise ValueError("Unexpected link in a compiler input path")
    return inventory, files


def libraries(inventory, roots):
    """Resolve JAR destinations from this run's declarations, never from the shared cache."""
    declared = {}
    for entry in records(inventory):
        if entry.get("kind") == "Library" and entry["path"].endswith(".jar"):
            path = Path(entry["path"])
            digest = entry["sha256"]
            if not re.fullmatch("[0-9a-f]{64}", digest) or declared.setdefault(path, digest) != digest:
                raise ValueError("Invalid or conflicting library digest")
    if not declared or any(not any(path.is_relative_to(base) for base in roots) or path.resolve() != path
                           for path in declared):
        raise ValueError("Expected regular libraries under the Gradle or Loom caches")
    return declared


def project_mappings_only(declared, loom):
    """Exclude intermediate mappings only when the IDE uses no mapped JAR from Gradle's user home."""
    return not any(path.is_relative_to(loom / "minecraftMaven") for path in declared)


def supplement(declared, local):
    """Loom and read-only Maven inputs already have their own snapshots."""
    return {path: digest for path, digest in declared.items() if path.is_relative_to(local)}


def library_key(extra):
    """Do not reserve an additional cache entry when both existing snapshots are sufficient."""
    return hashlib.sha256("".join(sorted(set(extra.values()))).encode()).hexdigest() if extra else ""


def verify(path, digest):
    """Reject missing or changed bytes before the IDE can open the project."""
    if path.resolve() != path or not path.is_file():
        raise ValueError(f"Expected a regular Qodana library: {path}")
    with path.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != digest:
            raise ValueError(f"Qodana library checksum mismatch: {path}")


def transfer(extra, directory, save):
    """Validate all bytes before installing anything, preserving timestamps for IDE indexes."""
    if save:
        directory.mkdir()
    by_digest = {digest: path if save else directory / digest for path, digest in extra.items()}
    for digest, source in by_digest.items():
        verify(source, digest)
    targets = {directory / digest: digest for digest in by_digest} if save else extra
    for path, digest in targets.items():
        if path.exists():
            raise ValueError("Refusing to replace an existing library")
        path.parent.mkdir(parents=True, exist_ok=True)
        try:
            os.link(by_digest[digest], path)
        except OSError:
            shutil.copy2(by_digest[digest], path)
    print(f"Verified {len(by_digest)} unique JARs for {len(extra)} additional library paths.")


def prepare(root, archive, revision):
    """Keep compiled project files separate from both cached dependencies and inspection reports."""
    inventory, files = model_paths(root, lambda name: (root / name).read_bytes(), revision)
    # Compress the stream together so repeated classes and source views share a dictionary.
    with tempfile.TemporaryDirectory(dir=archive.parent) as staging:
        raw = Path(staging) / "inputs.zip"
        with zipfile.ZipFile(raw, "x") as bundle:
            for name in sorted(files):
                path = root / name
                if path.is_symlink() or path.is_dir() != name.endswith("/"):
                    raise ValueError("Unexpected compiler input type")
                bundle.write(path, name)
        subprocess.run(["zstd", "-q", "-1", "-T2", "--long=27", raw, "-o", archive], check=True)
    print(f"Packed {len(files)} project inputs into {archive.stat().st_size} bytes.")
    return inventory


def restore(root, archive, revision):
    """Require the exact manifest and a fresh checkout before extracting the run-bound artifact."""
    with tempfile.TemporaryDirectory(dir=archive.parent) as staging:
        raw = Path(staging) / "inputs.zip"
        subprocess.run(["zstd", "-q", "-d", archive, "-o", raw], check=True)
        with zipfile.ZipFile(raw) as bundle:
            inventory, files = model_paths(root, bundle.read, revision)
            if len(files) != len(bundle.namelist()) or files != set(bundle.namelist()):
                raise ValueError("Unexpected project archive membership")
            if any(os.path.lexists(root / name) for name in files):
                raise ValueError("Refusing to replace existing project inputs")
            bundle.extractall(root)
    return inventory


def main():
    """Run on disposable Linux runners with identical workspace, Java and Gradle locations."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("prepare", "save", "restore"))
    args = parser.parse_args()
    root = Path.cwd()
    temp = Path(os.environ["RUNNER_TEMP"])
    home = Path(os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle")
    local = home / "caches/modules-2/files-2.1"
    loom = home / "caches/fabric-loom"
    roots = [local, loom, root / ".gradle/loom-cache",
             temp / "verification-dependencies/modules-2/files-2.1"]
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    archive = temp / "qodana-inputs.zip.zst"
    if args.operation == "prepare":
        inventory = prepare(root, archive, revision)
    elif args.operation == "restore":
        inventory = restore(root, archive, revision)
    else:
        inventory = json.loads((root / INVENTORY).read_bytes())
    declared = libraries(inventory, roots)
    extra = supplement(declared, local)
    if args.operation == "prepare":
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
            print("libraries=" + library_key(extra), file=output)
            print("project_only=" + str(project_mappings_only(declared, loom)).lower(), file=output)
    else:
        if args.operation == "restore":
            for path, digest in declared.items():
                if path not in extra:
                    verify(path, digest)
            print(f"Verified {len(declared) - len(extra)} JARs from the Maven and Loom snapshots.")
        if extra:
            transfer(extra, temp / "qodana-libraries", args.operation == "save")


if __name__ == "__main__":
    main()
