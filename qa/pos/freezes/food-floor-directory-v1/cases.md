# FOOD floor/table directory cases

Version `1.0-draft`. All cases: `NOT RUN`, not frozen. Fixtures are semantic inputs
from [fixtures.json](fixtures.json), not a claim about wire bytes/native schemas.
Source keys and open B-01…B-06 bindings are defined in [README.md](README.md).

## Shared exact oracles

`BASE` is produced by 28 accepted commands: two current floors and three current
tables, with revisions F-A=7, F-B=3, T-010=11, T-020=2, T-030=5. Its 28 logical
committed versions/results retain their original producer and prior source.
Physical row representation is B-03, not an assumed row count. Every case/subcase
resets its fixture independently unless a sequence is stated.

Unless a case supplies a specific vector, replacement names come from
`mutationValues.defaultReplacement`; all other current definition fields are
preserved. FFD-011 uses `retryA` then `retryB`; FFD-013 uses `concurrentA` and
`concurrentB`. Creation and duplicate-label inputs use their named fixtures.

`NO_EFFECT` means every current definition/ID/revision/literal field/relationship
and every earlier successful result/history entry remains unchanged; zero new
successful definition versions and zero configuration outbox effects. Sentinel
bills keep their IDs, owners and payable/collected/due amounts; cash=100000 minor,
bread=10 and meat=1500 g remain unchanged; no new kitchen/stock/payment/drawer/
receipt effects. A retained rejection/security audit is permitted. Read and
selection cases require `NO_EFFECT` even when successful.

Every successful replacement adds exactly one logical committed version/result,
one audited configuration transition and one durable configuration outbox effect,
with the original operation ID/actor. Its selected definition advances once;
unaffected definitions do not advance. Every successful create adds one retained
ID at revision 1. Counts below are logical observable counts, not storage layout.

All negative business cases must exercise direct production requests as well as
appropriate UI states. L2/L3 outcomes need a fresh production connection/process
read of committed state. N1/N2 is the ordinary local baseline; add profiles listed
per case. Exact unlisted refusal codes remain B-02 instead of guessed equality.

## Specification

### FFD-001 — Empty real branch

- Sources: S-BOUND, S-T15, S-READ; REL-01; Q-SEC-02, Q-DB-01.
- Layers: L2/L3/L4; protected same-device and admitted client; N1/N2.
- Fixture/actions: `EMPTY`, explicitly granted reader; query `Floors(null,20)`,
  tables for an unknown floor and detail for an unknown table; open directory.
- Expected: `configured=false`; zero invented floor/table rows, no selected
  floor/table, and no occupancy label. Unknown IDs do not create definitions.
  Repeated reads/recomposition allocate zero new IDs and persist zero commands.
  `NO_EFFECT`; terminal `nextAfter=null`.

### FFD-002 — Real page/detail projection and exact revisions

- Sources: S-BOUND, S-ID, S-READ; OWN-01/03; Q-SEC-06, Q-DB-07.
- Layers: L2/L3; N1/N2.
- Fixture/actions: `BASE`; query `Floors(null,20)`, `Tables(F-A,null,20)`,
  `Tables(F-B,null,20)`, `Table(T-010)` and `Table(unknown)`.
- Expected: all responses echo the exact query and `configured=true`. Floor list
  is F-A,F-B by stable ID, with revisions 7,3, and has no tables/selected floor.
  F-A table list is T-010,T-030 with revisions 11,5; F-B list is T-020 revision 2.
  Each tables page carries its exact current parent floor, no floor-list rows.
  T-010 detail has exactly one table revision 11 and F-A revision 7, no next
  cursor; unknown detail has zero tables/no selected floor. Literal fields match
  BASE, including disabled rows. Responses contain no bill/owner/customer/kitchen/
  payment projection. `NO_EFFECT`; layoutOrder does not reorder ID-keyset pages.

### FFD-003 — Create, replace and recover a definition

- Sources: S-BOUND, S-CMD, S-HISTORY; REL-04; Q-DB-03, Q-RES-02.
- Layers: L2/L3/L4; N1/N2/N4.
- Fixture/actions: `BASE`; explicitly open new floor editor F-C; save with no
  expected revision. Explicitly open new table editor T-040 for F-C; save with
  no expected revision. Replace T-040 using captured revision 1, changing only
  names/layout order to the fixture's replacement values.
- Expected: three `food.floor.saved` results with original target IDs and
  revisions 1,1,2. Final retained counts are three floors/four tables and 31
  logical committed versions/results. F-C revision 1 and T-040 revision 2 are
  read from fresh production storage; other revisions are unchanged. English/
  Arabic values, layout order and active state are exact. Original producer/
  prior-source chain and three durable outbox effects exist. No business sentinel
  changes. Exact recovery/wire proof bindings are B-01/B-03/B-06.

### FFD-004 — Name length, controls and literal Unicode

- Sources: S-BOUND, S-ID, S-FOOD; UX-05; Q-SEC-07, Q-UX-01/02.
- Layers: L0/L1 supporting plus L2/L3/L4; N1/N2.
- Fixture/actions: independently replace F-A revision 7 and T-010 revision 11
  with every `nameVectors` input, leaving other fields valid; repeat boundary/
  control vectors with English/Arabic fields exchanged.
- Expected: valid ASCII 160 units and 80 supplementary emoji (160 UTF-16 units)
  save at revision 8/12; ASCII 161 and 80 emoji plus one ASCII (161 units) refuse
  with `NO_EFFECT`. At least one nonblank language is required; two blank names
  refuse. Every U+0000–001F and U+007F vector refuses. Valid Arabic, spaces around
  a nonblank name, decomposed/precomposed accents and U+202E remain literal: no
  trimming, normalization or forced translation. One-language display fallback
  does not write a value into the blank stored language. Rejection code is B-02.

### FFD-005 — Order and identifier bounds

- Sources: S-BOUND, S-ID; Q-SEC-07; quality §5 boundary expansion.
- Layers: L0/L1 supporting plus L2/L3; N1/N2.
- Fixture/actions: independent F-A/T-010 replacements at exact current revision;
  use layout order 0,9999,-1,10000. Separately submit malformed IDs/form input
  from the fixture, with otherwise valid values.
- Expected: 0 and 9999 persist exactly with one revision increment. -1/10000,
  malformed identifiers, unsupported form version, unknown scalar field or
  supplied line refuse safely with `NO_EFFECT`, no truncation/coercion or
  unintended order action. Exact malformed wire/refusal binding is B-01/B-02.

### FFD-006 — Retained caps include disabled definitions

- Sources: S-BOUND, S-ID, S-CMD; Q-DB-03, Q-SEC-07.
- Layers: L2/L3; N1/N2/N4.
- Fixture/actions: `CAPACITY` has 16 floors/100 tables, all tables disabled.
  Attempt distinct floor 17 and table 101; then replace existing F-01 and T-001
  with exact revision 1, retaining IDs/parent, changing a valid name.
- Expected: each new definition returns `food.floor.capacity` with null ID/
  revision and `NO_EFFECT`; no successful truncation. Existing replacements
  succeed at revision 2 despite full capacity. Final retained counts remain
  16/100, with 118 logical successful versions versus baseline 116. Disabled
  records never release capacity; no delete control is offered.

### FFD-007 — Invalid references and disjoint identity

- Sources: S-BOUND, S-ID, S-CMD; OWN-01; Q-SEC-01/07/09, Q-DB-03.
- Layers: L2/L3; N1/N2/N4.
- Fixture/actions: independent `BASE` attempts: create table with unknown floor;
  reference a known floor from another branch/company; create table whose ID is
  F-A; create floor whose ID is T-010. Keep valid names/order/revision semantics.
- Expected: unknown parent returns `food.table.floor_required`; each cross-scope
  reference refuses without revealing foreign definitions; cross-kind collision
  returns `food.floor.identity_conflict` with null ID/revision. Each has
  `NO_EFFECT`, no orphan, remapped ID or partial parent/child writes. Exact
  authority-stage cross-scope refusal is B-02; no named error may leak records.

### FFD-008 — Disable sequence and inactive configuration selection

- Sources: S-BOUND, S-T15, S-ID; OWN-03; Q-RES-01, Q-UX-04.
- Layers: L2/L3/L4; N1/N2.
- Fixture/actions: `BASE`; try disabling F-A at revision 7 while T-010 is active;
  then disable T-010 at revision 11 using an unchecked ACTIVE control whose
  submitted scalar is explicitly false; then disable F-A at revision 7. Browse and
  select F-A/T-010 and already inactive F-B/T-020.
- Expected: first request returns `food.floor.active_tables`, null ID/revision,
  `NO_EFFECT`. Subsequent saves are T-010 revision 12 and F-A revision 8; final
  counts stay 2/3 and committed versions increase from 28 to 30. Both disabled
  parent/child remain browsable/selectable as configuration. No free/occupied,
  fulfillable, bill or ownership grant appears. Re-enabling T-010 while F-A is
  disabled returns `food.table.floor_required` with `NO_EFFECT`.

### FFD-009 — Labels and selection do not grant a bill

- Sources: S-BOUND, S-T15, S-ID/S-READ; OWN-01/03; Q-SEC-06, Q-UX-07 partial.
- Layers: L2/L3/L4; N1/N2.
- Fixture/actions: `BASE` with private sentinel bills and a table label matching
  their free-text reference. Reader selects T-010 using its ID/revision. Repeat
  with the `duplicateLabelTable` fixture having the same visible names.
  Exercise ordinary other-owner list/direct-ID access separately.
- Expected: selection opens only the selected table/current floor; IDs do not
  collapse by label. Neither selection nor known table ID changes bill access:
  unrelated owner's order remains denied and absent from directory responses.
  Original free-text references, both bill IDs/owners and all sentinel amounts
  are unchanged. `NO_EFFECT` for reads/selection; creating the second table has
  only its one configuration effect. Existing order-access harness is B-06.

### FFD-010 — Exact per-definition compare-and-set

- Sources: S-BOUND, S-ID, S-CMD; Q-RES-01; quality §5 stale-state expansion.
- Layers: L2/L3; N1/N2/N4.
- Fixture/actions: `BASE`; replace F-A revision 7 once. Try a different replacement
  with revision 7 again. Independently try updating an existing definition without
  expected revision, and creating an absent definition with a supplied revision.
- Expected: first save returns F-A revision 8; stale replacement returns
  `food.floor.stale`, null ID/revision, no field overwrite. Missing/update and
  unexpected/create revisions refuse with no effects (exact mapping B-02).
  F-B and all table revisions remain 3,11,2,5; a branch-global revision cannot
  substitute for the selected definition's exact storage revision.

### FFD-011 — Original retry survives later edits and restart

- Sources: S-BOUND, S-CMD, S-HISTORY; REL-04; Q-RES-02, Q-DB-03/04.
- Layers: L2/L3/L5; N4/N5; same-device and actual admitted RPC.
- Fixture/actions: `BASE`; A replaces F-A 7→8, lose its reply after durable
  commit; recover/retry A with original ID/input. B then replaces F-A 8→9.
  Restart Master/client, authenticate afresh and recover/retry A again.
- Expected: all A recoveries return original `food.floor.saved`, F-A, revision 8,
  not current revision 9. Exactly two successful transitions exist, 30 total
  logical committed versions; directory now reports 9. A's input/actor/result
  and outbox identity are unchanged, no third effect. New editor text cannot
  replace the saved canonical A input. Recovery/wire format is B-01/B-03/B-06.

### FFD-012 — Reused operation ID never replaces input or actor

- Sources: S-BOUND, S-CMD, S-HISTORY; OWN-02, REL-04; Q-RES-02, Q-SEC-04/09.
- Layers: L2/L3/L5; N4/N5.
- Fixture/actions: commit F-A replacement A 7→8. Reuse A ID with changed name,
  active flag, expected revision, target, command kind or another actor; repeat
  after restart/account switch. Then authorized original recovery requests A.
- Expected: changed input/actor refuses (B-02) without replacing canonical input,
  recorded result/producer, current fields or audit attribution; no extra
  successful version/outbox. Original authorized recovery still returns A/F-A/8.
  Another actor does not acquire A result/private data merely by knowing its ID.

### FFD-013 — Concurrent replacements and independent targets

- Sources: S-BOUND, S-ID, S-CMD; Q-RES-01/02, Q-DB-03.
- Layers: L2/L3/L5; N4; barrier-coordinated admitted clients.
- Fixture/actions: two different inputs replace F-A using revision 7 together.
  Separate reset: concurrently replace F-A revision 7 and F-B revision 3.
- Expected: same-target race has one save at revision 8 and one
  `food.floor.stale` refusal. Winner fields are one complete input, never mixed;
  successful versions=29. Independent-target race saves both at revisions 8/4,
  successful versions=30. No branch-global CAS creates an unnecessary conflict.
  Save schedules, both original IDs/results/actors and all no-effect deltas.

### FFD-014 — Creation/capacity race

- Sources: S-BOUND, S-ID, S-CMD; Q-RES-01, Q-DB-03.
- Layers: L2/L3/L5; N4.
- Fixture/actions: `LAST_FLOOR` contains 15 disabled floors; concurrently create
  two distinct valid floor IDs without expected revision. Separate reset: two
  operations concurrently create one new ID with different complete names.
- Expected: last-slot race has exactly one saved revision-1 floor, one
  `food.floor.capacity`, retained count 16 and one added success/outbox. Same-ID
  race has exactly one retained ID/revision 1/whole winning definition and one
  refusal; exact duplicate-creation code is B-02. No ghost capacity reservation,
  overwritten first result or hybrid definition.

### FFD-015 — Parent disable and child activation serialize

- Sources: S-BOUND, S-ID, S-CMD; Q-RES-01, Q-DB-03.
- Layers: L2/L3/L5; N4.
- Fixture/actions: BASE after T-010 is durably disabled (revision 12), F-A still
  active revision 7. Race T-010 enable at 12 against F-A disable at 7.
- Expected: either child enable saves at 13 and floor disable refuses
  `food.floor.active_tables`, or floor disable saves at 8 and child enable
  refuses `food.table.floor_required`. Exactly one race command succeeds; never
  an active table with disabled parent, and no second success/outbox. Snapshot
  counts remain two floors/three tables; all sentinels unchanged.

### FFD-016 — Table parent is fixed

- Sources: S-BOUND, S-T15, S-ID; OWN-03; Q-RES-01.
- Layers: L2/L3/L4; N1/N2.
- Fixture/actions: `BASE`; first enable F-B 3→4 so both parent choices are valid.
  Try replacing T-010 revision 11 with floorId=F-B and all other fields valid.
- Expected: `food.table.floor_changed`, null ID/revision; table remains T-010,
  F-A, revision 11 with unchanged literal fields/history. No table/order move,
  ownership transfer or stock/payment replay occurs. Editor keeps captured
  FLOOR_ID for an existing table; absence of a relocation action is explicit.

### FFD-017 — Separate explicit current permissions

- Sources: S-BOUND, S-PERM, S-READ; OWN-01, CFG-03/04; Q-SEC-01/06.
- Layers: L2/L3/L4; N1/N2/local N7.
- Fixture/actions: `permissionMatrix`; invoke real floor/table configuration,
  floor/table lists and direct detail for each identity. Tamper client permission
  hints/role labels and guessed branch/target IDs.
- Expected: only target-authorized current FLOOR_CONFIGURE/ADMINISTER permits
  configuration; only current branch FLOOR_READ/PERFORM permits protected reads.
  Config-only does not gain ordinary directory reads; read-only does not configure.
  Existing catalog/kitchen/order/account administration grants, paired-only
  device, service identity or central admin session never supply missing human
  grants. Explicit deny, expired/revoked session, disabled employee, unadmitted/
  retired device and wrong branch refuse without data disclosure or business
  effects. Exact authority refusal/result-recovery projection remains B-02/B-06.

### FFD-018 — Current revocation wins independently of stale client

- Sources: S-BOUND, S-PERM/S-CMD/S-READ; CFG-05 partial; Q-SEC-06, Q-RES-01.
- Layers: L2/L3/L5; N4/local N7.
- Fixture/actions: cached granted client misses all revocation hints. Activate
  local removal/deny of read and configuration grants, or revoke its session.
  Repeat reads/direct config. Race revocation against a valid F-A 7→8 command
  with barriers determining each ordering.
- Expected: after activation no fresh unauthorized page/config effect; hints
  grant nothing. Revocation-first yields zero effects/F-A=7. Commit-first yields
  one durable saved F-A=8 with original actor/history, which revocation does not
  undo; subsequent fresh work refuses. Result recovery needs the explicit scoped
  authorized route, not an invented full grant. No central activation is run.

### FFD-019 — Late reads, logout and private-state retirement

- Sources: S-BOUND, S-READ, S-UX; OWN-02, UX-06 partial; Q-SEC-04/06,
  Q-NAV-03/06/07, Q-DI-02.
- Layers: L1 controller support plus L3/L4; N3/N4/local N7.
- Fixture/actions: hold granted reader A's page/detail reply; switch query, log
  out/switch to denied B or activate A revocation, then release reply. Repeat
  failed read after an earlier successful page; process-restored route is tested
  before and after reauthentication.
- Expected: late/query-mismatched/retired-session data does not resurrect private
  rows, selection, edit grants or protected frame. Denied B gets no A page/editor/
  pending input; retained unresolved A command stays attributed and protected.
  A failed read cannot manufacture a previous page as current. Master lifetime
  continues independently of human logout. Zero read/selection mutation effects.

### FFD-020 — Table and parent share one read cut

- Sources: S-BOUND, S-READ, S-ID; Q-DB-03, Q-RES-01.
- Layers: L2/L3/L5; N4.
- Fixture/actions: BASE; repeatedly query T-010 detail and F-A tables while one
  writer disables T-010 11→12, then after that commit disables F-A 7→8.
- Expected: each protected response is exactly one valid cut: T-010 active/11
  with F-A active/7; T-010 disabled/12 with F-A active/7; or T-010 disabled/12
  with F-A disabled/8. Active child/disabled floor is forbidden. Other table
  T-030 remains disabled/revision 5. Rows/query echo belong to the same response;
  later pages may have later cuts. Final successes=30, counts=2/3, no sentinels
  change. Record independently observed cut/boundary, not separate cached reads.

### FFD-021 — Durable retained producer and prior source

- Sources: S-BOUND, S-HISTORY, S-CMD; REL-04; Q-DB-02/03, Q-RES-02/09.
- Layers: L2/L3/L5; N5/local N7; B-03/B-06 required.
- Fixture/actions: produce BASE through its 28 real accepted seed commands.
  Replace F-A 7→8; rename/disable the original actor through an authorized local
  fixture; restart and inspect actual retained versions/results through their
  supported historical projection. Test malformed/missing/forged producer or
  prior-source material only through the supported validation/recovery boundary.
- Expected: all 29 logical accepted versions retain actual original operation,
  actor and prior-source chain; F-A's current version is 8 and prior version 7
  remains literal. Actor changes do not relabel old evidence. Missing/forged
  provenance is refused/unqualified, never accepted by a default or supplied
  in-memory record. Exact historical bytes/schema/proof oracle remains UNBOUND;
  a codec/controller result cannot be reported as this case passing.

### FFD-022 — Production transaction failures and process restart

- Sources: S-BOUND, S-CMD, S-HISTORY; REL-04/10; Q-DB-03/04/06, Q-RES-02.
- Layers: L2/L3/L5; N4/N5; all production SQLite drivers; B-03/B-06.
- Fixture/actions: BASE F-A 7→8; fault at each meaningful definition/version,
  result, audit/outbox persistence boundary, durable commit and response boundary.
  Include disk full/read-only/I/O failure and fresh process/connection restart.
- Expected: before durable commit, no saved result or partial business changes;
  final state is BASE or original-ID recovery commits exactly one F-A=8. After
  durable commit/before reply, original result F-A=8 and all corresponding
  evidence recover atomically; exactly one success/outbox survives. Neither
  unknown transport nor storage failure invents success or a new operation ID.
  Physical power/OS shutdown evidence is separate from process-kill evidence.

### FFD-023 — Offline Master and partitioned client

- Sources: S-BOUND, S-OWNER, S-CMD; REL-01/03/07; Q-SEC-02, Q-RES-04.
- Layers: L2/L3/L4/L5; N1/N2/N3/N4/N5.
- Fixture/actions: already provisioned BASE branch starts with WAN/central and
  standby absent. Configure/read through protected same-device path and actual
  admitted LAN RPC. Partition one client during a save; another remains healthy.
  Reconnect/restart the first and recover its original pending ID.
- Expected: healthy Master can save/read without cloud/standby acknowledgement.
  Partitioned client preserves editor/pending identity, reports waiting/unknown
  truthfully, creates no authoritative cache configuration or replacement writer.
  Reconnection rechecks current authority and resolves original outcome once.
  Platform availability follows actual OS lifecycle, not simulated continuity.

### FFD-024 — Supported backup/restore and history compatibility

- Sources: S-BOUND, S-HISTORY, S-OWNER; Q-DB-01/02/08/09/10, Q-RES-08/09/10.
- Layers: L2/L3/L5; N5; B-03/B-06 required.
- Fixture/actions: take actual supported consistent local backup of BASE plus
  lost-reply F-A update 7→8 and pending outbox; restore through supported local
  recovery/compatible schema path. Separately offer corrupt/truncated/wrong-key/
  cross-branch/training-live input and unsupported format/downgrade.
- Expected: verified covered backup restores two floors/three tables, 29 logical
  successful versions, exact revisions 8,3,11,2,5, original result/actors/history
  and pending outbox identities. Retry adds zero effects. Invalid input preserves
  old usable state and does not reset it; no bearer token/key resurrection. Any
  measured missing tail is explicit, never a zero-loss claim. No central stack,
  new recovery feature or synthetic old-history pass is implied by this case.

### FFD-025 — Bounded stable ID-keyset pages

- Sources: S-BOUND, S-ID, S-READ; Q-DB-07, Q-SEC-07.
- Layers: L0/L1 supporting plus L2/L3/L4; N1/N2/N4.
- Fixture/actions: CAPACITY floors query null/20; F-01 tables queries after=null,
  T-020, T-040, each limit 20. F-02 tables queries after=null,T-065,T-085.
- Expected: floor page has exactly 16 ID-ordered rows, irrespective of descending
  layoutOrder. F-01 pages contain exactly T-001…020, T-021…040, T-041…045
  (20,20,5). F-02 contains T-046…065, T-066…085, T-086…100 (20,20,15).
  No page exceeds 20; no overlap/omission for this unchanged fixture; every table
  page has only that floor's current rows and exact current parent. Query echo
  preserves requested after/limit. F-01 cursors are T-020,T-040,null; F-02 cursors
  are T-065,T-085,null; floor page cursor is null. Nonnull cursor is the last
  returned definition ID only when another page exists. Limits 1 and 20 are
  valid; F-01 after=null/limit=1 returns only T-001, cursor T-001 and current
  F-01. Independently request 0,21,-1 and require refusal with `NO_EFFECT`
  (exact refusal B-02). Global layout sorting or cross-page snapshot consistency
  is not asserted.

### FFD-026 — Supporting public codec/form contract

- Sources: S-BOUND, S-ID, S-READ; Q-NAV-01, Q-SEC-07.
- Layers: L0/L1 support only; B-01/B-02 for byte/refusal assertions.
- Fixture/actions: construct assigned Floor/Table requests and Floors/Tables/
  Table queries; round-trip via assigned command/read codecs and decode saved/
  listed rejection DTOs. Use BASE, Unicode vectors and LARGE_REVISION. Exercise
  public form1 actions/fields with captured IDs/revisions plus invalid form input.
- Expected: permitted IDs, names, active/order/parent, expected revisions, query
  echo and returned storage revisions survive exactly; integer 9007199254740993
  is never rounded to 9007199254740992. Saved result retains original target and
  exact revision; each six listed configuration refusal has null ID/revision.
  Form unknown fields/lines/other versions refuse without a command effect.
  No exact canonical byte sequence/native schema is invented; these assertions
  cannot satisfy FFD-021/022 or actual RPC qualification.

### FFD-027 — Permission compatibility preserves old denial

- Sources: S-BOUND, S-PERM/S-HISTORY; CFG-03/04; Q-SEC-06/07/09.
- Layers: L0/L1 support plus L2/L3; local N7; B-04/B-06 required.
- Fixture/actions: supplied public old-policy/action-tag fixtures; load unchanged
  old policies, explicitly named new-grant installation policy and unknown-tag
  input; exercise protected commands/reads. Round-trip retained policy fixtures.
- Expected: all existing identities/ordinals/bytes and grants preserve meaning;
  new identities append. Absence/unknown tag remains refused, no accepting
  migration/default; only explicit named current new grants permit their scope.
  Unknown tag never aliases an existing grant. Exact old bytes/ordinals remain
  UNBOUND until independently supplied; no fabricated compatibility pass.

### FFD-028 — Real installed configuration journey and editor identity

- Sources: S-BOUND, S-T15/S-FOOD/S-UX; UX-05/06 partial; Q-UX-01/02/03/07
  partial, Q-NAV-03/04/05/07, Q-DI-02.
- Layers: L1 controller support plus L2/L3/L4; N1/N2/N3/N4/N5/local N7.
- Fixture/actions: EMPTY with explicitly granted local configurator/reader;
  installed shared FOOD navigation opens new floor/table editors explicitly,
  saves bilingual definitions, lists/selects and edits them. Repeat rapid taps,
  recomposition, resize/language change, Back/forward leave, lost reply, logout,
  restart and revocation with the bound public selectors/actions.
- Expected: one new ID per explicit new-editor opening; zero on reads,
  recomposition or ordinary existing-editor reentry. Existing editor captures
  exact target/current storage revision/fixed table floor. One save per original
  operation despite duplicate input; busy/dirty/unknown guards preserve pending
  identity/input, and edited replacement text does not rewrite original journal.
  Unchecking ACTIVE sends false and persists disabled state, rather than an
  omitted/retained true value; disabled selection remains configuration only.
  Installed data is read from real Master storage/RPC, not example rows. Arabic/
  English notice states configuration-only scope; language/layout change does
  not swap IDs/revisions or overwrite literal names. No unavailable occupancy,
  moves/guests/seats/split/merge action is simulated. Original order reference
  editing remains a separate unchanged workflow; bill access remains private.
  Physical input/accessibility/owner evidence and missing B-06 bindings remain
  explicit gaps, not inferred from controller tests.

### FFD-029 — Detached snapshots, Refresh and operation-result identity

- Sources: S-BOUND, S-READ, S-CMD/S-UX; REL-04, UX-06 partial;
  Q-NAV-03/07, Q-RES-02.
- Layers: L1 controller support plus L2/L3/L4; N4; B-01/B-06 for envelope/
  automation bindings.
- Fixture/actions: CAPACITY; capture F-01 page after T-020, then replace F-01
  and T-021 at revision 1 with the fixture's new literal names. Query that page
  afresh; invoke directory Refresh from its second page. Separately deliver a
  saved-looking result associated with operation B while A remains pending.
- Expected: the previously returned page retains its exact old cut: F-01=1,
  T-021=1 and original literal fields, independent of later changes. A new page
  has F-01=2/T-021=2; no mutable alias silently rewrites the old snapshot.
  Refresh selects the first page by after=null, keeping F-01 selected, with
  T-001…020 and current floor revision 2; no new definition/command is created
  by Refresh. A result for B cannot resolve or relabel A despite matching target
  or plausible DTO contents; A's original ID/input stays pending for authorized
  original-result lookup, no replacement ID or success claim. Exact envelope/
  recovery mismatch refusal is UNBOUND, not inferred from result DTO names.
