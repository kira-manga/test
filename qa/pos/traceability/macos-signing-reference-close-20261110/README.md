# macOS signing-reference close correction — 10 November 2026

At `75304c24`, the original signing-key wrapper denies further use before native
reference release. It attempts both independent public/private references once,
clears its retained point, and confirms closure only after both calls return.
A second close after an uncertain release refuses; confirmed close is idempotent.
The same terminal state and independent-release behavior applies to temporary
loaded-key owners. Persisted keys are not deleted.

The existing Linux/JDK21 `:core:security:jvmTest` run at that revision passed:
**447 methods, zero failures/errors, 24 explicit platform skips** (423 non-skipped).
[Exact counts and XML hashes](jvm-regression.json). This proves JVM compilation and
common/JVM regression only; native macOS signing-key acquisition/release and
injected cleanup failures were not executed. Generic unsigned-host Keychain tests
do not supply a signed installed-service custody qualification.

A subsequent source correction also uses the independent-release helper when an
initial key-load validation fails, so one release exception cannot skip its peer.
That follow-up requires the next compilation/regression record; the result above
is kept specific to `75304c24`.

The failed-initial-load follow-up at `978cc2fa` passed the complete current
Linux/JDK21 security regression: **447 methods, zero failures/errors, 24 explicit
platform skips** (423 non-skipped), 45 suites. [Current XML identities and
counts](final-load-jvm-regression.json). This remains compilation/common/JVM
regression; no native macOS release/failure-injection claim is added.
