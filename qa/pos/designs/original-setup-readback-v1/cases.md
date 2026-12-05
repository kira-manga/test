# Original setup readback cases — v1

Status: **FROZEN v1; NOT EXECUTED**. References and invariants are defined
in README.md. F1/F2/F3 below are the exact fixtures in fixtures.json.

## Shared oracle

Use a caller already authorized for the relevant read. This slice neither grants
authority through setup receipts nor adds an authentication test matrix. Read the
original setup's identity/checkpoints and the sentinel ledger through an
independent authorized persistence/read view before and after the actions.
Inspect delivery observations separately from business go-live evidence.
Map actions to supported product operations, not new native APIs; establish the
stated overlap/wait at the relevant native owner. An unavailable mapping is a
verification gap, not permission to substitute a simulated passing boundary.

For every read, the read-attributable changes are exactly:
- setup roots, installed master assignments, provisioned user/recovery identities:
  zero added, removed or replaced;
- original setup/actor/import/opening identities: unchanged;
- SKU count, quantity, inventory value, drawer float, supplier obligations,
  sales/revenue and opening-entry counts: zero change from the fixture;
- pending operation/evidence: unchanged unless an independently specified action
  explicitly resolves that operation (no such action appears in these cases).

Allowed delivery bookkeeping changes during an **explicit acknowledgment** are
not read effects. A native error/empty/busy/closed return has the same no-side-
effects obligation as an available read. Exact lifecycle returns remain
UNDECIDED, not silently asserted to be success or failure. Public observations
need not expose every stored field; independent evidence supplies those checks.

## OSR-001 — Durable original installation, repeated read and restart

**Fixture:** F1. **Mapping:** UX-01, UX-02, UX-04, REL-04; Q-DB-02–04,
Q-RES-02. **Sources:** R1–R4, R6, R8. **Layers/platforms:** L2/L3/L5,
ALL-MASTER; L4 for wizard behavior. **Profiles:** N2; N4 lost response; N5 process
restart.

1. Begin after the fixture's local installation and opening checkpoints are
   durably complete. Do not submit another install/import or acknowledge delivery.
2. Observe the original setup twice. Repeat with the original installation reply
   withheld from the observing caller after durable completion.
3. Independently restart the same still-authorized runtime through its supported
   recovery path, then observe the original setup again.

**Exact invariants:** OSR-I1, I2, I4, I6. The identity tuple, epoch `1`, original
actor and checkpoint/source IDs remain F1's; stock remains 3 units valued at EGP
75.00, opening float EGP 500.00, sales/revenue zero. Business go-live remains
false. Recovery does not create a new branch or recurring installation wizard.
Any available original-setup projection describes these original facts, not the
latest read request. No read implicitly acknowledges delivery.
**Exact native status/shape:** UNDECIDED (OSR-U1).

## OSR-002 — Explicit delivery acknowledgment is not go-live or reinstallation

**Fixtures:** Run F1 and F2 separately. **Mapping:** UX-01–UX-04, REL-04;
Q-DB-02, Q-RES-02. **Sources:** R1–R4, R6, R8.
**Layers/platforms:** L2/L3/L4/L5, ALL-MASTER. **Profiles:** N2, N5 restart.

1. Starting with the saved successful original installation, explicitly
   acknowledge **delivery of that original result** once through the supported
   boundary. Do not select business go-live.
2. Request original setup readback twice.
3. Independently restart the same authorized runtime and request readback again.

**Exact invariants:** OSR-I1–I4, I6. After acknowledgment, the installed setup,
identity, checkpoints and sentinel ledger remain unchanged and recoverable.
F1 stays not-live with no go-live actor; F2 stays live with its original
go-live actor and audit identity. A missing native delivery envelope cannot
justify a fresh installation, import, new master identity or deletion of durable
setup/operation evidence. No read performs another acknowledgment.
**Exact acknowledgment/readback status and native envelope lifetime:**
UNDECIDED (OSR-U1). This case requires neither a success DTO nor a particular
empty/error result after acknowledgment.

## OSR-003 — Original success and retained uncertainty are different facts

**Fixture:** F3. **Mapping:** UX-01, UX-06, REL-04, REL-10; Q-RES-02,
Q-RES-09. **Sources:** R1–R5, R8. **Layers/platforms:** L2/L3/L5,
ALL-MASTER. **Profiles:** N2, N4 lost response, N5 restart.

1. With original installation durably successful, let the observing caller lack
   its earlier reply. Retain F3's separate unresolved synthetic operation X.
2. Request original setup readback; then explicitly acknowledge only the original
   setup result's delivery and request readback again.
3. Restart through the supported still-active-role recovery and inspect setup
   and unresolved evidence independently.

**Exact invariants:** OSR-I1–I4. The original setup operation remains the original
setup operation, not X. X keeps its original actor, operation identity, EGP 73.00
synthetic attestation and unresolved recovery state. There is no new payment,
stock issue, ticket or purported resolution of X. A native outcome that remains
uncertain is not silently erased or relabeled by a read; authoritative recovery
of an already committed original result is not a new installation.
**Exact native uncertainty/readback/acknowledgment statuses:** UNDECIDED
(OSR-U1). Whether a native delivery envelope exists is not used as the oracle for
the underlying durable setup or pending business evidence.

## OSR-004 — Cancel only the waiting observer

**Fixtures:** F1 and F3. **Mapping:** UX-01, UX-06, REL-04; Q-DB-02,
Q-RES-09. **Sources:** R3–R5, R8. **Layers/platforms:** L2/L3/L5,
ALL-MASTER. **Profiles:** N2, N4 delayed completion.

1. Admit a separate authorized native catalog read of F1's sentinel SKU and keep
   that request outstanding using the supported fault-control boundary.
2. Begin original setup readback and establish that this observer is actually
   waiting. Cancel only its caller.
3. Allow the separate catalog request to finish; inspect durable setup and, for
   F3, X. A later independent original-setup observation is a new read, not a
   new installation.

**Exact invariants:** OSR-I1, I2, I4, I5. Cancellation is honored without fabricated
success; the installed original is neither rolled back nor acknowledged.
Canceling the observer does not cancel the separately owned catalog request.
Its permitted result still describes the sentinel SKU with 3 units. X, if present,
is unchanged. There are zero read-attributable business/setup/authority changes.
**Exact cancellation surface/wait policy:** UNDECIDED (OSR-U2/U3). No deadline,
exception type, admission queue or durable-write algorithm is prescribed. If a
supported waiting boundary cannot be established, report this variant unexercised;
an immediate native decline does not pass the waiting-cancellation case.

## OSR-005 — Contention does not substitute another native result

**Fixtures:** F1, F2 and F3. **Mapping:** UX-01, UX-02, REL-04;
Q-DB-02, Q-DB-05, Q-RES-02. **Sources:** R1–R4, R6, R8.
**Layers/platforms:** L2/L3/L5, ALL-MASTER. **Profiles:** N2, N4 concurrency.

1. Overlap one authorized native catalog read of the sentinel SKU with two
   original-setup observations. Repeat once after explicitly acknowledging only
   the original setup result's delivery.
2. Observe all outcomes and the independent durable state. No caller requests
   installation, business go-live or resolution of pending work.

**Exact invariants:** OSR-I1–I4, I6. Catalog and setup results are not exchanged
between callers. Any available original-setup result identifies the original
installation, not the catalog read, the second observer or X. Catalog data remains
the sentinel SKU/3 units; setup and ledger changes are zero. Go-live and X retain
their fixture states. No competing writer or unintended cancellation of another
call is introduced by the observations.
**Exact busy/ordering/availability status:** UNDECIDED (OSR-U1/U3). This is an
observable safety case, not a specified scheduler, priority or throughput test.

## OSR-006 — Shutdown is not evidence of absent setup

**Fixtures:** F1 and F2, each before and after explicit original-result delivery
acknowledgment. **Mapping:** UX-01, UX-04, REL-04, REL-07, REL-10;
Q-DB-02/04/05, Q-RES-09. **Sources:** R1–R8.
**Layers/platforms:** L2/L3/L5, ALL-MASTER; L6 for physical OS/device variants.
**Profiles:** N2, N5.

Exercise separately:
- **A. Native-owner close:** begin an original-setup observation, close its native
  owner, then attempt another observation through the supported boundary.
- **B. Intentional branch stop:** an authorized administrator explicitly stops
  branch hosting while an observation is outstanding; attempt readback afterward.
- **C. Unplanned loss:** process termination while readback is outstanding;
  separately, actual OS/device shutdown. Later recover the same still-authorized
  runtime through the supported startup/reopening action and observe again.

**Exact invariants:** OSR-I1–I4, I6. All read-attributable deltas are zero.
Do not infer a new go-live/retirement or an administrator's stop decision from a
closed readback result; the mapping of native-owner close itself is OSR-U4.
In B the administrator's intentional-stop fact persists and readback does not
restart hosting. In C no intentional-stop action has occurred; supported recovery
preserves epoch `1`, installed identity/checkpoints and the existing go-live fact.
No closed/unavailable observation is interpreted as permission to create an empty
branch or report a new installation. Graceful shutdown and crash recovery retain
the durable original under the qualified storage guarantees; actual hardware
durability remains separately unverified until exercised.
**Exact in-flight/closed readback disposition:** UNDECIDED (OSR-U2/U4).
Neither universal read-after-close success nor universal rejection is frozen.
