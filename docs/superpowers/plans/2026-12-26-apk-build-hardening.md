# APK Build Hardening Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make Android CI fail when the generated APK is invalidly signed or does not use the exact signing certificate from the currently installed successful build.

**Architecture:** Keep the existing ZIP-based Gradle build and stable signing secrets. Pin the SHA-256 certificate fingerprint extracted from successful APK artifact #403 in `config/signing-cert.sha256`. A reusable Bash verifier compares the configured keystore and final APK against that pin using JDK `keytool` and Android `apksigner`.

**Tech Stack:** GitHub Actions, Bash, JDK 17 keytool, Android SDK Build Tools 35.0.0.

**Spec:** This plan and the agreed method-one scope in the current conversation.

## Global Constraints

- Keep repository `soleimani255-eng/TradeMaster-AI`.
- Work only on `hardening/apk-signature-verification-stack`; do not modify `main`.
- Preserve the existing applicationId, versioning, stable keystore, and signing secrets.
- The pinned SHA-256 fingerprint is the certificate extracted from successful APK artifact #403.
- Never print or commit keystore bytes, passwords, aliases, or private keys.
- Do not merge, publish a release, or deploy the Cloudflare Worker.
- Keep the existing Debug APK build behavior unchanged apart from stronger verification.

## Review Focus

- APK has no signer or an invalid signature — CI must fail before upload.
- APK is signed with a different certificate — CI must fail with a fingerprint mismatch.
- Keystore or alias is unavailable — CI must fail without exposing credentials.
- The pinned certificate file is missing, malformed, or changed — CI must fail.
- APK path or Android Build Tools are missing — CI must fail clearly.
- Valid APK signed with the pinned stable certificate — verification must pass.

---

### Task 1: Add a testable APK signing verifier

**Files:**
- Create: `scripts/verify-apk-signature.sh`
- Create: `config/signing-cert.sha256`
- Test: `scripts/tests/verify-apk-signature.test.sh`

**Interfaces:**
- Consumes: APK path, keystore path, keystore password, key alias, pinned fingerprint file; `ANDROID_HOME` and optional `ANDROID_BUILD_TOOLS_VERSION`.
- Produces: exit code 0 only when `apksigner verify` succeeds and the APK certificate and configured keystore both match the pinned fingerprint.

- [ ] **Step 1: Write tests first** for matching certificate, missing or changed pin file, APK certificate mismatch, and apksigner verification failure using temporary stub keytool/apksigner executables.
- [ ] **Step 2: Run the tests** and confirm they fail because the verifier does not yet support the pinned fingerprint file.
- [ ] **Step 3: Implement** `scripts/verify-apk-signature.sh` with strict shell mode, argument validation, no credential output, and exact SHA-256 comparison.
- [ ] **Step 4: Run the tests** and confirm all cases pass.
- [ ] **Step 5: Commit** the verifier, pin file, and tests.

### Task 2: Enforce verification in GitHub Actions

**Files:**
- Modify: `.github/workflows/build-apk.yml`

**Interfaces:**
- Consumes: `KEYSTORE_FILE` created by the existing stable-signing step and `config/signing-cert.sha256`.
- Produces: a workflow gate that must pass before `actions/upload-artifact`.

- [ ] **Step 1: Add** `hardening/apk-signature-verification-stack` to the workflow push branches.
- [ ] **Step 2: Run** verifier tests before the existing Kotlin tests/build and invoke the verifier before artifact upload.
- [ ] **Step 3: Run shell syntax checks and verifier tests.**
- [ ] **Step 4: Confirm** the branch workflow completes and the signature verification step passes.

## Final checks

- Confirm the APK artifact upload occurs only after successful signature verification.
- Confirm the main branch and existing PR #40 remain untouched.
- Keep the draft PR stacked on PR #40 until PR #40 is merged; do not merge either PR without user approval.
