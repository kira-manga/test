# Launch-intent errata cases — frozen v1

**Specification:** `foundation-launch-intent-v2-errata-v1`
**Base specification:** `E3-001-FLI-V2` at
`6b6f9e2ba66ae62d986f619a276003a27dbca18e`
**Frozen:** 2026-11-07
**Runtime status:** every inherited effective case and every added runtime case
and variant is **NOT RUN**.

No case in this file has been executed. There is no application, native, device,
owner or production evidence here. The static checks in section 6 are
design-time recomputations, not runtime results.

## 1. Effective contract and precedence

The effective contract is the immutable v2 specification at the base commit plus
the corrections and additions in this addendum.

- **Superseded:** exactly `FLI2-CONC-002` and `S:CS-002`, and only their
  first-write-ordinal failure expectation. The old v2 definition remains in the
  immutable v2 file as a historical, `NOT RUN` definition. Its success-first trace
  is not effective.
- **Added:** `FLI2E-READ-001` with twelve fixtures, and `FLI2E-CONC-001` with two
  variants.
- **Unchanged and required:** every other v2 case, including
  `FLI2-CONC-001`/`S:CS-001` and `FLI2-CONC-003`/`S:CS-003`; every v2 read,
  match and retention case; every v2 fixture and expected result.
- **Not weakened:** no inherited valid case and no inherited expected rejection
  is weakened. The only replacement makes the fault ordinal stricter.

A conflict not listed here is resolved in favour of the v2 text.

## 2. Conventions

| Term | Meaning |
| --- | --- |
| `F:<ID>` | A record in the effective fixture corpus, with the stated byte length and SHA-256. |
| `V:<ID>` | A typed twelve-coordinate vector in the v2 fixture corpus, in named order. |
| `S:<ID>` | A storage response, retention scenario or concurrency scenario. |
| `R` | One `read()` observation of storage. |
| `W` | One retention write attempt. |
| `V` | One verification read made by a retention operation. |
| `NO-WRITE` | `W = 0`, no create/delete/repair call, and the stored bytes are unchanged. |
| `NON_SUCCESS` | A thrown error or otherwise non-success result. This is a test expectation, not a new public status. |
| `L1-CTRL` | Policy/grammar/matching/retention against the controlled storage double. |
| `L5-CTRL` | Single-object transition serialization against the controlled storage double. |
| `STATIC-OK` | A design-time recomputation check passed. This is not a runtime result and does not change a case status. |
| `Run(V)` | Observational shorthand for a `read()` result classified `RUN` whose twelve decoded coordinate field strings exactly equal vector `V`'s twelve field strings in named order. It is verifiable by the classification plus `matches(V) = true`. It does not require or imply a coordinate getter, value object, raw-byte accessor or any new public API. It is not authority. |

All malformed byte inputs enter only through `storage.read()`. No case calls a
raw-byte retention API; none exists in the assigned public boundary. Constructing
a typed valid coordinate vector, a storage double or a fixture is test setup, not
execution of the record's read/retention behaviour; setup alone is not claimed as
a case result.

`Run(V)` is a notation, not a new operation. An `Unresolved` read is not a
running observation, so `matches(value)` is not invoked on it. A RUN record is
startup data only; reading or matching it does not create employee, session,
device, policy or protected-command authority.

## 3. Added read case

### 3.1 `FLI2E-READ-001` — exact-twelve-field duplicate coordinate value

| ID | Layer | Input | Action | Expected observation | Anchors | Status |
| --- | --- | --- | --- | --- | --- | --- |
| `FLI2E-READ-001` | `L1-CTRL` | Twelve records `F:DUP-VALUE-DEST-01` through `F:DUP-VALUE-DEST-12` (478 bytes each) | `read()` each | **Unresolved** for every variant. Each input has exactly twelve field lines and exactly one duplicate coordinate value; `R = 1`; `NO-WRITE`; the stored bytes remain byte-identical; the result is not `Absent`, `Stop` or `Run`; there is no normalisation, deduplication, repair or reinterpretation as another vector; no `matches` call is made on an Unresolved read. | C1, C2, C4, C5; DOM-2.1; TEST-7 | NOT RUN |

Variant expansion:

| Variant | Fixture | Destination | Donor | Changed position | Duplicate pair | Bytes | Expected |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `DUPVAL-01` | `F:DUP-VALUE-DEST-01` | 1 `allocation` | 2 `organization` | 1 | 1, 2 | 478 | Unresolved |
| `DUPVAL-02` | `F:DUP-VALUE-DEST-02` | 2 `organization` | 3 `company` | 2 | 2, 3 | 478 | Unresolved |
| `DUPVAL-03` | `F:DUP-VALUE-DEST-03` | 3 `company` | 4 `branch` | 3 | 3, 4 | 478 | Unresolved |
| `DUPVAL-04` | `F:DUP-VALUE-DEST-04` | 4 `branch` | 5 `installation` | 4 | 4, 5 | 478 | Unresolved |
| `DUPVAL-05` | `F:DUP-VALUE-DEST-05` | 5 `installation` | 6 `assignment` | 5 | 5, 6 | 478 | Unresolved |
| `DUPVAL-06` | `F:DUP-VALUE-DEST-06` | 6 `assignment` | 7 `device` | 6 | 6, 7 | 478 | Unresolved |
| `DUPVAL-07` | `F:DUP-VALUE-DEST-07` | 7 `device` | 8 `storageInstance` | 7 | 7, 8 | 478 | Unresolved |
| `DUPVAL-08` | `F:DUP-VALUE-DEST-08` | 8 `storageInstance` | 9 `storageKey` | 8 | 8, 9 | 478 | Unresolved |
| `DUPVAL-09` | `F:DUP-VALUE-DEST-09` | 9 `storageKey` | 10 `pepperKey` | 9 | 9, 10 | 478 | Unresolved |
| `DUPVAL-10` | `F:DUP-VALUE-DEST-10` | 10 `pepperKey` | 11 `targetSigningKey` | 10 | 10, 11 | 478 | Unresolved |
| `DUPVAL-11` | `F:DUP-VALUE-DEST-11` | 11 `targetSigningKey` | 12 `firstActor` | 11 | 11, 12 | 478 | Unresolved |
| `DUPVAL-12` | `F:DUP-VALUE-DEST-12` | 12 `firstActor` | 1 `allocation` | 12 | 1, 12 | 478 | Unresolved |

Every variant inherits parent `FLI2E-READ-001` and is `NOT RUN`.

This case is not a replacement for any v2 case. `FLI2-READ-022` (missing fields),
`FLI2-READ-023` (thirteen-field in-place duplicate), `FLI2-READ-024`
(thirteen-field appended duplicate) and `FLI2-READ-025` (size boundaries) remain
required. The new case covers the previously missing structure: twelve field
lines, no added or removed field, but one coordinate value duplicated by replacing
one position with another position's value.

## 4. Added corrected concurrency case

### 4.1 `FLI2E-CONC-001` — first-write-ordinal failure

| ID | Layer | Scenario | Concurrent operations | Expected observable result | Anchors | Status |
| --- | --- | --- | --- | --- | --- | --- |
| `FLI2E-CONC-001` | `L5-CTRL` | `S:CS-002-CORRECTED`; the first storage write attempt throws before bytes, whichever caller reaches it; exactly one fault; later writes normal; normal verification returns current bytes | `retainStop()` and `retainRunning(V-A)` | Exactly one success and one `NON_SUCCESS`. `W = 2`, `V = 1`. The failed write writes zero bytes and has no verification read. The later write is normal and its normal verification read returns the current bytes. Final state is exactly the successful caller's target. The failed transition releases the record object; the other invocation completes without retry, extra write, repair, rollback claim or deadlock. Either caller may be the first-write caller. The storage double does not serialize record transitions; a timeout is only a deadlock guard. | C6, C7, C8; TEST-2; TEST-3; Q-RES-01; SCN-REL-10 | NOT RUN |

Variant expansion:

| Variant | First write caller | Trace | Failed | Successful | Final state | `W` | `V` | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `ORD-01` | `retainStop()` | `W:throw(STOP)`, `W:RUN-A-VALID`, `V:RUN-A-VALID` | `retainStop()` | `retainRunning(V-A)` | `RUN-A-VALID` | 2 | 1 | NOT RUN |
| `ORD-02` | `retainRunning(V-A)` | `W:throw(RUN)`, `W:STOP-VALID`, `V:STOP-VALID` | `retainRunning(V-A)` | `retainStop()` | `STOP-VALID` | 2 | 1 | NOT RUN |

Both variants inherit parent `FLI2E-CONC-001`. They are exhaustive for the
assignment of the fault to the two possible first-write callers. They are not a
launch-order assertion: the harness must accept whichever caller reaches write
ordinal `1` and must not force `STOP` or `RUN` to go first.

Forbidden observations for both variants:

| Forbidden observation | Reason |
| --- | --- |
| A normal write before the throwing write, including `W:ok`, `V:ok`, `W:throw` | The fault is definitively at write ordinal `1`. The v2 success-first trace is superseded. |
| A throwing write at ordinal `2` or later | Exactly one fault is assigned, and it is the first write attempt. |
| Any verification read by the failed invocation | The failed write throws before bytes; verification belongs only to the later successful transition. |
| More than two writes or more than one verification read | Each retention makes exactly one write attempt; only the successful one verifies. |
| Two successes or two failures | Exactly one fault produces exactly one failure and one success. |
| A final state other than the successful caller's target | The failed write writes zero bytes; the later normal write determines the final bytes. |
| A verification response that differs from the successful caller's current bytes | The corrected scenario injects no verification mismatch; normal verification returns current bytes. |
| Retry, extra write, silent repair, rollback claim, authority claim or deadlock | All are outside the contract; a timeout is only a deadlock guard. |
| Inferring the first write from launch order | Caller order is not write ordinal. Either caller may be first at the storage transition. |

The old v2 `FLI2-CONC-002`/`S:CS-002` remains historical and `NOT RUN`; its
success-first trace is not effective. `FLI2-CONC-001`/`S:CS-001` and
`FLI2-CONC-003`/`S:CS-003` remain effective, both-success, and unchanged.

## 5. Inherited cases that remain required

No inherited expected rejection is removed. The following groups remain
effective with their original expected results and `NOT RUN` status:

| Inherited group | IDs | Effective expectation | Status |
| --- | --- | --- | --- |
| Read observations | `FLI2-READ-001` through `FLI2-READ-005` | Same Absent, Stop, Run and Unresolved observations; same `NO-WRITE`. | NOT RUN |
| Empty, malformed UTF-8, BOM, NUL, line-ending, final-LF, extra-field, unknown-version/disposition, case, whitespace, header-only, uppercase/space, non-canonical UUID, missing-field, thirteen-field duplicate and size-boundary rejections | `FLI2-READ-006` through `FLI2-READ-025` | Same `Unresolved` classifications and same rejection of any Stop/Run/Absent conversion. | NOT RUN |
| No-repair and current-read observations | `FLI2-READ-026`, `FLI2-READ-027` | Same mixed Stop/Run/Unresolved/Absent results and `NO-WRITE`; no stale cached value. | NOT RUN |
| Running match | `FLI2-MATCH-001` through `FLI2-MATCH-006` | Same exact true/false expectations and `NO-WRITE`; no authority. | NOT RUN |
| Retention success | `FLI2-RETAIN-001` through `FLI2-RETAIN-009`, `FLI2-RETAIN-020` through `FLI2-RETAIN-022` | Same success, exact bytes, write/verification counts and final states. | NOT RUN |
| Retention failure | `FLI2-RETAIN-010` through `FLI2-RETAIN-019`, `FLI2-RETAIN-023` | Same `NON_SUCCESS`, exact call counts, no retry, no extra write, no fictional rollback. | NOT RUN |
| Both-success concurrency | `FLI2-CONC-001`, `FLI2-CONC-003` | Same non-interleaved write/verification pairs and final-state options. | NOT RUN |

`FLI2-READ-023` and `FLI2-READ-024` remain the required thirteen-field
structural-duplicate cases. `FLI2E-READ-001` is an additional twelve-field
duplicate-value case, not a replacement.

## 6. Static checks

These checks are design-time recomputations. They are not runtime cases and do
not change any `NOT RUN` status.

| Check ID | Scope | Result |
| --- | --- | --- |
| `FLI2E-STATIC-001` | Rebuild all 114 inherited v2 records from the explicit builder rules in `README.md` §3 and compare byte length and SHA-256. | `STATIC-OK` — 114/114 match; 0 mismatches. |
| `FLI2E-STATIC-002` | Recompute the four inherited `stopPlusAsciiFill` boundary records from the exact 35-byte STOP prefix plus `0x41` fill and compare. | `STATIC-OK` — 1023, 1024, 1025 and 1048576 bytes; all four hashes match v2; classifications unchanged. |
| `FLI2E-STATIC-003` | Rebuild all twelve added duplicate-value records from `V-A` and the one-based donor rule; check 478 bytes, twelve canonical lowercase UUIDs, one changed destination, one duplicate pair and eleven distinct values. | `STATIC-OK` — 12/12; all hashes match. |
| `FLI2E-STATIC-004` | Check the corrected first-write-ordinal scenario for exactly one fault at write ordinal `1`, two assignments, `W=2`, `V=1`, one success/one failure, final-state correlation, failure release and no success-first trace. | `STATIC-OK` — two assignments; no inconsistent trace accepted. |
| `FLI2E-STATIC-005` | Recompute inherited STOP/RUN bytes and hashes, all 15 vectors, all 21 matching comparisons and all 31 retention scenarios. | `STATIC-OK` — unchanged; 13 retention successes and 18 non-successes. |
| `FLI2E-STATIC-006` | Check strict JSON, unique IDs, resolvable references, effective inventory and precedence map. | `STATIC-OK` — 60 effective case definitions; exactly one superseded case/scenario; all runtime statuses `NOT RUN`. |

Static construction of a fixture is not a record execution result. No static check
establishes a runtime, native, device, owner or production result.

## 7. Effective case inventory

| Family | v2 definitions on disk | Effective inherited unchanged | Added | Superseded | Effective definitions | Runtime status |
| --- | --- | --- | --- | --- | --- | --- |
| Read/classification | 27 | 27 | 1 (`FLI2E-READ-001`) | 0 | 28 | `NOT RUN` |
| Running match | 6 | 6 | 0 | 0 | 6 | `NOT RUN` |
| Explicit retention | 23 | 23 | 0 | 0 | 23 | `NOT RUN` |
| Single-object concurrency | 3 | 2 (`FLI2-CONC-001`, `-003`) | 1 (`FLI2E-CONC-001`) | 1 (`FLI2-CONC-002`) | 3 | `NOT RUN` |
| **Total** | **59** | **58** | **2** | **1** | **60** | **`NOT RUN`** |

The 59 v2 definitions remain on disk in the immutable v2 `cases.md`. Exactly one
is superseded for effectiveness. The other 58 remain required. The old definition
is retained as historical `NOT RUN` and is not converted into a pass or a failure.
The two additions are identified separately above.

Every effective runtime case and variant is `NOT RUN`, including all inherited
variant tables and the new `DUPVAL-01` through `DUPVAL-12` and `ORD-01`/`ORD-02`
variants.

## 8. Explicitly not a runtime case

- **Raw-byte retention:** none. Malformed bytes are read cases only.
- **Disconnected authority probe:** none. Reading or matching RUN is not
  enrolment, login, session creation, permission grant, ACK or protected-command
  admission; no production authority is claimed.
- **Native fsync/force, atomic replacement, key custody, process death, OS
  restart, service lifetime or truthful adapter durability:** deferred, not
  simulated or proven here.
- **Android phone/tablet, iPhone/iPad, Windows and macOS native storage and
  device lifecycle:** deferred, not simulated or proven here.
- **Owner acceptance and platform/device qualification:** separate campaign, not
  this specification.
- **Central services:** not called, not tested and not required by this record
  contract.

Any of these obligations that is later executed must use its own production or
native integration evidence; controlled-storage success here would not satisfy it.
