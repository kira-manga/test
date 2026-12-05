# Current unpaid FOOD payable: implementation and verification

Local increment for [#28](https://github.com/ukkera/kmp-apps/issues/28),
[#6](https://github.com/ukkera/kmp-apps/issues/6) and automated verification
[#42](https://github.com/ukkera/kmp-apps/issues/42)/[#59](https://github.com/ukkera/kmp-apps/issues/59).
**Development incomplete; owner acceptance remains separate in #61.**
Central implementation and verification remain held.

## Production changes

The source containing this record extends `213068fdc24a073eff274d6d1138752d8dc3d3a3`.
The common domain projection calculates informational current money from complete
original posted item-net/tax amounts for open, uncollected, genuinely never-sent
work. Ordinary pre-send cancellation removes only the cancelled contribution;
original batches remain intact. Known eligible empty/all-cancelled work is zero.
Sent, collected, paid/unknown or closed work and unsupported charge profiles are
unavailable, not zero or a waiver. No stock, kitchen or financial effects are added.

The actual registry adds `sales.food.check-kitchen.read` version2 beside the
unchanged version1. Its mandatory nullable amount accompanies one protected owner
order/revision cut. The reader closes all contributing original sources, including
routed/quoted members outside the displayed page. Known ordinary V2 recomputation
clears the cancellation advisory; old reads retain their original behavior.
The gateway selects advertised V2 without fallback after its failure. Shared EN/AR
UI presents current money separately from historical quotations. Amounts never
constitute permission to Send, collect or pay.

[Public contract](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE.md) ·
[Domain](../../../../apps/pos/domain/sales/src/commonMain/kotlin/com/ukkera/pos/sales/FoodFinancial.kt) ·
[Protected reader](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodReadsV1.kt) ·
[Versioned contract](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodCheckKitchenRead.kt) ·
[Gateway](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalFoodWorkflow.kt).

A separate minimal Android retention correction removes duplicate original-state
validation from the company writer. Original validation and transition precede
company-extension validation and transition; complete readers still perform both
validations. Key protection, deadlines, custody, close/readback and wire formats
are unchanged. It is not by itself proof that company initialization now succeeds.

## Review and automated results

Separate production-source reviews found no blocking defect in the scoped
store/domain/registry and gateway/UI/native changes. The bounded harness was
reviewed against two independently frozen requirement specifications; no frozen
input, assertion or expected outcome was weakened.

Ordinary `:apps:android:assembleLocalTesting` and
`:apps:android-runtime-tests:assembleLocalTesting` **passed** with affected
security/domain/store/catalog/gateway/UI Android compilation. Both installable
APK signatures verified and match. Both isolated packages declare minSdk24; the
application is nondebuggable and the standalone runner targets that application.
The unchanged instrumentation packaging was up to date. Assembly/signature checks
are not runtime or business acceptance.

**44 focused JVM methods passed:18 new bounded methods and26 selected unchanged
regressions, zero failures/errors/skips.** All five selected `jvmTest` tasks
completed successfully; XML reports identify the actual executed methods.
[Exact suite results](RESULTS.csv).

| Module | Methods | Scope |
| --- | ---: | --- |
| domain/sales |5| Original posting/cancellation/repricing boundary and missing-member projection |
| sales-store |10| Four new codec methods and six unchanged diagnostic regressions |
| catalog-store |2| Actual V2 registry uniqueness and unchanged quotation-registry seam |
| app-gateway |14| Four new negotiation/pagination methods and ten unchanged blocked-state regressions |
| ui/app |13| Four new shared value/copy methods and nine unchanged controller/notice regressions |

These are bounded production-domain/codec/client/registry/shared-model checks, not
complete protected Master/persistence/RPC or native workflow acceptance.

The current APK pair installed successfully on official API24 software emulation
after unlocked/ADB/framework readiness with121 seconds of unchanged framework
identity. One unchanged frozen retail selector crashed without completed JUnit.
Both credentials returned, but retention completion was not observed; self-SIG9
occurred29.999 seconds after company entry and3.218 seconds after retention-next.
The exact exclusion/retention branch remains unproved. The extraction did not fix
this runtime blocker. [Source-specific Android evidence](../android-api24-compatibility-20261031/README.md).
API31+/full native and business workflows remain unverified.

## Frozen expectations and remaining acceptance

- [FCUP version1](../../freezes/food-current-unpaid-payable-v1/README.md):14 whole cases.
- [FCPV2 version2](../../freezes/food-current-payable-contract-v2/README.md):14 whole cases.
- [All28 whole-case mappings](CASE-STATUS.csv) remain **NOT_RUN**, with explicit
  bounded bindings and missing production obligations. A passed subassertion must
  not become a whole-case pass.

Controlled domain pricing, scripted client replies, codec/registry and shared
model/copy checks cannot establish actual production source/native custody,
Master revocation and release boundaries, admitted RPC, legal persisted operations,
concurrency, retry/lost-response/restart/fault/backup or screen rendering.
Independent old wire goldens, alternate admitted currency/monetary-bound fixtures
and broader financial policies remain unbound. Genuine later quotation routing,
Send/BeginCollection and physical workflows remain required and fail closed.
Official P2pKit [#531](https://github.com/p2pKit/P2pKit/issues/531) remains a protected
remote-integration dependency. No Feature/Epic or owner-ready completion is claimed.
