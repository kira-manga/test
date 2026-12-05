# Supplier-invoice capture — fixture binding clarification v1.1

Status: **FROZEN clarification; PARTIAL binding; NOT RUN**. This document adds
no cases and replaces no fixture. The 27 cases, inputs and expected results in
[supplier-invoice-capture-rpc-v1](../supplier-invoice-capture-rpc-v1/README.md)
remain frozen and unchanged. Its README, Fixture and oracle rules, lines 91–95,
requires mapping logical facts to documented public types without changing facts.

## Supported facts

| ID | Frozen fact | Requirements-supported binding and limit |
| --- | --- | --- |
| ICB-01 | `goods[SKU-B].skuLiteral = "FLOUR-0002"` | This exact string fits `LocalPublishedSkuV1.code`'s visible-ASCII grammar. Preserve its zeros and text. This does not establish actual publication, activation or current purchasing authority. [C, Canonical publication fixture contract, lines 50–59; DC §2.1; POL §6.] |
| ICB-02 | SKU-A's current carton→each ratio is `12/1`, revision `"12"`; its PO/legacy carton→each ratio is `10/1`, revision `"10"`. | The paired product-specific ratio/version facts can bind to the exact `LocalUnitConversionV1` conversion rate and revision. Keep current revision 12/rate 12/1 and historical revision 10/rate 10/1 distinct, with their exact product and authenticated source/target identities. Historical PO/receipt snapshots retain revision 10; they are not reinterpreted by current revision 12. No publication or SKU revision is inferred from these values. [C, Signed definitions and compatible values, lines 25–32, and Authoritative admission and immutable history, lines 88–101; DC §§3, 4.3; PUR §§3–4; SC CAT-02; Q §6.] |
| ICB-03 | SKU-B's purchase and base unit are both kg, ratio `1/1`, quantity `2.500000`. | The exact quantity is `Quantity(unitId = the authenticated kg identity, scaled = 2500000, scale = 6)` on each side. The ratio expresses quantity equality. This supports the quantity fact only; it does not supply a public invoice snapshot encoding or identify the owner of revision `"4"`. [C, Signed definitions and compatible values, lines 25–37, and Authoritative admission and immutable history, lines 96–101; DC §2.1; POL §6.] |

Fixture citations: v1 `fixtures.json`, goods SKU-A lines 65–79, goods SKU-B
lines 82–94, PO-A's line at lines 125–135, I-legacy's line at lines 186–197, and
CLAIM-L1/L2 lines 295–324. Labels such as each/carton/kg must resolve to exact
authenticated definitions. This clarification assigns no new unit, product or
conversion IDs and supplies no missing history or authority.

## Unresolved requirements questions

**ICB-Q1 — Exact SKU-A literal.** The frozen value is `"00047-أ"` (v1
`fixtures.json` line 68). U+0623 falls outside `LocalPublishedSkuV1.code`'s
U+0021–U+007E grammar. C explicitly assigns the structured UTF-16 `Code` to unit
definitions, separately from the SKU's plain ASCII code. DC §2.1 requires original
code/reference preservation, but does not identify another field in this
publication that carries this exact SKU literal. The separate supplier item
reference is already `"00047-أ / CARTON-12"` (v1 fixture line 297).

Required decision: **Which approved authenticated catalog/reference representation
binds the exact goods SKU literal `"00047-أ"` to SKU-A, and is that fact the company
SKU code or a different explicitly defined literal?** Any changed meaning or
incompatible publication contract needs a separate requirements/contract version.
ASCII substitution, transliteration, numeric conversion, moving it into a unit
code/name or treating it as the existing supplier item reference is unsupported.
[C, Signed definitions and compatible values, lines 9–17, 19–23; Canonical
publication fixture contract, lines 50–65; DC §§2.1, 4.3; POL §6; v1 SCOPE-3.]

**ICB-Q2 — SKU-B identity-use revision.** The frozen `"4"` occurs in
`goods[SKU-B].unitRevision` and CLAIM-L2 (v1 fixture lines 94 and 317). `CatalogUnit`
has id/code/dimension/maximumScale and no published revision field. A
`LocalUnitConversionV1` requires different source and target identities, whereas
this frozen fact uses the same kg unit on both sides. Inventing another kg
identity to force distinct endpoints changes that fact. Neither `catalogRevision`
nor `skuRevision` has been identified as its owner.

Required decision: **Which exact versioned entity or document/unit-use snapshot
owns revision `"4"`, and which documented public field preserves it for this
kg→kg `1/1` use?** The supported quantity in ICB-03 does not permit omitting `"4"`,
inventing a self-conversion or assigning it to a different revision kind.
[C, Signed definitions and compatible values, lines 9–17, 25–37; Canonical
publication fixture contract, lines 45–59; Authoritative admission and immutable
history, lines 88–101; DC §§3, 4.3; v1 Fixture and oracle rules.]

## Preserved expectations and evidence boundary

Affected bindings remain unresolved before execution of dependent v1 fixtures.
ICR-02/03/07/08/13/24/27 continue to require the exact goods, quantities,
conversion history, literal references and original results. CLAIM-L1 remains
36 each/37500 minor units; CLAIM-L2 remains 2.500000 kg/10030 minor units; total
is 47530 minor units. PO-A remains 20 each/20000 minor units. N0/N1 and v1
D1–D5 are unchanged. SC PUR-02/PUR-07 still require saving the actual unmatched
claim while preserving the separate physical and financial effects.

These are contract-binding questions. They establish no implementation defect,
successful activation, test outcome or completion claim. All 27 inherited cases
and every variant remain **NOT RUN**. Central implementation and verification
remain held; deferred runtime and owner acceptance retain their separate status.

## Sources

| Alias | Source and cited sections |
| --- | --- |
| C | [LOCAL-CATALOG-UNIT-AUTHORITY.md](../../contracts/LOCAL-CATALOG-UNIT-AUTHORITY.md): Signed definitions and compatible values; Canonical publication fixture contract; Authoritative admission and immutable history |
| DC | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md): §2.1 scalar contracts; §3 immutable snapshots; §4.3 catalog/unit records |
| POL | [POS_COMPANY_POLICIES_AND_CATALOG.md](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md): §6 Composable product catalog, especially lines 96–97, 115–119 |
| PUR | [POS_PURCHASING_AND_RECEIVING_DESIGN.md](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md): §§3–5, especially lines 37, 59 and 65 |
| SC | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): CAT-02/03; PUR-02/07 |
| Q | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md): §6, line 139 |

Version preservation follows [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md),
Test-design separation, lines 16–17. No requirement or public grammar is changed
to accommodate an unresolved fixture binding.
