# Desktop business publication parity — 14 November 2026

Task [#87](https://github.com/ukkera/kmp-apps/issues/87), under #56/#15 and #9/#3.
Application source: [`73de39f0e08398e9f84ae639a08b61f754e77955`](https://github.com/ukkera/kmp-apps/commit/73de39f0e08398e9f84ae639a08b61f754e77955)
on `implement/ukkera-pos-local`.
This closes only the bounded desktop publication implementation scope. Full
platform composition, independently frozen whole-workflow acceptance and owner
acceptance remain in their owning issues.

## Implementation and source review

The shared `LocalCompanyBusinessPublicationCore` owns prepare, named-head approval,
review, retained originals and exact recovery. Android V1 and desktop V2 provide
native storage, keys, time and authentication ports. Publication document bytes,
V1 record grammar, command identities and schema versions are unchanged.

Desktop V2 retains business publications in its owner-only native registry,
inside an issuer-signed, company-bound AEAD envelope. Every read verifies the
issuer, domain, canonical records, company root endorsement and completed
Ed25519 signature. The original four-ledger V2 profile is unchanged; the new
business ledger has separate domain/AAD/purpose and explicit refusing capability
defaults. Signing seeds remain invocation-local and clear on every outcome.
An unresolved SIGNING_INTENT never regenerates or re-signs content.

Serial publication joins the actual retained grant and original target history.
The permanent company marker precedes its companion ledger write; authenticated
exact-next readback precedes settlement. Recovery can settle only that exact
original action/cut. Missing, older or foreign companion custody stays held.
Every company write preserves reserved completion bytes and revisions. Private
request/review/recovery uses the existing protected requester endpoint with fresh
master authorization; generic publication APIs cannot disclose serial originals.
Head approval is a separate named-head action and does not activate business data.

Review covered the shared extraction against the Android source, native V2
cryptographic/custody transitions, cross-ledger identities, completion capacity,
original-history membership, production service wiring, private disclosure and
secret clearing. No accepting verifier/history or replacement native owner was
introduced. This is an implementer source review; no separate independent source
review is claimed.

Required native integration exposed and corrected three production defects:

- Cold history compared domain insertion order with canonically retained writes
  and claims. It now applies the exact writer/codec key ordering, preserving
  count, before-revision, generation, schema, payload, claim and job checks.
- Private serial operations repeated complete original-history observations just
  to derive immutable issuer/P2 coordinates. Their existing serialized native
  bridge now supplies its authenticated cut only within that synchronous stage,
  and reobserves the complete cut before private delivery. Fresh custody, head,
  key and access checks remain. The original deadline/watchdog is unchanged.
- A refused nullable security result accidentally selected a fallback and executed
  the callback again inside a writer it already held. Security lanes and both
  native writer helpers now choose by actual owner presence before execution;
  null stays the original settled result. Revoked access remains refused.

Native fixture corrections use actual monotonic elapsed time and private file
ancestry accepted by the real physical adapter. Confirmed retirement is asserted;
unknown ownership is never reset or concealed. The purchasing-policy fixture
waits the persisted first-failure cooldown before retrying a correct credential.
Production failure diagnostics expose bounded static source locations/enum reasons
only. No exception messages, paths, arguments or protected content are logged.

## Verification

On the application source above, the final ordinary Gradle batch finished
**BUILD SUCCESSFUL** (11m 39s), with no test failures or errors. Task selection,
from `apps/pos` with JDK 21:

```sh
./gradlew :core:security:jvmTest :adapters:app-gateway:jvmTest :apps:desktop:compileKotlin \
  :core:database:jvmTest :adapters:catalog-store:jvmTest \
  :core:security:testAndroidHostTest :core:security:compileAndroidMain \
  :adapters:app-gateway:compileAndroidMain :apps:android:compileLocalTestingKotlin \
  --continue --no-daemon --max-workers=1
```

| Check | Methods | Passed | Skipped | Final batch result |
|---|---:|---:|---:|---|
| Security JVM | 568 | 544 | 24 | Up to date; reused the earlier successful execution of unchanged security sources |
| App gateway JVM | 1,339 | 1,339 | 0 | Executed; passed |
| Database JVM | 1,116 | 1,094 | 22 | Executed; passed |
| Catalog store JVM | 401 | 401 | 0 | Executed; passed |
| Android security host | 363 | 363 | 0 | Up to date; reused the earlier successful execution of unchanged security sources |
| Desktop compilation | — | — | — | Executed; passed |
| Android security compilation | — | — | — | Up to date |
| Android gateway and local-testing application compilation | — | — | — | Executed; passed |

The five new custody methods passed in the security execution. Both new genuine
native integration methods passed in a focused rerun and again in the full database
run. The focused command was:

```sh
./gradlew :core:database:jvmTest \
  --tests com.ukkera.pos.database.DesktopBusinessPublicationIntegrationTest \
  --continue --no-daemon --max-workers=1
```

The 24 security skips are nine macOS Keychain, ten Windows DPAPI and five Windows
original AES-GCM native methods. They were not executed and are not passes.
The 22 database skips are seven preserved deposit store methods (#82) and 15 TCP
methods requiring an explicit disposable Linux namespace executor (seven
`RoomAuthenticationTcpFrozenSlicesTest`, eight `Dra09TcpNamespaceSupportingTest`).
Those TCP methods were not executed in this run; #88's earlier failure remains
open and is neither resolved nor reproduced here. No skipped method counts toward
#87's five custody and two production integration passes.

The supporting native custody and production integration checks are
**Self-authored, NOT independent**. Their fixed requirement expectations cover
all six nonserial kinds, wrong-head/foreign-owner refusal, tampered/domain/company
custody, unresolved signing intent, mandatory marker interruption/exact recovery
and capacity; real native install/ACK/authentication/catalog activation/cold scan;
and protected serial approval/private recovery/revocation/missing companion.
The production fixture uses actual provisioner, original native owner, owned Room/
SQLite, authentication and publication services with isolated Linux POSIX files
and explicit software-key/OS doubles. This is genuine non-device production
integration, not Windows/macOS native custody execution or admitted-network RPC.

Existing independent designs remain unchanged:

- [`local-serial-private-request-v2`](../../../qa/pos/designs/local-serial-private-request/v2/README.md).
- [`local-serial-registration-v1`](../../../qa/pos/designs/local-serial-registration/FREEZE.json).
- [`catalog-original-publication-membership-v1`](../../../qa/pos/freezes/catalog-original-publication-membership-v1/FREEZE.json).
- The original four-kind `CompanyLedgerWireV2FrozenTest` profile.

The unchanged component regressions passed: `CompanyLedgerWireV2FrozenTest`
5 methods; `NativeSerialPrivateRequestRepresentationSlicesTest` 7;
`LocalSerialRegistrationContentSlicesTest` 11;
`LocalSerialRegistrationReservationSlicesTest` 13;
`LocalSerialCustodyRepresentationSlicesTest` 11; and
`CatalogOriginalPublicationMembershipPortableSlicesTest` 11. Each had zero
failures, errors and skips.

These are bounded representation/component regressions. They do not execute the
whole frozen serial/private-request or catalog-membership case campaigns. No
new independent design or independent whole-case pass is claimed.

## Preserved failures and remaining scope

Earlier executions are failures, not replaced passes: an attempted fifth member
of the frozen four-kind ledger enum was rejected and replaced with an additive
separate descriptor; canonical cold-history ordering failed before correction;
serial work hit the unchanged watchdog before the repeated-history correction;
revoked-bearer refusal exposed a nested-writer deadlock before owner selection was
separated from nullable results; cohost cleanup was unconfirmed before the fixture
used private ancestry; the first real-clock gateway run hit the correctly retained head cooldown before the
fixture waited it. Final results above identify the actual reruns.

Desktop publication is now available to #82/#59. **#82 remains open:** its seven
preserved deposit store-flow methods still need genuine signed publication
binding, execution and review; their skips are not passes. CAT-10, admitted-RPC,
deposit restart and #83 gateway/UI are not completed by #87. #56/#59 and broader
Features/Epics remain open. Combined application regression remains #89.
Windows/macOS/device/peripheral execution remains #90/#63; owner acceptance #61.
Central implementation and verification remain held.
