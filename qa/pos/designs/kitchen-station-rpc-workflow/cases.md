# Kitchen station RPC cases — specification v1

Every outcome is `NOT_RUN`. References are defined in README.md. Reset synthetic
state between named variants; use saved deterministic barriers, never sleeps as
the race oracle. Production assertions inspect protected independent reads and
fresh durable-storage connections as well as the RPC result.

## Common fixtures and exact oracles

Use the referenced KBA `F-AUTH`, `F-SELECTORS`, `F-BOARD-Q`, `F-BOARD-R`,
`F-MULTI`, `F-LEDGER`, original IDs and immutable payload expectations unchanged.
`F-RPC-AUDIENCE` supplies the supplementary native Master/additional-Client roles.
Both legacy FOOD Station START/READY and streamed normalized
Preparation(Station START/READY) keep their existing exact formats, keys and
original lifetimes. Do not convert saved originals into a newer command form.

**UNCHANGED** means zero new transition from the tested rejected/read/recovery
operation; no new task, independent preparation ticket, ingredient issue,
reservation/reversal/waste or payment/cash effect; no replaced original identity,
body or durable result. After the legitimate fixture Send, bread remains
`10 - 2 × 1 = 8`, meat `1500 - 2 × 150 = 1200 g`, reservations and money/cash
remain zero. Original Send, four station tasks and per-portion issue identities
stay identical; P2 and its queued tasks remain untouched. Existing legitimate
Start/Ready transitions and safe rejection/audit records are not erased.

**PRIVATE-REFUSAL** means no task/body/result or owner/customer/price/cost/report
canary is released to the unauthorized/retired audience, no accepting fallback
and UNCHANGED. Preserve uncertainty and any already committed original; a
refused result delivery does not uncommit it. Use the existing safe documented
failure form, not an invented error code. Malformed retained lineage must be an
explicit integrity failure, never successful empty data or ordinary absence.

**ORIGINAL** is the exact retained original actor, device, branch scope,
operation ID, selected profile/key/body and target/expected versions saved before
dispatch. Transient request/connection identity cannot retag that original.
Lookup of an original is not a fresh Start/Ready preparation attempt.

## KRPC-001 — Fixed routes, allowed read surface and command-body exclusions

- Layers/variants: L0 bounded carrier/route bundle; L3 direct admitted-RPC bundle,
  N2. Use F-RPC-SURFACE; valid station reads use the current authorized fixture.
- Actions: invoke trusted KITCHEN read/execute/lookup paths. Observe exact
  `pos.kitchen.read/1`, `pos.kitchen.execute/1`, `pos.kitchen.lookup/1` selection
  and NeverReinvoke. Exercise each frozen R/E negative class as a direct request,
  with otherwise valid original public v1 content. Attempt request-controlled
  profile/procedure widening, wrong procedure version and the public carrier
  bound plus one. Simulate reply uncertainty without explicit resubmission.
- Expected: only existing station-directory, FOOD STATION/TASK and exact
  station-scoped normalized-profile reads can be admitted, subject to their own
  current permissions. ORDER/OWN/HANDOFF, finance/report/cost/inventory reads
  refuse without private output. Execute admits only the two Station actions
  in their existing legacy/normalized formats; other actions on the shared keys
  and other keys refuse with UNCHANGED. Input never selects a wider profile or
  alternate endpoint. Failed/truncated/oversized/wrong-version calls do not
  fall back; uncertainty dispatches zero automatic reinvocations. Valid action
  production effects are separately covered by KRPC-005/008, not assumed here.
- References: RPC-F; DOM §§5.1, 5.4, 6; SC OWN-07, UX-06;
  Q-SEC-01/07/08, Q-RES-02.

## KRPC-002 — Station discovery and task access are separate current grants

- Layer/variants: L3, N2/N7; catalog-only, task-only, admitted-only,
  wrong-station-or-branch. Use F-RPC-PERMISSIONS and genuine current source.
- Actions: catalog-only A lists the station directory, then uses that exposed
  station ID for StationTasks, Task and station-profile reads. Task-only A uses
  the known assigned station ID for those reads, then requests the directory.
  Repeat with admitted device but no employee grants and with an unassigned
  station and other-branch direct selectors. Include stale Client grant data.
- Expected: catalog-only gets only permitted directory metadata and is denied
  task/profile access; knowing IDs adds no grant. Task-only gets the permitted
  exact station projection/profile and is denied separate catalog discovery.
  Admission alone and guessed station/branch fail closed. Master checks current
  employee, session, device, policy and exact station independently of the UI.
  Private canaries are absent from every permitted projection and error.
  All reads/refusals leave business state/originals UNCHANGED.
- Reuse: KBA-011's unchanged current-read/commit/revocation/reconnect obligations;
  this case adds the station-directory and normalized-profile distinction.
- References: RPC-F/RPC-A; AUTH; OP §2; DOM §6; SC OWN-01/07;
  Q-SEC-01/04/06/08/09.

## KRPC-003 — Genuine native Master DISPLAY source and additional-device audience

- Layer/variants: L3, N2; current-positive, configured-or-passive-only,
  historical-or-callback-only, retained-lineage-corruption. Use F-RPC-AUDIENCE
  and F-RPC-SOURCE. Configuration-only signals are not positive prerequisites.
- Actions: A is an actually admitted employee Client on an additional device,
  distinct from the real Master device. Request its permitted station task and
  original result under the exact authentic Host/physical-session association.
  For negative variants remove genuine current ownership while retaining only
  the declared nonauthoritative signals; separately corrupt one retained original
  producer/job/body relationship while leaving a newer valid sibling available.
- Expected: current-positive exposes only A's permitted station data, from the
  actual native Master-owned DISPLAY original producer/job/body lineage; being
  on an additional device does not itself deny access. Configuration, flags,
  connection, passive point storage, historical source and external callback
  alone give PRIVATE-REFUSAL. Malformed/mismatched retained lineage gives explicit
  integrity failure; no adoption of the newer sibling or rewriting/repair of the
  original. A failed binding cannot disable an independently valid Master binding.
- References: RPC-A; KEX Local DISPLAY retained-intent binding and Verification
  limits; AUTH; SC OWN-07, KIT-02; Q-SEC-01/02/08, Q-DB-02, Q-RES-02.

## KRPC-004 — Source or audience withdrawal at read, commit and result delivery

- Layer/variants: six L3 barriers in F-RPC-WITHDRAWAL, N3/N5/N7 as specified. Begin
  with genuine current source and admitted audience, then miss Client notification.
- Actions: hold immediately before protected Task output, before the authoritative
  first commit of a staged unrecorded Start, or after commit but before original
  result delivery. Withdraw the exact native source lifetime in the three source
  variants. Audience variants revoke station read before output, retire the
  admitted device before commit, or end/replace the original physical session
  before result delivery. Release the old request on its still-held connection.
- Expected: every cut revalidates current authority/source/audience and gives
  PRIVATE-REFUSAL. Before-commit gives zero Start transition. After-commit retains
  exactly the one committed Start, ORIGINAL and durable result; no ACK-driven
  removal without the legitimate matching durable acknowledgement, no rollback,
  false NOT_RECORDED or replacement operation. Late private output cannot attach
  to the replacement context. An independently still-valid Master source/audience
  remains governed by its own validity; this refusal neither grants a fallback
  nor poisons it. Preserve the original for any separately permitted recovery.
- Reuse: KBA-007/010/011. This specifies actual native source/physical-audience
  cuts; it does not establish a revocation-disclosure or branch-draining exception.
- References: RPC-A/RPC-O; AUTH; AVAIL; SC OWN-02/07, REL-03/04, UX-06;
  Q-SEC-04/06/08/09, Q-RES-04/09.

## KRPC-005 — Exact fresh profile selection and immutable separate Stage/Submit

- Layers/variants: L1 bounded staging and L3 separately; legacy, normalized,
  advertised-profile-query-failure, N2. Start/Ready are separate reset journeys.
- Actions: execute the unchanged KBA-001/002/004/009 selection/review/confirmation
  steps, then explicitly Stage and Submit through this lane. Observe the existing
  exact station storage-profile query and save ORIGINAL before any dispatch.
  For a failed advertised query, leave otherwise valid legacy/cached profile data
  available. After successful Stage, navigate/switch accounts/restart before
  explicit permitted submission/recovery, using KBA-010's unchanged privacy rules.
- Expected: before Stage, allocation and business dispatch counts are zero.
  Successful Stage retains exactly one ORIGINAL with the selected station/task/
  order/portion/revisions, submit count zero; explicit Submit sends exactly those
  saved bytes/key/operation once using the fixed execute route. Ready never turns
  into Start or another action. Fresh profile selection is exact to the station;
  a failed advertised query produces no successful staged replacement or dispatch,
  no legacy/cached/profile fallback and no business effects. Saved recovery never
  queries a new profile to rewrite/adopt ORIGINAL. Account/navigation/restart cannot
  change actor, device, scope, key, body or operation ID or automatically submit.
- References: RPC-F/RPC-O; BOARD; AUTH; DOM §5.1; SC OWN-02, KIT-02, UX-06;
  Q-SEC-04/09, Q-NAV-03/07, Q-RES-02/09.

## KRPC-006 — Canonical original lookup after the task has progressed

- Layer/variants: L3, N4/N5; legacy-Start, legacy-Ready, normalized-Start,
  normalized-Ready, invalid-canonical-body, wrong-original-or-station,
  missing-disclosure-support. Use F-RPC-ORIGINAL and unchanged KBA task cuts.
- Actions: commit the exact staged Station original, lose its reply, then use
  legitimate distinct fresh Start/Ready originals to progress P1 through its
  remaining required station actions. Restart Master/Client and freshly authenticate
  A with currently permitted exact station/original recovery. Explicitly lookup
  the saved original twice through the fixed lookup route. Independently substitute
  an invalid canonical Station body, a changed target/original association or an
  unassigned station; remove required disclosure support in its negative variant.
- Expected: each positive lookup returns the authentic same committed result,
  original actor/ID/format and its stored returned revisions. A valid old START or
  READY body is validated as the original body; now-progressed task state/versions
  cannot trigger fresh transition preparation, rebase, rewrite or a fresh-operation
  conflict. No new profile query/adoption, transition, task, issue or ticket occurs.
  Different original/body content is refused under the existing payload/integrity
  contract, not returned as another original or silently corrected. Wrong station
  and missing disclosure support give PRIVATE-REFUSAL. Originals and committed
  effects remain unchanged. No historical permission is a current recovery grant.
- Reuse: KBA-012/014's state, stock, identity and original-recovery oracles;
  this case adds canonical lookup of a now-progressed legacy/streamed original.
- References: RPC-O/RPC-A; AUTH; KEX recovery; DOM §§5.1, 5.3–5.4, 7;
  SC KIT-02/14, REL-04/08, UX-06; Q-RES-02/09, Q-SEC-09, Q-DB-03.

## KRPC-007 — Validate terminal result, remember durably, then matching ACK

- Layer/variants: L3, N4/N5; terminal-mismatch, remembrance-failure,
  wrong-or-premature-ACK, matching-durable-ACK-lost-reply. Current genuine source
  and permitted original audience remain valid; use F-RPC-ACK.
- Actions: hold a valid original's terminal result. Substitute the declared
  malformed/mismatched terminal carrier before production receive validation;
  separately fail client durable remembrance before its commit. Attempt the
  application's acknowledgement before durable remembrance. On real direct RPC
  send an ACK for the wrong original/result association. Finally accept the valid
  terminal result, commit its exact durable remembrance, send its matching durable
  ACK, lose the ACK reply, close/reopen and recover the protocol's original status.
- Expected: invalid terminals are not durably remembered or acknowledged and
  do not bless/replace the original. A failed remembrance commit preserves pending
  identity and server retained result; zero ACK is emitted by the application.
  Premature UI acknowledgement emits zero ACK. Wrong matching information cannot
  clear either retained result. Only the valid matching durable ACK clears its
  matching retained result; the separately retained other original is unchanged.
  Repeated/recovered ACK cannot repeat Start/Ready or ingredient/money work.
  Loss/restart preserves the exact remembered/acknowledged state allowed by the
  unchanged original lifetime. The committed business result/effect history remains
  durable; no assertion requires retained private result delivery after valid ACK.
- References: RPC-O; AUTH; DOM §§5.3, 7; SC KIT-02, REL-04/08, UX-06;
  Q-DB-03, Q-RES-02/09, Q-SEC-04/09.

## KRPC-008 — Whole production integration and distinct deferred runtime

- L3 non-device variants: integrated-baseline N2; integrated-race N4;
  integrated-recovery N4/N5. Bind actual production Master Send, durable native
  DISPLAY lineage, two required stations and admitted additional-device RPC.
- Actions: create the genuine unchanged KBA F-LEDGER/F-MULTI prerequisite through
  the Master's existing authorized Send. Execute unchanged KBA-012's two-station
  Start/Ready sequence using the required legitimate task-detail path where no
  board shortcut is offered. Apply KRPC-001–007's routing/source/original checks
  at their named cuts. Use the non-cancellation stale/concurrent KBA-013 variants
  and KBA-014's unchanged same-original/lost-reply/commit-boundary variants in the
  corresponding race/recovery run. Finish permitted original recovery and matching
  durable ACK, then close/reopen Master and Client and freshly read retained state.
- Expected: KBA-012/013/014's exact original expectations apply unchanged. P1
  reaches READY only after both required station tasks; P2 stays queued. Original
  Send/job/issue/payment identities remain unchanged, with one legitimate Send
  issue set and each intended Start/Ready once. Reopen preserves tasks, effects,
  original identities and the genuine result/ACK cut; no second ticket or mutation.
  Direct duplicates, stale reviews and races have their original frozen outcomes.
  No mocked ownership/repository/service or configuration-only admission can qualify
  this row. Missing actual native source or integration is not deferred runtime.
- L4 deferred variant: installed-platform-matrix, English/Arabic, N2/N3; repeat
  the unchanged relevant KBA-015 UI journey with this genuine RPC composition and
  record every Master/Client role, platform/minimum OS/package and actual result.
  L6 deferred variants: physical Android, iPhone and iPad, N3/N5/N7; reuse unchanged
  KBA-016 lifetime/original-recovery expectations plus KRPC-004/006/007's relevant
  cuts. Record named hardware and actual OS; unrun/blocked/failed never become PASS.
- References: RPC-V; OWNER/DEVICE; AUTH; OP §§5–6; DOM §4.4;
  SC KIT-01/02/14, OWN-07, REL-01/04/07/08/10, UX-05/06;
  Q-DB-03/04/06, Q-SEC-02/04/06/09, Q-RES-01/02/09, Q §14.
