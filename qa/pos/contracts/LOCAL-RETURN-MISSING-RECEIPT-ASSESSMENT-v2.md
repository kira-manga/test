# Missing-receipt return assessment — public behavior clarification v2

Proposed additive clarification for #53/#51. This preserves the original remedy,
claim and security requirements; it does not enable receiptless acceptance or
create qualified rights. Earlier frozen specifications and results remain intact.

## Request and compatibility

The existing local `sales.return.case.write` / `QUALIFY` request retains its case
ID and exact expected case revision. Its entitlement expectation may be omitted
when no entitlement revision has been observed. The canonical wire form omits
`expectedEntitlementRevision`; its decoded value is null, not revision zero or
an invented entitlement. Explicit JSON null is noncanonical and refused. Existing non-null request encodings,
command identities, normalized bodies and stored events remain compatible. Old
Masters may fail closed on newly omitted-field requests; this does not promise
mixed-version support for the new form.

The canonical JSON field order for QUALIFY is `type` (literal `QUALIFY`),
`caseId` (canonical lowercase UUID string), `expectedCaseRevision` (nonnegative
64-bit integer), followed by `expectedEntitlementRevision` (nonnegative 64-bit
integer) only when supplied. Unknown fields, noncanonical ordering/spacing or
invalid scalar types are refused by the canonical command decoder.

A missing expectation is information about the request, not proof that the sale,
receipt or entitlement is absent. Only the Master can establish actual absence
under its protected transaction. Existing legacy non-null requests remain subject
to their established behavior; their unused caller expectation is not recorded as
an observed entitlement when no genuine original exists.

## Authoritative outcome

- Current case ownership, permission/session/device/master authority and the exact
  expected case revision remain mandatory. A missing binding still refuses
  `RECEIPT_BINDING_REQUIRED`.
- With a binding and genuine proved absence of the original receipt, a request
  without an entitlement expectation records `ASSESSMENT_PENDING` / `PENDING`,
  reason `ORIGINAL_RECEIPT_REQUIRED`, review `EVIDENCE_OR_POLICY_REVIEW`.
  The expected and observed entitlement revisions and entitlement BEFORE digest
  remain absent. No entitlement row/witness, eligibility, expiry, accepted return,
  stock, payment, refund, physical action or entitlement effect is created.
- With a genuine original receipt/entitlement present, a missing expectation must
  refuse `REVISION_CONFLICT`, preserving the case and all business effects.
  A supplied stale revision likewise refuses. A supplied correct revision retains
  existing source-dependent qualification; missing qualification authority stays
  pending with `QUALIFICATION_SOURCE_REQUIRED`.
- Partial or corrupt original evidence must fail rather than becoming proved
  absence. Concurrent case/original changes are checked by the actual Master
  transaction; null is never an authorization or concurrency bypass.

## Shared application behavior

An authorized pending case with a binding may offer a clearly labelled pending
assessment when the optional receipt lookup returns NotAvailable. The form omits
an entitlement revision. A failed/denied/unavailable lookup never proves absence,
erases successful case reads, enables acceptance or changes the requested remedy.
Fresh submission revalidates the case and current access; any omitted revision is
still independently checked by the Master. If a receipt is observed before
submission, a missing/stale expectation is refused, not silently filled in.
A session-ended response retires the workflow; cancellation propagates.

Existing receipt-backed forms keep the observed revision. ACCEPT continues to
require a genuine eligible decision and exact case/claim/entitlement revisions.
Original bodies/operation identities remain immutable across retry and recovery.
Native original-history recovery must close the exact stored producer/result/
effects/resources and authentic BEFORE originals or proved absence; null alone
never authenticates history or permits current disclosure.

## Required verification

Independently frozen request compatibility, absent/present/stale/original-corrupt,
case-CAS/ownership/authorization, unchanged-business-effects, client-form/submission,
retry/restart and authentic history cases are required. Separate value/codec checks
from production persistence and actual admitted RPC. Untested native/platform,
physical and owner acceptance remain unverified; central work remains held.

Requirement sources: original POS_OPERATIONAL_SPECIFICATION §8.1;
POS_COMPANY_POLICIES_AND_CATALOG §5; RET-01/02/09/11/12/13 and applicable local
security, concurrency, persistence and recovery gates. This clarification makes an
existing pending outcome reachable without fabricating missing revision evidence.
