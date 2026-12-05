# Frozen cases — food-price-batch-origin-v1

Requirement aliases are defined in [README.md](README.md). These cases do not
specify a classifier algorithm. They specify the observable relations, accepted
profile results and refusals required by L.

FBO-001–009 are **NOT_RUN**, layer: actual same-module
`foodPriceBatchProducerProfile(priceBatch, legacyProducer, normalizedProducer)`
structural boundary. Their logical inputs below are frozen; actual constructor
binding is unverified. FBO-010–014 are **UNBOUND** at their stated layers. No
platform, network, durability or native execution has been performed.

## Fixed identities, selections and retained economics

Every alias below is the exact canonical lowercase UUID literal shown. These
fixtures are independent synthetic immutable business values, not native records
or original-operation observations.

| Alias | Exact UUID |
| --- | --- |
| ORG | `a3100000-0000-0000-0000-000000000001` |
| COMPANY | `a3100000-0000-0000-0000-000000000002` |
| BRANCH | `a3100000-0000-0000-0000-000000000003` |
| P1 / shared commercial LINE | `a3100000-0000-0000-0000-000000000004` |
| RECIPE | `a3100000-0000-0000-0000-000000000006` |
| ITEM | `a3100000-0000-0000-0000-000000000007` |
| CHOICE | `a3100000-0000-0000-0000-000000000008` |
| PRICING_SKU | `a3100000-0000-0000-0000-000000000009` |
| MOD1 | `a3100000-0000-0000-0000-000000000010` |
| MOD2 | `a3100000-0000-0000-0000-000000000011` |
| SERVING_UNIT | `a3100000-0000-0000-0000-000000000013` |
| ADD_ORDER | `a3100000-0000-0000-0000-000000000100` |
| ADD_OP / ADD_BATCH | `a3100000-0000-0000-0000-000000000102` |
| LATER_OP | `a3100000-0000-0000-0000-000000000103` |
| P2 | `a3100000-0000-0000-0000-000000000104` |
| CREATE_OP / CREATE_BATCH / CREATE_ORDER | `a3100000-0000-0000-0000-000000000105` |
| PRICE_PUBLICATION | `a3100000-0000-0000-0000-000000000108` |
| PRICE_RULE | `a3100000-0000-0000-0000-000000000109` |
| TAX_POLICY | `a3100000-0000-0000-0000-000000000110` |
| OTHER_ID | `a3100000-0000-0000-0000-000000000121` |
| OTHER_PORTION | `a3100000-0000-0000-0000-000000000122` |
| EXTRA_PORTION | `a3100000-0000-0000-0000-000000000123` |
| OTHER_ORG | `a3100000-0000-0000-0000-000000000124` |
| OTHER_COMPANY | `a3100000-0000-0000-0000-000000000125` |
| OTHER_BRANCH | `a3100000-0000-0000-0000-000000000126` |
| OTHER_UNIT | `a3100000-0000-0000-0000-000000000127` |

`SCOPE` is exactly `(organizationId ORG, companyId COMPANY, branchId BRANCH)`.
`QTY` is the exact ordered quantity object
`{"unitId":"a3100000-0000-0000-0000-000000000013","scaled":"150","scale":2}`.
It represents 1.50 servings. Revisions below are canonical decimal strings.

`S1` and `S2` are ordered raw selections. Their field order is W's public
`LocalFoodPortionSelectionV1` order. Every field is fixed:

| Field | S1 | S2 |
| --- | --- | --- |
| portionId | P1 | P2 |
| itemId | ITEM | ITEM |
| recipeId | RECIPE | RECIPE |
| expectedRecipeRevision | `"11"` | `"11"` |
| choiceId | CHOICE | CHOICE |
| modifierIds | `[MOD1,MOD2]` | `[MOD1,MOD2]` |
| quantity | QTY | QTY |
| itemNote | `No added salt` | `No added salt` |
| lineId | LINE | LINE |
| seatNote | `Seat 7` | `Seat 7` |

The preparation IDs are distinct. P1 anchors the shared commercial line. Both
members have matching selected item/recipe/choice/modifiers/notes. `SX` is S2
with only portionId changed to EXTRA_PORTION; it retains LINE and QTY.

`B_ADD` is an immutable FOOD envelope with SCOPE, kind
`sales.food.price-batch`, stock-v2 schema `sales.food.price-batch/stock-v2`,
id ADD_BATCH, revision `"1"`, operationId ADD_OP and a PRICE_BATCH body:
orderId ADD_ORDER, quote T_ADD, sources `[PS1,PS2]`. The batch ID and original
operation ID are the same literal UUID, not two inferred identities.

T_ADD is one retained canonical pricing snapshot, constructed before any
classifier invocation from these independently chosen M inputs:

- snapshotId ADD_BATCH; revision `"0"`; currency EGP.
- Two ordered resolved price lines: `(lineId LINE, portionId P1)` then
  `(lineId LINE, portionId P2)`. Each has priceRevision `"5"`, quantity QTY,
  UnitPrice(EGP, exact major-unit amount `110.00`), tax-exclusive inclusion,
  TaxSnapshot(TAX_POLICY, revision `"1"`, categoryCode `FOOD`, exact rate `0`)
  and no discount limits.
- Public request defaults: `LINEAR_PROTECTED_V2`, promotion resolution `NONE`,
  `OPERATIONAL_COMPONENT_ALLOCATION`, empty charges/adjustments and no discount
  limits. Preserve every resulting snapshot field and its original encoding;
  the public pricing factory is fixture construction, not an amount oracle.

For each PSi, M's ordered `LocalSalesPriceSourceV2` facts are SCOPE, lineId LINE,
own portionId P1/P2, skuId PRICING_SKU, companyPublicationId PRICE_PUBLICATION,
companyPriceRuleId PRICE_RULE, companyPriceRevision `"5"`, companyPriceDigest
`b3db074c3128d10d016d2277d5bf14a0a682b0e1e71cd4b316a5ada5e29b80da`, companyUnitPrice
and effectiveUnitPrice both EGP `110.00`, all four policy fields absent and both
override fields absent. The permitted membership freeze specifies that digest
for exact UTF-8 `{"value":"membership-price-110"}` with no trailing newline.
It is a synthetic pricing value; it is not the producer request digest and
authenticates no actual source.

Independent arithmetic: `11000 × 150 / 100 = 16500` minor EGP per member.
Each exact original/current item net and payable is EGP `165.00`; each posted
payable is Money(EGP,16500). Exact before-discount/payable totals are EGP `330.00`;
posted beforeDiscountPayable/payable totals are Money(EGP,33000). Tax, charges
and discounts are zero. At a later unit price of EGP `140.00`, the same quantities
would total 42000 minor EGP, but that later price is not an input to classification
and cannot replace T_ADD or its 33000-minor original total.

`B_CREATE` changes only B_ADD.id and operationId to CREATE_OP, snapshotId to
CREATE_BATCH and body.orderId to CREATE_ORDER; its retained encoding is T_CREATE.
All selections, ordered price sources and amounts are unchanged. Choosing the
same UUID for this synthetic created order and operation adds no new general
Create-identity rule.

## Observable original-producer facts and binding limits

The two producer arguments are distinct optional original-producer slots. Null
means no explicit producer supplied. A non-null slot supplies an original
producer with these observable facts: its scope, original operation identity,
command family/version, explicit producing profile, exact produced order identity
and complete ordered selection membership. No current portion, quotation ID,
preparation revision, current SQL absence or permission is a classifier argument.

The labels below name public semantic profiles, not invented serialized records
or command discriminators. For normalized producers the command is exactly
`sales.food.stock` v2. Complete legacy command frames, normalized profile framing,
canonical request bytes and producer digest field names are not supplied in the
permitted public documents; FBO-010 is UNBOUND for those facts.

| Fixture | Slot and explicit profile | Scope / operation / produced order / ordered selections |
| --- | --- | --- |
| L_CREATE | legacy; old FOOD Create | SCOPE / CREATE_OP / CREATE_ORDER / `[S1,S2]` |
| L_ADD | legacy; old FOOD Add | SCOPE / ADD_OP / ADD_ORDER / `[S1,S2]` |
| N_PREP_CREATE | normalized; streamed Preparation(Create) | SCOPE / CREATE_OP / CREATE_ORDER / `[S1,S2]` |
| N_PREP_ADD | normalized; streamed Preparation(Add) | SCOPE / ADD_OP / ADD_ORDER / `[S1,S2]` |
| N_ACTIVITY_ADD | normalized; streamed ActivityProtectedAdd | SCOPE / ADD_OP / ADD_ORDER / `[S1,S2]` |
| N_QUOTED_ADD | normalized; streamed ActivityProtectedQuotedAdd | SCOPE / ADD_OP / ADD_ORDER / `[S1,S2]` |

For N_QUOTED_ADD, A's form3 admission name is
`ACTIVITY_PROTECTED_QUOTED_ADD`. The existing concrete Add request has ADD_ORDER
and the ordered selections above. Its expected order/catalog revisions and all
other mandatory canonical frame fields must be bound only from a further public
construction specification; no successful raw request is claimed here.

Each case uses independent copies. Do not modify a producer's bytes/digest to
repair a mismatch during the call. A later binding must preserve the frozen facts.
If lawful public construction refuses a negative input before the classifier is
called, record **CONSTRUCTOR_REFUSAL** separately; that classifier variant remains
unbound. Exception class/text is not contractual.

## Common result and preservation assertions

For every successful structural call, the complete result is the exact stated
profile constant. It supplies no native certificate, current/original source
proof, permission or successful outer loader result.

For every refused structural call, propagate failure and return no usable
classification, null fallback, repaired producer or partial batch. Record all
actual input fields, membership order, identities and retained canonical pricing
bytes immediately before and after each call; they must be identical. No original
request rekey, producer substitution, repricing, in-place deduplication or sorting
is permitted. Current source/pricing/RPC reads and business writes are outside
this value boundary. This is not a durable native stock/money effect census.

## FBO-001 — explicit legacy Create and Add remain routed origins

**NOT_RUN.** Sources: L Immutable batch origin; M immutable batch construction;
A Compatibility and admission; OS §§3, 5–6, 12. Call separately:

| priceBatch / legacyProducer / normalizedProducer | Exact result |
| --- | --- |
| `B_CREATE / L_CREATE / null` | `ROUTED_CREATE_OR_ADD` |
| `B_ADD / L_ADD / null` | `ROUTED_CREATE_OR_ADD` |

No sidecar or current-row absence is needed or established by either structural
result. Apply the common preservation assertions.

## FBO-002 — streamed non-quotation Create/Add origins remain routed

**NOT_RUN.** Sources: L Immutable batch origin; A Compatibility and admission;
OS §§3, 5–6, 12. Call separately:

| priceBatch / legacyProducer / normalizedProducer | Exact result |
| --- | --- |
| `B_CREATE / null / N_PREP_CREATE` | `ROUTED_CREATE_OR_ADD` |
| `B_ADD / null / N_PREP_ADD` | `ROUTED_CREATE_OR_ADD` |
| `B_ADD / null / N_ACTIVITY_ADD` | `ROUTED_CREATE_OR_ADD` |

These profiles cannot acquire quotation-sidecar custody through this return.
Apply the common preservation assertions.

## FBO-003 — quoted Add origin survives every later preparation state

**NOT_RUN.** Sources: L Immutable batch origin/current closure; M Exact
structural batch; A Later physical ingress; OS §§3, 5–6, 12. Invoke
`B_ADD / null / N_QUOTED_ADD`; return exactly `QUOTED_ADD`.

The frozen result remains `QUOTED_ADD` when discussing the original batch as
all quoted, mixed or all routed, including later routed preparation revision
`"1"`, storage revision `"2"` and operation LATER_OP. These current states are
context, not extra classifier inputs or fabricated stored portion evidence.
Classification must come from the explicit original profile, not a derived
quotation ID or the later operation. Authentic all-routed sidecar retention is
separately UNBOUND in FBO-011–013. Apply the common preservation assertions.

## FBO-004 — exactly one explicit original producer

**NOT_RUN.** Sources: L Immutable batch origin; A Original ownership and reads;
OS §§3, 5–6, 12. Use B_ADD. Every independent row refuses:

| legacyProducer / normalizedProducer | Violation |
| --- | --- |
| `null / null` | Missing original producer |
| `L_ADD / N_PREP_ADD` | Two supplied producers, even though their scope, operation, order and selections agree |
| `L_ADD / N_ACTIVITY_ADD` | Duplicate equivalent producing Add represented through two original slots |
| `L_ADD / N_QUOTED_ADD` | Contradictory routed/quotation original profiles |
| `L_ADD / N_PREP_ADD with operation OTHER_ID` | Two contradictory original identities |

An unobserved original row, reported current-row absence, a quotation-derived ID
or any preparation revision cannot fill either null slot. Multiple literal rows
inside an actual source census are not expressible as extra arguments here;
their duplicate-observation closure remains UNBOUND in FBO-012–013. Apply the
common preservation assertions.

## FBO-005 — wrong, absent or unknown profile/command is not an origin

**NOT_RUN.** Sources: L explicit/unknown original profiles; A normalized v2
admission and no silent downgrade; W canonical value constraints; OS §§5–6, 12.
Start each row from `B_ADD / null / N_QUOTED_ADD` unless stated otherwise.
Each independent row refuses:

| Changed observable fact | Exact negative input |
| --- | --- |
| No explicit original profile | Profile absent rather than ActivityProtectedQuotedAdd |
| Unknown profile | Unrecognized label `UNKNOWN_ORIGINAL_PROFILE_V1` |
| Known non-producing operation | Explicit normalized Send profile; separately explicit BeginCollection profile |
| Wrong normalized command | Command identifier `sales.food.stock.unknown-origin-v1` instead of `sales.food.stock` |
| Wrong declared normalized version | Version `1`; separately version `99`, instead of v2 |
| Wrong legacy profile family | `B_ADD / legacy slot with ActivityProtectedQuotedAdd profile / null` |

Unknown labels/versions need not be accepted by a public constructor. A decoder
or constructor refusal is recorded separately from classifier execution. No
route-less legacy fallback or quotation custody follows. Raw discriminator
contradictions remain FBO-010, not an invented producer frame here.

## FBO-006 — exact scope, operation/batch identity, order and generation

**NOT_RUN.** Sources: L original producer agreement; M Exact structural batch
and PRICE_BATCH construction; W canonical IDs/revisions; OS §§3, 5–6, 12. Start
each variant from `B_ADD / null / N_QUOTED_ADD`. Every independent variant refuses:

- Change only B_ADD.scope.organizationId to OTHER_ORG, companyId to
  OTHER_COMPANY or branchId to OTHER_BRANCH; three separate calls. Repeat the
  same three separate changes only on the producer's scope.
- Change B_ADD.id and its retained snapshotId together to OTHER_ID, but keep
  B_ADD.operationId and producer operation ADD_OP. Batch and producing
  operation identity now contradict one another despite a coherent snapshot ID.
- Change only B_ADD.operationId to OTHER_ID. Separately change only the
  producer's original operation to OTHER_ID.
- Change only B_ADD.body.orderId to OTHER_ID. Separately change only the
  producer's exact produced order to OTHER_ID.
- Retain B_ADD.id but change only its snapshotId to OTHER_ID.
- Change only batch storage revision to `"2"`. Separately retain generation
  one but set the retained snapshot revision to `"1"` instead of `"0"`.

No identity is inferred from current data or repaired. Constructor refusal remains
separate for malformed envelope/snapshot relations. Apply the common assertions.

## FBO-007 — complete portion and commercial-line membership

**NOT_RUN.** Sources: L complete ordered membership; M membership/grouping
construction; A durable representation; OS §§3, 5–6, 12. Start each variant from
`B_ADD / null / N_QUOTED_ADD`. Every independent variant refuses:

| Changed membership | Exact variant |
| --- | --- |
| Missing producer member | Producer selections `[S1]` |
| Duplicate producer member | Producer selections `[S1,S1]` |
| Extra producer member | Producer selections `[S1,S2,SX]` |
| Substituted portion | Only S2.portionId becomes OTHER_PORTION; retained batch still names P2 |
| Different commercial line | Only S2.lineId becomes P2; retained batch's second line remains LINE |
| Missing retained member | Reconstruct a valid one-line retained batch with only P1/PS1 and total 16500 minor EGP; producer still has `[S1,S2]` |
| Extra retained member | Reconstruct a valid three-line retained batch with P1, P2, EXTRA_PORTION and matching ordered sources, each LINE/QTY/EGP110.00; total 49500 minor EGP; producer still has `[S1,S2]` |

For retained-batch variants, capture the new canonical quote before invoking the
classifier. Exact independent totals are `16500` and `3 × 16500 = 49500`; this
reconstruction is a new test input, never repair during classification. Every
malformed producer membership retains its original negative facts for the call.
Public construction refusal is separate. Apply the common assertions.

## FBO-008 — immutable order and quantity agreement

**NOT_RUN.** Sources: L complete ordered portion/commercial-line/quantity
membership; M ordered snapshot/provenance retention; W quantity encoding;
OS §§3, 5–6, 12. Start each independent variant from
`B_ADD / null / N_QUOTED_ADD`. Each of the following refuses:

- Producer selections are `[S2,S1]` while retained lines and sources stay
  `[P1,P2]` / `[PS1,PS2]`.
- Reconstruct the retained snapshot lines and sources in `[P2,P1]` /
  `[PS2,PS1]` order while producer selections stay `[S1,S2]`; total stays 33000.
- Change only S1.quantity.scaled to `"151"` at scale 2 and SERVING_UNIT
  (1.51 instead of 1.50 servings).
- Change only S1.quantity.unitId to OTHER_UNIT, retaining scaled `"150"`,
  scale 2.
- Change only S1.quantity.scale to 1, retaining scaled `"150"` and
  SERVING_UNIT (15.0 instead of 1.50 servings).
- Reconstruct only the first retained price-line quantity with SERVING_UNIT,
  scaled `"200"`, scale 2 while producer S1 remains QTY. Its independent
  payable is `11000 × 200 / 100 = 22000`; total is `22000 + 16500 = 38500`
  minor EGP. Retain that variant's canonical quote before the call.

As an independent positive control, reorder producer selections and both retained
snapshot/provenance arrays together to `[S2,S1]` / `[P2,P1]` / `[PS2,PS1]` in a
new coherent original fixture. Keep every scope/operation/order/quantity relation
and total 33000 exact. Return `QUOTED_ADD`; the boundary imposes correspondence
with the actual original order, not a universal P1-first sort order.

No assertion is invented for numerically equivalent quantities with a different
scale representation; that requires an explicit canonical producer binding.
Apply the common preservation assertions.

## FBO-009 — classification cannot mutate or supply other authority

**NOT_RUN.** Sources: L structural classification grants no native custody or
permission; M no input mutation/current reads; A original economics/admission;
OS §§3, 5–6, 12. For every reachable FBO-001–008 invocation, capture and compare
the complete actual batch, producer values, original canonical price quote and
ordered arrays before/after both success and refusal. They remain exactly equal.
Only the specified profile result may be returned on success; refusals return no
usable classification. In particular T_ADD retains its 33000-minor original
economics even if later pricing context is EGP140.00.

Classification must not request current prices/routing/RPC or generate a new
operation, sidecar, native ownership proof or permission. Canonical original
producer byte comparison is bound only after FBO-010's framing gap is resolved.
This structural case cannot establish native database absence or absence of
stock/money effects; those genuine observations remain FBO-011–014.

## FBO-010 — canonical original request bytes, digest and discriminator

**UNBOUND.** Layer: actual original-producer codec and structural classifier.
Sources: L normalized original request remains canonical/original identity;
A unchanged canonical bytes, operation IDs/digests and no downgrade;
W canonical IDs/revisions/quantities; OS §§3, 5–6, 12.

The public inputs do not specify complete legacy/normalized producer record
types, canonical command/profile framing, all mandatory Add/Create request
fields, original digest field/type or which exact stored payload bytes it covers.
No complete valid producer string or original request digest is frozen here.
The synthetic price-source digest above must not be substituted for it.

Required refusal obligations, once separately frozen exact frames are supplied:
original stored digest versus actual request bytes disagree; declared command or
profile contradicts its canonical request; canonical request scope/operation/order
or ordered membership contradicts the producer/batch; noncanonical stored bytes
or canonical re-encoding mismatch; a changed request cannot be repaired by a new
digest/operation identity. Uppercase UUID spelling, noncanonical revision/quantity
integer spelling and otherwise equivalent noncanonical framing require the actual
public codec, not a guessed JSON wrapper. Exact identity/digest/canonical negative
bytes must be independently frozen before executing them.

Expected observable refusal is no usable classification or outer acceptance,
no repaired inputs and no business effects. Constructor/codec refusal must be
distinguished from classifier rejection. These conceptual obligations alone are
not runnable cases or executed canonical/digest verification.

## FBO-011 — genuine current loader closes every sidecar-backed batch

**UNBOUND.** Layer: actual whole-order/selected current FOOD loader.
Sources: L Current and literal-original closure/Verification limits; M Complete
current-history census; A Original ownership and reads; D integration gates;
OS §§3, 5–6, 12; supporting #28/#6 and history #51/#59.

Required outcomes: an explicit quoted Add origin requires complete actual
sidecars and member envelopes in immutable price-line order for all-quoted,
mixed and all-routed current states. Whole-order readers close each batch once
inside the existing cumulative request budget, including off-page members.
Selected readers close the selected sidecar-backed batch, not unrelated batches.
Missing/duplicate/orphan/wrong-order/wrong-batch sidecars or incomplete member
coverage refuse without a usable partial cut, repair or writes. Current SQL
absence cannot establish a legacy origin.

No authentic current rows, exact source loan, writer/claim/native census, displayed
page/cumulative-budget fixture or complete source/write/resource complement is
supplied here. Thus even FBO-003's all-routed structural result is no current
loader pass. Do not invent native producers or current-source observations.

## FBO-012 — literal-original loader requires complete genuine producers

**UNBOUND.** Layer: actual literal-original/selected station reader.
Sources: L Current and literal-original closure; A Original ownership and reads;
M original immutable sidecars; D integration gates; OS §§3, 5–6, 12.

Required outcomes: each actual original sidecar is observed exactly once and
retains its literal saved bytes/signatures; routed members additionally have
their complete genuine historical snapshot on the same current/original source
loan. The producing operation and retained batch have exact scope/identity/order
and complete ordered original membership. A derived quotation ID is only a
lookup key. An unobserved original row fails; current price/routing cannot fill
a missing original. Selected legacy history/economics checks stay separate and
do not acquire unrelated unselected-batch obligations.

Exact immutable original rows, complete same-loan producer/write/result/claim/
source/resource observations and public raw producer frames are not supplied.
Do not reinterpret the synthetic producer descriptions as genuine original
source custody. Failure supplies no usable partial cut and no repaired inputs
or stock/money/operation effects.

## FBO-013 — native source/writer census is additional to classification

**UNBOUND.** Layer: actual current/literal-original native closure and protected
admission. Sources: L immutable classification/current closure/resource closure;
M Complete current-history census; A atomic settlement/current Master admission;
D real integration and authorization gates; OS §§3, 5–6, 12.

Required outcomes: exact actual batch source/write and complete genuine same-loan
original producer are mandatory in addition to `ROUTED_CREATE_OR_ADD` or
`QUOTED_ADD`. Complete native sidecar/writer/claim observations remain mandatory;
missing observations are failure, not absence. Unexplained extra source/claim
observations refuse and cannot be hidden by legacy classification or a cache.
Retain the union of exact quotation/routing aliases and authentic observed
sources plus all required order/owner/stock/financial/native resources and the
full write/result/claim/job/source complement. No value-only alias/profile result
supplies ownership or permission.

Authentic native before/after rows, original source/write provenance, complete
resources/census and actual Master authorization fixtures are absent. Synthetic
signed bytes, resource sets or verifier certificates cannot bind this case.
No usable partial cut or stock/money/new-operation effects may follow failure.

## FBO-014 — queued whole-original proof finishes before outer acceptance

**UNBOUND.** Layer: actual loader/native original-verification completion.
Sources: L queued whole-original obligations/current completed-cache ownership;
A real settlement/original ownership; D retry/restart/fault/backup/authorization
gates; OS §§5–6, 12.

Required outcome while whole-original proof is enqueued or in progress: no
successful outer acceptance and no usable completed proof/cache result. Enqueue
acknowledgement alone is not completion. An actually failed or cancelled proof
returns no usable partial cut. Only genuinely completed exact joins may be
cached within the existing owner/lifetime and used by outer acceptance, while
all source/native/authorization obligations remain satisfied.

No authentic queued obligation, completion observation, owner/source lifetime,
native write/source complement, failure/retry/restart/cancellation or backup
fixture is supplied. No specific job schema, count, timing or wait policy is
invented. Actual admitted RPC, local Master permission/session changes,
platform/network/durability variants and owner acceptance remain unverified;
central implementation and verification remain held.
