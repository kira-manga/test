# Original retail commercial promise: model compatibility boundary

This documents the original promise and captured-descriptor JSON boundary used by
#53. It does not specify a complete signed SKU, signing ceremony, quote transaction,
legal qualification, database migration or platform acceptance.

The literal-only original promise's ordered members are `policyId`,
`policyRevision`, `categoryCode`, `englishTerms`, `arabicTerms`. The captured
descriptor's ordered members are `policyId`, `policyRevision`, `categoryCode`,
`promiseDigest`. UUIDs are canonical lowercase JSON strings; revisions are
canonical nonnegative decimal JSON strings. `promiseDigest` is a lowercase
64-character hexadecimal JSON string. Category and bilingual terms are preserved
literally under their existing validation rules.

Canonical model output is compact UTF-8 JSON: no whitespace between tokens,
ordinary non-control Unicode characters unescaped, and JSON escaping of quotes,
backslashes and control characters. No new null member is appended to a
literal-only promise or descriptor.

The optional extension appends, in order, `changeOfMindReceiptWindowDays`,
`defectiveReceiptWindowDays`, `defectiveResolutionDays`. Only specified members
are emitted, as canonical JSON integer scalars. Change-of-mind days are at least
14; defect window/resolution are paired, at least 30 and from 1 through 7
respectively. The upper day scalar is 2147483647. Missing authoring values stay
unknown. Terms are not parsed to manufacture periods.

The existing promise descriptor binds SHA-256 of the UTF-8 bytes consisting of
the exact prefix `ukkera.retail-return-promise/v1` plus one LF, followed by the
canonical original promise JSON. Its identity, category and specified days are
copied from that same original promise. Digest syntax alone is not trust. New
fields change the bound bytes only when specified; literal-only model bytes and
their existing digest must remain unchanged.

Model-level legacy-format goldens can verify this boundary independently. They
are not authentic native signatures or complete signed-host/quote goldens and
cannot establish original authority, persistent capture, retry, restart or
restore. Those wider requirements remain separate and unverified.

Requirements: original company policy §5, operational specification §8.1,
domain blueprint §§2.1, 4.3 and 10; RET-13. Existing boundary references:
`LocalRetailReturnPromiseV1`, `LocalSalesReturnPromiseDescriptorV2`,
`LocalConfigurationContract.kt`, `LocalSalesWire.kt`, `Identifiers.kt`, `Digest.kt`.
