# Shared empty restaurant/café check

30 October 2026. **Bounded implementation; focused verification passed.** Owning work:
[#25](https://github.com/ukkera/kmp-apps/issues/25), with #28/#40/#50/#51;
automated quality #42/#59. Development and owner acceptance are incomplete;
central implementation and verification remain held.

## Implemented source boundary

The common application offers an explicitly confirmed empty food check, separate
from menu selection. The normalized FOOD command writes the owner-scoped ORDER
and owner index using the actual original actor, with zero portions/quotes and
no stock/kitchen/collection/payment/drawer business action. It preserves the
existing command identity, current Master permission boundary and original
operation recovery. A dedicated ORDER schema admits empty drafts; the legacy
and normal quoted schemas remain strict. Label edits retain that schema, and
first Add uses the actual predecessor and genuine recipe/quote sources.

The common UI preserves exact service labels, uses the actual returned/read
order identity/revision, and suppresses empty handoff/send/collection actions.
An empty check displays no captured quotation. Opening/refreshing is not a
business submission; staged original requests are not reconstructed as new work.

This explicitly saved empty-check journey is a chosen permissible refinement,
not a claim that every original menu journey must first commit an empty check.
The separate frozen SFC order remains at its own supplied revision 7.

Separate focused source and harness review completed. Misleading historical
quotation text for the empty state was corrected and reread. No further concrete
schema/UI/gateway/store defect was identified in the scoped paths. This is not
runtime acceptance.

**Important authority gap:** current ORDER_CREATE grants and owner work-admission
are observed, but no authoritative current company activity/execution-capability
source was established for empty creation. Installed-command presence is not
credited as that proof. #14/#28 capability integration remains unverified; first
Add's genuine recipe sources do not retrospectively prove creation capability.
No accepting configuration/history default was introduced.

## Independent expectations and actual bounds

[Immutable EFD v1](../../freezes/food-empty-check-v1/README.md), freeze identifier
`7a4fd9a6fc6796cbde5993ece80984c00aa5220cc8b3cd43cb0c4d2edab60909`.
Six specification members were checked unchanged before execution.

The new harness contains ten intrinsic contract/storage methods and six each
controlled gateway and UI-controller methods. They exercise production codecs,
structural validators and application controllers through explicit unit seams.
Literal envelopes, scripted current/reply values and volatile journals are not
current Master, SQLite, admitted RPC, installed UI or process-restart evidence.

All seven **whole EFD cases remain NOT_RUN**, as do all seven whole SFC cases.
EFD-07's quantity 2, one commercial line, exact item and line-seat notes and
22000/28000 minor EGP are unchanged and remain unbound. No quantity-one or two
commercial-line substitute was used. Durable creation/readback, complete
independent stock/money/effect census, current revocation/privacy, concurrent
commit/replay/mismatch, lost replies/restart/backup and native/platform variants
remain unverified.

## Verification

Source base: `ff7f537e919bf4e181e77afb16e9f9683efbdc9e`; the reviewed production,
harness and evidence changes are committed together with this record. JDK 21,
JVM host tests, and Android/Desktop compilation were used. No library fork or
special SDK build was required.

| Executed JVM test module | New bounded EFD methods | Unchanged focused regressions | Total | Failures / errors / skips |
|---|---:|---:|---:|---|
| `adapters/sales-store` | 10 | 56 | 66 | 0 / 0 / 0 |
| `ui/app` | 6 | 9 | 15 | 0 / 0 / 0 |
| `adapters/app-gateway` | 6 | 5 | 11 | 0 / 0 / 0 |
| **Total** | **22** | **70** | **92** | **0 / 0 / 0** |

[RESULTS.csv](RESULTS.csv) lists the exact executed methods, classifications and
actual outcomes from JUnit XML. These are bounded assertion slices, not 92 whole
business acceptance cases. New harnesses:

- `EmptyFoodDraftFrozenContractSlicesTest` and `EmptyFoodDraftFrozenStorageSlicesTest`
  in sales-store common tests.
- `FoodEmptyCheckFrozenControllerSlicesTest` in UI common tests.
- `FoodEmptyCheckFrozenGatewaySlicesTest` in gateway common tests.

Executed task scopes from the POS Gradle root were focused
`:adapters:sales-store:jvmTest`, `:ui:app:jvmTest` and
`:adapters:app-gateway:jvmTest`, followed by affected
`:adapters:sales-store:compileAndroidMain`, `:ui:app:compileAndroidMain`,
`:adapters:app-gateway:compileAndroidMain`,
`:apps:android:compileLocalTestingKotlin` and `:apps:desktop:compileKotlin`.
Catalog Android compilation also executed as a dependency. The method list is
the authoritative test selection; no full module-suite result is claimed.

The initial invocation exited **1** after **3m10s**, at gateway test compilation:
two synthetic `MonotonicMoment` constructor calls lacked the boot identifier.
Store/UI assertions had passed; no assertion failed. A wiring-only correction
added the same synthetic boot ID to both calls, retaining elapsed values
**1000/2000** and every frozen expectation. The targeted gateway/remaining
compilation retry exited **0** after **2m46s**. Unchanged successful store/UI tests
were not unnecessarily rerun. The initial compilation failure is retained in the
normal build history, not relabelled as a successful invocation.

Historical signed Android artifacts represent their earlier source, not this
increment. **No APK was assembled for this increment.** No native, SQLite,
admitted RPC, installed-app, process/fault/restart, backup or Apple acceptance
executed. All seven whole EFD and seven whole SFC cases remain NOT_RUN. Required
production integration, configured-capability authority and quantity-two work
remain open; no Feature/Epic closure or owner-ready prototype is established.
