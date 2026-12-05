# Accepted-return finance read integrity

Frozen specification `return-finance-read-integrity-v1`, 3 November 2026.
Every case is **NOT RUN**. This is a requirements-derived read and presentation
specification, with no implementation or execution result.

The bounded workflow reads an already accepted origin-branch return, its original
refund obligation, tender allocation and refund-attempt history. A protected read
must distinguish an amount owed, a retained employee observation, an acknowledged
actual payout record and money already applied to the liability. Opening, refreshing,
recovering or leaving this view never instructs another payout or changes business
records. An external success remains employee attestation, not bank verification.

[cases.md](cases.md) freezes six grouped support cases, two real-boundary read cases
and one runtime read case. [fixtures.json](fixtures.json) freezes all synthetic
inputs, reference identities, variants and canonical expected outputs. The fixture
vocabulary describes observable facts; it is not an application schema, API or
proposed implementation. Equivalent localized labels may map to the canonical
meanings, but amounts, currency, attribution, uncertainty and effect expectations
must stay exact.

The independent allocation is deliberately simple:

| Original scope | Quantity | Refundable EGP | Cash EGP | External EGP |
| --- | ---: | ---: | ---: | ---: |
| Original paid sale | 4 | 432.00 | 144.00 | 288.00 |
| Earlier accepted and paid return | 1 | 108.00 | 36.00 | 72.00 |
| Current accepted return | 2 | 216.00 | 72.00 | 144.00 |
| Remaining original entitlement | 1 | 108.00 | 36.00 | 72.00 |

Each original unit has net-before-discount 100.00, allocated discount 10.00,
net 90.00, illustrative item tax 9.00 and an already-approved refundable charge
9.00, producing 108.00 EGP. The tax and charge are synthetic captured facts, not
an Egyptian fiscal or charge-refund policy choice. Current catalog values are
different and have no authority over this accepted obligation.

With 30.00 cash and 50.00 external already paid and applied to the current return,
actual recorded payout is 80.00 and liability is 136.00: cash 42.00 plus external
94.00. The earlier 108.00 payout is not added to the current return. A further
40.00 unknown external attempt does not reduce liability or prove zero payout.
An acknowledged successful 40.00 observation awaiting application makes recorded
actual payout 120.00 while application remains 80.00 and the ledger liability
remains 136.00. The view must identify the 40.00 overlap as awaiting application;
136.00 is not an instruction to pay again. Once original-result evidence proves
that application, applied payout is 120.00 and liability is 96.00. Full settlement
has actual recorded/applied payout 216.00 and liability 0.00.

For supported snapshots, `accepted obligation = applied payout + ledger liability`
holds in one currency, both overall and per tender. Acknowledged successful payout
records are separately conserved as `recorded payout = applied payout + recorded
successful payout awaiting application` in these fixtures. A local retained report
is separately labeled and does not enter either authoritative aggregate. Unknown
and not-performed outcomes retain different meanings. Zero is never substituted
for unavailable or unknown evidence.

Support cases can qualify controlled-data validation/presentation only. The two
production cases require real protected production reads, durable storage and
the same-device adapter or admitted-client local communication. The runtime case
requires installed applications on named platforms. Passing a support case cannot
pass a production or runtime case, close an entire original scenario, or establish
complete local POS readiness.

This design does not execute qualification, Accept, stock disposition, payout,
exchange, deposit, bank or fiscal operations. It does not qualify original native
source reconstruction, complete persistence/RPC integration, backup restoration,
hardware, the full platform campaign or owner acceptance. Those obligations remain
separate, including the contract's required non-device integration, device campaign
and owner acceptance. Central implementation and verification remain held.

## Requirement mapping

| Reference | Authoritative source and relevant section |
| --- | --- |
| OPS | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§8.1, 8.3, 9, 10: original allocations, pending versus actual refund, same branch, external attestation, snapshots |
| POL | [Original company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1–5: active authority, necessary receipt projection, sensitive views, original tender and original prices |
| DOM | [Original domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2, 4.6–4.7, 5.3–5.4, 6: exact money, identities, outcome recovery and protected projections |
| SCN | [Original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), Cash, Identity, Payments, Returns, Pricing, Runtime, Company permissions and UX sections; case-specific IDs are in cases.md |
| Q | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–7, 9–12, 14: independent outcomes, layers, failure profiles, security, navigation and platform evidence |
| PHYS | [Physical tender/observation behavior v1](../../contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md), Business boundary; Public local interaction and recovery semantics; Financial and inventory invariants; Verification boundary |
| ORD | [Ordinary return qualification](../../contracts/LOCAL-ORDINARY-RETURN-QUALIFICATION.md), Qualification, acceptance and conservation; Original history, compatibility and recovery; Verification and remaining scope |
| OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and Test-design separation; [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), implementation versus deferred runtime evidence |

The original manifest identifies the approved archive. No backend review is a
design input. The `LF-RETURN-01–03` labels cited by ORD were not located in the
read acceptance register; this design uses the explicit original `RET-*` IDs
without inventing a correspondence.

## Unresolved details and freeze rules

The sources do not prescribe a finance-read wire profile, field names, exact
screen copy, cursor limits or attempt ordering. Version 1 fixes canonical semantic
outputs and complete bounded fixtures, and leaves protocol/UI binding to a separate
executor. No guessed endpoint, error code, numeric page limit or timestamp sort is
required. The malformed variants conservatively withhold the finance slice; they
do not change an independently verified accepted-return header into a new business
state. A separately supported unaffected projection may remain visible.

Minimum OS versions, CPU architectures and hardware models must be recorded from
the approved deployment profile before each runtime run; Q §14 leaves them open.
The linked elapsed-window directive was not an assigned input and was not read;
eligibility timing is a precondition rather than a new oracle in this design.
Alternate refund methods, bundle residual rounding, partial-delivery eligibility,
exchange offsets, deposit remedies and actual stock disposition are outside these
fixtures and retain their original requirements.

The frozen version's cases, inputs and exact outcomes precede any harness wiring.
Binding must record the tested revision, dependencies/profile, authorized fixture
setup, actual result and evidence separately. Keep NOT RUN until execution;
BLOCKED, FAIL and deferred cases never count as PASS. An expectation correction
requires a separately derived new version and rationale while retaining version 1.
