# Protected current employee-policy discovery — 11 November 2026

This local increment builds on `418792d2` and the verified uncommitted source-review
and administration-retirement corrections. The existing authenticated employee
detail exposed grants, account/policy revisions and session/token limits, but
omitted the activated policy's throttle and approval configuration.

The shared employee view now displays exact policy employee ID, company/branch
scope, activated revision and complete grant count, together with all configured
throttle values, approval validity and named self-approval actions. Absent approval
and an empty named-action set remain explicit. These are configured policy values;
no live throttle counters, verifier, credential, token or key material is added.
The complete configuration renderer is reused by enrollment, policy-replacement
review and protected current employee discovery, with unchanged English/Arabic
review labels and values.

The existing protected directory/target read supplies these values. No query,
permission, gateway, current-authorization check, durable journal, policy mutation,
original identity or wire/storage format changed. A displayed snapshot grants no
authority. Refresh it before using the exact employee ID and predecessor revision
in local setup; preparation and activation still check current state separately.
No private projection or authority is transferred between navigation roots.

## Verification

The existing full UI JVM suite passed **564 methods across 72 suites**, with zero
failures, errors or skips. This includes all **24** existing complete employee-policy
rendered methods, covering English/Arabic and complete policy configurations.
Android and both iOS UI Kotlin target compilations passed in the same invocation:

```text
./gradlew :ui:app:jvmTest :ui:app:compileAndroidMain \
  :ui:app:compileKotlinIosArm64 :ui:app:compileKotlinIosSimulatorArm64 --console=plain
```

`BUILD SUCCESSFUL in 6m 35s`. All recorded UI source and frozen bytes stayed
unchanged throughout execution. [Source hashes and all 72 result XML hashes](results.json)
identify the exact dirty-source execution. The configuration-rendering body is
byte-identical to its predecessor after normalizing only the language-helper
identifier; this check and the account-detail boundary trace are implementer
source review, not independent review.

A fresh local signed Android candidate includes this display and the prior
review/administration corrections. Its **34,267,822 bytes** have SHA-256
`0080a1ef6eb063d84caf8cb8f06c8f342314f15bc26161dbcfd8fab8518fb923`. Assembly and fatal lint passed; package/SDK/ABI, single-signer v2/v3
signature and alignment checks passed. The prior signing key was reused.
[Exact packaging results and source hashes](android-package-check-results.json).
The retained source51 executor is byte-identical and was not rebuilt/run; its
previously verified v2 signature remains distinct from the application's v2/v3.
No application install, launch, instrumentation, upload or Actions dispatch ran.
Published downloads still contain source `59eb79f7`.

No new cases/oracles or frozen expectation edits were made. Existing complete
employee-policy rendering checks exercise the reused renderer through setup;
they do not independently qualify the newly connected administration screen.
No installed employee-discovery, native setup, genuine approval/activation,
role-default editing, delegated creation/reactivation or whole-feature acceptance
is claimed. A guided discovery/authoring connection across the two separately
authorized roots remains unfinished. Epic #3 and Feature #13 remain open.
