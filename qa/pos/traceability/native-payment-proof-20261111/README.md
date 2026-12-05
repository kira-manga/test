# Existing native-payment original proof scope — 11 November 2026

Production source `99e8ba9e74b41406871d398193aaeaac1adac71d` reuses the existing private financial-original traversal
for one normalized retail-payment `verifyExisting` call on the same real writer
loan. The actual complete fact/slot/application readers and every original lookup,
identity/hash/write/native-provenance comparison and current read remain. Each
top-level reader drains required ancestry before returning; the scope clears on
normal, false and exceptional exit. Existing cumulative 4,096-original/64-MiB
bounds remain. Plain payment/refund paths and the existing collection-instruction
API remain. No format, authority, custody, frozen executor/assertion or original
unsplit shared 30,000-ms native work budget changed.

The [collected source355 diagnostic](../original-finalization-sample-20261111/README.md)
identified sampled work in this repeated existing-original verification path.
This implementation has no measured speedup or proven native workflow fix.

[Actual local checks](check-results.json): **1,652 passed, two explicit namespace
skips, zero failures/errors** (585 sales; 1,067 database passed). Android and both
iOS sales klibs compiled. This invocation accidentally used the repository-root
Gradle 9.6.1 wrapper; the record preserves that fact. Subsequent DEX and [signed
pair/fatal lint](package-check-results.json) use the POS-pinned Gradle 9.7.0 wrapper.
The [exact pair](apk-pair.json) uses the original retained source51 executor
with its original SHA-256 and separate source provenance. A rebuilt executor had
identical uncompressed entries but different container bytes and was [rejected](rejected-rebuilt-executor.json)
before any native dispatch; the rejected snapshot is recorded, not erased.
No tests or acceptance expectations were edited or authored for this change.

One [Android run42962802720](https://github.com/kira-manga/test/actions/runs/42962802720)
and one [Apple stock regression run42962810727](https://github.com/kira-manga/test/actions/runs/42962810727)
are [bound to the source/snapshot](native-dispatch.json). [Apple results](apple-native-results.json):
**562 existing simulator methods passed**, zero failures/errors/skips; all74
manifest entries and75 checksums verified. These cover stock regressions only.
[Android results](android-native-results.json): **FAILED**, one method started,
zero completed. Genuine native cash publication was adopted; C1/C2 protected
economics matched; successful capture became a durable original, the same-ID
import result was recovered without replacement dispatch, and financial
application returned `RECORDED`. Finalization remained `DISPATCH_PENDING` before
signal9. Finalization outcome, final native close and cold reopens are unobserved;
there are no cleanup entries. Neither exit cause nor rollback is established.
Preserve these known originals/application and unresolved finalization identities,
plus all earlier unknown originals.

One diagnostic-only [run42965755534](https://github.com/kira-manga/test/actions/runs/42965755534)
is [bound](finalization-sample-dispatch.json) to the same source99 application,
exact retained source51 executor and snapshot991. It samples managed stacks for
five seconds only when the exact synthetic finalization is pending, with the
original unsplit shared30,000-ms budget and all frozen assertions unchanged.
**FAILED**, one started/zero completed; original/application recorded, finalization
unobserved before signal9. [Collected managed sample and limits](../payment-finalization-sample-20261111/README.md). No further same-condition run is planned.
Implementer inspection is not independent source/semantic qualification. Whole
financial/platform/Epic and owner acceptance remain open. The auxiliary repository
stays **PUBLIC** under the owner's latest instruction.
