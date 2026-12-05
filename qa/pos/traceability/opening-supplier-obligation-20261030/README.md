# Opening supplier obligations — 30 October 2026

Bounded shared application increment for [#18](https://github.com/ukkera/kmp-apps/issues/18)
and native history [#51](https://github.com/ukkera/kmp-apps/issues/51). This is not
whole Feature completion, full opening setup or an owner-ready prototype.

## Implemented and reviewed

- Separate `purchasing.opening-obligation` / `purchasing.opening-obligations` v1
  command/read and original-history producer, installed once in the real common
  commerce registry. No fictional purchase, receipt, sale or cash operation.
- Mandatory exact original UTF-8 plain text, 1–4,096 bytes, plus source identity,
  original evidence UUID/reference/date/amount/terms. The Master derives capture
  scope, actor, time, digest and ownership. Capturing operator-supplied text does
  not verify supplier signatures or the truth of its claims.
- Proposed atomic immutable debt/evidence record and permanent obligation,
  evidence, exact source-identity and normalized supplier-reference claims.
  Existing amount-bound Purchasing Approve authority governs creation; current
  Purchasing Read **and** Inventory Cost Read govern financial projection.
- Five finite original refusal paths reconstruct first refusal/result/resources
  from genuine native BEFORE sources and original employee authorization. Exact
  five nonbusiness mutations and closure/dependency checks are required; missing
  or unsupported history remains held. This source connection is not a native
  reopening result.
- Shared Purchasing entry, saved-intent review, separate submission, original
  uncertain recovery, matching acknowledged follow-up and protected readback.
  No-cost selection sends no financial read; it does not infer a zero balance.
  One complete document per UI page; last-scanned cursor semantics are retained.

Separate source review corrected missing original-result follow-up, confirmation
retention after edits, filtered cursor handling, oversized documentary display and
foreign-scope projection. Exact contiguous bilingual display parts respect Unicode
without truncating the original. Backend/core source and frozen-oracle harness
bindings were reviewed separately from test design. Existing schemas, command
identities, physical-original interpreters and old codec behavior remain unchanged.

[Application contract and limits](../../../../docs/pos/OPENING-SUPPLIER-OBLIGATIONS.md) ·
[Behavior contract](../../contracts/OPENING-SUPPLIER-DOCUMENTARY-BEHAVIOR.md) ·
[22 frozen opening-debt cases](../../freezes/opening-supplier-obligation/README.md) ·
[Six frozen documentary-boundary cases](../../freezes/opening-supplier-documentary-boundaries/README.md) ·
[Complete case/binding map](CASE-MAP.csv).

## Actual verification

**17 new methods passed:** nine production-codec slices and eight controlled
shared gateway/controller slices. **13 unchanged session gateway methods passed.**
Zero failures/errors/skips in those executed tasks. Exact raw documentary fixtures
and independently frozen numeric/refusal expectations were preserved.

The tested source/harness/configuration are those introduced by this record's
commit, based on `f6b901f`; unrelated documentation and subsequent uncompiled native
test work do not extend these results. [Exact methods and outcomes](RESULTS.json).

- Initial production compilation failed on a cross-module nullable cursor smart
  cast. Capturing the same cursor in a stable local fixed that compile error.
- The corrected focused run executed catalog/gateway tests successfully, then
  failed compiling the **existing** JVM `RoomPersistentThrottleStoreTest`: its
  obsolete `transaction` calls do not match the current API. Database JVM tests
  and later tasks did not run in that attempt. This known #58 fixture blocker
  was not removed, repaired by a security bypass, or counted as passing.
- Relevant database common regressions and application compatibility are checked
  separately below; their platform scope does not replace missing JVM/native
  automation.

The separate compatibility batch **passed**: 110 unchanged database common
regressions on Android host and 68 unchanged shared UI JVM methods, zero failures/
errors/skips. Affected core/catalog/gateway/UI Android compilation and both Android
localTesting and Desktop entry compilation executed successfully. This is **191
unchanged regressions** plus **17 new bounded methods**, not full application or
native acceptance.

```sh
./gradlew :adapters:catalog-store:jvmTest --tests '*OpeningSupplier*' \
  :adapters:app-gateway:jvmTest --tests '*OpeningSupplier*' \
  --tests '*SessionGatewayFrozenSlicesTest*' \
  --tests '*SessionGatewayFrozenPolicySlicesTest*' \
  --tests '*SessionGatewayFrozenNoAccessSlicesTest*' \
  :core:database:jvmTest :ui:app:jvmTest \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin \
  --offline --console=plain
# Focused tasks passed; overall attempt failed at existing database JVM fixture.

./gradlew :core:database:testAndroidHostTest \
  --tests '*RetainedCommandCodecTest*' --tests '*ProtectedLocalSecurityCodecTest*' \
  --tests '*LocalAccessIssuanceCodecTest*' --tests '*LocalAccessBearerSyntaxTest*' \
  :ui:app:jvmTest :apps:android:compileLocalTestingKotlin \
  :apps:desktop:compileKotlin --offline --console=plain
# Separate compatibility/regression batch passed.
```

Controlled client/session/current/read/result replies and the memory-only journal
are **not** genuine Master authorization, durable evidence, Room/SQLite history,
admitted RPC or installed UI. Codec failures do not measure zero ledger effects.
The read DTOs are supplied independently, not produced by the staging operation.

## Remaining required work

All **22 whole ODI cases**, ten broader ODA obligations and six supplementary
cases / 20 complete variants remain **NOT_RUN**. No whole acceptance pass is claimed.
Positive A/B/C creation, real supplier producers, durable original/effects/audit/
outbox, current Master permission/commit/disclosure races, duplicates/concurrency,
lost replies, close/reopen/process restart and admitted RPC remain unverified.

The supplement's whole accepted journeys, installed language switching, unsupported
media intake, saved-original replacement and all eight entry/saved-review edit
trials remain unbound. An immutable staged intent is not silently reclassified as
an editable saved draft. General attachments/PDF/images are not this text intake.

Opening settlement/advance/credit allocations, payable reports, full resumable
setup/import/training/live transition, stock/value/cash integration and coherent
backup/restore remain required. Invoice/advance payment cannot substitute for
opening settlement. Zero/negative credits and company-wide disconnected/alias
conflicts are not implemented by this positive branch-local debt operation.

Native Android execution remains unavailable after the documented OS boot/watchdog
failure; no unchanged emulator retry or APK installation is claimed here. Apple/
Windows native and physical roles are unverified. Official P2pKit rc8 remains in
use; [upstream #531](https://github.com/p2pKit/P2pKit/issues/531) remains open and
qualified production callback-provenance/RPC composition is incomplete. No fork,
latest-peer substitution or security bypass is introduced.

Automation remains [#42](https://github.com/ukkera/kmp-apps/issues/42) /
[#59](https://github.com/ukkera/kmp-apps/issues/59); owner/manual acceptance is
separate in [#61](https://github.com/ukkera/kmp-apps/issues/61). Central implementation
and verification remain held.
