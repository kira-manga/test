# Container deposits checkpoint — 14 November 2026

> Historical saved-WIP checkpoint. Superseded for current status by the
> [source integration and blocked acceptance record](2026-11-14-container-deposits-integration.md).
> The original checkpoint below is preserved.

Owner requested a checkpoint. #82 remains **In Progress, paused**; no development
closure or owner acceptance is claimed. Resume the saved work before starting a
second implementation. [Current issue](https://github.com/ukkera/kmp-apps/issues/82)
· [Existing checkpoint comment](https://github.com/ukkera/kmp-apps/issues/82#issuecomment-6881500068)
· [Current status](../CURRENT-STATUS.md).

## Saved source

- Application integration base: `7c4334f3` on `implement/ukkera-pos-local`.
- Separate handoff documentation: `68dfaa9a` on that integration branch.
- Deposit WIP: **`7a08e5442e630788cb8ce90a53268d2f99c3ecd0`**, local
  `wip/exchanges`, based directly on `7c4334f3`. Working tree checked clean.
  This source is not pushed or integrated; it is not available from a GitHub
  commit link. Local recovery details stay in the local checkpoint record.

The WIP saves `Deposits.collect/refund`, deposit entitlement and cash movement
kinds, `LocalDeposits.kt` command/read/codec, sales service allow-lists and handler
registration, optional `LocalPublishedSkuV1.containerDeposit`, and
`LocalCatalogDepositTermsSource` connected through `LocalBranchCommerceRegistry`.
The source selects the immutable signed SKU publication from the sold portion's
`LocalSalesPriceSourceV2.companyPublicationId`; it does not select today's catalog.
The return-policy capture format and quote capture trigger are unchanged.

## Retained validation inspected at checkpoint

From `apps/pos`, the successful invocation selected:

```sh
./gradlew --no-daemon --max-workers=1 :domain:sales:jvmTest :adapters:sales-store:jvmTest :adapters:catalog-store:compileKotlinJvm --continue
```

| Check | Actual evidence |
|---|---|
| Domain sales | 149 methods, zero failures/errors/skips; final invocation UP-TO-DATE. Four `DepositsTest` methods executed earlier on 14 November. |
| Sales-store | 603 methods, zero failures/errors/skips; final invocation executed. Includes five `LocalDepositCodecTest` methods. |
| Catalog-store | `compileKotlinJvm` executed; passed. |
| Overall selected invocation | BUILD SUCCESSFUL, exit 0, 2m 52s. |

These existing reports and the retained build log were inspected again while
making this checkpoint. No new build or test run was started. The nine deposit
domain/codec methods are **self-authored supporting checks, NOT independent**.
They do not execute sale → collect → refund through the authoritative store.

Earlier failed attempts remain historical failures: an invalid pure-domain
staleness assertion, an exhaustive effect translation and a nonexistent
`SalesRule.CURRENCY_MISMATCH` reference were corrected before the successful
selection. Later success does not turn those attempts into passes.

## Resume work and limits

1. Review the saved source, especially original-sale evidence through the commerce
   command view, current actor/session authority and retained original integrity.
2. Add store-level sale → collect → partial/full refund coverage and refusals for
   stale revisions, duplicates, wrong custodian, excess containers, missing terms
   and insufficient drawer cash. Verify atomic results and unchanged originals.
3. Test signed original-publication selection, absent/damaged/unauthenticated
   evidence and compatibility of SKUs with no deposit field. Preserve frozen
   expectations and test-design independence.
4. Run required catalog tests and affected Android/desktop compilation, then source
   review and the remaining required non-device integration. Earlier module passes
   do not satisfy these steps.
5. Integrate only reviewed, verified source on `implement/ukkera-pos-local` with
   `[skip ci]`, then update #82, #27 and #5. Keep #83 dependent on that completion.

Gateway/actions/forms/labels/report classification and cash-close presentation
remain #83; restart-history producer remains #86. V1 is retail-only, has no
container-stock movement and does not settle fiscal/legal mappings (#34/#60).
No installed/native, admitted-RPC, cold-restart or owner test result exists for
this WIP. Required implementation and non-device tests remain development work;
owner/device execution remains in #61/#63. Central work remains held.
