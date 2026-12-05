# Frozen cases — food-original-quotation-resources-v1

Requirement aliases are defined in [README.md](README.md). FQR-001–008 are
**NOT_RUN**, layer: actual same-module commonMain structural resource boundaries.
FQR-N001 is **UNBOUND**, layer: genuine production loader/source/native union.
No application execution, tested revision or platform result is recorded here.

## Fixed inputs and independent exact sets

Incorporate unchanged `U(n)`, `q(unit,scaled,scale)`, Q, D, exact 1533-byte signed
string S, original references `[C28,F5,C27]`, routing A/B and their references
from [routing values v2](../food-routing-preparation-values-v2/cases.md#fixed-fixture-q-and-independently-calculated-expectations).
`U(n)` is exactly `70000000-0000-4000-8000-` followed by decimal n padded to
twelve digits. Incorporate directly specified A0/B0/A1 from
[correspondence v1](../food-original-routing-correspondence-v1/cases.md#incorporated-fixed-inputs-and-notation),
and Q1/Q2, A2, selections S1/S2, P0/P1, sidecar/portion/batch envelopes and
PS1/PS2/T from [membership v1](../food-original-quotation-membership-v1/cases.md#fixed-inputs-and-independent-expectations).
Construct candidates directly from these frozen fields; neither projection nor
resource derivation supplies an expected result.

Names `SC1`/`SC2` below mean membership v1's Q1/Q2 **sidecar envelopes**. Q1/Q2
values live inside those sidecars. QP1/QP2 are actual `QUOTED_PORTION` envelopes;
RP1/RP2 are actual routed `PORTION` envelopes. B is the immutable price-batch
envelope. No order envelope is an argument of this three-envelope boundary;
complete original-batch/order membership is a separate mandatory prerequisite.

Fixed scope is `BranchScope(U(1),U(2),U(3))`; order `U(100)`; batch `U(101)`;
original Add operation `U(102)`; later routed operation `U(103)`. Quoted storage/
preparation revisions are `"1"`/`"0"`; routed revisions are `"2"`/`"1"`;
both sidecars and B stay generation `"1"`, operation `U(102)`. Selected raw
modifier order `[U(10),U(11)]` is accepted against immutable quotation order
`[U(11),U(10)]` by set. Raw notes remain `No added salt` and `Seat 7`.

Original economics remain exact: yield `q(13,400,2)`, serving `q(13,150,2)`;
two separate ingredient components `U(15)`/`U(14)` both use SKU `U(16)`, with
required quantities `q(12,450,3)`/`q(12,300,3)`. Independently,
`150/400=3/8`, `1200×3/8=450` and `800×3/8=300`. Both original price lines have
commercial line `U(4)`, their own portion ID, pricing SKU `U(9)`, price revision
`"5"`, and `UnitPrice.parse(EGP,"110.00")`. Each posted payable is Money(EGP,16500);
original total is Money(EGP,33000): `11000×150/100=16500`, twice that is `33000`.
Keep all snapshot fields and original canonical T literally; zero tax and empty
charges/discounts remain as frozen. Prices are exact major-unit decimal inputs;
posted money is in minor units. No current pricing/catalog/routing read is used.

The independently rechecked literal derived IDs are:

| Value | Exact ID |
| --- | --- |
| Q1/SC1 | `78859e14-e04e-7099-c492-ddb03f902b18` |
| Q2/SC2 | `7ba5465b-442c-1fa6-4d0c-fbcaa6e3a726` |
| Q1/A0 snapshot | `5b55bd86-c685-c7af-09d1-339d7eb03ca8` |
| Q1/B0 snapshot | `a495674d-67d3-1825-7734-dbe4535a8af4` |
| Q2/A2 snapshot | `63c10a5e-46ee-46d3-61d3-18a2c1c9ccf9` |

Use W's SHA-256 UTF-8 prefix/UUID tuple, first 32 lowercase digest hex digits,
grouped 8-4-4-4-12 without changing bits. These are fixed identity oracles.

Define `K(kind,x)=RecoveryResourceKey(RecoveryResourceKind.kind,resourceId=x)`.
Every per-kind row below denotes **all and only** the K values for its listed
IDs. No other kind/key is expected. Equality is over the whole set, not a subset
or a total alone.

| Exact quoted set E1 | Resource IDs |
| --- | --- |
| ORDER_CUSTODY | `{U(100),U(4),78859e14-e04e-7099-c492-ddb03f902b18,U(101)}` |
| AUTHORIZATION | `{U(6),U(5),U(7),U(9),U(16),U(28),U(34),U(24),U(26),U(27),U(108),U(109)}` |
| STOCK | `{U(7),U(9),U(16)}` |

E1 has exactly 19 keys: 4 ORDER_CUSTODY, 12 AUTHORIZATION, 3 STOCK. E2 differs
only in ORDER_CUSTODY: replace portion `U(4)` and SC1 ID by `U(104)` and SC2 ID.
E2 is also exactly 19 keys. The shared commercial line `U(4)` does not create
ORDER_CUSTODY/U(4) in E2.

| Exact additions to E1 for RA (RP1/A0 or RP1/A1) | Resource IDs |
| --- | --- |
| ORDER_CUSTODY | `{5b55bd86-c685-c7af-09d1-339d7eb03ca8,U(20),U(19)}` |
| AUTHORIZATION | `{U(30),U(20),U(19),U(21),U(23),U(22),U(35)}` |
| STOCK | `{U(30)}` |

RA is exactly E1 union these additions: 30 keys (7/19/4 by the kind order
above). RA2 for RP2/A2 is exactly E2 union the same station/authorization/stock
additions, with snapshot ID `63c10a5e-46ee-46d3-61d3-18a2c1c9ccf9`; it also has
30 keys.

| Exact additions to E1 for RB (RP1/B0) | Resource IDs |
| --- | --- |
| ORDER_CUSTODY | `{a495674d-67d3-1825-7734-dbe4535a8af4,U(20),U(19)}` |
| AUTHORIZATION | `{U(31),U(20),U(19),U(29),U(33),U(32),U(35)}` |
| STOCK | `{U(31)}` |

RB is exactly E1 union these additions: 30 keys (7/19/4). A and B share the
same two station identities; changed station revisions/modes do not invent keys.
RA contains no B-only snapshot, warehouse or version alias; RB contains no A-only
snapshot, warehouse or version alias.

## Common outcome and binding rules

For every call below, capture all three actual envelopes' complete scope/kind/
identity/revision/operation/body facts and canonical bytes immediately beforehand,
including T, S, raw selection/preparation, ordered quotations/ingredients/routes/
sources and complete price provenance. Success and refusal leave those captured
inputs equal byte-for-byte and value-for-value. No rekey, reprice, reorder, merge,
deduplication of input facts, body conversion, mutation or repair occurs.

Every refusal propagates failure, with neither null nor partial/successful aliases.
Exception type/text is not an oracle. Malformed public values or stored schema/body
pairs may be refused during public construction/strict decoding. Record that stage
separately; it is no evidence that either helper ran. A variant that cannot reach
the helper lawfully stays **UNBOUND for helper coverage**, while its expected
refusal remains unchanged. Never bypass public construction or relax an oracle.
All variants are independently constructed inputs, not edits to an already stored
original. Successful alias derivation is structural only.

## FQR-001 — exact quoted aliases and strict-wrapper success

**NOT_RUN.** Sources: R literal pair/exact aliases; M construction; W/A immutable
wire; OS §§3,5–6,12. Call each helper independently with `(QP1,SC1,B)`, then
`(QP2,SC2,B)`. Expected sets are exactly E1 and E2 respectively, with the fixed
19-key counts. Both helpers accept explicit quoted bodies. Preserve both original
price lines/provenance, quantities, IDs, raw notes and all literal reference fields.

The helper returns no default branch/company/organization, commercial-line-only,
choice/modifier/unit/component, symbolic-route, station/warehouse/snapshot,
reservation/issue/task/tender or financial alias. In particular Q1's symbolic
`[U(18),U(17)]` creates no physical routing or stock allocation. The price fixture's
tax policy `U(110)` is not a helper alias; genuine product/tax collectors remain
separately mandatory.

## FQR-002 — actual routed additions and strict-wrapper refusal

**NOT_RUN.** Sources: R routed/body restrictions and exact additions; C complete
correspondence; W identity; A later physical ingress; OS §§3,5–6.1,12. Call the
general helper with `(RP1,SC1,B)` using A0, B0 and A1 as three separately constructed
routed recipe candidates. Expected RA, RB and RA respectively. Call it with
`(RP2,SC2,B)` using A2; expected RA2. Keep the actual routed body/schema, original
sidecar/batch operation `U(102)`, and later preparation/storage revisions `1`/`2`.
The lawful later routed operation `U(103)` differs from original Add `U(102)`;
changing only that later operation to `U(121)` still yields the same exact RA.

For every routed variant, the strictly quoted wrapper refuses under the common
outcome. It does not reinterpret a routed body as quoted. Lawful A1 suffix order
changes no alias membership and remains unchanged in its input. Native transition
ownership, raw note continuity and route applicability are not proved here.

## FQR-003 — optional price provenance and exact member selection

**NOT_RUN.** Sources: R immutable price/provenance and optional aliases;
M LocalSalesPriceSourceV2 construction; OS §§3,10,12. Construct Bother before calls:
T and PS1 remain literal baseline values, while PS2 differs only in
companyPublicationId `U(145)` and companyPriceRuleId `U(146)`. This is a lawful
synthetic structural input, not authenticated company pricing or a rewrite.
With `(QP1,SC1,Bother)`, both helpers return E1; neither U(145) nor U(146) is added.
With `(QP2,SC2,Bother)`, both return E2 with AUTHORIZATION/U(108),U(109) replaced
by AUTHORIZATION/U(145),U(146), still 19 keys. Each call uses its own original
price line/provenance, not a sibling's dependencies.

For the following independent PS1 variants in Bother, keep line prices, T,
effectiveUnitPrice `110.00`, quantity, price revision, digest and all other fields
literal unless explicitly changed. Where policy is present, its four fields are:
policyEntryId `U(130)`, policyEntryRevision `"2"`, policyPublicationId `U(131)`,
policyEntryDigest
`8c177fa56b8071333540359d43a1bdbca6f4dc94a3cfbcbdda7f2a9a6d5db979`.
That digest is independently SHA-256 of exact UTF-8
`{"value":"resources-policy-110"}` without a newline; it supplies no authenticity.

| Independent selected PS1 variant | Exact quoted result from both helpers |
| --- | --- |
| All policy/override fields absent, company/effective `110.00` | E1, 19 keys |
| Policy above present; both override fields absent; company/effective `110.00` | E1 plus AUTHORIZATION/U(130), AUTHORIZATION/U(131), 21 keys (4/14/3) |
| Same policy; branchOverrideEventId `U(132)` and branchOverrideRevision `"3"`; companyUnitPrice `100.00`, effective `110.00` | Previous row plus AUTHORIZATION/U(132), 22 keys (4/15/3) |
| Policy IDs instead U(108)/U(109), override event instead U(26), same policy/override revisions/digest, company/effective `110.00` | Exactly E1, 19 keys; optional identities collide with existing authorization keys |

For a routed representative, use the override-present PS1 with RP1/A0: expected
exactly RA plus AUTHORIZATION/U(130),U(131),U(132), 33 keys (7/22/4). No optional
price field creates STOCK or ORDER_CUSTODY keys. Original effective line prices
and 16500/33000 minor amounts remain unchanged even when companyUnitPrice differs.

## FQR-004 — literal envelope links, generations and admissible body state

**NOT_RUN.** Sources: R literal pair/preparation restrictions; M explicit bodies/
generations; W/A schema and storage; OS §§3,5–6,12. Each independent relation
variant starts with `(QP1,SC1,B)` unless its routed base is stated. Each refuses
under the common outcome; constructor/decoding refusal remains separately recorded.

| Relation changed | Exact variant |
| --- | --- |
| Scope mismatch | Replace only organization, company or branch by `U(90)`, separately in portion, SC1 and B; retain the other two envelopes |
| Wrong order | Set orderId `U(121)`, separately in portion body, SC1 body and B body |
| Wrong batch link | Set priceBatchId `U(122)`, separately in portion body and SC1 body |
| Wrong own portion/quotation identity | Portion envelope ID `U(90)` with selection/preparation unchanged; separately SC1 envelope ID `U(90)` with Q1 unchanged; separately quoted quotationId set to SC2 ID |
| Wrong original generation | SC1 revision `"2"`; separately B revision `"2"` |
| Original operation disagreement | SC1 operation `U(121)`; separately B operation `U(121)`; separately QP1 operation `U(121)` with P0 unchanged |
| Wrong batch snapshot identity/revision | Publicly construct snapshot ID `U(122)` or revision `"1"`, separately, retaining otherwise baseline resolved price inputs; B ID/generation stay U(101)/1 |
| Quoted storage/preparation mismatch | QP1 storage revision `"2"` with P0 unchanged |
| Routed initial state masquerade | RP1/A0 with P0 and storage revision `"1"`; a sidecar-backed routed member requires preparation revision at least one |
| Routed storage/preparation mismatch | RP1/A0 storage revision `"3"` with P1 unchanged |
| Wrong body/schema pair, strict binding stage | QP1 bytes presented under `sales.food.portion/stock-v2`; separately RP1 bytes under `sales.food.portion/quotation-v1`; public stored decoding/construction must refuse |

The later routed operation-difference success of FQR-002 is retained; it must not
be mistaken for original Add-operation disagreement. No order-state, full-batch
census or native-before/after proof is inferred from this single-member helper.

## FQR-005 — exact selected facts, quantities and original price/provenance

**NOT_RUN.** Sources: R immutable economics and mandatory disagreement refusal;
M construction/matching fields; W selection; A original snapshots; OS §§3,6.1,6.3,10,12.
Start each variant from `(QP1,SC1,B)`. For separate raw selection changes, refuse:
itemId `U(90)`, recipeId `U(90)`, expectedRecipeRevision `"12"`, choiceId `U(90)`,
modifierIds `[U(11)]` or `[U(11),U(90)]`, quantity `q(13,200,2)`, lineId `U(104)`.
Repeat only itemId and quantity changes with RP1/A0 to exercise routed selected
facts. The unchanged raw-versus-immutable modifier-order difference still succeeds.

Independent selected original price-provenance refusals:

- Omit PS1 (`sources=[PS2]`); duplicate PS1 (`[PS1,PS1,PS2]`); reverse sources
  (`[PS2,PS1]`) while original ordered snapshot lines remain unchanged.
- Change only PS1 scope.branchId `U(90)`, portionId `U(104)`, lineId `U(104)`,
  skuId `U(90)` or companyPriceRevision `"6"`.
- Change PS1 company/effectiveUnitPrice together to `111.00`, with all optional
  fields absent, retaining the unchanged original price line.

Separately construct a valid variant price snapshot from the independently fixed
resolved inputs, changing only its first line quantity to `q(13,200,2)`, price
revision to `"6"`, or UnitPrice to `111.00`. Capture that variant's original T
before the call, keeping selection/sidecar/provenance baseline. Every variant
refuses. Independent posted amounts for the quantity variant are line 22000,
batch 38500 minor units; for the unit-price variant line 16650, batch 33150:
`11000×200/100=22000`, `11100×150/100=16650`, plus unchanged second line 16500.
Repeat only the unit-price disagreement with RP1/A0.

Public shape refusals are also required for a partial policy quartet (only
policyEntryId U(130) present), an override without policy, or an override event
U(132) with its revision absent. The missing-override-revision variant has all
four FQR-003 policy fields present, company/effective 110.00, event U(132) and
null override revision. For the override-without-policy variant provide both
override fields U(132)/3 and company/effective 110.00, keeping the quartet absent.
These malformed constructor shapes do not count as helper execution.
Different source publication/digest identity alone is not an authentication
refusal oracle at this value boundary.

## FQR-006 — complete original routing correspondence is mandatory

**NOT_RUN.** Sources: R routed original-fact check; C exact original prefix/
permitted extension; W public shape; OS §§3,5–6,10,12. Start with `(RP1,SC1,B)`
using A0. Incorporate every separately specified candidate delta from unchanged
[FORC-002–005](../food-original-routing-correspondence-v1/cases.md#forc-002--original-scalar-quantity-and-signed-byte-tampering-rejects),
applying it only to RP1.recipe and leaving SC1, selection and B fixed. Call the
general resource helper; every candidate must refuse under the common outcome.

This fixes refusal for original identities/revisions/activity/channel/description/
signed bytes; literal yield/serving quantities and scales; ordered modifiers and
each separate ingredient fact/order; all seven fields and exact order of the
original source prefix; derived snapshot identity; ordered routes/distinct
stations and exact version-extension shape. Equal physical quantities or merged
same-SKU components cannot replace the literal original. Changed candidates are
specified directly; no checker/projection is used as their oracle. Constructor
refusal of malformed shapes is a separate stage and leaves helper coverage
unbound for that variant. Three additional independent prefix/suffix shape deltas
are `copy(F5,operationId=null)`, `copy(C28,signingKeyId=null)` and
`copy(RA21,signingKeyId=U(24))`, each at its unchanged A0 source index with all
other fields retained. Each likewise requires W's construction refusal; nullable
alias extraction does not legalize prohibited source shapes.

## FQR-007 — exact deduplication and lawful nullable source fields

**NOT_RUN.** Sources: R exact alias set/no inventions; W reference construction;
OS §§3,6.1,12. Use the successful E1 and RA calls from FQR-001/002 without any
extra fixture or cross-product. Assert exact E1/RA equality and cardinalities,
including these independently specified collisions:

- Two distinct ingredient components sharing U(16) contribute one
  AUTHORIZATION/U(16) and one STOCK/U(16); both original component entries remain.
- Explicit publication U(5) and F5.id contribute one AUTHORIZATION/U(5).
- Repeated original authorizedBy U(34) and signingKeyId U(24) each contribute one
  authorization key, while every original reference retains its literal field.
- Catalog operationId null contributes no operation alias; F5's operationId
  U(26) contributes exactly AUTHORIZATION/U(26) as the same UUID DomainId.
- Routed unchanged source prefix contributes no second copy of original aliases.
  All routing authorizedBy U(35) fields contribute one AUTHORIZATION/U(35).
  RA21/SA23/SA22 operation IDs equal their own IDs U(21)/U(23)/U(22), so those
  identities contribute one authorization key apiece. Their signingKeyId null
  contributes no signing alias.
- A routed station U(19)/U(20) legitimately contributes separate keys by kind:
  ORDER_CUSTODY and AUTHORIZATION. Warehouse U(30) contributes AUTHORIZATION and
  STOCK. Equality by UUID alone must not collapse different resource kinds.

Source optional fields are tested in their lawful shapes: original signing keys
and the FOOD producing operation remain required; catalog operation and routing
signing key remain null. No null, fabricated signing/version, revision/digest-as-ID
or additional physical/effect alias is returned. Duplicate required source or
price facts still refuse in FQR-005/006; set deduplication cannot repair invalid
input facts into acceptance.

## FQR-008 — defensive retained results and input preservation

**NOT_RUN.** Sources: R defensive result/no input mutation; C capture and retained
facts; M/A exact original bytes; OS §§3,6.3,12. Enforce the common pre/post input
equality assertions for every success/refusal in FQR-001–007. This includes raw
notes, exact S/T and every ordered reference/provenance field; caller arrays retain
membership/order and actual quoted/routed bodies retain their schemas.

For defensive-result variants, build baseline inputs through retained mutable
holders for quotation modifiers/ingredients/route keys/original sources, routed
routes/sources, and batch price sources. First obtain and retain E1 from each
quoted helper and RA from the routed general helper. Before any caller mutation,
assert exact results and unchanged inputs. Afterwards reverse then clear each
holder. Attempt to clear/remove/add through each exposed result set where the
public collection API permits; the added unrelated sentinel is
K(STOCK,U(90)). Repeated inspection of each **same retained result** must still
equal its exact frozen E1 or RA, with no sentinel. Mutation rejection or mutation
of a detached copy is allowed; altered retained alias membership is not.

Then make an independent lawful RP1/B0 call and retain RB. The already returned
E1 and RA remain exact; RB equals its own exact set. No later routing, price-source
holder mutation or result-set mutation changes an earlier returned set. If public
constructors already capture holders, record constructor-level retention separately
and do not invent evidence of the helper's capture timing. This case requires no
asynchronous native lifetime or concurrency claim.

## FQR-N001 — supplement union with genuine loader/source/native collectors

**UNBOUND.** Sources: R supplement-only/complete batch closure/verification limits;
M complete current-history/native census; C mandatory literal-original verification;
A original ownership/later ingress; D genuine integration and recovery;
OS §§3,5–6,12. Execute only with independently specified actual production
current/literal-original rows, authentic publications/producing operations, genuine
native custody and their exact observed complete resource union.

Required obligations are separate from all value successes above:

- Close the complete original batch and every genuine current/source/native join
  before using any single-member aliases in a production operation.
- Preserve the union of existing order/owner/preparation, issue/reservation/task,
  financial/native and authentic observed-source resources, plus the helper's
  exact applicable supplement. Genuine warehouse identity/authority, route-definition
  and product/tax source collectors remain mandatory. No helper-only set substitutes
  for them; no extra alias is fabricated to mimic a missing collector.
- Given an independently established genuine collected key outside the helper set,
  the caller's complete retained union must include it. Missing/corrupt/expired
  mandatory original/native/source facts, incomplete batch coverage or a dropped
  mandatory collector/resource refuse before production effects, even if E1/RA
  structural derivation succeeds. Failures cannot return partial success or repair.
- Keep the retained checked snapshot and resource union valid after actual borrowed
  source lifetimes end; no current replacement price/catalog view or dummy verifier
  supplies literal-original authenticity or native proof.

No authentic row/cut fixture, exact native observed union, production caller binding
or failure/recovery fixture is supplied here. Consequently no integration success
or failure is bound, and no synthetic signature, alias census or fake native result
may qualify this case. Both actual catalog adapters, current-history loaders,
native effect/resource closure, persistence/RPC, authority, supported platforms
and offline/retry/lost-response/cancellation/concurrency/restart/fault/backup remain
separate unverified obligations. Current loaders/Add/cancellation stay all-quoted
until their own coherent mixed source/native integration exists. This freeze
authorizes no activation; central work and owner acceptance remain separate.
