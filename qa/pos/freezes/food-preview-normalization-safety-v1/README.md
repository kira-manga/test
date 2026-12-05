# FOOD preview normalization safety v1

Status: **FROZEN / NOT_RUN**. Four focused cases specify 23 finite variants for
fresh selection-preview JSON formatting, strict syntax/UTF-8, preserved values and
unchanged canonical decode/storage. No implementation or executable tests belong
here. Original FAR/FQP expectations remain unchanged.

Only legal JSON formatting whitespace may map a valid request to its exact existing
typed canonical bytes. Never repair invalid tokens/UTF-8, remove unknown fields,
invent missing fields, change strings/list order/numeric values, sanitize controls,
clip notes or trim oversized input into acceptance. SHA-256 uses canonical payload
bytes; normalization grants no saved-work, price or permission authority.

- [cases.md](cases.md): exact actions/oracles and public requirement mapping.
- [fixtures.json](fixtures.json): typed bases, raw token/hex transforms and NOT_RUN records.
- [freeze.json](freeze.json): public input hashes and immutable specification manifest.

Common/public safety wiring is bounded evidence. Genuine Master/persistence/RPC/
native/storage acceptance remains UNBOUND until exercised. Historical formatting-
only acceptance/refusal was not supplied and stays UNBOUND; no prior default is
invented. Canonical saved/history bytes and operation identities must be preserved.
Artifact checks are not application tests. Central remains deferred.

Preserve v1. Corrections require independently derived separate versions/rationale.
The SHA-256 of exact freeze.json bytes identifies the freeze; it does not hash
itself. Execution/ownership/isolation attribution stays local.
