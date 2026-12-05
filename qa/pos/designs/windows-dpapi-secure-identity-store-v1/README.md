# Windows DPAPI secure identity store — frozen qualification v1

**Design ID:** `windows-dpapi-secure-identity-store-v1`
**Freeze version:** 1
**Base revision:** `48d8286d5058da8d7f24af250cc13c079f8bac2c`
**Platform scope:** Windows (`jvmTest`, genuine Windows APIs)
**Status:** frozen expectations; native execution **NOT RUN**
**Owning work:** Windows native identity-prerequisite qualification; this is not
an authority, native-original, installed-Master/Client or owner-acceptance claim.

This package freezes the independent behavioral expectations for
`WindowsDpapiSecureIdentityStore.open()`. The expectations below were written
before opening the production implementation. They use only the stated task
contract and the public P2pKit `JvmSecureIdentityStore` contract; they do not
derive expected behavior from the production store, its tests, its backing-key
layout or its serialization algorithm.

## API contract under test

The factory is:

```text
WindowsDpapiSecureIdentityStore.open(): dev.p2pkit.core.security.JvmSecureIdentityStore
```

The returned object exposes the pinned official interface
`dev.p2pkit.core.security.JvmSecureIdentityStore` from P2pKit **0.8.0-rc12**:

```text
read(namespace: String): ByteArray?
putIfAbsent(namespace: String, value: ByteArray): ByteArray
delete(namespace: String): Boolean
```

The production implementation type and package are confirmed in the harness
phase. The frozen semantics are independent of package or private helper names.

Frozen semantics, including the official interface text:

- `read` returns a **defensive copy** of the durable value, and `null` **only**
  when the namespace is absent.
- `putIfAbsent` durably stores the supplied bytes only when the namespace is
  absent, and returns a **defensive copy of the durable winner**. The
  absence check and commit are atomic for every thread and process sharing the
  backing store. It must not return before a subsequent `read` observes the same
  bytes. The caller's array is copied during the call and may be cleared by core
  immediately after return.
- `delete` durably and idempotently deletes the exact namespace. It returns
  `true` only when an entry was removed and `false` when the namespace was
  already absent.
- Values are opaque bytes. Implementations must not parse, normalize, truncate
  or assume one fixed length.
- Distinct namespace strings are distinct records. Operations on one namespace
  must not replace, block indefinitely, corrupt or expose another namespace.
- The same namespace is serialized: concurrent `putIfAbsent` calls have exactly
  one durable winner and every caller observes that winner.

The Windows production contract additionally requires:

- protection with Windows DPAPI in **current-user scope**;
- durable, private application-owned values under **HKCU**, not machine-wide
  storage, plaintext files or a process-local map;
- namespace serialization sufficient to keep the interface's thread/process
  safety and distinct-namespace guarantees;
- committed ciphertext observable before `putIfAbsent` returns.

## What this freeze does and does not establish

| Layer | A pass may establish | A pass does not establish |
| --- | --- | --- |
| Genuine Windows `jvmTest` on a disposable runner | The public store contract and observable HKCU/DPAPI at-rest properties for exact synthetic namespaces. | Cross-process crash consistency, power-loss durability, ACL privacy, resistance to hostile same-user processes, DPAPI account migration, service-context behavior or registry transaction rollback. |
| Source inspection bound to the same revision | The production code path uses DPAPI user scope and HKCU values, and the frozen expectations are wired to the real implementation. | Installed application behavior, native-original authority, Master/Client composition, signing trust or owner acceptance. |
| Linux/macOS host | Nothing. Every native case must report **SKIPPED**, never pass. | Any substitute for a Windows run. |

Explicitly **not covered** by happy native operations: registry ACL or other-user
isolation, malicious same-user tampering, DPAPI key compromise, crash or
power-loss atomicity, cross-process contention, rollback after a partial registry
write, profile corruption, roaming/migrated profiles, Windows service sessions,
unattended reboots, installed package updates, key rotation or recovery. These
remain source-review, adversarial, restart/crash or owner-execution work. They
must not be inferred from these cases.

This increment also grants no P2pKit identity, admission, authentication,
permission, RPC or authority. It does not claim a native original identity or a
complete Windows platform.

## Frozen cases and fixtures

[README.md](README.md) and [cases.md](cases.md) are version 1. Their SHA-256
values are recorded in [manifest.sha256](manifest.sha256). Freeze inputs,
actions, assertions and expected results before wiring the harness. A correction
requires a new version that retains this version and its results; do not edit v1
in place.

All namespaces are synthetic. The runtime prefix is:

```text
ukkera-pos-wdpapi-<run-id>-
```

`<run-id>` is 32 lowercase hexadecimal characters from a cryptographically
strong random source, generated once per suite execution. Each case appends its
stable case ID and a per-entry label. The harness records the exact generated
namespaces it creates and deletes only those exact namespaces in `finally`
through the public `delete` method. It must not enumerate registry keys or values,
use wildcard deletion, delete a prefix, clear an application key or touch any
non-synthetic P2pKit/application entry.

Payloads are deterministic, non-secret synthetic bytes. The suite includes an
empty value, a full 0–255 byte cycle and a larger bounded binary value. The
concurrent case uses eight distinct bounded payloads.

## Execution prerequisites

- A disposable GitHub-hosted Windows runner (`windows-2022` or `windows-2025`)
  with an ordinary interactive user profile so HKCU and current-user DPAPI are
  available. A non-disposable or shared developer machine is not part of this
  freeze.
- The pinned Gradle wrapper/JDK/toolchain used by the POS project, with the
  P2pKit **0.8.0-rc12** JVM artifact. No release, deployment, real identity,
  production registry data or live financial operation.
- A focused `jvmTest` invocation (exact selector is recorded in the traceability
  record after the harness is bound).
- The runner starts with no synthetic namespace from this suite present; a stale
  random collision is treated as a fixture failure, not silently reused.

The Windows runner is disposable. Cleanup still runs so a failed assertion does
not leave synthetic values for later cases in the same job. Cleanup failure is a
test failure, not a pass.

## Sources

| Key | Requirement |
| --- | --- |
| S-T | Task contract for this qualification: factory/interface signatures, DPAPI user scope, private HKCU values, namespace serialization, native-only Windows execution, skip behavior and non-claims. |
| S-K | [P2pKit version pin](../../../../apps/pos/gradle/libs.versions.toml): official `io.github.apdelrahman1911:p2p-core(-jvm)` **0.8.0-rc12**. |
| S-I | Public `dev.p2pkit.core.security.JvmSecureIdentityStore` contract in the official P2pKit 0.8.0-rc12 JVM artifact: defensive copies, absent-only null, atomic durable winner, opaque bytes, idempotent delete and thread/process safety. |
| S-W | [Development completion and owner acceptance](../../planning/WORKFLOW.md): independent/frozen cases, distinct `PASS`/`FAIL`/`BLOCKED`/`NOT RUN` evidence and no fabricated native acceptance. |
| S-A | [Architecture](../../../ARCHITECTURE.md): platform key/storage adapters supply genuine native custody; shared decisions are not native proof. |
| S-C | [Current status](../../../CURRENT-STATUS.md): Windows DPAPI SDK identity and flushed registry commits are implemented primitives, not a complete platform or owner acceptance. |
