# Native original intake registration order — 10 November 2026

## Retained operational failure

[Run 42796242082](https://github.com/kira-manga/test/actions/runs/42796242082),
artifact `13753637104`, used application `631df201` and executor `4f40e3ff` on
API35 x86_64. One method completed and failed; none passed. Its first native cut
reached traversal end and actual close, then Room opened. The operational-owner
open event was followed by `NativeHistoryUnavailable(native_retired)` before any
public ACK observation. Cleanup reported an unconfirmed original-owner close.
The originating runtime exception was masked by endpoint retirement and cleanup;
no signal-9 crash was recorded in this run.
[Exact failure, source adjudication and output hashes](predecessor-native-failure-results.json).

## Production defect and correction

The first native-original scheduler work calls
`RoomRuntimeHistoryOwner.bindNativeOriginalIntake` before setting
`nativeOriginalInstalled`. The bind required `acceptsNativeOriginal`, which itself
required that flag. Thus no first registration could complete. The worker's
ordinary unexpected-failure policy retires its endpoint; the original snapshot
read then refuses and retired-endpoint cleanup cannot claim normal quiescence.
This order defect is established by source; the retained runtime log does not
independently expose its originating throw.

The correction introduces an exact association predicate for the already
registered endpoint, private intake identity, registered source and current
physical-service lifetime. Only the initial history bind uses it. Actual
`acceptsNativeOriginal` continues to require **completed installation** as well
as that exact association. History mode, owning database/store/endpoint,
first-bind-only checks and native source registration remain enforced. No caller
identity, source callback, queued locator, scan result or receipt becomes
permission or custody. No history/schema/wire format or original native work
budget changes.

[Pre-fix source and unchanged ACK-harness hashes](pre-fix-source-baseline.json)
preserve the starting point. The existing ACK class and all expected outcomes
are unchanged. No independent review is claimed. Required regression, native
successor and whole-case/platform/owner acceptance are not passing results until
recorded below.

## Executed regression and clean signed packaging

The two-file correction was executed over base `85b67dc8` and integrated
unchanged at `c93b8671`. The full `:core:database:jvmTest` selection reported
**96 suites, 1,068 methods: 1,067 passed, one skipped, zero failures/errors**.
`:core:database:compileAndroidMain` passed in the same invocation.
[Source hashes, command, exact totals and result XML hashes](regression-results.json).
These are JVM regression and Android compilation results; the existing methods
do not directly execute genuine Android native intake registration.

Clean-source signed Android packaging and fatal lint also passed at `c93b8671`.
The application APK is 34,218,670 bytes with SHA-256
`f0a98c3f00441f145199b0710534a01bcd95adb90ce7ce65c9dce6deff9e94f8`;
metadata records `working_tree_dirty:false`. The unchanged runtime executor
remains `4f40e3ff`, SHA-256
`e463da33d91566eb82547d0f8c0afec9401957eb80c6f31816bd44e11f867c96`.
Both APKs verified with one matching signer. No native successor pass is implied
by packaging or the JVM regression.

## Unchanged operational native successor — passed

[Run 42800059765](https://github.com/kira-manga/test/actions/runs/42800059765),
artifact `13755756444`, ran the corrected `c93b8671` application with unchanged
executor `4f40e3ff`, API35 x86_64, **AOT disabled**. **One method started, completed
and passed; zero failed.** Both retained APK sizes/hashes matched the input
manifest. The selected `CONFIRMED_CLOSE_REOPEN_REPEAT` assertions observed
complete native cuts, repeated setup/confirmed-ACK reads, original completion
observations, two actual confirmed closes, existing-only reopen with a different
service incarnation, exclusion of a second writer and final zero ACK delta.
[Exact inputs, event boundaries, counts and retained output hashes](operational-native-success-results.json).

Instrumentation took 148.841 seconds across separate operations. Each operation
keeps the original shared 30,000-ms native work budget. This is the unchanged
bounded operational segment, not whole NAC/SAS/OSR, employee/business/LAN,
pending/cancellation/lost-delivery, process-death or platform/owner acceptance.
The failing predecessor remains preserved above.

## Explicit AOT cold-original attempt — process crashed

[Run 42800081440](https://github.com/kira-manga/test/actions/runs/42800081440),
artifact `13754609895`, used the same pair on API35 x86_64 with both APKs explicitly
AOT-compiled. Both compile commands succeeded. This changed-condition attempt
advanced through genuine setup/close, operational original-client open and fresh
founding-employee authentication, then ended with signal 9: **one method started,
zero completed/passed**. No genuine SKU output event or financial command boundary
was observed. The last retained phases are company retention readback after
head credential derivation; those markers do not prove the originating cause.
[Exact failed inputs, events and retained output hashes](aot-cold-original-native-failure-results.json).

The native census helper was not reached. AOT does not establish ordinary
first-install qualification. The original native budget, assertions and all
previous failed evidence remain unchanged; further source diagnosis is required.

## Bounded cold-original diagnosis

The next diagnostic source change records fixed company-publication phase names
and elapsed durations around head authentication, Ed25519 key generation/full
validation, content signing/verification and the native root endorsement. Logs
contain no keys, credentials, content or operation identities. The actions run
on their original owner/worker with the same guards, retained signing intent,
original deadline and clearing. No crypto provider, work budget, signing format
or expected result changes. This is diagnostic preparation, not a claimed fix
or passing result.
