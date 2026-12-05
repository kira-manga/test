# Shared ACTIVE-target withdrawal history — 3 November 2026

Scope: #49/#14/#51 → #16/#3, on the source committed with this record.
Extends [the preceding admitted-device history checkpoint](../admitted-device-authentication-history-20261103/README.md).
Central implementation and verification remain held.

## Implemented source boundary

The separate first-withdrawal V2 history lane now accepts accounts with genuinely
originated ACTIVE sessions on the admitted target. The complete canonical account
BEFORE census and original cohost operator/native-final authorization are proved
before any account or admission projection changes. Census DATA cannot seed an
actor, admission or issuance.

Each affected actor uses the existing whole-account revocation reducer, preserves
credentials and immutable issuances, and compares its exact predicted ACCOUNT
AFTER commitment. Unaffected accounts are unchanged. Negative admission projection
follows those effects, once no ACTIVE target session remains. Whole-account
terminal lockdown remains intact, including when the operator's account also
retains target sessions.

The native event retains ordered **N+2** effects: one admission UPDATE, each
affected ACCOUNT UPDATE, and the original operator's one immutable audit. Actor,
admission, event and image counters retain separate ownership. Every ACCOUNT
image joins its actual predecessor plaintext digest and native-opened AFTER;
logical history version advances by one actual write, independently of an account
revision jumping to `Long.MAX_VALUE` during terminal lockdown. Changed recipient
account snapshots advance with these effects.

Independent source review accepted the frozen five-file delta without a concrete
defect. No schema, persisted profile, public RPC contract or platform API changes.
Existing cohost-only disable/reset/approval/command lanes remain separate.

## Automated verification

Common metadata, Android and JVM database compilation passed. The focused JVM
selection passed **62 existing methods**, zero failures/errors/skips:

| Selector | Methods |
| --- | ---: |
| AdmittedDeviceWithdrawalV2SupplementaryTest | 15 |
| LocalAccessIssuanceTest | 31 |
| CurrentIdentityTest | 5 |
| PrincipalAndSessionTest | 11 |

These are controlled declaration/unaffected-account and shared security
regressions. They do **not** execute the new native-seeded ACTIVE-target replay
or its native LINEAGE join. No new substitute DATA fixture was added.

Commands from `apps/pos`:

```sh
./gradlew :core:database:compileCommonMainKotlinMetadata \
  :core:database:compileAndroidMain :core:database:compileKotlinJvm --console=plain
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.admitteddevicewithdrawal.AdmittedDeviceWithdrawalV2SupplementaryTest' \
  :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.LocalAccessIssuanceTest' \
  --tests 'com.ukkera.pos.security.CurrentIdentityTest' \
  --tests 'com.ukkera.pos.security.PrincipalAndSessionTest' --console=plain
```

The preceding checkpoint's full database run had **461 failures among 826
methods**, all at the legacy owned-profile guard. Those failures remain
unresolved; this focused result does not pass their intended later assertions.
The full suite was not repeated without fixing that underlying fixture gap.
No security guard, frozen expectation or test was weakened.

## Remaining development and verification

All eight unchanged [ADAH cases](../../designs/admitted-device-authentication-history/README.md),
especially ADAH-08's affected-session withdrawal, ordered login races and actual
close/reopen, remain **NOT RUN**. Required native integration needs a genuine
current-schema owner/read session, preceding original enrollment/admission and
target authentication, protected-final authority and actual traversal/persistence.
The legacy JVM schema-6 opener refuses the owned schema-7 profile; constructors
and security guards were not bypassed. That fixture/composition remains #56/#59
development work, not a deferred manual test.

This source increment does not add later-enrolled additional-device authentication,
readmission, remote business/approval/administration history or real remote ingress.
The current operational composition still admits only its original same-device
peer. Protected RPC composition remains #49/#50 work, including the separate
official [P2pKit #540](https://github.com/p2pKit/P2pKit/issues/540) factory-identity
requirement; no reproduced vulnerability is claimed. Installed variants remain
#63 and owner acceptance #61. No full workflow, Issue-closure or product-readiness
claim is made.

Production: `RuntimeOriginalAuthenticationReplay.kt`,
`RuntimeEmployeeAuthenticationReplay.kt`, `RuntimeEmployeeEnrollmentHistoryJoin.kt`,
`RuntimeDeviceAdmissionHistoryJoin.kt` and `RuntimeHistoryScanner.kt`, under
`apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/`.
