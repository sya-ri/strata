#!/usr/bin/env bash

set -euo pipefail

project_root=$(cd "$(dirname "$0")/.." && pwd)
fixture_root=$(mktemp -d)
trap 'rm -rf -- "$fixture_root"' EXIT
# Never stage an outer workflow's real dependency cache in a fixture.
unset RUNNER_ENVIRONMENT

mkdir -p "$fixture_root/gradle" "$fixture_root/runtime/minecraft-fabric-1.21" \
  "$fixture_root/integration/minecraft-fabric-1.21" "$fixture_root/integration/docs"
cp "$project_root/gradle/prepare-qodana-idea-model.sh" \
  "$project_root/gradle/prepare-qodana-project.py" \
  "$project_root/gradle/plan-minecraft-ci.sh" \
  "$project_root/gradle/check-tool-throttling.py" \
  "$project_root/gradle/java-toolchains.py" "$fixture_root/gradle/"
printf '[versions]\njava-baseline = "17"\njava-current = "25"\n' > "$fixture_root/gradle/libs.versions.toml"
touch "$fixture_root/runtime/minecraft-fabric-1.21/build.gradle.kts" \
  "$fixture_root/integration/minecraft-fabric-1.21/build.gradle.kts"
printf 'dependsOn(":integration:minecraft-fabric-1.21:runClientGameTest")\n' > \
  "$fixture_root/integration/docs/build.gradle.kts"

cat > "$fixture_root/gradlew" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$@" >> gradle-arguments.txt
echo invocation >> gradle-invocations.txt
case "${EXPECT_CACHE:-}" in
  local) [[ -z "${GRADLE_RO_DEP_CACHE:-}" && -f "$GRADLE_USER_HOME/caches/modules-2/library.jar" ]] ;;
  shared) [[ -f "$GRADLE_RO_DEP_CACHE/modules-2/library.jar" ]] ;;
esac
[[ "${FAIL_COMPILATION:-false}" != true ]] || exit 23
if [[ "${BLOCK_READ:-}" == always || ( "${BLOCK_READ:-}" == once && ! -e blocked ) ]]; then
  touch blocked
  echo "Could not GET 'https://repo.maven.apache.org/maven2/org/example/file.jar'. Received status code 429 from server"
  exit 32
fi
if [[ -n "${BLOCK_CLASSPATH:-}" ]]; then
  cat <<'FAILURE'
> Task :integration:docs:compileKotlin FAILED
* What went wrong:
Execution failed for task ':integration:docs:compileKotlin'.
> Could not resolve all files for configuration ':integration:docs:compileClasspath'.
   > Could not GET 'https://repo.maven.apache.org/maven2/com/microsoft/playwright/playwright.pom'.
      > Received status code 429 from server: Too Many Requests
* Try:
FAILURE
  [[ "$BLOCK_CLASSPATH" != mixed ]] || echo 'e: Unresolved reference'
  exit 33
fi
if [[ "${OMIT_INVENTORY:-false}" != true ]]; then
  cat > build/qodana/declarations.json <<'JSON'
{"owners":[],"projects":[
  {"directory":"runtime/minecraft-fabric-1.21","iml":"runtime/minecraft-fabric-1.21/runtime-minecraft-fabric-1.21.iml"},
  {"directory":"integration/minecraft-fabric-1.21","iml":"integration/minecraft-fabric-1.21/integration-minecraft-fabric-1.21.iml"},
  {"directory":"runtime/minecraft-fonts-lwjgl","iml":"runtime/minecraft-fonts-lwjgl/minecraft-fonts-lwjgl.iml"},
  {"directory":"api","iml":"api/api.iml"}
]}
JSON
fi
cat > strata.ipr <<'XML'
<project>
  <component name="ProjectModuleManager">
    <modules>
      <module filepath="$PROJECT_DIR$/runtime/minecraft-fabric-1.21/runtime-minecraft-fabric-1.21.iml" fileurl="file://$PROJECT_DIR$/runtime/minecraft-fabric-1.21/runtime-minecraft-fabric-1.21.iml" />
      <module filepath="$PROJECT_DIR$/integration/minecraft-fabric-1.21/integration-minecraft-fabric-1.21.iml" fileurl="file://$PROJECT_DIR$/integration/minecraft-fabric-1.21/integration-minecraft-fabric-1.21.iml" />
      <module filepath="$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl/minecraft-fonts-lwjgl.iml" fileurl="file://$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl/minecraft-fonts-lwjgl.iml" />
      <module filepath="$PROJECT_DIR$/api/api.iml" fileurl="file://$PROJECT_DIR$/api/api.iml" />
      <module filepath="$PROJECT_DIR$/api/api.commonMain.iml" fileurl="file://$PROJECT_DIR$/api/api.commonMain.iml" />
    </modules>
  </component>
  <component languageLevel="JDK_25" name="ProjectRootManager" />
</project>
XML
SH

bash "$fixture_root/gradle/prepare-qodana-idea-model.sh"
[[ $(wc -l < "$fixture_root/gradle-invocations.txt") -eq 1 ]]
for argument in --console=plain --no-daemon --no-configure-on-demand \
  --project-prop=strata.completeIdeaModel=true --system-prop=fabric.loom.ci=true \
  cleanIdea :api:jvmJar :runtime:core:jvmJar :runtime:headless:jar :runtime:minecraft:jar \
  :runtime:minecraft-fonts-lwjgl:jar gametestClasses idea qodanaDeclarationInventory qodanaKotlinModel; do
  [[ $(grep -Fxc -- "$argument" "$fixture_root/gradle-arguments.txt") -eq 1 ]]
done
[[ $(wc -l < "$fixture_root/gradle-arguments.txt") -eq 15 ]]
[[ -s "$fixture_root/build/qodana/declarations.json" && -f "$fixture_root/build/qodana/gradle.log" ]]
grep -F 'runtime-minecraft-fabric-1.21.iml' "$fixture_root/.idea/modules.xml" >/dev/null
grep -F 'integration-minecraft-fabric-1.21.iml' "$fixture_root/.idea/modules.xml" >/dev/null
grep -F 'api.commonMain.iml' "$fixture_root/.idea/modules.xml" >/dev/null
grep -F 'jbr-25' "$fixture_root/.idea/misc.xml" >/dev/null
grep -F '<component name="EntryPointsManager">' "$fixture_root/.idea/misc.xml" >/dev/null
grep -F 'itemvalue="org.spongepowered.asm.mixin.Mixin"' "$fixture_root/.idea/misc.xml" >/dev/null
grep -F 'itemvalue="com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod"' "$fixture_root/.idea/misc.xml" >/dev/null
grep -F '<writeAnnotation name="org.spongepowered.asm.mixin.Shadow" />' "$fixture_root/.idea/misc.xml" >/dev/null

if bash "$fixture_root/gradle/prepare-qodana-idea-model.sh" > "$fixture_root/refusal.log" 2>&1; then
  echo 'Qodana bootstrap replaced a local IDEA model without authorization.' >&2
  exit 1
fi
[[ $(wc -l < "$fixture_root/gradle-invocations.txt") -eq 1 ]]
STRATA_QODANA_BOOTSTRAP=true bash "$fixture_root/gradle/prepare-qodana-idea-model.sh"
[[ $(wc -l < "$fixture_root/gradle-invocations.txt") -eq 2 ]]

if STRATA_QODANA_BOOTSTRAP=true OMIT_INVENTORY=true bash "$fixture_root/gradle/prepare-qodana-idea-model.sh" > "$fixture_root/missing-inventory.log" 2>&1; then
  echo 'Qodana bootstrap accepted a stale or missing declaration inventory.' >&2
  exit 1
fi
grep -Fq 'did not recreate the declaration-derived JMH inventory' "$fixture_root/missing-inventory.log"

rm -f -- "$fixture_root/.idea/modules.xml" "$fixture_root/strata.ipr"
if bash "$fixture_root/gradle/prepare-qodana-idea-model.sh" > "$fixture_root/misc-refusal.log" 2>&1; then
  echo 'Qodana bootstrap replaced local IDEA settings without authorization.' >&2
  exit 1
fi
grep -Fq 'Refusing to replace existing local IDEA metadata' "$fixture_root/misc-refusal.log"
status=0
STRATA_QODANA_BOOTSTRAP=true FAIL_COMPILATION=true bash "$fixture_root/gradle/prepare-qodana-idea-model.sh" || status=$?
[[ "$status" -eq 23 && ! -e "$fixture_root/.idea/modules.xml" && ! -e "$fixture_root/strata.ipr" ]]

# Exercise the real retry policy without sleeping or contacting a dependency service.
mkdir -p "$fixture_root/bin"
cat > "$fixture_root/bin/sleep" <<'SH'
#!/usr/bin/env bash
[[ "$1" == 60 ]]
SH
chmod +x "$fixture_root/bin/sleep"
export PATH="$fixture_root/bin:$PATH" GITHUB_ACTIONS=true STRATA_QODANA_BOOTSTRAP=true
before=$(wc -l < "$fixture_root/gradle-invocations.txt")
BLOCK_READ=once bash "$fixture_root/gradle/prepare-qodana-idea-model.sh"
[[ $(wc -l < "$fixture_root/gradle-invocations.txt") -eq $((before + 2)) ]]
grep -Fq 'Received status code 429' "$fixture_root/build/qodana/gradle-first-attempt.log"
status=0
BLOCK_READ=always bash "$fixture_root/gradle/prepare-qodana-idea-model.sh" || status=$?
[[ "$status" -eq 32 && $(wc -l < "$fixture_root/gradle-invocations.txt") -eq $((before + 4)) ]]

check_classpath_failure() {
  local before status=0
  before=$(wc -l < "$fixture_root/gradle-invocations.txt")
  GITHUB_EVENT_NAME=$1 BLOCK_CLASSPATH=$2 bash "$fixture_root/gradle/prepare-qodana-idea-model.sh" || status=$?
  [[ "$status" -eq 33 && $(wc -l < "$fixture_root/gradle-invocations.txt") -eq $((before + $3)) ]]
}
check_classpath_failure pull_request throttled 2
check_classpath_failure pull_request mixed 1
check_classpath_failure workflow_dispatch throttled 1

# A warm snapshot and a cold resolution must put the same library paths into the model.
(
  export RUNNER_TEMP="$fixture_root/runner" GRADLE_USER_HOME="$fixture_root/gradle home"
  export GRADLE_RO_DEP_CACHE="$RUNNER_TEMP/verification-dependencies" RUNNER_ENVIRONMENT=github-hosted
  shared="$GRADLE_RO_DEP_CACHE/modules-2"
  local_modules="$GRADLE_USER_HOME/caches/modules-2"
  mkdir -p "$shared"
  echo shared > "$shared/library.jar"
  EXPECT_CACHE=local bash "$fixture_root/gradle/prepare-qodana-idea-model.sh"
  cmp "$shared/library.jar" "$local_modules/library.jar"
  echo existing > "$local_modules/library.jar"
  EXPECT_CACHE=shared bash "$fixture_root/gradle/prepare-qodana-idea-model.sh"
  grep -Fxq existing "$local_modules/library.jar"
  grep -Fxq shared "$shared/library.jar"
  GRADLE_USER_HOME="$fixture_root/custom" RUNNER_ENVIRONMENT=self-hosted EXPECT_CACHE=shared \
    bash "$fixture_root/gradle/prepare-qodana-idea-model.sh"
  [[ ! -e "$fixture_root/custom/caches/modules-2" ]]
)

# The standalone analysis uses the controller policy while running the selected product's wrapper.
(
  mkdir -p "$fixture_root/analysis/build/qodana"
  cd "$fixture_root/analysis"
  cp ../gradlew .
  args=(-p build-logic :wrapper :pluginUnderTestMetadata)
  GITHUB_EVENT_NAME=pull_request BLOCK_READ=once bash "$project_root/gradle/ci-gradle.sh" "${args[@]}"
  [[ $(wc -l < gradle-invocations.txt) -eq 2 ]]
  diff -u <(printf '%s\n' "${args[@]}" "${args[@]}") gradle-arguments.txt
  status=0
  GITHUB_EVENT_NAME=pull_request FAIL_COMPILATION=true bash "$project_root/gradle/ci-gradle.sh" "${args[@]}" || status=$?
  [[ $status == 23 && $(wc -l < gradle-invocations.txt) -eq 3 ]]
)

# Exercise Pages from a tagged checkout with no retry policy of its own.
(
  mkdir -p "$fixture_root/product/build/qodana"
  cd "$fixture_root/product"
  cp ../gradlew .
  export GITHUB_EVENT_NAME=workflow_dispatch
  BLOCK_READ=once bash "$project_root/gradle/ci-gradle.sh" :integration:docs:checkDokkaPagesStaging
  [[ $(wc -l < gradle-invocations.txt) -eq 2 ]]
  grep -Fq 'Received status code 429' build/github-actions/gradle-first-attempt.log
  status=0
  BLOCK_CLASSPATH=throttled bash "$project_root/gradle/ci-gradle.sh" :integration:docs:checkDokkaPagesStaging || status=$?
  [[ "$status" -eq 33 && $(wc -l < gradle-invocations.txt) -eq 3 ]]
)

echo 'Verified Qodana bootstrap invocation and bounded retries, structured module preparation, daemon lifetime, local IDEA protection, and failure propagation.'
