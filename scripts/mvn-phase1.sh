#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/toolchain-env.sh"
exec mvn -B -ntp "-Dmaven.repo.local=$NEXUS_MAVEN_REPO" "$@"
