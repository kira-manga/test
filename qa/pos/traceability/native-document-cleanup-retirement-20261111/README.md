# Native document cleanup ownership — 11 November 2026

The shared document cleanup owner now observes native obligations that outlive a
cancelled caller. Native Android, desktop and iOS adapters expose one retained,
negative-only cleanup tracker. A cancelled coroutine does not clear an outstanding
OS request or certify a failed native close. Shutdown and the existing successor
sign-in gate remain pending while those obligations exist.

Android retains an outstanding Activity result until actual delivery or abandoned
output cleanup. Desktop retains a FileDialog until disposal completes and the
actual dialog is no longer displayable. iOS retains the exact picker through
presentation and dismissal completion, with duplicate completion fenced. Native
read calls retain their obligation until they return; failed cursor, stream,
channel or descriptor close retains negative evidence. Consumed iOS descriptor
numbers are not reused as retry handles. Failed output cleanup retains its exact
destination; a later conclusive cleanup resolves only that holder. A successful
unrelated callback cannot clear another failure.

The ordinary data-only source port remains supported. Its late private snapshot
is destroyed/refused after retirement, while the established detached-source
account-switch schedule remains unchanged. No Master authorization, persisted or
wire format, credential journal, original financial identity, signing/custody
boundary or native operation budget changes.

## Existing requirements and execution bindings

Four supporting L1 methods wire unchanged
[STC-S03, STC-S12, STC-S13 and STC-S15 expectations](../../freezes/session-terminal-cleanup-v1/cases.md).
They exercise cancellation followed by shutdown, successor sign-in while a
controlled native completion is outstanding, and unrelated/duplicate completion
while a separate exact holder remains unconfirmed, and retirement before native
request registration. The common cleanup tracker,
registry and runtime execute; native completions and employee-session projections
are controlled DATA. These are implementer-wired slices, not independent design,
review or complete frozen-case qualification.

The ten prior lifecycle methods, existing documentary controller tests/fixtures,
and frozen expectations remain unchanged. Bindings record the parent revision and
exact exercised file hashes. Raw reports and attempted sources are retained
locally; machine configuration and private paths are not published.

- [Initial full-run binding](preexecution-binding-full.json).
- [Corrected full-run binding](preexecution-binding-full-successor.json).
- [Final admission/cancellation binding](preexecution-binding-full-final.json).
- [Execution results and XML hashes](results.json).

From `apps/pos`, the verification command is:

```sh
./gradlew :ui:app:jvmTest :ui:app:compileAndroidMain \
  :ui:app:compileKotlinIosArm64 :ui:app:compileKotlinIosSimulatorArm64 \
  --console=plain
```

## Verification

The first attempt failed Android compilation because the tracked-close callback
needed Kotlin's `crossinline` declaration (`BUILD FAILED in 1m 37s`). JVM tests did
not execute in that attempt; copied predecessor XML is not counted as a current
result. The attempted sources, log and predecessor reports remain retained.
Only the callback declaration changed for the successor; no test body, assertion,
input or expected outcome changed.

The first successor passed **571 UI JVM methods / 72 suites**, with **zero
failures/errors/skips**, together with Android, iOS device and iOS simulator UI
Kotlin compilation (`BUILD SUCCESSFUL in 4m 59s`). Source/frozen bindings stayed
unchanged throughout that run.

Subsequent source inspection found two admission/cancellation races. A native
source call now enters shared retained selection custody before entering its
adapter; retirement cannot pass through the interval before native request
registration. An already-cancelled iOS request settles before picker construction.
The final binding adds one supporting STC-S12/S15 slice for native acquisition
before OS registration. All prior test bodies/assertions and frozen expectations
remain unchanged. This slice uses a controlled pre-registration barrier, not OS
execution. The prior passing run remains bound to its own earlier sources.

The final source passed **572 UI JVM methods / 72 suites**, with **zero
failures/errors/skips**, including all **14 lifecycle methods**. Android, iOS
device and iOS simulator UI Kotlin compilation passed (`BUILD SUCCESSFUL in
6m 41s`). Exact source/frozen hashes remained unchanged during
execution. Earlier attempts and their separate bindings remain preserved.
Existing documentary account-switch coverage passed unchanged.

## Limits and remaining work

Kotlin compilation and controlled common tests do not establish actual Activity
result delivery, AWT picker disposal, UIKit completion, native input/output close,
process restart or installed-platform behavior. No native runtime test, package,
stored authentication/RPC/private-resource integration or financial operation is
executed by this increment. Full STC cases and native campaign requirements stay
open. A shared safe retry entry point for retained native failures that never
returned to the common destination registry remains implementation work. Broader
exact-owner retirement/replacement and platform composition remain open in #14/#50/#59 and Epic #3. Owner acceptance remains separate.

The prior unresolved renewal and financial records retain their statuses and
original identities. No financial redispatch, central work or Actions dispatch
occurs. The auxiliary repository remains PUBLIC and the unsplit 30,000-ms native
budget remains unchanged.
