# Historical payment classification correction — 4 November 2026

Scope: [#26](https://github.com/ukkera/kmp-apps/issues/26) under
[#5](https://github.com/ukkera/kmp-apps/issues/5); protected application/RPC
integration [#50](https://github.com/ukkera/kmp-apps/issues/50), genuine
persistence/integration [#59](https://github.com/ukkera/kmp-apps/issues/59),
reporting consequences [#32](https://github.com/ukkera/kmp-apps/issues/32).
This is a bounded implementation checkpoint, not completion of those Issues.

## Implemented source

- Normalized retail payment Start retains the selected configured external tender
  and exact original policy row. Later accounting validates that original ancestry,
  not today's policy; external attestation creates no cash movement or change.
- A dedicated amount-limited `PAYMENT_CLASSIFICATION_CORRECT/PERFORM` action
  appends an immutable correction and advances a per-payment CAS head. Record,
  position, membership and initial-head claims protect original linkage and
  duplicate/predecessor consumption. Original payment, receipt, submitted close,
  cash, stock and return entitlement are not rewritten.
- Protected Source/History reads show the original payment and counted submitted
  close separately from subsequent classifications. Reads require current Master
  review access. Only normalized retail sources with qualified
  `SubmitCountedClose` are supported; legacy combined `SubmitClose` is unavailable.
- Fixed `PAYMENT_CORRECTIONS` routes
  `pos.payment-correction.{read,execute,lookup}/1` reuse existing bounded carriers
  and original-call lifetime. Only the dedicated correction command/read keys
  are admitted. Authentic retained identity and current correction/recovery access
  govern disclosure; recovery does not prepare a new correction or reread
  advanced sale, tender or close sources.
- Shared setup/workspace/editor connects sale lookup, original-payment selection,
  separate Stage/Submit, typed result validation, durable client remembrance and
  original recovery/application acknowledgement. The correction-only workspace
  excludes checkout money, order editing, FOOD, inventory and generic configuration.
  Android maps the selected profile to the actual retained RPC client; it adds no
  duplicate business implementation. Native Desktop/Apple composition is not added.

[Domain reducer](../../../../apps/pos/domain/sales/src/commonMain/kotlin/com/ukkera/pos/sales/PaymentClassificationCorrections.kt) ·
[Typed contract](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalPaymentCorrectionContract.kt) ·
[Command/read handlers](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalPaymentCorrectionHandler.kt) ·
[Append-only storage](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalPaymentCorrectionStorage.kt) ·
[Shared workflow](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalPaymentCorrectionWorkflow.kt).

## Review and automated results

Source review covered original tender ancestry, append/CAS/effect closure,
retained identity/current authorization, fixed RPC selection and shared application
attachment. Integration findings were corrected: semantic tender kind/ID
comparison rather than metadata-only inequality, and clearing sale search before
selecting an explicit payment-history reference. Malformed-result test assembly
was adjusted to exercise decoder rejection without changing its expected outcome.
Compilation also identified two omitted catalog profile selectors and one
fixed-control test enum branch; all now explicitly reject the unrelated profile
without accepting defaults or changing frozen controls. The gateway query guard
now uses the existing bounded canonical decoder and payload-content comparison
rather than comparing plain request-object identity. A focused gateway failure
also exposed the wrong error classification for contradictory retained tender
metadata: returned outcomes now preserve `STORAGE_UNCERTAIN`, while unavailable
history reads retain `UNAVAILABLE`. The original assertions were unchanged;
historical failed attempts remain failures, not passing results.

Results below are revision-specific bounded checks, not native/LAN acceptance.
The results span compatible selections; they are not a single full-suite run.
Affected Android application and Desktop Kotlin compilation passed.

- Domain: **50 passing JVM methods**, zero failures/errors/skips: 15 new
  correction/external-original SUPPORT methods and 35 collection/snapshot
  regressions. They exercise actual reducers but controlled authority/stock inputs,
  not durable native business transactions.
- Sales-store: **77 passing JVM methods**, zero failures/errors/skips: 10 new
  correction contract methods, five retail selectors and 62 cash/receipt regressions.
- Shared UI: **50 passing JVM methods**, zero failures/errors/skips: 21 new
  profile/controller/rendered methods and 29 navigation/restoration/session
  regressions. Controlled service replies do not qualify Master authority or
  persistence. The 18 requirements-only UI cases remain distinct from method counts.
- Security: **41 passing JVM methods** on compatible unchanged security inputs;
  these are evaluator/regression checks, not admitted RPC/current native authority.
- Database: **90 passing JVM methods** across two compatible selections,
  zero failures/errors/skips: three new
  fixed-profile checks and 56 authentication-fence, retained-codec, retail-carrier
  and kitchen-carrier regressions, followed by 13 exact-class session revocation/
  selective invalidation methods and 18 cash-closing candidate methods. The later
  exact-class run resolved the earlier unmatched package selectors, not a test failure.
- Gateway: **28 passing correction JVM methods** on the corrected source:
  17 workflow/result, one classification parity, seven retained-provider and three
  canonical-read guard methods. The initial 78-method selection had one failure;
  its other 50 retail/warehouse/kitchen/restoration/session regressions passed on
  compatible unchanged inputs. This is not one all-green 78-method execution.
- Database, sales-store, catalog-store and UI JVM source compilation passed.
  The final public correction-query decoder and gateway compilation also passed.
- Local-RPC: **eight passing JVM custody/cleanup methods**, zero
  failures/errors/skips; affected JVM source compilation passed.
- Catalog-store: **three passing JVM SKU/profile selector methods**, zero
  failures/errors/skips. These capability checks do not supply employee authority.
- Affected Android modules, `:apps:android:compileLocalTestingKotlin` and
  `:apps:desktop:compileKotlin` passed. This compiles the actual application
  composition, not an APK assembly or installed workflow. Apple target compilation
  and native platform composition remain unverified.

These selections have **397 distinct passing methods across compatible runs**,
including **77 new bounded correction SUPPORT methods**. The failing gateway
attempt is preserved separately; its corrected 28-method scope passed. This count
does not represent 397 complete workflows or native/RPC integration cases.

Focused verification uses the ordinary POS Gradle wrapper, JDK21 and declared
dependencies. Relevant tasks: `:domain:sales:jvmTest`,
`:adapters:sales-store:jvmTest`, `:ui:app:jvmTest`, `:core:security:jvmTest`,
`:core:database:jvmTest`, `:adapters:app-gateway:jvmTest`,
`:adapters:local-rpc:jvmTest`, `:adapters:catalog-store:jvmTest`.
The new SUPPORT selectors are `*pay10classificationcorrection.*`,
`*pay10paymentcorrectionsrpcv1.*` and `*pay10paymentcorrectionsui.*` in their
own modules. Revocation/cash-closing use exact class selectors
`*LocalMasterRpcSessionRevocationSupportingTest`,
`*LocalMasterRpcSelectiveSessionInvalidationSupportingTest`,
`*CashClosingRejectionCandidateSlicesTest`; local-RPC uses
`*BusinessRequestCustodyV2SupportingTest`/`*BusinessRequestCleanupV2SupportingTest`,
and catalog uses `*RetailOrderRpcSkuSelectorSupportingTest`.

## Frozen requirements and outstanding qualification

Unchanged [commerce-v1](../../freezes/commerce-v1/README.md)
`COM-PAY-10-I/E` requires original CARD10000, original submitted expected100000,
count110000 and variance+10000. The linked classification is CARD−10000/CASH+10000
with physical cash delta0; today's drawer remains50000. Original payment,
attestation, receipt and submitted close remain immutable.

Both **whole COM-PAY-10-I/E remain NOT_RUN**. Pure reducers, DTOs, controlled ports
or selectors do not qualify actual current native authority, atomic result/audit/
outbox persistence, admitted RPC, concurrent consumption, restart/restore or an
installed application. Genuine non-device integration remains implementation work
in #50/#51/#59; it cannot be relabeled deferred device acceptance.

Remaining implementation includes unsupported native pending accounting and
supervisor/other original paths, wider split/food/supplier/external/refund and
post-close dispute scope in #26, and period/report totals in #32. Current-schema
Desktop composition #56, Android founding #55 and Apple integration #57 remain
incomplete. Earlier lifetime-fixture failures are not resolved by these checks.

Official P2pKit `0.8.0-rc11` remains unchanged.
[Upstream #543](https://github.com/p2pKit/P2pKit/issues/543) owns terminal transport
Receipt preceding durable application acceptance; source-confirmed, not a
reproduced exploit. Application acknowledgement is not its fix. No SDK fork or
security bypass is introduced.

Deferred installed API24/API31+ and supported Desktop/Apple runs belong in
[#63](https://github.com/ukkera/kmp-apps/issues/63), owner acceptance in
[#61](https://github.com/ukkera/kmp-apps/issues/61). No new signed APK or successful
installation/runtime run is claimed here. Central implementation and verification
remain held.
