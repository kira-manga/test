# Acknowledged original supplier lookup — cases v1

Frozen **2026-11-05** with [scope/oracles](README.md) and [fixtures](fixtures.json).
**All eight cases, variants and profiles: NOT RUN. Tested revision: none.**
Every case requires I L2/L3; S is supporting only, R/D separately evidenced.
Fault/transition cases add L5. All use N2. Source keys resolve in README.
`ZERO_LOOKUP_EFFECTS` and current authority apply to every action and refusal.

## SAOL-01 — Earlier acknowledged commitment remains an original

**Fixture:** F-COMMITTED. **References:** REL-04, CFG-07, UX-06;
Q-DB-02/04, Q-RES-02/09. SUP Data and persistence; DOM §§2.1/5.1–5.3/7;
NATIVE NSUP-01 steps 9–13 and C2-ACK continuation 4–5.

1. Complete the frozen prefix: create `K_CREATE`, display/explicitly ACK it;
   then update the same `S` using distinct `K_UPDATE`, display/explicitly ACK it.
   Independent current detail now has `later` names and active=false.
2. Enter the captured `K_CREATE` as lookup data in the shared application and
   invoke its explicit lookup action under current original-recovery authority.
3. Observe the actual shared original-result presentation. **Expect:** committed
   `RESULT_CREATE`, exact original operation/supplier/actor/scope/digest/expected
   and affected revision identity. Any presented result names/active are exactly
   `original`/true, never `later`/false. No new prepare/mutation dispatch occurs;
   current detail remains the updated inactive supplier. No automatic ACK.
4. Explicitly ACK that displayed original. Only its appropriate display clears.
   Look it up explicitly again: the same original remains available; neither
   prior ACK nor the later update turns it into missing, new work or current data.
5. Close/reopen the actual retained owners through supported confirmed lifecycle,
   without replacing stores/keys. Before explicit login no private result or
   automatic lookup appears. Explicitly authenticate the same employee afresh,
   verify current authority and repeat step 2. Expect the same original, not a
   reply adopted from the old session/lifetime.

**Exact final:** supplier count **1**, creates **1**, updates **1**, committed
originals **2**, refused originals **0**. All original identities/content remain;
lookup/ACK/reopen add **0** business effects and **0** enrollments. Reopen adds
N5; it is not backup restore or native-key qualification by itself.

## SAOL-02 — Earlier acknowledged refusal stays conclusive after another update

**Fixture:** F-REFUSED. **References:** REL-04/10, CFG-07;
Q-DB-02/03, Q-RES-02/09. DOM §§5.2–5.4; SUP Data and persistence;
NATIVE NSUP-01 steps 7–10, C2-ACK continuation 2–4.

1. Complete F-COMMITTED, then submit `K_REFUSE` with its saved **R_UPDATE**
   and `refused_attempt` values. `R_UPDATE` was invalidated by K_UPDATE.
   Require genuine durable optimistic refusal, with no supplier change.
   Display and explicitly ACK `RESULT_REFUSE`.
2. Prepare a distinct `K_LATER` with the genuinely current revision and
   `after_refusal` values; commit, display and explicitly ACK. Current `S` now
   has those names and active=true.
3. Explicitly look up `K_REFUSE` through the application. **Expect:** the exact
   immutable refused original with its safe original conflict details, original
   actor/scope/digest and saved expected revision. It is not outcome-unknown,
   authoritative absence, today's supplier, a newly evaluated refusal, or an
   invitation to silently refresh/retry its mutation. Present and explicitly ACK.
4. Repeat explicit lookup; compare original durable result and fresh current `S`.

**Exact final:** supplier count **1**, creates **1**, updates **2**, committed
originals **3**, refused originals **1**. Refused mutation effects **0**; later
lookup/ACK effects **0**. Original refusal and all committed history persist.

## SAOL-03 — Known IDs and caller identity text cannot authorize lookup

**Fixture:** independent F-COMMITTED allocations; extra genuine identities below.
**References:** OWN-01/02, CFG-03/06; Q-SEC-01/04/07/09.
DOM §§2.1–2.2/4.2/5.1/5.3–5.4; ARCH §§5–8; SUP Identity and current authority.

| Independent input/action | Exact expected outcome |
| --- | --- |
| Empty operation input, then `not-a-domain-id` | Safe invalid-input/unavailable action, no private original or partial projection, no mutation/ACK/enrollment. Parse before record access; no fallback to the last displayed operation. No invented fixed error string. |
| Authenticate genuine same-branch `E_OTHER`, without supervisor recovery of E; supply the real `K_CREATE` | Deny private recovery/adoption. Correctly scoped supplier-read grants do not disclose E's original. Caller actor/device/session/branch fields, if exposed by the real contract, cannot override the verified principal. |
| Genuine permitted employee of another branch; separately another company/organization; supply `K_CREATE` and original scope text through actual exposed request paths | No inherited original-branch authority or private existence/details; safe scope/access refusal, no supplier effects in either scope. No branch switching or reenrollment from the ID. |
| Where a real decode/result-delivery boundary exists, deliver a mismatched operation/owner/scope or malformed ID for the captured K_CREATE lookup | Reject the mismatched result as unusable; never display/ACK it as K_CREATE, adopt the other original, or infer authoritative absence. In I/R, corrupt only an actual delivery; a fabricated callback is S evidence only. |

Inspect both shared UI refusal and actual protected gateway denial where the
request can legally reach it. Disabled controls alone do not prove Master checks.
Original branch retains **1 supplier, 1 create, 1 update, 2 committed originals**.
All extra lookup/ACK effects **0**; other-scope state is unchanged.

## SAOL-04 — Current recovery authority is independent and mandatory

**Fixture:** independent F-COMMITTED; changes by genuinely authorized local
activation, not caller-grant edits. **Network:** N2/N7; N3 for missed notification.
**References:** OWN-02, CFG-03/05/06/07; Q-SEC-01/03/04/06/09.
OWNER Master authority; ARCH §§7–8; DOM §§5.2–5.4; SUP Identity and current
authority; READ Every response/A retired-unqualified authoritative service.

Attempt explicit K_CREATE lookup and any retained displayed-original control in
each independently established variant:

- Admitted/transport-ready device but no authenticated human session.
- Current E session with **purchasing-read + supplier-administration but no
  original-recovery grant**; also each grant alone. Keep the cached old grant
  in the Client for the missed-update variant.
- Expired or revoked session, disabled employee, revoked/unadmitted device, or
  locally activated policy no longer permitting recovery.
- Required current verification unavailable, selected retained owner/attachment
  no longer qualified, or Master actually retired. Discovery/READY/historical
  admission is deliberately not treated as current authority.

**Expect:** no private original disclosure/control on stale authority and no
partial result, successful empty-history fiction or implicit login. Status/identity
may remain available only under their own current authority. Safety cleanup of a
private screen is not supplier ACK. Denial does not undo either committed mutation
or alter original attribution; supplier/original counts remain F-COMMITTED.

Positive contrast in a fresh eligible fixture: E has current **own-original
recovery**, but not purchasing-read or supplier-administration. Original lookup
succeeds within that grant and can be presented/explicitly ACKed; current supplier
page/detail and new mutation remain denied. Missing unrelated grants must not
be silently supplied. No full cashier/supervisor permission is inferred.

## SAOL-05 — Older display and ACK never consume unrelated uncertainty

**Fixture:** F-UNRESOLVED. **Network:** N2/N4; N5 reopen.
**References:** OWN-02, REL-03/04/10, UX-06, CFG-07;
Q-DB-02/04, Q-SEC-04, Q-RES-02/09, Q-NAV-07.
DOM §§3/4.2/5.2–5.3; ARCH §8; SUP Data and persistence;
NATIVE NSUP-04 and C2-ACK Limits that are not relaxed.

1. After F-COMMITTED, durably prepare/dispatch `K_PENDING` once. Confirm its
   actual Master commit independently, but lose delivery before application
   consumption. The genuine retained owner still has unresolved K_PENDING,
   never displayed/ACKed; its original actor/digest/revision are captured.
2. Explicitly request the older acknowledged K_CREATE. If the genuine existing
   continuation permits coexistence, require exactly RESULT_CREATE, present it
   and explicitly ACK **only that displayed original**. Attempting an ACK of
   not-displayed K_PENDING must not resolve/remove it or free its slot.
3. Preserve K_PENDING's genuine pending history and discoverability throughout.
   Close/reopen the same owner; no automatic login/retry/ACK. After fresh explicit
   authentication/current verification, inspect preserved uncertainty and
   explicitly recover K_PENDING. Its one genuine committed original is recovered,
   never restaged/relabelled. Do not ACK it until actually presented.

**Exact:** Master supplier count **1**, creates **1**, updates **2**, committed
originals **3**; current supplier has `pending` values. Until its own explicit
recovery, K_PENDING remains unresolved in the application. Older lookup/ACK adds
**0** effects and cannot clear that uncertainty. A private result display may
clear on logout without deleting the protected original.

**Bounded unknown:** no display-slot/coexistence policy is specified. If genuine
workflow rules prohibit step 2, require truthful not-ready behavior preserving
K_PENDING; record the positive coexistence lookup/display/ACK sub-observation
**NOT RUN / contract or route unavailable**, not PASS. Do not bypass a lock,
ACK uncertainty, restage K_CREATE or change continuation to manufacture a result.
SAOL-01/02 remain mandatory positive application lookups.

## SAOL-06 — Unavailable/unknown is never manufactured authoritative absence

**Fixture:** F-COMMITTED; last variant F-NOT-DISPATCHED. Add L5, N3/N4/N5.
**References:** REL-03/04/10, UX-06; Q-DB-06, Q-RES-02/04/09.
DOM §§5.2–5.4; SUP Data and persistence; NATIVE NSUP-04/05.

| Independent actual boundary | Exact expected result |
| --- | --- |
| Lookup K_CREATE cannot reach the current authority, result is lost, or real decoding fails | Truthful unavailable/unknown outcome, no displayed resolved original and no ACK eligibility from those bytes. Never a refused command, authoritative absence or empty original history. Preserve saved K_CREATE identity/history. |
| Actual retained operation storage or Master read fails before complete qualified delivery | No partial/private result or accepting replacement empty store. Report storage/recovery unavailability; don't manufacture absent history or restage an acknowledged command. A fault-injected accepting port does not qualify this storage variant. |
| K_NOT_SENT is durably prepared by its genuine owner, never dispatched, with no handler able to commit it; explicit fresh qualified Master lookup actually establishes not-recorded | Report time-qualified authoritative absence, distinct from transport unknown and conclusive refusal. No committed/refused result is invented. No automatic dispatch, new ID, ACK, history deletion or permanent cached rejection. Only an existing separately explicit continuation could submit the same original; this case does not submit it. |

After restoring the actual failed dependency and current authority, explicitly
look up K_CREATE again: exact RESULT_CREATE returns, current `S` remains `later`.
All variants retain **1 create, 1 update, 2 committed originals**, **0** extra
supplier effects. F-NOT-DISPATCHED also retains **1** genuine unsent original;
no new Master business result/effect exists for it. If no supported public route
exposes not-recorded, record that sub-observation unrun; an arbitrary
ID or local missing file cannot supply the authoritative answer.

## SAOL-07 — ACK targets an actually displayed original, including repeats

**Fixture:** independent F-COMMITTED and F-REFUSED variants.
**References:** CFG-07, UX-06, OWN-02; Q-SEC-04/06, Q-NAV-03.
SUP Data and persistence/Identity and current authority; DOM §5.3;
NATIVE NSUP-04 step 5 and C2-ACK continuation 5/Limits that are not relaxed.

1. Explicitly look up K_CREATE (separate variant K_REFUSE) and observe genuine
   presentation of that original. Receive/render/recompose, edit lookup input,
   and revisit the view without invoking ACK. **Expect:** no automatic ACK,
   mutation, lookup retry or change of the displayed original's identity.
   Permitted view/lifetime cleanup may hide the display; that is not ACK and
   cannot consume its retained original history.
2. Invoke an unrelated/not-displayed original's ACK via the actual available
   action boundary; never invent an ACK envelope. It cannot clear the displayed
   original or any pending record. Correct explicit ACK then clears only the
   appropriate original display; durable original/history persists.
3. Repeat the same ACK: idempotent or truthfully no-longer-applicable according
   to the supported surface, with **0** business effects. Explicitly look up
   and present K_UPDATE, then deliver the retained earlier-original ACK action
   again. It cannot clear or ACK K_UPDATE. It cannot be retargeted by current
   selection, ID text or stale callback closure.
4. Fresh explicit lookups still recover both exact originals. If a public action
   does not permit an unrelated-ID or retained-callback invocation, record the
   supporting/direct-boundary coverage separately; do not infer that assertion
   from a disabled button or invent protocol fields.

Counts stay exactly their fixture prefix. ACK does not remove Master results,
rewrite actor/digest/revision, resolve a different original or establish authority.
No fixed scheduler-state/receipt-envelope or repeated-ACK return enum is required.

## SAOL-08 — Revocation, lock and retirement fence late output and ACK

**Fixture:** independent F-COMMITTED allocations; real ordered barriers, not
sleep/retry races. Add L5; N2/N4/N5/N7.
**References:** OWN-02, CFG-05/06/07, REL-07, UX-06;
Q-SEC-04/06/09, Q-RES-10, Q-NAV-03/06/07, Q-DI-02.
OWNER Master authority; ARCH §§7–8/18.1/18.5; DOM §§3/4.2/5.3/6;
SUP Identity and current authority; READ Data may be disclosed;
NATIVE NSUP-07 and NSUP-04 steps 2–4.

| Frozen ordering | Exact expected result |
| --- | --- |
| K_CREATE lookup authorized/read; revoke current recovery permission or session at Master **before private output commitment**, while Client misses notification | No original private output/partial result to the now-unauthorized owner. An earlier auth check, cached grant or retained transport session cannot authorize disclosure/ACK. Original commit remains durable, not undone. |
| Genuine authorized output already committed, but not yet presented; locally lock/logout or switch E to E_OTHER **before consumption**, then release old delivery and stale ACK action | Immediately clear private old-session state; no protected frame/flash, original display or ACK under the new/locked owner. Do not claim retroactive Master undelivery; old bytes never become a fresh authorized lookup. E's retained original remains private and unchanged. |
| Request in flight; actual application/session/retained physical response owner retires/closes before delivery; reopen the same durable original in a new lifetime, then release old delivery/control | Old lifetime cannot publish, ACK, reattach or adopt the new session. No automatic login/lookup/retry or replacement empty history; current unavailability is truthful. Ordinary logout does not itself stop or replace Master. |

For each variant, regain access only by genuinely supported current activation/
reopen and **explicit** fresh employee authentication as needed. A fresh explicit
K_CREATE lookup by its permitted original owner returns RESULT_CREATE. Do not
revive a retired Master/physical binding to make this positive observation; if no
authorized current owner is available, leave it unrun. K_CREATE's actor/scope/
digest/revision/result and K_UPDATE remain exact; **1 supplier, 1 create,
1 update, 2 committed originals**, **0** additional effects throughout.
