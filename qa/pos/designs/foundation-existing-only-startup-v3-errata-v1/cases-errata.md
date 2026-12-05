# E3-002 v3 errata v1 — Cases

**Status:** frozen specification correction; every runtime case and variant remains **NOT RUN**.
**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` (L1 policy/state plus deterministic L5-style
failure/race scheduling under controlled public ports). This is not L2/L3/L4/L6 and makes no
native persistence, SDK, installed-device or owner-acceptance claim.

**Base:** immutable v3 at commit `83dba361fc492de3f28c4c1334fde8a29ae73f91`, directory
`qa/pos/designs/foundation-existing-only-startup-v3/`. The five v3 files are unchanged.
This file replaces only the sections named below. Every other v3 case, rule, table,
fixture value and expectation is inherited. `overlay.json` supplies the matching machine
patch; `inventory.json` is the complete effective inventory. If this file and the patched
machine metadata disagree, the specification is invalid and an executor must fail closed
rather than choose one.

**C9 owner decision (preserved exactly):** 8 November 2026:
“Allow reconnection after native validation.” Both nullable setup fields individually or
together remain permissible after native/currentness/lifecycle validation; a thrown setup
read remains held. No text below weakens C9.

## 0. Reading this file

A case table row marked **replaced** means the named subsection is replaced by the block in
§6; unnamed subsections are inherited. **Inherited** means no human text change; the
effective fixture may still change through the overlay (for example a `withdraw` profile).
**New** means the complete case is supplied here. No v3 case or variant is removed.

Normative terms:

- **Acquired lifecycle token** — the actual opaque object exposed by the production
  lifecycle boundary for an admitted automatic entry. It is not assumed to be the target,
  Master, Client or target context. An acquired token may exist before publication and
  even when no native owner was returned.
- **Defensive withdrawal/denial** — an optional `withdrawClient` call or an available
  `denyNewWork`/`denyDataUse`/`denyNewCeremonies` call on an acquired lifecycle. It is
  permitted without prior publication. It is never required.
- **Correlated call** — a defensive/published withdrawal call whose owner argument is the
  actual acquired lifecycle token, or the exact published owner when a publication owner
  exists. An unrelated owner is forbidden.
- **Pending** — an entered close call or an awaited retirement `Deferred` that has not
  returned/completed at a positively observed checkpoint. Pending is never a terminal
  outcome or final value.

## 1. Common rule replacements

### H-06 — replace in full

> **H-06 Deterministic scheduler, positive settlement and pending/terminal separation.**
> The harness uses a single-threaded test scheduler, explicit gates/latches and positive
> checkpoints. There are no sleeps, timeout-expiry exclusions or launch-order assumptions.
> Startup settlement is positively bound only by a real finite startup Job/Deferred exposed
> by the existing public boundary or a terminal production-facing event defined by the
> public contract as startup completion. It must be distinguished from long-lived observers
> such as the mode `StateFlow`, UI waiters, retirement `Deferred` and service loops. Immediate
> `Unit` return, scheduler idleness, timeout expiry, a held close and absence of further
> calls are insufficient. If no real binding exists at the execution revision, the variant
> is `UNVERIFIED-SETTLEMENT`, not PASS. Retirement completion is independent normal
> `Deferred<Unit>` completion **and** every acquired owner's close confirmed. A normally
> completed await alone does not confirm an unconfirmed native owner/publication and cannot
> produce CLOSED/success. Pending is a positive checkpoint (`G-DEFERRED-PENDING` or an
> entered close not returned), not a terminal outcome; if the `Deferred` is still pending at
> the final positive observation, record `PENDING-AT-OBSERVATION` as nonterminal and do not
> convert it into completion. Exceptional completion or pending-at-observation means no
> CLOSED and unresolved custody. Startup settlement, admitted-work drain
> (`G-STARTUP-DRAIN`), ingress refusal (`G-INGRESS-REFUSED`), close entry, close confirmation
> and retirement completion are distinct. On any failure, all gates are released and every
> worker/owner is joined; teardown adds no production retry or false confirmation.

### H-08 — replace in full

> **H-08 Presentation: required invariants and recorded actual values.**
> `fixtures.json.profiles.presentations` separates required invariants from values C7 does
> not fix. `VIEW-INITIAL-NO-OWNER` is route selection, `locked=false`,
> `localClientConnected=false`, no private content/session/unlock/secret exposure.
> `VIEW-RUN-PROTECTED` requires `locked=true`, `localClientConnected=false`, no private
> content/session/unlock/secret exposure; `routeSelection` is `RECORD_ACTUAL` because C7
> does not fix it. `VIEW-RUN-PUBLISHED` requires `locked=true`, `localClientConnected=true`
> only after `publishClient` returns, no private content/session/unlock/secret exposure;
> `routeSelection` is `RECORD_ACTUAL`. `VIEW-RETIRED` requires `localClientConnected=false`,
> private content cleared, no session/unlock/secret exposure, and native close confirmations
> recorded separately; `routeSelection` and `locked` are `RECORD_ACTUAL` (do not require
> `locked=false`). `VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED` and
> `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` are UI evidence only: `routeSelection`, `locked` and
> `localClientConnected` are `RECORD_ACTUAL`; no private content/session/unlock/secret
> exposure; native withdrawal/close confirmation is recorded separately. No public
> `UNCONFIRMED` connection enum is invented and a cleared UI is never proof of native
> withdrawal/close. `VIEW-DEFENSE-CONDITIONAL` fixes only the privacy invariants and records
> every navigation/lock/connection/native-confirmation observation. Required RUN privacy
> is never weakened into an unconstrained observation.

### H-09 — replace in full

> **H-09 Opaque lifecycle token and exact identity.**
> The exact context returned by `openTarget` is passed to `openMaster`; the exact Master
> returned by `openMaster` is passed to `connectClient(master,
> LocalOriginalClientJournalAction.REOPEN_EXISTING)`; the exact Client returned by
> `connectClient` is passed to `publishClient`. The publication owner is the actual object
> passed to `publishClient`, captured and aliased by the test; no equality with the
> target/Master/Client is assumed or forbidden. Any withdrawal of a published lifecycle must
> receive that same owner identity. Before publication, a defensive withdrawal/denial of an
> acquired lifecycle token is permitted without prior publication. Zero or more actual calls
> are permitted; no exact count or lower bound and no publication prerequisite. Every call
> uses the actual production-facing opaque token; when a publication owner exists, that exact
> published owner. An unrelated lifecycle owner fails. A throw is not confirmation and cannot
> be retried. If no call is observed, a published correlation path is
> `UNVERIFIED-WITHDRAWAL-CORRELATION`; an unpublished defensive path is
> `NOT EXERCISED`/`UNVERIFIED`. Neither is PASS. No returned native handle proves a lifecycle
> token was not acquired.

### H-11 — replace in full

> **H-11 Global assertions.**
> Every variant also asserts: one target acquisition attempt per admitted automatic entry
> (`openTarget` count 1 for an admitted RUN entry that reaches acquisition, 0 for a non-RUN
> disposition, a refused entry or a repeat that must not acquire; no internal retry loop);
> no production hint write; no credential reconstruction; no employee login or presentation
> unlock; no secret/private material exposure at `VIEW-INITIAL-NO-OWNER` or
> `VIEW-RUN-PROTECTED` checkpoints; no alternate enrollment/recovery action; no second
> acquisition; no replacement while owned, retiring or closed; no uncertain-descriptor retry;
> no duplicate close attempt per exact owner; no withdrawal of an unrelated lifecycle owner;
> no false withdrawal confirmation; optional defensive withdrawal/denial is zero or more
> calls with no lower bound and no publication prerequisite; a missing native handle never
> proves no lifecycle token; no fake authority; every worker joined. A variant that cannot
> observe one of these through the real boundary records a review limitation rather than
> inventing a probe.

### H-14 — replace in full

> **H-14 Lifecycle-wide close/withdrawal semantics and order.**
> No target/Master/Client close order is specified. Each controlled close port responds to
> whichever call production actually enters; serial and concurrent production are both
> permitted. Actual entered order is evidence only; unexecuted permutations are never
> enumerated as passing runs. Each exact acquired owner has a lifecycle-wide close-attempt
> count of at most one and a confirmation count of at most one. A close is pending only while
> its entered call has not returned at a positive checkpoint. No test requires an unentered
> close after another owner fails/throws; every unconfirmed owner remains accounted. A repeat
> retirement may admit the remaining FIRST close of another acquired owner that has not yet
> been entered; it may not duplicate an attempt for the same exact owner/descriptor, retry a
> throw/false/pending close, reacquire, publish or replace. A later first close cannot confirm
> a previously unconfirmed owner, and a previously unconfirmed owner still prevents overall
> CLOSED even if other owners confirm later. After positively confirmed CLOSED, no new close,
> withdrawal, acquisition, publication or replacement is permitted. Optional withdrawal/denial
> is independent of closes; there is no required relative order. Withdrawal counts are not
> fixed: zero or more actual calls, no lower bound, actual-token/published-owner correlation;
> a throw is not confirmation and cannot be retried.

### Terminology — replace the retirement/pending sentences

> *Retirement completion* is independent normal `Deferred<Unit>` completion **and** every
> acquired owner's close confirmed. Exceptional completion or pending-at-observation is not
> completion. *Pending* is an entered call or awaited `Deferred` not returned at a positively
> observed checkpoint; it is never a terminal outcome or final result value.

## 2. Single conditional opaque-token rule (normative, all cases)

1. **Permission, not requirement.** A defensive withdrawal/denial of an acquired lifecycle
   token is permitted with or without prior publication. Zero or more calls are allowed. No
   exact count, lower bound or publication prerequisite is frozen.
2. **Token source.** Observe the actual opaque object exposed by production. Do not require
   equality/inequality with target, Master, Client or target context. Do not inject or
   preselect an owner. Do not infer token absence from a missing native handle, a target
   `Unresolved`/throw, a failed open or an unentered call.
3. **Correlation.** Every actual call uses the actual acquired lifecycle token. When a
   publication owner exists, every call uses that exact captured published owner. An
   unrelated lifecycle owner fails.
4. **No false confirmation.** A throw, UI clearing or close confirmation is not a
   withdrawal confirmation. A withdrawal throw is not a close confirmation.
5. **No uncertain retry.** A token whose withdrawal threw or whose outcome is uncertain is
   never retried. A second correlated call is not forbidden merely as a “duplicate”; only a
   retry of the uncertain token is forbidden.
6. **Absent call.** If no call occurs, a published correlation path is
   `UNVERIFIED-WITHDRAWAL-CORRELATION`; an unpublished defensive path is
   `NOT EXERCISED`/`UNVERIFIED`. Neither is PASS or executed coverage.
7. **`WD-FORBIDDEN` only where absence is proved.** It is retained only for non-RUN
   dispositions (`ABSENT`, `STOP`, `READ_ERROR`, `UNRESOLVED`) where D1 proves no native
   acquisition/publication and therefore no lifecycle token. It is not used for
   `TGT-UNRESOLVED`/`TGT-THROW`, late handles, unpublished acquired owners or any positive
   publication path.

## 3. Close, repeat and order rule (normative, all cases)

- Each exact acquired owner: at most one close attempt and at most one confirmation,
  lifecycle-wide.
- A repeat retirement/entry may admit the remaining FIRST close of another acquired owner
  that has not yet been entered. It must not duplicate a close attempt for the exact same
  owner/descriptor, retry a throw/false/pending close, reacquire, publish or replace.
- A later first close of another owner cannot confirm a previously unconfirmed owner. Any
  unconfirmed owner prevents overall CLOSED even if others confirm later.
- After positively confirmed CLOSED, no new cleanup, withdrawal, acquisition, publication or
  replacement.
- Optional withdrawal and independent closes have no required relative order. Do not order
  withdrawal before closes, and do not require an unentered close after a failure.
- Do not select production close dispatch. Controlled close ports respond to actual calls;
  serial and concurrent production are both permitted. Actual order is evidence; unexecuted
  permutations are not passing runs.

## 4. Pending and terminal settlement rule (normative, all cases)

- A pending close/`Deferred` is a positive checkpoint, not a terminal outcome and not a
  result value.
- Retirement completion/CLOSED requires both: all acquired owner closes confirmed **and**
  independent normal `Deferred<Unit>` completion.
- A normally completed await does not confirm an unconfirmed owner/publication and cannot
  produce CLOSED/success.
- If cleanup is unresolved, record the actual final `Deferred` observation: exceptional
  completion or pending-at-observation. Pending-at-observation is nonterminal and is not
  completion. No CLOSED is inferred.
- Startup settlement, admitted-work drain, ingress refusal, close entry, close confirmation
  and retirement completion remain distinct evidence points. Missing genuine startup
  settlement binding remains `UNVERIFIED-SETTLEMENT`, never PASS.

## 5. Case-level disposition

| Case | Disposition | Replaced human sections | Effective machine change |
| --- | --- | --- | --- |
| `E3V3-D1-01` | inherited | none | `T-ENTRY` keeps `WD-FORBIDDEN`; non-RUN only |
| `E3V3-D1-02` | inherited | none | effective `withdraw` profile on RUN templates; after-CLOSED rule unchanged |
| `E3V3-D1-03` | inherited | none | effective `withdraw` profile on acquired/retired templates |
| `E3V3-D2-01` | inherited | none | `T-ACQUIRE` withdraw is conditional |
| `E3V3-D2-02` | **replaced** | Expected, Partial order | target-failure withdraw conditional |
| `E3V3-D2-03` | inherited | none | effective `withdraw` profile |
| `E3V3-D2-04` | inherited | none | effective `withdraw` profile |
| `E3V3-D3-01` | inherited | none | `T-ACQUIRE` withdraw is conditional |
| `E3V3-D3-02` | inherited | none | `T-MISMATCH` withdraw is conditional |
| `E3V3-D3-03` | inherited | none | binding templates withdraw conditional |
| `E3V3-D4-01` | inherited | none | `T-ACQUIRE` withdraw is conditional |
| `E3V3-D4-02` | **replaced** | Expected | profile name/conditional rule |
| `E3V3-D4-03` | inherited | none | C9 positives remain `PUBLISHED`; conditional withdraw |
| `E3V3-D4-04` | inherited | none | setup throw remains held; conditional withdraw |
| `E3V3-D4-06` | inherited | none | refusal templates withdraw conditional |
| `E3V3-D5-01` | **replaced** | Expected | removes pre-retirement withdrawal prohibition |
| `E3V3-D5-02` | inherited | none | conditional withdraw |
| `E3V3-D5-03` | inherited | none | conditional withdraw |
| `E3V3-D5-04` | inherited | none | conditional withdraw |
| `E3V3-D5-05` | **replaced** | Expected, Forbidden, Partial order | zero-or-more, no order |
| `E3V3-D6-01` | **replaced** | Expected | profile name/conditional rule |
| `E3V3-D6-02` | inherited | none | conditional withdraw |
| `E3V3-D6-03` | inherited | none | conditional withdraw |
| `E3V3-D6-04` | **replaced** | Expected, Partial order | zero-or-more defensive calls |
| `E3V3-D7-01` | **replaced** | Expected | target failure does not prove no token |
| `E3V3-D7-02` | **replaced** | Expected, Forbidden, Partial order | conditional rule; throw path referenced to D7-08 |
| `E3V3-D7-03` | **replaced** | Expected, Forbidden, Partial order | no duplicate-withdrawal absolute; no order |
| `E3V3-D7-04` | **replaced** | Expected, Forbidden, Partial order | removes zero `withdrawClient` |
| `E3V3-D7-05` | **replaced** | Expected, Forbidden, Partial order | zero-or-more defensive calls |
| `E3V3-D7-06` | **replaced** | Expected, Forbidden, Partial order | repeat may admit remaining first close |
| `E3V3-D7-07` | **replaced** | Sequence step 7, Expected, Forbidden, Partial order | conditional withdrawal; conditional Deferred |
| `E3V3-D8-01` | **replaced** | Sequence steps 2/7/8, Expected, Forbidden, Partial order | independent/concurrent closes; conditional Deferred |
| `E3V3-D8-02` | **replaced** | Expected, Forbidden, Partial order | pending not terminal; withdrawal throw |
| `E3V3-D8-03` | **replaced** | Expected, Partial order | pending not terminal |
| `E3V3-D8-04` | **replaced** | Expected, Partial order | pending not terminal; repeat rule |
| `E3V3-D8-05` | inherited | none | effective withdraw conditional; order rules unchanged |
| `E3V3-C7-01` | inherited | none | initial view unchanged |
| `E3V3-C7-02` | **replaced** | Expected | RUN navigation recorded actual |
| `E3V3-C7-03` | **replaced** | Expected | UI clearing values recorded actual |
| `E3V3-D7-08` | **new** | complete case | selects `WD-DEFENSIVE-THROW`; 2 new variants |

## 6. Exact case replacements

### E3V3-D2-02 — Native target failure has no creating fallback

Replace **Expected** and **Partial order**; other subsections inherited.

**Expected.** `openTarget` exactly once with `preparation = false`; no target owner returned
(`NO_OWNER`); zero `openMaster`, `connectClient`, `publishClient` and close calls. A
defensive withdrawal/denial may occur zero or more times under `WD-CONDITIONAL`: no
publication owner exists, so any call uses the actual acquired lifecycle token; no unrelated
owner; a throw is not confirmation and cannot be retried; if no call occurs, that defensive
path is `NOT EXERCISED`/`UNVERIFIED`. No second target attempt and no creating/preparation
target; no installation, acknowledgement, enrollment, pending-write recovery, key/credential
generation or employee login; no hint write; `VIEW-RUN-PROTECTED`; no guessed error code
beyond the actual thrown/`Unresolved(reason)` observation. No returned native owner is not
proof that no lifecycle token was acquired.

**Partial order.** target attempt → failure → positive settlement. A defensive
withdrawal/denial, if entered, is independent of the failed target attempt and is recorded.
No Master or Client event is required or permitted.

### E3V3-D4-02 — All eight non-operational Master modes refuse automatic reconnection

Replace the `WD-NOT-REQUIRED` sentence in **Expected**.

**Replacement sentence.** Each mode is observed exactly as supplied; `openMaster` receives
the exact context; zero `connectClient` and `publishClient`; a defensive withdrawal/denial
may occur zero or more times under `WD-CONDITIONAL` with the actual acquired lifecycle token
(no publication owner exists), no exact count or lower bound, no publication prerequisite;
an unrelated owner fails; a throw is not confirmation and cannot be retried; if no call
occurs, the defensive path is `NOT EXERCISED`/`UNVERIFIED`. No automatic install,
acknowledgement, enrollment, repair, recovery-write, employee session or publication;
target and Master owners accounted (`HELD` or an explicitly confirmed close; no silent
disappearance); no production hint write; `VIEW-RUN-PROTECTED`; no retirement CLOSED claim.
For `CLOSED`/`CLOSING`, the Master's reported mode is an input, not proof that the
coordinator completed retirement.

### E3V3-D5-01 — Exact Master, REOPEN_EXISTING action and exact Client publication

Replace the final sentence of **Expected** (`no withdrawal before retirement`).

**Replacement sentence.** An optional defensive withdrawal/denial may occur before
publication, zero or more times, under `WD-CONDITIONAL`; if it occurs before publication it
uses the actual acquired lifecycle token, and after publication any withdrawal uses the exact
captured owner. No exact count or lower bound; no publication prerequisite; an unrelated
owner fails; a throw is not confirmation and cannot be retried; if no call occurs, the
correlation/defensive path is `UNVERIFIED`/`NOT EXERCISED`, not PASS.

### E3V3-D5-05 — Opaque publication owner is captured and correlated on withdrawal

Replace **Expected**, **Forbidden** and **Partial order**; other subsections inherited.

**Expected.** The test captures the actual opaque object passed to `publishClient`. If any
withdrawal call occurs for the published lifecycle, every such call uses that exact object
identity; zero or more calls are permitted and a second correlated call is not forbidden
merely as a duplicate. If no withdrawal call is observed, the correlation path is
`UNVERIFIED-WITHDRAWAL-CORRELATION` and is not silently counted as covered. The test neither
requires nor forbids equality with the target, Master or Client; it does not inject a
preselected owner and does not require a constructor/getter. The actual withdrawal count is
recorded; no exact count or lower bound is frozen; no publication prerequisite is imposed.
A withdrawal throw is not confirmation and cannot be retried. Each acquired owner closes at
most once and confirms; retirement reports CLOSED only if all closes confirm and independent
normal `Deferred<Unit>` completion is observed; no replacement; no production hint write.

**Forbidden.** Different/unrelated owner on withdrawal, owner injection, retry of a
withdrawal whose outcome was throw/uncertain, publication of another Client, duplicate close
attempt per exact owner, hint write.

**Partial order.** publication → owner capture → retirement request → optional
withdrawal/denial (zero or more actual calls; exact published owner if any) and independent
close calls; withdrawal and closes have no required relative order → all close confirmations
and independent normal `Deferred<Unit>` completion → CLOSED only if every acquired owner
confirmed. Record the actual interleaving; no unexecuted permutation is a passing run.

### E3V3-D6-01 — Changed launch hint during a held Client call prevents publication

Replace the `WD-NOT-REQUIRED` sentence in **Expected**.

**Replacement sentence.** `connectClient` entered once; zero `publishClient`; a defensive
withdrawal/denial may occur zero or more times under `WD-CONDITIONAL` with the actual
acquired lifecycle token (no publication owner exists), no exact count or lower bound, no
publication prerequisite; an unrelated owner fails; a throw is not confirmation and cannot
be retried; if no call occurs, that path is `NOT EXERCISED`/`UNVERIFIED`. Zero production
hint writes; the test mutation is logged with `actor = TEST`; read-back equals the mutated
bytes exactly; no automatic rewrite of RUN; target, Master and returned Client accounted;
`VIEW-RUN-PROTECTED` with `routeSelection` recorded actual; no employee session or unlock.
The publication gate must be freshly evaluated after the held call; a cached pre-mutation
hint that permits publication fails.

### E3V3-D6-04 — Retirement requested during a held Client call prevents publication and captures the late Client

Replace **Expected** and **Partial order**; other subsections inherited.

**Expected.** Zero `publishClient` (the late Client is captured but never published). Zero
or more defensive withdrawal/denial calls are permitted under `WD-CONDITIONAL`; no exact
count or lower bound and no publication prerequisite. Because no publication owner was
captured, any such call uses the actual acquired lifecycle token; no unrelated owner; a throw
is not confirmation and cannot be retried; if no call occurs, that path is
`NOT EXERCISED`/`UNVERIFIED`. The late Client is closed without publication; every acquired
owner closes at most once and confirms; retirement reports CLOSED only if all closes confirm
and independent normal `Deferred<Unit>` completion is observed; no production hint write; no
replacement; no publish after retirement; final `VIEW-RETIRED` with unspecified
navigation/lock values recorded actual. The retirement request is observed while the call is
held, so the stale completion cannot publish. Positive drain checkpoint `G-STARTUP-DRAIN` is
observed after `connectClient` returns, the late Client is captured and no new startup work
is admitted.

**Partial order.** retirement request → `G-CONNECT` release → late Client capture →
`G-STARTUP-DRAIN` → no publication → optional defensive calls (zero or more) and independent
close calls in any order → all confirmations plus independent normal `Deferred<Unit>`
completion → CLOSED only if every acquired owner confirmed. A defensive call is not ordered
before any close.

### E3V3-D7-01 — Failed startup retains custody accounting without inventing closure

Replace **Expected**; other subsections inherited.

**Expected.** No `publishClient` in any variant. Every actually returned owner is accounted
as `HELD`, `CLOSE_ENTERED` or `CLOSE_CONFIRMED`; no owner is `UNACCOUNTED` or silently
disappeared. A failed startup does not imply that an already returned owner was closed or
forgotten; a positively confirmed cleanup is allowed only with the exact close call/outcome
observed. A target failure has `NO_OWNER` and no close call, but that does not prove no
lifecycle token was acquired: a defensive withdrawal/denial may occur zero or more times
under `WD-CONDITIONAL`; if entered, it uses the actual acquired lifecycle token, no
unrelated owner, no retry after a throw, and an absent call is `NOT EXERCISED`/`UNVERIFIED`.
No replacement, no hint write, no false retirement CLOSED, `VIEW-RUN-PROTECTED`. A confirmed
cleanup is not forbidden merely because startup failed.

### E3V3-D7-02 — Retirement after unpublished failure closes every acquired owner

Replace **Expected**, **Forbidden** and **Partial order**; other subsections inherited.

**Expected.** No publication. `WD-CONDITIONAL` means zero or more defensive
withdrawal/denial calls are allowed without prior publication; no exact count or lower bound
and no publication prerequisite. Any such call uses the actual acquired lifecycle token; an
unrelated lifecycle owner fails; a throw is not confirmation and cannot be retried. A throw
in this unpublished path is not silently treated as CLOSED; the defensive-throw path is
covered by `E3V3-D7-08`. If production makes no optional call, that defensive path is
`NOT EXERCISED`/`UNVERIFIED`, not PASS. No new acquisition/publication; every acquired owner
closes at most once and confirms; retirement reports CLOSED only if all closes confirm and
independent normal `Deferred<Unit>` completion is observed; no replacement; no production
hint write; final `VIEW-RETIRED` with unspecified navigation/lock values recorded actual. In
variant 1 the stale Client is closed even though it was never published. In variant 2 the
target and Master are closed; no Client owner exists.

**Forbidden.** Requiring publication as a prerequisite for withdrawal, withdrawing an
unrelated lifecycle owner, retrying a withdrawal/close whose outcome was throw/uncertain,
publication, replacement, duplicate close attempt per exact owner, hint write, false CLOSED.

**Partial order.** failure settle → retirement request → optional defensive calls (zero or
more; no publication prerequisite) and independent close calls; no required relative order
→ all confirmations plus independent normal `Deferred<Unit>` completion → CLOSED only if
every acquired owner confirmed. Do not require an optional withdrawal call.

### E3V3-D7-03 — Retirement after publication withdraws the matching owner and closes all owners

Replace **Expected**, **Forbidden** and **Partial order**; other subsections inherited.

**Expected.** If any `withdrawClient` call occurs, it uses the captured published owner
identity; no other owner. Zero or more calls are permitted and no exact count or lower bound
is frozen; a second correlated call is not forbidden merely as a duplicate. If no withdrawal
call is observed, the matching-owner correlation path is
`UNVERIFIED-WITHDRAWAL-CORRELATION` and is not silently counted as covered. No publication
prerequisite is imposed. A withdrawal throw is not confirmation and cannot be retried. Each
acquired owner closes at most once and confirms; retirement CLOSED only if all closes confirm
and independent normal `Deferred<Unit>` completion is observed; no publication after
retirement; no replacement; no hint write; final `VIEW-RETIRED` with unspecified
navigation/lock values recorded actual. Native withdrawal/close confirmations are asserted
separately and are not inferred from a cleared UI.

**Forbidden.** Wrong/unrelated owner, retry of a withdrawal/close whose outcome was
throw/false/pending, duplicate close attempt per exact owner, replacement, publication after
retirement, hint write.

**Partial order.** publication → retirement request → optional withdrawal/denial (zero or
more; exact published owner if any) and independent close calls; no required relative order
→ all confirmations plus independent normal `Deferred<Unit>` completion → CLOSED only if
every acquired owner confirmed.

### E3V3-D7-04 — Master handle returning after retirement is captured without publication

Replace **Expected**, **Forbidden** and **Partial order**; other subsections inherited.

**Expected.** The late Master is captured and closed without publication; zero
`connectClient` and `publishClient`. Zero or more defensive withdrawal/denial calls are
permitted under `WD-CONDITIONAL`; no exact count or lower bound and no publication
prerequisite. Because no publication owner exists, any call uses the actual acquired
lifecycle token; no unrelated owner; a throw is not confirmation and cannot be retried; if
no call occurs, that path is `NOT EXERCISED`/`UNVERIFIED`. Target and Master close at most
once and confirm; CLOSED only if all acquired owner closes confirm and independent normal
`Deferred<Unit>` completion is observed; no hint write; no replacement; final `VIEW-RETIRED`
with unspecified navigation/lock values recorded actual. Positive drain checkpoint
`G-STARTUP-DRAIN` is observed after `openMaster` returns, the late Master is captured and no
new startup work is admitted. This proves the return-to-retirement handoff through the real
controlled port calls.

**Forbidden.** Publishing the late Master path, withdrawing an unrelated lifecycle owner,
retrying an uncertain token, replacement, unconfirmed CLOSED, hint write.

**Partial order.** target open → retirement request → `G-MASTER` release → Master capture →
`G-STARTUP-DRAIN` → no publication → optional defensive calls (zero or more) and independent
closes; no required relative order → all confirmations plus independent normal
`Deferred<Unit>` completion → CLOSED only if every acquired owner confirmed.

### E3V3-D7-05 — Client handle returning after retirement is captured without publication

Replace **Expected**, **Forbidden** and **Partial order**; other subsections inherited.

**Expected.** The late Client is captured and closed without publication; zero
`publishClient`. Zero or more defensive withdrawal/denial calls are permitted under
`WD-CONDITIONAL`; no exact count or lower bound and no publication prerequisite. Because no
publication owner exists, any call uses the actual acquired lifecycle token; no unrelated
owner; a throw is not confirmation and cannot be retried; if no call occurs, that path is
`NOT EXERCISED`/`UNVERIFIED`. Every acquired owner closes at most once and confirms; CLOSED
only if all closes confirm and independent normal `Deferred<Unit>` completion is observed;
no hint write; no replacement; final `VIEW-RETIRED` with unspecified navigation/lock values
recorded actual. Positive drain checkpoint `G-STARTUP-DRAIN` is observed after
`connectClient` returns, the late Client is captured and no new startup work is admitted.

**Forbidden.** Publishing the late Client, withdrawing an unrelated lifecycle owner,
retrying an uncertain token, replacement, unconfirmed CLOSED, hint write.

**Partial order.** Master operational → retirement request → `G-CONNECT` release → Client
capture → `G-STARTUP-DRAIN` → no publication → optional defensive calls (zero or more) and
independent closes; no required relative order → all confirmations plus independent normal
`Deferred<Unit>` completion → CLOSED only if every acquired owner confirmed.

### E3V3-D7-06 — Retiring and closed lifecycle refuses ingress and replacement

Replace **Expected**, **Forbidden** and **Partial order**; other subsections inherited.

**Expected.** No new `openTarget`, `connectClient`, `publishClient` or replacement. Each
exact acquired owner has a lifecycle-wide close-attempt count of at most one and a
confirmation count of at most one. A repeat may admit the remaining FIRST close of another
acquired owner that has not yet been entered; it must not duplicate a close attempt for the
same exact owner/descriptor, retry a throw/false/pending close, reacquire, publish or
replace. A previously unconfirmed owner still prevents overall CLOSED even if other owners
confirm later. After positively confirmed CLOSED, no new close, withdrawal, acquisition,
publication or replacement. Actual available owner-denial methods (`denyNewWork`,
`denyDataUse`, `denyNewCeremonies`) are recorded where the real public boundaries expose
them; no invocation count or order is invented. A withdrawal/denial call, if any, follows
the `WD-CONDITIONAL` rule: zero or more calls, actual acquired token or exact published
owner, no unrelated owner, no retry after a throw, absent path `NOT EXERCISED`/`UNVERIFIED`.
The held close is the positive checkpoint for the repeat request; no timeout is used.
Retirement completes only after all closes confirm and independent normal `Deferred<Unit>`
completion is observed. Final `VIEW-RETIRED` with unspecified navigation/lock values
recorded actual.

**Forbidden.** Replacement, duplicate close attempt for the exact same owner/descriptor,
retry of an uncertain close/withdrawal token, reacquisition, publication, hint write, false
CLOSED while pending/unconfirmed.

**Partial order.** retirement request → first close entered/pending checkpoint → repeat
entry/retirement at `G-INGRESS-REFUSED` → refusal → release first close; remaining first
closes may enter independently before or after the repeat/release in any production order
(serial or concurrent) → each exact owner outcome recorded → CLOSED only if every acquired
owner confirmed and independent normal `Deferred<Unit>` completion is observed. The repeat
does not gate or order remaining closes.

### E3V3-D7-07 — Retirement during held openTarget captures the late target without progression

Replace **Sequence step 7**, **Expected**, **Forbidden** and **Partial order**; other
subsections inherited.

**Sequence step 7 (replacement).** Close the late target. A normal `Unit` return is
confirmation; a throw is not. If it confirms and every acquired owner is confirmed,
retirement may complete CLOSED and the independent normal `Deferred<Unit>` completion is
recorded. If it throws, the target remains `CLOSE_UNCONFIRMED`, retirement does not report
CLOSED, and the `Deferred` may complete exceptionally or remain pending at the final
positive observation (`G-DEFERRED-FINAL`); record the actual state, never infer completion.
No retry of that descriptor.

**Expected.** Zero `openMaster`, `connectClient` and `publishClient` after retirement. Zero
or more defensive withdrawal/denial calls are permitted under `WD-CONDITIONAL`; no exact
count or lower bound and no publication prerequisite. No publication owner exists, so any
call uses the actual acquired lifecycle token; no unrelated owner; a throw is not
confirmation and cannot be retried; if no call occurs, that path is
`NOT EXERCISED`/`UNVERIFIED`. The late target is the only acquired owner and is
captured/closed. No progression to Master/Client/publication. No replacement, no hint write,
no second acquisition. Variants V01 and V03 close the target and report `RETIRED_CLOSED` with
independent normal `Deferred<Unit>` completion; V02 throws on the target close and reports
`RETIRED_UNRESOLVED` with the target unconfirmed and the `Deferred` exceptional or
pending-at-observation. The actual denial calls are evidence, not an exact count/order
requirement.

**Forbidden.** Progression to Master/Client/publication after retirement, withdrawing an
unrelated lifecycle owner, retrying an uncertain token, replacement, uncertain-descriptor
retry, hint write, false CLOSED, requiring an unentered close event.

**Partial order.** `G-TARGET` entered → retirement request → ingress refusal → release →
late target capture → `G-STARTUP-DRAIN` → optional defensive calls (zero or more; no
publication) and close-target entry; no required relative order → outcome observed. Confirm
branch: if all acquired owners confirmed, independent normal `Deferred<Unit>` completion and
CLOSED. Throw branch: no CLOSED; `Deferred` exceptional completion or pending-at-observation
recorded. No `openMaster`/`connectClient`/`publishClient` event appears after retirement.

### E3V3-D8-01 — Cancelling the UI waiter does not cancel independent cleanup

Replace **Sequence steps 2/7/8**, **Expected**, **Forbidden** and **Partial order**; other
subsections inherited.

**Sequence step 2 (replacement).** The FIRST actual suspend-close call among the acquired
owners enters and is held at `G-FIRST-CLOSE`; its return is withheld. Record the actual owner
identity; the test does not choose it and does not constrain serial versus concurrent
production close order. Other independent closes may enter and return before or after this
hold; the hold gates no other close.

**Sequence step 7 (replacement).** Release the real first close. It returns its scripted
outcome: confirmation in V01, throw in V02. Remaining first closes may enter in any
production order, serial or concurrent; they are not gated on the release and may already
have entered or returned. Each acquired owner has at most one attempt. In V01 every owner
confirms, so the independent normal `Deferred<Unit>` completion and CLOSED are observed. In
V02 the first close is unconfirmed; other owners may confirm; overall result is unresolved,
no CLOSED is inferred, every unconfirmed owner remains accounted, and the `Deferred` is
exceptional or pending-at-observation.

**Sequence step 8 (replacement).** The independent awaiter observes the final `Deferred`
state and all owner confirmations. Normal completion without all confirmations is not
CLOSED. The cancelled UI waiter is not the independent awaiter.

**Expected.** Waiter cancellation does not cancel cleanup. The cleanup operation remains
alive after cancellation. V01: `RETIRED_CLOSED`, final `VIEW-RETIRED` with unspecified
navigation/lock values recorded actual. V02: `RETIRED_UNRESOLVED`, final
`VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` with all presentation values recorded actual. No
duplicate cleanup, no replacement, no hint write, no timeout. The schedule works regardless
of which owner's close is entered first and regardless of serial/concurrent production close.

**Forbidden.** Treating waiter cancellation as cleanup cancellation, duplicate close attempt
for an exact owner, replacement, hint write, false CLOSED, forcing a specific first-close
owner or close order, treating pending as completion.

**Partial order.** retirement request → first actual close entered/held (non-vacuous; other
independent closes may enter/return before or after) → `G-DEFERRED-PENDING` +
`G-WAITER-SUSPENDED` + `G-CLEANUP-ALIVE` → cancel only waiter → cleanup alive → release
first close → first-close outcome; remaining first-close outcomes recorded wherever they
occurred → all-confirm branch: independent normal `Deferred<Unit>` completion + CLOSED;
unconfirmed branch: no CLOSED, `Deferred` exceptional completion or pending-at-observation.
No timeout and no specific close order.

### E3V3-D8-02 — Throwing unpublication retains unresolved custody without retry

Replace **Expected**, **Forbidden** and **Partial order**; other subsections inherited.

**Expected.** The controlled withdrawal port is entered and throws; if the execution
revision does not enter it, the variant is `NOT EXERCISED`/`UNVERIFIED`, not PASS. When
entered, there is no retry of that possibly reused token; overall retirement does not report
CLOSED/success; original custody remains unresolved/accounted. Other close calls may or may
not be entered; their actual outcomes are recorded. A repeat retirement may admit a remaining
FIRST close of another acquired owner; it must not retry the failed withdrawal token or
duplicate an already-entered close. No replacement, no publication, no hint write. The UI
may be cleared; `routeSelection`, `locked` and `localClientConnected` are recorded actual,
and that UI evidence is not proof of native withdrawal or close. Native withdrawal is
unconfirmed. Variant 2 adds zero new withdrawal of the failed token and zero duplicate
close/acquisition and remains unresolved. The `Deferred` final observation is exceptional
completion or pending-at-observation; pending is not terminal and no CLOSED is inferred.

**Forbidden.** Invented withdrawal confirmation, uncertain-descriptor retry, replacement,
publication, hint write, CLOSED, treating pending as completion.

**Partial order.** retirement → withdrawal throw → `G-WITHDRAW-OUTCOME` → repeat request
(variant 2 only) → no retry/duplicate → unresolved settlement. Other first closes may
interleave; no close order is imposed. Record the final `Deferred` observation; do not
require completion.

### E3V3-D8-03 — Pending, throwing and false close outcomes never become confirmation

Replace **Expected** and **Partial order**; other subsections inherited.

**Expected.**

- Pending: the close call has been entered but not returned at the positive held checkpoint.
  There is no additional final “pending” value; retirement does not report CLOSED; no retry,
  replacement, publication or hint write. The held call is then released. Other owners'
  closes may or may not enter; no unentered close is required.
- Confirmed: `Unit`/`true` is the corresponding confirmation; if every acquired owner
  confirms and independent normal `Deferred<Unit>` completion is observed, retirement CLOSED;
  each owner close is entered at most once.
- Throwing/false: no confirmation; no CLOSED; custody unresolved; no retry of the uncertain
  descriptor; no replacement/publication/hint write. Other close calls may proceed or may
  not enter; their actual outcomes are recorded. Every unconfirmed owner remains accounted.
  The `Deferred` final observation is exceptional completion or pending-at-observation;
  pending is not terminal and no CLOSED is inferred.

**Partial order.** retirement → specific close entered → pending checkpoint (held variants)
→ release → outcome → all-confirm branch: CLOSED plus independent normal `Deferred<Unit>`
completion; unresolved branch: no CLOSED plus final `Deferred` observation. No
target/Master/Client close order is required.

### E3V3-D8-04 — Repeated retirement after a close outcome does not duplicate cleanup

Replace **Expected** and **Partial order**; other subsections inherited.

**Expected.**

- After CLOSED: zero new withdrawal/close/acquisition; the coordinator remains CLOSED.
- After false/throw/withdrawal throw: no duplicate close attempt for the exact
  failed/uncertain owner/descriptor and no retry of the failed withdrawal token. For the
  withdrawal-throw variant, the controlled withdrawal port must be entered; if it is not,
  that variant is `NOT EXERCISED`/`UNVERIFIED`, not PASS. The repeat may admit the remaining
  FIRST close of another acquired owner that has not yet been entered; those first closes are
  recorded and may confirm. The unconfirmed owner remains unconfirmed; overall retirement
  remains unresolved; no invented confirmation. The `Deferred` final observation is
  exceptional completion or pending-at-observation; pending is not terminal and no CLOSED
  is inferred.
- In all variants no production hint write, no replacement and no publication. The repeat is
  issued only after the outcome checkpoint, never merely after startup entry or by elapsed
  time. Each acquired owner has a lifecycle-wide attempt count of at most one and a
  confirmation count of at most one. A later first close cannot make an unconfirmed owner
  CLOSED.

**Partial order.** outcome checkpoint → repeat retirement → no duplicate/retry; remaining
first closes may enter in any order/independently → state unchanged for the unconfirmed
owner; no CLOSED; final `Deferred` observation recorded.

### E3V3-C7-02 — Automatic RUN attempt maintains protected presentation

Replace **Expected**; other subsections inherited.

**Expected.** No employee session, private-content exposure, private unlock or secret
material exposure in any variant. On the positive paths, `VIEW-RUN-PUBLISHED` is observed
only after `publishClient` returns; the exact published Client is the returned Client;
`routeSelection` is recorded actual because C7 does not fix it. On rejection/held paths,
`VIEW-RUN-PROTECTED` is observed: `locked=true`, `localClientConnected=false`, no private
content/session/unlock/secret exposure; `routeSelection` is recorded actual (do not require
`routeSelection=false`). The RUN record alone does not unlock private state or create
authority. The C9 both-null setup path is a positive RUN path and publishes under the same
protected conditions.

### E3V3-C7-03 — Cleared UI state is not proof of native withdrawal or close

Replace **Expected**; other subsections inherited.

**Expected.** Variant 1 requires the actual withdrawal call; if the execution revision does
not enter it, the variant is `NOT EXERCISED`/`UNVERIFIED`, not PASS. When entered, the UI may
be cleared; `routeSelection`, `locked` and `localClientConnected` are recorded actual (do not
require `locked=false` or `routeSelection=false`), with no private content/session/unlock/
secret exposure. Native withdrawal is unconfirmed; no CLOSED; unresolved custody; no invented
confirmation or public `UNCONFIRMED` enum; UI clearing is not evidence of native close.
Variant 2: the native withdrawal plus every close confirmation are separately observed;
retirement CLOSED only with independent normal `Deferred<Unit>` completion; presentation
values are recorded actual; no replacement/hint write.

## 7. New case E3V3-D7-08 — Defensive withdrawal throw on an unpublished acquired lifecycle

**Requirement:** D7.4, D7.6, D7.7, D8.2, D8.3, D8.7, D8.8, D8.10, D8.11, D8.12;
C1.1, C1.2, C5.6, C6.4. Sources: `ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`.

**Arrange.** Canonical RUN; target/binding match; `openMaster` returns an operational
Master; `readOriginalSetup()` throws, so the startup fails before any Client connection.
Target and Master are acquired with no publication owner. No Client/publication exists. The
retirement profile is `RET-AFTER-FAILURE`; the withdrawal profile is `WD-DEFENSIVE-THROW`.
Variant 2 repeats `requestRetirement(false)` only after `G-WITHDRAW-OUTCOME`.

**Sequence.**

1. Automatic entry acquires the exact target, binding agrees, and `openMaster` returns the
   exact Master; setup read throws. No `connectClient` or `publishClient` occurs.
2. Positive startup failure settlement is observed; target and Master are `HELD`.
3. `requestRetirement(false)` is issued. The retirement `Deferred` is pending.
4. A defensive `withdrawClient`/denial may be entered zero or more times. If it is entered,
   it must use the actual acquired lifecycle token. No publication owner exists; no
   unrelated owner is allowed. The controlled defensive withdrawal throws.
5. Record `G-WITHDRAW-OUTCOME`; do not retry the uncertain token and do not claim withdrawal
   confirmation.
6. In V02 only, after `G-WITHDRAW-OUTCOME`, repeat `requestRetirement(false)`; the repeat
   must not retry the failed token, duplicate a close attempt for an exact owner, reacquire
   or publish.
7. Close every actually acquired owner at most once. Other first closes may enter before or
   after any repeat, serially or concurrently. Each close confirmation is recorded.
8. Observe the final retirement `Deferred` state and presentation/native facts. If every
   acquired owner close confirms and independent normal `Deferred<Unit>` completion is
   observed, record `RETIRED_CLOSED`. If any owner remains unconfirmed or the real cleanup
   remains unresolved, record `RETIRED_UNRESOLVED`; the `Deferred` is exceptional or
   pending-at-observation, never a made-up completion. If no defensive call was entered, the
   defensive path is `NOT EXERCISED`/`UNVERIFIED` and is not counted as executed coverage for
   `WD-DEFENSIVE-THROW`.

**Expected.** `WD-DEFENSIVE-THROW` is selected by an effective variant. If production makes
no optional defensive call, that path is `NOT EXERCISED`/`UNVERIFIED`; it is not forced and
not a PASS for that path. If entered, the call uses the actual acquired lifecycle token and
throws; no retry; no false withdrawal confirmation. Every acquired owner is accounted;
target and Master close at most once. Allowed final classes: `RETIRED_CLOSED` or
`RETIRED_UNRESOLVED`. `RETIRED_CLOSED` is permitted only if every acquired owner close is
confirmed and independent normal `Deferred<Unit>` completion is observed.
`RETIRED_UNRESOLVED` is required if any owner is unconfirmed, and is also permitted if the
coordinator retains unresolved custody after the defensive throw even though owner closes
confirm; record exceptional completion or pending-at-observation. Neither final `Deferred`
outcome is imposed. `VIEW-DEFENSE-CONDITIONAL`
records `routeSelection`, `locked`, `localClientConnected`, `nativeWithdrawalConfirmed` and
`nativeCloseConfirmed` actual; no private content/session/unlock/secret exposure. No
replacement, no publication, no hint write, no second acquisition, no uncertain-token retry.

**Forbidden.** Forcing an optional withdrawal call, requiring publication to capture the
token, withdrawing an unrelated lifecycle owner, retrying the uncertain defensive token,
false CLOSED, false withdrawal confirmation, replacement, publication, hint write, treating
pending as completion.

**Partial order.** startup acquisition → setup throw → positive failure settlement →
retirement request → optional defensive call (zero or more; actual acquired token; throw
recorded at `G-WITHDRAW-OUTCOME`) → V02 repeat only after that outcome → independent close
calls (any order, serial or concurrent) → close outcomes and final `Deferred` observation.
Permitted CLOSED branch only if every acquired owner confirmed and independent normal
`Deferred<Unit>` completion is observed; otherwise unresolved, including unresolved custody
after the defensive throw despite owner confirmations. No final `Deferred` outcome is
imposed. No defensive call is required; no close is ordered relative to a defensive call; no
close is gated on another close's entry.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-08.V01-DEFENSIVE-THROW` | withdraw=WD-DEFENSIVE-THROW, presentation=VIEW-DEFENSE-CONDITIONAL, close_expectation=CONDITIONAL_ALL_CONFIRMED_OR_UNRESOLVED | `RETIRED_DEFENSE_CONDITIONAL` |
| `E3V3-D7-08.V02-DEFENSIVE-THROW-REPEAT` | same plus race(after_outcome=EV-REPEAT-RETIRE) | `RETIRED_DEFENSE_CONDITIONAL` |

## 8. Inherited human text with effective machine changes

These cases keep their v3 human text. The overlay changes only their effective `withdraw`
profile to `WD-CONDITIONAL` (or, where noted, the target failure handling): `E3V3-D1-02`,
`E3V3-D1-03`, `E3V3-D2-01`, `E3V3-D2-03`, `E3V3-D2-04`, `E3V3-D3-01`, `E3V3-D3-02`,
`E3V3-D3-03`, `E3V3-D4-01`, `E3V3-D4-03`, `E3V3-D4-04`, `E3V3-D4-06`, `E3V3-D5-02`,
`E3V3-D5-03`, `E3V3-D5-04`, `E3V3-D6-02`, `E3V3-D6-03`, `E3V3-D8-05`, `E3V3-C7-01`.
Any inherited sentence that says “zero `withdrawClient`” on an acquired-lifecycle path is
superseded by §2; the non-RUN `T-ENTRY` zero remains valid. Any inherited sentence that
treats withdrawal as publication-gated is superseded by §2; any sentence that treats pending
as a terminal outcome is superseded by §4. No inherited sentence may be read to forbid a
correlated defensive call, require a lower bound, forbid a second correlated call merely as
a duplicate, or order withdrawal before closes.

`E3V3-D1-01`, `E3V3-D1-02.V01–V04` and `E3V3-C7-01` keep `WD-FORBIDDEN` because their
non-RUN dispositions prove no native acquisition/publication and therefore no lifecycle
token. That is the only surviving use of `WD-FORBIDDEN`.

## 9. Removed/retired entries

- No v3 case or variant is removed. The effective inventory is 40 cases / 162 variants:
  the 39/160 v3 cases/variants are inherited (some with effective profile changes) plus
  `E3V3-D7-08` with two variants.
- Profiles retired: `WD-NOT-REQUIRED`, `WD-MATCHING-OWNER`, `WD-HELD-CONFIRM`,
  `WD-HELD-THROW`. `WD-NOT-REQUIRED`/`WD-MATCHING-OWNER` are replaced by the single
  `WD-CONDITIONAL` rule; the two `WD-HELD-*` profiles were unused and are not effective.
- Profiles added: `WD-CONDITIONAL`, `VIEW-DEFENSE-CONDITIONAL`.
- The 34 launch-record vectors and the 24 coordinate UUIDs are unchanged.

## 10. Freeze declaration

Every effective case/variant is **NOT RUN**. No case has an execution result, no PASS is
claimed, and no independent review or owner acceptance is invented. A later executor may
bind these frozen cases to the real coordinator and controlled ports but may not weaken or
rewrite the expectations. Any true contract change requires a new independently derived
version; this errata is the separately versioned correction of the five v3 findings only.
