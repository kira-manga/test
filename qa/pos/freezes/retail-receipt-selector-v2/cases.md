# Selected-sale receipt cases, version 2

Status: frozen-ready; all application execution NOT RUN.

## Common fixture, oracle and execution rules

Use frozen F-SELECT and F-GROWTH unless a case names another fixture. All selected originals are genuine normalized paid same-branch RETAIL originals with exact EA quantities at precision 0, original collector A, and explicit Africa/Cairo observations. Use the version 1 receipt write/read contracts and frozen operation/body/actor identities. Fixture membership lists are oracle data; they do not add client fields or require a new public roster.

Every successful Head must expose the exact original collector, Finalize instant, sold quantities, recorded cumulative quantities, revision/count and latest locator from a complete authoritative selected-sale cut. Every successful Event must reproduce that exact event's immutable portions/time/zone/operation and genuine original/actor/authority provenance. Separate query invocations may observe different legitimate committed cuts; no individual result may mix cuts or accept a selected prefix.

For each selected action compare a fresh durable business view immediately before/after that action, after any unrelated growth. All receipt reads, writes, retries and refusals have exactly zero delta to original sale quantities/totals, tenders, cash session, stock/valuation, entitlement, return/refund and kitchen state. Success adds only its prescribed receipt event/head/result/audit/outbox facts atomically. Refusal/retry adds no selected receipt event or cumulative quantity and preserves every earlier event/result. Security audit on refusal is permitted. Unrelated sales have their own legitimate sale effects and are excluded from this per-selected-action delta.

L2 actual durable production storage and L3 protected same-device adapter plus actual local RPC are required; controlled-port/codec-only observations are supplemental. RSEL-04/05/06 also require L5 schedules/faults. RSEL-01/05/06 have L4 application checks using explicit head and original-event search/navigation. Run provisioned synthetic local N2 as the baseline; apply N4/N5/N7 as assigned. All five required master/client platforms remain mapped; unexecuted platform/device variants remain NOT RUN. No central service execution is required or authorized by this design.

| ID | Original scenario support | Engineering/contract references |
| --- | --- | --- |
| RSEL-01 | RET-01/09/11; REL-02 | SELECT, RC-W/R/S/V, Q-DB-07 |
| RSEL-02 | RET-01/10/11 | SELECT, RC-R/S, Q-DB-02, Q-RES-09 |
| RSEL-03 | RET-01/09/10 | SELECT, RC-R/S, DOMAIN §2.2, Q-DB-02, Q-SEC-07 |
| RSEL-04 | Receipt concurrency supports original command-expansion obligations | SELECT, RC-W/R/S, QUALITY §5, Q-DB-03, Q-RES-01 |
| RSEL-05 | REL-04/08; RET-09 | RC-S/V, MASTER, DOMAIN §5.1–5.3, Q-RES-02/09, Q-SEC-09 |
| RSEL-06 | OWN-10; CFG-05 | RC-W/R/S/V, MASTER, POLICY §§1–2, Q-SEC-06/09 |
| RSEL-07 | RET-01/09; REL-02 | SELECT, RC-W/R/S, Q-DB-07, Q-SEC-07 |

## RSEL-01 — unrelated growth preserves exact selection and a permitted observation

Inputs/actions: preserve F-SELECT unchanged while expanding the unrelated observed-sale prefix through G0, G65 and G513. Each unrelated observation is freshly dispatched/committed in its assigned chronological growth phase; no historical backfill. Run each selected-write variant from an independent reset so an earlier W commit does not contaminate a later growth fixture. At each cut A reads Head(S), historical Event(S,E1) and latest Event(S,E3), with RECORD. D independently reads the same exact evidence with RETURN_LOOKUP. From a reset selected revision 3 at each growth cut, A submits frozen W with observed revision 3.

Expected: every Head is revision/count 3/3, original sold A=100 and B=30, recorded A=45 and B=10, original collector/Finalize intact and latest E3. E1 is exactly A=20 at its original 1 November observed/recorded instants; E3 is exactly B=10 at its original instants. No unrelated event/quantity/owner appears. W commits exactly once as revision/count 4/4, latest W, cumulative A=50 and B=17; its observed instant/zone remain frozen and recordedAt is the specified Master commit instant. E1–E3 remain exact. Original sold 100/30 and already reduced entitlement 80/25 remain distinct and unchanged. Healthy unrelated growth cannot produce capacity, unavailable, NotRecorded, missing or prefix success for these valid selections. L4 explicit historical navigation opens E1, not an unrelated/latest replacement.

## RSEL-02 — proved absence and missing selected membership have different outcomes

Control: F-EMPTY is a verified genuine original with no head and no event. Across G513, Head(N) returns explicit NotRecorded(original) with exact source facts and permitted observed revision 0. A valid first observation using that revision commits revision/count 1/1 and cumulative N=1 of sold 2.

Failure variants: reset F-SELECT, remove E2 only while preserving its head and E1/E3. Query Head(S), existing Event(S,E1), missing Event(S,E2), and a never-recorded operation; then submit W at revision 3. Every query is unavailable selected evidence, including the intact E1 query: the selected set is incomplete. None is NotRecorded, a genuine missing-event result, a zero head, or a successful two-event prefix. W refuses for unavailable evidence; no repair, recount, replacement event or quantity effect occurs. The damaged pre-action state and original sources remain unchanged. A never-recorded operation may be reported genuinely missing only in the separate intact control with complete verified selected membership.

## RSEL-03 — extra, duplicate, orphan and inconsistent selected evidence is unavailable

Run each F-SELECT corruption independently at G513: (a) add valid-looking same-sale X outside the authoritative three-event membership; (b) duplicate canonical E2 evidence; (c) remove the head while preserving E1–E3; (d) make head A cumulative 46 while event sum remains 45; (e) make E2 reference another sale's portion/original Finalize or collector; (f) retain head count 3/latest E3 while E3's locator/provenance names another sale. The original selected sale itself remains verified.

Actions/expected: Head(S), Event(S,E1) and the implicated exact Event query all report unavailable; W refuses for unavailable evidence. No fabricated absence, duplicate collapse, accepted extra event, first-match result, truncation, reparenting or selected prefix is success. Preserve original and every surviving event/result without business effects. If durable constraints make a corruption unconstructable, record that actual prevention separately; it does not claim a passing execution of the selector's corrupt-evidence branch. Use a permitted isolated corrupt-recovery fixture for that branch or retain it as unrun.

## RSEL-04 — concurrent unrelated growth and selected CAS have one complete cut

Inputs/actions: reset S at revision 3 with the first 65 unrelated heads already complete. Grow the remaining unrelated prefix in the overlapping phase defined in F-GROWTH. Dispatch distinct valid W and W-ALT from admitted currently authorized actors, both with expected revision 3 and frozen different observations. Grow the remaining unrelated receipt observations concurrently. Arrange reproducible before-commit, overlapping and after-commit Head/Event query schedules, with bounded barriers/timeouts rather than sleeps.

Expected: exactly one selected write commits revision/count 4/4; the other gets revision conflict and no receipt effect. If W wins, cumulative is 50/17 with latest W. If W-ALT wins, cumulative is 53/12 with latest W-ALT. A Head query sees exactly the complete revision-3 cut (45/10, E1–E3) or the complete winning revision-4 cut; it never combines a count/revision/latest locator from one cut with membership or quantities from another. Event(S,E1) remains exact and available at either healthy cut. The winning operation's Event is genuinely missing at a proven complete before-commit cut and exact after commit; an after-commit fresh query must not retain a cached absence. Unrelated operations never advance S's CAS. Only the winner contributes one selected event/result/audit/outbox and no financial effects.

## RSEL-05 — original retry after growth, restart and head advancement

Inputs/actions: commit W under its original operation/body/actor, recordedAt 3 November 11:00Z, but lose the response. Preserve the staged original. Restart the Master, grow to G513, and authenticate the same account A with current access. Commit a separate genuine later observation L at expected revision 4, A quantity 1. Retry the exact original W, including expected revision 3 and original observed date/zone. Independently retry each changed-quantity, changed-date, changed-revision and currently authorized changed-actor variant under W's identity.

Expected: the exact retry returns original COMMITTED W, revision 4, original 10:00Z receivedAt, Cairo and 11:00Z recordedAt, even though current Head is revision/count 5/5 and cumulative 51/17 with latest L. No sixth event, fresh timestamp, replacement operation or second physical handover is requested. Changed content/actor conflicts, preserving all earlier results and quantities. Current Head, Event(W), and Event(L) remain individually exact. The application acknowledges/navigates to exact W, not L, and labels recorded evidence without an applied return/refund decision. A lost/unknown response before authorized recovery is not displayed as success.

## RSEL-06 — current denial and closed purpose survive growth and recovery

At G513 independently activate before protected release/commit: receipt grant revocation, disabled account, revoked/expired session, retired/unadmitted device, or activated policy denial. Keep the Client's old grant/session/UI state stale. Attempt RECORD Head/Event, valid new W, and exact original-W retry after a prior commit.

Expected: current denial refuses/releases no protected receipt payload; no NotRecorded, success or alternate-permission fallback; no new event/quantity/business effect. For in-flight W, order revocation before the authoritative commit check: W is denied. Order W's durable commit before revocation in a separate control: that original result/event is preserved, while a subsequent unauthorized retry is denied; renewed genuine current access then recovers that same original result without repeating effects.

D's current limited RETURN_LOOKUP grant explicitly permits Head/Event documentary evidence, including another original collector's sale. D's default/explicit RECORD query remains denied and never silently changes purpose. D cannot record W with documentary authority. Other-owner RECORD requires B's explicit ANY_OWNER grant; removing only ANY_OWNER denies B while A's own grant remains effective. Denial error details disclose no unrelated sale or sensitive source payload.

## RSEL-07 — selected capacity remains exact while the corpus grows

At G513 read F-CAP64: revision/count 64/64, original A=64/B=1, cumulative A=64/B=0, exact latest event 64 and exact original event 1. A new 65th observation of B=1 at expected revision 64 is positive, within original quantity/request limits, yet receives explicit event capacity refusal; head/events/results stay unchanged. Historical reads remain available.

At G513 read F-CAP256: all 256 originals have sold quantity 2, total 512; head revision/count 1/1 records P001=1 and all other portions=0. Submit P256=1 at expected revision 1. It commits revision/count 2/2, with P001=1, P256=1, every other portion=0 and original total 512 unchanged. Complete selected evidence remains exact; a bounded public page may not discard unseen source membership.

Fixture preconditions require every request <=8192 bytes and every per-sale aggregate <=65536 bytes under the unchanged compatibility profile. G513 intentionally exceeds these quantities globally (32832 unrelated events, 513 unrelated original portions and total corpus >65536 bytes). Only selected limits apply to selected capacity; no global total becomes a sale limit. The existing RC-W/RC-V boundary verification remains required for 1–32 request portions, positive exact quantities, 8 KiB requests, 64 KiB aggregates and overflow; this focused case does not replace it or permit evidence truncation on byte refusal.

## Requirement detail and remaining scope

The assigned receipt text states 8 KiB/64 KiB but does not specify every byte counted in stored aggregate encoding. This design freezes in-limit preconditions and numerical limits, without inventing a new encoding or exact-byte fixture. An exact-byte-edge extension must cite the existing public compatibility profile; if none defines the metric, flag that requirement detail before constructing that extension. It does not change RSEL-01–07's selected membership/current-access outcomes.

No return timing/category/defective/partial-delivery policy decision is made here. The selected multi-date receipt evidence must remain documentary; no inferred latest receipt date, eligibility, positive qualification, entitlement consumption, refund or fulfillment success is an expected effect (TIMING).
