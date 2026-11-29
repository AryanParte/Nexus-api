#!/usr/bin/env bash
# Internal helper: source from Bash, or use the executable wrappers.
if [[ -z "${BASH_VERSION:-}" ]]; then
  echo 'Use the executable wrappers, or source this file from Bash.' >&2
  return 1
fi
NEXUS_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NEXUS_JDK_CANDIDATES=("$NEXUS_ROOT"/work/toolchains/java/*/Contents/Home)
if [[ ! -x "${NEXUS_JDK_CANDIDATES[0]}/bin/java" ]]; then
  echo 'Run python3 scripts/bootstrap-local.py first.' >&2
  return 1
fi
export JAVA_HOME="${NEXUS_JDK_CANDIDATES[0]}"
export PATH="$NEXUS_ROOT/work/toolchains/node/node-v24.22.3-darwin-arm64/bin:$JAVA_HOME/bin:$NEXUS_ROOT/work/toolchains/maven/apache-maven-3.9.11/bin:$PATH"
export MAVEN_USER_HOME="$NEXUS_ROOT/work/m2"
export NEXUS_MAVEN_REPO="$MAVEN_USER_HOME/repository"
export npm_config_cache="$NEXUS_ROOT/work/npm-cache"
export npm_config_fund=false
export npm_config_audit=false
export PLAYWRIGHT_BROWSERS_PATH="$NEXUS_ROOT/work/playwright-browsers"
if [[ -z "${DOCKER_HOST:-}" ]] && command -v docker >/dev/null 2>&1; then
  DOCKER_HOST="$(docker context inspect --format '{{.Endpoints.docker.Host}}' 2>/dev/null || true)"
  export DOCKER_HOST
fi

export NEXUS_OASDIFF_PATH="${NEXUS_OASDIFF_PATH:-$NEXUS_ROOT/work/toolchains/oasdiff/oasdiff}"
