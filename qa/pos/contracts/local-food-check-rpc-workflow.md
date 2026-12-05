# Owner unpaid food-check RPC profile

## Scope and authority

`FOOD_CHECKS` is an explicitly selected, closed local application profile.
`FOOD_CHECKS_ONLY` is its shared presentation subset, not an employee grant.
It connects existing owner unpaid draft creation and activity-protected quoted
Add through actual Master/Client services. Platform adapters supply genuine
native custody and admission; no platform supplies substitute business policy.

The fixed additive procedures are `pos.food-check.read`,
`pos.food-check.execute` and `pos.food-check.lookup`, version 1. Existing business
command formats, original identities, schema versions and authentication rules
remain unchanged. The registered route fixes the profile; caller data cannot
select a stronger profile.

The admitted command key is `sales.food.stock`, version 2, restricted to the
existing `ActivityProtected` draft and `ActivityProtectedQuotedAdd` bodies.
Legacy preparation, unquoted Add, financial and station bodies are not admitted.
Read membership is restricted as follows; each installed handler still validates
its exact canonical selector/body and current authority:

| Existing read key | Admitted selection |
|---|---|
| `sales.food.read` /1 | Own checks or exact Order |
| `sales.food.check-kitchen.read` /1 or /2 | Exact Order |
| `local.food.menu` /1 | Existing bounded menu/recipe selection |
| `sales.food.quotation.profile` /1 | Exact empty discovery body |
| `sales.food.selection-preview` /1 | Add only, never Create |

Fixed original Lookup membership is the same Draft/form2 and quoted Add/form3
command/action pairing. Old forms outside that membership remain retained and
inert; this profile does not dispatch, look up or acknowledge them. A mixed
incompatible pending set is unavailable, not an invented empty successful set.

Current Master employee/session/device/policy and exact resource authorization
are required independently of Client state. Existing owner-private and
activity-specific checks remain authoritative. Connection availability, UI
hints, cached permissions and notifications do not grant access.

## Shared workflow

- Own-check discovery, exact check selection and recipe/menu selection supply
  only existing authorized projections needed for Draft/Add. A denied or
  unavailable read is not a successful empty page or zero amount.
- Fresh Draft uses the existing draft form 2. Fresh Add uses the existing
  activity-protected, quoted form 3. Actual activity, order generation, recipe
  selection and quoted-source qualification remain required.
- An authorized empty unpaid check shows `NO_UNSENT_WORK` with zero unsent
  portions even when kitchen sending is unavailable. A nonempty unpaid check
  whose sending support is unavailable remains visibly blocked.
- Draft/Add may remain available when kitchen sending is unavailable, subject
  to their own current Master requirements. Neither action reserves or issues
  stock, creates kitchen tasks, locks a collection or takes payment.
- Send, station execution, service/handover, cancellation, financial workflows,
  floor/table administration and other business editors are outside this profile.
  Their exclusion is not a successful business result or a statement that those
  workflows are unnecessary.

## Original-operation continuity

Review and durable Stage precede a separate Submit. Recovery retains the exact
original actor, device, branch, operation, command and canonical body. It cannot
reprice, reselect a newer recipe/order, allocate a replacement operation or
reinterpret an old form as a new form. An incompatible retained original stays
inert with its recovery identity preserved for its compatible workflow.

Execute/Lookup use the existing genuine original-result path. Current Master
disclosure requirements are rechecked against authoritative original sources;
Client form fields do not establish original ownership. Matching typed terminal
results must be qualified and durably remembered before application ACK.
Uncertain, inconsistent, denied or unavailable results do not become recorded
success or authorize forgetting the original.

Navigation/session retirement clears private presentation and prevents late
callbacks from repopulating it. Unresolved durable original evidence is not
erased by that presentation cleanup.

## Verification boundaries

Requirements: `OWNER-FOOD-KITCHEN-AVAILABILITY.md`,
`OWNER-FOOD-EMPTY-KITCHEN-STATUS.md`, `LOCAL-FOOD-ACTIVITY-AUTHORITY.md`,
`LOCAL-FOOD-GUARDED-ADD.md`, `LOCAL-FOOD-ROUTE-FREE-ADD.md`,
`LOCAL-FOOD-QUOTATION-INSTALLATION.md` and
`LOCAL-FOOD-QUOTATION-KITCHEN-OBSERVATION.md` in this QA tree.

This contract is not evidence of implementation or execution. Exact source
fixtures and stronger whole-workflow/native/persistence/RPC/restart assertions
require their independently fixed bindings. Official P2pKit issue
[#543](https://github.com/p2pKit/P2pKit/issues/543) still blocks durable application
acceptance before terminal transport Receipt; application ACK does not satisfy
that separate requirement. Device tests belong in POS #63 and owner acceptance
in #61; missing production integration remains development work in #59.
