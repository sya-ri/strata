#!/usr/bin/env bash
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"
shellcheck .github/check-workflows.sh .github/actions/*/*.sh
pyflakes .github/actions/*/*.py
