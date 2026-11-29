#!/usr/bin/env bash
# Source from bash. Dependencies and Maven downloads remain inside this workspace.
if [[ -z "${BASH_VERSION:-}" ]]; then
  echo 'Source this helper from bash, or use scripts/mvn-phase1.sh directly.' >&2
  return 1
fi
NEXUS_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NEXUS_JAVA_HOMES=("$NEXUS_ROOT"/work/toolchains/java/*/Contents/Home)
if [[ ! -x "${NEXUS_JAVA_HOMES[0]}/bin/java" ]]; then
  echo 'Run python3 scripts/bootstrap-phase1.py first.' >&2
  return 1
fi
export JAVA_HOME="${NEXUS_JAVA_HOMES[0]}"
export PATH="$JAVA_HOME/bin:$NEXUS_ROOT/work/toolchains/maven/apache-maven-3.9.11/bin:$PATH"
export NEXUS_OASDIFF="$NEXUS_ROOT/work/toolchains/oasdiff/oasdiff"
export OASDIFF_BIN="$NEXUS_OASDIFF"
export NEXUS_MAVEN_REPO="$NEXUS_ROOT/work/m2/repository"
