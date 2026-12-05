# Manager recorded-component display — 30 October 2026

**Bounded #25 / LF-ORDER-02 / OWN-06 prerequisite; Feature development incomplete.**

## Integrated behavior

Shared manager review now carries every supplied original component key, kind,
optional portion/charge ID, posted amount and tax category into separate read-only
cards. Item net/tax and charge net/tax have explicit English/Arabic labels.
Amounts use the existing exact formatter, without fresh catalog reads, repricing,
derived tax or another subtraction of the advertised discount.

The component roster is separate from the general 100-record page limit; no
continuation or truncated quote is invented. The existing sales decoder's 1,024
array-entry and 65,536-byte response limits remain; this change does not enable
larger wire responses. The common page binds the component roster to its one
order summary and business revision, and the controller requires the same explicit
manager target. Accepted snapshots copy both the roster and nested display lists.
Components have no selectable business target, click action or mutation form and
remain within the existing session-bound page cleanup.

The Master remains authoritative. The separate installed manager-v1 read,
target-specific current authorization and existing client hint/lease checks are
unchanged. No RPC DTO, read key/version, database schema, operation identity or
native platform adapter changed.

## Verification

Separate source and harness reviews found no blocking defect in this bounded change.
Verification uses the containing commit's component source changes over
`0c353109bd0a7c33da6a6cf508a618c444a6615a`, JDK 21 and the ordinary POS Gradle wrapper.

- Gateway JVM, Android localTesting and Desktop compilation: **exit 0**.
  Relevant affected compilation executed; this was not APK packaging, signing,
  installation, Apple compilation or runtime acceptance.
- Independent component JVM methods: **9 PASS**. [Exact methods and partial bindings](RESULTS.csv).
  [Eight frozen cases](../../freezes/manager-order-components/README.md) preserve
  original manager-v2 and payable-summary-v3 expectations. [Technical response
  inputs](INPUTS-v1.json) were frozen before execution and do not create new business
  expectations. These checks exercise the production shared gateway with controlled
  endpoint/current-view/credential replies and rejecting journal ports.
- Unchanged regressions: **63 PASS** (25 manager gateway/controller methods and
  38 UI/runtime/session methods). [Exact methods](REGRESSIONS.csv).
- Focused command exited **0**. Fresh XML suite timestamps are
  30 October 2026 10:45:58–10:46:21 UTC. All 72 methods have zero failures,
  errors or skips. No production/test/input changes occurred during or after
  execution. Existing assertions and frozen expected values were not changed.

Compilation command, from `apps/pos`:

```sh
./gradlew :adapters:app-gateway:compileKotlinJvm \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --console=plain

./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.managerorderpresentation.*' \
  :ui:app:jvmTest --tests '*UkkeraRuntimeTest' --tests '*TrainingAndLocaleTest' \
  --tests '*FoodSourceContinuityControllerTest' \
  --tests 'com.ukkera.pos.app.independent.sessionpresentationv1.*' \
  --tests 'com.ukkera.pos.app.independent.sessionnoaccessv1.*' \
  --tests 'com.ukkera.pos.app.independent.routerestorationv1.*' --console=plain
```

## Remaining assertions and scope

This displays supplied posted allocations, not complete original quote data.
Recorded names/human size-color descriptions, unit prices, merchandise-net discount
allocations and unsupplied original tax policy/rate details remain incomplete.
An empty supplied component roster explicitly does not prove zero net/tax or a
complete quote. Creator, prior collectors/cash custody and unresolved-payment facts
remain unsupplied; component values do not establish transfer eligibility.

Nonzero charge economics, optional-field matrix and exact capacity boundaries
remain unbound in the independent supplement. Full original quote, retained
original-operation isolation, genuine Master/current-policy/native persistence/
admitted RPC/restart, installed scrolling/RTL and Apple behavior remain unverified.
All **eight whole component cases, 24 whole presentation cases and six genuine
integration obligations remain NOT_RUN**; narrow methods cannot close them.
The supplement [retains those integration obligations in three groups](CASES.csv),
not three additional passing obligations. Whole-case status remains unchanged.
Permission/reason-bearing audited manager reassignment and full retail workflows
remain required. No Feature closure, owner-ready prototype, owner acceptance or
production readiness; manual acceptance remains #61 and central work stays held.
