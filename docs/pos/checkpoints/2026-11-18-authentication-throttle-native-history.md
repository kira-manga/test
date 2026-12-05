# Authentication/throttle cold replay — 18 November 2026

Reviewed integration: [`fdbad1be`](https://github.com/ukkera/kmp-apps/commit/fdbad1be8eab3d249faef96cd66337847ed1565a),
`implement/ukkera-pos-local`. This closes the shared history qualification
deliverable [#276](https://github.com/ukkera/kmp-apps/issues/276), using the
[original E3-058 card](https://github.com/ukkera/kmp-apps/issues/3#issuecomment-6704783230).
Production authentication/history code is unchanged.

## Reviewed behavior

The existing implementation already supports the original account's native
credential/session/throttle history. Existing Room reopen tests use controlled
native keys/observations and alone did not qualify the actual native startup path.
The new [AHT v1.0.0 inputs](../../../qa/pos/authentication-native-history-supporting-v1.json)
were frozen before implementation/execution. The existing native fixture gained
explicit test-only options for original throttle policy, opening without automatic
login and same-boot reopening. Its defaults remain unchanged.

Four genuine provisioning/native Room/current-authentication cases passed:

- Sign-in and access/refresh rotation create distinct session generations without
  extending the original work deadline. Old tokens are refused; logout revokes the
  successor. Existing-only reopening retains exact protected issuance/throttle/event
  identities and bytes. Prior-service credentials, including a previously active
  bearer, remain refused; explicit fresh login works.
- An explicitly installed zero-free-failure policy records an actual mismatch in
  both throttle buckets. A changed SOFTWARE boot identity does not forgive the
  retained delay. The first correct password is `THROTTLED`; actual elapsed time
  then permits fresh authentication. The resulting history reopens operationally
  again, while old-service credentials remain refused.
- Separate fixtures delete a retained authentication event or alter a throttle
  ciphertext byte after confirmed close. Exact SQL guards are restored and native
  history/head/intent bytes remain unchanged. Existing-only opening refuses with
  exact `STATE_UNCERTAIN` or an `UNRESOLVED` service without an operational client.

Business ledgers stay at their genuine installed baseline. No secret/capture/grant,
replacement credential, accepting default, schema or timeout is introduced.

## Verification

```sh
./gradlew :core:database:jvmTest \
  --tests '*AuthenticationNativeHistorySupportingTest' \
  --tests '*RoomAuthenticationReopenFrozenSlicesTest' \
  --tests '*RoomPersistentThrottleStoreTest' \
  --tests '*DepositNativeHistorySupportingTest.dhc01*'
```

| Scope | Passed | Failures/errors/skips |
|---|---:|---:|
| New native authentication history | 4 | 0 |
| Unchanged frozen Room reopen/rollback/new-boot slices | 2 | 0 |
| Persistent-throttle storage controls | 32 | 0 |
| Unchanged deposit native/default-fixture regression | 1 | 0 |
| Total | **39** | **0** |

Fresh XML and source hashes were reviewed. Existing independent cases remain
unchanged. Production source remains the previously Android/desktop-compiled
`f0ea8fa2`; this test-only increment needed no new platform build.

## Limits

The four new cases are **Self-authored, NOT independent**, with same-OS Linux
SOFTWARE training custody and real monotonic elapsed time. Their boot identity is
controlled test data, not an actual OS reboot. The frozen rollback/new-boot Room
tests retain their controlled-observation boundary. These passes do not qualify
real OS key protection, arbitrary process recovery, TCP/additional-device, installed
UI/device or owner acceptance, or every independent authentication case.

Employee/policy (#277), admission/revocation (#278), approval (#279), growth/failure
(#280), and platform/device campaigns remain separate. Delivered installer source
revisions are unchanged. No Development Complete or Owner Acceptance claim follows.
