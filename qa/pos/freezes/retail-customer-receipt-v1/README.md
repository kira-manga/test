# Local retail customer-receipt observations — version 1

Frozen specification: **retail-customer-receipt/v1**, 1 November 2026. All execution outcomes:
`NOT_RUN`. Forty stable cases are planned. This specification contributes to
#31/#53 and the original scenarios; it does not complete those scenarios or
establish local readiness.

The producer retains an authorized employee's explicit observation of a counter
handover from a genuinely finalized same-branch normalized retail sale. It retains
individual partial events and their cumulative head. Payment, printing, an order,
a claim, a legal-source access date or database presence cannot prove physical
receipt. No eligibility, deadline or refund decision follows from this producer.

## Inputs and authority

Only the design rules, owner directive, original manifest/requirements and the
explicitly assigned public receipt and return-rights publication/authoring
contracts informed this specification. The originals remain authoritative.

| Reference | Authority used |
| --- | --- |
| [Owner directive](../../requirements/OWNER-DIRECTIVE.md) | Real local workflows/storage/communication, isolated synthetic data, independent frozen expectations, central hold and separate owner acceptance |
| [Receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md) | `sales.customer-receipt.write/read` v1; explicit observed UTC instant and Cairo confirmation; genuine original paid retail; immutable partial events/CAS head; current grants; distinct protected reads; atomic durability and recovery; explicit scope/capacity |
| [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §§1–2,4–5,7 | Current protected scope, original allocations/promises, actual receipt/claim/timezone distinctions, local evidence retention and continuing rights |
| [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) §§2,5–8/8.1,9–10 | Original actors and branch accounts; payment/quantity-level fulfillment separate; paid release and separate exceptional unpaid release; local original sale/entitlement; refund, stock and fiscal evidence separate |
| [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §§2.1–2.3,3,4.2,4.4–4.6,5.2–5.4,8 | Exact scalar/identity/time contracts; immutable snapshots; current Master authority; durable stable operation; all-or-none result/audit/journal/outbox; protected recovery and coherent restore |
| [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) | RET-01/02/09/10/11/12/13; PAY-02/08/09/12/14; OWN-01/02/10; TAX-03/07; REL-01/03/04/06/08/09/10; CFG-05/06; CAT-03/04/07; UX-05/06/08 |
| [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§2–5,7,9–10,16 | Real production-path verification; direct denials; boundary/race/retry/crash/restore; fresh committed reads; distinct layer/platform outcomes |
| [Rights publication](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md) and [authoring](../../contracts/LOCAL-RETURN-RIGHTS-AUTHORING.md) | Documentary policy/source dates are not physical receipt; actual sale/portion/received quantity/time/timezone are still needed for later qualification; no receipt fabrication or refund authority |

[Cases](cases.md) define actions and exact oracles. [Fixtures](fixtures.json)
define stable synthetic identities, original quantities, timestamps, business
state, input variants and independently calculated outcomes. Decimal/unit/
precision descriptors are **fixture notation**, not invented request fields or a
new wire encoding. Behavioral refusal names label the required observable family;
they do not invent machine-code spellings. Binding an existing public scalar or
response representation must preserve every value and distinction.

## Fixture and evidence rules

Each case starts independently at its stated fixture cut. The common paid sale
has `3` each and `2.750000 kg`; paid/net/gross are `57500` EGP minor units with
illustrative synthetic tax/discount/charges zero. The three counter observations
are `(1, 1.125000)`, `(2, 0.625000)` and `(0, 1.000000)`; the last request omits
the each portion. Heads are revisions/event counts `1/1`, `2/2`, `3/3`. Cumulative
kg is `1.125000`, `1.750000`, `2.750000`; cumulative each is `1`, `3`, `3`.
The first receipt instant is `2026-01-01T22:30:00Z`, Cairo local date
`2026-01-02`, distinct from its later commit and earlier paid Finalize.

For F-BASE, both successful and refused commands preserve the complete business snapshot:
paid amount `57500`, drawer cash `157500`, each stock `7`, kg stock `7.250000`,
combined inventory value `43000`, original sale/issued values/actors/promises,
tenders, cash session, entitlement quantities/amounts, return/refund and kitchen
state. Each capacity fixture preserves its own stated business cut by the same no-change rule.
Only accepted receipt event/head and its result/audit/journal/outbox change.
A rejection may retain legitimate security/rejection evidence; it must not create
an accepted receipt or business mutation. Retry must not duplicate any successful
receipt-related output.

F-CURRENT starts independently after S3 and a separate authorized downstream
entitlement-consumption cut. Its partial/exhausted current rights do not replace
the original sold `3` each / `2.750000 kg`, paid Finalize or immutable E1/E2/E3.
Protected receipt reads preserve that cut's actual current business state; they
do not restore B0 or undo a legitimate return. With current documentary access,
original receipt evidence remains readable even when remaining rights are zero.
This fixture tests receipt-source independence, not the downstream return decision.

Integration seeds require synthetic local provisioning and **actual production
retail paid Finalize**, with its retained operation, original collector, exact
normalized portions and durable result. A caller DTO, direct fabricated paid row,
in-memory repository or accepting provenance verifier cannot establish a genuine
original. Read assertions use protected public queries plus independent fresh
production storage/ledger views; a success return alone is insufficient.

## Required layers and profiles

| Layer | What a result may establish |
| --- | --- |
| `U` | Independently expected scalar/time/quantity/CAS/capacity behavior with deterministic fixture inputs; no Master, SQLite or RPC claim |
| `H` | Real command/query handler through controlled trusted ports, including authorization/source/error variants; no genuine persistence/communication claim |
| `I` | Actual active production Master, actual production SQLite driver/transactions, original production paid sale, current local auth, protected same-device adapter and admitted encrypted local RPC; fresh durable reads |
| `E` | Installed app workflow with explicit staff observation, original recovery and protected disclosure; images alone are supplemental |
| `P` | Actual named OS/device lifecycle and supported local backup/restore; a simulator or process-only check is insufficient for physical-device evidence |

Run the listed `I` variants on actual supported production SQLite drivers and
required Master/client platforms. One-device integration uses the protected local
adapter; client integration uses genuine admitted RPC. `BASE` means healthy local
operation, WAN/central unavailable, and WAN unavailable with no standby, each
independently. No central service is implemented, verified or substituted here.
`PARTITION`, `DUPLICATE`, `STORAGE`, `POLICY` and `RESTORE` map to original N3,
N4, N5, N7 and local N6. Races use deterministic barriers/saved schedules, never
sleep/retry-until-green. No platform or layer pass is inferred from another.

Required outcome records retain fixture/case version, tested revision, platform/
role/driver/profile, actual protected result, committed evidence, observed numeric
assertions, failure schedule and remaining gaps. Earlier results remain preserved.
No application, test, build, native signer or central service was run for this
specification. Every case and every required layer/variant initially is `NOT_RUN`.

## Remaining boundaries

The released profile explicitly leaves unpaid exceptional release, courier/COD,
FOOD/service/pack fulfillment, corrections and multi-date returned-quantity
attribution unfinished. In particular, a genuine receipt before paid Finalize
must use the separate unpaid-release evidence path; it cannot be retimestamped.
The head's latest event is a locator, never a universal receipt date for a partial
return. Fourteen/thirty-day deadline arithmetic, classification, promised/current
rights qualification and positive return approval remain separate requirements.

The full genuine original set has an upper cardinality bound of 256 portions;
that is not a guarantee that 256 original plus 256 cumulative entries fit a
protected Head or retained aggregate's byte cap. The conditional 256-original
sequence is distinct from a 257-original source, which refuses before its first
receipt and cannot be truncated to create NotRecorded/CAS 0. The larger-original
obligation remains unfinished. Shared UI cases retain explicit read purpose, staged CAS/time,
16-portion pages, original-ID inspection, recorded-only ACK and envelope agreement.

Exact request/aggregate byte vectors at `8192/65536` bytes are `UNBOUND` until an
independently specified public scalar/wire representation permits their construction.
Their capacity and preservation oracles are fixed; this gap is not a pass and
must not be filled from implementation-derived encoding.
The byte-fit bindings for F-PORTION-CAP's eight-event 256-original sequence and
full Head/pagination, and F-EVENT-CAP's 64-event sequence, also remain `UNBOUND`.
Their exact numeric acceptance oracles apply only after independently proved
request/retained-row/protected-read fit; an earlier byte-cap refusal must preserve
all prior evidence, not truncate it to achieve a cardinality oracle. UI paging
cannot waive an upstream Head byte limit. At-limit original fixtures also require
genuine supported source creation for their integration layer; controlled-port
capacity evidence alone cannot close that layer.

This version is frozen before execution. Clarifications require
a separately retained revision and independently derived rationale. Central work
remains held; owner hands-on and device acceptance remain separate and `NOT_RUN`.
