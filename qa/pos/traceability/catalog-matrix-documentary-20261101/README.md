# Catalog matrices and documentary intake — integration checkpoint

Owners: #17/#52 under #21 and Epic #4; original history #51; required production
integration #59. Deferred installed-device testing remains #63, owner acceptance
#61. This is an incremental implementation checkpoint, not Feature completion,
a runnable-owner-build claim or central authorization.

## Implemented and reviewed

- Shared catalog authoring, signed product content, Master selection/history
  qualification, preview and pinned detail carry an explicit allowed-combination
  matrix. Absent matrices retain the legacy representation and are omitted from
  canonical serialization. Existing completed selections cannot be removed from
  later explicit matrices. Axis capacity is 128 values, matrix capacity 256 rows;
  a release still has at most 64 members. No Cartesian SKU generation is added.
- Actual branch registry installs documentary Begin, immutable chunk, Complete,
  metadata and byte-read services and their original Apply/refusal history producer.
  Dedicated current capture/attach/read permissions are required; export also
  requires read/export. No grants or receiving-policy defaults are installed.
- Documentary metadata is connected to the shared purchasing screen through the
  protected endpoint. Capture, protected native source retention, transfer controls
  and native download are **not yet connected to that screen**.
- Documentary originals retain exact bytes, supplier metadata, initiating employee,
  distinct step identities and completing journal origin. Attachments and linked
  corrections do not overwrite earlier originals. The state remains documentary
  `UNQUALIFIED_SELECTORS`; no receiving, invoice, stock or payment authority follows.

Source review corrected omitted completed-file continuity checks, incomplete-slot
scans that skipped later present dependencies, and ordinary pending-owner/byte
selection refusals that were incorrectly treated as storage uncertainty. Typed
access/selection refusals require current permissions and successful transaction
rollback/outer return. Corrupt present evidence still fails as storage uncertainty.
The first compilation also exposed an unserializable command-key field and an
incorrect claim-page property; both were corrected without changing global codecs.

## Verification

The independently frozen [catalog cases](../../freezes/catalog-release-source-v1/cases.md)
and [documentary v2 cases](../../freezes/purchasing-documentary-intake-v2/cases-v2.md)
remain unchanged. Their wiring documents identify the exact bounded assertions:

- [Catalog content wiring](../../../../apps/pos/adapters/catalog-store/src/commonTest/kotlin/com/ukkera/pos/catalog/store/independent/catalogreleasesourcev1/README.md).
- [Documentary unit wiring](../../../../apps/pos/adapters/catalog-store/src/commonTest/kotlin/com/ukkera/pos/catalog/store/independent/purchasingdocumentaryv2/README.md).

The earlier focused domain/UI command passed **40 methods** (19 catalog-domain
regressions and 21 shared product/release UI regressions), with zero failures,
errors or skips. The changed catalog sources were unchanged after that run.
These are bounded regressions, not positive native workflow evidence.

```sh
xvfb-run -a ./gradlew \
 :domain:catalog:jvmTest --tests '*CatalogDefinitionsTest*' \
 :ui:app:jvmTest --tests '*catalogproductversionv1*' --tests '*catalogreleasesourcev1*'
```

The affected integration command is:

```sh
xvfb-run -a ./gradlew \
 :adapters:catalog-store:jvmTest \
 --tests '*catalogreleasesourcev1*' --tests '*catalogproductversionv1*' \
 --tests '*InitialBranchActivityFrozenSlicesTest*' --tests '*purchasingdocumentaryv2*' \
 :core:database:jvmTest \
 --tests '*catalogreleasesourcev1*' --tests '*RetainedCommandCodecTest*' \
 :adapters:app-gateway:jvmTest \
 --tests '*catalogreleasesourcev1*' --tests '*catalogproductversionv1*' \
 :adapters:app-gateway:compileAndroidMain \
 :ui:app:compileAndroidMain :apps:android:compileLocalTestingKotlin
```

**Outcome: BUILD SUCCESSFUL.** The selected JVM suites passed **114 methods**:
66 catalog-store, 31 database and 17 gateway; zero failures, errors or skips.
The affected gateway/UI Android compilation and Android localTesting Kotlin
compilation passed. The 16 documentary methods exercise supplied frozen
inputs/codecs/hashes/signatures/bounds only; they are not positive stored-state,
current-grant, original-history or native/RPC integration results.

The result/read output-cap test was corrected after source review: each decoder
now gets a schema-correct supplied frame with a 32,768-byte positive control and
32,769-byte negative. The matching chunk controls remain unchanged. The single
corrected method passed its targeted rerun; no production source changed for that
rerun and no whole documentary case is inferred to pass.

```sh
xvfb-run -a ./gradlew :adapters:catalog-store:jvmTest \
 --tests '*PurchasingDocumentaryV2FrozenUnitTest.di2027_oversizedMutationAndProtectedOutputFramesFailClosed'
```

## Remaining development and deferred acceptance

The entire catalog Feature still needs validated import, full activity-specific
selection/pack/measured/lot/serial/service/assortment integration and its required
production checks. Documentary intake still needs native input/source custody,
sequential durable client transfer/recovery and protected native output. Qualified
arrival policy/evidence matching remains separate unfinished work in #52.

Documentary unit fragments cannot verify actual state/refusal precedence, current
Master grants, attachment CAS/races, immutable stored history, fresh zero-business
ledger changes, restart, backup or protected receiver behavior. Required genuine
non-device integration remains #59; missing code and failed required tests cannot
be moved to the deferred runtime campaign. The Android founding failure remains
#55/#51, native desktop/Apple composition remains #56/#57, and protected remote
integration remains dependent on suitable official P2pKit behavior (#531).

Every whole CSR/DI2 case and required native/device variant is still unverified
unless an actual linked run says otherwise. Pending emulator/simulator/physical
execution alone does not keep a genuinely complete implementation Issue open.
