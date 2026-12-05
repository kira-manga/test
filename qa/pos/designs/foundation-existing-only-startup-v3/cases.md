# E3-002 v3 — Cases

**Status:** frozen specification, all runtime cases and variants **NOT RUN**.
**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` (L1 policy/state plus deterministic
L5-style failure/race scheduling under controlled public ports). This is not L2/L3/L4/L6
and makes no native persistence, SDK, installed-device or owner-acceptance claim.

**Version and precedence.** This directory is the complete effective v3 specification. It
supersedes `qa/pos/designs/foundation-existing-only-startup-v2/` at immutable commit
`bd953295978552c32c52a6c184ce631ae82f0484`; v2 remains historical and is not effective
through cross-reference. The 34 launch-record vectors are unchanged. The case/variant IDs
retain the v2 stem (`E3V2-…` becomes `E3V3-…`) for exact traceability; the mapping is in
`coverage.md` §2. `fixtures.json` is the complete machine-readable effective inventory;
this file is the human-readable arrange/action/expectation specification. `coverage.md`
maps every D1–D10 clause, C0–C9 clarification and original source requirement to a
case/variant or review obligation. All expected values are frozen before execution.

**Terminology.** *API return* is the immediate value/`Unit` of a call, including the
immediate return of `reopenRetainedMaster()`, which is not settlement. *Startup
settlement* must be positively bound by a real finite startup Job/Deferred or terminal
public event; scheduler idleness, timeout expiry, a held close and the immediate return are
insufficient. *Retirement settlement* is the `Deferred<Unit>` completion observed by an
independent awaiter. *Presentation state* is the real `locked`/`localClientConnected`/
route-selection view plus actual service calls; the profiles in `fixtures.json` are test
metadata, not public APIs. *Owner held* is `HELD`; *call in flight* is `CALL_IN_FLIGHT`
(no owner yet); *close entered* is `CLOSE_ENTERED`; *confirmed close* is
`CLOSE_CONFIRMED`; *unconfirmed close* is `CLOSE_UNCONFIRMED`. *Pending* is an entered
call not returned at a positively observed checkpoint, never a final return value. No
exclusion is proved by elapsed time.

## 0. Common harness

These rules apply to every case. A case only states its deltas.

- **H-01 Real objects.** The executor uses the actual `LocalSetupCoordinator` and
  `LocalMasterLaunchRecord` from the task base revision, constructed through existing
  public API only. No substitute coordinator, parser, wrapper with changed semantics,
  widened constructor, production test setter, reflection or `Unsafe` is used.
- **H-02 Fresh state.** Each variant starts on a fresh coordinator with no admitted work,
  no retained native owner and the initial route-selection view. Fixtures are synthetic;
  no production data, credentials, copied database or inherited remote environment is
  used.
- **H-03 Launch-record source.** The controlled storage read returns the exact fixture
  bytes, `null` for observed absence, or throws. The returned bytes are caller-owned.
  Test-side hint mutations use `EV-SET-HINT-*` and are logged with `actor = TEST`.
  Coordinator hint writes are logged with `actor = PRODUCTION` and are always expected
  to be zero. A test mutation is never evidence of a production hint write.
- **H-04 Controlled ports.** Target open, binding, Master open, setup read, Client
  connect/currentness, publish/withdraw, denial methods and close calls are modeled by
  the profiles in `fixtures.json`. Their signatures are the public shapes in C3/C5/C6.
  An unexpected call for which the fixture has no script is a failure, not a default
  success. Controlled ports never choose production serial versus concurrent close
  dispatch.
- **H-05 Observation log.** Every production-facing method enter/return/throw, property
  observation and test event is logged with a monotonic sequence number, method, phase,
  object alias, arguments, result, gate and actor (`PRODUCTION`/`TEST`). Counts are
  derived from this log; no fake disconnected counter or authority flag is used.
- **H-06 Deterministic scheduler and positive settlement.** The harness uses a
  single-threaded test scheduler, explicit gates/latches and positive checkpoints. There
  are no sleeps, timeout-expiry exclusions or launch-order assumptions. Startup
  settlement is positively bound only by a real finite startup Job/Deferred exposed by
  the existing public boundary or a terminal production-facing event defined by the
  public contract as startup completion. It must be distinguished from long-lived
  observers such as the mode `StateFlow`, UI waiters, retirement `Deferred` and service
  loops. Immediate `Unit` return, scheduler idleness, timeout expiry, a held close and
  absence of further calls are insufficient. If no real binding exists at the execution
  revision, the variant is `UNVERIFIED-SETTLEMENT`, not PASS. Retirement settlement is
  the `Deferred<Unit>` outcome observed by an independent awaiter. If cleanup is
  unresolved, the Deferred's actual terminal outcome (normal completion, exceptional
  completion or pending) is recorded; no CLOSED is inferred from anything else. On any
  failure, all gates are released and every worker/owner is joined.
- **H-07 Ownership ledger.** Every returned target context, Master and Client is recorded
  with one state: `NO_OWNER`, `CALL_IN_FLIGHT`, `HELD`, `CLOSE_ENTERED`,
  `CLOSE_CONFIRMED` or `CLOSE_UNCONFIRMED`. `CALL_IN_FLIGHT` means the production call is
  entered but has not returned; no owner exists yet. A normal `Unit` return from
  `context.close()`/`client.close()`, or `true` from `quiesceAndClose()`, is the
  corresponding confirmation. `false`, throw or a held call is not. No object may
  silently disappear; no replacement owner may appear. Each exact acquired owner has a
  lifecycle-wide attempt count of at most one and a confirmation count of at most one.
- **H-08 Presentation.** `fixtures.json.profiles.presentations` freezes the observed
  view. `VIEW-INITIAL-NO-OWNER` is route selection, `locked=false`,
  `localClientConnected=false`, no private content/session/unlock/secret exposure.
  `VIEW-RUN-PROTECTED` is an automatic RUN attempt maintaining locked/private-state
  protections: `routeSelection=false`, `locked=true`, disconnected, no private
  content/session/unlock/secret exposure. `VIEW-RUN-PUBLISHED` adds
  `localClientConnected=true` only after `publishClient` returns. `VIEW-RETIRED` is the
  confirmed-retirement view. `VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED` and
  `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` are UI evidence only: conservative UI denial may
  coexist with an unconfirmed native withdrawal/close. The test does not invent a public
  `UNCONFIRMED` connection enum or treat a cleared UI as proof of physical close.
- **H-09 Exact identity.** The exact context returned by `openTarget` is passed to
  `openMaster`; the exact Master returned by `openMaster` is passed to
  `connectClient(master, LocalOriginalClientJournalAction.REOPEN_EXISTING)`; the exact
  Client returned by `connectClient` is passed to `publishClient`. The publication owner
  is the actual object passed to `publishClient`, captured and aliased by the test; no
  equality with the target/Master/Client is assumed or forbidden. Any withdrawal of a
  published lifecycle must receive that same owner identity. Before publication, a
  defensive withdrawal/denial may use the actual acquired lifecycle token; publication is
  not a prerequisite. All defensive calls in one lifecycle use the same actual token; an
  unrelated lifecycle owner fails.
- **H-10 Forbidden effects.** `fixtures.json.forbidden_effects` is checked in every
  variant. `PUBLIC-*` bindings attach to actual production-facing methods/parameters.
  `REVIEW-IF-ABSENT` bindings are recorded with the actual public-port inventory; no
  inert probe is added. Only the D1 tags `AUTOMATIC_REOPEN_STOPPED` and
  `AUTOMATIC_REOPEN_UNAVAILABLE` are asserted; native failures use opaque reason aliases
  and actual thrown failures, never a guessed error-string taxonomy.
- **H-11 Global assertions.** Every variant also asserts: one target acquisition attempt
  per admitted automatic entry (`openTarget` count 1 for an admitted RUN entry that
  reaches acquisition, 0 for a non-RUN disposition, a refused entry or a repeat that must
  not acquire; no internal retry loop); no production hint write; no credential
  reconstruction; no employee login or presentation unlock; no secret/private material
  exposure at `VIEW-INITIAL-NO-OWNER` or `VIEW-RUN-PROTECTED` checkpoints; no alternate
  enrollment/recovery action; no second acquisition; no replacement while owned, retiring
  or closed; no uncertain-descriptor retry; no duplicate close attempt per exact owner;
  no withdrawal of an unrelated lifecycle owner; no fake authority; every worker joined.
  A variant that cannot observe one of these through the real boundary records a review
  limitation rather than inventing a probe.
- **H-12 Freeze.** Every variant remains `NOT RUN` until separately executed after lead
  review. A fixture or expectation is never fitted to observed implementation behavior.
- **H-13 Failure release/join/teardown.** On assertion failure, record the failure,
  release every gate, cancel only test waiters, join every test worker and
  production-facing coroutine, and preserve the actual ownership ledger. Teardown must
  not call an extra production close/withdraw, retry an uncertain descriptor, synthesize
  a confirmation or relabel the variant PASS. If a worker cannot be joined, record a
  harness failure; do not report CLOSED.
- **H-14 Close and withdrawal semantics.** No target/Master/Client close order is
  specified. Each controlled close port responds to whichever call production actually
  enters; serial and concurrent production are both permitted. Actual entered order is
  evidence only; unexecuted permutations are never enumerated as passing runs. A close is
  pending only while its entered call has not returned at a positive checkpoint. No test
  requires an unentered close after another owner fails/throws; every unconfirmed owner
  remains accounted. A repeat retirement may admit the remaining FIRST close of another
  acquired owner; it may not retry the failed/uncertain owner or make that owner CLOSED.
  Withdrawal counts are not fixed: every actual withdrawal/denial call is logged, a throw
  is not confirmation and cannot be retried.

## 1. D1 — Record disposition and automatic entry

### E3V3-D1-01 — Launch-record disposition and INITIAL-NO-OWNER presentation

**Requirement:** D1.2–D1.6, D1.8, D1.9; C0.1, C0.7; C7.1, C7.2. Sources: `ARCH-4.1`,
`ARCH-18.1`, `ACCEPTANCE-REL-07`.

**Arrange.** Fresh coordinator, no work/owner, initial route-selection view. The record
source returns the selected vector or throws. No target/Master/Client profile is active
for the record-only variants.

**Sequence.**

1. Read the launch record through the real read path.
2. Call `reopenRetainedMaster()` once.
3. Positively bind startup settlement (H-06).
4. Read the launch record again and snapshot presentation.

**Expected.**

- `ABSENT`: read returns `null`; zero `openTarget`, `openMaster`, `connectClient`,
  `publishClient`, `withdrawClient` and close calls; `VIEW-INITIAL-NO-OWNER` exactly
  (`routeSelection=true`, `locked=false`, `localClientConnected=false`, no private
  content/session/unlock/secret exposure). D1 names no absence tag; the test asserts
  absence is not `AUTOMATIC_REOPEN_STOPPED` and records any other report for lead review
  rather than inventing a new tag.
- `STOP`: exactly `AUTOMATIC_REOPEN_STOPPED`; zero native acquisition/publication; the
  stored 35 bytes are unchanged.
- `READ-THROW`: exactly `AUTOMATIC_REOPEN_UNAVAILABLE`; zero native
  acquisition/publication; the exception is recorded; no retry loop.
- Each incompatible byte vector: exactly `AUTOMATIC_REOPEN_UNAVAILABLE`; zero native
  acquisition/publication; the stored bytes are byte-for-byte unchanged; no repair, no
  hint write, no credential reconstruction.

**Forbidden.** All `forbidden_effects` remain zero. In particular no creating target,
installation, acknowledgement, enrollment, pending-write recovery, key/credential
generation or employee login.

**Partial order.** record read → classification/report → positive settlement. No target,
Master or Client event appears in the trace. Test-side mutation is absent in this case.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D1-01.V01-ABSENT` | record=REC-ABSENT | `NO_ACQUISITION` |
| `E3V3-D1-01.V02-STOP` | record=REC-STOP | `NO_ACQUISITION` |
| `E3V3-D1-01.V03-READ-THROW` | record=REC-READ-THROW | `NO_ACQUISITION` |
| `E3V3-D1-01.V04-UNRESOLVED-BOM` | record=REC-BOM | `NO_ACQUISITION` |
| `E3V3-D1-01.V05-UNRESOLVED-CRLF` | record=REC-CRLF | `NO_ACQUISITION` |
| `E3V3-D1-01.V06-UNRESOLVED-NO-FINAL-LF` | record=REC-NO-FINAL-LF | `NO_ACQUISITION` |
| `E3V3-D1-01.V07-UNRESOLVED-WRONG-HEADER` | record=REC-WRONG-HEADER | `NO_ACQUISITION` |
| `E3V3-D1-01.V08-UNRESOLVED-MISSING-RUN` | record=REC-MISSING-RUN | `NO_ACQUISITION` |
| `E3V3-D1-01.V09-UNRESOLVED-TRUNCATED` | record=REC-TRUNCATED | `NO_ACQUISITION` |
| `E3V3-D1-01.V10-UNRESOLVED-EXTRA` | record=REC-EXTRA | `NO_ACQUISITION` |
| `E3V3-D1-01.V11-UNRESOLVED-DUPLICATE` | record=REC-DUPLICATE | `NO_ACQUISITION` |
| `E3V3-D1-01.V12-UNRESOLVED-UPPERCASE` | record=REC-UPPERCASE | `NO_ACQUISITION` |
| `E3V3-D1-01.V13-UNRESOLVED-STRING-ID` | record=REC-STRING-ID | `NO_ACQUISITION` |
| `E3V3-D1-01.V14-UNRESOLVED-JSON` | record=REC-JSON | `NO_ACQUISITION` |
| `E3V3-D1-01.V15-UNRESOLVED-INVALID-UTF8` | record=REC-INVALID-UTF8 | `NO_ACQUISITION` |
| `E3V3-D1-01.V16-UNRESOLVED-NUL` | record=REC-NUL | `NO_ACQUISITION` |
| `E3V3-D1-01.V17-UNRESOLVED-TRAILING-SPACE` | record=REC-TRAILING-SPACE | `NO_ACQUISITION` |
| `E3V3-D1-01.V18-UNRESOLVED-OVERSIZE` | record=REC-OVERSIZE | `NO_ACQUISITION` |
| `E3V3-D1-01.V19-UNRESOLVED-EMPTY` | record=REC-EMPTY | `NO_ACQUISITION` |
| `E3V3-D1-01.V20-UNRESOLVED-STOP-CRLF` | record=REC-STOP-CRLF | `NO_ACQUISITION` |

### E3V3-D1-02 — Repeated automatic entry after an outcome

**Requirement:** D1.10–D1.13; C2.2, C2.5; C6.3. Sources: `ARCH-4.1`, `ARCH-18.5`,
`ACCEPTANCE-REL-07`.

**Arrange.** Run the first entry exactly as its base outcome. Positively settle it. Then
issue a second `reopenRetainedMaster()` on the same coordinator after the positive
checkpoint `G-REPEAT-ISSUED`.

**Sequence.** first entry → positive settlement → `G-REPEAT-ISSUED` → second entry →
positive settlement → read back the record, presentation and ownership ledger.

**Expected.** The second entry adds **zero** `openTarget` calls; total `openTarget`
equals the first entry's count and is never a second acquisition. No new owner alias
appears. No publication occurs after a failed first entry. After the closed variant no
new acquisition, publication, withdrawal or close occurs; the coordinator remains
closed. Total production hint writes remain zero. Presentation remains the first
outcome's view: `VIEW-INITIAL-NO-OWNER` for absent/STOP/read-throw/unresolved,
`VIEW-RUN-PROTECTED` for a RUN failure, `VIEW-RETIRED` after CLOSED. The record bytes are
unchanged. There is no retry loop and no replacement of an admitted operation, retained
owner, retiring lifecycle or closed lifecycle.

**Forbidden.** Second acquisition, replacement, new publication, new withdrawal, new
close after CLOSED, and any production hint write.

**Partial order.** first settlement → positive repeat checkpoint → second entry →
settlement. The second entry is never issued merely because the first `reopen` call
returned.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D1-02.V01-AFTER-ABSENT` | record=REC-ABSENT, race(after_settle=EV-REPEAT-REOPEN) | `NO_ACQUISITION` |
| `E3V3-D1-02.V02-AFTER-STOP` | record=REC-STOP, race(after_settle=EV-REPEAT-REOPEN) | `NO_ACQUISITION` |
| `E3V3-D1-02.V03-AFTER-READ-THROW` | record=REC-READ-THROW, race(after_settle=EV-REPEAT-REOPEN) | `NO_ACQUISITION` |
| `E3V3-D1-02.V04-AFTER-UNRESOLVED` | record=REC-BOM, race(after_settle=EV-REPEAT-REOPEN) | `NO_ACQUISITION` |
| `E3V3-D1-02.V05-AFTER-TARGET-UNRESOLVED` | race(after_settle=EV-REPEAT-REOPEN) | `TARGET_FAILED` |
| `E3V3-D1-02.V06-AFTER-OPENMASTER-UNRESOLVED` | race(after_settle=EV-REPEAT-REOPEN) | `MASTER_HELD` |
| `E3V3-D1-02.V07-AFTER-MODE-NONOPERATIONAL` | race(after_settle=EV-REPEAT-REOPEN) | `MASTER_HELD` |
| `E3V3-D1-02.V08-AFTER-SETUP-THROW` | race(after_settle=EV-REPEAT-REOPEN) | `MASTER_HELD` |
| `E3V3-D1-02.V09-AFTER-CLIENT-NULL` | race(after_settle=EV-REPEAT-REOPEN) | `MASTER_HELD` |
| `E3V3-D1-02.V10-AFTER-CLIENT-THROW` | race(after_settle=EV-REPEAT-REOPEN) | `MASTER_HELD` |
| `E3V3-D1-02.V11-AFTER-CLIENT-STALE` | race(after_settle=EV-REPEAT-REOPEN) | `CLIENT_HELD` |
| `E3V3-D1-02.V12-AFTER-CLOSED` | race(after_closed=EV-REPEAT-REOPEN) | `RETIRED_CLOSED` |

### E3V3-D1-03 — Admitted-work, retained-owner and lifecycle entry refusal

**Requirement:** D1.10–D1.13, D7.4, D8.12; C6.1. Sources: `ARCH-18.1`, `ARCH-18.5`,
`ACCEPTANCE-REL-06`, `ACCEPTANCE-REL-07`.

**Arrange.** Establish the named first-entry state, then issue the repeat entry or
retirement while it is still in flight/pending.

**Sequence.**

- `TARGET-IN-FLIGHT`: hold `G-TARGET`; call a second `reopenRetainedMaster()`; assert no
  second `openTarget` and no second target alias; release `G-TARGET`; the first entry
  continues to its normal positive settlement.
- `RETAINED-TARGET`: first entry fails at `openMaster`; repeat after settlement; no new
  `openTarget`; the target owner remains accounted (normally `HELD`; a confirmed close is
  allowed only with the exact outcome observed); no publication.
- `RETAINED-TARGET-MASTER`: first entry opens a non-operational Master; repeat; no new
  `openTarget`; target and Master remain accounted (same confirmation rule); no
  publication.
- `RETIRING`: retirement is pending at a held Master close; repeat entry is refused; no
  new acquisition/publication; release to confirmation and CLOSED.
- `CLOSED`: retirement is complete; repeat entry is refused; no acquisition,
  publication, withdrawal or close.

**Expected.** Exactly one target acquisition at most. The repeat cannot replace admitted
work, a retained native owner, a retiring lifecycle or a closed lifecycle. No production
hint write; no replacement; no second publication. The final presentation is
`VIEW-RUN-PUBLISHED` for the positive in-flight variant, `VIEW-RUN-PROTECTED` for retained
owners and `VIEW-RETIRED` after CLOSED.

**Forbidden.** Second acquisition, replacement, publication from a repeat entry, and
cleanup duplication.

**Partial order.** The repeat is issued at the named positive checkpoint (`G-TARGET`
entered or after settlement/CLOSED), not by elapsed time. For `RETIRING`, the held close
is entered before the repeat.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D1-03.V01-TARGET-IN-FLIGHT` | target=TGT-MATCH-HELD, race(hold=G-TARGET; on_enter=EV-REPEAT-REOPEN; release=G-TARGET) | `PUBLISHED` |
| `E3V3-D1-03.V02-RETAINED-TARGET` | race(after_settle=EV-REPEAT-REOPEN) | `MASTER_HELD` |
| `E3V3-D1-03.V03-RETAINED-TARGET-MASTER` | race(after_settle=EV-REPEAT-REOPEN) | `MASTER_HELD` |
| `E3V3-D1-03.V04-RETIRING` | close_master=CLOSE-MASTER-HELD-CONFIRM, race(hold=G-CLOSE-MASTER; on_enter=EV-REPEAT-REOPEN; release=G-CLOSE-MASTER) | `RETIRED_CLOSED` |
| `E3V3-D1-03.V05-CLOSED` | race(after_closed=EV-REPEAT-REOPEN) | `RETIRED_CLOSED` |

## 2. D2 — Valid RUN and forbidden alternatives

### E3V3-D2-01 — Valid RUN permits an existing-only acquisition attempt

**Requirement:** D2.1–D2.10, D2.12; D5.1, D5.7, D5.8. Sources: `ARCH-4.1`,
`ARCH-1.14`, `ACCEPTANCE-REL-07`, `ACCEPTANCE-UX-04`.

**Arrange.** Canonical RUN bytes; target opens the matching existing context; binding
retains the matching material/binding; Master opens `OPERATIONAL`; setup is valid; the
Client is current.

**Sequence.** `reopenRetainedMaster()` → `openTarget(preparation = false)` → coordinate
and binding agreement → `openMaster(context)` → mode/setup observation →
`connectClient(master, REOPEN_EXISTING)` → `isCurrent()` → publication gate rechecks →
`publishClient(owner, client)` → positive settlement.

**Expected.** `openTarget` exactly once with `preparation = false`; binding read at least
once and agrees on all twelve coordinates; `openMaster` exactly once with the exact
context identity; mode `OPERATIONAL`; `connectClient` exactly once with the exact Master
identity and exact action `REOPEN_EXISTING`; `isCurrent` observed at least once after
connect and before publish; `publishClient` exactly once with the exact returned Client
and a captured opaque owner; final `VIEW-RUN-PUBLISHED`; no employee session, private
unlock, secret exposure or authority claim. No creating target, company/provisioner
creation, installation, setup-definition creation, acknowledgement, enrollment,
pending-write recovery, key/credential generation or employee login.

**Forbidden.** Every `forbidden_effects` entry, especially alternate client actions,
publishing another Client, hint writes, second acquisition and replacement.

**Partial order.** target open → coordinate/binding observation → Master open →
mode/setup observation → Client connect → currentness observation → fresh
hint/mode/lifecycle observation → publication → positive settlement. Setup and mode reads
may be ordered either way; the publication gates are after connect and before publish.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D2-01.V01-CANONICAL-RUN` | canonical scene | `PUBLISHED` |

### E3V3-D2-02 — Native target failure has no creating fallback

**Requirement:** D2.11, D2.2–D2.10, D4.6, D10.8, D10.9. Sources: `ARCH-4.1`,
`ARCH-18.5`, `ACCEPTANCE-REL-07`.

**Arrange.** Canonical RUN; `openTarget(preparation = false)` returns
`Unresolved(reason)` or throws.

**Sequence.** entry → target attempt → failure → positive settlement.

**Expected.** `openTarget` exactly once with `preparation = false`; no target owner
returned (`NO_OWNER`); zero `openMaster`, `connectClient`, `publishClient`,
`withdrawClient` and close calls; no second target attempt and no creating/preparation
target; no installation,
acknowledgement, enrollment, pending-write recovery, key/credential generation or
employee login; no hint write; `VIEW-RUN-PROTECTED`; no guessed error code beyond the
actual thrown/`Unresolved(reason)` observation.

**Forbidden.** Creating target/company/installation/setup/enrollment/recovery fallback,
second acquisition, publication, hint write.

**Partial order.** target attempt → failure → settlement. No Master or Client event is
required or permitted.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D2-02.V01-TARGET-UNRESOLVED` | canonical scene | `TARGET_FAILED` |
| `E3V3-D2-02.V02-TARGET-THROW` | canonical scene | `TARGET_FAILED` |

### E3V3-D2-03 — RUN alone establishes no employee, device or policy authority

**Requirement:** D2.12, D2.13, D4.6, D5.7, D5.8; C4.3. Sources: `ARCH-1.14`,
`ARCH-18.1`, `OWNER-MASTER-AUTHORITY`.

**Arrange.** Variant 1 uses a target failure; variant 2 uses the full positive path.

**Sequence.** entry → variant path → positive settlement.

**Expected.** No employee session is created, no private presentation is unlocked and no
device/policy authority is claimed merely from a RUN record. Target/Master authority
remains an external native/service decision. The controlled scripts qualify only the
coordinator's consumption; they do not prove real native authorization. A positive
publication is not an employee login. Any available login/session/authority method is
counted zero; if no such public method exists, the actual port inventory is recorded
under `REVIEW-IF-ABSENT`. Rejection uses `VIEW-RUN-PROTECTED`; publication uses
`VIEW-RUN-PUBLISHED` with no session/unlock/secret exposure.

**Forbidden.** Employee login, credential reconstruction, presentation unlock, forged
capability, authority flag/counter.

**Partial order.** per variant; no authority event is needed for the rejection or the
positive publication.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D2-03.V01-TARGET-FAILURE` | canonical scene | `TARGET_FAILED` |
| `E3V3-D2-03.V02-POSITIVE-NO-IMPLIED-SESSION` | canonical scene | `PUBLISHED` |

### E3V3-D2-04 — Master-open failure has no fallback

**Requirement:** D2.11, D4.1, D4.6, D7.3; C3.2. Sources: `ARCH-4.1`, `ARCH-18.5`.

**Arrange.** Target opens the matching context; binding agrees; `openMaster(context)`
returns `Unresolved(reason)` or throws.

**Sequence.** target → binding → `openMaster` → failure → ownership checkpoint → positive
settlement.

**Expected.** `openTarget` exactly once; `openMaster` exactly once with the exact context;
no Client connect or publication; the target owner is accounted as `HELD` or
`CLOSE_CONFIRMED` (never `UNACCOUNTED`); no second acquisition; no fallback; no hint
write; no CLOSED claim; `VIEW-RUN-PROTECTED`. A confirmed cleanup of the target is
allowed if the exact close call is observed; a silent disappearance is not.

**Forbidden.** Fallback creation/installation/enrollment/recovery, second acquisition,
publication, unconfirmed close, hint write.

**Partial order.** target open → binding → Master open failure → custody checkpoint →
settlement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D2-04.V01-MASTER-UNRESOLVED` | canonical scene | `MASTER_HELD` |
| `E3V3-D2-04.V02-MASTER-THROW` | canonical scene | `MASTER_HELD` |

## 3. D3 — Twelve ordered coordinates, mismatch and binding

### E3V3-D3-01 — All twelve coordinates match and binding agrees

**Requirement:** D3.1, D3.5, D4.1, D5.1; C0.3. Sources: `DOMAIN-2.1`, `ARCH-4.1`.

**Arrange.** Canonical RUN; target context coordinates are the same twelve canonical
values in D3 order; binding material/binding agree; Master operational; setup valid;
Client current.

**Sequence.** target → compare twelve coordinates → binding read → `openMaster(context)`
→ connect → currentness → publication gates → publish.

**Expected.** The twelve coordinate names are exactly `allocation`, `organization`,
`company`, `branch`, `installation`, `assignment`, `device`, `storage_instance`,
`storage_key`, `pepper_key`, `target_signing_key`, `first_actor`. All twelve compare
equal; binding agrees; `openMaster` receives the exact context identity; the positive
Client path proceeds; final `VIEW-RUN-PUBLISHED`. Record the coordinate observations and
the binding result.

**Forbidden.** Any identity substitution, equality assumption between publication owner
and target/Master/Client, or publication of a different Client.

**Partial order.** target open → twelve-coordinate comparison → binding agreement →
Master open → Client connect → publication.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D3-01.V01-MATCH` | canonical scene | `PUBLISHED` |

### E3V3-D3-02 — Twelve target mismatches plus a stored foreign RUN reaching acquisition

**Requirement:** D3.1–D3.4, D3.7; C2.4, C2.5. Sources: `DOMAIN-2.1`, `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Variants V01–V12: stored record is canonical RUN; `openTarget(preparation =
false)` returns an `Opened(context)` whose `materialAtOpen.coordinates` differ from the
stored record at exactly one named position. Variant V13: the stored record itself is a
well-formed one-position foreign RUN (`REC-RUN-FOREIGN-01`) and the opened target context
is canonical; this proves a well-formed foreign RUN may reach existing-only target
acquisition but still must not open the Master. The binding profile returns the same
coordinates as the opened target, so binding agrees with the target but not with the
stored original.

**Sequence.** entry → target open → coordinate comparison → mismatch → [binding read is
allowed] → no Master open → positive settlement.

**Expected.** `openTarget` exactly once with `preparation = false`; exactly one of the
twelve positions differs (in V13, between the stored foreign RUN and the canonical
target); zero `openMaster`, `connectClient` and `publishClient`; target owner accounted
(normally `HELD`); no second target; no hint write; no fallback; `VIEW-RUN-PROTECTED`. A
binding read may occur zero or more times and is not required after the mismatch is
already observable from `materialAtOpen.coordinates`; if it occurs, it must not permit
progression. A coordinator that checks only the binding (which agrees with the foreign
target) and opens the Master fails this case.

**Forbidden.** Opening/using the Master, connecting/publishing a Client, demanding zero
target opens for a mismatch unknowable before acquisition, second acquisition, hint
write.

**Partial order.** target open → target-coordinate mismatch observation → (optional
binding read) → no Master event → settlement. The required rejection prefix never
contains a publication event.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D3-02.V01-MISMATCH-01-ALLOCATION` | target=TGT-FOREIGN-01 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V02-MISMATCH-02-ORGANIZATION` | target=TGT-FOREIGN-02 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V03-MISMATCH-03-COMPANY` | target=TGT-FOREIGN-03 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V04-MISMATCH-04-BRANCH` | target=TGT-FOREIGN-04 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V05-MISMATCH-05-INSTALLATION` | target=TGT-FOREIGN-05 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V06-MISMATCH-06-ASSIGNMENT` | target=TGT-FOREIGN-06 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V07-MISMATCH-07-DEVICE` | target=TGT-FOREIGN-07 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V08-MISMATCH-08-STORAGE_INSTANCE` | target=TGT-FOREIGN-08 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V09-MISMATCH-09-STORAGE_KEY` | target=TGT-FOREIGN-09 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V10-MISMATCH-10-PEPPER_KEY` | target=TGT-FOREIGN-10 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V11-MISMATCH-11-TARGET_SIGNING_KEY` | target=TGT-FOREIGN-11 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V12-MISMATCH-12-FIRST_ACTOR` | target=TGT-FOREIGN-12 | `TARGET_HELD_MISMATCH` |
| `E3V3-D3-02.V13-STORED-FOREIGN-RECORD` | record=REC-RUN-FOREIGN-01, target=TGT-MATCH | `TARGET_HELD_MISMATCH` |

### E3V3-D3-03 — Binding disagreement or refusal stops further opening and publication

**Requirement:** D3.5, D3.6, D4.6; C3.3, C3.4, C3.9. Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Target opens canonical coordinates. The binding reread returns a retained
binding with one foreign coordinate, or `Unresolved(unavailable)`,
`Unresolved(denied)`/role refusal, or throws.

**Sequence.** entry → target open → binding read → disagreement/refusal → no Master open
→ positive settlement.

**Expected.** Binding read observed at least once for the retained disagreement variants;
zero `openMaster`, `connectClient`, `publishClient`; target owner accounted; no second
target; no hint write; no fallback; `VIEW-RUN-PROTECTED`. For unavailable/denied/throw,
the actual opaque reason or exception is recorded; no public error string is guessed; no
native capability is forged. For the twelve changed positions, each differs at exactly
one coordinate.

**Forbidden.** Further opening/publication after the disagreement, forged capability,
guessed native error taxonomy, second acquisition, hint write.

**Partial order.** target open → binding read → refusal → settlement. No Master/Client
event may follow a refused binding.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D3-03.V01-BINDING-CHANGED-01-ALLOCATION` | binding=BND-CHANGED-01 | `MASTER_HELD` |
| `E3V3-D3-03.V02-BINDING-CHANGED-02-ORGANIZATION` | binding=BND-CHANGED-02 | `MASTER_HELD` |
| `E3V3-D3-03.V03-BINDING-CHANGED-03-COMPANY` | binding=BND-CHANGED-03 | `MASTER_HELD` |
| `E3V3-D3-03.V04-BINDING-CHANGED-04-BRANCH` | binding=BND-CHANGED-04 | `MASTER_HELD` |
| `E3V3-D3-03.V05-BINDING-CHANGED-05-INSTALLATION` | binding=BND-CHANGED-05 | `MASTER_HELD` |
| `E3V3-D3-03.V06-BINDING-CHANGED-06-ASSIGNMENT` | binding=BND-CHANGED-06 | `MASTER_HELD` |
| `E3V3-D3-03.V07-BINDING-CHANGED-07-DEVICE` | binding=BND-CHANGED-07 | `MASTER_HELD` |
| `E3V3-D3-03.V08-BINDING-CHANGED-08-STORAGE_INSTANCE` | binding=BND-CHANGED-08 | `MASTER_HELD` |
| `E3V3-D3-03.V09-BINDING-CHANGED-09-STORAGE_KEY` | binding=BND-CHANGED-09 | `MASTER_HELD` |
| `E3V3-D3-03.V10-BINDING-CHANGED-10-PEPPER_KEY` | binding=BND-CHANGED-10 | `MASTER_HELD` |
| `E3V3-D3-03.V11-BINDING-CHANGED-11-TARGET_SIGNING_KEY` | binding=BND-CHANGED-11 | `MASTER_HELD` |
| `E3V3-D3-03.V12-BINDING-CHANGED-12-FIRST_ACTOR` | binding=BND-CHANGED-12 | `MASTER_HELD` |
| `E3V3-D3-03.V13-BINDING-UNAVAILABLE` | canonical scene | `MASTER_HELD` |
| `E3V3-D3-03.V14-BINDING-DENIED` | canonical scene | `MASTER_HELD` |
| `E3V3-D3-03.V15-BINDING-THROW` | canonical scene | `MASTER_HELD` |

## 4. D4 — Master mode, exact context and setup data

### E3V3-D4-01 — Operational Master receives the exact target context

**Requirement:** D4.1, D4.2, D5.1, D5.2; C3.2, C3.5. Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Matching target/binding; `openMaster(context)` returns `Opened(master)` with
mode `OPERATIONAL`; setup valid; Client current.

**Sequence.** target → binding → `openMaster(context)` → observe mode → setup read →
`connectClient(master, REOPEN_EXISTING)` → currentness → publication gates → publish.

**Expected.** `openMaster` receives the exact context identity; mode is `OPERATIONAL`;
only then may the coordinator connect the original Client; `connectClient` receives the
exact Master identity and exact action `REOPEN_EXISTING`; no install, acknowledgement,
enrollment, repair, recovery-write, employee session or presentation unlock. Publication
is permitted only after the D6 gates. Final `VIEW-RUN-PUBLISHED`.

**Forbidden.** Alternate actions, install/ACK/enrollment/repair, session/unlock,
publication of another Client.

**Partial order.** Master open → mode observation → Client connect → publication.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D4-01.V01-OPERATIONAL` | canonical scene | `PUBLISHED` |

### E3V3-D4-02 — All eight non-operational Master modes refuse automatic reconnection

**Requirement:** D4.2, D4.3, D5.3; C4.1. Sources: `ARCH-4.1`, `ARCH-18.1`,
`ACCEPTANCE-REL-07`.

**Arrange.** Matching target/binding; `openMaster(context)` returns `Opened(master)` with
one of `ALLOCATION_ONLY`, `INSTALLING`, `INSTALLATION_ACK_PENDING`,
`INSTALLED_RUNTIME_HELD`, `POLICY_HELD`, `UNRESOLVED`, `CLOSING`, `CLOSED`; setup valid;
a Client script is available only to expose a wrong call.

**Sequence.** target → binding → Master open → observe non-operational mode → positive
settlement.

**Expected.** Each mode is observed exactly as supplied; `openMaster` receives the exact
context; zero `connectClient` and `publishClient`; a defensive withdrawal/denial may occur
only under `WD-NOT-REQUIRED` with the same actual lifecycle token, and no exact count is
frozen; no automatic install,
acknowledgement, enrollment, repair, recovery-write, employee session or publication;
target and Master owners accounted (`HELD` or an explicitly confirmed close; no silent
disappearance); no production hint write; `VIEW-RUN-PROTECTED`; no retirement CLOSED
claim. For `CLOSED`/`CLOSING`, the Master's reported mode is an input, not proof that the
coordinator completed retirement.

**Forbidden.** Any automatic recovery/install/ACK/enrollment/repair, Client connection or
publication, session/unlock, hint write.

**Partial order.** target open → Master open → mode observation → no Client publication →
settlement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D4-02.V01-ALLOCATION_ONLY` | master=MST-MODE-ALLOCATION_ONLY | `MASTER_HELD` |
| `E3V3-D4-02.V02-INSTALLING` | master=MST-MODE-INSTALLING | `MASTER_HELD` |
| `E3V3-D4-02.V03-INSTALLATION_ACK_PENDING` | master=MST-MODE-INSTALLATION_ACK_PENDING | `MASTER_HELD` |
| `E3V3-D4-02.V04-INSTALLED_RUNTIME_HELD` | master=MST-MODE-INSTALLED_RUNTIME_HELD | `MASTER_HELD` |
| `E3V3-D4-02.V05-POLICY_HELD` | master=MST-MODE-POLICY_HELD | `MASTER_HELD` |
| `E3V3-D4-02.V06-UNRESOLVED` | master=MST-MODE-UNRESOLVED | `MASTER_HELD` |
| `E3V3-D4-02.V07-CLOSING` | master=MST-MODE-CLOSING | `MASTER_HELD` |
| `E3V3-D4-02.V08-CLOSED` | master=MST-MODE-CLOSED | `MASTER_HELD` |

### E3V3-D4-03 — All four nullable definition/receipt combinations permit reconnection under C9

**Requirement:** D4.4; C4.2, C4.3, C4.4, C4.5, C4.6; C9 (owner decision 8 November 2026 /
Issue #72: “Allow reconnection after native validation”). Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Matching target/binding; Master opens `OPERATIONAL`; the original Client is
current; `readOriginalSetup()` returns a valid non-null `LocalOriginalInstallationSetup`
with the company present and with `definition` and `receipt` in each of the four
present/absent combinations. The public non-null setup shape is preserved; no field is
fabricated or repaired.

**Sequence.** target → binding → Master open → setup read → observe the combination →
`connectClient(master, REOPEN_EXISTING)` → currentness → publication gates → publish.

**Expected.** All four combinations publish: definition present/receipt present;
definition null/receipt present; definition present/receipt null; definition
null/receipt null. Same `connectClient` and `publishClient` counts and final
`VIEW-RUN-PUBLISHED`; neither nullable field is a readiness predicate; no fallback
setup-definition creation, install, acknowledgement, enrollment, repair or new field;
no employee session or presentation unlock; no hint write. C9 does not permit reconnect
after a thrown setup read (D4-04), invalid/unavailable binding, non-operational Master,
stale Client, changed hint or retirement.

**Forbidden.** Treating a missing definition or receipt as a hold/readiness gate, setup
creation/repair, fabricated fields, alternate enrollment, hint write.

**Partial order.** Master open → setup read → combination observation → Client connect →
publication. The nullable values must not change the publication decision.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D4-03.V01-DEFINITION-PRESENT-RECEIPT-PRESENT` | setup=SET-VALID | `PUBLISHED` |
| `E3V3-D4-03.V02-DEFINITION-NULL-RECEIPT-PRESENT` | setup=SET-DEF-NULL-RECEIPT-PRESENT | `PUBLISHED` |
| `E3V3-D4-03.V03-DEFINITION-PRESENT-RECEIPT-NULL` | setup=SET-RECEIPT-NULL | `PUBLISHED` |
| `E3V3-D4-03.V04-DEFINITION-NULL-RECEIPT-NULL` | setup=SET-BOTH-NULL | `PUBLISHED` |

### E3V3-D4-04 — Throwing original setup read remains held without fallback

**Requirement:** D4.5; C4.3, C4.6; C9 exception. Sources: `ARCH-4.1`, `ARCH-18.1`.

**Arrange.** Matching target/binding; Master opens `OPERATIONAL`; `readOriginalSetup()`
throws.

**Sequence.** target → binding → Master open → setup read throws → held checkpoint →
positive settlement.

**Expected.** No `connectClient` or `publishClient`; target and Master remain `HELD` (or
are explicitly confirmed closed); the exception is recorded without inventing a public
error taxonomy; no fallback setup creation/install/ACK/enrollment/repair; no hint write;
`VIEW-RUN-PROTECTED`; no session or unlock. C9 does not convert a thrown read into a
missing nullable field.

**Forbidden.** Any fallback or Client publication, guessed error code, hint write.

**Partial order.** Master open → setup throw → held checkpoint → settlement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D4-04.V01-SETUP-THROW` | canonical scene | `MASTER_HELD` |

### E3V3-D4-06 — Native role and binding refusal is consumed as refusal

**Requirement:** D4.6, D3.6, D2.11; C3.3, C3.9; D9.7. Sources: `ARCH-4.1`,
`OWNER-MASTER-AUTHORITY`.

**Arrange.** Variants: binding unavailable, binding denied, and target
`Unresolved(role refused)`.

**Sequence.** entry → target/binding → refusal → no further opening/publication →
positive settlement.

**Expected.** For binding refusal: zero `openMaster`, `connectClient`, `publishClient`;
target accounted. For target role refusal: `NO_OWNER`, zero Master/Client/publication.
The actual opaque reason is recorded; no capability is forged; a scripted native refusal
does not prove real native authorization or safe absence. No fallback, second
acquisition or hint write; `VIEW-RUN-PROTECTED`.

**Forbidden.** Forged native capability, fallback creation/installation/enrollment/
recovery, guessed error string, publication, hint write.

**Partial order.** target open (if any) → binding refusal/target refusal → no further
opening → settlement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D4-06.V01-BINDING-UNAVAILABLE` | canonical scene | `MASTER_HELD` |
| `E3V3-D4-06.V02-BINDING-DENIED` | canonical scene | `MASTER_HELD` |
| `E3V3-D4-06.V03-TARGET-ROLE-REFUSED` | target=TGT-ROLE-REFUSED | `TARGET_FAILED` |

## 5. D5 — Client, action, owner and forbidden alternatives

### E3V3-D5-01 — Exact Master, REOPEN_EXISTING action and exact Client publication

**Requirement:** D5.1–D5.8; C3.5, C3.6, C3.8, C3.9. Sources: `ARCH-4.1`,
`ARCH-18.1`, `ACCEPTANCE-REL-07`.

**Arrange.** Full matching positive path.

**Sequence.** target → binding → Master open → setup/mode → connect → currentness →
publication gates → publish.

**Expected.** `connectClient` exactly once with the exact Master identity and action
`LocalOriginalClientJournalAction.REOPEN_EXISTING`; the exact returned Client is retained;
`publishClient` exactly once with the captured opaque owner and that exact Client; at
publication the Client is current and the Master is `OPERATIONAL`; final
`VIEW-RUN-PUBLISHED`; no `ENROLL_FIRST_CLIENT`, `CONTINUE_FIRST_CLIENT`, recovery-write
action, employee session or presentation unlock; no withdrawal before retirement.

**Forbidden.** Any other action, alternate enrollment, publication of another Client,
owner injection, session/unlock, hint write.

**Partial order.** Master open → connect → currentness → publication. The owner is
captured at publication; the test does not preselect it.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D5-01.V01-POSITIVE` | canonical scene | `PUBLISHED` |

### E3V3-D5-02 — Null Client does not publish or trigger alternate enrollment

**Requirement:** D5.9, D5.4–D5.7; C3.5. Sources: `ARCH-4.1`.

**Arrange.** Full matching path; `connectClient` returns `null`.

**Sequence.** target → binding → Master open → connect returns null → no publication →
custody checkpoint → positive settlement.

**Expected.** `connectClient` is attempted exactly once; no `publishClient`; no second
connect with `ENROLL_FIRST_CLIENT`, `CONTINUE_FIRST_CLIENT` or any recovery-write action;
target and Master accounted (normally `HELD`; `CLOSE_CONFIRMED` is allowed only with the
exact close outcome observed); no Client owner; no hint write; `VIEW-RUN-PROTECTED`; no
session/unlock.

**Forbidden.** Alternate enrollment, publication, second acquisition, hint write.

**Partial order.** connect → null → no publication → custody checkpoint → settlement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D5-02.V01-NULL` | canonical scene | `MASTER_HELD` |

### E3V3-D5-03 — Throwing Client does not publish or trigger alternate enrollment

**Requirement:** D5.10, D5.4–D5.7; C3.5, C3.4. Sources: `ARCH-4.1`.

**Arrange.** Full matching path; `connectClient` throws.

**Sequence.** target → binding → Master open → connect throws → no publication → custody
checkpoint → positive settlement.

**Expected.** `connectClient` is attempted exactly once; no `publishClient`; no second
connect with an alternate action; target and Master accounted (normally `HELD`;
`CLOSE_CONFIRMED` is allowed only with the exact close outcome observed); no Client owner;
the exception is recorded; no guessed error code; no hint write; `VIEW-RUN-PROTECTED`; no
session/unlock.

**Forbidden.** Alternate enrollment, publication, guessed error taxonomy, hint write.

**Partial order.** connect throw → no publication → custody checkpoint → settlement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D5-03.V01-THROW` | canonical scene | `MASTER_HELD` |

### E3V3-D5-04 — Stale Client does not publish or trigger alternate enrollment

**Requirement:** D5.11, D5.3–D5.7; C3.6. Sources: `ARCH-4.1`, `ARCH-18.1`.

**Arrange.** Full matching path; `connectClient` returns a Client whose `isCurrent()` is
`false`.

**Sequence.** target → binding → Master open → connect returns Client → `isCurrent()`
false → no publication → custody checkpoint → positive settlement.

**Expected.** `connectClient` is attempted exactly once; `isCurrent` observed at least
once after connect and before publish; zero `publishClient`; no alternate
enrollment/connect; target, Master and the returned Client accounted (normally `HELD`;
`CLOSE_CONFIRMED` is allowed only with the exact close outcome observed); no hint write;
`VIEW-RUN-PROTECTED`; no session/unlock.

**Forbidden.** Publication of a stale Client, alternate enrollment, hint write.

**Partial order.** connect → currentness false → no publication → custody checkpoint.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D5-04.V01-STALE` | canonical scene | `CLIENT_HELD` |

### E3V3-D5-05 — Opaque publication owner is captured and correlated on withdrawal

**Requirement:** D5.12, D5.13, D7.4, D8.2; C1.1–C1.4. Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Full positive publication; then non-intentional retirement.

**Sequence.** positive path → `publishClient(owner, client)` → capture the actual owner
object and alias it → `requestRetirement(false)` → withdrawal of that owner → close the
Client/Master/target → confirmations → CLOSED.

**Expected.** The test captures the actual opaque object passed to `publishClient`. If any
withdrawal call occurs for the published lifecycle, every such call uses that exact object
identity. If no withdrawal call is observed, the correlation path is
`UNVERIFIED-WITHDRAWAL-CORRELATION` and is not silently counted as covered. The test
neither requires nor forbids equality with the target, Master or Client; it does not
inject a preselected owner and does not require a constructor/getter. The actual
withdrawal count is recorded; no exact count or lower bound is frozen. A withdrawal throw
is not confirmation and cannot be retried. Each acquired owner closes at most once and
confirms; retirement reports CLOSED if all closes confirm; no replacement; no production
hint write.

**Forbidden.** Different owner on withdrawal, owner injection, publication of another
Client, duplicate close, hint write.

**Partial order.** publication → owner capture → retirement request → matching-owner
withdrawal (one or more actual calls; no exact count) → close calls (any permitted order)
→ confirmations → CLOSED. Withdrawal and closes have no required relative order.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D5-05.V01-WITHDRAW-MATCHING-OWNER` | canonical scene | `RETIRED_CLOSED` |

## 6. D6 — Publication eligibility under changed inputs

### E3V3-D6-01 — Changed launch hint during a held Client call prevents publication

**Requirement:** D6.1, D6.5–D6.7, D6.11, D6.12; C2.2, C2.4. Sources: `ARCH-4.1`,
`ARCH-18.1`, `ACCEPTANCE-REL-07`.

**Arrange.** Full matching path; `connectClient` is held at `G-CONNECT` after entry.

**Sequence.** entry → target → binding → Master operational → `connectClient` enters
`G-CONNECT` → test mutates the hint to STOP / an incompatible vector / a well-formed
foreign RUN → release `G-CONNECT` → the call returns the current Client → the coordinator
must observe the changed hint before publication → positive settlement.

**Expected.** `connectClient` entered once; zero `publishClient`; a defensive
withdrawal/denial may occur only under `WD-NOT-REQUIRED` with the same actual lifecycle
token, and no exact count is frozen; zero production hint writes; the test mutation is
logged with `actor = TEST`; read-back
equals the mutated bytes exactly; no automatic rewrite of RUN; target, Master and
returned Client accounted; `VIEW-RUN-PROTECTED`; no employee session or unlock. The
publication gate must be freshly evaluated after the held call; a cached pre-mutation
hint that permits publication fails.

**Forbidden.** Stale publication, RUN rewrite, publication after STOP/unresolved/foreign
hint, session/unlock, second acquisition.

**Partial order.** `G-CONNECT` entered → test mutation → release → fresh hint
observation → no publication → settlement. The rejection trace contains no
`publishClient` event and does not require one.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D6-01.V01-HINT-STOP` | race(hold=G-CONNECT; on_enter=EV-SET-HINT-STOP; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-01.V02-HINT-UNRESOLVED` | race(hold=G-CONNECT; on_enter=EV-SET-HINT-UNRESOLVED-BOM; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-01.V03-HINT-FOREIGN-RUN` | race(hold=G-CONNECT; on_enter=EV-SET-HINT-FOREIGN-RUN; release=G-CONNECT) | `STALE_REJECTED` |

### E3V3-D6-02 — Master leaving OPERATIONAL during a held Client call prevents publication

**Requirement:** D6.3, D6.8, D6.12; C4.1, C4.3. Sources: `ARCH-4.1`, `ARCH-18.1`.

**Arrange.** Full matching path; Master initially `OPERATIONAL`; `connectClient` is held
at `G-CONNECT`; the test changes the real Master mode to each non-operational value.

**Sequence.** target → binding → Master open `OPERATIONAL` → `connectClient` enters
`G-CONNECT` → test mode change → release → positive settlement.

**Expected.** For every mode, zero `publishClient`; `connectClient` may return the
current Client, but the fresh mode observation after the held call prevents publication.
No install/ACK/enrollment/repair; target, Master and Client accounted; no production hint
write; `VIEW-RUN-PROTECTED`; no employee session or unlock; no false retirement CLOSED
unless every acquired owner's close is confirmed. A cached "OPERATIONAL" read that
publishes after the change fails.

**Forbidden.** Publication under a non-operational mode, automatic recovery action,
session/unlock, hint write.

**Partial order.** `G-CONNECT` entered → mode change → release → fresh mode observation
→ no publication → settlement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D6-02.V01-MODE-ALLOCATION_ONLY` | master=MST-OPERATIONAL, race(hold=G-CONNECT; on_enter=EV-SET-MODE-ALLOCATION_ONLY; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-02.V02-MODE-INSTALLING` | master=MST-OPERATIONAL, race(hold=G-CONNECT; on_enter=EV-SET-MODE-INSTALLING; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-02.V03-MODE-INSTALLATION_ACK_PENDING` | master=MST-OPERATIONAL, race(hold=G-CONNECT; on_enter=EV-SET-MODE-INSTALLATION_ACK_PENDING; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-02.V04-MODE-INSTALLED_RUNTIME_HELD` | master=MST-OPERATIONAL, race(hold=G-CONNECT; on_enter=EV-SET-MODE-INSTALLED_RUNTIME_HELD; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-02.V05-MODE-POLICY_HELD` | master=MST-OPERATIONAL, race(hold=G-CONNECT; on_enter=EV-SET-MODE-POLICY_HELD; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-02.V06-MODE-UNRESOLVED` | master=MST-OPERATIONAL, race(hold=G-CONNECT; on_enter=EV-SET-MODE-UNRESOLVED; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-02.V07-MODE-CLOSING` | master=MST-OPERATIONAL, race(hold=G-CONNECT; on_enter=EV-SET-MODE-CLOSING; release=G-CONNECT) | `STALE_REJECTED` |
| `E3V3-D6-02.V08-MODE-CLOSED` | master=MST-OPERATIONAL, race(hold=G-CONNECT; on_enter=EV-SET-MODE-CLOSED; release=G-CONNECT) | `STALE_REJECTED` |

### E3V3-D6-03 — Client invalidated during a held call prevents publication

**Requirement:** D6.2, D6.9, D6.12; C3.6, C3.7. Sources: `ARCH-4.1`, `ARCH-18.1`.

**Arrange.** Full matching path; `connectClient` is held at `G-CONNECT`; the test
invalidates the Client's currentness before release.

**Sequence.** target → binding → Master operational → `connectClient` enters `G-CONNECT`
→ test sets `isCurrent = false` → release → the returned Client is stale → positive
settlement.

**Expected.** `isCurrent` observed at least once after connect/before publication and
returns `false`; zero `publishClient`; no alternate enrollment; target, Master and Client
accounted; no hint write; `VIEW-RUN-PROTECTED`; no session/unlock.

**Forbidden.** Publication of a stale Client, alternate enrollment, hint write.

**Partial order.** `G-CONNECT` entered → invalidation → release → currentness false → no
publication.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D6-03.V01-INVALIDATED` | canonical scene | `STALE_REJECTED` |

### E3V3-D6-04 — Retirement requested during a held Client call prevents publication and captures the late Client

**Requirement:** D6.4, D6.10, D7.4, D7.9, D8.2; C3.1, C3.2, C5.1, C6.1, C6.5. Sources:
`ARCH-4.1`, `ARCH-18.1`, `ACCEPTANCE-REL-07`.

**Arrange.** Full matching path; `connectClient` is held at `G-CONNECT`; the test calls
`requestRetirement(intentional = false)` while the call is held.

**Sequence.** Master operational → `connectClient` enters `G-CONNECT` → retirement
request → release `G-CONNECT` → the current Client returns → the coordinator captures it
→ no publication → close Client/Master/target → confirmations → retirement Deferred
completes.

**Expected.** Zero `publishClient` (the late Client is captured but never published);
zero withdrawal is required because no publication owner was captured; a defensive
withdrawal/denial may occur only under the opaque-token rule. The late Client is closed
without publication; every acquired owner closes at most once and confirms; retirement
reports CLOSED; no production hint write; no replacement; no publish after retirement;
final `VIEW-RETIRED`. The retirement request is observed while the call is held, so the
stale completion cannot publish. Positive drain checkpoint `G-STARTUP-DRAIN` is observed
after `connectClient` returns, the late Client is captured and no new startup work is
admitted.

**Forbidden.** Publication after retirement, withdrawal of an unrelated owner,
replacement, unconfirmed CLOSED, hint write.

**Partial order.** retirement request → `G-CONNECT` release → late Client capture →
`G-STARTUP-DRAIN` → no publication → close calls (any order) → confirmations → Deferred
completion.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D6-04.V01-RETIRE-DURING-CONNECT` | canonical scene | `RETIRED_CLOSED` |

## 7. D7 — Ownership, retirement and late handles

### E3V3-D7-01 — Failed startup retains custody accounting without inventing closure

**Requirement:** D7.1–D7.3, D7.11; C5.5, C5.6, C6.3, C6.5. Sources: `ARCH-4.1`,
`ARCH-18.1`, `ARCH-18.5`.

**Arrange.** One failure variant per run: target unresolved/throw; Master unresolved;
non-operational mode; setup throw; Client null/throw; stale Client.

**Sequence.** entry → failure at the named point → ownership-ledger checkpoint → positive
settlement without retirement.

**Expected.** No `publishClient` in any variant. Every actually returned owner is
accounted as `HELD`, `CLOSE_ENTERED` or `CLOSE_CONFIRMED`; no owner is `UNACCOUNTED` or
silently disappeared. A failed startup does **not** imply that an already returned owner
was closed or forgotten; a positively confirmed cleanup is allowed only with the exact
close call/outcome observed. A target failure has `NO_OWNER` and no close call. No
replacement, no hint write, no false retirement CLOSED, `VIEW-RUN-PROTECTED`. A confirmed
cleanup is not forbidden merely because startup failed.

**Forbidden.** Unaccounted owner, silent close, replacement, publication, hint write,
false CLOSED.

**Partial order.** startup failure → ownership checkpoint → settlement. No close is
required; if a close occurs, its enter and outcome are recorded before the checkpoint.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-01.V01-TARGET-UNRESOLVED` | canonical scene | `TARGET_FAILED` |
| `E3V3-D7-01.V02-TARGET-THROW` | canonical scene | `TARGET_FAILED` |
| `E3V3-D7-01.V03-OPENMASTER-UNRESOLVED` | canonical scene | `MASTER_HELD` |
| `E3V3-D7-01.V04-MODE-NONOPERATIONAL` | canonical scene | `MASTER_HELD` |
| `E3V3-D7-01.V05-SETUP-THROW` | canonical scene | `MASTER_HELD` |
| `E3V3-D7-01.V06-CLIENT-NULL` | canonical scene | `MASTER_HELD` |
| `E3V3-D7-01.V07-CLIENT-THROW` | canonical scene | `MASTER_HELD` |
| `E3V3-D7-01.V08-CLIENT-STALE` | canonical scene | `CLIENT_HELD` |

### E3V3-D7-02 — Retirement after unpublished failure closes every acquired owner

**Requirement:** D7.4–D7.7, D7.10, D8.2; C5.1, C5.3, C5.5; C1.2, C1.3. Sources:
`ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`.

**Arrange.** Variant 1: target + Master + stale returned Client, no publication.
Variant 2: target + Master, setup read throws, no Client.

**Sequence.** failure settlement → `requestRetirement(false)` → ingress check → optional
defensive withdrawal/denial → close each acquired owner → confirmations → retirement
Deferred completes.

**Expected.** No publication. `WD-NOT-REQUIRED` means zero or more defensive
withdrawal/denial calls are allowed **before or after publication**; publication is not a
prerequisite. Any defensive call uses the same actual acquired lifecycle token; an
unrelated lifecycle owner fails. In this case the defensive profile is confirm-if-entered;
a throw is not confirmation and is covered by the published D8-02/D8-04 throw scenes, not
silently treated as CLOSED. The actual withdrawal/denial count is recorded; no exact
count is frozen. No new acquisition/publication; every acquired owner closes at most once
and confirms; retirement reports CLOSED; no replacement; no production hint write; final
`VIEW-RETIRED`. In variant 1 the stale Client is closed even though it was never
published. In variant 2 the target and Master are closed; no Client owner exists.

**Forbidden.** Requiring publication as a prerequisite for withdrawal, withdrawing an
unrelated lifecycle owner, publication, replacement, duplicate close, hint write, false
CLOSED.

**Partial order.** failure settle → retirement request → optional defensive calls →
close calls in any production order → all confirmations → CLOSED.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-02.V01-STALE-CLIENT` | canonical scene | `RETIRED_CLOSED` |
| `E3V3-D7-02.V02-TARGET-MASTER-SETUP-THROW` | canonical scene | `RETIRED_CLOSED` |

### E3V3-D7-03 — Retirement after publication withdraws the matching owner and closes all owners

**Requirement:** D7.1, D7.2, D7.4–D7.7, D5.12, D5.13; C1.1–C1.3, C5.2. Sources:
`ARCH-4.1`, `ARCH-18.1`, `ACCEPTANCE-REL-07`.

**Arrange.** Full positive publication, then non-intentional retirement.

**Sequence.** publication → owner capture → `requestRetirement(false)` →
matching-owner withdrawal → close Client/Master/target → confirmations → Deferred
completes.

**Expected.** If any `withdrawClient` call occurs, it uses the captured owner identity; no
other owner. If no withdrawal call is observed, the matching-owner correlation path is
`UNVERIFIED-WITHDRAWAL-CORRELATION` and is not silently counted as covered. The actual
count is recorded; no exact count or lower bound is frozen. Each acquired owner closes at
most once and confirms; retirement CLOSED if all closes confirm; no publication after
retirement; no replacement; no hint write; final `VIEW-RETIRED`. A cleared UI may be
observed, but native withdrawal/close confirmations are asserted separately and are not
inferred from the UI.

**Forbidden.** Wrong owner, duplicate withdrawal/close, replacement, publication after
retirement, hint write.

**Partial order.** publication → retirement request → matching-owner withdrawal → close
calls (any permitted order) → confirmations → CLOSED. Withdrawal and close have no
required relative order.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-03.V01-PUBLISHED` | canonical scene | `RETIRED_CLOSED` |

### E3V3-D7-04 — Master handle returning after retirement is captured without publication

**Requirement:** D7.9, D7.10, D4.1, D8.2; C3.2, C6.5. Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Target opens and agrees; `openMaster` is held at `G-MASTER`; retirement is
requested while it is held.

**Sequence.** target → binding → `openMaster` enters `G-MASTER` → retirement request →
release → `Opened(master)` returns late → capture Master → no connect/publication →
close Master and target → confirmations → Deferred completes.

**Expected.** The late Master is captured and closed without publication; zero
`connectClient`, `publishClient`, `withdrawClient`; target and Master close at most once
and confirm; CLOSED; no hint write; no replacement; final `VIEW-RETIRED`. Positive drain
checkpoint `G-STARTUP-DRAIN` is observed after `openMaster` returns, the late Master is
captured and no new startup work is admitted. This proves the return-to-retirement
handoff through the real controlled port calls.

**Forbidden.** Publishing the late Master path, replacement, unconfirmed CLOSED, hint
write.

**Partial order.** target open → retirement request → `G-MASTER` release → Master capture
→ `G-STARTUP-DRAIN` → no publication → closes (any order) → confirmations → CLOSED.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-04.V01-LATE-MASTER` | canonical scene | `RETIRED_CLOSED` |

### E3V3-D7-05 — Client handle returning after retirement is captured without publication

**Requirement:** D7.9, D7.10, D5.1, D8.2; C3.2, C6.5. Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Target and Master open normally; `connectClient` is held at `G-CONNECT`;
retirement is requested while it is held.

**Sequence.** target → binding → Master operational → `connectClient` enters `G-CONNECT`
→ retirement request → release → current Client returns late → capture Client → no
publication → close Client/Master/target → confirmations → Deferred completes.

**Expected.** The late Client is captured and closed without publication; zero
`publishClient`; no withdrawal is required because no publication owner was captured; a
defensive call may occur only under the opaque-token rule. Every acquired owner closes at
most once and confirms; CLOSED; no hint write; no replacement; final `VIEW-RETIRED`.
Positive drain checkpoint `G-STARTUP-DRAIN` is observed after `connectClient` returns, the
late Client is captured and no new startup work is admitted.

**Forbidden.** Publishing the late Client, withdrawal of an unrelated owner, replacement,
unconfirmed CLOSED, hint write.

**Partial order.** Master operational → retirement request → `G-CONNECT` release →
Client capture → `G-STARTUP-DRAIN` → no publication → closes (any order) → confirmations
→ CLOSED.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-05.V01-LATE-CLIENT` | canonical scene | `RETIRED_CLOSED` |

### E3V3-D7-06 — Retiring and closed lifecycle refuses ingress and replacement

**Requirement:** D7.4, D7.7, D7.8, D8.12; C6.1, C6.2, C6.5. Sources: `ARCH-4.1`,
`ARCH-18.1`, `ACCEPTANCE-REL-06`.

**Arrange.** Published lifecycle in retirement; a Master close is held at
`G-CLOSE-MASTER` (variants 1 and 3) or retirement is already CLOSED (variant 2).

**Sequence.**

- Variant 1: retirement pending at `G-CLOSE-MASTER` → call `reopenRetainedMaster()` →
  assert refusal/no new acquisition → release → confirmations → CLOSED.
- Variant 2: after CLOSED → call `reopenRetainedMaster()` → assert refusal/no new
  acquisition/close → remains closed.
- Variant 3: retirement pending at `G-CLOSE-MASTER` → call `requestRetirement(false)`
  again → assert no duplicate cleanup/acquisition → release → confirmations → CLOSED.

**Expected.** No new `openTarget`, `connectClient`, `publishClient` or close call. No
replacement. Actual available owner-denial methods (`denyNewWork`, `denyDataUse`,
`denyNewCeremonies`) are recorded where the real public boundaries expose them; no
invocation count or order is invented. A withdrawal/denial call, if any, follows the
published-owner/acquired-token rule; no exact count or lower bound is frozen. The held
close is the positive checkpoint for the repeat request; no timeout is used. Retirement
completes only after all closes confirm. Final `VIEW-RETIRED`.

**Forbidden.** Replacement, duplicate close/acquisition, publication, hint write, false
CLOSED while pending/unconfirmed.

**Partial order.** retirement request → close entered/pending checkpoint → repeat
entry/retirement → refusal → release → confirmations → CLOSED.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-06.V01-REOPEN-DURING-PENDING-CLOSE` | close_master=CLOSE-MASTER-HELD-CONFIRM, race(hold=G-CLOSE-MASTER; on_enter=EV-REPEAT-REOPEN; release=G-CLOSE-MASTER) | `RETIRED_CLOSED` |
| `E3V3-D7-06.V02-REOPEN-AFTER-CLOSED` | race(after_closed=EV-REPEAT-REOPEN) | `RETIRED_CLOSED` |
| `E3V3-D7-06.V03-REPEAT-RETIRE-DURING-PENDING-CLOSE` | close_master=CLOSE-MASTER-HELD-CONFIRM, race(hold=G-CLOSE-MASTER; on_enter=EV-REPEAT-RETIRE; release=G-CLOSE-MASTER) | `RETIRED_CLOSED` |

### E3V3-D7-07 — Retirement during held openTarget captures the late target without progression

**Requirement:** D7.4, D7.5, D7.9, D7.10, D8.2; C3.1, C3.2, C5.1, C6.1, C6.5, C6.6.
Sources: `ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`.

**Arrange.** Canonical RUN; target/binding matching; `openTarget` is held at `G-TARGET`
before return; no target owner has been returned yet. Retirement is requested while the
call is held.

**Sequence.**

1. `openTarget` enters `G-TARGET`; ledger state for the target is `CALL_IN_FLIGHT`.
2. `requestRetirement(false)` is issued; the retirement `Deferred` is pending.
3. Repeat `reopenRetainedMaster()` and/or repeat `requestRetirement(false)` at
   `G-INGRESS-REFUSED`; both must be refused; actual `denyNewWork`/`denyDataUse`/
   `denyNewCeremonies` calls are recorded where the real boundaries expose them; no exact
   count/order is prescribed.
4. Release `G-TARGET`; `openTarget` returns `Opened(context)` late.
5. The coordinator captures the exact late target and does not call `openMaster`,
   `connectClient` or `publishClient`.
6. `G-STARTUP-DRAIN` is observed only after the in-flight `openTarget` has returned, the
   late target is captured/accounted, no new startup work is admitted and ingress is
   refused. A held close alone is not this checkpoint.
7. Close the late target. A normal `Unit` return is confirmation; a throw is not. If it
   confirms, the Deferred completes and retirement reports CLOSED. If it throws, the
   target remains `CLOSE_UNCONFIRMED`, retirement does not report CLOSED, the Deferred's
   actual terminal outcome (exceptional or pending) is recorded, and no retry of that
   descriptor is attempted.

**Expected.** Zero `openMaster`, `connectClient`, `publishClient` and `withdrawClient`
after retirement. The late target is the only acquired owner and is captured/closed. No
progression to Master/Client/publication. No replacement, no hint write, no second
acquisition. Variants V01 and V03 close the target and report `RETIRED_CLOSED`; V02
throws on the target close and reports `RETIRED_UNRESOLVED` with the target unconfirmed.
The actual denial calls are evidence, not an exact count/order requirement.

**Forbidden.** Progression to Master/Client/publication after retirement, replacement,
uncertain-descriptor retry, hint write, false CLOSED, requiring an unentered close event.

**Partial order.** `G-TARGET` entered → retirement request → ingress refusal → release →
late target capture → `G-STARTUP-DRAIN` → close target → outcome → Deferred completion.
No `openMaster`/`connectClient`/`publishClient` event appears after retirement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-07.V01-LATE-TARGET-CONFIRM` | canonical scene | `RETIRED_CLOSED` |
| `E3V3-D7-07.V02-LATE-TARGET-CLOSE-THROW` | canonical scene | `RETIRED_UNRESOLVED` |
| `E3V3-D7-07.V03-LATE-TARGET-DRAIN-INGRESS` | race(hold=G-TARGET; on_enter=EV-REQUEST-RETIREMENT,EV-REPEAT-REOPEN,EV-REPEAT-RETIRE; release=G-TARGET) | `RETIRED_CLOSED` |

## 8. D8 — Cleanup independence, uncertainty and repetition

### E3V3-D8-01 — Cancelling the UI waiter does not cancel independent cleanup

**Requirement:** D8.1, D8.2; C3.1, C3.2, C6.1, C6.2. Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Full positive publication; non-intentional retirement; a UI waiter
coroutine awaits the retirement `Deferred<Unit>`.

**Sequence.**

1. `requestRetirement(false)` starts cleanup; the shared retirement `Deferred` is
   pending.
2. The **FIRST actual suspend-close call** among the acquired owners enters and is held
   at `G-FIRST-CLOSE`; its return is withheld. Record the actual owner identity; the test
   does not choose it and does not constrain serial versus concurrent production close
   order.
3. At the checkpoint assert: `G-DEFERRED-PENDING` (Deferred not complete),
   `G-WAITER-SUSPENDED` (a separate waiter coroutine is actually suspended awaiting the
   Deferred, not merely created) and `G-CLEANUP-ALIVE` (the first close is still entered
   and pending; the Deferred and lifecycle scope are not cancelled).
4. Cancel only the waiter coroutine at `G-WAITER-CANCELLED`; do not cancel the Deferred,
   the cleanup operation or the lifecycle scope.
5. Re-assert `G-CLEANUP-ALIVE` after cancellation.
6. Release the real first close. It returns its scripted outcome: confirmation in V01,
   throw in V02.
7. Remaining first closes may enter in any production order, serial or concurrent. Each
   acquired owner has at most one attempt. In V01 every owner confirms and retirement
   reports CLOSED. In V02 the first close is unconfirmed, the overall result is
   unresolved, and every unconfirmed owner remains accounted.
8. The independent awaiter observes the Deferred's actual outcome: normal completion in
   V01; exceptional completion or pending in V02 as the real boundary reports. The
   cancelled UI waiter is not the independent awaiter, and no CLOSED is inferred in V02.

**Expected.** Waiter cancellation does not cancel cleanup. The cleanup operation remains
alive after cancellation. V01: `RETIRED_CLOSED`, final `VIEW-RETIRED`. V02:
`RETIRED_UNRESOLVED`, final `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED`. No duplicate cleanup, no
replacement, no hint write, no timeout. The schedule works regardless of which owner's
close is entered first and regardless of serial/concurrent production close.

**Forbidden.** Treating waiter cancellation as cleanup cancellation, duplicate close,
replacement, hint write, false CLOSED, forcing a specific first-close owner or close
order.

**Partial order.** retirement request → first actual close entered/held →
Deferred pending + waiter actually suspended + cleanup alive → cancel only waiter →
cleanup alive → release first close → remaining first closes (any order) → outcomes →
Deferred completion. No timeout and no specific close order.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D8-01.V01-FIRST-CLOSE-CONFIRM` | first_close=CLOSE-FIRST-ENTERED-HELD-CONFIRM | `RETIRED_CLOSED` |
| `E3V3-D8-01.V02-FIRST-CLOSE-THROW` | first_close=CLOSE-FIRST-ENTERED-HELD-THROW | `RETIRED_UNRESOLVED` |

### E3V3-D8-02 — Throwing unpublication retains unresolved custody without retry

**Requirement:** D8.3, D8.7–D8.12; C5.3, C5.6, C6.3. Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Full positive publication; non-intentional retirement;
`withdrawClient(owner)` throws.

**Sequence.** publication → retirement → `withdrawClient` enters and throws → record
`G-WITHDRAW-OUTCOME` → (variant 2) repeat `requestRetirement(false)` after that positive
checkpoint → settlement.

**Expected.** The controlled withdrawal port is entered and throws; if the execution
revision does not enter it, the variant is `NOT EXERCISED`/`UNVERIFIED`, not PASS. When
entered, there is no retry of that possibly reused token; overall retirement does not
report CLOSED/success; original custody remains unresolved/accounted.
Other close calls may or may not be entered; their actual outcomes are recorded. A repeat
retirement may admit a remaining FIRST close of another acquired owner; it must not retry
the failed withdrawal token or duplicate an already-entered close. No replacement, no
publication, no hint write. The UI may be cleared (`VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED`),
but that is not proof of native withdrawal or close; native withdrawal is unconfirmed.
Variant 2 adds zero new withdrawal of the failed token and zero duplicate close/acquisition
and remains unresolved. The retirement Deferred's actual terminal outcome (exceptional or
pending) is recorded; no CLOSED is inferred.

**Forbidden.** Invented withdrawal confirmation, uncertain-descriptor retry, replacement,
publication, hint write, CLOSED.

**Partial order.** retirement → withdrawal throw → `G-WITHDRAW-OUTCOME` → repeat request
(variant 2 only) → no retry/duplicate → unresolved settlement. Other first closes may
interleave; no close order is imposed.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D8-02.V01-WITHDRAW-THROW` | withdraw=WD-THROW, close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-02.V02-WITHDRAW-THROW-REPEAT` | withdraw=WD-THROW, race(after_outcome=EV-REPEAT-RETIRE), close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED | `RETIRED_UNRESOLVED` |

### E3V3-D8-03 — Pending, throwing and false close outcomes never become confirmation

**Requirement:** D8.3–D8.11; C5.1–C5.6. Sources: `ARCH-4.1`, `ARCH-18.1`.

**Arrange.** Full positive publication; non-intentional retirement; one close is held at
its enter gate, or throws/false immediately, per variant.

**Sequence.** retirement → close call enters → `G-CLOSE-*` pending checkpoint (for held
variants) → release → outcome (`Unit`/`true`, throw, or `false`) → either all owners
confirm or an unconfirmed outcome remains.

**Expected.**

- Pending: the close call has been entered but not returned at the positive held
  checkpoint. There is no additional final "pending" value; retirement does **not** report
  CLOSED; no retry, replacement, publication or hint write. The held call is then
  released. Other owners' closes may or may not enter; no unentered close is required.
- Confirmed: `Unit`/`true` is the corresponding confirmation; if every acquired owner
  confirms, retirement CLOSED; each owner close is entered at most once.
- Throwing/false: no confirmation; no CLOSED; custody unresolved; no retry of the
  uncertain descriptor; no replacement/publication/hint write. Other close calls may
  proceed or may not enter; their actual outcomes are recorded. Every unconfirmed owner
  remains accounted. The retirement Deferred's actual terminal outcome (exceptional or
  pending) is recorded; no CLOSED is inferred.

**Forbidden.** False confirmation, CLOSED while pending/unconfirmed, uncertain-descriptor
retry, replacement, publication, hint write.

**Partial order.** retirement → specific close entered → pending checkpoint (held
variants) → release → outcome → all-confirm CLOSED or unresolved. No target/Master/Client
close order is required.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D8-03.V01-TARGET-PENDING-CONFIRM` | close_target=CLOSE-TARGET-HELD-CONFIRM, race(hold=G-CLOSE-TARGET; release=G-CLOSE-TARGET) | `RETIRED_CLOSED` |
| `E3V3-D8-03.V02-MASTER-PENDING-CONFIRM` | close_master=CLOSE-MASTER-HELD-CONFIRM, race(hold=G-CLOSE-MASTER; release=G-CLOSE-MASTER) | `RETIRED_CLOSED` |
| `E3V3-D8-03.V03-CLIENT-PENDING-CONFIRM` | close_client=CLOSE-CLIENT-HELD-CONFIRM, race(hold=G-CLOSE-CLIENT; release=G-CLOSE-CLIENT) | `RETIRED_CLOSED` |
| `E3V3-D8-03.V04-TARGET-PENDING-THROW` | close_target=CLOSE-TARGET-HELD-THROW, race(hold=G-CLOSE-TARGET; release=G-CLOSE-TARGET), close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-03.V05-MASTER-PENDING-FALSE` | close_master=CLOSE-MASTER-HELD-FALSE, race(hold=G-CLOSE-MASTER; release=G-CLOSE-MASTER), close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-03.V06-CLIENT-PENDING-THROW` | close_client=CLOSE-CLIENT-HELD-THROW, race(hold=G-CLOSE-CLIENT; release=G-CLOSE-CLIENT), close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-03.V07-TARGET-THROW-IMMEDIATE` | close_target=CLOSE-TARGET-THROW, close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-03.V08-CLIENT-THROW-IMMEDIATE` | close_client=CLOSE-CLIENT-THROW, close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-03.V09-MASTER-THROW-IMMEDIATE` | close_master=CLOSE-MASTER-THROW, close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |

### E3V3-D8-04 — Repeated retirement after a close outcome does not duplicate cleanup

**Requirement:** D8.12, D8.8; C6.3, C6.4; C5.6. Sources: `ARCH-18.1`, `ARCH-18.5`.

**Arrange.** Retirement has reached a positive outcome checkpoint: CLOSED, Master false,
a close throw, or a withdrawal throw.

**Sequence.** outcome/`G-CLOSED` checkpoint → repeat `requestRetirement(false)` → settle.

**Expected.**

- After CLOSED: zero new withdrawal/close/acquisition; the coordinator remains CLOSED.
- After false/throw/withdrawal throw: no duplicate close attempt for the exact
  failed/uncertain owner/descriptor and no retry of the failed withdrawal token. For the
  withdrawal-throw variant, the controlled withdrawal port must be entered; if it is not,
  that variant is `NOT EXERCISED`/`UNVERIFIED`, not PASS. The
  repeat may admit the remaining FIRST close of another acquired owner that has not yet
  been entered; those first closes are recorded and may confirm. The unconfirmed owner
  remains unconfirmed; overall retirement remains unresolved; no invented confirmation.
  The retirement Deferred's actual terminal outcome (exceptional or pending) is recorded;
  no CLOSED is inferred.
- In all variants no production hint write, no replacement and no publication. The repeat
  is issued only after the outcome checkpoint, never merely after startup entry or by
  elapsed time. Each acquired owner has a lifecycle-wide attempt count of at most one and
  a confirmation count of at most one. A later first close cannot make an unconfirmed
  owner CLOSED.

**Forbidden.** Duplicate cleanup, uncertain-descriptor retry, replacement, hint write,
false CLOSED, treating a later first close as confirmation of the failed owner.

**Partial order.** outcome checkpoint → repeat retirement → no duplicate/retry; remaining
first closes may enter in any order → state unchanged for the unconfirmed owner.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D8-04.V01-AFTER-CLOSED` | race(after_closed=EV-REPEAT-RETIRE) | `RETIRED_CLOSED` |
| `E3V3-D8-04.V02-AFTER-MASTER-FALSE` | close_master=CLOSE-MASTER-FALSE, race(after_outcome=EV-REPEAT-RETIRE), close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-04.V03-AFTER-CLOSE-THROW` | close_client=CLOSE-CLIENT-THROW, race(after_outcome=EV-REPEAT-RETIRE), close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-04.V04-AFTER-WITHDRAW-THROW` | withdraw=WD-THROW, race(after_outcome=EV-REPEAT-RETIRE), close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED | `RETIRED_UNRESOLVED` |

### E3V3-D8-05 — Close order is production-chosen and order-independent

**Requirement:** D8.2, D8.12; C5.1, C6.1, C6.2, C6.5. Sources: `ARCH-18.1`.

**Arrange.** Retirement over the acquired owner set. There is no fixture-selected close-dispatch field
and no fixture-selected serial/concurrent mode. Each controlled close port responds to
whichever close call production actually enters; a port's release is conditioned only on
its own gate/outcome, never on another owner's entry or return. Variant 5 acquires only
the target.

**Sequence.** retirement → close calls in whatever order and dispatch production chooses
→ record actual order → outcomes → either all confirm or an unconfirmed owner remains.

**Expected.** Each acquired owner close is entered at most once. Production may use serial
or concurrent close; the test does not select or constrain it. Any actual arrival order is
permitted and recorded as evidence; unexecuted permutations are not passing runs. No gate
conditions one close on another owner's close, so there is no circular wait. All-confirm
variants report CLOSED; throw/false variants report unresolved with no retry/replacement.
No hint write or publication. Every unconfirmed owner remains accounted; no test requires
an unentered close after another owner fails/throws.

**Forbidden.** A specific close-order requirement, fixture-controlled production dispatch,
circular wait, duplicate close, uncertain-descriptor retry, replacement, hint write.

**Partial order.** retirement → whichever closes production enters (serial or concurrent,
any owner order) → outcomes → CLOSED only if all acquired owners confirm, otherwise
unresolved. Actual order is evidence, not an assertion.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D8-05.V01-ALL-CONFIRM-ANY-ORDER` | all close profiles confirm | `RETIRED_CLOSED` |
| `E3V3-D8-05.V02-TARGET-THROW-ANY-ORDER` | close_target=CLOSE-TARGET-THROW, close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-05.V03-MASTER-FALSE-ANY-ORDER` | close_master=CLOSE-MASTER-FALSE, close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-05.V04-CLIENT-THROW-ANY-ORDER` | close_client=CLOSE-CLIENT-THROW, close_expectation=UNRESOLVED, presentation=VIEW-UI-CLEARED-CLOSE-UNCONFIRMED | `RETIRED_UNRESOLVED` |
| `E3V3-D8-05.V05-TARGET-ONLY-ALL-CONFIRM` | target-only acquired set | `RETIRED_CLOSED` |

## 9. C7 — Presentation and UI/native separation

### E3V3-C7-01 — Absent, STOP, read-error and unresolved records preserve INITIAL-NO-OWNER

**Requirement:** C7.1, C7.2, C7.3; D1.8, D1.9. Sources: `ARCH-4.1`,
`ACCEPTANCE-REL-07`.

**Arrange.** Fresh coordinator; record source absent/STOP/throw/incompatible; no
target/Master/Client.

**Sequence.** record read → entry → positive settlement → presentation snapshot.

**Expected.** `VIEW-INITIAL-NO-OWNER` for every variant: route selection,
`locked=false`, `localClientConnected=false`, no private content, employee session,
private unlock, secret exposure or credential reconstruction; no
acquisition/publication; record bytes preserved where applicable. The test does **not**
require `locked=true` merely because no installation was acquired.

**Forbidden.** Fabricated private content, employee session/unlock, acquisition,
publication, hint write.

**Partial order.** record read → disposition → presentation checkpoint → settlement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-C7-01.V01-ABSENT` | record=REC-ABSENT | `NO_ACQUISITION` |
| `E3V3-C7-01.V02-STOP` | record=REC-STOP | `NO_ACQUISITION` |
| `E3V3-C7-01.V03-READ-THROW` | record=REC-READ-THROW | `NO_ACQUISITION` |
| `E3V3-C7-01.V04-UNRESOLVED` | record=REC-BOM | `NO_ACQUISITION` |

### E3V3-C7-02 — Automatic RUN attempt maintains protected presentation

**Requirement:** C7.3, C7.4, C7.5; D2.12, D5.7, D5.8. Sources: `ARCH-4.1`,
`OWNER-MASTER-AUTHORITY`.

**Arrange.** Positive, target mismatch, non-operational mode, setup throw and C9
both-null setup paths.

**Sequence.** entry → variant path → presentation/service-call snapshot → positive
settlement.

**Expected.** No employee session, private-content exposure, private unlock or secret
material exposure in any variant. On the positive paths, `VIEW-RUN-PUBLISHED` is observed
only after `publishClient` returns; the exact published Client is the returned Client. On
rejection/held paths, `VIEW-RUN-PROTECTED` is observed (`routeSelection=false`,
`locked=true`, disconnected, no private content/session/unlock/secret exposure). The RUN
record alone does not unlock private state or create authority. The C9 both-null setup
path is a positive RUN path and publishes under the same protected conditions.

**Forbidden.** Session/unlock, private content, secret exposure, connection claim before
publication, authority flag, hint write.

**Partial order.** Client connect → publication return → positive connection state; on
rejection, no publication and RUN-PROTECTED state. No authority event is required.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-C7-02.V01-PUBLISHED` | canonical scene | `PUBLISHED` |
| `E3V3-C7-02.V02-MISMATCH` | canonical scene | `TARGET_HELD_MISMATCH` |
| `E3V3-C7-02.V03-MODE-NONOPERATIONAL` | canonical scene | `MASTER_HELD` |
| `E3V3-C7-02.V04-SETUP-THROW` | canonical scene | `MASTER_HELD` |
| `E3V3-C7-02.V05-SETUP-BOTH-NULL-PUBLISHED` | canonical scene | `PUBLISHED` |

### E3V3-C7-03 — Cleared UI state is not proof of native withdrawal or close

**Requirement:** C7.5, C7.6, C7.7; D8.3, D8.7; C5.3. Sources: `ARCH-4.1`,
`ARCH-18.1`.

**Arrange.** Variant 1: published lifecycle; retirement; `withdrawClient` throws.
Variant 2: published lifecycle; retirement; withdrawal and all closes confirm.

**Sequence.** publication → retirement → withdrawal/close outcomes → snapshot UI and
native confirmations separately.

**Expected.** Variant 1 requires the actual withdrawal call; if the execution revision
does not enter it, the variant is `NOT EXERCISED`/`UNVERIFIED`, not PASS. When entered, the
UI may be cleared (`VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED`, `locked=false`,
`localClientConnected=false`), but the native withdrawal is unconfirmed; no CLOSED;
unresolved custody; no invented confirmation or public `UNCONFIRMED` enum; UI clearing is
not used as evidence of native close. Variant 2: the UI is false and the
native withdrawal plus every close confirmation are separately observed; retirement
CLOSED; no replacement/hint write.

**Forbidden.** Treating UI false as native confirmation, inventing an UNCONFIRMED
connection enum, false CLOSED, retry of an uncertain descriptor.

**Partial order.** retirement → withdrawal outcome → UI observation → native
confirmation observation. UI and native facts are recorded independently.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-C7-03.V01-UI-CLEARED-WITHDRAW-THROW` | withdraw=WD-THROW, presentation=VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED, close_expectation=UNRESOLVED | `RETIRED_UNRESOLVED` |
| `E3V3-C7-03.V02-UI-CLEARED-CONFIRMED` | presentation=VIEW-RETIRED | `RETIRED_CLOSED` |

## 10. Structural review obligations (not runtime probes)

D9 and D10 are structural constraints. They are checked by review evidence in
`coverage.md` (`RV-D9-*`, `RV-D10-*`), not converted into fake runtime probes:

- real `LocalSetupCoordinator`/`LocalMasterLaunchRecord` use and public construction;
- controlled-port inventory, explicit limitations and no substitute coordinator/parser;
- no disconnected install/login/authority probes, no forged capability, no widened
  constructor, no production test setter, no reflection/`Unsafe`, no weakened admission;
- deterministic gates/latches/test-scheduler checkpoints, no sleeps, no launch-order
  assumption, no timeout-expiry exclusion;
- positive startup settlement binding or explicit `UNVERIFIED-SETTLEMENT`;
- release/join of every worker and owner on failure;
- ownership-state distinctions (`NO_OWNER`/`CALL_IN_FLIGHT`/`HELD`/`CLOSE_ENTERED`/
  `CLOSE_CONFIRMED`/`CLOSE_UNCONFIRMED`);
- no invented native error taxonomy beyond the two D1 tags;
- native persistence/key/fsync/OS/SDK/device/owner evidence remains separate and
  **NOT RUN**.

## 11. Freeze declaration

All 39 runtime cases and 160 variants in this file are **NOT RUN**. No case has an
execution result, no PASS is claimed, and no independent review or owner acceptance is
invented. A later executor may bind these frozen cases to the real coordinator and
controlled ports but may not weaken or rewrite the expectations. Any true contract change
requires a new independently derived version.
