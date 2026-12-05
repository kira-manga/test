# Lifecycle lineage intent lifetime — 10 November 2026

The unchanged STOP/resume supporting executor failed in run
[42824104645](https://github.com/kira-manga/test/actions/runs/42824104645): one
completed method, one failure. [Exact predecessor inputs/results](../android-history-row-batching-20261110/stop-resume-native-results.json).
The scanner stack identifies the catch around lifecycle lineage-image intent
decoding, rather than the later lifecycle-evidence lookup. At the end of
`LINEAGE_EVENT_CHUNKS`, the capsule is validated, cleared and set to null. The
later `LINEAGE_IMAGE` protected plaintext then tried to decode that cleared
capsule, unconditionally refusing an otherwise valid lifecycle image.

The correction retains only the validated decoded lifecycle intent for the
current AUTH_EVENT lineage through its following protected-image join. All
existing event/evidence/intent/actor/request/coordinate checks remain. The intent
is dropped after the join and on lineage cleanup, including failed scans. Raw
capsule buffers are cleared at their original boundary. This does not change
history bytes, schema, identity, authorization, native close evidence or timing
allowance. No tests, assertions or expected results are modified.

A separate diagnostic observes publication approval's final native custody
stages, task return, input clearing, result posting and claim entry. The previous
cold AOT run returned all five publication completion phases before signal 9;
it did not identify the later failure. Diagnostic IO remains outside the owner
gate, under the existing original watchdog. It adds no authority or work budget.
Only fixed phase labels, existing fixed custody-stage names and durations are
logged. A new native run must use the changed source; no unchanged rerun is
justified by this record.

Required checks: existing database regression, affected Android compilation,
clean signed packaging/fatal lint, then one changed-source STOP/resume successor
and one changed-diagnostic cold successor, with the unchanged executor. No native
result or independent review is claimed here.


## Actual checks and clean package

Existing database regression passed: **96 suites, 1,068 reported methods, 1,067
passed, one skipped, zero failures or errors**. Android database compilation
passed. [Exact execution/source/report hashes](regression-results.json). No tests,
inputs, assertions, expectations or deadlines changed. The suite uses controlled
JVM fixtures and does not exercise the actual Android scanner.

Both database iOS device/simulator klib compilations passed against the same
shared scanner source. [Output/source hashes](ios-klib-results.json). No new
Xcode/Swift link, native runtime, signing or installed-role acceptance is claimed.

The initial Android package build was compile-blocked: the new diagnostic
parameter exposed one existing positional body forwarding call. `c9507d18`
names that body explicitly, preserving the existing purchasing-policy wrapper.
Clean-source packaging and fatal lint then passed: **372 tasks, 62 executed**.
[Exact metadata](package-metadata.json). The app is **34,235,054 bytes**, SHA-256
`86f53b6c578db3130aefcdd57ac098d7b95835d926539784511dd0688dc89b16`, source
`c9507d184b40c0b24ac8eef4620bdad9f14dfcfd`, clean working tree. The unchanged
executor remains `5c25107e`, SHA-256
`13713651f03e9058d02282f7215d07410edd46b15bcfc7f60144471391004957`.
Both retained APKs pass signature verification and agree on the retained testing
signer. Auxiliary snapshot `d993eab` contains their exact source and public pair.
This package alone is not native behavior or hands-on checkout qualification.


## Once-dispatched native successors

[STOP/resume 42829791429](https://github.com/kira-manga/test/actions/runs/42829791429)
uses API35 x86_64 without AOT. [Cold delivery diagnostic 42829799371](https://github.com/kira-manga/test/actions/runs/42829799371)
uses API35 x86_64 with AOT. Each was dispatched once from auxiliary snapshot
`d993eab78355008df5f1880c52072c6d564dbd16`, using the exact pair above.
They were queued at this record; no passing result is presumed. Independent
review, whole native qualification, financial/platform and owner acceptance
remain open. Original shared **30,000-ms** budget remains unchanged.


## Actual once-dispatched native successors

[STOP/resume 42829791429](https://github.com/kira-manga/test/actions/runs/42829791429)
completed **one method with one failure**, 71.194 seconds. The cleared-capsule
refusal is gone: complete history traversal, actual read close and final native
re-observation returned. The wrong-password RESUME was then refused at native
admission with `CHOOSE_ROUTE/RUNTIME_PUBLICATION_HELD` (`WRONG_STATE`). Generic
assertion wording does not establish that a writer opened. Source investigation
identified a second omission: final scanner closure accounting does not include
already validated lifecycle audit events/rows. [Exact result and inputs](stop-resume-native-results.json).

[AOT cold diagnostic 42829799371](https://github.com/kira-manga/test/actions/runs/42829799371)
started one method and completed none; OS signal 9, **not a pass**. All publication
completion phases and final native custody returned. The task returned, inputs
cleared, result was posted, and caller claim entered. Claim completion, caller
verification and cleanup remain unobserved; the exact signal cause is unresolved.
Do not attribute it to final custody or the publication body.
[Exact result and inputs](cold-aot-native-results.json). Both downloaded APK pairs
matched retained source/signer metadata, sizes and SHA-256 values.

The [closure-accounting successor](../android-lifecycle-closure-accounting-20261110/README.md)
retains both failures and requires changed-source native execution. These runs
do not establish lifecycle/financial/platform or owner acceptance.
