# FOOD delivery: prepaid and cashier-collected acceptance candidate

Version: `delivery-prepaid-candidate-1`. The bounded Draft/Add subset FDP-D01–D04,
FDP-D06 and FDP-D19–D22 is **READY_FOR_FREEZE**. Status: **not frozen, NOT RUN**.
This readiness is specification readiness; unstated common result/recovery/auth/
evidence and legacy FOOD schemas stay explicitly UNBOUND, and operational coverage
remains unfinished. No application, service, platform or owner acceptance result
is asserted. Central
implementation and verification remain held under the owner directive.

This design covers a coherent local DELIVERY check for RESTAURANT and CAFE:
authorized staff preserve delivery details, save an unpaid draft, add an exact
quoted selection, see truthful kitchen availability and recover the original
intent. When kitchen execution is unavailable, that workflow ends at the blocked
unpaid check. It creates no ingredient reservation, issue, kitchen task, physical
payment instruction, collection or cash posting.

The complete prepaid/cashier-collected workflow still requires genuine kitchen
execution, ingredient reservation before collection, actual collection, preparation
and delivery facts. Captured item quotations do not establish resolved delivery
fees/tax, final fulfillment eligibility or payment. Genuine kitchen support alone
cannot enable fresh operational delivery without its actual execution/fulfillment
prerequisites. Controlled COD, courier custody/remittance, failed delivery,
refunds, partial/unpaid fulfillment and reporting remain required coverage below.
The bounded draft phase does not replace those requirements or establish that
they are implemented. Recipe/station configuration, an applied FOOD activity,
client flags, hypothetical jobs and an unknown diagnostic never prove positive
kitchen execution support.

## Sources and requirement mapping

References below use these source keys. Section names and scenario/gate IDs are
part of the acceptance specification.

| Key | Requirement/public contract |
| --- | --- |
| `O` | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), Local scope and Test-design separation |
| `K` | [OWNER-FOOD-KITCHEN-AVAILABILITY.md](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md), owner decision and its limits |
| `S` | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) |
| `P` | [POS_OPERATIONAL_SPECIFICATION.md](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) |
| `A` | [POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md) |
| `B` | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| `C` | [POS_COMPANY_POLICIES_AND_CATALOG.md](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |
| `Q` | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| `KA` | [LOCAL-FOOD-KITCHEN-EXECUTION.md](../../contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md), Authority and exact work; Required ingress; Permitted drafts and recovery; Current own-check diagnostic read |
| `AA` | [LOCAL-FOOD-ACTIVITY-AUTHORITY.md](../../contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md), Current authority; Drafts and kitchen capability; Original evidence and compatibility; Initial guarded empty-draft integration |
| `GA` | [LOCAL-FOOD-GUARDED-ADD.md](../../contracts/LOCAL-FOOD-GUARDED-ADD.md), Observable behavior; Additive public representation; Public payload fields |
| `LR` | [LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md](../../contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md), all protected-read requirements |
| `DD` | [LOCAL-FOOD-DELIVERY-DRAFTS.md](../../contracts/LOCAL-FOOD-DELIVERY-DRAFTS.md), Current permitted workflow; Metadata and public input; Durable and current-read contract; Existing command and selector binding; Completion evidence |

| Acceptance obligation | Original scenarios/gates and source sections | Candidate cases |
| --- | --- | --- |
| Actual DELIVERY details and a labels-only fulfillment reference or neutral order label | `P` §§6, 11 Customer/fulfillment; `B` §4.4; `S` OWN-03/07, TAX-06; `Q` Q-UX-01/02; `DD` | FDP-D01–D05, D19–D22, FDP-R04 |
| Exact required metadata, conditional form fields, technical string bounds, owner-only current wrapper and compatible omission | `P` §§2, 6, 11; `B` §§4.4, 5–6, 10; `S` OWN-02/03/07, REL-08; `Q` Q-SEC-06/07/08, Q-UX-01/02; `DD` | FDP-D03/04/08/11/13/17, D19–D23 |
| Branch-applied exact activity, current staff/session/device and own-check authority | `A` §§3.1, 7–8; `B` §§4.1, 4.4, 5; `S` OWN-01/02/03/09, TAX-07, CFG-05/06; `Q` Q-SEC-01/04/06/09; `K`, `AA`, `GA` | FDP-D01/02, D06–D08, D11, D15–D17 |
| Blocked unpaid draft/Add without stock, kitchen or money effects | `P` §§5–6.1, 7; `B` §4.4; `S` KIT-01/12/15, STK-03; `K`, `AA`, `GA`, `KA` | FDP-D01, D06–D12 |
| Guard every unsent collection/reservation/initial physical-instruction path | `P` §6.1; `B` §4.4; `S` KIT-15, STK-08; `KA` Required ingress; `DD` Current permitted workflow | FDP-D09/10/23, FDP-R01/02 |
| Original identity, literal original result, current-source changes, restart and atomic rejection | `P` §5; `B` §§5, 10; `S` KIT-02, PAY-04, REL-03/04/08/09/10, OWN-02/11; `Q` Q-DB-02/03/04/06/08/09/10, Q-RES-02/09/10/13; `AA`, `GA`, `KA` | FDP-D12–D18, FDP-R02/03 |
| Actual collection is separate from preparation/delivery/remittance | `P` §§5–6.1, 9; `B` §§4.4, 4.6–4.7; `S` PAY-01/02/03/04/05/06/08, CASH-03/06, KIT-12/15 | FDP-R01–R06, R08 |
| No ordinary COD when collector collection is disabled; preserve historical obligations | `P` §9; `B` §§4.4, 4.7; `S` PAY-08; `AA`, `KA` recovery limits | FDP-R05/06 |
| Scoped kitchen/courier views and reports, no contact/financial leakage | `P` §2; `A` §§7–8; `B` §§4.4, 6; `C` §2; `S` OWN-02/03/07, CFG-05/06/07, TAX-07/09; `Q` Q-SEC-04/06/08, Q-NAV-06/07; `LR` | FDP-D08/11/17, FDP-R04/09 |
| Delivery failure, prepared-food disposition, explicit refunds and remaining unpaid amounts | `P` §§7, 9–10; `C` §5; `B` §§4.6–4.7; `S` PAY-02/05/06/07/09/13, RET-08/11/12/13 | FDP-R07/08/10 |

The scenario register remains authoritative. These cases provide delivery-specific
coverage, not closure of all 141 scenarios. Split/merge, handoff, all kitchen
cancellation/remake variants, fiscal applicability and full recovery/load
qualification retain their original obligations outside this candidate.

## Binding and evidence boundary

[fixtures.json](fixtures.json) is synthetic business input, not a production seed
API or a claim that these records exist. UUIDs, decimal strings, amounts, selections
and semantic identities are exact. Fields explicitly marked design-only are not
public DTO definitions. An executor must obtain actual authenticated applied
activity/catalog evidence through a permitted qualification fixture; this design
does not fabricate claims, signatures, historical activation originals or a central
service.

The following public bindings are stated by the assigned contracts:

- `sales.food.stock` v2 uses outer fields `type`, `request`, with
  `type="ACTIVITY_PROTECTED"` for the empty draft. `DD` binds the complete current
  request in canonical order: `orderId`, `activity`, `service`, then non-null
  `deliveryDetails` for DELIVERY. Service fields are ordered `channel`, `reference`,
  `seatNote`; details are ordered `recipient`, `contact`, `address`. Domain IDs are
  canonical UUID strings. `draftCommandBinding.canonicalPayload` and its exact
  `canonicalPayloadJson` in [fixtures.json](fixtures.json) specify the complete
  synthetic payload, including the neutral-reference variant. Success uses the
  common envelope code `committed` with typed business result
  `food.order.draft_created`, exact saved order, actual recorded revision and empty
  portions; complete common envelope/result/auth/evidence schemas remain **UNBOUND**.
- The same `sales.food.stock` v2 command uses `ACTIVITY_PROTECTED_ADD` with the
  precise `request` and portion representation in `GA` Public payload fields.
  `guardedAddPublicPayload` and `draftCommandBinding.guardedAddCanonicalPayloadJson`
  specify the complete canonical payload for an existing order at revision `20`.
  Complete common envelope/read/result/auth/evidence DTOs remain **UNBOUND**.
  Success uses `committed` plus `food.order.added`, the exact order, actual recorded
  revision and selected portion IDs in order, `NOT_SENT` with null issue IDs.
- `sales.food.check-kitchen.read` v1 takes a root ORDER selector in canonical
  field order `type`, `orderId`, `afterPortionId`, `limit`, including null
  continuation. `limit` remains 1–8; `diagnostics.wholeCheckSelector` and its exact
  canonical string use `8`, with bounded page variants separately specified. The
  wrapper is ordered `food`, optional `kitchen`, optional `delivery`; missing
  optional observations are omitted. Kitchen names `orderId`,
  `orderStorageRevision`, `unsentPortionCount` and the stated status. The complete
  legacy `food` schema, unstated kitchen scalar encodings and independent durable
  ledger/read bindings remain **UNBOUND**. `DD` binds the `delivery` observation
  ordering and decimal-string revision as described below. The identity/schema of
  `sales.food.read` remains unchanged.
- `CURRENT_SOURCE_UNAVAILABLE` is nonrecording only in the source-unavailability
  situations defined by `AA`, `GA` and `KA`, after current authorization/resource
  admission. Malformed evidence is an explicit failure. No unstated code is
  selected for malformed input, revocation, stale revisions or payment failure.

`DD` additionally binds these exact current coordinates and rules;
`draftMetadataInputFragment` remains only the metadata fragment within the complete
current draft payload above, not another request wrapper:

- `deliveryDetails` contains `recipient`, `contact`, `address`. It is required for
  DELIVERY and absent for other channels. All three are nonblank valid Unicode
  without U+0000–001F/U+007F. Recipient/contact limits are 160 UTF-16 code units;
  address limit is 600, within the existing whole-message byte limits. Contact is
  not phone-only or E.164-only. Preserve entered values.
- Current form2 exposes DELIVERY and conditional scalar identities
  `FOOD_DELIVERY_RECIPIENT`, `FOOD_DELIVERY_CONTACT`, `FOOD_DELIVERY_ADDRESS`,
  validating before staging. Master validation is independent. Old quoted Create
  is not a delivery entry. `channel/reference/seatNote` remain labels-only; missing
  DELIVERY reference may use the allocated order ID as a neutral label. No extra
  user-entered delivery reference is required. Details never populate kitchen
  labels, item notes or seat notes.
- Current own-check `delivery` is ordered `orderId`, `orderStorageRevision`,
  `details`, with details ordered `recipient`, `contact`, `address`. The revision is
  a decimal JSON string: the blocked fixture uses `"30"`, not numeric `30`.
  `diagnostics.expectedCanonicalDeliveryObservationJson` is the exact fixture
  representation. DELIVERY requires the observation; other channels omit it. It
  matches the check's exact current protected cut. Missing/malformed/mismatched
  observation makes the check unavailable, not usable empty metadata or permission
  for failed-read fallback.
- Details stay on the private own-check page and retire on current denial/session/
  attachment/navigation changes. They do not enter station, list, incoming handoff/
  responsibility or generic service projections. A new accepted owner needs a
  fresh authorized own-check read. Legacy non-delivery bytes omit new nullable
  metadata; legacy FOOD read/result fields remain unchanged. Unsupported older
  clients may refuse delivery without relaxed strict decoding, discarded intent
  or a promised safe downgrade. No Room migration is implied.

Beyond the explicit current draft/Add command and own-check bindings above,
original blueprint procedure/record names are proposed contracts, not evidence of
registered RPCs, tables or serialization. Complete common result/recovery/auth/
evidence and legacy FOOD schemas, delivery assignment/fulfillment, collection/
payment, cash/courier remittance, restoration, permission activation, independent
evidence/ledger queries and native qualification bindings remain **UNBOUND** until
a behavior-only contract defines them. Do not guess a route, schema, initial
revision, revision increment, message key, permission token or generated
reservation/task/payment ID to make these cases runnable.

`R_DRAFT`, `R_ADD` and `ORIGINAL` in cases are captured authoritative values, not
permitted wildcards. Before freezing an executable version, bind their exact
values/representations from the specified fixture contract. On original replay,
the expectation is equality to the complete recorded original: same operation,
actor, semantic bytes/digest, service details, order/portion IDs, saved revision,
source lineage and result. A newly read current revision may differ and must be
identified as a current read.

## Layers, variants and completion

Each case states its layers. `L1/L2` calculation/codec/durable storage checks may
support a case, but acceptance requires `L3` actual protected same-device Master
and admitted P2pKit RPC plus durable production storage and independent authorized
read/ledger observations; workflow cases also require `L4` actual UI. `L5` covers
resilience/security/fault variants; `L6` covers actual device/hardware/operational
qualification. Owner manual acceptance remains separate. See `Q` §§3–5, 14–15.

The execution matrix is specified, **NOT RUN**:

| Dimension | Required variants |
| --- | --- |
| Activity/channel | RESTAURANT and CAFE independently; DELIVERY, TAKEAWAY and DINE_IN remain distinct |
| Adapter/platform | Protected same-device adapter and admitted remote client; all required Windows/macOS/Android/physical iPhone/physical iPad Master/client roles; critical payment/recovery/permission variants on every required Master platform |
| Local network | `N1` WAN/central unavailable with LAN healthy; `N2` WAN unavailable and optional standby absent; `N3` client/Master partition and reconnection; no central work is executed for this candidate |
| Faults | `N4` identical/changed duplicate, concurrent request and lost response; `N5` before/after durable commit, process restart, storage unavailable/full and supported lifecycle; `N7` activated permission/activity/catalog changes; `N8` printer/payment evidence uncertainty for remaining full workflow |
| Language/UI | English LTR and Arabic RTL; touch, keyboard, relevant assistive input; Back, logout, account switch, recreation, refresh and navigation |
| History/recovery | Current guarded representations and already-recorded canonical legacy originals; compatible upgrade and supported coherent backup/restore; fresh credentials after restore |

Every rejected/nonrecording attempt must inspect unchanged order/portion/owner,
stock allocations, kitchen tasks, locked payable/attempts, actual money/cash
custody and other business facts. Security audit may exist; it is not a sale or
cash/stock effect. Record original-result identity separately from a current read.
Loss of a physical payment response must retain actual evidence even where a
fresh financial operation is denied.

Freezing/versioning precedes application execution. This candidate has no frozen
manifest or tested revision; passing JSON/document consistency checks is not
business verification. Unbound, unrun, blocked, platform-unverified and
central-held obligations do not count as passes.

## Exact unresolved observable-contract questions

Q01 draft metadata admission and Q02 missing-reference input are resolved by `DD`
above; they are no longer owner questions. Required fields and technical limits
must not be weakened, and no mandatory extra reference input is introduced.

1. **Q03 — Remaining executable bindings.** The current draft/Add command names,
   versions and canonical payloads, root own-check selector, wrapper ordering and
   delivery observation/revision representation are now bound. What complete common
   result/recovery/auth/evidence and unchanged legacy FOOD schemas apply? What
   named, versioned bindings supply original lookup, independent authoritative
   order/stock/cash/attempt observations, collection, delivery assignment/
   fulfillment, remittance and native qualification? Which exact permission names,
   error representations, whole-message byte ceilings, initial revisions and
   revision-increment rules apply? No missing binding is inferred from an original
   proposed name.
2. **Q04 — Disable/draining policy.** After exact activity or DELIVERY-channel
   disable/replacement, which existing unpaid unsent checks may be read, corrected,
   cancelled, handed off or drained, under which current authority? `K`, `AA` and
   `KA` leave this unresolved. No automatic reassignment/refund/release is expected.
3. **Q05 — Nonmonetary original disclosure after revocation.** What scoped route
   permits original draft/Add result access after own-check/read permission is
   revoked, if any, and what fields may it reveal? Fresh work/read must fail closed;
   original identity/evidence must survive. This does not grant ordinary access or
   discard an existing monetary fact.
4. **Q06 — Empty-check diagnostic precedence.** For an empty unpaid draft whose
   current kitchen support is unavailable, does the diagnostic return `UNAVAILABLE`
   or `NO_UNSENT_WORK`? `KA` describes both empty-draft unavailable and zero-unsent
   empty-check observations. Either description establishes no future capability;
   the exact status rule must be settled before freezing that assertion.
5. **Q07 — Route-less quoted drafting.** What authentic selection/price evidence
   permits a quoted Add without warehouse/station/route prerequisites? `GA` preserves
   current quote prerequisites and leaves this broader draftability unfinished;
   no route-less accepting fallback is prescribed.
6. **Q08 — Genuine execution/fulfillment qualification.** What observable production ownership,
   lifecycle and literal source evidence establishes support for the exact activity,
   DELIVERY channel and all required station/delivery routes, without depending on
   each printer being online, and what exact delivery fulfillment prerequisites
   admit operational delivery? Until both are bound and qualified, FDP-R01–R04
   cannot infer support from configuration or kitchen support alone (`DD`).
7. **Q09 — Courier-disabled exception and financial recovery.** What scoped
   collection/resolution paths apply to already retained COD, collection locks and
   physical facts when current courier collection or kitchen support is unavailable?
   Fresh ordinary delivery requires prepaid or explicit cashier collection; prior
   real money/custody evidence must not be discarded.
8. **Q10 — Operational assignment disclosure and failure decisions.** What exact field
    allowlist reaches an assigned courier/KDS, and what policy/permission fields
    govern failed/refused delivery, actual food disposition, fee performance and
    explicit refund/write-off decisions? Required task/address data is distinct
    from unrelated customer, price and financial information. Current draft
    metadata stays owner-only under `DD`; it cannot be copied into another
    projection to stand in for an unfinished dispatch contract. No default refund,
    restock, employee debt or write-off is invented.
