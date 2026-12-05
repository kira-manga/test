# Shared FOOD pre-save price preview

30 October 2026. **Integrated source and bounded automated checks passed; complete local integration remains unverified.**
Scope: #25/#28/#40/#50/#51; independent production integration remains #42/#59.
Local development and owner acceptance are incomplete; central work remains held.

## Integrated behavior

The common FOOD Create/Add editor has an explicit protected price-preview action.
Its exact selected identities, configured quantity, commercial serving count and
line notes use the same canonical parser and Create/Add codec as saving. Preview
allocates no operation identity, writes no client intent and performs no mutation.
The registered Master read uses the same installed stock repository/transaction
loan, checks current ORDER_CREATE/ORDER_EDIT plus CATALOG_READ and quotes only
following authorization at the observed time. Add derives activity/channel from
the actual current owned order and checks its storage revision, closure, handoff,
collection, unused new identities and capacity. Existing sent portions do not
prevent adding a separate new unsent batch.

Current recipe/catalog preparation and the existing pricing engine supply the
whole-commercial-quantity tier selection, selected unit price, inclusion and exact
posted line/batch net, tax and payable. No client-side multiplication, new tax
profile, price lock, saving, reservation, stock issue or payment is introduced.
Unallocated fixed-charge components refuse rather than receiving an invented
commercial-line allocation. The existing source does not supply charge/discount
requests; broader pricing-source evolution is not established by this increment.

The gateway checks the exact normalized request digest, original line/portion IDs
and quantities; it snapshots caller input and refuses structural drift. Shared
presentation accepts only the corresponding live input and clears price state on
edits, refresh, denial, attachment retirement and lifecycle interruption. An
observed nonACTIVE→ACTIVE cycle cannot revive the previous pending reply. Arabic
and English presentation shows quantity, selected unit price, inclusion, net, tax
and payable, explicitly identifying Add preview as the new selection rather than
the whole existing check. Saving still rechecks current prices and authorization.

## Independent requirements and verification boundaries

[Immutable preview supplement v1](../../freezes/food-pre-save-preview-v1/README.md):
`dd90e2bb14571c813d2d8c974755ab7edf734c1f03fdc2652200c1d553d2fcf3`.
Original [FQ v1](../../freezes/food-serving-quantity-v1/README.md) remains unchanged.
Exact original/current unit/line/batch amounts are **11000/22000/22000 →
14000/28000/28000 minor EGP**, one commercial line of quantity two and both exact
line notes. The separate tier oracle is 10000/20000/20000. Inclusive/exclusive
illustrative fixtures require net20000/tax2800/payable22800. The declared whole-line
half-up fixture retains payable22805 but its production posting profile remains
**UNBOUND**; production rounding and the frozen expected value were not changed.

[CASE-MAP.md](CASE-MAP.md) identifies bounded assertions and omissions.
Controlled UI/session/read replies are presentation seams, not current Master,
native SQLite, admitted RPC, durable zero-business-delta cuts, genuine renewal,
installed UI or platform acceptance. Isolated codec/arithmetic checks likewise do
not establish genuine source activation or a complete application workflow.

**All eight whole preview cases/54 variants, ten original whole FQ cases/55 named
variants/eight expansions, and seven whole EFD/SFC cases remain NOT_RUN.** Missing
complete-case assertions cannot be inferred from method counts or compilation.

## Execution record

Source base: `0c94c3942e04427b37b0de80fb0c8e1106395d30`; this production increment,
independent harness and evidence are integrated in the containing commit.
Ordinary Gradle verification executed with JDK 21 and the configured Android SDK:

| Invocation | Actual result |
| --- | --- |
| UI preview/FQ/menu JVM tests plus affected Android modules, Android localTesting and Desktop compilation | Corrected invocation exit 0 in 2m49s: 29 methods (15 new preview, 14 unchanged), no failures/errors/skips; platform compilation executed. |
| Sales-store FOOD JVM tests | Exit 0 in 1m25s: 23 methods (four new preview, 19 unchanged), no failures/errors/skips. |
| Gateway FOOD JVM tests | Corrected invocation exit 0 in 50s: 32 methods (eight new preview, 24 unchanged), no failures/errors/skips. |
| Final preview-only UI/store/gateway JVM tests after exact-unit assertion strengthening | Exit 0 in 57s: the same 27 new methods passed with exact rational unit-price checks; no failures/errors/skips. |

**84 unique passing methods: 27 new bounded preview slices and 57 unchanged
regressions.** The final 27 are a rerun, not 27 additional unique methods.
[RESULTS.csv](RESULTS.csv) lists exact method outcomes. The broad invocations were:

```sh
./gradlew :ui:app:jvmTest --tests '*FoodPricePreviewFrozen*' \
  --tests '*FoodServingQuantity*' --tests '*FoodMenu*' \
  :adapters:sales-store:compileAndroidMain :adapters:catalog-store:compileAndroidMain \
  :adapters:app-gateway:compileAndroidMain :ui:app:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin \
  --offline --console=plain
./gradlew :adapters:sales-store:jvmTest --tests '*Food*' --offline --console=plain
./gradlew :adapters:app-gateway:jvmTest --tests '*Food*' --offline --console=plain
./gradlew :ui:app:jvmTest --tests '*FoodPricePreviewFrozen*' \
  :adapters:sales-store:jvmTest --tests '*FoodPricePreviewFrozen*' \
  :adapters:app-gateway:jvmTest --tests '*FoodPricePreviewFrozen*' \
  --offline --console=plain
```

Platform compilation applies to this production preview increment and its
then-current dependency/configuration inputs. No APK assembly, installation,
Apple compilation, native Master/persistence/admitted RPC or whole-workflow
execution occurred in these invocations.

An initial UI harness mapping incorrectly supplied minor-unit integers to
`UnitPrice.parse`, whose decimal is expressed in major currency units. A controlled
reply checked against the same incorrect constructor cannot verify the frozen
unit-price oracle. The initial invocation failed at UI test compilation because navigation types
were not imported; no tests or platform tasks were reached. Production UI JVM
compilation executed. The denomination correction was identified before test
execution; frozen amounts and production pricing were unchanged.

## Remaining prerequisites

The current installed company/branch FOOD activity/execution authority is still
unbound (#14/#28/#50). The [owner's kitchen-availability decision](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md)
permits authorized blocked unpaid drafts/Add without stock issue/payment, but
requires kitchen support before Send. This preview does not implement that missing
capability authority or remove existing recipe/route/station validation. Branch
restriction/draining and nonmonetary original-result disclosure after revocation
remain separate unresolved decisions.

Genuine current/original source preparation, durable native Master reads/zero
deltas, admitted RPC/current policy/revocation, restart/fault/backup, complete
stock/money/task workflows and installed/Apple behavior remain unverified. Official
P2pKit callback-provenance/closure integration remains tracked separately (#48/#49,
upstream #531). No new SDK build/fork or unchanged emulator retry was performed.
No current APK, Feature/Epic closure or owner-ready prototype is established.
Manual acceptance remains #61; central implementation and verification stay held.

The initial gateway invocation failed at test compilation after 1m56s because
a harness called a sales-store-internal serializer from another module. Only
harness serialization changed to the existing strict JSON/public DTO format;
no production visibility, security, build configuration or frozen oracle changed.
Final review also replaced rounded-only unit verification with an additional
exact rational frozen-minor/100 check. Earlier invocation outcomes remain
source-specific, not retrospectively strengthened. [Initial findings](INITIAL-FAILURES.csv)
and [review](REVIEW.md) retain the corrections.
