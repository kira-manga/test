# Historical tender report presentation

Owner decision: **4 November 2026**, in response to PCR-DEC-01.

The owner selected **“Show original and reconciled historical breakdowns.”**
This resolves the prior choice between retaining only recorded-period
classifications with separate adjustments and also showing a reconciled
historical classification view.

## Required behavior

- Historical reports must distinguish the **original recorded tender breakdown**
  from a **clearly labeled reconciled historical tender breakdown** incorporating
  applicable linked classification corrections.
- Keep the original submitted cash close, expected cash, actual count and variance
  unchanged. A reconciled classification view must not overwrite original records
  or present an adjusted cash count as a new physical observation.
- Classification correction remains documentary: no new collection, refund,
  transfer, sale or stock movement. Retain the original accountable collector and
  custody, and distinguish the correction actor from a recipient of cash.
- Both views must retain traceable original/correction sources, current
  Master-authoritative report/export permission checks and an honest source
  checkpoint. An unverified or incomplete source cannot be represented as a
  complete reconciled breakdown.

## Limits of this decision

This approves the two-view presentation basis, not a passing test or completed
period-report implementation. It does not define a new posting date, store
calendar/timezone, report index, defect-return policy, partial-delivery policy or
legal requirement. Unspecified period/source rules still require explicit
contracts and evidence; do not infer them from file creation time or today's clock.

Preserve frozen payment-correction-report version1 and its numeric invariants.
Supplemental version2 expectations may resolve PCR-DEC-01 while retaining earlier
unrun/failed evidence. Required non-device production integration remains #59;
deferred device testing is #63 and owner acceptance is #61. Central implementation
and verification remain held.
