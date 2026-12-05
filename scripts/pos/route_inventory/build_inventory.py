#!/usr/bin/env python3
"""Bind captured registry metadata to current project sources; invokes no POS code."""
from __future__ import annotations
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def bind_rpc_procedures(root: Path, result: dict, bound: dict[str, str]) -> dict:
    db = root / 'apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database'
    rpc = root / 'apps/pos/adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc'
    client = db / 'LocalMasterClientRpcBridgeV1.kt'
    host = rpc / 'LocalRpcMasterSessionIngress.kt'
    auth = rpc / 'LocalRpcMasterAuthenticationIngress.kt'
    physical = rpc / 'LocalRpcMasterPhysicalOriginalIngress.kt'
    factory = rpc / 'LocalRpcFactoryOwner.kt'
    factory_text = factory.read_text()
    if factory_text.count('sessionIngress?.install(this)') != 1 or 'allowNearbyPairing = false' not in factory_text:
        raise ValueError('Inspect changed protected Host factory composition')
    registrations = {
        host: {
            'currentIdentityProcedureWithCustody(currentIdentityRequestCustody)',
            'ownedBusinessProcedure(LocalMasterPhysicalRpcProtocolV1.INTERACTIVE)',
            'ownedBusinessProcedure(LocalMasterChangesBatchRpcProtocolV1.SNAPSHOT)',
            'ownedBusinessProcedure(LocalMasterEmployeeCreationRpcProtocolV1.PROCEDURE)',
            'ownedBusinessProcedure(read)', 'ownedBusinessProcedure(execute)', 'ownedBusinessProcedure(lookup)',
            'ownedBusinessProcedure(procedures.SNAPSHOT)', 'ownedBusinessProcedure(procedures.PULL)',
        },
        auth: {'ownedProcedure'},
        physical: {'LocalMasterPhysicalRpcProtocolV1.ORIGINAL'},
    }
    for path in rpc.glob('*.kt'):
        calls = re.findall(r'configuration\.register\w*\(\s*([^,\n]+)', path.read_text())
        expected = registrations.get(path, set())
        if len(calls) != len(expected) or set(calls) != expected:
            raise ValueError(f'Inspect unclassified Host registrations in {path.name}')
    host_text, auth_text = host.read_text(), auth.read_text()
    if any(line not in host_text for line in (
        'authenticationIngress.install(configuration)', 'physicalOriginalIngress.install(configuration)',
        'installChanges(configuration, profile)',
    )) or any(line not in auth_text for line in (
        'install(configuration, authenticationExchangeProcedure)', 'install(configuration, authenticationCurrentProcedure)',
    )):
        raise ValueError('Inspect changed Host procedure installation')
    triples = re.findall(r'installBusiness\(configuration, LocalMasterRpcWorkflowProfile\.(\w+),\s*'
        r'(\w+\.READ),\s*(\w+\.EXECUTE),\s*(\w+\.LOOKUP)\)', host_text)
    if len(triples) != host_text.count('installBusiness(configuration, LocalMasterRpcWorkflowProfile.'):
        raise ValueError('Inspect changed Host profile registration')
    profiles = {profile: dict(zip(('READ', 'EXECUTE', 'LOOKUP'), declarations))
                for profile, *declarations in triples}
    selected = re.findall(r'LocalMasterRpcWorkflowProfile\.(\w+)\s*->\s*(LocalMaster\w*RpcProtocolV1\.(READ|EXECUTE|LOOKUP))',
                          client.read_text())
    client_routes = {(profile, op): declaration for profile, declaration, op in selected}
    host_routes = {(profile, op): declaration for profile, ops in profiles.items() for op, declaration in ops.items()}
    if len(selected) != len(client_routes) or client_routes != host_routes:
        raise ValueError('Inspect client/Host workflow protocol mapping mismatch')

    special = {
        ('CURRENT_IDENTITY', None): 'LocalRpcMasterSessionIngressKt.CurrentIdentityProcedure',
        ('AUTH_EXCHANGE', None): 'LocalRpcAuthenticationWireKt.AuthenticationExchangeProcedure',
        ('AUTH_CURRENT', None): 'LocalRpcAuthenticationWireKt.AuthenticationCurrentProcedure',
        ('PHYSICAL_ORIGINAL', None): 'LocalMasterPhysicalRpcProtocolV1.ORIGINAL',
        ('PHYSICAL_INTERACTIVE', None): 'LocalMasterPhysicalRpcProtocolV1.INTERACTIVE',
        ('SNAPSHOT_BATCH', 'LAN_BUSINESS'): 'LocalMasterChangesBatchRpcProtocolV1.SNAPSHOT',
        ('EMPLOYEE_CREATION', None): 'LocalMasterEmployeeCreationRpcProtocolV1.PROCEDURE',
    }
    expected = {**special, **{(op, profile): name for (profile, op), name in host_routes.items()},
                **{(op, profile): f'LocalMasterChangesRpcProtocolV1.{op}'
                   for profile in profiles for op in ('SNAPSHOT', 'PULL')}}
    procedures = result['rpc_procedures']
    compiled = {(row['operation'], row['profile']): row['declaration'] for row in procedures}
    if len(procedures) != len(compiled) or compiled != expected:
        raise ValueError('Inspect mismatch between compiled procedures and Host registrations')
    if len({row['key'] for row in procedures}) != len(procedures):
        raise ValueError('Duplicate compiled procedure name/version')
    sources = {p.stem: p for folder in (db, rpc) for p in folder.glob('*.kt')}
    # A protocol object can share one source file with its siblings.
    for path in db.glob('*.kt'):
        for name in re.findall(r'^public object (LocalMaster\w+RpcProtocolV1)\b', path.read_text(), re.M):
            sources[name] = path
    for row in procedures:
        owner, field = row['declaration'].split('.')
        path = sources[owner.removesuffix('Kt')]
        symbol = field[:1].lower() + field[1:] if owner.endswith('Kt') else field
        text = path.read_text()
        start = text.find('public object ' + owner) if not owner.endswith('Kt') else 0
        declaration = re.search(r'\bval\s+' + re.escape(symbol) + r'\b', text[max(0, start):])
        if declaration is None:
            raise ValueError(f'Missing source declaration for {row["declaration"]}')
        row['path'] = path.relative_to(root).as_posix()
        row['line'] = text.count('\n', 0, max(0, start) + declaration.start()) + 1
        bound[row['path']] = digest(path)
        if any(not isinstance(row[field], int) or row[field] <= 0
               for field in ('request_limit_bytes', 'response_limit_bytes', 'error_limit_bytes')):
            raise ValueError(f'Invalid protocol limits for {row["key"]}')
    for path in (client, factory, *registrations):
        bound[path.relative_to(root).as_posix()] = digest(path)
    return profiles


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--metadata', type=Path, required=True)
    parser.add_argument('--output-dir', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[3]
    result = json.loads(args.metadata.read_text())
    if result.get('schema') != 'pos-installed-registry-metadata/v1':
        raise ValueError('Unsupported registry metadata schema')
    index: dict[str, list[dict]] = {}
    for source in sorted((root / 'apps/pos').glob('**/src/commonMain/**/*.kt')):
        text = source.read_text()
        package = re.search(r'^package ([\w.]+)', text, re.MULTILINE)
        if not package:
            continue
        for match in re.finditer(r'\b(?:class|object|interface)\s+(\w+)', text):
            name = package[1] + '.' + match[1]
            location = {'path': source.relative_to(root).as_posix(),
                        'line': text.count('\n', 0, match.start()) + 1,
                        'sha256': digest(source)}
            if not any(row['path'] == location['path'] for row in index.get(name, [])):
                index.setdefault(name, []).append(location)

    bound: dict[str, str] = {}

    def locate(name: str) -> list[dict]:
        outer = name.split('$', 1)[0]
        locations = index.get(outer, [])
        if len(locations) != 1:
            raise ValueError(f'Inspect ambiguous or missing source for {name}: {locations}')
        for location in locations:
            bound[location['path']] = location['sha256']
        return locations

    for category in ('commands', 'reads'):
        keys = [row['key'] for row in result[category]]
        if keys != sorted(set(keys)):
            raise ValueError(f'Duplicate or unsorted {category} keys')
        for row in result[category]:
            row['handler_sources'] = locate(row['handler_class'])
            for selector in row['rpc_key_selectors']:
                locate('com.ukkera.pos.database.' + selector)
    for row in result['history_producers']:
        row['sources'] = locate(row['class'])
    for row in result['commands']:
        for candidate in row['rejection_profile_candidates']:
            candidate['sources'] = locate(candidate['class'])
    for row in result['native_original_imports']:
        row['sources'] = locate(row['interpreter_class'])
    if set(command for producer in result['history_producers'] for command in producer['commands']) - set(row['key'] for row in result['commands']):
        raise ValueError('History producer advertises an uninstalled command')
    for relative in (
        'apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalBranchCommerceRegistry.kt',
        'apps/pos/adapters/app-gateway/src/androidMain/kotlin/com/ukkera/pos/app/gateway/AndroidLocalBranchRuntime.kt',
        'apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/AtomicMasterStore.kt',
        'apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/CommandContract.kt',
        'apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/ReadContract.kt',
        'apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeBusinessHistoryJoin.kt',
        'apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RoomRuntimeHistoryFrame.kt',
        'apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/NativeOriginalIntake.kt',
        'scripts/pos/route_inventory/RegistryMetadataProbe.java',
        'scripts/pos/route_inventory/classpath.init.gradle',
    ):
        bound[relative] = digest(root / relative)
    profiles = bind_rpc_procedures(root, result, bound)
    bound[Path(__file__).resolve().relative_to(root).as_posix()] = digest(Path(__file__).resolve())
    result['source_revision'] = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root, text=True).strip()
    result['working_tree_dirty'] = bool(subprocess.check_output(['git', 'status', '--porcelain'], cwd=root))
    result['source_sha256'] = dict(sorted(bound.items()))
    result['metadata_sha256'] = digest(args.metadata)
    result['counts'] = {
        'command_keys': len(result['commands']), 'read_keys': len(result['reads']),
        'history_producer_objects': len(result['history_producers']),
        'commands_with_registered_history': sum(bool(x['history_producer_classes']) for x in result['commands']),
        'commands_without_registered_history': sum(not x['history_producer_classes'] for x in result['commands']),
        'native_original_import_domains': len(result['native_original_imports']),
        'declared_business_rpc_profiles': len(profiles),
        'declared_business_rpc_procedures': sum(len(ops) for ops in profiles.values()),
        'declared_rpc_procedures': len(result['rpc_procedures']),
        'rejection_enum_classes': len({p['class'] for row in result['commands'] for p in row['rejection_profile_candidates']}),
    }
    args.output_dir.mkdir(parents=True, exist_ok=True)
    output = args.output_dir / 'inventory.json'
    with output.open('x') as stream:
        json.dump(result, stream, indent=2)
        stream.write('\n')
    for category in ('commands', 'reads'):
        lines = ['# Installed commerce ' + category, '',
                 'Source-bound registry metadata only; registration and key selection do not prove subtype support or authority.', '',
                 '| Route | Installed handler source | History registrations |',
                 '|---|---|---|' if category == 'commands' else '|---|---|---|']
        if category == 'reads':
            lines[-2] = '| Route | Installed handler source | Closed RPC key selectors |'
        for row in result[category]:
            location = row['handler_sources'][0]
            # The generated Markdown lives four directories below the repository root.
            link = f"[{row['handler_class'].split('.')[-1]}](../../../../{location['path']}#L{location['line']})"
            values = row['history_producer_classes'] if category == 'commands' else row['rpc_key_selectors']
            final = ', '.join('`' + value.split('.')[-1] + '`' for value in values)
            lines.append('| `' + row['key'] + '` | ' + link + ' | ' + (final or ('**No registered producer**' if category == 'commands' else 'None in inspected selectors')) + ' |')
        with (args.output_dir / (category + '.md')).open('x') as stream:
            stream.write('\n'.join(lines) + '\n')
    lines = ['# Installed RPC procedures', '',
             'Compiled descriptors reconciled with the application Host installation and Client business selection.',
             'Limits are request / response / error bytes. Every procedure has its registered admission gate.', '',
             '| Profile | Operation | Procedure | Limits | Retry safety | Declaration |', '|---|---|---|---|---|---|']
    for row in result['rpc_procedures']:
        profile = row['profile'] or 'Dedicated'
        limits = ' / '.join(str(row[field]) for field in ('request_limit_bytes', 'response_limit_bytes', 'error_limit_bytes'))
        source = f"[{row['declaration']}](../../../../{row['path']}#L{row['line']})"
        lines.append(f"| `{profile}` | `{row['operation']}` | `{row['key']}` | {limits} | `{row['retry_safety']}` | {source} |")
    with (args.output_dir / 'rpc-procedures.md').open('x') as stream:
        stream.write('\n'.join(lines) + '\n')
    print(json.dumps({'output': str(output), 'counts': result['counts'], 'bound_source_files': len(bound)}, indent=2))


if __name__ == '__main__':
    main()
