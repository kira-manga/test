# Android offline Ed25519 verification — 3 November 2026

## Implemented scope

On base `b13d51754f0faa59764f8f8145c4ad916a763b9e`, the
[Android offline-installation verifier](../../../../apps/pos/core/security/src/androidMain/kotlin/com/ukkera/pos/security/AndroidOfflineInstallationCrypto.kt)
now uses the already-declared official Bouncy Castle RFC8032 implementation,
with full public-key validation, instead of platform JCA Ed25519 registration.
No dependency, global provider, persisted/wire format, password, entropy or
native-authority change was introduced.

Exact 32-byte public keys, 64-byte signatures and nonempty messages up to
65,536 bytes remain required. Verification consumes the original message bytes
and rejects malformed/low-order keys and noncanonical signatures without an
accepting fallback. Six shared document roles and native-proof callers retain
their existing framing and current-state checks. See the
[public contract](../../contracts/ANDROID-OFFLINE-SIGNATURE-VERIFICATION.md).

**Review:** source and frozen-harness readback accepted with no blocking finding.
These reviews establish bounded correspondence, not native/runtime behavior.

## Actual automated results

One focused invocation from the POS Gradle root used JDK21 and the unchanged
reviewed production change and stable harness:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.offlinesignature.OfflineSignatureCompatibleFrozenSlicesTest' \
  :core:security:testAndroidHostTest \
  --tests 'com.ukkera.pos.security.independent.offlinesignature.*' \
  --console=plain
```

**BUILD SUCCESSFUL, exit 0.** Android production/test and JVM test compilation
passed; unchanged JVM production outputs were reused.

| Actual test target | Methods | Failures / errors / skipped | Bounded production entry-point invocations |
| --- | ---: | --- | --- |
| Android host | 19 | 0 / 0 / 0 | 119 direct signature, 43 parsed-document, 95 native-signature helper |
| JVM compatible regression | 14 | 0 / 0 / 0 | 87 direct signature, 43 parsed-document, 83 native-signature helper |

These are **19 distinct methods across two targets**, not 33 distinct tests.
The native-helper length refusals may occur before the raw verifier. Controlled
signature responses are frozen bytes, not a native signer or installed owner.

### Frozen-case mapping and results

The unchanged [AOSV v1 cases](../../designs/android-offline-signature-verification/cases.md)
retain their freeze-time NOT RUN record. The executed results below concern the
explicitly bound non-device slices, not whole original scenarios or all variants.

| Frozen IDs | Executed binding and outcome |
| --- | --- |
| AOSV-001–026 | Direct Android/JVM matching and changed RFC vectors, empty-message refusal, exact raw bounds and key/signature lengths: PASS. |
| AOSV-027–038 | Direct Android-only invalid/low-order keys and malformed/noncanonical signatures: PASS. JVM equivalence is not claimed. |
| AOSV-039 | Exact nine-call Android success/refusal sequence: PASS. |
| AOSV-100–105, 110–112 | Direct and actual parsed-document verification: six matching roles, all 30 cross-role substitutions, all six changed bodies and matching changed body: PASS on both targets. |
| AOSV-113–117 | Changed domain, bare body, field count/order and role spelling: direct raw verification PASS. These malformed frames are not parsed-document bindings. |
| AOSV-120–122 | Correctly signed total frames of 65,535/65,536/65,537 bytes: direct raw bounds PASS. No oversized typed-document/wire acceptance is claimed. |
| AOSV-130 | All eleven frozen positives passed through the real Android implementation while Ed25519/EdDSA Signature, KeyFactory and KeyPairGenerator registrations were asserted absent in the host-test JVM. Exact original provider identities/order were restored in `finally`. This is not an installed Android OS result. |

Every bound invocation compares complete caller key/message/signature snapshots;
no changed bytes were observed. Parsed-document checks cover owned body/signature
copies and the corpus key. Native-helper checks preserve corpus inputs and the
actual proof message; transferred response buffers have separate cleanup ownership.
Native-helper binding covers compatible inputs except the four unsupported raw
key-length cases, plus the twelve strict Android cases.

## Remaining verification and development

No APK was rebuilt, installed or launched for this change. The latest signed pair
still corresponds to production `4443bb7` and **does not include this correction**;
see [its packaging record](../android-current-candidate-20261103/README.md).

No native custody, root enrollment, approval, hardware guarantee, Master admission,
SQLite/RPC, full installation, performance or restart result follows from these
signature checks. Existing offline schema6 is unchanged; self-owned P-256 founding
and the earlier native crash/unknown durable outcome remain unresolved. Parsed
oversize-frame construction, the 32-KiB typed wire boundary, whole original
scenarios and installed API24/API31+ variants are not verified here.

[#55](https://github.com/ukkera/kmp-apps/issues/55) remains development-incomplete;
genuine integration is [#59](https://github.com/ukkera/kmp-apps/issues/59), deferred
devices [#63](https://github.com/ukkera/kmp-apps/issues/63), owner acceptance
[#61](https://github.com/ukkera/kmp-apps/issues/61). No Issue closure, owner-ready or
production-ready claim. Central implementation and verification remain held.
