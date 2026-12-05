# Guarded FOOD Add — specification v1

**READY FOR FREEZE. All 19 cases are NOT_RUN.** This directory specifies 12 focused public wire/form/preview/reconstruction/result cases and seven required production integration families for #14/#28/#25/#50/#51.

[cases.md](cases.md) defines the assertions; [fixtures.json](fixtures.json) fixes synthetic IDs, revisions, ordered payloads and independently calculated amounts. `wireGoldens` contains complete compact JSON strings. Other fixture field names describe observable inputs/projections; they do not declare production APIs or database schemas.

Current Add form2 uses `sales.food.stock` v2 / `ACTIVITY_PROTECTED_ADD`. Explicit Add form1 keeps its selected legacy bytes. Staging, preview, reconstruction and result rendering dispatch zero mutations. Saving Add alone leaves ingredients, reservations, kitchen tasks, collections and cash unchanged.

The expected two-burger addition is EGP 300.00; a café check retaining an earlier EGP 100.00 portion becomes EGP 400.00. The measured fixture is exactly 1.25 kg × EGP 25.00 = EGP 31.25. Actual Master/persistence/RPC, authority races, native restart/restore and supported platform evidence remain required.

`UNBOUND` identifies an unspecified error, policy or harness binding; it is never a pass. In particular, do not infer an authoritative revision from renderer input, fabricate digest goldens, infer draining/disclosure policy, accept route-less quotes, or substitute codec/preview evidence for production integration. Central implementation and verification remain held. Owner/manual acceptance is separate.

Inputs are the assigned [guarded-Add contract](../../contracts/LOCAL-FOOD-GUARDED-ADD.md), [activity-authority contract](../../contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md), [kitchen directive](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md), permitted original requirements and explicitly assigned public routing/read contracts. Exact section and original scenario/gate mappings are in cases.md. Preserve this version unchanged when freezing and executing; corrections require a separately versioned requirements-derived rationale.

