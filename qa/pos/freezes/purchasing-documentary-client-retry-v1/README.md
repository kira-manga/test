# Purchasing documentary client retry v1

Frozen additive cases: [cases.md](cases.md), with original input references in
[fixtures.json](fixtures.json). **All cases and variants are NOT_RUN.**

This small suite covers a reviewed completion retry for an already begun,
fully transferred supplemental original. The refused completion and exact body
stay immutable. Explicit review saves a newly generated canonical operation
identity, revised exact body and predecessor relationship as observable durable
client output before submission. Save, restart, recovery, reauthentication and
reconnect never submit it automatically; submission is a separate explicit action.

The generated identity is opaque output. Test its format, inequality and durable
stability, without prescribing a fixed value, generator, runtime API or production
test hook. A reviewed retry step is distinct from the supplemental document.

The assigned [DI2-v2 behavior](../purchasing-documentary-intake-v2/proposed-contract-v2.md),
[cases](../purchasing-documentary-intake-v2/cases-v2.md) and
[fixtures](../purchasing-documentary-intake-v2/fixtures-v2.json) remain unchanged,
including their fixed step-901 corrected-completion inputs. This suite supplements
those protocol cases; it does not replace them or assert their execution.

Freeze inputs/assertions before execution. Record actual tested revisions, bindings,
results and gaps; distinguish NOT_RUN, BLOCKED, FAIL and PASS. Corrections require a
separate version/rationale and preserved earlier expectations/results. Required
non-device integration and the separate native/owner campaign retain the two owner
verification directives. Central work remains held.
