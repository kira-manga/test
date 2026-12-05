# Company activity publication prerequisite

30 October 2026 — integrated source and bounded verification for #14/#28/#51.
**Local development remains incomplete; no owner-ready prototype is established.**

## Implemented and reviewed

The additive shared company activity model and canonical/signed codec bind exact
company, publication/profile identity, revision and explicit activities, including
empty. A distinct signing domain reuses the original native company business
publication lifecycle and signature verifier. Caller-owned collections and returned
collections cannot change constructed content, equality/hash or canonical bytes.
Typed proposal/review/completed-output decoding does not supply branch authority.

The initial mutable-set aliasing finding was corrected and separately rereviewed.
[Source and harness review](REVIEW.md) preserves the scope and runtime limits.
No new root/provider, accepting signature source, SDK fork, migration, order,
reservation, stock issue or payment is introduced.

## Independent cases and actual execution

Frozen design: [company-activity-publication-v1](../../freezes/company-activity-publication-v1/README.md),
identifier `4445f94aa6abbeeab1f5461726de87aa4f6b10e2fc94ad8d1cebff2d1f69f041`.
The freeze and public contract remained unchanged. [CASE-MAP.md](CASE-MAP.md)
separates bound observations from missing whole-case/native assertions.

**162 unique JVM methods passed: 14 new bounded CAP methods, six unchanged
catalog FOOD quantity regressions and 142 unchanged security regressions.**
Zero failures, errors or skipped test methods. [RESULTS.csv](RESULTS.csv) names
each actual method. The new slices enumerate 16 literal activity sets and 65
insertion orders, five literal syntax envelopes, malformed input/UTF-8/size
refusals, descriptive proposal binding and collection stability.

| Ordinary Gradle invocation | Actual result |
| --- | --- |
| Affected security/catalog-store Android compilation | Exit 0, 3m7s; both compilation tasks executed. |
| Catalog CAP/quantity JVM tests and security JVM tests | Exit 0, 2m40s; both test tasks executed, 20 catalog + 142 security methods. |

Commands from the POS Gradle root, with JDK 21, Gradle wrapper 9.7.0 and configured
Android SDK; synthetic test inputs, offline dependency resolution:

```sh
./gradlew :core:security:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain --offline --console=plain
./gradlew :adapters:catalog-store:jvmTest \
  --tests '*CompanyActivityPublicationFrozenSlicesTest' \
  --tests '*FoodServingQuantityFrozenCatalogSlicesTest' \
  :core:security:jvmTest --offline --console=plain
```

Source base: `d68028d050cc892dddb99190e7d391f917e9e494`. The publication source,
frozen harness and this result record are in the containing commit. No publication
source/test correction was required by these invocations. Existing warnings were
not converted into test failures or treated as behavioral verification.
Two current preview CSV files were normalized to LF; field-by-field comparison
confirmed their evidence and outcomes unchanged.

## Not established by these results

All **27 whole CAP cases remain NOT_RUN/unqualified**. The bounded proposal is
not a real original-owner review. The refusal-only verifier demonstrates exact
forwarding/negative propagation, not Ed25519 authenticity. Invalid padded records
prove refusal only; pre-parser guard ordering is unbound. Genuine legacy signed
vectors and original review/output content/signing-key mismatch tests are missing.

Native prepare/review/separate head authentication/sign/retain/recover, actual
Master/SQLite/admitted RPC, complete source/effect census, restart, faults, backup,
installed UI, Apple and real-device workflows were not executed. No APK was
assembled or installed by these checks. Older installed/build outcomes do not
verify this source.

Initial protected atomic branch activation, current AND literal-original activity
source joins, durable blocked-unpaid FOOD lineage, Send/collection/payment/legacy
perimeter and connected presentation remain required. In particular collection
can reserve unsent ingredients: a Send-only or UI-only guard is insufficient.
The owner's allowed blocked Draft/Add behavior is not yet supplied by this codec.
Branch-disable/draining and broader revoked-original-result disclosure remain
unresolved; no grandfathering or automatic financial transition is introduced.

Official P2pKit callback provenance/closure integration remains dependent on
[upstream #531](https://github.com/p2pKit/P2pKit/issues/531). No library fork or
security bypass is used. Missing native runtime evidence is not a passing result.
No Feature/implementation Issue closes from these bounded checks. Owner acceptance
is tracked separately in #61; central implementation and verification remain held.
