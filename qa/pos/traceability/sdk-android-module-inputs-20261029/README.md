# Original Android external-module input bindings

**29 October 2026 — source-integrated and reviewed; SDK/RPC behavior unverified.**
Owning work: [#48](https://github.com/ukkera/kmp-apps/issues/48) →
[#16](https://github.com/ukkera/kmp-apps/issues/16) →
[#3](https://github.com/ukkera/kmp-apps/issues/3).

The original provisioning Android main compiler now has a mandatory source-binding
for five external owners: coroutines core/core-jvm/BOM 1.11.0, Kotlin stdlib 2.4.20
and annotations 23.0.0. It checks all nine original locked external owners; the four
Android IO owners still lack complete source bindings. The existing 24-owner core
matcher is byte-identical. This inventory is not a completion percentage.

The new group joins the same original caller/declaration and resolution occurrence,
unchanged NONPROJECT artifact view, complete selected variants/edges, and actual
compiler/project/boot composition at all four snapshots. Eight complete original
GMM/POM descriptors and three JARs retain fixed byte/checksum authority. Both
accepting observer boundaries reach the mandatory group after existing gates;
unsupported inputs or required failures cannot be discarded.

Separate source review found and corrected two pre-integration defects: an undefined
descriptor inventory, and missing changing-module declaration proof. The corrected
collector requires the exact two-GMM inventory before matching and literal-false
`changing` in every snapshot; the observer captures the original public getter.
No blocking source finding remained. Duplicated stateless matching helpers are a
nonblocking consolidation follow-up requiring genuine caller fixtures, not a reason
to rewrite the already reviewed core gate without behavioral coverage.

## Actual checks

- Exact-source Python AST parsing passed. Static symbol analysis found no unresolved
  global source references; the collector was not imported or executed.
- Groovy 4.0.32 parse/conversion passed.
- Standalone Groovy CLASS_GENERATION passed with the original Gradle 9.7.0 classpath
  and Java 17: 234 classes generated in memory. The observer was not instantiated
  or evaluated, and no Gradle/SDK producer ran. Annotation/global-transform and
  dependency-acquisition boundaries were checked before compilation.
- Source and compiler hashes remained unchanged. [Exact sources/results](EVIDENCE.json).

Dynamic source compilation does **not** prove public-getter, matcher, callback,
process-finalization or SDK behavior. Genuine original positive/negative fixtures,
PUB-ORIG-01–04 and remaining consumer/project/local/native roles remain incomplete.
No new unit/integration pass, accepted SDK receipt, Feature completion or owner-ready
build is established. [Original fixture candidate](../../designs/sdk-original-inputs-v1/README.md)
remains UNFROZEN / NOT_RUN. No frozen expectations were changed or consumed SDK
operation replayed; central implementation and verification remain held.

[Preceding Android project source/results](../sdk-android-project-input-20261029/README.md)
and all earlier source-specific failures remain separate history.
