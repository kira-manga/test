# Current Android application and instrumentation packaging — 3 November 2026

Application/test production source: `3c85da09`. It includes the exact credential
entry correction, Android offline Ed25519 compatibility and omitted-entitlement
return rejection-history correction. Production source was unchanged during this
packaging operation. Subsequent changes require their own relevant verification.

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --console=plain
```

## Actual packaging and inspection results

- Both application and instrumentation assemblies completed **BUILD SUCCESSFUL**,
  exit 0. This invocation is a packaging result, not an instrumentation test run.
- Normal APK inspection passed for both artifacts: valid single matching **v2**
  signers, matching the existing local-testing certificate; zip alignment and
  16 KiB stored-native ZIP-entry alignment checks passed. ELF/runtime
  page-size compatibility was not qualified. This pair is v2-only; the retained
  earlier pair also carried v3. No key rotation occurred.
- Application: **31,886,680 bytes**, `com.ukkera.pos.local.testing`,
  version `0.1.0-local-testing`, minSdk24/targetSdk37, nondebuggable,
  launchable `com.ukkera.pos.android.MainActivity`. Native libraries cover
  arm64-v8a, armeabi-v7a, x86 and x86_64.
- Instrumentation: **2,515,340 bytes**, `com.ukkera.pos.local.testing.test`,
  debuggable; `androidx.test.runner.AndroidJUnitRunner` targets the actual
  `com.ukkera.pos.local.testing` application.
- Build configuration and artifact/signature/manifest/alignment review found no
  blocking packaging defect. Earlier protected artifacts and failure evidence
  remain unchanged.

## Verification limits

**Installation/runtime: NOT RUN for this refreshed pair.** Packaging does not
prove native setup/founding, authentication, current Master authorization,
API24+ operation, business effects, persistence/restart or admitted RPC. The
prior native company-founding failure and unknown original durable outcome remain
unresolved implementation work; no owner-ready prototype is claimed.

Implementation/delivery: [#55](https://github.com/ukkera/kmp-apps/issues/55),
[#43](https://github.com/ukkera/kmp-apps/issues/43). Installed verification
[#63](https://github.com/ukkera/kmp-apps/issues/63), owner acceptance
[#61](https://github.com/ukkera/kmp-apps/issues/61). Central work remains held.
Signing inputs, APK binaries and raw logs remain outside committed files.

---
## Earlier source-specific packaging record — not the current pair

# Android application and instrumentation packaging — 3 November 2026

Current application/test source: `4443bb736a92b02290de274a540285eefd1d0db9`.
Production source was unchanged during packaging and signing. This pair includes
shared exact credential entry and validation.

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --console=plain
```

## Current outcome

- The initial current-source attempt failed during dex processing with
  **Java heap space / GC thrashing**. Its original failure log is preserved.
- Retrying the same tasks after a targeted dex-heap correction completed
  **BUILD SUCCESSFUL**, exit 0. Application and instrumentation packaging passed.
  These are build results, not executed instrumentation tests.
- Both APKs were signed with the existing local-testing key. `apksigner verify`
  confirms valid, single v2 signers and matching application/test certificates.
  Both pass 4-byte zip alignment and 16 KiB native page-alignment inspection.
- Signed application: **31,920,814 bytes**, `com.ukkera.pos.local.testing`,
  version `0.1.0-local-testing`, minSdk24/targetSdk37, nondebuggable,
  launchable `com.ukkera.pos.android.MainActivity`.
- Signed instrumentation: **2,549,555 bytes**,
  `com.ukkera.pos.local.testing.test`, targeting the current application with
  `androidx.test.runner.AndroidJUnitRunner`; test APK is debuggable.
- Application native ABIs: arm64-v8a, armeabi-v7a, x86 and x86_64.

## Verification limits

**Installation and runtime execution: NOT RUN for this pair.** No startup,
native setup/enrollment/authentication, business, persistence/restart or admitted
RPC result is claimed. Packaging and minSdk inspection do not prove full API24+
operation, repair the earlier native setup crash or establish an owner-ready POS.

Device campaign: [#63](https://github.com/ukkera/kmp-apps/issues/63).
Implementation/delivery: [#55](https://github.com/ukkera/kmp-apps/issues/55),
[#43](https://github.com/ukkera/kmp-apps/issues/43). Owner acceptance remains
[#61](https://github.com/ukkera/kmp-apps/issues/61); central work remains held.
Signing material, APK binaries and raw build logs remain outside committed files.

## Retained earlier outcome

The dated result below is retained, not a description of the current pair.

# Earlier application-only checkpoint — 79c177f

Application source: `79c177fed4c3b073bf31d099e5e52b189f5053b8`.
Production source was unchanged during this build. Later credential-entry changes
are **not** included in this APK.

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --console=plain
```

### Actual outcomes

- Application `assembleLocalTesting` **succeeded**. The application APK is
  31,886,428 bytes; `apksigner verify` confirms one valid v2 signer.
- Android manifest inspection confirms `com.ukkera.pos.local.testing`,
  version `0.1.0-local-testing`, minSdk24, targetSdk37, a nondebuggable application
  and `com.ukkera.pos.android.MainActivity` as its launchable activity.
- Instrumentation Kotlin compilation completed, but the overall build **failed**
  during instrumentation dex packaging: “Gradle build daemon disappeared
  unexpectedly.” No new instrumentation APK or matching current pair is claimed.
- No source compilation error was reported. The failed packaging attempt is not
  a passing build/test result; its original log remains retained separately.

### Verification limits

Installation, launch, native setup/enrollment/authentication, real business
operations, persistence/restart and admitted RPC are **NOT RUN on this APK**.
Packaging/minSdk declaration does not establish complete API24+ operation,
repair the earlier native setup failure, or deliver an owner-ready prototype.

The next relevant packaging checkpoint must finish instrumentation packaging
and identify its actual application source. Existing older instrumentation
outputs must not be described as new artifacts from this failed attempt.
Device campaign: [#63](https://github.com/ukkera/kmp-apps/issues/63).
Implementation/delivery: [#55](https://github.com/ukkera/kmp-apps/issues/55),
[#43](https://github.com/ukkera/kmp-apps/issues/43). Owner acceptance remains
[#61](https://github.com/ukkera/kmp-apps/issues/61); central work remains held.

Signing material, binaries and raw build logs are not committed.

## Later source change

The [offline Ed25519 compatibility correction](../android-offline-signature-20261103/README.md)
was implemented after this production revision. This signed pair does not include
it; its successful host checks do not qualify these APKs or replace device runs.
