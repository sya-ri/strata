#!/usr/bin/env bash

set -euo pipefail

project_root=$(cd "$(dirname "$0")/.." && pwd)
cd "$project_root"

if [[ ( -f .idea/modules.xml || -f .idea/misc.xml ) && "${STRATA_QODANA_BOOTSTRAP:-false}" != "true" ]]; then
  echo 'Refusing to replace existing local IDEA metadata; run Qodana from a disposable checkout.' >&2
  exit 1
fi

inventory_directory=$(mktemp -d)
trap 'rm -rf -- "$inventory_directory"' EXIT
bash gradle/plan-minecraft-ci.sh "$project_root" "$inventory_directory" >/dev/null

qodana_python=''
for python_candidate in python3 python; do
  if command -v "$python_candidate" >/dev/null 2>&1 && \
    "$python_candidate" -c 'import tomllib' >/dev/null 2>&1; then
    qodana_python=$python_candidate
    break
  fi
done
[[ -n "$qodana_python" ]] || { echo 'Qodana IDEA preparation requires Python 3.11 or newer.' >&2; exit 1; }

project_jdk=$("$qodana_python" -B gradle/java-toolchains.py | tail -n 1)

# Gradle records absolute library paths in the IDEA model. Keep them stable on a cache hit.
if [[ "${RUNNER_ENVIRONMENT:-}" == github-hosted && -n "${RUNNER_TEMP:-}" &&
      "${GRADLE_RO_DEP_CACHE:-}" == "$RUNNER_TEMP/verification-dependencies" ]]; then
  shared="$GRADLE_RO_DEP_CACHE/modules-2"
  modules="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2"
  if [[ -d "$shared" && ! -L "$shared" && ! -e "$modules" && ! -L "$modules" ]]; then
    mkdir -p "${modules%/*}"
    cp -a -- "$shared" "$modules"
    unset GRADLE_RO_DEP_CACHE
  fi
fi

# Recreate the selected revision's source roots even when the IDE reuses indexes from an earlier scan.
mkdir -p build/qodana
rm -f -- build/qodana/declarations.json build/qodana/gradle.log build/qodana/gradle-first-attempt.log
# The declaration task already builds every JVM source set. The unqualified classes task also builds JS.
prepare_model() {
  bash ./gradlew \
    --console=plain \
    --no-daemon \
    --no-configure-on-demand \
    --project-prop=strata.completeIdeaModel=true \
    --system-prop=fabric.loom.ci=true \
    cleanIdea \
    :api:jvmJar :runtime:core:jvmJar :runtime:headless:jar :runtime:minecraft:jar :runtime:minecraft-fonts-lwjgl:jar \
    gametestClasses \
    idea qodanaDeclarationInventory qodanaKotlinModel 2>&1 | tee build/qodana/gradle.log
}

status=0
prepare_model || status=$?
if (( status != 0 )); then
  if [[ "${GITHUB_ACTIONS:-}" != true ]] || ! "$qodana_python" -B gradle/check-tool-throttling.py --check-event "${GITHUB_EVENT_NAME:-}" build/qodana/gradle.log; then
    exit "$status"
  fi
  mv build/qodana/gradle.log build/qodana/gradle-first-attempt.log
  rm -f -- build/qodana/declarations.json
  echo 'Dependency resolution was interrupted. Retrying model setup once in 60 seconds.'
  sleep 60
  prepare_model
fi
[[ -s build/qodana/declarations.json ]] || {
  echo 'Gradle did not recreate the declaration-derived JMH inventory.' >&2
  exit 1
}

"$qodana_python" gradle/prepare-qodana-project.py "$project_root" "$inventory_directory/minecraft-loom-projects.txt" "$project_jdk"
