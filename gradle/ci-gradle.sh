#!/usr/bin/env bash
# Retry only isolated dependency failures, with stricter admission outside pull requests.
set -euo pipefail

if [[ ${GITHUB_ACTIONS:-} != true ]]; then
  exec bash ./gradlew "$@"
fi

mkdir -p build/github-actions
log=build/github-actions/gradle.log
status=0
bash ./gradlew "$@" 2>&1 | tee "$log" || status=$?
if (( status == 0 )); then
  exit 0
fi
interpreter=python3
if [[ ${RUNNER_OS:-} == Windows ]]; then
  interpreter=python
fi
# A tagged Pages checkout may predate this controller and its retry policy.
if ! "$interpreter" -B "$(dirname "$0")/check-tool-throttling.py" --check-event "${GITHUB_EVENT_NAME:-}" "$log"; then
  exit "$status"
fi
mv "$log" build/github-actions/gradle-first-attempt.log
echo 'Dependency resolution was interrupted. Retrying the Gradle check once in 60 seconds.'
sleep 60
bash ./gradlew "$@" 2>&1 | tee "$log"
