# Ordinary cold FOOD check — catalog-coordinate adjunct

**Version 1.0.0 · 6 November 2026 · FROZEN before source binding/execution · NOT RUN.**
Variant `OFC-COLD-CATALOG-RELEASE5-1` maps to **OFC-COLD-101–108** in the unchanged
[cases.md](cases.md) and [fixtures.json](fixtures.json), version 1.1.0. The
[catalog-coordinate overlay](catalog-coordinate-v1.0.0.fixtures.json) gives a
separately versioned source interpretation, not execution evidence.

## Rationale and exact changed interpretation

The base has `catalog_revision="5"` for Restaurant and Café but does not identify
its coordinate domain. That generic field alone cannot prove a company release,
a SKU publication, or a quotation cursor. The original files remain unchanged,
unexecuted and unqualified for this distinction; this adjunct does not assert
that the original meant the following interpretation.

**Only in this new variant**, retain literal **"5"** as the independent publication
revision of an authenticated, activated **CompanyCatalog release**. Bind its exact
company, stable catalog ID, release publication ID and content digest separately.
The two companies have separate catalog identities/native sequences. Per-SKU
publication IDs/revisions, product IDs/revisions and the branch quotation cursor
are **different coordinates**, even when a revision number happens to be equal.

Bind the **actual current local quotation cursor** independently before creating
the seed. Each genuinely new quotation uses the actual current cursor captured
before that original request; never copy release revision "5" into the existing
expected-catalog-revision request input by numerical analogy. These are explicit
source-coordinate bindings in the new variant, not a silent rewrite of "5" or an
assertion that the original raw request can be used unchanged. No branch-counter
value, increment count or implementation storage behavior is prescribed.

Sources: [catalog release contract `CSR-CONTRACT-1`](../../contracts/catalog-release-source.md),
CSR-01–09; [route-free Add contract](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md),
“Compatibility and admission”, “Authentic capture and durable representation” and
“Original ownership and reads”; [V3 current amount contract](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE-V3.md),
“Business boundary” and “Compatible protected read”. Original
[domain blueprint §§2.2/4.1/4.3/5.2–5.4](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
[company catalog §§1/3/6](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md)
and [operational specification §3](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
require company-scoped publication, exact products/recipes/prices, current effective
new quotes and immutable original recovery. Original scenario/gate references are
TAX-01/03/07, REL-04/10, Q-DB-02/03/06, Q-RES-02/09 and Q-SEC-06/09 in the
[acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) and
[quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md).

## Additional setup/source assertions

All assertions below are **NOT RUN**. They qualify this variant's source bindings
and retain every mapped base assertion; they do not add another cold business
workload or substitute controlled supplied content for genuine production custody.

### OFC-CAT5-S01 — separate authenticated company release

Before seed business operations, provision each company's own complete signed
`CATALOG_RELEASE_V1` history at revisions **0, 1, 2, 3, 4, 5**: no predecessor at 0,
then each exact previous publication ID/revision/digest, no gaps/rewrites/reused
publication identity, unchanged company and stable catalog ID. Record exact
native completion and authenticated original membership, not only a signed DTO.
A first activation may select complete release5 after verifying the whole chain;
there is no requirement to activate 0–4 at the branch or advance a quote cursor
five times. Signing alone is not activation.

Signing uses the legitimate already-provisioned native company owner and exact
completed member history, with actual head approval; a signature-only substitute
does not prove ownership. Activation uses current delegated Master
CATALOG_ACTIVATE/ADMINISTER authority and the actual expected active storage
revision. Do not infer administration grants from a role label or elevate an
ordinary cashier. Assert the immutable activated release5 original,
its separate active pointer, exact native completion cut and exact current branch
SKU copies. Freeze the whole ordered bounded manifest and its exact SKU publication
IDs/digests, SKU IDs/revisions and complete matching product bodies/IDs/revisions.
Required members cover the fixture's actual selected output and ingredient SKU
roles; do not replace products, infer missing variant/product provenance or collapse
members because a check groups portions. Keep the original recipe revision1,
component quantities/dimensions, serving selections and prices. Release activation
has only its documentary result/audit/outbox effects, not SKU/cursor rewrites,
assortment changes, stock actions or money. It occurs before the base seed cut.
**Maps:** all eight cases. **Sources:** CSR-01–07/09; D §§2.2/4.1/4.3; TAX-07,
Q-DB-02/03, Q-SEC-06/09.

### OFC-CAT5-S02 — independently pinned quotation source

After qualified provisioning and before the seed's first quote, record the actual
current branch quotation cursor as `restaurant_quote_cursor_at_seed` or
`cafe_quote_cursor_at_seed`, using the existing canonical revision encoding.
Record the genuine current activity, signed recipe/matching immutable publication,
selected output/choice/modifier/serving facts, every selected SKU publication and
dimension and pricing source. Assert all source facts against the fixed base
business inputs before creating the seed. Retain the actual original operation's
recorded time and committed source cut in producer proof before any cold cycle;
do not invent a caller time field or derive timing from a later current view.
Bind only unspecified identities/source coordinates, not prices, recipes,
quantities or states.

The release5 source must independently match its company/manifest/current activated
members. The quotation's real producer/resource/native joins must independently
close over its own literal original sources and cursor. Neither source proves the
other. This adjunct invents no FOOD wire field or direct release foreign key and
never substitutes a release reference for a required quotation dependency.
**Maps:** all seed creation; every fresh quote in 102–106/108 setup.
**Sources:** CSR-01/02/05/09; Add capture/original ownership; O §3, TAX-01/03/07,
Q-DB-02/03.

### OFC-CAT5-S03 — cold preservation, not fresh activation

Assert the literal qualified seed before the base cold cycle. After actual orderly
shutdown/native close and fresh-handle reopen, verify separately the same activated
release5 original/manifest/company, retained native completion evidence and each
original quotation's exact cursor, recipe/SKU/pricing/producer ownership. Compare
against the pre-close binding, not a reconstruction from a current equal number.
Do not re-activate configuration, regenerate publications or reprice/rekey old work
to make a read succeed. Existing results/actors/dependencies/outboxes remain original.
All base quantities, individual preparation/service states, stock/tasks and exact
payable/outstanding values survive. **Maps:** 101–108 as applicable.
**Sources:** CSR-08/09; Add original ownership; V3 complete-source boundary;
REL-04/10, Q-DB-02, Q-RES-09.

### OFC-CAT5-S04 — fresh cursor versus immutable original retry

For a fresh 102/103/105/106 quotation, capture and record its actual current local
cursor before forming the original request. Keep exact original order revisions,
actors, operation IDs, quantities and prices. For 106, form both original candidate
requests from the same protected configuration cut before the unchanged serial/race
schedules; retain the one-commit/REVISION_CONFLICT oracle. No injected catalog change
may replace that case's intended order-revision conflict. EDIT/MOVE retain their
existing permitted inputs; this adjunct adds no cursor field to an operation that
does not accept one. Current authority is still required; release/cursor availability
cannot authorize the denied 105 append.

For 104 and its 108 setup/recovery, pin the original quote cursor, exact source
coordinates and canonical request before submission; retain the actual original
recorded time/result/source cut from the genuine initial commit before the cold
cycle. Lookup and both identical retries retain those literal originals, even if
the currently available cursor differs; never refresh/rewrite the request or
reinterpret its sources. The
changed-quantity retry changes only the frozen quantity/selection input, retaining
the original cursor and all other original fields: OPERATION_PAYLOAD_MISMATCH and
no effect remain exact. Other-actor retries remain denied/conflicting without
protected original disclosure. Original recovery proves actual original result/
actor/created IDs/revision, not today's catalog. **Maps:** 102–106/108.
**Sources:** CSR-08; Add compatibility/original recovery; D §§5.2–5.4, REL-04,
Q-RES-02, Q-DB-03, Q-SEC-09.

### OFC-CAT5-S05 — no coordinate/source substitution

A SKU publication, branch cursor, another company's catalog or unrelated revision
"5" cannot qualify release5. Missing/unreadable/inconsistent required release/native
membership leaves this variant's setup/source qualification unavailable; do not
claim a valid catalog from supplied bytes or edit the expected source claim.
Missing/incompatible current quotation facts refuse fresh Add without business
effects; missing/corrupt required original FOOD sources refuse the dependent complete
read, never an accepting null/zero or page/history fallback. For 107/108 retain the
exact original fault definitions: especially, all conclusive original-outcome proof
must truly be unavailable before claiming 108's unknown branch. Restore coherent
original evidence and recover only its same original committed result.

A documentary release qualification gap is not a prescription to disable every
branch read or invent a release dependency absent from the selected FOOD contract.
No source repair, fabricated native completion, direct-storage seed or alternative
API is permitted. Rejected/unresolved attempts retain all base no-effect assertions;
authorized original refusal/security bookkeeping remains allowed.
**Maps:** setup, 105/107/108. **Sources:** CSR-01/02/05/08/09; Add source refusal;
V3 complete-source boundary, Q-DB-06, Q-RES-02/09, Q-SEC-06/09.

## Unchanged values, explicit selection and gaps

There are **no business-oracle changes**: Restaurant seed 30000 and Café 36000;
102 last edit 33000/44000, unrelated 6000/16000; 103 ADD and 104/108 recovery
39000/52000; 103 EDIT 36000/44000; 106 one-unit winner 33000/44000 or two-unit
winner 36000/52000. Exact base prices, recipe revision1/components, stock, states,
identities, quantities, authority, original retry/fault outcomes and zero effects
remain authoritative. No new physical or monetary operation follows from a catalog.

This catalog variant **does not silently select an identity variant**. If using
[identity-only version 1.0.0](identity-only-v1.0.0.cases.md), explicitly record both
`OFC-COLD-CATALOG-RELEASE5-1` and `OFC-COLD-ANCHOR-GROUP-1` with their versions before
seed creation. Its exact frozen group/portion bindings apply only when selected;
otherwise this adjunct leaves the base raw identity issue unresolved. Neither
original v1.1.0 nor the earlier candidate is thereby approved. Other frozen adjuncts
and workload questions are unchanged and not resolved or implicitly selected here.

Supporting L1/document/source-content checks do not establish genuine authenticated
CompanyCatalog/member native ownership, actual Master activation, durable FOOD
producer custody, native cold reopening or admitted RPC. Required production
L2/L3/L5 and the original network/platform paths remain unchanged. L4/L6 device and
owner campaigns stay separately unrun under the [owner device directive](../../requirements/OWNER-DEVICE-VERIFICATION.md).
Record exact source/cursor/native bindings, selected variant set, production revision,
runner/driver/platform and actual outcome before execution. Unavailable bindings are
gaps, not PASS or permission to change the seed. **Every application case is NOT RUN;
central implementation and verification remain held.** Retain originals and this
version before any later correction.
