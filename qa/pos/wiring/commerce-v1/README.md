# Frozen commerce-v1 executor wiring — NOT acceptance completion

Executor: `/root/qa_auth`, after the entire independently authored auth-v1 design
was frozen. See `PHASE-TRANSITION.json` and `PRODUCTION-READS.json`. No source-blind
auth amendments can be claimed in this context. Commerce expectations remain the
unchanged `/root/qa_commerce` frozen design.

## Current scope

- `COM-CASH-01-I` and `COM-CASH-02-I`: real grouped production endpoint, real
  credential administration/sign-in, actual guarded cash configuration/opening,
  actual disk Room and bundled SQLite, current protected projections and fresh
  production-driver business-table snapshots before/after each cash mutator.
- Valid-action components, direct identical retries, same-ID changed amount and
  different actor. Every family/variant uses a separate empty database. The
  exact original body/ID is durably staged before dispatch. Deferred/unrecorded
  identities do not become invented mismatch/retry preconditions.
- `COM-TAX-01-I`: **BLOCKED** at branch-price override/base-company-revision
  binding. Company installation or unrelated configuration CRUD cannot replace
  the required effective 120 -> 150 and stale-r5 behavior. Root acknowledged the
  production gap. No numeric oracle was changed.

`BINDING-v1.json` records the approved DTO mapping, exact frozen action identities,
UUIDv5 alias/auxiliary IDs, observed-CAS prerequisite mapping, synthetic time and
evidence metadata, ownership, and deliberately incomplete obligations.

## Fixture boundary

The only raw bootstrap is the lead-approved inert initial-trust `BranchRow` in a
real Room transaction. No business, balance, security, grant or session row is
seeded. Real admin/auth APIs create accounts/device admission; real cash handlers
create operational drawer/custodian state and the CASH-02 initial opening.

The separately owned `AuthV1SyntheticPorts.kt` supplies **neutral fixture plumbing
only**: ephemeral JCA AES-GCM/HMAC keys, synthetic peer descriptor map, fixed
monotonic observation and allowlisted initial provisioning ceremony. Production
password hashing, authentication, current authorization, command and read services
remain real. This does **not** qualify OS key custody, physical authenticated
transport, clock continuity, writer exclusivity or complete-history proofs. No
secret is included in command evidence, business-table snapshots or notifications.

## Execution commands

From `ukkera-pos`, inert packet creation only:

```sh
python3 tools/execute_independent_commerce_v1.py plan
```

Only **after the lead grants its single-worker slot**, compile then execute as
separate phases, using the returned new preparation packet path:

```sh
python3 tools/execute_independent_commerce_v1.py compile --run "$COMPILED_PACKET" --lead-slot-approved --offline
python3 tools/execute_independent_commerce_v1.py execute --run "$COMPILED_PACKET" --lead-slot-approved
```

The flag is not self-authorization. The original unguarded planned packet
`20261024T112133Z-0be6f5228efd` remains unchanged and is not accepted by the new
guarded tooling profile. Always create a fresh preparation packet. Compilation
seals that packet; execution creates and reports a **different, new packet**,
referring to the unchanged sealed preparation/runtime archive.

The inert Gradle `DefaultTask` depends on `jvmTestClasses` and the concrete
runtime file collection's producer dependencies, **not** `jvmTest`. The fixed
command is always offline, one worker, no configuration cache, and requires both
`local_only_guard.gradle` and the inert commerce init script. Any Test, JavaExec
or Exec task in the preparation graph is refused. An invocation-bound descriptor
task must actually execute. The only accepted `SKIPPED` graph entries are exact
known inert diagnostics/resource aliases with separately completed canonical
producers; they remain explicitly **NOT_EXECUTED**, not passed tests.

The wrapper archives the local source/build/harness inputs and actual compiled
classpath, checks Java launcher/release/modules hashes, and seals preparation
evidence. The source fingerprint excludes held backend trees before scanning
them and retains the reviewed guard's project/source/dependency telemetry.
External toolchain/SDK/native environment bytes are not comprehensively covered.
Only neutral filesystem/process/fingerprint primitives are reused from
`verify_local.py`; its regression, historical mixed and central entrypoints are
never invoked.

Execution requires a distinct `unshare --net` namespace, a strict no-egress
interface/IPv4/IPv6 proof, and numeric documentation-address connection denials
before Java. Only loopback and, if the kernel creates it, the exact default
`sit0` are eligible: SIT hardware/kind, flags `0x80`, operstate DOWN, zero link/
hardware/local/remote endpoints, no addresses and no non-loopback routes.
Unknown or active interfaces/tunnels fail closed. Read-only rtnetlink interface/
address observations are checked again after both numeric connection denials;
this is not a sysfs-name allowlist or an unrestricted environment workaround.
Socket creation/setup/timeout/connect exceptions are never denial proof. The
additional IPv6 `EADDRNOTAVAIL` qualification requires an actual `connect_ex`
return, every interface DOWN/not RUNNING/operstate 2, an empty full address dump,
and identical post-check interface/address state; arbitrary nonzero errors are
not accepted. Safe preflight facts remain logged when proof fails before Java.
The application receives a private home/tmp and a small sanitized
environment, no inherited service/proxy/Java-agent configuration or connection
file descriptors. No unrestricted retry/fallback is allowed. This is a trusted
local-code boundary, not hostile-root, privileged-setns or AF_UNIX isolation;
it provides no real LAN/application-transport evidence. The dedicated main has
no `@Test`, JavaExec task or JUnit discovery. No central task is requested.

Each new packet retains source/freeze/binding/runtime hashes, original inputs,
all 268 cases and 890 assertion strings initially NOT_RUN, every mandatory variant,
compile/run diagnostics, staged exact command bodies, projections and durable
snapshots. Source drift, altered compiled packets or failed isolation invalidate
qualification. Owned process groups are signalled before reaping their pinned
leaders, including after ordinary exit; signals/timeouts never qualify success.
A compile failure or fixture setup is not a business assertion/case. Do not
reuse a preparation packet or overwrite a failure; create another unique one.

## Verdict boundary

`MATCHED_COMPONENT` is not a whole assertion PASS. Corresponding assertion/case/
scenario status is **PARTIAL**; observed mismatches remain **FAIL**. No complete
assertion, original scenario, mode or variant receives PASS. Composite cash
assertions include unexercised immutability, complete reporting and additional
paths even when their observed values agree.

Installed CMP UI, genuine same-device platform protection, real LAN/P2pKit,
different transport request IDs, process restart/crash, storage faults, races,
cancellation, restore, five-platform master/client roles and hardware remain
NOT_RUN/UNVERIFIED. Central work remains held for the owner's local hands-on
approval. Ordinary process exit zero means only that the narrow runner finished
without observed component mismatches; it is not local-system readiness.

## Checks performed before compilation

- Python syntax and inert packet generation only.
- All frozen files verified against the pinned manifest.
- 268 cases / 890 assertion strings structurally present and all NOT_RUN.
- No actual `@Test` annotation in the dedicated Kotlin sources.
- `unshare --net -- true` probe succeeded; it started no JVM/application test.

Those historical checks performed no compilation/application execution. The lead
subsequently reported successful separate auth preparation, including compilation
of the shared JVM-test source set; that did not execute commerce cases or this
new guarded commerce tooling. The commerce Java main and new tooling remain
NOT_RUN pending the lead's single-worker slot. See
`TOOLING-DIAGNOSTICS-2026-10-24.md` for explicitly nonacceptance tool diagnostics;
they are not frozen independent verification.
