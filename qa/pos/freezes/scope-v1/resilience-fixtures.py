"""Independent synthetic fixtures. These are design inputs, not executed data."""
PLATFORMS = ['WINDOWS', 'MACOS', 'ANDROID', 'IPHONE', 'IPAD']
ROLE_PAIRS = [
    {'pair_id': f'PAIR-{m}-{c}', 'master': m, 'client': c,
     'distinct_devices': True,
     'required_network_profiles': ['N1', 'N2'],
     'physical_required': True,
     **BASE}
    for m in PLATFORMS for c in PLATFORMS
]
FIXTURES = [
 {'fixture_id':'RF-IDENTITY', 'purpose':'Already-provisioned isolated local branch, not central service emulation',
  'state':[
   'Synthetic O1 has clothing C1 branches B1/B2, food C2 branches B3/B4; unrelated O2. Each local branch has its own actual production database and durable admitted master identity.',
   'A and B are separate cashier accounts in B1 with separate drawers. Same human A has separately credentialed A2 in B2. M is branch manager without recovery delegation. R is named recovery delegate for B1 only. KDS and courier have only assigned projections. D1/D2 admitted; X unadmitted; OLD retired; T prepared recovery target.',
   'Qualification bootstrap may establish synthetic already-registered branch trust only. Thereafter execute production local employee create/activate/reset/disable and device admission. Use unique generated protected credentials, never production-default administrator or copied credentials.',
   'WAN and central are disconnected unless a later owner-approved central run is separately recorded. Initial real central registration and central recovery source are not claimed.'],
  'reset':'New isolated fixture identity/database per independent numerical case; never reset live data.'},
 {'fixture_id':'RF-RETAIL', 'purpose':'Exact business commit oracle',
  'state':[
   'In B1, sellable SKU-A has10units at cost20 EGP each; permitted sale unit price100 EGP, zero-tax synthetic policy (not a launch tax classification). A opens assigned drawer with1000 EGP. No earlier sales/returns/cash movements.',
   'Order for2units locks payable200. Cash received250/change50 produces one net cash+200, drawer1200, sellable quantity8, inventory value160, sold cost40. Return1 sellable and actually refund100 gives drawer1100, stock9/value180, remaining sale entitlement1unit/100.',
   'Final counted close1100 has variance0 and one immutable close; later retries do not add money or stock.'],
  'reset':'Each run, fault point and ordered platform pair starts independently.'},
 {'fixture_id':'RF-EXTERNAL', 'purpose':'Physical payment before uncertain local commit',
  'state':[
   'SKU-A10@cost20, price100, drawer1000; reserve1unit before a separately simulated external terminal payment100. Persist original operation/actor/attestation before submission.',
   'If production transaction did not commit: stock is not issued, sale absent, reservation/evidence stays protected until controlled resolution; physical terminal payment is not reversed by a POS error.',
   'If it committed: one sale100, stock9/value180, no drawer increase, original cashier attestation100; retry returns same result. Do not initiate any real terminal charge.'],
  'reset':'Restore pre-case seed separately for each fault schedule.'},
 {'fixture_id':'RF-RECOVERY', 'purpose':'Cross-domain coherent recovery cut created using real production commands',
  'state':[
   'Use RF-IDENTITY and initial master epoch4. Actual journal cut is captured after listed commands; never assume a generated implementation sequence number.',
   'Open A drawer1000. SKU-A10@20, sell2@100 cash250/change50: drawer1200, stock8/value160. Accept1 returned A into quarantine at original cost20 with cash refund100 still due: sellable-on-hand8, quarantine1, return entitlement remaining1unit/100, refund due100.',
   'Reserve1 of the8 sellable A for an unknown external collection100: available A7, reserved1, no extra issue or drawer movement. Keep protected original actor/operation and physical attestation.',
   'Send2 burgers from10bread/1500g meat, recipe1bread/150g each: on-hand bread8/meat1200g. One portion Preparing, one Queued. A separate prepaid-unsent burger externally paid50 reserves1bread/150g: available bread7/meat1050g. No early second ingredient issue.',
   'Create pending safe transfer50 from drawer: drawer1150, unresolved safe custody50. Separate service supplier invoice1000 has historical already-allocated advance200; pay cash500 now and then receive financial credit100: drawer650, remaining service payable200. The historical advance never reduces this drawer again.',
   'Receive SKU-C24units,22accepted@10 and2damaged supplier-owned rejected held: physical24, sellable22/value220, rejected-held2/value0 in purchased inventory. Supplier claim invoice240 retains mismatch20 and unresolved2unit fulfillment decision; no automatic replacement double allowance.',
   'Service check300 receives cash100 then unpaid incident200: drawer750. Separate COD service75 delivered/customer cash paid/courier holds75 unremitted; no drawer increase. Formula1000+200-50-500+100=750.',
   'Separate prior externally paid SKU-E1@100 is returned inspected, reserved into an exchange for SKU-R1@130: return offset100 restricted to that exchange, replacement reserved1, difference30 pending. Preserve accepted return if replacement fails; do not add spendable balance.',
   'A receipt-linked external deposit10 for one container is outstanding with remaining entitlement1; no cash effect. Original container and liability/tax snapshots retained.',
   'Include owner-private parked order, pending handoff with A still owner, policy/catalog/recipe revisions, local account verifiers/throttle/recovery grants, clients/admission history, print unknown job, pending local config inbox, central upload outbox, audit, source allocations, numbering and all durable operation results.',
   'Capture an independent expected identity/state/amount manifest from specified fixture commands and compare production reads at checkpoint. Never populate expected recovery state by copying the implementation snapshot as the oracle.'],
  'reset':'Start a fresh real branch seed and execute listed source actions for every independent restore; checkpoints encrypted and synthetic only.'},
 {'fixture_id':'RF-UI', 'purpose':'UI states and locale without implementation-derived expected routes',
  'state':[
   'Branch sign-in, cashier/order/collection/receipt, kitchen, inventory/purchasing, local management/recovery and separate company-admin/offline-draft security areas from original baseline.',
   'Clean, dirty unsaved edit, search/dialog handled-in-place, collection outcome unknown, kitchen cancellation awaiting confirmation, refund due and root entries. Arabic RTL/English LTR, large text, long mixed-direction labels, barcode000123 and amounts114.00/100.00.',
   'Executors bind the frozen required route behaviors to a separately inventoried public route/adapter list. Missing required screen is a failure/gap, not a reason to delete the expectation. No invented deep-link scheme.'],
  'reset':'Clear private session/entry state while preserving any deliberate durable original operation fixture.'},
 {'fixture_id':'RF-SCALE', 'purpose':'Original provisional capacity profiles',
  'state':[
   'P0: one-device master5000SKUs/500sales-day/100open orders/no standby.',
   'P1: master+10clients/25000SKUs/5000sales-day/500open orders/500000journal events.',
   'P2: master+25clients/100000SKUs/20000sales-day/2000open orders/1000000journal events/250000queued events.',
   'Mixed food/clothing/supermarket search/scan/order/kitchen/stock/return/report workload; measured operations use actual production commands and storage. Deterministic schedule and independently reconciled expected ledgers.',
   'Targets: durable command p95<=500ms/p99<=1000ms; lookup p95<=150ms; input/nav p95<=100ms; smooth60Hz where supported; backlog>=2x measured incoming event rate; same-master P1 ready<=60s; planned P1 transfer<=15min. Provisional, never an excuse for unsafe shortcuts or unsupported-platform exclusion.'],
  'reset':'Fresh named synthetic dataset/seed per comparison; record real named hardware and release-like build.'},
]

RCASES = []
def case(cid, title, scenario_ids, gate_ids, fixture_ids, inputs, actions, expected,
         *, profiles=None, platforms=None, layers=None, manual=False,
         deferred=None, questions=None):
    gids = expand(gate_ids, GATE_IDS)
    sids = expand(scenario_ids, IDS)
    assert all(x.startswith(('REL-','UX-')) for x in sids), 'This independent case set anchors only REL/UX/Q requirements'
    source_refs = [s['source'] for s in scenarios if s['scenario_id'] in sids]
    source_refs += [g['source'] for g in GATES if g['gate_id'] in gids]
    RCASES.append({
        'case_id':cid, 'title':title,
        'classification':'MIXED' if deferred else 'LOCAL',
        'scenario_ids':sids, 'engineering_gate_ids':gids,
        'requirements':source_refs,
        'fixture_ids':fixture_ids.split(),
        'preconditions':[
            'Isolated synthetic data only; actual production local services, protected authentication/admission and durable database. No training/demo/in-memory replacement for the boundary being tested.',
            'Frozen design precedes execution. Bind to actual public/registered interfaces without changing outcomes; unavailable surface/platform is recorded, not bypassed.',
        ],
        'inputs':inputs, 'actions':actions,
        'observable_assertions':[{'assertion_id':f'{cid}-A{i:02d}', 'expected':v} for i,v in enumerate(expected,1)],
        'rejection_oracle':'A denied/cancelled-before-admission operation adds no business, cash, stock, entitlement or dispatch effects (permitted rejection/security audit only). Cancellation/timeout after possible admission never asserts rollback; recover original result and preserve physical evidence.',
        'test_layers':layers or ['L2_REAL_PRODUCTION_PERSISTENCE','L3_REAL_LOCAL_SERVICES','L4_INSTALLED_BUSINESS_E2E','L5_FAULT_SECURITY'],
        'platform_requirements':platforms or ['ALL_MASTER','ALL_CLIENT','PROTECTED_SAME_DEVICE'],
        'network_failure_profiles':profiles or ['N1','N2','N4','N5'],
        'manual_hardware_only':manual,
        'manual_or_hardware_qualification_note':('Not executed. Requires named physical hardware/OS and witnessed observations; simulator/mock evidence cannot satisfy this case.' if manual else 'Automatable design only; installed/hardware variants still need their own actual execution evidence.'),
        'central_deferred_obligations':deferred or [],
        'owner_question_ids':questions or [],
        'evidence_to_collect':[
            'Exact source/build/artifact/dependency/schema/config identity, fixture seed, platform/roles/driver/network/fault schedule and timestamp.',
            'Independent fresh production read/ledger/operation/checkpoint observations, UI semantic/assertion record and redacted screenshots/logs only as supporting evidence.',
            'Per-assertion actual result and pass/fail/blocked reason; no result is inferred from the design inventory or other platform totals.',
        ],
        **BASE,
    })
