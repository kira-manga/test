#!/usr/bin/env python3
"""File-only provenance/reference validation. Never imports or executes POS code."""

import argparse
import hashlib
import json
from pathlib import Path


QA = Path('/root/projects/ukkera/ukkera-pos-independent-qa')
FREEZE = QA / 'freezes/physical-observation-v1'
WIRING = QA / 'wiring/physical-observation-v1'
APP = Path('/root/projects/ukkera/ukkera-pos')
EXPECTED_MANIFEST = '6faa8ea4fcaa9d934458c5a240a38fc0e6a8316528af7ad528ac055e19d98b4a'


def sha(data):
    return hashlib.sha256(data).hexdigest()


def object_sha(value):
    return sha(json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(',', ':')).encode())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--report', required=True, type=Path,
                        help='New report path inside a unique physical-observation preparation packet')
    args = parser.parse_args()
    report = args.report.absolute()
    boundary = QA / 'executions/physical-observation-v1'
    if (report != report.resolve() or not report.is_relative_to(boundary)
            or report.exists() or report.is_symlink()):
        raise SystemExit('Refuse report outside assigned execution tree or overwriting existing evidence')
    if not report.parent.is_dir():
        raise SystemExit('Create and document a unique preparation packet first')
    errors = []
    reads = []

    def require(condition, detail):
        if not condition:
            errors.append(detail)

    def read(path):
        raw = path.read_bytes()
        reads.append({'path': str(path), 'sha256': sha(raw), 'bytes': len(raw),
                      'purpose': 'file-only wiring validation; no application execution'})
        return raw

    def document(path):
        return json.loads(read(path))

    manifest_raw = read(FREEZE / 'FREEZE-MANIFEST.json')
    require(sha(manifest_raw) == EXPECTED_MANIFEST, 'Freeze manifest digest changed')
    manifest = json.loads(manifest_raw)
    for row in manifest['files']:
        path = FREEZE / row['path']
        require(path.is_relative_to(FREEZE) and '..' not in Path(row['path']).parts,
                'Invalid frozen path: ' + row['path'])
        raw = read(path)
        require(len(raw) == row['bytes'] and sha(raw) == row['sha256'],
                'Frozen file changed: ' + row['path'])
    frozen_cases = document(FREEZE / 'cases.json')['cases']
    frozen_variants = document(FREEZE / 'variants.json')['variants']
    cases = {c['id']: c for c in frozen_cases}
    variants = {v['id']: v for v in frozen_variants}
    catalogue = document(WIRING / 'route-catalogue.json')
    case_matrix = document(WIRING / 'case-route-matrix.json')
    variant_matrix = document(WIRING / 'variant-route-matrix.json')
    blocker_doc = document(WIRING / 'blockers.json')
    routes = {r['id']: r for r in catalogue['routes']}
    blockers = {b['id'] for b in blocker_doc['blockers']}
    require(len(routes) == len(catalogue['routes']), 'Duplicate route ID')
    require(len(blockers) == len(blocker_doc['blockers']), 'Duplicate blocker ID')

    def refs(values, allowed, label):
        require(len(values) == len(set(values)), label + ': duplicate reference')
        for value in values:
            require(value in allowed, label + ': missing reference ' + value)

    source_paths = {}
    for route in catalogue['routes']:
        refs(route['blocker_refs'], blockers, route['id'])
        source = route['source']
        path = Path(source['path'])
        allowed = path.is_relative_to(APP) and '/src/' in str(path) and not any(
            'test' in part.lower() or part == 'build' for part in path.relative_to(APP).parts
        )
        require(allowed, route['id'] + ': non-production source path')
        if not allowed:
            continue
        raw = read(path)
        require(sha(raw) == source['sha256'] and len(raw) == source['bytes'],
                route['id'] + ': mapped source changed; rebind separately before execution')
        source_paths[str(path)] = sha(raw)
        lines = raw.decode().splitlines()
        for anchor in source['anchors']:
            n = anchor['line']
            require(0 < n <= len(lines) and anchor['needle'] in lines[n - 1],
                    route['id'] + ': source anchor changed')
        require(route['mapping_status'] == 'PRODUCTION_INTERFACE_IDENTIFIED_ONLY_NOT_EXECUTED',
                route['id'] + ': invalid runtime claim')

    require(case_matrix['freeze_manifest_sha256'] == EXPECTED_MANIFEST, 'Case matrix freeze ID')
    require(case_matrix['frozen_cases_file_sha256'] == sha(read(FREEZE / 'cases.json')),
            'Case matrix frozen source hash')
    require({c['case_id'] for c in case_matrix['cases']} == set(cases), 'Case ID coverage')
    require(len(case_matrix['cases']) == len(cases) == 71, 'Case count')
    assertion_ids = []
    for mapped in case_matrix['cases']:
        original = cases[mapped['case_id']]
        require(mapped['frozen_case_sha256'] == object_sha(original), mapped['case_id'] + ': case digest')
        for key in ('fixture_refs', 'scenario_refs', 'gate_refs', 'layers', 'required_variant_refs'):
            require(mapped[key] == original[key], mapped['case_id'] + ': changed ' + key)
        refs(mapped['production_command_capability_refs'], routes, mapped['case_id'])
        refs(mapped['blocker_refs'], blockers, mapped['case_id'])
        require(mapped['case_status'] == 'NOT_RUN_NO_COMPLETE_CASE_PASS', mapped['case_id'] + ': status')
        originals = {a['id']: a for a in original['assertions']}
        require({a['assertion_id'] for a in mapped['assertions']} == set(originals),
                mapped['case_id'] + ': assertion coverage')
        for assertion in mapped['assertions']:
            aid = assertion['assertion_id']
            source = originals[aid]
            assertion_ids.append(aid)
            require(assertion['frozen_assertion_sha256'] == object_sha(source), aid + ': assertion digest')
            require(assertion['frozen_expected'] == source['expected'], aid + ': changed expected text')
            require(assertion['required_variant_refs'] == original['required_variant_refs'], aid + ': variants')
            refs([b['route_id'] for b in assertion['production_read_bindings']], routes, aid + ': read binding')
            refs(assertion['case_action_context_refs'], routes, aid + ': case command context')
            for key in ('baseline_observation_blocker_refs', 'enclosing_case_blocker_refs', 'mandatory_variant_blocker_refs'):
                refs(assertion[key], blockers, aid + ': ' + key)
            require(assertion['execution_status'] == 'NOT_RUN' and assertion['assertion_result'] is None,
                    aid + ': invalid execution claim')
    require(len(assertion_ids) == len(set(assertion_ids)) == 285, 'Assertion unique count')
    require(case_matrix['fully_executable_complete_cases'] == 0 and not case_matrix['currently_authorized_execution'],
            'Unsupported executable/authorization claim')
    require(variant_matrix['freeze_manifest_sha256'] == EXPECTED_MANIFEST, 'Variant freeze ID')
    require({v['variant_id'] for v in variant_matrix['rows']} == set(variants), 'Variant ID coverage')
    require(len(variant_matrix['rows']) == len(variants) == 14, 'Variant count')
    for row in variant_matrix['rows']:
        original = variants[row['variant_id']]
        require(row['frozen_definition'] == original and row['frozen_variant_sha256'] == object_sha(original),
                row['variant_id'] + ': changed variant')
        refs(row['production_route_refs'], routes, row['variant_id'])
        refs(row['blocker_refs'], blockers, row['variant_id'])
        expected_cases = [c['id'] for c in frozen_cases if row['variant_id'] in c['required_variant_refs']]
        expected_assertions = [a['id'] for c in frozen_cases if row['variant_id'] in c['required_variant_refs'] for a in c['assertions']]
        require(row['case_refs'] == expected_cases and row['assertion_refs'] == expected_assertions,
                row['variant_id'] + ': case/assertion mapping')
        require(row['execution_status'] == 'NOT_RUN' and row['result'] is None, row['variant_id'] + ': status')

    probe = document(WIRING / 'probe-index.json')
    require(probe['freeze_manifest_sha256'] == EXPECTED_MANIFEST, 'Probe freeze ID')
    require(probe['status'] == 'SOURCE_AUTHORED_NOT_COMPILED_NOT_EXECUTED', 'Probe status')
    require(not probe['compiler_invoked'] and not probe['application_or_native_execution_performed']
            and not probe['heavy_slot_granted'] and probe['case_passes'] == 0,
            'Unsupported probe compilation/execution/slot/result claim')
    require(probe['completed_executable_assertions'] == [] and probe['case_schedules'] == []
            and probe['assertion_results'] == [], 'Probe must not invent executable case coverage')
    require(probe['baseline_candidate_assertion_ref'] in assertion_ids, 'Probe candidate assertion ID')
    authored_paths = set()
    kotlin_names = set()
    for entry in probe['authored_files']:
        relative = Path(entry['path'])
        path = WIRING / relative
        valid = (not relative.is_absolute() and '..' not in relative.parts
                 and path.is_relative_to(WIRING / 'probe') and path.resolve() == path)
        require(valid, 'Probe authored path invalid: ' + entry['path'])
        if not valid:
            continue
        require(entry['path'] not in authored_paths, 'Probe duplicate authored path')
        authored_paths.add(entry['path'])
        raw = read(path)
        require(sha(raw) == entry['sha256'] and len(raw) == entry['bytes'],
                'Probe authored file changed: ' + entry['path'])
        if path.suffix == '.kt':
            kotlin_names.add(path.name)
            require(entry['kind'] == 'KOTLIN_SOURCE_UNCOMPILED', 'Probe Kotlin source status')
    actual_probe_paths = {str(p.relative_to(WIRING)) for p in (WIRING / 'probe').rglob('*') if p.is_file()}
    require(authored_paths == actual_probe_paths, 'Probe authored-file inventory mismatch')
    require(len(kotlin_names) == 5, 'Probe Kotlin source count')
    require({row['file'] for row in probe['adapter_route_refs']} == kotlin_names,
            'Probe source-to-route coverage')
    for row in probe['adapter_route_refs']:
        refs(row['routes'], routes, 'Probe routes: ' + row['file'])
    probe_sources = set()
    for source in probe['direct_production_interface_sources']:
        path = Path(source['path'])
        allowed = path.is_relative_to(APP) and '/src/' in str(path) and not any(
            'test' in part.lower() or part == 'build' for part in path.relative_to(APP).parts
        )
        require(allowed and path.resolve() == path, 'Probe non-production interface dependency')
        if not allowed:
            continue
        require(str(path) not in probe_sources, 'Probe duplicate interface dependency')
        probe_sources.add(str(path))
        raw = read(path)
        require(sha(raw) == source['sha256'] and len(raw) == source['bytes'],
                'Probe source changed; rebind separately before execution: ' + source['relative_path'])
        lines = raw.decode().splitlines()
        for anchor in source['anchors']:
            n = anchor['line']
            require(0 < n <= len(lines) and anchor['needle'] in lines[n - 1],
                    'Probe source anchor changed: ' + source['relative_path'])
    binding = document(WIRING / 'probe/binding-requirements.json')
    require(binding['status'] == 'UNSUPPLIED_NOT_AUTHORIZED_NOT_RUN'
            and not binding['full_case_runnable'] and not binding['compiler_invoked']
            and not binding['application_or_native_execution_performed']
            and binding['assertion_results'] == [] and binding['case_passes'] == 0,
            'Unsupported binding-requirements execution claim')

    result = {'schema': 'file-only-wiring-check/v1',
              'status': 'STRUCTURALLY_CONSISTENT_NOT_EXECUTED' if not errors else 'MAPPING_CORRECTION_REQUIRED_NOT_EXECUTED',
              'freeze_manifest_sha256': EXPECTED_MANIFEST, 'frozen_files_verified': len(manifest['files']),
              'cases': len(cases), 'assertions': len(assertion_ids), 'variants': len(variants),
              'production_routes': len(routes), 'mapped_source_files': len(source_paths),
              'probe_authored_files': len(authored_paths), 'probe_kotlin_source_files': len(kotlin_names),
              'probe_direct_interface_source_files': len(probe_sources),
              'kotlin_compilation_performed': False,
              'case_passes': 0, 'application_execution_performed': False, 'errors': errors,
              'exact_file_readback': reads}
    with report.open('x') as handle:
        json.dump(result, handle, ensure_ascii=False, indent=2)
        handle.write('\n')
    print(json.dumps({k: v for k, v in result.items() if k != 'exact_file_readback'}, indent=2))
    return bool(errors)


if __name__ == '__main__':
    raise SystemExit(main())
