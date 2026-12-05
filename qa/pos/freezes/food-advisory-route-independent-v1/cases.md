# Cases — FOOD advisory route independent v1

All cases/variants are **NOT_RUN**. Exact finite variants and source-price references
are in fixtures.json. Public signatures are in public-contract.md; no source paths
are design authority. Existing FQP whole cases remain unchanged dependencies.

## Shared facts and effects

Reuse original FQP order/product/variant/cheese identities and exact line notes:
“no salt / بدون ملح” and “Seat 02 / المقعد 02”. The typed grouped fixture has two
configured portion IDs, quantity 1 each, sharing the original commercial line ID
anchored by a member of the same batch. Its total homogeneous commercial quantity
is **2**, line count **1**; no physical task count is inferred or created. The line
seat note is distinct from service.seatNote. Synthetic recipe/choice role mapping
requires genuine same-scope source validation; a typed codec fixture is not proof
that the authentic installed source exists.

Create reset has no target order yet; Add reset has the original A-owned empty,
unpaid/unlocked/unsent order, supplied existing revision 7, saved payable **0**.
Bind actual native identities/current revisions at a normal checkpoint; 7 is not
a newly created order rule. Bread/meat/cheese are 20 / 4000 g / 20; carrying value
7000, drawer cash 100000 minor EGP. Fix the cut after all setup/activation events.

Every advisory, refused, failed or canceled action has **ZERO** committed changes
to orders/revisions/lines/quotes/recipe snapshots/notes, stock quantity/value,
reservations/issues/tasks, payments/cash/offers/documents or business result/outbox.
Permitted read/security metadata is separate. No valid Create/Add/Send/collect is
submitted. Require actual fresh independent durable readback for that assertion;
return-only or mocked-call observations do not prove persistence. Price supplies
no stock/fulfillment/Send guarantee and cannot change a protected saved amount.

## FAR-V1-01 — existing bytes, canonical digest and public bounds

**Bounded slice FAR-U01; common/public codec.** Six variants are CREATE-BYTES,
ADD-BYTES, WHITESPACE, LIST-ORDER, UNKNOWN-KEY and BOUNDS.

Construct the public typed Create/Add fixture without submitting the command.
Preview encoding must byte-equal LocalFoodCodecV1.encode(request), and the public
read key/payload must be sales.food.selection-preview version 1 and those bytes.
Normalize whitespace-expanded valid JSON back to existing typed canonical bytes.
Independently hash those bytes with SHA-256; raw whitespace is not digest input.
Reversing the two typed portions preserves that supplied list order and changes
canonical bytes/digest; no list-order equivalence is declared.

Strict decode rejects an unknown forgedActorId key. Three independent text-bound
mutations are itemNote=241 ASCII x characters, seatNote=161 ASCII x characters,
and either note containing U+0001; each refuses without clipping/deletion. Quantity
0/-1 is separately rejected in FAR-V1-03. Other existing public bounds remain the
unchanged contract, not whole-slice passing claims.

Available.requestDigest verification needs a genuine result; caller-built Data/
Available DTOs are no evidence. The server ReadContext.semanticDigest is a different
query-v1 scope/actor/key identity, never an operation ID or saved-work authority.

## FAR-V1-02 — route absence leaves valid advisory pricing

**Bounded source slice FAR-U02; L2/L3/L4 acceptance UNBOUND.** AVAILABLE,
ROUTE-MISSING, ROUTE-INACTIVE, WAREHOUSE-MISSING, WAREHOUSE-INACTIVE,
STATION-MISSING, STATION-INACTIVE, PAPER, PAPER-OUT, KITCHEN-UNAVAILABLE reset
independently with authentic recipe/SKU/choice/modifier and pricing facts valid.

prepareSelectionPreview must produce complete advisory pricing for the exact
selection despite each named execution condition. Original base 10000 + cheese
1000 = unit **11000**; homogeneous quantity 2 gives line/order **22000 / 22000**.
Inclusion is explicit, tax/discounts/charges are 0 and both exact notes/identities
remain. No missing routing warehouse fallback, new stock/route/station, dropped
modifier, fabricated zero/partial result or minted Send support is accepted.
Paper-only/unavailable printer does not cause a ticket or digital support claim.
Actual price/catalog storage failure is FAR-V1-06, distinct from kitchen unavailable.

A synthetic source stub returning desired numbers does not qualify this slice:
wire the actual production source adapter to bounded authentic source records.
A missing genuine source fixture is UNBOUND. Master/native/RPC acceptance is separate.

## FAR-V1-03 — authentic selection failures remain failures

**FAR-U02 source validation plus public quantity constructor.** RECIPE-MISSING,
SKU-MISMATCH, CHOICE-INCOMPATIBLE, MODIFIER-INCOMPATIBLE and INVALID-QUANTITY.

Missing actual recipe, wrong output SKU, incompatible choice or incompatible original
cheese refuse explicitly and safely. Kitchen availability cannot repair them.
No equal-label substitution, implicit note deletion, silent cheese removal or
10000/20000 fabricated answer. Literal 0/-1 cannot become positive quantity.
Full source graph/precision/overflow/authentication expectations in existing FQP
remain retained and NOT_RUN; this focused slice does not replace their inventory.

## FAR-V1-04 — price, grouping, tier, tax and channel remain exact

**Bounded FAR-U03 price companions; genuine profiles required.** GROUPED-TWO,
CURRENT-COMPATIBLE, BRANCH-CURRENT, BRANCH-STALE, TIER-TWO, INCLUSIVE-14,
EXCLUSIVE-14, LINE-TAX-HALF-UP, TAKEAWAY and CREATE-DELIVERY.

All positive source rows have unavailable routing but authentic declared pricing:

| Fixture/variant | Selected unit | Candidate line/order | Exact source condition |
| --- | ---: | ---: | --- |
| Original grouped two | 11000 | 22000 / 22000 | Same one homogeneous line, exact original notes/options |
| Compatible locally active | 14000 | 28000 / 28000 | Base 13000 revision 6 + cheese 1000, recipe 2 |
| Current branch override | 13000 | 26000 / 26000 | Separate base 12000 referencing active company context revision 5 |
| Stale branch override | 14000 | 28000 / 28000 | Activated same-context revision 6 supersedes the revision-5 override |
| TIER-MIN2 | 10000 | 20000 / 20000 | Base 9000 + cheese 1000; quantity 2, line count 1, eligible priority 10 |
| INCLUSIVE-14 | 11400 inclusive | 22800 / 22800 | Net 20000, tax 2800 already inside gross |
| EXCLUSIVE-14 | 10000 exclusive | 22800 / 22800 | Net 20000, tax 2800 added once |
| LINE-TAX-HALF-UP | 10002 exclusive | 22805 / 22805 | Net 20004; exact tax 2800.56 rounds to 2801 at declared line-tax boundary |
| Declared TAKEAWAY | 14000 | 28000 / 28000 | Separate explicit channel base 13000 + cheese 1000, zero charges |

No count-of-rows tier, doubled unit price, cross-line/SKU/channel aggregation or
physical-task scope is inferred. Inclusive/exclusive/rounding rows retain the
existing **illustrative** 14/100 profiles; original FQP tax remains zero. No legal
Egyptian food rate is selected. The last profile cannot multiply a rounded gross
unit into wrong payable 22804; its genuine declared whole-line half-up profile
must bind before PASS. A missing required profile/source gives explicit safe
unavailable; no other fiscal boundary substitutes for the frozen one.

The existing Create constructor expressly refuses DELIVERY; a supported service
label alone does not establish branch capabilities or a channel-price fallback.
Takeaway must use its declared active price with no hidden delivery/service charge.
FQP pending-intent/unrelated-release companions remain preserved dependencies.

## FAR-V1-05 — immutable prepared capture

**Bounded FAR-U04; actual prepared source adapter.** CAPTURE-THEN-ACTIVATE.

Prepare the original authentic no-route selection, then change the underlying
synthetic activated source to compatible revision 6. Quote the held prepared value
using frozen snapshotId/time: it retains captured **11000 / 22000 / 22000**, original
inclusion/source facts and scope. A separate fresh preparation gives
**14000 / 28000 / 28000**. Never mix old unit/recipe and new total.
PreparedFoodSelectionPreviewV1 exposes scope and quote only; it supplies no routable
recipe snapshot, reservation, saved quote or Send support. Existing saved preparation/
quote contracts remain separate. This unit capture check does not grant fresh
Master authorization to a former context; current protected read rules still apply.

## FAR-V1-06 — protected authority, stale reply and failure

**Required actual Master/persistence/RPC/app acceptance, UNBOUND.** WRONG-OWNER-SCOPE,
CURRENT-DENIAL, STALE-REVISION, CANCELED-OR-SWITCHED and STORAGE-FAILURE.

Issue real direct queries for A's exact IDs from ordinary B/wrong branch/company;
activate actual session/device/account/preview permission denial while an earlier
response is held. Current safe denial discloses no protected source/price/order/
notes; claimed actor fields, cached grants or digests grant no authority. Denial
must occur at the protected Master boundary, not just hidden UI.

After establishing current order revision 8 or catalog revision 6, old expected
7/5 refuses/conflicts without silent rebase or effects from the new cut. A former
reply delivered after cancellation/Back/account switch cannot reactivate A's editor,
migrate private data to B, autosave/send/pay or enable fresh confirmation. Genuine
barriers, not sleeps/private-state injection, are required. Fresh eligible reopening
requires a new protected read. Retained FQP full late-reply/lifecycle cases stay whole.

Actual outer storage failure or truncated transport cannot publish provisional
ReadReply.Data/partial pricing; Data appears only after complete outer read succeeds.
Report safe unavailable/failure, never complete-empty/zero success. Internal result
constructors are not usable evidence factories. All effects remain ZERO.

## FAR-V1-07 — persistence and saved-work boundary

**Actual L2/L3/L4 whole acceptance UNBOUND.** DURABLE-ZERO, PROTECTED-QUOTE,
SAVED-GUARDS. All earlier actions require the global durable zero-effect assertion.

Separately seed FQP-PROTECTED-ORIGINAL at **22000**, original quantity 2, exact IDs/
notes/recipe/actor/history. Preview compatible current **14000 / 28000 / 28000** in
another empty editor without route. Saved original stays **22000**, without retagging,
recipe/quote rewrite, issue/payment/tasks/refund or business result. Provisioning is
setup, not this slice's Save/recovery outcome.

Bind the actual existing saved Add source/routing and Send support prerequisites.
Advisory prepared price/digest cannot satisfy absent routing/source/stock/current
ownership/revision/session/device/permission guards. Existing saved APIs are
unchanged; sending still needs applicable execution support. No valid route-less
Create/Add success is performed or claimed. The owner’s wider blocked unpaid
draft/add outcome remains separate; missing saved-contract binding is UNBOUND.

## Execution limits and retained coverage

FAR-U01..U04 are bounded public/common/source slices only. Use the actual production
source adapter; a custom stub emitting desired prices is not source-adapter proof.
Actual installed-app/Master/RPC paths require genuine source/authority/storage and
independent fresh cuts. Missing fixture/profile/barrier prevents required assertion
and whole-case PASS, even if a common slice passes. All records are NOT_RUN now.

L2 requires each genuine production SQLite driver. L3 needs actual protected same-
device and admitted LAN query, genuine outer-read publication and current authority.
L4 needs installed Arabic RTL/English LTR touch/keyboard paths. Required native roles
are Windows/macOS/Android/physical iPhone/physical iPad client and Master. N1/N2 are
local baselines; N3/N4 response/cancellation/truncation, N5 storage/lifecycle, N7 active
authority/catalog change and N8 paper unavailability remain separately unbound.
Central is deferred. No fake central or copied live data qualify.

Existing FQP-V1-01..08 numeric/security/stale/quantity/lifecycle/zero-effect expectations
remain preserved NOT_RUN dependencies, not this slice's passing results. No original
whole scenario/gate, full FOOD Save/Send, 141-case inventory, platform or owner
acceptance is completed. Corrections need a new independently derived version.
