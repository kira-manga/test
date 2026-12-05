# Route-free FOOD quotation: immutable and literal-original verification

Additive verification prerequisite for #28, following `FOOD-RECIPE-QUOTATION.md`.
This contract does not enable saved Add, a stored profile, stock or settlement.
Authority remains the original operational/catalog requirements, owner kitchen
availability directive and existing Master/current-original recovery rules.
The original quotation freeze and routed V1 contracts remain unchanged.

## Separate source verification port

`TransactionFoodRecipeQuotationVerificationSourceV1` extends the explicit
quotation-preparation port, with three mandatory suspending methods:

- `requireHistoricalQuotation(view, quotation)` verifies the exact immutable
  publication facts through the supplied normal source loan.
- `requireOriginalHistoricalQuotation(sources, quotation)` verifies the same
  facts through literal original sources and returns their recovery resources.
- `requireOriginalQuotation(sources, activity, service, catalogRevision,
  selections, quoted)` rederives the exact original recipe/pricing capture at
  `sources.recordedAt`, returning the capture's complete source-resource set.

There is no accepting default. A constructed quotation, signature alone, client
cache, inferred current view or transferable grant cannot supply original authority.
Missing/corrupt/incompatible original facts throw/refuse rather than returning
success, normal source absence or a newly priced substitute. These are read-only
source checks, not Master authorization, native custody or business settlement.

## Immutable recipe facts

Require the exact canonical signed recipe publication, valid signature for its
company/signing key, original publication identity and signing/producer references.
The selected active recipe, publication/revision, output SKU/revision, yield and
per-serving quantity, exact choice, ordered modifiers, description, pricing SKU,
ordered ingredients/dimensional arithmetic and signed symbolic route keys must
all match. Recipe publication references retain their exact original operation;
catalog publications do not fabricate one. All immutable reference generations,
digests, authors and signing identities must match actual source rows.

Complete selected SKU membership is the distinct union of output, pricing and
ingredient SKUs. Require signed immutable publications and their active original
revision, unit, scale and tracking facts, with exact dimensional recipe validity.
Extra, missing or mismatched references do not become a partially valid recipe.
Distinct ingredient components may use the same SKU without being collapsed.

These immutable checks do not consult today's replacement recipe, route,
warehouse/station, current prices or kitchen execution. They do not verify current
branch activity permission; that remains a separate authoritative operation check.

## Literal-original capture and economics

Use the original current cursor at the requested catalog revision, original
current recipe and its matching immutable publication, and original current SKU
rows matching all selected immutable publications. Selections remain exact and
ordered; each homogeneous commercial-line anchor is a member of the same batch.
Grouped quantity, selected output/recipe/revision/choice/modifiers and quantities
must agree with the original quotations. No source substitution or alias repair.

Resolve company/branch prices and policy activation from literal original rows at
original recorded time, using the unchanged pricing engine and provenance. Require
exact pricing snapshot bytes, ordered price-source facts and ordered quotations;
no current reprice, missing-price fallback, new rounding policy or approximate
ingredient amount. A two-serving original line at11,000 minor EGP remains22,000
when today's price is14,000; it is not rebuilt as28,000 during original validation.

Original verification does not require a route, warehouse, station, stock balance,
execution ownership, reservation, issue, task, collection or payment. It must not
invent those facts or write any business rows/effects. Captured source recovery
resources include all actual catalog/recipe/publication/signing/pricing dependencies.
The future saved operation must additionally close quotation/portion/order/batch
custody and every write/claim/result with genuine original producer/native ownership;
source verification alone does not install that storage-stage closure.

## Verification boundaries

Public signature/fact/price comparisons and source-resource closure are distinct
from genuine original-loan/native/persistence/RPC verification. Synthetic signed
fixtures may establish cryptographic/structural behavior, not native acquisition,
Master permission or business-operation acceptance. Whole positive integration
requires actual production paths. Missing legitimate fixtures remain UNBOUND.
Old routed original verifiers/bytes and existing form1/form2 refusals are unchanged.
No eager migration, SDK fork or central work is authorized by this contract.
