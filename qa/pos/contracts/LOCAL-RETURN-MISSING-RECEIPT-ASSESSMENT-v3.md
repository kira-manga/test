# Missing-receipt return assessment — public behavior clarification v3

Compatibility correction to the v2 clarification for #53/#51. The original
POS_DOMAIN_AND_CONTRACT_BLUEPRINT §2.1 requires revisions to be decimal JSON
strings, not numeric tokens. The v2 numeric examples conflict with that original
requirement and must not change existing wire/storage formats. Preserve the v2
specification and its failed evidence; derive a separate corrected test version.

This additive clarification preserves the original remedy,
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
`caseId` (canonical lowercase UUID string), `expectedCaseRevision` (a canonical
nonnegative decimal JSON string in the signed-64 range), followed by
`expectedEntitlementRevision` (the same decimal-string type) only when supplied.
For example, the omitted form is:

```json
{"type":"QUALIFY","caseId":"c1530000-0000-4000-8000-000000000001","expectedCaseRevision":"11"}
```

The supplied form appends `"expectedEntitlementRevision":"7"`; supplied zero is
`"0"`, not null or an omission sentinel. The maximum is
`"9223372036854775807"`, retained exactly. Only `"0"` or an unsigned sequence
beginning with 1–9 is canonical. Negative, leading-zero, plus-sign, exponent,
fractional, empty or out-of-range strings are refused. Numeric JSON tokens,
unknown/duplicate fields, noncanonical ordering/spacing and invalid scalar types
are refused. Explicit JSON null is never the omitted form. All existing nonnull
command bodies continue to use decimal strings; this is not a new wire version.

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

Requirement sources: original POS_DOMAIN_AND_CONTRACT_BLUEPRINT §2.1;
POS_OPERATIONAL_SPECIFICATION §8.1;
POS_COMPANY_POLICIES_AND_CATALOG §5; RET-01/02/09/11/12/13 and applicable local
security, concurrency, persistence and recovery gates. This clarification makes an
existing pending outcome reachable without fabricating missing revision evidence.
