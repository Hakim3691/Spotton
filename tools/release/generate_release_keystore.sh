#!/usr/bin/env bash
# Creates the ONE permanent Spotton release keystore and pins its certificate fingerprint.
#
# The keystore is written under keys/ (ignored by Git). NEVER commit it. Store the four
# values below as GitHub Actions repository secrets:
#   KEYSTORE_BASE64   = base64 of keys/spotton-release.jks (single line)
#   KEYSTORE_PASSWORD = store password
#   KEY_ALIAS         = key alias
#   KEY_PASSWORD      = key password
#
# The script also writes config/release-cert.sha256 (public fingerprint, safe to commit).
# It refuses to overwrite an existing keystore: the release key is permanent.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
KEY_DIR="${KEY_DIR:-$ROOT/keys}"
KEYSTORE_FILE="${KEYSTORE_FILE:-$KEY_DIR/spotton-release.jks}"
KEY_ALIAS="${KEY_ALIAS:-spotton-release}"
VALIDITY_DAYS="${VALIDITY_DAYS:-10000}"
KEYTOOL="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"

if [ -f "$KEYSTORE_FILE" ]; then
  echo "Refusing to replace the permanent release keystore at $KEYSTORE_FILE" >&2
  exit 1
fi

if [ -n "${KEYSTORE_PASSWORD:-}" ]; then
  STORE_PASSWORD="$KEYSTORE_PASSWORD"
else
  STORE_PASSWORD="$(openssl rand -base64 48 | tr -d '/+=\n' | cut -c1-32)"
fi
if [ -n "${KEY_PASSWORD:-}" ]; then
  KEY_PASS="$KEY_PASSWORD"
else
  KEY_PASS="$STORE_PASSWORD"
fi

umask 077
mkdir -p "$KEY_DIR"
chmod 700 "$KEY_DIR"

"$KEYTOOL" -genkeypair -v \
  -keystore "$KEYSTORE_FILE" \
  -storetype PKCS12 \
  -alias "$KEY_ALIAS" \
  -keyalg RSA -keysize 4096 \
  -validity "$VALIDITY_DAYS" \
  -storepass "$STORE_PASSWORD" \
  -keypass "$KEY_PASS" \
  -dname "CN=Daemonlogic, OU=Spotton, O=Daemonlogic, C=US"

chmod 600 "$KEYSTORE_FILE"

CERT_TEXT="$("$KEYTOOL" -list -v -keystore "$KEYSTORE_FILE" -alias "$KEY_ALIAS" -storepass "$STORE_PASSWORD")"
FINGERPRINT="$(printf '%s\n' "$CERT_TEXT" | sed -nE 's/^[[:space:]]*SHA256: ([0-9A-Fa-f:]+).*/\1/p' | head -1 | tr -d ':' | tr 'A-F' 'a-f')"
if ! printf '%s' "$FINGERPRINT" | grep -qE '^[0-9a-f]{64}$'; then
  echo "Could not read the X.509 SHA-256 fingerprint from keytool" >&2
  exit 1
fi
VALID_UNTIL="$(printf '%s\n' "$CERT_TEXT" | sed -nE 's/^Valid from: .* until: (.*)$/\1/p' | head -1)"

printf '%s\n' "$FINGERPRINT" > "$ROOT/config/release-cert.sha256"
base64 -w0 "$KEYSTORE_FILE" > "$KEY_DIR/spotton-release.jks.b64"
chmod 600 "$KEY_DIR/spotton-release.jks.b64"

SECRETS_FILE="$KEY_DIR/release-secrets.env"
{
  echo "KEY_ALIAS=$KEY_ALIAS"
  echo "KEYSTORE_PASSWORD=$STORE_PASSWORD"
  echo "KEY_PASSWORD=$KEY_PASS"
} > "$SECRETS_FILE"
chmod 600 "$SECRETS_FILE"

echo "Keystore created:        $KEYSTORE_FILE"
echo "Certificate SHA-256:     $FINGERPRINT"
echo "Certificate valid until: $VALID_UNTIL"
echo "Pinned fingerprint:      $ROOT/config/release-cert.sha256"
echo "Base64 (KEYSTORE_BASE64): $KEY_DIR/spotton-release.jks.b64"
echo "Passwords file:          $SECRETS_FILE"
echo
echo "Next steps (GitHub Actions repository secrets for Hakim3691/Spotton):"
echo "  KEYSTORE_BASE64   <- contents of $KEY_DIR/spotton-release.jks.b64"
echo "  KEYSTORE_PASSWORD <- value from $SECRETS_FILE"
echo "  KEY_ALIAS         <- $KEY_ALIAS"
echo "  KEY_PASSWORD      <- value from $SECRETS_FILE"
