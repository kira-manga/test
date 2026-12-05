# Foundation launch intent — v2 errata, v1

**Specification ID:** `E3-001-FLI-V2-ERRATA-V1`
**Directory:** `qa/pos/designs/foundation-launch-intent-v2-errata-v1/`
**Base specification:** `E3-001-FLI-V2` at
`6b6f9e2ba66ae62d986f619a276003a27dbca18e`, branch
`spec/e3-001-foundation-launch-intent-v2`
**Frozen:** 2026-11-07
**Runtime status:** **NOT RUN** for every inherited effective case and every
added runtime case and variant.

This is a requirements-only addendum. It does not report an application result,
an application test result, a native-storage qualification, an emulator,
simulator, physical-device or owner result, or production readiness. The static
checks in `coverage.md` are design-time recomputations, not runtime case results.

## 1. Purpose and effective contract

The effective contract is the immutable v2 specification at the base commit plus
only the corrections and additions in this addendum. The four v2 files
(`README.md`, `cases.md`, `fixtures.json`, `coverage.md`) are not edited,
regenerated or restated in full; they remain byte-identical at the base commit.

The addendum adds five bounded items:

| Item | Effect |
| --- | --- |
| `A1` | Twelve 478-byte, twelve-field RUN records with exactly one coordinate value duplicated by replacing one position with another position's value, plus a read case for the exact-twelve-field duplicate-UUID gap. |
| `A2` | A corrected first-write-ordinal concurrency failure that removes the v2 `CS-002` ambiguity. |
| `A3` | Complete byte-construction semantics for every v2 builder used by the frozen fixtures, plus the new builder. |
| `A4` | The `Run(V)` observational notation clarification. |
| `A5` | A corrected effective coverage map for duplicate-value distinctness and concurrency/failure coverage. |

No other behaviour is changed. A conflict not listed in section 2 is resolved in
favour of the v2 text.

## 2. Precedence map

### 2.1 Effective, superseded and added

| Effective item | v2 source | Addendum source | Effect |
| --- | --- | --- | --- |
| Exact-twelve-field duplicate-value rejection | No direct case; `FLI2-READ-023` and `FLI2-READ-024` are thirteen-field structural duplicates | `FLI2E-READ-001`; `F:DUP-VALUE-DEST-01` through `-12` | Added. The v2 missing-field and structural-duplicate cases remain required and unchanged. |
| First-write-ordinal concurrency failure | `FLI2-CONC-002`; `S:CS-002` | `FLI2E-CONC-001`; `S:CS-002-CORRECTED` | Supersedes only the `FLI2-CONC-002`/`CS-002` first-write-ordinal expectation. The old v2 definition stays historical and `NOT RUN`. |
| Builder semantics | Implicit in the v2 fixture content | Section 3 and `fixtures.json` `builderSemantics` | Explicit. No v2 length, hash or classification changes. |
| `Run(V)` notation | v2 `README.md` §2.3/§2.4 and case shorthand | Section 6 | Clarification only. No inherited case expectation changes. |
| Effective coverage map | v2 `coverage.md` §2 and §4 | `coverage.md` §2 | Corrects overstated distinctness/permutation and failure-release coverage. No inherited case expectation is weakened. |

### 2.2 Precedence rules

1. The v2 files are immutable historical input. They remain at the base commit
   and are not modified by this addendum.
2. Exactly one v2 runtime case and scenario is superseded: `FLI2-CONC-002` and
   `S:CS-002`, and only its first-write-ordinal failure expectation. The old case
   is retained as a historical, `NOT RUN` definition and is not an effective
   oracle. Its success-first trace is not effective.
3. Exactly two runtime cases are added: `FLI2E-READ-001` and
   `FLI2E-CONC-001`. No v2 case is replaced by the read addition.
4. `FLI2-CONC-001`/`S:CS-001` and `FLI2-CONC-003`/`S:CS-003` remain effective
   and unchanged. All v2 read, match and retention cases and their expected
   results remain effective and unchanged.
5. No inherited valid case and no inherited expected rejection is weakened. The
   only replacement makes the fault ordinal stricter: the injected fault is
   definitively the first storage write attempt, and the previously permitted
   success-first trace is forbidden.
6. No v2 record hash, record length, classification, matching expectation,
   retention outcome or call count is changed.

## 3. Byte-construction semantics

These rules define how a builder constructs exact input bytes. Input construction
is test setup; it is not an execution result of the record's `read()` or retention
behaviour.

### 3.1 Common grammar and indexing

- Records are strict UTF-8 without BOM, use LF (`0x0A`) line separators and end
  with exactly one final LF.
- The header is exactly `ukkera.local-master-launch/v1` (29 bytes), followed by
  one LF: 30 bytes.
- STOP is the header line plus `STOP` and one LF: 35 bytes.
- RUN is the header line, `RUN` and one LF (4 bytes), then exactly twelve field
  lines in the named order, each field value followed by one LF.
- Each RUN field value is exactly 36 ASCII bytes, so each field line is 37 bytes
  and the RUN payload is 444 bytes: `30 + 4 + 444 = 478`.
- Field indices are one-based. Index `1` is `allocation`, immediately after the
  `RUN` line. Index `12` is `firstActor`. There is no zero-based index.
- No builder adds a BOM, trims whitespace, normalises case, changes line endings,
  removes a final LF or appends bytes not stated in its rule.

| Index | Field |
| --- | --- |
| 1 | `allocation` |
| 2 | `organization` |
| 3 | `company` |
| 4 | `branch` |
| 5 | `installation` |
| 6 | `assignment` |
| 7 | `device` |
| 8 | `storageInstance` |
| 9 | `storageKey` |
| 10 | `pepperKey` |
| 11 | `targetSigningKey` |
| 12 | `firstActor` |

### 3.2 Builder registry

Every builder used by the frozen v2 fixtures is defined below.

| Builder | Arguments | Exact construction | Length used by v2 |
| --- | --- | --- | --- |
| `utf8` | `text` | Encode `text` as strict UTF-8. Add no BOM and perform no trimming, case or line-ending normalisation. | UTF-8 byte length of `text`. |
| `hex` | `hex` | Decode the even-length hexadecimal string to bytes. The empty string produces zero bytes. Add no prefix or suffix. | Half the hexadecimal length. |
| `stopReplaceLineEnding` | `separator` | Start with the exact 35-byte STOP record. Replace every LF byte (`0x0A`) in that record with the UTF-8 encoding of `separator`. STOP contains exactly two LFs. `\r\n` produces 37 bytes; `\r` produces 35 bytes. The replaced final LF remains the final byte; no additional separator is appended. | 37 or 35. |
| `runTransformField` | `baseVector`, `fieldIndex`, `transform` | Build the canonical 478-byte RUN for `baseVector`. At the one-based `fieldIndex`, transform only the 36-byte value, keeping exactly one LF after it. `uppercase` maps ASCII `a`–`f` to `A`–`F` and changes nothing else. `leadingSpace` prepends one `0x20`. `trailingSpace` appends one `0x20` after the value and before the LF. | 478 for uppercase; 479 for either space transform. |
| `runRemoveField` | `baseVector`, `fieldIndex` | Build the canonical RUN for `baseVector`. Remove the entire line at the one-based `fieldIndex`, including its LF. Keep the remaining eleven field lines in their original order and keep the final LF. | 441; eleven fields. |
| `runDuplicateField` | `baseVector`, `fieldIndex`, `placement` | Build the canonical RUN for `baseVector`. Let `L` be the entire line at the one-based `fieldIndex`: the 36-byte value plus its LF. `inPlace` inserts a copy of `L` immediately after `L`, shifting later fields right. `append` appends a copy of `L` after the twelfth field line, after the existing final LF. | 515; thirteen fields. |
| `runAppendField` | `baseVector`, `value` | Build the canonical RUN for `baseVector`. Append one new line containing the exact `value` string, with no validation, trimming or case change, followed by one LF. | `478 + UTF-8 length(value) + 1`; a 36-byte value gives 515. |
| `runInsertBlankLineAfterDisposition` | `baseVector` | Build the canonical RUN for `baseVector`. Insert exactly one LF immediately after the `RUN` disposition line, between the disposition LF and the first field line. The twelve field lines and the final LF are unchanged. | 479. |
| `runReplaceField` | `baseVector`, `fieldIndex`, `value` | Build the canonical RUN for `baseVector`. Replace the entire 36-byte value at the one-based `fieldIndex` with the exact `value` string, with no validation, trimming or case change, keeping exactly one LF after it. | `478 - 36 + UTF-8 length(value)`; twelve fields. |
| `stopPlusAsciiFill` | `targetBytes` | Start with the exact 35-byte STOP record. Append `targetBytes - 35` repetitions of byte `0x41` (ASCII `A`). Stop exactly at `targetBytes`. Do not append an LF after the fill and do not alter the STOP prefix. Requires `targetBytes >= 35`. The last byte is `0x41`, not `0x0A`. | `targetBytes`; 1023, 1024, 1025 or 1048576. |

Two details must not be generalised beyond the stated rules:

- `runDuplicateField` `append` and `inPlace` are byte-identical when
  `fieldIndex` is `12`, because the original line is already last. This is
  intentional and does not make the placements equivalent for other indices.
- `stopPlusAsciiFill` produces a record that begins with a valid STOP prefix but
  continues with non-LF bytes. It is one invalid record of `targetBytes`, not a
  STOP record plus a separately parsed tail.

### 3.3 `stopPlusAsciiFill` and inherited boundary recomputation

For the four inherited boundary records, the exact construction is:

```
STOP-VALID bytes (35) || 0x41 repeated (targetBytes - 35)
```

There is no final LF after the fill. The first 35 bytes remain exactly
`ukkera.local-master-launch/v1\nSTOP\n`. Recomputing from this explicit rule
reproduces every inherited boundary length and hash without changing any expected
classification:

| Record | Target bytes | Fill bytes | Length | SHA-256 | Classification |
| --- | --- | --- | --- | --- | --- |
| `SIZE-1023` | 1023 | 988 | 1023 | `f29127fb188172fc42a127008744c14cc4a1d8fd402c39c9fb809b7d819c086d` | `UNRESOLVED` |
| `SIZE-1024` | 1024 | 989 | 1024 | `2decd811cd276f6e29da2f802f11900eed01ca8430dcbcf4fb17355b2ed81789` | `UNRESOLVED` |
| `SIZE-1025` | 1025 | 990 | 1025 | `f33e443cf216649f6c61ff49a89b4aa0aad3baa007697721154adc63605df092` | `UNRESOLVED` |
| `SIZE-1MIB` | 1048576 | 1048541 | 1048576 | `453cd3e14b4a603bad65138bfe4f56ab5b5f560f5947437d36622898af022fc8` | `UNRESOLVED` |

The 1 MiB input is constructed by the builder; no enormous literal byte string is
embedded in the frozen files.

### 3.4 New builder for the duplicate-value records

`runReplaceFieldWithVectorField` is new in this addendum.

| Argument | Meaning |
| --- | --- |
| `baseVector` | The frozen coordinate vector, `V-A`. |
| `destinationFieldIndex` | One-based field position whose value is replaced. |
| `donorFieldIndex` | One-based field position in the same frozen base vector whose 36-byte value is used as the replacement. |

Exact construction: build the canonical 478-byte RUN for `baseVector`; read the
36-byte donor value at `donorFieldIndex` from that same frozen base vector and
replace the entire 36-byte value at `destinationFieldIndex` with it. Keep all
twelve field lines in order, keep exactly one LF after every field, add no field,
remove no field, and perform no trimming or normalisation. The donor line remains
present and unchanged. The output is 478 bytes.

The builder does not itself require the two indices to differ. The frozen
fixtures use distinct indices and distinct `V-A` values, so exactly one
destination changes and exactly one coordinate value is duplicated.

## 4. Twelve raw duplicate-value records

The twelve records are built from `V-A` with the deterministic donor rule

```
donor(d) = (d mod 12) + 1        for one-based destination d = 1..12
```

so `1 -> 2`, `2 -> 3`, ..., `11 -> 12`, `12 -> 1`. Each record keeps exactly
twelve field lines and 478 bytes; only the destination position changes, and its
new value duplicates the donor position's value.

| Record | Destination | Donor | Changed position | Duplicate positions | Bytes | SHA-256 |
| --- | --- | --- | --- | --- | --- | --- |
| `DUP-VALUE-DEST-01` | 1 `allocation` | 2 `organization` | 1 | 1, 2 | 478 | `09f54d69ef7edcae812d39bdbb6b05dd8e287241966da4fce511fe73a2c06e79` |
| `DUP-VALUE-DEST-02` | 2 `organization` | 3 `company` | 2 | 2, 3 | 478 | `3f6023108369299bb84afb3a03b2960212db9730d2f280063d13cd50deea4dbb` |
| `DUP-VALUE-DEST-03` | 3 `company` | 4 `branch` | 3 | 3, 4 | 478 | `0b12695eec911545e5537f8177a5c47e98f1f5901c1eb619f8911a9cbf406588` |
| `DUP-VALUE-DEST-04` | 4 `branch` | 5 `installation` | 4 | 4, 5 | 478 | `889c9557d54ca19e0d4711630cac29d540218c3166dd55fc5696b3de3e7006b2` |
| `DUP-VALUE-DEST-05` | 5 `installation` | 6 `assignment` | 5 | 5, 6 | 478 | `6e82d29074ae84fbce2929b95609037df77b0d86cc3e029d453c878a106bd85f` |
| `DUP-VALUE-DEST-06` | 6 `assignment` | 7 `device` | 6 | 6, 7 | 478 | `4d513a06cd7a1af25e7d005998dbfeadfe820b296832d0492e17a293aaa3d48f` |
| `DUP-VALUE-DEST-07` | 7 `device` | 8 `storageInstance` | 7 | 7, 8 | 478 | `28ad461afd407b88427e9dc66aa9ea3d8b58c41e6401765db51a7a05b58a9515` |
| `DUP-VALUE-DEST-08` | 8 `storageInstance` | 9 `storageKey` | 8 | 8, 9 | 478 | `491276fc3427fad70c87f7fcf397fc2639fe5bc3ccca38cad5816f8ec714c8d3` |
| `DUP-VALUE-DEST-09` | 9 `storageKey` | 10 `pepperKey` | 9 | 9, 10 | 478 | `32f949a12e89121a3c01c87e7851f7422e2ad84a04cf9edfb5fdd1ea50336895` |
| `DUP-VALUE-DEST-10` | 10 `pepperKey` | 11 `targetSigningKey` | 10 | 10, 11 | 478 | `1ffcc9389141b5eb7563b52e19801f9d57f5ad14c0c07f5ab130081bdf5b45ba` |
| `DUP-VALUE-DEST-11` | 11 `targetSigningKey` | 12 `firstActor` | 11 | 11, 12 | 478 | `245630b9ac26d1db97ac71a3b4b0f6092955cb61c313bfe456f22e3e3d0d8e4c` |
| `DUP-VALUE-DEST-12` | 12 `firstActor` | 1 `allocation` | 12 | 1, 12 | 478 | `ac15374569800b9280db9d3a693e7427b4e239f739f81cc059ae7e17d0673948` |

Every record has twelve canonical lowercase UUID field strings, one duplicated
value and eleven distinct values. A record with a duplicate is not a valid RUN
for any vector: it is not reinterpreted as a different vector, deduplicated,
repaired or normalised. Its expected observation is `Unresolved`, not `Absent`,
`Stop` or `Run`. The exact input construction is not a record execution result.

## 5. Corrected first-write-ordinal fault

The corrected scenario is `S:CS-002-CORRECTED`, effective case
`FLI2E-CONC-001`. It supersedes only the first-write-ordinal expectation of v2
`FLI2-CONC-002`/`S:CS-002`.

### 5.1 Contract

- One record object, two concurrent public invocations: `retainStop()` and
  `retainRunning(V-A)`.
- The storage double records calls, bytes and faults but does **not** supply
  record-transition serialization.
- There is exactly one injected fault: the **first storage write attempt**
  (write ordinal `1`), whichever caller reaches it. The fault occurs before any
  bytes for that write.
- The failed write writes zero bytes and has no verification read.
- The later, second write is normal and completes. Its normal verification read
  returns the current bytes, which are exactly that successful write's target.
  No verification mismatch is injected in this corrected scenario.
- The failed transition releases the record object. The other invocation
  completes without retry, extra write, repair, rollback claim or deadlock.
- A timeout is only a deadlock guard, never race coordination.

Caller order is not write ordinal. Either `retainStop()` or
`retainRunning(V-A)` may reach the first write; the harness must not force
`STOP` or `RUN` to be first.

### 5.2 Allowed observations

| Variant | First write caller | Trace | Failed | Successful | Final state |
| --- | --- | --- | --- | --- | --- |
| `ORD-01` | `retainStop()` | `W:throw(STOP)`, `W:RUN-A-VALID`, `V:RUN-A-VALID` | `retainStop()` | `retainRunning(V-A)` | `RUN-A-VALID` |
| `ORD-02` | `retainRunning(V-A)` | `W:throw(RUN)`, `W:STOP-VALID`, `V:STOP-VALID` | `retainRunning(V-A)` | `retainStop()` | `STOP-VALID` |

Both variants have exactly one success and one non-success; exactly two write
attempts and exactly one verification read. The final state is exactly the
successful caller's target, and the failed caller's write left zero bytes.

### 5.3 Forbidden observations

The following are inconsistent with the corrected contract and must fail the
case:

- any normal write before the throwing write, including v2's success-first
  pattern `W:ok`, `V:ok`, `W:throw`;
- a throwing write at ordinal 2 or later;
- any verification read by the failed invocation;
- more than two writes or more than one verification read;
- two successes or two failures;
- a final state other than the successful caller's target;
- a verification response that differs from the successful write's current
  bytes;
- retry, extra write, silent repair, claim of rollback, authority claim or
  deadlock;
- inferring the first write from launch order rather than from the actual first
  storage write attempt.

The old v2 `FLI2-CONC-002` and `S:CS-002` remain in the immutable v2 files as
historical, `NOT RUN` definitions. Their success-first trace is not effective.
`FLI2-CONC-001`/`S:CS-001` and `FLI2-CONC-003`/`S:CS-003` remain effective and
unchanged.

## 6. `Run(V)` notation and public boundary

The observable public boundary is:

- `read()` — observe the current storage record and classify it;
- `retainStop()` — explicitly persist STOP;
- `retainRunning(validated twelve-coordinate value)` — explicitly persist RUN for
  that value;
- exact `matches(value)` on a running observation.

`Run(V)` is observational shorthand for a `read()` result that is classified
`RUN` and whose twelve decoded coordinate field strings exactly equal vector
`V`'s twelve field strings in the named order. It is verifiable from the
classification plus `matches(V) = true`. It does not require, and must not be
read as, a coordinate getter, a value object, a raw-byte accessor or any other
new public API. If an implementation's read result internally carries the
decoded value, that is an implementation detail; the frozen observable contract
is the classification and exact match.

An `Unresolved` read is not a running observation, so `matches(value)` is not
invoked on it. A RUN record is startup data only. Reading or matching one does
not enrol a device, authenticate an employee, issue a session, grant a
permission, acknowledge work or admit a protected command, and it does not make
an employee/session/device/policy decision.

## 7. Coverage correction and effective inventory

The v2 coverage table overstates two points:

1. **Distinctness and permutations.** v2 `FLI2-READ-023` and
   `FLI2-READ-024` cover thirteen-field structural duplicates, not a 478-byte
   twelve-field RUN with a duplicate coordinate value. The row "Duplicate/missing
   fields in all positions and permutations" also implies broader permutation
   coverage than the two specified permutation cases. The effective map adds the
   twelve destination positions of `FLI2E-READ-001`, retains all v2
   missing-field and structural-duplicate cases, and claims only the specified
   full reversal and one two-position swap, not exhaustive `12!` permutations.
2. **Concurrency and failure release.** v2 `FLI2-CONC-002` says the first write
   throws but also lists a success-first trace. Its static "shape" check verified
   only two writes and one verification read, not the fault ordinal. The effective
   map supersedes that one expectation with `FLI2E-CONC-001`, which fixes the
   fault to write ordinal `1` and forbids the success-first trace. v2
   `FLI2-CONC-001` and `FLI2-CONC-003` remain unchanged. No cross-object,
   cross-process or crash atomicity is claimed.

The effective inventory is:

| Family | Inherited unchanged | Added | Superseded | Effective definitions | Status |
| --- | --- | --- | --- | --- | --- |
| Read/classification | 27 | 1 (`FLI2E-READ-001`) | 0 | 28 | `NOT RUN` |
| Running match | 6 | 0 | 0 | 6 | `NOT RUN` |
| Explicit retention | 23 | 0 | 0 | 23 | `NOT RUN` |
| Single-object concurrency | 2 (`FLI2-CONC-001`, `-003`) | 1 (`FLI2E-CONC-001`) | 1 (`FLI2-CONC-002`) | 3 | `NOT RUN` |
| **Total** | **58** | **2** | **1** | **60** | **`NOT RUN`** |

The 59 v2 definitions remain on disk in the frozen v2 files. One is superseded
for effectiveness; all other 58 remain required with their original expected
results. The old v2 definition is retained and is not converted into a pass or a
failure. `coverage.md` gives the exact requirement-to-case mapping and the static
verification record.

## 8. Status, limits and unresolved questions

- Every inherited effective runtime case and variant and every added runtime case
  and variant is **NOT RUN**. No case has been executed.
- Controlled storage cannot prove native force/fsync, replacement atomicity, key
  custody, crash or OS/service lifetime, or adapter truthfulness. A successful
  controlled-storage verification read is a shared policy observation, not proof
  that a native adapter forced bytes to disk.
- Android phone/tablet, iPhone/iPad, Windows and macOS native storage, device
  lifecycle and hardware/owner acceptance obligations remain separate and are
  **NOT RUN**. No central tests are defined or claimed.
- This addendum does not claim runtime pass, native pass, owner acceptance,
  E3-001 completion, product readiness, deployment or release.
- The v2 unresolved policy questions remain unresolved and are not answered here:
  additional UUID nil/version/variant rules; replacement-authorization policy;
  a public error taxonomy; cancellation semantics; cross-object, cross-process or
  crash-atomicity guarantees; read-caching internals; native adapter
  truthfulness; future compatible versions; and a valid 1024-byte record. The new
  duplicate-value case asserts exact string duplication only; it does not invent
  a nil/version/variant policy.
- Static fixture recomputation is not a production parser and does not prove that
  any implementation parses, classifies or stores these bytes correctly.
- No application source, implementation diff, implementation-derived test, build
  log or implementation review was used as a design input.

## 9. Files

This addendum consists only of:

- `README.md` — this contract, precedence map, builder semantics and correction
  rationale;
- `cases.md` — added cases, variants, effective inventory and status;
- `fixtures.json` — the twelve new records, corrected scenario, builder registry
  and static expectations;
- `coverage.md` — effective coverage, static verification record, limitations and
  deferral register.

Expectations are frozen at this version. A later correction requires a separately
versioned addendum and must not overwrite this version's expectations or the
immutable v2 files.
