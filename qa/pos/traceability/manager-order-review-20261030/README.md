# Protected manager retail target review — 30 October 2026

**Bounded shared prerequisite; #25 / OWN-06 development remains incomplete.**

## Implementation and review

`LocalManagerOrderReview.kt` adds a separate `sales.order.manager-review` v1 read
to the real common sales read roster/service allowlist. It reuses actual retail
order/quote/source joins and the explicit legacy/normalized discriminator.
Authorization requires ORDER_REASSIGN / PERFORM for the exact target, stored
business revision, normalized request digest and `order.manager-review` purpose.
Normal owner-private reads are unchanged. Genuine absence requires revision-zero
authorization; surviving claims/context/normalized producer links refuse an
incomplete absence. Typed result decoding binds target, singleton/empty shape and
no continuation. This is not manager mutation, FOOD review or money eligibility.

Separate source review accepted the bounded production change. Harness review
removed an unfrozen negative decoder construction and corrected the scope selector
to the exact frozen foreign target before execution; frozen expectations unchanged.

## Actual verification

Production sales-store and catalog-store JVM/Android compilation executed
successfully with the ordinary POS Gradle wrapper. The focused online run also
succeeded, using JDK 21 and Kotlin 2.4.21:

```sh
./gradlew :adapters:sales-store:jvmTest --tests '*RetailHandoffFrozenHistorySlicesTest' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.managerorderreviewv1.*' --console=plain
```

Manager results: **16 passing methods** (12 production-factory/controlled-handler
slices, four positive typed-codec slices), zero failures/errors/skips.
[Per-method results and frozen mappings](RESULTS.csv). Tested production/harness
files are those included with this record, on base `d697e6e0995024c7a5f259c517cfa17eeb029d73`;
documentation was added after execution without changing those files.
Earlier offline runs failed during dependency resolution before tests; ordinary
online retries fetched the missing plugin/test dependencies. No code/version
change or frozen-expectation relaxation was used to resolve that failure.

## Limits and remaining work

- Legacy business revision7 is handler-bound using controlled source rows and
  scripted typed proofs. Normalized revision23 is decoder-only, not a valid native
  normalized source/handler fixture. Wrong proof revision9001 is not driver generation.
- Computed serializer/digest values are harness wiring, not independent canonical
  vectors. Factory installation is not actual activated Master authorization.
- No committed before/after business zero-write cut, corrupt/incomplete native
  source, old reader access, real revocation/cancellation/restart, native storage
  or admitted RPC is qualified by these slices.
- All **29 complete independently frozen cases remain NOT_RUN**:
  [whole-case matrix](CASES.csv), [unchanged freeze](../../freezes/manager-order-review-v1/README.md),
  [public contract](../../contracts/LOCAL-MANAGER-ORDER-REVIEW-v1.md).
- Shared application presentation and the reason-bearing audited manager transition
  remain required. No APK/device/Apple execution, complete Feature closure or
  owner-ready prototype is established. Manual acceptance is separate in #61;
  central implementation and verification remain held.
