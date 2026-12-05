# Ordinary cold FOOD check — anchor-group identity adjunct

**Version 1.0.0 · 6 November 2026 · FROZEN identity-only input variant · NOT RUN.**
Variant `OFC-COLD-ANCHOR-GROUP-1` applies to the unchanged cases **OFC-COLD-101–108**
in [cases.md](cases.md) and [fixtures.json](fixtures.json), both version 1.1.0.
The small [identity input overlay](identity-only-v1.0.0.fixtures.json) is separately
frozen. It supplies no workflow PASS, production binding or execution evidence.

## Bounded conclusion and sources

[LOCAL-FOOD-LINE-IDENTITY.md, version 1.0.0](../../contracts/LOCAL-FOOD-LINE-IDENTITY.md),
“Identity and creation” and “Reads and continuation”, permits this new variant:
a commercial line is a **grouping role**, keyed by a member portion's anchor UUID;
it is not an independently allocated line record. Every portion remains its own
distinct record with its exact quantity, state, price membership and history.
The original [domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
§§2.1–2.2/4.4 and [operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
§§5–6 still require genuine record uniqueness, original relationships, exact
quantities and authoritative transitions/recovery. The [V3 amount contract](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE-V3.md),
“Business boundary” and “Compatible protected read”, preserves saved prices,
complete source history and ordinary uncollected prepared-work obligations.

The new role interpretation preserves the logical graph: two commercial groups
and four Restaurant/five Café portion records. It **does not preserve the original
six/seven disjoint raw line-plus-portion UUID values**. The old line-key values
change in this new input variant. The original v1.1.0 files and the
[earlier candidate/clarification](identity-binding-clarification-v1.0.0.md) remain
unchanged and unapproved; this adjunct does not accept their interpretation as
distinct line and portion records sharing a UUID. It does not rename that
candidate as an executed fixture or approve its use against the original version.

## Exact changed raw inputs and preserved roles

All suffixes use `a60c0000-0000-4000-8000-` followed by twelve decimal digits;
121 therefore means `a60c0000-0000-4000-8000-000000000121`.

| Profile/group label from base | New raw effective group key | Unchanged distinct portion record IDs | Changed raw `lineId` relationships |
| --- | --- | --- | --- |
| Restaurant burger 111 | 121 | 121, 122 | Each member: 111 → 121 |
| Restaurant tea 112 | 123 | 123, 124 | Each member: 112 → 123 |
| Café latte 211 | 221 | 221, 222, 223 | Each member: 211 → 221 |
| Café toast 212 | 224 | 224, 225 | Each member: 212 → 224 |

The same replacement changes each base `lines[].id` **group-key input/observation**
in this variant. The base numeric/group metadata is retained by reference;
no independent record is allocated for either the old group label or a second
record at the anchor UUID. Every original `portions[].id`, task/issue reference,
actor and operation identity stays unchanged. The member-to-group partition is
identical: no portion moves between groups, merges with its anchor or loses its
separate preparation/fulfillment state. This is a non-injective mapping if projected
onto old raw group-plus-record UUIDs; it is not preservation of disjoint record IDs.

Every anchor and peer in this variant supplies an **explicit** `lineId` equal to
the anchor UUID. The anchor's `portionId` equals that UUID; peers retain their own
UUIDs. No anchor omits `lineId`. Saved canonical requests and fresh detail must
retain this explicit presence, not normalize an anchor to omission during retry.
A field role distinguishes a group key from a portion ID; it creates no extra
domain record. Every group's anchor is included among that same Create/Add
batch's distinct portions. All members retain the base compatible product,
recipe/version, choices/modifiers, per-serving quantity and item/seat notes.

## Continuation identity inputs, not changed workloads

The following new raw portion lists bind previously unspecified generated
append-portion identities. Each listed portion has exact serving quantity 1 and
explicit `lineId` equal to the first listed UUID. Existing operation, check,
owner/table IDs and expected-revision bindings remain those in the base fixture.
A new commercial group key already specified by the base is kept as that group's
raw key and becomes the UUID of its new anchor portion; it never allocates an
independent line record. These are explicit new per-portion creation inputs,
not substitution approval for a prior executed request.

| Base case/context | Group anchor | Restaurant ordered new portions | Café ordered new portions |
| --- | --- | --- | --- |
| 102 target last edit | 402 | 402 | 402 |
| 102 unrelated other-owner order | 405 | 405, 500405 | 405, 500405 |
| 103 ADD / EDIT starting batch | 414 | 414, 500414, 500415 | 414, 500414 |
| 104 original ADD / 108 original recovery | 422 | 422, 500422, 500423 | 422, 500422 |
| 105 denied fresh one-portion append | 5431 | 5431 | 5431 |
| 106 first candidate | 443 | 443 | 443 |
| 106 second candidate | 444 | 444, 500444 | 444, 500444 |

For 105, group/portion anchor 5431 is an explicit new identity input because the
base gives no new-line/portion UUID. It is distinct from operation 431 and every
prior record. The 107 dependent mutation, where applicable, uses the unchanged
already-defined base continuation request with its listed identity binding;
this adjunct invents no extra procedure, permission or history-fault request.

For 104's changed-quantity retry under the same original operation ID, use the
same original prefix plus exactly one new distinct portion: Restaurant
`422, 500422, 500423, 500424` (quantity 4); Café
`422, 500422, 500423` (quantity 3). This changes the canonical payload and retains
the frozen **OPERATION_PAYLOAD_MISMATCH/no-effect** expectation. Original lookup,
identical retries twice and 108's recovery keep the exact original ordered list,
explicit line fields, actor, operation, prices, revision and canonical request.
No fresh ID, rekeying, extra group or independent work is created by retry.

Further Add always uses its listed new anchor from its own new batch, even for
tea/latte already on the check. It never appends to seed anchors 123/221, reuses a
cancelled portion or collapses the new group into a previous same-product group.
The two 106 candidate batches have disjoint fresh portion IDs. One wins; the
loser retains the frozen REVISION_CONFLICT/no-partial-line/no-effect outcome.

## Unchanged assertions and identity observation

Every base quantity, amount, line/group count, per-portion quantity and state,
price/recipe snapshot, stock/task/issue count, actor, authority/access rule,
rejection, cold-close requirement, fault/recovery result, layer and platform
variant remains authoritative. References in the overlay point to the base
values; none is recalculated from production. In particular:

- Complete seed membership yields exactly 2 groups and 4/5 separate portions;
  Restaurant total/payable is 4/30000 and Café 5/36000. Initial issued portions/
  tasks remain 3/3 and 5/5 respectively. All retained individual states remain.
- 103 ADD creates exactly one new group with 3/2 distinct unsent portions, giving
  3 groups and quantity 7, payable 39000/52000. 103 EDIT reduces only that group's
  wholly unsent/unpaid active quantity to 2/1, giving 3 groups and quantity 6,
  payable 36000/44000. It does not edit any original issued/started portion.
- The existing 103 EDIT input names group 414 and its frozen new quantity; this
  adjunct adds no cancellation-selector field or different business operation.
  Original quantity identities/line keys and quoted history remain retained.
  If a permitted quantity reduction cancels the anchor, its ID and original
  explicit line key 414 remain: peers retain 414 and no replacement anchor is
  elected. Cancellation never merges portions or changes tasks/issues/money
  beyond the original separately authorized rules. Newly specified raw selector
  variants require their own freeze before execution; no implicit substitution.
- 102's immediate/unrelated timings, 104/108 original-result recovery, 105 current
  denials/read retention, 106 both serial orders/race and 107 required history
  faults retain every unchanged base assertion. Neither group reconstruction nor
  shared raw role keys can turn missing/contradictory quantity/history into success.

Before any cold cycle, assert the new variant's exact seed raw IDs, explicit
member relationships and complete counts through real authorized observations.
After the cycle, compare against that same new seed, not against rewritten old
results. Fresh detail must expose each individual `portionId` and its original
optional line field. Group reconstruction uses the public effective-key rule and
complete retained membership; a partial page or a runner-only role tag proves
neither group count nor source custody. Successful Add's actual added portion IDs
match the listed input order; the result invents no separate line-record ID.

Original quote/task/issue allocations remain linked to their exact original
portions. When V3 is used, grouping cannot remove ordinary unpaid prepared/served
amounts or override unavailable states/source refusal; existing older versions
remain unchanged. No new stock, reservation, restoration, collection, refund or
payment authority follows from this identity interpretation.

## Freeze and remaining gaps

This adjunct establishes a compatible **identity-only new-input interpretation**,
not that the frozen original raw fixture can be executed unchanged. It does not
resolve separate catalogue/workload questions or approve substituting products,
recipes, quantities, prices, creation history, native storage/transport, or the
cold-cycle workload. Those questions remain separately unresolved. If genuine
public creation/results/detail cannot expose this exact role graph and canonical
selection, record this variant's binding as blocked; do not merge/retag portions,
revise frozen expected counts, use direct storage seeding or invent another API.

All base cases with variant `OFC-COLD-ANCHOR-GROUP-1` remain **NOT RUN**. Supporting
identity reasoning does not satisfy required non-device production integration;
native/device and owner acceptance remain separate. Retain originals and this
version before any correction or new raw-input variant. Central work remains held.
