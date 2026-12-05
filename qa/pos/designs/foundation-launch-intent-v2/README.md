# Foundation launch intent — compatibility and retention, v2

**Specification ID:** `E3-001-FLI-V2`
**Directory:** `qa/pos/designs/foundation-launch-intent-v2/`
**Frozen:** 2026-11-07
**Runtime status:** **NOT RUN** for every case in `cases.md`.

This is a requirements-only specification. It does not report an implementation
result, an application test result, a native-storage qualification or owner
acceptance.

## 1. Purpose

Define the observable public behaviour of the single local launch-intent record
used at branch-master startup. The record exposes only:

- `read()` — observe the current storage record and classify it;
- `retainStop()` — explicitly persist the STOP record;
- `retainRunning(validated twelve-coordinate value)` — explicitly persist a RUN
  record for that value;
- exact matching of a running read against a validated twelve-coordinate value.

The specification covers compatible and incompatible record bytes, read-only
observation, explicit retention, failed persistence and single-object
serialization. It deliberately does not define how the record is used by master
bootstrap or how authority is granted.

A RUN record is **startup data only**. Reading one does not enroll a device,
authenticate an employee, issue a session, grant a permission, acknowledge work
or admit a protected command. The architectural authority boundary is reviewed
here; actual coordinator/Master admission and protected-command behaviour belong
to separate production-integration work.

## 2. Frozen behaviour contract

### 2.1 Absent, Unresolved and compatible states

1. **Absent** is only an observed missing storage record. The storage adapter
   must report observed absence explicitly; it must not report uncertainty as
   absence.
2. **Unresolved** is any storage exception, uncertain observation, partial or
   corrupt record, or bytes that are not exactly a compatible record. An
   exception is never converted into Absent, STOP or RUN.
3. A compatible record is exactly one of the two records in §2.2. Invalid data
   must not become STOP or RUN, and must not become Absent.
4. There is no fallback branch for an incomplete, unproved or malformed record.

### 2.2 Exact compatible records

The record is strict UTF-8 with no BOM, at most 1024 bytes, LF line separators
and a final LF.

**STOP** is exactly 35 bytes:

```
ukkera.local-master-launch/v1
STOP
```

**RUN** is exactly 478 bytes:

```
ukkera.local-master-launch/v1
RUN
<allocation>
<organization>
<company>
<branch>
<installation>
<assignment>
<device>
<storageInstance>
<storageKey>
<pepperKey>
<targetSigningKey>
<firstActor>
```

The twelve RUN fields are distinct canonical lowercase UUID strings in that
order. Each field is 36 characters; each field line is 37 bytes including LF.
The header is 29 bytes, the header line 30 bytes, the RUN disposition line 4
bytes, and the twelve field lines 444 bytes: `30 + 4 + 444 = 478`.

There is no trimming, case normalisation, whitespace normalisation, duplicate
acceptance, missing-field tolerance, extra-field tolerance, unknown-version
acceptance or missing-final-LF acceptance. CRLF and CR-only records are not
compatible.

### 2.3 Running match

A running read exposes the decoded twelve-coordinate value in the named order
above. `matches(value)` is true exactly when all twelve coordinates are equal.
Changing any one coordinate makes the match false. Matching does not create
authority; it is comparison of startup data only.

### 2.4 Read is observation-only

`read()` must not write, repair, create, delete or normalise a record. Reading an
absent record does not create one. Reading an invalid record leaves its bytes
invalid. Reading a valid record does not rewrite it. A read observes the current
storage state at the time of the call; no stale cached value may be presented as
the current record.

Malformed UTF-8, structural and identifier bytes enter only through
`storage.read()`. There is no raw-byte retention API and no invented wrapper for
malformed bytes.

### 2.5 Explicit retention

The only retention operations are `retainStop()` and
`retainRunning(validated twelve-coordinate value)`.

- `retainStop()` writes the exact 35-byte STOP record.
- `retainRunning(value)` writes the exact 478-byte RUN record for that value.
- Success requires the storage write to return normally and the immediately
  following verification read to return exactly the intended bytes.
- A read-back mismatch, a missing read-back, an exception or uncertain storage
  is a non-success. A normal return is the only success indication; a thrown
  error is non-success. No additional public status label is introduced.
- Each retention makes exactly one write attempt. There is no automatic retry,
  no extra write, no silent repair and no fictional rollback.
- A failed write may leave the old bytes, a partial prefix or the full intended
  bytes. The operation must not claim success or promise which physical bytes
  survived. A later read of an older RUN record is not a successful STOP.
- Explicit retention over an absent, invalid or incompatible record is allowed;
  the write and verification still must satisfy this clause. This is not a
  read-time repair.

### 2.6 Single-object serialization

For one record object, each retention's write and verification form one
serialized observable storage transition. Concurrent public invocations on that
object may wait or overlap, and each invocation must complete or fail. A failed
transition must release the object so a queued invocation can proceed. The
storage double records calls and faults but must not supply the serialization
being tested.

No cross-process or cross-object atomicity is promised by the shared object. A
native storage lock or file lock is a separate qualification, not a consequence
of this contract.

### 2.7 Limits of controlled storage

Controlled storage may model bytes, observed absence, exceptions and call
ordering. It cannot prove fsync or force-to-disk, native atomic replacement,
actual key custody, process death, OS restart, service lifetime or truthful
adapter behaviour. A successful controlled-storage verification read is a shared
policy observation; it is not proof that a native adapter forced bytes to disk.
An adapter that returns matching volatile bytes while claiming durability cannot
be detected by this layer.

### 2.8 Unresolved policy questions

The assigned requirements do not define, and this version does not invent:

- additional UUID nil/version/variant acceptance or rejection rules;
- replacement-authorization policy or who may retain a replacement RUN beyond
  the twelve-coordinate value itself;
- a public error taxonomy beyond "normal return is success, thrown error is
  non-success";
- cancellation semantics for a suspended or cancelled retention call;
- cross-object, cross-process or crash-atomicity guarantees.

No case depends on a speculative answer to these questions. See `coverage.md`
for the explicit unresolved list.

### 2.9 Clause codes used by cases and coverage

| Code | Contract clause |
| --- | --- |
| `C1` | Absent, Unresolved and compatible classification (§2.1) |
| `C2` | Exact compatible STOP/RUN grammar (§2.2) |
| `C3` | Running match (§2.3) |
| `C4` | Read-only observation (§2.4) |
| `C5` | Invalid data never becomes STOP, RUN or Absent (§2.1/§2.2) |
| `C6` | Explicit retention and exact read-back (§2.5) |
| `C7` | Failure, uncertainty and no fictional rollback (§2.5) |
| `C8` | Single-object serialization (§2.6) |
| `C9` | Limits, authority boundary and unresolved policy (§2.7/§2.8) |

## 3. Source anchors

Source anchors are supporting context; the frozen behaviour contract above is
normative for this design. No application source, implementation diff,
implementation-derived test or old design was used.

| Code | Source and section |
| --- | --- |
| `ARCH-4.1` | `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §4.1 — mobile master startup reads durable branch identity, assignment, intentional-stop marker, retirement/handover state and recovery status before admitting writes. |
| `ARCH-18.1` | Same document §18.1 — restart acquires ownership, recovers storage and respects persisted intentional-stop and retired-role states. |
| `ARCH-18.3` | Same document §18.3 — controlled transfer states and sealed old authority. |
| `ARCH-18.6` | Same document §18.6 — emergency replacement preserves unresolved evidence and does not invent missing results. |
| `ARCH-19` | Same document §19 — durability, backup and honest recovery coverage. |
| `DOM-2.1` | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §2.1 — canonical lower-case UUID domain identifiers, parse before access, no clock-derived identity. |
| `DOM-5.4` | Same document §5.4 — storage/protocol failures return an honest unknown or rejected boundary; no fabricated success. |
| `DOM-8` | Same document §8 — `MasterAssignment` and `MasterLifecycleState`; runtime startup checks persisted role, handover and exclusive ownership before accepting writes. |
| `DOM-10` | Same document §10 — versioned compatibility and no destructive recovery. |
| `TECH-3` | `qa/pos/requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md` §3 — protected storage survives approved restart and reports key/storage failure without identity cloning. |
| `TECH-4` | Same document §4 — restart checks durable role, stop marker, epoch, handover and storage integrity; corrupt storage is an explicit recovery state, not a new empty branch. |
| `TECH-7.2` | Same document §7.2 — durability, process kill, I/O failure and corrupt-state recovery; a normal transaction return is not proof of power-loss safety. |
| `TEST-1` | `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md` §1 — evidence states, including `NOT RUN`. |
| `TEST-2` | Same document §2 — single writer, no fake success, durable result and historical-actor invariants. |
| `TEST-3` | Same document §3 — L1 pure domain, L2 real persistence and L5 resilience layers; real dependencies for the boundary under test. |
| `TEST-7` | Same document §7 — Q-DB-02, Q-DB-03, Q-DB-04, Q-DB-06 and Q-DB-08 storage/corruption/failure gates. |
| `TEST-9` | Same document §9 — Q-SEC-01 and Q-SEC-02 device/transport security boundaries. |
| `TEST-10` | Same document §10 — Q-RES-01, Q-RES-02 and Q-RES-07 concurrency, recovery and retired-authority races. |
| `SCN-REL-04` | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md` REL-04 — master restart after local commit recovers the original result. |
| `SCN-REL-05` | Same register REL-05 — interrupted handover before/after sealing. |
| `SCN-REL-06` | Same register REL-06 — returning old master remains retired/isolated. |
| `SCN-REL-07` | Same register REL-07 — mobile master lock/background/force-stop/reopen recovers only its still-active role. |
| `SCN-REL-10` | Same register REL-10 — disk full or power interruption produces no false success. |
| `OWNER-MASTER` | `qa/pos/requirements/OWNER-MASTER-AUTHORITY.md` — current Master authority is independent of client state; a prior grant is not current authority. |
| `OWNER-DIRECTIVE` | `qa/pos/requirements/OWNER-DIRECTIVE.md` — test-design separation, frozen expectations, actual evidence and central deferral. |
| `OWNER-DEVICE` | `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md` — deferred runtime testing is separate from implementation and never a PASS. |
| `OWNER-ANDROID` | `qa/pos/requirements/OWNER-ANDROID-COMPATIBILITY.md` — genuine Android protected storage and truthful key-protection observations; no invented hardware evidence. |

## 4. Layers, limits and deferral

| Layer | Scope of this version | Explicitly not claimed |
| --- | --- | --- |
| `L1-CTRL` | Record grammar, classification, running match, read-only observation and explicit retention against a controlled storage double. | Real Room/SQLite or platform persistence; native file semantics. |
| `L5-CTRL` | Single-object observable write/verification serialization and failure release against a controlled storage double. | Native locking, cross-process fencing, power-loss atomicity or crash recovery. |
| Deferred `L2` | — | Native fsync/force, atomic replacement, file identity/locking and durable read-back on Android API 24+/31+, iPhone, iPad, Windows and macOS. |
| Deferred `L3` | — | Real coordinator/Master admission, enrollment, login, session and protected-command enforcement. |
| Deferred `L4/L6` | — | Installed application workflows, device lifecycle, peripherals and owner acceptance. |

Controlled-storage cases must not be relabelled as L2, L3 or device evidence.
`fixtures.json` describes the storage double and fault/ordering inputs; it is not
a production adapter.

## 5. Independently derived v2 correction rationale

This version is derived from the assigned behaviour-only public contract and the
permitted requirement sources. The preserved historical v1 snapshot was not
used as a design input, and no application source, diff, test, build log,
implementation review or old evidence was inspected. This is not a passing
rewrite fitted to application code.

The observable public-boundary clarifications in v2 are:

1. **Absence is not uncertainty.** Only an observed missing storage record is
   Absent. An exception, partial record, corrupt bytes or unproved read is
   Unresolved and is never inferred as Absent.
2. **Read is observation-only.** It cannot repair, create, normalise or rewrite.
   Invalid data stays invalid, and no read converts it into STOP or RUN.
3. **The compatible formats are exact.** STOP is 35 bytes and RUN is 478 bytes
   under the fixed header, LF, field-order and final-LF rules. The 1024-byte
   maximum is a limit, not permission for padded or truncated variants.
4. **Malformed bytes have one entry point.** They are observed through
   `storage.read()`. No raw-byte retention or invented validation wrapper is
   added.
5. **Retention success is write plus matching read-back.** A normal write return
   alone is insufficient. Mismatch, missing read-back, exception or uncertain
   storage is non-success, with exactly one write attempt and no automatic retry,
   repair or fictional rollback.
6. **Serialization is single-object and observable.** The write/verification
   transition is serialized per record object, and failure releases it. The
   storage double does not provide that serialization; no cross-object or
   cross-process guarantee is inferred.
7. **RUN is data, not authority.** No disconnected enrolment, login, grant or
   acknowledgement probe in this design is production security evidence.
8. **Native and owner obligations remain separate.** Controlled-storage success
   cannot prove force/fsync, key custody, process death, OS restart or truthful
   adapter durability. Platform qualification remains deferred.

## 6. Status and fixture conventions

- `cases.md` uses only runtime status **NOT RUN**. No case has been executed.
- `fixtures.json` is the frozen synthetic corpus. Every record lists its exact
  byte length and SHA-256; builders are deterministic descriptions of how the
  bytes are constructed.
- `coverage.md` maps contract clauses and required coverage to cases, records
  unresolved ambiguities and lists deferred production/native/manual work.
- Static fixture verification is not a runtime test and cannot change a case
  status. No old case result is reused or implied.
- Expected `Unresolved` in a read case is an observation label, not a new public
  persisted status. Retention expectations use success/non-success only.

## 7. Files

This version consists only of:

- `README.md` — this frozen contract and rationale;
- `cases.md` — stable runtime cases and variant expansion;
- `fixtures.json` — deterministic synthetic bytes, vectors and faults;
- `coverage.md` — clause/case mapping, ambiguity and deferral register.

Expectations are frozen at this version. A later correction requires a separately
versioned design and must not overwrite this version's expectations.
