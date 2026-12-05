# Pricing original workflow v1 — bounded harness wiring

Status: **WIRED; bounded methods executed successfully**. See the
[actual source-bound results](../../traceability/pricing-original-workflow-20261101/README.md). These are assertion slices, not complete LP case,
original-scenario, integrated-workflow or platform acceptance results. The frozen
18 portable and five native/device cases remain unchanged.

## Frozen expectations

Authoritative freeze: `qa/pos/freezes/local-pricing-original-workflow-v1/`.
Its README establishes FROZEN v1 on 1 November 2026. Retained draft labels in
cases/fixture metadata describe authoring history, not permission to redesign or
an execution result.

| File | SHA-256 |
| --- | --- |
| README.md | `60823ad2b207a31e744c46dd31d6864d81292c2e690cb2105aad5f716c5ce035` |
| cases.md | `60d1adcdcf3b6aa13add08b798683e55111d29591804500b4aff772d8d7b0505` |
| fixtures.json | `49a7150665eff31cfbd8b067aa2a819956f1083e938d4e07b9e4b7179fd4c23c` |

The catalog-store and database JVM resource copies are byte-identical to the
frozen fixture. Loading verifies its hash and NOT_RUN inventory; catalog-store
also verifies the complete 18+5 IDs. No expected results are generated from the
implementation.

## Selected slices

| Test method | Frozen mapping | What is actually wired |
| --- | --- | --- |
| `sameRuleVersionsAndUnsignedPolicyProposalConserveOriginalData` | LP-01/04/13; F-BASE/F-REVISION | Production price DTO serialization, stable rule/context identity across r5/r6, retained old DTO bytes, and unsigned policy proposal content/copy conservation. No original committed operation is constructed. |
| `concreteChannelTierAndNonBoundaryDateRowsSelectFrozenSources` | LP-05; F-CONTEXTS | Eleven default/enabled channel, integer-tier and strictly before/inside/after-date rows through the real selector and calculator, in both input orders, checking exact rule/revision/unit/payable. |
| `exactUnitPricesAndDecodedWeightPostTheFrozenAmounts` | LP-12; F-NUMERIC/F-WEIGHT-COST | Exact supported unit inputs, half-up posting, and already-decoded 0.250000 kg arithmetic at the two supplied prices. |
| `unsupportedPrecisionNonfiniteInputsAndPostedOverflowAreRefused` | LP-02/12; F-NUMERIC | Production UnitPrice/Quantity input validation and real calculator overflow refusal. No mutator is submitted. |
| `mixedInclusiveAndExclusiveTaxKeepFrozenNetTaxAndPayable` | LP-05/12; F-TAX | Production calculation of both inclusion modes, separate exact line net/tax/gross and total 200/28/228, without charges. |
| `fourConcreteManualDiscountRowsApplyBothFrozenCeilings` | LP-08; F-LIMITS | The four concrete 100-unit manual-discount rows through the real calculator: both-at-bound, both-over, amount-only-over and percentage-only-over. |
| `publicSequenceSerializationPreservesExactOrderAndSignedBoundaries` | LP-17; F-HISTORY-BOUNDS | Actual JournalSequence string serialization, exact 2^53 neighbors, signed64 maximum and safe increment/decode refusal. No history pagination is claimed. |
| `validDetachedPolicyWithoutNativeSourceIsHeldWithoutWritesAcrossReopen` | LP-02/07 missing-source control; LP-15 read/prepare conservation only | Actual file-backed Room/bundled SQLite durable writer, production TransactionView/source reader/handler, independently JCA-valid detached r5/r6 policy data, consumed null native observation, SOURCE_UNAVAILABLE admission restriction, unchanged SQLite total_changes, all selected row columns/bytes unchanged, close/reopen and another preparation. |

Binding details are deliberately narrow. Logical labels receive deterministic
synthetic IDs; `C-STD-5` and `C-STD-6` map to **one** stable C-STD rule/context.
Logical STANDARD maps to the production COUNTER query with a channel-null
fallback row. Declared precedence is represented by priority 0 for fallback,
1 for explicitly enabled channel rules and 2 for the tier/dated rows; the
expected source still comes from the freeze. At integer quantity scale 0,
the tier's declared 5–9 quantities are represented by [5,10). No date endpoint
or equal-priority rule-ID winner is asserted. Already eligible selector rows do
not establish wider product/category/variant eligibility or protected preview.

The Room check reuses the existing detached file-backed Room helper. Its baseline
is empty, with no native owner, registered employee or active 120/r5 state. Scope,
actor, operation, reference quantity 1 and non-boundary effective-from values are
constructor metadata, not provenance, grants or a deviation oracle. Disposable
JCA keys/signatures are created in memory only. Signature validity is asserted
independently; the pricing preparation does **not** invoke the supplied verifier
when the native observation is absent. The test never calls evaluate or protected
submission, so it proves preparation/no-write conservation, not a recorded
business refusal, rollback, successful activation or original-result recovery.

## Test selectors

- Module `:adapters:catalog-store`, JVM test task, selector
  `com.ukkera.pos.catalog.store.independent.pricingoriginalworkflowv1.PricingOriginalWorkflowV1PortableSlicesTest`
  — seven methods.
- Module `:core:database`, JVM test task, selector
  `com.ukkera.pos.database.independent.pricingoriginalworkflowv1.PricingOriginalWorkflowV1UnavailableRoomTest`
  — one method, two policy inputs, each prepared before and after reopen.

No build/test command was executed during wiring. Subsequent coordinated
compilation and execution passed; the linked traceability record identifies
the tested revision, actual results and limits. Whole cases remain NOT_RUN.

## Remaining required integration

- B-RELEASE is unbound: legitimate qualified native release/provisioning custody,
  exact completed publication membership, authenticated receipt and eventual
  complete activation are not supplied by a JCA signature or proposal DTO.
- Current employee/session/device/policy admission, authorized branch set/reset,
  equal-value branch-source distinction, actual revision supersession, isolated
  contexts/branches, wrong-source packages and atomic price/policy races remain
  unwired here. Real protected Apply and authenticated local RPC are unverified.
- LP-06 overlap classification/tie direction/endpoints remain their frozen
  B-PUBLIC/B-ORDER gaps. LP-08 omitted versus explicit no-ceiling setup, approvals,
  current permissions, promotions and stacking are not tested. No branch-price
  deviation formula is inferred; B-DEVIATION remains unresolved.
- Protected/paid originals, actual repricing/collection locks, sale/return/refund
  sentinel, durable original successful and conclusive refused outcomes,
  idempotency/mismatch, cancellations, commit faults, coherent recovery and later
  jobs require real production integration. DTO conservation is not that evidence.
- Actual current-price selection after decoded barcode validation or supplier
  cost changes is unverified. Raw barcode/peripheral/custody input stays unbound.
- LP-16/17 fixed authorized cut, retained H1–H5 membership, count/byte budgets,
  cursor expiry/revocation/retention and LP-18 original P2 scale/index/fairness
  checks are unwired; exact sequence serialization cannot substitute for them.
- Native/device LP-N01–N05 and all supported drivers/targets remain NOT RUN or
  UNBOUND as specified. Central authoring/publication/ingestion/recovery remain
  CENTRAL-DEFERRED pending separate owner authorization.
