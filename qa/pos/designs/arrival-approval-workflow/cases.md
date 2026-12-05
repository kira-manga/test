# Frozen full-action cases — arrival approval v1

All cases and variants are **NOT_RUN**, with the production bindings in README
**UNBOUND**. Use `fixtures.json`. Each matrix variant is an independent reset with
genuine prerequisite actions. Never construct a fake accepting approval/native
history or infer expected content from the proof being tested.

The fixed no-financial/regular-stock vector `NO_FINANCIAL_EFFECTS` applies after
every issuance, successful arrival action, denial, retry and recovery: A quantity
8/reserved 2/available 6/value 16,000 EGP minor; B quantity 5/reserved 1/available
4/value 7,500; drawer 40,000; safe 90,000; unrelated supplier payable 12,000. New
invoice/payable/payment/cash/recognized claim or credit value/PO receipt allocation
are zero. There is no sale-price or valuation publication. These are cost-free
held dispositions, not ordinary stock acceptance or financial completion.

## AAW-01 — Complete Separate approval journey

**Sources:** R1 §§1–4/6/8–9; R2 §1; R3 §§4.2/4.5/4.8–4.9/5/7; B1/B2;
F1 QAM-01–05; F2 UAD2-01. **Maps:** PUR-01/03/04/06/11/16, CFG-02;
Q-DB-03/04, Q-SEC-05, Q-RES-02/09, Q-UX-05. **Layers:** required unit/L2/L3;
installed counterpart AAW-07. **Profiles:** BASE-OFFLINE.

R remains the signed-in cashier/receiving requester throughout. For each row,
select its complete Separate rule and exact independently normalized operation,
then obtain a **new genuine approval** through distinct A's own local authentication.
Inspect issuance before consumption: original R/A, requester policy 21/approver
policy 22, selected purchasing policy 7/publication 9/rule, operation/action,
source target/revision, supplier/products/UOM, ordered [DOC-A, DOC-B] exact manifests,
content/digest and retention class/revision/provenance. Issuance alone changes no
custody/qualification/money. Consume this returned AP only on its exact operation.

| Action and frozen input | Exact committed cut |
| --- | --- |
| Record delivery: A 2 cartons × 12 = 24, B 6 units; explicit uninspected, held at W-HOLD for S | C1: A uninspected 24; B uninspected 6; held 30. |
| Qualify exactly 10 A from the actual C1 source, with a new explicit passed inspection | C2: A uninspected 14/passed 10; B uninspected 6; held 30. |
| Reject exactly 4 A from the actual C2 passed portion, damage reason, goods retained | C3: A uninspected 14/passed 6/rejected 4; B uninspected 6; held 30. |
| Dispatch exactly 3 A from the actual C3 rejected portion to original supplier S | C4: A uninspected 14/passed 6/rejected 1/dispatched 3; B uninspected 6; held 27. |

**Expected:** four distinct genuine issuances and four single-use consumptions,
one per action/operation; four immutable qualified action-use/retention origins and
four durable original result/audit/journal/outbox origins. Every original join
retains R/A, policy 21/22 and selected rule/publication; each selected document is
bound to that action's exact ordered manifest and AP. No private row count is
prescribed. Original delivery quantity 24/6, UOM 12, observations, source ancestry
and document bytes remain immutable. New partial identities are stable on replay
and point to their actual original line. Every stage stays UNPRICED_UNRESOLVED and
has `NO_FINANCIAL_EFFECTS`. R keeps its UI/session/drawer attribution; A never
becomes the receiving actor or custodian. A Record AP cannot authorize a later stage.

## AAW-02 — NamedSelf equality and distinct-actor routes

**Sources:** R2 §1; R3 §4.2; F1 QAM-02/M4; F2 UAD2-03; B1.
**Maps:** CFG-03/04, Q-SEC-05, Q-UX-05. **Layers/profiles:** required unit/L2/L3;
BASE-OFFLINE/N7; installed AAW-07.

Run AAW-01 twice with independent resets and the exact selected NamedSelf rule for
each action. First, R/R uses R's own actual authentication and actual employee-policy
revision 21, with explicit company-named R equality delegation for that exact action.
Second, distinct R/A uses R policy 21/A policy 22. All numerical cuts and custody/
financial outcomes are unchanged. Use new actual AP identities per stage/reset.

**Expected:** both complete runs commit C1→C4 with four genuine issuances and four
single-use consumptions each. Original mode/rule/identity history is R/R for the
first and R/A for the second. NamedSelf does not exclude distinct authorized actors.

Independently try R/R under Separate; X/X or A/A under a rule naming only R;
R/R when the named delegation is absent, belongs to another branch or another
action; and a body-selected mode/role/limit claiming more than the installed rule.
Each refuses issuance/consumption without new custody, qualified use or financial
effects. Valid identity equality does not grant policy administration, priced stock
acceptance, invoices, settlements or master replacement. No earlier AP is reused.

## AAW-03 — Whole-action binding and original-document refusal

**Sources:** R1 §§2/4/8–9; R2 §1; R3 §§2/4.2/4.9/5; B1/B2/B3;
F1 QAM-01–05/M1–M6; F2 UAD2-03/06. **Maps:** CFG-02/03, PUR-04/06/16;
Q-SEC-05/07/09. **Layers/profiles:** required unit/L2/L3; N4/N7.

For each of the four actions, begin from its independently reproduced valid prior
cut and genuinely issued AP. Apply each applicable finite `bindingRefusals` mutation
separately; B selection faults concern Record, inspection faults Qualify and
recipient faults Dispatch. Other mutations concern the action's actual selections:
wrong/missing AP or actual proof coordinates; direct route instead of the selected
approval mode; different requester/approver/policy revision; changed operation,
action, source target/revision, quantity, supplier/recipient or exact semantic
content; wrong rule/publication/policy; wrong/stale supplier/SKU/product/catalog/
warehouse or second-line exclusion; altered original identity/manifest/order,
incomplete byte/history authority, missing supplemental parent/head membership;
wrong/missing retention class/revision/provenance. All selected lines and files are
one protected action; a first-line match cannot produce a partial Record.

**Expected:** whole-action refusal or honest unavailable/history outcome as the
named fault requires. The entire prior cut stays exact; zero new AP consumption,
custody observation/movement, qualified action-use/retention, result effect set or
business outbox origin. Keep the genuinely issued AP and captured originals as
historical evidence; never rewrite them to fit the attempt. A safe denial/audit is
allowed but is no qualification. No fallback rule, merged selectors, category-name
inference, supplied proof, digest equality or zero-generation missing-row default
supplies authority. Required document absence refuses; optional presence still
needs exact permitted original bytes and membership. Ordinary duplicate original
capture or current source projections cannot substitute for the selected original.
`NO_FINANCIAL_EFFECTS` remains exact.

## AAW-04 — Current requester/approver authority and consume/revoke orders

**Sources:** R2 §1; R3 §5.2; R6; F1 QAM-05; F2 UAD2-04; B1.
**Maps:** CFG-05, REL-03, Q-SEC-03/04/06, Q-RES-01/04.
**Layers/profiles:** required unit/L2/L3/L5; N3/N4/N7.

Each action and mode is independently reset. Refuse issuance when its approving
employee lacks current approval authority, is disabled or cannot authenticate with
a current valid local session/admitted device. After genuine issuance, refuse
consumption for requester disable/deny, stale employee-policy revision, expired/
revoked requesting session, unadmitted/retired/wrong-branch device, inactive/retired
writer, revoked actual approver permission, or actual expired/revoked/consumed AP.
An already-consumed AP refuses fresh/conflicting use; an identical authorized
original retry recovers the independently proved committed result, never consumes
again or reverts to the old pre-consume cut.
Keep the Client's stale allowed/proof projection and miss every notification/ACK;
repeat with disconnect during change and reconnect/restart. A still-disconnected
Client cannot commit against its cache.

Use saved deterministic orders at the shared protected commit boundary for requester
permission revocation, actual approver approval-right revocation and explicit AP
invalidation. Revocation first: refuse consume and keep the previous C0/C1/C2/C3
cut with no qualified action/use. Consume first: retain exactly its C1/C2/C3/C4
result and original R/A or R/R history after revocation, with no rollback or
relabeling. No precheck permits later commit after durable revocation. Revocation
does not delete an unresolved command or original document. Scoped recovery may
resolve the genuinely committed original without permitting fresh work. Invalidating
one AP alone does not forbid obtaining a separately authorized new AP; it forbids
using that old AP again. `NO_FINANCIAL_EFFECTS` holds in both orders.

## AAW-05 — One consumption, atomic faults and original retries/restart

**Sources:** R1 §9; R3 §§4.2/4.9/5/7–8; F1 QAM-05; F2 UAD2-05; B1/B2.
**Maps:** PUR-04/16, REL-04/09/10; Q-DB-03/04/06/09;
Q-RES-01/02/09/10; Q-SEC-04/09. **Layers/profiles:** required unit/L2/L3/L5;
N3/N4/N5 and BASE-OFFLINE.

At each of the four stages, after genuine issuance, inject conclusive failure
before protected commit and separately failure after commit before response.
Before commit: prior cut, zero durable consumption/qualified-use/business effects;
keep original AP/operation/evidence and retry only the same original command once
its fate is conclusively known. If fate is not conclusive, use AAW-06.
The Dispatch pre-commit fault precedes any new departure instruction/observation;
already observed departed goods are retained as AAW-06 evidence, never sent again.
After commit: the stage's exact cut, AP consumption, selected originals/retention,
original result/audit/journal/outbox commit together; no consume-only or custody-only
cut is allowed. Inspect through fresh production connections and actual process restart.

Send three identical operation/content retries, including two concurrent deliveries
and one after restart/fresh authorized session, with different transport IDs.
Recover the same original AP/result/source/child identities once. AP, actor,
action/mode/rule/policy, exact requirement/digest and document-use provenance stay
original even after current names, permission, supplier/catalog or retention
changes. No new consume/action-use/outbox origin or physical dispatch is created.

Changed actor, content, quantity, selected originals/order, retention, target or
operation reuse conflicts/refuses without changing the committed cut. A new
operation attempting the already consumed AP also refuses. X signing into R's
Client cannot adopt the pending command or read protected recovery evidence without
an explicit scoped grant. AP/history does not restore old sessions or device keys.
Suppress WAN/standby/outbox ACK and retry delivery after restart: local completion
does not wait; outbox dispatch never re-executes receiving/inspection/departure.

## AAW-06 — Incomplete history and unknown dispatch fate stay held

**Sources:** R1 §§6/8–9; R3 §§4.2/4.9/5.3/7–8; R6; B1/B2;
F1 QAM-05; F2 UAD2-05/07. **Maps:** PUR-16, OWN-02, REL-03/09/10;
Q-RES-04/08/09/10; Q-SEC-04/09. **Layers/profiles:** required unit/L2/L3/L5;
N3/N5/N6; native recovery bindings UNBOUND.

From a genuine committed action, make disposable synthetic fault copies with
missing/mismatched issuance, actual original approver/requester policy, consumed
operation/content/target, original document-use/retention or native producer/history
proof. An authorized supervisor may inspect available originals; current employee,
policy or summary rows cannot fill the missing historical link. Refuse complete
history qualification and all new approval authority derived from that copy.
Preserve any independently proved committed result/cut with history explicitly
incomplete; never uncommit it or invent attribution. Missing original bytes must
not be replaced by a fabricated file with a copied expected hash.

Separately start at C3 and genuinely obtain the Dispatch AP. Capture one explicit
physical observation that 3 A left for original S, with the original command/AP,
while its durable result is unknown and the supported recovery copy lacks tail
proof. Keep one held pending operation, that one departure observation and exact
original AP/document/ancestry evidence. Revoke current access, switch to X and
reconnect/restart. Refuse automatic new operation, re-dispatch, AP reuse, deletion,
false success or inferred failure/unused AP. Do not silently choose C3 or C4 as
the proved current committed cut; show the disclosed 3-unit unresolved departure.
Known regular stock and money remain exact. R or an explicitly scoped supervisor
may resolve the original; X has no inherited access. If genuine original commit
proof later appears, recover C4 once with the original join and no new departure.
Otherwise retain the held unresolved state and original evidence.

## AAW-07 — In-flow own authentication and usable local outcome

**Sources:** R2 §8; R6; B1/B2; F2 UAD2-07; O1.
**Maps:** OWN-02, REL-03/04/07, UX-05/06/07; Q-UX-05,
Q-SEC-04/06/09; Q-RES-04/09. **Layers:** required applicable non-device production
application integration, plus installed L4/L6/runtime variants in #63. Minimum
OS/driver/device bindings UNBOUND. **Profiles:** BASE-OFFLINE, N3/N4/N5/N7.

Execute the complete AAW-01 and both AAW-02 variants in the actual local purchasing
flow: one-device protected adapter and admitted peer. R remains the operating
cashier throughout. Display exact supplier/items/UOM/held quantities, selected
action/approval requirement and explicit inspection/rejection/dispatch observations.
Prompt A for A's own authentication on each distinct-actor route, including
NamedSelf R/A; prompt R's own authentication only for its explicit NamedSelf
equality route. An existing R token, another person's
credential, cancel/back or a requested mode cannot approve on behalf of A.

Cancelled/failed approval leaves the action uncommitted and its original pending
input/evidence recoverable. Successful approval returns to R's original operation;
it does not log R out, switch to A's workspace, leak credential/private data or
change original receiving/cash custody attribution. Rapid taps/key/scanner repeats
produce one target operation, one AP consume and the original outcome. Back,
account switch or lifecycle termination at a pending stage retains protected
original actor/operation/evidence; recovery never creates an automatic new action.

Show each C1→C4 durable stage as unpriced unresolved and distinguish held/inspected/
rejected/dispatched quantities. No invoice, payable, price, cost, paid confirmation
or sellable-stock increase appears merely because approval succeeded. Verify
independent production reads, not screenshots alone. Current documentary read/export
grants independently govern original bytes. Arabic RTL/English LTR and required
Windows/macOS/Android/iPhone/iPad Master/Client roles keep these same meanings;
every unexecuted native/OS/peripheral lane remains NOT_RUN.
