"""Assemble independent requirements-only design artifacts; NOT application tests.
Inputs restricted by ../.. /AGENTS.md. Run only in the independent QA workspace.
"""
from pathlib import Path
import csv
import hashlib
import json
import re

ROOT = Path('/root/projects/ukkera/ukkera-pos-independent-qa')
OUT = ROOT / 'designs/scope-v1'
REQ = ROOT / 'requirements/original'
DESIGNER = 'qa_scope (independent requirements/test designer)'
BASE = {
    'design_version': 'scope-v1',
    'designer': DESIGNER,
    'implementer': '',
    'executor': '',
    'execution_status': 'NOT_EXECUTED',
    'tested_revision': '',
    'actual_evidence': '',
    'observed_result': '',
    'execution_environment': '',
}
FILES = {
    'accept': 'POS_ACCEPTANCE_SCENARIOS.md',
    'quality': 'POS_TEST_AND_QUALITY_PLAN.md',
    'ops': 'POS_OPERATIONAL_SPECIFICATION.md',
    'policy': 'POS_COMPANY_POLICIES_AND_CATALOG.md',
    'purchase': 'POS_PURCHASING_AND_RECEIVING_DESIGN.md',
    'tasks': 'POS_AGENT_TASKS.md',
    'domain': 'POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md',
    'arch': 'POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md',
    'tech': 'POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md',
    'decisions': 'POS_OPEN_DECISIONS_REVIEW.md',
}

def cite(key, section, line=None):
    c = {'file': 'requirements/original/' + FILES[key], 'section': section}
    if line is not None:
        c['line'] = line
    return c

def dump(name, value):
    (OUT / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

scenarios = []
section = ''
for line_number, line in enumerate((REQ / FILES['accept']).read_text().splitlines(), 1):
    if line.startswith('## '):
        section = line[3:]
    match = re.match(r'^\| ([A-Z]+-\d{2}) \| (.*?) \| (.*?) \|$', line)
    if match:
        sid, trigger, expected = match.groups()
        scenarios.append({
            'scenario_id': sid,
            'source': cite('accept', section, line_number),
            'trigger': trigger,
            'required_observable_result': expected,
        })
assert len(scenarios) == 141 and len({s['scenario_id'] for s in scenarios}) == 141
IDS = {s['scenario_id'] for s in scenarios}
original_rows = {r['scenario_id']: r for r in csv.DictReader((REQ / 'POS_TEST_TRACEABILITY.csv').open())}
assert set(original_rows) == IDS

# Classifications are based on actual required behaviors, not a generic CENTRAL
# label on an original test profile. Initial provisioning is not an excuse to
# classify every already-provisioned local workflow as central.
MIXED = {
    'TAX-01': (
        ['Through the real local activation path, start with company SKU price 100/revision 5 and authorized branch override 120/revision 5. Activate valid revision 6 at 150; the effective local price becomes 150. A late revision-5 branch edit cannot restore 120, and superseded history remains visible.'],
        ['Actual central company-authorized release publication, delivery and acceptance/acknowledgement across the central services.']),
    'TAX-02': (
        ['Activate a valid local package for SKU A only; preserve the unrelated current branch override for SKU B. Reorder/retry packages and reject obsolete changes without partial activation.'],
        ['Central publication/distribution of the SKU-specific company release and central acknowledgement state.']),
    'TAX-03': (
        ['Exercise both configured local preserve and reprice policies on eligible open orders; update eligible unpaid/unlocked versions with visible totals before collection. Paid, partially collected, collection-locked and customer-committed snapshots stay protected.'],
        ['Central authoring, authorization and delivery of the company update/open-order policy.']),
    'TAX-07': (
        ['Provision separate restaurant and clothing companies with separate branches; enforce independent catalog, accounts, effective profiles and all local command/read/subscription/cache/attachment scopes. Reject cross-company IDs and incoming cross-scope package/replication data without business mutation.'],
        ['Actual central catalog/account management, central ingestion/queries and consolidated permissions across the organization.']),
    'TAX-08': (
        ['Create immutable locally numbered fiscal/document intents with original sale/correction links; persist pending/retry/rejected/accepted-as-reported states, bounded retries and audit without repeating a sale or creating a duplicate document. Offline/unknown submission must never be displayed as accepted. Do not fabricate authority acceptance in the fixture.'],
        ['Real central-hosted fiscal submission/deduplication/receipt integration, if that is the selected connector path; actual authorized external fiscal sandbox/production acceptance also remains separately unverified, not an implied local pass.']),
    'REL-02': (
        ['With central disconnected, retain a durable local upload backlog while new work proceeds. Reconnect an actual optional local standby after a long backlog and copy a verified contiguous cut idempotently with bounded memory; never replay sales, stock, cash or print actions. Preserve the independent destination cursors and pending central work.'],
        ['Actual central authentication, durable ingestion, acknowledgements and catch-up under concurrent new business.']),
    'REL-09': (
        ['Restore a complete verified independent local backup/optional standby into a non-authoritative replacement; verify accounts/policies/orders/locks/custody/entitlements and all other required recovery state, then use delegated activation and fresh sessions. Reject bad copies, disclose missing tail, and never resurrect old bearer tokens or clone device keys. Keep the no-independent-copy exception visible.'],
        ['Production central recovery-package creation/download/key-recovery and full restoration from that actual central source. A synthetic qualification package is not evidence of the real central recovery path.']),
    'CFG-01': (
        ['Activate a policy containing both amount and percentage discount ceilings. Real local commands and inline approvals enforce both, including direct edited requests and boundary amounts; reject excess without changing the order or cash/stock.'],
        ['Central company-head authentication, authorized policy authoring/publication and distribution.']),
    'CFG-03': (
        ['A delegated local branch administrator cannot exceed company limits, override explicit denies, mint self-elevating grants or view/export wider reports. Local attempts are denied and audited with no grant or report-data leakage.'],
        ['Equivalent denial at actual central company-wide grant/report administration endpoints.']),
    'CFG-05': (
        ['While disconnected, current valid local policy remains active and displayed freshness does not claim a remote change is applied. On valid revocation-package activation, immediately recheck sessions, commands, reads, subscriptions and cached cost/report fields; suppress stale callbacks.'],
        ['Real central revocation creation, pending-delivery status, authenticated transport and receipt of the master application acknowledgement.']),
    'CFG-06': (
        ['Through actual local report/query/export/direct-ID and alternate registered paths, quantity permission never exposes costs, margin or export. Redact before serialization, scope related IDs, and clear sensitive cached views after revocation.'],
        ['Equivalent company-head grants and field/export filtering on the actual central report/API surfaces.']),
    'CAT-01': (
        ['Native local draft/import preview creates only selected size/color combinations, stable independent SKU/barcode identities and inherited defaults; repeat/resume import cannot duplicate local staging or activated records. Exercise any delegated/preallocated local creation path against real persistence. Global publication must remain pending rather than masquerading as branch authority.'],
        ['Actual central company catalog publication and company-wide SKU/barcode uniqueness across branches.']),
    'PUR-09': (
        ['On each provisioned branch, normalized supplier-reference duplicate entry and repeated operation IDs yield only one local invoice/effect. Independent offline branches retain their actual receipts and durable conflict-detection evidence without claiming prior global uniqueness or silently deleting either receipt.'],
        ['Detect the cross-branch conflict through real central synchronization and route it to one actual designated settlement authority with controlled resolution.']),
    'PUR-10': (
        ['Using authenticated previously provisioned fixed branch PO allocations, each local master consumes only its own remaining allowance. Wrong-branch, excessive and concurrent requests reject atomically; missing shared central approval stays pending and routine sales continue.'],
        ['Actual company allocation authoring/reallocation, release acknowledgement and distribution across branches.']),
    'UX-01': (
        ['Interrupt the real local wizard after catalog/opening import; resume the saved step and original import/opening IDs without duplicate SKU, stock, valuation or opening supplier balance. Validate dry-run errors and rejected rows without partial unintended posting.'],
        ['Initial central company/branch establishment and global catalog publication steps of the full wizard; local continuation does not claim those services were exercised.']),
    'UX-03': (
        ['Exercise training sale, return and close in a separate database and identity/transport/numbering namespace. Go-live is auditable and excludes all training stock/money/documents from live local ledgers and live sync/fiscal jobs.'],
        ['Production central live-ingestion and fiscal endpoints must also reject training identities/events when that phase is authorized.']),
    'UX-04': (
        ['With a clearly identified already-provisioned synthetic branch fixture, complete actual local credential activation, account lifecycle, client admission, recovery-access checks and mobile notice/idle policy. No standby is required, and subsequent WAN loss/restart does not trigger a recurring wizard or cloud lease. This does not establish first-time trusted central registration.'],
        ['Actual initial central branch/device enrollment and verification of the supported central recovery route. An authenticated offline first-install product is not assumed or silently required by the original baseline.']),
    'UX-08': (
        ['A committed sale survives printer failure/unknown print outcome; the real print job and marked reprint reuse the original document without another sale. Native report views clearly label any cached/provisioned company data as stale/incomplete and do not invent offline-branch totals.'],
        ['Actual central consolidated company report computation and per-offline-branch freshness over the real synchronization service.']),
}

AREA = {
    'CASH': ['commerce'], 'OWN': ['auth', 'commerce'],
    'KIT': ['commerce', 'stock'], 'STK': ['stock'],
    'PAY': ['commerce', 'stock'], 'RET': ['commerce', 'stock'],
    'TAX': ['commerce', 'auth'], 'REL': ['resilience', 'auth', 'commerce', 'stock'],
    'CFG': ['auth'], 'PRC': ['commerce', 'stock'],
    'CAT': ['stock', 'commerce'], 'PUR': ['stock', 'commerce', 'auth'],
    'UX': ['resilience', 'auth', 'commerce', 'stock'],
}
FAMILY_NEEDS = {
    'CASH': 'Use actual drawer/opening/movement/close/review screens and production cash service; independently reconcile signed ledger, physical-cash observation, cutoff, actors and immutable reports.',
    'OWN': 'Use actual branch login/order/handoff/table/receipt screens plus production list/direct-ID/subscription and command paths; inspect ownership transitions, previous actors and preserved stock/tender allocations.',
    'KIT': 'Use real order and station/production screens plus production recipe/reservation/task/issue/waste and print-outbox persistence; independently count per-portion stock/cost and unchanged customer charges.',
    'STK': 'Use actual scan/inventory/receiving/count/inspection screens plus production stock allocation/ledger queries from fresh connections; reconcile sellable/reserved/held quantities and source identities.',
    'PAY': 'Use real collection/fulfillment/incident/courier/correction screens and production payment/custody/stock persistence; synthetic terminal evidence records an external event, never an actual charge or a fake bank verification.',
    'RET': 'Use actual historical-receipt/claim/inspection/refund/exchange screens and production entitlement/reservation/cash/stock records; calculate original refundable allocations and remaining obligations independently.',
    'TAX': 'Use actual price/tax/policy/receipt/report screens and local production calculation/activation/ledger paths; independently calculate allocations and compare stored historical snapshots before and after changes.',
    'REL': 'Use actual installed branch runtime and protected same-device/P2pKit adapters with real production storage, process termination, reconnect and supported recovery; inspect durable results, authority, complete state and visible gaps.',
    'CFG': 'Use actual policy/approval/report/alert screens and every registered protected local command/read/export/subscription surface; test direct bypass attempts and inspect no side effects and no sensitive-data leakage.',
    'PRC': 'Use real pricing/promotion preview and cashier/return paths; independently calculate eligible unit allocations, stacking, locked totals and source cost-versus-price separation.',
    'CAT': 'Use real catalog/import/variant/unit/recipe/kit/production/deposit interfaces and production persistence; distinguish unpublished global draft from authorized activated local capability; inspect identities and historical quantities.',
    'PUR': 'Use actual supplier/PO/receiving/inspection/invoice/settlement/claim/cost screens and production stock/custody/payable/cash services; reconcile ordered, held, accepted, billed and actually paid amounts separately.',
    'UX': 'Use the actual native application and production local persistence/services rather than a demo screen; inspect UI state, actors, operation IDs and durable business outcomes through interruption and restart.',
}
REQUIRED_VARIANTS = [
    'valid_transition', 'wrong_actor_scope_direct_request', 'boundary_input',
    'stale_version_policy_or_approval', 'duplicate_same_operation_same_payload',
    'same_operation_changed_payload_or_actor', 'concurrent_delivery',
    'failure_before_commit', 'failure_after_commit_before_response',
    'process_restart_supported_restore', 'back_logout_account_switch_background',
]
for s in scenarios:
    sid = s['scenario_id']
    family = sid.split('-')[0]
    row = original_rows[sid]
    s.update(BASE)
    s['classification'] = 'MIXED' if sid in MIXED else 'LOCAL'
    s['local_obligations'] = MIXED[sid][0] if sid in MIXED else [s['required_observable_result']]
    s['central_deferred_obligations'] = MIXED[sid][1] if sid in MIXED else []
    s['classification_rationale'] = ('The central-dependent behavior is listed separately; every local check remains mandatory.' if sid in MIXED else 'The specified business behavior can and must be verified on a provisioned local branch; central absence is not a deferral.')
    s['assigned_areas'] = AREA[family]
    s['source_task_families'] = [row['owner_task_family'], row['independent_reviewer_family']]
    s['local_test_needs'] = [FAMILY_NEEDS[family], 'Rejected business operations must leave domain, cash, stock, entitlement and downstream jobs unchanged, except explicit rejection/security audit; existing external physical evidence remains unresolved rather than erased.']
    s['required_layers'] = ['L1_INDEPENDENT_EXPECTATIONS', 'L2_REAL_PRODUCTION_PERSISTENCE', 'L3_REAL_LOCAL_SERVICES', 'L4_BUSINESS_E2E', 'L5_FAULT_SECURITY']
    s['required_platform_roles'] = ['ALL_MASTER', 'ALL_CLIENT']
    if family in {'UX', 'CFG', 'CAT', 'PRC', 'PUR', 'TAX'}:
        s['required_platform_roles'].append('CMP_LOCAL_ADMIN_OR_SCOPED_OFFLINE_ADMIN_UI')
    if sid in {'KIT-07', 'KIT-08', 'STK-05', 'REL-07', 'UX-04', 'UX-05', 'UX-08', 'CAT-03'}:
        s['required_layers'].append('L6_PHYSICAL_UNVERIFIED_UNTIL_EXECUTED')
    s['network_failure_profiles'] = [p for p in row['required_network_failure_profiles'].split(';')]
    s['profile_note'] = 'BASE-OFFLINE retains local portions of N0 plus N1/N2; no real central service is started in this phase. Required central-positive profile variants remain deferred, never passed. N4/N5 apply to every financial mutator.'
    s['original_fixture_ids'] = row['fixture_ids'].split(';')
    s['required_variants'] = REQUIRED_VARIANTS
    s['feature_ids'] = []

GATES = []
section = ''
for line_number, line in enumerate((REQ / FILES['quality']).read_text().splitlines(), 1):
    if line.startswith('## '):
        section = line[3:]
    match = re.match(r'^\| (Q-[A-Z]+-\d{2})(?:: ([^|]+))? \| (.*?) \|$', line)
    if match:
        gid, label, required = match.groups()
        GATES.append({'gate_id': gid, 'label': label or '', 'source': cite('quality', section, line_number), 'required_checks_verbatim': required})
assert len(GATES) == 79 and len({g['gate_id'] for g in GATES}) == 79
GATE_IDS = {g['gate_id'] for g in GATES}

CENTRAL_GATES = {f'Q-BE-{i:02d}' for i in range(1, 8)}
MIXED_GATES = {
    'Q-BE-08': (['Local branch financial interfaces reject central-admin/service identity as employee authority; retain separate credential stores. Training events cannot be queued into live local upload/fiscal paths.'], ['Actual central rejection of branch bearer tokens and wrong-branch/master impersonation, and live central ingestion rejection of training/development data.']),
    'Q-BE-09': (['Native app exposes correct local/delegated workflows and clearly pending global drafts; validate local package activation/version status and local report-field/export/alert access against real services. Do not claim successful central authoring from a fake service.'], ['Actual CMP-to-central authenticated catalog/policy/report requests, central field/export/alert filtering and consolidated freshness.']),
    'Q-BE-10': (['Local command/read/event/snapshot version readers and writers round-trip exact values and reject incompatible participants before mutation; preserve compatible pending operations.'], ['Generator/SDK export repair and real generated Go/central schema/client compatibility.']),
    'Q-SEC-06': (['After authentic local activation of a revocation, enforce it on local commands/queries/subscriptions/exports/caches even if a notification was lost; show the currently applied version while offline.'], ['Actual central revocation authoring, pending-intent reporting and authenticated central delivery/acknowledgement.']),
    'Q-RES-08': (['Restore actual local/standby coherent checkpoints, compatible old schema fixtures and reject incomplete/corrupt/stale copies. With no independent copy show the missing-tail/recovery exception rather than a lossless success.'], ['End-to-end restoration from a real central-produced recovery package with its actual security and coverage contract.']),
    'Q-RES-11': (['Run real Room crash/recovery, local-standby backlog replication and printing while new local business proceeds; retain unsent central outbox, bound queues and protect foreground commits.'], ['Real central ingestion and cloud catch-up during the combined workload.']),
    'Q-RES-14': (['Local reports expose their actual checkpoint and recovery gaps and reconcile cash/stock custody against immutable ledgers; a cached central total is visibly stale/incomplete.'], ['Actual central report projection lag and completeness under central ingestion/recovery.']),
    'Q-UX-10': (['Rehearse actual native local catalog draft/import preview, activated price/policy display, partial receipt/inspection/invoice mismatch/authorized payment/credit and local reports; global publication remains pending and no fake central authoring is counted.'], ['Actual central catalog/price/policy publication and multi-branch consolidated report with an offline branch.']),
    'Q-PERF-04': (['Drain 250000 actual local standby recovery events while new commands continue, with durable resumable cursors and bounded memory; maintain the independently pending central outbox. Use measured incoming event rate and report throughput.'], ['Equivalent real central upload/ingestion/acknowledgement catch-up capacity.']),
    'Q-PERF-05': (['Execute the required 24h N2 and 72h local connected/reconnecting P1 workloads using real master/client/optional standby, exact ledger reconciliation and resource bounds.'], ['Central-connected/ingestion portions of the 72h combined soak after owner approval.']),
}

for g in GATES:
    gid = g['gate_id']
    g.update(BASE)
    g['classification'] = 'CENTRAL_ONLY' if gid in CENTRAL_GATES else 'MIXED' if gid in MIXED_GATES else 'LOCAL'
    g['local_applicable'] = gid not in CENTRAL_GATES
    g['local_obligations'] = [] if gid in CENTRAL_GATES else MIXED_GATES[gid][0] if gid in MIXED_GATES else [g['required_checks_verbatim']]
    g['central_deferred_obligations'] = [g['required_checks_verbatim']] if gid in CENTRAL_GATES else MIXED_GATES[gid][1] if gid in MIXED_GATES else []
    g['assigned_areas'] = ['auth', 'resilience'] if gid.startswith('Q-SEC') else ['resilience']
    if gid.startswith('Q-UX'):
        g['assigned_areas'] = ['resilience', 'commerce', 'stock', 'auth']
    g['test_needs'] = ([] if gid in CENTRAL_GATES else [
        'Create frozen independent expected outcomes for every listed gate obligation, not only a smoke test.',
        'Exercise the claimed actual production boundary; static/unit success cannot replace required real storage, services, installed UI or named physical hardware.',
        'Record per-platform/variant evidence separately; an unexecuted or central-deferred variant never becomes PASS from a count or inventory validation.',
    ])
    g['resilience_case_ids'] = []

FEATURES = []

def expand(patterns, known):
    out = []
    for item in patterns.split():
        if '..' in item:
            a, b = item.split('..')
            prefix, start = a.rsplit('-', 1)
            end = int(b.rsplit('-', 1)[-1])
            values = [f'{prefix}-{i:02d}' for i in range(int(start), end + 1)]
        elif item.endswith('*'):
            values = sorted(x for x in known if x.startswith(item[:-1]))
        else:
            values = [item]
        for v in values:
            assert v in known, v
            if v not in out:
                out.append(v)
    return out

def feature(fid, name, areas, refs, scenario_refs, gate_refs, obligations, needs, ui, boundaries, *, central=None, when='Required baseline', tasks=''):
    FEATURES.append({
        'feature_id': fid, 'name': name, 'classification': 'MIXED' if central else 'LOCAL',
        'required_when': when, 'assigned_areas': areas.split(),
        'requirements': [cite(key, sec) for key, sec in refs],
        'scenario_ids': expand(scenario_refs, IDS), 'engineering_gate_ids': expand(gate_refs, GATE_IDS),
        'task_ids': tasks.split(), 'local_obligations': obligations,
        'central_deferred_obligations': central or [], 'test_needs': needs,
        'ui_surfaces': ui, 'production_boundaries': boundaries,
        **BASE,
    })

# Feature inventory is intentionally broader than the 141 scenarios. A scenario
# mapping alone does not cover the unnumbered baseline, screens or real adapters.
feature('LF-CORE-01', 'Four activity profiles and a shared local operating core', 'auth commerce stock resilience', [('ops','11. First-release feature baseline'),('arch','1. Accepted requirements')], 'TAX-07 UX-05', 'Q-UX-07..Q-UX-10',
 ['Restaurant, cafe, clothing and supermarket each expose their applicable complete native workflows on a shared authority/ledger model; one organization can contain independently configured companies.'],
 ['Rehearse a full shift separately for all four profiles, not only a retail checkout; verify disabled inapplicable controls do not disable mandatory shared behavior.'], ['Activity/profile setup and all branch workspaces'], ['CMP application','Actual local domain services and durable database'], tasks='T10 T17 T18 T19 T20 T21 T22 T29 T35')
feature('LF-CORE-02', 'One authoritative local production runtime', 'resilience auth commerce stock', [('arch','11. Authoritative local command execution'),('tech','1. Fixed technology and product boundaries')], 'REL-01 REL-03 REL-04 UX-07', 'Q-DB-03 Q-DB-05 Q-DI-01 Q-RES-04',
 ['One active branch master, including one-device operation; protected same-device adapter and real P2pKit clients invoke identical permissioned production handlers. No direct UI DAO writes, client financial finalization, in-memory demo replacement or central-direct fallback.'],
 ['Compare one-device and remote-client sale/return/receiving/close records using fresh production reads; deny a disconnected client and unauthenticated local adapter without effects.'], ['Branch connection status and cashier workspace'], ['Headless master runtime','Protected local adapter','P2pKit','Room/SQLite'], tasks='T05 T09 T17')
feature('LF-CORE-03', 'Exact money, quantity, rounding and serialization', 'commerce stock resilience', [('domain','2.1 Required scalar contracts'),('quality','6. Exact arithmetic, properties and independent reference models')], 'CASH-03 TAX-04 TAX-05 CAT-02 CAT-03 PUR-13..PUR-15 PRC-03', 'Q-SEC-07',
 ['EGP two-decimal minor-unit postings; exact quantities up to six fractional digits and unit price/cost up to eight initially; half-up at declared monetary boundaries, stable largest-remainder allocation; checked bounds and versioned rounding. Preserve string identifiers/leading zeros and exact JSON integer strings.'],
 ['Independent rational arithmetic verifies totals, fractional quantities, refunds and last-unit value residuals; reject overflow, excess precision, NaN/infinity, incompatible currencies/dimensions without any posting on every runtime.'], ['Amount, quantity and tax controls; receipts'], ['Production scalar/serializer and pricing/stock persistence'], tasks='T04 T12')
feature('LF-CORE-04', 'Atomic commands, durable identity and honest result recovery', 'resilience commerce stock auth', [('domain','5. Command envelope, transaction result and error contracts'),('arch','11. Authoritative local command execution')], 'REL-04 REL-10 PAY-04 KIT-02 STK-06 PUR-16 UX-06', 'Q-DB-03 Q-RES-02 Q-SEC-09',
 ['Persist initiating operation ID before submit; bind branch/original actor/semantic payload independently of transport request and authority epoch. Commit business facts, result, audit, journal and jobs together. Expose committed/rejected/in-progress/not-recorded/unknown distinctly; only retry the original operation under recovery rules.'],
 ['Inject cancellation and process failure at admission/write/commit/response; same ID/content recovers once after restart or approved replacement, changed payload/actor rejects, and NOT_RECORDED never means a bank payment failed.'], ['Pending operation and recovery views'], ['Client protected journal','Command handler','Production transaction/result/outbox store'], tasks='T05 T09 T16 T32')
feature('LF-CORE-05', 'Immutable history, audit and scoped evidence retention', 'resilience auth commerce stock', [('ops','12. Domain records and command boundaries for the new YAML'),('domain','3. Persistence layout and data movement'),('policy','5. Returns, complaints and customer remedies')], 'CASH-10 RET-09 RET-13 KIT-09 PAY-10 PUR-15', 'Q-DB-02 Q-SEC-08 Q-RES-09',
 ['Keep original actors, snapshots, source allocations and posted facts immutable; corrections append links. Account/product archive cannot cascade-delete history. Retain locally accessible protected receipt/claim evidence for the longest applicable configured remedy/record window, including unresolved obligations.'],
 ['Rename/disable/archive referenced records and change current policy; historical receipts/audit remain readable only to authorized roles and still support offline returns. Test archive retrieval and retention boundaries with unresolved claims.'], ['History/audit, receipt lookup, document attachments'], ['Production history/retention/attachment storage'], tasks='T05 T20 T27 T32')
feature('LF-CORE-06', 'Time, business day and collision-free numbering', 'resilience commerce', [('domain','2.1 Required scalar contracts'),('ops','4. Cash drawers, cashier sessions and business days'),('arch','13. Monetary and order invariants')], 'CASH-07 CASH-09 RET-11 REL-08', 'Q-RES-12',
 ['Separate UTC event time, Africa/Cairo date, configurable business cutoff and legal document date. Durable sequences/UUIDs and receipt numbering never reuse identity across clock jumps, restart, restore or handover.'],
 ['Cross midnight/cutoff and DST using deterministic clocks; roll clock backward and exhaust counters. Verify order, session age/locks/throttling and document identity do not reset or collide.'], ['Timezone/day configuration and dated documents'], ['Production clock/ID/numbering and ledger paths'], tasks='T04 T14 T31 T32')
feature('LF-CORE-07', 'Typed validation and actionable no-side-effect errors', 'auth resilience commerce stock', [('domain','5.4 Typed error taxonomy'),('quality','5. Required command expansion for every business scenario')], 'STK-01 STK-03 OWN-09 CFG-08 REL-03', 'Q-SEC-07 Q-UX-04',
 ['Bound and validate input before costly work; return stable safe codes/message arguments with permitted resolution details. Reject wrong identity, stock, entitlement, approval, stale version, incompatible schema and storage faults without pretending success or erasing physical evidence.'],
 ['Exercise every registered mutating boundary with invalid values and direct hostile requests; assert business ledgers/jobs unchanged except allowed rejection audit and verify localized specific next actions.'], ['Validation, conflict, permission and recovery dialogs'], ['Every production command/read adapter'], tasks='T02 T05 T08 T09 T32')
feature('LF-CORE-08', 'Scoped snapshots, durable change cursors and bounded content', 'resilience auth', [('arch','16. Client projections, realtime hints and peripherals'),('domain','6. Procedure groups and read contracts')], 'OWN-03 CFG-05 REL-03 REL-04', 'Q-SEC-07 Q-RES-04 Q-DB-07',
 ['Snapshot at a consistent authorized cut; apply page and cursor atomically; missed notifications recover by pull and expired cursor requires fresh snapshot. Enforce byte/row/page/attachment limits and local identity scopes.'],
 ['Drop/reorder notifications and crash during page apply; KDS/order/stock views converge without duplicate work. Revoke access and replay old cursors; protected records remain unavailable. Test bounded large catalog/attachment transfers and cancellation.'], ['Search, lists, KDS and realtime status'], ['Production queries/change stream','Client persistent projections','Content transfer'], tasks='T09 T23 T32')

feature('LF-AUTH-01', 'Separate company, branch, employee and service authority', 'auth resilience', [('domain','1. Authorities, identities and modes in one application'),('arch','5. Device connection and employee identity')], 'OWN-01 OWN-02 TAX-07 UX-07', 'Q-SEC-04 Q-BE-08 Q-NAV-07',
 ['Branch accounts belong to one branch even for the same human; device admission is not employee login. Company admin, master service, employee and narrow KDS/courier principals have separate protected stores and navigation roots.'],
 ['Attempt cross-branch/company login and supplied actor spoofing through actual local adapters; a central admin/service credential cannot record a cashier operation and old-user callbacks cannot appear in a new user session.'], ['Branch sign-in, company/branch selector, security roots'], ['Local session/admission registry','Protected credential and cache stores'], central=['Actual central login/company management sessions and their API boundary qualification.'], tasks='T07 T08 T10 T28A')
feature('LF-AUTH-02', 'Trusted local device enrollment and trust persistence', 'auth resilience', [('arch','5. Device connection and employee identity'),('tech','8. P2pKit and typed transport integration')], 'REL-01 REL-03 UX-04', 'Q-SEC-01 Q-SEC-02',
 ['Local delegated administration admits clients to the provisioned branch with protected unique identity and pinned master trust; prelogin access is a minimal allowlist. Discovery/address changes never grant trust, and expired/reused/wrong-branch admission must fail.'],
 ['Use real enrollment screens and real encrypted P2pKit, restart both sides, move endpoint with same identity and present changed identity at same address. Verify peer-only access cannot read financial data.'], ['Pair/admit/revoke device and connection recovery'], ['Production admission and trust store','P2pKit secure sessions'], tasks='T08 T09 T28E')
feature('LF-AUTH-03', 'Local employee provisioning, activation, reset and disable', 'auth', [('arch','6. Local account provisioning and authentication'),('policy','1. Company head, delegation and configurable limits')], 'OWN-01 CFG-03 CFG-05 UX-04', 'Q-SEC-03 Q-SEC-06',
 ['Authorized delegated local administrator can create/activate/reset/disable a branch account offline within company grants. A synced directory profile alone is not an established credential; no insecure default administrator or plaintext password distribution.'],
 ['Create a synthetic local employee through the real UI/service, establish own protected credential, login, reset and disable across restart; unauthorized actor cannot create/reset/reenable accounts and stale package cannot resurrect a local disable.'], ['People, activation/reset and account status'], ['Production local account lifecycle','Secure verifier store','Persistent throttling'], central=['Central directory creation/reset intent and protected delivery remain central-phase work.'], tasks='T08 T24 T28A T29')
feature('LF-AUTH-04', 'Offline login, refresh rotation and persistent throttling', 'auth resilience', [('arch','6. Local account provisioning and authentication'),('arch','7. Tokens and permission enforcement')], 'REL-01 REL-07 UX-04', 'Q-SEC-03 Q-RES-03',
 ['Authenticate locally with protected employee credential; optional PIN uses qualified protection/throttling. Local access/refresh lifecycle works without WAN; persistent guessing controls survive restart and clock rollback. Refresh rotation is atomic; lost replies do not mint unrelated sessions.'],
 ['Exercise real login/refresh/expiry/revocation repeatedly with WAN blocked, failed logins and restart. Concurrent refresh/old-token replay must obey the configured policy or require safe local re-login without cloud dependency.'], ['Sign-in/lock/credential-change'], ['Production local auth and secure session registry'], tasks='T08')
feature('LF-AUTH-05', 'Logout, session revocation and explicit device move', 'auth resilience commerce', [('arch','8. Switching users without data leakage or misattribution'),('ops','2. Accounts, ownership and everyday access')], 'OWN-02 CASH-06 UX-06 UX-07', 'Q-SEC-04 Q-NAV-07 Q-DI-02',
 ['One interactive session per account by default; explicit authorized device move, with configurable bounded same-branch additional sessions. Logout/revocation clears private UI/tokens/subscriptions immediately without stopping master or transferring drawer; offline revocation intent stays truthful and durable. Unresolved operations remain protected and attributed to their originator.'],
 ['A then B on same device, A move to another admitted device, disconnected logout and late response tests; verify old tokens/personal data excluded and financial recovery never becomes B collection.'], ['User switch, lock, logout, session management'], ['Production session and client private-state lifecycle'], tasks='T08 T10')
feature('LF-AUTH-06', 'Company ceilings, granular grants and least-privilege enforcement', 'auth', [('policy','1. Company head, delegation and configurable limits'),('arch','9. Administration-defined roles with useful defaults')], 'CFG-01..CFG-06 CFG-08 OWN-03 OWN-07', 'Q-SEC-05 Q-SEC-06',
 ['Editable defaults for cashier/waiter/kitchen/inventory/manager/auditor/service roles; current local grants enforce explicit deny, bounded branch delegation, both amount and percentage ceilings, separate perform/approve/administer permissions. Omission is not unlimited authority; unknown grants deny.'],
 ['Exercise command, direct read, related ID, subscription and export under allow/deny/missing-limit matrices. Routine checkout remains available when unrelated optional approvals are unconfigured.'], ['Roles, limits, permission failures'], ['Production policy evaluator on every local boundary'], central=['Company-head central grant publication and online global role administration.'], tasks='T08 T24 T28A')
feature('LF-AUTH-07', 'Inline version-bound approvals and bounded self-approval', 'auth commerce stock', [('policy','1. Company head, delegation and configurable limits')], 'CFG-01 CFG-02 CFG-04 UX-07', 'Q-SEC-05 Q-UX-05',
 ['Approver authenticates personally inside cashier flow; grant binds requester, branch, action, document/version, lines, amount and reason. Changed request invalidates approval. Named company-explicit self-approval applies only to authorized actions, never an implicit recovery/write-off bypass.'],
 ['Approve then change quantity/amount/actor/action; deny stale grant without mutation. Replay approval and test bounds. Cashier remains collector before/after manager dismissal and logout.'], ['Approval prompt and audit'], ['Production approval/session/policy and guarded commands'], tasks='T08 T14 T16')
feature('LF-AUTH-08', 'Owner-private orders and narrow task/receipt projections', 'auth commerce', [('ops','2. Accounts, ownership and everyday access'),('policy','2. Reports, exports and operational alerts')], 'OWN-03 OWN-07 OWN-10 CFG-06', 'Q-SEC-04 Q-SEC-06',
 ['Ordinary coworkers cannot list/open/edit/subscribe/cache another owner order. Kitchen/courier see only assigned work; authorized return staff get only necessary historical receipt fields. Quantity access does not grant cost/margin/customer/export access.'],
 ['Test UI, direct ID, related ID, alternate endpoints, subscriptions and cached projection after role change; assert field absence before serialization rather than merely hidden controls.'], ['Own-order lists, KDS, courier, historical receipt lookup'], ['Production authorized query/projection layer'], tasks='T08 T15 T19 T20 T27')
feature('LF-AUTH-09', 'Named offline recovery delegation and protected service secrets', 'auth resilience', [('arch','9. Administration-defined roles with useful defaults'),('arch','18.6 Emergency replacement when the old device cannot resume'),('tech','7.2 Durability, encryption and lifecycle')], 'REL-05 REL-06 REL-09 UX-04', 'Q-RES-06 Q-RES-10 Q-DB-10',
 ['Locally prepared company-named recovery delegate authenticates separately and approves a particular target/checkpoint/handover. Generic manager, paired device or backup possession is insufficient. Device keys and service material are independent of cashier credentials and never cloned/exported as bearer secrets.'],
 ['With old master and WAN unavailable, verify correct/incorrect delegate and target approval; deny key unavailable, wrong-branch and stolen backup without creating an authority. Verify local recovery access remains usable after safe restart.'], ['Recovery access setup and delegated recovery approval'], ['Production protected recovery auth','Platform keystore','Authority records'], central=['Actual central issuance/distribution of named delegation and central key recovery.'], tasks='T08 T25 T26 T28E')
feature('LF-AUTH-10', 'Privacy, secure storage and bounded diagnostics', 'auth resilience', [('tech','7.2 Durability, encryption and lifecycle'),('quality','9. Authentication, tenancy and transport security')], 'OWN-02 CFG-07 UX-07', 'Q-SEC-03 Q-SEC-08 Q-SEC-10',
 ['Qualified verifier/crypto and platform storage protect credentials, tokens, keys and backups. Logs, crash/diagnostic exports, notification previews, screenshots/app-switcher views and image caches must not disclose secrets or unauthorized contact/cost data.'],
 ['Use synthetic canary secrets/private fields; exercise errors, logout, backup/export and notifications and verify absence on all exposed paths. Check OS permission/keystore failures fail closed without new permissive identity.'], ['Diagnostics, privacy previews and secure-storage failures'], ['Production logger/export/notification','Platform protected storage and app privacy'], tasks='T08 T32')

feature('LF-SETUP-01', 'Resumable role-aware native setup and live acknowledgement', 'auth resilience commerce stock', [('policy','7. Branch setup wizard and go-live'),('tasks','T29 — setup, import and isolated training')], 'UX-01..UX-04', 'Q-UX-06',
 ['Wizard persists activity/branch identity, EGP/Cairo/cutoff/legal identity, channels/policies, accounts/recovery, master/client setup, catalog/locations, openings and peripherals. Resume safe checkpoints; responsible go-live acknowledgement is auditable. No recurring wizard/cloud lease on restart.'],
 ['Interrupt each local setup step and resume through the actual app; repeat stable import/opening IDs and verify no duplicated ledgers. Required versus optional readiness actions are distinguished.'], ['Setup wizard and go-live checklist'], ['Production setup state, local services and persistence'], central=['Initial trusted organization/company/branch registration and actual central recovery verification; already-provisioned qualification fixture must be clearly labelled.'], tasks='T29 T28A T28E')
feature('LF-SETUP-02', 'Catalog import preview, validation and retry-safe application', 'stock commerce auth resilience', [('policy','6. Composable product catalog'),('tasks','T29 — setup, import and isolated training')], 'UX-01 CAT-01 CAT-08 CAT-09', 'Q-UX-06 Q-DB-09',
 ['Offer sample CSV, explicit mappings/dry-run errors and duplicate detection for variants/barcodes/UOM/recipes/tax/tracking. Preview counts, persist import identity/checkpoints and preserve unaffected valid records on rejection. Global new identifiers remain unpublished unless preallocated/authorized.'],
 ['Import valid/duplicate/corrupt rows with interruption/resume; verify stable SKU/opening IDs, exact quantities and explicit partial-import policy instead of unnoticed duplicates or scope leakage.'], ['Catalog import and validation preview'], ['Production local staging/validation/activation and bounded file parsing'], central=['Global catalog publication and cross-branch uniqueness at central authority.'], tasks='T11 T28B T29')
feature('LF-SETUP-03', 'Opening stock, valuation, supplier obligations and cash', 'stock commerce', [('policy','7. Branch setup wizard and go-live'),('ops','11. First-release feature baseline')], 'UX-01 UX-02 CASH-01', 'Q-UX-06 Q-DB-03',
 ['Count opening stock by location/lot/serial with value; opening supplier debt is explicit migration/opening evidence, not a fictional purchase. Opening drawer float is a separate custody record, with sales/revenue zero.'],
 ['Enter, retry and resume opening quantities/value, liabilities and float; independently reconcile quantity/value/cash with zero sales and no duplicate receipt/invoice.'], ['Opening inventory, supplier balances and drawer count'], ['Production opening/stock/cost/cash/obligation ledgers'], tasks='T13 T14 T22 T29')
feature('LF-SETUP-04', 'Isolated training and synthetic owner qualification', 'resilience auth commerce stock', [('policy','7. Branch setup wizard and go-live'),('domain','1. Authorities, identities and modes in one application')], 'UX-03 UX-04', 'Q-UX-06 Q-BE-08',
 ['Training uses distinct database, transport identity and receipt namespace. Real production local handlers/persistence must also be exercised using a labelled synthetic already-provisioned qualification fixture; training/demo stores cannot stand in for that integration. No production-default admin is introduced.'],
 ['Run sample sale/refund/close in training then switch live; verify no training money/stock/numbering/outbox appears. Separately run the production local path against isolated synthetic accounts and preserve fixture manifest.'], ['Training banner, live switch, qualification setup instructions'], ['Actual production local services','Separate training/live storage and identity'], central=['Live central ingestion/fiscal rejection of training after owner authorization.'], tasks='T03 T29 T35')
feature('LF-SETUP-05', 'Native administration, offline drafts and actual local delegation', 'auth commerce stock resilience', [('domain','1. Authorities, identities and modes in one application'),('tasks','T28A — native company, branch and people administration'),('tasks','T28B — native catalog, pricing and policy administration'),('tasks','T28C — native inventory and purchasing administration'),('tasks','T28D — native reports, alerts and export administration'),('tasks','T28E — native device and recovery administration')], 'CFG-03 CFG-05 TAX-01 UX-01 UX-08', 'Q-BE-09 Q-UX-10 Q-NAV-07',
 ['Complete CMP screens cover structure/people/catalog/price/policy/inventory/purchasing/reports/devices/recovery. Local delegated actions call actual master services; unavailable global administration is a clearly pending draft, never fake success or a developer-console dependency.'],
 ['Exercise local parts of all five administration areas, reauthorize saved drafts after permissions/revisions change, and check context/cache isolation. Inventory, purchasing and recovery cannot be reduced to static screens.'], ['T28A–T28E native administration workspaces'], ['Production local administrative services and durable drafts'], central=['Actual remote unpaired-device company login and global management/report publication endpoints, without requiring a branch master for those central operations.'], tasks='T28A T28B T28C T28D T28E')

feature('LF-CAT-01', 'Simple stocked SKUs, capabilities, assortment and attributes', 'stock commerce auth', [('policy','6. Composable product catalog'),('ops','11. First-release feature baseline')], 'CAT-01 CAT-08 CAT-09 TAX-07', 'Q-UX-04',
 ['Company templates compose can-purchase/sell/produce, tracked stock and fulfillment; branch assortment is distinct from company base. Typed searchable attributes (brand/material/flavor/allergens) cannot run arbitrary stock/payment behavior. Archive instead of deleting historical identity.'],
 ['Create/preview representative products for all activities; authorize local changes and validate activated catalog. Invalid capability edits fail without disabling existing valid sales.'], ['Product template/editor, category and branch assortment'], ['Production catalog validation/activation','Stock/pricing services'], central=['Company-global catalog publication/uniqueness.'], tasks='T11 T28B')
feature('LF-CAT-02', 'Selected size/color variants and labels', 'stock commerce', [('policy','6. Composable product catalog'),('ops','11. First-release feature baseline')], 'CAT-01 UX-05', 'Q-UX-08',
 ['Generate only explicitly selected valid combinations; each stocked variant has independent SKU, stock and barcode with inherited defaults. Preview counts and support bulk prices/barcodes and clothing labels.'],
 ['Choose a sparse size/color matrix, import twice and scan/return individual variants; assert unselected combinations absent and stock/receipt identity preserved. Qualify physical label printing separately.'], ['Variant creation/selection, bulk editor and label output'], ['Production catalog/import','Variant stock and scanner paths'], central=['Actual company publication of global variant/barcode identifiers.'], tasks='T11 T28B T30')
feature('LF-CAT-03', 'Units, packs and exact measured quantities', 'stock commerce', [('policy','6. Composable product catalog'),('purchase','4. Receiving, units and quality')], 'CAT-02 CAT-03 STK-05', 'Q-UX-09',
 ['Product-specific base/purchase/sale units and precise dimension-compatible conversions; historical documents pin pack definition. Weighted/manual entry obeys SKU precision; mass-volume requires explicit evidenced product conversion.'],
 ['Receive two 12-unit packs then set future definition to 10: old receipt remains 24; new one uses 20. Reject fractional serials/incompatible dimensions/excess precision without changing stock.'], ['UOM/pack settings, weight/quantity entry and receiving'], ['Production conversions, document snapshots and stock'], tasks='T04 T11 T13 T21')
feature('LF-CAT-04', 'Multiple barcodes, weighted formats and collision guards', 'stock commerce auth', [('policy','6. Composable product catalog'),('tech','8. P2pKit and typed transport integration')], 'STK-05 CAT-03 CAT-01 UX-05', 'Q-UX-05 Q-UX-09',
 ['Preserve leading zeros and configured namespace/checksum/product/weight or price fields; reject ambiguous/colliding/malformed codes. Embedded price cannot bypass current company context. Unknown code supports authorized lookup/create-request, never untracked stock.'],
 ['Scan leading-zero, variant, pack, weight and price codes; change company price and verify approved interpretation/reweigh path. Rapid scanner suffixes cannot double-enter or bypass manual-entry rules.'], ['Barcode rule editor, scan field and unknown-code resolution'], ['Production scanner parser/catalog lookup/price authority'], central=['Company-wide arbitrary barcode publication or allocation of branch namespaces.'], tasks='T11 T17 T30')
feature('LF-CAT-05', 'Lot/expiry/quarantine and FEFO', 'stock commerce', [('policy','6. Composable product catalog'),('ops','8. Retail, stock availability, returns and exchanges')], 'CAT-05 STK-04 STK-09 PUR-06', 'Q-UX-09 Q-RES-01',
 ['Lot provenance, expiry, recalls/blocks and quarantine are enforced; only released unexpired unreserved units are sellable. FEFO physical selection is independent of moving-average valuation; inspection release is exactly once.'],
 ['Mix valid/expired/quarantined/reserved lots; request more than sellable quantity and race release/retry. Inspect chosen allocations, exact released amount and original provenance.'], ['Lot/expiry, inspection and availability views'], ['Production lot allocation/quality/custody ledgers'], tasks='T11 T13 T21')
feature('LF-CAT-06', 'Serial identity through purchase, sale and return', 'stock commerce', [('policy','6. Composable product catalog')], 'CAT-04 CAT-08 PUR-06', 'Q-RES-01 Q-SEC-07',
 ['Whole serialized units with unique registered identity and immutable receipt/sale/return provenance. Return must match the original sold serial and unused entitlement; local checks do not promise arbitrary global offline uniqueness.'],
 ['Receive duplicate serial and fractional quantity, sell wrong/held serial, return another serial and race duplicate return; reject without physical or financial mutation.'], ['Serial capture and receipt/return verification'], ['Production serial registry/stock/entitlement'], central=['Cross-branch global serial conflict handling/registration where applicable.'], tasks='T11 T13 T20 T21')
feature('LF-CAT-07', 'Ingredients, recipes, choices and graph validation', 'stock commerce', [('policy','6. Composable product catalog'),('ops','6. Restaurant/cafe workflow and kitchen inventory')], 'KIT-01 KIT-09 CAT-08 STK-03', 'Q-UX-07 Q-SEC-07',
 ['Purchase-only ingredients, exact dimensional recipes/yields, versioned modifiers/exclusions/required choices/substitutions and station routes. Cyclic kits/recipes, incompatible units and missing required components reject before activation.'],
 ['Configure a versioned burger with ingredient substitutions/modifiers and invalid graph variants; verify full atomic availability and historical cancellation uses original allocation, not current recipe.'], ['Recipe/modifier/ingredient editors and required choices'], ['Production catalog/recipe validation and kitchen allocation'], central=['Company recipe/catalog publication; local activated behavior remains required now.'], tasks='T11 T18 T28B')
feature('LF-CAT-08', 'Finished production and assembled stock', 'stock commerce', [('policy','6. Composable product catalog'),('tasks','T18 — recipes, kitchen and finished production')], 'CAT-06 CAT-07 KIT-04 KIT-12', 'Q-UX-07 Q-RES-01',
 ['Ingredients issue on production send; actual finished yield posts/release once, with work-in-progress/waste. Estimated yield is unavailable for sale. Assembled kit becomes a stocked output whose sale does not consume components again.'],
 ['Produce 10 actual units, retry completion and sell 3: output 7 with one ingredient issue. Partial yield/start cancellation and blocked output cannot create sellable units.'], ['Production request, KDS/yield/waste and assembly'], ['Production issue/output/cost ledger and retail finalization'], tasks='T18 T13')
feature('LF-CAT-09', 'Virtual/configurable mixed-fulfillment kits', 'stock commerce', [('policy','6. Composable product catalog')], 'CAT-07 STK-03 KIT-12 PRC-04', 'Q-RES-01',
 ['No fictional virtual parent stock; check components and allocate parent charge exactly. Kitchen, retail and service children retain their own reservation/issue/completion timing; parent payment never reissues them.'],
 ['Sell a combo containing recipe, retail bottle and service; independently reconcile each effect and return allocation. Missing any required component rejects selected batch atomically.'], ['Combo choices, cart/receipt and task views'], ['Production kit expansion, pricing, reservations and fulfillment'], tasks='T11 T12 T13 T18')
feature('LF-CAT-10', 'Non-stock services without stock bypass', 'stock commerce', [('policy','6. Composable product catalog'),('ops','11. First-release feature baseline')], 'CAT-09 STK-01 CAT-07', 'Q-UX-04',
 ['Explicit fixed/quantity/duration service charges, completion and refunds without fictional stock. Sold-out tracked physical SKU cannot be casually retyped non-stock; controlled version/migration/new SKU preserves history. No implied booking/subscription/rental/gift-card system.'],
 ['Sell an alteration/wrapping service and reconcile no stock movement; attempt changing exhausted physical item tracking and verify denial with original receipts/history intact.'], ['Service product, completion and catalog tracking controls'], ['Production catalog capability guards and service fulfillment'], tasks='T11 T19')
feature('LF-CAT-11', 'Receipt-linked containers and refundable deposits', 'commerce stock', [('policy','6. Composable product catalog'),('ops','11. First-release feature baseline')], 'CAT-10 RET-03', 'Q-RES-01 Q-DB-03',
 ['When enabled, separate container custody, deposit liability/tax mapping and receipt-bound remaining entitlement. Return once with actual refund; no spendable customer balance. Disabled policy cannot be bypassed by generic tender.'],
 ['Record deposit/container, return then retry concurrently from another client; inspect one entitlement consumption, one actual refund and correct container condition.'], ['Deposit receipt and container return'], ['Production deposit/entitlement/cash/custody services'], when='Configurable first-release capability: qualify enabled and disabled policies', tasks='T20 T31')

feature('LF-PRICE-01', 'Company price priority and branch overrides', 'commerce auth resilience', [('ops','3. Company prices, branch changes and open orders'),('policy','3. Price selection and company priority')], 'TAX-01 TAX-02 PRC-06', 'Q-SEC-06 Q-RES-01',
 ['Branch override references exact company product/variant/context revision; newer relevant company release supersedes older override, not unrelated SKU. Authorized subsequent override can bind new revision. Supplier cost cannot auto-publish selling price.'],
 ['Verify 100/r5 -> 120/r5 -> 150/r6 locally including stale arrival, unrelated SKU and denied branch edits; preserve audit and original sold prices.'], ['Price editor/preview and effective-version display'], ['Production local policy activation and price selection'], central=['Actual company release publication and synchronization.'], tasks='T12 T24 T28B')
feature('LF-PRICE-02', 'Deterministic contexts, overlap preview and open-order policy', 'commerce auth', [('policy','3. Price selection and company priority'),('arch','15. Administrator-selected open-order pricing policy')], 'PRC-01 TAX-03', 'Q-RES-01 Q-UX-04',
 ['Channel/quantity/date/time/product/variant priority and stable rule-ID tie-break determine price; incompatible overlap flagged. Default same channel price unless explicit. Preserve protected/quoted/part-paid/locked snapshots; optionally reprice eligible open/parked lines and increment version visibly.'],
 ['Preview overlapping rules then evaluate on different clients/retries. Race collection with activation; stale total cannot silently finalize and new lines follow current effective context.'], ['Context/overlap preview, open-order policy and cashier totals'], ['Production price engine/version locks'], central=['Global authoring/publication of contexts and policy.'], tasks='T12 T24 T28B')
feature('LF-PRICE-03', 'Promotions, quantity tiers, bundles and codes', 'commerce stock auth', [('policy','4. Promotions and manual discounts')], 'PRC-01..PRC-05', 'Q-UX-08 Q-UX-09 Q-RES-01',
 ['Fixed/percentage, quantity-tier, fixed-bundle and buy-X-get-Y campaigns with product/category/channel/date/code conditions, caps and exclusions. Default exclusive group chooses best eligible reduction with declared priority/ID ties, not an arbitrary global optimizer. Per-basket/branch limits enforced; unsupported global uniqueness rejected unless truly allocated.'],
 ['Competing equal/unequal campaigns, unavailable free unit and collection-lock basket changes; calculate exact eligible discounted units and demonstrate same result across order/retry/platform.'], ['Promotion editor, calculation preview, scan/cart/receipt'], ['Production promotion and stock/collection validation'], central=['Actual global publication or explicitly supported cross-branch entitlement coordination, not required as an invented offline promise.'], tasks='T12 T28B')
feature('LF-PRICE-04', 'Manual discount grants and deterministic refundable allocation', 'commerce auth', [('policy','4. Promotions and manual discounts'),('ops','10. Tax-inclusive/exclusive prices, discounts and charges')], 'CFG-01 CFG-02 TAX-05 PRC-02 PRC-03', 'Q-SEC-05 Q-UX-08',
 ['Permissioned fixed/percentage line/order reduction honors both ceilings, caps and stacking. Advertised fixed payable reduction is exact, nonnegative, allocated once to concrete quantities with stable minor-unit remainders. Retained item is not repriced on partial return.'],
 ['Equal-value two-item price100 allocates50 each; return one for50. Exercise mixed-tax order discount and remainder ties using independent arithmetic, stale approval and denied stacking.'], ['Discount/approval controls, allocation receipt/return'], ['Production discount allocation/approval/entitlement'], tasks='T12 T20')
feature('LF-PRICE-05', 'Inclusive/exclusive tax and explicit charges', 'commerce', [('ops','10. Tax-inclusive/exclusive prices, discounts and charges')], 'TAX-04..TAX-06 RET-09', 'Q-UX-02',
 ['Product/price tax-included checkbox separate from tax category/rate; mixed modes preserve net/tax/gross. Service base defaults to eligible item net after discount excluding tax/delivery/tips/self; delivery zones/amounts and optional packaging are explicit. No hidden takeaway delivery fee or double inclusive tax.'],
 ['Illustrative114 inclusive plus100 exclusive at14% yields net200 tax28 payable228. Independently test charge bases/rounding and original performed-versus-unperformed charge refund rules.'], ['Tax/charge settings, price display, receipts/refunds'], ['Production tax/charge/snapshot arithmetic'], tasks='T12 T20 T31')
feature('LF-PRICE-06', 'Optional tips with separate custody/accounting', 'commerce auth', [('ops','9. Payments, delivery collection and monetary corrections')], 'TAX-09 PAY-03', 'Q-DB-03',
 ['When configured, voluntarily recorded tips have explicit separate custody/accounting and cannot be silently treated as item revenue or automatic employee entitlement.'],
 ['Record split cash/external collection with tip; independently reconcile payable/tender/cash/tip category and reject unauthorized or disabled tip path without effect.'], ['Tender and tip controls, tender/custody reports'], ['Production payment/cash/report mappings'], when='Configurable baseline: test enabled and disabled tip policy', tasks='T12 T16 T27 T31')

# Each included file is this designer's own declarative requirements artifact.
for design_part in ['business-features.py', 'runtime-features.py', 'resilience-fixtures.py',
                    'resilience-cases-core.py', 'resilience-cases-recovery.py',
                    'resilience-cases-native.py', 'finish-design.py']:
    exec(compile((OUT / design_part).read_text(), str(OUT / design_part), 'exec'))
