# Supplier invoice discrepancy capture — v1

**Frozen specification 1.0 · 5 November 2026 · all cases NOT RUN.**

## Scope

The shared branch application must let an authorized employee save the supplier's
actual goods claim when its item, purchase unit or conversion differs from a PO,
or it has no matching allocation. Saving evidence is not accepting a substitution,
amending a PO, receiving goods, approving a variance or making a payment.

This specification covers local documentary capture only. It contributes to
PUR-02, PUR-07 and the local portion of PUR-09/PUR-16; it does not satisfy the full
purchasing campaign, legal/fiscal qualification or central distribution. No central
implementation or execution is authorized by this specification.

`cases.md` contains eight behavior-only cases. `fixtures.json` contains synthetic
business inputs, independently calculated expectations and required runtime
identity bindings. Its keys and labels are **test vocabulary, not proposed API
fields, command signatures, storage models or production defaults**.

## Common oracle

- Preserve the original supplier reference and actual item/variant, purchase unit,
  base unit, exact conversion, quantity, unit cost and declared claim amount.
  Normalized lookup keys do not replace original evidence. Decimal equality is
  exact numeric equality; this does not require preserving redundant decimal zeros
  as a particular wire encoding.
- Keep original ordered terms separate from billed terms. Do not obtain missing
  actual terms by silently selecting the first PO line, inheriting its conversion
  or approving a mapping. An explicitly selected ordinary PO-conforming entry is
  different from an omitted/unmatched allocation.
- All fixtures start without a receipt for the tested PO. Saved claims therefore
  remain unmatched/unapproved, with discrepancies visible rather than silently
  settled. A supplier invoice may truthfully appear in an obligations/claim view;
  **zero payment effect does not mean suppressing the supplier's recorded claim**.
  Do not infer a general-ledger recognition rule that the requirements do not give.
- For every successful capture, prove the exact invoice result through a fresh,
  authorized persisted read, not just a response or screen. Prove unchanged PO
  commitment/conversion, received/accepted quantities, allocation consumption,
  stock/custody/valuation, selling prices, cash, settlement, advances, credits and
  approval records. Only the documentary invoice/discrepancy and its associated
  result/audit/journal/outbox may be added. No fabricated receipt or second payable.
- A rejected attempt adds no invoice, approval, allocation, stock or money effect.
  A safe rejection/security audit or durable rejection result is permitted; it is
  not a business mutation. No unauthorized invoice details appear in the error.
- Record actual returned IDs and revisions. Never assume an ID from display order,
  a default mapping, revision zero, or a fixed revision increment. Retries compare
  against the original durable result, not newly generated expected identities.

## Execution profiles

| Profile | Meaning and minimum evidence |
| --- | --- |
| S — supporting | L0/L1 exact arithmetic, serialization, input binding and policy checks. Supporting only; mocks or in-memory fixtures do not satisfy I or D. |
| I — required non-device integration | L2/L3 and applicable automated shared-application workflow: genuine authorization, production shared application path, protected same-device master adapter and durable production storage. Repeat exposed remote entry paths through genuine local RPC where that boundary is under test. Read results independently after reopen; use reproducible barriers/fault points for races. Missing production integration remains a development gap, not deferred device testing. |
| D — separate runtime campaign | Installed shared application on Windows, macOS, Android, iPhone and iPad, in required master/client roles. Exercise English/Arabic, compact/expanded layouts, supported keyboard/touch entry and relevant navigation/lifecycle failures. Track emulator, simulator, physical-device and owner observations separately; no desktop/JVM result substitutes for native devices. |

All cases require I; S is supporting and D remains separately tracked. Use the
local portion of N0 plus N1/N2 (WAN unavailable, local master healthy), with no
central stack started for this specification. Cases identify additional N3–N7
variants. Same-device operation must use its protected adapter, not an invented
loopback transport. Device minima/architectures must be supplied by the approved
platform compatibility contract before a D run; the original quality plan §14
does not specify them. Record each actual OS/minimum OS and role, never guess.

## Public-contract needs before wiring

1. Identify the supported shared-application entry and durable read/result
   contract for actual goods terms and an absent allocation. Specify how an
   optional documentary PO reference differs from an approved line mapping. No
   field names, defaults, new endpoints or status enum names are prescribed here.
2. Identify authoritative identity/revision outputs, the current-policy boundary,
   authorized operation lookup and independent invoice/ledger reads. Populate the
   binding record in the fixture before evaluating assertions.
3. Document which supported states distinguish recorded claim, unmatched/variance,
   approved amount and settlement, and how local supplier-reference normalization
   is versioned. The tests require the distinction, not an invented payable/tax
   recognition policy or a normalization algorithm.
4. Identify the existing conforming PO-entry path and any supported retained
   request/snapshot versions. Compatibility must preserve their genuine semantics,
   not an invented legacy shape or a migration default that fabricates actual terms.
5. Identify supported consistent local backup/recovery and profile-specific fault
   controls. Absence of an adapter or observation point is a named verification
   gap, not evidence of a pass or a reason to weaken the oracle.

These are contract-binding needs, not unresolved permission to save a discrepancy:
purchasing §5 explicitly requires preserving the supplier's claim. No owner
decision is needed to replace that requirement with an automatic PO substitution.

## Freeze and evidence

The content digests in `source-manifest.json` freeze this version's README, cases
and fixtures before execution. A correction requires a separately versioned
requirements rationale; retain this version and any earlier result.

Record results separately per case/variant/profile: frozen version, tested source
revision, schema/protocol/configuration versions, actual fixture bindings,
prerequisites, unchanged steps, observed documents/ledgers/revisions, fault schedule,
evidence references and PASS/FAIL/BLOCKED/NOT RUN. Missing identity bindings or a
mocked required boundary cannot pass. No execution outcome is claimed here.

The owner device directive separates implementation closure from runtime/owner
acceptance; it does not waive required non-device integration or known defects.
