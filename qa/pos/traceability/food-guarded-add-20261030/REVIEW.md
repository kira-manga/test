# Guarded FOOD Add review

Separate source review accepted the guarded Add increment and its saved-profile
validation: current ACTIVITY_PROTECTED_ADD requires form2; supported legacy Add
requires form1. Canonical bytes, owner, digest and original operation identity stay
unchanged. Strict renderer checks distinguish committed envelope from the typed
food.order.added result and reject foreign/malformed follow-up details.

The frozen harness was reviewed against food-guarded-add-v1: six exact wire goldens,
W-01–W-14 malformed vectors, original reconstruction, preview amounts and result
identity/state mutations. Controlled endpoint/journal and renderer inputs are
bounded client tests, not actual Master/persistence/RPC evidence. GFA-002's
nondefault optional fixture has no valid commercial anchor in its batch; its slice
uses public DTO serialization only, not accepting command normalization. The
independent specification clarification preserves the frozen literal and existing
normalizer bounds.

An actual initial test failure exposed text-only quantity validation: decimal 1.25
did not equal the recipe display string 1.250000 at scale6. The production
selection parser was corrected to compare exact Quantity at the declared recipe
unit and scale. No input, expected 3125-minor preview, precision rule or frozen
assertion was weakened. The correction's separate review and final execution
outcome are recorded in the accompanying results.
