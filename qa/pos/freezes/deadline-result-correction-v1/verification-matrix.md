# Verification matrix — deadline result correction v1

This matrix binds the frozen cases to required test layers and variants. It does not
add or weaken expectations. Exact reasons and no-write assertions remain those in
`cases.md`.

## Required layers

| Layer | Required coverage for this freeze |
| --- | --- |
| L1 pure domain | Deadline classification and result-selection logic with deterministic clocks; prove `PRECONDITION_EXPIRED` only for a genuinely expired business precondition, not a transport timeout or wall-clock guess. |
| L2 local persistence/runtime | DRC-001..DRC-009, DRC-011 on the real production DAO/SQLite path and selected driver; prove no-write/commit outcomes from a fresh connection or process, not only from the command return value. |
| L3 contracts/services | If the deadline is enforced behind the local RPC/local service boundary, exercise the real protected boundary and operation-ID lookup; no in-memory repository substituted for the boundary under test. |
| L4 application end-to-end | Cashier-facing deadline rejection/retry path must show the same outcome and no duplicate effects; screenshots are supplemental, not the oracle. |
| L5 resilience/failure | Fault injection at pre-write, staged-write, rollback, commit, post-commit/pre-response, cleanup dispatch and restart; include failed rollback and borrowed outer transaction. |
| L6 physical/operational | Applicable only where physical evidence exists; preserve it and do not claim device qualification from non-device tests. Deferred owner/device campaign remains unverified. |

## Required platform roles and networks

- Master on Windows, macOS, Android, physical iPhone and physical iPad where the
  production implementation exposes the deadline/admission path; client variants where
  the result crosses the RPC boundary. Non-device execution does not qualify physical
  platforms.
- `BASE-OFFLINE` (N0/N1/N2): no cloud dependency and no standby acknowledgement in the
  deadline decision.
- N4: duplicate/reordered/truncated delivery, lost request/response, concurrent
  clients, and same-ID/different-payload replay.
- N5: kill/restart, low storage, I/O failure, interrupted transaction and failed
  rollback.
- N8 only if an external physical evidence path is present; the freezes assert its
  preservation, not a physical qualification.

## Failure-injection points

1. Before admission: deadline already expired, no writes.
2. After staged writes and before commit: deadline rejection plus proven rollback.
3. During rollback: rollback throws/fails or outer ownership is unavailable.
4. Across commit: storage/I/O failure or process death with unknown commit outcome.
5. After commit and before response: original committed result must be recoverable.
6. After proven commit: independent cleanup/outbox failure must not retroactively
   reject the committed result.
7. On restart: no-write proof and same-ID recovery.

## Required variants per applicable case

- Rejected path: fresh-read no-write set absent; prior rows/totals unchanged; original
  request and physical evidence preserved.
- Uncertain path: no success/rejection fabricated; protected work fenced; operation-ID
  recovery and safe same-ID retry only.
- Committed path: original result returned on retry; no repeated effects; cleanup state
  independent.
- Concurrency: exactly one serializable outcome at the deadline boundary.
- Restart: no phantom result and no duplicate effect.

## Unresolved owner decisions (do not weaken the frozen oracle)

1. The exact production representation/source of the "final business deadline"
   (durable policy decision, admission deadline, or both) is not selected by this
   freeze. The freeze observes only the public result classification and no-write
   behavior; a fixture that does not establish an authoritative expired business
   deadline cannot claim DRC-002.
2. Whether an explicitly qualified `precondition.expired` path exists for this
   scenario and what fixture qualifies it. The qualified path remains on the existing
   protected recording contract and is not changed here.
3. The exact harness class/method/field names for binding. These are wiring details,
   not oracle changes.
4. Historical prior failure evidence is not yet supplied. It is preserved when
   available; its presence or absence does not change the frozen expectation.
