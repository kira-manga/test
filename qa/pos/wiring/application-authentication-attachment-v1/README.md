# Application authentication attachment v1 — supporting wiring

Status: supporting wiring executed at the [source checkpoint](../../traceability/application-authentication-attachment-20261104/README.md); all **44 supporting methods passed**. Whole cases remain **NOT RUN**. The unchanged frozen design contains
30 whole cases, APP-AUTH-001–030; none is qualified by this harness. A passing
supporting slice would not replace the required genuine D/R integration or the
remaining platform, native and failure variants.

## Frozen inputs

Design: [application-authentication-attachment v1](../../designs/application-authentication-attachment/README.md),
**FROZEN** at `2026-11-04T02:50:14Z`. Expectations come from its unchanged cases
and fixtures and the assigned
[application contract](../../contracts/local-application-authentication-attachment-v1.md).
The JVM input loader checks these SHA-256 values before using fixtures:

| Frozen file | SHA-256 |
| --- | --- |
| `README.md` | `d02b5df1e12232150720d24204b8ae7a35dddaaab0095df8c1ca109a68a260af` |
| `cases.md` | `d2fbcd2fc8d8be73b4170784866b9bb1284d5b16911596e5d7a8e1afb70e6e32` |
| `fixtures.json` | `d12679bc49857af16054608fa6673f3828d8b0c20afd97beb6e2a6e4360aaa49` |

## Source inventory and selector

Sources are under
`apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/applicationauthenticationattachment/`.

| File | Supporting test methods |
| --- | ---: |
| `FrozenApplicationAuthenticationAttachmentInputs.kt` | 0 |
| `ApplicationAuthenticationAttachmentHarness.kt` | 0 |
| `ApplicationAuthenticationGatewaySupportingTest.kt` | 18 |
| `ApplicationAuthenticationSessionSupportingTest.kt` | 15 |
| `ApplicationAuthenticationBindingAndDispositionSupportingTest.kt` | 6 |
| `ApplicationAuthenticationJvmCredentialCompatibilityFixture.kt` | 0 |
| `ApplicationAuthenticationJvmCredentialCompatibilitySupportingTest.kt` | 5 |
| **Total source annotations** | **44** |

From the POS Gradle build:

```text
./gradlew :adapters:app-gateway:jvmTest --tests 'com.ukkera.pos.app.gateway.independent.applicationauthenticationattachment.*'
```

The linked execution record identifies its source checkpoint, actual method outcomes
and remaining variants separately; compilation is not case acceptance.

## Bound supporting slices

The actual shared `LocalEndpointBranchGateway.authenticationOnly` and session
implementations use deterministic coroutine gates over controlled authentication
and credential-journal ports. These ports provide **S only**, not native approval,
durable encrypted storage or actual Master authentication over RPC.

| Frozen cases | Supporting wiring, not complete-case coverage |
| --- | --- |
| 001–002 | Missing/denied connection and mismatched device custody refuse dispatch; remote correlation remains semantically distinct from historical Master incarnation. |
| 003–006 | Controlled intent and credential retention gates precede dispatch/publication; fresh Current is additionally required; known/unknown writes and unavailable reads refuse safely. |
| 007–010 | Scripted denials, explicit move-consent forwarding, independent employee/device/branch/session Current mismatches, and synchronous original-currentness recheck before adoption. |
| 011–012 | Late Current cannot revive a locally closed attachment; unrelated scheduler/deadline numbers do not falsely expire a scripted fresh Current. |
| 013 | Refresh retires the old local attachment before retained S2/fresh-Current adoption, retains exact controlled owner/work-deadline carriers, and refuses adoption through another connection. |
| 014–018 | Lost login/refresh replies, uncertain successor writes, retained pending markers, locally immediate logout locking, and original-revoked confirmation without erasing unknown refresh state. |
| 019–021 | Connection loss synchronously fences use; close/adapter recreation cannot restore stored-token authority; AUTH_ONLY exposes no business adapters; scripted Current/refresh denial ends interactive use. |
| 022 | Caller-owned secret copy stays unchanged; ended application/service-result/Current mutable credential lifetimes clear or invalidate while separate retained snapshots remain usable. |
| 028 | Actual settings mapper preserves NONE and compares fixed explicit ENROLL/REOPEN/RECOVER choices; caller subnet-list mutation cannot alter retained settings. |
| 030 | Tagged remote binding does not reinterpret existing historical binding semantics through the actual credential model. Native REOPEN/RECOVER and binary compatibility are not covered. |

Cases 023–027 and 029 have no supporting methods here. Every whole case
001–030 remains **NOT RUN**, including cases with the above wiring.

## Fixture and authority limits

- Exact frozen organization, company, branch, actor and login `0017` coordinates
  are loaded. Unissued/native symbolic slots have deterministic syntax-only DATA
  encodings, not qualified physical identities or actual RPC exchange IDs.
- S1/S2 credential carriers satisfy the storage DTO's `ULA1`/`ULR1` syntax only.
  They are not authenticated or issued bearer credentials. Synthetic runtime
  password-slot buffers are not passed to a real verifier.
- Empty grants, policy revision, generation, boot/deadline numbers and unused
  throttle fields are explicit DTO DATA, never an activated-policy, lifetime,
  guessing-threshold or input-bound oracle. AA-GAP-02 remains open.
- Journal snapshots deep-copy secrets. Controlled committed-but-unknown writes
  retain the scripted snapshot while returning uncertainty to the application.
  Adapter recreation around that port is not genuine persistent-owner/process
  reopen. No protected key or encrypted/native journal is supplied.
- The gateway's local dispatch record is not shown to correlate with actual
  `LOGIN_1` RPC identity. The separate binding-model use of `LOGIN_1` is DATA,
  not real exchange exactly-once evidence.
- No approved-Master capability, genuine native original, coordinator-positive
  publication, raw target transfer or native-close outcome is manufactured.

## Required unbound evidence

Genuine D/R must still establish protected branch/device custody, durable
login/refresh/logout observations and reopen, actual Master verification,
original physical connection/admission, exchange at-most-once behavior, actual
rotation/work lineage, revocation and protected-output ordering. Supporting counts
and controlled snapshots cannot establish those facts.

Native disposition requires genuine NONE/ENROLL/REOPEN/RECOVER transfer behavior,
approved pristine allocation, original fenced recovery, immutable retry ownership,
failure cleanup and byte-exact supported credential-format compatibility. Android
API24/API31+, software/hardware/StrongBox, UID/unlocked-user, anti-rollback,
native open/enumeration/closure and upgrade facts remain unbound. Native unknown
close/replacement, UI-frame/privacy timing, real process restart and other named
platform environments remain unbound too.

The fixed business cut is **not observed**: cash `110000`, stock on hand `5`,
reserved `1`, available `4`, original actors/operations, entitlement, outbox and
unresolved evidence still require genuine independent before/after reads.
Unavailable UI adapters do not qualify direct adversarial RPC denial or zero
business effects.

All AA-GAP-01–06 remain open as frozen: durable observation surface, explicitly
activated policy parameters, UI ownership timing, unknown successor/close
resolution, named native environments and pristine-allocation/recovery-fence
proof. These limitations are required integration work, not successful testing
or a substitute deferred-device claim. Central work and owner acceptance remain
separate.

## Additional JVM file/AEAD supporting scope

The two compatibility files exercise actual JVM encrypted journal writes/reopens
with synthetic AES/custody, preserving captured v1/v2 ciphertext and pending history,
mixed v3 binding semantics and v1/v2→v3 promotion. All five methods passed at the
linked checkpoint. These are current-writer round trips, not independently produced
old-binary goldens. Ancillary enrollment/administration payloads are empty; there is
no native admission, anti-rollback, RECOVER, process-restart, automatic-session-
publication or business-cut qualification. Whole APP-AUTH-030 remains NOT RUN.
