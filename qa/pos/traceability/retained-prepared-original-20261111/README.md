# Prepared original retention during terminal observation

Status: **8 supporting methods passed, 0 failures/errors/skips** on 11 November
2026; **BUILD SUCCESSFUL in 1m 53s**. The supporting harness wires existing frozen
[STC-S10/STC-S18](../../freezes/session-terminal-cleanup-v1/cases.md) and
[MRSR-01](../../designs/master-rpc-session-revocation/cases-v1.md) observables.
[Pre-execution source binding](preexecution-binding.json) preserves the assigned
expectations and harness identity before first execution. The separately retained
[v2](preexecution-binding-v2.json), [v3](preexecution-binding-v3.json) and
[v4](preexecution-binding-v4.json) bindings declare each harness-only correction
before its next execution. [Results and exact source/XML hashes](results.json)
identify the executed working tree based on `418792d2` plus uncommitted changes.
No source changed during any attempt.

The real encrypted JVM credential and ordinary intent journals hold two prepared
requests: a collection Begin containing the frozen order/product/cash-session
selectors, and a linked V3 Start containing the original operation, instruction
selector, external tender, EGP 300.00 amount and original actor/device/scope.
Format-required collection/reservation/tender/allocation/child-operation selectors
are deterministic inert scaffolding, with controlled SKU storage revision one and other revisions zero. No business
request is dispatched and no accepting business implementation is installed.
The original authentication session is observed separately in the credential
journal; the ordinary request rows do not prove historical financial-session
capture or original physical instruction/observation custody.

Eight supporting methods cover terminal denial, changed employee/session/
generation/device/branch, Busy and Unavailable. They compare the complete stored
request rows and credential metadata before/after the protected observation,
then close and reopen the real encrypted storage and compare again. Terminal
variants also exercise repeated calls on the retired adapter; temporary failures
retain the active attachment. Protected business calls must remain absent.

This is bounded preparation-storage evidence, not full STC-S18/STC-S19, MRSR-01,
physical-outcome recovery, genuine admission, payment execution, native custody,
Master/Client platform qualification or owner acceptance. Frozen packets and
production code are unchanged by this increment. Previous empty-journal
supporting executions remain preserved with their original limitations.

## Executed selection and retained failures

With JDK 21, from `apps/pos`:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionterminalv1.RetainedPreparedOriginalFrozenSlicesTest' \
  --console=plain
```

The final run passed all eight methods with zero failures, errors or skips. The
complete prepared rows, including original owner, exact canonical payload,
operation/child IDs, digests, target selectors, amount, tender metadata, summary
and pending phase, remained equal before/after and after encrypted-journal reopen.
Credential revision and nonsecret session metadata also remained equal. No
protected business call occurred. Terminal outcomes fenced repeated old-adapter
calls; Busy and Unavailable left presentation active.

One earlier attempt failed compilation because the new harness omitted the
`BranchUiSession` generic type argument in its sign-in assertion; no methods ran.
Two later setup attempts each reported eight failed methods: the first used
invalid zero persisted SKU revision, and the next omitted the required saved
summary. Both stopped in existing production validators before the assigned
observation. The harness now supplies positive SKU revision one and the frozen
order selector as a summary. Those corrections match the archived source deltas
exactly; no frozen input, terminal/retention assertion or production guard changed.
All failed logs/XML/source snapshots remain retained locally; their result hashes
and boundaries are recorded in `results.json`.

The preceding full gateway result remains **1,308 methods / 152 suites**, zero
failures/errors/skips, on byte-identical recorded production, earlier harness and
frozen sources. It was not rerun or combined with this eight-method selection as
one larger execution. This increment has no production or package change; the
preceding signed local Android candidate remains current. No simulator, device,
native financial history, financial original or owner-acceptance run occurred.
