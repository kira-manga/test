# Ordinary FOOD current-state recovery

Owners: [#51](https://github.com/ukkera/kmp-apps/issues/51),
[#12](https://github.com/ukkera/kmp-apps/issues/12),
[Epic #6](https://github.com/ukkera/kmp-apps/issues/6) and
[#59](https://github.com/ukkera/kmp-apps/issues/59).
Source increment based on `85ef2eaf`; the owning Issues link the integrated revision.

## Implemented and reviewed boundary

The shared cold-history path no longer requires the entire FOOD estate to be
empty. It traverses the complete current aggregate and claim tables, selects all
fixed FOOD kinds and namespaces, and retains the genuine original owners for
their last writers. Selected current rows and claims must match the originals'
literal AFTER effects through complete reads before typed FOOD state is created.
The installed FOOD producer still validates the business relationships.

Current stock references use the same native source: exact current keys,
generation-one issue history, complete membership indexes, original producers,
claims and canonical projections. A row count, copied snapshot or stored
verification flag cannot substitute for those checks.

The current-state borrowing phase requires the same native session, completed
history, exact active scope and the actual completed native parent. Unlike an
earlier-command lookup, it may include that genuine tip; it does not fabricate a
later command. A pending native child remains held, not replaced by a favorable
completed-parent prefix. Missing or unsupported sources do not become empty data.

Source review found no remaining concrete defect in this increment after the
scope-key comparison was corrected. It covered source identity, complete census
and AFTER correspondence, retained-owner lifetime and cleanup. Success, refusal,
failure and cancellation use noncancellable cleanup, attempt all independent
closes and release owned copies/accounting. A cleanup failure disables the join.

No schema, command/RPC identity, SDK dependency or main admission capability was
changed. The shared **64 MiB / 256 simultaneously owned commands / 4,096 retained
versions** bounds are unchanged; selected current copies are also bounded and
charged. Native FOOD payment/refund, unsupported approval/refusal and other
unimplemented typed families remain held.

## Automated verification

On 6 November 2026, **50 selected existing JVM methods passed**, with no failures,
errors or skips:

| Selection | Passed | Evidence boundary |
|---|---:|---|
| Database cold-history DATA/accounting support | 25 | Transcript/index and shared retention regressions. |
| Database original/payment/refund/supplier inert-DATA support | 11 | Existing descriptor-comparison regressions, not genuine native originals. |
| Sales empty FOOD draft contract/storage support | 10 | Existing empty-state contract and storage slices. |
| Sales current-payable codec support | 4 | Existing read-format compatibility checks. |

Affected Android production compilation also **passed** for database, sales-store
and catalog-store. Commands, from `apps/pos` with JDK 21 and a configured Android SDK:

```sh
./gradlew --offline \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.coldhistory.RuntimeHistoryCold*SupportingTest' \
  --tests 'com.ukkera.pos.database.independent.coldoriginalstartv1.Cold*InertDataTest' \
  :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.foodemptycheckv1.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.foodcurrentpayablev2.*Test' \
  :core:database:compileAndroidMain \
  :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain
```

These regressions do **not** directly exercise the new non-empty native FOOD join.
No result here establishes a genuine FOOD close/reopen, capacity outcome, complete
business workflow, native security guarantee or installed-platform pass. Required
production integration remains unfinished; source review and compilation alone do
not satisfy #51/#59. No new APK was built.

## Native case binding prerequisites

Source inspection identified the following prerequisites before any native test
harness was created. These are **not executed test failures**; all OFC-COLD cases
remain NOT RUN.

| Boundary | Observed contract | Required work |
|---|---|---|
| Line/portion identity | `LocalFoodPortionSelectionV1` and `LocalFoodSelectionGroups` anchor each commercial line to one portion in the same new batch; the frozen base supplies disjoint IDs. | Resolve the explicit role-identity binding before using a separately versioned fixture. Do not silently alias the frozen IDs. |
| Mixed preparation amounts | `FoodCurrentUnpaidPayable` and check-kitchen read V2 intentionally expose current money only for genuinely never-sent, uncollected work. The frozen seeds include queued/preparing/ready/served portions. | Implement and verify the required compatible mixed-state current-value projection. Historical quoted totals and creating a collection are not substitutes for the prescribed current amount. Preserve existing V1/V2 behavior. |
| Catalog revisions | Company publication revision and local quotation cursor are different facts. The minimal restaurant/café preparations do not produce the same local cursor. | Bind both sources explicitly; do not force a cursor to an unrelated publication revision. |
| Extended-history workload | The [257-supplier adjunct](../../designs/ordinary-food-check-cold-v1/extended-history-v1.0.0.cases.md) requires separate supplier-reference strings, while `LocalSupplierV1` exposes only ID, names and active state. | Resolve this fixture/API mismatch without omitting its oracle or hiding references in names. Scoped grants must also respect the existing per-grant target bound. |

The original native owner, epoch-7 installation, signed activity/catalog/recipe
sources, actual DISPLAY preparation, normalized opening stock and floor/table
assignment are source-reachable. That assessment is not execution evidence.
Protected employee journals, distinct LAN identities, subscription/cursor repair
and installed UI variants remain unbound. No native harness or assets were added
for this case family at this checkpoint.

## Remaining work

- Bind the independent [ordinary-check cases, version 1.1.0](../../designs/ordinary-food-check-cold-v1/cases.md)
  to actual production setup, preparation, current access and native storage.
  Frozen cases remain **NOT RUN**. Business values and expected outcomes must not
  be inferred from the implementation or replaced with easier seeds.
- Exercise the actual cold-selection boundary, complete current-state/stock
  relationships, immediate and unrelated-work timing, original retries and
  missing/inconsistent-history failures. An ordinary reopen alone does not prove
  the cold path was selected.
- Complete required non-device native custody/owned-driver and admitted-RPC
  composition in #56/#57/#59. Supporting DATA tests do not satisfy that integration.
- Complete the remaining native FOOD/approval/refusal and other original families;
  adding selector entries alone does not establish their typed ancestry or effects.
- Keep deferred emulator/device runs in #63 and owner acceptance in #61. No APK
  is produced by this source increment; the previously packaged `85ef2eaf` pair
  remains a separate, source-specific artifact.

G513, complete platform behavior and owner readiness remain unverified.
Central implementation and verification remain held.
