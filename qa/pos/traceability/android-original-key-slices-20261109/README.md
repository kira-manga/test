# Android original-key native slices — 9 November 2026

**PASS: six selector executions**, two unchanged selectors on each of API 24,
35 and 37. This is bounded native execution, not whole-case N02/N03/N07 acceptance.

- [Hosted run 42687218267](https://github.com/kira-manga/test/actions/runs/42687218267).
- Harness source: `4bc278ae5926d1728ac94a6bc57cc76a99781a92`.
- Auxiliary snapshot: `d434762380b9a70500b08eb1c8f6daabad8aa43a`.
- Application source: `afc7f369c866f1e74581c683fdb7a336beb24e9e`.
- Instrumentation source: `896c1c17bdf7d20f39003d5981cdf98515f85d03`.
- App/test bytes and retained signer are unchanged from the
  [native campaign input identities](../epic3-native-qualification-20261109/README.md#exact-android-inputs).

The existing `AndroidApi24V1NativeIoSlicesTest` methods ran individually:

```text
n02_n03_n07_originalNativeKeyNonexportabilityChallengeAndCloseReopenSlices
n02_n07_existingOnlyFreshProcessStartupSlice_noIndependentPreRestartIdentityComparison
```

Each invocation returned `OK (1 test)` without changing its assertions. Before
the second selector the script force-stopped the target and required that no target
PID remained. The subsequent native log uses a different process PID on each API.
This proves the observed process boundary and existing-only test execution; it
does not invent an independent random identity comparison before and after restart.

| API | Artifact | First / second observed target PID | Result |
| --- | --- | --- | --- |
| 24 | [13706230308](https://github.com/kira-manga/test/actions/runs/42687218267/artifacts/13706230308) | 4089 / 4144 | 2 selector executions passed |
| 35 | [13706090731](https://github.com/kira-manga/test/actions/runs/42687218267/artifacts/13706090731) | 2827 / 3334 | 2 selector executions passed |
| 37 | [13704653553](https://github.com/kira-manga/test/actions/runs/42687218267/artifacts/13704653553) | 2721 / 3249 | 2 selector executions passed |

All observed native key evidence is **SOFTWARE**, under explicit **OS_ISOLATED**
policy. No hardware-backed/StrongBox enrollment is claimed. The second selector's
logcat also retains earlier lines from the first invocation; counts come from the
separate instrumentation result files, not duplicate log lines.

The artifacts retain exact APK inputs, signer reports, source/run provenance,
selector results, process-boundary statement and crash/native logs.
[Result hashes and source bindings](results.json) identify the six retained result
files. Native provisioning/enrollment, a complete installed Master/Client,
financial application, physical hardware, crash/power-loss and owner acceptance
remain unqualified.

## Additional runtime profiles — 10 November 2026

The latest clean APK `ecc42c630f4111c006767fea5138d37df769320a` and unchanged
runtime-test APK `6bec2af6` executed the same two selectors on two additional
fresh emulator profiles: **4 selector executions, zero failures/errors/skips**.
The exact prechecks require requested SDK/ABI and, for the 16 KiB profile, shell
page size 16,384 before installation. Both runs used auxiliary snapshot
`8d408c038154c52a4d5e66db1a74f7c0a728e7df`.

| Runtime | Run / artifact | Observed first / second target PID | Result |
| --- | --- | --- | --- |
| SDK24, x86 | [42754559862](https://github.com/kira-manga/test/actions/runs/42754559862), `13735735017` | 3540 / 3593 | 2 passed |
| SDK35, x86_64, official `google_apis_ps16k`, 16,384-byte pages | [42754564398](https://github.com/kira-manga/test/actions/runs/42754564398), `13734528984` | 2974 / 3943 | 2 passed |

Each first selector explicitly prepared synthetic original key state. After the
observed force-stop/target-PID absence, the second selector reopened existing
state. All reported key evidence remained **SOFTWARE / OS_ISOLATED**. The second
logcat contains earlier lines; counts come from the separate result files.
[Exact pair/provenance, observations, counts and output hashes](legacy-x86-page16k-results.json).

The actual class is `AndroidApi24V1NativeKeySlicesTest`; the earlier paragraph's
`NativeIoSlicesTest` label was a documentation typo. No test selector, input,
assertion, native deadline or expected value changed. These runs add bounded
32-bit/16 KiB-emulator original-key execution. They do not establish physical ARM,
hardware-backed/StrongBox keys, an independent random pre/post identity comparison,
full history/setup/ACK, Master/Client, financial or owner acceptance.
