# Local FOOD commercial-line and portion identity

**Version 1.0.0 · Contract clarification for #28/#51/#59 · No execution claim.**

This supplements the original [domain blueprint](../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
§§2.1–2.2 and 4.4, [operational specification](../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
§§5–6, [guarded Add](LOCAL-FOOD-GUARDED-ADD.md) and
[quoted Add](LOCAL-FOOD-ROUTE-FREE-ADD.md).

## Identity and creation

In this local FOOD contract, a commercial line is a stable grouping role for
compatible portions selected together. Within its order, its effective key is
the portion selection's explicit `lineId`, or that selection's `portionId` when
`lineId` is omitted. The key is the raw UUID of one member portion, the **anchor**.
The group has no independently allocated line-record identity. Equal raw
`lineId`/`portionId` names that anchor UUID; the field roles distinguish the
commercial group from the individual portion. This does not permit two
independent domain records to reuse a UUID.

Every portion retains its own distinct, stable record identity, exact configured
quantity, original line relationship and separate preparation/fulfillment state.
The original UUID generation and non-reuse rules continue to apply. Grouping
does not merge portions, their price memberships, kitchen tasks or ingredient
issues.

A nonempty Create or Add must include each group's anchor among that same new
batch's distinct portion IDs. Group members share the existing compatible item,
recipe/version, choice, modifier set, per-serving quantity and item/seat notes.
The anchor may omit `lineId` or name itself explicitly; other members name the
anchor. Preserve that raw omission/presence in the saved canonical request.
An empty draft has no line or portion. Addition remains subject to the existing
selection bounds and current Master authority.

For example, two distinct portion UUIDs `P1` and `P2` with effective key `P1`
represent one commercial group and two portion records. `P1` remains individually
addressable as a portion; the group key allocates no third record identity.

## Reads and continuation

- Successful Add identifies the exact added portions in original input order
  and the recorded order revision. Their line relationships are the original
  selection relationships; the result does not allocate separate line records.
- Fresh authorized check detail exposes each portion's own ID and original
  optional `lineId`. The same effective-key rule reconstructs commercial groups.
  Complete retained members establish group and portion counts separately;
  a partial page cannot establish a complete group or whole-order line count.
- Cancelling the anchor retains its portion identity and original line key.
  It does not elect another anchor, retag its peers or remove their original
  relationships. Original quotes, tasks and issues remain linked to their exact
  original portions; cancellation still obeys its separate state/stock/charge rules.
- Further Add uses new portion identities and an anchor from its own new batch.
  It creates a new group even for the same configured item. It cannot append to
  an earlier group by reusing its anchor or reuse a cancelled portion ID.
- Retry, lost-response recovery and reopening retain the exact original actor,
  operation, canonical selection, raw IDs and grouping relationships. They
  recover the original result without allocating, rekeying or repeating work.
  Current authorization and genuine retained evidence still govern disclosure.

The [frozen ordinary-check identities and candidate substitutions](../designs/ordinary-food-check-cold-v1/identity-binding-clarification-v1.0.0.md)
remain unchanged and unapproved. Any compatible identity binding requires a
separately versioned independent adjunct that states its changed raw inputs and
preserved logical roles/relationships. This clarification supplies no workflow
PASS, fixture substitution approval or broader identity redesign.
