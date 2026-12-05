#!/usr/bin/env python3
"""Static packet integrity/traceability checks ONLY. Never compiles or executes application code.

--write writes the static receipt before sealing. --verify-seal checks a completed seal read-only.
This script's success is not case, security, compiler, native or business acceptance.
"""
import argparse
import csv
import hashlib
import json
import re
from datetime import datetime, timezone
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument('--write', action='store_true')
parser.add_argument('--verify-seal', action='store_true')
args = parser.parse_args()
STAGE = Path(__file__).resolve().parents[1]
DESIGN = Path('/root/projects/ukkera/ukkera-pos-independent-qa/designs/bootstrap-fresh-v1')
EXPECTED = Path('/root/projects/ukkera/ukkera-pos-independent-qa/wiring/bootstrap-fresh-v1/v1-STAGED')
FREEZE = 'be1d50dc32096d01b44f25f035db96d1936dbc5a4d88a66235c54f6dfa97f609'
assert STAGE == EXPECTED
assert not (args.write and (STAGE / 'SOURCE-SEAL.json').exists()), 'Do not rewrite a sealed stage'


def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()


def read(name, root=STAGE):
    return json.loads((root / name).read_text())


assert sha(DESIGN / 'FREEZE-MANIFEST.json') == FREEZE
freeze = read('FREEZE-MANIFEST.json', DESIGN)
assert len(freeze['files']) == 16 and len(freeze['inputs']) == 12
for name, pin in freeze['files'].items():
    p = DESIGN / name
    assert sha(p) == pin['sha256'] and p.stat().st_size == pin['bytes'], name
for pin in freeze['inputs']:
    assert sha(Path(pin['path'])) == pin['sha256'], pin['path']
cases = read('cases.json', DESIGN)['cases']
mapping = read('action-assertion-map.json', DESIGN)['cases']
bindings = read('CASE-BINDINGS.json')
assert len(cases) == len(mapping) == len(bindings['cases']) == 68
actions, assertions, case_ids = set(), set(), set()
for case, mapped, binding in zip(cases, mapping, bindings['cases']):
    cid = case['case_id']
    assert cid not in case_ids
    case_ids.add(cid)
    assert binding['frozen_case_unchanged'] == case
    assert binding['case_id'] == mapped['case_id'] == cid
    assert case['status'] == binding['status'] == 'NOT_RUN'
    assert binding['full_case_executable_with_present_inputs'] is False
    assert binding['frozen_dependency_refs'] == case['ambiguity_dependencies']
    for key, originals, id_key, collected in [
            ('actions', case['inputs_and_actions'], 'action_id', actions),
            ('assertions', case['observable_assertions'], 'assertion_id', assertions)]:
        assert len(binding[key]) == len(mapped[key]) == len(originals)
        for row, frozen_row, text in zip(binding[key], mapped[key], originals):
            assert row['frozen_record'] == frozen_row
            assert frozen_row['text'] == text
            assert hashlib.sha256(text.encode()).hexdigest() == frozen_row['text_sha256']
            assert row['status'] == frozen_row['status'] == 'NOT_RUN'
            assert row['full_original_action_or_assertion_covered'] is False
            assert row['frozen_dependency_refs'] == case['ambiguity_dependencies']
            assert frozen_row[id_key] not in collected
            collected.add(frozen_row[id_key])
assert len(actions) == 144 and len(assertions) == 202
with (DESIGN / 'original141-scope.csv').open(newline='') as f:
    assert len(list(csv.DictReader(f))) == 141
assert bindings['original141_trace']['sha256'] == sha(DESIGN / 'original141-scope.csv')

plans = read('SLICE-PLAN.json')['slices']
assert len(plans) == 5
plan_ids = {p['slice_id'] for p in plans}
assert len(plan_ids) == 5
target_actions = {a for p in plans for a in p['action_ids']}
target_assertions = {p['assertion_id'] for p in plans}
assert target_actions <= actions and target_assertions <= assertions
assert len(target_actions) == 6 and len(target_assertions) == 4
assert len({p['case_id'] for p in plans}) == 4
map_assertions = {a['assertion_id']: a for c in mapping for a in c['assertions']}
for p in plans:
    assert p['status'] == p['compilation'] == 'NOT_RUN'
    assert not p['full_case_covered'] and not p['full_assertion_covered']
    a = map_assertions[p['assertion_id']]
    assert p['whole_assertion_text_unchanged'] == a['text']
    assert p['assertion_text_sha256'] == a['text_sha256']
for b in bindings['cases']:
    assert set(b['slice_refs']) <= plan_ids
    for row in b['actions'] + b['assertions']:
        assert set(row['slice_refs']) <= plan_ids

dependencies = read('DEPENDENCIES.json')
assert dependencies['frozen_dependencies_unchanged'] == read('ambiguities.json', DESIGN)['ambiguities']
assert len(dependencies['frozen_dependencies_unchanged']) == 14
assert dependencies['closed_dependencies'] == []
gap_ids = {g['gap_id'] for g in dependencies['wiring_gaps']}
for p in plans:
    assert set(p['wiring_prerequisite_refs']) <= gap_ids
for b in bindings['cases']:
    assert set(b['wiring_gap_refs']) <= gap_ids

variants = read('VARIANT-RETENTION.json')
oracle = (DESIGN / 'ORACLES.md').read_text()
assert variants['exact_O02_text'] == oracle[oracle.index('## O-02:'):oracle.index('## O-03:')]
assert variants['exact_O03_text'] == oracle[oracle.index('## O-03:'):oracle.index('## O-04:')]
for c, v in zip(cases, variants['cases']):
    for key, value in v.items():
        assert value == ('NOT_RUN' if key == 'status' else c[key])

source_manifest = read('SOURCE-READ-MANIFEST.json')
assert source_manifest['tested_source'] is None and source_manifest['compiled_runtime'] is None
assert not source_manifest['full_cut_fingerprint_independently_recomputed']
source_entries = source_manifest['files']
source_paths = {f['relative_path'] for f in source_entries}
assert len(source_paths) == len(source_entries)
for f in source_entries:
    # Only production paths: NEVER hash the disclosed test-search candidate inputs.
    assert '.workspace' not in f['path'] and not re.search(r'/[^/]*Test/', f['path'])
    assert sha(Path(f['path'])) == f['sha256_at_stage_assembly'], f['relative_path']
    assert Path(f['path']).stat().st_size == f['bytes']
apis = read('API-CATALOGUE.json')['apis']
api_ids = {a['api_id'] for a in apis}
for a in apis:
    assert set(a['source_paths']) <= source_paths, a['api_id']
for b in bindings['cases']:
    assert set(b['api_candidate_refs'] + b['related_but_insufficient_api_refs']) <= api_ids
for p in plans:
    assert set(p['api_refs']) <= api_ids

inventory = read('READ-INVENTORY.json')
assert not inventory['perfect_executor_allowlist_compliance_claimed']
assert {i['id'] for i in inventory['boundary_incidents']} == {'BFW-READ-01', 'BFW-READ-02'}
for item in inventory['instruction_reads']:
    assert sha(Path(item['path'])) == item['sha256']
ownership = read('OWNERSHIP.json')
assert ownership['designer'] == ownership['wiring_author_and_post_freeze_executor_role'] == '/root/qa_bootstrap_fresh'
assert not ownership['current_context_source_blind'] and not ownership['independently_approved']
assert all(c['implementer'] == 'UNESTABLISHED' for c in ownership['component_implementers'])
phase = read('PHASE-TRANSITION.json')
assert phase['written_before_any_application_source_access'] and not phase['first_application_source_access_has_occurred']
assert phase['freeze_sha256'] == FREEZE
assert ownership['explicit_transition']['sha256'] == sha(STAGE / 'PHASE-TRANSITION.json')

kotlin_paths = sorted((STAGE / 'src').glob('*.kt'))
assert len(kotlin_paths) == 3
kotlin = '\n'.join(p.read_text() for p in kotlin_paths)
code_anchors = set(re.findall(r'BF-[A-Z]+-\d{3}-(?:ACT|OBS)-\d{3}', kotlin))
assert code_anchors <= actions | assertions
assert target_actions | target_assertions <= code_anchors
for p in plans:
    assert p['slice_id'] in kotlin
for token in ['VerifiedInstallationHuman(', 'VerifiedInstallationTarget(', 'VerifiedInstallationCustody(',
              'VerifiedLocalBranchInstallationCeremony(', 'KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT',
              'LocalProvisioningPermit(', '.facts()', '.localSecurity()', 'INSERT INTO', 'UPDATE branch_authority']:
    assert token not in kotlin, 'Forbidden accepting/seed construction marker: ' + token
for token in ['InstalledOfflineInstallationContext.verifyInstalled(', 'buildMasterRoom(Room.databaseBuilder<MasterRoomDatabase>(',
              'security.createOfflineBranchInitializer(current)', 'initializer.initialize(binding.definition, password)',
              'initializer.lookup(inputs.definition)', 'password.fill', 'room.close()']:
    assert token in kotlin, 'Expected concrete production call missing: ' + token
pattern = read('fixtures.json', DESIGN)['identity_policy']['auth']['synthetic_canary_input_pattern']
for p in STAGE.rglob('*'):
    if p.is_file() and p.suffix in {'.json', '.md', '.kt', '.py'}:
        assert pattern not in p.read_text(), 'Do not copy fixture credential pattern into packet: ' + p.name

status = read('STAGING-STATUS.json')
assert status['compilation'] == status['application_test_native_execution'] == 'NOT_RUN'
assert status['integration'] == 'NOT_PERFORMED' and status['central_backend'] == 'HELD_NOT_RUN'
assert status['summary'] == bindings['summary']
assert all(status['summary'][k] == 0 for k in ['full_cases_executable_now', 'cases_run', 'actions_run',
    'assertions_run', 'full_cases_passed', 'full_assertions_passed'])

seal_checked = False
if args.verify_seal:
    seal = read('SOURCE-SEAL.json')
    assert seal['freeze_sha256'] == FREEZE
    expected_names = set(seal['files']) | {'SOURCE-SEAL.json', 'SHA256SUMS'}
    actual_names = {p.relative_to(STAGE).as_posix() for p in STAGE.rglob('*') if p.is_file()}
    assert actual_names == expected_names
    assert all(((STAGE / name).stat().st_mode & 0o222) == 0 for name in expected_names)
    for name, pin in seal['files'].items():
        p = STAGE / name
        assert sha(p) == pin['sha256'] and p.stat().st_size == pin['bytes'], name
        assert (p.stat().st_mode & 0o222) == 0, name + ' is writable'
    sums = {}
    for line in (STAGE / 'SHA256SUMS').read_text().splitlines():
        digest, name = line.split('  ', 1)
        assert name not in sums
        sums[name] = digest
    assert set(sums) == set(seal['files']) | {'SOURCE-SEAL.json'}
    for name, digest in sums.items():
        assert sha(STAGE / name) == digest
    seal_checked = True

result = {
    'schema': 'bootstrap-static-packet-validation/v1',
    'timestamp_utc': datetime.now(timezone.utc).isoformat(),
    'status': 'STATIC_STRUCTURE_HASH_REFERENCE_CHECKS_SUCCEEDED_ONLY',
    'frozen_authored_files_verified': 16, 'frozen_declared_input_references_verified': 12,
    'freeze_sha256': FREEZE, 'cases': 68, 'actions': 144, 'assertions': 202, 'original_rows': 141,
    'partial_candidate_slices': 5, 'targeted_actions': 6, 'targeted_assertions': 4, 'targeted_cases': 4,
    'production_read_search_files_rehashed': len(source_entries),
    'frozen_dependencies_open': 14, 'wiring_gaps': len(gap_ids),
    'seal_checked_read_only': seal_checked,
    'source_compilation_or_typecheck': 'NOT_RUN', 'application_test_native_execution': 'NOT_RUN',
    'test_bodies_read_or_hashed_by_this_validator': False,
    'perfect_executor_read_allowlist_claimed': False, 'read_boundary_review': 'REQUIRED_PENDING',
    'independent_review': 'PENDING', 'central_backend': 'HELD_NOT_RUN',
    'full_assertions_passed': 0, 'full_cases_passed': 0,
    'limit': 'Text/JSON/hash/static-call-marker checks do not establish Kotlin compatibility, runtime behavior, native qualification or acceptance',
}
if args.write:
    (STAGE / 'STATIC-VALIDATION.json').write_text(json.dumps(result, indent=2) + '\n')
print(json.dumps(result))
