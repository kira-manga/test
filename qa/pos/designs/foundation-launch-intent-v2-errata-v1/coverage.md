# Coverage and static verification — foundation-launch-intent-v2-errata-v1

**Specification:** `foundation-launch-intent-v2-errata-v1`
**Base specification:** `E3-001-FLI-V2` at
`6b6f9e2ba66ae62d986f619a276003a27dbca18e`
**Frozen:** 2026-11-07
**Runtime status:** **NOT RUN** for every effective runtime case and variant.
Static work in section 4 is a design-time check, not a runtime result, and does
not change that status.

## 1. Effective contract and precedence

The effective contract is the four immutable v2 files at the base commit plus this
addendum. The v2 files are not modified, regenerated or restated in full; they
remain byte-identical at the base commit.

| Effective item | v2 source | Addendum source | Effect |
| --- | --- | --- | --- |
| Exact-twelve-field duplicate-value rejection | No direct case. `FLI2-READ-023` and `FLI2-READ-024` are thirteen-field structural duplicates; `FLI2-READ-022` covers missing fields. | `FLI2E-READ-001`; `F:DUP-VALUE-DEST-01` through `-12` | Added. All inherited missing-field and structural-duplicate cases remain required. |
| First-write-ordinal concurrency failure | `FLI2-CONC-002`; `S:CS-002` | `FLI2E-CONC-001`; `S:CS-002-CORRECTED` | Supersedes only the `FLI2-CONC-002`/`CS-002` first-write-ordinal expectation. The old definition remains historical and `NOT RUN`. |
| Builder semantics | Implicit in v2 fixture content | `README.md` §3; `fixtures.json` `builderSemantics` | Explicit. No v2 length, hash or classification changes. |
| `Run(V)` notation | v2 `README.md` §2.3/§2.4 and case shorthand | `README.md` §6 | Clarification only. No inherited case expectation changes. |
| Effective coverage map | v2 `coverage.md` §2 and §4 | This file §2 | Corrects overstated distinctness/permutation and failure-release coverage. No inherited expectation is weakened. |

Precedence rules:

1. The v2 files are immutable historical input.
2. Exactly one v2 runtime case and scenario is superseded: `FLI2-CONC-002` and
   `S:CS-002`, and only its first-write-ordinal failure expectation. The old case
   is retained as a historical, `NOT RUN` definition and is not an effective
   oracle. Its success-first trace is not effective.
3. Exactly two runtime cases are added: `FLI2E-READ-001` and
   `FLI2E-CONC-001`. The read addition does not replace any v2 case.
4. `FLI2-CONC-001`/`S:CS-001` and `FLI2-CONC-003`/`S:CS-003` remain effective
   and unchanged. All v2 read, match and retention cases and their expected
   results remain effective and unchanged.
5. No inherited valid case and no inherited expected rejection is weakened. The
   only replacement makes the fault ordinal stricter.
6. No v2 record hash, record length, classification, matching expectation,
   retention outcome or call count is changed.

## 2. Corrected effective coverage map

### 2.1 Distinctness, duplicates and permutations

The v2 behaviour already requires twelve distinct RUN fields. The v2 fixture
corpus did not include a 478-byte record with exactly twelve fields and a
duplicate coordinate value:

- `FLI2-READ-022` removes a field, producing eleven fields.
- `FLI2-READ-023` duplicates a complete field line in place, producing thirteen
  fields and 515 bytes.
- `FLI2-READ-024` appends a thirteenth field, producing 515 bytes.
- `FLI2-READ-025` covers sizes 1023, 1024, 1025 and 1 MiB, not a 478-byte
  twelve-field duplicate value.

The effective map adds `FLI2E-READ-001` with one record for each destination
position. Each record keeps twelve field lines and 478 bytes; exactly one
position changes, and its value duplicates another position's value.

| Requirement | Inherited coverage | Effective coverage | Status |
| --- | --- | --- | --- |
| Twelve RUN fields are distinct | Contract `C2`; valid RUN cases `FLI2-READ-003`/`-004`; no direct twelve-field duplicate-value rejection fixture | `FLI2E-READ-001`, variants `DUPVAL-01` through `DUPVAL-12` | NOT RUN |
| Missing field in every position | `FLI2-READ-022` | Unchanged and required | NOT RUN |
| Thirteen-field in-place duplicate in every position | `FLI2-READ-023` | Unchanged and required | NOT RUN |
| Thirteen-field appended duplicate at positions 01 and 06 | `FLI2-READ-024` | Unchanged and required | NOT RUN |
| Uppercase, leading-space, trailing-space, non-canonical, missing-field and size-boundary rejections | `FLI2-READ-018` through `FLI2-READ-025` | Unchanged and required | NOT RUN |
| Full reversal | `FLI2-MATCH-004` | Unchanged and required | NOT RUN |
| One two-position swap | `FLI2-MATCH-005` | Unchanged and required | NOT RUN |
| All twelve coordinate positions changed separately (match deltas) | `FLI2-MATCH-002`, variants `CHG-01` through `CHG-12` | Unchanged and required; this is matching, not duplicate-value rejection | NOT RUN |
| Exhaustive `12!` permutations | Not covered and not required by this record contract | No new claim; only the two specified permutations above | NOT RUN |

**Correction.** The v2 coverage row "Duplicate/missing fields in all positions
and permutations" overstates the frozen corpus. It conflates thirteen-field
structural duplicates with twelve-field duplicate-value records, and its
"permutations" wording implies broader coverage than the full reversal and one
swap that are actually specified. This addendum separates those requirements,
adds the missing twelve-field duplicate-value coverage and claims only the
specified permutation cases. No v2 rejection case is removed, weakened or
relabelled.

### 2.2 Concurrency and failure release

The v2 `CS-002` text says the first write call throws before bytes, but its event
list also permits a success-first pattern. That pattern puts the throwing write
at ordinal `2`, contradicting the stated first-write ordinal. The v2 static check
verified only that the failure shape had two writes and one verification read; it
did not reject the contradictory success-first trace.

| Requirement | Inherited coverage | Effective coverage | Status |
| --- | --- | --- | --- |
| Both invocations succeed; two complete non-interleaved write/verification pairs; final state is the last completed write | `FLI2-CONC-001`/`S:CS-001` | Unchanged and required | NOT RUN |
| Both invocations succeed for two RUN vectors; final state is the last completed write | `FLI2-CONC-003`/`S:CS-003` | Unchanged and required | NOT RUN |
| First storage write attempt fails before bytes; exactly one invocation fails; the other succeeds; failure releases the object | `FLI2-CONC-002`/`S:CS-002` had the contradictory success-first trace | `FLI2E-CONC-001`/`S:CS-002-CORRECTED`; old case retained historical `NOT RUN` | NOT RUN |
| Fault assignment to either caller | Not separated in v2 | Two exhaustive variants, `ORD-01` and `ORD-02`, distinguished by which caller reaches write ordinal `1` | NOT RUN |
| Cross-object, cross-process, crash or power-loss atomicity | Not covered | Unchanged: deferred, not claimed | Not run / deferred |

**Correction.** The v2 coverage row "Single-object write+verification
serialization and release after failure" and its static "failure-release
pattern" checked only shape, not the fault ordinal. The effective map supersedes
that one expectation with a stricter oracle: exactly one fault at write ordinal
`1`, whichever caller reaches it; exactly two writes and one verification read;
final state exactly the successful caller's target; no success-first trace. No
claim of complete concurrency coverage is made.

### 2.3 Builder semantics and `Run(V)`

| Requirement | Inherited coverage | Effective coverage | Status |
| --- | --- | --- | --- |
| Every builder used by the frozen fixtures is defined exactly | Builder names and arguments were frozen; the full construction rules were implicit | `README.md` §3; `fixtures.json` `builderSemantics`; `FLI2E-STATIC-001` | STATIC-OK |
| Four inherited boundary records reconstruct from the explicit `stopPlusAsciiFill` rule | v2 lengths/hashes | `FLI2E-STATIC-002`; sections 3.3 and 4.3 | STATIC-OK |
| New duplicate-value builder is fully defined | Not present in v2 | `README.md` §3.4; `fixtures.json` `builderSemantics.builders.runReplaceFieldWithVectorField` | STATIC-OK |
| `Run(V)` is classification plus exact match, not a coordinate getter or new API | v2 `README.md` §2.3/§2.4 and case shorthand | `README.md` §6; `cases.md` §2; inherited `FLI2-READ-003`/`-004` and `FLI2-MATCH-001` through `-006` | NOT RUN |

`Run(V)` does not add a public operation. An `Unresolved` read is not a running
observation, so `matches` is not invoked on it. A RUN record remains startup data,
not employee/session/device/policy authority. All inherited matching expectations
are unchanged.

## 3. Effective case inventory

| Family | v2 definitions on disk | Effective inherited unchanged | Added | Superseded | Effective definitions | Runtime status |
| --- | --- | --- | --- | --- | --- | --- |
| Read/classification | 27 | 27 | 1 (`FLI2E-READ-001`) | 0 | 28 | `NOT RUN` |
| Running match | 6 | 6 | 0 | 0 | 6 | `NOT RUN` |
| Explicit retention | 23 | 23 | 0 | 0 | 23 | `NOT RUN` |
| Single-object concurrency | 3 | 2 (`FLI2-CONC-001`, `-003`) | 1 (`FLI2E-CONC-001`) | 1 (`FLI2-CONC-002`) | 3 | `NOT RUN` |
| **Total** | **59** | **58** | **2** | **1** | **60** | **`NOT RUN`** |

Exact inventory:

- **Superseded:** `FLI2-CONC-002` and `S:CS-002`, first-write-ordinal expectation
  only. The old v2 definition remains on disk, historical and `NOT RUN`.
- **Added:** `FLI2E-READ-001` with `DUPVAL-01` through `DUPVAL-12`;
  `FLI2E-CONC-001` with `ORD-01` and `ORD-02`.
- **Unchanged and required:** `FLI2-READ-001` through `FLI2-READ-027`;
  `FLI2-MATCH-001` through `FLI2-MATCH-006`; `FLI2-RETAIN-001` through
  `FLI2-RETAIN-023`; `FLI2-CONC-001` and `FLI2-CONC-003`; all 114 v2 records,
  15 vectors, 21 matching expectations, 31 retention scenarios and the two
  both-success concurrency scenarios.

Every effective runtime case and variant is `NOT RUN`. No old result is reused or
implied.

## 4. Static verification record

Static verification was performed on 2026-11-07 against the frozen addendum and
the immutable v2 files at the base commit. It uses independent fixture and grammar
recomputation, not a production parser, application code or a runtime case.

### 4.1 Check results

| Check | Result |
| --- | --- |
| Strict JSON parse with duplicate-key rejection | STATIC-OK — addendum `fixtures.json` has no duplicate keys; the v2 fixtures were also parsed with duplicate-key rejection for recomputation. |
| Unique record, vector, scenario and case IDs | STATIC-OK — 12 new record IDs, 1 new scenario ID and 2 new case IDs are unique; no collision with v2. |
| Base v2 files unchanged | STATIC-OK — `README.md`, `cases.md`, `fixtures.json` and `coverage.md` are byte-identical to the base commit. |
| Exactly four addendum files added relative to v2; eight added files in the effective PR diff | STATIC-OK — the four errata files are the only additions relative to the base v2 commit; the effective PR diff from the merge-base adds those four plus the four immutable v2 files, all specification files. |
| All 114 inherited records rebuilt from the explicit builder rules | STATIC-OK — 114/114 byte lengths and SHA-256 values match; zero mismatches. |
| Inherited record classifications | STATIC-OK — 1 STOP, 3 RUN and 110 UNRESOLVED, unchanged. |
| Inherited builder usage | STATIC-OK — `utf8` 29, `hex` 9, `stopReplaceLineEnding` 2, `runTransformField` 36, `runRemoveField` 12, `runDuplicateField` 14, `runAppendField` 1, `runInsertBlankLineAfterDisposition` 1, `runReplaceField` 6, `stopPlusAsciiFill` 4; total 114. |
| Four inherited boundary records recomputed from the explicit `stopPlusAsciiFill` rule | STATIC-OK — 1023, 1024, 1025 and 1048576 bytes; exact STOP prefix; 988, 989, 990 and 1048541 fill bytes of `0x41`; no final LF after the fill; all four hashes match v2; classifications unchanged. |
| Twelve new duplicate-value records | STATIC-OK — 12/12 are 478 bytes; each has exactly twelve canonical lowercase UUID field strings; exactly one destination position changed relative to `V-A`; exactly one duplicate pair; eleven distinct values; every hash matches the fixture. |
| New record hashes | STATIC-OK — all twelve listed in section 4.2. |
| Added read case expects no storage mutation | STATIC-OK — `FLI2E-READ-001` requires `R=1`, `W=0`, no create/delete/repair, byte-identical storage and no retention call; it does not invoke `matches` on an Unresolved read. |
| Corrected first-write-ordinal fault | STATIC-OK — exactly one fault at write ordinal `1`, before bytes; exactly two assignments; `W=2`, `V=1`; one success and one failure; failed write writes zero bytes and has no verification; final state equals the successful target; failure releases the object; no retry or extra write; the success-first trace is forbidden. |
| Inherited STOP/RUN valid records unchanged | STATIC-OK — STOP is 35 bytes; RUN A, RUN B and RUN swap are 478 bytes; all hashes match v2. |
| Inherited coordinate vectors unchanged | STATIC-OK — 15/15 vectors are 478 bytes with matching hashes and twelve distinct canonical lowercase fields. |
| Inherited matching expectations unchanged | STATIC-OK — 21/21 stored-record/vector comparisons are consistent. |
| Inherited retention scenarios unchanged | STATIC-OK — 31 scenarios: 13 success and 18 non-success; 10 write-throw scenarios and 1 verification-throw; write/verification call counts consistent. |
| Both-success concurrency scenarios unchanged | STATIC-OK — `CS-001` and `CS-003` retain their two non-interleaved orders and final-state options. |
| Case/fixture/scenario references resolve | STATIC-OK — every new `F:`, `S:` and case reference resolves; the effective inventory has no dangling new reference. |
| Precedence map and effective inventory | STATIC-OK — exactly one v2 case/scenario superseded; 58 v2 cases remain unchanged and required; two cases added; 60 effective definitions. |
| Runtime statuses | STATIC-OK — every effective runtime case and variant is `NOT RUN`. |
| Public file audit | STATIC-OK — the four addendum files contain only specification text and synthetic fixture data; no private or operational material is present. |
| Diff scope | STATIC-OK — the effective PR diff adds exactly eight specification files (four immutable v2 plus four errata) and no application, build, native or other product file. |

### 4.2 Added record hashes

| Record | Destination | Donor | Bytes | SHA-256 |
| --- | --- | --- | --- | --- |
| `DUP-VALUE-DEST-01` | 1 `allocation` | 2 `organization` | 478 | `09f54d69ef7edcae812d39bdbb6b05dd8e287241966da4fce511fe73a2c06e79` |
| `DUP-VALUE-DEST-02` | 2 `organization` | 3 `company` | 478 | `3f6023108369299bb84afb3a03b2960212db9730d2f280063d13cd50deea4dbb` |
| `DUP-VALUE-DEST-03` | 3 `company` | 4 `branch` | 478 | `0b12695eec911545e5537f8177a5c47e98f1f5901c1eb619f8911a9cbf406588` |
| `DUP-VALUE-DEST-04` | 4 `branch` | 5 `installation` | 478 | `889c9557d54ca19e0d4711630cac29d540218c3166dd55fc5696b3de3e7006b2` |
| `DUP-VALUE-DEST-05` | 5 `installation` | 6 `assignment` | 478 | `6e82d29074ae84fbce2929b95609037df77b0d86cc3e029d453c878a106bd85f` |
| `DUP-VALUE-DEST-06` | 6 `assignment` | 7 `device` | 478 | `4d513a06cd7a1af25e7d005998dbfeadfe820b296832d0492e17a293aaa3d48f` |
| `DUP-VALUE-DEST-07` | 7 `device` | 8 `storageInstance` | 478 | `28ad461afd407b88427e9dc66aa9ea3d8b58c41e6401765db51a7a05b58a9515` |
| `DUP-VALUE-DEST-08` | 8 `storageInstance` | 9 `storageKey` | 478 | `491276fc3427fad70c87f7fcf397fc2639fe5bc3ccca38cad5816f8ec714c8d3` |
| `DUP-VALUE-DEST-09` | 9 `storageKey` | 10 `pepperKey` | 478 | `32f949a12e89121a3c01c87e7851f7422e2ad84a04cf9edfb5fdd1ea50336895` |
| `DUP-VALUE-DEST-10` | 10 `pepperKey` | 11 `targetSigningKey` | 478 | `1ffcc9389141b5eb7563b52e19801f9d57f5ad14c0c07f5ab130081bdf5b45ba` |
| `DUP-VALUE-DEST-11` | 11 `targetSigningKey` | 12 `firstActor` | 478 | `245630b9ac26d1db97ac71a3b4b0f6092955cb61c313bfe456f22e3e3d0d8e4c` |
| `DUP-VALUE-DEST-12` | 12 `firstActor` | 1 `allocation` | 478 | `ac15374569800b9280db9d3a693e7427b4e239f739f81cc059ae7e17d0673948` |

### 4.3 Inherited values recomputed unchanged

| Item | Value |
| --- | --- |
| STOP-VALID | 35 bytes; `b30fe6082055f133f13286f1a14e0f7d046b9d3faedd4b1424abc932b012e00b` |
| RUN-A-VALID | 478 bytes; `c03808c224057ef34f31d5deb46e301a19d03a0b8b1196ccfb27740f1170ed7f` |
| RUN-B-REVERSED-VALID | 478 bytes; `0b334c87fb339d97767ad58a080f351ea3fdf0534b4220e0c57691393c67a827` |
| RUN-SWAP-01-12-VALID | 478 bytes; `04d91d0952ef22fd14b3a945c800d8e565959db2469fd89b2fe337692ccc577b` |
| SIZE-1023 | 1023 bytes; `f29127fb188172fc42a127008744c14cc4a1d8fd402c39c9fb809b7d819c086d` |
| SIZE-1024 | 1024 bytes; `2decd811cd276f6e29da2f802f11900eed01ca8430dcbcf4fb17355b2ed81789` |
| SIZE-1025 | 1025 bytes; `f33e443cf216649f6c61ff49a89b4aa0aad3baa007697721154adc63605df092` |
| SIZE-1MIB | 1048576 bytes; `453cd3e14b4a603bad65138bfe4f56ab5b5f560f5947437d36622898af022fc8` |

Inherited corpus totals remain: 114 records, 15 coordinate vectors, 21 matching
comparisons, 31 retention scenarios and 3 concurrency scenarios. The effective
corpus adds twelve records and one corrected concurrency scenario, for 126
records and three effective concurrency scenarios (`CS-001`, `CS-003` and
`CS-002-CORRECTED`). The old `CS-002` remains historical and is not effective.

## 5. Limitations and unresolved questions

- Every runtime case and variant remains **NOT RUN**. No application, native,
  device, owner or production execution is claimed.
- Controlled storage cannot prove native force/fsync, replacement atomicity, key
  custody, crash or OS/service lifetime, or adapter truthfulness. A successful
  controlled-storage verification read is a shared policy observation, not proof
  that a native adapter forced bytes to disk.
- Android phone/tablet, iPhone/iPad, Windows and macOS native storage, device
  lifecycle and hardware/owner acceptance obligations remain separate and are
  **NOT RUN**. No central tests are defined or claimed.
- This addendum does not claim E3-001 completion, product readiness, deployment
  or release.
- The v2 unresolved policy questions remain unresolved: additional UUID
  nil/version/variant acceptance; replacement authorization; a public error
  taxonomy; cancellation semantics; cross-object, cross-process or
  crash-atomicity guarantees; read-caching internals; native adapter
  truthfulness; future compatible versions; and a valid 1024-byte record. The new
  duplicate-value case asserts exact string duplication only and does not invent
  a nil/version/variant policy.
- Static recomputation is not a production parser and does not prove that any
  implementation parses, classifies or stores these bytes correctly. It only
  checks that the frozen fixtures and the declared oracle are internally
  consistent.
- The 1 MiB boundary input is constructed by the `stopPlusAsciiFill` builder; no
  enormous literal byte string is embedded.
- No application source, implementation diff, implementation-derived test, build
  log or implementation review was used as a design input.

## 6. Deferred production, native and manual obligations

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
| Central service implementation or verification | Outside this record contract; not called or tested. | Deferred; not run |

All deferred items are **not run** and are not converted into a passing variant
by this specification. A later production or native task may wire the frozen cases
to real adapters without weakening their expectations; it must record its own
revision, environment and result.

## 7. Effective requirement checklist

| Addendum requirement | Stable case or check | Exact input | Status |
| --- | --- | --- | --- |
| `A1` Twelve exact-twelve-field duplicate-value RUN records and their rejection | `FLI2E-READ-001`; variants `DUPVAL-01` through `DUPVAL-12` | `F:DUP-VALUE-DEST-01` through `F:DUP-VALUE-DEST-12`, 478 bytes each | NOT RUN |
| `A1` Every inherited rejection remains required | Inherited `FLI2-READ-006` through `FLI2-READ-025`, `FLI2-READ-026`/`-027`; retention failure cases | Unchanged v2 fixtures and expectations | NOT RUN |
| `A2` First write ordinal, either caller, one fault before bytes, release and final-state correlation | `FLI2E-CONC-001`; variants `ORD-01`, `ORD-02` | `S:CS-002-CORRECTED` | NOT RUN |
| `A2` Both-success scenarios unchanged | `FLI2-CONC-001`/`CS-001`; `FLI2-CONC-003`/`CS-003` | Unchanged v2 scenarios | NOT RUN |
| `A3` Every v2 builder fully defined; all 114 inherited records reconstructed | `FLI2E-STATIC-001` | v2 `fixtures.json` builders and 114 records | STATIC-OK |
| `A3` Boundary builder rule and four inherited hashes unchanged | `FLI2E-STATIC-002` | `stopPlusAsciiFill` targets 1023, 1024, 1025, 1048576 | STATIC-OK |
| `A3` New builder fully defined | `README.md` §3.4; `fixtures.json` `builderSemantics` | `runReplaceFieldWithVectorField` on `V-A` | STATIC-OK |
| `A4` `Run(V)` notation is classification plus exact match, not a getter or new API | `README.md` §6; `cases.md` §2; inherited `FLI2-READ-003`/`-004`, `FLI2-MATCH-001` through `-006` | `V-A`, `V-B-REVERSED`, `V-PERMUTE-SWAP-01-12`, deltas | NOT RUN |
| `A4` RUN is startup data, not authority | `README.md` §6; `coverage.md` §5 | No authority operation is defined | NOT RUN |
| `A5` Effective coverage map corrected; exactly one old case/scenario superseded; additions separate | `FLI2E-STATIC-006`; this file §2 and §3 | v2 coverage and case inventory; addendum inventory | STATIC-OK |
| `A5` No inherited valid case or expected rejection weakened | `FLI2E-STATIC-001`, `-005`; this file §2 and §3 | 114 inherited records; 15 vectors; 21 matching comparisons; 31 retention scenarios | STATIC-OK |
| No runtime, native, owner or E3-001 completion claim | This file §5 and §6 | No execution was performed | NOT CLAIMED |

Static checks do not establish a runtime, native, device, owner or production
result. Every runtime case and variant remains `NOT RUN`.
