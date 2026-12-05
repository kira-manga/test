# Client original-Master trust handoff

Scope: [#49](https://github.com/ukkera/kmp-apps/issues/49), under #16/#3.
This record applies to the source committed with it, following `3a01f485`.
Central implementation and verification remain held.

## Implementation and source review

- The new selected-Master Android overload takes the existing native target and
  explicit original pairing-action ID, with no external trust-store input. It
  reads that target's retained SDK original/name and verified approved-Master
  evidence before fencing native work. Actual exact-target close precedes the
  official replacement Client factory.
- Common code joins the complete target SDK wire identity, original acquisition
  and preparation, action, scope/device/key, canonical branch AppId and distinct
  Master identity. The actual reconstructed factory must retain all four SDK
  identity fields and the exact original Client name before becoming ready.
- One internally retained store projects the qualified original Master's singleton
  for `SelectedHosts` and `SelectedHostPreference`. Preference is not authority.
  Wrong AppId, unsupported purpose or changed-set assertions refuse; replacements
  cannot add/remove pins or change authoritative admission state.
- Store access uses the same current owner, exact readback/store/factory, confirmed
  source close and retained application lifetime. Retirement/uncertainty refuses;
  missing evidence does not trigger repair, re-import, signing or a fresh identity.
  The legacy identity-only route remains compatible and makes no selection claim.
- Common and Android source review accepted the bounded increment. Review checked
  exact joins, close/publication/cancellation ordering, singleton/lifetime gates and
  legacy compatibility. Published official rc11 source confirms `SelectedHosts`
  loads before Kit construction and preference grants no authorization. No raw
  SDK role, networking, admission, employee session or business grant was added.

## Automated verification

Affected common metadata, JVM and Android module compilation completed
**BUILD SUCCESSFUL**:

```sh
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileKotlinJvm \
  :adapters:local-rpc:compileAndroidMain --console=plain
```

Focused JVM verification completed **BUILD SUCCESSFUL: 35 methods passed, zero
failures/errors/skips** (five new controlled methods and thirty regressions). The
coordinated selector was:

```sh
./gradlew :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.factorylifecycle.*' --console=plain
```

| Suite | Passing methods |
| --- | ---: |
| `LocalRpcSelectedMasterClientFailureSupportingTest` | 5 |
| `LocalRpcOriginalClientHandoffSupportingTest` | 5 |
| `LocalRpcOriginalHostHandoffSupportingTest` | 9 |
| `LocalRpcFactoryLifecycleSupportingTest` | 10 |
| `LocalRpcFactoryReadbackSupportingTest` | 6 |

The independently frozen [CMST-v1 cases](../../designs/client-selected-master-trust/README.md)
were preserved during harness wiring. The new five methods support CMST-03/04:
failed selected read with held confirmed/failed close, two attached waiters with
one cancellation, explicit retained close and retained-parent cancellation.
Harness review accepted the barrier schedules and limited observations.

These sources only wait or refuse. They manufacture no successful readback or
approved-Master capability. Assertions observe the controlled source, supplied
platform-entry counter, original/approved-Master flows and holder callback; they
are not global no-effect, native cleanup, trust success or reconstruction proof.
Unconfirmed fixtures remain retained rather than forced into successful cleanup.

## Still required

CMST-01/02 and whole CMST/native/installed cases remain **NOT RUN**. Genuine target
custody, both signatures, immutable durable evidence, actual native close and
successful selected-store/factory correspondence require legitimate producers.
The successful-return publication fence is not exercised by the refusing source.

Application Host/Client attachment, configured operational LAN and protected
same-Master ingress/disclosure remain implementation work in #49/#50. Genuine
current-schema native/persistence/admitted-RPC/restart automation remains #56 →
[#59](https://github.com/ukkera/kmp-apps/issues/59), not deferred manual acceptance.

Installed Android API24/API31+, Desktop and Apple variants remain pending in
[#63](https://github.com/ukkera/kmp-apps/issues/63); owner acceptance remains
[#61](https://github.com/ukkera/kmp-apps/issues/61). No APK refresh, installed result,
Issue closure or production-readiness claim. Official P2pKit 0.8.0-rc11 is unchanged.

## References

- [Behavior contract](../../contracts/client-selected-master-trust-v1.md).
- [Shared original owner](../../../../apps/pos/adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/LocalRpcOriginalClientOwner.kt)
  and [selected store/readback](../../../../apps/pos/adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/LocalRpcSelectedMasterTrustStore.kt).
- [Android adapter](../../../../apps/pos/adapters/local-rpc/src/androidMain/kotlin/com/ukkera/pos/rpc/AndroidOriginalRpcClientOwner.kt)
  and [supporting harness](../../../../apps/pos/adapters/local-rpc/src/jvmTest/kotlin/com/ukkera/pos/rpc/independent/factorylifecycle/LocalRpcSelectedMasterClientFailureSupportingTest.kt).
