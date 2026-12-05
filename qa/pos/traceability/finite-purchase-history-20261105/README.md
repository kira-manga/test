# Finite purchase approval history — 5 November 2026

Owners: [#21](https://github.com/ukkera/kmp-apps/issues/21),
[#51](https://github.com/ukkera/kmp-apps/issues/51),
[#59](https://github.com/ukkera/kmp-apps/issues/59). Source is the increment
accompanying this record, based on
[`6ae30726`](https://github.com/ukkera/kmp-apps/commit/6ae307265c2af9ead780e5b9f44cb9bf40a82161).
The owning Issues link its integrated commit. This is not complete purchasing or
a native-history qualification result.

## Source and review boundary

- Shared live approval and historical replay use the same evaluation predicate:
  `validFrom <= evaluatedAt < validUntil`. Non-expiring orders keep their existing
  lower bound and no finite-decision requirement.
- Finite history additionally requires the original native final decision to
  satisfy `finalDecisionAt < validUntil`, with the unchanged exact original
  request, operation, installation, intent and deadline comparisons. The final
  decision is not the time of disk synchronization or response delivery.
- Review found that simply enabling finite history would classify an absent old
  final fact as malformed. The corrected active-scan-only query returns false
  **only on absence**, preserving the unsupported-history hold. A present record
  still passes the original strict comparator; malformed/mismatched material is
  not converted into an accepting or merely absent source.
- Matching, its protected source quote and its history producer no longer reject
  an order solely because `validUntil` exists. Original full-claim permission,
  qualified catalog/PO/receipt sources, accepted capacity and the exact six-ledger
  effects remain required. No new witness, permission, receipt, cash movement,
  invoice rewrite, format or migration is introduced.

## Automated results

The final-source focused catalog run passed **16 methods**, with no failures,
errors or skips: six finite C24 planner/effects checks, three evaluation methods
covering six frozen temporal rows, and seven existing captured-matching checks.
The earlier 13-method run preceded the missing-fact correction and is not counted
again. The six planner methods preserve the original
2 CARTON × 12 EACH order: 60,000 minor claimed, 22 accepted units/55,000 recognized,
5,000 unmatched, no physical effects, no reused match identity and a full-claim
authorization requirement. These are actual planner/helper calls with synthetic
immutable carriers, not authenticated originals or durable commits. Evaluation
checks exercise the shared live/history predicate, including the exact exclusive
cutoff; they do not supply a retained native final decision or qualify an approval.

```sh
./gradlew :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.finitepurchasehistoryv1.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.capturedinvoicematchingv1.*'
```

The final finite-history production sources also compiled for Android in the
combined test/assembly attempt. The standalone runtime harness had compiled with
the initial finite-history edits and the fixture correction to
`AndroidSelfOwnedInstallationOwner.prepareOriginal(application)`. Its earlier
offline dependency failure was resolved by fetching the existing official Compose
UI-test artifact; the obsolete `prepare` call was corrected, not suppressed.
No dependency version or production security policy changed.

**Android assembly failed; no refreshed APK was produced.** The first attempt
failed at `:apps:android:mergeDexLocalTesting` with D8
`java.lang.OutOfMemoryError: Java heap space`. An assembly-only retry completed
DEX merging, then reported `Gradle build daemon disappeared unexpectedly` while
preparing local lint AARs. Kernel diagnostics confirmed that the OS killed the
Gradle process for memory exhaustion. Neither attempt completed standalone
runtime-test APK assembly or lint; no installation, startup or instrumentation
pass follows. The 16 completed JVM test results are separate from these failures.

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting
```

## Explicit remaining work

1. **Native history and production integration:** bind actual original approval,
   retained final decision, corrupt/missing evidence, current authority, once-only
   effects, revocation, retry and close/reopen. The shared Room profile requires
   genuine native custody; an accepting fixture or legacy schema guard bypass is
   not a substitute. Deferred device execution belongs in #63, missing non-device
   production integration remains #59.
2. **Unavailable-source response:** FPH-010 requires a recoverable
   `SOURCE_UNAVAILABLE` matching response. Native startup can hold or report
   uncertainty before a business handler exists. That complete response path is
   not verified or supplied by the new deadline query. Do not weaken native
   admission or reinterpret corruption to make the response label pass.
3. **Equivalent units:** the subsequent direct-base correction below binds the
   C22 full/12+10 planner slices without changing the original PO. Genuine source,
   legacy-refusal replay and whole native workflow verification remain open; no
   general documentary non-base conversion policy is claimed.
4. **Whole approval behavior:** scalar evaluation checks cannot establish genuine
   catalog conversion authority, original permission, a retained final fact or
   correct deadline propagation through the complete live transaction.

[FPH v1.0.0](../../designs/finite-purchase-approval-history-v1/README.md) remains
unchanged: all whole-case, native, persistence, RPC, restart and platform results
are **NOT RUN**. [Supporting bindings](../../../../apps/pos/adapters/catalog-store/src/jvmTest/kotlin/com/ukkera/pos/catalog/store/independent/finitepurchasehistoryv1/README.md)
identify their narrower assertions. Earlier matching/security/gateway/UI/RPC results
remain source-specific in the [matching checkpoint](../captured-invoice-matching-20261105/README.md).
Central implementation and verification remain held.

## Direct-base matching follow-up

The next increment is based on
[`5268ec72`](https://github.com/ukkera/kmp-apps/commit/5268ec728376df01d2b6aac12833978c1005ee2b).
Its integrated commit is linked from #21/#51/#59. The two changed shared matching
files and the three added supporting methods received a bounded source review;
no outstanding must-fix was found in that scope.

- The original literal-terms branch is unchanged. The added branch accepts only
  the same SKU/product/base-unit/base-scale **direct-base** claim, with exact
  rational price-per-base equality, identical discount/tax and consistent amounts.
  Direct-base construction already requires identity rate and no conversion
  identity/evidence. Arbitrary documentary non-base conversions remain refused.
- Original source/authority/capacity and both cumulative rounding streams remain
  unchanged. Retained noncommitted V2 `purchasing.variance_requires_approval`
  originals use the old literal gate at its original first-refusal position;
  exact native refusal/result/resources/no-effects comparison remains required.
  Live requests and committed histories use the extended exact matcher.
- **19 JVM methods passed**, zero failures/errors/skips: the preceding 16 plus
  three direct-base methods. `:adapters:catalog-store:compileAndroidMain` also
  passed in the same focused run. These are final-source results, not 16+19
  distinct tests or a full application build.
- New assertions bind C22 **22 → 55,000**, **12 → 30,000 then 10 → 25,000** on
  one payable, serial no-second-proposal guards, and the frozen changed-price/tax
  **55,022** refusal inputs. The original **2 CARTON × 12 EACH / 60,000** PO and
  actual literal claim remain unchanged. Proposed changes are financial-only.

```sh
./gradlew :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.finitepurchasehistoryv1.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.capturedinvoicematchingv1.*' \
  :adapters:catalog-store:compileAndroidMain
```

**Not established:** genuine protected sources/heads/current authority, durable
commit/audit/outbox, exact legacy literal-refusal archive/replay, concurrency,
lost-reply/original recovery, status UI, admitted RPC or native restart. Frozen
whole-case outcomes remain NOT RUN. This run did not retry APK assembly.

FPH-010 remains development work: startup Held exposes no admitted writer or
currently authorized matching endpoint. No catalog-only response mapping can
safely provide its required protected response. A genuine held-runtime/current-
authority response capability and the exact native negative-fixture bindings are
prerequisites; no unauthenticated diagnostic lane, accepting writer or corruption-
to-absence conversion was added. The missing final fact alone does not prove all
other history is valid. Genuine distinct-original mismatch and late/unqualified
source fixtures must not be fabricated by corrupting an otherwise valid record.

## Refreshed Android packaging

**5 November 2026 — passed, source
[`75308e99`](https://github.com/ukkera/kmp-apps/commit/75308e9910d68fdbe355c8958abcdde76ab9a002).**
No production or Android source was changed between this revision and packaging.
The following standard Gradle tasks ran successfully, separately, with normal
output reuse and all fatal-lint checks enabled:

```sh
./gradlew :apps:android:lintVitalLocalTesting
./gradlew :apps:android:packageLocalTesting
./gradlew :apps:android-runtime-tests:packageLocalTesting
```

The earlier DEX and lint-preparation failures above remain historical failures,
not passes. This later successful packaging supersedes their artifact-availability
blocker; it does not change any earlier test outcome.

| Artifact check | Observed result |
|---|---|
| Application | `com.ukkera.pos.local.testing`, version1 / `0.1.0-local-testing`; nondebuggable; minSdk24, targetSdk37. |
| Instrumentation | `com.ukkera.pos.local.testing.test`; debuggable test harness targets the isolated app; minSdk24, targetSdk37. |
| Signatures | Android build-tools36.0.0 `apksigner verify --verbose --print-certs` passed for both using APK Signature Scheme v2; signer certificates match. |
| ZIP alignment | `zipalign -c -P 16 4` passed for both APKs. |
| App SHA-256 | `40f9f475e9f98828b88d745f7e12ef2c00c86ab48bd6975cf3f05b64848d1297` |
| Test APK SHA-256 | `28ec7f0b81defc00c8cd7125471a5fa29a9bce6480d392c004203dd82ced5ad6` |

Standard output locations and installation/fixture commands are in
[Android testing](../../../../docs/pos/ANDROID-TESTING.md). Signing material and
binaries are not committed. **No emulator, installed startup, enrollment, login,
business workflow or restart test was executed for this pair.** Those runs remain
in #63; required genuine non-device integration remains #59 and owner acceptance
#61. #43 is not closed by packaging alone.
