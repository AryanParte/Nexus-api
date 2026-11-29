#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/local-env.sh"
if [[ ! -x "$NEXUS_ROOT/work/toolchains/node/node-v24.22.3-darwin-arm64/bin/node" ]]; then
  echo 'Run python3 scripts/bootstrap-local.py first.' >&2
  exit 1
fi
exec npm "$@"
