# Authentication codec / TCP / Room supporting slices — 11 November 2026

Status: **PASS within the supporting scope below**. The final four exact-assertion
TCP/Room methods passed at clean source
`12e1bcc9a2b37c61654c9b4f7b32acc7cf0f78df`, with zero failures/errors/skips.
The implementer wires existing independently frozen expectations and does not
claim new independent test design or review. [Results, source and report hashes](results.json).

The new four-method `RoomAuthenticationTcpFrozenSlicesTest` joins the unchanged
production authentication request/response codecs, official P2pKit `0.8.0-rc12`
Host/Clients and strict `OrganizationLan` TCP to the actual grouped
`JvmLocalMasterService`/Room authentication endpoint. Each method owns a fresh
Host/Client JVM pair in two isolated network namespaces, with two distinct SDK
client identities. Frozen auth-v1 identities, activated policy, protected account
provisioning, JCA keys and monotonic environment come from the existing controlled
schema-7 fixture. A starts without a session and logs in through the socket;
there is no seeded bearer. Fixture inputs travel in memory over the pinned,
encrypted test socket. Outgoing/decoded password copies are cleared.

**The bootstrap and handler are test-only.** The handler explicitly maps the two
pinned SDK fingerprints to the fixture's synthetic peer connections/admissions.
It calls the actual Room service and uses the production authentication codecs,
but does not construct `LocalRpcMasterAuthenticationIngress`,
`LocalMasterRpcPeerRegistration`, `LocalRpcOriginalClientOwner` or
`LocalRpcRemoteAuthenticationService`. No native capability is forged and no
accepting production seam is added. Test-source friendship and the reverse test
dependency are confined to `core/database` JVM tests.

| Existing frozen observables | Bounded executor observation |
| --- | --- |
| auth-v1 I005; STC-S01 | Real login/current; logout revokes original credentials, repeated current refuses and refresh refuses. Fresh protected reads show no active A session. |
| STC-S09; auth-v1 refresh slices | Rotation returns actual successor credentials, preserves actor/device and original work deadline; old access refuses and successor current succeeds. Fresh read confirms one active session and its REFRESHED audit. |
| auth-v1 I009/E005; STC-S10 | Unconfirmed other-device login requires explicit move and preserves the original. Confirmed move preserves the actor/branch, selects the other device, invalidates old access/refresh and leaves one active successor. |
| auth-v1 `refresh_wrong_device` slice | Actual refresh on the other pinned SDK client/fixture device refuses. Original remains current and its observed protected account/issuance facts are unchanged. |

Every variant compares unrelated B/M protected account facts and still-current
sessions, unchanged A policy, and exact no-change rows in operation results,
aggregates, unique claims, journal envelopes and outbox intents. These fixtures
contain no business transaction/cash baseline; empty-table preservation is not
financial or cash-custody qualification. Host success is written only after the
grouped service confirms its actual close. No process restart is simulated.

The [pre-execution binding](preexecution-binding.json) identifies the parent
revision and frozen, preserved harness and new executor hashes. Original frozen
cases, prior same-device assertions and fixtures remain unchanged. The wire
procedure here is the one-shot `pos.auth.exchange/v1`; v2 CURRENT renewal is not
exercised by this new TCP adapter.

## Executed checks and retained failures

| Execution | Actual result |
| --- | --- |
| Initial attempt | Full local-RPC suite: **208 methods / 26 suites**, zero failures/errors/skips. Database test compilation then failed because two SDK authorization predicates used the wrong receiver. No database test ran. |
| First corrected database selection | **32 methods / 7 suites**, zero failures/errors/skips: four initial TCP slices, 28 preserved regressions. This precedes exact refusal/current-association tightening. |
| Exact-assertion attempt at `b9f7598b` | **4 harness setup failures** before Room/authentication execution: Java's interface lookup returned null for the just-created unconfigured veth. No authentication outcome was observed in this attempt. |
| Final corrected run at clean `12e1bcc9` | **4 exact-assertion TCP/Room methods**, zero failures/errors/skips; `BUILD SUCCESSFUL in 2m`. Each has actual Host/Client pass markers, distinct SDK identities and a recorded native interface index. The actual grouped service closed before Host success. |

The latest result for **240 distinct methods / 33 suites** is passing: the final
four, the unchanged 28 database regressions and the preceding 208 local-RPC
methods. **These did not all execute at one head.** Repeated early/final methods
are not added to that total. The 28 include four same-device client-retirement,
two observation-race, five administration/client-retirement, one auth-v1 stored
host-slice and sixteen existing DR-A09 memory/TCP methods. Existing TCP methods
still use eleven fresh namespace pairs.

The [compile correction](compile-correction-binding.json),
[exact assertion binding](exact-assertion-binding.json) and
[native interface correction](native-interface-binding.json) preserve both
failures and the source changes. The exact refusal and complete current identity/
policy checks reuse the existing frozen auth-v1 helper assertions; declared
own-order/cash grants are also checked. The final fix only changes native link
census and records exact disposable names/index. The four failed setup pairs
were removed after checking their exact native indices, reciprocal peers and
unconfigured state. Other links were preserved. No owned veth remains after the
final passing run. No production source, frozen expectation, schema or native
budget changed. Raw logs, XML, fixture databases and diagnostics remain local.

From `apps/pos`, the initial selection was:

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationClientRetirementFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationObservationRaceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.AuthV1StoredServiceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.independent.dra09officialrpc.*' \
  :adapters:local-rpc:jvmTest --console=plain
```

The first corrected database run used the same database selectors, without
rerunning the already-passing local-RPC task. Both later runs selected only the
four changed methods:

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest' --console=plain
```

JDK 21 and a disposable Linux executor with network-namespace/veth capability
are required. Without the explicit opt-in these four methods skip; a skipped
ordinary-host run is not TCP evidence. All hashes and per-attempt XML counts,
method names, timestamps and log hashes are recorded in `results.json`.

## Limits

These supporting slices do not qualify the actual POS authentication ingress,
native physical-peer registry, original Host/Client owners, admission/enrollment,
remote authentication owner, decoded-retention/authorization scope machinery,
response disclosure/reclamation under revocation, installed UI retirement,
client durable credential adoption, crash/lost-response recovery, clock expiry,
financial/cash custody, platform composition or entire frozen scenarios.
The preserved same-device regressions retain their own narrower evidence.
No required implementation gap is moved to the device campaign. #13/#59 and
Epic #3 remain open; central remains held and the auxiliary repository stays
PUBLIC. The original unsplit native 30,000-ms budget and retained financial and
renewal unknowns are unchanged. No Actions, native package or runtime campaign
is run for this test-only increment.
