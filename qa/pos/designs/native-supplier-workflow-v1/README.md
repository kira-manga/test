# Native supplier workflow — frozen specification v1

Frozen: **2026-11-05**. Execution: **NOT RUN**. Tested revision: **none**.

This is a bounded requirements specification, not implementation, transport
qualification, a completed setup/go-live, or owner acceptance. Cases, inputs,
binding rules and expected outcomes in this directory are frozen together.
Corrections require a separately versioned rationale/specification; retain v1.

## 1. The first usable workflow

Exercise one genuine synthetic local original through:

1. Legitimate native setup/provisioning and resumable durable setup observation.
2. Explicit setup-result delivery acknowledgement **if a supported public action
   exists**, without treating it as business go-live or employee authentication.
3. Explicit branch-employee authentication against the actual local Master.
4. Supplier create, bounded page/detail read, update, optimistic conflict,
   original-result lookup, duplicate and explicit displayed-result acknowledgement.
5. Actual owner close/reopen, fresh employee authentication and recovery of the
   same durable supplier/result/history, without replacing the native original.

The positive minimum uses the **protected same-device production adapter**, real
local authentication, actual Master command/read services, genuine native security
custody and production durable storage. An in-memory repository, supplied actor,
fabricated provisioning proof or loopback RPC substitute cannot satisfy it.
An approved, clearly identified synthetic local qualification provisioning fixture
may establish a genuine local original; it does not prove central registration.
If trustworthy provisioning is unavailable, record that prerequisite honestly.
Do not create a default administrator, fake central service or accepting fallback.

This profile is supplier directory administration only. It does not issue a PO,
receive goods, post invoices/settlements, open cash custody or enable unrelated
business capabilities. It asserts **zero** such effects. Duplicate means the same
business operation, not equal supplier names or supplier-invoice uniqueness.

## 2. Native setup acknowledgement: bounded unknown

The assigned public contracts do **not** specify a native setup-result ACK API,
its envelope, retained-envelope policy, delivery identifier, scheduler states or
retry retention. No such syntax or state machine is invented here.

NSUP-01 places an explicit acknowledgement observation between setup and login
when that action actually exists. Capture the supported action/result separately;
never simulate it by deleting a record, editing a state flag, closing the UI or
assuming that returning from setup acknowledged delivery. If there is no public
action, leave this sub-observation **NOT RUN / contract unspecified** and continue
the supplier workflow once genuine setup has established its usable local state.
Do not count this unknown as a passed ACK test or as a blanket supplier blocker.

Mandatory setup invariants still apply: resume the original checkpoint; preserve
genuine identity and durable effects/results; do not repeat setup/import/opening
effects; do not turn observation/acknowledgement into authority. The responsible
user's **business go-live acknowledgement** in company policies §7 step 8 is a
different obligation. This bounded fixture does not complete that entire checklist.

The supplier contract separately requires acknowledgement of an actually displayed
original supplier result. That behavioral obligation **is** specified in NSUP-01
and NSUP-04; its wire envelope and local scheduler representation are not.

## 3. Frozen fixtures and identity rules

[`fixtures.json`](fixtures.json) is the normative fixture manifest. Each case or
listed independent variant starts with its own disposable synthetic allocation;
only the stated steps within a case share history. Reset means legitimate new
allocation, never erasing an uncertain existing original and calling it pristine.

### Genuine, single-assignment facts

- `O`, `C`, `B`, `M`, `D` and `E` denote the organization, company, branch,
  original Master, originating device and branch employee actually established
  by legitimate provisioning. Capture their trusted native/domain mappings.
  Names, caller fields, paths, discovery and a chosen UUID are not identity proof.
- Record the genuine native key/history owner and retained original through
  non-secret references. Do not read/export private keys. Reopen must recover that
  same original, not a second owner with matching labels or fabricated IDs.
- `SESSION_1` and the post-reopen `SESSION_2` are genuinely issued sessions.
  The second is fresh; the old session/binding cannot adopt it. Employee, branch
  and original-operation ownership remain unchanged.
- Persistent original identity is not runtime/physical lifetime identity. Capture
  `LIFETIME_1` and its genuine reopened successor `LIFETIME_2` separately; reopening
  the same durable original cannot revive or rebind a closed physical lifetime.
- `S1` (and `S2` only in NSUP-08) is the supplier domain ID returned by genuine
  creation. It is captured once and thereafter compared **exactly**. No requirement
  here demands caller-selected supplier IDs.
- `K_CREATE`, `K_UPDATE`, etc. are logical names for actual application-generated
  operation IDs, captured from genuine durable preparation **before first
  dispatch**. Each name has one value per case; retries reuse it. Capturing an ID
  from a later reply is not evidence of durable pre-dispatch intent.
- Request semantics/digest, original actor and expected storage revision are
  fixed at that preparation boundary. A late reply or new session cannot reset
  any of them. A new intended command gets a different operation ID.
- `R0`, `R1`, `R2` are genuine supplier-command expected-storage-revision facts
  captured immediately before create, immediately before the valid update and
  after that update. `B0`, `B1`, etc. are read-reported branch cuts.
  Do not assume an initial zero, equate these revision spaces, infer them from
  clocks, or require an undocumented numeric increment. A successful relevant
  update must invalidate the previously current optimistic revision. The
  immutable create-result revision need not equal a later current R1: intervening
  genuine authentication/security transactions are not assumed absent.

These are frozen **binding rules**, not wildcard matching. Rebinding a symbol to
make a later observation match fails the case. Store run-specific bindings in the
execution evidence, not by editing this fixture. Domain operation/supplier IDs
follow the original scalar contract; native identifiers are not forced into a
caller-chosen UUID format.

### Fixed facts, not implementation-selected expectations

Names, locales, active flags, page bounds, malformed values, command order,
failure cuts and the effect/count tables are fixed. A correct update changes the
same `S1`; it never adds a supplier. Historical result identity/content remains
the original even when the current supplier has different names/active state.

Use separate fresh, authorized reads and fresh durable connections to inspect
supplier state and original operation/result/audit/outbox evidence. Do not infer
durability from a return value, an in-memory list or a mocked callback count.
Compare immutable business result content, not transient response-envelope bytes.
If a result projection omits an actor/digest field, inspect that invariant in the
corresponding authorized durable evidence; do not invent a new response field.

Counts refer to **logical business effects**: one supplier creation, one update,
one original result per resolved operation and one original operation-linked
business audit/journal history. Required durable outbox obligations have their
original identities and no duplicated business obligation. Physical table/row
layout, number of transport attempts and number of independent security/read audit
events are not specified. Refusal may append security evidence; it cannot mutate
supplier data or overwrite a previously committed original result.

## 4. Evidence profiles — never combine their verdicts

| Profile | Required boundary | What it cannot establish |
| --- | --- | --- |
| **P: protected local production** | L2/L3: actual same-device protected adapter, current local authentication/permissions, production command/read/recovery paths, genuine native custody and production durable database; application workflow actions, not a replacement test service | Additional Client admission, LAN/SDK physical ownership, remote codecs/output commitment, installed UI or physical-device acceptance |
| **R: admitted additional Client/RPC** | Separately repeat applicable frozen outcomes through actual approved additional-device custody, selected original Host/Client, authenticated exact physical callback, official P2pKit, real RPC and both genuine durable owners | A same-device pass or controlled port/codec fixture cannot supply this evidence; this suite alone does not qualify the entire RPC/native platform contract |
| **D: installed/device/owner** | Installed CMP flow and native lifecycle on each declared platform/minimum OS; emulator/simulator/physical execution and owner observations separately recorded | A non-device integration pass is not owner acceptance; a simulator is not a physical iPhone/iPad result |

R is a separately recorded execution profile, **not** an extra prerequisite for
recording a genuine P result. Missing R implementation or failed required R
automation remains dependent development work, not deferred device acceptance.
Controlled fault hooks may choose timing or cause failure; they cannot supply
identity, permissions, successful native storage, an authoritative absence or a
fabricated committed result.

R prerequisites preserve the linked contracts: explicit approved physical LAN
selection; exact retained operational Master; legitimate additional-device
approval; explicit `ENROLL`/`REOPEN`/`RECOVER` only where the native credential
surface supports that choice; no first-cohost credential borrowing; private
business identity distinct from device-authentication exchanges; fresh Current
and exact retained physical/native currentness. READY/discovery/configuration
data alone proves none of these. Reauthentication may create a new binding;
it cannot revive the retired old physical/employee binding.

All profiles use **N2**: no WAN/central and no standby. Applicable variants add
N3/N4 delivery faults, N5 storage/restart or N7 locally activated policy change.
No central server, live migration, real customer data or financial transaction is
authorized. Central implementation **and** verification remain held.

Record P/R/D independently for Windows, macOS, Android, iPhone and iPad roles.
Android stays API24+. Other minimum OS/architecture/native-driver facts must be
declared before execution; they are not invented here. Installed/emulator/device
campaigns are separate from required non-device integration, and owner acceptance
is separate again. No row in this design has been executed on any platform.

## 5. Requirement map and exact citations

Paths below are relative to this directory. Section titles identify the cited
version even where a public contract uses unnumbered headings.

| Key | Source and bounded obligation |
| --- | --- |
| **SUP** | [Supplier workflow v1](../../contracts/local-supplier-rpc-workflow-v1.md), **Scope and availability**, **Identity and current authority**, **Data and persistence**, **Compatibility and verification**: scoped supplier reads/mutations, independent recovery grant, native custody, optimistic revisions, original results and durability |
| **READ** | [Protected reads v1.1](../../contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md), bullets beginning **An authenticated branch-local UI**, **Every response**, **Read projections**, **Data may be disclosed**: named bounded queries, fresh authority, branch cut/continuation and no provisional disclosure |
| **AUTH** | [Application authentication attachment v1](../../contracts/local-application-authentication-attachment-v1.md), **Application identity and availability**, **Authentication and custody**, **Lifetime and retirement**, **Explicit native credential disposition**; [authentication exchange v1](../../contracts/local-rpc-authentication-exchange-v1.md), **Exchange**, **Ownership, renewal and uncertainty**, **Disclosure and acceptance** |
| **PHYS** | [Exact physical session](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md), **Observable requirements**, **Evidence boundary**; [original RPC identity v1](../../contracts/LOCAL-RPC-IDENTITY-v1.md), **Required behavior**, **Verification boundary**; [LAN attachment](../../contracts/local-application-lan-attachment.md), requirements **1–7** |
| **ARCH** | [Original architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), **§§5–8** device/local employee/authentication/current authority; **§11** durable command/result/audit/outbox; **§18.1** UI/stop/restart distinction; **§18.5** recover same Master; **§19** local confirmation/recovery boundary |
| **DOMAIN** | [Original domain/contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), **§1** trusted provisioning and protected same-device authority; **§2.1–2.2** immutable IDs/revisions/scopes; **§3** genuine security/client/Master persistence; **§4.1–4.2** setup/session/pending ownership; **§4.8** supplier scope; **§5.1–5.4** semantic identity, transactions, recovery and errors; **§6** reads; **§7** original journal/outbox identity |
| **POLICY** | [Original company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), **§§1–2** delegated/current grants and disclosure; **§7 steps 1–3, 7–8** setup, credentials, training and business go-live; **§8** explicit unknown recovery and UI/backend separation |
| **PURCHASE** | [Original purchasing design](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md), **§1** separate documents/effects; **§2** locally delegated authority, not a global offline uniqueness claim; **§9** authorization/version/original-result/recovery discipline |
| **QUALITY** | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), **§§2–5** invariants/layers/fixtures/variants; **§7 Q-DB-02/03/04/05/06/10**; **§9 Q-SEC-01/02/03/04/06/07/08/09**; **§10 Q-RES-01/02/04/09/10**; **§11 Q-NAV-06/07, Q-DI-02**; **§12 Q-UX-06**; **§14** platform qualification; **§16** honest evidence |
| **OWNER** | [Local completion](../../requirements/OWNER-DIRECTIVE.md), items **1–4**, **Test-design separation**; [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), all four bullets; [device verification](../../requirements/OWNER-DEVICE-VERIFICATION.md), development/runtime split and unchanged independent verification |

Case citations use original IDs from the
[acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md).
They cover only the named supplier/setup/security/recovery obligation, **not** a
PASS for the full original scenario. In particular:

- UX-01/04 and Q-UX-06 contribute resumable identity/no duplicate setup principles;
  this suite does not execute inventory import, opening balances or full go-live.
- OWN-01/02, CFG-03/05/06/07 and REL-03/04/07/09/10 contribute scope, current
  authority, protected disclosure, acknowledgement and preserved originals.
- PUR-01/02 supply the separation/no-invented-stock-or-money assertion;
  PUR-04/16 supply original-operation/restart obligations. Supplier directory
  tests are not receiving, last-PO-allocation or purchasing-dispute acceptance.
  PUR-09 invoice duplicate/global reconciliation remains outside this profile.

## 6. Execution handoff and remaining unknowns

Use [`cases.md`](cases.md) without changing its oracles. Record exact tested
revision, production paths/driver, non-secret fixture bindings, supported platform,
layer/profile, barrier/failure schedule, actual durable outcomes and verdict for
each case/variant. A stopped or unavailable boundary is not PASS. Never infer
authoritative absence from a transport error, decoder failure, cancellation or
missing local file. No fixed sleeps or retry-until-green race coordination.

Open public-surface facts, not permission to improvise:

1. Native setup-result delivery ACK syntax/retention/status semantics are
   unspecified (§2). Business go-live and supplier displayed-result ACK remain
   distinct. No scheduler-status assertion is frozen.
2. Concrete native setup/provisioning and fresh-resource observation entry points,
   supplier descriptor/codec field names, and the mapping of expected storage
   revision to observed branch revision must be documented at wiring. Use the
   genuine public behavior; do not equate different revisions or invent authority.
3. Each executable native platform/driver/minimum-OS and additional-client SDK
   profile needs its actual qualification record. Official compatible artifacts
   and the linked physical-session guarantees remain required; this design does
   not select an unverified release or approve a maintained SDK fork.

All eight cases and every profile/variant remain **NOT RUN**. Specification
completeness does not claim development closure, full local readiness, real SDK
qualification or owner acceptance.
