# Local DISPLAY cases

Specification kitchen-local-display-v1, 1.0.0-candidate.
**REVIEW_READY, NOT_FROZEN; every case NOT_RUN.** Tested revision, environment,
observed outcome and execution evidence are unset.

Source keys, scope and qualifications are in [README.md](README.md).
Exact synthetic observations are in [fixtures.json](fixtures.json).
Native binding gaps are in [bindings.md](bindings.md).

## Shared fixture and observation contract

Each variant starts from an independently reset synthetic production cut.
Default: active exclusive Master; authentic branch-applied profile enabling the
actual stored activity; admitted device; enabled employee; current valid session;
exact operation permission/ownership/revision; valid original quote and all
configuration prerequisites; sufficient current recovery/recording resources.
The two portions P1/P2 each require 1 bread and 150 g meat and cost 15000 EGP minor.
No tax, discount, service/delivery charge, tip or external real payment is present.

ACTIVITY × CHANNEL × RECIPE means every RESTAURANT/CAFE ×
DINE_IN/TAKEAWAY/DELIVERY × SINGLE_DISPLAY/TWO_DISPLAY combination. Service
details and routes remain the exact stored values. Client advisory values cannot
replace them. Support fixtures require actual Master-owned production execution;
manifest flags do not manufacture a positive result.

Both Send, both BeginCollection and both SendReserved profiles must be separately
bound. Profile labels S1/S2, B1/B2 and R1/R2 below are test labels only. Start and
retained first-instruction authorization use their existing genuine native paths.
No new request discriminator, financial DTO, public endpoint or state encoding is
proposed.

For every action compare fresh authoritative observations of stored order and
revision, portions/quotes, physical/reserved/available ingredients, original
operations and source evidence, issues, logical tasks, task delivery/preparation
state, collection locks/attempts/custody/capacity, instruction boundary and cash.
Preserve literal native source, actor, original result and effect identities.
Security/audit and delivery-attempt metadata may be recorded; they cannot create
a business effect or stand in for a missing original.

Counts and stock cuts apply to the tested order and warehouse. Any unrelated
synthetic privacy sentinel records are separately scoped and stay unchanged.

For bound CURRENT_SOURCE_UNAVAILABLE, assert **nonrecording** refusal: zero
new recorded original or recorded rejection for the tested request, zero fresh
operation identity, reservation, issue, logical kitchen task, lock, attempt,
recording-capacity claim, first physical instruction or cash movement. The
complete input cut remains unchanged. For other failures, exact error/recording
disposition is UNBOUND; no successful business mutation, accepting fallback,
rekey, fabricated history or destruction of earlier evidence is allowed.

Successor revision arithmetic is UNBOUND. A successful recorded result must name
the actual stored revision and exact affected identities, verified by an
independent production read. Every retry keeps original actor, branch, operation
ID, saved form/version, canonical payload and semantic digest. Transport
incarnation/request IDs may change; they do not identify new business work.

## KLD-01 — Genuine positive Send

**Layers:** required L2/L3-local/L4; L5 variants. **Profiles:** S1, S2.
**Inputs:** UNSENT at revision 12, P1/P2 selected once; ACTIVITY × CHANNEL × RECIPE;
MATCHING_DISPLAY support. **Sources:** KEXEC Authority and exact work / Required
ingress / Verification limits; OPERATIONAL §6/§6.1; BLUEPRINT §4.4/§5.2;
FKEX-PI-03. **Scenarios:** KIT-01/KIT-02, STK-03, TAX-06.
**Gates:** Q-DB-03/Q-DB-04, Q-RES-02/Q-RES-09.

1. Establish genuine installed production execution for the actual stored
   activity/channel and **all** required DISPLAY station/service delivery routes.
   Capture its native current Master/source/lifetime evidence independently of
   the request. Configuration and a proposed job alone cannot satisfy this step.
2. Submit the genuine profile's selected unsent P1/P2 command using its fixed
   operation identity and exact expected revision.
3. Read the committed production cut and the assigned station DISPLAY views.

Expect one original committed Send effect set, P1/P2 issued once and one logical
task per required portion/station. SINGLE_DISPLAY: exactly T(P1,S1) and T(P2,S1).
TWO_DISPLAY: those two plus T(P1,S2) and T(P2,S2), exactly four tasks. No quantity
is multiplied by the number of stations. Issue quantity is exactly 2 bread/300 g;
physical and available stock are 8/1200, reserved 0/0. Payable/outstanding stay
30000, collected 0, drawer 100000. There is no collection lock, Start/attempt,
physical payment instruction or cash movement created by Send.

Each task has the correct literal native order/portion/station/route identity,
quoted preparation data and initial unstarted/queued business state. Observe real
delivery to the assigned production DISPLAY projection, not just an outbox count.
No task is started/ready merely because it was read. Durable issue/result/tasks
precede a success response; downstream delivery failure does not erase them.
An executor lacking the genuine ownership/source/lifetime or projection binding
records UNBOUND, never a positive send inferred from fixture flags.

KLD-01.SHORT: independently reset with valid matching execution but only 299 g
sellable meat and 10 bread; selected P1/P2 need 300 g. Reject the complete selected
batch atomically with permitted shortage detail (1 g meat), no success/partial
issue/reservation/task/money/instruction. Physical/available stock remains
10 bread/299 g, reserved 0. Exact error and rejection-recording disposition are
UNBOUND. Do not silently reduce the selection; a smaller later batch is a
separate explicit intent.

## KLD-02 — Narrow station projection and repeat reads

**Layers:** L2/L3-local/L4, L5 reconnect/revocation. **Inputs:** ISSUED_UNPAID
from KLD-01; station-assigned K1/S1 and, independently, K2/S2.
**Sources:** OPERATIONAL §2/§6; BLUEPRINT §4.4/§6; ARCHITECTURE §7–8/§16;
ACCEPTANCE OWN-07; STATION Presentation and discovery / Current authoritative
access / Refusals and observation limits; STATION-DECL Existing discovery
declarations / Task presentation and authority; FKEX-PI-03.
**Scenarios:** OWN-03/OWN-07, KIT-01/KIT-08.
**Gates:** Q-SEC-01/Q-SEC-04/Q-SEC-06, Q-RES-11.

| Variant and actions | Exact observable expectation |
| --- | --- |
| KLD-02.S1: sign in as admitted, permitted K1 assigned only S1; read its production station projection twice, refresh/reopen it and reconnect | Exactly the same two logical S1 task identities for P1/P2, current task revisions/states and required preparation data; no S2 task is disclosed. Physical 8/1200, reservation 0, issue quantities 2/300 and total task set 2 or 4 stay unchanged |
| KLD-02.S2: repeat independently as K2 assigned only S2 on TWO_DISPLAY | Exactly the two S2 tasks, preserving their original identities; no S1-only private projection. Same global stock/money/effect cuts |
| KLD-02.PAGE: use StationTasks(stationId, afterTaskId), replay its page/cursor and pull after a deliberately lost hint; independently use ConfiguredStations(after) | Task pages have at most 16 distinct ascending task IDs; station directory at most 20 distinct ascending station IDs. IDs are strictly after the cursor; continuation preserves selector/station and advances only the declared cursor; a present cursor equals the last returned ID. In the two-task fixture all selected-station tasks appear exactly once; no task loss or cross-station/branch data |
| KLD-02.PRIVATE: K1 tries another station/branch task ID and normal owner-check list/direct/subscription paths; also seed unrelated orders with distinct preparation/private financial/customer sentinel values | Only legitimately assigned preparation data is disclosed. Unassigned tasks and unrelated prices, customer and financial records are absent/denied on all exposed paths. No inherited cashier permission from device admission or task access |
| KLD-02.DIRECT: use Task(stationId, taskId) for each displayed assigned task; query a genuinely absent direct task independently | A present direct result selects exactly its matching task/station. Absent target is FOOD_TARGET_UNAVAILABLE; read denial/wrong scope is DENIED, not successful empty data. A valid empty StationTasks page remains separately possible |
| KLD-02.DIRECTORY: read ConfiguredStations and StationLabel, include inactive and PAPER labels, then separately deny catalog directory while retaining a valid exact S1 assignment/read grant | Directory labels retain station ID, English/Arabic names, active state, delivery mode and configuration storage revision. Directory success gives no task assignment/execution support. Directory denial does not revoke independently granted exact-station task access; explicit known-station revalidation after renewal/reconnect dispatches no work or result acknowledgment |

A successful read returns endpoint deliveryEvidence exactly
DURABLE_INTENT_NOT_PHYSICAL_ACK and establishes observable delivery to the
authorized DISPLAY projection only. It does not acknowledge physical preparation, start/ready,
printer receipt or an independent physical ACK. Read/refresh/navigation makes
zero new issue, reservation, task, payment, instruction or preparation transition.
Durable cursor/delivery metadata permitted by a genuine binding may advance;
it cannot be presented as start/ready evidence.

Use the declared directory read identity local.food.station-directory v1 and
task read identity sales.food.read v1. Endpoint selectors are
LocalFoodStationDirectoryQueryV1.Configured(after, limit=20) / Station(stationId)
and LocalFoodQueryV1.Station(stationId, afterTaskId, limit=16) /
Task(stationId, taskId); genuine adapter conversion remains a binding obligation.

UI task fields are exactly orderId, orderStorageRevision, portionId,
preparationDomainRevision, taskId, stationId, description, quantity, itemNote,
serviceReference, taskState, preparation and deliveryMode. Endpoint coordinate/
state names are orderRevision, portionRevision, taskStatus, preparationStatus
with declared deliveryEvidence. Preserve exact identity, sent quantity, synthetic
quoted description/note/service reference and actual state. No owner/cash/customer
contacts/prices/costs/recipe allocations/source signatures or fabricated structured
modifier/course/fire fields are included.

Each page retains its own actor/company/branch/branch revision/observation time.
A label and task reply are separate observations, not one stock/money snapshot.
ConfiguredStations uses CATALOG_READ/PERFORM with branch scope. StationLabel,
StationTasks and Task use KITCHEN_TASK/PERFORM with explicit exact matching
station targets; a targetless grant is insufficient. StationLabel's protection
coordinate is configuration storage revision (zero if absent); task reads use
station-index storage revision (zero if absent). These are not Order storage
generation or preparation-domain revision. Byte bounds, real conversion,
original-actor/canonical-body observer and native witnesses remain UNBOUND.

## KLD-03 — Two-station preparation state

**Layers:** L2/L3-local/L4/L5. **Inputs:** TWO_DISPLAY issued cut; four original
tasks queued/unstarted. **Sources:** OPERATIONAL §5/§6.2; BLUEPRINT §4.4;
STATION Whole-portion Start/Ready / Current authoritative access; STATION-DECL
Existing Start/Ready declarations / Recorded result and retry identity;
FKEX-PI-03. **Scenarios:** KIT-14/KIT-02, OWN-07.
**Gates:** Q-DB-03, Q-RES-01/Q-RES-02.

Use the existing FOOD_STATION_START / FOOD_STATION_READY actions from the KITCHEN
workspace, with current KITCHEN_TASK/PERFORM and an explicit matching station
assignment. The displayed exact task must map to its order/portion/station tuple.
The declared LocalFoodRequestV1.Station under sales.food.write v1 contains
orderId, expectedOrderRevision, portionId, expectedPortionRevision, stationId,
action START/READY, confirmationId=null and returnDisposition=null.
It contains **no taskId or numeric quantity**. It acts on the whole portion.
expectedOrderRevision is Order storage generation; expectedPortionRevision is
preparation-domain revision, never a task/index/portion-row storage revision.
Retained legacy and normalized-stock profiles remain distinct; a saved profile,
actor, ID and body do not change during retry or active-profile changes.

Use actual acknowledged Master transitions and fresh current coordinates:

| Stable step | Expected state after an independent protected read |
| --- | --- |
| KLD-03.A: start T(P1,S1) | P1 counts as started; T(P1,S2) and all P2 tasks remain unstarted/queued. P1 is not ready |
| KLD-03.B: mark T(P1,S1) ready | P1 still not ready while required S2 task remains queued; P2 unchanged |
| KLD-03.C: start then mark T(P1,S2) ready | Both required P1 tasks ready; P1 ready; P2 remains unstarted/not ready |
| KLD-03.D: start and mark T(P2,S1) ready, then start and mark T(P2,S2) ready | After first station P2 started/not ready; only after both required tasks are ready is P2 ready |
| KLD-03.E: replay each literal start/ready operation and duplicate its reply/read | Recover its original transition/result and actor; no new task/ingredient/payment effect or second independent transition |

At all steps physical/available stock 8/1200, reserved 0, original total issue
2/300, four original task identities, payable/outstanding 30000, collected 0,
drawer 100000. Starting one portion does not assert the other has started;
preparation/ready never asserts payment or customer fulfillment. An unassigned,
revoked or stale actor/state cannot mutate through a cached task screen.
START requires a QUEUED task and preparation QUEUED/PREPARING/CANCEL_PENDING;
the task becomes STARTED and preparation becomes PREPARING, preserving an
already existing CANCEL_PENDING. READY requires STARTED plus PREPARING; the task
becomes READY, and the portion remains PREPARING until all its captured required
tasks are READY. Successful business result codes are food.started and
food.station.ready. Neither creates a new delivery job or serves/picks up a
portion. Exact cross-layer conversions and native original-body/actor witnesses
remain UNBOUND. No cancellation, stock restoration,
refund or subsequent remake behavior is inferred from these start/ready results.

## KLD-04 — Prepayment and SendReserved

**Layers:** L2/L3-local/L4/L5. **Profiles:** each B1/B2 and each R1/R2, independently.
**Inputs:** UNSENT revision 12; ACTIVITY × CHANNEL × RECIPE; MATCHING_DISPLAY.
**Sources:** KEXEC Required ingress / Permitted drafts and recovery;
OPERATIONAL §6.1; BLUEPRINT §4.4/§5; FKEX-08/FKEX-PI-03.
**Scenarios:** KIT-15/KIT-12, STK-08, PAY-04, CASH-08.
**Gates:** Q-DB-03/Q-DB-06, Q-RES-02/Q-RES-09.

1. BeginCollection for the complete authoritative two-portion obligation using
   each native profile. Expect RESERVED_UNSENT: physical 10/1500; reserved 2/300;
   available 8/1200; both portions NOT_SENT, no issue/task; locked payable 30000.
2. Through genuine FOOD CASH Start and first-instruction authorization, record
   the synthetic actual cash fact: received 40000, change 10000, net 30000.
   One original Start/attempt and one initial physical instruction exist, with
   their original owner/cash-session/custody. No ingredient issue/task yet.
3. Retain/apply/finalize that fact through the genuine existing financial paths.
   Repeat original fact delivery and retry after loss of its response. Expect
   PAID_UNSENT: collected 30000, outstanding/refund due 0, recorded/physical
   drawer 130000 and exactly one net cash movement/finalization. Physical
   10/1500 and original reservations 2/300 persist; both portions NOT_SENT.
4. Submit each SendReserved profile once against the exact current paid-unsent
   order, selected P1/P2 and literal original reservations/allocations.

Expect ISSUED_PAID: physical/available 8/1200, reserved 0, one set of issue
effects totaling 2/300 and exactly 2 SINGLE_DISPLAY or 4 TWO_DISPLAY tasks.
Convert the original allocations; do not reserve a second time or consume
another sale's reservation. Payment remains collected 30000/drawer 130000 with
one original cash source/movement. No new Start, attempt, recording-capacity
claim, first instruction or payment is created by SendReserved.

Native stage identities, intermediate cash posting points and live/archive
lock/attempt row cardinalities are UNBOUND. Literal original financial identities
and paid-unsent allocations must remain verifiable. Unknown payment outcome
keeps its reservations/custody/evidence; no timeout release or second collection.

## KLD-05 — Duplicate, lost-response and restart schedules

**Layers:** L2/L3-local/L4/L5. **Inputs:** separate KLD-01 and KLD-04 positive
histories; every S1/S2/R1/R2 profile. **Sources:** BLUEPRINT §5.1–5.3/§8/§10;
ARCHITECTURE §16/§18.5; KEXEC Authority and exact work / Permitted drafts and
recovery; FKEX-02.INVALID/07/FKEX-PI-02/03.
**Scenarios:** KIT-02/KIT-08, REL-03/REL-04/REL-08, OWN-02.
**Gates:** Q-DB-02/Q-DB-03/Q-DB-04, Q-RES-02/Q-RES-04/Q-RES-09/Q-RES-13.

| Schedule | Required result |
| --- | --- |
| KLD-05.DUP: deliver the same original command twice concurrently at first admission | Exactly one original result/effect set; both responses recover that result; same issue/task IDs and exact ISSUED_UNPAID or ISSUED_PAID cut |
| KLD-05.BEFORE: fail at each meaningful precommit write/admission boundary | No conclusive successful response and no partial business cut. Either no committed effects or one durably committed recoverable original according to the actual commit boundary; never partial stock/tasks/result |
| KLD-05.AFTER: kill Master after durable commit before response; restart its still-active role; recover/retry the original | Literal committed result/actor/source, exact original revisions/IDs, physical 8/1200, reserved 0, issue 2/300, 2 or 4 tasks; no second deduction/ticket/payment |
| KLD-05.DISPLAY: lose a delivery hint/read reply or disconnect DISPLAY after commit; restore its authorized projection | Original issue/tasks remain durable; task delivery is pending/unknown until actually observed, then the exact same logical task IDs. Never create another independent preparation instruction to hide uncertainty |
| KLD-05.SOURCE-LOSS: after a committed positive Send, end current DISPLAY support and change current catalog price to 20000 without altering the original; restart and recover as a currently permitted original reader | Original 15000-per-portion quote/payable 30000, exact result/source/effect identities; no current-source reproof, rekey, requote, task dispatch as a new Send or new money instruction |
| KLD-05.CONFLICT: same operation ID with changed portion/payload or originating actor | No adoption of the original and no new business effects. Exact conflict/access error and recording disposition UNBOUND; preserve the original |
| KLD-05.INVALID-DELIVERY: retain a genuine malformed/inconsistent older task's original delivery evidence; independently include a fresh valid current task | Explicit integrity failure, never ordinary unavailable/empty-task success. Preserve business cuts and original task/operation/delivery identity/evidence; the fresh valid task cannot authorize rewriting the older original intent. Native invalid specimen, error and witness binding remain UNBOUND |

The precommit variant cannot manufacture an unknown cash outcome into failure:
any already occurred physical money fact survives for controlled recovery.
Use saved barriers at genuine commit/delivery boundaries. A repeat-read event or
transport ACK is not independent preparation start. Supported protocol/schema
upgrade keeps canonical originals readable and their semantic identity unchanged.
Full backup/handover restore is a separate qualification, not completed here.

## KLD-06 — Exact scope and ended/nonmatching execution lifetime

**Layers:** L2/L3-local/L4/L5. **Inputs:** UNSENT, RESERVED_UNSENT,
MIXED_UNRESERVED, RETAINED_START and MIXED_RETAINED_START; all applicable profiles.
**Sources:** KEXEC Authority and exact work / Required ingress;
ACTIVITY Current authority; FKEX-03–06/FKEX-PI-03.
**Scenarios:** KIT-01/KIT-15, STK-03/STK-08, PAY-04.
**Gates:** Q-DB-03, Q-RES-01/Q-RES-02/Q-RES-09.

Keep current authorization/resource admission valid and the authentic applied
profile enabling the stored activity. All quotation prerequisites/configured
stations/routes remain valid. Independently construct each real support variant:

| Variant | Actual support does not cover |
| --- | --- |
| KLD-06.NONE | No installed matching DISPLAY execution, despite active recipe/station configuration and client supported flag |
| KLD-06.ACTIVITY | Stored CAFE with RESTAURANT-only support, and reverse; caller claims the supported activity without changing the stored order |
| KLD-06.CHANNEL | Each stored channel with genuine support restricted to a different channel; correct activity/stations remain present |
| KLD-06.STATION | TWO_DISPLAY work with only S1 covered, then independently only S2; the full configured recipe still requires both |
| KLD-06.ROUTE | All stations covered but the stored service delivery route not covered, or a required station delivery route mismatches |
| KLD-06.OWNER | Genuine support belongs to a different native owner/source than this active Master's exact execution ownership |
| KLD-06.ENDED | The real previously matching execution lifetime has ended; Master is otherwise active and currently permitted; old UI/source/capability retained |
| KLD-06.NONMATCHING | Genuine retained source evidence describes a different actual execution lifetime; no accepting historical/current-source substitution |

OWNER/ENDED/NONMATCHING require genuine native lifecycle/source observations and
controlled ownership/lifecycle actions, not injected booleans or fabricated
certificates. If the production fixture cannot provide them, report UNBOUND.
Malformed retained evidence is an explicit evidence failure, not NONE.

Run every support variant at each applicable ingress:

| Ingress | Exact tested work and unchanged refusal cut |
| --- | --- |
| S1 and S2 | UNSENT revision 12, selected unsent P1/P2; physical 10/1500, reserved 0, no issues/tasks |
| R1 and R2 | RESERVED_UNSENT revision 16, complete selected reserved-unsent P1/P2; physical 10/1500, reserved 2/300, same allocations/lock |
| B1 and B2 | UNSENT revision 12 and independently MIXED_UNRESERVED revision 15; **every** authoritative unsent portion, including P2 when UI shows/selects only already-issued P1 |
| Fresh FOOD CASH Start | RESERVED_UNSENT revision 16 and original locked payable 30000, before new attempt/capacity |
| Retained Start first-instruction authorization | RETAINED_START or MIXED_RETAINED_START revision 21, exact committed Start/attempt/custody, no initial instruction yet |

After valid current authorization/resource admission, every listed fresh
unsent-work ingress returns nonrecording CURRENT_SOURCE_UNAVAILABLE and the
shared zero-new-effects assertion. UNSENT remains 10/1500 reserved 0;
RESERVED_UNSENT/RETAINED_START remain 10/1500 reserved 2/300;
MIXED_UNRESERVED remains 9/1350 reserved 0 with P1's original issue/task;
MIXED_RETAINED_START remains 9/1350 reserved 1/150 with P1's original issue/task.
All keep payable/outstanding 30000, collected 0 and drawer 100000.
Mixed unsent P2 cannot hide behind an issued/supported/selected P1.

Repeat the identical original after lost response and fresh process: still no
new recorded original/rejection/effects. For retained Start, first recover the
literal Start result; its original/attempt/custody stay intact while **fresh
first instruction** is refused. No new identity, alternative financial DTO,
payment, cancellation, release, refund or reassignment bypass is allowed.

## KLD-07 — Original ownership and lifecycle independence

**Layers:** L2/L3-local/L4/L5; physical lifecycle separate.
**Sources:** KEXEC Authority and exact work / Permitted drafts and recovery;
BLUEPRINT §1/§5/§8; ARCHITECTURE §7–8/§18.1/18.5/18.7; FKEX-PI-03.
**Scenarios:** REL-01/REL-04/REL-06/REL-07, OWN-02.
**Gates:** Q-DB-05, Q-SEC-09, Q-RES-02/Q-RES-04/Q-RES-07/Q-RES-09.

| Variant and action | Required observation |
| --- | --- |
| KLD-07.UI: with actual production DISPLAY support owned by the active Master service, leave the cashier screen or log out the cashier UI | Master runtime/active assignment remains independent of that human session. Already committed issue/tasks remain durable. Old human/session grants cannot authorize new Send or read private data. After separate valid local authentication, genuine still-matching installed support can serve valid current owner work |
| KLD-07.RESTART: unplanned same-Master restart, no explicit intentional stop or retirement | Recover only its still-active durable role after native recovery/exclusive ownership checks; preserve epoch/original results/task identities. Positive new execution requires actual current matching DISPLAY support, not the old client flag or vanished runtime lifetime |
| KLD-07.ENDED: explicitly end only the genuine installed DISPLAY execution lifetime while leaving valid active Master authority | Fresh unsent ingress follows KLD-06.ENDED. Permitted original lookup still returns the recorded Send/Start, without issuing, redispatching a new logical task or instructing another payment |
| KLD-07.STOPPED: persist a legitimate intentional Master stop; restart/reopen | Do not undo intentional stop or admit new mutations. Preserve original tasks/results/custody; exact unavailable/authority error UNBOUND. This is Master authority failure, not evidence of kitchen-only CURRENT_SOURCE_UNAVAILABLE |
| KLD-07.RETIRED: use an already legitimately retired native old Master and its genuine old support evidence | Retired writer cannot authorize fresh writes or automatically reclaim its old role. Old support/source cannot authorize a current different owner/lifetime. Historical read/reconciliation follows its permitted original route, not blind replay |

Current matching support and exact retained original proof are separate
observations. The executor must show actual source/lifetime selection; copying
today's configuration into a historical view is insufficient. Missing/untrusted
fresh sources cannot authorize new work. Structurally inconsistent retained
evidence fails explicitly without rewrite/reset, and cannot be treated as absence.

Full replacement/restore authorization and branch disable/draining policy remain
separate qualifications/owner questions. A one-client partition, missed heartbeat,
discovery, a copied database or account login never creates Master authority.

## KLD-08 — Current authority and resources with stale grants

**Layers:** L2/L3-local/L4/L5. **Sources:** KEXEC Authority and exact work;
ACTIVITY Current authority; ARCHITECTURE §7–8; BLUEPRINT §5.2–5.4;
FKEX-02. **Scenarios:** OWN-01/OWN-03/OWN-07, REL-03, CFG-05.
**Gates:** Q-SEC-01/Q-SEC-04/Q-SEC-06/Q-SEC-07, Q-RES-01.

Independently retain old UI/capability grants and then locally revoke the exact
operation permission, session, device or employee; repeat for a wrong owner,
branch or unassigned kitchen actor. Submit direct genuine Send/SendReserved,
BeginCollection, Start, first instruction, task read and task transition as
applicable. Run with genuinely available and independently unavailable execution.

The Master independently enforces current authority at the protected operation
cut. No fresh successful business effect, initial instruction or unauthorized
data is allowed. Authorization failure precedes a kitchen-only unavailable
admission. Station read denial/wrong scope is DENIED; lost/stale session or
actor/scope/device custody mismatch is SESSION_ENDED under STATION. Other native
command denial/recording disposition and cross-layer conversion remain UNBOUND. Existing
committed originals and physical evidence remain unchanged for a permitted
recovery route.

KLD-08.STALE: submit Send with expected revision 11 against UNSENT revision 12.
KLD-08.INPUT: where exposed by the genuine native profile, submit zero/negative
or excess selected quantity, malformed/missing unit/ID, oversized input or
inconsistent retained original evidence. No successful or partial mutation,
accepting fallback or rekey is allowed. Exact native input schema, limits,
error/recording disposition and precedence relative to kitchen availability
remain UNBOUND; malformed evidence is not ordinary source absence.

Repeat with valid current authority but inadmissible required recovery/recording
resources for Start/first instruction: no fresh attempt, capacity claim or
instruction; resource failure precedes kitchen-only refusal. Invalid retained
source evidence stays explicit failure, not ordinary current absence.

For current authority activation racing first submission, use saved before/after
protected cuts: one valid serial result. A valid commit before local revocation
remains original and attributed; admission after activation cannot create fresh
work. Revoke station read rights: Master reads/subscriptions deny or redact;
refresh/navigation/account switch retire old private observations. No hidden
whole-order projection is delivered to keep the ticket screen alive.

## KLD-09 — Client lifetime and no hidden submit/payment

**Layers:** L2/L3-local/L4/L5. **Inputs:** UNSENT, RETAINED_START,
ISSUED_UNPAID; OWNER-KITCHEN unavailable branch variant.
**Sources:** KEXEC Current own-check diagnostic read / Permitted drafts and
recovery; STATION Presentation and discovery / Current authoritative access /
Refusals and observation limits; OWNER-KITCHEN; ARCHITECTURE §8/§16; FKEX-01/06/07/PI-04.
**Scenarios:** OWN-02/OWN-03, KIT-02/KIT-15, REL-03.
**Gates:** Q-NAV-03/Q-NAV-06, Q-SEC-04, Q-UX-01/Q-UX-02/Q-UX-04/Q-UX-05.

| Variant and actions | Required result |
| --- | --- |
| KLD-09.PASSIVE: read/render result, station task or order, refresh, Back/forward, resize/rotate/recreate, reopen saved check | No new Send/SendReserved/collection/Start/instruction. Zero new issue/task/money effects and no operation-ID/form/payload/digest change; authoritative original identities and unpaid/paid/preparation dimensions remain accurate |
| KLD-09.BLOCKED: execution unavailable but exact activity/current Draft/Add permission and quotation prerequisites valid | Authorized blocked unpaid empty Draft and quoted Add remain reachable; saving alone creates no reservation, issue, task or cash. Explain blocked sending in English/Arabic. Known-unavailable fresh Send/BeginCollection is suppressed; fresh staging rechecks protected current observation and Master remains authoritative |
| KLD-09.DIAGNOSTIC: use only the assigned advertised own-check diagnostic contract, then fail that advertised read or remove its observation | Where present, exact orderId/orderStorageRevision/whole-order unsent count agree with the protected food detail/page cut. UNAVAILABLE is blocked fresh unsent work; UNKNOWN, absent observation or legacy-only server is unknown. NO_UNSENT_WORK is not support for later additions. Failed advertised read cannot fall back to legacy/cached capability. No invented positive status/schema |
| KLD-09.USER: A logs out while an original/read/response is pending; B signs in on same device; deliver late A response/events | No A private projection/tokens/grants shown or used by B. Protected unresolved A intent/evidence retains A actor and exact original identity; B cannot resend it as new work or acquire A ownership/cash custody |
| KLD-09.PARTITION: one client disconnects with pending intent while Master serves another | No cached finalization/issue or alternative writer. Preserve the original identity/evidence; reconnect with current identity/session and recover original before any fresh action |
| KLD-09.DOUBLE: simultaneous touch/key repeat/double tap on an actually authorized action | One staged original logical intent and one original issue/payment outcome; no hidden second submission under another ID |

The diagnostic contract specifies no positive AVAILABLE state; genuine positive
support must not be inferred from a read label, configured activity or client
badge. Exact new task UI layout/copy and full diagnostic integration bindings are
UNBOUND. Rendering a retained Start never dispatches its initial instruction;
that boundary is separately authorized under current KEXEC checks.

## KLD-10 — Original money/issued obligations after support loss

**Layers:** L2/L3-local/L4/L5. **Inputs:** separately ISSUED_UNPAID and
CASH_OCCURRED_UNAPPLIED, both from genuine earlier matching DISPLAY support.
**Sources:** KEXEC Required ingress / Permitted drafts and recovery;
BLUEPRINT §4.4/§4.7/§5/§8; OPERATIONAL §6.1; FKEX-08/FKEX-PI-03.
**Scenarios:** KIT-12/KIT-15, STK-08, PAY-03/PAY-04, CASH-03/CASH-08.
**Gates:** Q-DB-03/Q-DB-06, Q-RES-02/Q-RES-09.

KLD-10.ISSUED: all P1/P2 are already issued, with their original 2 or 4 DISPLAY
tasks. Current kitchen support becomes unavailable; current financial authority
and resources remain valid. Begin/record/apply/finalize the genuine existing
collection for payable 30000, synthetic received 40000/change 10000.
Do not turn a new-unsent-execution check into blanket refusal of issued obligations.
ISSUED_PAID must remain physical 8/1200, reserved 0, original issue 2/300,
same tasks, collected 30000, outstanding/refund due 0, drawer 130000 and exactly
one net 30000 cash movement/finalization. Payment/finalization issues nothing again.

KLD-10.OCCURRED: before support loss, genuine Start/instruction authorized an
actual synthetic cash occurrence against unsent locked work. Physical drawer
130000; recorded drawer before application 100000; reserved 2/300, physical
ingredients 10/1500; original attempt/custody/fact unresolved. Independently
exercise existing supported retention, permitted resolution/import after restart,
application and paid finalization with identical duplicate fact delivery/import.
New kitchen availability alone cannot discard/refuse an already occurred fact
or authorize another collection. After valid application PAID_UNSENT remains
10/1500 reserved 2/300, no issues/tasks, drawer 130000, collected 30000 and one
net cash source/movement/finalization. Fresh SendReserved remains separately
guarded by KLD-06 until genuine support exists.

Fail current financial authorization/resources independently: no unauthorized
application, but preserve actual cash/evidence, original custody/lock/reservations
and identity for explicit permitted recovery. Exact native money-fact APIs,
intermediate posting points and access policy beyond that route are UNBOUND.
There is no inferred refund, timeout release, reassignment, reissued payment
instruction or fictional rollback.
