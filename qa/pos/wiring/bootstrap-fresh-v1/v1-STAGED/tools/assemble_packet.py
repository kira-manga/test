#!/usr/bin/env python3
"""Static authoring only: pin reads and expand unchanged frozen anchors into a wiring ledger.

No application/test/native execution, imports from production, builds, network or Git.
All writes are confined to this assigned staging directory. Refuses sealed-packet mutation.
"""
import csv
import hashlib
import json
from datetime import datetime, timezone
from pathlib import Path

STAGE = Path(__file__).resolve().parents[1]
EXPECTED_STAGE = Path('/root/projects/ukkera/ukkera-pos-independent-qa/wiring/bootstrap-fresh-v1/v1-STAGED')
QA = Path('/root/projects/ukkera/ukkera-pos-independent-qa')
DESIGN = QA / 'designs/bootstrap-fresh-v1'
APP = Path('/root/projects/ukkera/ukkera-pos')
FREEZE = 'be1d50dc32096d01b44f25f035db96d1936dbc5a4d88a66235c54f6dfa97f609'
SOURCE = '23deba3603dca1ccba3007d3ae0603ff35cd68eff53c9ee5954be9863d37d9eb'
NOW = datetime.now(timezone.utc).isoformat()
assert STAGE == EXPECTED_STAGE
assert not (STAGE / 'SOURCE-SEAL.json').exists(), 'Sealed stage must not be rewritten'


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def emit(name, value):
    path = STAGE / name
    assert path.parent == STAGE
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + '\n')


assert sha(DESIGN / 'FREEZE-MANIFEST.json') == FREEZE
freeze = json.loads((DESIGN / 'FREEZE-MANIFEST.json').read_text())
for name, pin in freeze['files'].items():
    assert sha(DESIGN / name) == pin['sha256'], name
for pin in freeze['inputs']:
    assert sha(Path(pin['path'])) == pin['sha256'], pin['path']
cases = json.loads((DESIGN / 'cases.json').read_text())['cases']
mapping = json.loads((DESIGN / 'action-assertion-map.json').read_text())['cases']
ambiguities = json.loads((DESIGN / 'ambiguities.json').read_text())['ambiguities']
oracle = (DESIGN / 'ORACLES.md').read_text()
assert len(cases) == len(mapping) == 68
assert sum(len(c['actions']) for c in mapping) == 144
assert sum(len(c['assertions']) for c in mapping) == 202
with (DESIGN / 'original141-scope.csv').open(newline='') as f:
    assert len(list(csv.DictReader(f))) == 141

SEC = 'core/security/src/commonMain/kotlin/com/ukkera/pos/security/'
DB = 'core/database/src/commonMain/kotlin/com/ukkera/pos/database/'
JDB = 'core/database/src/jvmMain/kotlin/com/ukkera/pos/database/'
JSEC = 'core/security/src/jvmMain/kotlin/com/ukkera/pos/security/'

body_reads = {
    SEC + 'LocalBranchInstallation.kt': 'FULL; before compaction and reread after compaction',
    SEC + 'OfflineInstallationContracts.kt': 'FULL; before compaction and reread after compaction',
    SEC + 'InstalledOfflineInstallationContext.kt': 'FULL; before compaction and reread after compaction',
    SEC + 'LocalOfflineBranchInstallationVerifier.kt': 'FULL; before compaction per preserved summary',
    SEC + 'ProtectedLocalStorage.kt': 'Full-file emission before compaction had middle truncation; later targeted interface/unavailable-provider matches; do not claim every body line inspected',
    SEC + 'Password.kt': 'FULL before compaction; later targeted provider declarations',
    JSEC + 'JvmOfflineInstallationCrypto.kt': 'FULL before compaction per preserved summary',
    DB + 'RoomLocalBranchInitializer.kt': 'FULL before compaction per preserved summary; later line-count metadata',
    DB + 'RoomLocalSecurityBoundary.kt': 'FULL before compaction per preserved summary',
    DB + 'LocalMasterSecurity.kt': 'FULL; before compaction and reread after compaction',
    DB + 'MasterRoomDatabase.kt': 'Lines 1-170 before compaction, lines 170-420 after compaction (through file end)',
    JDB + 'JvmMasterStore.kt': 'FULL after compaction',
    JDB + 'JvmLocalMasterService.kt': 'FULL after compaction',
    DB + 'DurableRoomProfile.kt': 'FULL after compaction',
    JDB + 'StagedLocalSecurityQuarantine.kt': 'FULL after compaction',
    SEC + 'LocalAuthentication.kt': 'FULL after compaction',
    DB + 'ProtectedLocalSchema.kt': 'Lines 1-26 and buildMasterRoom search context only',
    SEC + 'Session.kt': 'Targeted LocalSessionPolicy declaration search context around lines 120-163 only',
    SEC + 'Throttle.kt': 'Targeted ThrottlePolicy declaration search context around lines 37-80 only',
    DB + 'LocalMasterEndpoint.kt': 'Targeted LocalMasterRetirement declarations/context around lines 38-63 only',
}
search_roots = [
    APP / 'core/database/src/commonMain',
    APP / 'core/database/src/jvmMain',
    APP / 'adapters/local-master-host/src/main',
    APP / 'ui/app/src/commonMain',
    APP / 'ui/app/src/iosMain',
]
source_paths = {APP / p for p in body_reads}
for root in search_roots:
    source_paths.update(root.rglob('*.kt'))
source_paths.update(APP / (SEC + name) for name in ['Authorization.kt', 'Session.kt', 'Throttle.kt',
                                                  'Password.kt', 'ProtectedLocalStorage.kt'])
source_entries = []
for path in sorted(source_paths):
    rel = path.relative_to(APP).as_posix()
    assert '/test' not in rel.lower() and '.workspace' not in rel
    source_entries.append({
        'path': str(path), 'relative_path': rel, 'bytes': path.stat().st_size,
        'sha256_at_stage_assembly': sha(path),
        'read_extent': body_reads.get(rel, 'SEARCH_ONLY; initializer-composition or builder search, no full body inspected'),
        'purpose': 'Post-freeze actual API/composition wiring and integrity inventory; never oracle design',
        'implementer': 'UNESTABLISHED_FROM_PERMITTED_OWNERSHIP_EVIDENCE',
    })
source_manifest = {
    'schema': 'bootstrap-source-read-set/v1', 'timestamp_utc': NOW,
    'status': 'READ_SET_ONLY_NOT_TESTED_SOURCE',
    'lead_supplied_full_cut_fingerprint': SOURCE,
    'full_cut_fingerprint_independently_recomputed': False,
    'hash_sampling': 'Current bytes at stage assembly; no claim these hashes were sampled before every earlier read',
    'tested_source': None, 'compiled_runtime': None,
    'scope': 'Exact named body-read plus reconstructed production search-input set; excludes forbidden test-body hashing',
    'files': source_entries,
}
emit('SOURCE-READ-MANIFEST.json', source_manifest)

test_metadata = []
for source_set in ['commonTest', 'jvmTest']:
    root = APP / 'ui/app/src' / source_set
    for path in sorted(root.rglob('*.kt')):
        # Metadata enumeration ONLY: do not reopen/hash forbidden test contents.
        test_metadata.append({'path': str(path), 'bytes_metadata_only': path.stat().st_size,
                              'sha256': None, 'content_returned_to_model': False})
instructions = [QA / 'AGENTS.md', QA / 'executions/AGENTS.md', QA / 'wiring/AGENTS.md', APP / 'AGENTS.md']
emit('READ-INVENTORY.json', {
    'schema': 'post-freeze-wiring-read-inventory/v1', 'timestamp_utc': NOW,
    'agent': '/root/qa_bootstrap_fresh', 'phase_transition': 'PHASE-TRANSITION.json',
    'historical_designer_source_blindness': 'Through whole-design lead freeze only; not current executor isolation',
    'perfect_executor_allowlist_compliance_claimed': False,
    'instruction_reads': [{'path': str(p), 'sha256': sha(p), 'extent': 'FULL'} for p in instructions],
    'frozen_design_reads': [{'path': str(DESIGN / name), 'sha256': pin['sha256'],
                            'extent': 'Own frozen design; full-byte static hash, selected semantic reads as needed'}
                           for name, pin in freeze['files'].items()],
    'freeze_receipt': {'path': str(DESIGN / 'FREEZE-MANIFEST.json'), 'sha256': FREEZE, 'extent': 'FULL'},
    'declared_original_inputs': [{'path': p['path'], 'sha256': p['sha256'],
                                 'extent_this_stage': 'HASH_ONLY; no new original oracle authoring'} for p in freeze['inputs']],
    'production_read_manifest': 'SOURCE-READ-MANIFEST.json',
    'post_compaction_searches': [
        {'query': 'createOfflineBranchInitializer|createBranchInitializer|verifyInstalled\\(|LocalMasterSecurity\\(',
         'roots': [str(APP / r) for r in ['core/database/src/commonMain', 'core/database/src/jvmMain',
                                         'adapters/local-master-host/src', 'ui/app/src']],
         'glob': '*.kt', 'returned_matches': [DB + 'LocalMasterSecurity.kt', JDB + 'JvmLocalMasterService.kt'],
         'boundary_exception': 'ui/app/src also included test source sets; see incident below'},
        {'query': 'fun buildMasterRoom', 'glob': str(APP / DB / '*.kt'),
         'returned_matches': [DB + 'ProtectedLocalSchema.kt']},
        {'query': 'Unavailable/protection provider declarations; policy declarations; retirement declarations',
         'files': [SEC + p for p in ['ProtectedLocalStorage.kt', 'Password.kt', 'Authorization.kt', 'Session.kt', 'Throttle.kt']]
                  + [DB + 'LocalMasterEndpoint.kt']},
    ],
    'boundary_incidents': [
        {'id': 'BFW-READ-01', 'phase': 'POST_FREEZE_BEFORE_COMPACTION',
         'description': 'AGENTS-name find unintentionally traversed application .workspace and displayed filenames only',
         'body_read': False, 'exact_filename_output_available_in_compacted_context': False,
         'mitigation': 'No snapshot/evidence/review file contents opened; no further .workspace traversal',
         'full_historical_command_reconstruction_claimed': False},
        {'id': 'BFW-READ-02', 'phase': 'POST_FREEZE_AFTER_COMPACTION',
         'description': 'Initializer-composition rg over ui/app/src inadvertently included commonTest/jvmTest',
         'test_matches_returned': 0, 'test_bodies_opened_for_inspection': 0,
         'may_have_scanned_test_bytes': True,
         'implementation_test_expected_values_used': False,
         'metadata_only_candidate_scan_inventory': test_metadata,
         'candidate_inventory_caveat': 'Metadata reconstruction of possible rg inputs; no assertion that ignored files were actually scanned',
         'lead_informed': True,
         'mitigation': 'No more test source reads or hashes; all subsequent reads are direct permitted production/own frozen/stage files',
         'review_disposition': 'REQUIRED_PENDING'},
    ],
    'pre_compaction_enumeration_accounting': {
        'basis': 'Supplied preserved task summary; not a fabricated complete command transcript',
        'known_roots_or_groups': ['security offline contract/artifact/operations/wire/context classes',
            'database installation/storage/schema/security/auth files', 'core/recovery',
            'adapters/recovery-store', 'adapters/local-master-host', 'adapters/app-gateway', 'ui/app/src'],
        'operation': 'wc/file-name enumeration; no additional body reads reported beyond identified body inventory',
        'limitation': 'Exact filename enumeration cannot be fully recovered from compaction summary; explicitly requires reviewer disposition',
    },
    'unrelated_public_contract_directory': {
        'extent': 'Filenames enumerated only before compaction; no bodies read',
        'names_from_summary': ['LOCAL-BRANCH-REPORT-PAGE-v1.md', 'LOCAL-READ-PUBLIC-BEHAVIOR-v1.md',
            'LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md', 'Associated change.json (exact filename spelling not retained)',
            'LOCAL-REPORT-EXPORT-AUDIT-v1.md', 'LOCAL-REPORT-EXPORT-AUDIT-v1.1.md',
            'TAX01 fixture/input/ID/variant JSON filenames (exact spelling not retained)'],
        'bootstrap_contract_supplied': False,
    },
    'coordination_metadata': 'Lead messages and agent status list only; no other designs, wiring, reviews or execution packet bodies inspected',
    'secret_handling': 'Synthetic fixture pattern read locally as an input; not copied into stage source/results or shared externally; never a real credential',
    'execution': 'NONE; only static authoring, parsing, hashing and metadata commands',
})

def api(api_id, symbols, paths, boundary, limitation):
    return {'api_id': api_id, 'symbols': symbols, 'source_paths': paths,
            'binding_boundary': boundary, 'limitation': limitation, 'execution_status': 'NOT_RUN',
            'implementer': 'UNESTABLISHED_FROM_PERMITTED_OWNERSHIP_EVIDENCE'}

apis = [
    api('P01', ['InstalledOfflineInstallationContext.verifyInstalled', 'OfflineInstallationNativeOwner'],
        [SEC + 'InstalledOfflineInstallationContext.kt', SEC + 'OfflineInstallationContracts.kt',
         SEC + 'LocalOfflineBranchInstallationVerifier.kt'],
        'Public real cryptographic installed-evidence consumer and mandatory native owner port',
        'No installed/root-custody provider supplied; factory is not installer, OS supervisor, UI or approved F-PKG'),
    api('P02', ['LocalMasterSecurity.createOfflineBranchInitializer', 'LocalBranchInitializer.initialize',
               'LocalBranchInitializer.lookup', 'buildMasterRoom', 'MasterRoomConstructor'],
        [DB + 'LocalMasterSecurity.kt', DB + 'RoomLocalBranchInitializer.kt', DB + 'ProtectedLocalSchema.kt',
         DB + 'MasterRoomDatabase.kt', DB + 'DurableRoomProfile.kt', SEC + 'LocalBranchInstallation.kt'],
        'Actual protected Room initial installation/receipt; same-module/friend composition required',
        'Not whole wizard/import/opening/go-live/recovery/runtime; no public JVM service initializer exposure found'),
    api('P03', ['LocalAuthenticationService.signIn', 'LocalAuthenticationService.refresh',
               'LocalAuthenticationService.current', 'LocalAuthenticationService.logout', 'LocalAuthenticatedPeerSource'],
        [SEC + 'LocalAuthentication.kt', DB + 'LocalMasterSecurity.kt'],
        'Real authentication API and grouped Room owner; candidates only',
        'No auth run wired here; physical peers, policy activation, real UI/LAN, 24h lifecycle and no-effects reads missing'),
    api('P04', ['LocalCredentialAdministration.provisionAccount', 'admitDevice', 'lookupAccountProvisioning',
               'lookupDeviceAdmission', 'activatePolicy', 'lookupPolicyActivation', 'reactivateAccount',
               'resetCredential', 'revokeSession', 'disableAccount', 'revokeDevice'],
        [SEC + 'LocalAuthentication.kt', DB + 'LocalMasterSecurity.kt'],
        'Typed real credential administration/provisioning API candidates only',
        'Requires genuine current delegated provisioning/pairing authority; default provider refuses; no seed or fabricated permit'),
    api('P05', ['openLocalMasterService', 'JvmLocalMasterService.endpoint', 'JvmLocalMasterService.quiesceAndClose',
               'LocalMasterRetirement.retire', 'openLocalMasterStore'],
        [JDB + 'JvmLocalMasterService.kt', JDB + 'JvmMasterStore.kt', DB + 'LocalMasterEndpoint.kt'],
        'JVM grouped real Room/auth/kernel service and retirement boundary candidates',
        'Not installed OS service, custody lock, lifecycle appointment, named stop intent, LAN or native capacity qualification'),
    api('P06', ['quarantineStagedLocalSecurity', 'StagedLocalSecurityQuarantineRequest',
               'StagedLocalSecurityQuarantineReceipt'],
        [JDB + 'StagedLocalSecurityQuarantine.kt'],
        'Maintenance-only staged restored-security quarantine',
        'Not backup/restore/import/appointment; needs private staged file, source key access, actual stopped lease and supervisor; not wired'),
    api('P07', ['LocalTokenPolicy', 'LocalSessionPolicy', 'ThrottlePolicy'],
        [SEC + 'LocalAuthentication.kt', SEC + 'Session.kt', SEC + 'Throttle.kt'],
        'Type/configuration mapping only; never reducer acceptance',
        'Token lifetimes representable; full five-failure/600s composed policy not established; do not substitute implementation defaults'),
    api('P08', ['DeviceProtectedLocalStorage', 'DeviceProtectedPepper', 'offlineInstallationPasswordHasher'],
        [SEC + 'ProtectedLocalStorage.kt', SEC + 'Password.kt', JSEC + 'JvmOfflineInstallationCrypto.kt'],
        'Real protected-operation ports and JCA Ed25519/password factory path',
        'Native key/root custody remains independently unqualified; unsupported defaults are refusal, not accepting emulation'),
    api('P09', ['LocalMasterSecurity.createApprovalService'], [DB + 'LocalMasterSecurity.kt'],
        'Grouped approval factory candidate only',
        'No approval action implementation/read wiring inspected; actual frozen discount sale/limits/actor observations not wired'),
]
emit('API-CATALOGUE.json', {'schema': 'bootstrap-api-catalogue/v1', 'status': 'SOURCE_WIRING_FACTS_NOT_PUBLIC_ORACLES',
                          'source_read_manifest': 'SOURCE-READ-MANIFEST.json', 'apis': apis})

gaps = [
    ('BFW-G01', 'APPROVED_ARTIFACT_AND_CONTRACT_MISSING', ['BF-A01', 'BF-A02', 'BF-A07'],
     'F-PKG-v1 says NOT_SUPPLIED_PUBLIC_CONTRACT_REQUIRED. No approved native/installer artifact or independent bootstrap behavior contract supplied.'),
    ('BFW-G02', 'NATIVE_ROOT_CUSTODY_UNQUALIFIED', ['BF-A01', 'BF-A02', 'BF-A05', 'BF-A09', 'BF-A12', 'BF-A14'],
     'Production native-owner/context contracts explicitly leave installed roots, key custody, fresh namespace, named human, clocks and supervisor absent/unqualified. Exact canonical DB path to native storage-instance/lease binding is also external and unestablished; no provider is fabricated here.'),
    ('BFW-G03', 'PUBLIC_APP_ONBOARDING_WIRING_MISSING', ['BF-A02', 'BF-A07'],
     'Inspected JVM grouped service keeps security owner private, no initializer entry. Staged Room composition needs reviewed friend/source context and is not installed application onboarding.'),
    ('BFW-G04', 'FULL_FROZEN_AUTH_POLICY_NOT_BOUND', ['BF-A04', 'BF-A07'],
     'Two LocalTokenPolicy durations can express fixed lifetimes; inspected composed initialization/credential API supplies no selected five-failure/600-second throttle mapping. Session/reset/move/full timing rules need approved binding, not reducer/default substitution.'),
    ('BFW-G05', 'BUSINESS_UI_READ_AND_WIZARD_PATHS_UNWIRED', ['BF-A03', 'BF-A06', 'BF-A07', 'BF-A09', 'BF-A10'],
     'No actual wizard/catalog/openings/go-live/financial/restore/TRAIN/UI/independent-business-observation harness here. This is missing wiring evidence, not a blanket feature-absence claim.'),
    ('BFW-G06', 'FAULT_AND_SUPERVISION_NOT_BOUND', ['BF-A05', 'BF-A08', 'BF-A09'],
     'No qualified OS process host, exact before/after transaction/power cut or native lifetime controller. Private return withholding and coroutine barriers are not LAN/restart/power proof.'),
    ('BFW-G07', 'PLATFORM_HARDWARE_MATRIX_UNVERIFIED', ['BF-A05', 'BF-A11', 'BF-A13', 'BF-A14'],
     'Every required Windows/macOS/Android/physical iPhone/physical iPad role/pair, hardware/peripheral/OS/signing/capacity/uninstall retention check remains NOT_RUN.'),
    ('BFW-G08', 'DIFFERENT_REVIEW_COMPILE_RUN_ADMISSION_PENDING', [],
     'No independent review, friend/source compilation, integration, native runner or heavy slot authorized for this packet. No application execution occurred.'),
    ('BFW-G09', 'EXACT_TESTED_SOURCE_RUNTIME_NOT_ESTABLISHED', [],
     'Lead supplied full-cut fingerprint is not independently recomputed here; read-set hashes are not a complete tested source/runtime manifest.'),
    ('BFW-G10', 'COMPONENT_IMPLEMENTER_OWNERSHIP_UNESTABLISHED', [],
     'Permitted source reads establish APIs, not implementer identities. Do not infer ownership from agent names, comments or coordination summaries.'),
    ('BFW-G11', 'WIRING_READ_BOUNDARY_REVIEW_REQUIRED', [],
     'Post-freeze AGENTS-name traversal and test-inclusive rg scope are disclosed; exact pre-compaction enumeration output is unavailable. No test bodies/matches informed expectations.'),
    ('BFW-G12', 'SYNTHETIC_ENVIRONMENT_AND_EVIDENCE_RUNNER_PENDING', ['BF-A05', 'BF-A07', 'BF-A09'],
     'No synthetic app/service/key/data environment or standalone result writer/native runner created. Future unique run must pin manifests, network isolation, progress/failures and real cleanup.'),
]
gap_rows = [{'gap_id': gid, 'title': title, 'frozen_dependency_refs': deps, 'description': detail,
             'status': 'OPEN_BLOCKER_OR_UNWIRED_PREREQUISITE', 'resolved': False} for gid, title, deps, detail in gaps]
emit('DEPENDENCIES.json', {'schema': 'bootstrap-wiring-dependencies/v1',
    'frozen_dependencies_unchanged': ambiguities, 'frozen_open_count': 14,
    'wiring_gaps': gap_rows, 'closed_dependencies': [], 'central_backend': 'HELD_NOT_RUN',
    'rule': 'API discovery does not resolve a public behavior decision; no literals/expectations derived from implementation'})

slices = [
    ('BFW-EMPTY-CONSUMER', 'emptyInputBoundary', 'BF-INS-001-OBS-003', ['BF-INS-001-ACT-001'], ['P01', 'P08'],
     'Real consumer returns no verified installed context for explicit all-absent input; not an actual native reader/package.',
     'Only consumer-level need for installed identity material; no separate human credential, cloud behavior, UI/default login/financial or native observation.',
     ['BFW-G08', 'BFW-G09', 'BFW-G10', 'BFW-G11', 'BFW-G12']),
    ('BFW-FIRST-RECEIPT', 'firstInstallationReceipt', 'BF-INS-002-OBS-001',
     ['BF-INS-002-ACT-001', 'BF-INS-002-ACT-002', 'BF-INS-002-ACT-003'], ['P01', 'P02', 'P08'],
     'Actual installed-context factory, actual Room initializer and subsequent committed lookup retain exact approved request/initial receipt commitments.',
     'No actual installer UX, both named profiles, first client login, recovery access, human/device permission separation or independent account/assignment/business census.',
     ['BFW-G01', 'BFW-G02', 'BFW-G03', 'BFW-G04', 'BFW-G05', 'BFW-G06', 'BFW-G08', 'BFW-G09', 'BFW-G10', 'BFW-G11', 'BFW-G12']),
    ('BFW-REJECTED-CONTEXT', 'rejectedArtifactContext', 'BF-INS-003-OBS-001', ['BF-INS-003-ACT-001'], ['P01', 'P08'],
     'Externally approved valid-control/invalid-raw-artifact native bindings exercise real factory refusal; no malformed artifact manufactured here.',
     'No exact rejection reason/actionable UI, prior usable F-OPEN preservation, business no-effects, all source variants, size/depth bounds or native reader qualification.',
     ['BFW-G01', 'BFW-G02', 'BFW-G03', 'BFW-G05', 'BFW-G06', 'BFW-G08', 'BFW-G09', 'BFW-G10', 'BFW-G11', 'BFW-G12']),
    ('BFW-RECEIPT-LOOKUP', 'initialReceiptRecovery', 'BF-INS-005-OBS-001', ['BF-INS-005-ACT-001'], ['P01', 'P02', 'P08'],
     'After a first actual protected Room commit, withhold its result at the harness boundary then compare exact original immutable receipt with new lookup.',
     'Not real RPC reply loss or process restart; no full account/assignment/opening uniqueness or O-01 business observation; replay/changed-target action not bound.',
     ['BFW-G01', 'BFW-G02', 'BFW-G03', 'BFW-G04', 'BFW-G05', 'BFW-G06', 'BFW-G08', 'BFW-G09', 'BFW-G10', 'BFW-G11', 'BFW-G12']),
    ('BFW-CONCURRENT-RECEIPTS', 'initialReceiptRecovery', 'BF-INS-005-OBS-001', ['BF-INS-005-ACT-001'], ['P01', 'P02', 'P08'],
     'Two barrier-released exact-definition retries over the same production initializer may support only unchanged returned receipt commitments.',
     'Any refusal is inconclusive, not proof of safe reauthentication/no effects. No native capacity, new concurrent initial enrollment, restart, replay-target or business-census qualification.',
     ['BFW-G01', 'BFW-G02', 'BFW-G03', 'BFW-G04', 'BFW-G05', 'BFW-G06', 'BFW-G08', 'BFW-G09', 'BFW-G10', 'BFW-G11', 'BFW-G12']),
]
map_by_id = {c['case_id']: c for c in mapping}
slice_rows = []
for sid, entry, aid, actions, api_refs, supports, missing, prereqs in slices:
    case_id = aid.rsplit('-OBS-', 1)[0]
    m = map_by_id[case_id]
    assertion = next(a for a in m['assertions'] if a['assertion_id'] == aid)
    slice_rows.append({'slice_id': sid, 'entry': 'BootstrapFreshRoomWiring.' + entry,
        'case_id': case_id, 'action_ids': actions, 'assertion_id': aid,
        'assertion_text_sha256': assertion['text_sha256'], 'whole_assertion_text_unchanged': assertion['text'],
        'bounded_support': supports, 'remaining_obligations': missing,
        'api_refs': api_refs, 'frozen_dependency_refs': m['case_dependency_refs'],
        'wiring_prerequisite_refs': prereqs, 'status': 'NOT_RUN', 'compilation': 'NOT_RUN',
        'full_assertion_covered': False, 'full_case_covered': False,
        'eligibility': 'SOURCE_CANDIDATE_REQUIRES_DIFFERENT_REVIEW_AND_EXPLICIT_ADMISSION',
        'native_platform_acceptance': 'NOT_RUN_UNVERIFIED', 'application_business_acceptance': 'NOT_ESTABLISHED'})
emit('SLICE-PLAN.json', {'schema': 'bootstrap-partial-slice-plan/v1', 'freeze_sha256': FREEZE,
    'status': 'STAGED_NOT_RUN', 'slices': slice_rows,
    'no_new_oracle': 'Comparisons are bounded observations of original clauses; entire original assertions and common oracles remain mandatory',
    'no_full_pass_values': True})

api_map = {
    'BF-INS-001': ['P01', 'P03', 'P05', 'P08'], 'BF-INS-002': ['P01', 'P02', 'P03', 'P04', 'P08'],
    'BF-INS-003': ['P01', 'P08'], 'BF-INS-004': ['P03', 'P04'], 'BF-INS-005': ['P01', 'P02', 'P04'],
    'BF-INS-006': ['P01', 'P02', 'P05'], 'BF-INS-007': ['P03', 'P04'], 'BF-INS-008': ['P03', 'P05'],
    'BF-INS-009': ['P02', 'P05', 'P08'],
    'BF-AUTH-011': ['P03', 'P09'], 'BF-AUTH-007': ['P03'],
    'BF-RUN-001': ['P03', 'P05'], 'BF-RUN-002': ['P03', 'P05'],
    'BF-RUN-003': ['P05'], 'BF-RUN-004': ['P05'], 'BF-RUN-005': ['P05'], 'BF-RUN-006': ['P05'],
    'BF-RUN-007': ['P05'], 'BF-RUN-010': ['P05', 'P08'], 'BF-RUN-011': ['P05'], 'BF-RUN-012': ['P03', 'P07'],
    'BF-REC-010': ['P03', 'P06'], 'BF-REC-014': ['P05', 'P08'], 'BF-MIX-002': ['P01', 'P03', 'P08'],
}
family_notes = {
    'INS': 'Installed evidence/Room/auth APIs are bounded components; actual installer, native approval/admission, UX, transport and independent no-effects observations remain unbound.',
    'WIZ': 'No wizard/import/opening/checklist/go-live API or observation is bound here. Initializer is explicitly not the wizard. Preserve all O-05/O-10 exact values, source identities and checkpoint variants.',
    'AUTH': 'Auth/credential interfaces are candidates only. No activated fixture, physical peers, current policy mapping, real client/UI/transport, timing/revocation/fault or independent business observations wired; full F-ID policy is unchanged.',
    'MODE': 'No actual TRAIN/LIVE DB, identity, transport, UI, receipt/export/backup or business path bound. No reducer/demo or initial-live installer substitutes for the required separate namespaces and O-05/O-06 flows.',
    'RUN': 'JVM grouped-service candidates, where listed, do not establish installed OS/native lifecycle or real financial/client behavior. Actual O-06, 25 pairs, faults, role/epoch, platform permissions and supervision remain unverified.',
    'REC': 'No actual rich fixture/independent backup/restore/appointment/fencing/client continuation wired. Maintenance quarantine, if listed, is explicitly insufficient; all O-07/O-08/O-09 data and old-master isolation obligations remain.',
    'MAN': 'Physical/manual installed-package, localized workflow, hardware, witness, retention or capacity evidence not supplied. Do not substitute JVM/compiler/simulator or reduce the original checklist.',
    'MIX': 'Local obligations preserved while central remains held. No actual local financial/status/print/export/diagnostic or declared-bound hostile-input workflow is wired by candidate interfaces alone.',
}
bindings = []
for i, (case, mapped) in enumerate(zip(cases, mapping)):
    cid = case['case_id']
    assert cid == mapped['case_id']
    family = cid.split('-')[1]
    candidates = api_map.get(cid, ['P03', 'P04', 'P07'] if family == 'AUTH' else [])
    related_insufficient = ['P02'] if family == 'WIZ' else []
    case_slices = [s for s in slice_rows if s['case_id'] == cid]
    actions = []
    assertions = []
    for key, text_key, id_key, destination in [
            ('actions', 'inputs_and_actions', 'action_id', actions),
            ('assertions', 'observable_assertions', 'assertion_id', assertions)]:
        assert len(mapped[key]) == len(case[text_key])
        for j, record in enumerate(mapped[key]):
            assert record['text'] == case[text_key][j]
            assert hashlib.sha256(record['text'].encode()).hexdigest() == record['text_sha256']
            refs = [s['slice_id'] for s in case_slices if record[id_key] in
                    (s['action_ids'] if key == 'actions' else [s['assertion_id']])]
            destination.append({'frozen_record': record,
                'wiring_state': 'CONDITIONAL_PARTIAL_COMPONENT_SOURCE' if refs else
                    ('CANDIDATE_API_ONLY_NO_EXECUTABLE_BINDING' if key == 'actions' and candidates else 'NO_EXECUTABLE_OBSERVATION_BINDING'),
                'slice_refs': refs, 'api_candidate_refs': candidates if key == 'actions' else [],
                'frozen_dependency_refs': case['ambiguity_dependencies'], 'status': 'NOT_RUN',
                'full_original_action_or_assertion_covered': False,
                'gap': family_notes[family]})
    bindings.append({'case_id': cid, 'case_source_index': i, 'frozen_case_unchanged': case,
        'api_candidate_refs': candidates, 'related_but_insufficient_api_refs': related_insufficient,
        'case_binding_state': 'CONDITIONAL_PARTIAL_COMPONENT_SOURCE' if case_slices else 'UNWIRED_FULL_CASE',
        'case_gap': family_notes[family], 'frozen_dependency_refs': case['ambiguity_dependencies'],
        'wiring_gap_refs': [g['gap_id'] for g in gap_rows if not g['frozen_dependency_refs'] or
                            set(g['frozen_dependency_refs']) & set(case['ambiguity_dependencies'])],
        'slice_refs': [s['slice_id'] for s in case_slices], 'status': 'NOT_RUN',
        'full_case_executable_with_present_inputs': False,
        'actions': actions, 'assertions': assertions})
summary = {'cases': 68, 'actions': 144, 'assertions': 202, 'original_scenario_rows': 141,
    'partial_candidate_slices': len(slice_rows), 'cases_with_partial_candidate_source': len({s['case_id'] for s in slice_rows}),
    'targeted_frozen_actions': len({a for s in slice_rows for a in s['action_ids']}),
    'targeted_frozen_assertions': len({s['assertion_id'] for s in slice_rows}),
    'full_cases_executable_now': 0, 'cases_run': 0, 'actions_run': 0, 'assertions_run': 0,
    'full_cases_passed': 0, 'full_assertions_passed': 0, 'frozen_dependencies_open': 14}
emit('CASE-BINDINGS.json', {'schema': 'bootstrap-fresh-production-binding/v1', 'timestamp_utc': NOW,
    'freeze_path': str(DESIGN / 'FREEZE-MANIFEST.json'), 'freeze_sha256': FREEZE,
    'status': 'STAGED_SOURCE_ONLY_NOT_RUN', 'summary': summary,
    'common_oracles': {'path': str(DESIGN / 'ORACLES.md'), 'sha256': sha(DESIGN / 'ORACLES.md'),
                       'rule': 'All clauses and mandatory variants remain; partial comparison is never full assertion/case PASS'},
    'original141_trace': {'path': str(DESIGN / 'original141-scope.csv'), 'sha256': sha(DESIGN / 'original141-scope.csv'), 'rows': 141},
    'cases': bindings})
md = ['# All-case production binding/gap index — NOT_RUN', '',
      'Exact unchanged text/IDs/dependencies/variants are in `CASE-BINDINGS.json`; this is only an index.',
      'API IDs refer to `API-CATALOGUE.json`. A candidate is not an implemented full-case binding; “related” is explicitly insufficient.', '',
      '| Case | Frozen title | API candidate / related | Partial source slices | Frozen open dependencies |',
      '| --- | --- | --- | --- | --- |']
for b in bindings:
    md.append('| ' + ' | '.join([b['case_id'], b['frozen_case_unchanged']['title'],
        ', '.join(b['api_candidate_refs']) or ('related: ' + ', '.join(b['related_but_insufficient_api_refs']) if b['related_but_insufficient_api_refs'] else 'unbound'),
        ', '.join(b['slice_refs']) or 'none', ', '.join(b['frozen_dependency_refs'])]) + ' |')
md += ['', '**Every case/action/assertion is NOT_RUN. No complete case executable with present inputs; no full passes.**', '']
(STAGE / 'CASE-BINDINGS.md').write_text('\n'.join(md))
emit('VARIANT-RETENTION.json', {'schema': 'bootstrap-variant-retention/v1',
    'status': 'ALL_NOT_RUN_NOT_EXPANDED_INTO_EXECUTION_RECORDS',
    'exact_O02_text': oracle[oracle.index('## O-02:'):oracle.index('## O-03:')],
    'exact_O03_text': oracle[oracle.index('## O-03:'):oracle.index('## O-04:')],
    'all_other_common_oracles': {'path': str(DESIGN / 'ORACLES.md'), 'sha256': sha(DESIGN / 'ORACLES.md')},
    'cases': [{k: c[k] for k in ['case_id', 'common_oracles', 'variant_profiles', 'activities',
                                'proof_tracks', 'platform_roles', 'network_failure_profiles', 'test_layers', 'scope']}
              | {'status': 'NOT_RUN'} for c in cases],
    'rule': 'Before actual case execution expand every applicable frozen variant, retaining blocked/unavailable variants explicitly; no fabricated automatic coverage from inventory'})
emit('OWNERSHIP.json', {'schema': 'bootstrap-wiring-ownership/v1',
    'designer': '/root/qa_bootstrap_fresh', 'whole_design_freeze_owner': '/root',
    'freeze_sha256': FREEZE, 'designer_historical_isolation': 'REQUIREMENTS_ONLY_THROUGH_FREEZE',
    'wiring_author_and_post_freeze_executor_role': '/root/qa_bootstrap_fresh',
    'explicit_transition': {'path': 'PHASE-TRANSITION.json', 'sha256': sha(STAGE / 'PHASE-TRANSITION.json')},
    'current_context_source_blind': False, 'application_implementer_role_authorized': False,
    'actual_execution_performed': False, 'future_run_executor': 'UNASSIGNED_NOT_RUN',
    'different_agent_reviewer': 'UNASSIGNED_REQUIRED', 'independently_approved': False,
    'component_implementers': [{'component': name, 'implementer': 'UNESTABLISHED',
                               'reason': 'No permitted ownership evidence establishing actual implementation author was inspected'}
                              for name in ['Room initializer/security store', 'Offline installation contracts/consumer',
                                           'JVM crypto/password factory', 'JVM grouped master service',
                                           'Native root/custody/OS supervision provider', 'Staged recovery quarantine']],
    'note': 'No attribution inferred from agent task names, coordination summaries, comments, or access to another agent design/review.'})
emit('STAGING-STATUS.json', {'schema': 'bootstrap-wiring-status/v1', 'timestamp_utc': NOW,
    'status': 'SOURCE_ONLY_HOLD_DIFFERENT_AGENT_REVIEW_REQUIRED', 'summary': summary,
    'compilation': 'NOT_RUN', 'integration': 'NOT_PERFORMED', 'application_test_native_execution': 'NOT_RUN',
    'independent_review': 'PENDING', 'heavy_slot': 'NOT_GRANTED', 'central_backend': 'HELD_NOT_RUN',
    'synthetic_app_data_created': False, 'native_provider_supplied': False, 'approved_F_PKG_supplied': False,
    'network_dependency_git_build_work': 'NONE', 'production_guard_build_frozen_design_writes': 'NONE',
    'allowed_write_directory': str(STAGE), 'next_step': 'Different-agent review and lead disposition; then HOLD until explicit bounded admission'})
print(json.dumps({'static_authoring': 'COMPLETE', 'summary': summary,
                  'production_read_search_files_pinned': len(source_entries),
                  'possible_test_search_inputs_metadata_only': len(test_metadata)}))
