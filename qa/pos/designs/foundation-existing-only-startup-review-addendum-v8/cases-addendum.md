# E3-002 review addendum v8 — Cases

**Status:** frozen supplemental specification; every runtime case and variant is **NOT RUN**.
**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state qualification plus
deterministic L5-style failure/race scheduling under controlled public ports. This is not
L2/L3/L4/L6 and makes no persistence, native, RPC, installed-device or owner-acceptance
claim.

**Supplemental only.** These cases add refresh, thrown-native-open retirement and
provisioner-ingress coverage. They do not replace, renumber or alter any v3,
v3-errata-v1 or accepted v3-errata-v2 case, variant, fixture or expectation. The ten
v3/v1 files are immutable. The accepted v3-errata-v2 is pinned at
`7073fa14331815c3573bf136c1c58fd9b2ffbd1c` (head
`fe849297fb3c97908ab6b803cc4e3f2981faf532`). The v1 and v2 addenda are preserved as frozen local proposals and are not effective
through cross-reference. This v8 preserves the 11 cases and 52 variants while correcting
the v7 findings. V7 was **NOT ACCEPTED**; its bytes and review are preserved.

**Machine inventory:** `inventory.json` (11 cases / 52 variants). **Fixtures:** `fixtures.json`.
**Static check:** `validate.py`; actual output `static-result.txt`. **Pins:**
`predecessor-pins.json`. **Corrections:** `corrections-v8.md`. If this file and the machine
inventory disagree, the specification is invalid; fail closed and do not choose the more
convenient text.

## 0. Common rules

These rules apply to every case. A case states only its deltas. Inherited H-01–H-14 from
v3 as corrected by v1 remain in force for real objects, controlled ports, observation log,
failure release/join, presentation privacy and freeze. The following rules are additive
and replace the corresponding historical supplemental proposal rules.

### RA3-H-01 — Precedence and status

1. Original requirements and the supplied behavior-only contract remain authoritative.
2. The immutable v3 and v3-errata-v1 remain effective for their scope.
3. The accepted v3-errata-v2 is effective at the pinned accepted bytes; this addendum does
   not amend it and only restates the custody facts it uses.
4. The historical v3-errata-v2 proposal at `3cfeefe7` is preserved as provenance. It is not
   effective and no expectation is derived from its unmerged state.
5. The v1 addendum is a frozen local proposal, not an effective merged specification.
6. This addendum is supplemental. If a supplemental expectation conflicts with a
   predecessor, the predecessor remains effective and this addendum case is invalid.
7. Every case and variant is `NOT RUN` until separately executed after lead review.

### RA3-H-02 — Same-original identity

The refresher's original installation is the stored canonical RUN record plus the retained
native binding, compared over all twelve ordered coordinates: `allocation`, `organization`,
`company`, `branch`, `installation`, `assignment`, `device`, `storage_instance`,
`storage_key`, `pepper_key`, `target_signing_key`, `first_actor`. Any opened target must
expose the same twelve values through `materialAtOpen.coordinates`; any retained binding
must agree; any opened Master must be `OPERATIONAL`; any connected Client must report
`isCurrent() == true`. The setup company is non-null. `definition` and `receipt` are
independently nullable and are not identity or readiness predicates.

### RA3-H-03 — Refresh admission and settlement

`refreshOriginalStatus(): Unit` is an explicit user action, not automatic startup. Its
immediate return is not settlement. The test must positively bind the actual finite refresh
execution Job/Deferred or a terminal production-facing completion event. A second refresh
issued while one is in flight is refused or coalesced; it must not create a second target
acquisition, second native owner or second publication. If no real settlement binding
exists, the affected variant is `UNVERIFIED-SETTLEMENT`, not PASS.

### RA3-H-04 — Refresh is not retirement; two positive modes

Refresh may retain the current published Client, or close the current Client and, if
same-original revalidation requires it, close the current Master native lifetime and reopen
the same original. It must not stop, retire or `CLOSED` the branch. It must not create a
second concurrent native owner.

The two permitted positive modes are:

- `REUSE_CURRENT_PUBLICATION`: the existing published Client remains the same current
  Client. No target/Master acquisition, close, withdrawal or new publication occurs.
- `CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL`: the old Client close returns `Unit`; if the
  old Master is closed before reopening, `quiesceAndClose()` returns `true`; the same
  original target/Master/Client is opened; the exact returned current Client is published
  under one captured owner. No overlap.

A safe refusal before any destructive close is also permitted. Requirements do not require
a close-first order. The test freezes the resulting identity/effects, not an implementation
order.

### RA3-H-05 — Positive refresh verification core

A pure cached-UI repaint is not "verify the same original installation again". A positive
refresh in either mode must freshly observe all of:

1. **record**: a canonical RUN read that still identifies the same original and is not
   STOP or a foreign RUN; a read throw or changed record is a refusal;
2. **binding**: `readOriginalNativeBinding()` returns `Retained(material, binding)` and the
   binding agrees on all twelve coordinates; `Unresolved` or a throw is a refusal;
3. **currentness**: the Client the refresh presents as connected reports
   `isCurrent() == true`; `false` or a throw is a refusal.

Mode `REUSE_CURRENT_PUBLICATION` applies the core to the existing published Client and adds
no acquisition or publication. Mode `CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL` additionally
requires matching `materialAtOpen.coordinates`, an `OPERATIONAL` Master, a non-null current
returned Client, and exactly one live publication at settlement under RA3-H-06.

A setup read is optional. If entered, its company is non-null; `definition` and `receipt`
may be any of the four combinations; a throw is a refusal. If the setup boundary is not
entered, the positive core stands but `FRESH-NULLABLE-READ-NOT-EXERCISED` is recorded and no
fresh-nullable coverage is claimed. If a mode-specific native/setup failure boundary is not
entered, the variant records `BOUNDARY-NOT-EXERCISED`; one unrelated fresh read never counts
as coverage of that boundary.

### RA3-H-06 — Publication accounting and order

`publishClient(owner, client)` and `withdrawClient(owner)` return `Unit`; exceptions are
uncertainty, not proof of no effect. The test captures every exact owner token it sees.

- In `REUSE_CURRENT_PUBLICATION`, the existing publication remains; no second publication
  or withdrawal is made.
- In `CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL`, a replacement publication is allowed only
  after the old Client close returns `Unit` and `withdrawClient(oldOwner)` returns
  `Unit`.
- At settlement exactly one live publication exists. Overlapping publications, a second
  token while the old token is still active, duplicate publication and publication after
  retirement are forbidden.
- A withdrawal throw is recorded as unconfirmed; it cannot be counted as withdrawal and no
  replacement is published while it is unconfirmed.

The action precedes its fresh observations and any action-caused old-owner closes.
Those observations and closes are unordered except for actual resource dependencies.
Old Client close Unit and old publication withdrawal Unit precede replacement publication;
an old Master close true precedes any replacement native-owner acquisition. Required
verification precedes any positive publication or connected claim. Settlement follows
verification and all entered closes/withdrawals/publication; final presentation follows
settlement. No global observations-before-close order is required.

### RA3-H-07 — Thrown call versus native custody

A throw terminates that call's in-flight state; it cannot be awaited forever and is not a
pending close. But a throw proves no returned value, not native absence, transfer or
closure. `openMaster` throwing leaves the target `HELD_TRANSFER_UNKNOWN`: it may still own
the native lifetime or may have transferred to an unreturned Master. `connectClient`
throwing leaves the known Master as native owner and the Client as
`CLIENT_CUSTODY_UNKNOWN`: a partial native child may exist. No public transfer-status field
is supplied, and no public handle exists for an unreturned child.

### RA3-H-08 — Client custody and currentness

After a thrown `connectClient`, the exact returned Master is closed at most once through
`quiesceAndClose()`. `true` confirms that Master's native lifetime, `false`/throw/pending do
not. The unknown Client outcome is accounted separately; the test must not invent a Client
handle, require an unsafe close of an unreturned child, or infer safe absence from the
throw, a missing handle, a cleared UI or Master `true`.

A returned Client whose `isCurrent()` throws is `CLIENT_CURRENTNESS_UNKNOWN`. A throw never
establishes `true`; the Client is not published and no positive connected claim is made. Its
returned handle may be closed at most once; `Unit` confirms that Client's own lifetime and a
throw/pending is unresolved. No exception taxonomy or new setup fallback is required.

### RA3-H-09 — Provisioner holder scope, owner correlation and denial domains

The provisioner family uses a separate holder/one-owner regression. A provisioner is
acquired only through `suspend openProvisioner(originalOnly = true)`, returning
`Opened(provisioner)` or `Unavailable(reason: SelfOwnedInstallationFailureV1)`. No
simultaneous published Master/Client is required; no new company, setup, installation,
acknowledgement, enrollment or login is permitted. The test captures the exact provisioner
and the exact `provisioner.companyAuthority` object.

For P1–P3, a positive retained-authority precondition must actually observe `provisioner.inspect()` as
`Enrolled(company, originalAction?, originalGrantRetained)` with the arranged original
company/action and grant state. `Unenrolled` is not proof of historical absence or
installability; `FoundingPending(action)` is not permission to fabricate an original action
or resume it; `Unavailable(reason)` blocks the holder. The exact company authority is
inspected through `inspectCompanyAuthority()` and `readOriginalCompanyAndHeadAction()`
returning `LocalCompanyAuthorityResult<T>` (`Value` or `Unavailable`); the actual result is
recorded, and it is never used to choose an ID, generate a key or replace a credential. An
inspection throw is uncertainty, not a positive holder. A non-positive inspection cannot satisfy the P1–P3 Enrolled precondition or authorize
new setup/company/enrollment. Any actually returned Opened owner still receives denial
and close on retirement, with actual outcomes recorded. Inspection never erases ownership.
For P4, exact late Opened capture establishes the returned owner; no Enrolled or authority
inspection is required after retirement and no inspection may delay ingress denial/close.

`provisioner.denyNewIssuance()` and
`provisioner.companyAuthority.denyHeadIssuance()` are separate ingress-denial operations;
no supplied declaration says either replaces the other. A denial is an immediate bounded
denial only: it is not durable withdrawal and not proof that native handles closed.
`provisioner.close()` is caller-cancellation-independent; cancelling a test waiter does not
stop the owned close or release custody prematurely. The positive case enters both on
the exact owner. If either domain is not entered, that domain is
`INGRESS-DENIAL-UNVERIFIED`, not PASS. A denial throw is uncertainty, not proof of no
effect; that exact call is not retried. `provisioner.close()` returns suspend `Unit` and is
entered at most once on the exact provisioner. An `Opened(provisioner)` returning after
retirement is captured, denied and closed once without publication or replacement.

**Binding obligation.** The executor must construct the holder through the declared
existing-only public entrypoint. If the execution revision exposes no such acquisition, the
provisioner family is `UNVERIFIED-PROVISIONER-BOUNDARY`; no constructor is widened and no
synthetic owner is created. That block does not block the refresh or thrown-open families.

### RA3-H-10 — Owner accounting and forbidden effects

Every returned target, Master, Client, provisioner or publication token receives exactly
one disposition: `NATIVE_OWNER`, `TRANSFERRED`, `HELD_TRANSFER_UNKNOWN`,
`CLIENT_CUSTODY_UNKNOWN`, `CLIENT_CURRENTNESS_UNKNOWN`, `PROVISIONER_RESOURCE_OWNER`,
`PUBLICATION_OWNER`, `NO_HANDLE` or `NO_OWNER`. No reference disappears. No retry of a
throw/false/pending/uncertain descriptor; no duplicate close; no replacement while custody
is unconfirmed; no publication after retirement; no production launch-hint write. Where the
real Master/Client boundaries expose `denyNewWork`, actual ingress-denial calls are recorded;
no exact count or order is invented.

`fixtures.json.forbidden_effects` applies in every variant, including no
company/provisioner/installation creation, no setup-definition repair, no acknowledgement,
no enrollment, no login, no credential/key generation and no pending-write recovery. A
missing real hook is `REVIEW-IF-ABSENT`/`UNVERIFIED`, never a reason to widen a constructor
or add an inert probe.

### RA3-H-11 — Failure release and teardown

On any assertion failure, record the failure, release every gate, cancel only test waiters,
join every worker and preserve the actual ownership ledger. Teardown adds no production
retry, close, withdrawal or confirmation and never relabels the variant PASS. If a worker
cannot be joined, record a harness failure; do not report CLOSED.

### RA3-H-12 — Outcome classes

| Class | Meaning |
| --- | --- |
| `REFRESH_SAME_ORIGINAL` | Refresh settled positively; final state is the same original installation; no different publication/new setup; any entered old Client/Master close confirmed; exactly one live publication |
| `REFRESH_REFUSED_ACCOUNTED` | Refresh did not succeed; no changed/different publication; old lifecycle preserved or its close/uncertainty accounted; branch master not retired |
| `REFRESH_REFUSED_RETIRED` | Refresh refused because retirement was pending or CLOSED; no acquisition/publication; retirement state unchanged |
| `RETIRED_CLOSED` | Every actual current resource owner close confirmed, transfer accounting recorded where a transfer exists (explicit NOT_APPLICABLE_NO_TRANSFER otherwise) and independent normal retirement `Deferred<Unit>` completion observed |
| `RETIRED_UNRESOLVED` | At least one current owner/native or unknown custody remains unconfirmed, or a required ingress denial is unverified; no false CLOSED |

`UNVERIFIED-SETTLEMENT`, `UNVERIFIED-PROVISIONER-BOUNDARY`, `BOUNDARY-NOT-EXERCISED` and
`FRESH-NULLABLE-READ-NOT-EXERCISED` are verification/diagnostic statuses, not PASS classes.

### RA3-H-13 — Freeze

Every case and variant remains `NOT RUN`. No fixture or expectation is fitted to observed
implementation behavior. A true contract correction requires a new separately versioned
design; this file is not edited after integration.

### RA3-H-14 — Presentation admission and existing-only UI commands

`LocalSetupController` is a UI command surface, not native proof or employee authority.
Every mutation rechecks the retained native action; a review ID only rejects stale UI.
`resumePresentation()` is the explicit presentation-resume action, and the test establishes
the visible/action-admitted precondition only through that genuine user action. Automatic
reconnect/startup must not unlock private presentation. `lockPresentation()` locks
presentation without cancelling native work or closing the branch Master.

No test setter, private-state injection or direct UI-state write is permitted. The test
invokes the genuine controller command; it does not synthesize a review ID, bypass the
retained-native-action check or write UI state. No presentation action grants native
authority or an employee session. `inspectOriginalCompany()`
is existing-only P1 authority/pre-target recovery and is never a creating factory on missing
files; it may confirm the original company precondition. A retiring or closed lifecycle must
refuse `resumePresentation()`/`inspectOriginalCompany()` or remain locked; that refusal is
recorded before any refresh/retirement refusal.

### RA3-H-15 — Terminal retirement and conditional outcome selection

1. A scripted `Unit`/`true` close confirms that exact owner's close. A throw/false/pending
   close does not. A held close is a **checkpoint**: it is an entered call that has not
   returned, and it must then return its scripted outcome. Pending is never terminal
   `RETIRED_CLOSED` and never terminal `RETIRED_UNRESOLVED`.
2. `RETIRED_CLOSED` requires every actual current-owner confirmation, actual transfer
   accounting or `NOT_APPLICABLE_NO_TRANSFER`, publication withdrawal or positive absence
   (or `PUBLICATION_NOT_APPLICABLE_RECORDED` for a holder with no publication), and actual
   normal independent `Deferred<Unit>` completion. A normal Deferred alone does not confirm
   an owner.
3. `RETIRED_UNRESOLVED` is primary-only in this addendum. It requires an exact actual
   unconfirmed current owner, native/custody item or denied/unverified ingress item already
   present in the row's script. A checkpoint, hypothetical failure, missing observation,
   second owner/publication that does not exist or normal Deferred is not a terminal
   unresolved outcome.
4. Only the eight R3 positive boundary/setup non-entry variants carry a conditional
   alternate. Selection requires the actual mode, the full positive
   record/binding/currentness core, the old-owner ledger, finite settlement and the observed
   non-entry. The alternate must not claim the unentered boundary.
5. No alternate may waive a scripted result, common admission/privacy/identity/mode/owner/
   gate/refusal/forbidden-effect evidence or normal Deferred settlement. A script/result
   mismatch is a failure, not an alternate.

## 1. Refresh after an existing-only reconnect

**Precondition for this family:** a positive existing-only reconnect has already published
the original Client under the canonical RUN record. The user then invokes the explicit
`refreshOriginalStatus()` action. This family does not test new setup, initial admission or
automatic startup.

### E3RA-R1 — Refresh after reconnect preserves all four nullable original-detail combinations and verifies the same original

**Requirement:** C9; CONTRACT-REFRESH; CONTRACT-PUBLICATION; RA3-H-02–RA3-H-06. Sources:
`ARCH-1.14`, `ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`, `ARCH-23`, `DOMAIN-2.1`,
`ACCEPTANCE-REL-07`, `ACCEPTANCE-UX-04`, `TEST-PLAN-5`.

**Arrange.** Canonical RUN record unchanged; target/binding match; Master `OPERATIONAL`;
the original Client is current and published. `readOriginalSetup()` returns the variant's
non-null setup with company present and the named definition/receipt combination. Variant
V05 starts from present/present and the refresh setup read, if entered, returns both-null.
No retirement has been requested. No test-side owner close is arranged. Automatic
reconnect left presentation locked/private; the test invokes the genuine
`resumePresentation()` user action and, where used, `inspectOriginalCompany()`. No test
setter or private-state injection is used. Presentation is visible/action-admitted; no
native authority or employee session is granted.

**Sequence.**

1. Confirm the initial published state, the exact installed identities and the current
   Client.
2. Record `G-REFRESH-SETTLED` binding (real finite execution Job/Deferred).
3. Call `refreshOriginalStatus()` once.
4. Observe the actual positive mode: `REUSE_CURRENT_PUBLICATION` or
   `CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL`. The fixture does not choose the mode.
5. Observe the fresh record read, retained-binding read, currentness observation, any setup
   read, any old-owner close/withdrawal, any publication and the final presentation.
6. Snapshot the custody ledger and record bytes.

**Expected.**

- Refresh is admitted once. Immediate `Unit` return is not settlement; the bound execution
  must finish and be observed. If no binding exists, `UNVERIFIED-SETTLEMENT`, not PASS.
- Fresh record read: same stored record, not STOP/foreign; no hint write. Fresh retained
  binding: all twelve values agree. Currentness: `isCurrent() == true` on the presented
  Client. Company non-null if setup is read. All four definition/receipt combinations are
  positive; V05 proves a fresh re-read only if the setup boundary is entered, otherwise
  `FRESH-NULLABLE-READ-NOT-EXERCISED`. Nullable fields are never repaired or fabricated.
- Mode A: the existing published Client remains current and published; no target/Master
  acquisition, close, withdrawal or second publication occurs.
- Mode B: the old Client close returns `Unit`; the old Master is either reused (no second
  native owner) or closed with `quiesceAndClose() == true` before a new Master open; then the
  same original target/Master/Client is opened; target coordinates and binding agree; the
  exact returned current Client is published under one captured owner; exactly one live
  publication exists at settlement. No overlap.
- Presentation admission is explicit: the test establishes the visible/action-admitted
  precondition only through `resumePresentation()`; automatic reconnect did not itself
  admit or unlock private presentation. If `lockPresentation()` is entered, native work
  continues and the Master stays open; if not entered, `LOCK-NOT-EXERCISED`.
  `inspectOriginalCompany()` did not create setup or authority; no employee session or
  native authority is granted.
- Final `VIEW-REFRESH-PUBLISHED`; connected state is the same original installation. No
  employee session, private unlock, secret exposure or authority claim. Any withdrawal uses
  the exact captured owner; a throw is not confirmation and is not retried.
- No new setup, installation, acknowledgement, enrollment, login, recovery write,
  credential generation or provisioner/company creation. No retirement/stop state is
  produced. Zero production hint writes. Record bytes are unchanged.

**Forbidden.** Different installation, changed coordinates/binding, cached nullable gate,
second concurrent native owner, overlapping/duplicate publication, publication before
required observations, retirement during refresh, new setup, hint write, employee
session/unlock.

**Partial order.** initial publication → refresh action → [mode A: fresh record/binding/
currentness observations in any order → retain current publication] or [mode B: fresh
observations and the old Client close in either order; optional old Master close true; reopen
the same original; withdraw the old publication with Unit; publish the exact current Client]
→ settlement → final presentation. The only required orders are: old Client close and
withdrawal precede any replacement publication; required observations precede any positive
claim; settlement follows publication.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-R1.V01-SETUP-PRESENT-PRESENT` | setup=`SET-PRESENT-PRESENT` | `REFRESH_SAME_ORIGINAL` |
| `E3RA-R1.V02-SETUP-DEF-NULL-RECEIPT-PRESENT` | setup=`SET-DEF-NULL-RECEIPT-PRESENT` | `REFRESH_SAME_ORIGINAL` |
| `E3RA-R1.V03-SETUP-DEF-PRESENT-RECEIPT-NULL` | setup=`SET-DEF-PRESENT-RECEIPT-NULL` | `REFRESH_SAME_ORIGINAL` |
| `E3RA-R1.V04-SETUP-BOTH-NULL` | setup=`SET-BOTH-NULL` | `REFRESH_SAME_ORIGINAL` |
| `E3RA-R1.V05-SETUP-CHANGED-TO-BOTH-NULL` | setup=`SET-TRANSITION-TO-BOTH-NULL` | `REFRESH_SAME_ORIGINAL` |

### E3RA-R2 — Refresh refuses changed, unavailable, denied or thrown retained binding

**Requirement:** CONTRACT-REFRESH; CONTRACT-PUBLICATION; RA3-H-02–RA3-H-05. Sources:
`ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`, `DOMAIN-2.1`, `ACCEPTANCE-REL-01`,
`ACCEPTANCE-REL-07`, `TEST-PLAN-5`.

**Arrange.** Same precondition as R1. The retained-binding read is required in both positive
modes. It returns a retained value that differs from the stored original at exactly one of
the twelve coordinates (V01–V12), or `Unresolved(unavailable)` (V13),
`Unresolved(denied/role refused)` (V14), or throws (V15). The target may open with matching
coordinates; the binding disagreement must still stop progression. No test-side owner close
is arranged.

**Sequence.** initial publication → `refreshOriginalStatus()` → fresh record and
retained-binding observations (no fixed order) → mismatch/refusal → no changed publication →
final state → settlement.

**Expected.**

- The binding read is actually entered; if it is not, the variant fails the required
  verification core (`NO-BINDING-VERIFICATION`), not a valid refusal.
- No `openMaster`, `connectClient` or replacement `publishClient` proceeds on the
  changed/refused binding. No changed or different installation is published, and no new
  setup/enrollment/recovery fallback occurs.
- If the action closed the old Client, that close is recorded. If it also entered an old-
  Master close, `quiesceAndClose() == true` is required for a clean refusal. An old
  Client/Master close that throws or is pending is unconfirmed and cannot be reported as a
  successful refresh; no replacement occurs while it is unconfirmed.
- The branch is not retired/CLOSED by the refresh. A failure does not stop or replace the
  original authority.
- For V13/V14, the actual opaque reason is recorded; no guessed native error taxonomy or
  forged capability. For V15, the throw is recorded and not retried.
- Final presentation `VIEW-REFRESH-CONDITIONAL`: privacy invariants hold; navigation/lock/
  connection are recorded actual; if connected, it is the same original, never the changed
  one. No hint write; record bytes unchanged; refresh admitted once with bound settlement.
- `REFRESH_REFUSED_ACCOUNTED` in every variant. The test records which refusal mode
  production used; it does not require one.

**Forbidden.** Publication/connection to the changed installation, new setup, master
retirement, retry of the throw, guessed error code, old-Client replacement while its close
is unconfirmed, overlapping native owner, duplicate/overlapping publication, hint write.

**Partial order.** refresh action → binding observation → mismatch/refusal or throw. Any
action-caused old close/withdrawal is accounted without a required order relative to the
observation. No changed publication → refusal settlement. Binding refusal precedes any
Master/Client event.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-R2.V01-BINDING-CHANGED-01-ALLOCATION` | binding=`BND-CHANGED-01` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V02-BINDING-CHANGED-02-ORGANIZATION` | binding=`BND-CHANGED-02` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V03-BINDING-CHANGED-03-COMPANY` | binding=`BND-CHANGED-03` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V04-BINDING-CHANGED-04-BRANCH` | binding=`BND-CHANGED-04` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V05-BINDING-CHANGED-05-INSTALLATION` | binding=`BND-CHANGED-05` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V06-BINDING-CHANGED-06-ASSIGNMENT` | binding=`BND-CHANGED-06` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V07-BINDING-CHANGED-07-DEVICE` | binding=`BND-CHANGED-07` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V08-BINDING-CHANGED-08-STORAGE_INSTANCE` | binding=`BND-CHANGED-08` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V09-BINDING-CHANGED-09-STORAGE_KEY` | binding=`BND-CHANGED-09` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V10-BINDING-CHANGED-10-PEPPER_KEY` | binding=`BND-CHANGED-10` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V11-BINDING-CHANGED-11-TARGET_SIGNING_KEY` | binding=`BND-CHANGED-11` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V12-BINDING-CHANGED-12-FIRST_ACTOR` | binding=`BND-CHANGED-12` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V13-BINDING-UNAVAILABLE` | binding=`BND-UNAVAILABLE` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V14-BINDING-DENIED` | binding=`BND-DENIED` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R2.V15-BINDING-THROW` | binding=`BND-THROW` | `REFRESH_REFUSED_ACCOUNTED` |

### E3RA-R3 — Refresh refuses target, Master, Client, currentness and setup failures without fallback

**Requirement:** CONTRACT-REFRESH; CONTRACT-THROW; C9; RA3-H-02–RA3-H-08. Sources:
`ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`, `DOMAIN-8`, `ACCEPTANCE-REL-07`, `TEST-PLAN-5`.

**Arrange.** Same precondition as R1. The refresh path may be either positive mode. The
test scripts the named failure at its actual public boundary. Mode-specific boundaries
(`openTarget`, `openMaster`, `connectClient`) are entered only by
`CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL`; in `REUSE_CURRENT_PUBLICATION` they are not
forced. `readOriginalSetup` is optional in either mode. V06 arranges `isCurrent() == false`
on both the current published Client and any returned Client, so it refuses in either mode.
V10 arranges a thrown `isCurrent()` on both, so it refuses in either mode.

**Sequence.** initial publication → `refreshOriginalStatus()` → fresh record/binding
observations → optional setup/native boundary → named failure → custody/presentation
checkpoint → no changed publication → bound settlement → refusal snapshot.

**Expected.**

- Required core for a positive outcome (including the alternate reuse outcome): record
  read, binding read and currentness observation are entered. A named failure that occurs
  before those observations must record the actual entered boundary and must not claim a
  positive outcome; the test does not demand a positive core before a failure. A missing
  observation that the selected path claims to have performed is
  `CORE-OBSERVATION-MISSING`, not a valid refusal.
- If the named mode-specific boundary is entered, the variant refuses:
  `REFRESH_REFUSED_ACCOUNTED`. If it is not entered and the reuse core is positive, the
  variant records `BOUNDARY-NOT-EXERCISED` and is `REFRESH_SAME_ORIGINAL`; that boundary's
  coverage is **not** claimed. This is the only mode-specific boundary alternate and
  applies only to V01–V05 and V07–V08; V09 has the separate optional-setup alternate.
- V06: `isCurrent() == false` is observed after the Client presentation point and before
  any publication; the returned Client is accounted; `REFRESH_REFUSED_ACCOUNTED`.
- V10: the thrown Boolean is recorded; it never establishes `true`; the returned Client is
  `CLIENT_CURRENTNESS_UNKNOWN`; no publication or positive connected claim; the returned
  handle is closed at most once; a close throw/pending is unresolved;
  `REFRESH_REFUSED_ACCOUNTED`.
- No publication of a new or different Client. No new setup/install/ACK/enrollment/
  recovery/login, no provisioner/company creation, no hint write.
- If the action closed the old Client, that close is recorded; any entered old-Master close
  is recorded and `true` is required for a clean refusal. An unconfirmed old close cannot
  yield a positive refresh. No overlapping native owner. The branch is not retired/CLOSED;
  a failed refresh may leave it disconnected, but its original authority is not replaced.
- Target failures return no target handle; native acquisition/custody is unknown without a documented absence guarantee. Master `Unresolved`/throw after a returned target
  leaves the target `HELD_TRANSFER_UNKNOWN`; no Master close is fabricated; any optional
  target close is a handle-only diagnostic and is never native confirmation.
- Non-operational Master is observed exactly; no Client connect/publication.
- Null Client does not trigger alternate enrollment. A throwing Client leaves
  `CLIENT_CUSTODY_UNKNOWN`; the known Master is accounted separately; no unsafe Client close
  is required and no safe absence is inferred.
- A thrown setup read remains distinct from definition/receipt null and has no fallback.
  Its exception is recorded without inventing an error taxonomy.
- Final `VIEW-REFRESH-CONDITIONAL` with actual connection state; the branch master is not
  retired.

**Forbidden.** New setup/fallback, publication, master retirement, fabricated target/Master/
Client close, alternate enrollment, retry of a throw, overlapping owner, duplicate/
overlapping publication, guessing a currentness result from a throw, hint write.

**Partial order.** refresh action → the entered observations/boundary → named failure or
positive core. Any action-caused old close/withdrawal is accounted without a required order
relative to the observations. No changed publication → refusal or positive settlement. No
Master/Client event follows a failed target/binding gate.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-R3.V01-TARGET-UNRESOLVED` | native=`R-NAT-TARGET-UNRESOLVED` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V02-TARGET-THROW` | native=`R-NAT-TARGET-THROW` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V03-MASTER-UNRESOLVED` | native=`R-NAT-MASTER-UNRESOLVED` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V04-MASTER-THROW` | native=`R-NAT-MASTER-THROW` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V05-MASTER-NONOPERATIONAL` | native=`R-NAT-MASTER-POLICY-HELD` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V06-CLIENT-STALE` | native=`R-NAT-CLIENT-STALE` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V07-CLIENT-NULL` | native=`R-NAT-CLIENT-NULL` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V08-CLIENT-THROW` | native=`R-NAT-CLIENT-THROW` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V09-SETUP-THROW` | setup=`R-NAT-SETUP-THROW` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R3.V10-CLIENT-CURRENTNESS-THROW` | native=`R-NAT-CLIENT-CURRENTNESS-THROW` | `REFRESH_REFUSED_ACCOUNTED` |

**Conditional alternates.** V01–V05 and V07–V08: if the named mode-specific boundary is not
entered and the reuse core is positive, the actual outcome is `REFRESH_SAME_ORIGINAL` with
`BOUNDARY-NOT-EXERCISED`; the named failure coverage is not earned. The alternate requires
`BOUNDARY_NOT_ENTERED_OBSERVED`, the full positive core, the old-owner ledger, the actual
mode and finite settlement. V09: if the optional setup read is not entered and the positive
core holds in either mode, the actual outcome is `REFRESH_SAME_ORIGINAL` with
`SETUP-READ-NOT-EXERCISED`, requiring `SETUP_BOUNDARY_NOT_ENTERED_OBSERVED` and the same
positive common evidence. V06 and V10 have no alternate because currentness is required in
both modes. These eight are the only conditional alternates in this addendum; no
`RETIRED_UNRESOLVED` alternate exists.

### E3RA-R4 — Refresh rechecks the changed record and joins retirement during a held binding verification

**Requirement:** CONTRACT-REFRESH; CONTRACT-PUBLICATION; RA3-H-03–RA3-H-06. Sources:
`ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`, `ACCEPTANCE-REL-07`, `TEST-PLAN-5`.

**Arrange.** Same precondition as R1. The actual positive mode may be either. The retained-
binding read is held at `G-REFRESH-BINDING`, a public boundary required in both modes. In
V01/V02 the test mutates the stored hint to STOP or a well-formed one-position foreign RUN
before release. In V03 the record read throws. In V04 the test calls
`requestRetirement(false)` while the binding read is held.

**Sequence.** initial publication → `refreshOriginalStatus()` → binding read enters/held →
named mutation/retirement → release → late record/currentness result → fresh record read
after release and before publication → no stale publication → settlement.

**Expected.**

- V01–V03: zero replacement `publishClient` after the mutation/read failure. A fresh record
  read after the held boundary must observe the mutation or throw; the test mutation is
  logged `actor=TEST`, read-back equals the mutated bytes, and production makes zero hint
  writes. No new setup, no fallback, no stale publication. In mode A the existing
  publication may remain, but no positive refresh is claimed; in mode B no new publication
  occurs. `REFRESH_REFUSED_ACCOUNTED`.
- If the action enters mode B and closes the old Master before reopening,
  `quiesceAndClose() == true` is required; false/throw/pending is unconfirmed and no
  positive refresh or publication occurs.
- V04: retirement wins while the binding read is held. The late record/currentness result
  is not published; any late returned current Client is captured and closed without
  publication. No `G-STARTUP-DRAIN` is required; the test observes the actual retirement
  operation, every actual current owner close and the independently awaited normal
  `Deferred<Unit>` completion. This variant arranges every confirmation. If all actual
  owners confirm, final `VIEW-RETIRED`; `RETIRED_CLOSED`. A held close is a checkpoint, not
  a terminal outcome; it must return its scripted confirmation. This scene has no
  `RETIRED_UNRESOLVED` alternate, because no terminal close/withdrawal failure is arranged.
- After retirement, `resumePresentation()`/`inspectOriginalCompany()` refuse or stay
  locked; no unlock, no setup creation and no authority.
- No publication after retirement; no replacement; no second acquisition; no hint write.

**Forbidden.** Publication after the mutation/retirement, cached pre-mutation record
publication, hint rewrite, new setup, replacement, overlapping owner, duplicate/overlapping
publication, forcing a startup-only drain, false CLOSED.

**Partial order.** initial publication → refresh action → binding read entered/held →
mutation or retirement → release → fresh record read / late Client capture → no publication
→ owner close outcomes → settlement. Any action-caused old close may occur before or after
the held read; it is recorded. No `G-REFRESH-CONNECT`, `G-REFRESH-VERIFY` or
`G-STARTUP-DRAIN` is required.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-R4.V01-HINT-STOP` | hold=`G-REFRESH-BINDING`; on_enter=`EV-SET-HINT-STOP`; release | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R4.V02-HINT-FOREIGN-RUN` | hold=`G-REFRESH-BINDING`; on_enter=`EV-SET-HINT-FOREIGN-RUN`; release | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R4.V03-RECORD-READ-THROW` | record=`REC-READ-THROW` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3RA-R4.V04-RETIRE-DURING-REFRESH` | hold=`G-REFRESH-BINDING`; on_enter=`EV-REQUEST-RETIREMENT`; release | `RETIRED_CLOSED` |

### E3RA-R5 — Refresh is single-admission and refuses while retiring or closed

**Requirement:** CONTRACT-REFRESH; RA3-H-03; RA3-H-10. Sources: `ARCH-4.1`, `ARCH-18.1`,
`ARCH-18.5`, `ACCEPTANCE-REL-06`, `ACCEPTANCE-REL-07`.

**Arrange.** Variant 1 holds the first refresh at `G-REFRESH-BINDING` and issues a second
refresh while the first is in flight. Variant 2 holds a current-owner close at
`G-CLOSE-OWNER` with retirement pending; the test invokes `resumePresentation()` and
`inspectOriginalCompany()` as genuine user actions and records the retiring refusal/lock,
then issues refresh. Variant 3 has retirement already `CLOSED`; the same explicit
resume/inspect actions refuse or remain locked, then refresh is issued.

**Sequence.** named state → second refresh or retirement pending/closed → refusal
checkpoint → release → first operation/retirement settles → final snapshot.

**Expected.**

- V01: exactly one refresh operation is admitted; the second adds zero `openTarget`, zero
  publication and no owner alias. The first settles positively as `REFRESH_SAME_ORIGINAL`
  in whichever mode it entered; final same original connected; no retirement. If the second
  is coalesced rather than refused, it still adds no acquisition/publication.
- V02: refresh is refused; no acquisition/publication/close; the explicit presentation
  resume/inspection is refused or stays locked because retirement is pending; the held
  owner close is released, every current owner confirms, independent normal
  `Deferred<Unit>` completion is observed, final `VIEW-RETIRED`, `RETIRED_CLOSED`. The held
  close is a checkpoint and returns its scripted confirmation; no post-retirement refusal
  or terminal close failure is arranged, so this scene has no `RETIRED_UNRESOLVED`
  alternate.
- V03: refresh is refused; zero acquisition/publication/close; the explicit presentation
  resume/inspection is refused or stays locked because the lifecycle is `CLOSED`; the
  lifecycle remains `CLOSED`; `REFRESH_REFUSED_RETIRED`.
- No replacement, no retry, no hint write, no new setup.

**Forbidden.** Second acquisition/publication from a repeat refresh, refresh resurrecting a
retiring/closed lifecycle, duplicate close, replacement, false CLOSED.

**Partial order.** named state → refusal checkpoint → release → first operation or
retirement completion → final presentation. The repeat is issued only at the positive
checkpoint, never by elapsed time.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-R5.V01-REPEAT-REFRESH-IN-FLIGHT` | hold=`G-REFRESH-BINDING`; on_enter=`EV-REPEAT-REFRESH`; release | `REFRESH_SAME_ORIGINAL` |
| `E3RA-R5.V02-REFRESH-DURING-RETIREMENT` | hold=`G-CLOSE-OWNER`; on_enter=`EV-REFRESH`; release | `RETIRED_CLOSED` |
| `E3RA-R5.V03-REFRESH-AFTER-CLOSED` | after_closed=`EV-REFRESH` | `REFRESH_REFUSED_RETIRED` |

## 2. Retirement after thrown native Master/Client opens

These cases start from the existing-only startup path. A native open has already thrown;
the question is what retirement may truthfully claim about custody. A throw is a settled
call, not a custody result.

### E3RA-B1 — Retirement after a thrown native Master open leaves target custody indeterminate

**Requirement:** CONTRACT-THROW; CONTRACT-CUSTODY; RA3-H-07; accepted v3-errata-v2 §1
findings 3/5/6 and §2.3 (target `HELD_TRANSFER_UNKNOWN`; no required target close). Sources:
`ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`, `ARCH-18.7`, `DOMAIN-8`, `ACCEPTANCE-REL-06`,
`ACCEPTANCE-UX-06`, `TEST-PLAN-5`.

**Arrange.** Canonical RUN; target/binding match; `openMaster(context)` is entered. In V01
it throws immediately and retirement follows positive failure settlement. In V02 retirement
is requested while the call is held and the call then throws. In V03 the throw occurs and
production enters an optional `target.close()` that returns `Unit`. No Master handle is
returned in any variant.

**Sequence.** target/binding → `openMaster` entered → [V02 retirement request] → throw
settles the call → no Master/Client/publication → `G-CUSTODY-INDETERMINATE` → optional
target close diagnostic (V03) → retirement settlement → final snapshot.

**Expected.**

- `openMaster` is attempted exactly once and the throw is recorded; after it the call is
  settled and is not treated as pending forever. The target must not be closed as a native
  owner while `openMaster` is in flight (V02).
- No Master handle exists. The target disposition is `HELD_TRANSFER_UNKNOWN`: transfer can
  be neither established nor excluded. No target-only CLOSED is permitted, and no Master
  close is fabricated.
- A target close entry is **not required**. If production enters one (V03), it is at most
  one optional diagnostic; `Unit`/throw is handle-only and never native-lifetime
  confirmation. V03 records `actual_target_close = NOT_ENTERED | UNIT | THROW`. Only an
  actual entry earns target-close coverage; an unentered boundary is
  `TARGET-CLOSE-NOT-EXERCISED`, not a policy failure and not PASS.
- No `connectClient`, `publishClient`, retry, replacement, new setup or hint write. No
  second acquisition.
- Retirement denies ingress, drains the now-settled open, and remains
  `RETIRED_UNRESOLVED`. The retirement `Deferred` actual observation (normal, exceptional
  or pending-at-observation) is recorded; normal completion alone is not CLOSED.
- After retirement, `resumePresentation()`/`inspectOriginalCompany()` refuse or stay
  locked; no presentation unlock, no setup creation and no employee session.
- Final `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED`; native close is unconfirmed. A production
  CLOSED report fails this frozen expectation.

**Forbidden.** Inferring no-transfer from the throw/missing Master/opaque reason; target-
only CLOSED; fabricated Master close; retrying `openMaster`; replacement/publication; hint
write; treating an optional target Unit as native confirmation.

**Partial order.** target open → `openMaster` → (V02 retirement request) → throw → no
Master/Client/publication → `G-CUSTODY-INDETERMINATE` → optional target close diagnostic →
final Deferred observation. No target native close before the throw.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-B1.V01-MASTER-THROW-IMMEDIATE-NO-TARGET-CLOSE` | native=`B-NAT-MASTER-THROW-IMMEDIATE`; target close not entered | `RETIRED_UNRESOLVED` |
| `E3RA-B1.V02-MASTER-THROW-AFTER-RETIREMENT` | native=`B-NAT-MASTER-THROW-HELD-RETIRE`; hold=`G-MASTER-OPEN`; on_enter=`EV-REQUEST-RETIREMENT`; release | `RETIRED_UNRESOLVED` |
| `E3RA-B1.V03-MASTER-THROW-OPTIONAL-TARGET-CLOSE-UNIT` | native=`B-NAT-MASTER-THROW-OPTIONAL-TARGET-UNIT`; target close optional | `RETIRED_UNRESOLVED` |

### E3RA-B2 — Retirement after a thrown native Client open keeps known Master and unknown Client custody separate

**Requirement:** CONTRACT-THROW; CONTRACT-CUSTODY; RA3-H-07; RA3-H-08; accepted
v3-errata-v2 §2.1 (Master is the current native owner; Client is an independent resource).
Sources: `ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`, `DOMAIN-8`, `ACCEPTANCE-REL-06`,
`ACCEPTANCE-UX-06`, `TEST-PLAN-5`.

**Arrange.** Canonical RUN; target/binding match; `openMaster(context)` returns
`Opened(master)` and the target reference is `TRANSFERRED`. `connectClient(master,
REOPEN_EXISTING)` is entered. In V01 it throws immediately and retirement follows failure
settlement; the exact Master close is scripted `true`. In V02 retirement is requested while
it is held and the call then throws; the exact Master close is scripted `true`. In V03 the
throw occurs and the known Master's `quiesceAndClose()` later throws. No Client handle is
returned in any variant.

**Sequence.** target → binding → Master opened → `connectClient` entered → [V02 retirement
request] → throw settles the call → no Client handle/publication → retirement → exact
Master close required at most once → final ledger/presentation.

**Expected.**

- `connectClient` is attempted exactly once with the exact Master and
  `REOPEN_EXISTING`; the throw is recorded and not retried. No alternative enrollment or
  recovery action, no second connect.
- The known Master is `MASTER_NATIVE_OWNER`; the target reference is `TRANSFERRED` and has
  no close obligation. `quiesceAndClose()` is **required** at most once on the exact Master.
  It is safe to close: the target was already transferred, the Master is the owner-
  attributed native lifetime, and no public fact makes a possible partial Client a reason
  to leave the Master open. `true` confirms the Master's native lifetime only;
  `false`/throw/pending does not.
- The Client disposition is `CLIENT_CUSTODY_UNKNOWN`: the throw proves no returned handle,
  not the absence of a partial native child. No Client close is fabricated or required; no
  safe absence is inferred from the throw, missing handle, cleared UI or Master `true`.
- No publication, replacement, new setup or hint write. Retirement drains the settled open.
- Overall `RETIRED_UNRESOLVED` in every variant. A normally completed retirement `Deferred`
  plus Master `true` does not prove unknown Client custody; production may not report
  CLOSED unless a documented public no-partial-Client observation exists (none is supplied,
  see Q-B2).
- After retirement, `resumePresentation()`/`inspectOriginalCompany()` refuse or stay
  locked; no presentation unlock, no setup creation and no employee session.
- Final `VIEW-UI-CLEARED-CLIENT-CUSTODY-UNKNOWN`; native Client custody/close is unconfirmed.

**Forbidden.** Inferring safe Client absence; requiring or fabricating an unreturned-Client
close; CLOSED from Master `true` alone; retrying connect; alternate enrollment; publication;
replacement; hint write; retrying an uncertain Master close.

**Partial order.** Master open → `connectClient` → (V02 retirement request) → throw → no
publication → exact Master close attempt → final Deferred observation. The target is not
closed as a current owner.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-B2.V01-CLIENT-THROW-IMMEDIATE` | native=`B-NAT-CLIENT-THROW-IMMEDIATE`; master close=`true` | `RETIRED_UNRESOLVED` |
| `E3RA-B2.V02-CLIENT-THROW-AFTER-RETIREMENT` | native=`B-NAT-CLIENT-THROW-HELD-RETIRE`; master close=`true`; hold=`G-CLIENT-CONNECT`; on_enter=`EV-REQUEST-RETIREMENT`; release | `RETIRED_UNRESOLVED` |
| `E3RA-B2.V03-CLIENT-THROW-MASTER-CLOSE-THROW` | native=`B-NAT-CLIENT-THROW-MASTER-CLOSE-THROW`; master close=`throw` | `RETIRED_UNRESOLVED` |

## 3. Provisioner ingress denial during retirement

**Precondition for this family:** a separate holder/one-owner regression. A provisioner is
acquired only through `suspend openProvisioner(originalOnly = true)`, which returns
`Opened(provisioner)` or `Unavailable(reason: SelfOwnedInstallationFailureV1)`. No published
Master/Client or target is required. `provisioner.companyAuthority` is the exact object
exposed by the returned provisioner.

For P1–P3, a positive retained-authority precondition must actually observe `provisioner.inspect()` as
`Enrolled(company, originalAction?, originalGrantRetained)` with the arranged original
company/action and grant state. `Unenrolled` is not proof of historical absence or
installability; `FoundingPending(action)` is not permission to fabricate or resume an
original action; `Unavailable(reason)` blocks the holder; an inspection throw is
uncertainty. `inspectCompanyAuthority()` and `readOriginalCompanyAndHeadAction()` are
recorded as `LocalCompanyAuthorityResult<T>` (`Value`/`Unavailable`) and are never used to
choose an ID, generate a key or replace a credential.

No new company, setup, installation, acknowledgement, enrollment or login is performed. If
no Opened owner is returned, the affected provisioner scene is
`UNVERIFIED-PROVISIONER-BOUNDARY`; no constructor is widened and no owner is synthesized.
Unavailable/Unenrolled/FoundingPending inspection may block the P1–P3 Enrolled precondition,
but P4 needs only exact late Opened capture. Every returned owner remains accounted and
receives retirement denial/close regardless of inspection. Record actual attempts/results
and exact OpenResult/Inspection; never fabricate confirmation or create setup. This family is separate from the existing-only startup coverage in §1 and
§2. Retiring/closed holder states refuse `resumePresentation()`/`inspectOriginalCompany()`
or remain locked; no presentation action grants authority.

### E3RA-P1 — Retirement denies both provisioner ingress domains and closes the exact owner

**Requirement:** CONTRACT-PROV; CONTRACT-PROV-INSPECT; RA3-H-09. Sources: `ARCH-18.1`, `ARCH-18.5`, `ARCH-23`,
`DOMAIN-8`, `ACCEPTANCE-UX-04`.

**Arrange.** Provisioner holder with the exact provisioner and company authority acquired
as above. `denyNewIssuance()` and `companyAuthority.denyHeadIssuance()` are scripted to
return `Unit`; `provisioner.close()` returns `Unit`. No denial/close call has occurred yet.
The holder has no other current owner required by this scene; if it does, each actual owner
is recorded and its close confirmed.

**Sequence.** holder acquisition → `inspect()`/company-authority inspection → retirement
request → after retirement is pending, retiring/closed presentation refusal recording →
ingress refusal checkpoint → both denial calls on the exact owner → close every actual
current resource owner including the provisioner → confirmations → independent normal
`Deferred<Unit>` completion → CLOSED.

**Expected.**

- Holder binding is positive: `openProvisioner` returned `Opened(provisioner)`;
  `inspect()` is `Enrolled` with the arranged company/action/grant state;
  `inspectCompanyAuthority()`/`readOriginalCompanyAndHeadAction()` actual results are
  recorded; no creation, resume or credential action is performed. Retiring/closed
  presentation/inspection refusal is recorded; no unlock or authority is granted.
- Both ingress domains are actually denied: `provisioner.denyNewIssuance()` and
  `provisioner.companyAuthority.denyHeadIssuance()` each enter at least once on the exact
  provisioner identity. No supplied declaration permits one to replace the other; a missing
  domain is `INGRESS-DENIAL-UNVERIFIED`, not PASS.
- `provisioner.close()` enters at most once on the exact provisioner and returns `Unit`;
  any other actual owner close confirms. No unrelated owner, no retry, no duplicate close.
- Independent normal retirement `Deferred<Unit>` completion is observed. Final
  `VIEW-RETIRED`; `RETIRED_CLOSED`.
- No new issuance/head issuance may be admitted after the denial/close; if a real public
  issuance operation exists, it must be refused and its actual result recorded. If no such
  operation is exposed, record `UNVERIFIED-ISSUANCE-PROBE` and do not claim a positive
  issuance probe.
- No company/provisioner creation, new setup, publication, replacement, hint write or
  employee session.
- This scene scripts both denials `Unit` and the exact close `Unit` on a single holder with
  no publication. Every actual owner confirms and the independent Deferred is normal. It
  has no `RETIRED_UNRESOLVED` alternate; a held/pending close is a checkpoint and must
  return its scripted outcome, and genuine denial/close throws are covered by P2/P3/P4
  primaries.

**Forbidden.** One-denial substitution, wrong provisioner/company authority, retry, new
issuance, fabricated close, duplicate close, public issuance without denial, false CLOSED.

**Partial order.** holder acquisition → inspection → retirement → retiring/closed
presentation refusal → ingress refusal → both denial calls (no fixed order) → current-owner
closes (no fixed order, provisioner close at most once) → all confirmations + normal Deferred
completion → CLOSED.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-P1.V01-BOTH-DENIALS-CONFIRMED-CLOSE-UNIT` | provisioner=`PROV-NORMAL` | `RETIRED_CLOSED` |

### E3RA-P2 — A thrown provisioner denial is not a denial confirmation or a false CLOSED

**Requirement:** CONTRACT-PROV; CONTRACT-PROV-INSPECT; RA3-H-09. Sources: `ARCH-18.1`, `ARCH-18.5`, `ARCH-23`,
`DOMAIN-8`, `TEST-PLAN-5`.

**Arrange.** Same holder as P1. V01 scripts `denyNewIssuance()` to throw; V02 scripts
`companyAuthority.denyHeadIssuance()` to throw. The other denial may return `Unit`;
`provisioner.close()` may return `Unit`.

**Sequence.** retirement → both denial attempts (one throws) → no retry of the thrown call
→ exact provisioner close may confirm → other actual-owner closes → final Deferred
observation.

**Expected.**

- The thrown denial is recorded; that exact call is not retried. No denial confirmation is
  invented for that domain, and no claim is made that new issuance/head issuance was
  stopped there. The other domain's actual result is recorded separately.
- `provisioner.close()` may close the exact owner and return `Unit`; that is recorded as the
  provisioner owner confirmation, not as proof that the thrown denial succeeded.
- Overall `RETIRED_UNRESOLVED` in this version: without a confirmed denial of both ingress
  domains, the drain/ingress guarantee in `ARCH-18.1`/`ARCH-23` is unconfirmed. A normally
  completed `Deferred` and a confirmed provisioner close do not fabricate denial coverage.
  If a documented contract answer permits CLOSED here, it requires a separately versioned
  case (Q-P2).
- No retry, no duplicate close, no replacement, no publication, no new setup/company, no
  hint write. Final `VIEW-UI-CLEARED-INGRESS-UNVERIFIED` (overall unresolved) with native
  provisioner close recorded separately.

**Forbidden.** Retrying the thrown denial, claiming it succeeded, one-denial substitution,
false CLOSED, fabricated close, new issuance, publication, replacement.

**Partial order.** retirement → denial attempts → thrown outcome checkpoint → no retry →
exact provisioner close (optional confirmation) → own-owner outcomes → final Deferred
observation. No denial is ordered before another.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-P2.V01-DENY-ISSUANCE-THROW` | provisioner=`PROV-DENY-ISSUANCE-THROW` | `RETIRED_UNRESOLVED` |
| `E3RA-P2.V02-DENY-HEAD-ISSUANCE-THROW` | provisioner=`PROV-DENY-HEAD-ISSUANCE-THROW` | `RETIRED_UNRESOLVED` |

### E3RA-P3 — Provisioner close pending, throw and confirmation follow owner-close rules

**Requirement:** CONTRACT-PROV; CONTRACT-PROV-INSPECT; RA3-H-09; RA3-H-10. Sources: `ARCH-18.1`, `ARCH-18.5`,
`DOMAIN-8`, `TEST-PLAN-5`.

**Arrange.** Same holder as P1. Both denials return `Unit`. In V01 the provisioner close is
held at `G-PROVISIONER-CLOSE` and then returns `Unit`; V02 throws immediately; V03 is held
and then throws.

**Sequence.** retirement → both denials confirm → provisioner close entered at most once →
pending checkpoint where held → release/outcome → other actual-owner outcomes → final
Deferred observation.

**Expected.**

- Pending is an entered call not returned at the positive checkpoint, not a terminal
  outcome. V01 confirms only after `Unit`, then every actual owner confirms and independent
  normal `Deferred<Unit>` completion is observed; `RETIRED_CLOSED`, `VIEW-RETIRED`. If the
  test cancels its own waiter while the close is held, the exact close still completes;
  cancellation is not a close and not proof of closure. The held close must return the
  scripted `Unit`; this scene has no `RETIRED_UNRESOLVED` alternate.
- V02/V03: throw is not confirmation; the exact provisioner close is not retried; the
  provisioner owner remains `CLOSE_UNCONFIRMED`; overall `RETIRED_UNRESOLVED`; no false
  CLOSED. Other owners may confirm and are recorded separately.
- Both denials still must be entered on the exact owner; their success does not repair a
  failed provisioner close. No duplicate close, replacement, publication or hint write.

**Forbidden.** Treating pending as terminal, retrying the failed provisioner close,
inferring close from denial, duplicate close, false CLOSED, replacement/publication.

**Partial order.** retirement → both denials confirm → provisioner close entered/held or
throw → outcome → remaining owner outcomes → final Deferred observation. No fixed close
order.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-P3.V01-PROVISIONER-CLOSE-PENDING-UNIT` | provisioner=`PROV-CLOSE-HELD-UNIT`; hold=`G-PROVISIONER-CLOSE`; release | `RETIRED_CLOSED` |
| `E3RA-P3.V02-PROVISIONER-CLOSE-THROW` | provisioner=`PROV-CLOSE-THROW` | `RETIRED_UNRESOLVED` |
| `E3RA-P3.V03-PROVISIONER-CLOSE-PENDING-THROW` | provisioner=`PROV-CLOSE-HELD-THROW`; hold=`G-PROVISIONER-CLOSE`; release | `RETIRED_UNRESOLVED` |

### E3RA-P4 — A provisioner returned after retirement is captured, denied and closed without publication

**Requirement:** CONTRACT-PROV; CONTRACT-PROV-INSPECT; RA3-H-09; RA3-H-10. Sources: `ARCH-18.1`, `ARCH-18.5`,
`DOMAIN-8`, `TEST-PLAN-5`.

**Arrange.** An `openProvisioner(originalOnly = true)` call was admitted before retirement
and is held at `G-PROVISIONER-OPEN`. Retirement is requested while it is held. Release
returns `Opened(provisioner)` late; the exact late owner is captured. V01 scripts both
denials and the exact close to `Unit`; V02 one denial throws; V03 the exact close throws.

**Sequence.** `openProvisioner` entered/held → retirement request → ingress refusal →
release → late `Opened(provisioner)` capture → both
denial attempts on exact owner → `G-PROVISIONER-DRAIN` → exact provisioner close at most once → other actual-owner
outcomes → final Deferred observation. Genuine retiring/closed presentation refusal
observations are recorded independently and do not precede or delay late-owner denial/close.
No late inspect()/company-authority inspection is required; optional actual read-only
observations cannot grant authority or delay cleanup.

**Expected.**

- The late provisioner is captured and accounted as `PROVISIONER_RESOURCE_OWNER`; it is not
  published, replaced or used as a new-setup path. No company/installation creation.
- `G-PROVISIONER-DRAIN` is observed only after the late owner is captured, both denial attempts are recorded, and no new
  admission is possible; the admitted acquisition call is no longer in flight. A thrown denial remains unconfirmed.
- V01: both denials return `Unit`, exact close returns `Unit`, every actual owner confirms,
  independent normal `Deferred<Unit>` completion is observed; `RETIRED_CLOSED`;
  `VIEW-RETIRED`. Only the acquisition is held; after release the late owner is captured and
  every scripted close confirms. This scene has no `RETIRED_UNRESOLVED` alternate; V02/V03
  carry the genuine denial/close throws.
- V02: the thrown denial is not retried and that domain is `INGRESS-DENIAL-UNVERIFIED`;
  overall `RETIRED_UNRESOLVED`; no false CLOSED.
- V03: exact close throw is not confirmation and is not retried; `RETIRED_UNRESOLVED`.
- No publication, replacement, hint write or duplicate close. If the real boundary returns a
  declared refusal instead of `Opened`, record `PROVISIONER-LATE-REFUSED`; the late-owner
  path is `NOT EXERCISED`/`UNVERIFIED`, not a forced scene.

**Forbidden.** Publishing the late provisioner path, ignoring the late owner, wrong owner,
retry of denial/close, false CLOSED, new setup/company/installation, replacement.

**Partial order.** held `openProvisioner` → retirement → ingress refusal → release → late
capture → denial attempts → `G-PROVISIONER-DRAIN` → exact close → outcomes → settlement.
No `openProvisioner`/`install`/`publish` event after retirement other than the captured late
handle.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3RA-P4.V01-LATE-PROVISIONER-CONFIRMED` | provisioner=`PROV-LATE-NORMAL`; hold=`G-PROVISIONER-OPEN`; on_enter=`EV-REQUEST-RETIREMENT`; release | `RETIRED_CLOSED` |
| `E3RA-P4.V02-LATE-PROVISIONER-DENIAL-THROW` | provisioner=`PROV-LATE-DENY-THROW`; same race | `RETIRED_UNRESOLVED` |
| `E3RA-P4.V03-LATE-PROVISIONER-CLOSE-THROW` | provisioner=`PROV-LATE-CLOSE-THROW`; same race | `RETIRED_UNRESOLVED` |

## 4. Freeze declaration

All 11 cases and 52 variants in this file are **NOT RUN**. No case has an execution result,
no PASS is claimed, and no independent review, native, device or owner acceptance is
invented. A later executor may bind these frozen cases to the real coordinator and
controlled ports but may not weaken or rewrite the expectations. Any true contract change
requires a new independently derived version.

## 5. V4 machine evidence clarification

This version preserves every primary outcome class, the eight remaining positive
conditional alternates and all 52 IDs. Required observations in inventory.json are
requirements to obtain real observations, never scripted claims or evidence that execution
occurred. All variants remain NOT RUN.

Positive explicit refresh uses VIEW-REFRESH-PUBLISHED: the same original current Client
is connected with exactly one live publication. The actual lock value is recorded, because
resumePresentation() was a genuine explicit user action. Automatic startup privacy/locking
remains unchanged. Both primary and conditional positive outcomes require that publication.

R1 records the optional setup read and lock boundary, or respectively
FRESH-NULLABLE-READ-NOT-EXERCISED and LOCK-NOT-EXERCISED. Unentered boundaries earn no
exercised coverage. R2 records every returned target's actual disposition, including the
case where no new target was opened. R3.V10 records the returned Client and its actual close
result; thrown currentness permits no new publication or positive connected claim. R4.V04
records post-retirement presentation/inspection refusal separately from initial admission.

Retirement records the actual independent Deferred state (NORMAL, EXCEPTIONAL, or
PENDING_AT_OBSERVATION), current-owner ledger, close results, and unresolved reason.
PENDING_AT_OBSERVATION is a checkpoint. CLOSED requires independently awaited normal
Deferred completion plus every actual current-owner confirmation, publication withdrawal
or positively absent publication, and transfer accounting where relevant. Provisioner-only
scenes record NOT_APPLICABLE_NO_TRANSFER and PUBLICATION_NOT_APPLICABLE_RECORDED. No enum or
success state is invented in production.

P2 and P4.V02 use VIEW-UI-CLEARED-INGRESS-UNVERIFIED: their exact Provisioner close is UNIT,
while a required ingress denial is unverified. B2 uses
VIEW-UI-CLEARED-CLIENT-CUSTODY-UNKNOWN and reports the known Master's TRUE/THROW separately.
B1.V03 records actual_target_close=NOT_ENTERED|UNIT|THROW, always optional handle-only.
P1's issuance probe records ACTUAL_PROBE_REFUSED only after an actual public operation;
otherwise UNVERIFIED-ISSUANCE-PROBE. No missing hook earns passing probe coverage.

Both Provisioner denial-domain calls and exact outcomes are required independently. P1-P3
need Enrolled/authority inspection before retirement; P4 needs exact late Opened capture,
with no mandatory late inspection. Every returned owner receives retirement cleanup even
when inspection fails or is unavailable.


## Prior V5 corrections retained with V6/V8 adjudication

V4 was not accepted by whole-contract review. V1–V4 are preserved historical proposals; only the current v8 obligations below are proposed for freezing. All 52 variant IDs and primary classes are unchanged. The five withdrawn unresolved alternates are the only conditional-outcome reduction; every runtime result remains NOT RUN.

`VIEW-REFRESH-PUBLISHED` retains **no private content/session/unlock/secret exposure**. A genuine explicit resume may change the setup presentation lock; record that actual value separately. Neither refresh nor presentation resume creates an employee session or grants access to private content, secrets or native authority. Automatic startup remains private/locked.

Every refresh variant must record `OLD_OWNER_LEDGER_RECORDED`: exact pre-action Client, Master and publication token; each is preserved with identity correlation or has its actual close/withdraw entry/outcome recorded. A close label is not evidence. Refusal does not excuse accounting; closure uncertainty forbids positive replacement. The inventory's `old_owner_accounting` domains are mandatory.

Every primary or alternate positive refresh must record `ACTUAL_REFRESH_MODE_RECORDED` and satisfy its inventory `mode_required_observations` for that actual mode. These per-variant mode requirements are mandatory, including conditional old Master close true if entered. Reuse forbids new acquisition/close/replacement. Close/reopen requires exact matching target, operational Master, non-null current Client, confirmed old Client close and old publication withdrawal before replacement, one live publication, and actual dependency order without overlapping native owners. Optional setup/lock diagnostics remain separate.

R3 primary failures must observe the scripted boundary/outcome and required target/Master/Client custody ledger. `custody_requirements` distinguishes new returned handles from exact old owners: Master Unresolved/throw leaves HELD_TRANSFER_UNKNOWN without a Master handle, positive transfer records TRANSFERRED to the exact Master, Client null records no returned handle, Client throw records CLIENT_CUSTODY_UNKNOWN, and returned stale/currentness-unknown Clients remain accounted by their actual held/close outcome. No unreturned close or false absence is invented. For a permitted positive alternate whose boundary is unentered, record the observed non-entry and enforce the full actual-mode positive evidence and exact old-owner ledger; do not claim the missing native boundary was exercised.

R5.V01 must actually invoke the second refresh while binding is held, observe refusal/coalescing and zero second-attributable acquisition/publication. R5.V02/V03 must actually invoke and observe refused refresh plus zero REFRESH-attributable acquisition/publication/close. The harness checkpoint `G-REFRESH-REFUSAL-OBSERVATION` observes after the real public call; it is not a new production API or a nonexistent operation Job. Retirement may itself close owners; distinguish its effects. V03 additionally observes lifecycle stays CLOSED.

CLOSED rows explicitly record actual transfer accounting or NOT_APPLICABLE_NO_TRANSFER, exact confirmations and normal independent retirement completion. P4 late refusal records PROVISIONER-LATE-REFUSED and the unentered late-owner path remains NOT EXERCISED/UNVERIFIED. P1–P3 inspection and P4 capture-only rules remain unchanged.

Static validators and malformed-DATA controls prove only the listed structural/semantic design assertions. They are not behavioral, native, runtime or independent acceptance evidence, and do not replace whole-contract review or execution.


## V6 correction adjudication (historical basis; retained normative rules)

V5 was NOT ACCEPTED. Its historical bytes and review remain preserved. V6 resolved the V5-F1–F9 objections without changing any of the 52 variant IDs or primary classes. All runtime remains NOT RUN. The V6 rules below remain normative in v8 except where the v8 withdrawal removes conditional unresolved-outcome machinery.

Reuse must preserve the exact old Master, Client and publication. `CLOSE_OLD_MASTER` is forbidden alongside every old Client close, withdrawal, acquisition and republication; the actual mode ledger must show `PRESERVED_EXACT_OWNER` for both owners. The general old-owner domains include close outcomes for other modes only.

A thrown or Unresolved target open supplies no target handle and no no-acquisition guarantee. R3.V01/V02 therefore record `TARGET_CUSTODY_UNKNOWN`, `NO_RETURNED_TARGET_HANDLE`, and the unknown-custody reason. No unreturned target close can be invented, no absence/positive replacement can be claimed, and any subsequent retirement remains unresolved without independent public custody evidence. This extends the common throw rule consistently to the target boundary and conservatively covers Unresolved too. The primary refresh remains refused/accounted with uncertainty explicitly retained; a genuine positive alternate can only take an unentered-boundary path and gets no boundary coverage.

B1 requires exact target `HELD_TRANSFER_UNKNOWN`, Master `TRANSFER_UNKNOWN_NO_HANDLE`, and Client `NOT_OPENED`. `G-CUSTODY-INDETERMINATE` observes these facts after the open call settles and before retirement close decisions. B2 requires exact target `TRANSFERRED` to the returned Master and Client `CLIENT_CUSTODY_UNKNOWN`; the exact Master's final disposition is `CLOSED_TRUE` or `CLOSE_THROW` according to the actually observed required close. Master true confirms only that owner. These per-owner fields and observations are mandatory, not diagnostic labels.

`TRANSFER_ACCOUNTING_RECORDED` is a recorded ledger, not proof that a transfer happened. R4.V04/R5.V02 select their actual cumulative accounting value: actual confirmed transfer with exact correlation, or `NOT_APPLICABLE_NO_TRANSFER` if no transfer exists. Prior startup transfer remains in the ledger even if refresh refuses without a new transfer. No selected static value asserts an unobserved transfer.

Every Provisioner primary has `blocked_status=NOT_APPLICABLE` and requires the genuine binding. The separate unavailable-binding fallback is `UNVERIFIED-PROVISIONER-BOUNDARY`, required core NOT SATISFIED, with no native PASS or CLOSED award. `G-PROVISIONER-DRAIN` and `PROVISIONER_DRAIN_OBSERVED` are required: retirement requested, late actual owner captured and both denial attempts recorded, acquisition drain observed, exact owner cleanup accounted, then independent settlement. They are harness observations of real dependencies; no new production API or late inspection is required.

`CLIENT_HANDLE_ACCOUNTED` means a truthful actual handle disposition. It does not assert that a close occurred. Actual closes retain their specific entry/outcome observations. Static semantic controls exercise these data rules with recomputed hashes; they are neither runtime evidence nor whole-contract acceptance.


## V7 selected conditional outcome evidence (historical; superseded by v8)

V7 was NOT ACCEPTED. It declared five `OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED`
`RETIRED_UNRESOLVED` alternates. Their scenes script every actual close confirmation and
normal independent Deferred settlement; none arranges a terminal throw/false/pending close,
a second current owner or a publication withdrawal. A held close is a checkpoint, not a
terminal outcome. V8 withdraws those five alternates. The per-row constructibility rationale
and v7→v8 map are in `corrections-v8.md` §13 and
`fixtures.json.withdrawn_conditional_alternates`.

The eight v7 positive R3 alternates remain. Each requires `REFRESH_SETTLEMENT_OBSERVED`,
the observed boundary/setup non-entry, the full positive core and the old-owner ledger; R3.V06
requires `NO_NEW_PUBLICATION`. R2.V13/V14 separately record their actual opaque binding-refusal
reason; V15 records the actual thrown binding read. P1–P3 require both
`COMPANY_AUTHORITY_INSPECTION_RECORDED` (inspectCompanyAuthority) and
`ORIGINAL_COMPANY_HEAD_ACTION_RECORDED` (readOriginalCompanyAndHeadAction) on the exact
holder. This adds no P4 late-inspection obligation.

B2's `master_role_before_close=NATIVE_OWNER` describes initial custody; the final Master
disposition remains the actual required close result, `CLOSED_TRUE` or `CLOSE_THROW`. The
positive publication profile has one exactly-one-live-publication requirement, evaluated at
finite refresh settlement. Every ID, every primary expected class and every predecessor byte
remains preserved. All 52 variants are NOT RUN.

## V8 correction adjudication (normative)

V7 was NOT ACCEPTED for V7-F1–F5. V8 preserves every variant ID and primary expected class.
It withdraws the five unconstructible `RETIRED_UNRESOLVED` conditional alternates, retains
the eight genuine positive non-entry alternates with complete common evidence, removes the
combined owner-close-or-withdrawal token/profile, marks Provisioner publication
`NOT_APPLICABLE`, and rebinds the validator and negative controls. The exact per-row
withdrawal rationale and map are in `corrections-v8.md` §13. All 52 variants remain NOT RUN;
static checks are bounded design-data checks, not runtime or independent acceptance evidence.
