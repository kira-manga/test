# Retain the actual completed stock producer inspection — 11 November 2026

Source `ec18aa3d` removes one duplicate full immutable-producer traversal within
`requireRelationalProducer`. Previously `read.original` fully qualified the actual
producer and its ancestry, discarded that inspection, checked direct sources,
then the caller repeated the entire complete traversal to obtain an inspection.
The new internal helper retains the exact first normally completed inspection,
performs the same complete direct-source checks and full expected-vs-actual
identity/journal-hash/normalized/result comparison, then returns that inspection.

The inspection remains literal projection DATA, with no authority or supplied
producer-pass API. It is created by the actual native-owner original read on the
same active loan. No proof crosses calls or loans. Current rows, literal selected
writes, claims, ranges, employee/session/device/policy authorization and all native
lifetime/deadline checks remain. The prior [per-projection scope](../stock-projection-producer-proof-20261111/README.md)
is included. No stored format, native custody, frozen executor/assertion or original
unsplit shared 30,000-ms native budget change. Source-observed repeated work is
removed; no controlled performance result, exit cause or native financial fix is
inferred before execution.

[Exact-source checks](check-results.json): **1,835 JVM methods passed**, two explicit
namespace skips, zero failures/errors. Inventory 183; sales 585; database 1,067 plus
two skips. Android and both iOS inventory targets compiled. Existing tests and
frozen expectations were unchanged. [Implementer review](implementer-self-review.json)
is not independent source/semantic qualification; that requirement remains open.

[Clean signed pair/fatal lint](package-check-results.json) passed.
[Exact pair](apk-pair.json), [application](package-metadata.json) and
[executor metadata](executor-metadata.json) bind clean source/signer.
Application SHA-256: `f95f7def4060c48528d4ab485f2db925738aa0fb1dc279d5684f494dc150d6df`.
Frozen executor SHA-256: `3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240` (unchanged).

[Android run42951088557](https://github.com/kira-manga/test/actions/runs/42951088557)
and [Apple stock simulator run42951096176](https://github.com/kira-manga/test/actions/runs/42951096176)
are collected at exact snapshot `85cadc29`. [Android results](android-native-results.json)
verify the exact application/executor bytes, signer and provenance. One method
started, zero completed. The run observed durable successful capture/import,
same-ID original recovery, matching C1/C2 protected economics and financial
application `RECORDED`. Its existing Applied and COVERED/reservation assertions
passed before finalization dispatch. The process exited with signal9 afterward;
finalization reply/outcome, final native close and cold reopens were not observed.
**The case failed.** No exit cause, rollback, safe recovery or controlled speedup
is established. Preserve this original/application and unresolved finalization
identity, plus all earlier unknown originals. [Collected signed pair](https://github.com/kira-manga/test/actions/runs/42951088557/artifacts/13826380146)
is for synthetic diagnostics. [Apple results](apple-native-results.json) passed
**562 existing stock simulator methods**, zero failures/errors/skips; all 74
manifest and 75 checksum entries matched. These do not qualify native custody,
setup, the financial-original workflow, complete platforms or owner acceptance.

The preceding [ASCII-source Android result](../stock-frame-ascii-20261111/android-native-results.json)
observed durable native capture/import, same-ID result recovery and financial
application `RECORDED`, then exited with signal9 after finalization dispatch.
Finalization, final native close and cold reopens remain unobserved. Preserve its
known original/application and unresolved finalization identity, plus every earlier
unknown original. The case failed with zero completed methods. Complete native
financial workflow, remaining platform production composition, Epic completion and
owner acceptance remain open.
