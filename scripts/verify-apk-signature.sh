#!/usr/bin/env bash
set -euo pipefail

if [[ "$#" -ne 4 ]]; then
  echo "Usage: verify-apk-signature.sh <apk-path> <keystore-path> <keystore-password> <key-alias>" >&2
  exit 2
fi

APK_PATH="$1"
KEYSTORE_PATH="$2"
KEYSTORE_PASSWORD="$3"
KEY_ALIAS="$4"
BUILD_TOOLS_VERSION="${ANDROID_BUILD_TOOLS_VERSION:-35.0.0}"

if [[ ! -s "$APK_PATH" ]]; then
  echo "ERROR: APK file is missing or empty." >&2
  exit 1
fi

if [[ ! -s "$KEYSTORE_PATH" ]]; then
  echo "ERROR: Signing keystore is missing or empty." >&2
  exit 1
fi

if [[ -z "${ANDROID_HOME:-}" ]]; then
  echo "ERROR: ANDROID_HOME is not configured." >&2
  exit 1
fi

APKSIGNER="$ANDROID_HOME/build-tools/$BUILD_TOOLS_VERSION/apksigner"
if [[ ! -x "$APKSIGNER" ]]; then
  echo "ERROR: apksigner not found or not executable: $APKSIGNER" >&2
  exit 1
fi

if ! command -v keytool >/dev/null 2>&1; then
  echo "ERROR: keytool is not available on PATH." >&2
  exit 1
fi

EXPECTED_CERT_SHA256="$(
  keytool -exportcert \
    -keystore "$KEYSTORE_PATH" \
    -storepass "$KEYSTORE_PASSWORD" \
    -alias "$KEY_ALIAS" \
    | sha256sum \
    | awk '{print toupper($1)}'
)"

if [[ ! "$EXPECTED_CERT_SHA256" =~ ^[0-9A-F]{64}$ ]]; then
  echo "ERROR: Could not calculate the stable keystore certificate fingerprint." >&2
  exit 1
fi

PINNED_CERT_SHA256="${ANDROID_SIGNING_CERT_SHA256:-}"
if [[ ! "$PINNED_CERT_SHA256" =~ ^[0-9A-Fa-f]{64}$ ]]; then
  echo "ERROR: GitHub repository variable ANDROID_SIGNING_CERT_SHA256 is missing or invalid." >&2
  echo "Current stable keystore SHA-256: $EXPECTED_CERT_SHA256" >&2
  echo "Set ANDROID_SIGNING_CERT_SHA256 to this fingerprint, then rerun the workflow." >&2
  exit 1
fi
PINNED_CERT_SHA256="$(printf '%s' "$PINNED_CERT_SHA256" | tr '[:lower:]' '[:upper:]')"

if [[ "$EXPECTED_CERT_SHA256" != "$PINNED_CERT_SHA256" ]]; then
  echo "ERROR: The configured keystore has changed from the pinned signing certificate." >&2
  echo "Pinned SHA-256:  $PINNED_CERT_SHA256" >&2
  echo "Keystore SHA-256: $EXPECTED_CERT_SHA256" >&2
  exit 1
fi

if ! APKSIGNER_OUTPUT="$("$APKSIGNER" verify --verbose --print-certs "$APK_PATH" 2>&1)"; then
  printf '%s\n' "$APKSIGNER_OUTPUT" >&2
  echo "ERROR: apksigner rejected the APK signature." >&2
  exit 1
fi

mapfile -t APK_CERT_SHA256S < <(
  printf '%s\n' "$APKSIGNER_OUTPUT" \
    | sed -nE 's/.*certificate SHA-256 digest:[[:space:]]*([[:xdigit:]:]+).*/\1/p' \
    | tr -d ':' \
    | tr '[:lower:]' '[:upper:]'
)

if [[ "${#APK_CERT_SHA256S[@]}" -ne 1 ]]; then
  echo "ERROR: Expected exactly one APK signer certificate; found ${#APK_CERT_SHA256S[@]}." >&2
  exit 1
fi

ACTUAL_CERT_SHA256="${APK_CERT_SHA256S[0]}"
if [[ ! "$ACTUAL_CERT_SHA256" =~ ^[0-9A-F]{64}$ ]]; then
  echo "ERROR: apksigner did not return a valid SHA-256 signer fingerprint." >&2
  exit 1
fi

if [[ "$ACTUAL_CERT_SHA256" != "$PINNED_CERT_SHA256" ]]; then
  echo "ERROR: APK signing certificate does not match the pinned stable certificate." >&2
  echo "Expected SHA-256: $PINNED_CERT_SHA256" >&2
  echo "Actual SHA-256:   $ACTUAL_CERT_SHA256" >&2
  exit 1
fi

echo "APK signature verified; stable certificate SHA-256 matches: $ACTUAL_CERT_SHA256"
