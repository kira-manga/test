# Master RPC session revocation cases v1

All eight cases are frozen specifications with execution status **NOT RUN**.
Fixtures and variant IDs are in [fixtures-v1.json](fixtures-v1.json).
Each stable variant identity is its case ID plus the fixture's variant label.
R-* references and pending P-* policies are defined in [README.md](README.md).
No outcome below is an execution result.

## Shared fixture, boundaries and assertions

F-ORIGINAL is a synthetic provisioned branch B1 with enabled interactive
employee A, admitted device D1, original access credential alias CA0, session
S0, generation 9, admission revision 7 and original exact SDK lifetime L0.
The protected native peer and actual authenticated Host callback establish L0;
the fixture's symbolic labels alone do not create admission or a connection.
F-SUCCESSOR uses a different lifetime L1 even when SDK key, fingerprint and SDK
generation match L0. A later employee/session never adopts the original login.

Every variant starts independently. F-OPEN starts with no recorded cash
session or opening movement for assigned drawer DA. Its physical counted float
is 1,000.00 EGP (100,000 minor units); recording it is not a sale or new customer
collection. The one permitted opening yields exactly one cash session owned by
A, one original opening effect/result/audit identity, recorded opening float
100,000 minor units, and sales/revenue/collections zero. Sentinel stock,
entitlements and previously committed actors/documents stay unchanged.

On a denied opening, compare the committed business view immediately before
the request with the view after it: no new cash session, float movement,
business-success audit/result, financial/stock/entitlement effect or business
outbox. A durable rejection or security-attempt audit is not a business success
and is not forbidden by this assertion. Do not confuse the physical counted
float with an electronically created cash movement.

F-REPORT separately grants purchase-cost view and export. Revoking those grants
does not revoke unrelated quantity visibility. The self-session identity read
returns exactly the semantic original organization, company, branch, actor,
device, session, generation and admission-revision identities; it has no bearer,
refresh secret or permission grant. It is not the more general auth.me contract.

Use these observable order markers, never an inferred lock or SDK algorithm:

- I: fresh original-identity authorization observed.
- M: the security mutation is durably applied/validated locally, confirmed by an
  independent current-authority read. Staged intent or a Client ACK is not M.
- O: current Master authorization of the selected operation/resource.
- B: durable business commit of effects, original result, audit and outboxes.
- D: the next protected control/disclosure authorization for an identified output.
- E: output actually observed at the intended original recipient.
- R: local retirement or Host closing is observable and new publication unavailable.
- C: confirmed teardown of the exact original physical lifetime.

The authority read used for a post-M assertion must occur after M. A request
that merely overlaps M without an observed order belongs in the named overlap
cell. Pause at observable boundary seams with deterministic barriers. Do not
pretend a mocked admission/commit/output is production integration.

For every case: use direct protected request paths; record current authority,
original identity/lifetime, order markers, result and independent committed
business view. Refusal emits no private credentials or diagnostic data. Client
permissions, request-body actor/device IDs, discovery labels and notification
ACKs provide no authority. Preserve unresolved original operation and physical
evidence on denial, closure, lost replies or restart.

## MRSR-01 — Fresh original identity is necessary and is not a resource grant

**References:** R-AUTHORITY, R-ORIGINAL-IDENTITY, R-PHYSICAL, R-DISCLOSURE,
R-FLOAT. OWN-01/OWN-02/CFG-03/CFG-06; Q-SEC-01/03/04/08.
**Layers/profiles:** L1 supporting; L2/L3 required production; N2.
**Fixtures:** F-ORIGINAL, F-OPEN, F-REPORT; independent resets.

1. With currently valid CA0 and exact callback L0, request the protected
   self-session identity. Attempt it twice without a security change.
2. Independently deny A cash opening and purchase-cost/export access in current
   policy while keeping original employee/session/native/physical identity and
   self-read eligibility valid. Repeat the fresh identity read, then directly
   request cash opening and the protected report/export using a Client ALLOW hint.
3. Reset with cash.open explicitly granted within the company ceiling. Freshly
   authorize and record the one 1,000.00 opening.
4. Independently exercise each invalid-original variant: absent/invalid/expired/
   revoked credential, disabled employee, wrong purpose, and a changed employee,
   session, generation, device, branch or admission revision. Also exercise
   missing/conflicting/stale actual peer evidence and absent/nonpositive/infinite
   trusted SDK lifetime. Qualified native expiry precedes SDK expiry in one
   variant; SDK expiry precedes still-current native identity in another.

**Exact expected results:** Steps 1 and 2 return the original eight identities,
reuse the same original application session on L0, and disclose no secret or
permission grant. Step 2 denies every ungranted resource; F-OPEN and protected
data remain unchanged/undisclosed. Step 3 produces the exact F-OPEN success
state once. Every step-4 binding/authorization refuses and never substitutes a
successor principal or lifetime. A positive finite SDK bound cannot substitute
for current native qualification. For expiry, test strictly before/after each
bound; no exact equality rounding policy is invented. Owned credential copies
are absent from public results/diagnostics. Temporary verification copies are
cleared at verification completion; binding-owned copies are released on failed
binding or retirement. Caller-owned credentials remain caller-owned and are
never supplied as a caller-owned mutable secret to the principal source.

**Failure/cancellation variant:** Cancel a pending fresh original-principal read,
or have it fail without a usable principal. Cancellation propagates or the
operation refuses closed as applicable; no accepting fallback or sensitive
error appears. A successful binding may retain its private owned copy only
until retirement. A cancelled/failed check supplies no operation permit.

## MRSR-02 — Existing RPC sessions use locally activated current permissions

**References:** R-AUTHORITY, R-ACTIVATION, R-DISCLOSURE, R-ORIGINAL-IDENTITY.
CFG-03/05/06/07; Q-SEC-06/08.
**Layers/profiles:** L1 supporting; L2/L3/L5 required; N2/N4/N7.
**Fixtures:** F-ORIGINAL, F-OPEN, F-REPORT, POL-ALLOW, POL-DENY.

1. Bind L0 under POL-ALLOW. Retain that old Client permission snapshot and the
   existing application session. Do not execute the opening in this seed.
2. Represent a company change as pending/unavailable to this Master, then as an
   invalid rejected local package. On separate resets, request the previously
   permitted opening/report using current original credentials.
3. On a new reset, atomically activate POL-DENY at M. Drop every change notice;
   repeat with notice delivered but ACK missing, and with an old ACK replayed.
4. After M, use the existing L0 session and unchanged CA0 to directly request
   cash opening, purchase-cost view/export and a newly authorized sensitive
   alert opening. Supply the stale ALLOW hints. Also request still-granted
   quantity data. Perform a fresh self-identity check if its original current
   nonretired identity/self-read eligibility remains valid.

**Exact expected results:** Pending/rejected intent in step 2 is truthfully
pending/rejected and does not activate POL-DENY. Local operations use the
previous active policy and yield F-OPEN success or the permitted report data on
their independent resets. After M, denied resources cannot succeed or disclose
their protected fields under any notice/ACK variant. F-OPEN remains its initial
business state. Quantity visibility supplies no cost/export grant. A fresh
successful self-identity check, when its fixture prerequisites hold, still
supplies no resource grant. No elapsed cloud lease or remote ACK is required.

**Policy boundary:** P-AUTO-CLOSE governs whether a permission-only change also
retires L0. Do not require a connection to stay open or close solely to satisfy
this case. Any observed retirement has MRSR-07's irreversible consequences;
current resource denial is required either way.

## MRSR-03 — Authoritative principal/device changes deny every later session gate

**References:** R-AUTHORITY, R-ORIGINAL-IDENTITY, R-PHYSICAL, R-DISCLOSURE,
R-RETIRE. OWN-01/OWN-02/CFG-06/CFG-07; Q-SEC-01/03/06/08.
**Layers/profiles:** L1 supporting; L2/L3/L5 required; N2/N3/N4.
**Fixtures:** F-ORIGINAL, F-OPEN, F-REPORT; one mutation per independent variant.

1. Bind L0 and obtain I while original state is current.
2. At M, durably revoke S0, disable A, or withdraw the original admitted D1,
   independently. Drop the notice or partition the Client from the Master
   during the change. Reconnect to the same current Master as needed.
3. Attempt, with the original cached session, every selected public gate whose
   current-state observation is after M: new invocation admission, original
   scoped handler access, control authorization, protected self-identity read,
   response/status/duplicate-result disclosure and sensitive error disclosure.
   Try a body hint naming a different employee/session/device and a
   same-key/same-generation successor; neither is connection evidence.
4. For an already-started request, pause before its next current-state gate;
   apply M and resume so the authoritative observation at that gate is after M.

**Exact expected results:** Every post-M original authorization/publication
refuses. No original private handler/resource authority is inherited from I,
the admitted transport alone, the Client snapshot, missed notice or replayed
ACK. No body identity or successor repairs S0/L0. Denied opening has no business
effects; durable original outcomes/evidence are retained. Once local retirement
is observable, its owned copy is released and MRSR-07 applies.

**Overlap cell:** If a gate took its valid current observation before M but
completed after M, record the exact observation order. The final SDK admission/
transport commitment of that overlap is P-TRANSPORT-CUT. This cell cannot be
reported as an established atomic SDK fence from a fresh-check test.

## MRSR-04 — Revocation and the business commit have one conserved ordered outcome

**References:** R-AUTHORITY, R-ACTIVATION, R-BUSINESS-CUT, R-FLOAT,
R-RECOVERY. CASH-01/CASH-06/REL-04; Q-RES-01/02, Q-SEC-06.
**Layers/profiles:** L2/L3/L5 required; L1 is supporting only; N2/N4/N5/N7.
**Fixtures:** F-ORIGINAL, F-OPEN; POL-ALLOW to POL-DENY or durable S0 revocation.

Run these three schedules independently, including duplicate submission under
the same stable business operation ID and unchanged canonical payload:

| Variant | Observable schedule | Exact expected business outcome |
| --- | --- | --- |
| CUT-M-FIRST | I precedes M; the next O is after M, before any B. | Refuse; zero recorded cash sessions/opening effects; recorded opening float zero; sales/revenue/collections zero. |
| CUT-M-BEFORE-COMMIT | I and an earlier resource check precede M; M is confirmed before the attempted B. | Earlier checks supply no right to commit under revoked current authority. No business success/effect/outbox; same initial F-OPEN state. |
| CUT-B-FIRST | B is confirmed while authority permits the opening; only then M is applied, with the business reply withheld/lost. | Exactly one original A-owned cash session/opening/result, recorded opening float 100,000 minor units, sales/revenue/collections zero. Revocation/physical closure does not reverse or transfer it. |

The real composition may serialize competitors so that a requested schedule
resolves B before M; record the achieved order honestly. That run covers
CUT-B-FIRST, not CUT-M-BEFORE-COMMIT. Do not remove an unexercised schedule.

For each achieved order, inject a lost reply and restart the Master after the
durable cut. An independent committed view recovers the same order/state.
Authorized recovery uses the same stable operation ID and original payload;
no second opening or actor rewrite occurs. Reusing that ID with changed counted
float is rejected as a different payload and creates no new movement.
Unauthorized retries/status calls after M disclose no private original result;
retaining it for later properly authorized recovery is mandatory.

**Failure variant:** Reject storage before B. No completed opening or business
success is reported. Existing external/physical evidence remains explicitly
unresolved; a synthetic counted float is not evidence of a newly paid sale.

## MRSR-05 — Earlier delivered output differs from later protected disclosure

**References:** R-AUTHORITY, R-DISCLOSURE, R-BUSINESS-CUT, R-RECOVERY,
R-HOST. CFG-05/06/07, OWN-02, REL-04; Q-SEC-04/06/08, Q-RES-02.
**Layers/profiles:** L1 supporting; L2/L3/L5 required; L4 account switch; N2/N4.
**Fixtures:** F-ORIGINAL, F-REPORT; F-OPEN with a previously committed outcome.

| Variant | Inputs/actions | Exact expected result |
| --- | --- | --- |
| OUTPUT-DELIVERED | Under granted current scope, complete report/export E before M; then reduce rights. | The earlier export is not falsely claimed recalled/unreadable. Later report generation/open/export and updated cached sensitive UI views enforce current rights. |
| OUTPUT-POST-M | Prepare a report or committed operation/status result; pause before its next D; confirm M first, then perform D. Repeat for self-identity output after S0 revocation, duplicate result, status result, sensitive error and alert open after recipient removal. | Post-M disclosure authorization refuses; newly authorized protected data/secrets do not reach that original recipient. Existing business results/evidence are unchanged. ACK supplies no grant; public refusal must not expose private diagnostic payloads. |
| OUTPUT-HOST-CLOSE | Pause an original identity publication; observe R for the original Host before its next publication authorization. Resume it while close is incomplete/failed. | New original identity publication stays unavailable. Failed cleanup cannot grant it; authoritative Master history/business outcomes remain retained. |
| OUTPUT-OVERLAP | Valid D begins/observes current authority before M, but completion or buffered delivery occurs after M. | Record original authorization, transport and actual recipient observations separately. Final output commitment is P-TRANSPORT-CUT; no recall, all-or-nothing byte delivery or receipt guarantee is invented. |

When B's permission is preserved but A's is revoked, switching the same Client
to B clears A's private views and ignores late A-generation responses. B never
receives A's output from a previous binding. This does not delete A's protected
recovery journal or retag an operation. A genuinely new B-authorized resource
read is evaluated separately.

## MRSR-06 — Reconnect/restart cannot recover authority from stale sessions

**References:** R-AUTHORITY, R-ACTIVATION, R-ORIGINAL-IDENTITY, R-PHYSICAL,
R-RECOVERY. OWN-02, REL-03/04/09, UX-06; Q-SEC-03/04/09,
Q-RES-04/09/10.
**Layers/profiles:** L2/L3/L5 required; L4/L6 per platform; N2/N3/N4/N5.
**Fixtures:** F-ORIGINAL, F-SUCCESSOR, F-OPEN with an earlier durable result.

1. Partition the Client while retaining its POL-ALLOW display/cache, CA0, L0
   session label and original unresolved operation journal. It may keep private
   drafts/evidence; attempt no independent financial finalization.
2. On the Master, activate POL-DENY and durably revoke S0, separately and
   together; restart before reconnect. Resume stale requests and duplicate/
   status/identity reads without receiving a permission notice.
3. Regrant selected permission through a new valid activation, leaving S0
   revoked. Try CA0 again.
4. Through genuine local fresh authentication/native association, establish
   A's new credential/session on L1. Repeat with employee B on the same admitted
   device. L1 may have the same transport descriptors and SDK generation as L0.
5. With A freshly authenticated and explicitly authorized for original-resource
   recovery, query the same stable original operation ID through a separate
   current-resource check. Compare a B read without such a grant.

**Exact expected results:** No disconnected alternative writer finalizes.
The Master enforces the durably current activated policy/session state after
restart, even if the Client retained its old snapshot or no ACK arrived.
Regranting a permission does not un-revoke CA0/S0 or revive a retired L0.
Only genuinely qualified fresh A/L1 identity succeeds; B cannot adopt A's
identity, original application session, private views or cached output.
Original pending operations remain attributed to A and are not automatically
resubmitted as new actions. Authorized A recovery returns one original committed
outcome/effects; B without a scoped grant receives no protected result.
Fresh durable lookup is not cross-lifetime SDK login/delivery adoption.
Retiring L0 never closes or changes L1 merely because descriptors match.

**Local logout variant:** A logs out while the Client is partitioned and no
Master mutation has yet been applied. Clear local A UI/authentication at once
and retain revocation/recovery intent. Report remote validity truthfully until
delivery or expiry; do not assert an unreachable Master learned the logout.
Once local authoritative revocation reaches M, the post-M denials above apply.

## MRSR-07 — Retirement stays unavailable and cleanup owns the original lifetime

**References:** R-RETIRE, R-PHYSICAL, R-ORIGINAL-IDENTITY, R-HOST,
R-BUSINESS-CUT, R-RECOVERY. CASH-06, OWN-02, REL-04, UX-07;
Q-SEC-03/04, Q-DI-02, Q-RES-09.
**Layers/profiles:** L1 supporting; L2/L3/L5 required; L4/L6 lifecycle; N2/N4/N5.
**Fixtures:** F-ORIGINAL, F-SUCCESSOR, F-OPEN committed, F-PHYSICAL-UNKNOWN.

1. Retire the original scoped login at R while L0 cleanup is suspended. Attempt
   fresh original identity, handler/control access and publication immediately.
2. Exercise confirmed close, failed close and still-incomplete close as separate
   resets. Retain the actual SDK application-session revoke and physical target.
3. Cancel an individual waiting caller after R, then allow owned cleanup to
   complete or fail. Repeat retirement after cancellation/failure and observe
   retained outcome/target.
4. Supply genuine successor L1 sharing L0's key/fingerprint and repeating its
   SDK generation. Retire L0 again; independently use L1's fresh authorized
   identity and inspect its physical state.

**Exact expected results:** At R, original local identity/publication is
irreversibly unavailable and the retained credential copy is released before
waiting for cleanup. SDK revocation targets the original application session.
Physical close/await targets exact L0, never L1. C is claimed only for actual
confirmed original teardown; closing/failed/incomplete remain distinguishable.
A cancelled waiter does not cancel owned cleanup or restore a login. Repeated
retirement keeps the same original target and retained outcome; it never starts
a replacement lifetime to claim success. L1 remains unaffected by L0 retirement
and cannot access L0-only handler/delivery context.

The previously committed opening remains one A-owned session/float effect with
no reversal, transfer or duplicate. Unresolved F-PHYSICAL-UNKNOWN evidence and
host-owned work remain retained; a closed connection proves neither absent
delivery nor cancellation of an already admitted business operation. SDK Host
ownership/close never substitutes for closing the authoritative Master/native
history resources through an authorized service lifecycle.

## MRSR-08 — Failed security changes do not revive an already retired login

**References:** R-AUTHORITY, R-ACTIVATION, R-RETIRE, R-ORIGINAL-IDENTITY,
R-BUSINESS-CUT, R-FLOAT. CASH-01/06, CFG-05, REL-10;
Q-SEC-03/06, Q-RES-01, Q-DI-02.
**Layers/profiles:** L1 supporting; L2/L3/L5 required when production boundary
is specified; N2/N5/N7.
**Fixtures:** F-ORIGINAL, F-SUCCESSOR, F-OPEN, POL-ALLOW, POL-DENY.

| Variant | Inputs/actions | Exact expected result |
| --- | --- | --- |
| FAILED-UNAPPLIED | Attempt a POL-DENY/security transaction, fail storage before M, and confirm that no R occurred and original principal/native/physical state remains qualified. | No false activation/revocation is reported. Current authority remains the last durable active state; old policy is not silently replaced by attempted intent. Fresh authorized behavior uses that state. This is not proof that a retired binding may reopen. |
| FAILED-AFTER-RETIRE | Independently observe R for L0 first. Cause the prospective security storage transaction to fail/roll back before M. Independently confirm actual last durable authority. Retry original binding/check/publication and repeat retirement. | L0 remains irreversibly unavailable with released owned credentials even if authoritative storage still contains the earlier valid principal/policy. No original binding is restored from rollback, a valid CA0 source result, a reconnect or cleanup failure. Cleanup keeps the exact original target and honest outcome. |
| FAILED-FRESH-LIFETIME | After FAILED-AFTER-RETIRE, create a genuinely fresh qualified login on L1 under the actual current permitted authority; compare its original-resource rights with L0. | Only the fresh independently authorized identity may succeed. It does not adopt L0, rewrite old actors, create a second cash opening or delete physical/operation evidence. |

F-OPEN and all committed business effects remain unchanged by a failed
security transaction or retirement itself. Any later fresh successful opening
uses its own independently reset empty-drawer fixture; an already committed
opening cannot be duplicated under a new lifetime.

**Pending production schedule:** P-FAILED-MUTATION applies if the interface does
not specify whether a failed attempted security change itself produces R.
Do not manufacture that event or infer it from an exception. The no-revival
oracle is unconditional once R is observed; the automatic transaction-to-R
relationship remains pending a separate observable contract.
