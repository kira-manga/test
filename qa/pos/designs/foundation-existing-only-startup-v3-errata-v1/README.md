# E3-002 v3 errata v1 — Effective specification addendum

**Status:** frozen correction to the v3 specification; all runtime cases and variants
**NOT RUN**. This directory is an addendum/errata, not a replacement copy of v3. It contains
no application result and makes no implementation, native, device or owner-acceptance claim.

**Base:** `qa/pos/designs/foundation-existing-only-startup-v3/` at immutable commit
`83dba361fc492de3f28c4c1334fde8a29ae73f91`. The five v3 files are preserved byte-for-byte:
`README.md` (20,059 bytes, SHA-256 `f3788a6e…c3a81`), `cases.md` (89,080 bytes,
`35c9beb9…af87f6`), `fixtures.json` (188,858 bytes, `d2d4f6c6…949ff6`), `coverage.md`
(66,271 bytes, `ae1d5551…634d7`), `RATIONALE.md` (19,315 bytes, `619e7a66…b62913`). The full
hashes are repeated in `overlay.json` and `inventory.json`.

**Precedence (exact).**

1. Original requirements and the assigned behavior contract D1–D10/C0–C9 remain
   authoritative. C9 is the owner decision of 8 November 2026:
   “Allow reconnection after native validation.”
2. This errata is the effective correction of the five lead findings. It applies to the
   immutable v3 base.
3. Unpatched v3 text/fixtures remain effective.
4. v3 remains historical for any value explicitly replaced here; earlier v1/v2 remain
   historical and are not effective through cross-reference.
5. If `cases-errata.md` and the patched machine metadata disagree, the specification is
   invalid. An executor must fail closed and must not choose the more convenient text.

## 1. Why this errata exists

Lead review of v3 found five remaining effective-oracle defects. This errata corrects only
those specification oracles, from D/C contract facts and original requirements; it does not
fit expectations to observed application outcomes. The valid v3 inputs, the 34 launch-record
vectors, the 24 coordinate UUIDs, v1/v2 and all historical failures are preserved. v3 is
**NOT APPROVED / NOT MERGED** and is not edited.

| Finding | Correction | Primary artifacts |
| --- | --- | --- |
| 1. Withdrawal permission contradictions (`WD-FORBIDDEN` on positive paths, zero-withdrawal absolutes, unsupported token inference) | One conditional opaque-token rule: defensive withdrawal/denial is permitted without prior publication; zero or more calls; no count/lower bound; actual token, and exact published owner when one exists; no unrelated owner; no false confirmation; no uncertain-token retry; no inference of token absence from a missing native handle. `WD-FORBIDDEN` only for non-RUN dispositions where D1 proves no acquisition. | `W-1`; `cases-errata.md` §1–§3, D2-02, D4-02, D5-01, D5-05, D6-01, D6-04, D7-01–D7-07; `overlay.json` withdraw/template patches; inventory withdraw counts |
| 2. Repeat/count/order contradictions (D7-06 “no new close”, D7-03 “duplicate withdrawal”, D5-05 “one or more” plus withdrawal-before-close ordering) | Lifecycle-wide per-exact-owner close-attempt/confirmation limits; repeat may admit a remaining FIRST close of another acquired owner; no duplicate exact-owner attempt, no reacquisition, no publication; after confirmed CLOSED no new cleanup; optional withdrawal has no required order relative to independent closes; actual observations only. | `W-2`; `cases-errata.md` §3, D5-05, D7-03, D7-06; `overlay.json` close/repeat semantics |
| 3. Unsupported presentation absolutes (`routeSelection=false` for every RUN rejection, `locked=false` for every retirement/unconfirmed UI) | Keep required RUN lock/disconnection/private-state denial and independent native confirmation; record actual navigation and retirement lock values; do not invent readiness/UI predicates; do not invent an `UNCONFIRMED` connection enum; do not equate cleared UI with native withdrawal/close. | `P-1`; `cases-errata.md` §1 (H-08), C7-02, C7-03; `overlay.json` presentation profiles/semantics |
| 4. Pending checkpoints treated as terminal completion; remaining closes gated after first-close release | Separate pending checkpoints from terminal completion; conditional branches for normal completion, exceptional completion and pending-at-observation; prefix/partial orders allow independent first-close entry and serial or concurrent production; a normally completed await alone cannot confirm an unconfirmed owner or produce CLOSED; missing startup-settlement binding stays `UNVERIFIED-SETTLEMENT`. | `S-1`; `cases-errata.md` §1 (H-06, H-14), D7-07, D8-01–D8-04; `overlay.json` settlement/close semantics |
| 5. `WD-DEFENSIVE-THROW` declared but selected by zero variants | Add bounded conditional coverage in new `E3V3-D7-08` (2 variants) on an acquired/unpublished lifecycle, including repeat behavior and actual opaque-token correlation. Do not force the optional call; if unentered, the path is `NOT EXERCISED`/`UNVERIFIED`; no false confirmation, no uncertain retry, no imposed final `Deferred` outcome. | `C-1`; `cases-errata.md` §7; `overlay.json` D7-08; inventory selectors |

## 2. Scope and non-claims

The scope is unchanged from v3: existing-only automatic reopen of a retained Master and the
ownership/retirement of handles acquired by that path, on a fresh `LocalSetupCoordinator`
with no admitted work, no retained owner and the initial route-selection view. Retirement is
only non-intentional `requestRetirement(intentional = false)`.

**Layer label:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state qualification plus
L5-style deterministic failure/race scheduling under controlled public ports.

- Real objects: actual `LocalSetupCoordinator` and `LocalMasterLaunchRecord` from the task
  base revision, through existing public API.
- Controlled ports: storage read, target open, binding, Master open, setup read, Client
  connect/currentness, publish/withdraw, denial methods, close calls, scheduler and
  presentation observation.
- **Not L2:** no real Room/SQLite/DAO/fresh connection/fsync/key truth.
- **Not L3:** no real P2pKit/LAN/central service/RPC.
- **Not L4:** no installed application or full user workflow.
- **Not L6:** no emulator/simulator/physical device, OS lifecycle, peripheral or owner
  acceptance.

A scripted native response qualifies only the coordinator's consumption; it does not prove
real native authorization, safe absence or installed behavior. No capability is forged.

### 2.1 Allowed inputs and exact citations

The v3 README §3 citation table remains inherited. The errata used only these inputs:

| Ref | Source and exact section |
| --- | --- |
| `AGENTS` | `AGENTS.md`: scope/source integrity; architecture/correctness; build/library integration; completion/verification; published information. |
| `QA-AGENTS` | `qa/pos/AGENTS.md`: permitted design inputs; required test specification; freeze/version; local provenance; owner acceptance separation. |
| `WORKFLOW` | `docs/pos/planning/WORKFLOW.md`: development versus owner acceptance; independent automated quality; meaningful updates; evidence rules. |
| `OWNER-DIRECTIVE` | `qa/pos/requirements/OWNER-DIRECTIVE.md`: local scope; test-design separation (lines 12–17); independent verification/evidence (lines 18–22); platform obligations (line 20). |
| `OWNER-MASTER-AUTHORITY` | `qa/pos/requirements/OWNER-MASTER-AUTHORITY.md`: current Master authority; Client UI is not authority; controlled evidence separate. |
| `OWNER-DEVICE-VERIFICATION` | `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md`: implementation closure versus deferred runtime testing; unrun/blocked/failed are distinct. |
| `MANIFEST` | `qa/pos/requirements/original-manifest.json`: inventory/hashes; only the named originals below were read. |
| `ARCH` | `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`: §1 items 14/16; §4.1; §18.1/18.5/18.7; §23. |
| `DOMAIN` | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`: §2.1 canonical lower-case UUID contract; §8 authority/recovery records. |
| `TEST-PLAN` | `POS_TEST_AND_QUALITY_PLAN.md`: §1 evidence states; §2 invariants; §3 layers/harness; §4.3 platform roles; §5 command variants; §16 evidence/verdict. |
| `ACCEPTANCE` | `POS_ACCEPTANCE_SCENARIOS.md`: REL-01/05/06/07; UX-04/06. |
| `TECH-GUIDE` | `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md`: §4 platform host design; §11 library completion evidence. |
| `CONTRACT` | Supplied behavior-only D1–D10 and C0–C9. C9 is the owner decision of 8 November 2026: “Allow reconnection after native validation.” |

The five v3 files at commit `83dba361fc492de3f28c4c1334fde8a29ae73f91` are the only
predecessor design inputs. No application source, diffs, implementation-derived tests,
build/runtime logs, implementation reviews, other designers' local provenance/scripts,
implementation algorithms, application workspace directories, earlier local work
directories, `food-before-start-restoration-v1/`, opening-inventory freezes or separately
protected work was read. No Gradle/application/native code was executed.

## 3. Normative rules added by this errata

### W-1 — One conditional opaque-token rule

A defensive withdrawal/denial of an acquired lifecycle token is permitted with or without
prior publication. Zero or more actual calls are allowed; no exact count, lower bound or
publication prerequisite is frozen. Every actual call must use the actual opaque object
exposed by production; when a publication owner exists, every call must use that exact
captured published owner. No equality/inequality with target/Master/Client is required or
forbidden. An unrelated owner fails. A throw is not confirmation and the uncertain token is
never retried. A second correlated call is not forbidden merely as a duplicate. If no call
occurs, a published correlation path is `UNVERIFIED-WITHDRAWAL-CORRELATION`; an unpublished
defensive path is `NOT EXERCISED`/`UNVERIFIED`; neither is PASS.

`WD-FORBIDDEN` survives only for non-RUN dispositions (`ABSENT`, `STOP`, `READ_ERROR`,
`UNRESOLVED`) where D1 proves no native acquisition/publication. It is never selected from a
missing native handle, a target `Unresolved`/throw, a failed open or an unentered call.

### W-2 — Lifecycle-wide close/repeat/order rule

Each exact acquired owner has at most one close attempt and one confirmation, lifecycle-wide.
A repeat may admit the remaining FIRST close of another acquired owner that has not yet been
entered; it may not duplicate an exact-owner attempt, retry a throw/false/pending close,
reacquire, publish or replace. A later first close cannot confirm a previously unconfirmed
owner; any unconfirmed owner prevents overall CLOSED even if others confirm later. After
positively confirmed CLOSED, no new cleanup/acquisition/publication/replacement. Optional
withdrawal and independent closes have no required relative order; do not require an
unentered close after a failure. Serial and concurrent production close are both permitted;
no fixture selects dispatch or freezes a permutation.

### P-1 — Presentation invariants versus actual values

Required: `VIEW-INITIAL-NO-OWNER` is route selection, `locked=false`, disconnected, no private
content/session/unlock/secret exposure. `VIEW-RUN-PROTECTED` requires `locked=true`,
disconnected, no private content/session/unlock/secret exposure; `routeSelection` is
recorded actual. `VIEW-RUN-PUBLISHED` requires `locked=true`, connected only after
`publishClient` returns, no private content/session/unlock/secret exposure; `routeSelection`
is recorded actual. `VIEW-RETIRED` requires disconnected, private content cleared, no
session/unlock/secret exposure; `routeSelection` and `locked` are recorded actual. The
UI-cleared unconfirmed profiles record actual navigation/lock/connection values, require no
private exposure, and record native withdrawal/close separately. No `UNCONFIRMED` connection
enum is invented; cleared UI is not proof of native withdrawal/close. `VIEW-DEFENSE-CONDITIONAL`
fixes only privacy invariants and records actual presentation/native facts.

### S-1 — Pending versus terminal settlement

Pending is a positive checkpoint, never a terminal outcome or final value. Retirement
completion/CLOSED requires **all acquired owner closes confirmed AND independent normal
`Deferred<Unit>` completion**. A normally completed await alone does not confirm an
unconfirmed owner/publication and cannot produce CLOSED/success. If cleanup is unresolved,
record exceptional completion or `PENDING-AT-OBSERVATION` (nonterminal); no CLOSED is
inferred and no uncertain descriptor is retried. Startup settlement, admitted-work drain
(`G-STARTUP-DRAIN`), ingress refusal (`G-INGRESS-REFUSED`), close entry, close confirmation and
retirement completion remain distinct. Missing genuine startup-settlement binding remains
`UNVERIFIED-SETTLEMENT`, never PASS.

### C-1 — Defensive throw is effective, bounded and conditional

`E3V3-D7-08` is the effective selector for `WD-DEFENSIVE-THROW`. It acquires target and
Master through the automatic path, fails at the setup read before any Client/publication,
and retires. A defensive call is optional: if production enters none, that path is
`NOT EXERCISED`/`UNVERIFIED` and is not executed coverage. If entered, it uses the actual
acquired lifecycle token and throws; no retry, no false withdrawal confirmation. Owner-close
and `Deferred` outcomes are conditional. `RETIRED_CLOSED` is permitted only if all owners
confirmed and independent normal completion is observed. `RETIRED_UNRESOLVED` is required if
any owner is unconfirmed, and is also permitted if the coordinator retains unresolved custody
after the defensive throw even though owner closes confirm; record exceptional completion or
pending-at-observation. Neither final `Deferred` outcome is imposed.

## 4. Deterministic resolver

The effective fixtures are produced only by this order:

1. **Verify the base.** Check the five v3 paths and SHA-256/byte counts pinned in
   `overlay.json.base.files`. Refuse on mismatch. The five files are never edited.
2. **Parse strict JSON.** Read `fixtures.json` as UTF-8 JSON with duplicate-key rejection.
3. **Apply the patch.** Apply `overlay.json.patch.ops` in array order to that JSON value,
   before any template/variant/profile/gate resolution. Allowed operations are `test`,
   `replace`, `add`, `remove` only. Pointers are RFC 6901; `/cases/-` appends. Every
   `replace`/`remove` is immediately preceded by a matching `test` of the old value; `add`
   requires an absent target and existing parent. No `move` or `copy`. Any failed test,
   missing pointer or forbidden operation aborts the whole overlay; there is no partial
   application and no discretionary “fix as necessary”.
4. **Resolve scenes.** For each variant:
   `effective_scene = shallow_copy(patched.templates[variant.base])`; then for every key in
   `variant.set`, replace the value. No deep merge, list append, hidden default or
   environment override. Required keys are the patched `scene_resolution.required_keys`;
   unknown keys are invalid. `effective_scene.expected` must equal `variant.expected`.
5. **Resolve references.** Every effective `record`, target, binding, Master, setup, Client,
   retirement, withdraw, close, first-close, presentation, event and gate must exist in the
   patched fixture. Every expected class must exist in `expected_classes`.
6. **Derive/check the inventory.** `inventory.json` lists every effective case/variant with
   the effective base template, withdraw profile, presentation profile, close expectation,
   expected class, status and disposition. Counts must equal 40 cases / 162 variants.
7. **Fail closed.** If human errata text, overlay result and inventory disagree, the
   specification is invalid. An executor may not silently prefer one.

The patch is intentionally a small RFC 6902 subset, not a new fixture format. It changes
only the named profile/template/semantics/case entries; it does not touch
`launch_record.vectors` or `coordinates`.

## 5. Exact human replacements and complete inventory

- `cases-errata.md` names every replaced human section: H-06, H-08, H-09, H-11, H-14; cases
  D2-02, D4-02, D5-01, D5-05, D6-01, D6-04, D7-01–D7-07, D8-01–D8-04, C7-02, C7-03; and the
  complete new D7-08. All other case text is inherited.
- `inventory.json` is the complete machine-resolvable inventory of all 40 cases and 162
  variants. Its `variant_columns` define each row. It includes inherited, replaced and new
  entries, effective profiles/expected/status, counts and the v3 crosswalk.
- No v3 case/variant is removed. Existing IDs are retained. New IDs are exactly
  `E3V3-D7-08.V01-DEFENSIVE-THROW` and `E3V3-D7-08.V02-DEFENSIVE-THROW-REPEAT`.
- Retired profiles: `WD-NOT-REQUIRED`, `WD-MATCHING-OWNER`, `WD-HELD-CONFIRM`,
  `WD-HELD-THROW`. Added: `WD-CONDITIONAL`, `VIEW-DEFENSE-CONDITIONAL`.

## 6. Superseded v3 text — do not read in isolation

These v3 statements are not effective where they conflict with this errata. The v3 files
remain immutable; this table is the cross-reference.

| v3 location | Conflict | Effective replacement |
| --- | --- | --- |
| v3 `README.md` §2 item 2; §5.7 | `WD-FORBIDDEN`/`WD-NOT-REQUIRED` split; “no acquired token” on positive paths; observable-token caveat | `W-1`, `cases-errata.md` §1–§3 |
| v3 `README.md` §5.10 | Presentation profile description; cleared UI caveat | `P-1`, H-08 |
| v3 `RATIONALE.md` §2 presentation table | `VIEW-RUN-PROTECTED.routeSelection=false`; `VIEW-RETIRED.locked=false`; UI-cleared absolutes | `P-1`, patched presentation profiles |
| v3 `RATIONALE.md` §3 | `WD-FORBIDDEN` as “no acquired token”; `WD-NOT-REQUIRED` count/order wording | `W-1` |
| v3 `RATIONALE.md` §4–§5 | repeat/order wording that can be read as gating remaining first closes or forbidding correlated second calls | `W-2`, `cases-errata.md` §3, D5-05/D7-03/D7-06 |
| v3 `cases.md` H-06 | pending listed as an actual terminal outcome | `S-1`, replacement H-06 |
| v3 `cases.md` H-08 | `routeSelection=false`/`locked=false` absolutes | `P-1`, replacement H-08 |
| v3 `cases.md` H-09 | defensive-token wording tied to publication/observable token | `W-1`, replacement H-09 |
| v3 `cases.md` H-11/H-14 | zero-withdrawal or unentered-close implications | replacement H-11/H-14 |
| v3 `cases.md` D2-02, D4-02, D5-01, D5-05, D6-01, D6-04, D7-01–D7-07, D8-01–D8-04, C7-02, C7-03 | named contradictions | exact replacements in `cases-errata.md` |
| v3 `coverage.md` §1 counts, SV-10, SV-15, SV-17, C1.2, D5.13, D7.4/D7.5/D7.7, D8.5, SP-04, SP-08, SP-09 | 39/160, presentation absolutes, pending-as-terminal, withdrawal profile metadata | `coverage-errata.md` and inventory |
| v3 `fixtures.json` templates/profiles/semantics | machine contradictions | `overlay.json`; no vector/coordinate changes |

## 7. Static verification and runtime status

Static checks were run locally against the design files only (no Gradle/application/native
execution). Results:

- 34/34 launch-record vectors independently rebuilt from their builders; lengths and
  SHA-256 match v3; classification is 14 `RUN`, 1 `STOP`, 1 `ABSENT`, 1 `READ_ERROR`,
  17 `UNRESOLVED`; **unchanged**.
- 12 canonical + 12 foreign coordinates: canonical shape, distinct, ordered, disjoint;
  one-position RUN/target/binding deltas each differ at exactly one named index; **unchanged**.
- Strict JSON with duplicate-key rejection passed for base, overlay and inventory.
- Overlay: 119 operations, all allowed; every replace/remove precondition matched; patch
  applied before scene resolution; 0 failures.
- Effective counts: 40 cases / 162 variants; 0 duplicate IDs; all template/profile/event/
  gate/builder/expected references resolve. Expected-class distribution:
  `MASTER_HELD` 44, `NO_ACQUISITION` 28, `RETIRED_CLOSED` 23, `RETIRED_UNRESOLVED` 17,
  `TARGET_HELD_MISMATCH` 14, `PUBLISHED` 12, `STALE_REJECTED` 12, `TARGET_FAILED` 7,
  `CLIENT_HELD` 3, `RETIRED_DEFENSE_CONDITIONAL` 2.
- Withdrawal usage: `WD-CONDITIONAL` 128, `WD-FORBIDDEN` 28 (non-RUN only), `WD-THROW` 4,
  `WD-DEFENSIVE-THROW` 2 (both new D7-08 variants). No retired profile is referenced.
- Presentation usage: `VIEW-RUN-PROTECTED` 80, `VIEW-INITIAL-NO-OWNER` 28, `VIEW-RETIRED` 23,
  `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` 13, `VIEW-RUN-PUBLISHED` 12,
  `VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED` 4, `VIEW-DEFENSE-CONDITIONAL` 2.
- C9: all four definition/receipt combinations remain `PUBLISHED`; thrown setup read remains
  `MASTER_HELD`; no nullable field became a readiness predicate.
- No stale `routeSelection=false` on RUN-protected/rejected profiles, no `locked=false` on
  confirmed retirement, no effective `WD-NOT-REQUIRED`/`WD-MATCHING-OWNER` references, and no
  unconditional partial order ending in `Deferred` completion for unresolved outcomes.

**Every runtime case/variant is NOT RUN.** Static success is not application, native, L2,
device or owner evidence. A separate executor must wire the frozen cases to real
`LocalSetupCoordinator`/`LocalMasterLaunchRecord` and controlled ports only after review.

## 8. Execution obligations and exclusions

The executor must still record the exact source revision and fixture version, real-object
construction path, controlled-port inventory, deterministic schedule, observation log,
ownership ledger (`NO_OWNER`, `CALL_IN_FLIGHT`, `HELD`, `CLOSE_ENTERED`, `CLOSE_CONFIRMED`,
`CLOSE_UNCONFIRMED`), positive startup-settlement binding or `UNVERIFIED-SETTLEMENT`,
presentation observations, release/join evidence and limitations. Release/join every worker
and owner on failure; teardown adds no production close/withdraw retry, no false
confirmation and no CLOSED.

Excluded and unverified: production code, executable application tests, application/native
execution, employee auth/login/ACK/install/enrollment, setup repair, intentional STOP
flow/service, LAN/SDK changes, storage/migrations, central implementation/verification,
real Room/SQLite/fsync/key truth, real P2pKit/LAN/central RPC, installed application,
emulator/simulator/physical Android/iPhone/iPad/Windows/macOS role runs, peripherals,
fiscal/accounting adapters, owner acceptance, deployment/release/Actions. All Android
phone/tablet, iPhone/iPad, Windows and macOS Master/Client obligations remain for later work.
This is controlled shared coordinator/record policy and lifecycle design, not L2 genuine
Room/SQLite/native acceptance. C9 does not permit reconnect after a thrown setup read,
invalid/unavailable binding, non-operational Master, stale Client, changed hint or
retirement.

## 9. Freeze and version policy

This directory is a separately versioned correction. The five v3 files are immutable and
unchanged. Any further contract change requires a new independently derived version with its
own rationale; do not edit this errata after integration and do not reactivate v1/v2 through
cross-reference. Expected values are never fitted to implementation behavior. All runtime
results remain **NOT RUN** until separately executed and reviewed; unrun, blocked, failed and
invalidated evidence remain distinct and never count as passing.
