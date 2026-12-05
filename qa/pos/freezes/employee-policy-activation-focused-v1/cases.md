# Focused employee-policy transition cases — v1.1

All cases have status `NOT_RUN`. Names below are business actions or fixture labels;
only the receipt commands/queries explicitly named by their public contract are
asserted as public API names. Bindings are in `bindings.md`.

## EPF-01 — Complete consecutive activation is scoped to its target

**Sources:** ARCH §§7, 9, 14; BLUEPRINT §§4.1, 5.2; POL §1; ACCEPT CFG-05;
QUALITY §2 invariant8, Q-SEC-06. **Layers:** L1 transition candidate; L2 and local
L3 required. **Conditions:** N1/N2, N7 reorder/incomplete delivery and N4 duplicate.

**Fixture:** F-IDENTITY, F-POLICY and F-BASELINE. Subject is at complete policy11;
peer is at complete policy41. Every new operation ID is distinct.

**Actions and exact expectations:**

1. Deliver authenticated intent for subject policy13 while its declared
   predecessor12 is absent. It remains unapplied with a missing-dependency or
   ordered-release reason. Subject remains11; peer remains41. Merely receiving an
   intent does not report local activation13.
2. Deliver only part of subject policy12's declared complete manifest. Subject
   remains11 with all its original values. No mix of policy11 grants and policy12
   limits/cap may become authoritative.
3. Complete, validate and activate12. At one authoritative cut the entire subject
   snapshot becomes12: receipt recording false, documentary lookup true, cost
   access false, discount ceilings1,000minor/10%, session cap1. The prior state is
   authoritative before the cut; the complete new state is authoritative after it.
   There is exactly one logical activation of12 and its actual durable result.
   No submitted policy13 value appears early. Peer remains41 with every peer
   value intact.
4. Apply the now-complete predecessor-linked13. Subject becomes the entire13
   snapshot: receipt recording true, documentary lookup false, discount
   ceilings1,500minor/15%, cap1. Exact accepted progression is11→12→13, two new
   logical activations. Re-deliver each original accepted operation/body: its
   original result remains12 or13 respectively, with zero extra activations and
   no rollback from active13 to12. The peer's independent next linked release42
   can activate without changing subject13.

**Invariants:** Other branch/account state and F-BASELINE are unchanged. Actual
applied status identifies the correct target and revision; receipt of central
intent or an acknowledgement transport response is insufficient proof.

**UNBOUND:** B-ACTIVATION defines the production target/stream, completeness,
predecessor representation and atomic observation. No universal numeric sequence
is inferred.

## EPF-02 — Invalid, stale and conflicting policy requests have no effects

**Sources:** ARCH §14; BLUEPRINT §§2.1–2.2, 4.1, 5.1–5.4; POL §1;
ACCEPT OWN-01, CFG-03/08; QUALITY §5, Q-SEC-07/09, Q-RES-02.
**Layers:** L1 validation candidate; L2/local L3 direct requests. **Conditions:**
N1/N2, N4/N7. **Fixture:** Before each variant independently provision subject11
and peer41, genuinely activate subject12 in that variant's own isolated fixture,
and retain its own original committed12 result/actor/body. EPF-01 step3 is a setup
recipe reference only; no state, result or evidence is borrowed from EPF-01.

Independently reset before each variant:

| Variant and input | Exact required observation |
| --- | --- |
| A. Declared manifest part absent, content/hash invalid, unverified origin or incompatible schema | No activation; a truthful completeness/origin/compatibility reason; subject12 and peer41 unchanged |
| B. Authenticated branch-A actor targets the branch-B account by direct ID or supplies branch-B as a routing hint | Scope refusal; no branch-B private policy release; neither target changes; caller scope does not become branchB |
| C. A new revision-checked request still captures subject revision11 after subject12 is active | Stale/revision refusal; no policy13 activation, grant change or session transition |
| D. Reuse the committed12 operation ID with changed limits, target or actor | Content conflict or access refusal; original committed12 result/actor/body retained; no second activation or effect |
| E. Supply revision `-1` or `9223372036854775808` | Nonnegative signed-64-bit revision validation refusal before mutation; no wrapping or valid revision fabricated |

Every variant leaves active complete policy, authorized sessions, existing
issuances, prior results and F-BASELINE unchanged. Rejection/audit metadata may be
retained. It cannot impersonate a successful activation. An omitted monetary
ceiling is never interpreted as unlimited; its exact configuration resolution is
B-MISSING-LIMIT, and unrelated ordinary checkout remains permitted by its grants.

## EPF-03 — A reduced interactive cap and stale authentication cannot add authority

**Sources:** OPS §2; ARCH §§7–8, 10; POL §1; BLUEPRINT §4.2;
authentication contract “Credential-attempt boundary”; renewal contract “Existing
API contract”; ACCEPT CASH-06; QUALITY Q-SEC-03/04/06, Q-RES-09/10.
**Layers:** L1 cap/transition candidate; L2 mandatory session/attempt observations,
local L3 enforcement. **Conditions:** N1/N2, N7 activation; one serialized refresh.

**Fixture:** Subject11 explicitly allows three interactive work sessions. Three
distinct lineages on admitted devicesD1/D2/D3 are active, all before their original
work deadlines. Peer41 has one lineage; a separately authorized KDS service
account has one narrow service lineage. Reserve a subject credential attempt under
11, without completing it. F-BASELINE includes the subject's unchanged cash custody.

**Actions:** Activate complete12 with cap1. Attempt ordinary protected work and
refresh from the previous sessions; complete the old credential attempt with a
genuine installed-verifier match; attempt any additional login through the
supported concurrency policy.

**Exact expectations:** At most one distinct subject interactive work-session
lineage is authorized under cap1: `0 ≤ count ≤ 1`, down from3; at least two of
the former three can no longer simultaneously authorize independent interactive
work. A move/login/refresh must never make the count exceed1. Which lineage
survives, or whether explicit re-login is required, is B-CAP-SURVIVOR `UNBOUND`.
This permissible survivor choice cannot be treated as permission to retain three
active independent lineages.

The old attempt cannot issue a session or approval after the policy change and
cannot reset retained throttle/audit protection as a fresh successful login. Its
completion remains one-use. Exact stale-attempt penalty/counter values are
B-AUTH-ATTEMPT; no zero-state reset is allowed. Peer retains its own one lineage;
the separate KDS account retains only its narrow service authority. Retain the
original three issuance identities/history and all pending-operation actors.
Policy activation does not close, move or duplicate the subject's cash custody.

If an authorized survivor refreshes, both tokens and issuance/session identity
rotate transactionally. The successor retains the same employee/device/branch and
original work deadline, counts as the same work lineage, and does not rewrite a
pending request's historical session/evidence. An unavailable refresh is not
renewal and cannot automatically issue another unrelated session.

## EPF-04 — Stale grants cannot bypass current Master permissions or either ceiling

**Sources:** POL §1; ARCH §§7, 9, 11; BLUEPRINT §§5.2, 6; receipt contract
“Public write contract”; ACCEPT CFG-01/02/05/06; QUALITY Q-SEC-05/06, Q-RES-01.
**Layers:** L1 independent permission/arithmetic candidate; L2/local L3 current
Master checks. **Conditions:** N1/N2, N4 stale client/grant and controlled
activation-before-authoritative-write ordering.

**Fixture:** F-CURRENT-AUTH, F-DISCOUNT and complete policies11/12. Use fresh
operation IDs and independently reset uncommitted orders. Amounts are EGP minor
units; rates and posted arithmetic are exact, with no intermediate floating point.

**A. Stale-authentication/pre-cut-grant safety probes:** Capture an old11 token,
client view and grant, then activate12 before the authoritative receipt write or
discount1,500/subtotal20,000 attempt. The fixed oracle is no unauthorized receipt,
discount or protected content. Receipt head/event count/cumulative stay0; the
discount order payable stays20,000 and F-BASELINE is unchanged. A revoked/stale
session or obsolete grant may refuse before current permission/ceiling evaluation;
that result does not satisfy a specific amount, percentage or permission oracle.
Do not select a cap survivor or require the old session to remain usable. An
unknown/unavailable outcome needs authoritative recovery and cannot be recorded
as a verified refusal or absence merely from the client response.

**B. Otherwise-current decision probes:** Independently establish a proved usable
current branch-A subject session under activated12 through the supported local
authentication/concurrency flow. B-CURRENT-SESSION must prove current account,
admission, session and Master authority at the tested transaction; an old token
reference or a client claim is insufficient. Keep owner, source/document/head
revision, amount representation, units/time and other business prerequisites
current and valid. The fixture explicitly configures a manual-discount perform
route with no separate approval required; this is a synthetic company setting,
not an application default or self-approval. A current perform grant is present.
Only the single tested numeric limit or protected permission condition differs.
If usable current authentication or these prerequisites cannot be established,
the row is unverified, not a ceiling/permission refusal.

| Attempt with proved current authentication under12 | Independent calculation | Exact result |
| --- | --- | --- |
| Discount1,500 from subtotal20,000 | `1500/20000 = 7.5%`; amount exceeds1,000 by500 | Refuse amount violation despite percentage passing; payable remains20,000 |
| Discount600 from subtotal5,000 | `600/5000 = 12%`; percentage exceeds10% by2points; amount is below1,000 | Refuse percentage violation despite amount passing; payable remains5,000 |
| Discount1,000 from subtotal10,000 | `1000/10000 = 10%`; both ceilings exactly met | Permit with the otherwise-current perform prerequisites; payable9,000 exactly, one adjustment; no tender/cash/stock effect |
| Receipt write for one sold piece, with all non-permission prerequisites valid | Complete12 has RECORD false | Verified permission refusal, receipt head0/event count0/cumulative0; F-BASELINE unchanged |
| Supported direct cost/margin read or export, with valid current authentication/scope | Current cost/margin/export false; own quantity/revenue read remains true | B-PROTECTED-CONTENT binds the actual projection/export: deny or remove unauthorized cost/margin fields before release; no unauthorized protected payload or export artifact |
| Unknown-permission input at a supported current authorization boundary | Unknown permission is the single tested condition | Deny authorization; no unauthorized effect/content. Exact safe invocation is B-PROTECTED-CONTENT UNBOUND; an unsupported command rejection alone does not prove this permission decision |

The old client list, token policy reference or pre-transaction grant is never
authority. Where approval is configured, an earlier document amount/lines/version
cannot authorize changed input; a stale-approval refusal belongs to a separate
safety probe and cannot credit these isolated ceiling rows. B-DISCOUNT binds the
explicit no-separate-approval perform fixture and exact refusal codes.
Authentication/storage/transport unavailability remains distinct from a verified
permission or ceiling refusal.

## EPF-05 — Prior authorization is retained; historical access uses current policy

**Sources:** POL §§1–2; ARCH §7; BLUEPRINT §§2.2, 5.2–5.3, 10; receipt contract
“Success, failure and recovery” and “Protected read contract”; ACCEPT OWN-10,
CFG-05/06; QUALITY §2 invariant5, Q-SEC-06.
**Layers:** L1 history/authorization candidate; L2/local L3 immutable records and
protected reads. **Conditions:** N1/N2, N7, exact original replay. **Fixture:**
F-HISTORY's genuine paid sale, subject original collector, complete11.
B-RECEIPT binds the genuine source, exact quantity encoding and independent
immutable head/event/result observations; it remains `UNBOUND`.
F-CURRENT-AUTH/B-CURRENT-SESSION establishes the original subject's usable current
local session separately under11,12 and13 for the corresponding probes; no cap
survivor is selected and stale authentication cannot credit a permission result.

**Actions and exact expectations:**

1. With the original subject's proved current11 session, commit receipt operationR1
   for one of four original sold pieces, with
   observed time10:02Z and explicit Africa/Cairo. Master commits10:05Z. Result is
   R1/eventR1, head revision1, event count1, cumulative1piece. Record the captured
   original actor and policy11 authorization evidence.
2. Activate12 and establish the original subject's proved usable current12 session.
   A fresh identical-quantity write has no RECORD authority and is
   refused without an event or quantity increment. EventR1/Head reads with
   explicit RECORD purpose are denied. That current subject, whose own12 policy
   retains RETURN_LOOKUP, performs the explicit documentary read and receives the
   necessary immutable receipt evidence. Peer41 has no RETURN_LOOKUP grant and
   cannot perform this positive probe. The read does not expose another owner's
   live order or permit recording.
3. Activate13 and establish the original subject's proved usable current13 session.
   RECORD is restored and RETURN_LOOKUP is explicitly false. Replay exact R1/body
   as that same current original employee with permitted access. Return the
   original committed result: revision1, original
   observed10:02Z/zone, original recorded10:05Z and original actor/policy11
   evidence. There is still exactly one event and one received piece; active
   policy13 remains13. RETURN_LOOKUP now denies. Changed R1 quantity/time/actor
   conflicts or denies; the prior result cannot be edited to current13.

Exact documentary arithmetic is sold4 − recorded1 = unrecorded3pieces. Remaining
return entitlement is still4pieces; receipt observations do not consume it. Paid
amount10,000minor, stock96pieces and drawer110,000minor remain unchanged at every
step. Original sold quantities, paid Finalize provenance and historical policy
evidence are retained even when current access is denied. A prior successful
authorization proves the historical operation's acceptance, not current read or
write rights. An exact replay cannot silently return the latest head instead of
its stored historical result.

## EPF-06 — Company-head authority and delegated local management are distinct

**Sources:** POL §1; ARCH §§6, 9, 14; BLUEPRINT §§1, 4.1; ACCEPT OWN-01,
CFG-03/08; QUALITY Q-SEC-05/06. **Layers:** L1 bounded resolution candidate;
L2/local L3 actual delegated administration. **Conditions:** N1/N2 and direct
escalation requests. **Fixture:** F-DELEGATION, independently reset per row.

| Actor/action | Exact expected behavior |
| --- | --- |
| Company head authors a valid scoped stricter policy intent | Authored/published intent alone leaves the local target unchanged; only validated Master activation applies it. A central administration identity does not inherit a branch employee session |
| Named branch-A local administrator, already provisioned, changes only permitted target employee's limits from2,000minor/20% to1,000minor/10% | Local Master may commit this stricter delegated change offline with actor/reason/audit; effective target limits become1,000/10. Company ceiling3,000/30%, other targets and company settings remain unchanged |
| The same local administrator requests3,500minor/35%, expands to branchB/company reports, or grants their own account new administration authority | Refuse escalation; effective limits/targets/reports and author authority remain unchanged; audit the attempt |
| A generic branch manager with no named applicable delegation submits that local management change | Refuse; job title and device admission do not create the delegation |
| Named administrator performs the expressly delegated emergency disable of the target, then stale central enabled state is delivered | Disable takes local effect; target protected work is denied. Stale central data cannot silently enable it. A newer explicit resolution requires its own current permission/revision checks |

The positive local row is required: a company-head-only path does not cover
delegated management. The fixture author cannot grant authority above their
delegation or implicit self-approval. Master recovery still requires its separate
named recovery delegation; this policy-management grant does not appoint a master.
Production local-management and head-intent bindings are B-DELEGATION. Live central
publishing remains deferred; no invented service or remote claim is authorized.

## EPF-07 — Unknown outcomes retain original identity across policy/session changes

**Sources:** BLUEPRINT §§4.2, 5.1–5.3, 6, 10; ARCH §§7–8, 11; receipt contract
“Success, failure and recovery”; renewal contract “Existing API contract”;
ACCEPT UX-06, CASH-06; QUALITY Q-DB-03, Q-SEC-04/09, Q-RES-01/02/09.
**Layers:** L1 permitted-cut/identity candidate; L2/local L3 mandatory durable
result and current Master checks. **Conditions:** N1/N2, N4 lost response;
one supported N5 restart, with no wider restart-matrix claim.

**Fixture/actions:** Stage exact R1/body/employee/observed10:02Z/Cairo under11,
expected head0. Use a controlled schedule that commits its complete durable
receipt transaction10:05Z but loses the response. The client retains
OUTCOME_UNKNOWN and the exact original request. Activate12; switch the device to
peer and reopen once through the supported recovery path.

**Exact expectations:** Unknown is not success or confirmed absence. Peer cannot
adopt R1, return it as peer's action or submit a replacement handover. Denied
recovery/RECORD does not delete or change the stored R1 event,
actor, quantity, times, head1 or result. Peer remains on its own41 policy with
RETURN_LOOKUP false; it cannot use subject12's grant. For the positive documentary
probe, leave peer's session and authenticate the original subject locally under12,
following the supported cap/move flow without choosing a survivor.
F-CURRENT-AUTH/B-CURRENT-SESSION must prove that subject session usable; that actor
then reads the original evidence with explicit RETURN_LOOKUP under12. No new
supervisor permission or automatic permission fallback is introduced. After13
restores RECORD, establish the original subject's proved current13 session;
exact R1 replay
returns the original10:05Z result, with one event/one piece and zero extra receipt,
money, stock, cash or entitlement effects. Neither refresh nor a new token changes
the captured R1 request/session evidence.

Also freeze the opposite authoritative order: activation12 commits before R1's
authoritative write check. R1 is denied with no receipt event, head0 and cumulative0.
If its response is lost, a later lookup is unresolved until the real Master can
prove the state; it must not infer absence from timeout, cancellation or storage
uncertainty. If absence is authoritatively established, only the same original
R1/body/actor may be safely resubmitted under current access. Here absence must
mean no committed or known operation result, not merely head absence, with lookup
safe against an earlier handler still committing. It still denies under12. If
Master finds a retained stable REJECTED result for R1, exact replay retains that
rejection even under13; it cannot turn the old result into a later commit. Only
an authoritatively NOT_RECORDED original operation may commit once under13,
preserving observed10:02Z/Cairo and expected head0; its new recordedAt is that
actual later commit time, never fabricated10:05Z.

These are the two valid transaction cuts: receipt committed under11 before
revocation, or no receipt effect when12 is authoritative first. A partially
committed event/head/result/audit/outbox, or a late write authorized solely by a
pre-cut11 grant, satisfies neither. B-RECOVERY supplies current scoped recovery
access and B-FAULT supplies deterministic cuts; neither binding may bypass current
Master authorization or manufacture a replacement operation.
