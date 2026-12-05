# Synthetic fixtures and independent arithmetic

Each case resets to its named fixture. Names are test aliases, not asserted API names. `fixture-identities.json` supplies fixed canonical UUIDs for synthetic identities; executors retain original operation aliases across retries. A rejected request never becomes a new operation automatically. Real records allocated by production flows use the production identifier policy; fixture IDs do not prescribe its algorithm.

## Trust and identity prerequisites

`TQ`: a genuinely authenticated, approved installation for synthetic organization O1, clothing/packaged-retail company C1, branch BA, selected Android master M1 and company head H1. Record original authority provenance, enrollment/assignment and installation approval. This prerequisite is currently unavailable, not implicitly satisfied. C1 has branch BB; O1 also contains restaurant company C2/branch BC. O2/C3 is unrelated. The same organizational membership does not grant all their data.

`LQ`: an explicitly labeled synthetic already-provisioned local qualification fixture may exercise production paths under the owner directive's Local scope paragraph and test-design separation, if authorized by the lead. Its result is narrower evidence only, never a substitute for `TQ` or a pass for ALCR-001/002. Record any provisioning bypass and mark affected setup/authority claims blocked. Later L4 genuine setup acceptance requires `TQ`.

Branch accounts: A1 (`qa.ba.alice`) and B1 (`qa.ba.bob`) are distinct BA employees. A2 (`qa.bb.alice`) is the same person's separate BB account, initially disabled. H1 (`qa.c1.head`) is separately authenticated company-head administration identity. H1 cannot act as A1, acquire A1's drawer by approval, or confer branch cashier access merely by signing into the administration realm. R1 is a specifically delegated BA recovery supervisor, separate from ordinary manager permission. Service K1 has only a station projection, never cashier/approver rights. Distinct synthetic credentials are established by their real activation paths; no default production password or administrator is authorized.

Case-specific added grants are explicit and recorded before use: ALCR-003 gives A1 a bounded opening-stock setup action for A10/B6/value380 only; ALCR-004 gives a separate training-only operator ordinary receipt-backed return, inspection and actual refund114 authority; ALCR-028 gives MGR1 (`qa.ba.review`) the explicit branch variance-review action for the submitted2.00 shortage. These are not P1 defaults. R1 recovery scope is tied to original BA operation/checkpoint/target and never a generic manager bypass.

M1 is active master, no standby configured. C11/C12 are separate admitted Android clients. U1 is unadmitted; W1 belongs to BB; X1 is retired; I1 is a different identity advertising M1's display name/IP. Drawer D1 is assigned to A1; D2 to B1. Both start unopened. Device names/profile labels alone confer no human permission or master trust.

`P0`: first employee with no effective grants, no self-approval, no company reports/costs/export, and no selected shortcut. `P1`: H1 explicitly grants A1 BA/OWN_ONLY order creation/editing, own sale finalization/collection, own receipt reading/reprint, own drawer open/close, own session report; separately grants branch-scoped quantity catalog access. B1 receives equivalent own-scope grants for D2. Monetary limits are explicit: open counted float ≤ 1,000.00 EGP, final sale gross payable ≤ 600.00 EGP, recorded cash tender ≤ 600.00 EGP, close counted cash ≤ 2,000.00 EGP. These are synthetic company settings, not hard-coded product defaults. Other rights, including discounts, cash pay-outs, refunds, stock correction, policy administration, self-approval, recovery, cost/margin and export, remain absent unless a case explicitly grants them. Deny wins.

`P-LIMIT`: independent sale-gross ceiling variants 0.00, 341.99, 342.00 and explicit NO_CEILING. Existing narrower fixture: sale-gross ≤ 100.00, selected proposed shortcut ≤ 342.00. Explicit-deny fixture: finalize own sale denied, proposed shortcut NO_CEILING. The existing rules must retain their exact effective bounds/denial. No generic amount basis is guessed; each preview must name the action's basis.

## Ledger fixtures

EGP money below uses two decimal places, exact minor units. Illustrative tax rate is exactly 14%, not a launch-company legal classification. Inventory valuation uses original opening cost/moving average; no subsequent purchase in the principal fixture. Opening records have sales, revenue, purchases and supplier payments zero.

| SKU | Barcode | Capability / unit | Counted opening quantity | Original unit cost | Opening value | Company selling price |
| --- | --- | --- | ---: | ---: | ---: | --- |
| QA-A | 0012345 | Simple stock, whole EA | 10 | 20.00 | 200.00 | 114.00 tax-inclusive: net 100.00 + tax 14.00 |
| QA-B | 0098765 | Simple stock, whole EA | 6 | 30.00 | 180.00 | 100.00 tax-exclusive: net 100.00 + tax 14.00 = gross 114.00 |
| QA-Z | 0000007 | Simple stock, whole EA | 0 | 10.00 | 0.00 | 57.00 tax-inclusive: net 50.00 + tax 7.00 |

`S0`: opening A=10/B=6/Z=0, all released, reserved/quarantine zero, stock value 380.00, no order/sale/payment/return/receipt/float. Warehouse W-A is BA's only opening location. Currency EGP; business timezone Africa/Cairo; synthetic business cutoff 04:00. Synthetic event instant 2026-10-27T07:00:00Z is 10:00 Cairo, business date 2026-10-27. Dates are separate from ordering and authority revisions.

`D0`: S0 plus one counted opening OP-OPEN-D1 of 1,000.00 at D1/A1. Expected cash 1,000.00; customer collections, sales, tax, refunds and non-sale pay-ins/pay-outs zero. Opening float is not revenue. D2 remains unopened except in concurrency cases.

`M-CART`: 2 A + 1 B, no discounts/charges/delivery/tips, retail collection before handover. Independently calculated:

- A net 2×100=200.00; A tax 2×14=28.00; A gross 228.00.
- B net 100.00; B tax 14.00; B gross 114.00.
- Total net 300.00, tax 42.00, payable 342.00 (minor `34200`).
- Before collection draft: A=10/B=6 available; no reservation/issue. After collection reservation, before payment: on-hand A=10/B=6; reserved A=2/B=1; available A=8/B=5; value remains 380.00.
- Successful cash observation: received 400.00, change 58.00; applied customer cash/net collection 342.00. D1 expected/physical cash 1,342.00 (`134200`); no double subtraction of change.
- Finalization: one sale/receipt; on-hand and available A=8/B=5, reservations zero; original issue cost 2×20+1×30=70.00; remaining value 8×20+5×30=310.00. Original return entitlement A=2/228.00, B=1/114.00, total 342.00. No refund, supplier balance, kitchen task or unrelated branch effect.

`ONE`: D0, one A. Payable/net/tax = 114.00/100.00/14.00. Cash received 120.00/change 6.00; D1=1,114.00. A=9/B=6; remaining value=180+180=360.00; original cost 20.00; entitlement one A/114.00.

`PAIR`: independent D0, one A + one B, the exact original TAX-04 arithmetic. Net200.00, tax28.00, payable228.00; cash received250.00/change22.00; D1=1,228.00. A=9/B=5/reservations0, value180+150=330.00, original cost50.00, original entitlement QA-A quantity1/114.00 and QA-B quantity1/114.00. No charges/discounts or duplicate inclusive tax.

`PARTIAL`: M-CART reserved, cash observed 100.00/change 0.00. Applied collection 100.00, remaining 242.00; D1=1,100.00. No paid-sale receipt/final retail fulfillment or retail issue; A/B on-hand=10/6, reserved=2/1, available=8/5, value=380.00. Later actual cash 242.00 gives collected 342.00, D1=1,342.00, and only then the M-CART final stock/cost/receipt effects. No repeated 100.00 collection.

`UNKNOWN`: M-CART reservation plus retained original tender outcome UNKNOWN, with no authoritative assertion of received cash. Applied collection=0; amount requiring resolution=342.00; D1 recorded expected cash=1,000.00 with explicit unknown liability/exposure, not a claim of certain actual count. On-hand=10/6, reserved=2/1, available=8/5. Unknown cannot expire into release or paid coverage. A later resolution is linked to the original fact; never instruct new collection from recovery alone.

`LAST`: independent stock A=1/B=0/Z=0, value 20.00; D1 and D2 opened at 1,000.00 each. A1/C11 and B1/C12 race separate own orders for one A. Exactly one reservation/paid sale can succeed. If paid, winner's cash=1,114.00, loser=1,000.00; sum=2,114.00, sale gross=114.00, net=100.00, tax=14.00, A=0, value=0, cost=20.00. Loser receives no new collection instruction. Both possible winners are allowed; no fairness algorithm is prescribed.

`INDEPENDENT`: A=2 with both drawers at 1,000.00. Two authorized distinct orders each sell one A and receive exactly 114.00, no change. Both may complete concurrently: total gross=228.00, net=200.00, tax=28.00, drawer sum=2,228.00, A=0, stock value=0, issue cost=40.00; one receipt and actual cash effect for each original operation.

`PRICE`: independent P/Q products, tax category synthetic zero for this price-priority case. P company price 100.00/revision 5, authorized BA override 120.00 bound to P revision 5; Q company 60.00/revision 2, valid BA override 70.00/revision 2. P stock=10@20, Q=6@10, value=260.00. New authenticated P company release 150.00/revision 6 produces P=150.00/Q=70.00 on activation. Locked/quoted P line remains 120.00. Eligible open P line is 120.00 under preserve policy, or becomes 150.00 with a changed order revision under explicit reprice policy. No stock/cash effect from pricing alone.

`READ-PAGE`: S0, current branch revision R0, public bounded query page size 2, stable SKU-ascending sort. Authorized quantity projection yields A/B first, explicit continuation then Z. No cost/margin fields. After ONE commits at R1, A quantity=9 and value=360.00 internally; a sequence spanning R0/R1 must be disclosed as changed/restarted, never one immutable coherent report.

`TRAIN`: isolated training identity/database/receipt numbering namespace starting at S0/D0. One A sale at 114.00 followed by authorized inspected sellable return of that same A and actual cash refund 114.00. Gross sale remains 114.00, refund adjustment 114.00, net settled amount zero; tax 14.00 and linked reversal -14.00; original cost 20.00 and inspected original-value restoration 20.00; A=10/B=6/value=380.00; D1 returns to 1,000.00. Training close count 1,000.00 has variance zero. Live S0 retains no opening float/sales/returns/training receipt numbers/outbox/fiscal records; no sync of training facts into live.

`CLOSE`: M-CART completed, D1 expected 1,342.00, actual submitted count 1,340.00, shortage -2.00. No invented sale/debt/expense. If actual retained float 500.00 is explicitly selected, actual safe disposition 840.00 is linked custody, not revenue/expense; an unacknowledged transfer remains outstanding custody. Full safe/custody qualification remains outside this packet.
