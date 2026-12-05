# Counter customer-receipt application/RPC design — v1

Status: FROZEN requirements-only specification. Execution: NOT_RUN in every layer.
Issue mapping: the counter-observation portion of #31, documentary input to #53,
and supporting application/RPC portions of #49/#50. This does not close those Issues.

An explicitly selected `CUSTOMER_RECEIPTS` workspace permits exact original
counter receipt Head/Event inspection and recording of actual observed goods
receipt. Orders/Checkout use `RECORD`; a separately selected Returns documentary
entry uses `RETURN_LOOKUP` and provides no recording editor. Every protected
read, submit and original-result recovery remains subject to current Master
scope, actor/session/device/policy and original-collector ownership checks.
Workspace/profile selection and Client hints supply no authority.

Only the assigned public receipt command/query bodies and narrowly scoped
original receipt-operation recovery are enabled. Payment, sales Finalize, return
posting/qualification/refund, kitchen and arbitrary configuration bodies remain
unavailable through this workspace. Authentic original-sale preparation belongs
in separate already authorized production setup paths. No native owner/session,
provisioning authority or observed receipt date may be fabricated.

## Frozen inputs and authority

`cases.md` contains stable CRRPC-V1 IDs, actions and exact observable oracles;
`fixtures.json` contains synthetic IDs, exact arithmetic, times and preparation
recipes. `freeze-manifest.json` binds those files and this document. Retain v1
unchanged after freezing. A correction requires a separate version, independent
requirements rationale and retention of old outcomes.

Citation keys used in the cases:

| Key | Authoritative source and sections |
| --- | --- |
| R | `qa/pos/contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md`: Scope and authority; Public write contract; Success, failure and recovery; Protected read contract; Required verification / Shared application workflow / Automated and owner checks |
| B | `qa/pos/contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT-BATCH-EDITOR.md`: Shared public application inputs; Connected editor and paging |
| O | `qa/pos/requirements/OWNER-DIRECTIVE.md`: local scope; mandatory test-design separation |
| M | `qa/pos/requirements/OWNER-MASTER-AUTHORITY.md`: current Master checks and stale Client variants |
| D | `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md`: required non-device integration and separate unverified runtime campaign |
| P | original `POS_COMPANY_POLICIES_AND_CATALOG.md` §§1,5,7,8 |
| S | original `POS_OPERATIONAL_SPECIFICATION.md` §§1,2,5,6,8,8.1,8.3 |
| C | original `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§1,2.1–2.2,4.4,4.6,5.1–5.4,6–8,10 |
| Q | original `POS_TEST_AND_QUALITY_PLAN.md` §§2–5 and named Q-DB/Q-SEC/Q-RES/Q-NAV/Q-DI gates |
| T | original `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md` §§4,7,8 |
| A | original `POS_ACCEPTANCE_SCENARIOS.md`: explicitly listed RET/OWN/CFG/REL/UX scenarios |
| W | assigned public workspace behavior: explicit opt-in CUSTOMER_RECEIPTS; distinct Record/Returns documentary choice; genuine device/actor custody; unavailable unrelated bodies; preserved Stage/Submit/recovery/ACK identity; upstream durability remains unverified until exercised |

Original references mean `qa/pos/requirements/original/`; the original-manifest
was consulted for the permitted archive inventory. Neither excluded historical
review file is a design input. Design-isolation details are retained locally.

## Supporting portions and genuine integration

| Evidence lane | Allowed claim and frozen portions |
| --- | --- |
| S0: codec/contracts | Closed selector/body/version parsing, canonical form-to-command inputs, exact identifiers/scalars and consistent result envelopes from 002–003,010,012,017–019,025. This proves only that boundary. |
| S1: controlled application port | Choice/presentation, purpose propagation, page/editor behavior, Stage/Submit separation and original-request recovery intent from 001–003,010–014,019,022–023,028–029. Record fake/controlled ports explicitly; this proves no Master authority, native journal durability or admitted RPC. |
| I2: real non-device persistence/authority | Actual production command/read/authentication services, current Master activation, production SQLite driver and initiating journal for 004–009,013–027,031. Independent fresh-connection reads verify committed facts. In-memory state and mocked transaction calls cannot satisfy this lane. |
| I3: real non-device communication | Actual production admitted local communication, trusted device/session and registered typed receipt procedures; repeat 002–010,014–027,028 and 032. A codec, generic transport simulation or same-device adapter alone cannot qualify admitted RPC. |
| E4: genuine application integration | 032 connects explicit setup and native custody through actual shared workflow, real protected journal, Master, durable storage, admitted RPC, exact Event inspection and ACK. Preparation uses genuine original Finalize, not a synthetic accepted response. |
| P6: platform/device campaign | 001,022–024,027–032 on Windows/macOS/Android/iPhone/iPad in required master/client roles with English/Arabic, actual minimum OS and lifecycle. Emulator/simulator/device/owner results are separate; none are inferred from I2/I3 or compilation. |

Each execution report must identify exact case/portion, tested revision, fixture
and preparation cut, actual dependency version, platform/role/minimum OS, network
and injected failure schedule, independent observations and result. Use PASS,
FAIL, BLOCKED or NOT_RUN; central-only obligations remain CENTRAL_DEFERRED.
No unexecuted native scenario, device campaign or entire business scenario is a
PASS because one supporting portion passes. The 141-scenario/full local campaign
and whole original business workflows remain independently required.

## Genuine execution prerequisites and unresolved bindings

- Qualified current Master assignment, explicitly held real device and actor
  custody, admitted Client, active separate branch-local account/session,
  activated receipt grants, confirmed Cairo setup and genuine protected keys,
  initiating journal and production database. If unavailable, integration is
  BLOCKED; do not substitute an in-memory identity or pretend native owner.
- A suitable official, consistently versioned P2pKit release and actual secure
  registration/discovery/RPC/recovery behavior. The assigned upstream durable
  receipt problem remains UNVERIFIED; an SDK reply alone cannot prove durable
  receipt/head/result/audit/outbox or journal/ACK persistence. Dependent genuine
  integration stays unverified if that boundary cannot meet the frozen oracle.
- Synthetic sale originals must be genuinely finalized in separate production
  preparation, with authentic collector/unit/quantity/paid time evidence. A
  qualification provisioning fixture may be clearly labeled already-provisioned
  synthetic setup; it does not prove real central enrollment. Central execution
  and owner acceptance remain held/separate.
- The assigned contracts require a canonical committed receipt envelope code but
  do not enumerate its literal. CRRPC-V1-019 freezes consistency and all negative
  combinations; exact positive literal qualification is BLOCKED pending explicit
  behavior-only assignment. `COMMITTED` is the original generic result status,
  not an invented receipt-specific machine code.
- Request/head limits are 8192/65536 bytes. The assigned contracts do not define
  the exact byte-accounting representation for stored aggregate size or provide
  an exact-boundary valid serialization. CRRPC-V1-025/026 freeze inclusive limits,
  no truncation and refusal invariants. Exact positive byte-edge variants are
  BLOCKED until a public accounting/boundary fixture is supplied; do not add
  unsupported padding fields or infer the representation from implementation.
- Record the approved minimum-OS and real topology before platform execution.
  Unknown prerequisites and tool failures do not weaken frozen outcomes.

This design records evidence only. It selects no latest date for an ambiguous
partial return, computes no return deadline, grants no positive return entitlement,
and performs no physical handover, payment, stock issue or central action.
