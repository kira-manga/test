# Employee-policy vocabulary correction — candidate v2

Status: **CANDIDATE; not frozen; no application tests run**. This is a public
vocabulary/specification correction. It makes no implementation defect finding
and preserves the immutable v1 and its actual results.

## Independent basis

[Original company policy §1](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md)
separates performing, requesting, approving and administering an action. §2
separates reading from exporting and restricts report/operational access by
scope. [Original domain blueprint §4.1](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
retains actions, allow/deny, bounds and report grants. These sources require
protected read behavior; they do **not** establish a literal `READ` verb or an
exhaustive verb-code list.

The explicitly assigned [public vocabulary](../../contracts/LOCAL-EMPLOYEE-POLICY-VOCABULARY.md)
supplies that data vocabulary: `PERFORM`, `REQUEST`, `APPROVE`, `ADMINISTER`,
`EXPORT`; `ORDER_READ` is the action, performed using `PERFORM`. It explicitly
places an unknown verb in a rejection fixture. This supports the narrow change
without deriving an oracle from application source or observed execution.

The existing authoring contract's final `ORDER_READ/READ` example contradicts
that explicit vocabulary. The included
[authoring-contract candidate](LOCAL-EMPLOYEE-POLICY-AUTHORING.md) changes only
that example to `ORDER_READ/PERFORM`; every other character and numeric
constraint is preserved. It does not authorize a new verb, read scope or role.

## Exact correction and preservation

The candidate changes the twelve `/permission/verb` occurrences listed in
[correction.json](correction.json), including the ORDER_READ DENY permission.
Every action, employee, scope, owner restriction, effect, subject, target, grant
ordering/count, limit, null value, revision and numeric derivation remains exact.
All 45 case groups / 174 named vectors and their original assertions remain.
Native authority, real persistence/local communication, original unknown-outcome
and recovery, rejected-operation side effects and physical acceptance obligations
are retained. Candidate metadata is v2 and all outcomes remain NOT RUN.

## Unsupported READ remains a negative input

Retain `ORDER_READ/READ` in `grant_invalid.unknown_verb_read`, separately from the
original `UNKNOWN_SYNTHETIC_ACTION/PERFORM` fixture. It is a required named subrun
of the existing EPA-C05/unknown_permission and EPA-P02/unknown_permission vectors,
not a replacement vector or valid policy. Replace only the corrected order-read
permission of replacement_policy. Expect safe rejection with no eligible review,
approval, activation or extra authority, and preserve the existing protected
baseline and legitimate audit/history/throttle exceptions. Never coerce `READ`
into `PERFORM` during wiring. Unsupported input representation at a genuine
boundary must be disclosed as NOT RUN/BLOCKED; it is not proof of native rejection
and does not authorize a new parser or procedure.

The candidate is ready for specification review and separate freezing. Neither
this rationale nor its structure/integrity checks establish any behavioral pass.
