#!/usr/bin/env python3
"""Version exact independently authored inputs. Document-only; no application execution."""
from pathlib import Path
from datetime import datetime, timezone
import hashlib
import json
import re
import stat

QA = Path('/root/projects/ukkera/ukkera-pos-independent-qa')
SOURCE = QA / 'designs/physical-observation-v1'
TARGET = QA / 'freezes/physical-observation-v1'
INDEX_SHA = 'fb5a76ac89e4c8464964d8dea0b4378d53af05eed83c5c1a23622acf10a605ad'


def raw(path):
    assert stat.S_ISREG(path.lstat().st_mode) and not path.is_symlink(), str(path)
    return path.read_bytes()


def sha(data):
    return hashlib.sha256(data).hexdigest()


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('xb') as stream:
        stream.write(data)


def save(path, data):
    write(path, (json.dumps(data, indent=2, sort_keys=True, ensure_ascii=False) + '\n').encode())


assert not TARGET.exists()
index_bytes = raw(SOURCE / 'artifact-index.json')
assert sha(index_bytes) == INDEX_SHA
index = json.loads(index_bytes)
assert index['designer'] == '/root/qa_physical_design'
assert index['execution_status'] == 'UNEXECUTED'
names = {entry['path'] for entry in index['files']} | {'artifact-index.json'}
assert len(names) == 13 and {p.name for p in SOURCE.iterdir()} == names
content = {'artifact-index.json': index_bytes}
for entry in index['files']:
    assert '/' not in entry['path'] and '..' not in entry['path']
    body = raw(SOURCE / entry['path'])
    assert sha(body) == entry['sha256'] and len(body) == entry['bytes'], entry['path']
    content[entry['path']] = body
sources = json.loads(content['sources.json'])
assert sources['designer'] == '/root/qa_physical_design'
allowed_prefix = str(QA / 'requirements/original') + '/'
allowed_fixed = {str(QA / 'AGENTS.md'), str(QA / 'requirements/OWNER-DIRECTIVE.md'),
    str(QA / 'requirements/original-manifest.json'),
    str(QA / 'contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md')}
original = {x['path']: x for x in json.loads(raw(QA / 'requirements/original-manifest.json'))['files']}
input_bytes = {}
for item in sources['input_files']:
    name = item['path']
    assert name in allowed_fixed or name.startswith(allowed_prefix), name
    assert not name.endswith('BACKEND_ARCHITECTURE_REVIEW.md') and not name.endswith('backend-review/generator-verification.json')
    p = Path(name)
    body = raw(p)
    assert sha(body) == item['sha256'], name
    if name.startswith(allowed_prefix):
        rel = p.relative_to(QA / 'requirements/original').as_posix()
        assert sha(body) == original[rel]['sha256'] and len(body) == original[rel]['bytes']
    input_bytes[p.relative_to(QA).as_posix()] = body
assert len(input_bytes) == 12

cases = json.loads(content['cases.json'])['cases']
case_map = {case['id']: case for case in cases}
assert len(cases) == len(case_map) == 71
assertions = [a for c in cases for a in c['assertions']]
steps = [s for c in cases for s in c['steps']]
assert len(assertions) == len({a['id'] for a in assertions}) == 285
assert len(steps) == len({s['id'] for s in steps}) == 284
scenario_rows = json.loads(content['scenario-coverage.json'])['rows']
gate_rows = json.loads(content['gate-coverage.json'])['rows']
scenario_map = {r['scenario_id']: r for r in scenario_rows}
gate_map = {r['gate_id']: r for r in gate_rows}
scenario_original = set(re.findall(r'^\|\s*([A-Z][A-Z0-9-]*-\d+)\s*\|',
    raw(QA / 'requirements/original/POS_ACCEPTANCE_SCENARIOS.md').decode(), re.M))
gate_original = set(re.findall(r'^\|\s*(Q-[A-Z0-9-]+-\d+)(?=\s*(?:\||:))',
    raw(QA / 'requirements/original/POS_TEST_AND_QUALITY_PLAN.md').decode(), re.M))
assert len(scenario_rows) == len(scenario_map) == 141 and set(scenario_map) == scenario_original
assert len(gate_rows) == len(gate_map) == 79 and set(gate_map) == gate_original
for case in cases:
    assert case['designer'] == '/root/qa_physical_design' and case['execution_status'] == 'UNEXECUTED'
    assert case['steps'] and case['assertions'] and case['layers']
    assert set(case['scenario_refs']) <= set(scenario_map) and set(case['gate_refs']) <= set(gate_map)
    assert set(case['citations']) <= set(sources['citations'])
    for assertion in case['assertions']:
        assert assertion['expected'] and assertion['observe'] and assertion['at']
        assert set(assertion['scenario_refs']) == set(case['scenario_refs'])
        assert set(assertion['gate_refs']) == set(case['gate_refs'])
        assert set(assertion['citations']) <= set(sources['citations'])
for key, row in scenario_map.items():
    assert set(row['case_refs']) == {c['id'] for c in cases if key in c['scenario_refs']}
    assert row['residual_obligations'] and row['execution_status'] == 'UNEXECUTED'
for key, row in gate_map.items():
    assert set(row['case_refs']) == {c['id'] for c in cases if key in c['gate_refs']}
    assert row['residual'] and row['status'] == 'UNEXECUTED'

TARGET.mkdir(mode=0o700)
for name, body in content.items():
    write(TARGET / name, body)
for name, body in input_bytes.items():
    write(TARGET / 'inputs' / name, body)
write(TARGET / 'freeze-procedure.py', raw(Path(__file__)))
save(TARGET / 'LEAD-FREEZE-VALIDATION.json', {
    'status': 'DOCUMENT_IDENTITY_AND_REFERENCE_CHECKS_ONLY',
    'case_count': 71, 'assertion_count': 285, 'ordered_steps': 284,
    'original_scenarios': 141, 'original_gates': 79, 'input_hashes_checked': 12,
    'all_original_ids_and_bidirectional_links_checked': True,
    'preserved_authored_documents': 13, 'source_index_sha256': INDEX_SHA,
    'inputs_assertions_expected_outcomes_modified': False,
    'application_or_test_execution': False, 'numeric_expectations_authored_by_lead': False,
    'designer_arithmetic_audit': 'AUTHORING-REVIEW.md; independent designer document-only audit, not POS execution',
    'ambiguities': 'AMB-01 through AMB-06 remain open; determined assertions are not waived',
    'live_component_source_consulted_for_test_design': False,
    'lead_role': 'Freeze/ownership/reference validation, not test-case or expected-outcome author',
    'isolation_scope': 'Instruction-enforced fresh-context designer, not operating-system sandbox'})
save(TARGET / 'COMPONENT-OWNERSHIP.json', {
    'designer': '/root/qa_physical_design', 'design_context': 'fresh fork_turns:none, requirements/public behavior only',
    'executor': 'UNASSIGNED_AT_FREEZE', 'lead_freezer': '/root',
    'known_component_authors': [
        {'component': 'B1 native catalogue/journal and B4 native original-event custody', 'implementer': '/root/sales'},
        {'component': 'B2 genuine kernel gate and correction integration', 'implementer': '/root'},
        {'component': 'B3 retail financial lineage and B4 current instruction authorization', 'implementer': '/root/inventory'},
        {'component': 'Food financial/workflow adapters and UI', 'implementer': '/root/food_workflows'},
        {'component': 'Self-owned native setup and application host', 'implementer': '/root/app_shell'},
        {'component': 'Purchasing/evidence integration', 'implementer': '/root/backend'},
    ],
    'inherited_other_component_ownership': 'Retain existing admitted traceability-ownership-v2 and exact source manifests; do not infer authors from suite names.',
    'known_implementers_are_distinct_from_this_designer': True,
    'rule': 'Executor wiring may inspect production code only AFTER this freeze; it must not change independently specified inputs/assertions/outcomes. Later amendments require separately independent versioning.'})
members = [{'path': p.relative_to(TARGET).as_posix(), 'sha256': sha(raw(p)), 'bytes': p.stat().st_size}
    for p in sorted(TARGET.rglob('*')) if p.is_file()]
save(TARGET / 'FREEZE-MANIFEST.json', {
    'schema': 'independent-design-freeze/v2', 'freeze_id': 'physical-observation-v1',
    'frozen_at_utc': datetime.now(timezone.utc).isoformat(), 'lead': '/root',
    'designer': '/root/qa_physical_design', 'cases': 71, 'assertions': 285,
    'source_index_sha256': INDEX_SHA, 'source_status_preserved': 'UNEXECUTED — NOT FROZEN draft text preserved exactly',
    'status': 'FROZEN_FOR_EXECUTOR_MAPPING_NOT_EXECUTED', 'execution_status_at_freeze': 'NOT_RUN',
    'alterations_to_inputs_assertions_expectations': 'NONE; byte-identical copy',
    'local_only': True, 'central': 'HELD_PENDING_OWNER_LOCAL_TEST_AND_EXPLICIT_APPROVAL',
    'isolation': 'Fresh-context instruction-enforced requirements-only designer; not OS sandbox',
    'files': members, 'self_excluded': 'FREEZE-MANIFEST.json'})
for item in members:
    p = TARGET / item['path']
    assert sha(raw(p)) == item['sha256'] and p.stat().st_size == item['bytes']
for name, body in content.items():
    assert raw(TARGET / name) == raw(SOURCE / name) == body
for p in sorted(TARGET.rglob('*'), reverse=True):
    p.chmod(0o555 if p.is_dir() else 0o444)
TARGET.chmod(0o555)
print(json.dumps({'freeze': str(TARGET), 'manifest_sha256': sha(raw(TARGET / 'FREEZE-MANIFEST.json')),
    'cases': 71, 'assertions': 285, 'execution_status': 'NOT_RUN', 'all_test_content_byte_identical': True}, indent=2))
