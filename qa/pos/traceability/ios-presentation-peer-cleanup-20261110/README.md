# iOS presentation peer cleanup — 10 November 2026

`IosAppHost.lockForBackground` previously ran presentation binding cleanup before
`UkkeraRuntime.lock`. A report/document binding exception could therefore skip
private-view/session withdrawal. `close` set its closed flag before a sequential
cleanup chain; the first exception skipped independent file/runtime retirement,
and repeated close returned immediately. A composition failure could similarly
lose the original failure and skip the other file adapter.

The host now uses the existing shared `LocalSessionCleanup` accumulator. Binding
cleanup always attempts both peers and clears a holder only after its own return.
Background withdrawal attempts the runtime lock even if either binding fails.
Exact-controller disposal clears the controller in `finally`. Shutdown fences new
presentation first, independently retires both owned file adapters and the shared
runtime, and preserves the first error plus suppressed peer failures. Repeated
shutdown retries retained failed negative cleanup without reactivating a host.
A file adapter's returned close is explicitly not proof of actual native Master/
Room/key/transport shutdown. Constructor cleanup also attempts both peers and
preserves the original construction error.

This changes iOS presentation lifecycle only. It adds no signing/custody approval,
provider, service authority, original resolution or native-close confirmation.
No frozen fixture, assertion, expected outcome or pass gate is changed. Existing
session-terminal-cleanup-v1 STC-S15/STC-D03/D04 remain the independent observable
contract; native cleanup-failure injection is not claimed.

Both iOS UI klib compilations and real simulator/framework/device-archive linking
are required. Existing shared UI regression may be reused for the unchanged
cleanup accumulator, but it does not execute the changed iOS host. Native failure
injection, independent source review, full Apple composition and owner acceptance
remain open. Verification is pending.

## Executed compilation

At clean `274c8346`, `:ui:app:compileKotlinIosArm64` and
`:ui:app:compileKotlinIosSimulatorArm64` both passed: **31 tasks, 8 executed**.
This covers the final reentrancy and constructor-cleanup changes as well as peer
cleanup. Real framework/Xcode linking and simulator execution remain pending;
native injected cleanup failures remain unexecuted.

## Foreground binding failure follow-up

A further source inspection found that foreground rebinding still chained old
binding cleanup and the two new bindings without an error boundary. A failed
old close or second bind could leave its peer retained while skipping private
session withdrawal. The host now preserves that first error, attempts both
negative binding cleanups, retains any failed holder and attempts `runtime.lock`
before returning the error. It adds no replacement authority or native-close
claim. The earlier `274c8346` compilation and pending source-`72af8eb1` Apple
package apply to the preceding shutdown fix, not this later foreground change.
Both iOS targets and a changed-source Apple package/startup check are required;
native injected failure remains unexecuted under the same frozen STC contract.

Final foreground follow-up `962bb3a8` passed both iOS UI klib targets.
[Exact commands, task summary and source hash](foreground-check-results.json).
A final Debug simulator/device package successor will use this source; no frozen
expectation or native runtime-failure result is inferred from compilation.

## Release package execution

[Run42861638887](https://github.com/kira-manga/test/actions/runs/42861638887)
passed framework/native linking, Xcode simulator app packaging, exact-PID
iPhone17 Pro startup and unsigned Release device archive at source `72af8eb1`,
auxiliary `a606956d`. All42 manifest entries and43 checksum entries matched.
[Package hashes and actual toolchain](release-native-results.json). This source
includes shutdown cleanup but predates the foreground fix `962bb3a8`. The final
changed-source Debug run42867498835 remains queued. No native injected failure,
physical-device install, custody, full setup or owner acceptance is established.

## Final Debug package execution

[Run42867498835](https://github.com/kira-manga/test/actions/runs/42867498835)
passed framework/native/Xcode linking, iPhone17 Pro Simulator exact-PID startup
and unsigned Debug device archive creation at source `8a7f7888`, auxiliary
`2749c27b`. It includes both shutdown and foreground cleanup corrections.
All **42 manifest entries /43 checksum entries** matched downloaded bytes.
[Packages, toolchain, hashes and exact limits](debug-native-results.json).
Earlier queued/pending wording describes prior checkpoints. No Kotlin test rerun
was requested. Native injected peer failure remains unexecuted, and the unsigned
device archive requires owner signing/provisioning before installation. Full
native identity/custody/setup/Master/Client and owner acceptance remain open.

## Exact foreground/shutdown package on iPad

Run42876800066 reused the exact verified source `8a7f7888` simulator ZIP,
without recompilation. Installation and original-PID startup after five seconds
passed on an iPad Pro13-inch M5 Simulator, iOS26.5.
[Exact input and result](ipad-native-results.json). This adds iPad startup
evidence only; physical signing, native custody, setup and roles remain open.
