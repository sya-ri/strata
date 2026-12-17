#!/usr/bin/env bash
# Start the bounded native installation before the cache actions and join it before any client runs.
set -euo pipefail

state="$RUNNER_TEMP/strata-client-setup"
case "$1" in
  start)
    shift
    (( $# )) || exit 2
    (umask 077 && mkdir "$state")
    # Close the runner's pipes so the next step can start. Keep the runner's normal process tracking.
    (
      status=0
      timeout --kill-after=30s 570s "$@" || status=$?
      echo "$status" > "$state/pending"
      mv "$state/pending" "$state/status"
    ) </dev/null > "$state/log" 2>&1 &
    echo "$!" > "$state/pid"
    ;;
  wait)
    read -r pid < "$state/pid"
    while [[ ! -f "$state/status" ]] && kill -0 "$pid" 2>/dev/null; do
      sleep 0.25
    done
    cat "$state/log"
    if [[ ! -f "$state/status" ]]; then
      echo 'Client setup stopped without reporting an exit status.' >&2
      exit 1
    fi
    read -r status < "$state/status"
    exit "$status"
    ;;
  *) echo 'Expected start or wait.' >&2; exit 2 ;;
esac
