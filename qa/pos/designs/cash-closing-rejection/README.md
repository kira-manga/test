# Counted cash-closing rejected-command recovery

Version **CCJR-v1**, 3 November 2026. Status: **FROZEN DESIGN / NOT_RUN**.

The scope is genuine canonical rejections of `BeginClosing`, `CancelClosing`,
`RecordClosingCount`, `DeliverCountedClose`, `SubmitCountedClose`, `Review` and the
counted-transfer receiving-custodian acknowledgement `ReceiveSafe`.
Retained `SubmitClose` must also be covered wherever it could bypass an existing
count or delivery. A synthetic record labelled rejected is insufficient evidence.

The required history behavior is to establish the original refusal from the
canonical request and genuine native BEFORE, retain the complete original
authorization/read/resource closure, and preserve all existing counts, deliveries
and acknowledgements. History validation uses original evidence and original time;
it does not authorize against today's session or re-execute a historical handler.
Current access still controls disclosure at a live protected read/recovery boundary.

[`cases.md`](cases.md) freezes inputs, actions and observable expectations.
[`fixtures.json`](fixtures.json) supplies portable semantic data. Neither file is a
wire schema, fabricated native evidence, a runnable harness or a passing result.
Corrections require a new version and independently derived rationale; retain v1.

## Layers and binding

| Mark | What can be established | What remains necessary |
| --- | --- | --- |
| **DATA** | Bounded canonical decoding, immutable evidence comparison, historical guard/origin/read/resource checks and independently calculated amounts against supplied data. | A DATA pass alone proves no native transaction, protected authorization, restart, real transport or application behavior. |
| **NATIVE** | Actual production command rejection and genuine BEFORE on the selected native durable store; independent fresh reads of result, ledger, count, transfer, ACK, audit and business jobs. | Wire the frozen case to the actual canonical command; prove native capture and all required production paths. Hand-authored snapshots, in-memory substitutes and self-attested refusal flags do not establish this layer. |
| **LIVE** | Startup/restart, current protected disclosure, protected same-device and real admitted-client RPC behavior, interruption and race outcomes. | Actual platform/driver/communication execution and recorded outcomes. Emulator/simulator/device/owner runs remain separately unverified until performed. |

Cases marked DATA + NATIVE/LIVE may be wired progressively, but each layer retains
its own result. Unbound, NOT_RUN, blocked and failed variants never count as PASS.
Use synthetic local provisioned identities; central implementation and verification
remain held. No banking action or real cash transaction is needed.

All native rejection families require N1/N2 local offline operation, N4 duplicate or
lost response and N5 restart/commit interruption as applicable. Apply the same
authorization to protected same-device and admitted remote clients. Qualify each
production SQLite/native driver and Windows, macOS, Android, iPhone and iPad master
and client roles; DATA/JVM results cannot establish native or physical coverage.
The original 25 ordered platform-pair campaign remains an external requirement,
not an implied result of this bounded design.

## Requirement citations

| Alias | Source and relevant sections |
| --- | --- |
| **F** | [`FEATURES.md`](../../../../docs/pos/manual-testing/FEATURES.md), LF-CASH-01/02/03/04. |
| **O** | [`POS_OPERATIONAL_SPECIFICATION.md`](../../../../docs/pos/original-handoff/POS_OPERATIONAL_SPECIFICATION.md), §§2, 4.1–4.3. |
| **D** | [`POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`](../../../../docs/pos/original-handoff/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 2.1–2.3, 3, 4.7, 5.1–5.4, 6–8, 10. |
| **P** | [`POS_COMPANY_POLICIES_AND_CATALOG.md`](../../../../docs/pos/original-handoff/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1–2. |
| **A** | [`POS_ACCEPTANCE_SCENARIOS.md`](../../../../docs/pos/original-handoff/POS_ACCEPTANCE_SCENARIOS.md), CASH-01–12, OWN-01/02, REL-01/03/04/08/09/10. |
| **Q** | [`POS_TEST_AND_QUALITY_PLAN.md`](../../../../docs/pos/original-handoff/POS_TEST_AND_QUALITY_PLAN.md), §§2–5; Q-DB-03, Q-RES-01/02/04/08/09, Q-SEC-01/03/04/05/06/07/09, Q-UX-07. |
| **W** | [`WORKFLOW.md`](../../../../docs/pos/planning/WORKFLOW.md), Master-authoritative access; Two different milestones; original freeze preservation. |

Exact production error-code/guard precedence and canonical field bindings require
later wiring review. No case invents an ordering for simultaneously failing guards.
The singular guards below must be demonstrated independently; the faithful
recovered code must equal the genuine original native code and satisfy its documented
business meaning. A changed code cannot be accepted merely because it is another
plausible refusal. Any unresolved field/code/precedence binding stays UNBOUND.
