# Native baseline runtime attempt — 30 October 2026

Application and test APK source revision:
`0c353109bd0a7c33da6a6cf508a618c444a6615a`. The previously verified signed pair
was used unchanged; no new build or replacement native state was created.

| Stage | Actual outcome |
|---|---|
| Isolated Android API 31 software target creation | Succeeded. |
| Boot, 10:18:41–10:28:41 UTC | The target appeared in adb, but `sys.boot_completed` never reported `1` within the 600-second bound. |
| APK installation | **NOT_RUN**; boot prerequisite unavailable. |
| Instrumentation / native business assertions | **NOT_RUN**; no test invocation or native intent started. |
| Cleanup | Only the owned target was stopped. Its process stopped; adb initially showed an offline entry and a later check showed no devices or remaining owned emulator process. |

This is an execution-environment blocker, not a failed business assertion and not
a native preparation success. The full reason for the incomplete software boot
has not been established. There was no unchanged retry, hardware-security
fallback, application reset, replacement identity or accepting native adapter.
No business database or test accounts were provisioned by this attempt.

## Boot diagnosis

The preserved observations show a responsive adb shell after about 108 seconds,
followed by 100 successful shell probes returning an unset boot-completed property.
The timeout was recorded before shutdown. A segmentation-fault exit collected
during shutdown does **not** establish an earlier boot crash. Guest boot-stage
diagnostics were not captured, so a precise guest-level cause remains unknown.
The execution environment does not expose usable hardware virtualization; the
attempt explicitly used software CPU emulation. No unchanged retry is justified.
The next run should use an eligible accelerated target or physical test device,
without changing the APKs, security profile or frozen business expectations.

The intended lane explicitly selects the supported `OS_ISOLATED` profile. Actual
TEE/StrongBox verification needs qualifying physical hardware; software execution
cannot establish it. The next native run needs a genuinely eligible isolated
Android target and the [documented invocation](../../../../docs/pos/BUILDING.md).

All baseline assertion bindings and all **15 whole RHH cases remain NOT_RUN**.
Original histories, transitions, concurrency, lost responses, process restart,
restoration, admitted RPC and installed UI behavior are not verified. The pending
history-observer correction is not activated or compiled. No Feature closure,
owner-ready prototype, product acceptance or central authorization is established.
