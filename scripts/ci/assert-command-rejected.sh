#!/usr/bin/env bash
# Usage: assert-command-rejected.sh <expected-message> -- <command...>
#
# Runs the command and REQUIRES BOTH conditions:
#   1. exit code != 0
#   2. combined output contains <expected-message>
# Either failure exits 1. This exists because the previous inline CI check
# used `set +e` and then ran `test` and `grep` as separate statements: if
# the exit-code test failed but grep succeeded, the step still passed
# (false positive found by independent audit).
set -uo pipefail

expected=${1:?usage: assert-command-rejected.sh <expected-message> -- <command...>}
shift
[ "${1:-}" = "--" ] || { echo "expected '--' before the command" >&2; exit 2; }
shift
[ "$#" -gt 0 ] || { echo "no command given" >&2; exit 2; }

out=$("$@" 2>&1)
code=$?
printf '%s\n' "$out" | tail -5

fail=0
if [ "$code" -eq 0 ]; then
  echo "FAIL: command exited 0; a non-zero exit code is required" >&2
  fail=1
fi
case "$out" in
  *"$expected"*) ;;
  *)
    echo "FAIL: expected message not found in output: $expected" >&2
    fail=1
    ;;
esac
[ "$fail" -eq 0 ] && echo "OK: rejected with exit $code and expected message"
exit "$fail"
