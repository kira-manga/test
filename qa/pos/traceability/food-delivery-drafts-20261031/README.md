# Shared FOOD delivery Draft/Add

Scope: #31/#28/#51, parent #6. Automated verification: #42/#59; owner/device
acceptance is separate in #61. Central implementation and verification remain held.

## Bounded application behavior

Current form2 explicitly distinguishes DELIVERY from TAKEAWAY/DINE_IN. DELIVERY
requires literal recipient/contact/address; the shared editor and Master contract
independently validate nonblank Unicode, ASCII-control exclusion and 160/160/600
UTF-16-unit limits. Contact need not be a telephone number. A missing reference
uses the already allocated order UUID as a neutral label, never customer data.
Old quoted Create is not a delivery-entry bypass.

Typed details are stored with the owned order and copied unchanged by Draft/Add
and literal-original reconstruction. New nullable fields are omitted on existing
non-delivery representations; legacy FOOD read/result fields stay unchanged.
Current delivery details require the exact order/storage-revision observation
from the protected own-check cut. Missing, malformed or mismatched observations
are unavailable, with no failed-advertised-read fallback.

Intake appears in the private Check and explicit owner-private saved-request
review, not service labels, station/list/incoming-handoff projections or generic
pending cards. Pending cards retain identity/status and recovery/review controls;
the immutable summary, canonical request and original identity are not erased.
Existing private-page/session/attachment retirement applies.

Authorized unpaid drafts and quoted Add remain distinct from preparation,
collection and dispatch. Fresh DELIVERY operations stay unavailable independently
of kitchen status until actual delivery prerequisites exist. The optional current
owner read narrows fresh financial-page operations only; it must not replace the
financial body or deny original recovery/finalization/resolution. Recorded money
and unresolved physical facts remain separate; no automatic refund, release,
rekey, second stock issue or fictional rollback is introduced.

English/Arabic notices explain that item quotations do not establish delivery
charges/tax, final payable, fulfillment eligibility or payment.

## Independent expectations

[Versioned freeze](../../freezes/food-delivery-drafts-v1/FREEZE.md),
[cases](../../freezes/food-delivery-drafts-v1/cases.md) and
[synthetic fixtures](../../freezes/food-delivery-drafts-v1/fixtures.json) preserve
inputs and expected outcomes. Nine bounded specification IDs are accepted; gaps
in production bindings and all remaining obligations remain explicit.

**All 23 whole FDP-D cases and ten operational FDP-R families remain NOT_RUN**
([whole-case register](case-status.csv)). Codec/client/UI supporting slices cannot
qualify real Master transactions, durable production history, admitted RPC,
physical effects, retry/restart/fault/backup or installed-platform acceptance.

## Verification

Source and frozen-harness reviews preceded execution. **36 new independently
specified bounded JVM methods and 199 selected existing regressions passed** on
compatible source: gateway 106, sales-store 48, catalog-store 8 and UI app 73.
There are zero final failures/errors/skips. [Slice identities and frozen-case
bindings](slice-method-results.csv) and [regression identities](regression-method-results.csv)
record actual results, not estimated coverage or whole-case completion.

Source base: `d7303c069fcbc52412672e51d3d3f07b81923b6a`; this record's commit
integrates the reviewed production/test changes. JDK 21; ordinary offline Gradle.

```sh
./gradlew --no-daemon --max-workers=1 --continue \
 :adapters:app-gateway:jvmTest --tests '*Food*' \
 :adapters:sales-store:jvmTest --tests '*Food*' \
 :adapters:catalog-store:jvmTest --tests '*Food*' \
 :ui:app:jvmTest --tests '*Food*' --tests '*TrainingAndLocale*' \
 :adapters:app-gateway:compileAndroidMain \
 :apps:android:compileLocalTestingKotlin \
 :apps:desktop:compileKotlin --offline --console=plain
```

This coordinated run ended **exit 1 / BUILD FAILED in 3m38s**: 234 methods
passed and one new gateway method failed at invalid-Unicode intent construction.
All requested Android gateway/application and Desktop compilation tasks executed
successfully despite that test failure. The failing input was rejected before
staging, outside the harness's rejection assertion; it did not escape validation.

After separately reviewed correction of that assertion boundary only:

```sh
./gradlew --no-daemon --max-workers=1 :adapters:app-gateway:jvmTest \
 --tests '*FoodDeliveryDraftsFrozen*' --offline --console=plain
```

**Exit 0 / BUILD SUCCESSFUL in 43s; all 11 gateway DELIVERY methods passed.**
Production source/configuration/dependencies were unchanged between these runs.
The other 25 DELIVERY methods and 199 regressions retain their compatible first-run
results; the CSVs count unique methods, not repeated executions.

The corrected D03 loop retains all 34 inputs: 28 gateway-bound attempts and six
exact malformed-surrogate constructor refusals, with zero journal/read/dispatch.
It does not claim a gateway reply for an unconstructible intent. Store raw-JSON
and common-controller counterparts remain separate boundaries. Both initial
failures are preserved, not relabelled ([review](REVIEW.md)).

These are codec, controlled-input and common controller/presentation checks,
**not production persistence/RPC or installed-platform acceptance**. No APK was
assembled or installed; Apple compilation/execution remains unverified.

## Remaining required scope

Actual dispatch/assignment, courier custody, fees/tax, COD/change/remittance,
failed delivery/refund decisions and complete fulfillment remain unfinished.
Genuine persistence/admitted-RPC/native qualification is still required. Existing
original policies on disable/draining and revoked nonmonetary-original disclosure
remain unresolved; an unpaid draft does not invent those decisions. Positive
kitchen support alone must not enable delivery. No current owner-ready build or
whole #31/#6 development completion is established.
