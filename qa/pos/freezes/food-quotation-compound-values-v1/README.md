# FOOD quotation compound values — frozen specification v1

Six bounded pure-value cases supplement the existing
[atomic binding expectations](../../freezes/food-atomic-quotation-binding-v1/cases.md).
They supply explicit two-key, nonempty-modifier and same-SKU component values
without replacing any earlier case, fixture or expected result. All application
execution is **NOT RUN**.

[inputs.json](inputs.json) supplies full quotation and snapshot constructor facts,
ordered routing arguments, one alternative station-version reference and exact
single-fact candidate replacements. [cases.md](cases.md) fixes actions, assertions,
expected results and traceability. Snapshot facts are independently specified in
the published constructor order; they are not guessed stored FOOD JSON.

The price prerequisite is separately versioned:
[price-inputs-v2.json](price-inputs-v2.json),
[price-correction-v2.md](price-correction-v2.md) and the unchanged
[expected.md](expected.md) complete the original P1/P2 zero-additional-tax public
construction inputs. The initial [price-inputs.json](price-inputs.json) is retained;
v2 corrects only omitted discount-limit constructor arguments. It preserves the
required 11,000 / 22,000 minor outcomes and original structural cases.

## Sources and boundaries

Only requirements, assigned public behavior contracts and the expressly allowed
independently frozen atomic/value-input specifications informed this design.

- [Independent-design rules](../../AGENTS.md), Required test specification.
- [Owner directive](../../requirements/OWNER-DIRECTIVE.md), Test-design separation.
- [Owner kitchen decision](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md).
- [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md),
  §§3, 5, 6–6.2 and 10.
- [Original company catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md),
  §6, Composable product catalog.
- [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md),
  KIT-01, KIT-09, STK-03 and TAX-03.
- [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md),
  §§2–4 and 6–7; Q-DB-02 and Q-SEC-07. These are partial prerequisite mappings,
  not completed business scenarios or engineering gates.
- [WIRE](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md), Immutable quotation,
  Existing public construction constraints and Recipe publication signature boundary.
- [PROJ](../../contracts/FOOD-QUOTATION-ROUTING-PREPARATION.md), Pure original-fact
  projection and public routing/reference/resource value declarations.
- [ORIG](../../contracts/FOOD-QUOTATION-ORIGINAL-ROUTING.md), Pure checked
  correspondence and Public candidate construction.
- [MEMBER](../../contracts/FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md), Exact structural
  batch and Construction shape for structural test bindings.

## Fixture and authority limits

The new recipe/publication IDs are separate from the original P1/P2 publication.
Its compact signed wrapper has matching declared recipe/choice/component facts
and an independently generated detached Ed25519 signature over WIRE's exact
message. Only the disposable fixture public key and signature are supplied.
The FOOD reference digest is SHA-256 of those literal wrapper bytes.
Catalog/configuration digests are expressly synthetic typed scalar values;
no corresponding authentic native payload is asserted.

Synthetic authorizedBy, signing-key and operation UUID fields establish value
shape only. They supply no company trust, actual stored original, current
applicability, native station-version ownership or admitted resource closure.
The three-key direct Prepared value is a synthetic supplied set, not a complete
observed union from a source adapter. No source view or application operation is
provided or executed by this specification.

The six cases are L1 pure public value tests. They do not exercise stored
membership, actual current/literal-original source verification, production
database/RPC, stock/kitchen/payment operations, recovery, hardware or central work.
The original genuine fixture and owner-acceptance obligations remain unchanged.

## Construction gaps and execution status

The allowed public candidate-construction declaration supplies the exact snapshot
field order, list types and named Kotlin `copy` replacements needed by these six
cases. No missing public construction fact remains for these bounded cases.
The original producer-profile/native/source bindings remain separate outstanding
obligations; a pure value success cannot fill them.

Inputs, cases and exact outcomes are **FROZEN v1** before application execution.
No case is reported passing here. A requirements correction requires a separately
versioned rationale and preserves this version.
