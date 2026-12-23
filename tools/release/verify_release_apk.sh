#!/usr/bin/env bash
# Release publish gate.
#   1. applicationId must be exactly com.daemonlogic.spotton.
#   2. versionCode must be strictly greater than the previous published release.
#   3. The APK must be signed, and the signer certificate SHA-256 must match the pinned
#      fingerprint in config/release-cert.sha256.
#
# usage: verify_release_apk.sh <apk> [previous_version_code]
# env:   GITHUB_TOKEN (for the previous release lookup), GITHUB_REPOSITORY,
#        EXPECTED_CERT_SHA256_FILE, PREVIOUS_VERSION_CODE
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
APK="${1:?usage: verify_release_apk.sh <apk> [previous_version_code]}"
PREV_ARG="${2:-${PREVIOUS_VERSION_CODE:-}}"
EXPECTED_PACKAGE="com.daemonlogic.spotton"
PIN_FILE="${EXPECTED_CERT_SHA256_FILE:-$ROOT/config/release-cert.sha256}"
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
BUILD_TOOLS="$(find "$SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -V | tail -1 || true)"
AAPT2="${AAPT2:-$BUILD_TOOLS/aapt2}"
APKSIGNER="${APKSIGNER:-$BUILD_TOOLS/apksigner}"

fail() {
  echo "RELEASE GATE FAILED: $*" >&2
  exit 1
}

[ -f "$APK" ] || fail "APK not found: $APK"
[ -x "$AAPT2" ] || fail "aapt2 not found: $AAPT2"
[ -x "$APKSIGNER" ] || fail "apksigner not found: $APKSIGNER"
[ -f "$PIN_FILE" ] || fail "pinned certificate fingerprint missing: $PIN_FILE (run tools/release/generate_release_keystore.sh once)"
EXPECTED_CERT="$(tr -d '[:space:]:' < "$PIN_FILE" | tr 'A-F' 'a-f')"
printf '%s' "$EXPECTED_CERT" | grep -qE '^[0-9a-f]{64}$' || fail "pinned fingerprint in $PIN_FILE is not a SHA-256 hex digest"

BADGING="$("$AAPT2" dump badging "$APK")"
PACKAGE_LINE="$(printf '%s\n' "$BADGING" | grep -m1 '^package:')"
PACKAGE_NAME="$(printf '%s\n' "$PACKAGE_LINE" | sed -E "s/^package: name='([^']+)'.*/\1/")"
VERSION_CODE="$(printf '%s\n' "$PACKAGE_LINE" | sed -E "s/^package:.* versionCode='([0-9]+)'.*/\1/")"
VERSION_NAME="$(printf '%s\n' "$PACKAGE_LINE" | sed -E "s/^package:.* versionName='([^']+)'.*/\1/")"
[ "$PACKAGE_NAME" = "$EXPECTED_PACKAGE" ] || fail "applicationId is $PACKAGE_NAME, expected $EXPECTED_PACKAGE"
printf '%s' "$VERSION_CODE" | grep -qE '^[0-9]+$' || fail "could not read versionCode from $APK"

previous_version_code() {
  if [ -n "$PREV_ARG" ]; then
    printf '%s' "$PREV_ARG"
    return
  fi
  local repo="${GITHUB_REPOSITORY:-Hakim3691/Spotton}"
  local api="https://api.github.com/repos/${repo}/releases?per_page=50"
  local tmp
  tmp="$(mktemp -d)"
  local asset_url=""
  if [ -n "${GITHUB_TOKEN:-}" ]; then
    asset_url="$(curl -fsSL -H "Authorization: Bearer ${GITHUB_TOKEN}" -H "Accept: application/vnd.github+json" "$api" | python3 -c '
import json, sys
for release in json.load(sys.stdin):
    if release.get("draft"):
        continue
    for asset in release.get("assets", []):
        if asset["name"].endswith(".apk"):
            print(asset["browser_download_url"])
            sys.exit(0)
')" || true
  else
    asset_url="$(curl -fsSL -H "Accept: application/vnd.github+json" "$api" | python3 -c '
import json, sys
for release in json.load(sys.stdin):
    if release.get("draft"):
        continue
    for asset in release.get("assets", []):
        if asset["name"].endswith(".apk"):
            print(asset["browser_download_url"])
            sys.exit(0)
')" || true
  fi
  if [ -z "$asset_url" ]; then
    rm -rf "$tmp"
    printf '0'
    return
  fi
  curl -fsSL -o "$tmp/previous.apk" "$asset_url"
  "$AAPT2" dump badging "$tmp/previous.apk" | grep -m1 '^package:' | sed -E "s/^package:.* versionCode='([0-9]+)'.*/\1/"
  rm -rf "$tmp"
}

PREV="$(previous_version_code)"
printf '%s' "$PREV" | grep -qE '^[0-9]+$' || fail "could not read previous versionCode (got '$PREV')"
if [ "$VERSION_CODE" -le "$PREV" ]; then
  fail "versionCode $VERSION_CODE is not greater than previous release versionCode $PREV; bump version.properties"
fi

CERT_OUT="$("$APKSIGNER" verify --print-certs "$APK" 2>&1)" || {
  echo "$CERT_OUT" >&2
  fail "apksigner verify failed: APK is unsigned or the signature is invalid"
}
ACTUAL_CERT="$(printf '%s\n' "$CERT_OUT" | sed -nE 's/^Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]+).*/\1/p' | head -1 | tr 'A-F' 'a-f')"
[ -n "$ACTUAL_CERT" ] || fail "could not read the signer certificate from apksigner"
[ "$ACTUAL_CERT" = "$EXPECTED_CERT" ] || fail "signing certificate mismatch: APK $ACTUAL_CERT, pinned $EXPECTED_CERT"

echo "RELEASE GATE PASSED"
echo "  applicationId: $PACKAGE_NAME"
echo "  versionName:   $VERSION_NAME"
echo "  versionCode:   $VERSION_CODE (previous release: $PREV)"
echo "  cert SHA-256:  $ACTUAL_CERT"
