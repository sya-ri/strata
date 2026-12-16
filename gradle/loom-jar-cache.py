"""Group related Loom JARs for long-distance compression on complete Linux builds."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tarfile
import tempfile


# Keep servers adjacent across releases and each client next to its merged JAR.
# The mapped stages are most similar within a single Minecraft release.
DISTRIBUTION = re.compile(r"global/(?P<version>\d+(?:\.\d+)+)/minecraft-(?P<kind>client|server|merged)\.jar")
MAPPED = re.compile(
    r"(?P<owner>global|project)/minecraftMaven/net/minecraft/(?P<artifact>minecraft-merged(?:-intermediary|-deobf|-[a-f0-9]+)?)/"
    r"(?P<coordinate>(?P<version>\d+(?:\.\d+)+)(?:-[\w.+-]+)?)/(?P=artifact)-(?P=coordinate)\.jar")
BUFFER = 128 * 1024


def order(group, name):
    """Validate the full archive name before reading or writing any path."""
    match = (DISTRIBUTION if group == "distribution" else MAPPED).fullmatch(name)
    if not match:
        raise ValueError(f"Unexpected {group} JAR path: {name}")
    version = tuple(map(int, match["version"].split(".")))
    if group == "distribution":
        return match["kind"] != "server", version, name
    if (match["owner"] == "project") != bool(re.fullmatch(r"minecraft-merged-[a-f0-9]+", match["artifact"])):
        raise ValueError(f"Unexpected mapped JAR owner: {name}")
    return version, match["artifact"], name


def inventory(group, roots):
    """Select only original distribution JARs or mapped artifacts from the user and project caches."""
    if group == "distribution":
        return {f"global/{path.parent.name}/{path.name}": path
                for kind in ("server", "client", "merged")
                for path in roots["global"].glob(f"*/minecraft-{kind}.jar")}
    return {f"{owner}/{path.relative_to(root).as_posix()}": path
            for owner, root in roots.items()
            for path in root.glob("minecraftMaven/net/minecraft/minecraft-merged*/*/*.jar")}


def pack(group, roots, archive):
    """Stream each regular JAR once without staging an uncompressed tarball."""
    files = inventory(group, roots)
    if not files:
        return
    names = sorted(files, key=lambda name: order(group, name))
    with archive.open("xb") as output, subprocess.Popen(
            ["zstd", "-q", "-1", "-T2", "--long=28", "-c"], stdin=subprocess.PIPE, stdout=output) as process:
        with process.stdin, tarfile.open(fileobj=process.stdin, mode="w|", bufsize=BUFFER, dereference=True) as bundle:
            for name in names:
                path = files[name]
                if not path.is_file() or path.resolve() != path:
                    raise ValueError(f"Expected a regular JAR: {name}")
                bundle.add(path, arcname=name, recursive=False)
        if process.wait():
            raise ValueError("Could not compress Loom JARs")
    print(f"Packed {len(files)} {group} JARs into {archive.stat().st_size} bytes.")


def restore(group, roots, archive, project_only=False):
    """Check names, types and the Zstandard checksum before installing any cached input."""
    with tempfile.TemporaryDirectory(dir=archive.parent) as staging:
        outputs = {}
        seen = set()
        with subprocess.Popen(["zstd", "-q", "-dc", "--long=28", archive], stdout=subprocess.PIPE) as process:
            with tarfile.open(fileobj=process.stdout, mode="r|", bufsize=BUFFER) as bundle:
                for member in bundle:
                    order(group, member.name)
                    owner, relative = member.name.split("/", 1)
                    target = roots[owner] / relative
                    if not member.isfile() or target.resolve() != target or target in seen:
                        raise ValueError(f"Invalid cached JAR: {member.name}")
                    seen.add(target)
                    if project_only and owner != "project":
                        continue
                    bundle.extract(member, staging, filter="data")
                    outputs[target] = Path(staging) / member.name
            # The end of the tar stream can precede the frame checksum.
            while process.stdout.read(BUFFER):
                pass
            if process.wait() or not outputs:
                raise ValueError("Incomplete Loom JAR archive")
        for target, source in outputs.items():
            target.parent.mkdir(parents=True, exist_ok=True)
            # An interrupted copy must never leave a new partial JAR for Loom.
            source.replace(target)
    print(f"Restored {len(outputs)} {group} JARs.")


def main():
    """Use the runner's disposable storage so only the compressed stream enters Actions cache."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("pack", "restore"))
    parser.add_argument("group", choices=("distribution", "mapped"))
    parser.add_argument("--project-only", action="store_true", help="Install only project mappings for a read-only IDE import")
    args = parser.parse_args()
    if args.project_only and (args.operation, args.group) != ("restore", "mapped"):
        parser.error("--project-only requires restore mapped")
    home = Path(os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle")
    roots = {"global": (home / "caches/fabric-loom").absolute(), "project": Path.cwd() / ".gradle/loom-cache"}
    archive = Path(os.environ["RUNNER_TEMP"]) / f"loom-{args.group}.tar.zst"
    try:
        if args.operation == "restore":
            restore(args.group, roots, archive, args.project_only)
            archive.unlink()
        else:
            with tempfile.TemporaryDirectory(dir=archive.parent) as staging:
                temporary = Path(staging) / archive.name
                pack(args.group, roots, temporary)
                if temporary.is_file():
                    temporary.replace(archive)
                    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
                        print("ready=true", file=output)
    except (OSError, ValueError, tarfile.TarError) as error:
        print(f"::warning::Skipping {args.group} JAR cache ({type(error).__name__}).")


if __name__ == "__main__":
    main()
