# E3-002 v3 errata v2 — Coverage and static verification

**Status:** frozen specification addendum; all runtime cases and variants **NOT RUN**.
This file is the traceability and static record for
`qa/pos/designs/foundation-existing-only-startup-v3-errata-v2/`. It does not contain an
execution result, a PASS, an independent review claim or an owner-acceptance claim.

**Base:** immutable v3 at `83dba361fc492de3f28c4c1334fde8a29ae73f91`, immutable v1 at
`3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b`. Effective model: v3 → v1 overlay → v2
overlay. Human corrections: `cases-errata-v2.md`. Machine inventory: `inventory-v2.json`.
Static resolver: `resolve.py`; actual output: `static-result.txt`.

**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state plus deterministic
L5-style failure/race scheduling under controlled public ports. Not L2 (no real
Room/SQLite/DAO/fresh connection), not L3 (no real P2pKit/LAN/central service), not L4
(no installed application), not L6 (no device/peripheral/owner run).

## 1. Inventory and exact counts

| Item | Count | Detail |
| --- | ---: | --- |
| Effective runtime cases | 41 | 40 v1 cases + new `E3V3-D8-06` |
| Effective runtime variants | 168 | 162 v1 variants + 6 new variants; all `NOT RUN` |
| D1 cases/variants | 3 / 37 | unchanged |
| D2 cases/variants | 4 / 7 | unchanged |
| D3 cases/variants | 3 / 29 | unchanged |
| D4 cases/variants | 5 / 17 | unchanged |
| D5 cases/variants | 5 / 5 | unchanged |
| D6 cases/variants | 4 / 13 | unchanged |
| D7 cases/variants | 8 / 23 | 8/21 v1 + 2 new D7-07 variants |
| D8 cases/variants | 6 / 26 | 5/22 v1 + 1 new D8-03 + new D8-06 3 |
| C7 cases/variants | 3 / 11 | unchanged |
| Launch-record vectors | 34 | 14 RUN, 1 STOP, 1 ABSENT, 1 READ_ERROR, 17 UNRESOLVED; unchanged |
| Canonical/foreign coordinates | 12 + 12 | canonical, distinct, ordered, disjoint; unchanged |
| One-position RUN records | 12 | each differs at exactly one D3 index; unchanged |
| One-position target mismatches | 12 + 1 | twelve target-side plus one stored-foreign-RUN direction; unchanged |
| One-position binding changes | 12 | each differs at exactly one D3 index; unchanged |
| Master modes | 9 | 1 `OPERATIONAL`; 8 non-operational; unchanged |
| C9 setup combinations | 4 | definition/receipt present or absent individually and together; all `PUBLISHED` |
| Pre-transfer target pending confirm | 2 | `E3V3-D7-07.V04`, `E3V3-D8-03.V01` |
| Pre-transfer target pending throw | 2 | `E3V3-D7-07.V05`, `E3V3-D8-03.V04` |
| Pre-transfer target immediate throw | 3 | `E3V3-D7-07.V02`, `E3V3-D8-03.V07`, `E3V3-D8-05.V02` |
| Post-transfer Master pending confirm | 4 | D8-03 V02 plus D7-06/D1-03 held-Master variants |
| Post-transfer Master pending false | 1 | `E3V3-D8-03.V05` |
| Post-transfer Master throw | 1 | `E3V3-D8-03.V09` |
| Post-transfer Master pending throw | 1 | `E3V3-D8-03.V10` |
| Master-Unresolved indeterminate | 8 | D2-04 V01/V02, D7-01 V03, D1-02 V06, D1-03 V02, D8-06 V01/V02/V03 |
| Target-only pre-transfer CLOSED | 5 | D7-07 V01/V03/V04, D8-03 V01, D8-05 V05 |
| Transferred target reference accounted | 84 | every `MASTER_NATIVE_TARGET_STALE` variant; not a close/native confirmation |
| Optional indeterminate target close | 2 | `E3V3-D8-06.V01` Unit, `E3V3-D8-06.V02` throw |
| Required stale target close | 0 | no variant requires a post-transfer target close |

Expected final classes across 168 variants:

| Class | Variants |
| --- | ---: |
| `MASTER_HELD` | 44 |
| `NO_ACQUISITION` | 28 |
| `RETIRED_CLOSED` | 24 |
| `RETIRED_UNRESOLVED` | 22 |
| `TARGET_HELD_MISMATCH` | 14 |
| `PUBLISHED` | 12 |
| `STALE_REJECTED` | 12 |
| `TARGET_FAILED` | 7 |
| `CLIENT_HELD` | 3 |
| `RETIRED_DEFENSE_CONDITIONAL` | 2 |
| **Total** | **168** |

Withdrawal-profile usage:

| Profile | Variants | Rule |
| --- | ---: | --- |
| `WD-CONDITIONAL` | 134 | zero or more defensive calls; actual token/exact published owner; no count/lower bound; no publication prerequisite |
| `WD-FORBIDDEN` | 28 | non-RUN `T-ENTRY` only; D1 proves no acquisition/token |
| `WD-THROW` | 4 | published unpublication throw; no retry/no CLOSED |
| `WD-DEFENSIVE-THROW` | 2 | D7-08; optional call not forced; unentered path `NOT EXERCISED`/`UNVERIFIED` |

Presentation usage:

| Profile | Variants | Required / recorded |
| --- | ---: | --- |
| `VIEW-RUN-PROTECTED` | 80 | `locked=true`, disconnected, no private/session/unlock/secret; `routeSelection` actual |
| `VIEW-INITIAL-NO-OWNER` | 28 | route selection, `locked=false`, disconnected, no private/session/unlock/secret |
| `VIEW-RETIRED` | 24 | disconnected, private cleared, no session/unlock/secret; `routeSelection`/`locked` actual |
| `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` | 18 | UI evidence only; navigation/lock/connection actual; no private; native close unconfirmed |
| `VIEW-RUN-PUBLISHED` | 12 | `locked=true`, connected after publish, no private/session/unlock/secret; `routeSelection` actual |
| `VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED` | 4 | UI evidence only; navigation/lock/connection actual; no private; native withdrawal unconfirmed |
| `VIEW-DEFENSE-CONDITIONAL` | 2 | privacy invariants only; all presentation/native facts actual |

Custody-class usage:

| Class | Variants | Meaning |
| --- | ---: | --- |
| `MASTER_NATIVE_TARGET_STALE` | 84 | `openMaster Opened(master)`; Master native owner, target reference `TRANSFERRED`/accounted |
| `TARGET_NATIVE_PRE_TRANSFER` | 41 | target native owner; `openMaster` not invoked or positively retained custody |
| `NO_NATIVE_OWNER` | 28 | non-RUN record; no native acquisition |
| `NO_TARGET` | 7 | target unresolved/throw/refused; no target handle |
| `TARGET_CUSTODY_INDETERMINATE` | 8 | `openMaster Unresolved/throw`; target reference `HELD_TRANSFER_UNKNOWN` |

Close-expectation usage:

| Profile | Variants |
| --- | ---: |
| `ALL_CONFIRMED` | 24 |
| `UNRESOLVED` | 22 |
| `NOT_REQUESTED` | 120 |
| `CONDITIONAL_ALL_CONFIRMED_OR_UNRESOLVED` | 2 |

All 41 cases and 168 variants are `NOT RUN`. No variant carries an execution result.

## 2. Complete effective inventory

`inventory-v2.json` is the complete machine-resolvable variant inventory. Its
`variant_columns` are: `variant_id`, `base_template`, `custody_class`,
`withdraw_profile`, `presentation_profile`, `close_expectation`, `expected_class`,
`status`, `disposition`, `changed`. Every row is `NOT RUN`.

| Case | Title | Disposition | Human | Variants |
| --- | --- | --- | --- | ---: |
| `E3V3-D1-01` | Launch-record disposition and INITIAL-NO-OWNER presentation | inherited | no | 20 |
| `E3V3-D1-02` | Repeated automatic entry after an outcome | inherited | no | 12 |
| `E3V3-D1-03` | Admitted-work, retained-owner and lifecycle entry refusal | inherited | no | 5 |
| `E3V3-D2-01` | Valid RUN permits an existing-only acquisition attempt | inherited | no | 1 |
| `E3V3-D2-02` | Native target failure has no creating fallback | inherited | no | 2 |
| `E3V3-D2-03` | RUN alone establishes no employee, device or policy authority | inherited | no | 2 |
| `E3V3-D2-04` | Master-open failure has no fallback | inherited | no | 2 |
| `E3V3-D3-01` | All twelve coordinates match and binding agrees | inherited | no | 1 |
| `E3V3-D3-02` | Twelve target mismatches plus a stored foreign RUN reaching acquisition | inherited | no | 13 |
| `E3V3-D3-03` | Binding disagreement or refusal stops further opening and publication | inherited | no | 15 |
| `E3V3-D4-01` | Operational Master receives the exact target context | inherited | no | 1 |
| `E3V3-D4-02` | All eight non-operational Master modes refuse automatic reconnection | inherited | no | 8 |
| `E3V3-D4-03` | All four nullable definition/receipt combinations permit reconnection under C9 | inherited | no | 4 |
| `E3V3-D4-04` | Throwing original setup read remains held without fallback | inherited | no | 1 |
| `E3V3-D4-06` | Native role and binding refusal is consumed as refusal | inherited | no | 3 |
| `E3V3-D5-01` | Exact Master, REOPEN_EXISTING action and exact Client publication | inherited | no | 1 |
| `E3V3-D5-02` | Null Client does not publish or trigger alternate enrollment | inherited | no | 1 |
| `E3V3-D5-03` | Throwing Client does not publish or trigger alternate enrollment | inherited | no | 1 |
| `E3V3-D5-04` | Stale Client does not publish or trigger alternate enrollment | inherited | no | 1 |
| `E3V3-D5-05` | Opaque publication owner is captured and correlated on withdrawal | inherited | no | 1 |
| `E3V3-D6-01` | Changed launch hint during a held Client call prevents publication | inherited | no | 3 |
| `E3V3-D6-02` | Master leaving OPERATIONAL during a held Client call prevents publication | inherited | no | 8 |
| `E3V3-D6-03` | Client invalidated during a held call prevents publication | inherited | no | 1 |
| `E3V3-D6-04` | Retirement requested during a held Client call prevents publication and captures the late Client | inherited | no | 1 |
| `E3V3-D7-01` | Failed startup retains custody accounting without inventing closure | replaced | yes | 8 |
| `E3V3-D7-02` | Retirement after unpublished failure closes every current resource owner | replaced | yes | 2 |
| `E3V3-D7-03` | Retirement after publication withdraws the matching owner and closes all current resource owners | replaced | yes | 1 |
| `E3V3-D7-04` | Master handle returning after retirement is captured without publication | replaced | yes | 1 |
| `E3V3-D7-05` | Client handle returning after retirement is captured without publication | replaced | yes | 1 |
| `E3V3-D7-06` | Retiring and closed lifecycle refuses ingress and replacement | replaced | yes | 3 |
| `E3V3-D7-07` | Retirement during held openTarget captures the late target without progression | replaced | yes | 5 |
| `E3V3-D7-08` | Defensive withdrawal throw on an unpublished acquired lifecycle | replaced | yes | 2 |
| `E3V3-D8-01` | Cancelling the UI waiter does not cancel independent cleanup | replaced | yes | 2 |
| `E3V3-D8-02` | Throwing unpublication retains unresolved custody without retry | replaced | yes | 2 |
| `E3V3-D8-03` | Pending, throwing and false close outcomes never become confirmation | replaced | yes | 10 |
| `E3V3-D8-04` | Repeated retirement after a close outcome does not duplicate cleanup | replaced | yes | 4 |
| `E3V3-D8-05` | Close order is production-chosen and order-independent | replaced | yes | 5 |
| `E3V3-D8-06` | Unresolved Master open leaves target custody held with transfer unknown | new | yes | 3 |
| `E3V3-C7-01` | Absent, STOP, read-error and unresolved records preserve INITIAL-NO-OWNER | inherited | no | 4 |
| `E3V3-C7-02` | Automatic RUN attempt maintains protected presentation | inherited | no | 5 |
| `E3V3-C7-03` | Cleared UI state is not proof of native withdrawal or close | inherited | no | 2 |

### 2.1 Affected variant map

| Variant | Disposition | Custody | Expected | Change |
| --- | --- | --- | --- | --- |
| `E3V3-D7-07.V01-LATE-TARGET-CONFIRM` | inherited | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_CLOSED` | human custody note |
| `E3V3-D7-07.V02-LATE-TARGET-CLOSE-THROW` | inherited | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_UNRESOLVED` | human custody note |
| `E3V3-D7-07.V03-LATE-TARGET-DRAIN-INGRESS` | inherited | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_CLOSED` | human custody note |
| `E3V3-D7-07.V04-LATE-TARGET-PENDING-CONFIRM` | new | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_CLOSED` | new pre-transfer target pending confirm |
| `E3V3-D7-07.V05-LATE-TARGET-PENDING-THROW` | new | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_UNRESOLVED` | new pre-transfer target pending throw |
| `E3V3-D8-03.V01-TARGET-PENDING-CONFIRM` | rebound | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_CLOSED` | former post-transfer stale-target pending confirm rebound pre-transfer |
| `E3V3-D8-03.V04-TARGET-PENDING-THROW` | rebound | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_UNRESOLVED` | former post-transfer stale-target pending throw rebound pre-transfer |
| `E3V3-D8-03.V07-TARGET-THROW-IMMEDIATE` | rebound | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_UNRESOLVED` | former post-transfer stale-target immediate throw rebound pre-transfer |
| `E3V3-D8-03.V10-MASTER-PENDING-THROW` | new | `MASTER_NATIVE_TARGET_STALE` | `RETIRED_UNRESOLVED` | new post-transfer Master pending throw |
| `E3V3-D8-05.V02-TARGET-THROW-ANY-ORDER` | rebound | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_UNRESOLVED` | former post-transfer stale-target throw rebound pre-transfer |
| `E3V3-D8-05.V05-TARGET-ONLY-ALL-CONFIRM` | replaced | `TARGET_NATIVE_PRE_TRANSFER` | `RETIRED_CLOSED` | base changed to pre-transfer target-only |
| `E3V3-D8-06.V01-TARGET-CLOSE-UNIT` | new | `TARGET_CUSTODY_INDETERMINATE` | `RETIRED_UNRESOLVED` | optional indeterminate target close Unit |
| `E3V3-D8-06.V02-TARGET-CLOSE-THROW` | new | `TARGET_CUSTODY_INDETERMINATE` | `RETIRED_UNRESOLVED` | optional indeterminate target close throw |
| `E3V3-D8-06.V03-TARGET-CLOSE-NOT-ENTERED` | new | `TARGET_CUSTODY_INDETERMINATE` | `RETIRED_UNRESOLVED` | required no-close core |

All other variant IDs are inherited; their effective machine profiles are in
`inventory-v2.json`. The v1/v3 record vectors, UUID values, byte lengths and hashes are
unchanged. Rebound variants retain their old IDs; their base-template change and custody
reclassification are explicit above and in `inventory-v2.json.crosswalk.rebound_variants`.

## 3. Clause trace

Legend: `ALL` means the common harness/global assertions H-01–H-14 and the named case
family. `RV-*` are review obligations, not runtime probes.

### K-1 — Custody roles, reference dispositions and native-close authority

| Clause | Requirement | Case/evidence |
| --- | --- | --- |
| K-1.1 | Target native owner before `openMaster`; target Unit native confirmation | D7-07 V01/V03/V04, D8-03 V01/V04/V07, D8-05 V02/V05; `G-TARGET-NATIVE` |
| K-1.2 | `openMaster` in flight is indeterminate; drain before close | D7-04, D6-04, D7-05, D7-07; `drain_semantics.transfer_in_flight` |
| K-1.3 | `Opened(master)` transfers; Master native, target `TRANSFERRED`; no target close obligation | D7-02/03/04/05/06/08, D8-01–D8-05; `G-MASTER-NATIVE`, `G-TRANSFER-ACCOUNTED` |
| K-1.4 | `Unresolved`/throw leaves target `HELD_TRANSFER_UNKNOWN`; no target-only CLOSED; no required close | D2-04, D7-01 V03, D8-06; `G-CUSTODY-INDETERMINATE` |
| K-1.5 | Client is independent current resource owner; Client Unit resource confirmation | D8-03 V03/V06/V08, D7-05, D6-04 |
| K-1.6 | No native owner/no target classes | D1-01–D1-03, D2-02/03/04, D4-06, D7-01 V01/V02 |
| K-1.7 | No custody inference from binding/coordinates/reason/UI/Unit/absent close | ALL; `custody_semantics.no_inference` |

### K-2 — Target-held-close checkpoints

| Clause | Requirement | Case/evidence |
| --- | --- | --- |
| K-2.1 | Target-held close valid only pre-transfer | D7-07 V01/V02/V04/V05, D8-03 V01/V04/V07, D8-05 V02/V05 |
| K-2.2 | Positive structural construction: openTarget held, retirement, no openMaster | D7-07 V01/V03/V04, D8-03 V01, D8-05 V05 |
| K-2.3 | Post-transfer target close is optional diagnostic, not a native checkpoint | D8-03 V02/V03/V05/V06/V08/V09/V10, D8-05 V01/V03/V04 |
| K-2.4 | Post-transfer Master pending/false/throw/true are native checkpoints | D8-03 V02/V05/V09/V10, D8-04 V02, D8-05 V03 |
| K-2.5 | No close order; serial/concurrent permitted | D8-01, D8-05; `close_semantics` |

### K-3 — `openMaster Unresolved` and target-only all-confirm

| Clause | Requirement | Case/evidence |
| --- | --- | --- |
| K-3.1 | `Unresolved` has no transfer-status field | D8-06, D2-04, D7-01 V03 |
| K-3.2 | Target reference `HELD_TRANSFER_UNKNOWN`; no target-only CLOSED; no required close | D8-06 V01/V02/V03 |
| K-3.3 | Positive target-only all-confirm only pre-transfer | D7-07 V01/V03/V04, D8-03 V01, D8-05 V05 |
| K-3.4 | Missing contract/owner decision recorded | README §2.3, D8-06; `RV-CUSTODY-02` |
| K-3.5 | Optional actual target close is handle-only; missing hook `NOT EXERCISED`/`UNVERIFIED` | D8-06 V01/V02; `OPTIONAL-INDETERMINATE-TARGET-CLOSE` |

### K-4 — First-close eligibility

| Clause | Requirement | Case/evidence |
| --- | --- | --- |
| K-4.1 | First eligible close excludes transferred target reference | D8-01; `close_semantics.first_close`, `eligible_owners` |
| K-4.2 | No owner/dispatch selection; serial/concurrent permitted | D8-01, D8-05 |
| K-4.3 | Optional transferred-reference close recorded but gates no other close | D8-01, D8-03 post-transfer variants |

### K-5 — Overall CLOSED, transfer accounting and optional target closes

| Clause | Requirement | Case/evidence |
| --- | --- | --- |
| K-5.1 | CLOSED = actual current resource owner closes + transfer accounting + normal Deferred | D7-02/03/04/05/06/07/08, D8-01/03/04/05 |
| K-5.2 | Transferred reference has no close obligation; optional Unit/throw/pending cannot prevent CLOSED | D8-03 post-transfer, D8-05 V01/V03/V04, D7-02–D7-06 |
| K-5.3 | Indeterminate custody prevents target-only CLOSED; no required close | D8-06 |
| K-5.4 | No false CLOSED/retry/replacement; after CLOSED no new cleanup | D8-02/03/04/05, D7-06 |
| K-5.5 | Deny/drain before close; denial calls recorded; no invented count/order | D7-06, D7-07, D6-04, D7-04/05; `drain_semantics` |

### D7/D8 deltas

| Clause | Delta | Effective case |
| --- | --- | --- |
| D7.1/D7.2 | Handles vs native owners; transferred reference accounted but not native authority or close obligation | D7-01–D7-08, D8-01–D8-06 |
| D7.3 | Failed startup does not imply returned owner closed; optional target close after Unresolved/transfer is not native confirmation | D7-01 V03, D2-04, D8-06 |
| D7.4 | Retirement denies ingress/drains then closes current owners; no replacement | D7-02–D7-08, D8-01–D8-06 |
| D7.5 | `G-STARTUP-DRAIN` before late handle close; openMaster in-flight transfer indeterminate | D7-04/05/07, D6-04, D8-06 |
| D7.6 | Current native/resource owner close required; transferred reference optional diagnostic | D7-02/03/04/05/06/08, D8-01–D8-05 |
| D7.7 | No CLOSED while current owner pending/unconfirmed/indeterminate | D8-02/03/04/05, D8-06 |
| D7.8 | No replacement while pending/unconfirmed/indeterminate | D7-06, D8-02/03/04/06 |
| D7.9/D7.10 | Late target/Master/Client captured/closed without publication; real controlled calls | D6-04, D7-04/05/07 |
| D7.11 | Failure allows HELD; retirement later closes actual current owners; no invented closure | D7-01, D7-02 |
| D8.1 | Waiter cancellation independent; first eligible close held; cleanup alive | D8-01 |
| D8.2 | All actual current owner closes confirm permits CLOSED only with native owner + transfer accounting + normal Deferred | D7-03/04/05/07/08, D8-01/05 |
| D8.3/D8.4 | Throw/false/pending never confirmation; no retry | D8-02/03/04, D8-06, D7-08 |
| D8.5 | Pending is checkpoint, not terminal | D8-01/03/04 |
| D8.6 | Master false never confirmation | D8-03 V05, D8-04 V02, D8-05 V03 |
| D8.7 | No invented confirmation | D8-02/03/04, D8-06, C7-03 |
| D8.8 | No uncertain descriptor retry | D8-02/03/04/06, D7-08 |
| D8.9 | No replacement | D7-06, D8-02/03/04/06 |
| D8.10 | No launch-hint mutation | ALL |
| D8.11 | No publish after unresolved cleanup | D8-02/03/04/06 |
| D8.12 | Repeat no duplicate close/acquisition; remaining first close allowed | D1-02/03, D7-06, D8-04/05 |
| D8.13 | Scope auto-startup owners, not generic cleanup | RV-D9-02, all D7/D8 |

### C1/C3/C5/C6/C7/C9 preservation

| Clause | Preservation |
| --- | --- |
| C1.1–C1.4 | Publication owner remains opaque; actual object captured; no equality/injection; withdrawal correlation unchanged |
| C3.1/C3.2 | `reopenRetainedMaster()` immediate return is not settlement; `requestRetirement(false)` Deferred observed independently |
| C3.3/C3.4 | `openTarget` Opened/Unresolved; thrown failures allowed; refusal not safe absence |
| C3.5 | `openMaster` Opened/Unresolved; custody rule only classifies the public result |
| C3.6/C3.7 | Binding and Client currentness remain observations; not custody/transfer oracles |
| C5.1/C5.2 | Target/Client close Unit, Master true; confirmation mapping qualified by custody role and transfer accounting |
| C5.3/C5.4 | Pending is a checkpoint, not a terminal value |
| C5.5/C5.6 | Release/join; no extra close retry or invented confirmation |
| C5.7 | Unconfirmed current ownership/publication prevents false CLOSED/replacement |
| C6.1/C6.2 | No close order; serial/concurrent; positive checkpoints and prefix/conditional orders |
| C6.3 | Rejection traces never require a forbidden publication event |
| C6.4 | Repeat after actual outcome checkpoint; no uncertain retry |
| C6.5 | Ingress refusal and actual denial methods recorded; no invented counts |
| C6.6 | Startup settlement, drain, ingress, close entry, close confirmation and retirement completion distinct |
| C7.1–C7.7 | Initial/RUN/retired/UI-cleared presentations preserved; no UNCONFIRMED enum; cleared UI not native proof |
| C9.1–C9.6 | All four nullable combinations publish; thrown read held; no authority shortcut; no relaxation of identity/binding/mode/currentness/hint/retirement gates |
| Inherited phrase mapping | “every/all/each/another acquired owner”, “all closes confirm”, “target and Master close”, “target close confirms” read actual current resource owners plus transfer accounting; no stale target close obligation |

## 4. Static verification register

These checks were run against the ten immutable base files, `overlay-v2.json`,
`inventory-v2.json` and `resolve.py`, not application code. Actual output is in
`static-result.txt`.

| ID | Check | Actual result |
| --- | --- | --- |
| `SV2-01` | Strict JSON parse, duplicate-key rejection | Base/overlay/inventory parsed; 0 duplicate keys |
| `SV2-02` | Base pins: five v3 + five v1 files, bytes and SHA-256 | 10/10 matched |
| `SV2-03` | v1 overlay operations and preconditions | 119 ops; all allowed; all preconditions matched |
| `SV2-04` | v2 overlay operations and preconditions | 172 ops; all allowed; all preconditions matched |
| `SV2-05` | v1 then v2 applied before scene resolution | Resolver order fixed; validator applies v1 then v2 |
| `SV2-06` | Unique IDs and complete reference resolution | 41 cases, 168 variants; all template/profile/event/gate/builder/expected references resolve |
| `SV2-07` | Record builder reconstruction, lengths, SHA-256 | 34/34 matched; 14 RUN, 1 STOP, 1 ABSENT, 1 READ_ERROR, 17 UNRESOLVED |
| `SV2-08` | Vector/coordinate immutability | `launch_record`, `coordinates`, `coordinate_order` unchanged |
| `SV2-09` | Canonical/distinct/ordered coordinates; one-position deltas | 12+12 canonical/distinct/disjoint; 12 RUN, 12 target, 12 binding one-position deltas each exactly one index |
| `SV2-10` | Counts and expected-class consistency | 41/168; class distribution as §1; 0 mismatches |
| `SV2-11` | Withdrawal-profile audit | `WD-CONDITIONAL` 134, `WD-FORBIDDEN` 28 (all non-RUN), `WD-THROW` 4, `WD-DEFENSIVE-THROW` 2; no retired profile reference |
| `SV2-12` | Presentation audit | RUN-protected `locked=true`/disconnected; RUN-published connected after publish; retired disconnected/private-cleared; no `routeSelection=false` absolute |
| `SV2-13` | C9 preservation | Four combinations `PUBLISHED`; thrown setup read `MASTER_HELD`; no nullable readiness predicate |
| `SV2-14` | Custody-class consistency | 35/35 templates classified; every variant's class matches its base; 168/168 rows match |
| `SV2-15` | Target/Master close authority | No `T-RETIRE-TARGET-ONLY` variant expects CLOSED; every post-transfer CLOSED has Master confirm and no target close obligation; every pre-transfer target-only CLOSED has target confirm and no Master close |
| `SV2-16` | Pre-transfer target pending/throw/confirm coverage | 2 pending confirm, 2 pending throw, 3 immediate throw; D7-07 and D8-03/D8-05 |
| `SV2-17` | Post-transfer Master pending/false/throw/confirm coverage | V02 pending confirm; V05 pending false; V09 throw; V10 pending throw; V01–V04 post-transfer |
| `SV2-18` | `openMaster Unresolved` coverage | D8-06 V01 optional Unit, V02 optional throw, V03 no-close core; all `RETIRED_UNRESOLVED`; no required target close |
| `SV2-19` | First-close eligibility | `close_semantics.first_close` excludes transferred target references; `eligible_owners` on both `CLOSE-FIRST-ENTERED-*` profiles |
| `SV2-20` | Inventory consistency | 41 cases, 168 variant rows; IDs/profiles/classes/counts match effective fixtures |
| `SV2-21` | Forbidden effects | Required no-creating/no-hint/no-second-acquisition/no-stale-publication/no-duplicate-close/no-uncertain-retry/no-replacement effects present |
| `SV2-22` | Runtime claims | All 41/168 `NOT RUN`; no PASS/execution identity/raw log/owner result |
| `SV2-23` | Content audit | No credentials, private paths, machine limits, raw logs or execution identities in committed addendum |
| `SV2-24` | Transfer accounting | 84 post-transfer references accounted as TRANSFERRED; 0 required stale target close; 2 optional indeterminate target close diagnostics |
| `SV2-25` | Optional-hook honesty | D8-06 V01/V02 marked optional; V03 no-close core; missing hook represented as `NOT EXERCISED`/`UNVERIFIED`, not PASS or policy failure |
| `SV2-26` | Inherited phrase mapping | `close_semantics.inherited_phrase_rule` maps every/all/each/another acquired-owner phrases to actual current resource owners and transfer accounting; no stale close obligation |

Commands (from repository root, local Python; no application build):

```
python3 -m json.tool qa/pos/designs/foundation-existing-only-startup-v3-errata-v2/overlay-v2.json >/dev/null
python3 -m json.tool qa/pos/designs/foundation-existing-only-startup-v3-errata-v2/inventory-v2.json >/dev/null
python3 qa/pos/designs/foundation-existing-only-startup-v3-errata-v2/resolve.py
```

Actual result: `cases=41 variants=168 templates=35`, vectors
`run/stop/absent/read/unresolved = 14/1/1/1/17`, `checks passed=1492`,
`ERRORS=0 WARNINGS=0`.

## 5. Static proofs

**SP2-01 — Native close authority follows the current owner, not an inert reference.**
The target is native owner only before transfer. `Opened(master)` makes the Master the
native owner and accounts the target reference as `TRANSFERRED`. `Unresolved`/throw leaves
it `HELD_TRANSFER_UNKNOWN`. No optional target Unit or opaque reason can fabricate a
native close.

**SP2-02 — Target-held checkpoints are pre-transfer only.** The only positive target-held
close construction uses `openTarget` held + retirement + zero `openMaster`. D7-07 V01/V02/
V04/V05, D8-03 V01/V04/V07 and D8-05 V02/V05 cover target confirm, pending confirm,
pending throw and immediate throw pre-transfer. The Master pending/false/throw/confirm
checkpoints are separately covered post-transfer.

**SP2-03 — `Unresolved` is not a transfer oracle.** D8-06 covers an optional target close
Unit, an optional target close throw and the required no-close core. All remain
`RETIRED_UNRESOLVED`. The positive target-only all-confirm construction is D7-07,
D8-03 V01 and D8-05 V05, not the `Unresolved` scene. A missing optional close hook is
`NOT EXERCISED`/`UNVERIFIED`, not a policy failure.

**SP2-04 — Overall CLOSED cannot be fabricated.** CLOSED requires all actual current
resource owner closes, the current native owner close, transfer accounting and independent
normal Deferred completion. A transferred target Unit is optional diagnostic only; a
transferred target throw/pending cannot prevent CLOSED once actual current owners confirm.
An indeterminate target prevents target-only CLOSED without requiring a target close.

**SP2-05 — Repeat and retry remain bounded.** Each exact current owner has at most one
close attempt and one confirmation. A repeat may admit a remaining first close of another
current owner; it cannot retry an uncertain descriptor or make an unconfirmed owner CLOSED.
Optional transferred/indeterminate target diagnostics are not retried or duplicated. After
confirmed CLOSED no new cleanup/acquisition/publication.

**SP2-06 — First-close independence is preserved.** The first-close hold excludes
transferred target references, gates no other close, and works for serial/concurrent
production. Waiter cancellation cancels only the waiter; the Deferred and cleanup remain
live.

**SP2-07 — Deny/drain ordering is preserved.** Retirement denies new ingress and drains
admitted startup work before closing current owners. `openMaster` in flight is not closed
as a target native owner. Actual denial calls are recorded without an invented count/order.

**SP2-08 — C9 and record compatibility are untouched.** All four nullable setup
combinations publish; thrown setup read remains held; the 34 launch-record vectors and 24
coordinate UUIDs are byte-for-byte unchanged.

**SP2-09 — Controlled evidence is not native evidence.** The layer label and non-claims
prevent controlled coordinator/record results from being reported as L2/L3/L4/L6 or owner
acceptance.

**SP2-10 — No separate post-transfer close obligation is manufactured.** No named original
requirement or public resource fact creates a target-owned resource after positive
transfer; the public `close` fact says only the new owner may close the native lifetime and
the stale handle is inert. The former target reference is accounted as `TRANSFERRED` to
the exact returned Master. The prior v2 stale-close requirement is withdrawn, not fitted to
implementation behavior.

## 6. Original source trace (deltas only)

| Source | Requirement | Corrected case |
| --- | --- | --- |
| `ARCH-4.1` | Reopen still-active master after local role/stop/retirement checks; no internet/cashier login | D1-01–D1-03, D2-01, D4-01, D7-01–D7-08, D8-01–D8-06 |
| `ARCH-18.1` | Restart ownership/recovery; exclusive database/runtime ownership; respect intentional stop/retired role; clean drain | D1-02/03, D7-01–D7-08, D8-01–D8-06 |
| `ARCH-18.5` | Same-master recovery first; resolve in-flight work; no automatic promotion; no endless restart loop | D1-02/03, D7-06, D8-06 |
| `ARCH-18.7` | Retired old master cannot reclaim authority | D1-03.V05, D7-06.V02 |
| `ARCH-23` | Same-master restart; mobile reopen only still-active role; old master retired/isolated | D1-02/03, D7-06, D8-06 |
| `DOMAIN-2.1`/`DOMAIN-8` | Canonical IDs and master lifecycle/recovery records, exclusive local database/runtime ownership (not a per-handle close obligation) | D3-01–D3-03, D4-02, D7-01–D7-08, D8-01–D8-06 |
| `TEST-PLAN-1/2/3/16` | Evidence states, no fake success, L1/L2/L5 separation, evidence format | All cases `NOT RUN`; layer label/non-claims |
| `ACCEPTANCE-REL-01/05/06/07`, `UX-04/06` | Offline continuity, interrupted handover, retired return, mobile reopen, no recurring wizard, unknown-response preservation | D1-01–D1-03, D2-01, D4-01, D7-01–D7-08, D8-01–D8-06 |
| `OWNER-MASTER-AUTHORITY` | Master authoritative; UI/cached grants never authority; controlled evidence separate | D2-03, C7-02; K-1 |
| `TECH-GUIDE-11` | Test the implementation boundary claimed; mocks/simulator do not verify native | README §5; SP2-09 |
| `ISSUE-72-C9` | “Allow reconnection after native validation.” | D4-03.V01–V04, D4-04; SP2-08 |
| `CONTRACT` | Public lifetime facts: target handle/custody, `denyNewCeremonies`/`denyDataUse`, close after transfer only by new owner, `openMaster` `Opened`/`Unresolved` without a transfer-status field | K-1–K-5, D8-06; SP2-01–SP2-03, SP2-10 |
| `CONTRACT`+`ARCH`+`DOMAIN` | No separate post-transfer target close obligation; former reference accounted as `TRANSFERRED` | K-1, K-5, SP2-10; D7/D8 ownership ledger |

## 7. Exclusions and non-claims

Unchanged from v3/v1 and explicitly unverified here:

- real Room/SQLite/DAO/storage schema, fresh connection, transaction, fsync, WAL,
  migration, disk-full, crash or key truth (L2);
- real P2pKit, LAN discovery/admission, RPC, central Go/MongoDB/auth services (L3);
- installed application, full cashier/kitchen/admin workflow, screenshots or UI
  acceptance (L4);
- emulator/simulator/physical Android phone/tablet, iPhone/iPad, Windows/macOS runs, OS
  lifecycle, foreground service, screen-idle, force-stop, background suspension (L6);
- printers, scanners, drawers, payment terminals, fiscal/accounting adapters;
- intentional retirement (`intentional=true`), intentional-stop/administrator-stop
  behavior and generic cleanup redesign;
- new setup, authentication, login, LAN, native platform functionality, installation,
  acknowledgement, enrollment, key/credential generation or pending-write recovery;
- employee-policy/business-commit revocation, permissions, sessions, RACK/RPC business
  commands or later business revocation;
- native error strings/taxonomy beyond the two D1 problem tags; `isCurrent()` throw;
  nil/version/variant UUID policy beyond canonical shape;
- owner acceptance, product readiness, deployment, release, Actions/workflow execution.

A missing public hook for a forbidden effect is recorded as `REVIEW-IF-ABSENT` with the
actual port inventory. It is not replaced by an inert probe, a widened constructor, a
production setter or a fabricated blocker. A missing optional target close after transfer
or indeterminate custody is `NOT EXERCISED`/`UNVERIFIED` for that diagnostic, not a policy
failure or a native PASS.

## 8. Platform applicability

All product platform roles remain required. This controlled shared-coordinator layer is
one behavior specification; it executes no native role.

| Role | Required product scope | This layer | Native evidence |
| --- | --- | --- | --- |
| Android phone | Master and Client | Shared cases apply; `NOT RUN` | Separate native/device campaign |
| Android tablet | Master and Client | Shared cases apply; `NOT RUN` | Separate native/device campaign |
| iPhone | Master (active-app contract) and Client | Shared cases apply; `NOT RUN` | Separate physical-device campaign |
| iPad | Master (active-app contract) and Client | Shared cases apply; `NOT RUN` | Separate physical-device campaign |
| Windows | Master service and Client | Shared cases apply; `NOT RUN` | Separate packaged-service campaign |
| macOS | Master service and Client | Shared cases apply; `NOT RUN` | Separate packaged-service campaign |

No native persistence, SDK/service, installed-device, OS-lifecycle, P2P/LAN or owner
result is inferred. The original quality plan's L2 requirement for real Room/SQLite/DAO/
runtime with a fresh connection is not met by this layer; the accurate label is controlled
L1/L5-scope policy/lifecycle qualification. C9 does not authorize reconnect after a thrown
setup read, invalid/unavailable binding, non-operational Master, stale Client, changed
hint or retirement.

## 9. Freeze and version policy

This directory is the frozen v3-errata-v2. The five v3 files and the five v1 files are
immutable and unchanged. Any further change to a fixture, expectation, clause mapping or
layer claim requires a new independently derived version with its own rationale; earlier
versions and execution records are retained. Expected values are never fitted to
implementation behavior. Every runtime case and variant is **NOT RUN**; no PASS,
independent review, native result, owner result or product-readiness claim is made.
