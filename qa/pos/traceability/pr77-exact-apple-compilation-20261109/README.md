# PR77 exact-source Apple compilation — 9 November 2026

**PASS** for exact primary revision `6fcd4e80e05a84a135d1a891289ae3ea114c3507`.
The required Apple compilation gap named by PR #77 is now executed. This does
not qualify all remaining startup branches, whole-card development or owner acceptance.

- [Hosted run 42685512617](https://github.com/kira-manga/test/actions/runs/42685512617).
- Isolated auxiliary branch: `pos-pr77-apple-20261109`.
- Snapshot revision: `2f70295a36e66b4679c99b5b8b47b5a5398537cd`.
- Tracked `apps/pos` files were replaced with the exact PR77 Git archive, removing
  later POS files. The new manual compilation workflow lives outside that source
  subtree. The staged primary revision is checked before Gradle executes.
- Actual Xcode: **26.6**, build **17F113**; JDK 21; macOS ARM64 hosted runner.

```text
:adapters:app-gateway:compileKotlinIosArm64
:adapters:app-gateway:compileKotlinIosSimulatorArm64
:ui:app:compileKotlinIosArm64
:ui:app:compileKotlinIosSimulatorArm64
```

`BUILD SUCCESSFUL in 9m 34s`; **87 tasks executed**. Full command output and
source/snapshot/toolchain metadata are retained in the run artifact. Gradle log
SHA-256: `8471642125c44bb10ecfa0ceb9e679b9016e64c0b079436433bc5d2f2669213e`.

This compiles the real Apple source sets and dependencies. It is not framework
linking, Swift/Xcode app linking, simulator launch, native storage/custody, installed
startup, device acceptance or proof of the unselected late-publication outcomes.
Earlier NOT RUN statements in dated records remain historical; this successor
supersedes only their required exact-source Apple compilation gap.
