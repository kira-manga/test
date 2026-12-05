# Administrative permission-loss presentation — 11 November 2026

Local changes build on `418792d2` and the source-review follow-up patch. A denied
administrative operation observation previously erased the selected original
request. A denied directory refresh cleared the directory but retained its
private operation/receipt presentation. These are presentation/recovery defects;
no new Master authorization bypass or financial effect is established.

The shared controller now keeps the immutable original request for protected
recovery while removing the denied directory, target/cursor, receipt and password
presentation. The UI displays only its original request ID until a protected
original-result observation succeeds. Directory access returning on its own, or
an unavailable original lookup, cannot restore the private action/target details.
Scoped DENIED leaves the unrelated current employee session active. Fresh
requests, submission, cancellation and acknowledgement stay unavailable through
the restricted presentation; recovery uses the selected exact request ID.

Gateway authorization, durable administrative journal, original operator,
request/receipt formats, native storage and the shared 30,000-ms native operation
budget are unchanged. This increment supplies no missing native Master/Client
composition, employee discovery, handoff support or financial capacity.

## Frozen requirements and reproduced failure

The six implementer supporting L1 methods wire existing **STC-S10/STC-S19**
permission-loss/original-recovery invariants. No frozen requirement or prior test
assertion was relaxed. The runtime, entry ownership and administration controller
are real; session, directory and retained-result observations are controlled DATA.
This is not independent test design, genuine Master/Room/native authorization,
complete frozen-case qualification or owner acceptance.

[Baseline evidence](baseline-results.json) preserves both failed invocations.
The first fixture reused a navigation token retired by activation/guard changes;
its four failures did not reach the intended denials and are harness failures.
After using the current token for each deliberate call, all four baseline checks
failed at the intended boundary: three lost the selected original; the denied
directory refresh retained its private receipt. The production correction came
after that second run. The four baseline behavior assertions remain; final wiring
also observes the restricted display projection and adds directory-only recovery
and unavailable-original continuation checks.

Pre-execution bindings preserve [initial](preexecution-binding.json),
[corrected baseline](preexecution-binding-v2.json) and
[final six-method wiring/source](preexecution-binding-v3.json) hashes. All three
exact harness versions are retained locally and match those recorded hashes.

## Verification

The [corrected full UI regression](results.json) passed **564 methods across
72 suites**, zero failures/errors/skips, including all six new administration
slices. Android, `iosArm64` and `iosSimulatorArm64` UI Kotlin compilation passed
in the same invocation: `BUILD SUCCESSFUL in 6m 44s`. The run includes all prior
546 UI methods, the six setup-denial slices, six document cleanup slices and
six administration slices. Exact source and XML hashes are recorded.

```text
./gradlew :ui:app:jvmTest :ui:app:compileAndroidMain \
  :ui:app:compileKotlinIosArm64 :ui:app:compileKotlinIosSimulatorArm64 --console=plain
```

Current changes remain local and uncommitted pending authorized branch integration.
No independent re-review or Epic/platform completion is claimed.

A [new local signed Android package](android-package-check-results.json) includes
this administration increment and the prior review corrections. Assembly passed
in 3m 15s and fatal lint passed in 22s. The application is 34,267,822 bytes,
SHA-256 `7b957e26c40047930e00c4512f47d2c06d4123d18cf9babd9fc49a5e85715fe9`. It remains the nondebuggable isolated
`com.ukkera.pos.local.testing` package, minSdk24/targetSdk37 with ARM64/ARMv7/x86/x86_64.
Its base is `418792d2` plus the recorded uncommitted source patch; production hashes
match the tested files above. It has not been installed, launched or uploaded.

The app verifies v2/v3 signatures. The exact retained source51 executor
(`3213c7a0…`) verifies v2, with no v3 signature. Both have one matching signer and
passed alignment checks. Signing material was reused; the executor was neither
rebuilt nor executed. The prior review-follow-up package record's top-level
v2/v3 fields describe its application, not a v3 signature on the retained executor.

Both Gradle invocations passed, but the enclosing retention wrapper initially
refused its mistakenly reused predecessor archive destination. That exit1 is
preserved. A retention-only recovery copied the new outputs to their intended
archive without rebuilding or overwriting old evidence; signature/hash/alignment
postchecks then passed. This is recorded separately from the successful builds.

These results do not establish rendered Arabic/accessibility behavior, genuine
revocation-versus-commit ordering, native cleanup/timing, installed Master/Client
or owner acceptance. Unresolved financial originals/finalization from prior runs
remain unchanged; no rollback or completed finalization is inferred.

## Successor current-policy display

The separately recorded [current employee-policy discovery increment](../employee-policy-discovery-20261111/README.md)
reuses complete configuration review in the protected employee detail. Its
564-method UI regression, both Apple/Android Kotlin compilations and fresh local
Android packaging are successor evidence; this administration baseline and APK
remain preserved at their original recorded source.
