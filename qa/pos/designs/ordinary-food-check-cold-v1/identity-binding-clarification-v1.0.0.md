# Caller-owned line/portion identity binding — clarification required

**Version 1.0.0 · 6 November 2026 · FROZEN clarification record · NOT RUN.**
This is not an executable fixture revision. Base [cases.md](cases.md) and
[fixtures.json](fixtures.json), **v1.1.0**, remain unchanged and explicitly
unexecuted. No business scenario, amount, quantity, state or expected result is
added, removed or accepted by this record.

## Public constraint and original requirements

The reported caller-owned `Add` constraint is: **a quoted addition groups its
batch's portions into a line whose `lineId` must be one of that batch's portion
IDs**. An authoritative behavior-only public contract/version citation and its
cross-role identity semantics are still required. This record does not establish
that production implements either interpretation below.

The original [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
§2.1 gives new domain records canonical UUID identities with no reuse after
cancellation, restoration or migration. §2.2 gives records a `domainId`, trusted
tenant relationships and original operation/actor provenance. §4.4 distinguishes
line identities, logical portion slices with their original line identity,
portion-linked tasks/issues and preserved order/preparation relationships.

The original [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
§§5–6 requires separate per-quantity preparation/fulfillment/collection states,
exact quantity tracking, versioned authoritative transitions, original operation
retry and one ingredient issue per sent quantity. These rules do not permit
merging portions, losing line relationships or retagging earlier work merely to
make a creation request acceptable.

Neither those originals nor the reported membership constraint establishes
whether a line and a portion may use the same raw UUID as **distinct typed role
identities**, or whether raw `DomainId` equality denotes one domain identity.
The originals do not explicitly mandate a cross-type physical table layout or
explicitly authorize this alias. Absence of an express prohibition is not an
accepting cross-role identity contract.

## Exact non-injective candidate — not approved for execution

All suffixes below use the complete prefix `a60c0000-0000-4000-8000-` and twelve
decimal digits. For example, suffix 111 denotes
`a60c0000-0000-4000-8000-000000000111`.

| Profile | Frozen line role | Its unchanged portion roles | Candidate line UUID | Relationship substitution |
| --- | --- | --- | --- | --- |
| Restaurant | 111 | 121, 122 | 121 | Both portions' `line_id`: 111 → 121 |
| Restaurant | 112 | 123, 124 | 123 | Both portions' `line_id`: 112 → 123 |
| Café | 211 | 221, 222, 223 | 221 | All three portions' `line_id`: 211 → 221 |
| Café | 212 | 224, 225 | 224 | Both portions' `line_id`: 212 → 224 |

Every portion's own UUID would remain unchanged. Other identities, original
actor/result/task/issue links and all numeric/state inputs would remain unchanged.
This candidate satisfies the reported batch-membership rule but is **not an
injective raw UUID mapping**: line 111 and portion 121 both map to raw UUID 121,
and likewise for the other three rows.

Restaurant's six distinct frozen line/portion UUID values would become four;
Café's seven would become five. The required logical counts are still two line
roles and four/five portion roles, respectively, **only if** the contract makes
`(line, UUID)` and `(portion, UUID)` distinct, stable and unambiguously addressable.
Adding those role tags just in a runner cannot prove that public production
identities retain the distinction. Choosing another member portion merely moves
the collision; no injective raw UUID substitution can satisfy the membership
rule while retaining all frozen line/portion identities as distinct raw values.

## Required resolution before a runnable adjunct

Obtain a versioned behavior-only answer to these bounded identity questions:

1. Is a line an independently identified domain record, a stable grouping role
   keyed by a representative portion, or another explicitly defined public
   identity? Does equal raw UUID across line and portion denote distinct typed
   identities or one identity? State the applicable identity namespace/uniqueness
   contract; do not infer it from storage tables or UI labels.
2. If distinct typed roles with a shared UUID are permitted, can ordinary public
   creation/results and fresh authorized check views represent **both** the two
   line roles and every separate portion role/line relationship, retaining those
   role identities through the original cold cycle and permitted continuation?
   Original tasks/issues must still refer to their exact original portion role;
   quotes, counts, quantities, preparation/fulfillment and actors cannot change.
3. If the public contract requires globally distinct raw domain identities, what
   supported ordinary creation contract can supply the frozen independent line
   UUIDs? The reported membership restriction then needs a concrete public
   contract/source correction or requirements clarification, not direct storage
   seeding, a replacement service or silently merged identities.

An explicit compatible typed-role contract could justify a **new separately
versioned, independently frozen identity-only adjunct** using a fully stated
mapping. That adjunct must acknowledge changed raw UUID inputs and prove the
unchanged logical roles/relationships/oracles; it cannot relabel this unexecuted
v1.1.0 fixture as a behavioral PASS. Until the contract resolves the distinction,
the candidate above is **not approved**, and dependent binding remains
**CLARIFICATION REQUIRED / NOT RUN**, not a demonstrated behavioral FAIL or a
confirmed production defect.

The [extended-history adjunct](extended-history-v1.0.0.cases.md) does not resolve
this identity question; its supplier workload and unchanged base expectations
remain frozen. Central implementation/verification stays held. This record
contains requirements/public-identity analysis only, with no source inspection,
application execution, new business tests or broader workflow qualification.
