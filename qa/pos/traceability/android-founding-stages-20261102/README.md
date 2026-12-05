# Android founding: bounded credential preparation and persistence

Tracked by [#55](https://github.com/ukkera/kmp-apps/issues/55) and
[#51](https://github.com/ukkera/kmp-apps/issues/51). Deferred installed/platform
verification is [#63](https://github.com/ukkera/kmp-apps/issues/63); owner acceptance
is separate in #61. Central implementation and verification remain held.

## Actual preceding runtime result

At `3011e8d`, Android API24/x86_64 software boot, subsequent framework/ADB/package
manager stability and installation of both signed testing APKs succeeded.
The unchanged independently frozen
`NativeRetailBaselineTest#nativeBaselineMatchesFrozenRetailFixture` was invoked
once against a fresh synthetic installation, selecting `OS_ISOLATED` explicitly.

**FAILED: instrumentation reported `shortMsg=Process crashed.` and no completed
JUnit result.** The host command exited 0; that does not establish a test pass.
Both credential derivations, company registry replacement, readback continuity
and readback native-key checks returned. Authenticated company-state readback did
not return before self-directed SIG9, approximately 30.017 seconds after native
founding work entry. This is consistent with the original native-work budget;
the exact exclusion trigger was not logged. The accepted/durable company outcome
remains unknown, and no downstream retail completion is evidenced. The uncertain
fixture and prior failures are preserved, not reset or reinterpreted.

## Correction scope

Separate read/derive-only preparation from final signing, persistence and complete
authenticated readback. Each actual native operation retains its existing
30-second watchdog. The original same-boot action's 300-second expiry is not
renewed. Nested Room work does not gain a fresh budget.

Both original passwords are copied only after admission and cleared before the
preparation result is delivered. The private one-use preparation retains only
disposable salt/native-peppered verifier buffers, bound to the exact original
company/bootstrap/action. Final admission transfers independent scratch copies
so caller cancellation cannot erase admitted work's inputs. Partial preparation,
failed delivery, refused admission and completion clear the disposable buffers.

Before signing or mutation, the final worker rechecks actual ownership/continuity,
original keys, bootstrap/action identity, boot/expiry and current issuance. The
capacity preflight, enrollment-intent marker, protected file replacement, full
authenticated readback and unknown-outcome rules remain. Password work factors,
key policies, wire/storage formats, schemas, common business logic and RPC
contracts are unchanged. No cached readback, accepting source or relaxed guard.

## Verification

The corrected four-file source review accepted the original-action, one-use,
cancellation/cleanup and fresh final-ownership checks. Two review findings were
resolved: ownership postchecks also run on refused preparation outcomes, and
32/32-byte credentials with nonnegative metadata are validated before copying.

Android security compilation and both signed `localTesting` APK assemblies
passed. Both APKs pass v2 signature verification with the retained testing
certificate; the application remains nondebuggable with minSdk24. Final reviewed
host-test execution passed **16 methods (8 transfer +8 password regressions)**,
zero failures/errors/skips. The corrected native runtime result below is a crash,
not a pass. No complete setup, full Android compatibility, Feature closure or
owner-ready claim.

### Focused host specification

The [v1 freeze](../../freezes/native-founding-credential-transfer-v1/FREEZE.md)
covers exact profile/metadata, independent execution copies, actual scratch
erasure, terminal cleanup and ordered/contested copy/use-versus-clear schedules.
The production helper is exercised directly, with synthetic bytes and borrowed
actual owned arrays for erasure observation. These checks do not create an
account or prove native key/OS observations. NCT-002's transient-copy count is not
observable at this unchanged boundary: rejection/retention can pass without
claiming that complete case. Source review separately confirms validation precedes
both copy initializers. The final focused run executes the reviewed cleanup/assertion corrections: seven
complete host cases pass, and NCT-002 is partial as stated above. It includes
128 copy/clear and128 use/clear shared-start schedules, not every possible
interleaving. [Exact suite timestamps, methods and limits](RESULTS.json).
Earlier results remain bound to earlier wiring. Unchanged production APK outputs
were reused after host-only corrections, not unnecessarily rebuilt.

```sh
cd apps/pos
./gradlew :core:security:compileAndroidMain \
  :core:security:testAndroidHostTest \
  --tests 'com.ukkera.pos.security.independent.foundingtransferv1.AndroidLocalFoundingCredentialTransferV1HostTest' \
  --tests 'com.ukkera.pos.security.LocalPasswordHasherPortableRegressionTest' \
  :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --console=plain
```

## Corrected-source API24 execution — 2 November 2026

Revision `3e4443473e8c764a38531fd101c9748577c70408`: API24/x86_64 software
Android booted, with five positive stable samples spanning **141.362 seconds**.
Both selected signed APKs installed successfully. Their signing certificates
match; the application is nondebuggable/minSdk24 and the runner targets it.
The unchanged native selector above ran **once**, using synthetic retail data
and explicit `OS_ISOLATED` protection. No hardware policy was downgraded.

**FAILED: `INSTRUMENTATION_RESULT: shortMsg=Process crashed.`** Host duration
was **104.23 seconds**, exit 0; no completed JUnit result was returned. Neither
host exit nor `INSTRUMENTATION_CODE: 0` constitutes a passing test.

Founding credential preparation entered at 19:14:45.307 UTC; its completion
task entered at 19:14:59.387 and authenticated retention returned at
19:15:16.595. Execution then reached a later generic task and the original
allocation's installer-password path. Its password task entered at
19:15:36.410; factory construction returned at 19:15:59.560 and derivation
at 19:16:06.196. The same application process sent itself SIG9 at
19:16:06.408, **29.998 seconds** after that later password-task entry.
No final pepper-tag-returned marker or full baseline result was captured.
The 23.150-second interval from password-task entry to factory-returned includes
all preceding task work; it is not a measured factory-construction duration.

The failure boundary has moved beyond the earlier founding readback stall.
Timing is consistent with the unchanged native budget, but the exact exclusion
trigger is still unlogged. Full setup/allocation and durable business outcomes
remain unknown; the uncertain installation and earlier failures are preserved.
Intermediate retention markers do not establish complete founding acceptance,
branch/employee installation, retail effects, RPC or restart behavior.

ART also reported duplicate `android.app.AppComponentFactory` classes across
the target and instrumentation APKs, with interpreter fallback. This is an
observed packaging diagnostic, **not an established cause of the native crash**.
Later read-only APK/intermediate inspection identifies that factory as an
AGP/R8/D8-generated API-compatibility stub, not a platform class bundled by a
production dependency or L8. The inspected APK pair overlaps in 15 synthetic
`android.*` and 176 `j$` definitions, with no shared `com.ukkera.pos` or
`androidx.core` definitions. A blind dependency-to-`compileOnly` conversion is
therefore not a supported fix. Complete ART deduplication and its contribution
to elapsed time or the crash remain unverified; no build or runtime was executed
for that inspection. No unchanged runtime retry is justified by this result.
Deferred installed execution remains #63; actual setup/integration defects stay
with #55/#51/#59. Independent POS development continues.

## Later installer registry-read cleanup — 2 November 2026

The company-backed legacy `retainState` projection no longer decrypts,
canonicalizes and validates the same authenticated previous company state twice
before writing. Its observed bootstrap and snapshot identity are checked with
fresh full physical continuity and all seven native-key checks. The shared
writer is private: both synchronous entrances obtain their own actual current
state, without a reusable observation, cache or caller-supplied verifier.

Whole extension preservation, next-state/transition validation, revision
progression, reservation-before-password-derivation and complete authenticated
post-write readback are unchanged. Direct company writers retain their existing
read/key-check path. Source review found no actionable defect within this change.
Android security compilation passed; **8 existing Android-host password
regressions passed**, zero failures/errors/skips. The initial invocation selected
a fixture helper rather than the test class and returned `No tests found`; the
corrected class selection passed without a production-code change. That failed
invocation is preserved, not counted as test execution.

```sh
cd apps/pos
./gradlew :core:security:compileAndroidMain --console=plain
./gradlew :core:security:testAndroidHostTest \
  --tests 'com.ukkera.pos.security.LocalPasswordHasherPortableRegressionTest' \
  --console=plain
```

These host checks exercise password compatibility, not native registry custody,
key substitution, persistence, interruption, restart or full setup. No Android
runtime retry or APK assembly was performed. Timing savings and successful
completion within the original budget remain **unverified**. Password rounds,
expiry, native budget and security policy are unchanged. Deferred native tests
remain #63; the actual setup/integration gap remains #55/#51/#59.

## Company state-read entry cleanup — 3 November 2026

`AndroidLocalProvisionerRegistry.readState` now delegates the company-backed
branch before the legacy continuity check. The delegated `readCompanyState`
still begins with complete physical continuity before any snapshot read or null
return. The legacy branch keeps its continuity-before-read guard; exceptions
remain unchanged. No suspension, mutation or accepting return intervenes.

Source review accepted the two-line ordering change; Android security
compilation passed on that unchanged source. No native execution or measured
performance result is claimed. Authentication, key checks, password work,
readback and the original watchdog budget are unchanged. This is not an
established crash fix; the company-founding gap remains #55/#51/#59 and
installed tests remain #63.
