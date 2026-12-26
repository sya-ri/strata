#!/usr/bin/env python3
"""Partition the selected product's full graph and retain independently attributable shard evidence."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
import os
from pathlib import Path
import re
import subprocess
import sys

import verification as v

PLAN = Path("build/verification-plan")
BUILD_LOGIC = dict(id="build-logic", kind="build-logic", arguments=["-p", "build-logic", "check", "--build-cache", "-Pstrata.testKitForks=2"])
WEB_CHECKS = {":api:check", ":runtime:core:check", ":runtime:web:check", ":examples:web:check", ":integration:web:check"}
SHARED_WEB_PROJECTS = (":api", ":runtime:core", ":performance-testkit")
WEB_COVERAGE_TASKS = {":koverJvmTests", ":koverHtmlReport", ":koverXmlReport"} | {
    f"{project}:{task}" for project in (*SHARED_WEB_PROJECTS, ":integration:web")
    for task in ("check", "jvmTest", "allTests", "koverHtmlReport", "koverXmlReport")
}
INVENTORY_CHECKS = {":check", ":quality:component-benchmarks:check"}
INVENTORY_TASKS = INVENTORY_CHECKS | {":quality:component-benchmarks:verifyPublishedHostInventory",
                                       ":verifyPublishedPerformanceInventory", ":koverVerify"}


def graph(product):
    """Read observer inventories using checkout-relative build identities."""
    return [dict(task, root=path.parent.parent.parent.relative_to(product).as_posix())
            for path in sorted(product.glob("**/build/release-verification/tasks.json"))
            for task in json.loads(path.read_text())]


def keys(tasks):
    """Compare task ownership independently of ordering and repeated shared prerequisites."""
    return {(t["root"], t["build"], t["path"]) for t in tasks}


def make_plan(tasks, versions):
    """Derive all check owners from the full graph, never from changed paths or a version allowlist."""
    paths = {t["path"] for t in tasks if t["root"] == "."}
    checks = {path for path in paths if path.endswith(":check")}
    native = {f":{owner}:minecraft-fabric-{version}:check" for version in versions for owner in ("runtime", "integration")}
    v.require(native <= checks and WEB_CHECKS <= checks, "Full graph lacks expected native or browser owners.")
    web = WEB_CHECKS | (checks & {":performance-testkit:check"})
    inventory = INVENTORY_CHECKS if INVENTORY_TASKS <= paths and any(p.endswith(":checkKotlinAbi") for p in paths) else set()
    common = sorted(checks - native - web - inventory)
    if inventory:
        # A bare report selector would force Gradle to configure every adapter again.
        common += sorted(p for p in paths if p.endswith((":koverHtmlReport", ":koverXmlReport")))
        common += [":koverVerify", "-Pkover", "--configure-on-demand", "-x", "checkKotlinAbi"]
    else:
        common += ["koverHtmlReport", "koverXmlReport", "-Pkover"]
    if inventory and WEB_COVERAGE_TASKS <= paths:
        # One Gradle graph gives Kover, allTests and browser parity the same fresh JVM results.
        common += sorted(web)
        shards = [dict(id="common-web", kind="web", arguments=common)]
    else:
        for project in SHARED_WEB_PROJECTS:
            if f"{project}:check" in web:
                common += ["-x", f"{project}:jsBrowserTest", "-x", f"{project}:jsNodeTest"]
                if f"{project}:wasmJsBrowserTest" in paths:
                    common += ["-x", f"{project}:wasmJsBrowserTest"]
        web_arguments = [*sorted(web), "-Pstrata.webOnly=true"]
        if inventory and any(check.removesuffix("check") + "checkKotlinAbi" in paths for check in web):
            web_arguments += ["-x", "checkKotlinAbi"]
        shards = [dict(id="common", kind="common", arguments=common),
                  dict(id="web", kind="web", arguments=web_arguments)]
    root_checks = common
    if inventory:
        # The published host inventory requires all configured integration tasks and compiler ABI outputs.
        root_checks = [*sorted(inventory), "-Pkover", "-x", ":koverVerify"]
        shards.append(dict(id="inventory", kind="inventory", arguments=root_checks))
    if any(task["root"] == "build-logic" and task["path"] == ":check" for task in tasks):
        root_checks.extend(["-x", ":build-logic:check"])
        shards.append(BUILD_LOGIC)
    for version in versions:
        runtime = f":runtime:minecraft-fabric-{version}"
        arguments = [":ciMinecraftCheck", "-Pstrata.minecraftVersions=" + version]
        if inventory and f"{runtime}:checkKotlinAbi" in paths:
            arguments += ["-x", f"{runtime}:checkKotlinAbi"]
        # Run the module's coverage gate beside its fresh test data, including on future Kover targets.
        coverage = [f"{runtime}:test", f"{runtime}:koverVerify"]
        if inventory and {*coverage, f"{runtime}:koverHtmlReport", f"{runtime}:koverXmlReport"} <= paths:
            common += coverage
            for task in coverage:
                arguments += ["-x", task]
        shards.append(dict(id="minecraft-" + version.replace(".", "-"), kind="minecraft", version=version,
                           arguments=arguments))
    return dict(tasks=tasks, shards=shards)


def command(shard):
    """Use existing Gradle ownership and admission rules without editing product sources."""
    # Gradle resolves -I relative to the directory selected by -p. Always use the controller's observer.
    observer = "../../release/verification-tasks.gradle" if shard["kind"] == "build-logic" else "../release/verification-tasks.gradle"
    return ["bash", "./gradlew", *shard["arguments"], "-Pstrata.webDemoInstallSystemDependencies=true",
            "--stacktrace", "--no-configuration-cache", "--init-script", observer]


def phases(shard):
    """List the real provisioning producers required by each verification owner."""
    return ["check"] + {"common": [], "inventory": [], "build-logic": [], "web": ["npm", "browsers"], "minecraft": ["native"]}[shard["kind"]]


def complete_graph(product):
    """Recover the included check graph when Gradle reports only the earlier plugin bootstrap."""
    tasks = graph(product)
    included = [t for t in tasks if t["root"] == "build-logic"]
    if not included or any(t["path"] == ":check" for t in included):
        return tasks
    code = v.phase("plan-build-logic", product, command(BUILD_LOGIC) + ["--dry-run"], PLAN)
    v.require(code == 0, "Included build graph planning failed.")
    standalone = [t for t in graph(product) if t["root"] == "build-logic"]
    v.require(keys(included) <= keys(standalone) and any(t["path"] == ":check" for t in standalone),
              "The included build graph lost its bootstrap tasks or check entry point.")
    return [t for t in tasks if t["root"] != "build-logic"] + standalone


def plan(product):
    """Export the original full graph; dry-run planning is not accepted as verification."""
    command_line = v.check_command() + ["--dry-run"]
    if os.environ.get("SEED_MODULES") == "true":
        command_line += ["--init-script", "../gradle/resolve-verification-dependencies.gradle"]
    code = v.phase("plan", product, command_line, PLAN)
    v.require(code == 0, "Full release graph planning failed.")
    subprocess.run(["bash", "gradle/plan-minecraft-ci.sh"], cwd=product, check=True,
                   env=dict(os.environ, STRATA_MC_VERSIONS="all", STRATA_CI_DOCS="false"))
    matrix = json.loads((product / "build/github-actions/minecraft-matrix.json").read_text())
    value = dict(v.identity(product), **make_plan(complete_graph(product), [row["version"] for row in matrix["include"]]))
    v.write_json(PLAN / "plan.json", value)
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        output.write("matrix=" + json.dumps(dict(include=value["shards"]), separators=(",", ":")) + "\n")


def selected(product):
    """Reject stale plans and arbitrary commands before executing a shard."""
    value = json.loads((PLAN / "plan.json").read_text())
    expected = v.identity(product)
    v.require(all(value.get(k) == entry for k, entry in expected.items() if k != "runAttempt")
              and 0 < value["runAttempt"] <= expected["runAttempt"], "Shard plan producer differs.")
    matches = [s for s in value["shards"] if s["id"] == os.environ["SHARD"]]
    v.require(len(matches) == 1, "Unknown or duplicated shard.")
    return value, matches[0]


def restore_plan(product):
    """Check the trusted planner artifact before accepting matrix-supplied task arguments."""
    artifact_id = os.environ["PLAN_ARTIFACT_ID"]
    v.require(re.fullmatch(r"[1-9][0-9]*", artifact_id), "Invalid planner artifact ID.")
    artifact = json.loads(subprocess.check_output(["gh", "api",
                          f"repos/{os.environ['GITHUB_REPOSITORY']}/actions/artifacts/{artifact_id}"]))
    expected = v.identity(product)
    v.require(re.fullmatch(re.escape(expected["scope"] + "-partition-plan-") + r"[1-9][0-9]*", artifact["name"]),
              "Planner artifact name differs.")
    v.download_artifact(artifact, PLAN, expected, os.environ["PLAN_ARTIFACT_DIGEST"])
    selected(product)


def seal(product):
    """Only seal fresh successful execution, including required shard-specific provisioning."""
    value, shard = selected(product)
    expected = v.identity(product)
    for name in phases(shard):
        record = json.loads((v.EVIDENCE / f"{name}.json").read_text())
        v.require(all(record.get(k) == entry for k, entry in expected.items()) and record.get("exitCode") == 0,
                  f"Shard {name} did not succeed for this producer.")
    record = json.loads((v.EVIDENCE / "check.json").read_text())
    v.require(record["command"] == command(shard), "Shard command differs from its plan.")
    v.write_json(v.EVIDENCE / "shard.json", dict(expected, shard=shard, planDigest=v.digest(PLAN / "plan.json"),
                                               tasks=graph(product)))


def validate_shards(root, expected, *, write_report=False):
    """Validate immutable shard evidence; only aggregation writes its diagnostic parity report."""
    value = json.loads((root / "plan/plan.json").read_text())
    v.require(all(value.get(k) == entry for k, entry in expected.items() if k != "runAttempt")
              and 0 < value["runAttempt"] <= expected["runAttempt"], "Aggregate plan identity differs.")
    v.require(len({s["id"] for s in value["shards"]}) == len(value["shards"]), "Duplicate planned shards.")
    tasks, producers = {}, []
    for shard in value["shards"]:
        directory = root / "shards" / shard["id"]
        record = json.loads((directory / "shard.json").read_text())
        v.require(all(record.get(k) == entry for k, entry in expected.items() if k != "runAttempt")
                  and 0 < record["runAttempt"] <= expected["runAttempt"]
                  and record["shard"] == shard and record["planDigest"] == v.digest(root / "plan/plan.json"),
                  "Shard revision, producer, command or plan differs.")
        for name in phases(shard):
            check = json.loads((directory / f"{name}.json").read_text())
            v.require(all(check.get(k) == record[k] for k in expected) and check.get("exitCode") == 0
                      and (name != "check" or check.get("command") == command(shard)), "Failed or altered shard execution.")
        for task in record["tasks"]:
            tasks[(task["root"], task["build"], task["path"])] = task
        producers.append(dict(shard=shard["id"], runAttempt=record["runAttempt"]))
    missing = sorted(keys(value["tasks"]) - set(tasks))
    if write_report:
        v.write_json(root / "parity.json", dict(expectedTaskCount=len(keys(value["tasks"])),
                                               actualTaskCount=len(tasks), missing=missing, producers=producers))
    v.require(not missing, f"Partitioned verification omitted {len(missing)} full-command tasks: {missing[:20]}")
    return list(tasks.values())


def aggregate(product):
    """Download immutable same-run artifacts by digest and produce the existing signing-gate contract."""
    expected = v.identity(product)
    repo, run = os.environ["GITHUB_REPOSITORY"], expected["runId"]
    pages = json.loads(subprocess.check_output(["gh", "api", "--paginate", "--slurp",
                                               f"repos/{repo}/actions/runs/{run}/artifacts?per_page=100"]))
    artifacts = [a for page in pages for a in page["artifacts"]]
    producers = []

    def download(label, destination):
        """Allow carried-forward successful producers only from this immutable run and controller."""
        pattern = re.compile(re.escape(f"{expected['scope']}-partition-{label}-") + r"([1-9][0-9]*)$")
        matches = [(int(m[1]), a) for a in artifacts if (m := pattern.fullmatch(a["name"]))
                   and int(m[1]) <= expected["runAttempt"]]
        v.require(matches, f"Missing partition artifact: {label}")
        attempt, artifact = max(matches, key=lambda entry: entry[0])
        v.download_artifact(artifact, destination, expected, artifact["digest"].removeprefix("sha256:"))
        record = json.loads((destination / ("plan.json" if label == "plan" else "shard.json")).read_text())
        v.require(record["runAttempt"] == attempt, "Artifact name and sealed producer attempt differ.")
        return {k: artifact[k] for k in ("id", "name", "digest")}

    def record_producer(producer):
        """Only the coordinator writes provenance, preserving plan order and partial diagnostics."""
        producers.append(producer)
        v.write_json(v.EVIDENCE / "artifact-producers.json", producers)

    record_producer(download("plan", v.EVIDENCE / "plan"))
    value = json.loads((v.EVIDENCE / "plan/plan.json").read_text())
    labels = [shard["id"] for shard in value["shards"]]
    v.require(labels and len(labels) == len(set(labels)) and
              all(re.fullmatch(r"common|common-web|inventory|build-logic|web|minecraft-[0-9]+(?:-[0-9]+)*", label) for label in labels),
              "Expected distinct release shard directories.")
    with ThreadPoolExecutor(max_workers=4) as pool:
        pending = [pool.submit(download, label, v.EVIDENCE / "shards" / label) for label in labels]
        for result in pending:
            record_producer(result.result())
    tasks = validate_shards(v.EVIDENCE, expected, write_report=True)
    files = {p.relative_to(v.EVIDENCE).as_posix(): v.digest(p) for p in sorted(v.EVIDENCE.rglob("*"))
             if p.is_file() and p != v.EVIDENCE / "receipt.json"}
    v.write_json(v.EVIDENCE / "receipt.json", dict(expected, command=v.FULL_CHECK, topology="partitioned",
                                                tasks=tasks, files=files))


def main():
    """Expose planning, real shard execution and strict aggregation to the reusable workflow."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("plan", "restore-plan", "check", "seal", "aggregate"))
    parser.add_argument("--product", type=Path, default=Path("product"))
    args = parser.parse_args()
    if args.operation == "plan":
        plan(args.product)
    elif args.operation == "restore-plan":
        restore_plan(args.product)
    elif args.operation == "check":
        _, shard = selected(args.product)
        sys.exit(v.phase("check", args.product, command(shard)))
    elif args.operation == "seal":
        seal(args.product)
    else:
        aggregate(args.product)


if __name__ == "__main__":
    main()
