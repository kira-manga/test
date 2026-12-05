# Original approval-history integration — 1 November 2026

Scope: [#13](https://github.com/ukkera/kmp-apps/issues/13),
[#51](https://github.com/ukkera/kmp-apps/issues/51),
[#52](https://github.com/ukkera/kmp-apps/issues/52),
[#21](https://github.com/ukkera/kmp-apps/issues/21) and
[#59](https://github.com/ukkera/kmp-apps/issues/59).
Baseline: `305de58`. The commit containing this record includes the tested changes.

## Production changes and review

- Actual private approval authentication/MATCH now retains a separate canonical
  issuance profile, exact original requester/approver dependencies and protected
  approval/audit images. No approver interactive session or secret is retained.
- Actual approved command preparation/consumption retains the original issuance,
  unchanged command bytes, prepared/consumed observation and exact protected image
  census. Approval consumption and business writes remain in the same transaction.
- Shared original recovery joins native-seeded chronological actors, exact
  issuance/use, native final samples and complete protected lineage/current/relation
  images before the registered business producer can observe approval provenance.
- The scanner counts nested MATCH once and whole command mutations once. Native
  request uniqueness uses authenticated administration/issuance/operation lanes:
  approval and operation IDs may legitimately have the same UUID. Exact child
  uniqueness and exhaustive retained-witness coverage remain mandatory.
- Approved arrival Record/Qualify/Reject/Dispatch bind the actual original approver
  and policy to documentary use and recovery. Terminal business Reject has the
  exact five nonbusiness mutations and no consumption/domain effects. Older direct
  and legacy guards are not widened.
- Native pre-submission capacity reserves both final samples for an approved Apply
  when required; the final protected observation cannot precede actual preparation
  or consumption. Original expiry is never extended.

Bounded production and test-wiring source review found no remaining concrete
blocker. This is not an executed native, commit/CAS, race or restart result.

## Automated verification

**198 focused JVM methods passed; zero failures, errors or skips.**

| Module | New bounded methods | Selected regressions | Total |
|---|---:|---:|---:|
| security | 12 final-declaration/binding methods | 37 approval, authorization and provenance | 49 |
| database | 30 retained use/canonical-frame methods | 54 retained-command and access codecs | 84 |
| catalog-store | 24 route/prospective-documentary methods | 9 direct document slices | 33 |
| inventory-store | 0 | 32 direct physical/contract slices | 32 |

Tasks/selectors from the POS Gradle root with JDK 21:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.ApprovalFinalBindingTest' \
  --tests 'com.ukkera.pos.security.ApprovalTest' \
  --tests 'com.ukkera.pos.security.AuthorizationTest' \
  --tests 'com.ukkera.pos.security.independent.approvalprovenancev1.*' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.ApprovalHistoryUseBindingSlicesTest' \
  --tests 'com.ukkera.pos.database.ApprovalHistoryCanonicalFrameSlicesTest' \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.LocalAccessIssuanceCodecTest' \
  --tests 'com.ukkera.pos.database.LocalAccessBearerSyntaxTest' \
  :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.arrivalapproval.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.unpricedarrivaldirectv2.*' \
  :adapters:inventory-store:jvmTest \
  --tests 'com.ukkera.pos.inventory.store.independent.unpricedarrivaldirectv2.*'
```

The invocation completed successfully in 4m03s. Frozen inputs, assertions and
expected outcomes were not changed. No failed invocation or retry occurred in
this JVM batch. Earlier evidence applies only to its original revisions.

Affected Android production compilation **passed**, including the changed security,
database, inventory/catalog adapters and actual gateway/UI/application composition:

```text
:adapters:app-gateway:compileAndroidMain
:ui:app:compileAndroidMain
:apps:android:compileLocalTestingKotlin
```

This invocation completed successfully in 4m51s. No application installation,
startup, enrollment, company founding or business runtime pass is claimed.

## Boundaries and remaining development

The new tests exercise inert declarations, canonical retained-data codecs, route
comparisons and prospective documentary content. They do not issue or consume a
real approval, capture native authority, execute a business commit, or prove a
negative native mutation census. A Reject carrier cannot prove an unseen tail was
unused; original unknown outcomes remain unresolved.

- All eight complete [OH cases](../../designs/action-approval-original-history/cases.md)
  remain **NOT_RUN**, with genuine native/API bindings **UNBOUND**. Their successful
  business vectors are manual discount/refund, not arrival substitutes.
- All seven complete [AAW cases](../../designs/arrival-approval-workflow/cases.md)
  remain **NOT_RUN / UNBOUND**. They separately freeze Separate and NamedSelf
  Record/Qualify/Reject/Dispatch, refused bindings/current authority, revoke orders,
  atomic retries/restart, unavailable originals and in-flow own authentication.
- Normal shared arrival forms/mapping still require Direct. A real in-flow
  approval ceremony, durable attachment and recovery UI remain unfinished.
- Genuine serial-registration originals and required positive non-device
  production integration remain unfinished (#52/#59). Native Desktop/Apple
  composition remains #56/#57. The Android company-founding crash and durable
  outcome remain unresolved implementation/integration work.
- Official [P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) blocks dependent
  protected remote RPC only. No POS-maintained library fork is introduced.
- Actual emulator/simulator/device execution is tracked separately in #63; owner
  acceptance is #61. No Feature closure, owner-ready APK, production readiness or
  whole-local completion is established. Central implementation and verification
  remain held.
