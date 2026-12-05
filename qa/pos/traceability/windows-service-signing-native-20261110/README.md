# Actual Windows service signing diagnostic — 10 November 2026

This developer-authored supporting probe narrows the service-identity, private-ACL
and signing gaps left by the user-scoped AES cipher checks. It is **not independent
qualification**, a native original ceremony, or production Master/Client composition.
No production provider or accepting default is changed by the harness.

The manual auxiliary-only workflow compiles the real security module and its
supporting probe, exports its actual test runtime classpath and installs a unique,
disposable SCM service on the hosted Windows runner. The SCM service runs as
LocalSystem with its exact unrestricted service SID. A child JVM inherits that
actual token; it must pass the unchanged production service/account/package and
non-impersonation observers before the production signing-key wrapper is used.
Caller-provided SID text does not replace the native observation.

The probe records distinct native stages: actual exact-token observation, wrong
account refusal, production software-KSP key creation with private-ACL readback,
real P-256 signing/public verification, confirmed close and denial of further use,
existing-only reopen/signing and duplicate-create refusal with the original key
unchanged. The namespace contains fresh random root/key IDs. Cleanup names only
the exact synthetic key and service; no key enumeration, wildcard deletion,
real installation, persisted identity or financial data is used. Private key
material never enters the JVM. The production wrapper supplies no deletion API;
exact synthetic-key cleanup lives only in this supporting harness.

**Preparation:** Linux/JDK21
`:core:security:exportWindowsServiceProbeClasspath` (with the checked-in supporting
init script) passed: 9 tasks, 4 executed, 5 up-to-date, 52 seconds. This compiles
the supporting probe and resolves its real runtime classpath; it executes no
native method. **Native execution:** the initial preparation had not run native code; actual outcomes follow below.
The workflow retains exact source/harness/run identity, stage output and the
actual exit/result. A native failure stays a failure; no fake token, relaxed ACL,
provider fallback or platform assumption converts it into a pass.

Even a positive diagnostic would not qualify the original write-ahead namespace,
creation-intent ordering, retained original possession/restart, protected STORAGE
or PEPPER, another service/user access denial, packaged/AppContainer profiles,
crash/power-loss behavior, native owner lifecycle, Master/Client or owner acceptance.
LocalSystem is a disposable supporting profile, not a production deployment choice.

## Actual native outcome

Run `42778395891`, source `06a250ed`, auxiliary
`071dc87e38c76fa4a248689531b1efad7a229d34`, **passed**. The genuine SCM-child JVM
returned exit 0 and recorded all eight stages, including exact production
service-token/private-ACL observation, signing, confirmed close, existing-only
reopen and duplicate-create refusal/original preservation. Exact synthetic service
removal returned `DeleteService SUCCESS`; the probe result includes successful
exact synthetic-key cleanup. [Result and retained evidence hashes](results.json).
These are developer-authored supporting observations, not independently frozen
case qualification. The broader limits above remain unchanged.

Subsequent source review found that a throwing native key-handle release during
failed signing/STORAGE acquisition could skip provider-handle cleanup. The two
acquisition paths now share independent one-attempt cleanup, preserving the
original failure and suppressing cleanup errors; persisted keys/intents are not
deleted or adopted. The successful run above predates this follow-up. Its
compilation/regression and native rerun are recorded separately when executed;
no injected native cleanup exception is claimed.

The acquired-handle follow-up at `ff583a43` passed Linux/JDK21 compilation and
**447 security methods, zero failures/errors, 24 explicit platform skips**
(423 non-skipped). [Exact regression](acquisition-cleanup-jvm-regression.json).
Its genuine actual-service rerun `42779859714` also **passed** all recorded native
stages with child exit 0, including duplicate-create refusal and unchanged-original
reopen. [Exact native result](acquisition-cleanup-native-results.json). This does
not inject a failing `NCryptFreeObject`; cleanup-failure qualification remains open.

## Frozen no-service-SID slice — actual negative run passed

The supporting workflow now also accepts explicit SCM SID type `none`. This
wires only the existing [E3-008-006 frozen expectation](../../designs/foundation-installed-application-identity-v3/cases.md):
a service account alone cannot be accepted when its process token has no
per-service SID. The unchanged production identity observer and signing guard
must both refuse before any key creation is invoked. The SCM mode and exact
source/harness/run are retained. This is a bounded negative native slice, not
full case qualification: multiple service SIDs, restart and different-user
impersonation remain unexecuted. The frozen packet is unchanged. The positive
service signing result above is kept separate.

Run `42781005981` at source `53f496da`, auxiliary
`8cc3d0799557bb234d04550359e3e5987b006335`, **passed**. The actual SCM service
ran with SID type `none`: the native identity observer and production signing
service guard both refused, and no key creation was invoked. Child exit was 0
and exact synthetic service deletion succeeded.
[Source, stages and retained evidence hashes](no-service-sid-native-results.json).
This closes only this bounded missing-service-SID negative slice; all other
E3-008-006 variants and broader custody/installed-role obligations remain open.
