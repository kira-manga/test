# Original-lease terminal observation — 11 November 2026

Local source builds on `418792d2` plus the retained uncommitted review,
administration, policy-discovery and route-inventory work. A workflow adapter
could obtain a current credential, then observe `LocalSessionViewResult.Denied`
at its own protected current-session check while the actual root remained
interactive. Caller cancellation could also discard that completed observation
before presentation received it. This is a session/presentation retirement
defect; no Master authorization bypass or unauthorized business effect was shown.

## Production change

The actual branch owner binds a negative retirement sink to each original
credential lease. Ten existing current-session observation sites now use that
lease: workflows, setup closure, administration, physical operations, company
catalog, FOOD configuration, price policy, catalog release, return rights and
serial registration. A completed current-session denial signals the sink before
caller cancellation/currentness checks can discard it. The owner compares the
exact original attachment key before retiring its session; an old lease cannot
retire a successor attachment.

The owner fences access and lifecycle even when required negative cleanup fails.
Exact failed holders remain in the existing root retry custody. Retirement is
not confirmed native close. Ordinary business/target permission refusal and a
second current observation returning Busy/Unavailable do not invoke this sink.
Company-head proof refusal remains a separate native authority boundary.

The public two-argument credential-lease constructor is retained. The endpoint
object and its durable-result acceptance SPI are unchanged; no forwarding wrapper
or extra current-session RPC was added. Master statuses, wire/schema/journal
formats, authority, original request identities and the unsplit native 30,000-ms
budget are unchanged. Definite administrative self-revocation retains its
existing exact-result handling.

## Frozen supporting execution

The six implementer methods wire the prior independent
[STC-S03/S10/S11/S12/S19 expectations](../../freezes/session-terminal-cleanup-v1/cases.md).
No frozen case, fixture, expected outcome or old test assertion changed.
[Pre-execution binding](preexecution-binding.json) identifies the frozen packet
and stable harness. These are supporting slices, not new independent test design.

The [initial harness run](initial-harness-results.json) ran six methods: two
passed and four failed. One failure was a harness timeout: a held workflow read
and simultaneous explicit refresh contend for the actual journal serialization
lock. That unsupported test schedule is not a production defect. The successor
slice was rewired to use supported sequential refresh, with the original
successor-isolation expectation retained. The initial failure remains recorded.

The [stable pre-fix run](baseline-results.json) ran six methods: **three passed,
three failed**, zero errors/skips. Terminal denial, denial after caller
cancellation, and denial with a failed negative holder all left the root current.
Ordinary scoped refusal, temporary second-observation unavailability and
superseded-adapter isolation passed.

The [corrected full gateway run](results.json) passed **1,302 methods across
151 suites**, zero failures/errors/skips, including the six byte-identical stable
supporting methods. Android and both iOS target Kotlin compilations passed in
the same invocation: **BUILD SUCCESSFUL in 4m 31s**. Tested source and the frozen
packet did not change during execution. The preceding **564-method UI result**
is on unchanged UI source and was not rerun for this gateway increment.

Reproduce with JDK 21 and the configured POS Android toolchain, from `apps/pos`:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  :adapters:app-gateway:compileAndroidMain \
  :adapters:app-gateway:compileKotlinIosArm64 \
  :adapters:app-gateway:compileKotlinIosSimulatorArm64 --console=plain
```

For only the six supporting methods:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionterminalv1.WorkflowTerminalObservationFrozenSlicesTest'
```

## Local Android candidate

The [fresh package record](android-package-check-results.json) binds the tested
local source to a signed nondebuggable API24/target37 APK: **34,267,822 bytes**,
SHA-256 `821ba5a984029e0e49634df04d0f117d26521430f8d1c036c2085808ff7eba5a`. Assembly and fatal lint passed; package/SDK/four-ABI, one existing
signer, v2/v3 signatures and alignment verified. DEX contains the new session
observation/attachment-retirement methods. The same testing signing key was used.
The retained source51 executor is byte-identical, v2-only and was not rebuilt/run.
This APK was not installed, launched, instrumented or uploaded. Public downloads
still contain source59; prior local packages and their records remain retained.

## Evidence limits

The branch/workflow adapters, attachment/session fences and encrypted JVM
credential/intent journals are real. Master authentication/current replies and
identity/policy labels are controlled DATA. Protected business reads only return
refusals; no accepting business service, native identity/custody, genuine Master
revocation, RPC or financial operation is exercised. Failed cleanup holders are
in-process probes. Credential-original readback/reopening is checked, but the
business-intent set is empty: financial-original preservation is not qualified.

The successor slice checks an old adapter after a supported refresh; it does not
claim execution of a delayed denial racing a refresh behind the workflow's
serialization lock. The other observation sites are source-wired and compiled
with the full regression; this is not complete per-site native qualification.
Installed/native execution, independent source re-review, full frozen cases,
complete #14/#50/#59/Epic scope and owner acceptance remain open. No Actions,
remote push or financial-original redispatch was performed. The auxiliary
repository remains public as directed.
