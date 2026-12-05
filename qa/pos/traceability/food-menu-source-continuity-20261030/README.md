# Shared unstaged food source continuity — 30 October 2026

Bounded shared implementation for #50, related #14/#28/#40; verification #42/#59.
Development remains incomplete. Owner/device acceptance is separate in #61;
central implementation and verification remain held.

## Integrated change

The common menu draft captures original selected SKU, modifier IDs and configured
portion quantity as refusal-only coordinates, not cached authority. Fresh exact
source joining preserves recipe/choice/order/serving identities and editable notes.
For compatible **unstaged** input only, the expected catalog and recipe versions
adopt the accepted current values before existing schema/order/unit/identity checks.
Missing or incompatible original selections refuse; equal-label alternatives never
replace them. Prior protected details and confirmation retire. Refresh/restoration
never automatically stages or submits. Staged/unknown original bodies are unchanged.

An independently specified late-reply check exposed a cleanup defect: accepting a
newer denial changed the entry leave guard, then stale-ticket cleanup overwrote
that denial with generic unavailability. Cleanup now preserves an already observed
`readProblem == DENIED`, while retaining all private-state/ticket retirement.
Original operation/result-read projections retain their existing `UNAVAILABLE`
semantics and original identity/recorded knowledge. No permission, Master policy,
RPC format, database schema or native adapter changed.

Separate source and harness reviews accepted these bounded changes. The tests
were wired after the independent seven-case v1 freeze, without changing its inputs,
assertions or expected outcomes. This record publishes behavior and actual evidence only.

## Source and actual verification

Source binding: base `8ae3df829f46709acd2791bff66ec0ed24ff32c2` plus the three
production files and two common-test files in the commit containing this record.
No production/test edits followed the successful run before integration.

- Production: `ui/app/commonMain` — `LocalFoodWorkflowDraft.kt`,
  `LocalFormInput.kt`, `LocalWorkflowController.kt`.
- [Menu harness](../../../../apps/pos/ui/app/src/commonTest/kotlin/com/ukkera/pos/app/FoodMenuCurrentSourceRestorationTest.kt).
- [Late-reply harness](../../../../apps/pos/ui/app/src/commonTest/kotlin/com/ukkera/pos/app/FoodSourceContinuityLateReplyTest.kt).
- [Independent v1 freeze](../../freezes/shared-food-source-continuity-v1/README.md),
  identifier `f341feb9e4e092e96da90459a4ffaba9bbce53ab5596becff4975af3c86960c2`.
- [Assertion/result mapping](RESULTS.csv).

```sh
./gradlew :ui:app:jvmTest :apps:android:compileLocalTestingKotlin \
  :apps:desktop:compileKotlin --offline --console=plain
```

**Final run: exit 0, 73 methods passed, zero failures/errors/skips.** All three
new menu methods passed. Both new late-reply methods passed their four controlled
schedules (both lookalike delivery orders; held root and held supplemental denial
replies). The 68 unchanged UI/runtime/navigation/session methods also passed.
UI JVM production compilation/test execution, shared UI Android compilation and
Android localTesting/Desktop entry compilation executed. JVM test compilation was
compatible/up-to-date from the initial run; it is not claimed as newly executed.

**Preserved initial run:** 73 methods, 72 passed, one failed before delivering the
held old reply: expected `DENIED`, observed `UNAVAILABLE`. Android/Desktop entry
tasks did not execute after that failure. The diagnosed source cleanup correction
was rerun with the same tests and expectations. The failure is historical, not a
pass and not evidence that all late schedules executed in that first run.

## Binding limits and remaining work

These are controlled runtime/controller slices, **not** current Master/native
persistence/admitted RPC, durable authentication rotation/catalog activation,
stock/money consistency, installed UI, Apple or physical-device acceptance.
Controlled zero-call assertions do not replace independent Master business readback.

The menu binding uses supported FOOD_CREATE and fixes actually generated original
order/serving IDs before replacement. Frozen product maps to output SKU, variant to
recipe, cheese option to its complete choice/modifier. It does **not** substitute
for the revision-7 empty-order FOOD_ADD path, editable quantity 2/exactly one saved
commercial line, 22000→28000-minor economic assertions or price presentation.
Those bindings remain unverified. Later-edit/ambiguous-refresh/staged-original,
full capacity traversal, genuine source/authority/persistence/restart/RPC and all
required platform variants remain incomplete.

The ordinary-offer reason clause remains unbound: originals establish a reason
for manager reassignment, not universally for an ordinary offer. BG-06 prescribes
no presence/deletion oracle for an incompatible unstaged checkpoint. Neither
ambiguity is resolved by inventing business semantics or weakening the freeze.
All **seven whole SFC cases remain NOT_RUN**. No Feature closure, owner-ready APK,
full local completion or product acceptance is established.

### Quantity and empty-order prerequisites confirmed by source review

The unchanged [SFC-01/03 requirements](../../freezes/shared-food-source-continuity-v1/cases.md)
require one saved commercial line with quantity two and payable 22000/28000.
The original operational specification also requires quantity-scoped preparation
and cancellation; KIT-01 requires two portion tasks for two burgers. These are
not permission to under-allocate ingredients or lose independent preparation.

The current production path cannot satisfy that combined outcome:

- `LocalFoodProducer.newPriceBatch` requires each quote's line ID and portion ID
  both equal the selection's portion ID. `FoodBodyV1.Portion` binds that same ID
  to one preparation state and its configured recipe portion quantity.
- `LocalCatalogFoodSource` requires the selected quantity equal the signed
  configured portion quantity and derives ingredients for that single portion.
  Merely making the UI quantity field editable is therefore insufficient.
- `requireFoodEnvelope` requires at least one portion and price batch for an
  existing order. The frozen revision-7 order with no quoted line still lacks a
  genuine empty-order creation/storage/history binding; a controlled empty reply
  would not establish it.

Required next outcome: preserve the original commercial line/quantity/notes while
retaining exact independently managed physical quantities, pricing allocations,
ingredients and original recovery. An explicit commercial-to-physical relation is
one concrete solution, not a newly imposed business requirement. Its command,
stored/read/history compatibility must be resolved together; legacy originals and
frozen expectations cannot be weakened. No quantity workaround, two-line substitute,
empty production fixture or successor format was implemented by this source review.
