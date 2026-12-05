# RPC reply retention addendum — design v2.0.0

Requirements-only expectations for #88, supplementing the unchanged original
frozen test. Status: **FROZEN / NOT RUN**. This is neither an implementation,
an execution result, an independent review nor owner acceptance.

The owner [retention addendum](../../requirements/OWNER-RPC-RETENTION-ADDENDUM.md)
requires separate reporting of the original failure and this additional suite.
Do not modify, skip, reinterpret or replace the original test or its result.
The original discrepancy investigation is a separate required deliverable.
A passing row here cannot establish its explanation or resolve #88.

## Frozen artifacts

- [Sources and requirement mapping](SOURCES.md)
- [Fixtures and exact byte expectations](fixtures.json)
- [Cases, barriers and layer variants](CASES.md)
- [Unresolved public contracts](CONTRACT-GAPS.md)
- [Separate execution record template](run-record-template.json)
- [Freeze manifest](FREEZE.json)

`FREEZE.json` fixes these files before executor wiring. A change to a fixture,
action, barrier, assertion, expected result or applicability needs a separately
versioned requirements-derived correction retaining this version and its result.
Do not fill a missing contract from implementation behavior and call that a
clarification of this frozen oracle.

## Evidence boundary

This design distinguishes:

1. An official SDK's retained terminal reply for one exact physical/application
   request lifetime. Applicable retransmission must produce the exact fixture
   payload without another handler invocation. Publicly observable payload
   ownership/release is required for direct cleanup qualification; a shared
   allocation counter alone proves neither retention nor release.
2. Durable Client application acceptance of the matching original result before
   the SDK terminal `Receipt`. Application acknowledgement, transport `Receipt`
   and voluntary setup-product ACK are different actions.
3. Durable Master business-result recovery using the original operation identity
   and current authorization after reply loss, reconnection or restart. Transport
   cache retention is not a durable operation database and is not required to
   survive a new physical lifetime unless a public contract expressly says so.

Opaque constant-reply transport cases establish a bounded SDK property. Required
production variants use genuine admission, employee sessions, original native
identities, production persistence and business/application paths. Supporting
fixtures do not qualify those boundaries. Missing APIs/observations are named
blockers, never implicit passes or permission to use private instrumentation.

Real TCP and at least one Master plus two simultaneous independent Client
processes are required for the integrated LAN rows. Windows/macOS/Android roles
remain required; broader original Apple roles remain in scope. Emulator,
simulator, physical-device and owner execution are reported separately under the
current device-verification directive. Central services and real financial
transactions are outside this local synthetic-data design.

## Preservation and reporting gate

Before any acceptance claim, the executor must identify and execute the original
frozen suite unchanged, retain its historical failure and fresh result, and report
both alongside the v2 rows. A missing original run is incomplete evidence. A new
v2 pass never overwrites an original failure. The separate discrepancy report
must distinguish retained reply payloads, temporary send allocations and other
owned allocations using actual evidence; this design supplies no proposed cause.

All v2 rows begin `NOT RUN`. A contract gap may make a row `BLOCKED` during
execution; no execution or blocker resolution has occurred in this design.
