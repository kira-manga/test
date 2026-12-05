# macOS native boot continuity — 11 November 2026

Status: **existing security JVM regressions and desktop compilation passed** at
clean `60781c7b`. Actual macOS observation, namespace cleanup, native invocation
supervision and complete runtime composition remain **unverified/unfinished**.
[Exact source revision, counts, hashes and limitations](results.json).

The existing native boot observer is now retained by the macOS original namespace.
Both create and existing-open observe the actual kernel boot UUID and continuous
time before acquiring descriptors or creating persistent remnants. Namespace
continuity brackets file/identity checks with fresh same-boot and non-regressing
elapsed observations. `bootSession()` returns freshly checked DATA; it grants no
installation, key, history, employee or Master authority.

The observer now checks the kernel boot UUID on both sides of each elapsed
observation and permanently retires after any observation failure. It keeps the
existing full UUID, unsigned continuous ticks, actual native timebase conversion
and overflow checks. Retained identity alone is never currentness. There is no
wall-time, JVM-uptime, integer boot-counter or generated-identity fallback.

Descriptor custody also transfers once after namespace construction. Acquisition
cleanup drops its descriptor collection and lease reference at that boundary;
initialization/load failure is then closed by the namespace alone. Previously the
outer acquisition catch also called the descriptor wrappers after namespace close.
The wrappers already prevent a second native close after an uncertain result, so
this is an ownership correction, not an established descriptor-reuse exploit.
Existing confirmed-close gates, terminal close uncertainty, lease-last release,
private native files, exact intent/journal bytes and preserved remnants remain.

## Platform boundary

The native clock remains `mach_continuous_time`, converted with the actual
`mach_timebase_info`; it includes sleep. The kernel boot identity remains
`kern.bootsessionuuid`. Apple's XNU source at
`f6217f891ac0bb64f3d375211650a4c1ff8ca1ea` declares the continuous-clock behavior
in [mach_time.h](https://github.com/apple-oss-distributions/xnu/blob/f6217f891ac0bb64f3d375211650a4c1ff8ca1ea/osfmk/mach/mach_time.h)
and the read-only boot UUID sysctl in
[kern_sysctl.c](https://github.com/apple-oss-distributions/xnu/blob/f6217f891ac0bb64f3d375211650a4c1ff8ca1ea/bsd/kern/kern_sysctl.c).
This source reference is not native execution or a qualification of intended OS
versions/installed identities.

Synchronous boot/namespace observations must not serve as an independent watchdog
clock. A genuine original invocation owner still needs separate supervision of
stalled native calls, exclusion and the existing unsplit **30,000-ms** budget
through actual cleanup. No such macOS owner or STORAGE/PEPPER composition is
supplied here. The desktop launcher remains an unconfigured bootstrap. Persisted
formats, original IDs, schema/compatibility, credential algorithms and the native
budget are unchanged. No new Android package was needed for this JVM-only change;
the [retained Android pair](../windows-native-boot-continuity-20261111/android-package.json)
remains bound to source `1892035b`.

## Verification

From `apps/pos`, using JDK 21 and the configured Android toolchain:

```sh
./gradlew :core:security:jvmTest --tests '*' \
  :apps:desktop:compileKotlin --console=plain
```

One run at clean `60781c7b`: **BUILD SUCCESSFUL in 2m 4s**. Both requested tasks
executed. **447 methods / 45 suites: 423 passed, 0 failures, 0 errors, 24 skipped**.
Skips are the native macOS Keychain (9), Windows DPAPI (10) and Windows AES-GCM (5)
selections on Linux, never counted as passes. All **72 Kotlin security test
sources and six accompanying test resource/document files** stayed unchanged;
no frozen cases, expected outcomes, fixtures or assertions were edited. Existing
Kotlin warnings and Gradle deprecation notices are non-failing. Previous XML was
retained before this execution; raw logs and reports remain local.

No independently frozen focused boot/namespace oracle was located or authored.
These JVM regressions do not execute the macOS observer, same-boot checks,
clock regression/overflow failure, descriptor handoff, native close, cancellation,
watchdog, reboot or installed restart. Source inspection was by the implementer;
no new independent review is claimed. This result supplies no platform-parity,
full setup/authentication/LAN/restart or owner-acceptance conclusion.

#56/#59 and Epic #3 remain OPEN. Missing native ownership/provider/runtime code
remains development work. Central remains held. The auxiliary repository remains
PUBLIC by owner instruction. No Actions, PR, release, visibility change, financial
redispatch or cleanup campaign ran.
