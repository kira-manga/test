# Shared admitted-device authentication history — 3 November 2026

Scope: #49/#14/#51 → #16/#3, on the source committed with this record.
Central implementation and verification remain held.

## Implemented source boundary

The shared history scanner now has a separate additional-device authentication
lane for the founding actor and employees enrolled before that device's original
native CONSUMED admission. Exact chronological account origins/BEFORE digests,
admission scope/epoch and original device-bucket commitments are required before
registration. Current census rows and enrollment admission lists do not create
an origin. Each actor keeps its shared account guessing penalty and independent
exact-device bucket through SIGN_IN, REFRESH and LOGOUT.

Refresh must use the original issuance's device; expiry retirement checks each
retained session's own admission. Original issuance generations, work deadlines,
image comparisons and full current census/lineage closure remain mandatory.
Admission owns initial bucket INSERT counts; actor reducers own later transitions,
and admission closure compares both current and census bucket revision/digest tips
against the native original plus joined transitions.

The existing no-ACTIVE-target-session withdrawal can retain already-proven inactive
sessions and advance that device's admission projection negatively. It creates no
bearer or current authority. ACTIVE-target withdrawal, later-enrolled extra-device
origins and remote business/approval/administration history are not added. Existing
cohost-only security lanes remain separate. No schema, persisted profile or public
RPC API changes.

Source review accepted the frozen five-file change without a concrete defect.

## Automated verification

Common metadata, Android and JVM database compilation passed. A corrected
focused selection passed **103 JVM methods**, zero failures/errors/skips:

| Selector | Methods |
| --- | ---: |
| AdmittedDeviceWithdrawalV2SupplementaryTest | 15 |
| ProtectedLocalStorageTest | 29 |
| LocalAccessIssuanceTest | 31 |
| PrincipalAndSessionTest | 11 |
| CurrentIdentityTest | 5 |
| ThrottleTest | 12 |

These are existing controlled DATA/shared-reducer/codec regressions, not new
native replay or complete ADAH outcomes. The initial command incorrectly scoped
its filters to the last test task and also ran the full database suite:
**826 methods, 461 failures**, all with `Legacy master opener cannot construct
the owned history profile; original native startup required` at the legacy schema
guard. These failures remain unresolved under #56/#58/#59; the focused success
does not erase them or prove later assertions. The corrected retry changed task
selection only, reused unchanged compiled sources, and completed successfully.
No test, schema guard, native capability or frozen expectation was weakened.

Commands from `apps/pos`:

```sh
./gradlew :core:database:compileCommonMainKotlinMetadata \
  :core:database:compileAndroidMain
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.admitteddevicewithdrawal.AdmittedDeviceWithdrawalV2SupplementaryTest' \
  :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.ProtectedLocalStorageTest' \
  --tests 'com.ukkera.pos.security.LocalAccessIssuanceTest' \
  --tests 'com.ukkera.pos.security.PrincipalAndSessionTest' \
  --tests 'com.ukkera.pos.security.CurrentIdentityTest' \
  --tests 'com.ukkera.pos.security.ThrottleTest' --console=plain
```

Compilation ran in the initial combined command; the separated first line above
identifies its compilation scope, not a separately repeated compilation. Normal
failure diagnostics and XML outcomes were retained before the focused retry.

## Required integration still missing

All eight unchanged [ADAH cases](../../designs/admitted-device-authentication-history/README.md)
remain **NOT RUN**. Existing controlled withdrawal, throttle/session and codec
checks do not execute the changed native replay/dispatch/census boundary.

A genuine current-schema native owner, original enrollment/admission construction,
exhaustive traversal, actual protected storage and close/reopen are required for
#59. Existing legacy JVM openers refuse owned schema 7; native constructors and
schema guards were not bypassed. Current operational composition admits its
original same-device peer only; real additional-device ingress remains unfinished
in #49/#50, with official P2pKit #540 a dependent factory-identity requirement.
No additional shallow DATA harness was added to substitute for missing integration.
Installed/platform variants stay #63; owner acceptance #61 remains separate.
No implementation-Issue closure, full authentication workflow, native replay pass
or product-readiness claim is made.

Production: `RuntimeOriginalAuthenticationReplay.kt`,
`RuntimeEmployeeAuthenticationReplay.kt`, `RuntimeEmployeeEnrollmentHistoryJoin.kt`,
`RuntimeDeviceAdmissionHistoryJoin.kt` and `RuntimeHistoryScanner.kt`, under
`apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/`.
