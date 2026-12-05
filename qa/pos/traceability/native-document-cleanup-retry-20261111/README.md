# Safe native document cleanup retry — 11 November 2026

The existing shared cleanup retry now reaches retained native failures even when
the cancelled original call never returned a destination to the common registry.
Only genuine native adapters register negative retry actions for their exact
holders. Returning from a retry does not certify cleanup: the adapter must observe
conclusive release and resolve that exact holder. A failed or throwing action
remains retained and does not prevent independent cleanup attempts.

Android abandoned-output deletion retries use the exact retained URI, a per-request
mutex and a recorded successful deletion to prevent duplicate attempts from
replacing confirmed cleanup with an unrelated later failure. Native destination
aborts retain their existing identity checks and mutexes. Desktop picker disposal
runs on the AWT event thread; iOS dismissal runs on the main thread and retains the
request until its actual completion observation. Retry does not save an output,
read protected document contents, redispatch a business original or grant a session.

Unproved cursor, input-stream/channel and consumed-descriptor closes remain
negative evidence without an unsafe handle retry. Their absence from the safe
retry set cannot establish clear state. The prior
[native cancellation ownership increment](../native-document-cleanup-retirement-20261111/README.md)
remains separate evidence; its open safe-retry item is addressed by this successor.

## Existing expectations and source binding

Three new supporting L1 methods wire unchanged
[STC-S12, STC-S13 and STC-S15](../../freezes/session-terminal-cleanup-v1/cases.md):
failure followed by a later conclusive retry for an exact native holder, and an
indeterminate cleanup followed by independent cleanup success without discharging
the first obligation, plus an original late error after a conclusive cleanup
retry. Native outcomes are controlled DATA through the real tracker
and shared registry. The existing fourteen lifecycle methods and documentary
account-switch tests/fixtures are unchanged. No independent design, independent
review or full frozen-case qualification is claimed.

[Initial binding](preexecution-binding-full.json) and
[final ordering binding](preexecution-binding-full-successor.json) record the parent
revision and exact source/test/frozen hashes. [Results](results.json) records the actual
outcomes and XML hashes. Raw reports and exact attempted sources remain retained
locally; private paths/settings are not published.

From `apps/pos`:

```sh
./gradlew :ui:app:jvmTest :ui:app:compileAndroidMain \
  :ui:app:compileKotlinIosArm64 :ui:app:compileKotlinIosSimulatorArm64 \
  --console=plain
```

The initial retry implementation passed **574 UI JVM methods / 72 suites** with
**zero failures/errors/skips**, together with Android and both iOS UI Kotlin
compilation (`BUILD SUCCESSFUL in 6m 34s`). Its source binding is retained.

Source inspection then identified a completion ordering case: a native retry may
already have conclusively released its holder before the original call returns
an earlier cleanup error. Genuine native adapters own every failed/unproved close
in their tracker before returning the error. The shared wrapper now leaves that
ownership with the tracker instead of recreating an opaque permanent failure from
the stale error. It still retains the original call until that call settles.
Data-only ports retain their existing opaque-failure protection. The added late-
response slice uses the frozen STC-S12/S15 cleanup schedule and controlled native
completion; all prior test bodies and independent expectations remain unchanged.

Verification passed **575 UI JVM methods / 72 suites**, with **zero
failures/errors/skips**, including all **17 cleanup lifecycle methods**. Android,
iOS device and iOS simulator UI Kotlin compilation passed (`BUILD SUCCESSFUL in
6m 27s`). Exact bound sources/frozen inputs stayed unchanged
throughout execution. Original documentary account-switch coverage passed.

## Limits

Controlled native retry outcomes and Kotlin compilation do not prove real
Activity-result/provider deletion, AWT/UIKit disposal, descriptor closure,
installed-platform behavior or process restart. This increment does not execute
stored authentication/RPC, financial work, packages, native runtime tests or owner
acceptance. Full frozen cases and broader exact-owner/platform composition remain
open in #14/#50/#59 and Epic #3. Unproved native handle closure stays unresolved.

The original financial and renewal records retain their statuses and identities.
No financial redispatch, central work, Actions or visibility change occurs. The
auxiliary repository stays PUBLIC; the original unsplit 30,000-ms native budget
is unchanged.
