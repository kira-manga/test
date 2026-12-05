# Refreshed packages for setup presentation retirement — 11 November 2026

Application source **59eb79f7559c1d5251a24bc11e651c74d7fb9a13** contains
production **c09ca783** and its unchanged tested source bytes. This package
checkpoint follows the [14 controlled checks and Android/iOS compilations](README.md).
It does not replace the earlier source2f9 financial-native record: that original
and financial application remain recorded, finalization and final close/reopen
remain unknown. No financial-original redispatch was requested.

- [Android package checks](package-check-results.json) passed assembly, fatal lint,
  signing and exact retained-executor selection. [Exact pair](apk-pair.json):
  app `49e7c44472093b8358abdf91b75458421b8febfc4a7dd8bfd01941b32f6712f1`,
  34,251,438 bytes; retained executor source51 / `3213c7a0` remains unchanged.
- [Android startup](android-startup-results.json), run42981690180 at auxiliary
  `9b0139c06b50cebe6e29b705d8e395dafcc63b13`, passed on API24/35/37 x86_64.
  Each observation confirms activity-launch success and the identical positive
  PID at initial and five-second samples. Zero instrumentation methods ran.
  No continuous liveness, rendered-UI, setup/login/custody/financial/LAN or
  complete platform acceptance follows from this startup observation.
- [Desktop packages](desktop-native-results.json), run42980093390 at auxiliary
  `7318c7252fd87f7e4cfea5e0847d9a7448f69711`, passed package-content,
  architecture and bounded packaged-startup checks for Windows x64 MSI and
  ARM64/Intel macOS DMG. All downloaded manifest/checksum entries verified.
  Packages are unsigned and macOS is unnotarized. Native setup/Master/Client
  dependencies remain unconfigured; this is bootstrap testing only.

- [Apple packages](ios-native-results.json), run42980098590 at auxiliary
  `7318c7252fd87f7e4cfea5e0847d9a7448f69711`, passed framework/Xcode linking,
  exact-PID startup on iPhone17 Pro / iOS26.5 and unsigned Release archive build.
  All42 manifest/43 checksum entries verified. The Simulator's `ps` command was
  unavailable; the exact launch PID35153 was observed in `launchctl list` after
  the five-second startup interval. The retained screenshot was inspected and
  shows the unconfigured entry chooser. Zero Kotlin test methods ran in this job.
  The unsigned device archive has no profile and is **not hardware-installable**.
  The exact-package iPad startup check passed in run42986166153 (PID4785 visible
  after five seconds; [exact evidence](ipad-native-results.json)); previous
  iPad results apply only to their recorded predecessor ZIPs.

[Installation guide and exact artifact links](../../../../docs/pos/INSTALL-AND-TEST.md)
retain earlier packages and their distinct results. The auxiliary stays **PUBLIC**
under the owner's latest instruction. Signing material remains local. The
original unsplit shared30,000-ms native budget, all frozen expectations and all
unresolved operation identities are unchanged. No independent source-review,
whole-platform/Epic completion or owner acceptance is claimed here.
