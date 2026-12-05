# FOOD activity authority — requirements-derived design v1

Status: **READY FOR FREEZE; NOT FROZEN; NOT RUN**. This is test design, not a
product readiness or verification claim. Freeze the version, cases, fixture
inputs and expected results together before execution. A correction after freeze
needs a separately versioned requirements rationale and preserves this version.

The increment covers current branch authority for exact `RESTAURANT` and `CAFE`
FOOD operations, blocked unpaid Draft/Add when kitchen execution is unavailable,
the Master guards on Send **and** BeginCollection, retained original authority,
retries and compatible history. It supplements #14/#28/#25/#50 and uses the
initial activation/publication prerequisites of #51. Owner/device acceptance is
separate (#61). This design does not close any entire original acceptance row.

- [cases.md](cases.md) specifies the finite case families and variants.
- [fixtures.json](fixtures.json) supplies synthetic business inputs, exact
  publication bytes and independently calculated expected values.
- [coverage.md](coverage.md) maps sources, original scenarios, engineering gates,
  platform/network variants and evidence obligations.

All numerical cases start from an independent fixture reset and a known committed
ledger cut. Only synthetic data and synthetic physical-payment events are used.
No application, central service, build or test was run to prepare this design.

## Observable operations and outcomes

`Draft`, `Add`, `Send` and `BeginCollection` are public behavior names, not newly
invented wire procedures. The executor must bind every exposed supported route
for that behavior to the frozen case. Alternate UI actions, batch routes, the
protected same-device adapter and real RPC have the same business prerequisites.

`BeginCollection` is the protected transition that locks an unsent FOOD payable
and can reserve ingredients before asking for payment. A successful Draft/Add
does not make that transition. Missing kitchen execution must block both Send
and BeginCollection at the Master before their effects; disabling only Send or
an on-screen button is insufficient.

The bounded initial empty-draft profile is explicitly `ACTIVITY_PROTECTED`
under the existing FOOD stock command v2, with `request` holding the existing
empty-draft payload rather than another wrapper. Its success is
immutable typed `food.order.draft_created` under common recorded envelope code
`committed`; these are distinct meanings. Follow-up requires the exact saved
order, actual recorded revision and empty portions. Matching recorded rejection
codes have no follow-up, and malformed details grant no replay/new operation.
Missing/disabled/untrusted current source gives
nonrecording `CURRENT_SOURCE_UNAVAILABLE` after current authorization/resource
admission. No new employee activity-activation grant is needed for authorized
draft creation. Old `CREATE_DRAFT` originals remain exactly recoverable while
fresh old ingress is deferred. Current client intent form version 2 stages
`ACTIVITY_PROTECTED`; legacy form version 1 stages unchanged `CREATE_DRAFT`.
Saved form version and original identity survive retry/restoration literally;
source/capability presence never chooses or silently changes the form version.
FAA-053–062 freeze this bounded behavior; broader
quoted Add/kitchen/payment integration remains separately unbound and unverified.

The fixture outcome names `Z`, `D0`, `D0_SUPPORTED`, `D2`, `D3`, `S2`, `C2`, `P2` and `SP2`
are test notation, not product result codes. Their exact assertions are in
`fixtures.json` and the common assertions in `cases.md`. A refused attempt has
zero business deltas. Complete supported refusal/audit/recovery evidence may be
recorded under existing contracts; this design does not invent whether a FOOD
source denial is durable or nonrecording.

An explicit empty draft has no quotation. A quoted addition pins authentic
catalog selection, exact quantity and authoritative price. Saving it creates
neither a stock promise nor a preparation/payment event. All accepted operations
retain their original actor and the actual branch-applied activity authority.

## Layers and real dependencies

Use the original quality-plan layer meanings, without treating one as evidence
for another:

| Layer | What this design requires | What it cannot establish |
| --- | --- | --- |
| L1 | Finite exact-activity/state/permission truth tables; integer money and exact ingredient quantities; state/effect conservation and stable semantic identity | Native trust, live Master authorization, durable commit, RPC, crash/restart or installed UI |
| L2 | Actual production Master, protected local command/runtime and production Room/SQLite driver; independently read committed source, order, ledger, result and outbox from a fresh connection | Real LAN/client transport or process/device failure merely by recreating a reducer/service |
| L3 | Protected same-device adapter and actual admitted client-to-Master P2pKit RPC; production session/device/permission and native source/history composition | Connected success from codec tests, stubs, a capability flag or an in-memory source/repository |
| L4 | Installed cashier application with the actual Master; blocked/unpaid display, Add, recovery and alternate UI paths; branch-saved versus client-pending state | Platform, persistence or authority completion from screenshots alone |
| L5 | Saved race schedules, real process termination/restart, storage faults, cancellation, lost response and supported local restore | Restart durability from ordinary in-process object replacement |
| L6 | Required physical Windows/macOS/Android/iPhone/iPad and applicable lifecycle/input/peripheral observations | Physical iPhone/iPad acceptance from JVM or simulator evidence |

All business cases with L2/L3 obligations remain unverified until those actual
dependencies run. An unsupported native owner/source/history composition is a
missing prerequisite for a positive case, not a passing simulated integration.
Compilation, source existence, serializer round trips and a passing L1 table do
not close the FOOD workflow.

## Exact outstanding gaps

| Gap | Required boundary or decision | Treatment in this version |
| --- | --- | --- |
| GAP-POLICY-1 | Owner policy for activity/channel disable or replacement and draining existing unpaid unsent checks | Unresolved. No disable/replacement transition is exercised or assigned an accept/refuse policy. No automatic refund, reassignment, reservation release, historical authority or reactivation is inferred. |
| GAP-POLICY-2 | Broader nonmonetary original-result disclosure after read permission revocation | Unresolved. Revocation races inspect committed evidence through a separately authorized audit observer; they do not assert that the revoked employee can or cannot read the original result. Existing narrow monetary-obligation recovery remains separately protected. |
| GAP-NATIVE-1 | Actual native original company owner, authentic branch current source, literal original source selection and supported history/restart/cleanup composition | Required for positive L2/L3/L5 cases. Provision through the real supported native lifecycle; do not make an accepting trust source or fabricate today's read view as original evidence. Missing composition is reported as unavailable/blocked. |
| GAP-FOOD-WIRE-1 | Broader FOOD denial machine codes, exact blocked-state wire field/enum, permission identifiers and otherwise-valid-source fresh legacy ingress code are not defined by the assigned text | The bounded new empty-draft profile explicitly names `ACTIVITY_PROTECTED`, FOOD v2, `request`, `food.order.draft_created` and its nonrecording `CURRENT_SOURCE_UNAVAILABLE`; freeze those exact expectations. Do not extrapolate them to unrelated FOOD actions or invent broader codes. Remaining route/field bindings must expose the business assertions without changing them. |
| GAP-LEGACY-1 | Exact supported older FOOD command/schema/native retained-record fixtures are not enumerated by the assigned contracts | History cases require genuine compatible synthetic original records with their original bytes/digests and reader/version metadata. A designer-created old-schema object is not proof. An absent reader/fixture is blocked, never an accepting legacy bypass or a fabricated passed migration. |
| GAP-EXECUTION-1 | Actual common tests, production Master/storage/RPC, durable history/restart, local restore, installed UI and device evidence | All cases start NOT RUN. Report each required variant separately, with actual source/protocol/schema/config revision and evidence. |
| GAP-CENTRAL-1 | Genuine central registration, publication, synchronization/recovery and central-connected variants | Central implementation and verification remain held pending owner local testing and separate explicit authorization. Local provisioning may qualify already-provisioned behavior synthetically; it does not establish central registration. No fake central service is substituted. |

The empty-versus-absent-versus-other-activity distinction and the permission to
save blocked unpaid drafts are settled requirements, not owner-policy gaps.
Initial activation remains initial only; a newer company publication stays
unapplied. Its mere existence does not resolve GAP-POLICY-1.

## Source citation key

Each case names exact sections of these assigned requirements/public contracts:

| Key | Source |
| --- | --- |
| ACT | [Local FOOD activity authority](../../contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md): Current authority; Drafts and kitchen capability; Original evidence and compatibility; Explicitly unresolved policy; Initial guarded empty-draft integration; Authority and verification |
| OWNER-KITCHEN | [Owner kitchen-availability decision](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md): owner decision and its authorization/source/side-effect restrictions |
| OWNER | [Owner local/independent-verification directive](../../requirements/OWNER-DIRECTIVE.md): local scope and mandatory test-design separation/verification |
| INITIAL | [Initial local branch activation](../../contracts/initial-branch-activity-activation.md): Observable contract; Additive local integration identities |
| PUBLICATION | [Company activity publication](../../contracts/company-activity-publication.md): Required observable behavior; Additive v1 public wire contract |
| ARCH | [Original production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md): §3.1; §§5–8; §11; §§13–15; §19; §§22–23 |
| DOMAIN | [Original domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md): §§4.1–4.5; §§5.1–5.3; §§7–8; §10 |
| OPS | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md): §§1–3; §5; §§6.1–6.3; §§7–10; §11 |
| COMPANY | [Original company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md): §§6–8 |
| ACCEPT | [Original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): named scenario IDs in each case and coverage table |
| QUALITY | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md): §§2–7; §9; §10; §16, with named Q-gates |
| DECISIONS | [Original remaining engineering obligations](../../requirements/original/POS_OPEN_DECISIONS_REVIEW.md): §4, T01/T02/T04/T06/T09/T13 |

Original triggers and expected outcomes are preserved. Links in this package are
requirements citations, not implementation or execution evidence.
