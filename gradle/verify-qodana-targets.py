#!/usr/bin/env python3
"""Check native source counts once per Qodana model, retaining duplicate roots and exact versions."""

from collections import Counter, defaultdict
from pathlib import Path
import sys


ROOT = "file://$PROJECT_DIR$/"
COMPONENT = ROOT + "quality/component-benchmarks/src/workload/kotlin"
PARITY = ROOT + "integration/shared/font-parity/src/gametest/"


def verify(lines, versions):
    """Read canonical declaration rows or the corresponding legacy IML rows exactly once."""
    fonts = Counter()
    tests = Counter()
    components = defaultdict(Counter)
    backend = Counter()
    parity = Counter()
    for line in lines:
        owner, version, kind, path = line.rstrip("\n").split("\t")
        if owner == "runtime" and kind == "Source":
            if path.startswith(ROOT + "runtime/shared/minecraft-fabric/resources/font-") and path.endswith("/src/main/kotlin"):
                fonts[version] += 1
        elif owner == "integration":
            if kind == "TestSource":
                tests[version] += 1
            if path == COMPONENT:
                components[version][kind] += 1
        elif owner == "font-backend":
            backend[kind] += 1
            if path in (PARITY + "kotlin", PARITY + "resources"):
                parity[version, kind, path] += 1

    for version in versions:
        if fonts[version] != 1:
            raise ValueError(f"The generated runtime IDEA module must contain exactly one selected font Source: version={version} count={fonts[version]}")
        if not tests[version]:
            raise ValueError(f"The generated integration IDEA module must contain at least one TestSource: version={version}")
        sources = components[version]["TestSource"]
        roots = sum(components[version].values())
        if sources != 1 or roots != 1:
            raise ValueError(f"The generated integration IDEA module must link exactly one canonical component TestSource: version={version} source={sources} total={roots}")

    if not backend["Source"] or not backend["TestSource"]:
        raise ValueError(f"The generated CPU font backend IDEA module must contain at least one Source and TestSource: source={backend['Source']} testSource={backend['TestSource']}")
    sources = parity["-", "TestSource", PARITY + "kotlin"]
    resources = parity["-", "TestResource", PARITY + "resources"]
    total = sum(parity.values())
    if sources != 1 or resources != 1 or total != 2:
        raise ValueError(f"The generated CPU font backend module must link exactly one parity TestSource and TestResource: source={sources} resource={resources} total={total}")


if __name__ == "__main__":
    with Path(sys.argv[1]).open(encoding="utf-8") as source:
        try:
            verify(source, sys.argv[2:])
        except ValueError as error:
            sys.exit(str(error))
