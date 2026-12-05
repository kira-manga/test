# Opening inventory and carrying valuation — independent design v1

Status: **DESIGNED / NOT RUN / AWAITING LEAD SEAL**. This is a finite requirements-derived packet, not executable evidence or an acceptance verdict. The lead must freeze/version all files before an executor binds or runs cases. Preserve v1; a requirements clarification changes expectations only in a separately designed version with rationale.

Designer: `/root/opening_stock_test_design`, a fresh requirements-only designer. Implementer: deliberately not consulted or assigned in this packet. Executor: to be assigned and recorded separately by the lead. The designer is neither implementer nor executor. No application source, implementation explanation or implementation-derived expected result informed these cases.

The packet has 22 stable case IDs, `OI-001`–`OI-022`. It covers original UX-01/UX-02 plus the applicable opening, stock, valuation, role, setup, training and recovery slices. OI-004 is a complete **local business workflow**: counted opening → first sale → genuine receiving/invoice → another sale → actual supplier payment → counted close. OI-008 and OI-019 assert complete local resume and training/go-live boundaries respectively, subject to the explicit provisioning prerequisite. Other cases are bounded integration, failure or security slices; their success cannot be reported as a complete scenario, procurement suite, activity rehearsal, 141-scenario verification or local readiness.

## Files and interpretation

- `fixtures.json`: synthetic logical input fields, stable identity scheme and independently derived numeric states. They are not guessed application columns, internal types or wire routes. Map explicit input fields through the application's supported import mappings/screens and production command contract; preserve values and assertions.
- `cases.md`: fixtures, exact actions/oracles, sources, layers, platform/failure requirements and decision dependencies for each stable ID.
- `source-manifest.json`: exact read paths, original hashes, attribution and instruction-enforced isolation attestation.

No current public contract was assigned. Candidate names in the original blueprint are requirements vocabulary, not assertions that a particular endpoint exists. A missing production surface is a blocker to the relevant test; a reducer, demo screen, mocked repository or hand-written ledger insert cannot replace it.

## Sources

All source paths below are relative to `qa/pos/requirements/original/`; their exact absolute read paths and hashes are in the manifest.

| Alias | Original file and anchors used |
| --- | --- |
| A | `POS_ACCEPTANCE_SCENARIOS.md`: Cash, shifts and custody; Sellable stock, receiving and counts; Pricing, tax, reports and company separation; Runtime, synchronization and recovery; Company permissions, report scope and approvals; Product capabilities, identity and production; Purchasing, receiving and supplier settlement; Setup, daily interface and training; Completion evidence |
| C | `POS_COMPANY_POLICIES_AND_CATALOG.md` §§1–2 (grants/limits/report scope), §6 (catalog/identity/import), §7 steps 1–8 (resumable counted openings, obligations, training/live), §8 (safe checkpoints/recovery/RTL) |
| O | `POS_OPERATIONAL_SPECIFICATION.md` §2 (branch account/actor), §§4.1–4.3 (counted cash/custody/close), §5 (stable operations/atomic effects), §11 (opening balances, ledger cuts, moving weighted average), §12 (guarded production boundaries) |
| B | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§2.1–2.3 (exact scalars/identity/uniqueness), §§4.1–4.3 (setup/import, pending actor, catalog), §4.5 (quantity/custody/carrying pools), §§5.2–5.4 (atomic operations/recovery/rejection), §6 (authorized reads), §§7–8 (durable outboxes/coherent recovery), §10 (compatible non-destructive migration) |
| P | `POS_PURCHASING_AND_RECEIVING_DESIGN.md` §§1–4 (actual custody versus invoices/payment), §7 (weighted average and immutable costs), §9 (guarded command/recovery discipline) |
| Q | `POS_TEST_AND_QUALITY_PLAN.md` §§2–7, §§9–12, §14: L2–L6, F-SETUP, N1–N7, Q-DB-01–06/08–10, Q-SEC-01–09, Q-RES-01–04/08–10/12–14, Q-NAV-03–07/10, Q-DI-02, Q-UX-01–06; central-only Q-BE obligations remain held |
| D | `POS_OPEN_DECISIONS_REVIEW.md` §§1–3 and §4 T01–T04/T06/T09/T11–T13: settled resumable setup, opening quantities/value/cash, platform facts and durable identities |
| OWNER | `qa/pos/requirements/OWNER-DIRECTIVE.md`: directives 1–4, local scope, mandatory separation/production integration/fault and platform evidence |

## Common observable assertions

Every case inherits these assertions. Rejected operations may create a safe rejection result/audit; they must not create the rejected business effects.

1. Read committed stock movements, carrying pools, supplier opening/obligation records, cash custody, operation results, audit and durable outboxes through a fresh production connection or independently authorized ledger projection. Compare with UI reports. A successful return value alone is insufficient.
2. Stock/money assertions are exact decimals or integer EGP minor units, with no floating-point tolerance. Do not sum quantities of incompatible units. Owned unavailable inventory is distinct from available quantity; reservations change availability, not physical quantity/value.
3. Opening source facts are identifiable as openings. Opening inventory is not a fabricated goods receipt, invoice, purchase expense, sale, revenue or customer collection. Migrated supplier debt is not a fabricated new purchase. Float is one actual custody source, not a customer receipt or second pay-in.
4. Mutations require current branch-local actor/session, admitted device, active master, grants, relevant revisions and approvals. No generic CRUD/bulk/delete/related-ID route can bypass the protected operation. Rejection leaves stock/value/cash/debt/sales unchanged.
5. Same operation ID and semantic actor/payload recover the original outcome and resulting IDs; same ID with changed payload/actor cannot create a new effect. Transport IDs, reconnection and supported authority change do not replace the stable operation/source ID. Result recovery is itself permission-scoped.
6. A locally committed opening/receipt has its result, immutable actor/audit, ledger facts, journal and pending destinations together. Central/standby absence does not gate commit. Pending delivery status stays truthful; do not fabricate an acknowledgement or delete an unacknowledged fact.

An unposted/rejected/unknown command does not reverse physical facts. Counted goods, a supplied float and an actual arrival remain physical evidence for authorized resume/reconciliation. Distinguish zero committed ledger effect from unrecorded custody; never imply that money/goods disappeared or permit a falsely completed setup.

## Finite environments and variants

Case suffixes identify independent resets: `<case>-<listed variant>-<platform lane>`. Reuse the stable fixture operation IDs only after the same fixture is reset; do not depend on time/random retries for expected outcomes. Store exact run IDs, candidate revision/artifact/schema/configuration hashes, fixture hash, platform/driver/OS/device, role/topology, fault schedule, observed values and evidence separately after sealing.

| Label | Required execution boundary |
| --- | --- |
| DB | L2: actual production Room/SQLite schema, driver, transaction/result/outbox/auth paths on Windows, macOS, Android, iPhone and iPad targets; fresh committed reads. JVM/in-memory evidence does not qualify native drivers. |
| LOCAL | L3-local: protected one-device adapter plus actual admitted client/master RPC, actual local authentication and current policy; no central-direct writer or mocked transport. Fixed peer lanes: Windows→Android, Android→iPhone, iPhone→iPad, iPad→macOS, macOS→Windows (master→client). |
| APP | L4: installed CMP application workflow on each of the five required platforms; run each as one-device master and in its listed peer lane. OI-014/016/018/020 need their critical fault/role/lifecycle variants on every master platform. |
| PHYS | L6: named physical Android, iPhone and iPad for hosting, manual lock/background/termination; physical Windows/macOS installations. Simulator success is supplemental. Real scanner/scale/drawer adapters need the actual selected hardware, separately recorded. |
| OFF | N2 baseline: central/WAN absent, no standby, healthy master/LAN; repeat ordinary positive local workflows with N1 and an already prepared optional local standby. No new central service is permitted. |
| RETRY | N4: exactly one dropped request, one dropped response after commit, duplicate simultaneous delivery of the same operation, changed-payload delivery, then reconnect/recover using the original ID. OI-009/014 specify the exact target commands/cuts. |
| RACE | N4 with a reproducible barrier before the conflicting authoritative transition; finite participants/actions in the case. Record one allowed serial history and conserved totals; never sleep until green. |
| FAIL | N5: exact pre-commit/post-commit cuts in OI-014, process restart, low-space/I/O failure. Real power/device shutdown is a separate PHYS variant; process kill is not power-loss evidence. |
| POLICY | N7: production activation of a valid synthetic policy package; pending WAN intent and activated local policy are different. No central authoring/registration is implied. |

The original candidate-wide core login → stock check → sale → same-branch return → drawer close matrix across all **25 ordered platform pairs** remains required by Q §4.3. This opening packet contributes its opening/first-sale assertions to that broader lead-owned workflow; it does not replace the return suite or qualify that matrix on its own. Any required platform/fault/hardware variant not run remains unverified.

## Provisioning and central holds

Use a clearly labelled synthetic local qualification fixture containing already-provisioned company/branch/catalog/policy identities, branch users and admitted devices. Exercise real production local services/storage/authentication. Do not introduce a production default administrator or pretend that the fixture proves real registration. Positive ordinary opening/receipt/valuation cases remain runnable from this provisioned fixture even when CSV mapping or intentional correction policy is unresolved.

| Hold ID | Scope and disposition |
| --- | --- |
| H-CENTRAL-01 | Initial real company/branch registration, online CMP company administration and company-wide catalog publication/uniqueness: **HELD, NOT A PASS**. Local staged import validation/resume, applied catalog use, preallocated namespace restrictions and branch grants remain required. |
| H-CENTRAL-02 | Actual live central ingestion, company consolidated reports, remote alert delivery, cross-branch duplicate reconciliation and training rejection at the real central receiver: **HELD, NOT A PASS**. Local outbox identity/durability, environment exclusion and truthful pending/freshness displays remain required. |
| H-CENTRAL-03 | Obtaining/authenticating a new supported central recovery package: **HELD, NOT A PASS**. Supported consistent local backup/optional standby restore, authorization, tail disclosure and stable outcome recovery remain local obligations. |

No fake central service, remote push, publication, deployment, migration or dependency work is part of this design. Exact fiscal regime/credentials, minimum OS/device models and peripheral protocols are external qualification blockers, not central-only excuses to skip local stock/cash/role behavior.

## Explicit requirement questions

These are retained ambiguities, not changes to settled rules. Each affected case identifies the dependency. Ordinary positive cases and universal invariants stay specified.

| ID | Question / affected expectation |
| --- | --- |
| B01 | Which supported CSV template/mappings and bounded import transaction units exist? Original requirements demand dry-run errors, explicit mappings and stable rows but do not define columns or whole-batch versus explicitly reported per-row/chunk commit. Specify before binding format/truncated-chunk variants; never accept hidden partial effects. |
| B02 | How does a deliberate new import update an existing SKU or correct a posted opening? Retry with the same source cannot duplicate; intentional changed semantics require a new operation and controlled identity-preserving/append-only workflow. The approved update/correction UX and source lineage need clarification. |
| B03 | How are counted zero stock, explicit zero/free opening cost, omitted valuation and total-value versus unit-cost entry represented? Do not invent a blanket ban on free goods or zero counts, derive cost from selling price, or silently round unsupported precision. Positive exact valued openings are unaffected. |
| B04 | What migration metadata/aging and advance/credit types are required for supplier openings? The positive identified EGP 750 debt fixture is explicit; arbitrary migrated credit/advance rules are not inferred. |
| B05 | Does setup stage float before initial custody/session opening, or open it immediately? Additional count records can be valid. After the first session, total actual source custody is EGP 1,000 and session opening is EGP 1,000; never an additional receipt/pay-in. |
| B06 | If full go-live requires real initial registration/fiscal capability not present in the local qualification fixture, identify the exact requirement and block that transition. Do not waive it or block independently provisioned local opening/receiving/restart tests. |
| B07 | Which local backup/standby restore capability and supported schema path is available for qualification? Determine the actual mechanism before binding OI-020; missing restore evidence is unverified, not a pass. No invented legacy migration history. |
| B08 | Record actual OS/device/peripheral/fiscal environment and bounded payload limit. Unknown hardware limits and signatures block affected PHYS/overflow-boundary/launch claims only; fixed invalid inputs and local semantic invariants stay required. |
| B09 | Which explicit draft discard/suspend/cancel actions are supported? Safe checkpoints and pending outcome recovery are required; the originals do not prescribe button labels, disposal of every unsubmitted draft, or whole-import rollback. Resolve exact disposition variants without weakening committed/pending conservation. |

## Traceability boundaries

| Original anchors | Cases / scope |
| --- | --- |
| UX-01 | OI-001/008–014/018/020: local import identity, saved checkpoints, retries/cancel/restart/restore; real central publication remains H-CENTRAL-01 |
| UX-02 | OI-002–007/009–017/020–022: genuine opening quantities/value/cash/debt and durable money/stock separation |
| UX-03–07 | OI-013/016/018/019: applicable training, navigation, attribution, role and offline/lifecycle slices; not the complete kitchen/payment suites |
| STK-01/02/04/05/06/07; CAT-01–05/08/09 | OI-001/002/005–007/010–012/021/022: specified opening/identity/conversion/availability/count slices |
| CASH-01/02/06; TAX-07/09; CFG-02–06/08 | OI-003/004/010/015–018: actual opening custody, role/scope/cost report protection and reconciliation slices |
| PUR-01/06/13/16 | OI-004/005/009/012/014/020: ordinary receiving/valuation and atomic recovery slices; not the complete procurement acceptance register |
| REL-01–04/07–10; Q-gates cited in cases | OI-008–020/022: applicable local outage, retry, storage, lifecycle, migration/restore and security slices; central catch-up portions remain H-CENTRAL-02/03 |

Seal and execution records must distinguish a complete local workflow from a partial slice, a held central obligation, an external blocker and an unrun platform. There is no completion or owner-acceptance claim in this packet.
