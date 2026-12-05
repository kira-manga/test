# Durable route-free FOOD Add — frozen cases v1

This is the required behavior for the additive Add increment. Every case is unexecuted.
A complete production result requires genuine protected Master, durable native storage,
literal-original custody and admitted local communication. Codec fixtures do not supply
those facts. Missing bindings remain UNBOUND; unresolved policy remains UNDECIDED.

## Sources and fixture notation

Citations use these document aliases and section names; their exact source cut is in
source-manifest.json.

- OD: requirements/OWNER-DIRECTIVE.md, especially Test-design separation.
- OK: requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md, owner decision and preserved questions.
- ADD: contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md.
- CAP: contracts/FOOD-RECIPE-QUOTATION.md.
- ORIG: contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md.
- WIRE: contracts/FOOD-RECIPE-QUOTATION-WIRE.md.
- GUARDED: contracts/LOCAL-FOOD-GUARDED-ADD.md.
- ACT: contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md.
- OP: original/POS_OPERATIONAL_SPECIFICATION.md.
- CAT: original/POS_COMPANY_POLICIES_AND_CATALOG.md.
- DB: original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md.
- AS: original/POS_ACCEPTANCE_SCENARIOS.md; original scenario IDs follow each citation.

All fixture identifiers, literal golden strings and arithmetic are in fixtures.json.
P1–P9 mean portionIds entries 1–9, in that order. Q1–Q9 mean the corresponding
quotationIds. R0 is the owned unpaid open order, revision 0, catalog revision 40.
A is baseRequest at 2026-10-31T09:00:00Z. Its two one-serving selections share the
explicit commercial-line anchor P1. T1 is 09:10:00Z, after company price revision 6
activates and supersedes the old branch override. Each case starts from its specified
clean synthetic state; state changes in one case do not leak into another.

The base recipe yields one serving: bread component 1 bread unit, meat component
100 g and a distinct meat component 50 g. Both meat components use the same SKU.
Thus each serving needs 1 bread and 150 g meat; two need 2 bread and 300 g meat.
The selected SKU union is output/pricing SKU, bread SKU and meat SKU, exactly 3 SKUs.
Recipe definition revision 2, output SKU definition revision 3, ingredient SKU
definition revision 4 and immutable reference storage generation 1 are distinct.

Base pricing is effective unit 11,000 minor EGP, zero tax/discount/charges. Two
servings cost 22,000. New captures after T1 use 14,000, so two new servings cost
28,000; the combined check is 50,000. Inventory starts with bread 10/value 5,000
and meat 1,500 g/value 15,000 minor EGP. Merely adding leaves quantity and the total
20,000 carrying value unchanged.

ZERO means no stock actions, reservations, issues/reversals, kitchen tasks/delivery
jobs, collections, payment attempts, cash movements, sales or fulfillment events.
REFUSE means no new order/portion/quotation/price-batch business mutation and ZERO,
without repairing or rewriting retained originals. A security refusal may have its
ordinary diagnostic audit; it cannot masquerade as a settled Add.
NONRECORDING additionally means no settled Add operation/claims/result/audit/outbox.
SUCCESS2 means one real settlement: order 0→1, one immutable price batch, Q1/Q2,
P1/P2, exactly 6 FOOD aggregate writes, one original operation/result with complete
claims/resources/audit/outbox, original payable 22,000 and ZERO.
SUCCESS8 means the analogous order 0→1, 1 batch, 8 sidecars, 8 portions, exactly
18 FOOD aggregate writes, payable 88,000 and ZERO. Initial sidecar and portion
envelope revisions are 1; portion preparation revision is 0, NOT_SENT,
NOT_HANDED_OVER, empty tasks and all listed nullable fields null.

M01–M07 are the concrete missing public/native bindings in fixtures.json and README.
A binding must be frozen separately before execution and retain every input/assertion/
expected outcome here. A producer-derived price-batch ID is captured from the real
producer and remains identical on recovery; the codec-only batch UUID is not a claim
about that producer's identity algorithm.

## Command and stored-codec cases

### RFADD-C01 — current form3 literal

Layer: common normalizing command codec and client staging. References: ADD/Compatibility
and admission; GUARDED/Public payload fields; WIRE/Immutable quotation; DB §§2.1, 5.1, 10;
AS REL-08, UX-05. Input/action: stage A as FOOD_ADD form3, normalized sales.food.stock
v2. Expected: exact UTF-8 wireGolden.foodStockV2Form3, including type first, one concrete
request, order/catalog revisions as strings, ordered selections and quantity encoding.
No extra discriminator, recipe facts, price, route, certificate or grant; staging is ZERO
and no Master commit. Bind the actual codec/form adapter, not a DTO serializer stand-in.

### RFADD-C02 — selection and service defaults

Layer: common codec. References: GUARDED/Public payload fields; WIRE/Immutable quotation;
AS UX-05. Input/action: encode wireGolden.selectionWithDefaults and serviceWithDefaults.
Expected: itemNote empty but present; lineId null and seatNote empty omitted from the
selection; service channel/reference/seatNote occur in that order with empty seatNote
present. No generic note field or outputSkuRevision in a selection. Decode/reencode
retains all nondefault literal notes without trimming.

### RFADD-C03 — finite scalar wire refusals

Layer: normalizing command codec. References: GUARDED/Public payload fields; DB §2.1.
Inputs: invalidCommandWire numeric_order_revision, negative_order_revision,
leading_zero_revision, plus_revision, revision_overflow, numeric_scaled_quantity,
quantity_overflow and precision_7. Expected: each refuses normalization/admission,
with REFUSE. No floating-point conversion, overflow wrap, sign/leading-zero repair or
accepting scalar default. Canonical string revision 0 and scale 0/6 remain representable.

### RFADD-C04 — Add selection bound

Layer: normalizing command codec. References: GUARDED/Public payload fields;
ADD/Compatibility and admission; AS REL-10. Inputs/actions: canonical one selection;
eightRequest; invalidCommandWire empty_portions, nine_portions, duplicate_portion_id,
zero_quantity, negative_quantity. Expected: 1 and 8 distinct positive selections
normalize in input order; each invalid input refuses with REFUSE. An 8-member command
must not be narrowed to fit fewer than the required 18 FOOD aggregate writes.

### RFADD-C05 — exact commercial-line membership

Layer: normalizing codec plus authentic source preparation. References: GUARDED/Public
payload fields; CAP/Authentic installed-source preparation; AS PRC-01.
Input: A; independently replace one P2 field with a different item, recipe, revision,
choice, modifier set, quantity, itemNote or seatNote; separately change lineId to P9,
which is outside the submitted batch. Expected: every inconsistent group refuses
normalization or returns no valid preparation, never partially prices one member.
Both explicit lineId values must identify a preparation actually present in the batch.
The valid A is one line with quantity 2. Source-positive portion requires M03/M06.

### RFADD-C06 — modifier set grouping retains literal order

Layer: common codec and authentic quotation preparation. References: GUARDED/Public
payload fields; CAP/Shared public facts and Authentic installed-source preparation;
ORIG/Literal-original capture and economics; AS PRC-01. Input: P1 modifiers [modifier1,
modifier2], P2 modifiers [modifier2, modifier1], same explicit line P1, otherwise A.
Expected: normalizing codec applies the public same-set grouping rule while retaining
each exact ordered selection. This does not assert that both orders match the same
signed choice. Authentic capture accepts only the exact ordered facts proved by its
current publication and refuses a mismatch; a valid quotation retains that literal
order. Do not sort/collapse or invent an authentic permutation fixture. Source
membership is UNBOUND M03 until a separately frozen genuine publication exists.

### RFADD-C07 — no caller authority or calculated facts

Layer: normalizing command codec and protected Master admission. References:
ADD/Compatibility and admission; GUARDED/Public payload fields; ACT/Current authority.
Inputs: invalidCommandWire caller_price, caller_recipe_facts, caller_routing,
caller_activity_certificate, caller_permission, nested_discriminator and
unknown_portion_note. Expected: all unknown/incompatible fields refuse; REFUSE.
No caller value supplies recipe/pricing, applied activity, permission or native custody.

### RFADD-C08 — legacy canonical intent remains literal

Layer: common staging/reconstruction and durable client intent. References:
ADD/Compatibility and admission; GUARDED/Additive public representation;
ACT/Original evidence and compatibility; DB §10; AS REL-08.
Inputs/actions: explicit form1 and form2 of A, using the two frozen literal goldens;
save pending operation/form/payload/actor/digest, change discovered capabilities,
restart and reconstruct. Expected: goldens remain byte-identical; recorded identity,
actor/digest/form version stay identical. Never substitute form3, rewrite an old
pending operation or manufacture another operation. Native intent/result part needs M04.

### RFADD-C09 — no silent form3 downgrade

Layer: client staging/compatibility. References: ADD/Compatibility and admission;
DB §10; AS REL-08. Input/action: retain an already-staged form3 A, then encounter a
Master without the explicitly registered quotation profile or supported writer.
Expected: incompatible action is blocked; no conversion to form2/form1, no rekey,
no payload or digest change and REFUSE. An old original remains a separate recovery case.

### RFADD-C10 — complete quotation sidecar golden

Layer: strict stored codec. References: ADD/New stored wire boundary; WIRE/Immutable
quotation and Proposed quotation storage; CAP/Shared public facts; DB §10.
Input/action: encode/decode wireGolden.recipeQuotationEnvelope using the exact
recipe-quotation kind/schema. Expected: byte-identical golden, envelope revision 1,
Q1 identity, exact scope/operation/order/batch and nested field order. Source null
defaults are present; recipe reference operation is present, catalog operations null.
The synthetic signature/public key supports representation/crypto comparisons only;
actual immutable/native verification of these opaque catalog byte fixtures must fail.

### RFADD-C11 — complete quoted portion golden

Layer: strict stored codec. References: ADD/New stored wire boundary;
WIRE/Proposed quotation storage; GUARDED/Public payload fields.
Input/action: encode/decode wireGolden.quotedPortionEnvelope under the new quotation
schema. Expected: byte-identical envelope in scope/kind/id/revision/operationId/body
order, literal sales.food.portion kind, envelope revision 1, unchanged selection,
codec batch ID and Q1. No quotation/recipe/routing/financial expansion is added to
the current portion. Initial preparation has the exact frozen ordered fields.

### RFADD-C12 — preparation defaults and schema/body exclusivity

Layer: strict stored codec and structural read. References: ADD/New stored wire
boundary; WIRE/Proposed quotation storage; DB §10; AS REL-08.
Inputs: C11 with tasks absent, reservationId absent, issueRevision absent, pickedUpAt
explicit null instead of its omitted default, an added warehouse/collection field,
preparation portionId P2, or preparation revision 1 while initial envelope revision
stays 1. Separately place QUOTED_PORTION under an old routed schema, or
RECIPE_QUOTATION under the portion schema. Expected: every inconsistent/noncanonical
stored row refuses without rewrite. A quotation body cannot make an old routed row
valid. Initial ZERO state may not be inferred from absent required fields.

### RFADD-C13 — strict stored canonicality and Unicode

Layer: strict stored codec. References: ADD/New stored wire boundary;
CAP/Shared public facts; DB §§2.1, 10.
Inputs: C10/C11 with reordered envelope/body fields, leading/trailing whitespace,
unknown or missing fields, duplicated field, noncanonical UUID/revision, an isolated
surrogate escape in description/signedPublication, or invalid UTF-8 bytes C0 AF.
Expected: refuse noncanonical/malformed stored bytes without normalization, repair or
eager migration. The original canonical representation is preserved on successful read.

### RFADD-C14 — exact stored UTF-8 byte ceiling

Layer: stored codec/structural bound. References: ADD/New stored wire boundary;
CAP/Shared public facts; DB §§2.1, 10.
Inputs: storedByteBoundary.limitEnvelope, exactly 28,672 UTF-8 bytes, and
overLimitEnvelope, exactly 28,673; nested signed text is 12,102 and 12,103 bytes
respectively. Expected: the canonical shape fixture at the ceiling is codec-readable;
one extra byte refuses. Neither opaque reference set is authentic production source
evidence. Their complete authenticity check must refuse, even if the byte codec accepts.
No unknown padding field or enlarged byte limit is permitted.

### RFADD-C15 — explicit profile discovery admission

Layer: actual installation read/client staging/Master admission. References:
ADD/Compatibility and admission; CAP/Compatibility and verification boundaries;
DB §§6, 10. Inputs: old normalized FOOD registration only; successful advisory preview
only; quotation source only; incompatible/missing profile read; finally genuine explicit
quotation profile plus sales.food.quotation.profile read v1 and normalized FOOD.
Expected: only the final combination may select form3. Discovery never grants activity,
employee/session/device permission, stock or Send/payment support. M01 is UNBOUND:
the exact profile response fields are not supplied and must not be invented.

### RFADD-C16 — typed result and follow-up integrity

Layer: client result handling plus genuine recorded result. References:
ADD/Authentic capture and durable representation; GUARDED/Public payload fields;
DB §§5.2–5.3; AS UX-06.
Inputs: genuine SUCCESS2 result; renderer-only fabricated success; foreign order or
portion IDs; reversed added ID order; missing details; envelope/business code mismatch;
matching recorded rejection. Expected: real success has common committed envelope and
food.order.added business result with exact R0/order revision 1 and [P1,P2].
Foreign/missing/mismatched/rejected data yields no follow-up or new operation.
Rendering alone cannot prove revision/settlement or dispatch anything. M04 required
for actual result/custody bindings; no guessed result-wire fields.

## Quotation structure and arithmetic

### RFADD-S01 — domain-separated quotation identity

Layer: common identity. References: CAP/Shared public facts; ADD/Authentic capture.
Inputs/actions: P1/publication, same again, P2/same publication, P1/replacement
publication. Expected respectively 0b6fbc52-b877-d949-761b-0b03dc1735ea, same,
e34a1e8a-869c-66ed-58b0-082087493296, and 001525bf-978c-e8da-a764-0c1f05918e67.
Use the exact published UTF-8 domain string, first 32 lowercase digest digits and
8-4-4-4-12 grouping. These identities confer no authority and do not reuse a routed
snapshot identity.

### RFADD-S02 — finite activity/channel matrix

Layer: common structure. References: CAP/Shared public facts; ACT/Current authority.
Inputs: both RESTAURANT and CAFE crossed with DINE_IN/COUNTER/TAKEAWAY/DELIVERY,
8 combinations; separately CLOTHING and SUPERMARKET, and unknown enum text.
Expected: all 8 FOOD combinations are structurally representable; other activities/
unknown names refuse. None of the 8 grants applied branch activity or employee access.

### RFADD-S03 — positive scalar and precision endpoints

Layer: common structure. References: CAP/Shared public facts; DB §2.1.
Inputs: recipe/output/ingredient definition revisions 1 and 9,223,372,036,854,775,807;
then 0/−1. Quantity scaled 1 and Long maximum, scale 0 and 6, then scaled 0/−1 or
scale −1/7. Expected: in-range positive facts with consistent dimensional arithmetic
are valid shapes; nonpositive/unsupported/out-of-range facts refuse, without rounding.

### RFADD-S04 — exact yield/serving dimensions

Layer: common structure. References: CAP/Shared public facts; CAT §6; AS CAT-03, CAT-08.
Inputs: base recipe; equivalent yield and portion quantities both 1,000,000/scale 6
in the serving unit; separately mismatched serving unit or yield/portion scale.
Expected: base required amounts per portion are exactly bread 1, meat components
100 and 50 g. Equivalent scale-6 ratio 1 retains those values. Mismatched unit/scale
refuses; no unit alias or universal dimension conversion.

### RFADD-S05 — inexact division refuses

Layer: common structure. References: CAP/Shared public facts; DB §2.1; AS CAT-03.
Input: yield 3 serving units, portion 1, one bread component quantityPerYield 1 at
scale 0, supplied requiredBaseQuantity 0 or 1. Expected: exact requirement is 1/3,
not representable at that stock scale. Both approximations refuse; no truncation,
round-up, zero ingredient or accepting partial recipe.

### RFADD-S06 — wide intermediate with representable result

Layer: common exact arithmetic. References: CAP/Shared public facts; DB §2.1.
Input: same unit/scale, yield=Long maximum, portion=Long maximum, ingredient
quantityPerYield=Long maximum, requiredBaseQuantity=Long maximum.
Expected: exact (M×M)/M=M=9,223,372,036,854,775,807, a valid structural quantity.
Do not reject solely because an uncancelled 64-bit multiplication would overflow.
This is an arithmetic fixture, not a billable production order.

### RFADD-S07 — unrepresentable final amount refuses

Layer: common exact arithmetic. References: CAP/Shared public facts; DB §2.1.
Input: yield 1, portion 2, ingredient quantityPerYield=Long maximum; candidate
requiredBaseQuantity is wrapped, zero or Long maximum.
Expected: exact final 18,446,744,073,709,551,614 exceeds signed Long. Refuse every
substitute before any source/stock/money write.

### RFADD-S08 — ingredient component bounds and shared SKU

Layer: common structure plus immutable verification. References: CAP/Shared public
facts; ORIG/Immutable recipe facts; AS CAT-08.
Inputs: 1 and 16 distinct component IDs; 0/17 components; duplicated componentId;
base 100 g/50 g meat components sharing meatSku. Expected: 1/16 are valid shapes,
0/17/duplicate identities refuse. Shared SKU is valid and retains both components in
their order, with 150 g total per serving and 300 g for A. Never collapse components.

### RFADD-S09 — modifier bounds and uniqueness

Layer: common structure. References: CAP/Shared public facts; ORIG/Immutable recipe facts.
Inputs: 0 and 16 unique modifier UUIDs; 17; duplicate modifier UUID; a permutation
of 2 unique modifiers. Expected: 0/16/permutation are valid ordered shapes; 17 and
duplicate refuse. Authentic selected-option membership remains a separate M03 check.

### RFADD-S10 — signed symbolic route keys

Layer: common structure/source comparison. References: CAP/Shared public facts;
ORIG/Immutable recipe facts; ADD/Later physical ingress.
Inputs: 1/4 unique symbolic UUID route keys; 0/5/duplicate keys. Expected: 1/4 are
valid structural sets in their signed order; 0/5/duplicate refuse. No warehouse,
station, branch route revision or execution grant is synthesized from a symbolic key.

### RFADD-S11 — reference bounds and kind/ID uniqueness

Layer: common structure. References: CAP/Shared public facts; WIRE/Immutable quotation;
ORIG/Immutable recipe facts.
Inputs: 2/32 unique kind/ID pairs, with one FOOD publication; 1/33; repeated same
kind/ID. Expected: 2/32 are valid reference shapes; 1/33/duplicate refuse. Extra
catalog references do not pass complete selected-SKU membership just because their
shape is valid. Authentic base needs exactly the 3 selected SKU publications plus FOOD.

### RFADD-S12 — reference kind/key/producer rules

Layer: common structure and immutable-source checks. References: CAP/Shared public
facts; WIRE/Immutable quotation; ORIG/Immutable recipe facts.
Inputs: zero/two FOOD refs; wrong selected FOOD publication ID; missing signing key
or original operation on FOOD; catalog signing key absent, catalog operation nonnull,
catalog generation 0; unexpected reference kind; digest not 64 lowercase hex.
Expected: each invalid reference refuses. Valid catalog operationId is emitted null;
FOOD producer operation is literal. A syntactically valid digest/author/key never
substitutes for actual stored bytes, signature trust or genuine producer custody.

### RFADD-S13 — description length/control/Unicode

Layer: common structure. References: CAP/Shared public facts; DB §2.1.
Inputs: ASCII a repeated 323 and 324; a repeated 321 plus U+1F642 (323 Kotlin UTF-16
characters), a repeated 322 plus U+1F642 (324); empty/all spaces; NUL/tab/DEL;
literal " Burger ". Expected: lengths 323 are valid, 324/blank/control/invalid
surrogate refuse. " Burger " stays exactly that string; no trimming or code-point
count replacing Kotlin character length.

### RFADD-S14 — signed-publication string byte boundary

Layer: common string/Unicode structure. References: CAP/Shared public facts;
WIRE/Recipe publication signature boundary.
Inputs: nonempty ASCII shape strings of 1/16,384/16,385 UTF-8 bytes; U+1F642 repeated
4,096 (16,384 bytes) and 4,097 (16,388); empty string and lone surrogate.
Expected: supported nonempty bounded valid-Unicode strings meet the string bound;
oversize/empty/invalid Unicode refuse. These strings supply no canonical recipe or
valid signature. Genuine source verification rejects them; crypto uses the separately
frozen signed wrapper and published signature domain, not a fixture-specific prefix.

### RFADD-S15 — reference generation is not definition revision

Layer: public wire/immutable-source comparison. References: WIRE/Immutable quotation;
ORIG/Immutable recipe facts; DB §10.
Input: explicit fixture recipe definition 2, output SKU definition 3, ingredient
definition 4, each immutable row generation 1. Expected: quotations retain 2/3/4;
source reference revision remains 1, with no second invented generation field.
Changing a reference to 2/3/4 does not alias the original row. Actual distinct-revision
custody remains UNBOUND M06 until a separately frozen genuine binding exists.

## Authentic preparation and literal originals

### RFADD-Q01 — route-free capture from authentic installed sources

Layer: real quotation source within a normal native source loan. References:
CAP/Authentic installed-source preparation; OK; ADD/Authentic capture; AS KIT-01.
Input/action: A, authentic selected current recipe/publications/cursor/pricing,
with no applicable route/warehouse/station/kitchen delivery. Expected: complete
preparation and ordered Q1/Q2; exact 22,000 price/provenance, three distinct SKU
publications, three ordered ingredient components per quotation. ZERO and no saved
business row from preparation alone. UNBOUND M02/M03/M06; an in-memory DTO is insufficient.

### RFADD-Q02 — ordinary source absence/incompatibility

Layer: genuine source preparation and Master refusal. References:
CAP/Authentic installed-source preparation; ADD/Authentic capture.
Inputs: separately absent cursor, current recipe, matching immutable publication,
selected output/pricing/ingredient SKU, required choice/modifier or price; wrong
catalog/recipe/SKU revision, dimensional tracking facts or line grouping.
Expected: for well-typed input the preparation returns null/no valid batch;
durable Add refuses without partial quote/zero price, REFUSE. Bad constructors may
refuse earlier. Missing physical routing alone is Q01, not this refusal.
UNBOUND M02/M03/M06; do not invent a missing public Master rejection code.

### RFADD-Q03 — corruption/signature/I/O/lifetime failure remains failure

Layer: real source/persistence. References: CAP/Authentic installed-source preparation;
ORIG/Separate source verification port; ADD/Authentic capture; AS REL-10.
Inputs: changed signed payload byte, wrong company/key trust, corrupt stored digest/
publication, injected I/O failure or loan invalidation at each source boundary.
Expected: throw/refuse as a failure, never normal nullable absence or available
default; REFUSE. Retained evidence stays untouched. UNBOUND M02/M03/M07.

### RFADD-Q04 — frozen capture and loan lifetime

Layer: actual preparation source and pure quote. References:
CAP/Authentic installed-source preparation; ORIG/Literal-original capture and economics;
AS TAX-03, PRC-01.
Action: prepare A at T0; finish the supplied loan; mutate caller selection/modifier/
ingredient lists and current recipe/price data; quote the saved preparation using the
original time/batch input. Expected: original ordered selections, notes, Q1/Q2,
ingredient amounts and 22,000 remain exact; no source read after loan completion.
A genuinely new T1 capture yields 28,000. UNBOUND M02/M03; never supply a borrowed view.

### RFADD-Q05 — complete immutable selected membership

Layer: actual immutable verification. References: ORIG/Immutable recipe facts;
ADD/Original ownership and reads; AS KIT-09, CAT-08.
Input: authentic base quotation, then independently tamper output/pricing/SKU/
definition revision, choice, ordered modifier/ingredient/route facts, required amount,
canonical signature bytes or publication generation/digest/author/key/producer.
Remove any selected reference or add an unrelated one.
Expected: every mismatch refuses read-only verification. Base validates exactly the
3-SKU union and both distinct meat components; no alias, current-source repair,
signature-only acceptance or business write. UNBOUND M02/M03/M06.

### RFADD-Q06 — literal original time and price

Layer: actual original quotation/source verification. References:
ORIG/Literal-original capture and economics; OP §3; CAT §3; AS TAX-01–03, PRC-01.
Action: save A at T0, activate T1 price 14,000 and replacement current recipe/catalog,
then verify the original through its literal recorded sources.
Expected: original unit 11,000, payable 22,000, original recipe/publication/cursor/
policy/provenance stay exact. Current route/stock/kitchen support is irrelevant.
Removing/corrupting an original row refuses; it never recreates a 28,000 substitute.
UNBOUND M02/M03/M06.

### RFADD-Q07 — source verification is not saved-operation custody

Layer: native literal-original saved Add verifier. References:
ORIG/Verification boundaries; ADD/Original ownership and reads; ACT/Original evidence;
DB §§5.2, 8; AS REL-04, REL-09.
Input/action: authentic successful Add original; retain correct recipe crypto/DTO,
but remove one order/portion/batch/sidecar prior row, original producer/native join,
claim/result/resource, or earlier applied-activity activation original.
Expected: original Add verification refuses without repair even if standalone
signature/source checks succeed. Complete verification closes every actual write,
prior row, claim, result and source/native ownership with ZERO. UNBOUND M02/M03/M04.

### RFADD-Q08 — original pricing engine, tax and grouped quantity

Layer: genuine quotation preparation/original verification. References:
CAP/Authentic installed-source preparation; ORIG/Literal-original capture and economics;
OP §§3, 10; CAT §3; AS PRC-01, TAX-04.
Inputs: separately frozen genuine source bindings for tier threshold 2, unit 12,000
below it and 11,000 at it; A shared line versus two independent one-serving lines.
Also two genuine FOOD prices, inclusive 11,400 and exclusive net 10,000 at an
illustrative 14%, with all charges/discounts zero.
Expected: grouped 22,000 versus independent 24,000; mixed tax net 20,000, tax 2,800,
payable 22,800. Capture and literal-original verification agree exactly across
devices/retries. No new pricing algorithm/rounding/partial-price fallback.
UNBOUND M03/M06; no invented signed second-product or policy fixture.

## Durable production Add and recovery

### RFADD-P01 — authentic authorized unpaid Add

Layer: real application→protected Master→durable production storage, both in-process
and admitted RPC. References: ADD/Compatibility and Authentic capture; OK; OP §§5, 6;
DB §§5.2, 8; AS KIT-01, REL-01, REL-04.
Input/action: genuine R0/activity/session/device/permission/catalog/pricing with A,
no kitchen/routing support. Expected: SUCCESS2 only after durable settlement; added
IDs [P1,P2], original actor/operation, exact resources and immutable memberships.
Read/reopen gives the same 22,000, bread 10, meat 1,500 g, inventory value 20,000,
no dispatch/payment. UNBOUND M01–M04/M06.

### RFADD-P02 — distinct CAFE and service variants

Layer: genuine production admission/save. References: ACT/Current authority;
ADD/Compatibility; OP §6; AS TAX-06.
Inputs: independently provisioned exact CAFE and RESTAURANT applied activity, each
with four declared FOOD channels and valid literal service reference; all pricing
contexts explicitly 11,000 and charges/tax zero. Expected: all 8 authorized cases
produce SUCCESS2, preserving exact activity/channel/service/notes. Enabling only CAFE
cannot authorize RESTAURANT and vice versa. UNBOUND M01–M04/M06.

### RFADD-P03 — each missing physical prerequisite alone and together

Layer: production save. References: OK; ADD/Authentic capture; CAP/Authentic preparation.
Inputs: R0/A with authentic catalog/authority, separately absent applicable branch
route, warehouse, station, kitchen delivery, then all four absent.
Expected: each is SUCCESS2; no accepting source defaults and ZERO. Selected recipe/
price/source incompatibility remains a Q02 refusal. UNBOUND M01–M04/M06.

### RFADD-P04 — current employee/session/device/permission

Layer: actual Master authorization. References: ADD/Compatibility; ACT/Current authority;
OP §2; CAT §1; DB §5.4; AS OWN-01, OWN-02, CFG-05.
Inputs: A with disabled owner, expired/revoked session, unadmitted/revoked device,
missing/denied applicable Add permission, wrong authenticated branch, or central/
device identity without branch employee session. Expected: current refusal, REFUSE;
no forged actor/branch and no leaked other-owner check/source details. An activity
profile/cached UI grant cannot replace these prerequisites. UNBOUND M02/M03.

### RFADD-P05 — authentic applied activity unavailable or corrupt

Layer: actual Master writer/resource admission. References: ACT/Current authority;
GUARDED/Observable behavior; ADD/Compatibility; OK; AS CFG-05.
Inputs: absent applied state; applied empty state; other activity only; untrusted
evidence; valid company publication not applied at this branch; separately corrupt/
inconsistent retained activation evidence.
Expected: ordinary unavailable cases yield exact nonrecording CURRENT_SOURCE_UNAVAILABLE
after current authorization/resource admission, NONRECORDING. Observations remain
distinct; corrupt evidence is a failure, never interpreted as absence or repaired.
A missed notification or preview/profile success cannot authorize save. UNBOUND M02/M03.

### RFADD-P06 — exact owner/version/open-unpaid state

Layer: actual protected writer. References: ADD/Compatibility; OP §§2, 5, 9;
DB §§4.4, 5.4; AS OWN-03, OWN-05.
Inputs: other owner's order; foreign company/branch order; expected order revision
1 against R0=0; stale catalog 39 against 40; closed/cancelled/paid/collection-locked
or pending-handoff order. Expected: refuse each fresh Add with REFUSE; preserve all
earlier batches/portions/owner/payment evidence. No caller revision or direct endpoint
bypasses authoritative state. UNBOUND M02–M04.

### RFADD-P07 — revocation serialized with settlement

Layer: genuine concurrent protected commands/native writer. References:
ACT/Current authority; ADD/Compatibility; CAT §1; DB §5.2; AS CFG-05, REL-10.
Actions: race A with separately authorized employee/session/device/permission
revocation, using two finite schedules: revocation settles before Add final checks;
Add settles before revocation.
Expected first: REFUSE, no Add business mutation. Expected second: exactly SUCCESS2
then revocation prevents fresh further Add; original facts remain intact. No outcome
uses stale UI/cache/notification ACK as authority. Original disclosure after revoked
recovery/read permission is D02, not an assumed result here. UNBOUND M02/M03/M07.

### RFADD-P08 — different operations competing on one revision

Layer: production concurrent Master writer/RPC. References: OP §5; DB §§2.3, 5.2;
AS OWN-05, REL-10.
Input: two fresh distinct operation IDs, same authorized owner/session/R0 revision 0,
each adding its own two distinct portions at 11,000. Expected: exactly one SUCCESS2,
order revision 1, one batch/two quotations/two portions/22,000 and ZERO; loser has
revision conflict/refusal and no prefix. Use concurrent requests from one actual
authorized session; do not invent an extra interactive-session grant. UNBOUND M02–M04/M07.

### RFADD-P09 — identical sequential/concurrent duplicate

Layer: actual writer/durable identity/RPC. References: OP §5; ADD/Authentic capture;
ACT/Original evidence; DB §5.2; AS REL-04.
Action: deliver exact same A/operation/actor twice, both sequentially and concurrently.
Expected: one SUCCESS2 only; all responses/recovery identify the same original result,
revision 1, batch/Q1/Q2/P1/P2, actor/digest and 22,000. No second claim/business effect,
rekey or doubled outbox business event. UNBOUND M02–M04/M07.

### RFADD-P10 — same operation with changed actor/payload

Layer: actual Master identity and authorized recovery. References: DB §§5.1–5.4;
ADD/Compatibility; OP §2; AS OWN-02, OWN-03.
Action: commit A, then reuse its ID with quantity 2, different portion/order IDs,
changed form/discriminator, or another employee as originating actor.
Expected: conflict/access refusal without adopting/reexecuting the original; stored
SUCCESS2 remains byte/fact identical. Another account cannot acquire original access
through an operation ID alone. UNBOUND M02–M04.

### RFADD-P11 — lost response and changed current price

Layer: genuine RPC loss/retry/native recovery. References: ADD/Authentic capture;
ORIG/Literal-original economics; OP §5; AS REL-04, TAX-03, UX-06.
Action: commit A at T0, discard response, activate T1 price 14,000, reconnect and
lookup/retry the original operation under an authorized recovery session.
Expected: original SUCCESS2/22,000, same recorded actor, batch/Q1/Q2/P1/P2/revision 1
and ZERO. No new operation, batch, quote, portion or 28,000 reprice. Current missing
activity/kitchen sources alone do not erase a permitted original. UNBOUND M02–M04/M07.

### RFADD-P12 — finite atomic fault cuts, including eighteen writes

Layer: actual production transaction/native durable fault adapter. References:
ADD/Authentic capture; DB §§5.2, 8; AS REL-10.
Inputs/actions: A and eightRequest. Inject failure before settlement; before/after
each of the 6 or 18 FOOD aggregate writes inside the transaction; before claims,
result, audit/outbox/resource closure and final commit. Restart and inspect.
Expected for every precommit cut: no committed prefix, no orphan, unchanged R0,
zero added batch/sidecar/portion/result/claim and ZERO. Success at 8 writes the complete
18-row FOOD set and exact 88,000. Failure after durable commit before response recovers
SUCCESS2/SUCCESS8 unchanged. Missing native cut adapters are UNBOUND M02/M04/M07.

### RFADD-P13 — client cancellation does not invent business rollback

Layer: production lifecycle/cancellation/operation recovery. References:
OD/Test-design separation; ADD/Authentic capture; DB §§5.2–5.3; AS UX-06.
Schedules: cancel before dispatch (0 new rows, ZERO); cancel after durable commit
before client receives response (exact SUCCESS2 persists); cancel while an actual
request is unresolved (original lookup must resolve either complete SUCCESS2 or
no committed Add, never a prefix).
Expected: preserve original operation/actor/recovery status; no automatic second Add,
order cancellation, stock release/refund or fictional response. In-flight outcome is
measured at its actual settlement boundary. UNBOUND M02/M04/M07.

### RFADD-P14 — terminate/restart and original native custody

Layer: actual process termination/native store/service lifecycle. References:
ADD/Original ownership; OP §5; DB §8; AS REL-04, REL-07, REL-10.
Schedules: terminate before transaction commit; after commit before response; reopen
the same still-active Master role. Expected: first has no committed prefix/zero new
rows; second recovers exact SUCCESS2 and durable original joins/resources/outbox.
No borrowed history loan, accepting native cleanup default, new writer appointment or
automatic physical dispatch. Mobile variants must exercise actual force-stop/reopen.
UNBOUND M02–M04/M07.

### RFADD-P15 — unpaid pre-send cancellation retains quotation economics

Layer: genuine saved Add then existing authorized cancellation workflow. References:
ADD/Original ownership and reads; OP §§5, 7; AS KIT-03, KIT-09.
Action: SUCCESS2 then cancel P1 before send under actual owner/current version.
Expected: P1 no longer active unsent work; P2 remains one active serving payable
11,000. Both immutable quotations and original 22,000 batch/price/recipe/provenance
remain exact, linked to their original Add. ZERO; no stock restoration, refund or
extra issue. The existing cancellation wire/state/result binding must be supplied
under M04, not guessed or expanded into before-start issue restoration work.

### RFADD-P16 — new Add uses new price without rewriting old lines

Layer: actual production Add/current and original reads. References: ADD/Authentic
capture; OP §3; CAT §3; AS TAX-01–03, PRC-01.
Action: SUCCESS2 at T0, activate company revision 6/T1; issue secondRequest with the
distinct second operation and explicit new line P3.
Expected: order 1→2, new batch/Q3/Q4/P3/P4 for 28,000; old batch/Q1/Q2/P1/P2 remains
22,000; total 50,000. Two real Add originals, four distinct portions/sidecars and
ZERO. Stale branch revision-5 override cannot restore 11,000 for the new line.
UNBOUND M01–M04/M06.

### RFADD-P17 — genuine grouped/tax production prices

Layer: actual Master pricing/persistence/RPC, not reducer-only. References:
Q08; OP §10; CAT §3; AS PRC-01, TAX-04.
Input/action: use the separately frozen authentic tier and two-price fixtures of Q08.
Expected durable customer amounts: 22,000 shared two-serving line; 24,000 independent
one-serving lines; mixed tax net 20,000/tax 2,800/payable 22,800. Actual price-batch
bytes/provenance/original reads preserve exact allocations; ZERO. UNBOUND M03/M04/M06.

### RFADD-P18 — local operation with central outage or Master disconnect

Layer: actual app/native Master/local transport. References: OD/local scope;
OP §5; CAT §8; DB §5.2; AS REL-01, REL-03, UX-06.
Inputs/actions: central/standby/printer unavailable while local Master is healthy;
then separate client disconnected from Master after staging.
Expected healthy local case: SUCCESS2 without cloud/provider/printer wait. Disconnected
client preserves exact private pending intent but cannot claim branch settlement;
reconnect recovers/resubmits same original safely. No independent client write to
Master business state or substituted central service. UNBOUND M01–M04/M07.

### RFADD-P19 — supported coherent backup restore

Layer: actual supported backup/restore/native originals. References:
ADD/Verification obligations; DB §§8, 10; AS REL-09.
Action: take supported coherent cut after SUCCESS2, restore into a qualified
non-authoritative target, verify scope/schema/key/custody then activate only through
the existing qualified authority process; establish current sessions appropriately.
Expected: exact source/sidecar/portion/order/batch/actor/claims/result/resources/audit/
outbox and 22,000 recover without reexecuting Add or physical work. No stale bearer
token resurrection. Missing original/source/claim coverage refuses/discloses gaps
without repair. UNBOUND M02–M04/M07; no live database copy or central test is substituted.

### RFADD-P20 — actual own-check UX and blocked capability

Layer: genuine application/read/RPC workflow. References:
ADD/Original ownership and reads; CAT §8; AS OWN-03, UX-05, UX-06.
Action: perform SUCCESS2, open owner check on the actual current authorized read path,
switch Arabic/English/touch/keyboard presentation and reopen after lost response.
Expected: exact description, quantity 2, item/seat notes, NOT_SENT preparation and
22,000 commercial amount; clearly saved unpaid work and blocked kitchen capability.
No recipe/signature/warehouse/stock/cost internals leak into ordinary own-check detail.
No rendering/navigation dispatches Send or collection. UNBOUND M01–M04.

### RFADD-P21 — genuine old originals and fresh old route-less refusal

Layer: actual compatibility/persistence/original recovery. References:
ADD/Compatibility; ACT/Original evidence and compatibility; GUARDED/Additive representation;
DB §10; AS REL-08.
Input/action: genuine retained form1/form2 routed originals and pending intent, then
fresh route-less legacy attempts after installing the new Add profile.
Expected: old schemas/bytes/op IDs/digests/actor/result remain unchanged and readable
under their old rules, without retroactive new activity proof. Fresh old route-less
requests retain their old refusal; new profile/source support never makes them valid.
Fresh legacy routes cannot bypass current activity restrictions. UNBOUND M02–M04;
old originals may not be invented from new format data.

## Complete reads and saved-original integrity

### RFADD-R01 — exact current and historical memberships

Layer: actual complete current/history reads. References:
ADD/Original ownership and reads; ORIG/Immutable recipe facts; DB §6.
Input/action: SUCCESS2, current read and authorized historic/original read after new
pricing/recipe activation. Expected: exactly R0/P1/P2/Q1/Q2/one original price batch,
exact ordered selected/price membership and producer/actor references; 22,000.
No orphan or partial sidecar is accepted. Source verification plus DTO existence
does not suffice for native custody. UNBOUND M02–M04/M06.

### RFADD-R02 — protected read paths and cache revocation

Layer: genuine list/direct-ID/subscription/cache/RPC. References:
OP §2; CAT §§1–2; DB §6; AS OWN-01–03, OWN-07, CFG-05–07.
Actions: owner reads own saved check; other employee/wrong branch/company tries all
paths; kitchen/courier service opens only its legitimate assigned projection;
activate current sensitive read/session revocation and repull/reopen.
Expected: authoritative scope/field protection across every path, no recipe/signature/
warehouse/stock/cost leakage in ordinary check detail, private cursors/caches invalidated
on current authority change. Notification ACK grants nothing. Original nonmonetary
recovery disclosure after revoked permission remains D02. UNBOUND M02–M04.

### RFADD-R03 — finite retained-join corruption

Layer: actual persisted read/original verifier. References:
ADD/Original ownership and reads; ORIG/Immutable recipe facts; DB §§2.2, 8.
Mutations, one per case: remove Q1; redirect P1→Q2; Q1 foreign order/batch; wrong
selection/recipe/ingredient/price member; reordered quoted/price batch members;
order lacks P2; extra unrelated sidecar; mismatched original operation/actor.
Expected: complete read/original verification refuses without rewrite, partial
display-as-valid or physical effects. Prior valid originals remain preserved.
Use only disposable synthetic corruption copies. UNBOUND M02–M04/M07.

### RFADD-R04 — original activity is literal, not today's profile

Layer: actual protected Add original verification. References:
ACT/Original evidence and compatibility; ADD/Original ownership;
ORIG/Literal-original capture; AS CFG-05, REL-09.
Action: verify SUCCESS2 through its original applied RESTAURANT/CAFE evidence and
complete earlier activation original, while today's activity evidence is absent or
different. Expected: exact original authority closure uses original rows/claims/
producer, never current configuration or client certificate. Removing an original
activation row/claim refuses without repair. Fresh work still requires today's
authority; D01 covers undecided disable/draining policy. UNBOUND M02–M04.

### RFADD-R05 — every write/prior row/claim/result/native resource closes

Layer: actual original/native producer verification. References:
ADD/Original ownership and reads; ORIG/Verification boundaries;
DB §§5.2, 8; AS REL-04, REL-09.
Input/action: complete SUCCESS2 and SUCCESS8 original, then one missing/foreign
write, previous order row, claim, result, admitted protected resource, original loan
ownership or native cleanup/custody fact.
Expected: complete originals prove all 6/18 FOOD writes plus actual non-FOOD closure,
prior R0, literal activity/catalog/recipe/SKU/signing/pricing sources, actor/result,
ZERO. Each missing/foreign fact refuses without accepting historical/native defaults.
UNBOUND M02–M04/M07; cryptographic comparison alone cannot pass this case.

### RFADD-R06 — same-cut whole-order kitchen summary beyond page

Layer: actual indexed bounded read/RPC with authoritative complete summary.
References: ADD/Original ownership and reads; DB §6; CAT §8; AS OWN-07.
Input/action: SUCCESS8, read page size 2 at one consistent authorized order cut.
Expected: page shows its exact 2 portions, but summary counts all 8 NOT_SENT unbound
portions and serving quantity 8, not 2; total commercial payable 88,000, tasks/issues/
reservations 0, kitchen capability blocked. Remaining pages/cursor stay at that cut;
unsupported unbound work beyond the first page cannot disappear from collection
guards. UNBOUND M01–M04; no guessed summary-wire fields.

## Physical-ingress compatibility boundaries

These cases preserve obligations at the boundary of the saved Add. They do not
claim complete Send/collection/payment/handoff implementation or expand this increment
to the paused before-start restoration design.

### RFADD-B01 — blocked normalized Send before any binding/effect

Layer: actual protected normalized Send from saved unbound check.
References: OK; ADD/Later physical ingress; ACT/Drafts and kitchen capability;
OP §6.1; AS KIT-01.
Input/action: SUCCESS2; direct Master/RPC Send [P1,P2] with applicable support/routing
absent, regardless of enabled UI/cached profile/preview.
Expected: refusal before binding, reservation, issue, task/delivery or money effect;
original Q1/Q2/22,000 and bread 10/meat 1,500/value 20,000 unchanged.
UNBOUND M02–M05; no fake compatible routed snapshot.

### RFADD-B02 — whole-order collection blocks hidden or mixed unbound work

Layer: actual BeginCollection admission before binding/reservation/money lock.
References: ADD/Later physical ingress; ACT/Drafts and kitchen capability;
OP §§6.1, 8, 9; AS KIT-15, STK-08.
Inputs: SUCCESS8 with page size 2 and unsupported unbound P8; separately a genuine
mixed routed/unbound order with one unsupported unsent portion.
Expected: the whole order refuses before any partial binding/reservation/issue/task/
money lock/attempt. All original quotations/prices remain exact. Mixed fixture and
actual whole-order path are UNBOUND M02–M05, not fabricated from a DTO.

### RFADD-B03 — full ingredient shortage blocks physical ingress atomically

Layer: actual Send/BeginCollection boundary. References:
ADD/Later physical ingress; OP §§6.1, 8; DB §4.5; AS STK-01–02, KIT-11, PRC-04.
Input: saved A, genuine current routing/support, available bread 1, meat 1,500 g,
no existing reservations; selected two servings need bread 2/meat 300 g.
Expected: bread shortage exactly 1, meat shortage 0; whole Send/collection refuses
before any binding/reservation/issue/task/lock. Bread remains 1/meat 1,500, no negative
stock or hidden partial one-serving send. A smaller explicit new request is distinct.
UNBOUND M02–M05; shortage wire mapping must be real and permission-scoped.

### RFADD-B04 — compatible later Send preserves saved facts and economics

Layer: genuine routed binding/normalized Send compatibility, required boundary fixture.
References: ADD/Later physical ingress; OP §6.1; AS KIT-01, KIT-02, KIT-09.
Input/action: SUCCESS2; same still-applicable original recipe, genuine current route
to one required station and stock baseline; Send [P1,P2].
Expected: bindings add only actual route/warehouse/station facts; immutable Q1/Q2,
raw selection and 22,000 remain unchanged. Bread becomes 8/meat 1,200 g, carrying
value 16,000; issued cost 4,000; two durable required station tasks, one set of
ingredient issues. Duplicate original Send repeats no issue/task.
UNBOUND M05: no compatible routed snapshot/allocation/native producer fixture is
provided here; this positive boundary must not be reported passing from Add code alone.

### RFADD-B05 — collection binds/reserves once while staying NOT_SENT

Layer: genuine whole-order BeginCollection compatibility. References:
ADD/Later physical ingress; OP §§6.1, 8, 9; AS KIT-15.
Input/action: SUCCESS2 with genuine current compatible routing/support and stock;
begin whole-order collection.
Expected: both unbound portions bind atomically; preparation revision 0→1, storage
revision 1→2, still NOT_SENT, no issue/tasks. Reserve bread 2/meat 300 g before locking
22,000. Physical bread 10/meat 1,500/value 20,000; available bread 8/meat 1,200.
No collection/attempt/cash/sale merely from BeginCollection. UNBOUND M02–M05;
mixed routed/unbound variant must reserve every unsent member at one cut.

### RFADD-B06 — reserved allocation cannot switch route or reprice

Layer: existing reserved Send compatibility, required boundary fixture.
References: ADD/Later physical ingress; OP §6.1; AS KIT-12, KIT-15, TAX-03.
Input/action: genuine B05 reservation/paid-unsent binding; change current route to
another warehouse and current unit price to 14,000; invoke actual SendReserved.
Expected: original pinned warehouse/allocation and 22,000 remain exact; recognize
own reservation, issue once to bread 8/meat 1,200 and retain original quotations.
Never select another warehouse/route or create a new price/batch. UNBOUND M05;
a fabricated paid/reserved record is insufficient.

### RFADD-B07 — existing paid/unknown originals are not automatic rollback

Layer: actual original recovery/boundary availability. References:
ADD/Later physical ingress; ACT/Original evidence; OP §§6.1, 9; AS STK-08, PAY-04, UX-06.
Input: genuine existing paid-unsent or outcome-unknown collection original with pinned
bread 2/meat 300 reservation/22,000 obligation, then unavailable current kitchen/
route support. Expected: original evidence/actor/allocation/price and unresolved
status remain intact; no fabricated refund, release, cancellation, reprice or rollback.
Fresh unsupported ingress refuses separately. Original read/recovery access after
revoked permission remains D02. UNBOUND M05; no invented payment attestation or fixture.

## Explicit unresolved policy cases

### RFADD-D01 — branch activity/channel disable and existing checks

Layer: owner behavior decision, UNDECIDED. References: OK/preserved questions;
ACT/Explicitly unresolved policy; ADD/Original ownership.
Question: what restrictions or draining apply to already-existing unpaid unsent checks
after activity/channel disable/replacement? Fixed invariants: preserve committed
quotations/economics/original actors, enforce current protected authority for fresh
operations and never infer automatic stock release/refund/reassignment.
No expected allow/deny/drain policy is fabricated. These scenarios are not passes.

### RFADD-D02 — nonmonetary original-result disclosure after revocation

Layer: owner behavior decision, UNDECIDED. References: OK/preserved questions;
ACT/Explicitly unresolved policy; DB §5.3.
Question: which current explicitly scoped route, if any, lets an owner/supervisor obtain
a nonmonetary original Add result after read/recovery/permission/session revocation?
Fixed invariants: no fresh-work authority from an old result, no unrelated sensitive
data leakage, preserve original actor/custody and no automatic business rollback.
Do not infer universal access or universal denial from Add permission removal.
No passing original-access claim is possible until the explicit policy is supplied.

## Required execution variants and evidence

Native Master/storage/original-loan matrix (each row also exercises that platform's
protected in-process host UI; the RPC client is a separate admitted application):

| Variant | Native Master | Admitted RPC client | Required lifecycle |
| --- | --- | --- | --- |
| V01 | Windows | Android | process termination/reopen; durable store and native ownership |
| V02 | macOS | iPhone | process termination/reopen; durable store and native ownership |
| V03 | Android | iPad | foreground/background/lock, force-stop and reopen under actual role |
| V04 | iPhone | Windows | foreground/background/lock, force-stop and reopen under actual role |
| V05 | iPad | macOS | foreground/background/lock, force-stop and reopen under actual role |

Run P01/P04/P05/P07/P09/P11/P12/P14/R01/R03/R05/B01/B02/B03 against all five
native Master rows, with actual production storage and native original-source custody.
Run codec goldens through each supported common target and the admitted RPC codec;
cross-device values and recorded facts must match exactly. If a platform/role is not
available, record NOT_RUN/UNBOUND explicitly. A JVM test is not an Apple/native pass.

Finite network/failure matrix: healthy local link with central offline; client link
lost before dispatch; duplicate delivery during one genuine authorized session;
response loss after commit; local reconnect; precommit I/O/storage failure; aftercommit
process termination; unsupported profile/version; actual supported backup restore.
Only the platform's actual behavior/evidence establishes its result.

For every executed case record frozen identity, actual tested source/dependency/schema
revision, genuine fixture binding version, platform/master/client roles, network/failure
schedule, protected admission/native-original evidence, observed business documents/
quantities/money, actual recorded result and PASS/FAIL/UNBOUND/NOT_RUN. Preserve failed
and earlier expected results. Public DTO/codec/source tests cannot substitute for
production persistence/RPC/native workflow evidence. Owner hands-on/device acceptance
remains separate; central implementation and verification remain held.
