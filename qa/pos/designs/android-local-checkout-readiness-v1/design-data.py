"""Create/validate this requirements-only design packet. Never runs application tests.

Explicit reads: permitted original requirements and this designer's own output only.
Explicit writes: this designer's own directory only. No Git/network/build/app calls.
"""
import csv
import hashlib
import json
import re
import uuid
from collections import Counter
from fractions import Fraction
from pathlib import Path

ROOT = Path('/root/projects/ukkera/kmp-apps-pos')
BASE = ROOT / 'qa/pos/designs/android-local-checkout-readiness-v1'
ORIG = ROOT / 'qa/pos/requirements/original'
assert BASE.resolve() == Path('/root/projects/ukkera/kmp-apps-pos/qa/pos/designs/android-local-checkout-readiness-v1')

READ_PATHS = [
    'qa/pos/AGENTS.md',
    'qa/pos/requirements/OWNER-DIRECTIVE.md',
    'qa/pos/requirements/original-manifest.json',
    'qa/pos/contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md',
    'qa/pos/contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md',
    'qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md',
    'qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md',
    'qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md',
    'qa/pos/requirements/original/POS_TEST_TRACEABILITY.csv',
    'qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md',
    'qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md',
    'qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md',
    'qa/pos/requirements/original/POS_OPEN_DECISIONS_REVIEW.md',
]

def write_json(name, value):
    target = BASE / name
    assert target.parent == BASE
    target.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

def write_csv(name, fields, rows):
    target = BASE / name
    assert target.parent == BASE
    with target.open('w', newline='') as out:
        writer = csv.DictWriter(out, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)

with (ORIG / 'POS_TEST_TRACEABILITY.csv').open(newline='') as inp:
    original_reader = csv.DictReader(inp)
    original_fields = list(original_reader.fieldnames)
    original_rows = list(original_reader)
original_ids = {row['scenario_id'] for row in original_rows}
assert len(original_rows) == len(original_ids) == 141
assert all(row['execution_status'] == 'NOT RUN' for row in original_rows)

CASE_SOURCES = {
    'ALCR-001': ['UX-01', 'UX-04'],
    'ALCR-002': ['UX-01', 'UX-04', 'OWN-01', 'TAX-07'],
    'ALCR-003': ['UX-01', 'UX-02', 'CAT-01', 'STK-05'],
    'ALCR-004': ['UX-02', 'UX-03', 'UX-04', 'RET-01', 'CASH-01', 'CASH-06'],
    'ALCR-005': ['CFG-03', 'CFG-08', 'UX-01'],
    'ALCR-006': ['CFG-08', 'CFG-03'],
    'ALCR-007': ['CFG-03', 'CFG-08'],
    'ALCR-008': ['CFG-02', 'CFG-03', 'UX-07'],
    'ALCR-009': ['OWN-01', 'OWN-02', 'REL-01', 'CASH-06'],
    'ALCR-010': ['OWN-02', 'OWN-03', 'CASH-06', 'UX-06'],
    'ALCR-011': ['CFG-05', 'CFG-06', 'OWN-02', 'UX-06'],
    'ALCR-012': ['OWN-03', 'OWN-07', 'OWN-10', 'CFG-03', 'CFG-06', 'TAX-07'],
    'ALCR-013': ['OWN-02', 'OWN-03', 'CFG-05', 'CFG-06', 'TAX-07'],
    'ALCR-014': ['OWN-03', 'CFG-06', 'TAX-07', 'UX-08'],
    'ALCR-015': ['REL-03', 'REL-06', 'UX-08', 'OWN-03', 'CFG-05'],
    'ALCR-016': ['TAX-01', 'TAX-02', 'TAX-03', 'PRC-01', 'PRC-06'],
    'ALCR-017': ['STK-01', 'STK-05', 'CAT-03', 'TAX-04', 'CFG-03'],
    'ALCR-018': ['CASH-01', 'CASH-02', 'CASH-06', 'UX-02'],
    'ALCR-019': ['STK-01', 'STK-03', 'STK-04', 'STK-08', 'PRC-04', 'CAT-09'],
    'ALCR-020': ['STK-02', 'REL-04', 'CASH-09'],
    'ALCR-021': ['TAX-04', 'TAX-09', 'CASH-03', 'PAY-02', 'PAY-03', 'STK-01', 'UX-02', 'UX-05', 'UX-08'],
    'ALCR-022': ['PAY-02', 'PAY-11', 'STK-08', 'CASH-08', 'UX-06'],
    'ALCR-023': ['REL-04', 'REL-10', 'OWN-11', 'UX-06'],
    'ALCR-024': ['UX-06', 'UX-07', 'OWN-02', 'REL-03', 'REL-04'],
    'ALCR-025': ['REL-10', 'UX-06', 'CASH-08'],
    'ALCR-026': ['REL-01', 'REL-02', 'REL-03', 'REL-04', 'UX-04', 'UX-06'],
    'ALCR-027': ['REL-07', 'REL-04', 'REL-06', 'CASH-06', 'UX-04', 'UX-07'],
    'ALCR-028': ['CASH-04', 'CASH-06', 'CASH-08', 'CASH-09', 'CASH-10', 'TAX-09'],
    'ALCR-029': ['REL-09', 'REL-06', 'REL-04', 'UX-04'],
    'ALCR-030': ['UX-05', 'UX-06', 'UX-08', 'STK-05'],
    'ALCR-031': ['UX-05', 'UX-08', 'REL-04'],
    'ALCR-032': ['REL-07', 'REL-08', 'REL-10', 'UX-04', 'UX-05', 'UX-08'],
}
assert {sid for values in CASE_SOURCES.values() for sid in values} <= original_ids

RESIDUAL = {
    'CASH-01': 'Other required master/client platforms and full variants remain; Android one-opening/custody/1000 fixture is only designed, not run.',
    'CASH-02': 'Other platform/session/closing-custody variants remain; competing Android custody has no execution evidence.',
    'CASH-03': 'Full original 1000+5000-400-200+100-150-3000=2350 fixture and separately 4000 electronic tender remain; packet cash342/change58 alone does not exercise refunds/pay-ins/pay-outs/safe drops/split external tender.',
    'CASH-04': 'Original overage2360 versus2350=+10 and review remain; packet also specifies opposite shortage1340 versus1342=-2, not a passed original overage.',
    'CASH-06': 'Cash/login independence across all devices/platforms and admitted-device moves remains unexecuted.',
    'CASH-08': 'Controlled unknown collection/closing exceptions and next-shift recovery on all supported platforms remain; no unknown liability may be silently dropped.',
    'CASH-09': 'Full supported-platform close/payment schedules and custody proof remain; Android ONE race is designed only.',
    'CASH-10': 'Original submitted-count later-review evidence, next-shift opening/custody and all platforms remain unexecuted.',
    'OWN-01': 'Independent enabled branch accounts/credentials, actions and every supported device/realm remain unexecuted; no inherited directory permission.',
    'OWN-02': 'Full platform private UI/cache/token/subscription and protected unresolved recovery evidence remains; Android cut cases are designed only.',
    'OWN-03': 'All list/direct/edit/subscription/cache/export and related-ID routes across actual platforms remain; no generic read path or hidden-menu substitute.',
    'OWN-07': 'Assigned kitchen/courier task data and allowed task transitions are noncandidate; packet specifies security boundaries conditionally, not kitchen/delivery capability.',
    'OWN-10': 'Live historical other-cashier receipt lookup and actual linked same-branch return remain noncandidate; quantity/receipt projection denial and training sample do not qualify them.',
    'OWN-11': 'Actual accidentally duplicated requests require explicit link/cancel/remedy preserving real preparation/payment; packet only distinguishes separate real business identities from transport duplicates.',
    'STK-01': 'All recipe/retail/kit/unit variants and supported platform paths remain; zero/short-stock Android cases are unexecuted.',
    'STK-02': 'Required platform last-unit races/reservations/commit faults remain; no recorded winner exists in this packet.',
    'STK-03': 'Full recipe/kit component atomic issue remains noncandidate; A+Z retail basket only specifies the analogous no-partial-reservation assertion.',
    'STK-04': 'Qualified lots/expiry/blocked/quarantine and availability projections remain noncandidate if unsupported; simple SKU stock does not pass those capabilities.',
    'STK-05': 'Actual configured weighted/pack/decimal conversion, scales and malformed codes remain; packet whole-EA/leading-zero/barcode input subset only.',
    'STK-08': 'All supported-tender unknown/part-paid reservations and restore/expiry schedules remain; packet specifies cash uncertainty subset only.',
    'PAY-02': 'All supported cash/external/split/partial coverage variants remain; packet cash NOT_PERFORMED/partial/UNKNOWN is unexecuted.',
    'PAY-03': 'Original cash+external split with cash change remains noncandidate; packet tests cash-only change58 and exact net342, not electronic split.',
    'PAY-11': 'All exposed tender/configuration paths and platforms must enforce exclusions; packet disabled balance/credit/loyalty attempts are unexecuted.',
    'RET-01': 'Live same-branch partial return, original entitlement/inspection/refund and all platforms remain noncandidate; training return only is not live qualification.',
    'TAX-01': 'Authenticated company publication and actual local rev5/rev6 activation across platforms remain; trust-origin fixture not supplied.',
    'TAX-02': 'Authenticated releases, unrelated valid branch overrides and all platform activation/replay remain unexecuted.',
    'TAX-03': 'Both configured preserve/reprice policies, all protected orders/paid/partial/locked/quoted states and explicit financial adjustment remain unexecuted.',
    'TAX-04': 'PAIR exact228 fixture plus M-CART342 is independently designed; all actual arithmetic/serialization/platform paths remain unverified;14% is illustrative.',
    'TAX-07': 'Full independent catalogs/profiles/branch accounts/caches/references and synchronization under company separation remain; local negative scope subset only.',
    'TAX-09': 'Full refund/safe drop/unpaid incident/external tender/variance/category reports reconcile separately; packet342 sales versus1342 drawer plus partial cash only.',
    'REL-01': 'Live same-branch returns and all supported platforms remain; healthy Android checkout/refresh/no-standby subset only.',
    'REL-02': 'Actual long-backlog central and optional local standby catch-up while business continues, deduplication and acknowledgement remain; durable backlog retention alone is not catch-up.',
    'REL-03': 'All platform/client partitions/reconnects/private pending facts remain; actual encrypted Android LAN path must be run, no cache finalization.',
    'REL-04': 'All branch command families, platform drivers, crash cuts/results/actors/outboxes remain; this packet focuses cash checkout.',
    'REL-06': 'Complete old-master controlled return/retirement/read-only reconciliation/old outbox handling remain; Android persisted-role and backup-target subset only.',
    'REL-07': 'Physical Android phone/tablet plus required physical iPhone/iPad active-app lifecycle remain; Android service/notification/OEM behavior cannot be inferred from build.',
    'REL-08': 'Full supported upgrades with pending kitchen/return/purchasing work, compatibility and all drivers/platforms remain; packet pending cash subset only.',
    'REL-09': 'Full checkpoint kitchen/returns/purchasing/locks/custody/entitlements, authorized standby/central recovery, missing-tail disclosure and all platforms remain; candidate backup subset is conditional/unexecuted.',
    'REL-10': 'Every money/stock family and real power/disk failure on actual supported hardware remains; Android cash command-cut design does not prove device durability.',
    'CFG-02': 'Original manager approval bound to cashier document/lines/amount/version remains; shortcut review/install staleness is analogous subset, not that complete business approval.',
    'CFG-03': 'All delegated branch limits/denies/ceilings/report scope, grant routes and audit on supported platforms remain; shortcut/local read boundaries only designed.',
    'CFG-05': 'Actual authenticated central revocation/pending delivery/reconnect and activation/subscription/cache/export invalidation remain; local active-session withdrawal subset only.',
    'CFG-06': 'All protected field projections/endpoints/exports/related IDs/report families and platforms remain; quantity-only candidate tests designed only.',
    'CFG-08': 'Every optional action limit, setup resolution and unrelated routine operation across platforms remains; shortcut zero/finite/no-ceiling cases designed only.',
    'PRC-01': 'Overlapping variant/category/channel/quantity/date rules, preview/precedence/retry and protected snapshots remain noncandidate; simple company priority is only part of pricing.',
    'PRC-04': 'Promotion-specific component awards/stock revalidation and basket changes at lock remain noncandidate; ordinary stock/locked price boundaries only.',
    'PRC-06': 'Actual supplier cost revision versus active campaign and authorized price release remain noncandidate; no cost-change/campaign case is supplied here.',
    'CAT-01': 'Selected valid size/color combinations, inheritance/per-SKU stock/barcodes and variant import remain noncandidate; simple SKU import retry alone is insufficient.',
    'CAT-03': 'Actual weigh/weighted barcode parsing, compatible exact units and price-encoded code policies remain noncandidate; whole-EA malformed quantities do not qualify measurement.',
    'CAT-09': 'Controlled stock-tracking conversion/version/migration/new-SKU history workflow remains noncandidate; attempted zero-stock bypass is rejected in the candidate design.',
    'UX-01': 'Genuine authority provenance, all activity setup/import states/opening supplier obligations and all platforms remain; trust gate is blocked until qualified.',
    'UX-02': 'Opening quantity/valuation/float across locations/lots/serials/migrated supplier obligations and all platforms remain; simple380 stock/1000 float subset only.',
    'UX-03': 'Actual training/live database/identity/transport/fiscal/sync boundaries and full platforms remain; training production sample designed, not run.',
    'UX-04': 'Genuine initial trust/local credential/recovery qualification and actual physical mobile master behavior remain; no supplied trust-origin package/credentials/service.',
    'UX-05': 'Desktop keyboard and every physical scanner/scale/variant/modifier workflow, localization/accessibility and required platforms remain; Android simple scanner subset only.',
    'UX-06': 'All external-payment/kitchen/refund uncertainty and physical observation boundaries remain; packet cash/reads/private recovery subset only.',
    'UX-07': 'Actual in-flow manager financial approval/current cashier collection and master logout independence across platforms remain; company-install approval is separate, not manager approval.',
    'UX-08': 'Actual company consolidated report with offline branch, freshness, fiscal/print status and all physical printers/platforms remain; local print/read truthfulness subset only.',
}

CENTRAL = {
    'TAX-01': 'Company publication/distribution authority and central acknowledgement; local activation still required.',
    'TAX-02': 'Company price release/distribution and acknowledged application state; unrelated local override remains local.',
    'TAX-03': 'Publication/distribution of policy/catalog revisions; master open-order application remains local.',
    'TAX-07': 'Cross-company central administration/ingestion/sync/cache filtering; local company separation still required.',
    'REL-02': 'Real durable central ingestion/catch-up/ACK; optional standby catch-up is a retained local duty.',
    'REL-09': 'Obtaining/validating central recovery coverage when that source is chosen; local supported-copy restore remains local.',
    'CFG-05': 'Company central revocation/pending delivery and acknowledged branch activation status; current local withdrawal remains local.',
    'PRC-05': 'Global redemption coordination or authenticated preallocated entitlements; local reject-unsupported configuration still required.',
    'PRC-06': 'Company selling-price/campaign publication; local supplier cost never edits sell price automatically.',
    'PUR-09': 'Detect/reconcile independently entered cross-branch invoice conflict and route settlement authority on sync; local duplicate guard remains.',
    'PUR-10': 'Company shared-PO allocation publication/coordination; branch own-allocation enforcement remains local.',
    'UX-01': 'Central enrollment/catalog publication if chosen; authentic initial setup and resumable local wizard remain mandatory.',
    'UX-04': 'Initial central enrollment if chosen and eventual central sync/recovery evidence; ordinary provisioned local operation is WAN-free.',
    'UX-08': 'Company consolidated server report with offline branch/freshness; local receipt and reprint truthfulness remain local.',
}

reverse_cases = {sid: [] for sid in original_ids}
for cid, values in CASE_SOURCES.items():
    for sid in values:
        reverse_cases[sid].append(cid)

mapping_rows = []
for original in original_rows:
    sid = original['scenario_id']
    row = dict(original)  # Preserve every original field verbatim, including NOT RUN.
    row.update({
        'candidate_case_ids': ';'.join(reverse_cases[sid]),
        'candidate_extent': 'ANDROID_LOCAL_PARTIAL_DESIGN' if reverse_cases[sid] else 'NONCANDIDATE_LOCAL',
        'scope_class': 'MIXED_LOCAL_CENTRAL' if sid in CENTRAL else ('LOCAL_EXTERNAL_FISCAL' if sid == 'TAX-08' else 'LOCAL'),
        'remaining_local_obligations': RESIDUAL.get(sid, 'Entire original local trigger and required observable result remain NONCANDIDATE and NOT RUN; retain all original layers/platforms/fault variants. See verbatim original columns.'),
        'central_only_obligations': CENTRAL.get(sid, 'None classified central-only for this original row. External/hardware and other-platform facts remain separately unverified.'),
        'packet_state': 'DESIGNED_NOT_EXECUTED',
        'designer_identity': '/root/android_checkout_test_design',
        'integration_owner': '/root',
        'implementer_identity': 'LEAD_MUST_ASSIGN_SEPARATELY',
        'executor_identity': 'LEAD_MUST_ASSIGN_SEPARATELY',
    })
    mapping_rows.append(row)
added_fields = [key for key in mapping_rows[0] if key not in original_fields]
write_csv('applicability.csv', original_fields + added_fields, mapping_rows)
assert len(mapping_rows) == 141
for old, new in zip(original_rows, mapping_rows):
    assert all(new[field] == old[field] for field in original_fields)

GATE_CASES = {
    'Q-DB-01': [32], 'Q-DB-02': [29,32], 'Q-DB-03': [3,16,17,18,19,20,21,22,23,25,28],
    'Q-DB-04': [21,25,27,32], 'Q-DB-05': [1,2,18,20,27,32], 'Q-DB-06': [3,13,25,32],
    'Q-DB-07': [12,14,15,31], 'Q-DB-08': [29,32], 'Q-DB-09': [3,29], 'Q-DB-10': [29],
    'Q-BE-08': [2,4,9], 'Q-BE-09': [2,12,16],
    'Q-SEC-01': [1,2], 'Q-SEC-02': [26], 'Q-SEC-03': [1,9,26], 'Q-SEC-04': [2,9,10,12,18,24],
    'Q-SEC-05': [2,5,6,7,8,19], 'Q-SEC-06': [7,9,11,12,13,15,16], 'Q-SEC-07': [14,17,31],
    'Q-SEC-08': [12,13,32], 'Q-SEC-09': [1,2,4,11,14,15,23,29], 'Q-SEC-10': [32],
    'Q-RES-01': [11,16,18,19,20,28], 'Q-RES-02': [3,8,9,11,16,17,18,20,21,22,23,24,25,26,28],
    'Q-RES-03': [9,26], 'Q-RES-04': [15,26], 'Q-RES-06': [29], 'Q-RES-07': [15,27],
    'Q-RES-08': [29], 'Q-RES-09': [3,4,22,25,27,29], 'Q-RES-10': [27,29],
    'Q-RES-11': [26,31], 'Q-RES-13': [32],
    'Q-NAV-03': [8,24,30], 'Q-NAV-04': [24,30], 'Q-NAV-05': [24,30], 'Q-NAV-06': [10,13,27],
    'Q-NAV-07': [8,10,11,13,24,27], 'Q-DI-02': [10,27], 'Q-IMG-03': [30],
    'Q-UX-01': [30], 'Q-UX-02': [30], 'Q-UX-03': [30,32], 'Q-UX-04': [5,21,22,28,30],
    'Q-UX-05': [21,30], 'Q-UX-06': [1,2,3,4,5,6],
    'Q-PERF-01': [31], 'Q-PERF-02': [31], 'Q-PERF-03': [31], 'Q-PERF-05': [26],
    'Q-PERF-06': [31], 'Q-PERF-07': [27],
}

q_path = ORIG / 'POS_TEST_AND_QUALITY_PLAN.md'
q_text = q_path.read_text()
gate_rows = []
section = ''
for line_number, line in enumerate(q_text.splitlines(), 1):
    if line.startswith('## '):
        section = line[3:]
    match = re.match(r'^\|\s*(Q-[A-Z]+-\d{2})([^|]*)\|\s*(.*?)\s*\|\s*$', line)
    if not match:
        continue
    gid, label_suffix, requirement = match.groups()
    partial = gid in GATE_CASES
    if gid.startswith('Q-BE-'):
        classification = 'MIXED_LOCAL_CENTRAL_ON_HOLD' if partial else 'CENTRAL_ONLY_ON_HOLD'
        residual = 'Actual isolated Go/auth/MongoDB/new-definition/central production integration is on hold, not passed. Any named local UI/realm/training/activation duty is retained by linked cases; it does not qualify the central boundary.'
    elif gid in ('Q-RES-11','Q-RES-14','Q-PERF-04'):
        classification = 'MIXED_LOCAL_CENTRAL_ON_HOLD'
        residual = 'Real central sync/catch-up/reporting is on hold, not passed. Local reader/writer/printing/backlog/restore-tail truthfulness and optional standby obligations remain required; candidate local cases do not qualify central delivery or the full capacity criterion.'
    else:
        classification = 'ANDROID_LOCAL_PARTIAL_DESIGN' if partial else 'NONCANDIDATE_LOCAL_ENGINEERING'
        residual = 'Full original gate criterion remains NOT RUN, including other-platform and command-family variants; case links exercise only the named Android candidate subset. Original criterion is preserved verbatim.'
    gate_rows.append({
        'gate_id': gid, 'original_label_suffix': label_suffix.strip(),
        'source_path': str(q_path.relative_to(ROOT)), 'source_section': section,
        'source_line': str(line_number), 'required_evidence_verbatim': requirement,
        'candidate_case_ids': ';'.join(f'ALCR-{num:03}' for num in GATE_CASES.get(gid, [])),
        'classification': classification, 'remaining_obligations': residual,
        'execution_state': 'NOT RUN', 'designer_identity': '/root/android_checkout_test_design',
        'integration_owner': '/root', 'implementer_identity': 'LEAD_MUST_ASSIGN_SEPARATELY',
        'executor_identity': 'LEAD_MUST_ASSIGN_SEPARATELY',
    })
q_gate_count = len(gate_rows)
q_ids = {row['gate_id'] for row in gate_rows}
assert set(GATE_CASES) <= q_ids

# Quality §14 has named surfaces but no original Q IDs. These ALCR labels do not
# invent original IDs; source line and full criterion identify the original gate.
os_section = False
surface_links = {
    'Android': [27,30,32], 'Printer/KDS': [30], 'Cash drawer': [18,30],
    'Barcode scanner': [17,30], 'External payment terminal': [], 'Fiscal/accounting': [],
}
for line_number, line in enumerate(q_text.splitlines(), 1):
    if line.startswith('## 14.'):
        os_section = True
        continue
    if line.startswith('## 15.'):
        os_section = False
    if not os_section or not line.startswith('| '):
        continue
    cells = [cell.strip() for cell in line.strip().strip('|').split('|')]
    if len(cells) != 2 or cells[0] in ('Surface', '---'):
        continue
    surface, criterion = cells
    label = re.sub(r'[^A-Z0-9]+', '-', surface.upper()).strip('-')
    links = surface_links.get(surface, [])
    classification = 'ANDROID_PHYSICAL_PARTIAL_DESIGN' if links else 'NONCANDIDATE_PLATFORM_HARDWARE_OR_EXTERNAL'
    if surface in ('External payment terminal', 'Fiscal/accounting'):
        classification = 'EXTERNAL_CREDENTIALED_QUALIFICATION_BLOCKED'
    gate_rows.append({
        'gate_id': f'ALCR-OS-{label}', 'original_label_suffix': surface,
        'source_path': str(q_path.relative_to(ROOT)), 'source_section': '14. Required OS, packaging and physical peripheral matrix',
        'source_line': str(line_number), 'required_evidence_verbatim': criterion,
        'candidate_case_ids': ';'.join(f'ALCR-{num:03}' for num in links),
        'classification': classification,
        'remaining_obligations': 'Every actual original surface requirement remains unverified until executed on the named OS/device/adapter; Android/shared/unit/build evidence never passes another platform or physical/fiscal qualification.',
        'execution_state': 'BLOCKED' if surface in ('External payment terminal','Fiscal/accounting') else 'NOT RUN',
        'designer_identity': '/root/android_checkout_test_design', 'integration_owner': '/root',
        'implementer_identity': 'LEAD_MUST_ASSIGN_SEPARATELY', 'executor_identity': 'LEAD_MUST_ASSIGN_SEPARATELY',
    })
surface_count = len(gate_rows) - q_gate_count

t_path = ORIG / 'POS_OPEN_DECISIONS_REVIEW.md'
t_links = {'T01':[29], 'T02':[23,29], 'T03':[1,2,27,29], 'T04':[18,20,21,22,28],
           'T05':[26,29], 'T06':[29,32], 'T07':[29], 'T08':[27,30,32], 'T09':[16,17,21],
           'T10':[12,14], 'T11':[12,16,17], 'T12':[], 'T13':[2,3,4,24,30]}
t_count = 0
for line_number, line in enumerate(t_path.read_text().splitlines(), 1):
    match = re.match(r'^\|\s*(T\d{2})\s*\|\s*(.*?)\s*\|\s*$', line)
    if not match:
        continue
    tid, criterion = match.groups()
    links = t_links.get(tid, [])
    gate_rows.append({
        'gate_id': tid, 'original_label_suffix': '', 'source_path': str(t_path.relative_to(ROOT)),
        'source_section': '4. Engineering specifications and evidence still required',
        'source_line': str(line_number), 'required_evidence_verbatim': criterion,
        'candidate_case_ids': ';'.join(f'ALCR-{num:03}' for num in links),
        'classification': 'ANDROID_LOCAL_PARTIAL_DESIGN' if links else 'NONCANDIDATE_LOCAL_ENGINEERING',
        'remaining_obligations': 'Full original engineering requirement remains; named local candidate cases cannot waive kitchen, purchasing, return, sync, recovery or all-platform obligations.',
        'execution_state': 'NOT RUN', 'designer_identity': '/root/android_checkout_test_design',
        'integration_owner': '/root', 'implementer_identity': 'LEAD_MUST_ASSIGN_SEPARATELY',
        'executor_identity': 'LEAD_MUST_ASSIGN_SEPARATELY',
    })
    t_count += 1
gate_rows.append({
    'gate_id':'ALCR-TQ-01', 'original_label_suffix':'Unresolved first-install trust-origin applicability',
    'source_path':'qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md',
    'source_section':'7. Branch setup wizard and go-live; lead requirements-only clarification retained in inputs-and-isolation.md',
    'source_line':'123',
    'required_evidence_verbatim':'Qualify authentic initial company/head/branch/device authority and approve whether NEW native-local trust origin is equivalent to original central onboarding/authenticated offline first-install option. No supplied company credentials/service/package exists.',
    'candidate_case_ids':'ALCR-001;ALCR-002', 'classification':'LOCAL_TRUST_APPLICABILITY_BLOCKED',
    'remaining_obligations':'Owner/deployment authority must qualify the trust origin. Mere asserted identity or synthetic preprovisioning cannot pass genuine registration; later provisioned workflows may progress with explicitly narrower evidence.',
    'execution_state':'BLOCKED', 'designer_identity':'/root/android_checkout_test_design', 'integration_owner':'/root',
    'implementer_identity':'LEAD_MUST_ASSIGN_SEPARATELY', 'executor_identity':'LEAD_MUST_ASSIGN_SEPARATELY',
})
assert len({row['gate_id'] for row in gate_rows}) == len(gate_rows)
write_csv('gates.csv', list(gate_rows[0]), gate_rows)

case_text = (BASE / 'cases.md').read_text()
matches = list(re.finditer(r'^## (ALCR-\d{3}) — (.+)$', case_text, re.M))
assert len(matches) == 32
cases = []
for index, match in enumerate(matches):
    cid, title = match.groups()
    body = case_text[match.end(): matches[index + 1].start() if index + 1 < len(matches) else len(case_text)].strip()
    assert cid == f'ALCR-{index+1:03}'
    assert body.startswith('Sources:') and 'Layers/platform/profiles:' in body and 'Expected' in body, cid
    paragraphs = body.split('\n\n')
    cases.append({
        'case_id':cid, 'title':title, 'version':'1',
        'state':'BLOCKED_UNTIL_QUALIFIED' if cid=='ALCR-001' else 'NOT_RUN',
        'source_reference_text':paragraphs[0],
        'original_scenario_ids':CASE_SOURCES[cid],
        'engineering_gate_ids':[row['gate_id'] for row in gate_rows if cid in row['candidate_case_ids'].split(';')],
        'layer_platform_fault_requirements':next(p for p in paragraphs if p.startswith('Layers/platform/profiles:')),
        'fixture_inputs_actions_text':'\n\n'.join(p for p in paragraphs if p.startswith(('Actions:','Fixture/actions:','Required separate PAIR'))),
        'expected_assertions_text':'\n\n'.join(p for p in paragraphs if p.startswith(('Expected','Required separate PAIR'))),
        'shared_fault_variants':sorted(set(re.findall(r'V-(?:AUTH|ID|PRE|POST|PHYSICAL|RESTART|RACE)',body))),
        'full_authoritative_case_text':body,
        'designer_identity':'/root/android_checkout_test_design', 'integration_owner':'/root',
        'implementer_identity':'LEAD_MUST_ASSIGN_SEPARATELY', 'executor_identity':'LEAD_MUST_ASSIGN_SEPARATELY',
    })
write_json('cases.json', {'packet_version':'1', 'state':'DESIGNED_NOT_EXECUTED', 'lead_freeze':None, 'cases':cases})
assert all(case['fixture_inputs_actions_text'] and case['expected_assertions_text'] for case in cases)

id_path = BASE / 'fixture-identities.json'
aliases = ['O1','C1','BA','BB','C2','BC','O2','C3','H1','A1','B1','A2','R1','K1','MGR1',
           'M1','M2','C11','C12','U1','W1','X1','I1','D1','D2','W-A','QA-A','QA-B','QA-Z','P','Q','CP']
aliases += [f'{cid}/original-command' for cid in CASE_SOURCES]
aliases += ['OP-OPEN-D1','M-CART/order','M-CART/begin','M-CART/payment','M-CART/finalize',
            'ONE/order','ONE/begin','ONE/payment','ONE/finalize','PAIR/order','PAIR/begin','PAIR/payment','PAIR/finalize',
            'UNKNOWN/original-observation','UNKNOWN/resolution','TRAIN/sale','TRAIN/return','TRAIN/refund','TRAIN/close',
            'LAST/A-order','LAST/B-order','LAST/A-begin','LAST/B-begin','CP/restore','CP/approve']
if id_path.exists():
    identities = json.loads(id_path.read_text())['aliases']
    assert set(identities) == set(aliases)
else:
    identities = {alias:str(uuid.uuid4()) for alias in aliases}
assert len(set(identities.values())) == len(identities)
assert all(str(uuid.UUID(value)) == value for value in identities.values())
write_json('fixture-identities.json', {'state':'SYNTHETIC_DESIGN_INPUT_NOT_PROVISIONED',
    'note':'Fixed test aliases only; actual production allocation/credentials/enrollment must use qualified production flows. No account or trust fixture has been installed by this designer.',
    'aliases':identities})

# Independent exact minor-unit arithmetic. This checks document fixtures only.
incl_net = Fraction(11400 * 100, 114)
assert incl_net == 10000
incl_tax = 11400 - int(incl_net)
excl_gross = Fraction(10000 * 114,100)
assert excl_gross == 11400 and incl_tax == 1400
assert 10*2000 + 6*3000 == 38000
assert 2*10000 + 10000 == 30000
assert 2*1400 + 1400 == 4200
assert 30000 + 4200 == 34200
assert 100000 + 40000 - 5800 == 134200
assert 8*2000 + 5*3000 == 31000
assert 38000 - 31000 == 7000
assert 100000 + 25000 - 2200 == 122800
assert 9*2000 + 5*3000 == 33000
assert 20000 + 2800 == 22800
assert 100000 + 12000 - 600 == 111400
assert 9*2000 + 6*3000 == 36000
assert 111400 + 100000 == 211400
assert 2*100000 + 2*11400 == 222800
assert 100000 + 10000 == 110000 and 34200 - 10000 == 24200
assert 134200 + 11400 == 145600 and 7*2000 + 5*3000 == 29000
assert 134000 - 134200 == -200 and 134000 - 50000 == 84000
assert 500*11400 == 5700000 and 100000 + 5700000 == 5800000
assert 500*2000 == 1000000
assert 100000+500000-40000-20000+10000-15000-300000 == 235000
assert 236000-235000 == 1000 and 236000-50000 == 186000
write_json('numeric-oracle.json', {
    'state':'DESIGN_ARITHMETIC_CHECKED_ONLY_NO_APPLICATION_EXECUTION', 'currency':'EGP','money_scale':2,
    'opening':{'stock_A':'10','stock_B':'6','value_minor':'38000','float_minor':'100000'},
    'M-CART':{'net_minor':'30000','tax_minor':'4200','payable_minor':'34200','received_minor':'40000','change_minor':'5800','drawer_minor':'134200','stock_A':'8','stock_B':'5','value_minor':'31000','cost_minor':'7000'},
    'PAIR':{'net_minor':'20000','tax_minor':'2800','payable_minor':'22800','drawer_minor':'122800','stock_A':'9','stock_B':'5','value_minor':'33000','cost_minor':'5000'},
    'ONE':{'net_minor':'10000','tax_minor':'1400','payable_minor':'11400','drawer_minor':'111400','stock_A':'9','stock_B':'6','value_minor':'36000','cost_minor':'2000'},
    'PARTIAL':{'collected_minor':'10000','remaining_minor':'24200','drawer_minor':'110000','reserved_A':'2','reserved_B':'1'},
    'LAST':{'drawer_sum_minor':'211400','sale_minor':'11400','stock_A':'0','value_minor':'0','cost_minor':'2000'},
    'INDEPENDENT':{'drawer_sum_minor':'222800','sale_minor':'22800','net_minor':'20000','tax_minor':'2800','stock_A':'0','value_minor':'0','cost_minor':'4000'},
    'CUMULATIVE_TWO_SALES':{'sale_minor':'45600','net_minor':'40000','tax_minor':'5600','drawer_minor':'145600','stock_A':'7','stock_B':'5','value_minor':'29000','cost_minor':'9000'},
    'CLOSE':{'expected_minor':'134200','actual_minor':'134000','variance_minor':'-200','retain_minor':'50000','safe_actual_minor':'84000'},
    'SOAK':{'sale_count':500,'sale_minor':'5700000','net_minor':'5000000','tax_minor':'700000','drawer_minor':'5800000','stock_A':'500','value_minor':'1000000','cost_minor':'1000000'},
    'ORIGINAL_CASH_REFERENCE':{'expected_minor':'235000','actual_minor':'236000','variance_minor':'1000','retain_minor':'50000','safe_actual_minor':'186000'},
})

acceptance_text = (ORIG / 'POS_ACCEPTANCE_SCENARIOS.md').read_text()
acceptance_ids = re.findall(r'^\| ((?:CASH|OWN|KIT|STK|PAY|RET|TAX|REL|CFG|PRC|CAT|PUR|UX)-\d{2}) \|', acceptance_text,re.M)
assert len(acceptance_ids) == 141 and set(acceptance_ids) == original_ids
assert q_gate_count == 79 and surface_count == 11 and t_count == 13
assert all(row['execution_state'] in ('NOT RUN','BLOCKED') for row in gate_rows)
assert all(row['execution_status'] == 'NOT RUN' for row in mapping_rows)
assert all(not row['implementation_test_references'] and not row['tested_revision'] and not row['execution_evidence_reference'] for row in mapping_rows)

archive_manifest = json.loads((ROOT / 'qa/pos/requirements/original-manifest.json').read_text())
expected_hash = {row['path']:row['sha256'] for row in archive_manifest['files']}
input_hashes = []
for rel in READ_PATHS:
    data = (ROOT / rel).read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if rel.startswith('qa/pos/requirements/original/'):
        key = rel.removeprefix('qa/pos/requirements/original/')
        assert digest == expected_hash[key]
    input_hashes.append({'path':rel,'bytes':len(data),'sha256':digest})

summary = {
    'packet_state':'DESIGNED_NOT_EXECUTED', 'lead_freeze':None,
    'case_count':len(cases), 'original_scenario_count':len(mapping_rows),
    'original_groups':dict(Counter(row['scenario_id'].split('-')[0] for row in original_rows)),
    'candidate_extent_counts':dict(Counter(row['candidate_extent'] for row in mapping_rows)),
    'named_quality_gate_count':q_gate_count,'unnumbered_original_surface_count':surface_count,
    'original_T_gate_count':t_count,'additional_trust_applicability_gate_count':1,
    'validation_scope':'Own packet structure, original requirements preservation, source archive hashes, and independently calculated fixture arithmetic only. No production source, app, build, Git, network, central or runtime tests.',
    'runtime_acceptance_claim':False,
}
write_json('validation.json', summary)

own_outputs = []
for path in sorted(BASE.iterdir()):
    if path.is_file() and path.name != 'packet-index.json':
        own_outputs.append({'path':str(path.relative_to(ROOT)),'bytes':path.stat().st_size,
                            'sha256':hashlib.sha256(path.read_bytes()).hexdigest()})
write_json('packet-index.json', {
    **summary,
    'designer_identity':'/root/android_checkout_test_design','integration_owner':'/root',
    'implementer_identity':'LEAD_MUST_ASSIGN_SEPARATELY','executor_identity':'LEAD_MUST_ASSIGN_SEPARATELY',
    'isolation':'Instruction-enforced, not OS sandbox. Exact permitted content inputs below; filename enumeration exposed excluded filenames as metadata only. No excluded bodies, implementation/diffs/tests/logs/reasoning/status, other designs/freezes, mirrors, root/app handoffs, Git/network/build/app/central/delegation.',
    'excluded_content_not_read':['BACKEND_ARCHITECTURE_REVIEW.md','backend-review/generator-verification.json'],
    'explicit_input_content_reads':input_hashes,
    'own_output_reads_writes':own_outputs,
    'index_self_note':'This index is not self-hashed; lead freeze must hash/version every final packet file, including this index. Listed hashes are pre-freeze structural provenance only.',
})
print(json.dumps(summary,ensure_ascii=False,indent=2))
