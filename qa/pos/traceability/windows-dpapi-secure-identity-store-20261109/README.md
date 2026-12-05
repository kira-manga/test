# Windows DPAPI secure identity store — native qualification record

**Execution successor:** [10/10 genuine Windows methods passed](../windows-dpapi-native-execution-20261109/README.md), with the hosted account/restoration limits stated there. The original design-time record below is retained unchanged as history.

**Historical status:** **NOT RUN** — all frozen cases await root execution on a genuine
disposable Windows runner. No Windows, Gradle or native execution was performed
for this record.
**Date:** 9 November 2026
**Base source:** `48d8286d5058da8d7f24af250cc13c079f8bac2c`
**Freeze:** [`windows-dpapi-secure-identity-store-v1`](../../designs/windows-dpapi-secure-identity-store-v1/README.md),
version 1, commit `e9ca3cc9`
**Harness:** commit `e3a6cf00` (initial harness `20537db2`),
`apps/pos/core/security/src/jvmTest/kotlin/com/ukkera/pos/security/independent/windowsdpapi/WindowsDpapiSecureIdentityStoreNativeTest.kt`

This is an independent test-design and harness increment. It adds no production
code, build file, workflow, oracle, release or deployment change. It does not
claim P2pKit identity/admission, authority, a native original identity, an
installed Master/Client, a permission decision, an OS key guarantee or owner
acceptance.

## Focused selector

From the repository root:

```text
apps/pos/gradlew -p apps/pos :core:security:jvmTest --tests "com.ukkera.pos.security.independent.windowsdpapi.WindowsDpapiSecureIdentityStoreNativeTest"
```

A single case can be selected by appending the method name, for example
`--tests "com.ukkera.pos.security.independent.windowsdpapi.WindowsDpapiSecureIdentityStoreNativeTest.wdpapi010ExactSyntheticRecordIsHkcuDpapiCiphertext"`.

On Linux/macOS every method must report a JUnit assumption **skip**. A skipped
host is not a pass and must not be entered as Windows evidence. The authoritative
execution is the root-owned Windows Actions run.

## Case binding

| Frozen case | JUnit method | Runtime claim |
| --- | --- | --- |
| WDPAPI-001 | `wdpapi001NonWindowsSkipsAndWindowsOpensGenuineStore` | Explicit non-Windows skip; genuine concrete production store on Windows. |
| WDPAPI-002 | `wdpapi002AbsentNamespaceReadsNullAndDeletesFalse` | Absent read is `null`; delete of absence is `false` and idempotent. |
| WDPAPI-003 | `wdpapi003EmptyCycleAndLargeBinaryValuesRoundTripExactly` | Empty, 0–255 cycle and 65,536-byte values round-trip exactly. |
| WDPAPI-004 | `wdpapi004ExistingWinnerIsReturnedAndNeverReplaced` | First durable winner is returned and not replaced. |
| WDPAPI-005 | `wdpapi005InputsAndOutputsAreDefensiveCopies` | Caller/returned arrays do not alias durable state. |
| WDPAPI-006 | `wdpapi006DeleteRemovesExactRecordAndIsIdempotent` | Exact delete, absent-after-delete, idempotence and recreation. |
| WDPAPI-007 | `wdpapi007SameProcessConcurrentPutIfAbsentHasExactlyOneWinner` | Eight same-process callers agree on one winner and receive separate copies. |
| WDPAPI-008 | `wdpapi008IndependentOpenInstancesShareDurableStore` | Two sequential `open()` instances share durable state. |
| WDPAPI-009 | `wdpapi009DistinctNamespacesDoNotCollideOrLeak` | Delimiter-shaped distinct namespaces remain isolated. |
| WDPAPI-010 | `wdpapi010ExactSyntheticRecordIsHkcuDpapiCiphertext` | Exact synthetic record is HKCU DPAPI user-scope ciphertext, not plaintext. |

All cases are unexecuted. `WDPAPI-010` must be recorded **BLOCKED** rather than
passed if the exact non-enumerating HKCU/DPAPI probe or PowerShell prerequisite
is unavailable.

## Source binding after the freeze

After committing v1, the production API was inspected only to bind the harness:

- `WindowsDpapiSecureIdentityStore.open()` is the concrete public factory and
  returns a `JvmSecureIdentityStore`.
- The production value name is the lowercase SHA-256 hex of the UTF-8 namespace;
  DPAPI optional entropy is SHA-256 of the fixed production label plus that
  namespace digest.
- Values are stored as `REG_BINARY` under
  `HKCU\Software\Ukkera\POS\SecureIdentityV1` and are flushed plus read back
  before a write is reported complete.
- Protection uses DPAPI with UI suppressed and without the local-machine flag;
  the source path is current-user scope. Key owner/DACL checks are in source.
- WDPAPI-010's at-rest probe reads only the exact value derived for its own
  synthetic namespace. It does not enumerate keys or values and does not delete
  through the registry. PowerShell 5.1 `Registry` and
  `ProtectedData.Unprotect(..., CurrentUser)` supply the genuine Windows API
  check.
- The frozen `WDPAPI-010` wording "recovered bytes equal the payload" is bound
  to the production value field: DPAPI unprotect returns the frozen
  magic/version/namespace/length envelope, and the harness validates that
  envelope and compares its value field to the synthetic payload. The expected
  payload is unchanged; this is the exact non-enumerating binding permitted by
  the freeze.

This source inspection does not turn WDPAPI-010 into a source-only claim: its
runtime assertions still require the real HKCU value and real current-user DPAPI.

**Source-binding risk observed before execution:** the inspected read path expects
a `UKPID001` outer envelope before DPAPI unprotect, while the inspected write path
passes the DPAPI output directly to the registry writer. The harness does not
mask, repair or work around that inconsistency. A Windows run may therefore fail
at WDPAPI-003's post-write readback before reaching WDPAPI-010. This is a
source-review observation, not an execution result. If the intended stored format
is raw DPAPI ciphertext, WDPAPI-010's exact envelope binding is **BLOCKED** and
needs a new frozen version; it must not be silently rewritten to fit either
implementation shape.

## Assumptions

1. The pinned public contract is P2pKit **0.8.0-rc12**
   `dev.p2pkit.core.security.JvmSecureIdentityStore`. A different release,
   interface or mixing of artifacts invalidates the run rather than silently
   reinterpreting it.
2. The root Windows runner is disposable and executes under an ordinary current
   user profile with real HKCU and current-user DPAPI. A service session, a
   non-Windows host or a fake registry/provider is not a substitute.
3. Same-namespace concurrent `putIfAbsent` calls must return the durable winner;
   a sharing-violation exception, timeout or second winner fails WDPAPI-007. The
   harness deliberately does not serialize workers itself or soften this case to
   match an exclusive implementation lock.
4. Namespace strings are distinct records even when they share delimiters; values
   are opaque bytes with no fixed length. The bounded sizes used here are test
   fixtures, not a maximum-size claim.
5. The exact WDPAPI-010 path/value derivation is implementation-bound to the
   inspected revision. If production naming changes, v1's at-rest case needs a
   new frozen version or is BLOCKED; it must not be edited into a passing oracle.
6. The Windows runner provides `powershell.exe` with `System.Security` DPAPI
   access. Missing prerequisites fail or block WDPAPI-010; they do not imply a
   pass.
7. No authority, admission, session, permission, recovery or native-original
   conclusion follows from store round-trips.

## Runner prerequisites

- Disposable GitHub-hosted `windows-2022` or `windows-2025`.
- JDK 21 and the project's configured Android SDK/toolchain so
  `:core:security:jvmTest` can configure and compile.
- Official P2pKit `0.8.0-rc12` artifacts from the pinned project catalog.
- Windows PowerShell 5.1, current-user profile, HKCU and user-scope DPAPI.
- No real identity, credential, production registry database, live migration,
  financial operation, release or deployment data.

## Cleanup and isolation

- One random 32-hex run id; prefix `ukkera-pos-wdpapi-`.
- Only exact generated namespace names are recorded and deleted, through the
  public `delete` method, in `finally`.
- No wildcard/prefix deletion, application-key clear, registry enumeration or
  unrelated-value read is performed by the test.
- WDPAPI-010 reads only its exact derived HKCU value and checks only its exact
  derived value name under HKLM; it does not enumerate or modify either hive.
- Cleanup failure is a test failure, not a warning or pass.

## Explicit limits

This record and harness do not cover registry ACLs, other-user or hostile
same-user access, attack/tamper resistance, DPAPI key compromise, crash or
power-loss atomicity, cross-process contention, incomplete transaction rollback,
roaming/migrated profiles, Windows service sessions, installed package
identity/update, signing trust, key rotation/recovery, P2pKit identity/admission,
authority, a native original or owner acceptance. Those remain separate source,
adversarial, restart/crash, installed-runtime or owner work and must not be
inferred from a Windows happy-path pass.
