# Return absent-expectation design v2

Version `return-absent-expectation-v2.0`. **FROZEN / NOT RUN. Expectations are immutable; results are recorded separately.**

This bounded design covers canonical omission of the QUALIFY entitlement expectation, actual Master original proof, pending-only shared forms, existing authority/CAS and immutable retry/history. It is intended public behavior, not implementation or completion evidence. No accepting qualification source, eligible decision constructor or authenticity flag is designed.

## Requirement sources

| Key | Source and section |
| --- | --- |
| PUB | [Missing-receipt public clarification v2](../../contracts/LOCAL-RETURN-MISSING-RECEIPT-ASSESSMENT-v2.md), all four behavior sections |
| OPS | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2, 3, 8.1, 8.3, 12 |
| POLICY | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1, 2, 5, 8 |
| SC | [Acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), RET-01/02/09/10/11/12/13; OWN-01/02/03/10; CFG-05/06; REL-01/03/04/08/09/10; UX-05/06/07 |
| Q | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–12, 14–16 and each named gate |
| OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and independent design |
| RULES | [Test-design rules](../../AGENTS.md), required specification; [original manifest](../../requirements/original-manifest.json), archive identity |

[fixtures.json](fixtures.json) contains fixed synthetic UUIDs, exact independently derived canonical command bytes, invalid byte variants, values and logical setups. Exact wire commands derive from PUB's field order/types, not application source. Operation IDs are external stable request identities; they are not invented extra QUALIFY fields. Other fixture labels/projections are semantic setup descriptions, not source constructors.

L0/L1 uses case revision 11, claim revision 5 and present entitlement revision 7. L2/L3 creates genuine receipts and cases through supported production workflows, fixing aliases **before** submission: C0=current case revision; K0=claim facts/revision; E0=actually observed genuine entitlement revision; C1=committed pending case/result revision; B0=full independent case/business cut; H0=exact real producer/body/result/effects/resources and authentic historical BEFORE originals/proved absence. Record actual generated ID mappings explicitly; never silently substitute another design's IDs or guess observed revisions. No exact revision increment is specified, so C1 consistency and facts preservation are asserted without inventing 11 → 12.

## Exact shared oracles

**PA:** bound original genuinely absent under the current protected Master transaction. Result `ASSESSMENT_PENDING`, assessment/state `PENDING`, reason `ORIGINAL_RECEIPT_REQUIRED`, review `EVIDENCE_OR_POLICY_REVIEW`. Expected/observed entitlement revisions and entitlement BEFORE digest are absent. No entitlement row/witness, eligibility, expiry, accepted return, stock, payment, refund, physical action or entitlement effect is created. Original claim/evidence/rights, requested remedy, owner and actor survive. Case-only pending event/index plus its atomic operation result/audit/outbox are permitted.

**PS:** genuine original with exact E0 but qualification authority unavailable. Result remains `PENDING` with `QUALIFICATION_SOURCE_REQUIRED`; no eligible decision or acceptance/business effects. Unspecified review/digest fields are not invented.

**R:** refusal with complete pre/post case/claim, originals/ownership, entitlement, stock/cost, cash/tenders, returns/refunds/liabilities and physical state unchanged. No successful assessment or business-effect outbox. Documented refusal/access audit or rejected-operation bookkeeping may exist, but cannot replace an earlier operation body/result or disclose private content.

**Z:** zero target deltas in accepted returns, refund obligations/payments, customer balances/exchange offsets, entitlement/stock/cost/cash or physical/fiscal/print actions. At the fixed baseline: 10 stock units/value 40,000 minor units; expected physical cash 122,800; original unused entitlement 2 units/22,800; new refunds and reserved/quarantine/waste deltas zero. Original receipt snapshots and unrelated receipt remain immutable.

**H:** recovery returns the exact authentic original request/body/operation identity, actor and PA/PS result once, without repeat event/effect. Exact producer/result/effects/resources must close with authentic historical BEFORE originals or proved absence. Current null values alone never authenticate history or allow disclosure. Current access is revalidated.

Read committed outcomes independently from a fresh connection/process; a command return, mock call, screenshot or build is insufficient. No application execution occurred during design.

## Execution and limits

L0 canonicality and L1 value/shared-state slices are separate evidence from L2 actual production SQLite/runtime and protected one-device adapter, and L3 actual admitted P2pKit RPC/authentication. Cases 004, 006, 010/011 and 014/015 specify complete local workflows; L1 cannot substitute for them. UI companions add L4, native/fault variants add applicable L5/L6.

Group platform/network variants: N1/N2 local baseline; N3 partition/reconnect, N4 duplicate/lost-reply/race, N5 commit-boundary/restart and N7 actual local permission activation where named. Run production drivers and ALL-MASTER/ALL-CLIENT roles per Q §4.3. Arabic/English, RTL/LTR, compact/expanded and touch/keyboard variants use identical meanings and values. Central work remains held; N0/central execution is deferred, never simulated as passing. Native history, physical platforms/peripherals and owner manual acceptance remain unverified until actually run.

| Gap | Handling |
| --- | --- |
| G1: refusal code spellings for canonicality, partial/corrupt originals, authority, payload mismatch and failed history closure are not specified. | Freeze semantic refusal/R; record actual code. Only named PUB codes are required exactly. |
| G2: legacy absent result's expected-entitlement field and complete stored-event/identity representation are unspecified. | Supplied command bytes stay exact; observed revision cannot be invented. Compare other legacy fields to an authentic fixed legacy baseline, not a newly invented result. Missing baseline is BLOCKED for that assertion. |
| G3: genuine stale revision/native historical fixture APIs are unspecified. | Produce authentic base through actual sale/case workflows; preserve it and corrupt only disposable test copies. A true older revision unavailable without constructing an accepting source, or unavailable supported native closure fixture, is BLOCKED. Test distinct E0+1 mismatch additionally. |
| G4: exact case/claim increments are unspecified. | Fix preparation aliases, preserve original facts/identity/rights and require durable/current consistency. |
| G5: optional form availability after Denied/Error and exact presentation wording are unspecified. | Require preserved successful reads, no fabricated absence/rights/remedy change/acceptance; exercise the offered NotAvailable form. Do not invent failure fallback permission. |

Freeze exact cases/fixtures/assertions before execution. Keep every result NOT RUN/BLOCKED/FAIL/INVALIDATED honestly and report actual revisions/platforms/evidence separately. This subset does not close an entire original scenario or the 141-scenario register.
