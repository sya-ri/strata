#!/usr/bin/env bash
# EGL and the optional software Vulkan stack come from the Ubuntu archive.
set -euo pipefail

packages=(libegl1 libegl-mesa0)
case "${1:-opengl}" in
  opengl) ;;
  vulkan) packages+=(mesa-vulkan-drivers libvulkan1 vulkan-tools) ;;
  *) echo 'Unknown client backend.' >&2; exit 1 ;;
esac

options=()
hosted=false
if [[ ${RUNNER_ENVIRONMENT:-} == github-hosted && ${RUNNER_OS:-} == Linux ]]; then
  # Keep the image's own retry policy for its mirror list.
  hosted=true
else
  options=(-o Acquire::Retries=3 -o Acquire::http::Timeout=30 -o Acquire::https::Timeout=30)
fi
if [[ -s /etc/apt/sources.list.d/ubuntu.sources ]]; then
  # Limit requests to Ubuntu without removing unrelated runner repositories.
  options+=(-o Dir::Etc::SourceList=/etc/apt/sources.list.d/ubuntu.sources -o Dir::Etc::SourceParts=-)
fi
sudo apt-get "${options[@]}" update --no-list-cleanup
install=(install --yes --no-install-recommends "${packages[@]}")
if [[ "$hosted" == true ]]; then
  # APT's inactivity timeout misses slow transfers. Bound only the download, never the unpack or configuration.
  status=0
  sudo timeout --kill-after=5s 40s apt-get "${options[@]}" --download-only "${install[@]}" || status=$?
  case "$status" in
    0) ;;
    124) python3 -B "$(dirname "$0")/select-ubuntu-mirror.py" --after-timeout ;;
    *) exit "$status" ;;
  esac
fi
sudo apt-get "${options[@]}" "${install[@]}"
