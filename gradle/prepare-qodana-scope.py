"""Split PR inspection paths while each runner imports and verifies the full compiler model."""
import argparse
import json
from pathlib import Path
import re


VIEWS = "qodana-analysis-sources"
GROUPS = ("views-0", "views-1", "views-2")
BOOTSTRAP = "bootstrap: STRATA_QODANA_BOOTSTRAP=true bash gradle/prepare-qodana-idea-model.sh"


def exclusions(root, scope):
    """Assign each compiler context by its stable hexadecimal ID, independently of filesystem order."""
    if scope == "project":
        return [VIEWS]
    index = GROUPS.index(scope)
    views = sorted((root / VIEWS).iterdir())
    if not views or any(not path.is_dir() or not re.fullmatch("[a-f0-9]{12}", path.name) for path in views):
        raise ValueError("Expected compiler-owned source view directories")
    other = [path for path in views if int(path.name, 16) % len(GROUPS) != index]
    if len(other) == len(views):
        raise ValueError("Empty compiler inspection scope")
    ordinary = sorted(path.name for path in root.iterdir() if path.name != VIEWS and path.name != ".git")
    return ordinary + [f"{VIEWS}/{path.name}" for path in other]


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
