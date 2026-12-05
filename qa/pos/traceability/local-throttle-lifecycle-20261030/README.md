# Local throttle lifecycle — test migration and unresolved fixture

30 October 2026. #12/#13/#50; automation #42/#59. Development remains incomplete;
owner/device acceptance is separate (#61); central implementation and verification held.

## Bounded change

The older 32-method JVM throttle regression source now uses the supported captured
password/reservation/completion lifecycle instead of its removed arbitrary callback.
Explicit callback supersessions retain applicable scope/dependency/rollback checks;
matching credentials use the production password hasher and real synthetic JCA HMAC.
COMMIT faults expect sanitized storage uncertainty, retaining measured before/after
cuts, exact persisted-pair equality, reopen and retirement checks. No production
authentication change, accepting verifier, disabled test or weaker frozen oracle.

Source migration reviewed. This is **compile-verified only**, not passing behavior.
Old regression seeds and arithmetic are not relabelled as the new independent F0.

## Actual failures and supported next step

The original focused 32-method run compiled then failed **32/32**, all before
behavior assertions at the deliberately held legacy Master opener. A test-only
owned-opener diagnostic compiled and ran 63 security/throttle methods: **1 passed,
62 failed** (32 throttle and 30 security), all failures at required original writer
frames during fixture writes. The diagnostic opener change was reverted exactly.
Neither run establishes passing authentication, throttle or security acceptance.

Current JVM openers have no supported original-owned custody/driver/history binding.
The only implemented owned driver is Android-specific. A valid fixture must use the
actual native custody, exact Room driver, TEMP capture, history owner, writer frames
and outer-commit/confirmed-close lifecycle; changing an opener alone is insufficient.
Do not omit production guards, insert a dummy frame or fake ownership to make tests pass.

Relevant source:
- `core/database/.../ProtectedLocalSchema.kt` and `LocalSecurityStoreFixture.kt`.
- `core/security/.../SelfOwnedNativeHistoryCustody.kt` and
  `SelfOwnedNativeHistoryWireV2.kt` (`NativeHistoryOwnedSqlV2`).
- `core/security/src/androidMain/.../AndroidSelfOwnedDatabaseNamespace.kt`.
- `core/database/src/androidMain/.../AndroidRuntimeHistoryStartup.kt` and
  `core/database/src/commonMain/.../RoomRuntimeHistoryOwner.kt`.
- `JvmMasterStore.kt`, `JvmLocalMasterService.kt` and the non-owning `CommitFaultDriver`.

Commands, with JDK 21:

```sh
./gradlew --no-daemon --max-workers=1 :core:database:jvmTest \
  --tests '*RoomPersistentThrottleStoreTest' --offline --console=plain
./gradlew --no-daemon --max-workers=1 :core:database:jvmTest \
  --tests '*RoomPersistentThrottleStoreTest' --tests '*RoomLocalSecurityStoreTest' \
  --offline --console=plain
```

The second command describes the reverted diagnostic configuration, not a result
for the final committed source. Both failures are preserved; no unchanged rerun.

## Frozen requirements and remaining verification

[local-throttle-lifecycle-v1](../../freezes/local-throttle-lifecycle-v1/FREEZE.md)
contains 34 independent cases; expectation identifier
`789747ba80cc77b83886bc5ea827e6624ad9131fa90ae6faf2030527320c4f60`.
[All whole cases remain NOT_RUN](case-status.csv).

Full literal F0 provisioning, independent committed-reader observations, supported
dependency changes, genuine indeterminate faults, session/approval/audit issuance,
native key/clock/custody, admitted RPC and platform workflows remain unbound.
Unspecified numeric transitions are not invented. This test-only migration closes
no development Issue/Feature and supplies no runnable-prototype or owner-ready claim.
