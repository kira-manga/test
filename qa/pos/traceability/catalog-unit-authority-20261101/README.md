# Catalog unit authority — 1 November 2026

Scope: [#62](https://github.com/ukkera/kmp-apps/issues/62), under #17;
atomic activation and original recovery remain related to #35/#51.
The commit containing this record identifies the integrated source and tests,
based on `6bb4aa879353e0ce986dc666cb757b465c636404`.

## Implemented and source-reviewed

The existing signed SKU format has an optional `unitDefinitions` extension using
the shared immutable catalog values. Absent definitions retain legacy canonical
bytes and do not infer dimensions. Present-empty content is representable but
cannot resolve a base unit for activation. New conversions require exact signed
unit identities, compatible dimensions and source precision; an evidence ID alone
does not authorize cross-dimension use.

The actual original native owner supplies an immutable completed-publication
snapshot. Refresh invalidates the previous current snapshot first and runs before
Room frame attachment under existing native exclusion. Deterministic verification
reuse is restricted to the same protected owner/snapshot; live company/key and
physical-continuity checks remain. No native schema or watchdog policy changed.

Shared activation/current stock-source readers join the completed native ledger
and complete durable publication/current-SKU membership. Immutable unit ID/code
meanings and conversion product/endpoints/version are checked. Separate company
approval and current Master employee activation permission remain mandatory.
Receiving/purchasing retain exact arithmetic and enforce signed entered precision.
Original BEFORE/retained projections preserve historical literal snapshots.

Source review found that adding a publication source stamp would violate the
existing purchase-order document verifier. Both current and original Order-body
constructors now omit that redundant document stamp while preserving the complete
protected publication read, authority stamp, BEFORE join and affected resources.
The Order format and its exact verifier were not broadened. The corrected bounded
increment was accepted by source review; that is not production runtime evidence.

## Independent verification

The unchanged [v3 freeze](../../freezes/catalog-unit-authority-v3/FREEZE.json)
is the execution authority. It corrects two earlier public-contract descriptions:
SKU code is a plain ASCII JSON string; revisions retain their existing canonical
decimal JSON-string format. Earlier v2 remains unchanged and NOT_RUN. Production
serializers were not changed to accommodate the incorrect descriptions.

Final corrected-source catalog JVM and Android gateway compilation passed in
1m28s. The focused JVM batch passed in 46s. Source review identified one confounded
code-uniqueness negative: its new unit ID left the original base unresolved, so a
separate legacy-identity guard could also reject it. That reported pass is not
isolated code-uniqueness evidence. The corrected wiring first checks a resolved,
fresh-code positive history baseline, then changes only its code to the used code.
Exact revision-1 fixtures remain, with a distinct future-revision product-identity
negative. Production code and frozen expectations were not changed.

Final harness source review accepted the seven files. The nine-method history
class reran successfully in 37s. Final compatible results are **38 new bounded
methods +79 regressions**, zero failures/errors/skips; the rerun is not counted
twice. Other test inputs and production sources were unchanged, so their passing
results were reused instead of rebuilding/retesting the entire application.

[Actual results](RESULTS.json) · [Twelve-group coverage](COVERAGE.csv).
The new methods cover values/codec/isolated history, controlled snapshot storage
and the actual receiving-line resolver with controlled inputs. All eight exact
quantity vectors are bound, including precision, nontermination and overflow
refusals. They do not prove a native owner, durable receipt or current Master grant.
The twelve whole groups and native/persistence/RPC/restart variants remain NOT_RUN.
A bounded subrun cannot pass a whole production case.

Focused selectors, from the POS Gradle root:

```sh
./gradlew :adapters:catalog-store:compileKotlinJvm :adapters:app-gateway:compileAndroidMain
./gradlew :adapters:catalog-store:jvmTest --tests '*catalogunitsv3*' --tests '*ReturnRightsPublicationFrozenSlicesTest' \
  :adapters:inventory-store:jvmTest --tests '*catalogunitsv3*' --tests '*InventoryRetailLegacyWireCompatibilityTest' --tests '*InventoryReceiptTranslationTest' \
  :core:security:jvmTest --tests '*catalogunitsv3*' --tests '*PrincipalAndSessionTest' --tests '*SecurityScalarWireTest'
./gradlew :adapters:catalog-store:jvmTest --tests '*CatalogUnitHistoryV3Test'
```

The executed commands used ordinary offline Gradle resolution. No new APK or
installed Android/Apple/Desktop runtime qualification follows from these checks.

## Remaining development and limits

- **SOURCE-HELD successor restart:** `LocalConfigurationHistoryProducer` declines
  installs whose original BEFORE contains a previous SKU. Actual scanning holds
  unjoined authorization. Replacement-history support remains required in #35/#51;
  future-version restoration is not merely an unexecuted test.
- The reviewed configuration-history route compares supported committed Apply
  effects, not general rejected configuration originals. Rejection recovery is
  still unsupported/unverified; no rejection restart was reproduced here.
- Snapshot completeness describes the retained original native-local ledger, not
  company-global identity allocation or independent cold anti-rollback. An omitted
  approved-but-never-activated suffix lacks an independent cold high-watermark.
- Complete traversal and changed-ledger verification still need native timing and
  capacity checks, including the existing 512 physical-read dependency bound.
- Actual activation/current Master races, permissions/revocation, durable effects,
  native refresh failures, duplicates, lost replies, restart and admitted RPC remain
  required. Controlled inputs do not establish original native custody.
- Pack entry/UI, full sales/purchasing journeys and genuine evidenced mass/volume
  workflows remain in #17. No product requirement or original scenario is removed.

Owner/platform/peripheral acceptance remains separate in #61. **Development
incomplete; not owner-ready; central implementation and verification held.**
