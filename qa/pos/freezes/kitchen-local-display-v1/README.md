# Local DISPLAY kitchen execution specification

Specification: **kitchen-local-display-v1**, version **1.0.0-candidate**.
State: **REVIEW_READY, NOT_FROZEN**. Every case and qualification is **NOT_RUN**.
Tested revision, execution environment, observed outcomes and execution evidence
are unset. This directory contains requirements-derived expectations, not a
statement about installed behavior.

This bounded specification qualifies genuine local DISPLAY execution for FOOD
preparation. It preserves the existing food-kitchen-execution-v1 expectations,
especially FKEX-PI-03. A separate review must approve and freeze these exact
files before an executor wires or runs them. Versioned corrections retain the
previous specification and explain the independently derived requirement change.

## Sources

Paths below are relative to qa/pos. Section names are stable citations.

| Key | Authoritative input and relevant sections |
| --- | --- |
| QA | AGENTS.md, Independent test-design rules / Required test specification |
| OWNER-LOCAL | requirements/OWNER-DIRECTIVE.md, local scope / Test-design separation |
| OWNER-KITCHEN | requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md, owner decision and preserved authority |
| KEXEC | contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md, Authority and exact work / Required ingress / Permitted drafts and recovery / Current own-check diagnostic read / Verification limits |
| ACTIVITY | contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md, Current authority / Drafts and kitchen capability / Original evidence and compatibility / Explicitly unresolved policy |
| STATION | contracts/LOCAL-KITCHEN-STATION-BEHAVIOR.md, Presentation and discovery / Current authoritative access / Whole-portion Start/Ready / Refusals and observation limits |
| STATION-DECL | contracts/LOCAL-KITCHEN-STATION-DECLARATIONS.md, Existing discovery declarations / Task presentation and authority / Existing Start/Ready declarations / Recorded result and retry identity |
| ACCEPTANCE | requirements/original/POS_ACCEPTANCE_SCENARIOS.md, Kitchen / Identity and ownership / Runtime and recovery |
| OPERATIONAL | requirements/original/POS_OPERATIONAL_SPECIFICATION.md, §2, §5, §6 and §6.1–6.2 |
| BLUEPRINT | requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md, §1, §4.4, §5.1–5.4, §6, §8 and §10 |
| ARCHITECTURE | requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md, §3.1, §7–8, §16 and §18.1/18.5/18.7 |
| QUALITY | requirements/original/POS_TEST_AND_QUALITY_PLAN.md, §2–5, §7, §9–10, §12 and §14 |
| FKEX | freezes/food-kitchen-execution-v1/FREEZE.md; cases.md FKEX-03–08 and FKEX-PI-01–04; fixtures.json recipe_and_price, fixture_cuts and production_integration_families |

Cases and assertions are in [cases.md](cases.md) and the exact synthetic inputs
and expected cuts are in [fixtures.json](fixtures.json). Fixture labels are
business observation labels; they are not invented API fields, native tables,
credentials or execution certificates.

## Qualification boundary

The primary bounded run uses the genuine active Master, production durable
storage, its protected same-device adapter and an authorized production DISPLAY
station projection. It covers the actual stored RESTAURANT and CAFE activities,
each of DINE_IN, TAKEAWAY and DELIVERY, and each required station and service
delivery route. One-station and two-station recipes have the same ingredient
quantities. Genuine support must be owned by the actual Master and match its
execution source and lifetime.

An authentic applied company profile, active configured station/route, recipe,
client session, caller capability flag, proposed outbox row or successful
compilation is insufficient to establish support. Current branch activity,
employee, session, admitted device, ownership, permission, revision and required
recovery/physical-recording resources are independently authoritative.

Successful production station reads must show the exact assigned tasks. A read,
refresh, projection cursor or rendered ticket does not establish acknowledged
preparation start/ready, printer receipt or physical acknowledgment. Preparation
changes require the corresponding acknowledged Master transition. Delivery
metadata may advance according to a bound contract; repeated reads cannot
deduct ingredients, take money or create another independent preparation task.
The declared endpoint delivery evidence is DURABLE_INTENT_NOT_PHYSICAL_ACK.
Configured station discovery is separate from an explicit station assignment and
from genuine execution support.

The independent expected cuts are exact. Two portions consume 2 bread and 300 g
meat, leaving physical stock 8 bread and 1200 g; one station has 2 logical durable
tasks and two stations have 4. Prepayment reserves the same 2/300 without issuing;
SendReserved converts those same allocations once. Task count is a logical
business count. The native issue-row count and delivery-attempt-row count are
UNBOUND and must not be inferred from task or ingredient counts.

## Cases and original coverage

| Case | Bounded behavior | Original scenarios | Engineering gates |
| --- | --- | --- | --- |
| KLD-01 | Genuine positive Send and exact task/issue cut | KIT-01, KIT-02, STK-03, TAX-06 | Q-DB-03, Q-DB-04, Q-RES-02, Q-RES-09 |
| KLD-02 | Assigned station DISPLAY projection and passive repeat reads | OWN-03, OWN-07, KIT-01, KIT-08 | Q-SEC-01, Q-SEC-04, Q-SEC-06, Q-RES-11 |
| KLD-03 | Two-station acknowledged start/ready | KIT-14, KIT-02, OWN-07 | Q-DB-03, Q-RES-01, Q-RES-02 |
| KLD-04 | Prepay then SendReserved without new payment/issue | KIT-15, KIT-12, STK-08, PAY-04, CASH-08 | Q-DB-03, Q-DB-06, Q-RES-02, Q-RES-09 |
| KLD-05 | Duplicate, lost-response and restart recovery | KIT-02, KIT-08, REL-03, REL-04, REL-08, OWN-02 | Q-DB-02, Q-DB-03, Q-DB-04, Q-RES-02, Q-RES-04, Q-RES-09, Q-RES-13 |
| KLD-06 | Exact scope and execution lifetime refusal at every ingress | KIT-01, KIT-15, STK-03, STK-08, PAY-04 | Q-DB-03, Q-RES-01, Q-RES-02, Q-RES-09 |
| KLD-07 | Original execution ownership and Master lifecycle | REL-01, REL-04, REL-06, REL-07, OWN-02 | Q-DB-05, Q-SEC-09, Q-RES-02, Q-RES-04, Q-RES-07, Q-RES-09 |
| KLD-08 | Current permissions, session/device and resource checks | OWN-01, OWN-03, OWN-07, REL-03, CFG-05 | Q-SEC-01, Q-SEC-04, Q-SEC-06, Q-SEC-07, Q-RES-01 |
| KLD-09 | Old UI state, blocked drafts and no hidden submit | OWN-02, OWN-03, KIT-02, KIT-15, REL-03 | Q-NAV-03, Q-NAV-06, Q-SEC-04, Q-UX-01, Q-UX-02, Q-UX-04, Q-UX-05 |
| KLD-10 | Original issued/physical money facts after support loss | KIT-12, KIT-15, STK-08, PAY-03, PAY-04, CASH-03, CASH-08 | Q-DB-03, Q-DB-06, Q-RES-02, Q-RES-09 |

The cited gates are obligations exercised by these cases, not complete gate
coverage. KIT-03–07 cancellation/restoration, remakes and a full Q-UX-07 restaurant
rehearsal remain separately required. This bounded specification neither
reactivates nor revises their designs.

## Layers and variants

L1 arithmetic/state checks may supplement the oracle. Required evidence uses L2
production Master/persistence, L3 protected same-device ingress, L4 real local
application DISPLAY observation and L5 saved retry/race/restart schedules.
Inspect fresh protected production reads from a new connection/process at the
specified cuts. Command results and captured renderer inputs alone are insufficient.

Run N2 first: WAN unavailable, no configured/reachable standby, active local Master.
The local LAN healthy/WAN unavailable N1 variant retains the same expectations.
Apply N3 partition, N4 duplicate/lost-response, N5 process/OS failure and N7 current
permission/source activation where specified. Use deterministic barriers, bounded
timeouts and saved fault schedules; no retry-until-green.

The remote admitted local RPC qualification, named PAPER/printer qualification,
every required production SQLite driver, Windows/macOS/Android/iPhone/iPad roles,
physical OS/KDS/peripherals and owner hands-on acceptance are explicit separate
qualifications in [bindings.md](bindings.md). They remain NOT_RUN/UNBOUND as
applicable and cannot be counted from a local shared slice. Central
implementation and verification remain held.

## Unbound contracts and owner decisions

The station selectors, narrow fields, station-target permission rules, page
bounds, Start/Ready tuple/revision coordinates and passive delivery semantics are
declared by STATION/STATION-DECL and are specified in KLD-02/03. Actual adapter
conversions, original-body/actor/source witnesses, native profile bindings outside
that declared surface, execution ownership/lifetime source representation,
authentic fixture provisioning, instruction/money-fact APIs, successful revision
increments and live/archive resource cardinalities remain UNBOUND. The executor
must provide genuine production bindings while retaining every frozen assertion.
Unknown bindings are not passing tests and do not authorize an accepting default.

Branch activity/channel disable, replacement/draining of existing unsent checks
and broader nonmonetary original disclosure after read revocation remain owner
questions. Native conversions for the declared preparation-only fields remain
public binding questions.
No automatic release, refund, reassignment, fictional rollback or new business
policy is inferred. A current authorization refusal does not destroy previously
committed original effects or occurred physical money evidence.
