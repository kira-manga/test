# Original native FOOD directory cases

Version `native-food-floor-directory.1.0-draft`. NFFD-001–005: `NOT_RUN`, not
frozen. Sources and unresolved N-B01–07 bindings are in [README.md](README.md).
All inputs and exact query/result rows are in [fixtures.json](fixtures.json).
These are supplemental native assertions, not whole FFD acceptance cases.

## Shared observations

Use actual original native setup, native allocation, authorized original account/
enrollment grants, local authentication and the protected same-device Master
adapter. Scope and original employee/device are captured observations as defined
in README, not imported semantic identities. Every case uses synthetic data;
central and standby are absent (N1/N2). Baseline is Android production persistence
and L2/L3 same-device behavior. Report any actual target limitation explicitly.

`DIRECTORY_UNCHANGED` requires equality of every current floor/table ID,
definition field, parent relation and storage revision against the preceding
protected read cut; retained IDs and logical successful transition counts do
not increase. Reads allocate/submit no configuration operation. Rejections may
retain their normal durable rejected result but create no successful definition
version or configuration effect. Existing successful operation/input/actor/result
associations are unchanged. Actual history/audit/outbox and whole business
sentinel observation remain required `UNBOUND` N-B03/N-B05, not inferred passes.

Each successful replacement has exact `food.floor.saved`, original target ID and
expected revision +1. Only that definition advances. Its logical successful
version/result, original actor/input/operation association and audit/outbox are
retained once; physical representation/proof remains N-B03. Obtain committed
state through an actual fresh protected production read, not a form/controller
echo. No enabled/disabled label establishes occupancy or fulfillment permission.

### NFFD-001 — Original allocation and 28 real BASE producers

- Sources: S-NATIVE, S-DIR, S-ID, S-TASKS, S-OWNER; OWN-01, REL-01, UX-04
  partial; Q-DB-02/03, Q-SEC-04/06 partial.
- Layer/variant: L2/L3 protected same-device; Android native, N1/N2. Original
  enrollment/setup and native runtime observation are required N-B01.
- Actions: complete original synthetic setup and capture scope/actors/current
  policy/authentication. In a branch with no directory definitions, protected
  `Floors(null,20)` returns `configured=false`, zero floors/tables, no selected
  floor and terminal cursor. Execute all 28 `base.seedCommands` in exact order
  with their original IDs and observed original configurator. For each command,
  verify its exact result and immediately read back its selected definition.
- Exact expected: every producer returns `food.floor.saved`, its exact original
  target ID and listed revision. Creation has expectedRevision=null/revision 1;
  replacements require the immediately preceding definition revision. The
  sequence is F-A 1…7, F-B 1…3, T-010 1…11, T-020 1…2, T-030 1…5. All interim
  names, final literals, fixed parents, layout and active values are exact.
  Current retained counts are two floors/three tables; revisions are
  `F-A=7, F-B=3, T-010=11, T-020=2, T-030=5`. Logical successful transitions/
  original results total `28`; configured is true after the first creation.
  Retain the original producer/prior-source relations, never fabricated history.
  There are no substituted scope/actor IDs or successful setup repairs by
  injection. A failed/unavailable producer or required observation blocks BASE.
  These observed producer/readback assertions do not execute N-B03 history proof.

### NFFD-002 — Exact protected directory pages and selected detail

- Sources: S-NATIVE, S-DIR, S-ID, S-RESULT; OWN-01/03 and REL-01 partial;
  Q-SEC-06, Q-DB-07 partial.
- Layer/variant: L2/L3; Android native protected reads, N1/N2. Start with genuine
  BASE and current explicit FLOOR_READ/PERFORM authority.
- Actions: execute the exact queries in `reads` and compare all rows/fields/
  revisions, parent, echo and cursor to their expected semantic response.
- Exact expected: floor list is F-A(7),F-B(3); F-A table list is T-010(11),
  T-030(5), with F-A(7); F-B list is T-020(2), with F-B(3). Limit-1 pages return
  the listed ID-keyset cursor only while another row exists. Layout values
  `700,100` and `9000,0` do not reverse ID-keyset order. Direct T-010/T-020 detail
  contains exactly that table and its exact current parent from the same response
  cut, including disabled F-B/T-020. Unknown IDs have no invented selected
  definition. All responses echo the exact query, configured=true, terminal
  cursor=null except the two specified nonterminal limit-1 pages. Floor lists
  have no table/selected-floor projection; table pages/detail have no floor-list
  rows. Names, active state and layout remain literal BASE values. No bill/owner/
  customer/kitchen/payment data is disclosed. Effective native scope and current
  authenticated reader are retained through the protected response association.
  `DIRECTORY_UNCHANGED`; totals remain 2/3 retained IDs and 28 successful
  transitions. This positive read case does not qualify unauthorized/direct-ID
  adversarial or admitted-RPC cases.

### NFFD-003 — Selected floor and table revisions, then stale refusal

- Sources: S-NATIVE, S-DIR, S-ID, S-RESULT; quality §5 stale-state expansion,
  Q-RES-01 and Q-DB-03 partial. This is sequential CAS, not a race test.
- Layer/variant: L2/L3; Android native, N1/N2; genuine independent BASE, current
  explicit target configuration and branch read grants.
- Actions: capture F-A revision 7 and T-010 revision 11 from protected reads.
  Execute the four exact `cas.commands` in order: F-A replacement; different
  stale F-A input at captured 7; T-010 replacement at its still-current captured
  11 after the floor changes; different stale T-010 input at captured 11. Read
  the exact affected table/current parent and both floor pages after each step.
- Exact expected: results are saved F-A/8, stale/null/null, saved T-010/12,
  stale/null/null. Successful names are `Configured Update` / `تحديث الإعداد`;
  layout/active/parent preserve F-A `700,true` and T-010 `9000,true,F-A`.
  Each stale request uses the different literal `Floor Version A` /
  `صالة النسخة أ`, layout 8, active=true but overwrites nothing. Advancing F-A
  does not invalidate T-010's own current revision 11 or substitute a global
  revision. Final revisions are `8,3,12,2,5`; retained IDs remain 2/3 and logical
  successful transitions are `28+2=30`. F-B/T-020/T-030 remain byte-literal in
  semantic fields and do not advance. Each stale response is exactly
  `food.floor.stale`, id=null, revision=null and `DIRECTORY_UNCHANGED` relative
  to the preceding committed state. No retry or stale request adds a success.

### NFFD-004 — Fixed table parent refuses even when both floors are active

- Sources: S-NATIVE, S-DIR, S-ID, S-TASKS/S-FOOD; OWN-03 and Q-RES-01 partial.
- Layer/variant: L2/L3; Android native, N1/N2; genuine independent BASE and exact
  target/read grants. No installed editor or managed move is exercised.
- Actions: execute `fixedParent.commands`: enable F-B at exact revision 3,
  preserving its original names/layout. Confirm F-A and F-B are active. Submit
  T-010 replacement with its exact revision 11 but floorId=F-B; its other fields
  are the literal default replacement names, layout 9000 and active=true.
- Exact expected: enabling returns saved F-B/4. Relocation returns exactly
  `food.table.floor_changed`, id=null, revision=null. Both requested parent
  floors are real/same-branch/active, so this is the fixed-parent refusal, not
  an unknown/inactive-parent fixture. Table detail still returns T-010/11,
  original `Table 002` / `طاولة ٠٠٢`, floorId=F-A, layout 9000, active=true,
  and parent F-A/7. F-B remains enabled at 4; T-020 stays disabled at 2.
  Final revisions are `7,4,11,2,5`, retained counts 2/3, successful transitions
  `28+1=29`. The refusal has `DIRECTORY_UNCHANGED` after the F-B enable, no
  successful relocation or relabelled original result. Full no-order/ownership/
  stock/payment effects remain required and unobserved N-B05.

### NFFD-005 — Original saved result after actual native close/reopen

- Sources: S-NATIVE, S-DIR, S-ID, S-RESULT; REL-04/07, OWN-02, Q-RES-02,
  Q-DB-04 and Q-SEC-04/09 partial.
- Layer/variant: L2/L3 plus bounded lifecycle/recovery observation; Android native,
  N1/N2 and confirmed ordinary close/reopen. N-B01/N-B02 must be bound. Lost
  reply, process kill, power loss, copied restore and revocation are outside this
  run and remain unexecuted N-B06.
- Actions: from genuine independent BASE, submit exact A then B in
  `recovery.commands`. Confirm A committed F-A 7→8 with its original ID/input/
  actor; confirm B committed 8→9. Native readback now reports 9 with B literals.
  Retain A's original semantic input/operation association separately from B.
  Observe actual native store/runtime close completing; retire the old instance
  and private authenticated state. Reopen that same durable original installation
  through the native lifecycle and observe the new runtime opening it. Complete
  fresh local authentication for the same original employee and admitted device,
  with current explicit grants and unchanged scope. Use authorized original-result
  lookup for A; then retry A with its exact saved input and original operation ID.
  Query the current directory afresh.
- Exact expected: both post-reopen A lookup and identical retry return its original
  `food.floor.saved`, F-A, revision `8`, never current revision 9. Their actual
  operation association is A's ID; original A actor/input/result is retained,
  not replaced by B or by a fresh session/transport ID. Current F-A is revision
  `9`, names `Floor Version B` / `صالة النسخة ب`, layout 9, active=true.
  F-B/T-010/T-020/T-030 remain BASE at `3,11,2,5`, with all literal fields.
  Retained IDs are 2/3 and successful transitions/results remain `28+2=30`;
  lookup/retry creates zero new successful version or configuration effect.
  Allocation, installation, effective scope, original employee and admitted
  device identities are exactly equal before/after reopening. Fresh authentication
  is observed without treating an old bearer/cache as authority. No new branch,
  reset, rekey, re-enrollment, seed replay or replacement operation is permitted
  between close and reopen. Missing actual close/reopen, fresh authentication,
  actor correlation or original-result lookup is blocked, not passed. N-B03 raw
  history/audit/outbox survival and N-B05 business sentinels remain unexecuted.
