# Direct canonical ASCII stock-frame conversion — 11 November 2026

Production `1bc40eba` removes strict charset-converter setup for already-checked
ASCII metadata in the existing stock-frame codec. The writer maps code units
0–127 directly to their identical UTF-8 bytes. Every non-ASCII code unit still
uses the original strict encoder, including malformed-surrogate refusal. The
reader maps only nonnegative bytes, exactly ASCII 0–127, directly to scalars;
every high-bit byte still uses the original strict UTF-8 decoder.

NUL refusal, byte-length checks, cursor behavior, tags and downstream validators
remain. No normalization, new format, hashing algorithm, authority/custody, native
clock, frozen executor/assertion or original unsplit shared 30,000-ms native work
budget change is introduced. This removes observed conversion machinery from the
[predecessor sample](../payment-stock-method-sample-20261111/README.md); no measured
new native improvement or exit cause is inferred from source alone.

[Existing exact-source checks](check-results.json) executed 1,837 JVM methods:
**1,835 passed**, two explicit namespace skips, zero failures/errors. Inventory:
183 passed; sales: 585 passed; database: 1,067 passed plus two skips. The changed
database module compiled for Android, iOS arm64 and iOS Simulator arm64. Tests,
frozen inputs/assertions and executor source were not changed. These inherited
checks are not dedicated independent UTF-8 byte/negative qualification.
[Implementer self-review](implementer-self-review.json) is explicitly not independent;
required independent source/byte qualification remains open.

[Signed application/fatal lint and executor packaging](package-check-results.json)
passed. [The exact pair](apk-pair.json), [application metadata](package-metadata.json)
and [executor metadata](executor-metadata.json) bind clean source and signer.
Application SHA-256: `b82fb982105703d2910073070ff664e5a00d12fd3b52021b5f4b9f8e312fba8b`.
The frozen executor remains `3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240`.

[Android run42945521251](https://github.com/kira-manga/test/actions/runs/42945521251)
and [Apple simulator run42945528804](https://github.com/kira-manga/test/actions/runs/42945528804)
are collected at exact snapshot `2f8b17e2`. [Android results](android-native-results.json)
verify the exact app/executor bytes, signer and provenance. One method started,
zero completed. Start and genuine native publication adoption returned; the C1
protected economic checkpoint matched. Successful capture was then observed as a
real durable original fact, the same-ID imported result was recovered without a
replacement RecordOriginal dispatch, and C2 protected economics matched. Financial
application returned `RECORDED` and passed its existing result assertions before
finalization dispatch. The process later exited with signal9. Finalization outcome,
final native close and subsequent cold reopens were not observed. **The case failed.**
No exit cause, rollback or safe recovery is established. Preserve the known original
and application plus the unresolved finalization identity and all earlier unknown
originals. [Exact signed pair](https://github.com/kira-manga/test/actions/runs/42945521251/artifacts/13823516639)
is retained for synthetic diagnostics, not a passing complete workflow.

[Apple results](apple-native-results.json) verify all74 manifest/75 checksum entries
and **562 existing stock simulator methods passed**, zero failures/errors/skips.
This is not native custody, setup, complete financial workflow or owner acceptance.
[Bounded dispatches](native-dispatches.json) remain the historical one-run plan.

The preceding `a76724d4` [Android result](../payment-reservation-producer-proof-20261111/android-native-results.json)
recorded Start and genuine native instruction adoption, then ended with signal9;
capture, durable financial outcome and final cleanup were not observed. Preserve
that original and every earlier unknown original. Complete native financial
workflow, remaining platform production composition, Epic completion and owner
acceptance remain open.
