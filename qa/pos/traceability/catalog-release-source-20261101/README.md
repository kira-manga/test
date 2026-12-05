# Authenticated catalog-release source checkpoint

Based on `9b23b508eb88065a51602934b2be3ca513a612b4`; the commit containing this
record identifies the integrated production and test source. Scope: catalog #17,
arrival prerequisite #52, original history #51 and required integration #59.

## Integrated implementation and review

Shared authoring/signing and a separate `CATALOG_RELEASE_V1` publication carry
independent catalog/release coordinates and a complete ordered pinned SKU/product
manifest. Current Master activation validates the authenticated native sequence,
current employee permission, exact active-pointer CAS and matching current branch
SKU copies. Signing, activation and assortment/stock/invoice/payment effects remain
separate; this release has documentary effects only.

The registry, protected reads, original Apply/refusal history, shared gateway,
encrypted client intent and bilingual editor are connected. Recovery uses the
original native cut and exact BEFORE sources, never later publication substitution.
Source review resolved active-relative advancement, original completed retry,
references-only discovery, and retention of uncertain original signing identities.
Test-wiring review accepted the corrected bounded fixtures and representation guards.

## Actual automated verification — 1 November 2026

| Boundary | Actual outcome | What ran |
|---|---|---|
| Catalog store, JVM | 76 methods passed; failures/errors/skips 0 | 17 new supplied-content/codec/proposal methods +59 product/unit/successor/registry regressions. |
| Database, JVM | 37 methods passed; failures/errors/skips 0 | 3 new real file-backed Room unavailable-source/no-write/reopen methods +34 membership/product/retained-codec regressions. |
| Shared UI, JVM | 48 methods passed; failures/errors/skips 0 | 12 new content and actual-card rendering methods with controlled ports +36 product/unit-authoring regressions. |
| Gateway, JVM | 16 of 17 passed initially; one test mutation failed, then its focused corrected rerun passed | 10 new mapping/encrypted-journal methods +7 product mapping regressions. The failed replacement targeted numeric `revision:0`, while canonical Revision is the JSON string `"0"`; correction changes only the intended field and preserves every surrounding field. |
| Final scalar test, JVM | 1 focused method passed; failures/errors/skips 0 | Preserves canonical-string negative/overflow refusal, adds exact raw numeric probes, and retains typed maximum-successor overflow refusal. An earlier raw-only focused pass is superseded by this both-form run. |
| Affected Android production | Compilation passed | Gateway/UI Android main and Android local-testing Kotlin compiled. No new APK installation or runtime pass. |

Across these selections, **178 distinct methods** have passing outcomes (42 new,
136 regressions), including the corrected gateway method; this is not 178 whole
workflows. Catalog/database returned BUILD SUCCESSFUL in 1m51s. UI/gateway's first
invocation returned BUILD FAILED in 1m58s with the single harness mutation failure;
Android compilation was not reached there. The corrected gateway method plus
Android compilation returned BUILD SUCCESSFUL in 2m14s. Final both-form catalog
scalar rerun returned BUILD SUCCESSFUL in 35s. Historical failures are preserved.
Production source remained unchanged across these runs; focused corrections changed
test representation/mutation guards, not frozen inputs or expected refusals.

Relevant selectors from the POS Gradle root, JDK21:

```sh
./gradlew :adapters:catalog-store:jvmTest --tests '*catalogreleasesourcev1*' \
  --tests '*catalogproductversionv1*' --tests '*catalogunitsv3*' \
  --tests '*catalogsuccessorv1*' --tests '*InitialBranchActivityFrozenSlicesTest*' \
  :core:database:jvmTest --tests '*catalogreleasesourcev1*' \
  --tests '*catalogproductversionv1*' --tests '*catalogactivationmembershipv1*' \
  --tests '*RetainedCommandCodecTest*'
xvfb-run -a ./gradlew :ui:app:jvmTest --tests '*catalogreleasesourcev1*' \
  --tests '*catalogproductversionv1*' --tests '*catalogunitauthoringv1*' \
  :adapters:app-gateway:jvmTest --tests '*catalogreleasesourcev1*' \
  --tests '*catalogproductversionv1*'
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*CatalogReleaseFrozenGatewayMappingSlicesTest.csr006NegativeAndInt64OverflowingReleaseScalarsCannotNormalizeOrWrap' \
  :adapters:app-gateway:compileAndroidMain :ui:app:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin
./gradlew :adapters:catalog-store:jvmTest \
  --tests '*CatalogReleaseSourceFrozenContentTest.csr006_negativeAndInt64OverflowScalarsCannotWrap'
```

Normal logs and JUnit results were retained; no source-copy/build-seal mechanism is
required. Detailed assertion mapping is in the four module wiring READMEs. The
independent [CSR-FROZEN-1](../../freezes/catalog-release-source-v1/README.md)
inputs are unchanged. **Every CSR-001–026 whole case/variant remains NOT_RUN.**

## Remaining development and deferred tests

- Supplied content, controlled UI ports, actual encrypted client journals and
  detached Room refusal checks do not establish positive native signing,
  Master activation/refusal, original history/recovery, current grants or RPC.
  Genuine positive non-device production integration remains #59.
- Full bulk64/65 source qualification is unbound: frozen BULK-P0 declares 65 axis
  values, while the current product DTO permits 32. Standalone explicit allowed-
  combination enforcement also lacks a product DTO field. These are real #17/#52
  implementation gaps, not deferred device tests; fixtures are not shrunk or split.
- #52 still needs durable original documentary intake and complete action/product/
  actor/approval/document/media/purpose/retention qualification for arrivals.
  A catalog release alone grants no receiving right.
- #17's broader imports, variants, pack sales/receiving and other capabilities,
  #51's wider native original joins and platform composition remain unfinished.
- Emulator/simulator/physical-device variants stay pending in [#63](https://github.com/ukkera/kmp-apps/issues/63);
  owner acceptance is [#61](https://github.com/ukkera/kmp-apps/issues/61).
  Protected remote variants remain dependent on suitable official P2pKit behavior
  tracked upstream in [#531](https://github.com/p2pKit/P2pKit/issues/531).

No complete implementation-Issue closure, current owner-ready APK, full local pass,
product acceptance or central authorization is claimed by this checkpoint.
