# Shared catalog authoring and successor history — 1 November 2026

Scope: [#17](https://github.com/ukkera/kmp-apps/issues/17)/[#62](https://github.com/ukkera/kmp-apps/issues/62),
with original-history integration in [#35](https://github.com/ukkera/kmp-apps/issues/35)/[#51](https://github.com/ukkera/kmp-apps/issues/51).
Based on `193a791be87eb97ab022d7b3ae20bf57f9f2ab5e`; the commit containing
this record identifies the integrated production source and test wiring.

## Implemented and separately source-reviewed

- Shared new-stocked-SKU drafts/editor support explicit base-unit definitions and
  an optional same-dimension source/pack conversion. Domain values are reused;
  identities, literal codes, dimensions, precision and reduced rational rates
  remain exact. New conversions start at revision 0. This is not a successor
  editor, pack checkout, import or evidenced mass/volume implementation.
- Gateway canonical content and recovered previews retain the exact definitions
  and conversions. A copied/revalidated input cannot silently rebind conversion
  products. Company-head approval, completed native output and current Master
  employee activation remain separate; entry/signing/staging do not post stock,
  payment or automatically submit activation.
- Deterministic input validation precedes editor freezing for every template.
  Lost replies retain the exact proposed content; an unrelated previous original
  cannot discard a new unresolved proposal. Small/legacy journal summaries retain
  their old shape; larger exact values are grouped within unchanged journal bounds.
- The configuration-history producer now compares a bounded valid committed
  successor against actual native BEFORE source pairings. The previous immutable
  publication, COMPLETE price-history index/head/event, price-version owners and
  high-water sources remain joined. Controlled SKU identities and monotone
  revisions, old/new resources and ordered effects are preserved. Removed prices
  retain high-water; reintroduction requires a higher price revision.
- The new successor subset closes the current unit-shape refusal without changing
  the previously supported first-publication legacy history lane. Historical raw
  conversions are not newly inferred dimensional authority. General rejected
  configuration originals, indexing/backfill and policy/override originals remain
  unsupported by this producer.

Separate source review accepted both bounded increments after corrections to
input/recovery/summary handling and the successor's omitted unit-shape comparison.
No native format, database schema, watchdog deadline, SDK dependency or security
policy was changed. Source review is not native runtime/restart qualification.

## Verification and frozen expectations

- [Unit authoring v1](../../freezes/catalog-unit-authoring-v1/FREEZE.json):
  30 case families, exact fixtures and mapping frozen before harness wiring.
- [Successor/restart v1](../../freezes/catalog-successor-restart-v1/FREEZE.json):
  20 case families, exact old/new quantities/prices and immutable-original assertions.
- Final corrected production JVM/Android compilation passed. The same focused
  invocation ran **62 existing catalog/return-rights methods**, zero failures,
  errors or skips. These are bounded value/codec/history regressions, not an
  execution of the newly changed native successor producer.

From the POS Gradle root:

```sh
./gradlew :ui:app:compileKotlinJvm :adapters:app-gateway:compileAndroidMain \
  :adapters:catalog-store:jvmTest --tests '*catalogunitsv3*' \
  --tests '*ReturnRightsPublicationFrozenSlicesTest' --offline --console=plain
```

Result: exit 0, `BUILD SUCCESSFUL`, 3m58s. Production sources were unchanged during
that run. JVM/Android compilation does not verify Apple or installed applications.

The corrected focused harness batch then passed **31 new bounded methods**:
13 shared public/editor, 2 preview-equality, 12 actual shared-card rendering with
controlled ports, 3 pure successor-history and 1 selected quantity/pricing method.
All five JUnit suites report zero failures, errors or skips. English/Arabic pack
entry and retained-preview rendering passed; these are JVM rendering results,
not actual native signing, durable activation or installed-platform verification.

```sh
xvfb-run -a ./gradlew :ui:app:jvmTest --tests '*catalogunitauthoringv1*' \
  :adapters:catalog-store:jvmTest --tests '*catalogsuccessorv1*' --offline --console=plain
```

Frozen-wiring review accepted the exact inputs/oracles and bounded coverage.
No genuine native authority or business-state invariance is inferred from a
controlled presentation response.

Corrected run: exit 0, `BUILD SUCCESSFUL`, 1m9s. The first attempt failed before
assertions because the new rendering harness omitted a Compose semantics import;
only that import changed before rerun. Production and frozen expectations were
unchanged. [Exact outcomes and selectors](RESULTS.json) · [All 50 whole-family
coverage limits](COVERAGE.csv). New tests are not counted twice; the compatible
62-regression result remains separately scoped.

Successor support checks preserve the frozen old/new mappings: two cartons to
24/20 base units; one-carton selected values EGP39.00/41.00 using `12/1`/`10/1`
and EGP3.25/4.10 per base unit. This arithmetic does not prove a real receipt,
locked quote, sale or original-result recovery. Generic history envelopes are
inert data, never authenticated originals or accepting verifiers.

## Remaining development and verification

All **30 authoring and 20 successor whole case families remain NOT_RUN**.
Bounded public/editor/controlled-port support cannot replace actual original
native signing, current Master authorization, durable employee journal/SQLite,
admitted RPC, native scan or restart. In particular, the changed successor join
has no genuine native execution evidence yet.

The last actual original Android company/retail attempt [crashed before a completed
result](../android-api24-company-baseline-20261101/README.md); no valid downstream
native fixture is claimed. General rejected-configuration recovery remains required
in #35/#51. Protected remote composition remains dependent on official P2pKit
[#531](https://github.com/p2pKit/P2pKit/issues/531); no POS library fork was introduced.

The independently specified generic no-price/revision-1 legacy publication golden
is not a supported mandatory-price/new-retail draft specimen. Its through-draft
variant is unbound, not rewritten to pass. Existing generic wire checks do not
establish authoring/native recovery of that fixture. LF-CAT-03's full wording was
not in the assigned design archive; mapping is limited to the supplied contract.
Alternative integral text spellings and unspecified nested conversion wire order
are not assigned new expectations.

Full catalog, pack-sale/receiving journeys, imports/variants, native setup/history,
all supported platforms and all applicable original scenarios remain required.
**Development incomplete; not owner-ready.** Manual owner/device/peripheral
acceptance remains separate in #61; central implementation and verification remain held.
