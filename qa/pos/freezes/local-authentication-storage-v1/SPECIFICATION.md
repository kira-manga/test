# Independent local authentication/storage test specification, v1

Prepared 27 October 2026 by `/root/authentication_storage_test_design`.
Design state: **UNFROZEN**. Execution state of every case and variation: **NOT_RUN**.
Implementer: `UNASSIGNED_IN_THIS_DESIGN`. Executor: `UNASSIGNED_NOT_RUN`.
Only the lead may freeze/version-copy this unchanged package after integrity review.

This package adds 24 focused tests of the assigned behavior contract. It does not replace the 141 original business scenarios, revise their triggers/outcomes, retire earlier designs/evidence, qualify a native key provider, or establish owner readiness. Scenario references below identify the local obligation supported by each test; they are not scenario rollup passes. Central work remains on hold. An already provisioned, synthetic branch is the fixture, not a fabricated central registration service or production administrator.

## Requirements and citations

Paths in this table are under `qa/pos/requirements/original/` unless stated otherwise. The full input hashes and exact paths are in `READ-SET.json`.

| Reference | Authoritative section |
| --- | --- |
| O2 | `POS_OPERATIONAL_SPECIFICATION.md` §2, lines 24–38: independent branch accounts, admitted-device changes, local credential/throttling/reset, approving user's own authentication, separate login/cash custody |
| B1 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §1, lines 9–23: admitted device plus local identity, separate central identity, provisioned offline operation |
| B2 | Same file §2.1–2.3, lines 27–64: canonical UUIDs, stable operation/actor identity, checked bounded scalars, trusted scope and constraints |
| B3 | Same file §3, lines 66–81: protected security persistence, no ordinary synchronization/export of credentials, token secrecy and historical attribution |
| B4 | Same file §4.1–4.2, lines 87–115: activated account/admission/policy, protected credential/context throttles, session/refresh/revocation and bounded action approvals |
| B5 | Same file §5.2–5.4, lines 276–311: current writer/authority checks inside the transaction, durable results/audit, honest unknown outcomes and safe errors |
| B8 | Same file §8, lines 349–368: retirement/lifecycle, coherent recovery, no old key cloning or bearer resurrection |
| B10 | Same file §10, lines 387–395: independent version surfaces, compatible readers, non-destructive recovery and migration |
| Q3/4/5 | `POS_TEST_AND_QUALITY_PLAN.md` §§3–5, lines 44–127: actual production layers, independent read oracle, synthetic data, all master/client platforms, retry/fault/session variants |
| QDB | Same file §7, lines 147–162: Q-DB-01/02/03/04/05/06/08/09/10 |
| QSEC | Same file §9, lines 181–198: Q-SEC-01/02/03/04/05/06/07/08/09/10 |
| QRES | Same file §10, lines 200–221: Q-RES-01/02/04/05/07/08/09/10/12/13 |
| Q14/16 | Same file §§14/16, lines 295–315 and 333 onward: physical/native qualification and separately identified evidence; unexecuted profiles are unverified |
| SC | `POS_ACCEPTANCE_SCENARIOS.md`: original scenario IDs used below; their register remains unchanged |
| TRACE | `POS_TEST_TRACEABILITY.csv`: original scenario-layer/platform/profile mappings, consulted only as requirements |
| OD | `qa/pos/requirements/OWNER-DIRECTIVE.md`: all local scope; independent design/implementation/execution; actual persistence/application evidence; preserve unexecuted gaps |
| C-ATT | `qa/pos/contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md`, “Credential-attempt boundary” |
| C-TIME | Same contract, “Throttle policy and clocks” |
| C-WIRE | Same contract, “Protected record compatibility” |
| C-BOUND | Same contract, “Verification boundaries and requirements anchors” |

## Execution boundary and fixed observation rules

Use the **supported typed attempt lifecycle** of the production authentication service and its production durable SQLite driver. `begin`, `verify`, `complete`, `recover`, `login`, and `approve` below are behavior labels; they do not introduce new method signatures, constructors, arbitrary transaction callbacks, or a borrowed mutable throttle view. The executor maps labels to a published supported binding without changing the inputs, assertions or oracle. Missing bindings are prerequisites in `PREREQUISITES-AND-AMBIGUITIES.md`.

L2 observations use a fresh independent connection/read transaction, not the service's returned object or an in-memory mock. A sanctioned **read-only, redacted** observation binding must reveal semantic account/device protection state, outstanding attempt identity, current authority generations, issuance/approval identities, event classifications and counts. It must not reveal protected plaintext, credentials, verifier bytes, private keys or bearer tokens. “Paired” means exactly the actor's `account` bucket and `device:<canonical UUID>` bucket; no third dimension is implicitly provisioned.

For every case, save a before/after read cut. Inspect both selected buckets, other-device buckets, account/policy/admission/master state, session/refresh/approval records and immutable event history. Unless explicitly changed by the prescribed action, account credentials, policy, admission, writer assignment, unrelated actors/devices, orders, money/stock, drawer custody, protected unresolved business operations and historical event contents must remain unchanged. A rejected operation creates no session, approval, refresh issuance or successful-authentication event; it cannot erase or reduce retained protection or consume another attempt's capability. An independently required safe denial audit is distinct from success and must contain no secrets. Exact denial-event cardinality is not supplied by this contract (AM-08); do not infer a success or ignore an unexpected success event because a denial was also logged.

An existing committed result may be returned by an authorized recovery lookup. That is not a second completion or permission to mint a session from an old permit. Never equate a timeout/cancellation/exception with confirmed rollback. A storage-uncertain result must remain distinguishable from verified success and confirmed pre-commit failure.

“One successful-authentication event” below means one unique immutable audited successful completion of that attempt, not an assumed total count of unrelated diagnostic/audit rows. P-03/AM-08 must publish the safe event taxonomy and observation mapping; multiple physical records cannot hide a second completion, and absence of the required audited completion is a failure. Identity-consistency conflicts that B5 requires to be audited must have a safe immutable denial fact, with no secret or successful-completion classification.

## Independently selected fixtures

Every case/subvariation starts from an independently reset synthetic database unless the steps explicitly form a chain. No real employee, credential, customer, cash, fiscal or central data is used.

| Fixture item | Fixed input |
| --- | --- |
| Organization O1 / unrelated O2 | `01000000-0000-4000-8000-000000000001` / `01000000-0000-4000-8000-000000000002` |
| Company C1 / separate C2 | `02000000-0000-4000-8000-000000000001` / `02000000-0000-4000-8000-000000000002` |
| Branch A / branch B in C1 | `03000000-0000-4000-8000-000000000001` / `03000000-0000-4000-8000-000000000002` |
| Branch X in C2 | `03000000-0000-4000-8000-000000000003` |
| Actor A / same human's distinct branch-B actor | `04000000-0000-4000-8000-000000000001` / `04000000-0000-4000-8000-000000000002` |
| Other cashier / approving manager in A | `04000000-0000-4000-8000-000000000003` / `04000000-0000-4000-8000-000000000004` |
| D1 / D2 admitted to A | `05000000-0000-4000-8000-000000000001` / `05000000-0000-4000-8000-000000000002` |
| Unadmitted D3 / admitted branch-B D4 | `05000000-0000-4000-8000-000000000003` / `05000000-0000-4000-8000-000000000004` |
| Master M0 / replacement M1 | `06000000-0000-4000-8000-000000000001` / `06000000-0000-4000-8000-000000000002` |
| Boot B0 / B1 | `07000000-0000-4000-8000-000000000001` / `07000000-0000-4000-8000-000000000002` |
| Request identity | `08000000-0000-4000-8000-00000000NNVV`, where NN is the two-digit case number and VV its two-digit request/variation number. Example case 01, variation 01: `08000000-0000-4000-8000-000000000101`. Retries retain the exact identity. |
| Protected record test identities | Actor for actor-keyed profiles; D1 for admission; `09000000-0000-4000-8000-000000000001` for session, `0a000000-0000-4000-8000-000000000001` for event, `0b000000-0000-4000-8000-000000000001` for approval; revision 17 unless specified |
| Current dependencies | Actor enabled; credential revision 3; effective policy revision 11; D1/D2 admission revision 5; active assignment epoch 7; master lifetime L0. Distinct approved successor generations are used in change tests. |
| P2 | `freeFailures=2`, `initialDelayMillis=2000`, `maximumDelayMillis=8000`, `attemptTimeoutMillis=5000` |
| P0 | `freeFailures=0`, `initialDelayMillis=2000`, `maximumDelayMillis=8000`, `attemptTimeoutMillis=5000` |
| Credential handles | `C_VALID`, `C_WRONG` and `C_RESET` are private, execution-generated synthetic inputs. C_VALID is enrolled and verified by the installed production verifier; C_WRONG differs; C_RESET is the legitimately reset credential. No values, verifier bytes or tokens enter this package/evidence. |
| Baseline protected state | Both selected buckets provisioned, failed guesses 0, no outstanding attempt or delay. No active session for the signing-in actor. Other actors/devices and immutable audit/event sentinel history exist so unintended modification is observable. |
| Login completion | Normal local login with access and refresh issuance enabled through the supported service; opaque secrets remain in the qualified private stores. |

For a chain containing only completed mismatches, the independent delay is 0 for failure counts 1 and 2, 2,000 for count 3, 4,000 for count 4, and 8,000 for counts 5 and above. Delay starts at the recorded failure completion elapsed timestamp. No floating point or wall time enters this calculation. A mismatch completed at elapsed 10,000 with count 3 permits no new guess before 12,000. Other termination kinds have only the quantitative guarantees explicitly stated below; AM-03/04 record the missing rules rather than inventing them.

## Platforms, profiles and evidence

Default required network profile is N2: WAN/central unavailable, no standby, healthy provisioned master and local adapter/LAN. L3 repeats supported exposed authentication behavior through the protected same-device adapter and real admitted-device RPC, including startup without WAN (N1/N2); no P2pKit loopback workaround. This design's L2 cases require each production master driver on Windows, macOS, Android, physical iPhone and physical iPad. L4 login/approval variants require the installed production application. Native/provider/OS claims need named L6 hardware and custody/lifecycle evidence. Add N4 for duplicates/lost response, N5 for storage/process faults, N6 for authority/recovery, and N7 for activated configuration as stated per case.

Record case/subvariation/profile separately: exact implementation and artifact revision/hash, contract/design hashes, fixture manifest, driver/journal/durability settings, OS/device/architecture/role, network state, controlled phase/fault, observed result, both protection states, issuer/event identities and evidence location. The original plan's required ordered platform-pair and broader business rehearsals remain separate obligations. A JVM storage pass cannot stand for an unexecuted native, LAN, custody or application profile. No run or profile in this package is currently executed.

## Cases

### LATS-01 — Current admission and branch account are required before an attempt

**Layer/profile:** L2, L3, L4; N2/N7. **Prerequisites:** P-01/02/03/08. **Original references:** OWN-01, REL-01, UX-04; Q-SEC-01/02/03, Q-DB-05; O2, B1/B2/B4/B5, C-ATT.

Submit C_VALID using actor A against branch B, branch X and O2; then actor A with D3, branch-B D4, a revoked D1, disabled actor A and a retired/non-active writer. Each negative is independently seeded and attempted by the exposed request path, not merely a disabled control. Also try the same human's branch-A directory link in B. For each: no reservation in either A bucket, no expensive verifier entry, no issuance/approval/success event, no inherited permission/drawer/order, and no altered protected/history state. The result is a safe scope/admission/account/authority denial, never an unknown-account zero bucket. Separately enable and provision the distinct branch-B account with its own credential/policy/buckets and D4; its verified local login succeeds as that B actor only, without importing A rights or custody. Concrete machine-code mapping needs AM-01.

### LATS-02 — Reservation is durable before verification; duplicate callers share one attempt

**Layer/profile:** L2, L3, L5; N2/N4. **Prerequisites:** P-01/02/03/04. **Original references:** OWN-01, REL-04; Q-SEC-03, Q-DB-03/04, Q-RES-02; B4/B5, C-ATT.

At B0 elapsed 10,000, submit R02.01 with A/D1/C_WRONG and stop at the installed verifier's entry boundary. A fresh connection must already find one durable captured attempt for R02.01 and its paired protection state in both buckets; neither bucket may be committed alone. Submit simultaneous identical R02.01 calls, then one R02.01 call with C_VALID substituted. Release verification/completion. The identical calls reference the same original attempt/outcome, not additional guesses or issuance identities. The changed credential cannot alter the captured guess and is rejected without a new reservation. With only that one completed mismatch, both selected failure counts are exactly 1, delay 0, no outstanding R02.01, and session/refresh/approval/success-event increments all 0. No verifier may process any credential for this attempt before durable reservation. This test does not impose an unspecified global limit on different concurrent request identities (AM-02).

Independent different-request race: seed account count 2, D1/D2 counts 0, no delay/outstanding attempt, then submit one C_WRONG request per device at 10,000 with synchronized reservation/completion boundaries. If one mismatch is admitted/completed, account count is exactly 3/delay 2,000, its device count 1 and the other device count 0. If both are legitimately admitted/completed under the published concurrency rule, account count is exactly 4/delay 4,000 and each device count is 1. No lost increment, uncharged extra captured guess, cross-device permit, partial paired write or success event is allowed. The observable number of admitted completed mismatches selects these independently calculated accounting oracles; AM-02 still governs admission capacity rather than being inferred from the implementation.

### LATS-03 — Completion capabilities are bound, one-use and verifier-backed

**Layer/profile:** L2, L3; N2/N4. **Prerequisites:** P-01/02/03/04; AM-01 forgery surface. **Original references:** OWN-01, REL-04; Q-SEC-03/09, Q-RES-02; B2/B4/B5, C-ATT.

Obtain a genuine match for captured R03.01/A/D1 through the installed verifier; complete it once. There is one login issuance set and one successful-authentication event. Reuse its completion capability; then begin a genuinely new R03.02 for the same A/D1 and try the old receipt/capability with R03.02. Also try changing actor, branch, device, captured credential or incarnation and reconstructing matching scalar identifiers without the captured capability. Finally verify C_WRONG and attempt to promote a caller's claimed MATCH into completion using only the supported exposed arguments. No forged/transplanted/reused completion creates any additional session, refresh, approval or success event, consumes the new attempt, or clears its protection. An authorized R03.01 recovery may only report its original identity/outcome. If a forged argument is unrepresentable in the typed public contract, document that L0 boundary separately; do not invent a callback or count an unwired adversarial runtime variant as passed. A new genuine verification is required to complete R03.02.

### LATS-04 — Exact paired mismatch backoff, boundaries, cap and successful reset

**Layer/profile:** L2, L3; N2. **Prerequisites:** P-01/02/03/04/06. **Original references:** OWN-01, REL-01; Q-SEC-03, Q-RES-12; O2, B4, C-TIME.

Use P2 and A/D1, completing one genuine mismatch per unique request at the times below. After each row, attempt another request at `earliest next guess - 1` when a delay exists: deny with no reservation, failure increment or success effect. At the exact earliest boundary admit the next prescribed attempt.

| Failed guesses in each bucket | Completion elapsed ms | Exact delay ms | Earliest next guess ms |
| ---: | ---: | ---: | ---: |
| 1 | 10000 | 0 | 10000 |
| 2 | 10000 | 0 | 10000 |
| 3 | 10000 | 2000 | 12000 |
| 4 | 12000 | 4000 | 16000 |
| 5 | 16000 | 8000 | 24000 |
| 6 | 24000 | 8000 | 32000 |
| 7 | 32000 | 8000 | 40000 |

At 40,000 perform a genuinely verified C_VALID completion. Both selected counts and delays become exactly 0 in the same durable success cut; no earlier match bypasses admission. Before that success, issuance increments are 0; afterward exactly one login issuance set and success event exist. Unrelated protection/history is unchanged.

### LATS-05 — Changing admitted devices preserves the account's protection

**Layer/profile:** L2, L3, L4; N2/N4. **Prerequisites:** P-01/02/03/04/06/08. **Original references:** OWN-01/02, CASH-06; Q-SEC-03/04, Q-RES-02; O2, B4, C-ATT/C-TIME.

P2: three completed mismatches on D1 at 10,000 produce account `(3,2000)` and D1 `(3,2000)`; independently provisioned D2 remains `(0,0)`. At 11,999 request A/D2/C_VALID: deny without verifier/reservation or new protection/issuance effects. At 12,000 fail C_WRONG on D2: account becomes `(4,4000)` with earliest 16,000, D2 `(1,0)`, D1 remains `(3,2000)` and its original identity/history remains intact. D1 cannot obtain a new guess at 15,999 even though its own delay expired. At 16,000 a valid D1 match clears exactly account and D1 to `(0,0)` atomically; the unselected D2 wrong-guess count remains 1. Account identity never changes, and drawer/order custody and original unresolved-operation actors remain unchanged.

### LATS-06 — Verifier unavailability cannot become a match or a wrong-password assertion

**Layer/profile:** L2, L3, L5; N2/N5. **Prerequisites:** P-01/02/03/04/06. **Original references:** OWN-01, REL-10; Q-SEC-03, Q-DB-06; B3/B4/B5, C-ATT/C-TIME.

Use P2 with no prior mismatches. Durably reserve R06.01, then make the installed verifier's real dependency unavailable at its sanctioned fault boundary, ending at elapsed 10,000. Observe an unavailable/failed-closed outcome, zero session/refresh/approval/success-event increments and zero wrong-password classifications. The paired imposed delay must be **at least 2,000 ms**; a zero delay is a failure despite two nominal free wrong-password guesses. At 11,999 a new attempt is denied without a new guess/issuance. Restore the dependency; only after the reported retained deadline and a new supported admitted attempt can C_VALID succeed. Do not turn a library error, absent verifier or caller MATCH into credential evidence. This contract intentionally does not promise that the unavailable delay equals exactly 2,000; do not weaken its lower bound or invent an equality.

### LATS-07 — Missing, damaged or stale protection never creates a fresh bucket

**Layer/profile:** L2, L3, L5; N2/N5/N7. **Prerequisites:** P-01/02/03/05. **Original references:** OWN-01, REL-10, REL-08; Q-SEC-03, Q-DB-02/06; B3/B4/B5/B10, C-ATT/C-WIRE.

Seed A/D1 with counts 3 and retained delay 2,000 in each bucket. Independently remove, truncate, tamper, make unreadable/wrong-key, or substitute a stale authenticated generation/revision of **each** required dimension, while the other record remains valid. Attempt C_VALID through the production service. Every variation denies or reports storage/recovery uncertainty as appropriate, verifies no successful credential completion, and creates no session/refresh/approval/success event. The intact bucket retains its existing count/history. No missing/corrupt/stale record is replaced or interpreted as count 0; neither selected bucket nor unrelated records receive a partial success update. Reopening with the same damaged state still fails closed; only a separately authorized valid recovery/provisioning action may supply correct protected state.

### LATS-08 — Expired or interrupted outstanding attempts are not free guesses

**Layer/profile:** L2, L3, L5; N2/N4/N5. **Prerequisites:** P-01/02/03/04/06 and AM-03 penalty/time rule. **Original references:** OWN-01, REL-04/07, UX-06; Q-SEC-03, Q-RES-02/12; B4/B5/B8, C-ATT/C-TIME.

P0: reserve R08.01 at 10,000 and interrupt before any credential result. At 14,999 it is still the captured original outstanding attempt; retries/cancellation cannot replace it with a fresh guess. At the timeout boundary 15,000 resolve expiry through the supported path. The record of the one admitted guess must not disappear or be replaced by a zero-attempt bucket: it must remain accounted for by the public unsuccessful-attempt/penalty rule. No MATCH, wrong-password claim without verification, issuance or successful audit may result. A late genuine receipt for the expired R08.01 cannot issue anything. Repeat interruption after verifier work began, and same-process cancellation after durable reservation. Exact post-expiry failure-counter category, penalty duration and deadline origin are not published; the quantitative expiry variation remains NOT_RUN until AM-03 is supplied. It cannot be marked passed from a denial before timeout alone.

### LATS-09 — Suspend-inclusive elapsed time, rollback denial and new-boot protection

**Layer/profile:** L2, L5; separate L6 physical provider/OS variants; N2/N5. **Prerequisites:** P-01/02/03/06/08; AM-04 new-boot anchor. **Original references:** REL-04/07, UX-04; Q-SEC-03, Q-RES-12, Q-DB-04; B2/B8, C-TIME.

P0: one mismatch completes on B0 at 10,000, leaving exact delay 2,000. Same boot: jumping wall time forward one year or backward one year does not admit at elapsed 11,999; elapsed 12,000 admits. Moving the elapsed value backward to 9,999 denies, does not reset counts/delay or generate a fresh reservation. In a separate suspend/resume variation, elapsed time advances during suspension: observe denial at 11,999 and eligibility at 12,000 without using active CPU time or wall time. In a separate new-boot variation retain the full known 2,000-ms delay and restart on B1 with elapsed 500 and wall time a year later. The first post-boot observation must retain protection and report/re-anchor a deadline that credits **zero** wall-clock elapsed time; no immediate admission is allowed. At 1,999 ms after that new anchor it must still deny. Eventual eligibility uses the published monotonic re-anchor rule, never the wall timestamp. Unknown full-versus-remaining-delay/anchor details are AM-04, not a license for a zero delay or native qualification claim.

### LATS-10 — Checked policy boundaries and counter exhaustion cannot weaken protection

**Layer/profile:** L2, L3; N2/N7. **Prerequisites:** P-01/02/03/06 and AM-06 counter boundary. **Original references:** OWN-01, REL-08; Q-SEC-03/07, Q-RES-12, Q-DB-02; B2/B4/B10, C-TIME.

Accept independently provisioned policy-edge tuples `(0,1000,1000,1000)` and `(5,60000,86400000,300000)` in field order free/initial/max/timeout. Reject each isolated out-of-domain value: free `-1` or `6`; initial `999` or `60001`; maximum below initial or `86400001`; timeout `999` or `300001`. Rejection leaves the valid active policy and its protection/history/issuances unchanged; no truncation, default replacement or overflow is accepted. With P0 and a legitimate retained count 70 in each bucket, wait out its retained 8,000-ms delay; the independently computed next mismatch count is 71 and delay is exactly 8,000 (the exponent is already far above the cap); no negative/zero delay or count appears. Exhaustion subvariation provisions the published maximum counter/revision and tests the next attempted increment: it must reject safely or follow an explicitly published saturating rule, never wrap, become zero or admit earlier. The exact maximum and reject-versus-saturate rule are missing (AM-06); that subvariation stays NOT_RUN. Do not infer it from source or choose a convenient representation after execution.

### LATS-11 — Authoritative dependency changes invalidate the already captured attempt

**Layer/profile:** L2, L3, L5; N2/N7/N6. **Prerequisites:** P-01/02/03/04/07. **Original references:** OWN-01, CFG-05, REL-05/06; Q-SEC-01/03/06/09, Q-RES-01/05/07; O2, B4/B5/B8, C-ATT.

For each independent variation capture R11.01/A/D1 under the baseline generations and obtain a genuine verifier match while completion is paused. Authoritatively disable A, activate credential revision 4/C_RESET, activate effective policy revision 12, revoke D1, retire/seal the writer, or advance a relevant admitted master/generation. Take an after-change cut, then release the old completion. It must deny/invalidate with zero **new** session/refresh/approval/success-event increments and no rollback/overwrite of the activated current state; old credential evidence cannot authorize under it. Repeat with an operation that has captured the old dependencies before reservation, then commit the change before its authoritative admission transaction: obsolete capture cannot survive to verifier work. A genuinely new operation capturing current enabled/admitted state may authenticate under that current state. Race variant uses two controlled transaction orders: if success commits wholly before change, its one issuance/event is historical and current revocation/policy applies afterward; if change commits first, there is no successful completion. No mixed generation, partial paired reset, competing writer or later old-proof success is legal.

### LATS-12 — Same scalar values do not undo incarnation/lifetime invalidation

**Layer/profile:** L2, L3, L5; N2/N5/N6/N7. **Prerequisites:** P-01/02/03/04/07. **Original references:** OWN-01, REL-04/06/07; Q-SEC-01/03/09, Q-RES-07; B2/B4/B8, C-ATT.

Capture and verify R12.01/A/D1, pause completion, then separately (a) reset the credential to C_RESET and later to the original C_VALID while advancing revisions, (b) disable/re-enable A under an approved new incarnation, (c) revoke/re-admit the same canonical D1 under new admission generation, and (d) reopen an otherwise still-active master under a new runtime lifetime. Do not illegally reactivate a sealed/retired writer for this fixture. Restore superficial actor/device/branch/credential values, then present the old attempt and its match capability. Every old completion remains invalid: no new issuance/approval/success event, no current-state overwrite, no capture reassignment and no fresh attempt fabricated from matching scalar IDs. A separately admitted current attempt may authenticate normally where the current approved state allows it; that cannot validate R12.01 retroactively.

### LATS-13 — Genuine login success resets the pair and commits issuance/audit atomically

**Layer/profile:** L2, L3, L4; N2; L6 custody qualification separate. **Prerequisites:** P-01/02/03/04/06/08. **Original references:** OWN-01, REL-01/04, UX-04; Q-SEC-02/03, Q-DB-03/04, Q-RES-02; O2, B1/B3/B4/B5, C-ATT.

Seed P2 counts 3, delay 2,000 ending at 12,000, no live A session, and immutable sentinel event history. At 12,000 log in A/D1 with C_VALID using the installed verifier. Success is not observable before the durable commit. A fresh connection sees **one** completion of R13.01, both counts/delays exactly 0, exactly one new session issuance, one configured refresh issuance and one successful-authentication event, all bound to A/O1/C1/branch A/D1 and the same current authority/policy. IDs returned publicly equal those stored; the new secrets authenticate only through the legitimate private-token route. No old event changes, duplicate session or half-reset is visible at any read cut. Repeat startup and sign-in with WAN already unavailable/no standby: no central enrollment, lease/renewal or remote acknowledgment gates the ordinary local login. Installed-app evidence proves the actual login flow; SQLite-only evidence does not qualify L4 or native custody.

### LATS-14 — Own-credential action approval is atomic and preserves cashier identity

**Layer/profile:** L2, L3, L4; N2/N4/N7. **Prerequisites:** P-01/02/03/04/07/08; AM-05 completion effect inventory. **Original references:** CFG-01/02, UX-07, CASH-06; Q-SEC-03/05, Q-DB-03, Q-RES-01; O2, B4/B5, C-ATT.

Actor A is the active cashier/requestor and drawer custodian. Manager is a separate branch-A actor with an explicitly activated grant: fixed discount limit EGP 15.00 (`1500` minor) and percentage ceiling 10%. Seed the manager's P2 protection at counts 3/3 with delay 2,000 and eligibility at elapsed 12,000; run approval at 12,000. Document revision 4 has subtotal EGP 120.00 (`12000` minor); request an EGP 12.00 (`1200` minor, exactly 10%) action approval with its canonical line/amount digest and explicit reason. Complete the manager's **own** genuine credential attempt in the supported approval mode. Expect one bounded approval and one successful-authentication event atomically with that approver's paired reset to exact counts/delays 0/0; no unauthenticated caller MATCH is accepted. The grant identifies requestor A, manager approver, action, branch, document/revision/digest and bounds. Approval alone changes no order amount, drawer or collector and does not turn the manager into the cashier's session actor. Reuse/tamper actor, scope, document revision or amount; stale/changed proof cannot authorize an action or mint a new approval. Required completion-mode issuance effects must be publicly bound (AM-05); no arbitrary callback may inject an approval writer.

### LATS-15 — Reservation failure before commit rolls back both dimensions

**Layer/profile:** L2, L5; N2/N5. **Prerequisites:** P-01/02/03/04/05. **Original references:** REL-10/04; Q-SEC-03, Q-DB-03/04/06; B4/B5, C-ATT.

Seed valid distinct retained counts account 2 and D1 1, no delay/outstanding attempt. Fault the production reservation at each meaningful pre-commit boundary, including after the first logical bucket write and after the second but before commit; test disk-full/read-only and confirmed rollback variants. R15.01 receives no success or fabricated durable admission. A fresh connection exactly matches the entire pre-reservation protection/history cut: counts 2/1, no R15.01, no partial revisions/pair, no session/refresh/approval/success event. The verifier has not processed a credential for a non-durable reservation. Reopen/recover using the original request identity; any legitimate resubmission must follow the supported no-known-result route and protect the same captured input, never rely on a transient exception as permission for a different guess.

### LATS-16 — Completion failure before commit cannot leave a reset or issuance fragment

**Layer/profile:** L2, L5; N2/N5. **Prerequisites:** P-01/02/03/04/05; P-07/AM-05 for approval mode. **Original references:** REL-10/04, UX-07; Q-SEC-03/05, Q-DB-03/04/06; B4/B5, C-ATT.

Seed counts 3/3 and wait until admission; reserve and genuinely match R16.01. Save the durable reserved-attempt cut. For login and independently approval completion, inject confirmed pre-commit failure after each meaningful required logical write: each paired throttle change, issuance/approval, applicable refresh write and successful audit; also immediately before commit. No success is returned. Fresh reads equal the reserved cut: retained 3/3 protection, original outstanding-attempt identity, no completed-success marker, no new session/refresh/approval/success event, unchanged historical events and current dependency state. No account-only reset or orphan issuer/event is permitted. Reopening must retain this state. Resolve/retry that original lifecycle only by its supported recovery rule; a failed completion must not fork a new session or guess. This case's exact rollback assertions do not predetermine whether an in-memory completion object remains reusable after failure (AM-01).

### LATS-17 — Cancellation before admission is empty; cancellation after reservation is uncertain

**Layer/profile:** L2, L3, L5; N2/N4/N5. **Prerequisites:** P-01/02/03/04/05. **Original references:** REL-04/10, UX-06, OWN-02; Q-SEC-03/04, Q-RES-02; B4/B5, C-ATT.

Cancel R17.01 before admission is entered: exact pre-state is retained, zero reservation/verifier/issuance/success effects. Separately cancel or lose the response after R17.02 reservation durably commits but before verification is conclusively completed. The caller must not report confirmed absence/rollback or auto-create a fresh request. Fresh reads retain exactly the one original captured reservation in the pair. Retry/recover R17.02; changing its credential/actor/device is denied and does not replace the guess. Cancel while the reservation commit outcome is hidden: the caller remains pending/unknown until the original identity's retained state is read (the two conclusive branches are tested by LATS-19). No UI account switch, retry or cancellation reattributes the attempt or removes retained unresolved business evidence. Completion, if it legitimately occurred, is recovered once rather than guessed absent.

### LATS-18 — Completion cancellation/lost reply cannot duplicate a successful issuance

**Layer/profile:** L2, L3, L4, L5; N2/N4/N5. **Prerequisites:** P-01/02/03/04/05/08. **Original references:** REL-04/10, OWN-02, UX-06/07; Q-SEC-03/04, Q-RES-02; B4/B5, C-ATT.

Reserve and genuinely match R18.01. At the completion boundary run independently: cancellation confirmed before commit (rollback oracle LATS-16), cancellation after durable commit, and response loss after durable commit before client receipt. Post-commit fresh reads contain the exact LATS-13 login success cut, or the LATS-14 approval cut for its separate mode, **once**. The client preserves unknown/pending recovery state instead of confirmed rollback or another request. Reconnect/authorized recovery with R18.01 returns the original public outcome/issuer identity without a second completion, success event, refresh issuance or approval. Changed input under R18.01 fails without effects. This does not require exposing an old bearer token from hashes or archival issuance; permitted private-token recovery is P-01/AM-01 and restart non-resurrection is LATS-20. All original actor, cashier and approver identities remain fixed.

### LATS-19 — An indeterminate storage commit is unresolved, then all-or-none on reopen

**Layer/profile:** L2, L3, L5; N2/N4/N5. **Prerequisites:** P-01/02/03/04/05. **Original references:** REL-04/10; Q-SEC-03, Q-DB-03/04/06, Q-RES-02; B5, C-ATT.

Hide the final storage-commit determination from the service while the fault schedule independently controls the actual branch. Exercise both reservation and genuinely verified completion with (a) underlying commit retained and (b) underlying transaction rolled back. Before reopen the service reports unresolved/storage-uncertain, never authenticated success and never confirmed rollback, even if the hidden outcome was commit. Reopen with the original identity. Reservation-commit branch has the original paired reservation; reservation-rollback branch has exactly its pre-reservation cut. Completion-commit branch has the entire one-success cut, counts 0/0 and one required issuer/event set; completion-rollback branch has exactly its saved reserved cut with no issuer/event/reset fragments. Retained audit/account/throttle history is read, not regenerated/reset. Lookup/retry cannot create a second attempt/issuance or discard an unresolved original. The hidden fault's true branch must be evidenced independently of the returned result.

### LATS-20 — Restart retains protection/history but never resurrects old bearer authority

**Layer/profile:** L2/L3/L4/L5; separate L6 physical restart/restore; N2/N5/N6. **Prerequisites:** P-01/02/03/05/06/07/08. **Original references:** REL-04/06/07/09, OWN-02, CASH-06; Q-SEC-03/04/09, Q-DB-04/09/10, Q-RES-07/09/10; B3/B4/B8/B10, C-ATT/C-WIRE.

Seed completed wrong guesses 3/3 with retained delay, an interrupted outstanding attempt, immutable issuance/event history, archived/revoked access and refresh identities, and cashier-attributed unresolved business evidence. Kill/reopen at reservation, verifier, and committed-completion/before-response cuts in independent fixtures. Read the durable corresponding original cut; do not create a zero bucket, erase events or mint an unrelated success. App recreation starts at authentication and exposes no former user's protected frame/private bearer state. Attempts to authenticate using archived/revoked access or refresh handles, issuance/archive rows or replayed approval facts are rejected without a new issuance/success event; historical IDs/content/actors remain historical. Current protected credentials remain usable only after actual fresh admitted verification and retained-delay/lifetime checks. A retired writer stays retired. Separately restore an approved coherent local copy to admitted M1: old bearer handles remain invalid, M1 has its own device/key custody, and old pending actors persist. Missing native/backup bindings leave these separate profiles NOT_RUN, not storage-only passes.

### LATS-21 — Adding profiles preserves every existing explicit wire identity

**Layer/profile:** L0 contract compatibility + L2 real protected storage; N2/N5 upgrade. **Prerequisites:** P-01/02/03/09 and AM-07. **Original references:** REL-08/09; Q-DB-01/02/08, Q-SEC-07/09, Q-RES-13; B2/B3/B10, C-WIRE.

Use a pre-addition synthetic corpus with independently chosen scope/identity/revision and valid private sentinel payload per each of the ten profiles in the matrix below. Open it with the actual supported artifact whose documented registry adds a distinct new wire profile. Each old record must still select by its explicit wire string, resolve the same full key coordinates/AAD/schema/budget, and decrypt to byte-for-byte identical private fixture payload; no enum ordinal, new profile or similarly keyed session family may select/alias it. Read counts and immutable historical identities are unchanged. The new profile's wire/key domain is distinct from all ten. Where public version fixtures exercise a different registry order, the same assertions still hold. New profiles are allowed; rejecting every addition is a failure of the intended compatibility claim. No future artifact/corpus exists merely because this design names one: that variation remains NOT_RUN until P-09 supplies actual versioned inputs. Existing-profile checks cannot be reported as a pass for an unexecuted profile-addition variation.

| Explicit wire string | Record identity within O1/C1/A scope | Schema | Maximum plaintext bytes |
| --- | --- | ---: | ---: |
| `account` | local actor | 1 | 262144 |
| `effective_policy` | local actor | 1 | 1048576 |
| `admission` | device | 1 | 16384 |
| `throttle` | local actor + exactly `account` or `device:<canonical device UUID>` | 1 | 4096 |
| `local_session_issuance` | session | 1 | 4096 |
| `local_auth_configuration` | local actor | 1 | 4096 |
| `local_refresh_issuance` | session | 1 | 4096 |
| `local_auth_event` | event | 1 | 4096 |
| `local_session_archive` | session | 1 | 4096 |
| `local_action_approval` | approval | 1 | 16384 |

### LATS-22 — Protected payload/envelope limits reject, never truncate or reclassify

**Layer/profile:** L0/L2; N2. **Prerequisites:** P-02/03/09; AM-07 public valid payload/encoding. **Original references:** REL-08; Q-SEC-07/10, Q-DB-02; B2/B3/B10, C-WIRE.

For **each** existing profile use a valid public storage payload with independently controlled encoded plaintext sizes exactly M and M+1, where M is the matrix budget. Exact M is accepted and opens to exactly M original bytes. Size 0, M+1 and invalid payload fail without truncation, writes, revisions, extra profile selection or replacement of the previous valid record. Large `effective_policy` payloads use their 1,048,576-byte storage budget rather than a smaller command budget; command-budget enforcement is separately observable and cannot redefine this budget. Existing profile envelopes must be format 1/AES-256-GCM with exactly 12-byte nonce and 16-byte tag and table schema 1. Unknown explicit wire identity, schema/format 0 or unsupported 2, algorithm substitution, 11/13-byte nonce and 15/17-byte tag are rejected by the supported decoder without destructive fallback. New profiles cannot change the ten old constants. Crypto/provider qualification remains Q-SEC-10/L6, not this structural pass.

### LATS-23 — AAD/key/scope/revision substitution cannot open a protected record

**Layer/profile:** L0 independent encoding vectors + L2; N2/N5. **Prerequisites:** P-02/03/09 and AM-07 exact AAD framing. **Original references:** OWN-01, TAX-07, REL-08/09; Q-SEC-01/07/09/10, Q-DB-02/10; B2/B3/B10, C-WIRE.

Keep one valid envelope unchanged while independently substituting each bound coordinate: domain, envelope format, algorithm, storage-key reference/wrong qualified key, explicit profile/schema, organization, company, branch, record identity, applicable throttle dimension and record revision 17→18. Representative same-key-identity cross-profile pairs are `account`/`effective_policy` and `local_session_issuance`/`local_refresh_issuance`/`local_session_archive`; check throttle `account` versus `device:05000000-0000-4000-8000-000000000001` and then the D2 canonical dimension. Each substituted read rejects and reveals no private payload; there is no fallback to another profile/key/scope and neither source nor target is overwritten/reset. The unchanged original still opens after each rejected substitution. Independently bit-flip ciphertext, nonce and tag and truncate the envelope: reject with the original record retained. Exact public AAD vectors must assert length framing and original byte compatibility, including independently published valid field-boundary collision candidates; absent domain/key/framing serialization is AM-07 and cannot be inferred from implementation. A structural constant check alone does not satisfy the cryptographic substitution variants.

### LATS-24 — Secrets remain inside protected/private paths in every outcome

**Layer/profile:** L2/L3/L4/L5; L6 private-store/export custody separately; N2/N4/N5. **Prerequisites:** P-01/02/03/04/05/08/09. **Original references:** OWN-02, REL-09/10, UX-06; Q-SEC-03/08/10, Q-DB-10; B3/B4/B5/B8, C-WIRE.

Privately provision distinct execution-generated canaries for each synthetic password/PIN, verifier, bearer token and protected payload sensitive field. Exercise wrong credential, verified login, unavailable verifier, rejected stale attempt, malformed/tampered storage, cancellation, uncertain commit, reopen and approval. Inspect the real safe error/results, diagnostics, crash/analytics routes, public record projections and ordinary authorized exports: none contains any canary, credential/verifier bytes, private-key material, complete bearer secret or decrypted protected record. Public identifiers/hash references and safe classification/correlation metadata must not be used to reconstitute credentials. A qualified encrypted recovery package may retain required protected material as authenticated ciphertext, with no plaintext secret or old device private-key export. Record only secret-search counts (exactly 0), redacted classifications and package/protocol identities; never print matches or raw expected secrets. Native secret-store/device custody remains an independently unexecuted profile until actually exercised.

## Completion and change control

All cases and platform/profile/subvariation records start NOT_RUN. The companion register is a design inventory only, with no observed outcomes or evidence. Missing prerequisites are listed, not declared implementation defects. Executors later wire to production paths and record evidence separately; they cannot weaken an assertion, fill an ambiguity from source, replace a missing boundary with a fake verifier/in-memory store, silently omit a matrix row, or turn a blocked/unexecuted variation into a pass. Any normative clarification that changes an input/oracle needs a separately designed version and retained rationale before its execution. Lead integrity review/freezing and later execution do not alter this designer's isolation attestation.
