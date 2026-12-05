# Current-identity request custody — 4 November 2026

Scope: [#64](https://github.com/ukkera/kmp-apps/issues/64), under authentication
[#14](https://github.com/ukkera/kmp-apps/issues/14). Source baseline: `e2825ccf`;
results apply to the implementation in the commit containing this record.
Official P2pKit remains `0.8.0-rc11`.

## Corrected behavior

Source review found that the SDK decodes the handler request before asynchronous
Execute authorization. The previous bare current-identity serializer left that
decoded bearer outside POS cleanup when the handler was never entered. This is
a source-confirmed ownership defect, not a demonstrated exploit or exfiltration.

- Actual `pos.session.current/1` Host registration now uses the existing bounded
  request custody, separately from the business-request quota.
- Each callback claims its own input before suspension and clears it in awaited
  cleanup. An unclaimed decode remains owned until bounded expiry or drained
  retirement; this does **not** promise immediate erasure at every SDK refusal.
- Staged decoding clears replaced/failed fields and partial-byte scratch. Ordinary
  decoder diagnostics are redacted; cancellation remains cancellation.
- Wire name/version, required access field, byte-array representation, request
  limits, current Master authorization and original SDK identity are unchanged.

Source review checked the actual registration, claim/expiry race, cancellation,
closed-census refusal and callback-drain ordering. No additional blocking defect
was found in this bounded correction. Failed cleanup remains unresolved ownership,
not successful native retirement.

## Executed checks

From `apps/pos`, using the existing Gradle wrapper and pinned dependencies:

```sh
./gradlew :adapters:local-rpc:jvmTest \
  --tests '*LocalRpcCurrentIdentitySupportingTest' \
  --tests '*BusinessRequestCustodyV2SupportingTest' \
  --tests '*LocalRpcAuthenticationOwnershipSupportingTest'
./gradlew :adapters:local-rpc:compileAndroidMain
```

**PASS:** affected JVM and Android production compilation; **29 JVM methods**,
zero failures, errors or skips.

| Suite | Methods | Verified boundary |
|---|---:|---|
| Current identity | 10 | Existing DTO/codec checks plus five frozen RPR-026/028 cleanup slices: real staged decoder error/cancellation; real custody retirement, late refusal and waiting for claimed cleanup |
| Business request custody | 3 | Existing controlled-time custody/cleanup regression |
| Authentication ownership | 16 | Existing authentication input ownership regression |

The added tests use the production serializer and custody with observed mutable
buffers. They do not replace an application backend with a successful mock.
They are component integration/supporting checks, **not an actual Host, native
Master, LAN, Room or restart run**. Partial-array scratch cleanup is source-reviewed;
the probe observes returned access arrays, not every codec/native/SDK copy.

## Remaining wider verification

The unchanged [28-case remote-peer specification](../../designs/master-rpc-remote-peer-registry/README.md)
still requires its genuine native/Host/current-authority/revocation and complete
credential-census bindings in #49/#50/#59. This scoped defect correction does not
complete authentication, F13, transport Receipt ordering or any whole RPR case.
Deferred installed-device runs remain #63; owner acceptance remains #61.
No new APK, native runtime, Apple build or production-readiness result is claimed.
Central implementation and verification remain held.
