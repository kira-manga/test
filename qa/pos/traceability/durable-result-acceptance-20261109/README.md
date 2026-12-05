# Durable result acceptance before official RPC Receipt — 9 November 2026

Owners: [#48](https://github.com/ukkera/kmp-apps/issues/48) /
[#59](https://github.com/ukkera/kmp-apps/issues/59). Test-only increment. Production
dependency: `2714c958` (`fix(pos): retain durable business results before official RPC
Receipt`), based directly on `6c5f6863`. No production file is changed by this freeze.

**Status: expected behavior frozen before harness wiring; execution result recorded
separately below.** This is a focused regression set, not whole-design, admitted-RPC,
native, crash-recovery or owner acceptance.

## Design inputs

- Official P2pKit `0.8.0-rc12` candidate
  `docs/rpc/durable-result-acceptance.md`: callback ordering, typed success/business
  error acceptance, failure/cancellation behavior, best-effort Receipt and recovery
  limits.
- `docs/pos/original-handoff/POS_TEST_AND_QUALITY_PLAN.md` (atomic effects/result/audit
  and original-ID retry) and
  `docs/pos/original-handoff/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md`
  (persist before submit; lost response/restart; no exactly-once claim from library
  retry helpers).
- `docs/pos/original-handoff/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` `COMMITTED`
  original-result recovery and unresolved-operation semantics.
- `apps/pos/AGENTS.md` durable result/effects before success; current authority;
  unknown outcomes remain recoverable by the original operation identity.
- Existing POS client-journal requirement that a terminal result is retained durably
  before application acknowledgment/presentation.

## Frozen behaviors

The controlled accepting transport models only the official ordering contract:
`accept` runs after a decoded `Recorded` terminal reply and before the transport may
send its matching Receipt. It is NOT a real Host, wire Receipt or official SDK
execution.

| ID | Action | Required observable outcome |
|---|---|---|
| DR-A01 | Submit a staged valid intent through the actual workflow gateway; transport offers the exact `Recorded` reply to acceptance | The actual encrypted client journal reports `DURABLE` for the exact operation/result before acceptance returns. Receipt may be permitted only after that `result.durable` event. Acceptance runs exactly once; gateway returns `Recorded`; retained result survives journal close/reopen; application acknowledgment remains separate. |
| DR-A02 | Same submit, but the journal returns `UNAVAILABLE` (not `DURABLE`) from `remember` | Acceptance throws; Receipt is withheld; no `result.durable` event; gateway returns `Unresolved`/storage-uncertain; the original intent is still present with no recorded result and no acknowledgment. After reopen and restoring journal availability, `lookup` of the SAME operation ID with the original `Found` reply durably retains it and may then permit Receipt. No new operation ID and no second mutation. |
| DR-A03 | Transport offers a `Recorded` reply with (a) malformed typed result bytes, (b) a different operation ID, or (c) a different original actor | Typed association/decoding fails inside acceptance; Receipt is withheld; no journal result is written or acknowledged; gateway does not report `Recorded`; the original remains available for recovery. |
| DR-A04 | Cancellation while acceptance is suspended at the real journal write | Cancellation propagates; Receipt is withheld; no durable result or acknowledgment is recorded; the original remains pending under the same identity. After reopen, an absent current-writer lookup yields `Pending` for that same original; no replacement operation is staged or dispatched. Cancellation is never converted into success. |
| DR-A05 | Current credential lifetime is lost after the transport reply arrives but before acceptance persists | Acceptance rejects before journal `DURABLE`; Receipt is withheld; gateway returns an unresolved/session-ended outcome; original identity is retained. Restoring current authority permits `Found` lookup recovery of the same operation; no new mutation. |
| DR-A06 | Recover an already-terminal original through gateway `lookup`; transport offers `Found` to acceptance | The actual journal reports `DURABLE` for the exact result before Receipt; no execute/mutation occurs; gateway returns the original `Recorded` result; retained bytes survive close/reopen. |
| DR-A07 | Recovery returns `AbsentAtCurrentWriter`, `Deferred`, `IdentityConflict`, or a `Found` result with mismatched identity/invalid typed bytes | No application-durable acceptance is manufactured: absent yields `Pending` under the same identity; deferred/conflict/invalid yield unresolved/non-recorded outcomes. No journal result, acknowledgment or execute is produced. Repeating the same lookup does not create a new operation or dispatch. |
| DR-A08 | A plain `LocalMasterClient` transport (no acceptance interface) is used | Existing local behavior is preserved: the gateway may retain the result only after the ordinary call completes; no acceptance callback is invented and no terminal transport-Receipt claim is made. The actual journal still receives the exact result. |
| DR-A09 | Official transport bridge association (`Host` fingerprint/incarnation, procedure name/version, request ID, `HandlerFinished`) | **Unexecuted transport boundary in this increment.** Source review only. The controlled acceptance port cannot establish these facts, and this freeze does not substitute a fake SDK Receipt. |

`Receipt permitted` in the harness means the controlled accepting port returned from
`accept` normally and therefore models the official precondition for sending its
matching Receipt. It is not proof of wire delivery, Host receipt, cache eviction or
remote authority.

## Harness boundary

- Actual production paths: `LocalEndpointWorkflowGateway`, `GatewayAccess`
  acceptance routing, `LocalMasterClientResultAcceptance`, production typed result
  validation, real JVM AES-GCM private-file client journal (`JvmEncryptedClientIntentJournal`)
  with atomic replace/fsync, and production journal `DURABLE` results.
- Controlled: synthetic Master DATA/current view/replies and the accepting port's
  Receipt decision. No authority or financial effect is claimed from these replies.
- Not executed: official `RpcClient.callWithAcceptance` wire loopback, official Host,
  Receipt delivery/eviction, bridge Host/procedure/request checks, Android/iOS/desktop
  native storage or process kill. These remain explicit verification gaps.
- No permissive fallback is expected: invalid typed data, non-`DURABLE` journal writes,
  cancellation and lost current lifetime must not become accepted results.

## Frozen files

- `qa/pos/traceability/durable-result-acceptance-20261109/README.md` (this freeze)
- Test class: `DurableResultAcceptanceGatewaySupportingTest` plus controlled accepting
  port/fixture in `apps/pos/adapters/app-gateway/src/jvmTest/.../durableresultacceptancev1/`.

## Execution result — 9 November 2026

Frozen expectations above were not changed after execution. Harness commit:
`1367445c` on production dependency `2714c958`.

```text
:adapters:app-gateway:jvmTest
  --tests 'com.ukkera.pos.app.gateway.independent.durableresultacceptancev1.*'
  --tests 'com.ukkera.pos.app.gateway.independent.foodfinancialrpcv1.FoodFinancialRpcGatewaySupportingTest'
  --tests 'com.ukkera.pos.app.gateway.independent.foodfinancialrpcv1.FoodFinancialRpcEncryptedJournalSupportingTest'
```

JDK 21, `vps-build --profile normal`, shared POS lock, `--max-workers=2`,
in-process Kotlin, `-Xmx1536m -XX:MaxMetaspaceSize=768m`.

| Selection | Result |
|---|---|
| New DR-A class | **8 tests, 0 failures, 0 errors, 0 skips** |
| Existing FOOD financial gateway regressions | **7 tests, 0 failures, 0 errors, 0 skips** |
| Existing encrypted-journal gateway regressions | **6 tests, 0 failures, 0 errors, 0 skips** |
| **Focused total** | **21 methods, 0 failures, 0 errors, 0 skips** |

The new tests exercise the actual shared gateway acceptance routing, production typed
outcome validation and the real JVM encrypted client journal close/reopen. They do not
execute DR-A09: official `RpcClient.callWithAcceptance` wire loopback, the official
Host, bridge Host/procedure/request/`HandlerFinished` checks, Receipt delivery or
eviction. No native, Android/iOS/desktop process, crash/power-loss or owner acceptance
is claimed. No concrete defect in the tested POS acceptance paths appeared in this
focused run; the untested official-transport boundary remains a verification gap,
not a passing result.


## Root integration boundary

The frozen expectations and harness were integrated unchanged. Production
`9f2e2dad` additionally wires report audit acceptance through the actual native
file-receipt journal and checks the original caller's cancellation around retained
worker acceptance. Its affected batch passed nine existing report workflow tests,
eight physical-catalogue tests, JVM local-RPC compilation, Android app/runtime-harness
compilation and iOS local-RPC compilation. The 21 acceptance/FOOD results above
remain results on dependency `2714c958`; they were not repeated or relabelled as
execution of the report callback or detached-worker cancellation boundary. DR-A09
and installed/native execution remain unverified.

## DR-A09 successor record

The unexecuted DR-A09 transport boundary above was independently frozen and
[executed against the genuine official RPC client/host](../dra09-official-rpc-bridge-20261109/README.md).
The DR-A01–DR-A08 expectations and the 21-method result above are unchanged; the
successor does not claim real-TCP, native, installed or owner acceptance.
