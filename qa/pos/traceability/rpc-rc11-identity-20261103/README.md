# Official rc11 and shared native identity comparison

Scope: [#48](https://github.com/ukkera/kmp-apps/issues/48), #49 and #16.
This checkpoint is not complete remote RPC, native setup or product acceptance.

## Implementation and review

- POS selects matching official P2pKit Core/LAN/RPC **0.8.0-rc11**. Maven Central
  metadata, POM and module responses for all three coordinates returned HTTP200
  on 3 November 2026 at 17:47–17:48 UTC. The
  [official tag](https://github.com/p2pKit/P2pKit/tree/v0.8.0-rc11) includes the
  [#540 fix](https://github.com/p2pKit/P2pKit/issues/540); earlier rc11 HTTP404
  observations remain historical. No POS-maintained SDK fork is introduced.
- Original transport-fact comparison is shared in
  [LocalDevicePairingSdkIdentityV2](../../../../apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/LocalDevicePairingSdkIdentityV2.kt).
  It compares exact AppId, PeerId, fingerprint and QR DATA, without granting
  native custody, admission or employee authority.
- The actual retained
  [Android SDK owner](../../../../apps/pos/core/security/src/androidMain/kotlin/com/ukkera/pos/security/AndroidDevicePairingSdkOwnerV2.kt)
  calls the shared comparison. Missing native facts refuse; exact device name,
  canonical/AppId-bound QR, actual Idle/empty-session guards, watchdog ownership,
  awaited stop and unknown-close retention remain. V1/V2 serialized bytes,
  policies and deadlines are unchanged.
- Source review accepted these changes with no actionable finding. No configured
  RpcClient wrapper or new network/security default was integrated.

## Executed verification

**Five new RFIR-DATA-01 methods passed**, zero failures/errors/skips. The
reviewed wiring calls the actual shared helper on decoded synthetic descriptor
DATA: an exact clone matches, each isolated AppId/PeerId/fingerprint/QR change
fails, and original fields, encoded bytes and digest remain unchanged. Frozen
v1 expectations were preserved. This passes the bounded DATA comparison, not
factory ownership, admission or a native workflow.

```sh
cd apps/pos
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.rpcfactoryidentity.RpcFactoryIdentityDataSlicesTest'
```

**67 selected JVM regressions passed**, zero failures/errors/skips:
26 native-association DATA/codec methods, five current-identity methods and
36 RPC identity/physical-session methods. Affected common metadata, JVM and
Android production compilation passed. These are bounded compatibility,
controlled identity/closure and synthetic descriptor checks, not native
admission or complete Master/LAN workflow verification.

```sh
cd apps/pos
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.sdkassociationv1.*' \
  --tests 'com.ukkera.pos.security.CurrentIdentityTest' \
  :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.identityv1.*' \
  --tests 'com.ukkera.pos.rpc.independent.physicalsession.*' \
  :core:security:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileAndroidMain --console=plain
```

Android `compileLocalTestingKotlin` and Desktop `compileKotlin` also passed with
the rc11 selection. The first combined attempt finished the five DATA tests but
terminated during application compilation; it was not a successful application
build. A targeted compilation-only retry passed. Passing tests were not rerun.
These are Kotlin compilation results, not APK packaging, installation, Apple
framework compilation or runtime acceptance.

```sh
./gradlew :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --console=plain
```

The verified production increment is over `e7ee73f85f56802d1d196db993411bd64d8dcf47`.
Common metadata is not an Apple binary/framework or native runtime result.

## Remaining implementation and verification

Official factory `RpcHost.localIdentity` / `RpcClient.localIdentity` is an
immutable snapshot of actual owned SDK facts; it is not live connection or
native-admission proof. [Pinned public contract](https://github.com/p2pKit/P2pKit/blob/f4685604b726c0896711d437383accded235cba2/docs/rpc/local-identity.md).

Actual configured factory-owned RPC still requires approved `OrganizationLan`,
a genuine integrity-protected durable local `RpcTrustStore`, and a retained
native owner scope. Current AppId/name-only pairing acquisition does not supply
those inputs. Its direct Kit remains intact; a new factory owner must separately
match the original native association and separately retained exact name before
network use. No invented subnet, accepting trust store, temporary owner scope,
reflection or borrowed-Kit workaround was added.

Other [frozen RFIR-v1 cases](../../designs/rpc-factory-identity-readback/cases.md)
separate DATA correspondence from genuine factory/native behavior. Genuine
factory/native readback, no-network/close/reconstruction and platform cases
remain **NOT RUN**: no qualified protected platform/durable-trust fixture was
available. #49/#50/#59 still require same-Master attachment, protected ingress,
current Master authorization, native history, SQLite, admitted RPC and restart
integration. No implementation Issue closes solely on this increment.

The latest saved Android run passed founding authenticated retention, then
crashed during original-allocation installer authentication. Its exact exclusion
trigger and durable outcome remain unconfirmed; this comparison/version change
is not a crash repair. No emulator run, APK refresh or installed pass was made.
Devices remain #63, owner acceptance #61. Central implementation and verification
remain held.
