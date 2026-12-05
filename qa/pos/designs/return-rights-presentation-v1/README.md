# Return-rights documentary presentation — version 1

Status: `NOT_RUN`. This is a bounded specification for review and freeze before
execution. No tested revision or runtime evidence is recorded. Preserve this
version when a later contract clarification requires different expectations.

## Scope and inputs

The shared Catalog and Setup documentary pages select the protected current
policy or one retained historical publication. This specification covers their
observable navigation, read-result validation, literal documentary presentation,
session isolation and lack of business actions. It does not qualify an actual
sale or discharge the complete returns workflow.

Source abbreviations used in [cases.md](cases.md):

| Citation | Requirement source |
| --- | --- |
| PRESENTATION | [Protected return-rights documentary presentation](../../contracts/LOCAL-RETURN-RIGHTS-PRESENTATION.md), navigation, result/refusal, literal presentation and credential-lease paragraphs |
| ACTIVATION | [Local return-rights documentary activation](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md), Public commands and reads; Atomic persistence and recovery; Version-one result fields; Acceptance obligations |
| PUBLICATION | [Protected local return-rights publication](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md), Published definition; Version-one public wire boundary; Authority, activation and retained sources |
| CP | [Original company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1, 5, 7, 8 and source/access-date §9 |
| OP | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2 and 8.1 |
| BP | [Original domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1, 2.2, 4.1, 4.2, 4.6, 5.4 and 6 |
| AS | [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), RET and CFG IDs cited per case |
| Q | [Original verification gates](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3, 4.2, 7, 9–12 and 14; exact gate IDs cited per case |
| OD | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), independent verification, preserved versions and unrun-layer rules |

## Fixtures and exact oracle

[fixtures.json](fixtures.json) contains only synthetic, documentary fixtures.
`F-RRP-A` is company-policy revision `"0"`, original local activation revision
`"1"`; `F-RRP-B` is its replacement at company revision `"1"`, original local
revision `"2"`. Their operation, actor, permission-policy revision, recorded time,
notice and periods differ deliberately. History must retain A without borrowing
B's values. `F-RRP-SCALAR` independently covers the largest permitted revision
string; it is not part of the A→B activation sequence.

Each published fixture contains one exact canonical read-result string, embedding
the exact signed-envelope string and ordered definition, plus separate expected
visible values and an independently calculated SHA-256 of the exact RETURN_RIGHTS
domain plus definition bytes. Malformed variants use bounded, frozen edits of that
base, retaining explicit raw/order/duplicate/whitespace violations. The zero-filled signature is a
**controlled-reply placeholder with no trust**. It must never be installed as a
trusted publication or used to claim native signing or activation acceptance.

All seven reasons, three treatments, three exception bases and eleven distinct
category/reason pairs are represented. A retains 14-day change-of-mind and
30-day defective-goods periods with 7-day covered resolution. B uses longer
21/45-day periods and a 5-day covered resolution. Nullable fields remain null;
neither null nor a category exception becomes a zero-day deadline or a blanket
denial. These are documentary values, never calculated sale eligibility.

UI-selection and mutation descriptions in the fixture file are specification
inputs, not an invented production DTO. Only the explicitly named canonical
wire strings claim a production wire shape. Executors bind semantic selections
to the existing shared workflow boundary without changing inputs or outcomes.

## Layer and profile boundaries

| Cases | Layer and dependency | Permitted conclusion after execution |
| --- | --- | --- |
| RRP-001–019, except TARGET-05 | L1 controlled replies, deterministic credential-lease scheduling, shared presentation and observable page state | The listed selector, binding, literal, refusal and UI-isolation behaviors only |
| RRP-019 / TARGET-05 | Unbound downstream delegated-authority obligation, pending a behavior-only nonmonetary restriction contract | Expected refusal retained; no immediately executable L1 model or execution claim |
| RRP-INT-01–02, 06 | L2/L5 genuine Master and production SQLite, fresh committed-state reads, faults/restart/restore | Only the actually executed authorization, retained-source and persistence variants |
| RRP-INT-03 | Genuine installed native company-publication trust | Exact company/domain/signature source proof for the executed platforms only |
| RRP-INT-04 | L3/L5 genuine admitted encrypted RPC and protected same-device adapter | Local transport/admission and current-authority behavior actually exercised |
| RRP-INT-05 | L4/L6 installed CMP apps and named physical devices | Executed application, English/Arabic and lifecycle profiles only |

Each L1 case runs in both Catalog and Setup and with current and historical
selection where the case says both. Literal presentation and status/error text
are checked in English LTR and Arabic RTL. L1 may use one supported runner;
it establishes no Windows, macOS, Android, iPhone or iPad deployment claim.
The required application/device variants for those agreed platforms remain in
RRP-INT-05. N0/N1/N2 require a healthy local Master; N3/N4 cover partition/loss
and delivery faults; N5 covers process/storage/lifecycle failure. No live data
or external legal-source fetch is required or authorized by these fixtures.

Every named case and variant starts `NOT_RUN`. A separate executor records the
tested revision, fixture version, platform/network profile, observed result and
evidence. Controlled replies, compilation, JSON syntax checks and screenshots
alone cannot pass the integration obligations. Central distribution/registration,
complete return qualification and owner acceptance remain separate obligations.

## Traceability limits and open execution facts

| Original reference | Documentary contribution in this design | Remaining obligation |
| --- | --- | --- |
| RET-01 | Protected local documentary read with WAN absent | Actual offline return must use original local sale and remaining entitlement |
| RET-09/13 | History and current policy do not rewrite original promises or imply eligibility | Actual refundable allocations, promised/applicable rights and escalation remain separate |
| RET-10/11 | No invented proof, customer receipt date or deadline | Transaction-backed evidence, receipt/delivery/timezone and claim/deadline recording |
| RET-12 | Food exception coexists with defect/merchant-fault review | Actual remedy/disposition without ingredient restoration |
| CFG-05/06 | Hints and direct IDs do not bypass protected reads; no stale content release | Real Master permission activation/revocation, projection and endpoint enforcement |

The assigned public contracts resolve result, locale and exact permission-target
decisions. TARGET-05 remains explicitly unbound: CP §1 and BP §4.1 require general
delegation limits, but neither assigned command/read contains amount/percentage
nor defines a concrete additional nonmonetary delegated-authority restriction.
The symbolic `delegationCeiling: "DENY"` does not supply such a policy fact.
Its expected refusal remains a downstream obligation requiring a separate
observable authority contract or currently activated restriction fact before
execution; no amount, numeric threshold or owner-only read condition is invented.
Exact target denies in the other variants already have explicit bindings.
Executor bindings, exact supported
OS/device models, installed trust prerequisites and runnable integration routes
must be recorded before those layers run; they are not permission to substitute
accepting trust, in-memory persistence or a fake central service. Activation
command CAS/duplicate/signing matrices and complete original scenario/gate
coverage are not represented as satisfied by this read-only specification.
