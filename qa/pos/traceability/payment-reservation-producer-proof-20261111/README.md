# Producer sharing during one payment reservation read — 11 November 2026

Production `a76724d4` shares a normally completed immutable stock-producer
traversal only during ONE `observePaymentReservation` call. Every actual original
lookup and complete structural EOF read remains. Repeated producers must match
the complete retained identity, journal hash, normalized request and result.
Partial or failed traversals never enter the private completion map.

Each direct-source traversal still runs, including actual predecessor lookups,
scope/order comparisons, exact selected original writes and nonstock source
checks. Current records, claims, complete membership/ranges, availability, item
versions and resource observations are unchanged. Activation verification occurs
before the scope. The scope clears its private entries in `finally` on success,
failure or cancellation; nothing crosses a reservation read or active loan.

The private optimization retains at most 128 originals and 8 MiB of charged
bodies. Reaching either limit falls back to full proof; it adds no business/row
admission cap. Stored formats, native custody/currentness, frozen executor and
assertions, and the original unsplit shared 30,000-ms native budget are unchanged.

[Existing regressions](check-results.json) at the exact clean source executed
1,837 methods: **1,835 passed**, two explicit namespace skips, zero failures/errors.
Inventory: 183 passed; sales: 585 passed; database: 1,067 passed plus two skips.
Android and both iOS inventory targets compiled. No test/oracle was changed.
[Implementer self-review](implementer-self-review.json) found no skipped current
checks in its bounded scope; it is **not independent review**. Dedicated
independent source review and semantic qualification remain open.

[Signed application packaging/fatal lint and executor packaging](package-check-results.json)
passed. [The exact pair](apk-pair.json), [application metadata](package-metadata.json)
and [executor metadata](executor-metadata.json) bind clean source and signer.
Application SHA-256: `6336564932d24ef5ee48202a8ec4d7e9929d2c711577a310678d61c4ba894eb4`.
Unchanged frozen executor SHA-256: `3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240`.

One [Android run42941979749](https://github.com/kira-manga/test/actions/runs/42941979749)
and the affected [Apple simulator run42941987581](https://github.com/kira-manga/test/actions/runs/42941987581)
were dispatched at the exact recorded snapshot. [Dispatch record](native-dispatches.json)
limits each selection to one run; both actual outcomes are collected below.

The predecessor application `dbd89440` failed Start with `STORAGE_UNCERTAIN` and
unconfirmed native close in run42935013259. The corrected method-sampling run
42939426183 recovered a usable five-second managed trace, then ended with signal9
before Start returned. [Diagnostic limits](../payment-stock-method-sample-20261111/README.md)
remain explicit. All previous unknown originals stay unresolved. This is a
source-backed duplicate-work reduction, not an established native fix or
process-exit cause. Native financial workflow, other platform production
composition, Epic completion and owner acceptance remain open.

## Collected native outcomes

[Android run42941979749](https://github.com/kira-manga/test/actions/runs/42941979749)
started one method and completed zero. [Actual results](android-native-results.json)
verify exact APK bytes, signer, source and snapshot. Start returned RECORDED;
native instruction preparation, retained Start read, domain authorization,
release and submission returned. The executor recorded genuine native cash
publication adoption. Instrumentation then reported process crash and Android's
exit record reported signal9. Capture, durable financial outcome and final cleanup
were not observed. This is a **failed run**, not a partial case pass. The last
completed event establishes no process-exit cause, rollback or safe recovery.
Preserve this original and every previous unknown original.

[Apple run42941987581](https://github.com/kira-manga/test/actions/runs/42941987581)
passed **562 existing stock simulator methods**, zero failures/errors/skips.
[Actual results](apple-native-results.json) verify all 74 manifest and 75 checksum
entries. No whole native financial, identity, custody, platform or owner acceptance
is established. [The signed Android pair](https://github.com/kira-manga/test/actions/runs/42941979749/artifacts/13821129092)
is downloadable for synthetic diagnostics; install only the application APK.
