# Stock direct-source batching — 10 November 2026

Production `0833f397` removes repeated full predecessor qualification for each
individual source frame in one current stock original. It processes actual source
frames in batches of at most **16 frames / 1 MiB payload**, grouping only by the
complete immutable producer identity. Each group reads the actual predecessor,
checks every selected literal write exactly once during one complete stream, and
fully qualifies the stock and commerce producer. Exact repeated observations are
allowed; contradictory duplicates, duplicate producer writes and missing selected
writes refuse. Every required nonstock source callback still runs.

An oversized individual frame retains its original envelope as a singleton; this
adds no command-wide row or size refusal. All generation/schema/payload/digest,
scope, identity, earlier-sequence, legacy and source checks remain. No proof or
source survives the call. Native budget, wire/schema formats, tests, fixtures,
assertions and frozen expectations are unchanged. This source also includes the
[separate ordinary payment-mismatch proof](../food-payment-value-mismatch-original-20261110/README.md),
which still needs focused independent qualification and review.

At this clean revision the existing JVM selection passed **1,835 methods**:
183 inventory, 585 sales, 1,067 database; two explicit database namespace skips,
zero failures/errors. Android and both iOS device/simulator klib compilation
passed. [Commands, counts and XML hashes](check-results.json). These are regression
and compilation results, not native or independent acceptance.

Clean-source signed app/executor packaging and fatal lint passed. The executor
SHA-256 remains `3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240`.
[App metadata](package-metadata.json), [executor metadata](executor-metadata.json),
[exact pair](apk-pair.json) and [packaging checks](package-check-results.json)
bind source, signer, sizes and hashes. Signing material remains private.

The single changed-source API35/x86_64/AOT Android attempt
[42894356180](https://github.com/kira-manga/test/actions/runs/42894356180) ended
with signal9: **one method started, zero completed/passed**. Stock preparation
and the complete handler preparation returned, including requirement, vacancy,
observations, literal-stock and evidence sealing. No native acquisition, Start
reply or confirmed cleanup was observed. The original remains unresolved;
signal9 proves neither timeout nor rollback. Exact downloaded app/executor sizes
and hashes match the retained pair. [Actual result](android-native-results.json).

The same source passed **562 existing inventory/sales iOS Simulator methods**,
zero failures/errors/skips, in
[42894365795](https://github.com/kira-manga/test/actions/runs/42894365795).
All74 manifest and75 checksum entries matched. [Native execution](apple-native-results.json).
This does not qualify the installed app, native custody/signing, physical devices,
full financial/restart workflow or later resource-alias batching.

Both used auxiliary snapshot `1ea6ca0a824b4de6ec55bae811c0da46f3a29121`, primary
source `0833f397f8d7e160f2acb553f0ca4b94d1adf658`.
[Dispatch binding](native-dispatches.json).

The predecessor Android [42885266594](../commerce-original-write-stream-20261110/android-native-results.json)
ended with signal9 after stock-preparation entry, without a Start reply or
confirmed cleanup. That original and earlier unresolved originals remain unknown.
Signal9 proves neither timeout nor rollback. No unchanged retry, budget extension,
renewal or split was performed. Full native financial/restart behavior, custody,
platform composition, required review and owner acceptance remain open.
