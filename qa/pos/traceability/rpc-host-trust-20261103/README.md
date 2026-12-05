# Protected HostClients trust boundary

Scope: [#49](https://github.com/ukkera/kmp-apps/issues/49),
[#48](https://github.com/ukkera/kmp-apps/issues/48) and #16.
Source increment over `5311d142954709a04f360c3cc34595b84abf41b9`.
This is not a completed RPC workflow or a native/runtime acceptance result.

## Implementation and source review

- Shared `LocalMasterRpcTrust` exposes the same original Master's HostClients
  projection through internal native-service composition. Its internal Room reader
  joins the complete protected admission census, original cohost definition,
  genuine consumed native receipts and exact immutable admission events on the
  sole serialized writer. Only current admitted matching-AppId SDK X25519 pins
  are returned; native P-256 descriptors are not transport pins.
- A replacement asserts equality with the complete already-durable set. It cannot
  admit, revoke or readmit a device. No second trust database, cached authority,
  accepting empty fallback or public approval/census provider is introduced.
  Missing or inconsistent source/census/settlement evidence refuses. Null original
  lookup is not certified absence and cannot qualify a protected admission.
- The supported membership profile preserves original revision-zero admissions
  and their first revision-one withdrawal. Other transitions remain unsupported,
  not guessed. Completed ceremony expiry does not itself revoke a current device
  or authorize reuse of its original ceremony.
- The thin common `LocalRpcTrustStore` supports HostClients only. SelectedHosts
  and SelectedHostPreference refuse; they do not acquire an invented Master pin.
  Current employee/session/policy/resource authorization remains separate.
- Android acquires the capability from its actual original Master. Every load and
  assertion runs as retained service-owned work through native/Room settlement.
  Caller cancellation abandons only the reply; service close drains the tracked
  work and shared slot before closing the original owner.
- Source review identified a cancellation/close race in the initial caller-owned
  reader. The retained-worker correction was reviewed with no remaining actionable
  finding. This was source analysis, not a reproduced runtime failure. No source
  review establishes native custody, settlement or successful race execution.

## Verification

Final affected common/JVM/Android compilation: **PASSED**. All six requested
database and local-RPC compilation tasks completed successfully on the revised
retained-worker source. This is module compilation, not application packaging,
Apple framework compilation or behavioral verification.

```sh
cd apps/pos
./gradlew :core:database:compileCommonMainKotlinMetadata \
  :core:database:compileKotlinJvm :core:database:compileAndroidMain \
  :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain \
  --console=plain
```

The initial cut compiled before the lifetime correction. That earlier result
is not used to verify the revised source. No new unit, integration, SDK, device or
owner test has passed for this trust boundary. Earlier rc11 identity/DATA results
retain their own scope and do not verify HostClients load or replacement.

## Unfinished production integration and tests

All **26 frozen HostClients v1 cases remain NOT_RUN**:
[cases](../../designs/rpc-host-admission-trust/cases-v1.md),
[fixtures](../../designs/rpc-host-admission-trust/fixtures-v1.json).
They preserve current-membership, zero-effect assertion, source uncertainty,
revocation, cancellation, multiple-process and restart expectations.

Required genuine non-device execution is blocked by missing JVM original native
custody, owned schema-7 driver/startup and completed real admission fixtures
(#56 → #59). Existing legacy JVM schema-6 openers cannot supply this ownership;
their guards remain unchanged. Controlled descriptors or seeded SQL are not a
substitute. This is unfinished development integration, not deferred manual work.

Actual installed Android API24/API31+ and corresponding Apple/Desktop campaigns
remain [#63](https://github.com/ukkera/kmp-apps/issues/63); owner acceptance remains
[#61](https://github.com/ukkera/kmp-apps/issues/61). Neither was executed here.

The store is not yet installed in a configured retained RPC factory. Explicit LAN
configuration, Client SelectedHosts/original Master SDK pin, exact same-Master
remote attachment, protected ingress/disclosure and genuine RPC/restart tests
remain unfinished (#49/#50/#59). SDK cached trust must be updated/recreated only
following independently authorized durable membership settlement and after
native/Room loans are released; differing cached proposals fail closed.
Matching official P2pKit 0.8.0-rc11 remains selected, without a POS fork.

No Feature closure, APK refresh, installation, application runtime, production
readiness or central implementation/verification is claimed.
