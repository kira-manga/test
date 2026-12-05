# Linked tender corrections in local reports

Frozen specification version: **1**, 4 November 2026. Execution status: **NOT RUN**.

This design covers the local reporting consequences of an already committed,
linked tender-classification correction after a submitted cash close. It does
not define a new payment, refund, provider integration or stock operation.
All fixtures are synthetic. Cases and numeric expectations in `cases-v1.md` and
`fixtures-v1.json` are frozen together; retain version 1 if a later clarification
requires a separately versioned specification.

## Required behavior

- Show the original submitted close, subsequent linked correction and reconciled
  explanation distinctly. Preserve the original collection actor/custody, payment
  attestation, submitted count, expected cash, variance, closing cut and disposition.
- A classification correction contributes zero new collections, cash movements,
  refunds, sales or stock effects. Explain the old custody difference without
  turning it into money received by the correction's actor or current session.
- Reconcile sales, collections, tender classifications, actual refunds, transfers
  and variance separately. Reclassification conserves the total collected amount.
- Authorize report scope and fields on the master before serialization. A report
  grant does not grant private payment evidence, customer information or export.
  Recheck active permissions/sessions/devices and invalidate sensitive cached views.
- Expose the report's actual source checkpoint and synchronization freshness.
  Local reporting must work with WAN and standby unavailable; an old or incomplete
  view must not claim to include a later correction.

These requirements come from original `PAY-10`, `CASH-03/04/10`, `TAX-09`,
`CFG-05/06`, operational specification §§4.1–4.3 and 9, domain blueprint
§§4.6/4.7/4.9/6, and company policies §§1/2/8. Exact citations and relevant quality
gates appear in `cases-v1.md` and `sources-v1.json`.

## Unresolved observable policy: PCR-DEC-01

The originals require linked adjustments and distinct explanations but do not
choose whether a **classification-based report for a previous period** incorporates
later corrections into that period's tender breakdown or retains its original
breakdown and presents corrections in a separate adjustment period.

For fixture `PCR-F-CASH10`, both choices must preserve the original submitted
close: cash collection classification 4,600.00, card 4,000.00, expected cash
2,350.00, actual count 2,360.00 and variance +10.00 EGP.

| Policy needing an explicit report contract | Original-period classification view | Later-period adjustment view |
| --- | --- | --- |
| Incorporate linked corrections into a separately identified reconciled view | Cash 4,610.00; card 3,990.00; combined 8,600.00 | The correction remains discoverable as cash +10.00/card −10.00; actual new collection is 0.00 |
| Retain recorded-period classifications and show separate adjustments | Cash 4,600.00; card 4,000.00; combined 8,600.00 | Classification adjustment cash +10.00/card −10.00; adjustment total 0.00; actual new collection is 0.00 |

The table describes the ambiguity, not two interchangeable passing outcomes for a
fixed report contract. Version 1 freezes the invariant numbers and linked evidence
only. Exact period-aggregation acceptance remains **DECISION REQUIRED**, not PASS.
The report must identify the selected basis and distinguish it from the immutable
close. A minimal view of the original close plus its linked adjustments can satisfy
the unambiguous presentation requirement without selecting a period policy.

## Execution boundary

Required verification uses actual local persistence and authenticated same-device
and LAN read paths (L2/L3), with UI checks (L4) and relevant security/fault checks
(L5). Pure arithmetic or mocked responses cannot establish report integration.
Use fresh independent seeds, durable rereads and separate observation of money,
stock and original documents. Fixtures describe observable facts, not assumed
wire names or a storage schema; bind IDs and checkpoint labels to the real contract
without changing amounts, case IDs or expectations.

The fixture's private canaries are populated into the original payment's raw
terminal/provider reference, private evidence/attachment content and customer
contact, and into the correction's private free-text reason, respectively. A
safe summary reason remains available. This prevents a redaction check from
passing merely because the sensitive source fields were empty.

Apply baseline offline profiles N1/N2, duplicate/lost-delivery N4, restart/storage
N5 and permission activation N7 where specified. N3 tests client-master partitions.
Exercise Android, iPhone, iPad, Windows and macOS for applicable local client/master
roles; identify actual tested platforms individually. Device/hardware and owner
acceptance remain separate, unrun obligations. No central service, central
implementation or central verification is part of this design; synchronization
and pending-policy facts below are local synthetic metadata only.

All cases remain NOT RUN until an executor records the tested revision,
environment, actual observations and gaps. No application code or test was
executed to create this specification.
