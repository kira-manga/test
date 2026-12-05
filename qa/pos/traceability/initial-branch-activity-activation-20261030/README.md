# Initial branch activity activation — integrated source and bounded verification

30 October 2026. Scope: #14/#28/#51; automated verification: #42/#59.
Development remains incomplete; owner acceptance is separate (#61); central held.

## Implemented increment

- Shared initial-only activation and protected current read adopt one exact signed
  company activity publication. An applied empty set is distinct from absence;
  CAFE, RESTAURANT, CLOTHING and SUPERMARKET remain distinct.
- Explicit `BRANCH_ACTIVITY_ACTIVATE / ADMINISTER` uses current direct employee
  authority, without borrowed approval. First local revision is 1 independently
  of company revision. Active reference and signed original are proposed atomically.
- Missing trusted source produces nonrecording `CURRENT_SOURCE_UNAVAILABLE` after
  current authorization/resource admission, before evaluation/stream/physical
  acquisition. Existing original recovery/conflict remains earlier in the kernel.
- Exact current and native-original source/history joins include the sole supported
  already-active refusal. Founding and native-enrolled histories retain separate
  proof paths. No replacement, activity disable, new grants or kitchen authority.
- The actual commerce registry connects command/read/history. Verification exposed
  a pre-existing duplicate `stock.normalized.write` v2 registration: the stock
  handler collection already contained that handler. Only the redundant addition
  was removed; normalized reads and strict uniqueness checks remain installed.

Source and frozen harness review completed, including focused review of the
duplicate-registration and malformed-input harness corrections. The production
and test sources in this commit were held unchanged during the final JVM run.
The preceding integrated source is `348170c9c859f6897c0d7932b16f2ff558802a25`.

## Actual execution

Final focused JVM run: **172 unique methods passed**, zero failures/errors/skips:

| Target | Methods | Qualification |
|---|---:|---|
| InitialBranchActivityFrozenSlicesTest | 10 | Frozen definitions/sets, canonical shape, malformed input, declared identities and actual registry construction only |
| CompanyActivityPublicationFrozenSlicesTest | 14 | Existing bounded publication regressions |
| FoodServingQuantityFrozenCatalogSlicesTest | 6 | Existing bounded quantity/catalog regressions |
| core/security JVM tests | 142 | Existing security unit/primitive regressions, not native employee or activation integration |

```sh
./gradlew --no-daemon --max-workers=1 \
  :adapters:catalog-store:jvmTest \
  --tests '*InitialBranchActivityFrozenSlicesTest' \
  --tests '*CompanyActivityPublicationFrozenSlicesTest' \
  --tests '*FoodServingQuantityFrozenCatalogSlicesTest' \
  :core:security:jvmTest --offline --console=plain
```

JDK 21; final execution ended 2026-10-30T21:15:33Z, exit 0.
[Individual actual results](method-results.csv).

Earlier attempts are retained as failures, not converted into passes:

- Initial run: 30 catalog methods, 28 passed/2 failed. Oversized bytes were rejected
  by `StoredBytes` before the harness assertion; registry construction also failed.
- Harness correction: unchanged malformed expectation covers the full input path
  including the bounded transport value, retaining byte immutability. Next run:
  29 passed/1 failed; registry defect remained.
- A one-method diagnostic identified the duplicate normalized stock command.
  Production registration was corrected, then the full focused batch passed.
  No frozen expected input/result or uniqueness/security check was weakened.

Affected app-gateway/catalog Android production compilation also passed before
the later registry correction. That earlier compilation is not final corrected
registry runtime evidence. The final JVM run compiled the corrected registry.

## Frozen mapping and remaining qualification

[Frozen v2 expectations](../../freezes/initial-branch-activity-activation-v2/README.md):
18 independent cases, 16 activity-set vectors; expectation identifier
`14948d7fc4186bbbea4a258c959f544ea9ee684c9715208d12b30eca8bd71cd3`.
[Whole-case status](case-status.csv): **all 18 remain NOT_RUN**. No codec or
registration slice establishes actual successful activation, refusal or deferral.

Still unbound/unexecuted: actual original-owner signing/trust and clock fixtures,
current direct permission/session/admitted device, protected source ordering,
applied/local revision and atomic original effects, durable SQLite/native history,
refusal/recovery/restart, concurrency/revocation/fault/process loss, independent B2
activation, stock/money absence, installed UI/admitted RPC and supported platforms.
The known database JVM throttle-fixture source mismatch remains separate (#58).

FOOD current/literal-original activity joins, blocked-unpaid lineage and full
Send/collection/payment/legacy guards remain unfinished. Beginning collection can
reserve unsent ingredients. Publication/activation never implies kitchen support.
No current installable APK, Feature closure, owner-ready or production-ready claim.
