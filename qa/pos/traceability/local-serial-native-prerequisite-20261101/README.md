# Original local serial-registration prerequisite

Owner: [#17](https://github.com/ukkera/kmp-apps/issues/17); connected receiving
work: [#52](https://github.com/ukkera/kmp-apps/issues/52).
Source: the commit containing this record, after `81097ac`.

## Implemented and source-reviewed

- A separately published sole exact-code namespace for the genuinely original,
  newly locally founded company. Matching company/allocation labels alone do not
  grant serial authority. Imported/central sources are not admitted by this path.
- Permanent serial/code/SKU reservations across every retained publication phase,
  preserving case and leading zeros. Successors require the exact completed latest
  predecessor, immutable identity, next revision and a fresh publication.
- Mandatory authenticated native company custody: **INTENT → exact companion
  cut → SETTLED**. Missing, older or changed companion content cannot release the
  namespace or its reservations. Lookup-only recovery cannot sign or replay content.
- Recovery control from the actual claimed native history owner before Room/trust
  startup, with no accepting unsupported-platform fallback.
- The absent-marker company-state encoder remains the existing legacy encoder.
  This is source-level preservation, not a verified historical byte fixture.

Source review found and corrected a pre-claim startup regression: existing Android
startup reads publications before claiming history custody. Those reads now reuse
the same owned read-only anchor later transferred by the once-only claim. The
original first-companion initialization and authority gates remain unchanged.
The correction was separately source-reviewed; native startup was not executed.

## Automated checks

**35 JVM methods passed**, with zero failures, errors or skips: 11 content/input,
13 reservation and 11 custody-representation methods. They call the actual
production codecs and pure comparison/transition functions with inert records,
not genuine native originals or accepting Master fixtures.

Affected Android production compilation passed, including security, database,
gateway, UI and the actual local-testing application. An initial queue stopped at
Gradle garbage-collector thrashing; its focused continuation succeeded without
changing application behavior. Compilation is not an installed runtime result.

From `apps/pos`, with JDK 21:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.localserialregistration.*'
./gradlew :core:security:compileAndroidMain \
  :adapters:app-gateway:compileAndroidMain :ui:app:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin
```

The JVM run also passed 12 approval-final-binding regressions, counted separately
in the [approval checkpoint](../approval-safe-replacement-20261101/README.md).
Source review of test wiring identified unsupported completed-registration variant
citations; only comments/mappings were corrected. Frozen inputs, expected outcomes
and executed assertions remain unchanged. The test mapping distinguishes
supplemental assertions from genuine native/production acceptance:
[mapping](../../../../apps/pos/core/security/src/commonTest/kotlin/com/ukkera/pos/security/independent/localserialregistration/README.md).

## Remaining development and verification

- Master activation, protected history/current qualification, stock/arrival/client
  integration and UI remain unfinished; this is not a usable serial workflow.
- Actual qualified Master time must apply the half-open interval
  `validFrom <= now && (validUntil == null || now < validUntil)`; constructors only
  preserve valid interval content. They do not establish current eligibility.
- Other native platform producers and genuine non-device production integration
  remain unfinished under [#56](https://github.com/ukkera/kmp-apps/issues/56),
  [#57](https://github.com/ukkera/kmp-apps/issues/57) and
  [#59](https://github.com/ukkera/kmp-apps/issues/59).
- Coherent replay of all authenticated native storage is not independently fenced.
  Companion-cut continuity must not be advertised as whole-storage antirollback.
- All **21 whole cases /164 complete variants** in the unchanged
  [frozen specification](../../designs/local-serial-registration/README.md) remain
  **NOT_RUN/UNBOUND**. Native originals, physical fault/recovery, genuine stock and
  business-effect assertions and legacy company-state golden compatibility are
  not established by representation checks.

Deferred runtime/device checks: [#63](https://github.com/ukkera/kmp-apps/issues/63).
Owner acceptance: [#61](https://github.com/ukkera/kmp-apps/issues/61).
No Feature closure, owner-ready APK or full local completion is claimed.
Central implementation and verification remain held.
