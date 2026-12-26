#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
VERIFIER="$ROOT_DIR/scripts/verify-apk-signature.sh"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

export ANDROID_HOME="$TMP_DIR/android-sdk"
export ANDROID_BUILD_TOOLS_VERSION="35.0.0"
export EXPECTED_CERT_SHA256
export ANDROID_SIGNING_CERT_SHA256
export APKSIGNER_MODE="valid"
mkdir -p "$ANDROID_HOME/build-tools/$ANDROID_BUILD_TOOLS_VERSION" "$TMP_DIR/bin"
APK="$TMP_DIR/sample.apk"
KEYSTORE="$TMP_DIR/stable.jks"
printf 'sample apk\n' > "$APK"
printf 'test keystore placeholder\n' > "$KEYSTORE"

EXPECTED_CERT_SHA256="$(printf 'stable-test-certificate' | sha256sum | awk '{print toupper($1)}')"
export ANDROID_SIGNING_CERT_SHA256="$EXPECTED_CERT_SHA256"

cat > "$TMP_DIR/bin/keytool" <<'STUB'
#!/usr/bin/env bash
printf 'stable-test-certificate'
STUB
chmod +x "$TMP_DIR/bin/keytool"

cat > "$ANDROID_HOME/build-tools/$ANDROID_BUILD_TOOLS_VERSION/apksigner" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
case "${APKSIGNER_MODE:-valid}" in
  invalid)
    echo "ERROR: APK signature verification failed" >&2
    exit 1
    ;;
  mismatch)
    echo "Signer #1 certificate SHA-256 digest: 0000000000000000000000000000000000000000000000000000000000000000"
    ;;
  *)
    echo "Verifies"
    echo "Signer #1 certificate SHA-256 digest: $EXPECTED_CERT_SHA256"
    ;;
esac
STUB
chmod +x "$ANDROID_HOME/build-tools/$ANDROID_BUILD_TOOLS_VERSION/apksigner"
export PATH="$TMP_DIR/bin:$PATH"

if ! bash "$VERIFIER" "$APK" "$KEYSTORE" "dummy-store-password" "dummy-alias"; then
  echo "FAIL: a valid APK signed with the configured certificate was rejected" >&2
  exit 1
fi

if env -u ANDROID_SIGNING_CERT_SHA256 bash "$VERIFIER" "$APK" "$KEYSTORE" "dummy-store-password" "dummy-alias" >/dev/null 2>&1; then
  echo "FAIL: a missing pinned certificate variable was accepted" >&2
  exit 1
fi

if ANDROID_SIGNING_CERT_SHA256=0000000000000000000000000000000000000000000000000000000000000000 bash "$VERIFIER" "$APK" "$KEYSTORE" "dummy-store-password" "dummy-alias" >/dev/null 2>&1; then
  echo "FAIL: a changed keystore certificate was accepted" >&2
  exit 1
fi

if APKSIGNER_MODE=mismatch bash "$VERIFIER" "$APK" "$KEYSTORE" "dummy-store-password" "dummy-alias" >/dev/null 2>&1; then
  echo "FAIL: a certificate mismatch was accepted" >&2
  exit 1
fi

if APKSIGNER_MODE=invalid bash "$VERIFIER" "$APK" "$KEYSTORE" "dummy-store-password" "dummy-alias" >/dev/null 2>&1; then
  echo "FAIL: an invalid APK signature was accepted" >&2
  exit 1
fi

echo "PASS: pinned certificate accepted; missing/changed pin, APK mismatch, and invalid signatures rejected."
