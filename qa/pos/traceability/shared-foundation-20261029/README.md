# Shared recovery, retained history and storage profiles

**29 October 2026 — reviewed increments, not Feature completion.**
[Exact source hashes and outcomes](EVIDENCE.json). Owning Tasks:
[#48](https://github.com/ukkera/kmp-apps/issues/48),
[#51](https://github.com/ukkera/kmp-apps/issues/51),
[#54](https://github.com/ukkera/kmp-apps/issues/54) and
[#58](https://github.com/ukkera/kmp-apps/issues/58).

## Changes and review

- **Portable recovery:** `recovery-store` declares Android, `iosArm64` and
  `iosSimulatorArm64` targets for its existing common policy. Concrete JVM/POSIX
  storage remains in `jvmMain`; no mobile storage or accepting recovery provider
  was added. Policy, archive formats, schema and writer admission are unchanged.
- **Retained Start history:** the shared reader now joins the existing native
  `future-operation-absence` observation to each exact revision-1 reservation
  INSERT, actor and parent cut. Earlier operation/fence history, including
  tombstones, remains disqualifying. Missing, duplicate and foreign observations
  cannot acquire an accepting meaning. Source review found and corrected a
  supplier Start probe that incorrectly treated a legitimate later recording
  as a strictly earlier original. Other Start effects/resource checks and the
  strict earlier-original API remain intact.
- **Protected-profile regressions:** unchanged independent LAS-002 literals
  replace the obsolete exactly-five/enum-order expectation. All ten required wire
  identities and numeric budgets are explicit; compatible additions remain
  possible. All 29 methods remain, 22 bodies are unchanged, and the original five
  profile bindings and applicable assertions are retained. Historical failures
  remain preserved rather than relabelled as old passes.
- **SDK input binding:** a separately reviewed bounded gate binds the original
  core JVM main compiler to its actual configuration/occurrence, original
  24-coordinate lock, checksum authority and stable compiler-library properties.
  Both initial main-observer publication and later loading require the binding.
  Other consumers, selected-variant descriptors and project/local byte parents
  remain incomplete. Original instrumentation pins are unchanged and candidate
  tool drift remains fail-closed; no SDK operation or pin promotion occurred.

Separate source reviews found no remaining blocking finding in these bounded
increments. That conclusion does not qualify complete runtime behavior.

## Actual verification

| Check | Actual result | Limit |
|---|---|---|
| `:core:security:jvmTest`, selected `ProtectedLocalStorageTest` | 29 passed; no failures/errors/skips | Shared contracts/regressions, not SQLite or native custody |
| `:core:security:testAndroidHostTest`, same class | 29 passed; no failures/errors/skips | Android host JVM, not an installed Android device |
| `:adapters:recovery-store:compileKotlinJvm` | Up to date | Not a new compilation execution |
| `:adapters:recovery-store:compileAndroidMain` | Executed successfully | Shared policy compilation, not Android backup integration |
| `:adapters:catalog-store:compileKotlinJvm` and `compileAndroidMain` | Both executed successfully | Includes the changed native-history/supplier source dependencies; no history behavior test |
| `:adapters:local-master-host:compileKotlin` | Executed successfully | Does not establish a current-profile operational JVM host |
| Four changed Python tools | AST parsing passed | New SDK collector/producer behavior and Groovy execution NOT_RUN |

The selected tests and exact inputs were frozen before the coordinated run.
Before/after source snapshots matched; dependency-cache/toolchain bytes were not
comprehensively fingerprinted. The 58 executions are the same 29 regression
methods on two host targets, **not 58 complete business scenarios**.

The two historical protected-profile mismatches have corrected, passing
requirements-backed checks at this source cut. The separate obsolete
`RoomPersistentThrottleStoreTest` API/verification fixture is **not repaired**.
All 12 complete LAS cases remain NOT_RUN.

## Remaining development

- Genuine retained Start → recording → resolution reopening, native custody,
  permission checks and production persistence/RPC acceptance (#51/#59).
- Full native-history/key/anchor recovery and current-schema restore (#54).
  Restore still refuses before maintenance; a restored database cannot admit a
  writer. Apple compilation, native ports and backup/restore tests are unverified.
- Actual new SDK getter/lifecycle/process behavior and complete artifact authority
  (#48/#49). The earlier v4 synthetic result remains **38 PASS / 3 FAIL / zero
  whole-case passes**, not rerun or inherited by this new gate.
- Supported production authentication fixtures and independent full-case
  execution (#58/#59). No accepting verifier or raw throttle callback was restored.

No Issue or original requirement is closed by this checkpoint. No current
owner-ready build is established. Manual acceptance remains separate in #61;
central implementation and verification remain held.
