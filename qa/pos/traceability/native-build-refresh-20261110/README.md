# Refreshed desktop and iOS packages — 10 November 2026

## Latest retained refresh at 631df201

Exact primary source `631df2012b23aefca9e7d5068314ac8e70e70054` includes the
stale-navigation cleanup and bounded history-cell batching increments. The
auxiliary source snapshot is `2aee4fe86af9558ed90d24c04321e3dfc1b6e568`;
Android startup inputs were staged at `fb6022d36c54cd8139d0afae5aa82e99240a1e3b`.
The auxiliary repository remains private.

- [Desktop run 42790747818](https://github.com/kira-manga/test/actions/runs/42790747818)
  passed Windows x64 MSI and macOS ARM64/x64 DMG package/content/architecture and
  packaged-startup checks. All **51** manifest entries matched actual sizes/hashes.
  [Exact packages and results](history-cell-batch-desktop-results.json).
- [Apple run 42790741202](https://github.com/kira-manga/test/actions/runs/42790741202)
  passed linking, exact-PID iPhone startup, **464 actual native simulator methods**
  (45 suites; zero failures/errors/skips) and unsigned Release device archive
  packaging. All **88** manifest entries matched actual sizes/hashes.
  [Exact packages, XML bindings and results](history-cell-batch-ios-results.json).
- [Android run 42791988202](https://github.com/kira-manga/test/actions/runs/42791988202)
  passed bounded activity/original-PID startup on API24/35/37 x86_64 using the
  clean signed/fatal-lint-passed `631df201` application. Three observations,
  **zero instrumentation methods**. [Exact results](history-cell-batch-android-startup-results.json).

The exact simulator ZIP also passed [iPad run 42793999046](https://github.com/kira-manga/test/actions/runs/42793999046):
original PID **3541** remained after five seconds on iPad Pro 13-inch (M5),
iOS 26.5. The inspected screenshot shows the unconfigured workspace chooser.
[Exact input, observations and retained-output hashes](history-cell-batch-ipad-results.json). The retained original ACK
execution still used the historical single-chunk helper and crashed during the
closed cut; it did not execute the batch override. [Failure and separately
versioned executor wiring](../android-history-cell-batching-20261110/README.md).
Desktop/Apple apps remain an unconfigured bootstrap; the physical iOS archive
remains unsigned/noninstallable. No Master/Client or owner acceptance is claimed.
[Current downloads and checksums](../../../../docs/pos/INSTALL-AND-TEST.md).

## Earlier retained refresh at 53f496da

Primary source `53f496dab49cd36410be799c751674afc52391c5`, auxiliary
`8cc3d0799557bb234d04550359e3e5987b006335`:

- [Desktop run 42781011844](https://github.com/kira-manga/test/actions/runs/42781011844)
  passed Windows x64 MSI and macOS ARM64/x64 DMG package/content/architecture
  checks and packaged `--smoke-exit` startup. All **51** manifest entries matched.
  [Exact packages and results](session-peer-desktop-results.json).
- [Apple run 42781018288](https://github.com/kira-manga/test/actions/runs/42781018288)
  passed Xcode simulator build, exact-PID iPhone startup, **464 simulator methods
  with zero failures/errors/skips**, and unsigned Release device archive creation.
  All **88** manifest entries matched.
  [Exact packages and results](session-peer-ios-results.json).

The exact simulator ZIP also passed [iPad run 42783159441](https://github.com/kira-manga/test/actions/runs/42783159441):
original PID 3723 remained after five seconds; the inspected screenshot shows the
unconfigured chooser. [Exact input and observations](session-peer-ipad-results.json).
An earlier dispatch with an incorrect operator-entered artifact ID was refused
by provenance checks before simulator execution; its [failed precheck](session-peer-ipad-precheck-failure.json)
is retained separately. No provenance check or package byte was changed.

The current shared cleanup follow-up postdates these packages; results remain
bound to their stated source. Existing packages remain unsigned, bootstrap-only,
and do not establish native Master/Client or owner acceptance. Earlier artifacts
and results below are preserved as historical executions.

## Earlier refresh


Exact primary source `5b6cefe7ca104a833d224d53b72740bbb3b59f2d`, auxiliary
snapshot `646b55ebfdfb7ae918cbb62bcc72bbecc1f3ceeb`. The auxiliary repository is
private. These builds include shared Room history/security changes after the
older installers. Earlier runs and artifacts remain preserved.

| Execution | Actual result |
| --- | --- |
| [Desktop run 42756458982](https://github.com/kira-manga/test/actions/runs/42756458982) | Windows x64 MSI and macOS ARM64/x64 DMGs built; package architecture/content checks and packaged `--smoke-exit` startup passed on all three hosts |
| [iOS run 42756459264](https://github.com/kira-manga/test/actions/runs/42756459264) | Swift/Xcode simulator app, exact original-PID startup on iPhone 17 Pro and unsigned Release device archive passed; Xcode 26.6 (17F113), iOS SDK/runtime 26.5 |
| Native simulator tests | Types **52**, security **337**, pricing **75**: **464 methods**, zero failures/errors/skips across 45 XML suites |
| Download integrity | All **139** entries in the four downloaded manifests matched their recorded sizes and SHA-256 values; package and XML bindings are in [results.json](results.json) |

The jobs invoke `scripts/pos/desktop/package-desktop.sh` with `--smoke`, and
`scripts/pos/ios/build-ios-artifacts.sh` with simulator build, simulator smoke,
types/security/pricing simulator tests and the Release device archive enabled.
The original launched iPhone PID **17316** remained visible after five seconds.
This is bounded process startup, not interaction or setup acceptance. The separate
[latest-artifact iPad run 42759031685](https://github.com/kira-manga/test/actions/runs/42759031685)
passed on iPad Pro 13-inch (M5), iOS 26.5: original PID **5245** survived five
seconds. The inspected screenshot shows the unconfigured workspace chooser.
The exact package was reused without rebuild or test-method rerun;
[inputs, observation and evidence hashes](ipad-results.json) remain bounded
startup evidence.

[Installation and manual checklist](../../../../docs/pos/INSTALL-AND-TEST.md)
identify the downloadable artifact IDs and exact package checksums. Desktop
packages are unsigned and not notarized. The simulator app installs only into an
ARM64 iOS Simulator. The unsigned physical-device archive **cannot install**
until separately signed/provisioned; no signing material is uploaded.

Desktop/iOS still launch the unconfigured bootstrap and optional shared training
rehearsal. These results do not supply native original/history, STORAGE/PEPPER
custody, setup, authentication, LAN Master/Client, financial capacity, installed
workflow acceptance, independent review or owner acceptance. The simulator methods
retain their individual shared/negative/supporting boundaries. Epic 3 remains open.


## Physical-session cleanup package refresh — source `0ea09405`

After the shared failed-original-denial correction and **541/541** UI regression,
the clean signed Android package passed fatal lint/packaging. The exact APK
passed bounded activity/original-PID startup on API24/35/37 x86_64 in
[42784691760](https://github.com/kira-manga/test/actions/runs/42784691760).
Those are three startup observations, **zero instrumentation methods**, not
setup/ACK, permission-revocation, native custody or business acceptance.
[Exact Android inputs, observations and evidence hashes](physical-cleanup-android-startup-results.json).

The Windows MSI and both macOS DMGs passed package/content/architecture checks
and packaged `--smoke-exit` in
[42784260707](https://github.com/kira-manga/test/actions/runs/42784260707).
All **51** desktop manifest entries were downloaded and verified against their
byte lengths and SHA-256. [Exact desktop result](physical-cleanup-desktop-results.json).

The iOS Simulator app linked, installed and passed the exact-PID iPhone startup
check in [42784260284](https://github.com/kira-manga/test/actions/runs/42784260284).
The Release device archive built without signing and remains **noninstallable**.
All **42** manifest entries were verified. This job deliberately did **not** rerun
Kotlin simulator tests. The 464-method prior run remains source-bound to
`53f496da`; `core/security`, `core/types`, `domain/pricing` and relevant build
settings/version catalog were compared and are unchanged at `0ea09405`.
[Exact iOS result](physical-cleanup-ios-results.json).

These are obtainable bootstrap test builds, with exact downloads/checksums in
[the installation guide](../../../../docs/pos/INSTALL-AND-TEST.md). They do not
complete native original/history/current-schema composition, current employee
or financial capacity integration, independent source review, paired operation,
physical-device signing or owner acceptance. Earlier results are preserved.


The exact `0ea09405` simulator ZIP also passed the existing-artifact iPad check
[42786909482](https://github.com/kira-manga/test/actions/runs/42786909482), using
API-verified input artifact ID **13748917483**, exact byte count and SHA-256.
Original PID **3173** remained visible after five seconds on iPad Pro 13-inch (M5),
iOS 26.5. The inspected screenshot shows the unconfigured workspace chooser.
[Input, provenance and exact result](physical-cleanup-ipad-results.json).
No interaction, setup, native Keychain/custody, authentication or owner acceptance
is established by this startup observation.
