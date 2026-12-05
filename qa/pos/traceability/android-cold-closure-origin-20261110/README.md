# Cold native closure origin — 10 November 2026

[Cold run 42834931436](../android-lifecycle-closure-accounting-20261110/cold-aot-native-results.json)
confirmed publication body/final custody returned and **claim accepted**. It
later reported `NATIVE_CLOSURE_UNKNOWN` during a Room invocation before the
recorded deadline, then OS signal9; zero completed methods. The originating
closure caller is absent. A caller failure can also be hidden because the
executor retains it only in memory, then requires native cleanup before reporting
it. Unknown cleanup can exclude the process first. Neither delivery failure nor
a watchdog timeout is established by that run.

The production exclusion diagnostic now captures at most six static POS call
locations at the unknown-closure request and passes only that string to its
existing asynchronous observation. No Throwable, message, inputs, keys, SQL,
resource identity or native data is retained. Existing exclusion, denial, process
signals, lease retention and native work deadlines remain unchanged. Logging is
still best effort and can lose the race to process exclusion.

The supporting cold executor adds fixed output-returned/decoded/matched/signature
observations and logs the original error's class plus bounded static POS frames
**before cleanup**. It preserves the original error, all existing cleanup,
assertions, fixtures, opt-ins, expected outcomes and time limits. These are
harness diagnostics, not a new test design or passing variant.
[Exact predecessor/source hashes and additive-line check](harness-preservation.json).
No frozen expectation or original test statement was removed or changed.

Required checks are clean production packaging/fatal lint, changed Android test
APK compilation/signing, exact signer/source/hash staging and one changed-
diagnostic cold run. The original shared **30,000-ms** allowance remains unchanged;
no extension/split/renewal or unchanged retry. Independent source review remains pending. Native observations are bounded below;
no complete lifecycle/platform or owner acceptance is established.


## Actual clean builds and once-dispatched successor

At clean source `735d4e8c`, production packaging/fatal lint passed:
**372 tasks, 62 executed**. The changed executor build/signature verification
passed: **263 tasks, 29 executed, two from cache**. These checks are compilation
and packaging, not native assertions. [Application metadata](package-metadata.json),
[executor metadata](executor-metadata.json), [exact staged pair](apk-pair.json).
Application SHA-256:
`abfc5483a3a31aa992d07f569770483a575b085994a89026a310eb1df91f1476`;
executor SHA-256:
`b1af41c090088ab11ebfb40c898ecb8e132a55f9d2dcb464170beef8e9988e0a`.
Both verify against the same retained testing signer. A mistyped revision was
rejected by staging's precheck before copying inputs; the corrected invocation
reads the exact revision directly from verified build metadata. No affected run
or uploaded input used that rejected value.

Auxiliary snapshot `730ff955f9a17fbc404fa2e5434fb6190fbfb520` contains
that exact source/pair. One justified changed-diagnostic successor was dispatched:
[cold AOT 42839072566](https://github.com/kira-manga/test/actions/runs/42839072566),
API35 x86_64, **failed: one started, zero completed/passed; OS signal9**.
[Exact outcome and retained-file hashes](cold-aot-native-results.json). The exact
app/executor bytes match the staged pair. Claim acceptance and publication
output-returned/decoded/matched/signature-accepted markers all returned. No
pre-cleanup original error or native-exclusion origin returned; signal9 alone
does not establish its cause. The passed STOP/resume segment was not rerun.
Previous failures remain retained and the original shared 30,000-ms allowance
is unchanged.

The host summary retained only events, omitting bindings and request progress.
`GENUINE_SKU_PUBLICATION` is a binding, so its absence from the event list cannot
establish publication failure or the next command boundary. The new markers
prove the publication decode/match/signature assertions returned. Earlier
reports of no publication/financial event were event-list observations only.
A host-only successor will retain the binding-presence boolean and whitelisted
static request symbols/statuses, excluding all payloads, IDs, results and private
cuts. The APKs, assertions, test flow and native allowance remain unchanged.

## Host-only progress successor — actual result

Host projection `22071b61`, auxiliary `2a3a893c`, ran the exact same signed
`735d4e8c` pair once in [42841675151](https://github.com/kira-manga/test/actions/runs/42841675151):
**one started, zero completed/passed, OS signal9**. [Exact result, pair and hashes](host-progress-native-results.json).
The genuine publication binding is present. `INSTALL_SKU`, `CONFIGURE_WAREHOUSE`,
`CONFIGURE_ROUTE`, `APPROVE_OPENING` and `INITIALIZE_STOCK` each have a recorded
reply; the unchanged executor passed their committed/current-original and result
checks before reaching `OPENING_STOCK`, which is retained as `DISPATCH_PENDING`
without an observed reply. Its actual commit/outcome is unknown. No replacement
operation or retry is authorized by that absence.

No original failure or exclusion-origin message returned. The narrower next
source boundary is the opening-stock writer/outer native settlement, rather than
publication or the following protected Current. Configuration/stock setup is not
the full financial workflow, and no whole-method or native acceptance pass is
claimed. Local shell/Python/packaging configuration checks passed; this changes
no application oracle. The original native work budget remains 30,000 ms.
