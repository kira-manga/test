# Cleanup-preservation gate v1

**Draft awaiting lead freeze. All execution: NOT_RUN.**
Independent requirements-only designer: `/root/cleanup_test_design`. Baseline: **068fac7**; candidate not yet bound. Designer, implementer, executor and reviewer must be recorded separately.

## Requirement and limits
Before further feature work, simplify/refactor the complete local POS, remove unnecessary in-process version suffixes and proven unused/duplicate code, and preserve existing functionality/application behavior/data compatibility. Internal names/layout may change; live persisted command/body/schema identity, historical interpretation, external responses/permission enforcement, money/stock transitions and recovery obligations may not. Keep genuinely necessary schema, serialization, API/wire and migration versions. This addendum was supplied as the lead's current owner requirement; it is not inferred from source.

**Central implementation AND testing stay held until the owner completes hands-on local testing and explicitly approves.** No fake central, push, publication, deployment or live migration. Synthetic data only; an explicitly identified qualification provisioning fixture is not proof of real central registration.

This is a finite **14-case preservation gate: 3 structural, 11 observable integration/business cases**. It is not a substitute for the original **19 files, 141 scenarios**, historical freezes, all engineering gates, platform/peripheral qualification or owner approval. A preserved bad baseline is still a requirement failure. No original oracle may be repaired to manufacture a passing baseline.

## Packet
- `CASES.json`: fixtures, exact inputs/procedures/assertions, source citations, platform/network/failure variants, statuses and evidence rules.
- `READ-ATTESTATION.json`: exact permitted read paths, SHA-256, scopes and isolation attestation.
- `ORIGINAL-141-APPLICABILITY.json`: every original ID, limited gate cross-links and explicit limits; gate status only, preserving existing original execution states without inspecting/reclassifying them.
- `UNRESOLVED-REQUIREMENTS.md`: execution prerequisites and genuinely unresolved facts, not waived requirements.

| ID | Check | Evidence type |
|---|---|---|
| CP-001 | Original19/original141 and every historical freeze/oracle retained | Structural only |
| CP-002 | Complete suffix/removal inventory and supported entry-point mapping | Structural only |
| CP-003 | Old corpus bytes and durable/public identities unchanged | Structural only |
| CP-004 | Old stores, readers, non-destructive compatible opening/migration | Actual local persistence/faults |
| CP-005 | Old request identity, retry conflicts and compatible versions | Actual local persistence/transport |
| CP-006 | Offline tax/tender/sale/return/close and original cash arithmetic | Installed workflow + ledgers |
| CP-007 | Unknown payment, restart, partition and account switch | Installed workflow + production faults |
| CP-008 | Last stock, unavailable classes, exact decimals and barcodes | Actual command/UI boundaries |
| CP-009 | Kitchen issue/reversal/recipe snapshot/prepay timing | Actual production state transitions |
| CP-010 | Original refund allocations, races and exchange offsets | Actual production return/stock/cash |
| CP-011 | Pack snapshots, quality custody, supplier debt and cost | Actual receiving/settlement/ledger |
| CP-012 | Ownership, scope, grants, stale approval and revocation | Actual RPC/local adapter/UI/cache |
| CP-013 | Old backups, checkpoint coverage and one-writer recovery | Real restore/replacement rehearsal |
| CP-014 | Setup/training, localized input, saved UI and host lifecycle | Installed apps and actual devices |

## Freeze and execute
1. Lead versions/freezes this packet; retain all prior versions. **Do not execute an unfrozen design.**
2. Executor freezes an additive binding manifest before baseline/candidate runs: exact full baseline/candidate revisions and artifact hashes; fixture/schema/golden inventories; actual paths and source mappings; exact exclusions; UUID/clock/config/driver/protocol/platform identities; fault schedules and comparison rules. Bind semantic procedure names to real public paths without changing assertions. No universal build/task/route name is guessed here.
3. Run identical frozen cases on untouched baseline and candidate in independent isolated stores. Baseline-seeded state must come from the frozen production procedure, not edited balances or candidate-generated goldens. Persist its output even if wrong. Missing baseline/corpus is BLOCKED, not an empty comparison PASS.
4. Retain normative and differential results separately: candidate regression, inherited baseline failure, improvement, or comparison blocked. Unsupported required workflows fail or block honestly. Never loosen an oracle because both revisions fail it.
5. Inspect actual committed ledgers/checkpoints/read projections and authorized UI, not just returned booleans, mocks, reducer tests, builds or screenshots. Security/recovery audit can append on rejection; money/stock/entitlement must not mutate.
6. Record each variant/platform/boundary/network/failure run separately. Core CP-006 requires all **25 ordered master/client platform pairs**, plus each single-device protected-adapter role. All required local drivers, critical recovery/payment/lifecycle variants, physical iPhone/iPad and peripheral profiles retain their own status. A missing runner is BLOCKED, not covered by Linux/JVM/simulator success.
7. No central service is started even for a nominal original N0 profile; retain its held portion. CP-012 can test only real validated **local** activation with an authorized synthetic package. Missing local provisioning/activation does not authorize a fake backend.
8. New assertions/compatibility exceptions need a new independent version and rationale; post-freeze wiring may not alter expected outcomes. Source/config/schema/dependency/artifact changes invalidate affected execution evidence.

## How to read a PASS
A CP-001/002/003 structural PASS is **not a behavior test**. Compile/package success is only a prerequisite to installed execution. A case passes only after its required variants pass. All14 passing means this bounded cleanup gate passed on the identified candidate, **not** that all141 passed, that central work is approved, that native/hardware/legal gates are qualified, or that the POS is ready for production. Do not overwrite earlier failures with a successful rerun.

The original acceptance register and quality plan remain authoritative for untested families/variants (including delivery, fiscal obligations, full promotion/price-policy coverage, production/kits, deeper purchasing/count/transfers, sustained load and the full gesture/peripheral matrix). Cross-links are deliberately partial. Keep their original expectations and statuses.

Authoring note: original141 applicability rows use `gate_execution_status=NOT_RUN` and `original_execution_status=PRESERVE_EXISTING_NOT_INSPECTED`. These fields do not reset historical scenario evidence.
