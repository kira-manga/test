# Android lifecycle supporting native runs — 10 November 2026

These are **supporting segments from conditional/not-frozen APSL-v2 design**;
they are not whole-case qualification. The original binding and assertions are
unchanged. No independent design/source-review or owner acceptance is claimed.

Current production source `f01bbb41` and settled-enrollment executor `5c25107e`
passed the native STOP/close supporting method in run `42816765743` (one passed,
zero failures). The full database regression also passed (1,067 passed, one
skipped, zero failures/errors), as did focused lifecycle tests, Android compilation
and signed packaging/fatal lint. STOP/RESUME and background/reopen are pending.
[Current native evidence](completed-evidence-native-results.json) ·
[Full database/package evidence](completed-evidence-database-results.json).

[Run 42801607396](https://github.com/kira-manga/test/actions/runs/42801607396)
used application `c93b8671`, unchanged executor `4f40e3ff`, API35 x86_64 and
**AOT disabled**. Three methods started and completed: **zero passed, three
failed**. Exact APK bytes matched their input manifests.

| Supporting selector | Actual result |
|---|---|
| `STOP_RESUME` | Unauthorized STOP was refused. Authenticated STOP then returned `INSTALLATION_RETAINED/NATIVE_UNAVAILABLE`; CLOSED was not reached. |
| `STOP_CLOSE_ACCOUNTING` | Authenticated STOP returned the same unavailable result before confirmed STOP/close assertions. |
| `LOCK_BACKGROUND_REOPEN` | Actual service lifecycle callbacks did not retire the original Master. Explicit current-state refresh then failed. |

[Source revisions, exact failures, method times and retained output hashes](non-aot-results.json).
The original shared **30,000-ms** native budget remains unchanged. These failures
remain development/campaign work; no full lifecycle/platform acceptance is
established. A single separately labelled AOT STOP/close attempt changes the
execution condition to investigate timing; no passing result is presumed.

[Changed-condition AOT run 42802802380](https://github.com/kira-manga/test/actions/runs/42802802380)
started/completed one STOP/close method: **zero passed, one failed** with the
same unavailable result. Both APK AOT commands returned `Success`.
[Exact AOT record](aot-results.json). This does not establish the failure cause.

A separate [publication diagnostic run 42803503548](https://github.com/kira-manga/test/actions/runs/42803503548)
used application `ec136848` with the unchanged executor and AOT enabled. One
method started, none completed or passed. It ended with signal 9 after actual
read close, at final history re-observation, **before any publication marker**.
It therefore does not identify the prior publication failure.
[Exact retained diagnostic record](cold-publication-diagnostic-results.json).

## Source corrections under verification

Connected refresh previously invoked `readOriginalNativeBinding` on the acquired
setup context after that context had transferred custody to its Master. The
native context deliberately refuses that use with `NATIVE_RETIRED`. Refresh now
requests fresh binding DATA through the exact current Master and its actual
native history custody. The original context remains inert. The same full
binding digest, all original coordinates, canonical RUN record, current Client
and final publication checks remain required. Controlled harness wiring uses the
same existing scripted observations; assertions and frozen inputs are unchanged.

Operational lifecycle authentication and STOP previously called the security
service directly while the same owner's endpoint worker could hold an original
Room loan. Operational STOP now enters as one typed work item on that same
worker. Authentication and protected lifecycle application therefore run after
previously admitted work. The endpoint retains its normal bounded queue,
watchdog, uncertainty retirement and secret cleanup. The native service retains
its exact peer, coordinates, installation slot and lifecycle checks. Held
installation-only RESUME/STOP recovery stays endpoint-free. This source
interleaving hazard is not yet established as the originating cause of the
retained native STOP failures.

No native budget is extended, split or renewed. No accepting provider, new
writer, cached identity acceptance or authority default is introduced. Source
review and native successors remain required; compilation or existing tests
alone cannot qualify these new paths.

## Focused existing regression

**85 existing JVM methods passed, zero failures/errors/skips** across eleven
suites: 67 startup/refresh methods and 18 lifecycle methods. Android application
compilation passed. The first correctly selected build passed the 18 lifecycle
methods but was gateway-compile-blocked on a nullable harness reference. The
corrected build executed all 67 gateway methods and confirmed the unchanged
lifecycle result up to date. The same scripted observations, expectations and
frozen input files were preserved.

[Exact suites, result hashes, tested source hashes and execution limits](focused-results.json).
These are controlled JVM regressions. They do not execute the new native read or
prove actual native STOP serialization. The original failing native runs remain
retained; unchanged native successors and independent source review are pending.

The subsequent full database regression passed: **96 suites, 1,068 reported
methods, 1,067 passed, one skipped, zero failures/errors**. Production and
harness source hashes remained identical to the focused run.
[Exact full-database result and report hashes](database-regression-results.json).
This does not substitute for the unchanged native lifecycle successors.

## Actual-owner native successor

[Run 42807559079](https://github.com/kira-manga/test/actions/runs/42807559079)
used clean-source application `4c045a36`, unchanged executor `4f40e3ff`, API35
x86_64 and AOT disabled. **Three methods started/completed; zero passed, three
failed.** The lock/background segment now passed its existing current-Master
refresh assertion and existing-only RUN reopen after actual service close.
It subsequently failed at authenticated STOP. The other two segments also
returned `INSTALLATION_RETAINED/NATIVE_UNAVAILABLE` at authenticated STOP.
Thus the refresh correction has native supporting evidence, but the STOP refusal
remains unresolved and the worker interleaving hazard is not established as its
runtime cause. [Exact native outcomes and retained hashes](actual-owner-native-results.json).

The same clean-source application passed signed packaging and fatal lint. Its
APK is 34,218,670 bytes, SHA-256
`a4d4ebe3980cfc975f4002941d004f433d76186cc01ff45a7de7903ae8e392b6`.
No whole lifecycle, native security or owner acceptance is established.

## Fixed-phase diagnostic preparation

The STOP ingress, existing endpoint work and common authentication/apply helper
now carry a closed diagnostic phase value. Android logs only the fixed action,
last phase and elapsed duration. There are no caller callbacks, credentials,
identifiers, exception messages or new authority. Diagnostics preserve the
original result, cleanup and shared native budget.

The affected Android application compilation and **18 existing lifecycle JVM
methods passed**, zero failures/errors/skips.
[Source hashes and focused execution](phase-diagnostic-focused-results.json).
One changed-source STOP/close segment is planned to locate the existing refusal;
no successful native outcome is presumed.

## STOP apply diagnostic and security-frame correction

[Diagnostic run 42810340249](https://github.com/kira-manga/test/actions/runs/42810340249)
used clean application `633483fe`, unchanged executor `4f40e3ff`, API35 x86_64,
and AOT disabled. One STOP/close method started and completed: **zero passed, one
failed** at the same CLOSED assertion. The closed phase marker was
`APPLY_UNAVAILABLE`, duration 11,591 ms: fresh authentication succeeded, then the
protected lifecycle apply returned unavailable. This is no proof of the exact
caught exception or commit outcome.
[Exact inputs, phase and retained hashes](phase-diagnostic-native-results.json).

Source inspection found a concrete incompatible frame condition:
`captureMasterLifecycleEvidence` required a business `writerActor`, while
lifecycle runs in a security-only transaction. Only `bindView` establishes that
actor, and lifecycle creates no business view. Thus a valid lifecycle event could
not attach to its original history frame.

The correction keeps the security-only lane and binds the exact active security
transaction, freshly verified employee, current protected facts and the direct
MASTER_LIFECYCLE authorization to the event. It compares installation/coordinate
and canonical request digests, actor/session/device/generation, account/policy/
admission revisions, issuer context and observed time. It refuses a business view
or writer actor, and retains every incompatible-capture and final history guard.
No wire format, schema, identity, accepting default or native deadline changes.
The native successor must determine whether this established source defect also
caused the observed apply refusal; no passing result is presumed.

The security-frame correction passed affected Android application compilation and
**18 existing lifecycle JVM methods**, zero failures/errors/skips. Existing test
sources and expectations were unchanged.
[Exact corrected-source hashes and focused results](security-frame-focused-results.json).
These controlled JVM methods do not execute the genuine native history frame.
Clean-source packaging and the unchanged native STOP/close successor are next;
independent review remains pending.

The same corrected source `2172a044` subsequently passed the full database suite:
**96 suites, 1,068 reported methods, 1,067 passed, one explicitly skipped, zero
failures/errors**.
[Exact regression and result hashes](security-frame-database-results.json).
Clean-source signed packaging and fatal lint also passed. Native STOP/close
successor `42813152963` completed **one method, zero passed, one failed** at
`INSTALLATION_RETAINED/BUSY`, with no lifecycle phase marker. It does not
establish execution or outcome of the corrected history capture.
[Exact failed successor and retained hashes](security-frame-native-results.json).

## Enrollment settlement in the lifecycle executor

Source inspection established a driver synchronization race: the coordinator
publishes the connected client before its enrollment operation clears active
work in `finally`. The driver previously returned on publication alone and could
submit STOP while the coordinator correctly refused new work as BUSY. The
executor now waits for both client publication and settled work. Inputs, timeouts,
existing assertions and expected outcomes remain unchanged. The application and
prior executor APKs/results remain retained. The signed executor compiled successfully. Changed-input run `42815085769`
completed one failed STOP/close method. It advanced past BUSY to successful fresh
authentication, then `APPLY_UNAVAILABLE` after 13,723 ms. No native lifecycle pass
is established. [Executor compilation](settled-enrollment-executor-results.json) ·
[Exact failed native successor](settled-enrollment-native-results.json).


## Completed lifecycle evidence at final preparation

A further source contradiction was found during direct review of the corrected
history path: `prepareNative` required `masterLifecycleEvidence == null`, although
`captureMasterLifecycleEvidence` installs a fully validated value synchronously
and the same preparation method later validates/serializes that completed value.
Thus every non-empty lifecycle frame was refused before reaching its existing
exact one-row decision check.

Preparation now rejects unfinished capture objects while retaining completed
lifecycle evidence. Its exact transaction/current-authorization binding, all
incompatible-capture guards, zero-change refusal, single-row/event/install identity,
branch command-chain/role/recovery checks and existing evidence serialization
remain enforced. No schema, wire format, accepting default or native work-budget
change is made. The correction passed **18 existing lifecycle JVM methods** and Android
application compilation, zero failures/errors/skips. Existing tests/oracles were
unchanged. [Exact source and focused results](completed-evidence-focused-results.json).
Clean signed packaging and a changed-source native successor remain pending.


The same clean committed source `f01bbb41` passed signed Android packaging/fatal
lint and the full database regression: **96 suites, 1,068 reported methods,
1,067 passed, one skipped, zero failures/errors**.
[Exact source, APK and regression report hashes](completed-evidence-database-results.json).
Changed-source STOP/close [run 42816765743](https://github.com/kira-manga/test/actions/runs/42816765743)
completed **one method, one passed, zero failures** on API35 x86_64 with AOT
disabled. STOP reached `APPLY_COMMITTED` in 9,856 ms. Existing assertions observed
confirmed coordinator closure, a second retirement observer joining the same
completion, and durable STOP preventing automatic reopen. Native physical close
counts remain explicitly unbound; this is a conditional-design supporting
method, not whole-case qualification.
[Exact result, inputs, unbound scope and retained hashes](completed-evidence-native-results.json).
STOP/RESUME and background/reopen successors plus one separately labelled AOT
cold-original publication-diagnostic attempt were dispatched; their completed
outcomes are recorded below. The latter combines the publication
markers added after the previous AOT run with AOT, which previously reached fresh
employee authentication. The non-AOT diagnostic had ended earlier at history
re-observation. This single diagnostic attempt retains all existing inputs,
assertions and the original shared 30,000-ms native work budget. No pending native outcome is presumed.


## Completed background/reopen and incomplete resume/publication successors

All three runs used app `f01bbb41`, executor `5c25107e`, auxiliary snapshot
`cb785a06`, API35 x86_64. Downloaded APK bytes were checked against the pair
manifest for both size and SHA-256; exact retained-file hashes accompany each
record. These are conditional/not-frozen supporting executors.

- [Background/reopen 42817587823](https://github.com/kira-manga/test/actions/runs/42817587823):
  **one started/completed/passed**, zero failures, AOT disabled, 139.887 seconds.
  Actual task/background callbacks retained the original Master; current refresh
  and existing-only RUN reopen succeeded; UI close after committed STOP did not
  clear/auto-start. STOP reached APPLY_COMMITTED in 12,133 ms. APS-BQ-04/05/11
  remain unbound. [Exact inputs, events, limits and hashes](background-reopen-native-results.json).
- [STOP/resume 42817587411](https://github.com/kira-manga/test/actions/runs/42817587411):
  **one started, zero completed/passed**, AOT disabled, OS SIGNALED/status 9.
  Unauthorized STOP was refused; authenticated STOP committed and closed;
  repeat STOP/automatic recreation/unauthorized explicit setup open were refused.
  Last logs show metadata/cell traversal during the wrong-password pre-start
  RESUME attempt, before its result. Partial events do not constitute a method
  pass. [Exact incomplete result](stop-resume-native-results.json).
- [Cold publication AOT diagnostic 42816992704](https://github.com/kira-manga/test/actions/runs/42816992704):
  **one started, zero completed/passed**, AOT enabled, OS SIGNALED/status 9.
  Fresh employee authentication completed. Head authentication, key generation/
  validation, content signing/verification and root endorsement all returned.
  No genuine SKU publication output or financial command returned. Signing itself
  is not established as the cause of the failure; remaining settlement/readback/
  authority checks need investigation. [Exact incomplete result](cold-publication-aot-native-results.json).

No native work-budget increase, split or renewal. Neither signal-9 result proves
its exact cause. No unchanged rerun or whole lifecycle/platform/owner acceptance
is justified by these observations. Prior failures and exact inputs remain retained.
