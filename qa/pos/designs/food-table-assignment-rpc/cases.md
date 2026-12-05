# Frozen cases — FTA-RPC-v1

All 15 cases and every variant start **NOT RUN**. Case IDs and variant labels
below are stable. Use `fixtures.json`; reset each variant independently unless a
case expressly gives a sequence. C0–C4 name its shared expectations. Every
success/refusal must include independent committed read-back, not just an RPC
return value. Where the public format is unspecified, an RB binding is required
before execution; no semantic expectation is relaxed.

Source abbreviations refer to sections, not implementation findings:

- **RPC**: `contracts/LOCAL-FOOD-TABLE-ASSIGNMENT-RPC.md`, Fixed scope,
  Authoritative enforcement and recovery, Compatibility and verification.
- **FTA**: `contracts/LOCAL-FOOD-TABLE-ASSIGNMENT.md`, Protected observation and
  explicit command, Eligible operation and destination, Conservation/history/
  recovery, Verification boundary.
- **DIR**: `contracts/LOCAL-FOOD-FLOOR-DIRECTORY.md`, Mutation and authority,
  Read and application behavior, Public application binding.
- **TASK**: original `POS_AGENT_TASKS.md`, T15 orders, ownership and bill structure.
- **OPS**: original `POS_OPERATIONAL_SPECIFICATION.md`, Branch-local identity
  and order ownership; Food service; immutable posted snapshots.
- **BP**: original `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, §§2.1–2.2, 5.1–5.3,
  6 explicit protected projections, 7 original journal/recovery, 10 compatibility.
- **ARCH**: original `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`, §§7–8 current
  permission/private state, 11 local commit, 18.5 reconnect, 19 backup.
- **Q**: original `POS_TEST_AND_QUALITY_PLAN.md`, §§2–5 invariants/layers/fixtures/
  variants, §7 storage, §9 security, §10 recovery, §11 navigation.
- **OWNER**: `requirements/OWNER-DIRECTIVE.md` independent production-path
  verification; `requirements/OWNER-DEVICE-VERIFICATION.md` closure/runtime split.

`LF-ORDER-03` is the bounded feature reference explicitly supplied by FTA/DIR,
not a claimed extra row among the 141 original business scenarios. `OWN`, `REL`,
`KIT` and `UX` references below use original scenario IDs. Conservation assertions
cover the cited kitchen scenarios without performing their kitchen transitions.

| ID | Sources | Scenario/feature mapping | Engineering gates | Required layer; profiles; bindings |
| --- | --- | --- | --- | --- |
| FTA-RPC-v1-S01 | RPC Fixed scope/enforcement; DIR authority; Q §§3/9 | LF-ORDER-03, OWN-03 | Q-SEC-01/05/07 | Supporting L0/L1/controlled boundary; N4/N7; RB01/RB03/RB04 |
| FTA-RPC-v1-S02 | RPC Fixed scope/recovery; FTA observation; BP §5.1; ARCH §8 | LF-ORDER-03, OWN-02, UX-06 | Q-NAV-03/04/06/07, Q-SEC-04 | Supporting L1/controller; N3/N4/N7; RB01/RB06 |
| FTA-RPC-v1-S03 | RPC recovery; BP §§5.3/7 | LF-ORDER-03, REL-04, UX-06 | Q-RES-02, Q-SEC-07 | Supporting typed-result/controlled ports; N4/N5; RB01/RB04/RB06/RB08 |
| FTA-RPC-v1-W01 | RPC reads; FTA observation; DIR Read/Public binding; BP §6 | LF-ORDER-03, OWN-03 | Q-DB-07, Q-SEC-01/06/07 | Whole L2/L3; N0/N1/N2/N7; RB01–RB07/RB09 |
| FTA-RPC-v1-W02 | RPC Fixed scope/enforcement; FTA protection; DIR authority; ARCH §7 | LF-ORDER-03, OWN-01/03/07 | Q-SEC-01/03/05/06/07/09 | Whole L2/L3/L5; N4/N7; RB01–RB05/RB07/RB09 |
| FTA-RPC-v1-W03 | FTA eligible/conservation; RPC enforcement; TASK T15; OPS Food service | LF-ORDER-03, OWN-08, KIT-01/02/09/12 | Q-DB-03, Q-RES-02 | Whole L2/L3; N0/N1/N2/N4; RB01–RB09 |
| FTA-RPC-v1-W04 | FTA protection/eligible; RPC enforcement; BP §5.2 | LF-ORDER-03, OWN-03/05/09 | Q-SEC-05/06/09, Q-RES-01 | Whole L2/L3; N4/N7; RB01–RB05/RB07/RB09 |
| FTA-RPC-v1-W05 | FTA current authority/atomicity; DIR revocation; BP §5.2; Q §5 | LF-ORDER-03, OWN-05, REL-04 | Q-DB-03, Q-SEC-06, Q-RES-01/02 | Whole L2/L3/L5; N4/N5/N7; RB01–RB09 |
| FTA-RPC-v1-W06 | RPC Stage/Submit/recovery; FTA recovery; BP §§2.1/5; ARCH §8 | LF-ORDER-03, OWN-02, REL-04, UX-06 | Q-RES-02/04, Q-NAV-03/04/07 | Whole L2/L3/application journal; N3/N4/N5; RB01–RB09 |
| FTA-RPC-v1-W07 | RPC original lookup; FTA history; BP §§5.3/7; ARCH §7 | LF-ORDER-03, OWN-03, REL-04 | Q-SEC-04/06/09, Q-RES-02/09/10 | Whole L2/L3; N4/N5/N7; RB01–RB09 |
| FTA-RPC-v1-W08 | RPC typed validation/ACK/#543; BP §§5.3/7; Q §§7/10 | LF-ORDER-03, REL-04/10, UX-06 | Q-DB-03/06, Q-RES-02 | Whole L2/L3/L5; N4/N5; RB01–RB09 |
| FTA-RPC-v1-W09 | FTA conservation/history; RPC native-source enforcement; BP §§5/7; Q §7 | LF-ORDER-03, REL-04/08/09/10 | Q-DB-02/03/04/06/09/10, Q-RES-08/09/13 | Whole native L2/L3/L5; N4/N5; RB01–RB10 |
| FTA-RPC-v1-W10 | RPC actual local Master; FTA recovery; ARCH §§11/18.5; Q §4 | LF-ORDER-03, REL-01/03/04/06 | Q-SEC-02/09, Q-RES-04/07 | Whole L2/L3/L5; N1/N2/N3/N4; RB01–RB09 |
| FTA-RPC-v1-W11 | RPC private retirement; FTA recovery; ARCH §8; Q §11 | LF-ORDER-03, OWN-02, UX-06/07, REL-07 | Q-SEC-04/06, Q-NAV-03/04/05/06/07 | Whole application/journal L2/L3, deferred platform L4/L6; N3/N4/N5/N7; RB01–RB09 |
| FTA-RPC-v1-W12 | RPC Compatibility; DIR identities; BP §10; OWNER | LF-ORDER-03, REL-08, UX-06 | Q-DB-01/02/08, Q-RES-02/13 | Whole L2/L3 compatibility; N4/N5; RB01–RB10 |

## Supporting cases

**FTA-RPC-v1-S01 — fixed boundary grammar.** Bind independent existing valid
query/assignment/lookup golden bodies. The only accepted assignment-profile
procedures are the three frozen names. Own-list/detail/binding and existing
directory read keys are admitted only to their proper read body; an existing
assignment command only to execute; exact-original qualification only to lookup.
For each `malformed_body_variants` and `prohibited_profile_operations` entry,
invoke the direct boundary, including broad client/native permission variants.
Expected: refusal before business evaluation; zero business-delegate calls,
zero assignment effects and zero protected disclosure. Injecting a role, grant
or another profile into a body cannot select/widen the retained profile.
Existing profiles retain their own meaning; the new profile cannot dispatch their
otherwise-valid mutations. This controlled result qualifies no real gateway.

**FTA-RPC-v1-S02 — observed and staged identity.** Read O1 at order revision 7
with genuine binding absence, F1 revision 2 and T01 revision 3. Browse/refresh/
restore navigation/open the form: execute count remains 0. Explicitly Stage A
and review it: original operation A, actor, target and revisions stay exact;
execute count remains 0. In `refreshed-observations`, supply later reads of order
8/floor 3/table 4: the staged A expectations remain 7/2/3, not freshened. In
`replacement-form`, select T02: recovery of A still uses its exact T01 request.
In `duplicate-submit`, duplicate callbacks cannot allocate an operation or retag
A; any retransmission uses A's exact original request. In `retired-generation`,
lock/logout/revoke and deliver late reads/results: zero private resurrection or
business dispatch, unresolved durable A remains attributed to its owner. Real
storage and real Master enforcement are required separately by W06/W11.

**FTA-RPC-v1-S03 — typed result and application-ACK gates.** For original A,
use an independently bound exact success result for O1/F1/T01/revision 1 and an
exact stable refusal result. Each valid result is validated, then durably
remembered, then application-ACKed in that order; no command is dispatched by
these steps. Variants `malformed`, `wrong-family-or-version`, `wrong-original`,
`wrong-target-or-revision` and `inconsistent-success-or-refusal` alter the actual
existing result/envelope fields covered by RB04: zero successful remembrance and
zero application ACK; A stays unresolved. `remember-fails` preserves A and sends
zero ACK even with a valid result. `receipt-only` cannot establish validation,
remembrance or application acknowledgement. Count/ordering assertions here are
controlled supporting evidence; genuine SDK/native ordering remains W08/RB08.

## Whole production/native/RPC cases

**FTA-RPC-v1-W01 — protected own-check and directory observation.** Through
actual admitted RPC and independently through the protected same-device adapter:
the owner's list contains O1/O2, excludes the other owner's/branch's orders, and
exact own reads identify O1/O2 and their exact storage revisions. O1's binding is
genuine absence; O2's is F2/retired_table/revision 8. The nonblank references and
seat notes never create associations. A binding source/read failure is
unavailable, never an unassigned success. Directory reads show the configured
F1/F2 definitions, T01–T21 and the retained disabled definition with their exact
IDs/revisions; no bill/owner/customer/kitchen/payment fields or occupancy claim.
Run the exact F1 table pages in `expected_pages`: first T01–T20, cursor T20;
second T21, terminal null; after T21 empty/terminal. ID order prevails over the
reversed layout metadata. Direct T01 includes exact F1 from the same read cut;
unknown table contains no selected definition/parent/cursor. Invalid limits 0/21
refuse, not truncate. A second page may use a newer cut, but each table page/detail
must contain its current parent from that same cut. Refresh/browse/selection/
navigation restoration performs no assignment. C0/C1 apply to every read.

**FTA-RPC-v1-W02 — fixed profile and current Master authority.** Send direct
read/execute/lookup requests, not just disabled UI actions. Run every authority
negative variant and every malformed/prohibited operation in the fixture lists.
The actual Master checks current state; broader cached or native grants do not
expand the profile. Other-owner/branch/company targets and guessed related IDs
disclose zero protected data and produce no assignment effects. A manager,
kitchen or courier projection never grants ordinary other-owner checks here.
The selected procedure/body kind remains fixed; malformed/foreign keys refuse
before business evaluation. Run separate grant cuts:
`check-and-edit-only` allows proper own-check reads but refuses directory reads;
`directory-only` allows directory reads but refuses own-check/binding and execute;
`read-only` allows the independently authorized reads but refuses assignment;
`configure-only` does not imply FLOOR_READ or ORDER_EDIT. Required own-read and
lookup action names must first be independently bound in RB03. Every refusal
satisfies C2; any accepted read satisfies C0. Unknown action/profile tags fail
closed and old grant identities/bytes remain unchanged.

**FTA-RPC-v1-W03 — exact assignment, movement and conservation.** From the
baseline, Stage/review/Submit A through the genuine journal and gateway.
Expected binding O1/F1/T01/revision 1; O1 order revision remains 7. Repeat exact A:
recover the same original result, no second assignment revision/history closure.
Explicit B with observed assignment 1 moves O1 to F1/T02/revision 2. Explicit C
to the same valid T02 with observed assignment 2 records revision 3; it is not a
duplicate A/B. Submit D for O2 from its genuine retired F2/table source at
assignment 8: O2 becomes F1/T01/revision 9. O1/O2 may share T01 in a reset variant
where O1 remains at A; no exclusivity/occupancy policy blocks D. C1 holds after
every step, including exact financial 30000/10000/20000 minor-unit anchors,
bread 8/meat 1200, original issued quantities and two unchanged portion tasks.
No new reference, preparation, ownership or financial effect is allowed.

**FTA-RPC-v1-W04 — eligibility, exact revisions and real destination.** Each
variant starts from an independently fixed current cut and submits a new original
command with the stated bad observation/precondition:

| Stable variant | Input/current condition | Exact semantic result |
| --- | --- | --- |
| stale-order | Current order 7, command expects 6 | C2; no automatic use of 7 |
| stale-binding | Existing assignment 8, command expects 7 | C2; no automatic use of 8 |
| absence-on-bound | Existing assignment 8, command has no assignment expectation | C2; absence means first assignment only |
| expectation-on-absent | O1 genuinely unbound, command expects assignment 1 | C2; no fabricated source binding |
| stale-floor | Current F1 2, command expects 1 | C2 |
| stale-table | Current T01 3, command expects 2 | C2 |
| missing-order-or-binding-proof | Missing/unavailable exact order or required existing binding source | Safe refusal/unavailability with C2; no false absence |
| wrong-owner-or-branch | Current owner differs or target belongs to another branch/company | C2 and zero protected disclosure |
| wrong-channel-or-activity | TAKEAWAY, DELIVERY or non-restaurant/café check | C2 |
| closed-work | Work is closed | C2 |
| pending-handoff | Current handoff is pending | C2; no ownership transition |
| wrong-parent | T01 selected with F2 | C2 even when each ID independently exists |
| cross-branch-destination | Actual foreign table/floor from the other branch | C2 and zero foreign disclosure |
| inactive-destination | Either actual selected floor or table inactive | C2 |
| missing-destination-proof | Missing floor/table or unavailable actual current/history source | Safe refusal/unavailability with C2; no invented active destination |

Source retirement is a success variant in W03, not a new refusal here. No
payment collection/state transition or extra payment eligibility rule is created.
Stable refusal code/result bindings are RB04; transport errors alone do not prove
the durable business outcome. Refreshing after refusal can create a separately
reviewed new operation, never mutate/reuse the rejected original.

**FTA-RPC-v1-W05 — concurrent identity/revisions and authority serialization.**
Use bounded production barriers and retain the schedule. `same-original`: two
simultaneous A requests yield one binding revision 1 and one original closure,
both recover that exact outcome. `different-first-operations`: A and competitor
both expect genuine absence; one succeeds at revision 1, the loser refuses under
C2. `different-moves`: both expect O2 assignment 8 and different valid
destinations; one succeeds at 9, the loser refuses, no revision 10. Match the
winning request's exact destination/result, not a preferred winner.
`revocation-first`: local revocation/deny becomes authoritative before assignment
commit, so zero assignment effects. `commit-first`: genuine assignment commit
precedes revocation, so its original binding/result remain durable; subsequent
unauthorized reads/commands disclose nothing and cannot undo the commit.
`handoff-first`: independently authorized pending-handoff state wins before
assignment commit, assignment refuses. `assignment-first`: assignment commits
before that independent transition, retains its original result and effects; no
handoff is performed by this profile. C1/C2/C3 and one serializable outcome apply.
Do not implement race synchronization as sleeps or self-attested ordering.

**FTA-RPC-v1-W06 — Stage/review/Submit and unresolved original journal.** Read
the baseline and explicitly Stage A. Its original identity/actor/canonical request
is durably saved before first execute; review is not execute. `normal-submit`
submits exactly A once through the fixed execute procedure. `new-observation`
establishes current order/floor/table revisions 8/3/4 outside the profile after
Stage: Submit still sends A's 7/2/3 and safely refuses as stale. `lost-response`
drops the response after genuine Master commit: A is unknown/unresolved,
durably retained and not replaced. Editing the replacement form to T02, Back,
refresh and client process restart cannot change A's operation/request or claim
rollback. After current owner reauthentication, invoke exact-original lookup
for A; validated original success is O1/F1/T01/revision 1 and flows through C4.
`different-payload-same-ID` attempts T02 or another observed revision under A:
refuse without replacing A or its binding/result. A changed RPC request ID/session
or connection incarnation with the same original actor/content is not a new
business operation. Native journal/read-back must establish C1/C3 throughout.

**FTA-RPC-v1-W07 — read-only exact-original lookup and current disclosure.**
Commit A and then B. Lookup with A's exact original request returns A's qualified
original binding/result O1/F1/T01/revision 1 even though current binding is
F1/T02/revision 2; the current binding remains 2. Retain an independently bound
original rejected command, change the later destination/precondition cut, and
look it up: recover that same rejection, never reevaluate it as fresh success.
`changed-original`: operation A with changed command/target/revisions/input or
originating actor refuses and cannot overwrite the original. `wrong-disclosure`:
current other owner, other branch, disabled/revoked access or absent current
disclosure authority gets zero original protected result, even with cached
broader permission or the old originating credential. `fresh-session` uses the
same authorized original owner/content after reauthentication and recovers the
original result/actor without requiring the old transport incarnation.
`missing-native-source` and `invalid-original-history` remove/corrupt a required
synthetic producer/original/BEFORE/result source: lookup remains unavailable,
not success or known absence. `inflight-no-record` holds an original handler
before commit while lookup runs: a temporary no-record observation cannot
authorize another ID or be permanently remembered as rollback. A genuinely
authoritative no-record result permits only safe submission of the exact same
original. Lookup is C0/C3 read-only; client remembrance/ACK is a separate C4 step.

**FTA-RPC-v1-W08 — actual typed-result, remembrance and application ACK.**
Use genuine Master outcomes and native client storage; preserve SDK Receipt and
application-ACK observations separately. `valid-success` and `valid-refusal`
validate their exact original typed outcome, durably remember it, then emit the
existing application ACK. Record all three ordered durable boundaries; neither
a transport Receipt nor a callback count proves them. `altered-response` corrupts
an actual response into every S03 invalid category at the transport fault
boundary: no successful remembrance or application ACK, original intent remains
unresolved and real original-result recovery is required. `journal-write-fails`
fails durable remembrance after receiving a valid result: zero application ACK,
unresolved original retained; Master commit is not rolled back. Restart and
recover using the same original. `ack-lost-or-duplicated` occurs after successful
remembrance: repeat only the existing original acknowledgement/recovery, no
assignment reexecution or new revision. Required SDK #543 ordering is RB08;
unavailable/failed upstream capability leaves this whole result unrun/blocked,
regardless of supporting controlled-port passes.

**FTA-RPC-v1-W09 — native atomic closure, faults and preserved recovery cut.**
Execute A over admitted RPC using the genuine native producer, real production
driver and authentic original-history sources. Inject `before-commit` failure
before/after each meaningful binding/result/audit/history/outbox write: recover
no assignment effects and no success, or one complete durable command if commit
actually won; never a partial closure. `after-commit-before-response` terminates
the Master after commit: fresh process/connection and current authentication
recover exact original A/binding 1 and all required audit/history/outbox, C1/C3.
`full-or-failing-storage` gives no false success or discarded unresolved intent.
`missing-or-invalid-before-source` removes/corrupts an actual required synthetic
order/binding/destination/authorization/producer proof: no accepting default,
no self-attested authority, no assignment success or fabricated known absence.
`supported-backup-restore` restores an independently verified coherent local cut
containing A and unresolved journal/outbox work; recover the same IDs/results,
original actors and exact originals without reexecution or stale-token/private-key
resurrection. A missing/unreplicated/corrupt cut is disclosed as a gap/refusal,
never zero-loss recovery. Test real non-device process failure separately from
physical power/OS/device runs. Every FTA-v1 whole binding still needs its genuine
#59 evidence; this case does not substitute an in-memory producer/history port.

**FTA-RPC-v1-W10 — provisioned offline Master and reconnect.** `WAN-down` and
`WAN-and-standby-absent` keep the genuine provisioned LAN Master healthy from
startup: protected reads, Stage/Submit A and original recovery complete locally
with binding 1 and C1/C3/C4, without cloud signaling/grants or standby completion.
`client-partition` loses the Master before/while Submit: no independent client
assignment writer, no false success or unassigned read; exact durable A stays
pending/unknown as appropriate. Another admitted client may still use the real
Master. Reconnection revalidates current authority and looks up A before fresh
actions; one original outcome/binding maximum. `retired-authority` targets a
genuinely inactive/retired Master: refuse assignment, never self-promote the
client or select central/cache fallback. No full handover/replacement campaign
or central recovery service is simulated by this case.

**FTA-RPC-v1-W11 — protected presentation retirement and platform guards.**
From `staged`, `busy-submit` and `unknown-original` states, independently run
lock, logout, locally activated revocation, account switch and process recreation.
Private own-check/binding/selection/review data and old grants disappear; late
reads/results/session callbacks cannot reveal a protected frame, resurrect a
selection or redispatch assignment. The unresolved durable original retains its
exact actor/request outside the next user's ordinary UI; no deletion, retagging
or automatic command. Back/toolbar/system gesture/Desktop Escape, navigation
refresh and restored navigation obey the same existing dirty/busy/unknown guard.
Reentry starts with authentication/current protected reads; missing read/history
is unavailable. Human logout on a hosting device does not fabricate Master
shutdown or undo an earlier commit. Non-device controller/native-journal runs
remain required; actual English/Arabic RTL platform gestures, lifecycle and
installed-device variants stay separately NOT RUN in #63 until executed.

**FTA-RPC-v1-W12 — original formats and existing profile compatibility.** Use
independently preserved golden original FOOD/order/assignment/directory/history/
saved-intent bytes. Before/after attaching this profile, decode/encode each under
its unchanged version-1 contract and compare required exact bytes, identities,
ordinals and canonical request digests. Original pending assignment recovery
survives compatible restart/upgrade and reaches the same original result; new
transport profile selection does not rewrite saved intent or become a grant.
Existing profiles continue their existing behavior; unsupported contract writes
refuse before effects. O1's exact nonblank service reference/seat notes and all
immutable financial/preparation originals remain byte-exact. Do not add nullable
legacy reference support, manufacture a reference, relabel old outcomes or
recompute old signed/hash bytes to execute a fixture. Unsupported representation
or missing independent goldens is a binding gap, not a compatibility pass.

## Execution and deferred platform records

For each stable case/variant, record tested source/dependency revisions, fixture
cut, actual production/native/RPC bindings, current authority, platform/minimum
OS/master-client role, network/fault schedule, exact before/after fields, result
bytes, durable history/journal/ACK evidence and an individual verdict. Bind the
one-device protected adapter separately from real admitted RPC. Run applicable
production drivers and supported master/client families; JVM/controlled results
do not qualify native iPhone/iPad or installed/emulator/physical evidence.

Owner/device campaigns reuse these unchanged actions/expectations and record
their real prerequisites and outcomes in #63/#61. No screenshot, build success,
source review or total test count changes a NOT RUN whole case into PASS. Central
obligations stay explicitly deferred. This freeze records no execution evidence.
