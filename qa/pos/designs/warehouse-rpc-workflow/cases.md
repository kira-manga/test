# Frozen cases — warehouse-rpc-workflow/v1

All named variants start **NOT RUN**. Source aliases, layer definitions, barriers
and global platform/network variants are in [README](README.md). Fixtures are in
[fixtures.json](fixtures.json). “No effects” means no committed warehouse mutation
or unrelated business effect; a truthful refusal record and required security
audit are permitted. Display/acknowledgement never deletes Master history.

## WH-RPC-001 — Explicit profile and exact source lifetime

- Sources: W Shared and native boundaries; S Scope and availability/Identity;
  D §§5.1, 10; P §§5–7; A OWN-01, REL-01; Q-SEC-01/02, Q-DI-01/02.
- Layers: SUPPORT L0/L1; QUALIFICATION L3/L4. Fixture F-AUTH.
- Actions/variants: select WAREHOUSES under each explicit native custody
  disposition; also select the unchanged supplier and authentication-only profiles.
  Attempt omitted disposition, transport-READY-only and admitted-but-not-login access.
- Expect: WAREHOUSES exposes pos.warehouse.read/1, pos.warehouse.execute/1 and
  pos.warehouse.lookup/1 only for this bounded profile. Existing pos.business.*
  supplier descriptors remain
  version 1 and retain their supplier semantics. Authentication-only selection
  exposes no warehouse business action. Missing required attachment is truthfully
  unavailable. Selection/READY/admission grants 0 protected disclosures/mutations.
  All accepted calls and close belong to the actual retained original Host/Client;
  detached or already closed sources cannot publish results.

## WH-RPC-002 — Usable bounded browse and direct detail

- Sources: W Directory and command behavior; R coherent read/continuation rules;
  D §§2.2, 6; K §8; A UX-05, REL-01; Q-DB-07, Q-UX-01/02/03.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L4. Fixtures F-AUTH, F-DIRECTORY.
- Actions: in Arabic RTL and English LTR browse limit 50, follow its scoped
  keyset continuation and open warehouse 001 by its displayed ID. Repeat limit 1.
- Expect: with sufficient existing byte budget, first page has 50 distinct records,
  next has the remaining 3, and terminal continuation explicitly indicates completion.
  Union is exactly the 53 fixture IDs; limit 1 traversal has 53 singleton pages.
  Names, ID, active=true and displayed storage revision 12 match detail 001.
  Every page reports its actual branch revision. Direct detail does not mutate
  directory/guard state. Inputs and recovery actions are usable by touch/keyboard.
- Changed-cut variant: hold page 1, commit a separate permitted rename, then request
  page 2. Its changed observed revision is exposed or the old cursor is truthfully
  refused; the UI must not present both pages as one unchanged coherent snapshot.

## WH-RPC-003 — Read refusal and whole-page validation

- Sources: W Directory and command behavior; R complete-operation/output rules;
  D §§5.4, 6; A CFG-06, UX-08; Q-SEC-07, Q-DB-06/07.
- Layers: SUPPORT codec/presentation L1; QUALIFICATION L2/L3/L5.
  Fixtures F-DIRECTORY, F-INVALID.
- Actions/variants: limits 0 and 51; unsupported query/version/barcode selector;
  malformed ID/cursor; wrong-scope continuation; denied read; failing/corrupt
  storage; response containing 51 entries, invalid/control-bearing names, invalid
  ID or missing revision, including a malformed entry that filtering would hide.
- Expect: truthful bounded refusal/unavailability; 0 partially presented private
  entries and 0 business effects. A refusal, unsupported/corrupt result or decoder
  failure is never a complete empty success. Complete-page validation precedes
  filtering/presentation. A genuinely empty authorized directory is the distinct
  successful 0-entry, terminal-continuation control variant.

## WH-RPC-004 — Create, actual retained result and acknowledgement

- Sources: W Directory/Original submission; D §§2.1, 5.1–5.3; K §§7–8;
  O §11; A UX-01, REL-01/04; Q-DB-03, Q-UX-06 (directory portion).
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L4. Fixtures F-CREATE, F-GUARDS.
- Actions: create the fixture ID with both names and active=true, with no expected
  storage revision. Observe INTENT_STORED then DISPATCH_STORED, then the real result.
  Browse/detail the new record, display the genuinely retained terminal result,
  and durably acknowledge that displayed original.
- Expect: 0 mutator invocations before both durable milestones. One immutable
  original O-CREATE produces exactly 1 warehouse addition, total 54, with the
  requested ID/names/active and actual returned revision. Result identity/digest,
  actor, effect, audit and outbox agree and commit before success. Acknowledgement
  clears this displayed active-work marker after its durable commit; Master
  operation/history remains. Every F-GUARDS value is unchanged.

## WH-RPC-005 — Rename the displayed warehouse

- Sources: W Directory/Original submission; D §§2.2, 5; K §8;
  A UX-05, REL-04; Q-DB-03, Q-UX-01/02.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L4. Fixture F-RENAME.
- Actions: open detail 001 at storage revision 12; submit the new Arabic and
  English names with that actual ID/revision and active=true; display, retain and ack.
- Expect: saved original pins warehouse 001 and revision 12. Exactly one rename
  affects that ID, count stays 53, active remains true, and all other names/IDs
  and F-GUARDS stay unchanged. Result/detail expose the actual new storage and
  branch revisions, not a Client-invented revision. Arabic/English presentation,
  runtime language change and keyboard submission preserve the same original.

## WH-RPC-006 — Existing input and finite-carrier bounds

- Sources: W Directory/Shared boundaries; B; D §§2.1, 5.2, 10;
  Q-SEC-07; A UX-05 (localized input portion).
- Layers: SUPPORT L1 codecs/normalization; QUALIFICATION L3 request boundary.
  Fixture F-INVALID.
- Actions/variants: each localized name at 159 and 160 characters; separately
  each at 161; U+0000/U+0009/U+000A/U+007F controls; negative/nonintegral/overflow
  revisions; create with an edit revision; edit missing its displayed revision;
  unsupported version; bearer lengths 51/52/53; encoded size at the unchanged
  declared maximum and one byte above it.
- Expect: valid 159/160-character names retain their full content; 161 and controls
  are refused, with no committed effect. Invalid creation/edit revisions and
  incompatible input fail truthfully. Exactly 52 bearer bytes are copied unchanged;
  51/53 are rejected without padding/truncation. Size bound includes outer encoding;
  oversized data is refused rather than shortened or converted to empty success.
  Synthetic 52-byte input establishes carrier support only, never authentication.

## WH-RPC-007 — active=false is controlled-retirement refusal

- Sources: W Directory and command behavior; D §4.5; O §11;
  A STK-04 (preserved custody/availability portion); Q-DB-03, Q-RES-02.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L4. Fixture F-RETIRE.
- Actions/variants: submit active=false for existing warehouse 001, then separately
  for an otherwise valid new warehouse. Retain/display the actual terminal refusal;
  reopen the exact retained journal and acknowledge only that matching refusal.
- Expect: exact reason **warehouse.controlled_retirement_required**, noncommitted
  business result. Existing active flag/names/revision stay unchanged; the new
  warehouse is absent. Both start independently: count stays 53, warehouse effects
  0; F-GUARDS are unchanged, including stock, reservations and physical evidence.
  The saved original still contains active=false; neither retention, recovery nor
  acknowledgement changes it into a successful create/rename/retirement.

## WH-RPC-008 — Immutable staging and durable dispatch

- Sources: W Original submission; S Data and persistence; D §§2.1, 5;
  A UX-01/06, REL-10; Q-RES-02, Q-NAV-03.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L4/L5. Fixture F-CREATE.
- Actions/variants: fail exact-journal save; succeed save but fail dispatch-marker
  retention; after INTENT_STORED edit names/ID/revision/active in the UI, duplicate
  tap and key-repeat; retry UI submission while work is unresolved.
- Expect: save/dispatch failure invokes mutator 0 times. A saved original retains
  exactly its operation ID, normalized payload, digest, actor/device/branch and
  expected revision; editing cannot replace it or create another active original
  over unresolved work. After durable dispatch, initial invocation is at most one.
  Caller editing is not a refusal, authoritative absence or new-operation permission.

## WH-RPC-009 — Lost delivery and explicit original lookup

- Sources: W Original submission; S original recovery/NeverReinvoke;
  D §§5.2–5.3; A REL-03/04, UX-06; Q-RES-02/04.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L4/L5. Fixtures F-CREATE, F-RENAME.
- Actions/variants: drop before Master receipt after DISPATCH_STORED; drop committed
  response at MASTER_COMMITTED; lose a recorded stale-edit refusal; partition Client.
  Reconnect and explicitly look up the saved original with current recovery authority.
- Expect: delivery loss retains uncertainty and the same identity/digest, with no
  automatic execute reinvocation or replacement original. A genuine current lookup
  returns that original committed result or recorded refusal, or truthful
  IN_PROGRESS/authoritative NOT_RECORDED as applicable to the actual cut.
  No caller-supplied absence, timeout or transport receipt can settle it. Lookup
  itself has 0 configuration effects; a committed create remains exactly 1/total 54.
  NeverReinvoke remains intact; this case does not authorize a new dispatch path.

## WH-RPC-010 — Cancellation, decoding and result-retention failure

- Sources: W Original submission; R disclosure; S Data and persistence;
  A REL-03/10, UX-06; Q-DB-06, Q-RES-02, Q-NAV-04.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L4/L5. Fixture F-CREATE.
- Actions/variants: cancel an accepted call before/after commit; truncate or corrupt
  response decoding; fail client result write at RETENTION_HELD; Back/close/reenter.
- Expect: no fabricated rejection/absence/success or automatic new invocation.
  Original remains discoverable and uncertain until genuine terminal retention or
  authorized lookup resolves it. A decoded receipt alone cannot enable acknowledgement.
  If Master committed, effect/result/audit/outbox survive exactly once, total 54;
  if no commit occurred, additions 0. Recovered outcome retains the original actor.

## WH-RPC-011 — Atomic commit and genuine process restart

- Sources: W Original submission/Completion; D §§5.2, 7, 10;
  P §§11, 18.5; A REL-04/08/10; Q-DB-02/03/04/06, Q-RES-02/09/13.
- Layers: SUPPORT fault-port L1; QUALIFICATION L2/L3/L5. Fixture F-CREATE.
- Actions: inject I/O failure before and after each meaningful warehouse/result/
  audit/outbox write; terminate before commit and at MASTER_COMMITTED before
  reply; reopen actual production storage and the exact native intent owner.
- Expect: precommit schedules have 0 committed additions and no partially committed
  success bundle. Postcommit schedules have one original addition/result/effect/
  audit/outbox bundle, total 54, recoverable from a fresh process/connection.
  Queued outbox failure cannot change a committed result into refusal or duplicate
  its warehouse. Original/pending/result state and F-GUARDS survive; no automatic
  login, dispatch, empty-history substitution or destructive reset.
- Limits: a controlled throw is SUPPORT; genuine process kill/reopen is required.
  Hardware power interruption and complete backup/restore remain separate, NOT RUN.

## WH-RPC-012 — Durable duplicate identity and changed-payload refusal

- Sources: W Original submission; D §§2.1, 5.1–5.4, 7;
  A REL-04/08; Q-RES-02, Q-DB-03.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L5. Fixture F-CREATE.
- Actions: concurrently deliver the same original from two accepted request contexts,
  release with PRECOMMIT/MASTER_COMMITTED barriers, then repeat after actual restart.
  Separately reuse its operation ID with changed names, active, target, expected
  revision, actor or branch.
- Expect: matching original yields the same stored result and exactly one addition,
  total 54, irrespective of transient request/connection identity. Changed semantic
  payload is conflict/refusal; changed owner/scope is denial. Original result/digest/
  actor are untouched. No second effect/outbox business-work set or replacement ID
  is manufactured to hide the conflict.

## WH-RPC-013 — Stale and concurrent optimistic rename

- Sources: W Directory; D §§2.2, 5.2–5.4; A CFG-02 (version binding
  portion), REL-04; Q-RES-01/02, Q-DB-03.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L5. Fixture F-RENAME.
- Actions: two authorized Clients display warehouse 001 at revision 12 and submit
  different names/original IDs. Order the winner's completed commit before the
  loser's protected revision decision; also submit a previously displayed stale edit.
- Expect: exactly 1 rename; loser gets the actual recorded revision-conflict refusal
  and keeps its original revision 12/payload/digest. Count stays 53. Recovery returns
  its same refusal; refreshing UI cannot silently amend or redispatch the old
  request. A later corrected operation requires explicit resolved-work handling.
  Neither old rename can overwrite the winner; guard state and other warehouses stay.

## WH-RPC-014 — Matching durable acknowledgement only

- Sources: W Original submission; S Data and persistence; D §5.3;
  K §2; A CFG-07, UX-06; Q-RES-02, Q-NAV-03/07.
- Layers: SUPPORT L1; QUALIFICATION L2/L3/L4/L5. Fixture F-ACK.
- Actions/variants: acknowledge before genuine terminal retention; pass another
  original/digest/owner; fail acknowledgement write at ACK_HELD; lose its response
  after durable commit; reopen; repeat the successful acknowledgement.
- Expect: premature/mismatched/failed acknowledgement clears 0 originals. Genuine
  matching durable acknowledgement clears only the displayed retained original A
  (one active-work marker), is safe to repeat and cannot clear B or evidence E.
  Lost acknowledgement response does not justify clearing another current result.
  Master result/audit/history and every F-GUARDS value remain unchanged. A failed
  matching write retains A for retry; uncertainty is never acknowledged away.

## WH-RPC-015 — Current permissions, session and resource matrix

- Sources: W Current Master authority; R; D §§2.2, 5–6;
  P §§5–7; K §1; A OWN-01, CFG-03/05/06; Q-SEC-01/03/05/06/09.
- Layers: SUPPORT policy L1; QUALIFICATION direct L3/L5. Fixture F-AUTH.
- Actions/variants: exercise read/execute/lookup with read-only, configure-only,
  recovery-only and full grants; wrong target resource/revision/branch; forged actor/
  grants; expired/revoked session, disabled employee, unadmitted/retired device;
  admitted-only and unrelated service/central identities.
- Expect: read needs CATALOG_READ/PERFORM; configuration needs current
  WAREHOUSE_CONFIGURE/ADMINISTER for the actual target and original revision.
  Lookup needs current original-result recovery permission and original ownership.
  No grant/login/cache implies another grant. Read-only cannot mutate; configure-only
  cannot disclose reads or recover without their grants; same-owner recovery-only
  may recover its permitted original while new configuration is refused.
  All denied variants disclose 0 private records/results and commit 0 mutations.

## WH-RPC-016 — Revocation serialized against commit

- Sources: W Current Master authority; P §7; K §1;
  A CFG-05, REL-10; Q-SEC-06, Q-RES-01.
- Layers: SUPPORT ordering L1; QUALIFICATION L2/L3/L5. Fixture F-CREATE.
- Schedule REVOKE_FIRST: at PRECOMMIT complete local configure-grant/session/device
  revocation before the protected commit decision, suppress Client notifications,
  then release. Expect 0 additions, no success and truthful current refusal/unknown
  boundary; stale Client grants do not authorize the commit.
- Schedule COMMIT_FIRST: establish MASTER_COMMITTED, then complete revocation before
  held private response release. Expect exactly 1 durable addition/bundle, total 54.
  Revocation cannot rollback it, expose an unauthorized late result or permit a new
  write. Later same-owner recovery requires its independently current permission.
  Revocation requests/ACKs alone are not proof of ordering.

## WH-RPC-017 — Output cutoff and retired response context

- Sources: W Current Master authority/Shared boundaries; R complete-output rules;
  S revocation/disclosure rules; P §§7–8; A OWN-02, CFG-05/07;
  Q-SEC-04/06, Q-DI-02.
- Layers: SUPPORT context L1; QUALIFICATION L3/L4/L5. Fixtures F-AUTH, F-CREATE.
- Actions/variants: at READ_OUTPUT_HELD revoke the read grant; hold execute/lookup
  terminal private output and remove its required disclosure permission; separately
  logout, retire/reconnect or replace the original physical response context before
  releasing held data. Include grants-only activation and same-coordinate successor.
- Expect: 0 private output after the corresponding cutoff; no partial page, late
  result or stale-session frame in the replacement UI. Status/identity availability
  may remain only within current grants. Prior committed result persists exactly
  once for permitted original recovery, with no new configuration effect. Cleanup
  or successor connection readiness cannot adopt the retired callback/output owner.

## WH-RPC-018 — Exact native journal, account switch and reopening

- Sources: W Shared/Original submission; S native persistence/ownership;
  P §§8, 18.5; A OWN-02, REL-03/04/07/09, UX-06/07;
  Q-SEC-04/09, Q-RES-09/10, Q-NAV-06/07, Q-DI-02.
- Layers: SUPPORT state/lifetime L1; QUALIFICATION native L2/L3/L4/L5.
  Fixtures F-AUTH, F-ACK; both native custody dispositions.
- Actions: leave A's original uncertain, switch to B, release A's old response;
  try newly created same-coordinate owner adoption. Close/reopen the genuine
  preserved native owner; also exercise missing/corrupt/wrong-key intent history.
- Expect: B sees 0 A private results and cannot adopt/ack/relabel its original.
  A's original identity/digest/history and evidence remain protected. A genuine
  reopened continuity owner recovers that saved original under a fresh permitted
  session, not an old borrowed callback. Newly created lookalike custody refuses
  adoption. Missing/corrupt history is truthful recovery-required/unavailable, never
  pristine empty history. No borrowed cohost credentials, automatic login/dispatch
  or branch-backend termination from cashier logout. Close completes only for the
  genuine selected lifetime, with credentials and intent storage remaining distinct.

## WH-RPC-019 — Cross-profile route refusal

- Sources: W Current Master authority/Shared boundaries; S Scope and availability;
  R query identity separation; D §§5.2, 6, 10;
  A CFG-03/06, OWN-01; Q-SEC-01/05/07/09.
- Layers: SUPPORT carrier/profile L1; QUALIFICATION direct admitted L3/L5.
  Fixture F-PROFILE.
- Actions: send supplier, tender, sales-route, SKU, receiving, physical and approval
  selector requests to each applicable warehouse read/execute/lookup route, including
  an otherwise granted shared configuration key. Send a warehouse original/query to
  supplier pos.business.* routes; try caller-selected profile/query keys.
- Expect: route fixes its own warehouse or supplier profile independently.
  Cross-profile input/refusal yields 0 private records/original results and 0
  warehouse/supplier/stock/cash effects. No broad configuration grant, selector,
  decoded DTO or claimed recovery coordinates turn one route into another capability.
  Unchanged valid supplier/authentication behavior remains separately available.

## WH-RPC-020 — Supported bearer copies and completed cleanup

- Sources: W Shared boundaries; C Bearer ownership; B; P §5;
  Q-SEC-07/08, Q-DI-02.
- Layers: SUPPORT exact-buffer L1/L5; QUALIFICATION admitted route drain L3/L5.
  Fixture F-BEARER; Read, Execute and Lookup; one/two accepted borrows.
- Actions: capture supported 52 bytes, then change caller buffer; at BORROW_HELD
  retire the request, attempt new borrow/claim, cancel one awaitCleanup waiter,
  complete accepted borrows and await cleanup twice.
- Expect: each request/borrow initially holds all original 52 bytes, independently
  of caller changes. Retirement denies new uses immediately; isDestroyed alone
  does not mean cleanup finished. An accepted borrowed copy stays intact until its
  release, and is all zero before its borrow finishes. After all accepted borrows,
  request-owned bytes are all zero, isCleanupComplete=true and waits succeed.
  Cancelling a waiter does not cancel cleanup. Caller buffer remains the explicitly
  changed 52 AA bytes; a separately captured request retains its original 52 bytes.
  No buffer values enter genuine-run evidence.

## WH-RPC-021 — One exact callback claimant, including refusal

- Sources: W Shared boundaries; C Exact callback ownership/Retained decoder;
  P §5; Q-DI-02, Q-SEC-07.
- Layers: SUPPORT concurrent owner L1/L5; QUALIFICATION admitted callbacks L3/L5.
  Fixtures F-BEARER, F-AUTH; each of Read, Execute, Lookup.
- Actions: use CLAIM_HELD to race two callbacks for one exact decoded request;
  race expiry; make the winner fail admission, lack capacity, throw or be cancelled.
- Expect: exactly 1 successful claimant. Loser refuses without destroying the
  winner's input; expiry cannot steal a claimed request. Every successful claimant,
  including refusal/cancellation, finishes its own completed cleanup. Accepted
  callback accounting/drain includes noncancellable owned cleanup. Same-coordinate
  requests and failed claims grant 0 use of another owner's bearer/private output.

## WH-RPC-022 — Retained capacity, exact census and confirmed close

- Sources: W Shared boundaries; C Retained decoder and shutdown;
  Q-DI-02, Q-SEC-07; A REL-03 (truthful source lifetime portion).
- Layers: SUPPORT decoder/census L1/L5; QUALIFICATION original source L3/L5.
  Fixture F-CAPACITY. Apply the unchanged cleanup capacity within one exact retained
  request owner; do not infer a new global cross-attachment capacity pool.
- Capacity variant: retain 96 Read + 80 Execute + 80 Lookup = 256 requests.
  The 257th is refused. Retire one held borrower: terminal-but-incomplete retention
  remains 256. Complete its cleanup and observe retention release: count becomes
  255; one replacement can be
  admitted, restoring 256. No premature retention release or forced active wipe.
- Age variant: monotonic age 29.999 seconds cannot trigger ordinary age reaping;
  at 30.000 seconds an unclaimed request may retire. An aged claimed/borrowed input
  cannot be stolen or dropped before completed cleanup.
- Shutdown variant: order ADMISSION_HELD and CLOSE_HELD with active borrow/claim,
  waiter cancellation and refused successful claimant. Retirement denies new inputs;
  the exact final census includes every earlier accepted input. Source/drain close
  cannot succeed before each exact cleanup and actual SDK close complete. Failed/
  incomplete cleanup remains retained and honestly incomplete. A cancelled waiter
  cannot force-close the owner; no detached/successor facade can finish its census.
