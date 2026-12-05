# Android native RPC LAN permission boundary — 10 November 2026

Production commit `1490aa6125c9ebb366604df67efdc950ed7541de` moves the shared
Android OS permission observation into `adapters:local-rpc`. The existing app
permission request/presentation delegates to that exact observation.

Both direct native Client retention overloads and Host retention refuse missing
`ACCESS_LOCAL_NETWORK` before claiming a target/service resource. Acquire,
connect/start, endpoint and new Client service/port acquisition recheck the OS
permission. The actual `RpcPlatform.android` construction checks again after any
suspending original read. The retained Host's current-source predicate includes
permission, so the common serving callback also observes its loss. Host original
and trust reads check that predicate around the read. API 24–36 retain the current
platform permission behavior; API 37+ checks `Context.checkSelfPermission`.

Permission is only socket access. Existing native identity, device admission,
employee authorization and branch authority remain separate requirements. Close
is always callable, including after permission loss; it still awaits the exact
retained native/shared owner, with no holder reset or false close. The change
adds no lifecycle callbacks or new authority and does not promise proactive
socket close on revocation or invalidate local Master authority.

## Actual checks

- `:adapters:local-rpc:compileAndroidMain :apps:android:compileLocalTestingKotlin`:
  **BUILD SUCCESSFUL**, 81 tasks / 18 executed, 1m44s.
- Clean source `1490aa61`, `tools/package_local_android.py` invoking
  `:apps:android:assembleLocalTesting`: **BUILD SUCCESSFUL**, 372 tasks /
  36 executed, 1m42s, including fatal lint and retained-certificate signing.
- APK **34,202,286 bytes**, SHA-256
  `ee24da8d1f0279d052ef79993559fe3330bce0050a4b283c350171c2a9a5aa16`.
- Shell/Python/workflow configuration validation and `git diff --check` pass.

The focused compilation ran immediately before the production commit with the
same four changed source files; the package is clean at the exact committed
revision. [Native startup results](../android-bounded-startup-20261110/native-lan-owner-results.json)
passed on API24/35/37 x86_64 in run `42759031363`: three bounded activity/PID
observations and zero instrumentation methods. They do not exercise permission
denial/revocation or complete LAN workflows.

No new test oracle, frozen expectation or production authority default was added.
No independent review or direct API37 permission-denial/revocation test has run.
The existing common RPC tests do not execute Android permission APIs. Full
installed original/history/setup/authenticated LAN qualification remains open.
