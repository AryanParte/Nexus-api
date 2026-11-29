#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/toolchain-env.sh"
exec python3 "$NEXUS_ROOT/scripts/verify-phase1.py"
