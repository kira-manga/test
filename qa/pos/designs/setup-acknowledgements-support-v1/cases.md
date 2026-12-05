# Setup acknowledgements support — independently derived cases v1

Status: **FROZEN INDEPENDENT EXPECTATIONS v1 — NOT EXECUTED**

Date: 2026-11-09
Scope: the E3-005 supporting capability: explicit delivery acknowledgement of the
saved original setup result, business go-live, protected setup read and result
recovery, under current authority, exact-original binding, atomic durability and
training/branch/client isolation.

This file is an independent expectation specification. It is not a runtime PASS,
not implementation acceptance, and not a claim that a source or test harness
exists. **ACK** below means the product's explicit acknowledgement of delivery of
the saved original setup result. It is not a central-ingestion or transport
acknowledgement.

Authoritative inputs used: `qa/pos/AGENTS.md`; `requirements/OWNER-DIRECTIVE.md`;
`requirements/original-manifest.json`; the original requirements under
`requirements/original/` (excluding the prohibited historical review/evidence
files); the assigned public contract
`qa/pos/contracts/setup-acknowledgements-support-v1.md`; and the permitted
predecessor `qa/pos/designs/original-setup-readback-v1` only as expectation
context. No application source, diff, implementation-derived test, build log,
implementation review, campaign state/ledger or sibling design output was read.
The repository-framing `qa/pos/README.md` was seen but is not used as a behavioral
authority.

## Source references

Paths in the original-requirement rows are relative to
`qa/pos/requirements/original/`. Contract paragraph numbers refer to the numbered
"Observable supporting behavior" items.

| Ref | Source | Requirement used |
| --- | --- | --- |
| C1–C10 | `setup-acknowledgements-support-v1.md` ¶1–¶10, lines 11–51 | Distinct facts; current action grants; responsible go-live actor; operation identity/digest/retained result; exact-original/scope/environment/current-master binding; genuine readiness; atomic production commit; read/ACK separation; training/client isolation; additive compatibility. |
| C11 | Same contract, "Required independent cases before execution", lines 53–59 | Required independent coverage; unbound assertions stay blocked, never PASS. |
| O1 | `POS_COMPANY_POLICIES_AND_CATALOG.md` §7 lines 123–136 | Resumable setup; isolated training; opening stock/float; responsible user's go-live acknowledgement and auditable setup record; no recurring wizard; missing required capability versus optional feature. |
| O2 | `POS_COMPANY_POLICIES_AND_CATALOG.md` §1 lines 9–23 | Explicit grants and limits; approvals bind requestor/approver/action/version; current activated policy on every command and protected query; tokens are not permanent authority; offline pending policy. |
| O3 | `POS_ACCEPTANCE_SCENARIOS.md` UX-01–UX-04, UX-06–UX-07, lines 206–212 | Stable resumed setup/import; correct opening ledgers; training/live isolation and auditable live setup; offline provisioned branch; original actor/operation preserved across account change/retry; logout does not end master work. |
| O4 | `POS_ACCEPTANCE_SCENARIOS.md` REL-04, REL-10, lines 134 and 140 | Restart after local commit before response recovers original result/actors; disk-full/power interruption is all-or-none with no false success. |
| O5 | `POS_ACCEPTANCE_SCENARIOS.md` CFG-02/03/05/07/08, lines 147–153; OWN-01/OWN-02, lines 30–31 | Stale/wrong approval rejected; no self-elevation; current policy/revocation enforced, offline intent visibly pending; acknowledgment does not create effects; cross-branch accounts and account-switch isolation. |
| O6 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §2.1 lines 31–32; §2.2 lines 50–52 | Stable operation identity before first mutation, never reused with another payload/actor; trusted scope; immutable posted actor/operation context. |
| O7 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §4.1 lines 94–102 | Branch users, role permissions, device enrollment, recovery delegation and `BranchSetupRecord`/`ImportBatch`; live and training roots cannot mix. |
| O8 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §4.2 lines 110–113 | Local sessions/revocation, single-use or bounded approvals, pending-operation recovery tied to original account or explicit supervisor grant. |
| O9 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §5.2 lines 272–285 | Trusted session supplies actor/scope; semantic digest; same operation returns stored result; changed payload/actor conflicts; recheck current authority inside writer transaction; commit then respond. |
| O10 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §5.3 lines 289–297 | Committed/rejected/in-progress/not-recorded/unknown distinction; authorized projection; supervisor recovery requires explicit permission and audit without changing original actor/custody. |
| O11 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §7 lines 335–347 | `(branchId, operationId)` deduplication across authority epochs; journal retains original actor/result; durable, idempotent recovery. This is not the product delivery ACK. |
| O12 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §8 lines 353–366 | Current master/assignment/lifecycle; recovery preserves original actors and operation results; no stale bearer-token resurrection or private-key cloning. |
| O13 | `POS_TEST_AND_QUALITY_PLAN.md` lines 44–60, 62–108, 118–127, 151–159, 170–176, 185–196, 200–219, 228–242, 255–264 | L2/L3/L5/L6 real-path layers; fixtures and N2–N7 profiles; duplicate/failure/restart matrix; Q-DB-01–06/08; Q-SEC-01–09; Q-RES-01/02/05/06/07/09/10/13; Q-UX-06; Q-NAV-07; Q-BE-08. |
| O14 | `requirements/OWNER-DIRECTIVE.md` points 3, 5, 6, 10, 13, 14, 16, 19 | Independent design; production-path acceptance; duplicate/concurrency/lost-response/restart/permission-change/session-revocation coverage; unrun stays unverified. |
| O15 | `POS_ACCEPTANCE_SCENARIOS.md` "Completion evidence", lines 215–219 | Record revision, fixture, platform role, network, observed ledger/audit changes; repeat boundary cases at commit transitions. |
| P | `designs/original-setup-readback-v1` OSR-001–OSR-006, OSR-I1–OSR-I6, OSR-U1–OSR-U4 | Permitted predecessor expectations only. OSR-U1–U4 remain undecided and are not resolved here. |

## Synthetic fixture keys

These are observable facts, not a proposed production schema, API, wire format,
canonical byte form or status enum. IDs are synthetic. `S1` uses the same sentinel
arithmetic as the permitted predecessor only for continuity.

| Key | Concrete synthetic facts |
| --- | --- |
| **BASE-CUT** | Exactly 1 installed setup root and 1 master assignment for organization O1/company C1/branch B1; original setup operation, original actor `US`, import and opening source IDs unchanged; authority epoch `1`; sentinel SKU `SETUP-SYNTH-001` with 3 base units at EGP 25.00 unit cost; 3 × 2500 = 7500 minor = EGP 75.00; opening drawer float EGP 500.00 (50000 minor); supplier opening obligation EGP 0; sale/revenue count and amount 0; no unresolved operation. |
| **S1** | BASE-CUT original installation I1 with saved opening checkpoints durably complete on current master `M1`; delivery ACK absent; business go-live absent; not training; current policy `P0` grants no new ACK/go-live action. |
| **S1A** | S1 plus one committed delivery ACK of I1's saved result by `UA`; no go-live. |
| **S1L** | S1 plus committed business go-live by `UG` with go-live audit `A-G`; no delivery ACK. |
| **S1P** | S1 where at least one required go-live prerequisite is actually unknown, in progress, or incomplete: native installation settlement, required configuration, import settlement, or opening settlement. The exact native representation is unbound (U2). Optional absent standby is not a missing required prerequisite. |
| **S1C** | A distinct saved original for B1 whose public/display identity claims to be I1 but whose setup operation, checkpoint/source IDs or original actor differ. It is not the same saved original; exact identity/digest comparison is unbound (U5). |
| **S2** | A distinct durable original installation I2 for branch B2, with its own setup operation, setup actor, checkpoints, identities and sentinel cut; no shared setup/ACK/go-live fact with S1. |
| **T1** | A training dataset for B1 in a distinct database/identity/transport namespace, containing a completed synthetic training sale/return/close; no live ledger, live fiscal submission or live sync route. |
| **M1 / M2 / M1-old** | `M1` is the current admitted master assignment for B1 at epoch `1`. `M2` is a separately approved replacement at a new epoch. `M1-old` is the retired/stale old master after approved replacement. |
| **D1 / D2 / D3 / D4 / D5** | `D1` admitted current B1 master device; `D2` admitted B1 client device; `D3` unadmitted device; `D4` retired B1 device; `D5` device of B2. |
| **Sessions** | `SV` valid current session for the named local employee on D1; `SR` revoked session; `SX` expired session; `SC` central-administration session (not a branch-local employee session). |
| **Actors** | `US` original setup actor; `UA` local employee explicitly granted only the delivery-ACK action; `UG` local employee explicitly granted only the business-go-live action; `UR` local employee explicitly granted only protected setup read/result recovery; `UB`/`UH` other local employees with only the stated ACK/go-live grant; `UX` branch manager/administrator with no new-action grant; `UC` central company administrator; `UV` employee whose grant/session is revoked before an attempt; `URec` explicitly scoped recovery supervisor with audit. |
| **Policies** | `P0` activated pre-increment baseline with no new ACK/go-live grant. `PA` = P0 + explicit ACK action to UA only. `PG` = P0 + explicit go-live action to UG only. `PR` = P0 + protected read/result recovery to UR only. `PAG` = P0 + ACK to UA, go-live to UG, read/recovery to UR, as three separate grants. `P-REV` = PAG after atomic current activation revokes UA's ACK and UG's go-live. Existing unrelated grants/denials remain unchanged in every policy. |
| **LIVE / TRAIN** | `LIVE` is the production-equivalent durable local store and current master for B1, typical profile N2 (central unavailable, no standby). `TRAIN` is T1's separate store/namespace with no route into live ingestion, fiscal submission or live receipt numbering. |

## Execution and oracle rules

- **Production path.** Every case marked L2/L3 is a production-path case. Running
  it only against L1 pure-domain code, an in-memory repository, a mocked policy
  service, a fake readiness service, a caller-supplied `ready` flag, or a mocked
  action boundary is a **FAIL**, not a PASS. A green unit test is not evidence for
  these cases.
- **Independent observation.** Setup roots, assignments, user/recovery identities,
  ACK and go-live facts, operation results, audit, journal identity and the
  sentinel ledger are checked through an independent authorized production
  persistence/read view, before and after each action. The action's own return
  value is not the sole oracle. Public projections may expose fewer fields; a
  missing public field is not proof of absence unless the independent view
  verifies it.
- **No-effect arithmetic.** Unless a case explicitly requires an ACK or go-live
  fact, every rejection/denial/unknown/no-effect path leaves BASE-CUT exactly
  unchanged: 1 setup root, 1 master assignment, epoch `1`, the same identities and
  checkpoints, 3 units, EGP 75.00 inventory value, EGP 500.00 float, EGP 0 sales
  and revenue, 0 supplier opening obligation, and no new unresolved operation.
- **Unbound native facts.** If the actual production/native surface cannot prove a
  required prerequisite or the native status is undecided, the native assertion is
  **BLOCKED**, never PASS. The non-native product, authority and no-effect
  assertions still run and are mandatory. A mock may not fill the gap.
- **No accepting default.** `OPERATIONAL`, `RUN`, a UI indicator, a caller boolean,
  a default policy value, an omitted ceiling, or a mock health/readiness response
  is never proof that a required go-live prerequisite is settled. Accepting any of
  them as readiness is a FAIL.
- **Platform scope.** `ALL-MASTER` means Windows, macOS, Android, physical iPhone
  and physical iPad, each using its real platform provider. Simulator/JVM-only
  evidence does not satisfy a physical iPhone/iPad or native persistence
  requirement. L6 physical/peripheral results remain separate and unverified until
  actually exercised.
- **Versioning.** These expectations are frozen before execution. A correction
  requires a separately derived, separately versioned rationale; the old result is
  retained. No expectation may be weakened to match observed behavior.

## Cases

### SAS-001 — Installation, ACK, go-live, read, login and RUN remain distinct

**Fixtures:** S1, P0, PR. **Sources:** C1, C7, C8; O1, O3; P OSR-001/OSR-I2.
**Mapping:** UX-01, UX-04, REL-04; Q-DB-02, Q-RES-02.
**Layer/platform/profile:** L2/L3/L5 and L4 product boundary; ALL-MASTER; N2, N5
restart.

**Preconditions:** S1 is durably installed. `UR` has `PR` and a valid `SV` on D1.
`UA` and `UG` have valid local accounts but no ACK/go-live grant. `M1` is current.

**Actions:**
1. Authenticate `UR`; keep the session; start/observe the operational runtime.
2. Request the protected setup read twice; restart the same still-authorized
   runtime; read again. Do not invoke ACK or go-live.

**Required effects:** The read identifies I1, `US`, epoch `1`, the saved import/
opening checkpoints and BASE-CUT. Login, runtime start and read create no ACK or
go-live fact, actor or audit, and do not install, import, provision credentials or
replace an owner.

**Required no-effects:** BASE-CUT unchanged; ACK absent; go-live absent; no new
setup root or recovery identity.

**Known / unbound:** K1, K7. Exact read projection/status is U1; native envelope
lifetime is U3. **Blocked if:** only L1/in-memory behavior is exercised.

### SAS-002 — Explicit delivery ACK of a not-live original is not go-live

**Fixtures:** S1, PA. **Sources:** C1, C2, C4, C6, C7, C8; O1, O3; P OSR-002.
**Mapping:** UX-01, UX-03, UX-04; Q-DB-02, Q-RES-02.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N5 restart, N4
duplicate reply.

**Preconditions:** S1; `UA` has `PA` and valid `SV` on D1; no go-live grant.

**Actions:** Explicitly acknowledge delivery of I1's saved original result once.
Withhold the reply and repeat the same operation; restart and inspect through the
authorized view. Do not invoke go-live.

**Required effects:** Exactly one ACK fact for I1, attributed to `UA`, with a
durable retained result and audit, committed atomically through production
storage. The saved setup result and evidence remain available. Go-live remains
absent with no go-live actor.

**Required no-effects:** BASE-CUT unchanged apart from the ACK/result/audit;
no reinstall/import, new credentials, new owner, or stock/float/sales movement.

**Known / unbound:** K2, K6, K7. Exact ACK return/status is U1. Native envelope
retention/consumption is U3 and is not asserted (see X-1).

### SAS-003 — Go-live does not require prior delivery ACK

**Fixtures:** S1, PG. **Sources:** C1, C2, C3, C6, C7; O1, O3.
**Mapping:** UX-01, UX-03, UX-04; Q-DB-02, Q-RES-02.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N5.

**Preconditions:** S1 with all required prerequisites actually settled; `UG` has
`PG` and valid `SV` on D1; delivery ACK is absent.

**Actions:** Perform business go-live once; restart and inspect.

**Required effects:** Go-live is committed with `UG` as the responsible local
actor and an auditable setup record. Delivery ACK remains absent; go-live does not
implicitly ACK.

**Required no-effects:** BASE-CUT unchanged; no ACK fact; no central registration,
health proof, employee sign-in, financial posting, fiscal document, training
promotion or native qualification.

**Known / unbound:** K2, K8, K9. Exact go-live return/status is U1; prerequisite
proof representation is U2; central/native mechanisms are U9.

### SAS-004 — An already-live original can receive ACK without changing go-live

**Fixtures:** S1L, PAG. **Sources:** C1, C2, C7, C8; O1, O3; P OSR-002.
**Mapping:** UX-03, UX-04; Q-DB-02, Q-RES-02.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N5.

**Preconditions:** S1L is live under `UG`/audit `A-G`; `UA` has `PAG`'s ACK grant
and valid `SV`; `UR` has its separate read grant; `UA` is not the go-live actor.

**Actions:** Explicitly ACK delivery of the saved original result; read again;
restart.

**Required effects:** A separate ACK fact attributed to `UA` is committed. The
go-live fact, its original actor `UG`, and `A-G` remain unchanged. The original
setup result and evidence remain retained and recoverable; ACK does not perform a
second go-live or replace the original actor.

**Required no-effects:** BASE-CUT plus the original go-live and one ACK; no second
go-live, no actor/audit rewrite, no financial/central/training effect.

**Known / unbound:** K2, K6, K7. Exact ACK result is U1; native envelope lifetime
is U3/X-1 and is not asserted.

### SAS-005 — No implied authority from role, setup actor, central identity or UI

**Fixtures:** S1, S1L, PAG, `US`, `UX`, `UC`. **Sources:** C2, C3, C5; O2, O5.
**Mapping:** CFG-03, CFG-04, UX-04; Q-SEC-05, Q-SEC-06.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N7 stale/revoked
policy.

**Preconditions:** `US` is the first local actor created by setup and the original
setup actor, with a valid local session but no ACK/go-live grant. `UX` is a branch
manager/administrator with no new-action grant. `UC` has a central-administration
session. An existing manager approval is for a different action. All target S1/S1L.

**Actions:** Individually attempt ACK and go-live as `US`, `UX`, `UC`, and through
a UI/request flag that claims readiness, actor, permission or an approval. Also
attempt with no explicit current grant.

**Required effects:** Each attempt is denied with no ACK/go-live fact, actor or
audit and no data disclosure. The existing different-action approval does not
silently authorize go-live. A permitted `UR` read remains read-only.

**Required no-effects:** BASE-CUT; no new grant, ACK, go-live or authority epoch.

**Known / unbound:** K3, K4. Exact denial representation is U1; approval policy
representation is U4.

### SAS-006 — Current-grant provisioning by normal signed policy activation

**Fixtures:** S1, P0, then PA/PG. **Sources:** C2, C3; O2, O7; P OSR-I2.
**Mapping:** CFG-01, CFG-03, CFG-08; Q-SEC-05, Q-SEC-06.
**Layer/platform/profile:** L2/L3/L5; ALL-MASTER; N2, N7.

**Preconditions:** S1 under activated `P0`; `UA`/`UG` have valid sessions but no
ACK/go-live grant; `UR` has read only; `UX` remains denied. The normal signed
policy authoring/activation boundary is available; no direct DB edit, UI flag or
local override is legitimate.

**Actions:**
1. Attempt ACK as `UA` and go-live as `UG` before provisioning.
2. Append explicit ACK and go-live actions through normal signed authoring; activate
   atomically; confirm the current version.
3. After activation, retry as `UA`, `UG`, `UR` and `UX`.

**Required effects:** Before activation both attempts are denied with no effect.
Activation commits atomically and adds only the named grants. After activation
`UA` can ACK and `UG` can go-live; `UR` remains read-only and `UX` remains denied.
Existing unrelated grants/denials are unchanged; adding the new actions does not
expand an existing grant. Existing action-ordinal values/representations are U4
and are not invented here.

**Required no-effects:** No ACK/go-live before activation; no partial/invalid
policy activation; no implicit grant to setup/manager/central identities.

**Known / unbound:** K3. Action names, exact ordinals, signature scheme, package
format and canonical bytes are U4. Exact activation status is U1.

### SAS-007 — Revocation or supersession serializes with ACK/go-live commit

**Fixtures:** S1/S1A, PAG, P-REV. **Sources:** C2, C3, C7; O2, O5; P OSR-I3.
**Mapping:** CFG-05; Q-SEC-06, Q-RES-01.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N7; deterministic
concurrency barrier.

**Preconditions:** `PAG` is current; `UA` and `UG` have valid sessions on D1. A
revocation/supersession package is available for atomic activation.

**Actions — run separately:**
- **A.** Activate revocation of `UA`'s ACK before `UA` attempts ACK.
- **B.** Race revocation activation against an ACK/go-live commit using a barrier.
- **C.** While disconnected, receive a central revocation intent; inspect the
  pending status, then activate locally and retry.
- **D.** After activation, retry using a cached grant/token from before revocation.

**Required effects:** A denies ACK with no effect. B has exactly one serialized
outcome: the action commits before revocation with its original actor, or
revocation is current first and there is no ACK/go-live; never both and never a
partial. C reports the central intent as pending while the current local policy
continues, then enforces the activated revocation. D is denied; a cached grant or
token is not permanent authority.

**Required no-effects:** Every denial leaves BASE-CUT unchanged; a prior committed
action is not rewritten by later revocation.

**Known / unbound:** K3, K6. Exact policy activation/revocation status and
representation are U1/U4; no scheduler or policy algorithm is prescribed.

### SAS-008 — Disabled, revoked, wrong-scope and unadmitted participants are denied

**Fixtures:** S1/S1L, PAG, UV, D3, D4, D5, SR, SX. **Sources:** C2, C3, C5, C8;
O2, O5, O8.
**Mapping:** OWN-01, OWN-02, UX-07; Q-SEC-01, Q-SEC-03, Q-SEC-04.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N5.

**Preconditions:** Valid grants exist only for the named current actor/scope.
Variants: `UV` is disabled or has lost the grant; `UA` presents `SR` or `SX`;
`UA` uses unadmitted D3 or retired D4; a B2 employee uses D5/a B2 session against
S1; a B1 account targets S2.

**Actions:** Each variant attempts protected setup read, ACK, go-live and result
recovery.

**Required effects:** Every attempt is denied with no ACK/go-live/audit/actor, no
protected projection, no result leakage and no inference that the original setup
is absent. The original S1/S2 facts remain.

**Required no-effects:** BASE-CUT for the target installation; no grant/session/
device state is repaired by the attempt.

**Known / unbound:** K3, K4, K7. Exact denial codes and device/session revocation
representations are U1.

### SAS-009 — Actions bind to the saved original, environment, branch and current master

**Fixtures:** S1, S1C, S2, T1, M1, M2, M1-old, PAG. **Sources:** C3, C5, C9;
O6, O7, O12; P OSR-I1.
**Mapping:** UX-04, REL-04, REL-06; Q-SEC-09, Q-RES-05/06/07, Q-DB-05.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N4, N5, N6.

**Preconditions:** `M1` is current for S1; `M2` is the approved replacement;
`M1-old` is retired; S1C claims I1's display identity but is a different saved
original; S2/T1 are distinct installations/environments. `PAG` grants are current
for the named B1 actors.

**Actions — run separately:**
1. Attempt ACK/go-live for S1 while naming S1C, S2, T1, another branch or a
   replacement original as the target.
2. After approved replacement, attempt ACK/go-live on `M1-old`; then attempt on
   `M2` as the current authorized actor.
3. Use a B2 device/session against S1, and a B1 device/session against S2.

**Required effects:** A conflicting/duplicate claimed original,
environment/branch mismatch or stale/current-master mismatch is rejected with no
effect on S1, S1C, S2 or T1. The conflicting original is not merged, adopted or
used to replace I1. `M2` binds to the same saved original I1 and can perform the
action with current authority; `M1-old` cannot. No replacement original, owner or
credentials are created.

**Required no-effects:** S1/S1C/S2/T1 BASE-CUT and existing facts unchanged on
every rejection; no cross-installation visibility.

**Known / unbound:** K4, K5, K9. Exact identity/digest comparison is U5; master/
native replacement mechanics are U9.

### SAS-010 — Same operation ID and same content returns the original result once

**Fixtures:** S1, PAG, M1. **Sources:** C4, C7; O6, O9, O11; P OSR-I3.
**Mapping:** REL-04; Q-RES-02, Q-DB-03.
**Layer/platform/profile:** L2/L3/L5; ALL-MASTER; N2, N4, N5.

**Preconditions:** `UA` and `UG` have valid sessions and separate operation IDs
created durably before their first requests. S1 is durably installed.

**Actions:**
1. Commit ACK under `UA`'s operation ID; withhold the reply; retry the same ID and
   same payload/actor, including after restart and concurrently.
2. Commit go-live under `UG`'s operation ID; lose the reply; retry the same ID after
   restart.

**Required effects:** Exactly one ACK and one go-live fact. Every retry returns the
original durable result, actor and audit. No duplicate ACK/go-live, audit, ledger
movement or reinstall occurs.

**Required no-effects:** BASE-CUT plus the two original facts; no second operation
effect.

**Known / unbound:** K5, K6. Exact retry result/status is U1/U7.

### SAS-011 — Changed content or changed actor under one operation ID conflicts

**Fixtures:** S1A, S1L, PAG, UB. **Sources:** C4; O6, O9; P OSR-I3.
**Mapping:** REL-04; Q-RES-02, Q-SEC-05.
**Layer/platform/profile:** L2/L3/L5; ALL-MASTER; N2, N4, N5.

**Preconditions:** S1A has an ACK committed by `UA` under operation ID `O-A`; S1L
has go-live committed by `UG` under `O-G`; `UB` has a valid ACK grant and `UH` a
valid go-live grant.

**Actions:** Retry `O-A` with a changed payload (for example another original/
environment/content), and separately retry `O-A` with the same content as `UB`.
Retry `O-G` with changed payload or actor.

**Required effects:** Changed content or changed actor is a conflict/denial. No new
ACK/go-live fact or success attribution is created; the original actor, audit and
result remain `UA`/`UG`. A different employee cannot adopt the pending action by
reusing its ID. Normal existing rejection-journal semantics may record the
conflict.

**Required no-effects:** Original ACK/go-live facts, their audit and BASE-CUT
unchanged.

**Known / unbound:** K5. Exact conflict code and digest/canonicalization are
U1/U5.

### SAS-012 — A new operation ID must not duplicate or replace an ACK/go-live fact

**Fixtures:** S1A, S1L, PAG, UB, UH. **Sources:** C4; O6, O9, O11; P OSR-I3.
**Mapping:** REL-04; Q-RES-02, Q-DB-03.
**Layer/platform/profile:** L2/L3/L5; ALL-MASTER; N2, N4, N5.

**Preconditions:** S1A has ACK by `UA`; S1L has go-live by `UG`. `UB` has a valid
ACK grant and `UH` a valid go-live grant.

**Actions:** Submit ACK under a new operation ID as `UB` and as `UA`; submit
go-live under a new ID as `UH`.

**Required effects:** No second ACK or go-live fact and no replacement of the
business-fact audit. The original actors `UA`/`UG` and their results remain. The
outcome for the new ID may be an existing-result return, no-op or rejection
(U7/U8), but it may not duplicate the effect or replace the actor/audit. Normal
existing rejection-journal semantics may record a rejected attempt.

**Required no-effects:** No new install/import/credentials/owner; BASE-CUT plus
the original facts unchanged.

**Known / unbound:** K5. Exact result for a repeated new ID is U7/U8.

### SAS-013 — Lost reply and restart recover the committed result without reinstall

**Fixtures:** S1, PAG, M1. **Sources:** C4, C7; O4, O9, O10, O12; P OSR-I3/I4.
**Mapping:** REL-04; Q-RES-02, Q-RES-09.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N4, N5.

**Preconditions:** ACK/go-live committed by the named actor; the reply is lost or
the caller's outcome is unknown; the process is killed and restarted on the same
current `M1` epoch; the actor's session is re-established and the current `PAG`
policy still grants the result-recovery read.

**Actions:** Restart; recover the original operation result through the authorized
recovery/read boundary; read the original setup; do not resubmit a fresh
installation/import.

**Required effects:** The original durable ACK/go-live result, actor, audit and
operation identity are recovered. The saved original setup/checkpoints remain.
No new installation, import, credential, owner or duplicate ACK/go-live is
created.

**Required no-effects:** BASE-CUT plus the original facts; no new epoch or setup
root.

**Known / unbound:** K5, K6, K7. Exact recovery surface/status is U1/U3; storage
restart behavior is U6.

### SAS-014 — Failure before commit is atomic and leaves no ACK/go-live

**Fixtures:** S1, PAG, fault injection. **Sources:** C4, C6, C7; O4, O9, O13.
**Mapping:** REL-10; Q-DB-03, Q-DB-06.
**Layer/platform/profile:** L2/L5; ALL-MASTER; N2, N5. Real production storage and
a fresh process/connection are required.

**Preconditions:** `UA`/`UG` have valid current grants; S1 is installed. Inject
failures before commit at receive/authenticate, validation, policy recheck,
operation-identity creation, ACK/go-live fact, audit and journal writes, plus a
storage-unavailable fault.

**Actions:** Attempt ACK and go-live under each fault; restart; retry the same IDs
after the fault is cleared.

**Required effects:** No fault path yields an ACK/go-live fact, actor, audit or
retained success result. No partial setup/native/business state is committed. A
retry after clearing the fault creates either one complete effect or no effect,
never a partial one. Normal existing rejection-journal semantics may record the
rejection; no additional rejection audit is invented.

**Required no-effects:** BASE-CUT; no ACK/go-live; no reinstall/import/credentials.

**Known / unbound:** K6. Exact storage error/status is U1/U6. **Fail if** only
in-memory/mock storage exercises this.

### SAS-015 — Ambiguous commit/storage failure is all-or-none with no false success

**Fixtures:** S1, PAG, commit-boundary fault. **Sources:** C4, C6, C7; O4, O13.
**Mapping:** REL-10; Q-DB-04, Q-DB-06.
**Layer/platform/profile:** L2/L5; ALL-MASTER; N5; actual power/device interruption
is L6 and remains separately unverified until exercised.

**Preconditions:** ACK/go-live is submitted; a fault is injected at commit, flush/
fsync, prepare-response or client-receive, or the process/device loses power.

**Actions:** Restart through the supported still-authorized recovery path; query
the operation result and independently inspect the ACK/go-live/audit facts.

**Required effects:** Either the committed ACK/go-live is recoverable with its
original actor/audit, or there is no effect. There is never a false success or
duplicate effect. Any external/native evidence remains retained for reconciliation.

**Required no-effects:** All-or-none; BASE-CUT unchanged when no commit occurred.

**Known / unbound:** K6. Exact durability/status for a given storage device is U6;
hardware behavior is not assumed uniform.

### SAS-016 — Protected read and result recovery require current authority

**Fixtures:** S1A/S1L, PAG/PR, UV, URec. **Sources:** C2, C3, C8; O2, O8, O10.
**Mapping:** UX-06, UX-07; Q-SEC-03, Q-SEC-06, Q-NAV-07, Q-RES-09.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N5.

**Preconditions:** `UR` has protected read/result-recovery grant `PR`; `UA` has
only ACK; `UV` has lost authority; `URec` has an explicit scoped recovery
permission and audit. S1A/S1L facts exist.

**Actions:**
1. `UR` reads the original setup/result.
2. `UA` attempts protected read/result recovery.
3. `UV` attempts read/recovery, including through a cached screen/result.
4. `URec` recovers an earlier result under the explicit scoped permission.

**Required effects:** `UR` receives only the projection permitted by the read
action and no ACK/go-live mutation. `UA` and `UV` are denied without data,
bypass or inference of absence. `URec`'s recovery is audited and leaves the
original ACK/go-live actor and custody unchanged.

**Required no-effects:** No ACK/go-live, no new fact, no authority grant, no
ledger change.

**Known / unbound:** K7. Exact projection fields and recovery permission/audit
representation are U1/U10/U11.

### SAS-017 — Missing or in-progress go-live prerequisites refuse without effect

**Fixtures:** S1P variants, PG. **Sources:** C6; O1, O3, O13; P OSR-I4.
**Mapping:** UX-01, UX-04; Q-UX-06, Q-DB-02.
**Layer/platform/profile:** L2/L3/L4/L5; ALL-MASTER; N2, N5; native/physical proof
is L6 and may be blocked.

**Preconditions:** `UG` has current `PG` and a valid session. Variants: native
installation settlement unknown/in progress; required configuration not settled;
import unresolved; opening unresolved; only an optional standby is absent.

**Actions:** Attempt go-live for each variant. Include a variant where the
production surface cannot prove the native prerequisite.

**Required effects:** An unsettled required prerequisite refuses go-live with no
go-live fact/actor/audit and no other business effect. The boundary exposes the
precise unavailable binding and keeps the action held. An absent optional standby
does not block a valid go-live. `OPERATIONAL`, `RUN`, a caller boolean or a mock
readiness service is never substituted for the missing proof.

**Required no-effects:** BASE-CUT; go-live absent.

**Known / unbound:** K8. Exact native probe/status and unavailable-binding shape
are U2. **Blocked, not PASS,** where the production surface cannot prove the
native prerequisite.

### SAS-018 — Requester-supplied readiness, history and authority are not authority

**Fixtures:** S1P/S1, PG, mock readiness service. **Sources:** C3, C5, C6; O1, O2,
O9.
**Mapping:** UX-04; Q-SEC-04, Q-SEC-05.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N5, N7.

**Preconditions:** `UG` has valid `PG`; the request can supply readiness flags,
history/custody assertions, actor, permission, audit timestamp and a replacement
original. An actual prerequisite may be unknown/settled. A mock readiness service
is available outside the production boundary.

**Actions:** Attempt go-live with the supplied fields; separately attempt with the
mock readiness service; separately attempt with actual prerequisites settled but
forged actor/permission/timestamp/replacement original.

**Required effects:** Supplied fields are not authority. If the actual prerequisite
is unknown, go-live refuses with no effect. If it is settled, only the current
trusted local `UG` grant authorizes go-live, the master records `UG` and a
master-derived audit time, and no replacement original/owner is accepted. The mock
service cannot satisfy the production case.

**Required no-effects:** BASE-CUT; no forged audit/actor/fact.

**Known / unbound:** K3, K4, K8. Exact request shape and prerequisite probe are
U1/U2. **Fail if** a caller boolean or mock readiness is accepted as PASS.

### SAS-019 — Training/live isolation; go-live is not central registration or finance

**Fixtures:** S1, T1, PAG. **Sources:** C1, C8, C9; O1, O3, O13.
**Mapping:** UX-03, UX-04; Q-UX-06, Q-SEC-09, Q-BE-08.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N5.

**Preconditions:** T1 has a completed training sale/return/close. S1 is live-
eligible, not training. `UA` has `PAG`'s ACK grant, `UG` its go-live grant; central
is unavailable; no standby is configured.

**Actions:** Perform ACK as `UA` and go-live as `UG` on S1; inspect both stores;
attempt a T1 operation against S1 and an S1 ACK/go-live against T1.

**Required effects:** The live go-live is auditable. Training data never enters the
live ledger, live sync or live fiscal submission and is not promoted by go-live.
Cross-environment attempts fail with no effect. Go-live does not register
centrally, prove health, sign in an employee, post financial effects, create a
fiscal document or qualify a native API.

**Required no-effects:** S1 BASE-CUT plus its ACK/go-live facts; T1's own cut
unchanged; no cross-store effect.

**Known / unbound:** K9. Exact central/fiscal/native mechanisms are U9.

### SAS-020 — Branch, client and installation isolation

**Fixtures:** S1, S2, T1, D1/D2/D5, PAG. **Sources:** C3, C5, C9; O2, O5, O7.
**Mapping:** OWN-01, UX-04, UX-07; Q-SEC-04, Q-SEC-09.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER and admitted clients; N2,
N3, N5.

**Preconditions:** S1/B1 and S2/B2 are distinct installations. D2 is an admitted
B1 client, D5 a B2 device. T1 is training. Valid employees exist only for their
own branch/session.

**Actions:** Attempt ACK/go-live from the client D2; attempt a B2 account/device
on S1 and a B1 account/device on S2; attempt a T1 operation on live S1 and a live
S1 operation on T1; reuse a cached B1 grant/projection in B2.

**Required effects:** Client-only, cross-branch, cross-installation and
cross-environment attempts are denied with no ACK/go-live fact, no client
finalization, no shared cached authority and no data leak. Each installation's
setup/ACK/go-live facts remain isolated.

**Required no-effects:** S1/S2/T1 cuts unchanged on every rejection.

**Known / unbound:** K9. Exact client/master and transport representations are U1;
no transport mechanism is prescribed.

### SAS-021 — Go-live records the responsible local actor; no delegation or substitute

**Fixtures:** S1, PG, US, UM, UC. **Sources:** C1, C2, C3, C5; O1, O2, O8; P
OSR-I1.
**Mapping:** UX-04; Q-SEC-05, Q-RES-06.
**Layer/platform/profile:** L2/L3/L5 and L4; ALL-MASTER; N2, N5.

**Preconditions:** `UG` has `PG` and a valid `SV` on admitted D1. `US` is the setup
actor without go-live grant. `UM` holds an unrelated exact-action approval.
`UC` has a central-administration session.

**Actions:**
1. Attempt go-live as `US`, `UM` with the unrelated approval, and `UC`; each must
   fail without recording itself as actor.
2. Perform go-live as `UG`; restart; retry the same operation.
3. Attempt to substitute another later actor as the original go-live actor.

**Required effects:** The go-live actor is recorded as `UG`, the currently
authenticated local employee with the exact branch/device/session grant. `US`,
`UM`'s unrelated approval and `UC` do not authorize or become the actor. Restart/
retry preserves `UG` and the audit; no delegation/substitute replaces it.

**Required no-effects:** No ACK; no second go-live; BASE-CUT plus one go-live.

**Known / unbound:** K3, K4. Exact approval/audit representation is U1/U4.

### SAS-022 — Existing setup survives compatible upgrade; unknown profiles fail closed

**Fixtures:** S1/S1A/S1L created under the pre-increment build, then upgraded.
**Sources:** C10; O4, O13; P OSR-I1/I3.
**Mapping:** UX-01, UX-04; Q-DB-01, Q-DB-02, Q-DB-08, Q-RES-13.
**Layer/platform/profile:** L2/L5; Android/Apple/desktop production storage; N2,
N5. Actual byte-level Android comparison is a separate verification method (U12).

**Preconditions:** Existing S1/S1A/S1L data and operation results exist before the
new capability. The current build exposes an additive/versioned profile boundary
for new data. An unknown/unsupported profile/version marker can be presented.

**Actions:** Upgrade/reopen and read the existing original setup/ACK/go-live facts;
attempt an ordinary same-ID result recovery; submit ACK/go-live with an unknown or
unsupported profile/version.

**Required effects:** Existing setup roots, identities, checkpoints, operation
results and ACK/go-live facts remain readable and unchanged. The upgrade does not
destructively reset or rewrite the branch database. Unknown/unsupported new data
fails closed with no ACK/go-live and no partial effect. New grammar is additive and
versioned; no accepting default is introduced.

**Required no-effects:** Existing BASE-CUT and original facts unchanged.

**Known / unbound:** K10. Exact schema/profile/canonical bytes and the independent
byte-comparison method are U12; no destructive fallback is allowed.

## Frozen known observable requirements

| ID | Requirement |
| --- | --- |
| K1 | Native installation completion, delivery ACK, business go-live, protected read, login and RUN are distinct; none implicitly performs another. |
| K2 | Delivery ACK is an explicit voluntary product action. Go-live does not require ACK; an already-live original can receive ACK. |
| K3 | Protected read, delivery ACK and go-live each require their own explicit current action grant from activated policy. No manager, administrator, first/setup actor, central identity or UI flag gains authority by implication. Appended actions do not change existing ordinals or expand an existing grant. |
| K4 | Go-live is performed and recorded by the currently authenticated local employee explicitly granted the action for the exact branch/device/session. No delegation or substitute actor exists in this increment; an exact-action approval for something else does not authorize go-live. |
| K5 | Existing operation identity, semantic digest, retained result and journal semantics apply. Same ID and same content returns the original durable result; changed content or actor conflicts. A new operation ID must not duplicate the ACK/go-live effect or replace its original actor/audit. |
| K6 | ACK fact, original actor attribution, retained result and audit commit atomically through real durable production storage. Rejection changes no setup/native/business state; only normal existing rejection-journal semantics apply, with no invented additional rejection audit or new retention/archival policy. |
| K7 | Reading does not ACK or go live. ACK does not make the saved setup result or evidence unavailable. Only the projection permitted by the read action is disclosed; current authority is required for retry/result recovery. Authority loss provides no bypass or inference of absence. |
| K8 | Go-live requires actual settled native installation and required configuration/opening/import steps. Unknown/in-progress required preconditions refuse without committing go-live. If the production surface cannot prove one, it exposes the precise unavailable binding and stays held; OPERATIONAL/RUN/caller boolean/mock readiness is not a substitute. |
| K9 | Training/live, different branches/installations and client/master scopes remain isolated. Go-live does not register centrally, prove health, sign in an employee, promote training, post financial/fiscal effects or qualify native APIs. |
| K10 | Existing Android bytes and storage/wire schemas are preserved; new grammar is additive/versioned; unknown/unsupported data fails closed without destructive reset. |
| K11 | Every ACK/go-live/read/recovery action is bound to the saved original installation, scope, environment and current master; the requester cannot supply readiness, history/custody proof, actor, permission, audit timestamp or a replacement original as authority. |

## Still-unbound native/owner decisions

These are **not** pass/fail oracles and must not be invented. A case's
native-dependent portion stays BLOCKED where the actual binding is unavailable.

| ID | Undecided — do not assert as a fixed value |
| --- | --- |
| U1 | Exact public action/procedure names, request/response shapes, status/error codes, projection fields and audit identifiers. |
| U2 | Exact native installation-settlement/prerequisite probe, its status representation and the precise unavailable-binding form. The behavior on unknown/in-progress (refuse, no effect, expose binding) is known. |
| U3 | Existence, lifetime and consumption of any native saved-result delivery envelope (OSR-U1). See contradiction X-1. |
| U4 | Permission action names/ordinals, signed policy package grammar/canonical bytes/signature mechanics, and exact activation/revocation status. Append/no-expand/current-activation behavior is known. |
| U5 | Exact operation semantic digest/canonicalization and identity-conflict representation. Same-ID match and changed content/actor conflict behavior is known. |
| U6 | Exact storage engine, journal/audit retention, fault-injection mechanism and device-specific durability. Real durable all-or-none production commit is known. |
| U7 | Exact result when a new operation ID repeats an already-committed ACK/go-live effect (existing result, no-op or rejection). Only no duplicate effect and no actor/audit replacement are frozen. |
| U8 | Exact result when ACK is repeated on an already-ACKed original or go-live on an already-live original with the same or a different ID. Only no duplicate effect and no actor/audit replacement are frozen. |
| U9 | Platform/native handler availability, central registration/health/fiscal mechanisms and any P1/AOSF/native policy. Only the negative non-effects of go-live are frozen. |
| U10 | Exact protected-read projection/field disclosure and the current-authority test representation. Only "permitted projection only" and "current authority required" are frozen. |
| U11 | Exact supervisor recovery permission/scope and audit representation. Only explicit permission, audit, and no original-actor/custody change are frozen. |
| U12 | Exact schema/profile/canonical-byte representation and the independent byte-level preservation verification method. Product-visible compatibility, no destructive rewrite and fail-closed unknown data are frozen. |

No case resolves P1, OSR-U1–U4, AOSF or any native policy decision.

## Contract contradiction

**X-1 (native envelope only).** Contract C8 (¶8, line 44) says: "ACK does not
consume/delete the saved setup result, native envelope or evidence." The permitted
predecessor, which the contract preamble and C11 keep authoritative, records in
OSR-I3/OSR-U1 that "native result-envelope retention is OSR-U1, not a frozen
requirement to retain or consume that envelope forever." These conflict only about
the **native delivery envelope**. This specification therefore freezes product-
level retention of the saved setup result/evidence/ACK fact (K7) while leaving the
native envelope's lifetime/consumption as U3. Executors must not report either
native-envelope retention or consumption as PASS.

No other actual contradiction was found. C7's permitted "normal existing
rejection-journal semantics" is not a setup/native/business effect and therefore
does not conflict with its rejection no-effect rule.

## Design status

All cases are **FROZEN, NOT EXECUTED**. A future execution must record its actual
revision, production persistence/driver, authority/session/device state, policy
activation state, event ordering, independent before/after evidence, and whether a
native assertion was BLOCKED. A missing real production/native binding or a
mock/in-memory substitute is not a pass. These expectations are not a claim of
runtime PASS or implementation acceptance.
