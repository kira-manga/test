# Observable questions and prerequisite bindings

The listed questions do not replace defined behavior, justify accepting defaults
or move missing implementation/failed required automation to device acceptance.
Unblocked semantic assertions in the same case can still run. Report each blocked
sub-assertion distinctly. No answer, implementation or execution is claimed here.

## Already specified before this freeze

The assigned synchronization/discovery contracts resolve these former gaps:

- `pos.changes.snapshot`/`pos.changes.pull` v1 are closed `LAN_BUSINESS` typed-view
  reads; restricted profiles have fixed separate routes and cannot widen access.
- Current identity/admission/policy/query/display-audience authority is checked
  even for Unchanged. Snapshot data/cut/cursor are one authorized observation;
  changed expected cuts restart instead of silently mixing pages.
- Cursor scope includes original Master/assignment, branch/epoch/progress,
  actor/device/session/admission/policy, installed profile and normalized query.
- The supported window is **4,096 committed sequence positions AND 4,194,304
  persisted journal-envelope payload bytes**, both inclusive. Exceed either:
  explicit `CURSOR_EXPIRED`/fresh snapshot, no partial advance. In-window missing,
  noncontiguous or hash-inconsistent history is uncertainty, never assumed expiry.
  Future/contradictory/malformed progress is malformed refusal. Unrelated transport
  allocation does not count toward the persisted-envelope byte budget.
- Query/projected payloads are at most 65,536 bytes; encoded RPC request/response
  at most 524,288 bytes; application errors at most 64 bytes. Stricter typed query
  limits still apply. These are inclusive bounds, not permissions to expand a query.
- Approved-original discovery uses a current opaque candidate on a reviewed native
  interface. Stale/changed/unpaired candidates fail; closing drains the exact owner
  and prevents late repopulation. Numeric fallback uses the same original trust.
- New automatic recovery must preserve original trust, exact owner cleanup and
  fresh current authentication. No new update/reconnect latency SLA is specified.
  Original named performance gates remain applicable.

## LAN-Q01 — public query/profile inventory and canonical equivalence

Publish the finite named/versioned typed selectors, stricter per-selector limits,
stable indexed sort/continuation fields, fixed restricted-profile route bindings
and canonical normalization rules used for the concrete fixture. Which byte-
different requests are intentionally the same normalized selection? A changed
selection must expire the old cursor; an unreviewed string normalization cannot
silently widen that selection.

The semantic snapshot/pull oracles are fully specified and do not await a new
design. Exact selector mappings, valid maximum-sized artifacts, canonical-
equivalence-positive cases and complete exposed-route inventory need this public
binding before execution. Broad original paid-sale/return/receiving obligations
remain required even if a narrower published attachment excludes them.

## LAN-Q02 — finite capacities and platform resource budgets

Publish discovery candidate limits, CURRENT v2 quota/expiry, finite service/session/
pending-request budgets, any stricter query row/byte limits, reconnect-attempt
ownership bounds and the platform benchmark memory budgets. Tests may configure
explicit supported values; they cannot derive numeric expectations from source,
assume infinity, or evict unresolved work to force progress.

This does not block current-authority, no-loss, no-unbounded-growth and independent
view-convergence semantics. It blocks unsupported numeric `Q`, `Q+1`, exact
reclamation time and platform-memory comparison claims until the public values
are fixed. Harness observation deadlines are separately labelled in the design;
they do not invent product latency policy or waive original performance targets.

## LAN-Q03 — permitted recovery after a monetary actor loses authority

Original requirements require protected unresolved obligations to survive loss of
fresh-work permission and require an explicitly permitted original-result recovery
route. State the exact currently authorized actor/supervisor/action/resource
projection and audit rules for each such route, including disabled employee,
revoked session and withdrawn device. No general revocation exemption or title-
based supervisor authority is implied.

Until the route exists, preservation and denial assertions still apply; denied
lookup is not proof of no committed outcome and never permits a replacement charge.
Successful restricted recovery is blocked only at the missing explicit grant/
projection binding, not automatically classified as a deferred physical test.

## LAN-Q04 — genuine observable fault and exact-byte boundary bindings

Provide supported local qualification bindings to observe actual durable commit,
original native settlement, exact persisted journal-envelope payload lengths and
complete-cut/sequence accounting, and to coordinate isolated storage/journal faults.
The designer does not prescribe an internal algorithm or invent a transaction
callback, accepting authority permit, production journal writer or cryptographic
proof envelope.

Exact byte/sequence maxima and their outcomes are already frozen. If a legitimate
fixture cannot reach or independently prove the exact boundary, that variant is
BLOCKED; an approximate size, transport allocation, source-derived counter or
forged accepting journal is not evidence. Missing supported failure injection
does not permit weakening all-or-none or uncertainty assertions.

## LAN-Q05 — native compatible profiles and artifact evidence

Record actual official transport/native adapter, OS minimum, CPU architecture,
driver/key provider, supported hosting lifecycle and package/install identity for
Android, Windows and macOS roles. Android API24/API31+ references do not establish
actual qualification; Windows/macOS minima and architectures are not established
by the permitted inputs. Name current native candidates when built and preserve
their source/artifact identities.

Missing native evidence blocks its exact role/profile result, while shared
production TCP/storage semantics can continue on available genuine runners.
No Linux/JVM/emulator result becomes Windows/macOS/physical qualification.
Original iPhone/iPad and hardware scope is neither deleted nor passed here.

## LAN-Q06 — real local setup and configuration entry bindings

Identify the genuine authenticated local provisioning/settled setup prerequisites
and signed policy/configuration sources that can be exercised while central work
is held. Clarify which ordinary setup actions require unavailable central
registration versus already-provisioned local activation. Preserve explicit setup
read/ACK/go-live grants and exact-original native settlement requirements.

This suite never fabricates initial company authority, copies a public approved
row into admission, uses a mock readiness source or treats signed DATA as a dispatch
permit. Missing genuine production entry is a concrete implementation/prerequisite
blocker, not successful full setup or a reason to start central work.

## LAN-Q07 — original large-backlog destination under the central hold

The original 250,000 queued-event drain gate applies to a genuine destination and
its durable acknowledgement/identity semantics. Identify the permitted local
destination (if applicable) and its already-frozen original verification profile;
central-only ingestion remains held. A typed-view cursor that expires beyond
4,096 positions/4 MiB and takes a new snapshot does not prove that destination's
250,000-event drain.

The finite 72-hour P1 and 30-minute P2 LAN workloads are specified in `F-SCALE` and
remain required. Only a genuinely central-dependent destination run is held;
independent LAN performance, no-loss and resource verification continue.
