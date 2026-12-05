# Original Master RPC peer association — 3 November 2026

Scope: #49/#50, #16/#48, F13 and Master-authoritative access. Parent tracking: #3.
Base revision: `62b439089323f197d280f1b32a54c0b6d4cec20b`; this record belongs to
its containing implementation commit. Official P2pKit remains `0.8.0-rc11`.

## Integrated source

- [shared trust reader](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/LocalMasterRpcTrust.kt): original consumed native
  admission plus its separately associated SDK identity; exact canonical branch
  AppId/PeerId/fingerprint selection uses the existing complete admission census,
  protected original events/receipts and actual native/storage settlement.
- [Android service adapter](../../../../apps/pos/core/database/src/androidMain/kotlin/com/ukkera/pos/database/AndroidSelfOwnedMasterService.kt): same original
  service slot and retained worker for association reads. Abandoned callers do
  not abandon native work; original ownership is checked before publication.
- [shared identity binding](../../../../apps/pos/adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/LocalRpcIdentityBinding.kt): internal-only
  original-association binding preserves native descriptors, separately checks
  SDK identity and recaptures the same native peer/association objects on the
  exact SDK physical lifetime. Public compatibility fingerprint checks remain.

The association has no public constructor. Its currentness observes the original
native owner/receipt only, not current device grants, employee permissions or
physical connection provenance. Every protected operation still needs current
Master authorization. No library fork, schema/wire change or security fallback.

## Review and automated verification

Source and frozen-harness reviews accepted the scoped increment. A nullable
source-completion cancellation check was corrected before the final run:
cancellation is checked before a late null result can return as an ordinary refusal.
No earlier failed behavioral execution is claimed.

```sh
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileKotlinJvm \
  :adapters:local-rpc:compileAndroidMain \
  :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.identityv1.*' \
  --tests 'com.ukkera.pos.rpc.independent.physicalsession.*' \
  --tests 'com.ukkera.pos.rpc.independent.factorylifecycle.*' --console=plain
```

Result: **PASS**. Affected common metadata, JVM and Android production compilation
and **75 focused JVM methods passed**, zero failures/errors/skips, on the final source.
No APK, Apple-platform compilation or installed-device execution ran.

| Scope | Passing methods | Evidence boundary |
| --- | ---: | --- |
| New original-association supporting suite | 4 | Source absence, ordinary error/in-memory redaction, pending-source late-null/error cancellation and source cancellation |
| Existing identity compatibility | 19 | Controlled original principal/peer/credential behavior |
| Existing physical-session compatibility | 17 | Controlled SDK capability/context/currentness/retirement behavior |
| Existing factory and Host/Client handoff | 35 | Existing controlled/SDK fixture scope, not native qualification |

[New supporting suite](../../../../apps/pos/adapters/local-rpc/src/jvmTest/kotlin/com/ukkera/pos/rpc/independent/physicalsession/LocalRpcAssociatedPhysicalPeerFailureSupportingTest.kt)
uses the [frozen MRPA-v1 expectations](../../designs/master-rpc-peer-association/README.md).
Its four methods cover **partial MRPA-S01–S03 assertions only**, not whole cases.
They construct no qualified native association and observe no native effects,
private retained-copy release, tuple/history refusal matrix or serialization.
The existing compatibility runs use their earlier frozen fixtures; they are not
new whole MRPA-S04/S05 passes. **Whole MRPA-S01–S05 and G01–G04 remain NOT RUN.**

## Remaining production and verification scope

Actual private retained-Host callback provenance, remote peer registry, configured
LAN/application attachment, scoped employee authentication, protected ingress/
disclosure and revocation/commit integration remain unfinished. The original
production peer source still supplies only the cohost; this internal binding seam
is not yet installed on a production Host.

Successful native association/current-schema persistence, genuine SDK callback/
LAN and restart remain unverified. #56 → #59 tracks required non-device integration;
#63 tracks deferred installed platform tests; #61 tracks owner acceptance. No
whole-case PASS, implementation Issue closure, APK refresh or owner-ready claim.
Central implementation and verification remain held.
