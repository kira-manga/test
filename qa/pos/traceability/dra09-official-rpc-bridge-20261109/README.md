# DR-A09 official RPC transport bridge verification — 9 November 2026

**TCP successors:** the separately recorded direct-SDK DR-A09-01 and POS-bridge
DR-A09-02 now have genuine two-process TCP supporting passes. See the
[source-bound successor evidence](../dra09-two-endpoint-tcp-20261109/README.md).
The original in-memory execution and its historical limits below remain intact.

Owners: [#48](https://github.com/ukkera/kmp-apps/issues/48) /
[#59](https://github.com/ukkera/kmp-apps/issues/59). Test-only increment on
production `37f8285b`. This record closes only the previously unexecuted DR-A09
verification gap in
[the durable acceptance freeze](../durable-result-acceptance-20261109/README.md).
That record's DR-A01–DR-A08 expectations and **21-method result** are preserved
unchanged; this record does not re-label them, and it does not claim native,
installed, admitted-peer, crash or owner acceptance.

**Status: expectations frozen before harness wiring. Execution result is recorded
separately below.**

## Design inputs

- Official P2pKit `0.8.0-rc12` tag `v0.8.0-rc12`,
  `docs/rpc/durable-result-acceptance.md`: callback association metadata, callback
  ordering, Receipt withholding on failure/cancellation, best-effort Receipt and
  recovery limits.
- Official rc12 public API `RpcClient.callWithAcceptance`, `RpcHost`,
  `RpcResultAcceptance`, `RpcCallObservation`, `RpcExecutionEvidence`,
  `RpcHostRequests`; the real JVM `RpcPlatform.jvm` and `OrganizationLan` public
  construction path.
- POS `LocalMasterClientResultAcceptance` contract: ordinary calls without a durable
  consumer withhold Receipt; a failed/cancelled callback withholds Receipt and
  preserves the original operation for current-authority lookup.
- `LocalMasterClientRpcBridgeV1` public contract: the fixed procedure/request is
  accepted only when the decoded terminal reply is associated with the selected
  Host fingerprint, a non-blank Host incarnation, the exact procedure name/version,
  the actual request ID and official `HandlerFinished` evidence.
- `apps/pos/AGENTS.md`: durable result/effects before success; current authority;
  unknown outcomes remain recoverable by the original operation identity.
- Original requirements: persist before submit; lost response/restart; no
  exactly-once claim from transport retry.

## Frozen sub-cases

The official `RpcClient`, `RpcHost`, authenticated-v2 identity, Noise handshake,
framing and RPC engines run for real. The byte path is a **test-only in-memory
loopback transport** registered through the official public
`TransportFactory`/`DataTransport` SPI. It is not a production transport, does not
open a socket or alter `OrganizationLan` policy, and exists because the official
strict RPC LAN profile deliberately rejects same-host hairpin connections. The
`RpcPlatform` Kotlin-internal constructor is instantiated reflectively only inside
this test harness; normal application code must use the official platform factory.
No production source or accepting provider is changed. This is not a real-TCP,
physical cross-device, Android, iOS, admitted-peer or owner acceptance run. Identity
and trust stores are test-only in-memory implementations of the official public
interfaces; trust pins are controlled pre-established DATA. The POS association
objects are synthetic DATA built from the actual running SDK identities. The
pairing/enrollment ceremony and native custody/device admission are not exercised.

| ID | Action | Required observable outcome |
|---|---|---|
| DR-A09-01 | Direct official `RpcClient.callWithAcceptance` to the genuine official `RpcHost` probe procedure; acceptance callback writes and fsyncs a marker file | The callback runs exactly once, in the caller coroutine, before any Receipt. It observes the exact Host fingerprint, a non-blank Host incarnation equal to the Host runtime's `hostIncarnation`, the exact procedure name/version, the actual request ID from `RpcCallDetails` and the Host history entry, and `HandlerFinished` evidence; its call stage is still nonterminal. The Host result body is retained while the callback is suspended. After the callback returns, the marker exists, the matching Receipt is delivered (Host retained payload drops while the tombstone record remains), and the client call succeeds. |
| DR-A09-02 | POS `LocalMasterClientRpcBridgeV1` bound to the genuine selected Host and Client executes a fixed `pos.business.execute/v1` request with a durable acceptance consumer | Bridge admission succeeds only from the actual SDK identities; the consumer runs exactly once before Receipt, observes the exact POS operation/actor/result bytes, and the marker is fsynced before returning. While suspended the Host entry is `Succeeded` with the exact procedure/version/request ID and its result body is retained. After return the bridge reports the exact `Recorded` reply, the marker exists, and the matching Receipt drops the Host body while the record tombstone remains. No second handler execution occurs. |
| DR-A09-03 | Same bridge execute with **no** durable consumer (`acceptRecorded = null`) | The bridge returns the validated `Recorded` result unchanged, no acceptance callback is invented, no marker is written, and Receipt is withheld: the Host result body remains retained after the ordinary call returns. No authority or durability claim is made. |
| DR-A09-04 | Bridge acceptance consumer throws a distinct application failure | The same failure propagates out of the bridge, Receipt is withheld, no marker is written, the exact Host result body remains retained and the Host recorded exactly one execution. A later bridge `lookup` of the **same** operation with the Host's `Found` reply succeeds through a consumer and performs no second execute. |
| DR-A09-05 | Caller cancellation while the bridge consumer is suspended at acceptance | Cancellation propagates, Receipt is withheld, no marker is written, the Host result body remains retained, exactly one execution occurred and the call is counted cancelled. Cancellation is never converted into success. |
| DR-A09-06 | Currentness is lost: (a) `bridge.deny()` before the call; (b) revoke the selected Host trust through the official `RpcTrust` before the call; (c) `bridge.deny()` while the acceptance consumer is running and return normally | (a)/(b): `isCurrent()` is false, the bridge call fails before any Host admission, the Host has zero accepted/completed calls and no result record, no marker is written, and no Receipt is involved. (c): the bridge's post-acceptance currentness check rejects, Receipt is withheld, the Host result body remains retained, exactly one handler execution occurred and the caller does not receive success. |
| DR-A09-07 | Genuine Host returns a syntactically valid POS execute response with (a) a different requesting actor or (b) a different recorded operation ID | The bridge rejects inside acceptance before the consumer and before durable retention; Receipt is withheld, the Host result body remains retained, the Host recorded one completed handler, no marker is written and the caller receives a failure. |
| DR-A09-08 | Host registers only `pos.business.execute/v2`; the bridge selects fixed `pos.business.execute/v1` | The call is refused before handler entry; no acceptance consumer runs, no marker is written, the Host accepted/completed zero calls and reports one refused attempt, and the client observes an `UnknownProcedure` failure. |

`Receipt delivered` is observed only through the official Host's retained result body
dropping while its non-reinvocable record remains. It is not a wire capture, a
cross-process Receipt proof, an eviction guarantee or an exactly-once claim.

## Frozen expectations

- Every positive acceptance callback runs **exactly once**; no callback runs on
  refusal, unknown procedure, currentness loss or cancellation.
- No durable marker exists before its callback returns; a marker, once written, is
  complete and fsynced.
- Currentness loss before the call suppresses Host admission; currentness loss during acceptance suppresses Receipt before the bridge returns success.
- A Receipt is permitted only after a successfully returned acceptance callback.
  Failed/cancelled/currentness-refused/no-consumer calls leave the Host result body
  retained (no observed drop within 1.5 seconds after the call returns).
- The exact Host association is checked against the actual official runtime:
  fingerprint, non-blank incarnation, procedure name/version, request ID and
  `HandlerFinished`. No synthetic identity, fabricated Host or fake Receipt is
  accepted as proof.
- The bridge's fixed `pos.business.execute/v1` selection is exact; a v2-only Host
  is not silently downgraded/accepted.

## Frozen files

- This record.
- New test/harness sources only under
  `apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/independent/dra09officialrpc/`.
- One test-only `p2p-network-provisioning-desktop:0.8.0-rc12` dependency in
  `core/database` JVM tests for the official JVM manual endpoint manager.
- No production source, production dependency/version, accepting provider, wire
  format or native identity is changed.

## Execution result — 9 November 2026

The recorded run used the frozen set above without changing it on harness commit
`72035651` (integrated byte-identically into the primary branch as `d45c2f3e`). An earlier harness-validation iteration added DR-A09-06(c) to close the currentness-suppression
gap before this final run; the old harness-validation attempts are not counted as
passing evidence. Focused command (JDK 21, `vps-build --profile normal`, shared POS
lock, `--max-workers=2`, in-process Kotlin, `-Xmx1536m -XX:MaxMetaspaceSize=768m`):

```text
:core:database:jvmTest
  --tests 'com.ukkera.pos.database.independent.dra09officialrpc.*'
:adapters:app-gateway:jvmTest
  --tests 'com.ukkera.pos.app.gateway.independent.durableresultacceptancev1.*'
  --tests 'com.ukkera.pos.app.gateway.independent.foodfinancialrpcv1.FoodFinancialRpcGatewaySupportingTest'
  --tests 'com.ukkera.pos.app.gateway.independent.foodfinancialrpcv1.FoodFinancialRpcEncryptedJournalSupportingTest'
```

| Selection | Result |
|---|---|
| Frozen DR-A09 class (8 methods; DR-A09-06 has three currentness variants) | **8 tests, 0 failures, 0 errors, 0 skips** |
| Existing DR-A acceptance gateway class | **8 tests, 0 failures, 0 errors, 0 skips** |
| Existing FOOD financial gateway regressions | **7 tests, 0 failures, 0 errors, 0 skips** |
| Existing encrypted-journal gateway regressions | **6 tests, 0 failures, 0 errors, 0 skips** |
| **Focused total** | **29 methods, 0 failures, 0 errors, 0 skips** |

The run exercised the genuine official rc12 `RpcClient.callWithAcceptance` callback
and Host procedure over the test-only loopback bytes, the exact Host
fingerprint/incarnation/procedure/request-ID/`HandlerFinished` association, the POS
`LocalMasterClientRpcBridgeV1` fixed v1 call, durable-before-Receipt ordering,
Host-body retention while acceptance is suspended, Host-body drop after the returned
acceptance Receipt, no-consumer withholding, failure/cancellation/currentness
suppression, typed actor/operation rejection and a v2-only Host refusal.

No POS production defect appeared in this focused run. One concrete environment /
fixture finding is recorded: the official strict `OrganizationLan` path rejects any
destination address assigned in the same network namespace (`allowsJvmSocketPath`
self/hairpin check). Therefore a single-process same-host real-TCP RPC loopback is
not available through `RpcPlatform.jvm`; real TCP would require two separately
admitted namespaces/machines and a two-process harness. That path remains
**unexecuted**. The harness instead uses the official transport SPI over in-memory
bytes; no OS non-loopback address is needed because the fixture does not call
`getManualConnectionInfo`. Forged Host association
values (lying fingerprint/incarnation/procedure/version/request ID) are not
constructible through the official public Host API and remain unexecuted; the
genuine positive association is verified against the actual Host runtime and the
bridge's typed negative actor/operation cases. Native identity custody, pairing
enrollment, native storage, Android/iOS/desktop execution, process kill and owner
acceptance remain unverified.
