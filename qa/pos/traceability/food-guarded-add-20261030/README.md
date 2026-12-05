# Guarded FOOD Add — source and bounded verification

30 October 2026. Scope: #14/#28/#51 and shared UI #25/#40/#50;
independent automated integration #42/#59; owner acceptance #61. Development
remains incomplete; central implementation and verification remain held.

## Integrated change

- Current Add uses form2 and the concrete stock-v2 `ACTIVITY_PROTECTED_ADD`
  request for both empty and nonempty unpaid checks. Empty Create remains its
  separate activity-protected request; existing quoted Create preview is form1.
- The Master derives the activity from the stored order. Current admission and
  original proof retain the exact activity/activation sources. Add does not grant
  permissions, reserve or issue ingredients, create kitchen work or take payment.
- Saved guarded/form2 and legacy/form1 profiles are checked explicitly. Compatible
  original bytes, actor, operation ID and digest remain unchanged on reconstruction;
  incompatible metadata refuses rather than downgrading or rekeying.
- Typed Add results require the matching committed envelope, order, recorded
  revision and ordered NOT_SENT/null-issue portions before a follow-up is offered.
- Advisory Add previews support form1/form2. Exact decimal quantity comparison
  fixes a real rejection of `1.25` versus fixed-scale presentation `1.250000`.

[Separate source and frozen-harness review](REVIEW.md) accepted the bounded
changes and correction. Source base: `dda53749ee4de7ce33d706f80ccde8b3422c7025`;
the commit containing this record integrates the reviewed changes. Production and
Add test sources remained unchanged during the final run.

## Actual executed verification

**137 unique JVM methods passed; zero failures, errors or skips.** These are
bounded client/codec/renderer and existing regression tests, not genuine
Master/persistence/RPC workflow acceptance.

| Module | Actual methods | New guarded Add methods |
|---|---:|---:|
| app-gateway | 85 | 36 (9 codec, 18 gateway, 9 renderer) |
| sales-store | 23 | 0 |
| UI app | 29 | 0 |

```sh
./gradlew --no-daemon --max-workers=1 \
  :adapters:app-gateway:jvmTest --tests '*Food*' \
  :adapters:sales-store:jvmTest --tests '*Food*' \
  :ui:app:jvmTest \
  --tests '*FoodPricePreviewFrozen*' \
  --tests '*FoodServingQuantity*' \
  --tests '*FoodMenu*' \
  :adapters:app-gateway:compileAndroidMain \
  :ui:app:compileAndroidMain --offline --console=plain
```

JDK21; successful exit0 in 2m30s. Test timestamps:
2026-10-30T22:50:22.841Z–22:50:32.048Z. Corrected sales/catalog/gateway Android
compilation executed; UI Android compilation was compatible/up-to-date.
[Actual method outcomes and bounded mappings](method-results.csv).

The initial gateway run had **85 methods, one failure**; later requested tasks
were not reached. The measured preview expected Available/exact 3125 minor but
returned Unavailable because presentation text was compared instead of exact
quantity. Production was corrected without changing the frozen input, oracle,
precision or bounds. [Retained failure summary](initial-failures.csv); raw failure
records remain preserved outside the published source.

## Frozen coverage and remaining work

[Independent frozen expectations](../../freezes/food-guarded-add-v1/FREEZE.md)
contain 12 focused cases and seven production families. [All 19 whole cases remain
NOT_RUN](case-status.csv). Passing bounded methods establish only the explicitly
mapped slices, not every assertion/variant/layer of a whole case.

GFA-002's nondefault optional fixture has no valid commercial batch anchor. Its
observed slice is DTO serialization only; accepting commercial normalization is
UNBOUND. No accepting history, fake custody or relaxed compatibility was added.

Genuine current employee/session/device authority and serialized revocation;
authentic activity/catalog/recipe/pricing lineage; Master/SQLite durable
stock/money/effect census; admitted RPC; duplicate/concurrent/lost-response retries;
process termination/restart, faults and backup restoration; installed UI and
Apple/native behavior remain unverified. Whole GFA-013–019 are UNBOUND/NOT_RUN.

Kitchen-execution safeguards have [separate scope and evidence](../food-kitchen-execution-20261030/README.md).
Positive kitchen delivery, route-less quotations, delivery-channel support and
complete blocked-state UI remain unfinished. No new APK, Feature closure,
owner-ready prototype or production-readiness claim is made.
