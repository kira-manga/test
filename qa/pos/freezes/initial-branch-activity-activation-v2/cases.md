# Initial branch activity activation — design v2

Version: `initial-branch-activity-activation-design-v2`. **NOT RUN**.
Scope: initial activation prerequisite in #14/#28/#51. Existing profile replacement,
disable/draining, channels, source joins, order lineage and broader acceptance are
separate. Fixture labels are not invented API, wire, permission or error names.

## Sources, observations and fixed expectations

- **INIT**: `qa/pos/contracts/initial-branch-activity-activation.md`, Observable
  contract and Authority/scope.
- **PUB**: `qa/pos/contracts/company-activity-publication.md`, company ownership,
  authentic native lifecycle, canonical v1 content and publication/activation split.
- **ARCH**: original `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §3.1 and §§5–7.
- **BLUE**: original `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §2.2, §4.1
  (CompanyPosProfile, BranchProfile, atomic release/application) and §10.
- **QUALITY**: original `POS_TEST_AND_QUALITY_PLAN.md` §3 (real layers),
  §7/Q-DB, §9/Q-SEC, §10/Q-RES, §14 (actual platform/device matrix).
- **SCENARIOS**: original `POS_ACCEPTANCE_SCENARIOS.md`: TAX-07, OWN-01/02,
  CFG-02/03/05/08, REL-04/07/08/09/10, UX-03/06/07, KIT-01/02.
  References support these bounded cases, not complete scenario acceptance.
- **OWNER/FOOD**: assigned OWNER-DIRECTIVE and OWNER-FOOD-KITCHEN-AVAILABILITY.

Baseline U: no applied activity record, zero successful activation originals,
orders/collections/reservations/issues/tasks/payments/cash postings all zero,
paid minor 0, bread 10, meat 1,500 g, kitchen support unavailable, existing Master
M1 available and assigned, existing grants/channels unchanged.

Successful primary A: exactly one B1/O1/C1 applied record and one complete
successful original; original P1/F1/company revision 7; exactly CAFE+RESTAURANT;
OP1, actor E1, activated permission-policy revision 11, local applied/storage
revision **1** and recording time T1. Success is **branch.activity.initial_activated**.
All business deltas from U remain zero. Native T1 still needs independent clock
binding; unit clock T1 is 2026-10-30T12:00:00Z. Company revision 0 also yields
first local applied/storage revision 1; those counters are independent.

A consistent fresh committed read must observe only (applied record count,
successful original count) = (0,0) or (1,1). Do not compare separate reads spanning
a commit and call their different cuts an atomicity failure. Refusal-history records
are separate from the count of successful activation originals.

All L2/L3 cases require actual production Master/storage and original native
publication/history composition. L1 state decisions cannot satisfy native
authority, transaction, restart or workflow proof. Refuse/unavailable are outcome
categories. Declared success/refusal/deferral names are publicly bound; production
adapters and remaining existing denial/conflict/failure encodings require qualified
execution bindings.

Public v1 identities: command `local.branch.activity.activate-initial`; current
read `local.branch.activity.read-current`; explicit permission/action
`BRANCH_ACTIVITY_ACTIVATE / ADMINISTER` with branch/query or original-operation
admission. Direct employee authority only; no borrowed action approval. The sole
ordinary durable refusal is `branch.activity.initial_already_activated`, requiring
an authentic candidate and fully proved prior activation. Missing trustworthy
source is nonrecording `CURRENT_SOURCE_UNAVAILABLE`; malformed syntax and actual
corruption/cancellation/uncertain cleanup retain their own existing behavior.

## Cases

### IAA-001 — Exact authentic initial set, including empty and revision zero

Layer L1 decision, required L2/L3 native confirmation; N1/N2. Sources INIT/PUB,
ARCH §3.1, BLUE §4.1, TAX-07, Q-SEC-09.
Reset U for each of the 16 explicit signed set fixtures and the company-revision-0
fixture. Use the declared v1 command under E1's current direct authority.
Expect success `branch.activity.initial_activated`, one applied record and one
complete original with exactly its authentic publication/profile/company revision/
set. First local applied/storage revision is 1 for both company revisions 0 and 7.
Empty enables zero activities and completes initial activation, distinct from U.
No inherited, union, subset or default activity. Original publication bytes and
business baseline quantities remain unchanged.

### IAA-002 — Authenticity, scope and original content binding

Layer L1 validation plus actual L3 native boundary; N4/N7. Sources INIT/PUB,
BLUE §2.2, TAX-07, Q-SEC-07/09/10.
Try genuine C2/O1 and C3/O2 publications, wrong branch, mismatched publication/
profile/content, invalid signature/trust, unknown/duplicate enum, malformed/
noncanonical/UTF-8/oversize bytes and caller capability sets. No activation or
partial original; prior state/business baseline unchanged. Syntax failures remain
malformed input. A missing trustworthy same-company candidate/source after current
authorization/admission gives nonrecording `CURRENT_SOURCE_UNAVAILABLE` (IAA-017),
not an ordinary durable business refusal. A syntax-valid hex signature is not trust;
valid other-company native signatures must not authorize B1. Wrong resource must fail current admission without activation or protected-result
bypass. Bounded input/prerequisite inspection needed to determine resource admission
is not equated with physical/streamed acquisition and is not separately prohibited
by this contract. No native accepting fallback.

### IAA-003 — Explicit direct local permission; no borrowed approval

Layer L1/L3 current Master check; N1/N2/N7. Sources INIT additive identities,
ARCH §7, BLUE §4.1, CFG-03/08, Q-SEC-05/06.
Require current `BRANCH_ACTIVITY_ACTIVATE / ADMINISTER` and correct branch/query
or original-operation binding. Compare direct E1 with E2 catalog lookup/activation
only, missing permission, explicit deny, generic manager and H1 company-head login.
Present a genuine borrowed action approval without E2's direct grant: it cannot
authorize initial activation. E1's direct success retains actor E1, never an approval
owner/caller actor. No appended grant, borrowed approval or company signature is
local employee authority. Protected `local.branch.activity.read-current` v1
also uses current admission. Source unavailability must not mask denied authority.
No replacement/expected-successor option is accepted by this initial profile.

### IAA-004 — Current employee/session/device and protected scope

Layer L1/L3 real authentication; N3/N7. Sources INIT, ARCH §§5–7, BLUE §2.2,
OWN-01/02, Q-SEC-01/03/04/09.
Try disabled employee; omitted/expired/revoked session; unadmitted, retired or
wrong-branch device; another company's/branch's account; a stale UI permission list.
Expect no activation. A live employee on an admitted device with current explicit
permission succeeds only for its trusted B1 scope. Protected current reads also
require independently current read authority; never expose another branch/company.
Device admission is distinct from employee identity, without permanent account/device binding.

### IAA-005 — Permission revocation serializes with commit

Layer L2/L3 race, L5 schedule; N4/N7. Sources INIT, ARCH §7, CFG-05,
Q-SEC-06, Q-RES-01.
Run both frozen orders: revoke at policy 12 before activation commit → U/refusal;
activation under policy 11 commits before revoke → A, original actor/policy 11
preserved. No fresh activation succeeds after revocation. No mixed state where
revocation preceded commit yet old authority grants a new applied record.
Preserve original evidence; broader original-result disclosure after revocation
has no invented allow/deny outcome.

### IAA-006 — Atomic current and complete original evidence

Layer L2 production native persistence; N5. Sources INIT additive identities,
BLUE §4.1/§10, Q-DB-02/03/04.
Activate P1 from U; inspect a fresh consistent committed cut and genuine native
original. Expect `branch.activity.initial_activated`, exactly B1/P1/F1/company
revision 7/set, OP1/E1/policy 11, local applied/storage revision 1, trusted T1 and
exact authentic signed publication/original evidence. Only (0,0) or (1,1) current/
successful-original counts are allowed. No orphan active reference, partial accepted
original or caller-derived actor/scope. Unit returns/mock counts do not prove atomicity.

### IAA-007 — Same-command retry and recorded recovery precede fresh source

Layer L2/L3 real persistence/history; N4/N5. Sources INIT additive identities,
BLUE §10, REL-04, UX-06, Q-RES-02.
Lose the response after OP1 commit. Under current protected original admission,
retry its exact body after restart, including when fresh candidate preparation is
unavailable. Existing original recovery happens first: return the original
`branch.activity.initial_activated`, one applied record/original and original
time/revision1/actor/policy/evidence. No source deferral, fresh acquisition or new
activation is substituted for that recorded result. Changed transport request is
not a new semantic command. Revoked-result disclosure remains unresolved; preserve
originals/no fresh effects without inventing new access.

### IAA-008 — Changed recorded body conflicts before fresh source preparation

Layer L1 and L2/L3 original history; N4/N5. Sources INIT additive identities,
BLUE §10, CFG-02, Q-RES-02.
After OP1 commits P1, reuse OP1 for P2 or changed branch/profile/revision/set/actor,
including while fresh source preparation is unavailable. Existing protected original
recovery rejects the changed body before fresh candidate acquisition; original A
and evidence remain exact. No new ordinary durable outcome, replacement, second
successful original or false absent/conflict certificate from an earlier deferral.
Existing conflict encoding is not newly invented here.

### IAA-009 — Concurrent initial contenders have one outcome

Layer L2/L3 and L5 race; N4. Sources INIT additive identities, BLUE §4.1,
Q-DB-03/05, Q-RES-01.
From U concurrently submit genuine eligible P1/OP1/E1 and P2/OP2/E4, with current
direct authority and supported native proof. One winner returns
`branch.activity.initial_activated`: P1/F1/company7/CAFE+RESTAURANT or
P2/F1/company8/CLOTHING, exact winner actor/operation/policy11 and local revision1.
There is one applied record/successful original. The authentic loser against the
fully proved winner returns `branch.activity.initial_already_activated`; any
durable refusal has complete genuine candidate/prior proof. No union, mixed fields,
second active state or false Master retirement. Repeat identical concurrent OP1
inputs: original success recovery, no second original/effect.

### IAA-010 — Already-active nonempty and empty cannot be initialized again

Layer L1/L2/L3; N4/N7. Sources INIT additive identities, BLUE §4.1, Q-RES-02.
With A and separately activated empty, submit a fresh v1 initial command using a
genuine same/other/reduced/empty candidate and fully proved prior state. Expect
`branch.activity.initial_already_activated`, no replacement and exact prior
current/original revision1/evidence. Empty is active, not uninitialized.
Matching original retry instead recovers `branch.activity.initial_activated`.
No accepted initial replacement, expected-successor or channel-change option;
undefined payload options do not invent a new wire grammar or accepting transition.
Missing trustworthy candidate must use IAA-017 rather than a fabricated already-active proof.

### IAA-011 — Later signed publication remains unapplied

Layer L2/L3 protected current read, L4 display; N7. Sources INIT/PUB,
ARCH §3.1, BLUE §4.1, TAX-07, CFG-05.
After A, prepare/sign/retain P2/F1/revision 8/CLOTHING without authorized replacement
work. Expect current B1 read still P1/revision 7/CAFE+RESTAURANT, local revision1 and
original evidence unchanged; publication alone creates no new applied state.
H1 login, cached latest publication or caller capability manifest cannot become
current branch capability. No disable/draining/current-check behavior is inferred.

### IAA-012 — Genuine native original, restart and supported recovery

Layer L2/L3 actual original native composition; N5 and supported local recovery.
Sources INIT/PUB, BLUE §10, REL-04/08/09, Q-DB-04/08/09/10, Q-RES-10.
Commit food and empty variants separately; close connections, kill/restart and
recover through qualified native history/storage. Expect exact successful
original and applied state, original bytes/identity/actor/policy/local revision/time
and authentic trust proof. No helper root, accepting history decoder, historical
rewrite, token resurrection or raw device-key cloning. Unsupported native restore
is unavailable/unverified, not a passing recovered model.

### IAA-013 — Sole ordinary durable refusal has genuine complete restart proof

Layer L2/L3 native refusal/history and availability; N5. Sources INIT additive
identities, BLUE §10, REL-04, Q-DB-02, Q-RES-02.
With an authentic candidate and fully proved prior food/empty activation, obtain
`branch.activity.initial_already_activated` through the real native path. Any
durably acknowledged refusal retains complete supported candidate/prior/original
proof and survives restart as that original refusal. Prior current state, successful
original count and revision1 remain exact; healthy M1 remains assigned/available
and separately authorized current read works. No other ordinary durable refusal
code is introduced. Missing source follows IAA-017; genuine corruption/cancellation/
uncertain native cleanup keep existing failure behavior. Never invent an already-active
certificate, accepting native history decoder or storage retirement from business denial.

### IAA-014 — Cancellation and actual storage failures retain existing behavior

Layer L2/L3 plus L5 controlled fault; N4/N5. Sources INIT additive identities,
REL-10, UX-06, Q-DB-03/06, Q-RES-02.
Cancel/terminate before, during and after current/original commit. Before-commit
abort leaves U; committed A remains exact/recoverable. Uncertain cuts contain only
U or complete A, not partial accepted evidence, false durable success or second
activation. Actual storage corruption, cancellation and uncertain native cleanup
are not relabeled `CURRENT_SOURCE_UNAVAILABLE`. They may require truthful
recovery/unavailability under existing failure behavior. Healthy-business-refusal
Master availability is not imposed on an injected storage fault.

### IAA-015 — Activation has exact zero business and authority effects

Layer L2/L3 independent production read views; N1/N2/N4/N5/N7. Sources INIT,
BLUE §4.1, QUALITY invariants, TAX-07.
Observe U before and all success/retry/refusal paths afterward. Apart from the
one permitted current/original activation, deltas are exactly zero for orders,
collections, reservations, issues, tasks, payments, cash postings, paid minor,
new employee grants, new Master appointments, channel changes and kitchen support.
Bread stays 10, meat 1,500 g, kitchen unavailable; M1/grants unchanged. Exact
empty/nonempty activity adoption is not proof of kitchen execution, sale authority
or current/literal-original source joins. Inspect committed state, not only responses.

### IAA-016 — Connected initial workflow and FOOD boundary

Layer L4 actual installed app with L2/L3 Master/native paths; physical L6 separately.
Sources INIT/PUB, OWNER/FOOD, ARCH §7, BLUE §4.1, KIT-01/02, UX-03/07.
Use separate company-head and local employee contexts. Publication/head login
alone leaves U and Draft/Add blocked by absent activity activation. E1 explicitly
activates authentic FOOD P1; current display/read shows A, without creating orders.
Only when independent real current/literal-original source proof and E3's
Draft/Add authority are supplied, save a clearly blocked unpaid burger draft and
Add a second burger: one order, two burgers, bread 10/meat 1,500 g, zero issues/
tasks/payment. With kitchen sending unavailable, Send refuses. Missing any
activity/employee/session/device/source prerequisite still refuses.
This downstream workflow must be separately frozen/executed; passing activation
units or native activation does not credit missing source joins/order lineage/UI.
No existing-check drain or revoked-result disclosure decision is assumed.

### IAA-017 — Missing source is auth-ordered, nonrecording and recoverable

Layer L1 plus actual L2/L3 source/admission boundary; N1/N2/N5/N7. Sources INIT
additive identities, ARCH §7, Q-SEC-06/07/09, Q-RES-02.
Use DEFER-U/DEFER-A with current direct employee authority and proper recovery-
resource admission and a genuinely unavailable trustworthy source. Expect exact
`CURRENT_SOURCE_UNAVAILABLE` after current authorization/recovery-resource admission,
before business evaluation or physical/streamed acquisition. No durable outcome or reserved submitted identity; prior U/A/evidence/
Master/business baseline stay unchanged. Client retains OP1/body (or OP3/body)
for recovery; this is not completion or a permanent absent/conflict certificate.
Without current permission/session/device/resource admission, unavailable source
cannot mask the existing authorization/admission denial. Neither denial nor deferral
authorizes physical/streamed acquisition, fresh activation effects or protected
source-result delivery. Bounded input or internal prerequisite/source inspection
needed to determine resource admission is not that acquisition and is not separately
prohibited by this contract; inspection alone supplies no authority or accepting
source proof. Current/original result delivery stays on its existing protected
routes; broader revoked-result disclosure remains undecided.
Restart after DEFER-U, restore genuine source, retry original OP1/body: success
`branch.activity.initial_activated`, one original/current record and revision1.
Already recorded OP1 success/conflict uses IAA-007/008 before fresh source prep.
A missing candidate on active A cannot produce a durable already-active certificate.
Observe the declared deferral order and lack of physical/streamed acquisition
through the genuine qualified boundary; distinguish bounded admission-prerequisite
inspection from acquisition or protected public delivery. Do not fail a case solely
because such inspection preceded resource admission. No accepting substitute.

### IAA-018 — Same authentic company publication independently activates B2

Layer L2/L3 real two-branch native persistence, L4 separately; N1/N2/N4/N5.
Sources INIT additive branch-scoping, ARCH §3.1/§§5–7, BLUE §2.2/§4.1,
TAX-07, OWN-01, Q-SEC-09, Q-DB-05.
After B1 applies P1, B2 remains unactivated until its explicit command. Use B2's
own pre-existing M2, E_B2/S_B2/admitted D_B2, policy21 and direct activity permission
to activate the **same exact authentic P1 bytes** under OP_B2.
Expect success `branch.activity.initial_activated` independently: B2 local applied/
storage revision1, company revision7, same P1/F1/CAFE+RESTAURANT, B2 actor/operation/
policy21 and T2. B1 remains exact. Totals: two branch-scoped active records and two
successful originals; no company-wide consumed-publication claim, inherited branch
account authority, cloned key/device identity or new Master appointment.
Each branch's business deltas remain zero. Restart/retry each original independently
without cross-branch result/evidence substitution. Native M1/M2 proof and T1/T2
remain genuine fixture prerequisites.

## Execution bounds and open fixture bindings

Plan shared L1 targets and each applicable production native/storage path on
Windows, macOS, Android, iPhone and iPad. Local N1/N2 provisioned operation,
N3 disconnection, N4 duplicate/race/lost response, N5 process/storage/OS failure
and N7 permission/publication variants are distinct run records. Physical devices/
OS recovery are not established by JVM or simulator evidence. Central-dependent
authentication/verification remains held; no fake central administrator is supplied.

Before execution independently bind and freeze: genuine signed same-/other-company
native fixtures; original native successful/refusal/history/restart proof; real
production adapters for the declared v1 names and resource admission; trusted
native recording times T1/T2; production driver and
consistent read snapshot; and the separate workflow prerequisites. Native-generated
identities may bind symbols; they cannot weaken assertions or replace original trust.

Unanswered owner policies remain branch-disable/draining and broader original-result
disclosure after permission revocation. No profile replacement/channel transition,
new activation payload/native-proof wire shape, extra error spelling or accepting
native substitute is invented. Local revision1 and declared names/outcomes are now
publicly bound; native/clock composition remains unbound. All 18 cases remain NOT RUN.
