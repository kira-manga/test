# Shared original RPC identity — 30 October 2026

Bounded shared implementation for #48/#49/#50 and F13. This is not completed
native RPC integration, Feature completion or an owner-ready prototype.

## Implemented and reviewed

- `adapters/local-rpc` consumes matching official core/LAN/RPC `0.8.0-rc8`.
  Production code is in `commonMain`; no maintained library fork or archived
  patches are introduced.
- `LocalRpcIdentityBinding` starts from an explicitly bounded, freshly verified
  interactive principal and mandatory trusted physical provenance. It retains
  the exact original scope, employee, device, session, generation, admission and
  physical descriptors. Later employees/sessions cannot adopt the old owner.
- Each scope/identity check verifies the original credentials and exact captured
  lifetime again. Context checking requires the original SDK session instance,
  not matching identifier strings. Identity observations grant no resource rights.
- Caller credentials remain caller-owned. Private retained/disposable copies are
  cleaned up on their respective failed-bind, verification and explicit-retirement
  paths. Retirement is noncancellable and irreversible; it destroys the owned
  bearer before awaited SDK session revocation.
- Separate source review corrected cancellation being converted to null after a
  noncancellable source returned null/error. Activity is now checked before those
  refusals; ordinary exceptions fail closed and fatal errors are not swallowed.

[Behavior contract](../../contracts/LOCAL-RPC-IDENTITY-v1.md) ·
[Source](../../../../apps/pos/adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/LocalRpcIdentityBinding.kt) ·
[Frozen cases](../../freezes/rpc-identity/cases-v1.json) ·
[Frozen inputs](../../freezes/rpc-identity/fixtures-v1.json) ·
[Official scoped API](https://github.com/p2pKit/P2pKit/blob/6c85fdc2977386e572830c243f9aa8bb17d84ec3/docs/rpc/application-session-authorization.md).

## Actual verification

Final focused execution **passed: 19 JVM methods, zero failures/errors/skips**.
Android production-module compilation executed successfully. The final JVM source
and test compilation executed in the first focused attempt; the successful run
reused those unchanged compiled inputs. An initial offline runtime-resolution
failure was fixed by normal online dependency resolution, not a source or oracle
change. No JUnit assertion failed in that attempt.

```sh
./gradlew :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.identityv1.*' \
  :adapters:local-rpc:compileAndroidMain --console=plain
```

[Exact method results, frozen-case mapping and remaining gaps](RESULTS.json).
The tested production, harness, configuration and frozen inputs are those in the
commit introducing this record, based on `c9a6b75`; no relevant input changed during
execution. Separate post-freeze harness review accepted the bounded 19 methods;
no oracle or harness correction was required.

The unchanged independent v1 design has 25 records: 19 controlled units, one
contract/installation record and five genuine native/RPC/Master/restart records.
**Zero whole-case passes:** each of the 19 methods verifies only its mapped slice;
all 25 whole cases remain incomplete or NOT_RUN. Cancellation includes twelve
late success/null/error schedules; retirement includes 32 independent controlled
cycles. These are method variants, not additional whole-case passes.

In particular, `currentOriginalPrincipal`'s actual SDK callback/session-instance
branch, namespace/missing mandatory axes, body/discovery/hint injection, SDK/native
expiry, serialization/export and **all retained private owner-bearer release**
remain unbound. Disposable source-copy erasure does not prove complete retained
owner erasure. Cases 020–025 remain entirely NOT_RUN. No fake SDK callback or
private-memory reflection was used to fill these gaps.

## Required integration and retained limits

- No production `LocalRpcPeerProvenance`, protected procedure registration,
  actual host/client or application-route activation is added. Discovery metadata
  or a fingerprint-to-newest-connection lookup cannot supply callback provenance.
  [P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) records the missing
  supported physical callback association/closure capability in rc8. Source/API
  review is not runtime reproduction or a claim that SDK generation fencing fails.
- The finite SDK lifetime bounds activity, not native clock continuity or
  automatic erasure of this adapter's retained bearer. Native composition must
  retire this exact owner on logout/replacement/physical retirement. Revoking
  only its SDK session is not release of the adapter-owned bearer.
- Exact current Master resource permissions and transaction/disclosure ordering
  remain required. SDK ticket-start revocation is not socket completion, remote
  publication, business rollback or deletion of already delivered information.
- Actual native admission/key custody/history, qualified clock/physical lifetime,
  selected invoke-only/no-downgrade equivalence, real persisted operations,
  authenticated LAN, duplicates/status/errors/lost replies and restart remain
  unverified. Apple linking/runtime and installed-platform checks have not run.
- [Android baseline runtime](../native-retail-baseline-host-20261030/RUNTIME.md)
  remains NOT_RUN after its software target failed to complete boot. No unchanged
  retry is represented as useful application verification.

No implementation Issue closes on this partial evidence. Owner manual acceptance
remains #61; central implementation and verification remain held.
