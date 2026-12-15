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
if [[ ${RUNNER_ENVIRONMENT:-} == github-hosted && -s /etc/apt/apt-mirrors.txt ]]; then
  # Keep the runner's own retry policy for its mirror list.
  python3 -B "$(dirname "$0")/select-ubuntu-mirror.py"
else
  options=(-o Acquire::Retries=3 -o Acquire::http::Timeout=30 -o Acquire::https::Timeout=30)
fi
if [[ -s /etc/apt/sources.list.d/ubuntu.sources ]]; then
  # Limit both requests to Ubuntu without removing unrelated runner repositories.
  options+=(-o Dir::Etc::SourceList=/etc/apt/sources.list.d/ubuntu.sources -o Dir::Etc::SourceParts=-)
fi
sudo apt-get "${options[@]}" update --no-list-cleanup
sudo apt-get "${options[@]}" install --yes --no-install-recommends "${packages[@]}"
