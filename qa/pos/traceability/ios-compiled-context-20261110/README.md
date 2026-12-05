# Compiled iOS identity-context refusal — 10 November 2026

Source `4b1f896be942c803194c29c6998832b2bb0b6a7b` makes the selected
Kotlin/Native build target an additional fixed simulator refusal. The
`iosSimulatorArm64Main` actual is always false for a physical-device build;
`iosArm64Main` is true. These are internal compiled values with no caller input.
The native identity observer refuses a simulator binary independently of its
environment variables and bundle path. Existing runtime simulator indicators,
main-thread/active-full-app, extension/App Clip, Catalyst/iOS-on-Mac, idiom,
expected bundle and exact App ID-group marker checks remain enforced.

Both changed security compilation tasks executed and passed:
`:core:security:compileKotlinIosArm64` and
`:core:security:compileKotlinIosSimulatorArm64` (10 tasks, 4 executed).
[Exact source hashes and result boundaries](results.json) are recorded.
An earlier unchanged-source up-to-date invocation is excluded from this evidence.

The existing frozen `IosSimulatorNativeBoundaryV1Test` is unchanged. It passed in the refreshed Apple run
[42762460399](https://github.com/kira-manga/test/actions/runs/42762460399):
**464 methods, zero failures/errors/skips**, across 45 XML suites, including the one
native simulator-negative method. All 88 manifest entries were size/hash verified.
The iPhone simulator retained its exact launch PID 13581 after five seconds.
Xcode 26.6 (17F113), iOS SDK 26.5 built the simulator app and unsigned Release
device archive. The device archive remains **not installable**.

The exact same simulator ZIP passed the iPad check in
[42764846715](https://github.com/kira-manga/test/actions/runs/42764846715),
with launch PID 5617 retained after five seconds on iPad Pro 13-inch (M5) (16GB).
The retained screenshot was inspected and shows the unconfigured workspace chooser
and isolated training entry. No rebuild, branch setup, sign-in or authority check
is included. Source, artifact identifiers, package hashes and bounds are in the
linked JSON.
The compiled device branch supplies no signing, Keychain, custody or authority
proof. Positive signing/custody, physical-device and independent-review acceptance
remain unverified; this does not complete iOS or Epic 3.
