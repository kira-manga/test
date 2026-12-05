# Frozen cases — food-original-quotation-membership-v1

Aliases M/W/A/C/R/D are defined in [README.md](README.md). `OS §n` denotes the
original operational specification sections incorporated by those requirements.
FQM-001–007 are **NOT_RUN**, layer: actual same-module structural store boundary,
without persistence, RPC or source/native authority. FQM-008 is **UNBOUND** at
actual complete-current-history integration. Platform results remain unverified.

## Fixed inputs and independent expectations

Incorporate unchanged `U(n)`, `q(unit,scaled,scale)`, Q, D, the literal 1533-byte S,
`[C28,F5,C27]`, A/B and their references from
[routing values v2](../food-routing-preparation-values-v2/cases.md#fixed-fixture-q-and-independently-calculated-expectations).
Q1 is Q. Q2 differs only in portionId `U(104)` and quotationId
`7ba5465b-442c-1fa6-4d0c-fbcaa6e3a726`. Both retain publication `U(5)`, quantity
`q(13,150,2)`, immutable modifier order `[U(11),U(10)]`, and both separate
ingredient components with exact required quantities `450` and `300` at scale 3.
Independently, `150/400=3/8`, `1200×3/8=450`, `800×3/8=300`.

A0 is the directly specified Q1/A candidate from
[correspondence v1](../food-original-routing-correspondence-v1/cases.md#incorporated-fixed-inputs-and-notation).
A2 differs from A0 only in portionId `U(104)` and snapshot ID
`63c10a5e-46ee-46d3-61d3-18a2c1c9ccf9`. All original Q2 facts, ordered routes and
exact sources `[C28,F5,C27,RA21,SA23,SA22]` are specified directly, without using a
projection/checker as the oracle. Identity SHA-256 inputs are the W prefix plus
`recipe-quotation/U(104)/U(5)` and `recipe-snapshot/U(104)/U(5)/U(21)` respectively,
with each U expanded to its full UUID. Take 32 digest hex digits and group
8-4-4-4-12 without changing bits. Q1/A0 IDs were independently rechecked too.

Fixed scope is `BranchScope(U(1),U(2),U(3))`; order ID `U(100)`; batch ID `U(101)`;
original Add operation `U(102)`; later binding operation `U(103)`. All envelopes
use this scope. Selection `Si` has its own portionId (`U(4)` or `U(104)`), itemId
`U(7)`, recipeId `U(6)`, expectedRecipeRevision `"11"`, choiceId `U(8)`, raw
modifierIds `[U(10),U(11)]`, quantity `q(13,150,2)`, itemNote `No added salt`,
lineId `U(4)`, seatNote `Seat 7`. Thus the shared commercial line is anchored by
its member `U(4)`; comparison to quotation modifiers is by set.

Preparation P0(i) has own portionId, revision `"0"`, NOT_SENT,
NOT_HANDED_OVER, empty tasks, and null reservationId/issueId/issueRevision/
sentAt/cancellationReasonId/cancellationRequestedAt/servedAt; pickedUpAt is omitted.
P1(i) differs only in revision `"1"`. Envelope/body fixtures:

| Name | Exact envelope and body facts |
| --- | --- |
| Qi | `sales.food.recipe-quotation`, id Qi.quotationId, revision `"1"`, operation `U(102)`; RECIPE_QUOTATION(orderId `U(100)`, priceBatchId `U(101)`, quotation Qi) |
| QPi | `sales.food.portion`, own portion ID, revision `"1"`, operation `U(102)`; QUOTED_PORTION(orderId `U(100)`, selection Si, priceBatchId `U(101)`, quotationId Qi.quotationId, preparation P0(i)) |
| RPi | `sales.food.portion`, own portion ID, revision `"2"`, operation `U(103)`; PORTION(orderId `U(100)`, selection Si, priceBatchId `U(101)`, recipe A0/A2, preparation P1(i)); optional originalIssue/financialCollectionId/normalizedIssue omitted |
| O | `sales.food.order`, id `U(100)`, revision `"2"`, operation `U(103)`; ORDER(creatorId `U(111)`, ownerId `U(112)`, RESTAURANT, service DINE_IN/reference `Membership fixture`/seatNote `Seat 7`, portionIds `[U(4),U(104)]`, batchIds `[U(101)]`, originalQuotedTotal Money(EGP,33000), handoff null); collection/close/delivery defaults omitted |
| B | `sales.food.price-batch`, id `U(101)`, revision `"1"`, operation `U(102)`; PRICE_BATCH(orderId `U(100)`, quote T, sources `[PS1,PS2]`) |

`Qi` in the table names the sidecar envelope; its `quotation` is the value Q1/Q2.
QP uses explicit `sales.food.portion/quotation-v1`; RP uses the existing
`sales.food.portion/stock-v2`. Order and batch use their stock-v2 schemas; sidecar
uses `sales.food.recipe-quotation/v1`. Apply W/A default ordering and encoding.
These synthetic stored envelopes do not claim an actual transition or writer.

For each PSi, fix constructor fields in M's declared order: scope above, lineId
`U(4)`, own portionId, skuId `U(9)`, companyPublicationId `U(108)`,
companyPriceRuleId `U(109)`, companyPriceRevision `"5"`, companyPriceDigest
`b3db074c3128d10d016d2277d5bf14a0a682b0e1e71cd4b316a5ada5e29b80da`,
companyUnitPrice/effectiveUnitPrice both `UnitPrice.parse(EGP,"110.00")`, followed
by all four policy fields and both override fields absent. The digest is SHA-256
of exact UTF-8 `{"value":"membership-price-110"}` without a newline and supplies
no pricing authenticity.

Construct one valid PricingSnapshot from independently chosen PricingRequest:
snapshotId `U(101)`, revision `"0"`, EGP, two ordered ResolvedPriceLines with
lineId `U(4)`, own portionId, priceRevision `"5"`, quantity `q(13,150,2)`,
UnitPrice(EGP,`110.00`), tax-exclusive inclusion, zero-rate TaxSnapshot(policyId
`U(110)`, revision `"1"`, categoryCode `FOOD`, exact rate `0`), and no discount
limits. Use the public constructor enum for the specified tax-exclusive behavior.
Request defaults are LINEAR_PROTECTED_V2, NONE promotion resolution and
OPERATIONAL_COMPONENT_ALLOCATION, with empty charges/adjustments. Capture T once
as its original canonical StoredPricingSnapshotCodec encoding, before membership
calls. The factory is fixture construction, never the amount oracle.

Independent amounts: each exact original/current item net is EGP `165.00`, each
posted payable is Money(EGP,16500); exact before-discount/payable totals are EGP
`330.00`, posted beforeDiscountPayable/payable are Money(EGP,33000), with zero tax
and no charges/discounts. `11000×150/100=16500`; twice this is `33000`. Money uses
minor units; UnitPrice uses exact decimal major units. Retain every generated
snapshot field/component and T literally; do not rebuild expected quote bytes.

For every refusal below: propagate failure, return neither null nor a partial
batch, and retain every input body/identity/byte. Exception type/text is not an
oracle. If lawful public construction refuses a declared malformed shape, record
constructor refusal separately; membership coverage for that variant remains
UNBOUND until bound without bypassing construction. Never weaken the refusal.

## FQM-001 — all quoted, mixed and all routed; strict wrapper

**NOT_RUN.** Sources: M Exact structural batch/construction; W identity;
A durable representation; OS §§3,5–6,12. With O/B and sidecars `[Q1,Q2]`, call
`foodOriginalQuotationBatch` separately using `[QP1,QP2]`, `[QP1,RP2]` and
`[RP1,RP2]`. Each returns the original decoded snapshot whose canonical encoding
is exactly T, exact ordered immutable quotations `[Q1.quotation,Q2.quotation]`
and exact ordered sources `[PS1,PS2]`, including all fields and fixed amounts.
Call `foodQuotationBatch` with the same variants: only `[QP1,QP2]` succeeds;
both mixed/all-routed variants refuse. Actual QP/RP bodies remain their own types.
General-helper all-routed variants with O.collection=`U(117)`, and separately
that collection plus O.closedByOperationId=`U(120)`/no handoff, also succeed
structurally with unchanged results. Later routed operation `U(103)` differs
lawfully from original Add `U(102)`; no success supplies payment/native authority.

## FQM-002 — any quoted member forbids financial lock, handoff or close

**NOT_RUN.** Sources: M quoted order state; A admission/later ingress;
OS §§3,5–6. Independently use both all-quoted and mixed inputs from FQM-001,
changing only O: (a) financialCollectionId `U(117)`; (b) handoff
`(id U(118),from U(112),to U(113),offeredAt 2026-10-31T12:00:00Z)`; (c) collection
`U(117)` plus closedByOperationId `U(120)`, no handoff. Each public boundary
refuses. Variant c satisfies the order's closed-implies-collection shape; refusal
must not be attributed to an invalid closed order alone.

## FQM-003 — complete ordered membership, scope and commercial anchor

**NOT_RUN.** Sources: M Exact structural batch/selection grouping; A membership;
OS §§3,5–6,12. Start with mixed FQM-001; each row is an independent refusal:

| Relation changed | Exact variant |
| --- | --- |
| Order membership | O.batchIds `[U(121)]`; separately O.portionIds `[U(4),U(122)]` |
| Scope | Replace only organization/company/branch by `U(90)`, separately on each of O, B, Q1, QP1 and RP2 |
| Missing/duplicate/extra portions | `[QP1]`; `[QP1,QP1]`; `[QP1,RP2,QP1]` |
| Missing/duplicate/extra sidecars | `[Q1]`; `[Q1,Q1]`; `[Q1,Q2,Q1]` |
| Reordering | Reverse portions alone; sidecars alone; both together while B retains its original ordered lines/sources |
| Substitution | Replace RP2/Q2 by RX/QX below, retaining original B and O |
| Unanchored shared line | Set both selections, both resolved price-line lineIds and both PSi.lineIds to `U(120)`; recapture that variant's canonical B before the call; neither member has portionId `U(120)` |

QX is Q1's quotation with portionId `U(90)` and independently hashed quotationId
`f4a07131-cd8c-83d2-d257-e1502b7b75e6`. AX is A0 with that portion and snapshot
ID `50e6acd1-5cd2-487f-c7e0-a6d09f729d99`. Construct QX/RX by the same envelope,
selection and preparation rules with own portion `U(90)` and shared line `U(4)`.
All other original facts remain Q1's. The substitution cannot replace B's U(104)
member even when RX and QX agree with one another.

## FQM-004 — original operations, generations and sidecar links

**NOT_RUN.** Sources: M explicit QP/RP/sidecar relations; W storage;
A wire/ownership; OS §§3,5–6,12. Start with mixed FQM-001. Independent refusals:

- Q1 storage revision `"2"`; Q1.operationId `U(121)`; B.operationId `U(121)`;
  QP1.operationId `U(121)` with preparation still revision zero.
- QP1.quotationId set to Q2's ID; Q1 envelope ID `U(90)` with quotation unchanged.
- Set orderId to `U(121)` separately in QP1, RP2, Q1 and B; set priceBatchId to
  `U(122)` separately in QP1, RP2 and Q1.
- RP2 uses P0(2) and storage revision `"1"`, retaining its routed body/A2;
  RP2 storage revision `"3"` with P1(2); QP1 storage revision `"2"` with P0(1).
- B storage revision `"2"`; separately reconstruct a valid B snapshot with
  snapshot revision `"1"` while batch envelope remains generation one.

No wrong link is repaired, rekeyed or accepted as a null/unavailable batch.

## FQM-005 — selection grouping and exact price/provenance agreement

**NOT_RUN.** Sources: M selected facts/price provenance; W selection;
A economic retention; OS §§3,6.1,6.3,12. Start with mixed FQM-001. For each
independent QP1 selection delta, refuse: itemId `U(90)`, recipeId `U(90)`,
expectedRecipeRevision `"12"`, choiceId `U(90)`, modifiers `[U(11)]` or
`[U(11),U(90)]`, quantity `q(13,200,2)`, lineId `U(104)`. Separately change only
S2.itemNote to `No added salt!` or S2.seatNote to `Seat 8`; shared-line grouping
refuses. Modifier-order difference in the unchanged baseline remains accepted.

Independent provenance refusals: reverse `[PS1,PS2]`; omit PS2; duplicate PS1;
change only PS1.scope.branchId to `U(90)`, PS1.portionId to `U(104)`, PS1.lineId
to `U(104)`, PS1.skuId to `U(90)`, or PS1.companyPriceRevision to `"6"`;
change both PS1 company/effective UnitPrice to `111.00`, retaining lawful absent
policy/override fields. Each disagrees with the unchanged original price line.

Separately reconstruct a valid canonical B changing only its first resolved
line quantity to `q(13,200,2)` (independent line 22000, batch 38500 minor units),
priceRevision to `"6"`, or UnitPrice to `111.00` (line 16650, batch 33150 minor
units). Keep selections/sidecars/provenance fixed; each refuses. Altering only
source publication/digest identity is not an authenticity test at this layer.

## FQM-006 — routed members retain complete original facts

**NOT_RUN.** Sources: M complete routed correspondence; C Pure checked
correspondence; R projection; W shape; OS §§3,5–6,10,12. Start with all-routed
FQM-001. Set only RP1.recipe to A0, B0 and A1 exactly as specified in
[FORC-001](../food-original-routing-correspondence-v1/cases.md#forc-001--lawful-extensions-preserve-every-candidate-fact).
Each succeeds and retains T, both sidecars and original price provenance.
The lawful appended-reference order and changed route/warehouse are preserved.

Then apply every separate candidate delta from unchanged FORC-002, FORC-003,
FORC-004 and FORC-005 to RP1.recipe while keeping its original Q1 sidecar,
selection and B fixed. Every variant refuses under the common outcome. This
covers all original scalars/revisions, ordered modifiers, every ordered component/
quantity/representation, literal description and S bytes, every original source
prefix field/order, derived identity and exact route/version-extension shape.
No candidate is generated by the checker, normalized, merged or repriced to pass.
Constructor refusal remains separate from membership execution.

## FQM-007 — every outcome leaves input values and bytes unchanged

**NOT_RUN.** Sources: M no mutation/no current reads; C no input modification;
W/A literal encoding; OS §§3,6.3,12. Immediately before every FQM-001–006 call,
capture each actual envelope's identity, kind/body, revision/operation/scope,
complete selection/preparation and canonical bytes, plus T, S and every ordered
quotation/provenance/source/route list. Immediately after success or refusal,
assert exact equality to that call's captured inputs. Caller arrays keep their
membership/order; QP stays quoted and RP stays routed. No in-place synthesis,
input reorder, deduplication or regeneration occurs. Successful results also
satisfy the complete ordered-retention assertions of FQM-001. The boundary
performs no current-source/pricing/RPC reads and no writes or execution grant;
this value check is not observation of a native durable effect census.

## FQM-008 — complete current-history and native census remain separate

**UNBOUND.** Sources: M Complete current-history census/verification limits;
A original ownership/later ingress; C mandatory literal-original verification;
D integration and recovery gates; OS §§3,5–6,12. Execute only with genuine
production current FOOD rows and actual original writer/source/native proofs.
Mandatory variants: all-quoted, mixed and all-routed sidecar-backed batches must
have exactly one correct sidecar per original member; all provided sidecars link
exactly once across every batch. Missing one, orphan, duplicate-use, wrong
order/batch or partial-sidecar coverage refuses without repair or side effects.
A legacy all-routed batch with zero sidecars uses its separate existing checks;
adding a single sidecar cannot excuse incomplete coverage of its other members.
Incomplete stock/financial/task memberships or writer census still refuse even
when the structural join passes.

Exact authentic row/cut fixtures, canonical producer/source provenance, native
before/after writes/results/resources, complete stock/financial/task memberships,
writer census and fault/retry/restart/backup variants are not supplied here.
Therefore neither success nor failure execution is bound, and no dummy signature,
synthetic resource set or fake native verifier may make this case pass. Both actual
catalog adapters, local Master authority, persistence/RPC and supported platform/
network/failure variants require separate evidence. Current loaders/Add/cancellation
stay all-quoted until their own coherent mixed integration exists; no activation,
Send, collection, kitchen or SendReserved change is authorized by this freeze.
