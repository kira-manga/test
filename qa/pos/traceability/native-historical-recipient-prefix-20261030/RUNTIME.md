# Android runtime diagnostic — 30 October 2026

**Environment blocked; native assertions NOT_RUN.**

The corrected ordinary Android API31 software-emulator launch used SwiftShader
with Vulkan disabled, read-only transient guest storage and no snapshot. The
existing virtual device configuration was preserved.

Actual observations:

- Earlier diagnostic launch overrides caused pre-boot QEMU stdio/serial-bus errors.
  Removing those overrides allowed the ordinary guest launch to proceed.
- The corrected launch reached a responsive adb shell after approximately85 seconds.
  Guest diagnostics showed zygote preload, SystemServer and package-manager startup.
- Guest Watchdog killed `system_server` while its main thread waited in
  `CompletableFuture.get` inside
  `PermissionPolicyService.grantOrUpgradeDefaultRuntimePermissionsIfNeeded`. Zygote
  reported the killed server and exited, causing a framework restart. This is
  direct saved guest evidence, not an inference from host shutdown. The underlying
  reason for delayed permission initialization remains unproven.
- `sys.boot_completed` remained unset through the 600-second boot bound. The target
  was stopped and its virtual-device configuration remained unchanged.
- Shutdown returned a segmentation signal; this does **not** prove a guest crash
  before shutdown or explain the incomplete boot. The underlying delay remains unresolved.

No application/test APK was installed, no instrumentation was invoked and no POS
operation ran. There is no native assertion failure or pass to report. Software
emulation is not categorically proven impossible; historical launches of a similar
configuration booted, with other configuration differences. No unchanged retry is
used as new evidence.

The separately reviewed/assembled signed v2 pair is available for a genuinely
eligible isolated API31+ target with explicit synthetic invocation and protection
profile. Hardware-backed profiles need actually qualifying hardware; OS_ISOLATED
is an explicit supported lane, never fallback from a failed hardware requirement.
Keep unexecuted tests and all original cases unverified. Other local development
continues; central implementation and verification remain held.
