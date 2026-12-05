# Frozen cases — food-original-routing-correspondence-v1

`OC`, `RP` and `W` refer to the three public contracts linked in
[README.md](README.md). `OS` refers to the original operational specification.
Pure cases FORC-001–006 are **NOT_RUN**; native cases FORC-N001/N002 are **UNBOUND**.

## Incorporated fixed inputs and notation

Incorporate unchanged `U(n)`, `q(unit,scaled,scale)`, full quotation Q, description
D, exact 1533-byte signed string S, all source references, and routing inputs A/B
from [values-v2 — Fixed fixture Q](../food-routing-preparation-values-v2/cases.md#fixed-fixture-q-and-independently-calculated-expectations).
Original references have `authorizedBy=U(34)`; routing references use `U(35)`.
These mandatory UUIDs and dummy signatures/payloads confer no native authority.

Construct candidate snapshots directly from these public fixed fields; do not
compute an expected candidate by invoking `fromQuotation` or the checker.
Retain the original fields listed by OC. Q's quotation ID stays on Q; the
candidate has its own derived snapshot ID. No extra quotation-ID field is assumed.

| Candidate | Exact routing facts additional to retained original fields |
| --- | --- |
| A0 | ID `5b55bd86-c685-c7af-09d1-339d7eb03ca8`; routeVersionId `U(21)`; warehouseId `U(30)`; ordered routes `A.routes`; sources exactly `[C28,F5,C27,RA21,SA23,SA22]` |
| B0 | ID `a495674d-67d3-1825-7734-dbe4535a8af4`; routeVersionId `U(29)`; warehouseId `U(31)`; ordered routes `B.routes`; sources exactly `[C28,F5,C27,RB29,SB33,SB32]` |
| A1 | A0 with sources exactly `[C28,F5,C27,SA22,RA21,SA23]` |

`I1` and `I2` are Q's first/second ingredient tuples, in that order. Per-yield and
required fields mean `quantityPerYield` and `requiredBaseQuantity`. A delta
replaces only the stated candidate field(s); Q is fixed throughout. Each stated
alternative is a separate variant starting from A0. `copy(R,field=value)` retains
all other reference fields. Success means returned facts equal the entire input
candidate, including exact ordered lists, not object-identity equality.

For every rejected variant the required outcome is a propagated failure, no
checked snapshot and no null/unavailable success. Neither input is modified by
the call. Exception class/message is not an oracle. If a public value constructor
refuses a declared invalid-shape candidate, record that stage separately; it does
not establish that `requireOriginalFacts` ran. A variant that cannot be bound to
the checker without bypassing public construction remains UNBOUND for checker
coverage. Never change the expected rejection to obtain a passing variant.

## FORC-001 — lawful extensions preserve every candidate fact

**NOT_RUN.** Layer: pure value. Sources: OC Pure checked correspondence;
RP original-fact projection; W identity/quantity/reference constraints;
OS §§3, 5, 6.1, 10, 12.

Call `requireOriginalFacts(Q,C)` independently for C=A0, B0 and A1. Each succeeds
with an immutable retained snapshot exactly equal to C. Explicit retained facts:
portion `U(4)`, `RESTAURANT`/`DINE_IN`, recipe `U(6)`/revision `"11"`, publication
`U(5)`, output `U(7)`/revision `"7"`, choice `U(8)`, modifiers `[U(11),U(10)]`,
literal D, yield `q(13,400,2)`, portion `q(13,150,2)`, pricing SKU `U(9)`, ordered
I1/I2 with distinct components `U(15)`/`U(14)` sharing SKU `U(16)`/revision `"13"`,
per-yield `q(12,1200,3)`/`q(12,800,3)` and required
`q(12,450,3)`/`q(12,300,3)`, and S byte-for-byte. The exact original source prefix
is `[C28,F5,C27]`, including all seven fields of each reference. Added identity,
warehouse, ordered routes and suffix equal C literally. A1's lawful suffix order
is preserved; no new suffix-order policy is introduced. Q and C remain unchanged
by the call. Neither successful value result authenticates A/B or authorizes work.

## FORC-002 — original scalar, quantity and signed-byte tampering rejects

**NOT_RUN.** Layer: pure value. Sources: OC unchanged original facts;
W existing construction constraints; OS §§3, 6.1, 6.3, 10.

For every independent delta below, call the checker with Q and the changed A0.
Every variant rejects, with the common failure/unchanged-input outcome above.

| Field(s) changed | Exact replacement |
| --- | --- |
| portionId and corresponding candidate ID | `U(90)` and `50e6acd1-5cd2-487f-c7e0-a6d09f729d99` |
| activity; channel, separately | `CAFE`; `DELIVERY` |
| recipeId; recipeRevision, separately | `U(91)`; `"12"` |
| publicationId, candidate ID and F5.id together | `U(92)`; `4e11f9a1-8daf-66af-d02f-7b39cb9c0431`; `U(92)` |
| outputSkuId; outputSkuRevision; choiceId; pricingSkuId, separately | `U(93)`; `"8"`; `U(94)`; `U(95)` |
| description | D followed by exactly one U+0020 space |
| signedPublication | S with `signatureHex` replaced by 127 ASCII zeroes followed by ASCII `1`; every other byte unchanged |
| yieldQuantity and required quantities together | `q(13,800,2)`; I1 required `q(12,225,3)`; I2 required `q(12,150,3)` |
| portionQuantity and required quantities together | `q(13,200,2)`; I1 required `q(12,600,3)`; I2 required `q(12,400,3)` |
| yield/portion unit IDs together | `q(90,400,2)` and `q(90,150,2)` |
| yield/portion scale representation together | `q(13,4000,3)` and `q(13,1500,3)` |

The changed identity values are independently hashed from portion/publication/
route-version tuples `(U(90),U(5),U(21))` and `(U(4),U(92),U(21))` using W's rule.
Thus a different original identity is rejected even when its candidate ID is
internally derived. Changed-yield requirements are exactly 225/150; changed-
portion requirements are exactly 600/400. The scale variant has equal physical
4.000/1.500 values but is not the original literal quantity representation.
The signed-byte variant is only a tampered value; it claims no authentic signature.

## FORC-003 — modifiers and every ingredient fact/order remain original

**NOT_RUN.** Layer: pure value. Sources: OC ordered modifiers/components/quantities;
W exact ratio; OS §§6.1, 6.3, 10.

Each delta starts from A0 and must reject with the common failure outcome.

| Delta | Exact changed input |
| --- | --- |
| modifier order; missing; substituted; duplicated, separately | `[U(10),U(11)]`; `[U(11)]`; `[U(11),U(90)]`; `[U(11),U(11)]` |
| ingredient order; missing, separately | `[I2,I1]`; `[I1]` |
| first ingredient componentId; skuId; skuRevision, separately | `U(90)`; `U(91)`; `"14"` |
| first ingredient per-yield and required amounts | `q(12,1208,3)` and `q(12,453,3)` |
| first ingredient per-yield/required units | `q(90,1200,3)` and `q(90,450,3)` |
| first ingredient per-yield/required scales | `q(12,120,2)` and `q(12,45,2)` |
| first required quantity alone | `q(12,451,3)`, with I1 per-yield unchanged |
| merge the two same-SKU components | sole ingredient `(component U(15), SKU U(16), revision "13", per-yield q(12,2000,3), required q(12,750,3))` |

Independently, `1208×150/400=453`, `120×150/400=45` and `2000×150/400=750`.
Even lawful ratios/equal aggregate stock/equal physical quantities cannot replace
exact components or representations. The 451-only variant violates the exact
ratio; constructor refusal must be distinguished from checker execution.

## FORC-004 — original source prefix is exact in every reference field

**NOT_RUN.** Layer: pure value. Sources: OC exact prefix/no extra or changed
original source; RP/W reference constraints; OS §§3, 6.1, 12.

Each separate delta starts from A0 and must reject with no input modification.

| Delta | Exact candidate sources or changed prefix reference |
| --- | --- |
| reordered original prefix | `[F5,C28,C27,RA21,SA23,SA22]` |
| missing original | `[C28,F5,RA21,SA23,SA22]` |
| duplicate/substituted original | `[C28,F5,C28,RA21,SA23,SA22]` |
| extra original publication after prefix | `[C28,F5,C27,C28,RA21,SA23,SA22]` |
| routing reference interleaved into prefix | `[C28,RA21,F5,C27,SA23,SA22]` |
| C28.kind; id; revision, separately | `local.food.configuration-version`; `U(90)`; `"6"` |
| C28.digest | `993ae89ef7480edd74db4993358b632c9a72e089cb7edfbaddb320ab08c95f81` |
| C28.authorizedBy; signingKeyId, separately | `U(90)`; `U(90)` |
| F5.operationId | `U(90)` |

The altered digest is exactly SHA-256 of UTF-8 `{"value":"catalog-altered"}` with
no newline, not a native source. Every non-sequence variant replaces only that
reference at its original prefix index; the remaining prefix and suffix stay
fixed. No field may be substituted, normalized, deduplicated or borrowed from a
current publication to accept a changed original reference.

## FORC-005 — derived identity, ordered routes and version suffix obey shape

**NOT_RUN.** Layer: pure value. Sources: OC permitted extension; RP route/version
constraints; W identity/positive-version rules; OS §§6.1–6.2, 12.

Each separate delta starts from A0 and must reject with the common failure
outcome. `r1/r2` are A's first/second complete ordered route tuples.

| Delta | Exact candidate replacement |
| --- | --- |
| wrong derived candidate ID | `U(90)` |
| changed route version without its chosen version reference | routeVersionId `U(29)` and candidate ID `a495674d-67d3-1825-7734-dbe4535a8af4`; suffix remains `[RA21,SA23,SA22]` |
| reordered; missing routes, separately | `[r2,r1]`; `[r1]` |
| wrong; duplicate symbolic key, separately | second route key `U(90)`; second route key `U(18)` |
| duplicate station; nonpositive revision, separately | second stationId `U(20)`; first stationRevision `"0"` |
| missing route; missing station version, separately | suffix `[SA23,SA22]`; suffix `[RA21,SA23]` |
| duplicate station-version reference | suffix `[RA21,SA23,SA23]` |
| original publication used as station version | suffix `[RA21,SA23,C28]` |
| route version nonpositive storage revision; signing key, separately | suffix `[copy(RA21,revision="0"),SA23,SA22]`; `[copy(RA21,signingKeyId=U(24)),SA23,SA22]` |
| route version missing; mismatched operation, separately | suffix `[copy(RA21,operationId=null),SA23,SA22]`; `[copy(RA21,operationId=U(90)),SA23,SA22]` |

For suffix variants, the full source list is the fixed prefix `[C28,F5,C27]`
followed by the stated suffix. These checks do not establish native version/
station association, activity/channel claim, active state or warehouse authority.

## FORC-006 — defensive capture and returned collections retain checked facts

**NOT_RUN.** Layer: pure value. Sources: OC capture before validation/no input
modification/later mutation isolation; RP defensive storage; OS §§3, 6.3, 12.

Build A0 directly using retained mutable input holders for modifierIds,
ingredients, routes and sources. Call `requireOriginalFacts(Q,A0)`. Before any
caller mutation, Q/A0 equal their complete call-time facts; the checker has not
modified them. After success, reverse then clear each mutable holder. Attempt to
clear/reverse/remove items from each exposed returned collection where supported.
On every reread, the checked result equals the full A0 from FORC-001, including
exact I1/I2, original prefix, routing suffix and routes. Unsupported mutation or
mutation of a detached copy is allowed; stored checked facts must not change.
Q remains fixed. Constructor-level defensive retention is separate evidence and
must not be described as observation of the checker's capture timing. Using the
checked captured snapshot throughout asynchronous native verification is required
by FORC-N001 and remains UNBOUND here.

Capture-order variant: where public candidate lists retain a caller-controlled
holder, its first complete source-list read yields the exact A0 sources. Immediately
after that read completes, replace the holder with
`[C28,F5,C27,RA21,SA23,copy(SA22,operationId=U(90))]` before any later read.
Expected: success retaining the original complete A0, validating and returning
the captured original list rather than the later malformed holder. Arm this
mutation only after public candidate construction; if construction has already
captured the list, record that limitation rather than inventing checker-timing
coverage or bypassing the public value type.

## FORC-N001 — authentic literal-original verification and retained resources

**UNBOUND.** Layer: actual source/native. Sources: OC Mandatory literal-original
source verification and Limits; RP current preparation; OS §§3, 5, 6.1, 12.

Mandatory success obligations for both actual catalog adapters: first check
correspondence; use the future binding operation's actual literal original
`LocalCommerceOriginalSources`, not a reconstructed current view or unrelated
old Add cut. Verify the same active original recipe revision/publication and
authentic immutable output/ingredient SKU revisions; exact recipe/activity/channel
route claim and current chosen route/station operation versions; ordered distinct
active station targets and active selected warehouse;
full canonical rows, producing operations and retained source/write/claim
provenance. Read no replacement effective price or catalog cursor. Use the retained
checked snapshot throughout asynchronous verification/resource derivation.
Return the immutable complete observed resource union, including authority,
publication/signing/version references, warehouse identity/authority, stock, station and
snapshot aliases, retaining no borrowed source.

No genuine original-cut fixture or exact native resource-key set is specified.
Therefore no success input, signature trust or source result is bound here. The
values-v2 dummy S/references cannot substitute for that missing evidence.

## FORC-N002 — missing, corrupt, inconsistent or expired originals fail closed

**UNBOUND.** Layer: actual source/native. Sources: OC mandatory verification/
no default acceptance; RP failure policy; OS §§6.1, 12.

For both actual adapters, mandatory negative obligations include failed pure
correspondence; missing/corrupt canonical or immutable rows; wrong original
recipe/SKU revisions/publications; wrong route claim/targets/operation versions;
inactive original recipe/required station/warehouse; absent producing/provenance
facts; native I/O failure; and expired original-source loans. Historic signatures
alone cannot accept invalid
original-cut applicability. Every such condition propagates failure, with no
resource-set success, null/Boolean certificate or accepting fallback; source
checking performs no writes or execution grant.

Actual row/cut/failure fixtures are not provided, so these remain UNBOUND source
obligations. Pure-value passing results do not prove either adapter satisfies them,
and neither source case proves stored sidecar/order/batch membership or a native
conversion join.
