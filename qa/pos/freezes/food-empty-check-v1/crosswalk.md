# Empty-check requirement crosswalk v1

Specification: **FROZEN v1**, subject to `freeze.json` validation.
Execution: **NOT_RUN**. Coverage is focused and additive; no original scenario,
engineering gate or full food-system completion is claimed.

| Source key | Exact source |
| --- | --- |
| EMPTY | `public-contract.md`, assigned incremental behavior contract v1 |
| OWNER | `qa/pos/requirements/OWNER-DIRECTIVE.md` |
| OPER | `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md` |
| BLUEPRINT | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` |
| POLICY | `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md` |
| ARCH | `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` |
| ACCEPT | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md` |
| QUALITY | `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md` |
| SFC-CASE | `qa/pos/freezes/shared-food-source-continuity-v1/cases.md` |
| SFC-FIX | `qa/pos/freezes/shared-food-source-continuity-v1/fixtures.json` |

## What the original requirements do and do not establish

| Classification | Evidence | Firm consequence or remaining boundary |
| --- | --- | --- |
| Original general order/draft requirement | OPER §5 lines 115–124; §11 lines 268–269; §12 line 320. BLUEPRINT §4.4 line 140 / §6 line 318. POLICY §8 lines 144–148. | Draft/order creation/edit/park and owner-scoped persistence/recovery are required generally. These sources do not say every newly opened menu must first commit an empty order, that an empty order must be created automatically, or which empty-creation UI action exists. |
| Original safe-checkpoint requirement | POLICY §8 line 148: “Persist drafts at safe local checkpoints.” BLUEPRINT §3 line 73 describes private drafts and pending operations; ARCH §18.5 line 524 preserves drafts/pending IDs on disconnection. | Safe draft persistence is required; whether the pre-item empty state is that checkpoint and whether it is a durable operational check rather than private working state is not specified by this statement alone. |
| Assigned frozen existing-state precondition | SFC-FIX MENU-A lines 262–270: exact order ID, revision `7`, owner/creator A, unpaid unlocked draft, no persisted lines, payable `0`, no collection lock. SFC-CASE SFC-01 lines 79–101 begins from that order. | The empty order is an existing frozen fixture required for those cases, not a prescribed creation journey or a demand to manufacture seven edits. Its original IDs/revision are preserved. |
| Chosen incremental workflow | EMPTY “Assigned contract” points 1–6. | Explicitly confirmed empty-check creation is now a firm requirement for this increment. It is a permissible refinement supporting menu-first work, not an additional assertion about what the original archive already mandated. |

## Stable assertion mapping

| Stable requirement ID | Source category and exact citation | Frozen observable assertion | Cases |
| --- | --- | --- | --- |
| EFD-R01 | **Chosen EMPTY point 1/4**; original POLICY §8 lines 140–142; ACCEPT UX-05 line 210; QUALITY Q-NAV-03 line 231 / Q-UX-04–05 lines 258–259. | Normal form opening/refresh has zero business submissions. Only a separately explicit confirmation can open the check. Keyboard/touch preserve identical authority/confirmation rules. Creation controls remain unbound. | EFD-01, EFD-02 |
| EFD-R02 | **Chosen EMPTY points 1–3**; original OPER §1 lines 13/15/19 / §2 lines 26–36 / §6 line 128; ARCH §3.1 lines 91–99; BLUEPRINT §4.4 line 140. | Authorized A's created check has current Master-determined A owner/creator and correct company/branch activity scope in this declared fixture. User-selected service and exact nonblank reference/optional seat note are retained. `COUNTER` as this choice and label-only behavior come from the chosen contract; originals separately support broader delivery workflows. | EFD-02, EFD-03, EFD-04 |
| EFD-R03 | **Chosen EMPTY point 3**; original OPER §5 lines 110–124 / §6.1 lines 134–138; SFC-FIX lines 225–270; QUALITY §2 lines 32–34. | The new durable check is unpaid/unlocked/unsent, with zero portions/quotes/payable/reservations/issues/tasks/collection/payments and zero drawer/stock effects. Existing synthetic stock/value/cash remains `20/4000 g/20`, `7000`, `100000`. This strong empty-creation oracle is chosen behavior, not universal price policy for every order/service. | EFD-01–06 |
| EFD-R04 | **Chosen EMPTY points 1–2**; original OPER §2 line 26 / §5 line 124 / §12 line 320; ARCH §7 lines 216–222 / §11 lines 284–290; POLICY §1 lines 21–25; ACCEPT OWN-03 line 32 / CFG-05 line 150 / TAX-07 line 123; QUALITY Q-SEC-04/Q-SEC-06 lines 190/192. | Current master authority, admitted session, enabled current permissions and trusted actor/scope govern creation, reads and first save. A stale grant/client hint, another principal or other branch/company cannot create/adopt/edit A's original. Denials have zero business effects and no protected-data leakage. | EFD-04, EFD-05, EFD-07 |
| EFD-R05 | **Chosen EMPTY point 1/3**; original QUALITY §5 line 118 / BLUEPRINT §5.4 lines 303–311. | Missing/empty/basic-whitespace-only reference cannot create a check; no silent default label or partial business creation. Unsupported service semantic input fails safely. A valid label's text, leading zeroes and surrounding spaces are not rewritten. Exact error wording and wire missing/null representation remain unbound. | EFD-03 |
| EFD-R06 | **Chosen EMPTY point 5**; original BLUEPRINT §2.1 line 32 / §§5.1–5.3 lines 272–297; OPER §5 line 124; ACCEPT REL-04 line 134 / OWN-11 line 40; QUALITY Q-RES-02 line 207. | One successful original creation/identical replay has exactly one original check. Same operation identity with changed semantic service/reference/note/actor cannot alter/adopt it. Different operation IDs are not inferred transport duplicates; an accidental independent duplicate needs explicit business resolution. | EFD-05, EFD-06 |
| EFD-R07 | **Chosen EMPTY points 3–5**; original BLUEPRINT §4.2 line 113 / §5.3 lines 291–297; ARCH §18.5 lines 524–528; POLICY §8 lines 144–148; ACCEPT REL-03/REL-04 lines 133–134 / UX-06 line 211; QUALITY §5 lines 122–125 / Q-RES-02/Q-RES-04 lines 207/209. | Precommit failure has no committed check/false success; committed lost-response/restart recovers the same durable empty result, actor, service labels and original operation body. Form opening/refresh does not resubmit. No automatic new business operation or actor substitution. Automatic exact-original retry outside that form boundary is not settled by this increment. | EFD-01, EFD-04, EFD-06 |
| EFD-R08 | **Chosen EMPTY point 6**; original OPER §3 lines 42–50; POLICY §3 lines 41–47; ACCEPT TAX-03 line 119 / PRC-01 line 159; assigned SFC-CASE lines 79–101 and 145–153 / SFC-FIX lines 309–359. | First menu save uses fresh current order/revision and authorized exact menu source. For the declared quantity-`2` fixture it adds one original-source line at `11000→22000` or fresh compatible `14000→28000`; save-only creates no ingredient/task/payment/cash effects. New creation is not forced to SFC revision `7`. | EFD-07 |
| EFD-R09 | Original OWNER lines 13–21; QUALITY §3 lines 49–54 / §4.2–4.3 lines 91–108 / §5 lines 116–125; SFC-CASE lines 42–70 and 272–288. | Production-path UI/service/durable integration and relevant fault/platform variants are necessary. Freeze independent inputs/assertions before execution; unbound/unrun/platform omissions are not passes. Central execution remains held. | All |

The firmness of this v1 comes from EMPTY's explicitly assigned increment plus
the original guards/recovery and SFC behavior. It is not agreement with an
implementation, an inferred API/storage design, or a claim that all seven
creation cases were independently mandated by the original archive.
