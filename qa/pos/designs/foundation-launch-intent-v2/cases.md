# Launch-intent cases — frozen v2

**Specification:** `foundation-launch-intent-v2`
**Frozen:** 2026-11-07
**Runtime status:** every case and every variant is **NOT RUN**.

No case in this file has been executed. There is no application, native, device,
owner or production evidence here. Static fixture recomputation is recorded in
`coverage.md`; it is not a runtime result.

## 1. Conventions

| Term | Meaning |
| --- | --- |
| `F:<ID>` | A record in `fixtures.json` with the stated byte length and SHA-256. |
| `V:<ID>` | A typed twelve-coordinate vector in `fixtures.json`, in named order. |
| `S:<ID>` | A storage response, retention scenario or concurrency scenario in `fixtures.json`. |
| `R` | One `read()` observation of storage. |
| `W` | One retention write attempt. |
| `V` | One verification read made by a retention operation. |
| `NO-WRITE` | `W = 0`, no create/delete/repair call, and the stored bytes are unchanged. |
| `NON_SUCCESS` | A thrown error or otherwise non-success result. This is a test expectation, not a new public status. |
| `L1-CTRL` | Policy/grammar/matching/retention against the controlled storage double. |
| `L5-CTRL` | Single-object transition serialization against the controlled storage double. |

All malformed byte inputs below are supplied through `storage.read()`. No case
calls a raw-byte retention API; none exists in the assigned public boundary.
Constructing a typed valid coordinate vector, a storage double or a fixture is
test setup, not execution of the record's read/retention behaviour; setup alone
is not claimed as a case result.

## 2. Read cases

| ID | Layer | Input | Action | Expected observation | Anchors | Status |
| --- | --- | --- | --- | --- | --- | --- |
| `FLI2-READ-001` | `L1-CTRL` | Storage response `S:OBSERVED-MISSING` | `read()` | **Absent**. `R = 1`; `NO-WRITE`; no record is created. | C1, C4; ARCH-4.1; TEST-7; SCN-REL-04 | NOT RUN |
| `FLI2-READ-002` | `L1-CTRL` | `F:STOP-VALID` (35 bytes) | `read()` | **Stop**. `R = 1`; `NO-WRITE`; bytes unchanged. | C1, C2, C4; TECH-4; TEST-7 | NOT RUN |
| `FLI2-READ-003` | `L1-CTRL` | `F:RUN-A-VALID` (478 bytes) | `read()` | **Run(V-A)**; twelve fields in named order; `matches(V-A) = true`; `NO-WRITE`. | C1, C2, C3, C4; DOM-2.1; ARCH-4.1; SCN-REL-07 | NOT RUN |
| `FLI2-READ-004` | `L1-CTRL` | `F:RUN-B-REVERSED-VALID` (478 bytes) | `read()` | **Run(V-B-REVERSED)**; `matches(V-B-REVERSED) = true`; `matches(V-A) = false`; `NO-WRITE`. | C3; DOM-2.1 | NOT RUN |
| `FLI2-READ-005` | `L1-CTRL` | Storage read throws `S:THROW-READ` | `read()` | **Unresolved**, not Absent. `R = 1`; `NO-WRITE`. | C1, C4; DOM-5.4; TEST-7; SCN-REL-10 | NOT RUN |
| `FLI2-READ-006` | `L1-CTRL` | `F:EMPTY` (0 bytes) | `read()` | **Unresolved**, not Absent. `NO-WRITE`. | C1, C2, C4; TEST-7 | NOT RUN |
| `FLI2-READ-007` | `L1-CTRL` | Five malformed-UTF-8 records | `read()` each | **Unresolved** for each; none is Absent, Stop or Run. `NO-WRITE`. | C1, C2, C4; TECH-7.2; TEST-7 | NOT RUN |
| `FLI2-READ-008` | `L1-CTRL` | BOM, NUL and valid non-ASCII disposition records | `read()` each | **Unresolved** for each. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-009` | `L1-CTRL` | CRLF and CR-only records | `read()` each | **Unresolved** for each; LF-only is required. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-010` | `L1-CTRL` | STOP and RUN missing the final LF | `read()` each | **Unresolved** for each; the incomplete record is not Stop/Run. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-011` | `L1-CTRL` | STOP and RUN with an extra final LF | `read()` each | **Unresolved** for each; extra trailing bytes are not ignored. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-012` | `L1-CTRL` | Extra STOP field, extra RUN UUID and blank line | `read()` each | **Unresolved** for each; no extra/trailing field is accepted. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-013` | `L1-CTRL` | Unknown version `v0` and `v2` | `read()` each | **Unresolved** for each; no permissive unknown-version path. `NO-WRITE`. | C2, C4; DOM-10 | NOT RUN |
| `FLI2-READ-014` | `L1-CTRL` | Unknown dispositions `HALT` and `START` | `read()` each | **Unresolved** for each; no third disposition. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-015` | `L1-CTRL` | Header, STOP or RUN case changes | `read()` each | **Unresolved** for each; case is not normalised. `NO-WRITE`. | C2, C4; DOM-2.1 | NOT RUN |
| `FLI2-READ-016` | `L1-CTRL` | Header/disposition leading or trailing spaces | `read()` each | **Unresolved** for each; whitespace is not trimmed. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-017` | `L1-CTRL` | `F:HEADER-ONLY` (30 bytes) | `read()` | **Unresolved**; a header without disposition is not Stop/Run. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-018` | `L1-CTRL` | Twelve uppercase-UUID records, one field each | `read()` each | **Unresolved** for all twelve; uppercase is not canonical lowercase. `NO-WRITE`. | C2, C4; DOM-2.1 | NOT RUN |
| `FLI2-READ-019` | `L1-CTRL` | Twelve leading-space UUID records, one field each | `read()` each | **Unresolved** for all twelve; no trimming. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-020` | `L1-CTRL` | Twelve trailing-space UUID records, one field each | `read()` each | **Unresolved** for all twelve; no trailing-space tolerance. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-021` | `L1-CTRL` | Six non-canonical UUID forms | `read()` each | **Unresolved** for each: missing hyphen, braces, non-hex, 35 chars, 37 chars, tab. `NO-WRITE`. | C2, C4; DOM-2.1 | NOT RUN |
| `FLI2-READ-022` | `L1-CTRL` | Twelve RUN records each missing one field | `read()` each | **Unresolved** for all twelve; 11 fields is structurally incomplete. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-023` | `L1-CTRL` | Twelve RUN records with one field duplicated in place | `read()` each | **Unresolved** for all twelve; 13 fields and a duplicate UUID. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-024` | `L1-CTRL` | Two RUN records with a field duplicated at the end | `read()` each | **Unresolved** for both; appending a duplicate is not accepted. `NO-WRITE`. | C2, C4 | NOT RUN |
| `FLI2-READ-025` | `L1-CTRL` | Inputs of 1023, 1024, 1025 and 1 MiB bytes | `read()` each | **Unresolved** for all four. 1024 bytes is within the maximum but structurally invalid; 1025 and 1 MiB exceed it. None is Absent/Stop/Run. `NO-WRITE`. | C2, C4; TEST-7; TEST-9 | NOT RUN |
| `FLI2-READ-026` | `L1-CTRL` | `F:STOP-VALID`, `F:RUN-A-VALID`, `F:MISSING-FINAL-LF-STOP`, and observed missing | `read()` each; compare storage before/after | **Stop**, **Run(V-A)**, **Unresolved**, **Absent** respectively. Every read has `NO-WRITE`; invalid bytes remain byte-identical; no normalisation or repair. | C1, C4; TECH-7.2; TEST-7 | NOT RUN |
| `FLI2-READ-027` | `L1-CTRL` | Start `F:RUN-A-VALID`; replace with `F:RUN-B-REVERSED-VALID`; replace with `F:STOP-VALID` | `read()` after each replacement | **Run(V-A)**, **Run(V-B-REVERSED)**, **Stop** in that order. `NO-WRITE`; no stale cached value. | C1, C3, C4 | NOT RUN |

### 2.1 Read variant expansion

`FLI2-READ-007`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `UTF8-01` | `F:UTF8-LONE-CONT` | 35 | Unresolved |
| `UTF8-02` | `F:UTF8-TRUNCATED-3BYTE` | 35 | Unresolved |
| `UTF8-03` | `F:UTF8-OVERLONG` | 35 | Unresolved |
| `UTF8-04` | `F:UTF8-SURROGATE` | 35 | Unresolved |
| `UTF8-05` | `F:UTF8-FF` | 35 | Unresolved |

`FLI2-READ-008`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `BOM-01` | `F:BOM-PREFIX` | 38 | Unresolved |
| `NUL-01` | `F:NUL-IN-STOP` | 36 | Unresolved |
| `NUL-02` | `F:NUL-TRAILING` | 36 | Unresolved |
| `NONASCII-01` | `F:UTF8-VALID-NONASCII-STOP` | 36 | Unresolved |

`FLI2-READ-009`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `CRLF-01` | `F:CRLF` | 37 | Unresolved |
| `CR-01` | `F:CR-ONLY` | 35 | Unresolved |

`FLI2-READ-010`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `LF-STOP-01` | `F:MISSING-FINAL-LF-STOP` | 34 | Unresolved |
| `LF-RUN-01` | `F:MISSING-FINAL-LF-RUN` | 477 | Unresolved |

`FLI2-READ-011`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `EXTRA-LF-STOP-01` | `F:EXTRA-FINAL-LF-STOP` | 36 | Unresolved |
| `EXTRA-LF-RUN-01` | `F:EXTRA-FINAL-LF-RUN` | 479 | Unresolved |

`FLI2-READ-012`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `EXTRA-FIELD-01` | `F:EXTRA-FIELD-STOP` | 37 | Unresolved |
| `EXTRA-FIELD-02` | `F:EXTRA-UUID-RUN` | 515 | Unresolved |
| `EXTRA-FIELD-03` | `F:RUN-EXTRA-BLANK-LINE` | 479 | Unresolved |

`FLI2-READ-013`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `VERSION-01` | `F:UNKNOWN-VERSION-V0` | 35 | Unresolved |
| `VERSION-02` | `F:UNKNOWN-VERSION-V2` | 35 | Unresolved |

`FLI2-READ-014`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `DISPOSITION-01` | `F:UNKNOWN-DISPOSITION-HALT` | 35 | Unresolved |
| `DISPOSITION-02` | `F:UNKNOWN-DISPOSITION-START` | 36 | Unresolved |

`FLI2-READ-015`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `CASE-01` | `F:HEADER-UPPERCASE` | 35 | Unresolved |
| `CASE-02` | `F:STOP-LOWERCASE` | 35 | Unresolved |
| `CASE-03` | `F:RUN-LOWER-DISPOSITION` | 478 | Unresolved |

`FLI2-READ-016`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `WS-01` | `F:HEADER-TRAILING-SPACE` | 36 | Unresolved |
| `WS-02` | `F:HEADER-LEADING-SPACE` | 36 | Unresolved |
| `WS-03` | `F:STOP-TRAILING-SPACE` | 36 | Unresolved |
| `WS-04` | `F:STOP-LEADING-SPACE` | 36 | Unresolved |
| `WS-05` | `F:RUN-DISPOSITION-TRAILING-SPACE` | 479 | Unresolved |

`FLI2-READ-018` through `FLI2-READ-020` use one variant per coordinate position.
Every baseline coordinate contains at least one alphabetic hexadecimal digit, so
the uppercase change is a real byte change, not a no-op.

| Position | Uppercase fixture | Leading-space fixture | Trailing-space fixture |
| --- | --- | --- | --- |
| 01 allocation | `F:UUID-UPPER-01` (478) | `F:UUID-LEADING-SPACE-01` (479) | `F:UUID-TRAILING-SPACE-01` (479) |
| 02 organization | `F:UUID-UPPER-02` (478) | `F:UUID-LEADING-SPACE-02` (479) | `F:UUID-TRAILING-SPACE-02` (479) |
| 03 company | `F:UUID-UPPER-03` (478) | `F:UUID-LEADING-SPACE-03` (479) | `F:UUID-TRAILING-SPACE-03` (479) |
| 04 branch | `F:UUID-UPPER-04` (478) | `F:UUID-LEADING-SPACE-04` (479) | `F:UUID-TRAILING-SPACE-04` (479) |
| 05 installation | `F:UUID-UPPER-05` (478) | `F:UUID-LEADING-SPACE-05` (479) | `F:UUID-TRAILING-SPACE-05` (479) |
| 06 assignment | `F:UUID-UPPER-06` (478) | `F:UUID-LEADING-SPACE-06` (479) | `F:UUID-TRAILING-SPACE-06` (479) |
| 07 device | `F:UUID-UPPER-07` (478) | `F:UUID-LEADING-SPACE-07` (479) | `F:UUID-TRAILING-SPACE-07` (479) |
| 08 storage instance | `F:UUID-UPPER-08` (478) | `F:UUID-LEADING-SPACE-08` (479) | `F:UUID-TRAILING-SPACE-08` (479) |
| 09 storage key | `F:UUID-UPPER-09` (478) | `F:UUID-LEADING-SPACE-09` (479) | `F:UUID-TRAILING-SPACE-09` (479) |
| 10 pepper key | `F:UUID-UPPER-10` (478) | `F:UUID-LEADING-SPACE-10` (479) | `F:UUID-TRAILING-SPACE-10` (479) |
| 11 target signing key | `F:UUID-UPPER-11` (478) | `F:UUID-LEADING-SPACE-11` (479) | `F:UUID-TRAILING-SPACE-11` (479) |
| 12 first actor | `F:UUID-UPPER-12` (478) | `F:UUID-LEADING-SPACE-12` (479) | `F:UUID-TRAILING-SPACE-12` (479) |

All 36 records above are **Unresolved**; every variant inherits `NOT RUN`.

`FLI2-READ-021`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `NONCANON-01` | `F:UUID-MISSING-HYPHEN-01` | 477 | Unresolved |
| `NONCANON-02` | `F:UUID-BRACED-01` | 480 | Unresolved |
| `NONCANON-03` | `F:UUID-NONHEX-01` | 478 | Unresolved |
| `NONCANON-04` | `F:UUID-LEN35-01` | 477 | Unresolved |
| `NONCANON-05` | `F:UUID-LEN37-01` | 479 | Unresolved |
| `NONCANON-06` | `F:UUID-TAB-01` | 479 | Unresolved |

`FLI2-READ-022` and `FLI2-READ-023`:

| Position | Missing-field fixture (441 bytes) | In-place duplicate fixture (515 bytes) |
| --- | --- | --- |
| 01 allocation | `F:MISSING-FIELD-01` | `F:DUP-FIELD-INPLACE-01` |
| 02 organization | `F:MISSING-FIELD-02` | `F:DUP-FIELD-INPLACE-02` |
| 03 company | `F:MISSING-FIELD-03` | `F:DUP-FIELD-INPLACE-03` |
| 04 branch | `F:MISSING-FIELD-04` | `F:DUP-FIELD-INPLACE-04` |
| 05 installation | `F:MISSING-FIELD-05` | `F:DUP-FIELD-INPLACE-05` |
| 06 assignment | `F:MISSING-FIELD-06` | `F:DUP-FIELD-INPLACE-06` |
| 07 device | `F:MISSING-FIELD-07` | `F:DUP-FIELD-INPLACE-07` |
| 08 storage instance | `F:MISSING-FIELD-08` | `F:DUP-FIELD-INPLACE-08` |
| 09 storage key | `F:MISSING-FIELD-09` | `F:DUP-FIELD-INPLACE-09` |
| 10 pepper key | `F:MISSING-FIELD-10` | `F:DUP-FIELD-INPLACE-10` |
| 11 target signing key | `F:MISSING-FIELD-11` | `F:DUP-FIELD-INPLACE-11` |
| 12 first actor | `F:MISSING-FIELD-12` | `F:DUP-FIELD-INPLACE-12` |

All 24 records are **Unresolved**. Duplicate field 12 in place is necessarily
the same bytes as an appended final duplicate; that equivalence is deliberate
and does not change the classification. `FLI2-READ-024` adds appended duplicates
at positions 01 and 06 (`F:DUP-FIELD-APPEND-01`, `F:DUP-FIELD-APPEND-06`, both
515 bytes, Unresolved).

`FLI2-READ-025`:

| Variant | Fixture | Bytes | Expected |
| --- | --- | --- | --- |
| `SIZE-01` | `F:SIZE-1023` | 1023 | Unresolved |
| `SIZE-02` | `F:SIZE-1024` | 1024 | Unresolved |
| `SIZE-03` | `F:SIZE-1025` | 1025 | Unresolved |
| `SIZE-04` | `F:SIZE-1MIB` | 1048576 | Unresolved |

The 1024-byte input is not a valid record merely because it is at the maximum;
the fixed grammar permits only 35 or 478 bytes. The 1023-byte input is under the
maximum but has trailing structure that is not a field. The 1025-byte and 1 MiB
inputs exceed the maximum.

## 3. Running-match cases

A running read exposes the typed vector in the named order. Matching is exact:
no subset, prefix, reordering, case or whitespace equivalence.

| ID | Layer | Stored record | Match value | Action | Expected | Anchors | Status |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `FLI2-MATCH-001` | `L1-CTRL` | `F:RUN-A-VALID` | `V:V-A` | `read()`; `matches(V-A)` | **Run(V-A)**; `true`; `NO-WRITE`; no authority state is created. | C3, C4, C9; OWNER-MASTER; ARCH-4.1 | NOT RUN |
| `FLI2-MATCH-002` | `L1-CTRL` | `F:RUN-A-VALID` | Twelve one-field changes `V:V-DELTA-01..12` | `read()`; `matches(each)` | **Run(V-A)** for every read; `false` for all twelve changed vectors; `NO-WRITE`. | C3; DOM-2.1 | NOT RUN |
| `FLI2-MATCH-003` | `L1-CTRL` | `F:RUN-B-REVERSED-VALID` | `V:V-B-REVERSED`; `V:V-A` | `read()`; `matches(each)` | `true` for V-B-REVERSED; `false` for V-A; `NO-WRITE`. | C3 | NOT RUN |
| `FLI2-MATCH-004` | `L1-CTRL` | First `F:RUN-A-VALID`, then `F:RUN-B-REVERSED-VALID` | `V:V-A`; `V:V-B-REVERSED` | Read A; match A; read B; match B; match A again | `Run(A)`/true; `Run(B)`/true; false for A against B; `NO-WRITE`. | C3, C4 | NOT RUN |
| `FLI2-MATCH-005` | `L1-CTRL` | `F:RUN-A-VALID`; then `F:RUN-SWAP-01-12-VALID` | `V:V-PERMUTE-SWAP-01-12`; `V:V-A` | `read()` each; `matches(each)` | A record: swap false, A true. Swap record: swap true, A false. `NO-WRITE`. | C3; DOM-2.1 | NOT RUN |
| `FLI2-MATCH-006` | `L1-CTRL` | `F:RUN-A-VALID`, `F:RUN-B-REVERSED-VALID`, `F:RUN-A-VALID` | `V:V-A` after each read | Re-read and match after each storage change | true; false; true. Matching follows the current Running value; no cached grant. `NO-WRITE`. | C3, C4; OWNER-MASTER | NOT RUN |

### 3.1 One-coordinate delta expansion for `FLI2-MATCH-002`

| Variant | Match vector | Changed coordinate | Expected against stored V-A |
| --- | --- | --- | --- |
| `CHG-01` | `V:V-DELTA-01` | allocation | false |
| `CHG-02` | `V:V-DELTA-02` | organization | false |
| `CHG-03` | `V:V-DELTA-03` | company | false |
| `CHG-04` | `V:V-DELTA-04` | branch | false |
| `CHG-05` | `V:V-DELTA-05` | installation | false |
| `CHG-06` | `V:V-DELTA-06` | assignment | false |
| `CHG-07` | `V:V-DELTA-07` | device | false |
| `CHG-08` | `V:V-DELTA-08` | storage instance | false |
| `CHG-09` | `V:V-DELTA-09` | storage key | false |
| `CHG-10` | `V:V-DELTA-10` | pepper key | false |
| `CHG-11` | `V:V-DELTA-11` | target signing key | false |
| `CHG-12` | `V:V-DELTA-12` | first actor | false |

Each delta vector is otherwise identical to V-A and uses a distinct canonical
lowercase UUID. Reordering is separately represented by the full reversal
(V-B-REVERSED) and the two-position swap (V-PERMUTE-SWAP-01-12). Exhaustive
enumeration of all 12! permutations is not a meaningful oracle: every
permutation of distinct canonical fields is itself a valid RUN for its own
typed vector; the requirement is exact typed equality, not a canonical sort.

## 4. Retention cases

Success means a normal return after exactly one write attempt and one matching
verification read. `NON_SUCCESS` means a thrown error/non-success: no success
claim, no retry, no extra write, no fictional rollback. The storage double
records real calls; it does not serialise the record transition. A verification
response is an injected observation and may intentionally disagree with the
modeled post-write bytes; the operation must judge the read-back, not merely the
write return.

| ID | Layer | Scenario | Operation | Expected return | Storage/observation invariants | Anchors | Status |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `FLI2-RETAIN-001` | `L1-CTRL` | `S:RS-001` (absent) | `retainStop()` | Success | `W` exactly `F:STOP-VALID` (35); `V` exact STOP; final Stop; `W=1`, `V=1`; return only after verification. | C6; TECH-4; SCN-REL-07 | NOT RUN |
| `FLI2-RETAIN-002` | `L1-CTRL` | `S:RS-002` (existing RUN A) | `retainStop()` | Success | `W` exact STOP; `V` exact STOP; final Stop; old V-A no longer matches. | C6; ARCH-18.1; SCN-REL-07 | NOT RUN |
| `FLI2-RETAIN-003` | `L1-CTRL` | `S:RS-003` (existing STOP) | `retainStop()` | Success | Exact STOP rewritten; `V` exact STOP; final Stop; idempotent. | C6 | NOT RUN |
| `FLI2-RETAIN-004` | `L1-CTRL` | `S:RS-004`, `S:RS-010`, `S:RS-029` (invalid/oversize) | `retainStop()` | Success per variant | Exact STOP written and verified; final Stop. Explicit retention may replace invalid bytes; this is not read-time repair. | C4, C6 | NOT RUN |
| `FLI2-RETAIN-005` | `L1-CTRL` | `S:RS-005` (absent) | `retainRunning(V-A)` | Success | `W` exactly `F:RUN-A-VALID` (478); `V` exact RUN A; final Run A; `matches(V-A)` true; `W=1`, `V=1`. | C6; DOM-2.1 | NOT RUN |
| `FLI2-RETAIN-006` | `L1-CTRL` | `S:RS-006` (existing RUN A) | `retainRunning(V-B-REVERSED)` | Success | `W` exactly `F:RUN-B-REVERSED-VALID`; `V` exact B; final B; B true, A false. | C6 | NOT RUN |
| `FLI2-RETAIN-007` | `L1-CTRL` | `S:RS-007` (existing STOP) | `retainRunning(V-A)` | Success | Exact RUN A written and verified; final Run A. | C6 | NOT RUN |
| `FLI2-RETAIN-008` | `L1-CTRL` | `S:RS-008`, `S:RS-030`, `S:RS-031` (invalid/oversize) | `retainRunning(V-A)` | Success per variant | Exact RUN A written and verified; final Run A; explicit retention over invalid bytes. | C4, C6 | NOT RUN |
| `FLI2-RETAIN-009` | `L1-CTRL` | `S:RS-009` (existing RUN A) | `retainRunning(V-A)` | Success | Exact RUN A rewritten; `V` exact A; final A; idempotent. | C6 | NOT RUN |
| `FLI2-RETAIN-010` | `L1-CTRL` | `S:RS-011`, `S:RS-012` (write throws before bytes) | `retainStop()` / `retainRunning(V-A)` | `NON_SUCCESS` | `W=1`, `V=0`; old bytes remain (RUN A) or observed absent remains; no success, no retry, no extra write. | C6, C7; SCN-REL-10 | NOT RUN |
| `FLI2-RETAIN-011` | `L1-CTRL` | `S:RS-013` through `S:RS-018` (write throws after partial prefix) | `retainStop()` / `retainRunning(V-A)` | `NON_SUCCESS` | `W=1`, `V=0`; partial prefix may remain; a later read is Unresolved; no success, repair or retry. | C6, C7; TEST-7 | NOT RUN |
| `FLI2-RETAIN-012` | `L1-CTRL` | `S:RS-019`, `S:RS-020` (write throws after full bytes) | `retainStop()` / `retainRunning(V-A)` | `NON_SUCCESS` | `W=1`, `V=0`; full intended bytes may remain and a later read may see Stop/Run, but the operation must not report success. | C6, C7; SCN-REL-10 | NOT RUN |
| `FLI2-RETAIN-013` | `L1-CTRL` | `S:RS-021` (verification observed missing) | `retainStop()` | `NON_SUCCESS` | `W=1`, `V=1`; write returned normally but read-back is missing; no success, no re-write. | C6, C7 | NOT RUN |
| `FLI2-RETAIN-014` | `L1-CTRL` | `S:RS-022` (verification returns old RUN A) | `retainStop()` | `NON_SUCCESS` | `W=1`, `V=1`; read-back is the old vector, not intended STOP; no success, no retry/repair. | C6, C7 | NOT RUN |
| `FLI2-RETAIN-015` | `L1-CTRL` | `S:RS-023` (verification truncated) | `retainStop()` | `NON_SUCCESS` | `W=1`, `V=1`; read-back is `F:MISSING-FINAL-LF-STOP`; not success. | C6 | NOT RUN |
| `FLI2-RETAIN-016` | `L1-CTRL` | `S:RS-024` (verification other valid RUN) | `retainRunning(V-A)` | `NON_SUCCESS` | `W=1`, `V=1`; read-back is valid B, not intended A; not success; no re-write. | C6 | NOT RUN |
| `FLI2-RETAIN-017` | `L1-CTRL` | `S:RS-025` (verification throws) | `retainRunning(V-A)` | `NON_SUCCESS` | `W=1`, `V=1`; uncertain read-back; no success, no retry/extra write. | C6, C7; DOM-5.4 | NOT RUN |
| `FLI2-RETAIN-018` | `L1-CTRL` | `S:RS-026`, `S:RS-027`, `S:RS-028` (wrong disposition, oversize, case-corrupt) | `retainRunning(V-A)` | `NON_SUCCESS` per variant | `W=1`, `V=1`; read-back is not the intended exact bytes; no success or re-write. | C6 | NOT RUN |
| `FLI2-RETAIN-019` | `L1-CTRL` | Failure matrix `S:RS-011` through `S:RS-028` | All retention operations in those scenarios | `NON_SUCCESS` in every failure variant | Exactly one write attempt per operation; write failures `V=0`; verification failures `V=1`; no second write, no automatic retry, no silent repair, no fictional rollback; no enrollment/ACK/login. | C6, C7, C9; TEST-2; SCN-REL-10 | NOT RUN |
| `FLI2-RETAIN-020` | `L1-CTRL` | `S:RS-001` and `S:RS-005` | `retainStop()`; `retainRunning(V-A)` | Success only after verification | Event order is `W(intended)` then `V(intended)` then normal return; a normal write alone is not success; `W=1`, `V=1`. | C6 | NOT RUN |
| `FLI2-RETAIN-021` | `L1-CTRL` | `S:RS-001`, `S:RS-005`, `S:RS-006` | `retainStop()`; `retainRunning(V-A)`; `retainRunning(V-B-REVERSED)` | Success | Written bytes are byte-for-byte the corresponding fixture: 35-byte STOP or 478-byte RUN; no BOM, no case change, no trim, no extra final newline. | C2, C6; DOM-2.1 | NOT RUN |
| `FLI2-RETAIN-022` | `L1-CTRL` | `S:RS-010` (1024-byte invalid record) | `read()`, then `retainStop()`, then `read()` | First Unresolved; retention success; final Stop | Read does not repair; explicit retention writes and verifies exact STOP. | C4, C6 | NOT RUN |
| `FLI2-RETAIN-023` | `L1-CTRL` | `S:RS-011`, `S:RS-013`, `S:RS-014`, `S:RS-019`, `S:RS-022` | `retainStop()` with old RUN A and injected failure/mismatch | `NON_SUCCESS` every variant | A surviving old RUN is never reported as a successful STOP; a full STOP prefix that survives a thrown write is still not success; no rollback claim. | C6, C7; SCN-REL-10 | NOT RUN |

### 4.1 Retention variant expansion

| Parent | Variant | Scenario | Specific expectation |
| --- | --- | --- | --- |
| `FLI2-RETAIN-004` | `INV-01` | `S:RS-004` truncated STOP | Success, exact STOP |
| `FLI2-RETAIN-004` | `INV-02` | `S:RS-010` 1024-byte invalid | Success, exact STOP |
| `FLI2-RETAIN-004` | `INV-03` | `S:RS-029` 1 MiB invalid | Success, exact STOP |
| `FLI2-RETAIN-008` | `INV-04` | `S:RS-008` 1024-byte invalid | Success, exact RUN A |
| `FLI2-RETAIN-008` | `INV-05` | `S:RS-030` 1 MiB invalid | Success, exact RUN A |
| `FLI2-RETAIN-008` | `INV-06` | `S:RS-031` truncated STOP | Success, exact RUN A |
| `FLI2-RETAIN-010` | `WF-01` | `S:RS-011` STOP write throws before bytes | Non-success; old RUN A; no verification |
| `FLI2-RETAIN-010` | `WF-02` | `S:RS-012` RUN write throws before bytes | Non-success; observed absent remains; no verification |
| `FLI2-RETAIN-011` | `WF-03` | `S:RS-013` STOP after header (30) | Non-success; partial header remains; no verification |
| `FLI2-RETAIN-011` | `WF-04` | `S:RS-014` STOP after `STO` (33) | Non-success; partial remains; no verification |
| `FLI2-RETAIN-011` | `WF-05` | `S:RS-015` RUN after header (30) | Non-success; partial remains; no verification |
| `FLI2-RETAIN-011` | `WF-06` | `S:RS-016` RUN after disposition (34) | Non-success; partial remains; no verification |
| `FLI2-RETAIN-011` | `WF-07` | `S:RS-017` RUN after first 8 UUID chars (42) | Non-success; partial remains; no verification |
| `FLI2-RETAIN-011` | `WF-08` | `S:RS-018` RUN after first full field (71) | Non-success; partial remains; no verification |
| `FLI2-RETAIN-012` | `WF-09` | `S:RS-019` STOP after full bytes | Non-success; STOP bytes may remain; no verification |
| `FLI2-RETAIN-012` | `WF-10` | `S:RS-020` RUN after full bytes | Non-success; RUN A bytes may remain; no verification |
| `FLI2-RETAIN-018` | `VF-01` | `S:RS-026` verification returns STOP for RUN A | Non-success |
| `FLI2-RETAIN-018` | `VF-02` | `S:RS-027` verification returns 1 MiB | Non-success |
| `FLI2-RETAIN-018` | `VF-03` | `S:RS-028` verification returns uppercase-corrupt RUN | Non-success |

Every variant above is **NOT RUN**.

## 5. Single-object concurrency cases

The storage double records real `W`/`V` events, returns bytes or throws, and may
delay a call. It does not acquire the record-object transition lock and does not
enforce serialization itself. Both public invocations are started concurrently;
either serial order is allowed. A timeout is used only as a deadlock guard, never
as race coordination.

| ID | Layer | Scenario | Concurrent operations | Expected observable result | Anchors | Status |
| --- | --- | --- | --- | --- | --- | --- |
| `FLI2-CONC-001` | `L5-CTRL` | `S:CS-001` | `retainStop()` and `retainRunning(V-A)` | Both succeed. Exactly two `W` and two `V`; events form two complete non-interleaved pairs, `[W(STOP),V(STOP),W(A),V(A)]` or the reverse. Final state is the last completed pair: exactly `STOP-VALID` or `RUN-A-VALID`. No lost update, no interleaving. | C8; TEST-3; Q-RES-01 | NOT RUN |
| `FLI2-CONC-002` | `L5-CTRL` | `S:CS-002`; the first write call throws before bytes | `retainStop()` and `retainRunning(V-A)` | Exactly one success and one non-success. `W=2`, `V=1`; events are sequential failure/write then success/write+verify, in either order. Final state is the successful operation's target: exactly `STOP-VALID` or `RUN-A-VALID`, depending on which invocation received the failing write. The failed operation releases the object; the other completes without retry or deadlock. | C7, C8; Q-RES-01 | NOT RUN |
| `FLI2-CONC-003` | `L5-CTRL` | `S:CS-003` | `retainRunning(V-A)` and `retainRunning(V-B-REVERSED)` | Both succeed. Two complete non-interleaved `W`/`V` pairs in either serial order; final state is the last completed write, exactly `RUN-A-VALID` or `RUN-B-REVERSED-VALID`; matching reflects the final vector. | C8; Q-RES-01 | NOT RUN |

No case asserts cross-object, cross-process or crash atomicity. Those are
separate native/integration qualifications, not consequences of the shared
record object.

## 6. Explicitly not a runtime case

- **Raw-byte retention:** none. Malformed bytes are read cases only.
- **Disconnected authority probe:** none. Reading RUN is not an enrolment, login,
  grant, ACK or protected-command probe; no production authority is claimed.
- **Native fsync/force/atomic replacement/key custody/process death/OS restart/
  service lifetime:** deferred, not simulated here.
- **Android/iOS/iPad/Windows/macOS native storage:** deferred, not simulated here.
- **Owner acceptance and platform/device qualification:** separate campaign, not
  this specification.

Any of these obligations that is later executed must use its own production or
native integration evidence; controlled-storage success here would not satisfy it.
