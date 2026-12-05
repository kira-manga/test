# Cost-free unpriced arrival: direct workflow behavior

This is the behavior contract for the additive qualified-arrival workflow under
[#52](https://github.com/ukkera/kmp-apps/issues/52), not an implementation or test
result. Existing v1 requests, records and unavailable policy gates remain unchanged.
Sources: purchasing/receiving requirements §§2–4, 6, 8–9; company policies §1;
domain/contract blueprint §§4.2, 5, 7–8; the frozen QAM matching contract.

## Physical meaning

- **Record** retains an explicitly observed supplier delivery, its exact product,
  quantity/unit, warehouse and custody identities, and observed disposition.
  Uninspected goods are `UNINSPECTED_HELD`; an explicit passed observation may be
  `PASSED_HELD`, a physically retained rejection `REJECTED_HELD`, and refusal at
  the door `REFUSED`. No default inspection success is inferred.
- **Qualify** appends missing identification/inspection observations to a held
  portion. Existing known lot, expiry and serial facts cannot be changed. An
  explicit successful inspection moves an eligible held portion to `PASSED_HELD`;
  identification alone does not imply passed inspection. A rejected portion is
  not silently rehabilitated. Splitting alone is not a new observation.
- **Reject** changes an eligible uninspected/passed held portion to
  `REJECTED_HELD`. It does not remove physically retained goods.
- **Dispatch** changes a rejected held portion to `DISPATCHED` only for the exact
  original supplier recipient. Refused/dispatched portions cannot be dispatched
  again. The original observations remain in history.
- Partial operations preserve the untouched remainder and create explicit new
  source/custody identities for the selected portion. Quantities are conserved
  across the entire original line, including refused/dispatched portions. Serial
  units are indivisible; known tracking metadata and source ancestry remain exact.
- All four actions remain `UNPRICED_UNRESOLVED`. They do not create sellable stock,
  valuation, invoice, payable, payment, cash movement or PO receipt allocation.
  Subsequent financial/stock acceptance is a separate authorized workflow.

## Authorization and original evidence

- Each action selects one complete signed purchasing rule for that exact action,
  publication and branch. No fallback rule, merged selectors or inferred category
  membership grants permission. Every actual supplier/SKU/product/catalog and
  warehouse selection is reloaded from its genuine current source.
- Direct execution requires actual current Master `INVENTORY_ADJUST/PERFORM`
  authorization for the independently normalized operation and original requester.
  Its employee-policy revision is selected from an authorized prior read and must
  still agree at execution. Client-supplied state never replaces Master checks.
- Separate/NamedSelf approval routes remain required broader scope, but direct
  authorization cannot satisfy them. They remain refused until their genuine
  approval-consumption and original-history integration is available.
- Select retention class/revision explicitly, including with zero optional files.
  Required documents must be present; every selected original, even an optional
  one, must match its exact ordered operation-bound manifest, supplier/scope,
  media/purpose, bytes and current original history. A supplemental original also
  needs its genuine parent/head membership. Hash agreement alone is not authority.
- Immutable action-bound evidence-use/retention records commit atomically with
  the custody outcome, result, audit and outbox. Retention is anchored to the
  selected authenticated policy/class and exact originals; it grants no disposal
  route. Refusal/uncertainty never deletes or newly qualifies captured originals.
- A legitimate source generation zero is an exact coordinate, not an absent row
  or fabricated generation one. Persisted custody/result revisions remain distinct.

## Consistency and verification boundaries

Permanent delivery/line/source/custody/serial/lot interlocks must cover both arrival
versions and ordinary receiving. No identity can be double-used across profiles.
Retry uses the unchanged operation, actor and normalized content: recover the one
original durable result, or refuse conflict. Earlier committed results are not
rewritten after revocation. New actions still need current Master authorization.
Restart requires the actual original source/history and coherent persisted effects;
present-day rows, supplied proofs or a matcher agreement cannot manufacture them.

Required non-device production integration remains separate from bounded pure
tests. Emulator/simulator/physical execution is tracked in #63; owner acceptance in
#61. All unexecuted lanes remain unverified. Central work stays held.
