#!/usr/bin/env bash
# EGL and the optional software Vulkan stack come from the Ubuntu archive.
set -euo pipefail

packages=(libegl1 libegl-mesa0)
case "${1:-opengl}" in
  opengl) ;;
  vulkan) packages+=(mesa-vulkan-drivers libvulkan1 vulkan-tools) ;;
  *) echo 'Unknown client backend.' >&2; exit 1 ;;
esac

options=(-o Acquire::Retries=3 -o Acquire::http::Timeout=30 -o Acquire::https::Timeout=30)
if [[ -s /etc/apt/sources.list.d/ubuntu.sources ]]; then
  # Keep unrelated runner repositories out of both requests without changing system configuration.
  options+=(-o Dir::Etc::SourceList=/etc/apt/sources.list.d/ubuntu.sources -o Dir::Etc::SourceParts=-)
fi
sudo apt-get "${options[@]}" update --no-list-cleanup
sudo apt-get "${options[@]}" install --yes --no-install-recommends "${packages[@]}"
