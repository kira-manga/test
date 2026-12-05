# Original SDK-bound device admission — 2 November 2026

Scope: [#49](https://github.com/ukkera/kmp-apps/issues/49) →
[#16](https://github.com/ukkera/kmp-apps/issues/16) →
[#3](https://github.com/ukkera/kmp-apps/issues/3). Results apply to the production
and test cut committed with this record, following `3ea6380`.
[Observable contract](../../contracts/LOCAL-ORIGINAL-DEVICE-ADMISSION.md) ·
[Frozen independent cases v1.0.0](../../freezes/original-device-admission-v1/README.md).

## Implemented boundary

- The original Android cohost delegates admission and read-only outcome lookup
  to the same shared Master composition, credential service, protected store,
  endpoint and native owner. Approval DATA is not an effect permit. The genuine
  producer resolves its full retained SDK-bound V2 pairing and creates one
  original native dispatch; V1/generic ceremony output cannot enter that lane.
- The shared protected transaction recaptures the complete sorted admission and
  account census, exact approved definition and absent target/event/throttle
  keys. It inserts exactly **N+2** protected rows: one new revision-zero admission,
  one fresh target-device throttle for every existing account, and one immutable
  `DEVICE_ADMITTED` event. Accounts, credentials, policies, existing penalties,
  sessions, stock and financial records are not replaced by this operation.
- Native dispatch and prepared-consumption intent are durably retained. Only
  the actual final native sample, driver release, drained outer children and
  exact anchor settlement classify completion or known no-effect. Missing or
  uncertain settlement remains retained; row existence is not success.
- Restart validation joins every selected consumed original to ordinary EVENTS,
  exact preparation parent/child/intent, complete chronological account/admission
  BEFORE, all N+2 INSERTs and every native-opened LINEAGE AFTER. Complete current
  census/tips and actual close/reobservation/Room admission must also agree.
- Admission owns its inserted row/event/mutation counts once. Earlier employees
  receive new-device bucket seeds for closure only; later genuine enrollment
  owns its own then-current-device buckets. Successive distinct admissions are
  supported without a singleton-census restriction or penalty reset.
- Additive admission retention embeds unchanged approved pairing records using
  inert retained-record framing. It joins the full genuine pairing ledger,
  including unsigned-retirement predecessors; the existing ledger bytes and
  predecessor grammar remain unchanged.

Shared transaction, evidence, history and recovery rules are in `commonMain`.
Android owns native keys/retention, clock/driver/lifecycle settlement and source
delivery. Official P2pKit remains **0.8.0-rc10**, with no POS-maintained SDK fork.

## Review and automated verification

Common evidence/codec and shared history source reviews accepted the corrected
retained-record framing, canonical admission/audit byte comparisons, null audit
account revision and single-owner accounting. The Room/service integration source
review found no blocking defect in the supported original-cohost lane. These are
source conclusions, not executed admission or recovery results.

Affected compilation passed on the reviewed production cut:

```sh
cd apps/pos
./gradlew :core:security:compileCommonMainKotlinMetadata \
  :core:database:compileKotlinJvm :core:security:compileAndroidMain \
  :core:database:compileAndroidMain --console=plain
```

Android application compilation also passed:

```sh
./gradlew :apps:android:compileLocalTestingKotlin --console=plain
```

The corrected frozen-test wiring was separately reviewed before the result was
accepted. One focused JVM run passed **127 methods**, with **zero failures,
errors or skips**:

| Test class | Methods | Verified scope |
|---|---:|---|
| `LocalDeviceAdmissionEvidenceFrozenTest` | 8 | Supplied census/effect shape, canonical codec and buffer isolation; 20 malformed representations rejected at construction and decode. |
| `NativeSdkAssociationV1DataSlicesTest` | 19 | Existing immutable SDK-association DATA regressions. |
| `NativeSdkAssociationV1CodecBufferSlicesTest` | 7 | Existing association codec/buffer regressions. |
| `ProtectedLocalStorageTest` | 29 | Existing protected storage contract regressions. |
| `SecurityScalarWireTest` | 3 | Existing scalar wire compatibility. |
| `CurrentIdentityTest` | 5 | Existing identity separation regressions. |
| `ProtectedLocalSecurityCodecTest` | 56 | Existing protected record binding and codec regressions. |

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.originaldeviceadmissionv1.LocalDeviceAdmissionEvidenceFrozenTest' \
  --tests 'com.ukkera.pos.security.independent.sdkassociationv1.NativeSdkAssociationV1DataSlicesTest' \
  --tests 'com.ukkera.pos.security.independent.sdkassociationv1.NativeSdkAssociationV1CodecBufferSlicesTest' \
  --tests 'com.ukkera.pos.security.ProtectedLocalStorageTest' \
  --tests 'com.ukkera.pos.security.SecurityScalarWireTest' \
  --tests 'com.ukkera.pos.security.CurrentIdentityTest' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.ProtectedLocalSecurityCodecTest' --console=plain
```

These are bounded representation/contract regressions, not admission production
integration. Correlated omissions from both supplied census and supplied images
cannot be detected by these DATA tests. Common metadata is not Apple framework
or runtime verification. Compilation does not establish native custody, SQLite
commit, settlement or restart. No RPC test was rerun for this increment.

## Remaining development and verification

The **30 whole frozen ODA cases remain NOT RUN**. Bounded DATA/evidence checks
cannot establish actual native/Kit possession, fresh Master authority, durable
SQLite effects, old-penalty preservation, final settlement, race/interruption
behavior or restart. Required genuine non-device integration remains with
[#59](https://github.com/ukkera/kmp-apps/issues/59), including its original native
fixture/platform prerequisite [#56](https://github.com/ukkera/kmp-apps/issues/56).

The supported census is genuine C1 plus all actually settled or fully scanned
consumed originals. Authentication on newly admitted devices and revised/revoked
other-device history still need their corresponding source/reducer integration;
missing history remains unavailable. The service entry still needs its shared
application/UI admission workflow; no app-gateway/UI consumption callsite exists
at this checkpoint. Same-Master remote attachment, scoped
host/client/lifecycle and real private RPC are not completed by this increment
([#49](https://github.com/ukkera/kmp-apps/issues/49)/
[#50](https://github.com/ukkera/kmp-apps/issues/50)).

API24/API31+, Apple and Desktop installed variants belong in
[#63](https://github.com/ukkera/kmp-apps/issues/63); owner acceptance is
[#61](https://github.com/ukkera/kmp-apps/issues/61). No APK assembly, emulator
attempt, device run, Issue closure or owner-ready claim is made. Central
implementation and verification remain held.
