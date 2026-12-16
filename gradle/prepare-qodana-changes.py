#!/usr/bin/env python3
"""Inspect PR changes in every JVM compiler context and verify the resulting Qodana activity."""

import argparse
import csv
import json
from pathlib import Path, PurePosixPath
import re
import runpy
import subprocess


BOOTSTRAP = "bootstrap: STRATA_QODANA_BOOTSTRAP=true bash gradle/prepare-qodana-idea-model.sh"
VIEWS = "qodana-analysis-sources"
SOURCES = (".kt", ".java")


def changes(root, base, head):
    """Keep both sides of moves, including moves between compilations and changes on a diverged base."""
    if not re.fullmatch("[0-9a-f]{40}", base) or not re.fullmatch("[0-9a-f]{40}", head):
        raise ValueError("Expected immutable Git commits")
    bases = subprocess.run(["git", "merge-base", "--all", base, head], cwd=root, stdout=subprocess.PIPE, check=False)
    commits = bases.stdout.decode("ascii").splitlines()
    if bases.returncode or len(commits) != 1:
        return None, set()
    data = subprocess.check_output(["git", "diff", "--no-renames", "--name-only", "-z", commits[0], head, "--"], cwd=root)
    return commits[0], set(data.decode("utf-8").split("\0")) - {""}


def select(owners, views, tracked, changed):
    """Expand changed sources, affected subproject scripts and the surviving siblings of deleted sources."""
    projected = {(entry["module"], entry["path"]): entry for entry in views}
    if len(projected) != len(views):
        raise ValueError("Duplicate compiler view")
    deleted = {path for path in changed - tracked if path.endswith(SOURCES)}
    unmatched = deleted.copy()
    selected = set()
    complete = set()
    for owner in owners:
        script = owner["directory"] and owner["directory"] + "/build.gradle.kts" in changed
        for source in owner["roots"]:
            if source["generated"] or not source["exists"] or source["kind"] not in ("Source", "TestSource"):
                continue
            prefix = source["path"] + "/"
            removed = {path for path in deleted if path.startswith(prefix)}
            view = projected.pop((owner["module"], source["path"]), None)
            inputs = {name for name in source["inputs"] if name.endswith(SOURCES)}
            if view and inputs != {prefix + name for name in view["files"] if name.endswith(SOURCES)}:
                raise ValueError(f"Compiler view does not match its declaration: {view['view']}")
            if inputs:
                unmatched.difference_update(removed)
            for path in inputs:
                if not path.startswith(prefix) or path not in tracked:
                    raise ValueError(f"Untracked or misplaced compiler input: {path}")
                target = view["view"] + "/" + path[len(prefix):] if view else path
                complete.add(target)
                if script or removed or path in changed:
                    selected.add(target)
    if projected:
        raise ValueError("Unexpected compiler view")
    if not complete:
        raise ValueError("No JVM source files in the declaration inventory")
    if unmatched:
        return complete, complete, "deleted source with no surviving owner"
    if not any(path.endswith(".kt") for path in selected):
        return complete, complete, "no changed Kotlin compiler inputs"
    return complete, selected, ""


def exclusions(paths, included):
    """Collapse unchanged subtrees to a single literal path while retaining changed siblings."""
    keep = set(included)
    for path in included:
        keep.update(parent.as_posix() for parent in PurePosixPath(path).parents)
    excluded = set()
    for path in paths - keep:
        entry = PurePosixPath(path)
        while entry.parent != entry and entry.parent.as_posix() not in keep:
            entry = entry.parent
        excluded.add(entry.as_posix())
    return sorted(excluded)


def configuration(profile, excluded):
    """Apply only literal exclusions to the checked-in profile after running its bootstrap once."""
    if profile.splitlines().count(BOOTSTRAP) != 1 or profile.count("\nexclude:\n") != 1:
        raise ValueError("Unexpected Qodana bootstrap or exclusions")
    profile = profile.replace(BOOTSTRAP, "")
    if not excluded:
        return profile
    rule = "exclude:\n  - name: All\n    paths: " + json.dumps(excluded)
    return profile.replace("\nexclude:\n", "\n" + rule + "\n")


def plan(root, base):
    """Build the selection from the same checked-out revision as the independent model verifier."""
    directory = root / "build/qodana"
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip()
    declarations = json.loads((directory / "declarations.json").read_bytes())
    views = json.loads((directory / "source-views.json").read_bytes())
    if declarations["revision"] != head or views["revision"] != head:
        raise ValueError("Inspection inputs belong to another revision")
    revision, changed = changes(root, base, head) if base else (None, set())
    tracked = set(declarations["tracked"])
    owners = runpy.run_path(str(Path(__file__).with_name("verify-qodana-declarations.py")))["analysis_owners"]
    complete, selected, reason = select(owners(declarations), views["roots"], tracked, changed)
    if not revision:
        selected = complete
        reason = "no unique merge base" if base else "full verification"
    excluded = []
    if not reason:
        paths = tracked | {entry["view"] + "/" + name for entry in views["roots"] for name in entry["files"]}
        if any(not re.fullmatch(r"[\w.-]+(?:/[\w.-]+)*", path) or {".", ".."}.intersection(path.split("/")) for path in paths):
            reason = "path cannot be expressed as a literal Qodana exclusion"
            selected = complete
        else:
            excluded = exclusions(paths, selected | (changed & tracked))
    return dict(source=head, base=base, merge_base=revision, full=reason, changed=sorted(changed),
                targets=sorted(selected), total=len(complete), excluded=excluded)


def verify_activity(root, report, selection):
    """Check directory evidence for every selected compiler input and reject unrelated compiler views."""
    required = {str(PurePosixPath(path).parent) for path in selection["targets"]}
    active = set()
    path = report / "log/qodana_directories_inspection_groups.csv"
    if path.is_symlink() or not path.is_file():
        raise ValueError("Missing inspection directory statistics")
    with path.open(encoding="utf-8-sig", newline="") as source:
        for row in csv.DictReader(source, delimiter=";"):
            count = int(row["Times Inspection from Group 'all' was Performed"])
            directory = Path(row["Directory"]).relative_to(root)
            if count < 0 or ".." in directory.parts:
                raise ValueError("Invalid inspection statistics")
            if count:
                active.add(directory.as_posix())
    expected_views = {"/".join(path.split("/")[:3]) for path in required if path.startswith(VIEWS + "/")}
    seen_views = {"/".join(path.split("/")[:3]) for path in active if path.startswith(VIEWS + "/") and path.count("/") >= 2}
    if required - active or seen_views != expected_views:
        raise ValueError(f"Unexpected inspection activity: missing={sorted(required - active)[:3]}, extra={sorted(seen_views - expected_views)[:3]}")
    print(f"Verified inspection activity in {len(required)} source directories across {len(expected_views)} compiler views.")


def main():
    """Produce a PR profile or check the current run's report against a fresh selection."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base")
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    root = Path.cwd()
    directory = root / "build/qodana"
    selection = plan(root, args.base)
    count = len(selection["targets"])
    print(f"Selected {count} of {selection['total']} compiler inputs for {selection['full'] or 'the pull request'}.")
    receipt = directory / "inspection-paths.json"
    profile = directory / "pr.yaml"
    if args.base:
        config = configuration((root / "qodana.yaml").read_text(encoding="utf-8"), selection["excluded"])
        if args.report:
            if json.loads(receipt.read_bytes()) != selection or profile.read_text(encoding="utf-8") != config:
                raise ValueError("The selected inspection paths changed during analysis")
        else:
            profile.write_text(config, encoding="utf-8")
    if args.report:
        verify_activity(root, args.report, selection)
    if not args.report or not args.base:
        receipt.write_text(json.dumps(selection, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
