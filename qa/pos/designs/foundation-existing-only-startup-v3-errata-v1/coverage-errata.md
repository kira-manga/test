# E3-002 v3 errata v1 — Coverage and static verification

**Status:** frozen specification; all runtime cases and variants **NOT RUN**. This file is
the traceability/static record for `qa/pos/designs/foundation-existing-only-startup-v3-errata-v1/`.
It does not contain an execution result, a PASS, an independent review claim or an
owner-acceptance claim.

**Base:** v3 at `83dba361fc492de3f28c4c1334fde8a29ae73f91`; the five v3 files are unchanged.
Effective model: v3 + `overlay.json`; complete machine inventory: `inventory.json`; human
replacements: `cases-errata.md`.

**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state plus deterministic L5-style
failure/race scheduling under controlled public ports. Not L2 (no real Room/SQLite/DAO/fresh
connection), not L3 (no real P2pKit/LAN/central service), not L4 (no installed application),
not L6 (no device/peripheral/owner run).

## 1. Inventory and exact counts

| Item | Count | Detail |
| --- | ---: | --- |
| Effective runtime cases | 40 | 39 v3 cases + new `E3V3-D7-08` |
| Effective runtime variants | 162 | 160 v3 variants + 2 new D7-08 variants; all `NOT RUN` |
| D1 cases/variants | 3 / 37 | unchanged |
| D2 cases/variants | 4 / 7 | unchanged |
| D3 cases/variants | 3 / 29 | unchanged |
| D4 cases/variants | 5 / 17 | unchanged |
| D5 cases/variants | 5 / 5 | unchanged |
| D6 cases/variants | 4 / 13 | unchanged |
| D7 cases/variants | 8 / 21 | 7/19 v3 + D7-08 1/2 |
| D8 cases/variants | 5 / 22 | unchanged |
| C7 cases/variants | 3 / 11 | unchanged |
| Launch-record vectors | 34 | 14 RUN, 1 STOP, 1 ABSENT, 1 READ_ERROR, 17 UNRESOLVED; unchanged |
| Canonical/foreign coordinates | 12 + 12 | canonical, distinct, ordered, disjoint; unchanged |
| One-position RUN records | 12 | each differs at exactly one D3 index; unchanged |
| One-position target mismatches | 12 + 1 | twelve target-side plus one stored-foreign-RUN direction; unchanged |
| One-position binding changes | 12 | each differs at exactly one D3 index; unchanged |
| Master modes | 9 | 1 `OPERATIONAL`; 8 non-operational; unchanged |
| C9 setup combinations | 4 | definition/receipt present or absent individually and together; all `PUBLISHED` |
| Close-outcome variants | 9 | unchanged |
| Order-independent close variants | 5 | unchanged |
| Repeat-after-outcome variants | 4 | unchanged |
| Unpublication-throw variants | 2 | unchanged |
| Waiter-cancel variants | 2 | unchanged |
| Late-target drain variants | 3 | unchanged |
| Defensive-throw variants | 2 | new D7-08; conditional, `NOT RUN` |

Expected final classes across 162 variants:

| Class | Variants |
| --- | ---: |
| `MASTER_HELD` | 44 |
| `NO_ACQUISITION` | 28 |
| `RETIRED_CLOSED` | 23 |
| `RETIRED_UNRESOLVED` | 17 |
| `TARGET_HELD_MISMATCH` | 14 |
| `PUBLISHED` | 12 |
| `STALE_REJECTED` | 12 |
| `TARGET_FAILED` | 7 |
| `CLIENT_HELD` | 3 |
| `RETIRED_DEFENSE_CONDITIONAL` | 2 |
| **Total** | **162** |

Withdrawal-profile usage after the overlay:

| Profile | Variants | Rule |
| --- | ---: | --- |
| `WD-CONDITIONAL` | 128 | zero or more defensive calls; actual token / exact published owner; no count/lower bound; no publication prerequisite |
| `WD-FORBIDDEN` | 28 | non-RUN `T-ENTRY` only; D1 proves no acquisition/token |
| `WD-THROW` | 4 | published unpublication throw; no retry/no CLOSED |
| `WD-DEFENSIVE-THROW` | 2 | new D7-08; profile selected but optional call not forced; unentered path `NOT EXERCISED`/`UNVERIFIED`, entered path executed-failed; not counted as executed coverage from selection alone |

Presentation usage after the overlay:

| Profile | Variants | Required / recorded |
| --- | ---: | --- |
| `VIEW-RUN-PROTECTED` | 80 | `locked=true`, disconnected, no private/session/unlock/secret; `routeSelection` actual |
| `VIEW-INITIAL-NO-OWNER` | 28 | route selection, `locked=false`, disconnected, no private/session/unlock/secret |
| `VIEW-RETIRED` | 23 | disconnected, private cleared, no session/unlock/secret; `routeSelection`/`locked` actual |
| `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` | 13 | UI evidence only; navigation/lock/connection actual; no private; native close unconfirmed |
| `VIEW-RUN-PUBLISHED` | 12 | `locked=true`, connected after publish, no private/session/unlock/secret; `routeSelection` actual |
| `VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED` | 4 | UI evidence only; navigation/lock/connection actual; no private; native withdrawal unconfirmed |
| `VIEW-DEFENSE-CONDITIONAL` | 2 | privacy invariants only; all presentation/native facts actual |

All 40 cases and 162 variants are `NOT RUN`. No variant carries an execution result.

## 2. Complete effective case inventory

`inventory.json` is the complete machine-resolvable variant inventory. Its
`variant_columns` are: `variant_id`, `base_template`, `withdraw_profile`,
`presentation_profile`, `close_expectation`, `expected_class`, `status`, `disposition`,
`changed`. Every one of the 162 rows is `NOT RUN`.

The case-level view below is complete at the case level; the per-variant rows are in
`inventory.json`. “Human” states whether `cases-errata.md` replaces human text;
“Effective” states whether the machine scene/profile changed.

| Case | Title | Effective | Human | Variants | Effective change |
| --- | --- | --- | --- | ---: | --- |
| `E3V3-D1-01` | Launch-record disposition and INITIAL-NO-OWNER presentation | inherited | inherited | 20 | — |
| `E3V3-D1-02` | Repeated automatic entry after an outcome | replaced | inherited | 12 | withdraw |
| `E3V3-D1-03` | Admitted-work, retained-owner and lifecycle entry refusal | replaced | inherited | 5 | withdraw |
| `E3V3-D2-01` | Valid RUN permits an existing-only acquisition attempt | replaced | inherited | 1 | withdraw |
| `E3V3-D2-02` | Native target failure has no creating fallback | replaced | replaced | 2 | withdraw |
| `E3V3-D2-03` | RUN alone establishes no employee, device or policy authority | replaced | inherited | 2 | withdraw |
| `E3V3-D2-04` | Master-open failure has no fallback | replaced | inherited | 2 | withdraw |
| `E3V3-D3-01` | All twelve coordinates match and binding agrees | replaced | inherited | 1 | withdraw |
| `E3V3-D3-02` | Twelve target mismatches plus a stored foreign RUN reaching acquisition | replaced | inherited | 13 | withdraw |
| `E3V3-D3-03` | Binding disagreement or refusal stops further opening and publication | replaced | inherited | 15 | withdraw |
| `E3V3-D4-01` | Operational Master receives the exact target context | replaced | inherited | 1 | withdraw |
| `E3V3-D4-02` | All eight non-operational Master modes refuse automatic reconnection | replaced | replaced | 8 | withdraw |
| `E3V3-D4-03` | All four nullable definition/receipt combinations permit reconnection under C9 | replaced | inherited | 4 | withdraw |
| `E3V3-D4-04` | Throwing original setup read remains held without fallback | replaced | inherited | 1 | withdraw |
| `E3V3-D4-06` | Native role and binding refusal is consumed as refusal | replaced | inherited | 3 | withdraw |
| `E3V3-D5-01` | Exact Master, REOPEN_EXISTING action and exact Client publication | replaced | replaced | 1 | withdraw |
| `E3V3-D5-02` | Null Client does not publish or trigger alternate enrollment | replaced | inherited | 1 | withdraw |
| `E3V3-D5-03` | Throwing Client does not publish or trigger alternate enrollment | replaced | inherited | 1 | withdraw |
| `E3V3-D5-04` | Stale Client does not publish or trigger alternate enrollment | replaced | inherited | 1 | withdraw |
| `E3V3-D5-05` | Opaque publication owner is captured and correlated on withdrawal | replaced | replaced | 1 | withdraw |
| `E3V3-D6-01` | Changed launch hint during a held Client call prevents publication | replaced | replaced | 3 | withdraw |
| `E3V3-D6-02` | Master leaving OPERATIONAL during a held Client call prevents publication | replaced | inherited | 8 | withdraw |
| `E3V3-D6-03` | Client invalidated during a held call prevents publication | replaced | inherited | 1 | withdraw |
| `E3V3-D6-04` | Retirement during a held Client call prevents publication and captures the late Client | replaced | replaced | 1 | withdraw |
| `E3V3-D7-01` | Failed startup retains custody accounting without inventing closure | replaced | replaced | 8 | withdraw |
| `E3V3-D7-02` | Retirement after unpublished failure closes every acquired owner | replaced | replaced | 2 | withdraw |
| `E3V3-D7-03` | Retirement after publication withdraws the matching owner and closes all owners | replaced | replaced | 1 | withdraw |
| `E3V3-D7-04` | Master handle returning after retirement is captured without publication | replaced | replaced | 1 | withdraw |
| `E3V3-D7-05` | Client handle returning after retirement is captured without publication | replaced | replaced | 1 | withdraw |
| `E3V3-D7-06` | Retiring and closed lifecycle refuses ingress and replacement | replaced | replaced | 3 | withdraw |
| `E3V3-D7-07` | Retirement during held openTarget captures the late target without progression | replaced | replaced | 3 | withdraw |
| `E3V3-D8-01` | Cancelling the UI waiter does not cancel independent cleanup | replaced | replaced | 2 | withdraw |
| `E3V3-D8-02` | Throwing unpublication retains unresolved custody without retry | replaced | replaced | 2 | — |
| `E3V3-D8-03` | Pending, throwing and false close outcomes never become confirmation | replaced | replaced | 9 | withdraw |
| `E3V3-D8-04` | Repeated retirement after a close outcome does not duplicate cleanup | replaced | replaced | 4 | withdraw |
| `E3V3-D8-05` | Close order is production-chosen and order-independent | replaced | inherited | 5 | withdraw |
| `E3V3-C7-01` | Absent, STOP, read-error and unresolved records preserve INITIAL-NO-OWNER | inherited | inherited | 4 | — |
| `E3V3-C7-02` | Automatic RUN attempt maintains protected presentation | replaced | replaced | 5 | withdraw |
| `E3V3-C7-03` | Cleared UI state is not proof of native withdrawal or close | replaced | replaced | 2 | withdraw |
| `E3V3-D7-08` | Defensive withdrawal throw on an unpublished acquired lifecycle | new | new | 2 | — |

The “withdraw” change above is the shared `WD-CONDITIONAL`/`WD-DEFENSIVE-THROW` profile
change; presentation-profile semantics also changed for every variant using
`VIEW-RUN-PROTECTED`, `VIEW-RUN-PUBLISHED`, `VIEW-RETIRED`, the two UI-cleared profiles and
the new `VIEW-DEFENSE-CONDITIONAL`, even where the profile ID is unchanged. See
`inventory.json.profile_changes`.

## 3. Crosswalk and profile changes

- v3 cases: 39 inherited IDs; no removal. New: `E3V3-D7-08`.
- v3 variants: 160 inherited IDs; no removal. New:
  `E3V3-D7-08.V01-DEFENSIVE-THROW`, `E3V3-D7-08.V02-DEFENSIVE-THROW-REPEAT`.
- Retired profiles: `WD-NOT-REQUIRED`, `WD-MATCHING-OWNER`, `WD-HELD-CONFIRM`,
  `WD-HELD-THROW`.
- Added profiles: `WD-CONDITIONAL`, `VIEW-DEFENSE-CONDITIONAL`.
- `WD-FORBIDDEN` retained only for `T-ENTRY` non-RUN dispositions.
- `WD-THROW` retained for published unpublication throw.
- `WD-DEFENSIVE-THROW` effective only in D7-08; selected by both new variants; optional
  execution path is conditional. `CLOSE-MASTER-HELD-THROW` is an unused controlled close
  profile and is not executed coverage; `CLOSE-NONE` is a sentinel, not a run.
- The 34 record vectors and the 24 coordinate UUIDs are byte-for-byte unchanged.

## 4. Clause delta trace

All v3 D1–D10/C0–C9 rows not listed here are inherited unchanged. The following rows are
replaced or clarified; the human text is in `cases-errata.md`, the machine rule in
`overlay.json`.

| Clause | Delta | Effective case/rule |
| --- | --- | --- |
| D2.11 | Native absence/failure still forbids creating fallback; it does **not** prove no lifecycle token | D2-02; `W-1` |
| D4.2/D4.3 | Non-operational modes still refuse reconnect; optional defensive calls follow `WD-CONDITIONAL` | D4-02 |
| D5.1 | Exact Master/action/Client retained; pre-retirement withdrawal prohibition removed | D5-01 |
| D5.12/D5.13 | Opaque owner retained; zero-or-more defensive calls; exact published owner when one exists; no unrelated owner; no retry | D5-05, D7-03, D7-06; `W-1` |
| D6.4/D6.10 | Retirement during held calls still blocks publication; defensive calls optional and unordered | D6-04, D7-04/05/07 |
| D7.4 | Ingress withdrawal/denial: zero or more actual calls; no exact count; actual token/published owner | D7-02/03/04/05/06/07/08 |
| D7.6 | Each exact owner at most one close attempt/confirmation; remaining first close of another owner allowed after repeat | D7-06, D8-04/05; `W-2` |
| D7.7 | No CLOSED while pending/unconfirmed; pending is not a terminal value | D7-07, D8-01–D8-04; `S-1` |
| D7.9/D7.10 | Late handles captured/closed without publication; real controlled calls; conditional token/Deferred | D7-04/05/07, D6-04 |
| D8.1 | Waiter cancellation independent; first-entered-close hold; other closes may enter before/after; conditional terminal | D8-01 |
| D8.2 | All actual closes confirm still permits CLOSED, but only with independent normal Deferred completion; the defensive-throw branch remains conditional | D7-03/04/05/07/08, D8-01/05 |
| D8.3/D8.4 | Throw/false/pending never confirmation; no retry; no false CLOSED | D8-02/03/04, D7-08; `SP-E07` |
| D8.11 | No publication after unresolved cleanup | D8-02/03/04, D7-08 |
| D8.5 | Pending is a checkpoint; not terminal; held call released | D8-01/03; `S-1` |
| D8.12 | Repeat may admit remaining first close; no duplicate exact-owner attempt; no reacquisition | D7-06, D8-02/04; `W-2` |
| C1.2 | Correlation when a publication owner exists; actual acquired token otherwise; no returned handle inference | D5-05, D7-02/04/05/07; `W-1` |
| C5.4 | No final pending value; pending-at-observation is nonterminal | D8-03, D8-04; `S-1` |
| C5.7 | Unconfirmed owner/publication prevents CLOSED/replacement; normal await alone insufficient | D7-07, D8-01–D8-04; `S-1` |
| C6.1/C6.2 | No close order; serial/concurrent; independent close ports; prefix/conditional orders | D8-01/05, D7-06; `W-2` |
| C6.4 | Repeat after actual outcome checkpoint, not mere startup entry; no retry of uncertain token | D8-02, D8-04, D7-08 |
| C6.6 | Startup settlement/drain/ingress/close entry/confirmation/completion distinct | H-06, D7-07, D8-01; `S-1` |
| C7.4 | RUN lock/private-state protections preserved (`locked=true`, disconnected, no private) | H-08, C7-02; `P-1` |
| C7.6/C7.7 | UI clearing and native confirmation separate; no unsupported `routeSelection=false`/`locked=false`; no `UNCONFIRMED` enum | C7-03; `P-1` |
| C9.1–C9.6 | Preserved exactly: all four nullable combinations publish after native validation; thrown read held; no authority shortcut | D4-03, D4-04 |

## 5. Static verification register

These checks were run against the five immutable v3 files, `overlay.json` and
`inventory.json`, not application code. “Actual result” is the local output of the design
validator; no application/coordinator execution occurred.

| ID | Check | Actual result |
| --- | --- | --- |
| `SV-E01` | Strict JSON parse, duplicate-key rejection | Base/overlay/inventory parsed; 0 duplicate keys |
| `SV-E02` | Base pin: five v3 files, bytes and SHA-256 | 5/5 matched |
| `SV-E03` | Overlay allowed operations, pointers, replace/remove preconditions | 119 ops; all allowed; all preconditions matched; 0 failures |
| `SV-E04` | Patch applied before scene resolution | Resolver order fixed in README §4; validator applies patch first |
| `SV-E05` | Unique IDs and complete reference resolution | 40 cases, 162 variants; all template/profile/event/gate/builder/expected references resolve |
| `SV-E06` | Record builder reconstruction, lengths, SHA-256 | 34/34 matched; 14 RUN, 1 STOP, 1 ABSENT, 1 READ_ERROR, 17 UNRESOLVED |
| `SV-E07` | Vector/coordinate immutability | `launch_record` and `coordinates` objects unchanged by overlay |
| `SV-E08` | Canonical/distinct/ordered coordinates; one-position deltas | 12+12 canonical/distinct/disjoint; 12 RUN, 12 target, 12 binding one-position deltas each exactly one index |
| `SV-E09` | Counts and expected-class consistency | 40/162; class distribution as §1; 0 mismatches |
| `SV-E10` | Withdrawal-profile audit | `WD-CONDITIONAL` 128, `WD-FORBIDDEN` 28 (all non-RUN), `WD-THROW` 4, `WD-DEFENSIVE-THROW` 2; no retired profile reference |
| `SV-E11` | `WD-DEFENSIVE-THROW` effective coverage | Selected by exactly `E3V3-D7-08.V01/V02`; conditional; optional path not forced |
| `SV-E12` | Presentation audit | RUN-protected `locked=true`/disconnected retained; no `routeSelection=false` absolute; retirement `locked` actual; UI-cleared navigation/lock/connection actual |
| `SV-E13` | C9 preservation | Four combinations `PUBLISHED`; thrown setup read `MASTER_HELD`; no nullable readiness predicate |
| `SV-E14` | Pending/terminal audit | No unconditional partial order ends in `Deferred` completion for `RETIRED_UNRESOLVED`; `closed_requires` has both conditions; pending-at-observation nonterminal |
| `SV-E15` | Close/repeat audit | Per-exact-owner attempt/confirmation ≤1; repeat admits remaining FIRST close; no duplicate/reacquisition; post-CLOSED cleanup forbidden |
| `SV-E16` | Inventory consistency | Case/variant IDs, counts, profiles and expected classes match patched fixtures |
| `SV-E17` | Runtime claims | All 40/162 `NOT RUN`; no PASS/execution identity/raw log/owner result |
| `SV-E18` | Content audit | No credentials, private paths, machine limits, raw logs or execution identities in the committed errata |

Commands (from the repository root, local Python; no application build):

```
python3 -m json.tool qa/pos/designs/foundation-existing-only-startup-v3-errata-v1/overlay.json >/dev/null
python3 -m json.tool qa/pos/designs/foundation-existing-only-startup-v3-errata-v1/inventory.json >/dev/null
python3 <local strict overlay/inventory validator>
```

Actual result: `cases=40 variants=162 ops=119`, vectors
`run/stop/absent/read/unresolved = 14/1/1/1/17`, `ERRORS 0 WARNINGS 0`.

## 6. Static proofs

**SP-E01 — Withdrawal has one rule, not case-specific absolutes.** Every acquired lifecycle
uses `WD-CONDITIONAL`; `WD-FORBIDDEN` appears only on non-RUN `T-ENTRY` variants (28). No
positive publication, target-failure, late-handle or unpublished-retirement case mandates
zero withdrawal. The rule permits zero or more defensive calls, requires actual-token/
published-owner correlation, forbids unrelated owners and uncertain retries, and records an
absent call as `UNVERIFIED`/`NOT EXERCISED`.

**SP-E02 — Repeat does not duplicate or reacquire.** Each exact owner has attempt ≤1 and
confirmation ≤1. D7-06 and D8-04 allow the remaining first close of another owner after a
repeat; no duplicate exact-owner attempt, reacquisition or publication. After confirmed
CLOSED, no new cleanup. A later first close cannot confirm a previous unconfirmed owner.

**SP-E03 — Order is not over-frozen.** Withdrawal is optional and unordered relative to
independent closes. D8-01's first-close hold gates no other close; other closes may enter or
return before/after release. D8-05 uses independent ports; serial/concurrent production is
permitted; actual order is evidence only.

**SP-E04 — Presentation separates guarantees from observations.** RUN-protected retains
`locked=true`, disconnected and no private/session/unlock/secret. RUN navigation is actual,
not forced. Confirmed retirement records `locked`/navigation actual; disconnected/private
clearing remains required. UI-cleared profiles record navigation/lock/connection actual and
never claim native confirmation. No `UNCONFIRMED` enum exists.

**SP-E05 — Pending is not completion.** Positive pending checkpoints
(`G-DEFERRED-PENDING`, entered close not returned) are distinct from terminal observations.
CLOSED requires both all owner confirmations and independent normal `Deferred` completion.
Exceptional completion and pending-at-observation yield `RETIRED_UNRESOLVED`; no partial
order requires completion in that branch.

**SP-E06 — No false CLOSED from a normal await.** A normal `Deferred` completion without all
owner confirmations does not produce CLOSED/success. An unconfirmed owner/publication keeps
custody unresolved and prevents replacement. Teardown adds no retry or confirmation.

**SP-E07 — Defensive throw is effective.** `WD-DEFENSIVE-THROW` is selected by exactly two
effective variants (D7-08 V01/V02). The call is not forced; if unentered, the path is
`NOT EXERCISED`/`UNVERIFIED` and is not reported as executed coverage. If entered, it throws,
no retry, no false confirmation. `RETIRED_CLOSED` is permitted only with all owner closes
confirmed and independent normal completion; `RETIRED_UNRESOLVED` is required for an
unconfirmed owner and is also permitted when the coordinator retains unresolved custody after
the defensive throw even though owner closes confirm. Neither final `Deferred` outcome is
imposed.

**SP-E08 — C9 remains exact.** All four definition/receipt combinations publish under valid
native/currentness/lifecycle conditions. The thrown setup read remains held. The non-null
`LocalOriginalInstallationSetup`/company shape is preserved; no field fabrication or repair.

**SP-E09 — Record bytes and coordinates unchanged.** The overlay does not touch
`launch_record` or `coordinates`. Independent rebuild matches all 34 lengths/hashes and the
12+12 coordinate ordering/distinctness. No JSON/string-ID substitute is introduced.

**SP-E10 — Static evidence is not runtime evidence.** The layer label and non-claims prevent
controlled coordinator/record results from being reported as L2/L3/L4/L6 or owner
acceptance. All runtime variants are `NOT RUN`.

## 7. Original source trace (deltas only)

The v3 trace remains effective except where this errata replaces its oracle. The following
original sources remain mapped, with corrected cases:

| Source | Requirement | Corrected case |
| --- | --- | --- |
| `ARCH-4.1` | Reopen still-active master after local role/stop/retirement checks; no internet/cashier login | D1-01–D1-03, D2-01, D4-01, D7-01–D7-08 |
| `ARCH-18.1` | Restart ownership/recovery; respect intentional stop/retired role | D1-02/03, D7-01–D7-08, D8-01 |
| `ARCH-18.5` | Same-master recovery first; no automatic promotion; no endless restart loop | D1-02/03, D7-06 |
| `ARCH-18.7` | Retired old master cannot reclaim authority | D1-03.V05, D7-06.V02 |
| `ARCH-23` | Same-master restart; mobile reopen only still-active role; old master retired/isolated | D1-02/03, D7-06 |
| `DOMAIN-2.1`/`DOMAIN-8` | Canonical IDs and master lifecycle/recovery records | D3-01–D3-03, D4-02, D7-01–D7-08 |
| `TEST-PLAN-1/2/3/16` | Evidence states, no fake success, L1/L2/L5 separation, evidence format | All cases `NOT RUN`; layer label/non-claims |
| `ACCEPTANCE-REL-01/05/06/07`, `UX-04/06` | Offline continuity, interrupted handover, retired return, mobile reopen, no recurring wizard, unknown-response preservation | D1-01–D1-03, D2-01, D4-01, D7-01–D7-08, D8-01–D8-05 |
| `OWNER-MASTER-AUTHORITY` | Master authoritative; UI/cached grants never authority; controlled evidence separate | D2-03, C7-02; `P-1` |
| `TECH-GUIDE-11` | Test the implementation boundary claimed; mocks/simulator do not verify native | README §2; `SP-E10` |
| `ISSUE-72-C9` | “Allow reconnection after native validation.” | D4-03.V01–V04, D4-04; `SP-E08` |

## 8. Exclusions and non-claims

Unchanged from v3 and explicitly unverified here:

- real Room/SQLite/DAO/storage schema, fresh connection, transaction, fsync, WAL, migration,
  disk-full, crash or key truth (L2);
- real P2pKit, LAN discovery/admission, RPC, central Go/MongoDB/auth services (L3);
- installed application, full cashier/kitchen/admin workflow, screenshots or UI acceptance
  (L4);
- emulator/simulator/physical Android phone/tablet, iPhone/iPad, Windows/macOS runs, OS
  lifecycle, foreground service, screen-idle, force-stop, background suspension (L6);
- printers, scanners, drawers, payment terminals, fiscal/accounting adapters;
- intentional retirement (`intentional=true`), intentional-stop/administrator-stop behavior
  and generic cleanup redesign;
- new setup, authentication, login, LAN, native platform functionality, installation,
  acknowledgement, enrollment, key/credential generation or pending-write recovery;
- employee-policy/business-commit revocation, permissions, sessions, RACK/RPC business
  commands or later business revocation;
- native error strings/taxonomy beyond the two D1 problem tags; `isCurrent()` throw;
  nil/version/variant UUID policy beyond canonical shape;
- owner acceptance, product readiness, deployment, release, Actions/workflow execution.

A missing public hook for a forbidden effect is recorded as `REVIEW-IF-ABSENT` with the
actual port inventory; it is not replaced by an inert probe, widened constructor, production
setter or fabricated blocker.

## 9. Platform applicability

All product platform roles remain required. This controlled shared-coordinator layer is one
behavior specification; it executes no native role.

| Role | Required product scope | This layer | Native evidence |
| --- | --- | --- | --- |
| Android phone | Master and Client | Shared cases apply; `NOT RUN` | Separate native/device campaign |
| Android tablet | Master and Client | Shared cases apply; `NOT RUN` | Separate native/device campaign |
| iPhone | Master (active-app contract) and Client | Shared cases apply; `NOT RUN` | Separate physical-device campaign |
| iPad | Master (active-app contract) and Client | Shared cases apply; `NOT RUN` | Separate physical-device campaign |
| Windows | Master service and Client | Shared cases apply; `NOT RUN` | Separate packaged-service campaign |
| macOS | Master service and Client | Shared cases apply; `NOT RUN` | Separate packaged-service campaign |

No native persistence, SDK/service, installed-device, OS-lifecycle, P2P/LAN or owner result
is inferred. The original quality plan's L2 requirement for real Room/SQLite/DAO/runtime with
a fresh connection is not met; the accurate label is controlled L1/L5-scope policy/lifecycle
qualification. C9 does not authorize reconnect after a thrown setup read, invalid/unavailable
binding, non-operational Master, stale Client, changed hint or retirement.

## 10. Freeze and version policy

This directory is the frozen v3-errata-v1. The five v3 files are immutable and unchanged. Any
further change to a fixture, expectation, clause mapping or layer claim requires a new
independently derived version with its own rationale; earlier versions and execution records
are retained. Expected values are never fitted to implementation behavior. Every runtime case
and variant is **NOT RUN**; no PASS, independent review, native result, owner result or
product-readiness claim is made.
