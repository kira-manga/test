# Additive matrix fixture-coordinate note 0.3.1

UNFROZEN HASH-SEALED REPRESENTATION NOTE; NOT RUN. This note supplies only exact
synthetic constructor coordinates for the existing standalone v0.3 input/shape/
action-hint table. It changes no retained bytes, cases, expected outcomes, quantity
or ISO label and adds zero operations. Review/freeze this note separately before
wiring its additional coordinates; the matrix's original frozen case set stays
unchanged. No new case or oracle is introduced.

## Exact quantity coordinates

The declared public Quantity value takes unitId: DomainId, scaled: Long and
scale: Int (0–9), and represents scaled / 10^scale. Independently chosen inputs:

- unitId = `75400000-0000-4000-8000-000000000001` (opaque synthetic DomainId).
- scaled = `100`; scale = `2`; exact represented quantity = `100 / 10^2 = 1`.

Apply this representation only to the existing HOT_CURRENT, PASS_CURRENT and
HOT_RENEWED_CURRENT task input quantities, each still literally 1 in the retained
fixture. It does not add taskId/numeric quantity to the Station command. This ID
is not a declared PORTION UOM, stock conversion, production unit, permitted scale/
rounding rule or currency scale. Those semantic bindings remain unverified.

## Exact independent monotonic coordinates

The declared public monotonic coordinate takes bootId: DomainId and nonnegative
elapsedMillis; there is no automatic wall-time conversion. Independently chosen:

- bootId = `76400000-0000-4000-8000-000000000001` (opaque synthetic identity).
- observation elapsedMillis = `40000`.
- access-expiry elapsedMillis = `120000`.
- work-expiry elapsedMillis = `240000`.

All are finite/nonnegative. They share the same synthetic boot ID and have the
numerical relation 40000 < 120000 < 240000 only for constructor/display input
consistency. They are not a sample of an actual boot or clock, a mapping from an
epoch, an expiry-policy interpretation or a current-authentication assertion.

Every original label remains unchanged for all five display-session inputs:
observationTime `2026-10-29T12:00:00Z`, accessExpiry `2026-10-29T13:00:00Z`,
workExpiry `2026-10-29T20:00:00Z`. The JSON note explicitly records all links without
converting those ISO times. Each matrix row independently evaluates its exact
inputs; no boot, login, renewal, read, stage, submit, lookup or acknowledgment is
performed to introduce these values. Real UOM/expiry/clock/current-session/device/
policy/Master semantics remain unverified and need separate genuine evidence.

## Preservation and authority limits

Retained MATRIX-SPEC/FIXTURES/ASSIGNMENT-ACTION-MATRIX/MATRIX-MANIFEST.v0.3 pins are
listed in the companion JSON. The 24 permission/context rows, 9 prior-state rows,
12 common assertions and all zero-operation windows are unchanged. The note is
valid only for separately reviewed bounded constructor/input wiring, not a new
authority factory, production auth/admission, business acceptance, observer or
native/owner evidence. The original v0.1/v0.2 and broader v0.3 candidates remain
unchanged; missing UOM/expiry/current-auth semantics never become PASS from these
constructor coordinates.
