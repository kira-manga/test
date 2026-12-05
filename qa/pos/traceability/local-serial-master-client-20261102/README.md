# Local serial Master/client checkpoint — 2 November 2026

Serial scope: [#17](https://github.com/ukkera/kmp-apps/issues/17); receiving
integration: [#52](https://github.com/ukkera/kmp-apps/issues/52); genuine production
fixtures: [#59](https://github.com/ukkera/kmp-apps/issues/59).
Contract: unchanged [local-serial-registration-v1](../../designs/local-serial-registration/README.md).
Source reference: the containing commit. Evidence preserves initial source-specific
outcomes and a focused final retry; it is not all-module certification of that
commit, full serial implementation or production acceptance.

## Recorded execution, not one fresh all-module run

The initial selected JVM execution produced **162 checks: 161 PASS, one UI FAIL**.
The failure was
`lsr11And17_currentDeniedPendingReadHidesPrivateDraftButKeepsOriginalOperationIdentity`:
computed `formFrozen` rejected the protected pending refresh needed for known-denial
cleanup while preserving a saved operation. That source guard was corrected without
changing the test expectation.

The final retry ran **41 UI checks and two database read-refusal checks**, all PASS,
with no failures, errors or skips. The UI checks repeat the initial UI selection;
the two database checks add distinct coverage. Gateway, catalog-store, security
and the earlier database selections were not rerun in that retry.

The resulting cumulative record is **164 distinct selected JVM checks with passing
observations**, including four parameterized missing-membership invocations. It is
not evidence that all 164 ran together or against one final source state, and the
initial failure remains part of the record.

| Module / selected scope | Distinct checks | Passing observation |
| --- | --- | --- |
| App gateway: new serial gateway / client codec slices | 19 + 8 = 27 | Initial selection |
| UI: new serial editor / controller slices | 12 + 7 = 19 | Final UI retry |
| UI: arrival approval / approval-safe replacement / no-access regressions | 8 + 9 + 5 = 22 | Final UI retry |
| Catalog store: new serial Master slices / catalog-release-source regressions | 6 + 21 = 27 | Initial selection |
| Security: serial content / reservation / custody representation | 11 + 13 + 11 = 35 | Initial selection |
| Database: retained-command codec / parameterized missing membership | 28 + 4 = 32 | Initial selection |
| Database: current action denial before projection / typed invalid-selection rollback | 2 | Final retry |
| **Total** | **164** | **Cumulative bounded observations only** |

The two counted database methods are
`currentActionDenialPrecedesProjectionSelectionChecks` and
`typedInvalidSelectionRollsBackAndLeavesSameStoreUsable`. No broader read-refusal
class execution is inferred. Those checks use real SQLite with synthetic trusted
identity/authority; they do not qualify native custody or production setup.

Module mappings:
[gateway](../../../../apps/pos/adapters/app-gateway/src/commonTest/kotlin/com/ukkera/pos/app/gateway/independent/localserialregistration/README.md),
[UI](../../../../apps/pos/ui/app/src/commonTest/kotlin/com/ukkera/pos/app/independent/localserialregistration/README.md),
[Master](../../../../apps/pos/adapters/catalog-store/src/commonTest/kotlin/com/ukkera/pos/catalog/store/independent/localserialregistration/README.md).

## Reproduction selectors

From `apps/pos`, pass each pattern as `--tests` to the indicated Gradle JVM task.
These select the recorded bounded scope; no additional execution is claimed.

| JVM task | New serial class selectors | Other selected class/package selectors |
| --- | --- | --- |
| `:adapters:app-gateway:jvmTest` | `com.ukkera.pos.app.gateway.independent.localserialregistration.LocalSerialRegistrationFrozenGatewaySlicesTest`; `com.ukkera.pos.app.gateway.independent.localserialregistration.LocalSerialRegistrationFrozenClientCodecSlicesTest` | None |
| `:ui:app:jvmTest` | `com.ukkera.pos.app.independent.localserialregistration.LocalSerialRegistrationFrozenEditorSlicesTest`; `com.ukkera.pos.app.independent.localserialregistration.LocalSerialRegistrationFrozenControllerSlicesTest` | `com.ukkera.pos.app.independent.arrivalapprovalclient.ArrivalApprovalClientFrozenControllerSlicesTest`; `com.ukkera.pos.app.independent.approvalsafereplacement.ApprovalSafeReplacementControllerSlicesTest`; `com.ukkera.pos.app.independent.sessionnoaccessv1.SessionRuntimeFrozenNoAccessSlicesTest` |
| `:adapters:catalog-store:jvmTest` | `com.ukkera.pos.catalog.store.independent.localserialregistration.LocalSerialRegistrationFrozenMasterBoundaryTest` | `com.ukkera.pos.catalog.store.independent.catalogreleasesourcev1.*` |
| `:core:security:jvmTest` | None | `com.ukkera.pos.security.independent.localserialregistration.*` |
| `:core:database:jvmTest` | None | Initial: `com.ukkera.pos.database.RetainedCommandCodecTest`; `com.ukkera.pos.database.independent.catalogactivationmembershipv1.CatalogActivationMembershipV1UnavailableIntegrationTest` |

The final database retry selected only
`com.ukkera.pos.database.AtomicMasterReadRefusalTest.currentActionDenialPrecedesProjectionSelectionChecks`
and `com.ukkera.pos.database.AtomicMasterReadRefusalTest.typedInvalidSelectionRollsBackAndLeavesSameStoreUsable`.
Application compilation task: `:apps:android:compileLocalTestingKotlin`.

## Source review and compilation

- Shared serial command/read/history services and client/editor/controller wiring
  were reviewed as a bounded, held increment. Query invalid-selection refusal is
  released only after current protected authorization; missing/corrupt sources do
  not become accepting history defaults.
- Production and harness epoch conversion were corrected to the real
  `UtcInstant.value: kotlin.time.Instant` API. A subsequent compilation succeeded;
  affected JVM/Android production and local-testing application compilation are
  compilation evidence only, not installed-device execution.
- Unsupported quantity-to-time and unstated exact-max acceptance harness extensions
  were excluded. The Master malformed revision remains `"3.5"` together with the
  frozen malformed ID. No frozen inputs, assertions or expected outcomes changed.
- Native serial publication composition remains explicitly unavailable; the
  internal candidate is not installed. Exact native company-head authentication
  already exists; the serial workflow still lacks authenticated originating-employee
  custody/private recovery and signing independent of branch activation permission.
- Serial authority is not installed into stock/configuration/arrival consumers.
  Literal retained claims, original eligible/ineligible outcomes, native membership,
  qualified Android/retained time and exact final interval history remain required.

## Unchanged acceptance boundary

All **21 whole cases / 164 complete specification variants**, the three journeys,
genuine native originals, protected RPC/durability/races, qualified time, stock/
custody/business ZERO vectors and platform-pair execution remain **UNBOUND / NOT_RUN**.
The coincidental count of 164 JVM checks is not a mapping to 164 complete variants.
No native signing, successful serial activation, owner-ready build or Feature
closure is claimed. Central implementation and verification remain held.
Deferred device execution: [#63](https://github.com/ukkera/kmp-apps/issues/63).
Owner acceptance: [#61](https://github.com/ukkera/kmp-apps/issues/61).
