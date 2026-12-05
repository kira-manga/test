# Return-rights client recovery increment — 31 October 2026

**Development incomplete; owner acceptance pending; central held.**
Source baseline: `32592292b46c6d3d11f50d198de95c7628ed7f9d` plus the
production and harness changes in the commit containing this record. Later
changes are not implicitly verified.

## Implemented and reviewed

The [public recovery contract](../../contracts/LOCAL-RETURN-RIGHTS-CLIENT-RECOVERY.md)
adds a Catalog action without changing existing action ordinals, journal schema
or `local.return-rights.activate` v1 bytes. Strict public decoding/normalization
refuses alternate representations instead of repairing an original request.
Journal admission checks the exact original company, command/action and semantic
identity. Continuation uses the actual branch's current permission hint, never
refreshes the original CAS/envelope, and grants no Master authority.

Recorded rendering joins the original request to the complete reference/domain
digest, original operation/actor, inner/outer code, committed flag and exact
original expected revision plus one. Overflow, malformed or mismatched receipts
provide no policy navigation. The three validated ordinary refusals have distinct
bilingual reasons and explicitly remain not applied. Reserved signature-refusal
syntax is generic/unvalidated; no negative-trust producer is invented. An accepted
receipt offers only a historical selector requiring a fresh protected content read.
Generic branch preparation cannot create an activation or signing authority.

Separate source review accepted the bounded code, including the journal-company
admission correction and distinct refusal reasons. Existing SKU activation and
original lookup/submit/ACK behavior remain separate and compatible in source.

## Automated verification

Final affected Android production compilation **PASS**, exit 0:

```sh
./gradlew :adapters:app-gateway:compileAndroidMain --offline --console=plain
```

This run includes the final journal-company hook and refusal messages. It is not
APK installation, Android startup or business-runtime verification.

Final focused JVM behavioral execution **PASS**: **21 methods**, zero failures,
errors or skips. The independently derived
[v1 freeze](../../designs/return-rights-client-recovery-v1/FREEZE.md) contains
18 cases, 11 request fixtures, 30 result fixtures and seven separate downstream
obligations. Specification consistency checks are not application test results.

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*returnrightsclientrecoveryv1.*' --offline --console=plain
```

[Exact executed methods](method-results.csv) and [case boundaries](case-results.csv)
record the actual outcomes. The first run passed 20 methods and failed one:
a test compared reference-only permission objects instead of their exact logical
values. The corrected wiring compares immutable permission/restriction scalars.
Review also corrected the original-CAS retry assertion to inspect the actual
retained result bytes rather than decoding a fresh input fixture. Frozen inputs
and expected outcomes were not changed. The corrected complete 21-method rerun
passed; first-run results remain recorded.

The harness exercises real shared codecs/journal validation/gateway/controller
code with controlled credentials, Master replies and journal ports. It is **not**
a production persistence or admitted-RPC test. Positive legacy-SKU compatibility,
other-device/delegated receipt release and authentic successful historical content
disclosure remain unbound. Routing epochs and current-pointer changes are controls,
not process/network/restart observations. CLOSE/ACK callbacks do not prove durable
ACK or installed lifecycle behavior.

## Remaining development and acceptance

All whole cases and genuine obligations remain **NOT_RUN**. Native completed-output
authoring/staging and activation UI are missing. Real Master authorization,
durable client journal/SQLite activation, authenticated admission/RPC, lost-response/
ACK recovery, revocation races, restart/restore, actual platform/UI rendering and
unchanged business ledgers are not established by compilation or controlled tests.
Positive return qualification still needs genuine product/customer-receipt/time/
promise evidence and transaction-backed decisions. Owner acceptance remains in
[#61](https://github.com/ukkera/kmp-apps/issues/61); no Feature closure, new APK,
owner-ready prototype or central authorization is claimed.
