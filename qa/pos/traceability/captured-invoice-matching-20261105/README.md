# Captured invoice matching — 5 November 2026

Owners: [#21](https://github.com/ukkera/kmp-apps/issues/21),
[#22](https://github.com/ukkera/kmp-apps/issues/22), parent
[#4](https://github.com/ukkera/kmp-apps/issues/4); production integration remains
[#59](https://github.com/ukkera/kmp-apps/issues/59).
Source is the matching change accompanying this record, based on
[`6e353dda`](https://github.com/ukkera/kmp-apps/commit/6e353ddab98185570872d30e9480dd591eaad1cc).
The owning Issues link its integrated commit.

## Implemented boundary

- The shared v2 command matches explicitly selected captured goods to one exact
  PO/allocation and accepted valued receipt, proposing only the newly recognized
  payable increment in the existing six purchasing ledgers.
- Current combined `PURCHASING_INVOICE_MATCH_RECOGNIZE/PERFORM` authority uses
  the full immutable supplier claim. Explicit no-ceiling policy is distinct from
  an omitted limit; source quoting separately requires purchasing, quantity and
  cost access.
- Original capture and result remain immutable. The shared restricted RPC profile,
  source quote, original-result recovery and scalar matching workspace are
  connected; Android's LAN selector uses those same contracts.
- Goods completion is quantity-based. Unmatched zero-price goods remain partial;
  unresolved charges, including zero-value charges, prevent settlement eligibility.
  Cost-redacted views preserve goods identity, quantities and status.
- Existing V1 formats remain supported. Finite PO deadlines without qualified
  historical evidence defer instead of inventing an accepting deadline source.

See the [public contract](../../contracts/captured-invoice-matching.md) and
[purchasing guide](../../../../docs/pos/PURCHASING.md) for exact inputs, outputs,
source restrictions and remaining financial scope.

## Review and automated results

Source review covered immutable sources, exact matching proposals, original-result
retention, profile restrictions, display validation and shared continuation rules.
The reviewed display and controller tests keep their controlled-port limits
explicit. A cross-module nullable-property compilation error was corrected by
capturing the payable revision locally; validation was not relaxed.
Financial compatibility review found no must-fix in the assigned V1/V2 invoice,
credit and settlement changes. Default-field omission and historical eligibility
guards were checked in source; complete legacy-byte/retry execution is not implied.
The existing capture-RPC fixture's obsolete cost-view enum names were corrected
to `INVENTORY_COST_READ/PERFORM`, without changing any expected outcome.
The initial gateway run reported 77 passes and three failures from selectors for
the former original-claim display label. Requirements and source review accepted
four selector/classifier bindings to the current label; every assertion, amount,
input and complete operational redaction comparison is preserved. The affected
15-method class was then rerun successfully; the other 65 gateway methods were
unchanged and retain their initial passing results. The 80 gateway methods below
are distinct checks, not a sum counting repeated executions twice.

| Check | Actual result | What it verifies |
|---|---|---|
| Security matching support | **15 passed**, no failures/errors/skips | Exact combined grant/verb, full-claim ceilings, deny/revocation inputs and grant serialization through the actual shared evaluator; controlled policy sources, not a live Master transaction. |
| Catalog matching planner | **7 passed**, no failures/errors/skips | Full/partial/quality/capacity/price arithmetic, exact six-ledger proposals and full-claim requirement construction; synthetic immutable inputs, not durable effects. |
| Shared UI | **18 passed**, no failures/errors/skips | 14 matching validator/controller/navigation methods and 4 unchanged capture-RPC methods; controlled callbacks, not native rendering or storage. |
| RPC request lifetime | **8 passed**, no failures/errors/skips | Existing request borrowing, retirement, custody and cleanup regressions; not an authenticated exchange or transport Receipt result. |
| Matching gateway and capture regressions | **80 passed**, no remaining failures/errors/skips | 34 matching/profile/display/recovery, 23 capture V2, 16 earlier invoice and 7 capture-RPC methods; actual gateway/codecs with controlled source/result/journal ports, not a genuine Master commit. |
| Required genuine Master/persistence/admitted-RPC integration | **Unverified** | Current-schema native fixture prerequisite remains below. |
| Android application compilation | **Passed on `6ae30726`** | The continued compile completed the application after the initial combined run stopped early. This is compilation only, not packaging or installed behavior. |
| Android runtime-harness compilation | **Passed in the subsequent finite-approval increment** | The original offline failure was an uncached `org.jetbrains.compose.ui:ui-test-junit4-android:1.12.2`. A normal online resolution then exposed an obsolete fixture `prepare` call; binding it to the existing `prepareOriginal` API allowed the focused offline compile to pass. See the [exact later source and limits](../finite-purchase-history-20261105/README.md). No dependency/security-policy change or installed workflow result is implied. |
| Subsequent Android packaging | **Passed on `75308e99`; installed behavior unverified** | Separate standard fatal-lint, app-package and runtime-test-package tasks passed. Both APK signatures, matching signer, minSdk24 manifests and ZIP alignment were checked. The [finite-history record](../finite-purchase-history-20261105/README.md#refreshed-android-packaging) retains artifact identifiers and the earlier failures; no native execution is implied. |

These selections establish **128 distinct passing supporting methods**. Earlier
18 inventory-domain capture methods remain separate evidence on `1d3ae580`; they
were not rerun or counted here.

Focused selections from `apps/pos`:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.capturedinvoicematchingv1.*'
./gradlew :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.capturedinvoicematchingv1.*'
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.capturedinvoicematchingv1.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicecapturev2.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicediscrepancyv1.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicecapturerpcv1.*'
# After the display-label binding correction, rerun only its affected class:
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicecapturev2.SupplierInvoiceCaptureGatewaySupportingTest'
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.capturedinvoicematchingv1.*' \
  --tests 'com.ukkera.pos.app.independent.supplierinvoicecapturerpcv1.*'
./gradlew :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.businesscleanup.*'
```

## Frozen requirements and remaining work

[CCM v1.0.1](../../designs/supplier-captured-claim-matching-v1/README.md),
[combined-action binding v1](../../designs/supplier-captured-claim-matching-binding-v1/README.md)
and [display SCD v1](../../designs/supplier-captured-match-display-v1/README.md)
retain their original expectations. Supporting method results do not mark their
whole cases or platform profiles passed.

1. **Genuine production fixture:** the JVM legacy opener intentionally refuses
   current Room profile 7. Shared `RuntimeHistoryRoomStartup` requires actual
   native custody, driver ownership and history admission. #56/#57 must supply
   truthful compatible target/namespace/boot/key identity and real native owners;
   a schema-guard bypass or seeded accepting authority cannot substitute for #59.
2. **Full matching integration:** qualify original bytes/metadata, actual
   PO/receipt/allocation histories, once-only result/effects/audit/outbox, both
   revocation/commit orders, lost replies, restart and independent stock/value/cash
   non-effects. SCD-01-I4, SCD-02-I2 and SCD-03-I2 need independent source/read joins
   unavailable in the controlled gateway; SCD-05 remains unbound.
3. **Remaining purchasing:** approved variance/charge/service/no-PO resolution
   and broader credit/settlement/return workflows remain unfinished. The
   [subsequent finite-history source correction](../finite-purchase-history-20261105/README.md)
   still needs genuine native qualification. Source integration does not complete
   #21 or #22.
4. **Platforms:** affected runtime-harness compilation subsequently passed;
   installed workflows and Mac/Apple composition need their own results. Deferred runtime/device execution belongs
   in [#63](https://github.com/ukkera/kmp-apps/issues/63), owner acceptance in
   [#61](https://github.com/ukkera/kmp-apps/issues/61). Missing production code and
   required non-device automation remain development work.

Official P2pKit remains unchanged. Upstream
[#543](https://github.com/p2pKit/P2pKit/issues/543) affects transport-Receipt
qualification, not all local work. Central implementation and verification remain
held. No complete purchasing, owner-ready or production-readiness claim follows.

## Encrypted client journal recovery

**5 November 2026 — four new client-storage integration methods passed**, plus
34 existing gateway/profile/display supporting methods, for **38 selected JVM
methods with no failures/errors/skips**. Production source was
[`75308e99`](https://github.com/ukkera/kmp-apps/commit/75308e9910d68fdbe355c8958abcdde76ab9a002)
with the test-only changes accompanying this record; the owning Issues link the
integrated test revision. This run does not add another 38 distinct methods to the
older 128-method selection: 34 are repeated regressions, four are new.

The unchanged CCM v1.0.1 / binding v1.0.0 F-QUALITY oracles supply the exact
original24/240, selected22/220 and unresolved2/20 outcomes. The production shared
gateway now has direct test coverage with its production
`JvmEncryptedClientIntentJournal`, replacing the memory-only client journal at
this boundary:

- Lost scripted reply, actual private-file close/reopen and original lookup retain
  the exact operation/body/actor and original result; no new preparation/dispatch.
- Result retention remains pending across reopen until explicit acknowledgement;
  archive and another reopen preserve the exact result without another execution.
- Changed same-operation input and denied/different-actor session observations
  cannot replace or adopt the stored original.
- Missing/truncated active history and acknowledged archives fail reopen instead
  of initializing empty accepting history.

Source review accepted the final harness after correcting attempted-call counters
so rejected reads/dispatches cannot disappear behind an expected error. Existing
assertions and frozen expectations were unchanged. Actual AES-GCM encryption,
private POSIX storage and production close/reopen/archive code ran; no production
journal/gateway behavior or persisted format was modified.

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.capturedinvoicematchingv1.*'
```

**Limits:** Master/session/key-custody observations remain controlled. One scripted
execution is not evidence of one payable allocation. This is not genuine Master
or Room persistence, admitted RPC, actual process crash/reboot, protected native
key provisioning, financial/physical non-effects or a complete CCM case. All
corresponding required production and native scenarios remain open in #59/#63;
no purchasing Feature, device acceptance or owner acceptance is closed by this run.
