# Current Client original-DATA publication — frozen v1.0.0

All five cases and their variants are **NOT RUN**. The
[publication contract](../../contracts/client-original-publication-v1.md),
clauses 1–5 (lines 6–21), defines this bounded supplement. Earlier RFIR/RFLC
freezes/results remain unchanged; their native/factory campaigns are not repeated
here. DATA publication is not recovery, possession, admission or authority.

Original mapping:
[Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
§1 lines 14–23 (separate device/employee authority and protected history);
[Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md),
§8 lines 166–176 (pinned identity, current authority and no fallback);
[Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md),
§2 invariant 5, §§3–5 and §9 Q-SEC-01/04/09 (history, separate layers, cancellation,
repeated delivery and stale identity). These checks supplement those gates,
not a whole business scenario or complete gate. The
[owner directive](../../requirements/OWNER-DIRECTIVE.md) and
[device directive](../../requirements/OWNER-DEVICE-VERIFICATION.md) retain
synthetic local scope, independent design and separate production/device evidence.

## Inputs and exact observations

[fixtures-v1.json](fixtures-v1.json) is requirement-only notation:
`L1` is the retained application lifetime; `H1` its original-read owner;
`R1` the single admitted read from exact source `S1`; `W1/W2/W3` temporary
waiters. `D1` is a newly returned bounded synthetic descriptive original.
`D0` is descriptive original DATA legitimately captured before retirement.

No valid returning-original producer is supplied by these requirements-only
inputs. **Every returning-original variant remains NOT RUN pending an approved
valid producer.** Bind complete eligible fixture values before execution and
compare all original identity/name fields exactly. Preserve exact original bytes
where the existing public DATA contract supplies them; do not invent a codec or
native identity. Candidate DATA can prove only common currentness. No accepting
API, reflection or format/build workaround is authorized merely to make a test
run. Missing/failed-read observations cannot replace successful-return inputs.

Use held read/close-completion gates, not sleeps. A **new publication** is a new
original DATA capture/delivery by the retained owner, not each waiter reading an
already captured value. Suppressing publication does not require discarding the
raw admitted result or cleanup evidence. Retained historical DATA inspection is
not a fresh successful acquisition or renewed authority.
"Close complete" below means successful drained/actual-cleanup completion,
not an error/refusal return or cancellation of an awaiting task.

## Frozen cases

| ID; layer; original gate; contract lines | Inputs/actions | Exact expected observations |
| --- | --- | --- |
| **COP-01**; common L1; Q-SEC-01/04/09; 9–15 | With active `L1` and acquiring `H1`, admit `R1`; hold its successful `D1` return. Explicitly close `H1`, then release `D1`. Observe waiting and later callers plus cleanup. | Original-read count **1**; new publication/capture after close **0**; no waiter receives a new identity from `D1`. Retirement fences publication even though the read successfully returns. Replacement reads/roles and holder resets **0**. Drain the same `R1` and await exact `S1` cleanup; late value cannot skip it. |
| **COP-02**; common L1; Q-SEC-01/04/09; 9–15, 19–21 | Admit/hold the same kind of read while `L1` is active. Cancel/retire the **retained parent lifetime**, not just a waiter; then return `D1`. Include a later caller, even if an owner-state observation still looks acquiring during retirement. | Inactive retained lifetime independently forbids new publication: capture/delivery **0**, new identity to every caller **0**. Original-read count **1**; replacement reads/roles and holder resets **0**. Cleanup drains the same read/source as explicit close. A late successful return cannot restore currentness. |
| **COP-03**; common L1; Q-SEC-04/09; 6–10, 19–21 | Admit/hold `R1`, cancel only `W1`; keep `L1` active. Let `W2` join before or after that same read returns `D1`; add current `W3` afterward. | Waiter cancellation retires parent **0** times, cancels admitted work **0** times and triggers source close **0** times. Original-read count **1**; replacement reads **0**. Current `W2/W3` receive exactly `D1` from that shared result; retained original capture count **1**. This is a descriptive-DATA currentness control, not native recovery/factory success or authority. |
| **COP-04**; common retained DATA L1; genuine retained-history observations separately; Q-SEC-04/09; 16–21 | Legitimately capture `D0` under active/current ownership, snapshot its complete original identity/name fields and applicable exact bytes, then (a) explicitly close or (b) retire the retained parent. Inspect the already captured history via its existing permitted read view. | `D0` remains exact: field/name/byte changes, erasure and replacement **0**. No rollback, renewed authority or restart is inferred. Replacement read/role construction **0**. Preservation does not make a retired owner current or authorize a new waiter acquisition. No second-read or overwrite workflow is invented. |
| **COP-05**; common controlled cleanup L1; actual native source/factory evidence separately; Q-SEC-01/09; 13–15, 19–21 | For each retirement cause, hold `R1` and the exact `S1` close completion; return late `D1`. Report stopped while actual close is pending, then separately fail/leave cleanup unknown. Observe owner close/result and cleanup target. | `H1` cannot report drained/actually closed until **both** the same admitted read is drained and exact `S1` actual close completes. No order between read-drain and source-close initiation is invented. Other-source cleanup, replacement reads/roles, holder reset and late publication **0**. A stopped/null-handle report or failed/unknown cleanup is not actual close and cannot authorize reset/replacement. Controlled close callbacks prove only their route, never native/factory actual close. |

## Evidence boundaries and missing bindings

All positive-return inputs, including negative **late-publication** checks, need
a valid producer; none is manufactured here. A missing/read-failure provider may
support single-read, no-replacement or cancellation observations, but cannot
pass COP-01/02's successful late-return fence, COP-03's current `D1` control,
COP-04's captured `D0` preservation or genuine source cleanup.

Native bindings remain missing: complete approved descriptive fixture/producer
and retained-history read view; exact native source/actual-close evidence and
any applicable official factory binding; public typed refusal/cleanup outcomes.
Record these prerequisites rather than alter the oracles. Earlier independent
native/factory requirements remain required under **#59**; installed platform
runs remain **#63**, by actual layer. No duplicate native campaign is added.

Controlled schedules need no live network. Temporary cancellation, retained-parent
retirement, explicit close, repeated/lost waiter delivery and actual process
restart are different events; a controlled lifetime flag is not restart evidence.
Windows, macOS, Android, iPhone and iPad retain applicable original obligations.
Execution records identify actual layer/platform/minimum OS, source/artifact
revision, approved inputs, gates, observed outcomes and limits. No transport,
key custody, admission, permission, persistence or restart result follows here.

[freeze-v1.json](freeze-v1.json) binds cases, fixture rules and cited sources.
Preserve all prior inputs/assertions/outcomes. Changes require a separately
versioned requirements-derived rationale. Consistency checks are not application
or native test results.
