# Execution — iOS installed identity native boundary v1

- Freeze: `ios-installed-identity-native-boundary-v1` (`v1`, commit `6afd433f`, integrated as `2a86af91`)
- Production dependencies cherry-picked after the freeze:
  - `f5f4d4d7` — require current native evidence for approved iOS bindings
    (applied locally as `098314dc`)
  - `896c1c17` — pass native evidence through the public iOS decode boundary
    (applied locally as `441404db`)
- Tested source revision: `441404db` plus the new test files in this commit.
- Executor: independent test sub-agent.
- Environment: Linux x86_64, OpenJDK 21.0.12. Machine-specific orchestration
  metadata is omitted from this project record.

## Command

```sh
./gradlew :core:security:jvmTest \
  --tests "com.ukkera.pos.security.independent.iosidentitynativev1.*" \
  --console=plain
```

Working directory: `apps/pos`.

## Result

- Gradle: `BUILD SUCCESSFUL`; 9 actionable tasks (7 executed, 2 from cache);
  one single-use Gradle daemon.
- Test class:
  `com.ukkera.pos.security.independent.iosidentitynativev1.IosInstalledIdentityNativeBoundaryV1Test`
- Exact counts: **17 tests, 0 failures, 0 errors, 0 skipped**, total test time
  `0.088s`.
- All 17 named methods executed and passed. This is not complete qualification
  of every frozen semantic; see the [independent review addendum](../../traceability/ios-identity-policy-review-20261109/README.md)
  for partial coverage of IOSID-03, 11, 13–17 and integrated commit provenance.
- Result XML:
  `apps/pos/core/security/build/test-results/jvmTest/TEST-com.ukkera.pos.security.independent.iosidentitynativev1.IosInstalledIdentityNativeBoundaryV1Test.xml`

Non-failing Kotlin compile warnings from the new JVM test file:

- `IosInstalledIdentityNativeBoundaryV1Test.kt:71` — check for instance is always
  true (the preparation return type is already fixed).
- `IosInstalledIdentityNativeBoundaryV1Test.kt:524,529` — redundant cast in the
  test result helper after the type assertion.

These warnings do not change any frozen assertion.

## iOS simulator native negative slice

New file:
`apps/pos/core/security/src/iosTest/kotlin/com/ukkera/pos/security/independent/iosidentitynativev1/IosSimulatorNativeBoundaryV1Test.kt`

Status: **NOT RUN** in this execution. The Linux host disables
`iosSimulatorArm64Test` ("simulator tests require macOS"). This file is therefore
also not locally compiled. Root handles the actual Apple runner. It is a negative
simulator-context test only: it cannot establish native code-signing and cannot
produce a positive installed-device result.

## Claim limits

- The JVM layer uses controlled synthetic observation currentness supplied through
  the real internal native-evidence seam. A pass proves policy enforcement, not
  Apple code-signing, Keychain entitlement, native marker observation, physical
  installation or device authority.
- Simulator/extension/unknown context refusals on JVM are modeled as native
  re-observation refusals; the native context classifier is not executed here.
- No production code, build configuration, credentials, live migration, financial
  operation, remote push, GitHub change or deployment was performed.
- Old frozen tests were not modified. The only non-freeze files added are the two
  new test files above.
