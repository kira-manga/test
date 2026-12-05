# Native employee-policy activation prerequisite — 1 November 2026

**Integrated prerequisite source; full development incomplete.** Owning work:
#13 → #51 → #59. Independent business automation: #42; owner acceptance: #61.
Central implementation and verification remain held.

## Implementation and source review

The Android native owner now supplies a dedicated complete employee-policy action:
explicit original request/policy review, named company-head approval, retained
original dispatch, actual same-owner protected Room writer and read-only original
lookup. It reuses existing root/head keys, registry protection, native custody,
clock and lifecycle. Enrollment approval is not borrowed as policy authority;
no accepting callback, new root, SDK fork or insecure fallback is introduced.

The shared writer retains its complete-policy request digest, per-target CAS and
session-cap consequence. Native retained evidence binds the approved policy,
actual before account/policy, actual prepared child and final/outer settlement.
Negative results do not prove rollback or absence without the native exact cut.
Late connection recovery returns data only; it cannot sign, renew or dispatch.

Shared founder/enrolled history now reduces these policy events at their actual
ordered cut. Authentication, throttling, commands and historical receiving grants
use that cut's policy. Earlier registered command/rejection proofs retain their
original policy digest. Exact event, lineage, native-opened before/after plaintext,
current-image/count and actual-close admission remain mandatory. Unsupported,
missing or inconsistent history stays held; the original policy is not restored.
Existing schema and activate-policy request framing are unchanged. Old readers
without the new source support may hold the new history; never reset state to
make them reopen.

Separate security/service and shared integration source reviews accepted this
bounded prerequisite after correcting registry reopen capacity, exact approved
policy/effect binding, large-definition retention, delivery cleanup and incremental
identity reservations. These were source findings, not reproduced exploit or
runtime-failure claims. Source review is not native integration verification.

## Executed checks and exact limits

Verification used base `6d999ebc20dde3de66682dfbcc4ff57cc34b4d0b` plus the
production changes committed with this record. Those production files stayed
unchanged throughout these checks and integration. Documentation/freeze files do
not change the tested implementation. No application APK or native policy test
was built or run by this verification.

| Check | Actual result | Evidence boundary |
| --- | --- | --- |
| `:core:security:jvmTest`, `AuthorizationTest` and `PrincipalAndSessionTest` | **25 PASS** (14 + 11), zero failures/errors/skips | Existing shared security regressions; not new native policy activation tests. |
| `:core:database:jvmTest`, `RetainedCommandCodecTest` | **28 PASS**, zero failures/errors/skips | Existing retained-command codec regression; not durable activation or cold startup. |
| `RoomCurrentLocalAuthorizationTest`, `AtomicityTest`, `LifetimeTest` | **49 FAILED** (17 + 12 + 20), zero skips; all before behavioral assertions | The unchanged legacy fixture calls `buildMasterRoom` and is refused by the existing owned-history guard. No permission, atomicity or lifetime behavior was verified by these runs. |
| Security and database JVM production compilation | **Executed successfully** | Compiles shared implementation; not runtime acceptance. |
| `:core:database:compileAndroidMain` and security Android dependency | **Successful**; database task executed, security compilation succeeded in the initial command and was up to date in the final command | Includes the native service integration, not app installation/API24/API31 operation. |

The initial combined invocation stopped during dependency compilation with
`Gradle build daemon has been stopped: since the JVM garbage collector is thrashing`.
A targeted retry reached the database tests and preserved their failures. A
separate Android compilation then succeeded. No source, guard or expected result
was changed to make these checks pass.

All 49 fixture failures report:
`Legacy master opener cannot construct the owned history profile; original native startup required`.
The pre-existing [guard](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/ProtectedLocalSchema.kt)
and [fixture](../../../../apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/LocalSecurityStoreFixture.kt)
were unchanged by this increment. This establishes a fixture/startup blocker,
not a demonstrated new policy defect or a passing production integration result.
Normal logs and JUnit reports were retained; rerunning the unchanged fixture or
bypassing original native startup would not verify the required behavior.

## Independent specification and evidence limits

[Employee-policy restart v1](../../freezes/employee-policy-restart-v1/README.md)
freezes six requirement-derived business cases, including distinct known-P1
corruption, uncertain enabling activation and uncertain first-receipt histories.
**All six cases and three failure histories remain NOT_RUN; concrete native,
wire and fault bindings remain UNBOUND.** Per-target complete-policy atomicity
is required; an unspecified cross-account shared activation package is not assumed.

The separately reviewed [native receipt fixture binding v1](../../freezes/retail-customer-receipt-native-binding-v1/README.md)
freezes actual generated-identity/time capture rules and exact stock/money values.
All five bounded checks for FOUNDER and ENROLLED remain **NOT_RUN/UNBOUND**.
It does not replace older literal, date, equality, capacity or fault oracles.

## Remaining development

- Genuine native approval/activation, protected SQLite, complete cold-process
  startup, changed-session/current-permission, cancellation/race/response-loss and
  backup/restore execution against independently bound cases.
- Complete delegated local policy administration and its application workflows;
  this named-head prerequisite is not their completion.
- Genuine paid-original receipt fixtures and admitted official-P2pKit RPC. The
  upstream [session provenance/closure issue](https://github.com/p2pKit/P2pKit/issues/531)
  remains open; controlled ports or same-device runs cannot qualify actual LAN RPC.
- Native Apple/Desktop adapters and installed Android/API24+ behavior. No new APK,
  installation or owner-ready build follows from this source checkpoint.
