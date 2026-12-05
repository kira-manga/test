# Original-session association at protected client observations — 11 November 2026

A second protected `Current` reply could previously report a different session
or generation while keeping the same employee, branch and device, and reach a
workflow read. Employee/device/branch conflicts were refused by the adapter but
left the original root interactive. This is a client association defect; these
controlled results do not establish a genuine Master authorization bypass.

## Production change

Actual root-issued credential leases now retain an immutable nonsecret snapshot
of the original employee/scope/device, login, session, generation and access/work
expiry metadata. Every existing shared protected observation checks the reply
against that snapshot, including policy actor/scope consistency. A conflict
signals retirement of the exact original attachment and refuses before protected
adapter work. Explicit denial retains the earlier terminal handling; failed
negative holders stay in existing root retry custody.

The snapshot copies no journal row, access/refresh credential or mutable policy.
Policy revision and resource grants can change within the same original session.
[Compiled JVM field inspection](association-class-inspection.json) confirms the
holder has only the six private final nonsecret metadata fields; no journal-row
or credential field is emitted. This is not a native memory-erasure claim.
The public two-argument lease constructor retains its existing caller lifetime
responsibility; it supplies no installed-root association or new authority.
The endpoint object/result-acceptance SPI, wire/schema/journal formats, original
operation identities and the original unsplit 30,000-ms native budget are unchanged.

## Frozen supporting execution

The six methods wire existing [MRSR-01](../../designs/master-rpc-session-revocation/cases-v1.md)
observables: repeated unchanged identity with a separate resource refusal, and
changed employee/session/generation/device/branch. The harness validates the
existing packet manifest. [Source binding](preexecution-binding.json) records
these unchanged expectations and the supporting harness before the correction.
No independent case or expected result was authored by the implementer.

The [pre-fix baseline](baseline-results.json) executed **six methods: one passed,
five failed**, zero errors/skips. Session and generation changes reached the
controlled protected read rather than returning `SESSION_ENDED`; employee,
device and branch changes returned refusal but left the root active.

The [corrected full gateway run](results.json) passed **1,308 methods / 152 suites**,
zero failures/errors/skips, including all six byte-identical association methods
and the previous terminal-observation regressions. JVM, Android, `iosArm64` and
`iosSimulatorArm64` compilation passed: **BUILD SUCCESSFUL in 4m 32s**. Tested
sources and frozen expectations did not change during execution. Prior runs and
failed XML are retained. The earlier 564-method UI result is on unchanged UI
source; it was not rerun for this gateway increment.

From `apps/pos`, with JDK 21 and the configured POS Android toolchain:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  :adapters:app-gateway:compileAndroidMain \
  :adapters:app-gateway:compileKotlinIosArm64 \
  :adapters:app-gateway:compileKotlinIosSimulatorArm64 --console=plain
```

For the six supporting methods only:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionterminalv1.WorkflowOriginalAssociationFrozenSlicesTest'
```

## Local package

The [fresh package record](android-package-check-results.json) binds the current
source to a signed nondebuggable API24/target37 APK: **34,267,822 bytes**,
SHA-256 `49c9eba0920e8aef13b2776e18ec56912b517656d7a8be4c8128b2515384eb1a`. Assembly passed in2m3s and fatal lint in21s;
the existing single signer, v2/v3 signatures, four ABIs and alignment verified.
DEX contains the association holder and observation/retirement methods. The
retained source51 executor remains byte-identical/v2-only and was not rebuilt/run.
The new APK was not installed, launched, instrumented or uploaded. Public
source59 downloads and all preceding local candidate evidence remain unchanged.

## Limits and remaining scope

These are supporting client slices, not whole MRSR-01 qualification. The actual
branch/workflow adapters, exact attachment fencing and encrypted JVM journals
run with controlled Master authentication/current replies and resource refusals.
Symbolic fixture identifiers are deterministically encoded as typed IDs; the
existing controlled client uses generation 1 and its next generation rather than
the full Master fixture's 9/10. No native admission, genuine employee issuance,
authenticated SDK physical lifetime, accepting business service or financial
operation is supplied. The business-intent set is empty. Reopened credential
readback does not prove financial-original preservation.

The six methods do not separately inject login/expiry/policy-association
conflicts or exercise every protected gateway site. Those checks are implemented
and regression-compiled; no full per-field/per-site runtime claim is made.
Cancellation, failed cleanup and superseded-adapter behavior retain the previous
controlled regression coverage. Native identity/custody, genuine Master/RPC
revocation, installed execution, independent source re-review, complete frozen
cases, whole #14/#50/#59/Epic scope and owner acceptance remain open. Changes
remain local pending authorized branch integration; no commit, push, Actions,
financial-original redispatch or deployment was performed. The auxiliary
repository remains public as directed.
