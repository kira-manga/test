# Android authenticated STOP/RESUME — supplemental frozen expectations, version 2

Status: **FROZEN BEFORE THE NEW REGRESSION TESTS WERE WRITTEN OR RUN.**
Version: `ALR2-v1`, frozen 9 November 2026. Scope revision: production correction
`979ac34d` reviewed against `69db9f20`; original independent findings remain those at
`dcd3b056`.

This supplement is separately versioned from [EXPECTATIONS.md](EXPECTATIONS.md)
(`ALR-S01`–`ALR-S10`). It adds narrow acceptance checks for the retirement/receipt and
authorization-diagnostic corrections only. It does not edit, replace or weaken the
earlier frozen expectations, does not turn any `NOT_RUN` runtime case into a pass, and
does not make the external conditional APSL v2 packet at `5d8d96c4` a frozen or
accepted whole-case oracle.

## Design inputs

- `docs/pos/original-handoff/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §18: stopping
  branch service requires an authorized local administrator; mobile close, background
  or force-stop is not the explicit in-app stop command; an intentional stop is
  persisted and reopening an intentionally stopped master cannot silently activate it;
  a stopped service is shown as stopped rather than automatically restarted.
- `docs/pos/original-handoff/POS_ACCEPTANCE_SCENARIOS.md` `REL-07`: mobile master
  activation, lock/background, force-stop and reopening must report actual availability
  and reopen only a still-active role.
- `docs/pos/original-handoff/POS_AGENT_TASKS.md` master-runtime task: preserve
  intentional-stop/retired/handover markers during reopening.
- Public `LocalMasterLifecycleService` contract: a lifecycle action is admitted only
  after current employee authentication, current session/device facts and an explicit
  `MASTER_LIFECYCLE`/`ADMINISTER` grant in the protected writer transaction; denial is
  fail-closed and grants no authority.
- Public `LocalMasterLifecycleReceipt`/`LocalMasterLifecycleDenial` and
  `LocalSetupView.lifecycleStopped`: a receipt identifies the exact committed event,
  action, original and request; only explicit current-authority RESUME clears the
  durable stopped posture.

## Frozen expectations

`ALR2-S01` — A public `requestRetirement(intentional = true)` that is not joining an
already-issued retirement must be refused without changing the durable launch
projection: no `STOP` marker, no launch-storage write, no native withdrawal/close, and
no retirement callback. The operational original remains admitted and no lifecycle
authority is inferred from the request shape. If a non-intentional retirement was
already issued, every repeat call—including `intentional = true`—returns that same
cached completion and causes no second retirement callback, launch write, withdrawal or
close.

`ALR2-S02` — Authenticated STOP may write the durable `STOP` projection only after a
committed lifecycle receipt exactly matches the retained STOP intent and current
target: receipt event ID equals the retained request ID; receipt action is `STOP`;
receipt installation ID equals the target installation; receipt coordinates digest
equals the retained full-twelve coordinates digest; receipt request digest equals the
retained request digest. A receipt differing in any one of those fields is
`STATE_UNCERTAIN`: no `STOP` write, no intent clear, no retirement, no native close,
and the retained request identity remains unchanged for an exact retry.

`ALR2-S03` — Authenticated RESUME follows the same exact receipt rule with a retained
`RESUME` intent. A mismatch closes the pre-start lifecycle owner and leaves the durable
`STOP` in force (`lifecycleStopped = true`, uncertain problem), retains the same request
identity, writes no `RUN`, and opens no operational master. The exact path closes the
pre-start owner successfully, forces and reads back `RUN`, clears the retained intent
only after that readback, and only then attempts the normal same-original operational
reopen/publication. No close, binding, receipt or `RUN` failure may claim `RUN`.

`ALR2-S04` — The real Room lifecycle service's current-authorization refusal for apply
and lookup is `Denied(NOT_AUTHORIZED)`, not a generic unavailable result. This holds
when the explicit lifecycle grant is absent, when a previously allowed grant has been
replaced by a current policy without it, and when the employee session is revoked. A
refusal appends no `MASTER_LIFECYCLE` event and does not alter an existing event row.

`ALR2-S05` — The coordinator maps a lifecycle `Denied(NOT_AUTHORIZED)` to
`ORIGINAL_ACTION_REQUIRED` and performs no lifecycle side effect: no `STOP` launch
write, no retained-intent clear, no retirement callback and no native close. A wrong or
revoked grant cannot become a branch-service stop.

## Execution boundary

The regression harness must use the actual production coordinator, launch-record,
lifecycle-intent store and Room service/store. Native acquisition, binding material,
lifecycle receipts and the lifecycle-master port are controlled test inputs and must be
labelled controlled. They are not an Android native engine, OS force-stop/process
death, admitted RPC, physical device, real Master, owner acceptance or a pass for any
whole APSL case. Deeper findings assigned to the producer—interrupted intent
settlement, durable STOP-to-original binding and historical session/policy joins—remain
open and are not reimplemented or approved by this supplement.
