# Requirements and public behavior used by v2.0.0

Only requirements and relevant behavior-only contracts define these expectations.
No application/SDK implementation, implementation-derived test, diff, build log,
current discrepancy explanation or separately frozen output was inspected for
this design. The actual read scope and ownership attestation are retained only in
ignored local provenance. An original manifest entry naming an excluded file is
not permission to read that file.

## Source keys

| Key | Source and relevant section | Required behavior |
| --- | --- | --- |
| OWNER | [OWNER-DIRECTIVE](../../requirements/OWNER-DIRECTIVE.md), Test-design separation | Independent requirements-only design; freeze before wiring; real integration; preserve failures; duplicate/concurrent/cancel/loss/restart/revocation coverage |
| RET | [OWNER-RPC-RETENTION-ADDENDUM](../../requirements/OWNER-RPC-RETENTION-ADDENDUM.md), conditions 1–5 and final paragraph | Preserve and execute/report original independently; directly observe required retention, applicable retransmission, acknowledgement/cleanup; investigate discrepancy; no durability/authority/ordering waiver |
| LAN | [OWNER-LAN-MASTER-CLIENT](../../requirements/OWNER-LAN-MASTER-CLIENT.md), Required observable behavior 2–8 and Verification and delivery | At least two Clients; consistent concurrent operations; original uncertain identities; reconnect and both process restarts; genuine production TCP/multiple processes |
| AUTH | [OWNER-MASTER-AUTHORITY](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets | Current authoritative employee/session/device/policy governs in-progress operations, disclosure, retries and recovery; preserve committed history |
| DEVICE | [OWNER-DEVICE-VERIFICATION](../../requirements/OWNER-DEVICE-VERIFICATION.md), all bullets | Required non-device integration remains required; unrun/blocked/failed device work is separate and never PASS |
| TG8 | [Original technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), §8 | Explicit bounded typed RPC; durable pre-dispatch operation ID; current Master checks; Committed/Rejected/Unknown distinct; library correlation is not durable exactly-once business storage; official library integration |
| TG5 | Original technology guide, §5 lifecycle/coroutines paragraph | Cancellation/timeout does not prove transaction failure; narrowly owned durable handoff does not turn cancellation into success |
| DC2 | [Original domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §2.1 and §4.2 | Stable branch operation ID, original actor and protected pending operations; current protected recovery |
| DC5 | Original domain blueprint, §§5.1–5.4 | Exact semantic identity independent of transport/connection; atomic effects/result/audit/journal/jobs; durable COMMITTED only after commit; safe original lookup/retry; typed rejection, no private leakage |
| DC8 | Original domain blueprint, §8 | Recovery preserves results/actors/unresolved work; new sessions/identity, no cloned keys or resurrected bearers |
| QA2 | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5 | Independent ledger views; actual persistence and RPC; exact fault cuts; barriers, not timing guesses; platform/network variants |
| DB | Original quality plan, Q-DB-03/04/06 | Atomic durable result/effects; production drivers; process failure and storage failure distinguished |
| SEC | Original quality plan, Q-SEC-01/04/06/07/08/09 | Admission/lifetime isolation; current revocation; bounded consumers; private data; stable authorized result recovery |
| RES | Original quality plan, Q-RES-01/02/04/09/10/11 | Serializable races, original recovery, partitions, preserved history, no old token resurrection, bounded resource handling |
| SC | [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), Runtime, synchronization and recovery and Company permissions | REL-03/04/08/09/10; CFG-05. These are partial supporting mappings, not completion of a whole business scenario |
| TRACE | [Original traceability](../../requirements/original/POS_TEST_TRACEABILITY.csv), REL-03/04/08/09/10 and CFG-05 | Required layers/platform roles/networks and invariant evidence remain applicable |
| RETAIL | [Retail workflow](../../contracts/local-retail-order-rpc-workflow.md), Fixed selection / Current authority / Original result and recovery | Existing v1 bounded NeverReinvoke routes; original bytes and actor before dispatch; matching typed result before durable remembrance and matching app acknowledgement; durable acceptance before SDK Receipt; genuine production recovery |
| PHYS | [Exact RPC physical session](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md), Observable requirements | Exact SDK lifetime cannot be adopted by a same-key successor; current control/disclosure; owned teardown; close does not undo business commit |
| REQUEST | [Business request cleanup](../../contracts/local-business-rpc-request-cleanup.md), Bearer ownership / Exact callback ownership / Retained decoder and shutdown | Current exact claimant owns cleanup; isDestroyed is not completed cleanup; accepted borrow preserved until return; cancellation-safe cleanup; retained exact census |
| CARRIER | [Business request carrier](../../contracts/local-business-rpc-request-carrier.md) | Real supported bearer is exactly 52 bytes; synthetic opaque reply/request data are not credentials |
| EXCH1 | [Authentication exchange v1](../../contracts/local-rpc-authentication-exchange-v1.md), Ownership / Disclosure | Never reinvoke original login/refresh/logout; output commitment is not remote Receipt; cleanup owned secret buffers; current authority at protected output |
| CURRENT2 | [Renewable CURRENT v2](../../contracts/local-rpc-authentication-current-v2.md), Compatibility / Bounded renewal / Current authority | Explicit v2 clean reclamation only after accepted native work, handler, exact scope revocation and private cleanup settle; v1 does not inherit renewal |
| IDENTITY | [Current employee identity](../../contracts/local-rpc-current-identity-v1.md) | Fresh credential/current exact physical association; no copied tuple authority; cleanup cannot revive identity |
| ADOPT | [Application auth attachment](../../contracts/local-application-authentication-attachment-v1.md), Authentication and custody / Lifetime | Genuine protected credential custody before interactive publication; exact current attachment; old reply cannot revive retired publication |
| SYNC | [LAN synchronization](../../contracts/lan-master-client-synchronization-v1.md), Client adoption and recovery | Projection+cursor durable atomic adoption; retired-lifetime replies cannot overwrite new/private state; observation does not replay mutation; no latency SLA in this contract |
| ORIGINAL | [Master original DATA](../../contracts/master-original-data-v1.md), [Host handoff](../../contracts/master-rpc-host-handoff-v1.md), [Client publication](../../contracts/client-original-publication-v1.md) | Preserve genuine original identities; no substitute acquisition on loss/cancel; no late publication after retirement; confirmed exact cleanup |
| INTENT | [Paired actor intent](../../contracts/local-paired-actor-intent-disposition-v1.md), Opening and refusal / Verification | Recover only exact existing originals; unknown custody is unavailable; no automatic new allocation or redispatch |
| PRIVATE | [Private serial requests](../../contracts/local-serial-private-request.md), recovery/current authority paragraphs, and [source cancellation](../../contracts/local-serial-source-cancellation.md) | Original private requester recovery needs current authority; preserve originals on denial/cancel; propagate source cancellation without mutation/replacement |
| SETUP | [Setup support](../../contracts/setup-acknowledgements-support-v1.md), items 1, 4, 7–9 | Voluntary product ACK differs from delivery/native lifetimes; ACK cannot delete durable saved result or replace original; undecided native-envelope rules stay undecided |

The last supporting contracts constrain separation and safety; none defines an
official reply-retention duration, Receipt packet codec, reply-cache capacity or
per-original retained-payload observer. Missing facts are listed in
[CONTRACT-GAPS](CONTRACT-GAPS.md), rather than inferred from source.

## Case mapping

| Cases | Primary source keys | Original scenario / engineering gates |
| --- | --- | --- |
| RRV2-001–003 | RET, TG8, RETAIL, EXCH1 | REL-03/04; Q-RES-02/04; Q-SEC-07 |
| RRV2-004–007 | RET, RETAIL, DC5, ADOPT, SYNC | REL-03/04/10; Q-DB-03/04/06; Q-RES-02/09 |
| RRV2-008–009 | RET, PHYS, REQUEST, SETUP | REL-03/04; Q-SEC-01/07/08; Q-RES-02 |
| RRV2-010–011 | RET, DC5, LAN, QA2 | REL-03/04; Q-RES-01/02/11; Q-DB-03 |
| RRV2-012–013 | AUTH, PHYS, RETAIL, EXCH1 | CFG-05; Q-SEC-04/06/08/09; Q-RES-01/02 |
| RRV2-014–016 | LAN, DC2, DC5, DC8, PHYS, ORIGINAL, INTENT | REL-03/04/08/09; Q-RES-02/04/09/10; Q-SEC-09 |
| RRV2-017–018 | RET, PHYS, REQUEST, CURRENT2, ORIGINAL | REL-03/04/10; Q-SEC-07; Q-RES-04/11 |
| RRV2-019–020 | RET, TG8, DC5, REQUEST | REL-03/04/10; Q-SEC-07; Q-RES-02/11 |
| RRV2-021 | RET, RETAIL, DC5, AUTH | REL-03/04/10; Q-DB-03/06; Q-SEC-07/08 |
| RRV2-022 | CURRENT2, EXCH1, AUTH, REQUEST | CFG-05; Q-SEC-06/07; Q-RES-02/11 |
| RRV2-023 | RET, OWNER, DEVICE, QA2 | REL-03/04/10; required evidence/reporting gate across mapped engineering gates |

No opaque-reply case alone completes KIT-02, STK-06, PAY-04, PUR-04, or any of
the 141 business scenarios. Their domain-specific quantity/money/custody oracles
remain independently required. No central-only scenario is marked passing here.
