# Shared FOOD quotation binding and kitchen observation

Supporting [#28](https://github.com/ukkera/kmp-apps/issues/28) /
[#6](https://github.com/ukkera/kmp-apps/issues/6), with original-history and
production automation in #51/#42/#59. This increment extends
`6a7a3759bb825e437f38a969bdbfa67358a4ebd5`.
**Development incomplete; owner acceptance separate in #61; central held.**

## Source and review

Shared selected Send closes each touched authentic quotation-backed batch,
prepares the selected unsent members and performs conversion, reservation,
ingredient issue and kitchen writes in the existing streamed transaction.
BeginCollection closes the whole order, prepares and reserves every unsent
member, converts quoted storage once and retains NOT_SENT without issue/tasks
before locking the original payable. Existing SendReserved remains pinned.

Preparation retains immutable scalar/byte observations rather than borrowed
native source handles. The sink-bearing loan repeats and matches preparation
before stock effects. Literal-original verification retains genuine quoted
before rows and checks actual routed after writes, resources, results and jobs.
Selection, original economics, source authority and recovery holds are preserved;
no schema migration, wire change, synthetic before row or SDK fork is introduced.

The protected own-check diagnostic reuses complete authentic original cuts,
including off-page members, and prepares exact quoted/routed unsent work only
when genuine installed binding/routing support is present. Satisfied preparation
reports UNKNOWN, not a positive capability or permission. Missing applicable
support reports UNAVAILABLE; source, I/O, lifetime and authorization failures
remain failures. Reads do not bind storage or change stock, tasks or money.

Separate source review accepted the increment after replacing duplicated selected
batch closure with the existing shared loader. Inactive activity was not mapped
to a kitchen-only diagnostic: UNKNOWN grants nothing, and mutation independently
enforces current activity and Master authority.

## Independent specifications and verification limits

- [Atomic binding cases](../../freezes/food-atomic-quotation-binding-v1/README.md).
- [Lawful structural value inputs](../../freezes/food-atomic-quotation-binding-value-inputs-v1/README.md).
- [Quotation kitchen observation](../../freezes/food-quotation-kitchen-observation-v1/README.md).
- [Observation behavior contract](../../contracts/LOCAL-FOOD-QUOTATION-KITCHEN-OBSERVATION.md).

## Actual JVM verification

Ordinary Gradle/JDK21 checks on this source:

```text
./gradlew :adapters:sales-store:jvmTest :adapters:sales-store:compileAndroidMain --offline
./gradlew :adapters:sales-store:jvmTest --tests '*FoodAtomicQuotationBindingFrozenValuesTest' :adapters:sales-store:compileAndroidMain --offline
```

The initial full-module run executed212 methods:211 PASS/one FAIL, no skips.
The sole failure compared a decoded quotation sidecar by object identity rather
than its canonical content. The reference-equality wiring was corrected to exact
full-envelope bytes plus independently frozen quotation/order/batch fields;
production code, fixture inputs and expected outcomes were unchanged.

The corrected17-method class passed. The other195 successful methods retain
compatible production, configuration and unchanged test inputs. Together these
are **212 unique compatible passing methods**, not a second full-suite execution:
24 new bounded methods plus188 module regressions. [Actual method inventory](RESULTS.csv)
identifies which run supplies each result. JVM and affected Android production
compilation passed; the first run stopped at its failed test before Android.

New checks cover selected W01–W15 construction/projection/correspondence/schema
refusals, P1/P2 frozen facts and defensive retention; two null/error routing-port
observations; structural body projection; and four diagnostic selector/enum
methods. Unread/null/error ports are explicitly test-only, not genuine original
source ownership or installed execution support. [Case status](CASE-STATUS.csv)
keeps every whole case NOT_RUN.

Specific missing value coverage includes multi-key route reorder, duplicate
station, ordered nonempty modifiers, same-SKU collapse/control, valid station-
version substitution, W16–W20/membership/aliases and accepting producer profiles.
Empty exposed modifier collections have no meaningful mutation here; separately
mutable snapshot input retention at correspondence also remains unverified.
Public PRICE_BATCH inclusion/tax and producer framing inputs remain UNBOUND.
Full diagnostic DTO/cut, count, passive-history, cancellation and error schedules
require genuine independently provisioned Q10/Q32 cuts; no arbitrary revision
substitutes for them. The empty-draft exact-status question remains unresolved.

## Remaining development

Full native binding,
current/original producer closure, stock/money/task readback, persistence,
admitted RPC, retries/concurrency/restart/fault/backup and supported-platform
qualification remain unverified or unbound. Public-value and codec checks cannot
satisfy those obligations. No Feature/Epic completion or owner-ready prototype.
The separate [API31 runtime record](../android-api31-native-runtime-20261031/README.md)
uses earlier6a7a375 APKs; its two bounded native passes and failed retail setup
do not verify this FOOD increment. FQR-006's previously recorded constructor-
stage discrepancy also remains unresolved; this increment does not alter it.
