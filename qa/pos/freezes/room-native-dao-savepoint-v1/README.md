# Room native DAO scope compatibility v1

Status: expectations frozen before candidate implementation/execution. Authored by
the integrating agent from the retained writer contract and pinned Room3 3.0.3
behavior. No independent review or native qualification is claimed.

The native original owns one actual outer SQL transaction. Only its normal outer
COMMIT after native finalization establishes COMMITTED; a DAO return, nested
release, nested rollback, or thrown exception does not. Exact actor, invocation,
writer frame, deadline and currentness checks remain required. Public store entry
continues to reject an already-active transaction through requireDurableWriter.

Room3 generated inserts request a transactional DAO call. The official 3.0.3
runtime uses SAVEPOINT '1', RELEASE SAVEPOINT '1', and on inner failure ROLLBACK
TRANSACTION TO SAVEPOINT '1' within an existing outer transaction. These statements
are subordinate to the same outer writer. They cannot settle a native child.
The candidate must recognize only this single DAO scope, require the same actual
foreground financial actor/frame, and refuse other names or deeper nesting.
An inner rollback permits only the outer rollback, never subsequent writes or
COMMIT. Failed/uncertain control calls retain the existing unknown-outcome rules.

Controlled JVM expectations, using actual Room generated DAO, Transactor and
BundledSQLiteDriver on a disposable file:

1. The predecessor unconditional SAVEPOINT refusal reproduces the first generated
   branch insert failure. Outer rollback leaves zero branch rows.
2. A successful DAO release followed by explicit outer rollback leaves zero rows;
   no outer COMMIT is observed before or because of the DAO return.
3. A successful DAO insert followed by actual outer COMMIT leaves exactly one row
   and exactly one root COMMIT, with the fixed DAO scope closed beforehand.
4. A duplicate insert causes the actual inner rollback. Outer rollback leaves
   zero rows and no COMMIT. A scope that observed inner rollback refuses normal
   SQL and COMMIT until actual outer rollback.
5. A second nested Room transaction (SAVEPOINT '2') is refused and the actual
   outer rollback preserves zero rows.
6. Entering requireDurableWriter inside the outer transaction remains refused;
   supporting a DAO scope cannot admit a nested public security/kernel request.
7. Unknown savepoint names/forms, release without entry, duplicate entry, and
   outer COMMIT with an open scope refuse. Fixed scope pairs can repeat after
   successful release; no elapsed/deadline value or authority is supplied by this
   DATA state machine.

These tests establish a bounded SQL/library compatibility mechanism. The native
Android adapter, custody, finalization, process exclusion, setup, ACK and owner
acceptance require separate execution and review. Prior assertions and frozen
oracles stay unchanged. The previous failed native run remains preserved at
android-original-ack-acquisition-20261109/original-body-diagnostic-native.json.

## Controlled execution and native wiring

The seven methods passed with no failures/errors/skips; see [execution](execution.json).
The unchanged predecessor refusal is reproduced by the actual generated DAO.
The candidate DATA scope and its real Room integration passed before Android
wiring was changed. No pre-existing tests or expectations were modified.

The Android adapter now requires its actual existing foreground financial frame,
actor and invocation before allowing the fixed subordinate scope. Successful
RELEASE changes only scope DATA; native disposition still changes only on actual
outer COMMIT/ROLLBACK, with the existing native-finalization requirement for
COMMIT. Scope rollback requires the outer rollback. Background housekeeping and
native close/deadline/unknown rules remain enforced. Android installed execution
and independent source review are still pending for this wiring.

Android security and iOS device/simulator security/database source compilation
passed after adapter wiring (35 tasks; 11 executed). This does not execute the
native writer or installed setup. Exact selectors are in the execution record.

The first installed successor completed one failed method before the branch
insert, at native installation observation. Thus its DAO scope was not qualified;
see [native evidence](../../traceability/android-original-ack-acquisition-20261109/room-dao-native-results.json).
