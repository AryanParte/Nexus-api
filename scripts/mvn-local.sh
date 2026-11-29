#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/local-env.sh"
exec mvn -B -ntp "-Dmaven.repo.local=$NEXUS_MAVEN_REPO" "$@"
