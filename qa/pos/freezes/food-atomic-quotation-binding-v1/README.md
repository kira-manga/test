# FOOD atomic quotation binding — frozen expectations v1

Frozen on 31 October 2026 for #28/#6, with original-history and recovery joins
relevant to #51/#59. This is a requirements-derived specification, not an
implementation, execution or acceptance claim.

## Required behavior

Fresh Send binds only its explicitly selected unsent quotation-backed portions
and issues their complete ingredients with their kitchen work in one genuine
Master transaction. BeginCollection considers the entire order and binds and
reserves every unsent portion, including mixed quoted and already routed work,
before locking the payable. Neither operation changes the original quotation,
selection, commercial line, price batch, pricing provenance or saved economics.

Current applied authority, applicable original recipe and SKU revisions, genuine
routing/warehouse/stations, actual kitchen execution support and full sellable
stock are independent prerequisites. A read-only prepared routing value,
signature, structural batch or installation profile supplies none of that
execution authority. Real before/after writes, immutable batch origins, literal
original sources, producing operations, native ownership and complete admitted
resource closure must agree.

An operation cannot commit a prefix of bindings, ingredients, tasks, reservations
or a money lock. Refusal leaves the targeted business state unchanged and
preserves earlier committed stock, kitchen and financial work. Recovery retains
the original operation, digest, actors, result and pinned allocations.
SendReserved converts the existing reservation using its pinned route and
warehouse; it does not perform fresh quotation binding.

## Frozen material

[cases.md](cases.md) fixes the source mapping, synthetic business inputs,
independently calculated amounts and quantities, admissible observable results,
failure variants, test layers and execution bindings that are still UNBOUND.
No existing freeze is imported or amended by this version.

The frozen expected results include relational identities where the public
requirements require original identity retention but do not publish a task,
issue, result or native-frame derivation formula. Such identities must be
compared with the genuine original committed records. They must not be guessed.
Quotation and routed-snapshot UUIDs are fixed separately from their expressly
published identity formula.

No constructor or verifier stage is assumed for source-shape refusals. If public
construction rejects a malformed candidate, record that actual boundary. It is
not evidence that a downstream source/native verifier executed. Valid-shape
corruption cases still need genuine production verification fixtures.

## Authoritative inputs

All references below are requirements or expressly assigned behavior contracts.

- [Owner completion directive](../../requirements/OWNER-DIRECTIVE.md), mandatory
  independent design and local/central scope.
- [Owner kitchen-availability directive](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md):
  authorized blocked unpaid drafts/Add remain possible; physical ingress and
  collection require genuine execution support.
- [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
  §§1–3, 5–6.1, 8–9 and 12.
- [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md):
  OWN-01–09, KIT-01–02, KIT-08–09, KIT-12, KIT-14–15, STK-01–04,
  STK-08, PAY-04, TAX-03, REL-01–04, REL-08–10, CFG-05/07 and UX-06–08.
- [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md)
  §§2–6, 7 and 9–10; especially Q-DB-02–06, Q-DB-09–10,
  Q-SEC-01–07, Q-SEC-09, Q-RES-01–04 and Q-RES-08–10,13.
- [Original company catalog requirements](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md)
  §§1, 3, 6 and 8, and [original domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
  §§4.3–4.5.
- [Durable route-free Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md),
  Authentic capture, Original ownership and reads, Later physical ingress.
- [Routing preparation](../../contracts/FOOD-QUOTATION-ROUTING-PREPARATION.md),
  Read-only current preparation and Pure original-fact projection.
- [Original routing](../../contracts/FOOD-QUOTATION-ORIGINAL-ROUTING.md),
  Pure checked correspondence and Mandatory literal-original source verification.
- [Original membership](../../contracts/FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md),
  Exact structural batch, Complete current-history census and Construction shape.
- [Original loaders](../../contracts/FOOD-ORIGINAL-QUOTATION-LOADERS.md),
  Immutable batch origin and Current and literal-original closure.
- [Original resources](../../contracts/FOOD-ORIGINAL-QUOTATION-RESOURCES.md),
  Literal pair, Exact aliases and Verification limits.
- [Quotation wire](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md),
  Immutable quotation, Existing public construction constraints and Recipe
  publication signature boundary.

## Execution and qualification

The design is FREEZE_READY. Every case is NOT RUN. Authentic fixture and
public-command bindings identified in cases.md remain UNBOUND. FREEZE_READY
does not mean those bindings exist, the writer is enabled, or any test passed.

Execution must use synthetic data and actual production local persistence,
protected same-device admission or actual normalized P2pKit RPC, genuine current
and literal-original sources, native producers and installed kitchen support.
Mocks, fabricated native frames and structural-only successes cannot qualify the
atomic ingress cases. The complete batch, source, result and effect census must
be read independently after settlement, including through a fresh connection and
after restart where specified.

Apply the original BASE-OFFLINE profiles N0/N1/N2, N4 replay/concurrency, N5
storage/process faults, and the case-specific profiles. Required platform roles
remain Windows, macOS, Android, physical iPhone and physical iPad as masters and
clients. Platform and peripheral execution gaps stay unverified. Central
implementation and verification remain held, and owner/device acceptance is
separate under #61.

Execution records must identify the frozen case, exact fixture binding, tested
revision, driver/platform/role, network/failure variant, actual result and
verification gap. A correction requires a separately versioned requirements
rationale and preserves this version; it cannot weaken an expected result to
match implementation.
