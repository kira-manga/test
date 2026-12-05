# Shared employee login and throttling — 19 November 2026

[#255](https://github.com/ukkera/kmp-apps/issues/255) qualifies the shared source
integration in the [original E3-035 card](https://github.com/ukkera/kmp-apps/issues/3#issuecomment-6704782791).
Production login/throttle code passed unchanged. Refresh (#256), exact SDK
physical-session qualification (#268), platform execution and owner acceptance
remain separate.

The existing genuine original-provisioning/current owned-Room fixture now has two
additional [ELN supporting cases](../../../qa/pos/employee-login-native-supporting-v1.json),
frozen before execution. They verify:

- Actual password login returns Current for the exact original employee, branch,
  device and activated policy. Empty and 1,025-character source-bound probes are
  refused without changing protected throttle, issuance or event rows; the valid
  session stays Current. These probes establish no new owner password/PIN policy.
- Actual authorized self-account disable denies the retained access and both
  correct and wrong password attempts. Protected rows remain byte-identical after
  those refusals. Confirmed close/existing-only reopening is operational, preserves
  those rows, and still refuses the old access and disabled password.

The unchanged native AHT cases additionally verify real mismatch/throttle delay,
retained delay on a controlled boot change, original token/history retention and
missing-event/corrupt-throttle startup refusal. No new default account, credential
fallback, schema, timeout, permission or production implementation was added.

## Verification

```sh
./gradlew :core:database:jvmTest \
  --tests '*EmployeeLoginNativeSupportingTest' \
  --tests '*AuthenticationNativeHistorySupportingTest' \
  --tests '*RoomAuthenticationReopenFrozenSlicesTest' \
  --tests '*RoomPersistentThrottleStoreTest' \
  --tests '*AuthV1StoredServiceFrozenSlicesTest'
```

| Scope | Passed | Failures/errors/skips |
|---|---:|---:|
| New native login/disabled-account cases | 2 | 0 |
| Unchanged native AHT cases | 4 | 0 |
| Unchanged frozen reopen/rollback cases | 2 | 0 |
| Persistent-throttle storage controls | 32 | 0 |
| Unchanged frozen host-slice executor | 1 | 0 |
| Total JUnit methods | **41** | **0** |

Source, XML and output review completed. The production source is the already
Android/desktop-compiled `e1aae07a`; the increment is JVM tests/inputs and project
documentation only. After execution, only a test KDoc was clarified; executable
code, expectations and frozen inputs remained unchanged.

## Proof limits

The six native cases are self-authored, **NOT independent**, and use real persisted
Room/history with a same-process Linux SOFTWARE training key owner. Reopening
reuses that in-memory key owner; retained files alone do not qualify another-process
key recovery. Controlled boot changes are not actual OS reboots. The two new cases
are source-bound supporting probes, not completion of every independent LATS case.
The frozen host slices retain their controlled schema 7/key/clock boundary; the
other storage/clock controls retain their own test-provider limits.

This completes the named shared login/throttle integration deliverable. It does
not qualify hardware/native OS key protection, SDK physical lifetimes, installed
UI/device or owner campaigns (#59/#61/#63), or the blocked live readmission case
(#359/#266). No full Development Complete or Owner Acceptance claim follows.
