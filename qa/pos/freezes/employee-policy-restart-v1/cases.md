# Cases — employee-policy-restart candidate v1

Every case and platform/network variant is **NOT_RUN**. `UNBOUND` prerequisites
refer to [bindings.md](bindings.md). Source aliases resolve in [README.md](README.md).
Use the independent [fixture recipe](fixtures.json); exact production request
representations must be bound and frozen before execution.

Policy labels are per target: `P0[F]`/`P1[F]`, `P0[E]`/`P1[E]`. A reference to the
final P1 fixture means both target changes have independently activated; it does
not require a shared revision or transaction. Cross-account grouping is UNBOUND.
The required policy path is authorized delegated local activation. Real central
publication/backend/status verification remains held and is not authorized here.

All six cases require B02's genuine common enrollment/paid-original fixture and
B03's current authentication, state and authorized-observation bindings. B05 is
required only for EPR-03's report/cost assertions and associated report UI.

Common assertions for every refusal, unavailable result and recovery:

- No receipt event/head/quantity changes from a rejected or uncommitted write;
  an earlier committed event remains immutable and accessible only with current
  appropriate access. No denied protected payload is released.
- Receipt/policy/session operations do not alter the fixed business baseline:
  stock 16 EACH/value 3,200 minor; two sales/tenders totalling 4,000 minor;
  F/E drawer expected cash 12,000 minor each; original return entitlement 2 EACH
  per sale; no return/refund/kitchen effects. Original collector, cash-session,
  paid-Finalize and historical operation/session references remain unchanged.
- No replacement operation, second handover, fabricated successful response,
  policy reset, identity reassignment, new permission or Master promotion.
- Security refusals may create required security audit records; committed receipts
  require one atomic event/head/result/audit/outbox set. Do not require denial to
  erase history or suppress auditing, or require a particular unbound audit count.

## EPR-01 — lawful policy changes remain active after a cold restart

**Sources:** MASTER all bullets; POL §§1,7; ARCH §§6–7,9,14,18.1;
BLUEPRINT §§4.1–4.2,5.2; AUTH-STORAGE retained state/profiles;
Q-DB-02/04, Q-SEC-06; REL-01/04/07 (local restart portions), CFG-05 (activation portion).
**Layers:** L1 policy oracle separately; required L2/L3/L5, native L6.
**Prerequisites:** B01/B02/B03/B04. Outcome NOT_RUN.

1. Complete genuine initial provisioning containing F and A. While already
   provisioned and WAN-off, A genuinely creates E and establishes E's local
   credential through the delegated lifecycle. Prove E's account/credential are
   present before testing policies; mere directory presence is insufficient.
2. Under P0, create the two genuine paid retail originals. F commits R-F-0:
   S-F head revision 1, one event, received quantity 1 of sold 2. E's otherwise
   valid own RECORD Head read is denied under P0. R-E-0 remains undispatched;
   independent durable observation proves S-E has its genuine original and no
   receipt head/event. Retain the complete committed R-F-0 result. This does not
   assume a denied operation ID can later be reused as a successful operation.
3. A lawfully activates each target's complete P1 policy through its supported
   bounded local path. Independently observe P1[F] and P1[E] with the corresponding
   effective grants; separate sequential activations are permitted. A client view,
   notification ACK, staged package or transport reply is insufficient. An
   intermediate complete F/E combination is not a partial-activation failure.
   F's stale receipt RECORD read and R-F-1 write cannot commit or release denied
   data. With a usable current local session, F's authorized RETURN_LOOKUP Event
   for R-F-0 remains read-only. With a usable current local session, E's RECORD
   Head exposes the genuine original and explicit NotRecorded, permitting
   observed revision 0. Policy-only session continuity is not assumed.
4. Destroy the Master process without intentional in-app stop, then launch a new
   process on the same native branch state, with WAN absent. Do not rerun setup,
   enrollment, a default fixture or policy activation. Observe each current
   P1[F]/P1[E] before
   any protected write can be admitted. F/E retain their same branch account IDs;
   E remains a genuinely enrolled employee. Same-master authority epoch remains.
5. Locally authenticate through supported current sessions as required. F's
   previously denied probes remain denied; documentary receipt evidence remains
   bounded and read-only. E submits the pinned R-E-0 once and receives COMMITTED:
   sale S-E, original operation ID, head revision 1, one event, quantity 1,
   original receivedAt/zone and actual recordedAt. No financial/stock effects.

**Exact expected retention:** P1[F] and P1[E], F denied RECORD, E allowed own RECORD; no P0
grant restoration or disappearance of E. S-F remains revision/event count 1/1,
cumulative 1; S-E becomes 1/1, cumulative 1. Compare all original R-F-0 result
fields and provenance, not only its success status. A changed session issuance
identity must not rewrite the original event's captured historical session.

**Variants:** protected same-device and real remote RPC; each native Master
platform; after both target P1 commits and after a subsequent ordinary reopen.
No reload of the original first-install fixture in either variant.

## EPR-02 — unactivated or refused changes preserve the target's complete policy

**Sources:** POL §1; ARCH §§9,14; BLUEPRINT §4.1 configuration/branch users;
Q N7, Q-SEC-06; CFG-03/04/05 (bounded local obligations).
**Layers:** L1 separately; required local L2/L3/L5. Central administration is held.
**Prerequisites:** B01/B02/B03/B04. Required scope is the supported delegated local
activation boundary. Central publication/verification is held. Any central-origin
local-consumer variant is NOT_RUN/UNBOUND pending a legitimately
authenticated synthetic fixture; never substitute a fake central service.
Outcome NOT_RUN.

1. Start at the valid P0 fixture, with R-F-0 committed (S-F revision/event count
   1/1, cumulative 1) and S-E's genuine original/no receipt head. Use read-only
   authorization probes so this case introduces no new receipt event. Prepare a
   genuine authorized local change P1[X] for one selected employee X (F or E),
   which has not activated. While WAN remains absent, the Master continues using
   that target's P0[X]. Local drafts or known pending inputs do not grant authority;
   their exact durable status is B01. A branch is not assumed to know an
   undelivered central change, and no held central endpoint is observed.
2. Bind one supported complete-policy activation unit for X. At its authoritative
   cut, the target has the previous complete active policy or the complete newly
   activated policy. Its active revision must match that target's complete grants;
   no partial replacement within that declared activation unit. The other employee
   continues under its own actual current policy. If F and E activate separately,
   P1[F]/P0[E] and P0[F]/P1[E] are legitimate intermediate combinations. Neither is
   evidence of broken atomicity. Separate requests evaluated on opposite sides of
   a target's cut also do not prove partial activation. Previously committed
   operations retain their original attribution.
3. Independently exercise the bound local action's wrong scope/revision or invalid
   input and a delegated employee's attempt to exceed its company ceiling or
   self-grant access. Each refuses without replacing that target's last valid
   complete policy. Report the safe bound reason. Reopen and retain each employee's
   independently committed policy, accounts and originals; no setup/default reset.
   Partial/invalid/out-of-order authenticated-package consumer variants retain
   their original requirement oracles but are UNBOUND/NOT_RUN until a legitimate
   authenticated synthetic local fixture is bound. They do not authorize central
   publication, central backend execution or real central verification.
4. Resubmit the same legitimate local P1[X] input under its original identity.
   The target remains at its actual activated result without another logical
   activation or repeated business effect. Exact revision/idempotency/status
   representation and activation granularity are B01, not guessed.

**Exact expected behavior:** F is allowed under P0[F] and denied under P1[F]; E is
denied under P0[E] and allowed under P1[E]. Each changes only after its own proved
activation. A refused input preserves that target's last valid complete policy;
the other target retains its actual version. Cross-account activation grouping is
not asserted. A stale central account/profile cannot undo an
already locally disabled account. Delegation does not gain policies, company-wide
reports or Master recovery merely from a role title or founding account label.

**Variants:** target F separately from target E; WAN absent; interrupted supported
local activation; original-ID duplicate before/after reopen. Central-only
publication/status checks stay held/NOT_RUN. B01 must bind activation granularity,
concrete invalid inputs and result/status shape before executable assertions freeze.

## EPR-03 — stale clients cannot retain current Master rights

**Sources:** MASTER all bullets; POL §§1–2; ARCH §§7–9; RECEIPT grants/read purpose;
AUTH-STORAGE current dependencies; Q-SEC-03/04/06, Q-NAV-07, Q-DI-02;
CFG-05/06, OWN-01/02 and CASH-06 (only applicable access/session portions).
**Layers:** L1 separately; required L2/L3; L4 UI, L5 partitions and native L6 restart.
**Prerequisites:** B01/B02/B03/B04/B05. Outcome NOT_RUN.

Start with the genuine paid-sale baseline and R-F-0 committed: S-F revision/event
count 1/1, cumulative 1; S-E has no receipt head. Keep F's P0-issued client state,
an authorized prechange cost-report view and a genuinely admitted RPC connection.
Activate the relevant current change at the Master through A. Dispatch otherwise
valid, unchanged public receipt requests directly over the real authenticated
transport without making a UI refresh or ACK a prerequisite. Verify independently
that the Master uses current account/session/device/policy state at decision time.

| Current change at Master | Required protected-operation observation | Observation after cold restart/reconnect |
| --- | --- | --- |
| P1[F] permission-only revocation; F account/device remain current | Old client state cannot authorize R-F-1 or RECORD Head/Event. With an independently current usable local session, these are refused for permission and RETURN_LOOKUP may expose only its explicitly permitted documentary evidence. No automatic RECORD-to-RETURN_LOOKUP fallback. | Same P1[F] limits. Local re-login is not restoration of revoked RECORD/cost grants. |
| Explicit revocation of F's current session | Old access and refresh credentials do not authorize any protected request or renewal; no new issuance from them. Exact revoked-session refusal shape is B03. | Retained revocation/archive/audit references cannot become bearer credentials. An explicitly requested new local login, with otherwise enabled account/admitted device, may issue a new identity under current policy; it cannot regain revoked permissions. |
| Disable F's local account | Old sessions cannot write/read protected data or renew; a new credential match cannot issue an authorized session for the disabled account. | Account stays disabled. Stale profile delivery and first-install defaults cannot reactivate it. |
| Revoke D-F's admission | Existing encrypted connection/session does not grant device admission; no protected data/write is accepted. | Stored device identity does not regain admission on reconnect/reopen. No automatic re-enrollment. |

For permission-only P1[F], also invoke the bound protected cost report's ordinary
read, direct-ID read, export and subscription delivery with F's old state. The
Master releases no newly unauthorized cost/margin fields, exports or subscription
content. Permitted quantity-only data remains correctly scoped. Exercise the
actual protected boundary independently of whether the client hides a menu.

Repeat with a client partition during the change, missed/late/duplicate hints,
the existing RPC connection, reconnect, and client restart with its old cache.
An isolated client cannot learn remote revocation instantly. Once it can observe
or revalidate current P1, its sensitive view/editor/subscriptions must reflect P1;
after reopen it must not use cached grants as current authorization or expose an
unauthorized view through a stale callback. Previously delivered exports are not
assumed remotely erasable. While disconnected, no independent finalization or
new receipt success is invented; original pending evidence remains protected.

The permission-only row requires no protected success or unauthorized disclosure
from old state. Once a usable current local session is proved, its denied action
is a permission refusal. Exact wire codes and whether a policy change also ends
an old session are B03 details; this design does not require old-session survival
or allow it to grant authority. Do not count transport/storage unavailability as
a verified authorization refusal. Other required security rows remain distinct.

## EPR-04 — revocation and a receipt commit have one authoritative ordering

**Sources:** MASTER in-progress bullet; ARCH §7; BLUEPRINT §5.2;
RECEIPT current grants, atomic commit and recovery; AUTH-STORAGE uncertain commits;
Q-DB-03/04, Q-RES-01/02, Q-SEC-06; REL-04/10 (local commit/restart portions).
**Layers:** L1 allowed histories separately; required production L2/L3/L5, native L6.
**Prerequisites:** B01/B02/B03/B04/B06. Outcome NOT_RUN.

Start under P0 with S-F revision/event count 1/1, cumulative received 1 from
R-F-0. F dispatches pinned R-F-1 while A activates P1[F] or explicitly revokes F's
session. Use bounded observable barriers; no sleep-based assumed ordering.

| Proved durable order | Exact receipt result/effects |
| --- | --- |
| Revocation is authoritative before the write's business transaction decision | No COMMITTED R-F-1. S-F remains revision 1, one event, cumulative 1; original R-F-0 remains unchanged. Current refusal is not an inferred rollback of an earlier different operation. |
| R-F-1 commits while F is still authorized, before revocation | Exactly one COMMITTED R-F-1, head revision 2, two events, cumulative 2. P1/session revocation then blocks unauthorized fresh work and protected access; it cannot remove the event, relabel F, change its receivedAt/recordedAt or reverse any original business result. |

For both histories, drop the client response and terminate/relaunch the actual
Master process. Observe the authoritative order and durable result independently
of F's stale UI. A client OUTCOME_UNKNOWN is not COMMITTED or proof of no effects.
Retry/lookup uses the original ID/body/actor and current access rules; do not
create an operation to recover the same physical observation. Where revoked F
lacks recovery access, use only a separately explicit current authorized route
(EPR-05/B03), preserving original evidence until that route is available.

**All-or-none assertion:** receipt event, head, original result, immutable audit
and durable outbox commit together. Failure before a proved commit leaves no
partial receipt; an uncertain commit stays unresolved until actual retained state
proves the result. The fixed financial/stock baseline never changes in either
ordering. Record the observed transaction ordering; two replies alone do not
prove serialization at the Master.

**Variants:** policy removal and explicit session revocation; same-device and
real RPC; loss before/after commit; force termination after a proved commit but
before response; invocation already admitted while access changes.

## EPR-05 — current authorized recovery returns the exact original result

**Sources:** BLUEPRINT §§4.2,5.1–5.4; MASTER historical authority bullet;
ARCH §§7–8; RECEIPT success/recovery and protected reads;
RENEWAL existing API/authority limits; AUTH-STORAGE no bearer resurrection;
Q-SEC-03/04/09, Q-RES-02/10; OWN-02, CASH-06, REL-04/09 (bounded portions).
**Layers:** L1 identities/results separately; required L2/L3/L5 and native L6.
**Prerequisites:** B01/B02/B03/B04/B06. Outcome NOT_RUN.

1. Under P0, F genuinely commits R-F-0 and retains its complete original result;
   S-F revision/event count is 1/1, cumulative 1. Lawfully activate P1[F] and P1[E]
   independently through the bounded local paths. E commits
   R-E-0 using a genuine local session. Save the
   exact canonical request and independently observed complete original durable
   result. Lose its reply and cold-restart the Master/client with WAN absent.
2. E, still currently enabled/admitted and granted own RECORD, explicitly obtains
   a usable current local session as supported. Replay the same R-E-0 semantic
   input with the same originating employee and operation ID. Receive the exact
   original COMMITTED result: S-E, original operation, original new revision 1,
   original receivedAt/Africa/Cairo/recordedAt and original provenance. S-E remains
   revision/event count 1/1 and cumulative 1; no additional event/outbox business
   effect or changed date. A new bearer/session issuance is not a payload mismatch.
3. Independently test a successful E refresh before recovery. Both tokens and the
   issued sessionId rotate in one durable transaction; employee/device/branch and
   original work deadline remain. The durable original event/request retain their
   captured historical session, actor and exact semantic content. Observe actual
   Master lineage, not only different IDs or an authenticated reply. If renewal is
   lost/ambiguous, report it unresolved and fall back only to explicit local login;
   do not manufacture successful renewal or unrelated simultaneous work sessions.
4. Under P1, F's replay of R-F-0 is not permitted merely because it committed
   under P0. F lacks current RECORD; original write replay and RECORD read refuse.
   F's explicitly permitted RETURN_LOOKUP Event can return only the immutable
   documentary observation, read-only, without permitting another write or
   granting cost/report/payment access. That documentary projection is not assumed
   to grant an unrestricted operation-result query.
5. If an explicit scoped supervisor recovery route is bound, give A a present
   grant for this branch/original receipt operation and its exact authorized
   receipt-result fields, then recover that unchanged projection with audit.
   No unrestricted result or full cashier grant is inferred. If the route is not
   bound, preserve the original result and mark that recovery observation UNBOUND;
   do not substitute an admin database read as application authorization evidence.
   A revoked/disabled actor receives no payload merely for knowing the original
   operation ID. The explicit permission name/response schema remains B03.
6. Reuse R-E-0's identity with changed quantity, observed time, revision, branch or
   a different actor. Conflict/access denial; no new event, no result disclosure
   to the unauthorized actor, no automatic replacement operation. A different
   valid E session alone does not constitute changed actor or semantic input.

**Exact expected behavior:** original results and original F/E attribution survive
denied access, rotation and restart. Current allowed E recovery is idempotent;
current denied F recovery stays denied. A legitimate narrower documentary view
does not reopen a recording editor or restore any removed privilege. No cash
session closes/transfers from authentication changes, and no second physical
handover is requested.

## EPR-06 — unavailable protected state cannot reset policy or revive credentials

**Sources:** AUTH-STORAGE current dependencies, protected profiles, uncertain
commits/reopening; ARCH §§9,14,18.1; BLUEPRINT §§4.1–4.2,5.2–5.3;
RECEIPT atomic success/recovery and genuine-original/head-absence rules;
Q-DB-02/03/04/06/10, Q-SEC-03/06, Q-RES-10; REL-04/09/10 (local state portions).
**Layers:** L1 fail-closed state oracle separately; required native L2/L5/L6;
L3 no-leak probes. **Prerequisites:** B01/B02/B03/B04/B06. Outcome NOT_RUN.

Use three independently reproduced histories within this case; do not combine
their preconditions or borrow state/results. The exact native fault controls are
UNBOUND under B06. Each history cold-relaunches the same durable branch state.

### H1 — corruption after proved P1 policies and receipt commits

**Proved pre-fault state:** genuine F/E enrollment and paid originals; F committed
R-F-0 under P0[F], then P1[F] and P1[E] independently activated, then E committed
R-E-0 while P1[E] was proved active. Both heads have revision 1, one event and
cumulative 1. Capture complete immutable original results. Independently reproduce
one F revocation variant defined by EPR-03. All these commits are conclusive.

**Fault cut:** after those proved commits, make one current dependency missing,
corrupt, wrong-scope/revision/key or unreadable through the supported isolated
fault mechanism: target `effective_policy`, account, admission or session state.
No new activation or receipt operation is submitted or made indeterminate in H1.

**Expected:** deny any protected authorization, login/refresh or write requiring
that unavailable dependency; report its bound unavailable/recovery-required
state. No P0/default policy restoration, account recreation, fresh admission or
bearer resurrection. Previously proved P1 commits cannot become hypothetical P0
outcomes. Neither receipt acquires another event or a changed original result.
The fault may prevent reads; an unreadable original/head is unavailable, never
NotRecorded. Do not erase other intact history or fabricate a repair. If a
supported recovery restores authentic readable retained state, it still contains
the same P1 policies, original receipts and revocation facts; otherwise it remains
unavailable. Repair alone creates no permission or session.

### H2 — E's initial enabling policy activation is indeterminate

**Proved pre-fault state:** F committed R-F-0 under P0[F], and P1[F] subsequently
activated. E's currently active complete policy is P0[E], denying own RECORD.
Both genuine paid originals exist. S-F is revision/event count 1/1, cumulative 1;
S-E has proved no receipt head/event, cumulative 0. R-E-0 is undispatched.

**Exact uncertain operation:** `U-E-ACT` denotes the one captured supported local
request, original request identity and complete input to activate P1[E] from E's
proved current policy. A is genuinely currently authorized for that target change.
This label adds no API, revision value or second activation.

**Fault cut:** after this original request reaches its supported authoritative
commit/outcome boundary, inject the B06 storage/termination fault before a
conclusive durable outcome is available to the caller. No P1[E] success is proved
before the fault. Retain U-E-ACT unresolved, not COMMITTED or confirmed rollback;
do not dispatch R-E-0 while that enabling activation is indeterminate.

| Proved durable result after actual recovery, before any retry/new receipt | Exact allowed retained state |
| --- | --- |
| U-E-ACT did not activate | E remains at complete P0[E] and no P1[E] activation-success claim; S-E has no receipt head/event and cumulative 0. F remains at its proved P1[F] with R-F-0 unchanged. Any retained intake/pending/failure metadata is not active authority. |
| U-E-ACT activated | E has complete P1[E] with the original activation's corresponding durable application facts; S-E still has no receipt head/event and cumulative 0 because R-E-0 was never dispatched. F remains at its proved P1[F] with R-F-0 unchanged. |
| Current activation/result cannot yet be read or resolved | Keep U-E-ACT unresolved; dependent protected work cannot use a guessed P0/P1/default. Preserve exact request and prior originals; no receipt event. |

Resolve the original activation using supported authorized observation/recovery.
Until actual P1[E] authority is proved, E's receipt recording does not proceed.
Recovery must not create a replacement activation or retroactively pre-commit E's
work. If a later explicit action safely resubmits a conclusively recoverable
original request, retain its original identity and recheck current authorization;
record the initial recovered state before that action. No other employee's
independent policy or committed result is rewritten.

### H3 — E's first receipt commit is indeterminate under proved P1[E]

**Proved pre-fault state:** genuine F/E enrollment and both paid originals;
R-F-0 committed and unchanged, P1[F] and P1[E] independently activated and readable.
S-F is revision/event count 1/1, cumulative 1. S-E has proved no receipt head/event,
cumulative 0. E has a usable currently authorized local session and admitted device.
No policy activation is uncertain in H3.

**Exact uncertain operation:** the first dispatch of frozen R-E-0, operation ID
`a8ecb8e1-5d25-4c49-9ee3-051ae2c6a103`, expected head revision 0, quantity 1 EACH,
original T-E-OBSERVED and explicit Africa/Cairo. Do not create another observation
or regenerate its timestamp to recover it.

**Fault cut:** inject the supported storage/termination fault at R-E-0's business
commit/outcome boundary before a conclusive durable result/reply is available. A
separate strictly-before-commit control permits only the no-commit outcome. At an
indeterminate cut, actual fresh-process storage observation decides the following
old/new outcomes; missing/unknown responses do not decide them.

| Proved durable result after actual recovery, before any retry | Exact allowed retained state |
| --- | --- |
| R-E-0 did not commit | S-E has no receipt head/event, cumulative 0 and no COMMITTED receipt result. No partial event/head/result/business-audit/outbox set. A genuine readable original plus proved head absence may yield NotRecorded; unreadable/unresolved state cannot. |
| R-E-0 committed | Exactly one immutable event and its atomic head/result/audit/outbox: S-E revision/event count 1/1, cumulative 1; original operation/actor, observed time/zone, actual original recordedAt and committed result unchanged. |
| Receipt outcome or required current dependency remains unavailable | Preserve R-E-0 and its attestation as unresolved; no success, assumed absence, replacement observation or repeated physical handover. |

Both known P1 policies and F's original remain unchanged in either resolved
receipt outcome. With current access, recover/replay only the same original
R-E-0 body/actor/ID. A committed replay returns its exact result without a second
event; a safe original retry after proved no commit must use that same identity
and recheck current authority. Observe the initial recovered state before retry.

**All histories:** preserve the fixed financial/stock/entitlement baseline,
immutable genuine paid originals, original actors/session evidence and earlier
outbox obligations. Current dependencies fail closed; no destructive reset,
first-install reconstruction, privilege restoration or bearer resurrection.
Unknown commits stay unresolved until genuine durable facts establish the result.
Bind faults without exposing credentials/native keys. These histories do not
require inaccessible damaged records to become magically readable.

This is not a complete crypto-provider, schema migration, backup-restore or power
loss qualification. Each unavailable native fault environment remains UNBOUND or
NOT_RUN; no in-memory substitute can turn that obligation into a pass.
