# Shared credential-entry correction — 3 November 2026

Base: `79c177fed4c3b073bf31d099e5e52b189f5053b8`; tested production changes
are the credential-entry files in the commit containing this record. Environment:
JDK 21, Linux JVM rendering under Xvfb and the repository's pinned dependencies.

## Implemented and reviewed

Sign-in and employee-enrollment fields retain exact transient edits instead of
truncating passwords or keeping a previous account/name after oversized input.
Shared Kotlin predicates enforce the existing UTF-16 bounds in runtime entry,
submit buttons and keyboard Done actions. Overlong input is visibly invalid;
correcting it restores eligibility without restoring previous enrollment consent
or account-change device-move confirmation. A nonempty name remains clearable
after identifier-only enrollment status. Invalid-entry feedback is localized.

Source review accepted the complete correction. Master/native authorization,
credential policies, password masking, transient disposal and submitted-buffer
cleanup are unchanged. No persisted format, RPC contract or public API changed.

## Verification

Common metadata, Android production and JVM production compilation **passed**.
The unchanged common/runtime selection passed **34 methods**: 7 support methods
(53 predicate evaluations), 16 actual runtime methods (78 entry invocations),
and 11 existing `UkkeraRuntimeTest` regressions. Zero failures/errors/skips in
these classes. The subsequent rendered-only retry passed **13 methods**, zero
failures/errors/skips: all 242 fresh-fixture vectors completed, including 124
exact refusing submissions, in English and Arabic.

These are **47 distinct passing methods across compatible runs**, not a single
all-green 47-method run. Only the rendered harness observation changed between
the runs; production, common/runtime inputs and expected outcomes were unchanged.

```sh
./gradlew :ui:app:compileCommonMainKotlinMetadata \
  :ui:app:compileAndroidMain :ui:app:compileKotlinJvm --console=plain
xvfb-run -a ./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.credentialentry.*' \
  --tests 'com.ukkera.pos.app.UkkeraRuntimeTest' --console=plain
xvfb-run -a ./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.credentialentry.CredentialEntryFrozenRenderedSlicesTest' \
  --console=plain
```

The first test attempt failed compilation on a missing semantics import. The
import-only retry executed 47 methods: 34 passed and all 13 rendered methods
failed at an incorrect harness observation. `navigator.token()` captures a fresh
opaque fence ticket; whole-token reference equality is not the unchanged-entry
contract. The corrected harness checks validity of the original token and exact
navigation generation, area, entry and revision, retaining the other no-session
assertions. Source and both harness mappings were reviewed; frozen inputs and
expected product behavior remain unchanged. The original failures are preserved,
not relabeled as passing results.

[Frozen V1/C1 cases](../../designs/credential-entry/cases.md) ·
[Behavior contract](../../contracts/LOCAL-CREDENTIAL-ENTRY.md).
The new tests exercise the actual shared runtime and rendered entry screens,
with controlled refusing/failing gateways, not an accepting authentication service.

## Limits

- Runtime/UI groups do not qualify native authentication, enrollment approval,
  current Master permissions, persistence, RPC or restart.
- Attempted identity-allocation counts and a previously accepted-session baseline
  are not exposed by these entry fixtures. Zero submitted identities/null request
  state and unchanged unauthenticated roots are narrower observations.
- Broader saved-state/diagnostic/native credential sinks and real OS keyboard
  delivery remain unverified. JVM rendering does not verify installed Android,
  iPhone/iPad or macOS behavior. Whole cases with these gaps are not passed.
- The [current signed application/test pair](../android-current-candidate-20261103/README.md)
  includes this correction. Packaging and signing checks passed; installation and
  runtime execution remain **NOT RUN**. The earlier application-only result is
  retained as history in the packaging record.

Owning implementation: #14/#40; genuine integration: #59; deferred installed
tests: #63; owner acceptance: #61. Broader Features remain incomplete; central
implementation and verification remain held.
