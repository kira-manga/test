# Frozen cases — food-routing-preparation-values-v2

Every case below is **NOT_RUN**. Layer: shared public value boundary only.
References `RP` and `W` mean [routing preparation](../../contracts/FOOD-QUOTATION-ROUTING-PREPARATION.md)
and [quotation wire](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md).
`OS §n` means the [original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
section. These are bounded supporting assertions, not execution of whole original
business scenarios or engineering gates.

Correction rationale: RP's public `LocalFoodSourceReferenceV1` requires mandatory
non-null UUID `id` and `authorizedBy`; only signing-key/operation identities are
nullable. v1's null authority fields could not bind that type. v2 supplies the
fixed synthetic authority IDs below. Every other fixture and FRPV-001 through
FRPV-007 assertion is retained unchanged. Case identity includes this v2 freeze
version; no v1 file or recorded outcome is revised.

## Fixed fixture Q and independently calculated expectations

`U(n)` is the exact canonical UUID `70000000-0000-4000-8000-` followed by `n`
in decimal, padded to twelve digits; e.g. `U(4)` is
`70000000-0000-4000-8000-000000000004`. No UUID bits are adjusted after identity
hashing. `q(unit, scaled, scale)` means the ordered quantity object
`{unitId: U(unit), scaled: "<scaled>", scale: <scale>}`.

| Quotation field | Fixed value |
| --- | --- |
| quotationId | `78859e14-e04e-7099-c492-ddb03f902b18` |
| portionId; activity; channel | `U(4)`; `RESTAURANT`; `DINE_IN` |
| recipeId; recipeRevision; publicationId | `U(6)`; `"11"`; `U(5)` |
| outputSkuId; outputSkuRevision; choiceId | `U(7)`; `"7"`; `U(8)` |
| modifierIds, in order | `[U(11), U(10)]` |
| description, literal | D below |
| yieldQuantity; portionQuantity; pricingSkuId | `q(13,400,2)`; `q(13,150,2)`; `U(9)` |
| ingredients, in order | `(component U(15), SKU U(16), revision "13", per-yield q(12,1200,3), required q(12,450,3))`; then `(component U(14), SKU U(16), revision "13", per-yield q(12,800,3), required q(12,300,3))` |
| routeKeys, in order | `[U(18), U(17)]` |
| signedPublication; sources | exact string S below; ordered `[C28, F5, C27]` below |

D is exactly `Tomato bowl | EXTRA basil; no onions`, without surrounding quotes
or a newline.

At the unchanged scale, portion/yield = `150/400 = 3/8`.
`1200 × 150 / 400 = 450` and `800 × 150 / 400 = 300`, both exact integers at
scale 3. The two components remain separate despite sharing `U(16)`; `750` is
not an acceptable merged required-quantity entry. Yield is `4.00`, portion is
`1.50`; required quantities are `0.450` and `0.300` in `U(12)`.

S is the following **exact 1533 UTF-8 bytes**, with no trailing newline or
reserialization. The all-zero signature is deliberately a dummy shape value,
not a verified Ed25519 signature or native publication.

```json
{"definition":{"company":{"organizationId":"70000000-0000-4000-8000-000000000001","companyId":"70000000-0000-4000-8000-000000000002"},"publicationId":"70000000-0000-4000-8000-000000000005","recipeId":"70000000-0000-4000-8000-000000000006","revision":"11","outputSkuId":"70000000-0000-4000-8000-000000000007","outputSkuRevision":"7","yieldQuantity":{"unitId":"70000000-0000-4000-8000-000000000013","scaled":"400","scale":2},"portionQuantity":{"unitId":"70000000-0000-4000-8000-000000000013","scaled":"150","scale":2},"choices":[{"id":"70000000-0000-4000-8000-000000000008","names":{"english":"Tomato bowl","arabic":"Tomato bowl"},"modifierIds":["70000000-0000-4000-8000-000000000011","70000000-0000-4000-8000-000000000010"],"ingredients":[{"componentId":"70000000-0000-4000-8000-000000000015","skuId":"70000000-0000-4000-8000-000000000016","skuRevision":"13","quantityPerYield":{"unitId":"70000000-0000-4000-8000-000000000012","scaled":"1200","scale":3}},{"componentId":"70000000-0000-4000-8000-000000000014","skuId":"70000000-0000-4000-8000-000000000016","skuRevision":"13","quantityPerYield":{"unitId":"70000000-0000-4000-8000-000000000012","scaled":"800","scale":3}}],"routeKeys":["70000000-0000-4000-8000-000000000018","70000000-0000-4000-8000-000000000017"],"pricingSkuId":"70000000-0000-4000-8000-000000000009"}],"active":true},"signingKeyId":"70000000-0000-4000-8000-000000000024","signatureHex":"00000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000"}
```

Reference fields are ordered `kind, id, revision, digest, authorizedBy,
signingKeyId, operationId`. `authorizedBy` is mandatory and non-null:
C28/F5/C27 use `U(34)` = `70000000-0000-4000-8000-000000000034`;
RA21/SA23/SA22/RB29/SB33/SB32 use `U(35)` =
`70000000-0000-4000-8000-000000000035`. These are synthetic shape values,
not evidence of native authorization. The digest is SHA-256 of the listed exact
UTF-8 dummy payload, excluding a trailing newline. None of these payloads
supplies native publication/configuration custody.

| Reference | kind; id; storage revision; authorizedBy; signingKeyId; operationId | Exact dummy payload and digest |
| --- | --- | --- |
| C28 | `local.catalog.publication`; `U(28)`; `"5"`; `U(34)`; `U(24)`; `null` | `{"value":"catalog-two"}` → `725a7d4a0907ebce0243577beb7c6c82b514581ab0377e6d44ffc878e0924f7e` |
| F5 | `local.food.publication`; `U(5)`; `"3"`; `U(34)`; `U(24)`; `U(26)` | S → `66bbc5eb9ecc9abd778336c556651bc285484807d96917d39377834fae579bd0` |
| C27 | `local.catalog.publication`; `U(27)`; `"4"`; `U(34)`; `U(24)`; `null` | `{"value":"catalog-one"}` → `0ed097adff523ed9407764ec7c84ffb47ad5d0edf67cda0c27ef1ac4f883d87b` |
| RA21 | `local.food.configuration-version`; `U(21)`; `"6"`; `U(35)`; `null`; `U(21)` | `{"value":"route-a"}` → `b66ebf2a626f33ac1747cfdd2d7f4022125eb3e46ebdc66a7cd213a260673006` |
| SA23 | `local.food.configuration-version`; `U(23)`; `"2"`; `U(35)`; `null`; `U(23)` | `{"value":"station-a-first"}` → `fea3d2dd6a09f33d8790b0bf795f5c66a94e4ffb3d2808b03366694c79a2bae4` |
| SA22 | `local.food.configuration-version`; `U(22)`; `"8"`; `U(35)`; `null`; `U(22)` | `{"value":"station-a-second"}` → `eacf3d36a7a8a8627f0cc45f366e1fb12b213cb11462c2dd36d070684c836eb3` |
| RB29 | `local.food.configuration-version`; `U(29)`; `"7"`; `U(35)`; `null`; `U(29)` | `{"value":"route-b"}` → `61a11c6c8c7a9369fe2c0c9bd95fbc3aa62e92a5bf52e9a4e1c719dea9a01a48` |
| SB33 | `local.food.configuration-version`; `U(33)`; `"4"`; `U(35)`; `null`; `U(33)` | `{"value":"station-b-first"}` → `52582334a16e5a694392eee5be14e8293de01dfb43670bd3efbe34fb4c688bf8` |
| SB32 | `local.food.configuration-version`; `U(32)`; `"9"`; `U(35)`; `null`; `U(32)` | `{"value":"station-b-second"}` → `f5ba3f3d7c60df3ee9652fa335de9abe0cb39cc788cd2d2795abbb285c833f5e` |

F5's dummy original operation is `U(26)`, retained literally. Source storage
generations are not aliased to recipe/SKU definition revisions.

| Routing fixture | Exact inputs |
| --- | --- |
| A | routeVersionId `U(21)`; warehouseId `U(30)`; routes `[(U(18),U(20),"5",PAPER), (U(17),U(19),"9",DISPLAY)]`; routeSources `[RA21,SA23,SA22]` |
| B | routeVersionId `U(29)`; warehouseId `U(31)`; routes `[(U(18),U(20),"10",DISPLAY), (U(17),U(19),"12",PAPER)]`; routeSources `[RB29,SB33,SB32]` |

Each route tuple is `LocalFoodStationRouteV1(routeKey, stationId,
stationRevision, mode)`. A/B first-station version references are SA23/SB33;
second-station references are SA22/SB32. Their dummy payloads do not authenticate
that association. Relative ordering among newly appended references is not an
extra oracle; their membership must be exact and the original ordered prefix
`[C28,F5,C27]` must remain unchanged.

Independent SHA-256 calculation uses the W identity rule: hash the UTF-8 strings
below, take the first 32 lowercase hex characters, and group `8-4-4-4-12`.

| Exact identity input | Exact expected identity |
| --- | --- |
| `ukkera.local-food/v1/recipe-quotation/70000000-0000-4000-8000-000000000004/70000000-0000-4000-8000-000000000005` | `78859e14-e04e-7099-c492-ddb03f902b18` |
| `ukkera.local-food/v1/recipe-snapshot/70000000-0000-4000-8000-000000000004/70000000-0000-4000-8000-000000000005/70000000-0000-4000-8000-000000000021` | `5b55bd86-c685-c7af-09d1-339d7eb03ca8` |
| `ukkera.local-food/v1/recipe-snapshot/70000000-0000-4000-8000-000000000004/70000000-0000-4000-8000-000000000005/70000000-0000-4000-8000-000000000029` | `a495674d-67d3-1825-7734-dbe4535a8af4` |

## FRPV-001 — literal original-fact projection

**NOT_RUN.** Sources: RP Pure original-fact projection; W construction constraints;
OS §§3, 6.1, 6.3, 10.

Action: project Q using A. Expected: non-null snapshot with ID
`5b55bd86-c685-c7af-09d1-339d7eb03ca8`, routeVersionId `U(21)`, warehouseId
`U(30)` and A's exact ordered route tuples. Every remaining quotation fact is
retained as fixed above: portion, activity/channel, recipe/publication/output
identities and definition revisions, choice, modifier order, literal description,
yield/portion/pricing SKU, both ordered ingredient tuples and their units/scales,
and S byte-for-byte. Original sources remain the exact ordered prefix
`[C28,F5,C27]`; appended membership is exactly `{RA21,SA23,SA22}`, once each.
Q still equals its full original fixture, including its quotation ID. No price,
permission or execution grant is supplied.

## FRPV-002 — changed routing facts preserve old quotation

**NOT_RUN.** Sources: RP Pure original-fact projection; W identity rule;
OS §§3, 5, 6.1, 12.

Action: project the same Q using A, then B. Expected B ID
`a495674d-67d3-1825-7734-dbe4535a8af4`, routeVersionId `U(29)`, warehouseId
`U(31)` and B's exact ordered routes. Its original facts and ordered source
prefix equal FRPV-001; appended membership is exactly `{RB29,SB33,SB32}`.
A still equals FRPV-001 after B construction. Q retains ID
`78859e14-e04e-7099-c492-ddb03f902b18` and all original fields. This does not
validate whether either route version is current or authentic.

## FRPV-003 — every legal activity/channel pair is retained

**NOT_RUN.** Sources: RP projection; W enum names; OS §§5, 6, 12.

Action: for each pair in `{RESTAURANT,CAFE} ×
{DINE_IN,COUNTER,TAKEAWAY,DELIVERY}`, construct a separate Q value differing only
in those two fields and project using A. Expected for all eight: exact input
activity/channel retained, A ID `5b55bd86-c685-c7af-09d1-339d7eb03ca8`, and all
other outcomes from FRPV-001. All input quotation IDs remain
`78859e14-e04e-7099-c492-ddb03f902b18`; identity depends on the fixed portion and
publication. This is enum preservation, not applicability or channel authorization.

## FRPV-004 — projection collections cannot change retained facts

**NOT_RUN.** Sources: RP defensive storage; W immutable quotation;
OS §§3, 6.3, 12.

Action: supply Q's array fields and A's route/source lists through retained mutable
input holders; construct Q and its A snapshot. Afterwards reverse and clear each
holder for modifiers, ingredients, route keys, original sources, routes and
routing sources. Then attempt to clear/reverse each exposed quotation/snapshot
collection that supports such an attempt. Expected on reread: Q equals the fixed
Q and the snapshot equals every FRPV-001 assertion, including both components,
original source order and exact routes. Rejection by the collection API or a
mutation of a detached copy is allowed; altering stored facts is not. Exception
class/message is not a public oracle.

## FRPV-005 — Prepared value preserves scope, snapshot and resources

**NOT_RUN.** Sources: RP public value types and defensive storage; OS §§5, 12.

Action: construct `PreparedFoodRecipeRouting` with
`BranchScope(U(1),U(2),U(3))`, the FRPV-001 snapshot, and a mutable resource set
`{RecoveryResourceKey(AUTHORIZATION,U(3)), RecoveryResourceKey(STOCK,U(30)),
RecoveryResourceKey(ORDER_CUSTODY,U(4))}`. Clear the input set and add only
`RecoveryResourceKey(STOCK,U(31))`; through the exposed resource set attempt to
remove `RecoveryResourceKey(AUTHORIZATION,U(3))` and add
`RecoveryResourceKey(STOCK,U(31))`, and attempt to clear exposed snapshot
collections.

Expected on every reread: scope equals the exact supplied BranchScope; snapshot
has all FRPV-001 facts; resources equal exactly the original three keys, with no
`STOCK/U(31)` member. Rejected attempts or detached-copy mutations are allowed.
The supplied set tests retention only; completeness of a native observed recovery
union, borrowed-view lifetime and native authority remain UNBOUND.

## FRPV-006 — malformed routes fail without changing the quotation

**NOT_RUN.** Sources: RP ordered routes/distinct stations/positive revisions;
W route shape; OS §§6.1–6.2, 12.

For each independent variant, start with Q/A and change only the stated route
input. Call projection with Q, `U(21)`, `U(30)` and A's routeSources.

| Variant | Exact route input |
| --- | --- |
| a — wrong order | `[(U(17),U(19),"9",DISPLAY),(U(18),U(20),"5",PAPER)]` |
| b — missing key | `[(U(18),U(20),"5",PAPER)]` |
| c — duplicate key | `[(U(18),U(20),"5",PAPER),(U(18),U(19),"9",DISPLAY)]` |
| d — wrong key | `[(U(18),U(20),"5",PAPER),(U(90),U(19),"9",DISPLAY)]` |
| e — duplicate station | `[(U(18),U(20),"5",PAPER),(U(17),U(20),"9",DISPLAY)]` |
| f — nonpositive station revision | `[(U(18),U(20),"0",PAPER),(U(17),U(19),"9",DISPLAY)]` |

Expected for every variant: projection rejects with a failure; no snapshot or
successful/unavailable preparation is returned. Q retains all fixed fields and
its original identity. No persistent state, resource set or authority is created.
Failure class/message is not fixed by the contract.

## FRPV-007 — malformed appended version references fail

**NOT_RUN.** Sources: RP appended-source rules; W original/routing reference
constraints; OS §§6.1, 12.

For each independent variant, keep Q and A's route/warehouse facts, changing only
A's routeSources as stated. `copy(X, field=value)` changes that single field and
retains every other fixed field, including the listed digest.

| Variant | Exact routeSources |
| --- | --- |
| a — chosen route version absent | `[SA23,SA22]` |
| b — station version absent | `[RA21,SA23]` |
| c — duplicate station-version identity | `[RA21,SA23,SA23]` |
| d — nonpositive storage generation | `[copy(RA21,revision="0"),SA23,SA22]` |
| e — publication reference appended | `[RA21,SA23,C28]` |
| f — signing key supplied on configuration version | `[copy(RA21,signingKeyId=U(24)),SA23,SA22]` |
| g — missing original operation identity | `[copy(RA21,operationId=null),SA23,SA22]` |
| h — mismatched original operation identity | `[copy(RA21,operationId=U(90)),SA23,SA22]` |

Expected for every variant: projection rejects with a failure and returns no
snapshot or successful/unavailable preparation. Q remains exactly fixed; no
reference is replaced, deduplicated into acceptance or appended to it. No durable
write, resource set or execution authority is produced. Failure class/message is
not an oracle. This checks malformed value shapes, not signature/custody validity.
