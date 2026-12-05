# FOOD recipe quotation capture cases v1

All cases and all variants: **NOT_RUN**. All bindings: **UNBOUND**. Fixture values
and mutation recipes are in `fixtures.json`; no application result is recorded.

References: `C.PUBLIC`, `C.SOURCE`, `C.COMPAT` are the three sections of
`qa/pos/contracts/FOOD-RECIPE-QUOTATION.md`; `O.n` is §n of the original operational
specification; `P.n` is §n of the original company/catalog specification; `K` is the
30 October kitchen-availability directive; `D` is mandatory independent verification
in the owner directive.

For every SOURCE case, use a genuine installed synthetic source and a legitimate
production loan. For every INTEGRATION case, use genuine local production paths.
The shape-only publication must never supply source authority. Unless a case says
otherwise, use activity RESTAURANT, channel DINE_IN, the exact ordered fixture
selection and zero tax/discount/charge baseline. Every invocation has zero committed
business effects, as defined in the README; refusals also produce no accepted batch.

## PUBLIC slice

### FRQ-001 — exact quotation identity and domain separation

Layer: PUBLIC. References: C.PUBLIC. Fixture: `identity_vectors`.

Call `quotationId` twice for each of the four frozen portion/publication pairs.
Expected results, in vector order, are exactly:

1. `e898beb9-91ad-94ba-9aad-9c1e80acef5c`.
2. `e5e8a4ce-2bfb-2da5-8b15-50807a25f088`.
3. `5f0a9f11-31f7-d343-fb34-a2a91350735b`.
4. `31ccee09-044a-a851-81dc-01102fe157e4`.

Each repeated result is identical and lowercase 8-4-4-4-12 hex. Either identity
change changes the result. The seed is exactly the frozen UTF-8 string; no branch,
route, batch ID or timestamp enters this ID. Changing only branch route configuration
cannot change it. At genuine legacy binding, it must not replace or reuse the routed
execution identity. An ID alone does not make a source trusted.

### FRQ-002 — route-free facts and exact serialization round trip

Layer: PUBLIC. References: C.PUBLIC, C.COMPAT. Fixture: `shape_quote`.

Construct and serialize/deserialize the valid shape quotation. Expected: all
specified facts survive exactly, including IDs/revisions, units/scales/amounts,
choice, modifier order `[M2,M1]`, ingredient order `[CB,CA]`, route-key order,
description and publication/reference text. It has no branch route version,
warehouse, station, reservation, issue, task or payment fact. Do not freeze an
invented new wire encoding. The new value cannot be supplied as a signed grant,
RPC command or execution snapshot merely because it serializes.

### FRQ-003 — activity and service shape

Layer: PUBLIC. References: C.PUBLIC. Fixture: `shape_quote`.

Run all eight combinations of RESTAURANT/CAFE with
DINE_IN/COUNTER/TAKEAWAY/DELIVERY. Each is accepted with the exact supplied activity
and channel. Independently mutate activity to CLOTHING then SUPERMARKET: REJECT.
This checks model shape, not activated company/branch permission.

### FRQ-004 — positive revisions, quantities, scale and dimensions

Layer: PUBLIC. References: C.PUBLIC, P.6. Fixtures: `shape_quote`,
`quantity_revision_variants`.

Each of recipe revision, output revision and each ingredient SKU revision at 0 or
−1: REJECT. Each of yield, serving, ingredient-per-yield or required base amount at
0 or −1: REJECT. Scale −1 or 7: REJECT at the existing Quantity/quotation boundary.
Consistent scales 0 and 6 with exact positive arithmetic: ACCEPT. Mismatched
yield/serving unit or scale: REJECT. Mismatched per-yield/required ingredient unit or
scale: REJECT. Equal numeric integers never excuse a dimension mismatch.

### FRQ-005 — exact ingredient arithmetic and overflow refusal

Layer: PUBLIC. References: C.PUBLIC, O.6.1, P.6. Fixtures: `shape_quote`,
`arithmetic_vectors`.

For yield 4 and serving 2, CB requires exactly 200,000 scaled milliliters and CA
100,000 scaled grams, both scale 3. For serving 1 they require 100,000 and 50,000.
Yield 3, serving 2, per-yield 3,000 requires exactly 2,000: ACCEPT. Changing that
requirement to 1,999 or 2,001: REJECT. Yield 3, serving 1, per-yield 1,000 has no
integer result at the retained scale: REJECT, including supplied 333 or 334.
Long-max per-yield, yield 1 and serving 2 mathematically requires
18,446,744,073,709,551,614: REJECT. A supplied Long-max, wraparound, zero or saturation
must never substitute for that amount. No unit conversion, truncation or rounding
repairs a rejected quotation.

### FRQ-006 — finite list bounds and identity uniqueness

Layer: PUBLIC. References: C.PUBLIC. Fixture: `cardinality_variants`.

Ingredient counts 1 and 16: ACCEPT; 0 and 17: REJECT. Repeated component ID:
REJECT. Two distinct component IDs using the same SKU, with consistent dimensional
facts and exact amounts: ACCEPT. Modifier counts 0 and 16: ACCEPT; 17 or a repeated
modifier ID: REJECT. Route-key counts 1 and 4: ACCEPT; 0, 5 or a repeated key:
REJECT. Reference counts 2 and 32 with one FOOD and all remaining catalog entries:
ACCEPT; 1, 33 or a repeated kind/ID pair: REJECT. All accepted list order is retained.
Upper-bound constructor fixtures do not assert selected-SKU authenticity.

### FRQ-007 — description length, whitespace and controls

Layer: PUBLIC. References: C.PUBLIC. Fixture: `text_variants`.

ASCII length 323: ACCEPT; 324: REJECT. Empty or three spaces: REJECT. `" A "`:
ACCEPT, retained byte-for-byte with both spaces. 161 U+1F600 characters plus `x`
occupy 323 Kotlin string characters: ACCEPT; 162 such characters occupy 324:
REJECT. Each of the finite 33 code points U+0000–U+001F and U+007F inserted between
`A` and `B`: REJECT. No trimming or character-count substitution is allowed.

### FRQ-008 — signed-publication shape and reference constraints

Layer: PUBLIC. References: C.PUBLIC. Fixtures: `text_variants`,
`source_reference_variants`.

The publication `"{}"`, 16,384 ASCII bytes and 8,192 U+00E9 characters (16,384 UTF-8
bytes): ACCEPT for shape only. Empty text, 16,385 ASCII bytes, 8,192 U+00E9 plus `x`,
or a lone high/low surrogate: REJECT. UTF-8 byte count cannot be replaced with
Kotlin character count or replacement encoding.

Exactly one FOOD reference must match the selected publication ID and carry its
signing-key and original-operation IDs. Missing FOOD, two distinct FOOD references,
mismatched FOOD publication ID, absent FOOD key or operation ID: REJECT. Every
other reference must be catalog kind, have a signing key, have no operation ID and
have positive stored revision. Unknown kind, absent catalog key, a catalog operation
ID, catalog revision 0 or −1: REJECT. Constructor acceptance of plausible labels
and `"{}"` establishes no signature, selected-SKU membership or installed trust.

### FRQ-009 — immutable public snapshot inputs

Layer: PUBLIC. References: C.PUBLIC. Fixture: `shape_quote` with mutable input lists.

Construct the quotation, record its exact value and serialization, then replace,
clear and reorder the caller-owned modifier, ingredient, route-key and reference
lists independently. Expected: the quotation still equals its original value and
serializes the original facts. A mutation attempted through an exposed collection
either refuses or affects a detached copy; the quotation facts cannot change. This
case does not establish source trust or pricing capture.

## SOURCE slice

### FRQ-010 — authentic quotation despite unavailable kitchen routing

Layer: SOURCE. References: C.SOURCE, K, O.5, O.6.1. Fixture: `authentic_source`.

Bind the valid current signed recipe and immutable selected catalog publications,
legitimate source scope/cursor and pricing. Leave branch routes, warehouses,
stations and execution support absent. Prepare and quote B1 at T0. Expected:
non-null preparation; one quotation for PA; exact selected publication/recipe/SKU
revisions and canonical signed text; ordered signed route keys
`["hot.main","drink.bar"]`; exact quantities; effective unit 11,000; payable 22,000.
Scope and recovery resources belong to the genuine supplied source context.
Repeat with genuine kitchen configuration present: quotation ID, captured recipe
facts and pricing are identical. Preparation never reserves, issues, pays or makes
Send/BeginCollection available.

### FRQ-011 — ordered selections, choices, modifiers and verbatim notes

Layer: SOURCE. References: C.SOURCE, O.6, P.8. Fixture: `ordered_portions`.

Supply PB before PA, each one serving of the same homogeneous commercial line,
with modifiers `[M2,M1]` and literal note `"  لا بصل  "`. Expected quotation order
`[PB,PA]`, exact IDs/choice/modifier order, serving 1 each and CB/CA required amounts
100,000/50,000 each. Captured description retains the complete literal note,
including both leading and trailing spaces. Existing display composition beyond
that verbatim note is not invented. Payable is 22,000 for the summed quantity 2.
No selection, note or list order is reconstructed from sorted IDs.

### FRQ-012 — genuine selected-source membership and dimensional facts

Layer: SOURCE. References: C.PUBLIC, C.SOURCE, P.6. Fixture: `authentic_source`.

Successful capture must verify the signed recipe, its exact immutable publication,
and authentic catalog membership for output, pricing and both ingredient SKUs at
their selected revisions. Expected exact canonical publication bytes and selected
kind/ID/key/revision references, with no unselected substitute. Removing a current
selected SKU source or choosing an incompatible authentic SKU revision/unit returns
null for the entire batch. A stored link claiming membership contradicted by the
signed immutable publication is THROWN_FAILURE, not null. A correctly signed recipe
with two distinct components using the same genuine SKU and consistent units may
capture both components; it must not collapse their identities/amounts.

### FRQ-013 — well-typed source and selection refusals are exactly null

Layer: SOURCE. References: C.SOURCE, P.6. Fixture: `null_refusal_variants`.

Run each named well-typed variant independently: empty batch; repeated portion ID;
incompatible facts in one claimed homogeneous line; absent installed recipe source;
absent selected current catalog source; mismatched requested catalog cursor; a
nonselected recipe revision; incompatible selected output revision; absent/invalid
choice; modifier not allowed by the selected authentic recipe. Expected exactly
null preparation, no quotation or partial priced batch and zero committed effects.
Invalid quantities/scales may instead fail model construction before this method;
they are not used to blur this null-refusal oracle. Route absence alone is FRQ-010.

### FRQ-014 — signature and corrupt history failures stay failures

Layer: SOURCE. References: C.SOURCE, D. Fixture: `failure_variants`.

Run recipe signature alteration, selected catalog signature alteration, valid
signature under an untrusted key, changed canonical body retaining its old
signature, malformed stored signed publication, current cursor pointing to missing
immutable history, and contradictory stored revision/publication history.
Expected THROWN_FAILURE for every variant: no null fallback, no accepted preparation,
no shape-only replacement, no partial result and zero committed effects. A DTO's
valid shape and ID cannot repair any variant. Exception text is not asserted.

### FRQ-015 — loan lifetime, pure quoting and caller-list isolation

Layer: SOURCE. References: C.SOURCE. Fixtures: `authentic_source`, `ordered_portions`.

Prepare under a valid loan, finish all reads and close the loan normally. Mutate
caller selection/portion/modifier lists and notes to the frozen replacement values.
Quote B1 at T0 twice, then B2 at T0. Expected all calls succeed without any view read
or reacquisition; original quotation/selection/order/note facts and original pricing
remain exact. B1 calls are equal; B2 carries the requested new batch identity,
while quotation IDs, recipe facts, source provenance and economics remain original.
Any existing batch-derived pricing identity follows the existing profile. The captured pricing and
quotation collections cannot be mutated through their returned references.
Attempt preparation using an expired/cancelled loan: THROWN_FAILURE, never null.
An observer around a real loan may detect access; a fabricated borrowed view cannot
serve as integration evidence.

### FRQ-016 — later source changes cannot reprice or rewrite a capture

Layer: SOURCE. References: C.SOURCE, O.3, P.3. Fixture: `price_update`.

Prepare OLD at current unit 11,000, then activate genuine source unit 14,000 and a
new signed recipe publication U2. Quote OLD after the change: original U1, recipe
revision 3, original amounts/text, unit 11,000 and payable 22,000. A new preparation
selecting the newly current compatible facts has U2, recipe revision 4, its exact
new facts, unit 14,000 and payable 28,000. PA/U1 and PA/U2 use FRQ-001's different
IDs. Repeating OLD after the second capture remains 22,000. Any independently
available genuine saved original remains unchanged; saving new quotation rows is
outside this prerequisite and must not be fabricated for this case.

### FRQ-017 — homogeneous commercial quantity drives the existing tier

Layer: SOURCE. References: C.SOURCE, P.3. Fixture: `tier_pricing`.

For one homogeneous line, compare one two-serving portion against two one-serving
portions. Tier unit is 12,000 below total quantity 2 and 11,000 at quantity 2 or more.
Both quantity-2 layouts have payable exactly 22,000; two separate per-portion
12,000 prices are invalid. The two one-serving quotations still retain their
individual quantity and ingredient amounts. Add a different pricing SKU with one
serving at 5,000: it stays outside the first line's quantity; total payable 27,000.
Selections/order and existing price provenance remain exact.

### FRQ-018 — effective time and channel select authentic current rules

Layer: SOURCE. References: C.SOURCE, P.3. Fixture: `channel_time_pricing`.

Prepare separate captures with one unambiguously winning eligible rule per input.
At 10:30 UTC two servings cost DINE_IN 22,000, COUNTER 28,000, TAKEAWAY 24,000 and
DELIVERY 26,000. At 11:30 UTC the expired DINE_IN rule no longer applies; its
standard fallback unit is 16,000 and payable 32,000. Selected rule/source revision,
channel, observed time and provenance match the real existing engine inputs.
Reordering candidate source rows must preserve those results. Numeric priority and
tie-breaker conventions not defined in the assigned requirements are preserved
only through the authentic baseline subcheck in FRQ-024.

### FRQ-019 — company revision priority and original quote preservation

Layer: SOURCE. References: C.SOURCE, O.3, P.3. Fixture: `company_priority_pricing`.

Company unit 10,000 at revision 5 with permitted branch unit 12,000 based on 5:
two-serving payable 24,000. Activate company unit 15,000 at revision 6: a new capture
is 30,000; the old capture remains 24,000. Submit a late revision-5 branch edit:
new capture stays 30,000. Activate a separately authorized branch unit 16,000 bound
to revision 6: a new capture is 32,000, while earlier captures remain unchanged.
Changing unrelated product facts cannot invalidate a still-current override.
No central execution is required: use synthetic already-activated local releases.

### FRQ-020 — existing inclusive/exclusive tax interpretation

Layer: SOURCE. References: C.SOURCE, O.10. Fixture: `tax_pricing`.

Two distinct signed pricing SKUs each have one serving. At hypothetical rate 14%,
inclusive price 11,400 has net 10,000/tax 1,400/gross 11,400; exclusive price 10,000
has net 10,000/tax 1,400/gross 11,400. Expected combined net 20,000, tax 2,800 and
payable 22,800, not 24,200. No discounts or charges apply. Captured tax interpretation,
source/rules and exact output survive pure quoting and round trip. This illustrative
rate is synthetic and does not select a legal company tax rate or a new rounding mode.

### FRQ-021 — missing pricing cannot yield zero or partial success

Layer: SOURCE. References: C.SOURCE, O.3, P.3. Fixture: `pricing_refusal_variants`.

For a two-selection batch, remove the genuine pricing SKU/current price for only
the second selection: exactly null preparation and no accepted first-only batch.
Remove every genuine current price: exactly null, no zero-payable quotation.
Corrupt the stored price provenance or cause a price-source I/O error instead:
THROWN_FAILURE, never null or a usable free/partial batch. Existing genuine
zero-payable rules, if any, are not simulated by these absent-source fixtures.

## INTEGRATION slice — authentic binding required, all NOT_RUN/UNBOUND

### FRQ-022 — preparation is read-only in real production persistence

Layer: INTEGRATION, actual Master-side installed source and production local store.
References: C.SOURCE, O.5, O.6.1, O.8, K. Fixture: `integration_bindings.read_only`.

On a fresh synthetic branch and on a branch with genuine existing routed originals,
record an authoritative storage/ledger cut. Invoke only preparation and pure quote,
both with kitchen support present and absent; include FRQ-013/014 refusals/failures.
After a normal restart/read, committed business deltas are exactly zero, original
rows/bytes and balances are unchanged, and no quotation profile is published.
No new order, quotation row, price batch, reservation, issue, task, payment or
business audit/outbox effect may appear. This does not test a durable new Add path.

### FRQ-023 — no new Master/RPC authority or fulfillment capability

Layer: INTEGRATION, genuine local Master/current authorization and local RPC.
References: C.SOURCE, C.COMPAT, O.5, P.1, K.
Fixture: `integration_bindings.authority_boundary`.

Capture a genuine quotation while authorized, then revoke the employee/session
or device before an existing protected operation. Supplying the quotation does
not restore authority; the genuine Master rejects, with zero unauthorized business
effects. Repeat with an authenticated wrong-branch employee: rejection. With no
applicable kitchen execution support, possession of a quotation cannot enable Send
or BeginCollection. Lost RPC reply/retry cannot create business effects from the
read-only capture itself. Existing operations retain their original request identity
and authorization. No fake protected endpoint or new form3 command is introduced.

### FRQ-024 — legacy routed shape, identity, bytes and engine baseline

Layer: INTEGRATION, authentic prior routed fixtures plus unchanged public APIs,
production decoding and existing engine. References: C.COMPAT, O.3, P.3.
Fixture: `integration_bindings.legacy_baseline`.

Load authentic preexisting `LocalFoodRecipeSnapshotV1` and saved routed fixture
bytes/IDs. Expected current decoding, IDs and original re-encoding match the genuine
baseline exactly. Removing required routing from an old-schema fixture is invalid;
the new route-free class cannot satisfy its old required fields. A genuine existing
engine fixture with rule priority/tie and fractional minor-unit rounding produces
exactly its preserved baseline snapshot/provenance when used for quotation pricing;
reordered reads cannot change it. The baseline must be supplied from genuine prior
behavior, not invented here. Until then these subchecks remain UNBOUND.

### FRQ-025 — existing form1/form2 and original/history behavior remain intact

Layer: INTEGRATION, genuine production Master/persistence/local RPC original paths.
References: C.COMPAT, O.3, O.5, P.3.
Fixture: `integration_bindings.existing_profiles`.

Use authentic valid existing form1 and routed form2 baseline requests separately,
including a lost response followed by recovery of the same original operation.
Expected status, original identity, durable effects and current/history projections
are exactly their preexisting frozen baseline; capture support cannot disable,
reinterpret or duplicate those operations. Form3 remains unavailable and no new
stored profile is advertised. Missing legacy routing remains its existing rejection.
This is preservation only; it neither authors new durable Add semantics nor claims
all Add/Send recovery, concurrency or settlement scope is verified.

### FRQ-026 — native loan and storage compatibility remain genuinely local

Layer: INTEGRATION, each available genuine Windows/macOS/Android/iPhone/iPad native
storage/loan path. References: C.SOURCE, C.COMPAT, D.
Fixture: `integration_bindings.native`.

Prepare with a valid native loan, release it, then pure quote succeeds with original
facts and no subsequent native storage access. Native read/I/O failure or cancellation
during preparation propagates THROWN_FAILURE and no committed effects; it is not
turned into absence. Opening/reopening the existing synthetic database with capture
support does not eagerly rewrite/migrate routed originals or publish a new profile.
Existing original bytes/current-history reads remain the genuine baseline. Run local
communication with central connectivity absent; no central service, SDK fork or
authority stand-in supplies success. Each unavailable native platform remains
NOT_RUN/UNBOUND, explicitly separate from any JVM constructor result.
