# Bounded stock resource-alias verification — 10 November 2026

The complete stock/commerce producer proves resource membership in both directions:
every stock-derived alias and independently derived commerce companion is present
exactly once, and every retained resource belongs to the complete stock projection
or exact companion. Earlier code scanned the full original for each forward alias
and scanned the full stock alias projection for each reverse member.

Production now processes each direction in batches of at most **16 selected
resource identities**. Forward membership counts saturate at two, preserving exact
duplicate detection without overflow. Missing membership retains
`STORAGE_INCONSISTENT`; duplicate membership retains `MALFORMED`. Required aliases
retain their observation order within each batch. Every retained frame, stock
row/source/action alias and full stock/commerce verification still runs. Reverse
closure still refuses every unexplained retained member. Repeated derived aliases
share only their current batch; none supplies reusable membership authority.

The companion remains the producer's independently derived finite set. No
whole-stock alias set, command-wide row limit, retained proof, current-row cache,
accepting default, native budget, format, schema or frozen expectation changes.
The single-resource helper retains the same exact checks.

The forward-only source `612c7e92` passed1,835 existing JVM methods
(183 inventory,585 sales,1,067 database), with two explicit database namespace
skips and zero failures/errors. Android and both iOS klib targets compiled.
[Exact commands, source and XML hashes](forward-check-results.json).
That source mapped a duplicate forward alias to `STORAGE_INCONSISTENT`; the
subsequent full increment restores the predecessor's `MALFORMED` duplicate reason.
The final bidirectional source `8998b875` independently passed the same **1,835
existing JVM methods**, two explicit namespace skips, zero failures/errors, plus
Android and both iOS klib compilation. [Exact commands and XML hashes](check-results.json).
No tests, fixtures or assertions were edited.

Clean-source signed app/executor packaging and fatal lint also passed.
[Packaging checks](package-check-results.json), [app metadata](package-metadata.json)
and [exact signed pair](apk-pair.json) bind source `8998b875`. App SHA256 is
`8875d13ef776939b333a52b8eca2ef4fcf5c83b438960446bdc8cc97195bc239`;
the executor remains byte-identical to its predecessor
(`3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240`).

One changed-source [Android API35/AOT run42902567642](https://github.com/kira-manga/test/actions/runs/42902567642)
and [Apple stock regression run42902576737](https://github.com/kira-manga/test/actions/runs/42902576737)
were dispatched from auxiliary snapshot `bc7a14e8` with that exact source/pair.
[Dispatch identities and unchanged boundaries](native-dispatches.json).
Android completed one supporting-baseline method with **one failure**: Start
returned `DEFERRED` after native acquisition entered/returned, with no durable
Start acknowledgment. Native owner cleanup was confirmed. The unchanged executor
does not project the deferred reason; timing alone does not establish its cause.
[Actual Android outcome and evidence hashes](android-native-results.json).
Every earlier unknown remains unresolved; no financial-method or whole COS-001 pass.

Apple passed **562 existing inventory/sales iOS Simulator methods** (152 inventory,
410 sales), zero failures/errors/skips. All74 manifest/75 checksum entries matched.
[Actual Apple results and XML hashes](apple-native-results.json).
This is common-test native execution, not installed identity/custody/setup or owner
acceptance. Neither run executes the later exact kernel-affinity correction.

The preceding [native direct-source run](../stock-direct-source-batch-20261110/android-native-results.json)
returned stock and complete handler preparation, then ended with signal9 before
native acquisition, a Start reply or confirmed cleanup. No financial method
completed. Every previous unresolved original remains unknown. Resource batching
is a changed implementation condition, not grounds to retry that source unchanged
or extend, renew or split the original shared30,000-ms budget. Native execution,
required review, full platform composition and owner acceptance remain open.
