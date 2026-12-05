# FOOD activity authority — cases v1

Status of every family and every concrete variant: **NOT RUN**. This is the
READY FOR FREEZE candidate. Source keys refer to [README.md](README.md); all
business scalars, stable request IDs and oracle values are in
[fixtures.json](fixtures.json). Layer/network/platform obligations are expanded
in [coverage.md](coverage.md).

## Common inputs and assertions

Each slash-separated variant is a separate independent reset and result record.
The stable concrete ID is `FAA-nnn/<listed variant tokens>/<platform pair>/<network
profile>`; tokens must be recorded before execution. There are 62 fixed case
families. Do not infer PASS for an unrun variant from another variant or layer.

Unless overridden, use B1, its current enabled owner, live session, admitted
device, all explicitly applicable operation/read grants, authentic F-BURGER,
the original owner cash session, stock bread 10/value 1,000 minor and meat
1,500 g/value 3,000 minor, drawer cash 100,000 minor. All observations come from
authorized production reads and independently read committed ledger/result/source
views. Do not use the command return or mocked call counts as the only oracle.

For Add/Send/BeginCollection, the target must be a genuine compatible, owned,
unsent synthetic order with valid quoted selection and no payment, reservation,
issue or task. Positive cases establish it through the real Draft/Add workflow.
An authority-negative initial absent/empty/other fixture needs a supported native
historical target without inventing an activity disable/replacement transition.
Retain its literal original format/evidence; it does not grant a fresh operation.
If that historical fixture cannot be composed, record GAP-LEGACY-1/GAP-NATIVE-1
as a blocker. A nonexistent target, stale revision or fake in-memory order cannot
prove the missing-activity guard. No case in this package applies disable,
replacement, draining or a new historical-access policy.

Apply these assertions to every rejected/unavailable attempt (`Z`):

- Zero new/changed orders, lines, quotes and order/payable revisions from the
  attempt. The already-existing target and its original evidence stay intact.
- No stock reservation, physical quantity/value change, ingredient issue,
  reversal, waste, kitchen task/preparation event or preparation delivery/print
  job. Available/reserved/physical values equal the exact supplied baseline.
- No collection lock, payment instruction, recorded payment, cash movement,
  paid-sale finalization, refund, balance/credit or custody reassignment. An
  already unresolved physical payment is retained as evidence, not erased.
- No new employee grant, activity activation/replacement or source/history
  rewrite. No accepting trust/history/legacy fallback and no silently new
  business operation ID.
- Safe truthful refusal/unavailability and recovery guidance, not success. A
  complete native-supported refusal/audit/recovery record is permitted where the
  existing contract requires it; do not invent FOOD-specific result codes,
  durable refusal rules or permanent absence/conflict certificates.

Accepted empty/quoted drafts have exactly the `D0`/`D2`/`D3` business effects,
plus their complete supported original operation, actor, actual activity source,
audit/journal and required durable jobs. A draft audit/result is not a kitchen,
stock or money effect. Quoted ingredient quantities describe a selection; they
are not reservations. Exact integer/scaled equality is required for money,
quantities and values; there is no floating-point tolerance.

All fresh protected commands must validate the Master's current employee,
session, admitted device, applicable operation grant, branch and ownership at
their serialized commit boundary. Revocation cases use an independently
authorized audit observer to inspect historical results. They do not settle
disclosure to the revoked employee (GAP-POLICY-2).

## Exact activity and authentic applied source

### FAA-001 — exact activity matrix

Variants: the six sources below × `RESTAURANT`/`CAFE` ×
`Draft`/`Add`/`Send`/`BeginCollection` (48 variants). For Draft/Add use K-MISSING;
for Send/BeginCollection use K-SUPPORTED so kitchen absence cannot hide the
activity guard. Each operation is fresh under its fixed original ID.

| Actual B1 applied source | RESTAURANT request | CAFE request |
| --- | --- | --- |
| S-ABSENT | Z | Z |
| S-EMPTY, explicit applied [] at local revision 1/company revision 0 | Z | Z |
| S-OTHER, [CLOTHING, SUPERMARKET] | Z | Z |
| S-R, [RESTAURANT] | Allowed | Z |
| S-C, [CAFE] | Z | Allowed |
| S-BOTH, [CAFE, RESTAURANT] | Allowed | Allowed |

Allowed means exactly D0 for Draft, D2 for Add, S2 for Send, C2 for
BeginCollection. Enabling one FOOD activity never enables the other. The exact
actual applied profile is retained for every accepted new command.

Layers/profiles: L1 plus required L2/L3; BASE-OFFLINE. Sources: ACT Current
authority and Drafts and kitchen capability; OWNER-KITCHEN; INITIAL Observable
contract; PUBLICATION Required observable behavior; ARCH §3.1; DOMAIN §4.1;
ACCEPT TAX-07; QUALITY Q-SEC-01/Q-SEC-09.

### FAA-002 — authentic publication or sibling application is insufficient

Variants: `S-PUBLISHED-ONLY`/`S-B2-ONLY` × the two exact FOOD activities × the
four operations (16 variants). Submit a fresh protected operation at B1 using
otherwise valid current employee authority and kitchen support as in FAA-001.

Expected: Z at B1. Protected current observation remains absent at B1, even
where P-R7 has a valid native company signature or B2 applied it. Neither a
company publication nor the company-head session applies it to B1. B2's actual
state remains unchanged. Publishing/applying that prerequisite produces no
order, reservation, issue, task, payment, cash or employee grant at B1.

Layers/profiles: L1/L2/L3; BASE-OFFLINE/N7. Sources: ACT Current authority;
INITIAL Observable contract; PUBLICATION Required observable behavior;
ARCH §3.1; DOMAIN §4.1; ACCEPT TAX-07/OWN-01.

### FAA-003 — menu, recipe, station and client assertions are not authority

Variants: S-ABSENT/S-EMPTY × `authentic_recipe_only`/`configured_station_only`/
`cached_menu_only`/`client_food_enabled_flag`/`client_company_profile_claim`/
`company_head_login_only` × the four operations (48 variants). Request
RESTAURANT, supply the named hint with otherwise valid current employee grants;
use K-SUPPORTED for Send/BeginCollection.

Expected: Z. The hint never changes B1's actual absent/empty observation, grants
activity, or authorizes a business commit. A cached/current UI permission or
capability claim is not Master activity/employee evidence.

Layers/profiles: L1/L2/L3 and L4 for the three client/UI hints;
BASE-OFFLINE/N7. Sources: ACT Current authority; INITIAL Observable contract;
PUBLICATION Required observable behavior; ARCH §§3.1/5/7; DOMAIN §4.1;
QUALITY Q-SEC-05/Q-SEC-06/Q-SEC-09.

### FAA-004 — native evidence must match branch, company and organization

Variants: `sibling_branch_applied_reference`/`other_company_signed_restaurant`/
`other_organization_signed_restaurant` × four operations (12 variants). A valid
signature enables RESTAURANT in the foreign scope, isolating the scope error
from activity absence. Submit at B1 with B1 credentials and valid target data.

Expected: Z. No foreign source becomes B1's authentic applied authority; no
cross-scope source/record/cache join or partial business mutation. The legitimate
foreign publication/branch records remain intact.

Layers/profiles: L1/L2/L3; BASE-OFFLINE. Sources: ACT Current authority;
PUBLICATION Required observable behavior; INITIAL Observable contract;
ARCH §§3.1/5/7; DOMAIN §§4.1/5.1; ACCEPT OWN-01/TAX-07;
QUALITY Q-SEC-01/Q-SEC-09.

### FAA-005 — malformed, unauthenticated or inconsistent evidence fails closed

Variants: `missing_native_trust`/`syntactically_valid_untrusted_signature`/
`wrong_signing_domain`/`noncanonical_publication_bytes`/
`retained_publication_differs_from_applied_reference`/
`wrong_profile_or_publication_identity`/`truncated_retained_evidence`/
`corrupt_retained_evidence` × four operations (32 variants). Start with the exact
specified unavailable/corrupt evidence condition; do not successfully disable or
replace an existing profile. Use otherwise valid current authority.

Expected: Z. No proof is accepted from signature syntax, a foreign domain,
repair/coercion or history fallback. Corrupt/inconsistent retained evidence is
reported as an integrity/unavailability condition, not ordinary absent state or
an applied empty set. No success, silent database reset or fabricated original
read view; retain existing supported failure/recovery behavior.

Layers/profiles: L1 validation where possible; required L2/L3/L5 for native
trust, retained evidence and corruption; BASE-OFFLINE/N5/N7. Sources: ACT Current
authority and Original evidence and compatibility; PUBLICATION Required
observable behavior and Additive v1 public wire contract; INITIAL Observable
contract; DOMAIN §10; QUALITY Q-DB-02/Q-DB-06/Q-SEC-07.

### FAA-006 — absent, explicitly empty and another activity are distinct reads

Variants: S-ABSENT/S-EMPTY/S-OTHER/S-R/S-C/S-CORRUPT (6 variants). Perform the
real protected current activity read as its currently authorized observer.

Expected: absence has no applied profile; empty has a real authentic original
profile with activities [] and local revision 1 distinct from company revision 0;
other has its exact [CLOTHING, SUPERMARKET] source; S-R/S-C have their exact
distinct singleton. A later unactivated publication is not returned as applied.
Corrupt evidence is not returned as absence or an ordinary empty set. Read
creates no activity/business/permission effects. Unauthorized protected reads
are covered in FAA-027, not implied by this fixture.

Layers/profiles: L1/L2/L3; BASE-OFFLINE/N5 for corruption. Sources: ACT Current
authority; INITIAL Observable contract and Additive local integration identities;
PUBLICATION Required observable behavior; DOMAIN §4.1.

### FAA-007 — exact requested enum identity, without accepting coercion

Variants: `restaurant`/`cafe`/`Restaurant`/`CAFE ` /`FOOD`/`RESTAURANT,CAFE`
× four operations (24 variants), with S-BOTH and all other prerequisites valid.

Expected: invalid requested activity cannot become a fresh accepted operation;
Z. No lowercasing, whitespace repair, FOOD alias, joined-name interpretation or
silent fallback to another activity. Existing valid source remains unchanged.
Syntax/business error spelling is not invented here.

Layers/profiles: L1/L2/L3; BASE-OFFLINE/N4. Sources: ACT Current authority;
PUBLICATION Required observable behavior and Additive v1 public wire contract;
INITIAL Observable contract; DOMAIN §10; QUALITY Q-SEC-07.

## Blocked unpaid drafts and protected physical paths

### FAA-008 — explicit empty draft when only kitchen execution is unavailable

Variants: S-R/RESTAURANT and S-C/CAFE × DINE_IN/TAKEAWAY/DELIVERY
(6 variants). Supply required channel details, real current authority and
authentic applied source. Kitchen alone is unavailable; explicitly save no items.

Expected: D0. Exactly one branch-saved owner draft, clearly blocked/unpaid,
zero selected quantity/payable and **no quotation**. No preparation work,
reservation, issue, task, payment/cash or paid receipt. Original authority/actor
lineage is retained; kitchen support is not asserted by the valid profile.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE. Sources: OWNER-KITCHEN; ACT Drafts
and kitchen capability and Original evidence and compatibility; OPS §§5/6;
DOMAIN §4.4; COMPANY §8; ACCEPT REL-01/UX-04.

### FAA-009 — authentic quoted Add remains blocked and unpaid

Variants: same 6 activity/channel variants as FAA-008. Add exactly two regular
F-BURGER portions to the genuine D0 order under its current authoritative
revision while K-MISSING continues.

Expected: D2. Total gross/payable 22,800 minor, net 20,000, illustrative tax
2,800; exact quoted bread 2/meat 300 g are not reserved. Physical/available stock
stays bread 10/meat 1,500 g, carrying values 1,000/3,000 minor, drawer cash
100,000; zero collection/issue/task effects. Required modifier, quantity, catalog
and price provenance are authentic and pinned; the actual activity source is
retained with this Add's original operation.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE. Sources: OWNER-KITCHEN; ACT Drafts
and kitchen capability and Original evidence and compatibility; ARCH §13;
DOMAIN §§4.3–4.5; OPS §§3/5/6.1/10; ACCEPT KIT-01/TAX-04/PRC-01.

### FAA-010 — incremental additions do not begin collection or preparation

Variants: S-R/RESTAURANT and S-C/CAFE (2 variants). From D2, add one more
authentic regular burger with the immediately current order revision and a new
fixed AddOne operation identity from fixtures.json; K-MISSING remains the sole missing capability.

Expected: D3, exactly three quoted portions: net 30,000/tax 4,200/payable 34,200
minor. Physical/available stock and value and drawer cash remain the baseline.
No reservation, issue, task, collection lock/payment or hidden preparation on
the third addition. Prior quoted lines/actors and exact original sources remain
retained, with a distinct new operation for the real additional selection.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE/N4 for duplicate Add.
Sources: ACT Drafts and kitchen capability; OWNER-KITCHEN; DOMAIN §4.4;
OPS §§3/5/6.1; ACCEPT KIT-02/OWN-11.

### FAA-011 — missing kitchen is not a source, quantity or price-validation waiver

Variants: the nine explicit `catalog.unavailable_or_invalid_selection_variants`
in fixtures.json, with S-R, valid owner/current permissions and K-MISSING.
Submit each Add against an otherwise genuine D0/current revision; the stale
revision variant intentionally submits its recorded predecessor instead.

Expected: Z for the invalid/missing selection or stale revision; no partially
added line/quote or money/stock/task effect. A wrong-company/untrusted recipe,
missing/duplicate exclusive required option, zero/negative quantity, fractional
portion unsupported by precision 0 or incompatible KG/PORTION unit cannot be
quoted through the kitchen exception. A valid request uses the Master's price,
not a client-computed amount or catalog cache assertion.

Layers/profiles: L1/L2/L3/L4 for selection UI; BASE-OFFLINE/N4/N7.
Sources: ACT Drafts and kitchen capability; OWNER-KITCHEN; ARCH §13;
DOMAIN §§4.3/5.1–5.2; COMPANY §6; OPS §§5/6.1/10;
ACCEPT STK-05/CAT-03/CAT-08/TAX-07; QUALITY Q-SEC-07.

### FAA-012 — separate blocked drafts do not silently allocate stock

Variants: S-R/RESTAURANT and S-C/CAFE (2 variants). Two independently authorized
owners create two empty drafts, then each adds two regular burgers concurrently
using distinct stable operations and valid revisions; K-MISSING.

Expected: exactly two owned quoted drafts, each D2 (22,800 minor and two
portions), with distinct creator/owner/operation identities. Combined selected
quantity is four; stock remains physically and available bread 10/meat 1,500 g,
reserved zero, value 1,000/3,000, drawer cash unchanged and zero kitchen/payment
effects. Neither draft is a stock promise to its owner.

Layers/profiles: L1/L2/L3/L5; BASE-OFFLINE/N4. Sources: ACT Drafts and kitchen
capability; OPS §§2/5/8; DOMAIN §§4.4–4.5; ACCEPT OWN-03/STK-02;
QUALITY Q-RES-01.

### FAA-013 — Send requires actual kitchen execution support at the Master

Variants: S-R/RESTAURANT and S-C/CAFE × protected same-device/real RPC
(4 variants). From D2 and K-MISSING, submit a direct fresh Send for its exact
two unsent portions, bypassing disabled UI controls.

Expected: Z. D2 stays blocked/unpaid; no issue (bread/meat stay 10/1,500 g),
stock value change, task, print/preparation instruction, collection or cash
effect. Authentic recipe/station/profile do not assert missing native execution
support. A stale client with Send visible receives the same protected denial.

Layers/profiles: L1 plus required L2/L3 and L4 UI observation;
BASE-OFFLINE/N3/N4. Sources: OWNER-KITCHEN; ACT Drafts and kitchen capability;
OPS §6.1; DOMAIN §§4.4–4.5; ACCEPT KIT-01/REL-03;
QUALITY Q-SEC-06/Q-RES-04.

### FAA-014 — BeginCollection is guarded before ingredient reservation/payment

Variants: the same 4 authority/adapter variants as FAA-013 ×
TAKEAWAY/DELIVERY (8 variants). From valid unpaid D2/K-MISSING, submit the
protected beginning of collection directly for its quoted 22,800-minor payable.

Expected: Z. No collection lock, reservation (bread 0/meat 0), payment request,
recorded tender/cash, issue/task or paid-sale finalization. D2 remains blocked
and unpaid with physical/available bread 10/meat 1,500 g, not C2. Reject before
asking the operator/customer for physical payment. Guarding Send alone fails
this case even if Send itself refuses correctly.

Layers/profiles: L1 plus required L2/L3/L4; BASE-OFFLINE/N4.
Sources: ACT Drafts and kitchen capability; OWNER-KITCHEN;
DOMAIN §§4.4–4.5; OPS §§6.1/8/9; ACCEPT KIT-15/STK-08;
QUALITY Q-DB-03/Q-RES-01.

### FAA-015 — alternative route or mixed priced parent cannot bypass either guard

Variants: `direct_Send`/`direct_BeginCollection`/
`batch_or_shortcut_Send`/`batch_or_shortcut_BeginCollection`/
`F-MIXED_parent_BeginCollection`/`F-MIXED_retail_or_service_payment_route`
with valid S-R and K-MISSING (6 variants). Bind supported route equivalents to
these behaviors; unsupported routes must refuse before effects. Mixed parent
has one unsent burger, one water and one non-stock service, quoted 13,680 minor.

Expected: Z for the attempted Send/collection/physical path. A priced parent,
retail component, service classification, generic endpoint, client shortcut or
batch cannot reserve/collect around its unsent FOOD kitchen requirement. Mixed
water stays physical 4/reserved 0; bread/meat/value/cash stay baseline; no
fictional parent stock, partial reservation/issue or preparation/payment work.
This does not prohibit unrelated genuine retail/service business.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE/N4.
Sources: ACT Drafts and kitchen capability; DOMAIN §§4.4–4.5/10;
COMPANY §6; OPS §§6.1/8; ACCEPT CAT-07/STK-03;
QUALITY Q-SEC-09.

### FAA-016 — supported Send retains the original FOOD issue timing

Variants: S-R/RESTAURANT and S-C/CAFE (2 variants). With actual K-SUPPORTED,
send the two unsent D2 portions before any collection.

Expected: S2: bread 8/value 800 minor; meat 1,200 g/value 2,400; one issue
effect set (bread 2/meat 300 g, total issued value 800 minor), exactly two
durable one-portion grill tasks. No payment/cash/paid-sale finalization;
the check remains unpaid at 22,800 minor. Complete original recipe/activity,
actor, operation, issue/task/result/audit/journal/outbox effects share the commit.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE/N4/N5. Sources: ACT Current authority
and Original evidence and compatibility; OPS §§5/6.1;
DOMAIN §§4.4–4.5/5.2; ACCEPT KIT-01/KIT-02;
QUALITY Q-DB-03/Q-DB-04/Q-RES-02.

### FAA-017 — supported BeginCollection reserves, without early issue or money

Variants: S-R/RESTAURANT and S-C/CAFE (2 variants). With actual K-SUPPORTED,
begin collection of the valid unsent two-portion D2 payable.

Expected: C2. One 22,800-minor payable lock and one reservation allocation set,
bread 2/meat 300 g reserved; physical quantities/value stay 10/1,500 g and
1,000/3,000 minor, available becomes 8/1,200 g. No issue, kitchen task,
recorded payment/cash or paid-sale finalization merely for beginning collection.
Original collecting actor/session and exact source/payable revision are retained.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE/N4/N5. Sources: ACT Drafts and kitchen
capability; DOMAIN §§4.4–4.5; OPS §§6.1/9; ACCEPT KIT-15/STK-08;
QUALITY Q-DB-03/Q-RES-02.

### FAA-018 — supported prepay-to-Send converts its own reservation once

Variants: S-R/RESTAURANT and S-C/CAFE (2 variants). C2 → one synthetic actual
cash payment 22,800 minor/no change → kitchen Send → applicable finalization.
Use distinct stable business IDs per real transition and preserve original IDs
on retries. Actual kitchen support and current permissions remain available.

Expected: payment P2: collected 22,800/remaining 0, exactly one cash effect
+22,800, drawer 122,800, physical ingredients still 10/1,500 g, reservation
2/300 g and no early issue. Send SP2 converts that own reservation to one issue:
physical 8/1,200 g, reserved zero, value 800/2,400, two tasks and issued value
800. Further finalization/retries retain the same issue/task IDs and quantities,
cash/collected 122,800/22,800; no second collection or ingredient deduction.

Layers/profiles: L1/L2/L3/L4/L5; BASE-OFFLINE/N4/N5. Sources: ACT Original
evidence and compatibility; DOMAIN §§4.4–4.5/5.2; OPS §§6.1/9;
ACCEPT KIT-12/KIT-15/KIT-02; QUALITY Q-DB-03/Q-RES-02.

### FAA-019 — supported paths still reject a component shortage atomically

Variants: Send/BeginCollection with S-R, K-SUPPORTED and F-SHORT-MEAT
(2 variants). Two burgers require 300 g but only 250 g released meat exists;
bread 10 remains sufficient.

Expected: Z against this shortage baseline, with permitted current shortage
detail: meat short by exactly 50 g. Physical/available bread 10/meat 250 g,
reserved zero, value 1,000/500 minor; no partial bread reservation/issue,
task, lock or payment request. Neither activity nor manager permission enables
negative stock. No prior valid quoted line is silently deleted.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE/N4. Sources: OPS §§6.1/8;
DOMAIN §4.5; ACCEPT STK-01/STK-03/KIT-11;
QUALITY Q-DB-03/Q-RES-01.

### FAA-020 — a downstream printer failure preserves a committed Send

Variants: `printer_unavailable_after_commit`/`printer_reply_lost_after_commit`
(2 variants). Begin with a genuinely supported S2 commit, then fail its
downstream printing response. Recover/retry the same original Send.

Expected: same S2 issue/task/result IDs and stock/value. Printing/uncertain
delivery state is explicit; no new independent kitchen ticket/portion,
blind issue rollback, automatic restock/refund, repeated issue/payment or
invented preparation-start fact. This case concerns downstream printer failure,
not permission to Send when required kitchen execution was already unavailable.

Layers/profiles: L2/L3/L4/L5; BASE-OFFLINE/N4/N5/N8.
Sources: ACT Original evidence and compatibility; OPS §§6.1–6.2;
ACCEPT KIT-02/KIT-07/KIT-08/UX-08; QUALITY Q-RES-02.

### FAA-021 — kitchen capability loss cannot leave a partially guarded commit

Variants: Send/BeginCollection × `support_lost_before_business_commit`/
`support_lost_after_durable_business_commit` (4 variants). Use saved observable
fault/serialization schedules and an actual production support boundary, not a
client flag. Current source/employee permissions remain valid.

Expected: loss before commit yields Z with no issue/task or reservation/lock
and no payment instruction. A completed supported commit before loss remains
S2/C2 with exact original identities/effects, recovered once rather than
silently rolled back or retried as new physical work. Later fresh Send/collection
while unavailable is denied. This case does not decide activity/channel disable
or draining/refunds for existing checks.

Layers/profiles: required L2/L3/L5; BASE-OFFLINE/N4/N5.
Sources: ACT Current authority, Drafts and kitchen capability and Original
evidence and compatibility; OPS §§5/6.1; DOMAIN §§4.4/5.2;
QUALITY Q-DB-03/Q-RES-01/Q-RES-02.

## Current employee, session, device and serialized authorization

### FAA-022 — admitted device without an authenticated employee is insufficient

Variants: `paired_device_no_employee_session`/`client_supplied_actor_without_session`
× four operations (8 variants). Source S-R and real kitchen support are valid;
submit directly through the protected local/RPC behavior without a current
branch employee session.

Expected: Z, no protected order/source/private read disclosure. Device pairing,
terminal display profile or caller employee ID never identifies an authorized
human actor. No grant is inferred from signing, menu or admitted connection.

Layers/profiles: L1/L2/L3; BASE-OFFLINE. Sources: ACT Current authority;
ARCH §§5–7; DOMAIN §§4.2/5.1; ACCEPT OWN-01;
QUALITY Q-SEC-01/Q-SEC-09.

### FAA-023 — current live session, not an old token or UI snapshot

Variants: `revoked_session`/`expired_session`/`other_branch_session`
× four operations (12 variants). Keep employee grant, authentic S-R and
kitchen support otherwise valid; submit with the named actual Master session
state, including a client that missed its revocation notification.

Expected: Z; no fresh authority from a cached authenticated screen, prior
token, another branch login or silent renewal against central. Protected
current access requires the live local session; fresh local re-login/refresh
with retained applicable grants is a separate authorized path, not this denial.

Layers/profiles: L1/L2/L3 and L4 stale-session display;
BASE-OFFLINE/N4/N7. Sources: ACT Current authority; ARCH §§6–7;
DOMAIN §4.2; ACCEPT OWN-01/CFG-05; QUALITY Q-SEC-03/Q-SEC-06/Q-SEC-09.

### FAA-024 — current admitted device and branch membership are independent

Variants: `unadmitted_device`/`retired_or_revoked_device`/
`other_branch_admitted_device` × four operations (12 variants). Use a current
enabled employee/session/grant and authentic S-R; the named device condition
must be real in the Master admission state, not merely a UI flag.

Expected: Z; no fresh business or private/source disclosure through a device
claim, stale encrypted connection or another branch's trust. Device admission
does not survive local revocation merely because the client missed notification.

Layers/profiles: L1/L2/L3; BASE-OFFLINE/N4/N7.
Sources: ACT Current authority; ARCH §5; DOMAIN §§4.1/5.1;
QUALITY Q-SEC-01/Q-SEC-06/Q-SEC-09.

### FAA-025 — enabled employee and the exact operation grant are both required

Variants: `employee_disabled`/`applicable_operation_grant_missing`/
`explicit_operation_deny` × four operations (12 variants). Maintain a live
session/admitted device and authentic S-R. For the grant variants, other
operation grants remain enabled; activity activation must not add a grant.

Expected: Z on each missing/denied fresh operation. In the selective-grant
fixture where Draft/Add remain permitted and Send/BeginCollection lack their
respective grant, Draft/Add still give D0/D2 while the denied physical operation
gives Z even with K-SUPPORTED. One operation grant is not a substitute for
another; activity authority is an additional prerequisite.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE/N7.
Sources: ACT Current authority; OWNER-KITCHEN; INITIAL Observable contract;
ARCH §7; DOMAIN §4.1; ACCEPT CFG-03; QUALITY Q-SEC-06.

### FAA-026 — publication, activation, company administration and service identities do not grant FOOD

Variants: `native_signature_as_permission_claim`/
`local_activity_activation_permission_only`/`company_admin_session_only`/
`master_service_identity_only` × four operations (16 variants). Source S-R is
valid and K-SUPPORTED; no current explicit applicable branch FOOD employee
grant is present. The activation-only variant has its genuine explicit local
activation permission, not a borrowed catalog or sale permission.

Expected: Z. No central company-head login, native company endorsement,
activation grant or Master service credential grants branch cashier business.
No sale permission, new employee grant or appointment is created by activity
publication/application.

Layers/profiles: L1/L2/L3; BASE-OFFLINE. Sources: ACT Current authority;
INITIAL Observable contract; PUBLICATION Required observable behavior;
ARCH §§5–7; DOMAIN §§4.1/5.1; QUALITY §2/Q-SEC-01/Q-SEC-09.

### FAA-027 — branch, owner and current-read permissions remain protected

Variants: `same_person_B2_account_requests_B1`/
`unrelated_company_account_requests_B1` × four operations; separately
`other_B1_cashier_Add`/`other_B1_cashier_Send`/
`other_B1_cashier_BeginCollection`/`ungranted_current_activity_read`/
`wrong_branch_current_activity_read` (13 variants). Use known valid IDs and
current target revision so guessed/nonexistent data cannot hide the scope error.

Expected: Z for business attempts, and no unauthorized protected current
activity/order/source projection for reads. The original owner retains their
order, source lineage, cash custody and pending work. Another branch account,
even of the same person, inherits none of B1's access. Kitchen/service access
does not permit ordinary prices/cashier operations. This is current access;
broader original-result access after read revocation remains GAP-POLICY-2.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE/N7.
Sources: ACT Current authority; ARCH §§3.1/5/7–8; DOMAIN §§4.1/4.2/4.4;
OPS §2; ACCEPT OWN-01/OWN-03/OWN-07/TAX-07/CFG-06;
QUALITY Q-SEC-04/Q-SEC-06/Q-SEC-09.

### FAA-028 — stale client grants or capability flags cannot authorize commit

Variants: four operations (4 variants). Capture a valid client permission/source
projection, then atomically revoke the applicable grant at the Master without
delivering the notification. Submit the original-looking fresh request, including
tampered client allow/capability fields, through actual local/RPC paths.

Expected: Z under the Master's current policy revision. No fresh grant from
the cached snapshot, missing notification, local queue or client permission
list. Private current UI/read/subscription changes follow current access, not
the retained old allow list. Existing committed originals retain attribution.

Layers/profiles: L1/L2/L3/L4; BASE-OFFLINE/N3/N4/N7.
Sources: ACT Current authority; ARCH §7; DOMAIN §§4.1/5.2;
ACCEPT CFG-05/CFG-06; QUALITY Q-SEC-06/Q-RES-04.

### FAA-029 — revocation and business commit share Master serialization

Variants: the four named `authorization.race_revocations` × four operations ×
`revocation_commits_first`/`business_commits_first` (32 variants). Use K-MISSING
for Draft/Add and K-SUPPORTED for Send/BeginCollection, authentic S-R and
saved deterministic barriers at actual authorization/commit boundaries.

For `revocation_commits_first`, let earlier source/authorization observations
succeed, commit the current local permission/employee/session/device revocation,
then release the business attempt. Expected: Z, including no quoted Add, issue
or reservation based on the earlier valid observation.

For `business_commits_first`, establish its durable cut before the revocation
commit. Expected: exactly D0/D2/S2/C2 respectively, original actor/source and
one original outcome retained. After revocation, a new business ID is denied;
revocation neither repeats nor rolls back the committed effects. An authorized
audit observer verifies the cut and exact deltas. Do not require disclosure to
the revoked employee or make a new read policy for original recovery.

Layers/profiles: required L2/L3/L5, L1 only for serial-outcome modeling;
BASE-OFFLINE/N4/N7. Sources: ACT Current authority; ARCH §§7/11;
DOMAIN §§5.1–5.2; ACCEPT CFG-05/REL-04;
QUALITY Q-SEC-06/Q-DB-03/Q-RES-01/Q-RES-02.

### FAA-030 — account switch or device move does not retag pending work

Variants: Draft/Add × `A_logs_out_B_logs_in_before_commit`/
`A_commit_reply_lost_then_B_logs_in`/`A_moves_to_second_admitted_device`
(6 variants). Use genuine pending original operations, source S-R and
K-MISSING, real session move/logout and the configured one-interactive-session
policy. B lacks access to A's active order/recovery.

Expected: a commit after A's revoked session cannot create new work; a commit
before logout remains A's D0/D2 and literal original identity/source. B never
sees/adopts A's private draft, late response/token or queued mutation. A's
protected unresolved original survives separately; moving A to a fresh admitted
session keeps the same actor/operation and recovers once when current recovery
access is granted. No cash closure/transfer, actor reassignment or new business ID.

Layers/profiles: L1/L2/L3/L4/L5; BASE-OFFLINE/N4/N5.
Sources: ACT Current authority and Original evidence and compatibility;
ARCH §§5/7–8; DOMAIN §§4.2/5.1; OPS §2;
ACCEPT OWN-02/CASH-06/UX-06/UX-07; QUALITY Q-SEC-04/Q-RES-02.

### FAA-031 — client-Master partition preserves pending identity, not local authority

Variants: four operations × `request_never_reaches_Master`/
`Master_commits_reply_not_received` (8 variants). Partition one admitted client
while the actual Master remains healthy and serves another authorized client.
Use K-MISSING for Draft/Add and K-SUPPORTED for Send/BeginCollection.

Expected: before delivery there is no branch commit, reservation, issue or
money effect; the first client may preserve only permitted private draft/pending
state and must not claim Saved at branch or financial finalization. In the
lost-reply variant the Master has exactly D0/D2/S2/C2, while the client retains
unknown original identity. The other client can save its own authorized draft.
After reconnect/current reauthorization, query/retry the same original semantic
request: one original result/effect set, no fresh ID, independent cached writer,
central checkout or standby promotion.

Layers/profiles: required L2/L3/L4/L5; N1/N2/N3/N4.
Sources: ACT Current authority and Original evidence and compatibility;
ARCH §§11/23; DOMAIN §§5.1–5.3; COMPANY §8;
ACCEPT REL-01/REL-03/UX-06; QUALITY Q-SEC-02/Q-RES-04.

## Literal original source, recovery and compatibility

### FAA-032 — new FOOD operations retain literal authentic original authority

Variants: S-R/RESTAURANT and S-C/CAFE × four operations (8 variants). Commit
the supported D0/D2/S2/C2 outcome, then request its protected original source
through the actual native original-selection/history composition.

Expected: exact B1, organization/company, requested activity, publication/profile
identity, company revision 7, local applied revision 1 and signed original bytes
from that operation; original operation/actor and referenced activation remain
bound. Empty Draft also retains authority without inventing a quotation. A
today-created source DTO or current read does not establish literal original
verification, even when its values happen to match. Missing native composition
is blocked, not a passing codec/source-existence result.

Layers/profiles: L1 identity/content checks; required L2/L3 and L5 restart;
BASE-OFFLINE/N4/N5. Sources: ACT Original evidence and compatibility;
INITIAL Observable contract; DOMAIN §§4.4/5.1/7/10;
ACCEPT REL-04/REL-08; QUALITY Q-DB-03/Q-RES-02.

### FAA-033 — later authentic publication remains unapplied, without rewriting originals

Variants: Draft/Add/Send/BeginCollection (4 variants). B1 has applied P-R7;
retain each operation's original. Publish authentic P-R8-UNAPPLIED, same profile
identity/revision 8 enabling only CAFE, without branch replacement/activation.

Expected: B1 current read and newly permitted RESTAURANT commands still use
P-R7/company revision 7/local revision 1, with the normal D0/D2/S2/C2 outcomes.
New CAFE Draft remains denied. Literal originals still select P-R7, never the
latest company publication. No automatic branch activity change, source rewrite,
refund, draining or stock release is inferred from publication.

Layers/profiles: L1/L2/L3; BASE-OFFLINE/N7. Sources: ACT Current authority and
Original evidence and compatibility; INITIAL Observable contract; PUBLICATION
Required observable behavior; ARCH §3.1; DOMAIN §4.1; ACCEPT TAX-07.

### FAA-034 — another valid source or a fabricated read cannot verify an original

Variants: `different_authentic_publication_same_activity_set`/
`today_current_read_as_original`/`caller_assembled_historical_read_view`
(3 variants). Retain a P-R7-authorized original and attempt original verification
with the named alternative. The different publication is P-ALT-R7, same company
and RESTAURANT set but a distinct exact publication/profile identity.

Expected: no successful literal-original verification from the substitute; no
business effects or original rewrite. Only native-selected original P-R7 can
establish that operation's source. Equality of enabled activity sets, prices or
syntactically valid signatures does not make a different original authentic.

Layers/profiles: L1 content binding plus required L2/L3 native history;
BASE-OFFLINE/N7. Sources: ACT Original evidence and compatibility;
PUBLICATION Required observable behavior; DOMAIN §§7/10;
ACCEPT KIT-09/REL-08; QUALITY Q-DB-02.

### FAA-035 — committed identical retries recover before fresh current-source preparation

Variants: four operations × `current_activity_source_unavailable`/
`current_catalog_source_unavailable` (8 variants). Lose the response after a
real D0/D2/S2/C2 durable commit. Keep original history/result available and
current employee/session/device plus explicit recovery-read permission valid;
make only the named fresh current source unavailable. Retry/query the exact
same original semantic request, then repeat after actual process restart.

Expected: exact original result, IDs, actor, source bytes, quote and D0/D2/S2/C2
effects recovered once. No repeated issue/task/reservation/cash or new order,
source preparation, silent rekey or rejection solely because today's fresh
source is unavailable. A fresh different business identity still requires all
current prerequisites. No original-disclosure grant after read revocation is
tested or inferred.

Layers/profiles: L1 stable identity; required L2/L3/L5;
BASE-OFFLINE/N4/N5. Sources: ACT Original evidence and compatibility;
DOMAIN §§5.1–5.3/7/10; OPS §5; ACCEPT KIT-02/REL-04/UX-06;
QUALITY Q-RES-02/Q-DB-03.

### FAA-036 — same original identity with changed semantic input cannot recover as a new command

Variants: `quantity_2_to_3`/`requested_RESTAURANT_to_CAFE`/
`changed_modifier`/`changed_expected_revision`/`changed_target_order`/
`different_employee_actor` × `current_source_available`/
`current_source_unavailable` (12 variants). Retain the original committed Add
or Send and submit the named changed body under its exact same operation ID.

Expected: semantic conflict or unauthorized actor, zero additional effects;
the original result/source/identity remains intact. Source unavailability never
turns changed input into an accepted rekey, permanent absent certificate or
second order/issue. A different employee cannot adopt the originating actor.
Exact FOOD error spelling remains GAP-FOOD-WIRE-1.

Layers/profiles: L1/L2/L3/L5; BASE-OFFLINE/N4/N5.
Sources: ACT Original evidence and compatibility; DOMAIN §§5.1–5.3/10;
ACCEPT KIT-02/OWN-02/REL-08; QUALITY Q-RES-02/Q-SEC-09.

### FAA-037 — transient transport changes preserve one semantic original

Variants: `new_RPC_request_ID`/`fresh_same_employee_session`/
`same_employee_second_admitted_device`/`current_connection_incarnation_changed`
(4 variants). Retry a committed Add after lost response with unchanged business
body, expected revision and actor, current recovery permission and real admitted
transport. Preserve original command format/digest.

Expected: the original D2/IDs/source/actor, no new quote/line or monetary/stock
effect. Legitimate transport/session changes do not rekey the business original;
the original recording's device/session evidence is not rewritten. Newly added
activity checks/fields must not change historical canonical hashing.

Layers/profiles: L1/L2/L3/L5; BASE-OFFLINE/N3/N4/N5.
Sources: ACT Original evidence and compatibility; DOMAIN §§4.2/5.1/10;
ARCH §§5/8; ACCEPT OWN-02/REL-08; QUALITY Q-RES-02/Q-SEC-04.

### FAA-038 — source deferral keeps the pending original without manufacturing an outcome

Variants: Draft/Add (2 variants). Submit a valid original while its trustworthy
current activity source is unavailable before business commit. Preserve the
submitted identity/body; later restore that exact authentic source without
changing permissions, input, prices or expected revision and retry the same ID.

Expected: initial Z, no completed business result inferred from absence,
unavailability or a client timeout. Pending original remains recoverable, not
silently assigned a new ID. If no original committed, the restored-source retry
may establish exactly one D0/D2 under fresh current checks. If a conclusive
original exists, use that original rather than repeat effects. Do not borrow
activation's named deferral or nonrecording rules as a new FOOD error contract.

Layers/profiles: L1/L2/L3/L4/L5; BASE-OFFLINE/N4/N5.
Sources: ACT Current authority and Original evidence and compatibility;
DOMAIN §§5.2–5.3; ACCEPT REL-04/UX-06; QUALITY Q-RES-02.

### FAA-039 — genuine retained older commands recover without retroactive new proof

Variants: `older_committed_Add_without_new_activity_field`/
`older_committed_Send_without_new_activity_field`/
`older_pending_command_on_supported_upgrade` (3 variants). Use genuine
compatible synthetic native original bytes/digests/schema and reader metadata;
none is invented in this package. Current recovery permissions remain valid.

Expected: compatible original readers/recovery preserve exact old identities,
actors, quotes, issue/task evidence and original bytes without demanding a newly
introduced activity proof from that old format, rewriting it or rehashing the
retry into a fresh operation. Pending work keeps its original identity and
explicit known/unknown outcome. Missing actual historical fixture/reader is
GAP-LEGACY-1 and blocked, never a fabricated legacy pass.

Layers/profiles: L1 golden content/digest, required L2/L3/L5;
BASE-OFFLINE/N4/N5. Sources: ACT Original evidence and compatibility;
DOMAIN §10; ACCEPT REL-08/KIT-02; QUALITY Q-DB-01/Q-DB-08/Q-RES-13.

### FAA-040 — fresh legacy routes cannot bypass today's restrictions

Variants: S-ABSENT/S-EMPTY/S-OTHER × four operations; separately S-R/K-MISSING
× Send/BeginCollection (14 variants). Submit a fresh business identity through
each supported older-compatible route, using a genuine compatible target and
otherwise valid current permissions. An unsupported contract refuses before
mutation rather than silently entering a legacy handler.

Expected: Z. Compatibility preserves originals; it never grants missing current
activity or kitchen authority to a fresh command. No accepting old-schema/history
fallback, fabricated source proof, default enabled FOOD activity or new physical
effects. Other genuinely supported fresh legacy FOOD actions remain subject to
the same current activity/kitchen rules; their integration is separately
unfinished. The bounded old empty-draft `CREATE_DRAFT` shape preserves its
original recovery but fresh ingress is deferred as specified by FAA-056.
Do not demand a retroactively invented proof from a retained old original.

Layers/profiles: L1/L2/L3/L5; BASE-OFFLINE/N4/N5.
Sources: ACT Current authority and Original evidence and compatibility;
OWNER-KITCHEN; DOMAIN §§5.2/10; ACCEPT REL-08;
QUALITY Q-SEC-09/Q-RES-13.

## Durable Master, restart, cleanup and application obligations

### FAA-041 — real storage failure is all-or-none for source and business effects

Variants: four operations × `before_any_business_write`/
`between_meaningful_durable_writes`/`after_commit_before_response`
(12 fixed boundary families; enumerate the actual write-cut bindings separately).
Use production Master/SQLite driver and fresh independent read connection.

Expected: before conclusive commit, no partial original source/operation/order/
quote/issue/task/reservation/money/audit/outbox business state and no success;
after actual commit, exactly D0/D2/S2/C2 with complete original proof/result/
journal/outbox, recoverable once. Storage failure/cancellation/uncertain cleanup
keeps existing truthful failure behavior, not a source-policy refusal or accepting
fallback. Inject actual I/O/full-disk/process faults without damaging unrelated
data; each required write cut stays unrun until bound and executed.

Layers/profiles: L2/L3/L5, not L1 evidence; N1/N2/N4/N5.
Sources: ACT Current authority and Authority and verification; OWNER;
ARCH §11; DOMAIN §5.2; ACCEPT REL-04/REL-10;
QUALITY Q-DB-03/Q-DB-04/Q-DB-06.

### FAA-042 — restart preserves blocked unpaid drafts and quoted lineage

Variants: D0/D2/D3 × `clean_restart`/`process_termination_after_commit`
(6 variants). Actually stop/terminate the Master and reopen production storage
without central/standby. Use fresh valid sessions when the lifecycle requires.

Expected: exact original order/line/source/operation/actor/quote and blocked
unpaid status survive; physical bread 10/meat 1,500 g, reserved zero, value
1,000/3,000 and cash 100,000. Reopening does not begin collection, reserve,
issue, create tasks, reprice silently or rekey pending originals. Retry recovers
the original once; expired/revoked sessions do not regain fresh authority.

Layers/profiles: required L2/L3/L4/L5; N1/N2/N4/N5.
Sources: ACT Original evidence and compatibility; DOMAIN §§7/8/10;
COMPANY §8; ACCEPT REL-04/REL-07/UX-06;
QUALITY Q-DB-03/Q-DB-04/Q-RES-09/Q-RES-13.

### FAA-043 — ordinary source unavailability is not false storage retirement

Variants: `no_applied_source`/`native_current_source_unavailable` (2 variants).
Attempt a fresh Draft and observe Z; no actual storage corruption or uncertain
cleanup is injected. Then perform a genuinely authorized supported protected
read/unrelated local action through the same Master.

Expected: no business effect/accepting source fallback and no falsely retired
Master or storage-failure claim caused by the ordinary unavailable source.
Healthy supported local work remains usable. This does not reinterpret real
corruption or uncertain cleanup as safe ordinary absence.

Layers/profiles: required L2/L3; N1/N2.
Sources: ACT Current authority; INITIAL Observable contract and Additive local
integration identities; ARCH §§11/23; ACCEPT REL-01; QUALITY Q-DB-06.

### FAA-044 — native acquisition/cancellation/cleanup cannot create accepting fallback

Variants: `cancel_before_native_source_selected`/
`cancel_after_selection_before_business_commit`/
`native_cleanup_fails_before_commit`/`native_cleanup_uncertain_after_commit`
(4 variants). Use actual supported native ownership/resource lifecycle and
production Master; preserve cancellation and original pending identity.

Expected: no success or business effect before commit; retained original outcome
after commit is D2, recoverable once, without repeated acquisition/stock/money.
Known-clean cancellation permits later healthy authorized work. Uncertain cleanup
retains existing explicit recovery/unavailability and cannot be repaired with an
accepting source/history fallback or fabricated historical view. Do not invent
resource APIs/error names; absent native cleanup composition remains blocked.

Layers/profiles: required L2/L3/L5; N1/N2/N4/N5.
Sources: ACT Original evidence and compatibility; INITIAL Observable contract;
DOMAIN §§5.2/10; OWNER; ACCEPT REL-10; QUALITY Q-DB-03/Q-DB-06.

### FAA-045 — retained corruption is not a historical/current-source repair permission

Variants: `original_source_truncated`/`original_source_authentication_invalid`/
`original_source_operation_binding_inconsistent` (3 variants). Keep current
authentic P-R7 available while corrupting only the isolated synthetic retained
original evidence through the supported fault boundary.

Expected: no successful original verification via today's source or a fabricated
old view; no rewritten original, destructive reset, new command or stock/money/
task effect. Preserve existing integrity/recovery failure and remaining evidence.
A compatible record lacking a later field is tested separately in FAA-039 and
must not be mislabeled corruption.

Layers/profiles: required L2/L3/L5; N1/N2/N5.
Sources: ACT Current authority and Original evidence and compatibility;
DOMAIN §10; ACCEPT REL-08/REL-10; QUALITY Q-DB-02/Q-DB-06.

### FAA-046 — supported local backup/restore preserves source and blocked orders

Variants: `complete_supported_local_copy`/`truncated_or_inconsistent_copy`
(2 variants). Restore an isolated supported local copy containing applied
source/retained originals, D0/D2, identities/permissions and pending outboxes
into its non-authoritative qualified recovery target. No live central operation.

Expected: a valid coherent copy preserves exact source/operation/actor/quote,
blocked unpaid orders and zero issue/reservation/money effects; only separately
authorized recovery admits the new writer and fresh sessions. No old bearer
token resurrection, device-key clone, automatic payment/kitchen replay or
rewriting history. Invalid copy never becomes accepting source/active authority;
coverage/missing-tail gaps stay explicit. Central recovery remains held, not PASS.

Layers/profiles: required L2/L3/L5/L6; N1/N2/N5/N6.
Sources: ACT Authority and verification; DOMAIN §§7/8/10; ARCH §19;
ACCEPT REL-09; QUALITY Q-DB-09/Q-DB-10/Q-RES-08/Q-RES-09/Q-RES-10.

### FAA-047 — installed UI shows blocked unpaid branch-saved state

Variants: S-R/RESTAURANT and S-C/CAFE (2 variants). Use the actual application
to save D0/Add D2 while kitchen execution is unavailable; inspect actual Master
records alongside UI, then attempt Send and beginning collection directly.

Expected: clearly blocked/unpaid and Saved at branch only after durable commit;
empty draft has no quote, added draft displays exact 22,800-minor payable without
a paid receipt or preparation claim. Add remains available under current authority;
Send/collection show actionable unavailability and Master Z. UI alone cannot
grant permissions or classify a missing branch activity as missing kitchen.

Layers/profiles: L2/L3/L4; N1/N2/N4.
Sources: OWNER-KITCHEN; ACT Drafts and kitchen capability; COMPANY §8;
OPS §§5/6; ACCEPT UX-04/UX-06.

### FAA-048 — UI Back/logout/account switch keeps original pending recovery private

Variants: `Back_during_Add_reply_loss`/`logout_then_other_employee`/
`restart_with_unknown_Add` (3 variants). Use actual pending/unknown original
Add with an actual Master cut and K-MISSING; do not invent a second operation
on UI navigation.

Expected: original request/actor/source and truthful pending/committed status
survive; authorized recovery yields original D2 once. Another user has no A
private screen/cache/late response/pending action and cannot inherit it. No new
quote/stock/task/payment or cashier retagging from navigation/retry.

Layers/profiles: required L2/L3/L4/L5; N1/N2/N3/N4/N5.
Sources: ACT Original evidence and compatibility; ARCH §8; DOMAIN §4.2;
COMPANY §8; ACCEPT OWN-02/UX-06; QUALITY Q-SEC-04/Q-RES-02.

### FAA-049 — Arabic/English and input paths keep the same protected behavior

Variants: Arabic RTL/English LTR × touch/keyboard/scanner (6 variants). Use
valid S-R D0/Add D2/K-MISSING, then current grant revocation and a direct
Send/BeginCollection attempt. Select actual supported input adapters.

Expected: same exact quantity, price, blocked/unpaid meaning and focus-safe
selection; no hidden payment/issue/permission shortcut. Invalid/missing choices
still refuse. Revoked fresh Add gives Z and unavailable Send/collection gives Z
under the Master. Unavailable physical input/platform adapter is unverified,
not replaced by a simulated passing hardware claim.

Layers/profiles: L2/L3/L4/L6; N1/N2/N4/N7/N8.
Sources: ACT Current authority and Drafts and kitchen capability;
COMPANY §8; ACCEPT UX-05/UX-06; QUALITY §§3–5/Q-SEC-06.

### FAA-050 — initial activation and fresh FOOD authority have one observable cut

Variants: `FOOD_attempt_before_initial_activation_commit`/
`FOOD_attempt_after_initial_activation_commit` (2 variants). B1 initially has
no applied activity; an explicitly authorized real initial activation applies
authentic P-R7, never replaces an active profile. Serialize with a fresh Draft.

Expected: before the applied commit, Draft Z; after the complete commit, D0.
No partially applied signed profile, original proof or FOOD order. Initial local
revision is exactly 1 and company revision 7 remains distinct; activation itself
has zero stock/reservation/task/money/employee-grant effects and does not assert
kitchen support. Current branch and retained literal activation evidence agree.

Layers/profiles: L1 serial model; required L2/L3/L5; N1/N2/N4/N5.
Sources: ACT Current authority; INITIAL Observable contract and Additive local
integration identities; DOMAIN §§4.1/5.2; QUALITY Q-DB-03/Q-RES-01.

### FAA-051 — duplicate and competing Add do not overwrite or multiply portions

Variants: `same_Add_ID_same_body_concurrent`/
`distinct_Add_IDs_same_expected_revision` (2 variants). Start from D0 with S-R
and K-MISSING. Same-ID requests each add the same two burgers; distinct-ID
requests each target the same exact initial revision/selection.

Expected: same-ID delivery yields one D2, same original line/result/source IDs,
exactly two portions/22,800 minor. Distinct IDs with the same expected revision
permit one valid Add; the stale competitor gives Z. No silent merge/overwrite,
four portions or extra quote; stock/reservation/issue/task/cash stay baseline.
The losing ID cannot be silently rekeyed/retried as a new quantity addition.

Layers/profiles: L1/L2/L3/L5; N1/N2/N4.
Sources: ACT Current authority and Original evidence and compatibility;
DOMAIN §§4.4/5.1–5.2; OPS §5; ACCEPT KIT-02/OWN-11;
QUALITY Q-RES-01/Q-RES-02.

### FAA-052 — bounded canonical activity bytes and structural envelope never supply trust

Variants: the explicit `codec_vectors` in fixtures.json. Run the assigned
public company-activity canonical/envelope behavior, without reading application
implementation or treating these syntax fixtures as authenticated native sources.

Expected: valid definition sets encode to the exact stored compact UTF-8 domain
bytes (one LF after `ukkera.company-activity-profile/v1`); canonical decode
returns the exact fields/set. Equivalent insertion orders encode identically;
mutating input/returned activity collections changes neither the constructed
record's bytes nor equality/hash. Canonical empty array/revision 0 are retained
literally, not absent/default. Every specified malformed/noncanonical/oversize
vector refuses without repair. A canonical dummy signed envelope can decode
structurally but cannot authenticate, apply a branch profile, grant authority or
produce any order/reservation/issue/task/payment/cash effect. Original valid
SKU/recipe records keep their own bytes/domain and are not decoded as activity.

Layers/profiles: L1 bounded codec/immutability checks; L2/L3 native authentication
and no-authority consequence separately required; N4/N7 for bad inputs.
Sources: PUBLICATION Required observable behavior and Additive v1 public wire
contract; ACT Current authority; INITIAL Observable contract;
DOMAIN §10; QUALITY Q-SEC-07.

## Bounded initial guarded empty-draft profile

These cases use ACT **Initial guarded empty-draft integration**. That public
subsection supplies exact bounded discriminators/result codes, distinct from
unspecified broader FOOD errors. Its new source denial specializes Z for fresh
guarded Draft in earlier families. Older recorded formats are never rewritten.

### FAA-053 — guarded empty draft keeps FOOD v2 and unchanged success

Variants: S-R/RESTAURANT and S-C/CAFE × K-MISSING/K-SUPPORTED (4 variants).
Use current client intent form version 2 staging `ACTIVITY_PROTECTED` under
FOOD stock command v2, `request` equal to the
existing explicit empty-draft payload (fixed order ID, exact activity and valid
service details), current FOOD Draft permission and **no employee activity
activation grant**. Stage/normalize then execute through the protected Master.

Expected: normalized request remains FOOD v2 with the explicit new discriminator
and exact existing empty payload, without recursive request/capability certificate.
Success code is exactly `food.order.draft_created`, the fixed requested order
belongs to its authenticated owner, and effects are D0 with K-MISSING or
D0_SUPPORTED with actual K-SUPPORTED. Merely source-enabled does not assert
kitchen support. No quotation,
reservation, issue, task, payment/cash or new activation grant. Initial applied
source and complete original evidence are retained with this original.

Layers/profiles: L1 staging/codec; required L2/L3/L4; N1/N2/N4/N5.
Sources: ACT Initial guarded empty-draft integration, Current authority and
Drafts and kitchen capability; OWNER-KITCHEN; DOMAIN §§4.4/5.1–5.2;
QUALITY Q-DB-03/Q-SEC-06.

### FAA-054 — new request's payload is the existing empty draft, not a wrapper

Variants: the six explicit `guarded_empty_draft.invalid_payload_vectors`, plus
`valid_RESTAURANT_payload`/`valid_CAFE_payload` (8 variants). Exercise bounded
staging/normalization/codec with the existing payload's exact order/activity/
service tuple and FOOD version 2. No business invocation on malformed inputs.

Expected: valid payload retains the tuple literally under one `request` field
and `ACTIVITY_PROTECTED` discriminator; old CREATE_DRAFT normalization remains
separately readable. Missing request/order, recursive ACTIVITY_PROTECTED,
nested CREATE_DRAFT wrapper, substituted caller capability certificate or
invalid FOOD alias cannot become a valid empty-draft request and never yields
`food.order.draft_created` or side effects. Do not rekey an old canonical body
by inserting the new wrapper/proof. Exact unnamed malformed-input code is not
invented.

Layers/profiles: L1 bounded staging/codec, L2/L3 rejection consequences;
N4/N7. Sources: ACT Initial guarded empty-draft integration;
DOMAIN §§5.1/10; QUALITY Q-SEC-07/Q-RES-13.

### FAA-055 — exact guarded source deferral is nonrecording after current admission

Variants: the five explicit `guarded_empty_draft.current_source_deferral_vectors`
(5 variants). The new FOOD v2 ACTIVITY_PROTECTED request is syntactically valid;
current employee/session/device/FOOD Draft authorization and recovery-resource
admission succeed. Initial source is absent, applied empty, other-only,
CAFE-only for RESTAURANT, or untrusted; no disable/replacement is performed.

Expected: exactly `CURRENT_SOURCE_UNAVAILABLE`, **nonrecording**, with Z and
no durable order/result/original-operation reservation from this deferral. The
submitted original ID/body remains the client's recovery identity; a missing
result is not a permanent absence certificate. No current employee activation
grant is demanded and no accepting source/history proof is fabricated. Corrupt
storage/uncertain cleanup remains its existing failure behavior, tested separately.

Layers/profiles: L1 finite source table; required L2/L3 and L5 interruption;
N1/N2/N4/N5/N7. Sources: ACT Initial guarded empty-draft integration and
Current authority; DOMAIN §§5.2–5.3; QUALITY Q-DB-03/Q-RES-02.

### FAA-056 — old CREATE_DRAFT recovers originals; fresh old ingress is deferred

Variants: `recorded_old_CREATE_DRAFT_current_source_available`/
`recorded_old_CREATE_DRAFT_current_source_unavailable`/
`fresh_old_CREATE_DRAFT_valid_current_source`/
`fresh_old_CREATE_DRAFT_missing_current_source` (4 variants). Use genuine
supported old v2 original bytes/digest/result/proof, current explicit recovery
permission and the fixed legacy identity; fresh legacy identity is distinct.

Expected: old shapes normalize for protected history/recovery, returning their
exact original `food.order.draft_created` result/order/actor/bytes without new
proof, rekey, re-execution or any repeated draft/stock/task/money effects. Missing
today's source alone does not prevent this recovery. Fresh old ingress is
deferred/nonrecording and creates no draft or bypass even with a valid current
source; no `food.order.draft_created`. Missing/untrusted-source deferral uses the
published `CURRENT_SOURCE_UNAVAILABLE`; otherwise-valid-source legacy ingress
has an exact deferred/no-effect oracle but its code remains GAP-FOOD-WIRE-1.
No missing historical fixture is replaced by a designer-invented old format.

Layers/profiles: L1 old staging/normalization; required L2/L3/L5;
N1/N2/N4/N5. Sources: ACT Initial guarded empty-draft integration and Original
evidence and compatibility; DOMAIN §§5.1–5.3/10;
ACCEPT REL-04/REL-08; QUALITY Q-RES-02/Q-RES-13.

### FAA-057 — new original verification consumes captured activity proof and full earlier activation

Variants: `complete_captured_native_original`/`missing_applied_activity_row`/
`missing_publication_row`/`missing_native_claims`/
`missing_complete_earlier_activation_original`/
`mismatched_publication_or_branch_claim` (6 variants). Commit a new guarded
draft, then verify using its genuine native-selected captured original, not
today's prepared/current source. Preserve complete original activation identity
70000000-0000-4000-8000-000000000001 and branch/company/source revisions.

Expected: complete evidence verifies the exact new draft's authentic P-R7,
applied revision 1/company revision 7 and original actor/operation; each missing
or inconsistent proof variant cannot verify successfully or repair itself using
today's source, a fabricated prior view, a partial activation or trust fallback.
No rewritten source/activation/order or stock/money/task effects. This new
profile's proof requirement is not retroactively applied to old CREATE_DRAFT.

Layers/profiles: L1 content/claim binding, required L2/L3/L5 native history;
N1/N2/N4/N5/N7. Sources: ACT Initial guarded empty-draft integration and
Original evidence and compatibility; INITIAL Observable contract;
DOMAIN §§7/10; QUALITY Q-DB-02/Q-DB-03/Q-RES-02.

### FAA-058 — guarded source check does not replace current employee/resource authorization

Variants: `admitted_without_employee`/`revoked_session`/`revoked_device`/
`FOOD_Draft_permission_missing` × source available/unavailable (8 variants);
separately `revocation_before_guarded_commit`/
`guarded_commit_before_revocation` (2 variants). Use actual current Master
authorization/resource admission and the new v2 shape. No Draft actor has an
activity activation grant; an authentic applied profile is not such a grant.

Expected: invalid current authority never passes to an accepted source/draft
commit; Z, no success/source disclosure/new employee grant. Named source
deferral cannot stand in for failed authorization/resource admission. If
revocation commits first, guarded draft has Z; if draft commits first, exactly
one `food.order.draft_created`/D0 with complete original source/actor survives,
and later fresh work is denied. Original disclosure after read revocation is
not inferred. Actual cancellation/storage/cleanup failure retains its own
truthful recovery boundary, not fabricated CURRENT_SOURCE_UNAVAILABLE success.

Layers/profiles: L1 finite authority table; required L2/L3/L5;
N1/N2/N4/N5/N7. Sources: ACT Initial guarded empty-draft integration and
Current authority; ARCH §7; DOMAIN §5.2;
QUALITY Q-SEC-06/Q-DB-03/Q-RES-01.

### FAA-059 — public form version selects staging, never source/capability presence

Variants: current form v2/legacy form v1 × exact RESTAURANT/CAFE ×
matching current source present/absent × client capability flag true/false
(16 variants). Stage the same fixed empty-draft order/activity/service tuple;
this is the saved public client intent form version, distinct from FOOD command
v2. Do not execute malformed or unsupported input as a fallback.

Expected: form v2 always stages exactly ACTIVITY_PROTECTED with the existing
nonrecursive payload in `request`; form v1 always stages its unchanged
CREATE_DRAFT original bytes. Both remain FOOD stock command v2 and canonical
representations remain readable. Neither native source availability nor a client
capability flag silently chooses/replaces the saved form version/discriminator.
Staging alone has zero branch order, source-activation, stock/task or money
effects. Fresh execution is governed separately by FAA-053/055/056.

Layers/profiles: L1 concrete staging/codec and L4 saved-intent observation;
N1/N2/N3/N7. Sources: ACT Initial guarded empty-draft integration;
DOMAIN §§4.2/5.1/10; ACCEPT REL-08/UX-06; QUALITY Q-RES-13.

### FAA-060 — both original form versions restore and recover without silent upgrade

Variants: saved form v1 CREATE_DRAFT/form v2 ACTIVITY_PROTECTED ×
`lost_reply_retry`/`process_restart_restore`/`current_source_unavailable`
(6 variants). Preserve genuine original canonical client/command/result
representations and IDs. Current application defaults to form v2; the active
caller retains explicit original-recovery permission.

Expected: restoring/retrying form v1 keeps exactly version 1, CREATE_DRAFT
bytes and its original identity; form v2 keeps exactly version 2,
ACTIVITY_PROTECTED/nonrecursive request bytes and identity. Both old/new
canonical originals decode and read unchanged. A committed original returns
its exact original `food.order.draft_created` result once, never a fresh order,
new wrapper/rekey or changed actor/source proof. An uncommitted restored intent
does not infer success: form v1 fresh execution stays deferred, form v2 missing
source gives nonrecording CURRENT_SOURCE_UNAVAILABLE. Today's source absence
does not prevent recovery of a committed original solely on that basis.

Layers/profiles: L1 saved-intent/codec, required L2/L3/L4/L5;
N1/N2/N3/N4/N5. Sources: ACT Initial guarded empty-draft integration and
Original evidence and compatibility; DOMAIN §§4.2/5.1–5.3/10;
ACCEPT REL-04/REL-08/UX-06; QUALITY Q-RES-02/Q-RES-13.

### FAA-061 — committed envelope and immutable typed success are distinct, validated meanings

Variants: `CR-VALID-SUCCESS` plus the nine explicitly named malformed/inconsistent
success-detail vectors in `client_result_validation.vectors` (10 variants).
The saved client intent/order/operation is fixed; the independent client detail
fixture has known recorded revision 7 and exactly empty portions. Real Master
variants compare its actual recorded revision, never assume an initial number.

Expected: common recorded envelope code is exactly `committed`, and typed FOOD
business result is exactly `food.order.draft_created`. A complete matching
success may offer the intended follow-up using the exact saved order and actual
recorded revision, with empty portions, when its other prerequisites are valid.
Confusing either code with the other, wrong/missing saved order, wrong/missing
recorded revision, nonempty/missing portions or malformed details cannot offer
follow-up, replay or a new operation. No Add/Send/collection is implicitly
authorized by envelope completion alone; no new business side effects.

Layers/profiles: L1 concrete client-detail validation; required L2/L3/L4
original/result integration; N1/N2/N4/N5. Sources: ACT Initial guarded
empty-draft integration; DOMAIN §§5.2–5.3; COMPANY §8;
ACCEPT REL-04/UX-06; QUALITY Q-RES-02.

### FAA-062 — recorded rejection or inconsistent details never authorize follow-up/new work

Variants: `CR-RECORDED-REJECTION-MATCH`/
`CR-RECORDED-REJECTION-MISMATCH` × saved form v1/v2 (4 variants). Use the
genuine original's supported rejection code r; a malformed mismatch uses a
different r2. Do not invent new FOOD rejection policy/codes or mislabel the
nonrecording CURRENT_SOURCE_UNAVAILABLE deferral as a recorded rejection.

Expected: a genuine recorded rejection preserves matching envelope/business
codes and has no follow-up. Inconsistent/malformed rejection details have no
follow-up and never justify automatic replay, fresh operation or silent form
upgrade/rekey. Original client form version, canonical bytes and operation
identity remain unchanged; permitted protected original lookup is distinct from
creating new business work. No order/quote/reservation/issue/task/payment/cash
effects from handling either result.

Layers/profiles: L1 client detail/original identity checks; required L2/L3/L4
and L5 restored original; N1/N2/N4/N5. Sources: ACT Initial guarded empty-draft
integration and Original evidence and compatibility; DOMAIN §§5.2–5.3/10;
ACCEPT REL-08/UX-06; QUALITY Q-RES-02/Q-RES-13.
