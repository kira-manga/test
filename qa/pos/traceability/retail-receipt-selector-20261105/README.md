# Exact selected-sale receipt membership

Owners: [#53](https://github.com/ukkera/kmp-apps/issues/53),
[#27](https://github.com/ukkera/kmp-apps/issues/27),
[#51](https://github.com/ukkera/kmp-apps/issues/51). Source is this increment,
based on `72e731931ee2bd05fb319446493090f786746183`; the owning Issues link the
integrated commit. This is not complete return or native-history qualification.

## Implemented and reviewed

- Current receipt reads select exact same-sale EVENT locators from the native
  owner instead of reading every receipt EVENT in the branch. Each selected
  point must still match its key, revision, schema and digest; canonical original
  requests/results, HEAD, claims, predecessors and cumulative quantities remain
  independently checked. The paid original's sold quantities are not replaced
  by today's remaining return entitlement.
- The derived, nonpersistent membership starts only from complete admitted
  native history or the genuine pristine installation. Actual captured EVENT
  and committed-original images supply a bounded per-command delta. Publication
  follows normal completion and native COMMITTED settlement, not a proposal or
  supplied success flag. Rollback cannot publish that delta.
- Missing or mismatched membership is unavailable, never proved absence.
  Unsupported writers, EVENT rewrites/resurrection and uncertain native outcomes
  do not repair the map. Retirement/close denies further use. Current Master
  authorization remains a separate requirement for reads and writes.
- Source review covered the shared contracts, scanner, exact original joins,
  native owner/frame/capture, sales classifier/consumer and explicit registry
  forwarding. No outstanding concrete defect was found in that reviewed scope.
  Persisted schemas, RPC formats, selected-sale limits and SDK version are unchanged.

## Automated verification

On 5 November 2026, **63 selected JVM methods passed**, with no failures,
errors or skips in the final selections. These are supporting checks, not a
complete native workflow result.

| Selection | Passed | Boundary |
|---|---:|---|
| `ReceiptSelectorV2SupportingTest` | 9 | Actual classifier/selected-cut validation with controlled membership DATA |
| `ReceiptSelectorV2DetachedRoomSupportingTest` | 3 | Actual file-backed Room/SQLite identity guards, detached refusal and protected read preparation |
| `ReceiptSelectorV2GrowthInputsSupportingTest` | 2 | Unchanged G0/G65/G513 request inputs and quantity/time expectations; not 32,832 committed events |
| `CounterReceiptRpcCarrierSupportingTest` | 3 | Existing fixed RPC carrier checks |
| `RetailCustomerReceiptFrozenV1ProductionTest` / `RetailCustomerReceiptFrozenV1SourceValidationTest` | 21 / 8 | Existing receipt planner and source-validation regressions |
| `CounterReceiptRpcCodecSupportingTest` / `CounterReceiptRpcInstalledSupportingTest` | 5 / 4 | Existing codec/installed-profile supporting checks, not admitted network RPC |
| `ReturnFactualSourcePendingFrozenValidationSlicesTest` | 8 | Existing factual-source/pending-result regressions |

The affected Android database, sales-store and catalog-store compilations and
`apps:android-runtime-tests:compileLocalTestingKotlin` also passed. No APK was
packaged or installed for this increment. Checks used the POS Gradle wrapper,
JDK 21 and the configured Android SDK:

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.receiptselectorv2.*' \
  --tests 'com.ukkera.pos.database.independent.counterreceiptrpc.CounterReceiptRpcCarrierSupportingTest'
./gradlew :adapters:sales-store:jvmTest \
  --tests '*RetailCustomerReceiptFrozenV1ProductionTest*' \
  --tests '*RetailCustomerReceiptFrozenV1SourceValidationTest*' \
  --tests '*CounterReceiptRpcCodecSupportingTest*' \
  --tests '*CounterReceiptRpcInstalledSupportingTest*' \
  --tests '*ReturnFactualSourcePendingFrozenValidationSlicesTest*'
./gradlew :core:database:compileAndroidMain \
  :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain \
  :apps:android-runtime-tests:compileLocalTestingKotlin
```

The first database execution had two harness failures: its selected-key allowlist
omitted the required absent first `HEAD_BEFORE` probe, and its detached view hit
the owned claim-range guard before missing native membership. The corrected
harness checks that exact guard, then uses a fresh detached view with an explicit
SQL claim-range DATA bridge to reach the unchanged missing-membership refusal.
An intervening test compilation caught a suspendable Room transaction check in
a synchronous callback; live-transaction checks now surround the helper. The
final 17-method database selection passed. Prior failures are retained; no
production fix or weakened expected result was needed for these bindings.

Independent [RSEL v2 cases](../../freezes/retail-receipt-selector-v2/cases.md) and
their fixture remain unchanged. The test resource is an identical fixture copy.
The selected-cut tests use controlled DATA, not a native membership grant. The
file-backed Room tests exercise real projection storage and unavailable detached
views; they do not install an authoritative Master or commit receipt operations.

## Remaining development and acceptance

1. Qualify genuine seed/admission, captured-writer/settlement publication,
   concurrency, revocation, original retry and native restart with the production
   business/RPC path. No whole RSEL-01–07 case is established by supporting tests.
2. The separate native-history workspace still retains at most **256 commands,
   4,096 versions and 64 MiB**. Its bounded-memory traversal must support the full
   **513 unrelated sales / 32,832 receipt EVENTs** without relaxing completeness
   or accepting a prefix. Current selection no longer has a branch-wide census
   ceiling, but this does not resolve native growth/restart in #51 or close #53.
3. The unchanged per-sale limits remain 64 events, 256 original portions,
   1–32 portions per request, 8 KiB requests and 64 KiB aggregates.
4. Required non-device production integration remains #59. Deferred installed
   platform runs remain [#63](https://github.com/ukkera/kmp-apps/issues/63), and
   owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61).
   The signed Android pair at `75308e99` predates this increment; no new APK or
   installed workflow result is claimed here. Central work remains held.
