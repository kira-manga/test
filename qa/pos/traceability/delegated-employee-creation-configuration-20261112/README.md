# Delegated employee-creation authentication choices — 12 November 2026

Delegated creation requests can now be checked against complete authentication
choices explicitly authored in the creator's current company-controlled policy.
The shared policy editor and review show those choices in English and Arabic.
**Actual employee creation remains unavailable.** This increment supplies no
creation writer, native permit, creation RPC or client original journal.

## Source and behavior

- `dbd7f723d52990d5d4bffa7f2f3ceb5586af8650` adds the immutable bounded catalogue,
  complete-profile delegation checks, protected policy/definition retention and
  actual guarded Room input review.
- `dbb5c46167d4c32b4d5c5c424774b4f6122ef4b1` adds complete shared authoring/review,
  preserves the extension in remote display and the encrypted enrollment journal,
  and rejects company/recovery actions in local named self-approval choices.
- Final full-suite, platform compilation, TCP and Android package source:
  **clean `dbb5c46167d4c32b4d5c5c424774b4f6122ef4b1`**.

The catalogue holds exact session, throttle, token and optional manager-approval
profiles. Every requested value must match one profile together; fields from
different profiles cannot be combined. A named self-approval exception requires
an exact named recipient. Onward choices must be exact members of the creator's
catalogue. Absence permits no creation configuration. Current action grants and
explicit transfer ceilings remain separate requirements.

The Room input review obtains the creator's actual current protected policy,
checks its exact revision and returns `CONFIGURATION_DELEGATION` for missing or
nonmatching choices. It retains current operator/peer rechecks and the zero-write,
confirmed-completion frame. Public decoded objects and `InputsChecked` are DATA;
none grants future absence, authority or a native capability.

Protected policy uses an additive v3 envelope; enrollment and complete policy
replacement use additive v2 semantic envelopes only when choices are present.
Remote display and the encrypted enrollment journal retain the complete bytes.
Absent extensions retain their old encodings. The frozen founding-installation
v2 packet explicitly refuses an unrepresentable catalogue. No Room schema,
migration, historical security factory or native budget changed.

The editor starts fields blank, requires complete values and invalidates
preparation consent on edits. Complete choices can be added or removed; the
review displays every parameter and named recipient. The existing named-head
preparation/approval/activation path remains required for policy changes.

[Production behavior contract](../../contracts/local-delegated-employee-creation-configuration-v1.md)
and [source file hashes](source-files.json). This contract describes implementation;
it is not an independent test design or frozen expected-result packet.

## Verification

| Selection / clean source | Passed | Skipped | Failures / errors |
|---|---:|---:|---:|
| First run `dbd7f723`: full security, selected database, full UI | 1,079 | 24 | 0 / 0 |
| Final `dbb5c461`: full security | 423 | 24 | 0 / 0 |
| Final `dbb5c461`: full database | 1,081 | 15 | 0 / 0 |
| Final `dbb5c461`: full local RPC | 208 | 0 | 0 / 0 |
| Final `dbb5c461`: full app gateway | 1,317 | 0 | 0 / 0 |
| Final `dbb5c461`: full shared UI | 577 | 0 | 0 / 0 |
| Separate `dbb5c461` unchanged TCP selection | 15 | 0 | 0 / 0 |

The final full run completed in **13m 39s**, with **3,606 passed, 39 skipped,
zero failures/errors**, 3,645 methods / 398 suites. Database and UI Android,
`iosArm64` and `iosSimulatorArm64` Kotlin compilations passed. This is Kotlin
compilation, not an Xcode app build or native runtime execution.

The separate TCP run completed in **1m 25s**. Replacing its 15 full-run skips with
these later outcomes gives **3,621 passed and 24 skipped across two executions
at the same source**. This is not a single zero-skip full-suite run. Remaining
skips are the 10 Windows DPAPI, 5 Windows AES-GCM and 9 macOS Keychain checks on
Linux. None counts as native qualification.

The first run completed in **14m 52s**: 423 security, 79 selected database and
577 UI methods passed, with 24 platform skips. UI Android and both iOS Kotlin
targets compiled. Android package assembly/lint then completed in **8m 31s**
at the final source.

The first run is retained separately and must not be added to the later full run
as distinct coverage. All test sources and frozen expectations were unchanged.
[Per-attempt counts, skipped methods and suite XML hashes](results.json).

The full-run TCP skips were rerun separately through the unchanged disposable
namespace executors. Their controlled identities, trust pins, admission mapping
and Room fixtures remain test-only. They qualify their stated supporting slices,
not installed native custody, pairing/enrollment or delegated creation.
[TCP result and XML hashes](tcp-results.json).

No focused independent catalogue/editor test execution or independent review is
claimed. The existing codec, administration, RPC, gateway and UI suites are
compatibility/regression evidence; successful compilation and those checks do
not establish all new catalogue semantics or native behavior.

### Commands

From `apps/pos`, the first selection was:

```sh
./gradlew :core:security:jvmTest :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.ProtectedLocalSecurityCodecTest' \
  --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.independent.employeepolicyfocusedv1.*' \
  :ui:app:jvmTest :ui:app:compileAndroidMain \
  :ui:app:compileKotlinIosArm64 :ui:app:compileKotlinIosSimulatorArm64
```

The final full selection had no test filters:

```sh
./gradlew :core:security:jvmTest :core:database:jvmTest \
  :adapters:local-rpc:jvmTest :adapters:app-gateway:jvmTest :ui:app:jvmTest \
  :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 \
  :core:database:compileKotlinIosSimulatorArm64 :ui:app:compileAndroidMain \
  :ui:app:compileKotlinIosArm64 :ui:app:compileKotlinIosSimulatorArm64
```

The separate TCP selection used the existing disposable executor opt-in:

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.independent.dra09officialrpc.Dra09TcpNamespaceSupportingTest'
```

JDK 21 and the POS wrapper were used. These are source/result records;
private execution settings and raw logs are retained locally.

## Android testing pair

The same clean final source was assembled and fatal-lint checked, then aligned,
signed with the retained testing certificate and verified. Package IDs are
`com.ukkera.pos.local.testing` and `com.ukkera.pos.local.testing.test`, minimum
SDK 24 and target SDK 37. Both have one identical signer and verified v2/v3
signatures. The app is not debuggable; the test APK is debuggable.

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting \
  :apps:android:lintVitalLocalTesting
```

[Package hashes, signer fingerprint and checks](android-package.json).
**Packaged only: not installed, launched, instrumented or uploaded.** Generated
APK bytes, signing material and raw diagnostics remain local. No Actions,
visibility change or deployment occurred; `kira-manga/test` remains PUBLIC.

## Remaining development and acceptance limits

The conservative current-grant transfer ceiling is not a complete administrator
role/delegation matrix. Editable role defaults, genuine audited native creation,
original lookup/cancellation, chronological operator and cold-seed history,
atomic creation writes, the durable creation-client journal, creation RPC and
shared creation presentation remain unfinished. Native STORAGE/PEPPER and
Desktop/Apple original/current-history Master/Client composition remain open.

No native signing/Keychain/DPAPI, physical-device or installed creation behavior,
financial redispatch, process-crash/restart, complete platform parity or owner
acceptance is established. Existing unresolved financial/renewal identities stay
retained; no rollback is inferred. The unsplit 30,000-ms native budget is
unchanged. Central remains held. #13, #59, Epic #3 and tracker #2 stay open.
