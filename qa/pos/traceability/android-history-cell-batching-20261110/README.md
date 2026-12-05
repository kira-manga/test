# Android bounded native history cell batching — 10 November 2026

The predecessor full original read reached native guard 1025 and terminated with
OS-recorded signal 9 before a method completed. Its sampled complete data-custody
checks cost 20–31 ms each. The predecessor result remains in
[the original acquisition record](../android-original-ack-acquisition-20261109/README.md).
This increment reduces repeated task-level proofs for sequential cells from one
already-announced row. It does not establish that the original native read succeeds.

## Production change

`SelfOwnedNativeHistoryReadSession.readCellBatch()` returns sequential DATA from
only the current announced row. The compatibility implementation invokes the
existing single-chunk controller operation. Android implements a fixed synchronous
native task over at most sixteen unchanged 65,536-byte chunks (at most 1 MiB).
It cannot advance to another row. All existing per-chunk ordinal, column, offset,
size, type and terminal validations remain in `RuntimeHistoryDao`. Empty or
oversized batches, surplus chunks at row completion and malformed chunk sequences
refuse. Queued chunks, partial native batches and undelivered results are cleared
on failure; a constructed row is cleared if final validation fails.

The existing native task proves app, namespace, journal, native keys and pin before
and after the batch. It calls the original work-lifetime check between chunks.
No caller callback, custody cache, original-close proof or new authority is added.
The same retained Room loan and original **30,000 ms shared budget** apply;
no deadline is extended, split or renewed. Persisted bytes, schema, row grammar,
chunk format and ownership identities are unchanged.

## Actual regression execution

The command below executed against `1e4d9ce8` plus the four-file production patch;
[the result inventory](regression-results.json) records exact tested source hashes
and every XML hash/count. Raw reports, XML and the patch are retained locally.

```text
:core:security:jvmTest :core:database:jvmTest
:core:security:compileAndroidMain :core:database:compileAndroidMain
```

| Module | Reported methods | Passed | Failures/errors | Skipped |
| --- | ---: | ---: | ---: | ---: |
| Security | 447 | 423 | 0 / 0 | 24 |
| Database | 1,068 | 1,067 | 0 / 0 | 1 |

Both Android compilation tasks passed. Gradle reported `BUILD SUCCESSFUL`.
No frozen expectations, harness assertions or watchdog settings were changed.
The JVM suite is regression evidence; it does not execute the Android batch
override or establish native-session traversal/custody qualification. The
single-chunk compatibility implementation is compiled, not claimed qualified.

After the run, only the diagnostic phase string changed from
`history-cell-batch` to `history-cell-chunk-batch`, so the existing bounded sampling
preserves observations for terminal native close. Final Android packaging below
compiled this final label. No behavioral result is inferred from diagnostics.

## Remaining verification

Clean-source signed Android packaging and fatal lint passed at `631df201`
(372 Gradle tasks; 66 executed). The nondebuggable APK has 34,218,670 bytes and
SHA256 `29b84f45479fb0c61310c0664c8fb1847866b94a5d8f9be718195b3c5c554d70`.
[Packaging metadata](package-metadata.json) binds the exact source and retained
test signature. This final compilation includes the sampled diagnostic label.
The selected `INSTALLATION_ONLY_CONFIRMED_READ_REPEAT` execution failed at its
application census check after traversal end and actual close, as recorded below.
Cancellation/post-guard failure under the real native batch, complete repeated
read/ACK acceptance, physical-device use and independent source review remain
unverified. No native, platform, Master/Client or Epic completion is claimed.

## Preserved original executor result

[API35 run 42791908821](https://github.com/kira-manga/test/actions/runs/42791908821)
started one unchanged ACK method and completed/passed zero. Original setup
readback and actual owned close were observed, followed by OS-recorded signal 9
at the closed traversal. The retained stack identifies the independent
`AosfNativeCut.readCut` executor calling historical `readCellChunk`, including
through guard observation 1025. No batch phase was observed. This is a failure
of that execution, not a native batch result. The crash buffers were empty and
no explicit exclusion cause was retained.
[Exact source/input/output bindings](legacy-reader-native-results.json).

The [executor-wiring baseline](harness-wiring-baseline.json) preserves predecessor
helper and ACK-class hashes before adapting retrieval. The planned change uses a
bounded per-row queue from the public production batch API. Existing metadata,
offset, size, final-chunk, progress, fingerprint, census, original-close and
reobservation assertions remain unchanged. No frozen input, selector or expected
result changes; no new independent test design is claimed. The historical
single-chunk failure and APK pair remain retained. A newly built instrumentation
APK must be recorded separately and must not be called the unchanged old APK.

## First actual batch execution — retained failure

[Run 42794005660](https://github.com/kira-manga/test/actions/runs/42794005660)
used the unchanged `631df201` application and separately rebuilt `f999fe36`
executor. One method completed and failed; none passed. Native batch phases,
traversal end and actual close return were observed. The first open marker was
09:52:32.348, traversal end 09:52:45.758 and actual close return 09:52:45.783.
These are bounded observations, not capacity/performance or whole-ACK acceptance.
The failure is the existing application-census equality assertion, not a crash.
[Exact result and retained output hashes](batch-reader-native-failure-results.json).

The helper had accumulated all native/history table census delimiters in a set
whose expected value is only application tables. The native producer deliberately
emits every table's delimiter, including empty tables; `applicationTables` is an
explicit subset. The [classification baseline](census-marker-wiring-baseline.json)
records the source evidence before correction. The wiring correction will retain
the original application-set assertion unchanged, classify its markers correctly,
and separately assert that **all** native/history census markers completed. No
count, fingerprint, ACK assertion, frozen input or watchdog changes. This is an
executor correction, not a new independent oracle or a passing result.

The marker-classification correction at `4f40e3ff` preserves the original
application-census assertion, separates its markers from the complete native
census, and adds duplicate/all-native-table completion checks. The ACK class
remains byte-identical to the baseline. Its signed runtime executor build passed
(263 Gradle tasks; 26 executed). [Exact APK/source metadata](census-runtime-package-metadata.json).
The application APK remains exactly `631df201`. The corrected-executor native
successor result is recorded below; all predecessor failures remain preserved.


## Corrected executor: installation-only native segment passed

[Run 42795403725](https://github.com/kira-manga/test/actions/runs/42795403725),
artifact `13754730042`, ran application `631df201` with executor `4f40e3ff` on a
fresh API35 x86_64 emulator. **One method started, completed and passed; zero
failed.** Retained APK bytes match both input-manifest hashes/sizes. Native
batched cuts completed before and after the segment with both application and
all-native census checks. Repeated setup/confirmed-ACK observations, two original
completion observations, installation-only held mode, no second writer, actual
confirmed close and the exact before/after cut/ACK equality checks passed.
[Source, counts, limitations and retained output hashes](installation-only-native-success-results.json).

Instrumentation took 141.851 seconds across separate operations. Each native
operation retains its original shared **30,000 ms** work budget; no extension,
split or renewal was introduced. This result establishes the selected bounded
installation-only segment, not the entire NAC/SAS/OSR case. Pending/cancellation,
lost delivery, conflicts, current employee/business/LAN authority, other runtime
variants, crash/power-loss and owner acceptance remain unverified. The distinct
`CONFIRMED_CLOSE_REOPEN_REPEAT` segment failed before its ACK assertions; the
[separate registration-order record](../android-native-intake-registration-20261110/README.md)
preserves the failure and production correction.


## Separate cold-original run did not complete

[Run 42796656047](https://github.com/kira-manga/test/actions/runs/42796656047)
started one COS-001 same-device backend method; none completed or passed. Native
batched history admission reached traversal end and actual read close, then the
process ended with OS-recorded signal 9 during the final re-observation. No
financial or cold-reopen assertion was reached. This differs from the completed
operational-ACK failure above and is not attributed to its registration cycle.
[Exact observations and preserved output hashes](cold-original-native-failure-results.json).
The original 30,000-ms native work budget remains unchanged.
