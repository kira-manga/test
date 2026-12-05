# Remote Master RPC peers and current-session ingress — 3 November 2026

Scope: #49/#50, #16/#48 and F13. Parent: #3. Base revision:
`9286d3e98595c77105baab4b2a55710c435ed73c`; this record belongs to its
containing implementation commit. Official P2pKit remains `0.8.0-rc11`.

## Integrated source

- The shared original-Master peer registry now supplies exact remote physical
  entries alongside the existing cohost to the actual Master principal verifier.
  Native P-256 admission descriptors remain separate from SDK X25519 identity.
  Registration comes from the actual retained native service, after original
  yield settlement; only the private reconstructed Host callback uses it.
- The private Host configuration registers `pos.session.current/1`. Each request
  supplies its access credential afresh; a matching device or cached binding
  cannot replace verification of that credential. The response contains only
  the original scope, actor, device, session, generation and admission revision,
  not secrets, grants or business-operation authority.
- Closing denies ingress synchronously, including late acquisition and actual
  retained-application cancellation. Cleanup explicitly drains application
  callbacks; SDK Host close alone does not join them. Failed cleanup retains its
  exact handles, and native custody cannot release before exact physical close.
  A failed service close can cancel a not-yet-entered cleanup Job; open physical
  ownership remains unresolved and retained, with no successful-close or retry claim.
- SDK session lifetime is capped by the actual current Master access/work
  deadline and native monotonic continuity. Expired/disconnected bindings release
  their owned credentials. Explicit binding retirement still closes its exact
  SDK physical lifetime. Authentication and handler credential DTOs are cleared.

No transport activation or application attachment is introduced. Remote sign-in,
business/resource RPC, resource permission checks and atomic Master mutation /
outbound commitment fencing remain unfinished. Fresh identity observations are
not that atomic fence. Existing committed business outcomes and unresolved
physical evidence are unchanged; no schema migration or local library fork.

## Review and verification

Separate source review accepted the bounded implementation after correcting
close-admission races, exact parent-lifetime checks, credential ownership and
callback-drain/failed-cleanup retention. The frozen harness wiring was reviewed
without changing its expectations.

```sh
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileKotlinJvm \
  :adapters:local-rpc:compileAndroidMain \
  :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.identityv1.*' \
  --tests 'com.ukkera.pos.rpc.independent.physicalsession.*' \
  --tests 'com.ukkera.pos.rpc.independent.factorylifecycle.*' \
  --tests 'com.ukkera.pos.rpc.independent.remotepeers.*' --console=plain
```

**PASS:** affected common metadata, JVM and Android production compilation;
**80 JVM methods, zero failures/errors/skips**, on the final source. The final
run followed the close/parent-lifetime corrections and source freeze. No APK,
installed runtime, Apple compilation or genuine native RPC integration ran.

| Suite group | Passing methods | Actual scope |
| --- | ---: | --- |
| New current-identity supporting suite | 5 | DTO field surface, missing-field codec refusal, in-memory redaction and owned DTO-byte destruction |
| Existing original-association supporting suite | 4 | Source absence/error and cancellation only |
| Existing original-identity compatibility | 19 | Controlled principal/credential/peer behavior |
| Existing physical compatibility | 17 | Controlled physical capability, recheck and retirement behavior |
| Existing factory/Host/Client handoffs | 35 | Earlier controlled/SDK fixture scope, not native qualification |

The [new supporting suite](../../../../apps/pos/adapters/local-rpc/src/jvmTest/kotlin/com/ukkera/pos/rpc/independent/remotepeers/LocalRpcCurrentIdentitySupportingTest.kt)
executes only these partial frozen-v2 assertions:

| Method | Supporting assertion |
| --- | --- |
| `rpr024RequestRenderingOmitsFrozenSensitiveSentinels` | RPR-024: eight unusable sentinels absent from request rendering |
| `rpr026RequestCodecKeepsAccessOnlyAndOwnedDtoDestructionClearsBytes` | RPR-026/028: access-only codec preserves supplied DATA; request and separately decoded DTO arrays clear |
| `rpr026MissingAccessCannotBeReplacedByCallerIdentityAssertions` | RPR-026: two missing-access codec variants refuse; caller identity DATA cannot supply the required field |
| `rpr027SelfResponseCodecHasExactlyEightFrozenIdentityGroups` | RPR-027: exactly eight synthetic identity groups, no additional grant/secret fields |
| `rpr024SelfResponseRenderingOmitsFrozenSensitiveSentinels` | RPR-024: eight unusable sentinels absent from response rendering |

The numeric generation is synthetic codec DATA, not an observed native generation.
DTO destruction does not observe verifier/binding-owned copies. No accepting
registry, application-session reuse, Master revocation, Host callback, history,
stock/money effects or native cleanup is exercised by these five methods.

## Verification boundaries and remaining work

The [frozen remote-registry v2 specification](../../designs/master-rpc-remote-peer-registry/README.md)
contains 28 cases. Supporting DTO and existing regression results do not qualify
successful native association, actual Host origin, current Master authority,
protected persistence, revocation/commit races, LAN or restart. Whole RPR cases
and their genuine N/H/I/D layers remain NOT RUN.

Required production integration remains #56 → #59. Deferred device tests are
#63; owner acceptance is #61. No implementation Issue closure, refreshed APK,
installed/Apple result, owner-ready prototype or F13 acceptance is claimed.
Central implementation and verification remain held.
