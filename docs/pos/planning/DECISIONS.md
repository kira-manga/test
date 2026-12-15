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
| Branch deployment topology (14 December 2026, #298 / #60) | Provisional Pilot Baseline: `1` dedicated Desktop or Android Master + **up to `20` concurrent LAN Client devices** per branch on a single clean local subnet without VPN on the Master host, up to `25,000` SKUs, up to `72 h` offline tolerance. Master RPC queues, worker pools, and session/peer fences must be sized for 20 active clients without artificial `QUEUE_FULL`/`Busy` bottlenecks. |
| Offline recovery actors & isolation (14 December 2026, #299 / #60) | **Branch Manager** (as well as Company Admin) is authorized to activate/approve branch recovery; single active recovery ceremony at a time; mandatory physical power-off/network-isolation of the former Master before replacement activation; encrypted external backup + **optional (not mandatory) local standby**; degraded missing-tail recovery flagging uncertain items for reconciliation (`RTO <= 1 h`, `RPO = last completed encrypted backup`). |
| Flexible role-based permissions & delegation (14 December 2026, #300 / #715 / #60) | Permissions and approval rights must be **role-based and flexible** (never hardcoded to rigid static job titles), allowing the **Branch Manager** (and Company Admin) to customize branch roles (`BranchRoleTemplateV1` / `LocalBranchRoleTemplateCommandHandlerV1`) and modify each employee's assigned role/permissions per store needs (e.g., granting a Cashier direct return-approval permission in Store A while requiring Branch Manager approval in Store B). Keep sensible default role templates, forbid self-approval where required by policy, and fail closed on ungranted permissions / missing ceilings. Implemented and verified in `#715`, closing `#300` and `#60`. |
| Supported peripherals & named protocols (14 December 2026, #301 / #203 / #41) | Release-1 baseline: USB/Bluetooth HID keyboard-wedge + USB-CDC/Serial ASCII barcode scanners (preserving leading zeros); standard EAN-13/GS1 embedded-weight/price label barcodes (prefix `20–29`) + RS-232/USB-Serial CAS & Mettler-Toledo SICS scale protocols; ESC/POS (`TCP 9100`, USB/Bluetooth) receipt/kitchen printers + `ESC p` cash-drawer kick; LAN `KITCHEN` KDS; external manual/reference payment attestation only. |
| Fiscal classifications & return edge rules (14 December 2026, #302 / #60) | Egypt (`EGP`) / ETA e-Receipt & e-Invoice target schema (`14%` standard VAT + configurable exempt/zero-rated/schedule-tax classes, half-up minor-unit rounding), with live ETA certification held pending official company registration & sandbox credentials (`#47`). Return remedies: 14-day change-of-mind & 30-day defective-product (defect inspection -> replace/repair or original-method refund within 7 days); partial-return proration uses persisted line-level snapshots (delivery/service fees non-refundable on partial change-of-mind, refundable on full defective/undelivered orders); return approval authority governed flexibly per `#300`. |
| Retention, legal holds & key custody (14 December 2026, #303 / #693) | Hot on Master device: retain `>= 90 days` full operational & return/warranty evidence + full `4,096`-position / `4 MiB` client cursor-lag window + all open/unsettled/held orders, returns, disputes, supplier invoices, and active stock lots indefinitely until settled. Lossless in-place compression (`#693` Phase 1) and checkpoint-/verified-backup-gated pruning (`#693` Phase 2) preserving immutable operation-ID tombstones/digests are approved. Long-term 5–7 yr fiscal retention is owned by encrypted independent backups and future central archive (`#11`). Device keys remain non-exportable on device; backup recovery key is held in a separate owner secret vault. |
| Accounting & external connectors (14 December 2026, #304 / #60) | None required in Release 1 beyond the built-in CSV/JSON fiscal and accounting export baseline; third-party ERP/ecommerce/delivery marketplace connectors are deferred to post-R1 explicitly commissioned scope (preserving `#47` central baseline). |
| Capacity, checkout-reopen SLA & housekeeping (14 December 2026, #198 / #280 / #607 / #43 / #91 / #92) | `P1_ORDINARY` targets: `Q-PERF-01` p95 `<= 500 ms` / p99 `<= 1000 ms`, `Q-PERF-02-OPERATIONAL-READS` p95 `<= 500 ms`, `Q-PERF-07-SAME-JVM-REOPEN <= 60 s`, plus 20-client concurrency readiness. `Depth-1,000` checkout-reopen SLA: strict `<= 3,000 ms` on `warm`/`same`, target `<= 3,000 ms` on cold-JVM `fresh` (max `4,000 ms` cold-JIT allowance if only pure JVM classload/JIT remains). `#43` keeps test-only unnotarized macOS builds with documented Gatekeeper test-install instructions; `#91` (Projects board) closed as not needed; `#92` closes superseded PRs `#77`/`#81`. |
| Option B Clean Architectural Reset & Full Production Readiness (14 December 2026, #726 / #727–#732) | Because zero production builds have shipped and zero real users hold legacy databases (`DEVELOPMENT-ONLY-COMPATIBILITY.md`), the Owner authorized stripping pre-launch dual-format shims and redundant `runtime_history_v2` Merkle/chunk mirror bloat in favor of ONE lean, fast, commercial-grade architecture: (1) SQLite `WAL` mode + `PRAGMA synchronous = FULL` + concurrent reader pool + explicit `PRAGMA wal_checkpoint(TRUNCATE)` on clean close/backup/compaction and `workers = 4` Master endpoint concurrency; (2) deterministic LZ4 compression across `journal_envelope` (`>= 4 KiB`), `journal_fragment_v2.payload`, `aggregate_state.payload`, `runtime_history_chunk_v2.bytes`, and `runtime_history_state_node_v1.bytes` (`>= 64 B`) + full 90-day Master settled-aggregate compaction and LAN client 90-day segment pruning (`<= 50–100 KB/sale`, 10+ yr `< 10 GB` at `300 sales/day`); (3) signed checkpoint digest custody replacing heavy `runtime_history_v2` mirrors and unlocking live `updateEmployeePolicy`; (4) unified atomic counter checkout (`2` commits, target `~300–500 ms`); (5) end-to-end `:ui:app` wiring for role templates, backup/restore/compaction maintenance, real OS peripheral drivers (TCP `9100` ESC/POS + drawer, HID scanner, scale), full UI/UX polish, and expanded `ui-test-actions` (`v5.4.3`) Android KVM E2E. |

## 3. Resolved owner/external facts (#60, updated 14 December 2026)

| ID | Fact / Decision | Status | Affects |
|---|---|---|---|
| Q02 (#299) | Recovery actors (Branch Manager + Company Admin), physical isolation, optional standby, degraded missing-tail reconciliation (`RTO <= 1 h`) | Recorded (14 Dec 2026); operational rehearsal remains in `#63`/`#61` | #37, #36 |
| Q04 (#298, #301) | 1 Master + up to 20 LAN Clients, clean subnet, 25k SKUs, 72 h offline; named R1 peripheral/scanner/scale protocols | Recorded (14 Dec 2026); physical hardware campaign remains in `#63`/`#61` | #39, #41, #203, #63 |
| Q05 (#302) | Egypt/ETA target schema (live certification held for credentials) + 14d/30d defect & line-snapshot partial-return rules; flexible role-based approval (`#300`) | Recorded (14 Dec 2026); official ETA sandbox/production certification held for credentials | #34, #47, #53, #27 |
| Q06 (#303) | `>= 90 days` + `4,096`-pos/`4 MiB` hot window + indefinite open/held retention, lossless compression + backup-gated pruning with tombstones, 5–7 yr backup/central archive, separate backup key vault | Recorded (14 Dec 2026) | #38, #36, #693 |
| Q07 (#304) | Built-in CSV/JSON fiscal/accounting export baseline only for R1; third-party connectors deferred post-R1 | Recorded (14 Dec 2026) | #34, #47 |

Live physical-device, peripheral, and official fiscal-credential acceptance remain tracked under `#63`, `#61`, and held central `#11`/`#47`.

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
