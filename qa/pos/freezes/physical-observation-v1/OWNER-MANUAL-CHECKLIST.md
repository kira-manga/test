# Planned operator rehearsal checklist

**UNEXECUTED — NOT FROZEN.** Use only after the lead freezes the design and provides an isolated runnable candidate, synthetic accounts and exact artifact/environment manifest. Do not perform a real bank transaction. This is this slice's checklist, not the full141-scenario sign-off.

For every item record the concrete case/variant ID, operator, original physical actor, current recovery actor, device/master/client roles, input/witness, exact displayed states, independent ledger read and evidence link. A checkmark requires execution, not a screenshot or build alone.

- [ ] `PO-BIZ-001`: sign in locally, count250.00, sell86.40 cash with100.00/13.60 change, see336.40; return/payout86.40, count250.00; repeat externally without changing drawer cash. Repeat using real separate client and cold WAN outage.
- [ ] `PO-BIZ-002/017`: restaurant sends/serves two portions, charges250.80 with tax/service, takes100.00 and records150.80 incident; later shift takes200.00/49.20 change without reissuing ingredients. Split preserves50.00 earlier payment per bill rather than cloning100.00.
- [ ] `PO-BIZ-003/016/018/019`: café reserves36g beans/400ml milk before79.80 external collection, keeps paid-unsent state, issues once on send; distinguish actual refund from before/after-start stock handling, paid substitutions and abandoned pickup. Use exact case profile, not ad hoc manager decisions.
- [ ] `PO-BIZ-004/005`: clothing red-M bundle125.00 allocates62.50 each; partial return uses original62.50 despite future price change. Exchange up collects20.00, down refunds15.25, equal moves no cash; no customer wallet.
- [ ] `PO-BIZ-006/007`: supermarket0.375kg/pack/dairy/deposit totals90.04; cash40.00/change10.00 plus external60.04 leaves drawer230.00. Two container payouts2.00 leave228.00 and four entitlements. Mixed tax/discount and one-minor-unit refund examples retain exact receipt allocations.
- [ ] `PO-BIZ-008/009/010/015/019`: refuse unfunded refund, then replenish actually; supplier cash500.15 changes drawer only once, credit75.35 moves none; courier remittance is custody not revenue; cash closing1165.80 versus actual1161.30 retains−4.50 variance and transfers861.30 after retained300.00. Write-off is not cash.
- [ ] `PO-PHY-001–014`: before any instruction required durability/authority exists; success/failed/unknown, retained record, acknowledged fact and applied money are visibly separate. Read/retry/cancel/reconnect/relogin never says to move the same money again.
- [ ] `PO-AUTH-001–008`: no stale hint/manager role/other branch/new employee can authorize old instruction, adopt old observation or see private results. Current specific supervisor may recover original history without resurrecting old login or rewriting physical actor.
- [ ] `PO-RACE-001–009`: duplicate and conflicting messages, last unit, concurrent return, close/pay and handoff/pay give allowed exact serial results; unrelated permitted cashier continues while another physical outcome is unknown.
- [ ] `PO-RES-001–011`: close/cancel UI, kill/restart, go offline/reconnect, restore a qualified local copy and complete a real subsequent sale/return/close. Missing tail remains an exception, never presumed failed. New target has its own identity/fresh sessions; old master cannot resume writes.
- [ ] `PO-PERF-001/002`: collect actual workload/durability/resource evidence only on named profiles; no totals/counts-only readiness inference.

Owner-policy questions AMB-01–06 are in `CLARIFICATIONS.md`. For an ambiguous choice, preserve safe evidence and ask for the policy; a notification or an absent answer is not authorization. Central remains held until owner explicitly approves local after hands-on testing.
