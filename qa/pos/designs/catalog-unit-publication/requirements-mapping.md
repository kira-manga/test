# Requirement mapping and unresolved bindings — candidate v1

This is a finite LF-CAT-03 / #17 specification. Original behaviors remain authoritative;
scenario references below are coverage contributions, not complete scenario passes.
No source revision or public API binding has been assigned for execution.

## Source citations

| Alias | Original source and relevant sections |
| --- | --- |
| C | [POS_COMPANY_POLICIES_AND_CATALOG.md](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1 Company head, delegation and configurable limits; §3 Price selection and company priority; §6 Composable product catalog; §7 Branch setup wizard and go-live; §8 Everyday interface and operational recovery |
| D | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §1 Authorities, identities and modes; §2.1 Required scalar contracts; §2.2 Mandatory field groups; §3 Persistence layout and data movement; §4.1 Directory, enrollment, administration and grants; §4.2 Local authentication and approvals; §4.3 Catalog, prices, policies and production definitions; §4.4 Orders, ownership, preparation and fulfillment; §4.8 Purchasing, receipts, supplier obligations and cost; §5.2 Execution sequence; §5.3 Result/recovery statuses; §5.4 Typed error taxonomy; §7 Journal, sync, idempotency and central ingestion; §8 Authority and complete recovery records; §10 Versioning, migrations and compatibility |
| A | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), Product capabilities, identity and production CAT-02/03/04/08/09; Sellable stock, receiving and counts STK-01/02/05/06; Runtime, synchronization and recovery REL-01/03/04/06/08; Company permissions CFG-05; Price rules PRC-01 |
| P | [POS_PURCHASING_AND_RECEIVING_DESIGN.md](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md), §3 Purchase order and quick receiving; §4 Receiving, units and quality; §6 Supplier returns and corrections; §9 New definition and command implications |
| O | [POS_OPERATIONAL_SPECIFICATION.md](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §8 Retail, stock availability, returns and exchanges |
| T | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §3 Test pyramid and harness contracts; §4.2 Network and failure profiles; §4.3 Platform roles; §5 Required command expansion; §6 Exact arithmetic, properties and independent reference models; §7 Room/storage Q-DB-02/03/04/06; §9 security Q-SEC-06/09; §10 recovery/races Q-RES-01/02/04/09; §12 UX Q-UX-09; §14 physical peripheral matrix |
| Owner | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), complete local production workflows and mandatory test-design separation/verification; [original-manifest.json](../../requirements/original-manifest.json), original requirement inventory |

D's model/procedure names are explicitly candidate names. They are requirement
semantics, not evidence of an existing registered application API.

## Case mapping and scope

| Case | Original scenario contribution | Principal gates | What a bounded check cannot establish |
| --- | --- | --- | --- |
| CUP-01 | CAT-02, CAT-03 | Q-UX-09 | Durable publication/application, stock or purchase/sale posting |
| CUP-02 | CAT-02, CAT-03 | T §5 scope, Q-SEC-09 | Actual server-side product/tenant authority |
| CUP-03 | CAT-03, STK-05 | T §6 exact arithmetic | Production line snapshots, native persistence or peripherals |
| CUP-04 | CAT-03, CAT-08 | T §5 boundary, T §6 | Direct-command and atomic active-catalog rejection |
| CUP-05 | CAT-03, CAT-08 | T §6, Q-SEC-09 | Persisted product evidence/approval and quantity consumption |
| CUP-06 | CAT-03, CAT-04, CAT-08 | T §5–6 | Production quantity rejection without partial effects |
| CUP-07 | CAT-08 | Q-DB-03, T N7 | Actual master application result, atomic storage and restart |
| CUP-08 | CAT-02 | Q-DB-02/03/04, T §6 | Actual receiving and immutable original receipt history |
| CUP-09 | CAT-02, STK-05, PRC-01 | Q-DB-03, T §6 | Protected quote, collection, sale and exact stock/money effects |
| CUP-10 | STK-06, REL-04 | Q-RES-02, Q-DB-03 | Durable original operation/result and one stock effect |
| CUP-11 | STK-01, STK-02 | Q-RES-01 | Real concurrent reservation and finalization |
| CUP-12 | REL-04, REL-08 | Q-DB-02/03/04/06, Q-RES-02/09 | Durable kill/restart/restore, native driver and physical shutdown |
| CUP-13 | CAT-02, PRC-01 | Q-RES-01, T N7 | Serializable real configuration/collection commit |
| CUP-14 | CFG-05, REL-03, REL-06 | Q-SEC-06/09 | Current session, grant, device and master authority enforcement |
| CUP-15 | REL-01, REL-03, STK-05 | Q-RES-04, T N1/N2/N3 | Real offline runtime/RPC and truthful client pending/recovery |
| CUP-16 | CAT-09 | Q-DB-02, T §6 | Controlled migration/new-SKU alternative or full CAT-09 scope |

CAT-02's exact original trigger/outcome is retained: “Receive two 12-unit cartons,
later change future pack definition to 10” → “Original receipt remains 24 base units;
later document uses its own approved conversion.” CUP-08 adds a new two-carton
revision-2 receipt at 20 without weakening the original 24-unit assertion.

CAT-03 and STK-05 also require configured weighted/pack barcode decoding, ambiguity
rejection and authoritative pricing. This unit-focused candidate contributes exact
conversion/price assertions; it does not fully design barcode formats/checksums,
physical scale integration, every product capability or all of #17. Serial identity
and receipt-linked returns likewise remain outside this finite conversion guard scope.

## Local obligations and genuinely central work

- **Local, required:** supported product-specific units/ratios; permitted draft review;
  authenticated/authorized staged catalog application by the current master; atomic
  failure; exact receiving/quote/collection/sale use; snapshots/history; current grants;
  offline operation; duplicate/retry/concurrency/restart/compatible recovery. Public
  binding unknown or unrun production evidence leaves these unverified, not deferred.
- **Central authority required:** creating/publishing a company-global catalog release,
  arbitrary globally unique SKU/barcode allocation and actual central application-status
  delivery/ingestion. Company publication intent does not establish branch application.
  Central implementation/verification remains held; no such execution is proposed here.
- **Bounded editor/data:** CUP-01 and L1 portions of CUP-02–06/16. These useful checks
  cannot close CAT-02/03 or the feature's complete local production scope.

## Questions to bind before freezing/execution

1. **Public observable interface:** which explicitly published behavior-only contract
   binds draft review, preview, authorized local application, active-definition reads,
   receiving, quote/collection and original-operation recovery? Candidate names in D
   are not API bindings. What exact result/error projections can be asserted?
2. **Units/ratios:** what unit identifiers/dimension values, numerator/denominator or
   decimal encoding, checked bounds and equivalent-ratio normalization are public?
   Does pack-definition validation require every single entered pack to be a whole
   base count, or validate each submitted quantity against input/base precision? The
   latter quantity rejection is specified here without inventing a definition policy.
3. **Precision:** how are input-unit and SKU precisions declared/read? Can a ratio such
   as 1/3 be defined for quantities that convert exactly, while an unrepresentable
   one-unit conversion is rejected? The submitted precision outcomes stay exact.
4. **Product evidence:** what observable product-specific evidence/approval is required
   for an applicable measured mass/volume conversion, and is that workflow available
   in the bounded editor or a separate controlled workflow? No universal fallback is
   acceptable, and the local original requirement remains unverified until bound.
5. **Authority/versioned application:** which existing explicit grant permits staged
   local application, what complete authenticated release is the prerequisite, and
   what expected-version input/rejection applies to the CUP-13 stale race variant?
   This binds the observable boundary without requesting implementation explanations.
