# LAN typed-view synchronization — public behavior v1

This additive contract implements the local observable snapshot/change-cursor
requirements for authorized typed business views. Original command/query identities,
schemas, business semantics and frozen cases remain unchanged.

## Request and response boundary

- `pos.changes.snapshot` v1 requests one named/versioned business query and its
  bounded payload, with an optional previously issued expected cut.
- `pos.changes.pull` v1 requests the same named/versioned query/payload with its
  saved change cursor. A cursor is untrusted progress data, never a permission.
- These main route names belong to the closed `LAN_BUSINESS` profile. Existing
  restricted profiles use separately named fixed-profile snapshot/pull routes
  (for example `pos.kitchen.changes.snapshot` / `.pull`); they retain the same
  semantics and cannot acquire broader business access by requesting another profile.
- The installed workflow profile and genuine original physical session constrain
  available operations. Caller data cannot select an effective actor, branch,
  permission, device admission, Master identity or display audience.
- Responses are an authorized typed projection and cursor at one consistent cut;
  an explicitly unchanged cursor with observation time; or a bounded refusal.
  No raw journal, storage row, credential or general-purpose data export is exposed.
- Query payloads and projected payloads are at most 65,536 bytes, with each query's
  stricter limits retained. Encoded RPC request/response limits are 524,288 bytes;
  application errors are at most 64 bytes. Malformed, oversized or unsupported
  requests fail closed without partial data.

## Consistency and authorization

- Every snapshot and pull checks current employee, session, device, activated
  policy and query-specific access. Unchanged business data does not bypass current
  access checks. Protected display queries require their genuine display audience.
- A snapshot's projection, branch cut and cursor belong to the same authorized
  consistent observation. The cursor binds the actual original Master/assignment,
  branch/epoch/progress, current actor/device/session/admission/policy, installed
  profile and normalized query selection.
- Pull with unchanged authorized data returns Unchanged. A later committed change
  can return a fresh typed projection and cursor. Replacement is a read and never
  replays the business command that caused the change.
- An expected-cut snapshot can request a different page/selector only while its
  Master, scope, current authorization/profile and committed branch cut still
  match. Changed cuts require an explicit restart, never a silently mixed snapshot.
- A Client presents a multi-page result as one consistent snapshot only after all
  pages satisfy the same cut. If continuation expires, discard the incomplete
  snapshot and reacquire it; do not label mixed pages complete.
- Changed Master/epoch/authorization/profile/selection or expired progress produces
  `CURSOR_EXPIRED` where current access allows that response; a fresh snapshot is
  required. V1 supports a cursor lag of at most **4,096 committed sequence
  positions** and at most **4,194,304 persisted journal-envelope payload bytes**
  between its saved position and the current cut, both inclusive. Unrelated
  transport allocations are not part of that byte budget. Exceeding either bound
  requires a new snapshot without partial progress; journal retention does not
  extend this declared catch-up window. Within the supported range,
  missing, noncontiguous or hash-inconsistent journal history is storage uncertainty,
  never an assumed expiry. Future, contradictory or malformed progress is refused
  as malformed. Corrupt/unavailable storage is never an empty successful snapshot
  or proof of absence.

## Client adoption and recovery

- Applying a projection/page and advancing its cursor is atomic and durable in
  actual protected Client storage. An unapplied or interrupted replacement must not
  advance progress. A saved cursor alone cannot skip missing data after restart.
- The currently visible authorized view updates automatically after relevant
  committed changes, without manual Refresh. Notifications may be hints; missed
  notifications must recover through pull. Observation never retries a mutation.
- Connection loss preserves committed data and uncertain-operation identity. After
  confirmed recovery of a trusted physical connection and current authentication,
  automatic pull/snapshot recovery converges without repeating financial effects.
- A changed account, session, device, admission, policy or connection lifetime
  invalidates private cached views/progress as required. Late replies from a retired
  lifetime cannot repopulate them or overwrite a newer projection.
- Refreshing a view preserves pending forms, captured physical evidence and
  unresolved original operations. Newly received data cannot silently resubmit,
  acknowledge or discard those originals.

This contract supplies no owner latency SLA. Tests must distinguish their harness
timeouts from product promises. Whole-state replication, offline writing and
automatic promotion of a Client to Master are not granted by typed-view cursors.
