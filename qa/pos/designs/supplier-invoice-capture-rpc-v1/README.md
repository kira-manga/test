# Supplier-invoice capture RPC — frozen design version 1

Status: **NOT RUN**. This version contains **27 cases**, ICR-01 through ICR-27.
Cases, fixtures, assertions and expected results are frozen before executor wiring.
The source is a specification, not evidence of implementation, execution or acceptance.
Preserve version 1 when adding a separately justified correction.

## Frozen scope

SCOPE-1. An explicitly selected bounded capture profile belongs to the admitted,
authenticated, retained original additional Client of its actual branch Master.
Authentication availability, transport readiness and received grants do not make
business capabilities available. Missing production integration is unavailable.

SCOPE-2. The profile permits bounded supplier-invoice page/detail reads, including
earlier invoice formats and capture-only formats; bounded existing-PO context;
and the supplier/SKU reference reads necessary to select actual company goods.
It does not grant arbitrary configuration reads, scans or export. Cost/financial
fields require their distinct current cost-view permission.

SCOPE-3. The sole admitted mutation saves the supplier's actual unmatched,
unapproved invoice claim. Internal PO/allocation association is optional and
distinct from literal supplier invoice/PO/item references. Preserve actual SKU,
purchase/base units, conversion snapshot, quantities and amounts. PO values
cannot replace the claim. Current authoritative catalog/company qualification
still governs selection of real goods.

SCOPE-4. Capture creates no physical receipt, stock or reservation movement,
valuation change, PO fulfillment/billing/settlement progress, receipt allocation,
payment, payable, credit, spending approval or financial approval. Association
does not consume an allocation. PO approval, supplier/configuration mutation,
legacy invoice record/match/settlement/credit and physical workflows are excluded,
even if the employee has broader grants elsewhere.

SCOPE-5. Execution, reads, original lookup/recovery, controls and retained-result
release use current Master employee/session/device/policy/resource authority.
Cached Client grants and historical success are never current authority. Reject
wrong actor, session, device, branch, profile, selected original and actual physical
lifetime; preserve previously committed facts and unresolved originals.

SCOPE-6. Durably stage the original operation in its genuine actor/device/branch
intent owner before dispatch. Durably retain a qualified original result before
presentation and acknowledgement. Delivery/decode/storage/cancellation uncertainty
is never absence and never permission for automatic resubmission. Explicit lookup
recovers that saved original. ACK clears only its eligible displayed Client result;
restart preserves unresolved originals and does not automatically log in or submit.

SCOPE-7. Use the same shared workflow on Windows, macOS, Android, iPhone and iPad,
with genuine platform custody, keys and lifecycle integration. Android is API24+.
Central implementation and verification remain held.

These bounded requirements record the assigned behavior. The supplier-only
mutation scope and supplier-only name/page limits in SW are not imported.
The complete purchasing system and all original scenarios remain required outside
this design; this source does not claim to cover them completely.

## Sources and citations

References in cases use the following project-relative sources and section/ID
citations. No application source, implementation explanation or runtime outcome
is an oracle.

| Alias | Source |
| --- | --- |
| SCOPE | This README, Frozen scope SCOPE-1–7 |
| SC | qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md |
| PUR | qa/pos/requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md |
| DC | qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md |
| ARCH | qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md |
| POL | qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md |
| Q | qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md |
| MA | qa/pos/requirements/OWNER-MASTER-AUTHORITY.md |
| OD | qa/pos/requirements/OWNER-DIRECTIVE.md, Test-design separation |
| DV | qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md |
| READ | qa/pos/contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md |
| IDENT | qa/pos/contracts/LOCAL-RPC-IDENTITY-v1.md, Required behavior |
| PHYS | qa/pos/contracts/LOCAL-RPC-PHYSICAL-SESSION.md, Observable requirements |
| SW | qa/pos/contracts/local-supplier-rpc-workflow-v1.md; general identity, custody, original recovery and compatibility requirements only |
| AA | qa/pos/contracts/local-application-authentication-attachment-v1.md |
| AX | qa/pos/contracts/local-rpc-authentication-exchange-v1.md |
| BRC | qa/pos/contracts/local-business-rpc-request-carrier.md |
| BRO | qa/pos/contracts/local-business-rpc-request-cleanup.md |

F13 is mapped through IDENT and PHYS, which explicitly cite that gate. Applicable
original quality gates are listed on individual cases. Source-manifest.json
records the versioned specification sources; fixtures.json contains synthetic,
transport-neutral business data.

## Fixture and oracle rules

Fixture keys denote logical facts, not invented production field names, query
selectors, permissions or codecs. The executor maps them to documented public
types without changing the facts. Production authentication must issue its own
qualified credentials. The deterministic 52-byte carrier fixture exercises
supporting ownership only and never authenticates an employee.

Each case starts from F0 unless it explicitly retains an earlier result or changes
one stated field. Independent committed read/ledger views must establish the
baseline and final facts; returned success alone is insufficient. Repeated
variants use separate resets, except explicit duplicates/recovery of one original.
R-original denotes the actual newly assigned capture record ID and result version,
retained once and compared exactly on every subsequent qualified observation.

Use exact decimal/rational arithmetic. C0/C1 contain 3 cartons × 12 each = 36 each
at EGP125/carton, giving EGP375.00; and 2.500000 kg × EGP40.12/kg =
EGP100.30. Total claimed EGP475.30 = 47530 minor units. PO-A contains
2 older cartons × 10 each = 20 each and EGP200.00. Never add quantities of
different dimensions into a single quantity.

N0 means the entire F0 business baseline is unchanged. N1 permits exactly one new
capture document with the exact claim, one durable original operation result and
its atomic audit/journal/outbox obligation; all F0 receipt, inventory, allocation,
PO progress, cash, advance, payment, payable, credit and approval facts remain
unchanged. Physical row counts of an audit/outbox implementation are not prescribed:
there is one logical original commit, with no duplicate effect or obligation.
Security audit events on rejected requests are allowed; they are not business effects.

Original status words COMMITTED, REJECTED, IN_PROGRESS, NOT_RECORDED and
OUTCOME_UNKNOWN denote the semantics in DC §5.3. They do not invent a new wire
descriptor. A denial has no private record, amount, credential or diagnostic
payload beyond its explicitly authorized safe error projection. Where READ
permits filtering or refusal, the exact oracle is zero cost/financial disclosure,
not a guessed error spelling.

## Layers, variants and evidence

ICR-01–24 and ICR-27 require relevant production persistence/RPC/application
integration (Q L2/L3/L4/L5). Controlled identity, decoder, arithmetic, lifecycle or
port runs may support them but cannot satisfy those production boundaries.
ICR-25–26 explicitly specify supporting request-owner/decoder tests. A successful
supporting run would establish only that layer.

Use the ordinary provisioned local system with WAN unavailable; no fake central
server, cloud login or live financial data. Establish races with observable barriers,
not sleeps: captured request, authorized operation, durable commit, result release,
Client retention, presentation and ACK. Fault variants are before/after those
observable boundaries, never an inferred SDK delivery guarantee.

Repeat applicable production cases on genuine native custody and the supported
Windows/macOS/Android/iPhone/iPad compositions. Required non-device automation
remains implementation work; emulator/simulator/installed-device results are
recorded separately in #63 and owner/peripheral acceptance in #61. Minimum OS
versions other than Android API24+, architectures and device facts must come from
the supported public platform contract, not invented fixtures. No runtime variant
has been executed here.

## Unresolved contract facts

These do not justify weaker expectations or fabricated passes. Record the public
decision/contract before wiring the affected boundary; a changed expectation needs
a new preserved version.

| ID | Fact needed | Frozen requirement that remains binding |
| --- | --- | --- |
| D1 | Registered invoice/PO/reference query names, cursor grammar, supported page/count/string/line limits and complete outer wire-byte limits are not supplied for this capture profile. | Queries/codecs are named/versioned, bounded, fail closed and never truncate or return corrupt/oversized data as complete empty success. Do not borrow supplier-only 1–50/160 limits or treat historical SDK defaults as measured production limits. |
| D2 | Supplier-reference normalization/version is not specified. | Preserve literal references; do not invent case/space/punctuation normalization. ICR-12/13 cover operation identity and original recovery. Source-document uniqueness is a separate domain obligation, not claimed by those RPC cases; company-wide offline uniqueness and central reconciliation are outside this held local run. |
| D3 | The qualified current lookup/release path after a restart changes the physical/session lifetime is not defined by these bounded contracts. | Preserve the exact unresolved original, prohibit automatic login/resubmission and refuse adoption of the old binding by a successor. PHYS does not itself grant cross-lifetime recovery or private delivery. A separately qualified original lookup route must demonstrate restart-to-display/ACK; absent that route, dependent integration is unavailable, not PASS. |
| D4 | Eligibility of an optional same-branch PO/allocation association after exhaustion, cancellation or supplier change is not specified. | No foreign association, no changed original claim and no allocation consumption. ICR-07 uses a current approved own-branch association with remaining allowance; it does not invent permissive or restrictive rules for these other states. |
| D5 | The public historical-invoice format versions and result-version readers, and the supported scalar/field projection encoding, must be identified. | Both supplied earlier and capture-only facts remain readable under compatible qualified readers; unsupported/corrupt data is explicit unavailability without reset, history rewrite or empty-success substitution. |

## Frozen execution record

All 27 cases and all variants are **NOT RUN**. Tested revision, official SDK
version, native custody qualification, runtime results and evidence are unset.
A later executor records each outcome and evidence separately and keeps this
version unchanged. No source audit or supporting result may imply full #21,
#49/#50/#51/#59 completion, #63 platform acceptance or owner readiness.
