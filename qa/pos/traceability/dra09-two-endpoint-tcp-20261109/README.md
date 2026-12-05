# DR-A09 genuine two-endpoint TCP slice — 9 November 2026

**PASS: one selected JVM method, zero failures/errors/skips.** This executes the
existing frozen DR-A09-01 association, response-retention and durable-acceptance
observations through genuine official rc12 JVM LAN sockets. It does not close
all DR-A09 cases over TCP or establish installed POS/native custody acceptance.

## Contract and execution binding

The expectations precede this wiring in the [DR-A09 frozen qualification and
execution record](../dra09-official-rpc-bridge-20261109/README.md), specifically
`Dra09OfficialRpcBridgeSupportingTest.dra0901OfficialAcceptanceObservesExactHostAssociationBeforeReceipt`.
The new harness changes endpoint execution and orchestration. It does not change
a production transport, frozen requirement or expected business result.

- Harness introduced: `14ae7b51`.
- JVM child entry-point correction and tested relevant source: `1576c6de`.
- Active method: `Dra09TcpNamespaceSupportingTest.dra0901OverTwoGenuineTcpEndpoints`.
- Official dependency: P2pKit `0.8.0-rc12`, ordinary `RpcPlatform.jvm` factory.
- Two independent JVM processes, each created by `unshare --net`, joined only by
  an isolated veth pair. The Host and Client each have a distinct IPv4 address and
  interface in their own namespace. Both use unchanged strict `OrganizationLan`.
- No reflection, transport SPI override, byte pipe, proxy or same-namespace
  hairpin exception is used in this slice.
- Identity values live in the existing test-only memory-store implementation.
  Actual SDK public fingerprints are exchanged as controlled out-of-band trust
  pins. This is not native identity storage, pairing or device enrollment.

The call verifies exact Host fingerprint, nonblank/equal Host incarnation,
procedure name/version, request-ID association and `HandlerFinished`. The Host
observes a retained successful result while the Client's acceptance callback is
suspended and before the acceptance marker exists. The Client writes and forces
the matching marker file before returning from acceptance. The Host then
observes retained payload reduction and exactly one accepted/succeeded call.
This is a file-force and live protocol ordering observation, not power-loss or
filesystem directory-publication qualification.

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests com.ukkera.pos.database.independent.dra09officialrpc.Dra09TcpNamespaceSupportingTest
```

Execution requires a disposable Linux executor with genuine namespace/veth
capabilities and JDK 21. Without explicit opt-in, this method reports skipped;
that is never counted as TCP qualification. The selected opt-in run completed
`BUILD SUCCESSFUL`, with XML counts `1 / 0 / 0 / 0` and SHA-256:

```text
472913e5604c9209482ef2290bc8b853c594dd81abce33f2df6e0d5152abde35
```

## Preserved failure

The first run at `14ae7b51` compiled but failed before either endpoint booted:
Kotlin inferred a non-void return type for the child entry point. No RPC assertion
ran. `1576c6de` explicitly returns `Unit`; the rerun above then passed. The first
XML and command log remain retained locally as failed evidence.

## Limits

No packet capture, real network adapter, separate physical machine, native
identity/custody, POS bridge over TCP, enrollment, process-restart/crash recovery,
power loss, receipt retry/fault campaign, financial effects or owner acceptance
is established. The earlier eight in-memory official-SDK methods and this one
TCP method are distinct execution layers. They are not nine fully independent
frozen scenarios or full LAN/platform acceptance.

## POS bridge TCP successor wiring — 10 November 2026

The separate `dra0902BridgeOverTwoGenuineTcpEndpoints` executor wires the existing
[frozen DR-A09-02](../dra09-official-rpc-bridge-20261109/README.md#frozen-expectations)
inputs/assertions to the same two-process namespace/veth topology. Its Host
registers the original `pos.business.execute/v1` and lookup carriers; the Client
calls the actual `LocalMasterClientRpcBridgeV1`. Exact committed operation/actor,
4,096 response bytes, one execute/no lookup, retained Host payload while the
acceptance consumer waits, forced marker before Receipt, successful Host entry,
body reduction and current bridge/successful Client remain the required outcomes.
The existing controlled association builder is split at its immutable Master
DATA boundary so the Host's real SDK identity can cross the process boundary;
no native key, pairing ceremony or production approving provider is added.

This is executor wiring of existing expectations, not a new independently
authored oracle. The existing eight in-memory test methods and the original
DR-A09-01 endpoint assertions are preserved. The selected bridge TCP method and
the eight fixture regressions require execution; no successor pass is claimed
from source changes. Earlier DR-A09-01 evidence and its limits remain unchanged.

### Executed bridge TCP successor

Clean source `f2666725` passed the selected bridge TCP method and all eight
preserved official-SDK memory regressions: **9 tests, zero failures/errors/skips**,
`BUILD SUCCESSFUL`;38 tasks,14 executed. [Commands, XML hashes and exact limits](bridge-check-results-20261110.json).
The real POS bridge now has a genuine TCP acceptance/Receipt-ordering supporting
result in addition to the earlier direct-SDK TCP case. Two actual JVM processes,
namespace/veth isolation, strict `OrganizationLan` and ordinary SDK factories were
used. The consumer waited while Host retained the response, then forced its
marker before returning; Receipt subsequently reduced Host payload. Exactly one
execute and no lookup occurred, and the exact operation/actor/response/currentness
assertions passed. The original direct-SDK TCP method was not rerun.

The preceding no-POS-bridge-over-TCP limitation describes the earlier9 November
run. The new slice still uses controlled identity stores, association/approval
DATA and pre-established trust pins. It does not establish native custody,
pairing, actual financial/Room effects, installed-platform or failure/restart/
power-loss/owner acceptance. No production source or independent design changed.
