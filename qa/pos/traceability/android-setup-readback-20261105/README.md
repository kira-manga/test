# Android original setup readback — 5 November 2026

Scope: [#55](https://github.com/ukkera/kmp-apps/issues/55), under Android/platform
[#39](https://github.com/ukkera/kmp-apps/issues/39). Source: the commit containing
this record, based on `2fb74a40b0df7f687cfb21269177d6a6f04d058a`.

## Correction and review

`AndroidSelfOwnedMasterService.readOriginalSetup` now waits cancellably for the
installation slot before checking lifecycle and reading the actual original.
Previously, installation or explicit result acknowledgment could return success
before its final cleanup released that slot. An immediately following read could
then fail with `Original installation work is busy`.

The correction does not release another operation's slot early, repeat setup,
acknowledge a result implicitly or grant employee/operational authority. Original
native reads, company/scope comparison, lifecycle checks and the single owned
release remain unchanged. Source review found no held-slot reentrant caller and
accepted the cancellation and close ordering. Native work drainage, not a released
semaphore, still establishes actual closure.

## Actual verification

```sh
cd apps/pos
./gradlew :core:database:compileAndroidMain --console=plain
```

**Passed**, exit 0. The affected Android database implementation compiled.
This is compilation and source-review evidence, not an executed race or a native
setup/ACK/login/restart result. No new APK or runtime run is established here.

[Original setup readback v1](../../designs/original-setup-readback-v1/README.md)
independently specifies six original-identity, no-mutation, acknowledgment,
cancellation, contention and lifecycle cases. **All six remain NOT RUN.** The
requirements leave exact native status/envelope/queue policy undecided; the freeze
does not invent such an oracle. A semaphore-only test would not establish the
required native persistence and authority behavior.

## Remaining

Bind the frozen cases to genuine original setup and native storage, then record
actual results. Broader setup/authentication/history integration remains #55/#51/
#59. Deferred installed and minimum-version execution belongs in #63; owner
acceptance remains #61. The historical API24 termination during installer
authentication is **not diagnosed or claimed repaired** by this change.
