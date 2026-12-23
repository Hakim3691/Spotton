#!/usr/bin/env bash
# Fail if a signing keystore or its encoded form is tracked by Git.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"

TRACKED="$(git ls-files | grep -Ei '\.(jks|keystore|p12|pfx|b64)$' || true)"
if [ -n "$TRACKED" ]; then
  echo "FORBIDDEN: signing key files are tracked by Git:"
  echo "$TRACKED"
  echo "Signing key scan FAILED"
  exit 1
fi

echo "Signing key scan PASSED"
