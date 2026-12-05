# Explicit original Master LAN activation and selected Client attachment

Frozen version **1**, 3 November 2026. Every case and qualification below is
**NOT RUN**; no implementation revision or execution evidence is claimed.
Inputs and expectations are frozen with [fixtures.json](fixtures.json). A correction
requires a separate version and rationale while preserving this version and any result.

This #49 scope covers explicit LAN start of the current operational-service-retained
original official Host and manual numeric connection of the qualified selected-original
Client. Identity acquisition remains non-networking. The Host requires genuine protected
admission/trust and an explicitly supplied `OrganizationLan`; the Client uses its
internally retained approved same-target/action Master pin. Neither path grants employee
authority. Duplicates retain the same owned work; conflicting Client endpoints cannot
silently retarget. Retirement fences publication, drains owned work and awaits actual
close before native release. A failure is never a running/connected result.

## Sources and layers

Source paths below are relative to `qa/pos`. Section names and numbered requirements
are citations; the original scenario anchors represent this boundary's contribution,
not completion of an entire business scenario.

| Ref | Source sections |
| --- | --- |
| O | `requirements/OWNER-DIRECTIVE.md`: Test-design separation; `requirements/OWNER-DEVICE-VERIFICATION.md`: implementation/deferred-runtime distinction |
| T | `requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md`: §3 P2pKit/authentication/protected-storage checks; §4 Platform host design; §6 coroutine ownership; §8 P2pKit integration |
| A | `requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`: §1 items 1–4, 11, 14, 16; §4.1; §5; §18.1, §18.7–18.8 |
| B | `requirements/original/POS_ACCEPTANCE_SCENARIOS.md`: OWN-01/02; REL-01/03/04/06/07; UX-04/06/07; Completion evidence |
| Q | `requirements/original/POS_TEST_AND_QUALITY_PLAN.md`: §3 layers; §4.2 N1–N5; §4.3 platform roles; Q-SEC-01/02/04/06/08/09; Q-RES-02/04/09/10; §14 platform matrix |
| T09 | `requirements/original/POS_AGENT_TASKS.md`: T09 — master hosting and RPC adapters |
| H | `contracts/master-rpc-host-handoff-v1.md`: requirements 1–6 and evidence boundary |
| M | `contracts/master-original-data-v1.md`: Immutable original; Native history compatibility; Verification boundaries |
| C | `contracts/client-selected-master-trust-v1.md`: Existing-only native handoff; Single selected original; Verification boundary |
| D | `contracts/client-original-publication-v1.md`: requirements 1–5 and evidence boundary |
| I | `contracts/local-rpc-current-identity-v1.md`: credential, currentness, disclosure and retirement bullets |
| P | `contracts/LOCAL-RPC-PHYSICAL-SESSION.md`: Observable requirements; Evidence boundary |
| S | `contracts/LOCAL-RPC-IDENTITY-v1.md`: Required behavior; Verification boundary |

**SUP** means a supporting common refusal/ownership test using controlled public seams.
It proves only its stated bounded behavior. Synthetic role completions cannot prove
native originals, LAN, trust, persistence, actual SDK close or application hosting.
**PROD** means required non-device integration through the actual operational service,
official matching core/LAN/RPC artifacts, genuine protected native evidence, actual SDK
roles/callbacks and production durable storage. A missing prerequisite leaves that
variant NOT RUN or blocked; a SUP result cannot fill it. **DEVICE** qualifications are
separately identified below under #63; owner acceptance remains #61. Required PROD
integration remains #59. Central implementation and verification remain held.

All cases use isolated synthetic business data. Unless a case expressly changes a
precondition, retain `H0`, `C0`, `LAN0` currentness. Apply `NO_EFFECTS` to every refusal,
cancellation, failure and duplicate. Outcomes must distinguish pending, failed,
unavailable and confirmed completion; the specification does not invent diagnostic
codes or require a particular concurrency algorithm.

## Focused cases

| ID / layer | Fixtures and actions | Exact observable expectation | Citations / original anchors |
| --- | --- | --- | --- |
| MRHA-001 / SUP, PROD | `H0`, `C0`, `OWN`; acquire/read descriptive original identity repeatedly, without LAN start or Client connect. Include abandoned original-read waiters. | Same exact retained identity/name; one admitted original acquisition per owner, no replacement acquisition. No listener, connect, remote serving, enrollment or permission grant is activated by acquisition. | H1–5; M Immutable original; C Single selected original; D1; T§8; T09 |
| MRHA-002 / SUP, PROD | `HOST_BAD_ORIGINAL`; request Host acquisition/start for each absent, legacy 2–5, partial, mismatched allocation/AppId, uncertain-original or prior initial/partial-Kit variant, including a null current handle. | Refusal; no original repair/capture, new allocation, substitute role or networking. Legacy absence/null does not establish that initial acquisition never occurred. Existing original/history remains preserved. | H2,4; M Native history; T§3 protected storage; Q-SEC-01 |
| MRHA-003 / SUP, PROD | `HOST_NOT_CURRENT`; request activation with stale application/service/native registration, another operational owner, intentionally stopped/retired role, standby or reconstruction whose actual identity/name differs. | No successful activation/publication for that requester. No second Host retention or authority allocation, automatic promotion or replacement original. Current retained ownership is preserved. | H1,4–6; M Immutable original; A§1, §18; REL-06; Q-RES-04 |
| MRHA-004 / SUP, PROD | `LAN_OR_TRUST_BAD`; start without explicit qualified `OrganizationLan`, with missing/revoked/conflicting protected admission/trust, or from identity-only/capture/provided-store evidence. | Refusal before operational serving. No synthetic LAN/pin, permissive trust, plaintext/provider fallback, nearby enrollment or implicit LAN selection supplies authority. No usable manual endpoint or employee grant. | #49 scope above; T§8; Q-SEC-01/02; H2–3; S Required behavior |
| MRHA-005 / PROD | `H0`, `LAN0`; explicitly start the retained Host. Observe before SDK completion, after successful completion and after retirement. | Startup uses the exact existing original AppId/PeerId/fingerprint/QR/name and one retained official Host. Pending/failure has no successful endpoint result. Only successful, current startup exposes its actual usable numeric endpoint; retirement denies new endpoint publication. | #49 scope above; H3–5; M Immutable original; T§3, §8; Q-SEC-02; T09 |
| MRHA-006 / SUP, PROD | `OWN`; overlap identical Host start callers, then repeat after success. | All successful current callers refer to the same retained role/original/startup result. At most one admitted startup is performed for the duplicate work; no new role/allocation or implicit second service. | #49 scope above; H1,4; T§6, §8; Q N4 |
| MRHA-007 / SUP, PROD | `FAIL`; fail Host startup by provider/security error, denied LAN, thrown SDK failure or unavailable network. Repeat the request and observe state/endpoint. | The actual failure is not converted into running, ready or a successful endpoint. Repetition cannot silently allocate/reacquire a replacement. Failed/uncertain ownership stays retained until its required cleanup is confirmed. | #49 scope above; H4–6; T§8 final paragraph; Q N3/N5 |
| MRHA-008 / SUP, PROD | `OWN`; cancel an individual waiter during admitted Host startup; separately lose successful response delivery. Admit a later current identical waiter. | Temporary cancellation/lost delivery does not cancel or abandon owned startup, change the original or allocate another role. The cancelled waiter is not reported successful. A later waiter observes the same retained outcome when current. | #49 scope above; H4–5; T§6; Q N4; UX-06 |
| MRHA-009 / SUP, PROD | `OWN`; begin explicit Host close, or retire the retained application, while startup is held. Return a late successful SDK result. | Retirement denies publication before cleanup: no late running/endpoint/role delivery. Cleanup drains that same startup and awaits actual close of its exact returned role. No late role replacement or original reacquisition. | #49 scope above; H4–5; D5 analogous application boundary; T§6 |
| MRHA-010 / SUP, PROD | `OWN`; tear down the operational Master service while its Host startup/actual close is held. Observe native/Room participant close and ownership release. | New work/publication is refused. Exact Host drain and confirmed close precede native participant close/release. Drain cannot hold an installation/native loan that prevents its required cleanup. Pending/failed/unknown SDK cleanup cannot release native ownership. | H6; A§18.1; T§6; REL-04; Q N5 |
| MRHA-011 / SUP, PROD | `FAIL`, `OWN`; fail or leave Host close uncertain; overlap/repeat close and cancel the temporary close caller. | Same exact target remains unavailable and retained. Caller cancellation does not interrupt owned cleanup. No successful-close claim from stopped/null/closing state; no native release/reset/replacement until actual required close is confirmed. | H5–6; P retirement/confirmed teardown; T§6; Q N5 |
| MRHA-012 / SUP, PROD | `H0`; yield SDK ownership or close a Client-facing handoff without service teardown. Separately log the cashier out; qualify desktop UI close in MRHA-Q03/Q04. | Yield/facade actions do not close the authoritative Master, Room/history, keys, namespace or lease. Cashier logout does not end the service or reattribute prior operations. Explicit service teardown retains MRHA-010's ordering. | H3,6; A§1.2, §18.1; T§6; UX-07 |
| MRHA-013 / SUP, PROD | `C0`; read identity through existing identity-only/provided-store/capture routes without selected-original operational attachment. Attempt to activate through those routes. | Identity DATA supplies neither selected-Master trust nor connection/serving authority. Activation refuses; no raw-role escape, caller trust-store adoption, native repair or network side effect. | #49 scope above; C Existing-only / Single selected original; D; T§8 |
| MRHA-014 / PROD | `C0`, successful `H0`, `LAN0`; explicitly connect to the actual numeric Host endpoint. Observe actual target close, reconstructed Client identity and authenticated scoped callback. | Both original Client and approved Master evidence belong to the same native target/action. Actual target close precedes reconstruction. Client preserves complete original identity/name and uses exactly its retained Master pin. Connected success requires actual official SDK connection to that Host; admission/session/permissions are not created by endpoint selection. | #49 scope above; C Existing-only / Single selected original; P Observable requirements; T§8; Q-SEC-01/02; T09 |
| MRHA-015 / SUP, PROD | `CLIENT_BAD_ORIGINAL`; request connect/trust with absent/changed original, other target/action, wrong AppId/purpose, changed name/factory identity, expanded/different pin set or stale retained lifetime. | Refusal without connect, trust/admission mutation, reimport/signing, replacement acquisition or holder reset. A caller name/fingerprint/store, preference or copied fingerprint cannot substitute for current qualified native readback. | C Existing-only / Single selected original; D2–5; M AppId rule; Q-SEC-01 |
| MRHA-016 / SUP, PROD | `ENDPOINT_BAD`; use nonnumeric/invalid endpoint, another Master at the address, wrong-branch host, changed key or failed encrypted transport. For success on an address change, use a fresh independent `C0` instance and the same original Host pin. | Invalid/untrusted endpoint fails without connection success, pin expansion or nearby enrollment. An address change may connect only to the retained original trusted identity, under the same policy as discovery. Discovery labels never authorize a different Host. | #49 scope above; C Single selected original; T§8; Q-SEC-01/02; Q N3 |
| MRHA-017 / SUP, PROD | `OWN`; overlap identical Client connects to the same explicit endpoint; repeat after successful delivery or lost response. | Duplicate callers share owned connection work and the same exact role/pin/endpoint. At most one admitted connection for the duplicate work; no new original/role or silently allocated replacement. | #49 scope above; C Single selected original; D1; T§6; Q N4 |
| MRHA-018 / SUP, PROD | `OWN`, `LAN0`; supply a conflicting endpoint while original connect is pending, then while connected. | The conflicting endpoint does not become current and receives no success representing connection to it. Original target/pin/work remain owned; no silent retarget or new role/acquisition. This does not authorize a separate future retarget workflow. | #49 scope above; C Single selected original; T§8; Q N3/N4 |
| MRHA-019 / SUP, PROD | `FAIL`; fail Client connect by unreachable Host, LAN denial/isolation, provider error, timeout or SDK/security failure. | Actual failure/unavailability remains explicit, never connected/running. No auto-enrolled nearby Master, alternative writer, permissive/plaintext fallback, pin replacement or loss of pending operation evidence. | #49 scope above; T§8; C Single selected original; REL-03; Q-SEC-01; Q-RES-04 |
| MRHA-020 / SUP, PROD | `OWN`; cancel a temporary Client connect waiter, or lose its successful response. Admit another current identical caller. | Admitted connect remains owned; cancellation is not success and cannot abandon the resource. Later current delivery uses the same retained outcome, with no repeated acquisition or replacement role. | #49 scope above; D1,5; C Existing-only; T§6; Q N4; UX-06 |
| MRHA-021 / SUP, PROD | `OWN`; explicitly close or retire the Client application during held connect; complete it late. Repeat/cancel close; separately fail or leave actual close uncertain. | No late connected/role publication. Drain targets the same admitted connect and awaits the same actual SDK role/native cleanup. Failed/unknown cleanup remains unavailable/retained, cannot reset/release the holder or use a successor. Temporary caller cancellation cannot stop owned cleanup. | #49 scope above; C Existing-only; D2–5; P confirmed teardown; Q N5 |
| MRHA-022 / PROD | Attached `H0`/`C0`, `AUTH`; invoke the actual current-identity RPC without an employee credential, then with the valid original credential; attempt protected resource access without its grant. | Admitted/connected-only access cannot adopt an employee or disclose private data. Valid read freshly returns only the original current organization/company/branch/actor/device/session/generation/admission identities, no bearer/refresh/grant. That response cannot authorize a protected business action or expand permissions. | I credential/result bullets; S Required behavior; P scoped context; A§5; Q-SEC-01; OWN-01 |
| MRHA-023 / SUP, PROD | `AUTH`; invalidate each credential/currentness variant during invocation, handler or delivery. Supply body identity hints, unscoped/descriptor-only context, or a same-key successor physical lifetime. | No adoption/rebinding/disclosure from missing/invalid/expired/revoked/different credentials or stale native/physical evidence. Current Master checks control every phase. Same-key successor cannot adopt the old login. Owned credential copies clear on failed verification/retirement; diagnostics contain no secrets. SUP verifies bounded refusal only. | I currentness/retirement; P exact lifetime; S Required behavior; Q-SEC-04/06/08; OWN-02 |
| MRHA-024 / SUP, PROD | `HISTORY`; preserve a committed operation and unresolved evidence, then run startup/connect duplicates, failures, retirement and cleanup uncertainty. Read original DATA already captured before retirement. Qualify restart separately. | No second business effect or erased result/actor/outbox/unknown evidence. Stock remains 7 and posted sale total 3,000 minor units; one original durable result remains. Original bytes/name and historical records remain preserved. Previously captured DATA does not renew authority or permit new late publication. SUP checks supplied retained values only; durable/native preservation requires PROD. | H3,5–6; M Native history; D4; I final bullet; P final bullet; REL-04; Q-RES-02/09/10 |

## Separate native, LAN and installed-platform qualifications

Each row is NOT RUN independently. Use the successful and cleanup cases above unchanged,
with actual qualified native originals, official artifacts and installed application
roles. Merely building, returning DATA, using a scripted role or running another OS cannot
satisfy a row. Non-device PROD evidence and DEVICE campaign results remain distinct.

| ID | Required environment / unchanged case variants | Status |
| --- | --- | --- |
| MRHA-Q01 | Android API24 arm64: genuine current original/admission and operational service ownership; MRHA-005/010/014/021/022 with real provider/LAN/native release. Verify actual close, not reported stopped. | NOT RUN |
| MRHA-Q02 | Android API31+ arm64: same cases, foreground-service/start restrictions and applicable permission denial/revocation. Screen notice/idle policy, stop/force-stop/reopen must report actual availability and recover only a still-active same role. | NOT RUN |
| MRHA-Q03 | Supported Windows x86-64 with qualified packaged runtime/native provider and actual service account: both roles, firewall/LAN denial, single service ownership, orderly close/restart and cashier-window independence. | NOT RUN |
| MRHA-Q04 | Supported macOS arm64 with qualified service/Keychain/native linkage: both roles, real service context, LAN/privacy denial, cleanup, UI-close independence and same-role recovery. | NOT RUN |
| MRHA-Q05 | Physical iPhone on the qualified minimum iOS: both roles, native custody, actual LAN permission, active-app notice/idle behavior, lock/background/termination and same-role reopening; no simulator substitution. | NOT RUN |
| MRHA-Q06 | Physical iPad on the qualified minimum iOS: same requirements independently, including its actual hosting/multitasking limits; iPhone evidence cannot substitute. | NOT RUN |
| MRHA-Q07 | Actual provisioned LAN with WAN/central absent: both-side official RPC success; multicast/discovery blocked with manual numeric fallback; IPv4/IPv6/interface/address change, guest isolation and reconnect/lost delivery. Same pins/policy, no public signaling, alternative writer or nearby enrollment. | NOT RUN |

Platform qualification cites T§4/§8, A§4.1/§18, Q§4.3/§14, Q-SEC-01/02,
REL-01/03/04/06/07 and UX-04/07. Emulator/simulator runs, when applicable, have
their own #63 results and cannot be substituted for physical rows.

## Unresolved inputs

- The exact suitable matching official core/LAN/RPC release and final supported
  OS/CPU minima must be identified at execution. The originals record an older
  candidate; S names rc8 and P requires a suitable official release. This freeze
  requires the stated security/scoped-lifetime behavior and permits no POS SDK fork.
- The public endpoint representation and supported IPv6 scope/interface forms need
  qualification. Positive fixtures use the actual numeric endpoint of the successfully
  started original Host; no guessed address, synthetic LAN or invented pin is accepted.

These missing execution facts are not passes. No recovery repair, live provisioning,
central execution or new retarget workflow is authorized by this specification.
