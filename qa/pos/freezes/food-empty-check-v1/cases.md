# Empty food check cases v1

Specification status: **FROZEN v1**, subject to `freeze.json` validation.
Execution status for every case and variant: **NOT_RUN**. All numeric values are
exact minor EGP or exact declared ingredient units. No live data is used.

Sources and exact citations are mapped in `crosswalk.md`. EMPTY is the chosen
incremental behavior contract in `public-contract.md`, distinct from originals.

## Shared preconditions, observations and layers

Use `fixtures.json`. Each case/variant starts independently. The branch has
currently enabled restaurant/café empty-check/menu capabilities, healthy admitted
Master, authenticated authorized A and current activated policy. Stock starts at
`20 bread / 4000 g meat / 20 cheese`, reservations `0`, carrying value `7000`;
recorded drawer cash `100000`, collection/payment/ingredient/task deltas zero.
No prior new check or operation result exists for that case's opening operation.
This is already-provisioned synthetic local data; no central provisioning/run.

The existing SFC menu draft is a **separate** fixture. Its exact order ID and
revision `7` are retained. A new creation uses the real returned/read current
order ID and revision, frozen once as equality checkpoints before a later fault.
No initial revision value, number of preparatory edits or revision increment is
invented. Native IDs/schemas may be bound without changing semantic equalities.

Required layers: L4 normal installed-app actions, L3 protected same-device
adapter and actual admitted LAN RPC, and L2 independent durable Master readback.
L5 is required for concurrency, delayed/lost replies, activated revocation and
restart; native physical/lifecycle observations remain separate. No L1-only,
in-memory, injected private-state or fabricated gateway result can pass (OWNER
lines 18–21; QUALITY §3 lines 49–54 / §4.3 lines 104–108).

Run baseline N1/N2 (WAN/central unavailable, healthy LAN/Master, no standby
dependency). Use N3 client partitions, N4 duplicate/lost/reordered/concurrent
delivery, N5 client/Master restart/precommit fault and N7 local policy/catalog
activation as specified. Windows/macOS/Android/iPhone/iPad client/master roles
and production storage drivers remain required; unexecuted variants remain
unverified. Arabic RTL/English LTR, keyboard and touch preserve the same labels,
authority and confirmation rules in EFD-01–04 and EFD-07 (QUALITY §4.2–4.3
lines 91–108; POLICY §8 line 140; ACCEPT UX-05 line 210).

Compare independent before/after business cuts: new check identity/owner/state,
exact service/reference/seat label, line/portion/quote/payable, stock/value and
reservations/issues/tasks, collection locks/allocations/payments/drawer cash and
business documents. Only explicitly permitted creation or first-menu-save facts
may change. Authentication rotation, legitimate denial audit and a stable rejected
operation result are separate permitted records. No order/revision equality is
inferred from a command return or local cache alone.

Capture original operation ID and exact actual native business body at the normal
first-request checkpoint, before faults. Preserve original semantic actor, branch,
service labels and any historical references; transport credentials/request IDs
do not replace them. Use observable barriers, not sleeps; missing bindings are
`UNBOUND`/blocked. An assertion's checkpoint cannot be replaced by a later observed
successor value (BLUEPRINT §§5.1–5.3 lines 272–297).

## EFD-01 — opening and refreshing the creation form never submit

**Contract:** EMPTY point 4. **Original references:** POLICY §8 lines 140–148;
ACCEPT UX-05/UX-06 lines 210–211; QUALITY Q-NAV-03 line 231 / Q-UX-05 line 259.
**Layers/profiles:** L2/L3/L4/L5; N1/N2/N4/N7. **Bindings:** EFD-BG-01–03/05.

1. As current authorized A, open the normal empty-check form. Enter one valid
   service/reference/optional-note fixture; do not explicitly confirm.
2. Refresh current authority/form, including same-principal policy/session refresh
   where supported. Deliver an earlier form/read response after the newer read.
   Return/reenter the form without confirmation in a separate variant.
3. Required business submission count caused by opening/refresh is exactly `0`.
   No new durable check/result/line/portion/quote/payable, reservation/issue/task,
   payment/collection/drawer effect exists. Stock/value/cash remain initial.
4. No stale callback or control activation interpreted merely as opening/refresh
   may create a check. A real separately explicit confirmation is tested in
   EFD-02. Preallocating an unused ID is not a business submission.

Unstaged form-field retention/style across refresh or reentry is not specified
by this new contract. If cleared, explicitly reenter valid labels before EFD-02;
do not invent a positive restoration oracle. Current protected details and
authorization still cannot be revived by old replies.

## EFD-02 — explicit confirmation creates one durable empty owned check

**Contract:** EMPTY points 1–3. **Original references:** OPER §1 lines 13–20 /
§2 lines 26–36 / §6 line 128; ARCH §3.1 lines 91–99; BLUEPRINT §4.4 line 140 /
§6 line 318. **Layers/profiles:** L2/L3/L4; N1/N2. **Bindings:** EFD-BG-01–04.

1. Under current A/branch/company authority, independently choose each
   `DINE_IN`, `COUNTER`, `TAKEAWAY` service fixture. Supply its exact nonblank
   service label/reference and optional seat note. There is no prior create
   outcome or same-case check. The fixture has no handoff/reassignment request.
2. Explicitly confirm opening once. Capture original operation/body/actor; bind
   actual creation result and independently read the new check from durable
   Master storage using the current authorized read path.
3. Exactly one original check exists. Creator/current owner is A according to
   trusted current Master context; branch/company are the authenticated fixture's
   food scope, with the currently selected supported food capabilities. Service,
   reference and supplied seat note are exactly equal to confirmed input.
   An absent optional note remains semantically absent; no wire null/omission
   representation is mandated.
4. The check is durable, unpaid, unlocked, unsent; line/portion/quote counts and
   payable/collected/remaining monetary obligation are `0`. Reservation/issue/task
   and payment/collection/drawer effects are `0`; stock/value/cash remain
   `20/4000 g/20`, `7000`, `100000`. No kitchen send, completed sale/payment,
   collection lock or price quote is manufactured by opening an empty check.
5. Read the same check again under current authorization. Same check and exact
   labels remain; a read/refresh creates no second check or effects. Capture its
   actual current order ID/revision for later tests, without assigning `7`.

Service labels are not managed occupancy identities; do not require a table,
counter or pickup allocation model, or infer shared ownership from equal labels.
Activity/profile validation follows current capabilities, not a universal rule
that every company label determines a hard-coded activity.

## EFD-03 — invalid service reference cannot partially open a check

**Contract:** EMPTY point 1/3. **Original references:** QUALITY §5 line 118;
BLUEPRINT §5.4 lines 303–311. **Layers/profiles:** L2/L3/L4; N1/N2.
**Bindings:** EFD-BG-01–03.

1. Independently attempt confirmation with the valid selected service but
   reference absent, reference `""`, or reference three ASCII spaces `"   "`.
   In a separate variant submit an unsupported semantic mode `UNSUPPORTED_MODE`
   through the actual bound typed request, if available.
2. Missing/blank reference or unsupported mode fails safely with an actionable,
   access-safe validation result. No check or partial owner/service record is
   committed, no default label silently replaces input, and every initial
   commercial/stock/task/payment/cash value is unchanged. No false success.
3. For the valid takeaway fixture containing leading/trailing spaces and leading
   zeroes, explicitly confirm. Its nonblank reference is retained **exactly**,
   without trimming, numeric conversion, substitution or label-driven linking.
   All EFD-02 zero-effect assertions hold.

Exact validation message/code and native missing-value representation are
unbound. `DELIVERY` is an original broader workflow, outside this increment's
three chosen modes; this case does not declare it universally unsupported.
No universal Unicode whitespace-normalization contract is invented.

## EFD-04 — current master authority and owner privacy govern opening/read/save

**Contract:** EMPTY point 2. **Original references:** OPER §2 lines 26–34 /
§5 line 124 / §12 line 320; ARCH §7 lines 216–222 / §8 lines 228–241 /
§11 lines 284–290; POLICY §1 lines 21–25; ACCEPT OWN-03/CFG-05/TAX-07
lines 32/150/123; QUALITY Q-SEC-04/Q-SEC-06 lines 190/192.
**Layers/profiles:** L2/L3/L4/L5; N1/N2/N3/N4/N7. **Bindings:** EFD-BG-01–05.

| Stable variant | Action | Firm expected outcome |
| --- | --- | --- |
| EFD-04-CURRENT | Form was opened under A's prior grant; activate local removal of create access, account disablement, session revocation or device removal before confirmation. Attempt stale UI confirmation and actual direct request; deliver old allowed read last. | Current Master denies new unauthorized work, no original/new check or stock/task/money effect; protected access cannot revive from prior grants/replies. No client hint supplies actor/branch authority. Legitimate denial audit is separate. |
| EFD-04-SCOPE | Attempt the operation under unprivileged identity or wrong branch/company; after successful EFD-02, ordinary B tries list/direct-ID/subscription/cache/read/edit of A's check. | No cross-scope creation/adoption or ordinary private-order access. Errors/projections do not expose A's protected labels/order. Original creator/owner/state/body remain. B may separately create B's own check only with B's current grants/new operation, never by adopting A's original. |
| EFD-04-PARTITION | Partition the client before new confirmation reaches the Master; retain inert permitted local draft input. Reconnect under current auth; inspect any pending original outcome before a fresh action. | No independently committed authoritative check or “saved at branch” success while commit is not established; no alternative writer or new automatic operation. Same healthy Master may serve other clients. Form opening/refresh still submits `0`; original unknown requests retain their original identity. |
| EFD-04-WRITER | Send to a retired/inactive authority or an unavailable Master under the actual supported fault/control path. | No unauthorized writer commit or false success. Preserve honest unavailable/unknown outcome and any original pending request for allowed recovery. Never promote another client from a timeout. |

Private unstaged input retention after access loss is unbound; no retention choice
may leak protected values or authorize work. The created check's durable history
and original unresolved operation are not erased to clear a new principal's UI.

## EFD-05 — duplicate original opening creates one check; mismatch cannot alter it

**Contract:** EMPTY point 5. **Original references:** BLUEPRINT §2.1 line 32 /
§§5.1–5.3 lines 272–297; OPER §5 line 124; ACCEPT OWN-11 line 40;
QUALITY §5 lines 120–121 / Q-RES-02 line 207.
**Layers/profiles:** L2/L3/L4/L5; N1/N2/N4/N5. **Bindings:** EFD-BG-02–05.

1. At real first-confirmation checkpoint, fix original opening operation O:
   ID, exact native business body, A, food branch, service/reference/note and any
   historical references. Commit a valid EFD-02 check and capture returned/read
   original check identity/current revision and result.
2. Repeat the identical O under authorized recovery, then concurrently deliver
   identical O twice in an independent first-submission schedule. After resolution
   of the successful first confirmation, exactly one original check/result exists;
   duplicate returns the same original result and check identity/labels/owner.
   No extra check, portion/quote/task/reservation/issue/collection/payment/cash
   effect or successful conflicting original is permitted.
3. Independently reuse O with changed service, changed nonblank reference, changed
   optional seat note or changed semantic actor/scope. Actual mismatch/access
   rejection leaves the original check/result/body/owner/labels exactly unchanged
   and creates no other business effect. Repeat after supported restart.
4. A transport request/connection/session ID is not the original business identity.
   Do not create a new operation to hide mismatch or reinterpret an original
   request as the current user's form.

Different operation IDs for two separately intended/confirmed checks are not
transport duplicates merely because labels match. OWN-11 requires explicit
business resolution for an accidental independent duplicate; no managed label
uniqueness or automatic cross-operation merge is introduced here.

## EFD-06 — lost response and restart recover the original empty check

**Contract:** EMPTY points 3–5. **Original references:** BLUEPRINT §4.2 line 113 /
§5.3 lines 291–297; ARCH §18.5 lines 524–528; POLICY §8 lines 144–148;
ACCEPT REL-03/REL-04/UX-06 lines 133–134/211; QUALITY §5 lines 122–125 /
Q-RES-02/Q-RES-04 lines 207/209.
**Layers/profiles:** L2/L3/L4/L5; N1/N2/N3/N4/N5/N7.
**Bindings:** EFD-BG-02–06.

1. Confirm real EFD-02 creation with original O fixed before the fault.
   Independently exercise (a) actual precommit failure, and (b) durable commit
   followed by lost response. Save evidence of the achieved boundary.
2. For (a), no durable check or successful committed result exists; all initial
   effects remain unchanged. Show truthful incomplete/unknown/rejected state as
   appropriate. Preserve O if unresolved; do not fabricate a check from its
   preallocated ID or confuse “not currently recorded” with a conclusive success.
3. For (b), restart the client and, separately, the same Master after commit/before
   response. Current authorized original-operation lookup recovers exactly one
   durable empty check with original ID/body/actor/branch/service/reference/seat
   labels and unpaid/unlocked/unsent/zero-effect facts from EFD-02. No new order
   identity, amount, current actor substitution or duplicate opening is created.
4. Reopen/refresh the form or perform read-only recovery: no form-driven business
   submission. Any separately explicit authorized retry uses only exact O and
   meets the EFD-05 at-most-one invariant. Automatic exact-original transport retry
   outside the form boundary is not specified; it must still preserve O and never
   create a different business operation or repeat effects.
5. If fresh create/edit permission is removed after commit, preserve the original
   durable check/O and attribution. Recovery uses an actual currently permitted
   original-account or scoped-supervisor route; missing grants/routes are blocked,
   not broad authority or fabricated success. Another principal's ordinary UI
   cannot inherit the pending operation or private labels.

Missing precommit/commit/reply/restart barriers block their variant. No reducer
event, assumed process crash or return value can prove durable creation/recovery.

## EFD-07 — first menu save uses actual current check/source

**Contract:** EMPTY point 6. **Original/frozen references:** OPER §3 lines 42–50;
POLICY §3 lines 41–47; SFC-CASE SFC-01 lines 79–101 / SFC-03 lines 145–153;
SFC-FIX lines 262–270/309–359; ACCEPT TAX-03/PRC-01/UX-05 lines 119/159/210.
**Layers/profiles:** L2/L3/L4/L5; N1/N2/N4/N7. **Bindings:** EFD-BG-01–05.

1. Starting-mode NEW: use an actual EFD-02 durable empty check. Read its current
   owner and actual current ID/revision under current auth. Starting-mode SFC:
   independently use the untouched existing MENU-A fixture, exact order ID and
   revision `7`. Never replace that frozen fixture or force NEW to be revision `7`.
2. Read the exact current authorized menu source. Enter quantity `2`, select
   original product/variant/cheese-option IDs, and exact item note
   `no salt / بدون ملح` and line seat note `Seat 02 / المقعد 02`.
   Check-level service labels from NEW remain their original confirmed values;
   do not confuse the check's optional note with the menu line's note.
3. Before fresh explicit menu confirmation, no line, portion/quote/payable,
   ingredient/task/payment/drawer business effect is persisted. An earlier
   confirmation or current-looking cached source cannot authorize a save after
   locally activated owner/version/permission/source change. Recheck actual
   current order and compatible source; stale direct save rejects/conflicts
   without effects or silent revision `7` substitution.
4. Original-source variant: fresh authorized source has unit `11000`; explicit
   first save adds exactly one original-source quantity-`2` line at `22000`.
   Current-compatible variant: activate MENU-A-CURRENT while the check is empty
   and unquoted; exact compatible IDs/notes remain, fresh unit `14000`, explicit
   first save adds one quantity-`2` line at `28000`. Tax/discount/charges are `0`.
5. Save uses a separately fixed menu-save operation identity and actual current
   target order/revision, never O's create identity or an invented version. Both
   starting modes retain their own correct check/owner/service context; no
   cross-check source adoption. Stock/value/reservations/issues/kitchen tasks/
   payment/collection/drawer effects remain initial. Menu save is not kitchen send
   or payment. Created line/quote/total may change only as expressly stated.

This does not rewrite a protected existing `22000` quote when catalog changes;
the compatible-current variant begins with no such quote. It also does not define
post-send grouping, cancellation pricing or managed occupancy.

## Unresolved public bindings and genuine remaining choices

| ID | Unbound fact | Execution consequence and firm minimum |
| --- | --- | --- |
| EFD-BG-01 | Normal empty-check controls, user-selected service/reference/note and explicit confirmation; form-open/refresh and identity/note observations; normal first-menu controls. | Bind actual public UI actions/semantics. Missing observation blocks the assertion. No new technical UI or private injection; opening/refresh business submissions remain `0`. |
| EFD-BG-02 | Current creation/read/menu-save/recovery request schemas and native enum/optional-note/revision representation; precise errors. | Bind actual public production paths without inventing wire fields/procedure keys. Service/reference/note semantics and original equality rules remain frozen. No initial/incremented numeric revision is prescribed. |
| EFD-BG-03 | Synthetic qualification provisioning, current auth/company activity capabilities, local policy/catalog activation and independent durable readback. | Real local production services/storage required. No cache/client hint/in-memory substitute; no central run. Correct current actor/branch/owner and durable empty result must be observed. |
| EFD-BG-04 | Public durable zero-state projections for lines/portions/quotes/payable, ingredients/reservations/tasks, collection/payment/drawer facts and service labels. | Zero values mean no created business facts/effects, not a required array/table/null schema. Labels are labels; no occupancy model or storage representation required. |
| EFD-BG-05 | Actual first-request/precommit/commit/reply barriers, duplicated/concurrent request controls, partition and supported restart/lifecycle actions. | Record achieved boundary. Missing hook blocks only the affected variant, never becomes a pass or a synthetic reducer proof. |
| EFD-BG-06 | Actual scoped original-result recovery grant after create/edit revocation. | Preserve O/check/actor, fail closed while unavailable. No broad edit grant, actor relabelling, evidence deletion or invented success. |
| EFD-BG-07 | Unstaged empty-form value retention/restoration/styling; automatic exact-original retry outside the form boundary; unusual Unicode blank definitions. | Not newly specified. Do not invent positive form-restoration/normalization or blanket retry oracle. No protected leakage, form-driven submit, automatic new operation or change to original semantic labels. |

All seven cases are firm **under the assigned EMPTY increment**, with actual
bindings still unbound. Empty committed creation remains a chosen permissible
workflow rather than an independently discovered universal original requirement.
The specification is frozen before any executor wiring or production run; none
has occurred. Corrections retain this version and require a separate rationale.
