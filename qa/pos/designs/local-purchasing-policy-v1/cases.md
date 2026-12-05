# Local purchasing-policy cases

Version **0.1.0-candidate**. All cases: **UNFROZEN / NOT_RUN**.
Citations, common no-effect assertions, fixture semantics and binding prerequisites
C01–C07 are defined in README.md. Each variant resets independently. READ-CURRENT
is mandatory for every local assertion. All publication cases retain their actual
central portion as CENTRAL_HELD; no synthetic delivery is central evidence.

## LPP-PUB-001 — Authorized publication does not activate disconnected branches

- Sources: C §1 L7–23; P §2 L25–29; B §1 L13–23 and §4.1 L99–101.
- Original scenarios: CFG-05; PUR-10 (authority contribution); REL-01.
- Gates: Q-BE-09; Q-SEC-06.
- Layer/platform/profile: L3 CENTRAL and L4 CMP-ADMIN, CENTRAL_HELD; local consequences L2/L3 ALL-MASTER and ALL-CLIENT, N1/N2/N7.
- Fixture/prerequisites: B0 at BR-A1/BR-A2, qualified HEAD-A company grant, POL-12-LIMIT, C01–C05. Real authoring requires separately authorized central services.

Actions: HEAD-A publishes COMPANY-A revision 12 for BR-A1 and BR-A2 while both
masters are disconnected. Observe the publication and each target's application
state separately. Do not supply the package to either master yet.

Expected: the authorized central release has COMPANY-A identity, target branches
and revision 12; both application states remain pending, with known freshness.
Neither branch may be represented as applied. Locally, both masters still enforce
revision 11 and EGP 1,000.00; NE-PURCHASE holds. A cached management draft or
publication response is insufficient to set an active local revision. COMPANY-B
and BR-B1 are untouched. These central observations stay CENTRAL_HELD until real
execution; local delayed-delivery consequences are independently covered by
LPP-ACT-006.

## LPP-PUB-002 — Publication authority and company scope cannot be elevated

- Sources: C §1 L7–25; O §12 L330–334; B §1 L13–21, §2.2 L50–54 and §4.1 L95–101.
- Original scenarios: CFG-03/04; TAX-07.
- Gates: Q-BE-08/09; Q-SEC-05/09.
- Layer/platform/profile: L3 CENTRAL and L4 CMP-ADMIN, CENTRAL_HELD; local forged-delivery boundary L3/L5 ALL-MASTER/ALL-CLIENT, N1/N2/N7.
- Fixture/prerequisites: independent B0 resets; HEAD-A, HEAD-B, BRANCH-ADMIN-A1, admitted branch employee and master-service identities; POL-12-LIMIT; C01–C05.

Actions: attempt COMPANY-A publication using (a) no publication grant, (b) HEAD-B,
(c) a branch employee token, (d) a master-service credential, (e) a target BR-B1
belonging to COMPANY-B, or (f) BRANCH-ADMIN-A1 trying to grant company-wide policy
or cost/export authority. Repeat applicable direct management/bulk paths rather
than relying on disabled controls. Try presenting the same unauthorized request
as local policy input.

Expected: fail closed without a COMPANY-A publication or any company/branch grant
change; scope/escalation attempts have safe denial and audit without private
records. NE-POLICY and NE-PURCHASE hold locally. Central credentials alone do not
become local operating/master credentials. Local validation must not invent an
issuer that accepts these inputs. Actual central denials remain CENTRAL_HELD;
LPP-ACT-002 and LPP-ENF-008 supply the local boundary assertions.

## LPP-PUB-003 — Offline company drafts require current permission and revision

- Sources: C §1 L21–23; P §2 L25–29; B §1 L19–23 and §4.1 L101.
- Original scenarios: CFG-03/05; REL-01/02.
- Gates: Q-BE-09; Q-SEC-06; Q-RES-02.
- Layer/platform/profile: L4 CMP-ADMIN offline draft; reconnect L3 CENTRAL, CENTRAL_HELD; N1/N2/N4/N7.
- Fixture/prerequisites: HEAD-A originally authorized, cached COMPANY-A revision 11, draft proposing revision 12; C03/C05 and real central reconnect prerequisites.

Actions: save the company-policy draft while central is unavailable. Independently
(a) revoke the author's publication grant before reconnect, or (b) advance the
current company policy to revision 12 before the revision-11 draft reconnects.
Reconnect and submit the unchanged original draft; then attempt blind overwrite
or silent last-write-wins resolution.

Expected: offline data remains an unpublished draft; no master activates it.
Reconnection rechecks the original revision and current author grant. Variant (a)
is denied; variant (b) produces an explicit revision/conflict resolution state.
Neither silently publishes or overwrites the current release. The original draft
and conflict are retained as appropriate; new resolved input must use the approved
new command identity rather than silently changing a retry. No stock/cash/approval
or other-company effects occur. Reconnect evidence remains CENTRAL_HELD.

## LPP-ACT-001 — Valid components become one activated policy

- Sources: C §1 L23 and §2 L35; P §2 L25; B §4.1 L99–100, §5.2 L278–283 and §6 L329.
- Original scenarios: CFG-05/06; REL-04; PUR-16 (policy recovery contribution).
- Gates: Q-SEC-06; Q-DB-03; Q-RES-01.
- Layer/platform/profile: L2/L3/L4/L5, ALL-MASTER/ALL-CLIENT, protected one-device adapter plus local RPC, N1/N2/N4/N7.
- Fixture/prerequisites: B0, POL-12-ATOMIC, both declared required components, OP-ACT-001; C01–C05.

Actions: stage the valid delivered purchasing and report-grant components, but
pause before activation. Read one consistent current-policy/access cut. Complete
validated activation; observe another consistent cut and attempt REQ-800 approval
and a cost read/subscription from the previously authorized users.

Expected: before activation, revision 11 remains active with EGP 1,000.00 ceiling
and REVIEWER-A1 cost access. After durable activation, revision 12 is active with
EGP 600.00 ceiling and revoked cost/read subscription; quantity access remains.
Every consistent cut is wholly old or wholly new, never a mixed partial policy.
REQ-800 cannot be freshly approved after the commit; cost requests/subscriptions
cannot serialize revoked fields. Exactly one original local application result
and successful activation journal/outbox identity exist. No purchase, stock,
invoice, payable or cash effect is produced by activation.

## LPP-ACT-002 — Origin, relationship and target validation fail closed

- Sources: C §1 L7/23/25; P §2 L25; B §1 L13–19, §2.2 L50–54 and §4.1 L99–100.
- Original scenarios: TAX-07; CFG-03/05.
- Gates: Q-SEC-05/09; Q-BE-08 (central counterpart held).
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, same-device adapter and direct local RPC, N1/N2/N7.
- Fixture/prerequisites: B0 and independently qualified negative delivery fixtures; C01/C02.

Actions: deliver (a) missing/invalid authenticated origin, (b) COMPANY-B origin
claiming COMPANY-A, (c) a COMPANY-B release targeting BR-A1, (d) a valid COMPANY-A
release targeting only BR-A2 to BR-A1, and (e) inconsistent organization/company/
branch relationships. Attempt the application entry point with an ordinary branch
credential, central human credential alone, and admitted-device-only context if
these are unauthorized under the approved application contract.

Expected: no variant activates at BR-A1 or another branch. NE-POLICY and
NE-PURCHASE hold; the old policy stays usable. Return a safe origin/scope/access
failure without other-company policy content, credentials or records. Record the
appropriate denied/conflict audit. UUID validity and organization membership do
not establish authorization. The test must exercise real validation; fabricated
proof strings are not substitutes for C01.

## LPP-ACT-003 — Partial, invalid or incompatible delivery preserves the old policy

- Sources: B §4.1 L99–100; §5.4 L307–311; §10 L389–395; C §1 L23.
- Original scenarios: CFG-05; REL-08/10 (compatibility/integrity contributions).
- Gates: Q-SEC-07; Q-DB-03/06; Q-RES-13.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N5/N7.
- Fixture/prerequisites: B0, POL-12-ATOMIC and declared component/dependency manifest; C01/C02/C04.

Actions: independently omit a required component; truncate a delivered component;
change bytes so the qualified manifest check fails; omit a required dependency;
or declare an unsupported schema/protocol requirement. Attempt stage/apply and
then read the active policy and perform a currently permitted bounded action.

Expected: reject or retain an explicit non-active staged/conflict state according
to the bound contract; never claim activation or application success. NE-POLICY
holds and revision 11 remains healthy. The EGP 1,000.00 ceiling and preexisting
grants are not partly overwritten. No purchasing/stock/money effect occurs and
no applied-success outcome is emitted. Failure details identify the safe missing/
invalid/incompatible prerequisite. A later complete compatible input may be
processed through its legitimate original/new identity rules; a rejected package
must not be silently repaired into success.

## LPP-ACT-004 — Duplicate activation returns one original outcome

- Sources: P §9 L114; B §2.1 L32, §4.1 L101 and §5.2–5.3 L279–297.
- Original scenarios: REL-02/04; PUR-16 (policy/application result contribution).
- Gates: Q-RES-01/02; Q-DB-03.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N5/N7.
- Fixture/prerequisites: B0, valid POL-12-LIMIT, OP-ACT-001, same semantic actor/origin/input; C01–C03.

Actions: deliver two concurrent copies on a valid authenticated connection, lose
the first reply, retry the original activation operation after reconnect, and
repeat after same-master restart. Vary transient transport request/connection IDs;
keep the durable operation and semantic content unchanged.

Expected: revision 12 activates once. Every authorized conclusive retry/recovery
returns the stored original application outcome, release identity, activated
revision and original source/actor context. ONCE holds; no second activation,
configuration rewrite or application-success journal/outbox is created. Local
history, purchasing state, stock, payable and cash stay unchanged. In-progress or
unknown transport states cannot authorize a fresh activation under a new ID.

## LPP-ACT-005 — Changed activation body cannot reuse a committed operation

- Sources: P §9 L114; B §2.1 L32, §5.1–5.4 L274–308 and §10 L391.
- Original scenarios: REL-04; CFG-05.
- Gates: Q-RES-02; Q-SEC-09.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N5/N7.
- Fixture/prerequisites: POL-12-LIMIT already committed under OP-ACT-001; separately valid POL-13-LIMIT whose predecessor is now present; C01–C04.

Actions: submit POL-13-LIMIT through the same OP-ACT-001, retaining a currently
valid authenticated actor but changing the semantic target release/body. Repeat
after restart. Independently try changed effective company/branch or originating
actor under that operation identity.

Expected: the changed-body request is a payload/identity conflict or scoped access
denial, never a new activation. Revision 12 remains active, ceiling EGP 600.00;
the original revision-12 result stays intact. NE-POLICY is measured against that
revision-12 snapshot and NE-PURCHASE holds. A denied/conflict audit cannot replace
the original successful result. A legitimate revision-13 application requires its
own approved operation identity, valid dependency and current authority.

## LPP-ACT-006 — Undelivered revocation does not change the offline master

- Sources: C §1 L23; P §2 L25–29; O §11 L281; B §1 L21–23 and §4.1 L99–100.
- Original scenarios: CFG-05; REL-01.
- Gates: Q-SEC-06; Q-BE-09 (central status held); Q-RES-03 (bounded offline contribution).
- Layer/platform/profile: L2/L3/L4, ALL-MASTER/ALL-CLIENT, N1/N2/N7; CMP-ADMIN pending view CENTRAL_HELD.
- Fixture/prerequisites: B0 and separately known central publication intent for POL-12-REVOKE, deliberately undelivered; C01/C05.

Actions: disconnect WAN/central and optional standby. Retain the valid local
APPROVER-A1 session and REVIEWER-A1 access. Do not deliver revision 12. Approve
REQ-800 locally and inspect the permitted cost view. Then supply the qualified
revision-12 package and activate it while ordinary local connectivity stays healthy.

Expected: undelivered intent cannot revoke local revision-11 authority: the one
EGP 800.00 commitment and permitted cost view succeed under revision 11, with no
stock/invoice/payable/cash effect. Local UI identifies its actual activated policy
and known freshness; it must not invent knowledge of an undelivered revision.
The authoritative central target status is pending, a CENTRAL_HELD observation.
After validated revision-12 activation, fresh approvals of the separately pending
REQ-800-FRESH by the revoked account and cost views are denied; the earlier
commitment/result/actors remain unchanged.

## LPP-ACT-007 — Revision dependencies prevent rollback and clock ordering

- Sources: B §2.1 L34/40, §4.1 L99–100 and §5.4 L307; C §1 L23.
- Original scenarios: CFG-05; REL-02/08 (ordering contributions).
- Gates: Q-RES-12/13; Q-SEC-06.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7.
- Fixture/prerequisites: independent (a) active POL-12-LIMIT, fresh never-applied POL-10-STALE and fresh operation; (b) B0 plus POL-13-LIMIT without revision 12; C01–C04.

Actions: (a) deliver the stale revision-10 package after revision 12; (b) deliver
revision 13 while its declared revision-12 predecessor is absent. Repeat with
permitted observed/transport time metadata or device clock moving backward/forward,
without altering the original immutable release/evidence.

Expected: (a) reject the new out-of-order application; active revision 12 and
EGP 600.00 remain. (b) stage/reject as dependency-missing but remain at revision
11 and EGP 1,000.00; never apply revision 13 around its missing predecessor.
NE-POLICY/NE-PURCHASE hold against each starting snapshot. Clock values do not
promote an older package, synthesize a dependency or confer authority. A known
already-applied package retry instead follows LPP-ACT-004; it cannot roll back.

## LPP-ACT-008 — Branch application and lost ACK remain independent

- Sources: C §1 L23; P §2 L25–29; B §4.1 L93/99–101 and §7 L343–347.
- Original scenarios: CFG-05; PUR-10 (branch scope contribution); REL-02/04.
- Gates: Q-BE-09 (central counterpart held); Q-RES-02/09.
- Layer/platform/profile: L2/L3/L5, two ALL-MASTER branches and admitted ALL-CLIENT accounts, N1/N2/N4/N5/N7.
- Fixture/prerequisites: independent B0-equivalent BR-A1/BR-A2 with separate local requesters/approvers, shared company catalog; POL-12-LIMIT delivered only to BR-A1; C01–C05.

Actions: activate revision 12 at BR-A1, lose its application-result delivery/ACK,
and restart that master. BR-A2 stays disconnected from management and retains
revision 11. Attempt REQ-800 approval at BR-A1 and REQ-A2-800 at BR-A2 through their own
authoritative masters, then resend BR-A1's same durable application result.

Expected: BR-A1 recovers revision 12 and rejects its EGP 800.00 fresh commitment;
BR-A2 remains revision 11 and approves its own EGP 800.00 request using its own
account and operation. Neither branch changes the other's state or allowances;
BR-B1 is untouched. BR-A1 retains one logical activated-release result/outbox
identity through lost ACK/restart, without a second activation. Real central
acknowledgement/freshness proof remains CENTRAL_HELD; missing ACK must not revert
BR-A1 or falsely mark BR-A2 applied. Approval effects remain commitments only.

## LPP-ACT-009 — Offline catch-up across an intermediate release's ended validity

- Sources: C §1 L23; P §2 L25–29; B §1 L21–23, §3 L70, §4.1 L99–100 and §7 L347.
- Original scenarios: CFG-05; REL-01/02; PUR-16 (policy-state recovery contribution).
- Gates: Q-SEC-06; Q-RES-02/12/13; Q-BE-09 (central catch-up/status held).
- Layer/platform/profile: L2/L3/L4/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7; actual central publication/delivery CENTRAL_HELD.
- Fixture/prerequisites: CATCHUP-11-12-13; old POL-11 remains valid and usable; an intermediate revision 12 was never delivered and its validity has ended before reconnect; a complete authenticated revision-13 input is available; C01–C05 and unresolved C07.

Actions: retain POL-11 offline while central publishes revisions 12 and 13.
Reconnect after the intermediate validity condition has ended. Deliver the
intermediate and newer input in both orders, duplicate/retry the newer input, and
observe policy/application state, fresh approval/cost access and recovery after a
lost application reply. Do not invent a validUntil field or use transport time as
ordering authority. The exact meaning and validation of ended validity must be
provided by the agreed contract.

Required observable invariants: while no admissible complete newer activation has
committed, retain the old still-valid revision 11 intact and report known pending/
conflict/freshness state; no purchasing/stock/money effect or fake applied result.
A partial, invalid or unmet-dependency input cannot corrupt that configuration.
If a complete newer input is eligible under the agreed contract, its activation
is atomic and idempotent: the final revision-13 EGP 400.00 ceiling and revoked
cost access take effect together; a fresh EGP 800.00 approval is denied, the valid
EGP 400.00 control is approved once, and recovery returns the original application
result. Historical commitments remain unchanged.

**Unresolved final oracle C07:** the originals do not say whether a complete newer
snapshot may skip intermediate activation, whether a chain is mandatory, or
whether expired intermediate content may supply verified history/dependencies
without becoming active. If the agreed contract makes the complete revision-13
input independently eligible and the ended-validity intermediate ineligible for
activation, require direct atomic revision-13 activation with no intermediate
activation. If the agreed input still has an unmet mandatory chain dependency,
retain revision 11 and expose the precise gap;
obtain an admissible complete replacement/recovery input rather than silently
claiming revision 13 applied. Do not choose either behavior from implementation.
This case is UNFROZEN / NOT_RUN with its final acceptance decision unresolved;
neither retained-old nor newer-active state alone can count as a pass until C07
is specified. No blanket expiry of the old valid configuration is authorized.

## LPP-ENF-001 — Company amount ceiling uses exact below/equal/above boundaries

- Sources: C §1 L9–19; P §2 L29 and §1 L11–16; B §2.1 L35–46 and §5.2 L280–282.
- Original scenarios: CFG-03/08 (configured purchasing limits); PUR-10 (bounded authority contribution).
- Gates: Q-SEC-05; Q-RES-01; Q-DB-03.
- Layer/platform/profile: L2/L3/L4, ALL-MASTER/ALL-CLIENT, N1/N2/N4; touch/keyboard/shortcut outcomes identical.
- Fixture/prerequisites: independent B0 resets, REQ-99999/REQ-100000/REQ-100001, separate REQUESTER-A1/APPROVER-A1, zero purchase tax/charges; C04.

Actions: approve each pending request through the master under POL-11, including
a direct request that changes the UI's displayed limit or adds a bypass claim.

Expected: EGP 999.99 and EGP 1,000.00 are within the explicit EGP 1,000.00 ceiling;
each independent case creates exactly one Approved commitment for 99,999 or
100,000 minor units with original requester/approver and revision-11 context.
EGP 1,000.01 exceeds it by one minor unit and is rejected with NE-PURCHASE.
The master calculates from exact quantity/unit cost, not a client total or UI
limit. Approval never receives goods or pays money: custody/sellable stay 10,
cash stays EGP 1,000.00, payable stays zero and receipt/invoice/settlement counts
stay zero. A broader request or manager UI cannot exceed the company ceiling.

## LPP-ENF-002 — Missing ceiling is distinct from explicit no monetary ceiling

- Sources: C §1 L9–19; B §4.1 L95; O §11 L281.
- Original scenarios: CFG-08/03.
- Gates: Q-SEC-05; Q-BE-09 (company setting authoring held).
- Layer/platform/profile: L2/L3/L4, ALL-MASTER/ALL-CLIENT, N1/N2/N7.
- Fixture/prerequisites: separately qualified missing purchasing-limit state POL-12-MISSING and authorized explicit-no-ceiling state POL-12-NONE, REQ-NONE-999900; C01/C02/C04.

Actions: attempt EGP 9,999.00 approval with the purchasing amount setting missing.
Independently repeat after an authorized company head explicitly selected no
monetary ceiling for the same permitted action. Try a disallowed supplier under
the explicit-no-ceiling state.

Expected: omission cannot grant unlimited authority; the missing-setting attempt
cannot create the EGP 9,999.00 commitment and shows setup/action resolution with
NE-PURCHASE. Do not count rejection of an invalid package as execution of the
missing-setting action-state; record that prerequisite as unresolved if necessary.
With a valid explicit no-ceiling selection and all other grants/scope satisfied,
EGP 9,999.00 may be approved once for 999,900 minor units; stock/debt/cash remain
unchanged. Disallowed supplier still fails with NE-PURCHASE. This case does not
invent a universal amount default or waive unrelated access/approval rules.

## LPP-ENF-003 — Tightened activated limits govern a stale client and draft

- Sources: C §1 L19/21–23; P §9 L114; B §5.2 L280–285 and §5.4 L304/306.
- Original scenarios: CFG-02/05; PUR-04 (stale command contribution).
- Gates: Q-SEC-06; Q-RES-01/02.
- Layer/platform/profile: L2/L3/L4, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7.
- Fixture/prerequisites: REQ-800 prepared at revision 11, still PendingApproval; valid existing APPROVER-A1 session; activate POL-12-LIMIT; C01–C04.

Actions: submit the original EGP 800.00 approval after revision 12 commits, using
the stale session policy reference, cached EGP 1,000.00 ceiling and old UI. Repeat
with a direct payload claiming the old policy. Refresh authorized state and submit
REQ-600 with a distinct legitimate operation identity.

Expected: no old token/reference/client total permits the EGP 800.00 commitment;
the master rejects/conflicts safely using the activated EGP 600.00 limit.
NE-PURCHASE holds for REQ-800 and its stale approval attempts. New REQ-600 is
Approved once for 60,000 minor units with revision-12 context. The rejected
original operation is not silently rewritten to the smaller amount. Existing
historical records retain their original policy/actor; no receipt, stock, payable
or cash effect is created by either approval attempt.

## LPP-ENF-004 — Activated supplier and category changes invalidate old eligibility

- Sources: C §1 L9–12/23; P §2 L29; B §5.2 L280–281.
- Original scenarios: CFG-05; PUR-10 (delegated eligibility contribution).
- Gates: Q-SEC-06; Q-RES-01.
- Layer/platform/profile: L2/L3/L4, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7.
- Fixture/prerequisites: B0, POL-12-SCOPE, old SUP-A1/CAT-A1 request and REQ-SCOPE-500 using SUP-A2/CAT-A2; C01/C02/C04.

Actions: activate the supplier/category change. With the retained session, attempt
fresh approvals for (a) old supplier with new category, (b) new supplier with old
category, and (c) both old values. Independently submit the wholly eligible new
supplier/category request for EGP 500.00.

Expected: each ineligible variant is denied with NE-PURCHASE, even if a cached
screen says it was eligible under revision 11. Only the wholly eligible COMPANY-A
request is Approved once for 50,000 minor units under revision 12. Both configured
supplier and category bounds apply; relaxing one does not waive the other. Scope
changes do not rewrite an earlier approved document or another company's catalog.
No receipt, stock, payable or payment effects occur.

## LPP-ENF-005 — Revocation affects active commands, reads, streams and caches

- Sources: C §1 L23 and §2 L29–35; P §8 L97; B §4.1 L95–96, §6 L327–329 and §11 L417.
- Original scenarios: CFG-05/06/07.
- Gates: Q-SEC-06/04/08; Q-BE-09 (central counterpart held).
- Layer/platform/profile: L2/L3/L4/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7; Arabic/English, retained screens and direct APIs.
- Fixture/prerequisites: POL-11 with valid APPROVER-A1 and REVIEWER-A1 sessions; approved REQ-800 report fixture plus separately pending REQ-800-FRESH; explicit export-revocation variant; activate POL-12-REVOKE; C01–C05.

Actions: open the cost view/subscription and cache its allowed projection before
activation. Activate revocation while clients remain connected. Submit approval
of fresh PendingApproval REQ-800-FRESH with the old approver token; query cost
fields by direct ID and alternate read path; request export; pull/open the old stream/cursor and retained
screen after processing the activation/invalidation. Repeat with lost notification
followed by an actual revalidation/pull. In a separate export variant, grant cost
export explicitly before activation, export once, then revoke that grant with
revision 12 and attempt a fresh export.

Expected: before activation the original permitted cost read succeeds. After
activation the master denies fresh APPROVER-A1 approval and never serializes cost
fields to REVIEWER-A1 through queries/export/streams. Quantity-only authorized
access remains. Private cursor/cache access is invalidated on revalidation; old
cost content cannot reappear as a protected screen after that invalidation. A
missed notification is repaired by revalidation, never treated as continuing
authority. Earlier approved REQ-800/result/actors stay unchanged. NE-PURCHASE
holds for denied fresh work. The base fixture never grants export; it establishes
that read access is not export access. The explicit export variant succeeds before activation and denies
fresh export after revocation. Its already delivered file is not claimed remotely
unreadable.

## LPP-ENF-006 — Master authorization uses trusted scope and current session

- Sources: O §2 L26–30; C §1 L7/23/25; B §2.2 L50–54, §5.2 L278–280 and §5.4 L303/308.
- Original scenarios: TAX-07; CFG-03/06; REL-03.
- Gates: Q-SEC-03/05/09.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, same-device/direct RPC, N1/N2/N3/N4.
- Fixture/prerequisites: independent B0 resets, valid REQ-600, admitted/unadmitted devices and actual expired/revoked/disabled sessions; C01/C04.

Actions: submit approval/read requests using (a) admitted device without employee
session, (b) unadmitted device with a user credential, (c) expired/revoked session
or disabled account, (d) REQUESTER-A1 without approval grant, (e) APPROVER-A2
claiming BR-A1, (f) APPROVER-A1 supplying BR-A2, and (g) valid but COMPANY-B
supplier/SKU/request IDs or inconsistent company/branch relations.

Expected: fail closed with safe access/scope/session errors and NE-PURCHASE;
configuration/grants are unchanged. A client-supplied branch/company/actor cannot
change trusted effective scope. Related IDs are checked before exposing records.
No cost, other-branch request, other-company policy or credential details leak.
Applicable denial/escalation audits record the real caller without fabricating a
successful business result. WAN outage or device pairing does not bypass any
session, user, scope or action check.

## LPP-ENF-007 — Bound approval cannot survive changed content or revoked authority

- Sources: C §1 L11–15/21–23; B §4.2 L112–113, §5.2 L280 and §5.4 L306.
- Original scenarios: CFG-02/04/05.
- Gates: Q-SEC-05/06; Q-RES-01.
- Layer/platform/profile: L2/L3/L4/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7.
- Fixture/prerequisites: APPROVAL-600 unconsumed and bound to REQ-600 revision 1/requester/approver/action/lines/amount/reason; qualified consumption command and requester action grant under C04.

Actions: with fresh operation IDs and otherwise valid current document revisions,
try consuming the old grant after changing (a) amount to EGP 800.00, (b) line/SKU
or quantity, (c) document revision, (d) requester/action/company/branch, or (e)
reason. Independently keep original content but activate policy revoking the
approver's required authority before consumption. Use the valid unchanged grant
as a positive control in a fresh POL-11 reset.

Expected: every stale/beyond-bound/revoked-authority attempt is rejected or denied;
no approved commitment/effect and no successful grant consumption occurs.
NE-PURCHASE holds. Old grant/source/actor history is retained, not changed to fit
the new request. The unchanged currently authorized control permits only its
EGP 600.00 bound action once, retains original requester/approver and does not
switch collector identity or move stock/money. Named bounded exceptions never
become general approval or policy authority.

## LPP-ENF-008 — Delegated stricter local limits do not confer escalation

- Sources: C §1 L9–21/25; B §4.1 L95 and §5.2 L280.
- Original scenarios: CFG-03/04/08.
- Gates: Q-SEC-05; Q-RES-01.
- Layer/platform/profile: L2/L3/L4/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7.
- Fixture/prerequisites: B0, BRANCH-ADMIN-A1 explicitly delegated stricter BR-A1 limits within EGP 1,000.00; independent named SELF-A1 exception; C02/C04.

Actions: apply the permitted EGP 700.00 local ceiling. Approve REQ-800 and
REQ-600. In independent resets, attempt EGP 1,100.00 ceiling, ungranted self-
approval, company-wide cost/export grants, another branch's changes or company
publication. Separately exercise SELF-A1's expressly granted own-purchase approval
at EGP 200.00 and attempt an unlisted policy/other approval action.

Expected: the valid stricter change is master-applied/audited only at BR-A1,
bounded by company revision 11; EGP 800.00 is rejected and EGP 600.00 approved
once. Escalation attempts are denied/audited with NE-POLICY and NE-PURCHASE
relative to their own starting snapshots; explicit deny/company ceiling prevail.
Other branches and company publication are untouched. SELF-A1 may self-approve
only its named EGP 200.00 action; no policy or other-action bypass is created.
The stricter setting is not relabeled as a new company publication.

## LPP-ENF-009 — Approval and activation have one serializable outcome

- Sources: C §1 L23; P §9 L114; B §4.1 L99, §5.2 L280–282 and §11 L411.
- Original scenarios: CFG-05; PUR-04; REL-04.
- Gates: Q-RES-01; Q-DB-03; Q-SEC-06.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7.
- Fixture/prerequisites: B0, REQ-800, valid OP-PUR-001 and POL-12-LIMIT/OP-ACT-001; C01–C04.

Actions: run saved schedules (a) approval durable commit before activation,
(b) activation durable commit before approval, and (c) overlapping submissions.
Read result, active configuration and request/audit/journal from a fresh observer.

Expected: (a) exactly one EGP 800.00 Approved commitment captured under revision
11; then revision 12/EGP 600.00 activates without rewriting it. (b) revision 12
activates first and the EGP 800.00 approval is rejected with NE-PURCHASE.
(c) matches exactly one of those orders; no EGP 800.00 fresh commitment captured
under revision 12 and no mixed partially activated rules are permitted. Final
active revision is 12, at most one approval result/commitment exists, and its
original actor/policy context agrees with the serialization. All stock, cash,
invoice and payable deltas remain zero.

## LPP-OFF-001 — Provisioned local purchasing retains delegated offline authority

- Sources: P §2 L25–29; C §1 L23; B §1 L21–23 and §5.2 L282.
- Original scenarios: REL-01; CFG-05; PUR-10 (delegated local authority contribution).
- Gates: Q-RES-03 (bounded purchasing contribution); Q-SEC-02/06.
- Layer/platform/profile: L2/L3/L4, ALL-MASTER/ALL-CLIENT and one-device protected adapter, N1/N2; startup already provisioned.
- Fixture/prerequisites: B0, REQ-800, usable provisioned local users/approver and active assignment; no pending required central approval; C01/C04.

Actions: start the provisioned master with WAN/central and optional standby
unavailable. Use actual local authentication/refresh as necessary and approve
REQ-800 through the authorized master. Repeat after same-master restart; use
original-operation recovery for already committed work.

Expected: local delegated EGP 800.00 approval is Approved once under POL-11;
ordinary local authority does not depend on a central token renewal, cloud lease
or standby ACK. Supplier/category/amount bounds still apply; no outage-created
grants. The commitment/result/audit/local outbox survive restart with original
identity; stock/cash/payable remain unchanged. This bounded test is not the
24-hour workload or checkout acceptance gate; ordinary-sales continuation requires
its separate frozen sale oracle and must not be claimed from this approval alone.

## LPP-OFF-002 — Offline work cannot manufacture approval or shared allowance

- Sources: P §2 L27–29 and §9 L107/114; C §1 L23; B §4.8 L215–216 and §5.2 L280.
- Original scenarios: PUR-10; CFG-05; REL-01.
- Gates: Q-SEC-05/06; Q-RES-01.
- Layer/platform/profile: L2/L3/L4/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N7.
- Fixture/prerequisites: (a) POL-12-CENTRAL-REQUIRED with missing required central grant; (b) separate POL-11 reset with ALLOCATION-A1/A2 already provisioned and no BR-A2 release ACK; C01/C04.

Actions: (a) try approving REQ-800 while required central approval has not arrived;
try an offline/manager override claim. (b) submit a BR-A1 purchasing commitment
for four units/EGP 800.00 against its three-unit/EGP 600.00 allocation; independently
try consuming ALLOCATION-A2 or an unallocated shared company budget.

Expected: (a) remains unapproved/pending with explicit missing approval, no
COMMITTED purchasing effect and NE-PURCHASE; local authorization cannot synthesize
central approval. (b) rejects the excess/foreign/unallocated allowance with
NE-PURCHASE; BR-A1 remains at three units/EGP 600.00 and BR-A2 at two units/EGP
400.00, with no release/reassignment ACK fabricated. Locally delegated/preapproved
work retains its separate authorized route, covered by LPP-OFF-001. This case does
not establish receipt allocation consumption/concurrency or all of PUR-10.

## LPP-REL-001 — Purchase retry deduplicates the semantic operation

- Sources: P §9 L114; B §2.1 L32, §5.1–5.4 L274–308 and §10 L391.
- Original scenarios: PUR-04/16; REL-02/04.
- Gates: Q-RES-01/02; Q-DB-03.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N5.
- Fixture/prerequisites: B0, REQ-800/OP-PUR-001, same original actor/semantic body and a separately pending REQ-600; C03/C04.

Actions: approve REQ-800, lose the reply after durable commit, retry concurrently
with the exact original operation/content and original expected revision, reconnect
using different transient transport IDs, and repeat after restart. Then reuse
OP-PUR-001 with REQ-600 or changed amount/lines/target/actor.

Expected: matching authorized retry returns the original Approved EGP 800.00
result, original document/actor/approver/policy and authoritative revision, despite
current document revision having advanced. ONCE holds: total approved commitment
EGP 800.00, one committed approval/result/logical business journal/outbox. Changed
semantic request/actor conflicts or is denied; REQ-600 stays pending and original
REQ-800/result remain intact. All stock/cash/payable/receipt/invoice/settlement
values stay B0. A timeout never authorizes a new operation or duplicate approval.

## LPP-REL-002 — Partitioned client revalidates a queued stale operation

- Sources: C §1 L23; O §2 L26–28; B §4.2 L111–113, §5.2 L278–280 and §6 L329.
- Original scenarios: REL-03; CFG-05; UX-06 (actor/pending-state contribution).
- Gates: Q-RES-04; Q-SEC-03/04/06.
- Layer/platform/profile: L2/L3/L4/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N3/N4/N7.
- Fixture/prerequisites: B0, REQ-800/OP-PUR-001 durably retained on client but not delivered to master; activate POL-12-LIMIT while client is partitioned; independent revoked-session variant; C03–C05.

Actions: attempt approval from the partitioned client and retain its unknown/unsent
operation. Let the master serve another admitted client and activate policy.
Reconnect and send the exact original operation only after current admission/
session checks. Independently revoke the queued operation's local session before
reconnect; attempt the old credential directly.

Expected: the partitioned client never independently approves/finalizes; its
original actor/operation/input remain retained with truthful waiting/unknown state.
The live master continues its own authorized work. After reconnect, revision-12
EGP 600.00 enforcement rejects the queued EGP 800.00 command with NE-PURCHASE.
The revoked-session variant is denied before fresh work or protected result data;
no implicit reactivation or other-user adoption. New transport IDs do not convert
stale input into a new operation. A legitimate reauthentication/recovery route
must preserve the original semantic operation and obey current permissions.

## LPP-REL-003 — Activation survives only a complete durable commit

- Sources: B §4.1 L99–100, §5.2–5.3 L280–295 and §7 L339/347; C §1 L23/§2 L35.
- Original scenarios: REL-04/10; CFG-05; PUR-16 (activated policy recovery contribution).
- Gates: Q-DB-03/04/06; Q-RES-02/09.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N5/N7; named platform storage/process boundaries.
- Fixture/prerequisites: B0, POL-12-ATOMIC/OP-ACT-001; before/after durable activation fault schedules; C01–C04.

Actions: independently fail after validation/staging and after each meaningful
activation write before commit; terminate/restart and inspect through a fresh
observer. Separately lose response after durable activation, then restart and
recover/retry OP-ACT-001. Include low-space/I/O failure where safely injectable.

Expected: every precommit failure leaves complete revision 11 active with old
permissions and no applied-success result/event/outbox. Staged or rejected
metadata may remain but cannot corrupt that policy. No false success response.
Every proven postcommit case recovers complete revision 12, EGP 600.00 and revoked
cost access, with one original committed application outcome/outbox; no rollback
or partial grant resurrection. Retry same identity safely resolves the original
state, never a permanently cached NOT_RECORDED while a prior handler can commit.
Process-kill evidence does not claim actual device power/flush qualification.

## LPP-REL-004 — Lost result recovers the original actor after permission revocation

- Sources: C §1 L21–23; B §4.2 L113, §5.2–5.3 L279–297 and §10 L391.
- Original scenarios: REL-04; PUR-16; CFG-05; UX-06/07 (attribution contribution).
- Gates: Q-RES-02; Q-SEC-04/06/09.
- Layer/platform/profile: L2/L3/L4/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N5/N7; account switch and fresh supervisor session.
- Fixture/prerequisites: REQ-800 durably Approved under POL-11/APPROVER-A1/OP-PUR-001, reply lost; separately pending REQ-800-FRESH; activate POL-12-REVOKE; RECOVERY-SUPERVISOR-A1 has explicit scoped recovery/cost-result grant; C03–C05.

Actions: restart, attempt approval of separately pending REQ-800-FRESH using the revoked
account, switch to the qualified supervisor and query the original operation
through its recovery route.
Independently query/adopt the operation as an unrelated user without the grant,
and try changing original actor/body under OP-PUR-001.

Expected: fresh revoked-account work is denied. The authorized supervisor recovers
the original Approved EGP 800.00 result, policy 11, original requester/approver
and document; recovery does not rerun it against new permissions or retag it to
the supervisor. Total commitment remains EGP 800.00 with ONCE and no stock/money/
payable effect. Unrelated recovery/adoption is denied without protected result
leak; changed actor/body cannot replace the original. Supervisor recovery is
explicitly scoped/audited and does not grant general purchasing or cashier rights.

## LPP-REL-005 — Purchasing commit faults preserve result and no-effect boundaries

- Sources: P §1 L11–16 and §9 L114; O §12 L298; B §5.2–5.3 L280–295.
- Original scenarios: PUR-16; REL-04/10; PUR-04 (retry contribution).
- Gates: Q-DB-03/04/06; Q-RES-02.
- Layer/platform/profile: L2/L3/L5, ALL-MASTER/ALL-CLIENT, N1/N2/N4/N5; actual production persistence and named failure boundaries.
- Fixture/prerequisites: B0, REQ-800/OP-PUR-001; each meaningful write, commit and response boundary; C03/C04.

Actions: fail/terminate before durable approval commit, inspect from a fresh process,
then resubmit the original operation. Separately fail response/connection after
proven durable commit and recover it. Include actual injectable disk-full/I/O
errors; retain the fault schedule and client pending input.

Expected: before a conclusive commit, no partial Approved request, consumed grant,
commitment, committed result, business audit/journal or business-success outbox
may remain; NE-PURCHASE holds and no success is reported. A safe same-ID retry may
then approve exactly once. After durable commit, original EGP 800.00 Approved
result and all related durable records survive together; recovery adds no second
commitment. In all variants approval alone leaves stock 10, reservations zero,
cash EGP 1,000.00, supplier payable zero, and receipt/invoice/settlement/movement
new-effect counts zero. Honest unknown/rejected infrastructure states do not authorize a new
operation or discard evidence. No real receiving, valuation or payment is claimed.
