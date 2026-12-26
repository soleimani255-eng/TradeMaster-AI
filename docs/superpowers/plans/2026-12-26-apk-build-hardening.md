# APK Build Hardening Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the Android CI fail when the generated APK is invalidly signed or is signed by a certificate other than the certificate in the existing stable keystore.

**Architecture:** Keep the existing ZIP-based Gradle build and stable signing secrets. Add a small reusable verifier script that hashes the certificate exported from the configured keystore, runs Android's `apksigner verify` against the final APK, compares SHA-256 fingerprints, and requires the keystore and APK to match the independently pinned `ANDROID_SIGNING_CERT_SHA256` repository variable. Wire it into the existing workflow before artifact upload.

**Tech Stack:** GitHub Actions, Bash, JDK 17 keytool, Android SDK Build Tools 35.0.0.

**Spec:** This plan and the agreed method-one scope in the current conversation.

## Global Constraints

- Keep repository `soleimani255-eng/TradeMaster-AI`.
- Work only on `hardening/apk-signature-verification`; do not modify `main`.
- Preserve the existing applicationId, versioning, stable keystore, and signing secrets.
- Require repository variable `ANDROID_SIGNING_CERT_SHA256` as the independently pinned certificate identity.
- Never print or commit keystore bytes, passwords, aliases, or private keys.
- Do not merge, publish a release, or deploy the Cloudflare Worker.
- Keep the existing Debug APK build behavior unchanged apart from stronger verification.

## Review Focus

- APK has no signer or an invalid signature — CI must fail before upload.
- APK is signed with a different certificate — CI must fail with a fingerprint mismatch.
- Keystore or alias is unavailable — CI must fail without exposing credentials.
- The pinned certificate variable is missing or differs from the keystore — CI must fail and print only the non-secret certificate fingerprint needed for one-time setup.
- APK path or Android Build Tools are missing — CI must fail clearly.
- Valid APK signed with the configured stable certificate — verification must pass.

---

### Task 1: Add a testable APK signing verifier

**Files:**
- Create: `scripts/verify-apk-signature.sh`
- Test: `scripts/tests/verify-apk-signature.test.sh`

**Interfaces:**
- Consumes: APK path, keystore path, keystore password, key alias; `ANDROID_HOME` and optional `ANDROID_BUILD_TOOLS_VERSION`.
- Produces: exit code 0 only when `apksigner verify` succeeds and the APK certificate SHA-256 matches the certificate exported from the configured keystore.

- [ ] **Step 1: Write tests first** for matching certificate, mismatched certificate, and apksigner verification failure using temporary stub keytool/apksigner executables.
- [ ] **Step 2: Run the tests** and confirm they fail because the verifier does not yet exist.
- [ ] **Step 3: Implement** `scripts/verify-apk-signature.sh` with strict shell mode, argument validation, no credential output, and exact SHA-256 comparison.
- [ ] **Step 4: Run the tests** and confirm all three cases pass.
- [ ] **Step 5: Commit** as `add APK signing certificate verifier`.

### Task 2: Enforce verification in GitHub Actions

**Files:**
- Modify: `.github/workflows/build-apk.yml`

**Interfaces:**
- Consumes: `KEYSTORE_FILE` created by the existing stable-signing step and existing GitHub Actions signing secrets.
- Produces: a workflow gate that must pass before `actions/upload-artifact`.

- [ ] **Step 1: Add** `hardening/apk-signature-verification` to the workflow push branches.
- [ ] **Step 2: Replace/extend** the existing APK verification step to locate the built APK and invoke the verifier with the existing keystore and secrets.
- [ ] **Step 3: Run shell syntax checks and the verifier tests.**
- [ ] **Step 4: Commit** as `enforce stable APK signature verification in CI`.
- [ ] **Step 5: Confirm** the branch workflow completes and the signature verification step passes before opening a draft PR.

## Final checks

- Confirm the APK artifact upload occurs only after successful signature verification.
- Confirm the main branch and existing PR #40 remain untouched.
- Do not merge the draft PR.
