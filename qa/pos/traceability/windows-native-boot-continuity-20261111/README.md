# Windows native boot continuity and Android package handoff — 11 November 2026

Status: **existing security JVM regressions and desktop compilation passed** at
clean source `962ea36b5b61551a9ab0e4b2f5e94fd0b4118ed0`. Native Windows
observation and complete desktop ownership remain **unverified and unfinished**.
[Exact source, XML hashes, counts and limits](results.json).

`9ecfb22b` adds an internal Windows observer for the full boot-environment GUID
and actual OS elapsed milliseconds. It preserves all GUID bits, requires the
64-bit 32-byte native layout and a recognized firmware type, and refuses native
query failure, nil identity, elapsed overflow, backwards time or changed boot.
An observation failure permanently retires that observer. It has no wall-time,
boot-counter, random-identity or JVM-uptime fallback.

`962ea36b` retains that observer in the Windows original namespace. Both create
and existing-open observe before acquiring namespace handles or creating persistent
remnants. Namespace continuity checks bracket native target/registry/file checks
with fresh observations of the same boot; `bootSession()` returns freshly checked
DATA. Existing exclusive leases, exact native file identities, service custody,
registry flush/readback, retained remnants and close-uncertainty handling remain.
Neither the observer nor its returned DATA grants installation, key, history,
employee or Master authority. No persisted format, original identity, schema,
credential algorithm or native operation budget changed.

## Native ABI and ownership limits

The boot query uses `NtQuerySystemInformation` information class 90 and its
64-bit boot-environment layout. **This is a version-sensitive NT native ABI,
not a stable public Win32 boot-GUID contract.** Microsoft documents that the
NT query interface can change or disappear. Public Win32 headers do not establish
a stable class-90 contract. An unavailable query, non-success status or unexpected
length refuses, but native qualification on intended Windows versions remains
required. No supported-version claim is made from Linux compilation.

These synchronous namespace/boot calls must not be used as an independent
watchdog clock. A future invocation owner must independently supervise stalled
native calls and preserve the unsplit 30,000-ms allowance through disposal and
actual cleanup. This change supplies no Windows invocation supervisor, exclusion
owner, STORAGE/PEPPER composition, original history owner or working launcher.
The current desktop launcher remains an unconfigured bootstrap.

References for the native boundary:

- [Microsoft: NtQuerySystemInformation](https://learn.microsoft.com/en-us/windows/win32/api/winternl/nf-winternl-ntquerysysteminformation) — interface stability warning.
- [Microsoft: GetTickCount64](https://learn.microsoft.com/en-us/windows/win32/api/sysinfoapi/nf-sysinfoapi-gettickcount64) — OS elapsed milliseconds.
- [Microsoft windows-rs WDK system information declarations](https://github.com/microsoft/windows-rs/tree/0.61.0/crates/libs/windows/src/Windows/Wdk/System/SystemInformation) and [phnt native declarations](https://github.com/winsiderss/phnt/blob/master/ntexapi.h) — native ABI references, not a public Win32 stability guarantee.

## Verification

From `apps/pos`, using JDK 21 and the configured Android toolchain:

```sh
./gradlew :core:security:jvmTest --tests '*' \
  :apps:desktop:compileKotlin --console=plain
```

The final run at clean `962ea36b` completed **BUILD SUCCESSFUL in 2m 5s**.
Both requested tasks executed. **447 methods / 45 suites: 423 passed,
0 failures, 0 errors, 24 skipped.** Skips are native macOS Keychain (9), Windows
DPAPI (10) and Windows AES-GCM (5) selections on Linux, never credited as passes.
All **72 existing security test source files** and frozen expectations remained
unchanged. Existing compiler warnings and Gradle deprecation notices are non-failing.

The preceding observer-only run at clean `9ecfb22b` passed the same selection
and desktop compilation in **1m 57s** with the same counts; its XML and log hashes
are retained separately in the results record. These are two runs, not 846
distinct passing methods. Raw logs and reports remain local.

No independently frozen focused boot-observer oracle was located or authored.
Existing JVM tests do not exercise the Windows native query, namespace boot
checks, clock regressions, ABI failure, reboot, cancellation, watchdog or actual
cleanup. The source was inspected by its implementer; no new independent review
is claimed. Windows/macOS native execution, linking/installation, complete
setup/authentication/LAN/restart and owner acceptance did not run. Missing code
remains development work; #56/#59 and Epic #3 remain OPEN. Central remains held.

## Refreshed signed Android pair

A separate application/runtime-test pair was packaged at clean source
`1892035b9f56f35451979a1026e423649d45e70f`, before the JVM-only Windows changes.
It includes the shared retained native timing policy and the preceding local
integration. Packaging/fatal lint completed **BUILD SUCCESSFUL in 8m 3s**.
Both APKs have one matching retained signer, verified v2/v3 signatures and
16-KiB page alignment. Minimum SDK 24, target SDK 37; isolated testing application
and runtime-test IDs. The application is nondebuggable; its test APK is debuggable.
[Exact APK hashes, sizes, certificate and report hashes](android-package.json).

The signed bytes and signing material remain local. Neither APK was installed,
launched, instrumented or uploaded. This package does not establish native timing,
financial finalization or complete workflow acceptance. Preserve unresolved
original/finalization state; do not erase app data or redispatch a financial
original to try the package. [Installation handoff](../../../../docs/pos/INSTALL-AND-TEST.md).

The auxiliary repository remains PUBLIC by owner instruction. No Actions, PR,
release, visibility change, financial redispatch or cleanup campaign ran.
