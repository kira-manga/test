# Windows CNG capability observations — 10 November 2026

These are native capability diagnostics, **not independent frozen qualification**
and not a production provider. No key material was imported/exported and no key
namespace was enumerated. [Exact results and retained-output hashes](results.json).

The first read-only run
[42763653478](https://github.com/kira-manga/test/actions/runs/42763653478)
on Windows 10.0.26100.0 opened the Microsoft Software Key Storage Provider and
observed advertised AES, SP800_108_CTR_HMAC and ECDSA_P256 support. Literal SHA256
and HMAC were not advertised. The Microsoft Platform Crypto Provider open returned
`0x80090030`; no decoded cause or general hardware-availability claim is inferred.

The successor
[42765267530](https://github.com/kira-manga/test/actions/runs/42765267530),
source `a2ef1e81`, also queried the SDK's exact `HMAC-SHA256` algorithm name:
software KSP returned `0x80090029`. A uniquely named synthetic AES key was created;
length 256 and export policy zero setters returned success. Setting GCM before
finalization returned `0x8009000d`. The exact created key was deleted successfully;
no unrelated key was opened or removed. No encryption ran, and no persistence,
restart, export prohibition or AEAD behavior was established. A separately scoped
follow-up observes finalization/property readback and post-finalize mode setting,
including CBC as an invocation control. Results are recorded below.

The SDK header documents a serialized authenticated-mode descriptor for NCrypt,
so advertisement alone neither proves a qualified native AES-GCM provider nor
establishes impossibility. A KDF is not a replacement for the existing raw HMAC
contract. STORAGE/PEPPER production composition remains unresolved. No authority,
installed identity, custody, cross-process, crash or owner acceptance is claimed.

## Working native authenticated-mode invocation

[42765783410](https://github.com/kira-manga/test/actions/runs/42765783410) finalized
and reopened the exact key. GCM mode setting succeeded **after** finalization, but
encryption returned `0x80090027`. A reopened handle initially used CBC.
[42766271246](https://github.com/kira-manga/test/actions/runs/42766271246) reapplied
GCM on the reopened handle; the same encryption parameter refusal remained.
[42766574813](https://github.com/kira-manga/test/actions/runs/42766574813) varied
the documented padding-descriptor flag; that invocation was also refused.
All exact created keys were deleted; no provider qualification was inferred.

The concrete Microsoft authenticated-mode sample then identified the descriptor
length distinction: `cbOtherInfo` is the authenticated structure's size, separate
from the pointed-to nonce/AAD/tag allocation. Using that layout and the sample's
OTHER_PADDING flag in
[42766939052](https://github.com/kira-manga/test/actions/runs/42766939052), source
`8c5b1e94`, produced successful native encrypt/decrypt and an equal synthetic
roundtrip. Modifying the tag returned `0xc000a002` and **no plaintext**. Length 256,
export policy zero and GCM property readbacks succeeded. The exact created key and
provider were released/deleted successfully. No raw key bytes were imported/exported.

These bounded observations establish a viable opaque native AES-GCM primitive;
they do not qualify the service key ACL, original intent, process/restart custody,
export/duplication resistance, persistence under crash or a complete storage provider.
An additive `WindowsSelfOwnedStorageKey` now implements the service-bound primitive
with existing-only original proof, exact ACL/profile checks, no overwrite/fallback,
and guarded data release. Integration, independent qualification and the separate
PEPPER contract remain unfinished. Hardware selection continues to refuse.

Primary source for the descriptor layout:
`microsoft/AziHSM-Guest@4c2f37d313f4a1ae27318d1d8590c8b1e5de1797`,
`samples/cpp/include/Utils/CryptoUtils.h`, `encrypt_aes_gcm`/`decrypt_aes_gcm`.
This is a Microsoft KSP invocation example, not evidence that POS uses an HSM.


## Production primitive compilation and existing regression

The additive JVM primitive and shared CNG helper compile on JDK 21. The existing
`:core:security:jvmTest` selection completed successfully: **442 methods, zero
failures/errors, 19 explicitly skipped native-platform methods** (423 non-skipped).
This Linux execution checks common/JVM regressions; it does **not** execute the new
Windows NCrypt calls, original service ACL, possession proof or custody composition.
No independent native qualification result is inferred. The restricted symmetric usage diagnostic is recorded below.


## Restricted symmetric key usage

[42769399790](https://github.com/kira-manga/test/actions/runs/42769399790), source
`8b576383`, repeated the synthetic native diagnostic with `Key Usage = 1`.
The setter/readback succeeded, the existing-only reopen and GCM roundtrip succeeded,
and tag modification returned `0xc000a002` with no plaintext. Exact created-key
deletion and provider release succeeded. Artifact `13740724088` preserves the exact
observation. The production Kotlin/JNA service-bound acquisition itself was not
invoked; service identity/ACL, original-intent, custody and native qualification
remain pending. The diagnostic does not export or import key material.


The native key wrappers also retire before the first close attempt. Both key and
provider handles receive one cleanup attempt; an uncertain close prevents further
operations and is never retried. Confirmed closure remains idempotent. Persisted
keys are retained. The unchanged security suite was rerun after this correction:
442 methods, zero failures/errors, 19 native-platform skips. This execution still
does not exercise native Windows cleanup failures or service custody.


## Genuine Kotlin/JNA native cipher execution

[42772606951](https://github.com/kira-manga/test/actions/runs/42772606951), source
`4a6a7786`, executed the five developer-authored
[WAEAD supporting methods](../../freezes/windows-original-aead-supporting-v1/CASES.md)
on hosted Windows: **5 tests, zero failures, errors or skips**. The inspected XML
records actual native roundtrips, independent ciphertext/tag/nonce/AAD tampering,
existing-only persisted-key reopen, independent-key separation and malformed-frame
refusal. The harness invokes the same Kotlin/JNA cipher function used by the
production primitive, using controlled synthetic user-scoped CNG handles.
[Exact methods, provenance and retained artifact hashes](kotlin-jna-native-results.json).

This establishes native marshalling/cipher behavior only. It does not acquire a
production storage-wrapper object or qualify service identity, service ACL,
original intent/possession, custody/history, PEPPER, cross-process/crash persistence,
installed Master/Client or owner acceptance. A prior dispatch failed its expected
source-revision precheck before native tests; that operational failure is preserved
in run `42772538552` and is not a cipher result.
