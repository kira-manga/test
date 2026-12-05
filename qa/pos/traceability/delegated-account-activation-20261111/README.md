# Delegated first credential and account activation — 11 November 2026

The authenticated employee administration route supports an explicit first
credential and enablement for a disabled, credential-free branch account. The
protected directory supplies exact account, credential, activated-policy and
authentication-configuration revisions. The user prepares one durable original,
reviews those dependencies and confirms a transient password separately. The
Master checks current target-bound `LOCAL_ACCOUNT_ADMINISTRATION/ADMINISTER`
before hashing and again inside its sole writer. Company-head provisioning is
not reused as employee delegation.

`ACTIVATE_ACCOUNT` is separate from credential reset and credential-bearing
reactivation. It refuses enabled targets, existing credentials, self-activation,
stale dependencies, missing throttle records and exhausted counters. The shared
reactivation reducer advances account revision/generation without reviving any
retained session. The first credential advances credential revision atomically
with enablement and the exact `ACCOUNT_ACTIVATED` audit. Policy, configuration,
issuances, throttles and prior immutable events remain unchanged. Activation
creates no session or grant; the employee must authenticate separately.

Password arrays remain transient. Once dispatch is recorded, the original is
lookup/cancel-only; another password is never presumed equal to a lost original.
An applied original wins cancellation and returns its existing receipt without
repeating target mutation. The transaction frame predicts the exact account
BEFORE/AFTER and re-reads policy/configuration dependencies around the write,
alongside current operator, peer and protected-final checks. Conservative physical
publication invalidation includes the explicit new audit kind.

## Compatibility and native history

The action and audit kind are appended, preserving previous enum positions.
The absent activation dependency property uses `EncodeDefault(NEVER)`; previous
command fields and digest branches remain unchanged. The new digest domain binds
scope, original operator/request/target and all four exact revisions. The generated JVM encoder was inspected and omits the null added property
without consulting the encoder default-setting flag. This is source/bytecode
compatibility inspection; no exhaustive predecessor
wire golden comparison is claimed.

The separate `ukkera.runtime-account-activation-evidence/v1` codec retains actual
writer authorization, target account BEFORE and policy/configuration digests,
and exactly two ACCOUNT/AUTH_EVENT effect images. Original/enrolled replay first
proves operator authority against the genuine native protected-final decision.
It then reduces the target's own disabled, credential-free prefix using the
first credential from the genuinely opened chronological ACCOUNT AFTER, checks
the entire predicted account/audit, and preserves issuance continuity. Target
lineage, predecessor, mutation counts, current observation and read-close joins
remain required. Missing native traversal/final/history keeps the existing hold.
The memory-only union has a new variant; persisted predecessor profiles retain
separate exact readers. An old binary may hold the new profile; deleting it to
force rollback is unsafe. No Room schema/migration, native wire tag, signing,
custody or native-operation deadline change is included.

## Existing frozen observable wiring

[Pre-execution binding](preexecution-binding.json) maps a supporting slice of the
existing auth-v1 `QA-AUTH-I013-A01/A02/A03/A04` and `QA-AUTH-I014-A04` observables.
The new fifth method in `RoomAdministrationClientRetirementFrozenSlicesTest`
uses the existing optional credential-free U fixture. It first disables U through
the actual M administration route, then observes ordinary B and stale account
revision refusal, M's prepared activation/receipt, fresh U login, same-original
recovery, preserved prior events and unchanged A/B/M observations. The existing
four method bodies/assertions and frozen inputs remain unchanged. The fixture
has no populated financial/unknown-result baseline; original preservation here
is limited to the controlled client journal observations. No complete frozen
case qualification or plaintext-scanning claim is made.

This is implementer wiring of existing independently frozen expectations and
implementer source inspection, not new independent test design or review.

## Execution

The corrected focused run passed **five methods, zero failures/errors/skips**,
in **1m 59s**; method time was **11.019 seconds**.
The combined regression passed **3,419 methods / 370 suites:
3,393 passed, zero failures/errors, 26 existing platform/TCP skips**.
Requested Android and both iOS Kotlin target compilations passed, including the
transitive database Apple compilation. The combined build finished with
**BUILD SUCCESSFUL in 22m 35s**. These are Kotlin compilation checks;
no native framework/package link or native execution occurred.

| Module | Methods | Failures / errors | Skipped |
| --- | ---: | --- | ---: |
| `core/security` | 447 | 0 / 0 | 24 |
| `core/database` | 1,081 | 0 / 0 | 2 |
| `adapters/app-gateway` | 1,316 | 0 / 0 | 0 |
| `ui/app` | 575 | 0 / 0 | 0 |

The initial production compile failed on the missing explicit `ACCOUNT_ACTIVATED`
audit invalidation branch. Adding it to the existing conservative group resolved
the error. The first focused selector used the source directory instead of the
class's declared package, so it ran no tests. The corrected selector below ran
all five methods. Both failed attempts remain retained and are not passes.

From `apps/pos`, the functional commands were:

```text
./gradlew :core:database:compileKotlinJvm :adapters:app-gateway:compileKotlinJvm :ui:app:compileKotlinJvm --console=plain
./gradlew :core:database:jvmTest --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' --console=plain
./gradlew :core:security:jvmTest :core:database:jvmTest :adapters:app-gateway:jvmTest :ui:app:jvmTest :ui:app:compileAndroidMain :core:database:compileAndroidMain :adapters:app-gateway:compileAndroidMain :ui:app:compileKotlinIosArm64 :ui:app:compileKotlinIosSimulatorArm64 :adapters:app-gateway:compileKotlinIosArm64 :adapters:app-gateway:compileKotlinIosSimulatorArm64 --console=plain
```

[Results and report hashes](results.json) identify source bindings, commands,
counts and remaining skips. Private resource settings and raw operational logs
stay local. The auth-v1 freeze/wiring and four predecessor methods remain unchanged.


## Required work and limits

**Known native predecessor implementation gap at this source:** employee enrollment
starts credential-free accounts enabled, while the existing native account-disable
capture and target reducers require an existing credential. They cannot supply the
disabled credential-free predecessor used by this controlled Room slice. A separate
compatible native disable profile is still required; the complete installed native
disable-to-first-activation lifecycle is not implemented/qualified by this record.
This is source work, not a deferred-device test.

This slice uses controlled grouped Room/authentication/JCA with synthetic
provisioning, keys, peers and clocks. Direct execution of the new native
capture/codec/chronological replay and its required non-device qualification
remain open. Compilation is not native cold-rejoin evidence. Populated
financial/unknown-result preservation, admitted RPC, race/crash/process restart,
installed/UI/native behavior and owner acceptance remain unverified.

Delegated employee creation, editable role defaults, guided discovery,
complete platform/storage/history composition and broader employee lifecycle
remain development work. #13/#51/#59 and Epic #3 remain open. Central work is
held; the auxiliary repository remains PUBLIC. No Actions, visibility change,
financial redispatch or native execution is performed by this increment. The
retained financial/renewal unknowns, original identities and unsplit 30,000-ms
native budget are preserved.
