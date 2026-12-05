# Desktop presentation peer cleanup — 10 November 2026

The desktop launcher previously chained runtime and file-owner shutdown, and
separately chained the two window binding closes. An exception in the first
cleanup skipped the other peers. If document binding failed after report binding,
the already-bound report holder was also lost before disposal was registered.

`DesktopAppHost` now owns the actual application runtime and the optional report/
document adapters created by the launcher. It uses the existing shared
`LocalSessionCleanup`: both window bindings, runtime withdrawal and both owned
file adapters are attempted independently. First and suppressed failures remain
visible; only a peer's returned close clears its holder. Shutdown fences new
binding before cleanup, refuses reentrant shutdown and retains failed holders
for a later explicit close. A stale window-disposal token cannot detach a newer
binding. Composition failure closes both created adapters and preserves the
original failure. Failure while binding also attempts session withdrawal.

The Compose launcher exits only after the host's cleanup returns. Repeated
Compose disposal uses the same host and cannot create replacement resources.
Externally supplied adapters remain externally owned. No Master/service stop,
key/database/transport retirement or native file-abort completion is inferred
from presentation close. Default desktop composition remains unconfigured.

The existing session-terminal-cleanup-v1 STC-S15 contract requires later safe
cleanup after a peer failure and truthful close boundaries. No frozen fixture,
assertion, expected result or pass gate changes. Required checks are existing
shared UI regression and actual desktop compilation, followed by changed-source
macOS/Windows package and startup verification. Native injected peer failure is
unexecuted and will remain explicitly unverified.

## Executed checks and dispatched packages

Clean source `6e67ef18` passed **70 suites / 543 existing shared UI tests**, zero
failures/errors/skips, and `:apps:desktop:compileKotlin`: **27 tasks, 11 executed**.
[Exact command/result and XML hashes](check-results.json). This compiles the host
and preserves the existing shared cleanup regressions; it does not inject native
peer failures into `DesktopAppHost`.

Source `583b857a` retains exactly the same desktop/UI production files. Auxiliary
`3199f21367c546228aa4b9c500dae7bae54bad51` contains that source and its signed
Android pair. One [desktop package/startup successor42865844485](https://github.com/kira-manga/test/actions/runs/42865844485)
is pending for macOS ARM64/x64 and Windows x64. No packaging/startup pass is yet
claimed.

### Windows x64 package is available

The Windows job in run `42865844485` passed package/content/architecture checks
and bounded packaged startup through the changed host. [Exact result](windows-native-results.json).
All **15 manifest entries and 16 checksum entries** matched the downloaded bytes.
[MSI artifact13786164523](https://github.com/kira-manga/test/actions/runs/42865844485/artifacts/13786164523)
contains `UkkeraPOS-0.1.0.msi` (86,598,428 bytes), SHA-256
`d9f8e0a1a1d0aabd26733ad1572d6577bcc4c97fc922709ce268317ecea9f76c`.
It remains unsigned and launches the unconfigured bootstrap. Native injected
peer failure and complete installed business/custody/setup workflows are not
qualified. macOS jobs are still pending; Windows success is not a whole-run pass.

## macOS Intel package

[Run42865844485](https://github.com/kira-manga/test/actions/runs/42865844485)
passed the Intel package/content/architecture and packaged startup checks at
source `583b857a`, auxiliary `3199f213`. The98,270,737-byte
`UkkeraPOS-1.0.0.dmg` has SHA-256
`790a0c16e09e36ad998134efbd1e63fe3b539389e7f7c33f8e60d6ca7e1a49a0`.
All18 manifest entries and19 checksum entries matched.
[Exact record](macos-intel-native-results.json). The ARM job executed zero steps;
GitHub reported no hosted runner acquired and macOS ARM capacity constraints.
One retry of only that unacquired job was requested. Neither installed business
behavior nor native cleanup-failure injection is qualified.

## Failed replacement of an old window attachment

A further source correction puts old-binding retirement inside the guarded bind
path. A failure while closing either old binding already attempts both peers; it
now also attempts shared runtime lock before returning the original error. Failed
old holders remain retained and are not closed a second time in that failed bind.
Newly attached peers still receive cleanup when a later new bind fails. A new
window token is published only after old-binding retirement returns. This is
presentation cleanup only, not native Master retirement. Existing shared UI
regression and desktop compilation are required before packaging this successor.

## macOS ARM package after runner-capacity retry

The exact unacquired ARM job alone was retried at the unchanged auxiliary/source
revision; successful Windows/Intel jobs were preserved. Attempt2 passed package,
content, architecture and packaged startup checks. All18 manifest and19 checksum
entries matched. [Exact package/hash and metadata](macos-arm-native-results.json).
Attempt1 runner-capacity cancellation remains historical evidence. All desktop
artifacts are unsigned/unconfigured and predate the replacement-failure follow-up.

## Failed-old-binding follow-up checks

Source `f41ef381` passed all **543 existing shared UI methods /70 suites**, zero
failures/errors/skips, and actual desktop compilation. The initial build was
refused before Gradle execution by the resource coordinator's temporary-disk
measurement; a later ordinary gated invocation passed after measurement worked.
[Exact commands, counts and XML hashes](replacement-lock-check-results.json).
This does not inject a native binding-close failure or establish an independent
review. Changed-source desktop packaging is the next platform check.

## Failed-old-binding lock successor packages

Source `b28638df` includes `f41ef381` and passed Windows MSI plus both ARM64
and Intel macOS DMG package/content/architecture and bounded packaged startup
in run42875573982. Downloaded files were verified against every manifest and
checksum entry: Windows15/16, each macOS18/19.
[Windows](windows-replacement-lock-native-results.json),
[ARM64](macos-arm-replacement-lock-native-results.json),
[Intel](macos-intel-replacement-lock-native-results.json). These unsigned
bootstraps do not qualify injected native cleanup failures or full branch roles.
