# FOOD kitchen-execution cases

Specification `1.0.0-candidate` — **READY FOR FREEZE**; every entry **NOT_RUN**.
Tested revision, environment, observed outcome and evidence: unset.
Source keys and UNBOUND details are defined in [README](README.md).
Fixture IDs and exact native-independent cuts are in [fixtures](fixtures.json).

## Common execution contract

Each variant starts independently from its specified synthetic cut. The real
active Master has admitted device/session/employee/permission, valid ownership,
exact expected revision and applicable recovery/physical-recording resources unless
that variant deliberately changes one. Its authentic branch-applied profile
enables the stored exact FOOD activity. Quoted recipes have valid current catalog,
warehouse, station and delivery-route prerequisites. Execution is unavailable even
though this configuration is present. No client flag changes that observation.

Use the protected same-device adapter and the admitted client RPC separately.
Before and after an action, compare fresh production durable reads of order,
stock/reservations, original operations, preparation jobs, locks, attempts,
physical-instruction/recording-resource evidence and cash as applicable. Observe
the instruction boundary itself; absence of a cash posting alone is insufficient.
Security/refusal diagnostics may exist. They do not authorize a business effect.

For bound `CURRENT_SOURCE_UNAVAILABLE`, assert no recorded original or committed
rejection for that request, no new operation identity and no business/resource
change. Retry retains identical actor, form version, payload and digest. Do not
interpret this response or a lost reply as authorization for another charge/send.

Profiles in this document mean each of the separate profiles named by KEXEC.
Their exact native wire mapping is UNBOUND until the executor supplies the genuine
public binding. No new discriminator or financial DTO is proposed here.

## FKEX-01 — Blocked empty Draft and quoted Add remain permitted

**Status:** NOT_RUN. **Layer:** L1 plus required L2/L3; L4 follow-up.
**Fixtures:** EMPTY, UNSENT, THREE_UNSENT; AUTHORIZED_UNAVAILABLE.
**Sources:** OWNER-KITCHEN; KEXEC Permitted drafts and recovery; ACTIVITY Drafts and
kitchen capability / Initial guarded empty-draft integration; ADD Observable
behavior / Additive public representation / Public payload fields; OPERATIONAL
§§5–6.1; ARCHITECTURE §13.
**Original mapping:** KIT-01/KIT-15 stock-timing prerequisites; TAX-06 channel
selection; OWN-03. **Gates:** Q-DB-03, Q-SEC-06, Q-RES-02.

Run for stored RESTAURANT and CAFE, each with the fixture's complete DINE_IN,
TAKEAWAY and DELIVERY service data. No route-less quote is assumed.

| Variant and exact action | Exact observable expectation |
| --- | --- |
| `FKEX-01.D`: submit current empty Draft form2 `ACTIVITY_PROTECTED` with the fixture order, actual activity and service details | Common recorded envelope `committed`, typed result `food.order.draft_created`, exact saved order/owner/activity/service and actual recorded revision; empty portions; payable 0; unpaid, no quotation/preparation work; EMPTY stock/cash cut |
| `FKEX-01.A0`: on an empty supported unpaid order at revision `12`, submit current Add form2 `ACTIVITY_PROTECTED_ADD` using `add_to_empty` | Envelope `committed`, typed `food.order.added`; exact order and actual recorded revision; added IDs P1 then P2; two NOT_SENT portions, null issue IDs; authoritative payable 30000 minor; UNSENT stock/cash cut |
| `FKEX-01.A1`: on one existing NOT_SENT burger at revision `12`, submit `add_to_nonempty` for P2 then P3 | Same result semantics; prior P1 and its quote unchanged; added IDs P2 then P3; all three NOT_SENT/null issue; payable 45000 minor; THREE_UNSENT stock/cash cut |

Saving alone creates zero reservations, issues, kitchen jobs, collection locks,
attempts, physical instructions or cash movements. Empty/Add staging, advisory
preview and rendering a retained result dispatch no operation. A stored result's
revision must equal an independent authoritative read; renderer input alone is
insufficient. An inconsistent envelope/business code or foreign/missing result
details offers neither follow-up nor a new operation. Exact revisions after
success and optional blocked-state UI details remain UNBOUND.

## FKEX-02 — Authority/resource failures and invalid evidence are not kitchen absence

**Status:** NOT_RUN. **Layer:** L1 plus required L2/L3; L5 activation race.
**Fixtures:** UNSENT, RESERVED_UNSENT; AUTHORIZED_UNAVAILABLE and explicit variants.
**Sources:** KEXEC Authority and exact work; ACTIVITY Current authority; ADD
Observable behavior; BLUEPRINT §§5.2–5.4; ARCHITECTURE §7.
**Original mapping:** OWN-01/OWN-03; REL-03; CFG-05 current activated policy
obligation. **Gates:** Q-SEC-01/Q-SEC-06/Q-SEC-07, Q-DB-03, Q-RES-01.

Current kitchen execution is unavailable throughout. Each listed change is isolated.

| Variant / input change / action | Required outcome |
| --- | --- |
| `FKEX-02.AUTH`: revoke the relevant permission, session or device locally while a client retains its old grant; submit the same valid Send or CASH Start | Master authority failure before kitchen-only unavailable admission; no success/instruction/effect. Exact denial code is UNBOUND |
| `FKEX-02.RESOURCE`: retain valid current authority but make the required original recovery/recording resource inadmissible; submit valid CASH Start | Resource failure before the kitchen-only unavailable result; no new attempt/capacity/instruction. Exact resource error is UNBOUND |
| `FKEX-02.REVISION`: submit Send with expected order revision `11` against native revision `12`, or submit Add as the other owner | No successful mutation or accepting revision/ownership fallback; input order and every business cut unchanged. The exact error and its precedence relative to unavailable execution are UNBOUND |
| `FKEX-02.ACTIVITY`: for a fresh guarded Draft/Add, use respectively absent applied source, authentic applied empty activity set, authentic applied profile enabling only the other FOOD activity, or an untrusted/unapplied current source without retained corruption | After valid current authorization/resource admission: nonrecording `CURRENT_SOURCE_UNAVAILABLE`; no draft/add effects. Each seeded source observation remains distinct and unchanged |
| `FKEX-02.ACTUAL`: stored order is CAFE, applied profile enables RESTAURANT only, and client advisory state claims RESTAURANT; submit the unchanged quoted Add payload | Actual CAFE governs; nonrecording `CURRENT_SOURCE_UNAVAILABLE`; no reclassification, quote, stock or money change. Do not invent an activity field in Add |
| `FKEX-02.INVALID`: retain a native original/source with a verified structural or integrity inconsistency; request original recovery or fresh protected admission as applicable | Explicit evidence failure, never ordinary absence or accepting history fallback; no rewrite/reset/rekey or business effects. The exact invalid native specimen and error are UNBOUND |
| `FKEX-02.LEGACY`: with no matching original, submit each canonical legacy Create/Add shape; separately try the existing unsupported old FOOD financial payment DTO | No fresh legacy authority bypass and no supported alternate payment route. No order/portion/reservation/issue/attempt/instruction/cash effect; exact wire/error/recording disposition is UNBOUND |

An activation race must end in a valid serial result: a genuinely committed
authorized Draft/Add before revocation stays original and attributed, while a
request admitted after revocation cannot create fresh work. No broad original
disclosure or draining policy is inferred. Denial must preserve any earlier
committed results and unresolved physical evidence.

## FKEX-03 — Both Send and SendReserved profiles refuse complete unsent work

**Status:** NOT_RUN. **Layer:** L1 plus required L2/L3; L5 retry/restart.
**Fixtures:** UNSENT, RESERVED_UNSENT; AUTHORIZED_UNAVAILABLE.
**Sources:** KEXEC Authority and exact work / Required ingress; ACTIVITY Drafts and
kitchen capability; OPERATIONAL §6.1; BLUEPRINT §4.4.
**Original mapping:** KIT-01/KIT-02/KIT-15; STK-03.
**Gates:** Q-DB-03/Q-DB-04, Q-RES-02/Q-RES-09.

| Profile / action | Input and exact unchanged cut |
| --- | --- |
| `FKEX-03.S1`, `FKEX-03.S2`: each preparation Send profile | UNSENT, order revision `12`, complete selected unsent P1/P2; physical 10 bread/1500 g, reserved 0/0, available 10/1500; zero issues/jobs/collections |
| `FKEX-03.R1`, `FKEX-03.R2`: each SendReserved profile | RESERVED_UNSENT, revision `16`, complete selected reserved-unsent P1/P2 and original allocation/lock identities; physical 10/1500, reserved 2/300, available 8/1200; zero issues/jobs/collections |

Expect nonrecording `CURRENT_SOURCE_UNAVAILABLE`. The exact quote, stored portion
states, owner/activity/service, revision, reservation IDs and lock remain unchanged.
No partial deduction, extra reservation, proposed kitchen job, fresh recording
capacity, instruction or cash movement occurs. Authentic recipes, active configured
stations/routes and a client `supported` assertion are all present; none authorizes
execution. Repeat the identical ID/payload after a lost response and fresh process:
still no original/rejection/effect and no changed identity. Construct retained
reservation fixtures through a coherent native synthetic history; do not bypass
the tested guard merely to create a reservation.

## FKEX-04 — Both BeginCollection profiles inspect every unsent portion

**Status:** NOT_RUN. **Layer:** L1 plus required L2/L3; L4 subset view.
**Fixtures:** UNSENT, MIXED_UNRESERVED; AUTHORIZED_UNAVAILABLE.
**Sources:** KEXEC Required ingress; ACTIVITY Drafts and kitchen capability;
OPERATIONAL §§5–6.1; BLUEPRINT §4.4.
**Original mapping:** KIT-12/KIT-15; STK-03/STK-08; PAY-02.
**Gates:** Q-DB-03, Q-RES-01/Q-RES-09.

Run `FKEX-04.B1` and `FKEX-04.B2` through each BeginCollection profile from each cut.
Submit its valid unchanged canonical request for the authoritative order and locked
payable candidate 30000 minor. In the mixed application view select/show only
issued P1 before invoking the ordinary collection action; native request schemas
remain unchanged. Authoritative unsent P2 must still be considered.

| Cut | Exact refusal result and unchanged observations |
| --- | --- |
| UNSENT, revision `12`, both P1/P2 NOT_SENT | Nonrecording `CURRENT_SOURCE_UNAVAILABLE`; physical 10/1500, reserved 0/0, available 10/1500; no lock, reservation, attempt, capacity, instruction, collection or cash effect |
| MIXED_UNRESERVED, revision `15`, P1 issued and P2 NOT_SENT | Same unavailable result; physical 9/1350, reserved 0/0, available 9/1350; original P1 issue/task IDs and quantities unchanged; P2 remains unsent/null issue; no new lock/reservation/attempt/capacity/instruction/cash effect |

Do not issue P1 again, lock only the visible subset, reserve P2, change the payable
or assign a new operation to avoid the refusal. Genuine partial-route coverage
tests are additionally required by FKEX-PI-03 and remain UNBOUND without real
execution support.

## FKEX-05 — CASH Start refuses before creating an attempt or fresh capacity

**Status:** NOT_RUN. **Layer:** L1 plus required L2/L3; L5 resource boundary.
**Fixture:** RESERVED_UNSENT; AUTHORIZED_UNAVAILABLE.
**Sources:** KEXEC Required ingress / Authority and exact work; BLUEPRINT
§§4.4/4.7/5; OPERATIONAL §§6.1/9.
**Original mapping:** KIT-15; STK-08; PAY-04; CASH-08.
**Gates:** Q-DB-03/Q-DB-06, Q-RES-02/Q-RES-09.

At revision `16`, use the existing valid locked unsent collection L1, payable
30000 minor, owner/cash session and retained reservation identities. No attempt or
physical instruction yet exists. Current resources are sufficient and admitted.
Submit fresh FOOD CASH Start with the fixed case operation identity.

Expect nonrecording `CURRENT_SOURCE_UNAVAILABLE` before any new attempt or fresh
physical-recording capacity. Independent lifecycle evidence must show zero new
claims/instructions, not merely zero posted cash. Order/lock/payable remain at
30000 minor outstanding; physical stock 10/1500, reserved 2/300, available 8/1200;
cash collection 0 and recorded/physical drawer 100000. Repeat the same identity
after response loss/restart: no new attempt, capacity, instruction or original.
No cancellation, automatic refund, reservation release or alternate payment DTO
is authorized by this refusal.

## FKEX-06 — Retained Start recovers, but cannot gain its first instruction

**Status:** NOT_RUN. **Layer:** L1 plus required L2/L3; L4 retained result; L5 restart.
**Fixtures:** RETAINED_START, MIXED_RETAINED_START; AUTHORIZED_UNAVAILABLE.
**Sources:** KEXEC Required ingress / Permitted drafts and recovery; ACTIVITY
Original evidence and compatibility; BLUEPRINT §§5.1–5.3/8/10.
**Original mapping:** PAY-04; STK-08; OWN-02; REL-04/REL-08.
**Gates:** Q-RES-02/Q-RES-09/Q-RES-13, Q-SEC-04.

The synthetic native history has exactly one committed CASH Start, one original
attempt and its original unresolved recording/custody evidence. No initial
physical instruction was authorized or dispatched. Kitchen support is now
unavailable. Restart, authenticate under permitted original-recovery authority,
and recover/retry that exact Start using its unchanged actor, ID, payload/digest
and form version. Rendering the recovered result must not dispatch work.

The recovered result is the literal committed Start original, not a new unavailable
rejection or rekeyed Start. Next request its initial physical-instruction
authorization through the actual retained-Start lifecycle. After successful
current authorization/resource admission, expect nonrecording
`CURRENT_SOURCE_UNAVAILABLE` and zero first/fresh instruction.

The original remains exactly one original/attempt with the same identities,
revision, custody and retained evidence; there is no new capacity claim or
fictional rollback. RETAINED_START keeps physical 10/1500, reserved 2/300,
available 8/1200. MIXED_RETAINED_START keeps physical 9/1350, reserved 1/150,
available 8/1200 and P1's original issue effects/task. Both keep outstanding 30000,
collected 0, drawer 100000. Unsent P2 is not ignored because P1 was already issued.
Start/instruction native result shapes are UNBOUND; literal-original equality and
the unavailable first-instruction outcome are bound.

## FKEX-07 — Matching originals recover without reproof, requote or re-execution

**Status:** NOT_RUN. **Layer:** L2/L3 plus L5 restart/compatibility.
**Fixtures:** ORIGINALS; CURRENT_SOURCE_UNAVAILABLE_FOR_FRESH_WORK.
**Sources:** KEXEC Permitted drafts and recovery; ACTIVITY Original evidence and
compatibility; ADD Additive public representation; BLUEPRINT §§5.1–5.3/8/10.
**Original mapping:** KIT-02; PAY-04; REL-04/REL-08; OWN-02.
**Gates:** Q-RES-02/Q-RES-09/Q-RES-13, Q-DB-02, Q-SEC-09.

Independently run each original row: guarded Draft form2; guarded Add form2;
canonical legacy Draft form1; canonical legacy Add form1; preparation Send;
BeginCollection; CASH Start. Each seed is a coherent native retained original,
with exact original actor/ID/version/payload/digest/result/source lineage. Old
formats have only their actual historical evidence; no new activity proof is
created for them. Genuine positive original Send history remains UNBOUND until a
production execution fixture can provide it.

After the original reply is lost, restart and make the current activity/execution
source unavailable for fresh work without changing the retained original. Catalog
unit price is now 20000 minor, whereas the original Add price was 15000 each.
With current authorized result-recovery access, submit/lookup the identical
canonical original. Expect the exact native recorded envelope/typed result,
original identities/revision, source bytes and original quote. Draft/Add original
result revision is `17`; original two-portion Add total stays 30000, not 40000.

No current-source proof, form upgrade, digest change, rekey, fresh quotation,
reservation, issue, task, instruction or money effect occurs. Draft/Add stock/cash
remain UNSENT/EMPTY as seeded; Send remains ISSUED; BeginCollection remains
RESERVED_UNSENT; Start remains RETAINED_START. Recover again and assert the same
set of original effects. Same ID with changed payload/actor cannot recover or
create another original; exact conflict/denial code is UNBOUND. Fresh legacy
admission remains prohibited as FKEX-02 specifies. Broader disclosure after read
revocation remains UNBOUND.

## FKEX-08 — Already occurred cash facts survive support loss and apply once

**Status:** NOT_RUN. **Layer:** required L2/L3 plus L5 native evidence/restart;
L4 financial recovery.
**Fixtures:** CASH_OCCURRED_UNAPPLIED, PAID_UNSENT, ISSUED_UNPAID, ISSUED_PAID.
**Sources:** KEXEC Permitted drafts and recovery / Required ingress;
BLUEPRINT §§4.4/4.6–4.7/5/8; OPERATIONAL §§6.1/8/9;
ARCHITECTURE §§11–13; QUALITY §§2/10.
**Original mapping:** KIT-12/KIT-15; PAY-03/PAY-04; STK-08; CASH-03/CASH-08;
REL-04/REL-08. **Gates:** Q-DB-03/Q-DB-04/Q-DB-06, Q-RES-02/Q-RES-09/Q-RES-13.

`FKEX-08.UNSENT`: the prior genuine Start/instruction was authorized while support
existed. Cash actually occurred: received 40000, change 10000, net 30000 minor for
the locked 30000 check. Physical drawer is now 130000; pre-application recorded
drawer is 100000. Original attempt/evidence/custody are unresolved; two unsent
portions still reserve 2 bread/300 g. Support becomes unavailable before application.

Exercise each actual supported money-fact boundary with independent reset/cuts:
original retention, authorized resolution, compatible native evidence import after
restart, application and paid finalization. Repeat original fact delivery/import
and recover after lost response. Deliver the original fact twice and, in the native
import variant, import its identical evidence twice; the net effect remains one.
Native schemas/APIs and intermediate posting
points are UNBOUND; none of these actions may be denied solely for new kitchen
availability, discard/rewrite the occurred fact or instruct another collection.

After valid application/finalization expect exactly one net cash source/movement
30000, total collected 30000, outstanding 0, recorded and physical drawer 130000,
refund due 0 and one paid finalization. Exact original received/change evidence,
actor, cash session, attempt and money-source identity remain unchanged. The
PAID_UNSENT cut remains physical 10/1500, reserved 2/300, available 8/1200,
NOT_SENT/null issues and zero kitchen tasks. Payment did not issue ingredients.
While an outcome is unresolved, its lock/reservations/evidence persist; no timeout
release, automatic refund, reassignment or fiction that cash never occurred.

`FKEX-08.ISSUED`: from ISSUED_UNPAID, all P1/P2 are already issued and there is no
unsent obligation. With current authorized supported financial resources, begin
collection/CASH Start, record the same actual 40000 received/10000 change, apply
and finalize while kitchen support is unavailable. An unsent-execution gate must
not become a blanket refusal of existing issued obligations. ISSUED_PAID is
physical 8/1200, reserved 0/0, available 8/1200; the same original issue IDs and two
task IDs remain; collected 30000, drawer 130000, no second ingredient deduction or
money movement.
This positive financial route requires its genuine native binding; it does not
claim new kitchen support.

For both variants, deliberately fail current authorization or required resources
at retention/application: no fresh unauthorized financial application; original
fact, unresolved custody, existing locks/reservations and physical cash stay
preserved for an explicit permitted recovery route. Exact failure code and access
policy beyond that route are UNBOUND. Kitchen support never substitutes for this
authority and never authorizes a refund or evidence discard.

## FKEX-PI-01 — Production ingress and durable no-effects families

**Status:** NOT_RUN. **Binding:** UNBOUND until exact production ingress/native
fixture adapters are identified. **Layers:** L2/L3; meaningful L1 supplements.
**Sources:** KEXEC Verification limits; OWNER-LOCAL; QUALITY §§2–5/7/9–10.
**Mapping/gates:** all FKEX-01–08 mappings; Q-DB-03/Q-DB-04/Q-DB-06,
Q-SEC-01/Q-SEC-02/Q-SEC-06, Q-RES-02.

Wire each of both Send, SendReserved and BeginCollection profiles, fresh Start and
retained first-instruction authorization separately through the real Master,
production persistence and both protected same-device/admitted RPC adapters. Use
fresh native reads after restart for every exact cut. Exercise direct requests
with stale UI grants and claimed support, rather than only disabled buttons.
Unavailable-source rejection must leave no new original, reservation/issue/job,
lock/attempt, fresh recording-capacity claim, instruction or cash effect at every
applicable ingress. Fake repositories/providers, codec tests or standalone guards
cannot satisfy this family.

## FKEX-PI-02 — Retry, activation, crash and native money recovery families

**Status:** NOT_RUN. **Binding:** UNBOUND. **Layers:** L2/L3/L5.
**Sources:** BLUEPRINT §§5/8/10; QUALITY §§5/7/9–10; OWNER-LOCAL.
**Original mapping:** REL-03/REL-04/REL-08/REL-09/REL-10; OWN-02; STK-08; PAY-04.
**Gates:** Q-DB-02/Q-DB-03/Q-DB-04/Q-DB-06/Q-DB-08/Q-DB-09,
Q-SEC-04/Q-SEC-06/Q-SEC-09, Q-RES-01/Q-RES-02/Q-RES-04/Q-RES-08/Q-RES-09/Q-RES-13.

Use saved schedules at current authorization/activation, resource admission,
business commit, response loss and physical-evidence retention/application. Test
duplicate concurrent same-ID requests, changed-payload conflicts, Master/client
restart, one-client partition, supported schema upgrade and coherent local backup
restore. Recover literal originals and unresolved cash evidence before fresh work.
Apply FKEX-01–08 conservation assertions at each cut, with no duplicate issue,
money, custody or instruction. A missing/corrupt/incomplete copy must disclose its
gap and preserve usable originals; no synthetic original or destructive reset.
Central-only recovery is deferred; local coherent-copy obligations remain required.

## FKEX-PI-03 — Genuine positive kitchen support, scope and lifecycle families

**Status:** NOT_RUN. **Binding:** UNBOUND; positive support needs actual production
ownership and matching lifetime/source evidence. **Layers:** L2/L3/L4/L5; L6
printer/KDS qualification separately.
**Sources:** KEXEC Authority and exact work / Verification limits; OPERATIONAL
§6.1; BLUEPRINT §4.4; ACCEPTANCE Kitchen; QUALITY §§2–5/10/14.
**Original mapping:** KIT-01/KIT-02/KIT-08/KIT-12/KIT-14/KIT-15; STK-03.
**Gates:** Q-DB-03/Q-DB-04, Q-RES-01/Q-RES-02/Q-RES-09/Q-RES-11, Q-UX-07.

With genuine support for the exact stored activity, channel and every required
route, send P1/P2: physical 8 bread/1200 g, reserved 0, one set of original issue
effects and two durable tasks for the single-station recipe. Lost reply/restart/retry uses
the same issue/task identities with no second deduction. Printer disconnection or
lost response after commit does not undo the issue; delivery/reprint uncertainty
is explicit and creates no new independent preparation instruction. A genuine
two-station recipe gives four tasks for two portions, still only 2 bread/300 g
issued; any required task start makes its portion started and ready requires all
its tasks. No cancellation/restoration policy is newly specified here.

Prepay P1/P2 with genuine support: reserve 2/300 while physical stays 10/1500,
apply the 30000 cash fact once, retain paid-unsent reservations, then SendReserved
converts those same allocations into one set of issue effects: physical 8/1200, reserved 0,
drawer 130000 and no repeated payment/ingredient effect. Finalization of already
issued portions preserves their prior issue identities and quantities.

With genuine support restricted to the wrong activity, wrong channel, only one of
the required routes, or a nonmatching/ended execution ownership lifetime, fresh
unsent admission returns nonrecording `CURRENT_SOURCE_UNAVAILABLE` at the required
ingresses. For mixed checks, the remaining unsent portion cannot hide behind an
issued/selected supported subset. A real owner/lifetime mismatch must be supplied;
a configured station or injected `available=true` flag cannot execute this family.
No branch disable/draining or owner refund policy is inferred from support loss.

## FKEX-PI-04 — Local application, platform and owner-visible families

**Status:** NOT_RUN. **Binding:** UNBOUND. **Layers:** L3/L4/L5; L6 separately.
**Sources:** OWNER-LOCAL; OWNER-KITCHEN; ACTIVITY Verification; ADD Verification
boundary; QUALITY §§4.2–4.3/11–12/14.
**Original mapping:** REL-01/REL-03/REL-04/REL-07/REL-08; OWN-02/OWN-03;
KIT-01/KIT-12/KIT-15; PAY-04.
**Gates:** Q-SEC-02/Q-SEC-04/Q-SEC-06, Q-NAV-03/Q-NAV-06/Q-NAV-07,
Q-UX-01/Q-UX-02/Q-UX-03/Q-UX-04/Q-UX-05/Q-UX-07.

Run N2 offline/no-standby first, then healthy applicable local networking, N3
client partition, N4 duplicate/lost-response and N5 restart/OS-lifecycle variants.
No disconnected client claims a fresh Master commit; stable private pending intent
and financial evidence are retained. Reconnect with current admission and recover
the original before another action. Arabic/English, owner-private order access,
activity/channel, quoted portion notes and explicit unpaid/NOT_SENT/unknown state
must survive Back, double taps, logout/account switch and recreation without
retagging or replay. Exact new blocked-state UI layout/copy remains UNBOUND.

Cover Windows, macOS, Android, iPhone and iPad in their required Master/client roles
and actual production SQLite drivers. Mobile active-app/lock/background/force-stop
truthfulness and real-device recovery remain required; simulator evidence does
not qualify a physical iPhone/iPad or peripherals. Use required critical role pairs
and justified pairwise expansion under QUALITY §4.3. Physical printer/KDS/cash-drawer
and owner hands-on outcomes remain separately unverified until actually run.
