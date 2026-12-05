# Application authentication attachment cases — v1

All cases and variants are **NOT RUN**. Source keys, layer labels, semantic states
and common no-effect oracles are defined in [README](README.md). Each case starts
with AA-F-BASE, AA-F-AUTH and AA-F-BUSINESS-CUT unless it declares an exception.
Ordinary authentication cases explicitly select REOPEN for valid existing custody
before target transfer; APP-AUTH-028–030 override this precondition.
Original F-* references identify source fixtures, not executed qualification.

In schedules, advance only after the named boundary is observed. Preserve actual
Master results, original native owners and unresolved local records. Negative
application publication does not assert that dispatched authentication rolled back.

## APP-AUTH-001 — Actual original Client exposes authentication

Sources: A, Application identity and availability; L clauses 3, 4, 6; P §5; T09.
Trace: F-BASE/F-AUTH; OWN-01, REL-03; Q-SEC-01/02. Layers: S supporting; D/R required;
U/A platform variants. Profiles: N1/N2, N3.

Actions: Request application sign-in on the retained approved D1 original with
actual Client connection/current native admission. Independently repeat with only
endpoint text, discovery, factory READY, transport-ready UI, received policy, a
fresh target, a denied original or a retired original.

Expected: Only the genuinely connected/current approved original exposes the real
Master authentication service. Every other variant is authentication-unavailable,
has zero authentication dispatch/issuance and zero interactive publication, and
cannot select another original to make the request succeed. Business cut unchanged.

## APP-AUTH-002 — Issued device and credential owner are the additional original

Sources: A, Application identity and availability; X, Exchange; L clause 3; P §5.
Trace: F-BASE/F-AUTH; OWN-01/02; Q-SEC-01/04, Q-DB-10. Layers: S supporting; D/R
required; U/A variants. Profiles: N1/N2.

Actions: Sign in EMP_A through A1/D1 with LOGIN_1. Observe the service-issued
device/branch and the genuine credential owner's retained original. Repeat with a
first-cohost owner or D2 selected for custody while D1 remains the connection.

Expected: Issued device is actual DEVICE_D1, branch is BRANCH_A, and retained
credentials belong to D1's exact original branch/device owner. CORR_A1 and cohost
identity never become physical identity or employee authority. No request supplies
actor/device/branch/trusted-peer authority. Substituted custody refuses publication
and preserves unresolved original custody; D2/cohost history is not initialized or
overwritten. No business or historical actor change.

## APP-AUTH-003 — Durable sign-in intent precedes dispatch

Sources: A, Authentication and custody; X, Exchange; P §§6–8; OD, local scope.
Trace: F-AUTH/F-RECOVERY; OWN-02, REL-10; Q-DB-03/06, Q-SEC-03/08. Layers: S
supporting; D/R/F required; U/A variants. Profiles: N1/N2, N5.

Actions: Begin LOGIN_1 with exact identifier `0017`, PASSWORD_A and affirmative
move consent only if the case needs a move. Pause before dispatch; independently
reopen the genuine intent owner. Then allow dispatch and the issued result.

Expected: A discoverable original sign-in dispatch intent is durable before the
first authentication invocation and remains associated with LOGIN_1 and its
original owner. Dispatch never precedes that durable observation. Identifier is
the exact local identifier. Password bytes appear in neither intent nor drafts or
diagnostics. One exchange invokes authentication at most once. Interactive
publication still awaits credential retention and fresh Current (APP-AUTH-005).

## APP-AUTH-004 — Failed or uncertain intent retention prevents sending

Sources: A, Authentication and custody; X, Ownership, renewal and uncertainty;
P §8. Trace: F-AUTH/F-RECOVERY; OWN-02, REL-10; Q-DB-02/06, Q-SEC-08. Layers: S
supporting; D/R/F required; U/A variants. Profiles: N5.

Extra fixture: AA-F-FAILURES. Actions: Fail durable intent retention conclusively
before dispatch; repeat with an uncertain retention result. Request sign-in and
then close/reopen the application.

Expected: Authentication invocations/issuance and interactive publications are
zero. The failure or unresolved retention remains truthful/discoverable; no empty
replacement history, automatic new exchange, reconnect or login occurs on reopen.
Existing records, business cut and passwords' confidentiality are preserved.

## APP-AUTH-005 — Retain credentials and fresh Current before interactive use

Sources: A, Authentication and custody; X, Exchange and Disclosure and acceptance;
P §§6–7; MA. Trace: F-AUTH/F-RECOVERY/F-UI; OWN-01/02; Q-DB-02/10, Q-SEC-03/04.
Layers: S supporting; D/R required; U/A variants. Profiles: N1/N2.

Actions: LOGIN_1 successfully issues S1 on D1. Hold credential retention and try
to enter the private application. Finish retention, reopen the same genuine owner
and verify the retained issued pair/identity through authorized secret use. Hold
CURRENT_1; then complete real fresh Master Current for S1.

Expected: Zero interactive publications before both retention and fresh Current
settle successfully. Afterwards exactly one interactive AUTH_ONLY session identifies
EMP_A/DEVICE_D1/BRANCH_A/S1 and may show its display-safe status, Current, refresh and
logout. Current returns no new credential pair. There is no business gateway,
financial journal or operation authority inferred from this success. Cut unchanged.

## APP-AUTH-006 — Missing, corrupt, uncertain or wrong-owner credentials fail closed

Sources: A, Authentication and custody and Lifetime and retirement; P §§7–8; AC,
identity/encrypted-record invariants. Trace: F-AUTH/F-RECOVERY; OWN-02, REL-09/10;
Q-DB-02/06/10, Q-SEC-03/04. Layers: S supporting; D/R/F required; A variants.
Profiles: N5.

Extra fixture: AA-F-FAILURES. Actions: After genuine S1 issuance, independently
exercise each credential-retention variant: missing owner/state, corrupt existing
record, uncertain commit, wrong branch, wrong device, wrong original and cohost
substitution. Release a successful fresh Current result where obtainable; reopen.

Expected: Every variant has zero interactive publications. A received Current or
ACTIVE UI cannot cure bad custody. Existing credential/recovery history remains
owned and preserved; corruption is not reset to a fresh empty record and an
uncertain write is not treated as absent. No automatic re-login/rotation or owner
replacement occurs. The issued Master session may exist; its possible result and
revocation material remain unresolved rather than falsely rolled back.

## APP-AUTH-007 — Correct, wrong, disabled and other-branch credentials

Sources: A, Authentication and custody; X, Exchange; P §§5–7; O §2; MA.
Trace: F-BASE/F-AUTH; OWN-01; Q-SEC-01/03, Q-DB-02. Layers: S supporting; D/R
required; U/A variants. Profiles: N1/N2, N7.

Actions: Independently sign in enabled EMP_A using `0017`/PASSWORD_A; repeat with
PASSWORD_WRONG and with EMP_A authoritatively disabled. On a genuinely approved
branch-B original, try `0017`/PASSWORD_A, then `0017`/PASSWORD_A_IN_B.

Expected: Correct enabled A login plus APP-AUTH-005 gates publishes A only. Wrong
password and disabled account preserve actual service denial and issue/publish no
session. A's credential does not authenticate the distinct B account; B's correct
credential authenticates only EMP_A_IN_B/BRANCH_B. No A permission, drawer, order or
pending operation is inherited. No central lookup or accepting fallback is used.

## APP-AUTH-008 — Moving the account requires affirmative consent

Sources: A, Authentication and custody; X, Exchange; P §8; O §2; MA.
Trace: F-BASE/F-AUTH/F-CASH/F-PAY; OWN-01/02, CASH-06; Q-SEC-03/04. Layers: S
supporting; D/R/F required; U/A variants. Profiles: N1/N2, N4.

Actions: Explicitly activate P_SINGLE and sign EMP_A into D1/S1. Try the same
account on admitted D2 with move consent false. Independently repeat with explicit
affirmative consent and LOGIN_MOVE, then retain D2's own credentials/fresh Current.

Expected: False consent cannot silently move/replace S1 or publish D2. Affirmative
consent permits a new authoritative D2 session under P_SINGLE; D1's prior session
cannot grant new work. EMP_A and BRANCH_A remain stable. D1 credentials are not
copied or adopted by D2. Existing drawer, order, pending evidence, operation IDs
and earlier actors remain unchanged. No unconfigured multi-session policy is assumed.

## APP-AUTH-009 — Current must freshly match the entire issued identity

Sources: A, Authentication and custody; X, Exchange and Disclosure and acceptance;
P §7; MA. Trace: F-AUTH; OWN-01/02; Q-SEC-01/03/04/09. Layers: S supporting;
D/R/F required; U/A variants. Profiles: N4/N7.

Actions: Retain S1 durably. Hold CURRENT_1. For S checks, substitute one captured
view component at a time: employee, device, branch or session; also try the login
view/cached old Current instead of a newly completed Current. For R, submit genuinely
issued other-employee/device/branch bearers and retired/expired S1 through the
actual original boundary; preserve the real service results.

Expected: Only a freshly successful Current matching every actual issued S1
component is eligible for publication. Mismatch, stale display, denial,
unavailability and storage uncertainty have zero interactive publications and no
private-view/credential disclosure by an unauthorized exchange. S substitution
proves application comparison only; genuine R denials qualify the authority boundary.

## APP-AUTH-010 — Adoption rechecks the exact original synchronously

Sources: A, Lifetime and retirement; X, Disclosure and acceptance; L clauses 3–6;
MA. Trace: F-AUTH/F-RECOVERY; REL-03; Q-SEC-01/04, Q-RES-04. Layers: S supporting;
D/R/F required; U/A variants. Profiles: N3/N4.

Actions: Retain S1 and finish real Current, but pause application adoption. Leave
the last presented status ACTIVE/connected while the exact original suffers native
denial, connection retirement or transport loss. Release adoption before the
status presentation catches up. Repeat with D2 offering the same endpoint text.

Expected: Adoption observes the actual A1 owner/currentness at that instant and
publishes zero interactive sessions. An ACTIVE snapshot, matching endpoint or
another original is insufficient. Credentials/work remain with A1 until cleanup
settles; no replacement owner or financial replay occurs.

## APP-AUTH-011 — Late results cannot revive or contaminate another attachment

Sources: A, Lifetime and retirement; X, Ownership, renewal and uncertainty; P §8;
L clauses 4–6. Trace: F-AUTH/F-ORDER/F-PAY/F-UI; OWN-02, CASH-06; Q-SEC-04,
Q-NAV-03/06/07, Q-DI-02. Layers: S supporting; D/R/F required; U/A variants.
Profiles: N4/N5.

Actions: Capture display, Current and refresh work on A1/S1; hold their outputs.
Retire A1 and locally lock/logout. Authenticate EMP_OTHER on its correctly owned
new attachment where authorized. Release each old result; also release before any
new login after process recreation.

Expected: Old results cause zero revived publication, permission update or private
data in the new user/authentication root. Retired credentials cannot be adopted by
the new attachment. A's unresolved operation stays attributed to A outside the
new user's ordinary UI, with no resubmit. Retained old output-owned secrets/work
are cleaned by their owners without discarding uncertain durable material.

## APP-AUTH-012 — Client clocks and policy display do not grant authority

Sources: A, Authentication and custody; X, Exchange; P §7; MA.
Trace: F-AUTH/F-RECOVERY; CFG-05/06, REL-03; Q-SEC-06/09, Q-RES-12. Layers: S
supporting; D/R/F required; U/A variants. Profiles: N1/N2, N7.

Extra fixture: AA-F-CLOCK. Actions: Obtain fresh successful S1 Current while the
Client monotonic number is independently far below/above the received Master
deadline; apply forward/backward wall-clock jumps/timezone changes. Independently
expire S1 on the Master under an explicitly recorded policy. Present P_STALE_VIEW
while current local policy denies the requested protected action.

Expected: Successful exact Current is not falsely expired or extended by comparing
unrelated clock axes. Actual Master expiry/deny remains authoritative regardless
of Client time or display policy. No Client-generated business grant, deadline
translation, cloud lease or accepting fallback appears. Expiry parameters require
AA-GAP-02; clock-axis independence does not require invented TTL values.

## APP-AUTH-013 — Successful refresh rotates without moving work or owner

Sources: A, Authentication and custody; X, Ownership, renewal and uncertainty;
P §7; MA. Trace: F-AUTH/F-ORDER/F-CASH/F-PAY; OWN-02, CASH-06, REL-08;
Q-SEC-03/04, Q-RES-02/09. Layers: S supporting; D/R/F required; U/A variants.
Profiles: N1/N2, N4.

Actions: Refresh interactive S1 via REFRESH_1 on the still-current D1 original.
Hold successor credential retention/adoption; then finish genuine retention of
S2 and a fresh exact Current. Deliver old S1 callbacks after S2 adoption. Try to
adopt S2 through D2 or let the old immutable attachment adopt it.

Expected: Both secrets and issued session identity change; employee/device/branch,
work lineage and original work deadline remain exactly those of S1. Old local
attachment retires before S2 becomes interactive. Only a separate freshly verified
attachment on D1 may adopt durably retained S2; reconnect is not inherently needed.
Old/D2 adoption and late S1 results refuse. Operation IDs, original actors and
unresolved evidence are neither rewritten nor reissued. Business cut unchanged.

## APP-AUTH-014 — Unknown login reply needs an explicit new local login

Sources: A, Authentication and custody; X, Ownership, renewal and uncertainty;
P §§7–8. Trace: F-AUTH/F-RECOVERY; OWN-02, REL-10; Q-SEC-03, Q-RES-02.
Layers: S supporting; D/R/F required; U/A variants. Profiles: N4/N5.

Actions: Retain LOGIN_1 intent, dispatch once, and lose the reply with actual
service execution/outcome possibly committed. Duplicate the original exchange
delivery; restart and reconnect only through an explicit approved attachment.
Finally let the owner explicitly enter local credentials for LOGIN_RELOGIN.

Expected: Before explicit re-login the application is locked/re-login-required,
the original uncertain intent remains discoverable, and automatic LOGIN/REFRESH
reissuance is zero. Duplicate LOGIN_1 invokes authentication at most once in total.
Only affirmative fresh local login creates a new exchange attempt under its actual
policy; no cloud login or false rollback is claimed. Cut/evidence unchanged.

## APP-AUTH-015 — Unknown refresh or successor custody never rotates again

Sources: A, Authentication and custody and Lifetime and retirement; X, Ownership,
renewal and uncertainty; P §7. Trace: F-AUTH/F-RECOVERY; OWN-02, REL-10;
Q-SEC-03, Q-DB-06/10, Q-RES-02. Layers: S supporting; D/R/F required; U/A variants.
Profiles: N4/N5.

Actions: From S1, dispatch REFRESH_1 and lose its reply after possible rotation.
Independently receive S2 but make durable successor retention uncertain. Duplicate
the original refresh delivery; restart; offer another original or a new refresh.

Expected: Both variants are locked/re-login-required with zero successor publication.
No automatic second rotation, retry under a new exchange, S1 resurrection or owner
migration occurs. Original REFRESH_1 invokes work at most once. S2's possible
issuance/custody remains unresolved and owned; certainty about S1 does not establish
certainty about S2. Pending business work and original work lineage stay intact.

## APP-AUTH-016 — Stored tokens after restart are revocation material

Sources: A, Authentication and custody; L clause 7; P §8; DV.
Trace: F-AUTH/F-RECOVERY/F-UI; OWN-02, REL-07/09; Q-SEC-09, Q-NAV-06/07,
Q-RES-10. Layers: S supporting; D/R/F required; U/A variants. Profiles: N5.

Actions: Persist valid S1; independently persist pending login/refresh/logout
uncertainty. Terminate/reopen the application and recreate its UI with previous
private routes. Subsequently make an explicit approved connection/login decision.

Expected: Restart begins locked at authentication without even one protected
frame. Stored tokens do not automatically publish a user, issue LOGIN/REFRESH,
restore LAN consent/configuration or reconnect/retarget. Valid revocation material
and unknown intents remain discoverable for qualified cleanup; original records
are not reset. Explicit fresh login must again satisfy all identity/custody gates.
Master-role recovery is separate and does not require a cashier login.

## APP-AUTH-017 — Logout locks locally while authoritative settlement stays truthful

Sources: A, Lifetime and retirement; X, Exchange and Ownership, renewal and
uncertainty; P §8; MA. Trace: F-AUTH/F-RECOVERY/F-CASH/F-PAY; OWN-02, CASH-06,
REL-03; Q-SEC-03/04, Q-NAV-07, Q-DI-02. Layers: S supporting; D/R/F required;
U/A variants. Profiles: N3/N4/N5.

Actions: Logout S1 with LOGOUT_1. Independently hold the revocation transaction,
lose delivery/reply, and complete genuine authoritative revocation. Attempt UI
use immediately after the local logout action; close/reopen while uncertain.

Expected: Local use locks without waiting for the Master. Held/unknown remote
outcomes remain pending revocation intents, not confirmed success or rollback.
Confirmation appears only after the actual transaction settles. Pending intent is
discoverable across restart; known-denied use stays blocked. Master service, cash
custody and protected original work continue independently. No financial replay.

## APP-AUTH-018 — Confirming original revocation does not erase an unknown successor

Sources: A, Lifetime and retirement; X, Ownership, renewal and uncertainty.
Trace: F-AUTH/F-RECOVERY/F-PAY; OWN-02, REL-09/10; Q-SEC-03, Q-DB-10,
Q-RES-02/09. Layers: S supporting; D/R/F required; A variants. Profiles: N4/N5.

Actions: Arrange unknown REFRESH_1 as in APP-AUTH-015, with S2 possibly issued.
Obtain actual authoritative confirmation of S1 revocation (LOGOUT_1 where the
service confirms the original), then close/reopen and inspect the retained intent.

Expected: S1 confirmation is reported only for S1. REFRESH_1/S2 uncertainty remains
discoverable, locked and owned; no empty credential history, blanket logout-success
claim or deletion of successor revocation material occurs. There is no automatic
successor retry/reissue. Resolution of S2 requires a separate genuine outcome;
AA-GAP-04 is not an authorization to invent one. Business cut unchanged.

## APP-AUTH-019 — Loss, local close and unknown native close fence new use

Sources: A, Lifetime and retirement; L clauses 4–7; P §§4.1, 8, 10; AC, native closure.
Trace: F-AUTH/F-RECOVERY/F-CASH/F-PAY; REL-03/07, CASH-06; Q-SEC-01/04,
Q-RES-04/09, Q-DI-02. Layers: S supporting; D/R/F required; U/A/P variants.
Profiles: N3/N5.

Actions: Independently lose transport, deny the original owner, retire the
connection, close the application or request LAN-only close. Hold native/SDK
cleanup with an unknown exact close result. Attempt new sign-in/Current/refresh,
replacement ownership and late endpoint/publication. Observe M1 from independent
still-current D2/EMP_OTHER where M1 remains available.

Expected: Each loss/retirement/close immediately prevents new interactive use.
Owned work and credentials remain retained until actual cleanup settles. Unknown
close keeps replacement denied, never re-closes a consumed handle or claims
closure; late results do not publish. LAN-only close is terminal for that exact
attachment. Local logout/UI disposal/close does not itself stop M1; independent
current D2 remains served while M1 is healthy. No business identities/evidence change.

## APP-AUTH-020 — Authentication-only attachment has zero business authority

Sources: A, Application identity and availability and Authentication and custody;
X, Exchange and Disclosure and acceptance; L clause 6; P §§5, 7; MA.
Trace: F-AUTH/F-ORDER/F-CASH/F-PAY/F-STOCK; OWN-01/03, REL-03, CFG-06;
Q-SEC-01/06/09. Layers: S supporting; D/R required; U/A variants. Profiles: N1/N2.

Actions: Complete genuine auth-only S1 retention/Current. Display its account,
branch and policy. Request sales/customer/order/margin data, payment/finalization
and stock adjustment through UI and direct available request surfaces. Independently
attempt those procedures with only device-exchange authority or a denied login.

Expected: Current/refresh/logout remain real authentication capabilities; unavailable
business capabilities remain explicitly unavailable. Device-only/denied-login
calls have no employee principal. No accepting mock, invented healthy endpoint,
trusted peer, business gateway or journal fills the gap. Private business data is
not disclosed; business commits are zero. The auth-only UI generates no mutator
dispatch; direct adversarial procedure attempts are denied by their real boundary.
All fixed money/stock/entitlement/actor/evidence values remain exactly unchanged.

## APP-AUTH-021 — Current Master revocation wins despite stale Client state

Sources: A, Authentication and custody and Lifetime and retirement; X, Disclosure
and acceptance; P §7; MA. Trace: F-AUTH/F-ORDER/F-UI; CFG-05/06, OWN-02;
Q-SEC-01/03/06/09. Layers: S supporting; D/R/F required; U/A variants.
Profiles: N3/N4/N7.

Actions: While S1 is displayed with an old allow snapshot, miss notifications and
activate P_DENY locally; independently disable EMP_A, revoke S1 or retire DEVICE_D1.
Request Current/refresh and protected operations on any existing genuine protected
business surface. Schedule revocation before output commitment; independently
commit legitimate output first and revoke before fresh adoption/Current.

Expected: Actual Master state governs each new protected exchange/output and
business request, irrespective of UI policy, ACK or previous connection. Revocation
winning before output commitment prevents credential/private-view disclosure.
Earlier committed output is not a remote receipt and is not retrospectively undone;
it cannot bypass the subsequent fresh adoption/Current gate. Known denial clears
private UI and prevents use. No denied business effect or historical-result rewrite.
Central intent without local activation is not silently treated as activated policy.

## APP-AUTH-022 — Cleanup respects mutable-secret ownership and privacy

Sources: A, Authentication and custody; X, Ownership, renewal and uncertainty;
P §§6, 8; OD. Trace: F-AUTH/F-UI/F-RECOVERY; OWN-02; Q-SEC-03/04/08.
Layers: S mutable-buffer checks supporting; D/R required for actual custody/privacy;
U/A variants. Profiles: N4/N5.

Actions: Mark caller-owned password/bearer buffers and distinct application,
decoded-request and response-owned mutable buffers. Independently complete, deny,
abandon before serialization, cancel/retire with a late response and close. Inspect
secret-safe diagnostics/drafts/intents and the UI after ownership has ended.

Expected: Caller-owned mutable bytes remain unchanged. Every ended decoded/request,
response or application-private buffer lifetime releases/clears its owned bytes;
abandoned/never-serialized results are not retained or rendered. Cleared private
UI does not remove encrypted unresolved revocation/business evidence. Passwords
are never durable and tokens occur only in qualified protected custody, never logs
or ordinary exports. No claim of secure erasure of immutable codec/runtime strings;
timing-specific UI input assertions need AA-GAP-03.

## APP-AUTH-023 — API24 OS-isolated software custody is a genuine eligible variant

Sources: AC, API24, AndroidKeyStore and optional-capability bullets; A,
Authentication and custody; P §7. Trace: F-AUTH/F-RECOVERY; OWN-01/02,
REL-07/08; Q-SEC-03/10, Q-DB-02/10. Layers: S evidence classification supporting;
A required; P separate. Profiles: N1/N2, N5.

Extra fixture: AA-F-ANDROID. Actions: On an actual available API24 runtime, explicitly
select OS_ISOLATED and genuinely establish unlocked-user, UID, nonexportable key,
encrypted record and original D1 owner facts using its available software provider.
Run correct/wrong login, APP-AUTH-005, close/reopen and process restart. Compare an
API31+ runtime with the same independently declared requirements.

Expected: Software may satisfy OS isolation; optional newer hardware-identification
facilities are not mandatory for this policy. Correct authentication remains gated
by real durable custody/fresh Current; wrong credentials refuse. Original valid
key/records remain usable after reopen, while restart does not log in automatically.
No hardware/TEE/StrongBox claim, key replacement or weakened ownership check appears.
API24 startup/install alone is not a passing authentication/custody case.

## APP-AUTH-024 — Hardware and StrongBox policies require their actual guarantee

Sources: AC, protection-policy and truthful-evidence bullets; A, Authentication
and custody. Trace: F-AUTH/F-RECOVERY; OWN-02, REL-08; Q-SEC-03/10, Q-DB-10.
Layers: S policy matrix supporting; A/P genuine evidence. Profiles: N1/N2, N5.

Extra fixture: AA-F-ANDROID. Actions: For each policy-evidence matrix row, explicitly
request OS_ISOLATED, SECURE_HARDWARE and STRONGBOX independently. Use only genuinely
available native observations on API24/API31+; do not simulate a positive hardware
claim. Attempt publication with the received credentials in each row.

Expected: Eligibility/refusal matches every declared matrix cell, with all other
custody/Current gates still mandatory. Software never satisfies hardware policy;
generic proved hardware may satisfy SECURE_HARDWARE but never exact StrongBox.
Unavailable exact kind is not TEE/StrongBox evidence. Unproved required guarantees
refuse or remain explicitly unresolved with zero publication, no weaker-policy
substitution or replacement keys. Emulator evidence cannot qualify physical hardware.

## APP-AUTH-025 — Android owner, unlocked-user and anti-rollback boundaries

Sources: AC, UID/unlocked-user/encrypted-record/anti-rollback bullets; A,
Authentication and custody; P §§7–8. Trace: F-AUTH/F-RECOVERY; OWN-01/02,
REL-09/10; Q-DB-02/10, Q-SEC-01/03/04/09. Layers: S supporting; A required;
P separate. Profiles: N5.

Extra fixture: AA-F-ANDROID. Actions: From valid D1 custody, try a different
application/UID, wrong branch/device/original owner, locked user, wrong key,
corrupt/tampered record and replay of an older valid credential record. Reopen the
genuine original owner after each independent attempt.

Expected: Unauthorized boundary access yields no usable secrets or interactive
publication. Locked/unproved protection refuses; corrupt/unavailable/replayed state
does not restore retired tokens or reset history. Original usable state/key/identity
and unresolved evidence are preserved for qualified recovery, with no new key,
accepting storage default or cross-UID/branch custody. Correct unlocked original
access remains subject to fresh Master Current rather than stored-token authority.

## APP-AUTH-026 — Native storage and supported upgrade preserve exact custody

Sources: AC, native file-open/enumeration/closure and restart/upgrade bullets; A,
Lifetime and retirement. Trace: F-AUTH/F-RECOVERY; REL-07/08/10;
Q-DB-02/04/06/10, Q-SEC-03/10, Q-RES-13. Layers: S supporting; A required;
P for actual upgrade/power/lifecycle facts. Profiles: N5.

Extra fixture: AA-F-ANDROID. Actions: Independently open protected custody with a
final-component symlink, changed directory/file identity/ownership, conflicting
lock, invalid/excess directory entries and a closure failure. Observe real native
open flags/identity/locking/enumeration. Separately close/reopen, restart and perform
a supported OS upgrade with the original valid key/record and current required
evidence; repeat with unavailable/unproved upgraded evidence.

Expected: Symlink and invalid identity/lock/name/excess variants refuse without
secret disclosure or state reset. Successful protected opens have atomic
close-on-exec; enumeration remains streaming/bounded and rejects excess rather
than truncating or allocating an unbounded listing. Unknown close remains unproved
and cannot be repeated against a reused handle or authorize replacement. Supported
valid reopen/upgrade uses the same key and records; richer evidence does not invent
original hardware kind. Unproved protection locks/refuses. No automatic login or
business/evidence/identity mutation. Controlled flags cannot establish native facts.

## APP-AUTH-027 — Configured guessing/reset/revocation survives restart

Sources: P §6; X, Exchange; A, Authentication and custody; AC, correct/wrong
credentials and current authorization bullets. Trace: F-AUTH/F-RECOVERY;
OWN-01/02, REL-07; Q-SEC-03, Q-DB-02/10. Layers: S supporting; D/R/F required;
U/A variants. Profiles: N1/N2, N5/N7.

Prerequisite: AA-GAP-02 resolved with an explicitly activated threshold K, window
and reset/expiry behavior. This parameterized variant cannot execute by selecting
an invented default. Use distinct original exchange IDs for distinct guesses.

Actions: Execute the policy's K wrong-credential attempts and its next constrained
attempt; restart within the declared window and try again. Apply a genuinely
authorized local credential reset/account disable/session revocation as independent
variants; try old credentials/tokens and then the newly authorized credentials.

Expected: The exact activated throttling state survives restart and enforces its
recorded attempt/window rules; restart or an endpoint change never resets it.
Old credentials/retired tokens cannot obtain current publication after actual reset/
disable/revocation. Enabled new credentials may authenticate locally through normal
custody/Current gates without central access. No credential plaintext, empty history,
unapproved reset, accepting fallback or business-cut change occurs.

## APP-AUTH-028 — Optional native disposition is explicit and fixed before transfer

Sources: A, Explicit native credential disposition; L clauses 3–4, 6–7; P §§5–7;
O §2. Trace: F-AUTH/F-SETUP/F-RECOVERY; OWN-01/02, REL-03;
Q-SEC-01/03/04, Q-DB-02/10. Layers: S supporting; D/R/F required;
U/A variants. Profiles: N1/N2, N4/N5.

Extra fixture: AA-F-NATIVE-DISPOSITION; start before raw target transfer. Actions:
Independently choose NONE, ENROLL, REOPEN or RECOVER using each choice's eligible
native state. Observe the exact attachment's retained choice before transfer.
Retry the same attempt/choice, then request a conflicting choice. Attempt a choice
only after the original transport-only target has already transferred.

Expected: No choice retains the existing approved transport-only path: no silent
credential enrollment, authentication availability, session or key/history writes.
An explicit choice is retained before raw transfer and remains immutable on retry;
same-choice retry does not create another independent owner/write identity or
replace originals.
Conflicting/late choice cannot retrospectively change that transferred attempt or
enable authentication. An eligible chosen attempt still needs its actual custody,
transport approval and all authentication gates. Chosen custody failure refuses
authentication and raw target transfer for that attempt; it does not stop independent
transport work or M1. Every business/evidence delta remains zero.

## APP-AUTH-029 — ENROLL requires approved pristine native allocation

Sources: A, Explicit native credential disposition and Authentication and custody;
L clauses 3–4; P §§5–7; AC, original identity/protected storage.
Trace: F-AUTH/F-SETUP/F-RECOVERY; OWN-01/02, REL-10;
Q-DB-02/06/10, Q-SEC-01/03/10. Layers: S supporting; D/R/F required;
A/P genuine native variants. Profiles: N1/N2, N5.

Extra fixture: AA-F-NATIVE-DISPOSITION; no baseline REOPEN. Actions: Explicitly
choose ENROLL before raw target transfer with PRISTINE_D1_ALLOCATION and actual
native approval/currentness. Independently repeat on valid existing custody,
UNKNOWN_ARTIFACTS, a merely empty-looking directory or another original's allocation.
Retry after an uncertain creation/close outcome; inspect existing artifacts.

Expected: Only genuinely approved pristine native allocation permits original
enrollment; successful custody still does not publish before APP-AUTH-005 gates.
Existing, uncertain, wrong-original or unproved pristine variants refuse ENROLL,
authentication and target transfer, with zero replacement keys/history or artifact
reset. A failed/uncertain first attempt is never retried as a new pristine owner.
Protected original records and unknown outcome remain preserved; other independent
transport work and the fixed business cut remain unchanged. AA-GAP-06 native proof
cannot be supplied by a controlled empty-store result.

## APP-AUTH-030 — REOPEN and RECOVER preserve existing original history

Sources: A, Explicit native credential disposition and Lifetime and retirement;
P §§7–8; AC, original/encrypted-record/anti-rollback recovery invariants.
Trace: F-AUTH/F-RECOVERY; OWN-02, REL-08/09/10;
Q-DB-02/06/10, Q-SEC-03/04/09, Q-RES-10. Layers: S supporting;
D/R/F required; A/P genuine native variants. Profiles: N1/N2, N5.

Extra fixture: AA-F-NATIVE-DISPOSITION; no inferred choice. Actions: Select REOPEN
before transfer on EXISTING_D1_CUSTODY; independently repeat on missing, corrupt,
wrong-owner and uncertain state. Select RECOVER on PENDING_D1_WRITE with its genuine
original native fence; repeat with missing/wrong/unproved fence, wrong original,
uncertain writer identity or no existing original history. Retry the same retained
RECOVER attempt after its original completion.

Expected: Successful REOPEN uses the original key/history and creates no fresh or
replacement owner. Successful RECOVER settles only the originally fenced pending
write with the same branch/device/key/record/write identity; retry does not create
another independent write. Neither disposition treats missing/unproved originals
as enrollment or creates replacement keys/empty history. Failed custody prevents
authentication/target transfer and preserves records plus pending uncertainty.
Even successful reopen/recovery cannot resurrect stored sessions: interactive use
still needs explicit local authentication and fresh exact Current. No business
resubmit, actor change, cloned device key or removed unresolved evidence.
