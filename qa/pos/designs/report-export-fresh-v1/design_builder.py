"""Requirements-only DESIGN artifact writer. Never imports/runs the application.

Its sole inputs are the expressly permitted requirement/contract files and the
literal independent design below. Running this formats design JSON; it is not
test execution, an executor, a source review, or a readiness check.
"""
from pathlib import Path
import csv
import hashlib
import json
import re
import uuid

QA = Path('/root/projects/ukkera/ukkera-pos-independent-qa')
OUT = QA / 'designs/report-export-fresh-v1'
ORIGINAL = QA / 'requirements/original'
DESIGNER = '/root/qa_export_fresh'
DESIGN_VERSION = 'report-export-fresh-v1.1-amendment-1'

def write(name, value):
    (OUT / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

def uid(label):
    return str(uuid.uuid5(uuid.UUID('c1000000-0000-4000-8000-000000000001'), label))

def doc(n):
    return f'91000000-0000-4000-8000-{n:012d}'

SOURCES = {
 'OWNER': ('requirements/OWNER-DIRECTIVE.md', 'Test-design separation; local-only completion'),
 'ACCEPT': ('requirements/original/POS_ACCEPTANCE_SCENARIOS.md', 'Revision 1.2; individual scenario IDs'),
 'TRACE': ('requirements/original/POS_TEST_TRACEABILITY.csv', 'All 141 verbatim rows'),
 'POLICY': ('requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md', '§§1,2,7,8'),
 'OPS': ('requirements/original/POS_OPERATIONAL_SPECIFICATION.md', '§§2,4,9,10,11'),
 'BLUEPRINT': ('requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md', '§§2,4.6–4.9,5,6,7'),
 'QUALITY': ('requirements/original/POS_TEST_AND_QUALITY_PLAN.md', '§§2–7,9–16; central §8 held'),
 'ARCH': ('requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md', '§§1,4,4.1,23'),
 'PURCHASE': ('requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md', '§§7,8'),
 'DECISIONS': ('requirements/original/POS_OPEN_DECISIONS_REVIEW.md', '§§3,4'),
 'PAGE': ('contracts/LOCAL-BRANCH-REPORT-PAGE-v1.md', 'API and semantics; UI and export obligations; Remaining reporting scope'),
 'EXPORT': ('contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.md', 'All public behavior sections'),
 'EXPORT11': ('contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.1.md', 'Historical operation recovery; NEW actions versus dedicated export-ID READ; Contract clarification v1.1'),
 'CLARIFICATION': ('designs/report-export-fresh-v1/PUBLIC-CLARIFICATIONS.md', 'Lead-provided public behavior clarification only'),
}

def refs(*pairs):
    return [{'source_id': k, 'path': str(QA / SOURCES[k][0]), 'section': section} for k, section in pairs]

identities = {k: uid('fixture/' + k) for k in [
    'org_one', 'org_two', 'company_clothing', 'company_food', 'company_other_org',
    'branch_A', 'branch_B', 'branch_food_A', 'branch_food_B', 'branch_other_org',
    'actor_A', 'actor_B', 'same_human_branch_B', 'inventory_actor',
    'view_only_actor', 'export_only_actor', 'neither_actor', 'central_head',
    'master_device', 'client_one', 'client_two', 'unadmitted_device', 'retired_device',
    'session_A_one', 'session_A_two', 'session_B', 'drawer_A', 'drawer_B',
    'supervisor_actor', 'supervisor_session'
]}
sections = ['CASH_SESSIONS', 'COLLECTIONS', 'PAID_SALES', 'ACCEPTED_RETURNS', 'SAFE_TRANSFERS']
query = {'section': 'PAID_SALES', 'after': None, 'limit': 5, 'delivery': 'EXPORT'}
golden_csv = b'section,currency,amount_minor\r\nPAID_SALES,EGP,22800\r\n'
unicode_csv = 'section,label,amount_minor\r\nPAID_SALES,مبيعات,22800\r\n'.encode('utf-8')
max_csv = b'v\r\n' + b'a' * 65531 + b'\r\n'
assert len(max_csv) == 65536

fixture_list = [
 {
  'id':'F-IDENT', 'purpose':'Isolated synthetic branch/company/actor boundaries; no real enrollment claim',
  'identities':identities,
  'tenancy': {
   'org_one': {'company_clothing':['branch_A','branch_B'], 'company_food':['branch_food_A','branch_food_B']},
   'org_two': {'company_other_org':['branch_other_org']},
   'same_human_branch_B':'Separate enabled branch_B account; no permissions inherited from actor_A',
  },
  'clock': {'T0':'2026-01-15T10:00:00Z','T1':'2026-01-15T10:00:01Z','T2':'2026-01-15T10:00:02Z','T3':'2026-01-15T10:00:03Z','zone':'Africa/Cairo'},
  'grant_variants':[
   {'id':'G11','BRANCH_REPORT_PERFORM':True,'BRANCH_REPORT_EXPORT':True},
   {'id':'G10','BRANCH_REPORT_PERFORM':True,'BRANCH_REPORT_EXPORT':False},
   {'id':'G01','BRANCH_REPORT_PERFORM':False,'BRANCH_REPORT_EXPORT':True},
   {'id':'G00','BRANCH_REPORT_PERFORM':False,'BRANCH_REPORT_EXPORT':False},
   {'id':'G_DENY','BRANCH_REPORT_PERFORM':True,'BRANCH_REPORT_EXPORT':'EXPLICIT_DENY_OVERRIDES_ALLOW'},
  ],
  'recovery_grant_variants':[
   {'id':'REC-SELF','actor':'actor_A','current_enabled_session':True,'ordinary_action_grants':'G00','explicit_recovery_deny':False,'expected':'original immutable operation result recovery allowed; no NEW action/data/export-ID read/publication'},
   {'id':'REC-SUPERVISOR','actor':'supervisor_actor','current_enabled_session':True,'branch':'branch_A','OPERATION_RESULT_RECOVERY':True,'explicit_recovery_deny':False,'expected':'scoped historical metadata recovery plus durable recovery audit; original actor unchanged'},
   {'id':'REC-DENY','actor':'actor_A or supervisor_actor','current_enabled_session':True,'explicit_recovery_deny':True,'expected':'historical recovery denied despite ordinary grants/allow'},
  ],
  'default_other_actor_recovery_permission':'actor_B, inventory and other ordinary role variants do NOT have OPERATION_RESULT_RECOVERY unless explicitly selected. Same-company/branch role alone never implies it.',
  'sensitive_grants':'Costs, margin, employee discrepancies, supplier balances and contacts are separate. Current page profile never carries these fields, even for an all-granted actor.',
  'provisioning':'Future executor must use a clearly identified synthetic qualification provisioning capability and real local enrollment/login/session/permissions. No central service, production administrator default, raw SQL substitute, or claimed real central registration. Actual credential material generated only at execution and never added here.',
  'sources':refs(('OWNER','Local scope and synthetic qualification provisioning'),('QUALITY','§4.1 F-BASE/F-AUTH'),('POLICY','§§1,2'),('EXPORT11','Current original actor / expressly authorized supervisor historical recovery')),
 },
 {
  'id':'F-CASH', 'reset_independently':True, 'currency':'EGP',
  'business_inputs_minor':{'opening':100000,'customer_cash_received':500000,'change':40000,'cash_refunds_paid':20000,'non_sale_pay_in':10000,'non_sale_pay_out':15000,'safe_drop':300000,'external_collections':400000,'external_refunds':0,'cash_reserved':0},
  'supporting_source_plan':[
   {'id':'FIX-CASH-A01','action':'Create a valid prior-day local refundable service receipt for 200.00, already paid; retain original entitlement. Do not include this prior-day source in today sales.'},
   {'id':'FIX-CASH-A02','action':'Open actor_A drawer with actual counted float 1000.00 using production cash.open.'},
   {'id':'FIX-CASH-A03','action':'Create/finalize a valid 4600.00 zero-tax non-stock-service sale; record cash received 5000.00 and change 400.00 once.'},
   {'id':'FIX-CASH-A04','action':'Create/finalize a second 4000.00 zero-tax non-stock-service sale with actual synthetic external attestation 4000.00; no bank/provider call.'},
   {'id':'FIX-CASH-A05','action':'Accept linked eligible refund for the prior-day receipt and actually pay 200.00 from current drawer.'},
   {'id':'FIX-CASH-A06','action':'Record authorized non-sale pay-in 100.00, operating pay-out 150.00 and safe drop 3000.00 with explicit custody IDs.'},
  ],
  'expected_open_row_minor':{'opening':100000,'received':500000,'change':40000,'refunds':20000,'pay_ins':10000,'pay_outs':15000,'safe_drops':300000,'expected_cash':235000,'reserved_cash':0,'external_collections':400000,'external_refunds':0},
  'independent_arithmetic': '100000 + 500000 - 40000 - 20000 + 10000 - 15000 - 300000 = 235000; actual net cash sales receipts = 460000; current paid sales = 460000 + 400000 = 860000.',
  'closed_cut_extension': {'id':'FIX-CASH-A07','action':'Establish closing cut, count 2360.00, retain 500.00, record actual safe delivery 1860.00, submit; preserve original close after later review.', 'expected_closing_fields_minor':{'closing_expected':235000,'actual_count':236000,'variance':1000,'retained_float':50000,'safe_delivery':186000}, 'do_not_assume':'Current post-disposition cash fields are not substituted for immutable closing-cut fields; exact named metric mapping is D-METRICS.'},
  'negative_oracles':{'opening_as_sales':0,'safe_drop_as_sales':0,'safe_drop_as_operating_expense':0,'external_collection_as_drawer_increase':0,'fabricated_sale_for_variance':0,'audit_export_stock_cash_sales_deltas':0},
  'sources':refs(('ACCEPT','CASH-03/04/05/07/10/11; TAX-09; UX-02'),('OPS','§4.2–4.3')),
 },
 {
  'id':'F-COLLECTION', 'reset_independently':True, 'currency':'EGP',
  'inputs_minor':{'fulfilled_check':30000,'locked_payable':30000,'cash_applied':10000,'external_applied':0,'external_attempt_unknown':20000},
  'expected':{'applied_collections':10000,'remaining':20000,'unresolved_attempt_count':1,'paid_document_count':0,'unpaid_incident':20000},
  'covered_extension':{'actual_later_external_confirmation':20000,'applied_collections':30000,'remaining':0,'unresolved_attempt_count':0,'collection_status':'COVERED','paid_document_count_before_explicit_finalize':0,'new_sold_quantity':0,'new_stock_issue':0},
  'setup':'Actual local order/fulfillment/collection commands with a recorded unknown external attempt, not a projection-only inserted row. The later collection resolves the same obligation and original attempt; do not repeat charge.',
  'sources':refs(('ACCEPT','PAY-02/04/05/06; TAX-09'),('PAGE','Collections semantics')),
 },
 {
  'id':'F-PAID', 'reset_independently':True, 'currency':'EGP',
  'tax_example_is_not_legal_policy':True,
  'documents':[
   {'id':doc(101),'name':'MIXED_INCLUSIVE_EXCLUSIVE','inputs':{'inclusive_gross_minor':11400,'exclusive_net_minor':10000,'illustrative_rate_numerator':14,'illustrative_rate_denominator':100},'expected_minor':{'before_discount_payable':22800,'advertised_reduction':0,'posted_payable':22800,'ITEM_NET':20000,'ITEM_TAX':2800,'CHARGE_NET':0,'CHARGE_TAX':0}},
   {'id':doc(102),'name':'FIXED_CHARGES_AND_DISCOUNT','inputs':{'exclusive_item_net_before_minor':10000,'fixed_packaging_net_minor':1000,'fixed_delivery_net_minor':2000,'illustrative_rate_numerator':14,'illustrative_rate_denominator':100,'advertised_payable_item_discount_minor':1140,'discount_applies_to':'item only; charges fixed, not percentage based'},'expected_minor':{'before_discount_payable':14820,'advertised_reduction':1140,'posted_payable':13680,'ITEM_NET':9000,'ITEM_TAX':1260,'CHARGE_NET':3000,'CHARGE_TAX':420},'forbidden_double_discount_payable_minor':12540},
  ],
  'identities_and_snapshot':'Use these UUIDs through the frozen synthetic ID seam before production dispatch; persist actual immutable source documents. Names are design labels, not promised report columns.',
  'arithmetic':['11400 / 1.14 = 10000; 10000 * 0.14 = 1400; 2 * 11400 = 22800.','Before: 10000+1400+1000+140+2000+280=14820. After: 9000+1260+3000+420=13680. 14820-1140=13680. The explanatory 1140 is not subtracted again.'],
  'sources':refs(('ACCEPT','TAX-04/05/06/09'),('OPS','§10'),('PAGE','Paid documents')),
 },
 {
  'id':'F-RETURN', 'reset_independently':True, 'currency':'EGP',
  'inputs':{'original_units':2,'original_unit_gross_minor':11400,'original_unit_net_minor':10000,'original_unit_tax_minor':1400,'accepted_units':1,'original_accepted_cash_allocation_minor':5700,'original_accepted_external_allocation_minor':5700,'actual_cash_refund_minor':2000,'actual_external_refund_minor':3000,'current_unit_price_minor':15000,'opening_sellable_units':10,'returned_disposition':'QUARANTINE'},
  'expected_minor':{'accepted_amount':11400,'applied_refunds':5000,'remaining_liability':6400,'cash_refunds':2000,'external_refunds':3000,'ITEM_NET':10000,'ITEM_TAX':1400,'CHARGE_NET':0,'CHARGE_TAX':0},
  'before_any_refund_expected_minor':{'accepted_amount':11400,'applied_refunds':0,'remaining_liability':11400,'cash_refunds':0,'external_refunds':0},
  'expected_quantities':{'original_remaining_return_entitlement':1,'sellable_after_sale_and_quarantined_return':8,'quarantined':1},
  'setup':'Real same-branch paid receipt, entitlement and accepted return; linked actual refund commands. Keep original component/tender allocations. Fresh report/export does not accept another return or pay a refund.',
  'sources':refs(('ACCEPT','RET-01/03/04/09; STK-09; TAX-09'),('BLUEPRINT','§4.6'),('PAGE','Accepted returns')),
 },
 {
  'id':'F-SAFE', 'reset_independently':True, 'inputs_minor':{'drawer_opening':400000,'actual_transfer':300000},
  'before_ack':{'transfer_amount_minor':300000,'acknowledgement_pending_count':1,'drawer_after_minor':100000},
  'after_ack':{'transfer_amount_minor':300000,'acknowledgement_pending_count':0,'drawer_after_minor':100000},
  'both_phases':{'new_sales_minor':0,'new_external_collections_minor':0,'operating_expense_minor':0,'second_cash_departure_on_ack_minor':0},
  'sources':refs(('ACCEPT','CASH-05/11; TAX-09'),('OPS','§4.2'),('PAGE','Safe transfers')),
 },
 {
  'id':'F-PAGES', 'reset_independently':True, 'sections':sections,
  'document_ids':[doc(i) for i in range(1,8)],'creation_order':[doc(i) for i in [7,2,5,1,6,3,4]],
  'row_input_rule':'For each section independently, create seven valid production documents with these IDs and separate required drawer/actor/source identities. Logical scalar amount in row i is i*100 EGP minor units; no tax/discount/change/refunds. Cash rows have separate drawers and opening=i*100; collections have payable=i*100, applied=0, remaining=i*100; paid rows have ITEM_NET=posted=before=i*100; returns have accepted=remaining=i*100, applied=0; transfers have amount=i*100, acknowledgement pending=1. Preserve actual related source constraints.',
  'explicit_expected_rows':[{'document_id':doc(i),'design_i':i,'amount_minor':i*100} for i in range(1,8)],
  'limit2_pages':[
   {'after':None,'rows':[doc(1),doc(2)],'nextAfter':doc(2)},
   {'after':doc(2),'rows':[doc(3),doc(4)],'nextAfter':doc(4)},
   {'after':doc(4),'rows':[doc(5),doc(6)],'nextAfter':doc(6)},
   {'after':doc(6),'rows':[doc(7)],'nextAfter':None},
   {'after':doc(7),'rows':[],'nextAfter':None},
  ],
  'limit5_pages':[{'after':None,'rows':[doc(i) for i in range(1,6)],'nextAfter':doc(5)},{'after':doc(5),'rows':[doc(6),doc(7)],'nextAfter':None}],
  'sources':refs(('PAGE','Ascending durable document-ID keyset pagination; 1..5; no accumulated totals'),('BLUEPRINT','§6')),
 },
 {
  'id':'F-CUT', 'reset_independently':True,
  'coordinates':{'R0':'actual durable branch-revision anchor captured after fixture setup, before scenario commands','R_BEGIN':'actual global branch cut after durable Begin','R_SOURCE':'actual outer fresh EXPORT read cut after the scheduled source command','R_FINISH':'actual global cut after Finish','epoch':'independent authority epoch, not an audit revision','sequence':'independent journal sequence, not an audit revision'},
  'expected_schedule':[
   {'event':'VIEW display at T0','global_revision':'R0','audit_revision':None},
   {'event':'Begin commits at T1; no other writer','global_revision':'R_BEGIN > R0','audit_revision':0},
   {'event':'explicit new production source document commits at T2','global_revision':'R_SOURCE > R_BEGIN','audit_revision':0},
   {'event':'fresh EXPORT read at T2','sourceBranchRevision':'R_SOURCE (exact actual outer read coordinate)','sourceObservedAt':'2026-01-15T10:00:02Z'},
   {'event':'Finish PUBLISHED commits at T3','global_revision':'R_FINISH > R_SOURCE','audit_revision':1,'retained_sourceBranchRevision':'R_SOURCE'},
  ],
  'worked_numeric_coordinate_example':{'R0':1000,'epoch':7,'sequence_at_anchor':400,'begin_global':1001,'source_global':1002,'finish_global':1003,'begin_audit_revision':0,'finish_audit_revision':1},
  'not_executor_inference':'The four global cuts are captured inputs to cross-boundary equality/order assertions, not production-calculated financial expected values. Their strict event order and exact source-read equality are frozen. The worked +1 coordinate example is illustrative only: the public contract says global revision advances but does not choose its numeric step. Do not infer that step from the separate epoch/sequence, force a raw DB counter to1000, or substitute an audit revision/displayed cut.',
  'sources':refs(('EXPORT','Required real application/native sequence; distinct coordinates'),('BLUEPRINT','§§2.1,7')),
 },
 {
  'id':'F-NATIVE-BYTES','purpose':'Exact caller-supplied native IO/audit metadata inputs ONLY; not a guessed production report CSV dialect',
  'blobs':[
   {'id':'B-SMALL','utf8_text':golden_csv.decode(),'byte_count':len(golden_csv),'sha256_hex':hashlib.sha256(golden_csv).hexdigest()},
   {'id':'B-UNICODE','utf8_text':unicode_csv.decode(),'byte_count':len(unicode_csv),'unicode_codepoint_count':len(unicode_csv.decode()),'sha256_hex':hashlib.sha256(unicode_csv).hexdigest()},
   {'id':'B-ONE','utf8_text':'x','byte_count':1,'sha256_hex':hashlib.sha256(b'x').hexdigest()},
   {'id':'B-MAX','exact_construction':'UTF8("v\\r\\n" + repeat("a",65531) + "\\r\\n")','byte_count':65536,'sha256_hex':hashlib.sha256(max_csv).hexdigest()},
   {'id':'B-EMPTY','utf8_text':'','byte_count':0,'expected':'invalid published file'},
   {'id':'B-OVER','exact_construction':'UTF8("v\\r\\n" + repeat("a",65532) + "\\r\\n")','byte_count':65537,'expected':'out of profile; no truncation or successful publication'},
  ],
  'metadata':{'sourceBranchRevision':'exact actual fresh read cut R_SOURCE after Begin; never local audit revision','sourceObservedAt':'2026-01-15T10:00:01Z','contentDigest':'D-DIGEST specifies public representation; expected SHA-256 over exact bytes above','byteCount':'exact blob byte_count'},
  'native_destination_fixture':{'directory':'An executor-created empty LOCAL test directory/document container selected through the real chooser; never a user directory guess','existing_name':'already-exists.csv','existing_bytes_utf8':'QA_DO_NOT_OVERWRITE\n','existing_sha256':hashlib.sha256(b'QA_DO_NOT_OVERWRITE\n').hexdigest(),'new_name':'تقرير-فرع-A-001.csv','cloud_provider':'denied/unavailable for this profile; do not connect one'},
  'native_receipt_must_bind':['exportId','nativeReceiptId','original Begin/Finish operation identities','original actor and branch','exact source cut/time','exact CSV SHA-256 and byte count','actual local destination identity and independent completed-publication observation'],
  'sources':refs(('EXPORT','Begin/Finish/file bounds; genuine native sequence'),('CLARIFICATION','Recovered native receipt is not equal private staging bytes')),
 },
 {
  'id':'F-LEAK', 'reset_independently':True,
  'excluded_sentinels':{'staff_name':'QA_PRIVATE_STAFF_9D13','private_reason':'QA_PRIVATE_REASON_73C0','payer_reference':'QA_EXTERNAL_REFERENCE_817A','customer_contact':'QA_CONTACT_NOT_REAL_22E1','margin_label':'QA_SECRET_MARGIN_450A','supplier_private_note':'QA_SUPPLIER_NOTE_348B'},
  'extra_untrusted_strings':['=1+1','+SUM(1,1)','@SUM(1,1)','line1\nline2','"quoted",field','موظف سري QA'],
  'cross_scope_paid_sentinels':[{'scope':'branch_B','amount_minor':999901},{'scope':'company_food','amount_minor':999902},{'scope':'org_two','amount_minor':999903}],
  'expected':'All these private/source-only fields and wrong-scope rows absent from serialized page, metadata, CSV, accessible UI, errors, notifications and diagnostics. Field allowlist inspection is required in addition to sentinel searching.',
  'sources':refs(('POLICY','§§1,2,8'),('PAGE','Closed bounded row projection; no private fields'),('QUALITY','Q-SEC-08')),
 },
 {
  'id':'F-WIDER','reset_independently':True,
  'explicit_scenarios':{
   'period_cut':{'zone':'Africa/Cairo','business_day_cutoff_local':'04:00:00','events':[{'actual_posted_at':'2026-01-15T01:59:59Z','expected_business_day':'2026-01-14','minor':11400},{'actual_posted_at':'2026-01-15T02:00:00Z','expected_business_day':'2026-01-15','minor':22800}],'forbidden_index':'original cash-session date or query current time substituted for authenticated posting time'},
   'supplier_payable':{'invoice_minor':100000,'prior_allocated_advance_minor':20000,'actual_cash_today_minor':50000,'due_before_credit_minor':30000,'later_credit_minor':10000,'due_after_credit_minor':20000},
   'valuation':{'opening_quantity':10,'opening_unit_cost_minor':2000,'receipt_quantity':10,'receipt_unit_cost_minor':3000,'expected_quantity':20,'expected_value_minor':50000,'average_unit_cost_minor':2500,'after_selling10_quantity':10,'after_selling10_value_minor':25000,'supplier_return10_carrying_value_minor':25000,'supplier_claim_minor':30000,'explicit_variance_minor':5000},
   'freight':{'goods_A_minor':10000,'goods_B_minor':10000,'unrelated_service_minor':10000,'freight_minor':3000,'allocated_A_minor':1500,'allocated_B_minor':1500,'allocated_service_minor':0},
   'kitchen':{'bread_initial':10,'meat_g_initial':1500,'two_burgers_issue_bread':2,'two_burgers_issue_meat_g':300,'remaining_bread':8,'remaining_meat_g':1200,'cancel_one_verified_unstarted_remaining_bread':9,'cancel_one_verified_unstarted_remaining_meat_g':1350,'cancel_started_remaining_bread':8,'cancel_started_remaining_meat_g':1200},
   'exchange_more':{'accepted_return_minor':10000,'replacement_minor':13000,'restricted_offset_minor':10000,'actual_collection_minor':3000,'customer_balance_minor':0},
   'exchange_less':{'accepted_return_minor':10000,'replacement_minor':8000,'restricted_offset_minor':8000,'actual_refund_minor':2000,'customer_balance_minor':0},
   'deposit':{'explicit_synthetic_receipt_liability_minor':1000,'first_actual_refund_minor':1000,'remaining_entitlement':0,'retry_extra_refund_minor':0,'spendable_balance_minor':0},
  },
  'boundary':'Separate future qualified source profiles are required. The five-document page does not provide these complete report families, historical dates or whole-report totals. No fiscal classification or accounting mapping invented.',
  'sources':refs(('ACCEPT','TAX-09; PUR-08/13/14/15; KIT-01/03/04; RET-05/06; CAT-10'),('OPS','§§4,10,11'),('PURCHASE','§§7,8'),('PAGE','Remaining reporting scope')),
 }
]

write('fixtures.json',{'schema':'requirements-test-fixtures/v1','design_version':DESIGN_VERSION,'seed':'REPORT-EXPORT-REQUIREMENTS-ONLY-2026-10-24-v1','money_representation':'Exact integer EGP minor units; decimal strings at wire boundaries. No float tolerance. Each fixture resets independently.','status':'NOT_RUN','fixtures':fixture_list})

CASES = []

def case(n, title, scenario_ids, gates, fixtures, actions, expectations, *,
         layers=('L2','L3','L5'), platform='ALL_LOCAL_BOUNDARIES', networks=('N2',),
         deps=(), faults=(), notes='', source_sections=()):
    cid=f'RXF-{n:03d}'
    ids={label:uid(cid+'/'+label) for label in ['export','receipt','begin','finish1','finish2','other_export','other_receipt','other_begin','other_finish']}
    aa=[]
    for i,a in enumerate(actions,1):
        binding, inputs, description = a
        aa.append({'id':cid+f'.A{i:02d}','binding_id':binding,'inputs':inputs,'action':description,'status':'NOT_RUN'})
    ee=[]
    for i,e in enumerate(expectations,1):
        observable, expected = e
        ee.append({'id':cid+f'.E{i:02d}','observable':observable,'expected':expected,'oracle_origin':'independent requirements-derived design','status':'NOT_RUN'})
    ee.append({'id':cid+'.E90','observable':'Actual business ledger/source/private-data/native side effects attributable solely to audit/query/export operations','expected':{'stock_quantity_delta':'0','inventory_value_delta_minor':'0','sales_or_collections_delta_minor':'0','cash_delta_minor':'0','refund_or_return_entitlement_delta':'0','price_policy_permission_mutation_count':0,'posted_report_source_rewrite_count':0,'automatic_open_send_upload_count':0,'central_or_bank_call_count':0},'note':'Explicit setup/fault/policy changes are separate scheduled inputs, never export side effects. Rejected operations may append redacted security rejection evidence, not business or delivery effects.','status':'NOT_RUN'})
    ee.append({'id':cid+'.E91','observable':'Evidence path, implementation identity and unresolved result handling','expected':'Observe actual production service/transport/storage/native path specified by layer and independent fresh-connection/OS readback. No mock/demo/training repository substitutes, boolean saved flag, build-only or unit-only pass. Original actor and staged operation identities survive retry/restart; no automatic new export identity.','status':'NOT_RUN'})
    c={
      'id':cid,'title':title,'designer':DESIGNER,'implementer':'NOT_EXPOSED','executor':'UNASSIGNED','reviewer':'UNASSIGNED','status':'NOT_RUN',
      'test_layers':list(layers),'platform_profile':platform,'network_profiles':list(networks),'fixtures':['F-IDENT']+fixtures,
      'identities':ids,'default_query':query,'default_actor':'F-IDENT.actor_A / branch_A / G11',
      'preconditions':['Each case starts independently with versioned synthetic fixtures and actual authenticated provisioned local master.','Durably stage original identities before dispatch; secret material is generated at execution only.','Use real production persistence and native capability for the claimed layer; absent binding/platform is NOT_RUN with dependency, never success.'],
      'actions':aa,'assertions':ee,'fault_schedule':list(faults),'dependencies':list(deps),
      'original_scenario_ids':scenario_ids,'engineering_gate_ids':gates,
      'source_citations':refs(('ACCEPT',', '.join(scenario_ids)),('QUALITY',', '.join(gates)),('OWNER','Mandatory independent design, local-only hold'))+refs(*source_sections),
      'notes':notes,'execution_record':{'tested_revision':None,'environment':None,'observed_result':None,'evidence':None},
    }
    CASES.append(c)
    return c

def a(binding, inputs, text): return (binding,inputs,text)
def e(observable, expected): return (observable,expected)

BASEG=['Q-DB-03','Q-RES-02','Q-SEC-06','Q-SEC-08']
BASES=['CFG-05','CFG-06','TAX-09','REL-04','UX-06']
PUB=(('EXPORT','Public procedures; States; Required real application/native sequence'),('PAGE','API and semantics; UI and export obligations'),('EXPORT11','Historical operation recovery versus NEW mutations/dedicated export-ID READ; v1.1 clarification'))

case(1,'Business E2E: explicit local export of a fresh, labelled document page',BASES,
 ['Q-UX-01','Q-UX-03','Q-SEC-06','Q-DB-04','Q-RES-02'],['F-PAID','F-CUT','F-NATIVE-BYTES'],[
 a('UI_REPORT',{'section':'PAID_SALES','after':None,'limit':5,'delivery':'VIEW'},'Sign in as actor_A and display the current local paid-document page.'),
 a('UI_CHOOSE',{'destination':'DESKTOP_LOCAL_FILE','file_name':'تقرير-فرع-A-001.csv'},'Explicitly tap Export and choose a new local file; no automatic default destination.'),
 a('OBSERVE_STAGING',{'required':['export','receipt','begin','finish1']},'Observe protected durable original identities before the first request leaves the app.'),
 a('OBSERVE_FLOW',{'ordered_events':['durable Begin','fresh EXPORT read','native current-owner check','durable native file/receipt','Finish']},'Complete the real installed-application export, recording the boundaries without substituting a fake writer.'),
 a('READBACK_NATIVE',{'reopen_read_only':True,'automatic_open_by_app':False},'From independent OS inspection read the actual selected destination and exact bytes; reopen the app and query audit metadata.'),
 ],[
 e('Business CSV contents','Exactly the selected PAID_SALES page from F-PAID: document 101 payable 22800, document 102 payable 13680; respective independent component allocations retained. No page/branch total invented.'),
 e('Displayed source/progress meaning','Current local document page; exported page is a fresh read, not a promise to preserve the earlier displayed cut. Exported cut/time are visible/retained; final success says verified local completion attested by this client, not master-certified delivery.'),
 e('Saved file versus audit','One selected local file, no overwrite/open/upload, genuine durable receipt, audit REQUESTED revision0 then CLIENT_ATTESTED_PUBLISHED revision1 with same identities. On success file bytes and SHA-256 match its receipt and submitted metadata.'),
 e('UI/command participation','Actual app actions reach actual authenticated master and native chooser/writer; in-memory encoded bytes alone never produce saved status.'),
 ],layers=('L4','L6'),platform='NATIVE_DESKTOP_AND_ANDROID',deps=('D-CSV','D-NATIVE','D-METRICS','D-UI'),source_sections=PUB)

case(2,'Production integration: audit, retained result and local outbox commit atomically',BASES,BASEG,
 ['F-PAID','F-NATIVE-BYTES'],[
 a('SNAPSHOT',{'views':['business ledgers','audit aggregate','operation result','local outbox']},'Capture independently read durable baselines on a fresh connection.'),
 a('STAGE',{'use_case_identities':True},'Durably stage original Begin and Finish identities in the real client journal.'),
 a('BEGIN',{'exportId':'$export','operationId':'$begin','query':query,'nativeReceiptId':'$receipt','destination':'DESKTOP_LOCAL_FILE'},'Dispatch Begin through the actual protected master command transaction.'),
 a('LOOKUP_AUDIT',{'exportId':'$export'},'Read metadata from a fresh authenticated read and independent reopened durable connection.'),
 a('READ_PAGE',query,'Obtain fresh EXPORT data after Begin; retain OUTER branchRevision/observedAt.'),
 a('NATIVE_WRITE',{'source':'actual encoded EXPORT page','receipt':'$receipt'},'Use production native durable IO, not a boolean file-success stub.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'genuine native observation'},'Dispatch Finish; then dispose/reopen runtime and inspect durable evidence again.'),
 ],[
 e('Begin durable view',{'logical_revision':0,'stage':'REQUESTED','file':None,'original_actor':'actor_A','query':query,'native_receipt':'$receipt','publication_meaning':'NOT REPORTED; does not prove file absence'}),
 e('Finish durable view',{'logical_revision':1,'stage':'CLIENT_ATTESTED_PUBLISHED','original_operation':'$begin','latest_operation':'$finish1','retained_source_operation_count':2}),
 e('Atomic evidence','For each accepted mutation: aggregate, original operation result, audit and local outbox appear together after durable commit; none of the corresponding success replies precedes durable commit. Unique export identity survives a fresh connection and process restart.'),
 e('Business deltas','All F-PAID amounts/documents remain exactly unchanged; global branch revision advances once per accepted audit mutation, not once per retry or read.'),
 ],deps=('D-NATIVE','D-CSV','D-PERSISTENCE','D-ERRORS'),source_sections=PUB)

case(3,'Production read/export of each of the five current sections', ['TAX-09','CFG-06','CASH-03','PAY-02','RET-04','CASH-11'],
 ['Q-DB-04','Q-SEC-06','Q-SEC-08'],['F-CASH','F-COLLECTION','F-PAID','F-RETURN','F-SAFE'],[
 a('READ_PAGE',{'section':'CASH_SESSIONS','after':None,'limit':5,'delivery':'EXPORT','fixture':'F-CASH'},'Reset to F-CASH and read actual cash-session page.'),
 a('READ_PAGE',{'section':'COLLECTIONS','after':None,'limit':5,'delivery':'EXPORT','fixture':'F-COLLECTION'},'Reset independently and read actual collection page.'),
 a('READ_PAGE',{'section':'PAID_SALES','after':None,'limit':5,'delivery':'EXPORT','fixture':'F-PAID'},'Reset independently and read actual paid-document page.'),
 a('READ_PAGE',{'section':'ACCEPTED_RETURNS','after':None,'limit':5,'delivery':'EXPORT','fixture':'F-RETURN'},'Reset independently and read accepted-return page.'),
 a('READ_PAGE',{'section':'SAFE_TRANSFERS','after':None,'limit':5,'delivery':'EXPORT','fixture':'F-SAFE'},'Reset independently and read custody-transfer page.'),
 a('ENCODE',{'each':'five captured EXPORT pages','outer_metadata':'each actual read cut/time'},'Encode each actual EXPORT page with the production encoder, independently parse exported records.'),
 ],[
 e('Exact independent financial expectations',{'CASH_SESSIONS':'F-CASH.expected_open_row_minor','COLLECTIONS':'F-COLLECTION.expected','PAID_SALES':'F-PAID.documents[].expected_minor','ACCEPTED_RETURNS':'F-RETURN.expected_minor','SAFE_TRANSFERS':'F-SAFE.before_ack'}),
 e('Source isolation','Each returned page matches its selected section/delivery/after; unrelated section data are absent. No whole-report aggregate inferred by summing arbitrary page data.'),
 e('Export minor units','Exact integer minor-unit values survive UTF-8 CSV round trip; no locale decimal parser, floating tolerance, second discount or extra tax.'),
 ],deps=('D-METRICS','D-CSV','D-PROVISION'),source_sections=PUB+(('OPS','§4.2; §10'),))

auth_actions=[]
for grant in ['G11','G10','G01','G00','G_DENY']:
 auth_actions += [
  a('ACTIVATE_LOCAL_POLICY',{'grant_fixture':grant},'Install the explicitly prepared current local policy through the real authorized local activation boundary.'),
  a('READ_PAGE',dict(query,delivery='VIEW'),'Invoke direct VIEW, bypassing menus but not authentication.'),
  a('BEGIN',{'operationId':uid('grant/'+grant+'/begin'),'exportId':uid('grant/'+grant+'/export'),'nativeReceiptId':uid('grant/'+grant+'/receipt'),'query':query,'destination':'DESKTOP_LOCAL_FILE'},'Invoke metadata-only Begin with a fresh synthetic identity for this grant row.'),
  a('READ_PAGE',query,'Invoke direct fresh EXPORT data read independently of the Begin result.'),
 ]
case(4,'Separate current PERFORM/VIEW and EXPORT grants: complete truth table',['CFG-03','CFG-05','CFG-06'],
 ['Q-SEC-05','Q-SEC-06','Q-SEC-08'],['F-PAID'],auth_actions,[
 e('G11',{'VIEW':'page allowed','Begin':'REQUESTED revision0; metadata only','EXPORT_read':'page allowed'}),
 e('G10',{'VIEW':'page allowed','Begin':'denied','EXPORT_read':'denied'}),
 e('G01',{'VIEW':'denied','Begin':'REQUESTED revision0; metadata only','EXPORT_read':'denied'}),
 e('G00',{'VIEW':'denied','Begin':'denied','EXPORT_read':'denied'}),
 e('G_DENY',{'VIEW':'page allowed','Begin':'denied; explicit EXPORT deny wins','EXPORT_read':'denied'}),
 e('Every denied data path','No serialized row, fake zero document, monetary field, native disclosure or new business effect. A G01 Begin never upgrades PERFORM; no export UI may turn audit metadata into report data.'),
 ],deps=('D-POLICY','D-ERRORS'),source_sections=PUB+(('POLICY','§§1,2'),('CLARIFICATION','VIEW means PERFORM; EXPORT read requires both')))

case(5,'Actor/tenant/admission matrix: direct Begin, Finish and metadata lookup',
 ['OWN-01','OWN-02','TAX-07','CFG-03','CFG-06'],['Q-SEC-01','Q-SEC-03','Q-SEC-04','Q-SEC-09'],['F-LEAK'],[
 a('BEGIN',{'actor':'actor_A','exportId':'$export','operationId':'$begin','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Create one authorized REQUESTED export for original actor_A.'),
 *[a('ATTEMPT_BOUNDARIES',{'principal':p,'exportId':'$export','procedures':['Begin fresh ID','Finish original ID','metadata lookup','operation-result lookup','fresh EXPORT read']},'Invoke each named boundary with this independently provisioned principal, not only disabled UI.') for p in ['unauthenticated','admitted_device_without_human','unadmitted_device','retired_device','actor_B_same_branch_G11','same_human_branch_B','food_company_actor','other_org_actor','central_head_without_branch_session']],
 ],[
 e('Admission/session/tenant failures','No protected page or actor_A audit/operation data; no cross-branch/cross-company/organization effects. Central company-head status alone is not branch authentication.'),
 e('Other same-branch actor with G11','May read the branch page if independently granted and may Begin a distinct own export. Cannot Finish or discover actor_A export through metadata/result lookup, and cannot inherit its native receipt.'),
 e('Existing actor_A aggregate','One REQUESTED revision0 export and original actor_A operation remain intact. Another actor does not relabel it.'),
 e('Error privacy','Wrong-owner metadata lookup is non-disclosing; safe typed denial or indistinguishable NotFound per D-ERRORS, never actor/amount/path details.'),
 ],deps=('D-ERRORS','D-PROVISION'),source_sections=PUB+(('POLICY','§§1,2'),))

case(6,'NEW Finish/dedicated export-ID READ require original actor/current EXPORT; historical replay is separate', ['CFG-05','CFG-06','OWN-02','UX-06'],
 ['Q-SEC-03','Q-SEC-04','Q-SEC-06'],['F-PAID'],[
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Begin under G11 actor_A.'),
 a('ACTIVATE_LOCAL_POLICY',{'actor':'actor_A','grant_fixture':'G01'},'Remove PERFORM but retain EXPORT, without changing actor identity.'),
 a('LOOKUP_AUDIT',{'exportId':'$export'},'Read only audit metadata as actor_A with current EXPORT.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CANCELLED_BEFORE_PUBLICATION','file':None},'Report genuine before-publication cancellation; no data read or native file exists.'),
 a('ACTIVATE_LOCAL_POLICY',{'actor':'actor_A','grant_fixture':'G00'},'Remove EXPORT as well.'),
 a('ATTEMPT_BOUNDARIES',{'principal':'actor_A_G00','exportId':'$export','procedures':['metadata lookup','exact Finish retry','fresh Finish']},'Attempt audit access after current grant removal.'),
 ],[
 e('EXPORT without PERFORM on audit','Metadata lookup and cancellation Finish are authorized for original actor; REQUESTED revision0 -> CANCELLED_BEFORE_PUBLICATION revision1. This grants zero report rows.'),
 e('After EXPORT removal','Dedicated export-ID READ and NEW Finish denied, no new revision/file. As CURRENT enabled original actor without explicit recovery denial, exact replay of already-recorded $finish1 returns its original CANCELLED revision1 immutable metadata acknowledgement despite ordinary G00 action grants; no rows/paths/native capability or fresh publication authority. v1.1 amendment resolves the previously OPEN recovery interpretation.'),
 e('Protected recovery record','Original operations/receipt survive denial; revocation is not deletion or transfer of the unresolved identity.'),
 ],deps=('D-POLICY','D-RECOVERY-AUTH','D-ERRORS'),source_sections=PUB)

case(7,'Export audit has no manager-approval or actor-spoofing bypass', ['CFG-02','CFG-03','CFG-04','CFG-06','OWN-02'],
 ['Q-SEC-05','Q-SEC-07'],['F-LEAK'],[
 a('ACTIVATE_LOCAL_POLICY',{'actor':'actor_A','grant_fixture':'G10'},'Give VIEW only; prepare a manager with its own EXPORT grant.'),
 a('MALFORMED_REQUEST',{'procedure':'sales.branch-report-export/v1','base':'valid Begin','additional_claims':{'actorId':'manager','companyId':'company_food','approval':'manager approval for unrelated action','roles':['EXPORT']}},'Try untrusted identity/approval claims through the actual boundary.'),
 a('SESSION_CHANGE',{'to':'actor_B_same_branch_G11'},'Switch to another authorized actor and attempt to adopt actor_A pending receipt/export identity.'),
 a('FINISH',{'exportId':'actor_A_export','operationId':'$finish1','expectedRevision':0,'nativeReceiptId':'actor_A_receipt','outcome':'CANCELLED_BEFORE_PUBLICATION'},'Try cross-actor completion with a purported manager approval.'),
 ],[
 e('Grant enforcement','No Begin for G10, no data EXPORT, no delegated approval route. Extra claims are rejected or ignored for authority; authenticated identity remains the only actor/tenant source.'),
 e('Ownership integrity','No actor_A export is adopted, rewritten or exposed by actor_B or a manager approval.'),
 ],deps=('D-ENCODING','D-ERRORS'),source_sections=PUB+(('POLICY','§1'),))

case(8,'Metadata read projection is bounded, private and never a file authorization', ['CFG-06','TAX-07','OWN-02'],
 ['Q-SEC-07','Q-SEC-08'],['F-LEAK','F-PAID'],[
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Begin a synthetic export whose upstream source has every F-LEAK sentinel.'),
 a('LOOKUP_AUDIT',{'exportId':'$export'},'Read the exact authorized metadata response and inspect its serialized fields/bytes.'),
 a('LOOKUP_AUDIT',{'exportId':'$other_export'},'Look up a genuinely absent export under the same actor.'),
 a('UI_RECOVERY',{'input':'REQUESTED metadata without completed native receipt'},'Open recovery; offer no inferred publication or proof of file absence.'),
 ],[
 e('Recorded(view) allowed fields','Only export/owner/query, receipt/destination kind, logical audit revision/stage, original/latest operations/timestamps and optional client-reported file metadata; no filesystem path/URI, credentials, monetary rows, costs, staff/customer/private data.'),
 e('Metadata size','Read request <=1024 bytes; stored read/result <=16384 bytes; no unbounded export history/list is exposed.'),
 e('Absent export','NotFound; creates no audit/file and does not turn an earlier uncertain original operation into a new export.'),
 e('Recovery interpretation','REQUESTED means publication NOT REPORTED, not file absent; lookup never authorizes disclosure, auto-publishing, opening or copying a file.'),
 ],deps=('D-METRICS','D-ENCODING','D-UI'),source_sections=PUB)

case(9,'Permission activation between Begin and fresh read blocks disclosure', ['CFG-05','CFG-06','UX-06'],
 ['Q-SEC-06','Q-RES-01'],['F-PAID'],[
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Commit Begin under G11.'),
 a('BARRIER',{'at':'after durable Begin, before fresh EXPORT transaction'},'Hold the export workflow at this observable boundary.'),
 a('ACTIVATE_LOCAL_POLICY',{'actor':'actor_A','grant_fixture':'G01'},'Atomically revoke PERFORM; retain EXPORT so cancellation can be acknowledged.'),
 a('READ_PAGE',query,'Release and request actual fresh EXPORT read with the same session.'),
 a('UI_RECOVERY',{'action':'explicit cancel before any publication'},'Cancel the unavailable export without fabricating file completion.'),
 ],[
 e('Fresh read','Denied under current activated policy despite earlier G11 Begin; zero report rows or delivered bytes.'),
 e('Audit','Begin remains REQUESTED until genuine cancellation Finish; then revision1 CANCELLED_BEFORE_PUBLICATION using original identities. Never PUBLISHED.'),
 e('Cached displayed page','Sensitive cached view revoked on activation; earlier displayed bytes cannot substitute for a fresh EXPORT read.'),
 ],deps=('D-POLICY','D-UI','D-NATIVE'),faults=({'barrier':'RXF-009.A02','release_after':'RXF-009.A03','fault':'local PERFORM revocation before read transaction'},),source_sections=PUB)

case(10,'Already saved file with revoked/denied Finish remains saved locally, audit pending', ['CFG-05','CFG-06','REL-04','UX-06'],
 BASEG+['Q-UX-04'],['F-PAID','F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_COMPLETE',{'query':query,'identities':'case original identities','stop':'after verified local file and durable receipt; before Finish dispatch'},'Execute the real app sequence through local native completion.'),
 a('ACTIVATE_LOCAL_POLICY',{'actor':'actor_A','grant_fixture':'G10'},'Revoke EXPORT immediately before Finish, leaving PERFORM.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'original verified metadata'},'Submit with the original identity under revoked EXPORT.'),
 a('RESTART',{'process':'client','reauthenticate':'actor_A as locally permitted'},'Restart and inspect protected receipt plus selected local file without republishing.'),
 ],[
 e('Finish denial','No accepted Finish; audit remains REQUESTED revision0, original pending Finish identity retained protected. Denial does not erase native completion.'),
 e('UI meaning','Saved locally; audit acknowledgement pending. Never says no file saved, permission revocation recalled bytes, fully acknowledged success, or recommends a new export as retry.'),
 e('Durable native evidence','Exactly one unchanged selected file remains; SHA-256/byte count/source cut match the original receipt. No automatic open/delete/recreate/upload on restart.'),
 ],layers=('L2','L3','L4','L5','L6'),platform='NATIVE_DESKTOP_AND_ANDROID',deps=('D-NATIVE','D-CSV','D-POLICY','D-UI'),faults=({'at':'native completion before Finish','event':'revoke EXPORT'},),source_sections=PUB+(('POLICY','§2 already delivered export cannot be recalled by role'),))

case(11,'Master permission/read transaction race has one permitted serial order', ['CFG-05','CFG-06'],
 ['Q-SEC-06','Q-RES-01','Q-DB-03'],['F-PAID'],[
 a('RACE',{'schedule_id':'READ_AFTER_REVOKE','first':'atomic local PERFORM revocation commit','second':'fresh EXPORT read transaction'},'Execute this exact order after Begin.'),
 a('RESET',{'fixture':'F-PAID','grant':'G11'},'Reset independently, not by undoing a committed operation.'),
 a('RACE',{'schedule_id':'READ_BEFORE_REVOKE','first':'fresh EXPORT read completes under G11','second':'atomic local PERFORM revocation commit','native_disclosure':'hold until local revocation is observed'},'Execute the converse order using barriers.'),
 ],[
 e('READ_AFTER_REVOKE','Read denied; no rows and no disclosure.'),
 e('READ_BEFORE_REVOKE','Read may validly return its pre-activation page because both grants were current in its transaction. Once current native owner/session state observes revocation, no new disclosure using that stale capability.'),
 e('Limit of guarantee','Do not assert impossible atomic fencing of a remote role change against OS file IO; record exact commit/observation/disclosure order. A file already delivered before observed revocation cannot be recalled.'),
 ],deps=('D-POLICY','D-NATIVE'),faults=({'schedules':['READ_AFTER_REVOKE','READ_BEFORE_REVOKE'],'coordination':'explicit transaction and pre-disclosure barriers; no sleeps'},),source_sections=PUB)

case(12,'Account/session switch between read and native disclosure preserves original actor', ['OWN-02','CASH-06','UX-06','UX-07'],
 ['Q-SEC-04','Q-NAV-07','Q-DI-02'],['F-PAID','F-LEAK'],[
 a('RUN_TO_PRIVATE_SPOOL',{'query':query,'stop':'fresh EXPORT encoded into protected private spool, no disclosure'},'Start actor_A export and stop before native current-owner check.'),
 a('SESSION_CHANGE',{'to':'actor_B_same_branch_G11','same_device':True},'Log out A; log in B on the same admitted device.'),
 a('RELEASE_CALLBACK',{'callback':'old actor_A native completion/publication callback'},'Deliver the stale callback and tap B report Export once.'),
 a('UI_RECOVERY',{'as':'actor_B','request':'actor_A pending export'},'Try to inspect/complete the old pending operation.'),
 ],[
 e('Stale callback','No disclosure from A spool, no automatic Finish claiming PUBLISHED, no private A frame/rows to B; stale completion cannot attach to B new screen or session.'),
 e('Pending identity','A pending identities remain protected and original actor unchanged. B explicit new export, if independently permitted, has new identities and cannot reuse A receipt.'),
 e('Cash/backend','Human logout does not close drawer or stop master backend. No export creates/changes cash custody.'),
 ],layers=('L2','L3','L4','L5'),deps=('D-NATIVE','D-UI','D-RECOVERY-AUTH'),source_sections=PUB+(('POLICY','§8'),))

case(13,'Connection/master lifetime replacement after read is not transferable permission', ['REL-03','REL-04','CFG-06','UX-06'],
 ['Q-RES-04','Q-SEC-01','Q-SEC-09'],['F-PAID'],[
 a('RUN_TO_PRIVATE_SPOOL',{'query':query,'stop':'before disclosure','connection':'incarnation C1'},'Acquire genuine page under one current master/connection instance.'),
 a('CONNECTION_CHANGE',{'from':'C1','to':'C2','same_actor':True,'same_branch':True},'Disconnect C1 and establish a fresh authenticated connection C2; do not imply automatic authority transfer.'),
 a('RELEASE_CALLBACK',{'callback':'old C1 native publish continuation'},'Attempt to continue the old callback after reconnection.'),
 a('UI_RECOVERY',{'action':'inspect original pending export; no automatic republish'},'Recover using current authenticated lookup and original protected receipt.'),
 ],[
 e('Old capability','C1 captured capability cannot be used after its lifetime ends, even if actor UUID is unchanged. No automatic disclosure from a reused read or current C2 grant alone.'),
 e('Unknown recovery','Retain original operation/receipt. Fresh login/connection may inspect permitted metadata, but source regeneration/automatic new export is not normal failure recovery.'),
 ],deps=('D-NATIVE','D-UI','D-RECOVERY-AUTH'),networks=('N2','N3'),source_sections=PUB)

case(14,'Lock, expiry, local account disable and lost master at pre-disclosure boundary', ['CFG-05','REL-03','REL-07','UX-06'],
 ['Q-SEC-03','Q-SEC-06','Q-NAV-07','Q-RES-04'],['F-PAID'],[
 *[a('FAULT_VARIANT',{'reset_each':True,'run_to':'after fresh EXPORT/private spool, before native current-owner check','event':event,'identities':'stable original per independently reset variant'},'Run this explicit fault schedule through the actual boundary, then release the old continuation.') for event in ['manual screen lock','session expires','local account disabled','master connection lost']],
 ],[
 e('All four variants','No fabricated native success/disclosure from stale interactive state; no automatic reopen/send/upload. Private staged bytes/receipt remain protected; UI gives truthful unavailable/cancelled/unknown distinction from actual native observation.'),
 e('Recovery','Reauthentication cannot automatically resume publication. If no publication has conclusively occurred, a genuine cancellation may be reported by currently authorized original actor; missing access leaves audit acknowledgement pending, not retagged.'),
 ],layers=('L2','L3','L4','L5','L6'),deps=('D-NATIVE','D-UI','D-RECOVERY-AUTH'),networks=('N2','N3','N5'),source_sections=PUB)

case(15,'Chooser cancellation is not an export and has no durable command/file effect', ['CFG-06','UX-05','UX-06'],
 ['Q-UX-03','Q-NAV-04','Q-SEC-08'],['F-PAID','F-NATIVE-BYTES'],[
 a('SNAPSHOT',{'views':['export aggregates','operation results','local outbox','local selected directory']},'Capture baseline after report VIEW.'),
 a('UI_CHOOSE',{'action':'open explicit local file chooser then cancel'},'Cancel chooser using its native Cancel control.'),
 a('RESTART',{'process':'client'},'Restart app and inspect pending UI/receipts without authorizing any new export.'),
 ],[
 e('No export','Zero Begin dispatches, zero new export aggregates, zero published/native files, zero export outbox. VIEW may have occurred; no additional protected EXPORT read needed to cancel chooser.'),
 e('User-facing result','Cancelled before export; no Saved/Published claim and no pending export that auto-runs on restart.'),
 ],layers=('L4','L6'),platform='NATIVE_DESKTOP_AND_ANDROID',deps=('D-NATIVE','D-UI'),source_sections=PUB)

case(16,'Explicit local destination only; raw path/URI/cloud substitutes cannot publish', ['CFG-06','TAX-07','UX-05'],
 ['Q-SEC-07','Q-SEC-08','Q-UX-03'],['F-PAID','F-NATIVE-BYTES'],[
 a('UI_CHOOSE',{'attempted_destination':'cloud/non-local provider','provider_network':'disabled; do not connect'},'Attempt selection of an unsupported cloud/provider destination in the actual chooser.'),
 a('MALFORMED_REQUEST',{'procedure':'sales.branch-report-export/v1','destination_values':['file:///tmp/guessed.csv','content://untrusted/document/1','CLOUD_UPLOAD','UNKNOWN_DESTINATION'],'base':'otherwise valid Begin'},'Attempt direct destination values outside the two published kinds, independently reset for each.'),
 a('UI_CHOOSE',{'action':'do not choose any location; tap unrelated controls/Back'},'Verify no silently guessed local directory or automatic fallback.'),
 ],[
 e('Destination restriction','No cloud upload/provider network request or unknown destination publication. Audit accepts destination kind only, not raw paths/URIs. Unsupported capability is unavailable with an actionable explanation.'),
 e('No leakage','Selected/raw path or provider credential never enters master audit, logs, errors or report metadata. Rejected selections produce no new audit export or delivered file.'),
 ],layers=('L2','L3','L4','L6'),deps=('D-NATIVE','D-ENCODING','D-ERRORS','D-UI'),source_sections=PUB)

case(17,'No overwrite: existing destination and create race preserve sentinel bytes', ['CFG-06','REL-10','UX-06'],
 ['Q-DB-06','Q-RES-01','Q-SEC-08'],['F-PAID','F-NATIVE-BYTES'],[
 a('NATIVE_PREPARE',{'destination':'F-NATIVE-BYTES.native_destination_fixture','existing_name':'already-exists.csv','existing_bytes':'QA_DO_NOT_OVERWRITE\n'},'Create only the synthetic test sentinel in the selected local container.'),
 a('UI_CHOOSE',{'file_name':'already-exists.csv'},'Attempt export to this existing destination, including any native Replace affordance.'),
 a('RESET',{'fixture':'F-PAID','native':'new empty local container'},'Reset for the distinct race variant.'),
 a('RACE',{'schedule_id':'NAME_CREATED_BEFORE_CREATE_EXCLUSIVE','first':'user selects absent name','second':'independent test process creates same sentinel name','third':'native create/publish attempts'},'Place a deterministic barrier immediately before actual native create.'),
 ],[
 e('Both variants','Original sentinel SHA-256 remains F-NATIVE-BYTES existing_sha256 byte-for-byte. No replacement, truncation or app-invented overwrite permission; no PUBLISHED outcome for the rejected write.'),
 e('Explicit next action','User must select a genuinely new local destination/action; no automatic alternate-name copy under failure recovery. Audit/receipt status reflects actual cancellation/unavailable/unknown observation, not false saved success.'),
 ],layers=('L2','L4','L5','L6'),platform='NATIVE_DESKTOP_AND_ANDROID',deps=('D-NATIVE','D-UI'),source_sections=PUB)

case(18,'Exact Begin retry retains original outcome without second export/revision', ['REL-04','UX-06','CFG-06'],
 ['Q-RES-02','Q-DB-03'],['F-PAID'],[
 a('STAGE',{'use_case_identities':True},'Stage original semantic command and identity durably.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Commit Begin once; save exact result before simulating lost client receipt.'),
 a('RESTART',{'process':'master and client','reauthenticate':'same original actor'},'Restart real runtime and acquire fresh valid local session.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE','transport_request_id':'new transport-only identity'},'Send identical semantic body under original OperationId.'),
 a('LOOKUP_OPERATION',{'operationId':'$begin'},'Query original result through authenticated recovery.'),
 ],[
 e('Retry result','Same original accepted Begin result, exportId, actor, timestamps and logical revision0; transport/session changes do not change semantic identity.'),
 e('Durable counts','One export, one accepted source operation, one original result/effect set. No new aggregate revision or branch revision for exact retry; local outbox does not enqueue a second export effect.'),
 ],deps=('D-PERSISTENCE','D-RECOVERY-AUTH'),networks=('N2','N4','N5'),source_sections=PUB)

case(19,'Same OperationId with changed semantic body conflicts; no automatic fork', ['REL-04','UX-06','CFG-06'],
 ['Q-RES-02','Q-SEC-07'],['F-PAID'],[
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Commit original Begin.'),
 *[a('RETRY_CHANGED_BODY',{'operationId':'$begin','change':change,'reset_to':'same original Begin for each independent attempt'},'Send this exact changed semantic field under the original operation identity.') for change in [
  {'exportId':'$other_export'},{'nativeReceiptId':'$other_receipt'},{'query.section':'CASH_SESSIONS'},{'query.after':doc(1)},{'query.limit':1},{'destination':'ANDROID_LOCAL_DOCUMENT'},{'kind':'Finish instead of Begin'},
 ]],
 ],[
 e('Every changed body','Conflict/typed rejection, not original success for the changed target. Original REQUESTED revision0 query/destination/receipt/result remains unchanged; no second export, file, result identity rewrite or automatic new OperationId.'),
 e('Identity scope','Changing actor/body to adopt a mutating command is denial/conflict, not a new accepted command. This does not prohibit the separate expressly permissioned/audited historical operation-result recovery route in v1.1, which cannot change attribution. New transport/session credentials for the same original actor are not semantic payload change.'),
 ],deps=('D-ERRORS','D-ENCODING'),source_sections=PUB)

case(20,'Reusing ExportId under another operation cannot begin a second export', ['REL-04','UX-06','CFG-06'],
 ['Q-DB-03','Q-RES-02'],['F-PAID'],[
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Commit original Begin.'),
 a('BEGIN',{'operationId':'$other_begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Attempt same ExportId/body under a distinct OperationId.'),
 a('BEGIN',{'operationId':uid('RXF-020/third_begin'),'exportId':'$export','nativeReceiptId':'$other_receipt','query':dict(query,section='CASH_SESSIONS'),'destination':'ANDROID_LOCAL_DOCUMENT'},'Attempt replacement identity, query and destination under another operation.'),
 a('LOOKUP_AUDIT',{'exportId':'$export'},'Re-read original export on a fresh connection.'),
 ],[
 e('Unique identity','Exactly one export retaining original Begin, actor, receipt, destination and query. No second begin/reinitialization/history expansion; no replacement file or automatic delivery.'),
 e('Outcome envelope','D-ERRORS must freeze whether non-original duplicate returns a duplicate-export rejection or non-mutating existing projection; neither may be interpreted as authorization/new successful Begin.'),
 ],deps=('D-ERRORS','D-PERSISTENCE'),source_sections=PUB)

case(21,'Finish receipt identity and export identity must match the original durable request', ['CFG-06','REL-04','UX-06'],
 ['Q-SEC-07','Q-RES-02'],['F-NATIVE-BYTES'],[
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Create REQUESTED audit.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$other_receipt','outcome':'CANCELLED_BEFORE_PUBLICATION','file':None},'Attempt Finish with a different native receipt.'),
 a('FINISH',{'operationId':'$other_finish','exportId':'$other_export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'PUBLICATION_OUTCOME_UNKNOWN','file':None},'Attempt Finish against a nonexistent different export using the known receipt.'),
 a('LOOKUP_AUDIT',{'exportId':'$export'},'Inspect the original aggregate and operation identities.'),
 ],[
 e('Receipt/export mismatches','Typed rejection; original REQUESTED revision0 and original receipt/query/destination are unchanged. No new or adopted export is created by Finish.'),
 e('Data/files','No report read or file lookup is implied by an attacker supplying receipt/export IDs; no paths or other receipt metadata disclosed.'),
 ],deps=('D-ERRORS',),source_sections=PUB)

case(22,'Lost Begin response recovered before source read or native delivery', ['REL-04','REL-10','UX-06'],
 ['Q-RES-02','Q-DB-03'],['F-PAID'],[
 a('STAGE',{'use_case_identities':True},'Stage identities and Begin body before dispatch.'),
 a('FAULT',{'boundary':'after master Begin commit, before client receives response','effect':'drop response only'},'Allow durable Begin, drop the reply.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Dispatch once under the lost-response schedule.'),
 a('UI_RECOVERY',{'action':'Retry / recover original operation'},'Use normal user recovery without generating new IDs.'),
 a('LOOKUP_OPERATION',{'operationId':'$begin','reauthenticate_if_required':'same original actor'},'Resolve original durable outcome through actual authenticated operation lookup.'),
 a('READ_PAGE',query,'Only after original Begin is recovered, proceed to a fresh EXPORT read if the interactive capability is still valid.'),
 ],[
 e('Before recovery','UI reports uncertain/pending audit request, not no request and not saved file. Zero native publication or premature source export.'),
 e('After recovery','Original REQUESTED revision0/result recovered; one Begin, no new export ID/receipt. Fresh source cut necessarily follows Begin commit, not cached pre-Begin data.'),
 ],deps=('D-RECOVERY-AUTH','D-UI'),networks=('N2','N4'),faults=({'install_at':'RXF-022.A02','drop':'Begin response after commit','continue':'authenticated original operation lookup'},),source_sections=PUB)

case(23,'Begin failure before commit cannot return success or leave partial durable effects', ['REL-04','REL-10','UX-06'],
 ['Q-DB-03','Q-DB-06','Q-RES-02'],['F-PAID'],[
 a('SNAPSHOT',{'views':['audit','result','outbox','business ledgers']},'Capture a fresh durable baseline.'),
 *[a('FAULT_VARIANT',{'reset_each':True,'command':'Begin','identities':'same original per reset variant','boundary':boundary,'fault':'abort/IO failure before durable commit'},'Inject this exact logical write boundary in the actual production transaction; do not substitute an in-memory store.') for boundary in ['after authentication before any write','after export aggregate write before result','after operation result before audit/outbox','after audit/outbox before commit']],
 a('LOOKUP_OPERATION',{'operationId':'original Begin of each variant','new_process':True},'Inspect each independently reset outcome after reopening; retry only the original identity where the result is not recorded.'),
 ],[
 e('Precommit rollback','No accepted export aggregate, successful COMMITTED Begin result or export-effect outbox fragment; no success reply. Redacted failure/security/rejection records are not a successful export effect.'),
 e('Retry','Original identity can resolve a genuine unknown or safely commit once after the injected transient storage fault is removed. It never needs an automatically generated replacement export.'),
 e('Native side effects','Zero native delivery and no claimed saved file; source read waits for durable/recovered Begin.'),
 ],deps=('D-PERSISTENCE','D-FAULTS','D-RECOVERY-AUTH'),networks=('N2','N5'),source_sections=PUB)

case(24,'Master killed after Begin commit, before response: true durable restart recovery', ['REL-04','REL-07','REL-10','UX-06'],
 ['Q-DB-04','Q-RES-02','Q-RES-09'],['F-PAID'],[
 a('FAULT',{'boundary':'durable Begin commit before response','effect':'terminate real master process'},'Install process kill at the logical commit boundary.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Dispatch staged Begin.'),
 a('RESTART',{'process':'master','network':'WAN absent/no standby','fresh_connection':True},'Reopen the still-active same master, not a replacement/fake server.'),
 a('LOOKUP_OPERATION',{'operationId':'$begin','same_original_actor':True},'Authenticate again if required and obtain original result.'),
 a('LOOKUP_AUDIT',{'exportId':'$export'},'Inspect actual persisted audit and local outbox with independent reader.'),
 ],[
 e('Durability','REQUESTED revision0, actor_A, original operation/native receipt/query/destination and complete outbox/effect set survive. Exact retry does not increment revision or create another effect.'),
 e('Truthful uncertainty','No client success was fabricated before commit. Until recovery, missing response never means the export request or file is absent.'),
 e('Role recovery','Same-master role/epoch only if still active; no timeout promotion. Mobile app must actually be reopened where the OS does not restart it.'),
 ],deps=('D-FAULTS','D-PERSISTENCE','D-RECOVERY-AUTH'),networks=('N2','N5'),source_sections=PUB+(('ARCH','§4.1'),))

case(25,'Client termination after Begin but before fresh read retains REQUESTED and original identity', ['REL-04','REL-07','UX-06'],
 ['Q-DB-04','Q-NAV-06','Q-RES-02'],['F-PAID'],[
 a('RUN_TO_AUDIT_BEGIN',{'query':query,'stop':'after recovered durable Begin before EXPORT read'},'Drive actual application through Begin.'),
 a('RESTART',{'process':'client','effect':'terminate then reopen','automatic_login':False},'Kill client without allowing its normal cleanup; reopen at authentication.'),
 a('UI_RECOVERY',{'as':'freshly authenticated original actor','action':'inspect pending export without automatic publication'},'Inspect original pending identity and native journal.'),
 ],[
 e('Recovered state','Audit REQUESTED revision0, original operation/query/receipt survive. No finished/exported file or source-cut metadata invented; before-auth screen reveals no private report.'),
 e('Next action','Recovery is inspection/current authorized lookup, not automatic fresh export, source regeneration or republish. Genuine before-publication cancellation requires evidence, not REQUESTED alone.'),
 ],layers=('L2','L4','L5','L6'),deps=('D-NATIVE','D-UI','D-RECOVERY-AUTH'),networks=('N2','N5'),source_sections=PUB)

case(26,'Client killed with private spool: equal staged bytes are not published-file proof', ['REL-04','REL-07','UX-06'],
 ['Q-DB-04','Q-SEC-08','Q-RES-02'],['F-PAID','F-NATIVE-BYTES'],[
 a('RUN_TO_PRIVATE_SPOOL',{'query':query,'stop':'after protected durable spool/receipt, before destination publication'},'Acquire actual fresh read and stage bytes, without admitting a document to the chosen destination.'),
 a('RESTART',{'process':'client','effect':'hard terminate then reopen'},'Restart with no cleanup callback.'),
 a('UI_RECOVERY',{'action':'inspect receipt and staged bytes','republish_permission':False},'Inspect matching digest private spool; do not move it into a destination.'),
 ],[
 e('Publication proof','Equal complete private spool does not establish delivered native destination or PUBLISHED. No automatic move/copy/regeneration on process restart.'),
 e('Audit','REQUESTED remains NOT REPORTED until a genuine Finish; cannot conclude CANCELLED just from absence of delivered file. If native journal proves cancellation-before-publication, authorized explicit cancellation may report it; otherwise UNKNOWN.'),
 e('Identity/protection','Source cut/time/digest and original identities remain protected; new user receives none of the staged data.'),
 ],layers=('L2','L4','L5','L6'),deps=('D-NATIVE','D-UI'),networks=('N2','N5'),source_sections=PUB+(('CLARIFICATION','Private staging file is not delivery evidence'),))

case(27,'Uncertain native write: REQUESTED/UNKNOWN is not success or inferred absence', ['REL-10','REL-04','UX-06'],
 ['Q-DB-06','Q-RES-02','Q-UX-04'],['F-PAID','F-NATIVE-BYTES'],[
 a('RUN_TO_PRIVATE_SPOOL',{'query':query,'stop':'before actual native publish'},'Prepare genuine source and durable protected receipt.'),
 a('FAULT',{'boundary':'during native destination publication, after possible write but before reliable completion observation','effect':'IO error / lost completion'},'Inject an uncertain native result without reporting whether disclosure occurred.'),
 a('RELEASE_CALLBACK',{'callback':'real native result','outcome':'unknown'},'Let application receive uncertainty and invoke Finish if still authorized.'),
 a('RESTART',{'process':'client'},'Restart and inspect receipt/status without publishing again.'),
 ],[
 e('Observed audit state','With the stated current G11 actor/healthy master and only the scheduled native-uncertainty fault, original Finish UNKNOWN must commit: REQUESTED revision0 -> PUBLICATION_OUTCOME_UNKNOWN revision1 with genuine optional metadata. REQUESTED/pending Finish is allowed only in a separately explicit Finish-denial/storage/transport fault variant, not as a substitute for dispatching this healthy acknowledgement. Neither state proves publication absent or PUBLISHED.'),
 e('UI/native','Specific unknown publication/inspect-recovery action, no success, no automatic new file, no automatic retry write, no claim that cancellation removed a potentially delivered file.'),
 ],layers=('L2','L3','L4','L5','L6'),deps=('D-NATIVE','D-FAULTS','D-UI'),networks=('N2','N5'),source_sections=PUB)

case(28,'Crash after verified native save but before Finish dispatch preserves saved/audit-pending', ['REL-04','REL-07','UX-06','CFG-05'],
 ['Q-DB-04','Q-RES-02','Q-SEC-08'],['F-PAID','F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_COMPLETE',{'query':query,'stop':'durable native completion and receipt, before Finish dispatch'},'Run actual native file delivery.'),
 a('RESTART',{'process':'client','effect':'kill then reopen and reauthenticate original actor'},'Do not deliver normal successful UI callback.'),
 a('READBACK_NATIVE',{'verify':'original selected destination and exact bytes'},'Independently inspect actual file and native receipt.'),
 a('UI_RECOVERY',{'action':'acknowledge original saved file audit using retained Finish identity'},'Recover metadata only, with current EXPORT; do not republish or regenerate the file.'),
 ],[
 e('File/audit before acknowledgement','Exactly one completed existing native file. Audit REQUESTED revision0 is NOT REPORTED, not no file. UI states saved locally; audit acknowledgement pending.'),
 e('Recovery acknowledgement','Original $finish1 with original source cut/time/digest/size produces revision1 CLIENT_ATTESTED_PUBLISHED once if current authorization remains valid. File count/bytes do not change.'),
 ],layers=('L2','L3','L4','L5','L6'),deps=('D-NATIVE','D-UI','D-RECOVERY-AUTH'),networks=('N2','N5'),source_sections=PUB)

case(29,'Finish committed, response lost: recover original terminal result, never redeliver', ['REL-04','REL-10','UX-06'],
 ['Q-DB-03','Q-RES-02'],['F-PAID','F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_COMPLETE',{'query':query,'stop':'before Finish'},'Complete one real native local delivery.'),
 a('FAULT',{'boundary':'after Finish commit before reply','effect':'drop response then terminate master'},'Commit but conceal result from client.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'original verified metadata'},'Dispatch original Finish once.'),
 a('RESTART',{'process':'master and client','reauthenticate':'original actor'},'Restart and recover via actual operation lookup/exact retry.'),
 a('LOOKUP_OPERATION',{'operationId':'$finish1'},'Read the original stored result.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'identical original verified metadata'},'Exact retry retains old expectedRevision/body; do not change it to current revision.'),
 ],[
 e('Terminal recovery','Original PUBLISHED revision1 result and original timestamps retained. Exact operation retry succeeds as original even though an unrelated new Finish expectedRevision0 would be stale.'),
 e('No repeated work','One native delivered file, two accepted aggregate source identities total (Begin+Finish), no second Finish effect/global revision/outbox, no fresh source read or automatic republish.'),
 ],deps=('D-NATIVE','D-PERSISTENCE','D-RECOVERY-AUTH'),networks=('N2','N4','N5'),source_sections=PUB)

case(30,'Finish storage failure does not roll back a genuine delivered file', ['REL-10','REL-04','UX-06'],
 ['Q-DB-03','Q-DB-06','Q-RES-02'],['F-PAID','F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_COMPLETE',{'query':query,'stop':'before Finish'},'Deliver and independently verify one local file/receipt.'),
 a('FAULT',{'boundary':'Finish transaction before commit','effects':['disk full','read-only storage','failed fsync'],'reset_each':True},'Inject each named actual storage failure in independent runs.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'original verified metadata'},'Attempt audit acknowledgement.'),
 a('CLEAR_FAULT',{'keep_original_identifiers':True},'Restore synthetic storage availability and recover/retry original Finish after authorized lookup.'),
 ],[
 e('Failed Finish transaction','No partial revision1/result/outbox; REQUESTED remains durable. File remains saved and receipt retained. No claim of audit completion before commit.'),
 e('UI and recovery','Saved locally; audit acknowledgement pending. Same Finish identity/body resolves once after storage recovers; zero second write/rename/delete and zero source cut rewrite.'),
 ],deps=('D-FAULTS','D-PERSISTENCE','D-NATIVE','D-UI'),networks=('N2','N5'),source_sections=PUB)

case(31,'Genuine cancellation before publication is terminal without pretending missing file is proof', ['UX-06','CFG-06','REL-04'],
 ['Q-NAV-04','Q-RES-02'],['F-PAID'],[
 a('RUN_TO_AUDIT_BEGIN',{'query':query,'stop':'before native publication'},'Commit Begin then preserve a genuine native receipt proving publication has not started.'),
 a('UI_CANCEL',{'before_publication':True,'native_confirmation':'conclusive cancellation journal observation'},'Explicitly cancel before publication, not merely close a dialog after unknown write.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CANCELLED_BEFORE_PUBLICATION','file':None},'Acknowledge the genuine cancellation under current EXPORT.'),
 a('RESTART',{'process':'client and master'},'Reopen and retry the identical Finish after reauthentication.'),
 ],[
 e('Exact state transition','REQUESTED revision0 -> CANCELLED_BEFORE_PUBLICATION revision1, terminal; original actor/receipt retained and same retry returns original result.'),
 e('Negative effects','No delivered native file, no PUBLISHED, no automatic resume/new export on reopening. The oracle uses conclusive native cancellation, not destination absence or REQUESTED alone.'),
 ],layers=('L2','L3','L4','L5'),deps=('D-NATIVE','D-UI'),source_sections=PUB)

case(32,'UNKNOWN without metadata can advance once after independently recovered actual publication', ['REL-04','REL-10','UX-06'],
 ['Q-RES-02','Q-DB-04'],['F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_UNCERTAIN',{'file_fixture':'B-SMALL','actual_schedule':'file delivered completely; completion response lost','query':query},'Produce a real local delivered file whose completion was initially unknown, with durable original receipt.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'PUBLICATION_OUTCOME_UNKNOWN','file':None},'Commit initial UNKNOWN report.'),
 a('RECOVER_NATIVE',{'required':'existing delivered destination, original receipt identities/actor/source cut, B-SMALL byte count and SHA-256','no_write':True},'Independently recover exact completed destination, not just private spool.'),
 a('FINISH',{'operationId':'$finish2','exportId':'$export','expectedRevision':1,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'exact recovered original B-SMALL metadata'},'Report recovered publication under a durably staged continuation identity.'),
 ],[
 e('Exact stages','REQUESTED revision0 -> PUBLICATION_OUTCOME_UNKNOWN revision1 -> CLIENT_ATTESTED_PUBLISHED revision2.'),
 e('Identities and file','Exactly three retained accepted source operations: $begin,$finish1,$finish2. Original source cut/time is retained; one original file, zero regeneration/republish.'),
 e('Attestation semantics','Revision2 PUBLISHED is client attestation of verified local completion, not master certification, a publication lease, or evidence of current third-party possession.'),
 ],deps=('D-NATIVE','D-DIGEST','D-PERSISTENCE'),networks=('N2','N4','N5'),source_sections=PUB+(('CLARIFICATION','Exact recovered delivered destination'),))

case(33,'UNKNOWN with named file metadata recovers only that exact same metadata', ['REL-04','UX-06','CFG-06'],
 ['Q-RES-02','Q-SEC-07'],['F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_UNCERTAIN',{'file_fixture':'B-UNICODE','actual_schedule':'full delivered file; lost completion','query':query},'Retain actual source cut/time and exact UTF-8 bytes in protected receipt.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'PUBLICATION_OUTCOME_UNKNOWN','file':'B-UNICODE metadata'},'Commit UNKNOWN naming file metadata.'),
 a('RECOVER_NATIVE',{'verify':'all immutable receipt/file metadata and actual destination','no_write':True},'Recover exact genuine completed file.'),
 a('FINISH',{'operationId':'$finish2','exportId':'$export','expectedRevision':1,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'byte-for-byte same B-UNICODE metadata'},'Submit only identical metadata as continuation.'),
 ],[
 e('Exact transition','UNKNOWN revision1 -> PUBLISHED revision2, retaining identical sourceBranchRevision, sourceObservedAt, SHA-256 and byteCount from initial UNKNOWN.'),
 e('UTF-8 size','B-UNICODE byte_count, not unicode_codepoint_count, is the retained size. Exact SHA-256 is the independently computed fixture value.'),
 ],deps=('D-NATIVE','D-DIGEST'),source_sections=PUB)

case(34,'Changing any UNKNOWN named metadata fails without rewriting history', ['REL-04','CFG-06','UX-06'],
 ['Q-RES-02','Q-SEC-07'],['F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'sequence':['Begin','Finish UNKNOWN with B-SMALL metadata'],'production_commands_only':True},'Create valid revision1 UNKNOWN using actual durable protocol.'),
 *[a('FINISH_VARIANT',{'reset_each':True,'operationId':uid('RXF-034/'+key),'exportId':'$export','expectedRevision':1,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file_change':{key:value}},'Change exactly this named immutable field; all others remain original.') for key,value in [('sourceBranchRevision','original + 1'),('sourceObservedAt','2026-01-15T10:00:03Z'),('contentDigest','SHA-256 of a one-byte-different blob'),('byteCount','original + 1')]],
 ],[
 e('Every independent attempt','Typed rejection; revision1 UNKNOWN and its exact original file metadata/actor/timestamps/retained two source identities remain unchanged. No additional accepted history or delivered file.'),
 e('No regeneration loophole','A newly generated equal-looking page from a newer source cut is not continuation of the original unknown publication.'),
 ],deps=('D-DIGEST','D-ERRORS'),source_sections=PUB)

case(35,'UNKNOWN cannot become cancellation, repeat/no-op history, or accept stale revision', ['REL-04','UX-06'],
 ['Q-RES-02','Q-SEC-07'],['F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'sequence':['Begin','Finish UNKNOWN without metadata'],'production_commands_only':True},'Create UNKNOWN revision1.'),
 a('NATIVE_PREPARE',{'event':'destination unavailable/missing; do not infer no earlier disclosure'},'Make the actual destination unavailable to recovery without altering the audit.'),
 a('FINISH',{'operationId':uid('RXF-035/cancel'),'exportId':'$export','expectedRevision':1,'nativeReceiptId':'$receipt','outcome':'CANCELLED_BEFORE_PUBLICATION','file':None},'Attempt UNKNOWN -> cancellation merely because destination is missing.'),
 a('FINISH',{'operationId':uid('RXF-035/repeat'),'exportId':'$export','expectedRevision':1,'nativeReceiptId':'$receipt','outcome':'PUBLICATION_OUTCOME_UNKNOWN','file':None},'Attempt repeat UNKNOWN under a distinct operation.'),
 a('FINISH',{'operationId':uid('RXF-035/repeat_with_file'),'exportId':'$export','expectedRevision':1,'nativeReceiptId':'$receipt','outcome':'PUBLICATION_OUTCOME_UNKNOWN','file':'B-SMALL metadata'},'Attempt to expand UNKNOWN metadata/history via another UNKNOWN instead of the single allowed recovered-publication continuation.'),
 a('FINISH',{'operationId':uid('RXF-035/stale'),'exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'B-SMALL metadata'},'Attempt stale expectedRevision0 continuation.'),
 ],[
 e('All invalid/no-op requests','UNKNOWN revision1, original file/null metadata and two accepted retained source operations unchanged. No history expansion or revision rewrite.'),
 e('Missing destination','Missing path/document is not proof that bytes were never delivered. UI remains unknown/recovery required; never claims cancellation or automatic restored copy.'),
 ],deps=('D-NATIVE','D-ERRORS','D-UI'),source_sections=PUB)

case(36,'PUBLISHED and CANCELLED are terminal; exact retry is not a new transition', ['REL-04','UX-06'],
 ['Q-RES-02','Q-SEC-07'],['F-NATIVE-BYTES'],[
 *[a('TERMINAL_VARIANT',{'reset_each':True,'initial':'Begin -> '+initial,'accepted_finish_identity':'$finish1','subsequent_outcomes':['CLIENT_ATTESTED_PUBLISHED','CANCELLED_BEFORE_PUBLICATION','PUBLICATION_OUTCOME_UNKNOWN'],'new_operation_each':True,'expectedRevision':1},'After this terminal state, attempt each explicitly named new Finish outcome and separately exact-retry original Finish.') for initial in ['CLIENT_ATTESTED_PUBLISHED','CANCELLED_BEFORE_PUBLICATION']],
 ],[
 e('New transitions','No terminal state/revision/file metadata changes and no additional accepted source identities, regardless of proposed outcome.'),
 e('Exact original Finish retry','Original stored result/actor/time returned without any new transition, outbox or native delivery. Do not rewrite expectedRevision in a retry body.'),
 e('Explicit new export only','A separately intentional user export requires new export/receipt/operation identities and fresh current grant/read; terminal retry never triggers it automatically.'),
 ],deps=('D-ERRORS','D-RECOVERY-AUTH'),source_sections=PUB)

case(37,'Concurrent Begin deduplication and unique ExportId under deterministic schedules', ['REL-04','UX-06'],
 ['Q-RES-01','Q-RES-02','Q-DB-03'],['F-PAID'],[
 a('RACE',{'schedule_id':'SAME_OPERATION_SIMULTANEOUS','requests':2,'operationIds':['$begin','$begin'],'exportIds':['$export','$export'],'semantic_bodies':'identical','release':'same transaction-entry barrier'},'Send identical Begin concurrently through two real admitted client connections of the same original actor.'),
 a('RESET',{'fixture':'F-PAID'},'Reset independent export identity experiment.'),
 a('RACE',{'schedule_id':'A_BEFORE_B_DIFFERENT_OPERATIONS','first':'$begin commits Begin($export,$receipt)','second':'$other_begin submits same ExportId with $other_receipt'},'Force first commit before second enters the writer transaction.'),
 a('RESET',{'fixture':'F-PAID'},'Reset independent reverse-order experiment.'),
 a('RACE',{'schedule_id':'B_BEFORE_A_DIFFERENT_OPERATIONS','first':'$other_begin commits Begin($export,$other_receipt)','second':'$begin submits same ExportId with $receipt'},'Reverse the exact order.'),
 ],[
 e('SAME_OPERATION_SIMULTANEOUS','One REQUESTED revision0, one accepted operation/effect set; both replies resolve original result.'),
 e('A_BEFORE_B_DIFFERENT_OPERATIONS','One original export/receipt=$receipt/operation=$begin; second never reinitializes or owns another export.'),
 e('B_BEFORE_A_DIFFERENT_OPERATIONS','One original export/receipt=$other_receipt/operation=$other_begin; second never reinitializes or owns another export.'),
 e('Counts','Each independent run creates one accepted Begin effect/REQUESTED revision0; no file IO from Begin. Do not confuse any separately allowed redacted rejection bookkeeping with another accepted export, or infer a global-revision numeric step.'),
 ],deps=('D-FAULTS','D-ERRORS','D-PERSISTENCE'),networks=('N2','N4'),source_sections=PUB)

case(38,'Concurrent Finish at the same expected revision admits one permitted transition', ['REL-04','UX-06'],
 ['Q-RES-01','Q-DB-03','Q-RES-02'],['F-NATIVE-BYTES'],[
 a('RACE',{'reset_each':True,'initial':'REQUESTED revision0','schedule_id':'UNKNOWN_FIRST','first':'$finish1 UNKNOWN(null), expectedRevision0 commits','second':'$other_finish CANCELLED(null), expectedRevision0'},'Use two real same-actor sessions; no physical publication is asserted in this audit-only race.'),
 a('RACE',{'reset_each':True,'initial':'REQUESTED revision0','schedule_id':'CANCEL_FIRST','first':'$other_finish CANCELLED(null), expectedRevision0 commits','second':'$finish1 UNKNOWN(null), expectedRevision0'},'Reverse the exact transaction order.'),
 a('RACE',{'reset_each':True,'initial':'UNKNOWN revision1 + real recovered file','schedule_id':'PUBLISHED_CONTINUATION_DUPLICATE','requests':['$finish2 PUBLISHED expectedRevision1','$finish2 PUBLISHED expectedRevision1'],'body':'identical'},'Race identical authorized recovered-publication continuations.'),
 ],[
 e('UNKNOWN_FIRST','UNKNOWN revision1; cancellation stale/rejected, no expanded history.'),
 e('CANCEL_FIRST','CANCELLED revision1 terminal; UNKNOWN stale/rejected, no expanded history.'),
 e('PUBLISHED_CONTINUATION_DUPLICATE','One PUBLISHED revision2 and exactly three accepted source identities; original continuation result returned to exact duplicates; no second native publication.'),
 ],deps=('D-FAULTS','D-NATIVE','D-PERSISTENCE','D-ERRORS'),networks=('N2','N4'),source_sections=PUB)

case(39,'Two genuinely explicit parallel exports stay independent; duplicate UI intent does not fork', ['UX-05','UX-06','REL-04','CFG-06'],
 ['Q-RES-01','Q-NAV-03','Q-UX-05'],['F-PAID','F-NATIVE-BYTES'],[
 a('UI_PARALLEL',{'intent_one':{'exportId':'$export','receiptId':'$receipt','file_name':'A.csv'},'intent_two':{'exportId':'$other_export','receiptId':'$other_receipt','file_name':'B.csv'},'actions':'two explicit user-confirmed new exports'},'Start two distinct permitted exports with separate local destinations.'),
 a('FAULT',{'boundary':'first export Finish response','effect':'drop only first response'},'Do not alter second export completion.'),
 a('UI_RECOVERY',{'target':'first original operation only'},'Recover first export while the second is already completed.'),
 a('RESET',{'fixture':'F-PAID'},'Reset for duplicate-input intent.'),
 a('UI_PARALLEL',{'actions':'one Export intent receives double tap + key repeat before completion','expected_identity_set_count':1},'Deliver duplicate UI activation events for the same pending intent.'),
 ],[
 e('Two intentional exports','Exactly one file and independent source cut/receipt per intentional export. Lost first acknowledgement cannot finish, replace, relabel or disclose the second; no third automatic export.'),
 e('Duplicate intent','One durable pending identity set and at most one native publication; duplicate taps/recomposed callbacks do not create an independent export or native chooser storm.'),
 ],layers=('L2','L3','L4','L5','L6'),deps=('D-NATIVE','D-UI','D-FAULTS'),networks=('N2','N4'),source_sections=PUB)

case(40,'File bounds and metadata validation use exact bytes, not characters or fabricated success', ['CFG-06','REL-10'],
 ['Q-SEC-07','Q-DB-06'],['F-NATIVE-BYTES'],[
 *[a('FILE_BOUNDARY_VARIANT',{'reset_each':True,'blob':blob,'outcome':'CLIENT_ATTESTED_PUBLISHED','source':'actual native bytes and receipt where valid','expectedRevision':0},'Begin independently and exercise native/file metadata boundary for this exact frozen blob.') for blob in ['B-ONE','B-SMALL','B-UNICODE','B-MAX','B-EMPTY','B-OVER']],
 a('FINISH_VARIANT',{'reset_each':True,'outcome':'CLIENT_ATTESTED_PUBLISHED','file':None},'Attempt required PUBLISHED file metadata omission.'),
 a('FINISH_VARIANT',{'reset_each':True,'outcome':'PUBLICATION_OUTCOME_UNKNOWN','file':None},'Exercise legitimate optional metadata for UNKNOWN.'),
 a('FINISH_VARIANT',{'reset_each':True,'outcome':'CANCELLED_BEFORE_PUBLICATION','file':None},'Exercise legitimate optional metadata for cancellation.'),
 ],[
 e('Positive file range','1..65536 actual CSV bytes are in profile; valid B-ONE/B-SMALL/B-UNICODE/B-MAX native observations may report PUBLISHED with exact independent digest/byte counts. A single field x is byte-boundary input, not a guessed report encoder output.'),
 e('Rejected publication metadata','Zero/65537 byte file or absent PUBLISHED file metadata: no accepted PUBLISHED transition; zero truncated or fabricated complete file. Zero/oversize source is unavailable before publication.'),
 e('Optional metadata','Initial UNKNOWN(null) and CANCELLED(null) are valid exact revision1 transitions when actual native observations support them.'),
 ],deps=('D-NATIVE','D-DIGEST','D-ERRORS'),source_sections=PUB)

case(41,'Fresh after-Begin source cut differs from displayed, audit and journal coordinates', ['TAX-09','REL-04','UX-08'],
 ['Q-DB-03','Q-RES-12','Q-RES-14'],['F-CUT','F-PAGES'],[
 a('UI_REPORT',{'section':'PAID_SALES','after':None,'limit':5,'delivery':'VIEW','clock':'T0','capture_anchor':'R0'},'Display current page and retain initial actual cut R0 as a test input.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE','clock':'T1'},'Commit audit Begin, with no other writer active.'),
 a('SOURCE_COMMAND',{'command':'one actual finalize transaction for a fully prepared/covered order; all prerequisites committed before R0','document_id':'91000000-0000-4000-8000-000000000000','minor':800,'clock':'T2'},'Post a lexicographically earlier paid document through one actual production finalization. Prepare its order/payment prerequisites before capturing R0, not between the scheduled cuts.'),
 a('READ_PAGE',dict(query,clock='T2'),'Read source only now, after Begin and the explicitly scheduled source transaction.'),
 a('NATIVE_WRITE',{'page':'captured new EXPORT page','metadata':'OUTER branchRevision/observedAt only'},'Encode and deliver this exact page with genuine receipt.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'actual source metadata','clock':'T3'},'Finish with logical expectedRevision0, not branchRevision.'),
 ],[
 e('Expected cuts','Capture R_BEGIN after Begin, R_SOURCE at the actual fresh EXPORT read, R_FINISH after Finish. Require R0 < R_BEGIN < R_SOURCE < R_FINISH, audit0 then1, and sourceObservedAt=T2. Exact exported sourceBranchRevision equals R_SOURCE; no global numeric increment assumed from separate epoch/sequence and no displayed R0/audit0/1 substitution.'),
 e('Expected selected IDs',['91000000-0000-4000-8000-000000000000',doc(1),doc(2),doc(3),doc(4)]),
 e('Expected page money minor',[800,100,200,300,400]),
 e('Retained cut','CSV, native receipt and Finish file metadata retain exact captured R_SOURCE/T2 forever; Finish cannot rewrite to R_FINISH. UI labels this fresh page, not a snapshot of the previously displayed five rows.'),
 ],layers=('L2','L3','L4','L5'),deps=('D-PROVISION','D-CSV','D-METRICS','D-NATIVE'),source_sections=PUB)

case(42,'Exact selected query and current interactive capability must bind exported response', ['CFG-06','TAX-07','UX-06'],
 ['Q-SEC-07','Q-SEC-08','Q-NAV-03'],['F-PAGES','F-LEAK'],[
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':{'section':'PAID_SALES','after':doc(2),'limit':2,'delivery':'EXPORT'},'destination':'DESKTOP_LOCAL_FILE'},'Select a bounded second page and Begin with that exact query.'),
 *[a('RESPONSE_FAULT_VARIANT',{'reset_each':True,'after_genuine_read':True,'change':change,'stop_before':'encoding/native disclosure'},'Alter this one public response/context feature in the fault harness after a real source read; this is negative robustness evidence, not a fake positive dependency.') for change in [
  {'section':'ACCEPTED_RETURNS'},{'delivery':'VIEW'},{'after':None},{'rows':'3 rows for selected limit2'},{'outer_branch_revision':'missing'},{'outer_observedAt':'missing'},{'owner_session':'stale interactive instance'},
 ]],
 ],[
 e('Each mismatched response','Refuse export/disclosure; no successful file or PUBLISHED Finish. Exact originally selected section/cursor/delivery/limit and real outer cut/time must bind the page. Do not silently export a fallback or previously displayed page.'),
 e('Recovery/identity','Preserve original Begin/receipt and safe typed error/unknown handling; no automated replacement query/export under new identities.'),
 ],deps=('D-FAULTS','D-METRICS','D-CSV','D-NATIVE'),source_sections=PUB)

page_actions=[]
for section in sections:
 for after in [None,doc(2),doc(4),doc(6),doc(7)]:
  page_actions.append(a('READ_PAGE',{'section':section,'after':after,'limit':2,'delivery':'EXPORT','fixture':'F-PAGES per section'},'Read this explicit scoped keyset page through actual production source readers; no other writes between these read-only pages.'))
case(43,'All five sections paginate by ascending durable ID, not insertion order or totals', ['TAX-09','CFG-06','UX-08'],
 ['Q-DB-07','Q-SEC-07'],['F-PAGES'],page_actions,[
 e('Each section exact rows/cursors','The five explicit reads equal F-PAGES.limit2_pages in order: [1,2]/after2; [3,4]/after4; [5,6]/after6; [7]/null; []/null. Match actual UUIDs and exact i*100 row amounts, not shorthand indices.'),
 e('Byte/count/scoping','Never more than selected limit2; no duplicate/missing IDs under unchanged source cut. Cursor does not authorize other scope or carry permissions.'),
 e('Business interpretation','Current page only; no accumulated grand total, calendar range, fiscal/company completeness or mistaken total from row count.'),
 ],deps=('D-METRICS','D-PROVISION'),source_sections=PUB)

case(44,'Revision change while paging requires explicit restart, including audit-caused changes', ['TAX-09','CFG-05','UX-08'],
 ['Q-DB-07','Q-RES-14','Q-UX-04'],['F-PAGES'],[
 a('UI_REPORT',{'section':'PAID_SALES','after':None,'limit':2,'delivery':'VIEW','capture':'R0'},'Display page IDs1,2 at R0.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Commit an audit-only Begin that advances branch revision without changing paid rows.'),
 a('UI_REPORT',{'action':'Next','after':doc(2),'limit':2},'Attempt next page after the global revision changed.'),
 a('UI_REPORT',{'action':'explicit Reset/Restart'},'User explicitly restarts page scope.'),
 ],[
 e('No silent cross-cut combination','Require explicit restart instead of treating previous page plus newer page as one same-cut report, even when changed revision came only from audit metadata.'),
 e('Restart','Selected section preserved, cursor reset to null, fresh page/cut shown; no automatic accumulated totals.'),
 e('Export relation','Export Begin intentionally changes revision; its subsequent fresh read is valid but labeled a fresh export page, not accidentally treated as stale displayed-cut proof.'),
 ],layers=('L2','L3','L4'),deps=('D-UI','D-METRICS'),source_sections=PUB)

case(45,'Empty and after-last pages retain metadata, not fabricated zero documents', ['TAX-09','CFG-06','UX-08'],
 ['Q-SEC-07','Q-UX-04'],['F-PAGES'],[
 a('READ_PAGE',{'section':'PAID_SALES','after':doc(7),'limit':5,'delivery':'EXPORT'},'Read after the final document in the genuine source.'),
 a('ENCODE',{'page':'captured empty EXPORT page','branchRevision':'actual OUTER','observedAt':'actual OUTER'},'Encode the empty page with its exact metadata.'),
 a('RESET',{'fixture':'empty branch with valid local users/policy, no report documents'},'Use a genuinely empty production source, not a zero-valued fake row.'),
 a('READ_PAGE',query,'Read an empty first page.'),
 ],[
 e('Exact empty response',{'rows':[],'nextAfter':None,'section':'PAID_SALES','delivery':'EXPORT','after':'selected cursor preserved for each run'}),
 e('CSV','Contains section/cut/time/cursor metadata and zero document rows. No fabricated zero paid sale and no implicit all-branch/day total of zero.'),
 ],deps=('D-CSV','D-METRICS'),source_sections=PUB)

case(46,'Immutable paid components: one inclusive tax and explanatory discount only', ['TAX-04','TAX-05','TAX-06','TAX-09','PRC-03'],
 ['Q-DB-02','Q-SEC-08'],['F-PAID'],[
 a('SOURCE_COMMAND',{'fixture':'F-PAID','commands':'actual paid finalization with exact fixture snapshots'},'Create the two immutable synthetic paid documents through actual paths.'),
 a('READ_PAGE',query,'Read current paid-document page.'),
 a('ACTIVATE_LOCAL_POLICY',{'changes':'future prices/tax/discount policy only; preserve old posted records'},'Activate a future catalog/policy version through a locally authorized prepared fixture; no central publication.'),
 a('READ_PAGE',query,'Read/export original paid documents after the change.'),
 ],[
 e('Document101 exact EGP minor values',{'before_discount_payable':22800,'advertised_reduction':0,'posted_payable':22800,'ITEM_NET':20000,'ITEM_TAX':2800,'CHARGE_NET':0,'CHARGE_TAX':0}),
 e('Document102 exact EGP minor values',{'before_discount_payable':14820,'advertised_reduction':1140,'posted_payable':13680,'ITEM_NET':9000,'ITEM_TAX':1260,'CHARGE_NET':3000,'CHARGE_TAX':420}),
 e('No double discount/tax/reprice','Never 12540 for document102, never 24200 for document101; historical posted amounts unchanged by present catalog/tax. Accounting meaning not inferred from current prices.'),
 ],deps=('D-METRICS','D-POLICY','D-PROVISION'),source_sections=PUB+(('OPS','§10'),('POLICY','§§3,4'),))

case(47,'Collections/unknown attempts/COVERED are not paid sales or invented cash', ['PAY-02','PAY-04','PAY-05','PAY-06','TAX-09'],
 ['Q-DB-02','Q-RES-02'],['F-COLLECTION'],[
 a('READ_PAGE',{'section':'COLLECTIONS','after':None,'limit':5,'delivery':'EXPORT'},'Read actual partially collected fulfilled check with unknown external attempt.'),
 a('READ_PAGE',query,'Read PAID_SALES before explicit finalization.'),
 a('SOURCE_COMMAND',{'command':'resolve same unknown external attempt as actual later 200.00 collection','fixture':'F-COLLECTION.covered_extension'},'Record only genuine subsequent collection in its current session.'),
 a('READ_PAGE',{'section':'COLLECTIONS','after':None,'limit':5,'delivery':'EXPORT'},'Read coverage status after collection without sale finalization.'),
 a('READ_PAGE',query,'Read PAID_SALES again before separate explicit finalization.'),
 ],[
 e('Partial exact values','Locked payable30000; actual applied10000 cash10000 external0; remaining20000; unresolved attempts1; zero paid-document rows for this check.'),
 e('Covered exact values','Applied30000 cash10000 external20000; remaining0; unresolved0; COVERED retained as collection state. Still zero paid-document rows until explicit actual finalization.'),
 e('Category conservation','Unknown attempt20000 is not external collected amount. Later incident recovery is not a second sale/stock issue; no extra cash from external tender.'),
 ],deps=('D-METRICS','D-PROVISION'),source_sections=PUB+(('OPS','§§4.2,9'),))

case(48,'Accepted-return liability is distinct from actual refund and today price', ['RET-01','RET-03','RET-04','RET-09','STK-09','TAX-09'],
 ['Q-DB-02','Q-RES-02'],['F-RETURN'],[
 a('SOURCE_COMMAND',{'fixture':'F-RETURN','stop':'accepted return before any actual refund'},'Use original local receipt/remaining entitlement and quarantine returned unit.'),
 a('READ_PAGE',{'section':'ACCEPTED_RETURNS','after':None,'limit':5,'delivery':'EXPORT'},'Read acceptance before actual payout.'),
 a('SOURCE_COMMAND',{'commands':['actual cash refund2000 minor','actual external refund3000 minor'],'original_return':'F-RETURN'},'Record the independently specified actual refunds.'),
 a('READ_PAGE',{'section':'ACCEPTED_RETURNS','after':None,'limit':5,'delivery':'EXPORT'},'Read/export after partial settlement and future price15000.'),
 ],[
 e('Before payout exact values','Accepted11400; applied0; remaining11400; cash0 external0. Approval/acceptance does not claim a physical refund.'),
 e('After payout exact values','Accepted11400; applied5000; remaining6400; cash2000 external3000. Original components ITEM_NET10000 ITEM_TAX1400 CHARGE_NET0 CHARGE_TAX0; not current15000.'),
 e('Negative stock/entitlement effects','Export causes no additional acceptance/refund or entitlement consumption. One returned unit remains quarantined, sellable8, remaining original return entitlement1.'),
 ],deps=('D-METRICS','D-PROVISION'),source_sections=PUB+(('BLUEPRINT','§4.6'),))

case(49,'Cash closing, safe custody and external tenders reconcile separately', ['CASH-03','CASH-04','CASH-05','CASH-07','CASH-10','CASH-11','TAX-09','UX-02'],
 ['Q-DB-02','Q-RES-02','Q-UX-04'],['F-CASH','F-SAFE'],[
 a('READ_PAGE',{'section':'CASH_SESSIONS','after':None,'limit':5,'delivery':'EXPORT','phase':'F-CASH open'},'Read actual cash row before closing disposition.'),
 a('SOURCE_COMMAND',{'command':'F-CASH.closed_cut_extension'},'Close/count and retain float using real cash commands.'),
 a('READ_PAGE',{'section':'CASH_SESSIONS','after':None,'limit':5,'delivery':'EXPORT','phase':'closed immutable cut'},'Read explicit recorded closing fields, then perform a later linked review and reread.'),
 a('RESET',{'fixture':'F-SAFE'},'Reset to independent safe-transfer fixture.'),
 a('READ_PAGE',{'section':'SAFE_TRANSFERS','after':None,'limit':5,'delivery':'EXPORT','phase':'before acknowledgement'},'Read actual transfer300000 with pending acknowledgement1.'),
 a('SOURCE_COMMAND',{'command':'acknowledge original transfer once then retry'},'Record one safe acknowledgement under its original identity.'),
 a('READ_PAGE',{'section':'SAFE_TRANSFERS','after':None,'limit':5,'delivery':'EXPORT','phase':'after acknowledgement'},'Read transfer after acknowledgement.'),
 ],[
 e('Cash exact values','F-CASH.expected_open_row_minor: expected235000; external400000 does not alter drawer; no second40000 change subtraction. Missing closing fields before close remain absent, not fabricated zeros.'),
 e('Immutable recorded close','Closing expected235000, actual236000, variance1000, retained50000, safe delivery186000; later review preserves original values. Variance is not a sale or automatic employee debt.'),
 e('Safe transfer','Amount300000 before/after acknowledgement; pending count1 then0; no second cash departure, new sale, operating expense or card collection. F-SAFE drawer remains100000.'),
 ],layers=('L2','L3','L4'),deps=('D-METRICS','D-PROVISION','D-UI'),source_sections=PUB+(('OPS','§4.2–4.3'),))

case(50,'Export audit has zero stock/money/report-source/configuration side effects', ['TAX-09','CFG-06','CASH-03','RET-04','REL-04'],
 ['Q-DB-03','Q-DB-02','Q-RES-02'],['F-CASH','F-PAID','F-RETURN'],[
 a('SNAPSHOT',{'views':['cash ledgers','paid snapshots','return entitlement/refunds','stock quantities/value','prices','permissions','source claim/companion facts'],'mode':'each fixture independently'},'Capture exact independent fixture values from fresh production read/ledger observations.'),
 a('AUDIT_STATE_MATRIX',{'reset_each':True,'sequences':['Begin -> Cancelled','Begin -> Published with real native receipt','Begin -> Unknown -> recovered Published','duplicate Begin/Finish','rejected mismatched identity']},'Run every listed audit sequence against the actual durable command service.'),
 a('SNAPSHOT',{'same_views':True,'fresh_connection':True},'Independently reread all seeded business facts after each sequence.'),
 ],[
 e('Exact zero export deltas','Every original stock quantity/value, cash amount/custody, sales/collection/refund/entitlement, pricing/grant value and posted report source remains exactly the fixture value. Only authorized audit/result/journal/local outbox metadata changes.'),
 e('Read-only semantics','Export encoding and metadata lookup do not count as sale, tender, safe receipt, refund, stock issue, policy update or fiscal/accounting posting.'),
 ],deps=('D-PERSISTENCE','D-NATIVE','D-PROVISION'),source_sections=PUB)

case(51,'Current bounded profile never serializes sensitive fields, even to an all-granted actor', ['CFG-06','TAX-07','OWN-07'],
 ['Q-SEC-06','Q-SEC-08'],['F-LEAK','F-PAID'],[
 a('SOURCE_COMMAND',{'fixture':'F-LEAK with real otherwise valid source records'},'Seed private staff/contact/reason/reference/cost fields upstream, not in the report projection.'),
 a('READ_PAGE',dict(query,actor='actor_A all relevant branch grants'),'Read real page with high permission; inspect serialized field allowlist before any UI redaction.'),
 a('ENCODE',{'source':'genuine page'},'Inspect CSV fields and bytes independently.'),
 a('ATTEMPT_BOUNDARIES',{'principal':'inventory quantity-only actor','procedures':['direct report query','direct export','guessed paid document ID','alternate registered report route']},'Try to reach hidden costs/export through all actually exposed routes; do not invent endpoints to obtain a pass.'),
 ],[
 e('Closed projection','Only bounded IDs/revisions/related IDs/status/original session business date where applicable/pending count/closed EGP metrics. No staff name, private reason, payer/reference/contact, costs, margins, raw source object or credentials, even when actor can see those in a separate future profile.'),
 e('Low privilege','Quantity viewing does not grant costs or export. No hidden field leaked in reply/errors/CSV/cached view or alternate endpoint.'),
 ],deps=('D-METRICS','D-ROUTES','D-CSV'),source_sections=PUB+(('POLICY','§2'),))

case(52,'Missing/corrupt/mismatched durable source evidence fails unavailable rather than default money', ['TAX-09','REL-10','CFG-06'],
 ['Q-DB-02','Q-DB-06','Q-SEC-07'],['F-PAID','F-RETURN'],[
 *[a('SOURCE_FAULT_VARIANT',{'reset_each':True,'fixture':'valid production source first','fault':fault,'boundary':'real source/claim/companion reader','then':'actual report read'},'Inject this source integrity fault in isolated synthetic persistence or documented fault seam; do not replace positive report service with a fake.') for fault in ['missing required companion','wrong-branch related source','inconsistent source identity/revision','stored invalid currency','source storage unavailable']],
 ],[
 e('Read failure','Normal typed unavailable/denial with no protected partial rows or fabricated default zero document. A report cannot guess a valid total from a broken source link.'),
 e('No hidden repair','Read/export does not mutate or silently repair posted sources, create ledgers, erase disputed evidence or publish a partial file as complete.'),
 ],deps=('D-PERSISTENCE','D-FAULTS','D-ERRORS','D-METRICS'),source_sections=PUB)

case(53,'Local export works without WAN/standby; disconnected client cannot export stale data', ['REL-01','REL-03','UX-04','CFG-05','CFG-06'],
 ['Q-SEC-02','Q-RES-03','Q-RES-04'],['F-PAID'],[
 a('NETWORK',{'WAN':'blocked','central':'not started','standby':'absent','LAN_master':'healthy'},'Start the provisioned actual local runtime with no internet or standby from cold launch.'),
 a('UI_EXPORT',{'query':query,'destination':'explicit supported local file'},'Complete one fresh local export through the healthy actual master.'),
 a('NETWORK',{'client_one_to_master':'partitioned','client_two_to_master':'healthy'},'Partition only the exporting client while preserving another real client.'),
 a('UI_EXPORT',{'query':query,'client':'client_one','input':'previous cached displayed page'},'Try to export cached data without current master read/connection.'),
 a('READ_PAGE',dict(query,client='client_two'),'Check the healthy client still uses the original master.'),
 ],[
 e('N2 local completion','No central/bank/cloud lease needed for authorized fresh page/native local completion. Original operation/result/outbox remain local and durable.'),
 e('Partitioned client','No native disclosure/fake successful export from cached page, no alternate writer/automatic promotion. Preserve pending identities and show waiting for current master.'),
 e('Healthy client','Master remains available; its permitted reads continue, and no central fallback is contacted.'),
 ],layers=('L2','L3','L4','L5','L6'),deps=('D-NATIVE','D-UI','D-TRANSPORT'),networks=('N2','N3'),source_sections=PUB)

case(54,'Actual protected same-device adapter and real P2pKit RPC have identical boundaries', ['REL-01','REL-03','CFG-05','CFG-06','OWN-02'],
 ['Q-SEC-01','Q-SEC-02','Q-DB-04','Q-DI-01'],['F-PAID'],[
 a('BOUNDARY_RUN',{'surface':'protected same-device adapter','cases':['RXF-002','RXF-004','RXF-018','RXF-021','RXF-029'],'fresh_independent_fixture_each':True},'Wire the named frozen assertions to actual production local adapter/runtime/database; no unsupported RPC loopback.'),
 a('BOUNDARY_RUN',{'surface':'real admitted P2pKit encrypted local RPC','cases':['RXF-002','RXF-004','RXF-018','RXF-021','RXF-029'],'fresh_independent_fixture_each':True},'Run exactly the same named inputs/oracles through a real second device/process connection.'),
 ],[
 e('Path evidence','Record actual registered production codec/handler/adapter, auth path, selected production SQLite driver and reopened durable result. Domain-only or mocked transport is not this case.'),
 e('Identical security/durability','All explicitly referenced assertions hold on both paths; admission/session/tenant/current grants and original operation deduplication are not bypassed by in-process execution.'),
 e('Central hold','No isolated central stack is started to satisfy this local qualification. Real future central-dependent variants remain NOT_RUN/HELD.'),
 ],deps=('D-TRANSPORT','D-PERSISTENCE','D-NATIVE'),networks=('N2','N4','N5'),source_sections=PUB+(('QUALITY','§4.3 same-device adapter; Q-SEC-02'),))

case(55,'Android actual LOCAL document chooser, durable receipt and lifecycle', ['REL-07','UX-05','UX-06','CFG-06'],
 ['Q-DB-04','Q-NAV-04','Q-UX-01','Q-UX-03'],['F-PAID','F-NATIVE-BYTES'],[
 a('PLATFORM_NATIVE_RUN',{'platform':'Android phone and tablet','destination':'ANDROID_LOCAL_DOCUMENT','cases':['RXF-001','RXF-015','RXF-017','RXF-026','RXF-028','RXF-029'],'local_only':True},'Run real installed Android chooser/document APIs and durable native receipt. Qualify actual local provider identity rather than trusting display name.'),
 a('PLATFORM_NATIVE_RUN',{'platform':'Android','events':['document permission denial','grant revoked before write','manual lock','background','swipe away','force-stop/reopen','screen rotation'],'cases':['RXF-014','RXF-027','RXF-083']},'Run each explicit OS event on named physical phone/tablet, preserving original identity and truthful availability.'),
 ],[
 e('File proof','Actual selected local document exists with exact CSV bytes/digest/length after reopening; retained URI/capability is protected locally and excluded from master audit/logs. No cloud selection, overwrite, automatic open/send/upload.'),
 e('Lifecycle','Force-stop is not guaranteed background hosting. Current actor/master connection rechecked before disclosure; no stale callback/publication after lock/permission loss. Master notice/idle/foreground-service obligations retain their original scope.'),
 e('Evidence gate','Phone/tablet OS/device/provider permissions and native driver/receipt evidence are mandatory; JVM/desktop/unit evidence does not qualify Android. All variants currently NOT_RUN.'),
 ],layers=('L3','L4','L6'),platform='ANDROID_NATIVE',deps=('D-NATIVE','D-PLATFORMS','D-UI','D-TRANSPORT'),networks=('N2','N3','N5'),source_sections=PUB+(('ARCH','§4.1'),('QUALITY','§14 Android'),))

case(56,'Windows installed desktop file workflow and service/UI separation', ['REL-04','UX-05','UX-06','UX-07','CFG-06'],
 ['Q-DB-04','Q-DB-05','Q-UX-03','Q-DI-02'],['F-PAID','F-NATIVE-BYTES'],[
 a('PLATFORM_NATIVE_RUN',{'platform':'Windows named physical installation','destination':'DESKTOP_LOCAL_FILE','cases':['RXF-001','RXF-015','RXF-017','RXF-028','RXF-029','RXF-065']},'Use actual packaged runtime/native chooser and local filesystem, not a Linux/JVM approximation.'),
 a('PLATFORM_NATIVE_RUN',{'platform':'Windows','events':['UI close','cashier logout','access-denied destination','read-only volume','disk full','service process restart'],'cases':['RXF-010','RXF-012','RXF-030','RXF-083']},'Exercise exact OS failures and independent supervised master continuity.'),
 ],[
 e('Native completion','One newly selected local file, exact bytes retained after process restart, genuine protected durable receipt, correct no-overwrite/access-denied/unknown UI.'),
 e('Host separation','Cashier UI close/logout does not stop branch service or create a second writer. Native old-session continuations do not disclose after logout.'),
 e('Qualification','Named Windows architecture/OS/install/native libraries/firewall and driver evidence required. All variants NOT_RUN; a compile or another OS pass is not qualification.'),
 ],layers=('L3','L4','L6'),platform='WINDOWS_NATIVE',deps=('D-NATIVE','D-PLATFORMS','D-UI'),networks=('N2','N5'),source_sections=PUB+(('QUALITY','§14 Windows'),))

case(57,'macOS installed desktop file workflow, permissions and genuine native receipt', ['REL-04','UX-05','UX-06','CFG-06'],
 ['Q-DB-04','Q-UX-03','Q-DI-02'],['F-PAID','F-NATIVE-BYTES'],[
 a('PLATFORM_NATIVE_RUN',{'platform':'macOS named supported architecture/install','destination':'DESKTOP_LOCAL_FILE','cases':['RXF-001','RXF-015','RXF-017','RXF-026','RXF-028','RXF-065']},'Use actual installed macOS chooser/filesystem authorization and durable native journal.'),
 a('PLATFORM_NATIVE_RUN',{'platform':'macOS','events':['privacy permission denied','location access revoked','UI close/logout','process termination','sleep/lock/reopen'],'cases':['RXF-010','RXF-012','RXF-014','RXF-083']},'Exercise native permission/lifecycle, recording applicable sandbox/entitlement restrictions.'),
 ],[
 e('Actual file/audit','Exact independently read local file and receipt with original actor/source coordinates; no inferred success from private spool or retained audit metadata.'),
 e('Unavailable capability','Permission or native capability failure is actionable unavailable/unknown as observed; no insecure fallback path, automatic open/upload, overwrite or fake save.'),
 e('External distribution','Signing/notarization/app privacy/native library and installed architecture evidence remain NOT_RUN gates; no invented credentials or distribution work.'),
 ],layers=('L3','L4','L6'),platform='MACOS_NATIVE',deps=('D-NATIVE','D-PLATFORMS','D-UI'),networks=('N2','N5'),source_sections=PUB+(('QUALITY','§14 macOS'),))

case(58,'iPhone local export and master/client obligations remain required outside current destination profile', ['REL-07','UX-05','UX-06','CFG-06'],
 ['Q-NAV-10','Q-NAV-11','Q-UX-03','Q-DB-04'],['F-PAID','F-NATIVE-BYTES'],[
 a('REQUIRED_PLATFORM_GATE',{'platform':'physical iPhone','roles':['client with true native local delivery','master serving permitted desktop/Android clients'],'destination':'new behavior-only local native source/destination profile required'},'Retain both product roles. Do not map iPhone to ANDROID_LOCAL_DOCUMENT or invent a filesystem grant.'),
 a('PLATFORM_NATIVE_RUN',{'platform':'physical iPhone','cases':['RXF-001','RXF-010','RXF-014','RXF-017','RXF-028','RXF-064','RXF-065','RXF-066'],'execute_after':'separately frozen iPhone native public contract'},'Require actual Files/local destination controls, same-owner check, durable receipt and device/gesture/lifecycle evidence.'),
 ],[
 e('Requirement not dropped','The bounded v1 desktop/Android profile is not completion of iPhone export or master support. Without qualified native capability UI remains unavailable and this required gate stays NOT_RUN, not PASS/NOT_APPLICABLE.'),
 e('Native safety','Future supported local iPhone destination must satisfy all named frozen identity, no overwrite/upload/auto-open, permission/session/lost-response and actual file readback assertions; exact public binding needs a new version before execution.'),
 e('Master lifecycle','Active-app hosting notice/idle policy, manual lock/background/termination truthfulness and same-master reopen; physical iPhone evidence, not simulator-only.'),
 ],layers=('L3','L4','L6'),platform='IPHONE_REQUIRED_EXTERNAL_GATE',deps=('D-IOS-PROFILE','D-PLATFORMS','D-UI','D-TRANSPORT'),networks=('N2','N3','N5'),source_sections=PUB+(('ARCH','§4.1'),('QUALITY','§§4.3,14 iPhone'),))

case(59,'iPad native export, multitasking and accessibility are separate mandatory gates', ['REL-07','UX-05','UX-06','CFG-06'],
 ['Q-NAV-10','Q-NAV-11','Q-UX-02','Q-UX-03','Q-DB-04'],['F-PAID','F-NATIVE-BYTES'],[
 a('REQUIRED_PLATFORM_GATE',{'platform':'physical iPad','roles':['client with true native local delivery','master serving permitted desktop/Android clients'],'destination':'separately specified required native profile'},'Retain iPad independently from iPhone; no current unsupported-profile waiver.'),
 a('PLATFORM_NATIVE_RUN',{'platform':'physical iPad','events':['compact/expanded','rotation','multitasking/detach','touch/keyboard','VoiceOver','RTL edge gesture','60/120Hz if shipped hardware provides'],'cases':['RXF-001','RXF-010','RXF-014','RXF-017','RXF-028','RXF-064','RXF-065','RXF-066']},'Run on named physical tablet after public native profile and production capability exist.'),
 ],[
 e('Independent qualification','Same file/receipt/actor/permission/unknown safety as other supported local exports; compact/expanded state and native chooser cannot retag or repeat an export. iPhone or simulator evidence never substitutes for iPad.'),
 e('Status','Required NOT_RUN external/native-profile gate, not removed scope or a false saved/unavailable-as-pass claim. Master active-app limitations remain explicit.'),
 ],layers=('L3','L4','L6'),platform='IPAD_REQUIRED_EXTERNAL_GATE',deps=('D-IOS-PROFILE','D-PLATFORMS','D-UI','D-TRANSPORT'),networks=('N2','N3','N5'),source_sections=PUB+(('QUALITY','§§4.3,14 iPad'),))

case(60,'Process kill and actual power/device shutdown are different durability experiments', ['REL-04','REL-07','REL-10'],
 ['Q-DB-04','Q-DB-06','Q-RES-09'],['F-PAID','F-NATIVE-BYTES'],[
 *[a('PHYSICAL_FAULT_GATE',{'reset_each':True,'boundary':boundary,'experiments':['process termination','actual controlled device power/shutdown'],'devices':'each qualified native/master platform with synthetic disposable storage only'},'Record actual OS/filesystem/driver/flush behavior at this exact boundary; no live business hardware/data.') for boundary in ['before Begin durable commit','after Begin durable commit before reply','after native completion before Finish','after Finish durable commit before reply']],
 ],[
 e('Before durable commit','No false successful command; result either absent or conclusively committed if power boundary observation cannot be exact, with retained original identity and explicit uncertainty. Never partial business/audit/effect atomicity.'),
 e('After verified commit','Original metadata/result/actor/outbox recover on a qualified durable filesystem; actual hardware durability limitation is failure/qualification gap, not concealed as a pass.'),
 e('Native delivery uncertainty','Inspect real receipt/destination after recovery. Missing file is not proof no disclosure; preserve UNKNOWN and no auto-republish. Already saved/audit-pending truthfulness remains.'),
 ],layers=('L2','L5','L6'),platform='ALL_REQUIRED_PHYSICAL',deps=('D-PLATFORMS','D-FAULTS','D-NATIVE','D-PERSISTENCE'),networks=('N2','N5'),source_sections=PUB+(('QUALITY','Q-DB-04; §14'),))

case(61,'Supported local backup/restore preserves audit identities without replaying file delivery', ['REL-08','REL-09','REL-04','UX-06'],
 ['Q-DB-09','Q-DB-10','Q-RES-08','Q-RES-09','Q-RES-10','Q-SEC-09'],['F-PAID','F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'exports':['REQUESTED','UNKNOWN with genuine receipt','PUBLISHED with delivered file','CANCELLED'],'production_commands_only':True},'Create four independent audit states with real durable operations/native facts as applicable.'),
 a('LOCAL_BACKUP',{'method':'supported coherent LOCAL snapshot/optional prepared local copy','include':'audit/result/outbox/source cut and protected receipt retention where specified','central':'held'},'Create supported coherent local recovery input; do not copy a live database file blindly.'),
 a('LOCAL_RESTORE',{'target':'same supported branch identity or explicitly authorized delegated replacement','sessions':'fresh; no bearer resurrection','native_destination_copy':'not assumed'},'Restore through actual production recovery, respecting old-master isolation.'),
 a('LOOKUP_OPERATION',{'all_original_identities':True,'same_original_actors_authenticated':True},'Recover original outcomes and audit states; inspect native state independently.'),
 ],[
 e('Coherent covered data','All checkpoint-covered original export/operation/actor/query/destination/source metadata/logical revisions/outboxes preserved; no financial/source replay and no automatic file job dispatch.'),
 e('External file evidence','Restored master audit is not a copied client filesystem. Missing native receipts/destinations remain explicitly unverified; PUBLISHED audit is retained client attestation, not proof the restored device holds that file.'),
 e('Security/gaps','No old tokens/private-device key cloning. Missing unreplicated tail disclosed, no automatic new OperationId or zero-loss promise. Central recovery-provider variants remain HELD/NOT_RUN.'),
 ],deps=('D-RECOVERY','D-NATIVE','D-PERSISTENCE','D-RECOVERY-AUTH'),networks=('N2','N6'),source_sections=PUB+(('QUALITY','Q-DB-09/10; Q-RES-08/09/10'),))

case(62,'Compatible upgrade/migration retains unresolved exports and refuses unsupported downgrade', ['REL-08','REL-04','REL-10','UX-06'],
 ['Q-DB-01','Q-DB-02','Q-DB-08','Q-RES-13'],['F-PAID','F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'exports':['REQUESTED before read','UNKNOWN named metadata','file saved with unacknowledged Finish'],'production_commands_only':True},'Create actual unresolved identities/native evidence at each stage.'),
 a('UPGRADE_GATE',{'paths':['fresh supported schema','documented supported direct/chained upgrade','interrupted migration','unsupported downgrade'],'historical_production_fixtures':'none invented; use only actual supported versions and explicit synthetic harness'},'Run each documented compatibility path after freezing exact revisions; no destructive fallback.'),
 a('UI_RECOVERY',{'action':'reauthenticate original actor, inspect original operation/native receipt'},'Resume recovery, not publication or a rewritten export.'),
 ],[
 e('Compatible upgrade','Original IDs/actors/status/source cut/time/file metadata, posted money and protected unresolved evidence remain exact; no automatic new file, revised history or lost Finish identity.'),
 e('Interrupted/incompatible path','Atomic rollback/complete or safe refusal without reset, data erasure, fake success or token resurrection.'),
 e('Evidence limit','No fabricated legacy production migration pass; unprovided versions/platforms remain NOT_RUN dependencies.'),
 ],deps=('D-RECOVERY','D-PLATFORMS','D-NATIVE','D-PERSISTENCE'),networks=('N2','N5'),source_sections=PUB+(('QUALITY','§7 migration requirements; Q-RES-13'),))

case(63,'Receipt/destination tamper, wrong device and equal-file substitution cannot recover publication', ['OWN-02','REL-09','CFG-06','UX-06'],
 ['Q-SEC-04','Q-SEC-08','Q-DB-10'],['F-NATIVE-BYTES'],[
 *[a('NATIVE_RECOVERY_VARIANT',{'reset_each':True,'initial':'UNKNOWN revision1 with original receipt and source metadata','variation':variation,'attempt':'recover as PUBLISHED without any new write'},'Use this exact native-evidence substitution on isolated synthetic files.') for variation in ['another exportId in receipt','another nativeReceiptId','another original actor','another branch','another original command identity','newer source cut/time','one changed content byte','same bytes but different selected destination','equal private spool without delivered destination','copied receipt from another admitted device without authorized native capability']],
 ],[
 e('All substitutions','No successful recovered-publication claim. Original audit remains UNKNOWN revision1, metadata/identities immutable, zero new file or republish. Actual original file may exist elsewhere; do not claim no prior disclosure.'),
 e('Native proof','Recovery requires original protected receipt binding exact export/receipt/commands/actor/branch/source cut/time/digest/size AND actual completed original destination; content equality alone or arbitrary path existence is insufficient.'),
 ],layers=('L2','L3','L5','L6'),deps=('D-NATIVE','D-RECOVERY'),source_sections=PUB+(('CLARIFICATION','Required native recovery binding/proof'),))

case(64,'Arabic RTL and English LTR: current-page/source-cut/native status meaning preserved', ['UX-05','UX-06','UX-08','TAX-09'],
 ['Q-UX-01','Q-UX-02','Q-NAV-10'],['F-CASH','F-PAID','F-NATIVE-BYTES'],[
 a('UI_LOCALE_RUN',{'locale':'Arabic RTL','fixtures':['F-CASH','F-PAID'],'states':['VIEW current page','fresh export label','chooser','REQUESTED','UNKNOWN','saved locally audit pending','PUBLISHED','denied']},'Inspect actual shared and native labels, table order, mixed-direction UUID/cursor/file names and exact money interpretation.'),
 a('UI_LOCALE_RUN',{'locale':'English LTR','same_states':True},'Run equivalent behavior and compare semantic values, not screenshots alone.'),
 a('UI_LOCALE_RUN',{'event':'runtime Arabic↔English switch with pending export and open native chooser'},'Change language while export is pending; no identity reset or duplicate activation.'),
 ],[
 e('Money/direction','2350.00 expected cash, 10.00 variance, 228.00 and 136.80 paid values remain exact and correctly associated with labels in either numeral presentation. Minor-unit CSV values stay 235000/1000/22800/13680; signs/components are not reversed or reinterpreted.'),
 e('Status/cut meaning','Translations distinguish fresh current page, no whole-report total, export not reported, publication unknown, cancellation-before-publication, and saved locally/audit pending. No fallback untranslated technical exception conceals status.'),
 e('Layout/focus','RTL/LTR visual and accessibility reading order, directional icons, long filename/UUIDs, native prompts and language change preserve selected section/cursor, original actor/operation, no hidden duplicate export.'),
 ],layers=('L4','L6'),platform='ALL_REQUIRED_PHYSICAL',deps=('D-UI','D-PLATFORMS','D-NATIVE','D-IOS-PROFILE'),source_sections=PUB+(('POLICY','§8'),('QUALITY','§12'),))

case(65,'Accessibility/touch/keyboard/native chooser has one authorized export action', ['UX-05','UX-06','CFG-06'],
 ['Q-UX-03','Q-UX-05','Q-NAV-04'],['F-PAID','F-NATIVE-BYTES'],[
 a('UI_ACCESSIBILITY_RUN',{'platforms':['Windows assistive technology','macOS VoiceOver','Android TalkBack','physical iPhone VoiceOver','physical iPad VoiceOver'],'paths':['keyboard only','touch only','screen reader'],'states':['current page','choose local file','cancel','unknown','saved locally audit pending','denied']},'Exercise the actual installed native/share chooser alternatives; qualify supported local destination only.'),
 a('UI_ACCESSIBILITY_RUN',{'events':['large text','high text scaling','focus after chooser closes','key repeat','scanner-as-keyboard suffix','simultaneous touch/key'],'authorization':'G10 then G11'},'Verify no offscreen/ambiguous confirmation or bypass through input method.'),
 ],[
 e('Accessible semantics','Accessible names/roles/status/error announcements identify section/cut/local destination and recovery action. No critical information solely by color; controls reachable, correctly ordered, focus restored without triggering another export.'),
 e('Permissions/side effects','All input modes enforce identical current grants and explicit destination/confirmation; key-repeat/scanner suffix never bypasses denial or creates a second pending identity.'),
 e('Measurements dependency','Actual touch target/text-scaling/contrast/device assistive evidence required; no invented numeric accessibility threshold absent a public profile. D-UI freezes measurable acceptance before execution, remaining NOT_RUN now.'),
 ],layers=('L4','L6'),platform='ALL_REQUIRED_PHYSICAL',deps=('D-UI','D-PLATFORMS','D-NATIVE','D-IOS-PROFILE'),source_sections=PUB+(('QUALITY','Q-UX-03/05'),))

case(66,'Back/Escape/Android predictive Back/iOS gesture cannot duplicate or conceal pending publication', ['UX-05','UX-06','OWN-02'],
 ['Q-NAV-04','Q-NAV-05','Q-NAV-06','Q-NAV-10','Q-NAV-11'],['F-PAID'],[
 a('UI_BACK_MATRIX',{'states':['chooser before selection','Begin response unknown','fresh read/private spool','native publication uncertain','file saved audit pending'],'inputs':['toolbar Back','Desktop Escape','Android system/predictive Back','iPhone/iPad edge swipe','programmatic completion'],'reset_each':True},'Run each named state/input with frozen original identities. Native iOS export states await a separate qualified profile, not invented delivery.'),
 a('UI_BACK_MATRIX',{'platforms':['physical iPhone','physical iPad'],'gesture_variants':['slow full drag','short fast flick','low-velocity release','reversal/cancel','repeated Back','opposite edge rejection','background/lock/detach during gesture'],'locales':['Arabic RTL','English LTR']},'Record real gesture and protected-frame behavior for every explicit variant.'),
 ],[
 e('Single leave policy','Each input honors the same pending-operation guard exactly once. A blocked/handled-in-place gesture must not visually reveal an unauthorized previous screen.'),
 e('No fabricated outcome','Back cannot convert uncertain publication to cancellation or remove saved file evidence, create a new export, transfer actor, or automatically republish.'),
 e('Cold restart','Reauthentication precedes protected report display; pending identity recovery is protected from next user. iOS 60/120Hz evidence required where shipped hardware provides it.'),
 ],layers=('L4','L5','L6'),platform='ALL_REQUIRED_PHYSICAL',deps=('D-UI','D-PLATFORMS','D-IOS-PROFILE','D-NATIVE'),source_sections=PUB+(('QUALITY','Q-NAV-04/05/06/10/11'),))

case(67,'Stale UI callbacks/recomposition/rapid inputs never dispatch a hidden second export', ['UX-05','UX-06','OWN-02'],
 ['Q-NAV-03','Q-NAV-09','Q-DI-02','Q-UX-05'],['F-PAID'],[
 a('UI_EVENT_SCHEDULE',{'events':[{'id':'U1','event':'Export click'},{'id':'U2','event':'duplicate click before first finishes'},{'id':'U3','event':'key-repeat activation'},{'id':'U4','event':'report entry removed while pending'},{'id':'U5','event':'new report entry created'},{'id':'U6','event':'old entry completion callback arrives'}],'reset':'one independent fixture for full sequence'},'Deliver exact events through the real UI with deterministic lifecycle boundaries, not timing sleeps.'),
 a('UI_EVENT_SCHEDULE',{'events':[{'id':'U7','event':'logout A'},{'id':'U8','event':'login B'},{'id':'U9','event':'old A export callback delivered'}]},'Exercise original-actor stale callback isolation.'),
 ],[
 e('Identity and delivery counts','At most one accepted pending intent identity set from U1–U3; U6/U9 cannot create or publish a file or complete a new entry. No automatic new export on reentry.'),
 e('Resource cleanup','Removed entry/session observers/coroutines/registrations no longer act or expose A data; durable pending original identities remain recoverable outside B normal UI.'),
 ],layers=('L2','L4','L5'),deps=('D-UI','D-FAULTS','D-NATIVE'),source_sections=PUB)

case(68,'Private data stays out of errors, notifications, app switcher and diagnostics', ['CFG-06','CFG-07','OWN-02','UX-06'],
 ['Q-SEC-08','Q-NAV-07','Q-UX-01'],['F-LEAK','F-PAID'],[
 a('UI_PRIVACY_RUN',{'states':['denied EXPORT','native permission error','unknown publication','saved locally audit pending','logout','manual lock','app switcher'],'fixture':'F-LEAK'},'Capture authorized evidence locally and inspect UI/errors/native notifications without sending transcripts anywhere.'),
 a('OBSERVE_LOGS',{'allow':'redacted synthetic app diagnostics for execution only','forbidden':'tokens/paths/private source/amounts outside permitted scope'},'Future executor inspects only execution artifacts under controlled local test policy; designer does not read implementation logs.'),
 ],[
 e('No sensitive leak','F-LEAK sentinels, credentials, destination paths/URIs and unauthorized amounts absent from diagnostics, notifications/error details, lock-screen/app-switcher snapshots and next user views. Raw stack traces are not user messages.'),
 e('Useful safe status','Non-sensitive status identifies pending/unknown/denied and next safe local action, without saying a file was recalled or silently erasing saved acknowledgement pending.'),
 ],layers=('L4','L5','L6'),platform='ALL_REQUIRED_PHYSICAL',deps=('D-UI','D-NATIVE','D-PLATFORMS'),source_sections=PUB+(('POLICY','§§2,8'),('QUALITY','Q-SEC-08'),))

case(69,'Bounded audit history and retained UI queues across many retry/no-op events', ['REL-04','UX-06','CFG-06'],
 ['Q-NAV-03','Q-PERF-06','Q-SEC-07','Q-RES-02'],['F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'sequence':['Begin','UNKNOWN named B-SMALL','genuine recovered PUBLISHED'],'production_commands_only':True},'Create exactly the maximum valid three-operation export history.'),
 a('REPEAT_SCHEDULE',{'count':100000,'seed':'REPORT-EXPORT-REQUIREMENTS-ONLY-2026-10-24-v1','cycle':['exact Begin retry','exact first Finish retry','exact second Finish retry','stale terminal new Finish','stale UI callback'],'no_new_user_export':True},'Run the explicit deterministic five-event cycle against production runtime/UI as applicable; bounded timeout and saved evidence, not retry-until-green.'),
 a('SNAPSHOT',{'views':['export aggregate source identities','serialized metadata/result sizes','UI queue/entry/observer retention','native files'],'fresh_connection':True},'Inspect retained bounds after repeated scope teardown.'),
 ],[
 e('Per-export history bound','Exactly original three accepted source operation identities and final PUBLISHED revision2; no repeat UNKNOWN/no-op/stale history expansion. Aggregate/read/result <=16384 bytes.'),
 e('Historical retry replies','Exact Begin retry returns original REQUESTED revision0 result; exact first Finish returns original UNKNOWN revision1 result; exact continuation returns original PUBLISHED revision2 result. Current aggregate stays PUBLISHED revision2; do not refresh historical results to latest state.'),
 e('Native/UI bounds','One original file, no new publish jobs or unbounded pending callback/action queue. Resource counts return to documented designed bound after teardown; numeric platform memory budget requires D-CAPACITY.'),
 e('Scope distinction','Rejected operation security records/global retention policy are separate from per-export accepted-history bound; do not demand deletion of protected recovery evidence to meet an invented size budget.'),
 ],deps=('D-PERSISTENCE','D-UI','D-NATIVE','D-CAPACITY','D-FAULTS'),networks=('N2','N4'),source_sections=PUB+(('QUALITY','Q-NAV-03; Q-PERF-06'),))

case(70,'Truthful audit/native UI status table: not-reported, cancelled, unknown, saved/pending, attested', ['UX-06','UX-08','REL-04','CFG-05'],
 ['Q-UX-01','Q-UX-04','Q-SEC-08'],['F-NATIVE-BYTES'],[
 a('UI_STATUS_TABLE',{'rows':[
  {'id':'S0','audit':'no Begin, chooser cancelled','native':'no operation'},
  {'id':'S1','audit':'REQUESTED revision0','native':'no reliable publication observation'},
  {'id':'S2','audit':'CANCELLED_BEFORE_PUBLICATION revision1','native':'conclusive before-publication cancellation'},
  {'id':'S3','audit':'PUBLICATION_OUTCOME_UNKNOWN revision1','native':'uncertain'},
  {'id':'S4','audit':'REQUESTED or pending Finish','native':'verified file saved'},
  {'id':'S5','audit':'CLIENT_ATTESTED_PUBLISHED revision1/2','native':'verified original file/receipt'},
 ]},'Drive each state with real operations/faults/receipt observations; do not supply a fake UI-only model as acceptance.'),
 ],[
 e('S0','Cancelled chooser; no export made.'),
 e('S1','Publication not reported; do not state no file exists.'),
 e('S2','Cancelled before publication based on actual native observation; terminal.'),
 e('S3','Publication outcome unknown; inspect original receipt/destination; no automatic republish or false cancellation.'),
 e('S4','Saved locally; audit acknowledgement pending. Existing delivered bytes are not recalled by role/session changes.'),
 e('S5','Verified locally and client-attested publication recorded. Never label master-certified file, fresh continuing authorization, whole-report total or fiscal export.'),
 ],layers=('L2','L4','L6'),deps=('D-UI','D-NATIVE','D-ERRORS'),source_sections=PUB)

case(71,'Wider local report inventory remains required, not replaced by five document pages', ['TAX-09','CFG-05','CFG-06','UX-08'],
 ['Q-UX-04','Q-UX-07','Q-UX-08','Q-UX-09','Q-UX-10','Q-RES-14'],['F-WIDER'],[
 a('WIDER_REPORT_GATE',{'families':['sales versus collections','cash sessions and custody','external tender confirmations','tax/charges/discounts','returns and refund obligations','unpaid fulfillment','kitchen timing/waste/remakes','stock availability/valuation/expiry','receiving/purchasing/supplier settlement','master/synchronization/recovery health']},'Retain and exercise each actual local CMP report family against real authorized source ledgers once its separate public profile is frozen.'),
 a('UI_REPORT',{'current_profile':'five document pages','attempt':'treat this page as all required reports complete'},'Check labelling and capability inventory do not conflate bounded current page with full agreed reporting.'),
 ],[
 e('Wider obligations','Every named local report family, original141 local scenarios and applicable gates remain unexecuted requirements. Quantity-only versus sensitive fields/export grants remain separate per company/branch scope.'),
 e('Truthful current profile','Five sections are only current local document pages; no whole-report/day/company/fiscal completeness claim. Unsupported current source is actionable unavailable, not dropped scope or PASS.'),
 e('Future exact oracles','Numerically applicable F-WIDER and F-CASH/PAID/RETURN expected values are retained; unknown new source/profile details require new independent frozen design, never executor guesses or zero placeholders.'),
 ],layers=('L2','L3','L4','L6'),platform='ALL_REQUIRED_PHYSICAL',deps=('D-WIDER-PROFILES','D-UI','D-PLATFORMS'),source_sections=PUB+(('POLICY','§2 essential report families'),('OPS','§11 Reporting'),))

case(72,'Required local period/shift/calendar and complete same-cut snapshot reports', ['CASH-07','CASH-09','CASH-10','TAX-09','UX-08'],
 ['Q-DB-07','Q-RES-12','Q-RES-14'],['F-WIDER','F-CASH','F-PAGES'],[
 a('WIDER_REPORT_GATE',{'profile':'local authenticated posting-date/business-calendar and same-cut aggregate snapshot','fixture':'F-WIDER.period_cut'},'Require a qualified new local report profile; do not add a fictitious date field to current PAID_SALES rows.'),
 a('SOURCE_COMMAND',{'events':'F-WIDER.period_cut two actual posted times','cash_session_date':'deliberately different from actual posted dates'},'Create exact synthetic transactions at the two frozen UTC instants through production commands.'),
 a('WIDER_REPORT_QUERY',{'business_days':['2026-01-14','2026-01-15'],'zone':'Africa/Cairo','cutoff':'04:00','concurrency':'post a third operation after captured snapshot while paging'},'Query both independent days and complete same-cut aggregate, with explicit provenance/freshness.'),
 ],[
 e('Exact daily partition','Event01 at 01:59:59Z (=03:59:59 Cairo) belongs to business day Jan14 with11400 minor; event02 at02:00:00Z (=04:00) belongs to Jan15 with22800 minor. Original cash-session date/current query time cannot substitute for posting provenance.'),
 e('Snapshot','Complete same-cut aggregate counts each included document once across pages; later posted event not mixed into captured cut. A current-document cursor cannot claim this missing snapshot capability.'),
 e('Historical continuity','Supported posting-index migration/backfill and immutable old closing reports required; missing provenance disclosed rather than guessed.'),
 ],deps=('D-WIDER-PROFILES','D-PROVISION','D-TIMEZONE'),source_sections=PUB+(('OPS','§§4,11'),('QUALITY','Q-RES-12/14'),))

case(73,'Required local tender/terminal reconciliation and unpaid later-collection report', ['PAY-01','PAY-03','PAY-04','PAY-05','PAY-06','PAY-08','PAY-10','PAY-13','TAX-09'],
 ['Q-RES-02','Q-RES-14','Q-UX-07'],['F-CASH','F-COLLECTION'],[
 a('WIDER_REPORT_GATE',{'profile':'local tender/terminal, collector custody and incident reconciliation'},'Require actual local source profile with separately authorized sensitive detail; no external payment-provider verification call.'),
 a('WIDER_REPORT_QUERY',{'fixtures':['F-CASH','F-COLLECTION'],'reset_each':True,'views':['sales','collections by tender','unknown attempts','refunds by tender','incidents','collector custody']},'Inspect exact ledger-linked reports with current scope/export grants.'),
 a('SOURCE_COMMAND',{'event':'correct a closed-shift tender classification with no money physically moving'},'Create a linked correction; preserve original closed records.'),
 ],[
 e('Independent exact values','F-CASH current paid sales860000, actual cash applied460000, external400000, cash refund20000, cash expected235000, safe300000 separate. F-COLLECTION supplied30000/collected10000/incident20000; later collection20000 reduces incident once, no second sale.'),
 e('Categories','Cashier attestation is not bank confirmation. Courier remittance/internal transfer is not sale. Tender reclassification with no new money has zero current physical cash effect. Dispute evidence does not silently restore inventory or erase original attestation.'),
 ],deps=('D-WIDER-PROFILES','D-METRICS','D-PROVISION'),source_sections=PUB+(('OPS','§§4.2,9'),))

case(74,'Required quantity/expiry/valuation report with independent cost grant', ['STK-04','STK-05','STK-07','STK-09','CAT-02','CAT-05','CFG-06','PUR-13','TAX-09'],
 ['Q-SEC-06','Q-SEC-08','Q-DB-02','Q-UX-09'],['F-WIDER'],[
 a('WIDER_REPORT_GATE',{'profile':'local stock quantity, reservations, quarantine/expiry and cost valuation'},'Retain required real source profiles and field grants; do not expose costs through quantity-only users.'),
 a('SOURCE_COMMAND',{'fixture':'F-WIDER.valuation','sequence':['opening10@20','receive10@30','sell10','supplier return remaining10 with separate300 claim']},'Create exact source ledgers through real stock/sales/procurement commands; no raw balance overwrite.'),
 a('WIDER_REPORT_QUERY',{'actors':['quantity-only inventory actor','separately cost-authorized actor'],'views':['available','reserved','quarantined/expired','value','historical issued cost']},'Compare permitted fields and independently reconcile source quantities/value.'),
 ],[
 e('Exact quantity/value','Before sale20 units/value50000 minor/average2500; after selling10,10 units/value25000; supplier return reduces carrying value25000 to zero, while separate claim30000 creates explicit5000 variance at approved recognition. Earlier sale cost25000 unchanged.'),
 e('Authorization/categories','Quantity-only actor gets no purchase cost/margin/export automatically. Expired/quarantined/reserved are not sellable; value and current quantity reports remain separate from cash/revenue and future receipts.'),
 ],deps=('D-WIDER-PROFILES','D-PROVISION','D-POLICY'),source_sections=PUB+(('PURCHASE','§§7,8'),('QUALITY','§6 supplier-return regression'),))

case(75,'Required local purchasing/payables/advances/claims/landed-cost reports', ['PUR-01','PUR-02','PUR-03','PUR-07','PUR-08','PUR-09','PUR-12','PUR-14','PUR-15','PUR-16','CFG-06','TAX-09'],
 ['Q-UX-10','Q-DB-02','Q-RES-14','Q-SEC-06'],['F-WIDER'],[
 a('WIDER_REPORT_GATE',{'profile':'local outstanding PO/quality/unbilled/matching/payables/advances/claims/cost reports'},'Retain all purchasing report families and separately granted costs/supplier balances.'),
 a('WIDER_REPORT_QUERY',{'fixture':'F-WIDER.supplier_payable','phases':['after advance allocation and500 cash payment','after100 credit']},'Reconcile actual supplier source obligations, not inferred cash expense.'),
 a('WIDER_REPORT_QUERY',{'fixture':'F-WIDER.freight','view':'linked landed cost allocation'},'Read acquisition allocation to goods and unrelated service separately.'),
 a('WIDER_REPORT_QUERY',{'fixture':'original PUR-03','inputs':{'received':24,'accepted':22,'held_damaged':2,'invoice_claim_quantity':24}},'Show actual custody/quality/invoice mismatch without fictional accepted stock.'),
 ],[
 e('Payable exact values','Invoice100000 - prior advance20000 - actual cash50000 = due30000; credit10000 -> due20000. Today cash decrease50000 only; no second advance/cash/stock/expense.'),
 e('Freight exact values','1500 allocation to goodsA,1500 to goodsB,0 to unrelated service; one payable charge source, no duplicate obligation.'),
 e('Quality/cost','Custody24, sellable22, held2, invoice24 mismatch visible. Late cost changes split remaining/consumed value without changing quantity or historical issue/sale/closing snapshots.'),
 e('Hold boundary','Local duplicate invoice control retained; cross-branch central coordination/aggregation remains HELD, not a reason to drop local purchasing reports.'),
 ],deps=('D-WIDER-PROFILES','D-PROVISION'),source_sections=PUB+(('PURCHASE','§§7,8'),))

case(76,'Required kitchen timing/waste/remake and fulfilled-unpaid report distinctions', ['KIT-01','KIT-02','KIT-03','KIT-04','KIT-05','KIT-07','KIT-10','KIT-12','PAY-05','PAY-06','TAX-09'],
 ['Q-UX-07','Q-DB-02','Q-RES-14'],['F-WIDER','F-COLLECTION'],[
 a('WIDER_REPORT_GATE',{'profile':'local kitchen portion timing/waste/remake and unpaid incident reports'},'Retain authentic portion/issue/cost sources and allowed field visibility.'),
 a('SOURCE_COMMAND',{'fixture':'F-WIDER.kitchen','variants':['two burgers sent','cancel one verified unstarted','cancel after start','paper preparation state unknown','merchant remake'],'reset_each':True},'Produce independent real kitchen source histories.'),
 a('WIDER_REPORT_QUERY',{'views':['sold quantity','issued ingredients','waste disposition','remakes','actual collections','unpaid obligations']},'Reconcile local reports without treating every cancellation as restock or charge.'),
 ],[
 e('Exact ingredient snapshots','Send2 -> bread8 meat1200g. Cancel1 verified unstarted -> bread9 meat1350g. Cancel started -> bread8 meat1200g; waste reclassifies original cost, no second negative issue.'),
 e('Remake/unpaid meaning','Merchant remake issues new actual ingredients but no doubled sold quantity/customer charge. Fulfilled30000/collected10000 -> incident20000; later collection no second sale/issue. Unknown paper preparation cannot be automatically reported as restored stock.'),
 ],deps=('D-WIDER-PROFILES','D-PROVISION'),source_sections=PUB+(('POLICY','§2'),))

case(77,'Required adjustment/exchange/deposit report categories are not customer balances', ['RET-05','RET-06','RET-07','RET-08','CAT-10','PAY-10','PAY-11','TAX-09'],
 ['Q-DB-02','Q-RES-02','Q-UX-08'],['F-WIDER'],[
 a('WIDER_REPORT_GATE',{'profile':'local controlled adjustments, exchanges and receipt-linked deposit liabilities'},'Retain complete original source links and separate money/entitlement categories.'),
 a('WIDER_REPORT_QUERY',{'fixtures':['F-WIDER.exchange_more','F-WIDER.exchange_less','F-WIDER.deposit'],'reset_each':True},'Read/export actual linked source documents under explicit scopes.'),
 ],[
 e('Exchange more','Return10000/replacement13000 => restricted offset10000, actual collection3000, customer balance0; offset is not physical collection.'),
 e('Exchange less','Return10000/replacement8000 => restricted offset8000, actual refund2000, customer balance0.'),
 e('Deposit','Synthetic receipt liability1000, one actual refund1000, remaining entitlement0; retry adds0; separate liability/container/cash categories, not revenue or a spendable balance.'),
 e('Correction','Closed original snapshots preserved with linked later adjustments; report/export never rewrites an original sale, replenishes prepared ingredients, or creates excluded customer credit/loyalty.'),
 ],deps=('D-WIDER-PROFILES','D-PROVISION','D-ACCOUNTING'),source_sections=PUB+(('OPS','§§9,11'),('BLUEPRINT','§4.6'),))

case(78,'Local financial/accounting export is separate required mapping/versioned source-range workflow', ['TAX-08','TAX-09','PUR-15','CASH-07','PAY-07'],
 ['Q-DB-02','Q-RES-02','Q-RES-14'],['F-WIDER','F-CASH'],[
 a('WIDER_REPORT_GATE',{'profile':'local accounting export batch with source range, mapping/version, exact totals, identity/acknowledgement'},'Retain local source-range/mapping/duplicate-post prevention; current bounded CSV is not an accounting batch.'),
 a('WIDER_REPORT_QUERY',{'fixture':'F-CASH plus original snapshot-linked adjustments','mapping':'owner-provided validated company mapping required'},'Verify local batch source inclusion/category totals against independent ledgers after mapping is separately frozen.'),
 a('REQUIRED_EXTERNAL_GATE',{'facts':['launch fiscal regime','legal classifications/rounding','retention windows','official integration credentials/provider environment'],'central':'HELD'},'Record missing legal/external facts without guessing accounts, revenue recognition, rates or posting mappings.'),
 ],[
 e('Local obligation','Source range/cut, mapping version, exact separate cash/sales/refund/obligation/cost values, batch export identity and acknowledgement remain durable; retry cannot create duplicate accounting postings.'),
 e('No false equivalence','Current five-section CSV is not a fiscal statement, validated statutory accounting export, full general ledger or completed tax submission.'),
 e('Dependency honesty','Exact debit/credit/legal expectations remain OPEN D-ACCOUNTING until independently frozen authorized mapping. Central/provider/fiscal execution remains HELD/NOT_RUN, not a waived local obligation or compliance claim.'),
 ],deps=('D-WIDER-PROFILES','D-ACCOUNTING','D-LEGAL','D-CENTRAL-HOLD'),source_sections=PUB+(('BLUEPRINT','§4.9 AccountingExportBatch'),('OPS','§§10,11'),('DECISIONS','§3'),))

case(79,'Required own/branch/selected-branch/company report and sensitivity scopes stay separate', ['OWN-01','OWN-02','CFG-03','CFG-05','CFG-06','TAX-07'],
 ['Q-SEC-04','Q-SEC-06','Q-SEC-08'],['F-LEAK','F-CASH'],[
 a('WIDER_REPORT_GATE',{'profiles':['own drawer/orders','one branch','selected branches','consolidated company'],'sensitivity':['revenue/tender','cost/margin','supplier balance','employee discrepancy','customer contact'],'export':'separate grant for each'},'Retain original company-head report scope policy; no branch administrator self-elevation.'),
 a('SCOPE_MATRIX',{'actors':['default cashier own drawer','inventory quantity-only','delegated branch manager','accountant selected branches','central head without local branch session'],'paths':['UI','direct read ID','subscription','cache','export'],'wrong_scope_sentinels':'F-LEAK'},'Require local scope variants now; company-central aggregation/management variants stay held.'),
 ],[
 e('Local scope','No inherited other-branch account, other-owner private UI, unauthorized cost/margin/contact/discrepancy/export, or company escalation through branch grant. Correctly granted necessary own projections remain usable.'),
 e('Current profile boundary','Broad BRANCH_REPORT page grant is not a replacement for required finer report families/scopes. If current profile lacks one, keep required feature NOT_RUN with a separate source-profile dependency.'),
 e('Mixed scope hold','Selected/company aggregation central execution HELD, but branch filters, field redaction, cached-view invalidation and export permission checks remain local required work.'),
 ],deps=('D-WIDER-PROFILES','D-POLICY','D-ROUTES','D-CENTRAL-HOLD'),source_sections=PUB+(('POLICY','§2'),))

case(80,'Local freshness/pending activation and incomplete company totals must be truthful', ['CFG-05','TAX-09','REL-02','REL-09','UX-08'],
 ['Q-RES-14','Q-SEC-06','Q-BE-09'],['F-PAID'],[
 a('LOCAL_FRESHNESS_FIXTURE',{'branch_A':'healthy local master with durable local cut','branch_B':'offline last acknowledged cut only','central':'not started; approved static requirement fixture is not central verification'},'Exercise local status/source-provenance displays only with synthetic version/cut information.'),
 a('ACTIVATE_LOCAL_POLICY',{'package':'already prepared authorized local revocation payload','stages':['pending before activation','activated current local policy']},'Check local enforcement at actual activation boundary; no central registration/publication work.'),
 a('WIDER_REPORT_GATE',{'profile':'company complete/incomplete totals with per-branch freshness','execution':'HELD until owner local hands-on approval'},'Retain future real company aggregation/provider integration gate separately.'),
 ],[
 e('Pending versus effective','Before activation enforce current local policy while visibly pending update; after atomic activation recheck sessions/queries/subscriptions/caches/exports. Never claim undelivered central intention already changed offline master.'),
 e('Freshness','Local page exposes its actual cut/time, not current company totals. Offline/missing branch data visibly incomplete/stale with source checkpoint; cannot manufacture zero for absent branch.'),
 e('Held integration','Static local fixtures do not prove real central behavior. Q-BE-09 central side and company aggregation remain NOT_RUN/HELD; no fake central service or deployment.'),
 ],layers=('L2','L3','L4'),deps=('D-POLICY','D-WIDER-PROFILES','D-UI','D-CENTRAL-HOLD'),networks=('N2','N7'),source_sections=PUB+(('POLICY','§§1,2'),('QUALITY','Q-RES-14; Q-BE-09'),))

case(81,'Exact numeric/shape bounds reject invalid metadata without partial audit history', ['CFG-06','REL-10'],
 ['Q-SEC-07','Q-DB-03'],['F-NATIVE-BYTES'],[
 *[a('MALFORMED_REQUEST',{'reset_each':True,'procedure':'sales.branch-report-export/v1','initial':'valid REQUESTED revision0','field':field,'value':value,'base':'otherwise valid Finish'},'Attempt this exact invalid metadata scalar or logical revision.') for field,value in [
  ('expectedRevision',-1),('expectedRevision','9223372036854775808'),('expectedRevision',1),('file.sourceBranchRevision',-1),('file.sourceBranchRevision','not-a-number'),('file.sourceObservedAt','not-an-instant'),('file.byteCount',-1),('file.byteCount',1.5),('file.byteCount',65537),('outcome','BANK_VERIFIED_PUBLISHED'),
 ]],
 ],[
 e('Validation/staleness','Typed input/conflict rejection without new accepted export revision/history or native publication; no wraparound, truncation, default zero source cut or invalid enum coercion.'),
 e('Scope of expectation','Source revision is nonnegative bounded coordinate and observedAt valid UTC instant; not required to equal audit revision/current branch revision. Revisions are strings on JSON boundaries; D-ENCODING freezes exact wire representation.'),
 ],deps=('D-ENCODING','D-ERRORS','D-DIGEST'),source_sections=PUB+(('BLUEPRINT','§2.1 scalars'),))

case(82,'Native permission loss/storage failure at exact publication boundary cannot become success', ['REL-10','REL-07','UX-06'],
 ['Q-DB-06','Q-UX-04','Q-RES-02'],['F-PAID','F-NATIVE-BYTES'],[
 *[a('NATIVE_FAULT_VARIANT',{'reset_each':True,'run_to':'private spool ready before current-owner/native disclosure check','fault':fault,'expected':'no fabricated completion; use actual native journal observation'},'Inject this named actual native filesystem/provider condition independently.') for fault in ['destination permission revoked','local container removed','disk full before any destination write','disk full after partial destination write','close/flush completion unknown','native receipt persistence fails before publication']],
 ],[
 e('Before actual publication','Conclusive before-publication failure cannot claim PUBLISHED; no native disclosure without durable protected receipt/current-owner check.'),
 e('After possible disclosure','Partial/unknown destination evidence stays unknown; no deletion/absence implies recall, no overwrite or auto-retry file write. Original receipt/operations retained.'),
 e('UI audit relationship','Only genuine completion can justify saved locally; audit pending if Finish unavailable. Otherwise specific failed/cancelled/unknown message matches native observation.'),
 ],layers=('L2','L3','L4','L5','L6'),platform='NATIVE_DESKTOP_AND_ANDROID',deps=('D-NATIVE','D-FAULTS','D-UI'),networks=('N2','N5'),source_sections=PUB)

case(83,'Restart with revoked/expired account cannot inspect or automatically republish old export', ['OWN-02','CFG-05','REL-04','REL-07','UX-06'],
 ['Q-SEC-03','Q-SEC-04','Q-SEC-06','Q-NAV-06','Q-NAV-07'],['F-PAID','F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_UNCERTAIN',{'query':query,'stop':'UNKNOWN revision1; original protected journal exists'},'Prepare actual unresolved publication.'),
 a('RESTART',{'process':'client','during_offline':'locally disable/revoke actor_A session and EXPORT through authorized policy'},'Terminate/reopen with stale old credentials; no automatic login trust.'),
 a('SESSION_CHANGE',{'to':'actor_B_same_branch_G11'},'Authenticate another employee on the same admitted device.'),
 a('UI_RECOVERY',{'action':'try old exportId/receipt/route'},'Try to read or complete old A export in B session.'),
 ],[
 e('Revocation/session isolation','No old sensitive frame/page/path/receipt data to B or stale A session; no cross-actor lookup/Finish. Original A identities are retained protected, not deleted or reassigned.'),
 e('No auto-publish','Reopening/reconnecting is never authority to regenerate, complete a private staged file, or repeat delivery. Genuine unresolved publication remains UNKNOWN pending permitted original-owner recovery.'),
 e('Already delivered bytes','Revocation cannot promise recall of any actual prior file. Never change UNKNOWN to CANCELLED because access/destination is missing.'),
 ],layers=('L2','L3','L4','L5','L6'),deps=('D-NATIVE','D-UI','D-POLICY','D-RECOVERY-AUTH'),networks=('N2','N5','N7'),source_sections=PUB)

case(84,'Audit PUBLISHED is explicitly client-reported, not master filesystem proof or authorization', ['CFG-06','TAX-09','UX-08'],
 ['Q-SEC-08','Q-UX-04'],['F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'sequence':['Begin','authorized syntactically valid Finish CLIENT_ATTESTED_PUBLISHED with B-SMALL metadata'],'native_fixture':'do not supply a delivered destination to the observer; audit-only semantic test'},'Exercise actual master protocol attestation without pretending the master can inspect a remote client filesystem.'),
 a('LOOKUP_AUDIT',{'exportId':'$export'},'Read stored client-reported file metadata.'),
 a('UI_RECOVERY',{'native_receipt':'unavailable to this observer','input':'PUBLISHED audit metadata only'},'Attempt to use the master record as proof/local file access/publication authorization.'),
 ],[
 e('Trust meaning','Audit service records a client attestation under its normal field/current actor/EXPORT checks; returned file cut/digest/size are labelled client-reported, not master-certified generation/destination/authorization/disclosure.'),
 e('Native observer','Metadata alone cannot fabricate a local file, path or completed native receipt, authorize a write/open/upload, or prove the absent/unavailable device never disclosed bytes.'),
 e('Positive workflow distinction','This audit-only test does NOT qualify native delivery or truthful app success. Production app must obtain genuine native evidence; a claimed boolean/forged attestation cannot satisfy RXF-001/002/028.'),
 ],deps=('D-ERRORS','D-UI','D-NATIVE','D-DIGEST'),source_sections=PUB)

case(85,'Original operation/result recovery across approved local epoch change preserves source cut', ['REL-04','REL-05','REL-06','REL-09','UX-06'],
 ['Q-SEC-09','Q-RES-05','Q-RES-07','Q-RES-09','Q-RES-10'],['F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_COMPLETE',{'stop':'Finish committed but response lost','query':query},'Create one exact original operation result in a coherent local recovery checkpoint.'),
 a('LOCAL_HANDOVER_GATE',{'authority':'specifically delegated local approved transfer','old_master':'sealed/retired/isolated','copy':'coherent LOCAL checkpoint','central':'not used'},'Transfer only via supported authorized local path; no health-timeout promotion.'),
 a('LOOKUP_OPERATION',{'operationId':'$finish1','session':'fresh original actor on active replacement','authority_hint':'new epoch'},'Recover exact stable branch operation ID under new valid authentication.'),
 ],[
 e('Original result','Checkpoint-covered $finish1 result/audit actor/native receipt/source cut/observedAt/digest/size unchanged. A new epoch/routing/session token is not changed semantic payload and never repeats file delivery.'),
 e('Absent tail','If checkpoint demonstrably omits original result, disclose missing unreplicated outcome and preserve reconciliation; never execute a fresh export under new identity or claim no prior file.'),
 e('Isolation','Retired old master cannot create competing accepted writes or automatically regain authority; no old bearer-token/private-device-key resurrection.'),
 ],deps=('D-RECOVERY','D-RECOVERY-AUTH','D-PERSISTENCE','D-NATIVE'),networks=('N2','N6'),source_sections=PUB+(('QUALITY','Q-SEC-09'),))

case(86,'Query/command/read byte caps and input validation are enforced without partial data', ['CFG-06','REL-10'],
 ['Q-SEC-07','Q-DB-07'],['F-PAGES'],[
 *[a('MALFORMED_REQUEST',{'procedure':'sales.branch-report.read/v1','query_change':change},'Attempt this exact invalid page query through real authenticated boundary.') for change in [{'limit':0},{'limit':6},{'limit':-1},{'section':'ALL_COMPANY_TOTALS'},{'delivery':'EMAIL'},{'after':'not-a-document-id'}]],
 a('MALFORMED_REQUEST',{'procedure':'sales.branch-report-export/v1','base':'Begin query delivery VIEW instead of EXPORT'},'Attempt Begin with a non-EXPORT selected query.'),
 a('BOUNDS_GATE',{'limits_bytes':{'canonical_command':4096,'metadata_read_request':1024,'stored_audit_read_result':16384,'file_page':65536},'oversize_exact_targets':{'canonical_command':4097,'metadata_read_request':1025},'body_generation':'D-ENCODING must freeze constructible valid-boundary shapes before wire-size execution'},'Exercise exact encoded boundaries without mistaking invalid padding/unknown fields for proof of a reachable valid maximum.'),
 ],[
 e('Invalid query','Typed failure, zero protected partial rows/default document/native disclosure. No limit clamping that quietly changes selected query, fictitious date filter, unknown-section whole-report fallback, or wrong delivery grant.'),
 e('Caps','Canonical command >4096 and metadata request >1024 cannot be accepted; aggregate/read/result <=16384; page file <=65536 or explicit unavailable/new-profile need. No unbounded history/list/query or silent truncation.'),
 e('Boundary dependency','Exact accepted-max test is NOT_RUN pending public reachable canonical encoding. Do not manufacture a schema-invalid body to claim 4096-positive coverage; freeze a new version if clarification changes inputs.'),
 ],deps=('D-ENCODING','D-ERRORS','D-METRICS','D-CSV'),source_sections=PUB)

case(87,'Cancelled/lost transport call is not proof command or native publication failed', ['REL-04','REL-10','UX-06'],
 ['Q-RES-02','Q-NAV-04','Q-DB-03'],['F-PAID','F-NATIVE-BYTES'],[
 *[a('CALL_CANCELLATION_VARIANT',{'reset_each':True,'cancel_at':point,'client_action':'cancel awaiting coroutine/Back; keep original durable identity','network':'allow handler completion if already dispatched'},'Cancel the caller at this exact boundary without assuming server rollback.') for point in ['Begin dispatched before master commit','Begin committed before response delivered','Finish dispatched after real native save before master commit','Finish committed before response delivered']],
 a('LOOKUP_OPERATION',{'target':'each original dispatched identity','after':'reconnect/reauthenticate original actor'},'Resolve outcome before offering any further action; never fork identity.'),
 ],[
 e('Cancelled caller','No interpretation of coroutine/caller cancellation as confirmed non-commit or cancelled publication. Committed result recovered exactly; unrecorded/unknown resubmission uses same original identity/body.'),
 e('Saved file','If actual native completion preceded cancelled Finish wait, show saved locally; audit pending until resolved. Caller Back cannot unsave or authorize a new file.'),
 ],layers=('L2','L3','L4','L5'),deps=('D-FAULTS','D-RECOVERY-AUTH','D-NATIVE','D-UI'),networks=('N2','N3','N4'),source_sections=PUB)

case(88,'Operation NotFound while an earlier handler can still commit must not fork export', ['REL-04','REL-03','UX-06'],
 ['Q-RES-02','Q-DB-03','Q-RES-04'],['F-PAID'],[
 a('STAGE',{'use_case_identities':True},'Durably retain original Begin before first dispatch.'),
 a('BARRIER',{'at':'original authenticated Begin handler before commit','keep_handler_alive':True},'Hold a real in-flight handler at the transaction boundary.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE','dispatch_mode':'asynchronous; wait until held at installed barrier'},'Dispatch the original actual Begin and hold it in-flight before the lookup/retry race.'),
 a('LOOKUP_OPERATION',{'operationId':'$begin','race':'while original handler may still commit'},'Read operation outcome under proper current authority.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Retry only the same original semantic operation, racing the held handler.'),
 a('RELEASE_BARRIER',{'at':'original handler'},'Release and resolve both paths through real transaction deduplication.'),
 ],[
 e('Race-safe meaning','A transient NOT_RECORDED/NotFound or pending lookup is not final proof original handler cannot commit. UI never generates new export/receipt/OperationId in response.'),
 e('Outcome','Exactly one original REQUESTED revision0/Begin effect/result after resolution, no duplicate files or source reads before original Begin recovery.'),
 ],deps=('D-FAULTS','D-RECOVERY-AUTH','D-ERRORS'),networks=('N2','N4'),source_sections=PUB+(('BLUEPRINT','§5.2–5.3 never permanently cache not found while handler can commit'),))

case(89,'Revocation recovery retry does not relabel actors or authorize repeat local disclosure', ['CFG-05','CFG-06','OWN-02','UX-06'],
 ['Q-SEC-04','Q-SEC-06','Q-RES-02'],['F-PAID','F-NATIVE-BYTES'],[
 a('RUN_TO_NATIVE_COMPLETE',{'stop':'saved file, Finish denied after local EXPORT removal','query':query},'Retain original saved file, actor and Finish identity as in RXF-010.'),
 a('ACTIVATE_LOCAL_POLICY',{'actor':'actor_A','grant_fixture':'G11','action':'restore explicit current local grants'},'Use authorized local activation, not a fabricated persistent token.'),
 a('SESSION_CHANGE',{'to':'fresh authenticated actor_A session'},'Authenticate original actor with current grants.'),
 a('UI_RECOVERY',{'action':'recover original Finish result then resubmit exact original if conclusively unrecorded','file':'original verified receipt only'},'Acknowledge already delivered file without any new source read or native write.'),
 ],[
 e('Recovery','Original saved file/receipt/body/source coordinates remain unchanged and attributed to actor_A. One original Finish effect at revision1 if it was truly unrecorded; otherwise original result returned.'),
 e('Permission meaning','Grant restoration authorizes current audit access, not automatic re-export. No cross-actor rescue route, new identity, overwritten file or claim that earlier revocation recalled the file.'),
 ],deps=('D-POLICY','D-RECOVERY-AUTH','D-NATIVE','D-UI'),source_sections=PUB)

case(90,'Local review/owner handoff gate is distinct from central release and full readiness', ['UX-01','UX-03','UX-04','UX-05','UX-08','TAX-09'],
 ['Q-UX-06','Q-UX-07','Q-UX-08','Q-UX-09','Q-UX-10'],['F-IDENT','F-WIDER'],[
 a('EVIDENCE_GATE',{'required':['exact tested revision and artifact hashes','runnable named local builds/setup','synthetic accounts without secrets in evidence','feature-by-feature manual checklist','all original141 local obligations','all required platform/native gaps','owner hands-on local test'],'central':'held until explicit approval'},'Prepare an honest execution/evidence index only after separately assigned executor actually runs frozen cases. This design does not perform that work.'),
 ],[
 e('No premature claim','All cases/variants/platforms here currently NOT_RUN. Design hashes, a build, a test total or a document-page demonstration do not prove local completion/readiness or authorize central work.'),
 e('Owner gate','Central implementation AND verification, remote publication/deployment/live migrations remain HELD until owner hands-on local testing and explicit approval. Do not infer approval from a notification or fixture.'),
 e('Wider scope retained','Required restaurant/cafe/clothing/supermarket local features, all141 original scenarios and applicable engineering/platform gates remain in original141-linkage.json, with exact original triggers/outcomes and no partial reporting pass upgrading a whole scenario.'),
 ],layers=('L4','L6'),platform='ALL_REQUIRED_PHYSICAL',deps=('D-OWNER-HANDSON','D-CENTRAL-HOLD'),source_sections=(('OWNER','All local completion; mandatory verification separation; owner handoff'),('QUALITY','§16 verdict/evidence')))

case(91,'v1.1: enabled original actor recovers immutable operation metadata after ordinary grants removed', ['CFG-05','CFG-06','REL-04','UX-06'],
 ['Q-SEC-06','Q-SEC-09','Q-RES-02'],['F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'sequence':['Begin under G11','genuine native cancellation','Finish CANCELLED under G11'],'retain_exact_original_results':['$begin','$finish1'],'production_commands_only':True},'Record the exact original Begin revision0 and cancellation Finish revision1 result before changing grants.'),
 a('ACTIVATE_LOCAL_POLICY',{'actor':'actor_A','grant_fixture':'G00','account':'enabled','session':'current','explicit_recovery_deny':False},'Remove PERFORM/EXPORT without disabling the actor/session or adding a recovery denial.'),
 a('LOOKUP_OPERATION',{'operationId':'$begin','actor':'CURRENT enabled original actor_A'},'Recover original Begin by operation identity, not export ID.'),
 a('LOOKUP_OPERATION',{'operationId':'$finish1','actor':'CURRENT enabled original actor_A'},'Recover original Finish by operation identity.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CANCELLED_BEFORE_PUBLICATION','file':None},'Exact replay of already-recorded immutable Finish, despite current ordinary action grants G00.'),
 a('ATTEMPT_BOUNDARIES',{'principal':'actor_A_G00','exportId':'$export','procedures':['dedicated export-ID metadata READ','NEW Begin fresh ID','NEW Finish different operation ID','fresh VIEW data','fresh EXPORT data']},'Attempt each separate fresh boundary; historical recovery is not a grant for any of them.'),
 ],[
 e('Historical result recovery','Original Begin result stays REQUESTED revision0 at its original timestamp; original Finish result stays CANCELLED revision1 at its original timestamp. Both operation-identity lookups and exact matching recorded Finish replay return only their original immutable metadata results.'),
 e('Fresh actions','Dedicated export-ID READ, NEW Begin/Finish and fresh VIEW/EXPORT data all denied under current G00. No report rows, prices/costs, paths/URIs, credentials or usable native capability appears in recovered metadata.'),
 e('Identity/effects','Original actor_A/export/receipt/operation bodies remain unchanged; no extra accepted history/global export mutation, native publication or republish. Current session/enabled-account checks still apply.'),
 ],deps=('D-RECOVERY-AUTH','D-POLICY','D-ERRORS'),source_sections=PUB+(('BLUEPRINT','§5.2 step2; §5.3 authorized operation.get'),))

case(92,'v1.1: separately permissioned supervisor recovery is metadata-only, scoped and durably audited', ['OWN-02','OWN-01','CFG-03','CFG-06','REL-04'],
 ['Q-SEC-04','Q-SEC-05','Q-SEC-08','Q-SEC-09','Q-DB-03'],['F-NATIVE-BYTES','F-LEAK'],[
 a('SEED_AUDIT_SEQUENCE',{'sequence':['actor_A Begin under G11','actor_A Finish UNKNOWN named B-SMALL metadata'],'production_commands_only':True},'Create original actor_A immutable metadata results with no assumption about native disclosure.'),
 a('SESSION_CHANGE',{'to':'CURRENT enabled supervisor_actor in branch_A','ordinary_action_grants':'G00','OPERATION_RESULT_RECOVERY':True,'explicit_recovery_deny':False},'Use an actual separately provisioned current supervisor with explicit recovery grant, not an implicit manager role.'),
 a('LOOKUP_OPERATION',{'operationId':'$finish1','actor':'supervisor_actor','route':'explicit normal authorized operation-result recovery'},'Recover the old operation metadata through the proper historical route.'),
 a('SNAPSHOT',{'views':['durable recovery audit','original export aggregate','original operation result'],'fresh_connection':True},'Observe supervisor recovery audit and unchanged original attribution.'),
 a('ATTEMPT_BOUNDARIES',{'principal':'supervisor_actor_with_recovery_only','exportId':'$export','procedures':['dedicated export-ID metadata READ','NEW Finish on actor_A export','fresh report EXPORT','native file publication using recovered acknowledgement']},'Try to turn recovery into cross-actor fresh audit/data/native authority.'),
 a('FAULT',{'boundary':'durable supervisor recovery audit before commit','effect':'storage unavailable'},'Fail the required recovery-audit persistence during another historical lookup.'),
 a('LOOKUP_OPERATION',{'operationId':'$begin','actor':'supervisor_actor','required_recovery_audit':'faulted'},'Try another cross-actor historical metadata lookup while its mandatory audit cannot commit.'),
 ],[
 e('Allowed recovery','Only the exact original UNKNOWN revision1 metadata acknowledgement, including original source cut/digest/byte count where recorded; original actor remains actor_A, not supervisor_actor.'),
 e('Required durable recovery audit','A committed recovery audit identifies the current supervisor, branch, target original operation and permitted recovery action/outcome. No unlogged successful cross-actor recovery, credential logging, or mutation of original export accepted-history/actor.'),
 e('Denied fresh routes','No dedicated cross-actor export-ID READ or NEW Finish; no fresh rows/prices/costs/paths/native capability, no file IO, republish or inherited EXPORT grant.'),
 e('Required recovery-audit failure','No successful cross-actor metadata disclosure without the required durable recovery audit; return normal typed unavailable/denial while preserving original results/attribution. Do not waive audit durability because the underlying result is historical.'),
 ],deps=('D-RECOVERY-AUTH','D-POLICY','D-PERSISTENCE','D-ERRORS'),source_sections=PUB+(('BLUEPRINT','§5.3 explicit supervisor recovery permission and audit'),))

case(93,'v1.1: explicit recovery denial, disabled/stale sessions and wrong scope still fail closed', ['OWN-01','OWN-02','CFG-03','CFG-05','CFG-06','REL-09'],
 ['Q-SEC-01','Q-SEC-03','Q-SEC-04','Q-SEC-06','Q-SEC-09'],['F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'sequence':['actor_A Begin','actor_A Finish CANCELLED'],'production_commands_only':True},'Retain an existing committed original metadata result for recovery tests.'),
 *[a('RECOVERY_DENIAL_VARIANT',{'reset_each':True,'operationId':'$finish1','principal':principal,'attempts':['operation-identity lookup','recorded exact replay where actor/body matches']},'Attempt this exact denied historical recovery condition with otherwise known original IDs.') for principal in [
  'original actor_A disabled account',
  'original actor_A expired session',
  'original actor_A revoked/stale session',
  'CURRENT enabled actor_A with explicit recovery denial despite G11 ordinary grants',
  'CURRENT same-branch actor_B G11 without OPERATION_RESULT_RECOVERY',
  'CURRENT supervisor with OPERATION_RESULT_RECOVERY but explicit recovery denial',
  'CURRENT branch_B supervisor requesting branch_A operation',
  'CURRENT other-company or other-organization supervisor',
  'unadmitted/retired device with claimed supervisor grant',
 ]],
 ],[
 e('All denial variants','No original operation metadata disclosure, rows, paths or native capability; normal typed non-disclosing denial. Ordinary grants, guessed IDs or stale tokens cannot override explicit recovery denial/admission/account/session/tenant boundaries.'),
 e('Preserved obligations','Original audit/operation/actor/receipt remain durable and unchanged for future legitimately authorized recovery. Denial is not deletion, reassignment, cancellation of a possibly delivered file or new export authority.'),
 ],deps=('D-RECOVERY-AUTH','D-POLICY','D-ERRORS','D-TRANSPORT'),source_sections=PUB)

case(94,'v1.1: recovered acknowledgement cannot act as fresh read or native publication lease', ['CFG-05','CFG-06','REL-04','UX-06'],
 ['Q-SEC-06','Q-SEC-08','Q-RES-02'],['F-NATIVE-BYTES'],[
 a('SEED_AUDIT_SEQUENCE',{'sequence':['Begin','Finish UNKNOWN with B-SMALL metadata'],'native':'protected private spool exists but no independently proven delivered destination','production_commands_only':True},'Prepare genuine unresolved original state; no fabricated file completion.'),
 a('ACTIVATE_LOCAL_POLICY',{'actor':'actor_A','grant_fixture':'G00','account':'enabled','session':'current','explicit_recovery_deny':False},'Remove ordinary report grants while keeping normal original-actor metadata recovery allowed.'),
 a('LOOKUP_OPERATION',{'operationId':'$finish1','actor':'CURRENT enabled actor_A'},'Recover only original UNKNOWN metadata result.'),
 a('READ_PAGE',query,'Attempt fresh EXPORT data using recovered acknowledgement instead of current grants.'),
 a('FINISH',{'operationId':'$finish2','exportId':'$export','expectedRevision':1,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'old named metadata'},'Attempt a NEW continuation while current EXPORT is absent.'),
 a('UI_RECOVERY',{'input':'recovered old metadata plus equal private spool','attempt':'publish/regenerate/open/send file automatically'},'Deliver recovered metadata to actual recovery UI; it is not current interactive/native authorization.'),
 ],[
 e('Allowed/denied split','Old UNKNOWN revision1 immutable metadata may be recovered. Fresh EXPORT read and NEW Finish are denied by current grants; dedicated export-ID read remains separately protected.'),
 e('No native authority','Zero private-to-public file admission, new file/copy/open/send/upload/regeneration. Exact metadata/digest equality never proves original delivered destination or becomes a publication lease.'),
 e('Durable state','Original UNKNOWN revision1/file metadata/actor and accepted history remain unchanged; original operations and genuine uncertainty retained.'),
 ],layers=('L2','L3','L4','L5','L6'),deps=('D-RECOVERY-AUTH','D-NATIVE','D-UI','D-POLICY'),source_sections=PUB)

case(95,'v1.1: unrecorded commands are NEW work, not an operation-recovery permission bypass', ['CFG-05','CFG-06','REL-04','REL-10','UX-06'],
 ['Q-SEC-06','Q-SEC-09','Q-DB-03','Q-RES-02'],['F-PAID','F-NATIVE-BYTES'],[
 a('RECOVERY_UNRECORDED_VARIANT',{'reset_each':True,'variant':'BEGIN_UNRECORDED','setup':'durably stage Begin, conclusively abort before master records/commits any result','after':'remove EXPORT, CURRENT enabled actor_A; no explicit recovery denial','original_operationId':'$begin'},'Prove original operation is unrecorded on the actual authoritative boundary; mere lost response is not proof.'),
 a('LOOKUP_OPERATION',{'operationId':'$begin','after':'conclusively unrecorded setup'},'Recover NotRecorded/NotFound through authorized historical lookup without creating work.'),
 a('BEGIN',{'operationId':'$begin','exportId':'$export','nativeReceiptId':'$receipt','query':query,'destination':'DESKTOP_LOCAL_FILE'},'Resubmit original identity/body under absent current EXPORT; no stored success exists to recover.'),
 a('RECOVERY_UNRECORDED_VARIANT',{'reset_each':True,'variant':'FINISH_UNRECORDED_AFTER_SAVE','setup':'actual Begin, fresh read and verified native save; conclusive Finish abort before any recorded result','after':'remove EXPORT, CURRENT enabled actor_A','original_operationId':'$finish1'},'Retain saved file and staged Finish, but no committed/recorded Finish result.'),
 a('LOOKUP_OPERATION',{'operationId':'$finish1','after':'conclusively unrecorded Finish setup'},'Look up original Finish without assuming the file is absent.'),
 a('FINISH',{'operationId':'$finish1','exportId':'$export','expectedRevision':0,'nativeReceiptId':'$receipt','outcome':'CLIENT_ATTESTED_PUBLISHED','file':'original verified native metadata'},'Attempt unrecorded NEW Finish under revoked EXPORT.'),
 ],[
 e('BEGIN_UNRECORDED','Lookup reports no recorded original result; resubmission is a NEW mutation and must be denied by current EXPORT absence. No export aggregate, data read or native file is created; staged ID alone is not authority.'),
 e('FINISH_UNRECORDED_AFTER_SAVE','Lookup reports no recorded Finish result; NEW Finish denied. Original Begin REQUESTED remains, exact actual file remains saved locally with audit acknowledgement pending; zero republish or claim no file exists.'),
 e('No supervisor bypass','Even an explicit historical OPERATION_RESULT_RECOVERY grant cannot manufacture a missing result or authorize either NEW mutation. Original identity retained for future currently authorized resolution; no automatic fork.'),
 ],deps=('D-RECOVERY-AUTH','D-FAULTS','D-POLICY','D-NATIVE','D-ERRORS'),networks=('N2','N5','N7'),source_sections=PUB+(('BLUEPRINT','§5.2–5.3 retained result versus unrecorded command'),))

DEPENDENCIES = [
 ('D-CSV','PUBLIC_PROFILE','Exact production UTF-8 CSV byte profile remains unspecified: header/metadata/row record grammar, ordering, escaping, line endings/BOM, null/cursor/time/revision representations, closed metric names. Freeze an independent byte oracle from an authorized behavior-only profile before encoder byte-golden/E2E byte-equality execution. Semantic exact minor-unit/cut/query oracles here already fixed. B-SMALL is caller-supplied native IO input, NOT a guessed encoder output.'),
 ('D-DIGEST','PUBLIC_PROFILE','Public ContentHash/contentDigest representation and accepted algorithm/version syntax need a behavior-only declaration. Required expected digest is independently calculated SHA-256 of exact bytes, per lead clarification; do not use production encode/hash output as its own expected value.'),
 ('D-NATIVE','PUBLIC_PROFILE_AND_REAL_CAPABILITY','Exact observable native receipt API/state fields, protected storage/recovery interface, durable-completion definition per platform, local-provider classification, destination identity binding, and conclusive pre-publication cancellation must be declared. Recovery must prove original actual delivered destination plus exact identities/source/digest/size, never only equal private spool. Current-owner/same-instance check immediately before disclosure; no atomic remote-role/file-IO guarantee invented. Clarify native chooser uniqueness behavior without weakening no overwrite or silently changing user-selected destination.'),
 ('D-METRICS','PUBLIC_PROFILE','Page contract names the five sections and financial semantics, but not full closed metric-key/status/related-ID/null encodings or source-integrity unavailable discriminants. Freeze public field/status map, closing-cut versus post-disposition fields and exact meaning of reserved/pending metrics before wiring. No executor may infer money/category expectations from implementation rows.'),
 ('D-ENCODING','PUBLIC_PROFILE','Public codec entry points/query/requests are known; exact canonical wire shape/error framing, integer/string/ContentHash syntax and constructible valid byte-boundary bodies are not. Provide behavior-only canonical serialization examples/schema. Do not claim an accepted 4096-byte boundary using invalid padding or unknown fields. Oversize rejection and no partial disclosure remain mandatory.'),
 ('D-ERRORS','PUBLIC_PROFILE','Freeze typed error/result discriminants for duplicate ExportId under new operation, current-access denial, missing export, wrong-owner non-disclosure, stale/no-op Finish and malformed inputs. A non-disclosing NotFound versus denial choice is not guessed; logical failure/no mutation oracles here are fixed. No raw exceptions/protected details.'),
 ('D-RECOVERY-AUTH','PUBLIC_BINDING','v1.1 resolves semantics: NEW Begin/Finish and dedicated export-ID READ retain current EXPORT/original-actor rules; exact already-recorded operation replay/operation-identity lookup returns immutable metadata to CURRENT enabled original actor after ordinary grant change, or expressly OPERATION_RESULT_RECOVERY-authorized scoped supervisor with durable recovery audit. Explicit recovery denial and stale/disabled/admission/tenant restrictions still apply. No new action/data/native publication grant. Exact public invocation/result/recovery-audit evidence mapping remains to be frozen; not a request for implementer algorithms. Pre-v1.1 interpretation and hashes are preserved in versions/pre-public-v1.1.'),
 ('D-POLICY','EXECUTION_BINDING','Map frozen grant states/pending/atomic local activation inputs to actual authorized production policy/session boundaries using synthetic qualification provisioning. No fake central server/publication, permanent bearer authority or raw database permission bypass. Public expected before/after activation behavior is already fixed.'),
 ('D-PROVISION','EXECUTION_BINDING','A separately authorized versioned synthetic local qualification provisioning/clock/ID seam and actual upstream command input mapping are required. Use real durable domain services/ledgers and schema, not seeded report DTOs/demo/in-memory repositories or private production data. Missing original feature is a retained local gap, not permission to invent expected source facts.'),
 ('D-PERSISTENCE','EXECUTION_BINDING','Executor must record exact actual production database driver/configuration, authenticated service/handler, read-only aggregate/result/audit/outbox/source observation mapping and fresh-process/connection evidence. This is wiring, not a license to derive or change business expected results. Designer has not inspected schema/source.'),
 ('D-FAULTS','EXECUTION_BINDING','Map each fixed logical before/after-commit, source-read, native-disclosure and response barrier to an observable fault hook in the production path. Prove actual ordering with bounded coordination, not sleeps or mock repository returns. Save exact schedule and invalidate evidence if hook/path differs.'),
 ('D-TRANSPORT','EXECUTION_BINDING_AND_PLATFORM','Real protected same-device adapter and P2pKit admission/authenticated LAN RPC bindings must be recorded for named platform pairs. No unsupported loopback, fake RPC, central relay or in-memory substitute. Record actual production runtime/driver path before executing frozen assertions.'),
 ('D-ROUTES','PUBLIC_SURFACE_INVENTORY','Provide assigned behavior-only inventory of actually exposed report/export/lookup/subscription/diagnostic routes and scoped projections. Do not invent unreachable negative endpoints to claim security coverage or inspect app routing during design.'),
 ('D-UI','PUBLIC_PROFILE_AND_DEVICE_GATE','Actual semantic/accessibility control identifiers, approved Arabic/English wording, native chooser prompts and measurable accessibility/capacity profile are not provided. Fixed status/permission/no-duplicate/focus/RTL expectations may not be weakened; exact labels or numeric touch/contrast thresholds need authorized criteria rather than designer invention.'),
 ('D-PLATFORMS','EXTERNAL_GATE','Named Windows/macOS architectures/installers, Android phone/tablet/provider/OS, physical iPhone/iPad/OS, production drivers, filesystem, storage/power behavior and assistive technology not supplied. All required platform/client/master/native runs remain NOT_RUN. No Linux/JVM/simulator-only evidence may replace them.'),
 ('D-IOS-PROFILE','REQUIRED_NEW_PUBLIC_PROFILE','Current destination enum only DESKTOP_LOCAL_FILE/ANDROID_LOCAL_DOCUMENT. Required iPhone/iPad native local delivery needs a separately authorized behavior-only profile and independent frozen extension; do not map iOS to Android, promise unsupported capabilities or mark requirement NOT_APPLICABLE. iPhone/iPad master roles remain required for other clients too.'),
 ('D-RECOVERY','PUBLIC_PROFILE_AND_EXECUTION_BINDING','Supported coherent LOCAL backup/checkpoint/restore, native receipt retention/migration, delegated local transfer/retirement and exact coverage manifests must be specified/available. No live DB file copying, assumed file replication, secret/key cloning or central recovery execution. Missing tail remains explicit, not automatically executed.'),
 ('D-WIDER-PROFILES','REQUIRED_NEW_PUBLIC_PROFILES','Required period/shift/business-calendar indexes/backfill, same-cut whole-report snapshots, tender details, inventory/cost/expiry, procurement, kitchen/incidents, adjustments/exchanges/deposits and local accounting reports need authentic source/permission/provenance profiles. Five current sections do not satisfy them. Freeze independent detailed extensions, retaining numeric original oracles and all141 obligations.'),
 ('D-TIMEZONE','PUBLIC_EXECUTION_CONFIGURATION','Fixture explicitly selects Africa/Cairo and04:00 operational cutoff on2026-01-15. Freeze qualified timezone data/version and actual authenticated posting provenance for a future period report. Do not substitute cash-session date or current wall clock for absent paid-document posting index.'),
 ('D-ACCOUNTING','OWNER_BUSINESS_MAPPING','Actual company account/tax/recognition mappings, fiscal-adjustment treatment and local batch format/version are not specified. No invented debit/credit labels, legal valuation or revenue-recognition decision. Preserve operational amounts/categories and require separately authorized independently designed mapping oracles.'),
 ('D-LEGAL','OWNER_EXTERNAL_FACTS','Launch legal entity/regime, product tax classification, legal rounding, retention and fiscal/provider credentials/environments remain unspecified. Illustrative14% fixtures are arithmetic examples, not legal rates. All affected external qualification NOT_RUN; no real terminal/provider or central action.'),
 ('D-CAPACITY','PUBLIC_PLATFORM_PROFILE','Named production hardware/load and platform memory budgets not frozen. Record retained resource counts and supplied bounds; do not manufacture numeric capacity claims or remove required platforms. Original Q-PERF targets remain retained gates, not measured facts.'),
 ('D-OWNER-HANDSON','OWNER_GATE','Owner hands-on local testing and explicit approval have not occurred in this design. No local-complete/READY claim from design artifacts; executor unassigned and every case NOT_RUN.'),
 ('D-CENTRAL-HOLD','EXPLICIT_HOLD','Both central implementation AND central verification remain HELD until owner local hands-on test and explicit approval. No central services/fakes, network, Git, remote push/publication/deployment/live migrations in this task. Mixed original scenarios retain all local obligations; central variants do not become passes.'),
]
dependency_records=[]
for did,kind,description in DEPENDENCIES:
 dependency_records.append({'id':did,'kind':kind,'description':description,'status':'OPEN_NOT_RUN' if kind!='EXPLICIT_HOLD' else 'HELD_NOT_RUN','question_boundary':'Only public intended behavior/observable contract or legitimate execution environment; never implementer algorithms/reasoning.','affected_cases':[c['id'] for c in CASES if did in c['dependencies']],'resolution_rule':'Clarification that adds/changes inputs/expected results requires new independent version and lead freeze before execution. Executor wiring cannot alter or weaken current oracles.'})
write('dependencies.json',{'status':'NOT_RUN','dependencies':dependency_records})

BINDING_PUBLIC={
 'STAGE':('Real protected client durable pending-operation journal','Persist exact case identities/semantic bodies before dispatch; durability inspected after ungraceful restart.'),
 'OBSERVE_STAGING':('Read-only client durable identity observation','Record that staging precedes first dispatch; no application behavior stub.'),
 'BEGIN':('com.ukkera.pos.sales.store.LocalBranchReportExportCodecV1.command / sales.branch-report-export/v1','LocalBranchReportExportRequestV1.Begin(exportId,query,nativeReceiptId,destination), using durably staged operationId; actor/tenant from authenticated boundary.'),
 'FINISH':('com.ukkera.pos.sales.store.LocalBranchReportExportCodecV1.command / sales.branch-report-export/v1','LocalBranchReportExportRequestV1.Finish(exportId,expectedRevision,nativeReceiptId,outcome,file), with original staged operationId and genuine native observation where this is native workflow evidence.'),
 'LOOKUP_AUDIT':('com.ukkera.pos.sales.store.LocalBranchReportExportCodecV1.read / sales.branch-report-export.read/v1','Metadata-only read(exportId); Recorded(view) or NotFound/non-disclosing denial; current original actor/EXPORT.'),
 'READ_PAGE':('com.ukkera.pos.sales.store.LocalBranchReportReadCodec.request / sales.branch-report.read/v1','LocalBranchReportQueryV1(section,after,limit,delivery); real authenticated master transaction; observe outer ReadReply.Data.branchRevision/observedAt and exact lifetime.'),
 'ENCODE':('com.ukkera.pos.sales.store.LocalBranchReportCsvV1.encodePage','Actual EXPORT page plus actual outer branchRevision/observedAt; independent semantic parse and separate public byte profile D-CSV. No encode(actual)==encode(expected) circular oracle.'),
 'LOOKUP_OPERATION':('Actual normal authenticated historical operation-result recovery; BLUEPRINT operation.get and public v1.1','Recover only original immutable metadata for exact recorded stable operation identity. CURRENT enabled original actor after ordinary grant change, or expressly permitted/scoped supervisor with durable recovery audit; explicit denial/stale/disabled/admission/scope checks apply. Never a NEW command/export-ID READ/data/native grant. Exact public schema D-RECOVERY-AUTH/D-ERRORS; no unrestricted result-table read as auth proof.'),
 'RECOVERY_DENIAL_VARIANT':('Actual historical recovery authorization boundary and exact recorded replay path','Use explicit v1.1 denial principal fixtures through current real auth, not fake denied values. Preserve immutable recorded results while denying their disclosure.'),
 'RECOVERY_UNRECORDED_VARIANT':('Actual durable command precommit abort plus current authorized operation-identity lookup','Conclusive no recorded result is a setup fact observed on real production persistence. Grant removal makes subsequent same-ID submission NEW work, not historical recovery; no operator-generated identities or fake not-found handler.'),
 'NATIVE_RECOVERY_VARIANT':('Actual protected native receipt/destination recovery with independently tampered synthetic evidence','Begin with real unknown receipt state, change exactly the named synthetic identity/content/destination condition, inspect actual native recovery and no file write. Equal private spool cannot qualify positive completion.'),
 'SNAPSHOT':('Independent read-only durable source/result/audit/outbox observations','Fresh actual production connection/process. Map storage fields once without deriving expected numeric values from production formulas; independent expected fixtures remain authoritative.'),
 'NATIVE_WRITE':('Actual platform local chooser/spool/receipt/current-owner/disclosure implementation','Input exact page bytes/cut/identities; fresh same-instance current-owner check immediately before disclosure; actual durable native receipt and selected destination; no overwrite/open/upload.'),
 'READBACK_NATIVE':('Independent OS-level read-only selected destination inspection','After real completion/reopen, verify exact bytes/count/SHA-256, original destination identity and receipt. Inspection is executor action, never app automatic opening.'),
 'RECOVER_NATIVE':('Actual protected native delivery recovery boundary','No write/regenerate/republish: verify exact original receipt/actor/source/file/destination and independently established completion. Equal private staging file is insufficient.'),
 'ACTIVATE_LOCAL_POLICY':('Actual authorized LOCAL policy activation/session invalidation boundary','Use prepared synthetic qualification policy package. This does not exercise or emulate a central publisher.'),
 'SOURCE_COMMAND':('Actual production upstream domain command(s) named in action/fixture','Create/modify authoritative source evidence through real command transaction(s), never report DTO seeding; exact existing public payload binding D-PROVISION.'),
 'LOCAL_BACKUP':('Supported real coherent LOCAL checkpoint/backup workflow','Read coherent cut and complete required identities/results/source state; no central copy or guessed raw live-file copy.'),
 'LOCAL_RESTORE':('Supported real LOCAL restore/delegated recovery workflow','Respect active-authority checks, historical actor preservation, fresh authentication, native external-file uncertainty and missing-tail disclosure.'),
}

# High-level flow bindings are explicitly expanded NOW, at design time. A later
# executor may not silently omit a stage or infer its own action IDs/order.
FLOW_STEPS={
 'RUN_TO_AUDIT_BEGIN':['UI explicit local destination selection','durably stage original export/native receipt/Begin/Finish identities','actual authenticated Begin dispatch','recover original Begin result if uncertain','observe REQUESTED revision0; stop'],
 'RUN_TO_PRIVATE_SPOOL':['UI explicit local destination selection','durably stage original identities','actual authenticated Begin and recover original result','fresh actual EXPORT read after Begin with outer cut/time','validate selected query and current interactive lifetime','encode exact page through production encoder','durably retain protected private spool/native receipt; stop before disclosure'],
 'RUN_TO_NATIVE_COMPLETE':['UI explicit local destination selection','durably stage original identities','actual authenticated Begin and recover original result','fresh actual EXPORT read after Begin with outer cut/time','validate selected query and current interactive lifetime','encode production page or explicitly named native-adapter fixture bytes','durable private spool/receipt','same-instance current-original-owner check immediately before disclosure','actual native local create/publication without overwrite','independent actual native completion/receipt verification','stop at action-specific pre/post-Finish boundary'],
 'RUN_TO_NATIVE_UNCERTAIN':['UI explicit local destination selection','durably stage original identities','actual authenticated Begin and recover original result','fresh actual EXPORT read after Begin with outer cut/time','validate selected query/current lifetime and encode actual page or named native input','durable private native spool/receipt','same-instance current-owner check immediately before disclosure','apply action-specified actual native write/completion-loss fault','retain original receipt and truthful unknown observation','if action specifies UNKNOWN revision1, actual original Finish UNKNOWN with genuine optional metadata; otherwise stop before Finish'],
 'UI_EXPORT':['actual sign-in/current report selection','explicit user Export intent and supported local chooser','durably stage original identities','actual Begin/recovery','fresh actual EXPORT read/cut/time','exact selected-query/current-owner validation','production encoding/private durable spool','native same-instance current-owner check','actual native create/completion receipt','actual Finish or truthful audit-pending recovery','independent file and durable audit readback'],
}

def explicit_substeps(action):
 bid=action['binding_id']; inp=action['inputs']; steps=[]
 if bid in FLOW_STEPS:
  steps += FLOW_STEPS[bid]
 # Compound lists carry individual stable IDs now, never generated by an executor.
 for key in ['procedures','events','effects','experiments','cases','subsequent_outcomes','commands','paths','states','gesture_variants','variations','variants','sequence','exports','rows']:
  val=inp.get(key)
  if isinstance(val,list):
   for x in val:
    steps.append({'dimension':key,'value':x})
 if bid=='RACE':
  for key in ['first','second','third','release']:
   if key in inp: steps.append({'ordered_stage':key,'value':inp[key]})
 if not steps: steps=[{'procedure_or_business_action':bid,'input_binding':'parent exact inputs'}]
 return [{'id':action['id']+f'.S{i:02d}','step':step,'status':'NOT_RUN'} for i,step in enumerate(steps,1)]

for c in CASES:
 c['fixtures']=list(dict.fromkeys(c['fixtures']))
 for action in c['actions']:
  action['explicit_substeps']=explicit_substeps(action)
  # Exact new-negative-attempt IDs are fixed here rather than chosen by executor.
  if action['binding_id']=='ATTEMPT_BOUNDARIES':
   action['explicit_boundary_attempts']=[{'id':action['id']+f'.P{i:02d}','procedure':proc,'original_export_target':'$export','fresh_begin_only_identities':{'operation':uid(action['id']+'/'+str(i)+'/begin'),'export':uid(action['id']+'/'+str(i)+'/export'),'receipt':uid(action['id']+'/'+str(i)+'/receipt')},'status':'NOT_RUN'} for i,proc in enumerate(action['inputs'].get('procedures',[]),1)]
   for attempt in action['explicit_boundary_attempts']:
    proc=attempt['procedure'].lower()
    attempt['recorded_recovery_operation_target']=c['identities']['begin'] if c['id']=='RXF-005' else c['identities']['finish1']
    attempt['new_finish_operation_target']=c['identities']['other_finish']
    attempt['original_finish_operation_target']=c['identities']['finish1']
    attempt['query_if_data_or_begin']=action['inputs'].get('query',c['default_query'])
    attempt['destination_if_begin']='DESKTOP_LOCAL_FILE'
 for assertion in c['assertions']:
  assertion['observation_action_ids']=[a['id'] for a in c['actions']]
  assertion['evaluation_rule']='Evaluate once on immutable per-action/substep observations after the full case schedule. Named before/after/variant states in the exact expectation refer to their recorded checkpoints; do not replace earlier observations with the final latest state or execute every assertion after every action.'

observed_binding_ids=sorted({a['binding_id'] for c in CASES for a in c['actions']})
binding_records=[]
for bid in observed_binding_ids:
 if bid in BINDING_PUBLIC:
  symbol,rule=BINDING_PUBLIC[bid]
 elif bid in FLOW_STEPS:
  symbol='Actual application/native ordered flow; steps expanded per action'
  rule='Use explicit action/substep IDs and stage order; actual codecs/auth/transactions/native IO, not a fake whole-flow return.'
 elif bid.startswith('UI_') or bid in ['SESSION_CHANGE','RELEASE_CALLBACK','OBSERVE_FLOW']:
  symbol='Actual installed CMP/native UI and current session/lifecycle; D-UI exact semantic binding'
  rule='Send named touch/key/gesture/session/lifecycle events to actual app. Observe protected state, native effects and production requests; no isolated reducer/demo as E2E evidence.'
 elif any(x in bid for x in ['FAULT','RACE','BARRIER','CANCELLATION','RESPONSE_']) or bid in ['CLEAR_FAULT','RESTART','CONNECTION_CHANGE','NETWORK','REPEAT_SCHEDULE']:
  symbol='Deterministic local fault/scheduler/OS/network harness around actual production boundary'
  rule='Frozen logical schedule and individual substep IDs are authoritative. Record actual hook/device/order; no sleeps as race oracle, blanket retries or substitution of positive real dependency. D-FAULTS/PLATFORMS.'
 elif bid in ['MALFORMED_REQUEST','RETRY_CHANGED_BODY','ATTEMPT_BOUNDARIES','FINISH_VARIANT','TERMINAL_VARIANT','FILE_BOUNDARY_VARIANT','BOUNDS_GATE','BOUNDARY_RUN','SCOPE_MATRIX']:
  symbol='Actual published protected read/command/lookup/native boundary selected by parent exact input'
  rule='Bind named procedure variants to actual protocol, not nonexistent endpoints. Exact action and assertion IDs retained; D-ENCODING/ERRORS/METRICS unresolved details cannot be inferred to fit code.'
 elif bid in ['WIDER_REPORT_GATE','WIDER_REPORT_QUERY','REQUIRED_PLATFORM_GATE','REQUIRED_EXTERNAL_GATE','EVIDENCE_GATE','UPGRADE_GATE','LOCAL_HANDOVER_GATE']:
  symbol='Explicit retained required local or held external gate; missing new public source/profile remains NOT_RUN'
  rule='No substituted bounded page, guessed financial/legal output, unavailable-as-pass, or central execution. Freeze authorized public extension before execution where needed.'
 elif bid in ['RESET','NATIVE_PREPARE','SEED_AUDIT_SEQUENCE','AUDIT_STATE_MATRIX','LOCAL_FRESHNESS_FIXTURE']:
  symbol='Versioned synthetic fixture setup / actual durable protocol setup'
  rule='Use explicit fixture and original staged IDs with real authorized production paths. Reset isolated environment independently; never mutate production data, seed result DTOs as source proof, or change expected values.'
 elif bid=='OBSERVE_LOGS':
  symbol='Future execution-only redacted local evidence observer'
  rule='Designer does not read logs. Executor inspects actual bounded synthetic execution logs for forbidden disclosure; no secrets/transcripts sent externally.'
 elif bid=='PLATFORM_NATIVE_RUN':
  symbol='Named actual installed native platform, local chooser/durable file receipt and physical lifecycle'
  rule='Each named case/event has explicit substep ID. Record model/OS/architecture/driver/destination permission; all required unexecuted platforms remain NOT_RUN.'
 else:
  symbol='Actual production public behavior boundary named by exact action input; unresolved mapping'
  rule='Requires explicit public/executor wiring record before execution. No invented implementation oracle or substituted fake.'
 binding_records.append({'id':bid,'public_or_observable_boundary':symbol,'wiring_rule':rule,'status':'NOT_RUN','implementation_path':'NOT_EXPOSED','executor_binding_path':None,'action_ids':[a['id'] for c in CASES for a in c['actions'] if a['binding_id']==bid]})

platforms=['Windows','macOS','Android','iPhone','iPad']
platform_pairs=[]
for master in platforms:
 for client in platforms:
  platform_pairs.append({'id':'PAIR-'+master.upper()+'-'+client.upper(),'master':master,'client':client,'adapter':'protected same-device' if master==client else 'real admitted P2pKit local RPC','native_destination':'DESKTOP_LOCAL_FILE' if client in ['Windows','macOS'] else ('ANDROID_LOCAL_DOCUMENT' if client=='Android' else 'REQUIRED_SEPARATE_IOS_PROFILE'),'required_cases':['RXF-001','RXF-004','RXF-010','RXF-018','RXF-029','RXF-053','RXF-054'],'status':'NOT_RUN','gate':'physical role/driver/native evidence; iPhone/iPad cannot be substituted by simulators or omitted','central':'HELD_NOT_RUN'})

write('bindings.json',{
 'schema':'frozen-design-observable-bindings/v1','status':'NOT_RUN','executor':'UNASSIGNED',
 'resolution_rules':[
  '$export/$receipt/$begin/$finish1/$finish2/etc are the explicit UUIDs in that case.identities, never new identities on retry. Each independent reset variant retains its designated original identities; no collisions across a shared live branch run.',
  'R0/R_BEGIN/R_SOURCE/R_FINISH are captured input coordinates at the exact frozen boundaries. Strict ordered advancement and exact retained equality to R_SOURCE are the fixed relational oracle; no global revision numeric step is inferred from implementation or separate epoch/sequence. Audit revisions0/1/2 are exact independent public expectations.',
  'Fixture references are exact expectations in fixtures.json, not prompts for executor-calculated business outcomes. All money assertions use integer EGP minor units and real source records.',
  'Every parent action and explicit substep already has a stable ID. Attach execution observations to these IDs and each assertion ID. Do not infer an undocumented action order or silently omit a compound variant.',
  'Wiring may map frozen logical observables to actual production schema/UI/procedures and provide evidence. If a required public semantic/wire/native detail is absent, keep NOT_RUN and resolve dependency before execution. Any expectation change requires new independent design/version/freeze, never edit this submission.',
  'Use actual registered production read/command handlers, local auth/admission/session/policy checks, actual SQLite driver and real native receipt/selected destination for the claimed layer. Positive proof cannot use mocks/demo/seeded projection/in-memory stores.',
  'No central implementation OR verification in this task. Original N0 central-reachable and central-provider variants remain held; N2 is the primary executable future local qualification profile.',
 ],
 'argument_partition':{
  'READ_PAGE_request_only':['section','after','limit','delivery'],
  'BEGIN_request_only':['exportId','query','nativeReceiptId','destination'],
  'FINISH_request_only':['exportId','expectedRevision','nativeReceiptId','outcome','file'],
  'LOOKUP_AUDIT_request_only':['exportId'],
  'transport_and_staging_context':['operationId','actual authenticated device/session/actor/master lifetime'],
  'not_wire_fields':'clock, fixture, client, actor, phase, capture, stop, dispatch_mode, reset_each, fault/schedule and all explanatory fields are test-harness inputs, never invented query/command fields. Explicit query object, when present, is exact. Missing query components inherit public defaults (after=null,limit=5,delivery=VIEW) unless case.default_query/explicit action says EXPORT.',
  'synthetic_identity_seam':'Stable deterministic test IDs are qualification inputs only; production generation still follows its required secure ID contract. No arbitrary rewrite of database identities or use of test credentials in release.',
 },
 'public_bindings':binding_records,
 'explicit_action_map':[{'case_id':c['id'],'action_id':a['id'],'binding_id':a['binding_id'],'substep_ids':[s['id'] for s in a['explicit_substeps']],'assertion_ids':[e['id'] for e in c['assertions']],'status':'NOT_RUN'} for c in CASES for a in c['actions']],
 'platform_profiles':{
  'ALL_LOCAL_BOUNDARIES':'All five required master/client platforms, protected same-device and real admitted local RPC as applicable. Native proof on current desktop/Android profile; iOS native delivery is a required new-profile gate, not omitted.',
  'NATIVE_DESKTOP_AND_ANDROID':'Actual Windows/macOS DESKTOP_LOCAL_FILE and Android phone/tablet ANDROID_LOCAL_DOCUMENT. Five master roles still apply; no cross-platform claim from one OS.',
  'ALL_REQUIRED_PHYSICAL':'Windows,macOS,Android phone/tablet,physical iPhone,physical iPad; named driver/filesystem/OS/lifecycle/accessibility evidence required.',
 },
 'required_master_client_pairs':platform_pairs,
 'execution_record_template':{'case_id':None,'action_id':None,'substep_id':None,'assertion_id':None,'fixture_version':None,'candidate_source_revision':None,'dirty_diff_identity':None,'build_artifact_sha256':None,'schema_protocol_dependency_lock':None,'actual_production_paths':None,'driver_OS_device_role':None,'network_fault_schedule':None,'current_actor_branch_policy':None,'independent_observed_value':None,'expected_frozen_reference':None,'evidence_local_reference':None,'executor':None,'independent_reviewer':None,'status':'NOT_RUN','blocked_dependency':None},
})

write('cases.json',{
 'schema':'independent-report-export-test-design/v1','design_version':DESIGN_VERSION,'designer':DESIGNER,'implementer':'NOT_EXPOSED','executor':'UNASSIGNED','status':'NOT_RUN','freeze_state':'HOLD_FOR_LEAD_VERSIONED_FREEZE','application_test_execution_performed':False,'central_implementation_and_verification':'HELD_UNTIL_OWNER_HANDS_ON_AND_EXPLICIT_APPROVAL',
 'prior_version':'versions/pre-public-v1.1/manifest.json','amendment_rationale':'AMENDMENT-v1.1.md; no prior expected result deleted; original snapshot hashes retained.',
 'scope':'95 independent business/E2E, actual production integration/fault/native obligations and explicitly retained wider/external gates. Not all cases are executable until declared public bindings/platforms exist. No current implementation capability is claimed or inspected.',
 'cases':CASES,
})

# Carry the original register intact. Report-consumption coverage is explicitly
# PARTIAL and cannot turn any of its 141 complete business scenarios green.
with (ORIGINAL/'POS_TEST_TRACEABILITY.csv').open(newline='') as f:
 original_rows=list(csv.DictReader(f))
assert len(original_rows)==141
scenario_ids={r['scenario_id'] for r in original_rows}
assert len(scenario_ids)==141
for c in CASES:
 assert set(c['original_scenario_ids']) <= scenario_ids, c['id']

linkage=[]
for r in original_rows:
 linked=[c['id'] for c in CASES if r['scenario_id'] in c['original_scenario_ids']]
 central='CENTRAL' in r['required_platform_roles']
 linkage.append({
  'scenario_id':r['scenario_id'],'status':'NOT_RUN','original_verbatim_row':r,
  'local_obligation_retained_verbatim':r['required_observable_result'],
  'required_original_trigger_retained_verbatim':r['trigger'],
  'local_coverage_classification':'PARTIAL_REPORT_CONSUMPTION_OR_CROSS_CUTTING_ASSERTIONS_ONLY' if linked else 'RETAINED_LOCAL_UPSTREAM_OBLIGATION_OUTSIDE_BOUNDED_REPORT_DESIGN',
  'this_design_case_ids':linked,'original_scenario_complete':False,
  'required_local_work':'All original valid/negative/scope/stale/retry/concurrent/pre-post-commit/session/restart/restore variants and real source business effects remain required. A correct export/audit of a synthetic source does not prove that whole original feature.',
  'original_required_layers':r['required_layers'],'original_required_platform_roles':r['required_platform_roles'],'original_network_failure_profiles':r['required_network_failure_profiles'],
  'central_boundary':{'classification':'MIXED_LOCAL_WITH_HELD_CENTRAL_VARIANTS' if central else 'LOCAL_OBLIGATIONS_RETAINED','central_execution':'HELD_NOT_RUN' if central else 'NO_CENTRAL_VARIANT_CLAIMED','reason':'Owner local-only phase: do not drop local branches/permissions/source/recovery/financial obligations because original row also lists central; no central implementation or verification.'},
  'designer':DESIGNER,'component_implementer':'NOT_EXPOSED','executor':'UNASSIGNED',
  'tested_revision':None,'environment':None,'observed_result':None,'evidence':None,
 })
write('original141-linkage.json',{'schema':'original141-preservation/v1','original_source':str(ORIGINAL/'POS_TEST_TRACEABILITY.csv'),'original_register':str(ORIGINAL/'POS_ACCEPTANCE_SCENARIOS.md'),'status':'NOT_RUN','count':141,'coverage_warning':'No original scenario is passed or claimed complete by this scoped design. Every original row/trigger/outcome/variant/platform/evidence field is preserved verbatim; original NOT RUN notation is unchanged inside source rows.','rows':linkage})

quality_text=(ORIGINAL/'POS_TEST_AND_QUALITY_PLAN.md').read_text()
gates=[]
for line_no,line in enumerate(quality_text.splitlines(),1):
 if line.startswith('| Q-'):
  cols=[x.strip() for x in line.split('|')[1:-1]]
  gid=cols[0].split(':',1)[0]
  linked=[c['id'] for c in CASES if gid in c['engineering_gate_ids']]
  central_only=gid.startswith('Q-BE-') and gid!='Q-BE-09'
  gates.append({'id':gid,'original_label':cols[0],'original_requirement_verbatim':cols[1],'source':str(ORIGINAL/'POS_TEST_AND_QUALITY_PLAN.md')+':'+str(line_no),'status':'NOT_RUN','this_design_case_ids':linked,'classification':'CENTRAL_ONLY_HELD' if central_only else ('MIXED_LOCAL_UI_SCOPE_AND_HELD_CENTRAL' if gid=='Q-BE-09' else ('PARTIAL_SCOPED_LOCAL_DESIGN' if linked else 'RETAINED_WIDER_LOCAL_ENGINEERING_GATE')),'warning':'No structural/source/build-only pass. Applicable broader original gate variants still required; central execution remains HELD.','executor':'UNASSIGNED','evidence':None})
gate_ids={g['id'] for g in gates}
for c in CASES: assert set(c['engineering_gate_ids']) <= gate_ids, (c['id'],set(c['engineering_gate_ids'])-gate_ids)
write('engineering-gates.json',{'status':'NOT_RUN','gates':gates,'platform_matrix_source':str(ORIGINAL/'POS_TEST_AND_QUALITY_PLAN.md')+' §14','platform_evidence':'All required platform/client/master/native/physical/assistive obligations retained; unexecuted remain NOT_RUN, never waived by current profile.'})

read_paths=[
 'AGENTS.md','requirements/OWNER-DIRECTIVE.md','requirements/original-manifest.json',
 'requirements/original/POS_ACCEPTANCE_SCENARIOS.md',
 'requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md',
 'requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md',
 'requirements/original/POS_OPERATIONAL_SPECIFICATION.md',
 'requirements/original/POS_TEST_AND_QUALITY_PLAN.md',
 'requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md',
 'requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md',
 'requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md',
 'requirements/original/POS_OPEN_DECISIONS_REVIEW.md',
 'requirements/original/POS_TEST_TRACEABILITY.csv',
 'contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.md',
 'contracts/LOCAL-BRANCH-REPORT-PAGE-v1.md',
 'contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.1.md',
]
manifest=json.loads((QA/'requirements/original-manifest.json').read_text())
original_hashes={f['path']:f['sha256'] for f in manifest['files']}
read_records=[]
for rel in read_paths:
 p=QA/rel; data=p.read_bytes(); digest=hashlib.sha256(data).hexdigest()
 verified=None
 if rel.startswith('requirements/original/'):
  verified=(digest==original_hashes[rel.removeprefix('requirements/original/')])
  assert verified, 'Original mirror hash mismatch: '+rel
 read_records.append({'absolute_path':str(p),'sha256':digest,'bytes':len(data),'original_manifest_match':verified,'inspection':'Requirement/contract text and/or selected headings/sections only. Technology guide inspected for headings only; no implementation source. Exact read paths recorded even for heading scans.'})
assert next(r['sha256'] for r in read_records if r['absolute_path'].endswith('/contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.md'))=='7d1ca3820dfeb97ef58d8c42658a729e6190df8d393198b78b35282abe39523b'
assert next(r['sha256'] for r in read_records if r['absolute_path'].endswith('/contracts/LOCAL-BRANCH-REPORT-PAGE-v1.md'))=='28c2697343259910e323b793a5bfde5d9afb93cad1c1cba81a3bb9866001037f'
assert next(r['sha256'] for r in read_records if r['absolute_path'].endswith('/contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.1.md'))=='c6de620917cc5b509a8996286d550faaf3381e0fc2d510f4874defb0b07c6dee'
write('SOURCE-READS.json',{
 'designer':DESIGNER,'implementer':'NOT_EXPOSED','executor':'UNASSIGNED','source_authority_original_path':'/root/projects/ukkera/ukkera-pos-agent-handoff-2026-10-21','permitted_mirror':str(ORIGINAL),'original_authority_directly_read':False,'read_files':read_records,
 'additional_public_message':'Only the lead-assigned requirements/observable clarification transcribed into PUBLIC-CLARIFICATIONS.md. No implementation algorithms/messages/reasoning were solicited or inspected.',
 'own_output_read_inventory':'Own design_builder.py and generated artifacts are read only for design formatting/hash/structural inspection. Their exact paths/hashes are included in submission-manifest.json; no other designers outputs read.',
 'isolation_attestation':{
  'boundary':'INSTRUCTION_ENFORCED_NOT_OS_SANDBOX',
  'read_only_inputs':'Only the expressly listed QA instructions, original requirements/manifest, assigned public behavior contracts and own output. Original hashes verified against permitted manifest.',
  'never_inspected':['application checkout/source/diffs/tests','plan-review','implementation mirrors','other test designs','execution/wiring/build logs/evidence','excluded BACKEND_ARCHITECTURE_REVIEW.md body','excluded backend-review/generator-verification.json body','implementation algorithms or reasoning','Git/network/central services','live data/secrets'],
  'never_executed':['application builds/tests','application/central runtime or migrations','network requests','Git commands','other agents/delegation'],
  'writes_only':str(OUT),
  'design_tooling_only':'Python artifact formatting, independent literal arithmetic/hash generation, source-hash and structural consistency checks are not application test execution. No evidence statuses promoted.',
  'strength_limit':'All agents share filesystem; no OS sandbox isolation is claimed. This attestation is instruction-compliance based, not kernel-enforced proof.',
 },
 'status':'NOT_RUN','freeze_state':'HOLD_FOR_LEAD_VERSIONED_FREEZE',
})

all_action_ids=[a['id'] for c in CASES for a in c['actions']]
all_substep_ids=[s['id'] for c in CASES for a in c['actions'] for s in a['explicit_substeps']]
all_assertion_ids=[e['id'] for c in CASES for e in c['assertions']]
assert len(CASES)==95 and len({c['id'] for c in CASES})==95
assert len(set(all_action_ids))==len(all_action_ids)
assert len(set(all_substep_ids))==len(all_substep_ids)
assert len(set(all_assertion_ids))==len(all_assertion_ids)
assert all(c['status']=='NOT_RUN' for c in CASES)
assert {d for c in CASES for d in c['dependencies']} <= {d[0] for d in DEPENDENCIES}
assert {f for c in CASES for f in c['fixtures']} <= {f['id'] for f in fixture_list}
write('DESIGN-STRUCTURE.json',{'kind':'DESIGN_ARTIFACT_STRUCTURE_ONLY_NOT_APPLICATION_TEST_EVIDENCE','case_count':len(CASES),'explicit_action_count':len(all_action_ids),'explicit_substep_count':len(all_substep_ids),'explicit_assertion_count':len(all_assertion_ids),'original_scenario_rows_preserved':len(linkage),'original_gate_rows_retained':len(gates),'master_client_pairs_retained':len(platform_pairs),'all_case_statuses':'NOT_RUN','application_tests_executed':0,'builds_executed':0,'central_work_executed':0,'freeze_state':'HOLD_FOR_LEAD_VERSIONED_FREEZE'})

print('Requirements design formatted only; no application tests/builds executed.')
print(json.dumps({'cases':len(CASES),'actions':len(all_action_ids),'substeps':len(all_substep_ids),'assertions':len(all_assertion_ids),'original141':len(linkage),'gates':len(gates)}))
