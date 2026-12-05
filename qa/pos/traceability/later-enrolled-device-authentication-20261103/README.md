# Later-enrolled device authentication history — 3 November 2026

Scope: #49/#14/#51 → #16/#3, on the source committed with this record.
Central implementation and verification remain held.

## Shared source boundary

An employee enrolled after an additional device's original admission now has a
separate history origin. Registration requires the exact native source already
joined in ordinary event order, complete enrollment admission census and absence
checks, matching original scope/cohost/epoch/genesis and native canonical
commitment, and the genuine enrollment-owned account/device throttle seeds.
Current rows or a retained admission list alone cannot supply that origin.

Binding does not create/reset buckets, change account/policy/configuration state,
or add row/mutation counts. Authentication and throttle reduction use the same
actor-specific account bucket and selected device bucket. Only an activated,
event-joined enrollment with the exact surviving replay binding can bypass
admission-owned throttle-tip advancement; its original enrollment retains closure
ownership. Earlier employees retain their original admission-created bucket lane.

Immutable source selection for LINEAGE stays separate from current chronological
operation reduction. Subsequent withdrawal uses the existing complete account
census and negative admission projection. Withdrawn/nonzero devices retained at
enrollment remain unbound for positive authentication without rejecting otherwise
valid cohost enrollment or discarding their genuine seeds. No bearer is restored,
current permission granted, or schema/native-format/RPC contract changed.

## Review and verification

The complete three-file source delta was reviewed and accepted. Common metadata,
Android and JVM database compilation passed. Two focused JVM selections passed
**86 existing methods**, zero failures/errors/skips:

| Module / selector | Methods |
| --- | ---: |
| database / RetainedCommandCodecTest | 28 |
| database / AdmittedDeviceWithdrawalV2SupplementaryTest | 15 |
| security / ThrottleTest | 12 |
| security / LocalAccessIssuanceTest | 31 |

These are unchanged codec, controlled withdrawal, paired-throttle and current
access-issuance regressions. They do **not** execute the new native-origin binding
or genuine later-enrollment history. No new accepting fixture was introduced.

Commands from `apps/pos`:

```sh
./gradlew :core:database:compileCommonMainKotlinMetadata \
  :core:database:compileAndroidMain --console=plain
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.independent.admitteddevicewithdrawal.AdmittedDeviceWithdrawalV2SupplementaryTest' \
  --console=plain
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.ThrottleTest' \
  --tests 'com.ukkera.pos.security.LocalAccessIssuanceTest' --console=plain
```

The initial combined invocation terminated before tests completed; no overall
pass is inferred from it. Its failure remains preserved. The subsequent targeted
checks above passed on the unchanged reviewed source. The database test invocation
also completed JVM database production compilation. No emulator or SDK build was
performed for this change.

## Required integration and remaining work

The focused checks do not execute the new genuine native origin or complete
history. The six full [LDEA cases](../../designs/later-enrolled-device-authentication/README.md)
and its separate DATA case remain **NOT RUN**, as do all eight earlier ADAH whole
cases. Their independent expectations are frozen; no native capability,
credential match, authorization, accepted source or zero-state fallback was
manufactured to execute them.

Genuine original enrollment/admission, current authoritative attempts/sessions,
paired bucket transitions, native settlement, exhaustive history/census/lineage,
durable SQLite/RPC and close/reopen remain required under #59. The current-schema
JVM native owner/driver and protected remote production composition remain
unfinished (#56/#49/#50). Earlier legacy owned-profile failures are unresolved;
focused success does not erase them. Readmission and remote business/approval/
administration history remain outside this change and incomplete.

Installed platform variants stay in #63; owner acceptance remains #61. Missing
implementation and required non-device integration are not device deferrals.
No Feature closure, full authentication workflow or product-readiness claim.

Production: `RuntimeEmployeeAuthenticationReplay.kt`,
`RuntimeEmployeeEnrollmentHistoryJoin.kt` and `RuntimeHistoryScanner.kt` in
`core/database/commonMain`. Independent pending design:
`qa/pos/designs/later-enrolled-device-authentication/`.
