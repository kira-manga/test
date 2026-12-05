# Commands without a registered business-history producer

These 28 exact installed keys have no entry in the captured registry producer map.
This is a registration gap, not an executed proof that a fresh native command can commit
or that its state is recoverable. Admission and subtype behavior need separate evidence.

| Exact installed key | Handler | Current integration obligation |
|---|---|---|
| `local.stock.arrival.dispatch/v1` | `ArrivalCommandHandler` | V2 has a separately registered producer; V1 is still a distinct installed key. Preserve V1 identity/results and qualify its exact admission/history boundary. |
| `local.stock.arrival.qualify/v1` | `ArrivalCommandHandler` | V2 has a separately registered producer; V1 is still a distinct installed key. Preserve V1 identity/results and qualify its exact admission/history boundary. |
| `local.stock.arrival.record/v1` | `ArrivalCommandHandler` | V2 has a separately registered producer; V1 is still a distinct installed key. Preserve V1 identity/results and qualify its exact admission/history boundary. |
| `local.stock.arrival.reject/v1` | `ArrivalCommandHandler` | V2 has a separately registered producer; V1 is still a distinct installed key. Preserve V1 identity/results and qualify its exact admission/history boundary. |
| `local.stock.count.approve-surplus/v1` | `LocalCountSurplusApprovalHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `local.stock.receive-po/v1` | `StockReceiptHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `purchasing.inspection.release/v1` | `StockInspectionHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `purchasing.inspection.release/v2` | `StockInspectionHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `purchasing.receipt.post/v1` | `StockReceiptHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `purchasing.receipt.post/v2` | `StockReceiptHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `sales.collection.write/v1` | `LocalCollectionHandler` | V3 has a separate journal/history/native-original lane. V1/V2 need their own exact compatibility/admission/result/source proof; do not re-label legacy originals as V3. |
| `sales.collection.write/v2` | `LocalHistoricalCollectionHandler` | V3 has a separate journal/history/native-original lane. V1/V2 need their own exact compatibility/admission/result/source proof; do not re-label legacy originals as V3. |
| `sales.food.financial/v1` | `LocalFoodFinancialHandler` | Trace legacy financial planning separately from the normalized FOOD stock route and native payment/refund domains; a sibling producer does not cover this key. |
| `sales.food.write/v1` | `LocalFoodHandler` | Fresh Create/Add and handoff subtypes are explicitly held before writes. Other legacy subtypes and complete handoff/recipient-funding/current-history support remain unfinished. |
| `sales.order.write/v1` | `LocalOrderHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `sales.return.write/v1` | `CommerceCommandHandler` | V3 has a separate journal/history/native-original lane. V1/V2 need their own exact compatibility/admission/result/source proof; do not re-label legacy originals as V3. |
| `sales.return.write/v2` | `CommerceCommandHandler` | V3 has a separate journal/history/native-original lane. V1/V2 need their own exact compatibility/admission/result/source proof; do not re-label legacy originals as V3. |
| `stock.count.capture/v1` | `StockCountCaptureHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.count.capture/v2` | `StockCountCaptureHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.count.post/v1` | `StockCountPostHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.count.post/v2` | `StockCountPostHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.lot.recall/v1` | `StockRecallHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.lot.recall/v2` | `StockRecallHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.opening.post/v1` | `StockReceiptHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.opening.post/v2` | `StockReceiptHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.warehouse.transfer/v1` | `StockTransferHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.warehouse.transfer/v2` | `StockTransferHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |
| `stock.warehouse.transfer/v3` | `StockTransferHandler` | Implement and qualify the exact legacy producer/source/refusal joins, or establish its explicit nonrecording admission boundary while full support remains open. |

The normalized `stock.normalized.write/v2`, `sales.collection.stock/v2` and
`sales.food.stock/v2` routes each have registered producers. That fact does not
supply missing legacy command versions or qualify every normalized subtype.
New native-original domains need their own custody/interpreter/import/application/
finalization and cold-reopen joins; the existing five are not an open allowlist.

No production guards or frozen expectations were changed by this inventory.
