#!/usr/bin/env bash
# Rebuilds from a clean state and re-runs the fast test suite.
# Use after a broken local environment; touches no database volume.
set -euo pipefail
cd "$(dirname "$0")/.."
rm -rf target
./mvnw -B test
echo "Recovery OK: clean build and test suite green."
