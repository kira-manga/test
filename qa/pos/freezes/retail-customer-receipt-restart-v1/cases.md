# Retail customer-receipt restart cases — v1

All nine case outcomes and all named variants: **NOT_RUN**.
Executable/native/wire bindings and tested revision: **UNBOUND**.
Source aliases and execution matrix are fixed in README.md.

## Common fixture and result rules

`F-RETAIL` has genuine immutable paid-retail originals and the exact post-Finalize
stock/money/entitlement baseline in fixtures.json. `H2` contains two durable
accepted observations. Its head revision/event count are `2/2`; original quantities
are `7 unit` and `2.750 kg`, recorded cumulative quantities are `3 unit` and
`1.550 kg`, and unobserved quantities are `4 unit` and `1.200 kg`. `H0` is a
verified original with proved producer-head absence, never an unavailable source.

Instantiate every case separately for the founding employee and the employee
enrolled after setup. Each has their own sale and original collector identity.
`CURRENT-12` includes both employees and their legitimate current local credentials,
admissions, receipt grants and current policy, plus the full active Master state.
These conditions must be demonstrated after restart, rather than inferred from the
historical actor/grant captured in an observation. Requests do not supply trusted
actor, producer, authentication or policy identity.

Chronology: original October 30–31 Finalizes, E1/E2 and the count-capacity series
use `ORIGINAL-11`. The current policy is legitimately activated as CURRENT-12 on
November 1 before the final restart/cut. Later ordinary time/quantity refusals use
CURRENT-12 at their stated attempt instant. A captured historical profile is not
permission to reinstall that profile as current authority.

Accepted `E1` and `E2` retain their individual operation, sale, portion quantities,
UTC observed instant, explicit `Africa/Cairo`, original actor/provenance and Master
recordedAt. Recovering `E1` returns its original success with new-head revision `1`,
even when the live head is now `2`. It does not return `E2` or a rewritten E1.
Canonical committed code and matching committed payload are both required.

For every conclusive ordinary refusal, fix and retain the original operation ID,
semantic body, actor and original normalized public refusal result. This result is
REJECTED, with its original stable refusal class and safe business resolution
details. The exact wire enum/detail fields are B-WIRE. A restart/retry returns that
same business result, rather than re-evaluating it into success or a different
current-state refusal. Transport request IDs and fresh session credentials are not
the durable business identity. Undecodable frames and pre-conclusion infrastructure
failures are not claimed to be stored ordinary business refusals.

All receipt success/refusal/replay/conflict/read actions preserve the selected
fixture's stock quantities/value, reservations, original sale and tender records,
cash session/custody, remaining return/refund entitlement, refund state and kitchen
state exactly. They create no new payment, stock issue, return or refund. Refusals
and identity conflicts add **zero accepted receipt events**, change **zero receipt
head revisions** and retain every earlier accepted event/result. Permitted security
or rejection audit records are not business effects. Evidence/outbox identity is
preserved; a legitimate job attempt counter need not remain frozen.

Every case requires L2/L3/L5 and both protected-local and real admitted-client routes.
L4 and L6 obligations below supplement those layers. All data is synthetic.

## RCR-RST-01 — Durable accepted observations and exact history after restart

References: C-WRITE, C-RECOVERY, C-READ, C-WORKFLOW; D§§2.1–2.2, 4.4, 4.6,
5.2–5.3, 7–8; O§§5, 8.1; P§§5, 7–8; S RET-01/09/11/13, REL-01/03/04,
UX-04/06/07; Q-DB-03/04, Q-RES-02/09/12, Q-SEC-04. Outcome: NOT_RUN.

Fixture/actions: use F-RETAIL/ORIGINAL-11, retaining CURRENT-12 for the final restart.
Finalize is at
`2026-10-30T07:00:00Z`. Commit E1 at revision 0: `2 unit`, `0.650 kg`,
observed `2026-10-30T07:20:00Z`, recorded `07:25:00Z`. Commit E2 at revision 1:
`1 unit`, `0.900 kg`, observed `2026-10-31T08:30:00Z`, recorded `08:35:00Z`.
Drop E2's success response after its durable commit, terminate Master and client,
and reopen with WAN unavailable. Reauthenticate the same actor if required.
Recover both immutable requests and inspect Head and both explicit Event IDs.
Repeat recovery over a reconnected admitted client and the same-device adapter.

Expected: H2 is exactly `revision 2 / events 2`, with E2 as latest event locator.
E1 recovery still reports revision 1 and its original quantities/time/recordedAt;
E2 recovery reports revision 2 and its original distinct date. Stock remains
`23 unit / 9.750 kg`; carrying values remain `EGP 230.00 / 312.00`; sales and net
cash collection remain `EGP 374.00`; drawer expectation remains `EGP 474.00`.
Original/refundable quantities remain `7 / 2.750`; no entitlement is consumed.
The original-operation recovery performs no second physical handover or observation.
The current enrolled employee remains usable under their actual current account,
grant and device state; startup does not revert to only initial setup users.

L4: inspect `customer-receipt:SALE` and
`customer-receipt-event:SALE:ORIGINAL-OPERATION`. Original sold and recorded
quantities appear separately. E1 and E2 are inspectable by their explicit IDs;
recorded observation labels do not report payment, fulfillment or qualified return
success. Pending/recovered UI keeps original actor/body/time/zone, including after
Back/logout/account switch; a different account does not inherit private recovery
data. English/Arabic wording has the same meaning. L6: actual supported lifecycle
termination/reopening and power/device shutdown remain separately required.

Preservation variant: use `RIGHTS-CONSUMED` before the same restart. Remaining
entitlement is now `5 unit / 2.750 kg / EGP 330.00`, with `EGP 44.00` refund due.
Head originals are still `7 unit / 2.750 kg`, receipt cumulative is still
`3 unit / 1.550 kg`, and both exact historical events remain readable with current
permission. All RIGHTS-CONSUMED values remain unchanged by receipt recovery.
No return-date allocation or eligibility conclusion is asserted.

## RCR-RST-02 — Durable stale-revision refusal remains the original refusal

References: C-WRITE, C-RECOVERY; D§§2.1, 5.2–5.4, 7–8; O§5; S REL-04/10,
UX-06; Q§5, Q-DB-03/04, Q-RES-02. Outcome: NOT_RUN.

Fixture/actions: after E1 has durably formed H1, submit `REFUSE-STALE` with observed
head revision `0`, quantity `1 unit`, observed `2026-10-30T07:30:00Z`, Cairo and
Master instant `07:35:00Z`. Require a conclusive ordinary revision-conflict refusal
and retain its original normalized result. Commit the separate genuine E2 request
at revision 1, forming H2. Drop the refusal reply in a repeat independent run,
terminate/reopen with CURRENT-12, and recover REFUSE-STALE by its unchanged ID/body/actor.

Expected: original REJECTED / revision-conflict result (original representative
class `REVISION_CONFLICT`) is recovered exactly. If original result details expose
the observed/current revisions, they remain `0/1`; recovery does not silently
replace the original detail with live revision 2. H2 remains `2/2`, cumulative
`3 unit / 1.550 kg`. The refused ID has no accepted Event; a permitted lookup
distinguishes that missing event from an unavailable source. Original result
history remains known, not an absent/new operation. The common no-effect rule holds.

Use the same full current authority and both employee origins in the reply-received
and reply-lost variants. Changed revision/body under that identity is covered by
RCR-RST-06; refresh never repairs an already refused operation in place.

## RCR-RST-03 — Durable time and zone refusals survive changing wall time

References: C-WRITE, C-RECOVERY, C-WORKFLOW; D§§2.1, 5.2–5.4, 7; P§7 step 1;
S RET-11, REL-04, UX-06; Q-DB-03/04, Q-RES-02/12, Q-SEC-07.
Outcome: NOT_RUN.

Fixture/actions: each row starts independently at H2/CURRENT-12. Fix a bounded,
parseable original request, obtain its conclusive refusal, drop its reply after the
refusal is durable, and terminate/reopen. Recover the same ID/body/actor. All
quantities are `1 unit`, expected revision is 2, and other fields are valid.

| Variant | Exact original input and attempt time | Exact expected refusal/recovery |
| --- | --- | --- |
| Before Finalize | receivedAt `2026-10-30T06:59:59Z`, Cairo; Master `2026-11-01T10:00:00Z` | Invalid observation time; instant is one second before genuine Finalize. Same original refusal after restart. |
| Future at first attempt | receivedAt `2026-11-01T11:00:00Z`, Cairo; Master `2026-11-01T10:00:00Z` | Invalid observation time; instant is one hour ahead. Restart/retry at `2026-11-01T11:30:00Z` still returns the original refusal although that instant is now past. |
| Explicit wrong profile zone | receivedAt `2026-11-01T09:50:00Z`, zone `UTC`; Master `10:00:00Z` | Stable invalid-zone/profile refusal; no automatic Cairo substitution before or after restart. Exact wire code is UNBOUND. |

Expected in every refused variant: zero accepted events or head increments; H2 and
the common financial/stock/entitlement baseline stay exact. Event lookup must not
display successful observation for the refused ID. Staging/recovery retains the
original entered instant/zone and displays a refusal, never a current timestamp or
successful receipt. Session renewal retains the original actor.

Inclusive controls, each independent and each recovered after restart: a valid
`1 unit` observation exactly at Finalize and one exactly at Master commit instant
are accepted. Starting from H2 they each form their own H3 with cumulative
`4 unit / 1.550 kg`; their stored receivedAt is the exact boundary instant. Their
new latest event locator follows the new committed event, including the control
whose observed time predates E2. All money/stock/entitlement values are unchanged.

## RCR-RST-04 — Quantity refusal, exact remaining fit and no partial mutation

References: C-WRITE, C-RECOVERY; D§§2.1, 4.4, 4.6, 5.2–5.4; O§§5, 8.1;
S RET-01/09, REL-04/10; Q§5, Q-DB-03/04, Q-RES-02, Q-SEC-07.
Outcome: NOT_RUN.

Fixture/actions: each row starts independently at H2/CURRENT-12, revision 2,
receivedAt `2026-11-01T09:50:00Z`, Cairo, Master `10:00:00Z`. Retain the conclusive
ordinary refusal and original typed semantic body, terminate/reopen, and recover
the unchanged operation. Quantity/unit/precision encodings remain B-WIRE.

| Variant | Exact input | Exact outcome and cumulative quantities |
| --- | --- | --- |
| Zero | unit portion, `0`, original unit/scale | Stable invalid-quantity refusal; `3 unit / 1.550 kg` unchanged. |
| Negative | unit portion, `-1`, original unit/scale | Stable invalid-quantity refusal; same unchanged H2. |
| Wrong unit | unit portion, quantity `1` declared in kg | Stable unit/quantity refusal; no conversion; unchanged H2. |
| Unsupported precision | kg portion, quantity `0.0001` at scale 4 where original scale is 3 | Stable precision/quantity refusal; no rounding to zero or other accepted value; unchanged H2. |
| Unit excess | unit portion, `5 unit` | Quantity exceeded: `3 + 5 = 8 > 7`, excess `1 unit`; unchanged H2. |
| Small exact kg excess | kg portion, `1.201 kg` | Quantity exceeded: `1.550 + 1.201 = 2.751 > 2.750`, excess `0.001 kg`; unchanged H2. |
| Mixed atomic refusal | both sorted original portions, `1 unit` and `1.201 kg` | Whole request refuses for the kg excess; even the otherwise valid unit stays at 3. |

Recovery preserves each row's original refusal class and original safe quantity
details rather than replacing it with a later outcome. No refused ID acquires an
accepted event. Earlier E1/E2 quantities and result identities survive intact.
The common no-effect rule applies before and after the refusal and after recovery.

Exact-fit controls, independent of one another: `4 unit` from H2 commits H3 with
cumulative `7 unit / 1.550 kg`; `1.200 kg` from H2 commits H3 with cumulative
`3 unit / 2.750 kg`. Each replay returns its original H3 result once, with no
additional event. Original sold quantities and the financial/stock/entitlement
baseline remain unchanged even at full recorded quantity.

## RCR-RST-05 — Exact 64-event boundary and durable capacity refusal

References: C-WRITE, C-RECOVERY; D§§2.1, 5.2–5.4, 7–8; S REL-04/10;
Q§5, Q-DB-03/04, Q-RES-02/09. Outcome: NOT_RUN.

Fixture/actions: use F-EVENT-CAPACITY with one genuine original of `128 unit`.
Its exact event series 1–63 records `1 unit` per operation and has H63 with
revision/event count `63/63`, recorded `63 unit`, unobserved `65 unit`. The
binding must independently establish that all requests and H64 are within the
8 KiB/64 KiB byte limits; until then the entire production case is UNBOUND/NOT_RUN.
Submit distinct genuine event 64, quantity `1 unit`, expected revision 63.
Require durable success, drop its response, terminate/reopen and recover it.
Submit event 65, quantity `1 unit`, expected revision 64, with otherwise valid
observed time/Cairo/current authorization. Retain its conclusive capacity refusal,
drop that response, terminate/reopen and recover the original refused operation.

Expected: event 64 exactly fits the count boundary and produces H64 `64/64`,
cumulative `64 unit`, unobserved `64 unit`. Its original success replays unchanged.
Event 65 refuses explicitly for capacity although `64 + 1 = 65 <= 128` would fit
the sold quantity. The original refusal survives restart. H64 remains `64/64`,
cumulative 64, with all 64 individually identified events/results and their times
intact. No truncation, merging, eviction or replacement receipt is permitted.
The capacity refusal adds zero accepted events/head revisions and changes none of
F-EVENT-CAPACITY's exact money/stock/entitlement values. Changed content/actor under
event 65's refused operation conflicts under RCR-RST-06.

The 256-original-portion and 8 KiB/64 KiB encoding boundaries are not inferred from
this one-portion event fixture. Their unbound verification remains visible.

## RCR-RST-06 — Accepted and refused identities cannot be repaired or reassigned

References: C-WRITE, C-RECOVERY, C-WORKFLOW; D§§2.1–2.2, 4.2, 5.1–5.4, 7–8;
O§§2, 5; S OWN-10, REL-04, UX-06/07; Q§5, Q-DB-03, Q-RES-02,
Q-SEC-04/09. Outcome: NOT_RUN.

Fixture/actions: after restart, use stored E1/E2 successes and each ordinary
refusal from cases 02–05. First repeat the original operation/body/actor. Then,
in separate reset variants, reuse that operation ID with a changed otherwise
parseable semantic request. Cover changed sale, expected head revision, quantity,
portion identity and receivedAt. For the wrong-zone refusal, correct UTC to Cairo
under the old ID; for the future-time refusal, replace its observed instant with
valid `2026-11-01T10:00:00Z` under the old ID. Also send the identical original body
under `CURRENT-12`'s different currently authorized ANY_OWNER actor, so failure
cannot be attributed merely to missing sale scope. Test fresh transport request IDs
and legitimately renewed same-actor sessions separately.

The actor-conflict variant additionally requires explicitly scoped supervisor
result-recovery authorization for the selected original receipt operation, with
original attribution retained (D§§4.2, 5.3). Its native grant binding is UNBOUND;
ANY_OWNER alone must not be assumed to grant every pending-operation recovery
projection. Ordinary current access denials are case 07.

Expected: unchanged original semantic identity recovers the exact original success
or refusal. Changed body or actor conflicts (original representative consistency
class `OPERATION_PAYLOAD_MISMATCH`; exact public receipt enum is UNBOUND) and never
returns another actor's original result as their own applied observation. Neither
the original event/result nor its actor, receivedAt, zone or revision is rewritten.
No conflicting variant adds an accepted event, changes the head or changes money,
stock or entitlement. Correcting business input requires a deliberate separately
identified request under current authority; original-operation recovery never
automatically creates that request or instructs another physical handover.

L4: restore staged/unknown UI state and repeat recovery from its original request.
A refreshed date/head revision cannot silently rebuild it. A mismatched success
operation/sale/payload, or inconsistent canonical committed code/payload, is
unavailable and never shown as successful receipt. Newly authenticated same-actor
recovery preserves original ownership; account switching preserves private isolation.

## RCR-RST-07 — Historical authority is retained; current access controls release

References: C-WRITE, C-RECOVERY, C-READ, C-WORKFLOW; D§§2.2, 4.1–4.2,
5.2–5.4, 8; O§2; P§§1–2, 5, 7; S OWN-10, RET-02/13, CFG-05, REL-04,
UX-06/07; Q-SEC-01/03/04/06/09, Q-RES-09/10. Outcome: NOT_RUN.

Fixture/actions: start with accepted history under original policy 11 and the
ordinarily refused history under each fixture's stated original active profile.
Before restart, activate each independent current-state variant below
as a real authorized local state change. Persist the complete current state, then
terminate/reopen under that state, including the subsequently enrolled employee.
Attempt the unchanged original write/recovery and Head/Event queries over both
production routes. A separately authorized reader checks preserved evidence.

| Current state after restart | Exact access oracle |
| --- | --- |
| CURRENT-12, receipt-record OWN retained | Same collector with valid account/session/device may recover the original accepted/refused outcome and RECORD Head/Event. Being enrolled after setup does not remove valid current access. |
| Receipt-record removed; explicit documentary RETURN_RECEIPT_LOOKUP retained | RECORD write/recovery and RECORD reads are denied under that removed grant. Explicit RETURN_LOOKUP may read only the authorized bounded head/event evidence, read-only. It does not confer a recording editor or a receipt-write result release outside an explicitly permitted recovery projection. |
| Current receipt-record explicit deny, with old grant retained only in history | Current RECORD denial wins; startup/recovery cannot reactivate original policy 11 as current permission. |
| Account disabled | Original actor/history remains; current account cannot obtain protected results/evidence or perform writes. A historical credential/grant cannot bypass disable. |
| Session revoked | Old session cannot recover/write/read; only legitimate permitted fresh authentication can resume same-actor access. Restart must not remove revocation. |
| Device admission revoked | That device cannot recover/write/read merely by presenting the original request or bearer material. Historical admission is not current admission. |
| Other branch/company, or other collector without explicit ANY_OWNER | No protected receipt/result release and no write; unique IDs and organization membership grant nothing. |

Expected throughout: E1/E2 and durable ordinary refusal results remain historically
unchanged. Current authorized documentary/ANY_OWNER reads expose the original
collector and exact original evidence rather than relabelling it to the new reader.
No variant changes head, accepted event count, money, stock or entitlement.
Current complete state, including newly enrolled users and disable/admission/grant
changes, survives restart; missing current state is the unavailable case below.

L4: Orders/Checkout use RECORD/default purpose; Returns uses explicit RETURN_LOOKUP
and no editor. A denied RECORD read never retries silently under RETURN_LOOKUP.
Closed invalid purposes fail without disclosure. Documentary projection excludes
unrestricted tenders/payments, contacts, native credentials and another owner's live
orders. Revocation clears protected cached views/private recovery state without a
protected screen flash. Explicit historical-ID search follows the same current
purpose/scope checks; it is not an unrestricted roster. Pending unactivated remote
intent is not a locally activated revocation or a claim of central verification.

## RCR-RST-08 — Coherent local restore preserves history and the current authority cut

References: C-RECOVERY, C-READ, C-CHECKS; D§§2.1–2.2, 4.1–4.2, 5.1–5.4,
7–8; O§§2, 8.1; P§7; S REL-04/08/09, RET-01, UX-04/06/07;
Q-DB-02/08/09/10, Q-SEC-09, Q-RES-06/08/09/10/13. Outcome: NOT_RUN.

Fixture/actions: use F-RESTORE-COMPLETE. Obtain a genuine coherent supported local
recovery cut containing
both sales' H2/E1/E2 histories, ordinary refusal results from cases 02–05, original
paid Finalize/portion evidence, exact current money/stock/entitlement state, audit
and pending outboxes. The cut contains CURRENT-12, including the employee enrolled
after setup and their locally activated credentials/roles/admission, plus complete
Master lifecycle/authority/numbering state. Restore through the supported integrity
and compatibility path into a non-authoritative target. Use an explicitly named
preprovisioned recovery delegation and real old-authority isolation/retirement
before activating the bound target/new epoch. Obtain new target identity and fresh
admitted sessions; do not clone old device private keys or revive old bearer tokens.
Reopen/reconnect with central unavailable and recover the original operations.

Expected: founding and enrolled employee histories and current legitimate access
both survive the complete cut. Each original operation returns its original accepted
or refused result. Changing the routing epoch/connection/fresh token does not change
semantic identity or make original results conflict. E1/E2 retain original actors,
observed dates/Cairo, recordedAt, original authority provenance and original result
revisions 1/2. Both heads remain `2/2`, cumulative `3 unit / 1.550 kg`; all exact
baseline values remain unchanged by restore/replay. The combined cut has four
sales/collections totalling `EGP 1004.00`, two drawers each expecting `EGP 602.00`,
total expected cash `EGP 1204.00`, sellable stock `46 unit / 19.500 kg` plus
`1744 unit` of the separate capacity SKU, and 132 accepted receipt events. All 24
ordinary refused operations contribute zero accepted events. Each restored capacity
head remains `64/64`, with its 65th refused result preserved. Future-time refusal remains
the original rejection even if the replacement clock is later than the requested
instant. Preserved refusal/event/audit/outbox identities are not recreated under a
new authority or caller. No automatic repeat handover/payment/stock/return occurs.

Repeat with a complete current cut containing a case-07 activated revocation:
the historical result remains intact, and that current revocation still prevents
unauthorized release/work after restore. Historical permission never replaces the
cut's current account/policy/admission state. Generic manager status, discovery,
heartbeat failure or a copied database alone cannot authorize the target.

L4/L6: actual local restore/reconnection and original-ID history/recovery inspection
are required. Supported compatible-schema restore retains these oracles; unsupported
or incomplete sources are case 09. Central package/service verification is held and
cannot be credited by a synthetic central substitute or this local specification.

## RCR-RST-09 — Unavailable evidence/current authority never becomes absence or permission

References: C-SCOPE, C-WRITE, C-RECOVERY, C-READ; D§§2.1–2.2, 4.1–4.2,
5.3–5.4, 7–8; O§§2, 8.1; P§§5, 7; S RET-10/12, REL-08/09/10;
Q-DB-02/06/08/09/10, Q-SEC-09, Q-RES-06/08/09/10/13/14.
Outcome: NOT_RUN.

Fixture/actions: each negative row uses a separately prepared synthetic copy of
known original/history/current-authority state; native corruption bindings remain
UNBOUND. Never overwrite preserved evidence or reset a database to obtain a clean
startup. Restart/restore and attempt protected Head/Event/new-write/original-recovery
inspection as appropriate, with current independently established access where
that access source is still available.

| Source state | Fixed observable oracle |
| --- | --- |
| Verified genuine original, positively proved absent head and no orphan events (`H0`) | Explicit NotRecorded(original), original collector/Finalize/sold quantities intact and observed revision 0 allowed. It means no observation by this producer, not no physical receipt. |
| Original missing, partial, corrupt or unverifiable paid Finalize provenance | Unsupported/unavailable original is explicit; never NotRecorded, zero quantities, fulfilled status or invented revision 0 authority. No accepted write/entitlement fabrication. |
| Genuine but unsupported source kind/unit profile, such as FOOD rather than normalized RETAIL | Explicit unsupported/unavailable evidence; no retail reinterpretation, backfill or invented receipt authority. Existing food/remedy obligations are not declared completed. |
| Head absent but E1 is present; orphan/inconsistent head/event; head says 2 events but one is missing; cumulative kg says 1.500 while preserved E1/E2 sum is 1.550 | Explicit unavailable/inconsistent evidence. No proved absence, zero/completed fallback, truncated history or silently repaired accepted event. |
| Valid existing head, genuinely missing explicitly requested Event | Distinct missing-event result under current access; no substitution of latest E2 for requested E1/other operation. A missing accepted event expected by the head is inconsistency, not this ordinary missing-ID case. |
| Current account/credential/grant/admission/policy/authority component missing, corrupt or unsupported | Fail closed with an explicit unavailable/recovery/compatibility state; no implicit founder-only current authority, recreated enrollment, old grant activation, new Master appointment or result disclosure from historical authority alone. |
| Restore is truncated, tampered, wrong-key/schema/branch/environment, or lacks required current components | Reject/unavailable recovery with no destructive reset or target-authority activation; preserve the previous usable state. Do not revive tokens/private keys or erase history. |
| Stale/incomplete cut lacks known accepted or refused operation tail | Disclose exact available cut/known gaps; absent tail is reconciliation/unavailable evidence, never proof of refusal, success, physical nonreceipt or permission for a new operation. Epoch advancement cannot manufacture the missing result or original authority. |

Expected throughout: no original observation/refusal is silently erased, recreated
or used as current authorization. Durable intact original result recovery is subject
to current authorized projection and integrity; unavailable sources never permit
new effects or an absent-history assertion. Exact public error enums are
B-UNAVAILABLE; the above semantic distinctions and all no-effect expectations are
fixed. A supported healthy retained source remains intact after rejected restore.
L4: explicit missing/unavailable/denied/refused states stay distinct and do not show
successful receipt, recording editor or documentary fallback. L6: real compatible,
corrupt/incomplete local restore rehearsals remain required and NOT_RUN.
