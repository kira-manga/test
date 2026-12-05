# Blocked unpaid FOOD cases — v1

Status: **READY_FOR_FREEZE candidate v1; all cases NOT RUN**. Use the definitions, fixed
fixtures, source citations and unresolved decisions in [README.md](README.md).
Each named variant starts independently. No case may infer positive execution
from configured routes or weaken an original requirement.

Source abbreviations: `OWNER-K` = owner kitchen decision; `KE` = kitchen-execution
contract; `AA` = activity-authority contract; `GA` = guarded Add contract; `OPS` =
original operational specification; `CAT` = original company policies/catalog;
`BLUE` = original domain blueprint; `ARCH` = original production architecture;
`QP` = original quality plan; `READ` = protected read public contract v1.1.

## FBU-01 — Permitted empty blocked unpaid draft

- **Sources:** OWNER-K; KE §Permitted drafts and recovery; AA §§Drafts and kitchen
  capability/Initial guarded empty-draft integration; OPS §§5–6/11; UX-05, REL-01/03;
  Q-UX-01/02/04/07.
- **Layers/variants:** C+P+R+W; RESTAURANT and CAFE; EN and AR; N1/N2. Use valid
  owner/current authority, each fixture service channel, and absent execution.
- **Actions:** Reach the normal FOOD draft action. Stage the current protected
  empty-draft form and explicitly submit once; inspect the committed result and
  the saved own-order through a fresh authorized read.
- **Expected:** The draft action is reachable without positive kitchen capability.
  Exactly one saved order with the requested identity, exact activity, owner and
  service details exists. It is unpaid with zero portions and no quotation. Envelope
  success `committed` is distinct from typed result `food.order.draft_created`.
  Result revision equals the independently read recorded revision. A current
  protected Master own-check read binds the observation to this exact saved check,
  recorded revision and zero unsent portions. Show confirmed branch save and
  unpaid state. A trusted UNAVAILABLE observation supplies the blocked-kitchen
  meanings. NO_UNSENT_WORK for the empty check supplies the zero-work meaning,
  never positive kitchen capability; legacy missing diagnosis is UNKNOWN. Save/Add
  remain permitted under the stated authority and no Send/collection success is
  offered from an absence or zero-work default.
  `NO_NEW_PHYSICAL_EFFECTS`; no implicit Send, Add or collection dispatch.

## FBU-02 — Quoted Add to an empty blocked check

- **Sources:** OWNER-K; GA §§Observable behavior/Public payload fields; AA §Drafts
  and kitchen capability; OPS §§3/5/6; KIT-01/15, STK-05, UX-05; Q-UX-07, Q-DB-03.
- **Layers/variants:** C+P+R+W; empty order R0/C0 at storage revision 7; EN/AR; N1/N2.
- **Actions:** Select two exact fixture portions, current catalog revision 5 and
  recipe revision 2. Stage form2 `ACTIVITY_PROTECTED_ADD`, explicitly submit, then
  independently read the saved order/result/effects.
- **Expected:** One `food.order.added` committed original; exactly the two requested
  preparation IDs in order, NOT_SENT, null issue IDs, unchanged owner/activity/service.
  Recorded revision matches the fresh authoritative order. Burger quote 20000 minor
  (200.00), or tea quote 6000 minor (60.00); collected 0; remaining equals that quote.
  Selected quantities, commercial-line anchor and notes are retained. Add remains
  reachable; a current protected Master own-check read establishes the exact
  unpaid/unsent/kitchen-blocked state. All physical-effect deltas
  are zero. Neither staging nor success rendering submits follow-up work.

## FBU-03 — Add preserves an existing quoted snapshot

- **Sources:** GA §Observable behavior; OPS §§3/5/6; CAT §§6/8; TAX-03, KIT-12,
  STK-05, UX-05; Q-DB-03, Q-UX-07.
- **Layers/variants:** C+P+R+W; R_OLD/C_OLD at revision 7; N1/N2.
- **Actions:** Add the two current-price fixture portions to the owner's supported
  unpaid nonempty check while execution remains absent.
- **Expected:** The original preparation ID, old quoted price and notes remain
  unchanged. Only two new NOT_SENT portions are added. One old 80.00 burger plus
  two 100.00 burgers totals exactly 28000 minor; one old 25.00 tea plus two 30.00
  teas totals 8500 minor. No whole-order repricing, new reservation, issue, kitchen
  work, collection or cash effect. The form targets the actual saved order/revision,
  never a renderer-only estimate or a caller-selected different FOOD activity.

## FBU-04 — Configuration and a client hint do not prove execution

- **Sources:** KE §Authority and exact work; AA §§Current authority/Drafts and
  kitchen capability; ARCH §§3.1/7/16; KIT-01/08/15, UX-08; Q-SEC-06, Q-UX-04.
- **Layers/variants:** C+P+R+W; authentic enabled activity, recipe/warehouse/routes
  and active stations; client hint AVAILABLE, actual execution UNAVAILABLE; N1/N7.
- **Actions:** Open the unpaid check and attempt the visible Send/initial-collection
  controls, including a stale enabled control. Submit a direct protected request.
- **Expected:** No configured station, recipe, company publication, cached menu,
  caller flag or client permission list enables execution. A definitive current
  kitchen-unavailable observation supports the blocked notice. An untrusted hint
  cannot support “ready/sent/payment may begin.” The Master refuses gated work
  without partial effects. No online-printer requirement or positive delivery is
  invented to replace the actual execution prerequisite.

## FBU-05 — Send and SendReserved profiles refuse unsent work

- **Sources:** KE §§Authority and exact work/Required ingress; OPS §6.1; KIT-01/02,
  STK-03, UX-06; Q-DB-03, Q-RES-02, Q-SEC-06.
- **Layers/variants:** P+R+W; R2/C2 for both public Send profiles; RESERVED_R for
  both SendReserved profiles; N1/N4.
- **Actions:** With valid current authorization/resources, explicitly request Send
  of both selected unsent portions; duplicate the identical request once.
- **Expected:** Each unavailable attempt returns nonrecording
  `CURRENT_SOURCE_UNAVAILABLE`; no committed rejection/success or new operation
  identity. Zero new issue/reservation/task/print/payment effects. Stock, retained
  reservations and quote remain exact fixture values, all portions NOT_SENT. Keep
  the original request
  identity and show a refusal, not success or an ordinary unknown when a conclusive
  typed response was actually received. No success follow-up.

## FBU-06 — Both BeginCollection profiles guard all unsent work

- **Sources:** KE §Required ingress; AA §Drafts and kitchen capability; OPS §6.1;
  BLUE §4.4; KIT-15, STK-03/08, PAY-04; Q-DB-03, Q-RES-01/02.
- **Layers/variants:** P+R+W; R2/C2 and MIXED_R; both BeginCollection profiles;
  full-check request and permitted selected-subset representation; N1/N4.
- **Actions:** Begin collection while there is any unsent portion. In MIXED_R,
  select the already-issued portion wherever selection is supported, leaving the
  two unsent portions on the same check.
- **Expected:** Current authorization/resource admission followed by absent actual
  execution gives nonrecording `CURRENT_SOURCE_UNAVAILABLE`. No collection lock,
  fresh ingredient reservation, attempt, instruction or money effect. The guard
  covers every unsent portion, not just selected or newly sent work. Existing issued
  portion, issue ID, stock deduction and kitchen evidence remain unchanged.

## FBU-07 — Locked unsent CASH Start and retained Start remain safe

- **Sources:** KE §§Required ingress/Permitted drafts and recovery; BLUE §§4.4/5;
  KIT-15, PAY-04, STK-08, UX-06; Q-DB-03, Q-RES-02/09.
- **Layers/variants:** P+R+W; RESERVED_R; (a) no Start, (b) original Start already
  retained without a fresh instruction; N1/N5.
- **Actions:** (a) Request FOOD CASH Start against the existing locked unsent
  collection. (b) Request initial physical-instruction authorization for its retained
  Start while current kitchen execution is unavailable.
- **Expected:** (a) Nonrecording source refusal before creating a payment attempt
  or acquiring fresh physical-recording capacity. (b) No fresh physical instruction;
  preserve committed Start identity, reservation/lock, existing capacity and
  unresolved custody/evidence. In neither variant is refund, stock release,
  reassignment, deletion or fictional rollback inferred. Do not turn an old payment
  DTO into an alternative execution route.

## FBU-08 — Missing exact activity cannot become a permitted draft

- **Sources:** AA §Current authority and guarded empty-draft integration; GA
  §Observable behavior; ARCH §3.1; OWN-01, TAX-07; Q-SEC-06/09.
- **Layers/variants:** C+P+R+W; fresh Draft and fresh guarded Add; current applied
  source (a) absent, (b) authentic applied empty, (c) only the other FOOD activity,
  (d) untrusted; separate (e) malformed/inconsistent retained evidence; N1/N7.
- **Actions:** Submit each fresh action under otherwise current authorization,
  retaining the request's actual RESTAURANT/CAFE activity and order scope.
- **Expected:** (a–d) Nonrecording `CURRENT_SOURCE_UNAVAILABLE` after current
  authorization/resource admission; no new order, quote or physical effect. Keep
  the observations distinct. Do not claim that the owner decision authorizes work
  with missing activity. (e) Explicit failure, never ordinary absent state or success.
  Use generic source/failure text unless a trusted cause exists; do not tell the
  user that saving/Add is presently permitted solely because kitchen sending is
  unavailable. Existing checks are retained; no whole-check disable policy inferred.

## FBU-09 — Stale permission hints lose to current Master denial

- **Sources:** AA §Current authority; GA §Observable behavior; ARCH §§5/7;
  BLUE §5.4; Q-SEC-01/03/06, Q-RES-01.
- **Layers/variants:** C+P+R+W; Draft and Add; positive cached client hint with
  current Master (a) permission revoked, (b) session expired/revoked, (c) employee
  disabled, (d) device admission retired; N7 activation completes before dispatch.
- **Actions:** Submit from the stale visible client control and directly through
  its existing captured authenticated binding; inspect the typed Master response.
- **Expected:** Fresh work is refused with the applicable safe typed denial
  (`PERMISSION_DENIED`, `SESSION_EXPIRED`, `ACCOUNT_DISABLED`, or
  `DEVICE_NOT_ADMITTED` as applicable), not authorized by the hint. No new business
  effect, positive follow-up, privacy leak or automatic rekey. The client presents
  the received denial meaning in EN/AR and a current access/reauthentication action;
  it does not convert a conclusive denial into a generic transport uncertainty.
  An old physical binding cannot adopt a successor principal.

## FBU-10 — Blocked-state UI does not grant owner or branch access

- **Sources:** AA §Current authority; GA §Observable behavior; OPS §2; ARCH §§5–8;
  READ; OWN-01/02/03/07, TAX-07; Q-SEC-04/06/09.
- **Layers/variants:** C+P+R+W; other cashier, different branch/company, scoped KDS
  identity and read-only employee; direct IDs and cached selection; N1/N7.
- **Actions:** Try opening or adding to OWNER's blocked unpaid check and creating
  a fresh draft without its applicable business permission.
- **Expected:** A notice, shared device, kitchen projection, ORDER_READ or activity
  setting supplies no mutation grant. Deny unauthorized reads/writes without
  partial private result or new order/quote/effects. Remove/withhold stale private
  content as required by current read authority. OWNER's order/history and all
  pending originals remain unchanged; no transfer or reassignment is implied.

## FBU-11 — Distinguish confirmed kitchen absence, generic source and unknown

- **Sources:** KE §Authority and exact work; AA §§Current authority/Drafts and
  kitchen capability; BLUE §§5.3/5.4; CAT §8; UX-05/06/08; Q-UX-01/04.
- **Layers/variants:** C+W with P+R current protected Master check-read observation
  and real refusal; (a) trusted current UNAVAILABLE with exact order/revision/count,
  (b) bare `CURRENT_SOURCE_UNAVAILABLE`, (c) no usable response, (d) retired/cancelled
  response context, (e) explicit UNKNOWN or legacy missing diagnosis, (f) bound
  NO_UNSENT_WORK with zero unsent portions; EN/AR.
- **Actions:** Render each public state/result on the same unpaid FOOD journey.
- **Expected:** (a) Kitchen-blocked meaning and allowed Draft/Add only with the
  otherwise verified current scope. (b) Generic required-source refusal; no guessed
  kitchen-only permission. (c) Explicit outcome unknown/original recovery, not
  “not saved,” “sent,” “paid” or a new operation. (d) No private publication or
  successful empty response. (e) Availability is unknown, not available or confirmed
  kitchen absence; preserve the known saved/unpaid state and current permitted
  Draft/Add/original recovery. (f) Only the no-unsent-work meaning; no positive
  kitchen claim or blanket issued-only collection block. Every present diagnostic
  binds exact current check/revision/count. Exact machine code, safe meaning and authorized
  guidance remain distinct from a transport exception. Missing trusted cause
  integration is an explicit verification gap, not a passing kitchen-only notice.

## FBU-12 — Blocked Add retains real source and selection validation

- **Sources:** OWNER-K; GA §§Observable behavior/Public payload fields; CAT §6;
  BLUE §§2.1/5.4; STK-05, TAX-07; Q-SEC-07, Q-DB-03.
- **Layers/variants:** C+P+R; direct malformed request plus ordinary invalid form;
  (a) zero/negative quantity, (b) 0 or 9 preparations, (c) duplicate preparation ID,
  (d) stale catalog/recipe/order revision, (e) foreign recipe/item, (f) noncanonical
  numeric revision or unsupported precision, (g) missing real route prerequisites.
- **Actions:** Attempt quoted Add while kitchen execution is absent.
- **Expected:** The owner decision supplies no accepting default. Invalid fields
  fail normalization or business admission with their safe typed validation/conflict
  meaning and zero new quote/physical effects. Current authentic catalog/pricing
  and positive exact quantities remain mandatory. A client-supplied price is not
  authoritative. A route-less quote is not a successful variant of the bounded
  profile. Field error/refresh is accessible in EN/AR; no automatic new identity.

## FBU-13 — Success validation binds the actual saved check

- **Sources:** AA §Initial guarded empty-draft integration; GA §Public payload
  fields; BLUE §5.3; UX-06; Q-NAV-03, Q-DB-03.
- **Layers/variants:** C and valid-response P+R+W; Draft and Add; (a) faithful
  recorded success, (b) envelope/business code swapped or mismatched, (c) foreign
  order, (d) missing/wrong portion IDs/order, (e) unexpected nonempty empty draft,
  (f) Add portion sent or nonnull issue, (g) foreign/missing revision details,
  (h) a current diagnostic bound to a foreign check/stale revision, negative or
  inconsistent unsent count, or NO_UNSENT_WORK despite positive unsent count.
- **Actions:** Render the committed result and request its normal follow-up view.
- **Expected:** (a) Exact order ID, actual recorded revision and correct empty or
  selected NOT_SENT/null-issue details permit only the correct saved-order follow-up.
  Code `committed` alone is insufficient; `food.order.draft_created` or
  `food.order.added` alone is not Master-commit proof. (b–h) No positive authoritative
  follow-up or new
  operation; safe explicit invalid/unavailable state. No renderer input establishes
  an authoritative revision. Rendering any result dispatches zero business commands.

## FBU-14 — Recorded rejection stays a rejection

- **Sources:** AA §Initial guarded empty-draft integration; GA §Public payload
  fields; BLUE §§5.3/5.4; UX-06; Q-NAV-03, Q-UX-04.
- **Layers/variants:** C; faithful supported recorded rejection and mismatched
  envelope/business rejection codes for Draft/Add; EN/AR.
- **Actions:** Render/revisit the stored response and use ordinary navigation.
- **Expected:** Matching typed rejection codes show the rejection and no saved-order
  follow-up, Add, Send or payment operation. Inconsistent codes/details are explicit
  invalid/unavailable results. Rendering does not stage, dispatch, acknowledge away
  an unresolved original, or turn the rejection into success. No physical fact is
  claimed reversed. Exact terminal-intent archive/acknowledgement UI remains an
  unresolved contract detail rather than an inferred automatic deletion rule.

## FBU-15 — Staging, preview and availability changes preserve intent identity

- **Sources:** AA §Initial guarded empty-draft integration; GA §§Additive public
  representation/Public payload fields; BLUE §§2.1/5.1; REL-08, UX-06;
  Q-RES-02/13, Q-NAV-03.
- **Layers/variants:** C+P+W; current Draft form2 and Add form2; saved original
  availability changes/refresh/language switch; explicit legacy form1 separately.
- **Actions:** Stage or advisory-preview without dispatch, save/restore client
  intent, rerender it, refresh capability hints, then explicitly retry once.
- **Expected:** Staging/preview/rendering dispatches zero operations. The captured
  actor, operation ID, digest, form version and canonical payload/selection are
  byte/semantic-identical under the documented canonical profile after restoration.
  No automatic form1→form2 rewrite, requote, new preparation ID or operation ID.
  Advisory preview is not a business commitment. Any fresh submission still needs
  current Master admission; saved intent alone grants no permission. Permitted
  status/original recovery is separate from blindly repeating business effects.

## FBU-16 — Nonrecording refusal retains the same retryable original

- **Sources:** AA §§Original evidence and compatibility/Initial guarded empty-draft
  integration; GA §Observable behavior; KE §Authority and exact work; BLUE §5.3;
  REL-03/04, UX-06; Q-RES-02/04.
- **Layers/variants:** C+P+R+W; Draft/Add source temporarily unreadable after valid
  current authorization/resource admission; N1/N3/N7.
- **Actions:** Receive nonrecording `CURRENT_SOURCE_UNAVAILABLE`, leave/reopen the
  journey and restore the exact intent. Restore accessibility of the same valid
  applied activity source; kitchen execution stays absent. Explicitly retry once.
- **Expected:** Initial attempt has no committed result/order/quote/effect. The
  client retains the exact original ID, actor, form/payload/digest and a refusal
  meaning. It does not permanently cache absence as a result. With valid current
  admission and authentic source restored, the same original can save one permitted
  blocked draft/Add, with FBU-01/02 expectations. No changed business input,
  current-source substitution for historical originals, or new operation identity.

## FBU-17 — Lost reply recovers the committed original despite current absence

- **Sources:** KE §Permitted drafts and recovery; AA §Original evidence and
  compatibility; GA §Additive public representation; BLUE §§5.2/5.3; REL-04/08,
  KIT-02, UX-06; Q-DB-03, Q-RES-02/09.
- **Layers/variants:** C+P+R+W; committed protected Draft/Add with response lost;
  N4/N5; original actor retains current permitted recovery/read authority.
- **Actions:** After actual durable commit, suppress reply, restart Master/client,
  make current activity source unavailable, then recover/retry the exact original.
- **Expected:** Original recorded result, actor, order, revision, quote/portions and
  source evidence are recovered unchanged. Missing current activity/kitchen source
  alone does not rekey, requote, retrofit new proof or re-execute the original.
  Exactly one draft/Add and zero physical effects remain. Do not assert access after
  recovery/read revocation; that policy is explicitly unresolved.

## FBU-18 — Canonical historical form1 originals remain compatible

- **Sources:** AA §§Original evidence and compatibility/Initial guarded empty-draft
  integration; GA §Additive public representation; BLUE §10; REL-08, UX-06;
  Q-DB-02/08, Q-RES-13.
- **Layers/variants:** C+P+R; historical `CREATE_DRAFT` form1; normalized stock
  `PREPARATION`/`ADD` form1 and retained legacy sales FOOD Add where supported.
- **Actions:** Read/recover each already-recorded canonical original with current
  permitted recovery authority. Separately submit a fresh unprotected legacy action.
- **Expected:** The saved version, original canonical bytes/actor/operation identity
  and recorded result remain compatible. No retroactive activity proof or new
  staging. The fresh legacy action cannot bypass current activity restrictions or
  acquire authority from its old representation; no new draft/Add/physical effect.
  Unsupported old financial payment DTOs remain unsupported, not alternate routes.

## FBU-19 — Duplicate, conflict and authorization races have one valid cut

- **Sources:** AA §Current authority; GA §Observable behavior; BLUE §5.2; OPS §5;
  REL-04, UX-06, STK-03; Q-DB-03, Q-RES-01/02, Q-SEC-06.
- **Layers/variants:** P+R+W; (a) identical concurrent Add original, (b) same ID with
  different selection, (c) distinct Add IDs at the same expected order revision,
  (d) Add versus applied permission revocation; N4/N7.
- **Actions:** Release two bounded requests at a saved deterministic admission/
  commit barrier, then independently read original results/order/effects.
- **Expected:** (a) One accepted addition and one original result, never four added
  portions. (b) Payload mismatch/conflict or access denial; no changed original.
  (c) At most one valid Add at that expected revision; loser receives current typed
  conflict, no partial portions. (d) A serially authorized pre-revocation commit
  persists, or a post-revocation refusal has no effects. Never a newly authorized
  commit after revocation's authoritative cut. All variants have zero physical
  effects and no automatic rekey of the loser.

## FBU-20 — Unknown transport/storage outcomes remain honest

- **Sources:** BLUE §5.3; ARCH §§11/23; CAT §8; REL-03/04/10, UX-06;
  Q-DB-03/06, Q-RES-02/04.
- **Layers/variants:** C+P+R+W; (a) client partition before response, (b) storage
  fault before conclusive commit, (c) commit then process death before response,
  (d) request never dispatched; N3/N4/N5.
- **Actions:** Attempt an otherwise permitted blocked Draft/Add. Observe client
  status, independently inspect Master state when available, reconnect and recover.
- **Expected:** No false branch-save/sent/paid success. If no conclusive response
  exists, preserve exact original and show pending/unknown plus original recovery.
  A known never-dispatched local intent is waiting for Master, not a committed
  draft. Recovery yields either no committed effects or exactly the original
  committed Draft/Add, never a second order/selection. No fresh stock or money
  work. A received typed refusal is FBU-11, not this unknown variant.

## FBU-21 — Language, Back and recreation do not replay blocked work

- **Sources:** CAT §8; ARCH §8; BLUE §§2.1/5.3; UX-05/06, REL-08;
  Q-UX-01/02/03/05, Q-NAV-03/04/06/10.
- **Layers/variants:** C+W+D; EN→AR→EN; touch/keyboard/scanner; ordinary Back,
  resize/rotation, background and cold/process recreation; pending refused/unknown
  Draft/Add and a confirmed blocked check; N3/N5.
- **Actions:** Change language and navigation/lifecycle state with each intent.
  Reauthenticate the original owner after cold start before protected restoration.
- **Expected:** Correct RTL/LTR and mixed-direction amounts/IDs; same quantities,
  payable and selected check. Blocked/refusal/unknown meanings remain translated,
  readable and announced. No missing-translation release fallback. Back/gesture/
  key-repeat does not create a fresh business submission, delete an unresolved
  original, retag its actor or generate new IDs. Permitted original lookup/recovery
  remains separate. Cold start reveals no private protected frame before current
  authentication/validation. Physical/native observations remain unverified if unrun.

## FBU-22 — Account switch and late replies keep original ownership private

- **Sources:** ARCH §§7–8/16; READ; renewal identity contract; OWN-02/03, UX-06;
  Q-SEC-04/06/08, Q-NAV-07.
- **Layers/variants:** C+P+R+W+D; A pending refused/unknown/committed-lost-reply
  Draft/Add, A→B on one admitted device, A session renewal, delayed A response;
  N3/N4/N7.
- **Actions:** Retire A's UI session, authenticate B, deliver the old reply, then
  separately reauthenticate A and use permitted original recovery.
- **Expected:** B never sees A's private order/result/notes or adopts/resubmits A's
  intent. Late A response does not publish into B or a retired context. Protected
  originals retain A, captured historical session references, payload, digest and
  operation ID. Session renewal's successor identity does not rewrite them.
  A's permitted recovery returns the original without repeat effects. Refusal of
  fresh work after revocation preserves evidence; revoked nonmonetary disclosure
  remains undecided, not a claimed positive recovery route.

## FBU-23 — Production cashier workflow acceptance family

- **Sources:** OWNER-K and owner local directive; KE §Verification limits; AA/GA
  verification sections; OPS §§5–6/11; CAT §8; OWN-03, KIT-01/02/15, REL-01/03/04,
  UX-05/06; Q-DB-03/04, Q-SEC-02/06, Q-RES-02/04, Q-UX-01/02/04/07.
- **Layers:** P+R+W, plus named D observations. Use genuine Master/services,
  production storage, protected same-device adapter or authenticated admitted LAN
  RPC. No in-memory stand-in, private bypass or developer-only checkout path.
- **Fixed core variants:** `R/C × DINE_IN/TAKEAWAY/DELIVERY × LOCAL/LAN × N1/N2`
  = 24 reset journeys. `R` is burger/RESTAURANT; `C` is tea/CAFE. Give each journey
  a separate run record. Run required supported platform roles and relevant SQLite
  drivers; enumerate exact tested Master/client pairs. Unrun required roles are
  verification gaps, never passes implied by the shared run.
- **Actions:** Owner local sign-in → normal draft form → explicit protected save →
  validate/select exact saved check → add two fixture portions → fresh order view
  → inspect translated blocked unpaid state → try Send → try initial collection
  → suppress a committed Add reply in the named N4 extension → restart/relogin →
  recover original → independently inspect stock, reservations, tasks, locks,
  payment/cash/sales and durable original result. Also run one current-permission
  revocation-before-Add N7 extension per activity/adapter.
- **Expected:** Empty draft and two-portion Add commit exactly once and remain
  unpaid/NOT_SENT. Quote is 200.00 R or 60.00 C; original owner/service/revisions
  correlate with authoritative reads. Both unavailable operations refuse without
  recording or new physical effects; no alternative collection/legacy path.
  Lost reply recovers the same original; post-cut revoked Add refuses. UI supplies
  the required EN/AR meanings, correct focus and explicit recovery without extra
  submits. Fresh persistence/RPC observations establish zero stock/cash/kitchen
  deltas rather than relying on renderer totals or mocked call counts. A missing
  trusted blocked-state producer, native adapter, real RPC or fault boundary is
  BLOCKED/NOT RUN with its concrete gap, not a substitute pass.

## FBU-24 — Kitchen absence does not erase issued obligations or money facts

- **Sources:** KE §§Required ingress/Permitted drafts and recovery; OPS §6.1;
  BLUE §§4.4/5.3; KIT-12, PAY-04, STK-08, UX-06; Q-RES-02/09.
- **Layers/variants:** P+R+W; FULLY_ISSUED_R with separate valid current financial
  admission; retained Start/unknown physical evidence or already recorded payment
  original under its existing permitted recovery route; N1/N5.
- **Actions:** Request ordinary collection of an entirely already-issued obligation
  where all independent prerequisites are satisfied. Separately recover/retain/
  resolve the original occurred physical-money fact through its supported route.
- **Expected:** Kitchen absence alone is not a blanket collection/reconciliation
  denial for already-issued work. Do not reserve or issue its ingredients again.
  No fresh kitchen availability is attached merely to discard retention, resolution,
  native import/application or paid-finalization evidence of an occurred fact.
  Preserve original identity, actor, lock/reservation, unknown status and custody as
  applicable. Other current authorization/financial failures remain refusals;
  unavailable required production routes remain BLOCKED, not fake success. No
  automatic refund/release/reassignment or historical authority is inferred.
