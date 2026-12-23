#!/usr/bin/env bash
# Static guard: Binance API credentials must never be persisted or logged.
# Scans main source sets for forbidden persistence and logging patterns.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
FAIL=0

is_scannable() {
  case "$1" in
    */src/main/*) return 0 ;;
    *) return 1 ;;
  esac
}

check_dir() {
  local dir="$1"
  [ -d "$dir" ] || return 0
  while IFS= read -r file; do
    is_scannable "$file" || continue
    case "$file" in
      *.kt|*.java|*.xml) ;;
      *) continue ;;
    esac
    local cleaned
    cleaned="$(grep -vE '^\s*(//|\*|/\*)' "$file" || true)"

    if echo "$cleaned" | grep -qE 'apiKey|apiSecret|api_key|api_secret|secretKey|binanceKey|binanceSecret'; then
      # BuildConfig / test-only config is not persistence; still require an explicit allow marker.
      if echo "$cleaned" | grep -qE '@PersistedCredentialAllow'; then
        :
      else
        if echo "$cleaned" | grep -qE '@Entity|@Database|@Dao|@ColumnInfo|@PrimaryKey|SharedPreferences|getSharedPreferences|EncryptedSharedPreferences|DataStore|preferencesDataStore|putString|Log\.|println|Timber|printStackTrace'; then
          echo "FORBIDDEN credential persistence/logging pattern in $file"
          FAIL=1
        fi
      fi
    fi
  done < <(find "$dir" -type f \( -name '*.kt' -o -name '*.java' -o -name '*.xml' \) 2>/dev/null)
}

for module in app core-domain core-data core-binance core-ml core-storage; do
  check_dir "$ROOT/$module/src/main"
done

if [ "$FAIL" -ne 0 ]; then
  echo "Zero-persistence check FAILED"
  exit 1
fi

echo "Zero-persistence check PASSED"
