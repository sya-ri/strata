"""Split PR inspection paths while each runner imports and verifies the full compiler model."""
import argparse
import json
from pathlib import Path
import re


VIEWS = "qodana-analysis-sources"
GROUPS = ("views-0", "views-1", "views-2", "views-3")
BOOTSTRAP = "bootstrap: STRATA_QODANA_BOOTSTRAP=true bash gradle/prepare-qodana-idea-model.sh"


def assignments(root):
    """Balance whole compiler contexts by source count with stable tie breaks across runners."""
    views = list((root / VIEWS).iterdir())
    if any(path.is_symlink() or not path.is_dir() or not re.fullmatch("[a-f0-9]{12}", path.name) for path in views):
        raise ValueError("Expected compiler-owned source view directories")
    weights = {path.name: sum(1 for file in path.rglob("*") if file.suffix in {".kt", ".java"} and file.is_file())
               for path in views}
    loads = dict.fromkeys(GROUPS, 0)
    assigned = {}
    for name in sorted(weights, key=lambda name: (-weights[name], name)):
        group = min(loads, key=loads.get)
        loads[group] += weights[name]
        assigned[name] = group
    if not all(loads.values()):
        raise ValueError("Empty compiler inspection scope")
    return assigned


def exclusions(root, scope):
    """Keep ordinary paths together and remove other complete contexts from each view scan."""
    if scope == "project":
        return [VIEWS]
    if scope not in GROUPS:
        raise ValueError("Unknown compiler inspection scope")
    other = sorted(name for name, group in assignments(root).items() if group != scope)
    ordinary = sorted(path.name for path in root.iterdir() if path.name != VIEWS and path.name != ".git")
    return ordinary + [f"{VIEWS}/{name}" for name in other]


def configuration(root, scope):
    """Reuse the checked-in profile after running its bootstrap once before the scan."""
    config = (root / "qodana.yaml").read_text(encoding="utf-8")
    if config.splitlines().count(BOOTSTRAP) != 1 or config.splitlines().count("exclude:") != 1:
        raise ValueError("Unexpected Qodana bootstrap or exclusion list")
    paths = exclusions(root, scope)
    if any(not re.fullmatch(r"[a-zA-Z0-9_.-]+(?:/[a-f0-9]{12})?", path) for path in paths):
        raise ValueError("Unexpected Qodana path")
    entry = "exclude:\n  - name: All\n    paths: " + json.dumps(paths)
    return config.replace(BOOTSTRAP, "").replace("\nexclude:\n", "\n" + entry + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("scope", choices=("project", *GROUPS))
    args = parser.parse_args()
    Path("build/qodana/pr.yaml").write_text(configuration(Path.cwd(), args.scope), encoding="utf-8")
