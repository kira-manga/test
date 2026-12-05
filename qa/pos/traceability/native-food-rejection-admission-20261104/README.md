# Native FOOD refusal admission — 4 November 2026

Scope: the fail-closed refusal-admission prerequisite of #28/#51/#59, not a
complete restaurant workflow or native history/restart qualification.

## Implemented and reviewed

After the actual kernel discards a rejected streamed proposal, FOOD now uses the
same conservative explicit native-refusal support gate as RETURN. Missing support
returns `CURRENT_SOURCE_UNAVAILABLE`; unsupported `precondition.expired` returns
`PRECONDITION_EXPIRED`. This branch precedes physical invalidation, history capture
and terminal persistence. Existing RETURN and unrelated command classification
are unchanged. No command/schema/result format is changed.

Source review found no correction required in this bounded gate or its test
wiring. The default support remains false; the change supplies neither a native
producer nor current authorization. Existing unsupported originals are not
repaired or reinterpreted, and FOOD_CHECKS is not activated by this increment.

Sources: [kernel](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/AtomicMasterStore.kt),
[admission](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/NativeStreamingRejectionAdmission.kt)
and [supporting tests](../../../../apps/pos/core/database/src/commonTest/kotlin/com/ukkera/pos/database/independent/foodrejectionadmission/NativeFoodRejectionAdmissionSupportingTest.kt).

## Actual automated results

Base source: `b2b37fb5f6716067041ef3c26ed1e4ce39afe5a3` plus this bounded gate.
The commit containing this record identifies the integrated change.

`:core:database:jvmTest --tests '*independent.foodrejectionadmission.*'` passed:
**3 methods, zero failures, errors or skips**, on JVM/JDK 21. Production database
Kotlin compilation passed. Only the one selected common test file was compiled;
unrelated test sources and unused adapter-only reverse test dependencies were
excluded. Production sources/dependencies and Kotlin/JUnit libraries were retained.
An earlier attempt compiled production database but stopped during unnecessary
adapter compilation with a Gradle GC-thrashing failure. It did not run these tests
and is not a passing result. The corrected focused selection passed in 40 seconds.

| Frozen case | Actual evidence |
|---|---|
| FNRA-S-001 | Actual finite ordinary FOOD code `food.stock.capacity_required`, absent/default-false or controlled unsupported selection → CURRENT_SOURCE_UNAVAILABLE |
| FNRA-S-002 | Unsupported `precondition.expired` → PRECONDITION_EXPIRED |
| FNRA-S-003 | Controlled support selects only continuation into the existing protected path; RETURN/other-key classifier regressions unchanged |
| FNRA-G-004 | **NOT_RUN**: genuine discard/no-write/native custody and durable original/restart observations |
| FNRA-G-005 | **NOT_RUN**: genuine qualified rejection recording, current disclosure, atomic failure and restart |

Frozen [cases](../../designs/food-check-rpc-profile/native-admission-cases.md) and
[fixtures](../../designs/food-check-rpc-profile/native-admission-fixtures.json),
`native-food-rejection-admission/support-v1`, remain unchanged. Their initial
NOT_RUN ledger is the preserved design state; this table records actual execution.
Controlled selectors do not provide native qualification, authority, a durable
recorder or no-write proof. No accepting fixture was introduced.

## Remaining development and verification

The genuine closed FOOD rejection producer and same-native-frame original
BEFORE-source/current-disclosure bridge remain unfinished. They are implementation
and required production-integration work, not deferred manual tests. No complete
FOOD_CHECKS integration, transaction/reopen/RPC acceptance or Issue closure is
claimed. Broader #28/#30/#49/#50/#51/#59 remain open; device runs belong in #63 and
owner acceptance in #61. Central implementation and verification remain held.
