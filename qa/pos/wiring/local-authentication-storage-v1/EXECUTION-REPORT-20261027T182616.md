# Authentication/storage execution result

One independently frozen binding ran against the real compiled public production
security/types classes on Linux/JVM: **71 L0 slices passed; 5 frozen-input slices
failed; 0 complete cases passed**. Twenty cases remain wholly NOT_RUN. Four have
L0 portions only. Durable SQLite, installed verification, RPC, application,
upgrade/recovery, native and hardware variations remain NOT_RUN.

| Frozen case | Passing L0 slices | Failed slices | Complete-case status |
| --- | ---: | ---: | --- |
| LATS-04 | 12 | 0 | PARTIAL_L0 |
| LATS-10 | 11 | 0 | PARTIAL_L0 |
| LATS-21 | 17 | 5 | PARTIAL_WITH_FAILED_SLICES |
| LATS-22 | 31 | 0 | PARTIAL_L0 |
| All other cases | 0 | 0 | NOT_RUN |

The immutable designer packet remains untouched. Designer:
`/root/authentication_storage_test_design`; executor:
`/root/authentication_storage_executor`; authentication/storage implementers:
`/root/independent_review` and `/root`. Frozen design SHA-256:
`b866af0f2e05499bedd2ab17ac5c39e2f7c933cf980be2f97fdd75bd8b54c09e`.
Execution binding was frozen **before** compilation/execution in
`binding-v1/FREEZE.json`, SHA-256
`dda6410555a04b9235a3cbef6b61188e2fcd02b89f8c6e942a784516828778b4`.
Neither this binding nor the original frozen inputs/oracles were edited after
execution.

## Observed frozen revision failures

The frozen protected fixture specifies revision **17** unless overridden.
LATS-21 requires its existing-profile corpus to retain the selected identity,
revision and compatible binding. Actual public `ProtectedLocalBinding` rejected
revision 17 for these five profiles. Their fixture acceptance slices are
**FAIL_SLICE**, with expected ACCEPTED and observed REJECTED:

| Profile | Current binding restriction | Observation |
| --- | --- | --- |
| local_session_issuance | revision 0 only | revision 17 rejected |
| local_refresh_issuance | revision 0 only | revision 17 rejected |
| local_auth_event | revision 0 only | revision 17 rejected |
| local_session_archive | revision 0 only | revision 17 rejected |
| local_action_approval | revision 0 or 1 only | revision 17 rejected |

Source: `apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/ProtectedLocalStorage.kt`,
`ProtectedLocalBinding` initializer, lines 126–138. This is an observed mismatch
between the exact frozen fixture and the published type's accepted revisions;
it does not establish whether the normative contract should change. No revision
was changed to obtain a pass. The associated LATS-22 per-profile size/envelope
checks could not run for these five profiles. A separately designed/versioned
clarification must retain these failures before any revised input is executed.

The ten explicit wire/key/schema/budget projections and the account/D1/D2
canonical throttle dimensions passed. Those projections do not establish old
ciphertext or profile-addition compatibility.

## Exactly what ran

LATS-04 used the seven fixed completion timestamps/count/delay rows and their
five boundary-minus-one denials through the public production `ThrottleReducer`.
LATS-10 used both fixed accepted policy tuples, eight individually invalid
domain inputs and the fixed 70→71/capped-8000-ms numeric rule. These are pure
rule portions. A supplied MISMATCH exercises the reducer; there was no installed
credential verification, atomic paired storage or login success. No MATCH was
supplied and the genuine successful-reset portion remains NOT_RUN.

LATS-21 exercised the ten fixed profile projections and revision-17 bindings,
plus D1/D2 dimension strings. LATS-22 exercised the supported public plaintext
size guard at 0/M/M+1 for account, effective_policy, admission, throttle and
local_auth_configuration. These five profiles also exercised inert carrier
format/algorithm/nonce/length retention and rejected nonce lengths 11/13.
The fixed 16-byte tag constant was checked once. A carrier filled with inert
bytes is not an authenticated envelope or valid private payload. These results
do not establish valid maximum-size storage payload acceptance/decryption,
invalid-payload decoding, or tag-15/tag-17 authentication rejection.

Only public production classes were invoked. No Room/test-only service,
in-memory persistence, accepting synthetic key provider, fake verifier,
JCE substitute, raw callback, friend compilation, reflection or custom
classloader was used. No application code was edited. Central work stayed held.

## Actual database execution blockers

1. `apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/ProtectedLocalSchema.kt`:
   `buildMasterRoom` at line 10 calls `requireLegacyMasterRoomProfile` at line 36.
   Its line-37 check requires `RuntimeHistoryProfileV2.PROPOSED_ROOM_VERSION == 6`.
   The actual constant is **7** in `RuntimeHistoryProfileV2.kt:20` and Room's
   `MasterRoomDatabase` is schema 7. Thus existing legacy JVM fixture openers
   cannot construct the current owned database. This guard was inspected,
   preserved and never bypassed; no new L2 case was attempted or counted failed
   because a prerequisites-only database was absent.
2. The legitimate current opener is `buildOwnedMasterRoom` in
   `ProtectedLocalSchema.kt:29`, expressly bound to the original native owner.
   Actual entry is `AndroidRuntimeHistoryStartup.select` at line 31 or
   `openFirst` at line 104; private `openDatabase` at line 110 obtains the exact
   native driver through `AndroidSelfOwnedInstallationOwner.openRoomDriver`,
   opens one Room pool, checks durability and calls `finishRoomOpen` before
   creating the `RoomRuntimeHistoryOwner`. Original first creation requires a
   native SQL_SUBMISSION_ARMED attempt; existing open requires full authenticated
   history traversal and actual closed-read/native readback. No sanctioned owning
   synthetic JVM fixture was found or supplied in this execution environment.
3. `RoomSelfOwnedInstallationVerifier.prepare` at line 26 requires the real
   `SelfOwnedNativeHistoryCustody`, the issued allocation/definition, actual
   native credential creation, issuer approval and forced armed installation.
   The custody and runtime-security constructors are internal and reached by
   their native owner. Creating fake custody or constructing schema identity
   manually would not satisfy this prerequisite. Native/device provisioning
   was outside this executor's authorization and was not attempted.
4. The public primitive `LocalAuthenticationService.signIn`
   (`core/security/.../LocalAuthentication.kt:141`) accepts connection, login,
   password and explicit device move; it has no frozen request-identity or
   outcome-recovery argument. `RoomLocalAuthenticationService.signIn:28`
   internally generates its attempt identity. Grouped endpoint request lineage
   may supply additional bindings, but a sanctioned map of the fixed RNN.VV
   identities/duplicates/recovery and redacted independent observations was
   not supplied or exercised. P-01/P-03/P-04 remain explicit prerequisites;
   no private attempt/callback was exposed to manufacture those observations.

Historical compilation remains a separate known gate. Six preserved methods
in `core/database/src/jvmTest/.../RoomPersistentThrottleStoreTest.kt` use seven
removed `attempt.transaction` call sites (lines 106, 197, 199, 211, 230, 249,
337), including escaped-view assertions. The supported production attempt has
`reserve`, `verifyPassword` and `complete`; `guardedTransaction` remains private.
This executor did not compile or alter those old tests, restore their callback,
replace assertions, substitute generic Room transactions, or retire any case.
The newly frozen typed-lifecycle design remains a successor with its own
unexecuted L2 prerequisites.

## Remaining variants and prerequisites

All P-02/P-03 durable provisioning/fresh redacted read cuts remain open here.
P-04 real verifier/barriers, P-05 durable driver fault/commit determination,
P-06 controlled/native clock, P-07 current authority/reset/recovery transitions
and P-08 actual installed/native/platform environments were not exercised.

P-09/AM-07 provide no executable pre-addition/current-addition artifact pair,
independently chosen valid protected corpus, exact independent AAD vectors or
valid exact-size payload framing for this runner. LATS-21's upgrade/decryption
variation remains NOT_RUN; LATS-22 unknown wire/schema/format/algorithm/tag
decoder and payload/no-write variations remain NOT_RUN. LATS-23 remains wholly
NOT_RUN: source-derived AAD byte expectations would violate the frozen boundary.
LATS-24 remains wholly NOT_RUN: no actual outcome/diagnostic/export/native
canary matrix was substituted with a string-only check.

The original 141 scenario register and frozen case inventory were not changed.
No platform, profile, complete-case or original-scenario pass is inherited from
this L0 result. Every case is listed in the separate execution register.

## Reproducible invocation and preserved evidence

The lead granted one bounded run; the build slot was released immediately after
completion. From `/root/projects/ukkera/kmp-apps-pos`, the actual invocation was:

```sh
python3 qa/pos/wiring/local-authentication-storage-v1/binding-v1/execute_l0.py execute
```

This invoked the pinned cached Kotlin 2.4.21 compiler once and the resulting
single harness once, with `-Xmx256m`, metaspace 128 MiB and separate 60-second
timeouts. Compilation exited 0 in **7.998 s** with an empty log; execution exited
0 in **0.519 s**. Executor success means observations were collected, including
failures; it is not a complete-case success signal.

Evidence directory:
`apps/pos/.workspace/authentication-storage-execution-20261027/run-20261027T182616-c75e40c3c9de499db1bc5eb99c535bdb/`.
`commands.json` contains both exact argv arrays; `observations.json` contains all
76 fixed expected/observed results; `result.json`, logs, before/after manifests
and the compiled harness are preserved there. Observation SHA-256:
`0022816b4af3aca0c5f0b61febf7cc36acdf012a3a2887e37dabf2610479267a`.

Source/artifact binding uses the lead's guarded local run
`local-only/20261027T180721.115210Z`, source manifest
`75a5f3243cdd3636a63f848ae6e96f321803cb18ac333176dc364eaf65ee9bce`.
All **127** security/types/build input byte/mode entries matched that run's
before/after source snapshots. Its successful task graph observed those modules'
compile and jar tasks as UP-TO-DATE. Current jars matched **79 types** and
**764 security** compiled class/module entries, were privately copied before
execution and were hashed:

- types jar: `c1f02f6403dee0c6da2f28b537cc2a7e34bae9eb9046606443cb1eb44f4fab0f`
- security jar: `871b34ab53dc945340106dc596177fb3d1d7c9e17e976f25d012e24c392c477d`

All checked source/artifact/member bytes remained unchanged across this run.
This reuses the guarded compiler outputs and Gradle freshness determination;
it is not a clean rebuild or a historical archive of jar hashes. Only the two
tested modules/build inputs were compared with that whole-app source manifest.
The private baseline preserves their exact sources and jars. No claims apply to
another source tree, artifact or later execution.
