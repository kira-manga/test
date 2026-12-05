# Pending original-finalization sample — 11 November 2026

Harness source `ab2d811e` adds one optional five-second ART sample when the fixed
synthetic COS-001 record reports `ORIGINAL_FINALIZATION: DISPATCH_PENDING`.
This uses the exact existing source `355ea18a` application/executor pair. The
collector reads that exact disposable-emulator test record in memory and retains
only its phase status. Private requests/results are not copied into diagnostics.
It never launches/stops the app, writes the test record, changes assertions or
extends/renews/splits the original shared 30,000-ms native work budget. It requires
read-only `su 0` access on the disposable userdebug emulator; unavailable access or
an already observed reply produces no sample. No production/security API changes.

`scripts/pos/validate-config.sh` passed. The [controlled diagnostic-script smoke](controlled-script-check.json)
used a synthetic command port: one pending sample, an already-observed-reply skip,
no private fixture echo and no app start/stop. **This is not Android execution or
business qualification.** No new acceptance oracle or frozen expectation changed.
Implementer source inspection is not independent review.

The preceding [current-source native run](../stock-closed-ancestry-20261111/README.md)
recorded durable original capture/application, then signal9 after finalization
was dispatched. Finalization outcome, final close and cold reopens remain unknown;
all previous unresolved original identities remain held. One [diagnostic run42957042109](https://github.com/kira-manga/test/actions/runs/42957042109)
is [bound to the exact APK pair and snapshot](native-dispatch.json) and collected.
[Actual native results](android-native-results.json): **FAILED**, one method
started, zero completed. Successful native original capture/import and application
`RECORDED` were observed; finalization remained `DISPATCH_PENDING`, then the process
exited with signal9. Finalization outcome, final close and cold reopens remain
unobserved. Preserve the known original/application and unresolved finalization,
plus all earlier unresolved originals. No exit cause or rollback is established.

The [five-second managed sample](sample-analysis.json) was collected before
instrumentation returned: 11,086 records, zero stack mismatches, trace SHA-256
`fbff66c7cee19e00265262bc9d16d833118e7eeb2bd0c6104f5b1785bd9b7d38`.
Selected overlapping inclusive worker CPU includes `verifyExisting` 3,718,926 us,
`requireNormalizedPaymentOrigin` 3,692,185 us and `requireRelationalProducer`
3,549,796 us. **Do not sum overlapping inclusive times.** The stack shows existing
native-original verification through complete retail fact/slot and financial/stock
ancestry readers; a pending dispatch does not prove the finalization handler has
started. This supports investigating duplicate verification, not a controlled
speedup, native instruction profile or exit-cause finding. Sampling
adds observation overhead; it cannot prove a controlled speedup, original outcome,
exit cause, safe recovery, full financial/platform/Epic or owner acceptance.
