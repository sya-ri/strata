"""Choose a shared set of Loom objects for a selected client or a full build."""
import os
from pathlib import Path


def asset_sources(versions, target):
    """Use the newest client on each side of the low-overlap boundary at 1.21.2."""
    def order(version):
        return tuple(map(int, version.split(".")))

    def before_asset_change(version):
        return order(version) < (1, 21, 2)

    if target and target not in versions:
        raise ValueError("Client target missing from the runtime inventory")
    sources = {}
    for version in sorted(versions, key=order):
        sources[before_asset_change(version)] = version
    if target:
        return [sources[before_asset_change(target)]]
    return list(sources.values())


if __name__ == "__main__":
    target = os.environ["CLIENT_VERSION"]
    versions = [p.parent.name.removeprefix("minecraft-fabric-")
                for p in Path("runtime").glob("minecraft-fabric-*/build.gradle.kts")]
    sources = asset_sources(versions, target)
    home = Path(os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle")
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        print(f"objects={home}/caches/fabric-loom/assets/objects", file=output)
        print(f"seed={str(target in sources).lower()}", file=output)
        for index, version in enumerate(sources):
            print(f"key{index}=loom-objects-{os.environ['RUNNER_OS']}-{version}", file=output)
