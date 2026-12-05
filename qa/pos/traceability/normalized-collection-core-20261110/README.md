# Exact normalized collection-core comparison — 10 November 2026

Production `80d30efa` fixes the shared V3 physical-outcome collection comparison.
The predecessor native run [42909365613](https://github.com/kira-manga/test/actions/runs/42909365613)
returned native acquisition and entered Start commit, then reported
`SalesRuleViolation` from `RetailStockRequirements.allocations`, reached through
`sameCollectionCore` and `requireRetailPaymentStartEffectsV3`. This collection
has normalized demand, whose legacy allocation getter deliberately refuses.
No commit return, durable Start reply or final cleanup was observed; its original
and all earlier unknown originals remain unresolved. The [exact failed source,
signed pair, exception boundary and observation](../android-physical-kernel-affinity-20261110/android-native-results.json)
remain preserved. Signal9 alone proves neither a timeout nor rollback.

The comparison now first requires identical stock representations. Normalized
collections compare their entire ordered `normalizedLines` lists, including
portion, SKU, warehouse and exact quantity. Legacy collections retain their exact
ordered allocation-list equality. Mixed profiles refuse. Every other existing
immutable collection-field check remains. The normalized getter does not create
or substitute an allocation, reservation, stock proof, permission or native owner.
No schema, persisted/signed/wire format, command identity, constructor/default,
assertion, frozen fixture or original unsplit shared30,000-ms native work budget
changes.

[Exact existing-regression commands, counts and XML hashes](check-results.json)
record the clean source and affected Android/iOS compilation. These results do
not claim a dedicated independent negative-case qualification or source review.
Exact-source packaging and native results are recorded separately; no whole
COS-001, platform/Epic completion or owner acceptance is established.

Signed app/executor packaging and fatal lint passed at the same clean source.
[App provenance](package-metadata.json), [unchanged executor provenance](executor-metadata.json),
[exact pair](apk-pair.json) and [packaging checks](package-check-results.json)
record the actual files. App SHA-256 is
`c5a1ff04cd8c4543d323c7b1b5b7826b85fe2d0aeeedf96d7c42fac4ba7d2ab2`;
executor SHA-256 remains
`3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240`.
A separate DEX preparation task passed with bounded build resources before
ordinary pair packaging. This changes build admission only; there is no
native application budget change.

One changed-source Android API35/x86_64/AOT baseline is dispatched in
[42915474141](https://github.com/kira-manga/test/actions/runs/42915474141).
The existing Apple simulator inventory/sales regressions are dispatched once in
[42915481661](https://github.com/kira-manga/test/actions/runs/42915481661).
Both use auxiliary snapshot `5fb23f1b8b54399ec805946462cbd6b15f0dc049`
and primary source `80d30efa18fe030c2df3477c0d9aedc9a18a70e6`.
[Exact dispatches](native-dispatches.json) record the changed condition;
actual outcomes are collected. Android completed one supporting-baseline method
with **one failure, zero passes**: native acquisition and the Start commit call
returned, but Start returned `Deferred(STORAGE_UNCERTAIN)`. Final cleanup ran;
native close was not confirmed. The preceding normalized getter exception was
not reported. A commit-call return does not establish SQL commit or rollback;
this original and every previous unknown remain unresolved. Timing alone does
not establish the cause. [Actual Android outcome, phases and retained hashes](android-native-results.json).

Apple passed **562 existing inventory/sales iOS Simulator methods** (152 inventory,
410 sales), zero failures/errors/skips. All74 manifest entries and75 checksum
entries matched. [Actual Apple outcome and XML hashes](apple-native-results.json).
This is common-test native execution, not installed identity/custody/setup,
physical original, whole COS-001 or owner acceptance. Auxiliary visibility remains public
under the owner's latest instruction.
