"""Requirements-only design artifact authoring. Does not load or run application code."""

import csv
import hashlib
import io
import json
import pathlib
import uuid
from datetime import datetime, timezone
from fractions import Fraction

ROOT = pathlib.Path('/root/projects/ukkera/kmp-apps-pos/qa/pos')
OUT = ROOT / 'designs/local-inventory-transfer-v1'
ORIGINAL = ROOT / 'requirements/original'
DESIGNER = '/root/inventory_transfer_test_design'
NAMESPACE = uuid.UUID('3b9ac3e8-04de-50e6-87ce-58d15aa4ee21')
IDS = {}


def uid(alias):
    IDS.setdefault(alias, str(uuid.uuid5(NAMESPACE, alias)))
    return IDS[alias]


def write_json(name, value):
    (OUT / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def pool(alias, sku, warehouse, quantity, value_minor, **extra):
    return dict(valuation_owner_id=uid(alias), sku_id=uid(sku), warehouse_id=uid(warehouse),
                ownership='COMPANY_OWNED', owned_on_hand_base=quantity,
                carrying_value=dict(currency='EGP', minor=value_minor), revision='9', **extra)


def position(alias, sku, warehouse, quantity, lot=None, serial=None, **extra):
    value = dict(position_id=uid(alias), sku_id=uid(sku), warehouse_id=uid(warehouse),
                 physical_base_quantity=quantity, reserved_base_quantity='0', revision='9',
                 ownership='COMPANY_OWNED', quality='RELEASED', expiry_date=None,
                 receipt_provenance_ids=[], lot_id=uid(lot) if lot else None,
                 serial_id=uid(serial) if serial else None)
    value.update(extra)
    return value


def receipt(alias, sku, quantity, cost_minor, lot=None, serials=None, **extra):
    value = dict(receipt_id=uid(alias), sku_id=uid(sku), accepted_base_quantity=quantity,
                received_value_minor=cost_minor, currency='EGP',
                lot_id=uid(lot) if lot else None,
                serial_ids=[uid(s) for s in (serials or [])], quality='RELEASED',
                ownership='COMPANY_OWNED', conversion_snapshot=dict(unit=uid('EACH'), numerator='1', denominator='1', revision='1'),
                historical=True)
    value.update(extra)
    return value


COMMON_NO_EFFECTS = [
    'The rejected command has exact deltas 0 for every physical, owned, reserved, available, quarantined and in-transit quantity and every inventory carrying value.',
    'Every reservation ID, allocation, collection linkage, paid/unknown state and original receipt/lot/serial provenance is unchanged.',
    'Sales, issued cost, customer collection/refund obligations, supplier payable/claim, drawer/safe custody and actual cash all have delta 0.',
    'No successful transfer, consumed source allocation, business stock/financial journal effect or downstream business job is created. A durable rejection/intent record and safe denial audit are permitted.',
    'Direct quantity reads and a separately authorized cost/ledger read from a fresh production connection agree with the pre-command snapshot. UI and result do not advertise a completed move.'
]
COMMON_COMMIT = [
    'At confirmed completed same-branch move, the exact source decrease equals the exact destination increase; aggregate company-owned quantity and carrying value are conserved.',
    'One durable operation identity owns one logical move effect. Stored result, movement/source identities, captured actor, reason and original provenance are recoverable independently of the initiating screen.',
    'Transfer is neither a sale nor a new purchase, cash movement, supplier payment or revenue. All these balances have delta 0 unless a later explicitly identified workflow changes them.',
    'Current quantities and costs are checked through separate production reads, including a fresh persisted connection/process. The command return alone is insufficient.',
    'No unavailable/foreign/duplicate serial quantity is created, original receipt and earlier sale/issue snapshots are immutable, and quantity-only access does not reveal protected costs.'
]


def request(variant_id, source='P_AVG_NEW', destination='WD', sku='SKU_AVG', quantity='4', unit='EACH', source_warehouse='WS', revision='9', **extra):
    value = dict(operation_id=uid(variant_id + ':operation'), initiating_account_id=uid('INV1'),
                 source_position_id=uid(source), source_warehouse_id=uid(source_warehouse),
                 destination_warehouse_id=uid(destination), sku_id=uid(sku),
                 quantity=quantity, unit_id=uid(unit), exact_base_quantity=quantity,
                 expected_source_position_revision=revision, reason='Replenish selling warehouse',
                 requested_branch_id=uid('B_C1_A'))
    value.update(extra)
    return value


def variant(case_id, suffix, inputs, actions, expected_numbers=None, assertions=None,
            rejection=False, prerequisites=None, ambiguities=None, profiles=None, binding='BOUND_BUSINESS_ORACLE'):
    return dict(id=case_id + '-' + suffix, status='NOT_RUN', frozen=False,
                expectation_binding=binding, inputs=inputs, actions=actions,
                exact_expected_numbers=expected_numbers or {},
                assertions=(COMMON_NO_EFFECTS if rejection else COMMON_COMMIT) + (assertions or []),
                execution_prerequisites=prerequisites or [], owner_ambiguities=ambiguities or [],
                network_failure_profiles=profiles or ['N1', 'N2'])


trace_bytes = (ORIGINAL / 'POS_TEST_TRACEABILITY.csv').read_bytes()
trace_text = trace_bytes.decode('utf-8')
reader = csv.DictReader(io.StringIO(trace_text, newline=''))
trace_rows = list(reader)
assert len(trace_rows) == 141
trace_by_id = {row['scenario_id']: row for row in trace_rows}

SECTIONS = {
    'D2': ('POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md', '2.1–2.2 Required scalars, rounding and tenant boundaries', 25),
    'D4': ('POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md', '4.5 Stock, custody, counts and transfers', 158),
    'D5': ('POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md', '5.1–5.4 Command envelope, execution and recovery', 250),
    'D6': ('POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md', '6 Procedure groups and protected read projections', 313),
    'D8': ('POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md', '8 Authority and complete recovery records', 349),
    'D11': ('POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md', '11 Required cross-domain proof and valuation regressions', 397),
    'O2': ('POS_OPERATIONAL_SPECIFICATION.md', '2 Accounts, ownership and everyday access', 24),
    'O6': ('POS_OPERATIONAL_SPECIFICATION.md', '6.1–6.2 Kitchen issue, prepaid reservations and cancellation', 132),
    'O8': ('POS_OPERATIONAL_SPECIFICATION.md', '8 Retail stock availability and same-branch returns', 188),
    'O11': ('POS_OPERATIONAL_SPECIFICATION.md', '11 First-release feature baseline, valuation and transfers', 260),
    'P4': ('POS_PURCHASING_AND_RECEIVING_DESIGN.md', '4 Receiving, units and quality', 43),
    'P5': ('POS_PURCHASING_AND_RECEIVING_DESIGN.md', '5 Invoice matching and supplier payment', 61),
    'P6': ('POS_PURCHASING_AND_RECEIVING_DESIGN.md', '6 Supplier returns and corrections', 73),
    'P7': ('POS_PURCHASING_AND_RECEIVING_DESIGN.md', '7 Valuation and acquisition costs', 83),
    'C1': ('POS_COMPANY_POLICIES_AND_CATALOG.md', '1 Company head, delegation and configurable limits', 5),
    'C2': ('POS_COMPANY_POLICIES_AND_CATALOG.md', '2 Reports, exports and operational alerts', 27),
    'C6': ('POS_COMPANY_POLICIES_AND_CATALOG.md', '6 Composable catalog, units, lot/expiry and serial identity', 88),
    'C8': ('POS_COMPANY_POLICIES_AND_CATALOG.md', '8 Everyday interface and operational recovery', 138),
    'T2': ('POS_TEST_AND_QUALITY_PLAN.md', '2–3 Non-negotiable invariants and actual production test layers', 28),
    'T4': ('POS_TEST_AND_QUALITY_PLAN.md', '4 Fixtures, platform roles and network/failure profiles', 62),
    'T5': ('POS_TEST_AND_QUALITY_PLAN.md', '5 Required command expansion', 110),
    'T6': ('POS_TEST_AND_QUALITY_PLAN.md', '6 Exact arithmetic and independent reference models', 129),
    'T7': ('POS_TEST_AND_QUALITY_PLAN.md', '7 Room, storage and crash consistency gates', 147),
    'T9': ('POS_TEST_AND_QUALITY_PLAN.md', '9 Authentication, tenancy and transport security', 181),
    'T10': ('POS_TEST_AND_QUALITY_PLAN.md', '10 Fault, race, recovery and reconciliation matrix', 200),
    'T11': ('POS_TEST_AND_QUALITY_PLAN.md', '11 Navigation and application behavior', 223),
    'T12': ('POS_TEST_AND_QUALITY_PLAN.md', '12 Localized UX and business rehearsals', 249),
    'T14': ('POS_TEST_AND_QUALITY_PLAN.md', '14 Required OS and physical peripheral matrix', 295),
    'T16': ('POS_TEST_AND_QUALITY_PLAN.md', '16 Evidence, original-row preservation and release verdict', 333),
}


def source(key):
    name, section, line = SECTIONS[key]
    return dict(path=str(ORIGINAL / name), section=section, line_anchor=line)


def gate(gate_id):
    prefix = gate_id.split('-')[1]
    key = {'DB': 'T7', 'SEC': 'T9', 'RES': 'T10', 'NAV': 'T11', 'UX': 'T12'}[prefix]
    return dict(id=gate_id, source=source(key), scope='TRANSFER_PACKET_SUBSET; no whole-gate pass is claimed')


def case(case_id, title, fixture_ids, scenarios, gates, sections, variants, ambiguities=None,
         profiles=None, layers=None, residual=False):
    if residual:
        for v in variants:
            v['assertions'] = [a for a in v['assertions'] if a not in COMMON_COMMIT] + [
                'This positive original-scope workflow remains NOT_RUN and unbound; denial at the safe-stock boundary is not a passing substitute.',
                'Actual production persistence/RPC/business UI, stable identities, current authorization, original actor/provenance and exact effect-specific stock/value/money outcomes must be separately verified.'
            ]
    return dict(id=case_id, title=title, version='draft-v1', status='NOT_RUN', frozen=False,
                designer=DESIGNER, implementer='/root', executor=None,
                applicability='ORIGINAL_SCOPE_RESIDUAL_NOT_BOUND' if residual else 'SAFE_LOCAL_COMPANY_OWNED_RELEASED_STOCK',
                fixture_ids=['LIT-F-BASE'] + fixture_ids,
                original_scenarios=[dict(id=s, source=str(ORIGINAL / trace_by_id[s]['acceptance_source'])) for s in scenarios],
                original_requirement_sections=[source(k) for k in sections],
                engineering_gates=[gate(g) for g in gates],
                required_layers=layers or ['L2', 'L3', 'L4', 'L5'],
                required_platform_roles=['ALL-MASTER', 'ALL-CLIENT'],
                required_network_failure_profiles=profiles or ['N1', 'N2', 'N4', 'N5'],
                owner_ambiguities=ambiguities or [], variants=variants)


BASE = {
    'id': 'LIT-F-BASE', 'version': 'draft-v1', 'status': 'NOT_RUN', 'frozen': False,
    'qualification_mode': 'SYNTHETIC_LOCAL_QUALIFICATION_CHECKPOINT; not proof of real central enrollment or production administration',
    'scope': {'organization_id': uid('O1'), 'clothing_company_id': uid('C1'), 'restaurant_company_id': uid('C2'),
              'clothing_branches': [uid('B_C1_A'), uid('B_C1_B')],
              'restaurant_branches': [uid('B_C2_A'), uid('B_C2_B')],
              'unrelated_organization_id': uid('O2'), 'unrelated_company_id': uid('C3'), 'unrelated_branch_id': uid('B_C3_A')},
    'clock': {'utc': '2026-10-27T12:00:00Z', 'branch_timezone': 'Africa/Cairo',
              'expiry_boundary_tests': 'Use clearly before/after expiry, not an assumed inclusive cutoff. A-EXPIRY remains unbound.'},
    'arithmetic': {'currency': 'EGP', 'money_scale': 2, 'quantity_max_scale': 6,
                   'unit_cost_max_scale': 8, 'posting_rounding': 'Original default: half-up at one EGP minor unit',
                   'alternative_owner_policy': 'SEPARATE_UNBOUND_VARIANT; requires separately designed frozen version',
                   'average_oracle': 'exact carrying value divided by exact owned pool quantity; ratios are mathematical expectations, not a prescribed storage representation'},
    'sale_policy': {'synthetic_unit_price_minor': '5000', 'tax_rate': '0', 'discount_minor': '0',
                    'service_fee_minor': '0', 'delivery_fee_minor': '0', 'fulfillment': 'RETAIL_COLLECTION_BEFORE_RELEASE',
                    'legal_qualification': 'Zero-tax synthetic arithmetic fixture; no fiscal exemption/compliance claim'},
    'units': [
        {'id': uid('EACH'), 'code': 'each', 'dimension': 'count', 'quantity_scale': 0, 'ratio_to_base': ['1', '1']},
        {'id': uid('KG'), 'code': 'kg', 'dimension': 'mass', 'quantity_scale': 6, 'ratio_to_base': ['1', '1']},
        {'id': uid('GRAM'), 'code': 'g', 'dimension': 'mass', 'quantity_scale': 0, 'ratio_to_kg': ['1', '1000']},
        {'id': uid('CARTON'), 'code': 'carton', 'dimension': 'count', 'quantity_scale': 0, 'product_specific_conversion': True},
        {'id': uid('METER'), 'code': 'm', 'dimension': 'length', 'quantity_scale': 6, 'ratio_to_base': ['1', '1']}
    ],
    'warehouses': [
        {'id': uid('WS'), 'branch_id': uid('B_C1_A'), 'label_en': 'Back room', 'label_ar': 'المخزن الخلفي', 'role': 'SELLABLE'},
        {'id': uid('WD'), 'branch_id': uid('B_C1_A'), 'label_en': 'Sales floor', 'label_ar': 'صالة البيع', 'role': 'SELLABLE'},
        {'id': uid('WD2'), 'branch_id': uid('B_C1_A'), 'label_en': 'Second local warehouse', 'role': 'SELLABLE'},
        {'id': uid('WM2'), 'branch_id': uid('B_C1_A'), 'label_en': 'Second source', 'role': 'SELLABLE'},
        {'id': uid('W_QUAR'), 'branch_id': uid('B_C1_A'), 'role': 'QUARANTINE'},
        {'id': uid('W_REJECT'), 'branch_id': uid('B_C1_A'), 'role': 'REJECTED_SUPPLIER_CUSTODY'},
        {'id': uid('W_C1_B'), 'branch_id': uid('B_C1_B'), 'role': 'SELLABLE'},
        {'id': uid('W_OTHER_COMPANY'), 'branch_id': uid('B_C2_A'), 'role': 'SELLABLE'},
        {'id': uid('W_OTHER_ORG'), 'branch_id': uid('B_C3_A'), 'role': 'SELLABLE'},
        {'id': uid('W_R_SOURCE'), 'branch_id': uid('B_C2_A'), 'role': 'SELLABLE'},
        {'id': uid('W_R_KITCHEN'), 'branch_id': uid('B_C2_A'), 'role': 'SELLABLE'}
    ],
    'identities': [
        {'id': uid('INV1'), 'branch_id': uid('B_C1_A'), 'active': True,
         'allow': ['stock.quantity.read', 'same_branch_move.request', 'move.detail.read'],
         'deny': ['stock.cost.read', 'move.cost.read', 'cost.export', 'company_policy.admin']},
        {'id': uid('INV2'), 'branch_id': uid('B_C1_A'), 'active': True,
         'allow': ['stock.quantity.read', 'same_branch_move.request', 'move.detail.read'], 'deny': ['stock.cost.read', 'move.cost.read', 'cost.export']},
        {'id': uid('COST'), 'branch_id': uid('B_C1_A'), 'active': True,
         'allow': ['stock.quantity.read', 'move.detail.read', 'stock.cost.read', 'move.cost.read'], 'deny': ['cost.export', 'same_branch_move.request']},
        {'id': uid('CASHIER'), 'branch_id': uid('B_C1_A'), 'active': True,
         'allow': ['own_order.sale', 'own_drawer.collect', 'own_order.refund'], 'deny': ['same_branch_move.request', 'stock.cost.read', 'cost.export']},
        {'id': uid('MANAGER'), 'branch_id': uid('B_C1_A'), 'active': True,
         'allow': ['same_branch_move.request', 'stock.quantity.read', 'move.detail.read', 'scoped_pending_operation.recover'],
         'deny': ['stock.cost.read', 'company_policy.admin', 'master.replace']},
        {'id': uid('RECOVERY'), 'branch_id': uid('B_C1_A'), 'active': True,
         'allow': ['company_named_local_recovery', 'scoped_pending_operation.recover'], 'prepared_local_recovery_authentication': True},
        {'id': uid('SAME_HUMAN_B'), 'branch_id': uid('B_C1_B'), 'active': True, 'directory_link_only': uid('INV1'), 'allow': ['stock.quantity.read']},
        {'id': uid('COMPANY_HEAD'), 'context': 'CENTRAL_ADMIN_ONLY', 'allow': ['company_policy.admin'], 'local_branch_session': False},
        {'id': uid('RINV'), 'branch_id': uid('B_C2_A'), 'active': True, 'allow': ['same_branch_move.request', 'stock.quantity.read', 'move.detail.read']},
        {'id': uid('RCASH'), 'branch_id': uid('B_C2_A'), 'active': True, 'allow': ['own_order.sale', 'own_drawer.collect', 'own_order.refund']},
        {'id': uid('KDS'), 'branch_id': uid('B_C2_A'), 'service_session': True, 'allow': ['assigned_station.task.read', 'assigned_station.start'], 'deny': ['same_branch_move.request', 'stock.cost.read']}
    ],
    'devices': [{'id': uid(a), 'admitted_branch_id': uid('B_C1_A'), 'role': role}
                for a, role in [('MASTER', 'ACTIVE_MASTER'), ('CLIENT1', 'ADMITTED_CLIENT'), ('CLIENT2', 'ADMITTED_CLIENT'), ('NEW_MASTER', 'ADMITTED_NON_AUTHORITATIVE_RECOVERY_TARGET')]] +
               [{'id': uid('UNADMITTED'), 'role': 'UNADMITTED'}, {'id': uid('RETIRED'), 'admitted_branch_id': uid('B_C1_A'), 'role': 'RETIRED_DEVICE'}],
    'sessions': [{'id': uid(a + ':session'), 'account_id': uid(a), 'device_id': uid(d), 'status': 'ACTIVE', 'active_policy_revision': '7'}
                 for a, d in [('INV1', 'CLIENT1'), ('INV2', 'CLIENT2'), ('COST', 'CLIENT2'), ('CASHIER', 'CLIENT1'), ('MANAGER', 'CLIENT2'), ('RECOVERY', 'NEW_MASTER')]],
    'session_variants': {'expired': uid('INV1:expired-session'), 'revoked': uid('INV1:revoked-session'),
                         'device_only': uid('CLIENT1:device-only'), 'central_only': uid('COMPANY_HEAD:central-session')},
    'cash_baseline': {'drawer_id': uid('DRAWER1'), 'cash_session_id': uid('CASH_SESSION1'), 'custodian_id': uid('CASHIER'),
                      'opening_minor': '100000', 'actual_cash_minor': '100000', 'sales_minor': '0',
                      'collection_minor': '0', 'refund_minor': '0', 'pay_out_minor': '0', 'safe_drop_minor': '0', 'external_tender_minor': '0'},
    'empty_baseline': ['open customer orders except case-specific reservations', 'supplier payables/claims except case-specific documents',
                       'in-transit custody', 'return entitlements except case-specific sales', 'pending print/fiscal work'],
    'policy_activation': {'current_local_revision': '7', 'locally_activated_denial_revision': '8',
                          'delivery_fixture': 'Authenticated synthetic qualification release; not a fake central service or real central publication claim'},
    'reset': 'Independent isolated production-compatible fixture checkpoint per variant; identical IDs may be reused only in a fresh isolated run namespace.'
}
BASE['scope_inheritance'] = 'Each fixture inherits C1/B_C1_A unless it explicitly declares another company/branch. Positions, valuation owners, historical documents and sessions carry that scope; unrelated entities are explicitly scoped.'
BASE['dynamic_input_bindings'] = {
    'CURRENT_FROM_A1': 'Use the authorized current source-position revision read after first distinct IVT-002 move; store the actual decimal revision in execution input evidence.',
    'CURRENT_FROM_A2': 'Use the authorized current source-position revision after the second distinct IVT-002 move/restart.',
    'CURRENT_AFTER_EXPIRY': 'Use the authorized current source-position revision after the explicitly configured ordinary expiry resolution in IVT-006-C.',
    'new_destination_position': 'Read the unique current position identified by committed move result or the authorized exact warehouse/SKU/lot/serial projection; use that returned stable ID and current revision in the next phase.',
    'new_operation_after_business_conflict': 'Generate and durably save a new ID only for the deliberately refreshed new business request explicitly specified by the case; recovery of the original unknown/matching request retains its original ID.'
}
BASE['foreign_identity_probe_fixtures'] = [
    {'position_id': uid('P_FOREIGN_BRANCH'), 'sku_id': uid('SKU_AVG'), 'company_id': uid('C1'), 'branch_id': uid('B_C1_B'), 'warehouse_id': uid('W_C1_B'), 'base_quantity': '5', 'value_minor': '10000'},
    {'position_id': uid('P_FOREIGN_COMPANY'), 'sku_id': uid('SKU_FOREIGN_C2'), 'company_id': uid('C2'), 'branch_id': uid('B_C2_A'), 'warehouse_id': uid('W_OTHER_COMPANY'), 'base_quantity': '5', 'value_minor': '10000'},
    {'position_id': uid('P_FOREIGN_ORG'), 'sku_id': uid('SKU_FOREIGN_C3'), 'company_id': uid('C3'), 'organization_id': uid('O2'), 'branch_id': uid('B_C3_A'), 'warehouse_id': uid('W_OTHER_ORG'), 'base_quantity': '5', 'value_minor': '10000'}
]

AVG = {
    'id': 'LIT-F-AVG', 'sku_id': uid('SKU_AVG'), 'activity': 'CLOTHING_OR_PACKAGED_RETAIL',
    'base_unit_id': uid('EACH'), 'tracking': 'LOT; not serial', 'barcode': '000004200031',
    'receipt_sources': [receipt('R_OLD', 'SKU_AVG', '10', '20000', 'LOT_OLD'),
                        receipt('R_NEW', 'SKU_AVG', '10', '30000', 'LOT_NEW'),
                        receipt('R_DEST', 'SKU_AVG', '8', '32000', 'LOT_DEST')],
    'positions': [position('P_AVG_OLD', 'SKU_AVG', 'WS', '10', 'LOT_OLD', receipt_provenance_ids=[uid('R_OLD')]),
                  position('P_AVG_NEW', 'SKU_AVG', 'WS', '10', 'LOT_NEW', receipt_provenance_ids=[uid('R_NEW')]),
                  position('P_AVG_DEST', 'SKU_AVG', 'WD', '8', 'LOT_DEST', receipt_provenance_ids=[uid('R_DEST')])],
    'valuation_owners': [pool('V_AVG_SOURCE', 'SKU_AVG', 'WS', '20', '50000'), pool('V_AVG_DEST', 'SKU_AVG', 'WD', '8', '32000')],
    'destination_revision': '5', 'destination_for_new_position': 'No LOT_NEW position exists in WD; a LOT_DEST position does. WD2 contains no position/pool for this SKU.',
    'physical_total_base': '28', 'owned_value_total_minor': '82000', 'sellable_total_base': '28',
    'historical_source_note': 'Receipt provenance is retained. Historical receipt settlement is outside the current drawer cut and does not change current cash baseline.',
    'after_move_4': {'source_pool_base': '16', 'source_pool_value_minor': '40000', 'source_new_lot_base': '6',
                     'destination_pool_base': '12', 'destination_pool_value_minor': '42000', 'destination_new_lot_base': '4', 'moved_value_minor': '10000'}
}

AVG['existing_matching_destination_variant'] = {
    'applies_to': 'IVT-001-B; independent reset, replacing only the destination historical sources/positions below',
    'replacement_destination_receipts': [receipt('R_DEST_MATCH', 'SKU_AVG', '3', '12000', 'LOT_NEW'), receipt('R_DEST_REST', 'SKU_AVG', '5', '20000', 'LOT_DEST')],
    'replacement_destination_positions': [position('P_AVG_DEST_MATCH', 'SKU_AVG', 'WD', '3', 'LOT_NEW', revision='5', receipt_provenance_ids=[uid('R_DEST_MATCH')]),
                                          position('P_AVG_DEST', 'SKU_AVG', 'WD', '5', 'LOT_DEST', revision='5', receipt_provenance_ids=[uid('R_DEST_REST')])],
    'unchanged_destination_pool': {'base_quantity': '8', 'value_minor': '32000'},
    'source_receipts_unchanged': [uid('R_OLD'), uid('R_NEW')],
    'after_move_matching_position_base': '7', 'after_move_other_destination_position_base': '5'
}

ROUND = {'id': 'LIT-F-ROUND', 'sku_id': uid('SKU_ROUND'), 'base_unit_id': uid('KG'), 'quantity_scale': 6,
         'positions': [position('P_ROUND', 'SKU_ROUND', 'WS', '0.3', 'LOT_ROUND', receipt_provenance_ids=[uid('R_ROUND')])],
         'valuation_owners': [pool('V_ROUND', 'SKU_ROUND', 'WS', '0.3', '100')],
         'receipt_sources': [dict(receipt_id=uid('R_ROUND'), lot_id=uid('LOT_ROUND'), exact_base_quantity='0.3', received_value_minor='100', ownership='COMPANY_OWNED', quality='RELEASED')],
         'destination': {'warehouse_id': uid('WD2'), 'matching_position_exists': False, 'pool_exists': False},
         'independent_allocations_minor': ['33', '34', '33'],
         'independent_calculation': ['100 * (0.1/0.3) = 100/3 -> half-up 33', '67 * (0.1/0.2) = 67/2 -> half-up 34', 'final 0.1 consumes remaining 33 exactly'],
         'total_base': '0.3', 'total_value_minor': '100'}

PACK = {'id': 'LIT-F-PACK', 'sku_id': uid('SKU_PACK'), 'base_unit_id': uid('EACH'), 'barcode': '000012003400',
        'positions': [position('P_PACK', 'SKU_PACK', 'WS', '24', 'LOT_PACK', receipt_provenance_ids=[uid('R_PACK')])],
        'valuation_owners': [pool('V_PACK', 'SKU_PACK', 'WS', '24', '48000')],
        'receipt_sources': [dict(receipt_id=uid('R_PACK'), carton_quantity='2', base_quantity='24', value_minor='48000',
                                conversion_snapshot={'unit_id': uid('CARTON'), 'revision': '5', 'numerator': '12', 'denominator': '1'}, lot_id=uid('LOT_PACK'))],
        'active_future_conversion': {'unit_id': uid('CARTON'), 'revision': '6', 'numerator': '10', 'denominator': '1'},
        'destination': {'warehouse_id': uid('WD2'), 'matching_position_exists': False, 'pool_exists': False}}

SERIAL = {'id': 'LIT-F-SERIAL', 'sku_id': uid('SKU_SERIAL'), 'base_unit_id': uid('EACH'), 'quantity_scale': 0,
          'identity_qualification': 'Company-assigned/reserved serial identities authenticated before offline local operation; no arbitrary global offline uniqueness claim',
          'serials': [{'id': uid(a), 'text': s, 'receipt_id': uid(r), 'company_id': uid('C1'), 'sku_id': uid('SKU_SERIAL'), 'registration': 'QUALIFIED'}
                     for a, s, r in [('SN_A', '000A-设备-١', 'R_SN_A'), ('SN_B', '000B-02', 'R_SN_B'), ('SN_C', '000C-03', 'R_SN_C'), ('SN_D', '000D-04', 'R_SN_D')]],
          'positions': [position('P_SN_' + s, 'SKU_SERIAL', wh, '1', serial='SN_' + s, receipt_provenance_ids=[uid('R_SN_' + s)])
                        for s, wh in [('A', 'WS'), ('B', 'WS'), ('C', 'WS'), ('D', 'WD')]],
          'receipt_sources': [receipt('R_SN_' + s, 'SKU_SERIAL', '1', val, serials=['SN_' + s])
                              for s, val in [('A', '2000'), ('B', '2500'), ('C', '3000'), ('D', '4000')]],
          'valuation_owners': [pool('V_SN_S', 'SKU_SERIAL', 'WS', '3', '7500'), pool('V_SN_D', 'SKU_SERIAL', 'WD', '1', '4000')],
          'invalid_identity_variants': {'unqualified_serial_id': uid('SN_UNQUALIFIED'), 'other_sku_serial_id': uid('SN_OTHER_SKU'),
                                        'other_company_serial_id': uid('SN_OTHER_COMPANY'), 'already_destination_serial_id': uid('SN_D')}}

HOLDS = {'id': 'LIT-F-HOLDS', 'sku_id': uid('SKU_HOLD'), 'base_unit_id': uid('EACH'),
         'positions': [position('P_HOLD', 'SKU_HOLD', 'WS', '10', 'LOT_HOLD', reserved_base_quantity='7', receipt_provenance_ids=[uid('R_HOLD')]),
                       position('P_HOLD_DEST', 'SKU_HOLD', 'WD', '2', 'LOT_HOLD_DEST')],
         'valuation_owners': [pool('V_HOLD_S', 'SKU_HOLD', 'WS', '10', '10000'), pool('V_HOLD_D', 'SKU_HOLD', 'WD', '2', '4000')],
         'reservations': [
             {'id': uid('H_ORDINARY'), 'position_id': uid('P_HOLD'), 'source_order_id': uid('O_ORDINARY'), 'quantity': '2', 'collection_state': 'NOT_STARTED', 'expiry_utc': '2026-10-27T12:30:00Z', 'ordinary_expiry_enabled': True},
             {'id': uid('H_PAID'), 'position_id': uid('P_HOLD'), 'source_order_id': uid('O_PAID'), 'quantity': '3', 'collection_state': 'PAID_UNSENT', 'nominal_expiry_utc': '2026-10-27T12:05:00Z', 'paid_minor': '15000', 'recorded_tender': 'SYNTHETIC_EXTERNAL_ATTESTATION'},
             {'id': uid('H_UNKNOWN'), 'position_id': uid('P_HOLD'), 'source_order_id': uid('O_UNKNOWN'), 'quantity': '2', 'collection_state': 'OUTCOME_UNKNOWN', 'nominal_expiry_utc': '2026-10-27T12:05:00Z', 'pending_operation_id': uid('UNKNOWN_COLLECTION'), 'attested_possible_minor': '10000'}],
         'at_initial_clock': {'reserved': '7', 'available': '3'},
         'at_2026_10_27_14_00_after_only_ordinary_expiry': {'reserved': '5', 'available': '5'},
         'cash_baseline_note': 'Paid/unknown evidence is an external synthetic event, not an extra drawer collection. No real payment is made.'}

QUALITY = {'id': 'LIT-F-QUALITY', 'sku_id': uid('SKU_DAIRY'), 'base_unit_id': uid('EACH'), 'tracking': 'LOT_AND_EXPIRY',
           'declared_pool_membership': 'Owned non-sellable custody remains in owned carrying-value totals for this fixture; supplier-owned custody is excluded. This is a fixture ownership contract, not storage layout.',
           'positions': [
               position('P_FRESH', 'SKU_DAIRY', 'WS', '4', 'LOT_FRESH', expiry_date='2026-10-28', receipt_provenance_ids=[uid('R_FRESH')]),
               position('P_EXPIRED', 'SKU_DAIRY', 'WS', '2', 'LOT_EXPIRED', expiry_date='2025-12-31', receipt_provenance_ids=[uid('R_EXPIRED')]),
               position('P_RECALLED', 'SKU_DAIRY', 'WS', '2', 'LOT_RECALLED', quality='RECALLED', expiry_date='2030-12-31', receipt_provenance_ids=[uid('R_RECALLED')]),
               position('P_OWNED_QUAR', 'SKU_DAIRY', 'WS', '2', 'LOT_QUAR', quality='QUARANTINE', expiry_date='2030-12-31', receipt_provenance_ids=[uid('R_QUAR')]),
               position('P_SUPPLIER', 'SKU_DAIRY', 'WS', '2', 'LOT_SUPPLIER', ownership='SUPPLIER_OWNED', quality='REJECTED_HELD', expiry_date='2030-12-31', receipt_provenance_ids=[uid('R_SUPPLIER')])],
           'valuation_owners': [pool('V_QUALITY', 'SKU_DAIRY', 'WS', '10', '10000')],
           'physical_total': '12', 'owned_total': '10', 'available_total': '4', 'supplier_owned_held': '2',
           'supplier_owned_purchased_value_minor': '0', 'destination_initial': {'owned_base': '0', 'owned_value_minor': '0'},
           'safe_operation_precondition': 'Caller requests COMPANY_OWNED + RELEASED stock; that assertion must match actual custody/quality. A general quarantined/supplier custody workflow is a residual, not passed by these denials.'}

LAST = {'id': 'LIT-F-LAST', 'sku_id': uid('SKU_LAST'), 'base_unit_id': uid('EACH'),
        'positions': [position('P_LAST', 'SKU_LAST', 'WS', '1', 'LOT_LAST')],
        'valuation_owners': [pool('V_LAST', 'SKU_LAST', 'WS', '1', '2500')],
        'destinations': [{'id': uid('WD'), 'quantity': '0', 'value_minor': '0'}, {'id': uid('WD2'), 'quantity': '0', 'value_minor': '0'}],
        'sale_price_minor': '4000', 'source_revision': '9', 'reservation_initial': '0'}

MERGE = {'id': 'LIT-F-MERGE', 'sku_id': uid('SKU_MERGE'), 'base_unit_id': uid('EACH'),
         'positions': [position('P_MERGE_S1', 'SKU_MERGE', 'WS', '2', 'LOT_MERGE_1'),
                       position('P_MERGE_S2', 'SKU_MERGE', 'WM2', '2', 'LOT_MERGE_2'),
                       position('P_MERGE_D', 'SKU_MERGE', 'WD', '1', 'LOT_MERGE_D')],
         'valuation_owners': [pool('V_MERGE_1', 'SKU_MERGE', 'WS', '2', '2000'), pool('V_MERGE_2', 'SKU_MERGE', 'WM2', '2', '6000'), pool('V_MERGE_D', 'SKU_MERGE', 'WD', '1', '5000')],
         'destination_revision': '5', 'total_quantity': '5', 'total_value_minor': '13000'}

ING = {'id': 'LIT-F-INGREDIENT', 'company_id': uid('C2'), 'branch_id': uid('B_C2_A'),
       'master_device_id': uid('RESTAURANT_MASTER'), 'client_device_id': uid('RESTAURANT_CLIENT'),
       'accounts': {'inventory': uid('RINV'), 'cashier': uid('RCASH'), 'station': uid('KDS')},
       'positions': [position('P_BREAD_SOURCE', 'SKU_BREAD', 'W_R_SOURCE', '10', 'LOT_BREAD'),
                     position('P_MEAT_KITCHEN', 'SKU_MEAT', 'W_R_KITCHEN', '1500', 'LOT_MEAT')],
       'valuation_owners': [pool('V_BREAD_SOURCE', 'SKU_BREAD', 'W_R_SOURCE', '10', '10000'), pool('V_MEAT_KITCHEN', 'SKU_MEAT', 'W_R_KITCHEN', '1500', '15000')],
       'units': {'bread': uid('EACH'), 'meat': uid('GRAM')},
       'recipe': {'id': uid('BURGER_RECIPE'), 'revision': '3', 'output_sku_id': uid('SKU_BURGER'),
                  'per_portion': [{'sku_id': uid('SKU_BREAD'), 'base_quantity': '1'}, {'sku_id': uid('SKU_MEAT'), 'base_quantity': '150'}],
                  'price_minor': '6000', 'tax_rate': '0', 'required_station_ids': [uid('BURGER_STATION')]},
       'drawer': {'id': uid('R_DRAWER'), 'session_id': uid('R_CASH_SESSION'), 'custodian_id': uid('RCASH'), 'opening_minor': '100000', 'actual_minor': '100000'},
       'order_id': uid('BURGER_ORDER'), 'portion_ids': [uid('BURGER_PORTION1'), uid('BURGER_PORTION2')],
       'collection_operation_id': uid('BURGER_COLLECT'), 'send_operation_id': uid('BURGER_SEND'), 'cancel_operation_id': uid('BURGER_CANCEL1')}

INCONSISTENT = {'id': 'LIT-F-INCONSISTENT', 'sku_id': uid('SKU_INCONSISTENT'), 'base_unit_id': uid('EACH'),
                'positions': [position('P_INCONSISTENT', 'SKU_INCONSISTENT', 'WS', '0', 'LOT_INCONSISTENT')],
                'valuation_owners': [pool('V_INCONSISTENT', 'SKU_INCONSISTENT', 'WS', '0', '1')],
                'classification': 'KNOWN_COST_RECONCILIATION_ANOMALY; never present as valid opening stock',
                'destination_initial': {'quantity': '0', 'value_minor': '0'},
                'setup_prerequisite': 'A supported controlled corruption/recovery test checkpoint can expose this anomaly, or setup refuses it safely. Generic live balance mutation is not an authorized fixture technique.'}

SUPPLIER = {'id': 'LIT-F-SUPPLIER-RESIDUAL', 'sku_id': uid('SKU_SUPPLIER'), 'base_unit_id': uid('EACH'),
            'supplier_id': uid('SUPPLIER1'), 'receipt_sources': [receipt('R_SUP_20', 'SKU_SUPPLIER', '10', '20000', 'LOT_SUP_OLD'), receipt('R_SUP_30', 'SKU_SUPPLIER', '10', '30000', 'LOT_SUP_NEW')],
            'historical_sale': {'sale_id': uid('SALE_SUP_10'), 'quantity': '10', 'issued_value_minor': '25000', 'immutable': True},
            'remaining_position': position('P_SUP_REMAIN', 'SKU_SUPPLIER', 'WS', '10', 'LOT_SUP_NEW', receipt_provenance_ids=[uid('R_SUP_30')]),
            'remaining_valuation_owner': pool('V_SUP_REMAIN', 'SKU_SUPPLIER', 'WS', '10', '25000'),
            'supplier_return_quantity': '10', 'claim_requested_minor': '30000', 'agreed_credit_minor': '30000', 'favorable_cost_variance_minor': '5000',
            'tax_rate': '0', 'reservation_quantity': '0', 'supplier_claim_initial_minor': '0', 'new_actual_cash_refund_minor': '0'}

CROSS = {'id': 'LIT-F-CROSS-BRANCH-RESIDUAL', 'company_id': uid('C1'), 'source_branch_id': uid('B_C1_A'), 'destination_branch_id': uid('B_C1_B'),
         'sku_id': uid('SKU_CROSS'), 'base_unit_id': uid('EACH'), 'source_lot_id': uid('LOT_CROSS'),
         'source_receipt_id': uid('R_CROSS'), 'dispatch_operation_id': uid('CROSS_DISPATCH'), 'receipt_operation_id': uid('CROSS_RECEIVE'),
         'source': {'quantity': '20', 'value_minor': '50000'}, 'destination': {'quantity': '10', 'value_minor': '40000'},
         'in_transit_initial': {'quantity': '0', 'value_minor': '0'}, 'dispatch_quantity': '10', 'dispatch_value_minor': '25000',
         'accepted_receipt_quantity': '8', 'accepted_receipt_value_minor': '20000', 'shortage_quantity': '2', 'shortage_value_minor': '5000',
         'authenticated_dispatch_evidence': 'Required source/destination/lot/UOM/operation/carrying-value evidence, independently authenticated; exact wire shape UNBOUND',
         'separate_local_accounts': [uid('INV1'), uid('SAME_HUMAN_B')], 'cash_initial_minor': '100000'}

SERIAL['invalid_serial_probe_records'] = [
    {'serial_id': uid('SN_UNQUALIFIED'), 'company_id': uid('C1'), 'sku_id': uid('SKU_SERIAL'), 'registration': 'PENDING_UNQUALIFIED', 'physical_posted_quantity': '0'},
    {'serial_id': uid('SN_OTHER_SKU'), 'company_id': uid('C1'), 'branch_id': uid('B_C1_A'), 'sku_id': uid('SKU_OTHER_SERIAL'), 'warehouse_id': uid('WS'), 'position_id': uid('P_OTHER_SERIAL'), 'registration': 'QUALIFIED', 'physical_quantity': '1', 'value_minor': '7777'},
    {'serial_id': uid('SN_OTHER_COMPANY'), 'company_id': uid('C2'), 'branch_id': uid('B_C2_A'), 'sku_id': uid('SKU_C2_SERIAL'), 'warehouse_id': uid('W_R_SOURCE'), 'position_id': uid('P_C2_SERIAL'), 'registration': 'QUALIFIED', 'physical_quantity': '1', 'value_minor': '8888'}
]
HOLDS['receipt_sources'] = [receipt('R_HOLD', 'SKU_HOLD', '10', '10000', 'LOT_HOLD'), receipt('R_HOLD_DEST', 'SKU_HOLD', '2', '4000', 'LOT_HOLD_DEST')]
HOLDS['positions'][1]['receipt_provenance_ids'] = [uid('R_HOLD_DEST')]
QUALITY['receipt_sources'] = [
    receipt('R_FRESH', 'SKU_DAIRY', '4', '4000', 'LOT_FRESH', expiry_date='2026-10-28'),
    receipt('R_EXPIRED', 'SKU_DAIRY', '2', '2000', 'LOT_EXPIRED', expiry_date='2025-12-31'),
    receipt('R_RECALLED', 'SKU_DAIRY', '2', '2000', 'LOT_RECALLED', expiry_date='2030-12-31', current_quality='RECALLED'),
    receipt('R_QUAR', 'SKU_DAIRY', '2', '2000', 'LOT_QUAR', quality='QUARANTINE', expiry_date='2030-12-31'),
    receipt('R_SUPPLIER', 'SKU_DAIRY', '0', '0', 'LOT_SUPPLIER', physical_held_quantity='2', ownership='SUPPLIER_OWNED', quality='REJECTED_HELD', expiry_date='2030-12-31')
]
LAST['opening_stock_evidence'] = {'operation_id': uid('OPENING_LAST'), 'quantity': '1', 'value_minor': '2500', 'sales_or_revenue_minor': '0'}
LAST['positions'][0]['opening_provenance_operation_id'] = uid('OPENING_LAST')
MERGE['receipt_sources'] = [receipt('R_MERGE_1', 'SKU_MERGE', '2', '2000', 'LOT_MERGE_1'), receipt('R_MERGE_2', 'SKU_MERGE', '2', '6000', 'LOT_MERGE_2'), receipt('R_MERGE_D', 'SKU_MERGE', '1', '5000', 'LOT_MERGE_D')]
for p, name in zip(MERGE['positions'], ['R_MERGE_1', 'R_MERGE_2', 'R_MERGE_D']):
    p['receipt_provenance_ids'] = [uid(name)]
ING['receipt_sources'] = [receipt('R_BREAD', 'SKU_BREAD', '10', '10000', 'LOT_BREAD'),
                          receipt('R_MEAT', 'SKU_MEAT', '1500', '15000', 'LOT_MEAT', base_unit_id=uid('GRAM'), conversion_snapshot={'unit': uid('GRAM'), 'numerator': '1', 'denominator': '1', 'revision': '1'})]
ING['positions'][0]['receipt_provenance_ids'] = [uid('R_BREAD')]
ING['positions'][1]['receipt_provenance_ids'] = [uid('R_MEAT')]
CROSS['receipt_sources'] = [receipt('R_CROSS_OLD', 'SKU_CROSS', '10', '20000', 'LOT_CROSS_OLD'), receipt('R_CROSS_NEW', 'SKU_CROSS', '10', '30000', 'LOT_CROSS'), receipt('R_CROSS_DEST', 'SKU_CROSS', '10', '40000', 'LOT_CROSS_DEST')]
CROSS['source_receipt_id'] = uid('R_CROSS_NEW')
CROSS['source_selected_position'] = position('P_CROSS_NEW', 'SKU_CROSS', 'WS', '10', 'LOT_CROSS', receipt_provenance_ids=[uid('R_CROSS_NEW')])
CROSS['destination_receiving_account_grant'] = {'account_id': uid('SAME_HUMAN_B'), 'branch_id': uid('B_C1_B'), 'required_case_grant': 'Explicit identified inter-branch receive permission, separate from source branch session'}

fixtures = {'packet': 'local-inventory-transfer-v1', 'version': 'draft-v1', 'status': 'NOT_RUN', 'frozen': False,
            'designer': DESIGNER, 'implementer': '/root', 'executor': None,
            'seed_prerequisites': [
                'Isolated synthetic already-provisioned local branch. No live data, default production administrator, copied credentials or fake central service.',
                'Executor binds the manifest to supported production local setup/import/checkpoint provisioning and records the actual admitted identities, local policy/configuration hash and initial independent ledger cut.',
                'Every fixture must reproduce the declared business state through actual production persistence. Unsupported seeding or missing protected local provisioning is BLOCKED during execution, never an in-memory substitution.',
                'No actual external charge/refund, supplier payment, physical live stock move, remote notification, deployment or backend work is needed for these synthetic cases.'
            ],
            'fixtures': [BASE, AVG, ROUND, PACK, SERIAL, HOLDS, QUALITY, LAST, MERGE, ING, INCONSISTENT, SUPPLIER, CROSS],
            'identity_map': IDS}

cases = []

cid = 'IVT-001'
cases.append(case(cid, 'Select an exact current stock position and complete a same-branch move into an existing warehouse pool', ['LIT-F-AVG'],
                  ['STK-06', 'PUR-13', 'CFG-06', 'UX-05'], ['Q-DB-03', 'Q-SEC-02', 'Q-UX-02', 'Q-UX-04'], ['D4', 'D5', 'D6', 'O11', 'P7', 'C8', 'T6'], [
    variant(cid, 'A', request(cid+'-A'),
            ['Sign in as INV1 without cost grants. In the inventory UI select WS → SKU_AVG → exact LOT_NEW position P_AVG_NEW; also directly read that permitted position ID.',
             'Confirm destination WD, four EACH and reason. Persist the operation identity before the first mutating request; submit through the real local boundary.',
             'Open the movement detail separately; sign in with COST for the protected carrying-value view; independently read source/destination stock from a fresh persisted connection.'],
            {'before': {'source_base': '20', 'source_value_minor': '50000', 'destination_base': '8', 'destination_value_minor': '32000'},
             'after': AVG['after_move_4'], 'destination_average_EGP_per_each': '35', 'source_average_EGP_per_each': '25',
             'aggregate_base': '28', 'aggregate_value_minor': '82000', 'cash_minor': '100000', 'sales_minor': '0'},
            ['The selected LOT_NEW keeps R_NEW provenance and receipt price 30; the moved carrying value is 100, rather than 120 from the receipt cost or 200 from selling price.',
             'LOT_OLD remains 10, source LOT_NEW becomes 6, destination LOT_NEW becomes 4, destination LOT_DEST remains 8. Exactly one matching destination business position exists.',
             'Detail identifies original operation, source/destination, exact four EACH, reason, actor and provenance without granting costs to INV1.',
             'Affected current revisions change monotonically; retry returns the originally recorded affected IDs/revisions. No exact revision increment or field shape is invented.'], ambiguities=['A-REV', 'A-LOCAL-COMPLETION']),
    variant(cid, 'B', request(cid+'-B', destination_existing_position_id=uid('P_AVG_DEST_MATCH')),
            ['Reset LIT-F-AVG with its explicitly specified existing_matching_destination_variant: destination LOT_NEW already has 3 units, LOT_DEST has 5, total value320.',
             'Select source LOT_NEW current position and existing matching destination identity. Complete a four-unit move, duplicate/recover it after restart, and independently read both destination positions.'],
            {'source_pool_base': '16', 'source_pool_value_minor': '40000', 'source_new_lot_base': '6', 'destination_pool_base': '12', 'destination_pool_value_minor': '42000',
             'existing_destination_new_lot_base': '7', 'other_destination_lot_base': '5', 'moved_value_minor': '10000', 'matching_destination_position_count': '1', 'cash_minor': '100000'},
            ['The existing destination LOT_NEW identity is reused as one current business position; it has seven units, rather than an extra duplicate matching position.',
             'Its prior R_DEST_MATCH provenance and the new R_NEW transfer provenance are independently retained; earlier receipts and the original result are immutable.'], ambiguities=['A-REV'])
]))

cid = 'IVT-002'
cases.append(case(cid, 'New destination, fractional partial moves and final carrying-value residual', ['LIT-F-ROUND'], ['STK-05', 'STK-06', 'PUR-13'],
                  ['Q-DB-03', 'Q-DB-04', 'Q-RES-02'], ['D2', 'D4', 'D11', 'P7', 'T6'], [
    variant(cid, 'A', {'moves': [request(cid+'-A1', 'P_ROUND', 'WD2', 'SKU_ROUND', '0.1', 'KG'),
                                request(cid+'-A2', 'P_ROUND', 'WD2', 'SKU_ROUND', '0.1', 'KG', revision='CURRENT_FROM_A1'),
                                request(cid+'-A3', 'P_ROUND', 'WD2', 'SKU_ROUND', '0.1', 'KG', revision='CURRENT_FROM_A2')]},
            ['Verify no destination position/pool exists for this SKU.', 'Perform three independently identified 0.1 kg moves in order, refreshing current revision between distinct moves.',
             'After each move, duplicate its exact operation/payload and re-open the source/destination from a fresh production read.', 'Terminate/restart after the second completed move, then perform the final move.'],
            {'after_first': {'source_base': '0.2', 'source_value_minor': '67', 'destination_base': '0.1', 'destination_value_minor': '33', 'moved_value_minor': '33'},
             'after_second': {'source_base': '0.1', 'source_value_minor': '33', 'destination_base': '0.2', 'destination_value_minor': '67', 'moved_value_minor': '34'},
             'after_final': {'source_base': '0', 'source_value_minor': '0', 'destination_base': '0.3', 'destination_value_minor': '100', 'moved_value_minor': '33'},
             'cash_delta_minor': '0', 'physical_total_base': '0.3', 'owned_total_value_minor': '100'},
            ['The final on-hand allocation consumes the remaining 33 minor units. Zero quantity leaves zero carrying value.',
             'A retry cannot create another destination position, allocate a rounding remainder again or use the initial 100/3 average after prior moves.',
             'No floating-point tolerance is allowed; minor values are exactly 33, 34 and 33 under the declared original default.'], ambiguities=['A-ROUNDING'])
]))

cid = 'IVT-003'
cases.append(case(cid, 'Future pack conversion changes while historical receiving provenance remains exact', ['LIT-F-PACK'], ['CAT-02', 'CAT-03', 'STK-05', 'STK-06'],
                  ['Q-DB-03', 'Q-SEC-07', 'Q-UX-02'], ['D2', 'D4', 'C6', 'P4'], [
    variant(cid, 'A', request(cid+'-A', 'P_PACK', 'WD2', 'SKU_PACK', '1', 'CARTON', exact_base_quantity='10',
                             unit_conversion_snapshot={'revision': '6', 'numerator': '10', 'denominator': '1'}),
            ['Read original R_PACK: two cartons at conversion revision 5 are 24 base EACH.',
             'Create a new move under activated future carton revision 6: one carton is 10 base EACH. Check the preview, submit, then restart and recover its detail.'],
            {'source_base': '14', 'source_value_minor': '28000', 'destination_base': '10', 'destination_value_minor': '20000',
             'moved_value_minor': '20000', 'original_receipt_base': '24', 'original_receipt_cartons': '2', 'cash_delta_minor': '0'},
            ['The new movement stores its exact 1-carton/10-EACH snapshot; old R_PACK remains 2-carton/24-EACH at revision 5.',
             'Leading-zero barcode 000012003400 remains an identifier in the UI, read and provenance. No conversion is guessed from current display text.'], ambiguities=['A-REV'])
]))

cid = 'IVT-004'
cases.append(case(cid, 'Qualified serial stock moves as a partial subset or the full source set', ['LIT-F-SERIAL'], ['CAT-04', 'CAT-08', 'STK-06', 'UX-05'],
                  ['Q-DB-03', 'Q-RES-02', 'Q-UX-02'], ['D2', 'D4', 'C6', 'P4'], [
    variant(cid, 'A', request(cid+'-A', 'P_SN_A', 'WD', 'SKU_SERIAL', '2', 'EACH',
                             exact_source_position_ids=[uid('P_SN_A'), uid('P_SN_B')], selected_serial_ids=[uid('SN_A'), uid('SN_B')],
                             expected_source_position_revisions=['9', '9']),
            ['Select serials A and B as exact current positions. Confirm two whole units.', 'Complete the move; duplicate the request and restart; read all four serial identities and original receipts independently.'],
            {'source_base': '1', 'source_value_minor': '2500', 'destination_base': '3', 'destination_value_minor': '9000',
             'moved_value_minor': '5000', 'destination_average_EGP_per_each': '30', 'serial_identity_count': '4', 'cash_delta_minor': '0'},
            ['A and B exist only at WD; C remains only at WS; D remains only at WD. No serial is split, duplicated, renumbered or substituted.',
             'A receipt cost 20 and B receipt cost 25 are immutable; the selected two units leave the source at the current pool cost 25 each, not their historical sum 45.'], ambiguities=['A-REV', 'A-SERIAL-SELECTION']),
    variant(cid, 'B', request(cid+'-B', 'P_SN_A', 'WD', 'SKU_SERIAL', '3', 'EACH',
                             exact_source_position_ids=[uid('P_SN_A'), uid('P_SN_B'), uid('P_SN_C')], selected_serial_ids=[uid('SN_A'), uid('SN_B'), uid('SN_C')],
                             expected_source_position_revisions=['9', '9', '9']),
            ['Reset the original fixture. Select all three qualified source serials and complete one full move.', 'Read source/destination and duplicate the operation after restart.'],
            {'source_base': '0', 'source_value_minor': '0', 'destination_base': '4', 'destination_value_minor': '11500',
             'moved_value_minor': '7500', 'serial_identity_count': '4', 'cash_delta_minor': '0'},
            ['The full move takes all remaining 7500 minor units, preserves each serial receipt/provenance and creates no fifth identity.'], ambiguities=['A-SERIAL-SELECTION'])
]))

cid = 'IVT-005'
invalid_requests = [
    {'mutation': 'quantity', 'value': '0', 'expected_family': 'INVALID_QUANTITY'},
    {'mutation': 'quantity', 'value': '-1', 'expected_family': 'INVALID_QUANTITY'},
    {'mutation': 'quantity', 'value': '0.5', 'sku': 'SKU_SERIAL', 'expected_family': 'INVALID_QUANTITY or INVALID_CAPABILITY'},
    {'mutation': 'quantity', 'value': '0.1000001', 'sku': 'SKU_ROUND', 'unit': 'KG', 'expected_family': 'PRECISION_UNSUPPORTED'},
    {'mutation': 'quantity', 'value': 'NaN', 'expected_family': 'INPUT_VALIDATION'},
    {'mutation': 'quantity', 'value': '1e309', 'expected_family': 'INPUT_VALIDATION'},
    {'mutation': 'quantity', 'value': '9223372036854775808', 'expected_family': 'INPUT_OVERFLOW'},
    {'mutation': 'unit_id', 'value': uid('KG'), 'sku': 'SKU_PACK', 'expected_family': 'INCOMPATIBLE_DIMENSION'},
    {'mutation': 'source_position_id', 'value': 'not-a-domain-id', 'expected_family': 'INPUT_VALIDATION'},
    {'mutation': 'selected_serial_ids', 'value': [uid('SN_A'), uid('SN_A')], 'quantity': '2', 'expected_family': 'DUPLICATE_IDENTITY'},
    {'mutation': 'selected_serial_ids', 'value': [uid('SN_A')], 'quantity': '2', 'expected_family': 'SERIAL_COUNT_MISMATCH'},
    {'mutation': 'selected_serial_ids', 'value': [uid('SN_D')], 'quantity': '1', 'expected_family': 'SOURCE_IDENTITY_MISMATCH'},
    {'mutation': 'selected_serial_ids', 'value': [uid('SN_UNQUALIFIED')], 'quantity': '1', 'expected_family': 'IDENTITY_NOT_QUALIFIED'},
    {'mutation': 'selected_serial_ids', 'value': [uid('SN_OTHER_SKU')], 'quantity': '1', 'expected_family': 'CROSS_SCOPE_REFERENCE'},
    {'mutation': 'selected_serial_ids', 'value': [uid('SN_OTHER_COMPANY')], 'quantity': '1', 'expected_family': 'CROSS_SCOPE_REFERENCE'}
]
for n, item in enumerate(invalid_requests, 1):
    sku_alias = item.get('sku', 'SKU_SERIAL' if item['mutation'] == 'selected_serial_ids' else 'SKU_PACK')
    source_alias = {'SKU_SERIAL': 'P_SN_A', 'SKU_ROUND': 'P_ROUND', 'SKU_PACK': 'P_PACK'}[sku_alias]
    unit_alias = 'KG' if sku_alias == 'SKU_ROUND' else 'EACH'
    base_request = request(cid+'-A-INPUT'+str(n).zfill(2), source_alias, 'WD2', sku_alias, item.get('quantity', '1'), unit_alias)
    if sku_alias == 'SKU_SERIAL':
        base_request['selected_serial_ids'] = [uid('SN_A')]
        base_request['exact_source_position_ids'] = [uid('P_SN_A')]
        if item.get('quantity') == '2':
            base_request['exact_source_position_ids'] = [uid('P_SN_A'), uid('P_SN_B')]
            base_request['expected_source_position_revisions'] = ['9', '9']
    base_request[item['mutation']] = item['value']
    if item['mutation'] == 'quantity':
        base_request['exact_base_quantity'] = item['value']
    item['complete_business_request'] = base_request
    item['status'] = 'NOT_RUN'
    item['frozen'] = False
cases.append(case(cid, 'Exact numeric, unit and serial identity validation rejects malformed selections atomically', ['LIT-F-ROUND', 'LIT-F-PACK', 'LIT-F-SERIAL'],
                  ['STK-05', 'CAT-03', 'CAT-04', 'CAT-08'], ['Q-SEC-07', 'Q-SEC-09', 'Q-DB-03'], ['D2', 'D4', 'D5', 'P4', 'C6', 'T5'], [
    variant(cid, 'A', {'independently_reset_mutations': invalid_requests, 'operation_id_rule': 'A distinct stable UUID per listed input; no reuse between changed semantic inputs'},
            ['Start each listed mutation from its named original fixture and a complete otherwise-valid safe move request.',
             'Exercise direct production boundary as well as applicable UI validation. Read the independent stock/cost/identity snapshot after rejection.'],
            {'business_quantity_delta': '0', 'business_value_delta_minor': '0', 'cash_delta_minor': '0', 'serial_count_delta': '0'},
            ['Each malformed request is REJECTED without silently rounded/truncated quantities or substituted serials. All selected units are checked as one batch.',
             'Error information is bounded, localized, stable and scope-safe. The representative original error families are retained; exact code precedence awaits A-ERROR.'], rejection=True,
            ambiguities=['A-ERROR', 'A-SERIAL-SELECTION'])
]))

cid = 'IVT-006'
cases.append(case(cid, 'Ordinary, paid-unsent and unknown-collection holds cannot be moved or expired into double allocation', ['LIT-F-HOLDS'],
                  ['STK-01', 'STK-02', 'STK-04', 'STK-08', 'KIT-15'], ['Q-RES-01', 'Q-RES-12', 'Q-DB-03'], ['D4', 'O6', 'O8', 'T6'], [
    variant(cid, 'A', request(cid+'-A', 'P_HOLD', 'WD', 'SKU_HOLD', '4'),
            ['At the initial clock, read physical 10, reserved 7 and available 3.', 'Attempt four units, including with manager authority and a forged negative-stock override.'],
            {'source_base': '10', 'source_value_minor': '10000', 'source_reserved': '7', 'source_available': '3',
             'destination_base': '2', 'destination_value_minor': '4000', 'cash_delta_minor': '0'},
            ['REJECTED: entire requested 4 is not available; manager permissions cannot manufacture the fourth unit.'], rejection=True),
    variant(cid, 'B', request(cid+'-B', 'P_HOLD', 'WD', 'SKU_HOLD', '3'),
            ['Reset. Move exactly the three unreserved units.', 'Attempt a further one-unit move from the current source with a new operation ID. Restart and inspect all three held allocations.'],
            {'after_valid_move': {'source_base': '7', 'source_value_minor': '7000', 'reserved': '7', 'available': '0',
                                  'destination_base': '5', 'destination_value_minor': '7000', 'moved_value_minor': '3000'},
             'further_move_quantity_delta': '0', 'further_move_value_delta_minor': '0'},
            ['The valid unheld move leaves all held units and their original collection evidence at WS; the additional one-unit attempt is rejected without changes.']),
    variant(cid, 'C', {'clock_utc': '2026-10-27T14:00:00Z', 'request': request(cid+'-C', 'P_HOLD', 'WD', 'SKU_HOLD', '6', revision='CURRENT_AFTER_EXPIRY')},
            ['Reset. Advance the controlled master clock beyond ordinary and nominal paid/unknown TTLs, run the real production reservation-resolution path, and restart.',
             'Only the configured ordinary unpaid hold expires. Attempt a move of six units.'],
            {'source_base': '10', 'source_value_minor': '10000', 'reserved_after_only_ordinary_expiry': '5', 'available': '5',
             'paid_hold': '3', 'unknown_hold': '2', 'requested_move_delta': '0', 'cash_delta_minor': '0'},
            ['Paid H_PAID and unknown H_UNKNOWN retain their original IDs/evidence and cannot silently expire; six units remain unavailable. The rejection adds no further side effects.'], rejection=True)
]))

cid = 'IVT-007'
cases.append(case(cid, 'Released-stock movement cannot launder expired, recalled, quarantined or supplier-owned custody', ['LIT-F-QUALITY'],
                  ['STK-04', 'CAT-05', 'PUR-06', 'PUR-11'], ['Q-SEC-06', 'Q-DB-03', 'Q-RES-01'], ['D4', 'O8', 'P4', 'P6', 'C6'], [
    variant(cid, 'A', {'positions_tested_separately': [uid('P_EXPIRED'), uid('P_RECALLED'), uid('P_OWNED_QUAR'), uid('P_SUPPLIER')],
                      'request_precondition': 'COMPANY_OWNED and RELEASED', 'quantity': '1', 'destination_id': uid('WD2')},
            ['For each exact selected unsafe position, issue an otherwise complete ordinary released-stock move with a distinct operation ID.',
             'Check unavailable status in inventory and cashier projections and independent custody/cost views.'],
            {'source_physical': '12', 'source_owned': '10', 'source_owned_value_minor': '10000', 'source_available': '4',
             'supplier_owned_held': '2', 'supplier_owned_purchased_value_minor': '0', 'destination_base': '0', 'destination_value_minor': '0'},
            ['REJECTED at this safe released-stock boundary; no implicit quality/ownership conversion. These denials do not satisfy the valid quarantine/supplier custody obligations in R-IVT-01.'], rejection=True),
    variant(cid, 'B', {'request': request(cid+'-B', 'P_FRESH', 'WD2', 'SKU_DAIRY', '2'), 'concurrent_quality_update': 'Activate recall for LOT_FRESH after screen read but before authoritative validation'},
            ['Read fresh available stock in the UI. Activate a permitted authenticated local recall/quality state before the move can commit; release the request barrier.', 'Restart and read quantity/cost and recall state.'],
            {'source_physical': '12', 'source_owned': '10', 'source_owned_value_minor': '10000', 'source_available_after_recall': '0', 'destination_base': '0', 'destination_value_minor': '0', 'move_delta': '0'},
            ['Stale revision or LOT_NOT_SELLABLE rejects the move. A stale screen cannot escape the now-current recall. The recall update itself is retained and is not undone by the rejected move.'], rejection=True, ambiguities=['A-ERROR']),
    variant(cid, 'C', request(cid+'-C', 'P_FRESH', 'WD2', 'SKU_DAIRY', '2'),
            ['Reset. Move exactly two released fresh units; independently inspect the five source custody categories and the destination lot.'],
            {'source_physical': '10', 'source_owned': '8', 'source_owned_value_minor': '8000', 'source_available': '2',
             'destination_base': '2', 'destination_value_minor': '2000', 'supplier_owned_held': '2', 'moved_value_minor': '2000',
             'aggregate_physical': '12', 'aggregate_owned_value_minor': '10000'},
            ['Destination preserves LOT_FRESH expiry 2026-10-28 and original receipt provenance; unavailable source custody is unchanged.',
             'Moving valid stock is not a release of the other expired/recalled/quarantined/supplier-owned units.'])
]))

cid = 'IVT-008'
cases.append(case(cid, 'Current position revisions, admitted branch scope and related warehouse identities are enforced', ['LIT-F-AVG'],
                  ['OWN-01', 'TAX-07', 'CFG-03', 'STK-06'], ['Q-SEC-01', 'Q-SEC-09', 'Q-DB-03', 'Q-RES-01'], ['D2', 'D4', 'D5', 'O2', 'C1', 'T5'], [
    variant(cid, 'A', {'wrong_contexts': ['unauthenticated', 'admitted device without employee session', 'central admin session only', 'CASHIER', 'KDS', 'other branch local account', 'unadmitted device', 'retired device', 'stale master authority'],
                      'cross_scope_destinations': [uid('W_C1_B'), uid('W_OTHER_COMPANY'), uid('W_OTHER_ORG')], 'valid_baseline_request': request(cid+'-A')},
            ['Reset independently for each wrong context and cross-scope related destination. Submit through the exposed local boundary, including guessed direct IDs and altered requested branch.',
             'Read authorized local source/destination stock; verify unauthorized error/projection exposes no foreign data.'],
            {'source_base': '20', 'source_value_minor': '50000', 'destination_base': '8', 'destination_value_minor': '32000', 'cash_minor': '100000'},
            ['REJECTED; organization membership, directory links, device pairing or a central principal do not grant branch employee move authority.',
             'The ordinary same-branch operation cannot claim an inter-branch completed move; R-IVT-03 retains the valid original inter-branch workflow.'], rejection=True),
    variant(cid, 'B', {'first_move': request(cid+'-B-FIRST', quantity='1'), 'stale_request': request(cid+'-B-STALE', quantity='4', revision='9')},
            ['Capture source revision 9. Commit the first one-unit move, then submit a separate four-unit request still bound to revision 9.', 'Verify conflict and refresh the inventory detail.'],
            {'state_after_first_and_rejected_second': {'source_base': '19', 'source_value_minor': '47500', 'source_new_lot_base': '9',
                                                      'destination_base': '9', 'destination_value_minor': '34500', 'destination_new_lot_base': '1'},
             'second_quantity_delta': '0', 'second_value_delta_minor': '0', 'cash_delta_minor': '0'},
            ['The second command is REJECTED for the current revision precondition; it cannot partially move four units or silently replace the caller revision.',
             'A genuine retry of FIRST retains its original revision payload and recovers the original success despite source state changing.'], rejection=True, ambiguities=['A-REV'])
]))

cid = 'IVT-009'
cases.append(case(cid, 'Movement detail is separately readable from protected carrying values and costs', ['LIT-F-AVG'], ['CFG-06', 'CFG-05', 'CFG-03', 'OWN-07'],
                  ['Q-SEC-06', 'Q-SEC-08'], ['D6', 'C1', 'C2', 'T9'], [
    variant(cid, 'A', {'request': request(cid+'-A'), 'quantity_reader': uid('INV1'), 'cost_reader': uid('COST'),
                      'denied_export_reader': uid('COST'), 'attack_paths': ['direct position/movement/operation ID', 'related receipt ID', 'field selection/nested projections', 'subscription', 'pagination', 'alternate exposed read/export route', 'client cached detail']},
            ['INV1 completes the move. Open its quantity/detail screen and recover the operation directly.',
             'Exercise every actually exposed applicable read/subscription/export boundary in the authorization inventory; request hidden value/unit cost/margin/supplier financial fields.',
             'COST separately reads the authorized cost projection and attempts an export it was not granted. Inspect serialization and locally cached permitted projection.'],
            {'authorized_cost_view': {'moved_value_minor': '10000', 'source_value_minor': '40000', 'destination_value_minor': '42000'},
             'quantity_detail': {'moved_each': '4', 'source_each': '16', 'destination_each': '12'}, 'read_side_effect_delta': '0', 'cash_minor': '100000'},
            ['INV1 can read permitted source/destination IDs, unit/quantity, reason, actor, operation and lot/receipt provenance while protected monetary values and cost/margin fields are absent or specifically denied before serialization.',
             'COST reads exact protected values through its separate grant; cost-read does not grant cost-export or stock mutation.',
             'Raw/nested/related/alternate paths and caches cannot reveal values merely hidden in the menu. Direct cost denial exposes no protected amount in its error.',
             'The separately protected computation uses authoritative source carrying value while quantity/detail reads expose only their grants. Positive cost correction remains explicitly assigned to R-IVT-04.'], ambiguities=['A-READ-CONTRACT', 'A-ERROR'])
]))

cid = 'IVT-010'
cases.append(case(cid, 'Locally activated permission changes and revoked sessions close writes, cost streams and caches', ['LIT-F-AVG'], ['CFG-05', 'CFG-06', 'OWN-02', 'UX-06'],
                  ['Q-SEC-03', 'Q-SEC-04', 'Q-SEC-06', 'Q-NAV-07'], ['D5', 'C1', 'C2', 'O2', 'C8', 'T9'], [
    variant(cid, 'A', {'initial_local_policy': '7', 'activated_policy': '8', 'pending_move': request(cid+'-A'),
                      'denial': 'Revoke INV1 move permission and COST cost/subscribe grants'},
            ['Under revision 7 open the move screen and COST protected stock detail/stream.',
             'An authenticated local policy fixture activates revision 8 before authoritative commit; retry a write with old session/policy references and continue the previous cost query/stream.',
             'Read permitted quantity state with a still-authorized account and inspect the revoked account UI/cache/app-switcher.'],
            {'source_base': '20', 'source_value_minor': '50000', 'destination_base': '8', 'destination_value_minor': '32000', 'move_delta': '0', 'cash_minor': '100000'},
            ['The pending fresh move is rejected after activation; an old token is identity rather than permanent authority.',
             'Protected subscriptions and cached sensitive views stop/redact after activation. INV1 ordinary detail access can remain if separately allowed; revoking costs does not require hiding otherwise allowed quantities.',
             'A central policy intent never delivered while offline remains visibly pending; actual central publication/delivery remains an original mixed-scope residual.'], rejection=True, profiles=['N2', 'N4', 'N7']),
    variant(cid, 'B', {'request': request(cid+'-B'), 'revocation_after_commit_before_reply': True,
                      'authorized_recovery_account': uid('MANAGER')},
            ['Commit the four-unit move and drop its response. Revoke INV1 session or disable INV1 before reconnect.',
             'Attempt a fresh move and direct result recovery using the revoked identity; then use the explicitly scoped manager recovery grant.', 'Read result and persisted actor with safe detail redaction.'],
            {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000',
             'fresh_unauthorized_move_delta': '0', 'completed_original_move_count': '1', 'cash_minor': '100000'},
            ['Revoked identity cannot perform fresh work or read protected data. A permitted recovery route resolves the earlier operation without executing it again or replacing INV1 with the manager.',
             'Audit records original actor and separately the recovery actor; a failed revoked-session request does not reverse the prior committed move.'], ambiguities=['A-READ-CONTRACT'], profiles=['N2', 'N4', 'N5', 'N7'])
]))

cid = 'IVT-011'
cases.append(case(cid, 'Durable duplicate identity is stable across concurrency/restart and cannot be reused with altered semantics or actor', ['LIT-F-AVG'],
                  ['STK-06', 'REL-04', 'UX-06', 'OWN-02'], ['Q-RES-02', 'Q-DB-03', 'Q-SEC-04'], ['D2', 'D5', 'T5', 'T6'], [
    variant(cid, 'A', {'request': request(cid+'-A'), 'deliveries': 'Two concurrent initial copies, one post-response retry and one post-restart retry; same semantic payload/actor and operation ID'},
            ['Use deterministic barriers to submit two identical requests through real RPC before either response is delivered.',
             'After completion retry with a different transient RPC request ID, then kill/restart and recover/retry the same durable branch operation ID.'],
            {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000', 'moved_value_minor': '10000', 'logical_move_count': '1', 'cash_minor': '100000'},
            ['Every matching completed retry returns the same original operation, affected business IDs/revisions, actor and quantity; transient IN_PROGRESS/unknown must resolve to that one result.',
             'Transport request IDs, connection incarnations and approved authority routing hints do not create new semantic operations; stable result recovery precedes current-source revision rejection.']),
    variant(cid, 'B', {'original_request': request(cid+'-B'), 'reuse_same_operation_after_commit_with_one_change_each':
                      ['quantity 5', 'destination WD2', 'source P_AVG_OLD', 'unit CARTON', 'reason Changed reason', 'expected source revision changed', 'originating account INV2']},
            ['Commit the original four-unit request. Independently submit each altered payload using its original operation ID, including after restart.'],
            {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000', 'second_move_delta': '0', 'second_value_delta_minor': '0', 'cash_minor': '100000'},
            ['REJECTED OPERATION_PAYLOAD_MISMATCH or access denial for actor adoption; no second stock effect and no changed original stored semantic payload/result.',
             'Different intentionally authorized operation IDs are separate business requests, never automatically transport-deduplicated merely because quantities look alike.'], rejection=True, ambiguities=['A-ERROR'])
]))

cid = 'IVT-012'
cases.append(case(cid, 'Two warehouse moves or a warehouse move and sale compete for the last physical unit', ['LIT-F-LAST'], ['STK-01', 'STK-02', 'PRC-04'],
                  ['Q-RES-01', 'Q-DB-03'], ['D4', 'D5', 'O8', 'T6'], [
    variant(cid, 'A', {'requests': [request(cid+'-A1', 'P_LAST', 'WD', 'SKU_LAST', '1'), request(cid+'-A2', 'P_LAST', 'WD2', 'SKU_LAST', '1', initiating_account_id=uid('INV2'))],
                      'schedule': 'Release both authoritative validations together with a bounded barrier; distinct accounts/devices/operation IDs'},
            ['Read one unreserved available source unit. Submit both requests concurrently, record the schedule and both results.', 'Restart and inspect all positions, operations and cost.'],
            {'allowed_outcome_1': {'source_base': '0', 'source_value_minor': '0', 'WD_base': '1', 'WD_value_minor': '2500', 'WD2_base': '0', 'WD2_value_minor': '0'},
             'allowed_outcome_2': {'source_base': '0', 'source_value_minor': '0', 'WD_base': '0', 'WD_value_minor': '0', 'WD2_base': '1', 'WD2_value_minor': '2500'},
             'successful_logical_move_count': '1', 'cash_minor': '100000'},
            ['Exactly one move commits; the loser receives current permitted shortage or revision conflict information with no partial destination/value effect. No negative stock or total two-unit claim is allowed.'], ambiguities=['A-ERROR']),
    variant(cid, 'B', {'move': request(cid+'-B', 'P_LAST', 'WD', 'SKU_LAST', '1'),
                      'sale_begin': {'operation_id': uid(cid+'-B:SALE-BEGIN'), 'cashier_id': uid('CASHIER'), 'selected_position_id': uid('P_LAST'), 'quantity': '1', 'price_minor': '4000'},
                      'schedule': 'Move competes with authoritative reservation before cashier collection'},
            ['Release move and sale collection-begin/reservation concurrently.',
             'If the sale obtains the unit, record one synthetic actual cash collection 4000 and finalize once. If the move obtains it, the sale cannot ask for collection.', 'Restart and reconcile physical stock, reservation, sale cost and drawer.'],
            {'move_wins': {'source_base': '0', 'source_value_minor': '0', 'WD_base': '1', 'WD_value_minor': '2500', 'sale_minor': '0', 'sale_cost_minor': '0', 'cash_minor': '100000'},
             'sale_wins': {'source_base': '0', 'source_value_minor': '0', 'WD_base': '0', 'WD_value_minor': '0', 'sale_minor': '4000', 'sale_cost_minor': '2500', 'cash_minor': '104000'}},
            ['The two outcomes are the complete allowed serial alternatives; at most one fulfillment consumes the last unit. A move cannot consume another order reservation.',
             'A rejected sale has no collection request or actual cash effect; a sale that wins issues once, even when finalize/response is retried.'], ambiguities=['A-ERROR'])
]))

cid = 'IVT-013'
cases.append(case(cid, 'Independent sources converge into one destination without overwriting a quantity/value addition', ['LIT-F-MERGE'], ['STK-02', 'STK-06'],
                  ['Q-RES-01', 'Q-DB-03'], ['D4', 'D5', 'T6'], [
    variant(cid, 'A', {'first_source': request(cid+'-A1', 'P_MERGE_S1', 'WD', 'SKU_MERGE', '1'),
                      'second_source': request(cid+'-A2', 'P_MERGE_S2', 'WD', 'SKU_MERGE', '1', source_warehouse='WM2', initiating_account_id=uid('INV2')),
                      'destination_fixture_revision': '5', 'related_destination_revision_binding': 'A-REV, not a guessed wire field'},
            ['Release both distinct-source requests concurrently against the existing destination.',
             'If the contract requires a destination revision and one request conflicts, assert its zero effects; explicitly refresh and submit that intended remaining move under a new operation ID.',
             'Read every source and destination through a fresh connection and after restart.'],
            {'only_source_1_committed_intermediate': {'source_1_base': '1', 'source_1_value_minor': '1000', 'source_2_base': '2', 'source_2_value_minor': '6000', 'destination_base': '2', 'destination_value_minor': '6000'},
             'only_source_2_committed_intermediate': {'source_1_base': '2', 'source_1_value_minor': '2000', 'source_2_base': '1', 'source_2_value_minor': '3000', 'destination_base': '2', 'destination_value_minor': '8000'},
             'after_both_valid_moves': {'source_1_base': '1', 'source_1_value_minor': '1000', 'source_2_base': '1', 'source_2_value_minor': '3000', 'destination_base': '3', 'destination_value_minor': '9000', 'destination_average_EGP_per_each': '30'},
             'aggregate_base': '5', 'aggregate_value_minor': '13000', 'cash_minor': '100000'},
            ['Every committed subset must match its exact numerical state. Source 1 moves 1000, source 2 moves 3000; no last-write-wins lost quantity or cost.',
             'Existing destination identity remains a valid single business valuation owner; each lot preserves its own provenance. A rejected conflict is never automatically retried under a changed payload.'],
            ambiguities=['A-REV'], binding='BUSINESS_TOTALS_BOUND; DESTINATION_REVISION_VARIANT_UNBOUND')
]))

cid = 'IVT-014'
cases.append(case(cid, 'Back/cancel, lost response, account switch and reentry preserve pending identity instead of reversing or repeating a move', ['LIT-F-AVG'],
                  ['UX-06', 'OWN-02', 'REL-03', 'REL-04'], ['Q-NAV-03', 'Q-NAV-04', 'Q-NAV-05', 'Q-NAV-07', 'Q-SEC-04', 'Q-RES-02'], ['D5', 'O2', 'C8', 'T11'], [
    variant(cid, 'A', {'draft': request(cid+'-A'), 'network_submission_count': '0'},
            ['Enter a complete move draft without submitting. Use explicit Cancel and each applicable toolbar/system Back, Desktop Escape or iOS gesture path.', 'Reenter inventory and read persisted stock/cost.'],
            {'source_base': '20', 'source_value_minor': '50000', 'destination_base': '8', 'destination_value_minor': '32000', 'completed_move_count': '0', 'cash_minor': '100000'},
            ['No stock/money effect occurs for a draft cancelled before submission. An allowed private draft checkpoint is not a transfer or claimed completion.'], rejection=True),
    variant(cid, 'B', {'pending_request': request(cid+'-B'), 'fault': 'Server commits but client response is lost', 'next_account': uid('INV2')},
            ['Submit once, let the server commit, and drop the response. Tap Back/Cancel, rotate/resize, background, log out and switch account before lookup.',
             'Sign back in as the original account or explicit scoped recovery manager and recover the same pending operation.', 'Inspect both user UI states, durable pending identity and source/destination after restart.'],
            {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000', 'logical_move_count': '1', 'automatic_compensating_move_count': '0', 'cash_minor': '100000'},
            ['Client cancellation/navigation is not proof the server transaction was cancelled; show recovery-required/unknown until authoritative outcome is known.',
             'No automatically generated reverse move or new move ID is submitted, no operation is retagged to INV2, and INV2 cannot see INV1 private pending data.',
             'The cancelled iOS gesture or repeated Back cannot reveal a protected previous screen or replay the submit. A later deliberate reversal is a separately permissioned original-scope question A-CANCEL.'],
            ambiguities=['A-CANCEL'], profiles=['N2', 'N3', 'N4', 'N5'])
]))

cid = 'IVT-015'
cases.append(case(cid, 'Failure before local commit produces no partial stock/value transfer or false success', ['LIT-F-AVG'], ['REL-10', 'STK-06'],
                  ['Q-DB-03', 'Q-DB-06', 'Q-RES-02'], ['D5', 'T7', 'T10'], [
    variant(cid, 'A', {'request': request(cid+'-A'), 'failure_boundaries': ['received before authoritative execution', 'after validation before mutation', 'each meaningful persistence mutation before commit', 'commit failure known not durable'],
                      'faults': ['process kill', 'storage API/I/O failure', 'low-space/disk-full rejection']},
            ['For each supported boundary, reset and hold the real production command with deterministic instrumentation, then inject one stated fault.',
             'Restart with the same supported production database/driver and query the original operation before retry.',
             'If no durable command is recorded, resubmit the same original operation ID and semantic payload after restoring storage; if the fault has an unknown commit boundary use IVT-016 instead.'],
            {'before_safe_retry': {'source_base': '20', 'source_value_minor': '50000', 'destination_base': '8', 'destination_value_minor': '32000', 'completed_move_count': '0'},
             'after_one_safe_same_id_retry': {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000', 'completed_move_count': '1'}, 'cash_minor': '100000'},
            ['Before safe retry, no false COMMITTED result or partial source/destination business effect exists; no external stock job can escape an uncommitted transaction.',
             'NOT_RECORDED is not permanently cached while an earlier handler may still commit. A retry concurrent with original resolution shares the same durable identity.',
             'Test actual production persistence rather than a reducer rollback. Unavailable fault hooks mean an execution prerequisite is missing, not a passing simulated boundary.'],
            prerequisites=['Deterministic safe test instrumentation for actual production commit boundaries; exact fault hooks recorded by executor without changing assertions.'], profiles=['N2', 'N4', 'N5'])
]))

cid = 'IVT-016'
cases.append(case(cid, 'Commit followed by lost response and process restart recovers exactly one original move and durable follow-up work', ['LIT-F-AVG'], ['REL-04', 'REL-10', 'STK-06'],
                  ['Q-DB-03', 'Q-DB-04', 'Q-RES-02', 'Q-RES-09'], ['D5', 'D8', 'T7', 'T10'], [
    variant(cid, 'A', {'request': request(cid+'-A'), 'faults_run_separately': ['kill master after durable commit before response', 'kill client after submit before reply', 'drop completed response then reconnect', 'restart while committed downstream work awaits dispatch']},
            ['Confirm the exact commit boundary with production test instrumentation; inject the chosen fault without inferring completion from UI.',
             'Restart the master/client, authenticate the original permitted actor, and query/retry the stable operation before fresh work.',
             'Read stock/cost/result/audit and durable journal/outgoing work independently; then start a two-unit destination sale as the next valid workflow.'],
            {'recovered_move': {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000', 'logical_move_count': '1'},
             'after_subsequent_sale_2_at_50': {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '10', 'destination_value_minor': '35000', 'sale_cost_minor': '7000', 'sale_minor': '10000', 'cash_minor': '110000'}},
            ['Original operation, actor INV1, quantity 4, reason, provenance and move value 10000 survive. Outgoing work retains original identity even when delivery is still pending.',
             'After restart no source-only deduction, destination-only addition, lost result or duplicate movement is accepted. Deferred delivery status is distinct from local completion.',
             'The next sale uses current destination average 35 and does not issue from the old source or repeat the transfer.'], profiles=['N2', 'N4', 'N5'])
]))

cid = 'IVT-017'
cases.append(case(cid, 'Business chain: warehouse move → destination sale → receiving/invoice → inspected partial return → restart', ['LIT-F-AVG'],
                  ['STK-06', 'PUR-01', 'PUR-02', 'PUR-13', 'PUR-16', 'RET-01', 'RET-09', 'TAX-09', 'PRC-06', 'REL-04'],
                  ['Q-DB-03', 'Q-DB-04', 'Q-RES-02', 'Q-UX-08', 'Q-UX-09'], ['D4', 'D5', 'O8', 'P4', 'P5', 'P7', 'T2', 'T6'], [
    variant(cid, 'A', {'move': request(cid+'-A'), 'sale': {'operation_id': uid(cid+'-A:SALE'), 'sale_id': uid(cid+'-A:SALE-DOC'),
                                                       'cashier_id': uid('CASHIER'), 'warehouse_id': uid('WD'), 'lot_id': uid('LOT_NEW'), 'quantity': '2', 'unit_price_minor': '5000',
                                                       'cash_received_minor': '10000', 'change_minor': '0', 'tax_rate': '0'},
                      'later_receipt': {'operation_id': uid(cid+'-A:RECEIVE'), 'receipt_id': uid(cid+'-A:RECEIPT-DOC'), 'warehouse_id': uid('WD'),
                                        'lot_id': uid('LOT_LATER'), 'quantity': '10', 'unit_cost_minor': '3000', 'received_value_minor': '30000', 'inspection': 'ACCEPTED_RELEASED'},
                      'invoice': {'operation_id': uid(cid+'-A:INVOICE'), 'supplier_id': uid('SUPPLIER1'), 'reference': '000INV-LIT-001', 'amount_minor': '30000', 'quantity': '10', 'payment': 'NONE'},
                      'return': {'operation_id': uid(cid+'-A:RETURN'), 'original_sale_id': uid(cid+'-A:SALE-DOC'), 'lot_id': uid('LOT_NEW'), 'quantity': '1',
                                 'inspection': 'ACCEPTED_SELLABLE', 'refund_operation_id': uid(cid+'-A:REFUND'), 'cash_refund_minor': '5000'}},
            ['Use the installed inventory UI to complete the four-unit move.',
             'Through installed cashier workflow reserve exactly two moved-lot destination units before collection. Record one actual synthetic cash receipt 10000 and finalize; drop/retry the final response.',
             'Through receiving UI accept ten new destination units at cost 30, then post the separately linked supplier invoice without payment. Retry each original operation after a lost reply.',
             'Change current sale price to 60 through an already authorized activated fixture (not a fake company publication). Accept and inspect one same-branch original sold unit as sellable and record one actual cash refund 5000.',
             'Restart the process, read all original receipt/sale/return/invoice and movement identities, and compare quantity/cost/collections/supplier debt reports.'],
            {'after_move': AVG['after_move_4'],
             'after_sale': {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '10', 'destination_value_minor': '35000',
                            'sale_quantity': '2', 'sale_payable_minor': '10000', 'sale_cost_minor': '7000', 'cash_minor': '110000', 'returnable_base': '2', 'returnable_amount_minor': '10000'},
             'after_receipt_and_invoice': {'destination_base': '20', 'destination_value_minor': '65000', 'destination_average_EGP_per_each': '32.5',
                                          'cash_minor': '110000', 'supplier_due_minor': '30000', 'original_sale_cost_minor': '7000', 'receipt_increase_base': '10'},
             'after_return_refund_and_restart': {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '21', 'destination_value_minor': '68500',
                                                'return_restored_value_minor': '3500', 'refund_minor': '5000', 'cash_minor': '105000', 'remaining_returnable_base': '1', 'remaining_returnable_amount_minor': '5000',
                                                'supplier_due_minor': '30000', 'original_sale_cost_minor': '7000', 'net_issued_value_minor': '3500'},
             'final_value_conservation': {'inventory_total_minor': '108500', 'net_issued_value_minor': '3500', 'initial_inventory_plus_receipt_minor': '112000'},
             'final_cash_conservation': {'opening_minor': '100000', 'actual_received_minor': '10000', 'actual_refund_minor': '5000', 'actual_cash_minor': '105000'}},
            ['Destination receiving changes quantity/value once; supplier invoice changes due amount only and causes no second receipt, cash payment or selling-price publication.',
             'Sale cost stays the original 70. The inspected return restores original one-unit issued value 35, not current average 32.5 or current selling price 60; refund remains original 50.',
             'Exactly one sale, one later receipt, one supplier invoice, one accepted return and one actual refund exist for their original operations. Sale/collection/refund/stock cost reports reconcile separately.',
             'No central lookup is required for same-branch receipt or entitlement. This chain covers its named subset; full tax/promotion/supplier settlement and store rehearsals remain original residuals.'],
            profiles=['N1', 'N2', 'N4', 'N5'])
]))

cid = 'IVT-018'
cases.append(case(cid, 'Lot picking and later expiry/recall remain independent of the destination moving-average pool', ['LIT-F-QUALITY'], ['STK-04', 'CAT-05'],
                  ['Q-RES-12', 'Q-UX-09', 'Q-DB-03'], ['D4', 'O8', 'C6', 'P4', 'T6'], [
    variant(cid, 'A', {'move': request(cid+'-A', 'P_FRESH', 'WD2', 'SKU_DAIRY', '2'),
                      'subsequent_receipt': {'operation_id': uid(cid+'-A:RECEIVE'), 'lot_id': uid('LOT_DAIRY_LATER'), 'quantity': '2', 'value_minor': '6000', 'expiry_date': '2027-06-30', 'quality': 'RELEASED'},
                      'sale_quantity': '1', 'sale_unit_price_minor': '5000', 'physical_picking_policy': 'Explicit fixture policy FEFO for released lots'},
            ['Move two fresh units to empty WD2. Receive two later-expiring units at cost 30 into WD2.',
             'Under declared FEFO, reserve and sell one current earliest-expiry unit from LOT_FRESH; collect 5000 once.', 'Inspect the selected lot and authorized issued cost.'],
            {'after_receipt': {'destination_base': '4', 'destination_value_minor': '8000', 'average_EGP_per_each': '20'},
             'after_sale': {'LOT_FRESH_base': '1', 'LOT_DAIRY_LATER_base': '2', 'destination_base': '3', 'destination_value_minor': '6000', 'sale_cost_minor': '2000', 'cash_minor': '105000'},
             'source_owned_base': '8', 'source_owned_value_minor': '8000'},
            ['FEFO selects the physical fresh lot but the sale uses current destination average 20, rather than fresh receipt cost 10 or later receipt cost 30.',
             'The chosen lot/expiry and original receiving provenance remain readable independently from protected cost.']),
    variant(cid, 'B', {'move': request(cid+'-B', 'P_FRESH', 'WD2', 'SKU_DAIRY', '2'),
                      'independent_post_move_failures': ['activate recall for moved LOT_FRESH', 'advance master clock clearly past expiry to 2026-11-02T12:00:00Z'], 'sale_quantity': '1'},
            ['Reset for each post-move safety failure. Complete the move while safe, then make the current destination lot recalled or clearly expired.',
             'Attempt destination sale/collection-begin from its stale previously fresh screen; restart and retry lookup.'],
            {'destination_owned_base': '2', 'destination_owned_value_minor': '2000', 'destination_available_base': '0', 'sale_quantity_delta': '0', 'sale_cost_delta_minor': '0',
             'source_owned_base': '8', 'source_owned_value_minor': '8000', 'cash_minor': '100000'},
            ['REJECTED before collection: location changes cannot defeat recall/expiry. Inventory remains owned non-sellable until a separate permitted disposition, not silently deleted or sold.',
             'The post-move safety-state update is retained; the rejected sale adds no new side effects.'], rejection=True, ambiguities=['A-EXPIRY', 'A-ERROR'])
]))

cid = 'IVT-019'
restaurant_move = request(cid+'-A', 'P_BREAD_SOURCE', 'W_R_KITCHEN', 'SKU_BREAD', '4', 'EACH', source_warehouse='W_R_SOURCE', initiating_account_id=uid('RINV'), requested_branch_id=uid('B_C2_A'))
cases.append(case(cid, 'Transferred ingredients participate in paid-unsent reservation, one kitchen issue and original before-start reversal', ['LIT-F-INGREDIENT'],
                  ['KIT-01', 'KIT-02', 'KIT-03', 'KIT-12', 'KIT-15', 'STK-03', 'STK-08'], ['Q-DB-03', 'Q-RES-02', 'Q-RES-01', 'Q-UX-07'], ['D4', 'D5', 'O6', 'O8', 'T6'], [
    variant(cid, 'A', {'move': restaurant_move, 'prepaid_order': {'order_id': uid('BURGER_ORDER'), 'portion_ids': [uid('BURGER_PORTION1'), uid('BURGER_PORTION2')], 'quantity': '2',
                                                               'collection_operation_id': uid('BURGER_COLLECT'), 'cash_received_minor': '12000'},
                      'blocked_move_while_paid_unsent': {'operation_id': uid('BURGER_BLOCKED_MOVE'), 'source_position_id_binding': 'new_destination_position from completed bread move and authorized current read',
                                                       'source_warehouse_id': uid('W_R_KITCHEN'), 'destination_warehouse_id': uid('W_R_SOURCE'), 'sku_id': uid('SKU_BREAD'),
                                                       'quantity': '3', 'exact_base_quantity': '3', 'unit_id': uid('EACH'), 'expected_source_revision_binding': 'authorized current read after reservation',
                                                       'initiating_account_id': uid('RINV'), 'requested_branch_id': uid('B_C2_A'), 'reason': 'Move kitchen bread back to source'},
                      'kitchen_send_operation_id': uid('BURGER_SEND'), 'before_start_cancel_operation_id': uid('BURGER_CANCEL1'), 'refund_minor': '6000'},
            ['Move four bread units from source to kitchen warehouse. Create two version-3 burger portions; collection begins by reserving bread 2 and meat 300 g, then one cash collection 12000 is recorded.',
             'While paid-unsent attempt to move three kitchen bread units away: only two are unreserved, so reject the entire request.',
             'Send both portions through actual kitchen workflow. Drop the send response, restart, recover/retry its original ID, and finalize already-paid order without a second ingredient issue.',
             'Confirm every required task for portion 1 is unstarted before its cancellation. Reverse only that original portion allocation and record its cash refund once.'],
            {'after_move': {'bread_source_base': '6', 'bread_source_value_minor': '6000', 'bread_kitchen_base': '4', 'bread_kitchen_value_minor': '4000'},
             'paid_unsent': {'bread_kitchen_physical': '4', 'bread_reserved': '2', 'bread_available': '2', 'meat_physical_g': '1500', 'meat_reserved_g': '300', 'meat_available_g': '1200', 'cash_minor': '112000'},
             'after_send_retry_restart_finalize': {'bread_kitchen_base': '2', 'bread_kitchen_value_minor': '2000', 'meat_g': '1200', 'meat_value_minor': '12000', 'issued_total_value_minor': '5000', 'portion_task_count': '2', 'cash_minor': '112000'},
             'after_one_confirmed_before_start_cancel_and_refund': {'bread_kitchen_base': '3', 'bread_kitchen_value_minor': '3000', 'meat_g': '1350', 'meat_value_minor': '13500',
                                                                   'surviving_portion_issued_value_minor': '2500', 'cash_minor': '106000', 'refund_minor': '6000', 'surviving_paid_portions': '1'}},
            ['The rejected paid-unsent move changes none of the paid reservation, physical stock, carrying value or collection evidence.',
             'Kitchen send consumes its own reservation exactly once. Paid finalization and send retry do not issue a second bread/meat allocation.',
             'Before-start cancellation references original bread 1/value1000 and meat150g/value1500; the other portion and its cost stay intact.',
             'This focused chain does not establish after-start waste, multi-station unknown cancellation, remakes, full restaurant rehearsal or finished/virtual-kit production; those original rows remain residual.'], profiles=['N2', 'N4', 'N5'])
]))

cid = 'IVT-020'
cases.append(case(cid, 'Provisioned one-device and real admitted-client LAN operation work without WAN/standby; partition cannot finalize locally', ['LIT-F-AVG'],
                  ['REL-01', 'REL-03', 'UX-04'], ['Q-SEC-01', 'Q-SEC-02', 'Q-RES-04'], ['D5', 'O2', 'C8', 'T2', 'T4', 'T9'], [
    variant(cid, 'A', {'request': request(cid+'-A'), 'topologies': ['one device using the protected production same-device adapter', 'two admitted devices using actual encrypted offline discovery/session/P2pKit RPC'],
                      'central_and_WAN': 'DISCONNECTED before cold start', 'standby': 'NOT CONFIGURED'},
            ['Reset for each topology. Cold start the already provisioned master with WAN absent; authenticate the local employee.',
             'Read current exact position, complete the move and re-open quantity and protected cost with separate grants.', 'Verify no remote/signaling/standby ACK or recurring enrollment lease is needed to claim local completion.'],
            {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000', 'logical_move_count': '1', 'cash_minor': '100000'},
            ['Real transport/authentication and production persistence satisfy both topologies; in-memory/demonstration storage or unsupported RPC loopback cannot replace the boundary.',
             'Device admission and human-session checks remain required offline. Actual central enrollment remains an explicit unverified original prerequisite outside this qualification fixture.'], profiles=['N1', 'N2']),
    variant(cid, 'B', {'request': request(cid+'-B'), 'partition': 'Disconnect CLIENT1 from master before submit; CLIENT2 stays connected'},
            ['CLIENT1 creates a permitted private pending draft/operation while master is unreachable. It must not finalize stock against cache or central.',
             'Use still-connected CLIENT2/INV2 to commit a separate one-unit move, then reconnect CLIENT1, reauthenticate and query pending outcome before submitting its original stale payload.'],
            {'before_reconnect': {'source_base': '19', 'source_value_minor': '47500', 'destination_base': '9', 'destination_value_minor': '34500'},
             'CLIENT1_stale_move_delta': '0', 'cash_minor': '100000', 'logical_completed_moves': '1'},
            ['No independent client stock writer is enabled and CLIENT1 reports waiting/unknown rather than complete. Its original revision-9 request is rejected after the intervening move.',
             'The client retains protected original identity, revalidates session and cannot silently change the payload/revision under the pending operation ID.'], ambiguities=['A-ERROR'], profiles=['N2', 'N3', 'N4'])
]))

cid = 'IVT-021'
cases.append(case(cid, 'Installed master lifecycle truthfulness and reopen recovery on each agreed platform', ['LIT-F-AVG'], ['REL-07', 'REL-04', 'UX-04', 'UX-06'],
                  ['Q-DB-04', 'Q-NAV-06', 'Q-NAV-07', 'Q-NAV-10', 'Q-RES-02'], ['D5', 'C8', 'T4', 'T7', 'T11', 'T14'], [
    variant(cid, 'A', {'request': request(cid+'-A'), 'platforms': ['Windows', 'macOS', 'Android', 'physical iPhone', 'physical iPad'],
                      'faults': ['human cashier logout/UI close while desktop master remains available', 'mobile manual lock/background suspension', 'mobile force-stop/OS termination', 'actual device shutdown/power interruption in a separately identified run']},
            ['Use named installed master devices and a separate real admitted client. Record platform hosting notice/idle policy and actual service availability.',
             'Arrange the four-unit move as not durably committed or durably committed with lost response, then trigger the named lifecycle event. Record the real boundary and client-visible waiting/unknown state.',
             'Reopen the still-active master role, authenticate freshly where required, query the same operation and inspect persisted stock; attempt a subsequent safe destination sale only after recovery.'],
            {'not_committed_branch': {'source_base': '20', 'source_value_minor': '50000', 'destination_base': '8', 'destination_value_minor': '32000', 'move_count': '0'},
             'committed_branch': {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000', 'move_count': '1'},
             'stock_value_total_minor': '82000', 'cash_before_subsequent_sale_minor': '100000'},
            ['Exactly one of the recorded commit alternatives is allowed; no partial source/destination state or fake availability is accepted.',
             'Desktop human logout does not terminate the master backend. Mobile notice/availability follows its real OS operating contract; force-stop/background is not advertised as continuous service.',
             'Reopen recovers only its persisted still-active authority; it does not promote another device automatically. Startup protects private screens and original actor attribution.',
             'Simulator/JVM evidence is insufficient for physical iPhone/iPad, platform driver, actual shutdown and gesture claims. Unexecuted device variants remain NOT_RUN.'],
            prerequisites=['Named physical supported OS devices and packaged runtime; power/shutdown run separate from process-kill run; actual production driver/durability identity.'],
            ambiguities=['A-PLATFORM'], profiles=['N2', 'N3', 'N4', 'N5'], binding='BUSINESS_ORACLE_BOUND; HARDWARE_EXECUTION_UNASSIGNED')
], layers=['L2', 'L3', 'L4', 'L5', 'L6']))

cid = 'IVT-022'
cases.append(case(cid, 'Supported local restore preserves known transfer/holds and discloses an unknown unreplicated tail', ['LIT-F-AVG', 'LIT-F-HOLDS'],
                  ['REL-09', 'REL-04', 'PUR-16', 'UX-06'], ['Q-DB-09', 'Q-DB-10', 'Q-RES-08', 'Q-RES-09', 'Q-RES-10', 'Q-SEC-09'], ['D5', 'D8', 'T7', 'T10'], [
    variant(cid, 'A', {'request': request(cid+'-A'), 'checkpoint': 'Supported coherent prepared local recovery copy AFTER the move, WITH all LIT-F-HOLDS allocation/evidence state and operation/result/audit/outgoing records',
                      'replacement_account': uid('RECOVERY'), 'new_device': uid('NEW_MASTER'), 'old_master_control': 'Operationally isolate/retire before activation', 'clock': '2026-10-27T12:00:00Z'},
            ['Make one move, capture the declared supported coherent checkpoint, and keep central disconnected. Recover onto the independently admitted non-authoritative target using the named prepared local delegation.',
             'Establish controlled authority and fresh local sessions; do not copy active bearer tokens or old private device keys.',
             'Query/retry the original operation with authorized actor recovery, inspect stock/holds/evidence, then perform a new two-unit destination sale and ten-unit receipt at cost 30.'],
            {'after_restore_and_original_retry': {'source_base': '16', 'source_value_minor': '40000', 'destination_base': '12', 'destination_value_minor': '42000', 'move_count': '1',
                                                  'held_sku_physical': '10', 'held_sku_value_minor': '10000', 'ordinary_hold': '2', 'paid_hold': '3', 'unknown_hold': '2'},
             'after_new_sale_and_receipt': {'destination_base': '20', 'destination_value_minor': '65000', 'sale_cost_minor': '7000', 'cash_minor': '110000'},
             'copied_active_bearer_token_acceptance_count': '0', 'automatic_old_master_writes_accepted': '0'},
            ['Stable branch operation identity remains recoverable after approved authority change with original semantic payload/actor; new routing epoch is not itself a payload mismatch.',
             'The prepared copy preserves the complete stock/valuation/hold subset and outgoing work for its declared cut. This does not claim verification of every unrelated original recovery record.',
             'Actual restore, client reconnection and subsequent production sale/receiving are required; a completed backup job or live-file copy is insufficient.'],
            prerequisites=['Documented supported prepared local backup/restore path, coherent cut manifest, admitted replacement identity and usable named recovery credential fixture.'], profiles=['N2', 'N4', 'N5', 'N6']),
    variant(cid, 'B', {'original_operation_id': uid(cid+'-B:operation'), 'checkpoint': 'C0 BEFORE the possibly committed move', 'lost_tail': 'No independently verified evidence of its later outcome'},
            ['Restore only the known pre-move checkpoint with the old authority isolated. Present client-held pending evidence for a move that may have committed beyond the cut.',
             'Query recovery and inspect local stock; attempt automatic retry/new move from the uncertain screen without a controlled reconciliation decision.'],
            {'known_checkpoint_source_base': '20', 'known_checkpoint_source_value_minor': '50000', 'known_checkpoint_destination_base': '8', 'known_checkpoint_destination_value_minor': '32000',
             'automatic_reexecution_delta': '0', 'cash_minor': '100000'},
            ['Disclose the missing/unreplicated range and unresolved original outcome; these checkpoint numbers are not proof of actual physical custody after the lost tail.',
             'No zero-loss claim, fabricated original result, copied stale token or automatic new execution is allowed. Resolve the uncertainty through the explicit controlled recovery/reconciliation obligation.'],
            profiles=['N2', 'N5', 'N6'], binding='KNOWN_CHECKPOINT_AND_NO_AUTOMATIC_EFFECT_BOUND; RESOLUTION_OWNER_UNASSIGNED')
]))

cid = 'IVT-023'
cases.append(case(cid, 'A pre-existing zero-quantity carrying-value residual is preserved as a reconciliation exception', ['LIT-F-INCONSISTENT'], ['PUR-15', 'REL-10'],
                  ['Q-DB-02', 'Q-DB-06'], ['D4', 'D11', 'P7', 'T6'], [
    variant(cid, 'A', request(cid+'-A', 'P_INCONSISTENT', 'WD2', 'SKU_INCONSISTENT', '1'),
            ['Arrange the explicitly anomalous controlled checkpoint, or record a safe setup refusal without pretending it is valid stock.',
             'If the anomaly can be observed in the production recovery path, attempt a one-unit safe move, restart and inspect authorized cost reconciliation and quantity reads.'],
            {'anomalous_source_base': '0', 'anomalous_source_value_minor': '1', 'destination_base': '0', 'destination_value_minor': '0', 'move_delta': '0', 'cash_delta_minor': '0'},
            ['No nonexistent unit can be moved. The one-minor-unit inconsistency is not silently erased, allocated to destination, made negative or declared healthy.',
             'A controlled reconciliation/validation exception remains visible and protected. A supported setup refusal is evidence of that refusal only; it does not pass an unexercised recovery-anomaly variant.',
             'Positive late-cost correction remains R-IVT-04, not satisfied by guarding invalid state.'], rejection=True,
            prerequisites=['Supported controlled anomaly fixture/restore instrumentation or explicit BLOCKED variant; no live generic balance overwrite.'], ambiguities=['A-ERROR'])
]))

cid = 'IVT-024'
cases.append(case(cid, 'Count reconciliation includes a warehouse move and later receiving rather than overwriting current balances', ['LIT-F-AVG'], ['STK-07', 'STK-06', 'PUR-16'],
                  ['Q-RES-01', 'Q-DB-03'], ['D4', 'O11', 'P4', 'T6'], [
    variant(cid, 'A', {'count_id': uid(cid+'-A:COUNT'), 'captured_cut': 'C0 before move', 'counted_source_base_at_C0': '20',
                      'move': request(cid+'-A'), 'later_source_receipt': {'operation_id': uid(cid+'-A:RECEIVE'), 'quantity': '10', 'value_minor': '30000', 'lot_id': uid('LOT_COUNT_RECEIPT'), 'quality': 'RELEASED'}},
            ['Capture a verified count cut and actual source count 20. After the cut commit the four-unit move and a ten-unit accepted receipt into WS.',
             'Submit the original count through the real count workflow while retaining its original cut, then retry after a lost response.', 'Read source/destination/receipt/count adjustments independently after restart.'],
            {'after_movements_before_and_after_count_resolution': {'source_base': '26', 'source_value_minor': '70000', 'destination_base': '12', 'destination_value_minor': '42000'},
             'reconciled_count_if_supported': '20 - 4 + 10 = 26', 'stock_adjustment_base': '0', 'stock_adjustment_value_minor': '0', 'cash_minor': '100000'},
            ['Either verify the captured movement cut/deltas and accept reconciled count 26 with zero adjustment, or require an explicit recount and post no adjustment. The current stock/cost remains exactly the same in either allowed outcome.',
             'Never replace current 26 with stale count 20, recreate the transferred four units, duplicate the receipt or ignore reserved/quality categories.',
             'This case covers a no-variance overlap; nonzero adjustments, broader counts and cost approvals remain original local residuals.'], ambiguities=['A-COUNT-RESOLUTION'])
]))

cid = 'R-IVT-01'
cases.append(case(cid, 'Original residual: valid quarantined and supplier-owned physical custody movement, inspection and disposition', ['LIT-F-QUALITY'],
                  ['STK-04', 'STK-09', 'CAT-05', 'PUR-03', 'PUR-05', 'PUR-06', 'PUR-11', 'PUR-12'], ['Q-DB-03', 'Q-RES-02', 'Q-UX-10'], ['D4', 'P4', 'P6', 'C6'], [
    variant(cid, 'A', {'supplier_owned_held_quantity': '2', 'owned_quarantine_quantity': '2', 'same_branch_nonsellable_locations': [uid('W_QUAR'), uid('W_REJECT')],
                      'supplier_owned_purchased_value_minor': '0', 'inspection_release_requires_original_custody_id': True},
            ['Separate design/binding must exercise an authorized non-sellable custody workflow, followed by actual inspection release/return/waste using original custody evidence and stable identities.',
             'Retain physical arrival/ownership and supplier fulfillment/claim distinction; replay every receipt/release resolution without another increase.'],
            {'minimum_bound_invariants': {'supplier_owned_physical_departure_and_arrival_each': '2', 'supplier_owned_purchased_inventory_value_delta_minor': '0',
                                           'owned_quarantine_quantity_conservation': '2', 'sellable_delta_for_pure_quarantine_move': '0', 'actual_cash_delta_for_pure_custody_move_minor': '0'}},
            ['A move of quarantined stock retains non-sellable quality and original provenance; inspection release occurs only for the actual passed quantity once.',
             'Two supplier-owned rejected units cannot be booked as purchased released value, a paid sale, or both a released PO allowance and duplicate replacement allowance.',
             'Owned value follows the declared ownership/valuation boundary without disappearing. Safe-stock rejection tests are not valid custody-workflow acceptance.'],
            prerequisites=['Separately assigned original-scope custody/inspection workflow and authorized evidence binding; not covered by this safe-stock slice.'], ambiguities=['A-CUSTODY'],
            binding='ORIGINAL_SCOPE_RESIDUAL; NOT_EXECUTION_READY')
], residual=True))

cid = 'R-IVT-02'
cases.append(case(cid, 'Original residual: supplier return carrying value 250, supplier credit 300 and explicit variance 50', ['LIT-F-SUPPLIER-RESIDUAL'],
                  ['PUR-11', 'PUR-12', 'PUR-13', 'PUR-15'], ['Q-DB-03', 'Q-RES-02'], ['D4', 'D11', 'P6', 'P7', 'T6'], [
    variant(cid, 'A', {'fixture': 'LIT-F-SUPPLIER-RESIDUAL', 'return_quantity': '10', 'original_new_receipt_unit_cost_minor': '3000', 'supplier_agreed_credit_minor': '30000'},
            ['Use a separately bound supplier-return workflow with original receipt/lot identity and available unreserved quantity; dispatch the remaining ten units.',
             'Record supplier claim agreement/credit as a separate financial outcome, then recover/retry both original operations across restart.'],
            {'source_after_return_base': '0', 'source_after_return_value_minor': '0', 'dispatch_carrying_value_minor': '25000',
             'supplier_agreed_credit_minor': '30000', 'favorable_purchase_cost_variance_minor': '5000', 'original_sale_cost_minor': '25000', 'actual_cash_delta_without_real_settlement_minor': '0'},
            ['Supplier claim/credit 300 is not the inventory departure 250. Never leave zero quantity/value -50, erase the variance, or rewrite original sale cost 250.',
             'A replacement requires its own linked inspected receipt with explicit free/charged terms; credit alone causes no stock increase.'],
            prerequisites=['Separately assigned supplier-return/claim/credit integration and business UI design/execution; no safe-stock-only completion claim.'],
            binding='ORIGINAL_SCOPE_RESIDUAL; NUMERIC_ORACLE_BOUND; WORKFLOW_UNBOUND')
], residual=True))

cid = 'R-IVT-03'
cases.append(case(cid, 'Original residual: same-company inter-branch dispatch, durable in-transit custody and partial receipt shortage', ['LIT-F-CROSS-BRANCH-RESIDUAL'],
                  ['STK-06', 'REL-04', 'REL-09', 'OWN-01'], ['Q-DB-03', 'Q-RES-02', 'Q-RES-09', 'Q-SEC-09'], ['D4', 'O11', 'D8', 'T6'], [
    variant(cid, 'A', {'fixture': 'LIT-F-CROSS-BRANCH-RESIDUAL', 'dispatch_base': '10', 'receive_base': '8', 'short_base': '2'},
            ['Use separate authoritative branch masters and enabled local accounts. Dispatch ten with authenticated source evidence and allocated carrying value; later accept eight at the destination.',
             'Keep the two-unit shortage and its allocated value under in-transit custody/obligation; recover both independent local results after lost ACK/restart and duplicate destination receipt.'],
            {'after_dispatch': {'source_base': '10', 'source_value_minor': '25000', 'in_transit_base': '10', 'in_transit_value_minor': '25000', 'destination_base': '10', 'destination_value_minor': '40000'},
             'after_partial_receipt': {'source_base': '10', 'source_value_minor': '25000', 'destination_base': '18', 'destination_value_minor': '60000', 'in_transit_shortage_base': '2', 'in_transit_shortage_value_minor': '5000'},
             'aggregate_owned_base_including_transit': '30', 'aggregate_value_minor_including_transit': '90000', 'cash_delta_minor': '0'},
            ['Destination incorporates dispatched value 200 for accepted eight, not original supplier cost 240, selling price or a destination supplier price.',
             'Dispatch and receipt are independent local transactions, no shared cross-branch database transaction or repeated ACK effect. Ordinary same-branch route denial does not pass this workflow.',
             'Cross-company ordinary transfer remains rejected; any intercompany buying/selling flow requires its own definition. This mixed local scenario is not central-only deferred.'],
            prerequisites=['Separate original-scope inter-branch evidence/receipt integration and physical discrepancy workflow; exact public contract and accounts/grants bound by lead.'],
            ambiguities=['A-INTER-BRANCH'], binding='ORIGINAL_SCOPE_RESIDUAL; NUMERIC_ORACLE_BOUND; WORKFLOW_UNBOUND')
], residual=True))

cid = 'R-IVT-04'
cases.append(case(cid, 'Original residual: linked late acquisition-cost correction follows transferred/consumed goods without rewriting history', ['LIT-F-AVG'],
                  ['PUR-15', 'PUR-14', 'PUR-13', 'PRC-06', 'REL-09'], ['Q-DB-03', 'Q-RES-02', 'Q-RES-09'], ['D4', 'P6', 'P7', 'D8', 'T6'], [
    variant(cid, 'A', {'move': request(cid+'-A'), 'sale_of_moved_lot_base': '2', 'later_eligible_acquisition_charge_for_R_NEW_minor': '2000',
                      'affected_R_NEW_units': {'still_source': '6', 'still_destination': '2', 'already_sold_destination': '2'},
                      'illustrative_owner_policy_not_yet_bound': 'Allocate the 20 EGP charge by exact affected original receipt quantities 6:2:2'},
            ['Separately bind the approved deterministic late-cost policy and permissioned linked correction workflow. Perform the move and two-unit destination sale before applying the eligible charge to R_NEW.',
             'Post exact remaining-inventory and consumed-cost variance allocations, preserve all old facts and recover/retry correction after restart.'],
            {'policy_independent': {'quantity_delta': '0', 'total_correction_allocations_minor': '2000', 'original_move_value_minor': '10000', 'original_sale_cost_minor': '7000', 'sale_price_change_from_cost_correction_minor': '0', 'duplicate_payable_minor': '0'},
             'illustrative_quantity_policy_UNBOUND': {'source_inventory_value_adjustment_minor': '1200', 'destination_inventory_value_adjustment_minor': '400', 'consumed_cost_variance_minor': '400',
                                                       'source_after_base': '16', 'source_after_value_minor': '41200', 'destination_after_base': '10', 'destination_after_value_minor': '35400'}},
            ['Required exact conservation and unchanged quantities are bound; the 12/4/4 split is an explicit independently derived policy example awaiting owner choice, never a guessed implementation expectation.',
             'Keep original move value 100 and sale issued value 70 immutable; expose linked correction/variance separately in protected reports/accounting export.',
             'The acquisition charge source/payable is recognized once; cost allocation does not create another invoice, payment, transfer or selling-price release.',
             'Receipt corrections cannot delete used receipt/provenance or rewind transferred, reserved, sold or closed-period effects. Guarding anomalies in IVT-023 does not satisfy positive correction.'],
            prerequisites=['Separately designed bound late-cost policy, correction approval and follow-up report/export integration.'], ambiguities=['A-COST-CORRECTION'],
            binding='ORIGINAL_SCOPE_RESIDUAL; CONSERVATION_BOUND; POLICY_SPLIT_UNBOUND')
], residual=True))

AMBIGUITIES = [
    {'id': 'A-LOCAL-COMPLETION', 'question': 'What public terminal state/evidence declares a same-branch physical warehouse move complete?',
     'source': source('D4'), 'binding': 'Originals explicitly separate inter-branch dispatch/receipt, but not the same-branch screen/terminal shape. Confirmed completion must conserve both sides; unknown/pending may not claim completed effects. No storage/algorithm inference.'},
    {'id': 'A-REV', 'question': 'Which source position, valuation owner and existing/new destination revisions are explicit public request preconditions?',
     'source': source('D5'), 'binding': 'Current source-position revision and immutable duplicate semantic revision are bound. Related revision shape, destination conflict variant and increment count remain unbound before freeze; totals are not weakened.'},
    {'id': 'A-ROUNDING', 'question': 'Will the launch profile use the original declared half-up minor-unit boundary or another explicitly versioned approved policy?',
     'source': source('D2'), 'binding': 'This packet binds half-up synthetic fixtures only. Another owner-selected policy needs separate independently designed numeric variants, not execution-time rewriting.'},
    {'id': 'A-ERROR', 'question': 'Which safe stable public code and precedence resolve concurrent revision, availability, identity and permission failures?',
     'source': source('D5'), 'binding': 'REJECTED/unknown boundaries and exact no-effects are bound. Original codes are representative; final code shape/precedence must be bound before code-specific execution assertions.'},
    {'id': 'A-SERIAL-SELECTION', 'question': 'How does the public contract identify a multi-serial selection and all affected current position revisions?',
     'source': source('D4'), 'binding': 'Whole quantity, exact A/B/C selection, qualified identities, unique custody and value outcomes are bound. Candidate request dictionaries express business input, not an invented endpoint shape.'},
    {'id': 'A-READ-CONTRACT', 'question': 'Which public detail/cost projections and scoped pending-operation recovery grants are exposed?',
     'source': source('D6'), 'binding': 'Permission/field separation and original-actor recovery are bound. Executor inventories exposed routes; missing alternative routes are recorded as absent, never invented or silently used to omit a real path.'},
    {'id': 'A-EXPIRY', 'question': 'What configured branch-local expiry cutoff, grace rule if any and safety-state precedence apply?',
     'source': source('C6'), 'binding': 'Clearly expired/recalled units are unavailable. Exact midnight/inclusive-expiry boundary is unbound; current fixtures deliberately avoid that ambiguity.'},
    {'id': 'A-CANCEL', 'question': 'Is there a separately authorized reversal/cancellation of an already committed warehouse move?',
     'source': source('D5'), 'binding': 'Navigation cancellation is not transaction cancellation. No automatic reverse or new ID after unknown response. A deliberate later reversal needs a separately bound operation; it is not presumed supported or excluded.'},
    {'id': 'A-PLATFORM', 'question': 'Which minimum OS/device/driver/durability and mobile hosting profiles are actually qualified?',
     'source': source('T14'), 'binding': 'All agreed master/client platforms remain required and NOT_RUN. Named physical execution prerequisites cannot be replaced by JVM/simulator claims.'},
    {'id': 'A-COUNT-RESOLUTION', 'question': 'Does the selected supported count workflow verify the captured journal cut/deltas or require recount?',
     'source': source('D4'), 'binding': 'Both original documented outcomes are retained with identical exact zero adjustment and current quantity/value. No stale overwrite is allowed.'},
    {'id': 'A-CUSTODY', 'question': 'Which positive quarantine/supplier-owned relocation, inspection, ownership and claim workflow is separately assigned?',
     'source': source('P4'), 'binding': 'Original-scope residual R-IVT-01 retains nonsellable custody, proper value/ownership and one release; safe-stock denials are not acceptance.'},
    {'id': 'A-INTER-BRANCH', 'question': 'What authenticated dispatch evidence, receiving grant and shortage-resolution contract is assigned for inter-branch transfer?',
     'source': source('D4'), 'binding': 'Original-scope residual R-IVT-03 retains separate local transactions, source cost, transit shortage and destination deduplication. No cross-branch source is inspected.'},
    {'id': 'A-COST-CORRECTION', 'question': 'Which approved deterministic rule splits a late eligible acquisition cost across affected remaining/transferred/consumed units?',
     'source': source('P7'), 'binding': 'R-IVT-04 retains conserved exact allocations, unchanged quantity and immutable original snapshots. Its illustrative 6:2:2 split is separately unbound until owner policy choice.'}
]

packet = {
    'packet': 'local-inventory-transfer-v1', 'version': 'draft-v1', 'status': 'NOT_RUN', 'frozen': False,
    'designer': DESIGNER, 'implementer': '/root', 'executor': None, 'freeze_owner': '/root',
    'intended_behavior_input': 'Lead requirements-only assignment: authorized local employee selects exact current stock position and requests warehouse move within local branch with durable identity, source/destination IDs, exact units/quantity, reason and revision; value/provenance and permissions/cost privacy preserved. Current positive applicability is ordinary safe company-owned released stock including lot/expiry and qualified serial stock.',
    'contract_note': 'Input dictionaries specify exact business intent and IDs. They do not assert existing endpoint names, wire layout, storage tables, write order or algorithms. Public binding/owner ambiguities are settled by lead before freeze; executor cannot weaken business/numeric oracle to fit implementation.',
    'execution_prerequisites': [
        'Lead freezes/version-records requirements, fixtures, assertions and resolved public contracts before application execution. Preserve this unfrozen draft; all design and run states are NOT_RUN.',
        'Executor is independent and assigned separately. Record tested source/artifact/configuration/dependency/schema/protocol identity, environment and driver; implementation/source is never used to generate expectations.',
        'Actual installed CMP inventory/cashier/receiving/kitchen workflows plus actual production master persistence/authentication/command services. Real protected same-device adapter and encrypted admitted-client P2pKit RPC; no in-memory/demo/training stand-ins.',
        'Synthetic qualification provisioning checkpoint; local employee accounts and grants already provisioned. No claim of real central registration/publication, no production defaults, no central service/backend/network work performed by designer.',
        'Controlled faults at the actual commit boundary, deterministic race barriers, independent fresh ledger/cost reads and bounded timeouts. Record boundary uncertainty honestly.',
        'Actual platform production SQLite drivers and named installed master/client devices. Physical iPhone/iPad and power/OS lifecycle evidence remain prerequisites, not inferred from compilation.',
        'Supported coherent local recovery path with prepared named recovery delegation for IVT-022; no standby/central recovery guarantee is fabricated when no independent copy exists.'
    ],
    'layer_contract': {
        'L2': 'Invoke real production local command/authentication/persistence path and selected production driver. Read committed result, business quantity/cost ledger, custody/reservations/audit and durable outgoing work from a fresh production connection/process. No reducer/in-memory repository substitutes.',
        'L3': 'Exercise protected real same-device boundary and actual authenticated/encrypted offline discovery/session/P2pKit RPC between admitted separate devices. Cover direct reads/IDs and command recovery. Central backend portion of original L3 remains deferred/unverified by owner directive.',
        'L4': 'Installed CMP business workflows: exact position selection and transfer detail, cashier collection/fulfillment, receiving/inspection/invoice, same-branch return/refund and restaurant ingredient issue where named. Assert visible states/actors/quantities and correlate independently persisted facts; screenshots supplement evidence.',
        'L5': 'Deterministic duplicate/concurrent delivery, revoked access, partitions, cancellation/unknown outcome, actual process kill/restart and controlled storage faults through those real paths. Saved schedule/seed and independent conservation oracle.',
        'L6': 'Named physical OS/driver/hardware lifecycle and controlled replacement rehearsal where requested. No simulator/compile-only substitution; unexecuted profiles remain unverified.'
    },
    'platform_and_network_contract': {
        'ALL-MASTER': ['Windows', 'macOS', 'Android', 'physical iPhone', 'physical iPad'],
        'ALL-CLIENT': ['Windows', 'macOS', 'Android', 'physical iPhone', 'physical iPad'],
        'baseline': 'N1 and N2 ordinary local runs: WAN/central absent, LAN/master healthy; N2 has no standby. Cold start with WAN absent is explicit IVT-020.',
        'critical_pair_runs': 'IVT-001/009/016/017/020/022 require real role combinations selected and recorded by lead. Original candidate core login→stock→sale→return→close requires all 25 ordered master/client pairs; this focused packet contributes stock/transfer/sale/return evidence but does not replace the full core or platform matrix.',
        'N0_and_central': 'Original N0 reachable-central baseline, true central registration/configuration publication/ingestion and central/standby catch-up remain unverified original obligations during the owner-imposed central phase hold; local portions of mixed rows remain required.',
        'failure_variants': 'Only applicable actual exposed boundary is faulted. NO broad retry-until-green or sleeping to coordinate races. Record each platform/layer/profile/variant separately.'
    },
    'rejection_contract': COMMON_NO_EFFECTS,
    'evidence_required_per_run': ['case and variant ID, layer and original scenario/gate references', 'frozen packet hash/version and fixture cut/hash',
                                  'designer, implementer, assigned executor', 'exact tested source/build/artifact/schema/configuration/dependency/transport versions',
                                  'OS/device/architecture/master-client role/production driver and network/fault profile',
                                  'complete actual authorized request/result/recovery identities with secrets removed',
                                  'before/after independent quantity/reservation/cost/custody/money views and original document snapshot comparisons',
                                  'persisted operation/actor/provenance/journal/outgoing-work identity evidence',
                                  'UI business states and actual workflow outcome; images supplemental', 'actual verdict, failure/blocked reason and retained deterministic schedule/evidence references'],
    'owner_ambiguities': AMBIGUITIES, 'cases': cases
}

# Independent numerical design validation uses rational arithmetic, never application functions.
assert Fraction(50000, 20) * 4 == 10000
assert Fraction(42000, 12) * 2 == 7000
assert 35000 + 30000 == 65000
assert 65000 + 3500 == 68500
assert 40000 + 68500 + 3500 == 82000 + 30000
assert 100000 + 10000 - 5000 == 105000
assert sum([33, 34, 33]) == 100
assert Fraction(100, 1) * Fraction('0.1') / Fraction('0.3') == Fraction(100, 3)
assert Fraction(67, 1) * Fraction('0.1') / Fraction('0.2') == Fraction(67, 2)
assert 25000 + 60000 + 5000 == 90000
assert 30000 - 25000 == 5000
assert 1200 + 400 + 400 == 2000
assert 3 + 4 == 7 and 7 + 5 == 12 and 16 + 12 == 28
assert Fraction(7500, 3) * 2 == 5000 and 7500 + 4000 == 11500
assert len(cases) == 28 and len({c['id'] for c in cases}) == 28
assert all(c['status'] == 'NOT_RUN' and c['frozen'] is False and c['executor'] is None for c in cases)
assert all(v['status'] == 'NOT_RUN' and v['frozen'] is False for c in cases for v in c['variants'])
assert all(s['id'] in trace_by_id for c in cases for s in c['original_scenarios'])
assert all(fid in {f['id'] for f in fixtures['fixtures']} for c in cases for fid in c['fixture_ids'])
assert all(a in {item['id'] for item in AMBIGUITIES} for c in cases for a in c['owner_ambiguities'])
assert all(a in {item['id'] for item in AMBIGUITIES} for c in cases for v in c['variants'] for a in v['owner_ambiguities'])

# Include all operation/selection aliases created while cases were authored.
fixtures['identity_map'] = IDS
write_json('fixtures.json', fixtures)
write_json('cases.json', packet)

index_fields = ['case_id', 'title', 'classification', 'variant_ids', 'original_scenario_ids', 'engineering_gate_ids',
                'requirement_sections', 'fixture_ids', 'layers', 'platform_roles', 'network_failure_profiles',
                'designer', 'implementer', 'executor', 'status', 'frozen', 'expectation_reference', 'execution_evidence_reference']
with (OUT / 'case-index.csv').open('w', newline='', encoding='utf-8') as handle:
    writer = csv.DictWriter(handle, fieldnames=index_fields)
    writer.writeheader()
    for c in cases:
        writer.writerow(dict(case_id=c['id'], title=c['title'], classification=c['applicability'], variant_ids=';'.join(v['id'] for v in c['variants']),
                             original_scenario_ids=';'.join(s['id'] for s in c['original_scenarios']), engineering_gate_ids=';'.join(g['id'] for g in c['engineering_gates']),
                             requirement_sections=';'.join(s['path'] + '#' + s['section'] for s in c['original_requirement_sections']), fixture_ids=';'.join(c['fixture_ids']),
                             layers=';'.join(c['required_layers']), platform_roles=';'.join(c['required_platform_roles']), network_failure_profiles=';'.join(c['required_network_failure_profiles']),
                             designer=DESIGNER, implementer='/root', executor='UNASSIGNED', status='NOT_RUN', frozen='false',
                             expectation_reference='cases.json#/cases/' + str(cases.index(c)), execution_evidence_reference=''))

raw_lines = trace_text.splitlines(keepends=True)
raw_reader = csv.reader(io.StringIO(trace_text, newline=''))
header = next(raw_reader)
header_end = raw_reader.line_num
header_verbatim = ''.join(raw_lines[:header_end])
raw_records = []
while True:
    start = raw_reader.line_num
    try:
        fields = next(raw_reader)
    except StopIteration:
        break
    end = raw_reader.line_num
    raw_records.append((''.join(raw_lines[start:end]), fields))
assert len(raw_records) == 141
assert [dict(zip(header, f)) for _, f in raw_records] == trace_rows
assert (header_verbatim + ''.join(raw for raw, _ in raw_records)).encode('utf-8') == trace_bytes
(OUT / 'original-scenario-rows.csv').write_bytes(trace_bytes)

mixed_ids = {
    'CFG-05': 'Local activated command/read/stream/cache revocation is covered in part; actual central policy publication/delivery and pending status across reconnect remain unverified.',
    'REL-02': 'Local durable backlog preservation remains required; real central/standby return and ingestion catch-up are unverified, never a pass.',
    'REL-05': 'Local handover/sealing/one-writer obligations remain required outside this packet; real authority coordination is not tested here.',
    'REL-06': 'Old-authority isolation/retirement remains a local obligation; this focused restore subset is not full replaced-master qualification.',
    'REL-09': 'Prepared local coherent restore subset is assigned; actual complete central/standby recovery and all unrelated record families remain unverified.',
    'TAX-07': 'Local cross-company scope rejection is assigned in part; independent full catalogs/profiles/accounts and central sync/cache separation remain required.',
    'TAX-08': 'Local truthful fiscal job/document state and durable retry obligations remain required; real regime/server/legal qualification remains unverified.',
    'CFG-07': 'Local alert dedup/access/no-stock-or-money effect remains required; remote notification delivery remains unverified and is not performed by this packet.',
    'PRC-05': 'Unsupported global single-use configuration must fail safely locally; real allocated entitlements/coordination remains unverified.',
    'PUR-09': 'Local invoice duplicate/posting-authority obligations remain required; disconnected-branch conflict discovery on real sync remains unverified.',
    'PUR-10': 'Already-allocated local branch limits remain required; actual company allocation publication/reallocation coordination remains unverified.',
    'CAT-01': 'Local variant/capability/import idempotency remains required; true company publication/global uniqueness is unverified.',
    'UX-01': 'Local resumable setup/import/opening idempotency remains required; central publication/enrollment portions remain unverified.',
    'UX-04': 'Provisioned local offline/mobile behavior is assigned in part; true trustworthy initial enrollment remains unverified.',
    'UX-08': 'Local print/status/reprint obligations remain required; stale consolidated central totals remain unverified.'
}
mapping_rows = []
for n, (row, (raw, _)) in enumerate(zip(trace_rows, raw_records), 1):
    related = [c['id'] for c in cases if row['scenario_id'] in [s['id'] for s in c['original_scenarios']]]
    safe_related = [c for c in related if not c.startswith('R-')]
    residual_related = [c for c in related if c.startswith('R-')]
    mapping_rows.append({
        'original_row_number': n, 'original_scenario_id': row['scenario_id'], 'source_row_verbatim': raw,
        'source_fields_verbatim': row,
        'applicability': 'TRANSFER_PACKET_PARTIAL_PLUS_ORIGINAL_RESIDUAL' if safe_related else 'ORIGINAL_LOCAL_SCOPE_RESIDUAL',
        'assigned_case_ids': safe_related, 'explicit_residual_case_ids': residual_related,
        'local_scope_disposition': 'All original local obligations remain required. This packet assigns only its named warehouse-transfer/cross-feature subset; this row is not a coverage-complete or executed pass.',
        'remaining_original_variants': 'Retain the entire original trigger/outcome, required layers/platforms/network variants and boundary/security/retry/concurrency/recovery expansion. Unassigned variants require separate frozen design and actual execution.',
        'central_mixed_scope_note': mixed_ids.get(row['scenario_id'], 'No central-only exemption is inferred. Any actual central-only obligation must be separately classified by the lead while preserving local portions.'),
        'status': 'NOT_RUN', 'frozen': False, 'designer': DESIGNER, 'implementer': '/root', 'executor': None, 'execution_evidence': []
    })
mapping = {'packet': 'local-inventory-transfer-v1', 'version': 'draft-v1', 'status': 'NOT_RUN', 'frozen': False,
           'source_path': str(ORIGINAL / 'POS_TEST_TRACEABILITY.csv'), 'source_sha256': hashlib.sha256(trace_bytes).hexdigest(),
           'source_header_verbatim': header_verbatim, 'source_row_count': 141,
           'retention_rule': 'All 141 complete original CSV records and every original field, trigger/outcome/status included, are retained verbatim as strings. original-scenario-rows.csv is also a byte-for-byte copy. Added applicability metadata cannot convert an unassigned/mixed/residual row into pass or not-applicable.',
           'rows': mapping_rows}
write_json('original-scenario-applicability.json', mapping)

README = '''# Same-branch warehouse stock transfer — independent test design

Draft v1, **unfrozen; every case, variant and applicability row is NOT_RUN**. Designer: `/root/inventory_transfer_test_design`. Implementer: `/root`. Executor: **unassigned**. The lead performs the freeze; this packet contains no application execution evidence.

This finite packet assigns 24 focused cases (with bounded variants) for ordinary safe company-owned released stock, including lot/expiry and qualified serial identities. It follows transferred stock through real retail sale, receiving/invoice, inspected return/refund, restaurant ingredient reservation/issue, restart and supported local restore. Four explicit original-scope residuals retain valid quarantine/supplier custody, supplier return/claim variance, inter-branch dispatch/receipt shortage and linked late-cost correction. Passing the safe subset cannot pass or remove those obligations or establish the whole local POS ready.

Read [cases.json](cases.json) for the authoritative fixtures/inputs/actions/assertions and exact outcomes, [fixtures.json](fixtures.json) for synthetic identities and independent initial ledger cuts, and [case-index.csv](case-index.csv) for the finite case inventory. `build_packet.py` only authors/validates these design artifacts; it never imports or executes application code or tests.

The business-input dictionaries express intent, not guessed endpoint/wire/storage shapes. The lead must bind the listed public contract ambiguities before freeze. In particular, source current revision, duplicate identity, exact conservation, preserved provenance, no effects on rejection, cost privacy and truthful unknown outcome are requirements. Related destination revision shape, same-branch terminal completion evidence, precise error precedence, serial-selection envelope and expiry cutoff remain explicit. Half-up at the original EGP minor-unit boundary is the synthetic fixture policy; another owner-selected rounding policy needs a separately designed version.

The main independent oracle starts with source 20 units/value 500 and destination 8/value 320. Four selected units from a 30-cost receipt move at source pool average 25: source 16/value400, destination12/value420, moved value100. Selling two destination units at price50 issues cost70; receiving ten at cost30 leaves destination20/value650. An inspected one-unit return restores original issued value35 and refunds original50, leaving destination21/value685, cash1,050 and immutable original sale cost70. Final inventory1,085 plus net issued cost35 equals initial inventory820 plus receipt300. A separate 0.3kg/value1 fixture moves 0.1kg three times with exact minor allocations33,34,33 and final source quantity/value zero. All assertions use exact integers/rationals, not production calculation functions or floating-point tolerances.

Execution must use actual production local command/authentication/persistence and production SQLite driver (L2), protected same-device adapter and real encrypted admitted-client local RPC (L3), installed CMP business workflows (L4), and deterministic real boundary faults/races/restart (L5). Named physical OS/device/power and replacement runs require L6 evidence. Pure domain/reducer, demo/training and in-memory results cannot replace these layers. Quantity, protected cost and persisted operation/journal/outgoing-work are checked independently from a fresh connection/process, with original actor/documents retained. Rejection may create a safe rejection/audit record, but has zero stock/value/reservation/money/business-job effects.

Use already-provisioned **synthetic local qualification** accounts/policy/checkpoints. This is not real central registration or a default production administrator. Ordinary runs use N1/N2 with WAN/central absent and no standby needed. Cold-start offline discovery, one-device boundary, partition, duplicate/reordered/lost RPC response, concurrent last unit, revocation, Back/account switch, pre-/post-commit storage failure, OS restart and checkpoint restore have explicit cases. Bind actual public names and fault hooks without changing the frozen expected business outcomes; missing production paths/devices/hooks are execution blockers.

Windows, macOS, Android, physical iPhone and physical iPad remain required master/client roles. The original candidate core 25 ordered master/client pairs, complete platform/hardware matrix, full business rehearsals and complete unrelated recovery families remain required beyond this packet. Actual central enrollment/publication/ingestion/catch-up, reachable-central baseline and other central-only portions stay unverified during the owner's central phase hold; mixed scenarios retain local obligations. No backend, Git, dependencies, network or application execution occurred in design.

[original-scenario-applicability.json](original-scenario-applicability.json) retains **all 141 complete original CSV rows verbatim** with their original fields, triggers/outcomes and statuses; every added design row is NOT_RUN and identifies named partial cases plus residuals. [original-scenario-rows.csv](original-scenario-rows.csv) is a byte-for-byte source copy. A row is never a full pass solely because it cites a transfer case. Original engineering gate references are case-specific subsets, not whole-gate passes.

Before execution the lead freezes source hashes, packet version, inputs, expected outcomes, fixtures and resolved public contract decisions, preserving this draft. Assign executor separately and record exact tested revision/artifact/configuration/schema/driver/platform, full observed results and redacted independent evidence per case/layer/profile/variant. Executor may wire actual production paths; expectations may change only in a newly independently designed version with rationale. The artifact structural/arithmetic check is design validation only; every acceptance and integration case remains NOT_RUN.

[read-attestation.json](read-attestation.json) records exact allowed read paths/hashes and the instruction-enforced isolation boundary. It does not claim an OS sandbox. Source reads were limited to the assigned QA AGENTS, owner directive, manifest and seven permitted original requirement documents/registers; no application/plan-review/source/build/evidence/other design was read.
'''
(OUT / 'README.md').write_text(README, encoding='utf-8')

# Artifact validation reads only this designer's own output; no application execution.
output_read_names = ['build_packet.py', 'fixtures.json', 'cases.json', 'case-index.csv', 'original-scenario-applicability.json', 'original-scenario-rows.csv', 'README.md']
checks = {}
for name in output_read_names:
    data = (OUT / name).read_bytes()
    checks[name] = {'path': str(OUT / name), 'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest()}
own_cases = json.loads((OUT / 'cases.json').read_text())
own_fixtures = json.loads((OUT / 'fixtures.json').read_text())
own_map = json.loads((OUT / 'original-scenario-applicability.json').read_text())
assert len(own_cases['cases']) == 28
assert len(own_map['rows']) == 141
assert len({r['original_scenario_id'] for r in own_map['rows']}) == 141
assert ''.join(r['source_row_verbatim'] for r in own_map['rows']) == ''.join(raw for raw, _ in raw_records)
assert (OUT / 'original-scenario-rows.csv').read_bytes() == trace_bytes
with (OUT / 'case-index.csv').open(newline='') as f:
    own_index = list(csv.DictReader(f))
assert len(own_index) == 28 and all(r['status'] == 'NOT_RUN' and r['frozen'] == 'false' for r in own_index)
assert all(r['status'] == 'NOT_RUN' and not r['frozen'] and not r['execution_evidence'] for r in own_map['rows'])
for alias, identifier in own_fixtures['identity_map'].items():
    assert str(uuid.UUID(identifier)) == identifier and identifier == str(uuid.uuid5(NAMESPACE, alias))

input_paths = [ROOT / 'AGENTS.md', ROOT / 'requirements/OWNER-DIRECTIVE.md', ROOT / 'requirements/original-manifest.json'] + [ORIGINAL / name for name in [
    'POS_ACCEPTANCE_SCENARIOS.md', 'POS_TEST_TRACEABILITY.csv', 'POS_OPERATIONAL_SPECIFICATION.md', 'POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md',
    'POS_PURCHASING_AND_RECEIVING_DESIGN.md', 'POS_COMPANY_POLICIES_AND_CATALOG.md', 'POS_TEST_AND_QUALITY_PLAN.md']]
input_reads = []
manifest = json.loads((ROOT / 'requirements/original-manifest.json').read_text())
manifest_hashes = {f['path']: f['sha256'] for f in manifest['files']}
for path in input_paths:
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    original_name = str(path.relative_to(ORIGINAL)) if path.is_relative_to(ORIGINAL) else None
    if original_name:
        assert manifest_hashes[original_name] == digest
    input_reads.append({'path': str(path), 'bytes': len(data), 'sha256': digest,
                        'read_kind': 'Requirement content, permitted section/search/parse; final full-file hash',
                        'matches_original_manifest': bool(original_name) if original_name else None})

attestation = {
    'packet': 'local-inventory-transfer-v1', 'version': 'draft-v1', 'status': 'NOT_RUN', 'frozen': False,
    'designer': DESIGNER, 'implementer': '/root', 'executor': None, 'created_utc': datetime.now(timezone.utc).isoformat(),
    'isolation_type': 'INSTRUCTION_ENFORCED_ONLY; filesystem permission profile does not provide an OS sandbox',
    'exact_requirement_content_read_paths_and_hashes': input_reads,
    'exact_own_output_read_paths_and_hashes': list(checks.values()),
    'own_attestation_note': 'This final attestation is written after the recorded artifact checks and is not read by its authoring run. Its self hash is reported separately in the final handoff; embedding that hash would be self-referential.',
    'metadata_only_enumeration': {'path': str(ORIGINAL), 'method': 'rg --files enumeration only',
                                  'note': 'The backend-review/generator-verification.json filename appeared in enumeration, and excluded hashes/names occur in the authorized original manifest. Neither excluded file content was opened/hashed/searched. No source expectation derives from that metadata.'},
    'other_requirement_input': {'kind': 'lead fresh requirements-only task message and clarification',
                                'content': 'Public same-branch intended behavior and current safe-stock positive applicability; lead confirmed preserve ambiguities, use original default numeric policy and leave alternatives separately unbound.'},
    'excluded_paths_not_read': [str(ORIGINAL / 'BACKEND_ARCHITECTURE_REVIEW.md'), str(ORIGINAL / 'backend-review/generator-verification.json'),
                                '/root/projects/ukkera/ukkera-pos', '/root/projects/ukkera/ukkera-pos-plan-review', 'application AGENTS/handoffs/source/diffs/builds/logs/tests',
                                'other designers/stages/plan-review/generator evidence', 'implementer code or reasoning'],
    'prohibited_activity_performed': {'git': False, 'network': False, 'dependencies': False, 'application_code_or_test_execution': False,
                                    'backend_work': False, 'nested_delegation': False, 'other_design_reads': False, 'implementation_reads': False},
    'write_boundary': str(OUT), 'no_expectations_from_implementation': True,
    'design_artifact_checks': {'checked': True, 'application_tests_run': False, 'acceptance_or_integration_pass_claim': False,
                               'finite_cases': 28, 'safe_cases': 24, 'explicit_original_residual_cases': 4, 'variants': sum(len(c['variants']) for c in cases),
                               'complete_original_rows_retained': 141, 'original_csv_byte_copy_sha256': hashlib.sha256(trace_bytes).hexdigest(),
                               'checks': ['JSON/CSV parse and stable IDs/references', 'all own case/variant/map statuses NOT_RUN and frozen=false',
                                          'all 141 original row strings and complete fields match verbatim; CSV copy byte-identical',
                                          'independent rational cost/cash/final-residual/claim/shortage arithmetic', 'manifest hashes of seven permitted original input files match']}
}
write_json('read-attestation.json', attestation)
print(json.dumps({'design_artifacts_written': list(checks) + ['read-attestation.json'], 'safe_cases': 24, 'original_residual_cases': 4,
                  'variants': sum(len(c['variants']) for c in cases), 'original_rows_retained_verbatim': 141, 'status': 'NOT_RUN', 'frozen': False,
                  'artifact_validation_only': True, 'application_tests_run': False}, ensure_ascii=False))
