# LAN reply-retention investigation — 15 November 2026

Issue [#88](https://github.com/ukkera/kmp-apps/issues/88) remains open. The owner
has approved a separately versioned independent retention addendum, subject to
[strict preservation and evidence requirements](../../../qa/pos/requirements/OWNER-RPC-RETENTION-ADDENDUM.md).
No original frozen test, assertion or historical failure has been changed.

## Original test and fresh execution

The historical frozen DR-A09-03 failure remains **FAIL**: its shared
`retainedPayloadBytes` sample changed from 359,583 to 250,033 after 1,500 ms.
That failure is not reclassified by later results.

Two ordinary uninstrumented runs used repository revision
`459296fb230f233e2a031f49c2851cd7b8edc80e` (application source
`91fd8c2e340fdfe846764914a2eb7baf4114f04f`), official P2pKit
`0.8.0-rc12`, JDK 21.0.12 and genuine TCP between separate JVM processes in
Linux network namespaces/veth:

| Unchanged selection | Passed | Failed/errors | Skipped | Duration |
| --- | ---: | ---: | ---: | ---: |
| DR-A09-03 focused method | 1 | 0 | 0 | 22 s |
| Entire `Dra09TcpNamespaceSupportingTest` class | 8 | 0 | 0 | 47 s |

The focused method is included in the class; these are eight distinct methods,
not nine. This is not a new execution of all fifteen previously selected TCP
methods. The fixture uses synthetic trust and does not qualify native device
admission, the complete production LAN composition or physical-device operation.

## Counter discrepancy: source inference

The official released source shares the payload budget between the Host engine,
RPC link and protocol. Temporary send allowances can be released while the
cached terminal reply remains owned. The historical fixture's response and wire
sizes produce this exact arithmetic:

| Quantity | Bytes |
| --- | ---: |
| Serialized response | 15,281 |
| RPC wire frame: response + 56-byte header + 20-byte procedure name | 15,357 |
| RPC writer allowance: 2 × wire + 1,024 | 31,738 |
| Protocol send allowance: 4 × wire + 16,384 | 77,812 |
| Combined temporary allowances | **109,550** |
| Historical counter decrease: 359,583 − 250,033 | **109,550** |

Source references: [shared Host budget](https://github.com/p2pKit/P2pKit/blob/v0.8.0-rc12/library/p2p-rpc/src/commonMain/kotlin/dev/p2pkit/rpc/RpcHost.kt#L275),
[Host completion/cache](https://github.com/p2pKit/P2pKit/blob/v0.8.0-rc12/library/p2p-rpc/src/commonMain/kotlin/dev/p2pkit/rpc/internal/RpcHostEngine.kt#L610),
[writer allowance](https://github.com/p2pKit/P2pKit/blob/v0.8.0-rc12/library/p2p-rpc/src/commonMain/kotlin/dev/p2pkit/rpc/internal/RpcLink.kt#L181),
[protocol allowance](https://github.com/p2pKit/P2pKit/blob/v0.8.0-rc12/library/p2p-core/src/commonMain/kotlin/dev/p2pkit/core/protocol/DefaultP2pProtocol.kt#L39).

This is a source-derived timing explanation with an exact matching difference.
It does **not** directly observe the original failing process or prove that its
reply body remained retained. The two fresh runs did not reproduce the failure;
their first observed stable sample was 250,033. No premature Receipt, lost reply
body, duplicate execution or production defect has been established by those runs.

## Controlled runtime reproduction, separately instrumented

A separate direct-JVM run retained the unchanged compiled DR-A09-03 endpoint and
assertion, the official rc12 binaries and real TCP. A read-only JDI observer
suspended only the selected Host writer at two release boundaries (114 ms and
51 ms). It did not mutate fields, pin payloads or replace the SDK/transport.
This intentionally controlled schedule is **not** an ordinary spontaneous rerun.

The original assertion failed with the exact historical values, **359,583 →
250,033**. Direct runtime observations established:

| Actual release | Shared budget before | Shared budget after | Cached reply |
| --- | ---: | ---: | --- |
| Protocol send lease, 77,812 bytes | 359,583 | 281,771 | Same retained body |
| RPC writer scratch lease, 31,738 bytes | 281,771 | 250,033 | Same retained body |

The same request record, cached result, body handle and storage identity remained
present across both releases. Its 15,281-byte content had an unchanged SHA-256
digest. After writer completion the cache still held one live body reference;
the body lease was released only during Host shutdown after the assertion failed.
No Receipt applied in this run. This directly demonstrates that the exact counter
decrease can occur while the actual reply remains retained. It cannot retrospectively
instrument the earlier historical process or qualify another lifecycle boundary.

The original endpoint exited with its preserved assertion failure; the coordinator
then terminated the waiting Client. The observer also exited exceptionally on
VM disconnection during shutdown. Relevant release/body observations completed,
but that observer shutdown defect prevents treating this attempt as a clean
completed lifecycle-suite pass. Earlier incomplete instrumented attempts remain
retained. Executed source/class/artifact identities and commands are recorded in
local evidence; no whole moving application revision is asserted by this run.

## Separate two-Client retention and Receipt observations

A supporting official-SDK fixture subsequently ran with one Host and two
independent Client processes over TCP. Ordinary and read-only instrumented runs
remain separate. Both runs checked every frozen reply byte, one handler entry per
original, and fixture-file force/atomic publication/independent-process reopen
before returning from the SDK acceptance callback. These are synthetic scoped
authority and fixture files, not genuine POS admission or protected POS journals.

| Run | Outcome | Observation limit |
| --- | --- | --- |
| Ordinary, uninstrumented | Host and both Clients exited 0 | Exact replies, independent acceptance and one same-live-call Status recovery; no direct per-body or applied-Receipt visibility. |
| Instrumented, settled send owners | Host, both Clients and observer exited 0 | Actual SendTicket completion left one cache reference before acceptance. Each matching scoped Receipt applied and released its exact body lease, with zero references and a null storage-data field. |
| Earlier instrumented timing | All four processes exited 0 | Receipt removed cache ownership while a real SendTicket still held the body; final release followed actual send completion. No deterministic held-owner test boundary was established. |

In the settled-owner run, A's cleanup left the same B storage and every unaccepted
B reply byte intact. B recovered once through Status on its original live call,
without handler reinvocation, and later completed its own acceptance/Receipt.
Both bodies were then logically released; retained tombstone metadata was not
mistaken for reply content or physical heap zeroization.

This observes the bounded transport/instrumented no-in-flight-owner property of
frozen **RRV21-005(a)**. It does not pass the whole case or either retention suite.
The full deterministic remaining-owner variant, two completed recoveries,
denied-then-resubmitted matching Receipt, failure/cancellation cuts, genuine POS
authority/storage, and disruption/restart variants remain incomplete. Public rc12
does not expose every required fault/retransmission control; a fresh call or
business Lookup cannot substitute for the original transport call.

The later observer exited cleanly. The earlier controlled original failure and its
exceptional observer shutdown remain unchanged. Original test sources, protected
historical evidence, and every frozen 2.0.0/2.1.0 design artifact were rechecked
unchanged. Original FAIL, fresh ordinary results and additive observations are
independent records.

## Required next evidence

Keep original and additive outcomes independently visible. Execute the separately
frozen retention design against the unmodified official runtime, directly observe
same-original retained content and ownership, supported retransmission without
reinvocation, durable acceptance, applied Receipt and actual body release. Cover
independent concurrent replies and supported transport recovery.

Complete the remaining lifecycle and production evidence.
Read-only instrumented scheduling is separately identified under the
[additive observation contract](../../../qa/pos/contracts/rpc-reply-retention-observation-v2.md);
it cannot replace an ordinary frozen run. Unsupported public controls or missing
production fixtures remain explicit gaps rather than fabricated passing variants.

A new passing test alone does not resolve #88. LAN development completion and
real-device acceptance remain unachieved.
