# Original return-promise model compatibility — frozen follow-up v1

Status: `CANDIDATE_FROZEN`; application execution: `NOT RUN`.

This separate profile derives four exact model-level vectors from the assigned
[model contract](../../../contracts/LOCAL-RETAIL-RETURN-PROMISE.md) and the original
frozen `F-BASE` fixture. It supplies compact UTF-8 original-promise JSON, captured
descriptor JSON and the domain-prefixed SHA-256 digest at revisions `"5"` and
`"9007199254740993"`, with either absent periods or explicit `45`/`60`/`3`.

The complete strings and hashes are in [goldens.json](goldens.json). The frozen
assertions are in [cases.md](cases.md), citations in
[source-manifest.json](source-manifest.json), and artifact hashes in
[freeze.json](freeze.json). Every original v1 file remains preserved. This profile
has its own freeze and does not revise v1's inputs, cases or expected results.

## Exact model boundary

Promise base order is `policyId`, `policyRevision`, `categoryCode`, `englishTerms`,
`arabicTerms`. Descriptor base order is `policyId`, `policyRevision`,
`categoryCode`, `promiseDigest`. Specified fields append to each model in order:
`changeOfMindReceiptWindowDays`, `defectiveReceiptWindowDays`,
`defectiveResolutionDays`. The literal-only models contain no new null members.

`F-BASE` identity/category/terms map directly to those existing model slots.
Organization/company/branch fixture context is outside these model JSON objects.
Ordinary Arabic Unicode is emitted literally, with no Unicode normalization.
Canonical output is compact and has no trailing newline. Revisions are JSON
strings and specified days are JSON integer scalars.

The digest is SHA-256 over the exact UTF-8 prefix
`ukkera.retail-return-promise/v1` followed by one LF, then canonical original
promise JSON. Descriptor data and days come from that same original. The corpus
records the prefix's exact UTF-8 hex and byte counts to prevent a newline, encoding
or bare-JSON hash substitution.

## Scope and unresolved requirements

These are independent legacy-format model oracles. Whole signed SKU bytes,
native signature/authority, original signing ceremony and complete quote/host
compatibility remain `UNBOUND`. Model goldens do not establish persistent capture,
retry, restart, restore, legal eligibility, refund or platform/owner acceptance.
Legal cutoff, classification and actual original-sale/customer-receipt joins
remain the original v1 unresolved requirements.

The executor may wire these four exact assertions to production model
codec/descriptor paths. It must preserve the strings, member order, digest input,
scalar types and expected hashes. Wider claims need their own assigned contracts,
independent freezes and actual execution.
