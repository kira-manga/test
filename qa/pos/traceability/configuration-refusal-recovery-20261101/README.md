# Warehouse, tender and supplier original-refusal recovery

Scope: [#51](https://github.com/ukkera/kmp-apps/issues/51) /
[#35](https://github.com/ukkera/kmp-apps/issues/35). This change completes the
source recovery route for these three configuration subtypes; it does not
complete all installed business-command recovery or establish a native runtime pass.

## Implementation and review

The installed configuration producer now derives stale-storage, warehouse
controlled-retirement and saturated-storage capacity refusals from the exact
native original BEFORE target. It compares the complete original requirement,
canonical request/result and result hash, exact resources and absence of business
writes/claims/jobs. Separate founding/enrolled actor paths retain original
account/policy/admission proof. Core closes the five literal nonbusiness mutations
and earlier dependencies, not merely their count. Current Master access at result
release remains separate; no current grant reconstructs original authority.

Separate source review accepted the original lane and the retirement/capacity
extension. The Apply-only trace parser, existing security requirements,
persisted/request formats and SDK dependency are unchanged. Other configuration
subtypes remain unsupported rather than receiving an accepting fallback.

## Independent expectations and verification

- [Stale-original freeze](../../freezes/configuration-stale-original-clean-v1/README.md):
  22 whole groups, with 34 literal public-handler inputs.
- [Complete-refusal extension](../../freezes/configuration-refusal-complete-v1/README.md):
  12 whole groups, with 21 additional literal inputs.
- [Handler wiring and its exact limits](../../wiring/configuration-stale-original-clean-v1/README.md).

The explicit capability extension supersedes only the old CFG-022 expectation
that genuine warehouse retirement refusals are unsupported. Its historical freeze
is unchanged. All other original assertions and genuine unsupported-history holds
remain intact.

**Final focused verification passed** on the integrated warehouse/tender/supplier
refusal source: database JVM tests and affected database/catalog Android
production compilation completed successfully. JUnit XML records **55 parameter
invocations** (all frozen public-handler inputs) and **104 selected regressions**
(28 retained-command, 56 protected-security and 20 access-issuance codec tests),
with **0 failures, errors or skips**. Source and combined frozen-wiring review
accepted the change; the two resource fixtures match the unchanged freezes.

Executed from the POS Gradle root:

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.configurationstaleoriginalcleanv1.ConfigurationStaleOriginalCleanHandlerSlicesTest' \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.ProtectedLocalSecurityCodecTest' \
  --tests 'com.ukkera.pos.database.LocalAccessIssuanceCodecTest' \
  :adapters:catalog-store:compileAndroidMain --offline --console=plain
```

The earlier stale-only compilation is separate historical evidence, not the
basis of this final result. These passing tests are bounded handler/codec
behavior, not native recovery or whole-workflow integration.

## Remaining obligations

The proposal tests use the real codec/handler with controlled BEFORE data and
synthetic authorization. They cannot qualify current Master grants, native
original closure, actual SQLite commits, protected result release, RPC or restart.
All whole groups remain NOT_RUN. Required non-device integration still lacks a
qualified owned-native fixture; the legacy JVM opener refuses the current owned
history profile. No schema or custody guard is bypassed. Deferred device runs
belong in [#63](https://github.com/ukkera/kmp-apps/issues/63).

Rejected SKU/unit activation remains unfinished in #62/#35/#51: live validation
can depend on completed native publications never activated at this branch, but
their exact membership is not bound to the original command. Today's snapshot or
generation cannot prove that historical cut. A native-owned per-command membership
observation is required; old originals without it must remain held. This is missing
implementation, not deferred device testing. No complete Feature, owner-ready or
production-acceptance claim is made. Central implementation and verification stay held.
