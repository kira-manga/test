# Coverage and verification record — foundation-launch-intent-v2

**Specification:** `foundation-launch-intent-v2`
**Frozen:** 2026-11-07
**Runtime status:** **NOT RUN** for every case. Static work in §4 is not a
runtime result and does not change that status.

## 1. Contract clause mapping

Clause codes used by `cases.md`:

| Code | Frozen contract clause |
| --- | --- |
| `C1` | §2.1 absent/Unresolved/compatible classification |
| `C2` | §2.2 exact compatible STOP/RUN grammar |
| `C3` | §2.3 running match |
| `C4` | §2.4 read-only observation |
| `C5` | §2.1/§2.2 invalid data never becomes STOP, RUN or Absent |
| `C6` | §2.5 explicit retention and exact read-back |
| `C7` | §2.5 failure, uncertainty and no fictional rollback |
| `C8` | §2.6 single-object serialization |
| `C9` | §2.7/§2.8 limits, authority boundary and unresolved policy |

| Requirement | Observable expectation | Cases | Fixture/scenario anchors | Layer | Status |
| --- | --- | --- | --- | --- | --- |
| C1.1 | Only observed missing storage is Absent. | `FLI2-READ-001` | `S:OBSERVED-MISSING` | `L1-CTRL` | NOT RUN |
| C1.2 | Exception, partial, corrupt or unproved record is Unresolved, not Absent. | `FLI2-READ-005`, `FLI2-READ-006`–`FLI2-READ-025`, `FLI2-READ-026` | `S:THROW-READ`, malformed records | `L1-CTRL` | NOT RUN |
| C1.3 | Invalid data never becomes STOP or RUN. | `FLI2-READ-006`–`FLI2-READ-025`, `FLI2-READ-026` | malformed records | `L1-CTRL` | NOT RUN |
| C1.4 | No fallback branch for an incompatible record. | `FLI2-READ-006`–`FLI2-READ-025` | malformed records | `L1-CTRL` | NOT RUN |
| C2.1 | Strict UTF-8; BOM and malformed sequences are incompatible. | `FLI2-READ-007`, `FLI2-READ-008` | UTF-8 and BOM records | `L1-CTRL` | NOT RUN |
| C2.2 | At most 1024 bytes; 1024 is a limit, not a valid-record allowance. | `FLI2-READ-025` | `F:SIZE-1023` … `F:SIZE-1MIB` | `L1-CTRL` | NOT RUN |
| C2.3 | First line is exactly the v1 header. | `FLI2-READ-013`, `FLI2-READ-015`–`FLI2-READ-017` | version/case/header records | `L1-CTRL` | NOT RUN |
| C2.4 | LF separators and a required final LF. | `FLI2-READ-009`–`FLI2-READ-011` | CRLF/CR/missing/extra LF records | `L1-CTRL` | NOT RUN |
| C2.5 | STOP is exactly 35 bytes. | `FLI2-READ-002`, `FLI2-RETAIN-001`–`FLI2-RETAIN-004`, `FLI2-RETAIN-021` | `F:STOP-VALID` | `L1-CTRL` | NOT RUN |
| C2.6 | RUN is exactly 478 bytes with twelve distinct canonical lowercase UUIDs in named order. | `FLI2-READ-003`, `FLI2-READ-004`, `FLI2-READ-018`–`FLI2-READ-024`, `FLI2-RETAIN-005`–`FLI2-RETAIN-009`, `FLI2-RETAIN-021` | V-A, V-B, V-DELTA vectors | `L1-CTRL` | NOT RUN |
| C2.7 | No trimming, normalisation, extra field, missing field, duplicate field or unknown version/disposition. | `FLI2-READ-012`–`FLI2-READ-025` | malformed records | `L1-CTRL` | NOT RUN |
| C3.1 | Running read exposes the twelve coordinates in named order. | `FLI2-READ-003`, `FLI2-READ-004` | V-A, V-B | `L1-CTRL` | NOT RUN |
| C3.2 | `matches(value)` is true only when all twelve coordinates match. | `FLI2-MATCH-001`–`FLI2-MATCH-006` | V-A, V-B, swap, deltas | `L1-CTRL` | NOT RUN |
| C3.3 | Changing any one coordinate makes the match false. | `FLI2-MATCH-002` | `V-DELTA-01`–`V-DELTA-12` | `L1-CTRL` | NOT RUN |
| C3.4 | Matching RUN data creates no authority. | `FLI2-MATCH-001`, `FLI2-MATCH-006`; boundary register §6 | V-A | `L1-CTRL` | NOT RUN |
| C4.1 | `read()` does not write, repair, create, delete or normalise. | `FLI2-READ-001`–`FLI2-READ-004`, `FLI2-READ-026`, `FLI2-READ-027` | all read fixtures | `L1-CTRL` | NOT RUN |
| C4.2 | Malformed bytes enter only through `storage.read()`; no raw retention API. | `FLI2-READ-006`–`FLI2-READ-025`; boundary register §6 | malformed records | `L1-CTRL` | NOT RUN |
| C5.1 | Invalid bytes are not converted to STOP or RUN. | all malformed `FLI2-READ-*` cases | malformed records | `L1-CTRL` | NOT RUN |
| C5.2 | Invalid bytes are not converted to Absent. | `FLI2-READ-005`–`FLI2-READ-025` | exception and malformed records | `L1-CTRL` | NOT RUN |
| C6.1 | `retainStop()` writes the exact 35-byte STOP. | `FLI2-RETAIN-001`–`FLI2-RETAIN-004`, `FLI2-RETAIN-021`, `FLI2-RETAIN-022` | `F:STOP-VALID` | `L1-CTRL` | NOT RUN |
| C6.2 | `retainRunning(value)` writes the exact 478-byte RUN for the validated value. | `FLI2-RETAIN-005`–`FLI2-RETAIN-009`, `FLI2-RETAIN-021`, `FLI2-RETAIN-022` | `F:RUN-A-VALID`, `F:RUN-B-REVERSED-VALID` | `L1-CTRL` | NOT RUN |
| C6.3 | Success requires write persistence and exact verification read-back. | `FLI2-RETAIN-001`–`FLI2-RETAIN-009`, `FLI2-RETAIN-020` | success scenarios | `L1-CTRL` | NOT RUN |
| C6.4 | Mismatch, missing read-back, exception or uncertain storage is non-success. | `FLI2-RETAIN-010`–`FLI2-RETAIN-019` | failure scenarios | `L1-CTRL` | NOT RUN |
| C6.5 | No raw-byte retention API or invented wrapper. | boundary register §6 | — | — | NOT RUN |
| C7.1 | Failed persistence may leave any bytes and promises no survival. | `FLI2-RETAIN-010`–`FLI2-RETAIN-012`, `FLI2-RETAIN-023` | write-failure scenarios | `L1-CTRL` | NOT RUN |
| C7.2 | A surviving old RUN is not a successful STOP; no silent repair or rollback. | `FLI2-RETAIN-019`, `FLI2-RETAIN-023` | failure matrix | `L1-CTRL` | NOT RUN |
| C7.3 | No automatic retry, extra write, enrolment, ACK or login after failure. | `FLI2-RETAIN-019`, `FLI2-CONC-002` | failure matrix, CS-002 | `L1-CTRL`, `L5-CTRL` | NOT RUN |
| C8.1 | Write and verification are one serialized observable transition per record object. | `FLI2-CONC-001`–`FLI2-CONC-003` | CS-001–CS-003 | `L5-CTRL` | NOT RUN |
| C8.2 | Concurrent invocations may wait/overlap; failure releases the object. | `FLI2-CONC-001`, `FLI2-CONC-002` | CS-001, CS-002 | `L5-CTRL` | NOT RUN |
| C8.3 | No cross-process/cross-object atomicity; the storage double does not supply serialization. | `FLI2-CONC-001`–`FLI2-CONC-003`; harness constraints | CS-001–CS-003 | `L5-CTRL` | NOT RUN |
| C9.1 | Controlled storage cannot prove fsync, native replacement, key custody, process death, restart or service lifetime. | all cases; §7 deferral register | controlled storage | `L1-CTRL`, `L5-CTRL` | NOT RUN |
| C9.2 | RUN is startup data only; no authority is granted. | `FLI2-MATCH-001`, `FLI2-MATCH-006`; §6 boundary | V-A | `L1-CTRL` | NOT RUN |
| C9.3 | Nil/version/variant, replacement-authorization, error-taxonomy and cancellation policy remain unresolved. | §5 ambiguity register | — | — | NOT RUN |

## 2. Required coverage checklist

| Required coverage | Cases / evidence | Status |
| --- | --- | --- |
| Absent versus uncertain/present-corrupt | `FLI2-READ-001`, `FLI2-READ-005`, `FLI2-READ-026`; failure matrix `FLI2-RETAIN-019` | NOT RUN |
| Read-only observations | `FLI2-READ-001`–`FLI2-READ-004`, `FLI2-READ-026` | NOT RUN |
| Exact 35-byte STOP and 478-byte RUN | §4 static record verification; `FLI2-READ-002`, `FLI2-READ-003`, `FLI2-RETAIN-001`, `FLI2-RETAIN-005` | NOT RUN |
| Strict V1 LF-only UTF-8 and byte-size limit | `FLI2-READ-007`–`FLI2-READ-017`, `FLI2-READ-025` | NOT RUN |
| Malformed UTF-8 variants | `FLI2-READ-007` (`UTF8-01`–`UTF8-05`) | NOT RUN |
| BOM/NUL/CRLF | `FLI2-READ-008`, `FLI2-READ-009` | NOT RUN |
| Case/whitespace/missing/final/extra fields | `FLI2-READ-010`–`FLI2-READ-024` | NOT RUN |
| Unknown version/disposition | `FLI2-READ-013`, `FLI2-READ-014` | NOT RUN |
| Empty and 1023/1024/1025/1 MiB inputs | `FLI2-READ-006`, `FLI2-READ-025` | NOT RUN |
| All twelve coordinate positions changed separately | `FLI2-MATCH-002`, variants `CHG-01`–`CHG-12` | NOT RUN |
| Duplicate/missing fields in all positions and permutations | `FLI2-READ-022`, `FLI2-READ-023`, `FLI2-READ-024`; permutations `FLI2-MATCH-004`, `FLI2-MATCH-005` | NOT RUN |
| Typed `retainStop`/`retainRunning` exact bytes | `FLI2-RETAIN-001`–`FLI2-RETAIN-009`, `FLI2-RETAIN-021` | NOT RUN |
| Normal return only after write and matching read-back | `FLI2-RETAIN-020` | NOT RUN |
| Write throws before/after partial bytes | `FLI2-RETAIN-010`–`FLI2-RETAIN-012`, variants `WF-01`–`WF-10` | NOT RUN |
| Verification missing/old/truncated/other valid vector/exception | `FLI2-RETAIN-013`–`FLI2-RETAIN-018`, variants `VF-01`–`VF-03` | NOT RUN |
| No extra writes, automatic retry or fictional rollback | `FLI2-RETAIN-019`, `FLI2-RETAIN-023` | NOT RUN |
| Single-object write+verification serialization and release after failure | `FLI2-CONC-001`–`FLI2-CONC-003` | NOT RUN |
| Malformed raw bytes only via `storage.read`; no `retainRaw` | `FLI2-READ-006`–`FLI2-READ-025`; boundary register §6 | NOT RUN |
| Disconnected authority probes are not production security coverage | boundary register §6; no runtime authority probe is defined | NOT RUN |
| Fake storage returns bytes/throws and records real calls; does not serialize | `FLI2-CONC-001`–`FLI2-CONC-003`; `fixtures.json` `harnessConstraints` | NOT RUN |
| Concurrency at observable storage transition; queued invocations; deadlock-guard timeouts only | `FLI2-CONC-001`–`FLI2-CONC-003` | NOT RUN |
| Controlled success cannot prove native force/fsync or truthful adapter durability | §7 deferral register | NOT RUN |
| All platforms required elsewhere | §7 deferral register | NOT RUN |
| Nil/version-bit/replacement-authorization questions left undefined | §5 ambiguity register | NOT RUN |

### 2.1 Case inventory

| Family | Stable case IDs |
| --- | --- |
| Read/classification | `FLI2-READ-001` through `FLI2-READ-027` |
| Running match | `FLI2-MATCH-001` through `FLI2-MATCH-006` |
| Explicit retention | `FLI2-RETAIN-001` through `FLI2-RETAIN-023` |
| Single-object concurrency | `FLI2-CONC-001` through `FLI2-CONC-003` |

The inventory is 27 read cases, 6 match cases, 23 retention cases and 3
concurrency cases: 59 case definitions in total. Every one is `NOT RUN`, and
every variant table inherits its parent's `NOT RUN` status.

## 3. Source, scenario and gate mapping

| Anchor | Relevant observable contribution | Case groups |
| --- | --- | --- |
| `ARCH-4.1` | Startup reads durable role, stop marker, handover/recovery state before admitting writes. | `FLI2-READ-001`–`FLI2-READ-004`; `FLI2-MATCH-001` |
| `ARCH-18.1` | Restart respects persisted stop/retired state and recoverable storage. | `FLI2-RETAIN-002`, `FLI2-RETAIN-012` |
| `ARCH-18.3` | Sealed/retiring old authority is a distinct controlled transition. | `FLI2-CONC-002`; §7 deferral |
| `ARCH-18.6` | Emergency recovery preserves evidence and does not invent missing results. | `FLI2-READ-005`; `FLI2-RETAIN-019` |
| `ARCH-19` | Durable commit and honest recovery coverage. | `FLI2-RETAIN-010`–`FLI2-RETAIN-019` |
| `DOM-2.1` | Canonical lower-case UUID domain identifiers. | `FLI2-READ-018`–`FLI2-READ-023`; `FLI2-MATCH-002` |
| `DOM-5.4` | Storage/protocol failure returns honest unknown/rejected boundary. | `FLI2-READ-005`; `FLI2-RETAIN-017` |
| `DOM-8` | Master assignment/lifecycle and persisted ownership checks. | `FLI2-READ-001`–`FLI2-READ-004`; `FLI2-RETAIN-002` |
| `DOM-10` | Versioned compatibility; no destructive recovery. | `FLI2-READ-013`; `FLI2-READ-025` |
| `TECH-3` | Protected storage survives approved restart and reports failure truthfully. | `FLI2-READ-001`–`FLI2-READ-005`; §7 |
| `TECH-4` | Restart role/stop/handover/storage-integrity checks. | `FLI2-READ-002`, `FLI2-RETAIN-001`–`FLI2-RETAIN-003` |
| `TECH-7.2` | Durability, I/O failure and corrupt-state recovery; no fabricated success. | `FLI2-READ-007`; `FLI2-RETAIN-010`–`FLI2-RETAIN-019` |
| `TEST-1` | Evidence states; unrun is distinct from pass. | all cases `NOT RUN` |
| `TEST-2` | Single writer, no fake success, durable results. | `FLI2-RETAIN-010`–`FLI2-RETAIN-019`; `FLI2-CONC-002` |
| `TEST-3` | L1/L2/L5 separation and real dependencies at the boundary. | §7 deferral; controlled-storage labels |
| `TEST-7` | Q-DB-02, Q-DB-03, Q-DB-04, Q-DB-06, Q-DB-08. | read-only, failure and no-repair cases |
| `TEST-9` | Q-SEC-01/Q-SEC-02 device/transport security. | boundary register §6; §7 deferral |
| `TEST-10` | Q-RES-01/Q-RES-02/Q-RES-07 races and recovery. | `FLI2-CONC-001`–`FLI2-CONC-003`; `FLI2-RETAIN-019` |
| `SCN-REL-04` | Master restarts after local commit; original result recovered. | `FLI2-READ-001`, `FLI2-READ-005`; §7 |
| `SCN-REL-05` | Interrupted handover before/after sealing. | `FLI2-CONC-002`; §7 |
| `SCN-REL-06` | Returning old master stays retired/isolated. | `FLI2-READ-004`; §7 |
| `SCN-REL-07` | Mobile master reopens only its still-active role. | `FLI2-READ-003`; `FLI2-RETAIN-001`–`FLI2-RETAIN-003` |
| `SCN-REL-10` | Disk-full/power interruption never reports false success. | `FLI2-READ-005`; `FLI2-RETAIN-010`–`FLI2-RETAIN-019` |
| `OWNER-MASTER` | Current Master authority is not inferred from client state or a prior grant. | `FLI2-MATCH-001`, `FLI2-MATCH-006`; §6 |
| `OWNER-DIRECTIVE` | Independent design, frozen expectations, actual evidence and central deferral. | all sections |
| `OWNER-DEVICE` | Deferred runtime testing is not a PASS. | all cases `NOT RUN`; §7 |
| `OWNER-ANDROID` | Genuine protected storage and truthful key-protection evidence. | §7 native deferral |

No original acceptance scenario is claimed executed. `SCN-REL-*` are cited as
requirement anchors, not as passing evidence for this record specification.

## 4. Static verification record

Static verification was performed on 2026-11-07 against the frozen files in this
directory only. It is independent fixture/grammar recomputation, not a production
parser and not a runtime test.

| Check | Result |
| --- | --- |
| Strict JSON parse with duplicate-key rejection | PASS — no duplicate keys in `fixtures.json` |
| Unique record IDs | PASS — 114 records, all IDs unique |
| Valid STOP length and hash | PASS — 35 bytes, SHA-256 `b30fe6082055f133f13286f1a14e0f7d046b9d3faedd4b1424abc932b012e00b` |
| Valid RUN A length and hash | PASS — 478 bytes, SHA-256 `c03808c224057ef34f31d5deb46e301a19d03a0b8b1196ccfb27740f1170ed7f` |
| Valid RUN B length and hash | PASS — 478 bytes, SHA-256 `0b334c87fb339d97767ad58a080f351ea3fdf0534b4220e0c57691393c67a827` |
| Valid RUN swap length and hash | PASS — 478 bytes, SHA-256 `04d91d0952ef22fd14b3a945c800d8e565959db2469fd89b2fe337692ccc577b` |
| Every record length/hash recomputed from its described bytes/builder | PASS — 114/114, zero mismatches |
| Eleven encoding/structure records (five malformed UTF-8, BOM, two NUL, CRLF/CR, one valid non-ASCII disposition) | PASS — all reconstructed and frozen as Unresolved |
| 1023/1024/1025/1 MiB boundary inputs | PASS — lengths 1023, 1024, 1025 and 1048576; all frozen as Unresolved |
| Valid coordinate vectors | PASS — 15 vectors, each exactly 12 named fields in the contract order |
| Vector distinctness and canonical lowercase UUID form | PASS — 15/15 vectors have twelve distinct canonical lowercase UUIDs |
| Per-vector RUN record length/hash | PASS — 15/15 are 478 bytes with the listed SHA-256 |
| One-coordinate deltas | PASS — 12/12 differ from V-A at exactly the intended position and nowhere else |
| Uppercase-change reality | PASS — 12/12 changed coordinates contain at least one alphabetic hex digit, so uppercase changes bytes |
| Full-reversal and swap permutations | PASS — V-B-REVERSED is exactly reversed V-A; V-PERMUTE-SWAP-01-12 swaps only allocation and first actor |
| Matching expectations | PASS — 21 stored-record/vector comparisons recomputed; all true/false expectations consistent |
| Retention scenario consistency | PASS — 31 scenarios: 13 success, 18 non-success; write/verification call counts and final-state models consistent |
| Concurrency scenario shape | PASS — 3 scenarios use a storage double that does not serialize; successful pair patterns are non-interleaved; failure-release pattern has 2 writes and 1 verification read |
| Case IDs and statuses | PASS — 59 unique case definitions; every definition row is `NOT RUN` |
| Case-to-fixture/vector/scenario references | PASS — all `F:`, `V:` and `S:` references used by cases resolve |
| Required coverage presence | PASS — every item in §2 maps to at least one case or an explicit boundary/deferral entry |
| Public file list | PASS — this version contains only `README.md`, `cases.md`, `fixtures.json`, `coverage.md` |
| Unwanted baseline/history material | PASS — the focused branch is based on `origin/main` with no POS application baseline; no old v1, frozen, sealed or queue file is included or modified |
| Private paths, logs or execution attribution in public files | PASS — none present |

The static recomputation does not prove that any implementation parses or stores
these bytes. It only proves that the frozen fixtures are internally consistent
and that the cases reference them coherently. All runtime results remain
`NOT RUN`.

## 5. Unresolved ambiguities

The assigned behaviour-only contract does not answer these questions, and this
version does not invent an answer or a passing outcome:

1. **UUID nil/version/variant policy.** The compatible field is a canonical
   lowercase UUID string. Whether a later rule should reject nil, require a
   particular version, or restrict variant bits is not assigned. Fixtures use
   canonical lowercase strings; no case asserts a version/variant rule.
2. **Replacement authorization.** The RUN vector names target signing material
   and an assignment, but this record contract does not define who may retain a
   replacement RUN, what approval is required, or whether a new RUN supersedes a
   prior assignment. No case exercises replacement authority.
3. **Retention error taxonomy and cancellation.** The contract says a normal
   return is success and a thrown error is non-success. It does not define
   specific exception types or cancellation semantics for a suspended retention.
   Cases observe success/non-success only.
4. **Post-failure physical state.** A failed write may leave old bytes, a prefix
   or full intended bytes. Cases assert no success and no extra write; they do not
   assert a rollback that the contract explicitly does not promise.
5. **Cross-object and cross-process atomicity.** The shared object promises only
   single-object write/verification serialization. No case asserts a file lock,
   process boundary, process death or OS restart.
6. **Native adapter truthfulness.** A controlled adapter can return matching
   bytes while claiming a write succeeded. Detecting a false durability claim,
   fsync/force behaviour, atomic replacement or actual key custody requires
   separate native qualification.
7. **Read caching internals.** The contract requires observation of current
   storage. An implementation's internal cache mechanism is not specified; the
   observable requirement is that a read after an independent storage change
   reflects the new state.
8. **Future compatible versions.** Only `ukkera.local-master-launch/v1` is
   compatible here. A future version requires a new design; no permissive
   unknown-version acceptance is implied.
9. **1024-byte valid record.** Under the fixed grammar no valid record is 1024
   bytes; 1024 is only an upper bound. The boundary case input is deliberately
   invalid.

## 6. Authority boundary and non-runtime obligations

- **No disconnected authority probe is defined.** Reading RUN does not perform
  or prove enrolment, login, session creation, permission grant, ACK, protected
  command admission or replacement authorization. A controlled record read is
  startup data, not production security evidence.
- **No production coordinator/Master admission is tested.** Actual current
  employee/session/device/policy checks, protected command execution, revocation
  and protected reads require separate production integration tasks.
- **No native storage is qualified.** This version does not prove Android
  API 24+/31+, iPhone, iPad, Windows or macOS storage, keys, file locks, process
  lifetime, OS restart, power loss or service supervision.
- **No owner acceptance or E3-001 completion is claimed.** This is specification
  preparation only.

## 7. Deferred production, native and manual obligations

| Obligation | Why it is separate | Status |
| --- | --- | --- |
| Native durable write/read-back on Android API 24+ and API 31+ | Controlled storage cannot prove fsync/force, atomic replacement, key custody or OS lifecycle. | Deferred; not run |
| Native durable write/read-back on iPhone and iPad | Active-app/service lifetime and protected storage are platform facts. | Deferred; not run |
| Native durable write/read-back on Windows and macOS | Installed service, file identity, lock, ACL and forced-shutdown behaviour are platform facts. | Deferred; not run |
| Real coordinator/Master admission and protected-command enforcement | RUN is data; production authority requires the actual master/session/device/policy path. | Deferred; not run |
| Current permission/session revocation during protected operations | Separate Master-authority integration. | Deferred; not run |
| Process death, OS restart, power loss, service stop/restart | Controlled storage cannot reproduce these. | Deferred; not run |
| Key custody, protected key storage and truthful hardware evidence | Requires genuine platform key facilities and reviewed evidence. | Deferred; not run |
| Installed application, UI, device and peripheral workflows | Separate emulator/simulator/physical/owner campaign. | Deferred; not run |
| Owner acceptance and product readiness | Separate owner decision; not implied by this specification. | Deferred; not run |

All deferred items are **not run** and are not converted into a passing variant
by this specification. A later production/native task may wire the frozen cases to
real adapters without weakening their expectations; it must record its own
revision, environment and result.
