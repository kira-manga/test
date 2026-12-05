# Protected return-rights documentary presentation

The shared Catalog and Setup workflows provide navigation to the protected
current return-rights policy. The link is offered only when the installed read
exists and the current client permission hint permits `CATALOG_ACTIVATE` /
`ADMINISTER`. A hint does not grant authority: every selected page uses the real
Master read from [the activation contract](LOCAL-RETURN-RIGHTS-ACTIVATION.md).
Current-policy permission hints use the actual branch ID target; direct
historical hints use the exact publication ID. Proper target-scoped grants and
denials must not be ignored or broadened into untargeted authority.

Current navigation uses `RETURN_RIGHTS_CURRENT`, with the actual company ID,
no parent or revision. Direct historical navigation uses
`RETURN_RIGHTS_PUBLICATION`, with the publication UUID and no parent or revision.
Only Catalog and Setup support these documentary selectors. Search, pagination
and price-preview selectors must be empty; invalid mixed selectors are refused.
No arbitrary publication UUID or cached grant can bypass the protected read.
The current company-ID selector maps to `CURRENT` / null on the wire; historical
selectors map to `PUBLICATION` / the requested UUID. Invalid selectors yield
`INVALID_INPUT`; malformed/mismatched responses yield `UNAVAILABLE`, never a
published page. The activation contract defines the exact read-result fields.

`ABSENT` shows that no retained policy was found, not a universal return denial.
`SOURCE_UNAVAILABLE` shows unavailable documentary evidence, not absence. Neither
exposes policy terms or activation attribution. A published response must have
the exact current branch scope; a historical response must also match the
requested publication UUID. Mismatches and malformed responses are refused.

A published page retains the English and Arabic continuing-rights notices
literally, the original documentary source URI/access date, policy/publication
IDs and company revision. It labels the local revision and operation/actor/time
as belonging to that original activation, not as today's current revision when
viewing history. It presents every category/reason rule, its treatment, nullable
periods and specific exception basis without converting any of them into actual
sale eligibility. It creates no action form, signing, activation, refund, stock,
entitlement or customer-delivery evidence. Missing qualification facts remain
pending under the separate return workflow.
The selected locale displays its corresponding notice; both original literals
remain in the shared page for locale switching. Jurisdiction and original
permission-policy revision are visible supplemental attribution. Signing-key ID
and body digest are validated source bindings, not required signature-approval
controls or display fields. Unrelated catalog signing/editing cards are hidden
while the documentary selector is open.

Session replacement/revocation/cancellation must use the existing shared
credential-lease checks before and after the Master read. Read-only UI coverage
is separate from genuine Master authorization, persistence, native trust, restart
and admitted RPC acceptance; controlled replies cannot establish those layers.
An ended/replaced lease yields `SESSION_ENDED` without a page; cancellation
propagates without publishing a page. Missing installed support remains
`NOT_IMPLEMENTED`, not a fabricated absent policy.

Authority: original company-policy §5, operational §8.1, RET-01/09/10/11/12/13,
CFG-05/06; the publication and activation contracts retain the full boundaries.
