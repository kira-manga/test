# Shared retained native-operation timing policy — 11 November 2026

Status: **existing security regressions and affected platform compilation passed**
at clean source `388400d9`. This is an incremental shared-policy extraction;
Desktop/Apple native ownership and complete application composition remain unfinished.
[Exact source, counts, report hashes and limitations](results.json).

`SelfOwnedNativeOperationBudget` now owns the existing immutable invocation-token
association, overflow-safe 30,000-ms deadline, expiry comparison and diagnostic
phase transition to undelivered disposal in `commonMain`. Disposal preserves the
original token and deadline and cannot obtain a new allowance through that phase
transition. Native action/Room admission and actual final-owner close retain the
existing admission sites. Final-owner close still waits for the prior actual
invocation to finish before admission. Diagnostic phase labels are unchanged.

Android consumes that policy and retains its actual PID/UID and OS elapsed-time
observations, monotonic sampling, atomic holder and owner gate, independently
scheduled watchdog, exact-process exclusion, task/Room custody, cancellation and
delivery coordination, process lease, actual-close checks and release. The shared
value grants no native observation, key, history, employee or Master authority.
Persisted/wire formats, credential algorithms and the original unsplit budget
are unchanged. No STORAGE/PEPPER provider or Desktop/Apple owner is supplied by
this extraction.

## Verification

From `apps/pos`, using JDK 21 and the configured Android/Kotlin Native toolchains:

```sh
./gradlew :core:security:jvmTest --tests '*' \
  :core:security:compileAndroidMain \
  :core:security:compileKotlinIosArm64 \
  :core:security:compileKotlinIosSimulatorArm64 --console=plain
```

One run at clean source `388400d9`: **BUILD SUCCESSFUL in 2m 19s**.
All four requested tasks executed. The full existing security JVM selection
reported **447 methods / 45 suites: 423 passed, 0 failures, 0 errors, 24 skipped**.
The skipped methods are the macOS Keychain (9), Windows DPAPI (10) and Windows
original AES-GCM (5) native selections on Linux; none is counted as a pass.
Android compilation and both iOS Kotlin target compilations passed. Existing
Kotlin warnings and Gradle deprecation notices remain non-failing.

All **72 existing security test source files** are unchanged. No frozen cases,
expected outcomes, test fixtures or assertion helpers were edited. Prior XML
was retained before running; exact new XML hashes and method statuses are in the
results file. Raw logs and reports remain local. The production diff was inspected
by its implementer; no independent source review is claimed.

## Unverified scope

No independently frozen isolated native-deadline design was located, and the
implementer authored no replacement cases or oracles. The existing security JVM
regressions do **not** directly exercise the Android supervisor or the new timing
helper. This run does not qualify actual native clock/watchdog behavior,
cancellation/late return/disposal timing, process exclusion, native lease release,
Room cleanup interleavings or the unsplit-budget runtime boundary. Those focused
expectations/execution remain outstanding; compilation does not close that gap.

No native link, package, installed execution, Desktop/Apple owner composition,
complete setup/authentication/LAN/restart workflow or owner acceptance ran.
Missing code remains development work. #55/#56/#57/#59 and Epic #3 stay OPEN;
central stays held. The auxiliary repository stays PUBLIC; no Actions, PR,
release, visibility change, financial redispatch or cleanup campaign ran.
