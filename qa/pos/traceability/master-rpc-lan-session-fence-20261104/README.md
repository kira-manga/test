# Original Master/Client LAN attachment and session fence

Scope: #49/#50, #16/#48; parent #3. Base revision:
`851b07581ccdc48bea94c52d0486716ae04f2419`. This record belongs to its
containing implementation commit. Official P2pKit remains `0.8.0-rc11`.

## Implementation

- One shared original-Master SDK-session census is wired to the actual protected
  store and its owned/borrowed transactions. Capture precedes principal reads;
  a changed epoch rejects late session publication. The first protected mutation
  awaits exact SDK revocation before provider/SQL writes, including both branch
  insertion paths. Failure/cancellation poisons the transaction; rollback cannot
  revive revoked sessions. Host cleanup awaits revocation before callback drain.
- An unescaped login candidate rejected during publication now revokes/releases
  only its private application session and credentials, rather than closing a
  shared current physical connection. Explicit binding/Host retirement retains
  its actual-close requirements and failed-cleanup ownership.
- The service-retained original Host has explicit `start()` and numeric
  `endpoint()` operations on its same official SDK role. The selected-original
  Client has explicit `connect(endpoint)` using only its qualified original
  Master pin. Capture/provided-store identity-only routes cannot activate.
  Shared owners retain duplicate startup/connection work, reject conflicting
  selections and drain admitted work before exact close. Android delegates to
  this shared lifecycle; no native identity, wire or schema format changes.
- Startup/connection assert the SDK pins against the same original protected
  trust projection without admitting peers or repairing stale caches. The caller
  must supply an approved `OrganizationLan`; no network or trust default is added.

## Review and automated verification

The bounded fence and unescaped-candidate correction received source review.
The earlier unchanged database fence helper passed **seven JVM methods, zero
failures/errors/skips**, using the production helper and actual official SDK
application-session objects. Those tests cover exact object/epoch/denial and
cancellation behavior, not native principals, physical links or transactions.

Attachment source review accepted the corrected bounded lifecycle: every repeated
startup/connection return observes the exact retained SDK `Running`/`Ready` state,
and delayed failure observers preserve confirmed `CLOSED`. These observations are
snapshots, not continuous network readiness or a permanent authorization grant.
No remaining concrete lock/self-wait defect was found in that source review.

Affected common/JVM/Android production compilation **passed**. Final focused
RPC automation **passed 88 JVM methods (eight new supporting +80 regressions)**,
zero failures/errors/skips, against the final reviewed source in this containing
commit. The preceding seven database-helper methods remain compatible evidence:
their helper/test/SDK inputs did not change during the later ingress and attachment
corrections. They were **not rerun**, and do not verify those later corrections.

Commands from `apps/pos`:

```sh
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain
./gradlew :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.identityv1.*' \
  --tests 'com.ukkera.pos.rpc.independent.physicalsession.*' \
  --tests 'com.ukkera.pos.rpc.independent.factorylifecycle.*' \
  --tests 'com.ukkera.pos.rpc.independent.remotepeers.*' \
  --tests 'com.ukkera.pos.rpc.independent.lanattachment.*'
```

Supporting harness review accepted the unchanged frozen assertions, denying
identity/trust sources and bounded cancellation/close schedules. The new class
returns no native original, approved Master, admission or SDK role. Its loopback
endpoint is a frozen invalid input, never a trusted/connected Host. These results
verify refusal and controlled prerequisite ownership, not successful networking.

| New supporting method prefix | Frozen contribution, not whole-case completion |
|---|---|
| `mrha004` | Both capture identity-only paths refuse serving/endpoint before acquisition. |
| `mrha003_005` | Pre-start endpoint and controlled noncurrent Host refuse before original read. |
| `mrha002` | Missing Host original refuses, publishes nothing and is not reacquired. |
| `mrha006_008` | Duplicate start callers retain one missing-original read after waiter cancellation. |
| `mrha009_011` | Close drains held missing-original start/endpoint despite close-waiter cancellation. |
| `mrha013` | Identity-only Client cannot connect before original read/trust/factory. |
| `mrha015_017_020` | Duplicate selected-Client callers retain one missing-original read and held source cleanup. |
| `mrha021` | Client close drains held connect before the same controlled source close/holder release. |

Final JUnit XML totals:

| Suite | Methods passed |
|---|---:|
| `LocalRpcAssociatedPhysicalPeerFailureSupportingTest` | 4 |
| `LocalRpcFactoryLifecycleSupportingTest` | 10 |
| `LocalRpcFactoryReadbackSupportingTest` | 6 |
| `LocalRpcOriginalClientHandoffSupportingTest` | 5 |
| `LocalRpcOriginalHostHandoffSupportingTest` | 9 |
| `LocalRpcSelectedMasterClientFailureSupportingTest` | 5 |
| `LocalRpcIdentityCreationSlicesTest` | 8 |
| `LocalRpcIdentityCredentialSlicesTest` | 5 |
| `LocalRpcIdentityRecheckSlicesTest` | 6 |
| `LocalRpcLanAttachmentSupportingTest` | 8 |
| `LocalRpcPhysicalSessionFailureSlicesTest` | 2 |
| `LocalRpcPhysicalSessionIdentitySlicesTest` | 9 |
| `LocalRpcPhysicalSessionRetirementSlicesTest` | 6 |
| `LocalRpcCurrentIdentitySupportingTest` | 5 |

All suites report zero failures/errors/skips.

## Known limitations — development remains incomplete

- The first protected write conservatively revokes **all** retained remote SDK
  sessions, including unrelated employees and throttle/audit/issuance writes.
  Durable employee login identity is unchanged, but SDK-object continuity after
  a permission-only change does not satisfy frozen MRSR-01 step 2. This is known
  remaining development work, not a deferred device test or a passing assertion.
- These are production adapter operations, not a completed application LAN
  configuration/attachment workflow. Remote sign-in, business/resource RPC,
  selective permission/disclosure continuity and business commit races remain
  unfinished. No real listener, negotiation or remote self-query was executed.
- All 24 whole [MRHA-v1 cases](../../designs/master-rpc-host-activation/cases.md)
  and seven platform/LAN qualification rows remain **NOT RUN**. Missing-original
  helpers do not exercise successful original reconstruction, cached-state loss,
  conflicting qualified endpoints, native cleanup or application integration.
- All eight whole [MRSR-v1 groups](../../designs/master-rpc-session-revocation/README.md)
  remain **NOT RUN**. Supporting tests do not exercise the candidate cleanup
  race, genuine current-schema/native mutation, protected business results,
  physical teardown, persistence or restart. Transport-overlap, failed-mutation
  retirement coupling and automatic physical-close policy cells remain pending.
- Genuine JVM native/current-schema composition remains #56 → #59; native Apple
  integration remains #57. Android founding failure remains unresolved (#55).
  Device campaign #63 and owner acceptance #61 are separate and unpassed.

No implementation Issue closure, refreshed APK, full RPC/F13 qualification,
owner-ready prototype or production-readiness claim. Central implementation and
verification remain held.
