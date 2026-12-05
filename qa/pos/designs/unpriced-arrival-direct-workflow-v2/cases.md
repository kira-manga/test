# Frozen direct-workflow cases

Version 2, 1 November 2026. **All cases/variants: NOT_RUN. All production adapters:
UNBOUND.** Fixture labels identify exact synthetic inputs; they are not future DTO
names, accepting proof constructors or error-code precedence. Public disposition
names below come from the assigned workflow contract.

## Common oracles and prerequisites

Provision the finite fixture through actual allowed synthetic local qualification,
current Master authentication, activated authenticated policy/catalog and native
document capture. Verify source coordinates from protected production reads.
Do not construct an `AuthorizedAction`, claim a fixture body is signed, infer
authority from a file hash, or replace original history with present-day rows.

Each action uses a different stable operation ID durably retained before sending.
Its independently normalized requirement binds the exact action, operation,
original requester, target/related revisions and complete semantic content:
supplier; every SKU/product/catalog coordinate; warehouse; original delivery,
line and selected custody portion/ancestry; exact base quantity and original UOM
snapshot; tracking/inspection observation; explicit signed rule/publication;
ordered original manifests; and selected retention provenance. Use the actual
published normalizer/contract once bound, rather than copying the requirement
from the proof under test. Routing/transport incarnations are not new operation IDs.

Direct proof is actual current Master `INVENTORY_ADJUST / PERFORM` for requester R,
with no approver, approver-policy revision or approval ID. Employee-policy revision
11 comes from an authorized prior read and must still agree at execution. All
current employee/session/device/active-writer checks remain separate from proof
comparison. A zero source generation requires an actual source with generation
zero; it is neither a missing-row default nor a persisted custody/result revision.

Independently read every committed cut through production views and the immutable
history owner, using a fresh connection/process for persistence assertions. For
every conclusive refusal, conserve the entire previous cut: no new arrival or
portion observation, custody movement, qualified action-use/retention binding,
regular stock/value, PO receipt allocation, invoice/payable, financial claim value,
payment or cash effect. An authorized rejection-result/denial audit is not a
business qualification. Preserve completed originals, accepted chunks, prior
action-use/result/history and unresolved physical evidence. Storage uncertainty
must be honest and never a fabricated success/refusal or automatic new operation.

The no-money oracle is exact: A regular quantity 8/value EGP 160.00 and B regular
quantity 5/value EGP 75.00; drawer EGP 400.00 and safe EGP 900.00; unrelated supplier
payable EGP 120.00. These stay identical after every action. New invoice, payable,
payment, cash movement, recognized claim/credit value and PO receipt allocation
are all zero. Existing reservations A 2/B 1 stay unchanged, so regular available
quantities remain A 6/B 4. No selling-price publication occurs.

### UAD2-01 — Complete direct journey with exact partial custody

Layers: L2/L3; installed L4 counterpart in UAD2-07. Profiles: N0/N1/N2.
Sources: workflow contract Physical meaning/Authorization/Consistency;
purchasing §§1–4, 6, 8–9; blueprint §§4.5, 4.8–4.9, 5.1–5.3, 7; QAM-01–05/M1–M7.
Scenario links: PUR-01/03/04/06/11/16, CAT-02, REL-01/04/10; gates Q-DB-03/04,
Q-SEC-02, Q-RES-02/09. These links cover local obligations, not full scenario passes.

1. Record delivery D-MAIN with ordered lines A: 2 cartons × 12 = **24 units**,
   B: **6 units**, observed uninspected, held in W-HOLD for supplier S. Use the
   exact Record direct rule and ordered originals [DOC-A, DOC-B]. Commit cut C1:
   A uninspected 24/B uninspected 6, total physically held 30. No default inspection
   result; both lines and every action remain `UNPRICED_UNRESOLVED`.
2. Qualify **10 A units** from the live uninspected source with a new explicit
   successful inspection observation. Use the exact Qualify direct rule and a
   new operation-bound proof. C2: A uninspected 14/passed 10; B uninspected 6.
   Total held remains 30; passed held is still unavailable for regular sale.
3. Reject **4 A units** from that passed portion, with a reason and retained
   physical custody. Use the exact Reject direct rule. C3: A uninspected 14,
   passed 6, rejected 4; B uninspected 6. Held remains 30.
4. Dispatch **3 A units** from the rejected portion to **S, the exact original
   supplier**. Use the exact Dispatch rule/proof, selected source and dispatch
   observation. C4: A uninspected 14 + passed 6 + rejected 1 + dispatched 3 =
   original **24**; B uninspected **6**. Current physical held A 21/B 6 = **27**;
   cumulative dispatched 3; no sellable/value/financial effect.

Each selected partial portion has an explicit new source/custody identity and
exact ancestry back to its original line. Bind returned identities independently
and require them to be stable on replay; do not invent a child-ID algorithm.
Untouched remainders retain their exact observations/tracking. Original Record
quantity 24/6, UOM 12, original observations, actors and documents remain immutable.
Exactly one immutable action-use/retention outcome is attributable to each of the
four operation identities, with its actual selected rule/publication, retention
class/revision/provenance and exact ordered [DOC-A, DOC-B] manifests. Internal row
counts are not prescribed. No action consumes an approval.

### UAD2-02 — Identification, inspection and disposition eligibility

Layers: L2/L3. Sources: workflow Physical meaning; purchasing §4;
company catalog §6; blueprint §§2.1, 4.3, 4.5, 4.8; PUR-06, CAT-03/04/05/08;
gates Q-SEC-07, Q-RES-01. Use independent F-TRACK/F-DOOR, not C4.

| Actions | Exact expected cut/effect |
| --- | --- |
| Record L: 2.5 kg and T: 2 serialized units, missing not-yet-observed required tracking, explicitly uninspected held | L uninspected 2.5 kg; T uninspected 2 units; no fabricated lot/expiry/serial or inspection pass; no regular stock/value. |
| Qualify all 2.5 kg L with new exact lot LOT-L/expiry 2030-06-30, identification only | L remains uninspected 2.5 kg; immutable new identification; no passed-held or sellable quantity. |
| Qualify 1 of the 2 T units with previously unknown serial SERIAL-NEW-A, identification only | Selected new portion uninspected 1 with that indivisible serial; remainder uninspected 1 with its original unknown facts; original total 2. |
| Qualify that identified 1 T unit with an explicit new successful inspection; separately inspect all 2.5 kg L successfully | T passed 1/uninspected 1; L passed 2.5 kg. Both remain UNPRICED_UNRESOLVED and non-sellable; exact tracking/ancestry retained. |
| Qualify solely to split a source, with no new identification or inspection observation | Refuse a qualification with no new observation; conserve its prior cut. Splitting cannot manufacture passed inspection or qualified use. |
| Attempt to replace known lot, expiry or serial; use a lot for another company/SKU; rehabilitate an already rejected portion | Refuse the attempted qualification; all known facts, rejected custody and original history stay exact. |
| Reject eligible uninspected T remainder 1, then try to Qualify it or Reject it again under a new operation | First changes uninspected 1 to rejected 1, retaining total 2. Later commands refuse; the existing passed 1 and rejected 1 stay exact. |
| Record 5 A units explicitly refused at the door; then attempt Qualify, Reject or Dispatch of that refused source | Original total/refused 5; physical held 0 and dispatch 0. Subsequent actions refuse without changing refusal history. |
| Try Dispatch from an uninspected or passed source, to a different supplier, beyond a rejected remainder, or from an already dispatched portion | Refuse. Only exact remaining rejected-held quantity for the original supplier can leave custody; no negative remainder or second departure. |

Do not infer inspection from supplier-document purpose/hash or invoice approval.
An expired required lot cannot become regular sellable stock through this profile;
do not invent a rule that destroys physically held expired goods. Their original
custody/evidence must remain available for the authorized resolution.

### UAD2-03 — Real selected rule, sources, originals and retention

Layers: L2/L3, production negative requests. Sources: workflow Authorization;
purchasing §§2, 4, 8–9; company §1; documentary Authority/Public requests/Explicit
bounded profile/Preservation; QAM-01–05 and M1–M7; CFG-02/03/04, PUR-04/06/16;
gates Q-SEC-05/07/09. Each variation is a separate reset and changes only its
named fact. No pure-matcher result stands in for these protected commands.

| Variation against the applicable valid action | Exact expected outcome |
| --- | --- |
| Genuine current supplier/product/SKU/catalog/warehouse sources have generation **0**, with matching exact selected coordinates | The corresponding valid Record/Qualify/Reject/Dispatch has its unchanged UAD2-01 cut. A real zero coordinate is accepted; persisted result/custody revisions remain distinct. |
| Requested generation zero but actual source absent/unavailable; changed generation/revision against the exact operation-bound selection | Refuse/unavailable, without new effects; never synthesize a row or generation 1. |
| Missing/unrecognized/incomplete selected signed rule; wrong action, policy/publication/revision/branch; body or authenticated origin disagrees; combine selectors from two rules | Refuse the whole action. Another eligible rule, grant or body claim supplies no fallback. |
| Wrong/inactive/stale supplier; first product allowed but second SKU/product excluded or stale; either catalog release wrong; warehouse wrong branch/company; any related source company differs | Refuse whole action, not a first-line partial commit. Reload every actual source and retain originals. Category-only permission without authoritative membership also refuses. |
| Proof is not PERFORM; wrong original requester, employee-policy revision or independently expected operation/action/target/content; any direct approval coordinate present | Refuse whole action. Body-claimed actors and an earlier matcher agreement cannot repair proof/current-authority mismatch. |
| Selected Separate or NamedSelf rule with an otherwise valid direct proof, including named R | Refuse; no approval is fabricated/consumed. Positive genuine approval routes remain separately required and unverified. |
| Ordered selection [DOC-A, DOC-B] resolves in the reverse order; repeated ID; more than chosen rule's two originals; missing required file; wrong ID/storage revision/length/digest/media/purpose/supplier/scope | Refuse whole action and preserve every captured original. Optional presence relaxes only absence; present files still need all exact constraints. |
| Select supplemental DOC-S with wrong/missing current completed parent or actual attachment-head membership | Refuse whole action. A supplied parent ID/hash cannot establish genuine membership. A valid [DOC-A, DOC-S] selection with exact current membership remains eligible. |
| Original byte component/history is incomplete, corrupt, unsupported or unavailable after restart | Honest integrity/history/unavailable outcome; no newly qualified use or manufactured original from summaries/current rows. Preserve actual remaining components and earlier durable results. |
| Missing/wrong selected retention class/revision or unavailable/wrong authenticated policy/company/branch provenance | Refuse whole action, including when zero optional originals are selected. No inferred duration or default policy. |
| Select the actual signed optional-file Direct rule, no originals [], and explicit matching retention provenance | Valid action has its unchanged quantity cut and immutable action-use/retention selection with exact empty original list; no original is invented. |

Every action resolves its own current selected rule, requirement, original
requester and ordered originals; a successful Record proof/use cannot authorize
later Qualify/Reject/Dispatch. Select DOC-A/DOC-B using their full manifests, not
reference text, purpose or matching digest alone.

### UAD2-04 — Current Master guards and revocation at commit

Layers: L2/L3/L5. Sources: workflow Authorization/Consistency;
company §1; blueprint §§4.2, 5.1–5.3, 7–8; CFG-02/05, REL-03/04/06,
PUR-04/16; Q-SEC-01/03/04/06/09, Q-RES-01/04.

For each of Record, Qualify, Reject and Dispatch independently, submit its otherwise
valid input after requester R is disabled, lacks/has an explicit denial of the
current required grant, has an expired/revoked session, uses an unadmitted/retired
or wrong-branch device, or the Master is not the active permitted writer. Also
activate an employee-policy revision differing from the authorized prior read 11.
Expect refusal and the complete previous custody/evidence/money cut unchanged.
Client caches, pairing, service/central administration identities, quantity/cost
permissions and direct proof claims do not substitute for these checks.

Use a deterministic barrier for activation/revocation versus command commit.
Revocation first: no new protected action/use. Commit first: the permitted command
has its one exact cut/result/actor; subsequent revocation prevents fresh work and
does not rewrite it. No schedule admits a post-revocation commit under the old
grant or a partial custody/use/result state.

Resolve an earlier result only through the existing permitted original-account
or explicit scoped supervisor recovery path, with audit and unchanged original
actor. Denied recovery cannot expose the result; it also cannot delete it or grant
new inventory rights. Current documentary read/export grants still govern reading
the original bytes; inventory PERFORM alone does not grant those rights.

### UAD2-05 — Atomic history, retry, conflict and restart

Layers: L2/L3/L5. Sources: workflow Authorization/Consistency; purchasing §9;
blueprint §§4.2, 4.9, 5.1–5.4, 7–8, 10; documentary Preservation;
PUR-04/16, REL-04/08/09/10, UX-06/07; Q-DB-02/03/04/06/08/09,
Q-RES-01/02/08/09/13, Q-SEC-09.

For every stage of UAD2-01, inject failure before durable commit and after commit
before response; terminate/reopen the actual persistence/runtime process and
inspect from a fresh connection. Before commit, no stage effects/use are durable.
After commit, the exact C1/C2/C3/C4 stage outcome, original actor and selected
policy/originals persist together with one durable result, append-only audit,
ordered journal and outbox origin. Partial custody-only or use-only commits fail.

Retry unchanged operation/actor/normalized content via different transport IDs:
recover the original result/child identities once, with no repeated effect, new
inspection, approval consumption, action-use or outbox origin. Changed quantity,
supplier, tracking, original order/manifest, retention choice or actor under the
same operation conflicts/denies and conserves the original result/cut. A logout
or new user cannot adopt it. Transient uncertainty retains the exact operation;
no automatic new mutation is authorized.

Race two identical submissions of each operation: one durable origin, same stored
outcome. Separately race two different operations each dispatching the last
rejected-held **1 A unit** at C4: exactly one dispatch commits. C5 A is uninspected
14 + passed 6 + rejected 0 + dispatched 4 = 24; B uninspected 6. Current physical
held is **26**. The loser changes nothing; no two departures or negative custody.

Suppress outbox delivery/ACK, retry it after restart and keep WAN/standby absent.
Committed local results do not await those ACKs; outbox retry cannot re-execute
custody/business actions. History retains each action's exact selected
authenticated policy/publication/retention class and ordered original bytes/links.
Later supplier/catalog/retention/employee changes must not rewrite those facts.

Supported recovery includes these actions, pending operations, exact original
bytes/manifests, source ancestry, all dispositions, action-use/retention, results,
audit/journal and outboxes in one coherent cut. Missing/corrupt/unsupported
components are disclosed; current rows/proofs cannot manufacture a completed
historical action. Exercise actual supported result/history readers without
inventing a previously shipped migration or recomputing original evidence hashes.

### UAD2-06 — Permanent source, serial, lot and UOM interlocks

Layers: L2/L3/L5. Sources: workflow Consistency/Physical meaning;
purchasing §§4, 6, 9; company catalog §6; blueprint §§2.1–2.3, 4.3, 4.5, 4.8;
PUR-04/06/11, CAT-02/03/04/05/08; Q-RES-01, Q-DB-03, Q-SEC-07/09.

After C1, repeat the same delivery/line/source/custody identity under a different
operation and through arrival-v1 and ordinary receiving as well as v2. Then use
an independent genuine pre-existing arrival-v1/ordinary-receiving source fixture
and attempt the reverse reuse through v2. Refuse double use across profiles;
existing quantities/provenance remain exact. A new operation ID does not erase a
permanent source/allocation or serial interlock. Run concurrent first attempts
through different profiles and require a single permitted source origin.

For F-TRACK, a fractional serial quantity 1.5, duplicate serial in a portion,
already registered serial from another live/historical source, lot for another
SKU/company, changed known expiry/lot/serial or disconnected ancestry cannot
create a new valid qualified/dispatched identity. Refuse the invalid requested
transition and retain previous held quantities/original evidence for resolution.
Serial portions are whole indivisible units, with exact known identities; no
fractional split or replacement of original serial provenance.

Zero/negative/excess selected quantities, unsupported precision and incompatible
units refuse without rounding away units or consuming another portion. A later
approved future carton conversion 10 never changes C1's original 2 × 12 = **24**
or subsequent base-unit cuts; fresh documents use their own approved conversion.
Changing tracking/stock flags cannot bypass prior identity or available-stock
guards. Regular stock/reservations and valuation remain unchanged throughout.

### UAD2-07 — Usable local application, native evidence and pending work

Layers: genuine L3/L4/L6; shared facts cannot satisfy native runtime. Sources:
workflow Consistency; OWNER-DIRECTIVE/OWNER-DEVICE-VERIFICATION;
purchasing §§2, 8–9; company §§7–8; blueprint §§3, 5, 8;
REL-01/03/04/07/09, UX-05/06/07; Q-SEC-02/04/06, Q-NAV-04/06/07,
Q-UX-02/03/05/09/10, Q-RES-04/09. Platform/minimum OS/driver bindings UNBOUND.

Execute UAD2-01 through the installed inventory/purchasing flow with actual native
originals, current signed sources and protected Master commands: one-device and
admitted peer. Show the exact supplier/products/UOM/held dispositions, require a
real inspection observation, retain rejected-held quantity until actual dispatch
to S, and show each durable stage with `UNPRICED_UNRESOLVED`. No generated invoice,
payable, cost, payment, sellable quantity or PO acceptance can appear as a screen
side effect. Verify independent production reads, not screenshots alone.

N0/N1/N2 give identical permitted local cuts. N3 client partition preserves private
draft/pending operation and cannot produce a client/central alternative commit.
On reconnect, recheck admission/session/current policy and recover the original
outcome before fresh work. Back, account switch, logout, lifecycle termination
and reopening at each pending stage preserve original actor/operation and exact
original evidence; no duplicate tap, key/scanner repeat or recovery button repeats
physical disposition. Master service remains independent of employee UI logout.

In Arabic RTL and English LTR, quantities, supplier recipient, serial/lot choices
and held versus dispatched status retain the same meaning across touch/keyboard/
scanner inputs. Original re-open/download uses the actual scoped native file path
and exact complete bytes/digest; a URI/preview/cache/proof/summary alone fails.
Apply current documentary read/export permission and prevent the next account
from seeing private pending work. Keep Windows/macOS/Android/iPhone/iPad Master
and client native/lifecycle lanes distinct and unverified until actually run.
