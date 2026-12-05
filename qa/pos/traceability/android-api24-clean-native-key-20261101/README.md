# API24 clean native-key runtime — 1 November 2026

**Boot and fresh APK installation passed. One native-key method was reported
complete by the guest TestRunner; the host command was interrupted.** These are
separate observations, not full Android/POS acceptance.

## Artifacts and execution

The [previously signed diagnostic APK pair](../android-enrollment-diagnostic-build-20261101/README.md)
was installed once into an isolated, clean synthetic Android API24 software runtime.
Both installations returned Success. Unlocked boot/framework observations remained
stable across136 seconds; package/framework checks also passed after installation.
No existing business data or prior failed guest was reset or reused as a fresh origin.

Exactly one method was selected:

`AndroidApi24V1NativeKeySlicesTest#n02_n03_n07_originalNativeKeyNonexportabilityChallengeAndCloseReopenSlices`

The host ADB command was interrupted after5.007 seconds, returned exit-15 and no
JUnit stdout/counts. It is **not a completed host JUnit invocation**. The retained
guest log nevertheless records the exact selected method starting at04:31:07UTC,
finishing at04:31:17UTC and TestRunner reporting **1 test,0 failed,0 ignored**.
[Structured result](EVIDENCE.json) preserves both observations. No missing host
report was reconstructed, and the guest-reported completion is not erased.

## Source-backed behavior

The reviewed [native method](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/androidapi24v1/AndroidApi24V1NativeKeySlicesTest.kt)
prepares a real production pairing target, reads its original descriptor, checks
AndroidKeyStore private-key nonexportability, signs/verifies a challenge and rejects
a changed challenge/tampered signature. It closes and existing-only reopens the
target in the same process, comparing original reference/descriptor bytes and
checking no replacement key alias is created.

The corresponding production `AndroidDevicePairingTarget` preparation forces its
original intent and signed READY before exposing KEY_READY. Existing-only reopen
validates the original signed descriptor/key binding. Thus this guest-reported
method supports a **source-backed completed preparation and validated same-process
reopen**, not merely the existence of a key adapter. Packaged class/method/assertion
markers were also inspected; marker presence alone is not complete source/bytecode
control-flow equivalence.

Both native observations classify the key as **SOFTWARE**, under the explicitly
selected OS_ISOLATED policy. This does not verify hardware/StrongBox protection or
downgrade a policy requiring it. Original identities and private state were not
published; there is no standalone persisted pre-restart identity receipt.

## Limitations and remaining work

- The existing-only fresh-process selector was **NOT_RUN**. Same-process reopen
  does not establish process/reboot continuity or independent original-key comparison.
- These APKs predate final receipt wording, shared policy extraction and kitchen-board
  changes. They do not verify the current complete source or installed business UI.
- Company setup, employee enrollment/authentication, Master/SQLite/business effects,
  admitted RPC, backup/restore and full Android API24+ workflows remain unverified.
- Prior retained API24 ancestry refusals and API31 framework failures are preserved;
  this clean result neither repairs them nor establishes their full root cause.
- The scoped emulator was shut down and cleanup verified; synthetic guest data and
  original outcomes are retained for subsequent justified verification.

No application/test code, frozen expected result, security policy, or protected
historical artifact was modified during this runtime. Owner acceptance remains
[#61](https://github.com/ukkera/kmp-apps/issues/61), separately pending. No Feature
closure, owner-ready prototype or production-readiness claim. Central work remains held.
