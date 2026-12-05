# FOOD delivery acceptance cases

Version `delivery-prepaid-candidate-1`; bounded Draft/Add subset FDP-D01–D04,
FDP-D06 and FDP-D19–D22 **READY_FOR_FREEZE**; the design remains
**not frozen, NOT RUN**. Source
keys, layer/network definitions, binding questions and the remaining-coverage
boundary are in [README.md](README.md). Inputs are [fixtures.json](fixtures.json).
No case result, tested revision or implementation readiness is asserted.

All fixtures reset independently. All source/authentication/evidence prerequisites
must be real through a permitted local qualification binding before execution.
`ORIGINAL` is the complete immutable result captured for the exact original
operation. `R_DRAFT` and `R_ADD` are its actual recorded revisions, not assumed
initial values or arithmetic increments. A current authorized read is separate.
An `UNBOUND` expectation is an explicit specification gap, never a pass or an
invitation to choose a convenient endpoint/default.

Each race/partition/failure/security variant additionally requires `Q` layer L5.
Named physical-device/hardware/operational variants require L6; owner manual
acceptance remains separate. Listed L3/L4 work retains the local obligations
while central execution is held.

For every refusal, apply the `sideEffectOracle`: compare exact pre/post owner,
order/portion IDs/revisions, ingredient allocations, kitchen tasks, collection
locks/attempts, original results, cash custody and money. No business mutation is
allowed. An authorized security audit is not a cash/stock/business effect.

## FDP-D01 — Complete DELIVERY draft when only kitchen support is unavailable

- **Sources:** `P` §§5–6, 11 Customer/fulfillment; `B` §4.4; `A` §3.1; `S` OWN-03,
  KIT-15, TAX-06; `K`; `AA` Drafts and kitchen capability / Initial guarded
  empty-draft integration; `KA` Permitted drafts and recovery;
  `DD` Current permitted workflow / Metadata and public input / Existing command
  and selector binding.
- **Layers/variants:** L3 protected local and admitted RPC, L4; N1/N2, English/Arabic.
- **Fixture/action:** Use ownerCashier, authentic applied RESTAURANT activity,
  `authority.onlyKitchenUnavailable`, `serviceIntents.delivery`, order
  `orderIds.deliveryRestaurant` and `operationIds.create`. Stage current create
  form2 and submit `sales.food.stock` v2 with the complete exact
  `draftCommandBinding.canonicalPayload` / `canonicalPayloadJson`, not another
  wrapper around `draftMetadataInputFragment`. Repeat independently with the exact
  Arabic details from `serviceIntents.deliveryArabic` in the same bound coordinates.
  Merely staging must perform no business mutation.
- **Exact outcome:** One saved owner-private RESTAURANT DELIVERY empty draft;
  envelope `committed`, business result `food.order.draft_created`, exact order ID,
  actual `R_DRAFT`, zero portions and no quotation/preparation work. Persist actual
  supplied recipient/contact/address and the original labels-only reference,
  preserving Arabic values as input rather than inventing translations. Actual
  collected `0`; no reservation, issue, kitchen task, physical instruction, payment
  attempt, cash movement or delivery fact. Bread stays `10`, meat `1500 g`, owner
  drawer `100000` minor. Draft/Add remain reachable for authorized staff. A
  confirmed unavailable draft is presented as blocked and unpaid; no UI claim of
  ready, sent, paid or delivered. No assignment is invented when saving a draft;
  assignment is required before operational dispatch. Exact empty-check kitchen
  diagnostic status is separately Q06.
- **Binding:** The current draft command/version/canonical payload, own-check
  selector/wrapper and `delivery` representation are bound by `DD`. Complete common
  result/read/auth/evidence/recovery schemas and qualification remain Q03. Renderer
  input alone cannot establish a Master commit.

## FDP-D02 — CAFE is an exact activity, not a RESTAURANT alias

- **Sources:** `A` §3.1; `P` §§6, 11; `S` TAX-07, OWN-01/03; `AA` Current authority;
  `GA` Observable behavior; `K`.
- **Layers/variants:** L3/L4; N1/N2/N7; RESTAURANT and CAFE independently.
- **Fixture/action:** Repeat D01 with order `orderIds.deliveryCafe`, actual CAFE
  activity and the same semantic DELIVERY details. Authentic applied profile
  enables both activities. Then repeat fresh requests with only RESTAURANT enabled
  for a CAFE request, and only CAFE enabled for a RESTAURANT request. A client flag,
  recipe or configured station remains unchanged across these variants.
- **Exact outcome:** Each authorized successful draft retains its actual requested
  activity and DELIVERY channel; neither becomes the other activity, TAKEAWAY or
  DINE_IN. Enabling only the other activity cannot admit fresh work. With otherwise
  successful current authorization/resource admission, the missing exact activity
  returns nonrecording `CURRENT_SOURCE_UNAVAILABLE`, not a draft or committed
  rejection. Stock/cash/task/collection deltas are all zero. No supplied activity
  certificate becomes Master authority. Current command/payload bindings are exact;
  unstated result/read/auth/evidence schemas and qualification remain Q03.

## FDP-D03 — Exact required delivery metadata and technical string boundaries

- **Sources:** `P` §§6, 11 Customer/fulfillment; `B` §4.4; `S` OWN-07;
  `Q` Q-SEC-07, Q-UX-01/02/04; `DD` Metadata and public input.
- **Layers/variants:** L1 validation, L3/L4/L5; N1/N2/N4; English/Arabic; direct
  current request plus form2; other authority/whole-message byte limits valid.
- **Fixture/action:** Run the 34 exact `deliveryMetadataVariants` independently.
  Also run the specified cross-product of all 33 prohibited ASCII code points
  with each of recipient/contact/address using the exact `A + code point + B`
  pattern and the other base fields. Use the current `deliveryDetails` input
  object, not service labels or another customer's cache. Unicode-lone-surrogate
  variants specify the exact raw JSON string token to attempt; they are not valid
  stored values. Preserve the literal composed/decomposed and Arabic inputs.
- **Exact outcome:** DELIVERY requires the object and all three fields before
  staging. Missing/null object, absent field, empty/space-only field, invalid
  Unicode, any U+0000–001F/U+007F or above-limit string is rejected; invalid UI
  input stages zero operations, and the Master independently refuses direct
  invalid input with zero business effects. Recipient/contact 160 UTF-16 units
  and address 600 units validate; 161/601 reject. 80 supplementary rocket code
  points are 160 units for recipient/contact, 81 are 162 and reject; address
  300 rockets is 600 units, 301 is 602 and rejects. Valid non-phone contact,
  nonblank leading/trailing spaces, Arabic and distinct composed/decomposed values
  validate and persist exactly; no E.164/phone-only/extra ASCII restriction or
  customer-identity normalization is introduced. The non-ASCII U+0085 inside
  `A…B` is not prohibited by the stated ASCII-control rule. No value is copied
  into reference/seat/item notes. Successful valid draft validation still takes
  no money, reserves/issues no stock and creates no kitchen/fulfillment fact.
  Exact error/result envelope and whole-message byte ceiling remain Q03, not
  weaker field limits. Q01 metadata admission is resolved by `DD`.

## FDP-D04 — Fulfillment reference remains distinct from transport/order identity

- **Sources:** `P` §§5, 11 Customer/fulfillment (pickup/delivery references);
  `B` §§4.4, 5.1, 10; `S` REL-04/08, OWN-11; `Q` Q-RES-02;
  `DD` Metadata and public input / Durable and current-read contract / Existing
  command and selector binding.
- **Layers/variants:** L3/L4; N1/N2/N4/N5.
- **Fixture/action:** Establish the explicit labels-only delivery reference
  `DEL-SYN-030` in the allowed fixture. Use the distinct
  order UUID and `operationIds.create`; takeaway independently uses `PU-SYN-030`.
  Lose the original response, reconstruct and recover the same intent. Change the
  supplied/reference-bearing original content under the same operation ID.
  Separately leave the DELIVERY reference unentered in the form while supplying
  exact valid required deliveryDetails; stage
  `draftCommandBinding.neutralReferenceCanonicalPayload` / its canonical string,
  whose service reference is the allocated order UUID as the permitted neutral label.
- **Exact outcome:** The original delivery reference, order ID, operation ID and
  takeaway pickup reference retain their distinct meanings and exact original
  values after retry/restart. An absent DELIVERY reference may use the allocated
  order ID as a neutral label and does not require extra user input; this does not
  rekey the operation or turn a label into payment/delivery/customer authority.
  No retry copies a pickup reference or recipient/contact/address into DELIVERY
  service labels, substitutes a transport operation UUID, or stages another
  operation. Changed original semantic content cannot overwrite the original.
  Original `channel/reference/seatNote` are labels-only. Q02 missing-reference
  admission and current canonical field representation are resolved. No unstated
  reference bound or uniqueness rule is assumed; full common result/recovery
  schemas remain Q03.

## FDP-D05 — Item quotation is exact; delivery charges/eligibility are unresolved

- **Sources:** `P` §§6, 10; `C` §3; `B` §§4.3–4.4; `S` TAX-06, PRC-01;
  `Q` §6, Q-UX-01/02; `GA` authoritative pricing requirement;
  `DD` Current permitted workflow / Completion evidence.
- **Layers/variants:** L1 exact arithmetic plus L3/L4; N1/N2/N4; all three channels.
- **Fixture/action:** Independently quote/Add two burger portions to DELIVERY,
  TAKEAWAY and DINE_IN checks with the exact fixture channel policies. No item
  channel-price override, discount, packaging, tip or deposit is enabled. Repeat
  the same operation and render the saved result twice.
- **Exact bounded outcome:** Each captured burger quotation is net `10000`, tax
  `1400`, gross `11400` minor; two item quotations total net `20000`, tax `2800`,
  gross `22800`. Exact channel/service and historical item quotes remain intact;
  a delivery check is not silently TAKEAWAY. Add/retry creates no stock/kitchen/
  cash effect. DELIVERY item quotation is not evidence of resolved delivery fee/
  tax, final payable, fulfillment eligibility or payment. Display that limitation
  and do not promote `22800` or the conditional `25080` to a resolved current
  delivery payable. Genuine kitchen support alone does not resolve it.
- **Remaining charge oracle, NOT RUN:** Once actual operational charge bindings
  and prerequisites are separately qualified, the fixture DELIVERY fee is net
  `2000`, tax `280`, gross `2280`, giving full net `22000`, tax `3080`, payable
  `25080`. TAKEAWAY has no hidden delivery/service fee: net `20000`, tax `2800`,
  payable `22800`. DINE_IN has only a 5% charge on item net `20000`: service net
  `1000`, tax `140`, gross `1140`, total net `21000`, tax `2940`, payable `23940`.
  No duplicate fee/inclusive tax or charge copying. These exact conditional values
  belong to R01/R09/full TAX-06 coverage, **UNBOUND Q03**, not current draft
  completion. Tax rate is illustrative, not a selected legal rate.

## FDP-D06 — Guarded quoted Add saves two unsent portions without taking money

- **Sources:** `K`; `AA` Drafts and kitchen capability; `GA` Observable behavior,
  Additive public representation and Public payload fields; `P` §§5–6.1;
  `B` §4.4; `S` KIT-01/12/15, STK-03; `Q` §5;
  `DD` Current permitted workflow / Durable and current-read contract / Existing
  command and selector binding.
- **Layers/variants:** L1 normalizing codec, L2 durable storage, L3/L4; N1/N2/N4/N5.
- **Fixture/action:** Start from `F_EMPTY_EXISTING`, exact order revision `20`,
  catalog `40`, recipe `7`, authentic current source and unavailable kitchen only.
  Stage Add form2 for `sales.food.stock` v2 with `guardedAddPublicPayload` and exact
  `draftCommandBinding.guardedAddCanonicalPayloadJson`: two distinct selected
  preparation UUIDs, `quantity.scaled="1"`, scale `0`, empty modifier array and
  present empty `itemNote`; no omitted-default fields are invented. Submit once.
  Separately submit every `addBoundaryVariants` invalid normalization/stale-input
  case against an independent unchanged fixture.
- **Exact outcome:** `committed` plus `food.order.added`; exact order, actual
  recorded `R_ADD`, selected portion IDs in input order. The two saved portions
  are `NOT_SENT`, issue IDs null, with exact recipe/price/quantity/owner/service
  lineage. Two-serving captured item gross is `22800`; actual collection is `0`.
  Final delivery charges/payable/remaining amount stay unresolved and the UI
  explains that limitation. `deliveryDetails` stays exactly unchanged; Add does
  not carry replacement customer details or fabricate assignment. Bread remains
  on-hand/available `10` and reserved `0`;
  meat remains on-hand/available `1500 g` and reserved `0`. Issue/task/payment
  attempt/physical instruction/cash movement/delivery counts are `0`; drawer
  remains `100000`. Staging and rendering perform no dispatch. Invalid normalized
  selections cannot create a partial addition or effects; exact stale/error
  codes are Q03, not invented. The fixture supplies valid existing quote route/
  warehouse/station prerequisites; a route-less Add is **UNBOUND Q07** and is not
  automatically accepted.

## FDP-D07 — Missing exact activity and malformed evidence are different failures

- **Sources:** `A` §3.1; `B` §§4.1, 5; `AA` Current authority / Original evidence
  and compatibility; `GA` Observable behavior; `KA` Authority and exact work;
  `S` TAX-07, OWN-01; `Q` Q-SEC-06/09.
- **Layers/variants:** L3; N1/N2/N7; both exact activities; direct fresh requests.
- **Fixture/action:** For fresh guarded Draft/Add, apply each
  `authority.unavailableActivityVariants` after otherwise valid current employee,
  session, device, permission and resource admission. Apply each malformed variant
  separately. Attempt fresh legacy Create/Add routes with caller capability flags
  and existing recipes/stations as purported authority.
- **Exact outcome:** Missing, authentic empty, wrong exact activity and untrusted
  sources remain distinguishable observations; none enables fresh FOOD. The
  defined source-unavailability path returns nonrecording
  `CURRENT_SOURCE_UNAVAILABLE`: no success/business-rejection original, no order/
  portion/revision/stock/money/task mutation. Corrupt/inconsistent retained evidence
  fails explicitly and is not downgraded to ordinary absence or empty success;
  exact failure encoding remains Q03. Fresh legacy routes cannot bypass current
  activity restrictions. Already-recorded legacy originals remain governed by D13,
  not retroactively rejected for lacking a new proof.

## FDP-D08 — Current owner/session/device/scope gates apply before fresh work/read

- **Sources:** `A` §§7–8; `P` §§2, 5; `B` §§4.4, 5–6; `S` OWN-01/02/03/09,
  TAX-07, CFG-05/06; `Q` Q-SEC-01/04/06/09, Q-NAV-06/07; `AA`, `GA`, `LR`.
- **Layers/variants:** L3/L4; N1/N2/N7; direct ID, list, subscription, cache and UI.
- **Fixture/action:** Another cashier, same-person other-branch account, wrong
  company, unauthenticated/expired/revoked session, disabled employee, unadmitted
  device and removed operation/read permission each attempt fresh Draft/Add/read
  on the owner's delivery check. Try client-supplied owner/branch/permission flags
  and unrelated IDs. Then owner logs out and otherCashier uses the same device.
- **Exact outcome:** Current Master authority governs every attempt. A device,
  client cache, branch activity or station flag does not grant another owner's
  access or an employee permission. Unauthorized fresh mutations have zero effects;
  reads/errors disclose no private order, recipient/contact/address, unrelated
  financial/margin canaries or provisional data. Old private UI/observations clear
  before the next user's view; the original protected intent stays attributed to
  ownerCashier. Exact denied/error representations are Q03; nonmonetary original
  disclosure after revocation is separately Q05.

## FDP-D09 — Every unavailable unsent Send/collection/initial-instruction ingress

- **Sources:** `P` §6.1; `B` §4.4; `S` KIT-15, STK-08, PAY-04; `KA` Authority
  and exact work / Required ingress / Permitted drafts and recovery; `AA` Drafts
  and kitchen capability; `Q` Q-DB-03, Q-RES-02.
- **Layers/variants:** L3 real Master/persistence, local and admitted RPC; N1/N2/N4.
- **Fixture/action:** After successful current authorization/resource admission,
  use current installed execution UNAVAILABLE for the exact DELIVERY work. Test
  each ingress independently, including the routeGapVariant with a required
  station not covered by installed execution. Public concrete profiles are Q03.

| Ingress | Exact fixture / expected retained state |
| --- | --- |
| Both preparation Send profiles | `F_BLOCKED_TWO`: complete selected unsent work; bread `10`, meat `1500 g`, zero reservations/issues/tasks/payment attempts/cash |
| Both SendReserved profiles | `F_RESERVED_UNSENT`: preserve original reservation UUIDs, bread reserved `2`, meat reserved `300 g`, available `8`/`1200 g`, zero new issue/task/cash |
| Both BeginCollection profiles | `F_BLOCKED_TWO`: every unsent portion; no ingredient reservation, lock/attempt/physical instruction or cash collection |
| Fresh FOOD CASH Start against existing locked unsent collection | Required preexisting locked/reserved fixture from the bound public contract; no new attempt or fresh physical-recording capacity; no cash instruction/effect |
| Initial physical instruction for retained FOOD CASH Start | `F_RETAINED_CASH_START`: preserve original Start/attempt/actor/session, existing attempt count `1`, new attempt/instruction counts `0`, reserved bread `2`/meat `300 g`, unresolved evidence/custody retained |

- **Exact outcome:** Defined fresh support-admission failures are nonrecording
  `CURRENT_SOURCE_UNAVAILABLE`, with no accepting fallback, rekey or partial stock/
  money work. Previously committed Start/reservations are neither rewritten nor
  fictionally rolled back; no automatic refund, release, expiry or reassignment.
  A Send-only/client-only guard cannot satisfy the BeginCollection/Start rows.
  Missing support is not inferred from an offline printer, and configured stations
  are not positive support. Original money-fact retention/application/import/paid
  finalization keeps separate rules (R02); it must not discard an actual fact.

## FDP-D10 — Mixed issued/unsent check cannot hide work behind selected/page subset

- **Sources:** `P` §§5–6.1; `B` §4.4; `S` KIT-12/15, STK-08;
  `KA` Required ingress and Current own-check diagnostic read; `Q` Q-DB-03;
  `DD` Current permitted workflow / Durable and current-read contract.
- **Layers/variants:** L3/L4; N1/N2; paged read, selected subset and direct request.
- **Fixture/action:** Use `F_MIXED`: one issued queued portion with retained
  issue/task UUIDs and one `NOT_SENT` portion. Read with limit `1` and bounded
  continuation where allowed. BeginCollection selecting/displaying the issued
  member while whole-order unsent work has unavailable support.
- **Exact outcome:** Whole-order `unsentPortionCount=1` at revision `50`, independent
  of page count. The fresh collection ingress checks the complete unsent work:
  nonrecording `CURRENT_SOURCE_UNAVAILABLE`, no reservation/new attempt/cash.
  Existing bread `9`, meat `1350 g`, one retained issue/task, both portion IDs and
  revision remain exact. No second ingredient issue for the already-issued member.
  A companion already-issued-only obligation has zero unsent work; kitchen absence
  alone must not become a blanket denial or discard of its valid collection/
  reconciliation. Its concrete collection path stays in remaining R01/R02 coverage.

## FDP-D11 — Current diagnostic is coherent, scoped and never a positive capability

- **Sources:** `KA` Current own-check diagnostic read; `LR`; `P` §5;
  `S` OWN-02/03/07, CFG-05/06; `Q` Q-SEC-06/08, Q-NAV-06/07, Q-UX-01/02;
  `DD` Durable and current-read contract / Existing command and selector binding.
- **Layers/variants:** L3/L4; N1/N2/N3/N7; limit `1` and `8`, legacy-only server.
- **Fixture/action:** Query `sales.food.check-kitchen.read` v1 on `F_BLOCKED_TWO`
  and `F_MIXED` using exact `diagnostics.blockedTwoSelector`, `mixedSelector` and
  `pageContinuationVariant`, with the whole-check limit-8 selector separately.
  Root fields are ordered `type`, `orderId`, `afterPortionId`, `limit`; initial
  continuation is explicit null. Use current own-check authorization. Separately
  supply UNKNOWN, missing observation, legacy-only support, failed advertised diagnostic, stale
  cached observation, no-unsent check, invalid limits `0`/`9`, refresh/navigation,
  account/session/read-permission loss. Inputs do not assert actor or authority.
- **Exact outcome:** Nonempty unavailable observations have exact IDs/revisions
  `deliveryRestaurant`/`30`/count `2` and `mixedIssuedUnsent`/`50`/count `1`.
  Wrapped FOOD detail, revision, whole count and visible members agree from one
  current protected cut. Page size is bounded independently of whole count; a
  changed cut is not represented as one immutable multi-page report. Invalid or
  failed queries disclose no partial data or fabricated complete empty success.
  Legacy `sales.food.read` identity/emitted schema remains unchanged. UNKNOWN,
  missing observation and a legacy-only server never mean available. Failed
  advertised diagnostic does not fall back to legacy/cached capability. Generic
  source refusal does not become a kitchen-specific diagnosis. `NO_UNSENT_WORK`
  states zero current unsent work, not capability for later additions. Empty
  unpaid status precedence is **UNBOUND Q06**. Fresh staging rechecks current
  observation; the Master independently enforces D09/D10. Confirmed unavailable
  unsent work suppresses fresh Send/BeginCollection, while authorized Draft/Add
  remain reachable with English/Arabic explanation. Refresh/navigation/session/
  permission loss retires private observations; recovery identity remains intact.
  `DD` requires exact matching private `delivery` metadata on a DELIVERY check
  and none on other channels; D20 expands missing/malformed/privacy variants.
  Read effects on stock/kitchen/payment/cash are exactly zero.

## FDP-D12 — Saved-result validation and preview/rendering cannot dispatch work

- **Sources:** `AA` Initial guarded empty-draft integration; `GA` Additive public
  representation / Public payload fields / advisory preview; `B` §5;
  `S` REL-04, OWN-02; `Q` Q-NAV-03/07, Q-RES-02.
- **Layers/variants:** L1 input/result validation plus L3/L4; N4/N5; recreation.
- **Fixture/action:** Preview current Add form2 and legacy Add form1 without submit.
  Render a genuinely captured Draft/Add success twice, then a matching recorded
  rejection. Independently offer mismatched envelope/business codes, foreign order,
  missing detail, wrong/missing portion IDs and inconsistent revision/detail.
- **Exact outcome:** Preview retains exact form version/selection and invalidation
  and does not stage/authorize an operation. Only validated genuine success offers
  the follow-up for the exact order and actual recorded revision: `committed` is
  distinct from `food.order.draft_created` / `food.order.added`; Draft has empty
  portions, Add has the two exact selected IDs in input order, NOT_SENT/null issue.
  Matching rejection offers no follow-up. Foreign/malformed/mismatched details
  offer neither follow-up nor a new operation/replay. Renderer revision alone is
  not proof of authoritative state. Preview/render/Back/recreation creates exactly
  zero commands, reservations, issues, tasks, instructions, attempts, collections
  or cash movements. Complete result schema/rejection binding is Q03.

## FDP-D13 — Literal guarded/legacy originals survive lost reply and source change

- **Sources:** `P` §5; `B` §§5.1–5.3, 10; `S` KIT-02, REL-04/08, OWN-02;
  `Q` Q-DB-02/03, Q-RES-02/09/13; `AA` Original evidence and compatibility;
  `GA` Additive public representation; `KA` Permitted drafts and recovery.
- **Layers/variants:** L2/L3/L4; N1/N2/N4/N5/N7; guarded current and recorded legacy.
- **Fixture/action:** Capture a genuine D01/D06 original; lose its response after
  commit, terminate/restart client and Master through the supported local path,
  then retry/recover exact saved input with the same original actor and presently
  permitted recovery access. Kitchen becomes unavailable and current activity
  source absent/replaced after commit. Independently supply already-recorded
  canonical legacy Create form1, stock Add PREPARATION/ADD form1 and FOOD write v1
  ADD originals through the bound historical fixture contract.
- **Exact outcome:** Recovery yields the literal `ORIGINAL`: same original
  operation UUID, actor, form version, canonical semantic bytes/digest, service/
  fulfillment reference, quantity/recipe/price evidence, saved order/portion IDs,
  actual saved revision and complete captured source lineage. No new proof is
  retrofitted to a legacy original. Today's profile/capability does not rewrite its
  original source. No rewrap, requote, rekey, reexecution or repeated effect: one
  draft/Add, bread `10`, meat `1500 g`, no reservations/issues/tasks/money for the
  bounded case. A current read revision is allowed to differ only when clearly
  reported as current; it cannot replace the original result. Current-source
  unavailability alone cannot turn an existing original into a fresh request.
  Fresh legacy bypass remains denied (D07). Revoked disclosure is Q05, not assumed
  blanket historical authority.

## FDP-D14 — Changed semantic input/actor conflicts; a distinct order is not a retry

- **Sources:** `B` §§5.1–5.4, 10; `P` §§5, 7 wrong-order linkage;
  `S` OWN-02/11, REL-04; `Q` Q-RES-02, Q-SEC-04/09; `AA`, `GA` original rules.
- **Layers/variants:** L3/L4; N4/N5; same operation ID and separate operation IDs.
- **Fixture/action:** After genuine commit, reuse its ID with changed recipient,
  reference where bound as input, portion/quantity, expected revision, form version
  or originating actor. Reconnect with a new transport request/session for the
  same permitted original actor without changing semantic input. Separately use
  `secondIndependentCreate` and a distinct order identity for an accidental
  business duplicate.
- **Exact outcome:** Changed semantic content/actor is conflict or denied under
  the bound code, never an overwritten original or new business effect. A changed
  transport connection alone does not retag the original actor or create a new
  semantic operation. Distinct operation/order IDs are not silently treated as
  transport duplicates; explicit duplicate linkage/cancellation must preserve any
  real preparation/payment already made. Retry mismatch is not resolved by
  automatically staging another ID. Exact code/duplicate-link binding is Q03.

## FDP-D15 — Concurrent Add/revocation admits one valid current-authority outcome

- **Sources:** `P` §5; `B` §§4.4, 5.2; `S` OWN-03, CFG-05, REL-10;
  `Q` Q-DB-03, Q-RES-01/02, Q-SEC-06; `AA` Current authority; `GA` Observable behavior.
- **Layers/variants:** L3 durable production paths; N4/N7; deterministic barriers.
- **Fixture/action:** From `F_EMPTY_EXISTING` revision `20`, submit two otherwise
  valid distinct Add operation IDs with expected revision `20`. First selects only
  selectedFirst; second only selectedSecond, retaining exact per-portion fixture
  fields. In a separate run race fresh Draft/Add with atomic local permission
  revocation, holding actual source/resources valid. Do not coordinate with sleeps.
- **Exact outcome:** The revision race admits one valid serialized Add of one
  exact selected portion; the other receives the bound stale/conflict outcome.
  No two accepts against stale revision, hidden two-portion commit or partial
  loser effect. The one-serving winner captured item gross is `11400` minor;
  final delivery fee/payable is unresolved and actual collected is `0`.
  Stock remains bread `10`, meat `1500 g`, all unreserved; money/tasks/instructions
  remain zero. The revocation race has one permitted cut:
  commit wholly under then-current authorization, preserving its original, or
  refuse wholly after revocation. A precheck/client permission cache cannot admit
  a post-revocation commit. New requests after activation are denied. Exact
  recorded revisions/codes are Q03; original disclosure after revocation is Q05.

## FDP-D16 — Partition, before/after-commit failure and lifecycle remain truthful

- **Sources:** `P` §§5, 7 lost cash reply; `A` §§7–8; `B` §§5.2–5.3;
  `S` REL-03/04/07/10, OWN-02; `Q` Q-DB-03/04/06, Q-RES-02/04/09,
  Q-NAV-06/07; `C` §8; `AA`, `GA`, `KA` recovery.
- **Layers/variants:** L2/L3/L4/L5, required L6 lifecycle; N3/N4/N5; local/remote.
- **Fixture/action:** Stage exact Draft/Add, partition remote client from Master,
  suspend/terminate/reopen supported clients, then restore fresh permitted access.
  Independently inject storage failure/termination before durable commit and after
  commit before response. Master process restart is separate from UI logout.
- **Exact outcome:** Disconnected client preserves exact protected pending/private
  draft identity and shows waiting/unknown, not authoritative saved/paid/delivered
  success or an independent financial writer. Before commit: no business mutation
  or false success. After commit: one exact original recovered with its actor,
  fields/revision and zero repeated effects. Storage-full/I/O failure is explicit,
  not discarded intent/evidence or fabricated success. Reopen starts with proper
  authentication/permission checks; another user cannot adopt old intent. Human
  logout does not close/transfer cash custody or stop a healthy Master backend.
  Physical money-fact uncertainty is separately R02, never treated as rolled back.

## FDP-D17 — Current permission loss clears private views but preserves originals

- **Sources:** `A` §§7–8; `P` §§2, 5; `B` §§5.3, 6; `S` OWN-02/03, CFG-05/06;
  `Q` Q-SEC-04/06/08, Q-NAV-06/07; `LR`; `K`, `AA`, `GA`, `KA` unresolved policy.
- **Layers/variants:** L3/L4; N7; lost notification, read in flight, account switch.
- **Fixture/action:** With genuine committed D01/D06 original and visible delivery
  details, locally activate removal of write and/or own-check read permission.
  Lose the client notification; try fresh Add, direct read, list/subscription,
  cached view, diagnostic and original-result lookup. Separately revoke a session
  while a protected query still owns a pending response.
- **Exact outcome:** New unauthorized work is refused with zero effects; protected
  current reads/subscriptions/cached views reveal no private detail after access
  loss, even with stale notifications. In-flight cancellation/revocation discloses
  no provisional result. Private observations/screens clear; exact original actor,
  saved bytes/digest, service details, revision and committed evidence remain
  preserved. Which scoped nonmonetary original result may be disclosed is
  **UNBOUND Q05**; neither unconditional disclosure nor denial of every recovery
  route is assumed. Existing monetary evidence is not erased and uses an explicit
  permitted resolution path. Activity/channel disable/draining remains Q04.

## FDP-D18 — Supported restoration preserves delivery intent and exact history

- **Sources:** `B` §§5.1, 10; `S` REL-08/09, OWN-02; `Q` Q-DB-02/08/09/10,
  Q-RES-09/10/13; `O` backup/recovery and independent evidence requirements;
  `AA`, `GA`, `KA` original compatibility.
- **Layers/variants:** L2/L3/L4/L5, required L6; N5/N6; supported old/current formats.
- **Fixture/action:** Through a specified coherent backup/restore or compatible
  upgrade binding, preserve a committed two-portion blocked check, a pending exact
  Create/Add intent and recorded legacy originals. Restore to a permitted local
  environment; authenticate fresh current authorized sessions/devices. Do not
  copy raw live database files or assume bearer/device-key resurrection.
- **Exact outcome:** Original order/owner/service fields/reference/form version,
  UUIDs, canonical bytes/digest, original actor/result/revision/source lineage and
  pending obligation survive exactly. Committed blocked state remains two NOT_SENT
  portions, unpaid `0` collected, bread `10`/meat `1500 g` unreserved, zero tasks/
  issues/money/delivery effects. Restore/reopen is not a dispatch or new identity.
  Corrupt/incompatible/incomplete recovery is explicit and does not discard old
  usable state or claim zero loss. Supported recovery binds exact checkpoint/
  coverage; the concrete contract and revision set are **UNBOUND Q03**. No restore
  success is claimed by this candidate.

## FDP-D19 — Current form2 conditionally stages exactly the three DELIVERY fields

- **Status:** Draft metadata oracle READY_FOR_FREEZE; not frozen, NOT RUN.
- **Sources:** `P` §§6, 11; `S` TAX-06, OWN-02; `Q` Q-UX-01/02/04,
  Q-NAV-03/07; `AA` guarded current empty draft; `DD` Metadata and public input /
  Existing command and selector binding.
- **Layers/variants:** L1 representation/validation, L3/L4; N1/N2/N4; English/Arabic,
  DELIVERY → TAKEAWAY/DINE_IN, Back/recreation, current form2 and legacy inputs.
- **Fixture/action:** Use exact `deliveryForm.fields`, then all six
  `conditionalMetadataVariants`. Current form2 shows DELIVERY and
  FOOD_DELIVERY_RECIPIENT, FOOD_DELIVERY_CONTACT, FOOD_DELIVERY_ADDRESS. Attempt
  non-delivery input with a present details object directly at Master. Compare
  existing TAKEAWAY pickup reference and DINE_IN table fixture. Independently try
  old quoted Create as delivery entry. Compare exact complete current staged
  `draftCommandBinding.canonicalPayloadJson` and the TAKEAWAY/DINE_IN strings in
  `compatibility.canonicalNonDeliveryDraftPayloads`.
- **Exact outcome:** Valid DELIVERY stages one exact `deliveryDetails` object with
  only `recipient/contact/address`, under `sales.food.stock` v2 with outer
  `type="ACTIVITY_PROTECTED"`, `request`. Request fields are ordered `orderId`,
  `activity`, `service`, `deliveryDetails`; service is ordered `channel`,
  `reference`, `seatNote`, details `recipient`, `contact`, `address`.
  Inapplicable non-delivery metadata is absent from canonical staged bytes;
  direct present object on TAKEAWAY/DINE_IN
  refuses with zero effects. Switching a new form's channel cannot silently carry
  stale details into a non-delivery request or modify an already pending original.
  Old quoted Create is not a delivery-entry bypass. Empty/invalid DELIVERY fields
  fail before staging as D03; no implicit customer/assignment/account. Staging/
  Back/recreation creates no additional command/business effect. Existing labels
  `channel/reference/seatNote` remain labels-only: exact provided reference or
  allocated-order neutral label, never recipient/contact/address. Service seatNote
  and portion itemNote remain `""`; optional portion seatNote stays omitted in the
  fixture. Complete common result/auth/evidence/recovery schemas remain Q03; the
  current command and canonical enclosing request are explicitly bound by `DD`.

## FDP-D20 — Required current own-check delivery observation and strict privacy

- **Status:** Draft metadata oracle READY_FOR_FREEZE; not frozen, NOT RUN.
- **Sources:** `P` §§2, 5–6; `B` §§4.4, 6; `S` OWN-02/03/07, CFG-05/06;
  `Q` Q-SEC-04/06/08, Q-NAV-06/07; `KA` current check; `LR`;
  `DD` Durable and current-read contract / Existing command and selector binding.
- **Layers/variants:** L3/L4/L5; N1/N2/N3/N7; own read, list/station/handoff,
  session/attachment/navigation change, lost read response and stale callback.
- **Fixture/action:** Read `F_BLOCKED_TWO` with current owner permission using
  `diagnostics.wholeCheckSelector` / `canonicalWholeCheckSelectorJson` on
  `sales.food.check-kitchen.read` v1. Its expected `delivery` is exactly
  `diagnostics.expectedBlockedDeliveryObservation` /
  `expectedCanonicalDeliveryObservationJson`: original order UUID, revision string
  `"30"`, the three saved base details. Apply all eight
  `ownCheckMetadataVariants`, including foreign UUID/revision and malformed/missing
  data. Inspect current station, list, incoming handoff/responsibility and generic
  service projections. After a legitimate handoff acceptance, the new owner reads
  fresh through current own-check authority; no handoff execution is presumed.
- **Exact outcome:** DELIVERY has one required `delivery` observation from the same
  protected current cut, ordered `orderId`, `orderStorageRevision`, `details`, with
  the revision as a decimal JSON string and details ordered `recipient`, `contact`,
  `address`. Wrapper order is `food`, optional `kitchen`, optional `delivery`;
  missing optional observations are omitted, never emitted null. Non-delivery
  carries no `delivery`. Original FOOD legacy fields remain unchanged.
  Missing/malformed/mismatched data
  makes the check unavailable, not a usable check with empty metadata, accepting
  current draft actions from bad details, or permission for failed-read fallback.
  A failed advertised read cannot retrieve private metadata from an old cached
  wrapper. Valid details are retained only on the current private own-check page.
  They do not enter station/list/incoming handoff/responsibility/generic service
  projection or kitchen labels/item/seat notes, even if the viewer has a limited
  task or incoming-handoff grant. A newly accepted owner needs a fresh authorized
  own-check read. Current denial/session/attachment/navigation changes retire old
  details and stale callbacks; another employee cannot restore them. Read creates
  zero order/stock/task/lock/attempt/payment/cash/fulfillment effects. Complete legacy
  food, unstated kitchen scalar, common error/auth/evidence schemas remain Q03;
  delivery observation ordering and revision encoding are bound, with no missing-data
  success default.

## FDP-D21 — Compatible non-delivery omission and unsupported older-client refusal

- **Status:** Draft compatibility oracle READY_FOR_FREEZE; not frozen, NOT RUN.
- **Sources:** `B` §10; `S` REL-08, OWN-02; `Q` Q-RES-13, Q-SEC-07;
  `AA`/`GA` original compatibility; `DD` Durable and current-read contract /
  Existing command and selector binding.
- **Layers/variants:** L1 canonical representation, L2/L3/L4/L5; N4/N5; current
  non-delivery, retained legacy originals and unsupported older client.
- **Fixture/action:** Serialize the exact current TAKEAWAY/DINE_IN draft payloads
  in `compatibility.canonicalNonDeliveryDraftPayloads` and compare their complete
  `canonicalPayloadJson` strings. Independently compare retained legacy originals
  through their qualified unchanged representations. Reconstruct existing pending
  non-delivery intents. Present new delivery data to an older strict client; do not
  remove fields to force acceptance.
- **Exact outcome:** New nullable delivery metadata is omitted, not appended as
  new null keys, in existing non-delivery serialized bytes. Legacy FOOD read/result
  field set and exact original canonical bytes remain unchanged. Non-delivery
  wrapper carries no `delivery` observation. An unsupported older client may
  explicitly refuse new delivery data; no relaxed strict decoding, silently
  dropped delivery details or discarded pending original. No safe downgrade with
  new records is promised, and `DD` implies no Room migration. Original identity/
  bytes/history stay preserved through a supported compatibility path; unsupported
  input has zero business effects. Current canonical draft payloads are explicit;
  the supported version matrix, complete retained-legacy representations and full
  legacy read/result schemas remain Q03, not an excuse to rewrite old originals.

## FDP-D22 — Saved delivery metadata survives Add, retry and form reconstruction

- **Status:** Draft recovery oracle READY_FOR_FREEZE; not frozen, NOT RUN.
- **Sources:** `P` §5; `B` §§4.4, 5.1–5.3, 10; `S` REL-04/08, OWN-02;
  `Q` Q-DB-02/03, Q-RES-02/09; `AA`/`GA` original identity;
  `DD` Durable and current-read contract.
- **Layers/variants:** L2/L3/L4/L5; N1/N2/N4/N5; exact originals, stale live form.
- **Fixture/action:** Commit one current D01 draft with the exact three base
  details and original reference; then Add the two selected portions. Lose the
  response, change live form text to `Synthetic Replacement Recipient` /
  `replacement-30@example.invalid` / `Replacement Synthetic Address`, terminate/
  restart, and reconstruct/recover the saved original. Repeat the same operation
  once more. Attempt the replacement details under the original operation ID.
- **Exact outcome:** Durable Add preserves exact original deliveryDetails,
  activity/service/owner and historical item quotes; it does not overwrite the
  delivery address or create assignment/stock/money. Draft reconstruction reads
  saved original details, never the new live form text. One unchanged original
  order with original operation/actor/form/bytes/digest/result/revision survives;
  same-ID replacement content cannot overwrite it or create a second order.
  Current authorized read contains the saved base details at its current recorded
  revision, distinct from the original saved result revision. Original details
  are not copied into new user's cache or ordinary projections. Before/after
  supported restart there remain two NOT_SENT/null-issue portions, item gross
  `22800`, actual collection `0`, bread `10`, meat `1500 g`, unreserved, no tasks/
  locks/attempts/payment instructions/cash/delivery effects. Final fee/payable is
  still unresolved. Full recovery-envelope/procedure binding remains Q03.

## FDP-D23 — Kitchen support and item quotes alone do not enable operational delivery

- **Status:** Exact bounded-scope refusal oracle; not frozen, NOT RUN. Operational
  completion remains outside the READY_FOR_FREEZE bounded Draft/Add subset.
- **Sources:** `P` §§5–6, 9–11; `S` KIT-15, PAY-08; `KA` execution authority;
  `DD` Current permitted workflow / Completion evidence.
- **Layers/variants:** L3/L4/L5; N1/N2/N4; real general kitchen support only where
  independently qualified, with actual DELIVERY prerequisites still unavailable.
- **Fixture/action:** Use the current bounded Draft/Add and item-quote state. Try
  fresh delivery Send/reservation/BeginCollection/initial instruction and dispatch,
  including a separate prerequisite fixture in which genuine kitchen support is
  known but delivery execution/fulfillment remains absent. Do not substitute a
  positive client flag, route or proposed outbox task for either prerequisite.
- **Exact outcome:** Saving/Add does not create assignment, delivery fact, kitchen
  job, ingredient reservation/issue, lock/attempt/instruction or money. Current
  fresh operational delivery remains unavailable until actual execution and
  fulfillment prerequisites are implemented/qualified. General kitchen support
  alone cannot enable it; item quotation does not establish delivery fees/tax,
  final eligibility/payable or payment. UI displays that bounded limitation,
  retaining authorized Draft/Add. No accepting alternate DTO/fallback, no rekey/
  refund/release or discard of existing money evidence. Kitchen-only unavailability
  uses its specifically defined path D09; the exact separate delivery-prerequisite
  refusal encoding is **UNBOUND Q03**, never fabricated as successful delivery or
  a kitchen-only diagnosis. Remaining R01–R10 must qualify the actual full paths.

## FDP-R01 — Genuine support: reserve before actual prepaid/cashier collection

- **Status:** Remaining mandatory full-workflow coverage; **NOT RUN**, Q03/Q08.
- **Sources:** `P` §§5–6.1, 9–10; `B` §§4.4, 4.6–4.7; `S` KIT-15, PAY-01/02/03,
  CASH-03, STK-01/03/08; `Q` §5, Q-DB-03, Q-RES-02; `KA` exact execution gate;
  `DD` full operational prerequisite/charge limits.
- **Layers/variants:** L3/L4/L5 and required L6; N1/N2/N4/N5; both exact activities,
  full cash and synthetic external attestation separately.
- **Fixture/action:** Begin from `F_BLOCKED_TWO`, but qualify genuine current
  installed execution for the actual activity, DELIVERY and all required routes,
  plus actual delivery fulfillment, final charge/tax and collection prerequisites.
  No configured station/client flag stands in for support. Begin collection of
  two servings at locked payable `25080`; observe reservation before the initial
  physical instruction. Record either actual cashier cash received `30000`,
  change `4920`, or manually confirmed external tender `25080` with exact synthetic
  terminal/reference. A not-paid/insufficient partial variant cannot finalize paid.
- **Exact outcome:** Before physical collection: bread on-hand `10`, reserved `2`,
  available `8`; meat on-hand `1500 g`, reserved `300 g`, available `1200 g`.
  Ingredient issue/task count remains `0`. Full collection is exactly `25080`,
  remaining `0`, attributed to ownerCashier/current cash session. Cash posts one
  net `25080`, drawer `125080`; other drawer `100000`. External posts no cash,
  drawer `100000`, no POS provider-verification call. Payment completion does not
  issue ingredients or imply delivery: paid-unsent reservation stays `2`/`300 g`,
  explicit pending preparation, delivered quantity `0`. No silent reservation
  expiry under unknown/paid-unsent delay. Money fact, preparation, fulfillment and
  sync status stay independent. No accepting old unsupported payment DTO bypass.

## FDP-R02 — Actual physical evidence survives newly unavailable support

- **Status:** Remaining mandatory financial/recovery coverage; **NOT RUN**, Q03/Q09.
- **Sources:** `P` §§6.1, 7 lost cash reply, 9; `B` §§4.4, 4.6, 5.3;
  `S` PAY-04, STK-08, CASH-08, REL-04/10; `Q` Q-RES-02/09;
  `KA` Required ingress / Permitted drafts and recovery.
- **Layers/variants:** L3/L4; N4/N5/N7/N8; actual synthetic cash/external facts.
- **Fixture/action:** Establish an actually authorized original Start/instruction
  and simulated physical money occurrence under genuine support. Retain original
  operation/attempt, actor, cash session and net `25080` evidence; lose response/
  storage certainty. Current kitchen support then becomes unavailable. Attempt
  original fact retention, resolution/native import/application and paid
  finalization through their bound permitted routes; also attempt fresh instruction.
- **Exact outcome:** No second physical charge/instruction; original retained
  evidence/custody/unknown attempt/reservation remains exact. Kitchen absence
  cannot discard an already occurred fact or fake its rollback/refund/reassignment.
  Resolved actual cash is posted once net `25080`, drawer `125080`; external actual
  confirmation changes no drawer cash. Current authority and legitimate financial
  reservation/reconciliation rules still apply; unresolved state stays explicit
  until a permitted resolution. A fresh initial instruction remains blocked as D09.
  Nonmonetary disclosure Q05 does not authorize full cashier recovery authority.

## FDP-R03 — Paid-unsent Send converts the original reservation into one issue

- **Status:** Remaining mandatory kitchen/prepaid coverage; **NOT RUN**, Q03/Q08.
- **Sources:** `P` §6.1; `B` §4.4; `S` KIT-01/02/08/12/15, STK-08;
  `Q` Q-DB-03/04, Q-RES-02/09; `KA` Authority and exact work / Verification limits.
- **Layers/variants:** L3/L4/L5 and required L6 printer/KDS; N1/N2/N4/N5/N8.
- **Fixture/action:** Use genuinely qualified R01 paid-unsent state with its actual
  original reservation IDs. Send both exact servings; lose response/restart/retry.
  Independently make the printer offline/response unknown after commit.
- **Exact outcome:** Reservations convert once: bread on-hand/available `8`,
  reserved `0`; meat on-hand/available `1200 g`, reserved `0`. Two portion tasks for
  the fixture's one required station, same original issue/task/job identities and
  exact snapshot/allocation on replay. Actual collection remains `25080`, cash
  drawer per R01, no second payment/sale/ingredient deduction. Delivered quantity
  remains `0` until an actual delivery fact. Post-commit print failure keeps issue
  durable, explicit print/reprint uncertainty and no blind duplicate preparation
  or cancellation/restock. Payment finalization does not deduct again. Genuine
  installed execution qualification is distinct from each printer being online.

## FDP-R04 — Assigned delivery facts and projections do not infer collections

- **Status:** Remaining mandatory delivery/assignment/privacy coverage; **NOT RUN**,
  Q03/Q08/Q10.
- **Sources:** `P` §§2, 5–6, 9, 11; `A` §§7–8; `B` §§4.4, 6; `C` §§2, 5;
  `S` OWN-03/07, PAY-08, RET-11; `Q` Q-SEC-06/08, Q-UX-01/02; `LR`.
- **Layers/variants:** L3/L4/L5 and required L6; N1/N2/N4/N7; both languages.
- **Fixture/action:** From genuine prepaid R03, acknowledge preparation/ready,
  assign the exact delivery work to assignedCourier, record OutForDelivery and
  actual delivery of two servings at `2026-11-01T08:00:00Z`. Read the scoped
  courier and GRILL task projections; use another courier, another order and
  ordinary otherCashier direct/list/subscription/cache attempts. Repeat delivery
  fact using the same original identity.
- **Exact outcome:** The actual reference, recipient/contact/address, assignment,
  quantities and delivery time remain traceable; order creation at `07:00Z` is
  not the actual receipt time. Ready/payment does not automatically set delivered.
  Actual delivered quantity becomes `2` once. Prepaid collection stays `25080`,
  remaining `0`; courier customer-collection/cash-custody delta `0`; additional
  cash movement/sale/issue `0`. Courier sees only necessary assigned task/details,
  GRILL only required preparation data; unrelated customer/contact/prices/financial
  and margin canaries remain absent. No ordinary owner's order access follows
  from assignment. Actual delivery date remains separate for any eligible remedy.
  Exact task-data allowlist and delivery projection schema remain Q10/Q03.

## FDP-R05 — Courier collection disabled requires prepaid or explicit cashier collection

- **Status:** Remaining mandatory channel/payment-policy coverage; **NOT RUN**,
  Q03/Q09.
- **Sources:** `P` §9 delivery collection paragraph; `B` §§4.4, 4.7;
  `S` PAY-02/08, OWN-07; `AA`, `KA` preservation/recovery limits.
- **Layers/variants:** L3/L4; N1/N2/N7; direct COD attempts and delivered-only input.
- **Fixture/action:** Use `authority.channelPolicy.courierCollectionEnabled=false`.
  Attempt an ordinary courier-collected COD path and attempts to mark payment
  from delivery/ready/assignment alone. Compare actual prepaid/explicit cashier
  collection R01. Independently load an authentic historical COD/collector fact
  predating disablement through the allowed retained-evidence binding.
- **Exact outcome:** Ordinary collection uses prepaid delivery or explicit cashier
  collection under this disabled policy. A courier assignment grants no cashier
  drawer operation. Delivery/ready alone records zero collected amount and cannot
  set paid coverage or fabricate courier remittance. No alternate old DTO/client
  flag bypass creates cash/stock effects. Actual cashier collection follows R01
  and retains its original collector/session; it is not relabelled as courier
  cash. Historical real COD/custody evidence is preserved, not automatically
  refunded/released/reassigned. Existing disable/draining and resolution behavior
  remains **UNBOUND Q04/Q09**; this does not erase full controlled-COD requirements.

## FDP-R06 — Controlled COD separates delivered, customer-paid and remitted

- **Status:** Remaining mandatory COD/courier-remittance coverage; **NOT RUN**,
  Q03/Q09/Q10. Enabling its real policy/permissions is a separate fixture, not
  inferred from current courier-disabled prepaid scope.
- **Sources:** `P` §§5, 9; `B` §§4.4, 4.6–4.7; `S` PAY-08, OWN-07, TAX-09,
  CASH-03/11; `Q` Q-DB-03, Q-RES-02, Q-SEC-06.
- **Layers/variants:** L3/L4/L5 and required L6 custody; N1/N2/N4/N5/N7.
- **Fixture/action:** Separately establish authorized controlled courier collection,
  actual assignment and prepared two-serving obligation `25080`. Record delivery
  before customer collection, then actual courier cash received `30000`, change
  `4920`; retain custody without remitting. Later record an actual authorized
  transfer into the owner's drawer/safe and duplicate/lost-response recovery.
- **Exact outcome:** Delivered-but-not-collected: delivered `2`, actual collected
  `0`, outstanding `25080`, courier cash custody `0`, drawer `100000`. After actual
  customer collection: actual collected `25080`, outstanding `0`, courier custody
  `25080`, drawer still `100000`, remittance unresolved. Actual drawer remittance
  changes drawer to `125080`, courier custody to `0`, with shared transfer identity
  and original actors; safe variant uses its actual recipient custody. Remittance
  is no second sale/customer collection/stock issue, and retry moves no second
  `25080`. Received/change remain auditable without subtracting change twice.
  Courier still cannot operate another cashier's drawer. No missing physical
  fact is manufactured from a delivered flag or transfer acknowledgement.

## FDP-R07 — Failed/refused prepared delivery keeps cost and explicit fee/refund decision

- **Status:** Remaining mandatory failed-delivery coverage; **NOT RUN**, Q03/Q10.
- **Sources:** `P` §§7 delivery fails/refused, 9–10; `C` §5; `B` §§4.4, 4.6;
  `S` PAY-09, RET-08/12/13; `Q` Q-DB-03, Q-RES-02.
- **Layers/variants:** L3/L4/L5 and required L6; N1/N2/N4/N5; prepaid and COD custody.
- **Fixture/action:** From prepared full-cash prepaid R03, record refused/failed
  delivery of both servings, actual food condition/disposition, failed quantity,
  delivery-fee performance and a separately authorized fee/refund decision. Include
  courier custody separately for COD. Repeat the original failure fact.
- **Exact outcome before explicit money decision:** Delivered `0`, failed `2`;
  bread remains `8`, meat `1200 g`. No automatic ingredient restock or second
  negative waste issue. Actual collected `25080`, drawer `125080`, automatic refund
  `0`; money/custody history remains intact. Unperformed DELIVERY fee is eligible
  for recorded reversal under original policy (fixture gross `2280`), rather than
  every failure silently refunding all `25080` or every partial return reversing
  a performed fee. Food disposition, customer charge/refund and fee decision are
  distinct. Explicit refund/waiver amount, permission, policy and actual payout
  are Q10; unresolved refund stays an obligation, not customer wallet credit or
  false completed payout. Packaged-goods inspection remains original coverage.

## FDP-R08 — Partial delivery collection preserves exact incident and later custody

- **Status:** Remaining mandatory partial/unpaid delivery coverage; **NOT RUN**,
  Q03/Q09/Q10.
- **Sources:** `P` §§5, 7, 9; `B` §§4.6–4.7; `S` PAY-02/05/06/07, CASH-07,
  TAX-09; `Q` Q-DB-03, Q-RES-02/09.
- **Layers/variants:** L3/L4; N1/N2/N4/N5; explicit unpaid fulfillment policy.
- **Fixture/action:** Through a permitted original controlled/exceptional delivery
  route, fulfill the prepared `25080` obligation with actual cashier collection
  only `10000`, then record unpaid fulfillment. In a later independent cash session
  with opening `100000`, collect the remaining `15080` against the original
  incident. Separately request an explicitly approved write-off instead of later
  collection. No release permission is invented by this fixture.
- **Exact outcome:** First actual collection `10000`, first drawer `110000`,
  unpaid incident `15080`; no false fully-paid finalization, ingredient restoration,
  automatic employee shortage/debt or customer credit. Later actual collection
  `15080` belongs to the new current collector/session, new drawer `115080`,
  incident remainder `0`; combined actual collections `25080`. No new sale,
  fulfilled quantity or ingredient issue; bread stays `8`, meat `1200 g`. Earlier
  collection actors and closed reports remain immutable. Write-off instead needs
  explicit permission/reason/accounting treatment, moves no cash and does not
  invent payment or erase original fulfilled cost/history.

## FDP-R09 — Reports and alerts distinguish sale, collection, custody and private details

- **Status:** Remaining mandatory reporting/privacy coverage; **NOT RUN**, Q03/Q10.
- **Sources:** `P` §§4.2, 9–10; `C` §2; `B` §§4.7, 6;
  `S` TAX-09, CFG-05/06/07, OWN-03/07; `Q` Q-SEC-06/08; `LR`.
- **Layers/variants:** L3/L4; N1/N2/N7; direct reports/export/subscription/alerts.
- **Fixture/action:** Read separately the genuine full-cash prepaid, full-external,
  delivered-uncollected COD, collected-unremitted COD and remitted states. Apply
  current scope grants; remove access during read/alert/subscription and attempt
  unrelated canary/direct-ID/alternate endpoint/export access.
- **Exact outcome:** Two servings have item net `20000`, delivery fee net `2000`,
  tax `3080`, payable `25080`; actual collection/tender/custody follow the actual
  fixture phase, never the delivered count. Prepaid cash drawer `125080` includes
  opening `100000`; external drawer remains `100000`. Courier remittance `25080`
  is custody transfer, not another sale/revenue/customer collection. Partial case
  reports collection `10000` and outstanding `15080` separately. Unauthorized
  customer, margin/cost, other-order and export fields/canaries are absent before
  serialization; viewing an order/quantity does not grant export/cost access.
  Alerts deduplicate and recheck recipients; acknowledgment moves no money and
  resolves no obligation; sensitive lock-screen values are omitted. Offline
  central freshness remains explicit, not fictional consolidated-current totals.

## FDP-R10 — Explicit prepared-food refund changes actual cash, not ingredients

- **Status:** Remaining mandatory refund/correction coverage; **NOT RUN**, Q03/Q10.
- **Sources:** `P` §§7, 8, 9–10; `C` §5; `B` §4.6;
  `S` RET-08/09/12/13, PAY-13, CASH-07/12; `Q` Q-DB-03, Q-RES-02.
- **Layers/variants:** L3/L4/L5 and required L6 actual payout; N1/N2/N4/N5/N8.
- **Fixture/action:** Use the separately explicitly authorized full-cash refund
  variant after genuine prepared/paid R03; original paid allocation is `25080`.
  Change today's recipe/price, then actually refund original `25080` with original
  links/reason/tender allocation. Lose response and recover. Separately model
  pending external refund/dispute without an actual new money event.
- **Exact outcome:** Actual full cash refund once reduces paying drawer from
  `125080` to `100000`; received/change/original actor/allocations remain auditable.
  Bread stays `8`, meat `1200 g`: prepared food never automatically rebuilds
  ingredients from current recipe. Duplicate refund pays `0` additional. Pending/
  unknown external refund remains due/unknown; no fictional payout, extra cash,
  erased attestation or spendable customer balance. Today's changed prices do not
  redefine the original amount. Full-refund authorization is a supplied explicit
  policy decision, not the default for failed delivery; partial/remedy/fiscal
  eligibility and exact decision schema remain Q10/Q03.
