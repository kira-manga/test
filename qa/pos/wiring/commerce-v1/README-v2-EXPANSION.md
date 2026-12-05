# Commerce-v1 executor expansion — HOLD

**LOCAL ONLY. Wiring written, not compiled or executed. Central remains HELD.**

Original plan: `/root/projects/ukkera/ukkera-pos-agent-handoff-2026-10-21`.
Executor: `/root/qa_auth`; independent designer: `/root/qa_commerce`.
This is post-freeze integration, not new independent test design or production work.

## Preserved inputs and evidence

- Original 268 cases / 890 assertions, monetary inputs, action IDs and expectations remain unchanged.
- `BINDING-v1.json` remains `86f423dc5f40341fa4f0c157736faf6bb2ebf48beb2d26ea90eca08e039d4476`.
- Raw-text hashes of `evaluate()`, `initial_inventory()` and `verify_frozen()` match the prior version exactly; see `TOOLING-EXPANSION-v3.json`.
- Earlier packets, failures, read log, README and tooling-v2 records were not overwritten.
- Lead reported 72 previously audited v1 components, five assertions / two cases PARTIAL and zero full passes. This expansion did **not** rerun or re-award them.

## Candidate binding

`BINDING-v2.json`:
`46b14bfed68ab484ad448706fb9fbf5ebc66e76ea9ea3239c5c103a2a9874871`

Sixteen independent jobs for `COM-CASH-01-I` / `COM-CASH-02-I`, with 22 planned JVM incarnations:

| Job for each family | Frozen obligation mapped |
|---|---|
| `DUPLICATE_RESTART` | Two exact direct submissions, actual JVM kill/reap, fresh-session original lookup and third exact submission |
| `LOST_REQUEST_RESTART` | Prearmed direct non-delivery, retained intent, actual restart, lookup then same-ID resend/retry |
| `LOST_RESPONSE_RESTART` | Prearmed direct response suppression, durable observation, actual restart, original lookup/retry |
| `RACE_SAME_ID` | Two first submissions at one barrier, same full ID/body/actor |
| `RACE_DISTINCT` | Competing IDs; CASH02 uses its explicitly frozen empty-DA A/B race, not its ordinary occupied-drawer fixture |
| `DENIED` | Unissued bearer, no action/read grant, synthetic foreign-scope connection components; fresh IDs |
| `DENIED_EXPLICIT` | Separate real-provisioned explicit CASH_OPEN deny component |
| `PRIVACY` | Actual B/M protected queries for A's cash session, not draft/cache/UI substitutes |

The original IDs remain:

- CASH01: `c2f73f7b-bffe-545b-a023-ad1f45810f9d`.
- CASH02: `cc893d6a-4ba9-57fb-95dc-4746e1fa515a`.

Auxiliary fixture/denial/race IDs and every incarnation's distinct issuer/boot/connection are declared deterministically in the new binding. Exact retries reload original staged DTO bytes, including original CAS/evidence; they never refresh the body to make a retry succeed.

## Real restart boundary, synthetic custody limitation

1. Existing fixed wrapper creates and proves a new inert network namespace.
2. The namespace's Python supervisor creates a fresh, sealed, nonexported per-job memfd containing only synthetic AES/HMAC/password material. No secret FD crosses `unshare`.
3. Only `pass_fds=(capsule_fd,)` reaches each child JVM. No key/password/token is archived, logged, hashed as evidence, or passed through argv/environment.
4. The first JVM stages the exact intent and, for loss cases, arms the direct-adapter drop **before** target dispatch. A server-side observation is not delivery to the simulated initiating client.
5. After fsyncing its named cut record, the JVM publishes a readiness directory and waits. The supervisor kills the exact unreaped JVM PID and waits for actual reaping before any successor.
6. The successor constructs a new service on the same real DB with a different issuer/boot/connection and performs genuine fresh password sign-in. No old bearer crosses the process boundary.
7. The outer supervisor leader remains unreaped through final group cleanup; JVMs remain in that owned process group. Per-process records include PID/start ticks, namespace, cut, SIGKILL and reaping facts.

This is **not** OS key custody, real pairing, actual physical money handling, a coherent backup, P2pKit response loss, or an internal production precommit fault. Memfd memory locking/swap, hostile-root and AF_UNIX isolation are not qualified. Fresh JCA nonce generation is not reseeded/replayed across restarts.

## Observations and verdicts

- Real Room/admin/auth/cash endpoint composition; the only direct insertion remains the approved inert initial `BranchRow`.
- Raw server replies are retained before fresh production-driver observations of real business/result/journal/audit/outbox data. No business or security row fixture seeding.
- All race requests are staged before one `CyclicBarrier(3)`. No sleeps or repeat-until-green schedule. Parent watchdog polling is process supervision only.
- `evaluate_expansion()` maps the existing frozen invariants to these observations. Missing scheduled evidence is BLOCKED, disagreement FAIL, matching sub-obligations only MATCHED_COMPONENT/PARTIAL.
- Every complete assertion, variant, case and scenario remains ineligible for PASS. A failed/incomplete execution's observations are diagnostic, not qualified acceptance.

## Explicit remaining work

The new binding retains all omitted variant/platform obligations. In particular: actual LAN/transport IDs, missing-wire-bearer route, real foreign business relationships, UI cancellation/lock/private caches, authenticated current-grant/revocation recovery, invalid-value/precision and stale/historical variants, production prewrite/precommit cuts, supported restore, full financial reports and physical platform matrices remain NOT_RUN.

No additional case was silently simplified:

- `COM-CASH-06-I`: actual lock/resume/moveSession, three admitted devices, private work and host lifecycle route not wired.
- `COM-OWN-03-I`: frozen private contact/revision7/payable100 fixture plus list/get/subscribe/edit/cached-UI path not established.
- `COM-STK-07-I`: full real reservation2/count9/sale1/receipt4/count-post chain and countRecord boundary not established; no orphan reservation or balance seed.
- `COM-PUR-02-I`: invoice-before-goods claim/matching path not replaced by stock receipt.
- `COM-TAX-01-I`: required 12000→15000 pricing behavior and its prior binding blocker retained.

These are binding/execution blockers, **not** proof that all corresponding production capabilities are absent.

## Review and execution gates

No runner planning, imports, AST/syntax/compiler probes, Java, Gradle, tests, namespace probes or cases were run for this expansion. Only file reads, edits and static checksum/provenance capture were performed. Manual source inspection is not compilation or independent approval.

Before planning v2, the lead must independently review/freeze the candidate binding and create a separate `BINDING-v2-FREEZE-RECEIPT.json` with:

```json
{
  "schema": "independent-commerce-binding-freeze/v1",
  "approved_by": "/root",
  "status": "FROZEN_FOR_LOCAL_EXECUTION_AFTER_LEAD_SLOT",
  "binding_sha256": "46b14bfed68ab484ad448706fb9fbf5ebc66e76ea9ea3239c5c103a2a9874871",
  "frozen_cases_sha256": "755831e35d5fb93bc2f48828d891b34f4147b103549a97fb05e5ee9716ea9d04"
}
```

The executor did not author that approval receipt. Its exact bytes are archived and checked after planning. Then, **only in the lead's explicit source-frozen single-worker slot**:

```sh
python3 tools/execute_independent_commerce_v1.py plan --binding-version v2
# Use the NEW printed compile-packet path, never an earlier packet:
python3 tools/execute_independent_commerce_v1.py compile --run "$NEW_PACKET" --lead-slot-approved --offline
python3 tools/execute_independent_commerce_v1.py execute --run "$NEW_PACKET" --lead-slot-approved
```

Compilation remains fixed offline and guarded; no tests/application launch occur in preparation. Execution creates a separate new packet. The flag is not self-authorization. Do not use the historical full/central verifier.

## Provenance

- `PRODUCTION-READS-v2-EXPANSION.json`: new versioned read record, including honestly backfilled timestamps/hashes, accidental filename/test-declaration search exposure, and the distinction between current capture and original at-read bytes.
- `TOOLING-EXPANSION-v3.json`: exact edited-source hashes and preserved legacy-function hashes.
- No production, shared build, backend-owned AuthV1 helper or prior QA artifacts were edited.

**Zero new executed components. Zero new full passes. HOLD.**
