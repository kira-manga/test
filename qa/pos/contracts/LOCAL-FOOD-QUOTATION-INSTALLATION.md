# Quotation installation discovery and form3 selection

Additive public contract for local #28/#6. This clarifies
[route-free Add](LOCAL-FOOD-ROUTE-FREE-ADD.md) without rewriting existing formats,
frozen requirements or historical expected results. No implementation pass is claimed.

## Read-only installation discovery

- Read key `sales.food.quotation.profile`, version1. Its request is exactly the
  canonical empty JSON object `{}`; unknown fields and noncanonical input refuse.
- Result is exactly one mandatory Boolean `installed`, for example
  `{"installed":true}` or `{"installed":false}`. No default, string Boolean,
  missing field or unknown field is accepted. The bounded codec ceiling is2,048
  UTF-8 bytes; malformed/invalid Unicode fails rather than implying support.
- The actual Master exposes `installed:true` only when its quotation Add writer,
  exact schemas and complete current/original/native custody are installed
  together. It uses the current authenticated/admitted Master read boundary.
  It requires the existing protected `CATALOG_READ/PERFORM` permission used by the
  FOOD menu; the response grants no employee permission, activity or physical
  execution. No inventory permission is required. Absence of the read or
  `installed:false` does not authorize form3.
- Failed/corrupt/I/O/uncertain discovery is not an available default. An absent
  profile leaves new quotation saving unavailable; it does not invalidate saved
  operations or change their identity/bytes.

## New operation selection and compatible continuation

The current FOOD menu's Add form uses version3 only when the above read is
explicitly installed and returns true, normalized FOOD support is installed,
and the caller's current protected UI action is available. The Master still
independently checks its authoritative permission/session/activity and order state.
Old installations continue exposing version2 for their existing strict routed Add;
preview success never selects form3. New form3 staging refuses if support changed
or is unavailable; it must not fall back to form2 or the legacy command.

Form3 retains the concrete Add fields and input order. Its normalized stock-v2
payload has discriminator `ACTIVITY_PROTECTED_QUOTED_ADD` and the mandatory nested
`request` containing the unchanged concrete Add request. No caller-supplied price,
recipe snapshot, route, permission or activity certificate is added.

The existing advisory preview accepts this same Add form3 selection. Preview
neither stages an operation nor grants quotation installation or physical support.
Legacy Create previews remain form1, and Add forms1/2 retain their existing behavior;
other action/version pairs are not made valid by the additive form.

Once staged, every continuation/retry/restart reconstructs the exact saved request
and form3 identity, without profile lookup, repricing, new IDs or downgrade. Old
form1/form2 originals retain their exact command/payload/version and legacy recovery.
Profile loss alone never means an old operation was cancelled, undone or failed.

## Verification boundary

Independently specify profile parsing/selection/continuation and the actual atomic
business workflows. Codec and UI contract tests are not Master/native/persistence/
RPC qualification. Unrun or unbound cases remain explicit; manual acceptance is
separate and central implementation/verification remain held.
