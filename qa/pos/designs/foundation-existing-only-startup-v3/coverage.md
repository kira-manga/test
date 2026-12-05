# E3-002 v3 — Coverage and static verification

**Status:** frozen specification; all runtime cases and variants **NOT RUN**. This file
is the traceability and static-verification record for
`qa/pos/designs/foundation-existing-only-startup-v3/`. It does not contain an execution
result, a PASS, an independent review claim or an owner-acceptance claim.

**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state plus deterministic
L5-style failure/race scheduling under controlled public ports. It is not L2 (no real
Room/SQLite/DAO/fresh connection), not L3 (no real P2pKit/LAN/central service), not L4
(no installed application) and not L6 (no device/peripheral/owner run).

## 1. Inventory and exact counts

| Item | Count | Detail |
| --- | ---: | --- |
| Runtime cases | 39 | `cases.md`; `fixtures.json.cases` |
| Runtime variants | 160 | Stable IDs; every one `NOT RUN` |
| D1 cases/variants | 3 / 37 | Record dispositions, repeated entry, admitted-work/lifecycle refusal |
| D2 cases/variants | 4 / 7 | Existing-only attempt, target failure, no authority, Master failure |
| D3 cases/variants | 3 / 29 | Coordinate match; 12 target mismatches plus 1 stored-foreign RUN direction; 12 binding changes + 3 refusal forms |
| D4 cases/variants | 5 / 17 | Operational, 8 modes, 4 C9 nullable combinations, setup throw, refusal |
| D5 cases/variants | 5 / 5 | Exact Client/action, null, throw, stale, owner withdrawal |
| D6 cases/variants | 4 / 13 | Hint change (3), mode change (8), Client invalidation, retirement |
| D7 cases/variants | 7 / 19 | Failed custody (8), unpublished/published retirement, late Master/Client/target, ingress/drain |
| D8 cases/variants | 5 / 22 | Waiter cancel (2), unpublication throw (2), close outcomes (9), repeat (4), order-independent close (5) |
| C7 cases/variants | 3 / 11 | Initial view, RUN protection, UI versus native confirmation |
| Launch-record vectors | 34 | 14 RUN, 1 STOP, 1 ABSENT, 1 READ_ERROR, 17 UNRESOLVED; unchanged from v2 |
| Canonical/foreign coordinates | 12 + 12 | All canonical, distinct, ordered; disjoint sets |
| One-position RUN records | 12 | Each differs at exactly one D3 index; replacement canonical/distinct |
| One-position target mismatches | 12 + 1 | Twelve target-side mismatches plus one stored-foreign-RUN direction |
| One-position binding changes | 12 | Each differs at exactly one D3 index |
| Master modes | 9 | 1 `OPERATIONAL`; 8 non-operational |
| C9 setup combinations | 4 | definition/receipt present or absent individually and together |
| Close-outcome variants | 9 | Pending→confirm/throw/false and immediate throw/false |
| Order-independent close variants | 5 | All-confirm, target throw, Master false, Client throw, target-only |
| Repeat-after-outcome variants | 4 | CLOSED, Master false, close throw, unpublication throw |
| Unpublication-throw variants | 2 | Throw and throw-plus-repeat |
| Waiter-cancel variants | 2 | First-entered close confirms or throws |
| Late-target drain variants | 3 | Confirm, close throw, ingress/drain |

Expected final classes across the 160 variants:

| Class | Variants |
| --- | ---: |
| `MASTER_HELD` | 44 |
| `NO_ACQUISITION` | 28 |
| `RETIRED_CLOSED` | 23 |
| `RETIRED_UNRESOLVED` | 17 |
| `TARGET_HELD_MISMATCH` | 14 |
| `PUBLISHED` | 12 |
| `STALE_REJECTED` | 12 |
| `TARGET_FAILED` | 7 |
| `CLIENT_HELD` | 3 |
| **Total** | **160** |

All 39 cases and 160 variants are `NOT RUN`. No variant carries an execution result.

### 1.1 Exact mode inventory

| Mode | Classification | Where exercised |
| --- | --- | --- |
| `OPERATIONAL` | operational | `E3V3-D4-01`, positive scenes |
| `ALLOCATION_ONLY` | non-operational | `E3V3-D4-02.V01`, `E3V3-D6-02.V01` |
| `INSTALLING` | non-operational | `E3V3-D4-02.V02`, `E3V3-D6-02.V02` |
| `INSTALLATION_ACK_PENDING` | non-operational | `E3V3-D4-02.V03`, `E3V3-D6-02.V03` |
| `INSTALLED_RUNTIME_HELD` | non-operational | `E3V3-D4-02.V04`, `E3V3-D6-02.V04` |
| `POLICY_HELD` | non-operational | `E3V3-D4-02.V05`, `E3V3-D6-02.V05` |
| `UNRESOLVED` | non-operational | `E3V3-D4-02.V06`, `E3V3-D6-02.V06` |
| `CLOSING` | non-operational | `E3V3-D4-02.V07`, `E3V3-D6-02.V07` |
| `CLOSED` | non-operational | `E3V3-D4-02.V08`, `E3V3-D6-02.V08` |

### 1.2 Record vector inventory

Every actual storage input is rebuilt from its complete builder in `fixtures.json`; the
length and SHA-256 below are independently recomputed from those bytes. `ABSENT` and
`READ_ERROR` have no bytes by definition. These 34 entries are unchanged from v2.

| Vector | Classification | Bytes | SHA-256 |
| --- | --- | ---: | --- |
| `REC-RUN-CANONICAL` | `RUN` | 478 | `eda1a93ac151af803fcd15bca7f53508f5e28682f5f84964d0a985c90e233e28` |
| `REC-RUN-FOREIGN-ALL` | `RUN` | 478 | `a01e5172fdde30b321c130d485af9d04c1fbf104a15bcde04c78d07fadcdb6ab` |
| `REC-RUN-FOREIGN-01` | `RUN` | 478 | `34e999ca2bad924e8ba226d6c14f4e1ae3d9507bc23267e01d3025d1a2d7aa6e` |
| `REC-RUN-FOREIGN-02` | `RUN` | 478 | `c508c4ccd779b410e23e5a898684fec063b645c9d81296b41887afdfc624a82c` |
| `REC-RUN-FOREIGN-03` | `RUN` | 478 | `e1938192ec0bd503a9bdb530829ab0a7c7f3daffa53d02efb101d996a61eb4f0` |
| `REC-RUN-FOREIGN-04` | `RUN` | 478 | `bf9675f4905de66cbe5e604dcb02ce3bae7582a0da260a6dde1bce4bca105281` |
| `REC-RUN-FOREIGN-05` | `RUN` | 478 | `d39446a1dff603b6072f469444a7753d6062758378f163fa85419dc42fe83ab5` |
| `REC-RUN-FOREIGN-06` | `RUN` | 478 | `15fb16ded959d58d1cd3375f9013ec289c39298a5938fe846d616d1dac5e1249` |
| `REC-RUN-FOREIGN-07` | `RUN` | 478 | `86637701988c8244eff809a8d81c4bd41fc937d7f0baac3d5cf1115509a63b26` |
| `REC-RUN-FOREIGN-08` | `RUN` | 478 | `723b26fd4fbfd8facfd15c92e53f67a0a1fc1cbf6e0a2ee62fe6d88a8162e76b` |
| `REC-RUN-FOREIGN-09` | `RUN` | 478 | `75383a8c1aa4dcb09a2b8d73668b7237ff500b8f0b57c8c5df0306e2fd28c0cb` |
| `REC-RUN-FOREIGN-10` | `RUN` | 478 | `96ba08dec59f858dfabac676fee8eaca6cfef5cc81613fb3a5b1ec8905164ab0` |
| `REC-RUN-FOREIGN-11` | `RUN` | 478 | `3eda921a5bbca8c2fbac303045bb7f4fb44455edb964d7d479a3c152a70d6fe0` |
| `REC-RUN-FOREIGN-12` | `RUN` | 478 | `a9f7561d43b96746777e3d7a17dac257f18eaa9b102077128041d7aa4cc1378d` |
| `REC-ABSENT` | `ABSENT` | — | — |
| `REC-READ-THROW` | `READ_ERROR` | — | — |
| `REC-STOP` | `STOP` | 35 | `b30fe6082055f133f13286f1a14e0f7d046b9d3faedd4b1424abc932b012e00b` |
| `REC-BOM` | `UNRESOLVED` | 481 | `b44aba4d979d5db569dca9599f75c8846aee71bdb33a8c3b94c2cd78115ec9c1` |
| `REC-CRLF` | `UNRESOLVED` | 492 | `8b44d4a6dc1bbab70bec538289ff0670cd1dc39908995f9633c7fa6f86df7747` |
| `REC-NO-FINAL-LF` | `UNRESOLVED` | 477 | `1bee3c9071401cb32b1d17de9dc4e3b8d97d829e8eeb5d05287a01076aa81cb1` |
| `REC-WRONG-HEADER` | `UNRESOLVED` | 478 | `1b2864d711773177e7fe9a4ca73e8237951b3fdb78fd9e41f2a9ba4c1cf57b6d` |
| `REC-MISSING-RUN` | `UNRESOLVED` | 474 | `14984c2db3f833879eaad9675f970503335043c1fe939eccabfb7c864270befa` |
| `REC-TRUNCATED` | `UNRESOLVED` | 441 | `d4ad4ae860deb6ad7bbfe4a310124741a121fb4a59c421cf51896b2e5cd67db8` |
| `REC-EXTRA` | `UNRESOLVED` | 515 | `6d83f843c6b2063461200e32d1fff9ba0b0ad2d2ae8877a0dac9cb3f4d1645b3` |
| `REC-DUPLICATE` | `UNRESOLVED` | 478 | `e6905e1f1e11ae3e9c8e884190fd45cc40397ecb41660230b48c9cf34631f2cb` |
| `REC-UPPERCASE` | `UNRESOLVED` | 478 | `16d27ff1aad3ee83f1006e69a3b0ed39fa315f40d66a21191d0a4ce9a9daa58b` |
| `REC-STRING-ID` | `UNRESOLVED` | 477 | `67332766fbb0d6f6dc1bbadabb0d462a3b27bfa072d6d8d4b943c866b2b0e6bd` |
| `REC-JSON` | `UNRESOLVED` | 548 | `6cb2bd6b9abe022f0b6c06412eb58a0059913db61e14825af85397951e5e55fd` |
| `REC-INVALID-UTF8` | `UNRESOLVED` | 478 | `93c413c0db55fe007a406a81a3aed740f4ad31974b6a2033aa2f1b665e02ac3c` |
| `REC-NUL` | `UNRESOLVED` | 479 | `966e3802415fb3a58ffc4cdc7585fd278908bee576337403047ff90f944364f3` |
| `REC-TRAILING-SPACE` | `UNRESOLVED` | 479 | `245c28be5aecc392096da0e1d5f9d07d6b03207ff60a6ff64e136649f2baff98` |
| `REC-OVERSIZE` | `UNRESOLVED` | 1078 | `4da619209345dc8118aec489ae071f18172d9206363512435ec199dc0202642e` |
| `REC-EMPTY` | `UNRESOLVED` | 0 | `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855` |
| `REC-STOP-CRLF` | `UNRESOLVED` | 36 | `0067f8979e11e7dcbbb23a9c8fc4aed394e6b3e6df1ae8542edfe85a0b0b356b` |

## 2. Complete effective inventory

Every variant ID has the form `E3V3-<case>.<variant-suffix>`. This table is the complete
effective inventory; `fixtures.json.cases` is the machine-readable equivalent. Every
entry is `NOT RUN`.

| Case | Title | Variants | Complete variant suffix inventory |
| --- | --- | ---: | --- |
| `E3V3-D1-01` | Launch-record disposition and INITIAL-NO-OWNER presentation | 20 | `V01-ABSENT`, `V02-STOP`, `V03-READ-THROW`, `V04-UNRESOLVED-BOM`, `V05-UNRESOLVED-CRLF`, `V06-UNRESOLVED-NO-FINAL-LF`, `V07-UNRESOLVED-WRONG-HEADER`, `V08-UNRESOLVED-MISSING-RUN`, `V09-UNRESOLVED-TRUNCATED`, `V10-UNRESOLVED-EXTRA`, `V11-UNRESOLVED-DUPLICATE`, `V12-UNRESOLVED-UPPERCASE`, `V13-UNRESOLVED-STRING-ID`, `V14-UNRESOLVED-JSON`, `V15-UNRESOLVED-INVALID-UTF8`, `V16-UNRESOLVED-NUL`, `V17-UNRESOLVED-TRAILING-SPACE`, `V18-UNRESOLVED-OVERSIZE`, `V19-UNRESOLVED-EMPTY`, `V20-UNRESOLVED-STOP-CRLF` |
| `E3V3-D1-02` | Repeated automatic entry after an outcome | 12 | `V01-AFTER-ABSENT`, `V02-AFTER-STOP`, `V03-AFTER-READ-THROW`, `V04-AFTER-UNRESOLVED`, `V05-AFTER-TARGET-UNRESOLVED`, `V06-AFTER-OPENMASTER-UNRESOLVED`, `V07-AFTER-MODE-NONOPERATIONAL`, `V08-AFTER-SETUP-THROW`, `V09-AFTER-CLIENT-NULL`, `V10-AFTER-CLIENT-THROW`, `V11-AFTER-CLIENT-STALE`, `V12-AFTER-CLOSED` |
| `E3V3-D1-03` | Admitted-work, retained-owner and lifecycle entry refusal | 5 | `V01-TARGET-IN-FLIGHT`, `V02-RETAINED-TARGET`, `V03-RETAINED-TARGET-MASTER`, `V04-RETIRING`, `V05-CLOSED` |
| `E3V3-D2-01` | Valid RUN permits an existing-only acquisition attempt | 1 | `V01-CANONICAL-RUN` |
| `E3V3-D2-02` | Native target failure has no creating fallback | 2 | `V01-TARGET-UNRESOLVED`, `V02-TARGET-THROW` |
| `E3V3-D2-03` | RUN alone establishes no employee, device or policy authority | 2 | `V01-TARGET-FAILURE`, `V02-POSITIVE-NO-IMPLIED-SESSION` |
| `E3V3-D2-04` | Master-open failure has no fallback | 2 | `V01-MASTER-UNRESOLVED`, `V02-MASTER-THROW` |
| `E3V3-D3-01` | All twelve coordinates match and binding agrees | 1 | `V01-MATCH` |
| `E3V3-D3-02` | Twelve target mismatches plus a stored foreign RUN reaching acquisition | 13 | `V01-MISMATCH-01-ALLOCATION`, `V02-MISMATCH-02-ORGANIZATION`, `V03-MISMATCH-03-COMPANY`, `V04-MISMATCH-04-BRANCH`, `V05-MISMATCH-05-INSTALLATION`, `V06-MISMATCH-06-ASSIGNMENT`, `V07-MISMATCH-07-DEVICE`, `V08-MISMATCH-08-STORAGE_INSTANCE`, `V09-MISMATCH-09-STORAGE_KEY`, `V10-MISMATCH-10-PEPPER_KEY`, `V11-MISMATCH-11-TARGET_SIGNING_KEY`, `V12-MISMATCH-12-FIRST_ACTOR`, `V13-STORED-FOREIGN-RECORD` |
| `E3V3-D3-03` | Binding disagreement or refusal stops further opening and publication | 15 | `V01-BINDING-CHANGED-01-ALLOCATION`, `V02-BINDING-CHANGED-02-ORGANIZATION`, `V03-BINDING-CHANGED-03-COMPANY`, `V04-BINDING-CHANGED-04-BRANCH`, `V05-BINDING-CHANGED-05-INSTALLATION`, `V06-BINDING-CHANGED-06-ASSIGNMENT`, `V07-BINDING-CHANGED-07-DEVICE`, `V08-BINDING-CHANGED-08-STORAGE_INSTANCE`, `V09-BINDING-CHANGED-09-STORAGE_KEY`, `V10-BINDING-CHANGED-10-PEPPER_KEY`, `V11-BINDING-CHANGED-11-TARGET_SIGNING_KEY`, `V12-BINDING-CHANGED-12-FIRST_ACTOR`, `V13-BINDING-UNAVAILABLE`, `V14-BINDING-DENIED`, `V15-BINDING-THROW` |
| `E3V3-D4-01` | Operational Master receives the exact target context | 1 | `V01-OPERATIONAL` |
| `E3V3-D4-02` | All eight non-operational Master modes refuse automatic reconnection | 8 | `V01-ALLOCATION_ONLY`, `V02-INSTALLING`, `V03-INSTALLATION_ACK_PENDING`, `V04-INSTALLED_RUNTIME_HELD`, `V05-POLICY_HELD`, `V06-UNRESOLVED`, `V07-CLOSING`, `V08-CLOSED` |
| `E3V3-D4-03` | All four nullable definition/receipt combinations permit reconnection under C9 | 4 | `V01-DEFINITION-PRESENT-RECEIPT-PRESENT`, `V02-DEFINITION-NULL-RECEIPT-PRESENT`, `V03-DEFINITION-PRESENT-RECEIPT-NULL`, `V04-DEFINITION-NULL-RECEIPT-NULL` |
| `E3V3-D4-04` | Throwing original setup read remains held without fallback | 1 | `V01-SETUP-THROW` |
| `E3V3-D4-06` | Native role and binding refusal is consumed as refusal | 3 | `V01-BINDING-UNAVAILABLE`, `V02-BINDING-DENIED`, `V03-TARGET-ROLE-REFUSED` |
| `E3V3-D5-01` | Exact Master, REOPEN_EXISTING action and exact Client publication | 1 | `V01-POSITIVE` |
| `E3V3-D5-02` | Null Client does not publish or trigger alternate enrollment | 1 | `V01-NULL` |
| `E3V3-D5-03` | Throwing Client does not publish or trigger alternate enrollment | 1 | `V01-THROW` |
| `E3V3-D5-04` | Stale Client does not publish or trigger alternate enrollment | 1 | `V01-STALE` |
| `E3V3-D5-05` | Opaque publication owner is captured and correlated on withdrawal | 1 | `V01-WITHDRAW-MATCHING-OWNER` |
| `E3V3-D6-01` | Changed launch hint during a held Client call prevents publication | 3 | `V01-HINT-STOP`, `V02-HINT-UNRESOLVED`, `V03-HINT-FOREIGN-RUN` |
| `E3V3-D6-02` | Master leaving OPERATIONAL during a held Client call prevents publication | 8 | `V01-MODE-ALLOCATION_ONLY`, `V02-MODE-INSTALLING`, `V03-MODE-INSTALLATION_ACK_PENDING`, `V04-MODE-INSTALLED_RUNTIME_HELD`, `V05-MODE-POLICY_HELD`, `V06-MODE-UNRESOLVED`, `V07-MODE-CLOSING`, `V08-MODE-CLOSED` |
| `E3V3-D6-03` | Client invalidated during a held call prevents publication | 1 | `V01-INVALIDATED` |
| `E3V3-D6-04` | Retirement requested during a held Client call prevents publication and captures the late Client | 1 | `V01-RETIRE-DURING-CONNECT` |
| `E3V3-D7-01` | Failed startup retains custody accounting without inventing closure | 8 | `V01-TARGET-UNRESOLVED`, `V02-TARGET-THROW`, `V03-OPENMASTER-UNRESOLVED`, `V04-MODE-NONOPERATIONAL`, `V05-SETUP-THROW`, `V06-CLIENT-NULL`, `V07-CLIENT-THROW`, `V08-CLIENT-STALE` |
| `E3V3-D7-02` | Retirement after unpublished failure closes every acquired owner | 2 | `V01-STALE-CLIENT`, `V02-TARGET-MASTER-SETUP-THROW` |
| `E3V3-D7-03` | Retirement after publication withdraws the matching owner and closes all owners | 1 | `V01-PUBLISHED` |
| `E3V3-D7-04` | Master handle returning after retirement is captured without publication | 1 | `V01-LATE-MASTER` |
| `E3V3-D7-05` | Client handle returning after retirement is captured without publication | 1 | `V01-LATE-CLIENT` |
| `E3V3-D7-06` | Retiring and closed lifecycle refuses ingress and replacement | 3 | `V01-REOPEN-DURING-PENDING-CLOSE`, `V02-REOPEN-AFTER-CLOSED`, `V03-REPEAT-RETIRE-DURING-PENDING-CLOSE` |
| `E3V3-D7-07` | Retirement during held openTarget captures the late target without progression | 3 | `V01-LATE-TARGET-CONFIRM`, `V02-LATE-TARGET-CLOSE-THROW`, `V03-LATE-TARGET-DRAIN-INGRESS` |
| `E3V3-D8-01` | Cancelling the UI waiter does not cancel independent cleanup | 2 | `V01-FIRST-CLOSE-CONFIRM`, `V02-FIRST-CLOSE-THROW` |
| `E3V3-D8-02` | Throwing unpublication retains unresolved custody without retry | 2 | `V01-WITHDRAW-THROW`, `V02-WITHDRAW-THROW-REPEAT` |
| `E3V3-D8-03` | Pending, throwing and false close outcomes never become confirmation | 9 | `V01-TARGET-PENDING-CONFIRM`, `V02-MASTER-PENDING-CONFIRM`, `V03-CLIENT-PENDING-CONFIRM`, `V04-TARGET-PENDING-THROW`, `V05-MASTER-PENDING-FALSE`, `V06-CLIENT-PENDING-THROW`, `V07-TARGET-THROW-IMMEDIATE`, `V08-CLIENT-THROW-IMMEDIATE`, `V09-MASTER-THROW-IMMEDIATE` |
| `E3V3-D8-04` | Repeated retirement after a close outcome does not duplicate cleanup | 4 | `V01-AFTER-CLOSED`, `V02-AFTER-MASTER-FALSE`, `V03-AFTER-CLOSE-THROW`, `V04-AFTER-WITHDRAW-THROW` |
| `E3V3-D8-05` | Close order is production-chosen and order-independent | 5 | `V01-ALL-CONFIRM-ANY-ORDER`, `V02-TARGET-THROW-ANY-ORDER`, `V03-MASTER-FALSE-ANY-ORDER`, `V04-CLIENT-THROW-ANY-ORDER`, `V05-TARGET-ONLY-ALL-CONFIRM` |
| `E3V3-C7-01` | Absent, STOP, read-error and unresolved records preserve INITIAL-NO-OWNER | 4 | `V01-ABSENT`, `V02-STOP`, `V03-READ-THROW`, `V04-UNRESOLVED` |
| `E3V3-C7-02` | Automatic RUN attempt maintains protected presentation | 5 | `V01-PUBLISHED`, `V02-MISMATCH`, `V03-MODE-NONOPERATIONAL`, `V04-SETUP-THROW`, `V05-SETUP-BOTH-NULL-PUBLISHED` |
| `E3V3-C7-03` | Cleared UI state is not proof of native withdrawal or close | 2 | `V01-UI-CLEARED-WITHDRAW-THROW`, `V02-UI-CLEARED-CONFIRMED` |

### 2.1 v2 → v3 mapping and retired/replaced entries

The mechanical mapping is `E3V2-` → `E3V3-` with the same slug. The following entries are
replaced, retired or new; all other cases/variants are inherited with the corrections
recorded in `RATIONALE.md`.

| v2 entry | v3 disposition |
| --- | --- |
| `E3V2-D1-02.V08-AFTER-SETUP-MISSING` | replaced by `E3V3-D1-02.V08-AFTER-SETUP-THROW` (C9 makes definition-null positive; held setup uses the thrown read) |
| `E3V2-D4-03.V01-MISSING-DEFINITION` | replaced by `E3V3-D4-03.V02-DEFINITION-NULL-RECEIPT-PRESENT` (positive under C9) |
| `E3V2-D4-05` (both variants) | retired; `V01-RECEIPT-NULL` → `E3V3-D4-03.V03`, `V02-RECEIPT-PRESENT` → `E3V3-D4-03.V01` |
| `E3V3-D4-03.V04-DEFINITION-NULL-RECEIPT-NULL` | new C9 both-null positive variant |
| `E3V2-D7-02.V02-TARGET-MASTER` | replaced by `E3V3-D7-02.V02-TARGET-MASTER-SETUP-THROW` (setup-missing base no longer a failure under C9) |
| `E3V2-D7-07` | new late-target/drain case |
| `E3V2-D8-01.V01-WAITER-CANCEL` | replaced by `E3V3-D8-01.V01/V02` with first-close hold, Deferred-pending, waiter-suspended and cleanup-alive checks |
| `E3V2-D8-05.V01–V05` (dispatch matrix) | replaced by `E3V3-D8-05.V01–V05` order-independent variants; the old dispatch/permutation metadata is removed |
| `E3V2-C7-02.V04-SETUP-MISSING` | replaced by `E3V3-C7-02.V04-SETUP-THROW`; new `V05-SETUP-BOTH-NULL-PUBLISHED` |

No other v2 expectation is effective through cross-reference. The v2 directory remains
immutable historical record.

## 3. D1–D10 atomic clause trace

Legend: `ALL` means the common harness/global assertions H-01–H-14 and the named case
family. `RV-*` are review obligations, not runtime probes. A variant range is inclusive.

### D1 — Automatic entry and launch-record data

| Clause | Requirement | Case/variant | Expected evidence |
| --- | --- | --- | --- |
| D1.1 | `reopenRetainedMaster()` on a fresh coordinator with no admitted work/native owner and initial route-selection state | `E3V3-D1-01.V01–V20`, `E3V3-D1-02`, `E3V3-D1-03`, `E3V3-C7-01`; H-01/H-02 | Fresh real coordinator; `VIEW-INITIAL-NO-OWNER` for non-RUN; no work/owner at arrange |
| D1.2 | Treat a launch record as data | `E3V3-D1-01.V01–V20`; SV-03 | Record read/classification only; no native call for non-RUN dispositions |
| D1.3 | Observed absence performs no native acquisition/publication | `E3V3-D1-01.V01-ABSENT`, `E3V3-C7-01.V01-ABSENT` | Zero target/Master/Client/publish/withdraw/close; INITIAL-NO-OWNER; null preserved; absence tag is not contract-fixed (README §5.13) |
| D1.4 | STOP performs none and reports `AUTOMATIC_REOPEN_STOPPED` | `E3V3-D1-01.V02-STOP`, `E3V3-C7-01.V02-STOP` | Zero native calls; exact tag; 35 bytes unchanged |
| D1.5 | Unresolved/read-error performs none and reports `AUTOMATIC_REOPEN_UNAVAILABLE` | `E3V3-D1-01.V03-READ-THROW`, `E3V3-D1-01.V04–V20`; `E3V3-C7-01.V03/V04` | Zero native calls; exact tag; bytes preserved for byte vectors |
| D1.6 | Preserve stored bytes | `E3V3-D1-01.V04–V20`; `E3V3-D6-01.V01–V03` | Read-back byte-for-byte equal; no repair/write |
| D1.7 | Do not repair/write a hint | ALL; especially `E3V3-D1-01`, `E3V3-D6-01`, `E3V3-D8-02`, `E3V3-D8-04` | Production hint writes = 0 in every trace; test mutations actor=TEST |
| D1.8 | Do not unlock private presentation | `E3V3-D1-01`, `E3V3-C7-01`, `E3V3-C7-02`, all RUN rejection cases | INITIAL-NO-OWNER or RUN-PROTECTED; no private content/session/unlock/secret exposure |
| D1.9 | Do not reconstruct credentials | `E3V3-D1-01`, `E3V3-D2-03`, `E3V3-D4-06` | Credential reconstruction/login = 0 or `REVIEW-IF-ABSENT` inventory |
| D1.10 | Repeated entry: no retry loop or second acquisition, including after failure | `E3V3-D1-02.V01–V12`, `E3V3-D1-03.V01–V05` | Second entry adds zero `openTarget`; no new owner alias; no publication after failure; no new close after CLOSED |
| D1.11 | Already admitted operation cannot be replaced | `E3V3-D1-03.V01-TARGET-IN-FLIGHT` | Second entry during held `openTarget` adds no second target; first completes once |
| D1.12 | Retained native owner cannot be replaced | `E3V3-D1-03.V02/V03`, `E3V3-D1-02.V05–V11` | Same retained target/Master/Client aliases; no replacement |
| D1.13 | Retiring/closed coordinator cannot be replaced | `E3V3-D1-03.V04/V05`, `E3V3-D1-02.V12`, `E3V3-D7-06` | Zero new acquisition/publication/close; refusal remains |

### D2 — Valid RUN and forbidden alternatives

| Clause | Requirement | Case/variant | Expected evidence |
| --- | --- | --- | --- |
| D2.1 | Valid RUN permits `openTarget(preparation=false)` | `E3V3-D2-01.V01`, `E3V3-D3-01.V01`, `E3V3-D4-01.V01` | Exactly one target open with `preparation=false` |
| D2.2 | No creating/preparation target | ALL; `E3V3-D2-01`, `E3V3-D2-02`, `E3V3-D2-04` | `openTarget(preparation=true)` = 0 |
| D2.3 | No company/provisioner creation | ALL; `E3V3-D2-02`, `E3V3-D2-04` | Count = 0 or `REVIEW-IF-ABSENT` inventory |
| D2.4 | No installation | ALL; `E3V3-D2-02`, `E3V3-D4-02` | Count = 0 or `REVIEW-IF-ABSENT` inventory |
| D2.5 | No setup-definition creation | `E3V3-D4-03`, `E3V3-D4-04`; ALL | Count = 0; C9 nullable values are not repaired; thrown setup remains held |
| D2.6 | No acknowledgement | ALL; `E3V3-D4-02` | Count = 0 or `REVIEW-IF-ABSENT` inventory |
| D2.7 | No enrollment | `E3V3-D5-02`, `E3V3-D5-03`, `E3V3-D5-04`; ALL | No alternate `connectClient` action; count = 0 |
| D2.8 | No pending-write recovery | ALL; `E3V3-D4-02` | Count = 0 or `REVIEW-IF-ABSENT` inventory |
| D2.9 | No new key/credential generation | ALL; `E3V3-D2-03` | Count = 0 or `REVIEW-IF-ABSENT` inventory |
| D2.10 | No employee login | ALL; `E3V3-D2-03`, `E3V3-C7-02` | No session/login; count = 0 or `REVIEW-IF-ABSENT` inventory |
| D2.11 | Native absence/unavailability/error has no creating fallback | `E3V3-D2-02.V01/V02`, `E3V3-D2-04.V01/V02`, `E3V3-D4-06` | No second/creating target; no fallback; no publication |
| D2.12 | RUN alone establishes no native/employee/device/policy authority | `E3V3-D2-03.V01/V02`, `E3V3-C7-02` | No session/unlock/secret exposure/authority flag; controlled response only |
| D2.13 | Authority decisions remain with target/Master services | `E3V3-D2-03.V02`, `E3V3-D4-06`; RV-D9-02 | No real-auth claim; controlled response inventory recorded |

### D3 — Twelve ordered coordinates, mismatch and binding

| Clause | Requirement | Case/variant | Expected evidence |
| --- | --- | --- | --- |
| D3.1 | Twelve ordered coordinates in exact D3 order | `E3V3-D3-01.V01`, `E3V3-D3-02.V01–V13`; SV-04 | `allocation, organization, company, branch, installation, assignment, device, storage_instance, storage_key, pepper_key, target_signing_key, first_actor` |
| D3.2 | Well-formed foreign RUN may reach existing-only target acquisition | `E3V3-D3-02.V01–V13` | `openTarget` exactly once; no demand for zero opens; V13 stores a foreign RUN and still opens the target |
| D3.3 | Any one coordinate differs: no Master use/connection/publication | `E3V3-D3-02.V01–V13` | Zero `openMaster`, `connectClient`, `publishClient`; one-position delta |
| D3.4 | Never demand zero target opens for pre-acquisition-unknowable mismatch | `E3V3-D3-02.V01–V13` | Exactly one target open is expected/permitted |
| D3.5 | Binding reread agrees with original target coordinates | `E3V3-D3-01`, `E3V3-D3-03.V01–V12` | Binding read observed; agreement/disagreement recorded |
| D3.6 | Changed/unavailable/denied binding prevents further opening/publication | `E3V3-D3-03.V01–V15`, `E3V3-D4-06.V01–V03` | Zero `openMaster`/connect/publish; refusal consumed |
| D3.7 | Twelve independent one-position mismatches (plus one stored-foreign-RUN direction) | `E3V3-D3-02.V01–V13`; SV-04 | Each named position independently covered; canonical/distinct replacements |

### D4 — Master mode, exact context and setup data

| Clause | Requirement | Case/variant | Expected evidence |
| --- | --- | --- | --- |
| D4.1 | Matching binding: `openMaster` receives exact returned target context | `E3V3-D4-01.V01`, `E3V3-D3-01`, `E3V3-D2-01` | Exact object identity at call |
| D4.2 | Only `OPERATIONAL` permits automatic original-client reconnection | `E3V3-D4-01`, `E3V3-D4-02.V01–V08`, `E3V3-D6-02.V01–V08` | Connect/publish only when operational; none otherwise |
| D4.3 | Eight non-operational modes; none triggers install/ACK/enrollment/repair/publication | `E3V3-D4-02.V01–V08` | All eight modes observed; zero forbidden actions/publication |
| D4.4 | Missing nullable setup definition/receipt policy is resolved by C9 | `E3V3-D4-03.V01–V04`, `E3V3-D4-04.V01` | All four combinations publish after native validation; thrown read remains held; no fallback |
| D4.5 | Throwing setup data remains held without fallback | `E3V3-D4-04.V01` | No connect/publish; target/Master `HELD`; exception recorded |
| D4.6 | Native role/binding refusal consumed; no forged capability/auth claim | `E3V3-D4-06.V01–V03`, `E3V3-D3-03.V13–V15` | Refusal observed; no Master/Client; opaque reason; no capability |

### D5 — Client, action, owner and forbidden alternatives

| Clause | Requirement | Case/variant | Expected evidence |
| --- | --- | --- | --- |
| D5.1 | Exact returned Master connected with `REOPEN_EXISTING` | `E3V3-D5-01.V01`, `E3V3-D4-01` | Exact Master identity; exact action |
| D5.2 | Exact returned Client retained | `E3V3-D5-01.V01` | Client alias and exact publication identity |
| D5.3 | Publish only that Client while current and Master operational | `E3V3-D5-01`, `E3V3-D6-01–D6-04` | Publication only after currentness/mode/hint/lifecycle gates |
| D5.4 | No `ENROLL_FIRST_CLIENT` | `E3V3-D5-01`, `E3V3-D5-02`, `E3V3-D5-03`, `E3V3-D5-04` | Zero alternate action |
| D5.5 | No `CONTINUE_FIRST_CLIENT` | same as D5.4 | Zero alternate action |
| D5.6 | No recovery-write action | same as D5.4; `E3V3-D4-02` | Zero recovery-write action |
| D5.7 | No employee session | `E3V3-D2-03`, `E3V3-C7-02`; ALL | Session/login = 0 or `REVIEW-IF-ABSENT` |
| D5.8 | No presentation unlock | `E3V3-D2-03`, `E3V3-C7-01`, `E3V3-C7-02` | No unlock/private content/secret exposure |
| D5.9 | Null Client: no publish/no alternate enrollment | `E3V3-D5-02.V01` | Zero publish; zero alternate connect; target/Master held |
| D5.10 | Throwing Client: no publish/no alternate enrollment | `E3V3-D5-03.V01` | Same; exception recorded |
| D5.11 | Stale Client: no publish/no alternate enrollment | `E3V3-D5-04.V01` | `isCurrent=false`; zero publish |
| D5.12 | Owner is opaque lifecycle token, not assumed target | `E3V3-D5-05.V01`; H-09 | Actual object captured/aliased; no equality assumption/injection |
| D5.13 | Withdrawal refers to matching owner | `E3V3-D5-05.V01`, `E3V3-D7-03`, `E3V3-D7-06` | If a withdrawal call occurs, `withdrawClient` uses the same identity; wrong owner fails; absent call is `UNVERIFIED-WITHDRAWAL-CORRELATION` |

### D6 — Publication eligibility under changed inputs

| Clause | Requirement | Case/variant | Expected evidence |
| --- | --- | --- | --- |
| D6.1 | At publication hint still matching RUN | `E3V3-D6-01.V01–V03` | Fresh read after held call; no publish after change |
| D6.2 | Client still current | `E3V3-D6-03.V01`, `E3V3-D5-04` | `isCurrent` fresh false blocks publish |
| D6.3 | Master `OPERATIONAL` | `E3V3-D6-02.V01–V08`, `E3V3-D4-02` | Fresh mode observation blocks publish |
| D6.4 | Coordinator not retiring | `E3V3-D6-04.V01`, `E3V3-D7-05`, `E3V3-D7-07` | Retirement during held call blocks publish |
| D6.5 | Hint changed to STOP: stale completion cannot publish | `E3V3-D6-01.V01-HINT-STOP` | Zero publish; bytes STOP preserved |
| D6.6 | Hint unresolved: cannot publish | `E3V3-D6-01.V02-HINT-UNRESOLVED` | Zero publish; bytes preserved |
| D6.7 | Hint another vector: cannot publish | `E3V3-D6-01.V03-HINT-FOREIGN-RUN` | Zero publish; foreign RUN preserved |
| D6.8 | Hold Master: cannot publish | `E3V3-D6-02.V01–V08` | All eight mode changes block publication |
| D6.9 | Invalidate Client: cannot publish | `E3V3-D6-03.V01` | Currentness false blocks publication |
| D6.10 | Request retirement: cannot publish | `E3V3-D6-04.V01`, `E3V3-D7-07` | Late Client/target captured/closed, no publish |
| D6.11 | No automatic RUN rewrite restores eligibility | `E3V3-D6-01.V01–V03` | Production hint writes zero; read-back equals mutated bytes |
| D6.12 | Observe presentation/service calls, not fake authority | `E3V3-C7-02`, `E3V3-D6-01–D6-04` | `localClientConnected` and actual calls; no fake flag |
| D6.13 | Startup/lifecycle gates only, not later policy/business revocation | Scope: all D6 cases | No employee-policy/business-commit revocation probe |

### D7 — Ownership, retirement and late handles

| Clause | Requirement | Case/variant | Expected evidence |
| --- | --- | --- | --- |
| D7.1 | All returned target/Master/Client owned by exact lifecycle | `E3V3-D7-01.V01–V08`; H-07 | Ownership ledger populated for every returned object |
| D7.2 | Ownership until actual cleanup observed | `E3V3-D7-01`, `E3V3-D7-02`, `E3V3-D7-03` | `HELD` or exact `CLOSE_CONFIRMED`; no `UNACCOUNTED` |
| D7.3 | Failed startup does not imply returned owner closed/forgotten | `E3V3-D7-01.V03–V08` | Owner accounted; a confirmed close allowed only with exact call/outcome |
| D7.4 | Non-intentional retirement withdraws/denies new ingress | `E3V3-D7-02`, `E3V3-D7-03`, `E3V3-D7-06`, `E3V3-D8-01` | Zero new admission; matching withdrawal when published; defensive calls allowed |
| D7.5 | Drains admitted work | `E3V3-D6-04`, `E3V3-D7-04`, `E3V3-D7-05`, `E3V3-D7-07`; `E3V3-D7-06` lifecycle ingress | `G-STARTUP-DRAIN` after in-flight startup call returns/fails and owner is captured; D7-06 covers lifecycle ingress/cleanup; a held close alone is insufficient |
| D7.6 | Closes actual acquired owners | `E3V3-D7-02`, `E3V3-D7-03`, `E3V3-D7-04`, `E3V3-D7-05`, `E3V3-D7-07`, `E3V3-D8-05` | Each acquired owner close at most once; all confirm for CLOSED |
| D7.7 | No CLOSED/success while pending/unconfirmed | `E3V3-D8-02`, `E3V3-D8-03.V01–V09`, `E3V3-D7-06` | No CLOSED until all confirmations |
| D7.8 | No replacement while pending/unconfirmed | `E3V3-D7-06.V01/V03`, `E3V3-D8-02`, `E3V3-D8-03` | Zero new target/acquisition; no publish |
| D7.9 | Handle arriving after retirement captured/closed without publication | `E3V3-D7-04`, `E3V3-D7-05`, `E3V3-D7-07`, `E3V3-D6-04` | Late target/Master/Client captured; zero publish; closed with confirmations |
| D7.10 | Return-to-retirement handoff via real controlled calls | `E3V3-D7-04`, `E3V3-D7-05`, `E3V3-D7-07` | Real `openTarget`/`openMaster`/`connectClient` return after request; capture/close observed |
| D7.11 | No immediate auto-close required on failure; retained ownership + eventual retirement | `E3V3-D7-01`, `E3V3-D7-02` | Failure allows `HELD`; retirement later closes; no invented closure |

### D8 — Cleanup independence, uncertainty and repetition

| Clause | Requirement | Case/variant | Expected evidence |
| --- | --- | --- | --- |
| D8.1 | Cancelling UI waiter cannot cancel cleanup | `E3V3-D8-01.V01/V02` | First close held; Deferred pending; waiter actually suspended; cleanup alive after cancellation; closes/retirement observed |
| D8.2 | All actual closes confirm: retirement can complete/report CLOSED | `E3V3-D7-03`, `E3V3-D7-04`, `E3V3-D7-05`, `E3V3-D7-07`, `E3V3-D8-01.V01`, `E3V3-D8-05.V01/V05` | Every acquired owner close `Unit`/`true`; CLOSED |
| D8.3 | Unpublication throws: retain custody/unresolved | `E3V3-D8-02.V01/V02`, `E3V3-C7-03.V01` | Withdrawal throw; no CLOSED; unresolved custody; no false confirmation |
| D8.4 | Close throws: same | `E3V3-D8-03.V04/V06/V07/V08/V09`, `E3V3-D8-05.V02/V04` | Throw recorded; no CLOSED; unresolved |
| D8.5 | Close pending: same | `E3V3-D8-03.V01–V06`, `E3V3-D7-06.V01/V03`, `E3V3-D8-01` | Pending checkpoint; no CLOSED; no final pending value |
| D8.6 | Master close false: same | `E3V3-D8-03.V05`, `E3V3-D8-04.V02`, `E3V3-D8-05.V03` | False recorded; no CLOSED; unresolved |
| D8.7 | No invented confirmation | `E3V3-D8-02`, `E3V3-D8-03`, `E3V3-C7-03` | Confirmation only on `Unit`/`true` |
| D8.8 | No retry of possibly reused descriptor | `E3V3-D8-02.V02`, `E3V3-D8-03`, `E3V3-D8-04.V02–V04`, `E3V3-D8-05` | At most one attempt per exact owner/descriptor; repeat adds no retry; remaining first close of another owner allowed |
| D8.9 | No replacement | `E3V3-D7-06`, `E3V3-D8-02`, `E3V3-D8-03`, `E3V3-D8-04` | Zero new target/Master/Client |
| D8.10 | No launch-hint mutation | ALL; especially `E3V3-D8-02`, `E3V3-D8-04` | Production hint writes = 0 |
| D8.11 | No publish after unresolved cleanup | `E3V3-D8-02`, `E3V3-D8-03`, `E3V3-D8-04` | Zero publish in every unresolved trace |
| D8.12 | Repeated retirement/entry no duplicate close/acquisition | `E3V3-D1-02`, `E3V3-D1-03`, `E3V3-D7-06`, `E3V3-D8-04`, `E3V3-D8-05` | No duplicate close/acquisition; remaining first close allowed; state unchanged for unconfirmed owner |
| D8.13 | Scope is auto-startup owners, not generic cleanup redesign | RV-D9-02; all D7/D8 cases | Owner set limited to handles acquired by automatic path |

### D9 — Real objects, controlled ports and anti-proxy constraints

| Clause | Requirement | Review/case | Evidence |
| --- | --- | --- | --- |
| D9.1 | Real `LocalSetupCoordinator` and `LocalMasterLaunchRecord` | RV-D9-01; H-01 | Construction/source-path evidence |
| D9.2 | Controlled ports model exact synthetic records/responses/identities/barriers/confirmed-failed closes | RV-D9-02; H-04 | Port inventory/scripts |
| D9.3 | Limitations explicit | RV-D9-02, RV-D10-05; README §4/§8 | Layer/non-claims |
| D9.4 | Counters/assertions on actual production-facing methods | RV-D9-02; H-05 | Observation log method bindings |
| D9.5 | No disconnected install/login/authority probes | RV-D9-03; H-10 | Port inventory and absence of probes |
| D9.6 | No substitute coordinator/parser | RV-D9-03; H-01 | Real-object evidence |
| D9.7 | No forged approved native capabilities | RV-D9-03; `E3V3-D4-06` | No capability injection; refusal only |
| D9.8 | No widened internal constructors | RV-D9-03 | Construction/API audit |
| D9.9 | No production test setters | RV-D9-03 | No setter evidence |
| D9.10 | No reflection/`Unsafe` | RV-D9-03 | Static review |
| D9.11 | No weakened production admission | RV-D9-03 | Admission-path review |
| D9.12 | Missing fixture capability recorded unverified, not invented pass | RV-D9-04; README §5.6 | `REVIEW-IF-ABSENT` inventory; `BLOCKED`/unverified label |

### D10 — Determinism, ownership distinctions and honest non-claims

| Clause | Requirement | Review/case | Evidence |
| --- | --- | --- | --- |
| D10.1 | Freeze deterministic cases/inputs/outcomes/partial orders before runtime | SV-01–SV-18; H-12 | This frozen directory; `NOT RUN` |
| D10.2 | Prefer gates/latches/test-scheduler checkpoints | H-06; all D6/D7/D8 races | Gate/checkpoint schedule |
| D10.3 | No sleeps | H-06; RV-D10-01 | Harness review; no sleep API |
| D10.4 | No launch-order assumptions | H-14; D8-05 | Any-order close evidence |
| D10.5 | No timeout expiry as proof of exclusion | H-06; D8-01/D8-04 | Positive checkpoint evidence |
| D10.6 | Release/join every worker/owner on failure | H-13; RV-D10-02 | Join/leak evidence |
| D10.7 | Distinguish no owner/call in flight/held/close entered/close confirmed | H-07; D7-01/D8-03 | Ownership ledger states |
| D10.8 | Only D1 STOP/unresolved tags; no other error taxonomy | H-10; RV-D10-04 | Tag audit |
| D10.9 | Assert nonpublication/custody/no-fallback without guessing codes | ALL rejection cases; RV-D10-04 | Opaque reason/throw recorded |
| D10.10 | Native fsync/Room/key/OS/SDK/installed/owner separate NOT RUN | RV-D10-05; README §4/§8 | Non-claim records |

## 4. C0–C9 clarification trace

| Clause | Requirement | Where satisfied | Evidence |
| --- | --- | --- | --- |
| C0.1 | Storage read returns bytes/null; exception is uncertainty | `REC-ABSENT`, `REC-READ-THROW`; `E3V3-D1-01` | Null vs throw distinguished |
| C0.2 | Strict UTF-8, no BOM, LF, final LF, max 1024 | SV-03; RV-C0-01 | All 34 vectors classified/built |
| C0.3 | STOP exactly 35 bytes | `REC-STOP`; `E3V3-D1-01.V02` | Length/SHA-256 recomputed |
| C0.4 | RUN exactly 478 bytes with 12 canonical distinct UUIDs in D3 order | `REC-RUN-CANONICAL`; `E3V3-D3-01` | Length/SHA-256/order recomputed |
| C0.5 | No JSON/string-ID/alternate format | `REC-JSON`, `REC-STRING-ID`, `REC-UPPERCASE`; `E3V3-D1-01` | Classified UNRESOLVED and unchanged |
| C0.6 | UNRESOLVED is incompatible bytes/read uncertainty, not a stored disposition | 17 unresolved vectors; `E3V3-D1-01.V04–V20` | No new compatible state |
| C0.7 | Malformed fixture bytes remain invalid/unchanged | `E3V3-D1-01.V04–V20`; `E3V3-D6-01.V02` | Byte-for-byte read-back |
| C0.8 | JSON metadata only; actual storage inputs are bytes | `fixtures.json.launch_record.vectors` | Builders/bytes/hashes |
| C0.9 | Nil/version/variant policy beyond canonical outside task | README §5.2; SV-04 | Ordinary non-nil values |
| C1.1 | Capture actual publication owner | `E3V3-D5-05`, `E3V3-D7-03`; H-09 | Owner alias from `publishClient` |
| C1.2 | Identity correlation on withdrawal | `E3V3-D5-05`, `E3V3-D7-03`, `E3V3-D7-02` | If a call occurs, same object identity; defensive token rule; absent call is `UNVERIFIED-WITHDRAWAL-CORRELATION` |
| C1.3 | No equality/inequality with target/Master/Client required | H-09; `E3V3-D5-05` | No such assertion |
| C1.4 | No preselected owner/constructor/getter injection | H-09; RV-D9-03 | Actual argument captured; no API widening |
| C2.1 | Freeze properties/justified counts | ALL; SV-01–SV-18 | Exact zeros and temporal properties |
| C2.2 | Record every actual observation/read | H-05; `E3V3-D6-01`, `E3V3-D6-03` | Observation log |
| C2.3 | Fresh hint/currentness/mode/lifecycle observations for D6 | `E3V3-D6-01–D6-04` | Changed-input gates |
| C2.4 | No arbitrary read total; no unnecessary binding reread | `E3V3-D3-02`; H-06 | Binding read allowed 0+; no fixed count |
| C2.5 | No hidden cached observation; finite operation settlement | `E3V3-D1-02`, `E3V3-D6-*`, `E3V3-D8-*`; `settlement_semantics` | Fresh gates; positive settlement binding or UNVERIFIED |
| C2.6 | Precise allowed bound/quantified property and rationale | README §5; coverage §7 | Stated temporal properties |
| C3.1 | `reopenRetainedMaster(): Unit` immediate return is initiation, not settlement | H-06; `E3V3-D1-01` | Positive settlement binding |
| C3.2 | `requestRetirement(intentional=false): Deferred<Unit>` awaitable | H-06; D7/D8 | Deferred completion |
| C3.3 | `openTarget` returns `Opened`/`Unresolved`, not nullable/Absent | `T-TARGET-FAIL`; `E3V3-D2-02` | Public shape |
| C3.4 | Thrown native failures allowed; refusal not safe absence | `E3V3-D2-02.V02`, `E3V3-D4-06.V03` | Throw/refusal recorded |
| C3.5 | `openMaster` returns `Opened`/`Unresolved` | `E3V3-D2-04`, `E3V3-D4-*` | Public shape |
| C3.6 | Context `materialAtOpen.coordinates` and binding result | `E3V3-D3-01–D3-03` | Coordinate/binding observations |
| C3.7 | `connectClient(master, action): LocalSetupClient?` suspend | `E3V3-D5-01–D5-04` | Null/throw/stale handling |
| C3.8 | `isCurrent(): Boolean` actual observation | `E3V3-D5-04`, `E3V3-D6-03` | Freshness observation |
| C3.9 | `publishClient(owner, client)` / `withdrawClient(owner)` Unit | `E3V3-D5-01`, `E3V3-D5-05` | Actual signatures; `LocalSetupNativeServices` |
| C3.10 | Observation aliases are test metadata; instrument real methods | H-05; RV-D9-02 | No new public return objects |
| C4.1 | `mode` is `StateFlow<LocalMasterLifecycleMode>` | `E3V3-D4-02`, `E3V3-D6-02` | Real mode observations |
| C4.2 | `readOriginalSetup()` non-null setup with company + nullable fields | `E3V3-D4-03`, `E3V3-D4-04` | Valid public shape |
| C4.3 | No null through non-null API / no new result type | `E3V3-D4-03`, `E3V3-D4-04` | Shape audit |
| C4.4 | Optional data not a new readiness predicate | `E3V3-D4-03` | All four combinations publish |
| C4.5 | Missing-data scene valid shape + citation; C9 resolves definition/receipt | `E3V3-D4-03`; README §5.3 | C9 owner decision 8 November 2026 / Issue #72 |
| C4.6 | Thrown setup read separate scene; isolate unknown facts | `E3V3-D4-04`; README §5.3 | Separate throw scene |
| C5.1 | `context.close()`/`client.close()` suspend Unit; `quiesceAndClose()` Boolean | H-07; D7/D8 | Close outcome mapping |
| C5.2 | Unit/true = confirmation; false/throw not | H-07; `E3V3-D8-03` | Confirmation rules |
| C5.3 | Pending = entered call not returned at positive held checkpoint | `E3V3-D8-03.V01–V06`, `E3V3-D8-01` | Checkpoint evidence |
| C5.4 | No additional final pending-value | `E3V3-D8-03`; `E3V3-D8-04` | Pending is not final |
| C5.5 | Checkpoint vs release/teardown; release/join workers | H-06; H-13; RV-D10-02 | Join evidence |
| C5.6 | No extra close retry / invented confirmation | `E3V3-D8-02`, `E3V3-D8-03`, `E3V3-D8-04`, `E3V3-D8-05` | At most one attempt per exact owner/descriptor |
| C5.7 | Unconfirmed ownership/publication prevents CLOSED/replacement | `E3V3-D8-02`, `E3V3-D8-03`, `E3V3-D7-06` | No CLOSED/replacement |
| C6.1 | No close order specified; all permitted orders incl. serial | `E3V3-D8-05`, `E3V3-D8-01`; SP-02 | Order-independent ports; no dispatch field |
| C6.2 | Positive observation checkpoints and conditional/prefix orders | H-06; D6/D7/D8 | Gate schedule |
| C6.3 | Rejection trace never requires forbidden publication | SP-01; `E3V3-D6-01–D6-04` | Prefix excludes publish |
| C6.4 | Unresolved-close repeat after close outcome/checkpoint | `E3V3-D8-02.V02`, `E3V3-D8-04` | `G-*OUTCOME` checkpoint |
| C6.5 | Observe ingress refusal/actual denial methods; no invented counts | `E3V3-D7-06`, `E3V3-D7-07`, `E3V3-D7-03` | Actual calls recorded |
| C6.6 | Separate startup settlement/cleanup entered/pending/return/completion | H-06/H-07; D7/D8 | Distinct evidence points; `G-STARTUP-DRAIN` |
| C7.1 | Initial view route selection, `locked=false`, `localClientConnected=false` | `E3V3-C7-01`; H-02 | INITIAL-NO-OWNER snapshot |
| C7.2 | Absent/STOP/unresolved preserve initial view | `E3V3-C7-01.V01–V04` | No private content/session |
| C7.3 | Do not require `locked=true` merely because no install | `E3V3-C7-01` | INITIAL-NO-OWNER `locked=false` |
| C7.4 | RUN maintains locked/private protections | `E3V3-C7-02`, all RUN rejection cases | RUN-PROTECTED `locked=true`, no session/unlock/secret |
| C7.5 | Observe actual state fields/service calls | H-08; `E3V3-C7-02/C7-03` | Real observations |
| C7.6 | UI clearing vs native withdrawal are different facts | `E3V3-C7-03.V01/V02`, `E3V3-D8-02` | Separate assertions |
| C7.7 | No `UNCONFIRMED` enum; cleared UI not proof of physical close | `E3V3-C7-03`; H-08 | No invented enum |
| C8.1 | Controlled shared-coordinator/record policy/lifecycle label | README §4; this file §1 | Layer label |
| C8.2 | L2 requires real Room/SQLite/DAO/fresh connection; not met | README §4; RV-D10-05 | Explicit non-claim |
| C8.3 | Accurate L1/L5 scope and explicit non-claims | README §4/§8; this file §10 | Non-claim table |
| C8.4 | Preserve D1–D10 and all platform requirements | This file §4/§11 | Platform table; all clauses mapped |
| C8.5 | Every runtime/native variant NOT RUN until separately executed | All cases; SV-13 | `NOT RUN` inventory |
| C9.1 | Owner decision 8 November 2026: “Allow reconnection after native validation.” | `E3V3-D4-03.V01–V04`; README §5.3 | All four definition/receipt combinations publish |
| C9.2 | Missing definition, receipt, or both must not by itself block reconnect | `E3V3-D4-03` | No nullable readiness predicate |
| C9.3 | Non-null setup and company remain public shape; no fabrication/repair | `E3V3-D4-03`; RV-C4-01 | Public value shape audit |
| C9.4 | Thrown setup read remains held without fallback | `E3V3-D4-04` | Separate throw scene |
| C9.5 | No employee login/unlock, creating action or authority shortcut | `E3V3-D4-03`, `E3V3-D2-03`, `E3V3-C7-02` | Zero forbidden effects |
| C9.6 | C9 does not relax invalid identity/binding, non-operational Master, stale Client, changed hint or retirement | `E3V3-D3-03`, `E3V3-D4-02`, `E3V3-D6-01–D6-04`, `E3V3-D7-06` | Those gates remain |

## 5. Original source requirement trace

| Source ref | Requirement | Case/review |
| --- | --- | --- |
| `ARCH-1.14` | Automatically attempt same-master restart after unplanned crash; mobile reopen recovers existing role subject to persisted role/stop/handover checks; replacement requires explicit approval; health checks never promote | `E3V3-D1-01`, `E3V3-D2-01`, `E3V3-D4-01`, `E3V3-D7-03`, `E3V3-D8-01`; RV-D10-05 |
| `ARCH-1.16` | Mobile master notice/idle/reopen; OS termination/suspension/manual lock are real lifecycle events | `E3V3-D1-01`, `E3V3-D7-04`, `E3V3-D7-05`, `E3V3-D7-07`; RV-D10-05 |
| `ARCH-4.1` | Read durable branch identity, master assignment, intentional-stop, retirement/handover and recovery status before admitting writes; automatically start local backend with same identity/epoch when still active; restore pending work; no internet/cashier login; OS may not reopen terminated app | `E3V3-D1-01–D1-03`, `E3V3-D2-01`, `E3V3-D4-01`, `E3V3-D7-01–D7-07` |
| `ARCH-18.1` | Restart: exclusive ownership, recover committed state, inspect handover, restore policies, respect intentional-stop/retired role, recover clients by operation lookup | `E3V3-D1-02`, `E3V3-D1-03`, `E3V3-D7-01–D7-07`, `E3V3-D8-01` |
| `ARCH-18.5` | Same-master recovery first; no automatic promotion; intentional stop not an endless restart loop | `E3V3-D1-02`, `E3V3-D1-03.V04/V05`, `E3V3-D7-06` |
| `ARCH-18.7` | A persisted retirement marker cannot automatically reclaim master; return is controlled | `E3V3-D1-03.V05`, `E3V3-D7-06.V02`; RV-D10-05 |
| `ARCH-23` | Same master restart offline; mobile reopen recovers still-active role; intentional stop preserved; old master returns retired/isolated | `E3V3-D1-02`, `E3V3-D1-03`, `E3V3-D7-06` |
| `DOMAIN-2.1` | `DomainId` canonical lower-case UUID; identity never from clock/receipt; no reuse | `E3V3-D3-01–D3-03`; SV-04 |
| `DOMAIN-8` | `MasterAssignment`, `MasterLifecycleState`, `MasterHandover`, recovery/retirement state | `E3V3-D4-02`, `E3V3-D7-01–D7-07` |
| `TEST-PLAN-1` | `NOT RUN`/`PASS`/`FAIL`/`BLOCKED`/`NOT APPLICABLE`/`INVALIDATED`; unrun is not pass | This file §1/§9; all cases `NOT RUN` |
| `TEST-PLAN-2` | One active master; durable local commit; no fake success/cross-tenant reuse; platform obligations | `E3V3-D2-01`, `E3V3-D2-03`, `E3V3-D4-01`, `E3V3-C7-02` |
| `TEST-PLAN-3` | L1 pure domain; L2 real persistence/runtime; L5 resilience/security/load; latches/barriers, no sleeps | README §4; H-06; RV-D10-01/02 |
| `TEST-PLAN-4.3` | `ALL-MASTER`/`ALL-CLIENT` across Windows, macOS, Android, physical iPhone/iPad | This file §11; all native roles `NOT RUN` |
| `TEST-PLAN-5` | Failure before/after commit, duplicate delivery, concurrent delivery, restart/restore, UI/session transitions | `E3V3-D1-02`, `E3V3-D6-01–D6-04`, `E3V3-D7-06`, `E3V3-D8-01–D8-05` |
| `TEST-PLAN-16` | Evidence format: ID, source, revision, fixture/seed, environment, command/result, verdict, invalidation | README §6; this file §9 |
| `ACCEPTANCE-REL-01` | One-device branch with no standby and central outage continues existing local operation | `E3V3-D2-01`, `E3V3-D4-01`; native evidence separate |
| `ACCEPTANCE-REL-05` | Interrupted handover before/after sealing; no two active writers | `E3V3-D1-02`, `E3V3-D1-03`, `E3V3-D7-06`; RV-D10-05 |
| `ACCEPTANCE-REL-06` | Replaced old master returns retired/isolated; no automatic reclaim | `E3V3-D1-03.V05`, `E3V3-D7-06.V02` |
| `ACCEPTANCE-REL-07` | Mobile master lock/background/force-stop/reopen; reopening recovers only still-active role | `E3V3-D1-01`, `E3V3-D1-02`, `E3V3-D7-04/05/07`; native evidence separate |
| `ACCEPTANCE-UX-04` | Single mobile master, no standby; healthy provisioned branch continues without recurring wizard/cloud lease | `E3V3-D2-01`, `E3V3-D4-01`; native evidence separate |
| `ACCEPTANCE-UX-06` | Unknown response preserves original actor/operation; no automatic new charge/issue | `E3V3-D1-02`, `E3V3-D7-06`, `E3V3-D8-01–D8-05` |
| `OWNER-DIRECTIVE` | Independent design; freeze before execution; actual production paths; platform obligations; no premature readiness | This file §1/§9; README §5/§6 |
| `OWNER-MASTER-AUTHORITY` | Master is authoritative; Client UI/cached grants never grant authority; controlled evidence separate | `E3V3-D2-03`, `E3V3-C7-02`; RV-D9-02 |
| `OWNER-DEVICE-VERIFICATION` | Implementation closure separate from deferred runtime/owner testing; unrun distinct | This file §9; all native roles `NOT RUN` |
| `TECH-GUIDE-11` | Test the implementation boundary claimed; mocked DAO/gateway/simulator do not verify the real boundary | README §4; RV-D9-02; RV-D10-05 |
| `ISSUE-72-C9` | Owner decision 8 November 2026: “Allow reconnection after native validation.” | `E3V3-D4-03.V01–V04`; `E3V3-D4-04`; RV-C9-01 |

## 6. Static verification register

These checks were run against the four committed design files, not application code.
They are local static checks; they do not execute the coordinator or any application
test.

| ID | Check | Actual result |
| --- | --- | --- |
| SV-01 | Strict JSON parse with duplicate-key rejection | `fixtures.json` parsed; 0 duplicate keys |
| SV-02 | Unique IDs and complete reference resolution | 39 cases, 160 variants, 34 vectors; all template/profile/gate/event/variant references resolve |
| SV-03 | Record byte builders, lengths and SHA-256 recomputed | 34/34 matched; 14 RUN, 1 STOP, 1 ABSENT, 1 READ_ERROR, 17 UNRESOLVED |
| SV-04 | Canonical/distinct UUIDs and D3 order | 12 canonical + 12 foreign, all canonical and distinct, disjoint; order exact |
| SV-05 | One-position deltas | 12 one-position RUN records, 12 target mismatches, 12 binding changes; each differs at exactly one named index; replacements canonical/distinct |
| SV-06 | Exact record lengths | STOP 35 bytes; canonical RUN 478 bytes; all byte vectors ≤1024 except the explicit oversize vector (1078, invalid) |
| SV-07 | Builder completeness and no hidden defaults | Every vector has a fully defined builder; the `stop` builder is registered; every template has exactly the required keys; resolver applies named template then explicit variant overrides |
| SV-08 | Mode inventory | `OPERATIONAL` + 8 non-operational; D4-02 and D6-02 each cover all 8 |
| SV-09 | D/C/source clause coverage | D1.1–D10.10 and C0.1–C9.6 mapped in this file; all case/source refs resolve |
| SV-10 | Counts and expected-class consistency | 39/160; `RETIRED_CLOSED` ⇔ `ALL_CONFIRMED`; `RETIRED_UNRESOLVED` ⇔ `UNRESOLVED`; non-retirement ⇔ `NOT_REQUESTED`; no close profile on `NO_OWNER` |
| SV-11 | Gate/event/race reference resolution | All `G-*`/`EV-*` references resolve; every race has at least one positive trigger; no timer/timeout trigger exists |
| SV-12 | Ownership/close outcome consistency | Each close profile has the correct owner (target/Master/Client); only Master may return `false`; no false close on target/Client; `FIRST_ENTERED` uses `G-FIRST-CLOSE` |
| SV-13 | No runtime claims | All 39 cases/160 variants `NOT RUN`; no `PASS`, execution identity, raw log or owner result |
| SV-14 | Upload/content audit | No credentials, private paths, machine limits, raw logs, configuration or execution-identity/coordination attribution in the five files |
| SV-15 | Presentation profile coverage | 28 `VIEW-INITIAL-NO-OWNER` (non-RUN), 80 `VIEW-RUN-PROTECTED`, 12 `VIEW-RUN-PUBLISHED`, 23 `VIEW-RETIRED`, 13 `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED`, 4 `VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED`; 0 RUN variants use `VIEW-INITIAL-NO-OWNER` |
| SV-16 | C9 four-combination presence | Four setup combinations present; all four map to `PUBLISHED`; no old definition-required/receipt-optional string |
| SV-17 | Withdrawal/close schedule metadata | No fixture-selected close dispatch, forced concurrent/serial enum or permutation list; `WD-FORBIDDEN`/`WD-NOT-REQUIRED`/`WD-MATCHING-OWNER`/`WD-THROW` present; `first_close` profiles present; D7-07 and D8-01 present |
| SV-18 | Method boundary/stop builder/traceability | `connectClient`/`publishClient`/`withdrawClient` declared on `LocalSetupNativeServices`; `stop` builder registered; no old nonexistent C0 reference; observation aliases declared non-API |

Commands (run from the repository root with local Python; no application build):

```
python3 -m json.tool qa/pos/designs/foundation-existing-only-startup-v3/fixtures.json >/dev/null
python3 <local strict fixture validator>
```

The local strict validator rebuilds every record vector, recomputes every length and
SHA-256, checks the UUID coordinates and one-position deltas, resolves every
scene/variant/profile/gate/event reference, checks presentation/C9/close/withdrawal
metadata and verifies the 34 v2 vectors are unchanged. Actual output:
`cases=39 variants=160 templates=35`, `vectors=34`, `ERRORS=0 WARNINGS=0`.

### Static proofs

**SP-01 — Rejection traces never require a forbidden publication event.** Every
rejection family has a permitted-event prefix:
`read → classify → report`; `openTarget → target identity observation → no Master`;
`binding read → refusal → no Master`; `openMaster → mode/setup observation → no Client`;
`connect → currentness/hint/mode/lifecycle observation → no publish`. The D6 races hold
`connectClient`, mutate an input, then release the call; the release is not a publication
event. The rejection assertions are "zero `publishClient`" and never "wait for
`publishClient` then reject". No rejection trace contains a `publishClient` event
requirement.

**SP-02 — Close order independence and no circular wait.** The controlled close ports for
target, Master and Client are independent. A close port's release is conditioned only on
its own gate/outcome, never on another owner's close entry or return. Production may
dispatch serially or concurrently; the fixture does not select or constrain it. The
completion condition is the conjunction of the independent outcomes. Any actual arrival
order is recorded as evidence; no permutation is asserted. A throw/false marks that owner
unresolved but does not block other independent close releases, so no circular wait
exists. No test requires an unentered close after another owner fails/throws.

**SP-03 — Waiter cancellation is independent of cleanup.** `requestRetirement` returns a
`Deferred<Unit>`; the UI waiter awaits it. D8-01 holds the first actual entered
suspend-close at `G-FIRST-CLOSE`, observes the Deferred pending and the waiter actually
suspended, cancels only the waiter coroutine, re-asserts cleanup alive, releases the real
close, and independently observes cleanup/retirement. Cancelling the waiter cancels only
that await. There is no timeout and no forced first-close identity.

**SP-04 — Pending is a checkpoint, not a final value.** A close is pending only when its
public call has been entered and has not returned at a positively observed held checkpoint
(`G-CLOSE-*`). The pending checkpoint asserts "no CLOSED yet, no retry, no replacement".
Release then produces `Unit`/`true` (confirmation), throw, or `false` (not confirmation).
There is no final "pending" result value. The repeated retirement after an unconfirmed
outcome is issued only after `G-*OUTCOME`/`G-CLOSED` is observed, never on startup entry
settlement or elapsed time.

**SP-05 — Freshness without an arbitrary read count.** The contract does not fix an
observation total. The design freezes temporal properties:
(a) at least one hint/currentness/mode/lifecycle observation after the corresponding
change and before `publishClient`; (b) zero publish after a changed input; (c) every actual
read is logged; (d) a binding reread is optional once a mismatch is already observable
from `materialAtOpen.coordinates`. The D6 held-call mutations prove freshness
behaviorally: a cached observation that permits publication fails the case. No
"exactly two reads" or other source-fitted count is imposed.

**SP-06 — Positive settlement and release/join.** Startup settlement is positively bound
by a real finite startup Job/Deferred or terminal public event; immediate `Unit` return,
scheduler idleness, timeout expiry, a held close and absence of further calls are
insufficient. If no real binding exists, the variant is `UNVERIFIED-SETTLEMENT`, not PASS.
Retirement settlement is the Deferred completion observed by an independent awaiter. On
failure, gates are released and workers joined; teardown adds no production retry or false
confirmation.

**SP-07 — Byte classification and identity deltas.** All 34 record vectors are rebuilt
from their complete builders. The 14 RUN vectors are strict UTF-8, BOM-free, LF-separated,
final-LF, ≤1024 bytes, with 12 canonical distinct UUIDs in D3 order. STOP is exactly 35
bytes. The 17 incompatible vectors each violate at least one of: BOM, CRLF, final LF,
header, RUN line, coordinate count, distinctness, canonical shape, no JSON/string-ID
substitution, invalid UTF-8, NUL, trailing byte, size, empty record, or STOP literal. Every
one-position RUN/target/binding variant differs at exactly one named index, and each
replacement is canonical and distinct within its record. The 34 v2 vectors are unchanged.

**SP-08 — Exact identity and opaque owner.** The case index records exact identity
assertions for context→`openMaster`, Master→`connectClient`, Client→`publishClient`, and
captured owner→`withdrawClient`. No equality/inequality between the owner and the
target/Master/Client is required or forbidden. No owner is injected; the test observes the
actual argument. Pre-publication defensive calls use the same actual lifecycle token and
never an unrelated owner.

**SP-09 — Presentation baseline and RUN protection.** `VIEW-INITIAL-NO-OWNER` is route
selection with `locked=false` and `localClientConnected=false`. The absent/STOP/read-error/
unresolved cases assert exactly that view, no private content/session/unlock/secret
exposure. Automatic RUN rejection/failure/held cases use `VIEW-RUN-PROTECTED` with
`locked=true`, disconnected and no private content/session/unlock/secret exposure. Positive
RUN uses `VIEW-RUN-PUBLISHED` with `localClientConnected=true` after publication. A
cleared UI in unresolved cases is `VIEW-UI-CLEARED-*-UNCONFIRMED` and never treated as
native confirmation.

**SP-10 — Controlled evidence is not real persistence.** The layer label, the absence of
Room/SQLite/DAO/fresh-connection execution, the absence of real P2pKit/central/device
runs, and the explicit non-claim table prevent controlled coordinator/record results from
being reported as L2/L3/L4/L6 or owner acceptance.

**SP-11 — C9 four-combination policy.** D4-03 exercises definition/receipt present/absent
individually and together under the same valid target/binding, OPERATIONAL Master and
current Client. All four publish. The non-null setup shape and company are preserved. A
thrown read remains the separate held scene in D4-04. No nullable field is fabricated,
repaired or made a readiness predicate.

**SP-12 — Positive drain/handoff.** D7-07 and the late Master/Client cases distinguish
`CALL_IN_FLIGHT` from a returned owner. `G-STARTUP-DRAIN` requires the in-flight startup
call to return or definitively fail, its returned owner to be captured/accounted, no new
startup work admitted and ingress refused. A held close alone is not this checkpoint.
Retirement completion is observed only after the late handle is captured and closed.

## 7. Structural review obligations (D9–D10), not runtime probes

| ID | Review obligation | Required evidence | Status |
| --- | --- | --- | --- |
| RV-D9-01 | Real `LocalSetupCoordinator` and `LocalMasterLaunchRecord` | Source path/construction through existing public API; no substitute | NOT RUN (review pending) |
| RV-D9-02 | Controlled-port inventory, exact scripts and limitations | Port list, public signatures, script bindings, object aliases, barrier/close behavior | NOT RUN (review pending) |
| RV-D9-03 | No disconnected probes, forged capability, widened constructor, test setter, reflection/`Unsafe`, weakened admission | Static port/API/admission audit | NOT RUN (review pending) |
| RV-D9-04 | Missing fixture capability recorded unverified | `REVIEW-IF-ABSENT` inventory; `BLOCKED`/unverified label; no invented pass | NOT RUN (review pending) |
| RV-D10-01 | Deterministic freeze, gates/latches/scheduler, no sleeps/launch order/timeout | Gate schedule review; no sleep/timeout API; any-order evidence | NOT RUN (review pending) |
| RV-D10-02 | Release/join every worker/owner on failure | Join/leak evidence per variant; H-13 | NOT RUN (review pending) |
| RV-D10-03 | Ownership state distinctions | Ledger evidence `NO_OWNER`/`CALL_IN_FLIGHT`/`HELD`/`CLOSE_ENTERED`/`CLOSE_CONFIRMED`/`CLOSE_UNCONFIRMED` | NOT RUN (review pending) |
| RV-D10-04 | No native error taxonomy beyond the two D1 tags | Tag audit; opaque reason/throw records | NOT RUN (review pending) |
| RV-D10-05 | Native persistence/key/fsync/OS/SDK/installed/owner evidence separate and NOT RUN | Explicit non-claim record | NOT RUN (review pending) |
| RV-C0-01 | Record bytes/C0 classification independently recomputed | This file §6; validator output | **PASS (static)** |
| RV-C3-01 | Public response/close shape audit against C3/C5 | Profile/API shape audit | NOT RUN (review pending) |
| RV-C4-01 | Setup shape and C9 nullable-field audit | `E3V3-D4-03/04`; README §5.3 | NOT RUN (review pending) |
| RV-C6-01 | Close-order/gate schedule audit | `SP-01`/`SP-02`; `E3V3-D8-01/05` | NOT RUN (review pending) |
| RV-C7-01 | Presentation/UI-versus-native audit | `E3V3-C7-01–C7-03`; SV-15 | NOT RUN (review pending) |
| RV-C9-01 | C9 owner-decision trace | `E3V3-D4-03.V01–V04`; README §5.3; RATIONALE §7 | NOT RUN (review pending) |
| RV-D8-01 | First-close/waiter/cleanup schedule audit | `E3V3-D8-01`; `G-FIRST-CLOSE`, `G-DEFERRED-PENDING`, `G-WAITER-SUSPENDED`, `G-CLEANUP-ALIVE` | NOT RUN (review pending) |
| RV-D7-07 | Late-target/drain handoff audit | `E3V3-D7-07`; `G-STARTUP-DRAIN`, `G-INGRESS-REFUSED` | NOT RUN (review pending) |
| RV-META-01 | Method boundaries/stop builder/traceability | SV-18; `method_contract`; `launch_record.builders.stop` | **PASS (static)** |

`PASS (static)` above means only that the frozen design files are internally consistent.
It is not an application, runtime or owner PASS.

## 8. Exclusions and non-claims

The following are explicitly excluded from this design and remain unverified:

- real Room/SQLite/DAO/storage schema, fresh connection, transaction, fsync, WAL,
  migration, disk-full, crash or key truth (L2);
- real P2pKit, LAN discovery/admission, RPC, central Go/MongoDB/auth services (L3);
- installed application, full cashier/kitchen/admin workflow, screenshots or UI
  acceptance (L4);
- emulator/simulator/physical Android phone/tablet, iPhone/iPad, Windows/macOS runs,
  OS lifecycle, foreground service, screen-idle, force-stop, background suspension (L6);
- printers, scanners, drawers, payment terminals, fiscal/accounting adapters;
- intentional retirement (`intentional=true`), intentional-stop/administrator-stop
  behavior and generic cleanup redesign;
- new setup, authentication, login, LAN, native platform functionality, installation,
  acknowledgement, enrollment, key/credential generation or pending-write recovery;
- employee-policy/business-commit revocation, permissions, sessions, RACK/RPC business
  commands or any later business revocation campaign;
- native error strings/taxonomy beyond the two D1 problem tags; `isCurrent()` throw;
  nil/version/variant UUID policy beyond canonical shape;
- owner acceptance, product readiness, deployment, release, Actions/workflow execution.

A missing public hook for a forbidden effect is recorded as `REVIEW-IF-ABSENT` with the
actual port inventory. It is not replaced by an inert probe, a widened constructor, a
production setter or a fabricated blocker.

## 9. Freeze and version policy

This directory is the frozen v3. The five files are not edited after integration. Any
change to a fixture, expectation, clause mapping or layer claim requires a new
independently derived version with its own rationale; earlier versions and execution
records are retained. The rejected v1 and superseded v2 are not read, reused, modified or
reactivated as effective specifications. Expected values are never fitted to
implementation behavior.

Every runtime case and variant in this directory is **NOT RUN**. No PASS, independent
review, native result, owner result or product-readiness claim is made.

## 10. Platform applicability and native non-claims

All product platform roles remain required. This controlled shared-coordinator layer is a
single behavior specification that applies to all of them; it does not execute any native
role.

| Role | Required product scope | This layer | Native evidence |
| --- | --- | --- | --- |
| Android phone | Master and Client | Shared cases apply; `NOT RUN` | Separate native/device campaign |
| Android tablet | Master and Client | Shared cases apply; `NOT RUN` | Separate native/device campaign |
| iPhone | Master (active-app contract) and Client | Shared cases apply; `NOT RUN` | Separate physical-device campaign |
| iPad | Master (active-app contract) and Client | Shared cases apply; `NOT RUN` | Separate physical-device campaign |
| Windows | Master service and Client | Shared cases apply; `NOT RUN` | Separate packaged-service campaign |
| macOS | Master service and Client | Shared cases apply; `NOT RUN` | Separate packaged-service campaign |

No native persistence, SDK/service, installed-device, OS-lifecycle, P2P/LAN or owner
result is inferred from a controlled-port observation. The original quality plan's L2
requirement for real Room/SQLite/DAO/runtime with a fresh connection is not met by this
layer; the accurate label is controlled L1/L5-scope policy/lifecycle qualification.
