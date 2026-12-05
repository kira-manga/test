# Kitchen board action review cases — specification v1

All layer outcomes are `NOT_RUN`; all production wiring is `UNBOUND`.
References are defined in README.md. Each named variant is a separate observation,
not permission to weaken an assertion or to count a whole original scenario as passed.

## Common setup and oracles

Use F-BOARD-Q for Start and F-BOARD-R for Ready unless a case names another fixture.
Load a current protected `StationTasks` page into session A, then explicitly select
the specified row/action. Put a deterministic barrier before its fresh `Task`
reply. The recorded selector must contain the exact station/task selected; a
station page, order read, cached task or a different task cannot substitute for it.

**REVIEW-S** is `FOOD_STATION_START` with F-BOARD-Q's exact selected IDs and expected
versions; **REVIEW-R** is `FOOD_STATION_READY` with F-BOARD-R's corresponding values.
The selection must have validated all eight task coordinates, including states.
The review is visibly for the chosen station/order/portion/task and expected
versions. Starting it requires no raw-ID typing or copying. Until explicit Stage,
no original operation is allocated; until explicit Submit, no Start/Ready command
is dispatched. Selection, refresh, rejected replies, cancellation and navigation
allocate zero operations and dispatch zero business commands. Confirmation alone
does not substitute for the distinct Stage or Submit decision.

**NO-EFFECT** means no preparation transition or new task/ingredient issue,
reservation/reversal/waste, payment/cash movement, or independently sent kitchen
ticket. F-LEDGER remains bread 8, meat 1,200 g, reserved ingredients zero, collected
money/cash zero. At L1, command/identity-boundary observations establish only the
absence of controller dispatch. L2/L3 additionally inspect durable tasks, ingredient
allocations, money ledgers, original results and downstream identities through
independent protected reads/fresh storage connections. Do not require that a
legitimate denial or existing Start/Ready event omit its permitted audit record.

**REFUSE-REVIEW** means no Start/Ready form from the failed selection, no silent
switch to the other action, no adoption of newer coordinates and NO-EFFECT.
Expose a safe unavailable/denied/refresh-required outcome appropriate to the actual
failure, with no unauthorized data. Exact translated text is not a wire contract.

## Shared controller obligations (L1)

### KBA-001 — Start from the selected row

- Fixtures/actions: F-BOARD-Q, first-page selector; press Start preparation; hold
  then release the matching protected Task reply. Stop before confirmation.
- Expected: before reply, no action review; after reply, REVIEW-S. Displayed and
  reviewed coordinates are identical. Allocation count 0, command count 0,
  NO-EFFECT. Open task remains available.
- References: B-S/B-I; OP-5/OP-6; SC KIT-01, KIT-06, UX-05; Q-NAV-03, Q-UX-04.

### KBA-002 — Ready from the selected row

- Fixtures/actions: F-BOARD-R, paged selector; press Mark ready; release the exact
  matching Task reply. Stop before confirmation.
- Expected: REVIEW-R, no Start form, no identifier retyping; allocation count 0,
  command count 0, NO-EFFECT. The paged board's station/cursor is retained.
- References: B-S/B-I; DOM-4; SC KIT-14, UX-05; Q-NAV-03, Q-UX-04.

### KBA-003 — Shortcut eligibility and existing Open task

- Fixtures/actions: F-ELIGIBILITY; inspect each named state-pair row, then use
  Open task with a fresh protected Task reply. Rows are independent variants.
- Expected: exactly the shortcut set declared for each pair in the fixture;
  QUEUED/QUEUED offers Start only, STARTED/PREPARING Ready only. Every otherwise
  authorized row retains Open task and its existing legitimate detail actions.
  Neither viewing a row nor Open task automatically stages/submits anything.
- References: B-S clarification/B-I; OP-6; DOM-4; SC KIT-14, OWN-07; T18.

### KBA-004 — Every selected-row coordinate must agree

- Fixtures/actions: select Start in F-BOARD-Q. Reply with exactly one substitution
  from F-MISMATCH per variant: station, task, order, portion, order revision,
  preparation revision, task state, preparation state. Also run the declared
  Ready order-revision substitution against F-BOARD-R. Retain every other field.
- Expected for every variant: REFUSE-REVIEW. The selected snapshot is not silently
  rebased, and a newer eligible action is not opened on its behalf. A subsequent
  explicit board refresh and new selection may start a new fresh-read journey.
- References: B-S/B-I; OP-5/OP-6; SC KIT-06, KIT-14; Q §5 stale state, Q-NAV-03.

### KBA-005 — Wrong result form, unavailable or denied protected read

- Fixtures/actions: F-BOARD-Q with each F-READ-FAILURE reply: StationTasks page
  where a Task was required; missing Task; malformed required Task coordinate;
  unavailable read; PERMISSION_DENIED; SESSION_EXPIRED. An older matching cached
  Task is also present. Do not grant that cache fresh authority.
- Expected: REFUSE-REVIEW; no fallback to cached Task/other read/action, no private
  task leakage from denial/error. A cancelled read is handled in KBA-007.
- References: B-S/B-V; AUTH; DOM-5; SC OWN-07, REL-03; Q-SEC-06/07/08.

### KBA-006 — Duplicate activation and wrong requested action

- Fixtures/actions: (a) activate Start twice with the first matching reply pending,
  then complete any permitted pending reads; (b) attempt to request a Ready review
  from the exact QUEUED/QUEUED row, and Start from STARTED/PREPARING.
- Expected: (a) one logical selected review, zero staged identities/commands; late
  duplicate completion cannot replay navigation or confirmation. (b) no wrong
  action form and NO-EFFECT; a valid Task must not authorize the wrong action.
  Read coalescing is not prescribed; requests remain bounded to explicit input.
- References: B-S/B-I; SC KIT-02, UX-05/06; Q-NAV-03, Q-UX-05.

### KBA-007 — Pending read cancellation, late reply and changed lifetime

- Fixtures/actions: hold Start's Task reply, then independently (a) cancel its
  pending selection using permitted Back/entry removal; (b) leave for station B and
  complete a fresh Start selection for P1/B in F-MULTI; (c) log out A and log in B;
  (d) replace the current
  permission/session context; (e) replace the connection incarnation and reenter.
  Deliver the old A reply after the new context is current, even if it reports
  success. For (a), also complete the held read by cancellation instead of success.
- Expected: no old Task/review/private data attaches to the current entry or user,
  no late navigation, no success produced from cancellation, NO-EFFECT. In (b), B's
  selector/review remains exact and cannot be overwritten by A. Current grants
  are rechecked before any new protected selection. Entry/session teardown is
  observable; retained originals are separately covered by KBA-010.
- References: B-S; AUTH; SC OWN-02, REL-03/07, UX-06; Q-NAV-03/07/09, Q-DI-02.

### KBA-008 — Fresh return to the same station and pagination selector

- Fixtures/actions: run first-page and paged F-SELECTORS separately. Open the
  selected action review without Stage; return using permitted navigation. Supply
  F-RETURN-PAGE from a new protected StationTasks read instead of the old page.
  The separate failed-return-read variant uses the paged selector.
- Expected: request exactly the originating `stationId` and `afterTaskId` (including
  null versus the non-null cursor). Fresh page members/states replace the former
  snapshot; no old Task/review auto-opens, no cursor reset or station switch,
  allocation count 0, command count 0. A failed return read shows failure and
  does not treat the old page as current authorized evidence.
- References: B-S/B-I; OP-2; SC OWN-07, UX-06; Q-NAV-02/06/09, Q-SEC-04.

### KBA-009 — Existing explicit decisions remain separate

- Fixtures/actions: Start and Ready independently. Select and validate; explicitly
  review, confirm, Stage and Submit, pausing before every next decision. Use the
  fixture's predetermined original ID at Stage and a bounded controlled result.
- Expected: through confirmation allocation 0/submit 0; after Stage one original
  with the selected operation kind, actor, target and expected versions, submit 0;
  only explicit Submit sends that same original. Result acknowledgement does not
  create/repeat another command. A Ready journey never stages Start or Send.
- References: B-S/B-I; OP-5; DOM-5; SC KIT-02, UX-06; Q-NAV-03/04, Q-UX-05.

### KBA-010 — Staged or unknown original survives leaving and returning

- Fixtures/actions: F-ORIGINAL-STAGED and F-ORIGINAL-UNKNOWN separately. Leave by
  permitted navigation, return to the exact originating board selector, then
  log out A/log in B. Reauthenticate A for explicit permitted recovery.
- Expected: original ID, kind, actor, target/expected versions and retained payload
  stay identical. Navigation/return/account switch allocate zero extra IDs and
  submit zero extra commands. B sees no A-private task or original payload.
  The return board is read freshly. Explicit recovery/retry uses the same original,
  honors current authority and reports its original result/status; unknown does
  not become success or a new Start/Ready. A permitted leave guard is respected.
  Revoked nonmonetary-result disclosure is unresolved: require retention and no
  unauthorized disclosure, without asserting an invented access policy.
- References: B-S; AUTH; KEX recovery; OP-2/OP-5; DOM-5/DOM-7; SC OWN-02,
  KIT-02, REL-04/08, UX-06; Q-RES-02/09, Q-NAV-07, Q-SEC-04/09.

## Real Master, persistence and admitted communication (L2 and L3 separately)

### KBA-011 — Current authority at protected read and fresh business commit

- Fixtures/actions: F-AUTH with real production storage. Independently run:
  (a) revoke A's task-read permission while the stale Client misses notification;
  (b) grant read/review, Stage a new unrecorded Start, then revoke Start permission
  before Submit; (c) partition A during session revocation, reconnect with the old
  session and submit the retained unrecorded original; (d) request the protected
  task/transition through a guessed other-branch and, separately, an unassigned
  station selector; (e) retire A's device after review/Stage while its admitted RPC
  connection remains open, then submit the unrecorded original with stale admission.
  Exercise direct requests as well as UI enforcement. Use N0/N3/N7 as applicable.
- Expected: Master denies the current read/first transition independently; no
  unauthorized task details or successful action form, NO-EFFECT. Existing
  successful read or cached grant is insufficient at commit. Client UI clears
  known-private state on context loss. Retained identity is preserved, not replaced
  or automatically retried. Real permitted rejection/audit records may be retained.
- References: AUTH; B-S; OP-2/OP-5; DOM-5; SC OWN-01/02/07, REL-03;
  Q-SEC-01/04/06/09, Q-DB-03, Q §5 wrong actor/scope; T08/T09.

### KBA-012 — Durable Start/Ready and multi-station task-detail continuity

- Fixtures/actions: F-MULTI, F-LEDGER, genuine original Send lineage. Use N0 and
  N2 independently. (1) Select board Start for P1/A, verify no pre-Submit effects,
  explicitly Stage/Submit original S-A. (2) P1/B is now QUEUED/PREPARING: no new
  board shortcut; Open task preserves its legitimate existing Start path. Use
  fresh protected versions and explicitly submit S-B through that detail path.
  (3) From fresh boards explicitly Ready A with R-A, then Ready B with R-B.
- Expected cuts: after S-A, A STARTED/B QUEUED/P1 PREPARING; after S-B, both
  STARTED/P1 PREPARING; after R-A, A READY/B STARTED/P1 PREPARING; after R-B,
  both READY/P1 READY. P2 and its two queued tasks stay unchanged. Each result
  is durable with its own original ID and A's actual actor. Exactly the four
  acknowledged transitions occur once; fresh revisions equal persisted returned
  revisions (no invented numeric increment rule). Bread 8/meat 1,200 g/reserved 0,
  payments/cash 0 throughout. Original issue allocations, four task identities
  and Send identity stay unchanged; no additional Send/independent ticket/issue.
- References: B-S clarification; KEX verification limits; OP-6; DOM-4/DOM-5;
  SC KIT-01/02/14, OWN-07, REL-01; Q-DB-03, Q-RES-01/02, Q-SEC-02; T18.

### KBA-013 — Fresh read refuses stale selection; commit refuses stale review

- Fixtures/actions: F-MULTI with two authorized station actors, N4. (a) Display
  P1/A queued; actor C commits its legitimate Start before A presses board Start.
  (b) Give A a matched Start review and Stage first, then let C commit Start before
  A submits its unchanged original. Also run (a) with an authoritatively retained
  cancelled P1/task in F-CANCELLED-ISSUED, without executing or altering restoration
  workflows.
- Expected: (a) fresh Task reports changed current coordinates; A receives
  REFUSE-REVIEW, never an automatically substituted Ready/newer Start. Cancelled
  work cannot start. (b) Master rejects A's stale first transition with the current
  version conflict, no second start or partial effects. Winner's actual state,
  actor and original remain durable. No automatic rekey/rebase. An explicit fresh
  board read/selection is needed for any later eligible review. A stale screen
  produces no new stock/money/ticket effect.
- References: B-S; AUTH; OP-5/OP-6; DOM-5; SC KIT-06/14;
  Q §5 stale/concurrent state, Q-RES-01, Q-DB-03. This is a bounded stale-entry
  obligation; original before-start reversal requirements retain separate coverage.

### KBA-014 — Lost reply, restart and original-result retry through real boundaries

- Fixtures/actions: Start-after-commit, Ready-after-commit, Start-before-commit
  independently using deterministic transaction/response barriers and N4/N5.
  Submit the staged original; lose the reply. For after-commit variants kill and
  restart Master and Client, reauthenticate A and explicitly recover/retry the
  same original. For before-commit, verify the transaction did not commit, then
  explicitly resubmit the same original after healthy recovery. After a successful
  result, try the same ID with its expected order revision increased by one, the
  same authorized actor/scope and every other payload field unchanged, through the direct
  boundary. Navigate/return during unknown status and retain the station cursor.
- Expected: no false success or automatic new identity/submission. After-commit
  recovery returns the exact original committed result/actor and unchanged stable
  affected IDs; its intended transition occurs once. Before-commit has no partial
  business facts and same-original resubmission commits once. Different content
  under the committed ID returns OPERATION_PAYLOAD_MISMATCH, with
  original result/effects unchanged. Bread 8/meat 1,200 g/reserved 0/payment/cash 0;
  no second task/issue/independent ticket. Fresh durable reads verify all cuts.
- References: B-S; AUTH; KEX recovery; OP-5; DOM-5/DOM-7; SC KIT-02, REL-04/08/10,
  UX-06; Q-DB-03/06, Q-RES-02/09/13, Q-SEC-09.

## Installed application and physical lifetime obligations

### KBA-015 — Installed English/Arabic review and exact station return (L4)

- Fixtures/actions: F-BOARD-Q/F-BOARD-R on actual production Master/local adapter
  or admitted RPC. Independently use English LTR and Arabic RTL, touch and
  keyboard/assistive paths, first/paged selectors; cover the pairs by a reviewed
  pairwise mapping. Select the appropriate shortcut without copying IDs, inspect
  review, cancel before Stage and return. Then repeat an explicitly confirmed,
  staged, submitted and acknowledged original journey. Use N0/N2 and one N3
  unavailable read observation. Duplicate key/touch activation is a bounded input.
- Expected: English labels are Start preparation, Mark ready and Open task;
  Arabic labels convey the same actions with no English-resource fallback.
  Correctly focused accessible action and exact visible task,
  station, portion, order and versions; no auto-dispatch/identity before decisions;
  eligibility/Open task behavior from KBA-003; cancelled/denied/unavailable selection
  never becomes a successful transition. Explicit operation matches the intended
  kind once, original acknowledgement does not repeat it, and return performs a
  fresh exact station/cursor read. Language/focus changes do not alter identities
  or authorization. No technical console/manual ID work is needed.
- References: B-S; OWNER; SC OWN-07, KIT-14, UX-05/06;
  Q-UX-01/02/03/04/05, Q-NAV-04/09, T18. Screenshots supplement semantic/durable
  assertions and cannot supply missing L2/L3 or physical outcomes.

### KBA-016 — Physical mobile Back/background/session lifetime (L6)

- Fixtures/actions: physical Android, iPhone and iPad independently, installed UI
  connected to a genuine Master, N3/N5/N7. Hold a protected Task read, use each
  shipped platform's permitted Back/cancel gesture and account switch, then release
  the late reply. Repeat with a staged/unknown original across lock/background/
  termination/reopening; follow existing hosting and leave-guard rules. Compare
  system/gesture/toolbar Back with the same permitted outcome. Use English/Arabic
  pairwise; include cancellation/reversal of an iOS Back gesture.
- Expected: no protected frame or action from the retired context, no cancelled
  read success, no action replay, no old employee data in the next session; current
  availability/lifecycle is truthful. Authentication and fresh protected reads are
  required on applicable reentry. Original ID/actor/payload/recovery state survive
  and cannot be retagged or reissued; exact station/cursor return remains intact
  when permitted. Master hosting follows its actual OS contract, independent of
  cashier logout. Cancelling a gesture that leaves the same authorized entry alive
  preserves that entry; a current matching read may complete normally, once. A
  reply from an ended context must still be discarded. Record named physical
  devices; simulator/controller results cannot satisfy this row.
- References: B-S; AUTH; OWNER; SC OWN-02, REL-03/07/08, UX-06/07;
  Q-NAV-04/05/06/07/09/10, Q-DI-02, Q-SEC-04/08, Q §14 physical mobile matrix.
