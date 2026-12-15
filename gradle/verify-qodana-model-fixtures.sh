#!/usr/bin/env bash

set -euo pipefail

repository_root=$(cd "$(dirname "$0")/.." && pwd)
strata_jq_path="$(type -P jq || true)"
strata_od_path="$(type -P od || true)"
strata_tr_path="$(type -P tr || true)"
if [[ "$strata_jq_path" == /* && -x "$strata_jq_path" && \
  "$strata_od_path" == /* && -x "$strata_od_path" && \
  "$strata_tr_path" == /* && -x "$strata_tr_path" ]]; then
  :
else
  echo 'Portable jq initialization requires absolute executable jq, od, and tr paths.' >&2
  exit 1
fi
readonly strata_jq_path strata_od_path strata_tr_path

strata_jq_binary_options=()
if "$strata_jq_path" --binary -n 'null' >/dev/null 2>&1; then
  strata_jq_binary_options=(--binary)
fi
readonly -a strata_jq_binary_options

strata_jq_probe_hex=''
if strata_jq_probe_hex="$(
  "$strata_jq_path" "${strata_jq_binary_options[@]}" -nr --arg x x "\$x" |
    "$strata_od_path" -An -tx1 |
    "$strata_tr_path" -d '[:space:]'
)"; then
  :
else
  echo 'jq output-mode byte probing failed.' >&2
  exit 1
fi
if [[ "$strata_jq_probe_hex" == '780a' ]]; then
  unset strata_jq_probe_hex
else
  echo 'jq output mode does not produce exact LF-delimited bytes.' >&2
  exit 1
fi

portable_jq() {
  "$strata_jq_path" "${strata_jq_binary_options[@]}" "$@"
}
readonly -f portable_jq
fixture_root=$(mktemp -d)
fixture_project="$fixture_root/project"
fixture_versions=('1.2' '1.10' '9')
trap 'rm -rf -- "$fixture_root"' EXIT

fixture_project_file_path=$fixture_project
if command -v cygpath >/dev/null 2>&1; then
  fixture_project_file_path=$(cygpath -m -- "$fixture_project")
fi

fixture_python=''
for python_candidate in python3 python; do
  if command -v "$python_candidate" >/dev/null 2>&1 && \
    "$python_candidate" -c 'import pathlib, sys; raise SystemExit(sys.version_info < (3, 8))' >/dev/null 2>&1; then
    fixture_python=$python_candidate
    break
  fi
done
[[ -n "$fixture_python" ]] || {
  echo 'The Qodana fixtures require Python 3.8 or newer.' >&2
  exit 1
}

qodana_container_project_root='/data/project'
readonly qodana_container_project_root

write_iml() {
  local iml=$1
  shift
  local module_directory
  local source_root
  local source_type
  local relative_path
  local source_attribute
  local source_url
  local source_path

  module_directory=$(dirname "$iml")
  {
    printf '%s\n' '<?xml version="1.0" encoding="UTF-8"?>'
    printf '%s\n' '<module type="JAVA_MODULE" version="4">'
    printf '%s\n' '  <component name="NewModuleRootManager">'
    printf '%s\n' '    <content url="file://$MODULE_DIR$/">'
    for source_root in "$@"; do
      IFS=';' read -r source_type relative_path <<< "$source_root"
      if [[ "$relative_path" == file://* ]]; then
        source_url=$relative_path
        source_path=${source_url#file://}
        mkdir -p "$source_path"
      else
        source_url="file://\$MODULE_DIR\$/$relative_path"
        mkdir -p "$module_directory/$relative_path"
      fi
      case "$source_type" in
        Source) source_attribute='isTestSource="false"' ;;
        Resource) source_attribute='type="java-resource"' ;;
        TestSource) source_attribute='isTestSource="true"' ;;
        TestResource) source_attribute='type="java-test-resource"' ;;
        *)
          echo "Unsupported fixture source type: $source_type" >&2
          exit 1
          ;;
      esac
      printf '      <sourceFolder url="%s" %s/>\n' "$source_url" "$source_attribute"
    done
    printf '%s\n' '    </content>'
    printf '%s\n' '  </component>'
    printf '%s\n' '</module>'
  } > "$iml"
}

for version in "${fixture_versions[@]}"; do
  runtime_directory="$fixture_project/runtime/minecraft-fabric-$version"
  integration_directory="$fixture_project/integration/minecraft-fabric-$version"
  mkdir -p "$runtime_directory" "$integration_directory"
  printf '' > "$runtime_directory/build.gradle.kts"
  printf '' > "$integration_directory/build.gradle.kts"

  runtime_roots=(
    'Source;../shared/minecraft-fabric/resources/font-fixture/src/main/kotlin'
    'Resource;src/main/resources'
    'Source;../shared/minecraft-fabric/canvas/common/src/main/kotlin'
    'Source;../shared/minecraft-fabric/canvas/fixture-probe/src/main/kotlin'
    'Source;../shared/minecraft-fabric/lifecycle/common/src/main/kotlin'
    'Source;../shared/minecraft-fabric/transport/identifier-buffer/src/main/java'
    'Source;../shared/minecraft-fabric/transport/custom-payload/src/main/java'
    'Source;../shared/minecraft-fabric/transport/stream-codec/src/main/java'
    'Source;../shared/minecraft-fabric/input/screen-field/src/main/java'
    'Source;../shared/minecraft-fabric/input/gui-holder/src/main/java'
    'Source;../shared/minecraft-fabric/hud/float-delta/src/main/java'
    'Source;../shared/minecraft-fabric/hud/delta-tracker/src/main/java'
    'Source;../shared/minecraft-fabric/hud/gui-extractor/src/main/java'
    'Source;../shared/minecraft-fabric/hud/hud-extractor/src/main/java'
    'Source;../shared/minecraft-fabric/input/glfw/src/main/java'
    'Source;../shared/minecraft-fabric/input/glfw-observation/src/main/kotlin'
    'Source;../shared/minecraft-fabric/input/primitive-callbacks/src/main/kotlin'
  )
  integration_roots=(
    'TestResource;src/gametest/resources'
    'TestSource;../shared/minecraft-fabric/canvas/common/src/gametest/kotlin'
    'TestSource;../shared/minecraft-fabric/transport/identifier-buffer/src/gametest/kotlin'
    'TestSource;../shared/minecraft-fabric/transport/custom-payload/src/gametest/kotlin'
    'TestSource;../shared/minecraft-fabric/transport/stream-codec/src/gametest/kotlin'
    'TestSource;../shared/minecraft-fabric/transport/verification/src/gametest/kotlin'
    'TestSource;../shared/minecraft-fabric/transport/paper-screens/src/gametest/kotlin'
    'TestSource;../../examples/paper/src/shared/kotlin'
    'TestSource;../../quality/component-benchmarks/src/workload/kotlin'
    'TestSource;../shared/minecraft-fabric/canvas/fixture-probe/src/gametest/kotlin'
    'TestSource;../shared/minecraft-fabric/input/primitive-callbacks/src/gametest/kotlin'
    'TestResource;../shared/font-parity/src/gametest/resources'
    'TestSource;../shared/minecraft-fabric/font-parity/blaze3d/src/gametest/kotlin'
    'TestSource;../shared/minecraft-fabric/font-parity/renderpearl/src/gametest/kotlin'
  )
  case "$version" in
    1.2)
      # Mirrors the real 1.20 modules linking source roots owned by 1.20.1.
      runtime_roots+=(
        'Source;src/main/kotlin'
        "Source;file://$fixture_project_file_path/runtime/minecraft-fabric-1.10/src/main/java"
      )
      integration_roots+=(
        'TestSource;src/gametest/kotlin'
        'TestSource;../minecraft-fabric-1.10/src/gametest/java'
      )
      ;;
    1.10)
      runtime_roots+=('Source;src/main/java')
      integration_roots+=('TestSource;src/gametest/java')
      ;;
    9)
      runtime_roots+=('Source;src/version/java')
      integration_roots+=('TestSource;src/gametest26/java')
      ;;
  esac
  write_iml "$runtime_directory/runtime-minecraft-fabric-$version.iml" "${runtime_roots[@]}"
  write_iml "$integration_directory/integration-minecraft-fabric-$version.iml" "${integration_roots[@]}"
done

fixture_multiline_absolute_iml="$fixture_project/runtime/minecraft-fabric-1.2/runtime-minecraft-fabric-1.2.iml"
sed -i \
  '/runtime\/minecraft-fabric-1.10\/src\/main\/java/s#<sourceFolder url="#<sourceFolder\n        url = "#' \
  "$fixture_multiline_absolute_iml"
grep -Fq '        url = "file://' "$fixture_multiline_absolute_iml" || {
  echo 'The multiline absolute linked source fixture was not created.' >&2
  exit 1
}

if [[ "$fixture_project_file_path" != "$fixture_project" ]]; then
  fixture_project_case_changed_file_path=${fixture_project_file_path,,}
  fixture_integration_iml="$fixture_project/integration/minecraft-fabric-1.2/integration-minecraft-fabric-1.2.iml"
  sed -i \
    's#file://\$MODULE_DIR\$/../minecraft-fabric-1.10/src/gametest/java#file:///'"$fixture_project_case_changed_file_path"'/integration/minecraft-fabric-1.10/src/gametest/java#' \
    "$fixture_integration_iml"
fi

paper_example_directory="$fixture_project/examples/paper"
mkdir -p "$paper_example_directory"
printf '' > "$paper_example_directory/build.gradle.kts"
write_iml \
  "$paper_example_directory/examples-paper.iml" \
  'Source;src/main/kotlin' \
  'Source;src/shared/kotlin' \
  'TestSource;src/test/kotlin'

docs_directory="$fixture_project/integration/docs"
mkdir -p "$docs_directory/src/extra/kotlin"
printf 'dependsOn(":integration:minecraft-fabric-9:runClientGameTest")\n' > "$docs_directory/build.gradle.kts"
write_iml \
  "$docs_directory/docs.iml" \
  'Source;src/main/kotlin' \
  'Source;../shared/minecraft-fabric/scenarios/gui-extractor/src/gametest/kotlin' \
  'Source;../shared/minecraft-fabric/scenarios/gui-extractor/src/screen-examples/kotlin' \
  'TestSource;src/test/kotlin'

font_backend_directory="$fixture_project/runtime/minecraft-fonts-lwjgl"
mkdir -p "$font_backend_directory"
printf '' > "$font_backend_directory/build.gradle.kts"
write_iml \
  "$font_backend_directory/minecraft-fonts-lwjgl.iml" \
  'Source;src/main/kotlin' \
  'TestSource;src/test/kotlin' \
  'TestResource;src/test/resources' \
  'TestSource;../../integration/shared/font-parity/src/gametest/kotlin' \
  'TestResource;../../integration/shared/font-parity/src/gametest/resources'

mkdir -p \
  "$fixture_project/api/src/main/kotlin" \
  "$fixture_project/integration/shared/font-parity/src/gametest/java" \
  "$fixture_project/runtime/minecraft-fabric-unknown-helper/src/main/kotlin"

fixture_versions_json=$(portable_jq -cn --args '$ARGS.positional' "${fixture_versions[@]}")
portable_jq -n --argjson versions "$fixture_versions_json" '
  def ownedRoot($owner; $version; $type; $relativePath): {
    type: $type,
    path: ("file://$PROJECT_DIR$/" + $owner + "/minecraft-fabric-" + $version + "/" + $relativePath)
  };
  def runtimeRoots($version):
    [
      ownedRoot("runtime"; $version; "Resource"; "src/main/resources")
    ]
    + if $version == "1.2" then [ownedRoot("runtime"; $version; "Source"; "src/main/kotlin")] else [] end
    + if $version == "1.10" then [ownedRoot("runtime"; $version; "Source"; "src/main/java")] else [] end
    + if $version == "9" then [ownedRoot("runtime"; $version; "Source"; "src/version/java")] else [] end;
  def integrationRoots($version):
    [ownedRoot("integration"; $version; "TestResource"; "src/gametest/resources")]
    + if $version == "1.2" then [ownedRoot("integration"; $version; "TestSource"; "src/gametest/kotlin")] else [] end
    + if $version == "1.10" then [ownedRoot("integration"; $version; "TestSource"; "src/gametest/java")] else [] end
    + if $version == "9" then [ownedRoot("integration"; $version; "TestSource"; "src/gametest26/java")] else [] end;
  def runtimeLinkedRoots($version):
    [
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/resources/font-fixture/src/main/kotlin"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/canvas/common/src/main/kotlin"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/canvas/fixture-probe/src/main/kotlin"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/lifecycle/common/src/main/kotlin"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/transport/identifier-buffer/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/transport/custom-payload/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/transport/stream-codec/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/input/screen-field/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/input/gui-holder/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/hud/float-delta/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/hud/delta-tracker/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/hud/gui-extractor/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/hud/hud-extractor/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/input/glfw/src/main/java"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/input/glfw-observation/src/main/kotlin"},
      {type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/input/primitive-callbacks/src/main/kotlin"}
    ]
    + if $version == "1.2" then
        [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.10/src/main/java"}]
      else
        []
      end;
  def integrationLinkedRoots($version):
    [
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/canvas/common/src/gametest/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/transport/identifier-buffer/src/gametest/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/transport/custom-payload/src/gametest/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/transport/stream-codec/src/gametest/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/transport/verification/src/gametest/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/transport/paper-screens/src/gametest/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/examples/paper/src/shared/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/quality/component-benchmarks/src/workload/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/canvas/fixture-probe/src/gametest/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/input/primitive-callbacks/src/gametest/kotlin"},
      {type: "TestResource", path: "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/resources"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/font-parity/blaze3d/src/gametest/kotlin"},
      {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/font-parity/renderpearl/src/gametest/kotlin"}
    ]
    + if $version == "1.2" then
        [{type: "TestSource", path: "file://$PROJECT_DIR$/integration/minecraft-fabric-1.10/src/gametest/java"}]
      else
        []
      end;
  def projectModule($name; $roots; $linkedRoots): {
    name: $name,
    orderEntries: [{type: "SDK"}, {type: "Library"}, {type: "ModuleSource"}],
    contentEntries: [{sourceFolders: ($roots + $linkedRoots)}]
  };
  {modules:
    ([$versions[] | projectModule(
      "runtime-minecraft-fabric-" + .;
      runtimeRoots(.);
      runtimeLinkedRoots(.)
    )]
    + [$versions[] | projectModule(
      "integration-minecraft-fabric-" + .;
      integrationRoots(.);
      integrationLinkedRoots(.)
    )]
    + [projectModule(
      "docs";
      [
        {type: "Source", path: "file://$PROJECT_DIR$/integration/docs/src/main/kotlin"},
        {type: "TestSource", path: "file://$PROJECT_DIR$/integration/docs/src/test/kotlin"}
      ];
      [
        {type: "Source", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/scenarios/gui-extractor/src/gametest/kotlin"},
        {type: "Source", path: "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/scenarios/gui-extractor/src/screen-examples/kotlin"}
      ]
    )]
    + [projectModule(
      "examples-paper";
      [
        {type: "Source", path: "file://$PROJECT_DIR$/examples/paper/src/main/kotlin"},
        {type: "Source", path: "file://$PROJECT_DIR$/examples/paper/src/shared/kotlin"},
        {type: "TestSource", path: "file://$PROJECT_DIR$/examples/paper/src/test/kotlin"}
      ];
      []
    )]
    + [projectModule(
      "component-benchmarks";
      [{type: "Source", path: "file://$PROJECT_DIR$/quality/component-benchmarks/src/workload/kotlin"}];
      []
    )]
    + [projectModule(
      "minecraft-fonts-lwjgl";
      [
        {type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl/src/main/kotlin"},
        {type: "TestSource", path: "file://$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl/src/test/kotlin"},
        {type: "TestResource", path: "file://$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl/src/test/resources"}
      ];
      [
        {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/kotlin"},
        {type: "TestResource", path: "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/resources"}
      ]
    )])
  }
  | .modules[0].name = "strata.runtime.minecraft-fabric-1_2"
' > "$fixture_root/Modules.json"

if [[ "$fixture_project_file_path" != "$fixture_project" ]]; then
  portable_jq \
    --arg sourcePath "file:///$fixture_project_case_changed_file_path/integration/minecraft-fabric-1.10/src/gametest/java" \
    '(
      .modules[]
      | select(.name == "integration-minecraft-fabric-1.2")
      | .contentEntries[0].sourceFolders[]
      | select(.path == "file://$PROJECT_DIR$/integration/minecraft-fabric-1.10/src/gametest/java")
    ).path = $sourcePath' \
    "$fixture_root/Modules.json" > "$fixture_root/Modules-with-windows-uri.json"
  mv -- "$fixture_root/Modules-with-windows-uri.json" "$fixture_root/Modules.json"
fi

temporary_jmh_directory=$(mktemp -d "$fixture_project/quality/working-owner.XXXXXX")
# Native Python can resolve a different Windows Bash than the invoking fixture shell.
fixture_bash_file_path=$BASH
if command -v cygpath >/dev/null 2>&1; then
  fixture_bash_file_path=$(cygpath -m "$fixture_bash_file_path")
fi
STRATA_FIXTURE_BASH="$fixture_bash_file_path" "$fixture_python" - "$fixture_project" "$fixture_root/Modules.json" "$temporary_jmh_directory" "$repository_root/gradle/verify-qodana-declarations.py" "${fixture_versions[@]}" <<'PY'
import copy
import hashlib
import json
import os
import pathlib
import subprocess
import sys
import xml.etree.ElementTree as ET

root = pathlib.Path(sys.argv[1])
model_path = pathlib.Path(sys.argv[2])
temporary = pathlib.Path(sys.argv[3]).relative_to(root).as_posix()
model = json.loads(model_path.read_text())
declarations = [
    ("quality/component-benchmarks", "component-benchmarks", "src/workload"),
    ("quality/benchmarks", "benchmarks", "src/jmh"),
    (temporary, "custom-" + pathlib.PurePosixPath(temporary).name, "authored/custom-inputs"),
]
owners = []
project = ET.Element("project", version="4")
modules_parent = ET.SubElement(ET.SubElement(project, "component", name="ProjectModuleManager"), "modules")
library = root / "build/qodana/fixture-dependency.jar"
library.parent.mkdir(parents=True, exist_ok=True)
library.write_bytes(b"deterministic resolved dependency fixture")
library_hash = hashlib.sha256(library.read_bytes()).hexdigest()
for directory, name, jmh_directory in declarations:
    owner_dir = root / directory
    owner_dir.mkdir(parents=True, exist_ok=True)
    (owner_dir / "build.gradle.kts").write_text('plugins { id("me.champeau.jmh") }\n')
    roots = []
    iml_module = ET.Element("module", type="JAVA_MODULE", version="4")
    manager = ET.SubElement(iml_module, "component", name="NewModuleRootManager", LANGUAGE_LEVEL="JDK_17")
    content = ET.SubElement(manager, "content", url="file://$MODULE_DIR$/")
    for source_set, relative, kind, filename, text in (
        ("main", "src/main/kotlin", "Source", "Main.kt", "public class Main\n"),
        ("test", "src/test/java", "TestSource", "Test.java", "public class Test {}\n"),
        ("jmh", jmh_directory + "/java", "TestSource", "JavaBenchmark.java", "public class JavaBenchmark {}\n"),
        ("jmh", jmh_directory + "/kotlin", "TestSource", "KotlinBenchmark.kt", "public class KotlinBenchmark\n"),
        ("jmh", jmh_directory + "/resources", "TestResource", "payload.txt", "authored benchmark resource\n"),
    ):
        path = owner_dir / relative
        path.mkdir(parents=True, exist_ok=True)
        (path / filename).write_text(text)
        repository_relative = path.relative_to(root).as_posix()
        files = {file.relative_to(root).as_posix(): hashlib.sha256(file.read_bytes()).hexdigest() for file in path.rglob("*") if file.is_file()}
        roots.append(dict(sourceSet=source_set, kind=kind, path=repository_relative, exists=True, generated=False, files=files))
        attributes = {"url": "file://$MODULE_DIR$/" + relative}
        attributes.update({"type": "java-test-resource"} if kind == "TestResource" else {"isTestSource": "false" if kind == "Source" else "true"})
        ET.SubElement(content, "sourceFolder", **attributes)
    roots.append(dict(sourceSet="jmh", kind="TestSource", path=directory + "/absent/optional-java", exists=False, generated=False, files={}))
    ET.SubElement(manager, "orderEntry", type="inheritedJdk")
    ET.SubElement(manager, "orderEntry", type="module", **{"module-name": "docs", "scope": "TEST"})
    dependency = ET.SubElement(manager, "orderEntry", type="module-library", scope="TEST")
    classes = ET.SubElement(ET.SubElement(dependency, "library"), "CLASSES")
    ET.SubElement(classes, "root", url="jar://" + library.as_posix() + "!/")
    iml_path = owner_dir / (name + ".iml")
    iml_path.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(iml_module, encoding="unicode"))
    ET.SubElement(modules_parent, "module", fileurl="file://$PROJECT_DIR$/" + iml_path.relative_to(root).as_posix())
    dependencies = [{"kind": "Module", "identity": "docs", "project": ":integration:docs"},
                    {"kind": "Library", "identity": "fixture:dependency:1:fixture-dependency.jar", "path": library.as_posix(), "sha256": library_hash}]
    owners.append(dict(project=":" + directory.replace("/", ":"), directory=directory, module=name, iml=iml_path.relative_to(root).as_posix(), java=17, roots=roots, classpaths={"compile": "jmhCompileClasspath", "runtime": "jmhRuntimeClasspath"}, dependencies={"jmhCompileClasspath": dependencies, "jmhRuntimeClasspath": dependencies}))
    replacement = dict(name=name, orderEntries=[{"type": "SDK", "name": "jbr-25"}, {"type": "Module", "name": "docs"}, {"type": "Library", "name": library.as_posix()}],
                       contentEntries=[{"path": "file://$PROJECT_DIR$/" + directory + "/", "sourceFolders": [{"type": entry["kind"], "path": "file://$PROJECT_DIR$/" + entry["path"]} for entry in roots if entry["exists"]]}])
    model["modules"] = [replacement if module["name"] == name else module for module in model["modules"]]
    if not any(module["name"] == name for module in model["modules"]):
        model["modules"].insert(len(model["modules"]) - 1, replacement)
idea = root / ".idea"
idea.mkdir()
(idea / "modules.xml").write_text(ET.tostring(project, encoding="unicode"))
(idea / "misc.xml").write_text('<project><component name="ProjectRootManager" languageLevel="JDK_25" project-jdk-name="jbr-25"/></project>')
# A working non-JMH compiler uses nondefault roots, a production-owned shared input and its own library.
auxiliary_roots = []
for relative, kind, filename, text in (
    ("authored/kotlin", "TestSource", "Auxiliary.kt", "class Auxiliary\n"),
    ("authored/java", "TestSource", "AuxiliaryJava.java", "class AuxiliaryJava {}\n"),
    ("authored/resources", "TestResource", "input.txt", "auxiliary resource\n"),
    ("shared-production", "Source", "Production.kt", "class Production\n"),
):
    path = root / "integration/docs" / relative
    path.mkdir(parents=True, exist_ok=True)
    (path / filename).write_text(text)
    auxiliary_roots.append(dict(sourceSet="verification", kind=kind, path=path.relative_to(root).as_posix(), exists=True, generated=False,
                                files={file.relative_to(root).as_posix(): hashlib.sha256(file.read_bytes()).hexdigest() for file in path.rglob("*") if file.is_file()}))
auxiliary_roots.append(dict(sourceSet="verification", kind="TestSource", path="integration/docs/absent/java", exists=False, generated=False, files={}))
auxiliary_library = library.with_name("auxiliary-dependency.jar")
auxiliary_library.write_bytes(b"synthetic auxiliary dependency identity")
auxiliary_dependency = dict(kind="Library", identity="fixture:auxiliary:1", path=auxiliary_library.as_posix(), sha256=hashlib.sha256(auxiliary_library.read_bytes()).hexdigest())
compiler_output = root / "integration/docs/build/classes/kotlin/verification"
compiler_output.mkdir(parents=True)
(compiler_output / "Auxiliary.class").write_bytes(b"synthetic compiler-output identity; real compilation is covered by TestKit")
auxiliary_outputs = [dict(path=compiler_output.relative_to(root).as_posix(), exists=True,
                          files={file.relative_to(root).as_posix(): hashlib.sha256(file.read_bytes()).hexdigest() for file in compiler_output.rglob("*") if file.is_file()}),
                     dict(path="integration/docs/build/classes/java/verification", exists=False, files={})]
docs_iml_path = root / "integration/docs/docs.iml"
docs_generated = ET.parse(docs_iml_path).getroot()
docs_manager = docs_generated.find("component")
docs_manager.attrib["LANGUAGE_LEVEL"] = "JDK_17"
docs_content = docs_manager.find("content")
for entry in auxiliary_roots:
    if entry["exists"]:
        attributes = {"url": "file://$MODULE_DIR$/" + pathlib.PurePosixPath(entry["path"]).relative_to("integration/docs").as_posix()}
        attributes.update({"type": "java-test-resource"} if entry["kind"] == "TestResource" else {"isTestSource": "false" if entry["kind"] == "Source" else "true"})
        ET.SubElement(docs_content, "sourceFolder", **attributes)
ET.SubElement(docs_manager, "orderEntry", type="inheritedJdk")
docs_library = ET.SubElement(docs_manager, "orderEntry", type="module-library", scope="TEST")
ET.SubElement(ET.SubElement(ET.SubElement(docs_library, "library"), "CLASSES"), "root", url="jar://" + auxiliary_library.as_posix() + "!/")
runtime_library = copy.deepcopy(docs_library)
runtime_library.attrib["scope"] = "RUNTIME"
docs_manager.append(runtime_library)
docs_iml_path.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(docs_generated, encoding="unicode"))
ET.SubElement(modules_parent, "module", fileurl="file://$PROJECT_DIR$/integration/docs/docs.iml")
(idea / "modules.xml").write_text(ET.tostring(project, encoding="unicode"))
docs_module = next(module for module in model["modules"] if module["name"] == "docs")
docs_module["contentEntries"][0]["path"] = "file://$PROJECT_DIR$/integration/docs/"
docs_module["contentEntries"][0]["sourceFolders"].extend(dict(type=entry["kind"], path="file://$PROJECT_DIR$/" + entry["path"]) for entry in auxiliary_roots if entry["exists"])
docs_module["orderEntries"] = [dict(type="SDK", name="jbr-25"), dict(type="ModuleSource"), dict(type="Library", name=auxiliary_library.as_posix()), dict(type="Library", name=auxiliary_library.as_posix())]
auxiliary = dict(project=":integration:docs", directory="integration/docs", module="docs", iml="integration/docs/docs.iml", sourceSet="verification", java=17,
                 roots=auxiliary_roots, outputs=auxiliary_outputs, classpaths={"compile": "verificationCompileClasspath", "runtime": "verificationRuntimeClasspath"},
                 dependencies={"verificationCompileClasspath": [auxiliary_dependency], "verificationRuntimeClasspath": [auxiliary_dependency]})
subprocess.run(["git", "init", "-q", str(root)], check=True)
subprocess.run(["git", "config", "maintenance.auto", "false"], cwd=root, check=True)
subprocess.run(["git", "add", "--", "*.gradle.kts", "*.kt", "*.java", "*.txt"], cwd=root, check=True)
subprocess.run(["git", "-c", "commit.gpgsign=false", "-c", "user.name=Fixture", "-c", "user.email=fixture@example.invalid", "commit", "-qm", "Create working declaration fixtures"], cwd=root, check=True)
revision = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip()
tracked = subprocess.check_output(["git", "ls-files", "-z"], cwd=root).decode().split("\0")
projects = [dict(project=owner["project"], module=owner["module"], directory=owner["directory"], roots=[dict(kind=entry["kind"], path=entry["path"]) for entry in owner["roots"]], jmh=True) for owner in owners]
projects.append(dict(project=":integration:docs", module="docs", directory="integration/docs", roots=[dict(kind=entry["kind"], path=entry["path"]) for entry in auxiliary_roots], jmh=False))
projects.extend(dict(project=":integration:minecraft-fabric-" + version, module="integration-minecraft-fabric-" + version, directory="integration/minecraft-fabric-" + version, roots=[dict(kind="TestSource", path="quality/component-benchmarks/src/workload/kotlin")], jmh=False) for version in sys.argv[5:])
for declaration in projects:
    declaration["auxiliarySourceSets"] = ["verification"] if declaration["module"] == "docs" else []
inventory = dict(revision=revision, tracked={name: hashlib.sha256((root / name).read_bytes()).hexdigest() for name in tracked if name}, projects=projects, owners=owners, auxiliary=[auxiliary])
(root / "build/qodana/declarations.json").write_text(json.dumps(inventory))
model_path.write_text(json.dumps(model))
model_path.with_name("Java.json").write_text(json.dumps({"modules": [{"name": owner["module"], "languageLevel": owner["java"]} for owner in owners] + [{"name": "docs", "languageLevel": 17}]}))
sarif_path = model_path.with_name("qodana.sarif.json")
sarif_path.write_text(json.dumps({"runs": [{"versionControlProvenance": [{"revisionId": revision}], "invocations": [{"executionSuccessful": True}]}]}))
analysis_logs = model_path.parent / "log"
analysis_logs.mkdir(exist_ok=True)
(analysis_logs / "idea.log").write_text("Synthetic resolved module evidence.\nJVM options: [-Dintellij.platform.shared.source.support=true, -Dbatch.inspections.inspect.all.code.insight.contexts=true]\n", encoding="utf-8")
(analysis_logs / "qodana_inspections_summary.csv").write_text("Inspection Language;Times Inspection was Performed\nkotlin;1\n", encoding="utf-8")
validator = pathlib.Path(sys.argv[4])


def validate(candidate, rejected=False, context=""):
    result = subprocess.run([sys.executable, str(validator), str(root), str(candidate), "/data/project", str(model_path.with_name("Java.json"))], capture_output=True, text=True)
    if rejected:
        if result.returncode == 0 or "Qodana declaration completeness" not in result.stderr:
            raise SystemExit(f"Declaration mutation {context or candidate.name} was accepted or failed at the wrong boundary: {result.stdout} {result.stderr}")
    elif result.returncode:
        raise SystemExit(result.stderr)


validate(model_path)
original_inventory = (root / "build/qodana/declarations.json").read_bytes()
# Reject omissions independently of agreement between the generated and imported views.
original_docs_iml = docs_iml_path.read_bytes()
# PROVIDED dependencies remain available when the exported auxiliary TEST sources run.
provided_model = copy.deepcopy(model)
provided_docs = next(module for module in provided_model["modules"] if module["name"] == "docs")
provided_generated = ET.fromstring(original_docs_iml.decode())
provided_manager = provided_generated.find("component")
provided_dependencies = provided_manager.findall("orderEntry[@type='module-library']")
provided_dependencies[0].attrib["scope"] = "PROVIDED"
for dependency in provided_dependencies[1:]:
    provided_manager.remove(dependency)
provided_docs["orderEntries"].remove(next(entry for entry in provided_docs["orderEntries"] if entry["type"] == "Library" and entry["name"] == auxiliary_library.as_posix()))
docs_iml_path.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(provided_generated, encoding="unicode"))
provided_path = model_path.with_name("auxiliary-provided.json")
provided_path.write_text(json.dumps(provided_model))
validate(provided_path)
docs_iml_path.write_bytes(original_docs_iml)
# An omitted module level inherits the project level; it must still equal the compiler declaration.
original_misc = (idea / "misc.xml").read_bytes()
inherited_misc = ET.fromstring(original_misc.decode())
inherited_misc.find("component").attrib["languageLevel"] = "JDK_17"
(idea / "misc.xml").write_text(ET.tostring(inherited_misc, encoding="unicode"))
inherited_docs = ET.fromstring(original_docs_iml.decode())
del inherited_docs.find("component").attrib["LANGUAGE_LEVEL"]
docs_iml_path.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(inherited_docs, encoding="unicode"))
validate(model_path)
(idea / "misc.xml").write_bytes(original_misc)
docs_iml_path.write_bytes(original_docs_iml)
for mutation in ("paired-omission", "generated-omission", "imported-omission", "wrong-kind", "duplicate", "broader", "foreign-owner", "exclusion", "exclude-pattern", "missing-dependency", "duplicate-dependency", "runtime-only-compile", "wrong-sdk", "wrong-language", "wrong-inherited-language", "omitted-inventory", "duplicate-declaration", "changed-membership", "uncompiled-output"):
    candidate = copy.deepcopy(model)
    candidate_inventory = copy.deepcopy(inventory)
    module = next(module for module in candidate["modules"] if module["name"] == "docs")
    sources = module["contentEntries"][0]["sourceFolders"]
    source = next(entry for entry in sources if entry["path"] == "file://$PROJECT_DIR$/" + auxiliary_roots[0]["path"])
    generated = ET.fromstring(original_docs_iml.decode())
    manager = generated.find("component")
    content = manager.find("content")
    folder = next(entry for entry in content.findall("sourceFolder") if entry.attrib["url"] == "file://$MODULE_DIR$/" + pathlib.PurePosixPath(auxiliary_roots[0]["path"]).relative_to("integration/docs").as_posix())
    if mutation in ("paired-omission", "generated-omission", "imported-omission", "foreign-owner"):
        if mutation != "imported-omission":
            content.remove(folder)
        if mutation != "generated-omission":
            sources.remove(source)
            if mutation == "foreign-owner":
                next(owner for owner in candidate["modules"] if owner["name"] == owners[0]["module"])["contentEntries"][0]["sourceFolders"].append(source)
    elif mutation == "wrong-kind":
        folder.attrib["isTestSource"] = "false"
        source["type"] = "Source"
    elif mutation == "duplicate":
        content.append(copy.deepcopy(folder))
        sources.append(copy.deepcopy(source))
    elif mutation == "broader":
        folder.attrib["url"] = folder.attrib["url"].rsplit("/", 1)[0]
        source["path"] = source["path"].rsplit("/", 1)[0]
    elif mutation == "exclusion":
        ET.SubElement(content, "excludeFolder", url=folder.attrib["url"])
        module["contentEntries"][0]["excludeFolders"] = [dict(path=source["path"])]
    elif mutation == "exclude-pattern":
        module["contentEntries"][0]["excludePatterns"] = ["*"]
    elif mutation == "missing-dependency":
        manager.remove(manager.find("orderEntry[@type='module-library']"))
        module["orderEntries"] = [entry for entry in module["orderEntries"] if entry["type"] != "Library"]
    elif mutation == "duplicate-dependency":
        manager.append(copy.deepcopy(manager.find("orderEntry[@type='module-library']")))
        module["orderEntries"].append(copy.deepcopy(next(entry for entry in module["orderEntries"] if entry["type"] == "Library" and entry["name"] == auxiliary_library.as_posix())))
    elif mutation == "runtime-only-compile":
        dependencies = manager.findall("orderEntry[@type='module-library']")
        dependencies[0].attrib["scope"] = "RUNTIME"
        for dependency in dependencies[1:]:
            manager.remove(dependency)
        module["orderEntries"].remove(next(entry for entry in module["orderEntries"] if entry["type"] == "Library" and entry["name"] == auxiliary_library.as_posix()))
    elif mutation == "wrong-sdk":
        next(entry for entry in module["orderEntries"] if entry["type"] == "SDK")["name"] = "wrong-sdk"
    elif mutation == "wrong-language":
        manager.attrib["LANGUAGE_LEVEL"] = "JDK_21"
    elif mutation == "wrong-inherited-language":
        del manager.attrib["LANGUAGE_LEVEL"]
    elif mutation == "omitted-inventory":
        candidate_inventory["auxiliary"] = []
    elif mutation == "duplicate-declaration":
        candidate_inventory["auxiliary"][0]["roots"].append(copy.deepcopy(auxiliary_roots[0]))
    elif mutation == "changed-membership":
        candidate_inventory["auxiliary"][0]["roots"][0]["files"] = {}
    else:
        candidate_inventory["auxiliary"][0]["outputs"][0]["files"] = {}
    docs_iml_path.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(generated, encoding="unicode"))
    (root / "build/qodana/declarations.json").write_text(json.dumps(candidate_inventory))
    invalid = model_path.with_name("auxiliary-invalid.json")
    invalid.write_text(json.dumps(candidate))
    validate(invalid, rejected=True, context=mutation)
    docs_iml_path.write_bytes(original_docs_iml)
    (root / "build/qodana/declarations.json").write_bytes(original_inventory)
validate(model_path)
# Two working owners may explicitly share an input; a downstream duplicate alone is not a declaration.
shared = copy.deepcopy(owners[0]["roots"][3])
assert shared["sourceSet"] == "jmh" and shared["kind"] == "TestSource"
shared_inventory = copy.deepcopy(inventory)
shared_inventory["owners"][1]["roots"].append(shared)
shared_inventory["projects"][1]["roots"].append(dict(kind=shared["kind"], path=shared["path"]))
shared_model = copy.deepcopy(model)
next(module for module in shared_model["modules"] if module["name"] == owners[1]["module"])["contentEntries"][0]["sourceFolders"].append(dict(type=shared["kind"], path="file://$PROJECT_DIR$/" + shared["path"]))
shared_iml = root / owners[1]["iml"]
original_shared_iml = shared_iml.read_bytes()
generated = ET.fromstring(original_shared_iml.decode())
ET.SubElement(generated.find("./component/content"), "sourceFolder", url="file://$PROJECT_DIR$/" + shared["path"], isTestSource="true")
shared_iml.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(generated, encoding="unicode"))
(root / "build/qodana/declarations.json").write_text(json.dumps(shared_inventory))
shared_path = model_path.with_name("jmh-shared.json")
shared_path.write_text(json.dumps(shared_model))
validate(shared_path)
shared_iml.write_bytes(original_shared_iml)
(root / "build/qodana/declarations.json").write_bytes(original_inventory)
undeclared = copy.deepcopy(model)
next(module for module in undeclared["modules"] if module["name"] == "docs")["contentEntries"][0]["sourceFolders"].append(dict(type=shared["kind"], path="file://$PROJECT_DIR$/" + shared["path"]))
invalid = model_path.with_name("jmh-invalid.json")
invalid.write_text(json.dumps(undeclared))
validate(invalid, rejected=True)
undeclared_native = copy.deepcopy(inventory)
undeclared_native["projects"][-1]["roots"] = []
(root / "build/qodana/declarations.json").write_text(json.dumps(undeclared_native))
validate(model_path, rejected=True)
(root / "build/qodana/declarations.json").write_bytes(original_inventory)
for owner in owners:
    iml_path = root / owner["iml"]
    original_iml = iml_path.read_bytes()
    jmh_roots = [entry for entry in owner["roots"] if entry["sourceSet"] == "jmh" and entry["exists"]]
    for declaration in jmh_roots:
        for mutation in ("missing", "wrong-kind", "duplicate", "broader", "foreign-owner"):
            candidate = copy.deepcopy(model)
            module = next(module for module in candidate["modules"] if module["name"] == owner["module"])
            imported = module["contentEntries"][0]["sourceFolders"]
            source = next(folder for folder in imported if folder["path"] == "file://$PROJECT_DIR$/" + declaration["path"])
            generated = ET.fromstring(original_iml.decode())
            content = generated.find("./component/content")
            relative = pathlib.PurePosixPath(declaration["path"]).relative_to(owner["directory"]).as_posix()
            folder = next(folder for folder in content.findall("sourceFolder") if folder.attrib["url"] == "file://$MODULE_DIR$/" + relative)
            if mutation in ("missing", "foreign-owner"):
                imported.remove(source)
                content.remove(folder)
                if mutation == "foreign-owner":
                    foreign = next(module for module in candidate["modules"] if module["name"] != owner["module"])
                    foreign["contentEntries"][0]["sourceFolders"].append(source)
            elif mutation == "wrong-kind":
                source["type"] = "Source"
                folder.attrib = {"url": folder.attrib["url"], "isTestSource": "false"}
            elif mutation == "duplicate":
                imported.append(copy.deepcopy(source))
                content.append(copy.deepcopy(folder))
            else:
                source["path"] = source["path"].rsplit("/", 1)[0]
                folder.attrib["url"] = folder.attrib["url"].rsplit("/", 1)[0]
            iml_path.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(generated, encoding="unicode"))
            invalid = model_path.with_name("jmh-invalid.json")
            invalid.write_text(json.dumps(candidate))
            validate(invalid, rejected=True)
            iml_path.write_bytes(original_iml)
    for mutation in ("missing-project", "missing-library", "wrong-project", "duplicate-project", "runtime-only-compile", "wrong-sdk", "wrong-language", "excluded-root", "exclude-pattern", "missing-module"):
        candidate = copy.deepcopy(model)
        module = next(module for module in candidate["modules"] if module["name"] == owner["module"])
        generated = ET.fromstring(original_iml.decode())
        manager = generated.find("component")
        project_dependency = manager.find("orderEntry[@type='module']")
        if mutation == "missing-project":
            manager.remove(project_dependency)
            module["orderEntries"] = [entry for entry in module["orderEntries"] if entry["type"] != "Module"]
        elif mutation == "missing-library":
            manager.remove(manager.find("orderEntry[@type='module-library']"))
            module["orderEntries"] = [entry for entry in module["orderEntries"] if entry["type"] != "Library"]
        elif mutation == "wrong-project":
            project_dependency.attrib["module-name"] = "minecraft-fonts-lwjgl"
            next(entry for entry in module["orderEntries"] if entry["type"] == "Module")["name"] = "minecraft-fonts-lwjgl"
        elif mutation == "duplicate-project":
            manager.append(copy.deepcopy(project_dependency))
            module["orderEntries"].append(copy.deepcopy(next(entry for entry in module["orderEntries"] if entry["type"] == "Module")))
        elif mutation == "runtime-only-compile":
            project_dependency.attrib["scope"] = "RUNTIME"
        elif mutation == "wrong-sdk":
            next(entry for entry in module["orderEntries"] if entry["type"] == "SDK")["name"] = "wrong-sdk"
        elif mutation == "wrong-language":
            manager.attrib["LANGUAGE_LEVEL"] = "JDK_21"
        elif mutation == "excluded-root":
            ET.SubElement(manager.find("content"), "excludeFolder", url="file://$MODULE_DIR$/" + jmh_roots[0]["path"][len(owner["directory"]) + 1:])
            module["contentEntries"][0]["excludeFolders"] = [{"path": "file://$PROJECT_DIR$/" + jmh_roots[0]["path"]}]
        elif mutation == "exclude-pattern":
            module["contentEntries"][0]["excludePatterns"] = ["*"]
        else:
            candidate["modules"].remove(module)
        iml_path.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(generated, encoding="unicode"))
        invalid = model_path.with_name("jmh-invalid.json")
        invalid.write_text(json.dumps(candidate))
        validate(invalid, rejected=True)
        iml_path.write_bytes(original_iml)
inventory_path = root / "build/qodana/declarations.json"
original_inventory = inventory_path.read_bytes()
for mutation in ("stale-revision", "missing-owner", "omitted-owner-inventory", "missing-inventory", "changed-membership", "duplicate-declaration"):
    candidate = copy.deepcopy(inventory)
    if mutation == "stale-revision":
        candidate["revision"] = "0" * 40
    elif mutation == "missing-owner":
        # Keep the module identity in both representations while removing all roots in both.
        omitted = copy.deepcopy(model)
        name = owners[0]["module"]
        next(module for module in omitted["modules"] if module["name"] == name)["contentEntries"][0]["sourceFolders"] = []
        generated = ET.fromstring((root / owners[0]["iml"]).read_text())
        content = generated.find("./component/content")
        original = (root / owners[0]["iml"]).read_bytes()
        for folder in content.findall("sourceFolder"):
            content.remove(folder)
        (root / owners[0]["iml"]).write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(generated, encoding="unicode"))
        invalid = model_path.with_name("jmh-invalid.json")
        invalid.write_text(json.dumps(omitted))
        validate(invalid, rejected=True)
        (root / owners[0]["iml"]).write_bytes(original)
        continue
    elif mutation == "missing-inventory":
        inventory_path.unlink()
        validate(model_path, rejected=True)
        inventory_path.write_bytes(original_inventory)
        continue
    elif mutation == "omitted-owner-inventory":
        candidate["owners"] = candidate["owners"][1:]
    elif mutation == "changed-membership":
        candidate["owners"][0]["roots"][0]["files"] = {}
    else:
        candidate["owners"][0]["roots"].append(copy.deepcopy(candidate["owners"][0]["roots"][0]))
    inventory_path.write_text(json.dumps(candidate))
    validate(model_path, rejected=True)
    inventory_path.write_bytes(original_inventory)
validate(model_path)
original_sarif = sarif_path.read_bytes()
sarif_path.write_text(json.dumps({"runs": [{"versionControlProvenance": [{"revisionId": "0" * 40}], "invocations": [{"executionSuccessful": True}]}]}))
validate(model_path, rejected=True)
sarif_path.write_bytes(original_sarif)

# Successful model import does not make an incomplete analysis acceptable.
for invocation in (
    {},
    {"executionSuccessful": None},
    {"executionSuccessful": 1},
    {"executionSuccessful": False},
    {"executionSuccessful": True, "toolExecutionNotifications": [{"level": "error", "message": {"text": "Unresolved compiler library."}}]},
):
    candidate = json.loads(original_sarif)
    candidate["runs"][0]["invocations"] = [invocation]
    sarif_path.write_text(json.dumps(candidate))
    validate(model_path, rejected=True)
candidate = json.loads(original_sarif)
candidate["runs"][0]["invocations"] = [{"executionSuccessful": True, "toolExecutionNotifications": [{"level": "warning", "message": {"text": "Optional diagnostic."}}]}]
sarif_path.write_text(json.dumps(candidate))
validate(model_path)
sarif_path.write_bytes(original_sarif)

# Matching exported metadata must also have resolved sources and actual Kotlin inspection work.
original_statistics = (analysis_logs / "qodana_inspections_summary.csv").read_bytes()
(analysis_logs / "qodana_inspections_summary.csv").unlink()
validate(model_path, rejected=True)
(analysis_logs / "qodana_inspections_summary.csv").write_text("Inspection Language;Times Inspection was Performed\nkotlin;0\nJAVA;100\n", encoding="utf-8")
validate(model_path, rejected=True)
(analysis_logs / "qodana_inspections_summary.csv").write_bytes(original_statistics)
original_idea_log = (analysis_logs / "idea.log").read_bytes()
(analysis_logs / "idea.log").write_text(original_idea_log.decode("utf-8") + f"No source roots detected for module '{owners[0]['module']}'\n", encoding="utf-8")
validate(model_path, rejected=True)
(analysis_logs / "idea.log").write_bytes(original_idea_log)
validate(model_path)

# The full native stage must admit an exact declared shared root in an arbitrary working owner.
native_path = "integration/shared/minecraft-fabric/scenarios/gui-extractor/src/gametest/kotlin"
native_url = "file://$PROJECT_DIR$/" + native_path
native_shared = dict(sourceSet="jmh", kind="TestSource", path=native_path, exists=True, generated=False,
                     files={file.relative_to(root).as_posix(): hashlib.sha256(file.read_bytes()).hexdigest()
                            for file in (root / native_path).rglob("*") if file.is_file()})
native_inventory = copy.deepcopy(inventory)
native_owner = native_inventory["owners"][-1]
native_owner["roots"].append(native_shared)
for declared_project in native_inventory["projects"]:
    if declared_project["module"] == native_owner["module"]:
        declared_project["roots"].append(dict(kind="TestSource", path=native_path))
    else:
        consumer = next((module for module in model["modules"] if module["name"] == declared_project["module"]), None)
        for source in consumer["contentEntries"][0]["sourceFolders"] if consumer else []:
            if source["path"] == native_url:
                declared_project["roots"].append(dict(kind=source["type"], path=native_path))
native_model = copy.deepcopy(model)
next(module for module in native_model["modules"] if module["name"] == native_owner["module"])["contentEntries"][0]["sourceFolders"].append(dict(type="TestSource", path=native_url))
native_iml = root / native_owner["iml"]
original_native_iml = native_iml.read_bytes()
generated = ET.fromstring(original_native_iml.decode())
ET.SubElement(generated.find("./component/content"), "sourceFolder", url=native_url, isTestSource="true")
native_iml.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + ET.tostring(generated, encoding="unicode"))
inventory_path.write_text(json.dumps(native_inventory))
native_candidate = model_path.with_name("jmh-native-shared.json")
native_candidate.write_text(json.dumps(native_model))


def validate_pipeline(candidate, boundary=None):
    result = subprocess.run([os.environ["STRATA_FIXTURE_BASH"], str(validator.with_name("verify-qodana-model.sh")), str(candidate), str(root), "/data/project"], capture_output=True, text=True)
    if boundary is None:
        if result.returncode:
            raise SystemExit(f"Declared native shared root failed the full verifier with exit code {result.returncode}: {result.stdout} {result.stderr}")
    elif result.returncode == 0 or boundary not in result.stderr:
        raise SystemExit(f"Native shared-root mutation was accepted or rejected at the wrong boundary with exit code {result.returncode}: {result.stdout} {result.stderr}")


validate_pipeline(native_candidate)
for mutation in ("wrong-kind", "broader", "foreign-owner", "duplicate", "native-duplicate"):
    candidate = copy.deepcopy(native_model)
    module = next(module for module in candidate["modules"] if module["name"] == native_owner["module"])
    imported = module["contentEntries"][0]["sourceFolders"]
    source = next(folder for folder in imported if folder["path"] == native_url)
    if mutation == "wrong-kind":
        source["type"] = "Source"
    elif mutation == "broader":
        source["path"] = source["path"].rsplit("/", 1)[0]
    elif mutation == "foreign-owner":
        imported.remove(source)
        next(module for module in candidate["modules"] if module["name"] == owners[1]["module"])["contentEntries"][0]["sourceFolders"].append(source)
    elif mutation == "duplicate":
        imported.append(copy.deepcopy(source))
    else:
        next(module for module in candidate["modules"] if module["name"] == "integration-minecraft-fabric-" + sys.argv[5])["contentEntries"][0]["sourceFolders"].append(copy.deepcopy(source))
    invalid.write_text(json.dumps(candidate))
    boundary = "Qodana declaration completeness" if mutation == "duplicate" else "existing owned and declared linked target source roots"
    validate_pipeline(invalid, boundary)
inventory_path.write_bytes(original_inventory)
validate_pipeline(native_candidate, "existing owned and declared linked target source roots")
native_iml.write_bytes(original_native_iml)
print("Verified a declared native-namespace root in an arbitrary JMH owner and six full-pipeline rejection cases.")
print(f"Verified declaration-driven roots, custom owners, SDKs and dependency mutations for {len(owners)} JMH owners.")
PY

for backend_name in minecraft-fonts-lwjgl runtime-minecraft-fonts-lwjgl strata.runtime.minecraft-fonts-lwjgl; do
  portable_jq --arg name "$backend_name" '.modules[-1].name = $name' "$fixture_root/Modules.json" > "$fixture_root/valid.json"
  bash "$repository_root/gradle/verify-qodana-model.sh" \
    "$fixture_root/valid.json" "$fixture_project" "$qodana_container_project_root" > "$fixture_root/valid.log"
done

assert_rejected() {
  local transformation=$1
  shift
  portable_jq "$@" "$transformation" "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
  if bash "$repository_root/gradle/verify-qodana-model.sh" \
    "$fixture_root/invalid.json" "$fixture_project" "$qodana_container_project_root" > "$fixture_root/invalid.log" 2>&1; then
    echo "Qodana model unexpectedly accepted: $transformation" >&2
    exit 1
  fi
}

for component_name in quality-component-benchmarks strata.quality.component-benchmarks; do
  assert_rejected '(.modules[] | select(.name == "component-benchmarks")).name = $name' --arg name "$component_name"
done

assert_rejected '(.modules[] | select(.name == "component-benchmarks")).name = "unrelated-benchmarks"'
assert_rejected '(.modules[] | select(.name == "integration-minecraft-fabric-1.10").contentEntries[0].sourceFolders) |= map(select(.path != "file://$PROJECT_DIR$/quality/component-benchmarks/src/workload/kotlin"))'

assert_rejected '.modules |= map(select(.name != "integration-minecraft-fabric-1.10"))'
assert_rejected '.modules |= map(select(.name != "runtime-minecraft-fabric-1.10"))'
assert_rejected '.modules |= map(select(.name != "docs"))'
assert_rejected '.modules |= map(select(.name != "examples-paper"))'
assert_rejected '(.modules[] | select(.name == "integration-minecraft-fabric-1.10").contentEntries[0].sourceFolders) |= map(select(.path != "file://$PROJECT_DIR$/examples/paper/src/shared/kotlin"))'
assert_rejected '(.modules[] | select(.name == "examples-paper")).name = "unexpected-paper-example"'
assert_rejected '.modules += [.modules[0]]'
assert_rejected '.modules += [(.modules[0] | .name = "runtime-minecraft-fabric-10.1")]'
assert_rejected '(.modules[] | select(.name == "integration-minecraft-fabric-1.10")).name = "integration-minecraft-fabric-10.1"'
assert_rejected '.modules = .modules[:-1]'
assert_rejected '.modules += [.modules[-1]]'
assert_rejected '.modules[-1].name = "minecraft-fonts-lwjgl-extra"'
assert_rejected '(.modules[] | select(.name == "docs")).name = "docs-extra"'
assert_rejected '.modules += [(.modules[] | select(.name == "docs") | .contentEntries[0].sourceFolders = [])]'
assert_rejected '(.modules[] | select(.name == "docs")).orderEntries |= map(select(.type != "SDK"))'
assert_rejected '.modules[-1].orderEntries |= map(select(.type != "SDK"))'
assert_rejected '.modules[-1].contentEntries[0].sourceFolders |= map(select(.type != "Source"))'
assert_rejected '.modules[-1].contentEntries[0].sourceFolders |= map(select(.type != "TestSource"))'
assert_rejected '.modules[-1].contentEntries[0].sourceFolders |= map(select(.type != "TestResource"))'
assert_rejected '
  def keyed:
    to_entries | map(.key |= tostring) | from_entries;
  .modules |= (
    map(
      .orderEntries |= keyed
      | .contentEntries |= (map(.sourceFolders |= keyed) | keyed)
    )
    | keyed
  )
'
grep -Fq 'modules must be a JSON array' "$fixture_root/invalid.log" || {
  echo 'The recursively object-shaped Qodana collections were rejected for the wrong reason.' >&2
  exit 1
}
assert_rejected '.modules[0].orderEntries |= (to_entries | map(.key |= tostring) | from_entries)'
grep -Fq 'modules[0].orderEntries must be a JSON array' "$fixture_root/invalid.log" || {
  echo 'The object-shaped Qodana orderEntries were rejected for the wrong reason.' >&2
  exit 1
}
assert_rejected '.modules[0].contentEntries |= (to_entries | map(.key |= tostring) | from_entries)'
grep -Fq 'modules[0].contentEntries must be a JSON array' "$fixture_root/invalid.log" || {
  echo 'The object-shaped Qodana contentEntries were rejected for the wrong reason.' >&2
  exit 1
}
assert_rejected '.modules[0].contentEntries[0].sourceFolders |= (to_entries | map(.key |= tostring) | from_entries)'
grep -Fq 'modules[0].contentEntries[0].sourceFolders must be a JSON array' "$fixture_root/invalid.log" || {
  echo 'The object-shaped Qodana sourceFolders were rejected for the wrong reason.' >&2
  exit 1
}
assert_rejected '(.modules[0].contentEntries[0].sourceFolders[0].path) += "\u0000"'
grep -Fq 'malformed source-folder identity, type, or path' "$fixture_root/invalid.log" || {
  echo 'The Qodana model source path containing NUL was rejected for the wrong reason.' >&2
  exit 1
}
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) |= map(select(.path != "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/lifecycle/common/src/main/kotlin"))'
for ui_root in input/screen-field input/gui-holder hud/float-delta hud/delta-tracker hud/gui-extractor hud/hud-extractor; do
  assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) |= map(select(.path != $sourcePath))' \
    --arg sourcePath "file://\$PROJECT_DIR\$/runtime/shared/minecraft-fabric/$ui_root/src/main/java"
  assert_rejected '(.modules[] | select(.name == "integration-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "Source", path: $sourcePath}]' \
    --arg sourcePath "file://\$PROJECT_DIR\$/runtime/shared/minecraft-fabric/$ui_root/src/main/java"
done
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/lifecycle/common/src/main/kotlin")).path = "file://$PROJECT_DIR$/api/src/main/kotlin"'
assert_rejected '.modules += [{name: "strata.misc", orderEntries: [{type: "SDK"}, {type: "Library"}, {type: "ModuleSource"}], contentEntries: [{sourceFolders: [{type: "Source", path: "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/lifecycle/common/src/main/kotlin"}]}]}]'
assert_rejected '.modules += [{name: "strata.misc", orderEntries: [{type: "SDK"}, {type: "Library"}, {type: "ModuleSource"}], contentEntries: [{sourceFolders: [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-unknown-helper/src/main/kotlin"}]}]}]'
assert_rejected '(.modules[-1].contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/kotlin")).path = "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/java"'
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.10/src/main/java")).path = "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/lifecycle/common/src/main/java"'
assert_rejected '(.modules[] | select(.name == "integration-minecraft-fabric-1.2").contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/integration/minecraft-fabric-1.2/src/gametest/kotlin")).path = "file://$PROJECT_DIR$/integration/minecraft-fabric-1.10/src/gametest/kotlin"'
assert_rejected '(.modules[-1].contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl/src/main/kotlin")).path = "file://$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl-shared/src/main/kotlin"'
assert_rejected '(.modules[] | select(.name == "integration-minecraft-fabric-9").contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/integration/minecraft-fabric-9/src/gametest26/java")).type = "Source"'
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.10/src/wrong/kotlin"}]'
assert_rejected '(.modules[] | select(.name == "docs").contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/scenarios/gui-extractor/src/gametest/kotlin")).path = "file://$PROJECT_DIR$/integration/minecraft-fabric-1.10/src/gametest/java"'
assert_rejected '(.modules[] | select(.name == "docs").contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/integration/shared/minecraft-fabric/scenarios/gui-extractor/src/gametest/kotlin")).type = "TestSource"'
assert_rejected '(.modules[] | select(.name == "docs").contentEntries[0].sourceFolders) += [{type: "Source", path: "file://$PROJECT_DIR$/integration/docs/src/extra/kotlin"}]'
assert_rejected '(.modules[] | select(.name == "integration-minecraft-fabric-1.2").contentEntries[0].sourceFolders) += [{type: "TestResource", path: "file://$PROJECT_DIR$/integration/minecraft-fabric-1.2/src/gametest/resources"}]'
assert_rejected '.modules += [{name: "strata.misc", orderEntries: [{type: "SDK"}, {type: "Library"}, {type: "ModuleSource"}], contentEntries: [{sourceFolders: [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.2/src/main/kotlin"}]}]}]'
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "TestSource", path: "file://$PROJECT_DIR$/integration/minecraft-fabric-1.10/src/gametest/java"}]'
assert_rejected '(.modules[] | select(.name == "integration-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl/src/main/kotlin"}]'
assert_rejected '(.modules[-1].contentEntries[0].sourceFolders) += [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.10/src/main/java"}]'
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "TestSource", path: "file://$PROJECT_DIR$/integration/minecraft-fabric-1.10"}]'
assert_rejected '(.modules[] | select(.name == "strata.runtime.minecraft-fabric-1_2").contentEntries[0].sourceFolders) += [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.10"}]'
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-999/src/extra"}]'
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "Source", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.2/src/extra"}]'
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "TestSource", path: "file://$PROJECT_DIR$/./integration/minecraft-fabric-1.10/src/gametest/java"}]'
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "TestSource", path: "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.10/../../integration/minecraft-fabric-1.10/src/gametest/java"}]'
assert_rejected \
  '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "TestSource", path: $sourcePath}]' \
  --arg sourcePath "file://$fixture_project/integration/minecraft-fabric-1.10/src/gametest/java"
if [[ "$fixture_project_file_path" != "$fixture_project" ]]; then
  assert_rejected \
    '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "TestSource", path: $sourcePath}]' \
    --arg sourcePath "file://$fixture_project_file_path/integration/minecraft-fabric-1.10/src/gametest/java"
  assert_rejected \
    '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "TestSource", path: $sourcePath}]' \
    --arg sourcePath "file:///$fixture_project_file_path/integration/minecraft-fabric-1.10/src/gametest/java"
fi
mkdir -p "$fixture_root/outside-model-source"
assert_rejected \
  '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "Source", path: $sourcePath}]' \
  --arg sourcePath "file://$fixture_root/outside-model-source"
assert_rejected \
  '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "Source", path: $sourcePath}]' \
  --arg sourcePath 'file:///data/project/runtime/shared/minecraft-fabric/lifecycle/common/src/main/kotlin'
grep -Fq 'source URL outside the repository' "$fixture_root/invalid.log" || {
  echo 'The container-root Modules.json source URL was not kept outside the host checkout.' >&2
  exit 1
}
assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "Source", path: "file://$PROJECT_DIR$"}]'

source_root_alias="$fixture_project/runtime/integration-owner-alias"
if ln -s '../integration/minecraft-fabric-1.10' "$source_root_alias" 2>/dev/null && [[ -L "$source_root_alias" ]]; then
  assert_rejected '(.modules[] | select(.name == "runtime-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type: "TestSource", path: "file://$PROJECT_DIR$/runtime/integration-owner-alias/src/gametest/java"}]'
  rm -f -- "$source_root_alias"
fi

assert_project_rejected() {
  local description=$1
  local candidate_model=${2:-"$fixture_root/Modules.json"}
  if bash "$repository_root/gradle/verify-qodana-model.sh" \
    "$candidate_model" "$fixture_project" "$qodana_container_project_root" > "$fixture_root/invalid.log" 2>&1; then
    echo "Qodana project inventory unexpectedly accepted $description." >&2
    exit 1
  fi
}

fixture_component_iml="$fixture_project/integration/minecraft-fabric-1.10/integration-minecraft-fabric-1.10.iml"
fixture_component_iml_backup="$fixture_root/integration-component-owner.iml"
cp -- "$fixture_component_iml" "$fixture_component_iml_backup"
for component_mutation in missing wrong-kind duplicate broader-root; do
  cp -- "$fixture_component_iml_backup" "$fixture_component_iml"
  case "$component_mutation" in
    missing)
      sed -i '\#quality/component-benchmarks/src/workload/kotlin#d' "$fixture_component_iml"
      portable_jq '(.modules[] | select(.name == "integration-minecraft-fabric-1.10").contentEntries[0].sourceFolders) |= map(select(.path != "file://$PROJECT_DIR$/quality/component-benchmarks/src/workload/kotlin"))' \
        "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
      ;;
    wrong-kind)
      sed -i '/quality\/component-benchmarks\/src\/workload\/kotlin/s/isTestSource="true"/isTestSource="false"/' "$fixture_component_iml"
      portable_jq '(.modules[] | select(.name == "integration-minecraft-fabric-1.10").contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/quality/component-benchmarks/src/workload/kotlin")).type = "Source"' \
        "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
      ;;
    duplicate)
      component_source_line=$(grep -F 'quality/component-benchmarks/src/workload/kotlin' "$fixture_component_iml")
      sed -i '/<\/content>/i\'"$component_source_line" "$fixture_component_iml"
      portable_jq '(.modules[] | select(.name == "integration-minecraft-fabric-1.10").contentEntries[0].sourceFolders) += [{type:"TestSource",path:"file://$PROJECT_DIR$/quality/component-benchmarks/src/workload/kotlin"}]' \
        "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
      ;;
    broader-root)
      sed -i 's#quality/component-benchmarks/src/workload/kotlin#quality/component-benchmarks/src/workload#' "$fixture_component_iml"
      portable_jq '(.modules[] | select(.name == "integration-minecraft-fabric-1.10").contentEntries[0].sourceFolders[] | select(.path == "file://$PROJECT_DIR$/quality/component-benchmarks/src/workload/kotlin")).path = "file://$PROJECT_DIR$/quality/component-benchmarks/src/workload"' \
        "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
      ;;
  esac
  assert_project_rejected "paired canonical component $component_mutation" "$fixture_root/invalid.json"
done
cp -- "$fixture_component_iml_backup" "$fixture_component_iml"

"$fixture_python" - "$fixture_root/Modules.json" "$fixture_root/invalid.json" <<'PY'
import pathlib
import sys

source = pathlib.Path(sys.argv[1]).read_bytes()
target = pathlib.Path(sys.argv[2])
needle = b"strata.runtime.minecraft-fabric-1_2"
if source.count(needle) != 1:
    raise SystemExit("The invalid UTF-8 fixture target was not unique.")
target.write_bytes(source.replace(needle, needle + b"\xff", 1))
PY
assert_project_rejected 'Qodana JSON containing an invalid UTF-8 byte' "$fixture_root/invalid.json"
grep -Fq 'not valid UTF-8 JSON' "$fixture_root/invalid.log" || {
  echo 'The invalid UTF-8 Qodana JSON was rejected for the wrong reason.' >&2
  exit 1
}

"$fixture_python" - "$fixture_root/Modules.json" "$fixture_root/invalid.json" <<'PY'
import pathlib
import sys

source = pathlib.Path(sys.argv[1]).read_bytes()
target = pathlib.Path(sys.argv[2])
needle = b'"strata.runtime.minecraft-fabric-1_2"'
replacement = b'"strata.runtime.minecraft-fabric-1_2\\udc00"'
if source.count(needle) != 1:
    raise SystemExit("The lone-surrogate fixture target was not unique.")
target.write_bytes(source.replace(needle, replacement, 1))
PY
assert_project_rejected 'Qodana JSON containing a lone surrogate escape' "$fixture_root/invalid.json"
grep -Fq 'contains a lone surrogate code point' "$fixture_root/invalid.log" || {
  echo 'The lone-surrogate Qodana JSON was rejected for the wrong reason.' >&2
  exit 1
}

"$fixture_python" - "$fixture_root/Modules.json" "$fixture_root/invalid.json" <<'PY'
import pathlib
import sys

source = pathlib.Path(sys.argv[1]).read_bytes()
target = pathlib.Path(sys.argv[2])
needle = b'"modules":'
replacement = b'"modules": [], "modules":'
if source.count(needle) != 1:
    raise SystemExit("The duplicate-key fixture target was not unique.")
target.write_bytes(source.replace(needle, replacement, 1))
PY
assert_project_rejected 'Qodana JSON containing a duplicate object key' "$fixture_root/invalid.json"
grep -Fq 'duplicate object key' "$fixture_root/invalid.log" || {
  echo 'The duplicate-key Qodana JSON was rejected for the wrong reason.' >&2
  exit 1
}

fixture_model_symlink="$fixture_root/Modules-symlink.json"
if ln -s "$fixture_root/Modules.json" "$fixture_model_symlink" 2>/dev/null && [[ -L "$fixture_model_symlink" ]]; then
  assert_project_rejected 'a symlinked Qodana project inventory' "$fixture_model_symlink"
  grep -Fq 'exact regular non-symlink file' "$fixture_root/invalid.log" || {
    echo 'The symlinked Qodana project inventory was rejected for the wrong reason.' >&2
    exit 1
  }
  rm -f -- "$fixture_model_symlink"
fi

fixture_runtime_iml="$fixture_project/runtime/minecraft-fabric-1.2/runtime-minecraft-fabric-1.2.iml"
fixture_iml_backup="$fixture_root/runtime-minecraft-fabric-1.2.iml"
cp -- "$fixture_runtime_iml" "$fixture_iml_backup"

set_absolute_iml_link() {
  local absolute_path=$1
  cp -- "$fixture_iml_backup" "$fixture_runtime_iml"
  sed -i \
    '/runtime\/minecraft-fabric-1.10\/src\/main\/java/s#file://[^"]*#file://'"$absolute_path"'#' \
    "$fixture_runtime_iml"
  grep -Fq "url = \"file://$absolute_path\"" "$fixture_runtime_iml" || {
    echo "The absolute IDEA module link fixture was not created: $absolute_path" >&2
    exit 1
  }
}

set_absolute_iml_link '/data/project/runtime/minecraft-fabric-1.10/src/main/java'
if bash "$repository_root/gradle/verify-qodana-model.sh" \
  "$fixture_root/Modules.json" "$fixture_project" > "$fixture_root/invalid.log" 2>&1; then
  echo 'Qodana model verification mapped the container checkout without an explicit trusted root.' >&2
  exit 1
fi
grep -Fq 'linked source path outside the repository' "$fixture_root/invalid.log" || {
  echo 'The untrusted container IDEA module link was rejected for the wrong reason.' >&2
  exit 1
}
bash "$repository_root/gradle/verify-qodana-model.sh" \
  "$fixture_root/Modules.json" "$fixture_project" "$qodana_container_project_root" > "$fixture_root/container-project-root.log"

if bash "$repository_root/gradle/verify-qodana-model.sh" \
  "$fixture_root/Modules.json" "$fixture_project" '/data/project2' > "$fixture_root/invalid.log" 2>&1; then
  echo 'Qodana model verification accepted an untrusted container project root.' >&2
  exit 1
fi
grep -Fq 'trusted Qodana container project root must be exactly /data/project' "$fixture_root/invalid.log" || {
  echo 'The untrusted container project root was rejected for the wrong reason.' >&2
  exit 1
}

set_absolute_iml_link '/data/project-escape/runtime/minecraft-fabric-1.10/src/main/java'
assert_project_rejected 'an IDEA module link under a similar container-root prefix'
grep -Fq 'linked source path outside the repository' "$fixture_root/invalid.log" || {
  echo 'The similar-prefix container IDEA module link was rejected for the wrong reason.' >&2
  exit 1
}

for noncanonical_container_path in \
  '/data/project/./runtime/minecraft-fabric-1.10/src/main/java' \
  '/data/project/../outside-model-source' \
  '/data/project/runtime/../runtime/minecraft-fabric-1.10/src/main/java' \
  '/data/project/runtime//minecraft-fabric-1.10/src/main/java'; do
  set_absolute_iml_link "$noncanonical_container_path"
  assert_project_rejected "a non-canonical container IDEA module link: $noncanonical_container_path"
  grep -Fq 'non-canonical container source URL' "$fixture_root/invalid.log" || {
    echo "The non-canonical container IDEA module link was rejected for the wrong reason: $noncanonical_container_path" >&2
    exit 1
  }
done

set_absolute_iml_link '/data/project'
assert_project_rejected 'the container checkout root as an IDEA module source'
grep -Fq 'entire repository as a linked source root' "$fixture_root/invalid.log" || {
  echo 'The container checkout root source was rejected for the wrong reason.' >&2
  exit 1
}

set_absolute_iml_link '/other/project/runtime/minecraft-fabric-1.10/src/main/java'
assert_project_rejected 'an IDEA module link under another absolute root'
grep -Fq 'linked source path outside the repository' "$fixture_root/invalid.log" || {
  echo 'The unrelated absolute IDEA module link was rejected for the wrong reason.' >&2
  exit 1
}

set_absolute_iml_link '/data/project/runtime/minecraft-fabric-1.2/src/main/kotlin'
assert_project_rejected 'a duplicate owned source root replacing a required linked root'
grep -Fq 'Qodana project modules do not exactly match' "$fixture_root/invalid.log" || {
  echo 'The duplicate owned source root was rejected for the wrong reason.' >&2
  exit 1
}

set_absolute_iml_link '/data/project/runtime/minecraft-fabric-1.10/src/main/java'
sed -i \
  '/runtime\/minecraft-fabric-1.10\/src\/main\/java/s#runtime/minecraft#runtime\\minecraft#' \
  "$fixture_runtime_iml"
grep -Fq 'runtime\minecraft-fabric-1.10' "$fixture_runtime_iml" || {
  echo 'The backslash container IDEA module link fixture was not created.' >&2
  exit 1
}
assert_project_rejected 'a backslash container IDEA module link'
grep -Fq 'unsupported backslash URL' "$fixture_root/invalid.log" || {
  echo 'The backslash container IDEA module link was rejected for the wrong reason.' >&2
  exit 1
}

set_absolute_iml_link '/data/project/runtime/minecraft-fabric-1.10/src/ma%69n/java'
assert_project_rejected 'a percent-encoded container IDEA module link'
grep -Fq 'unsupported percent-encoded URL' "$fixture_root/invalid.log" || {
  echo 'The percent-encoded container IDEA module link was rejected for the wrong reason.' >&2
  exit 1
}

container_inside_alias="$fixture_project/runtime/container-inside-alias"
if ln -s 'minecraft-fabric-1.10' "$container_inside_alias" 2>/dev/null && [[ -L "$container_inside_alias" ]]; then
  set_absolute_iml_link '/data/project/runtime/container-inside-alias/src/main/java'
  assert_project_rejected 'a container IDEA module link through an in-repository symlink'
  grep -Fq 'non-canonical container source URL' "$fixture_root/invalid.log" || {
    echo 'The in-repository symlink container link was rejected for the wrong reason.' >&2
    exit 1
  }
  rm -f -- "$container_inside_alias"

  # A compiler-shaped path must still resolve its intermediate directories.
  views="$fixture_project/qodana-analysis-sources"
  mkdir -p "$views" "$fixture_root/view-target/0123456789abcdef"
  ln -s "$fixture_root/view-target" "$views/0123456789ab"
  set_absolute_iml_link '/data/project/qodana-analysis-sources/0123456789ab/0123456789abcdef'
  assert_project_rejected 'a compiler source view with a symlinked parent'
  grep -Fq 'non-canonical container source URL' "$fixture_root/invalid.log" || {
    echo 'The compiler view alias was rejected for the wrong reason.' >&2
    exit 1
  }
  rm -f -- "$views/0123456789ab"
fi

container_outside_alias="$fixture_project/runtime/container-outside-alias"
if ln -s "$fixture_root/outside-model-source" "$container_outside_alias" 2>/dev/null && [[ -L "$container_outside_alias" ]]; then
  set_absolute_iml_link '/data/project/runtime/container-outside-alias'
  assert_project_rejected 'a container IDEA module link through a repository-escaping symlink'
  grep -Fq 'non-canonical container source URL' "$fixture_root/invalid.log" || {
    echo 'The repository-escaping symlink container link was rejected for the wrong reason.' >&2
    exit 1
  }
  rm -f -- "$container_outside_alias"
fi
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#name="NewModuleRootManager"#name="NotTheModuleRootManager"#' \
  "$fixture_runtime_iml"
assert_project_rejected 'source roots under a component with the wrong name'
grep -Fq 'expected exactly one direct unqualified NewModuleRootManager component but found 0' "$fixture_root/invalid.log" || {
  echo 'The wrong IDEA module component name was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  -e '/shared\/minecraft-fabric\/canvas\/common\/src\/main\/kotlin/d' \
  -e '/<\/component>/i\    <sourceFolder url="file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/kotlin" isTestSource="false"/>' \
  "$fixture_runtime_iml"
assert_project_rejected 'a sourceFolder outside the content element'
grep -Fq 'sourceFolder must be in the exact direct module/NewModuleRootManager/content/sourceFolder chain' "$fixture_root/invalid.log" || {
  echo 'The sourceFolder outside content was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i '/resources\/font-fixture\/src\/main\/kotlin/d' "$fixture_runtime_iml"
portable_jq '
  (
    .modules[]
    | select(.name == "strata.runtime.minecraft-fabric-1_2")
    | .contentEntries[0].sourceFolders
  ) |= map(select(.path != "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/resources/font-fixture/src/main/kotlin"))
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'paired IDEA and Qodana removal of a required runtime font Source' "$fixture_root/invalid.json"
grep -Fq 'must contain exactly one selected font Source: version=1.2 count=0' "$fixture_root/invalid.log" || {
  echo 'The paired removal of a required runtime font Source was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

mkdir -p "$fixture_root/outside/source"
sed -i \
  -e '/<\/content>/i\      <sourceFolder' \
  -e '/<\/content>/i\        url = "file://'"$fixture_root"'/outside/source"' \
  -e '/<\/content>/i\        isTestSource="false"/>' \
  "$fixture_runtime_iml"
assert_project_rejected 'a multiline absolute source root outside the repository'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin#file://'"$fixture_root"'/outside/source#' \
  "$fixture_runtime_iml"
assert_project_rejected 'an absolute source root outside the repository'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/shared\/minecraft-fabric\/canvas\/common\/src\/main\/kotlin/s/sourceFolder url=/sourceFolder data-url=/' \
  "$fixture_runtime_iml"
assert_project_rejected 'a source folder with a data-url attribute instead of url'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#url="file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin"#url="file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/kotlin" url="file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/kotlin"#' \
  "$fixture_runtime_iml"
assert_project_rejected 'a source folder with a duplicate url attribute'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/src\/main\/resources/s/type="java-resource"/datatype="java-test-resource"/' \
  "$fixture_runtime_iml"
portable_jq '
  (
    .modules[]
    | select(.name == "strata.runtime.minecraft-fabric-1_2")
    | .contentEntries[0].sourceFolders[]
    | select(.path == "file://$PROJECT_DIR$/runtime/minecraft-fabric-1.2/src/main/resources")
  ).type = "TestResource"
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'a source folder with a datatype attribute instead of type' "$fixture_root/invalid.json"
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/shared\/minecraft-fabric\/canvas\/common\/src\/main\/kotlin/s/isTestSource="false"/otherisTestSource="true"/' \
  "$fixture_runtime_iml"
portable_jq '
  (
    .modules[]
    | select(.name == "strata.runtime.minecraft-fabric-1_2")
    | .contentEntries[0].sourceFolders[]
    | select(.path == "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/canvas/common/src/main/kotlin")
  ).type = "TestSource"
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'a source folder with an otherisTestSource attribute instead of isTestSource' "$fixture_root/invalid.json"
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/src\/main\/resources/s/type="java-resource"/type="java-unknown-resource"/' \
  "$fixture_runtime_iml"
assert_project_rejected 'a source folder with an unsupported exact type value'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/shared\/minecraft-fabric\/canvas\/common\/src\/main\/kotlin/s/isTestSource="false"/isTestSource="maybe"/' \
  "$fixture_runtime_iml"
assert_project_rejected 'a source folder with an unsupported exact isTestSource value'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/src\/main\/resources/s/type="java-resource"/type="java-resource" isTestSource="false"/' \
  "$fixture_runtime_iml"
assert_project_rejected 'a source folder with both type and isTestSource attributes'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/shared\/minecraft-fabric\/canvas\/common\/src\/main\/kotlin/s/isTestSource="false"/isTestSource="false" isTestSource="false"/' \
  "$fixture_runtime_iml"
assert_project_rejected 'a source folder with a duplicate isTestSource attribute'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/src\/main\/resources/s/type="java-resource"/type="java-resource" type="java-resource"/' \
  "$fixture_runtime_iml"
assert_project_rejected 'a source folder with a duplicate exact type attribute'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/<\/content>/i\      <sourceFolder/>' \
  "$fixture_runtime_iml"
assert_project_rejected 'an extra zero-attribute sourceFolder element'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  -e 's#<module type=#<module xmlns:q="urn:strata:qodana-fixture" type=#' \
  -e '/<\/content>/i\      <q:sourceFolder/>' \
  "$fixture_runtime_iml"
assert_project_rejected 'a qualified sourceFolder element'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#<sourceFolder url="file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin" isTestSource="false"/>#<sourceFolder url="file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/kotlin" isTestSource="false" data=">" url="file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/kotlin" type="java-resource"/>#' \
  "$fixture_runtime_iml"
assert_project_rejected 'a quoted greater-than hiding duplicate url and simultaneous source-kind attributes'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#<sourceFolder url="file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin" isTestSource="false"/>#<sourceFolder url="file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/kotlin" isTestSource="false" data="\&gt;"/>#' \
  "$fixture_runtime_iml"
assert_project_rejected 'an entity-encoded greater-than in an unexpected sourceFolder attribute'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin#file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/%6botlin#' \
  "$fixture_runtime_iml"
assert_project_rejected 'a percent-encoded IML source URL'
grep -Fq 'unsupported percent-encoded URL' "$fixture_root/invalid.log" || {
  echo 'The percent-encoded IML source URL was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

for control_reference in 9 10 13; do
  sed -i \
    's#file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin#file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/kotlin\&\#'"$control_reference"';#' \
    "$fixture_runtime_iml"
  grep -Fq "kotlin&#$control_reference;" "$fixture_runtime_iml" || {
    echo "The entity-derived XML control character reference &#$control_reference; fixture was not created." >&2
    exit 1
  }
  assert_project_rejected "an entity-derived XML control character reference &#$control_reference; in an IML source URL"
  grep -Fq 'URL contains a control character' "$fixture_root/invalid.log" || {
    echo "The entity-derived IML URL control character reference &#$control_reference; was rejected for the wrong reason." >&2
    exit 1
  }
  cp -- "$fixture_iml_backup" "$fixture_runtime_iml"
done

sed -i \
  's#file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin#file://$MODULE_DIR$/../shared/minecraft-fabric/canvas/common/src/main/kotlin\&\#0;#' \
  "$fixture_runtime_iml"
grep -Fq 'kotlin&#0;' "$fixture_runtime_iml" || {
  echo 'The XML NUL character reference fixture was not created.' >&2
  exit 1
}
assert_project_rejected 'an XML NUL character reference in an IML source URL'
grep -Fq 'not well-formed XML' "$fixture_root/invalid.log" || {
  echo 'The XML NUL character reference was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin#file://$MODULE_DIR$/#' \
  "$fixture_runtime_iml"
assert_project_rejected 'the entire module directory as a source root'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#file://\$MODULE_DIR\$/../shared/minecraft-fabric/canvas/common/src/main/kotlin#file://'"$fixture_project_file_path"'#' \
  "$fixture_runtime_iml"
assert_project_rejected 'the entire repository as a linked source root'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#file://\$MODULE_DIR\$/src/main/kotlin#file://'"$fixture_project_file_path"'/runtime/minecraft-fabric-1.2/src/main/kotlin#' \
  "$fixture_runtime_iml"
bash "$repository_root/gradle/verify-qodana-model.sh" \
  "$fixture_root/Modules.json" "$fixture_project" "$qodana_container_project_root" > "$fixture_root/absolute-owned-source.log"
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#file://\$MODULE_DIR\$/src/main/kotlin#file:///data/project/runtime/minecraft-fabric-1.2/src/main/kotlin#' \
  "$fixture_runtime_iml"
bash "$repository_root/gradle/verify-qodana-model.sh" \
  "$fixture_root/Modules.json" "$fixture_project" "$qodana_container_project_root" > "$fixture_root/container-owned-source.log"
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#file://\$MODULE_DIR\$/src/main/kotlin#file://'"$fixture_project_file_path"'/runtime/minecraft-fabric-1.2/src/./main/kotlin#' \
  "$fixture_runtime_iml"
assert_project_rejected 'a non-canonical absolute URL for an owned source root'
grep -Fq 'non-canonical absolute source URL' "$fixture_root/invalid.log" || {
  echo 'The aliased absolute owned source root was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#<content url="file://\$MODULE_DIR\$/">#<content url="file://$MODULE_DIR$/wrong">#' \
  "$fixture_runtime_iml"
assert_project_rejected 'a module with the wrong content root'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#<content url="file://\$MODULE_DIR\$/">#<content otherurl="file://$MODULE_DIR$/">#' \
  "$fixture_runtime_iml"
assert_project_rejected 'a module content root with an otherurl attribute instead of url'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#<content url="file://\$MODULE_DIR\$/">#<content url="file://$MODULE_DIR$/" url="file://$MODULE_DIR$/">#' \
  "$fixture_runtime_iml"
assert_project_rejected 'a module content root with a duplicate url attribute'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  's#<content url="file://\$MODULE_DIR\$/">#<content url="file://$MODULE_DIR$/" data=">" url="file://$MODULE_DIR$/wrong">#' \
  "$fixture_runtime_iml"
assert_project_rejected 'a quoted greater-than hiding a duplicate content url attribute'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/<\/component>/i\    <content url="file://$MODULE_DIR$/"></content>' \
  "$fixture_runtime_iml"
assert_project_rejected 'a module with duplicate content roots'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  -e '/<\/component>/i\    <content' \
  -e '/<\/component>/i\      url = "file://$MODULE_DIR$/">' \
  -e '/<\/component>/i\    </content>' \
  "$fixture_runtime_iml"
assert_project_rejected 'a module with a multiline duplicate content root'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '/<\/component>/i\    <content/>' \
  "$fixture_runtime_iml"
assert_project_rejected 'an extra zero-attribute content element'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  -e 's#<module type=#<module xmlns:q="urn:strata:qodana-fixture" type=#' \
  -e '/<\/component>/i\    <q:content/>' \
  "$fixture_runtime_iml"
assert_project_rejected 'a qualified content element'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i '/<\/module>/d' "$fixture_runtime_iml"
assert_project_rejected 'malformed IDEA module XML'
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i \
  '1s#encoding="UTF-8"#encoding="UTF-16"#' \
  "$fixture_runtime_iml"
assert_project_rejected 'UTF-8 IDEA module bytes with a contradictory UTF-16 declaration'
grep -Fq 'XML declaration must be exactly version 1.0 with UTF-8 encoding' "$fixture_root/invalid.log" || {
  echo 'The contradictory IDEA module XML declaration was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

sed -i '1a\<!DOCTYPE module>' "$fixture_runtime_iml"
assert_project_rejected 'an IDEA module XML DOCTYPE declaration'
grep -Fq 'DOCTYPE declarations are not allowed' "$fixture_root/invalid.log" || {
  echo 'The IDEA module XML DOCTYPE was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

for utf_16_encoding in utf-16-le utf-16-be; do
  "$fixture_python" - "$fixture_runtime_iml" "$utf_16_encoding" <<'PY'
import pathlib
import sys

iml = pathlib.Path(sys.argv[1])
encoding = sys.argv[2]
xml = iml.read_text(encoding="utf-8")
xml = xml.replace('encoding="UTF-8"', 'encoding="UTF-16"', 1)
xml = xml.replace(
    "?>",
    '?>\n<!DOCTYPE module [<!ENTITY strataSource "src">]>',
    1,
)
xml = xml.replace("src/main/kotlin", "&strataSource;/main/kotlin", 1)
iml.write_bytes(xml.encode(encoding))
PY
  assert_project_rejected "a BOM-less $utf_16_encoding IDEA module with a DOCTYPE and entity reference"
  grep -Fq 'not valid UTF-8 XML: contains a NUL byte' "$fixture_root/invalid.log" || {
    echo "The BOM-less $utf_16_encoding IDEA module was rejected for the wrong reason." >&2
    exit 1
  }
  cp -- "$fixture_iml_backup" "$fixture_runtime_iml"
done

mv -- "$fixture_runtime_iml" "${fixture_runtime_iml%.iml}-unexpected.iml"
assert_project_rejected 'a module whose IML file has the wrong name'
mv -- "${fixture_runtime_iml%.iml}-unexpected.iml" "$fixture_runtime_iml"

rm -f -- "$fixture_runtime_iml"
if ln -s "$fixture_iml_backup" "$fixture_runtime_iml" 2>/dev/null && [[ -L "$fixture_runtime_iml" ]]; then
  assert_project_rejected 'a symlinked IML file'
fi
rm -f -- "$fixture_runtime_iml"
cp -- "$fixture_iml_backup" "$fixture_runtime_iml"

fixture_integration_iml="$fixture_project/integration/minecraft-fabric-1.2/integration-minecraft-fabric-1.2.iml"
fixture_integration_iml_backup="$fixture_root/integration-minecraft-fabric-1.2.iml"
cp -- "$fixture_integration_iml" "$fixture_integration_iml_backup"
sed -i '/isTestSource="true"/d' "$fixture_integration_iml"
portable_jq '
  (
    .modules[]
    | select(.name == "integration-minecraft-fabric-1.2")
    | .contentEntries[0].sourceFolders
  ) |= map(select(.type != "TestSource"))
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'paired IDEA and Qodana removal of every integration TestSource' "$fixture_root/invalid.json"
grep -Fq 'must contain at least one TestSource: version=1.2' "$fixture_root/invalid.log" || {
  echo 'The paired removal of every integration TestSource was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_integration_iml_backup" "$fixture_integration_iml"

fixture_docs_iml="$fixture_project/integration/docs/docs.iml"
fixture_docs_iml_backup="$fixture_root/docs.iml"
cp -- "$fixture_docs_iml" "$fixture_docs_iml_backup"

for docs_source_set in gametest screen-examples; do
  docs_source_suffix="shared/minecraft-fabric/scenarios/gui-extractor/src/$docs_source_set/kotlin"
  docs_source_path='file://$PROJECT_DIR$/integration/'"$docs_source_suffix"
  for docs_mutation in missing wrong-kind duplicate; do
    cp -- "$fixture_docs_iml_backup" "$fixture_docs_iml"
    case "$docs_mutation" in
      missing)
        sed -i "\#$docs_source_suffix#d" "$fixture_docs_iml"
        portable_jq --arg sourcePath "$docs_source_path" '
          (.modules[] | select(.name == "docs").contentEntries[0].sourceFolders) |= map(select(.path != $sourcePath))
        ' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
        docs_source_count=0
        docs_root_count=1
        ;;
      wrong-kind)
        sed -i "\#$docs_source_suffix#s/isTestSource=\"false\"/isTestSource=\"true\"/" "$fixture_docs_iml"
        portable_jq --arg sourcePath "$docs_source_path" '
          (.modules[] | select(.name == "docs").contentEntries[0].sourceFolders[] | select(.path == $sourcePath)).type = "TestSource"
        ' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
        docs_source_count=0
        docs_root_count=2
        ;;
      duplicate)
        sed -i "\#$docs_source_suffix#p" "$fixture_docs_iml"
        portable_jq --arg sourcePath "$docs_source_path" '
          (.modules[] | select(.name == "docs").contentEntries[0].sourceFolders) += [{type: "Source", path: $sourcePath}]
        ' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
        docs_source_count=2
        docs_root_count=3
        ;;
    esac
    assert_project_rejected "paired IDEA and Qodana $docs_mutation of the required documentation $docs_source_set Source" "$fixture_root/invalid.json"
    grep -Fq "must link exactly one showcase Source for each compiled root: path=$docs_source_path source=$docs_source_count total=$docs_root_count" "$fixture_root/invalid.log" || {
      echo "The paired documentation $docs_source_set $docs_mutation was rejected for the wrong reason." >&2
      exit 1
    }
  done
done
cp -- "$fixture_docs_iml_backup" "$fixture_docs_iml"

sed -i \
  '/<\/content>/i\      <sourceFolder url="file://$MODULE_DIR$/../minecraft-fabric-1.10/src/gametest/java" isTestSource="false"/>' \
  "$fixture_docs_iml"
portable_jq '
  (
    .modules[]
    | select(.name == "docs")
    | .contentEntries[0].sourceFolders
  ) += [
      {type: "Source", path: "file://$PROJECT_DIR$/integration/minecraft-fabric-1.10/src/gametest/java"}
    ]
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'paired IDEA and Qodana addition of an unrelated documentation target Source' "$fixture_root/invalid.json"
grep -Fq 'links a source root owned by another target' "$fixture_root/invalid.log" || {
  echo 'The paired unrelated documentation target Source was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_docs_iml_backup" "$fixture_docs_iml"

fixture_backend_iml="$fixture_project/runtime/minecraft-fonts-lwjgl/minecraft-fonts-lwjgl.iml"
fixture_backend_iml_backup="$fixture_root/minecraft-fonts-lwjgl.iml"
cp -- "$fixture_backend_iml" "$fixture_backend_iml_backup"

sed -i '/isTestSource="false"/d' "$fixture_backend_iml"
portable_jq '
  (.modules[-1].contentEntries[0].sourceFolders)
  |= map(select(.type != "Source"))
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'paired IDEA and Qodana removal of every CPU font backend Source' "$fixture_root/invalid.json"
grep -Fq 'must contain at least one Source and TestSource: source=0' "$fixture_root/invalid.log" || {
  echo 'The paired removal of every CPU font backend Source was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_backend_iml_backup" "$fixture_backend_iml"

sed -i '/isTestSource="true"/d' "$fixture_backend_iml"
portable_jq '
  (.modules[-1].contentEntries[0].sourceFolders)
  |= map(select(.type != "TestSource"))
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'paired IDEA and Qodana removal of every CPU font backend TestSource' "$fixture_root/invalid.json"
grep -Fq 'must contain at least one Source and TestSource: source=1 testSource=0' "$fixture_root/invalid.log" || {
  echo 'The paired removal of every CPU font backend TestSource was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_backend_iml_backup" "$fixture_backend_iml"

sed -i '/shared\/font-parity\/src\/gametest\/kotlin/d' "$fixture_backend_iml"
portable_jq '
  (.modules[-1].contentEntries[0].sourceFolders)
  |= map(select(.path != "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/kotlin"))
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'a font backend missing its parity TestSource from both IDEA and Qodana models' "$fixture_root/invalid.json"
grep -Fq 'must link exactly one parity TestSource and TestResource: source=0 resource=1 total=1' "$fixture_root/invalid.log" || {
  echo 'The paired omission of the font backend parity TestSource was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_backend_iml_backup" "$fixture_backend_iml"

sed -i '/shared\/font-parity\/src\/gametest\/resources/d' "$fixture_backend_iml"
portable_jq '
  (.modules[-1].contentEntries[0].sourceFolders)
  |= map(select(.path != "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/resources"))
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'a font backend missing its parity TestResource from both IDEA and Qodana models' "$fixture_root/invalid.json"
grep -Fq 'must link exactly one parity TestSource and TestResource: source=1 resource=0 total=1' "$fixture_root/invalid.log" || {
  echo 'The paired omission of the font backend parity TestResource was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_backend_iml_backup" "$fixture_backend_iml"

sed -i \
  -e '/shared\/font-parity\/src\/gametest\/kotlin/d' \
  -e '/shared\/font-parity\/src\/gametest\/resources/d' \
  "$fixture_backend_iml"
portable_jq '
  (.modules[-1].contentEntries[0].sourceFolders)
  |= map(
      select(
        .path != "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/kotlin"
        and .path != "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/resources"
      )
    )
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'a font backend missing both parity roots from both IDEA and Qodana models' "$fixture_root/invalid.json"
grep -Fq 'must link exactly one parity TestSource and TestResource: source=0 resource=0 total=0' "$fixture_root/invalid.log" || {
  echo 'The paired omission of both font backend parity roots was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_backend_iml_backup" "$fixture_backend_iml"

sed -i \
  -e '/shared\/font-parity\/src\/gametest\/kotlin/p' \
  -e '/shared\/font-parity\/src\/gametest\/resources/p' \
  "$fixture_backend_iml"
portable_jq '
  .modules[-1].contentEntries[0].sourceFolders += [
    {type: "TestSource", path: "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/kotlin"},
    {type: "TestResource", path: "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/resources"}
  ]
' "$fixture_root/Modules.json" > "$fixture_root/invalid.json"
assert_project_rejected 'duplicate font backend parity roots in both IDEA and Qodana models' "$fixture_root/invalid.json"
grep -Fq 'must link exactly one parity TestSource and TestResource: source=2 resource=2 total=4' "$fixture_root/invalid.log" || {
  echo 'The paired duplication of both font backend parity roots was rejected for the wrong reason.' >&2
  exit 1
}
cp -- "$fixture_backend_iml_backup" "$fixture_backend_iml"

mkdir -p "$fixture_project/runtime/minecraft-fabric-10.1"
printf '' > "$fixture_project/runtime/minecraft-fabric-10.1/build.gradle.kts"
if bash "$repository_root/gradle/verify-qodana-model.sh" \
  "$fixture_root/Modules.json" "$fixture_project" "$qodana_container_project_root" > "$fixture_root/invalid.log" 2>&1; then
  echo 'Qodana inventory unexpectedly accepted a runtime project without its integration owner.' >&2
  exit 1
fi
rm -f -- "$fixture_project/runtime/minecraft-fabric-10.1/build.gradle.kts"
rmdir "$fixture_project/runtime/minecraft-fabric-10.1"

mkdir -p \
  "$fixture_project/runtime/minecraft-fabric-latest" \
  "$fixture_project/integration/minecraft-fabric-latest"
printf '' > "$fixture_project/runtime/minecraft-fabric-latest/build.gradle.kts"
printf '' > "$fixture_project/integration/minecraft-fabric-latest/build.gradle.kts"
if bash "$repository_root/gradle/verify-qodana-model.sh" \
  "$fixture_root/Modules.json" "$fixture_project" "$qodana_container_project_root" > "$fixture_root/invalid.log" 2>&1; then
  echo 'Qodana inventory unexpectedly accepted nonnumeric Minecraft project owners.' >&2
  exit 1
fi

echo "Verified Qodana against a discovered ${#fixture_versions[@]}-version project inventory, exact owners, font backend names, SDKs, and owned and declared linked sources."
