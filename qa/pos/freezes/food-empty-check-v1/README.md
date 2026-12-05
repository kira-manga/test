# Empty food check — independent acceptance design v1

Specification status: **FROZEN v1** once `freeze.json` is present and validates.
Execution status: **NOT_RUN** for every case, layer, platform and fault variant.
No application, production service or test execution is included.

The originals require guarded order creation/editing, owner-private drafts,
local draft checkpoints and recovery. They do **not** explicitly require an
empty check to be persisted before menu selection or specify its creation UI.
The SFC freeze supplies an existing empty, unpaid/unlocked order at revision
`7` as a precondition; it starts with opening that order's menu editor. It does
not supply a creation journey or require seven preparatory edits (OPER §12 line
320; POLICY §8 line 148; SFC fixtures lines 262–270; SFC cases lines 79–101).

The [assigned public contract](public-contract.md) makes explicitly confirmed
empty-check creation a chosen workflow for this increment. An authorized
employee selects dine-in, counter or takeaway, a nonblank exact service label
and optional seat note. The current Master creates one durable owner-scoped,
unpaid/unlocked/unsent check with no portions/quotes/payable, ingredient/task or
collection/payment/drawer effects. Opening/refreshing a form cannot submit;
original-operation duplicate/recovery preserves at most one original check.

[Seven cases](cases.md) freeze these firm assertions and a fresh authorized
first-menu save. Newly created checks use their actual observed current identity
and revision. The separate existing SFC fixture retains its exact order ID and
revision `7`; no normal creation result is forced to match it.
[crosswalk.md](crosswalk.md) distinguishes original requirements, chosen contract
and frozen fixture assertions. [fixtures.json](fixtures.json) defines synthetic
inputs and exact equality/checkpoint rules; [source-manifest.json](source-manifest.json)
pins their requirement inputs. The freeze hashes those six specification files.

Current UI, request schemas, durable projections, activation and fault controls
remain `UNBOUND` as listed in cases. No storage/wire layout, revision increment,
managed occupancy or cancellation pricing is invented. Bind actual production
paths without altering the frozen meaning; unavailable bindings remain blocked
and unrun. A correction requires a separately versioned design, preserving v1.

The earlier quantity proposal and seven SFC cases remain unchanged. Local-only
isolation/attribution and document-integrity checks are outside the specification
freeze in `local-provenance.json` and `document-verification.json`.
