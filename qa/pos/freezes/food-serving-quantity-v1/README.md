# Editable menu quantity two — requirements v1

Status: **FROZEN / NOT_RUN**. This is an additive requirements specification,
not an implementation design, application test result or readiness claim.

Fresh explicit confirmation must save **one commercial line with quantity `2`**,
the original order/product/variant/option identities, exact line item note
`no salt / بدون ملح`, and exact line seat note `Seat 02 / المقعد 02`.
A seat note stored only on the order header is not a substitute. With the original
source the payable is `22000`; with the compatible freshly activated source it is
`28000` minor EGP. Opening, refreshing or restoring the editor submits nothing.

A direct entry of `2` and an explicit synthetic `1 → 2` edit are both specified.
The synthetic starting `1` is not a claim about the application's default.
Likewise, the supplied recipe output `1 burger` is a fixture, not an integer-only
food rule. Commercial lines, selected physical quantities, logical slices and
station work are distinct. No grouped-row scheme, per-serving commercial-line
scheme, table layout, API signature or numeric revision increment is required.

Preparation and cancellation must conserve selected quantities and their
original issue/allocation/value history. The original recipe issues `2 bread /
300 g meat / 2 cheese` for two burgers; a verified unstarted single quantity
reverses its original `1 / 150 g / 1`, even after the current recipe changes.
Started or unknown work cannot be automatically restocked. Post-cancellation and
post-send charge amounts are **UNBOUND**; no `11000`, `33000` or automatic refund
is inferred from a physical quantity change.

- [cases.md](cases.md): stable cases, actions, exact oracles, variants and gaps.
- [crosswalk.md](crosswalk.md): original scenarios/gates and exact source citations.
- [fixtures.json](fixtures.json): synthetic facts, identities, arithmetic and statuses.
- [source-manifest.json](source-manifest.json): hashed requirement inputs and mapping.
- [freeze.json](freeze.json): SHA-256 manifest for these five specification files.

The SHA-256 of the exact `freeze.json` bytes is the freeze identifier; the manifest
does not hash itself. A correction needs a separately derived version and rationale
while retaining v1. Earlier proposals and assigned frozen expectations are not
changed or replaced by this finalization.

All whole cases, named variants and platform/network/failure matrix cells are
**NOT_RUN**. Current UI/command/readback/fault bindings remain unresolved. An
unbound required observation blocks its assertion and a whole-case PASS; partial
checks never qualify a complete case. Actual protected same-device/LAN services,
durable Master storage and installed-app paths are required, not stand-ins.
Unexecuted physical devices, native drivers and hardware remain unverified.
Central implementation and verification remain deferred pending owner testing and
separate explicit authorization. This narrow design does not complete an original
scenario, the 141-scenario inventory or the full restaurant rehearsal.
