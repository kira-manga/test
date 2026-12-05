# Android API 24 native compatibility increment

## API31 four-core software runtime —31 October 2026

The unchanged signed `6e247b5` application/test pair was selected for a separate
official API31/default/x86_64 revision3 runtime with four virtual CPUs, 4096 MiB
guest RAM, software CPU, SwiftShader and Vulkan disabled. No POS source, native
security requirement or frozen expectation changed for this observation.

- The original420-second readiness gate **FAILED**: the last original receipt
  at416.28seconds still had user0 BOOTING and no boot-completed property. Its
  installation/native test family remains **NOT_RUN**.
- A separately observed continuation of that same boot reached complete positive
  receipts at637.13,742.69 and856.00seconds: SDK31, boot completed, unlocked user,
  responding PackageManager and unchanged framework/boot identities. This establishes
  **218.87seconds of late framework stability**, not a pass of the original gate.
- No explicit system-server watchdog/fatal/death match was found in the captured
  logs for this attempt. Startup ANRs and slow services were observed. The earlier
  two-core watchdog failure is preserved; its root cause is not proved resolved.
- One ordinary main-APK installation timed out after90.01seconds, host status124,
  without a Success or error receipt: **installation UNKNOWN**. Guest dex2oat began
 32.85seconds after the installer started and verifier progress continued past the
  host timeout. That progress is neither completed installation nor a POS crash.
- Test installation, native-key selector, Activity launch and business assertions
  were **NOT_RUN**. Ordinary requested emulator shutdown subsequently exited139;
  this is a separate teardown anomaly, not the boot cause or a JUnit outcome.

The next installation needs a normal completion receipt with an observation window
suited to the demonstrated software-emulation latency, not weaker guest security,
KDF parameters, native action deadlines or assertions. The unresolved API24 company
action failure below is separate. No current Android workflow or owner-ready build
is established by these runtime observations.

## Latest signed-source API24 observation —31 October 2026

The source in the commit containing the current-payable record extends `213068f`
and includes the reviewed company-retention validation extraction. Ordinary signed
application/standalone-test assembly and matching signer/package/minSdk24 checks
passed. The application is nondebuggable; the runner targets its isolated package.

On official API24/default/x86_64 revision8 software emulation, boot/unlocked ADB
and framework readiness passed, with unchanged framework identities across121
seconds. Both APK installations succeeded. Exactly one unchanged frozen selector
`NativeRetailBaselineTest#nativeBaselineMatchesFrozenRetailFixture` then reported
`INSTRUMENTATION_RESULT: shortMsg=Process crashed.` No completed JUnit result
was produced; host exit0 is **not** a pass.

Both credential calls returned. `retention-returned` was absent. The application's
self-directed SIG9 occurred29.999 seconds after company-action entry and3.218
seconds after `retention-next`. This is consistent with the existing action
deadline, but the exact exclusion caller and which retention call was executing
remain unproved. Removing duplicate validation has **not resolved** this blocker.
No security/KDF/deadline or frozen expectations were weakened.

The fresh incomplete synthetic state and prior failures are preserved. API31+
runtime qualification, complete enrollment/authentication/business/restart/RPC
and owner acceptance remain unverified. This is a functioning API24 test runtime,
not a working retail-baseline or owner-ready prototype.

[Shared increment and verification limits](../food-current-unpaid-payable-20261031/README.md).


Scope: [#55](https://github.com/ukkera/kmp-apps/issues/55), shared platform Feature
[#39](https://github.com/ukkera/kmp-apps/issues/39), Epic
[#9](https://github.com/ukkera/kmp-apps/issues/9); automation #42/#59.
**Development remains incomplete; owner acceptance is separate (#61); central held.**

Initial API24 implementation `79a1ef6` extends `679c190b`. The standard
instrumentation correction is `bcf4d2b`; the focused P-256 correction extends that
revision. Older results below retain their original source-specific scope.
Verification applies to its production/test/build changes, not historical APKs.
Private signing material, generated binaries and raw operational logs are not committed.

## Implementation and bounded source review

- [Shared native-key policy](../../../../apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/AndroidNativeKeyPolicy.kt)
  sets the native API 24 floor and separates OS-isolated, secure-hardware and exact
  StrongBox guarantees. Android acquires genuine nonexportable keys and guards
  newer public APIs. Legacy hardware observations stay **kind unspecified**.
  Exact StrongBox requires API 31+ and actual qualifying evidence; no fallback.
- [Native files adapter](../../../../apps/pos/adapters/android-native-files/src/main/java/com/ukkera/pos/android/files/AndroidNativeFiles.java)
  uses public descriptor ownership and JNI/NDK header-defined atomic close-on-exec,
  final-component no-follow, actual flag inspection and streaming enumeration.
  Native owners retain closure uncertainty and never retry a consumed close.
- Security, client journals, setup/launch storage, physical recording/spool and
  report files use those compatibility boundaries. Older Android derives passwords
  with the same PBKDF2-HMAC-SHA256 parameters/encoding through the existing official
  provider, without global registration. API 24/25 supports proved default internal
  storage; unproved private adopted-storage identity explicitly refuses.
- Foreground-service notification/channel/type APIs are guarded. Official core-library
  desugaring supports existing `java.time` paths on API 24.
- Existing key-security enum values, schemas, encryption/AAD and physical-spool
  profile IDs stay unchanged. A bounded authenticated Keystore1→Keystore2 provenance
  join preserves original receipts only after the original anchor/header, owner,
  key and complete lineage are proved. Unknown provenance remains held.

Separate source review accepted the corrected native ownership, shared policy and
bounded spool continuity join. The native join now reuses the existing common
anchor-binding/root decoder rather than duplicating its framing. A bounded audit
of 18 additional Android production files found no remaining unconditional API>24
call in that scope; this is not a dependency/runtime qualification.

See [compatibility/security boundaries](../../../../docs/pos/ANDROID-COMPATIBILITY.md).

## Independent expectations and actual automated results

[Version 1](../../designs/android-api24-compatibility/README.md) was frozen before
execution wiring: **12 common +21 native/integration cases**. Implementations did
not supply its expected results. Harness corrections fixed public SDK cleanup
method and JUnit argument bindings; inputs/assertions/expected outcomes were unchanged.

Executed successfully:

```sh
./gradlew :adapters:android-native-files:assembleRelease \
  :core:security:compileAndroidMain --console=plain
./gradlew :core:security:jvmTest --console=plain
./gradlew :apps:android:assembleLocalTesting \
  :apps:android:assembleLocalTestingAndroidTest --console=plain
```

- Native release library compiled for all four application ABIs; affected Android
  security compilation passed.
- Security JVM: **147 methods, zero failures/errors/skips**, including five new
  common slices of C01/C02/C03/C06/C07. These are not whole-case passes.
- Updated signed application/test assembly, including the existing-only reader,
  passed in 1m23s. Android build-tools verified valid
  matching single signers, isolated package/runner identities, nondebuggable main,
  minSdk24 and packaged x86_64 JNI adapter. APK packaging is not runtime acceptance.
- Earlier plugin-classpath, build-heap and instrumentation-binding failures were
  corrected and rerun. They remain historical failures, not fabricated successes.

## Supported instrumentation packaging correction

The original nondebuggable application's built-in instrumentation APK contained a
separately shrunk desugaring runtime. Actual DEX inspection confirmed that it lacked
`LocalDate.parse` while the main APK defined it; ART selected the incomplete test
copy. Simply dropping that copy would also be insufficient: unchanged test code
uses `Instant.truncatedTo`, absent from the application's shrunk copy.

The standard [`com.android.test` module](../../../../apps/pos/apps/android-runtime-tests/build.gradle.kts)
now targets the same nondebuggable `localTesting` application. Its debuggable,
nonminified test APK uses the complete official desugaring runtime. Original test
sources, frozen assets, inputs and assertions are reused unchanged. No internal
Gradle task hook, test-only authority or security fallback is introduced.

Separate source review found no blocker. Corrected signed app/test assembly and
five selected existing gateway JVM regressions passed in **11m2s**, with zero
failures/errors/skips. A prior plugin-classpath configuration failure was corrected
by reusing the already loaded AGP plugin without a redundant version request.
Android build tools verified the same original matching valid single signer,
unchanged target/test packages and runner, minSdk24/targetSdk37, nondebuggable main
and debuggable standalone test. Actual test DEX defines both `LocalDate.parse`
overloads and `Instant.truncatedTo`. The later preserved-data run installed this pair and passed the formerly missing time calls before native preparation; neither native method passed (see below).

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting \
  :adapters:app-gateway:jvmTest \
  --tests com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecordIndependentPolicyTest \
  --tests com.ukkera.pos.app.gateway.independent.sessionpresentationv1.SessionGatewayFrozenPolicySlicesTest \
  --console=plain
```

The native owner additionally logs only exception kind, native errno and four
static source locations for uncertain native failures. It never logs messages,
causes, paths, inputs, identities or key data; original refusal/retirement/close
rules remain unchanged. This is diagnosis, not a repaired enrollment result.

## Runtime results

The API31 default x86_64 software runtime reached boot complete, credential
availability and unlocked user state twice. Both subsequent stability intervals
failed before APK installation: first a main-handler watchdog kill after sustained
CPU/scheduling delays, then a recovered-process fatal
`IllegalStateException: Lost network stack` following system-service ANRs. Permission
initialization completed in this run. RAM exhaustion and a permanent deadlock are
not established; this is not an application crash or failed POS assertion.

The attempted framework timeout property was rejected and never became active.
Console shutdown removed the runtime/ADB entry but the emulator exited with SIGSEGV;
that separate shutdown defect is retained. No APK installation, Activity launch,
native method or retail baseline executed. Runtime tests remain **NOT_RUN**, not PASS.
The official API24 default x86_64 revision8 image then booted in software mode.
Actual API24/x86_64, boot completion, responsive ADB, documented Android7 unlocked
user state and the same `system_server` were observed across seven checks over
187 seconds. Android7 reports started-user state numerically: official AOSP defines
3 as `RUNNING_UNLOCKED`; the newer credential-availability property is absent.
Native test inputs also independently require public `UserManager.isUserUnlocked`.

Both signed APK installs returned `Success`. The nondebuggable x86_64 main and exact
runner/target were checked after installation. Real MainActivity startup returned
`Status: ok`, drew in5843ms and remained resumed/focused with its process present
at the follow-up. The Activity was explicitly stopped before native instrumentation.

| API24 exact execution | Result |
| --- | --- |
| N18 descriptor identity/access/flags/read-only refusal slice | PASS, one selected native method |
| N19 final-component file/directory symlink refusal slice | PASS, one selected native method |
| N20 empty/three-name streaming slice | PASS, one selected native method |
| N02/N03/N07 fresh pairing-key acquisition/signing/reopen host | FAIL at acquisition: `STATE_UNCERTAIN`; signing/KeyInfo/reopen assertions were not reached |
| Existing-only fresh-process key reader | NOT_RUN: successful `KEY_READY` prerequisite absent |
| Unchanged native retail baseline | FAIL before preparation: missing `j$.time.LocalDate.parse(CharSequence)` in the instrumentation APK's desugared runtime |

The three passes each have genuine single-test JUnit completion. The two failing
invocations returned host exit0/instrumentation -1 but actual JUnit failures; those
transport values are **not passes**. ART also reported duplicate desugared time
classes in main/test APKs. This original packaging failure is historical: the later installed correction
passed the time calls before a separate native preparation refusal. No production
key/login/business pass follows from that advancement. Failed or unknown state was retained, not reset or automatically retried.

The original API24 system server remained unlocked/ready through the final pre-stop
probe, without a captured framework watchdog/fatal/ANR. Console stop removed the
owned runtime/ADB entry; emulator exit was SIGUSR1, not a normal-exit claim. The later
preserved-data cold relaunch is recorded below. No whole compatibility case,
full enrollment/authentication/business/restart or owner readiness is established.

The new existing-only native-key reader is separately reviewed. Its eventual scope
is current usability of internally authenticated retained key state after an actually
observed fresh process, without independent pre/post random-coordinate comparison.
It cannot substitute for whole N09/N12/N14 or complete enrollment/master recovery.
[Case map](TEST-MAP.csv) distinguishes bound slices from full cases.

## Confirmed API24 EC-provider defect and focused correction

On `bcf4d2b`, both signed APKs updated successfully on the preserved API24
installation using ordinary `install -r`. PackageManager retained the original
UID/data-directory/signature metadata; no fixture reset occurred. A previous
installed base-APK reread failed, so byte-for-byte native-data preservation is
not inferred from those metadata observations.

- The existing-only reader failed before ready-key/signing assertions. Its safe
  diagnostic identified `NoSuchAlgorithmException` at
  `AlgorithmParameters.getInstance` → `AndroidP256Primitives.publicKey`.
  Public boot count was actually present; missing boot-count evidence is not
  the supported cause of this invocation.
- The one justified retail retry passed the previously missing desugared time
  calls and reached real native preparation. It failed/held at company/head
  preparation, with `proveEc` → `createProof` refusal. Its underlying exception
  was not exposed: equivalence with the reader defect is not established.
- Each invocation executed one JUnit method with one failure. Instrumentation
  transport completion is not a pass. The original incomplete/unknown target
  and retail state remain preserved; neither is automatically prepared again.

The focused production correction replaces only the optional EC parameter-service
lookup with an explicit spec built from the adapter's existing exact P-256
constants. Input/returned-key curve checks, unsigned coordinate bounds, curve
membership, native keys, signatures, low-S rules and persisted bytes are unchanged.
Separate source review found no blocker: Android 7's
[AOSP EC factory](https://android.googlesource.com/platform/external/conscrypt/+/android-7.0.0_r1/src/main/java/org/conscrypt/OpenSSLECKeyFactory.java)
accepts the explicit spec, and its
[group mapper](https://android.googlesource.com/platform/external/conscrypt/+/android-7.0.0_r1/src/main/java/org/conscrypt/OpenSSLECGroupContext.java)
recognizes the same `prime256v1` domain without `AlgorithmParameters("EC")`.

[Independent P-256 version 1](../../designs/android-p256-public-point-compatibility/README.md)
freezes six cases and 25 variants before execution wiring. These cover exact
coordinates/domain parameters, fixed-width/high-bit/zero coordinates, ECDSA
interoperation and invalid point refusal. Native custody/original-state cases
remain separately owned by the original compatibility freeze. The signed app and standalone-test APKs compiled successfully after one D8
heap failure. The focused Android host task passed **six JUnit methods /25
primary variants**, zero failures/errors/skips. It binds the actual Android
production decoder, but uses the host JCA provider, not an Android OS provider.
The signatures, exact mathematical domain, immutable inputs/existing keys and all
15 rejection fixtures are asserted. These are host regression results, not native
private-key, whole-case or enrollment passes.

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --console=plain
./gradlew :core:security:testAndroidHostTest \
  --tests com.ukkera.pos.security.independent.androidp256publicpointv1.AndroidP256PublicPointCompatibilityV1HostTest \
  --console=plain
```

Build tools verified valid matching single APK signers, minSdk24/targetSdk37,
nondebuggable main, debuggable test, unchanged packages/runner/target and all four
application ABIs. The retained and separate fresh API24 installation results are below;
the newer-profile attempt remains unqualified (below). The frozen design
records its pre-execution NOT_RUN state; current results belong here and in
[the case map](TEST-MAP.csv), not in modified frozen expectations.

## Corrected retained API24 invocation — `801a980`

The original reusable API24 installation booted again. Three supported
unlocked/ADB/PackageManager observations spanned63 seconds with unchanged
`system_server`; actual boot count was4. Both ordinary `install -r` updates
succeeded with unchanged package UID/data-directory/signature metadata. These
metadata are not byte-for-byte private-data or original-key identity proof.

The one existing-only method **FAILED**: one JUnit test, one failure at
`Existing-only startup slice requires known KEY_READY state; preserve all other state`.
The earlier `AlgorithmParameters` exception was not observed in this invocation.
Reaching the retained-state guard is not a native key/signing pass and grants no
permission to prepare or repair unknown original state. No retail retry or state
reset occurred on that installation. Owned runtime cleanup was verified; the
emulator exited with SIGUSR1, not normal exit0. Subsequent separate synthetic and newer-profile results are recorded below;
they do not change this original retained-state failure.

## Remaining verification and functionality

No whole AC24 case is established by the bounded common assertions. Native
enrollment/company/master admission, authentication/throttles, current Master
authorization, protected SQLite, complete sale/return/close, process restart,
lost responses/retries/concurrency, backup restoration and admitted LAN RPC require
their genuine production bindings and actual executions. Exact native I/O fault,
atomic exec-inheritance and production enumeration-budget variants remain gaps.

API 28–30, physical secure hardware/StrongBox, supported in-place OS upgrades,
adopted-storage qualification, OEM lifecycle and physical peripherals are not
verified by source checks or software-emulator observations. Official P2pKit
remains subject to [upstream #531](https://github.com/p2pKit/P2pKit/issues/531) for
dependent protected remote serving. No security bypass or maintained SDK fork is
introduced. All original business/platform requirements remain in scope; no Feature
closure, owner-ready prototype or production acceptance is claimed.

A preserved-data API24 cold relaunch separately completed seven supported
unlocked/ADB/same-system-server observations over186 seconds. One SystemUI
`TIME_TICK` startup ANR was captured: this is limited readiness/reuse evidence,
not an ANR-free UI or application-restart pass. Public boot count was genuinely
2 and the standard Android7 framework ancestry alias resolved correctly; no
missing-boot-count or ancestry root cause is established. No app/key/business
operation ran in that diagnostic relaunch. Native state and prior failures remain
preserved. The later failed existing-only and corrected retail executions are
recorded above; they did not grant permission to prepare unknown state again.

## Separate fresh API24 installation — `801a980`

The same reviewed signed pair installed successfully on a separate synthetic
API24/default/x86_64 revision8 runtime. Software boot completed, public user
state was unlocked, ADB/PackageManager remained responsive and the same
`system_server` was observed across three checks spanning64 seconds. Actual
boot count was1. MainActivity returned `Status: ok`, drew in5105ms and was
observed resumed/focused with its process present. It was explicitly stopped
before instrumentation.

| Exact selected execution | Actual result |
| --- | --- |
| N02/N03/N07 fresh native-key/nonexportability/challenge/tamper/close-reopen slice | **PASS**, one JUnit test,8.813s |
| Existing-only retained-key reader after force-stop and observed process absence | **PASS**, one JUnit test,4.376s |
| Unchanged retail baseline with explicit `OS_ISOLATED` | **INCOMPLETE**, `shortMsg=Process crashed.`; no JUnit completion/count/pass |

These key passes use the actual AndroidKeyStore and production key adapter.
The reader proves current retained-key usability, not an independent comparison
of random coordinates before and after process restart. All complete compatibility
cases and full enrollment/master/business recovery remain unverified.

During retail, Android's Process log recorded the application issuing SIG9 to
its own PID, followed by ActivityManager's process-death observation. No captured
caller/reason, Java exception or native tombstone establishes the cause. A native
operation deadline is a hypothesis, not a confirmed diagnosis; neither memory
exhaustion nor a successful setup/login/baseline is inferred. The framework was
still unlocked/responsive with the same `system_server` after the application died.
The incomplete retail fixture remains preserved without retry/reset/repair.

Owned runtime/ADB/PID/port removal was verified. Emulator exit138/SIGUSR1 and
logcat exit255 were observed, not reported as normal exits. The original retained
API24 failure above remains separate; fresh successes do not repair its state.
No protection fallback, timeout relaxation, whole-case pass, owner-ready build or
central authorization follows from these bounded results.

## API35 software runtime — readiness not established

One official API35/default/x86_64 revision2 software boot was attempted with the
same reviewed `801a980` APK pair selected, without rebuilding. Within the
420-second boot bound, actual API35 and the original `system_server` were
observed. At the final bounded sample (+410s), ADB/PackageManager responded but
user0 remained `BOOTING` and `sys.boot_completed` was not1. No unlocked
three-sample stability gate was established.

**No POS APK installation, Activity launch or instrumentation assertion executed
on API35.** Key, native I/O and retail methods are NOT_RUN on this profile. The
AVD and its unknown boot state were preserved, not reset or automatically retried.
This is an incomplete bounded software boot, not evidence of an application
defect or proof that the image can never boot. API31's earlier distinct fatal
failures remain historical. API24 provides a working installed software runtime
for its bounded observed capabilities; newer-runtime qualification remains open.

## Diagnostic follow-up and separate API24 retail attempt — `86f0463`

A bounded worker-entry breadcrumb records only a static native action class name.
It runs outside the lifecycle gate under the already-armed watchdog; no logging
precedes process-exclusion signals. Separate source review found no blocker.
The affected Android security compilation succeeded:

```sh
./gradlew :core:security:compileAndroidMain --console=plain
```

The diagnostic was subsequently packaged in the signed application/test pair from
`86f04631be08c7e181d7087eba79658d6b2afca3`. Ordinary installation of both APKs
succeeded on a separate two-core API24/default/x86_64 software runtime. Three
positive readiness observations spanned188 seconds: unlocked user, responsive
ADB/PackageManager/ActivityManager, unchanged system-server/SystemUI processes and
boot count. No framework ANR, watchdog, fatal event or restart was captured during
this launch/install/test observation. This is bounded runtime availability, not
proof of all Android devices or long-term stability.

The unchanged `NativeRetailBaselineTest#nativeBaselineMatchesFrozenRetailFixture`
was invoked once with its explicit synthetic-data and `OS_ISOLATED` inputs.
**NOT PASS:** instrumentation reported `shortMsg=Process crashed.` and
`INSTRUMENTATION_CODE: 0` after61 seconds, without successful JUnit completion.
ADB host exit0 is not a test pass. Application startup, complete setup,
authentication, retail effects and recovery assertions are not qualified.

The final static worker-entry breadcrumb was
`AndroidLocalProvisioner$companyFoundingPasswordTask$1`. About30 seconds later,
the same application PID logged self-directed SIG9, then ActivityManager observed
its death. The breadcrumb precedes task execution: it does not prove entry into a
particular task-body phase or identify the exclusion caller. The ordinary public
crash buffer was empty. A deadline is a hypothesis, not a demonstrated cause;
no KDF, security, native-close or deadline policy was relaxed.

After return, the framework remained unlocked/responsive with unchanged processes
and boot count. The owned emulator was stopped and its process/ports/ADB entry
removed; its userdata and unknown application state were preserved. No reset,
repair or repeat retail invocation occurred. Earlier `801a980` key passes and
incomplete retail result remain distinct, source-specific evidence. API31/API35
qualification, whole native workflows and owner readiness remain open.

## Company-founding phase diagnosis — source follow-up

A subsequent source review confirms that one admitted company-founding native
action has an absolute30,000ms deadline. Installer and head credentials each
derive PBKDF2-HMAC-SHA256 with600,000 iterations, then use distinct protected HMACs.
On API24 the existing private official BouncyCastle provider supplies PBKDF2.
The native work owner can request self-SIG9 for deadline, clock/identity, unknown
close or cleanup faults. The observed timing is consistent with deadline retirement,
but source review alone does not identify the runtime caller or measure KDF duration.

Seven fixed, best-effort phase markers now distinguish admitted body, installer/head
credential calls and final retention. They contain no inputs, IDs, paths, key data,
exception messages or timing probes, and run outside the lifecycle monitor while
the original watchdog stays armed. No operation, security, KDF, format or native
custody/deadline behavior changed. Source review found no blocker, and affected
Android security compilation **passed** with the normal Gradle command above.
These later phase markers have **not been packaged, installed or runtime-executed**;
they are diagnostic code, not a demonstrated initialization fix. The `86f0463`
runtime failure above remains unchanged.

## Fresh API24 boot/install and bounded AOT diagnostic — 31 October

The ordinary signed pair built from `932d455` plus the reviewed three-file FOOD
quotation-verification increment (before quotation storage additions) was tested
on a separate official API24/default/x86_64 revision8 software runtime. Three
unlocked/ADB/PackageManager/ActivityManager checks spanned130 seconds with unchanged
`system_server` and SystemUI. No framework ANR/fatal/watchdog/restart was captured
in those readiness samples. Both APKs installed once successfully; public package/
runner/signature/debug-policy checks matched. This is bounded boot/install evidence,
not complete emulator or application acceptance.

The standard main-package `cmd package compile -m speed -f` was supported, but its
one invocation reached the180-second host timeout (exit124) with no terminal guest
result. Compiler progress remained visible afterward and PackageManager reported
`invalid[]` dexopt status; neither observation establishes completed or failed guest
compilation. **Guest completion UNKNOWN; test-package AOT and frozen retail
instrumentation NOT_RUN.** No Activity/key/setup or native company-phase/caller
assertion ran. Normal owned shutdown was confirmed; prior unknown installations
and failure evidence remain unchanged. No security/KDF/deadline or source behavior
was weakened.

Applicable APK identities:

- Main: `767942f3dc8ca7105e48739169ed98a26de9475ad6a47bbfe1ae289bc82b10be`
- Test: `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a`

Later source compilation or tests do not retroactively change those artifact
contents or qualify their unexecuted setup/login/retail/restart/RPC workflows.

## Later phase/thread runtime observation —31 October

A separate API24 software runtime booted unlocked, stayed responsive across187
seconds and successfully installed both earlier signed APKs. One unchanged frozen
retail selector returned `Process crashed.` without a completed JUnit pass. Both
installer/head credential calls returned; registry retention did not report
completion. Same-worker self-SIG9 occurred30.001 seconds after company task entry,
7.852 seconds after retention-next. Exact exclusion reason/retention branch remains
unproved; timing does not establish the cause. This supersedes a password-only
stall hypothesis, not the preserved failure/unknown results above.

The APKs predate the durable quotation integration. No current FOOD/native
business, setup/restart/RPC, API31+, hardware or owner acceptance follows. The
ordinary emulator shutdown completed and the owned runtime was confirmed absent.

## Separate API31 framework failure —31 October

An official Android12/API31 software runtime did not establish stable unlocked
readiness. Its boot-completed report arrived after the420-second readiness bound;
the framework then died before any POS installation. Watchdog reported
`Blocked in handler on main thread (main)` and killed `system_server`. The sampled
stack was in network-stack service registration through
`INetworkStackConnector$Stub.asInterface`; a later permission-controller
`DeadSystemException` followed framework death. This attempt did not capture
`Lost network stack`; older failures must not be attributed to this run.

The framework failure is confirmed; its deeper cause is not. Slow software
emulation is observed, not proof of a permanent deadlock or a POS defect. The
emulator's shutdown-time crash occurred after requested shutdown and is not the
root boot failure. APK installation, Activity launch and all native POS assertions
were **NOT_RUN**. No API31 application compatibility pass or failure follows.
The separate API24 company-initialization failure and all preserved UNKNOWN
outcomes remain unchanged. Central implementation and verification remain held.

## Bootstrap-retention boundary — `6e247b5`

The signed pair from `6e247b54cf8a4f468b4caa278927092f95758000` installed once
successfully on an official API24/default/x86_64 revision8 software runtime.
Unlocked user, responsive framework/ADB/PackageManager and unchanged framework
processes were observed across125.201 seconds; readiness was established within
420 seconds of launch. This is bounded boot/install availability, not whole-platform
or application acceptance.

One unchanged frozen retail baseline invocation **FAILED: `Process crashed.`;
no completed JUnit result.** Host exit0/instrumentation code0 is not PASS.
Both credentials returned. The positive `bootstrap-retention-returned` marker
proves `retainEnrollmentStart()` returned. Same-process self-SIG9 followed29.999
seconds after company task entry,6.322 seconds after that marker; no final
`retention-returned` was captured. This narrows the observed boundary to subsequent
company retention, but does not establish its exact failing branch or exclusion
caller. The diagnostic is not a fix; deadlines, KDF and security were unchanged.
The failed installation's unknown application/key state remains preserved.

Main APK SHA256: `6fc5a74d06cb5f1d812206e56f54ca15151538ed6ec2e7a2131edc699ed9885f`.
Test APK SHA256: `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a`.

Framework readiness remained unchanged after failure. Owned runtime shutdown and
absence were confirmed. No full setup/login/business/restart/admitted-RPC,
API31+ or owner acceptance is established. The later quotation/routing source
increment was not present in this APK pair. The separate API31 framework failure
above remains a pre-installation blocker, not this API24 application crash.

## Retained API24 existing-key startup — `323ab58`

The retained API24 software runtime established unlocked, responsive framework
readiness:137.783 seconds of unchanged `system_server`/SystemUI/boot identity,
inside the600-second boot bound. Ordinary matching-signer main/test updates both
returned **Success** and retained application data. These are the signed
`323ab58` artifacts, not the newer FOOD/RETURN source.

One existing-only selector actually ran after observed main/test process absence:

```text
AndroidApi24V1NativeKeySlicesTest#n02_n07_existingOnlyFreshProcessStartupSlice_noIndependentPreRestartIdentityComparison
```

**FAILED: one JUnit failure**, with the actual error:

```text
Actual production native target open unresolved: STATE_UNCERTAIN; no replacement or fallback
```

JUnit reported1.244 seconds; the host command completed in10.540 seconds without
its120-second timeout. Host exit0 and instrumentation code-1 do **not** mean PASS.
There was no established prior KEY_READY cut for this retained runtime. The
result confirms fail-closed refusal, not the exact cause of uncertain custody or
successful existing-key recovery. No fresh-key preparation, reset, orphan adoption,
AOT, retail fallback or repeated selector followed. No Activity/service or complete
setup/authentication/business/persistence/restart/admitted-RPC workflow was tested.

### Subsequent source/log diagnosis — 1 November 2026

The preserved failure stack reaches `AndroidSelfOwnedEnrollmentSource.kt`,
`AndroidSelfOwnedEnvironment.existingDirectories`: `Os.lstat(noBackup.path)` raised
`ErrnoException` before target namespace or key access. The wrapper returned the
unchanged `STATE_UNCERTAIN` refusal but discarded that call's numeric errno.
Missing ancestry, access denial and other I/O failures therefore remain
undistinguished. This is not evidence of a P-256 recovery defect or a 30-second
native deadline.

The existing-only test requires a genuine previously completed KEY_READY target;
that origin was not established for this guest. Correct the fixture provenance
before another recovery assertion, rather than creating replacement ancestry or
keys to make this failure pass. No code, build, native/ADB invocation or repair was
performed for this diagnosis; the failed execution remains **FAILED**.

Applicable artifact identities:

- Main: `b31577b0d37e387e88da1f01d65c943b707ce35b3769a9e06839506cdd165c8e`
- Test: `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a`

Before updating, the PackageManager-declared APK pulls failed because the declared
files did not exist, so unchanged installed bytes were not established by that
observation. Successful subsequent updates do not retrospectively correct it.
Owned emulator-console shutdown returned0; runtime/capture/monitor absence was
confirmed. Exact process completion codes were unavailable, not fabricated.
Prior API24/API31 failures and unknown states remain preserved. Full minSdk24
workflow compatibility, native recovery, current APK and owner readiness remain
unverified; central implementation and verification remain held.
