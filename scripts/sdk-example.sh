#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/local-env.sh"
# Packaging the SDK and example in one reactor avoids reliance on a preinstalled artifact.
"$NEXUS_ROOT/scripts/mvn-local.sh" -f "$NEXUS_ROOT/pom.xml" -pl sdk/java,examples/sdk-usage -am package
exec "$JAVA_HOME/bin/java" -cp "$NEXUS_ROOT/examples/sdk-usage/target/classes:$NEXUS_ROOT/examples/sdk-usage/target/lib/*" \
  dev.nexus.examples.sdk.ManagementExample "${1:-http://127.0.0.1:9080/api/v1}" \
  "$NEXUS_ROOT/api/examples/orders-v1.json" "${2:-$NEXUS_ROOT/work/sdk-example-result.json}"
