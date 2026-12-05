# Frozen cases — Windows DPAPI secure identity store v1

**Design ID:** `windows-dpapi-secure-identity-store-v1`
**Freeze version:** 1
**Base revision:** `48d8286d5058da8d7f24af250cc13c079f8bac2c`
**Status:** all cases **NOT RUN**; no Windows execution is claimed.

Every case runs only when `os.name` identifies Windows. On Linux and macOS the
case body is guarded by an explicit JUnit assumption and reports **SKIPPED** with
the native-Windows prerequisite. A skipped case is never recorded as `PASS`.
No fake registry, in-memory store, test provider, platform substitute or
production-seam override may stand in for the real store.

## Shared fixture and cleanup rules

- Generate one run id from a cryptographically strong random source: exactly 32
  lowercase hexadecimal characters.
- Namespace prefix: `ukkera-pos-wdpapi-<run-id>-`.
- Each case uses only names derived from that prefix and its stable case ID.
- Payloads are synthetic and non-secret. Mutating any caller or returned array
  is permitted only within that case after the relevant store call.
- Track every exact namespace created. In `finally`, call `delete` only for those
  exact names. Never enumerate registry keys or values, never delete by prefix or
  wildcard, never clear an application key and never touch non-synthetic entries.
- A cleanup failure is a failed case. It must not be ignored, downgraded to a
  warning or reported as a pass.
- Never log credentials, real identity state or unrelated registry contents.
  Generated namespace names and synthetic assertion values may be reported.
- Bound waits: 60 seconds for the whole case, 30 seconds for the concurrent
  worker barrier/termination. No infinite retry.

## WDPAPI-001 — Non-Windows hosts skip; Windows opens the real production store

**Initial state:** a fresh process on the actual test host.

**Actions and assertions:**

1. If `os.name` is not Windows, signal an explicit assumption failure whose
   message names the missing native Windows prerequisite. The platform reports
   the case as skipped. Do not proceed, fabricate a result or call any store.
2. On Windows, call `WindowsDpapiSecureIdentityStore.open()`.
3. Assert the result is non-null, implements
   `dev.p2pkit.core.security.JvmSecureIdentityStore`, and is the concrete
   production implementation rather than a test double, mock, proxy, in-memory
   substitute or fallback provider.
4. Do not enumerate existing entries. The first exact namespace's absent read in
   WDPAPI-002 is the fixture check; a non-null result invalidates the fixture.

**Expected:** one explicit skip on Linux/macOS; one genuine production store on
Windows. This case does not prove DPAPI or HKCU by itself.

## WDPAPI-002 — Absent namespace reads null and deleting it is false

**Initial state:** one unique synthetic namespace that this suite has not written.

**Actions and assertions:**

1. Assert `read(namespace)` is `null`.
2. Assert `delete(namespace)` is `false`.
3. Assert a second `read(namespace)` is still `null`.
4. Assert a second `delete(namespace)` is `false`.

**Expected:** absence is reported only as `null`; deleting an absent namespace is
idempotent and does not create a tombstone that changes later absence semantics.

## WDPAPI-003 — Empty and bounded binary values round-trip exactly

**Initial state:** two unique synthetic namespaces, both absent.

**Payloads:**

- empty byte array;
- a 256-byte array containing every byte value `0x00`–`0xff` exactly once;
- a 65,536-byte deterministic binary array whose bytes cover non-text values and
  repeated runs.

**Actions and assertions:**

1. For each payload, call `putIfAbsent` on its own namespace.
2. Assert the returned array content equals the input payload.
3. Call `read` twice on the same namespace.
4. Assert both reads are non-null and byte-for-byte equal to the payload.
5. Assert empty remains empty, not `null`, not one substituted byte and not a
   default value.

**Expected:** opaque bytes survive unchanged across the full supported range used
here. This bounded check does not prove unbounded size support or registry quota
behavior.

## WDPAPI-004 — Existing winner is returned and never replaced

**Initial state:** one unique synthetic namespace that is absent.

**Actions and assertions:**

1. Put payload A. Assert the return equals A.
2. Put payload B, distinct from A, on the same namespace.
3. Assert the second return equals A, not B.
4. Put payload C, distinct from A and B.
5. Assert the third return equals A.
6. Read twice; both results equal A and neither equals B or C.

**Expected:** first durable winner is stable. Later callers observe the winner
and do not overwrite it. No caller-supplied value may replace an existing record.

## WDPAPI-005 — Inputs and outputs are defensive copies

**Initial state:** one unique synthetic namespace that is absent.

**Actions and assertions:**

1. Create caller array `original`; put it. Assert the returned winner equals
   `original`.
2. Overwrite every byte of `original` with a sentinel different from the stored
   bytes. Read; assert the durable value is unchanged from the pre-mutation
   bytes.
3. Mutate the array returned by `putIfAbsent`. Read; assert the durable value is
   still unchanged.
4. Mutate the array returned by the first `read`. Call `read` again; assert the
   durable value is still unchanged.
5. Repeat for a second existing-winner return: mutate the losing call's returned
   array, then `read`; the durable winner must remain unchanged.
6. Assert repeated reads return distinct array instances (or otherwise prove the
   caller cannot mutate the durable record through a shared array). The returned
   bytes, not implementation identity, are authoritative.

**Expected:** no caller-retained array aliases durable state; mutation of any
input or returned array cannot alter the stored value.

## WDPAPI-006 — Delete removes the exact record and is idempotent

**Initial state:** one unique synthetic namespace that is absent.

**Actions and assertions:**

1. Put payload A; read equals A.
2. Call `delete`; assert `true`.
3. Read; assert `null`.
4. Call `delete` again; assert `false`.
5. Read again; assert `null`.
6. Put payload B on the same namespace; assert the return equals B and a read
   equals B, proving a later creation is a new record rather than a stale value.
7. Delete; assert `true`; read `null`.

**Expected:** delete removes only the exact namespace, is idempotent after
removal, and does not prevent later recreation.

## WDPAPI-007 — Same-process concurrent `putIfAbsent` has exactly one winner

**Initial state:** one unique synthetic namespace that is absent.

**Fixture:** eight worker threads sharing one genuine store object opened by the
real factory. Each worker has a distinct bounded payload. A `CountDownLatch`
releases all workers together.

**Actions and assertions:**

1. Start eight workers. Each calls `putIfAbsent(namespace, ownPayload)` exactly
   once and records the returned bytes or an exception.
2. Wait up to 30 seconds; assert all workers terminate and no worker throws.
3. Assert every returned array byte-for-byte equals exactly one payload.
4. Assert all eight results are byte-for-byte equal to the same winner.
5. Assert exactly one worker's own payload equals that winner.
6. Assert the returned arrays from different workers are not all the same array
   instance (defensive-copy requirement); content equality is required.
7. Read after the workers finish; assert it equals the winner.
8. Delete; assert `true`; read `null`.

**Expected:** the absence check and commit are serialized. No lost winner, two
different winners, duplicate creation, timeout, corruption or exception occurs.
This is same-process contention only; cross-process atomicity is not proven.

## WDPAPI-008 — Independent open instances share the durable store

**Initial state:** one unique synthetic namespace that is absent.

**Actions and assertions:**

1. Open store `first` through the real factory.
2. Put payload A through `first`.
3. Open store `second` through the real factory.
4. Read the namespace through `second`; assert it equals A.
5. Put payload B through `second`; assert the winner equals A and `second` still
   reads A.
6. Delete through `second`; assert `true`.
7. Read through `first`; assert `null`.
8. Put payload C through `first`; assert `second` reads C.

**Expected:** values are durable in the backing store rather than process- or
instance-local maps, and two live instances use the same namespace serialization
domain in one process. This does not prove behavior across separate processes.

## WDPAPI-009 — Distinct namespaces do not collide or leak

**Initial state:** absence of every candidate namespace.

**Fixture:** with the same run prefix and case ID, use distinct namespace strings
that expose naive concatenation/serialization, including at least:

```text
<prefix><case>[/]
<prefix><case>[/a]
<prefix><case>[/a/b]
<prefix><case>[:a]
<prefix><case>[::a]
<prefix><case>[.a]
```

The exact strings are runtime-constructed from the random prefix; the delimiter
shapes are fixed by this freeze.

**Actions and assertions:**

1. Put a distinct payload on every candidate.
2. Read every candidate twice; each must return only its own payload.
3. Re-run `putIfAbsent` on every candidate with a different payload; each must
   return its original payload and remain unchanged.
4. Delete the `[/a]` candidate only; assert `true`.
5. Read all survivors; none may change, and the deleted candidate is `null`.
6. Delete all remaining candidates in `finally` by exact name.

**Expected:** namespace strings are encoded/serialized without delimiter
ambiguity, truncation, case-folding or prefix deletion. Distinct names remain
distinct records.

## WDPAPI-010 — Genuine at-rest HKCU/DPAPI check for one exact synthetic record

**Initial state:** one unique synthetic namespace that is absent.

**Actions and assertions:**

1. Put a known synthetic payload and assert the durable read equals it.
2. Using source-confirmed, deterministic exact key/value naming for **only** that
   namespace, query the exact application-owned HKCU key and exact value name
   through genuine Windows APIs (for example `reg query` against the exact value,
   or a direct `RegOpenKeyEx`/`RegQueryValueEx` binding). Do not list, enumerate,
   scan or read sibling values or other application entries.
3. Assert the exact record exists under HKCU and not under a machine-wide hive
   for this check. HKCU is required; HKLM/HKCR do not satisfy the case.
4. Assert the stored value is not the plaintext payload and does not contain the
   plaintext payload as a contiguous byte sequence.
5. Unprotect the exact stored DPAPI blob with `DataProtectionScope.CurrentUser`
   under the same Windows user/process context, using only the exact record's
   known optional entropy if the production contract stores it deterministically.
   Assert the recovered bytes equal the synthetic payload.
6. Assert `read` still returns the payload after the raw query.
7. Delete through the store; assert `true`; read `null`. Do not delete registry
   values directly. Query the exact key/value again if needed to assert the
   record is gone.

**Expected:** the exact synthetic record is durable under current-user HKCU and
is DPAPI user-scope ciphertext, not plaintext. A successful public-behavior suite
without this exact at-rest check cannot be used to claim DPAPI/HKCU coverage.

**Binding rule:** after production API inspection, the harness phase records the
exact deterministic path/value derivation and binds this case. If no
non-enumerating exact lookup is possible, or the blob cannot be unprotected
without reading unrelated records, WDPAPI-010 is recorded **BLOCKED**, not
`PASS`/`SKIP`; the remaining public-contract cases can still run. Never discover
the record by enumerating an application key. This case does not prove private
ACL protection, other-user denial, hostile same-user resistance, machine-scope
misuse elsewhere or migration behavior.

## Result vocabulary

- `PASS`: the genuine Windows case ran and every frozen assertion held.
- `FAIL`: the genuine Windows case ran and an assertion or expected exception
  contract failed.
- `BLOCKED`: a required native capability, exact non-enumerating at-rest probe or
  prerequisite is unavailable; no pass is implied.
- `NOT RUN`: no genuine Windows execution for the case.
- `SKIPPED`: the host is not Windows; this is expected for Linux/macOS and is
  never a pass.
- `INVALIDATED`: fixture/version/evidence inconsistency; rerun against a new
  freeze version.
