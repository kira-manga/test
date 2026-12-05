# Combined JVM regression — 18 November 2026

The complete selected POS JVM/common test run passed at
**`d990ef97fcb3e3ce0aa3e87761116e8c247d69d0`**, clean on
`implement/ukkera-pos-local`. This satisfies the bounded regression and failure
classification deliverable [#89](https://github.com/ukkera/kmp-apps/issues/89).

**5,832 passed, zero failures, zero errors, 56 explicit skips:** 5,888 methods in
710 suites. All selected test tasks executed afresh; compatible compilation
outputs were reused. The invocation completed in 28 minutes 45 seconds.

```sh
./gradlew jvmTest :adapters:local-master-host:test :apps:desktop:test --continue
```

An execution-only init script disabled the selected Test tasks' up-to-date predicate.
It changed no source, test assertion, filter, expectation or opt-in property.

| Module | Passed | Skipped | Failures/errors |
|---|---:|---:|---:|
| app-gateway | 1,378 | 16 | 0 |
| catalog-store | 401 | 0 | 0 |
| inventory-store | 183 | 0 | 0 |
| local-rpc | 243 | 0 | 0 |
| sales-store | 629 | 0 | 0 |
| recovery-store | 6 | 0 | 0 |
| core/database | 1,208 | 15 | 0 |
| core/security | 548 | 24 | 0 |
| core/recovery | 55 | 0 | 0 |
| core/types | 66 | 0 | 0 |
| domain/catalog | 75 | 0 | 0 |
| domain/pricing | 80 | 0 | 0 |
| domain/inventory | 207 | 0 | 0 |
| domain/sales | 161 | 0 | 0 |
| desktop application | 15 | 1 | 0 |
| UI application | 577 | 0 | 0 |

The JVM-only local-master-host test task reported `NO-SOURCE`; it contributes no
passing or skipped methods. No regression defect was observed, so none was invented
to populate the defect queue. Compiler deprecations and existing warnings are not
test failures and were not used to expand this task into unrelated refactoring.

## Skip classification

- **16 gateway methods:** existing explicitly gated legacy-history supporting
  cases (`LegacyOrderMainHistoryNativeSupportingTest`, `LegacyWorkAncestorNativeSupportingTest`,
  `LegacyExchangeNativeSupportingTest`, `LegacyReturnCaseSourceNativeSupportingTest`,
  `LegacyIntakeExchangeRefundNativeSupportingTest`, and
  `LegacyPartialExchangeRefundNativeSupportingTest`). Their opt-in was not selected.
  Keep the [development-only compatibility decision](../planning/DEVELOPMENT-ONLY-COMPATIBILITY.md)
  and authentic-format requirements; a skip is not a passing legacy-recovery result.
- **15 database methods:** the existing opt-in `RoomAuthenticationTcpFrozenSlicesTest`
  and `Dra09TcpNamespaceSupportingTest` namespace executors were not selected by this
  ordinary JVM invocation. Their independent TCP obligations remain separate.
- **24 security methods:** ten genuine Windows DPAPI, five genuine Windows AES-GCM,
  and nine genuine macOS Keychain cases correctly require their target OS. This
  Linux run does not qualify those methods. Prior native package probes keep their
  own scope and are not substituted for these skipped assertions.
- **One desktop method:** the genuine Windows native console-access check cannot
  execute on Linux. Its separately recorded Windows package/access verification
  remains in the [installed-UI checkpoint](2026-11-18-installed-ui-integration.md).

## Meaning and limits

This is one combined source revision across all selected JVM/common modules,
including rendered Compose UI checks and the unconditionally selected genuine
Linux SOFTWARE cohost/native-history scenarios. The new [native journal/Receipt](2026-11-18-native-journal-receipt.md)
cases also passed in this combined run. Frozen independent tests and all earlier
failure/evidence records remain unchanged.

Android/Apple/native compilation, genuine TCP process scenarios, physical UI
testing, peripherals and owner acceptance retain their separate deliverables.
No installer was rebuilt for this test/documentation-only change. The
[delivered test installers](../INSTALL-AND-TEST.md) retain their exact recorded
sources and signatures. All nine physical Master/Client combinations remain
pending owner execution. Development Complete and Owner Acceptance Complete are
not claimed; the next ready implementation task is safe-float native history #86.
