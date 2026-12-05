# Frozen cases — original approval history v1

Fixture keys and expected vectors below refer to `fixtures.json`. Monetary values
are integer EGP minor units. Count logical facts by their original identities;
ordinary reads, denials or transport retries may append security diagnostics but
must not create another issuance, consumption, business effect or outbox task set.
For denials, compare to the snapshot immediately before the rejected attempt,
including any independently performed setup/revocation/edit.

The join proved by a successful history check is:

`original issuance AP → one consumed target operation OP/content → original result
and effect set → original audit/journal/outbox references`.

Every edge preserves company/branch, requestor, approver, mode, permitted action,
target operation/document/revision, content digest, bounds/reason, policy version
and original consumption identity. Changed current names/roles/policy/routing are
not replacements for these original facts. An authorized history read has no
side effects and creates no current grant.

## OH-01 — Separate issuance, consumption and genuine original join

**Maps:** CFG-01/02; Q-SEC-05; Q-UX-05; S1 §1; S2 §§4.2, 4.9, 5.1–5.3; S6 §2.
**Layers/profiles:** required L1/L2/L3, BASE-OFFLINE; L4/native UI variant #63.
**Fixture:** `discount_base`, `separate_issuance`, `discount_commit`.

1. A owns document D1 revision 17 and drawer DA. Master policy 7 permits A to
   request an approval and M to approve another person's bounded manual discount.
   Obtain AP-DISCOUNT through M's own authenticated local approval flow, bound to
   target OP-D1. A remains the cashier; M does not become its owner or custodian.
2. Independently read persisted issuance: identity matches the flow's returned AP,
   requestor A/approver M, Separate, policy 7, D1/17, OP-D1, action/line/amount/
   reason/digests and 300-second fixture expiry. Issuance alone changes no price,
   cash, stock, entitlement or business result and has zero consumptions.
3. A consumes AP-DISCOUNT on its exact target operation. Read via a fresh
   connection, then obtain a permitted history projection and traverse every join.

**Expected:** one original issuance, one consumption and one committed discount
result/effect set. D1 revision 18 has discount 1,000 and payable 19,000 (200.00 −
10.00 EGP; 5%, below both 20.00 EGP and 10% fixture ceilings). Cash 100,000, stock
4, collected 0, A's ownership and DA custody are unchanged. History retains the
same AP identity and A/M; consumption/result/audit/journal/logical outbox refer to
OP-D1 and its original content. No additional authentication identity is substituted
for A. In-flow runtime observations are separately unverified until executed.

## OH-02 — Missing or changed original approval proof refuses consumption

**Maps:** CFG-01/02, OWN-01; Q-SEC-05/09; S1 §1; S2 §§2.2, 4.2, 5.1–5.4; OC1.
**Layers/profiles:** required L1/L2/L3; BASE-OFFLINE, N4/N7.
**Fixture:** every finite row in `binding_refusals`, independently reset after
genuine OH-01 step 1. No successful consume is performed first. The two
`ceiling_refusals` rows independently test actual issuance against different
document subtotals before any grant exists.

Submit the row's exact mutation against the genuine AP. Rows cover absent/unknown
AP, changed actor/approver/action/operation/document/revision/amount/line/scope and
expired proof. Separately request a genuine issuance for 2,500/50,000 minor units
(5%, below the percentage ceiling but above the 2,000 amount ceiling), then for
1,500/10,000 (15%, above the 10% percentage ceiling but below the amount ceiling).
Where a row edits the document, do that legitimate synthetic
edit first, then compare the denied approval use with the post-edit snapshot.
The caller cannot select a different mode, approver or authority merely by editing
request fields. Supplied identities are assertions, never the authenticated actor.

**Expected for every row:** refusal with the applicable safe missing/stale/binding/
scope/limit/expiry reason; no success. Ceiling rows issue zero grants; binding rows
retain their one genuinely issued grant. Zero new consumption, business result,
business effect, cash/payment/stock/entitlement change or business outbox set.
Retain the genuine issuance identity/content and its historical requestor/approver;
do not rewrite it to fit the attempted request. Record the denied attempt as
required, without returning unauthorized related-document or approval details.
A changed authorized request needs fresh valid approval and a fresh operation
identity; creating a new identity does not make the rejected old proof valid.

## OH-03 — NamedSelf is original evidence for one named action

**Maps:** CFG-03/04; Q-SEC-05; S1 §1; S2 §4.2; OC1.
**Layers/profiles:** required L1/L2/L3; BASE-OFFLINE/N7; L4/native UI #63.
**Fixture:** `named_self`; its negative rows reset independently.

1. With the separately provisioned company-authorized NamedSelf fixture policy,
   A obtains a genuine self-approval for OP-D1/D1/17, manual discount 1,000 and the
   exact same bounds/content. A then consumes it once.
2. Read the original joined history. Requestor and approver are both A, with the
   original named-action delegation and policy version; the issuer is not silently
   replaced by M or a generic “manager.”
3. Independently attempt self-issuance as B, then as A for unpaid write-off, policy
   administration and master replacement, then as A under the Separate policy.
   Also request a forged mode/role/limit that would give any of these permissions.

**Expected:** positive case has the exact `discount_commit` vector, one named
issuance/consumption, A/A history and original DA custody. Each negative row has
zero new issuance or consumption and zero business effects. The approved discount
and its history neither expand A's allowed actions nor authorize B. Explicit deny,
company scope and delegation ceilings still apply.

## OH-04 — Master checks present authority at issuance and consumption

**Maps:** CFG-05, REL-03, OWN-01/02; Q-SEC-03/04/06; Q-RES-04; S5 §§6–8; S8.
**Layers/profiles:** required L1/L2/L3; N3/N4/N7 and BASE-OFFLINE.
**Fixture:** `current_authority_refusals`; independent resets, not cumulative
losses of access.

For issuance rows, let M retain a stale “can approve” Client projection, then
activate the row's current deny/disable/revocation/expiry/device state at the
Master. Attempt issuance using the old connected session and through an explicit
direct request. For consumption rows, first obtain genuine AP-DISCOUNT, then apply
the row's current A/grant state. Keep the Client stale, drop its notification/ACK,
or disconnect it during the change and reconnect/restart with stale state. A
Client-master partition itself permits no local independent consumption.

**Expected:** all issuance rows refuse with zero new AP identities. All consumption
rows refuse with zero consumptions/results/effect sets, and retain the already
issued AP as historical evidence. A paired device, cached grant, old RPC session,
Client requestor field or missing notification does not defeat the Master. Cash
100,000/stock 4/discount 0/payable 20,000 stay unchanged. A subsequent permitted
history route does not renew a revoked grant or enable new work.

## OH-05 — Consumption versus revocation has exactly two serial orders

**Maps:** CFG-05; Q-RES-01; Q-SEC-06; S2 §5.2; S5 §7; S8; OC1.
**Layers/profiles:** required L1/L2/L3 with deterministic barriers; N4/N7.
**Fixture:** `consume_revoke_orders`; each order resets genuine unused AP.

Use the two saved schedules. Revoke A's protected discount permission by local
policy activation 7 → 8, or invalidate the AP explicitly, at the same controlled
Master mutation boundary used to consume it. A stale Client has already submitted
the exact OP-D1, and every notification may be lost. Admission is current before
the race. There is no allowed intermediate partial business state.

| Serialized order | Exact expected outcome |
| --- | --- |
| Revocation durable first → consume reaches commit check | Consume refused; one original issuance, zero consumptions/business results/effect sets. D1 remains revision 17, payable 20,000, discount 0; cash/stock unchanged. |
| Consume durable first → revocation durable second | Original `discount_commit` survives with one consumption/result/effect set and original policy-7 A/M attribution. Current policy is 8/denied or AP revoked. No rollback, reattribution or duplicate effect. |

After either order, a fresh attempted protected discount using the old AP is
denied. Policy revocation also denies new discount authority; AP invalidation
alone does not forbid obtaining a separately authorized new grant. In the second
order, an explicitly authorized original-result recovery route still returns the
genuine original result; it confers no current discount authority. Prevalidation
alone followed by commit after durable revocation is a failure. Do not choose the
expected order from timing sleeps, notification delivery or whichever response
arrived first.

## OH-06 — Lost response, retry, restart and recovery keep the original join

**Maps:** REL-04/09, OWN-02; Q-RES-02/09/10; Q-SEC-04/09; S2 §§4.2, 5.1–5.3, 7.
**Layers/profiles:** required L1/L2/L3; N3/N4/N5. Supported replacement/native
recovery variants are unbound until real prerequisites exist; runtime runs #63.
**Fixture:** `lost_response_recovery`.

1. Obtain AP-DISCOUNT genuinely and commit OP-D1. Drop the response after durable
   commit. Preserve A's original pending command and captured AP identity. Submit
   three same-ID/same-content retries, including two concurrent deliveries. Restart
   the same Master between retries and read the result/history through a fresh
   connection/session. Repeat with a verified supported local recovery copy and
   approved epoch/device replacement when that real lane is available.
2. Activate policy 8 denying fresh discounts; change display names/roles and close
   A's original session. A permitted fresh recovery session or explicitly scoped
   supervisor R may recover the original. B logging into the same Client has no
   such grant and cannot inherit A's history or pending operation.
3. Retry OP-D1 with a changed actor or amount. Attempt to use the already consumed
   AP on a new operation, and attempt to turn its history into a newly issued AP.

**Expected:** matching retries/recovery return the original result vector, AP,
operation/document/effect identities, A/M, original policy 7 and original digest;
consumption/result/effect sets remain exactly one. Compatible changes to session,
connection, routing epoch or display name do not change semantic identity. No new
AP is issued or consumed by a history read. B is denied safe scoped access; changed
actor/content and new-operation reuse are refused with zero new business effects.
Original DA custody remains A's; current policy/session/device are never restored
from old history or bearer tokens. All original logical outbox jobs retain their
original identities and pending/uncertain/completed states; recovery does not
blindly replay physical work. A separately proven committed result is preserved
even when fresh work is denied.

## OH-07 — Missing or mismatched historical joins cannot manufacture proof

**Maps:** REL-09, CFG-02; Q-SEC-05/09; Q-RES-08/09/10; S2 §§2.2, 4.2, 4.9, 5.3, 7.
**Layers/profiles:** required L1 and production L2/L3 recovery-artifact lanes when
the declared hooks exist; N5/N6. Native artifact lanes #63 remain unbound.
**Fixture:** each `history_proof_faults` row affects only a disposable synthetic
copy produced from genuine OH-01 issuance/commit. Never seed a fake valid proof.

Ask an authorized R for joined original history, then attempt to reconstruct or
consume authority from that history. Fault rows remove issuance/consumption/original
field/format-version evidence, mismatch the recorded original digest/actor/scope/
operation, or substitute another AP that was genuinely issued for another target.
Do not use a current employee record, current policy, default mode or a cached UI
row to fill the missing historical field. A known issuance lacking consumption
does not prove that an omitted/unreplicated tail never consumed it.

**Expected:** fail the complete-history proof with explicit missing/mismatched/
unsupported evidence, retain/quarantine the conflicting synthetic evidence for
scoped reconciliation and refuse all fresh issuance/consumption based on it.
Zero new business effects or granted permission. Where an independently verified
original business result/effect set survives, it remains committed and recoverable
to an authorized caller with history explicitly incomplete; do not erase it or
invent approval attribution. Where the commit/result cannot be proved, expose
unresolved fate and preserve available originals; do not declare “unused,” “not
committed,” “failed,” or safe to execute anew. History absence alone never undoes
stock/cash or grants present authority. Unsupported codecs/native proof cannot be
accepted through permissive decoding or a made-up historical golden.

## OH-08 — Held unknown refund fate retains original approval and obligation

**Maps:** PAY-04, RET-04/10, REL-03/09/10, OWN-02; Q-RES-04/08/09;
Q-SEC-04/09; S2 §§4.2, 5.3, 7; S6 §§8.1, 9; S8; OC1.
**Layers/profiles:** required L1/L2/L3; N3/N4/N5/N6. Actual external/native/device
refund evidence is not supplied; its runtime/owner lane remains NOT RUN.
**Fixture:** `unknown_refund`.

1. M issues AP-REFUND genuinely for A's single OP-RETURN/DRET/23, one receipt-linked
   damaged-goods return, 10,000 EGP minor units, original amount/line digest and
   permitted exceptional-refund scope. Preserve receipt/evidence/inspection and
   original return entitlement. A captures one synthetic external-refund
   attestation with its original operation/AP, while response/commit availability
   is uncertain. The supported recovery copy cannot prove the original tail's fate.
2. Hold the unknown operation/attestation and nonreusable entitlement/claim evidence.
   Revoke A's fresh permission/session, change users to B, reconnect/restart, and
   attempt another return/refund or fresh operation using the old AP/history.
3. R uses the explicit scoped recovery route. Later, if genuine original committed
   outcome evidence is found, recover that outcome once; if it remains absent,
   retain the held unresolved state. Do not invent a bank response or a new AP.

**Expected while unknown:** exactly one held original pending identity and captured
attestation; original A/M and AP-REFUND remain protected, no new approval,
consumption, return result/effect set, cash movement or external-refund instruction
from retries/user changes. Return entitlement is not reusable. Current committed
return/refund totals are reported as unproved, never silently set to a chosen side
of the fixture's two possible original commit vectors. Known cash 100,000 remains
unchanged because no synthetic cash payout occurred. No protected evidence leaks
to B. Permission revocation does not delete the attestation or erase the unresolved
10,000 obligation/claim. A proved original commit yields `return_committed` exactly
once with its original approval join; absent proof remains unresolved, never an
automatic new execution or second external refund. A captured external attestation
alone is not proof of the original POS commit or bank outcome.
