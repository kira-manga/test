# Delegated employee-creation input review — 12 November 2026

This increment provides immutable creation-request DATA and a protected, no-effect
input review through the actual grouped Room endpoint. It does not create an
employee or enable delegated creation. The existing named-company-head enrollment
path remains separate.

The request binds the original creator, branch, request/target IDs and complete
requested policy, authentication configuration, credential-presence flag and
retained admissions under a distinct digest. Callers receive freshly decoded
copies; mutating a returned collection cannot change the retained original.

Grant preflight requires current interactive account-management authorization.
Each proposed ALLOW must fit one current matching grant and its explicit
transfer ceiling; scope/target/ownership/monetary/percentage and onward ceilings
cannot be expanded by combining grants. Overlapping current DENYs prevail.
This conservative transfer check is not a complete company-defined administrator
delegation matrix, nor configuration or named self-approval authority.

Room independently regenerates the real policy/configuration codec bytes and
full retained admission images, checks current admissions and the complete
account census, and checks target/login/request/throttle absence in one guarded
read. The existing read frame enforces zero writes and rechecks actual employee,
peer and lifetime dependencies through completion. The grouped ingress owns and
clears its bearer copy and retains its existing supervision/uncertainty handling.
A checked response is read-time DATA, not durable safe absence or a native permit.

| Source | Executed result | Production compilation |
|---|---|---|
| `d3c3bf00` | Security: 423 passed, 24 platform skips; no failures/errors; 2m 21s | Security JVM, Android and both iOS Kotlin targets |
| `c3be692d` | Security: 423 passed, 24 skips; database: 23/23 passed; 11m 59s | Database JVM/Android/both iOS; gateway JVM; security targets |
| `5c8234f7` | Database:23/23 passed; 8m 29s | Final production endpoint: JVM/Android/both iOS |
| `d8411b0a` | Database:23/23 passed; 1m 56s | Production unchanged from `5c8234f7`; corrected executor recompiled |

All four builds succeeded. Latest results cover **423 passing security methods plus
23 passing selected database methods across separate source runs**, with 24 security
skips and no failures/errors. This is not one combined latest-head run. The skipped
suites are Windows DPAPI 10, Windows original AES-GCM 5 and macOS Keychain 9; Linux
execution does not qualify those native adapters. The database selection is the
five-method `RoomAdministrationClientRetirementFrozenSlicesTest` and 18 preserved
employee-policy codec/grant/session methods in three suites.

`5c8234f7` added the three denial invocations. Before publication, executor audit
found its added exact before/after event-set comparison overconstrained the frozen
allowance for safe denial audit. `d8411b0a` changes only that new executor comparison
to preserve all prior immutable events while allowing additional safe auditing;
all original assertions remain. The earlier passing run is retained, not rewritten.
The frozen expectations are byte-identical to the parent `f3d2a579`.

[Per-suite results and XML hashes](results.json) and
[final pre-execution source/freeze binding](preexecution-binding.json) identify
exact revisions and inputs. Raw logs, reports, generated fixture data and personal
execution configuration are retained privately.

From `apps/pos`, the recorded Gradle task selections were:

```text
# d3c3bf00
./gradlew :core:security:jvmTest :core:security:compileAndroidMain :core:security:compileKotlinIosArm64 :core:security:compileKotlinIosSimulatorArm64

# c3be692d
./gradlew :core:security:jvmTest :core:database:jvmTest --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' --tests 'com.ukkera.pos.database.independent.employeepolicyfocusedv1.*' :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 :core:database:compileKotlinIosSimulatorArm64 :adapters:app-gateway:compileKotlinJvm

# 5c8234f7
./gradlew :core:database:jvmTest --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' --tests 'com.ukkera.pos.database.independent.employeepolicyfocusedv1.*' :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 :core:database:compileKotlinIosSimulatorArm64

# d8411b0a
./gradlew :core:database:jvmTest --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' --tests 'com.ukkera.pos.database.independent.employeepolicyfocusedv1.*'
```


The existing frozen auth-v1 and STC-S10 executors additionally invoke this endpoint
for ordinary-cashier permission denial and old sessions after account disable and
credential reset. Existing assertions remain intact. Fresh protected reads compare
all observed accounts/session issuances/policies/configurations, prior retained
authentication-event digests and admission encodings. They do not compare every
credential payload byte, throttle bucket or populated financial/custody record.
These are three endpoint invocations within three existing methods, not three
new independent cases. No new independent oracle/design/review is claimed.

Successful creation review, the new grant-containment matrix and adversarial
request/canonical/collection variants remain without focused independent execution.
Full LDEA-01 and the complete frozen authentication/lifecycle cases remain open.
No native signing/custody/provider failure, RPC registration/remote journal/UI
routing, native creation event, cold replay, crash/reboot or installed acceptance
is established. No creation writer consumes a public review response.

Next production work is a distinct audited native employee-creation producer and
original recovery/cold-seed history, with complete activated delegation/configuration
policy, then actual mutation/lookup/cancel, durable client journal, RPC and shared
presentation. The full scope cannot reuse a company-head receipt, fabricate an
existing before-account, relax cold-recovery checks or reset protected histories.
Native STORAGE/PEPPER composition, editable role defaults and the other Epic #3
prerequisites remain unfinished. Central stays held and the auxiliary stays public.

Requirement and frozen-observable sources: [Blueprint §4.1](../../../../docs/pos/original-handoff/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
[auth-v1 I001/I013/I014](../../freezes/auth-v1/cases.json),
[STC-S10](../../freezes/session-terminal-cleanup-v1/cases.md) and
[later-enrolled staff](../../designs/later-enrolled-device-authentication/cases.md).
#13/#59, Epic #3 and tracker #2 remain open. No Actions, packaging, native campaign,
visibility change or financial redispatch was performed. The original native
30,000-ms budget and retained unknown outcomes are unchanged.
