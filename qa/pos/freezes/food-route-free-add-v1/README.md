# Durable route-free FOOD Add — freeze v1

Required additive behavior for #28/#6. This freeze specifies intended behavior;
it is not an implementation, execution or acceptance claim.

The scope is saving authentic unpaid route-free FOOD additions, their immutable
quotation/price custody, compatible reads, original-result recovery and guards at
later physical ingress. Existing routed/form1/form2 behavior and all broader FOOD
requirements remain authoritative. This freeze does not decide activity disabling/
draining, nonmonetary original disclosure after revocation, or the paused broader
before-start restoration workflow.

There are 75 stable cases in cases.md. Fixtures, canonical UTF-8 strings, synthetic
identities, arithmetic and explicit missing bindings are in fixtures.json. The exact
requirements cut is in source-manifest.json. freeze.json hashes all four files; its
SHA-256 is the frozen identity reported with the design. All application cases are
UNEXECUTED. Missing bindings are UNBOUND, and the two unresolved policies are
UNDECIDED. None counts as passing evidence.

## Public fixtures with complete codec/structural expectations

| Family | Cases | Exact frozen expectations |
| --- | --- | --- |
| Add command forms/defaults/bounds | C01–C04, C07, byte part of C08 | Complete form3/form2/form1 goldens; canonical IDs/revision/quantity encoding; literal selection/service defaults; finite malformed/unknown/bound inputs |
| Selection grouping | codec part of C05–C06 | Anchored membership, homogeneous fields, modifier-set grouping and preserved per-selection list order; authentic membership remains separate |
| Stored rows | C10–C14 | Complete sidecar/portion envelopes and nested quotation fields; exact order/defaults/nulls; schema/body exclusivity; canonical-byte and Unicode refusals; exact 28,672/28,673 UTF-8 boundary |
| Quotation shape/identity/arithmetic | S01–S15 | Exact identity outputs; 8 activity/channel combinations; positive scalar/precision endpoints; exact division and overflow; component/modifier/route/reference bounds; Kotlin character/UTF-8 bounds; generation versus definition revision |
| Result/pending-intent integrity | public part of C08–C09, C16 | No capability-driven rekey/downgrade/rewrite or dispatch; exact business-result semantics; genuine durable result/intent/profile adapters remain unbound |

Stored sidecar kind/schema is sales.food.recipe-quotation /
sales.food.recipe-quotation/v1. Portion kind/schema is sales.food.portion /
sales.food.portion/quotation-v1. Both initial envelope revisions are 1; initial
preparation revision is 0. Default pickedUpAt is omitted. No stock, routing or
financial fields are added to these bodies.

The recipe crypto fixture uses the published Ed25519 signature message and compact
canonical wrapper. It contains only a public key, public signing-key identity and
signature. The opaque catalog payload labels are explicitly codec-only byte fixtures;
their hashes can be reproduced from the listed bytes, but they are not signed catalog
publications, native originals or trust grants. A source/whole-operation authenticity
check must reject those stand-ins. A valid signature or decoded DTO cannot establish
company/branch authority, current permission, native custody or business settlement.

The exact byte-limit fixture is a structurally bounded codec case. Its complete
source membership and long publication name are not an authentic selected catalog
fixture. Accepting its byte encoding does not accept it as a production Add.

## Production and public bindings still required

| Gap | Required binding | Affected cases |
| --- | --- | --- |
| M01 | Genuine registered quotation installation profile and sales.food.quotation.profile read v1 response; exact payload is not provided | C09, C15, production form3 selection |
| M02 | Actual protected Master/device/session admission, native durable store and normal/literal-original loan acquisition on each platform | Q01–Q07, P01–P21, R01–R06, B01–B07 |
| M03 | Authentic applied activity plus full earlier activation original; current/historical catalog, recipe, selected SKU, signing and pricing/policy sources | C05–C06 source portion, Q01–Q08, production authorization/pricing/originals |
| M04 | Genuine existing order/PRICE_BATCH/result/claim/resource/audit/outbox/producer and pending old form1/form2 originals | C08/C16 durable portion, P/R families and cancellation compatibility |
| M05 | Genuine compatible route/warehouse/station/stock and routed/native producer allocation; mixed and reserved/paid/unknown originals | B01–B07, mixed whole-order guard |
| M06 | Explicit real row storage generation 1 versus recipe definition revision 2, output SKU 3 and ingredient SKU 4 | S15 native portion, source/pricing/original production cases |
| M07 | Actual native fault cuts, lifecycle cancellation/termination/restart and coherent supported backup/restore | P07–P14, P18–P19, corruption/closure checks |

No full native/writer/RPC/profile/compatible-binding positive is supplied by public
DTO fixtures. Genuine binding inputs must be frozen separately before execution,
with actual source identities and unchanged oracles. The codec-only batch UUID is
syntactic; the public producer-derived business price-batch identity algorithm is
not given, so genuine recovery requires exact identity equality to the original
recorded batch.

Two existing owner decisions remain explicit: restrictions/draining for existing
unpaid checks when activity/channel changes (D01), and which current scoped route
may disclose a nonmonetary original result after permission/session revocation (D02).
Neither is inferred as an unconditional allow or deny.

## Business arithmetic and required effects

Two servings use bread 2 and meat 300 g, while both distinct meat components remain
separate. Saving Add does not reserve/issue them: bread remains 10, meat 1,500 g and
inventory carrying value 20,000 minor EGP. One batch plus two quotation/portion pairs
plus order gives 6 FOOD aggregate writes; eight portions give 18. No prefix may commit.

Original price is 2 × 11,000 = 22,000 minor EGP. New two-serving Add after the current
14,000 price uses 28,000, preserving the old batch; combined current check is 50,000.
Unpaid cancellation of one base serving leaves active payable 11,000, while the
original 22,000 batch and both immutable quotations remain preserved. The tier case
is 22,000 for one shared two-serving line versus 24,000 for two independent singles.
The illustrative mixed 14% tax case is net 20,000 + tax 2,800 = payable 22,800.

The later compatible Send boundary requires bread 8/meat 1,200 g and original
economics, or a complete zero-effect refusal. BeginCollection must bind/reserve every
unsent portion, including unbound work beyond a page, before locking money. These
required compatibility cases stay UNBOUND until genuine routed/native fixtures exist.

## Execution and acceptance

The five native Master variants are Windows, macOS, Android, iPhone and iPad; each
includes protected in-process access and a separate admitted cross-platform RPC
client. cases.md lists the finite transport/fault/lifecycle schedules and minimum
critical cases per native platform. A common/JVM/codec result cannot be promoted to
an Apple/native production result.

Original business IDs and engineering section citations are attached to each case.
This bounded freeze traces its applicable Add obligations; it does not claim coverage
or acceptance of all 141 original scenarios. Broader requirements remain required.
Production durable persistence/RPC/native verification, permission races, duplicates,
retry/cancellation/restart and supported restore are mandatory. Owner hands-on/device
acceptance remains separate, and central implementation and verification remain held.

Freeze corrections require a separately versioned requirements-derived rationale,
retaining this version's cases, fixtures, assertions and outcomes. Harness wiring must
not change expectations to fit observed implementation.
