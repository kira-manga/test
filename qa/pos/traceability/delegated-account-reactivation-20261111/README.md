# Delegated account reactivation — 11 November 2026

The authenticated employee administration route now supports an explicit newer
resolution for a disabled, credential-bearing branch account. Protected detail
supplies the exact account, credential, activated-policy and authentication
configuration revisions. The user reviews those values, durably prepares one
original request, and confirms it separately. The Master checks current
`LOCAL_ACCOUNT_ADMINISTRATION/ADMINISTER` for that exact target inside its sole
writer. No company-head enrollment/provisioning proof is reused as delegation.

The shared transition advances account revision/generation while preserving every
retained session identity and its revoked status. It grants no session or new
policy. A new password login is required. The writer preserves credentials,
policy, configuration, issuances, throttles and prior immutable audit; it adds the
exact `ACCOUNT_REACTIVATED` event. Same-original recovery precedes today's target
revision check, and an already-applied original wins a cancellation attempt.
The transaction frame checks actual account BEFORE/AFTER and the exact target
policy/configuration before and after the write, alongside the unchanged
operator/current-peer/final-observation checks.

## Compatible command and native history boundaries

`REACTIVATE_ACCOUNT` is appended to the existing action enum. Its dependency set
is mandatory only for that action. `EncodeDefault(NEVER)` omits the new absent
property from every old command, including codecs that encode defaults and
explicit nulls; the generated JVM encoder was inspected and skips that property
when null without consulting the encoder's default-setting flag. Old digest
branches and field ordering remain unchanged. Reactivation has its own digest
domain binding the original operator/scope/request/target and all four revisions.
This is a source/bytecode compatibility inspection; no exhaustive predecessor
wire golden comparison is claimed.

The distinct `ukkera.runtime-account-reactivation-evidence/v1` profile retains
actual typed-writer authorization, target account BEFORE digest/generation,
policy/configuration digests and exactly two actual ACCOUNT/AUTH_EVENT images.
Original-founded and native-enrolled replay independently prove the operator at
the native protected-final cut, then reduce the target's own disabled prior
history. They check the exact account/credential/policy/configuration revisions,
immutable issuance continuity, actual predecessor account, effect images, target
lineage, event/mutation counts and existing current/read-close joins. No current
census or caller declaration seeds a target or grants authority. Existing
self-session, retained-session, disable and reset profiles keep their separate
readers. Older binaries may hold the new history; do not erase it to force a
rollback. Unsupported native histories retain their existing refusal.

The existing cancellation profile may retain the new immutable command as a
no-effect cancellation, under its unchanged operator/final/audit-only checks.
No Room schema/migration, native wire tag, signer/custody rule, employee grant or
native operation budget changes.

## Existing frozen observable wiring

[Pre-execution binding](preexecution-binding.json) connects the existing auth-v1
`QA-AUTH-I014-A01/A04` observables and the STC-S10 supporting retirement slice to
`RoomAdministrationClientRetirementFrozenSlicesTest`. One new method uses the
same actual grouped Room service, protected password hasher/authentication,
public client roots and encrypted credential journals as the original three
methods. Their bodies and assertions remain unchanged.

The new method first executes the existing disable/retirement path. It observes
ordinary B's refusal, refuses a stale account version, prepares/submits the exact
M-authorized newer resolution, and obtains its receipt through same-ID lookup.
It checks enabled state, retained revoked session identities, unchanged observed
credential/policy/configuration/issuance facts, preserved audit actors/events,
independent B and M, denial of A's old tokens/root, fresh A login, and same-original
recovery without another target change or audit. Canonical hashes compare
non-value-class configuration/audit observations; no object-reference equality
or ciphertext immutability is assumed. These are implementer wiring and
supporting observations of existing independent expectations, not new
independent test design or review.

The focused run passed **four methods, zero failures/errors/skips**, in **1m52s**;
the test methods took **7.738 seconds** in total. The initial common/JVM production
compilation passed in **5m57s**. [Execution results and report hashes](results.json)
record the broader regression and platform compilation outcome separately.

The combined regression and Android/Apple compilation finished with
**BUILD SUCCESSFUL in 22m 8s**. The four JVM modules executed **3,418 methods
across 370 suites: 3,392 passed, zero failures/errors, 26 skipped**. Security had
447 methods (24 platform skips), database 1,080 (two existing TCP namespace
skips), gateway 1,316 and UI 575. Android compilation and both iOS Kotlin targets
completed, including transitive database Apple compilation. This does not link
an Apple framework or execute an installed application. The bound production
and harness files, three predecessor method bodies, auth-v1 freeze and wiring
were checked unchanged after execution.

## Local Android handoff — packaged only

The application and standalone runtime-test APK were built from clean source
[`f738275a`](https://github.com/ukkera/kmp-apps/commit/f738275a9359080e1fbedc77a64b8802619a8283) with:

```text
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting \
  :apps:android:lintVitalLocalTesting --console=plain
```

**BUILD SUCCESSFUL in 5m 7s**. Both APKs use the retained local-testing certificate;
no new key was created. Official `apksigner verify --verbose --print-certs`
verified exactly one identical signer and v2/v3 on both; `zipalign -c -P 16 4`
passed. `aapt dump badging` confirmed the isolated application
`com.ukkera.pos.local.testing` is nondebuggable and the standalone
`com.ukkera.pos.local.testing.test` runtime-test package is debuggable; both
declare min SDK 24 and target SDK 37. [Exact source, signed hashes, sizes,
certificate and report hashes](android-package.json) identify the retained pair.

The binaries remain ignored local handoff artifacts. They were **not uploaded,
installed, launched or instrumented**; published downloads remain unchanged.
Packaging does not resolve the native capture/replay, physical key policy,
setup/Master/Client, process-restart or owner-acceptance gaps.

## Limits and remaining scope

Synthetic provisioning, keys, peers and clocks and the controlled schema-7 fixture
remain. Stored readback uses fresh Room connections; it is not process restart.
There is no populated F-TRADE cash/committed-business/unknown-operation baseline,
actual native approval/custody/history run, admitted RPC administration,
simulator/device/installed execution, independent source review or owner
acceptance. The stale account-command control does not execute a stale
central/profile package. This does not qualify the complete frozen case.

Delegated employee creation/initial activation, credential-free disabled-account
resolution, editable role defaults, guided discovery across employee/setup roots,
remaining inline approval/current-grant integration and full native/platform
Master/Client composition remain development work. The new native
capture/codec/chronological-replay path has no direct execution in this supporting fixture; its separate required
non-device qualification and native cold rejoin remain unverified. Full
financial-evidence preservation also remains unverified. No full employee
lifecycle, Epic, platform or owner completion is claimed. Central work
remains held and the auxiliary repository remains public.
