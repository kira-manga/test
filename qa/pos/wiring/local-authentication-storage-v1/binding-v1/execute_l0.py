#!/usr/bin/env python3
"""One fixed, bounded cached-compiler/public-production-class L0 invocation. No Gradle."""
import argparse
import csv
import hashlib
import json
import shutil
import subprocess
import time
import uuid
import zipfile
from datetime import datetime, timezone
from pathlib import Path

BINDING = Path(__file__).resolve().parent
REPO = BINDING.parents[4]
APP = REPO / 'apps/pos'
DESIGN = REPO / 'qa/pos/freezes/local-authentication-storage-v1'
EVIDENCE = APP / '.workspace/evidence/local-only/20261027T180721.115210Z'
WORK = APP / '.workspace/authentication-storage-execution-20261027'
CACHE = Path('/root/.gradle/caches/modules-2/files-2.1')
JAVA = Path('/usr/lib/jvm/java-21-openjdk-amd64/bin/java')
DESIGN_FREEZE_SHA = 'b866af0f2e05499bedd2ab17ac5c39e2f7c933cf980be2f97fdd75bd8b54c09e'
SOURCE_SHA = '75a5f3243cdd3636a63f848ae6e96f321803cb18ac333176dc364eaf65ee9bce'


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write_new(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('x') as output:
        json.dump(value, output, indent=2, sort_keys=True)
        output.write('\n')


def artifact(group, name, version):
    matches = list((CACHE / group / name / version).glob('*/*.jar'))
    assert len(matches) == 1, (name, version, 'Missing/ambiguous cached artifact')
    return matches[0]


def verify_design():
    assert digest(DESIGN / 'FREEZE.json') == DESIGN_FREEZE_SHA
    frozen = json.loads((DESIGN / 'FREEZE.json').read_text())
    for member in frozen['members']:
        assert digest(DESIGN / member['name']) == member['sha256'], member['name']
    return frozen


def source_and_artifact_binding():
    before = json.loads((EVIDENCE / 'source-before.json').read_text())
    after = json.loads((EVIDENCE / 'source-after.json').read_text())
    assert before['sha256'] == after['sha256'] == SOURCE_SHA
    verification = json.loads((EVIDENCE / 'verification.json').read_text())
    assert verification['sourcesUnchangedDuringRun'] is True
    assert verification['status'] == 'PASS_SELECTED_LOCAL_JVM_REGRESSIONS_NOT_APPLICATION_ACCEPTANCE'
    observed = json.loads((EVIDENCE / 'gradle/host-regressions.json').read_text())
    assert observed['status'] == 'COMPLETE_LOCAL_GRADLE_OBSERVATION' and not observed['errors']
    requested = [':core:types:compileKotlinJvm', ':core:types:jvmJar',
                 ':core:security:compileKotlinJvm', ':core:security:jvmJar']
    task_evidence = [e for e in observed['events'] if e.get('kind') == 'task' and e.get('task') in requested]
    assert len(task_evidence) == len(requested)
    assert all(e['outcome'] in ('EXECUTED', 'UP-TO-DATE', 'FROM-CACHE') for e in task_evidence)
    selected = {p: data for p, data in after['files'].items()
                if p.startswith(('core/security/', 'core/types/')) or p in
                ('gradle/libs.versions.toml', 'settings.gradle.kts', 'build.gradle.kts', 'gradle.properties')}
    for relative, data in selected.items():
        path = APP / relative
        assert digest(path) == data['sha256'] and (path.stat().st_mode & 0o777) == data['mode'], relative
    jars = []
    finished = verification['phases'][0]['finishedAtNs']
    for module in ('types', 'security'):
        jar = APP / f'core/{module}/build/libs/{module}-jvm-0.1.0-local.jar'
        classes = APP / f'core/{module}/build/classes/kotlin/jvm/main'
        assert jar.stat().st_mtime_ns <= finished
        entries = []
        with zipfile.ZipFile(jar) as archive:
            for name in archive.namelist():
                if name.endswith(('.class', '.kotlin_module')):
                    value = archive.read(name)
                    assert (classes / name).read_bytes() == value, name
                    entries.append({'path': name, 'sha256': hashlib.sha256(value).hexdigest()})
        assert entries
        jars.append({'path': str(jar), 'sha256': digest(jar), 'mtime_ns': jar.stat().st_mtime_ns,
                     'compiled_entries': entries})
    return {'schema': 'lats-current-source-and-jvm-artifact-binding/v1', 'source_sha256': SOURCE_SHA,
            'assurance': 'Guarded successful local task graph; compiler and jar freshness accepted by Gradle; '
                         'current source bytes/modes equal before/after evidence; current jar entries equal '
                         'compiled outputs. Jars newly hashed and copied here; historical run did not archive jar hashes. '
                         'Not a clean rebuild or continuous change monitor.',
            'guarded_evidence': str(EVIDENCE), 'verification_sha256': digest(EVIDENCE / 'verification.json'),
            'gradle_archive_sha256': digest(EVIDENCE / 'gradle/host-regressions.json'),
            'task_evidence': task_evidence, 'source_files': selected, 'production_jars': jars}


def freeze():
    verify_design()
    provenance = source_and_artifact_binding()
    fixture = {'organization': '01000000-0000-4000-8000-000000000001',
               'company': '02000000-0000-4000-8000-000000000001',
               'branch': '03000000-0000-4000-8000-000000000001',
               'actor': '04000000-0000-4000-8000-000000000001',
               'device': '05000000-0000-4000-8000-000000000001',
               'session': '09000000-0000-4000-8000-000000000001',
               'event': '0a000000-0000-4000-8000-000000000001',
               'approval': '0b000000-0000-4000-8000-000000000001',
               'boot': '07000000-0000-4000-8000-000000000001', 'protected_revision': 17,
               'inert_key_reference': str(uuid.uuid4())}
    profiles = []
    # Matrix values copied from the frozen designer specification, not observed implementation.
    for wire, identity, maximum in [('account', 'actor', 262144), ('effective_policy', 'actor', 1048576),
            ('admission', 'device', 16384), ('throttle', 'actor', 4096),
            ('local_session_issuance', 'session', 4096), ('local_auth_configuration', 'actor', 4096),
            ('local_refresh_issuance', 'session', 4096), ('local_auth_event', 'event', 4096),
            ('local_session_archive', 'session', 4096), ('local_action_approval', 'approval', 16384)]:
        profiles.append({'wire': wire, 'record_id': fixture[identity], 'schema': 1,
                         'maximum_plaintext_bytes': maximum, 'dimension': 'account' if wire == 'throttle' else ''})
    mapping = {'schema': 'local-authentication-storage-frozen-l0-binding/v1',
        'design_freeze_sha256': DESIGN_FREEZE_SHA, 'fixture': fixture, 'profiles': profiles,
        'envelope': {'format': 1, 'algorithm': 'AES-256-GCM', 'nonce_bytes': 12, 'tag_bytes': 16,
                     'invalid_nonce_sizes': [11, 13]},
        'throttle_device_dimensions': [
            {'device': '05000000-0000-4000-8000-000000000001', 'dimension': 'device:05000000-0000-4000-8000-000000000001'},
            {'device': '05000000-0000-4000-8000-000000000002', 'dimension': 'device:05000000-0000-4000-8000-000000000002'}],
        'p2': [2, 2000, 8000, 5000],
        'mismatch_chain': [{'failures': n, 'completed_at': at, 'delay': delay, 'earliest_next': next_at,
                           'request': f'08000000-0000-4000-8000-0000000004{n:02d}',
                           'boundary_request': f'08000000-0000-4000-8000-0000000004{n+20:02d}'}
                          for n, at, delay, next_at in [(1, 10000, 0, 10000), (2, 10000, 0, 10000),
                           (3, 10000, 2000, 12000), (4, 12000, 4000, 16000), (5, 16000, 8000, 24000),
                           (6, 24000, 8000, 32000), (7, 32000, 8000, 40000)]],
        'policy_constructor': [{'tuple': values, 'expected': outcome} for values, outcome in [
            ([0, 1000, 1000, 1000], 'ACCEPTED'), ([5, 60000, 86400000, 300000], 'ACCEPTED'),
            ([-1, 2000, 8000, 5000], 'REJECTED'), ([6, 2000, 8000, 5000], 'REJECTED'),
            ([2, 999, 8000, 5000], 'REJECTED'), ([2, 60001, 86400000, 5000], 'REJECTED'),
            ([2, 2000, 1999, 5000], 'REJECTED'), ([2, 2000, 86400001, 5000], 'REJECTED'),
            ([2, 2000, 8000, 999], 'REJECTED'), ([2, 2000, 8000, 300001], 'REJECTED')]],
        'high_count': {'before_failures': 70, 'after_failures': 71, 'after_delay': 8000,
                       'policy': [0, 2000, 8000, 5000], 'last_observed_at': 10000,
                       'retained_delay': 8000, 'next_completion_at': 18000,
                       'request': '08000000-0000-4000-8000-000000001001'},
        'binding_notes': {
            'LATS-04': 'Exact seven frozen rows and boundary denials at the pure production reducer only. '
                       'Caller MISMATCH exercises a rule, never installed verification. No match/reset slice.',
            'LATS-10': 'Fixed policy-edge constructor tuples and 70->71 capped rule only; no activated policy/storage writes. '
                       '10000->18000 serializes the already-prescribed retained 8000-ms wait; no wall-clock credit.',
            'LATS-21': 'Ten exact fixed profile coordinates/schema/budgets, canonical account/D1/D2 dimensions and '
                       'revision17 acceptance fixture. Rejected revision17 is FAIL_SLICE, never replaced by0 or1. '
                       'No earlier/new registry artifact, codec corpus, decryption or upgrade.',
            'LATS-22': 'Supported public binding size guard and inert SealedLocalRecord carrier structure only, '
                       'not a valid typed plaintext/encrypted-record maximum-size roundtrip. Five revision17 '
                       'bindings may prevent guard execution; record every omission. Random UUID is only an '
                       'inert selector; no key, provider, account, database, secret or native fixture is provisioned.'},
        'omissions': ['All L2 durable SQLite/full production authentication paths; all L3/RPC, L4/app and L6/native profiles',
            'LATS-04 installed verifier, durable pair, success/reset, audit/issuance/history',
            'LATS-10 activated policy persistence, protected rejection side effects, numeric maximum/exhaustion (AM-06)',
            'LATS-21 genuine pre/addition artifacts and protected compatibility corpus (P-09/AM-07)',
            'LATS-22 valid payload M/M+1 roundtrip, invalid-payload codec, physical writes/revisions/history, '
            'unknown wire/schema/format/algorithm and tag15/17 supported decoder',
            'LATS-23 all cryptographic substitutions and independent AAD byte/framing vectors (P-09/AM-07)',
            'LATS-24 actual outcome/canary/export/diagnostic/native custody matrix',
            'LATS-01/02/03/05/06/07/08/09/11/12/13/14/15/16/17/18/19/20 all service cases NOT_RUN']}
    write_new(BINDING / 'BINDING-MAPPING.json', mapping)
    baseline = WORK / 'baseline'
    write_new(baseline / 'source-artifact-binding.json', provenance)
    for relative in provenance['source_files']:
        target = baseline / 'source' / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        assert not target.exists()
        shutil.copy2(APP / relative, target)
    for jar in provenance['production_jars']:
        target = baseline / 'production-jars' / Path(jar['path']).name
        target.parent.mkdir(parents=True, exist_ok=True)
        assert not target.exists()
        shutil.copy2(jar['path'], target)
    compiler = [artifact('org.jetbrains.kotlin', name, version) for name, version in [
        ('kotlin-compiler-embeddable', '2.4.21'), ('kotlin-build-tools-api', '2.4.21'),
        ('kotlin-stdlib', '2.4.21'), ('kotlin-script-runtime', '2.4.21'),
        ('kotlin-reflect', '1.6.10'), ('kotlin-daemon-embeddable', '2.4.21')]]
    compiler += [artifact('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.8.0'),
                 artifact('org.jetbrains', 'annotations', '13.0')]
    runtime = [baseline / 'production-jars/types-jvm-0.1.0-local.jar',
               baseline / 'production-jars/security-jvm-0.1.0-local.jar',
               artifact('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.21'),
               artifact('org.jetbrains.kotlinx', 'kotlinx-serialization-core-jvm', '1.12.0'),
               artifact('org.jetbrains.kotlinx', 'kotlinx-serialization-json-jvm', '1.12.0'),
               artifact('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.11.0')]
    manifest = {'schema': 'lats-l0-execution-binding-freeze/v1', 'frozen_at_utc': datetime.now(timezone.utc).isoformat(),
        'designer': '/root/authentication_storage_test_design', 'executor': '/root/authentication_storage_executor',
        'implementers': ['/root/independent_review', '/root'], 'design_freeze_sha256': DESIGN_FREEZE_SHA,
        'source_sha256': SOURCE_SHA, 'source_artifact_binding_sha256': digest(baseline / 'source-artifact-binding.json'),
        'members': {name: digest(BINDING / name) for name in
                    ['BINDING-MAPPING.json', 'LocalAuthenticationStorageL0.kt', 'execute_l0.py', 'README.md']},
        'compiler_classpath': [{'path': str(p), 'sha256': digest(p)} for p in compiler],
        'runtime_classpath': [{'path': str(p), 'sha256': digest(p)} for p in runtime],
        'java': {'path': str(JAVA), 'sha256': digest(JAVA)}, 'maximum_heap_mib': 256,
        'status': 'FROZEN_NOT_EXECUTED', 'complete_cases_passed': 0}
    write_new(BINDING / 'FREEZE.json', manifest)
    print(json.dumps({'binding_freeze_sha256': digest(BINDING / 'FREEZE.json'),
                      'source_sha256': SOURCE_SHA, 'status': 'FROZEN_NOT_EXECUTED'}))


def execute():
    verify_design()
    manifest = json.loads((BINDING / 'FREEZE.json').read_text())
    for name, sha in manifest['members'].items():
        assert digest(BINDING / name) == sha, name
    provenance = source_and_artifact_binding()
    baseline = WORK / 'baseline'
    assert digest(baseline / 'source-artifact-binding.json') == manifest['source_artifact_binding_sha256']
    for jar in provenance['production_jars']:
        assert digest(baseline / 'production-jars' / Path(jar['path']).name) == jar['sha256']
    for item in manifest['compiler_classpath'] + manifest['runtime_classpath'] + [manifest['java']]:
        assert digest(Path(item['path'])) == item['sha256'], item['path']
    run = WORK / ('run-' + datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%S') + '-' + uuid.uuid4().hex)
    run.mkdir(parents=True)
    write_new(run / 'before.json', provenance)
    compiler_path = ':'.join(item['path'] for item in manifest['compiler_classpath'])
    runtime_path = ':'.join(item['path'] for item in manifest['runtime_classpath'])
    compile_command = [str(JAVA), '-Xmx256m', '-XX:MaxMetaspaceSize=128m', '-cp', compiler_path,
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
        '-classpath', runtime_path, '-d', str(run / 'lats-l0.jar'), str(BINDING / 'LocalAuthenticationStorageL0.kt')]
    run_command = [str(JAVA), '-Xmx256m', '-XX:MaxMetaspaceSize=128m', '-cp',
        str(run / 'lats-l0.jar') + ':' + runtime_path,
        'com.ukkera.pos.qa.authenticationstorage.LocalAuthenticationStorageL0',
        str(BINDING / 'BINDING-MAPPING.json'), str(run / 'observations.json')]
    write_new(run / 'commands.json', {'compile': compile_command, 'execute': run_command,
               'working_directory': str(APP), 'network': 'NOT_USED', 'central_backend': 'HELD_NOT_RUN',
               'binding_freeze_sha256': digest(BINDING / 'FREEZE.json')})
    phase_results = []
    for phase, command in [('compile', compile_command), ('execute', run_command)]:
        started = time.monotonic()
        with (run / (phase + '.log')).open('x') as log:
            process = subprocess.run(command, cwd=APP, stdout=log, stderr=subprocess.STDOUT, timeout=60)
        phase_results.append({'phase': phase, 'exit_code': process.returncode,
                              'duration_seconds': round(time.monotonic() - started, 3),
                              'log_sha256': digest(run / (phase + '.log'))})
        if process.returncode != 0:
            write_new(run / 'result.json', {'status': 'HARNESS_PREPARATION_OR_EXECUTION_FAILED',
                       'phases': phase_results, 'full_cases_passed': 0})
            print(json.dumps({'status': 'HARNESS_PREPARATION_OR_EXECUTION_FAILED', 'run': str(run),
                              'phases': phase_results}))
            return
    after = source_and_artifact_binding()
    assert after == provenance, 'Source/artifact drift during run'
    for name, sha in manifest['members'].items():
        assert digest(BINDING / name) == sha
    write_new(run / 'after.json', after)
    observations = json.loads((run / 'observations.json').read_text())
    summary = {'status': 'PARTIAL_L0_WITH_FAILED_FROZEN_REVISION_SLICES', 'run': str(run),
               'source_sha256': SOURCE_SHA, 'binding_freeze_sha256': digest(BINDING / 'FREEZE.json'),
               'phases': phase_results, 'observations_sha256': digest(run / 'observations.json'),
               'passed_slices': observations['passed_slices'], 'failed_slices': observations['failed_slices'],
               'full_cases_passed': 0, 'sqlite': 'NOT_RUN', 'native': 'NOT_RUN', 'source_artifacts_unchanged': True}
    write_new(run / 'result.json', summary)
    with (DESIGN / 'EXECUTION-REGISTER.csv').open(newline='') as source:
        cases = list(csv.DictReader(source))
    with (BINDING.parent / ('EXECUTION-REGISTER-' + run.name + '.csv')).open('x', newline='') as target:
        fields = ['case_id', 'executor', 'design_freeze_sha256', 'status', 'passed_slices', 'failed_slices',
                  'full_case_pass', 'remaining_prerequisites', 'evidence']
        output = csv.DictWriter(target, fieldnames=fields)
        output.writeheader()
        for case in cases:
            selected = [o for o in observations['observations'] if o['case_id'] == case['case_id']]
            failures = sum(o['status'] == 'FAIL_SLICE' for o in selected)
            output.writerow({'case_id': case['case_id'], 'executor': '/root/authentication_storage_executor',
                'design_freeze_sha256': DESIGN_FREEZE_SHA,
                'status': 'PARTIAL_WITH_FAILED_SLICES' if failures else ('PARTIAL_L0' if selected else 'NOT_RUN'),
                'passed_slices': len(selected) - failures, 'failed_slices': failures, 'full_case_pass': False,
                'remaining_prerequisites': case['prerequisites'] + ';NO_SUPPORTED_L2_OWNING_FIXTURE;SEE_BINDING_OMISSIONS',
                'evidence': str(run / 'result.json')})
    print(json.dumps(summary))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('mode', choices=['freeze', 'execute'])
    arguments = parser.parse_args()
    freeze() if arguments.mode == 'freeze' else execute()
