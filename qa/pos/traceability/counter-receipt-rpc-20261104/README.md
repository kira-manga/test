# Counter goods-receipt RPC connection — 4 November 2026

Scope: the counter-observation portion of [#31](https://github.com/ukkera/kmp-apps/issues/31),
shared application/transport [#49](https://github.com/ukkera/kmp-apps/issues/49)/
[#50](https://github.com/ukkera/kmp-apps/issues/50), and production integration
[#59](https://github.com/ukkera/kmp-apps/issues/59). This increment does not close
those broader Issues or establish goods delivery from payment alone.

## Production source connections

- Explicit `CUSTOMER_RECEIPTS` setup, RPC and shared workspace profiles connect
  the existing observation handler to fixed `pos.customer-receipt.read`,
  `.execute` and `.lookup` version-1 procedures. Existing command/query bytes,
  carrier formats, database schema and native signatures are unchanged.
- Checkout/Orders select `RECORD`. Returns explicitly selects `RETURN_LOOKUP`
  and has no recording editor or fallback to Record. Empty entry offers exact
  known-sale/event search, not an invented paid-sale listing.
- Single-portion and batch forms retain explicit original sale/revision/unit,
  quantity and observed timestamp/zone. Stage is separate from Submit.
- Retained replay/Lookup authenticates the original request and rejoins its
  immutable paid-sale source through the installed repository in the same
  authoritative transaction. Current Record/collector rights and original
  recovery grants remain required. It does not prepare a second observation,
  inspect the latest receipt Head, reprice or reinvoke the mutation.
- Matching typed result/operation/actor/time/code validation precedes durable
  client remembrance and ACK. Inconsistent evidence remains unresolved.
  Unrelated retained editors and continuations stay inert without erasure.
- Payment, Finalize, refund, claim qualification, stock issue, kitchen, printing
  and arbitrary configuration remain unavailable in this documentary workspace.
  Android supplies only the native profile-composition mapping; portable policy
  and presentation live in common code.

Source: [RPC profiles](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/LocalMasterRpcBusinessAccess.kt),
[Master retained access](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/AtomicMasterStore.kt),
[installed receipt handler](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalRetailCustomerReceiptHandler.kt),
[gateway](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalCustomerReceiptWorkflow.kt),
and [shared workspace qualification](../../../../apps/pos/ui/app/src/commonMain/kotlin/com/ukkera/pos/app/LocalCustomerReceiptUiProfile.kt).

## Review

Source review found an unrelated retained-editor callback path and Returns help
pointing to an unavailable claims screen. Both were corrected and rereviewed;
the targeted final `Recorded.result`/decision/detail binding review found no
remaining identified blocker in its scope. Review is not runtime acceptance.

The saved-original reader also preserves command-v1's existing 1–32-portion
contract: a form-v1 journal must not reject a valid original batch. Fresh form-v1
staging still creates one portion. The original replay regression passed after
removing that incompatible restriction. A controller test was corrected to
check preserved unresolved continuation evidence separately from cleared closed
presentation; its delayed noncooperative reply cannot repopulate that presentation.
Frozen expected outcomes were not changed.

## Automated verification

Base revision: `ef0bb308e46e5878e014061293c5471259e77e46` plus this increment.
The commit containing this record identifies the integrated source. **329 distinct
JVM test methods passed**, with zero failures, errors or skips:

| Module | Passing methods | New bounded SUPPORT methods |
|---|---:|---:|
| sales-store | 38 | 9 |
| database | 16 | 3 |
| UI | 18 | 14 |
| gateway | 73 | 9 |
| local-RPC | 184 | 0 |
| **Total** | **329** | **35** |

Executed tasks: `:adapters:sales-store:jvmTest`, `:core:database:jvmTest`,
`:ui:app:jvmTest`, `:adapters:app-gateway:jvmTest`, and
`:adapters:local-rpc:jvmTest`. Receipt selections include
`*independent.counterreceiptrpc.*` and existing receipt/batch, controller-ACK
and RPC-session-revocation regressions. Database/UI/gateway compilation selected
only those test sources; their excluded tests were not compiled or executed.
Production sources and dependencies were not filtered. Local-RPC used its full
test source set. The two initial UI/gateway failures were corrected as described
above; their final selections passed. Initial failures remain historical evidence,
not passing results.

Affected production JVM compilation, `:apps:desktop:compileKotlin`, and Android
`:apps:android:compileLocalTestingKotlin` passed. The Android task compiled the
affected production database, sales/catalog/RPC, shared UI/gateway and native
application composition against the unchanged dependency and schema versions.
No earlier APK or test result verifies this diff. These results exercise bounded
codecs, carrier/profile selection, installed-reader qualification, controlled
gateway ports and controller continuity; they are not whole-workflow acceptance.

## Remaining verification and scope

Frozen [v1 cases](../../designs/counter-receipt-rpc/cases.md) and
[v1.1 envelope supplement](../../designs/counter-receipt-rpc/result-bindings-v1.1.md)
remain unchanged. All **32 whole CRRPC cases remain NOT_RUN**. Controlled ports,
inert source data, typed carriers and model journals do not qualify actual
Master authorization, native custody, production persistence, admitted RPC,
process restart or atomic business/result/audit/outbox deltas.

Required genuine non-device production integration is still unfinished (#59),
not deferred as manual testing. Exact contract-valid byte-edge accounting and
257-original refusal bindings remain unresolved. Broader #31/#49/#50 scope,
full document/printing work, and native #55/#56/#57 work remain incomplete.

Official P2pKit remains `0.8.0-rc11`; upstream
[#543](https://github.com/p2pKit/P2pKit/issues/543) remains open for durable
application acceptance before terminal Receipt. No POS-maintained SDK fork or
accepting security bypass is introduced.

Deferred installed/device/lifecycle/platform runs belong in
[#63](https://github.com/ukkera/kmp-apps/issues/63), with owner acceptance in
[#61](https://github.com/ukkera/kmp-apps/issues/61). Neither is passed by this
increment. Central implementation and verification remain held.

## Signed Android packaging — not runtime qualification

Production source: [50752833](https://github.com/ukkera/kmp-apps/commit/507528330325399772a6a1546d50937c1ffb7d3c).
The application includes this receipt connection and the original paid-sale
financial preview. Production source was unchanged during packaging.

Ordinary Gradle tasks `:apps:android:packageLocalTesting` and
`:apps:android-runtime-tests:packageLocalTesting` **passed** in 3m23s, reusing
compatible completed compilation/desugaring outputs. Earlier full assembly
attempts did not complete: one encountered Java heap exhaustion and was stopped;
the adjusted attempt was terminated by the operating system. Neither is a
successful full assembly or lint result. No new build framework was introduced.

| Check | Actual result |
|---|---|
| Application | 32,951,972 bytes; `com.ukkera.pos.local.testing`; nondebuggable |
| Instrumentation | 2,515,340 bytes; `com.ukkera.pos.local.testing.test`; `AndroidJUnitRunner` targets the application |
| Declared Android versions | Both minSdk24 / targetSdk37 |
| Signatures | Matching single valid v2 signers, continuous with the previous pair |
| ZIP alignment | `zipalign -c -P 16 4` passed for both |
| Installation / launch / runtime | **NOT_RUN** |

Delivered filenames: `ukkera-pos-local-testing-50752833.apk` and
`ukkera-pos-runtime-tests-50752833.apk`; both delivered copies were compared
byte-for-byte with the checked build outputs and match. The new application differs from the
previous `6dbe8c2d` package despite equal total sizes. The instrumentation APK
is byte-identical to that previous pair, so it adds **no runtime coverage**.
Application ABIs: arm64-v8a, armeabi-v7a, x86 and x86_64; the test APK embeds no
native libraries. ZIP alignment is not ELF or runtime page-size qualification.

Use the isolated testing package and synthetic data only. No default accounts
or fake business data are included; original setup creates the selected
credentials. Preserve unresolved native originals rather than resetting them.
See [installation instructions](../android-report-installer-candidate-20261104/README.md#device-execution)
and [ordinary instrumentation commands](../../../../docs/pos/BUILDING.md#native-instrumentation-baseline).
Runtime campaign #63 and owner acceptance #61 remain unpassed. Packaging does
not establish native startup, admitted RPC, atomic persistence, restart, complete
API24+ behavior or an owner-ready/development-complete prototype.
