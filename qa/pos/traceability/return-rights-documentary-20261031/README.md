# Documentary return-rights increment — 31 October 2026

**Development incomplete; owner acceptance pending; central held.**
Source baseline: `590e71ba9345672dc3d55b3a06c815ceeb6164c4` plus the
production changes in the commit containing this record. Later revisions are not
implicitly verified.

The subsequent activation/presentation runs use unchanged production revision
`215ea666e04576af843e0cd4ce7b63e061de4d00` and the accepted harnesses in the
commit containing this update. No production file changed in this test increment.

## Implemented and reviewed boundaries

- [Publication](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md): shared typed
  company documentary rules, canonical signed content/envelope, exact original
  native publication-purpose binding and independent byte ceilings. Egypt
  ordinary/defect minima, covered-resolution bounds, narrow category exceptions
  and literal continuing-rights notices remain distinct from actual eligibility.
  Direct typed verification checks the bounded envelope before forwarding trust.
- [Activation](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md): registered
  protected activation/current/history reads, exact signed-envelope retention,
  active-pointer CAS, generation-one immutable publications, same-policy exact
  next company revision, claims, minimal result, audit and outbox. Source joins
  retain original operation/actor/time/permission revision. Historical reads do
  not require their publication to equal today's pointer.
- Native history integration adds a bounded authenticated lane for the three
  deterministic ordinary refusals, with exact captured mutations/resources and
  founding/enrolled employee authorization. Negative or unknown boolean trust
  remains non-durable `SOURCE_UNAVAILABLE`: this version cannot authentically
  retain a negative-trust producer. No fabricated signature refusal is committed.
- [Presentation](../../contracts/LOCAL-RETURN-RIGHTS-PRESENTATION.md): shared
  Catalog/Setup navigation and current/direct-history documentary pages. Current
  hints target the actual branch; historical hints target the exact publication.
  Actual protected reads use credential-lease checks and strict scope/identity
  validation. ABSENT and unavailable remain distinct. Both original languages,
  every rule and original activation attribution are retained; unrelated authoring
  cards are hidden. Missing installed support returns `NOT_IMPLEMENTED` before
  the hint refusal, following the resolved source-review finding.

Source reviews accepted these bounded changes, not native/runtime acceptance.
The storage absence argument depends on genuine complete native history admission
and continuing all-writer custody. A fixed-key reader alone is not a proof that
arbitrary hidden claims or unowned writes cannot exist.

The Master retains current protected authorization independently of client hints.
Minimal original-receipt recovery retains its existing separately authorized
ownership/delegation policy; it does not disclose signed terms or permit a new
activation. No documentary path grants sale qualification, proves customer
receipt, or changes stock, money, refund entitlement or customer balances.

## Completed verification

Normal Gradle production Android compilation **PASS**, exit 0:

```sh
./gradlew :adapters:app-gateway:compileAndroidMain --offline --console=plain
```

Affected sales-store, catalog-store and gateway Android tasks completed; their
core/database and shared UI dependencies were compatible with the earlier JVM
and Android compilation. This is compilation, not an installed-OS workflow.

Publication focused JVM suite **PASS**, exit 0:

```sh
./gradlew :adapters:catalog-store:jvmTest --tests '*returnrightspublicationv1.*' --offline --console=plain
```

**36 methods; zero failures, errors or skips.** The unchanged
[publication freeze](../../designs/return-rights-publication-v1/FREEZE.md) supplies
49 cases and 394 named variants. The run completed **314 public unit slices**:
201 RR-D, 112 RR-C and RR-N01-V01. [Methods](publication-methods.csv) and
[variant mapping](publication-variants.csv) record the exact limited result.
Raw invalid wire/UTF-8 inputs reach the real readers; out-of-Int32 wire inputs
are not credited through an unrelated helper failure. Six frozen size recipes
check the content/envelope boundaries independently. Refusal-only signature
forwarding does not establish native trust.

Retained-command codec regression **PASS**, exit 0: **28 unchanged JVM methods**,
zero failures, errors or skips. [Method results](retained-codec-methods.csv).

```sh
./gradlew :core:database:jvmTest --tests '*RetainedCommandCodecTest' --offline --console=plain
```

These are retained codec regressions, not native activation/refusal-history,
startup admission or production persistence tests.

`GENUINE_RUNTIME_OBLIGATIONS` in the mapping means that native trust/owner,
protected Master/persistence/RPC, effects, restart, recovery and platform assertions
remain unverified. The **80 remaining native variants are UNBOUND**; all eight
downstream obligations remain outstanding. No whole mixed case or original
acceptance scenario is passed by this unit result.

## Remaining verification and development

The [activation freeze](../../designs/return-rights-activation-v1/FREEZE.md)
contains 35 cases, 141 named variants and five downstream obligations. Those
141 variants are not the project's 141 original scenarios. The
[presentation freeze](../../designs/return-rights-presentation-v1/FREEZE.md)
contains 19 controlled-reply cases and six genuine runtime obligations.
Their bounded application checks now ran as described below; fixture consistency
alone is not execution. All whole cases and genuine runtime obligations remain
NOT_RUN.

### Subsequent activation and presentation checks

```sh
./gradlew :adapters:catalog-store:jvmTest --tests '*returnrightsactivationv1.*' --offline --console=plain
./gradlew :adapters:app-gateway:jvmTest --tests '*returnrightspresentationv1.*' --offline --console=plain
```

Both completed with exit 0. Activation: **5 methods / 37 L0/L1 wire and
reference slices passed**, zero failures/errors/skips. [Exact methods](activation-methods.csv)
and [all 141 variant outcomes](activation-variants.csv) distinguish these slices
from **104 wholly UNBOUND variants**, mixed runtime assertions and all five
downstream obligations. This does not exercise Master dispatch, native trust or
durable activation.

Presentation: **27 methods passed** (19 gateway + 8 controller), zero
failures/errors/skips, in the final corrected run. [Exact methods](presentation-methods.csv)
and [case/stage mapping](presentation-cases.csv) record controlled replies through
the real common gateway/controller, not a genuine authenticated Master. Inputs
cover both Catalog and Setup, current/history reads, bilingual literal notices
and rules, distinct ABSENT/unavailable output, scope/reference/strict-wire
refusals, installed-support precedence, exact targets, withdrawn/replaced leases,
cancellation, explicit departure and prior-page retirement.

The initial presentation run also passed 27 methods, but review found two
assertion gaps: cancelled Deferred.await did not establish cancellation from the
actual gateway call, and equal maximum revision literals could satisfy multiple
metadata checks without their distinct fields. The final harness observes and
rethrows cancellation directly at gateway.read for every named boundary and
requires each revision at its own labelled bilingual field. Frozen inputs and
expected outcomes were unchanged; both corrections were reviewed before the
final rerun.

The queued-reply race is delivery before gateway resumption, not a separate
parse-complete release barrier. Explicit controller.deactivate is not automatic
Compose/entry disposal or physical Back/tab/frame acceptance. SEL-01/04/05/06/11,
TARGET-05/09, successful replacement disclosure, authenticated restored routes,
rendered cards/frames, all ten genuine source-state variants and **all six
genuine runtime obligations** remain UNBOUND/NOT_RUN. Controlled mutation traps
prove no dispatch/journal write on those paths, not unchanged persisted stock,
money, signing, entitlement or delivery ledgers. No whole case or original
acceptance scenario is credited.

- Genuine native signing/activation, protected Master/SQLite admission, retained
  original-history joins, current authorization/revocation races, durable
  duplicates/lost replies/restart, fault/restore and admitted RPC remain unverified.
- Native rights-authoring and activation UI are not connected by this read-only
  presentation. Protected actual product classification, customer-received
  quantity/time/timezone, sale-policy binding and transaction-backed positive
  qualification still require implementation/integration. The default unavailable
  qualification source remains unchanged.
- JVM current-schema operational/native custody remains a prerequisite under
  #56/#39. Direct SQL seeding, accepting callbacks or detached point stores cannot
  replace it. Android runtime evidence remains separate in the
  [runtime record](../android-api31-native-runtime-20261031/README.md).
- Official P2pKit [#531](https://github.com/p2pKit/P2pKit/issues/531) remains open
  at the source check. It is an upstream suitability dependency, not a reproduced
  exploit. No maintained POS library fork or authority bypass is introduced.

No APK assembly, installation, native business invocation or owner-ready build
was obtained in this increment. Owner/platform acceptance remains #61; central
implementation and verification remain held.

Tracking: #53 → #27 → #5; policy activation #35 → #8; shared UI #40 → #9;
native history #51 → #12 → #3; independent automation #59/#42 → #10.
