# Shared native credential throttle — 3 November 2026

## Implemented scope

On base `ed0cfa39dedb9a06459e634556ce657a30d73d32`, the existing native
installer/head failed-count, capped delay and deadline arithmetic moved to
[commonMain](../../../../apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/LocalNativeCredentialThrottle.kt).
All six Android authentication paths use these helpers; their reservation,
password/pepper, current-account/purpose, boot normalization, persistence/readback,
completion and original approval deadlines retain their original ordering.

The count remains bounded at 1,000,000; delays remain 1–300 seconds. Invalid
operands and overflow deny `STATE_UNCERTAIN`; the shared deadline helper also
explicitly rejects negative elapsed time. No supported native-time result,
profile/wire identity, serialized field, database schema, password policy or
employee branch-login configuration changed. See the
[behavior contract](../../contracts/LOCAL-NATIVE-CREDENTIAL-THROTTLE.md).

**Review:** bounded source review accepted with no actionable findings. Frozen
harness readback confirmed exact literals, linked arithmetic and rejection
categories. Neither review establishes native authentication behavior.

## Actual automated results

The following commands used the unchanged reviewed production source and JDK 21
from the POS Gradle root:

```sh
./gradlew :core:security:compileCommonMainKotlinMetadata \
  :core:security:compileAndroidMain --console=plain
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.nativecredentialthrottle.LocalNativeCredentialThrottleSharedSlicesTest' \
  --console=plain
```

- Shared metadata and Android production compilation: **PASS**.
- JVM production/test compilation and selected test task: **PASS**.
- JUnit XML: **10 methods, 0 failures, 0 errors, 0 skipped**.
- Each method maps to one frozen [NCT-V1-001..010 case](../../designs/native-credential-throttle/cases.md).
  The harness exercises 97 calls to the actual helpers, including 26
  `STATE_UNCERTAIN` rejection assertions. Tests cover saturation, doubling/cap,
  invalid counts, exact-fit deadlines, negative operands and overflow.

Case specifications retain their freeze-time NOT RUN statements; these outcomes
are recorded separately. No native transaction or whole business scenario ran.

## Remaining scope

This is shared arithmetic verification, not a native crash repair, measured
speedup or complete authentication workflow. It does not verify real clock/key
custody, credential derivation, retained reservations/penalties, original approval,
current Master authority, SQLite/RPC, cancellation, restart or platform runtime.

[#12](https://github.com/ukkera/kmp-apps/issues/12) and
[#55](https://github.com/ukkera/kmp-apps/issues/55) retain unfinished production
scope; genuine integration remains [#59](https://github.com/ukkera/kmp-apps/issues/59).
Deferred installed tests remain [#63](https://github.com/ukkera/kmp-apps/issues/63),
owner acceptance [#61](https://github.com/ukkera/kmp-apps/issues/61).
No Feature/Issue closure or owner-ready claim; central work remains held.
