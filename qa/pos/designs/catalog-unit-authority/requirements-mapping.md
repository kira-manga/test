# Authority supplement mapping and binding gaps

Version: **candidate-v3, not frozen**. Twelve groups; every variant remains `NOT_RUN`.
Scenario references contribute coverage and do not close a whole original scenario.

## Sources

| Alias | Permitted source and exact sections |
| --- | --- |
| U | [LOCAL-CATALOG-UNIT-AUTHORITY.md](../../contracts/LOCAL-CATALOG-UNIT-AUTHORITY.md): Signed definitions and compatible values; Quantity paragraphs; Canonical publication fixture contract; Authoritative admission and immutable history; Read-only native snapshot boundary; Verification boundaries |
| C | [POS_COMPANY_POLICIES_AND_CATALOG.md](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1 Company head, delegation and configurable limits; §3 Price selection and company priority; §6 Composable product catalog |
| D | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §1 Authorities/identities; §2.1 Required scalar contracts; §3 Persistence layout and data movement; §4.1 Directory/enrollment/administration/grants; §4.3 Catalog/prices/policies/production definitions; §5.2 Execution sequence; §5.3 Result/recovery statuses; §5.4 Typed error taxonomy; §7 Journal/sync/idempotency; §8 Authority and complete recovery; §10 Versioning/migrations/compatibility |
| A | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), CAT-02/03/08/09, STK-05, CFG-05, REL-04/08 |
| T | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §3 layers; §4.2/4.3 profiles/platforms; §5 command variants; §6 exact arithmetic; Q-DB-02/03/04; Q-SEC-06/09; Q-RES-01/02/09 |
| Owner | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), mandatory independent design, full local production-path verification and central hold |
| Broad | [catalog-unit-publication candidate v1](../catalog-unit-publication/README.md), CUP-01–16; untouched requirements-derived wider conversion/workflow oracles |

Current-use clarification retained with U: newly admitted definition-dependent current
operations fail closed when required history is unavailable. Legacy base-only and
historical continuity remain independent; absent definitions never imply COUNT.
The canonical fixture clarification in U distinguishes the existing plain-string SKU
code (1–96 visible ASCII characters) from nested unit-definition `Code`. Candidate-v2
corrects only the affected wire/golden expectations and preserves the prior draft;
all numeric, history and wider workflow oracles remain unchanged.
The subsequent revision wire-type correction in U requires canonical nonnegative
decimal JSON strings, not numeric tokens. Candidate-v3 preserves each numeric revision
value while correcting the two publication wire fields and literal goldens. Earlier
frozen expectations remain separate and unchanged; this candidate requires a new freeze.

## Group mapping and evidence boundary

| Group | Original contribution | Bounded expectation | Remaining actual production proof |
| --- | --- | --- | --- |
| CUA-01 | CAT-03/08 | Exact ID/Code/dimension/scale values and UTF-16 boundaries | Trusted definition history and current authorization |
| CUA-02 | CAT-03/08 | Positive signed-64/reduced ratios, revision, endpoints | Product/version admission and signed original authenticity |
| CUA-03 | CAT-03, REL-08 | Independent canonical legacy/extension bytes, read compatibility | Genuine signature verification and retained native originals |
| CUA-04 | REL-04 | Null/read-only snapshot state contract | Real native ledger/intent/failure/refresh behavior |
| CUA-05 | CAT-02, REL-04 | Defensive snapshot lists/content/bytes | Real owner buffers/content remain immutable across native reads |
| CUA-06 | CAT-08/09 | Refusal of missing/conflicting/legacy-invented authority | Complete native plus durable activated histories and freshness |
| CUA-07 | CAT-02/08/09 | Immutable unit meaning and conversion version/product/endpoints | Atomic authoritative admission/history persistence |
| CUA-08 | CAT-03/08, STK-05 | Exact Quantity/storage bounds, input/output precision, no rounding | Actual native Master use of those exact quantities |
| CUA-09 | CAT-03/08 | No cross-dimension admission from evidence ID alone | Real retained product/rate/endpoint/condition evidence and full #17 path |
| CUA-10 | CAT-08, CFG-05 | Any isolated gate subrun remains separate | L2/L3 native/current Master atomic activation, policy, result/read |
| CUA-11 | CAT-02/03, STK-05 | Quantity helper result cannot satisfy this group | Current authoritative use, complete fresh histories, serialized race |
| CUA-12 | REL-04/08 | Value/codec/snapshot proof cannot satisfy this group | Durable original activation/result, no re-signing, loss/restart recovery |

The original CAT-02 requirement remains exact: two 12-unit cartons produce 24 original
base units after a future 10-unit definition, and each later document uses its own
approved conversion. Broad CUP-08 retains new two-carton receipt 20 and total stock 44;
CUP-09 preserves the protected 12-unit/EGP-60 collection and new 10-unit/EGP-50 quote.
This supplement changes none of those outcomes and does not reduce all CUP cases to
public value/snapshot tests. Central-held work and owner/platform #61 acceptance stay
separate from required local production automation.

## Ready bounded inputs and unresolved production bindings

The contract specifies the public value meanings, exact canonical publication method,
simple full wire field shape, defaults/order/prefix, signed-64 Quantity bounds and
snapshot getter behavior. F-CUA-CODEC therefore supplies two independent literal byte
goldens. CUA-01–09 bounded assertions can be frozen without importing application
source/encoder results as expectations. The native portions of these groups remain
separate unrun variants until genuine boundary fixtures and observations are wired.

Concrete observable binding gaps before production executor wiring:

1. **Native originals/snapshot fixture:** which permitted original-native-owner fixture
   workflow provides complete company/root history, resolved or unresolved intents,
   read failure/refresh and immutable output action/key/signature fields? The public
   getter is named; no employee-created snapshot or unsigned fixture can prove native
   authority. Bounded controlled read tests must identify their limited layer.
2. **Activation and recovery projections:** which behavior-only public production
   command/lookup binds O2, current CATALOG_ACTIVATE/ADMINISTER checks, predecessor,
   complete dependencies, authoritative application result/active-history read and
   safe failure statuses? Unnamed commands remain unknown rather than invented.
3. **Current use and races:** which actual newly admitted definition-dependent read or
   mutating workflow exposes exact product/unit/conversion/version/quantity and its
   expected-version input? It must fail closed on unavailable required history and
   have an identified valid serial race; a pure conversion helper is insufficient.
4. **Reader-only adapters:** canonical publication encoding is named, but exact reader
   and canonical rate parser entry points are not. Bind them to the specified behavior;
   absent reader execution does not invalidate a ready independent encoding oracle,
   nor become a passing reader/compatibility result.

These are observable interfaces/fixture projections, not questions about algorithms
or implementation explanations. Keep unbound or unrun variants as `NOT_RUN`. Freeze
assertions now only under the ordinary independent-design/versioning rules; preserve
the candidate if a later behavior clarification requires a separately versioned change.
