# Approval provenance and generated documentary retry — 1 November 2026

Owning work: [#13](https://github.com/ukkera/kmp-apps/issues/13),
[#52](https://github.com/ukkera/kmp-apps/issues/52),
[#21](https://github.com/ukkera/kmp-apps/issues/21),
[#51](https://github.com/ukkera/kmp-apps/issues/51).
This increment follows `18745e2`; source and tests are in this commit.

## Implementation and review

- Shared `AuthorizedAction` now exposes the actual consumed approver identity and
  approver policy revision. Direct proofs keep all approval fields null. The
  private factory receives the exact operation-bound consumed record and checks
  requester, requirement, operation and requester policy binding. Approval
  consumption, current revalidation, expiry, CAS and same-effects transaction
  rules are unchanged; this is not persisted business provenance or a new grant.
- Six additive PCR1 client tests cover a fresh generated completion identity,
  encrypted durable append/reopen, immutable refused body/result, immediate-child
  recovery, child-before-predecessor archive and separate explicit transfer.
  Test-local counters assert the named before-append, lost-durable-append-reply
  and failed-archive cuts are actually reached.
- Production source review accepted the approval change. Test-wiring review
  accepted the bounded provenance and retry assertions after the fault-cut
  observations were added. DI2's fixed step 901 and frozen expectations remain
  unchanged; generated output belongs only to the separate PCR1 binding.

## Verification

The selected JVM run recorded **46 methods passed**, zero failures/errors/skips:

| Executed suite | Methods |
| --- | ---: |
| Approval provenance public reducer slices | 17 |
| Existing authorization / approval regressions | 14 / 6 |
| Fresh generated documentary retry | 6 |
| Existing documentary completion retry regressions | 3 |

The initial combined run passed the security tests, then stopped during downstream
compilation because the Gradle JVM garbage collector was thrashing. This was a
build failure, not a failing test. The targeted continuation passed the nine
gateway methods and all three affected Android compilation tasks below; the final
command exited successfully. The successful security tests were not repeated.
No application behavior or checked-in build configuration was changed to recover
from the build-heap failure.

```text
:core:security:jvmTest
--tests com.ukkera.pos.security.independent.approvalprovenancev1.*
--tests com.ukkera.pos.security.ApprovalTest
--tests com.ukkera.pos.security.AuthorizationTest

:adapters:app-gateway:jvmTest
--tests com.ukkera.pos.app.gateway.independent.documentaryclientv2.DocumentaryClientGeneratedRetryFrozenSlicesTest
--tests com.ukkera.pos.app.gateway.independent.documentaryclientv2.DocumentaryClientFrozenCompletionRetrySlicesTest

:core:security:compileAndroidMain
:adapters:app-gateway:compileAndroidMain
:apps:android:compileLocalTestingKotlin
```

## Exact coverage limits

- Approval tests exercise the real public evaluator/reducers with controlled
  identities/current snapshots and passive final-proof observations. They do not
  execute a goods receipt, genuine current authority, approval storage/CAS,
  all-or-none business effects, durable original result or native history.
  APV-09 denied/revoked status and original recovery/conflict remain unbound;
  revocation/pending-policy source slices do not qualify their production sources.
- Retry tests use actual encrypted JVM custody and reopen with controlled custody
  and endpoint replies. Named response cuts are not disk-full, process-kill or
  physical storage-failure qualification. Local permission/owner hints do not
  establish authoritative Master revocation or delayed-callback recovery.
- All complete APV/PCR1/DI2 cases remain NOT_RUN. No device, native SAF or new APK
  execution is claimed. Device-only execution belongs in #63; owner acceptance #61.
- #52 still needs exact current signed-rule/product/catalog/action/actor/document
  matching, immutable use/retention records and original approval/history joins.
  Existing v1 policy sources cannot represent those bindings and remain unavailable.
  Actual policy rows use branch/publication identities rather than the policy ID;
  immutable SKU publications can use revision zero. These require additive,
  compatibility-preserving integration, not relaxed source checks.
- Genuine positive non-device production integration remains #59. JVM native
  original/history/owned-driver composition remains absent (#56/#51); Apple
  native composition remains #57. Protected remote integration retains its
  official upstream P2pKit #531 dependency, without a POS library fork.

No Feature/Epic closure, owner-ready APK, whole-local completion or product
acceptance is established. Central implementation and verification remain held.
