# Approval-backed unpriced arrival — v1

Additive complete-workflow acceptance specification for #13/#52/#59.
**FROZEN; every case/variant NOT_RUN; production bindings UNBOUND.** This packet
adds genuine approval issuance, one-use consumption and original-history joins to
the already specified cost-free Record → Qualify → Reject → Dispatch journey.
It preserves the earlier QAM and UAD2 freezes, including their refusal expectations.

Seven cases use the exact 24 A/6 B → qualify 10 A → reject 4 A → dispatch 3 A
quantity journey. A finishes at 14 uninspected held, 6 passed held, 1 rejected held
and 3 dispatched; B remains 6 uninspected held. Current held total is 27. All four
actions remain `UNPRICED_UNRESOLVED`. Regular inventory quantity/value, existing
reservations, invoice/payable/payment, drawer/safe and PO receipt allocation stay
unchanged. Approval does not turn inspection or held goods into priced acceptance.

`cases.md` fixes observable acceptance outcomes; `fixtures.json` fixes exact
semantic inputs, actors, revisions, document bytes/digests, rule choices and
schedules; `FREEZE.json` binds these bytes before execution. Generated approval,
session and partial-source identities are captured through named fixture aliases;
they are not manufactured native proofs or prescribed identity algorithms.
This directory is the version-1 packet; its freeze ID is
`arrival-approval-workflow-v1`. Shared digest templates expand the exact frozen
JSON-pointer/action-field references before canonicalization, as declared in
`digestContract`; all 24 digests bind specification facts, never approval authority.

## Requirements and preserved sources

| Ref | Exact source/section | Original scenarios and gates |
| --- | --- | --- |
| R1 | `qa/pos/requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md`, §§1–4, 6, 8–9 | PUR-01/03/04/06/11/16: custody, inspection, exact units, separate financial documents, evidence and atomic recovery |
| R2 | `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`, §1, §§6/8 | CFG-02/03/04/05: bound grants, company-named equality exception, current policy, inline identity and original history |
| R3 | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, §§2.1–2.2, 4.2, 4.5, 4.8–4.9, 5.1–5.4, 7–8 | Stable actor/action/operation/content, current admission/authentication, one durable result/audit/journal/outbox and coherent history |
| R4 | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md`, purchasing, identity and recovery tables | PUR-01/03/04/06/11/16; OWN-01/02; REL-03/04/09/10 |
| R5 | `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md`, §§2–5, 7, 9–12, 14 | Q-DB-03/04/06/09; Q-SEC-03/04/05/06/09; Q-RES-01/02/04/08/09/10; Q-UX-05 |
| R6 | `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md`, §§2/5/12; `qa/pos/requirements/OWNER-MASTER-AUTHORITY.md` | Own approver authentication without changing cashier identity; serialized current Master checks; history is no new grant |
| B1 | `qa/pos/contracts/unpriced-arrival-direct-workflow.md`, Physical meaning, Authorization and original evidence, Consistency | Cost-free dispositions and permanent interlocks; approval routes remain required beyond direct execution |
| B2 | `qa/pos/contracts/purchasing-documentary-intake.md`, Authority/access, Public requests/identities, Explicit bounded profile, Preservation | Exact completed originals, separate capture/read/export rights, immutable original history and no capture qualification |
| B3 | `qa/pos/contracts/catalog-release-source.md`, CSR-05/08/09/10; `qa/pos/contracts/LOCAL-EMPLOYEE-POLICY-VOCABULARY.md`, public verbs | Genuine protected release/member sources; exact current authorization; public PERFORM/REQUEST/APPROVE distinctions |
| F1 | `qa/pos/freezes/qualified-arrival-matching-v1/`, QAM-01–05 and source-manifest M1–M7 | Selected complete rule, real PERFORM proof, independently expected requirement, ordered originals, retention; comparison alone grants nothing |
| F2 | `qa/pos/designs/unpriced-arrival-direct-workflow-v2/`, UAD2-01/03/04/05/06/07 and fixtures | Preserved physical journey, money/stock baseline, source/original selectors and no direct bypass of approval modes |
| O1 | `qa/pos/requirements/OWNER-DIRECTIVE.md`, mandatory separation/local scope; `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md`, complete directive | Required production non-device verification; #63 runtime campaign, #61 owner acceptance; central implementation and verification held |

F1 is at its actual `freezes` path. No earlier file or expected result is revised.
F1 QAM-02 makes **NamedSelf a Separate route with an explicit named equality
exception**: R/R is allowed only when R is named for this action; distinct R/A
remains eligible. This packet tests both outcomes. Rule/mode labels and fixture
JSON keys do not assert additional serialized APIs.

## Whole-case prerequisites and observation

Before a positive action, obtain genuine current Master employee/session/device
authority, authentic signed purchasing-rule/publication/retention installation,
actual current supplier/SKU/product/catalog/warehouse sources, and protected
completed original bytes/history. Independently select the action's original
requester, exact target/related revisions, ordered manifests and normalized
semantic requirement. Obtain the actual approval from the approver's own local
authentication and the real approval/evaluator flow. A supplied proof, current
projection, document hash, carrier or `NO_MISMATCH` cannot create any prerequisite.

Read the genuine issuance → consumed operation → custody/source/qualified-use and
retention → original result/audit/journal/outbox joins through fresh authorized
production views. Count distinct logical operation origins, not private table
rows. Captured document bytes have no receiving authority until the protected
action legitimately binds them. The active UI and command actor remain R; the
approver's authentication does not replace R, adopt R's pending command or change
drawer ownership.
Record selects A and B; each partial follow-up selects A only. Original B facts
remain preserved parent-arrival context, not a new current B approval dependency.

Required unit and non-device L2/L3/L5 integration must use real production
authentication/approval, business handlers, durable persistence, protected
same-device adapter and genuine supported local RPC. Pure matching, inert identity
carriers and projection tests are narrower observations and cannot pass a complete
case. BASE-OFFLINE means N0/N1/N2; N3–N5/N7 add saved partition, retry, failure and
activation schedules. There is no central service stand-in for the held phase.

## Explicit unbound lanes

Actual approval issuance/consume/history APIs, normalized wire codec, error
projections, clock/expiry contract, native proof/key/session storage and authentic
publication/history readers remain **UNBOUND**. Fixture semantic digests declare
their own canonical representation; they are not bank proof, native signatures or
asserted production wire goldens. Bind a published behavior-only contract before
execution while retaining all semantic equal/different fields and frozen outcomes.

Current actual requester and approver grants must be checked, as required by
F1 QAM-05. The sources do not define whether the approving interactive session
must remain open after a valid grant is issued; no session-continuity default is
invented. Issuance requires the approver's own valid authentication. Later consume
requires current requesting session/device, actual approver authority and an
unexpired/unrevoked/unconsumed action-bound grant under the real bound contract.

Partial-source IDs/revisions come from the actual preceding committed source and
protected prior read. Their exact identity/revision is pinned before approval;
the specification does not prescribe a child-ID algorithm or fabricate a native
historical cut. Missing/corrupt/unsupported history has explicit refusal/unknown
outcomes, not a permissive decode or a guessed historical migration fixture.

Installed emulator/simulator/physical/native runs remain separate NOT_RUN lanes
in #63 for Windows, macOS, Android, iPhone and iPad as Master and Client, including
one-device hosting. Actual minimum OS/CPU/driver/device remains UNBOUND. #61 is
owner acceptance. Unrun native campaigns do not waive required non-device
integration or hide implementation defects. No result here establishes local
readiness; central implementation and verification stay held.
