"""Assemble files and validate only the requirement/design inventory, never POS behavior."""
from fractions import Fraction

assert len({f['feature_id'] for f in FEATURES}) == len(FEATURES)
assert len(RCASES) == 70 and len({c['case_id'] for c in RCASES}) == 70
assert len(ROLE_PAIRS) == 25 and len({p['pair_id'] for p in ROLE_PAIRS}) == 25
assert set(MIXED) <= IDS
assert set(MIXED_GATES) <= GATE_IDS
feature_by_scenario = {sid: [] for sid in IDS}
for f in FEATURES:
    for sid in f['scenario_ids']:
        feature_by_scenario[sid].append(f['feature_id'])
for s in scenarios:
    s['feature_ids'] = feature_by_scenario[s['scenario_id']]
    assert any(x != 'LF-RELEASE-02' for x in s['feature_ids']), s['scenario_id']
    assert s['local_obligations']
    assert s['execution_status'] == 'NOT_EXECUTED'
    assert not s['actual_evidence'] and not s['tested_revision']
for g in GATES:
    g['resilience_case_ids'] = [c['case_id'] for c in RCASES if g['gate_id'] in c['engineering_gate_ids']]
    if g['local_applicable']:
        assert g['resilience_case_ids'], g['gate_id']
for c in RCASES:
    assert c['inputs'] and c['actions'] and len(c['observable_assertions']) >= 2
    assert all(x in {f['fixture_id'] for f in FIXTURES} for x in c['fixture_ids'])

# Arithmetic audit of specification/example oracles, not observations of code.
assert 1000 + 5000 - 400 - 200 + 100 - 150 - 3000 == 2350
assert 2360 - 2350 == 10 and 2360 - 500 == 1860
assert Fraction(114, 1) / Fraction(114, 100) == 100
assert 114 + 114 == 228 and 14 + 14 == 28
assert 10 * 20 + 10 * 30 == 500 and Fraction(500, 20) == 25
assert 1000 + 200 - 50 - 500 + 100 == 750
assert 1000 - 200 - 500 - 100 == 200
assert 20 - 2 + 1 - 1 - 1 == 17 and 3000 - 300 + 150 - 150 - 200 == 2500
assert 540 + 1060 + 560 == 2000 + 160
assert 1000 + 180 + 30 == 1210
assert Fraction(10) - Fraction(75,100) - Fraction(5,100) == Fraction(920,100)
assert Fraction(920,100) * 20 == 184
assert 240 - 40 - 100 - 20 + 22 == 102
assert 22 * 10 + 22 - 2 * 11 == 220
assert 1000 - 100 + 2 * 20 == 940

def counts(rows):
    return {k:sum(r['classification'] == k for r in rows) for k in ['LOCAL','MIXED','CENTRAL_ONLY']}

META = {
    'schema_version': '1.0', 'design_version':'scope-v1',
    'designer':DESIGNER, 'created_date_utc':'2026-10-24',
    'state':'READY_FOR_LEAD_FREEZE_NOT_EXECUTED',
    'freeze_owner':'lead; no claim that this draft was already frozen',
    'requirements_only':True,
    'isolation':'Instruction-enforced read/write boundaries; NOT an OS sandbox.',
    'execution_status':'NOT_EXECUTED',
    'tested_revision':'', 'actual_evidence':'',
    'not_a_readiness_claim':'Inventory/design validation only. No POS build, service, business integration, UI, platform or hardware test was executed.',
}
RULES = [
    'The owner holds the central/backend phase until hands-on local testing and explicit approval. No remote push/publication/deployment/live migration is authorized.',
    'Every one of the141 original scenarios contains a required local check. Therefore this register has no CENTRAL_ONLY business row; MIXED rows explicitly retain local obligations. Seven Q-BE gates are genuinely central-only.',
    'LOCAL means the specified local obligation is required, not implemented or passed. MIXED means local behavior remains mandatory while the precisely named actual central integration is deferred.',
    'Source scenario trigger/outcome preserved verbatim. Source-profile CENTRAL labels and initial enrollment dependencies do not erase local tests.',
    'Use real production local persistence, authentication/admission, services, communication and native UI; domain/reducer tests and training/demo/in-memory adapters alone never establish integration or business acceptance.',
    'A clearly identified synthetic already-provisioned local qualification fixture is allowed. It is not a fake central service, not an insecure production default admin, and not proof of actual initial trusted central registration. Local account activation/reset/disable, session lifecycle and device pairing still must be exercised through production paths.',
    'Administrative company-global publication remains central authority. Native local draft/preview/delegated paths and activated-policy enforcement remain testable and required; fake global success is forbidden.',
    'Hardware/OS/peripheral/legal qualifications remain separate unverified obligations, never broad scope exclusions. Test configurable capabilities both enabled and denied/disabled where applicable.',
    'Production signing/distribution and actual fiscal/terminal actions require separate real authorization/evidence; local unsigned packaging and synthetic payment evidence must be labelled.',
    'Independent designers/implementers/executors remain separately recorded. Freeze inputs/expected assertions before execution; later binding cannot weaken them. Preserve prior versions and invalidate changed-candidate evidence.',
]

dump('traceability.json', {'metadata':META, 'scope_rules':RULES,
     'scenario_count':len(scenarios), 'classification_counts':counts(scenarios), 'scenarios':scenarios})
csv_fields = ['scenario_id','source_file','source_section','source_line','trigger','required_observable_result',
              'classification','local_obligations','central_deferred_obligations','assigned_areas','feature_ids',
              'required_layers','required_platform_roles','network_failure_profiles','original_fixture_ids',
              'local_test_needs','required_variants','designer','implementer','executor','execution_status',
              'tested_revision','actual_evidence','observed_result','execution_environment']
with (OUT / 'traceability.csv').open('w', newline='') as stream:
    writer=csv.DictWriter(stream, fieldnames=csv_fields)
    writer.writeheader()
    for s in scenarios:
        row={k:s.get(k,'') for k in csv_fields}
        row.update(source_file=s['source']['file'], source_section=s['source']['section'],source_line=s['source']['line'])
        for key,val in row.items():
            if isinstance(val,list): row[key]=json.dumps(val, ensure_ascii=False, separators=(',',':'))
        writer.writerow(row)
dump('feature-register.json', {
    'metadata':META, 'scope_rules':RULES,
    'feature_count':len(FEATURES), 'feature_classification_counts':counts(FEATURES),
    'engineering_gate_count':len(GATES), 'engineering_classification_counts':counts(GATES),
    'applicable_local_engineering_gate_count':sum(g['local_applicable'] for g in GATES),
    'activities':['restaurant','cafe','clothing','supermarket'],
    'source_stated_exclusions_not_new_exclusions':[
        {'items':['Customer credit sales','Customer/store-credit monetary balances','Loyalty','Cross-branch return redemption'],
         'sources':[cite('ops','1. Confirmed rules and design defaults'),cite('ops','8.3 Cross-branch return boundary')]},
        {'items':['Full statutory general ledger/payroll','Unrestricted ecommerce/marketplace/direct bank authorization','Stored-value gift products','Bookings/recurring subscriptions/rental/license-delivery systems implied merely by a non-stock service'],
         'sources':[cite('ops','11. First-release feature baseline'),cite('policy','6. Composable product catalog')],
         'note':'Required source documents, operational cash/cost/supplier subledgers and accounting export are NOT excluded.'},
    ],
    'features':FEATURES, 'engineering_gates':GATES,
})
dump('resilience-cases.json', {
    'metadata':META, 'scope_rules':RULES,
    'case_count':len(RCASES), 'classification_counts':counts(RCASES),
    'execution_contract':[
        'No central server is started or simulated to manufacture a production integration pass in the local phase.',
        'Case parameters enumerate mandatory distinct variants; one green representative run does not satisfy the rest.',
        'Physical-only observations stay NOT_EXECUTED until named hardware run. Fault injection may orchestrate actual production boundaries, never replace the business/DAO/transport path it claims to test.',
        'Fixtures are expected state/action manifests, not copied implementation output. Numeric values audited independently in design assembly.',
        'All case source references are original REL/UX/Q requirements; supplementary fixture behavior derives from the original specification read manifest, not other designers.',
    ],
    'fixtures':FIXTURES, 'required_role_pairs':ROLE_PAIRS,
    'protected_one_device_profiles':[{'platform':p,'protected_same_device_required':True,**BASE} for p in PLATFORMS],
    'cases':RCASES,
})

READ_INPUTS = [
 ('AGENTS.md','Full instruction file'),
 ('requirements/OWNER-DIRECTIVE.md','Full owner requirement directive'),
 ('requirements/original-manifest.json','Full source-copy hash/inventory manifest; prohibited source entries listed here were not opened'),
 ('requirements/original/POS_ACCEPTANCE_SCENARIOS.md','Full; all141 rows extracted with exact source line and section'),
 ('requirements/original/POS_TEST_TRACEABILITY.csv','Full CSV parsed for original requirement-layer/fixture/profile/task metadata, not implementation tests; source status/evidence remain unexecuted/blank'),
 ('requirements/original/POS_TEST_AND_QUALITY_PLAN.md','Full; first full display and separate lines147-222 to recover omitted display; all79 gate rows parsed'),
 ('requirements/original/POS_OPERATIONAL_SPECIFICATION.md','Full content in two ranges1-160 and160-352'),
 ('requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md','Full'),
 ('requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md','Full'),
 ('requirements/original/POS_AGENT_TASKS.md','Full in ranges1-145 and146-270'),
 ('requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md','Headings all; reviewed content lines1-82 and248-408 (sections1-3,5-10 and start11). Section4 record tables not used as hidden implementation input.'),
 ('requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md','Headings all; reviewed lines1-609 and705-734 (sections1-20,23-24); no external reference target opened'),
 ('requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md','Headings all; reviewed lines1-217 (sections1-11). Referenced repositories/URLs never accessed.'),
 ('requirements/original/POS_OPEN_DECISIONS_REVIEW.md','Full ORIGINAL requirement decisions/defaults/deployment facts only; no later plan-review documents or linked historical code review opened'),
]
read_manifest=[]
for relative,scope in READ_INPUTS:
    p=ROOT / relative
    data=p.read_bytes()
    read_manifest.append({'path':str(p),'relative_path':relative,'sha256':hashlib.sha256(data).hexdigest(),
                          'bytes':len(data),'read_scope':scope,'input_kind':'instruction_or_original_requirement',
                          'implementation_input':False})
OWN_READ_NAMES = ['assemble-design.py','business-features.py','runtime-features.py','resilience-fixtures.py',
                 'resilience-cases-core.py','resilience-cases-recovery.py','resilience-cases-native.py','finish-design.py']
own_reads=[]
for name in OWN_READ_NAMES:
    p=OUT/name
    data=p.read_bytes()
    own_reads.append({'path':str(p),'sha256':hashlib.sha256(data).hexdigest(),
                      'input_kind':'own_requirements_design_assembly_not_application_tests'})
dump('read-manifest.json',{
    'metadata':META,
    'boundary':'Exact instruction-enforced allowlist; not OS-enforced isolation.',
    'input_files':read_manifest, 'own_design_files_read':own_reads,
    'own_outputs_read_for_final_structural_review':[
        {'path':str(OUT/name), 'input_kind':'own_generated_design_not_implementation'}
        for name in ['traceability.json','traceability.csv','feature-register.json','resilience-cases.json',
                     'design-validation.json','read-manifest.json','README.md','ISOLATION.md','REQUIREMENTS-QUESTIONS.md']
    ],
    'directory_metadata_only':['requirements/original filenames were enumerated with find; no forbidden file content was opened'],
    'explicitly_not_read':[
        '/root/projects/ukkera/ukkera-pos (application checkout and all source/tests/diffs/build logs)',
        '/root/projects/ukkera/ukkera-pos-plan-review (later review/reasoning)',
        'requirements/original/BACKEND_ARCHITECTURE_REVIEW.md',
        'requirements/original/backend-review/generator-verification.json',
        'Other independent designers outputs or implementation-agent reasoning',
        'Original archive outside this exact copied requirements/original input tree',
        'External URLs/repositories/dependencies/network services',
    ],
    'no_builds_application_tests_network_git_or_delegation':True,
    'execution':'Only own Python design-file assembly/structural and independent arithmetic validation; no application execution.',
})
validation = {
    'metadata':META,
    'validation_kind':'DESIGN_INVENTORY_AND_ARITHMETIC_ONLY',
    'structural_validation':'VALID',
    'original_scenarios':141, 'scenario_ids_unique_and_exact':True,
    'trigger_outcome_preserved_verbatim':True, 'all_scenario_local_obligations_retained':True,
    'scenario_classification_counts':counts(scenarios),
    'feature_count':len(FEATURES), 'feature_ids_unique':True,
    'scenarios_have_substantive_feature_mapping':True,
    'engineering_gates':79, 'gate_ids_unique_and_exact':True,
    'gate_classification_counts':counts(GATES),
    'local_gate_case_mapping_count':sum(bool(g['resilience_case_ids']) for g in GATES if g['local_applicable']),
    'resilience_cases':70, 'case_ids_unique':True, 'case_inputs_actions_assertions_present':True,
    'role_pairs':25, 'distinct_two_device_pairs':True, 'protected_one_device_profiles':5,
    'all_execution_statuses_not_executed':True, 'all_actual_evidence_and_revision_blank':True,
    'independent_arithmetic_examples_consistent':True,
    'application_behavior_verified':False,
    'warning':'This is not test evidence or a local-readiness verdict.',
}
dump('design-validation.json',validation)
print(json.dumps({k:v for k,v in validation.items() if k != 'metadata'},indent=2))
