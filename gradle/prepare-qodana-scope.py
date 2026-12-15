"""Split inspection paths while each runner imports and verifies the full compiler model."""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import re


VIEWS = "qodana-analysis-sources"
GROUPS = ("views-0", "views-1", "views-2", "views-3")
SCOPES = ("project", *GROUPS)
BOOTSTRAP = "bootstrap: STRATA_QODANA_BOOTSTRAP=true bash gradle/prepare-qodana-idea-model.sh"


def assignments(root):
    """Use the compiler-owned Java and Kotlin inputs to weight each source view."""
    views = list((root / VIEWS).iterdir())
    if any(path.is_symlink() or not path.is_dir() or not re.fullmatch("[a-f0-9]{12}", path.name) for path in views):
        raise ValueError("Expected compiler-owned source view directories")
    weights = {path.name: sum(1 for file in path.rglob("*") if file.suffix in {".kt", ".java"} and file.is_file())
               for path in views}
    return distribute(weights)


def distribute(weights):
    """Assign each context once with the same tie breaks on every runner."""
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


def verify_activity(root, report, scope, allocation):
    """Require positive inspection counts on exactly the assigned compiler roots, including collapsed paths."""
    expected = {path for path, owner in allocation.items() if owner == scope}
    inspected = set()
    project = False
    counts = report / "log/qodana_directories_inspection_groups.csv"
    if counts.is_symlink() or not counts.is_file():
        raise ValueError("Missing inspection directory statistics")
    with counts.open(encoding="utf-8-sig", newline="") as source:
        rows = csv.DictReader(source, delimiter=";")
        for row in rows:
            count = int(row["Times Inspection from Group 'all' was Performed"])
            path = Path(row["Directory"])
            parts = path.relative_to(root).parts
            if count < 0 or ".." in parts:
                raise ValueError("Invalid inspection statistics")
            if not count or not parts:
                continue
            if parts[0] != VIEWS:
                project = True
            elif 3 <= len(parts):
                inspected.add("/".join(parts[:3]))
    if project != (scope == "project") or inspected != expected or (scope != "project" and not inspected):
        raise ValueError(f"Unexpected inspections in {scope}: missing={sorted(expected - inspected)[:3]}, extra={sorted(inspected - expected)[:3]}")


def scope_receipt(root, report, scope, source, artifact_id, digest, attempt):
    """Bind each immutable report to its verified source revision and the full compiler ownership map."""
    views = json.loads((root / "build/qodana/source-views.json").read_text(encoding="utf-8"))
    if views["revision"] != source:
        raise ValueError("The source view revision differs from the analyzed commit")
    groups = assignments(root)
    allocation = {entry["view"]: groups[entry["view"].split("/")[1]] for entry in views["roots"]
                  if any(path.endswith((".kt", ".java")) for path in entry["files"])}
    verify_activity(root, report, scope, allocation)
    return dict(scope=scope, source=source, artifact_id=artifact_id, digest=digest, attempt=attempt,
                allocation=hashlib.sha256(json.dumps(allocation, sort_keys=True).encode()).hexdigest(),
                roots=sum(owner == scope for owner in allocation.values()), total=len(allocation))


def report_index(outputs, source, attempt):
    """Accept every scope once, including successful earlier attempts in the same workflow run."""
    missing = [scope for scope in SCOPES if not outputs.get(scope)]
    if missing:
        raise ValueError(f"Missing Qodana reports: {missing}")
    reports = [json.loads(outputs[scope]) for scope in SCOPES]
    for scope, item in zip(SCOPES, reports):
        if (item["scope"] != scope or item["source"] != source or not re.fullmatch("[a-f0-9]{40}", source)
                or not re.fullmatch("[1-9][0-9]*", item["artifact_id"]) or not re.fullmatch("[a-f0-9]{64}", item["digest"])
                or not re.fullmatch("[a-f0-9]{64}", item["allocation"]) or not 0 < item["attempt"] <= attempt
                or not (item["roots"] == 0 if scope == "project" else 0 < item["roots"])):
            raise ValueError(f"Invalid Qodana report identity or coverage for {scope}")
    for key in ("artifact_id", "digest"):
        if len({item[key] for item in reports}) != len(reports):
            raise ValueError(f"Duplicate Qodana report {key}")
    if (len({item["allocation"] for item in reports}) != 1
            or {item["total"] for item in reports} != {sum(item["roots"] for item in reports)}):
        raise ValueError("The Qodana reports do not cover the same complete source model")
    return dict(source=source, reports=reports)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("scope", choices=(*SCOPES, "index"))
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    if args.scope == "index":
        index = report_index(json.loads(os.environ["REPORTS"]), os.environ["SOURCE_COMMIT"], int(os.environ["GITHUB_RUN_ATTEMPT"]))
        index["controller"] = os.environ["GITHUB_SHA"]
        index["run_id"] = int(os.environ["GITHUB_RUN_ID"])
        path = Path("build/qodana/inspection-reports.json")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(index, indent=2) + "\n", encoding="utf-8")
    elif args.report:
        receipt = scope_receipt(Path.cwd(), args.report, args.scope, os.environ["SOURCE_COMMIT"], os.environ["REPORT_ID"],
                                os.environ["REPORT_DIGEST"], int(os.environ["GITHUB_RUN_ATTEMPT"]))
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
            output.write(args.scope + "=" + json.dumps(receipt, separators=(",", ":")) + "\n")
    else:
        Path("build/qodana/pr.yaml").write_text(configuration(Path.cwd(), args.scope), encoding="utf-8")
