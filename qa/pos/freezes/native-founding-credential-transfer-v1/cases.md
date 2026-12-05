# Native founding credential transfer — host specification v1

Design ID: `native-founding-credential-transfer-v1`. Status: `NOT RUN`;
ready for a separate freeze before execution. This specification contains eight
host cases and exact inputs in [fixtures.json](fixtures.json). It contains no
execution result.

## Requirement sources and supplied contract

The following behavior-only contract is normative for this pack. The fixed
profile and native metadata rules were explicitly clarified before this version
was written; they are requirements, not observations of an implementation.

| Reference | Observable requirement |
| --- | --- |
| B-NT-1 | Admit exactly 32-byte salt and 32-byte HMAC-SHA256 native-peppered verifier buffers, with OS-observed boot >= 0 and created elapsed millis >= 0. Refuse malformed lengths or negative native metadata before owning/copying scratch arrays. Preserve the established format and exact metadata. |
| B-NT-2 | Private preparation owns bounded copies of the salt and native-peppered verifier bytes. Preserve every byte; these buffers are not a password, KDF material or authority. |
| B-NT-3 | Clearing caller buffers or the original transfer cannot erase an independently transferred execution copy. |
| B-NT-4 | Abandonment/retirement clears owned scratch bytes. Clear is idempotent. Copy/use of a cleared transfer is refused without invoking a consumer. |
| B-NT-5 | Copy/use and cleanup are atomic: a concurrent clear cannot produce a successful copy or consumer result made from partially erased bytes. |

Supporting original/owner anchors are cited below. The supplied contract gives
the exact buffer, metadata and zeroization oracles; the original anchors do not
independently specify a 32-byte salt or a particular cleanup API.

| Reference | Source section and scope |
| --- | --- |
| R-OWNER | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), “Test-design separation (mandatory)”: requirements-derived expectations, synthetic data, freeze before execution, honest layer limits. |
| R-ANDROID | [OWNER-ANDROID-COMPATIBILITY.md](../../requirements/OWNER-ANDROID-COMPATIBILITY.md), bullets requiring protected native setup/authentication, truthful OS observations, protected credentials and unchanged identities. Host fixture metadata does not qualify device observations. |
| R-CREDENTIAL | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §3 “Persistence layout and data movement”, master protected security persistence; §4.2 “Local authentication and approvals”, `LocalCredential` row. |
| R-IDENTITY | [POS_OPERATIONAL_SPECIFICATION.md](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 “Accounts, ownership and everyday access”, protected branch-local credentials and separate device identity. |
| G-SEC-03 | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §9, Q-SEC-03: credential lifecycle and secret protection. This pack supplies only a transfer-buffer subcheck. |
| G-SEC-07 | Same source, §9, Q-SEC-07: bounded input/memory. This pack covers fixed-profile admission only. |
| G-DI-02 | Same source, §11, Q-DI-02: observable resource teardown. This pack covers owned scratch cleanup only. |

[original-manifest.json](../../requirements/original-manifest.json) identifies
the original requirements archive. None of the 141 original business scenarios
is closed by these tests. In particular, OWN-01 and OWN-02 in
[POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md),
“Identity, order ownership and table/bill operations”, still require real
branch-login and user-switch acceptance.

## Layer, fixtures and observation rules

All cases run at the host transfer-helper boundary with synthetic arrays.
No network, account repository, Android runtime, Room, RPC, native crypto or
business consumer is required. The observer is a test spy that reads bytes and
metadata; it grants no authority and creates no account.

`Prepare(input)`, `Copy(T)`, `Use(T, observer)` and `Clear(T)` name behavior,
not required method names. Wiring must exercise the actual helper unchanged.
Normalize refusal as: no successful transfer/result, no returned copy and zero
consumer invocations where a consumer is supplied. The exact exception or return
type is outside this contract; record the actual refusal mechanism.

Use a fresh caller-array pair and fresh transfer for every variant. Decode hex
without string conversion, truncation or signed-byte normalization. The expected
valid bytes and metadata are exactly `NCT-F-VALID`, except that
`NCT-F-ZERO-METADATA` expects boot = 0 and elapsed = 0. All successful salt and
verifier observations have length 32. Metadata is unchanged by copying.

To verify erasure, inspect the actual owned scratch arrays, retaining their
identity where needed through an available test-only observation facility.
A previously copied snapshot cannot prove erasure. Inspecting actual arrays must
not replace copying/cleanup or alter synchronization. Check the entire 32-byte
salt and 32-byte verifier against `expected_cleanup` after clear completes.

Refusal alone cannot prove that invalid admission performed zero transient
scratch copies. That separate assertion requires a faithful allocation/copy
observation. If either observation is unavailable at this unchanged host boundary,
keep the corresponding assertion unverified; do not report the full case as
passing or infer it from a rejection/getter failure.

For concurrency, use two workers, explicit gates and recorded schedules, without
sleep-based ordering. “Clear requested” means a worker has signaled immediately
before calling clear; it does not assume that clear returns while use is active.
Cleanup may wait or may clear a distinct original while an independent execution
copy remains intact. Both are allowed if the byte/lifecycle outcomes below hold.
Workers must finish; record a bounded harness watchdog and any timeout. A finite
sample does not prove every scheduler interleaving.

## Cases

### NCT-001 — exact valid profile and native metadata

References: B-NT-1/2; R-CREDENTIAL; R-ANDROID; G-SEC-07.
Variants: `NCT-F-VALID`, `NCT-F-ZERO-METADATA`.
Actions: prepare, obtain an execution copy, then use that copy with one observer.
Expected: admission and use succeed; the observer runs exactly once and reads
the complete fixture salt/verifier and exact boot/elapsed values. Owned buffer
lengths are 32/32. Caller arrays remain identical to their inputs. Clear all owned
transfers after observation. Zero-valued metadata is accepted; it is not missing
metadata or evidence about any device.

### NCT-002 — reject invalid fixed-profile admission before scratch copying

References: B-NT-1; R-CREDENTIAL; G-SEC-07.
Variants: `NCT-F-SALT-31`, `NCT-F-SALT-33`,
`NCT-F-VERIFIER-31`, `NCT-F-VERIFIER-33`,
`NCT-F-NEGATIVE-BOOT`, `NCT-F-NEGATIVE-ELAPSED`.
Actions: independently submit each complete input to preparation with the normal
observation spy available for any subsequent use.
Expected for every variant: refuse; no transfer/copy is returned or owned,
scratch-copy count = 0, consumer invocations = 0, and both caller arrays retain
all original bytes and lengths. No partial transfer or replacement valid metadata
is produced. An inability to observe transient copies leaves that assertion
unverified rather than weakening the zero-copy requirement.

### NCT-003 — caller/original clearing preserves an execution copy

References: B-NT-2/3; R-CREDENTIAL; G-SEC-03.
Start each variant from `NCT-F-VALID`.

| Variant | Actions before using execution copy C |
| --- | --- |
| Caller only | Prepare P; overwrite caller arrays with `NCT-M-ZERO`; copy P to C. |
| Original only | Prepare P; copy P to C; clear P. |
| Caller and original | Prepare P; overwrite caller arrays with `NCT-M-PATTERN`; copy P to C; overwrite caller arrays with `NCT-M-ZERO`; clear P. |

Expected: using C succeeds with exactly one consumer invocation and the original
`NCT-F-VALID` bytes/metadata in every variant. Caller mutation cannot change P's
copied input, and clearing P cannot erase C. Cleared P scratch is all zero.
C's own scratch is cleared when C is retired; clear any remaining live P at the
end. Neither successful consumption nor clearing assigns account authority.

### NCT-004 — abandonment/retirement erases only owned scratch

References: B-NT-2/4; R-CREDENTIAL; G-DI-02.
Input: `NCT-F-VALID`.
Variant A: prepare P, retain the actual owned-array observations, then abandon it
through its cleanup boundary before execution.
Variant B: prepare P, copy to C, use C with an observer, then retire C through its
cleanup boundary.
Expected A: P's owned salt/verifier are exactly the all-zero 32/32-byte pair;
caller arrays remain `NCT-F-VALID`.
Expected B: C's owned salt/verifier are exactly that all-zero pair; caller arrays
and P's independently owned bytes remain `NCT-F-VALID` until P is separately
cleared. Use C succeeds exactly once before retirement. Merely refusing later use
does not establish erasure. These checks cover the invoked cleanup boundary,
not whether an Android lifecycle or business orchestration invokes it correctly.

### NCT-005 — clear is idempotent and terminal

References: B-NT-4; G-SEC-03; G-DI-02.
Input: `NCT-F-VALID`.
Actions: prepare P; clear P; clear P again; attempt copy of P; attempt use of P
with a fresh spy; clear P a third time.
Expected: each clear completes without failure; owned salt/verifier remain the
all-zero 32/32-byte pair. Copy is refused with no copy result. Use is refused with
consumer invocations = 0. Caller arrays are unchanged. No retry reactivates P or
returns zero-filled bytes as a valid credential.

### NCT-006 — ordered concurrent copy/use versus clear

References: B-NT-3/4/5; G-SEC-03; G-DI-02.
Input: `NCT-F-VALID`. Use two workers; gate one operation's completion before
releasing the other.

| Recorded variant | Exact expected outcome |
| --- | --- |
| Copy completes before clear | Copy C succeeds. After P is cleared, using C invokes the consumer once with the complete original fixture and metadata. |
| Clear completes before copy | Copy is refused, no C exists, and no consumer is invoked. |
| Use completes before clear | Use succeeds exactly once with the complete original fixture and metadata; P then becomes cleared. |
| Clear completes before use | Use is refused and the consumer is never invoked. |

After both workers complete, P scratch is all zero and future P copy/use is
refused. Retire any C separately. No copied/result byte may be partially zeroed.

### NCT-007 — clear requested while a successful consumer is active

References: B-NT-3/5; G-SEC-03; G-DI-02.
Input: `NCT-F-VALID`.
Actions: start use; inside the observer, record the complete first pair and
metadata, signal consumer entry, then pause. A second worker signals clear
requested and calls clear on the original transfer. Release the observer to read
the entire pair and metadata again before returning. Join both workers.
Expected: the entered consumer runs once and both reads equal the complete
original fixture; use succeeds. Clear may complete before or after the consumer,
but cannot erase bytes while that successful consumer still needs them. After
joining, original scratch is all zero and original copy/use is refused. No
requirement is imposed on which lock or copying algorithm provides this result.

### NCT-008 — contested copy/use and clear have only atomic outcomes

References: B-NT-3/4/5; G-SEC-03; G-DI-02.
Input: a fresh `NCT-F-VALID` per repetition. Run 128 shared-start-gate pairings
for copy versus clear, and 128 for use versus clear. Both workers signal ready;
release their common start gate, run the operations and join. Preserve each
recorded outcome; do not demand a particular winner or a particular mix of winners.

Exactly one of these outcome classes is allowed for each pairing:

- Exact success: copy/use wins admission and every successful observed salt,
  verifier and metadata equals the original fixture. A successful C remains exact
  after P clear and can be used once; a successful original use invokes the
  consumer exactly once.
- Refusal: clear wins; no successful copy/result exists and the consumer runs
  zero times.

In both classes, clear completes, P scratch is all zero, and later P copy/use is
refused. Retire any C separately. Successful all-zero/partially erased bytes,
mixed salt/verifier pairs, a post-clear consumer invocation, reactivation or a
hang fails the case. Fixture bytes contain intentional zero values; “partial”
means any difference from the complete expected byte sequence.

## Scope limits and remaining decisions

These cases do not compute a password KDF or native HMAC, qualify key protection,
verify OS boot/elapsed measurement, create/authenticate an account, exercise native
Android/API 24 or API 31+, storage, Room, enrollment, permissions, RPC, master
authorization, restart, process death, durable business effects or central work.
Q-SEC-01/02 and Q-DB-02 remain unverified. No business scenario or complete security
gate passes solely because this pack passes.

The native metadata's upper bounds/type, null-input behavior, consumer exceptions,
automatic successful-use retirement and native lifecycle cleanup wiring are not
specified by this contract; v1 does not invent their outcomes. Allocation/erasure
observation availability is an execution limitation to resolve separately.
Corrections to normative expectations require a separately versioned specification
with rationale; wiring must retain these fixtures and expected results.

