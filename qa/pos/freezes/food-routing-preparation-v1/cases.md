# FOOD routing preparation cases — v1

**All cases: NOT_RUN. All production integration fixtures: UNBOUND. Tested
revision and observed outcomes: UNBOUND.** A fixture gap is neither a pass nor
permission to replace a production path with a stand-in.

## Sources and outcome vocabulary

| Reference | Bound requirement |
| --- | --- |
| RP-R | Routing preparation contract, Read-only current preparation |
| RP-P | Routing preparation contract, Pure original-fact projection |
| RP-X | Routing preparation contract, Still required outside this boundary |
| ADD-A | Route-free Add, Authentic capture and durable representation |
| ADD-O | Route-free Add, Original ownership and reads |
| ADD-I | Route-free Add, Later physical ingress |
| W-Q / W-S | Quotation wire, Immutable quotation / Recipe publication signature boundary |
| OP-n | Original operational specification §n; subsection numbers remain literal |
| OWNER | Owner directive, Test-design separation |

`AVAILABLE` means exactly one immutable `PreparedFoodRecipeRouting` containing
the correct scope, snapshot and complete recovery-resource set. `UNAVAILABLE`
means exactly `null`. `FAILURE` means an explicit propagated failure, with neither
a prepared result nor an unavailable/accepting default. The precise exception
types and public diagnostics are UNBOUND (G5). Projection rejection means no
snapshot is returned; argument construction may reject an invalid public value
before the projection call.

## Bounded public fixtures and independent quantities

`Q` is a saved immutable quotation with the following synthetic *value* facts.
It is not a claim that a native original producer or publication has been acquired.
UUID symbols expand to `10000000-0000-4000-8000-` followed by the listed twelve
digits; all are canonical lowercase UUIDs.

| Symbol | UUID suffix | Use |
| --- | --- | --- |
| O / C / B | 000000000001 / 000000000002 / 000000000003 | Organization/company/branch scope S |
| QID / PID / RID / PUB | 000000000010 / 000000000011 / 000000000012 / 000000000013 | Quotation/portion/recipe/publication |
| OUT / CH / M1 / M2 / PRICE | 000000000014 / 000000000015 / 000000000016 / 000000000017 / 000000000018 | Output SKU/choice/modifiers/pricing SKU |
| SKU-G / SKU-M | 000000000020 / 000000000021 | Two ingredient SKUs |
| C1 / C2 / C3 | 000000000030 / 000000000031 / 000000000032 | Distinct ingredient components |
| U-G / U-M | 000000000040 / 000000000041 | Gram/millilitre base units |
| K1 / K2 | 000000000050 / 000000000051 | Ordered symbolic route keys |
| RV / WH / ST1 / ST2 | 000000000060 / 000000000061 / 000000000062 / 000000000063 | Chosen route version/warehouse/distinct stations |
| SV1 / SV2 | 000000000064 / 000000000065 | Distinct immutable station-version IDs |

Q has `quotationId=QID`, `portionId=PID`, `activity=RESTAURANT`, `channel=DINE_IN`,
`recipeId=RID`, `recipeRevision="17"`, `publicationId=PUB`, `outputSkuId=OUT`,
`outputSkuRevision="9"`, `choiceId=CH`, `modifierIds=[M2,M1]`,
`description="Plate • طبق\nno added salt"` (a literal LF), `pricingSkuId=PRICE`,
and `routeKeys=[K1,K2]`. Its yield is `(U-G,"1000",0)` and its portion quantity is
`(U-G,"250",0)`; tuples are `(unitId,scaled,scale)` without normalization.

| Ordered ingredient | SKU/revision | quantityPerYield | requiredBaseQuantity | Independently checked value |
| --- | --- | --- | --- | --- |
| C1 | SKU-G / "7" | (U-G,"400000",3) | (U-G,"100000",3) | 400 g × 250/1000 = 100.000 g |
| C2 | SKU-G / "7" | (U-G,"3",0) | (U-G,"750",3) | 3 g × 250/1000 = 0.750 g |
| C3 | SKU-M / "2" | (U-M,"800",3) | (U-M,"200",3) | 0.800 ml × 250/1000 = 0.200 ml |

The ratio is an independent fixture consistency check, not permission for
preparation to recalculate supplied required quantities. C1 and C2 remain two
ordered components. Their combined 100.750 g is never substituted for their two
individual quantities. `"100000"/3` must not become `"100"/0` even though the
numeric value is equal.

`L` denotes Q's literal compact canonical signed-publication string. `OREF` is its
exact original ordered reference sequence, each member retaining all seven wire
fields (`kind,id,revision,digest,authorizedBy,signingKeyId,operationId`). Native
FOOD publication references retain their real original producing operation;
catalog publication references retain `operationId=null`. Immutable quotation
references retain their signing key. Reference revisions are storage generations,
not recipe revision 17 or SKU revisions 9/7/2. L and concrete OREF members are
UNBOUND (G1/G2); no invented digest, signature or native custody is supplied.

The good route fixture is the ordered semantic sequence
`[(K1,ST1,3),(K2,ST2,8)]`, with warehouse WH and route-version RV. These tuples name
route key, station and positive station definition revision; they do not invent a
route DTO/wire layout. `V=[V-RV,V-SV1,V-SV2]` names distinct genuine native
configuration-version references, including the chosen route version and the
station version for each route, with positive storage generations and their real
original operation identities. The concrete native reference kinds, mappings and
identities are UNBOUND (G2). This is a shape fixture, not source-authentication proof.

## Shared integration oracles

`N0` is a genuine synthetic native acquisition fixture for a saved, original
quotation `Qn` with the value expectations above, real signed publication/key
trust, original producer/native ownership, active original recipe/output/ingredient
revisions, route claim/version, warehouse and two distinct stations. Literal
native IDs and references must be frozen separately; the value-only UUID table
does not assign IDs to producer-owned rows. N0 is entirely UNBOUND (G1).

`E0` is the durable pre-call business cut: original quotation sidecar generation 1,
quoted portion preparation revision 0/NOT_SENT, unchanged original order/price
batch and selections, no reservation/issue/tasks/collection/money lock from this
call, and exact pre-call stock, claims/results, audit/outbox, sales and cash data.
For every source case, success, null, failure and interruption leave E0 byte/value
equal after the read. There are **zero** aggregate mutations, operation claims or
results, stock actions, reservations, issues, tasks/print deliveries, fulfillment
transitions, collection/attempt/lock records, cash or sale effects.

The independently frozen native acquisition manifest must enumerate the complete
observed dependency sets: `A0` (authority/activity), `P0` (original publications,
signing/trust and native custody), `R0` (route claim/version), `S0` (stations and
versions), `W0` (warehouse), `K0` (stock/unit dependencies), and `T0` (snapshot/cut
dependencies), plus any further observed dependencies. The exact expected set is
`U0 = A0 ∪ P0 ∪ R0 ∪ S0 ∪ W0 ∪ K0 ∪ T0 ∪ further-observed-dependencies`, with shared
identities appearing once. U0 must be derived from native acquisition facts,
**not** copied from `prepareRouting`'s returned set. Its concrete membership is
UNBOUND (G3).

Every successful snapshot retains all Qn original facts as in P01; only genuine
route/warehouse/station/version facts are added. Every returned collection is
immutable and detached. The caller may close its loan/view before inspecting the
result. All source-acquired loans/resources must be released according to their
public ownership rules on success, null, failure and interruption; the call must
not leak a borrowed view into the result or transfer caller ownership implicitly.
Native lifetime instrumentation is UNBOUND (G3/G6).

## Public projection/value cases

Every row is **NOT_RUN**. The numeric and route-key expectations are bound;
concrete reference/signature/identity bindings remain UNBOUND as identified above.

| ID / layer | Fixture, input and action | Exact expected result | Sources |
| --- | --- | --- | --- |
| FRP-P01 / public value | Q, L, OREF, RV, WH, good routes and V. Project once. | Snapshot preserves every original scalar/fact, [M2,M1], ingredients [C1,C2,C3] with all exact quantity tuples, literal description, byte-for-byte L and original OREF order/fields. K1→ST1/rev3 and K2→ST2/rev8 occur in that order; warehouse=WH and chosen route version=RV. OREF is the unchanged original prefix; appended references contain exactly the three supplied V members, distinct and without replacing originals. Q and QID remain unchanged. New snapshot ID has the existing PID/PUB/RV identity (absolute encoding G4). No price or execution grant exists. | RP-P; W-Q/W-S; OP-3/6.1/10 |
| FRP-P02 / public value | Project Q, then edit/remove/reorder the mutable construction inputs for modifiers, ingredients, route keys, original references, routes and V wherever the public API permits alias construction. | Reinspection gives exactly P01, including nested reference fields, quantity tuples and original order. No mutated input can change the snapshot or Q's immutable identity. Unsupported mutation at the public input boundary must itself refuse; it is not evidence that an alias changed a result. | RP-P; W-Q |
| FRP-P03 / public value | Attempt add/remove/clear/reorder or supported mutable casts on every exposed snapshot collection, including nested modifiers/ingredients/keys/routes/references. | Each attempt is rejected or leaves the returned value exactly P01. No collection mutation changes facts, L, QID or source membership/order. Repeat comparison after all attempts. | RP-P |
| FRP-P04 / public value rejection | In separate calls replace the good route keys with [K2,K1], [K1], [K1,K2,K3], [K1,K1], [K1,K3], and [] while Q retains [K1,K2]. K3 is a distinct canonical UUID. | Every call rejects: exact ordered keys must equal [K1,K2]. No prefix projection, silently reordered route, ignored extra or fallback station is returned. Q is unchanged. | RP-P; OP-6.1/6.2 |
| FRP-P05 / public value rejection | Keep exact [K1,K2]; separately use the same station for both keys (also with different revisions), station revision 0, and negative station revision. | Every call rejects. Distinct keys do not permit shared station ownership; positive station revisions are required. No result and no change to Q. | RP-P; OP-6.2 |
| FRP-P06 / public value rejection | Starting with V, separately omit the chosen route-version reference; omit either station-version reference; substitute a wrong chosen version; duplicate a supplied reference; supply conflicting generations for one immutable version ID; use zero/negative native storage generation; remove an appended reference's original operation identity. | Every malformed native-version shape rejects. Definition revisions cannot be substituted for native storage generations. No snapshot or replacement original source. Concrete kind/version matching is G2; invalid values may refuse at construction. | RP-P; W-Q; OP-12 |
| FRP-P07 / public value rejection | Put an original publication reference into the appended route sources; repeat an original reference; attempt to replace its digest/signing key/operation with a route source. | Reject rather than accept a publication as native route/station configuration, duplicate OREF, or rewrite original provenance. Source shape validation does not authenticate a fabricated source. | RP-P; W-Q; ADD-O |
| FRP-P08 / public value | Project twice with identical Q/RV/WH/routes/V; then use a distinct lawful native route version RV2 with its matching version sources. | First two snapshot identities and facts equal. RV2 changes route identity while every original Q fact, QID, PID and PUB remains equal. The absolute identity string and RV2 fixture are UNBOUND (G2/G4). PricingSkuId remains PRICE; it is not a price or grant. | RP-P; ADD-I; OP-3 |
| FRP-P09 / public value | Bind lawful variants of Q for CAFE and each named channel (DINE_IN, COUNTER, TAKEAWAY, DELIVERY), retaining selected original facts and exact ordered keys. Project with lawful matching routes. | Preserve the exact original activity/channel for every variant; no restaurant/dine-in default or transfer of another channel's facts. Do not infer permissions, reservation or collection from activity/channel. Native applicability is tested separately. | RP-P/RP-R; W-Q; OP-5/6 |

No maximum route/source count, empty-original-route-key admission rule or extra
native-source admission rule is invented by these bounded cases (G7).

## Actual source-adapter production integration cases

**Every row: fixture UNBOUND, outcome NOT_RUN.** Run every row through each actual
installed adapter on genuine durable local production reads. All rows include E0,
resource-release assertions and the platform/network variants described in README.
Failure-only corruption starts from a genuinely acquired fixture; it never becomes
a fabricated successful native producer fixture.

| ID | Native fixture, input and action | Exact expected result | Sources |
| --- | --- | --- | --- |
| FRP-I01 | N0; invoke prepareRouting with a valid read loan and saved Qn for each installed adapter. | AVAILABLE, scope=S, exact P01 original-fact equality plus authentic current routing, recoveryResources=U0 with no omission or duplicate identity. Both adapters agree on business facts and failure classification. E0 unchanged; no grant. | RP-R/RP-P; ADD-O; OP-2/3/5/6.1/12; OWNER |
| FRP-I02 | Independently derive ordinary-current-unavailability variants of N0: no route claim; missing current ST1 or ST2; missing current warehouse; inactive current recipe/routing/station/warehouse; or an original recipe replaced/no longer applicable. Retain intact immutable originals and versions. | UNAVAILABLE=null for every variant. No substitute recipe, warehouse, station, partial snapshot or new price. Merely publishing a newer definition is not assumed to invalidate an original that remains applicable. E0 unchanged. | RP-R; ADD-I; OP-3/5/6.1 |
| FRP-I03 | Contrast I02 with a dangling route claim, missing referenced immutable route version, missing immutable station version, missing original recipe publication, or missing original output/ingredient publication. Current row absence is not substituted for immutable-row absence. | FAILURE for every immutable/dangling variant, never null or AVAILABLE. In particular, a claim pointing to a missing version is not treated as an absent claim; a missing current station/warehouse in I02 remains ordinary null. E0 unchanged. | RP-R; W-Q; ADD-O; OP-12 |
| FRP-I04 | Tamper one authentic original fact at a time: recipe/publication/output revision; selected choice or modifier order; component identity/order or same-SKU component collapse; quantityPerYield/requiredBaseQuantity; description; signed bytes/signature; source digest, storage generation, signing identity or native original producing operation. Keep the preserved authentic producer baseline. | FAILURE. No current recipe/SKU/price lookup repairs an original, no trusted DTO/signature-only shortcut accepts it, and no changed ingredient sum substitutes for ordered components. E0 unchanged. Tampering is failure evidence, not native custody. | RP-R/RP-P; W-Q/W-S; ADD-O; OP-3/6.1/12 |
| FRP-I05 | Derive corrupt current-version/native joins from N0: invalid version generation, wrong original operation, inconsistent route-version/claim identity, route keys not exactly [K1,K2], repeated station, zero station revision, or cross-company/branch warehouse/station/publication join. | FAILURE, with no accepting default, cross-scope preparation or silent correction. Genuine current missing/inactive variants remain I02; corruption is not relabeled as unavailability. E0 unchanged. | RP-R/RP-P; W-Q; OP-2/6.1/6.2/12 |
| FRP-I06 | Dual faults: corrupt original + no route claim; missing immutable original + missing current station; original I/O failure + inactive current routing. | FAILURE in each case. Authentic original verification precedes ordinary current applicability; the current-null condition must not hide original integrity/I/O failure. E0 unchanged. | RP-R; ADD-O |
| FRP-I07 | Inject a distinct I/O failure while reading each actually required authority, original publication/signing, route claim/version, station/version, warehouse, stock/unit and snapshot dependency in the native manifest. Include failures after earlier resources have been acquired. | The injected failure propagates as FAILURE, never null, empty resources, a partially prepared snapshot or a retry-created business effect. All acquired resources release under their ownership rules; E0 unchanged. Exact failure taxonomy/ownership instrumentation G5/G6. | RP-R; ADD-O; OP-5/12; OWNER |
| FRP-I08 | Expire the read loan before the call, during original verification, and during current route/station/warehouse dependency acquisition. Separately obtain a successful result while the loan is valid, close it, then inspect every returned fact/resource. | Expired-loan variants propagate FAILURE. The completed successful result remains fully inspectable and exactly equal after loan closure, with no lazy reads/borrowed row access. Caller-owned view lifetime is not silently transferred. E0 unchanged. | RP-R/RP-P; OWNER |
| FRP-I09 | N0 with a manifest containing shared dependencies and distinct authority, publication/key, route/station version, warehouse, stock and snapshot dependencies. Prepare, then compare with the independently frozen closure manifest. | recoveryResources equals the exact U0 union, shared identities once; every distinct required/observed dependency present. Original references remain exact OREF despite resource deduplication. Mutating manifest construction inputs or attempting result-set mutation cannot change U0. A signature or the returned set alone is not a custody oracle. | RP-R/RP-P; ADD-O; OP-12; OWNER |
| FRP-I10 | Genuine original price batch: two servings ×11,000 minor EGP =22,000. Later effective unit price becomes14,000 (a new two-serving quotation would be28,000). Keep the same original recipe applicable. Fail/record any current-price or current-catalog-cursor lookup and any replacement recipe/SKU-publication fetch. | AVAILABLE from original facts; current price/cursor/replacement-fetch call counts=0. Saved original commercial total stays22,000, not28,000; no reprice/batch/quotation/portion. Exact original publication reads and literal native original verification remain necessary. Preparation exposes pricingSkuId, not a price. E0 unchanged. | RP-R/RP-P; ADD-A/ADD-I; OP-3/10 |
| FRP-I11 | Native activity/channel applicability variants: lawful CAFE and the four channels; then current routing belonging to another activity/channel or route-key sequence. Original activity/channel remains authentic. | Lawful variants prepare only matching exact original activity/channel/ordered keys. A lawful but inapplicable current configuration returns null; an internally inconsistent/corrupt immutable version fails. No other activity/channel fallback. E0 unchanged. | RP-R/RP-P; OP-5/6/11 |
| FRP-I12 | Concurrent/repeated reads of the same fixed native cut. Then a genuine producer publishes a second lawful route version, different warehouse and stations; acquire a new read cut and prepare the same saved Qn. Inspect the first result again after closure/update. | Same-cut results equal in snapshot identity, original facts, selected routing and U0, with zero duplicate effects. New-cut result uses only its lawful new route facts/resources and route identity; Qn and every original commercial/recipe fact remain exact. Earlier result never changes or borrows the new cut. Concrete cut/version fixtures G1/G3/G4/G6. | RP-R/RP-P; ADD-I; OP-3/5/12; OWNER |
| FRP-I13 | Interrupt/cancel a native read after dependency acquisition and before result delivery. Retry the read; separately discard a successful reply and repeat against the same cut. | Interruption produces no prepared acceptance or business write; resources release. Retry/lost read response creates no operation claim/result, portion, stock action, task, collection or money lock; a same-cut successful repeat has the same value result. E0 unchanged. No payment/send recovery is claimed. | RP-R; OP-5/12; OWNER |
| FRP-I14 | Record E0, exercise AVAILABLE/null/FAILURE cases locally, close/reopen genuine durable storage or terminate/restart the local read host, then reread original records and prepare using valid fresh loans. | E0 remains exact across restart, including sidecar generation1, portion NOT_SENT/revision0, price batch and native original references. With unchanged applicable configuration, fresh preparation repeats the same facts/resource identity; no stored routing/body rewrite or permission/stock/money effect occurred. Platform/restart execution UNBOUND. | RP-R/RP-X; ADD-A/ADD-I; OP-5/9/12; OWNER |
| FRP-I15 | Obtain AVAILABLE using a lawful native read while no kitchen execution capability or collection grant is supplied by this preparation. Inspect returned public values and durable E0. | Result consists of scope, immutable snapshot and recoveryResources only; it supplies no kitchen owner, employee permission, reservation, issue, task, fulfillment, collection or money-lock authority. It does not change support discovery or enable a writer/RPC boundary. E0 unchanged. Genuine downstream authorization/stock tests remain outside this boundary. | RP-R/RP-X; ADD-I; OP-2/5/6.1/9/12 |

## Unresolved bindings and verification gaps

| Gap | Required resolution; no inferred pass |
| --- | --- |
| G1 — genuine fixtures/installations | No concrete native original producer/custody, signed publication/key trust, durable read fixture or binding for the two installed adapter registrations is supplied by the assigned behavior inputs. Every I-case is entirely UNBOUND. No handwritten custody receipt or fixture crypto can resolve this. |
| G2 — public native shape | Native configuration/publication kind names, route DTO fields, native version-ID-to-route/station revision mapping, operation identity bindings and actual OREF/L/V values are not defined here. Preserve exact original ordered references; appended-source ordering beyond the unchanged original prefix is not specified. No literal native wire layout is invented. |
| G3 — resource manifest | Exact authority/publication/signing/route/station/warehouse/stock/snapshot identities and observed dependency closure must be independently frozen from genuine native acquisition, including shared identities. The adapter's output cannot supply its own expected set. |
| G4 — snapshot ID | The contract requires the existing portion/publication/route-version identity but gives no byte/string derivation. Equality/difference relations are bound; absolute expected identity encoding is UNBOUND and must not be inferred from implementation. |
| G5 — failures | Null versus propagated failure is bound by RP-R. Exception classes, cause-preservation details and exact public diagnostics are not supplied; a later binding must retain failure propagation. |
| G6 — platform/lifetime | Installed platforms, storage/read-loan ownership APIs, native resource instrumentation and interruption/restart controls need a separately frozen production binding. No unsupported close/cast API or caller-ownership transfer is assumed. |
| G7 — unspecified admission limits | No exact maximum/zero route count, appended-extra-source acceptance rule, or preparation-only stock-shortage/missing-stock-row rule is supplied. Full stock remains mandatory at actual Send/BeginCollection. No new admission/default behavior is inferred for preparation. |
| G8 — original gate mapping | Original acceptance scenario/gate IDs were not permitted behavior inputs for this assignment. Source section and #28/#6 mappings are present; the full 141-scenario/gate mapping is UNBOUND. |
| G9 — outside preparation | Atomic Send/whole-order BeginCollection, mixed quoted/routed history, immutable sidecars, literal-original conversion/native producer closure, pinned SendReserved, durable normalized RPC, permissions/session revocation, full-stock/concurrency/fault/backup and owner/platform acceptance remain required separate verification. Current preparation is not their proof or authorization. |

All gaps and all NOT_RUN classifications survive this freeze. Any later concrete
binding or contract correction must preserve v1 and retain the exact original-fact,
quantity, failure-classification, resource and zero-effect expectations.
