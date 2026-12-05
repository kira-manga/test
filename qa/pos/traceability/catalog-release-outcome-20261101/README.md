# Catalog release: retained store outcome correction

Owners: [#17](https://github.com/ukkera/kmp-apps/issues/17),
[#51](https://github.com/ukkera/kmp-apps/issues/51),
[#52](https://github.com/ukkera/kmp-apps/issues/52).
Source: the commit containing this record, after `70e2f9d`.

`requireCatalogReleaseProducer` required both `evidence.committed` and
`evidence.code == "catalog.release.activated"`. This could never succeed:
`RetainedCommandEvidence.committed` means `code == "committed"`, which is the
outcome persisted by `AtomicMasterStore` for Apply. The catalog-domain label is
inside the result payload, not that store outcome field.

Removed only the contradictory domain-code conjunct. The committed outcome,
exact activation command, employee-command provenance, canonical input/digest,
publication authenticity, entire expected domain result, both ordered writes
and all ordered claims remain required. Current and historical readers continue
to require their separate native/source joins. No schema, persisted outcome,
result bytes, command identity or digest format changed.

Separate bounded source review accepted the correction and found no introduced
security/correctness defect within this scope.

**Verification:** 21 existing frozen catalog content/proposal methods passed,
zero failures/errors/skips. Affected catalog-store JVM and Android compilation
passed. From `apps/pos`, using JDK 21:

```sh
./gradlew :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.catalogreleasesourcev1.*' \
  :adapters:catalog-store:compileAndroidMain
```

These tests exercise supplied content/proposals, not genuine positive native
activation, retained-reader acceptance or restart. The literal contradiction is
resolved by the inspected code/outcome contract; no positive native workflow
result is claimed. Whole CSR cases remain NOT_RUN/UNBOUND. Required production
integration stays #59; installed/device runs stay #63. Broader catalog/serial/
purchasing scope remains unfinished. Central implementation and verification
remain held; no owner-ready APK or Feature closure.
