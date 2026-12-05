# Requirement map — FOOD preview supplement v1

Source paths are repository-relative. Citations concern public behavior only;
hashes of the cited input files appear in `source-manifest.json`.

| Label | Source section / lines |
| --- | --- |
| FQ-README | `qa/pos/freezes/food-serving-quantity-v1/README.md`: FROZEN/NOT_RUN, one commercial line `2`, exact notes, original/fresh totals and preserved whole cases. |
| FQ-CASE | `qa/pos/freezes/food-serving-quantity-v1/cases.md`: Shared fixture/observations lines 8–22; FQ-V1-01 lines 69–98; FQ-V1-02 lines 100–115; FQ-V1-03 lines 117–137; FQ-V1-04 lines 139–159; unresolved B06/B07/B08. |
| FQ-FIX | `qa/pos/freezes/food-serving-quantity-v1/fixtures.json`: `ids`, `auth`, `initialOrder`, `input`, `pricing`, `recipe`, `stock`, `matrix` and `coverageClaim`. |
| OPER | `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md`: §2 lines 28–38 (identity/ownership); §3 lines 40–50 (activation/prices/snapshots); §10 lines 240–254 (tax/charges/preview); §11 lines 268–269 (FOOD/quantity UI). |
| POLICY | `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`: §1 lines 7–25 (current grants/scope); §2 lines 29–35 (sensitivity/cache revocation); §3 lines 37–47 (eligible contexts/priority/preserved quotes); §4 lines 51–57 (declared promotion/quantity eligibility); §8 lines 138–144 (price interpretation/UI/recovery). |
| BLUEPRINT | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`: §2.1 lines 32–46 (exactness/precision/default half-up at declared boundary); §4.3 lines 126–132 (context/inclusion/modifier/recipe); §5.4 lines 303–311 (safe errors); §6 lines 327–329 (projection/cursor/cache authority). |
| ACCEPT | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md`: OWN-02/03/07 lines 31/32/36; TAX-03/04/06/07 lines 119/120/122/123; CFG-05/06 lines 150/151; PRC-01 line 159; UX-05/06 lines 210/211. |
| QUALITY | `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md`: §3 lines 49–54 (layers); §4 lines 91–108 (network/native platforms); §5 lines 117–127 (scope/input/failure applicability); §6 lines 131–145 (exact independent arithmetic); Q-SEC-04/06/08 lines 190/192/194. |
| READ | `qa/pos/contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md`: lines 5–11 (typed current protected read, coherent cut, no mutation, cancellation/failure/context ownership). |
| RENEW | `qa/pos/contracts/LOCAL-SESSION-RENEWAL-IDENTITY-v1.md`: Existing API contract lines 11–22; Authority/verification limits lines 26–35. |
| OWNER | `qa/pos/requirements/OWNER-DIRECTIVE.md`: Test-design separation, frozen independent oracles, real production paths, unrun/central boundaries. |
| SCOPE | `supplement-scope.md`: §1 assigned preview boundary; §2 homogeneous-line tier scope; §3 unanswered policies. |

| Stable case | Frozen FQ relationship | Original scenario / engineering references | Mandatory outcome |
| --- | --- | --- | --- |
| FQP-V1-01 | Preview-only addition to FQ-V1-01; its save step remains untouched. | UX-05; POLICY §8; OPER §11; QUALITY L2/L3/L4. | `11000/22000/22000`, one candidate line `2`, exact notes; persisted `0`; no business effects. |
| FQP-V1-02 | Preview-only addition to FQ-V1-02. | TAX-03; PRC-01; CFG-05; Q-SEC-06. | Actual compatible activation gives `14000/28000/28000`; pending intent does not; stale reply not current authority. |
| FQP-V1-03 | Separate price-context fixture; neither FQ baseline is repriced. | PRC-01; POLICY §§3–4; BLUEPRINT §4.3. | Eligibility quantity `2`, line count `1`; exact tier `10000/20000/20000`; no cross-line scope. |
| FQP-V1-04 | Separate illustrative tax fixtures; FQ baseline tax stays `0`. | TAX-04; OPER §10; BLUEPRINT §2.1; QUALITY §6. | Declared inclusivity and exact net/tax/payable; conditional declared line-tax half-up `22805`. |
| FQP-V1-05 | Focused preview refusal companion; does not replace FQ-V1-03. | OWN-02/03/07; CFG-05/06; TAX-07; Q-SEC-04/06/08. | Current denied context discloses no protected source/note/confirmation; late reply gives no authority/effect. |
| FQP-V1-06 | Focused stale/source/input companion; FQ-V1-03 remains whole. | PRC-01; TAX-07; QUALITY §5; BLUEPRINT §§2.1/5.4. | Explicit safe refusal; no substitution, clipping, silent rebase, invented service support or business effect. |
| FQP-V1-07 | Read-only fault companion; no save/payment commit or recovery claim. | READ; QUALITY N3/N4/N5; Q-SEC-06. | No provisional/private result or false complete-empty/current-success; fresh authorized reread is effect-free. |
| FQP-V1-08 | Preservation companion to FQ-V1-02/04; no original recovery-step replacement. | OWN-02; TAX-03; UX-06; Q-SEC-04/08; RENEW. | Context-owned replies; no migration/autosubmit; protected original `22000` remains exact. |

Each mapping is focused coverage design, **not completion** of the cited original
scenario/gate, ten FQ whole cases, 141-scenario inventory or full restaurant rehearsal.
