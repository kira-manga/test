# Original paid-sale financial preview — 4 November 2026

Owning implementation: [#33](https://github.com/ukkera/kmp-apps/issues/33).
Parent: [#7](https://github.com/ukkera/kmp-apps/issues/7). This is a bounded
financial preview increment, **not completion of immutable receipts/reprints**.

## Production connections

- The existing paid-sale read separates a qualified normalized sale's immutable
  quote/Finalize from current remaining return rights. It retains the original
  sale's revision and current Master `RETURN_RECEIPT_LOOKUP` authorization.
- Explicit older profiles retain the previous identical-sale/entitlement checks
  and entitlement-revision binding. No new legacy producer proof is inferred.
- The shared application displays original before-discount/discount/payable
  totals, sold portions, posted item/charge net and tax components, and recorded
  tender identities/types/amounts/policy requirements. Components are already
  discounted; the advertised discount is not deducted again.
- Sequential bounded pages preserve `sale-portions` offsets and add component
  and tender sections. The real sale header holds at most 27 values; pages hold
  at most 23 records, including the unchanged separately protected links.
- Missing access is not proof of no payment. A zero-tender source is not replaced
  with an invented cash payment. No new print, reprint, export, payment, return or
  goods-receipt command is introduced.

Source: [LocalCollectionReads.kt](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalCollectionReads.kt),
[LocalReturnStorage.kt](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalReturnStorage.kt),
and [LocalCollectionWorkflow.kt](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalCollectionWorkflow.kt).
No persisted schema, read key, V1 wire fields, native interface or library version
changes are introduced.

## Review and automated evidence

Source review resolved a candidate legacy consistency regression by retaining
its previous checks. The corrected backend and shared presentation source review
found no remaining blocker within this bounded diff. Review is not runtime proof.

The candidate is based on `6dbe8c2d575bb31c3a05cbc97eaa41195863149d`;
the commit containing this record identifies the integrated source. JDK 21 and
the ordinary POS Gradle wrapper executed these focused JVM selections:

| Module | New bounded SUPPORT | Existing regressions | Total passed | Failures / errors / skipped |
| --- | ---: | ---: | ---: | --- |
| sales-store | 9 | 91 | 100 | 0 / 0 / 0 |
| app-gateway | 10 | 93 | 103 | 0 / 0 / 0 |
| Total | 19 | 184 | 203 | 0 / 0 / 0 |

```text
:adapters:sales-store:jvmTest
  --tests '*independent.immutablesalesdocuments.*'
  --tests '*RetailCustomerReceiptFrozenV1*'
  --tests '*independent.returnabsentexpectationv3.*'
  --tests '*independent.returnsourceomittedexpectation.*'
:adapters:app-gateway:jvmTest
  --tests '*independent.immutablesalesdocuments.*'
  --tests '*RetailCustomerReceiptFrozenV1Gateway*'
  --tests '*independent.managerorderpresentation.*'
  --tests '*independent.manageroriginalquotev1.*'
  --tests '*independent.returnabsentexpectationv3.*'
```

The initial sales-store selection stopped during harness compilation because its
timestamp used a nonexistent `UtcInstant.parse` method. Binding to the existing
`UtcInstant(Instant.parse(...))` constructor preserved the exact frozen timestamp
and assertions; the corrected 100-test selection passed. That initial attempt
was not a test pass.

The new backend SUPPORT exercises actual source loaders, normalization and
prepared-read requirements over inert data: original arithmetic, damaged/foreign/
unsupported sources, missing or mismatched legacy entitlement, advanced legacy
revision, declared missing companions, and refusal to release with no grant.
Positive normalized quote/Finalize provenance and successful protected result
release remain **unbound**; data nonmutation is not a real ledger-delta result.

The new gateway SUPPORT routes the actual shared mapper through controlled
endpoint/session ports. It traverses all **137 portions × 8.75 = 1,198.75 EGP**
and their 137 supplied net components across 14 pages, preserves promoted paid
values, distinguishes zero from unavailable, and checks membership/cursor/text
guards, controlled denial and lease-loss fencing. F-PROMO/F-LARGE tender membership
is an explicitly unbound control dimension, not an authentic no-tender claim.
Additional tender coordinates/policy flags are passthrough bindings, not historical
source evidence. Complete original content, real Master revocation, native
persistence, admitted RPC, restart and rendered Arabic layout are not qualified
by these methods or by regressions with production-oriented names.

Affected sales-store/gateway JVM compilation and Android local-testing/Desktop
application Kotlin compilation passed. Initial combined compilation attempts
did not complete; the narrowed final platform command below succeeded, without
changing production source to accommodate a build failure.

```text
:adapters:sales-store:compileKotlinJvm
:adapters:app-gateway:compileKotlinJvm
:apps:android:compileLocalTestingKotlin
:apps:desktop:compileKotlin
```

Compilation is not behavioral acceptance. Apple compilation/runtime remains
unrun. No new application assembly, installation, launch or physical-printer
result is claimed by this record; the earlier APK pair still represents
`6dbe8c2d`, not this preview increment.

Independent expectations are frozen in
[immutable-sales-documents v1](../../designs/immutable-sales-documents/README.md).
All **26 whole IRD cases remain NOT RUN** until their complete production,
persistence, authority and document boundaries are exercised. Supporting methods
must not be reported as whole-case acceptance.

## Remaining development and acceptance

#33 still requires the complete immutable document/numbering/display-source
contract, full original identity/actor/item/variant/modifier/terms/cash-change and
fulfillment/return-exchange content, marked-copy preparation and recovery, proper
full-document action/field authorization, and required genuine production
integration. Actual native source/current-authority/RPC/persistence/restart
coverage is not established merely by a mapper or a controlled read.

Older-profile immutable Finalize qualification independent of current return
rights remains unfinished; this change intentionally preserves their old checks.
Complete bounded wire/export content and original printable labels are not added
by these existing V1 projections. The frozen specification records unknown
contracts U-01–U-10; synthetic fixture labels/numbers are not production defaults.

Physical printer routing/output uncertainty belongs to #41. Deferred installed,
simulator/device/peripheral runs belong to [#63](https://github.com/ukkera/kmp-apps/issues/63),
and owner acceptance to [#61](https://github.com/ukkera/kmp-apps/issues/61).
Pending device testing alone is not why #33 remains open: genuine implementation
and non-device integration work remain. Central implementation and verification
remain held; fiscal acceptance is not inferred from this local financial preview.
