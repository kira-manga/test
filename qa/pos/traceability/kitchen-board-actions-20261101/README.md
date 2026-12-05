# Kitchen board actions — 1 November 2026

Owning work: #30/#40; parent Epics #6/#9; production integration #59.

## Shared implementation and review

The accompanying production change adds Start preparation and Mark ready entry
points to the existing station board in `commonMain`. A selected row requires a
fresh protected Task read with matching station/task/order/portion identities,
order/preparation revisions and both states before its review can open. The
returned form must contain the exact six readonly coordinates and an explicit
confirmation. Selection does not stage, submit or allocate an operation.

Only QUEUED/QUEUED and STARTED/PREPARING gain the shortcuts. Ordinary Open task
and existing legitimate detail actions, including another queued station of an
already preparing portion, remain unchanged. Exact originating station/cursor
selectors survive task opening, discard and recorded-result acknowledgement;
each return uses a new protected read. No cached task grants authority. Original
staged/unknown operation recovery and current Master enforcement remain required.

Source review found two required corrections: reject a missing confirmation and
retain pagination across ordinary Open task and pre-acknowledgement board return.
Both were corrected and accepted in a focused source re-review. No schemas,
serialized commands, native custody rules or existing test expectations changed.

Production files are `LocalKitchenTaskBoard.kt`, `LocalWorkflowController.kt` and
`ui/LocalFoodWorkflowScreen.kt` in the shared application module.

## Independent expectations

[Kitchen board actions/v1](../../freezes/kitchen-board-actions-v1/README.md)
was frozen before execution after requirements-only review: 16 whole cases,
77 separate layer/variant outcomes (38 controller, 14 persistence, 14 local
communication, eight installed-platform and three physical-lifecycle variants).
The freeze remains immutable. Its original unrun outcome file is not an execution
report. Controlled slices cannot establish Master authority, durable storage,
admitted RPC, installed accessibility or physical operation.

## Actual production compilation

```sh
./gradlew :ui:app:compileKotlinJvm :ui:app:compileAndroidMain --offline --console=plain
```

PASS on the reviewed corrected source, based on
[58b306e](https://github.com/ukkera/kmp-apps/commit/58b306e9c6b0a7848f2cba0cc75d02215f3f480c):
JVM and Android shared application compilation executed. Reported duration was
1m38s; six tasks executed and28 were up-to-date. This command ran no tests and
assembled no APK. Logs are retained separately. No production change followed
this compilation at the time this section was recorded.

## Actual focused automated execution

The command and exact method outcomes in [EVIDENCE.json](EVIDENCE.json) passed
on JVM/JDK21: **61 methods, zero failures/errors/skips**, in a successful52-second
Gradle invocation. The new kitchen sources compiled and42 new methods ran:
34 frozen-mapped real-controller slices, one constructor-only check, and seven
separate supporting methods. Nineteen unchanged regression methods cover existing
FOOD form/source continuity, late replies, private presentation and original recovery.

The actual shared controller/runtime are exercised through controlled read/session/
stage/submit/lookup ports. Tests cover exact review coordinates, stale/refused
responses, late completion, explicit no-dispatch selection, same-board fresh reads
and original-operation handling. These are not Master/SQLite/admitted-RPC tests.
No production, harness or frozen expectation changed after this successful run.

[The77-row matrix](VARIANT-MATRIX.csv) distinguishes passing methods from partial
variant bindings and whole-case outcomes. All16 whole cases remain NOT_RUN.
KBA-009 stops at confirmation: generated-original supporting checks do not replace
its predetermined Stage IDs. KBA-010 uses synthetic original pending/lookup inputs;
it does not establish prior durable operations or automatic origin restoration
after entry removal. Missing Task is constructor-only; malformed non-null typed
coordinates and canonical cancellation-state mappings remain UNBOUND.

## Required remaining verification

All whole cases and required production persistence/RPC/installed/physical outcomes
remain NOT_RUN.
Predetermined Stage-identity, non-null typed malformed-coordinate and canonical
outside-pair cancellation bindings must not be invented to count coverage.
Genuine original kitchen execution/task/issue lineage, current-authority races,
stock/money invariants, retry/restart/restore and platform workflows remain required.

**Development incomplete; no Feature/Epic closure or owner-ready claim.** Manual
acceptance remains separate in #61. Central implementation and verification held.
