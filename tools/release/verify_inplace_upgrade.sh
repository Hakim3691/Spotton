#!/usr/bin/env bash
# Phase 7/8 QA: in-place upgrade test on a connected device or emulator.
#
# usage: verify_inplace_upgrade.sh <release-N.apk> <release-N+1.apk>
#
# Steps:
#   1. Fresh-install release N, launch it, let it download and verify the ONNX model.
#   2. Snapshot the app-private data (files + databases) and the model file (sha256, mtime, size).
#   3. Install release N+1 over it with `adb install -r` (no uninstall).
#   4. Launch release N+1 and verify:
#        (a) install succeeded without INSTALL_FAILED_UPDATE_INCOMPATIBLE,
#        (b) app data is still present and unchanged,
#        (c) the .onnx model has the same mtime/size/sha256 and no .part file exists,
#            so 0 bytes were downloaded again.
#
# Data directory inspection needs either a debuggable build (`run-as`) or root adb (`adb root`
# on an emulator userdebug image). A non-debuggable release on a production device cannot be
# inspected this way and the script stops with an explicit message.
set -euo pipefail

PKG="com.daemonlogic.spotton"
APK_N="${1:?usage: verify_inplace_upgrade.sh <release-N.apk> <release-N+1.apk>}"
APK_N1="${2:?usage: verify_inplace_upgrade.sh <release-N.apk> <release-N+1.apk>}"
ADB="${ADB:-adb}"
MODEL_REL="files/models/chronos/chronos3-mini-c512-h64-int8.onnx"
LAUNCH_WAIT_SECONDS="${LAUNCH_WAIT_SECONDS:-30}"
MODEL_WAIT_SECONDS="${MODEL_WAIT_SECONDS:-300}"
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
BUILD_TOOLS="$(find "$SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -V | tail -1 || true)"
AAPT2="${AAPT2:-$BUILD_TOOLS/aapt2}"
APKSIGNER="${APKSIGNER:-$BUILD_TOOLS/apksigner}"

fail() {
  echo "UPGRADE TEST FAILED: $*" >&2
  exit 1
}

version_code() {
  "$AAPT2" dump badging "$1" | grep -m1 '^package:' | sed -E "s/^package:.* versionCode='([0-9]+)'.*/\1/"
}

signer_sha256() {
  "$APKSIGNER" verify --print-certs "$1" 2>/dev/null |
    sed -nE 's/^Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]+).*/\1/p' |
    head -1 | tr 'A-F' 'a-f'
}

[ -f "$APK_N" ] || fail "APK not found: $APK_N"
[ -f "$APK_N1" ] || fail "APK not found: $APK_N1"
[ "$("$ADB" get-state 2>/dev/null || true)" = "device" ] || fail "no adb device is connected"

VC_N="$(version_code "$APK_N")"
VC_N1="$(version_code "$APK_N1")"
[ "$VC_N1" -gt "$VC_N" ] || fail "release N+1 versionCode $VC_N1 is not greater than release N versionCode $VC_N"
CERT_N="$(signer_sha256 "$APK_N")"
CERT_N1="$(signer_sha256 "$APK_N1")"
[ -n "$CERT_N" ] && [ -n "$CERT_N1" ] || fail "both APKs must be signed with the release key"
[ "$CERT_N" = "$CERT_N1" ] || fail "signing certificate changed between releases: $CERT_N vs $CERT_N1"
echo "Pre-check PASS: versionCode $VC_N -> $VC_N1, same signing certificate $CERT_N"

# Pick the shell mode that can read the app-private data directory.
if "$ADB" shell "run-as $PKG true" >/dev/null 2>&1; then
  SHELL_MODE="run-as"
elif [ "$("$ADB" shell id -u 2>/dev/null | tr -d '\r')" = "0" ]; then
  SHELL_MODE="root"
else
  "$ADB" root >/dev/null 2>&1 || true
  if [ "$("$ADB" shell id -u 2>/dev/null | tr -d '\r')" = "0" ]; then
    SHELL_MODE="root"
  else
    fail "cannot read the app data directory. Use an emulator with 'adb root' or a debuggable QA build."
  fi
fi

app_shell() {
  if [ "$SHELL_MODE" = "run-as" ]; then
    "$ADB" shell "run-as $PKG sh -c '$1'"
  else
    "$ADB" shell "sh -c 'cd /data/data/$PKG 2>/dev/null || cd /data/user/0/$PKG; $1'"
  fi
}

launch_app() {
  "$ADB" shell "am force-stop $PKG" >/dev/null 2>&1 || true
  "$ADB" shell "monkey -p $PKG -c android.intent.category.LAUNCHER 1" >/dev/null
  sleep "$LAUNCH_WAIT_SECONDS"
}

snapshot_data() {
  # Existing files with their hashes. New files added by N+1 are allowed; changed or missing
  # files are not.
  app_shell "find files databases -type f ! -name '*.part' -exec sha256sum {} + 2>/dev/null | sort"
}

echo "Step 1: fresh install of release N (versionCode $VC_N)"
"$ADB" uninstall "$PKG" >/dev/null 2>&1 || true
"$ADB" install "$APK_N" >/dev/null || fail "release N did not install"
launch_app

echo "Waiting for the ONNX model download in release N (timeout ${MODEL_WAIT_SECONDS}s)"
deadline=$(( $(date +%s) + MODEL_WAIT_SECONDS ))
until app_shell "test -f $MODEL_REL" >/dev/null 2>&1; do
  [ "$(date +%s)" -lt "$deadline" ] || fail "model file was not downloaded: $MODEL_REL"
  sleep 5
done
sleep 5

MODEL_BEFORE="$(app_shell "stat -c '%Y %s' $MODEL_REL && sha256sum $MODEL_REL" | tr -d '\r')"
DATA_BEFORE="$(snapshot_data)"
[ -n "$DATA_BEFORE" ] || fail "no app data found before the upgrade"

echo "Step 2: install release N+1 (versionCode $VC_N1) in place with adb install -r"
INSTALL_OUT="$("$ADB" install -r "$APK_N1" 2>&1)" || {
  echo "$INSTALL_OUT" >&2
  fail "(a) in-place install failed"
}
if printf '%s' "$INSTALL_OUT" | grep -q 'INSTALL_FAILED_UPDATE_INCOMPATIBLE'; then
  fail "(a) INSTALL_FAILED_UPDATE_INCOMPATIBLE: signing key or applicationId changed"
fi
INSTALLED_VC="$("$ADB" shell dumpsys package "$PKG" | grep -m1 'versionCode=' | sed -E 's/.*versionCode=([0-9]+).*/\1/' | tr -d '\r')"
[ "$INSTALLED_VC" = "$VC_N1" ] || fail "(a) installed versionCode is $INSTALLED_VC, expected $VC_N1"
echo "  (a) PASS: install -r succeeded, versionCode $VC_N -> $INSTALLED_VC"

echo "Step 3: launch release N+1 and check data + model reuse"
launch_app
MODEL_AFTER="$(app_shell "stat -c '%Y %s' $MODEL_REL && sha256sum $MODEL_REL" | tr -d '\r')"
DATA_AFTER="$(snapshot_data)"

[ "$MODEL_AFTER" = "$MODEL_BEFORE" ] || fail "(c) model file changed after update: was [$MODEL_BEFORE], now [$MODEL_AFTER]"
app_shell "find files -name '*.part' | grep -q ." >/dev/null 2>&1 && fail "(c) a .part download file exists after the update"
echo "  (c) PASS: model reused, mtime/size/sha256 unchanged, 0 bytes downloaded"

while IFS= read -r line; do
  [ -n "$line" ] || continue
  printf '%s\n' "$DATA_AFTER" | grep -qxF "$line" || fail "(b) app data changed or missing after update: $line"
done <<< "$DATA_BEFORE"
echo "  (b) PASS: all pre-update app data files are present and unchanged"

echo "UPGRADE TEST PASSED"
