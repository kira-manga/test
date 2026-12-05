# FOOD activity authority — coverage and execution obligations v1

Status: **READY FOR FREEZE; NOT FROZEN; NOT RUN**. The 62 case families in
[cases.md](cases.md) and their finite named variants are requirements coverage,
not execution evidence. This package changes no original expected result or
scenario status. Its bounded new-draft wire/staging expectations are distinct
from the unbound broader Add/kitchen/payment integration obligations.

## Requirements snapshot

The assigned public FOOD contract, including current form-v2 versus legacy
form-v1 staging and original identity preservation, was read at SHA-256:

`97921e4c019bcf7c9ce045e0b602ea8fc572213dc0c7eac751d4641f6365653f`

Freeze against that exact requirement revision and the three companion design
files. A source contract change requires review of affected expectations; it is
not permission to silently alter a frozen oracle. Earlier requirement/design
versions and originals remain preserved. Native signature/history fixtures and
logical-to-wire bindings must be captured/versioned before their first execution;
an absent binding remains unbound/NOT RUN or a documented blocker.

## Case-family and source mapping

Source keys and exact sections are in README.md and each case. References below
identify the applicable part of an original scenario; they do not close its other
local/central/peripheral/exception obligations.

| Requirement boundary | Frozen families | Original scenario references | Additional gates |
| --- | --- | --- | --- |
| Exact RESTAURANT/CAFE and actual authentic branch application; absent/empty/other/corrupt distinctions | FAA-001–007, FAA-050, FAA-055 | TAX-07, OWN-01, CFG-03 | Q-SEC-01/06/07/09; Q-DB-02/03/06 |
| Authentic company publication/scope is not branch activation, employee authority or kitchen capability | FAA-002–006, FAA-026, FAA-033, FAA-050 | TAX-07, OWN-01 | Q-SEC-01/09; DOMAIN §4.1; INITIAL Observable contract |
| Kitchen unavailable alone permits clearly blocked unpaid empty Draft and authentic quoted Add, without stock/money/task effects | FAA-008–012, FAA-047 | KIT-01/02, PRC-01, TAX-04, REL-01, UX-04/06 | QUALITY §§2–6; Q-DB-03; Q-RES-01/02 |
| Send and BeginCollection both require applicable execution before issue/reservation/physical payment paths | FAA-013–015, FAA-021 | KIT-01/15, STK-03/08, CAT-07, REL-03 | Q-DB-03; Q-SEC-06/09; Q-RES-01/04 |
| Supported Send/prepay/collection retain original stock timing and exact quantities/value/money | FAA-016–020 | KIT-01/02/07/08/12/15, STK-01/03/08, UX-08 | Q-DB-03/04; Q-RES-01/02 |
| Current human/session/device/operation grant, branch/owner/current-read restrictions and revocation serialization | FAA-022–031, FAA-058 | OWN-01/02/03/07, CASH-06, CFG-03/05/06, TAX-07, REL-04, UX-06/07 | Q-SEC-01/03/04/06/09; Q-DB-03; Q-RES-01/02/04 |
| Literal original activity/profile/publication/activation lineage; no today's-source/history fallback | FAA-032–035, FAA-045, FAA-057 | KIT-09, REL-04/08/10 | Q-DB-02/03/06; Q-RES-02/13; DOMAIN §§7/10 |
| Original identity on lost replies, conflicting input, reconnect and saved pending intent | FAA-030–031, FAA-035–038, FAA-048, FAA-051, FAA-056, FAA-060 | OWN-02/11, KIT-02, REL-03/04/08, UX-06 | Q-SEC-04/09; Q-RES-01/02/04/13 |
| Older commands/native evidence remain compatible; fresh legacy requests cannot evade current restrictions | FAA-039–040, FAA-054, FAA-056, FAA-059–060 | REL-08, KIT-02, UX-06 | Q-DB-01/08; Q-RES-02/13; DOMAIN §10 |
| Current client form v2 → ACTIVITY_PROTECTED; legacy form v1 → unchanged CREATE_DRAFT; FOOD stock command stays v2 | FAA-053–054, FAA-059–060 | REL-08, UX-06 | ACT Initial guarded empty-draft integration; Q-RES-13 |
| Common recorded envelope committed is distinct from immutable food.order.draft_created; exact saved order/actual revision/empty portions before follow-up; matching rejection codes and malformed details never grant new work | FAA-061–062 | REL-04/08, UX-06 | ACT Initial guarded empty-draft integration; Q-RES-02/13 |
| New guarded empty success food.order.draft_created; nonrecursive request payload; exact nonrecording CURRENT_SOURCE_UNAVAILABLE after authorization/admission | FAA-053–055, FAA-058 | REL-04, REL-10 | ACT Initial guarded empty-draft integration; Q-DB-03; Q-SEC-06/07; Q-RES-01/02 |
| Real atomic storage, actual process restart, original supported cleanup and coherent local restore | FAA-041–046, FAA-057–058, FAA-060 | REL-01/04/07/08/09/10, UX-06 | Q-DB-02/03/04/06/08/09/10; Q-RES-08/09/10/13 |
| Actual installed blocked/unpaid UI, branch-saved versus client-pending and private original recovery | FAA-047–049, FAA-059–060 | UX-04/05/06, OWN-02 | Q-SEC-04/06; QUALITY §§3–5; COMPANY §8 |
| Exact bounded canonical bytes, strict identities/revisions/activities/signature syntax, collection immutability, no authentication from syntax | FAA-052 | TAX-07, CAT-08 (scope/validation only) | PUBLICATION Required observable behavior/Additive v1 public wire contract; Q-SEC-07 |

## Finite platform and network variants

Platform set: `WINDOWS`, `MACOS`, `ANDROID`, `IPHONE`, `IPAD`. These are role
identifiers, not a claim that any installed platform was tested. Required physical
iPhone/iPad behavior cannot be established by a simulator, JVM or another OS.

| Execution surface | Required concrete expansion |
| --- | --- |
| L1 | Each named fixture/variant on the available common JVM/native targets. Record unavailable targets as unverified. No native trust/storage/RPC claim from L1. |
| L2 production driver/Master | Every applicable family on each of the five required master role/production SQLite-driver profiles. Read the durable result/ledger/source from a fresh connection. |
| L3 protected same-device | Every fresh guarded operation and recovery case through the protected local adapter on each of the five master profiles. No unsupported RPC loopback substitution. |
| L3 real LAN RPC | For FAA-001/013/014/029/031/035/053/055/056/058/060, all 25 ordered pairs from the five master and five admitted client platforms. Wider cases retain each relevant platform/driver and specifically bound fault/race variants; unrun pairs never roll up as PASS. |
| L4 installed application | FAA-008–011/013–015/022–031/047–049/053/059/060 on each required client platform, with actual local adapter or LAN Master. UI evidence accompanies durable assertions. |
| L5 restart/storage/race | Every explicitly named N4/N5/N6 race/cut/restore schedule through the real Master/driver/history path, then an actual fresh process/connection. A reduced in-memory schedule can only count as L1. |
| L6 physical | Physical input/lifecycle cases on each applicable installed role/device. Selected printers/scanners and Android/iPhone/iPad lock/background/termination must be actually observed; unavailable hardware remains unverified. |

The original required 25-pair core sale/return/drawer-close acceptance remains
separate; this increment cannot replace it. Actual OS releases, driver versions,
input devices and supported role prerequisites belong to the execution record.

| Network/failure profile | Required treatment |
| --- | --- |
| N0 / central-connected baseline | Genuine central-connected variant remains CENTRAL-DEFERRED while implementation/verification are held; never emulate a central stack to claim it passed. |
| N1 | WAN/central unavailable, healthy local Master/LAN; provisioned local authentication and supported current/original behavior continue. |
| N2 | N1 plus no configured/reachable standby; same local commit boundary and no extra approval/cloud lease. |
| N3 | Partition/reconnect a real client, preserving private pending identity and keeping one Master writer. |
| N4 | Named duplicate/lost-reply/reordered/stale-revision and concurrent schedules. Same original business ID and exact semantic body on retry. |
| N5 | Named actual process kill/restart, driver I/O/storage/migration/cancellation cuts. Preserve original evidence, all-or-none effects and truthful unknown outcome. |
| N6 | Only supported isolated local-copy recovery in this design; central-dependent restoration remains deferred. No automatic promotion or invented authority. |
| N7 | Current local permission/source changes and unapplied/invalid publications; no activity disable/replacement policy is exercised. |
| N8 | Actual bound printer/input failure or synthetic peripheral fault followed by separate physical qualification. |

`BASE-OFFLINE` retains the original N0/N1/N2 inventory: N1/N2 are required
local variants; N0 is visibly central-deferred. Deferral is never PASS or a
reason to omit the local portion of a mixed scenario.

## Binding gaps and evidence rules

The concrete L1 publication vectors and form/discriminator/recovery invariants
are ready to bind without implementation-derived expected results. The current
guarded empty-draft contract names its exact known wire/version/result behavior.
The native signing/branch application/current and literal-original source,
existing payload/golden history, actual engine permission names, production
storage/RPC/cleanup and installed routes remain genuine integration bindings.
FAA-001–007/032–046/050/053–058/060 require that actual composition where named;
negative Add/Send/BeginCollection variants with genuine historical targets
additionally depend on GAP-LEGACY-1. No case may substitute a bad target, accepting
trust flag, in-memory source, fabricated original view or stubbed service.

Freeze native fixture content and supported golden representations before
execution. Recording an actual fixture key/signature/history binding does not
authorize altering business input, assertions, branch scope, quantities, source
selection or expected results. A behavior clarification needs a new version.
Keep original expected failures/outcomes; never rewrite them to fit observations.

For each concrete run record: family/variant, fixture version and original
identity, actual source/protocol/schema/config revision, platform/roles/driver,
network/fault schedule, independently observed current/original proof and exact
business/ledger/outbox deltas, actual outcome and remaining gaps. Use bounded,
redacted evidence; preserve implementation/design/execution attribution locally.
No runner output or source inspection alone proves the business assertions.

Verdicts remain separate per layer/variant: NOT RUN, PASS, FAIL, BLOCKED or
CENTRAL-DEFERRED with a concrete reason. No source audit, document validation,
test count, codec round trip or known unavailable capability can promote the
project to READY. Owner manual/device acceptance remains separate.

The two explicit owner policy gaps stay unresolved: activity/channel disable or
replacement/draining existing unpaid unsent checks, and broader original-result
disclosure after read-permission revocation. Neither a passing guarded draft nor
a recovered original decides them.
