# Selective original SDK-session invalidation — 4 November 2026

Implementation: #49/#50 under #16/#48; security #14; required production
integration #59. This record applies to the implementation in its containing
commit, following [389d8b88](https://github.com/ukkera/kmp-apps/commit/389d8b88f9aab3b69504a1a575059ec94e841039).
The [preceding results](../master-rpc-lan-session-fence-20261104/README.md) remain
historical evidence, including the then-known blanket-revocation defect.

## Implemented and reviewed

- The shared census retains each exact official SDK session with immutable
  original binding metadata. A retained object cannot adopt changed identities.
- Identity-preserving policy, throttle, audit and immutable issuance writes leave
  unchanged current-self SDK sessions active. This corrects blanket revocation at
  source; it does not grant permission to cash, reports, exports or business RPC.
- Account effects select revoked/missing/changed individual sessions, disabled or
  terminal accounts, and changed/missing credentials. Unchanged active siblings
  survive aggregate counter advancement. Admission effects select the exact
  affected device when its admission is withdrawn or its revision changes.
- Every protected write advances the publication epoch and awaits selected SDK
  revocation before provider/SQL mutation. A later paired account write cannot be
  skipped after an identity-preserving policy write. Both branch insertion paths
  and Host shutdown retain complete-census invalidation.
- Cancellation, failed writes and rollback do not restore old epochs or revoked
  objects. Uncertain revocation retains exact entries, denies new retention and
  cannot be hidden by a later identity-preserving selection. Existing physical
  business-instruction denial is unchanged.

Source review found no remaining concrete must-fix in this bounded increment.
It covered all 17 sealing sites, both branch inserts, original binding metadata,
paired policy/account effects and existing cancellation/cleanup boundaries.
No wire/schema changes, alternative permission engine or SDK fork were introduced.

Primary files, relative to `apps/pos`:

- `core/database/src/commonMain/kotlin/com/ukkera/pos/database/LocalMasterRpcSessionFence.kt`
- `core/database/src/commonMain/kotlin/com/ukkera/pos/database/LocalMasterRpcPeerRegistry.kt`
- `core/database/src/commonMain/kotlin/com/ukkera/pos/database/RoomLocalSecurityStore.kt`
- `adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/LocalRpcIdentityBinding.kt`
- `adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/LocalRpcMasterSessionIngress.kt`

## Actual automated results

Affected common/JVM/Android production compilation **passed**. One focused JVM
run then **passed 101 methods, zero failures/errors/skips**:

| Suite group | Passed methods | Scope |
|---|---:|---|
| `LocalMasterRpcSelectiveSessionInvalidationSupportingTest` | 6 | None continuity, seven metadata-mismatch inputs, exact account/session and device selection, unaffected sibling retention, later invalidation rejecting a held stale-epoch candidate. |
| `LocalMasterRpcSessionRevocationSupportingTest` | 7 | Existing exact-object/origin, stale-epoch, denial, repeated revocation and caller-cancellation helper regressions, rerun with matching inert metadata. |
| Existing local-RPC selected suites | 88 | Identity, physical-session, factory/original-role, remote DTO and LAN-attachment supporting regressions. |

The seven earlier test bodies and all 55 assertion lines were preserved; added
metadata arguments and canonical inert UUID encodings adapt the harness to the
strict retention API. Frozen [MRSR v1](../../designs/master-rpc-session-revocation/cases-v1.md)
expectations were not changed. Test sources are in
`core/database/src/jvmTest/kotlin/com/ukkera/pos/database/independent/rpcsessionrevocation/`.

Commands from `apps/pos`, with JDK21 and the configured Android SDK:

```sh
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.LocalMasterRpcSessionRevocationSupportingTest' \
  --tests 'com.ukkera.pos.database.LocalMasterRpcSelectiveSessionInvalidationSupportingTest' \
  :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.identityv1.*' \
  --tests 'com.ukkera.pos.rpc.independent.physicalsession.*' \
  --tests 'com.ukkera.pos.rpc.independent.factorylifecycle.*' \
  --tests 'com.ukkera.pos.rpc.independent.remotepeers.*' \
  --tests 'com.ukkera.pos.rpc.independent.lanattachment.*'
```

## Still incomplete or unverified

The new tests exercise the actual selector/fence and official
`RpcApplicationSession` objects with inert typed metadata/account/admission DTOs.
They do not authenticate native principals, activate policies, perform paired
Room transactions, observe authoritative mutation/output markers or connect LAN
peers. Source review is not runtime evidence for those boundaries.

All eight whole MRSR groups, 24 whole MRHA cases and seven platform/LAN
qualifications remain **NOT RUN**. Permission-sensitive business commit/disclosure
fencing, actual application LAN attachment, remote sign-in/refresh and protected
business/resource RPC remain development work. Genuine current-schema/native
persistence, authority/race and restart integration remains #56 → #59; Apple #57
and Android founding #55 remain separate unfinished scope. Device #63 and owner
acceptance #61 remain pending. No refreshed APK, whole-workflow completion,
Issue closure, F13 qualification or production-readiness claim. Central work stays held.
