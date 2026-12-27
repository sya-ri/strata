#!/usr/bin/env python3
"""Select verification jobs from changed paths and the existing Gradle source model."""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess


# The standalone build imports this test source set and reads these non-Gradle fixture files directly.
PACING_SOURCES = "integration/shared/minecraft-fabric/canvas/pacing/common/src/gametest/kotlin/"
TESTKIT_HELPERS = {"gradle/verify-qodana-declarations.py", "gradle/prepare-qodana-project.py",
                   "gradle/tests/fixtures/assert_qodana_compiler_model.py"}
CLIENT_CONTROLLERS = {"gradle/install-client-libraries.sh", "gradle/parallel-client-setup.sh",
                      "integration/fabric/run_acceptance.py"}
NATIVE_SOURCE_PREFIXES = ("runtime/minecraft-fabric-", "integration/minecraft-fabric-", "runtime/shared/", "integration/shared/")


def commit_id(ref):
    """Accept local revision names while using the immutable PR identities directly on CI."""
    if re.fullmatch("[0-9a-f]{40}", ref):
        return ref
    return subprocess.check_output(["git", "rev-parse", "--verify", "--end-of-options", ref + "^{commit}"], text=True).strip()


def changes(root, base, head):
    """Return both sides of moves since the unique merge base, or require full verification."""
    if not re.fullmatch("[0-9a-f]{40}", base) or not re.fullmatch("[0-9a-f]{40}", head):
        raise ValueError("Expected immutable Git commits")
    bases = subprocess.run(["git", "merge-base", "--all", base, head], cwd=root, stdout=subprocess.PIPE, check=False)
    commits = bases.stdout.decode("ascii").splitlines()
    if bases.returncode or len(commits) != 1:
        return None, set()
    data = subprocess.check_output(["git", "diff", "--no-renames", "--name-only", "-z", commits[0], head, "--"], cwd=root)
    return commits[0], set(data.decode("utf-8").split("\0")) - {""}


def owns_source(roots, path):
    """Match the configured input itself or a descendant, including a removed file."""
    return any(path == root or path.startswith(root.rstrip("/") + "/") for root in roots)


def plan(paths, model=None, full=False):
    """Unknown inputs deliberately select the complete suite instead of silently skipping it."""
    result = {name: False for name in ("common", "build_logic", "web", "docs", "docs_full", "workflow", "qodana", "qodana_build_logic", "all_minecraft", "preflight")}
    if model is not None and (not isinstance(model, dict) or set(model) != {"minecraft", "documentation", "web"}
                              or not isinstance(model["minecraft"], dict) or not isinstance(model["documentation"], list)
                              or not isinstance(model["web"], list)):
        full, model = True, None
    native_sources = (model or {}).get("minecraft", {})
    documentation_sources = (model or {}).get("documentation", [])
    web_sources = (model or {}).get("web", [])
    versions = set()
    for path in paths:
        if path in (".github/check-workflows.sh", ".github/mise.toml", ".github/mise.lock") or path.startswith(".github/.mise/locks/"):
            result["workflow"] = True
            continue
        if path.startswith(".github/performance/") or path == ".github/performance" or path == "gradle/performance/paired-jvm.example.json":
            result.update(workflow=True, preflight=True)
            continue
        result["preflight"] |= path.startswith("gradle/performance/") or path in ("gradle/tests/test_paired_jvm.py", ".github/workflows/jvm.yml")
        project_script = path.endswith(".gradle.kts") and not path.startswith(("docs/", "release/"))
        result["build_logic"] |= project_script or path in TESTKIT_HELPERS or path.startswith(PACING_SOURCES)
        if path.startswith("build-logic/src/test/"):
            result.update(build_logic=True, workflow=True, qodana_build_logic=True)
        elif path in ("build-logic/qodana.yaml", ".github/workflows/qodana-build-logic.yml"):
            result.update(workflow=True, qodana_build_logic=True)
        elif path in ("gradle/verify-jvm-fixture-collection.py", "release/central-modules.txt"):
            result.update(common=True, workflow=True)
        elif path == "gradle/select-ubuntu-mirror.py":
            result.update(workflow=True, all_minecraft=True, web=True, docs_full=True)
        elif path in CLIENT_CONTROLLERS:
            result.update(workflow=True, all_minecraft=True)
        elif path == "gradle/qodana-idea-model.gradle.kts":
            result.update(common=True, workflow=True, qodana=True)
        elif path.startswith("gradle/tests/") or (path.startswith("gradle/") and path.endswith("-fixtures.sh")) or (path.startswith("gradle/performance/") and path.endswith(".py")):
            result["workflow"] = True
        elif path.startswith(("release/", ".github/workflows/publish", ".github/workflows/release", ".github/actions/use-prepared")):
            result["workflow"] = True
        elif path.startswith((".github/workflows/qodana", "qodana.yaml", "gradle/prepare-qodana", "gradle/verify-qodana")):
            result.update(workflow=True, qodana=True)
            result["qodana_build_logic"] |= path.startswith(".github/workflows/qodana")
        elif path.startswith((".github/workflows/", ".github/actions/", "gradle/plan-", "gradle/verify-minecraft-ci")):
            result["workflow"] = True
            result["docs_full"] |= path.startswith((".github/workflows/pages", ".github/actions/build-documentation/"))
        elif path.startswith(NATIVE_SOURCE_PREFIXES):
            consumers = {version for version, roots in native_sources.items() if owns_source(roots, path)}
            if consumers:
                versions.update(consumers)
            else:
                result["all_minecraft"] = True
            result["docs_full"] |= owns_source(documentation_sources, path)
            result["web"] |= owns_source(web_sources, path)
            result["qodana"] = True
            result["qodana_build_logic"] |= path.startswith(PACING_SOURCES)
        elif (re.fullmatch(r"(?:api|runtime/core|performance-testkit|(?:runtime|integration|examples)/web)/src/js(?:Main|Test)/kotlin/.+\.kt", path)
              or re.fullmatch(r"(?:api|runtime/core|runtime/web)/src/(?:web|wasmJs)(?:Main|Test)/kotlin/.+\.kt", path)):
            # These source sets are compiled by Web checks and absent from the imported JVM model.
            result["web"] = True
            result["common"] |= path.startswith(("api/", "runtime/core/", "performance-testkit/"))
        elif path.startswith("gradle/karma.config.d/") and path.endswith(".js"):
            result["web"] = True
        elif path.startswith(("runtime/web/", "integration/web/", "examples/web/", "tools/web/", "kotlin-js-store/")):
            result["web"] = True
            result["qodana"] |= path.endswith((".kt", ".kts"))
        elif path in ("package.json", "pnpm-lock.yaml") or path.startswith("docs/.vitepress/"):
            result["docs_full"] = True
        elif path.startswith(("integration/docs/", "docs/images/", "docs/publication/dokka-")) or (path.startswith("docs/") and path.endswith((".png", ".gif", ".svg"))):
            result["docs_full"] = True
            result["qodana"] |= path.endswith((".kt", ".kts"))
        elif path.startswith(("docs/", "skills/")) or path in ("README.md", "AGENTS.md", "CONTRIBUTING.md", "CHANGELOG.md", "DEPRECATION.md"):
            result["docs"] = True
        elif server := re.fullmatch(
                r"(?:(?:paper|velocity)-api|(?:runtime|examples|integration)/(?:paper|velocity)|integration/server-performance)"
                r"/src/(main|test)/kotlin/.+\.kt", path):
            # The Paper example's shared source set still feeds the loaded Minecraft clients.
            result.update(common=True, qodana=True)
            result["docs_full"] |= server[1] == "main"
        elif re.fullmatch(r"integration/api/src/test/kotlin/.+\.kt", path):
            # The reader guides and Skill link to these compiled API examples.
            result.update(common=True, docs=True, qodana=True)
        elif re.fullmatch(r"(?:api|runtime/core|performance-testkit)/src/commonTest/kotlin/.+\.kt", path):
            result.update(common=True, web=True, qodana=True)
        elif re.fullmatch(
                r"(?:api|runtime/core|performance-testkit)/src/(?:test|jvmTest)/kotlin/.+\.kt"
                r"|(?:detekt-rules|quality/(?:detekt-rules|component-benchmarks))/src/test/kotlin/.+\.kt"
                r"|runtime/(?:remote|headless|minecraft|minecraft-fonts-lwjgl)/src/test/kotlin/.+\.kt"
                r"|quality/(?:benchmarks|component-benchmarks|remote-benchmarks)/src/jmh/kotlin/.+\.kt", path):
            # These private source roots have no browser, documentation, or loaded-client consumers.
            result.update(common=True, qodana=True)
        elif path.startswith(("api/", "runtime/", "integration/", "examples/", "paper-api/", "velocity-api/", "quality/", "detekt-rules/", "performance-testkit/")):
            result.update(common=True, web=True, all_minecraft=True, qodana=True, docs_full=True)
        elif path.startswith("build-logic/") or path in ("build.gradle.kts", "settings.gradle.kts", "gradle.properties") or path.startswith(("gradle/", "config/")):
            full = True
        elif path in (".gitignore", ".gitattributes", "LICENSE"):
            continue
        else:
            full = True
    if full:
        result = dict.fromkeys(result, True)
    result["minecraft"] = sorted(versions, key=lambda version: tuple(map(int, version.split("."))))
    return result


def client_plan(root, versions, backend, subject_ref):
    """Select immutable paired targets; Gradle admits their actual full backend tasks before execution."""
    if not re.fullmatch(r"[0-9a-f]{40}", subject_ref):
        raise ValueError("subject_ref must be a full lowercase immutable commit SHA")
    actual = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip()
    if actual != subject_ref:
        raise ValueError("Subject checkout differs from subject_ref")
    if subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=no"], cwd=root):
        raise ValueError("Subject checkout has modified tracked sources")
    if backend not in ("opengl", "vulkan"):
        raise ValueError("minecraft_backend must be opengl or vulkan")
    selected = versions.split(",")
    if any(not re.fullmatch(r"[0-9]+(?:\.[0-9]+)*", version) for version in selected) or len(set(selected)) != len(selected):
        raise ValueError("minecraft_versions must contain distinct exact numeric versions separated by commas")
    entries = []
    for version in sorted(selected, key=lambda value: tuple(map(int, value.split(".")))):
        projects = [f"{kind}/minecraft-fabric-{version}" for kind in ("runtime", "integration")]
        if not all((root / project / "build.gradle.kts").is_file() for project in projects):
            raise ValueError(f"Unknown paired Minecraft target: {version}")
        entries.append(dict(id=f"minecraft-{version.replace('.', '-')}-{backend}", version=version,
                            documentation=False, name=f"Minecraft {version} {backend} full clients",
                            gradle_arguments=" ".join([f":integration:minecraft-fabric-{version}:check", f"-Pstrata.minecraftVersions={version}",
                                                               f"-Pstrata.canvas.backend={backend}", "-Pstrata.canvas.scope=full", "--continue"]),
                            loom_projects="\n".join(projects)))
    result = plan([])
    result.update(minecraft=[entry["version"] for entry in entries], subject_ref=subject_ref,
                  client_backend=backend, client_matrix={"include": entries})
    return result


def check_results(jobs):
    """Require exactly the selected successes and planned skips, including opt-in jobs."""
    if jobs["plan"]["result"] != "success":
        raise ValueError("CI planning failed")
    outputs = jobs["plan"]["outputs"]
    flags = ("common", "build_logic", "web", "docs", "docs_full", "workflow", "all_minecraft", "seed_clients")
    if any(outputs.get(key) not in ("true", "false") for key in flags):
        raise ValueError("Missing or invalid CI selection")
    common, build_logic, web, docs, full_docs, workflow, all_minecraft, seed_clients = (outputs[key] == "true" for key in flags)
    minecraft = all_minecraft or json.loads(outputs["minecraft"]) != [] or full_docs
    if seed_clients and not (common and minecraft):
        raise ValueError("Dependency setup requires both publication checks and clients")
    expected = {"checks": common, "inventory": common, "client-dependencies": seed_clients,
                "build-logic-checks": build_logic, "jvm-fixture": common, "web-demos": web and not full_docs, "web": web,
                "workflow-checks": workflow or common,
                "minecraft": minecraft, "documentation": full_docs, "docs": docs and not full_docs,
                "paired-jvm": outputs.get("paired_manifest", "") != "", "preflight-qualification": outputs.get("preflight", "false") == "true"}
    for job, selected in expected.items():
        required = "success" if selected else "skipped"
        if jobs[job]["result"] != required:
            raise ValueError(f"{job}: expected {required}, got {jobs[job]['result']}")


def check_analysis_results(jobs):
    """Require both analysis owners to succeed or skip exactly as planned."""
    if jobs["plan"]["result"] != "success":
        raise ValueError("Analysis planning failed")
    outputs = jobs["plan"]["outputs"]
    for job, output in (("qodana", "qodana"), ("build-logic", "qodana_build_logic")):
        selected = outputs[output]
        if selected not in ("true", "false"):
            raise ValueError(f"{output}: expected a boolean plan output")
        required = "success" if selected == "true" else "skipped"
        if jobs[job]["result"] != required:
            raise ValueError(f"{job}: expected {required}, got {jobs[job]['result']}")


def main():
    """Write one machine-readable plan and matching GitHub job outputs."""
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--base")
    mode.add_argument("--full", action="store_true")
    mode.add_argument("--paired-manifest", help="Validate an explicit manual measurement input instead of ordinary verification")
    mode.add_argument("--subject-ref")
    mode.add_argument("--check-results", action="store_true", help="Validate the completed jobs supplied in RESULTS")
    mode.add_argument("--check-analysis-results", action="store_true", help="Validate the completed Qodana jobs supplied in RESULTS")
    parser.add_argument("--head", default="HEAD")
    parser.add_argument("--model", type=Path)
    parser.add_argument("--minecraft-versions", default="")
    parser.add_argument("--minecraft-backend", default="default")
    parser.add_argument("--subject-root", type=Path, default=Path("subject"))
    parser.add_argument("--output", type=Path, default=Path("build/github-actions/ci-plan.json"))
    args = parser.parse_args()
    if args.check_results or args.check_analysis_results:
        checker = check_analysis_results if args.check_analysis_results else check_results
        checker(json.loads(os.environ["RESULTS"]))
        return
    selected_client = bool(args.minecraft_versions or args.subject_ref is not None or args.minecraft_backend != "default")
    if selected_client and (args.paired_manifest is not None or args.base is not None or args.full or args.head != "HEAD" or args.model is not None):
        parser.error("--subject-ref requires an isolated loaded-client request without PR, paired or model arguments")
    paths = set()
    full = args.full
    if args.paired_manifest is not None:
        if os.environ.get("GITHUB_EVENT_NAME") != "workflow_dispatch" or not args.paired_manifest or args.head != "HEAD" or args.model is not None:
            parser.error("--paired-manifest requires an explicit nonempty workflow_dispatch input without PR or model arguments")
        specification = importlib.util.spec_from_file_location("paired_jvm", Path(__file__).with_name("performance") / "paired-jvm.py")
        controller = importlib.util.module_from_spec(specification)
        specification.loader.exec_module(controller)
        controller.select_manifest(Path.cwd(), explicit=args.paired_manifest)
    elif not args.full and not selected_client:
        revision, paths = changes(Path.cwd(), commit_id(args.base), commit_id(args.head))
        full = revision is None
    model = json.loads(args.model.read_text()) if args.model else None
    try:
        result = (client_plan(args.subject_root, args.minecraft_versions, args.minecraft_backend, args.subject_ref)
                  if selected_client else plan(paths, model, full))
    except ValueError as error:
        parser.error(str(error))
    if args.paired_manifest is not None:
        result["preflight"] = True
    # A JVM-only change alongside a shared native source still needs its Web and documentation consumers.
    complete = result["common"] and result["web"] and result["docs_full"]
    result["source_model"] = (args.base is not None and args.model is None and not complete
                              and any(path.startswith(NATIVE_SOURCE_PREFIXES) for path in paths))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2) + "\n")
    if os.environ.get("GITHUB_OUTPUT"):
        with open(os.environ["GITHUB_OUTPUT"], "a") as output:
            for name, value in result.items():
                output.write(name + "=" + (value if isinstance(value, str) else json.dumps(value, separators=(",", ":"))) + "\n")
    print(json.dumps(result))


if __name__ == "__main__":
    main()
