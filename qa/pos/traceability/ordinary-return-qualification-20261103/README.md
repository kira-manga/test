# Ordinary return qualification — 3 November 2026

Scope: [#53](https://github.com/ukkera/kmp-apps/issues/53) →
[#27](https://github.com/ukkera/kmp-apps/issues/27) →
[#5](https://github.com/ukkera/kmp-apps/issues/5).
[Behavior contract](../../contracts/LOCAL-ORDINARY-RETURN-QUALIFICATION.md) ·
[Frozen RQ-v1 cases](../../designs/ordinary-return-qualification/README.md).

## Integrated production scope

- Original typed CHANGE_OF_MIND / REFUND and an authorized employee's actual
  UNCHANGED inspection are separate from customer narrative and condition assertions.
  Inspection retains the exact reported offset timestamp and its UTC-equivalent
  coordinate; Master actor and operation time remain independently recorded.
- The catalog source joins the genuine immutable original paid-sale promise, current
  signed applicable ordinary rule and one receipt covering the entire original
  portion. It preserves the longer original/current configurable elapsed period,
  exact inclusive expiry and immutable original Master RECORD submission time.
  Missing, unsupported, late or ambiguous evidence stays pending.
- Qualification binds an original claim without consuming entitlement. A separate
  currently authorized, revision-bound Accept consumes original remaining quantity
  and tender allocation once and creates a refund obligation, not stock or payout.
- Live and historical production share exact effect computation. Native history
  requires genuine predecessors, original authority, BEFORE images and complete
  effects/resources, including advanced linked entitlements and later refund reads.
  Unproved source-preparation provenance and unsupported histories remain held.
- Shared forms, protected-read validation, retained original requests and strict
  result validation are integrated. Invalid result shapes cannot be retained,
  presented as success or acknowledged. Optional absent fields stay omitted;
  unsupported new requests are never stripped or rebuilt for retry.

## Review and compilation

Separate source review covered gateway, catalog, core rejection admission, sales
production/history and domain allocation factoring. Identified gateway result/read/
record-capacity defects and the literal-time presentation mismatch were corrected.
No remaining defect was identified within those reviewed source paths.

Final compatibility review separates strict original-result admission from
nonauthorizing shape presentation. The gateway still requires exact original
successors and all result-profile checks before retention, publication or ACK.
Legacy raw renderer slices retain their supplied pending projection/null behavior;
they do not authorize an actual result. No frozen expectation was changed.

Affected common metadata, JVM/Android production libraries and Android/Desktop
Kotlin compilation passed at the initial source-integration checkpoint. After the
final private validation/presentation extraction, gateway JVM tests, common metadata
and Android production compilation also passed. The extraction changes no
application-facing contract. The initial compilation's missing profile import and
cross-module Money smart-cast errors were corrected; the failed attempt is retained.
This is compilation evidence, not native workflow execution.

```sh
cd apps/pos
./gradlew :adapters:app-gateway:compileCommonMainKotlinMetadata \
  :adapters:catalog-store:compileCommonMainKotlinMetadata \
  :adapters:app-gateway:compileKotlinJvm :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileDebugKotlin :apps:desktop:compileKotlin --console=plain
```

## Automated outcomes

First focused run passed **174 JVM methods**, zero failures, errors or skips:

| Module / selected behavior | Methods | Outcome |
|---|---:|---|
| `domain:sales` — returns, snapshot codecs and frozen elapsed-window vectors | 35 | PASS |
| `core:database` — retained-command and protected-security codecs | 84 | PASS |
| `adapters:catalog-store` — return-rights publication/activation, promise compatibility and structured promises | 55 | PASS |

These are bounded unit and
compatibility regressions, not genuine ordinary-return source/persistence/RPC
integration. The new sales/gateway harness run failed before execution on two
API-wiring defects (percentage-charge constructor arguments and internal DATA
constructor visibility). Frozen expectations and production code were unchanged;
Sales correction passed **24 methods** (13 new ordinary-return supporting methods
and 11 pending-history regressions), zero failures, errors or skips. Gateway
compilation then required the genuine PERFORM permission verb instead of a
nonexistent READ value. After correction, **137 gateway methods ran: 135 passed
and two legacy raw-renderer slices failed** because authoritative successor
validation had been applied to their nonauthorizing supplied projection.

The final production extraction restores that presentation boundary while keeping
strict gateway admission. The corrected selection passed **137 gateway methods**
(11 new ordinary-return supporting methods and 126 compatibility regressions),
zero failures, errors or skips. Common metadata and Android gateway compilation
passed in the same run. The earlier 135-pass/two-failure result remains historical.

Across the compatible focused runs, **335 distinct JVM methods passed**:
174 domain/core/catalog +24 sales +137 gateway, including **24 new ordinary-return
supporting methods**. These are bounded arithmetic, inert proposal/DATA, codec and
controlled-gateway checks, not whole-case or genuine native integration.

The final gateway selection was:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'independent.ordinaryreturnqualification.*' \
  --tests 'independent.returncommercialintentv1.*' \
  --tests 'independent.returnabsentexpectationv3.*' \
  --tests 'independent.returnrightsclientrecoveryv1.*' \
  --tests 'independent.returnrightspresentationv1.*' \
  --tests 'independent.retailcustomerreceiptbatchv1.*' \
  --tests 'RetailCustomerReceiptFrozenV1Gateway*' \
  :adapters:app-gateway:compileCommonMainKotlinMetadata \
  :adapters:app-gateway:compileAndroidMain --console=plain
```

## Verification limits and remaining development

All **39 whole RQ-v1 cases remain NOT RUN**. Arithmetic, allocation DATA and
controlled gateway results cannot prove genuine signed-source/advanced revision-7
lineage, native Master authority, atomic persistence, RPC, concurrent acceptance/
revocation, faults, restart or restore. Full legacy-byte acceptance remains
unverified beyond the specific existing compatibility assertions.

Required genuine non-device integration stays in
[#59](https://github.com/ukkera/kmp-apps/issues/59), with native JVM composition
prerequisites in [#56](https://github.com/ukkera/kmp-apps/issues/56).
Scalable receipt selection, unsupported refusal histories, stock disposition,
actual refund payout, exchange, deposits and unresolved defect/multiple-delivery
policy remain unfinished in their owning Issues. This increment does not close
#53/#27, establish a usable installed prototype or refresh the signed APK pair.
Deferred emulator/simulator/device runs remain in
[#63](https://github.com/ukkera/kmp-apps/issues/63); owner acceptance remains in
[#61](https://github.com/ukkera/kmp-apps/issues/61). Central work remains held.
