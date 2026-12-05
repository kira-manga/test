# Return factual sources and pending assessment — frozen v1

This frozen specification covers local return-source integrity and the boundary
between documentary facts and an authorized return decision. It adds bounded
coverage of RET-01/02/09/10/11/12/13 and related local persistence, access and
recovery gates. It does not cover the entire returns feature. Every case is
`NOT RUN`; design availability is not implementation or product readiness.

`cases.md` contains the unchanged actions and assertions; `fixtures.json` contains
synthetic values, model goldens and producer recipes. `source-manifest.json` binds
the permitted requirement inputs and these three artifacts by SHA-256. These
hashes identify content; they do not authenticate business evidence or establish
native trust. Corrections require a separately derived version that preserves v1.

## Requirement references

Case citations use these source IDs and the named section or paragraph.

| ID | Requirement input |
| --- | --- |
| OD | [Owner local-completion directive](../../requirements/OWNER-DIRECTIVE.md), mandatory test-design separation |
| OW | [Approved elapsed windows](../../requirements/OWNER-RETURN-ELAPSED-WINDOWS.md), rules 1–5 and required tests |
| DV | [Deferred runtime directive](../../requirements/OWNER-DEVICE-VERIFICATION.md) |
| POL | [Original company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§4, 5, 7, 9 |
| OPS | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§5, 8.1, 8.3, 10 |
| BP | [Original domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.3, 3, 4.3–4.4, 4.6, 5.2–5.4, 8, 10 |
| AC | [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), cited scenario IDs |
| Q | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–7, 9–10, 14, 16 |
| TR | [Original traceability](../../requirements/original/POS_TEST_TRACEABILITY.csv), cited scenario rows |
| PROM | [Original promise boundary](../../contracts/LOCAL-RETAIL-RETURN-PROMISE.md), ordered members, optional extension and digest binding |
| REC | [Customer-receipt observations](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md), public write, protected read, recovery and required verification |
| PUB | [Return-rights publication](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md), published definition, authority and retained sources |
| ACT | [Documentary activation](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md), commands, atomic persistence, reads and recovery |
| MR | [Missing-receipt assessment v3](../../contracts/LOCAL-RETURN-MISSING-RECEIPT-ASSESSMENT-v3.md), request compatibility and authoritative outcome |

## Evidence and test layers

An original sale receipt is the genuine finalized same-branch sale with immutable
original portions, allocations, promise capture and the associated entitlement
history. A customer-receipt observation is a separate authorized staff attestation
of quantities reaching the customer, with observed UTC time, explicit timezone
and its immutable producer. Neither a paid sale nor a printed receipt proves that
customer observation. A missing observation does not prove goods were never
received. An unavailable original is not proved absence.

L0/L1 value cases can bind to the specified canonical model/wire boundary and
independent arithmetic. L1 source-validation variants check relationships and
refusal to promote incomplete facts. Their synthetic vectors establish only
validation behavior; digest shape, UUIDs, a populated row or a controlled verifier
response cannot establish native signature trust, genuine original capture or
historical authority.

L2/L3 cases require actual production Master authority and transactions, durable
SQLite storage, protected same-device access and admitted local RPC. Establish
positive fixtures through genuine producers, then inspect committed state through
fresh protected reads and independent ledger/result views. Corruption variants
damage an otherwise genuine synthetic producer-backed fixture through isolated
fault injection; inserting a plausible row cannot establish the positive fixture.
Execute both a one-device protected adapter and a distinct admitted client. Native
signature assertions require genuine installed company trust and the native
publication ceremony. All integration layers remain unexecuted.

Each integration case starts in a fresh isolated synthetic dataset. Capture the
case, entitlement and source history plus stock quantity/value, reservations,
quarantine, sale/tender/cash/refund ledgers and customer-balance absence before the
action. Check the same projections afterwards. A documented pending assessment
may add its own case history/result/audit/outbox; documentary receipt recording
and activation may add only their own documented facts. Refusal, hold or pending
never creates eligibility, accepted return, entitlement consumption, stock or
money effects. Preserve earlier valid facts and original operation identities.

## Construction gaps and oracle bounds

- G1: The assigned promise contract defines model bytes, not complete signed-SKU,
  quote or paid-Finalize capture constructors. Genuine original capture must use
  the production workflow; model goldens cannot substitute for it.
- G2: The QUALIFY body is public, but creation/binding of the existing case and
  production construction of its original entitlement/witness are not fully
  specified here. `F-CASE` describes required observable prerequisites, not rows to
  insert. Do not invent constructors, stored BEFORE digests, post-assessment
  revision numbers or an unspecified result JSON shape.
- G3: A complete transaction-backed positive qualification source and its public
  constructor/result are outside the assigned contracts. Complete documentary
  sources alone cannot be asserted to grant eligibility. Apply the specifically
  documented pending outcome where qualification authority is missing.
- G4: ACT explicitly leaves authentic durable negative-trust production
  outstanding. Negative/unknown boolean trust cannot be upgraded into a durable
  signature refusal; its documented unavailable hold is testable separately.

The seven reason categories, minimum ordinary periods and continuing rights do
not establish any synthetic product's legal classification. Unresolved defective
or partial-delivery rules remain pending (OW rule 4). Missing machine-readable
promise days remain unknown, even when literal terms mention a period. Preserve
the terms for later authorized assessment. Timing vectors prove elapsed-window
arithmetic only, with the documented starting instant; they do not select a rule,
prove delivery or authorize a remedy.

Windows, macOS, Android, iPhone and iPad master/client roles remain required. Q
§14 leaves minimum OS versions, architectures and models to qualification; none
are invented here. Apply the case profiles in `cases.md` on relevant production
drivers. Emulator, simulator, physical-device and owner/peripheral outcomes stay
separate under DV. Central implementation and verification remain held.
