# FOOD quotation compound-value cases v1

All six cases are frozen and **NOT RUN**. The fixture manifest is a constructor
descriptor, not a stored FOOD frame, source witness or execution grant.

## Fixed lawful baseline

Use ID(n) = `00000000-0000-0000-0000-` followed by twelve zero-padded decimal
digits. Every exact field is supplied in [inputs.json](inputs.json).

| Fact | Exact input/independently expected value |
| --- | --- |
| Scope | Organization ID(1), company ID(2), branch ID(3) |
| Original portion/publication | ID(6180), ID(6101); recipe ID(6100), definition revision 5 |
| Output/pricing/choice | Output ID(6102) revision 3, pricing ID(6103), choice ID(6104) |
| Quotation identity | `d91edfd7-e7d6-4239-f8e4-5851064b81cd` |
| Route version / warehouse | ID(6150) / ID(6160) |
| Routed snapshot identity | `7e2cef51-233c-99f0-d6c2-77a0ca210694` |
| Original quantities | Yield 1 serving and portion 1 serving; unit ID(20), scale 0 |
| Ordered modifier facts | ID(6120), ID(6121), both present |
| Literal description | `Burger`; signed-publication string exactly as supplied |
| Ordered symbolic keys | Hot ID(6130), then finish ID(6131); neither is a station ID |
| Ordered routes | ID(6130) → station ID(6140), definition revision 3, DISPLAY; ID(6131) → distinct station ID(6141), definition revision 4, PAPER |
| Ordered ingredient components | ID(6110): bread SKU ID(6105), revision 2, 1 count; ID(6111): meat SKU ID(6106), revision 4, 120 g; ID(6112): same meat SKU/revision, 30 g |
| Per-yield / required quantities | Equal per component, unit ID(21) for bread / ID(22) for grams, scale 0; independently 1 × 1/1 = 1 bread, 120 × 1/1 = 120 g and 30 × 1/1 = 30 g; total meat 120 + 30 = 150 g |
| Original source prefix | Exact ordered FOOD publication ID(6101), then catalog publication ID(6172); storage generations 1, signing key ID(6170), authorizedBy ID(10); FOOD operation ID(6171), catalog operation null |
| Baseline source suffix | Exactly configuration versions ID(6150), ID(6151), ID(6152); generation 1, null signing keys, each operation ID equal to version ID |
| Alternative source suffix | Exactly ID(6150), ID(6151), then ID(6153); final storage generation 2, matching operation ID(6153), digest `e` repeated 64 times; other appended facts unchanged |

WIRE's identity messages are fixed in the manifest. Independently apply SHA-256
to UTF-8, take the first 32 lowercase hex digits and group 8-4-4-4-12. No UUID
version bits are rewritten. The station-version alternative does not enter the
published snapshot identity formula.

## Common assertions and execution profile

Compare every public snapshot field against the full independently supplied
`snapshotConstructorArguments`, including ordered modifiers, components/routes,
literal signed bytes and complete ordered source prefix/suffix. Compare Prepared
resources by exact set equality. A production projector/checker must not generate
the expected values used to judge itself.

Before each call, capture the input facts independently. Immediately after it,
assert neither input changed. A rejection propagates failure, provides no usable
snapshot/checked result or partial resources, and keeps all inputs unchanged.
Exception type/message and the exact constructor/checker rejection stage are
unconstrained. Record the actual stage; an early shape refusal leaves the
downstream checked-boundary variant unexecuted. No source, stock, kitchen, payment,
writer or RPC operation is invoked; no business-effect census is claimed.

Use fresh independent fixture containers for every negative/mutation run. L1
same-module public values are the only test layer. Apply the same cases on shared
Windows, macOS, Android, iPhone and iPad runtimes where available, recording actual
runtime/target and tested revision. Every unexecuted target remains unverified.
Network N0/N1/N2 has no input to these pure calls; no network access is required.
Process/storage/native faults and business-operation atomicity remain original
integration obligations, not additional variants of this value suite.

## Six frozen cases

### FQCV-001 — two symbolic keys retain order; reversed routes refuse

Sources: PROJ, Pure original-fact projection; ORIG, Pure checked correspondence;
WIRE, Existing public construction constraints. Original mapping: KIT-01/KIT-09,
Q-DB-02; preserves FAQB-040 W09 and FAQB-039's original-fact expectation.

Call `FoodRecipeRouting.fromQuotation` with the full baseline quotation and
`routingArguments`; then call `requireOriginalFacts` with that original and the
projected snapshot. Both succeed and retain exactly the supplied full snapshot:
two routes, hot/DISPLAY first and finish/PAPER second, distinct station IDs,
all three components, both ordered modifiers and five sources. The immutable
quotation identity remains the fixed value above.

In a fresh run, replace only the input `routes` with
`mutations.FQCV-001-reversedRoutes`: finish/PAPER then hot/DISPLAY. Keep the
quotation's hot/finish keys, route version, warehouse and all sources unchanged.
The public construction/projection must reject; no successful routing extension
is returned and no input is changed. Treating targets as an unordered set fails
this expectation.

### FQCV-002 — duplicate routed station refuses

Sources: PROJ, Pure original-fact projection; WIRE, Existing public construction
constraints. Original mapping: KIT-01, STK-03, Q-SEC-07; preserves FAQB-040 W10.

Replace only baseline second route `stationId` ID(6141) with ID(6140), using
`mutations.FQCV-002-duplicateStationRoutes`. Route keys remain hot/finish,
station revisions remain positive 3/4, modes DISPLAY/PAPER and sources unchanged.
Public construction/projection rejects two required routes targeting the same
station. No usable result, partial route list or input mutation is accepted.

### FQCV-003 — nonempty immutable modifier order is exact

Sources: PROJ, Pure original-fact projection; ORIG, Pure checked correspondence
and Public candidate construction; MEMBER, Exact structural batch. Original
mapping: KIT-09, TAX-03, Q-DB-02; preserves FAQB-039 and FAQB-040 W03.

The baseline projection and checked result contain exactly ordered
ID(6120), ID(6121). Construct a fresh candidate with the published snapshot
constructor or named `copy`, replacing only `modifierIds` with
`mutations.FQCV-003-reversedModifiers` = ID(6121), ID(6120).
Every other supplied candidate field, signed-publication byte and source stays
exact. `requireOriginalFacts` must reject despite unchanged modifier-set equality.
An early public shape refusal is recorded as such and supplies no checked success.

This tests immutable quotation facts. MEMBER's separate allowance for a raw
selection containing the same modifier set in another order remains unchanged;
this case does not turn that allowed selection into a rejection or claim to run
the complete structural batch.

### FQCV-004 — same-SKU components remain separate; equal-total collapse refuses

Sources: PROJ, Pure original-fact projection; ORIG, Pure checked correspondence
and Public candidate construction; WIRE, Existing public construction constraints.
Original mapping: KIT-01/KIT-09, STK-03, Q-DB-02; preserves FAQB-040 W04 and
FAQB-039's ordered-component expectation.

The baseline result retains bread ID(6110), meat ID(6111) 120 g and meat
ID(6112) 30 g, in that order. The last two share SKU ID(6106) and revision 4 but
remain two components. Their independently calculated aggregate is 150 g.

Construct a fresh candidate replacing only `ingredients` with
`mutations.FQCV-004-collapsedIngredients`: original bread 1, then component
ID(6111), same meat SKU/revision, per-yield 150 g and required 150 g. ID(6112) is
absent. All quantities are positive, exact and at the original unit/scale;
aggregate meat remains 150 g. Every other candidate field is unchanged.
`requireOriginalFacts` rejects the collapsed component list. Equal aggregate SKU
quantity cannot establish original component correspondence. No checked result
or input mutation is accepted; early constructor refusal remains stage-neutral.

### FQCV-005 — lawful alternative station-version shape is retained

Sources: PROJ, Pure original-fact projection; ORIG, Pure checked correspondence;
WIRE, Existing public construction constraints. Original mapping: KIT-09,
Q-SEC-07; preserves FAQB-040 W11 and FAQB-041's separate genuine source duties.

Use the unchanged original quotation and
`stationVersionAlternativeArguments`. Only the last synthetic configuration
reference changes lawfully from ID(6152)/generation 1/digest `d` × 64/operation
ID(6152) to ID(6153)/generation 2/digest `e` × 64/operation ID(6153). Both
station targets, their definition revisions 3/4, modes, warehouse, selected route
version and original sources remain exact. The three appended version IDs remain
distinct, positive, correctly typed, unsigned and bound to their own operation IDs.

Pure projection and checked correspondence succeed and retain exactly
`stationVersionAlternativeSnapshotConstructorArguments`. The snapshot identity
remains **7e2cef51-233c-99f0-d6c2-77a0ca210694** because the selected route version
is unchanged. The original quotation stays exact. The returned suffix is
ID(6150), ID(6151), ID(6153); it must not be replaced with the baseline suffix.

This is a positive shape control with no authentic station-version witness.
The pure boundary does not know whether ID(6153) belongs to an actual selected
station/version on a native original cut. FAQB-040 W11's source/routing mismatch
and FAQB-041's genuine verification rejection remain unchanged and unexecuted
here. A lawful scalar alternative provides no authentication or execution grant.

### FQCV-006 — separately mutable inputs cannot change retained results

Sources: PROJ, Pure original-fact projection and public value declarations; ORIG,
Pure checked correspondence and Public candidate construction. Original mapping:
KIT-09, Q-DB-02; preserves FAQB-039/040/044's defensive-retention requirements.

Run the following independent subvariants. Allocate every mutable input container
separately from the immutable original/control, every other input and expected
facts. Compare all snapshot fields, not only identity or counts.

| Subvariant | Exact construction / mutation after return | Exact expected retained result |
| --- | --- | --- |
| Projection input handles | Build baseline quotation with separate mutable modifier/component/key/source lists and pass separate mutable route/source lists to `fromQuotation`. In separate fresh runs, clear each of the six handles named in `defensiveRetentionBinding.projectionInputLists` after return. | Full baseline `snapshotConstructorArguments` remains exact, including two modifiers, three components, two routes and five ordered sources. |
| Checked candidate handles | Build baseline candidate from the full published snapshot constructor facts or named `copy`, replacing `modifierIds`, `ingredients`, `routes`, `sources` with four separately allocated mutable lists. Check against a separately constructed original quotation. In separate fresh runs, clear each candidate list after `requireOriginalFacts` returns. | Full checked baseline remains exact. An already-defensive projected snapshot alone is insufficient to execute this candidate-input subvariant. |
| Prepared input set | Construct `PreparedFoodRecipeRouting(S, checkedBaseline, mutableSet)` with exactly AUTHORIZATION ID(10), STOCK ID(6106), ORDER_CUSTODY snapshot ID. In separate fresh runs clear the input set, or remove STOCK ID(6106) and add STOCK ID(6160). | Scope and full checked baseline remain exact; retained resources remain exactly the original three-key set, including STOCK ID(6106) and excluding STOCK ID(6160). This tests direct value retention, not a source adapter's complete union. |
| Exposed returned collections | After each successful construction/check above, attempt to clear/reverse/add a duplicate of the first existing element to each exposed nonempty snapshot list; clear/add the STOCK ID(6160) key to the exposed Prepared set where runtime mutation is available. | Mutation may refuse by an unconstrained exception. After every attempt, all original retained fields and the three-key set remain exact. A successful mutation that changes retained facts fails. |

Record that the caller handles were independently allocated; do not mutate one
shared list used both as candidate and expected/original control. A caller's
subsequent mutation may change its own candidate handle; it must never change
the previously retained projected/checked/prepared result. This case does not
claim that the unchecked candidate constructor itself copies its lists.
