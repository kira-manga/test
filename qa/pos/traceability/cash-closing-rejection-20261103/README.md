# Cash-closing rejection history — 3 November 2026

Scope: [#24](https://github.com/ukkera/kmp-apps/issues/24) LF-CASH-04 → #5; original history #51 and genuine integration #59. Applies to the production source committed with this record. Central implementation and verification remain held.

## Implemented

Shared history has a closed BEFORE-only lane for rejected Begin/Cancel/count/recount/counted-delivery/counted-submission/Review and counted ReceiveSafe. Retained combined SubmitClose is supported only for existing-count/delivery bypass refusals. Successful Apply routing is unchanged.

The producer compares exact original normalized bytes, identities, authentication/policy/time, whole owner/amount-bound requirement, canonical first refusal and resources. It reads actual native BEFORE sources with already joined originals, including real count-index DeliverCountedClose lineage for receipt. The core reuses the distinct original founding/enrolled rejection proofs and closes all five nonbusiness mutations with no cash/count/transfer/ACK/assignment writes, claims, jobs, approvals or deadline. No current grant, historical command execution, fabricated AFTER or empty-work default is introduced.

Domain guards reuse live value checks without effects. Food indices use actual rows/claims/frame chunks and simple direct-predecessor bounds; existing per-input normalized-frame and stock comparators are preserved. No wire/schema/platform contract changes.

## Verification

Stable core, domain, store and frozen-harness source reviews accepted the bounded change with no remaining actionable finding. Food per-input comparators and frozen input bindings were corrected before execution; frozen expectations were not changed.

Common metadata and JVM/Android production compilation passed for the affected database/sales/sales-store dependency chain. One focused JVM run passed **147 methods: 25 new +122 regressions**, with zero failures, errors or skips. JUnit XML outcomes were inspected.

| Selected coverage | Passing methods |
| --- | ---: |
| New core rejection-candidate / evidence codec / money DATA | 18 |
| New immutable domain BEFORE-value guards | 7 |
| Existing cash-session behavior | 5 |
| Existing retained-command / protected-security codecs | 28 / 56 |
| Existing non-sale cash handler / translation / contract / movement codecs | 20 / 3 / 6 / 4 |

Project tasks and filters used:

```sh
cd apps/pos
./gradlew :adapters:sales-store:compileCommonMainKotlinMetadata \
  :adapters:sales-store:compileKotlinJvm :adapters:sales-store:compileAndroidMain \
  :core:database:compileCommonMainKotlinMetadata \
  :domain:sales:compileCommonMainKotlinMetadata --console=plain
./gradlew :domain:sales:jvmTest \
  --tests 'com.ukkera.pos.sales.independent.cashclosingrejection.CashClosingBeforeFrozenTest' \
  --tests 'com.ukkera.pos.sales.CashSessionsTest' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.CashClosingRejectionCandidateSlicesTest' \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.ProtectedLocalSecurityCodecTest' \
  :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.CashNonSaleHandlerTest' \
  --tests 'com.ukkera.pos.sales.store.CashNonSaleTranslationTest' \
  --tests 'com.ukkera.pos.sales.store.CashNonSaleContractTest' \
  --tests 'com.ukkera.pos.sales.store.CashNonSaleMovementCodecTest' --console=plain
```

[Domain harness](../../../../apps/pos/domain/sales/src/commonTest/kotlin/com/ukkera/pos/sales/independent/cashclosingrejection/README.md) · [Core harness](../../../../apps/pos/core/database/src/commonTest/kotlin/com/ukkera/pos/database/independent/cashclosingrejection/README.md).

The existing cash handler regressions use controlled storage/capability fixtures; they do not verify the new active native history lane. The unchanged full database suite was not rerun; earlier legacy-profile failures remain unresolved.

## Limits and remaining work

New tests exercise supplied immutable domain values and inert core candidate/codec/money data only, not an active native history command. They establish no original native refusal, current Master authority, actual mutation/resource closure, SQLite/RPC, retry/restart, race, later-shift or installed behavior. Frozen [CCJR-v1](../../designs/cash-closing-rejection/README.md) whole cases CCJR-001–028 remain NOT RUN.

Required genuine non-device integration remains #59, including the missing schema7 JVM native owner/driver fixture under #56; earlier legacy owned-profile failures remain unresolved. Food exceptional legacy-origin/payment/refund custody paths and unproved later capacity remain unsupported rather than interpreted as empty or accepted. Ordinary combined-close rejection tails and ordinary/legacy receipt origins are not admitted by the new lane.

Counted submission still requires a real matching receipt; a submitted-pending-receipt fixture requires its genuine legacy origin. Wrong-recipient authorization may deny before durable domain-rejection capture and must not be bypassed. Exact overlapping guard precedence and native capture outcomes remain unverified.

Installed/platform runs are separately tracked in #63 and owner acceptance in #61. This bounded change does not complete #24/#51/#59 or refresh the signed Android package.
