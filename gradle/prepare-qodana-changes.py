#!/usr/bin/env python3
"""Inspect PR changes in every JVM compiler context and verify the resulting Qodana activity."""

import argparse
import csv
import hashlib
import json
from pathlib import Path, PurePosixPath
import runpy
import subprocess


BOOTSTRAP = "bootstrap: STRATA_QODANA_BOOTSTRAP=true bash gradle/prepare-qodana-idea-model.sh"
VIEWS = "qodana-analysis-sources"
SOURCES = (".kt", ".java")
changes = runpy.run_path(str(Path(__file__).with_name("plan-ci.py")))["changes"]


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


def configuration(profile):
    """Leave the checked-in inspection profile intact after running its bootstrap once."""
    if profile.splitlines().count(BOOTSTRAP) != 1:
        raise ValueError("Unexpected Qodana bootstrap")
    return profile.replace(BOOTSTRAP, "")


def checked_file(root, name):
    """Only inspect real files in this checkout, including untracked compiler views."""
    path = root / name
    if not path.is_relative_to(root) or path.resolve(strict=True) != path or not path.is_file():
        raise ValueError(f"Invalid analysis input: {name}")
    return path


def model_digest(root, owners):
    """Bind IDE indexes to the generated model, including the SDK selected for source-free modules."""
    names = {owner["iml"] for owner in owners} | {".idea/modules.xml", ".idea/misc.xml", "strata.ipr"}
    digest = hashlib.sha256()
    for name in sorted(names):
        digest.update(name.encode("utf-8") + b"\0")
        digest.update(hashlib.sha256(checked_file(root, name).read_bytes()).digest())
    return digest.hexdigest()


def library_digest(declarations):
    """Distinguish remapped JARs rebuilt in place using hashes already collected by Gradle."""
    compilations = [*declarations.get("owners", []), *declarations.get("auxiliary", [])]
    for project in declarations["projects"]:
        compilations.extend(project.get("productionCompilations", []))
        compilations.extend(project.get("testCompilations", []))
    libraries = {(item["path"], item["sha256"]) for compilation in compilations
                 for closure in compilation["dependencies"].values() for item in closure
                 if item["kind"] == "Library" and item["path"].endswith(".jar")}
    return hashlib.sha256(json.dumps(sorted(libraries)).encode("utf-8")).hexdigest()


def scope(root, selection):
    """Use Qodana's scoped runner with whole files, including untracked copies in each compiler context."""
    files = []
    for name in sorted(set(selection["targets"]) | set(selection["additional"])):
        path = checked_file(root, name)
        data = path.read_bytes()
        count = len(data.splitlines()) if b"\0" not in data else 0
        added = [dict(firstLine=1, count=count)] if count else []
        files.append(dict(path=str(path), added=added, deleted=[]))
    return dict(files=files)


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
    owners = runpy.run_path(str(Path(__file__).with_name("verify-qodana-declarations.py")))["analysis_owners"](declarations)
    complete, selected, reason = select(owners, views["roots"], tracked, changed)
    if not revision:
        selected = complete
        reason = "no unique merge base" if base else "full verification"
    additional = (changed & tracked) - selected if not reason else set()
    return dict(source=head, base=base, merge_base=revision, full=reason, changed=sorted(changed),
                targets=sorted(selected), total=len(complete), additional=sorted(additional),
                model=model_digest(root, owners), libraries=library_digest(declarations))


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
    """Write the single-pass analysis inputs or check them against the completed run."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base")
    parser.add_argument("--report", type=Path)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    root = Path.cwd()
    directory = root / "build/qodana"
    selection = plan(root, args.base or None)
    count = len(selection["targets"])
    print(f"Selected {count} of {selection['total']} compiler inputs for {selection['full'] or 'the pull request'}.")
    scoped = not selection["full"]
    inputs = {
        "inspection-paths.json": json.dumps(selection, indent=2) + "\n",
        "ci.yaml": configuration((root / "qodana.yaml").read_text(encoding="utf-8")),
    }
    if scoped:
        inputs["changes.json"] = json.dumps(scope(root, selection), indent=2) + "\n"
    for name, data in inputs.items():
        path = directory / name
        if args.report:
            if path.read_text(encoding="utf-8") != data:
                raise ValueError(f"Inspection inputs changed during analysis: {name}")
        else:
            path.write_text(data, encoding="utf-8")
    if args.report:
        verify_activity(root, args.report, selection)
    elif args.output:
        with args.output.open("a", encoding="utf-8") as output:
            print(f"model={selection['model']}", file=output)
            print(f"libraries={selection['libraries']}", file=output)
            print(f"scoped={str(scoped).lower()}", file=output)


if __name__ == "__main__":
    main()
