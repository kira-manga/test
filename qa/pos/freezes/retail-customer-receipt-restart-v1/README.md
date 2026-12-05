# Retail customer-receipt restart, history and restore — v1

Design status: **FROZEN_V1**. Freeze status: frozen on 1 November 2026. Case count: **9**.
Every application, integration, platform and owner outcome is **NOT_RUN**.
Tested production revision, executable bindings and evidence: **UNBOUND**.

This specification preserves the observable history of accepted counter-receipt
observations and conclusive ordinary refused requests across restart and supported
local restore. Both initially provisioned and subsequently enrolled employees are
required variants. The current Master must retain the complete activated account,
credential, grant, admission, policy and authority state; historical authorization
and original collector attribution cannot substitute for current access.

The independently calculated quantities, money, timestamps, identity relationships
and count boundaries are fixed in [fixtures.json](fixtures.json).
[cases.md](cases.md) fixes actions and observable oracles. These are semantic test
fixtures, not a claimed public wire format or native database image. A separate
executable binding must use genuine production services, durable storage and local
communication, preserving the expected results.

## Requirement references

| Alias | Source and sections used |
| --- | --- |
| C-SCOPE | [Receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md), “Scope and authority” |
| C-WRITE | Same contract, “Public write contract” |
| C-RECOVERY | Same contract, “Success, failure and recovery” |
| C-READ | Same contract, “Protected read contract” |
| C-WORKFLOW | Same contract, “Required verification / Shared application workflow” |
| C-CHECKS | Same contract, “Required verification / Automated and owner checks” |
| D | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 2.1–2.2, 4.1–4.2, 4.4, 4.6, 5.1–5.4, 7–8 |
| O | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2, 5–6, 8–8.1 |
| P | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1–2, 5, 7–8 |
| S | [Original scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): RET-01/02/09/10/11/12/13, OWN-10, REL-01/03/04/08/09/10, CFG-05, UX-04/06/07 |
| Q | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–10, including the case-specific gates in cases.md |
| T | [Original traceability](../../requirements/original/POS_TEST_TRACEABILITY.csv), the corresponding scenario rows |
| OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory independent verification; [original manifest](../../requirements/original-manifest.json) identifies the archived requirements |

Return/remedy sources establish documentary preservation and separate stock,
money and entitlement treatment. Complete fulfillment, remedy qualification,
deadline selection and multi-date returned-quantity attribution remain unverified.

## Execution obligations

Use real production local persistence/runtime (**L2**), both the protected
same-device adapter and real admitted-client P2pKit services (**L3**), and fresh
processes/connections after restart. Application history, original-operation
recovery, purpose selection and protected caches also require **L4**. Kill/restart,
duplicate/lost responses, changed access and restore require **L5**. Supported OS
lifecycle, actual power/device shutdown and restore rehearsals require **L6**.
Pure domain, codec and controlled-port checks cannot satisfy these obligations.

For every case, instantiate both `FOUNDER` and `ENROLLED` from the fixtures.
Run with WAN/central unavailable and no standby (**N2**), then the specified
client partition/lost response (**N3/N4**), process termination (**N5**), local
restore (**N6**) or activated permission change (**N7**) variants. A healthy
provisioned branch continues under its current activated policy without a recurring
wizard or cloud lease. Current local authority is required in every variant.

Required roles are **ALL-MASTER / ALL-CLIENT**: Windows, macOS, Android, physical
iPhone and physical iPad. Recovery and role-change workflows retain their explicit
critical platform variants, including the required master/client matrix from Q§4.3.
One-device operation uses the protected same-device adapter. Every unavailable
platform/device variant remains NOT_RUN; a simulator does not establish physical
iPhone/iPad acceptance. Local restore uses an authorized coherent local recovery
source; central implementation and verification remain held.

Capture the actual tested revision, fixture binding/version, platform, storage
driver/durability settings, admitted identities, current activated policy, fault
schedule, before/after committed evidence, original operation result, accepted
event/head identities and stock/money/entitlement reconciliation. Outbox delivery
attempts may legitimately progress; retries must retain the original job/evidence
identities. Owner hands-on acceptance is separate and NOT_RUN.

## UNBOUND items and decisions

| Binding | Required clarification or executable work before its affected check |
| --- | --- |
| B-WIRE | Exact request/quantity encoding, normalized result schema, canonical receipt success code, refusal enum/code names and safe message/detail fields. COMMITTED/REJECTED and the named refusal classes below are semantic outcomes, not invented native receipt enums. |
| B-SOURCE | Genuine normalized paid-retail Finalize/original-portion fixture provisioning and actual native event/head/result/audit/outbox bindings. No inferred or fabricated payment/finalization provenance. |
| B-AUTHORITY | Complete current account/enrollment/credential/grant/device/policy/lifecycle state, legitimate local synthetic provisioning, scoped recovery access and qualified protected credential/key recovery. No credentials appear in these fixtures. |
| B-FAULT | Production persistence/transport commit boundary, safe synthetic-copy corruption, process/OS termination and coherent supported backup/restore bindings. |
| B-BYTES | Closed canonical request and stored-aggregate encodings for exact 8 KiB and 64 KiB boundaries. No padding assumption or guessed byte length is frozen. The event-count case requires an independently established byte-safe binding before execution. |
| B-UNAVAILABLE | Exact safe public result codes for unavailable originals, inconsistent heads/events and unavailable current authority; integrity/compatibility detection and missing-tail disclosure. The distinction from NotRecorded and success is fixed. |

The 64-event numeric boundary is independently specified. Byte exact-fit and
aggregate/original-portion capacity encoding are UNBOUND; this design supplies no
passing claim for them. Any new public clarification must preserve this version
and document a separately versioned change before execution. An executor cannot
replace a durable refusal with a later successful reevaluation or weaken source,
authorization or no-effect assertions to fit an implementation.
