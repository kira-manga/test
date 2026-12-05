# Stock preparation method sampling — 11 November 2026

The exact source `dbd89440` Android application and unchanged frozen executor
were used by [diagnostic run42937659188](https://github.com/kira-manga/test/actions/runs/42937659188).
[Dispatch](first-dispatch.json) and [actual result](first-native-results.json)
bind the source, auxiliary snapshot, APKs, signer and artifact. The auxiliary
repository remains public by the owner's current instruction.

The collector sent ART sampling start/stop requests five seconds apart at the
first fixed stock-preparation phase, with a 10,000-microsecond sampling interval.
Both shell requests returned zero; the immediately retrieved file contained zero
bytes. **No usable method trace was collected.** There is no method-level
performance conclusion or diagnostic pass. One unchanged native method failed:
Start returned `STORAGE_UNCERTAIN`; final native close was unconfirmed. The
original and all prior unknown originals remain unresolved.

Android profiler-control Binder requests are asynchronous. The corrected
collector waits for a nonempty stable output or the instrumentation return before
retrieval, records request statuses honestly, and retains only profiler error-type
counts. This addresses a demonstrated retrieval race; it does not prove why the
first file was empty. A single further diagnostic may use that changed collector,
with exact APKs, native checks, frozen assertions and the original unsplit shared
30,000-ms budget unchanged. The collector neither launches nor stops the app.
The sampled run remains diagnostic evidence, with no independent qualification,
complete workflow/platform/Epic or owner acceptance claim.

## Corrected retrieval — collected diagnostic

The [single corrected run42939426183](https://github.com/kira-manga/test/actions/runs/42939426183)
used the same exact `dbd89440` application/executor pair at auxiliary snapshot
`7114d9b1`. [Dispatch](corrected-dispatch.json), [actual result](corrected-native-results.json)
and [bounded trace analysis](corrected-sample-summary.json) bind the retained inputs.
The corrected retrieval recovered **297,563 bytes**, **12,396 ART v3 dual-clock
records**, no file overflow and zero reconstructed stack mismatches. Both profiler
requests returned zero. The requested interval was 10 ms and the observed trace
elapsed time was 5.022 seconds. A local diagnostic parser was used; this is not
independent acceptance qualification.

The sampled worker accrued about 4.731 seconds of sampled CPU transitions, with
about 4.691 seconds inclusive in `LocalStockRelationalRepository.requireComplete`.
Reservation/current-row accesses and direct-source checks reached those complete
producer traversals. Strict text conversion, hashing and frame decoding also
appear in the sample. Inclusive entries overlap and must not be summed. This
supports investigation of duplicated immutable proof work; it does not establish
a process-exit cause or prove a production fix. The later reservation-scoped
producer-sharing change was already implemented independently from source review
before this trace was available.

The native diagnostic did **not** pass: one method started, zero completed;
setup through Begin Collection returned recorded results, but original Start
remained dispatch-pending. Instrumentation reported process crash and Android's
exit record reported signal 9. No instruction adoption, financial outcome or
final cleanup was observed. This original and all previous unknown originals
remain unresolved. Sampling may perturb execution. No further unchanged sampling
rerun is planned. The original unsplit shared 30,000-ms budget and all frozen
executor/assertion/security requirements remain unchanged.
