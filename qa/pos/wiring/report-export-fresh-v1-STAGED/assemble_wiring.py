#!/usr/bin/env python3
"""LOCAL metadata assembly ONLY; no app imports, subprocesses, network, or case execution.

Inputs/expectations are copied without interpretation from the lead-frozen design.
Output is an executor wiring PLAN, not a runnable test harness. Exclusive creation
preserves diagnostics/earlier output if this one-shot assembly is interrupted.
"""
import hashlib
import json
import os
from datetime import datetime, timezone
from pathlib import Path

QA = Path('/root/projects/ukkera/ukkera-pos-independent-qa')
APP = Path('/root/projects/ukkera/ukkera-pos')
OUT = QA / 'wiring/report-export-fresh-v1-STAGED'
DESIGN = QA / 'designs/report-export-fresh-v1'
STAGE = APP / '.workspace/next-cut/local-branch-report-export-v2'
FREEZE = '5229c64b140b9c93a76d4c1c06109b5ab06af2492ec98657b7548f937250c5fc'
BASELINE = '23deba3603dca1ccba3007d3ae0603ff35cd68eff53c9ee5954be9863d37d9eb'
NOW = datetime.now(timezone.utc).isoformat()
STATUS = 'NOT_RUN'
CENTRAL = 'HELD_PENDING_OWNER_HANDS_ON_AND_EXPLICIT_APPROVAL'
read_log = {}


def digest(data):
    return hashlib.sha256(data).hexdigest()


def read_bytes(path, inspection):
    path = Path(path)
    value = path.read_bytes()
    row = read_log.setdefault(str(path), {
        'absolute_path': str(path), 'sha256': digest(value), 'bytes': len(value), 'inspections': []})
    assert row['sha256'] == digest(value), ('INPUT_CHANGED_DURING_ASSEMBLY', path)
    if inspection not in row['inspections']:
        row['inspections'].append(inspection)
    return value


def read_json(path, inspection='Metadata JSON parsed; no embedded code executed.'):
    return json.loads(read_bytes(path, inspection))


def canonical(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(',', ':')).encode('utf-8')


def write_json(name, value):
    path = OUT / name
    assert path.parent == OUT
    with path.open('x', encoding='utf-8') as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write('\n')


def write_text(name, value):
    with (OUT / name).open('x', encoding='utf-8') as stream:
        stream.write(value)


def check_file(path, pin, inspection='Opaque byte identity check only; not acceptance.'):
    data = read_bytes(path, inspection)
    assert digest(data) == pin['sha256'], ('HASH_MISMATCH', str(path))
    if 'bytes' in pin:
        assert len(data) == pin['bytes'], ('SIZE_MISMATCH', str(path))


freeze = read_json(DESIGN / 'FREEZE-MANIFEST.json')
assert digest((DESIGN / 'FREEZE-MANIFEST.json').read_bytes()) == FREEZE
for name, pin in freeze['files'].items():
    check_file(DESIGN / name, pin, 'Frozen member byte-identity verification only; design_builder.py is NEVER executed.')
for pin in freeze['inputs']:
    check_file(pin['absolute_path'], pin, 'Frozen public/original input byte-identity verification; not new oracle authorship.')

phase = read_json(OUT / 'PHASE-TRANSITION.json')
initial = read_json(OUT / 'INITIAL-INPUTS.json')
capture1 = read_json(OUT / 'SOURCE-INPUTS-CAPTURE-001.json')
capture2 = read_json(OUT / 'SOURCE-INPUTS-CAPTURE-002.json')
for name, sha in {
    'PHASE-TRANSITION.json': 'a4a1af1ce1e9e1102ad161430c709c6d25ebeb815ace92b7bb5b2fc4105110d0',
    'INITIAL-INPUTS.json': '8edb5a3b21f92747f6ebccd92442a955801d9d70d4e7ccf6681d59e59ad88371',
    'SOURCE-INPUTS-CAPTURE-001.json': 'bda01d130a787db64187530c09c58c7e2b860d0692f657e736f11cd1cf61c82d',
    'SOURCE-INPUTS-CAPTURE-002.json': '12539b8696021b32a35ab877f32b3153f744e7bf338c575a5ca3316b43761361',
}.items():
    assert digest((OUT / name).read_bytes()) == sha
for pin in initial['records']:
    check_file(pin['absolute_path'], pin)
baseline_files = capture1['baseline_selected_production_files'] + capture2['records']
stage_files = capture1['candidate_stage_file_identities']
check_file(capture1['baseline_source_manifest']['absolute_path'], capture1['baseline_source_manifest'])
for pin in baseline_files + stage_files:
    check_file(pin['absolute_path'], pin)
assert len(baseline_files) == 48 and len(stage_files) == 127
baseline_by_name = {Path(x['absolute_path']).name: x for x in baseline_files}
assert len(baseline_by_name) == len(baseline_files)
stage_by_rel = {x['relative_path']: x for x in stage_files}

cases_doc = read_json(DESIGN / 'cases.json', 'All frozen cases/actions/substeps/assertions parsed and preserved verbatim as JSON values for wiring references.')
fixtures_doc = read_json(DESIGN / 'fixtures.json')
bindings_doc = read_json(DESIGN / 'bindings.json')
dependencies_doc = read_json(DESIGN / 'dependencies.json')
original_doc = read_json(DESIGN / 'original141-linkage.json')
gates_doc = read_json(DESIGN / 'engineering-gates.json')
cases = cases_doc['cases']
fixtures = fixtures_doc['fixtures']
bindings = bindings_doc['public_bindings']
deps = dependencies_doc['dependencies']
case_by_id = {c['id']: c for c in cases}
fixture_by_id = {f['id']: f for f in fixtures}
binding_by_id = {b['id']: b for b in bindings}
dep_by_id = {d['id']: d for d in deps}
action_by_id = {a['id']: (c, a) for c in cases for a in c['actions']}
explicit_by_id = {x['action_id']: (i, x) for i, x in enumerate(bindings_doc['explicit_action_map'])}
assert len(cases) == 95 and len(action_by_id) == 450
assert sum(len(a['explicit_substeps']) for _, a in action_by_id.values()) == 803
assert sum(len(c['assertions']) for c in cases) == 453
assert len(bindings) == 76 and len(fixtures) == 11 and len(deps) == 24


def frozen_ref(file, pointer, value=None):
    pin = freeze['files'][file]
    result = {'absolute_path': str(DESIGN / file), 'sha256': pin['sha256'], 'json_pointer': pointer}
    if value is not None:
        result['value_canonical_sha256'] = digest(canonical(value))
        result['canonicalization'] = 'UTF-8 JSON, sort_keys=true, ensure_ascii=false, separators=(comma,colon); object identity only, not an oracle calculation.'
    return result


def case_ref(cid):
    index = int(cid.split('-')[1]) - 1
    assert cases[index]['id'] == cid
    return frozen_ref('cases.json', f'/cases/{index}', cases[index])


def action_ref(aid):
    c, a = action_by_id[aid]
    ci = int(c['id'].split('-')[1]) - 1
    ai = next(i for i, x in enumerate(c['actions']) if x['id'] == aid)
    return frozen_ref('cases.json', f'/cases/{ci}/actions/{ai}', a)


selected_sources = {}


def source(kind, name, start, end):
    pin = baseline_by_name[name] if kind == 'BASELINE' else stage_by_rel[name]
    data = read_bytes(pin['absolute_path'], 'Selected production source anchors read for wiring ONLY; never expected-result authority.')
    lines = data.decode('utf-8').splitlines()
    assert 1 <= start <= end <= len(lines), (name, start, end, len(lines))
    key = pin['absolute_path']
    rec = selected_sources.setdefault(key, {'pin': pin, 'kind': kind, 'ranges': []})
    if [start, end] not in rec['ranges']:
        rec['ranges'].append([start, end])
    return {
        'absolute_path': key, 'sha256': pin['sha256'], 'line_start': start, 'line_end': end,
        'logical_production_path': pin.get('logical_production_path', str(APP / name)),
        'source_state': 'ARCHIVED_BASELINE_NOT_CURRENT' if kind == 'BASELINE' else 'CAPTURED_EXPORT_V2_STAGE_NOT_INTEGRATION_OR_EXECUTION_EVIDENCE',
        'baseline_manifest_sha256': BASELINE if kind == 'BASELINE' else None,
        'excerpt_sha256': digest(('\n'.join(lines[start-1:end]) + '\n').encode('utf-8')),
    }


def B(name, start, end):
    return source('BASELINE', name, start, end)


def S(name, start, end):
    return source('STAGE', name, start, end)


COMMON = 'ui/app/src/commonMain/kotlin/com/ukkera/pos/app/'
GATEWAY = 'adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/'
ANDROID = 'ui/app/src/androidMain/kotlin/com/ukkera/pos/app/files/'
DESKTOP = 'ui/app/src/jvmMain/kotlin/com/ukkera/pos/app/files/'

routes = {}


def route(id, boundary, sources, mapping, remains, classification='SOURCE_BOUNDARY_LOCATED_EXECUTOR_NOT_BUILT'):
    assert id not in routes
    routes[id] = {'id': id, 'boundary': boundary, 'source_references': sources,
                  'wiring_observation_not_oracle': mapping, 'remaining_prerequisites': remains,
                  'classification': classification, 'status': STATUS,
                  'runnable_executor_binding': None, 'observed_application_result': None}


route('R-SERVICE', 'Real grouped JVM master service / supervised authenticated ingress',
      [B('JvmLocalMasterService.kt', 70, 83), B('JvmLocalMasterService.kt', 142, 179), B('LocalMasterEndpoint.kt', 115, 143), B('LocalSalesServices.kt', 41, 78)],
      'openLocalMasterService builds real MasterRoomDatabase, LocalMasterSecurity, AtomicMasterStore and LocalMasterEndpoint in one composition. LocalSalesService.execute/lookup/read delegates to that endpoint; install actual report handlers in the same registry.',
      ['Actual qualified security/runtime/peer/key/provisioning/retirement providers and writer authority are required, not supplied by this factory.', 'Capture the eventual exact combined production source and reviewed executor; no historical compile result qualifies this packet.', 'A direct handler/internal-kernel test is not the grouped public-service route.'])
route('R-PROVISION', 'Authorized synthetic local branch/device/account provisioning',
      [B('LocalMasterSecurity.kt', 8, 55), B('RoomLocalBranchInitializer.kt', 16, 57), B('RoomLocalCredentialAdministration.kt', 28, 40), B('LocalMasterEndpoint.kt', 185, 219), B('LocalMasterHostPorts.kt', 85, 113)],
      'LocalMasterSecurityDependencies and actual Room initializer/credential administration are source-located. Endpoint exposes provisionAccount/admitDevice/activatePolicy and identity-bound lookups; these are gated ceremonies, not fixture constructors.',
      ['Versioned legitimate local qualification provisioning using frozen identities/grants and a controlled qualification clock.', 'Actual key protection, entropy/password hashing, admitted peer/current environment, installed authority and process custody; no always-accepting provider.', 'Keep every frozen precondition; never create protected authority rows directly to claim authentication.'])
route('R-POLICY', 'Current authorization, policy activation and session/account invalidation',
      [B('LocalMasterEndpoint.kt', 210, 242), B('RoomLocalCredentialAdministration.kt', 295, 332), B('LocalMasterSecurity.kt', 35, 55)],
      'activatePolicy/revokeSession/disableAccount route to real protected administration; the grouped store reads the same Room-backed current authorization source. These operations need real current provisioning/operator authorization.',
      ['Exact G11/G10/G01/G00/G_DENY and recovery-grant/deny inputs through authorized local setup.', 'Deterministic activation/read/disclosure schedules and current-session evidence.', 'No central publisher or fake central package service.'])
route('R-REPORT-READ', 'sales.branch-report.read/v1 / fresh protected report page',
      [B('LocalBranchReportContract.kt', 15, 83), B('LocalBranchReportReads.kt', 22, 66), B('ReadContract.kt', 44, 65), B('LocalSalesServices.kt', 53, 77)],
      'LocalBranchReportReadCodec.request(LocalBranchReportQueryV1(section,after,limit,delivery)) through LocalMasterEndpoint.read; handler reads actual source/claims/retained evidence. Record OUTER ReadReply.Data.branchRevision and observedAt at this action, not the audit revision or displayed cut.',
      ['Authentic five-section fixtures, not seeded projection rows.', 'D-METRICS/D-ENCODING/source-unavailable public mappings remain open.', 'VIEW/PERFORM and EXPORT/PERFORM+EXPORT checks and all frozen actor/scope variants remain.'])
route('R-CSV', 'LocalBranchReportCsvV1.encodePage',
      [B('LocalBranchReportCsv.kt', 14, 38)],
      'Actual encoder accepts a captured EXPORT page plus actual outer cut/time. Source formatting is only a binding observation; native byte fixtures are not report-encoder goldens.',
      ['D-CSV behavior-only grammar and independently frozen byte oracle.', 'D-METRICS field meanings; exact minor-unit fixtures remain unchanged.', 'Never derive expected bytes by calling the production encoder on expected DTOs.'])
route('R-EXPORT-COMMAND', 'sales.branch-report-export/v1 / Begin and Finish',
      [B('LocalBranchReportExportContractV1.kt', 16, 122), B('LocalBranchReportExportHandlersV1.kt', 12, 54), B('LocalBranchReportExportStorageV1.kt', 17, 83), B('LocalSalesServices.kt', 44, 69)],
      'LocalBranchReportExportCodecV1.command(originalOperationId, Begin|Finish) through actual endpoint/service and registered handler. Actor/scope come from authentication, never extra wire fields. Current EXPORT/original actor and no action-approval route are distinct from recorded historical recovery.',
      ['Exact frozen IDs and semantic bodies durably staged before first dispatch.', 'D-ERRORS discriminants, D-ENCODING wire examples and D-DIGEST representation remain public gates where used.', 'CLIENT_ATTESTED_PUBLISHED is metadata attestation only; cannot certify native file IO.'])
route('R-EXPORT-READ', 'sales.branch-report-export.read/v1 / dedicated export-ID metadata read',
      [B('LocalBranchReportExportContractV1.kt', 103, 121), B('LocalBranchReportExportHandlersV1.kt', 57, 85)],
      'LocalBranchReportExportCodecV1.read(exportId) via authenticated current read. Source filters owner and requires current EXPORT; this is NOT operation-identity recovery.',
      ['D-ERRORS public non-disclosure choice and metadata projection mapping.', 'Independent readback of original audit state/identity at frozen checkpoints.', 'No file existence/absence or reusable file authority can be inferred from this route.'])
route('R-OPERATION-RECOVERY', 'Original operation-identity lookup / exact recorded replay',
      [B('LocalMasterEndpoint.kt', 136, 143), B('AtomicMasterStore.kt', 214, 235), B('AtomicMasterStore.kt', 353, 415), B('ResultRecovery.kt', 1, 110), B('CommandContract.kt', 249, 274)],
      'endpoint.lookup(credentials, original OperationIdentity) and exact recorded command replay use retained original evidence and ResultRecoveryPolicy, not a raw result-table read. Supervisor lookup writes result.supervisor-read audit in the same transaction. A conclusively absent result still requires current rights for NEW work.',
      ['D-RECOVERY-AUTH invocation/result/audit evidence mapping and legitimate current principal setup.', 'Exact staged operation branch/original actor/semantic digest; transport retry identity is not command identity.', 'RXF-092 needs genuine recovery-audit storage failure, not a fake audit callback.'])
route('R-PERSISTENCE', 'Actual production Room / BundledSQLite / durable independent observation',
      [B('MasterRoomDatabase.kt', 17, 135), B('MasterRoomDatabase.kt', 256, 277), B('DurableRoomProfile.kt', 16, 42), B('LocalBranchReportExportStorageV1.kt', 91, 144), B('RetainedCommandEvidence.kt', 22, 77)],
      'Proposed observation targets: branch_authority (scope/epoch/revision/sequence); operation_result (scope/operationId/actorId/command/digest/outcome/result and coordinates); aggregate_state (scope/kind/id/storage revision/schema/payload); unique_claim; journal_envelope; audit_event; outbox_intent. Export kind local.report-export.audit, schema /v1, owner namespace local.report-export.owner. Logical audit revision must not be confused with aggregate storage generation or global cut.',
      ['Fresh independent actual connection/process observer not implemented; exact authorized read-only access/custody must be reviewed.', 'Measure actual driver/schema/journal_mode=TRUNCATE/synchronous=FULL/foreign_keys and real reopen, not source-only settings.', 'Observe whole side-effect surface and retained checkpoints; source-consistency checks alone are not complete-history/rollback/native-file proof.'])
route('R-GATEWAY-EXPORT', 'Candidate real report export workflow and transport gateway',
      [S(GATEWAY+'LocalBranchReportExportWorkflow.kt', 41, 85), S(GATEWAY+'LocalBranchReportExportWorkflow.kt', 121, 200), S(GATEWAY+'LocalBranchReportExportWorkflow.kt', 222, 267), S(GATEWAY+'LocalBranchReportExportWorkflow.kt', 309, 325), S(GATEWAY+'LocalBranchReportExportWorkflow.kt', 374, 379), S(GATEWAY+'LocalEndpointWorkflowGateway.kt', 76, 114), S(GATEWAY+'LocalEndpointWorkflowGateway.kt', 350, 365)],
      'Candidate choose -> durably staged Begin -> fresh EXPORT read -> encode -> protected spool -> native publish -> Finish. Recovery uses original staged metadata; it is not a new chooser/read/regenerate/republish sequence. This is captured export-v2 stage code, not a tested combined build.',
      ['Exact native UUID injection seam absent; no rewriting generated receipt IDs.', 'Candidate reportQuery fixes limit=5; frozen limit2 flow remains unmapped.', 'Qualified installed composition, native capability, public mappings, deterministic observers and new combined source capture.'])
route('R-NATIVE-JOURNAL', 'Candidate protected original receipt/operation/body staging',
      [S(COMMON+'LocalBranchReportFileDelivery.kt', 117, 178), S(COMMON+'LocalBranchReportFileDelivery.kt', 232, 258), S(COMMON+'LocalBranchReportFileDelivery.kt', 346, 389)],
      'Native receipt retains export/receipt/Begin/Finish/recovery operation identities, owner/query, source and staged canonical command metadata. choose generates IDs internally; prepareAudit persists original bytes before service dispatch. This is not the generic financial intent journal and not a permission token.',
      ['Frozen deterministic qualification IDs cannot currently be supplied through choose; receipt/DB rewriting is forbidden.', 'Actual native custody/read-after-kill evidence is not provided by a serializable receipt type.', 'Protected local pending journal for any direct service slice must be explicitly reviewed; do not label an ordinary temporary file as production-native acceptance.'])
route('R-NATIVE-PUBLISH', 'Candidate actual chooser / protected spool / no-overwrite disclosure',
      [S(COMMON+'LocalBranchReportFileDelivery.kt', 225, 279), S(COMMON+'LocalBranchReportFileDelivery.kt', 282, 334), S(COMMON+'LocalBranchReportFileDelivery.kt', 454, 460)],
      'spool validates exact caller bytes/digest/count and uses actual platform disk; publish samples same-instance owner before native commit-start and records native result separately from audit. Failed/unbound native paths do not count as saved.',
      ['D-NATIVE native profile/completion/identity contract and OS readback.', 'Arabic frozen filename is outside captured ASCII-only predicate; no silent ASCII substitution.', 'Actual storage, lifecycle and disclosure fault coordination; no boolean-success/mock file port.', 'Native max64 exports/32 snapshots/65536-byte source constants are observations, not newly approved capacity oracles.'])
route('R-NATIVE-RECOVERY', 'Candidate retained original native destination inspection',
      [S(COMMON+'LocalBranchReportFileDelivery.kt', 385, 436), S(GATEWAY+'LocalBranchReportExportWorkflow.kt', 204, 267)],
      'retained/history/inspect operate on original receipts; inspected native presence is separate from historical phase and current EXPORT metadata read. Candidate may append private recovery lifecycle evidence; it cannot be replaced by equality of a private spool or a master PUBLISHED flag.',
      ['Actual exact destination identity, native custody, original source/digest/count and independent completed-publication evidence.', 'Every frozen tamper/wrong-device/missing-destination variant and no republish requirement retained.', 'No backup/restore/rollback-proof completeness qualification follows from hash-chained snapshots.'])
route('R-UI', 'Candidate actual Compose controls, lifecycle and result rendering',
      [S(COMMON+'LocalWorkflowController.kt', 192, 286), S(COMMON+'LocalBranchReportExportPresentation.kt', 5, 31), S(COMMON+'ui/LocalBranchReportScreen.kt', 1, 90), B('LocalBranchReportWorkflow.kt', 20, 48)],
      'LocalWorkflowController.exportBranchReport/history/recover/cancel binds actual gateway and native files; report screen renders candidate outcomes. Baseline report VIEW gateway and candidate export flow both fix a five-row UI selection.',
      ['D-UI semantic/accessibility identifiers, approved Arabic/English wording and measurable accessibility profile.', 'Installed real client composition/OS controls; no reducer/demo screenshot as E2E.', 'RXF-044 exact limit2 UI selection unavailable; RXF-039 deliberate parallel intents require a reviewed actual scheduling path distinct from duplicate taps.'])
route('R-DESKTOP', 'Candidate Linux/POSIX native desktop binding, not Windows/macOS acceptance',
      [S(DESKTOP+'DesktopLocalBranchReportFiles.kt', 49, 90), S(DESKTOP+'DesktopLocalBranchReportFiles.kt', 405, 428), S('apps/desktop/src/main/kotlin/com/ukkera/pos/desktop/Main.kt', 22, 48)],
      'runUkkeraDesktop binds a real Window/native bridge; main remains unconfigured. Candidate checks Linux and actual ext4/xfs/btrfs writable mount plus block-device/POSIX evidence; selected directory is the owned published directory, not arbitrary Downloads/cloud.',
      ['Windows and macOS are required but unsupported by this captured native implementation.', 'No current container storage probe was performed; do not assume overlay/tmpfs/network/FUSE qualifies.', 'Actual installed process/custody/chooser/fsync/hard-link and independent OS readback remain.'])
route('R-ANDROID', 'Candidate Android native local document binding / read-only provider',
      [S(ANDROID+'AndroidLocalBranchReportFiles.kt', 54, 105), S(ANDROID+'AndroidLocalBranchReportFiles.kt', 392, 457), S(ANDROID+'AndroidLocalBranchReportDocumentsProvider.kt', 35, 67), S('apps/android/src/main/kotlin/com/ukkera/pos/android/MainActivity.kt', 16, 58), S('apps/android/src/main/AndroidManifest.xml', 1, 22)],
      'Actual foreground Activity/Application context and API27+ native constants; internal no-backup subtree with read-only DocumentsProvider gated by MANAGE_DOCUMENTS and PUBLISHED verification. Pre-existing framework no_backup parent must be UID/GID-bound 0700/0771; export must not mkdir/chmod/repair that parent. PosApplication.clientDependencies is unconfigured and client-only.',
      ['API24-26 remains required and unimplemented; app minSdk is not silently raised.', 'Named real Android phone/tablet storage/provider/lifecycle/accessibility, installed signature and custody evidence.', 'Qualified master foreground service and local client connection are not supplied here.'])
route('R-TRANSPORT', 'Actual protected same-device / admitted P2pKit LAN RPC',
      [B('LocalMasterClient.kt', 14, 40), B('LocalMasterEndpoint.kt', 115, 143), B('LocalMasterHostPorts.kt', 139, 183)],
      'LocalMasterEndpoint implements same-device LocalMasterClient; interface/health/caller connection IDs do not authenticate or qualify remote transport. No actual admitted LAN adapter is qualified by the selected captures.',
      ['Capture and review the eventual real P2pKit adapter and authentic peer/device/session binding for each named pair.', 'Actual N2/offline/WAN-absent schedules and response loss, no loopback/fake RPC/central relay substitution.', 'All25 master/client pairs retain independent obligations.'])
route('R-FAULTS', 'Frozen real transaction/response/native/lifecycle schedules',
      [B('AtomicMasterStore.kt', 44, 54), B('AtomicMasterStore.kt', 437, 497), B('AtomicMasterStore.kt', 826, 828), B('JvmLocalMasterService.kt', 70, 83), B('JvmLocalMasterService.kt', 142, 173), S(COMMON+'LocalBranchReportFileDelivery.kt', 282, 334)],
      'Internal StoreFaultProbe points AFTER_RESULT/AFTER_EFFECTS/AFTER_JOURNAL/AFTER_AUDIT/AFTER_OUTBOX/BEFORE_COMMIT/AFTER_COMMIT exist, but grouped public service does not expose the probe. persist inserts operation_result before aggregate/claim effects. Native commit-start is a distinct OS boundary, not one of these store hooks.',
      ['RXF-023.A03 after-aggregate-before-result does not exist in this captured order; do not retag AFTER_EFFECTS.', 'Reviewed actual public-service/native fault controls and bounded deterministic barriers are missing.', 'Supervisor recovery-audit write has its own failure obligation, not automatically covered by persist hooks.', 'No sleeps, guessed kill timing, fake store response or internal-only test as public-service/native acceptance.'])
route('R-SOURCE-CASH', 'Authentic cash sessions, closing and safe custody fixtures',
      [B('LocalCashContract.kt', 15, 84), B('LocalSalesServices.kt', 1, 35), B('LocalBranchCommerceRegistry.kt', 26, 47)],
      'Use production LocalSalesCommands.cash with ConfigureDrawer/Custodian/Safe, Open, NonSale, BeginClosing/SubmitClose, DropToSafe/ReceiveSafe as the exact fixture calls require. Frozen F-CASH/F-SAFE inputs/expected quantities and money remain unchanged.',
      ['Exact public DTO/setup mapping and admitted enabled actors/drawers, real persistent command evidence.', 'Do not substitute current post-disposition cash values for immutable closing cut; D-METRICS remains.', 'No invented sale/expense for safe transfer, opening float or variance.'])
route('R-SOURCE-SALES', 'Authentic paid sales / collections / source revisions',
      [B('LocalOrderContract.kt', 29, 76), B('LocalCollectionContract.kt', 14, 76), B('LocalSalesServices.kt', 1, 55), B('LocalBranchCommerceRegistry.kt', 26, 47)],
      'Use actual LocalSalesCommands.order/collection (Create, Begin, StartAttempt, ReserveRecording, RecordOutcome, Finalize) with real activated catalog/pricing/tender/stock evidence. Preserve frozen document IDs, amounts, chronology and original attempt identity; no fabricated PaidSale/report-row seeding.',
      ['Missing legitimate recording/physical capacity and other required source providers cannot be replaced by true/VERIFIED lambdas.', 'Exact F-PAID discount/tax/component source mapping and F-COLLECTION unknown/COVERED/fulfilled obligation support must be reviewed; unsupported original feature remains blocked.', 'No real bank/terminal/payment provider or central execution.'])
route('R-SOURCE-RETURN', 'Authentic return entitlement, accepted liability and actual refunds',
      [B('LocalReturnContract.kt', 16, 100), B('LocalReturnContract.kt', 106, 125), B('LocalReturnCaseContractV1.kt', 1, 78), B('LocalSalesServices.kt', 41, 55)],
      'Use actual RecordClaim/BindClaim/Accept/StartRefund/ReserveRefundRecording/RecordRefundOutcome and genuine same-branch paid entitlement. Actual return-policy/return-case and recording-capacity sources are dependencies, not fixture facts generated from expected answers.',
      ['F-RETURN original component/tender allocation, quarantine and actual refunds must exist through real domain commands.', 'No accepting replacement of missing policy/physical-capacity providers.', 'Capture any future integrated source provider separately; this archive is not future capability evidence.'])
route('R-SOURCE-CATALOG', 'Authentic activated catalog/pricing/stock inputs',
      [B('LocalBranchCommerceRegistry.kt', 1, 47), B('LocalBranchPricingStore.kt', 1, 90)],
      'Real LocalBranchCommerceRegistry composes catalog/pricing/stock/sales command/read handlers and transactional quote/tender adapters. It does not create the fixture, qualified writer or missing return/recording providers.',
      ['Exact authorized fixture command payloads and activation provenance are not yet wired.', 'Every price/cost/tax source change in the frozen schedule is explicit setup, not an allowed export side effect.'])
route('R-LOCAL-RECOVERY', 'Required coherent LOCAL backup/restore/upgrade/handover',
      [B('JvmMasterHost.kt', 130, 181), B('LocalMasterHostPorts.kt', 124, 183)],
      'Captured host/maintenance/custody interfaces identify composition prerequisites only. A complete frozen export+native-receipt coherent backup/restore/migration/handover workflow is not mapped or qualified in this packet.',
      ['D-RECOVERY approved actual local coherent checkpoint/restore/transfer/retirement and migration coverage.', 'No raw live DB copy, key cloning, automatic missing-tail replay or assumption that native destinations were copied.', 'Fresh sessions and original actor/source/operation preservation after authorized epoch change.'],
      'REQUIRED_ROUTE_OR_PROFILE_NOT_QUALIFIED')
route('R-PLATFORM', 'Required installed/physical platform and accessibility qualification', [],
      'All frozen platform profiles,25 pairs, physical power/device shutdown, installers/drivers/filesystems and assistive variants are retained verbatim in OBLIGATION-RETENTION.json. No device or native platform was executed here.',
      ['Windows/macOS/Android phone+tablet/physical iPhone/physical iPad, named masters and clients.', 'iOS native delivery needs an independently authorized public profile; no iOS-to-Android enum remapping.', 'Process termination is not actual power-loss evidence.'], 'EXTERNAL_LOCAL_QUALIFICATION_PREREQUISITE')
route('R-OBSERVATION', 'Independent read-only local evidence and privacy observer',
      [B('MasterRoomDatabase.kt', 17, 135), S(COMMON+'LocalBranchReportFileDelivery.kt', 133, 178)],
      'Future evidence collector must retain each frozen per-action/substep checkpoint, actual request/response/source/native identities and redacted local diagnostics. E90 covers whole side-effect surfaces and E91 actual service/native paths; comparing only final latest state cannot satisfy either.',
      ['No observation collector/evaluator implemented or run here.', 'Read-only fresh connections/OS inspections, actual request/call counting and field allowlist checks, not only sentinel substring scans.', 'No secrets/transcripts/private files sent externally; lead handles task notifications.'])
route('R-WIDER', 'Retained wider LOCAL report/source/profile obligations', [],
      'Five report page sections cannot stand in for period/same-cut whole-report, tender reconciliation, inventory/valuation/expiry, purchasing/payables/freight, kitchen, adjustments/exchange/deposit or accounting reports. No callable wider route is invented.',
      ['D-WIDER-PROFILES and authentic source/permission/provenance; original F-WIDER numbers and all141 obligations preserved.', 'D-TIMEZONE/D-ACCOUNTING/D-LEGAL as applicable; missing local scope does not become central-only or N/A.'],
      'REQUIRED_PROFILE_AND_AUTHENTIC_ROUTE_NOT_MAPPED')
route('R-OWNER-CENTRAL-HOLD', 'Owner hands-on / central implementation AND verification hold', [],
      'Documentary local review gate only. No owner hands-on approval, central work, deployment, publication, coverage import or readiness is asserted.',
      ['Owner hands-on local testing and explicit approval.', 'Central implementation and verification remain HELD; no central fake counts as an alternative.'],
      'HELD_NO_EXECUTION')

binding_routes = {}


def bind(names, ids, note):
    for name in names.split():
        assert name not in binding_routes, name
        binding_routes[name] = {'route_ids': ids, 'wiring_note': note}


bind('BEGIN FINISH FINISH_VARIANT RETRY_CHANGED_BODY TERMINAL_VARIANT', ['R-EXPORT-COMMAND'],
     'Use exact original operation/body from frozen action and independent reset rules; variant payload construction/error framing remains a public binding gate, never edit inputs to fit constructors.')
bind('LOOKUP_AUDIT', ['R-EXPORT-READ'], 'Dedicated current-EXPORT original-actor metadata read, not operation recovery or file authority.')
bind('LOOKUP_OPERATION RECOVERY_DENIAL_VARIANT', ['R-OPERATION-RECOVERY'], 'Resolve exact staged OperationIdentity through genuine current auth; retain every principal/replay variant and original historical result.')
bind('READ_PAGE', ['R-REPORT-READ'], 'Partition only section/after/limit/delivery into request; capture exact outer read metadata and real source cut at this action.')
bind('ENCODE', ['R-CSV'], 'Actual source page and outer cut/time; independent public byte oracle is still missing, so no golden derived from encoder.')
bind('ACTIVATE_LOCAL_POLICY', ['R-POLICY'], 'Actual authorized LOCAL policy activation/session invalidation, prepared legitimate synthetic package; no central publisher.')
bind('ATTEMPT_BOUNDARIES MALFORMED_REQUEST BOUNDS_GATE SCOPE_MATRIX', ['R-EXPORT-COMMAND', 'R-EXPORT-READ', 'R-OPERATION-RECOVERY', 'R-REPORT-READ'],
     'Candidate route families only: invoke precisely the frozen named procedure/substeps, not all routes automatically. Unknown route/schema/valid-boundary-body details remain NOT_RUN; never invent an endpoint or padding.')
bind('BOUNDARY_RUN', ['R-SERVICE', 'R-TRANSPORT', 'R-GATEWAY-EXPORT', 'R-NATIVE-PUBLISH'], 'Same logical frozen actions through separately qualified real same-device and real admitted LAN paths; no interface-as-transport proof.')
bind('AUDIT_STATE_MATRIX SEED_AUDIT_SEQUENCE', ['R-EXPORT-COMMAND', 'R-PERSISTENCE'],
     'The word SEED means ordered actual authorized production commands, NOT database/DTO seeding. Genuine cancellation/save/unknown native setup in the action remains mandatory and is added to the action route candidates.')
bind('RESET LOCAL_FRESHNESS_FIXTURE', ['R-PROVISION'], 'Independent authorized fixture reset/activation with original frozen facts; do not undo committed real state or fabricate freshness.')
bind('SOURCE_COMMAND', ['R-SOURCE-CASH', 'R-SOURCE-SALES', 'R-SOURCE-RETURN', 'R-SOURCE-CATALOG'],
     'Bind only actual upstream commands named by this action and fixture. Full public payload/authentic-provider mapping remains open; these route families are not themselves a fixture implementation.')
bind('SNAPSHOT', ['R-PERSISTENCE', 'R-OBSERVATION'], 'Retain per-action read-only actual durable/native/UI baseline and checkpoints; separate intentional setup/fault/policy events from export-only deltas.')
bind('STAGE OBSERVE_STAGING', ['R-NATIVE-JOURNAL', 'R-OBSERVATION'], 'Real protected client staging of original IDs/bodies before dispatch; candidate native choose currently cannot take frozen IDs. No direct DB rewriting.')
bind('NATIVE_PREPARE', ['R-NATIVE-JOURNAL', 'R-NATIVE-PUBLISH'], 'Actual isolated local directory/document container or exact missing-destination condition; genuine native setup, never a success/failure flag.')
bind('NATIVE_WRITE FILE_BOUNDARY_VARIANT', ['R-NATIVE-PUBLISH', 'R-EXPORT-COMMAND'], 'Real native bytes/receipt and frozen bounds, with actual service audit where action requires; B-SMALL is IO input, not encoder output.')
bind('READBACK_NATIVE RECOVER_NATIVE NATIVE_RECOVERY_VARIANT', ['R-NATIVE-RECOVERY', 'R-OBSERVATION'], 'Independently inspect the original actual selected destination/receipt under the frozen tamper schedule; equal private spool and PUBLISHED metadata alone are insufficient.')
bind('RUN_TO_AUDIT_BEGIN RUN_TO_NATIVE_COMPLETE RUN_TO_NATIVE_UNCERTAIN RUN_TO_PRIVATE_SPOOL UI_EXPORT OBSERVE_FLOW',
     ['R-GATEWAY-EXPORT', 'R-NATIVE-JOURNAL', 'R-NATIVE-PUBLISH', 'R-UI'],
     'Use exact expanded action/substep order in the real app; stop at the frozen boundary with deterministic coordination, never a fake whole-workflow return.')
bind('UI_CHOOSE UI_CANCEL UI_PARALLEL UI_EVENT_SCHEDULE RELEASE_CALLBACK', ['R-UI', 'R-GATEWAY-EXPORT', 'R-NATIVE-PUBLISH'], 'Actual installed UI/native input events and same-instance owner lifecycle; exact UUID/name/query gaps remain. Duplicate events are not new authorized exports.')
bind('UI_REPORT', ['R-UI', 'R-REPORT-READ'], 'Real VIEW UI path (candidate fixed limit5); preserve explicit limit2 requests and wider-profile questions as blocked, not remapped.')
bind('UI_RECOVERY UI_STATUS_TABLE', ['R-UI', 'R-GATEWAY-EXPORT', 'R-NATIVE-RECOVERY', 'R-OPERATION-RECOVERY'], 'Real current UI and original recovery metadata/native evidence; new export-ID read and historical recovery remain separate rights and routes.')
bind('SESSION_CHANGE', ['R-POLICY', 'R-UI', 'R-SERVICE'], 'Fresh actual auth/invalidation using frozen principal/session; never change stored attribution or assume supervisor file ownership.')
bind('UI_ACCESSIBILITY_RUN UI_BACK_MATRIX UI_LOCALE_RUN UI_PRIVACY_RUN', ['R-UI', 'R-PLATFORM', 'R-NATIVE-PUBLISH'], 'All named locale/keyboard/touch/gesture/assistive variants on real required platforms; D-UI exact approved criteria remain open.')
bind('OBSERVE_LOGS', ['R-OBSERVATION'], 'Bounded redacted local execution-only observer; no logs or terminal transcripts shared externally.')
bind('BARRIER RELEASE_BARRIER RACE FAULT FAULT_VARIANT CLEAR_FAULT REPEAT_SCHEDULE', ['R-FAULTS'], 'Exact immutable logical schedule and every explicit substep; real hook order must be established, never sleep-based inference or internal-kernel substitution.')
bind('CALL_CANCELLATION_VARIANT RESPONSE_FAULT_VARIANT CONNECTION_CHANGE NETWORK', ['R-FAULTS', 'R-TRANSPORT'], 'Fault the actual production response/connection/task after genuine calls; losing a wait is not a negative command result or new identity authorization.')
bind('NATIVE_FAULT_VARIANT', ['R-FAULTS', 'R-NATIVE-PUBLISH'], 'Exact real native permission/storage/disclosure boundary with current owner; no mocked native outcome.')
bind('SOURCE_FAULT_VARIANT', ['R-FAULTS', 'R-PERSISTENCE', 'R-REPORT-READ'], 'Tamper only named isolated synthetic durable evidence by approved qualification mechanism; genuine production reads must observe it. No seeded unavailable DTO or production-data change.')
bind('RECOVERY_UNRECORDED_VARIANT', ['R-FAULTS', 'R-PERSISTENCE', 'R-OPERATION-RECOVERY', 'R-EXPORT-COMMAND'], 'Conclusive actual precommit abort and no recorded original result, followed by current rights; FINISH_AFTER_SAVE variant also requires genuine native save.')
bind('RESTART PHYSICAL_FAULT_GATE', ['R-FAULTS', 'R-PLATFORM', 'R-PERSISTENCE'], 'Actual specified client/master process restart vs actual device/power shutdown are different experiments; preserve original custody/IDs and fresh auth.')
bind('PLATFORM_NATIVE_RUN', ['R-PLATFORM', 'R-UI', 'R-DESKTOP', 'R-ANDROID', 'R-TRANSPORT'], 'Route candidates by real named platform only; Linux cannot substitute for Windows/macOS and iOS cannot be mapped to Android.')
bind('REQUIRED_PLATFORM_GATE', ['R-PLATFORM'], 'Retained required physical iPhone/iPad profile/master/client gate, NOT_N/A and no simulator-only acceptance.')
bind('LOCAL_BACKUP LOCAL_RESTORE LOCAL_HANDOVER_GATE UPGRADE_GATE', ['R-LOCAL-RECOVERY'], 'Qualified coherent LOCAL workflow missing; no raw live-file copy/automatic replay/native destination copy assumption.')
bind('WIDER_REPORT_GATE WIDER_REPORT_QUERY', ['R-WIDER'], 'No five-section substitute, guessed wider route, accounting/legal output or missing-as-pass.')
bind('REQUIRED_EXTERNAL_GATE EVIDENCE_GATE', ['R-OWNER-CENTRAL-HOLD'], 'Retain local owner/required external gate; central implementation and verification HELD, no execution.')
assert set(binding_routes) == set(binding_by_id), ('BINDING_MAP_MISMATCH', sorted(set(binding_by_id)-set(binding_routes)), sorted(set(binding_routes)-set(binding_by_id)))


def fixture_source_routes(fixture_ids):
    ids = set()
    for f in fixture_ids:
        if f in ('F-CASH', 'F-SAFE'):
            ids.add('R-SOURCE-CASH')
        if f in ('F-PAID', 'F-COLLECTION', 'F-PAGES', 'F-RETURN'):
            ids.update(['R-SOURCE-SALES', 'R-SOURCE-CATALOG'])
        if f in ('F-RETURN', 'F-PAGES'):
            ids.add('R-SOURCE-RETURN')
        if f == 'F-PAGES':
            ids.add('R-SOURCE-CASH')
        if f == 'F-WIDER':
            ids.add('R-WIDER')
    return sorted(ids)


def action_routes(c, a):
    ids = set(binding_routes[a['binding_id']]['route_ids'])
    n = int(c['id'][4:])
    text_input = json.dumps(a['inputs'], ensure_ascii=False).lower()
    if a['binding_id'] in ('SOURCE_COMMAND', 'RESET'):
        if a['binding_id'] == 'SOURCE_COMMAND':
            ids.difference_update(['R-SOURCE-CASH', 'R-SOURCE-SALES', 'R-SOURCE-RETURN', 'R-SOURCE-CATALOG'])
        ids.update(fixture_source_routes(c['fixtures']))
    if a['binding_id'] in ('SEED_AUDIT_SEQUENCE', 'AUDIT_STATE_MATRIX') and any(s in text_input for s in ('genuine', 'delivered file', 'private spool', 'protected private', 'native cancellation')):
        ids.update(['R-NATIVE-JOURNAL', 'R-NATIVE-PUBLISH', 'R-NATIVE-RECOVERY'])
    if a['binding_id'] == 'RECOVERY_UNRECORDED_VARIANT' and 'after_save' in text_input:
        ids.update(['R-GATEWAY-EXPORT', 'R-NATIVE-PUBLISH'])
    if a['binding_id'] == 'ATTEMPT_BOUNDARIES' and 'native' in text_input:
        ids.add('R-NATIVE-PUBLISH')
    if a['binding_id'] in ('FAULT', 'FAULT_VARIANT', 'RACE', 'BARRIER', 'RELEASE_BARRIER', 'REPEAT_SCHEDULE'):
        ids.update(['R-EXPORT-COMMAND', 'R-PERSISTENCE'])
        if any(s in text_input for s in ('read', 'permission', 'perform')):
            ids.update(['R-POLICY', 'R-REPORT-READ'])
        if any(s in text_input for s in ('native', 'disclosure', 'spool', 'file', 'callback', 'publication', 'ui')):
            ids.update(['R-GATEWAY-EXPORT', 'R-NATIVE-PUBLISH', 'R-UI'])
        if n == 92:
            ids.add('R-OPERATION-RECOVERY')
    if a['binding_id'] == 'MALFORMED_REQUEST':
        # This narrows candidate families only. Exact wire/procedure variants remain frozen.
        if n in (7, 16, 81):
            ids = {'R-EXPORT-COMMAND'}
    if n in range(71, 81):
        ids.add('R-WIDER')
    if n in (58, 59):
        ids.add('R-PLATFORM')
    return sorted(ids)


public_assessment = {
 'D-CSV': (['R-CSV'], 'Encoder path located only. No behavior-only header/record/escaping/line-ending/BOM/null/time/metric grammar or independent byte golden supplied; source output is not its own oracle.'),
 'D-DIGEST': (['R-EXPORT-COMMAND', 'R-NATIVE-PUBLISH'], 'PayloadDigest/source SHA-256 types are source observations only; accepted public ContentHash representation/version syntax still requires authorized declaration. Frozen blob SHA-256 values are not changed.'),
 'D-NATIVE': (['R-NATIVE-JOURNAL', 'R-NATIVE-PUBLISH', 'R-NATIVE-RECOVERY', 'R-DESKTOP', 'R-ANDROID'], 'Concrete candidate native code found, not a public contract or installed qualification. Frozen Arabic name/native IDs/limit2 and Windows/macOS/API24-26/iOS gaps remain distinct. Actual destination identity/completion/cancellation/custody evidence is absent.'),
 'D-METRICS': (['R-REPORT-READ', 'R-SOURCE-CASH', 'R-SOURCE-SALES', 'R-SOURCE-RETURN'], 'Source enum/projection is not public approval of closed keys/statuses/related-ID/null meaning. Exact frozen money/component and closing-cut oracles retained; no source-derived recategorization.'),
 'D-ENCODING': (['R-REPORT-READ', 'R-EXPORT-COMMAND'], 'Public codec entry points and observed bounds located. Canonical accepted wire/body/error syntax and constructible exact valid boundary bodies remain unresolved; malformed padding cannot qualify a cap.'),
 'D-ERRORS': (['R-EXPORT-COMMAND', 'R-EXPORT-READ', 'R-OPERATION-RECOVERY'], 'Observed source enum includes NATIVE_RECEIPT_MISMATCH, NOT_FOUND, EXPORT_ID_EXISTS, OWNER_REQUIRED, REVISION_CONFLICT, TERMINAL_OR_UNSUPPORTED_TRANSITION, FILE_IDENTITY_CONFLICT. These are candidate wiring names, NOT frozen expected outputs. Lead-authorized behavior-only mapping required.'),
 'D-RECOVERY-AUTH': (['R-OPERATION-RECOVERY', 'R-POLICY', 'R-PERSISTENCE'], 'Real lookup/exact replay and result.supervisor-read durable audit located; v1.1 semantic separation is preserved. Public invocation/result/audit-evidence details plus authentic policy/session/recovery-denial qualification remain.'),
 'D-POLICY': (['R-POLICY', 'R-PROVISION'], 'Actual local activatePolicy and current Room auth route located, but prepared legitimate frozen grant inputs/current identities and race barriers are not installed. No fake central publisher.'),
 'D-PROVISION': (['R-PROVISION', 'R-SOURCE-CATALOG', 'R-SOURCE-CASH', 'R-SOURCE-SALES', 'R-SOURCE-RETURN'], 'Real factory/initializer/command DTO families located, not a synthetic qualification environment. Need authorized IDs/clock/setup and genuine providers; native chooser cannot accept frozen IDs.'),
 'D-PERSISTENCE': (['R-PERSISTENCE'], 'Exact candidate tables/driver/config/source observation points mapped, but no actual opened DB, fresh connection/process, schema/driver observation or executable observer. Source metadata cannot close this dependency.'),
 'D-FAULTS': (['R-FAULTS'], 'Internal hooks are not exposed by grouped real service; one frozen aggregate-before-result cut conflicts with captured write order. Actual native/response/supervisor-audit cuts need reviewed controls; no timing guesses or relabelled points.'),
 'D-TRANSPORT': (['R-TRANSPORT'], 'Real endpoint/interface candidate identified, but no qualified admitted LAN route/platform pair. Existing ports/health are not peers/auth/custody or real RPC evidence.'),
 'D-ROUTES': (['R-REPORT-READ', 'R-EXPORT-COMMAND', 'R-EXPORT-READ', 'R-OPERATION-RECOVERY', 'R-UI'], 'Known source boundaries catalogued only. No exhaustive approved public exposed read/export/lookup/subscription/diagnostic inventory; unreachable guessed endpoints cannot earn negative coverage.'),
 'D-UI': (['R-UI'], 'Candidate controls/controller/Arabic-English strings exist but no authorized semantic/accessibility/wording/threshold map or installed observations. Fixed frozen names/query variants stay unchanged.'),
 'D-PLATFORMS': (['R-PLATFORM', 'R-DESKTOP', 'R-ANDROID'], 'All25 pairs retained. Captured desktop gate Linux-only, Android API27+ client-only; none installed or qualified. Windows/macOS/physical iPhone/iPad and platform driver/OS/accessibility remain mandatory.'),
 'D-IOS-PROFILE': (['R-PLATFORM'], 'No iOS native destination/profile mapped. Required iPhone/iPad master/client and native obligations are retained, not N/A, Android-mapped or simulator-qualified.'),
 'D-RECOVERY': (['R-LOCAL-RECOVERY', 'R-NATIVE-RECOVERY'], 'No coherent export+receipt local backup/restore/upgrade/transfer route qualified. Host ports do not prove it; native destination copying/key cloning/missing-tail replay cannot be assumed.'),
 'D-WIDER-PROFILES': (['R-WIDER'], 'All broader local source/report families and original141 obligations preserved. Five bounded document pages neither supply historical indexes/same-cut whole reports nor waive original local scope.'),
 'D-TIMEZONE': (['R-WIDER'], 'Frozen Africa/Cairo/04:00 event oracle retained; qualified timezone data version and actual posting provenance remain absent. No substitute cash-session date/current query time.'),
 'D-ACCOUNTING': (['R-WIDER'], 'No company account/tax/recognition/versioned accounting mapping is inferred from operational source fields or sample money. Separate authorized public profile/independent design required.'),
 'D-LEGAL': (['R-WIDER', 'R-OWNER-CENTRAL-HOLD'], 'Illustrative14% arithmetic is not a legal tax/retention/provider decision; external/legal credentials/regime/approval remain unspecified and NOT_RUN.'),
 'D-CAPACITY': (['R-UI', 'R-NATIVE-PUBLISH', 'R-PLATFORM'], 'Source native bounds are candidate facts only. Exact100000-event RXF-069 schedule retained; no load/resource budget frozen or measured on named production hardware.'),
 'D-OWNER-HANDSON': (['R-OWNER-CENTRAL-HOLD'], 'No owner hands-on approval or local READY claim. Executor identity here is a wiring-role assignment only; it does not resolve the frozen readiness gate.'),
 'D-CENTRAL-HOLD': (['R-OWNER-CENTRAL-HOLD'], 'Central implementation AND verification HELD. No central fake/server/network/build/deploy/traceability import; all mixed local requirements retained.'),
}
assert set(public_assessment) == set(dep_by_id)

gaps = []


def add_gap(id, title, assessment, route_ids, case_ids=None, dependency_ids=None, action_ids=None, resolution=None):
    row = {'id': id, 'title': title, 'classification': 'SOURCE_OR_HARNESS_PREREQUISITE_NOT_EXECUTED_FAILURE',
           'status': 'OPEN_NOT_RUN', 'assessment': assessment, 'route_ids': route_ids,
           'case_ids': case_ids or [], 'dependency_ids': dependency_ids or [], 'action_ids': action_ids or [],
           'required_next_disposition': resolution or 'Lead review/explicit scope authorization and genuine binding. No executor oracle edits, accepting mocks, or source changes under this assignment.',
           'source_references': [ref for rid in route_ids for ref in routes[rid]['source_references']],
           'frozen_action_references': [action_ref(a) for a in (action_ids or [])]}
    gaps.append(row)


all_ids = [c['id'] for c in cases]
native_cases = [c['id'] for c in cases if 'D-NATIVE' in c['dependencies'] or any(a['binding_id'] in ('STAGE', 'NATIVE_PREPARE', 'FILE_BOUNDARY_VARIANT') for a in c['actions'])]
fault_cases = [c['id'] for c in cases if any('R-FAULTS' in action_routes(c,a) for a in c['actions'])]
source_cases = [c['id'] for c in cases if fixture_source_routes(c['fixtures'])]
ui_cases = [c['id'] for c in cases if any('R-UI' in action_routes(c,a) for a in c['actions'])]

add_gap('HG-HARNESS', 'No report-export executable executor/observer yet',
        'This packet maps source boundaries and every frozen item but creates no app harness or evaluator. Every action/substep/assertion remains NOT_RUN; exact future per-checkpoint result collection needs separate review.',
        ['R-OBSERVATION'], all_ids, ['D-PERSISTENCE'])
add_gap('HG-SOURCE', 'Eventual combined source identity not captured here',
        '23de is an immutable historical archive; export-v2 is a separately pinned stage, not assumed integrated/compiled/executed. Root may integrate other reviewed stages concurrently. A future execution needs a new exact combined source manifest/artifact identity.',
        ['R-SERVICE', 'R-GATEWAY-EXPORT'], all_ids)
add_gap('HG-AUTH-CUSTODY', 'Authentic local auth/writer/custody/provisioning missing qualification',
        'Grouped service requires independently qualified protection/key/password/entropy/environment/peers/provisioning/runtime/retirement providers. No safe accepting implementation is invented; actual source fixture setup is still blocked until the legitimate composition is supplied.',
        ['R-PROVISION', 'R-SERVICE'], [x for x in all_ids if x != 'RXF-090'], ['D-PROVISION', 'D-POLICY', 'D-PERSISTENCE'])
add_gap('HG-COMPOSITION', 'Default native launchers are not configured clients/masters',
        'Desktop main and Android PosApplication.clientDependencies default to unconfigured dependencies; Android is client-only. Constructors and launchers are not installed connected application/master proof.',
        ['R-DESKTOP', 'R-ANDROID'], native_cases, ['D-NATIVE', 'D-UI', 'D-TRANSPORT'])
add_gap('HG-NATIVE-IDS', 'Frozen deterministic identities cannot enter candidate native choose',
        'choose creates exportId, receiptId and three original operation IDs with DomainId.random/OperationId.random. Frozen case IDs are qualification inputs, not replaceable with generated values. No supplied-ID native chooser seam was found in captured source. Direct service DTOs accepting IDs do not solve the native/UI seam.',
        ['R-NATIVE-JOURNAL'], native_cases, ['D-PROVISION', 'D-NATIVE'], ['RXF-001.A03', 'RXF-002.A02', 'RXF-018.A01'],
        'Provide separately reviewed exact-ID qualification seam in genuine production/native composition; preserve secure release generation. No DB/receipt rewriting or frozen-ID substitution.')
add_gap('HG-ARABIC-NAME', 'Exact frozen Arabic file name rejected by captured ASCII predicate',
        'F-NATIVE-BYTES.native_destination_fixture.new_name and RXF-001.A02 use تقرير-فرع-A-001.csv. Captured validLocalReportFileName matches ASCII only. This is a source-level incompatibility, not an executed failure; the name cannot be replaced with report.csv. Other exact uses of this fixture name remain affected, but audit-only byte metadata does not require selecting it.',
        ['R-NATIVE-PUBLISH'], ['RXF-001'], ['D-NATIVE', 'D-UI'], ['RXF-001.A02'],
        'Production filename profile/source correction requires independent source review and later genuine execution. A separate lead stage announced during wiring has NOT been read or included; captured export-v2 identity remains unchanged.')
add_gap('HG-LIMIT2', 'Frozen limit2 native-response/UI schedules have no exact candidate input',
        'RXF-042.A01 selects limit2 and A05 supplies three rows for that selection; native receipt/query and gateway fix five rows. RXF-044.A01/A03 demand limit2 VIEW UI pages while baseline UI gateway fixes limit5. Direct read codec can express limit2 but cannot substitute for those native/UI actions.',
        ['R-GATEWAY-EXPORT', 'R-UI'], ['RXF-042', 'RXF-044'], ['D-NATIVE', 'D-UI', 'D-FAULTS'], ['RXF-042.A01', 'RXF-042.A05', 'RXF-044.A01', 'RXF-044.A03'])
add_gap('HG-FAULT-EXPOSURE', 'Internal fault hooks not mapped through real grouped service',
        'No StoreFaultProbe argument on openLocalMasterService/JvmLocalMasterService grouped composition. Source hooks alone cannot drive public-service transaction cuts; exact native/response/policy hooks also need reviewed real coordination. Do not mock success/unavailability or claim internal-kernel run as public service.',
        ['R-FAULTS'], fault_cases, ['D-FAULTS'])
add_gap('HG-FAULT-ORDER', 'Frozen after-aggregate-before-result cut absent in captured transaction order',
        'RXF-023.A03 requests after export aggregate write before result. AtomicMasterStore.persist inserts operation_result at454/AFTER_RESULT455 before aggregate writes458-467/claims469-475. AFTER_EFFECTS is not the requested cut. Keep exact A03 and substeps NOT_RUN; no retagging or expectation amendment.',
        ['R-FAULTS'], ['RXF-023'], ['D-FAULTS', 'D-PERSISTENCE'], ['RXF-023.A03'])
add_gap('HG-SUPERVISOR-AUDIT-CUT', 'Separate real recovery-audit failure binding missing',
        'RXF-092.A06/A07 require actual durable supervisor recovery audit unavailable before commit, then no unlogged disclosure. insertAudit in recoveryPolicy is not one of persist fault points; no real exposed fault adapter yet.',
        ['R-OPERATION-RECOVERY', 'R-FAULTS'], ['RXF-092'], ['D-RECOVERY-AUTH', 'D-PERSISTENCE', 'D-FAULTS'], ['RXF-092.A06', 'RXF-092.A07'])
add_gap('HG-DESKTOP-PLATFORMS', 'Required Windows/macOS native implementation/qualification absent',
        'Captured desktop native bound requires os.name Linux and block-backed ext4/xfs/btrfs/POSIX; required Windows and macOS cannot be satisfied by this path or an unprobed Linux container. Fixed owned native destination and actual chooser/no-overwrite custody still need installed evidence.',
        ['R-DESKTOP', 'R-PLATFORM'], native_cases, ['D-NATIVE', 'D-PLATFORMS'])
add_gap('HG-ANDROID', 'Android API24-26 and genuine installed custody/master requirements',
        'Candidate native bound API27+; API24-26 still required/unimplemented. Requires actual Application/Activity, UID/GID-bound pre-existing framework no_backup parent0700/0771 and actual provider/readback; no parent repair, guessed flags or model directory as acceptance. No qualified Android master service supplied.',
        ['R-ANDROID', 'R-PLATFORM'], native_cases, ['D-NATIVE', 'D-PLATFORMS'])
add_gap('HG-IOS', 'iPhone/iPad native profile and all physical master/client obligations retained',
        'No iOS native profile/destination in captured export enum/implementations; physical iPhone and iPad remain required, including master roles for other clients. No N/A/simulator/Android remap.',
        ['R-PLATFORM'], ['RXF-058', 'RXF-059', 'RXF-064', 'RXF-065', 'RXF-066'], ['D-IOS-PROFILE', 'D-PLATFORMS'])
add_gap('HG-LAN', 'No qualified real admitted LAN binding/pair evidence',
        'Interface, health and same-device endpoint do not supply actual P2pKit peer admission/auth/session/lifetime qualification. Frozen all25 pairs and offline/response-loss schedules remain unexecuted; no loopback/fake RPC/central relay.',
        ['R-TRANSPORT', 'R-PLATFORM'], [c['id'] for c in cases if 'D-TRANSPORT' in c['dependencies']], ['D-TRANSPORT'])
add_gap('HG-SOURCE-FIXTURES', 'Authentic upstream fixture DTO/provider mapping incomplete',
        'Real command families located but fixture setup is not wired. F-PAID/F-COLLECTION/F-RETURN/F-PAGES require real authoritative stock/catalog/pricing/tender/entitlement/physical-recording paths. Unavailable provider defaults and missing original features cannot be made positive with accepting fixtures, seeded report DTOs, or copied expected money.',
        ['R-SOURCE-CASH', 'R-SOURCE-SALES', 'R-SOURCE-RETURN', 'R-SOURCE-CATALOG'], source_cases, ['D-PROVISION', 'D-METRICS'])
add_gap('HG-READBACK', 'Actual independent side-effect/native observation missing',
        'No fresh production read-only connection/process/OS observer or checkpoint ledger exists yet. E90 includes all named business/private/native surfaces; E91 requires actual boundary evidence. Final-state-only comparisons, producer validators or selected table counts cannot stand in for those obligations.',
        ['R-PERSISTENCE', 'R-OBSERVATION', 'R-NATIVE-RECOVERY'], all_ids, ['D-PERSISTENCE'])
add_gap('HG-UI-SEMANTICS', 'Installed UI/accessibility/event automation and public criteria absent',
        'Candidate controller/screen code is located; approved semantics/wording/thresholds, installed automation and deterministic lifecycle/callback collection are not provided. Preserve every locale/Back/gesture/focus/privacy/resource variant.',
        ['R-UI', 'R-PLATFORM'], ui_cases, ['D-UI', 'D-PLATFORMS'])
add_gap('HG-PARALLEL-INTENTS', 'Two intentional pending exports need an exact real UI scheduling path',
        'Candidate controller guards working state, gateway serializes report exports, and native choose refuses same-actor nonterminal receipts. RXF-039 two deliberate exports must remain distinct from duplicate event suppression. No actual permitted overlap/queue path has been mapped; this source concern is not an executed failure.',
        ['R-UI', 'R-GATEWAY-EXPORT', 'R-NATIVE-JOURNAL'], ['RXF-039'], ['D-NATIVE', 'D-UI', 'D-FAULTS'], ['RXF-039.A01', 'RXF-039.A05'])
add_gap('HG-LOCAL-RECOVERY', 'Coherent local export/receipt restore/migration/handover missing qualification',
        'Native retained plaintext spools/snapshot bounds/unknown tails are not encryption, repair, rollback-proof completeness or backup/restore evidence. Actual local coherent workflows and custody must retain original results without assuming delivered-file copy or automatic redelivery.',
        ['R-LOCAL-RECOVERY', 'R-NATIVE-RECOVERY'], [c['id'] for c in cases if 'D-RECOVERY' in c['dependencies']], ['D-RECOVERY'])
add_gap('HG-WIDER', 'Wider LOCAL reports/source profiles remain substantive work',
        'RXF-071..080 and original141 retain broader local source/period/whole-report/cost/purchasing/kitchen/accounting obligations. Do not call absence success or central-only waiver. All exact frozen F-WIDER financial values retained, not rebound to five-section metrics.',
        ['R-WIDER'], [f'RXF-{n:03}' for n in range(71,81)], ['D-WIDER-PROFILES', 'D-TIMEZONE', 'D-ACCOUNTING', 'D-LEGAL'])
add_gap('HG-CAPACITY', 'Exact100000-event retention schedule has no measured hardware profile',
        'RXF-069 cycle count and original three accepted identities/revision2 are retained. No shortened workload, guessed memory budget or deletion of separate rejection/recovery evidence to fake boundedness.',
        ['R-UI', 'R-NATIVE-PUBLISH', 'R-PLATFORM'], ['RXF-069'], ['D-CAPACITY', 'D-FAULTS'], ['RXF-069.A02'])
add_gap('HG-HOLD', 'Owner approval and central implementation/verification hold',
        'LOCAL ONLY; no owner hands-on approval, no full local complete/READY/accepted case/scenario, central implementation AND verification remain HELD. Metadata preservation does not authorize a build, execution, import, network or release.',
        ['R-OWNER-CENTRAL-HOLD'], all_ids, ['D-OWNER-HANDSON', 'D-CENTRAL-HOLD'])

case_notes = [
 'Genuine installed full flow; preserve Arabic filename, original IDs, fresh cut and independent destination readback. Native-ID/name/public CSV and platform gaps prevent E2E claims.',
 'Atomic audit/result/outbox comparison needs actual grouped Room service, protected client staging, real native write and reopened observers; not only mutation-handler output.',
 'Each five-section fixture resets independently; authentic source commands and independent metric/CSV profiles remain prerequisites.',
 'All20 grant-truth-table actions and fixed per-row IDs retained. Actual local activation and fresh VIEW/EXPORT transactions, not disabled-menu observations.',
 'Every named principal and all five direct boundaries retained; actual current identity/admission/scope, not invented unauthorized endpoints or fake denial values.',
 'NEW Finish/dedicated export-ID READ remain current-EXPORT; exact recorded retry has v1.1 historical recovery rights. Genuine cancellation input is not silently removed.',
 'Preserve malformed approval/identity claims and cross-actor adoption attempts on actual boundary; request shape/typed error profile unresolved.',
 'Metadata projection/error/UI recovery privacy requires actual serialization and allowlist checks; no file-authorization inference from metadata.',
 'Exact after-Begin/before-read activation barrier required; denied data read and genuine prepublication cancellation cannot be collapsed into a fake unavailable result.',
 'Genuine saved file before revoked Finish must remain distinguishable from audit acknowledgement; reopen/receipt/file evidence required.',
 'Both serial policy/read orders with independent reset retained; real deterministic barriers, not sleeps or assumed post-read remote revocation atomicity.',
 'Original actor/native spool then new actor and old callback require real current native/connection lifetime; cannot relabel receipt ownership.',
 'C1 to C2 same-actor replacement is not permission transfer; real authenticated connection lifetimes and old callback delivery remain required.',
 'Every lock/expiry/disable/master-loss pre-disclosure variant retained separately with real fault/identity events.',
 'Chooser cancellation before selection must be observed without durable command/file effects and through real client restart, not a fake Cancelled return.',
 'Preserve local/provider/raw-URI/malformed destination variants and no-choice path; never connect a cloud provider to simulate a forbidden route.',
 'Existing sentinel and create-exclusive name race need actual selected isolated destination plus deterministic independent process, not a boolean file-exists stub.',
 'Exact Begin replay uses original IDs after real master+client restart. Full F-PAID fixture and genuine protected staging/custody still required.',
 'Each changed-body attempt independently starts from original Begin and retains same operation identity; canonical body/error framing requires public mapping.',
 'Same ExportId under distinct operations has exact inputs; public duplicate outcome choice remains explicitly open, and F-PAID is not omitted.',
 'Smallest proposed four-action actual-service schedule: Begin, wrong-receipt Finish, nonexistent-export Finish, original metadata read. No positive native publication required by these actions; E90/E91/full platforms remain.',
 'Lost Begin response must be recovered before fresh read/native work; genuine response fault and original staged operation/body retained.',
 'All precommit cuts retained; A03 aggregate-before-result conflicts with captured write order and cannot be relabelled. Public grouped service probe is absent.',
 'Actual master process kill after commit/before response plus original result/readback after reopen; orderly close or internal kernel probe is insufficient.',
 'Real client kill immediately after recovered Begin, no read/disclosure yet, then fresh auth and original pending native journal observation.',
 'Private spooled bytes after client kill do not prove delivered file. Preserve no republish and independent native identity evidence.',
 'Uncertain native write is neither success nor inferred absence; exact syscall/receipt/client restart boundaries need native harness.',
 'Actual saved file then crash before Finish requires separate file and pending-audit evidence; never redeliver on recovery.',
 'Finish committed/reply lost must recover original terminal result after restart, not latest aggregate or new native file.',
 'Real Finish storage failure cannot erase delivered file; actual fault removal/readback and truthful UI remain mandatory.',
 'Genuine cancellation before native publication is required; missing destination is not proof no disclosure occurred.',
 'UNKNOWN(null) continuation requires independently recovered actual original publication and exact single accepted transition, not equal private spool.',
 'UNKNOWN named metadata permits only exact original source/digest/size continuation; public digest and native proof remain prerequisites.',
 'Metadata mutation variants preserve exact frozen fields/IDs independently. Production commands, not row seeding; no implementation-derived digest oracle.',
 'Not a native-free substitute: A02 explicitly requires genuine unavailable/missing destination and truthful uncertainty/UI before invalid transitions.',
 'Both terminal states and every subsequent outcome/replay variant retained; old exact result is not refreshed to current state.',
 'All simultaneous/ordered Begin schedules and resets retained; actual public-service barrier required, not sequential calls disguised as concurrency.',
 'Each competing Finish order retained; duplicate recovered-PUBLISHED continuation explicitly needs genuine original native file.',
 'Two deliberate user-confirmed exports and duplicate taps are different frozen schedules; candidate serialization/unresolved-export guards need exact actual UI binding.',
 'All six exact byte blobs and remaining Finish variants retained; caller-native IO boundaries are not CSV encoder golden tests.',
 'Retain VIEW R0, Begin, explicit real source command, fresh outer R_SOURCE and Finish; no forced numeric global revision increment or audit/epoch substitution.',
 'Exact selected after/limit2 and every forged-response/lifetime variant retained; fixed-five candidate UI/native flow is not an exact binder.',
 'All five ascending durable-ID page sequences including after-last/empty and independent fixtures retained; no insertion-order or accumulated-totals oracle.',
 'Exact limit2 UI paging plus audit-caused revision change/restart retained. Candidate UI fixed-five path cannot be substituted.',
 'Empty/after-last page metadata and encoding require real page responses and independent CSV profile; no fake zero documents.',
 'Real source setup/change plus immutable paid component tax/discount oracles; source metric names and activated policy wiring remain open.',
 'Real unknown attempt and covered-before-finalize collection states remain distinct from paid sale/stock/cash; no guessed missing fulfilled-source capability.',
 'Real paid entitlement/accepted return/refund inputs and current-price difference retained; authentic provider/quarantine setup not fabricated.',
 'Cash closing cut, safe departure/ack and external tender separation require true source ledgers; do not replace frozen metrics with current post-disposition fields.',
 'Full audit state matrix and whole side-effect observation required; source registries do not manufacture authentic business baselines.',
 'All-granted actor still sees only closed public projection; sentinel and allowlist checks across actual exposed routes/CSV/UI, no guessed negative endpoints.',
 'Every named durable source corruption/missing/mismatch independently faults real synthetic evidence; no fabricated unavailable handler or default money.',
 'Actual WAN-absent local connectivity and disconnected client path; no stale cache export or fake local network as positive proof.',
 'Same-device and real admitted P2pKit RPC each exercise same frozen boundaries; interface equality is not transport qualification.',
 'Actual Android phone/tablet API/provider/custody/lifecycle; API24-26 missing, API27+ source is not installed evidence.',
 'Required installed Windows native/service-UI separation not supported by captured Linux-only desktop bridge.',
 'Required installed macOS native permissions/receipt path not supported by captured Linux-only desktop bridge.',
 'Physical iPhone native profile plus all master/client roles remain required; no enum remap/simulator substitution.',
 'Physical iPad distinct native/multitasking/accessibility and master/client roles remain required, not covered by iPhone.',
 'All process kill and actual device/power shutdown cuts remain distinct real durability experiments; no source or JVM-only qualification.',
 'Real mixed audit/native states then supported coherent LOCAL backup/restore; no live DB copy, bearer resurrection or assumed native file replication.',
 'Supported upgrade/migration/downgrade/custody obligations preserve unresolved original identities; no destructive reset workaround.',
 'Each original-receipt/destination/device/content tamper variant retained; equal substitute file does not recover publication.',
 'All Arabic RTL/English LTR/source-cut/native-status variants require actual installed UI and iOS profile where specified.',
 'Touch/keyboard/focus/assistive/native chooser exact variants require approved accessibility criteria and actual required devices.',
 'Back/Escape/predictive Back/iOS gestures retain pending/disclosure meaning and one intent; separate platform/lifecycle binding needed.',
 'Exact stale callback/recomposition/rapid input schedules, no hidden second export; actual bounded event harness missing.',
 'Private fields absent from actual errors/notifications/app switcher/diagnostics; no secret external sharing, allowlist plus sentinels required.',
 'Exact100000-event cycle, original three accepted operations and immutable historical replies retained; no shortened workload or deletion of protected rejection evidence.',
 'Every audit/native status combination requires actual UI and genuine native evidence; PUBLISHED is not master filesystem proof.',
 'Wider local report inventory and UI gates remain, not five-page or missing-as-pass substitution.',
 'Actual period/shift/calendar/same-cut whole reports and frozen posting/timezone examples remain; missing posting index not replaced by session date.',
 'Tender/terminal/unpaid-later collection reconciliation remains wider authentic source/profile work; no new sale/stock issue for later collection.',
 'Quantity/expiry/valuation/cost-grant separation remains wider local obligation with frozen values, not inferred from current five pages.',
 'Purchasing/payables/advances/claims/freight report sources/profile missing; every F-WIDER amount retained without invented ledger mapping.',
 'Kitchen timing/waste/remake and fulfilled-unpaid distinctions remain real local source/report obligations; no paid-document substitute.',
 'Adjustment/exchange/deposit categories preserve frozen amounts and no customer-balance invention; accounting profile still open.',
 'Local accounting source-range/versioned export remains required; legal/external/central variants held, no guessed recognition or account labels.',
 'Own/branch/selected-branch/company sensitivity scopes retained; only actually exposed published routes can be tested, central variants held.',
 'Local freshness/pending atomic activation/incomplete totals remain truthful; absent wider profile is not complete company totals or central waiver.',
 'Every numeric/shape malformed variant retained; public encoding/digest/error framing unresolved, no construction exception as public-boundary result.',
 'Exact native permission/storage failure at real disclosure boundary, including post-save truthfulness; no simulated success/unavailable port.',
 'Actual unknown native state then restart/revoked or expired identity; no automatic republish/inspection authority from retained receipt.',
 'Explicit audit-only PUBLISHED attestation setup is allowed by A01; native/UI absence is still real evidence and no delivered-file claim. D-DIGEST/ERRORS remain.',
 'Approved LOCAL epoch change/recovery must retain original result and source cut; host ports or raw DB reopen do not prove handover authority.',
 'All query/command/read caps and valid/malformed body variants retained; no arbitrary padding or source-derived byte golden.',
 'Every cancelled/lost transport call cut is uncertainty about operation/native completion; original lookup and no new IDs retained.',
 'NotFound while earlier handler remains live requires true barrier and original later commit; never fork or infer definitive no-result from response loss.',
 'After explicit grant restoration, recover/resubmit only original Finish if conclusively unrecorded; saved file is not redelivered or relabelled.',
 'Documentary local review/owner gate, not central release or full READY. No owner approval or execution recorded.',
 'v1.1 original enabled actor historical recovery under G00 preserved; genuine cancellation setup and current denied NEW/read routes retained.',
 'v1.1 scoped supervisor immutable metadata-only recovery plus durable recovery audit; A06/A07 actual audit failure is a separate required binding.',
 'Every explicit recovery deny/disabled/stale/wrong-scope/admission principal and exact replay variant preserved under authentic current auth.',
 'Old UNKNOWN metadata may recover but equal private spool grants no fresh read/Finish/publication; no native write/open/send authority from acknowledgement.',
 'Both conclusive Begin-unrecorded and Finish-unrecorded-after-genuine-save variants retained; current EXPORT absence denies NEW work even with staged IDs/recovery grant.'
]
assert len(case_notes) == 95


def case_gap_ids(cid):
    return [g['id'] for g in gaps if cid in g['case_ids']]


header = {
 'created_utc': NOW, 'scope': 'LOCAL_ONLY', 'executor': '/root/qa_auth', 'designer': '/root/qa_export_fresh',
 'status': STATUS, 'phase': 'SOURCE_AWARE_EXECUTOR_WIRING_PLANNING_ONLY',
 'freeze_manifest_sha256': FREEZE, 'design_version': freeze['version'],
 'baseline_source_manifest_sha256': BASELINE,
 'eventual_tested_combined_source_manifest': None,
 'candidate_export_stage': str(STAGE), 'candidate_stage_source_manifest_sha256': stage_by_rel['source-manifest.json']['sha256'],
 'candidate_source_is_integration_or_execution_evidence': False,
 'application_execution_count': 0, 'assertion_evaluation_count': 0, 'complete_case_pass_count': 0,
 'complete_original_scenario_pass_count': 0, 'coverage_import': 'NONE', 'central': CENTRAL,
 'frozen_copy_rule': 'All frozen_* JSON objects are exact value copies under original file SHA-256 + JSON pointer; no input, expected result, action order, variant, assertion, status or attribution inside them is modified.',
}

route_doc = dict(header, schema='report-export-executor-route-catalog/v1', routes=list(routes.values()))
binding_records = []
for i,b in enumerate(bindings):
    binding_records.append({'binding_id': b['id'], 'frozen_reference': frozen_ref('bindings.json', f'/public_bindings/{i}', b),
                            'frozen_binding': b, **binding_routes[b['id']], 'status': STATUS,
                            'runnable_executor_binding': None, 'mapped_action_ids': b['action_ids'],
                            'binding_readiness': 'CANDIDATE_SOURCE_FAMILY_OR_EXPLICIT_UNAVAILABLE_PREREQUISITE_ONLY'})

action_records = []
substep_records = []
assertion_records = []
case_records = []
for ci,c in enumerate(cases):
    route_ids = set(['R-OBSERVATION'])
    for ai,a in enumerate(c['actions']):
        ei, explicit = explicit_by_id[a['id']]
        assert explicit['case_id'] == c['id'] and explicit['binding_id'] == a['binding_id']
        assert explicit['substep_ids'] == [s['id'] for s in a['explicit_substeps']]
        aroutes = action_routes(c,a)
        route_ids.update(aroutes)
        action_records.append({'case_id': c['id'], 'action_id': a['id'], 'binding_id': a['binding_id'],
            'frozen_reference': frozen_ref('cases.json', f'/cases/{ci}/actions/{ai}', a), 'frozen_action': a,
            'frozen_explicit_action_map_reference': frozen_ref('bindings.json', f'/explicit_action_map/{ei}', explicit),
            'frozen_explicit_action_map': explicit, 'case_context_reference': case_ref(c['id']),
            'candidate_route_ids': aroutes, 'candidate_route_selection_is_not_app_execution': True,
            'mapping_note': binding_routes[a['binding_id']]['wiring_note'],
            'unresolved_frozen_dependency_ids': c['dependencies'], 'executor_gap_ids': case_gap_ids(c['id']),
            'status': STATUS, 'observed_result': None, 'evidence': None,
            'runnable_executor_binding': None,
            'checkpoint_policy': 'Retain this action and each substep observation immutably; do not overwrite with later state or evaluate all assertions after every action.'})
        for si,s in enumerate(a['explicit_substeps']):
            substep_records.append({'case_id': c['id'], 'action_id': a['id'], 'substep_id': s['id'],
                'frozen_reference': frozen_ref('cases.json', f'/cases/{ci}/actions/{ai}/explicit_substeps/{si}', s),
                'frozen_substep': s, 'parent_action_reference': action_ref(a['id']),
                'candidate_route_ids': aroutes, 'status': STATUS, 'observed_result': None, 'evidence': None,
                'wiring_gate': 'Parent exact inputs/schedule and this explicit step are both mandatory; no collapse/skip or inferred alternate ordering.'})
    for ei,e in enumerate(c['assertions']):
        assert all(aid in action_by_id and action_by_id[aid][0]['id'] == c['id'] for aid in e['observation_action_ids'])
        checkpoints = [{'action_id': aid, 'frozen_action_reference': action_ref(aid),
                        'required_substep_ids': [s['id'] for s in action_by_id[aid][1]['explicit_substeps']]} for aid in e['observation_action_ids']]
        assertion_records.append({'case_id': c['id'], 'assertion_id': e['id'],
            'frozen_reference': frozen_ref('cases.json', f'/cases/{ci}/assertions/{ei}', e), 'frozen_assertion': e,
            'observation_checkpoints': checkpoints, 'status': STATUS, 'observed_result': None, 'evaluation': None, 'evidence': None,
            'unresolved_frozen_dependency_ids': c['dependencies'], 'executor_gap_ids': case_gap_ids(c['id']),
            'binding_rule': 'Use the frozen evaluation_rule and expected value unchanged after its full schedule; named before/after/variant states refer to their own immutable checkpoints. Source-derived actual DTOs are never expected oracles.',
            'partial_rule': 'Any unobserved field, dependency, checkpoint, layer/platform/network variant remains NOT_RUN/PARTIAL in a future separately reviewed run; no full assertion/case/scenario credit from a component slice.'})
    if c['id'] != 'RXF-090':
        route_ids.update(['R-SERVICE', 'R-PROVISION', 'R-PERSISTENCE'])
    route_ids.update(fixture_source_routes(c['fixtures']))
    case_records.append({'case_id': c['id'], 'frozen_reference': case_ref(c['id']), 'frozen_case': c,
        'executor_assessment_not_oracle': case_notes[ci], 'candidate_route_ids': sorted(route_ids),
        'unresolved_frozen_dependency_ids': c['dependencies'], 'executor_gap_ids': case_gap_ids(c['id']),
        'mapped_action_ids': [a['id'] for a in c['actions']],
        'mapped_substep_ids': [s['id'] for a in c['actions'] for s in a['explicit_substeps']],
        'mapped_assertion_ids': [e['id'] for e in c['assertions']],
        'status': STATUS, 'observed_result': None, 'runnable_executor_binding': None,
        'source_case_or_scenario_pass': False,
        'platform_retention': 'Exact frozen case profile/networks plus all original roles/pairs retained in OBLIGATION-RETENTION.json; no selected source platform waives the others.'})

fixture_plans = {
 'F-IDENT': (['R-PROVISION', 'R-POLICY'], 'All tenant/account/device/session/drawer/supervisor IDs/grant combinations remain exact. Generate secret material only in separately authorized execution; authentic protected enrollment/admission and controlled qualification clock, not raw authority-table seeding.'),
 'F-CASH': (['R-SOURCE-CASH', 'R-SOURCE-SALES'], 'Actual drawer/custodian/safe/open/non-sale/collection/closing/drop/receive commands as frozen. Keep immutable closing-cut metrics separate from current disposition and exact minor-unit expectations.'),
 'F-COLLECTION': (['R-SOURCE-SALES', 'R-SOURCE-CATALOG'], 'Actual fulfilled order/unknown external attempt/applied collection/covered-before-finalize source path; original attempt, no repeated real charge. Missing fulfilled/physical-capacity feature is an open source prerequisite.'),
 'F-PAID': (['R-SOURCE-SALES', 'R-SOURCE-CATALOG'], 'Actual catalog/pricing/tax/discount/charges/stock/order/collection/finalization at frozen document IDs. No seeded paid rows, positive quote DTOs or invented money; explicit illustrative14% is not legal policy.'),
 'F-RETURN': (['R-SOURCE-RETURN', 'R-SOURCE-SALES', 'R-SOURCE-CATALOG'], 'Actual same-branch paid entitlement and original component/tender allocations; actual accepted return/quarantine/refund commands, not current-price/expected-answer provider substitutes.'),
 'F-SAFE': (['R-SOURCE-CASH'], 'Actual safe transfer departure and acknowledgement preserve one cash movement, zero invented sale/expense; fresh source observations before/after acknowledgement.'),
 'F-PAGES': (['R-SOURCE-CASH', 'R-SOURCE-SALES', 'R-SOURCE-RETURN', 'R-SOURCE-CATALOG'], 'Create seven valid durable documents per each section in frozen shuffled creation order, through actual commands with separate required identities. Exact explicit expected row IDs/amounts/pages preserved; no projection seeding or arbitrary ID rewrite.'),
 'F-CUT': (['R-REPORT-READ', 'R-EXPORT-COMMAND', 'R-PERSISTENCE'], 'Capture actual R0/R_BEGIN/R_SOURCE/R_FINISH at exact frozen action cuts and control qualification clock. Retain strict order/exact equality; illustrative+1 example is not enforced global step, and no raw DB counter seeding.'),
 'F-NATIVE-BYTES': (['R-NATIVE-JOURNAL', 'R-NATIVE-PUBLISH', 'R-NATIVE-RECOVERY', 'R-EXPORT-COMMAND'], 'Exact byte strings/constructions/counts/hashes retained as caller-native IO/audit metadata inputs. They are NOT report CSV encoder outputs. Real chooser/current owner/destination receipt needed when specified; audit-only actions do not acquire fictitious file evidence.'),
 'F-LEAK': (['R-OBSERVATION', 'R-PROVISION', 'R-SOURCE-SALES'], 'Put exact sentinels into legitimate actual upstream private/source-only fields through authorized setup; inspect closed field allowlists as well as sentinels, wrong-scope rows, UI/errors/logs. Do not disclose externally.'),
 'F-WIDER': (['R-WIDER'], 'Retain all explicit calendar/payable/valuation/freight/kitchen/exchange/deposit inputs and independent expected numbers. Authentic future source/report/profile needed; no invented account/legal/recognition mapping.')
}
assert set(fixture_plans) == set(fixture_by_id)
fixture_records = [{'fixture_id': f['id'], 'frozen_reference': frozen_ref('fixtures.json', f'/fixtures/{i}', f),
                    'frozen_fixture': f, 'candidate_route_ids': fixture_plans[f['id']][0],
                    'wiring_plan_not_oracle': fixture_plans[f['id']][1],
                    'used_by_case_ids': [c['id'] for c in cases if f['id'] in c['fixtures']],
                    'status': STATUS, 'actual_setup_evidence': None, 'runnable_setup_binding': None}
                   for i,f in enumerate(fixtures)]
dependency_records = [{'dependency_id': d['id'], 'frozen_reference': frozen_ref('dependencies.json', f'/dependencies/{i}', d),
                       'frozen_dependency': d, 'preserved_frozen_status': d['status'],
                       'candidate_route_ids': public_assessment[d['id']][0],
                       'executor_assessment_not_public_oracle': public_assessment[d['id']][1],
                       'resolved_by_this_packet': False,
                       'resolution_authority': 'Only authorized behavior-only/public contract or genuine qualification binding. Any new/changed input/expected outcome requires independent version and lead freeze; executor cannot amend.'}
                      for i,d in enumerate(deps)]

obligations = dict(header, schema='report-export-obligation-retention/v1',
    original141_reference=frozen_ref('original141-linkage.json', '', original_doc), frozen_original141=original_doc,
    engineering_gates_reference=frozen_ref('engineering-gates.json', '', gates_doc), frozen_engineering_gates=gates_doc,
    platform_pairs_reference=frozen_ref('bindings.json', '/required_master_client_pairs', bindings_doc['required_master_client_pairs']),
    frozen_required_master_client_pairs=bindings_doc['required_master_client_pairs'],
    frozen_platform_profiles=bindings_doc['platform_profiles'],
    frozen_resolution_rules=bindings_doc['resolution_rules'], frozen_argument_partition=bindings_doc['argument_partition'],
    frozen_execution_record_template=bindings_doc['execution_record_template'],
    no_traceability_import=True, no_platform_waiver=True,
    original141_or_gate_completion_count=0)

next_case = case_by_id['RXF-021']
next_set = dict(header, schema='report-export-next-real-service-set-proposal/v1',
    proposal_status='CONDITIONAL_NOT_AUTHORIZED_NOT_RUNNABLE',
    selected_case_id='RXF-021', frozen_case_reference=case_ref('RXF-021'),
    exact_frozen_case=next_case,
    ordered_action_ids=[a['id'] for a in next_case['actions']],
    assertion_ids=[e['id'] for e in next_case['assertions']],
    rationale='Small substantive identity/ownership-preservation service schedule with two rejected Finish mutations and real fresh metadata/durable evidence. These four actions do not require a positive report read/CSV/native publication; no source money is invented and no valid file save is faked.',
    concrete_route_plan=[
        {'action_id': 'RXF-021.A01', 'routes': ['R-EXPORT-COMMAND', 'R-SERVICE'], 'call_mapping': 'Exact Begin DTO and original $begin through LocalSalesService.execute/LocalMasterEndpoint.execute; durably retain original body/identity before dispatch.'},
        {'action_id': 'RXF-021.A02', 'routes': ['R-EXPORT-COMMAND', 'R-SERVICE'], 'call_mapping': 'Exact wrong-receipt CANCELLED(null) Finish under $finish1, without asserting a genuine successful cancellation/file; observe typed public refusal and unchanged original state.'},
        {'action_id': 'RXF-021.A03', 'routes': ['R-EXPORT-COMMAND', 'R-SERVICE'], 'call_mapping': 'Exact nonexistent $other_export UNKNOWN(null) Finish under $other_finish with original receipt; retain distinct attempted operation and no adopted/new export evidence.'},
        {'action_id': 'RXF-021.A04', 'routes': ['R-EXPORT-READ', 'R-PERSISTENCE'], 'call_mapping': 'Actual currently authorized original export-ID read plus independent fresh durable observations of original aggregate/owner/operations and wider side-effect baseline.'},
    ],
    not_a_new_oracle='The exact cloned frozen case including F-IDENT/F-NATIVE-BYTES, all preconditions, E01/E02/E90/E91, platforms/networks and observations remains authoritative. No assertion is weakened or skipped by this proposal.',
    prerequisites=[
        'Explicit lead disposition/authorization for a new executor and later one coordinated heavy slot; this packet authorizes neither.',
        'Authorized behavior-only D-ERRORS exact public typed-refusal mapping; source NATIVE_RECEIPT_MISMATCH and NOT_FOUND are candidate names only, never self-authorizing expected outputs.',
        'Authentic F-IDENT qualification provisioning/current auth, real installed authority/writer/key/peer/custody/retirement and legitimate frozen IDs/clock. No accepting providers or raw protected DB setup.',
        'Reviewed durable original staging binding for this direct service slice; do not substitute a test file or patch native IDs and then claim native journal acceptance.',
        'Exact future combined source/registry/actual Room driver/configuration and reviewed read-only fresh connection/process observer.',
        'All four action checkpoints plus full side-effect/disclosure/call evidence; absence of a positive save is not evidence that all native/platform assertions were met.',
    ],
    not_required_by_these_four_action_bodies=['Positive CSV byte-golden execution', 'Positive native file save', 'Authentic F-PAID financial fixture (not listed for RXF-021)'],
    no_waiver='No complete case/platform/original-scenario PASS from this proposed service slice; residual E90/E91/native/platform/network variants remain explicitly NOT_RUN/PARTIAL unless actually observed in separately reviewed execution.',
    proposed_run_command=None, proposed_build_command=None, produced_app_harness=None,
    follow_on_sets=[
        {'case_id': 'RXF-020', 'reason': 'Next unique export identity schedule after D-ERRORS duplicate disposition and full authentic F-PAID setup; do not drop listed fixture.'},
        {'case_id': 'RXF-018', 'reason': 'Actual master/client restart + exact replay after protected original staging/native-ID/custody binding; not an in-process replay substitute.'},
        {'case_id': 'RXF-004', 'reason': 'All20 grant truth-table actions after actual prepared policy activation and F-PAID source; not smaller than21.'},
        {'case_id': 'RXF-084', 'reason': 'A01 explicitly permits audit-only PUBLISHED attestation without delivered destination; D-DIGEST/ERRORS and actual UI/native-unavailable meaning remain.'},
    ],
    rejected_shortcuts=[
        'RXF-035 is not native-free: A02 genuinely unavailable/missing destination and UI meaning are explicit.',
        'RXF-091 includes genuine native cancellation; do not replace its setup with invented CANCELLED proof.',
        'RXF-092 includes actual supervisor recovery-audit storage failure; a successful lookup alone is not the case.',
        'RXF-023.A03 cannot be mapped to AFTER_EFFECTS in result-first captured order.',
        'No fixed-limit5 UI substitution for RXF-042/044 limit2; no ASCII filename or generated-ID substitution.'
    ])

write_json('ROUTE-CATALOG.json', route_doc)
write_json('BINDING-MAP.json', dict(header, schema='report-export-binding-map/v1', count=len(binding_records), bindings=binding_records))
write_json('CASE-MAP.json', dict(header, schema='report-export-case-map/v1', count=len(case_records), cases=case_records))
write_json('ACTION-MAP.json', dict(header, schema='report-export-action-map/v1', count=len(action_records), actions=action_records))
write_json('SUBSTEP-MAP.json', dict(header, schema='report-export-substep-map/v1', count=len(substep_records), substeps=substep_records))
write_json('ASSERTION-MAP.json', dict(header, schema='report-export-assertion-map/v1', count=len(assertion_records), assertions=assertion_records))
write_json('FIXTURE-MAP.json', dict(header, schema='report-export-fixture-map/v1', count=len(fixture_records), fixtures=fixture_records))
write_json('PUBLIC-CONTRACT-GAPS.json', dict(header, schema='report-export-public-contract-gap-ledger/v1', count=len(dependency_records), dependencies=dependency_records))
write_json('EXECUTOR-GAPS.json', dict(header, schema='report-export-executor-gap-ledger/v1', count=len(gaps), gaps=gaps))
write_json('OBLIGATION-RETENTION.json', obligations)
write_json('NEXT-EXECUTION-SET.json', next_set)

write_text('README.md', '''# report-export-fresh-v1 — source-aware executor wiring only

**NOT_RUN / LOCAL ONLY / no build, app execution, evaluator or acceptance.**

Frozen design `report-export-fresh-v1.1-amendment-1`, freeze SHA-256
`5229c64b140b9c93a76d4c1c06109b5ab06af2492ec98657b7548f937250c5fc`.
Designer `/root/qa_export_fresh`; executor `/root/qa_auth` (neither export designer
nor implementer). Source awareness was recorded before this assignment's source
reads; no fresh-source-blind claim.

## What is mapped

- All **95 cases,450 actions,803 explicit substeps,453 assertions,76 bindings,
  11 fixtures,24 open/held dependencies**. Every frozen JSON object, input,
  expectation, action/variant order, observation link and status is retained.
- All **141 original scenarios,79 engineering gates,25 master/client pairs**
  retained. Nothing imported into accepted traceability. Zero passes.
- `ROUTE-CATALOG.json`: concrete real grouped service/auth/Room/command/read/
  historical recovery and candidate gateway/native/UI source anchors.
- `CASE/ACTION/SUBSTEP/ASSERTION/BINDING/FIXTURE-MAP.json`: exact frozen file
  SHA-256 + JSON pointers + unchanged value copies; no runnable executor binding.
- `PUBLIC-CONTRACT-GAPS.json`: all24 frozen dependencies preserved, with
  source-aware assessments separately labelled; no dependency closed by code.
- `EXECUTOR-GAPS.json`: actual harness/profile/input incompatibilities.
- `OBLIGATION-RETENTION.json`: original full obligations and binding rules.
- `SOURCE-READS.json` / `SOURCE-ANCHORS.json`: distinguish opaque pinning from
  selected production text reads. Source observations are never new oracles.
- `METADATA-VALIDATION.json`: preservation/integrity only, not application tests.

## Source identity is NOT a future runnable composition

Historical immutable archived production manifest:
`23deba3603dca1ccba3007d3ae0603ff35cd68eff53c9ee5954be9863d37d9eb`.
48 selected baseline production files pinned.127 export-v2 stage members pinned,
including opaque archived/provenance inputs; only selected source anchors reviewed.
Candidate stage: `APP/.workspace/next-cut/local-branch-report-export-v2/`, source
manifest `1157b31e97fe4273ec9db22c9934c271bf0d6441674d4abf087e151b2e631ede`.

These two captures are **not** a combined tested source. Concurrent lead
integration may change live production; recapture/review the exact future combined
source before any build/run. No source, frozen design, existing execution packet,
root evaluator or shared traceability was changed by this work.

## Concrete blockers (not executed failures)

1. Captured native filename predicate rejects frozen `تقرير-فرع-A-001.csv`.
   A newly announced separate lead Unicode stage is outside this packet and has
   not yet been read. Do not substitute ASCII or claim the gap resolved.
2. Native `choose` generates export/receipt/three operation IDs internally; no
   exact frozen qualification-ID seam. No receipt/DB rewriting or identity remap.
3. RXF-042/RXF-044 demand limit2; captured native/UI selection fixes limit5.
   A direct codec call does not substitute for the frozen native/UI action.
4. RXF-023.A03 demands after-aggregate-before-result; captured kernel persists
   result first. No relabelled AFTER_EFFECTS. Grouped real service also exposes no
   internal StoreFaultProbe; supervisor recovery-audit failure is a separate cut.
5. Native desktop is Linux-only/block-backed ext4/xfs/btrfs/POSIX. Required
   Windows/macOS are not supported here. Android native API27+, API24-26 missing;
   genuine Application/Activity/no_backup custody required. iPhone/iPad profile
   and physical/master/client obligations remain required.
6. Real auth/provisioning/writer/key/peer/custody/retirement, connected installed
   composition, real admitted LAN pairs, actual native/OS readback, genuine
   financial fixture providers, deterministic lifecycle/fault harness and public
   CSV/metrics/digest/wire/error/UI profiles remain prerequisites. Ports/defaults
   are not accepting providers. Default launchers are unconfigured.
7. All wider LOCAL report/source/accounting/calendar/backup/restore obligations
   remain; five pages cannot replace them. Native retained plaintext spools and
   hash-linked unknown tails are not encryption/rollback/repair qualification.

## Smallest conditional next real-service set

`NEXT-EXECUTION-SET.json` proposes **RXF-021's exact four actions**: Begin,
wrong-receipt Finish, nonexistent-export Finish, original metadata read. It
exercises real current authorization/registered mutation/read/Room persistence
without inventing a positive CSV/native save. Exact fixtures and E01/E02/E90/E91
stay intact; a service slice is not a full case/platform/scenario PASS.

First require authorized public typed-error mapping, authentic synthetic
provisioning/custody/providers, reviewed durable staging + independent observers,
the exact future combined source and separate lead executor/one-heavy-slot
authorization. **No runnable harness/build/run command exists in this packet.**
RXF-035 is not native-free;091 requires genuine cancellation;092 requires actual
supervisor-audit storage fault. No such setup may be silently removed.

## Hold

Central **implementation and verification** remain HELD until owner hands-on
local testing and explicit approval. No network, dependencies, Git, deployment,
publication, central fake, real business/payment data or acceptance import.
Lead handles notifications; this local metadata packet contains no secrets.

`PACKET-MANIFEST.json` seals all non-seal members; `SHA256SUMS` also covers the
packet manifest (not itself). Files0444/directory0555. These modes are local
preservation conventions, not an OS security/isolation claim.
''')

matrix = ['case_id\tactions\tsubsteps\tassertions\tstatus\tcandidate_routes\tfrozen_dependencies\texecutor_gaps']
for c,r in zip(cases,case_records):
    matrix.append('\t'.join([c['id'], str(len(c['actions'])), str(sum(len(a['explicit_substeps']) for a in c['actions'])),
        str(len(c['assertions'])), STATUS, ','.join(r['candidate_route_ids']), ','.join(c['dependencies']), ','.join(r['executor_gap_ids'])]))
write_text('CASE-ROUTE-MATRIX.tsv', '\n'.join(matrix)+'\n')

# Preserve exact read anchors used by the route ledger; this is a source excerpt
# inventory, not a test oracle, code execution, or full semantic source review.
anchor_rows = []
for path, row in sorted(selected_sources.items()):
    lines = read_bytes(path, 'Production source excerpt inventory for already selected wiring anchors.').decode('utf-8').splitlines()
    anchor_rows.append({'absolute_path': path, 'sha256': row['pin']['sha256'], 'source_kind': row['kind'],
        'inspection': 'Only selected signature/body anchors; no comprehensive semantic review claimed.',
        'anchors': [{'line_start': lo, 'line_end': hi, 'text': '\n'.join(lines[lo-1:hi])+'\n'} for lo,hi in sorted(row['ranges'])]})
write_json('SOURCE-ANCHORS.json', dict(header, schema='report-export-source-anchor-inventory/v1', files=anchor_rows,
    warning='Implementation excerpts for integration wiring ONLY. Never an independent expected-result source. Opaque stage members are not represented as semantically reviewed.'))

# Metadata preflight, not tests: re-read generated copies, confirm complete exact
# linkage and byte identities. No production functions/serializers are imported.
generated_checks = {}
for name,key,items,frozen_key,originals in [
    ('CASE-MAP.json','cases',case_records,'frozen_case',cases),
    ('ACTION-MAP.json','actions',action_records,'frozen_action',[a for c in cases for a in c['actions']]),
    ('SUBSTEP-MAP.json','substeps',substep_records,'frozen_substep',[s for c in cases for a in c['actions'] for s in a['explicit_substeps']]),
    ('ASSERTION-MAP.json','assertions',assertion_records,'frozen_assertion',[e for c in cases for e in c['assertions']]),
    ('BINDING-MAP.json','bindings',binding_records,'frozen_binding',bindings),
    ('FIXTURE-MAP.json','fixtures',fixture_records,'frozen_fixture',fixtures),
    ('PUBLIC-CONTRACT-GAPS.json','dependencies',dependency_records,'frozen_dependency',deps),
]:
    produced = json.loads((OUT/name).read_text(encoding='utf-8'))[key]
    assert produced == items
    assert [x[frozen_key] for x in produced] == originals, ('FROZEN_COPY_CHANGED', name)
    generated_checks[name] = {'count': len(produced), 'exact_frozen_values_preserved': True}
    for item in produced:
        ref = item['frozen_reference']
        assert ref['value_canonical_sha256'] == digest(canonical(item[frozen_key]))
        if name != 'PUBLIC-CONTRACT-GAPS.json':
            assert item['status'] == STATUS
for c in cases:
    assert c['status'] == STATUS
    assert all(a['status'] == STATUS and all(s['status'] == STATUS for s in a['explicit_substeps']) for a in c['actions'])
    assert all(e['status'] == STATUS for e in c['assertions'])
    assert set(c['fixtures']) <= set(fixture_by_id)
    assert set(c['dependencies']) <= set(dep_by_id)
assert len({x['substep_id'] for x in substep_records}) == 803
assert len({x['assertion_id'] for x in assertion_records}) == 453
assert set(explicit_by_id) == set(action_by_id)
for b in bindings:
    assert set(b['action_ids']) == {a['id'] for _,a in action_by_id.values() if a['binding_id'] == b['id']}
for _,e in explicit_by_id.values():
    c=case_by_id[e['case_id']]
    assert e['assertion_ids'] == [x['id'] for x in c['assertions'] if e['action_id'] in x['observation_action_ids']]
assert len(original_doc['rows']) == 141 and len(gates_doc['gates']) == 79
assert len(bindings_doc['required_master_client_pairs']) == 25
original_ids = {r['scenario_id'] for r in original_doc['rows']}
gate_ids = {r['id'] for r in gates_doc['gates']}
for c in cases:
    assert set(c['original_scenario_ids']) <= original_ids
    assert set(c['engineering_gate_ids']) <= gate_ids
for collection,key in [(original_doc['rows'],'this_design_case_ids'), (gates_doc['gates'],'this_design_case_ids'), (bindings_doc['required_master_client_pairs'],'required_cases')]:
    for x in collection:
        assert set(x[key]) <= set(case_by_id)
        assert x['status'] == STATUS
for row in case_records:
    assert set(row['candidate_route_ids']) <= set(routes)
for row in action_records:
    assert set(row['candidate_route_ids']) <= set(routes)
for g in gaps:
    assert set(g['case_ids']) <= set(case_by_id)
    assert set(g['dependency_ids']) <= set(dep_by_id)
assert len({g['id'] for g in gaps}) == len(gaps)
assert next_set['ordered_action_ids'] == ['RXF-021.A01','RXF-021.A02','RXF-021.A03','RXF-021.A04']
assert next_case['fixtures'] == ['F-IDENT','F-NATIVE-BYTES']

for name,pin in freeze['files'].items():
    check_file(DESIGN/name,pin,'Final frozen byte-identity preservation check, no execution.')
for pin in freeze['inputs']:
    check_file(pin['absolute_path'],pin,'Final public/original input byte-identity preservation check.')
for pin in baseline_files+stage_files:
    check_file(pin['absolute_path'],pin,'Final captured-source byte-identity preservation check.')
assert digest((DESIGN/'FREEZE-MANIFEST.json').read_bytes()) == FREEZE
validation = dict(header, schema='report-export-wiring-metadata-validation/v1',
    result='METADATA_INTEGRITY_VERIFIED_ONLY_NOT_APPLICATION_EVIDENCE',
    checks=generated_checks, counts={'cases':95,'actions':450,'substeps':803,'assertions':453,'bindings':76,'fixtures':11,'dependencies':24,
        'original_scenarios':141,'engineering_gates':79,'platform_pairs':25,'routes':len(routes),'executor_gaps':len(gaps)},
    unique_ids_and_links_preserved=True, frozen_statuses_preserved=True, generated_checkpoints_match_frozen_links=True,
    frozen_members_unchanged=27, frozen_public_original_inputs_unchanged=16, baseline_selected_files_unchanged=48,
    captured_stage_members_unchanged=127, source_references_match_captured_hashes=True,
    exact_candidate_vs_baseline_distinction_retained=True, code_or_case_execution=False,
    observer_or_evaluator_instantiated=False, central_work=False, dependencies_installed=False, network=False,
    traceability_import=False, production_or_frozen_design_edits=False,
    note='Python standard-library metadata copying/hashing/link validation only. This is not a build, harness execution, assertion verdict, file durability experiment, full source review or acceptance.')
write_json('METADATA-VALIDATION.json', validation)

# The earlier recorded transition/captures are kept, not replaced. This ledger
# adds conservative read descriptions and exact current anchor ranges; opaque
# whole-stage hash checks never imply semantic review of bundled reviews/logs.
source_read_doc = dict(header, schema='report-export-executor-source-read-ledger/v1',
    isolation='Instruction-enforced read/write boundary, not OS sandbox. Existing source-aware executor, no source-blind design claim.',
    initial_inventory_reference={'absolute_path':str(OUT/'INITIAL-INPUTS.json'),'sha256':digest((OUT/'INITIAL-INPUTS.json').read_bytes())},
    capture_references=[{'absolute_path':str(OUT/n),'sha256':digest((OUT/n).read_bytes())} for n in ['SOURCE-INPUTS-CAPTURE-001.json','SOURCE-INPUTS-CAPTURE-002.json']],
    prior_selected_read_description='Prior phase read frozen README/ORACLES/PUBLIC-CLARIFICATIONS/AMENDMENT and assigned contracts/dependencies/case overviews; export-v2 SCOPE/HANDOFF/PUBLIC-BEHAVIOR/production-paths and selected production signatures/bodies. Exact input paths are conservatively recorded in existing captures. No comprehensive semantic review is asserted for opaque members.',
    current_exact_selected_source_ranges=[{'absolute_path':r['absolute_path'],'sha256':r['sha256'],
        'ranges':[[a['line_start'],a['line_end']] for a in r['anchors']]} for r in anchor_rows],
    metadata_read_records=sorted(read_log.values(),key=lambda x:x['absolute_path']),
    byte_pinning_does_not_imply_semantic_review=True,
    never_executed=['frozen design_builder.py','application/compiler/Gradle','production serializers/hashes/validators','case evaluator','network/dependency commands'],
    writes_only=str(OUT),
    planned_followup_excluded='Lead separately assigned Unicode filename stage source review AFTER this seal. That stage has not been read/pinned/reviewed here; no resolution inferred.')
write_json('SOURCE-READS.json', source_read_doc)

# Seal local packet members without circular hashing. Existing four files remain
# byte-identical; only local mode conventions are applied to newly made members.
for path in OUT.iterdir():
    assert path.is_file(), ('UNEXPECTED_MEMBER',path)
    os.chmod(path, 0o444)
members=[]
for path in sorted(OUT.iterdir()):
    data=path.read_bytes()
    members.append({'relative_path':path.name,'sha256':digest(data),'bytes':len(data),'mode':'0444'})
packet = dict(header, schema='report-export-wiring-plan-packet-seal/v1',
    sealed_utc=datetime.now(timezone.utc).isoformat(),
    scope_note='Metadata planning packet only. Files below exclude this seal and SHA256SUMS to avoid circular hashing; SHA256SUMS additionally covers this seal.',
    input_identities={'freeze':FREEZE,'baseline_archive':BASELINE,
        'export_v2_source_manifest':stage_by_rel['source-manifest.json']['sha256'],
        'export_v2_artifact_sha256_file':stage_by_rel['artifact.sha256']['sha256'],
        'export_v2_staged_sha256_file':stage_by_rel['staged.sha256']['sha256']},
    counts=validation['counts'], members=members, no_application_or_acceptance_evidence=True,
    next_execution='RXF-021 exact four actions, conditional only; no runnable harness/authorization.')
write_json('PACKET-MANIFEST.json', packet)
os.chmod(OUT/'PACKET-MANIFEST.json',0o444)
summed=[]
for path in sorted(OUT.iterdir()):
    summed.append(f'{digest(path.read_bytes())}  {path.name}')
write_text('SHA256SUMS','\n'.join(summed)+'\n')
os.chmod(OUT/'SHA256SUMS',0o444)
os.chmod(OUT,0o555)
print(json.dumps({'status':'SEALED_METADATA_ONLY_NOT_RUN','output':str(OUT),
    'packet_manifest_sha256':digest((OUT/'PACKET-MANIFEST.json').read_bytes()),
    'sha256sums_sha256':digest((OUT/'SHA256SUMS').read_bytes()),
    'counts':validation['counts'],'app_execution':0,'case_or_scenario_passes':0},indent=2))
