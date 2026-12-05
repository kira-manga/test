# Shared official RPC factory identity ownership

Scope: #49 / #48 / #16. Source increment over
`da6380ad4f920c84065c3734828682148af8374b`; matching official P2pKit
`0.8.0-rc11`. This is an identity-only commonMain foundation, not completed
native admission or production RPC activation.

## Later existing-original Client handoff

The source increment over `e418da6b76c7c9ea5337fa9ed739a1017171d1f7`
adds a shared one-shot original read/close/reconstruction owner and the Android
existing-target adapter. The native process slot retains the exact source before
the first read. Validated original DATA and the exact name come from
`AndroidDevicePairingTarget.recoverSdkOriginal()`; the target's actual close must
return before constructing the official Client factory. Failed or unknown
outcomes are retained without replacement or automatic retry. Slot release
follows confirmed source/factory close and owned-work drain.

Source and harness review accepted this bounded handoff. Common metadata and
JVM/Android local-RPC compilation passed. **21 focused JVM methods passed, zero
failures/errors/skips**: five new negative handoff methods and the existing six
factory-readback and ten factory-lifecycle methods.

```sh
cd apps/pos
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileAndroidMain :adapters:local-rpc:jvmTest \
  --tests '*LocalRpcOriginalClientHandoffSupportingTest*' \
  --tests '*LocalRpcFactoryReadbackSupportingTest*' \
  --tests '*LocalRpcFactoryLifecycleSupportingTest*' --console=plain
```

The five new methods cover unavailable originals, abandoned acquisition waiters,
cancelled/repeated close waiters, application cancellation during read/close,
and retained source-close failure. Their controlled sources only suspend/refuse:
they do not manufacture or return a native original. Supplier/provider counts
and unchanged protected bytes establish non-entry into the supplied Client
factory, not a global native/network/resource census. These are supporting slices
of unchanged RFLC-PROFILE-02, RFLC-ACQUIRE-03 and RFLC-CLOSE-04, **not whole-case
passes**. Positive native reconstruction and Android slot behavior remain unrun.

The unchanged seven-method original/name DATA suite also moved from `jvmTest`
to `commonTest`. Its inputs/assertions are byte-for-byte unchanged; **seven JVM
and seven Android-host methods passed**, zero failures/errors/skips. This makes
the suite available to Apple targets, not verified on Apple.

```sh
./gradlew :core:security:jvmTest \
  --tests '*RpcFactorySdkOriginalDataSupportingTest*' \
  :core:security:testAndroidHostTest \
  --tests '*RpcFactorySdkOriginalDataSupportingTest*' --console=plain
```

The handoff is not connected to application activation and supplies no Master
pin, SelectedHosts, networking or employee authority. Master original/pin,
qualified Client trust, complete retained hosting and protected operational RPC
remain development work in #49/#50/#59. Required genuine non-device integration
remains incomplete; deferred device checks stay in #63 and owner acceptance in
#61. No Issue closure, APK refresh or installed-runtime pass is claimed.

## Later original-name bridge checkpoint

The subsequent source increment over `b0ec29e43adda861a36e37a3d99e7688c5e1631d`
adds immutable common `LocalDevicePairingSdkOriginal` DATA: the existing V2
identity and its separately retained exact acquisition name. Android
`recoverSdkOriginal()` reads both through the existing original-snapshot and
signature validation. The old identity-only recovery API uses that same path.
Shared Host/Client reconstruction overloads consume this typed pair without
changing the existing four-field identity plus exact-name comparison.

Source review accepted this narrow bridge: no new signing, allocation, codec,
persisted format, acquisition, networking or authority. The name comes from the
authenticated original acquisition, not a caller label or discovery. Existing
native work/close guards remain unchanged. Separate harness review accepted the
seven new DATA methods against the unchanged RFIR-v1 name/preservation oracles.

**Verification: common metadata and JVM/Android module compilation passed;
54 selected JVM methods passed, zero failures/errors/skips**, on Linux/JDK21
with the unchanged official P2pKit `0.8.0-rc11` dependencies:

| Suite | Methods passed |
| --- | ---: |
| RpcFactorySdkOriginalDataSupportingTest | 7 |
| RpcFactoryIdentityDataSlicesTest | 5 |
| NativeSdkAssociationV1DataSlicesTest | 19 |
| NativeSdkAssociationV1CodecBufferSlicesTest | 7 |
| LocalRpcFactoryReadbackSupportingTest | 6 |
| LocalRpcFactoryLifecycleSupportingTest | 10 |

```sh
cd apps/pos
./gradlew :core:security:compileCommonMainKotlinMetadata \
  :core:security:compileAndroidMain \
  :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileAndroidMain \
  :core:security:jvmTest \
  --tests '*RpcFactorySdkOriginalDataSupportingTest*' \
  --tests '*RpcFactoryIdentityDataSlicesTest*' \
  --tests '*NativeSdkAssociationV1DataSlicesTest*' \
  --tests '*NativeSdkAssociationV1CodecBufferSlicesTest*' \
  :adapters:local-rpc:jvmTest \
  --tests '*LocalRpcFactoryReadbackSupportingTest*' \
  --tests '*LocalRpcFactoryLifecycleSupportingTest*' --console=plain
```

The seven new methods check exact EN/AR/NFC/decomposed DATA names, every
represented original field, captured bytes/digest preservation and caller-buffer
isolation. They do **not** execute Android original recovery or the typed native
reconstruction overloads with real native originals. Captured DATA bytes are not
independent golden native evidence. The 16 actual-factory regression methods
retain their earlier synthetic encrypted-store/unstarted-LAN limits.

No whole RFIR-native, RFLC or HostClients case is newly passed. Native retained
factory/store composition, the Master SDK original/pin, Client SelectedHosts,
operational LAN and protected same-Master RPC remain development work in
#49/#50/#59. Installed recovery/restart remains pending in #63; owner acceptance
is separate in #61. No APK or application-runtime result is claimed.

## Earlier factory checkpoint — b0ec29e4

## Implementation and review

- A private actual `RpcHost` or `RpcClient` is created once from the explicit
  platform, retained application lifetime, AppId, exact name, LAN and durable
  trust store. The public capability exposes identity, state and awaited close,
  not raw roles, discovery, connection, enrollment or serving.
- Acquisition outlives a canceled temporary caller. The returned role is retained
  before inspection. Native-descriptor reconstruction compares all four transport
  fields plus the separately retained original name; same-process SDK-snapshot
  reconstruction compares all five immutable fields explicitly.
- Close stops publication, drains the original acquisition, awaits exact SDK close
  and joins owned children. Unreturned construction or failed close remains
  unavailable and retained; neither cancellation nor retry creates a successor.
- Source review identified an automatic-cleanup exception escaping into the
  application watcher; the revised watcher retains uncertainty without claiming
  success. Explicit close still reports failure. Final lifecycle/public-dependency
  review accepted the corrected boundary with native-retention limits explicit.
- LAN and coroutine dependencies are exported because public parameters/state use
  their types. No SDK fork, persisted/wire-format change or new trust grant.

## Verification

Final common metadata check and JVM/Android module compilation: **PASSED**.
The final metadata task reused the compatible corrected-source compilation;
JVM and Android compilation executed. JDK21/Linux x86-64 was used, with JVM17
and Android minSdk24 module targets. No Apple framework or application APK was built.

**52 distinct JVM methods passed across compatible runs: 16 corrected supporting
methods +36 unchanged identity/physical-session regressions; zero failures, errors
or skipped tests.**

| Suite | Methods passed |
| --- | ---: |
| LocalRpcFactoryReadbackSupportingTest | 6 |
| LocalRpcFactoryLifecycleSupportingTest | 10 |
| LocalRpcIdentityCreationSlicesTest | 8 |
| LocalRpcIdentityCredentialSlicesTest | 5 |
| LocalRpcIdentityRecheckSlicesTest | 6 |
| LocalRpcPhysicalSessionFailureSlicesTest | 2 |
| LocalRpcPhysicalSessionIdentitySlicesTest | 9 |
| LocalRpcPhysicalSessionRetirementSlicesTest | 6 |

```sh
cd apps/pos
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileAndroidMain :adapters:local-rpc:jvmTest --console=plain
```

Source/harness review found that five repeated reads unnecessarily required JVM
snapshot reference equality. The unchanged frozen oracle requires exact five-field
identity/name equality, not that implementation choice. The harness now compares
all five fields while retaining provider/target/cleanup assertions. Only the two
changed suites were rerun; **16 methods passed**, zero failures/errors/skips.
The earlier 52-method run remains historical for the pre-correction harness;
its 36 unchanged regressions apply to the same production/configuration.

```sh
./gradlew :adapters:local-rpc:jvmTest \
  --tests '*LocalRpcFactoryReadbackSupportingTest*' \
  --tests '*LocalRpcFactoryLifecycleSupportingTest*' --console=plain
```

The initial metadata attempt failed on an inferred Deferred return type;
explicit `async<Unit>` corrected it. Corrected-source common/JVM/Android compilation
then passed, followed by the final configuration/test run above. No failed result
is reclassified as passing.

The new tests exercise actual official factories through the production wrapper,
with AES-GCM encrypted opaque identity files, file locking, forced atomic writes
and separate durable verified-empty trust purposes. The fixture uses an explicit
random key retained only in process and a never-started synthetic LAN; it is not
native OS custody, production LAN configuration or a POS admission store.

Supporting assertions cover exact EN/AR/NFC/decomposed readback, intact same-process
protected-store reconstruction, refusal of a separately prepared missing-state
replacement, temporary caller lifetime, cancellation during acquisition/close,
application cancellation, and retained provider failure after durable commit.
Provider counters observe fixture calls only, not a whole SDK/native resource
census. Uncertain fixtures are retained, not erased as successful cleanup.

[Harness sources](../../../../apps/pos/adapters/local-rpc/src/jvmTest/kotlin/com/ukkera/pos/rpc/independent/factorylifecycle)
reuse unchanged [identity/readback v1](../../designs/rpc-factory-identity-readback/cases.md)
and [retained lifecycle v1](../../designs/rpc-factory-retained-lifecycle/cases.md).
Independent owned-Kit observation, raw SDK getter after close, actual native
closure failures, full zero-effect observations and platform profiles are missing;
**no whole SDK/native case or any of the four whole RFLC cases is promoted to PASS.**

## Remaining development and acceptance

The HostClients production source from da6380ad is not installed by this owner;
its 26 whole frozen cases remain NOT_RUN. Client SelectedHosts/original Master
SDK pin, native retained original/name handoff, approved operational LAN,
same-Master remote attachment and current authorization/disclosure remain
unfinished in #49/#50. Missing production code is not deferred device testing.

Whole identity/native/lifecycle cases retain their own independent observations
and platform requirements. SDK-only supporting assertions cannot pass genuine
native custody, authority, private serving, SQLite/race/restart or hardware claims.
Required production non-device integration remains #59; owned native schema7
JVM composition is a missing #56 prerequisite. Legacy schema6 guards are unchanged.

Installed Android API24/API31+, Desktop and Apple lifecycle tests remain #63;
owner acceptance remains #61. No APK refresh, installed result, Feature closure,
production readiness or central implementation/verification is claimed.
