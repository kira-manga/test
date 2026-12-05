# Serial decoder and source-cancellation corrections — 2 November 2026

Scope: [#17](https://github.com/ukkera/kmp-apps/issues/17) and
[#51](https://github.com/ukkera/kmp-apps/issues/51). Source revision: containing
commit. These are shared production corrections, not whole serial completion.

## Implemented and reviewed

- All serial activation/query/result/read decoders and stored serial records reject
  repeated decoded JSON member names before deserialization. Escaped-equivalent
  names also conflict; equal names in different objects remain valid. Existing
  UTF-8, byte bounds, encoders and native signed formats are unchanged.
- Serial activation preparation rethrows coroutine cancellation unchanged before
  ordinary source-unavailable/corrupt-source catches. It no longer converts source
  cancellation into a normally returned held preparation. Ordinary fail-closed
  source handling is preserved.
- Focused source and test-wiring reviews accepted both corrections. The existing
  conflicting-code payload and saved-entry refusal are unchanged; the harness now
  also permits strict decoding to reject before saved-entry validation.

## Actual automated outcomes

| Selection | Before correction | After correction |
| --- | --- | --- |
| Two direct duplicate-member decoder methods | 2 FAIL: activation/query accepted duplicates | 2 PASS within the 40-method selection |
| Serial gateway/client-codec/Master selection | Earlier results remain historical | 40 PASS: gateway 19, client codec 15, Master 6 |
| Supplementary suspended-source cancellation method | 1 FAIL: expected identical cancellation, observed no exception | 1 PASS within the final 7-method catalog selection |
| Final catalog serial selection | Not claimed | 7 PASS: six existing Master methods plus cancellation |
| Affected catalog-store Android production compilation | Not a runtime result | PASS after each production correction |

All passing selections had zero failures, errors and skips. The selections overlap;
they are not 47 distinct tests or one fresh all-module run. The earlier 34 gateway/
client-codec passes are retained evidence for unchanged codec/gateway inputs; they
were not rerun after the separate activation cancellation correction. Final catalog
coverage passed against both corrections. No application APK or device run occurred.
Normal failure logs/results are preserved separately from later passing outcomes.

From `apps/pos`, with JDK 21 and a configured Android SDK:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.localserialregistration.*' \
  :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.localserialregistration.*' \
  :adapters:catalog-store:compileAndroidMain --console=plain
```

The first post-fix selection preceded the added cancellation method. Its baseline
selected only `LocalSerialRegistrationSourceCancellationTest.lsrcCancel001_suspendedSourceCancellationPropagatesWithoutNormalPreparation`;
the final run used only the catalog task/package above plus Android compilation.

## Requirement and verification boundary

Duplicate-member checks bind bounded observations of frozen
[LSR-21.e](../../designs/local-serial-registration/cases.md), not LSR-21.d.
Cancellation binds the observable subset of
[LSRC-CANCEL-001 v1](../../designs/local-serial-source-cancellation/README.md):
identical exception/message/cause, genuinely suspended first read, no normal
preparation/admission return, no later source replies and unchanged input. Public
mutation/evaluation and other unexposed decision observers remain a **verification
gap**, not inferred zero or full supplementary-case acceptance.

Controlled inert source replies and codec carriers are not authentic native history,
current Master authority, durable effects or RPC proof. All 21 whole serial cases /
164 variants remain UNBOUND / NOT_RUN. Authenticated private requester custody,
qualified current/final/retained time, installed stock/arrival consumers and positive
production integration [#59](https://github.com/ukkera/kmp-apps/issues/59) remain
unfinished. Deferred device campaign: [#63](https://github.com/ukkera/kmp-apps/issues/63).
Owner acceptance: [#61](https://github.com/ukkera/kmp-apps/issues/61).
No Feature closure, owner-ready build or central authorization is claimed.
