# Safe-float, exchange and deposit cold originals — 18 November 2026

This closes the named integration deliverable
[#218](https://github.com/ukkera/kmp-apps/issues/218), following reviewed producer
tasks #86, #216 and #217. Verified application source:
[`f0ea8fa2ccb586192678fd47ed327e745117bdf0`](https://github.com/ukkera/kmp-apps/commit/f0ea8fa2ccb586192678fd47ed327e745117bdf0).

The final database run and the separately executed exchange native run used the
same base and identical candidate source hashes. The integrated application and QA
trees match those tested files. This review reuses that actual evidence; no test
expectation was changed and no additional implementation or build was needed.

| Actual native supporting suite | Passed | Coverage |
|---|---:|---|
| `SafeFloatNativeHistorySupportingTest` | 3 | Issue, counted receipt, recall, exact success/refusal cold originals, safe/cash totals, seven damage variants denied |
| `DepositNativeHistorySupportingTest` | 5 | Collect/refund, signed absence, original sold terms despite later publication, exact refusal cold originals, four damage variants denied |
| `ExchangeRejectionNativeSupportingTest` | 1 | Paid return/replacement offset, exact duplicate/stale/coverage refusals, no additional effects, two operational cold boots |
| Total | **9** | **Zero failures/errors/skips** |

These use actual provisioning, protected native Room/history, current employee
authority, production command registries and existing-only cold opening. Original
identity, payload/result, recorded time/sequence/authority epoch, retries, balances
and one result/journal/audit/outbox per operation are checked. Damaged SQL cannot gain
operational admission while genuine native bytes remain unchanged.

The final database/sales/catalog run passed **2,255 methods**, with **15 existing
TCP opt-in skips**, zero failures/errors, and passing Android LocalTesting/desktop
compilation. Eight native methods above are included in the database total; the
exchange native method ran separately. Counts are overlapping evidence, not sums
of independent test campaigns.

Detailed frozen-input versions, red baselines, changes and limits:
[safe-float](2026-11-18-safe-float-native-history.md),
[deposit](2026-11-18-deposit-native-history.md),
[exchange](2026-11-18-exchange-refusal-history.md).

## Remaining scope

These are **Self-authored, NOT independent**, separate same-OS Linux SOFTWARE
training fixtures. They are not one mixed-family workflow, arbitrary process/key
recovery, TCP/additional-device, installed native-key/device or owner acceptance.
Native failure causes beyond the exercised variants remain unqualified. Full growth
and failure behavior remains #280; wider production integration and platform/device
campaigns retain their own issues. The delivered installers retain their earlier
exact source revisions. No product-completion claim follows from this task.
