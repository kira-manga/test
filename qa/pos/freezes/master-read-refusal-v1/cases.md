# Protected Master read refusals — frozen v1

Bounded public-behavior regression expectations, frozen before implementation
review and execution. Requirements: DOC-A/I/R/P, DI2-007/018/019/023/025/027
and the project Master-authoritative access and uncertainty rules. This does
not replace the complete documentary v2 or native workflow requirements.

## Fixed unit fixture and assertions

Use synthetic enabled/admitted current employee/device/branch authorization and a
controlled transaction adapter. Every case starts with a fresh adapter/store.
The protected read descriptor can report its invocation count and can stage a
synthetic sentinel change before raising its assigned refusal/failure. No protected
payload is returned on refusal. A successful rollback restores the original sentinel
and contributes no committed result/history/business record. The next permitted
read uses the same store and adapter, never a recreated store to hide poisoning.

Typed ordinary outcomes are distinct from arbitrary exceptions. Exception text
must not be interpreted as an authorization or malformed-input oracle. Unit tests
may use deliberate query failures and deterministic transaction controls; this
proves controlled boundary behavior only, never native SQLite custody/restart,
protected adapters, actual current grant provisioning, RPC or native acceptance.

| Stable ID | Inputs/actions | Exact expected outcome | Requirement mapping |
| --- | --- | --- | --- |
| RBR-001 | Current master authorization denies; query would raise either the typed authorization refusal or typed invalid-selection refusal if invoked. | `AUTHORIZATION_DENIED`; query is never invoked; no protected payload or committed side effect. Valid current authorization then permits a read through the same store. | DOC-A; DI2-018/019; WORKFLOW Master-authoritative access; Q-SEC-04/06/09 |
| RBR-002 | Current authorization permits; query stages a sentinel and raises the typed authorization refusal; owned rollback succeeds. | `AUTHORIZATION_DENIED`; no payload; sentinel unchanged; no commit; same store remains usable for a subsequent permitted read. | DOC-A/P; DI2-007/018/019; PUR-02; Q-SEC-04/09 |
| RBR-003 | Current authorization permits; query stages a sentinel and raises the typed invalid-selection refusal; owned rollback succeeds. | `MALFORMED_REQUEST`; no payload; sentinel unchanged; no commit; same store remains usable for a subsequent permitted read. | DOC-I/R/B/P; DI2-027; CFG-08; Q-SEC-07; Q-DB-09 |
| RBR-004 | Repeat RBR-002 and RBR-003 separately, but the adapter fails rollback before restoration. | `STORAGE_UNCERTAIN`, never an ordinary known refusal; no returned payload. Subsequent protected work is fenced as uncertain. Do not assert restored data after failed rollback. | DOC-R/P; DI2-023/025; REL-09/10; Q-DB-03/06; Q-RES-08/09 |
| RBR-005 | Repeat both typed refusals with the read running on a loan from an already-open outer transaction, so the read lacks full rollback ownership. | `STORAGE_UNCERTAIN`; no returned payload; no claim of successful whole-transaction rollback; subsequent protected work is fenced. Outer staged state is not falsely reported durably committed or safely restored. | DOC-R/P; DI2-023/025; Q-DB-03/06; Q-RES-09 |
| RBR-006 | Current authorization permits; query stages a sentinel then raises a generic genuine durable-content corruption failure; owned rollback succeeds. | `STORAGE_UNCERTAIN`; no payload; successfully rolled-back sentinel unchanged; subsequent protected work remains fenced. Generic exceptions are not reclassified as typed ordinary refusals. | DOC-R/P; DI2-025; REL-09; Q-DB-02/09; Q-RES-08/13 |
| RBR-007 | Repeat RBR-006 using generic failures whose messages resemble authorization denial or invalid selection. | Still `STORAGE_UNCERTAIN`; no private payload; subsequent protected work remains fenced. Message matching does not manufacture a known refusal. | DOC-A/R/P; DI2-018/025/027; Q-SEC-07/09 |


Unrun assertions remain unverified; wiring cannot weaken these expectations.
