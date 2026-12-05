# Retained original Master-to-RPC Host handoff

Scope: [#49](https://github.com/ukkera/kmp-apps/issues/49), with #48/#16;
3 November 2026, on top of `49ed59fb752bf2d2ed21c11d81debe3bee49884d`.
The commit containing this record identifies the integrated source.

## Production changes

- Common code retains one original-yield/factory acquisition and one actual-close
  operation. Temporary waiter cancellation cannot replace or cancel admitted work;
  current registration/lifetime/phase checks fence publication.
- The Android adapter registers its exact resource with the original Master service
  before common construction. Teardown awaits the constructor outcome and common
  owner, rather than interpreting an empty in-flight holder as successful cleanup.
- Native yield requires source-fixed existing-only acquisition, no prior initial or
  partial Kit construction, current authenticated settled/acknowledged record6,
  exact allocation/native participants and canonical branch AppId. It never
  captures, repairs, substitutes or closes the authoritative native Master.
- Host yield/trust callbacks drain their exact retained service task before returning
  or unwinding cancellation. Host resource close precedes native/Room teardown and
  runs outside the installation slot and native/Room loan. Unknown cleanup retains
  ownership and cannot report successful teardown.

Source review accepted the finalized common/Android/native retention, publication
and close ordering. The supporting harness was separately reviewed after a cleanup-only correction.
The correction conservatively retains unknown acquisition/close paths; the finding
was source-reviewed, not a reproduced test hang. Frozen assertions were unchanged.

## Automated verification

Affected compilation completed **BUILD SUCCESSFUL**:

```sh
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain \
  --console=plain
```

This includes the changed native security/database dependencies. It is module
compilation, not an APK, platform run or behavioral pass. Focused execution also completed **BUILD SUCCESSFUL**, exit 0:

```sh
./gradlew :adapters:local-rpc:jvmTest \
  --tests '*LocalRpcOriginalHostHandoffSupportingTest*' --console=plain
```

JUnit reports **9 tests, 0 failures, 0 errors, 0 skipped**. The new methods cover:

| Supporting behavior | Methods passed |
| --- | ---: |
| Missing and uncertain original read refuse without Host construction/replacement | 2 |
| Noncurrent registration before read and registration loss during a held read | 2 |
| Concurrent/later waiters share one read/refusal | 1 |
| One or sole waiter cancellation preserves admitted work | 2 |
| Close/cancelled-close and application cancellation drain the same held read | 2 |

These exercise the real common owner with explicitly refusing/suspended sources.
No original, returned Host, native grant or positive factory result is fabricated.
MHH-02-P1/P2, MHH-04-P1, MHH-05-P1/P2 and MHH-06-P1 have bounded supporting
coverage; registration/lifetime checks are separate contract fragments. No whole
MHH case passes from these results. Existing factory/Client results were not rerun
and are not counted as new verification. Compilation used the existing official
P2pKit 0.8.0-rc11 dependencies; no dependency/build configuration changed.

## Explicitly incomplete or unverified

The [frozen handoff v1.0.0](../../designs/master-rpc-host-handoff/README.md)
whole cases MHH-01–07 remain **NOT RUN**. The current native service APIs and
adapter are not yet attached by the application setup/reopen workflow. Genuine
positive original yield/reconstruction, actual factory close, native service-slot/
loan behavior, persistence and restart remain unverified. Required non-device
production integration remains in #59; no unit result can substitute for it.

Current target retention contains the unsigned challenge and the target's own
response/SDK original, not authenticated Master SDK evidence. Root-approved pairing
commits a preparation-record digest, but no current target API opens that binding
or returns a qualified Master pin. Required target-native authenticated binding/
retention/readback and Client SelectedHosts remain implementation work, not a
deferred runtime test.

Configured operational LAN,
application activation and protected same-Master RPC ingress/disclosure remain
unfinished in #49/#50. This handoff exposes no raw Host, network start, registration,
new device admission or employee/business authority. Native SDK original/history
compatibility and the previous checkpoint's limitations remain unchanged.

Installed Android API24/API31+, Desktop/iPhone/iPad and peripheral runs remain in
[#63](https://github.com/ukkera/kmp-apps/issues/63); owner acceptance is separate
in [#61](https://github.com/ukkera/kmp-apps/issues/61). No refreshed APK, whole native/
LAN/platform pass, Issue closure or owner-ready claim. Central implementation and
verification remain held.
