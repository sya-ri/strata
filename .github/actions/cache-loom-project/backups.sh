#!/usr/bin/env bash

set -euo pipefail
shopt -s nullglob

# Loom requires a separate genSources backup for each named and processed JAR.
# Intermediary JARs never have backups. Skip saving if the producer has edited either copy.
loom="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/fabric-loom"
jars=(
  "$loom"/minecraftMaven/net/minecraft/minecraft-merged{,-deobf}/*/*.jar
  .gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-merged-*/*/*.jar
)
case "$1" in
  check)
    (( ${#jars[@]} )) || exit 0
    for jar in "${jars[@]}"; do
      if ! cmp -s -- "$jar" "$jar.backup"; then
        echo '::warning::Skipping the Loom cache because a backup is missing or different.'
        exit 0
      fi
    done
    echo 'identical=true' >> "$GITHUB_OUTPUT"
    ;;
  restore)
    for jar in "${jars[@]}"; do
      if [[ ! -e "$jar.backup" && ! -L "$jar.backup" ]]; then
        cp --reflink=auto -p -- "$jar" "$jar.backup"
      fi
    done
    ;;
  *) exit 2 ;;
esac
