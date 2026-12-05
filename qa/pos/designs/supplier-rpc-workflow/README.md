# Supplier RPC workflow test design — v1

This requirements-derived specification covers the bounded local supplier
workflow in #49/#50 and its production integration in #59. It covers supplier
browse/detail, localized-name and active-flag create/update, durable original
operation handling, fresh resource authority, and the actual original local
attachment. It does not qualify the remaining purchasing or POS workflows.

The frozen inputs and outcomes are in [cases.md](cases.md) and
[fixtures.json](fixtures.json). [source-manifest.json](source-manifest.json)
records the specification version and content hashes. Every case and variant is
**NOT RUN**. No application, transport, persistence, device or owner result is
claimed by these files. Tested implementation revision and execution evidence
are unset.

## Execution and evidence boundaries

| Label | Required boundary | Evidence it may establish |
| --- | --- | --- |
| SUPPORT | Isolated contract/codec/currentness/fault-port exercise | Supporting validation only; cannot qualify real native custody, Master persistence or RPC |
| STORE | Actual production persistence and transaction path, selected production driver, fresh connection/process | Required non-device durable integration; a memory repository or credential file used as an intent journal is insufficient |
| RPC | Actual retained original Host and selected original Client, admitted encrypted physical connection, production authentication/business services and durable stores | Required non-device local RPC integration; discovery, READY and manually reconstructed DTOs are insufficient |
| APP | Shared production application/session/workflow entry points using the RPC and STORE boundaries | Required non-device application integration; a controller mock or demo gateway is insufficient |
| DEVICE | Installed/emulator/simulator/physical application plus genuine platform adapters | Deferred execution in #63 when implementation and prerequisites exist; absent native composition remains an implementation gap |
| OWNER | Owner hands-on workflow and observed acceptance | Separate #61; a designed checklist or automated pass is not owner acceptance |

RPC/APP cases also need STORE evidence. A SUPPORT variant is additional evidence,
not an alternative passing route. Record the actual platform, driver, official
SDK version, production revision, topology, approval prerequisites, saved failure
schedule and bounded timeout with each run. Missing integration, failed required
non-device tests and known defects remain #49/#50/#59 gaps; they cannot become
deferred device results.

All data is synthetic in an isolated provisioned local namespace. Actual native
approval, original admission and custody must be obtained through the qualified
procedures; an invented approval or fake central registration is invalid. Keep
runtime passwords, bearers, keys and private diagnostics out of published
fixtures and evidence. Central implementation and verification remain held.

## Common execution rules

- Reset only the assigned synthetic fixture between independent cases. Reopen
  protected original stores rather than assuming missing files mean pristine
  history. Keep an independent committed-state observation through a fresh
  authorized connection or the actual durable store.
- Use barriers at observable receive, durable staging, dispatch, business commit,
  output commitment and Client adoption boundaries. Record which boundary won.
  Do not use sleep or blanket retries to manufacture a race result.
- `O` is the saved original operation, `A` its original actor, `D` its admitted
  device, and `R0` the actual observed expected-storage revision. These are not
  transport request IDs. `R1` is the resulting observed revision; exact numeric
  increment/no-op rules remain Q02. A single committed branch transaction
  increments its journal sequence by one under the original journal contract.
  Count the supplier command's own journal envelope separately from any required
  authentication, control or security audit transactions.
- `COMMITTED`, `REJECTED`, `IN_PROGRESS`, `NOT_RECORDED` and transport
  `OUTCOME_UNKNOWN` have the original meanings in domain/contracts §5.3.
  A storage, delivery or decode failure is not a manufactured `REJECTED` or
  `NOT_RECORDED`. Rejections may retain required audit/result metadata; every
  rejection still has zero supplier mutation and zero stock/money effects.
- An acknowledgement applies only to the exact displayed original and its
  current authorized context. It is not proof of business absence, cancellation
  or remote receipt, and cannot erase other uncertainty.
- Run each command case for both create and update where the case says `C/U`.
  Preserve versioned expectations: corrections require a separately derived
  next version with rationale, retaining v1 and any prior results.

## Original requirement mapping

| Original anchors | Supplier-profile contribution | Qualification limit |
| --- | --- | --- |
| OWN-01/02/03/07/10; CFG-03/05/06/07 | Scope, user switching, separate projections/grants, revocation and control disclosure | Order, receipt, report and alert-specific behavior still requires its original cases |
| REL-03/04/07/08/09/10 | Partition, original result/restart, lifecycle, compatibility, local-cut preservation and atomic failure | Whole-branch restore, platform lifecycle and physical power loss are not passed by supplier-only tests |
| PUR-04/09/16; PRC-06; UX-01/02 | Stable identity, local deduplication, persistent supplier references and absence of stock/money/price effects | All PUR-01–16 procurement/inspection/invoice/settlement/valuation outcomes remain in the original inventory |
| F13; Q-DB-02/03/04/05/06/07/09/10; Q-SEC-01/02/03/04/06/07/08/09; Q-RES-01/02/04/09/10/12/13 | Actual local connection, custody, bounded input, authorization races, durable original operations and recovery | Controlled-port observations do not qualify native or physical behavior |

This design adds no passing rows to the complete 141-scenario set.

## Unresolved observable parameters

| Question | What is missing | Cases affected; frozen treatment |
| --- | --- | --- |
| Q01 | Required languages, empty/whitespace/duplicate-name rules, normalization and definition of a Unicode character | SWF-015/016/045; ordinary nonempty ASCII and Arabic BMP values have exact 160/161 boundaries. Astral/combining/empty/normalization variants await a behavior clarification |
| Q02 | Exact expected-storage-revision meaning for create/update, increments and a no-op update | SWF-001/017/022/030/052; use captured matching/stale revisions, preserve the original, assert count/journal deltas, and do not invent a numeric storage increment or no-op result |
| Q03 | Declared supplier sort, page-fill rule, cursor shape/lifetime and inactive-record filter/default behavior | SWF-012/013/014; fixed all-active set union, bounded pages and explicit continuation are frozen. Exact page membership/order/fill, cursor error code and inactive-list behavior await clarification |
| Q04 | Numeric request/response/outer-frame, depth/collection and lifetime bounds of the versioned public descriptors | SWF-044/045/046; require finite declared bounds and independently measured complete outer encoding. Symbolic `L-1/L/L+1` boundaries are frozen; no historical default is a chosen limit |
| Q05 | Supported desktop/iOS minimum OS and exact requested native-protection profiles | SWF-049/050; Android API24 and API31+ are explicit. Record the declared supported other OS/profile; do not invent minimums or substitute protection |

Fresh same-actor/same-device original recovery after restart is covered in
SWF-031. Q01–Q05 are not permission to weaken the supported assertions or label an
unresolved variant PASS.
