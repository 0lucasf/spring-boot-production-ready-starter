#!/usr/bin/env bash
# Checks the local toolchain for this starter. Installs nothing.
set -euo pipefail
fail=0
if command -v java >/dev/null 2>&1; then
  version=$(java -version 2>&1 | head -1)
  echo "java: $version"
  case "$version" in *'"21.'*) ;; *) echo "WARNING: Java 21 LTS is required";; esac
else
  echo "ERROR: java not found (install a JDK 21, e.g. Eclipse Temurin)"; fail=1
fi
./mvnw -version | head -1 || fail=1
if command -v docker >/dev/null 2>&1; then
  echo "docker: $(docker --version)"
  docker compose version || echo "WARNING: docker compose plugin not found"
else
  echo "docker: not found (only needed for the Compose stack / real PostgreSQL)"
fi
[ -n "${DB_PASSWORD:-}" ] && echo "DB_PASSWORD: set" || echo "DB_PASSWORD: not set (required to run the app or Compose)"
exit $fail
