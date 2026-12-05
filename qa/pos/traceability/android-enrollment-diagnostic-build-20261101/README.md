# Android enrollment diagnostic build — 1 November 2026

**Assembly/signature inspection PASS; runtime diagnosis NOT_RUN on these artifacts.**

Tested source: base `24299ad94d0d3595daca48f5fac896a4d14a3dd4`, plus the
five production-file changes committed with this record, **before** the later
two-line bilingual receipt-success wording correction. The packaged receipt
workflow is Git blob `6eb2a50`; the later `86c374f` wording is not in these APKs.
All other production changes match. They include the shared receipt batch editor
and the Android enrollment breadcrumb described below.
The earlier [signed build](../android-current-build-20261101/README.md) is preserved
as a different, source-specific artifact checkpoint.

## Actual build and artifact inspection

```sh
./gradlew :apps:android:l8DexDesugarLibLocalTesting --offline --console=plain
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --offline --console=plain
```

Both final commands completed successfully. Two earlier packaging attempts failed
before installation; those failures are retained and are not application runtime
results. Ordinary reusable Gradle outputs were used; no security check was bypassed.

Both APKs passed `apksigner verify`, have matching valid v2 signatures compatible
with the previous testing pair, and declare minSdk24/targetSdk37. The application
is nondebuggable; the test APK is debuggable. Its AndroidJUnitRunner targets
`com.ukkera.pos.local.testing`. The application DEX contains `NO_BACKUP_LSTAT`.

| Artifact | Application | Runtime tests |
|---|---|---|
| Package | `com.ukkera.pos.local.testing` | `com.ukkera.pos.local.testing.test` |
| Bytes | 28,972,300 | 2,515,148 |
| SHA-256 | `e97ca581f458b9fe9351ad2deef38a6f559b397eac8d2305b2c1fbff83a73e64` | `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a` |

The test APK legitimately remains byte-identical after successful assembly.
APK binaries and private signing material are not committed.

## Reviewed diagnostic change

`apps/pos/core/security/src/androidMain/kotlin/com/ukkera/pos/security/AndroidSelfOwnedEnrollmentSource.kt`
now reports only a fixed native stage and numeric errno when the existing
no-backup ancestry `lstat` fails. It does not disclose a path, identity, credential
or exception contents. Logging failure still reaches the same `STATE_UNCERTAIN`
refusal. Source review accepted the change: no creating getter, repair, retry,
key replacement, cleanup or security-policy change was introduced.

This is **diagnostic instrumentation, not a runtime fix**. The retained API24
guest has no established prior KEY_READY origin. The previous existing-only
startup failure cannot become a recovery pass merely because an APK is installed.
Numeric errno and the underlying ancestry cause remain undiagnosed at this build
checkpoint. [Prior API24 outcome](../android-api24-compatibility-20261031/README.md)
and [API31 framework failures](../android-api31-native-runtime-20261031/README.md)
remain separate, unchanged evidence.

Installation, startup, native setup/enrollment/authentication, business persistence,
restart and admitted RPC are NOT_RUN on this pair at this checkpoint. No full
API24+ compatibility, Feature closure or owner-ready application is established.
Owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61);
central implementation and verification remain held.
