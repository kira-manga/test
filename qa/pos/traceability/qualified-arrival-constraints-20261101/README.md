# Qualified-arrival constraints — 1 November 2026

Work: [#52](https://github.com/ukkera/kmp-apps/issues/52),
[#21](https://github.com/ukkera/kmp-apps/issues/21),
[#13](https://github.com/ukkera/kmp-apps/issues/13),
[#51](https://github.com/ukkera/kmp-apps/issues/51). Baseline: `a5c43ef`.
The source and tests described here are included in this commit.

## Implemented and reviewed

- `TransactionApprovalPermit` derives its approval and actual approver recovery
  identities from the same immutable final authorization. Separate identity
  arguments are removed. Transaction ownership, dependency rereads, single-use
  consumption, CAS and final current authorization are unchanged. Direct proofs
  cannot construct this permit. Persisted/wire formats are unchanged.
- Shared `PurchasingArrivalRuleConstraints` compares one complete explicit rule,
  requester and operation-bound proof, actual approval route, supplier and every
  product/catalog coordinate, ordered selected/resolved document manifests, and
  explicit retention selection. It rejects mismatches without effects.
- Production source review and separate frozen-test wiring review accepted these
  bounded changes. The matcher has no production caller yet. `NO_MISMATCH` grants
  no authority, consumes no approval and qualifies no arrival or original file.

## Actual verification

**26 JVM methods passed; zero failures, errors or skips.** The unchanged
[QAM freeze](../../freezes/qualified-arrival-matching-v1/README.md) is wired through
real public factory/evaluator/approval reducers using controlled supplied facts.
Review independently counted 278 assertions of comparison outcomes, including
repeats (35 agreement / 243 mismatch); this is static coverage accounting, not a
separate runtime counter or production transaction result.

```text
:core:security:jvmTest
--tests com.ukkera.pos.security.independent.qualifiedarrivalmatchingv1.QualifiedArrivalMatchingV1FrozenUnitSlicesTest
```

All three affected compilation tasks succeeded:

```text
:core:database:compileKotlinJvm
:core:database:compileAndroidMain
:core:security:compileAndroidMain
```

The previously passing 46-method approval/documentary run was not repeated.
There is no dedicated executed Room permit/resource test; approval identity
observations and constructor compilation do not prove that transaction behavior.
No APK assembly, emulator, simulator or physical-device execution occurred here.

## Remaining work and limits

- All five complete QAM cases remain **NOT_RUN**. Bound slices do not supply
  authenticated current native policy/catalog/product sources, original bytes,
  current actor/session/device gates, durable approval consumption or recovery.
- The public signed publication revision binds fixture revision 8. Separate
  policy revision 6, catalog ID, supplier/SKU/catalog scope, supplier revision at
  document capture and complete retention-policy provenance remain unbound.
  Unrepresentable partial proof tuples are not fabricated. See the
  [binding inventory](../../../../apps/pos/core/security/src/commonTest/kotlin/com/ukkera/pos/security/independent/qualifiedarrivalmatchingv1/README.md).
- Actual arrival integration requires an additive profile preserving v1's null
  policy/attachment gates and positive-generation checks, genuine generation-zero
  source coordinates, atomic immutable document-use/retention and original history.
  The [direct workflow behavior](../../contracts/unpriced-arrival-direct-workflow.md)
  defines that next integration; it is not an implementation result.
- Approval-backed history still lacks genuine issuance/private-MATCH, both actors'
  original dependencies and consumption joins. Existing null-approval history
  guards remain intact. A captured approval-ID locator is not approving authority.
- Genuine positive non-device production integration remains #59. Native platform
  composition remains #55/#56/#57; the known original Android founding crash is
  unchanged. Protected remote RPC retains upstream P2pKit #531; no local SDK fork.

No Feature closure, owner-ready APK or complete-local claim. Deferred device
execution remains #63, owner acceptance #61, and central work stays held.
