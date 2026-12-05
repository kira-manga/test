# FOOD current unpaid payable — frozen requirements v1

Frozen 31 October 2026. Every case is **NOT_RUN**. **UNBOUND** identifies a
public-contract or fixture binding that has not been supplied; it is not a pass.

This version specifies an explicit current unpaid payable on the FOOD owner's
check for the complete order. Correcting never-sent, unpaid draft quantities
recomputes that amount while retaining immutable quotations and original price
batches. These are separate observable amounts; an original quotation total
cannot stand in for the current payable.

The fixed monetary example uses final payable amounts in minor EGP, with no
discounts, additional tax or charges:

| Committed state | Preserved original quotation economics (minor EGP) | Current unpaid payable (minor EGP) |
| --- | --- | --- |
| Two servings at 11,000 each | First batch: 22,000 | 22,000 |
| One serving cancelled, never sent and unpaid | First batch: 22,000 | 11,000 |
| Current catalog price becomes 14,000; no new Add | First batch: 22,000 | 11,000 |
| A later Add saves two new servings at 14,000 each | First batch: 22,000; second batch: 28,000 | 39,000 |

The two historical contributions sum to 50,000 minor EGP. That arithmetic does
not define a new public aggregate field or change the 39,000 current payable.
Pagination must not truncate either the whole-order economic calculation or
the verification of its contributing original facts.

## Requirement sources

| Reference | Source and applicable sections |
| --- | --- |
| R1 | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory test-design separation/verification obligations |
| R2 | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), revision 1.2: §2 ownership; §3 saved prices; §5 separate dimensions and versioned transitions; §7 “Wrong order entered, not sent” and distinct exception rows; §§9–10 money, exact calculations and payable; §11 bounded pagination; §12 atomic command effects |
| R3 | [Durable route-free FOOD Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md), “Authentic capture and durable representation”, “Original ownership and reads”, “Later physical ingress” and “Verification obligations” |
| R4 | [FOOD quotation wire types](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md), “Immutable quotation” and “Proposed quotation storage” |

[The original manifest](../../requirements/original-manifest.json) identifies the
original archive. The named original scenarios above are the available scenario
references. Original acceptance-register numbers and additional engineering-gate
IDs have not been bound in this version; none are invented.

## Execution and unresolved bindings

[cases.md](cases.md) freezes the fixture relationships, amounts, actions and
observable expectations. Required layers are the real owner-facing workflow and
production Master/persistence/local-RPC integration. Domain-only checks cannot
complete these cases. Windows, macOS, Android, iPhone and iPad, local offline
operation, supported client communication, and Arabic/English presentation remain
NOT_RUN until actual evidence identifies each exercised variant.

The following remain UNBOUND:

- The existing owner-check operation and exact representation/name of the new
  current-payable observation, its currency encoding, version compatibility,
  supported pagination inputs and cancelled-order read behavior. This version
  creates no proposed field names, wire defaults or serialization order.
- Authentic synthetic catalog/recipe/price publication custody, provisioned
  authority, production storage/RPC fixtures, fault injection and the execution
  revision. Valid fixture signatures alone do not establish original custody.
- The explicit monetary bound used by the current-payable contract and any
  admission rule for differently denominated new quotations. No machine integer
  limit, currency conversion or mixed-currency policy is assumed.
- Current-money presentation after sent cancellation, a waiver/refund, collection
  locking, partial payment, paid state or unknown payment. These require their own
  observable charge/settlement contracts. They cannot inherit the never-sent unpaid
  draft rule.

Binding must preserve every known expectation. A requirement correction needs a
separate frozen version and rationale, retaining this version and its results.
No implementation, execution, development-complete or owner-acceptance result is
claimed by this freeze.
