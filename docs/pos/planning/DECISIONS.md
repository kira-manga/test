# Decisions and contracts

This page indexes the decisions that bind the POS. It does not restate them: the linked
sources are authoritative. Do not ask the owner to decide a confirmed item again.

## 1. Confirmed product decisions

- **Original product rules:** see
  [POS_OPEN_DECISIONS_REVIEW.md §1–2](../original-handoff/POS_OPEN_DECISIONS_REVIEW.md).
  They cover hierarchy, platforms, one Master per branch, durable Master commit as sale
  confirmation, catalog and price ownership, per-branch accounts, cashier drawers,
  owner-private orders, no negative stock, kitchen deduction on send, selling-branch-only
  returns, and **no customer credit, store-credit balances or loyalty in release one**.
- **Reviewed plan and engineering decisions:** [plan-review/FINAL-PLAN.md](../plan-review/FINAL-PLAN.md),
  [plan-review/FINDINGS.md](../plan-review/FINDINGS.md) and
  [REVIEW-FINDING-MAP.csv](REVIEW-FINDING-MAP.csv).
- **Return timing (approved 2 November 2026):** elapsed 24-hour days with inclusive
  expiry, measured from the authoritative auditable submission time (#60).

## 2. Owner decisions recorded during local development

| Area | Decision |
|---|---|
| Desktop Master hosting | The desktop Master is the OS-supervised **service mode of the same app**: a Windows packaged service, or a per-user LaunchAgent on macOS. The UI talks to it only through OS-local IPC and never holds Master authority. See [ARCHITECTURE.md](../ARCHITECTURE.md) (desktop hosting). |
| Windows packaging | A single MSIX for both Master and Client. Test builds are signed with a self-signed certificate, and installing requires administrator rights. |
| macOS | Test-only distribution: Developer ID signing, no notarization. |
| Client device keys | Stay inside the app, in OS-protected storage. They are never exported. |
| Desktop backups | Encrypted full-state Master backups are kept in the service's own custody. **Restore stays held** until it is specified and reviewed. |
| Reconnection after native validation (8 November 2026) | Missing retained setup definitions or installation receipts do not by themselves block automatic original-client reconnection. Exact limits are in #72 (C9). |
| Tests | Self-authored frozen tests are allowed when they are labelled *Self-authored, NOT independent*. They are never presented as independent review. |
| Central services | Held: no implementation or verification until owner local testing and separate explicit authorization (#11). |
| Deployment baseline and old payment data (18 November 2026) | The POS is development-only and has never been deployed; there are no real users, live payments or historical production payment data. Recovery/import of nonexistent production V1/V2 data is not applicable. Existing formats, authentic development fixtures, current unresolved-operation recovery and REL-08 supported upgrades remain required. See [the compatibility scope decision](DEVELOPMENT-ONLY-COMPATIBILITY.md). |

## 3. Unresolved — owner/external facts (#60)

| ID | Needed fact | Affects |
|---|---|---|
| Q02 | Recovery delegates, old-writer isolation, recovery point/time per copy | #37, #36 |
| Q04 | Supported OS/device/workload/network/peripheral profiles | #39, #41, #63 |
| Q05 | Legal entity, fiscal classification, tax/rounding, official integrations, defect and partial-delivery return rules | #34, #53, #27 |
| Q06 | Retention, legal holds, key/copy custody | #38, #36 |
| Q07 | Any specifically required connectors/import formats | #34, #47 |

These facts block only the dependent claims or code that genuinely cannot be specified
without them. They do not block unrelated development.

## 4. Frozen contracts and compatibility

- **Requirements:** [original-handoff/](../original-handoff/) (scenarios in
  `POS_ACCEPTANCE_SCENARIOS.md`, traceability in `POS_TEST_TRACEABILITY.csv`) and
  [REQUIREMENT-ISSUE-MAP.csv](REQUIREMENT-ISSUE-MAP.csv): 105 features, 141 scenarios and
  79 gates mapped to owning issues.
- **Frozen test expectations:** files under `**/independent/**` and in sealed `qa/pos/`
  evidence are never edited to pass. A conflict goes through a separately reviewed,
  versioned addendum, and the original stays unchanged.
- **Wire and storage formats:** command identities (for example
  `sales.exchange.write` v1 and `sales.cash.safe-float.write` v1), serialized names,
  schema versions and migrations are compatibility-sensitive. Changes must be additive,
  using a new subtype or version. Never change committed bytes.
- **Library:** consume official P2pKit releases (currently `0.8.0-rc12`). Defects go
  upstream to p2pKit/P2pKit, never into a POS-maintained fork.
