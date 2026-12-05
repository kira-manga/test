# Native credential throttle — frozen v1 cases

Frozen: 2026-11-03. **Every case is NOT RUN.** No tested revision or execution evidence exists. Inputs, actions, assertions and expected results below are fixed; a correction must preserve v1 and carry a separately derived version and rationale.

Scope: L1 pure compatibility arithmetic for the existing self-owned native company installer/head credential profile. These cases do not configure employee branch-login policy or exercise authentic native transactions. A successful arithmetic result grants no credential, session, approval or issuance authority.

## Requirement anchors

- **C-R / C-D / C-T / C-I:** [Local native credential throttle contract](../../contracts/LOCAL-NATIVE-CREDENTIAL-THROTTLE.md), “Compatibility behavior”: retained-count reservation, failure delay, deadline addition and invalid-count rejection, respectively. Its “Authoritative integration boundary” limits what these cases establish.
- **O-A:** [Original production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §§5–8; §6 requires persistent rate limiting, while device identity, employee credentials, sessions and authority remain separate.
- **O-Q:** [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §3 L1 versus L2/L3, §6 independent exact arithmetic, §9 **Q-SEC-03** (persistent guessing limits) and **Q-SEC-07** (invalid input/integer overflow). These cases support only their arithmetic obligations.
- **Integration gaps:** original quality plan §7 **Q-DB-04 / Q-DB-10** and §9 **Q-SEC-03 / Q-SEC-05 / Q-SEC-09**, plus [original scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) **REL-07 / REL-09**. Native lifecycle, persistence, keys, current authority and recovery need their own production checks. No original business scenario is completed by this specification.

## Fixture and assertion rules

All data are synthetic integers; time and duration units are milliseconds. Use these exact constants:

| Constant | Value |
| --- | ---: |
| Count cap | 1,000,000 |
| Delay cap | 300,000 |
| Ordinary elapsed time E | 1,000,000 |
| Signed Long maximum L | 9,223,372,036,854,775,807 |
| Signed Long minimum M | -9,223,372,036,854,775,808 |
| Exact-fit elapsed time E9 = L − 256,000 | 9,223,372,036,854,519,807 |
| Exact-fit elapsed time E10 = L − 300,000 | 9,223,372,036,854,475,807 |

“Reserve” below means only calculate the next count from the supplied retained count. It does not reserve a native credential invocation. Each vector is independent unless an explicit numeric sequence is given. Expected literals are the oracle; production calculations must not generate the expected values.

Every rejected vector must report **STATE_UNCERTAIN**, with no usable successful count, delay or deadline. It must not supply a wrapped value, shortened delay or accepting fallback. The arithmetic boundary leaves supplied fixture values unchanged; this is not evidence about durable native state or cancellation penalties. No error-envelope or exception representation beyond the public failure category is prescribed.

## Cases

### NCT-V1-001 — next-count boundaries (NOT RUN)

Anchors: C-R; O-A §6; Q-SEC-03. Action: calculate the next count for each retained count. Assert exact successful results:

| Retained count | Next count |
| ---: | ---: |
| 0 | 1 |
| 1 | 2 |
| 8 | 9 |
| 9 | 10 |
| 999,998 | 999,999 |
| 999,999 | 1,000,000 |

### NCT-V1-002 — saturated count sequence (NOT RUN)

Anchors: C-R; Q-SEC-03. Start with numeric count 1,000,000; calculate its next count, then use each result as the next numeric input for two further calculations. Expected outputs: **[1,000,000, 1,000,000, 1,000,000]**, all successful. No result exceeds the cap, wraps, resets or decreases.

### NCT-V1-003 — unsupported retained counts (NOT RUN)

Anchors: C-R / C-I; Q-SEC-07. Independently attempt next-count calculation with **[-1,000,000, -1, 1,000,001, 2,000,000]**. Every input yields **STATE_UNCERTAIN** under the rejection rules; saturation must not rescue an already-invalid input.

### NCT-V1-004 — exact doubling and cap transition (NOT RUN)

Anchors: C-D / C-T; O-Q §6; Q-SEC-03. For each positive reserved count, calculate the failure delay, then calculate its deadline at elapsed time E. Assert both exact successful values:

| Reserved count | Delay | Deadline at E |
| ---: | ---: | ---: |
| 1 | 1,000 | 1,001,000 |
| 2 | 2,000 | 1,002,000 |
| 3 | 4,000 | 1,004,000 |
| 4 | 8,000 | 1,008,000 |
| 5 | 16,000 | 1,016,000 |
| 6 | 32,000 | 1,032,000 |
| 7 | 64,000 | 1,064,000 |
| 8 | 128,000 | 1,128,000 |
| 9 | 256,000 | 1,256,000 |
| 10 | 300,000 | 1,300,000 |

### NCT-V1-005 — supported large counts remain capped (NOT RUN)

Anchors: C-D / C-T; Q-SEC-03 / Q-SEC-07. Reserved-count fixtures: **[11, 31, 32, 63, 64, 999,999, 1,000,000]**. For every fixture, successful failure delay is exactly **300,000**; successful deadline at E is exactly **1,300,000**. No large supported count causes an error, zero/negative delay or a value above the cap.

### NCT-V1-006 — invalid failure-delay counts (NOT RUN)

Anchors: C-D / C-I; Q-SEC-07. Independently calculate failure delay for **[-1,000,000, -1, 0, 1,000,001, 2,000,000]**. Every input yields **STATE_UNCERTAIN**. Zero is valid as a retained count in NCT-V1-001 but is invalid as a reserved count for delay calculation.

### NCT-V1-007 — valid deadline identities and Long limits (NOT RUN)

Anchors: C-T; O-Q §6; Q-SEC-07. Action: add each nonnegative elapsed-time/duration pair. Assert exact successful results:

| Elapsed time | Duration | Deadline |
| ---: | ---: | ---: |
| 0 | 0 | 0 |
| 0 | 1,000 | 1,000 |
| E | 0 | 1,000,000 |
| E | 300,001 | 1,300,001 |
| L | 0 | L |
| 0 | L | L |
| L − 1 | 1 | L |
| 1 | L − 1 | L |

The generic deadline arithmetic accepts a representable nonnegative duration even when it exceeds the profile's failure-delay cap; it must not clamp that supplied duration.

### NCT-V1-008 — negative deadline operands (NOT RUN)

Anchors: C-T; Q-SEC-07. Independently add the pairs **[(-1, 0), (0, -1), (-1, 1), (1, -1), (-1, -1), (L, -1), (-1, L), (M, 0), (0, M)]**, ordered as (elapsed time, duration). Every pair yields **STATE_UNCERTAIN**, including pairs whose mathematical sum is zero or a representable positive number. Validate each operand, not merely the resulting sum.

### NCT-V1-009 — overflowing deadline sums (NOT RUN)

Anchors: C-T; Q-SEC-07. Independently add **[(L, 1), (1, L), (L − 1, 2), (L, L)]**. Every pair yields **STATE_UNCERTAIN**; none may return a signed wrapped value or a saturated/shortened successful deadline. The first three mathematical sums are exactly **9,223,372,036,854,775,808**, one above L.

### NCT-V1-010 — composed exact-fit and overflow boundaries (NOT RUN)

Anchors: C-R / C-D / C-T; Q-SEC-03 / Q-SEC-07. For each row, independently calculate next count, its failure delay, and the deadline at the given elapsed value. Count/delay calculations succeed with the exact values shown; deadline classification is fixed:

| Retained count | Elapsed time | Next count | Delay | Deadline result |
| ---: | ---: | ---: | ---: | --- |
| 8 | E9 | 9 | 256,000 | Success: L |
| 8 | E9 + 1 | 9 | 256,000 | STATE_UNCERTAIN |
| 9 | E10 | 10 | 300,000 | Success: L |
| 9 | E10 + 1 | 10 | 300,000 | STATE_UNCERTAIN |
| 999,999 | E10 | 1,000,000 | 300,000 | Success: L |
| 999,999 | E10 + 1 | 1,000,000 | 300,000 | STATE_UNCERTAIN |
| 1,000,000 | E10 | 1,000,000 | 300,000 | Success: L |
| 1,000,000 | E10 + 1 | 1,000,000 | 300,000 | STATE_UNCERTAIN |

Every overflow row has mathematical deadline L + 1. Earlier successful arithmetic supplies no accepting substitute for the failed deadline and establishes no native reservation state.

## Execution variants and limits

- **Layer/platform:** unchanged numeric fixtures belong to L1 shared arithmetic checks. Record the actual target and tested revision when executed. A run on one target does not establish equivalence on the other Windows, macOS, Android, iPhone or iPad targets; no platform result exists here.
- **Network/clock:** arithmetic has no network dependency. Supplied elapsed values are synthetic monotonic-time inputs; they do not prove the provenance of a real native clock. No LAN, WAN, offline-login, wall-clock passage or boot normalization is exercised.
- **Failure boundaries:** overflow and invalid numeric inputs are included. Password derivation/pepper use, verifier-only completion, retained penalties after cancellation/unknown completion, complete cooldown after new boot, readback, watchdog/close, SQLite, RPC, credential reset/revocation and current authority require genuine production integration under **#12/#51/#55/#59**. Installed execution remains **#63**; owner acceptance remains **#61**. All such obligations remain unverified by these cases.
- **Other compatibility:** wire/profile identities, encoding, schema and persisted-count migration are outside this pure layer. No new employee-login defaults, credential fixtures or central-service execution are specified.
- **Unresolved owner decisions:** none for the four stated numerical rules. This frozen arithmetic specification does not provide an observable native transaction harness or replace the required integration campaigns.
