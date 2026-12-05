#!/usr/bin/env python3
"""Create-only, additive trace metadata. Never writes or derives test expectations."""
from pathlib import Path
from datetime import datetime, timezone
from collections import Counter, defaultdict
import csv
import hashlib
import importlib.util
import json
import shutil

QA = Path('/root/projects/ukkera/ukkera-pos-independent-qa')
APP = Path('/root/projects/ukkera/ukkera-pos')
BASE = QA / 'executions/traceability-v3-STAGED/projection'
FREEZE = QA / 'freezes/physical-observation-v1'
OUT = Path(__file__).parent / 'projection-v2'
SOURCE = '4add67deee1863777d8297ed2db66ba0d4414dc2a65fc8b6f5445111e34b3ff4'
SUITE = 'physical-observation-v1'
FROZEN_SHA = '6faa8ea4fcaa9d934458c5a240a38fc0e6a8316528af7ad528ac055e19d98b4a'
BUILD = APP / '.workspace/evidence/local-delivery-20261024/20261024T222206.779283Z-ui-build-1e2ac64ae81949a98cb989530d43bd6c'
pins = {}


def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()


def ref(p, pointer=None):
    result = {'path': str(p), 'sha256': sha(p), 'bytes': p.stat().st_size}
    pins[str(p)] = {**result, 'mode': p.stat().st_mode & 0o777}
    return {**result, **({'json_pointer': pointer} if pointer is not None else {})}


def read(p):
    ref(p)
    return json.loads(p.read_text())


def table(p):
    ref(p)
    with p.open(newline='') as f:
        reader = csv.DictReader(f)
        return reader.fieldnames, list(reader)


def save(name, value):
    p = OUT / name
    p.parent.mkdir(parents=True, exist_ok=True)
    with p.open('x') as f:
        json.dump(value, f, indent=2, sort_keys=True)
        f.write('\n')


def cell(value):
    return json.dumps(value, separators=(',', ':'), sort_keys=True) if not isinstance(value, str) else value


def write_table(name, fields, rows):
    p = OUT / name
    p.parent.mkdir(parents=True, exist_ok=True)
    with p.open('x', newline='') as f:
        w = csv.DictWriter(f, fieldnames=fields, lineterminator='\n')
        w.writeheader()
        w.writerows({k: cell(row[k]) for k in fields} for row in rows)
    with p.open(newline='') as f:
        actual = list(csv.DictReader(f))
    assert len(actual) == len(rows)
    return {'path': name, 'fields': fields, 'rows': len(rows), 'sha256': sha(p), 'bytes': p.stat().st_size}


def verify_members(root, manifest):
    rows = manifest['files']
    if isinstance(rows, dict):
        rows = [{'path': k, **v} for k, v in rows.items()]
    for r in rows:
        p = root / r['path']
        assert not p.is_symlink() and sha(p) == r['sha256'] and p.stat().st_size == r['bytes'], p


def main():
    base_disposition = QA / 'executions/traceability-v3-LEAD-DISPOSITION.json'
    disposition = read(base_disposition)
    assert disposition['status'] == 'ACCEPTED_METADATA_WITH_EXACT_HISTORICAL_23DE_PARTIAL_LINKS_ONLY'
    base_manifest = read(BASE / 'OUTPUT-MANIFEST.json')
    assert sha(BASE / 'OUTPUT-MANIFEST.json') == disposition['sidecar_projection_manifest_sha256']
    verify_members(BASE, base_manifest)
    freeze_manifest = read(FREEZE / 'FREEZE-MANIFEST.json')
    assert sha(FREEZE / 'FREEZE-MANIFEST.json') == FROZEN_SHA
    verify_members(FREEZE, freeze_manifest)
    assert (freeze_manifest['cases'], freeze_manifest['assertions']) == (71, 285)
    spec = importlib.util.spec_from_file_location('local_fingerprint', APP / 'tools/verify_local.py')
    local = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(local)
    live = local.local_fingerprint(APP)
    assert live['sha256'] == SOURCE and len(live['files']) == 591
    build_manifest = read(BUILD / 'packet-manifest.json')
    verify_members(BUILD, build_manifest)
    assert read(BUILD / 'source-before.json') == read(BUILD / 'source-after.json') == live
    build = read(BUILD / 'verification.json')
    assert build['status'] == 'PASS_LOCAL_COMPILE_ONLY_NOT_TESTED_NOT_APPLICATION_ACCEPTANCE' and not build['tests']
    transition_path = QA / 'executions/physical-observation-v1/20261024T222003Z-preparation/PHASE-TRANSITION.json'
    transition = read(transition_path)
    assert transition['freeze_manifest_sha256'] == FROZEN_SHA and not transition['production_inspected_before_this_record']

    old_suites = read(BASE / 'SUITE-REGISTRY.json')
    case_fields, owners = table(BASE / 'joins/CASE-OWNERSHIP.csv')
    assertion_fields, assertions = table(BASE / 'joins/CASE-ASSERTION.csv')
    requirement_fields, requirements = table(BASE / 'joins/REQUIREMENTS.csv')
    _, old_links = table(BASE / 'joins/REQUIREMENT-CASE.csv')
    platform_fields, old_platforms = table(BASE / 'joins/SOURCE-PLATFORM.csv')
    cases = read(FREEZE / 'cases.json')['cases']
    scenario_rows = read(FREEZE / 'scenario-coverage.json')['rows']
    gate_rows = read(FREEZE / 'gate-coverage.json')['rows']
    known_owners = read(FREEZE / 'COMPONENT-OWNERSHIP.json')
    requirement_by_key = {r['requirement_key']: r for r in requirements}
    assert Counter(r['kind'] for r in requirements) == {'features': 105, 'scenarios': 141, 'gates': 79}
    assert len(owners) == 574 and len(assertions) == 2058
    new_links = []
    for i, case in enumerate(cases):
        key = f"{SUITE}:{case['id']}"
        owners.append({'case_key': key, 'suite_id': SUITE, 'designer': '/root/qa_physical_design',
            'assigned_executor': '/root/qa_physical_design', 'whole_case_implementers': ['UNKNOWN'],
            'ownership_scope': 'Exact known component authors in frozen COMPONENT-OWNERSHIP; whole-case authorship is not inferred',
            'exact_executed_components_only': 'NONE: design frozen before executor transition, no execution admitted'})
        case_ref = ref(FREEZE / 'cases.json', f'/cases/{i}')
        for j, assertion in enumerate(case['assertions']):
            akey = f'{key}/assertions/{j}'
            assertions.append({'case_key': key, 'assertion_key': akey,
                'assertion_instance_key': f"{SUITE}@{FROZEN_SHA}:{case['id']}/assertions/{j}",
                'native_assertion_id': assertion['id'], 'id_kind': 'DESIGNER_ASSIGNED',
                'frozen_assertion_ref': ref(FREEZE / 'cases.json', f'/cases/{i}/assertions/{j}'),
                'full_frozen_case_ref': case_ref})
        for field, prefix in [('scenario_refs', 'SCENARIO'), ('gate_refs', 'GATE')]:
            for rid in case[field]:
                requirement_key = f'{prefix}:{rid}'
                assert requirement_key in requirement_by_key
                akeys = [f'{key}/assertions/{j}' for j, a in enumerate(case['assertions']) if rid in a[field]]
                new_links.append({'requirement_key': requirement_key, 'case_key': key,
                    'assertion_keys': akeys, 'basis_ref': case_ref,
                    'derivation': 'DESIGNER_EXPLICIT_CASE_AND_ASSERTION_REFERENCES',
                    'complete_coverage_claim': False,
                    'precision': 'Contribution anchors only; all original variants, numeric fixtures and residuals remain required'})
    assert len(owners) == len({r['case_key'] for r in owners}) == 645
    assert len(assertions) == len({r['assertion_key'] for r in assertions}) == 2343
    case_keys = {r['case_key'] for r in owners}
    assert all(a['case_key'] in case_keys for a in assertions)
    assert len(scenario_rows) == 141 and len(gate_rows) == 79
    for rows, idfield, prefix, field in [(scenario_rows, 'scenario_id', 'SCENARIO', 'scenario_refs'), (gate_rows, 'gate_id', 'GATE', 'gate_refs')]:
        for row in rows:
            assert f"{prefix}:{row[idfield]}" in requirement_by_key
            assert set(row['case_refs']) == {c['id'] for c in cases if row[idfield] in c[field]}

    OUT.mkdir(mode=0o700)
    shutil.copyfile(Path(__file__), OUT / 'generator.py')
    save('SOURCE.json', live)
    save('BASELINE.json', {'projection_manifest': ref(BASE / 'OUTPUT-MANIFEST.json'),
        'lead_disposition': ref(base_disposition), 'meaning': 'Immutable historical baseline retained by exact reference; no historical status transferred to this source',
        'new_execution_evidence': False, 'historical23de_partial_cases': 13, 'historical23de_partial_assertions': 33,
        'original_v3_pending_labels_preserved': True})
    save('BUILD-NOT-TEST-EVIDENCE.json', {'packet': ref(BUILD / 'packet-manifest.json'),
        'verification': ref(BUILD / 'verification.json'), 'source': SOURCE, 'status': build['status'],
        'independent_test_or_application_acceptance': False})
    suites = old_suites['suites'] + [{'suite_id': SUITE, 'suite_instance_key': f'{SUITE}@{FROZEN_SHA}',
        'designer': '/root/qa_physical_design', 'executor': '/root/qa_physical_design',
        'freeze_manifest_ref': ref(FREEZE / 'FREEZE-MANIFEST.json'), 'case_file_ref': ref(FREEZE / 'cases.json'),
        'case_count': 71, 'assertion_count': 285, 'complete_case_passes': 0,
        'authored_draft_labels_preserved': True, 'executor_transition_ref': ref(transition_path)}]
    save('SUITE-REGISTRY.json', {'schema': 'additive-six-suite-inventory/v1', 'suites': suites,
        'inventory_totals': {'suites': 6, 'cases': 645, 'assertions': 2343},
        'complete_case_or_assertion_passes': 0, 'inventory_is_not_execution': True,
        'status': 'PROPOSED_METADATA_PENDING_INDEPENDENT_REVIEW'})
    save('KNOWN-COMPONENT-OWNERSHIP.json', {'physical_suite': known_owners,
        'basis': ref(FREEZE / 'COMPONENT-OWNERSHIP.json'),
        'historical_exact_executed_component_ownership': ref(BASE / 'joins/EVIDENCE-OWNERSHIP.csv'),
        'no_whole_case_implementer_inference': True, 'not_all_components_complete': True})
    for filename in ['scenario-coverage.json', 'gate-coverage.json', 'CLARIFICATIONS.md', 'GATES-AND-DEFERRALS.md', 'COMPONENT-OWNERSHIP.json']:
        (OUT / 'physical-originals').mkdir(exist_ok=True)
        ref(FREEZE / filename)
        shutil.copyfile(FREEZE / filename, OUT / 'physical-originals' / filename)
    tables = []
    tables.append(write_table('joins/REQUIREMENTS.csv', requirement_fields, requirements))
    assert (OUT / 'joins/REQUIREMENTS.csv').read_bytes() == (BASE / 'joins/REQUIREMENTS.csv').read_bytes()
    tables.append(write_table('joins/CASE-OWNERSHIP.csv', case_fields, owners))
    tables.append(write_table('joins/CASE-ASSERTION.csv', assertion_fields, assertions))
    tables.append(write_table('joins/PHYSICAL-REQUIREMENT-CASE.csv', list(new_links[0]), new_links))
    by_requirement = defaultdict(set)
    for r in old_links + new_links:
        assert r['requirement_key'] in requirement_by_key and r['case_key'] in case_keys
        by_requirement[r['requirement_key']].add(r['case_key'])
    source_cases = [{'source_fingerprint_sha256': SOURCE, 'case_key': r['case_key'], 'suite_id': r['suite_id'],
        'status': 'NOT_RUN', 'whole_case_pass': False, 'evidence': [],
        'blockers': ['NO_EXACT_SOURCE_INDEPENDENT_EXECUTION', 'ALL_FROZEN_VARIANTS_AND_HARDWARE_GATES_REMAIN', 'ORIGINAL_LOCAL_AND_MIXED_OBLIGATIONS_RETAINED'],
        'source_inheritance': 'NONE'} for r in owners]
    source_assertions = [{'source_fingerprint_sha256': SOURCE, 'case_key': r['case_key'], 'assertion_key': r['assertion_key'],
        'status': 'NOT_RUN', 'full_assertion_pass': False, 'evidence': [], 'source_inheritance': 'NONE'} for r in assertions]
    source_requirements = []
    for r in requirements:
        local_applicable = json.loads(r['local_applicable_verbatim'])
        assert isinstance(local_applicable, bool)
        source_requirements.append({'source_fingerprint_sha256': SOURCE, 'requirement_key': r['requirement_key'],
            'local_status': 'NOT_RUN' if local_applicable else 'CENTRAL_ONLY_DEFERRED_NOT_PASS',
            'central_implementation_and_verification': 'HELD', 'complete_requirement_pass': False,
            'case_anchors_NOT_COMPLETE_COVERAGE': sorted(by_requirement[r['requirement_key']]),
            'local_and_mixed_obligations_retained': True, 'original_obligations': 'joins/REQUIREMENTS.csv; physical-originals/* retain supplementary residuals'})
    platforms = {}
    for row in old_platforms:
        candidate = {**row, 'source_fingerprint_sha256': SOURCE, 'execution_status': 'NOT_RUN', 'hardware_status': 'NOT_VERIFIED'}
        if row['profile_id'] in platforms:
            assert platforms[row['profile_id']] == candidate
        platforms[row['profile_id']] = candidate
    assert len(platforms) == 30
    for name, rows in [('SOURCE-CASE', source_cases), ('SOURCE-ASSERTION', source_assertions), ('SOURCE-REQUIREMENT', source_requirements)]:
        tables.append(write_table('joins/' + name + '.csv', list(rows[0]), rows))
    tables.append(write_table('joins/SOURCE-PLATFORM.csv', platform_fields, list(platforms.values())))
    save('CSV-REGISTRY.json', {'tables': tables, 'JSON_cells': 'json.loads, never eval'})
    save('QUERY-CONTRACT.json', {'source_scope': SOURCE, 'historical_query': 'Resolve BASELINE.json external admitted v3; never combine outcomes across source hashes',
        'requirement_anchors': 'Union baseline joins/REQUIREMENT-CASE.csv with joins/PHYSICAL-REQUIREMENT-CASE.csv. Anchors do not certify coverage.',
        'expectations': 'Resolve unchanged frozen assertion and full case refs; this overlay authors no inputs, assertions or expected values',
        'residuals': 'All old residuals/variants via baseline plus exact physical-originals and frozen variants/fixtures/oracles. No pass/waiver/feature-removal inferred.',
        'new_source': 'All645 cases/2343 assertions NOT_RUN, all30 platform profiles NOT_RUN/NOT_VERIFIED; compiled is not tested',
        'central': 'CENTRAL_ONLY_DEFERRED_NOT_PASS rows retain exact original definitions; mixed local parts remain required',
        'status': 'PROPOSED_METADATA_PENDING_INDEPENDENT_REVIEW'})
    assert local.local_fingerprint(APP) == live
    verify_members(BASE, base_manifest)
    verify_members(FREEZE, freeze_manifest)
    for name, pin in pins.items():
        p = Path(name)
        assert sha(p) == pin['sha256'] and p.stat().st_size == pin['bytes'] and p.stat().st_mode & 0o777 == pin['mode']
    save('INPUT-PINS.json', {'files': pins})
    save('VALIDATION.json', {'utc': datetime.now(timezone.utc).isoformat(), 'proposer': '/root',
        'original': {'features': 105, 'scenarios': 141, 'gates': 79, 'profiles': 30},
        'inventory': {'suites': 6, 'cases': 645, 'assertions': 2343}, 'source': SOURCE,
        'new_case_or_assertion_passes': 0, 'new_execution': False, 'test_expectations_authored_or_changed': False,
        'historical_v3_unchanged': True, 'physical_freeze_unchanged': True,
        'physical_direct_case_anchors': len(new_links), 'exact_live_source_stable': True,
        'central_implementation_and_verification': 'HELD', 'independent_metadata_review': 'PENDING'})
    save('OUTPUT-MANIFEST.json', {'schema': 'additive-traceability-packet/v1', 'files': [
        {'path': p.relative_to(OUT).as_posix(), 'sha256': sha(p), 'bytes': p.stat().st_size}
        for p in sorted(OUT.rglob('*')) if p.is_file()], 'excludes_self_only': True})
    for p in OUT.rglob('*'):
        p.chmod(0o555 if p.is_dir() else 0o444)
    OUT.chmod(0o555)
    print(json.dumps({'projection': str(OUT), 'manifest_sha256': sha(OUT / 'OUTPUT-MANIFEST.json'),
        'cases': 645, 'assertions': 2343, 'new_passes': 0, 'status': 'PROPOSED_METADATA_PENDING_INDEPENDENT_REVIEW'}))


if __name__ == '__main__':
    main()
