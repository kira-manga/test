# E3-002 v3 — Correction rationale and precedence

**Status:** specification rationale only; all runtime cases **NOT RUN**. This file
records the independent, separately versioned correction from v2. It does not claim an
application result, an independent review of the implementation, or owner acceptance.

## 1. Version and precedence

- **Predecessor:** `qa/pos/designs/foundation-existing-only-startup-v2/` at immutable
  commit `bd953295978552c32c52a6c184ce631ae82f0484`. It is **NOT APPROVED / NOT MERGED**
  and remains historical.
- **Effective version:** this v3 directory. For every case, variant, fixture, profile,
  table, clause mapping and expectation listed here, v3 is authoritative. Invalid v2
  expectations are not effective through cross-reference.
- **Unchanged inputs:** the 34 launch-record vectors are byte-for-byte unchanged:
  14 `RUN`, one `STOP`, one `ABSENT`, one `READ_ERROR`, 17 `UNRESOLVED`. Their builders,
  UUID coordinates, byte lengths and SHA-256 values are unchanged. The 12 canonical and
  12 foreign coordinates, their order, distinctness and one-position deltas are unchanged.
- **Stable IDs:** case and variant IDs retain the v2 stem with `E3V2-` replaced by
  `E3V3-`; slugs are unchanged except where a variant was replaced (see §10). The v3
  directory is the effective version even though the stem is retained for traceability.
- **No executor discretion:** every inherited expectation is either carried unchanged,
  explicitly replaced by a complete v3 entry, or explicitly retired in §10. There is no
  “apply these fixes as necessary” instruction.

## 2. Finding 1 — Presentation

**Defect in v2.** v2 used `VIEW-INITIAL` (route selection, `locked=false`, disconnected)
for automatic RUN rejection, failure and held paths. The independent review counted 81
inheriting variants. That conflates an initial no-owner view with a protected RUN attempt
and leaves unpublished rejection and unconfirmed-retirement UI under-specified.

**v3 correction.** The presentation profiles are now distinct and frozen at defined
checkpoints:

| Profile | Use | Frozen facts |
| --- | --- | --- |
| `VIEW-INITIAL-NO-OWNER` | Absent/STOP/read-error/unresolved records and their repeats | route selection, `locked=false`, `localClientConnected=false`, no private content/session/unlock/secret exposure, no credential reconstruction |
| `VIEW-RUN-PROTECTED` | Every automatic RUN rejection, failure or held checkpoint before publication | `routeSelection=false`, `locked=true`, `localClientConnected=false`, no private content/session/unlock/secret exposure, no credential reconstruction |
| `VIEW-RUN-PUBLISHED` | Only after `publishClient` returns | `routeSelection=false`, `locked=true`, `localClientConnected=true`, no private content/session/unlock/secret exposure |
| `VIEW-RETIRED` | Confirmed retirement | disconnected, private state cleared, no session/unlock/secret exposure; native withdrawal/close confirmations recorded separately |
| `VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED` | Withdrawal unconfirmed | UI may show `locked=false`, disconnected; `nativeWithdrawalConfirmed=false`; no native-close inference |
| `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` | Close unconfirmed | UI may show `locked=false`, disconnected; `nativeCloseConfirmed=false`; no native-close inference |

Every RUN template now uses `VIEW-RUN-PROTECTED` or `VIEW-RUN-PUBLISHED`; zero RUN
variants use `VIEW-INITIAL-NO-OWNER`. The 28 non-RUN variants use
`VIEW-INITIAL-NO-OWNER`. The effective RUN-protected count (80) differs from v2's 81
because C9 converts the nullable-definition/receipt variants to positive paths and
retires D4-05; no RUN rejection path remains on the initial view. A cleared UI is never
treated as proof of physical withdrawal or native close, and no public `UNCONFIRMED`
connection enum is invented.

**Affected cases:** D1-01, D1-02, D1-03, D2-02, D2-03, D2-04, D3-02, D3-03, D4-02,
D4-04, D4-06, D5-02, D5-03, D5-04, D6-01, D6-02, D6-03, D7-01, D8-02, D8-03, D8-04,
D8-05, C7-01, C7-02, C7-03. The positive paths use `VIEW-RUN-PUBLISHED`; confirmed
retirements use `VIEW-RETIRED`; unconfirmed retirements use the UI-cleared profiles.

## 3. Finding 2 — Withdrawal

**Defect in v2.** v2 used `WD-NONE` for unpublished retirement/rejection scenes, which
made publication look like a prerequisite for withdrawal and did not model an acquired
lifecycle token being defensively withdrawn/denied before publication. It also used
“exactly once” language in places the contract does not fix.

**v3 correction.**

- `WD-FORBIDDEN`: no acquired lifecycle token exists; any withdrawal/denial call fails.
- `WD-NOT-REQUIRED`: zero or more defensive withdrawal/denial calls are allowed before or
  after publication. Publication is not a prerequisite. Any call must use the same actual
  acquired lifecycle token; an unrelated lifecycle owner fails. A throw is not
  confirmation and cannot be retried. No exact count or lower bound is frozen.
- `WD-MATCHING-OWNER`: zero or more withdrawal calls are allowed. If a call occurs and a
  publication owner exists, every such call uses that exact captured owner identity. The
  actual count is recorded; no exact count or lower bound is frozen. If no call is
  observed, the correlation path is `UNVERIFIED-WITHDRAWAL-CORRELATION`. A throw is not
  confirmation and cannot be retried.
- `WD-THROW`/`WD-DEFENSIVE-THROW`: the controlled withdrawal port is entered and throws;
  no retry of that token; no CLOSED. If the execution revision does not enter the call,
  the variant is `NOT EXERCISED`/`UNVERIFIED`, not PASS.
- The test captures the actual opaque object on the real call and aliases it. It does not
  require or forbid equality with the target, Master or Client, does not inject a
  preselected owner, and does not require a constructor/getter.

**Affected cases:** D5-05, D7-02, D7-03, D7-04, D7-05, D7-07, D8-02, D8-04, C7-03.
D7-02 now explicitly permits defensive pre-publication withdrawal/denial with no
publication prerequisite. D8-02/D8-04 retain the published-owner throw and no-retry
requirements.

## 4. Finding 3 — Close schedules

**Defect in v2.** v2 froze a fixture-selected close-dispatch enum, a serial/concurrent
variant matrix and six enumerated `{target, Master, Client}` permutations. The controlled
ports thereby appeared to choose production close scheduling, and the design enumerated
unexecuted permutations as passing runs. Some prose could also be read as requiring an
unentered close after another owner failed/throws.

**v3 correction.**

- The old close-dispatch field, forced concurrent/serial enum, close-pattern list
  and permutation list are removed.
- Each acquired owner has its own close port. The port responds to whichever actual close
  call production enters; it does not select or constrain serial versus concurrent
  dispatch.
- Actual entered order is evidence only. No permutation list is a pass criterion.
- No test requires an unentered close after another owner fails/throws. Every unconfirmed
  owner remains `HELD`, `CLOSE_ENTERED` or `CLOSE_UNCONFIRMED`.
- A remaining FIRST close of another acquired owner may be entered after a repeat request
  or after another owner's failure. Only the exact failed/uncertain owner/descriptor is
  protected from retry.

**Affected cases:** D7-06, D8-01, D8-02, D8-03, D8-04, D8-05. D8-05 is now
“Close order is production-chosen and order-independent” with all-confirm, target-throw,
Master-false, Client-throw and target-only variants. No variant selects a dispatch mode.

## 5. Finding 4 — Repeat requests

**Defect in v2.** D8-02.V02 and D8-04 said a repeat adds zero new close calls after an
uncertain outcome. That incorrectly prohibits the remaining FIRST close of another
acquired owner. It also risked treating a later first close as confirmation of the
unconfirmed owner.

**v3 correction.**

- Each acquired owner has a lifecycle-wide attempt count of at most one and a confirmation
  count of at most one.
- A repeat retirement may admit the remaining FIRST close of another acquired owner that
  has not yet been entered. Those calls are recorded.
- A failed/pending/throw/false descriptor cannot be retried. A later first close cannot
  make the unconfirmed owner CLOSED.
- The overall result remains unresolved while any acquired owner is unconfirmed; no false
  CLOSED, replacement or publication.

**Affected cases:** D8-02.V02, D8-03, D8-04, D8-05, D7-06. The machine rule is in
`close_semantics.attempt_rule` and `forbidden_effects.FE-DUPLICATE-CLOSE-ATTEMPT`.

## 6. Finding 5 — Waiter cancellation and settlement

**Defect in v2.** D8-01 cancelled the UI waiter without holding the first actual
suspend-close, without positively observing the Deferred pending and the waiter actually
suspended, and without verifying cleanup was still alive. v2's `G-REOPEN-SETTLE`
(scheduler idle plus no in-flight call) was also too weak to bind finite startup
settlement; it could not distinguish the finite startup operation from long-lived
observers.

**v3 correction.** D8-01 now:

1. Holds the FIRST actual entered suspend-close at `G-FIRST-CLOSE`, whichever owner it
   belongs to; the test records the actual identity and does not choose it.
2. Positively observes the close return withheld, `G-DEFERRED-PENDING`,
   `G-WAITER-SUSPENDED` (a separate waiter is actually suspended) and
   `G-CLEANUP-ALIVE` (close still entered/pending; Deferred and lifecycle scope not
   cancelled).
3. Cancels only the waiter coroutine, not the Deferred, cleanup or lifecycle scope.
4. Re-asserts `G-CLEANUP-ALIVE`.
5. Releases the real close and independently observes remaining cleanup and retirement.
   The schedule works for any first-close identity and for serial or concurrent production
   close.

**Startup settlement binding.** `settlement_semantics.startup` now requires an independent
positive binding to a real finite startup Job/Deferred exposed by the existing public
boundary, or a terminal production-facing event defined by the public contract as startup
completion. The binding must distinguish the finite startup operation from long-lived
observers (mode `StateFlow`, UI waiters, retirement `Deferred`, service loops). Immediate
`Unit` return, scheduler idleness, timeout expiry, a held close and absence of further
calls are insufficient. If no real binding exists, the variant is
`UNVERIFIED-SETTLEMENT`, not PASS. No new public completion method or inert probe is
invented.

**Affected cases:** D8-01, all startup cases through `settlement`/`G-REOPEN-SETTLE-UNVERIFIED`,
and retirement cases through `RETIREMENT-DEFERRED`.

## 7. Finding 6 — C9 nullable setup policy

**Defect in v2.** v2 treated `definition == null` as the required missing-setup hold and
`receipt == null` as optional. That was an unapproved guessed oracle and left a pending
owner-policy flag.

**v3 correction.** The owner decision of 8 November 2026 / Issue #72 C9 applies:
“Allow reconnection after native validation.” Under the same valid original target
identity/binding, `OPERATIONAL` Master and current original Client, all four
definition/receipt combinations permit automatic reconnection:

- definition present, receipt present;
- definition null, receipt present;
- definition present, receipt null;
- definition null, receipt null.

The non-null `LocalOriginalInstallationSetup` value and its company remain the public API
shape. No definition/receipt fabrication, repair, creating action, employee login/unlock
or authority shortcut is permitted. A thrown setup read remains held without fallback
(D4-04). No other nullable field becomes a readiness predicate.

**Affected cases:** D4-03 now has four variants; D4-04 remains the thrown-read hold; v2
D4-05 is retired and mapped into D4-03 V01/V03. All tables and prose that described
the old definition-required/receipt-optional reading are removed.

## 8. Finding 7 — Acquired handoff/drain

**Defect in v2.** v2 had late Master and late Client captures but no retirement during a
held `openTarget()`. It also had no positive admitted-startup-work drain checkpoint;
prose could treat a held close as proof of drain and did not distinguish returned owners
from calls still in flight.

**v3 correction.** New D7-07:

- Holds `openTarget` at `G-TARGET`; the target is `CALL_IN_FLIGHT`, not a returned owner.
- Requests retirement while the call is held; the Deferred is pending.
- Refuses repeat reopen/retirement at `G-INGRESS-REFUSED`; records actual
  `denyNewWork`/`denyDataUse`/`denyNewCeremonies` calls where exposed, with no exact
  count/order.
- Releases `openTarget`; the late exact target is captured and closed with zero
  `openMaster`, `connectClient` or `publishClient` after retirement.
- Requires `G-STARTUP-DRAIN`: every in-flight startup call has returned or definitively
  failed, every returned owner is captured/accounted, no new startup work is admitted and
  ingress is refused. A held close alone is not this checkpoint.
- Distinguishes `CALL_IN_FLIGHT` from `HELD`; accounts for owners returned versus calls
  still in flight.
- Defines failure teardown without extra production retries or false close confirmations.

Late Master (D7-04) and late Client (D7-05) obligations are preserved and now also carry
the positive drain checkpoint. D6-04 retirement during held `connectClient` also carries
it. D7-06 asserts lifecycle ingress refusal and actual available denial methods without
inventing counts/order. No fixture-controlled production close ordering is introduced.

**Affected cases:** D6-04, D7-04, D7-05, D7-06, D7-07.

## 9. Finding 8 — Public metadata and traceability

**Defect in v2.** `connectClient`, `publishClient` and `withdrawClient` were declared on
`LocalSetupCoordinator`; they are `LocalSetupNativeServices` methods. Coverage contained an old
nonexistent C0 reference. The `stop` builder was used by `REC-STOP` but absent from the
builder registry. These are metadata/traceability defects, not behavior changes.

**v3 correction.**

- `method_contract.client_connect`, `.publish` and `.withdraw` now declare
  `LocalSetupNativeServices`.
- The old nonexistent C0 reference is removed; the record-vector coverage points to
  `E3V3-D1-01` and `SV-03`.
- `launch_record.builders.stop` is registered as the exact UTF-8 literal
  `ukkera.local-master-launch/v1\nSTOP\n` (35 bytes).
- Observation aliases (`CTX-*`, `MST-*`, `CLIENT-*`, `OWNER-*`, `EV-*`, `G-*`) are
  declared test metadata, never public APIs or return types.
- The 34 record vectors and all UUID/byte/hash data are unchanged.
- Human cases, effective inventory, machine profiles and coverage use the same case/variant
  IDs and expected classes.

**Affected files:** all four v3 files; no application source or API is changed.

## 10. Complete effective inventory and replaced/retired entries

The complete effective inventory is `fixtures.json.cases` (39 cases, 160 variants). Every
variant is `NOT RUN`. The human inventory and per-case variant tables are in `cases.md`.
The clause trace is in `coverage.md`.

**Case-level mapping from v2:**

| v2 case | v3 case | Disposition |
| --- | --- | --- |
| `E3V2-D1-01` | `E3V3-D1-01` | inherited, presentation corrected |
| `E3V2-D1-02` | `E3V3-D1-02` | inherited; V08 replaced |
| `E3V2-D1-03` | `E3V3-D1-03` | inherited, presentation corrected |
| `E3V2-D2-01` | `E3V3-D2-01` | inherited |
| `E3V2-D2-02` | `E3V3-D2-02` | inherited, presentation corrected |
| `E3V2-D2-03` | `E3V3-D2-03` | inherited, presentation corrected |
| `E3V2-D2-04` | `E3V3-D2-04` | inherited, presentation corrected |
| `E3V2-D3-01` | `E3V3-D3-01` | inherited |
| `E3V2-D3-02` | `E3V3-D3-02` | inherited, presentation corrected |
| `E3V2-D3-03` | `E3V3-D3-03` | inherited, presentation corrected |
| `E3V2-D4-01` | `E3V3-D4-01` | inherited |
| `E3V2-D4-02` | `E3V3-D4-02` | inherited, presentation corrected |
| `E3V2-D4-03` | `E3V3-D4-03` | replaced by four C9 combinations |
| `E3V2-D4-04` | `E3V3-D4-04` | inherited, C9 exception clarified |
| `E3V2-D4-05` | `E3V3-D4-03.V01/V03` | retired; receipt-null policy folded into C9 |
| `E3V2-D4-06` | `E3V3-D4-06` | inherited, presentation corrected |
| `E3V2-D5-01` | `E3V3-D5-01` | inherited |
| `E3V2-D5-02` | `E3V3-D5-02` | inherited, presentation corrected |
| `E3V2-D5-03` | `E3V3-D5-03` | inherited, presentation corrected |
| `E3V2-D5-04` | `E3V3-D5-04` | inherited, presentation corrected |
| `E3V2-D5-05` | `E3V3-D5-05` | inherited, withdrawal count/owner prose corrected |
| `E3V2-D6-01` | `E3V3-D6-01` | inherited, presentation corrected |
| `E3V2-D6-02` | `E3V3-D6-02` | inherited, presentation corrected |
| `E3V2-D6-03` | `E3V3-D6-03` | inherited, presentation corrected |
| `E3V2-D6-04` | `E3V3-D6-04` | inherited, drain/withdrawal corrected |
| `E3V2-D7-01` | `E3V3-D7-01` | inherited, presentation corrected |
| `E3V2-D7-02` | `E3V3-D7-02` | inherited, WD-NOT-REQUIRED correction |
| `E3V2-D7-03` | `E3V3-D7-03` | inherited, withdrawal count corrected |
| `E3V2-D7-04` | `E3V3-D7-04` | inherited, drain checkpoint added |
| `E3V2-D7-05` | `E3V3-D7-05` | inherited, drain checkpoint added |
| `E3V2-D7-06` | `E3V3-D7-06` | inherited, denial/drain clarification |
| — | `E3V3-D7-07` | new late-target/drain case |
| `E3V2-D8-01` | `E3V3-D8-01` | replaced with first-close hold/waiter/cleanup schedule |
| `E3V2-D8-02` | `E3V3-D8-02` | inherited, repeat rule corrected |
| `E3V2-D8-03` | `E3V3-D8-03` | inherited, order-independent/no-unentered-close correction |
| `E3V2-D8-04` | `E3V3-D8-04` | inherited, repeat rule corrected |
| `E3V2-D8-05` | `E3V3-D8-05` | replaced; dispatch/permutation matrix removed |
| `E3V2-C7-01` | `E3V3-C7-01` | inherited, INITIAL-NO-OWNER named |
| `E3V2-C7-02` | `E3V3-C7-02` | inherited, RUN-PROTECTED added; C9 both-null variant added |
| `E3V2-C7-03` | `E3V3-C7-03` | inherited, UI/native separation clarified |

**Variant-level replacements:**

- v2 `E3V2-D1-02.V08-AFTER-SETUP-MISSING` → v3
  `E3V3-D1-02.V08-AFTER-SETUP-THROW` (C9 makes definition-null a positive path; the
  held-setup repeat uses the thrown read).
- v2 `E3V2-D4-03.V01-MISSING-DEFINITION` → v3
  `E3V3-D4-03.V02-DEFINITION-NULL-RECEIPT-PRESENT` (positive under C9).
- v2 `E3V2-D4-05.V01-RECEIPT-NULL` → v3
  `E3V3-D4-03.V03-DEFINITION-PRESENT-RECEIPT-NULL` (positive under C9).
- v2 `E3V2-D4-05.V02-RECEIPT-PRESENT` → v3
  `E3V3-D4-03.V01-DEFINITION-PRESENT-RECEIPT-PRESENT` (positive under C9).
- New v3 `E3V3-D4-03.V04-DEFINITION-NULL-RECEIPT-NULL` (both-null positive under C9).
- v2 `E3V2-D7-02.V02-TARGET-MASTER` → v3
  `E3V3-D7-02.V02-TARGET-MASTER-SETUP-THROW` (the old setup-missing base is no longer a
  failure under C9).
- v2 D8-05 dispatch variants (V01–V05) → v3 D8-05 order-independent variants (V01–V05)
  with no fixture-selected close-dispatch field.
- v2 D8-01 V01 → v3 D8-01 V01/V02 with first-close hold and cleanup-alive checks.

All other variant slugs are retained with the `E3V2-`→`E3V3-` prefix mapping.

## 11. Static and runtime status

The static verification results are in `coverage.md` §5. They are local static checks of
the design files, not application execution. All 39 cases and 160 variants remain
`NOT RUN`; no PASS, independent review, native result, owner result or product-readiness
claim is made.
