# Lifecycle audit closure accounting — 10 November 2026

The [unchanged STOP/resume executor](../android-lifecycle-lineage-intent-20261110/stop-resume-native-results.json)
completed history traversal, actual read close and final re-observation, then
refused RESUME at native admission with `WRONG_STATE`. The scanner's final
closure omitted the lifecycle events/immutable AUTH_EVENT rows that its earlier
stages had already validated. A complete lifecycle history therefore remained
held as unjoined authorization facts.

The correction requires equality between the exact lifecycle event sequence set
and the set of validated protected lifecycle audit images. Each is checked under
the existing exact native evidence, historical actor/current-security authority,
request, intent, coordinate and image rules. Only these fully joined audits enter
final event, AUTH_EVENT census, mutation and tip totals, exactly once. Business
command/mutation counts, authentication reducers, authority rules and persisted
formats remain unchanged. Both evidence/image sets are cleared with scanner
memory. No accepting absence, partial-history shortcut or new budget is added.

The existing database regression and Android database compilation passed:
**96 suites, 1,068 reported methods, 1,067 passed, one skipped, zero failures or
errors**. [Exact report and source hashes](regression-results.json). These are
controlled JVM fixtures; actual Android scanner/lifecycle qualification still
requires a changed-source successor. Existing tests, assertions, inputs and
expected outcomes were not edited.

The [cold diagnostic failure](../android-lifecycle-lineage-intent-20261110/cold-aot-native-results.json)
is separate. It reached caller claim entry after every publication body/final
custody phase returned. Claim-result diagnostics now dispatch separately from the
caller and owner gate. Fixed terminal-cleanup markers run outside that gate while
the existing close watchdog is armed. They distinguish claim completion from
Room drain, actual Room close and native owner close without logging arguments,
keys, identities or exception messages. They grant no authority, add no work
allowance and do not change cleanup. The original shared **30,000-ms** allowance
is unchanged. The underlying cold cause remains unresolved.

Next required checks: affected iOS device/simulator klib compilation, clean signed
Android packaging/fatal lint and one justified changed-source STOP/resume run.
A cold successor is justified only by the changed claim/cleanup observations,
with the unchanged executor. No native pass, independent source review, complete
Feature, platform or owner acceptance is claimed.


## Actual Apple compile, clean package and native dispatch

Both database iOS device/simulator klib targets passed at `a476d536`.
[Exact source/output hashes](ios-klib-results.json). This is compilation only;
no Apple linking/runtime/signing or installed-role result is established.

Clean signed Android packaging and fatal lint passed at `a476d536`:
**372 tasks, 62 executed**. [Exact package metadata](package-metadata.json).
The application is **34,235,054 bytes**, SHA-256
`07854fcdc6010bacffc7fe041774d141c73de74256f4386990f304a8bcc25f04`,
with a clean working tree and the retained testing signer. The executor is
unchanged `5c25107e`, SHA-256
`13713651f03e9058d02282f7215d07410edd46b15bcfc7f60144471391004957`.
Both APKs passed signature verification and agree on the retained signer.
Auxiliary snapshot `331f1aacb044839f84ef5a39b05fafdde33deda7` contains
that exact source and pair; no private signing material was uploaded.

Exactly one of each justified successor was dispatched from that snapshot:

- [STOP/resume 42834923867](https://github.com/kira-manga/test/actions/runs/42834923867), API35 x86_64, no AOT: **one selected supporting method passed**.
- [Cold diagnostic 42834931436](https://github.com/kira-manga/test/actions/runs/42834931436), API35 x86_64, AOT: **incomplete, OS signal9, not a pass**.

The former checks lifecycle closure under unchanged authority/assertions. The
latter observes claim completion and actual cleanup phases after the predecessor
returned final custody/body. No unchanged retry, new oracle, authority shortcut
or original native-budget extension/split/renewal is authorized by this dispatch.
Independent review and whole lifecycle/financial/platform/owner qualification
remain open. The auxiliary repository remains **public** per the latest owner
instruction; its visibility was not changed.


## Actual native successor outcomes

STOP/resume **42834923867 passed one selected supporting method**, 166.805 seconds.
The unchanged executor observed unauthorized STOP/RESUME refusals, durable STOP
preserved across refusals/restart, authenticated RESUME reopening the same original
and repeated RESUME refusal while running. [Exact results/input hashes](stop-resume-native-results.json).
The executor's unbound physical-close/whole-case assertions remain unqualified;
this is not full lifecycle, APSL or platform acceptance.

Cold AOT **42834931436 started one method and completed none**, OS signal9.
Its new marker confirms **claim accepted**, after publication body and final
native custody returned. A later exclusion explicitly reports
`NATIVE_CLOSURE_UNKNOWN`, phase `room-jobs-through-native-settlement-and-delivery`,
elapsed `204982` versus deadline `234120` milliseconds: **before that deadline**.
Do not attribute this to delivery, final custody or a watchdog timeout. The
originating closure caller and any earlier caller failure are still unobserved;
no genuine SKU publication or financial-command event returned.
[Exact results/input hashes](cold-aot-native-results.json). Both downloaded APK
pairs matched source/signer metadata, sizes and SHA-256 values.

Next diagnosis is the native unknown-closure origin and the caller's pre-cleanup
failure. Any changed executor must preserve every assertion, fixture, expected
outcome, explicit synthetic opt-in and time limit, adding diagnostics only.
No unchanged native retry is justified.
