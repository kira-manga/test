# Local supplier directory reference

Version 2 behavior contract for [#21](https://github.com/ukkera/kmp-apps/issues/21)
and its required production integration in
[#59](https://github.com/ukkera/kmp-apps/issues/59). This is a bounded addition to
[the supplier workflow](local-supplier-rpc-workflow-v1.md), not a claim that
purchasing, native integration or supplier administration is complete.

Source requirements: [domain blueprint](../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
§§2.1–2.3, 4.8, 5 and 10 require scoped supplier references, versioned string
normalization, atomic original command recovery and compatible contracts.

## Reference value

A supplier may have one optional directory reference, separate from its ID,
English/Arabic names, active state and invoice/item references. Absence means
**not recorded**; never manufacture a reference from another field.

The reference uses the existing `Code` contract: original string, normalized key
and `EXACT_V1` marker. The key equals the original string. Preserve leading zeros,
case, whitespace and accepted Unicode exactly; no trimming, numeric conversion,
case folding or implicit Unicode normalization. A present reference contains
1–256 UTF-16 code units with valid surrogate pairing. An empty editor value means
absence, whereas a nonempty whitespace value remains a literal reference.

This addition does not promise directory-wide or cross-branch uniqueness. It
does not add tax/contact data, supplier-item mappings or central publication.
Those existing requirements retain their separate scope.

## Write and compatibility behavior

- Version 2 creation accepts a present reference or explicit null.
- Version 2 updates are full-state, revision-checked supplier edits. A present
  reference sets/replaces it; explicit null clears it. The edit form preloads
  the actual current value so an ordinary names-only edit preserves it.
- Existing version 1 supplier requests, replies and stored originals retain
  their exact format. A version 1 names/active update preserves any existing
  reference from the genuine prior supplier record; omission is not a clear.
- Existing version 1 records remain readable without rewrite and have no
  recorded reference. New supplier records use an explicit compatible version;
  unknown or mismatched schemas refuse rather than discard information.
- Reusing an operation identity with changed reference content is not a new
  edit. Normal original-payload conflict and idempotency rules apply. Retained
  original results keep their original reference, even after later edits/clear.
- Cold history reconstructs the exact original result and effects from original
  inputs and genuine prior records, not today's directory. Missing/corrupt
  evidence does not become an accepting absent reference or empty history.

## Master authority and effects

The existing current employee/session/device/policy, branch scope and delegated
supplier-administration checks remain authoritative. Reads and original-result
release retain their existing permissions; a reference or UI hint grants none.
Expected storage revision, original actor, semantic request identity, aggregate
revision, result, audit and outbox remain one authoritative transaction.

A rejected, stale or unauthorized edit has no supplier/stock/payable/cash effect.
Successful reference edits change only the supplier directory and their normal
documentary result/audit/outbox; they do not alter invoices or make a payment.
Revocation, lost replies and restart retain the ordinary original-only recovery
rules, not new requests or invented rollback.

## RPC and shared application

Add supplier-only version 2 command/read/result contracts alongside version 1.
Restrict them to the existing `SUPPLIERS` workflow and genuine admitted RPC;
do not broaden warehouse, catalog, financial or other profiles. Existing opaque
RPC envelopes need no new transport or parallel authorization engine.

Select a supported version before a request. New reference-editing forms require
the version 2 command/read capability; denial, failure, malformed response or
missing support must not trigger a names-only fallback write. Pending version 1
and version 2 requests retain their original form/command/payload for recovery.

Shared English/Arabic forms and current detail/original-result views show the
reference as a separately labeled value. Do not relabel a current value as an
original result. Current-page supplier filtering may match the exact reference
key alongside the existing name search; it must not claim a complete directory
index, uniqueness check or cross-branch search.

Version 2 pages retain the requested 1–50 row limit as a maximum. A page may be
shorter to fit its bounded RPC payload, but each emitted row keeps its complete
names/reference. Continuation resumes after the last emitted ID without skipping
unreturned rows. Valid long/escaped values must remain browsable and complete in
detail; an overlarge response must not become truncated data or an empty success.
Version 1 page shapes and limits remain unchanged.

## Verification boundary

Freeze requirements-derived compatibility and behavior cases before execution.
Cover exact values and limits, set/preserve/clear, strict old formats, original
recovery, CAS/revocation/no-effects, restricted RPC and shared presentation.
Meaningful non-device production integration remains required. Controlled ports,
codec tests and compilation alone do not prove native storage, current Master
authority, admitted RPC or actual close/reopen. Device/owner execution remains
in #63/#61; central implementation and verification remain held.
