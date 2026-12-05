# Frozen cases — food-quotation-kitchen-observation/v1

All cases start `NOT RUN`. `UNBOUND` in FQKO-023 is a requirements gap, not a test
result. Fixture availability and platform execution gaps must be recorded separately.

## Sources and bounded traceability

Source aliases refer to the exact relative paths and hashes in `source-manifest.json`.

| Alias | Required source sections |
| --- | --- |
| OBS | `LOCAL-FOOD-QUOTATION-KITCHEN-OBSERVATION.md`, “Nonempty unsent work” and “Unchanged boundaries” |
| KITCHEN | `LOCAL-FOOD-KITCHEN-EXECUTION.md`, “Authority and exact work”, “Current own-check diagnostic read”, “Permitted drafts and recovery”, “Verification limits” |
| ACTIVITY | `LOCAL-FOOD-ACTIVITY-AUTHORITY.md`, “Current authority”, “Drafts and kitchen capability”, “Original evidence and compatibility”, “Explicitly unresolved policy” |
| ADD | `LOCAL-FOOD-ROUTE-FREE-ADD.md`, “Compatibility and admission”, “Authentic capture and durable representation”, “Original ownership and reads”, “Later physical ingress” |
| PREP | `FOOD-QUOTATION-ROUTING-PREPARATION.md`, “Read-only current preparation”, “Pure original-fact projection” |
| LOAD | `FOOD-ORIGINAL-QUOTATION-LOADERS.md`, “Immutable batch origin”, “Current and literal-original closure”, “Verification limits” |
| OWNER | `requirements/OWNER-DIRECTIVE.md`, “Test-design separation (mandatory)” |
| DRAFT | `requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md`, owner decision and authorization qualifications |
| OPS | original `POS_OPERATIONAL_SPECIFICATION.md` §§2, 3, 5, 6 and 11 |
| SCENARIOS | original `POS_ACCEPTANCE_SCENARIOS.md`, scenario IDs cited below |
| GATES | original `POS_TEST_AND_QUALITY_PLAN.md` §§3–5, 7, 9–12, Q-gate IDs cited below |

These cases supplement the cited scenarios; they do not claim complete coverage of
any scenario, Feature or all 141 original scenarios.

## Shared exact oracles

**CUT(F, n, status).** Submit `sales.food.check-kitchen.read` v1 using the existing
ORDER selector with F's exact order ID. The result's `food` is the unchanged legacy
FOOD result. The legacy order identity and current storage revision equal the
independently captured durable fixture cut. `kitchen.orderId` and
`kitchen.orderStorageRevision` equal those same exact values;
`kitchen.unsentPortionCount` is exactly n, within 0–32; `kitchen.status` is exactly
the specified status. A portion containing two servings counts as one portion.
All visible page members belong to F's exact current order and original memberships.
The count covers the entire current order, not its displayed page or merely its
quoted subset. It is at least the number of visible unsent portion records.

The fixture's revision aliases are captured from successful setup results and
cross-checked against durable storage **before** the read under test. They are not
copied from that read to create its expected value. This specification invents no
new field in the legacy FOOD schema and assumes no undocumented page sort order.

**CLOSURE(F).** Before outer acceptance, close each actual sidecar-backed PRICE_BATCH
once within the existing cumulative request budget. Require every ordered member,
literal saved sidecar exactly once, authentic signed original, exact producer/profile,
same-loan original/native ownership, and full source/write/claim/resource complement,
including members outside the page. Routed members retain their literal current
body and complete historical snapshot; their original sidecars are not fabricated.
Only completed exact joins can be cached during the existing owner/lifetime. A
queued, partial, failed, previously expired or projected proof cannot supply a result.
Legacy routed-origin batches keep their genuine profile and existing rules.

**PASSIVE(F).** Compare the pre-request and post-request durable business census
from fresh production storage observations. Exact FOOD envelope bytes, order and
preparation revisions, immutable quotations/PRICE_BATCH economics, original operation
IDs/digests/actors/results, claims/resources, stock quantities/allocations/reservations/
issues, tasks/jobs/intents, collection locks/attempts/physical instructions, cash,
sales, audit and outbox entries are unchanged. There are zero read-caused writes
to these stores, new operation identities, reservations, issues, jobs, collections,
attempts, instructions or money movements. Existing effects in nonempty-history
fixtures are preserved rather than reset to zero. The observation releases no
recipe/signature/warehouse/stock internals through the own-check FOOD projection.

**FAIL(F).** Return no usable protected FOOD/kitchen cut and no success. Preserve
PASSIVE(F). Integrity, I/O, authorization, cancellation and lifetime failures are
not converted into ordinary `UNAVAILABLE`, a legacy fallback, repaired evidence,
an inferred historical profile or a partially accepted page. Exact transport error
codes beyond those explicitly supplied by the public contracts are not invented.

**UNKNOWN PRESENTATION.** A literal `UNKNOWN`, absent optional `kitchen`, or a server
with only the legacy read means unknown capability. No response, configuration,
projection or read result is exposed as `AVAILABLE`, a permission or a delivery
promise. Pending original operations and financial evidence retain their identity.

## Execution layers and variants

Every bound observation/closure case requires L2 production persistence and L3 real
admitted Master RPC, plus the protected local adapter for a one-device branch.
Client assertions require L4. Fault/race cases also require L5. These are required
layers, not claimed executions. Run healthy provisioned-local and N1/N2 WAN-offline
variants; no central service is executed or replaced for these local cases.

Use every production SQLite driver and `ALL-MASTER`/`ALL-CLIENT` platform obligations
from GATES §4.3. Apply N3/N4 to transport cases, N5 to cancellation/restart/storage
cases, N6 to ended-Master ownership, N7 to activated permission/source changes and
N8 to installed peripheral-lifecycle variants. Physical iPhone/iPad and native
peripheral outcomes remain unverified until actually run. Use barriers at exposed
source/lifecycle/transport boundaries, not sleeps or an invented internal algorithm.

## FQKO-001 — genuine ready route-free quotations

**Fixture/actions:** Q10, READY. Admit the owner and request the diagnostic with
`limit=1`, then `limit=8`, against the unchanged fixture cut.

**Expected:** CUT(Q10, 10, UNKNOWN), CLOSURE(Q10), PASSIVE(Q10) for each request.
The ten portion records contain twelve servings; original batches are 99,000 and
42,000 minor EGP, totaling 141,000. All ten stored portions remain quoted,
NOT_SENT/revision0, with no reservation/issue/tasks. Routing is prepared for their
exact saved originals without substituting routed storage. UNKNOWN PRESENTATION
applies despite genuine matching installation.

**Mapping:** OBS “Nonempty unsent work”; ADD “Original ownership and reads”; PREP
“Read-only current preparation”; LOAD “Current and literal-original closure”; OPS
§§3/5/6; KIT-01/KIT-15; Q-DB-07, Q-SEC-02, Q-SEC-08. **Layers:** L2/L3/L4.

## FQKO-002 — absent kitchen support after authentic closure

**Fixture/actions:** Q10, NO_KITCHEN. Activity, current authorization, quotation
binding and current routing remain valid. Request with `limit=1` and `limit=8`.

**Expected:** CUT(Q10, 10, UNAVAILABLE), CLOSURE(Q10), PASSIVE(Q10). The diagnosis is
not a payment outcome; neither configured stations nor the recipe produce an
execution grant. The original totals and all NOT_SENT states remain unchanged.

**Mapping:** OBS “Nonempty unsent work”; KITCHEN “Current own-check diagnostic read”;
DRAFT; ACTIVITY “Drafts and kitchen capability”; KIT-01/KIT-15; Q-SEC-02/Q-DB-07.
**Layers:** L2/L3/L4.

## FQKO-003 — exact combined support and channel matrix

**Fixture/actions:** Reset Q10 for each `unavailableSupportVariants` entry. Keep
complete authentic original closure and current ownership. Request `limit=1`.
Also run the genuine-covered DISPLAY, PAPER and DELIVERY comparison variants when
their actual production installations can be provisioned. A fake adapter is not
a fixture for those comparisons.

**Expected:** Every unavailable entry gives CUT(Q10, 10, UNAVAILABLE), CLOSURE and
PASSIVE. The covered comparison gives UNKNOWN with the same identity/count, never
AVAILABLE. Missing the second required route, wrong activity/channel, PAPER or
DELIVERY support is not rescued by the first DISPLAY station. Installed PAPER
support with an offline printer is not deemed absent solely for lacking a current
print acknowledgment. Missing authentic evidence is tested as failure in FQKO-010,
not repackaged as this ordinary-support-absence fixture.

**Mapping:** OBS “Nonempty unsent work”; KITCHEN “Authority and exact work”; PREP
“Read-only current preparation”; ACTIVITY “Current authority”; KIT-08/KIT-14/KIT-15;
Q-SEC-02/Q-DB-07. **Layers:** L2/L3; L4 for status presentation; N7/N8.

## FQKO-004 — maximum whole-order count and bounded pages

**Fixture/actions:** Q32, READY. Read with no cursor at limits 1 and 8. For each of
the exact 32 member IDs, repeat at those limits using that member as
`afterPortionId`, wherever the existing selector accepts the page. Do not infer
sort order from the fixture's ID names.

**Expected:** Every successful page gives CUT(Q32, 32, UNKNOWN), CLOSURE(Q32),
PASSIVE(Q32), including an empty trailing page if emitted by the unchanged selector.
Returned pages contain at most the requested limit and only actual members, with
no repeated member within a page. The four actual batches and all 32 sidecars close
even when no quoted portion is visible. Total is exactly 352,000 minor EGP; stock
remains 100 bread/15,000 g meat and there are no physical or money effects. The
existing cumulative budget is respected; no prefix is accepted if closure fails.

**Mapping:** OBS; ADD “Original ownership and reads”; LOAD “Current and literal-original
closure”; OPS §11; KIT-01; Q-DB-07/Q-SEC-07. **Layers:** L2/L3.

## FQKO-005 — issued and quoted members share one current cut

**Fixture/actions:** MIXED10, READY. Portions P02–P05 were genuinely issued; the
other six remain quoted and NOT_SENT. Read at limits 1 and 8. Repeat with support
absent for the current unsent work.

**Expected:** Ready gives CUT(MIXED10, 6, UNKNOWN); absent unsent support gives
UNAVAILABLE with count6. The six unsent portion records represent eight servings.
CLOSURE covers all ten original sidecars and routed members' actual historical
snapshots. PASSIVE preserves the four-servings issue (bread96/meat14,400 g), eight
existing station tasks and original economics. Issued work is not counted as
unsent and is not reissued, cancelled or refunded by either read.

**Mapping:** OBS “Nonempty unsent work”/“Unchanged boundaries”; ADD “Later physical
ingress”; LOAD “Current and literal-original closure”; KIT-01/KIT-12/KIT-15;
Q-DB-02/Q-RES-09. **Layers:** L2/L3.

## FQKO-006 — whole combined unsent work and immutable batch origins

**Fixture/actions:** (a) HYBRID10: eight genuine legacy routed-origin NOT_SENT
members plus the two genuine current quoted-origin members. Make only the current
quoted members' applicable routes executable, leaving a required pinned route of
the routed unsent members unsupported; then repeat with complete support.
(b) ALL_ROUTED10: all ten members now have genuine routed bodies but originate
from the two quoted Add batches; six remain reserved/NOT_SENT.

**Expected:** (a) incomplete combined support gives CUT(HYBRID10, 10, UNAVAILABLE);
complete support gives UNKNOWN. Exactly the second batch has sidecar-backed custody;
the old batch is not retrofitted. (b) gives CUT(ALL_ROUTED10, 6, UNKNOWN) with READY,
and count6/UNAVAILABLE if required support is absent. Both original quoted batches
remain QUOTED_ADD and close their ten literal sidecars despite no current quoted
body. All cases satisfy CLOSURE/PASSIVE; ALL_ROUTED10 preserves available bread88/
meat13,200 g, reserved bread8/meat1,200 g, issued bread4/meat600 g, existing tasks
and unpaid collection lock. No release or reclassification follows from the read.

**Mapping:** OBS “Nonempty unsent work”; LOAD “Immutable batch origin”/“Current and
literal-original closure”; ADD “Original ownership and reads”/“Later physical ingress”;
KIT-01/KIT-12/KIT-15/REL-08; Q-DB-02/Q-RES-09. **Layers:** L2/L3.

## FQKO-007 — zero unsent in a nonempty check

**Fixture/actions:** Reset ALL_ISSUED10 and ALL_CANCELLED10 separately. Read each
under READY and NO_KITCHEN, with limits 1 and 8.

**Expected:** CUT(F, 0, NO_UNSENT_WORK), CLOSURE(F), PASSIVE(F). The check contains
ten historical portion records; this is not the empty-draft ambiguity. No capability
for later additions is asserted. ALL_ISSUED10 retains bread88/meat13,200 g and its
twelve-servings issue; ALL_CANCELLED10 retains bread100/meat15,000 g and its original
quotation economics. There is no fictional rollback/refund or new physical work.

**Mapping:** KITCHEN “Current own-check diagnostic read”; OBS “Unchanged boundaries”;
ADD “Original ownership and reads”; KIT-09/KIT-12/UX-06; Q-DB-02/Q-RES-09.
**Layers:** L2/L3/L4.

## FQKO-008 — unpaid pre-send cancellation retires unsent membership

**Fixture/actions:** CANCEL_ONE10: P01's two servings were genuinely cancelled
before send while unpaid. Read with READY and with NO_KITCHEN, then repeat.

**Expected:** CUT(CANCEL_ONE10, 9, UNKNOWN) or count9/UNAVAILABLE respectively.
Use the exact post-cancellation storage revision, not the old Q10 revision. The
remaining nine unsent portions contain ten servings. P01's literal quotation and
original 22,000-minor line economics remain intact, as do both original batches.
Do not invent a current payable-total rule for cancellation. CLOSURE/PASSIVE holds;
bread100/meat15,000 g, zero reservation/issue/task/cash deltas, no restoration of
ingredients that were never issued.

**Mapping:** ADD “Original ownership and reads”; OBS “Unchanged boundaries”; OPS
§§5/6/7; KIT-03/KIT-09/UX-06; Q-DB-02/Q-RES-09. **Layers:** L2/L3.

## FQKO-009 — current price changes cannot replace original economics

**Fixture/actions:** Q10, READY. After the two committed batches, activate a new
effective unit price of 17,000 minor EGP without replacing the still-applicable
original recipe/output/ingredient facts. Read at limits 1 and 8.

**Expected:** CUT(Q10, 10, UNKNOWN), CLOSURE/PASSIVE. P01 stays 2×11,000=22,000;
P09 stays 2×14,000=28,000; batches stay 99,000/42,000 and total141,000. Current
routing preparation does not look up replacement pricing/cursor/publications to
alter old facts. No quotation, price batch or stored portion is rewritten.

**Mapping:** ADD “Authentic capture and durable representation”; PREP “Read-only
current preparation”; OPS §3; KIT-09; Q-DB-02. **Layers:** L2/L3.

## FQKO-010 — a hidden member cannot escape original closure

**Fixture/actions:** Establish a valid Q10 `limit=1` page. H is P10 unless it was
visible, otherwise P09, so H is certainly outside that page. Reset for every
`originalClosureFaults` entry affecting H or its batch/native original. Where a
routed historical fault is specified, use ALL_ROUTED10 and the same hidden-member
rule. Request that same diagnostic page under READY and NO_KITCHEN.

**Expected:** FAIL(F) for every entry under both installation states. No partial
page or ordinary unavailable diagnosis conceals missing/corrupt quotation, batch,
signed original, native observation/census or historical snapshot. A malformed
QUOTED_ADD producer never becomes legacy merely because its current member is
routed or a lookup was unobserved. Support absence does not excuse source closure.

**Mapping:** LOAD “Immutable batch origin”/“Current and literal-original closure”;
ADD “Original ownership and reads”; OBS “Nonempty unsent work”; OWN-03/REL-10;
Q-DB-02/Q-DB-06/Q-SEC-07. **Layers:** L2/L3/L5; N5.

## FQKO-011 — routing integrity and runtime errors propagate

**Fixture/actions:** Q10 with authentic original closure and the installed binding
path. Reset for each `routingPreparationFaults` entry. Faults apply to the exact
current routing/source loan for a saved quotation, not a caller recipe value.

**Expected:** FAIL(Q10). A dangling claim, missing required immutable version,
corrupt original fact, I/O, cancellation or expired-loan failure is not the ordinary
missing-current-configuration `null` used in FQKO-003. No successful projected
routing, partial kitchen observation, storage binding or resource grant escapes.

**Mapping:** PREP “Read-only current preparation”; OBS “Nonempty unsent work”;
KITCHEN “Authority and exact work”; REL-10; Q-DB-06/Q-RES-09.
**Layers:** L2/L3/L5; N5.

## FQKO-012 — mismatched observations and pages are unusable

**Fixture/actions:** Q10, READY, `limit=8`. Independently fault the delivered result
with another order ID, an observation revision different from the FOOD detail cut,
an out-of-range count (-1 or33), count0 beside a visible NOT_SENT member, or an
unrelated portion. Also attempt the unsupported positive status AVAILABLE.

**Expected:** The authoritative path must never emit any such result. If malformed
data reaches the client boundary, it cannot establish a usable capability/detail
cut or enable fresh action; no cached observation repairs it. Correct current
results use the exact fixture ID/revision/count. PASSIVE holds. The client is not
required to infer hidden whole-order corruption from an otherwise self-consistent
single page; the integration oracle still detects it against the fixture census.

**Mapping:** KITCHEN “Current own-check diagnostic read”; OBS; OPS §2; OWN-03;
Q-SEC-07/Q-SEC-08/Q-DB-07. **Layers:** L3/L4/L5; N4.

## FQKO-013 — existing selector bounds and scope remain strict

**Fixture/actions:** Q10, READY. Submit existing ORDER inputs at limits1 and8, then invalid
limits0 and9, noncanonical/malformed order ID, a non-ORDER selector, and malformed
optional `afterPortionId`. Valid cursors are only exact fixture portion identities.

**Expected:** Valid limit1/limit8 requests satisfy CUT(Q10, 10, UNKNOWN), CLOSURE and
PASSIVE. Invalid requests return no usable cut and have no
business effects. No expanded page, accepting ID normalization, caller capability,
recipe/routing/price or alternate command profile is introduced. Exact legacy cursor
ordering and cursor-not-member error codes are not specified by these assigned
contracts and are not guessed here.

**Mapping:** KITCHEN “Current own-check diagnostic read”; ADD “Compatibility and
admission”; OPS §11; OWN-01/OWN-03; Q-SEC-07/Q-DB-07. **Layers:** L3/L5.

## FQKO-014 — current owner, permission, session and device refusal

**Fixture/actions:** Q10, READY. Reset for each `authorityRefusals` entry. Keep the
old client page, grants and kitchen observation where the variant requests stale
state. Send the direct diagnostic RPC and same-device request after the authority
change is committed, using the exact Q10 ID.

**Expected:** FAIL(Q10); no protected order, portion, commercial or kitchen data is
released. A cached grant, missed ACK, authenticated unrelated owner or branch token
does not substitute for current own-check permission. Client private observations
retire on known permission/session loss. A manager/kitchen role alone supplies no
ordinary own-check override. Pending originals are preserved, not newly disclosed
through this fresh read. Broader nonmonetary original-result disclosure is not decided.

**Mapping:** ACTIVITY “Current authority”; KITCHEN “Current own-check diagnostic read”;
OPS §2; OWN-01/OWN-02/OWN-03/OWN-07; Q-SEC-01/Q-SEC-03/Q-SEC-04/Q-SEC-06/Q-SEC-09.
**Layers:** L2/L3/L4/L5; N7.

## FQKO-015 — protected-cut revocation and ownership schedules

**Fixture/actions:** Reset Q10 for each deterministic schedule: (a) commit own-read
permission/session/device revocation, then allow the pending request to acquire its
current protected cut; (b) complete and release the read cut, then revoke and deliver
an old queued client callback; (c) complete a valid handoff to the other cashier,
then read as the former owner; (d) end the genuine Master/loan ownership before the
unfinished observation can release protected data.

**Expected:** (a), (c), (d) FAIL; (b) may retain its already completed source result
but its old private callback cannot repopulate the revoked UI or stage an action.
No response mixes pre-change authority with post-change members/revision. PASSIVE
preserves all unrelated committed handoff/revocation facts. These are ordered public
boundary schedules, not an assumption about undocumented lock implementation.

**Mapping:** KITCHEN “Current own-check diagnostic read”; ACTIVITY “Current authority”;
LOAD “Current and literal-original closure”; OWN-03/OWN-04/REL-06; Q-SEC-06/Q-RES-07/
Q-NAV-03/Q-NAV-07. **Layers:** L2/L3/L4/L5; N6/N7.

## FQKO-016 — cancellation and expired ownership never become success

**Fixture/actions:** Q10, READY. Reset and cancel at (a) before original closure,
(b) after one authentic batch closes but before whole-order closure, (c) after
routing preparation but before protected release. Separately expire the source
loan or close owner lifetime at each latter boundary. Use bounded public-boundary
barriers and fresh storage censuses.

**Expected:** FAIL(Q10). No queued proof, projected snapshot or closed-first-batch
cache turns cancellation into a successful page/status. No retained borrowed view
or resource set is used after expiration. A fresh fully admitted read with intact
sources can later return count10/UNKNOWN; it must complete its own exact closure.

**Mapping:** OBS “Nonempty unsent work”; PREP “Read-only current preparation”; LOAD
“Current and literal-original closure”; REL-07/REL-10/UX-06; Q-DB-06/Q-NAV-03/Q-DI-02.
**Layers:** L2/L3/L5; N5.

## FQKO-017 — restart cannot retain an incomplete acceptance proof

**Fixture/actions:** Q10, READY. Stop the Master after only one batch closes or after
preparation but before acceptance. Restart the same durable store and still-valid
Master role, obtain fresh current admission/session and read again. Repeat with a
hidden original fault introduced while stopped. Separately perform a clean restart
with intact sources after a completed read.

**Expected:** Intact sources give CUT(Q10, 10, UNKNOWN) through fresh CLOSURE; hidden
fault gives FAIL. PASSIVE preserves exact original IDs/prices/actors/rows and stock.
Neither incomplete caches, prior successful responses nor process restoration
backfill corrupt/missing sources or revive a stale session. Original pending Add
identities and existing reconciliation evidence are untouched by observation.

**Mapping:** LOAD “Current and literal-original closure”; ADD “Original ownership
and reads”; OBS “Unchanged boundaries”; REL-04/REL-07/REL-08/REL-10; Q-DB-04/Q-RES-02/
Q-RES-09/Q-RES-10. **Layers:** L2/L3/L5; N5.

## FQKO-018 — repeat and lost response are passive

**Fixture/actions:** Q10, READY or NO_KITCHEN. Repeat the same selector twice against
one unchanged cut, drop one completed response and retry, and reorder two page
responses. Do not create a business operation ID for a diagnostic retry.

**Expected:** Each accepted result has count10 and the exact status for its own
current cut. CLOSURE/PASSIVE holds for every read and the cumulative sequence. No
extra quotation, price batch, portion, command result, stock effect, task or payment
appears. Reordered/delayed callbacks cannot replace a newer entry/session's private
observation. A partition yields no invented current capability; it does not create
an alternate writer.

**Mapping:** KITCHEN “Current own-check diagnostic read”; LOAD; OPS §§2/5;
REL-03/REL-04/UX-06; Q-RES-02/Q-RES-04/Q-NAV-03. **Layers:** L2/L3/L4/L5; N3/N4.

## FQKO-019 — legacy and absent observations mean unknown

**Fixture/actions:** (a) A valid current response has absent optional `kitchen`.
(b) A genuinely legacy-only server does not advertise the diagnostic; use its
unchanged authorized `sales.food.read` identity on an actual fixture that server
can serve, without inferring new quotation support. (c) Compare the legacy `food`
projection with the wrapped `food` for Q10 at the same unchanged protected cut.

**Expected:** (a)/(b) UNKNOWN PRESENTATION, no AVAILABLE claim or read-granted action.
(c) retains exact unchanged legacy schema, identity, page details and original
commercial values; the additive observation does not insert source/stock internals
or rewrite old schemas. PASSIVE and current authorization apply to every actual read.

**Mapping:** KITCHEN “Current own-check diagnostic read”; ADD “Original ownership
and reads”; ACTIVITY “Original evidence and compatibility”; OWN-03/REL-08;
Q-SEC-08/Q-DB-02. **Layers:** L3/L4.

## FQKO-020 — advertised diagnostic failure never falls back

**Fixture/actions:** A current server advertises the diagnostic. Cache an old valid
Q10 observation, then make the advertised diagnostic fail through source error,
transport loss or current authorization refusal. Attempt refresh; navigate away
and back; separately lose session/permission while the old response is delayed.
Observe outbound read identities and client state.

**Expected:** No automatic fallback to `sales.food.read`, cached capability or an
AVAILABLE state. Failed data does not become a kitchen-only diagnosis. Refresh,
navigation and known session/permission loss retire old private observations;
late callbacks cannot restore them. A subsequent valid read uses a fresh current
cut. Original operations/financial facts retain identity; no rekey or new action.

**Mapping:** KITCHEN “Current own-check diagnostic read”; OBS “Unchanged boundaries”;
OWN-02/REL-03/UX-06; Q-RES-04/Q-NAV-03/Q-NAV-07/Q-NAV-09. **Layers:** L3/L4/L5; N3/N4/N5.

## FQKO-021 — blocked localized UI retains authorized Draft/Add

**Fixture/actions:** Q10, NO_KITCHEN, under current owner/permissions/activity.
Open detail in English and Arabic. Attempt the fresh Send and BeginCollection
entry points for its unsent work. Recheck authorized empty Draft and quoted Add
entry visibility without saving another order or selection. Repeat with a generic
diagnostic failure and with UNKNOWN.

**Expected:** Confirmed UNAVAILABLE explains blocked unpaid work in both languages
and suppresses the known-unavailable fresh Send/BeginCollection paths. Authorized
Draft/Add remain reachable. This case performs PASSIVE read/presentation checks;
durable Draft/Add behavior retains its separately required verification. A generic
failure is
not mislabeled as specifically missing kitchen support. UNKNOWN is explained as
unknown and supplies no AVAILABLE claim; no new rule requiring all unknown actions
to be enabled or disabled is invented. Fresh staging rechecks a current observation.
Owner/read permission loss follows FQKO-014, rather than preserving an old blocked UI.

**Mapping:** KITCHEN “Current own-check diagnostic read”; DRAFT; ACTIVITY “Drafts and
kitchen capability”; OBS; UX-05/UX-06/KIT-15; Q-UX-01/Q-UX-02/Q-UX-04/Q-NAV-07.
**Layers:** L2/L3/L4.

## FQKO-022 — an earlier ready read cannot authorize mutation

**Fixture/actions:** Q10, READY: complete count10/UNKNOWN observation. Remove only
current applicable execution support, preserving valid activity/authentication/
resources and original evidence. Refresh the diagnostic and revisit fresh Send and
BeginCollection entry staging without issuing either mutation.

**Expected:** The new read gives CUT(Q10, 10, UNAVAILABLE), CLOSURE/PASSIVE; fresh
staging rechecks and suppresses known-unavailable unsent ingress. The earlier
diagnostic supplies no permission, pinned routing or promise of success; both
immutable price batches/quotes and pending original identities remain. No mutation
is executed by this case. Independent current Master mutation enforcement remains
required by the cited contracts, including nonrecording CURRENT_SOURCE_UNAVAILABLE
after valid admission; its broader verification is not duplicated here.

**Mapping:** OBS “Nonempty unsent work”; KITCHEN “Authority and exact work”/“Required
ingress”; ADD “Later physical ingress”; ACTIVITY “Drafts and kitchen capability”;
KIT-01/KIT-15/UX-06; Q-SEC-06/Q-RES-01. **Layers:** L2/L3/L4; N7.

## FQKO-023 — empty unpaid draft exact status is UNBOUND

**Fixture/actions:** EMPTY, READY and NO_KITCHEN. Read under current own-check
authorization at limits1 and8.

**Bound expected assertions:** Exact empty order ID/current storage revision,
empty portion page, whole-order count0, unchanged legacy FOOD schema, PASSIVE,
no later-item capability, no quotation/reservation/issue/task/money effect and no
AVAILABLE claim. Authorization/lifetime failures still FAIL.

**UNBOUND:** Exact status precedence. KITCHEN describes UNAVAILABLE “for an empty
unpaid draft” when support is missing and NO_UNSENT_WORK “including an empty check”.
OBS expressly leaves this ambiguity unresolved. Do not select a status from observed
implementation or execute that ambiguous oracle as a passing case.

**Requirements question Q-FQKO-001:** For an authorized empty unpaid draft with
no kitchen support, should the diagnostic emit `NO_UNSENT_WORK` or `UNAVAILABLE`?
Does that answer also determine the empty draft's status when matching support exists?

**Mapping:** KITCHEN “Current own-check diagnostic read”; OBS “Unchanged boundaries”;
DRAFT; ACTIVITY “Drafts and kitchen capability”; KIT-15/OWN-03;
Q-SEC-06/Q-DB-07. **Layers:** L2/L3/L4 after the status rule is separately clarified.

## Boundaries retained outside this freeze

Activity/channel disable or replacement policy for existing checks, broader original-
result disclosure after read revocation, physical printer/device acceptance, central
work and complete Send/collection/payment implementation are separate requirements.
No automatic refund, reassignment, release, historical permission or result-disclosure
exception is inferred. Legacy page sort/cursor error details and exact unspecified
transport error strings are not required to establish the bounded oracles above.
