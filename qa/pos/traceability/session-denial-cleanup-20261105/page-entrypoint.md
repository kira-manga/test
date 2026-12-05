# Permission-denied page entrypoint — 5 November 2026

Owners: [#50](https://github.com/ukkera/kmp-apps/issues/50) →
[#14](https://github.com/ukkera/kmp-apps/issues/14) →
[#3](https://github.com/ukkera/kmp-apps/issues/3).
Test revision: the commit containing this record, based on `3f43702b`.
Production code is unchanged from that base.

## Reviewed regression coverage

The additional shared-controller test delivers a fixed DENIED response to the
actual page-unavailable handler while the supplier child holds a failing cleanup
owner. It verifies that later holders, private page/form/result state and
configuration access still clear, failed ownership remains retryable, and no
replacement operation or successor access is granted. The original retail denial
test and its assertions remain intact. Source review found no must-fix issue.

This closes the isolated page-entrypoint coverage gap recorded in the
[earlier result](README.md); it does not replace or broaden that run's evidence.

## Automated result

```sh
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.sessiondenialv1.PermissionDeniedProtectedEvidenceFrozenSlicesTest'
```

On JDK 21, **2 methods passed; zero failures, errors or skips**:

- `stcS12_currentDeniedClearsPrivatePendingResultAndConfigurationDespiteFailedPhysicalOwner`
- `stcS12_pageDeniedReachesIndependentCleanupDespiteFailedSupplierOwner`

The build completed successfully. No Android build, APK refresh or device test was
required or performed for this test-only increment.

## Scope limits

Frozen STC-S12/S10 and bounded LSP-002-A01/A03/A04 assertions are unchanged.
Reflection supplies only the denial input; it performs no protected read or RPC
and installs no native authority. Controlled instruction metadata is an inert UI
carrier, not supplier financial evidence. Genuine Master authorization, durable
original evidence, native close/restart and complete workflow qualification remain
open in #50/#59. Deferred device tests remain #63; owner acceptance remains #61.
