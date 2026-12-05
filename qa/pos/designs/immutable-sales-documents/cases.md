# Immutable sales documents — frozen cases, version 1

All cases are **NOT RUN**. The fixture vocabulary is descriptive; it is not a
production API or an approved business/legal-number format. Source abbreviations
and exact sections are resolved in [requirements-map.md](requirements-map.md).

## Common prerequisites and assertions

Use F-SCOPE and explicitly activated F-AUTH grants. Establish each independent
F-* sale/obligation source through actual supported local production services,
synthetic data and durable persistence. Central and standby are disconnected.
Keep the source read, prepared/displayed document and independent business
ledgers available to authorized assertions. A renderer-only mock is insufficient
for the L2/L3/L4 boundary.

For every case, **Z** means zero additional sales, collections, physical cash,
refunds, stock/ingredient issues or reversals, return/deposit entitlement
consumption, and no changed original commercial/tender/allocation snapshot.
Existing copy/preparation records may progress only under the approved document
contract; their existence never proves actual delivery or paper output. For a
rejection, also require no newly successful copy/preparation/export and no
unauthorized content in response, preview, related link, cache or error. Preserve
original attribution and unresolved evidence; denial audit is permissible.

All applicable cases use protected same-device Master access and admitted remote
clients. Record Windows/macOS/Android/iPhone/iPad roles and actual minimum OS.
Healthy LAN and WAN-offline/no-standby are the common local variants. Physical
devices/peripherals remain a separate unrun campaign. Unknown U-* contracts must
be resolved explicitly, never filled by a test harness default.

## IRD-01 — Complete immutable paid-sale content

- **Requirements:** LF-UI-05; TAX-04, PAY-03, OWN-04; O §§2–4, 10; B §§2.1–2.2, 4.6, 4.9.
- **Layer/variants:** L2/L3/L4; same-device and admitted client; English/Arabic.
- **Fixture/input:** F-MIXED and full receipt VIEW grant; original company,
  branch, actors, number, fulfillment and two source lines.
- **Actions:** Open the original paid document by its authorized source identity;
  inspect the complete content and permitted prepared representation.
- **Expected:** Source company/branch labels and original number/identity are
  unchanged. Both operator and actual collector are shown with their supplied
  historical labels; viewing user is not substituted. Every item, variant,
  modifier, quantity/unit and discount/charge is faithful. Net **300.00**, tax
  **42.00**, payable **342.00** EGP; no additional inclusive tax. Recorded cash
  received **200.00**, change **18.00**, cash applied **182.00**; external amount
  **160.00**, explicitly a cashier confirmation rather than bank verification.
  Full coverage **342.00**, remaining **0.00**. Source fulfillment and links match.
  Source drawer after posting remains **982.00**, with exactly the original
  **182.00** cash effect. Required supplied zeros are not omitted as unknowns. Z.
- **Unresolved:** U-02/U-04/U-05/U-08; absence of an approved complete source blocks
  the affected integration, not the requirement.

## IRD-02 — Discount, tax and channel charges remain legible and exact

- **Requirements:** TAX-05/TAX-06; O §10; P §§3–4; B §§2.1, 4.6.
- **Layer/variants:** L2/L3/L4; F-CHANNELS as three independent documents.
- **Input/actions:** Open dine-in, takeaway and delivery sources with their
  explicit item, discount and charge snapshots. Switch between originals and
  permitted reprint previews.
- **Expected:** Original item net **200.00**, tax **28.00** and payable **228.00**;
  recorded advertised payable discount **22.80** comprises net **20.00** and tax
  reduction **2.80**. Discounted items net **180.00**, tax **25.20**, payable
  **205.20**. Dine-in service net **18.00**, tax **2.52**, total **20.52** yields
  net **198.00**, tax **27.72**, payable **225.72**. Takeaway payable **205.20** has
  no service/delivery charge. Delivery net fee **12.00**, tax **1.68**, total
  **13.68** yields net **192.00**, tax **26.88**, payable **218.88**. No hidden fee
  or reinterpretation of recorded charge bases; printing cannot choose today's
  channel/rule. All figures are source-preserving, with Z.
- **Unresolved:** U-02/U-06/U-08; rates and rules here are explicit synthetic inputs.

## IRD-03 — Promoted paid values and original disclosed terms

- **Requirements:** PRC-03, TAX-05, RET-09; P §§4–5; O §§8, 10.
- **Layer/variants:** L2/L3/L4; F-PROMO; original and marked copy, before/after policy change.
- **Actions:** View two equal-value units sold under the supplied promotion;
  later change current promotion name, price and return terms through the
  authorized source system, then reopen the historical source and copy.
- **Expected:** Original undiscounted total **185.00**, advertised discount
  **38.50**, paid total **146.50** and original allocated paid value **73.25** per
  unit. Both units and the supplied original terms remain visible; neither unit
  is presented as zero-refundable while its stored allocation is **73.25**.
  The original terms are not replaced by a later policy. Any current entitlement
  projection is explicitly separate from immutable original paid allocations. Z.
- **Unresolved:** U-02/U-06/U-08; fixture terms are synthetic supplied disclosure,
  never a production legal promise.

## IRD-04 — Exact quantities, original pack conversion and leading-zero codes

- **Requirements:** STK-05, CAT-02, TAX-03; O §§3, 10; B §§2.1, 3, 4.3; P §6.
- **Layer/variants:** L2/L3/L4; F-UNITS; compact/expanded, Arabic/English.
- **Actions:** View weighted **1.375000 kg** at original net price **88.00000000**;
  view **2** original packs of **6** units each. Later change future pack size to
  **8** and future labels, then prepare a permitted copy of the old document.
- **Expected:** Weighted original net **121.00**, tax **16.94**, payable **137.94**;
  pack net **60.00**, tax **8.40**, payable **68.40**, original base quantity
  **12**, total net **181.00**, tax **25.34**, payable **206.34**. Copy never
  reports **16** original base units. Supplied barcode **0012345678905** and
  reference **00071-A** preserve leading zeros and direction. No scale precision
  is silently rounded or inferred from a new unit definition. Z.
- **Unresolved:** U-02/U-08.

## IRD-05 — Minor-unit allocation fidelity

- **Requirements:** TAX-05, PRC-03; P §4; B §2.1; Q §6.
- **Layer/variants:** L2/L3/L4; F-REMAINDER; reordered view/pages and marked copy.
- **Actions:** Display three original **0.05** EGP units with a **0.02** fixed
  discount and supplied stable allocation identities.
- **Expected:** Allocations in stable source identity order are **0.01**, **0.01**,
  **0.00** discount and **0.04**, **0.04**, **0.05** paid. Paid total **0.13**,
  discount total **0.02**. Page/view order or locale does not reassign the residual
  or display each line as **0.04** (which would falsely total **0.12**). The
  renderer preserves recorded allocations rather than dividing afresh. Z.
- **Unresolved:** U-02/U-08; this is fidelity to an independently derived supplied
  allocation, not a new fiscal rounding selection.

## IRD-06 — Original document identity and number are durable and distinct

- **Requirements:** LF-UI-05, REL-04/REL-08/REL-09; B §§2.1, 4.9, 8; Q-RES-12.
- **Layer/variants:** L2/L3/L5; F-MIXED, F-IDENTITY; repeated read, time rollback,
  restart and supported local recovery.
- **Actions:** Reopen an original several times, change observation clock and
  locale, recover it after restart; inspect distinct supplied documents whose
  scope/namespace or display number differs.
- **Expected:** The original canonical internal identity, source operation,
  source version, supplied number **SYNTH-A-000042**, branch/authority namespace
  and original references remain stable. An original ID, transport request ID,
  view identity and copy identity are not interchangeable. No new original is
  issued by a read/reprint. A display-number collision cannot route to another
  branch/company or overwrite an original. Within an approved numbering
  namespace, no successful duplicate allocation/reuse is accepted. Clock rollback
  does not create/reuse identities. Z.
- **Unresolved:** U-01/U-02/U-10. Exact generation, legal-series format, scope and
  exhaustion outcomes cannot be accepted until the allocation contract is supplied.

## IRD-07 — Historical names, disabled records and configuration changes

- **Requirements:** TAX-03, RET-09, PUR-15, OWN-04; O §3; P §§1, 4–6; B §§2.2, 3.
- **Layer/variants:** L2/L3/L4; F-MIXED plus F-LATER-CATALOG, fresh process.
- **Actions:** After the original sale, rename/archive the supplied products,
  change variants/modifiers/price/tax/charges, rename/disable the original
  operator, change current collector/owner and ordinary company/branch display
  labels. Reopen original and prepare an authorized reprint.
- **Expected:** Original sold descriptions, quantity/unit, original actors and
  display-safe actor snapshots, original company/branch identity, prices, tax,
  discounts, charges, tender/change and terms survive. Current catalog/account
  absence never cascades into deletion of original history. A new viewing or
  copying operator may appear only as a separate authorized audit/copy actor.
  Original content is not recalculated from references. Z.
- **Unresolved:** U-02/U-08. This case covers ordinary edits/archive, not an
  independently approved legal privacy-redaction process.

## IRD-08 — Unpaid, unresolved and authorized zero-payable are different

- **Requirements:** PAY-02/PAY-04/PAY-05/PAY-11; O §§7, 10; B §§4.6, 5.3.
- **Layer/variants:** L2/L3/L4; independent F-UNPAID, F-PAYMENT-UNKNOWN, F-ZERO.
- **Actions:** Request a document for each source; inspect type, coverage,
  remaining amount and available copy action.
- **Expected:** F-UNPAID payable **342.00**, actual collected **71.00**, outstanding
  **271.00** is clearly an unpaid check/obligation, never a paid receipt. Unknown
  payment is visibly unresolved, never success inferred from a view or print.
  Neither path creates payment/paid sale or offers an automatic charge again.
  F-ZERO may be shown as a paid/authorized zero-payable document only with its
  supplied authentic source authorization: payable **0.00**, no invented cash or
  external tender. Without that authorization it is refused, not defaulted.
  All three keep preparation, payment and fulfillment distinct, with Z.
- **Unresolved:** U-02/U-04/U-05; unpaid/zero source eligibility is owned by sales/payment.

## IRD-09 — Refund and exchange links without rewriting the original

- **Requirements:** OWN-10, RET-04/RET-05/RET-06/RET-09, PAY-10/PAY-13; O §§7–8, 10;
  B §4.6; P §§4–5.
- **Layer/variants:** L2/L3/L4; F-REFUND and two independent F-EXCHANGE sources;
  due/unknown/actual-settled variants supplied by their owning workflows.
- **Actions:** View original, linked return/refund and replacement document, then
  authorized reprints. Do not perform return, refund or exchange via this action.
- **Expected:** Original F-MIXED paid total **342.00** stays unchanged. A return
  linked to its exclusive line preserves original refundable allocation
  **199.50**; pending refund is **199.50 due**, not **199.50 paid**. Original
  creator/collector are not relabelled as the return operator. For F-PROMO,
  higher replacement **96.40** has restricted offset **73.25** and actual residual
  collection **23.15**; lower replacement **61.10** has offset **61.10** and actual
  residual refund **12.15** only when settlement evidence exists. Links resolve
  only within authorized related-record scope. Refund and replacement types,
  outstanding/unknown state and original references remain distinct. Z; viewing
  never consumes entitlement or settles an obligation.
- **Unresolved:** U-02/U-04/U-06/U-08; exact refund document issuance/display policy
  is not inferred from pending refund acceptance.

## IRD-10 — Visible marked reprint, unchanged original

- **Requirements:** LF-UI-05, UX-08; O §10; P §8; B §4.9.
- **Layer/variants:** L2/L3/L4; F-MIXED and F-COPY; English/Arabic; screen/export/prepared payload.
- **Actions:** View the original and deliberately request one authorized reprint
  preparation. Inspect original source, copy result, preview and permitted output.
- **Expected:** The original remains the original paid document. Every copy
  visibly communicates reprint in the active language and links to the original
  identity/number. It cannot masquerade as a newly issued original or refund.
  Source company/branch, original actors, all commercial allocations/tenders and
  original date/number remain identical. Copy/preparation identity, requesting
  actor and preparation time are separate metadata where the approved contract
  displays them. A template change cannot change the source or conceal required
  copy marking. No mark based solely on color. Prepared output means prepared,
  not printed, delivered or fiscally accepted. Z.
- **Unresolved:** U-03/U-08; exact copy-number format/marker text/placement requires
  approval and is not manufactured by this fixture.

## IRD-11 — Same reprint operation across duplicate/lost-response retry

- **Requirements:** REL-04, UX-06/UX-08; B §§2.1, 4.9, 5.2–5.4; Q-RES-02/Q-DB-03.
- **Layer/variants:** L2/L3/L5; F-COPY; concurrent duplicate, lost response,
  restart, fresh session with an explicit authorized recovery grant.
- **Actions:** Submit the same permitted copy request/payload under its original
  stable operation ID twice; lose the response and recover/retry the same ID.
  Repeat with changed source/template payload or a different actor under that ID.
- **Expected:** Matching retries recover the original logical result/copy identity
  under current authorized recovery access. They do not create a second distinct
  copy intent or enqueue a new independent print request. Changed semantic payload
  or actor is a conflict/access rejection, never adoption of another person's
  pending work. Missing/in-progress/unknown result remains unresolved and offers
  the same original recovery identity. Logical deduplication makes no exactly-once
  paper guarantee. Z throughout.
- **Unresolved:** U-03/U-04. Unknown physical output is handled by IRD-18/#41,
  not by an automatically minted retry identity.

## IRD-12 — Separate deliberate copies preserve one original

- **Requirements:** LF-UI-05, UX-08; B §§2.1, 4.9; P §8.
- **Layer/variants:** L2/L3/L4/L5; F-COPY; two authorized users with explicit grants.
- **Actions:** Complete/recover the first copy preparation, then deliberately
  request a second one with a new operation identity. Repeat with simultaneous
  distinct authorized requests under the approved copy policy.
- **Expected:** Each accepted distinct copy has its own traceable logical
  identity/actor and visible reprint marking; all reference the same unchanged
  original document. There remains one original sale/document identity and no
  original-number reuse. A policy rejection creates no successful copy. Concurrent
  copy outcomes conform to the approved copy policy, never a fake second sale.
  No automatic counter/number rule is inferred. Z.
- **Unresolved:** U-01/U-03/U-04, including any company copy limit or copy sequence.

## IRD-13 — VIEW, print, export and field grants are separate

- **Requirements:** CFG-06/CFG-08, OWN-10; P §§1–2; B §§2.2, 4.1, 6; LF-UI-05.
- **Layer/variants:** L3/L4/L5; every F-AUTH grant combination, same-device and RPC.
- **Actions:** Request full view, print preparation, export and limited historical
  return lookup through direct IDs and alternate protected routes. Supply guessed
  roles/grants or omitted configuration in requests.
- **Expected:** A valid VIEW-only grant permits only its approved projection;
  print/export are denied. A missing/explicitly denied grant never becomes allow.
  Narrow print/export grants do not enlarge field or related-record scope. Limited
  return access does not become general browsing or full receipt/copy permission.
  Current Master checks employee/session/device and activated action/field scope;
  a preview or source ID is not proof of permission. No cost/margin or unauthorized
  contact field leaks into view, copy, export, metadata or error. Z for each path.
- **Unresolved:** U-04/U-08; no role template or absent limit is invented.

## IRD-14 — Tenant/branch/owner/relationship boundaries

- **Requirements:** OWN-01/OWN-03/OWN-07/OWN-10, TAX-07, RET-02, CFG-06;
  B §§2.2, 6; Q-SEC-01/Q-SEC-04/Q-SEC-08/Q-SEC-09.
- **Layer/variants:** L3/L4/L5; F-SCOPE wrong company/branch/organization,
  unadmitted or retired device, denied owner's active check, kitchen/courier.
- **Actions:** List/query/open/subscribe/export/copy by known foreign IDs, ambiguous
  display number and nested return/exchange reference; attempt through cached
  projection and protected same-device access.
- **Expected:** Every denied target is rejected/redacted before serialization;
  no guessed ID, shared organization, device pairing or company-admin identity
  grants branch cashier access. Authorized limited historical access exposes
  exactly the approved projection and does not transfer original order ownership.
  A link does not authorize the related receipt, refund or replacement. No sensitive
  content in denial details and no partial export/preparation. Z.
- **Unresolved:** U-04; permitted historical scopes must be explicitly granted.

## IRD-15 — Policy/session revocation after preview and at preparation commit

- **Requirements:** CFG-05/CFG-06, LF-UI-05; P §§1–2; Q-SEC-06/Q-RES-01.
- **Layer/variants:** L2/L3/L4/L5; F-AUTH; controlled activation barriers,
  expired/revoked session, disabled employee, revoked device/VIEW/print/export.
- **Actions:** Obtain a permitted preview, activate a denial, then query, prepare
  or release a new copy/export. Race activation against the authorized preparation
  boundary. Separately keep a central policy intent pending while WAN is absent.
- **Expected:** After actual local activation, stale sessions/cached grants cannot
  authorize a new operation or disclose newly denied fields. Previously visible
  sensitive caches/subscriptions are invalidated. The race has one consistent
  order: legitimately authorized committed preparation before activation, or
  rejection after it; no partly unauthorized result. Existing original and
  previously committed evidence remain intact. A pending unreceived central
  change is visibly pending; tests do not pretend it already activated. A delivered
  export is not falsely declared remotely unreadable. Z.
- **Unresolved:** U-03/U-04; physical dispatch/revocation of an already committed
  job remains #41's explicit contract, not an invented cancellation guarantee.

## IRD-16 — Logout, user switch and device move preserve attribution privately

- **Requirements:** OWN-02, CASH-06, UX-06/UX-07; O §2; B §§3, 5.3, 6;
  Q-SEC-04/Q-SEC-09.
- **Layer/variants:** L2/L3/L4/L5; F-COPY; logout/Back/account replacement,
  admitted-device move, delayed response to previous session.
- **Actions:** Start a permitted copy/preparation, lose its response, logout and
  sign in as another user; later resolve it through the explicitly permitted
  original/supervisor recovery route.
- **Expected:** Next user does not inherit previous private document, subscription,
  cached fields or grants. Delayed completion cannot render into the new account.
  Pending identity/evidence survives in protected recovery state with original
  actor; original sale operator/collector/cash custody are unchanged. Recovery
  exposes only its current permitted projection, never blanket cashier rights.
  Logout/device move does not create/replay a payment or copy request. Z.
- **Unresolved:** U-03/U-04/U-07.

## IRD-17 — Offline branch and Master-unreachable client

- **Requirements:** REL-01/REL-03/REL-07, UX-04/UX-06; O §2; B §§1, 3, 5.3;
  Q-SEC-02/Q-RES-04.
- **Layer/variants:** L3/L4/L5; F-MIXED; WAN/central/standby unavailable with
  Master healthy, then client-Master partition; mobile lock/background/termination.
- **Actions:** Query original and request authorized copy preparation; partition
  only one client, then reconnect and recover its original pending identity.
- **Expected:** Provisioned healthy local Master needs no cloud lease or fiscal/
  standby acknowledgement for permitted local document work. During partition,
  client cannot invent current authority or successful preparation/export from
  cache. Pending identities remain protected and reconnection reauthenticates/
  rechecks policy before recovery or fresh action. Availability messages reflect
  actual mobile/service state; no alternate writer or paid-sale finalization.
  Already committed original remains durable, with Z.
- **Unresolved:** U-03/U-04/U-07; any cached display must follow a separately
  approved protected-cache contract, not imply new authority.

## IRD-18 — Printer failure or unknown output never replays business effects

- **Requirements:** UX-08; O §10; P §8; B §4.9; T §7.1; Q-RES-11.
- **Layer/variants:** L2/L3/L4/L5 at document/#41 boundary; F-COPY and F-PRINT-STATES;
  unavailable printer, paper out, lost reply after send, cancellation after uncertainty.
- **Actions:** Observe the supplied print state of an already committed sale and
  its copy preparation; deliberately prepare a permitted marked reprint only
  through the approved uncertain-output workflow.
- **Expected:** Committed paid sale and original ID/tenders/stock remain intact.
  Unavailable/failed/unknown physical result is explicit; pending/prepared/sent
  cannot be reported as confirmed paper or customer delivery. A lost reply cannot
  prove paper did not emerge. Reprint is visibly marked, linked and traceable;
  unresolved earlier physical evidence is retained. No automatic sale/payment/
  stock replay, rollback or new unmarked original. Z.
- **Unresolved:** U-03/U-08; real routing/adapters/output observations are #41
  physical campaign work, all unrun here. Synthetic response is not paper evidence.

## IRD-19 — Cancellation, rapid input and navigation do not submit twice

- **Requirements:** UX-05/UX-06/UX-08; P §8; Q-UX-03/Q-UX-05; B §§5.2–5.3.
- **Layer/variants:** L3/L4/L5; F-COPY; double tap, held print shortcut, scanner
  suffix, Back, close/resize/rotation, interrupted permitted export preparation.
- **Actions:** Repeat input while a single deliberate preparation is unresolved;
  cancel before submission and at the approved post-submission boundary.
- **Expected:** Rapid/repeated input does not manufacture a second logical copy,
  original document or financial operation. Before submission, cancellation leaves
  no submitted successful copy/export. After an uncertain submission it preserves
  original operation and truthful recovery state; UI cancellation does not erase
  evidence or declare that an external physical effect was undone. Touch/keyboard
  paths require the same permissions and confirmations. Z.
- **Unresolved:** U-03/U-08/U-09; exact safe cancellation/result boundary requires
  the approved copy/export contract.

## IRD-20 — Process termination before/after preparation persistence

- **Requirements:** REL-04/REL-10; B §§4.9, 5.2–5.4; Q-DB-03/Q-DB-04/Q-DB-06/Q-RES-02.
- **Layer/variants:** L2/L3/L5; F-MIXED/F-COPY; failure before commit, durable commit
  before response, response lost, low storage/I/O failure, fresh process/connection.
- **Actions:** Terminate or inject storage failure at each meaningful preparation
  persistence/result boundary. Reopen and recover the same authorized operation.
- **Expected:** Before a conclusive commit, no false successful copy/export is
  reported. After durable commit, same identity/result/source and original actor
  recover without a fresh independent submission. Unknown effects remain unknown;
  neither absence of a client reply nor a new process means failed payment or
  absent paper. Original sale/document and all known unresolved jobs survive
  according to the supported durability contract, with Z.
- **Unresolved:** U-02/U-03/U-10; actual power-device behavior is separate from
  non-device process-failure evidence.

## IRD-21 — Supported local recovery, missing tail and unresolved copies

- **Requirements:** REL-09, RET-01, UX-08; O §8; B §8;
  Q-DB-09/Q-DB-10/Q-RES-08/Q-RES-09/Q-RES-10/Q-RES-12/Q-RES-14.
- **Layer/variants:** L2/L3/L5; F-RECOVERY; verified complete local snapshot,
  missing-tail/corrupt/unsupported copy; central unavailable throughout.
- **Actions:** Restore only through a supported authorized local path, establish
  fresh target identity/session, then view/recover originals and pending copies.
- **Expected:** Complete coverage preserves immutable original ID/number/source,
  actors, allocations, numbering state, known copy identities/results and unresolved
  print evidence. Missing/corrupt/incomplete tail is disclosed; no synthetic source,
  reconstructed tender or claimed zero-loss recovery. No old bearer/session or
  device identity is resurrected. Unknown print/refund evidence is not blindly
  replayed. No number reuse or automatic replacement original. Z.
- **Unresolved:** U-01/U-02/U-03/U-10. Missing approved local recovery prerequisite
  is BLOCKED; no fake central recovery service and no central execution.

## IRD-22 — Missing, invalid or unsupported source refuses invented history

- **Requirements:** LF-UI-05, CFG-08, REL-08/REL-10; B §§2, 3, 4.9, 5.4, 10;
  Q-DB-02/Q-DB-06/Q-DB-08; O §§3, 8, 10.
- **Layer/variants:** L2/L3/L4/L5; each F-ABSENCE variation separately; safe migration
  of supplied old compatible source and rejection of unsupported source version.
- **Actions:** Attempt full paid document and copy preparation with a missing
  required identity/actor/line/unit/tax/discount/charge/tender/fulfillment fact,
  absent original number, inconsistent totals, unsupported snapshot version or
  explicit optional absence. Supply a current catalog fallback in the request.
- **Expected:** No complete-document/copy success from missing/conflicting required
  facts. Error is safe and actionable; existing original and business ledgers are
  not overwritten/reset. No use of current time, generic company/branch/employee
  label, current price, guessed tax/category/charge/tender, zero or empty-list
  fallback to manufacture history. Explicit legitimate zero is distinct from
  unknown. Optional absent contact/terms/legal identity is not fabricated; absence
  cannot produce fiscal/delivery/return-policy claims. Supported migration preserves
  exact supplied history; unsupported migration refuses without destructive
  defaults. Z.
- **Unresolved:** U-01/U-02/U-05/U-06/U-08/U-10; exact missing-data error and allowed
  incomplete projection require approval. This design does not impose a new
  historical-data repair or legal classification policy.

## IRD-23 — Arabic RTL, English LTR and accessible marked copies

- **Requirements:** UX-05/UX-08; P §8; Q-UX-01/Q-UX-02/Q-UX-03; LF-UI-05.
- **Layer/variants:** L4; F-MIXED/F-UNITS/F-COPY; compact phone, tablet, resized
  desktop, large text, TalkBack/VoiceOver/desktop accessibility where supported.
- **Actions:** Read original and copy in Arabic, English, then switch language
  during a pending preview/preparation; navigate with touch/keyboard and inspect
  permitted prepared/exported rendering.
- **Expected:** Arabic direction and reading order remain correct; mixed-direction
  labels, **SYNTH-A-000042**, **0012345678905**, **00071-A**, decimals and currency
  preserve exact identity/value. Labels make net/tax/discount/charges/tenders/change
  and original operator versus collector unambiguous. Language/text scale/resize
  do not reinterpret money, hide required content, remove copy marking or repeat
  an action. Reprint meaning is visible and available to accessibility semantics,
  not only color. Unknown/denied states have safe localized actionable messages. Z.
- **Unresolved:** U-08; exact approved formatting/translations/templates and
  physical Arabic printer qualification belong to their separate campaigns.

## IRD-24 — Complete bounded document and export

- **Requirements:** LF-UI-05, CFG-06; B §§3, 5.4, 6; P §§2, 8;
  Q-DB-07/Q-SEC-07/Q-UX-02.
- **Layer/variants:** L3/L4/L5; F-LARGE; long/mixed-direction descriptions,
  pagination/scroll, export interruption, configured supported/oversize boundary.
- **Actions:** Read all **137** source lines and prepare a permitted complete copy/
  export; interrupt a page/export and recover according to the approved contract.
- **Expected:** Every permitted required source line appears exactly once with
  original identity/quantity/paid value; total **1,198.75** EGP from **137 × 8.75**,
  not just visible-page sum. Stable pagination never duplicates, skips or switches
  tenant. Complete output includes all required content and copy marking; partial
  output/interruption/oversize is explicitly incomplete or refused, never labelled
  complete/delivered. Bounds are enforced safely with no hidden truncation or
  unauthorized fields, and Z.
- **Unresolved:** U-03/U-04/U-08/U-09. **137** is supplied test data, not an approved
  product limit or performance target; an actual supported limit must be recorded.

## IRD-25 — Caller changes cannot replace original content or references

- **Requirements:** LF-UI-05, CFG-02/CFG-06; O §§2–3; B §§2.2, 4.9, 5.1–5.4;
  Q-SEC-05/Q-SEC-07/Q-SEC-09.
- **Layer/variants:** L3/L5; F-MIXED/F-COPY; same-device and RPC request tampering.
- **Actions:** Attempt to pass replacement company/branch label, original number,
  date, original collector, current price/tax, modified total, missing copy mark,
  different linked sale, stale source version or foreign related ID into a view/
  reprint/export request. Retry an accepted operation with altered payload.
- **Expected:** Trusted immutable source remains authoritative. Changed semantic
  operation payload is rejected under stable identity conflict rules; immutable/
  foreign/stale source replacements fail without partial mutation or leaked
  related record. Optional display request fields cannot amend original facts or
  claim unsupported fiscal/delivery evidence. Authorized rendering choices cannot
  suppress required reprint meaning. Z and no successful tampered preparation.
- **Unresolved:** U-02/U-03/U-04/U-08; exact exposed request schema needs an approved
  contract before route-specific execution.

## IRD-26 — Non-fiscal status and customer receipt evidence remain separate

- **Requirements:** TAX-08, RET-11, UX-08; O §§4, 7–8, 10; P §5;
  B §§2.1, 4.6, 4.9, 8; LF-UI-05.
- **Layer/variants:** L2/L3/L4; F-DELIVERY-EVIDENCE and F-ABSENCE fiscal/customer-date
  variants; view, export, original/copy, restart, supplied later status observations.
- **Actions:** View a paid local original with a separately supplied actual customer
  receipt event and one with no such event. Prepare a later reprint. Inspect only
  supplied fiscal status evidence; do not contact or simulate central/fiscal services.
- **Expected:** Original business date/time, actual customer receipt/delivery date
  and later preparation time are distinct. The supplied actual customer receipt
  **2026-10-20T15:45:00Z** is not replaced by original issue time
  **2026-10-18T10:20:00Z** or copy time **2026-10-24T09:00:00Z**. Missing actual
  customer evidence stays missing, with no inferred return-window start or false
  delivered state. Paid/local-saved/printed never implies fiscal submission or
  acceptance; fiscal evidence remains separate and truthful. A supplied delayed,
  rejected or accepted status may be displayed as that observed status without
  rewriting original commercial facts or number; only actual appropriate fiscal
  evidence can justify an acceptance claim. No legal entity, registration, QR,
  exemption, legal date or connector outcome is invented. Z.
- **Unresolved:** U-01/U-05/U-06/U-08. Fiscal issuance/integration/correction and
  central verification remain held; this case does not count those obligations as passed.
