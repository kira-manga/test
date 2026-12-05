# Retail payment native-original cold replay

Scope: [#51](https://github.com/ukkera/kmp-apps/issues/51), under
[#12](https://github.com/ukkera/kmp-apps/issues/12). This increment is based on
`5c6bb92de121b8ba6df9750899de06fa8ea4e682`; the owning Issues link its integrated
revision. **It does not complete native history or the retail-payment workflow.**

## Source integration

Shared cold replay now recognizes the existing `sales.collection.write` version 3
native-original facts profile, `sales.retail-payment/v3`. It separately borrows the
exact earlier authorized physical **Start instruction**. Start here is not
application startup. Ordinary command evidence and native-original DATA remain
different; copied evidence, certificates and comparison results grant no authority.

The original must still join the committed Start result, whole certificate and
requirement, both generation-one native source rows, the reserved-operation fence,
original writer provenance and the installed producer's exact raw/PENDING effects.
Later-enrolled employees require the Start's registered historical authorization
owner to remain live through those joins. The founding-account path remains
separate. Raw observation retention never repeats collection or stock effects.

Unrelated earlier native events are structurally observed only within the closed
seven-version, unprotected retail profile. Earlier ordinary commands authenticate
against chronological native security state without retaining business proofs.
The main scan and each actually requested original still perform full joins;
required source originals are independently borrowed. Prefix observation cannot
publish main joined markers, receipt membership, complete-history admission or
current permissions. This removes nested rejoining of unrelated earlier payments,
not the need to follow genuine producer dependencies.

Native target, scanner and retained capture own separate byte buffers. Captures
reserve their existing shared budget before copying and retire it after their
actual loans close. Employee-native coverage counts survive capture retirement.
The existing 64 MiB / 256-command / 4,096-version limits are unchanged. No schema,
persisted/wire profile or P2pKit version changed.

## Review and automated verification

Source review of all five changed shared files and the frozen supporting test
binding is complete; no remaining concrete defect was identified in that scope.
**50 selected JVM methods passed**, with zero failures, errors or skips:
four new COS-DATA methods, 25 cold-history regressions, 14 receipt-selector checks
and seven receipt-membership DATA checks. Affected database, sales, catalog and
Android runtime-harness compilation also **passed**. Source review and compilation
are not native integration acceptance.

The four supporting test methods bind frozen
[COS-DATA-001–004](../../designs/cold-original-start-v1/supporting-inert-original-data-v1.md)
to the actual shared `selectNative` DATA comparison. Their input resource is an
unchanged copy of the frozen JSON. All eight top-level and sixteen nested changes
are represented; input construction is outside rejection assertions. Actor and
command labels use explicit distinct DATA aliases; operation and branch keep
their UUIDs. Source labels have separate provenance digests, full Start/certificate
labels remain in opaque bytes, the requirement remains in bytes, and the complete
outcome is committed in the native-record DATA digest.

These opaque fixtures are not valid native certificates, credentials, original
records or proof. Match, mismatch, repetition and disposal exercise only the
comparison boundary. No native session, custody, authenticated principal or
business dispatcher is fabricated. No monetary, stock, actual native close or
whole COS result follows from those supporting assertions. Post-disposal
comparison behavior is deliberately not asserted.

Selected Gradle targets, from `apps/pos`:

```sh
./gradlew --offline :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.coldoriginalstartv1.*' \
  --tests 'com.ukkera.pos.database.coldhistory.*' \
  --tests 'com.ukkera.pos.database.independent.receiptselectorv2.*' \
  --tests 'com.ukkera.pos.database.independent.receiptmembershipdatav1.*'
./gradlew --offline :core:database:compileAndroidMain \
  :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain \
  :apps:android-runtime-tests:compileLocalTestingKotlin
```

## Still required

- Execute the genuine original-Start, native-source, current-authority, retained
  result and cold-restart assertions in
  [COS-001–012](../../designs/cold-original-start-v1/cases.md). They remain UNRUN.
- Supply the genuine non-device native composition/fixtures in
  [#56](https://github.com/ukkera/kmp-apps/issues/56),
  [#57](https://github.com/ukkera/kmp-apps/issues/57) and
  [#59](https://github.com/ukkera/kmp-apps/issues/59). The current-schema native
  custody/owned driver path is Android-only; the JVM legacy opener is not a
  substitute. Missing implementation is not deferred manual acceptance.
- Complete other native cold families, including supplier, approval,
  refusal and FOOD paths. The retail-refund follow-up below adds source support,
  not genuine refund qualification. Unsupported histories remain unavailable.
- Qualify G513 (513 unrelated sales, 32,832 EVENTs) and larger bounded-history
  cases. Supporting DATA tests do not measure actual native dependency growth.
- Keep known-not-performed reservation settlement pending its explicit policy;
  this change does not invent one.

No APK was built or installed by this increment. The signed `75308e99` APK pair
predates it. Deferred emulator/device execution stays in
[#63](https://github.com/ukkera/kmp-apps/issues/63), owner acceptance in
[#61](https://github.com/ukkera/kmp-apps/issues/61). Central work remains held.

## Retail refund follow-up and native cash-sale fixture — 6 November

This follow-up is based on `96e3653a0eface109e27daa0fdcdd114af1ff8eb`.
The shared selector now recognizes only the exact existing payment and refund
command/profile pairs: `sales.collection.write/3` + `sales.retail-payment/v3`, and
`sales.return.write/3` + `sales.retail-refund/v3`. Prefix aggregate keys and the
enrollment cutoff use that selected domain. Genuine earlier Start authorization,
native source pairs, reservation fences, writer provenance and installed effects
remain mandatory. A refund still needs its actual accepted-return ancestry;
unsupported approvals, unresolved policies or missing sources do not become valid.
No persisted format, schema, resource limit or RPC contract changed.

The two shared changes and supporting binding were source-reviewed.
**Eight selected JVM methods passed**, zero failures, errors or skips: four new
[CRF-DATA-001–004](../../designs/cold-original-start-v1/retail-cash-refund-original-v1.md)
and the four existing payment DATA regressions. The new tests preserve the frozen
eight top-level and 25 nested descriptor changes, including the original sale,
receipt, return, obligation and cash allocation. They exercise exact inert DATA
comparison, not native authorization, refund execution or monetary conservation.
The [CRF-001–003 workflow](../../designs/cold-original-start-v1/retail-cash-refund-original-v1.md)
remains UNRUN.

```sh
./gradlew --offline :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.coldoriginalstartv1.*'
```

### Android fixture wiring

`NativeColdOriginalTest.cos001NativeCashOriginalAcrossTwoColdReopens` uses genuine
original setup, current employee sessions, signed catalog/opening stock and an
own cash drawer. It acquires the real physical owner before native client journal
enrollment, then drives a real Start/publication/capture, observes durable C2,
and separately applies and finalizes the sale. Two confirmed native owner
close/reopens each require fresh authentication and exact original lookup;
closed-session credentials are used only for negative challenges.

Protected reads compare the frozen cash, stock, reservation, carrying value and
paid-sale projections. A supplementary closed native census compares actual
original/source counts, request/result linkage and unchanged business fingerprints.
It does not replace normal production history admission. No test-produced
authority, seeded accepting Master or direct RecordOriginal command is used.

Affected database, sales, catalog and Android runtime-harness compilation passed.
Fixture review found missing explicit assertions for the requested line/SKU and
the finalized original portion; those assertions now bind the unchanged fixture
inputs. Final source review found no outstanding concrete defect in this bundle;
focused harness recompilation also passed. **Runtime
execution is UNRUN.** At this checkpoint this was a same-device backend binding, not full COS-001:
original displayed-presentation/instruction count, distinct payment receipt,
original sale-cost projection, UI/LAN/lost-reply and process-crash assertions remain
explicitly unbound. Customer goods-delivery receipts and test invocation counters
are not substitutes. Required non-device native composition remains #56/#57/#59;
deferred installed execution belongs to #63 and owner acceptance to #61.

The refreshed app/test pair below includes this fixture. Select it on a fresh
isolated API24+ testing installation:

```sh
adb -s "$TEST_DEVICE" shell am instrument -w -r \
  -e class com.ukkera.pos.android.independent.coldoriginalstartv1.NativeColdOriginalTest \
  -e syntheticNativeColdOriginalCos001 true -e keyProtection OS_ISOLATED \
  com.ukkera.pos.local.testing.test/androidx.test.runner.AndroidJUnitRunner
```

The key policy must be chosen explicitly; there is no hardware-policy fallback.
Never overwrite a retained unknown test intent or run the application service
concurrently. This fixture is not present in the earlier `75308e99` APK pair.

## Original-cost binding and refreshed Android pair — 6 November

Production source is [28dee76e](https://github.com/ukkera/kmp-apps/commit/28dee76ec7f3ef30bfa6d43e550157809c2780b2),
with the reviewed COS-001 test binding in this checkpoint. No production schema,
security policy, RPC contract or frozen expectation changed.

The fixture now uses the registered, protected `stock.normalized.history/2` read,
requiring both quantity and inventory-cost authority. It starts at ordinal zero
and requires a complete page. After Finalize it binds the exact submitted stock
issue, quantity **−2**, original value **−4,000 EGP minor** and original Finalize
timestamp. Earlier checkpoints require zero original cost and no ISSUE in the
complete history. The full immutable history participates in comparison across
both owner reopens. Inventory subtraction, PaidSale totals and customer
goods-delivery receipts are not substituted for the original issue or payment
receipt.

Source review found no remaining concrete defect in this bounded binding.
The changed Android fixture compiled as part of the successful test packaging.
These standard tasks **passed**:

```sh
./gradlew :apps:android:lintVitalLocalTesting
./gradlew :apps:android:packageLocalTesting
./gradlew :apps:android-runtime-tests:packageLocalTesting
```

Both APKs passed v2 signature verification and 16-KiB ZIP-alignment checks, with
the same signer as the retained `75308e99` pair. Both actual manifests declare
**minSdk24 / targetSdk37**. The app is nondebuggable; the separate test APK is
debuggable and targets `com.ukkera.pos.local.testing` using AndroidJUnitRunner.

| Artifact | Size (bytes) | SHA-256 |
|---|---:|---|
| `android-localTesting.apk` | 33,607,368 | `2799e2c0fff28caa4e1be10debf82a4dc334d7a9e724cd7513093316ea812ba1` |
| `android-runtime-tests-localTesting.apk` | 3,659,781 | `294eb78ed1514f015c0d057b21c5eadc18cb6adce5050ebd554288858650775f` |

The previous pair and its results remain historical evidence. No APK was
installed or native test executed at this checkpoint. Original-cost assertions
are **source-bound and compiled, not runtime-verified**. Distinct original payment
receipt identity/count, displayed instruction/presentation, UI/LAN/lost-reply and
process-crash variants remain unbound; no whole COS-001, CRF, CSP or G513 pass is
claimed. Required non-device native composition remains #56/#57/#59. Deferred
device execution remains #63, owner acceptance #61.
