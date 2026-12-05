# Android API31 software runtime and bounded native results

Supporting [#55](https://github.com/ukkera/kmp-apps/issues/55) /
[#39](https://github.com/ukkera/kmp-apps/issues/39), with genuine fixtures in #59
and native history in #51. **Development incomplete; owner acceptance separate.**

## Tested source and artifacts

The installed signed pair is from
`6a7a3759bb825e437f38a969bdbfa67358a4ebd5`, not the subsequent uncommitted FOOD
binding increment. Official Android12/API31 default/x86_64 software emulation
established unlocked, responsive ADB/PackageManager/ActivityManager readiness with
unchanged framework processes across152.102 seconds. An explicitly extended
boot wait was used; the previous420-second readiness failure is not relabelled.

Both ordinary APK installations returned actual `Success` once. Artifact SHA256:

- Main: `cbd79fdecf77bafda1bf50bc847b3c4c358c98a36868c0628f8727de62f46ea1`.
- Test: `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a`.

## Actual instrumentation outcomes

| Selector | Result | Bounded scope |
|---|---|---|
| `AndroidApi24V1NativeKeySlicesTest#n02_n03_n07_originalNativeKeyNonexportabilityChallengeAndCloseReopenSlices` | PASS; actual `OK (1 test)`, exit0 | Native key nonexportability, possession challenge and actual close/reopen slice. |
| `AndroidApi24V1NativeKeySlicesTest#n02_n07_existingOnlyFreshProcessStartupSlice_noIndependentPreRestartIdentityComparison` | PASS; actual `OK (1 test)`, exit0 | Retained KEY_READY existing-only read/sign/close in a genuinely different process after completed force-stop and observed absence. No independent random-coordinate pre/post comparison. |
| `NativeRetailBaselineTest#nativeBaselineMatchesFrozenRetailFixture` | FAILED; `Process crashed.`, no completed JUnit | Unchanged synthetic retail baseline could not complete company setup. Host exit0/instrumentation code0 is not a pass. |

Native evidence reported SOFTWARE under the explicitly selected OS_ISOLATED
policy. This is not hardware-backed or StrongBox qualification, nor a silent
downgrade from a required hardware policy. The key selectors' historical API24
class name does not mean they ran on API24 here.

The retail run entered the company founding task, then reported body-admitted
and installer-credential-next. Self-SIG9 followed about30.013 seconds after task
entry. No installer-credential-returned, bootstrap-retention-returned,
validation-returned or replacement-returned marker was captured. This API31
failure is earlier than the separate API24 post-bootstrap-retention observation;
it does not establish a company-registry deadlock or a password algorithm defect.
The exact exclusion reason remains unproved. The native30,000ms deadline,
600,000-round KDF and all security checks were unchanged.

Ordinary owned emulator shutdown returned success; emulator and logcat processes
were confirmed absent. The synthetic AVD and original failure evidence remain
preserved. No repeated setup, automatic data reset or restored passing history.

## Remaining verification

Activity/service startup, complete enrollment/authentication/POS persistence,
stock/money/kitchen workflows, general restart, admitted RPC, API24 regression,
hardware protection and Apple/physical-device/owner acceptance are not qualified
by these two bounded passes. No owner-ready prototype or Feature completion.
Previous framework failures, timed-out UNKNOWN installs/AOT and API24 company
failures retain their original outcomes. Central implementation and verification
remain held; official P2pKit disclosure requirements remain independently tracked.

## Subsequent credential diagnostics

A source-reviewed diagnostic increment after `600c0c0` adds only constant,
best-effort return markers for factory acquisition, validated 32-byte derivation,
and the existing protected pepper callback. No password, salt, material, identity
or provider detail is logged. KDF/provider selection, cleanup, native deadline,
exclusion, key protection and recovery are unchanged. Synchronous logging adds
elapsed time; absence of a marker is inconclusive.

`./gradlew :core:security:compileAndroidMain --offline --console=plain` passed.
This is compilation and source review, not a crash fix or native setup pass.
The failed baseline above remains failed.

## Diagnostic APK assembly — 323ab58

Both ordinary signed `localTesting` APKs assembled successfully from production
revision `323ab589740bb5a7bd70c05f978572ad7cf466dd`. The initial D8 merge failed
with `OutOfMemoryError: Java heap space`; an ordinary targeted JVM-heap retry
passed without source or build-configuration changes. Actual `apksigner` checks
confirmed valid matching single signers; manifest inspection confirmed minSdk24,
isolated main/test packages and a nondebuggable launchable application.

- Main APK SHA256: `b31577b0d37e387e88da1f01d65c943b707ce35b3769a9e06839506cdd165c8e`.
- Test APK SHA256: `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a`.

Command: `./gradlew :apps:android:assembleLocalTesting :apps:android-runtime-tests:assembleLocalTesting --offline --console=plain`
(the successful retry used a command-line JVM heap adjustment).

**At the assembly checkpoint, installation, launch, native setup and runtime on
this pair were NOT_RUN.** The later runtime observations below supersede only
those unexecuted installation/readiness steps, not missing native POS results.
Signing and assembly do not qualify the earlier failed retail baseline, genuine
RPC, complete FOOD workflows or owner readiness.

## Subsequent signed diagnostic runtime — 323ab58

The signed `323ab589740bb5a7bd70c05f978572ad7cf466dd` main/test pair identified
above was installed on an official software-emulated Android 12/API31 runtime.
A new prospective framework gate qualified through three completed positive
observations spanning 192.45 seconds, with unchanged framework identities, boot
complete and user unlocked. Both exact packages were absent before installation.
Main/test installation returned genuine Success (122.58/1.60 seconds); matching
single signers, minSdk24, nondebuggable main and exact runner/target were checked.
Startup system ANRs were observed; this is not an ANR-free runtime guarantee.

One optional ordinary `cmd package compile -m speed -f` failed, exit 1, after
576.92 seconds. PackageManager reported:

```text
Failure: package com.ukkera.pos.local.testing could not be compiled
```

The captured ART fatal line ends literally in
`dex2oat did not finish after 570 seco`; installd then reported
`dex2oat error (256)` and PackageDexOptimizer's matching InstallerException.
This is a compiler/runtime-environment timeout, not the 1200-second host capture
or the unchanged POS 30-second native deadline. Full speed AOT is optional
preparation, not an application or security requirement.

**The original retail selector was NOT_RUN**, following this attempt's stopping
gate. No credential-return span, setup/authentication/business result or crash fix
is established. Earlier native failures and bounded key/startup passes remain
unchanged. These APKs predate the new empty FOOD and RETURN pending-history code.

Owned shutdown acknowledged, but emulator/logcat completed abnormally (139/255).
Actual owned process/serial/port absence was verified afterward; retained data
and failures were preserved. This is not a successful emulator-exit claim.
A future ordinary-ART invocation must independently qualify current runtime and
installed state; optional AOT failure is not a permanent instrumentation blocker.
No Feature closure, owner-ready prototype or central authorization is implied.

## Subsequent ordinary-ART boot — framework failure

A retained-data boot using the same official API31 software image and installed
`323ab58` pair attempted normal ART execution, without repeating optional AOT.
One completed observation showed boot complete, an unlocked user and responsive
PackageManager. The next observation lost the framework processes before the
required 120-second stable span. **Framework readiness FAILED; retail NOT_RUN.**
No new installation, application launch or instrumentation occurred in this boot.

The captured immediate failure chain was:

```text
ANR in com.android.networkstack.process
Killing ... com.android.networkstack.process ...: bg anr
java.lang.IllegalStateException: Lost network stack
FATAL EXCEPTION IN SYSTEM PROCESS: main
```

NetworkStack's service timeout named
`com.android.networkstack.tethering/.TetheringService`. ANR processing completed
late and killed NetworkStack; its loss then fatally terminated `system_server`
and Android created a replacement framework. A NetworkStack connection had
returned between the service timeout and ANR completion. No captured blocked
main-thread stack establishes a permanent deadlock. Slow startup/software
emulation is a plausible contributor, **not a confirmed complete root cause**.
The reviewed log contains no matching OOM/low-memory-kill marker; that is not
proof that every resource-related cause was excluded.

This was an Android framework failure before POS invocation, not a new application
failure, credential result or reproduction of the POS 30-second native deadline.
Owned runtime shutdown completed abnormally; subsequent process/device absence
was checked and retained synthetic data preserved. Previous successful installs,
optional AOT failure, two bounded key/startup passes and failed retail invocations
retain their source-specific outcomes. The installed pair predates current
FOOD/RETURN changes. Complete setup/authentication/business/restart/admitted-RPC
and owner readiness remain unverified; central remains held.

## Subsequent changed-CPU boot — same framework failure

One further retained-data boot kept the official API31/default/x86_64 image and
installed signed `323ab589740bb5a7bd70c05f978572ad7cf466dd` pair, changing the
virtual CPU count from four to two. No installation, AOT, reset, application
launch, fixture or security/deadline change was made.

**Framework readiness FAILED; retail NOT_RUN.** The required 120-second stable
span was not established. TetheringService again timed out; NetworkStack was
killed for its ANR, followed by `Lost network stack`, a system-process fatal and
framework replacement. The changed configuration did not fix this failure.
A complete underlying root cause or permanently blocked method remains unproved.

The public last-ANR query completed, but the replacement framework reported no
ANR since boot; it supplied no stack from the earlier NetworkStack failure.
No fresh package qualification or POS/native operation ran. Shutdown was
acknowledged, followed by abnormal emulator/logcat completion (139/255);
process/device/port absence was verified and retained data preserved.

Previous source-specific installs, AOT failure, bounded key/startup passes and
failed native invocations are unchanged. These installed APKs predate current
FOOD/RETURN source. No current native workflow, owner-ready build or central
authorization is established.
