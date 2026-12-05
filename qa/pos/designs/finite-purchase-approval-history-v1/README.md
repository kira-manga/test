# Finite purchase approval history — frozen test specification

Version **1.0.0**, frozen **5 November 2026**. Cases, fixtures, assertions and expected outcomes form one version. Every execution is **NOT RUN**; the tested implementation revision is unknown. A correction requires a separately versioned rationale that preserves this version.

This bounded specification covers finite purchase-order approval history in [#21](https://github.com/ukkera/kmp-apps/issues/21), and its original-history use in [#51](https://github.com/ukkera/kmp-apps/issues/51) and [#59](https://github.com/ukkera/kmp-apps/issues/59). It specifies neither completed purchasing nor a runtime result. [cases.md](cases.md), [fixtures.json](fixtures.json) and [source-manifest.json](source-manifest.json) are the frozen package.

The controlling public sources are [finite approval history](../../contracts/finite-purchase-approval-history.md) and, for the existing recognition boundary, [captured invoice matching](../../contracts/captured-invoice-matching.md). The manifest maps original requirements and engineering gates. Each mapping covers the relevant bounded obligation; it does not establish full scenario or gate coverage.

For a finite approval, the original evaluation must satisfy `validFrom <= evaluatedAt < validUntil`. Native history must separately authenticate the exact original installation, operation, semantic request, approved terms and original deadline, and retain an actual final decision satisfying `finalDecisionAt < originalValidUntil`. Original successful approval, current authority and existing source qualification are also required. Preparation, an audit timestamp, decoded order contents and the time of a later lookup cannot supply missing authority. A qualified history can be consumed after expiry or restart; qualification preserves the original window.

The timestamps and logical identifiers in the fixtures describe observable facts and comparisons. They are not a proposed native record, signed format, wire schema or provider API. A supporting unit fixture cannot prove native authentication. Production verification must create valid originals through the actual approval path and exercise the actual native history, persistence and communication boundaries.

All quantities are exact base units. EGP money is integer minor units, with 100 minor units per EGP. The independently calculated procurement fixture retains 24 received units, 22 released accepted units and 2 damaged units held in supplier-owned custody. The PO commitment is `24 × 2,500 = 60,000` minor units. Matching a 22-unit captured claim recognizes `22 × 2,500 = 55,000`; a 24-unit claim can recognize those same 22 eligible units and retain `2 × 2,500 = 5,000` unmatched. Incremental matches of 12 and 10 units recognize 30,000 and 25,000 respectively. No taxes, charges, credits or payments occur in these baselines.

Capture remains `UNMATCHED_UNAPPROVED`, with immutable original bytes, status, source qualification and result. First matching recognition creates the corresponding incremental payable; later eligible increments add only their own amounts. The 22-unit claim reaches `MATCHED_RECOGNIZED`; the 24-unit claim with only 22 accepted units remains `PARTIALLY_MATCHED_RECOGNIZED`. Recognition neither posts a receipt nor moves stock, valuation or cash. A full match's settlement-eligible projection grants no payment permission.

## Observable assertions

Read committed documents, operation results and relevant ledgers from an independent fresh read connection or authorized production projection. Compare source identities and historical quantities, unit conversions, prices, tax, approver and deadline exactly. Persisted result/wire bytes and versions must remain compatible; decoded values alone do not establish native authority.

- **A0, approval/history no-effects:** qualification and rejection change no receipt, invoice, fulfillment allocation, stock, valuation, payable, cash, permission, original result or original validity window. A genuine first approval may persist its own original approval/result and required audit/outbox facts. Security audit is permitted; inventing a new terminal purchase result to hide missing history is forbidden.
- **M0, rejected/deferred matching no-effects:** zero added matched/billed units, recognized net/tax/payable, receipt, stock posting, valuation or cash movement; no claim rewrite or hidden terminal decision. Existing original results remain retained. A permitted security audit does not consume capacity.
- **M1, successful matching only-effects:** the selected exact accepted goods, linked matching/billing/progress records, incremental payable, original combined result and required audit/outbox commit together. The raw capture and physical snapshot remain byte-for-byte or semantically identical as applicable. Duplicate requests add zero effects.

## Layers and required dependencies

| Layer | Bounded obligation |
| --- | --- |
| L0 | Supported signed/wire/history formats preserve original results; absent finite facts gain no accepting migration/default. |
| L1 | Exact temporal predicates, bindings, source capacity and integer recognition arithmetic. Supporting evidence only. |
| L2 | Actual production runtime and Room/SQLite driver; native history authentication and installation identity; durable results and fresh-connection ledger reads; compatible old finite/non-expiring synthetic histories. |
| L3 | Actual protected same-device adapter and official P2pKit RPC between admitted local clients and master; current command/source-quote/lookup authority and failure envelopes. |
| L4 | The actual local matching workflow displays recognized versus unmatched goods truthfully and retains the original capture. |
| L5 | Reproducible lost replies, competing matches, revocation, process restart and storage failures at the relevant original/matching boundaries. |
| L6 | Named physical OS, native key/storage and power/lifecycle observations in the separate device campaign [#63](https://github.com/ukkera/kmp-apps/issues/63). All remain NOT RUN here. |

L2/native coverage requires the production history authenticator, installation-bound authority and storage driver on Windows, macOS, Android, iPhone and iPad. L3 needs real local transport and current admission/session/policy checks. Record the actual provider/dependency versions and supported formats before execution; this package assumes no provider method names. JVM or simulator evidence cannot stand in for physical iPhone/iPad qualification. Required non-device persistence/RPC/restart checks retain their own obligations.

Use N0 healthy LAN, N1 WAN unavailable and N2 WAN/standby unavailable with already provisioned synthetic local authority. No central phase is exercised. N3 partitions retain unresolved client work and permit no client-side finalization. N4 duplicates/concurrency, N5 kill/storage failure and N7 activated authority changes apply to the assigned cases. Use deterministic schedules where supported and retain the actual native clock/failure observations. No live supplier data or payments are needed.

## Binding gaps

The supplied behavior files do not enumerate the native history API, authenticated encoding, timestamp resolution, supported historical format inventory or the clock policy for a backward wall-clock jump. These are execution bindings to record; the strict original-time predicates and prohibition on reconstructed facts remain fixed. If an exact boundary cannot be exercised with the available real dependency, record the missing fact and leave that variant unverified.

The matching contract supplies its command, success, source-unavailability and original-association behavior. It does not enumerate approval-history query codes or exact goods/permission-conflict codes. Those cases require observable refusal/uncertainty and the stated no-effects without inventing an error taxonomy. Authority for new receiving, price/tax variance, service/charge acceptance and actual settlement is outside this bounded history qualification.

All case/layer/platform outcomes are **NOT RUN**, including native authentication, compatibility, persistence, RPC, restart, UI and physical variants. Structural consistency of this documentation is not runtime verification.
