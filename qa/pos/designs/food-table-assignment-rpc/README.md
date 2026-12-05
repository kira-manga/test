# Protected table-assignment RPC — frozen specification v1

Freeze: `FTA-RPC-v1`, 4 November 2026. Status: **FROZEN; all cases NOT RUN**.

This requirements-derived specification covers the bounded existing DINE_IN
assignment workflow attached to the local Master by `FOOD_TABLE_ASSIGNMENTS`:
own-check list/detail and typed binding, protected floor/table reads, explicit
assignment/movement, and Stage → review → Submit → exact-original recovery →
validated durable remembrance → application acknowledgement.

The fixed version-1 procedures are `pos.food-table-assignment.read`,
`pos.food-table-assignment.execute` and `pos.food-table-assignment.lookup`.
Connection/procedure selection establishes the profile. A request is never an
employee grant. Draft/Add, reference editing, kitchen, payment, handoff, directory
administration, occupancy, seats and split/merge are excluded from this profile.
This specification adds no table exclusivity, payment eligibility or legal rule.

- [cases.md](cases.md) freezes 3 supporting checks and 12 whole cases, their
  variants, actions, source/scenario/gate mappings and exact semantic outcomes.
- [fixtures.json](fixtures.json) contains synthetic semantic data and shared
  before/after assertions. It is not an order, command, signed history or saved
  journal serialization.
- [runtime-bindings.md](runtime-bindings.md) lists missing independent bindings.
- [source-manifest.json](source-manifest.json) lists the permitted requirements
  used and the coverage boundary.

Supporting pure/controlled checks cannot qualify genuine database, native
history, current-authority races, durable client journals or admitted RPC. Whole
cases require actual production services/storage/communication with independent
read-back. A complete binding and actual run are required for each result. These
attachment cases do not replace or claim execution of the existing whole FTA-v1
native/persistence/RPC cases tracked in #59.

The implementation attachments are associated with #29/#49/#50, parent #6;
genuine non-device native/persistence/RPC qualification remains #59. Platform
execution remains #63 and owner acceptance #61 under
`requirements/OWNER-DEVICE-VERIFICATION.md`. Missing implementation, required
non-device automation or upstream capability cannot be relabeled device testing.
Central implementation and verification remain held.

Keep v1 inputs and expectations intact. A requirements correction needs a new
version, independent rationale and retention of v1. Bindings may supply existing
names, bytes and production adapters; they may not invent expected results from
current code, add a nullable legacy reference, relax authority/history checks or
substitute accepting defaults. No build, test or runtime execution accompanies
this freeze.
