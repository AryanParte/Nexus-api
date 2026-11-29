#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/local-env.sh"
exec python3 "$NEXUS_ROOT/scripts/verify-phase9.py"
