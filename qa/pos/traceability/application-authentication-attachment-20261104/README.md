# Application authentication attachment — 4 November 2026

Scope: #49/#50, with authentication #14, device/RPC #16 and required production
integration #59. This record applies to the source commit containing it (parent
`40dc2edd6c57cc09428358d192b281c88eddf844`). It is a source integration and
supporting automated checkpoint, not complete remote business or platform acceptance.

## Integrated implementation

- The common application authentication/session engine accepts the actual narrow
  authentication service without fabricating a full business client, trusted peer,
  Master incarnation or financial intent journal. Authentication-only sessions
  expose status, Current, refresh and logout; business routes/restoration remain
  explicitly unavailable.
- Shared LAN setup retains an immutable optional ENROLL/REOPEN/RECOVER disposition
  before target transfer. No choice preserves transport-only behavior. Android
  acquires the approved additional-device credential custody before RPC consumes
  its raw target; the admitted AES/head/file owner remains independent of the
  retired target. ENROLL requires fresh native allocation evidence; REOPEN/RECOVER
  never create missing key/history.
- Application publication samples the exact retained Client/service/factory,
  target owner, journal and gateway currentness. Retirement withdraws positive
  publication and denies new work before draining accepted work and actual native
  close. Denial failures cannot skip cleanup or authorize replacement custody.
- Tagged credential profile v3 distinguishes remote attachment correlation from
  historical Master-incarnation semantics. Existing v1/v2 framing/meaning is
  preserved in source. Actual JVM file/AEAD profile round trips passed; independent
  historical binary compatibility and genuine native reopen remain unverified. No RPC wire or database schema changed.
- The authentication-only entry passes the remote service's 1024-character secret
  bound; default/full/company/enrollment paths retain their existing 256 bound.
  Shared English/Arabic UI identifies authentication-only availability.

## Review and compilation

Source review covered shared session reuse, native custody/transfer, exact lifetime,
publication/retirement, cleanup failure and test wiring. The review corrected a
password-bound compatibility regression and denial/cleanup ordering. Production
compilation found `Deferred<Boolean>` where `Deferred<Unit>` was required in
Android close; an explicit Unit return corrected the type without changing its
cleanup sequence. The corrected compilation passed. Source review is not native
execution or end-to-end acceptance.

JDK 21; matching official P2pKit 0.8.0-rc11. Affected compilation passed across the
initial module run and corrected application run:

```sh
./gradlew :adapters:local-rpc:compileKotlinJvm \
  :adapters:local-rpc:compileAndroidMain \
  :adapters:app-gateway:compileKotlinJvm \
  :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --console=plain
# After the Android type correction:
./gradlew :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --console=plain
```

## Automated results

**388 distinct JVM methods passed, zero failures/errors/skips** across compatible
runs: 383 in the focused checkpoint plus five subsequently added file/AEAD checks.
Production sources were unchanged between these runs; only the two new test files
were added.

| Module | Passed methods |
|---|---:|
| adapters/app-gateway | 179 |
| ui/app | 55 |
| adapters/local-rpc | 154 |
| **Total** | **388** |

New attachment checks: 18 gateway +15 session +6 binding/disposition +5 actual JVM
file/AEAD profile checks = **44**.
The remaining **344** are unchanged selected regressions. Counts come from actual
JUnit XML, not annotation inventory or earlier checkpoint results.

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*applicationauthenticationattachment.*' \
  --tests '*sessionpresentationv1.*' --tests '*sessionzeroaccessv2.*' \
  --tests '*sessionterminalv1.*' --tests '*sessionnoaccessv1.*' \
  --tests '*applicationlanattachment.*' \
  --tests '*FreshDevicePairingWorkflowControlledTest' \
  --tests '*LocalFreshDevicePairingIntentBoundaryTest' \
  --tests '*NewDeviceBranchNamespaceSupportingTest' \
  --tests '*UnsignedPairingContinuationControlledTest' \
  --tests '*UnsignedPairingRetirementDocumentBoundaryTest' \
  --tests '*RetainedDeviceAdmissionWorkflowV1ControlledTest' \
  --tests '*LocalMasterLaunchRecordIndependentPolicyTest' \
  :ui:app:jvmTest --tests '*CredentialEntryFrozenSupportTest' \
  --tests '*CredentialEntryFrozenRuntimeSlicesTest' \
  --tests '*SessionSensitivePresentationFrozenSlicesTest' \
  --tests '*SessionRuntimeFrozenPolicySlicesTest' \
  --tests '*SessionRuntimeFrozenNoAccessSlicesTest' \
  --tests '*RouteRestorationRuntimeFrozenSlicesTest' \
  --tests '*TerminalUiFrozenSlicesTest' --tests '*UkkeraRuntimeTest' \
  :adapters:local-rpc:jvmTest --tests '*authenticationexchange.*' \
  --tests '*factorylifecycle.*' --tests '*physicalsession.*' \
  --tests '*identityv1.*' --console=plain
```

The additional focused run passed all five methods in
`ApplicationAuthenticationJvmCredentialCompatibilitySupportingTest`:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.applicationauthenticationattachment.ApplicationAuthenticationJvmCredentialCompatibilitySupportingTest' \
  --console=plain
```

These tests use actual JVM POSIX files, AES-GCM, locks, forced writes and fresh
journal-reader instances with an explicitly synthetic key/custody carrier. V1/v2
reopen preserves captured ciphertext and original pending history; mixed v3 keeps
historical/remote bindings distinct even with equal scalar IDs; v1/v2 promotion
preserves original attempts/session carriers and pending/revoked markers. Ancillary
enrollment/administration payloads are empty. Current-writer round trips are **not**
independently produced old-binary goldens, protected native custody, anti-rollback,
RECOVER proof, process restart or automatic-publication evidence.

The new tests execute the real shared gateway/session/settings and credential model
with controlled service/journal/lifetime ports. They cover ordered intent/credential
retention, exact fresh Current comparisons, ownership rechecks, refresh retirement,
unknown login/refresh/storage/logout, terminal cleanup, absent business capabilities,
mutable buffer ownership and immutable disposition/tag semantics. They do not
execute actual native/RPC authority or durable encrypted storage. The unchanged
[design](../../designs/application-authentication-attachment/README.md) and
[wiring map](../../wiring/application-authentication-attachment-v1/README.md)
preserve exact supporting coverage and six observable gaps.

## Remaining implementation and verification

- All **30 whole APP-AUTH cases remain NOT RUN**. Cases 023–027 and 029 have no new
  supporting methods; covered slices do not qualify the other variants.
- Required genuine protected custody, original approval/transfer, Master/RPC
  authentication, authoritative persistence, races and restart remain #59.
  Positive native/coordinator publication, ENROLL/RECOVER, independent historical v1/v2 binary
  compatibility and business-cut observations are not qualified. The JVM round trips
  above do not fill those gaps.
- Protected business/resource RPC, current-permission commit/disclosure fencing,
  genuine paired employee intent custody and production business attachment remain
  unfinished #49/#50 work. Authentication-only availability is not a usable POS
  business client; neither Issue closes on this checkpoint.
- Android founding #55, desktop native #56 and Apple native #57 remain unfinished.
  Android API24/API31+ and other installed/emulator/physical execution belong to
  #63; owner acceptance remains #61, all unpassed by this run.
- No new APK, installed-runtime, owner-ready or production-ready result is claimed.
  Central implementation and verification remain held.
