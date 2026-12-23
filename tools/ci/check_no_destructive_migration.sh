#!/usr/bin/env bash
# Room schemas must move forward with explicit Migration or autoMigrations.
# Destructive migration is banned because it deletes trade ledgers, caches and settings on update.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
FAIL=0

while IFS= read -r file; do
  [ -n "$file" ] || continue
  cleaned="$(grep -vE '^\s*(//|\*|/\*)' "$file" || true)"
  if printf '%s\n' "$cleaned" | grep -qE 'fallbackToDestructiveMigration'; then
    echo "FORBIDDEN destructive Room migration call in $file"
    FAIL=1
  fi
done < <(find "$ROOT" \
  \( -path "$ROOT/.gradle" -o -path "$ROOT/build" -o -path '*/build' -o -path "$ROOT/.git" \) -prune -o \
  -type f \( -name '*.kt' -o -name '*.java' \) -print | grep '/src/main/' || true)

if [ "$FAIL" -ne 0 ]; then
  echo "Destructive migration check FAILED"
  exit 1
fi

echo "Destructive migration check PASSED"
