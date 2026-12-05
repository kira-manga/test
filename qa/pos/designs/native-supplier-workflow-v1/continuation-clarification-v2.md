# Native supplier workflow — continuation clarification v2

Frozen: **2026-11-05**. Execution: **NOT RUN**. Tested revision: **none**.

This narrowly clarifies two observable-contract questions in
[NSUP-01](cases.md#nsup-01--one-genuine-original-from-setup-to-recovered-supplier).
The original [README](README.md), [cases](cases.md) and [fixture v1](fixtures.json)
remain unchanged. Use the explicit specification identity **native-supplier-
workflow-v1 + continuation-clarification-v2** for a run adopting this clarification.
Do not relabel an earlier execution or erase its original schedule/result.

No fixture values, expected business results or other failure-case oracles change;
no `fixtures-v2.json` is needed. This is not an implementation finding, execution
result, new ACK protocol, or permission to bypass an unavailable production path.

## C2-ACK — Earlier explicit acknowledgement is permitted, not automatic

**Conclusion:** the public supplier contract does **not** require `K_CREATE`,
`K_UPDATE` and `K_STALE` to remain simultaneously displayed or unacknowledged until
NSUP-01 step 11. A genuinely received, authorized and **actually displayed**
original result may be explicitly acknowledged before the next intended command.
Observed bytes alone, a decoder result, a stored receipt or output commitment is
not a substitute for the required displayed-original action.

### Requirement and narrow rationale

[Supplier workflow v1](../../contracts/local-supplier-rpc-workflow-v1.md):

- **Scope and availability** permits observing the original committed/refused
  result, recovering the same operation and acknowledging its displayed result.
- **Data and persistence**, final paragraph, requires:
  “Acknowledgement clears only the appropriate displayed original; uncertainty
  remains discoverable.” It also prohibits weakening initial-dispatch/continuation
  rules and distinguishes original lookup from stale queued-response replay.
- **Data and persistence**, preceding paragraph, requires the Master to commit
  original result/effects/audit/outbox before success and preserve immutable
  operation identity, semantic digest, original actor, optimistic revision and
  durable deduplication.
- **Identity and current authority** applies current employee/session/device/
  activated-policy/resource checks to execution, recovery, controls and private
  disclosure. ACK is not a new authority grant.

[Original domain/contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
**§5.2 steps 2–5** requires the matching original result without repeated effects
and durable commit before completion; **§5.3** requires authorized original
recovery and retention of uncertainty. Neither source requires a multi-result
display, a number of pending UI slots or delaying explicit ACK until several new
commands have executed. Treating v1's placement of step 11 as such a requirement
would add an unsupported presentation/continuation constraint.

### Admissible continuation of the frozen main case

Keep the create → current read → valid update → stale-original refusal → original
lookup/duplicate → close/reopen business sequence and its exact outcomes. The
following **explicit extra actions** are allowed; no implicit actions are added:

1. After steps 5–6 have genuinely observed/displayed `RESULT_CREATE`, acknowledge
   that original before preparing `K_UPDATE` if using this continuation. The
   size-1 page/detail observation still occurs. Capture the genuinely current
   `R1` immediately before preparing the valid update, **after** any preceding
   acknowledgement/read actions; do not assume those actions leave all storage
   revision spaces numerically unchanged.
2. After step 7 has genuinely observed/displayed `RESULT_UPDATE`, acknowledge
   that original before preparing `K_STALE`. Its input still uses the **saved
   original R1**, not a refreshed revision. Its names/active flag and optimistic
   refusal remain exactly those frozen in v1.
3. After step 8 has genuinely observed/displayed the refused original, it may be
   explicitly acknowledged before selecting another original for lookup. Do not
   treat storage/delivery uncertainty as this conclusive refusal.
4. Steps 9–10 still inspect **all three** exact originals after the update/refusal.
   Process them one at a time if needed. Between genuinely displayed original
   results, explicit acknowledgement is allowed. Later lookup/duplicate must
   still produce the same original IDs, actor, digest, expected revision and
   committed/refused result, not the current supplier projection or new work.
   In particular, the create original remains its original result despite the
   current supplier now having the update's names/active flag.
5. Retain step 11's positive and repeated supplier ACK check. Select/display the
   authorized `RESULT_UPDATE` through the supported original-result path when
   needed, then explicitly acknowledge that displayed original. An earlier ACK
   is not permission to fabricate a new display or replay an old session's queued
   response. Repeated ACK adds zero business effects and cannot clear another
   original/uncertainty.

Record which explicit acknowledgements occurred. This is not a requirement that
ACK always makes the next command eligible: all existing genuine workflow,
durable-intent and current-authority preconditions still determine eligibility.

### Limits that are not relaxed

- No automatic ACK on successful return, next-command preparation, a background
  task, logout or restart. Invoke the actual explicit displayed-original action;
  do not clear records or manufacture an acknowledgement receipt in the harness.
- No acknowledgement of an unknown/not-yet-displayed result to free a pending
  slot. Missing delivery/storage remains uncertainty, not absence or rejection.
  Unresolved work retains its genuine owner and stays discoverable. NSUP-04's
  lost-delivery/restart and wrong-original ACK assertions remain unchanged.
- Each new intended command still receives its own genuine application-generated
  operation ID, with exact actor/device/branch intent durably prepared **before**
  first dispatch. ACK does not attest pristine history or authoritative absence.
- Lookups and duplicates use their actual permitted original-operation routes
  with current resource grants and original ownership. Do **not** restage an
  acknowledged command as fresh initial work, delete history, rewrite its actor,
  supply an invented absence proof, or change continuation rules. A missing
  genuine route is an unverified integration gap, not permission for a mock or
  different oracle. No caller-selected ACK envelope or scheduler state is added.
- ACK clears the appropriate display only; the original Master result, supplier
  effects, audit/journal/outbox and identity/deduplication guarantees persist.
  Exactly one creation, one update and the one original optimistic refusal remain.
- This clarification concerns **supplier displayed-result ACK**, not native
  setup-result delivery ACK or business go-live. The setup ACK public surface
  remains unspecified under README §2.

## C2-READ — A genuine named protected read satisfies the P page boundary

**Conclusion:** for **P, L2/L3**, the size-1 page observations may be made through
an actual named, versioned protected production supplier-read action in the same
exact genuine current session, alongside the application mutation actions. The
public contract does not require a particular application query wrapper, screen,
method name or page-size selector. The mutations still exercise the application
workflow and its genuine durable intent/command/result/ACK boundaries.

### Requirement and narrow rationale

[Protected reads v1.1](../../contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md), the
bullets beginning **“An authenticated branch-local UI or client”**, **“Every
response”**, **“Read projections”**, **“Read inputs”** and **“Data may be disclosed”**,
requires a service-registered named/versioned bounded query, current permitted
session/device/policy, truthful coherent branch cuts/continuation, separate read
identity and successful fully authorized production disclosure. It does not
designate an application wrapper as the sole L3 entry point.

The supplier contract's **Data and persistence** fixes the 1–50 page bound,
explicit continuation and observed branch revision; **Identity and current
authority** separately requires purchasing-read permission. The
[original domain/contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
**§6** requires explicit scoped read projections rather than generic queries.
The [original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md)
**§2 final paragraph** requires independent read/ledger observations; **§3 L2/L3**
requires real persistence and protected same-device/service integration;
**§4.3 final paragraph** expressly requires the protected local adapter for
one-device tests. **§3 L4** separately describes installed application E2E.
These support the named protected read alongside application mutations without
turning that mixed-boundary integration observation into installed-UI evidence.

### Mandatory conditions and unchanged page results

1. Use the genuine retained native/application owner and the exact already-issued,
   currently verified employee/session/device/branch context (`SESSION_1`, or
   fresh `SESSION_2` for the post-reopen part). Same names/IDs supplied by a test,
   a fabricated verified principal or a different privileged session do not
   establish this. No cohost/service/admin credential borrowing.
2. Invoke the **actual protected production supplier-read entry point** with
   registered query/version and size **1**. Master checks and production storage
   must run, including fresh purchasing-read/resource checks before disclosure.
   Matching the application session does not replace fresh authorization.
3. No direct DAO/SQL read, in-memory collection, controlled-port callback, cached
   view or test-only service substitutes for the protected page observation.
   Fresh durable inspection may supplement it for persistence evidence, as in
   v1, but is not itself a successful named protected query.
4. NSUP-01 step 4 still returns exactly **0 entries**, explicit completion and
   real `B0`; step 6 still returns exactly **S1**, explicit completion, a genuine
   branch cut and exact create names/active=true in detail. Independent current
   detail after update still shows the exact update names/active=false. NSUP-08
   retains size 1, exact unique-ID/page counts, invalid 0/51 bounds and its full
   truthful-revision/refusal oracles. Queries add zero supplier/business effects.
5. Record the actual entry point and layer for each observation. P read evidence
   cannot qualify **R**: an R page must traverse the real admitted additional
   Client/RPC boundary, its exact physical/session owner and current Master
   checks. A same-device read of the same database is not that RPC evidence.
   Nor can this observation replace **D/L4/L6** installed page/UI/device/owner
   checks. A missing application UI or RPC integration is not excused by P.

## Unchanged scope, counts and execution status

The original scenario/gate mappings remain bounded: OWN-01/02, CFG-05/06/07,
REL-03/04/07/10 and UX-06 contribute current scope, disclosure, explicit ACK and
original-recovery obligations; Q-DB-02/03/04, Q-SEC-04/06/09 and Q-RES-02/09/10
remain subject to their original and v1 limits. This clarification passes none
of those scenarios/gates and does not replace their other required variants.

All fixed names/flags, authoritative single-assignment native/domain identities,
pre-dispatch durable intent, current independent grants, actual confirmed close,
same-original reopen without automatic login, fresh recovery, duplicate identity
and rejection no-effect assertions remain unchanged. Final core counts remain
**1 supplier; 1 create; 1 update; 3 resolved originals (2 committed, 1 optimistic
refusal); 0 additional effects from reads/ACK/duplicate/lookup/reopen; zero
unrelated stock, money or other business effects**.

No frozen v1 file or outcome is edited or weakened to fit an implementation.
The only unsupported readings removed are mandatory simultaneous unacknowledged
display and a prescribed application query wrapper for the P protected-read test.
All v1 cases and this clarification remain **NOT RUN**. Central implementation
and verification remain held; data remains synthetic; P/R/D and owner acceptance
remain separate. Concrete unsupported entry-point/ACK details stay unknown,
never filled in with invented envelopes, statuses, authority or successful tests.
