# Received no-admission retirement — supplemental tests

Version 1 contains 12 bounded cases, all NOT RUN. [cases.md](cases.md) and
[fixtures.json](fixtures.json) define the inputs, actions and expected outcomes.
[freeze.json](freeze.json) freezes them before execution.

This increment concerns an actually received response for one exact retirement
invocation that was not accepted and cannot execute later. It supplies no approval
receipt, current usability, permanent retirement, expiry, business absence or
replacement authorization. Original scenarios and other frozen designs are unchanged.

## Requirement references

| Key | Source and sections |
| --- | --- |
| R1–R7, RL | [Received no-admission contract](../../contracts/LOCAL-APPROVAL-RETIREMENT-NO-ADMISSION.md), Observable requirements 1–7 and Explicit remaining limitation |
| B | [Domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §3 private pending storage; §4.2 approvals/pending operations; §5.1–5.4 identities, durable results, recovery/errors; §10 compatibility; §11 scenario mapping |
| P | [Policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1 current authority and bound approvals; §4 manual discounts; §8 recovery/UI |
| Q | [Test/quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §3 layers; §4 fixtures/profiles/platforms; §5 failure/retry variants and case-specific Q-gates |
| OM | [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), all requirements |
| OD | [Local verification](../../requirements/OWNER-DIRECTIVE.md), local scope and test-design separation |
| OV | [Deferred runtime testing](../../requirements/OWNER-DEVICE-VERIFICATION.md), all requirements |
| OS | [Original manifest](../../requirements/original-manifest.json), original source identity |

B §11 maps the applicable original families CFG-01–08, REL-01–10 and UX-01–08.
These are family references, not closure claims for individual original scenarios.
Supporting Q-gate references do not mean this supplement completes the whole gate.

## Fixture and evidence meaning

Fixture aliases are logical values, not proposed production API fields, enum names
or procedures. Bind them consistently to existing valid public types while preserving
equality/distinctness, command content, revisions, confirmation and numeric values.

An invocation binds selected approval, original business operation, exact unapproved
command and confirmed preview. Preserve original input, actor/session/drawer,
issuance receipt and prior history. A reply may carry coordinates or obtain them
from its immutable request context; duplicated DTO fields are not required.
Invocation/dispatch origin still matters: coordinate equality from another request
cannot fence a waiting request or an earlier accepted copy.

Unresolved means lookup-only: no new retirement, reissue, replacement or business
submission because of that state. Request not accepted describes only the saved
completion of that invocation; its recovery actions are separate explicit retirement
retry or authorized lookup. Neither state grants REQUEST, APPROVE or PERFORM rights.
Fresh authorized recovery credentials do not retag historical actor/session/drawer.

| Evidence | What it establishes |
| --- | --- |
| Public representation | Existing DTO/serializer distinction; no claim about actual endpoint admission or fencing |
| Controlled client | Real gateway/controller behavior for supplied replies/failures; no claim that the Master produced those replies |
| Real client journal | Production private persistence with the actual driver, new store instance and fresh connection; reopen alone is not process/power-loss evidence |
| Whole/native endpoint | Actual authenticated endpoint, transport, storage and platform schedule; UNBOUND in this increment unless separately bound and actually executed |

Core execution may wire the frozen cases to the existing production controller,
gateway, scheduler and real private journal. Do not invent production API, substitute
an in-memory repository for durability, or weaken exact invocation binding.
ARNA-12 documents UNBOUND endpoint/transport guards and the safe client observations;
it does not require a new lost-negative service or a native business campaign.

## Scope and execution limits

Use synthetic already-provisioned local data only. Central implementation and
verification remain held. No positive native business acceptance, full replacement
ceremony or owner/peripheral acceptance is claimed.

Core local variants use N1/N2 (no central dependency); case-specific N3/N4/N5/N7
cover interruption, delivery, reopen and current permission changes. Bind only actual
available public behavior. Use deterministic barriers/deferred replies and the finite
actions in each case; drain the controlled scheduler once after inputs. No sleep-based
race oracle or retry-until-green. Record outbound counts by action type.

Record target, minimum OS, driver/adapter and actual evidence boundary per run.
Applicable Windows/macOS/Android/iPhone/iPad and supported driver obligations from
Q §4.3 remain unchanged. Unrun native/device variants remain unverified under OV.
The short duplicate/navigation cases do not replace Q-NAV-03 capacity or physical
gesture/lifecycle qualification.

Before execution, identify the existing public reply/request association and journal
reopen path. A supported old record with no invocation identity is required for a
real ARNA-06 compatibility variant. ARNA-07 requires a known uncommitted save failure.
Where these cannot be bound, record UNBOUND/BLOCKED, not PASS. Supplied receipts are
preservation fixtures, not evidence of endpoint authenticity.

Lost-negative recovery requires genuinely durable per-invocation terminal disposition
and late-execution fencing. Request IDs, unconsumed issuance and current absence do
not supply it. It remains UNBOUND and NOT VERIFIED.

Preserve version 1 and report actual PASS/FAIL/BLOCKED/NOT RUN results separately.
A specification correction requires a new independently sourced version and rationale;
retain the old expectation and any observed failure.
