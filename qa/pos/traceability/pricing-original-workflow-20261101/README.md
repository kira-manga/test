# Shared price-policy signing, activation and original recovery

Scope: [#23](https://github.com/ukkera/kmp-apps/issues/23),
[#35](https://github.com/ukkera/kmp-apps/issues/35) and
[#51](https://github.com/ukkera/kmp-apps/issues/51). The tested revision is the
commit containing this record; base `cbd2efdad921c613ef01ca29e0848fbd92e75b0f`.

## Integrated production paths

- Shared company-price-policy draft, canonical native preview/head approval,
  original recovery and separate employee receipt staging are connected to the
  actual company-publication owner, local endpoint and durable client journal.
  Only completed native content can stage receipt; raw/unsigned generic forms
  cannot substitute. Signing, receipt and effective activation remain separate.
- Received-policy activation, direct branch set/reset and explicit one-publication
  indexing are connected to shared forms, current protected reads and saved
  nullable storage CAS. Original requests/results are not rebuilt from later
  current state. Current authority is refreshed on the same credential lease;
  transient head secrets are cleared, and post-write uncertainty retains originals.
- Live and original pricing use one complete decision. Receipt consumes its actual
  native original membership; missing provenance is SOURCE_UNAVAILABLE, not empty
  or signature-only authority. Activation/change/index authenticate earlier signed
  sources through exact already-joined originals, not today's keys or membership.
- The registered original producer compares the complete requirement, canonical
  Apply or closed pricing refusal, resources and deadline. PRICING has its own
  explicit rejection subtype; CONFIGURATION remains separate. Refusal requires
  exactly five original nonbusiness mutations and no business writes/claims/jobs.
- Shared business/security behavior stays in commonMain. Existing command/query,
  journal and database schema identities are unchanged; the new native publication
  kind uses the existing canonical price-policy domain. No SDK fork is introduced.

Source: [publication gateway](../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalEndpointPricePolicyPublicationGateway.kt),
[shared decision](../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalPricingPreparation.kt),
[original producer](../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalPricingHistoryProducer.kt).

## Review and actual automated results

Kernel, database/native-history, publication and UI/controller source reviews
accepted their respective scopes after corrections to stale authority release,
post-stage continuation hints and an unchecked returned-context display. Separate
frozen-test wiring review accepted the bounded coverage after narrowing a README
claim and correcting a test's use of an internal Money extension. None of these
source conclusions is native execution evidence.

JDK 21 JVM tests and Android production compilation **passed**. JUnit XML totals:

| Module | Executions | New pricing checks | Failures/errors/skips |
|---|---:|---:|---:|
| catalog-store | 78 | 7 | 0/0/0 |
| database | 160 | 1 | 0/0/0 |
| app-gateway | 14 | 6 | 0/0/0 |
| shared UI | 49 | 0 | 0/0/0 |
| **Total** | **301** | **14** | **0/0/0** |

The 13 new unit methods cover stable r5/r6 DTO/source identity, eleven channel/tier/
non-boundary date rows, exact arithmetic/rounding/tax/discount ceilings, overflow,
sequence bounds, exact action/profile matching, saved CAS/actor conservation and
non-authoritative refusal representation. Gateway ports are controlled and fail
on custody writes or mutations; these methods do not prove genuine grants/commit.

The new Room method uses real file-backed bundled SQLite, generated production
Room/TransactionView and the real pricing handler. Two independently JCA-valid
policy inputs are prepared before and after reopen: four preparations within
**one** JUnit method. Missing native observation remains SOURCE_UNAVAILABLE;
SQL change counts and all seven selected table snapshots are unchanged. The
baseline is empty; no evaluate/submission/current authentication/native owner or
positive receipt/activation/durable refusal is executed.

Commands from the POS Gradle root (ordinary coordinated Gradle invocation):

```sh
./gradlew :adapters:app-gateway:compileAndroidMain --console=plain
./gradlew :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.pricingoriginalworkflowv1.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.catalogunitsv3.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.catalogsuccessorv1.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.returnrightspublicationv1.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.returnrightsactivationv1.*' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.pricingoriginalworkflowv1.*' \
  --tests 'com.ukkera.pos.database.independent.configurationstaleoriginalcleanv1.*' \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.ProtectedLocalSecurityCodecTest' \
  --tests 'com.ukkera.pos.database.LocalAccessIssuanceCodecTest' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.localpricingoriginalv1.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionpresentationv1.*' \
  :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.sessionpresentationv1.*' \
  --tests 'com.ukkera.pos.app.independent.catalogunitauthoringv1.*' \
  --tests 'com.ukkera.pos.app.independent.returnrightsauthoringv1.*' \
  --offline --console=plain
```

Earlier attempts failed from build-daemon garbage-collector thrashing, a missing
production parenthesis, and the test's internal-only Money extension. The targeted
corrections passed without changing frozen inputs or expectations. Those failures
remain historical failures, not passing executions.

## Remaining development and deferred verification

[Frozen v1 expectations](../../freezes/local-pricing-original-workflow-v1/cases.md),
[portable/Room wiring](../../wiring/pricing-original-workflow-v1/README.md) and
[gateway unit limits](../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/localpricingoriginalv1/README.md)
identify exact slices and unresolved bindings. **All 18 portable and five native
whole cases remain NOT_RUN.** B-RELEASE custody, additional deviation/overlap
contracts, full authenticated original outcomes, sale/return sentinel, fixed
history cuts/cursors and load qualification are not established by these checks.
Required non-device production integration remains with #59; native/simulator/
installed/peripheral LP-N01–N05 are separately pending in #63. No test is moved
into that lane to conceal missing implementation or failed required automation.

#23 remains open for complete promotion/discount/charge/tip and finalized/refunded
workflow integration. #35/#51 retain broader activation/history obligations.
Apple/Desktop native composition remains #56/#57. Official
[P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) remains open; dependent
protected remote integration is blocked, not bypassed. No new APK, native
signing/Apply/refusal/RPC/restart, complete Feature or owner-ready pass is claimed.
Central implementation and verification remain held.
