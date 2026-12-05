# Frozen cases v1

Source aliases and exact sections are in [source-manifest.json](source-manifest.json).
Fixtures are in [fixtures.json](fixtures.json). All verdicts start **NOT RUN**.
Expected categories below describe observable behavior, not invented API names.
Bind them to the supported stable machine codes and safe projections at execution.
No rejected login issues a session, refresh credential or action approval; no
rejected protected operation changes business versions, stock, cash or business
history.
Non-secret security/lifecycle audit entries are permitted; a rejection must not
produce a successful-login or successful-business event.

## LDEA-01 — later employee on an already admitted device

**Sources:** OPS §1 employee account, §2; ARCH §§5–8; BLUE §§3, 4.1–4.2;
AUTH §Credential-attempt boundary; ADMIT §§Atomic protected effects, Retry,
interruption and recovery.
**Mapping:** T08/T09; OWN-01/02, REL-01 and UX-04/07 local portions;
Q-SEC-03/04, Q-NAV-07, Q-DI-02. **Layer/profiles:** production L2/L3, L4 UI;
N1/N2 and N3/N4 for late callbacks.

1. Establish `F-BASE`: original Master, current D1/D2 admissions and the three
   initial branch accounts. Preserve an incumbent penalty snapshot before adding
   `LATE`; D1's admission predates that account. Obtain its original admission
   definition/event chronology through the actual native owner and protected
   Master; missing observation bindings are LDEA-B01, not copied-row evidence.
2. Through currently delegated local administration, create `LATE` for branch A.
   Before local activation establishes a credential, attempt ordinary login on
   D1. A public profile/directory link alone must not authenticate the employee.
3. Complete supported local activation and any required supported provisioning.
   Establish `LATE/account` and `LATE/device:D1` before reservation; do not repair
   missing state through a login attempt. With no other active `LATE` session,
   submit the runtime-generated correct local credential on D1.
4. Log out/revoke that session, then sign in on D2 after its actor/device bucket
   has been provisioned. Use a new physical-session binding on remote connection.
5. Repeat the scope denial with a branch-B account linked to the same human, and
   with an unadmitted/revoked or mismatched SDK device context.
6. For L4, switch an incumbent's D1 UI to `LATE`, delivering an incumbent late
   response/event after the switch. Retain the original incumbent pending-operation
   evidence through the supported production fixture.

**Exact expected results:** successful logins identify `LATE`'s same stable
branch-A account and the actual origin device, return only current display-safe
profile/permissions, and create one durable session issuance per completed login.
They do not re-admit D1/D2 or rewrite old admission events. The retained original
definition/census still describes the earlier action; later account lifecycle
facts are not rewritten as accounts present at original admission. This chronology
does not prescribe a new provisioning API or event schema. Incumbent accounts,
credentials, policies and retained penalties are unchanged by adding `LATE`.
Profile-only, wrong-branch or invalid-device variants produce no login authority or
private data. Device movement obeys the configured one-session policy, with no
permanent account/device binding. D1 UI removes the incumbent's active tokens,
private display and subscriptions, ignores its late generation, and loads only
`LATE`'s permitted workspace. Protected unresolved evidence retains its incumbent
actor/operation identity and is not resent or relabelled. Cashier logout leaves
the active Master service independent of the UI session.

## LDEA-02 — retained actor and actor/device throttle identities

**Sources:** AUTH §§Credential-attempt boundary, Throttle policy and clocks;
BLUE §4.2; ARCH §§5–6. **Mapping:** T08; Q-SEC-03/04, Q-DB-02.
**Layer/profiles:** production L2/L3 authentication; N1/N2, N4.

Use `F-THROTTLE` after supported later-account activation. The explicit fixture
policy is one free failure, initial delay 1,000 ms, cap 4,000 ms and attempt timeout
5,000 ms. Each row below is a new eligible request whose installed verifier
actually rejects the credential; the previous attempt is fully settled. Elapsed
values use boot B1's suspend-inclusive monotonic clock.

| Failure number on LATE/D1 | Completion elapsed ms | Delay ms | Earliest next eligibility ms |
| ---: | ---: | ---: | ---: |
| 1 | 100000 | 0 | 100000 |
| 2 | 100010 | 1000 | 101010 |
| 3 | 101010 | 2000 | 103010 |
| 4 | 103010 | 4000 | 107010 |
| 5 | 107010 | 4000 | 111010 |

At each positive-delay boundary, attempt at deadline minus 1 ms and at the exact
deadline in separate schedules. After failure 4, try `LATE` on D2 at 103011 ms,
then try the independently eligible `CONTROL` account on D1 through the supported
account/session binding. Fully log out/revoke `CONTROL` and clear its active UI
state before the later `LATE` login; no actor is substituted into `CONTROL`'s
session capability. Duplicate the original failure request without allocating a
new request/attempt capability.

**Exact expected results:** every completed wrong-credential attempt atomically
advances `LATE/account` and `LATE/device:D1` according to the table. The two
dimensions are not two total retained rows: for use on D1/D2 the required distinct
keys are account, device:D1 and device:D2 for this actor and full branch scope.
The D2 attempt is denied by the retained account delay despite a fresh D2 bucket;
it does not obtain a credential guess or advance D2's wrong-credential sequence.
`CONTROL` uses its own account and `CONTROL/device:D1` identities and inherits no
`LATE` penalty. Duplicate delivery cannot create another completed failure or
session. A boundary-minus-1 request obtains no verification/session; the exact
boundary permits one otherwise-valid reservation. After failure 5, a genuine
verified match at 111010 ms clears the enforced failed-attempt delay atomically
with one durable session issuance. The contract does not prescribe the stored
counter representation after that match; the table does not invent it.

## LDEA-03 — later provisioning and changes do not erase penalties

**Sources:** ADMIT §§Entry and authority, Atomic protected effects, Retry,
interruption and recovery; AUTH §§Credential-attempt boundary, Throttle policy
and clocks; ARCH §§6–7; BLUE §§4.1–4.2.
**Mapping:** T08; Q-SEC-01/03, Q-DB-02/03.
**Layer/profiles:** genuine native admission plus production local provisioning,
protected storage and authentication; N1/N2/N7.

Start immediately after `LATE` failure 4 in LDEA-02, with account/D1 deadline
107010 ms and D2's known fresh bucket. All changes finish before that deadline;
do not complete any valid `LATE` match during the changes.

1. Use current delegated administration to provision/activate `LATER2`. Capture
   complete existing throttle inventory before and after the addition.
2. Change `LATE`'s display metadata, activate policy revision 18 with the same
   numeric throttle parameters, and perform supported credential replacement.
   Disable/re-enable the same account only through its supported authorized
   lifecycle; stale central state cannot reactivate an emergency-disabled account.
   The concrete lifecycle binding is LDEA-B01, not an invented enable API.
   No separate throttle-unblock/reset action is authorized in this fixture.
3. Admit fresh D3 through the actual original complete native/SDK ceremony and
   current original Master. The closed branch account census is now exactly
   `ADMIN`, `INCUMBENT`, `CONTROL`, `LATE`, `LATER2`.
4. Attempt `LATE` with its current correct credential on D3 at 103999 ms.

**Exact expected results:** none of those changes replaces the stable `LATE`
actor or clears/reduces its retained account/D1 delay. Both still enforce 107010
ms on B1. Other actors' retained throttle identities/protection survive later
staff provisioning. D3 admission adds exactly five fresh device bucket identities,
one for each enumerated existing branch account, plus the one protected D3
admission and one original `DEVICE_ADMITTED` event. It neither creates another
account bucket nor replaces any existing account/device bucket. `LATE` now has
four required known keys for D1/D2/D3: one account plus three actor/device keys;
the total inventory including any other admitted devices remains unspecified.
D3's fresh device bucket does not override `LATE`'s account penalty, so the early
correct-credential attempt issues no session and does not reset either bucket.
Native admission grants no employee permissions. Later authority withdrawal
preserves completed original admission/history and cannot authorize duplication.

## LDEA-04 — current Master authority at the final boundary

**Sources:** MASTER all bullets; AUTH §Credential-attempt boundary;
ARCH §7; BLUE §§5.2, 6; SDK §Current authority and exact physical lifetime.
**Mapping:** T08/T09; CFG-05/06 local portions, Q-SEC-01/03/06/09.
**Layer/profiles:** production L2/L3 with deterministic transaction barriers;
N1/N2/N3/N4/N7.

Reserve one valid `LATE`/D1 attempt through the supported lifecycle. Allow its
installed verifier to produce a real match, holding completion before the
authoritative transaction. In independent schedules, commit one change first:
account disable, credential replacement, effective-policy revision change,
device revocation, or retirement/replacement of the captured writer lifetime.
Attempt completion with the original capability/context. Repeat with the matching
completion durably winning before the authority change.

Separately authenticate `LATE` normally, then revoke its session or activate a
policy denying the fixture's own-order read/edit. Deliver no notification/ACK.
Issue a direct protected read and command using the existing RPC session and
stale client grants; repeat after disconnect/reconnect and client process restart.
A same-key successor physical connection must obtain its own binding, not inherit
the old callback capability.

**Exact expected results:** change-first schedules invalidate the captured
attempt; a reported old match cannot issue a current session/approval or clear
retained protection. Completion-first schedules preserve exactly the committed
original issuance/audit, then deny subsequent unauthorized use under current
state. Cached grants, supplied role lists, admission evidence, missed notifications
and retained RPC handles do not restore authority. Denied reads reveal no
protected projection; denied edits change no business revision/history. Earlier
committed work and protected unresolved evidence retain their original actors.
The local policy activation boundary governs; an unapplied central intent cannot
be fabricated as either current local authority or a completed revocation.

## LDEA-05 — same-original restart and uncertain attempts

**Sources:** AUTH §§Credential-attempt boundary, Throttle policy and clocks;
ADMIT §Retry, interruption and recovery; SDK §Persistence and recovery;
ARCH §§18.1, 18.5, 19; BLUE §4.2.
**Mapping:** T08/T09; REL-04/07 local portions; Q-SEC-03, Q-DB-03/04/06,
Q-RES-02/10/12. **Layer/profiles:** production L2/L3 plus L5; N1/N2/N4/N5.

After failure 4, stop at elapsed 104010 ms on B1 with 3,000 ms still owed. Kill
and reopen the same Master through its supported recovery trigger, preserving
its original installation, database, keys, admissions and authority epoch. On
the same boot, attempt at 107009 ms and at 107010 ms in separate schedules.
Also present a same-boot rollback timestamp 103009 ms. For a true new boot B2,
advance wall time by a day, start elapsed at 500 ms and attempt immediately.

Apply the following schedules to a supported one-use attempt in fresh fixtures:

| Fault boundary | Exact retained outcome |
| --- | --- |
| Proven rollback before any reservation commit | No reservation, throttle-completion, session or successful-login effects |
| Durable reservation; cancellation/lost response | Retain that one original outstanding/uncertain attempt; no implicit fresh credential guess or unrelated session |
| Proven completion rollback after durable reservation | Retain pre-completion durable state; no partial cleared delay, session/approval or success audit |
| Completion durable, response lost | Retain exactly its original completion and atomic session/approval/audit effects; recovery/repeat cannot issue a duplicate |
| Completion commit indeterminate | Report unresolved/storage-uncertain; no fabricated success or rollback. Recovery settles to the complete committed result or the retained pre-completion state, never a mixed transaction |

**Exact expected results:** same-boot restart retains the 107010 ms gate; 107009
is denied and a current correct verified match at 107010 may complete once.
Rollback timestamps deny. Immediate B2 login is denied without wall-time credit;
the exact later B2 eligibility instant requires LDEA-D04. Reopening never resets
account/device penalties, re-signs/re-admits, renews native expiry or silently adopts
a different SDK identity. A different reconstructed SDK identity is refused before
trusted connection/serving and its owned resources are closed. Expired/interrupted
original attempts are not reusable/free guesses. Restoration of issuance/archive
DATA alone does not resurrect bearer authority; any live use requires supported
credential recovery/re-authentication and current checks. Unknown outcomes remain
unknown until original durable/native settlement actually establishes them.

## LDEA-06 — damaged or absent protection cannot become a new bucket

**Sources:** AUTH §§Credential-attempt boundary, Protected record compatibility,
Verification boundaries and requirements anchors; BLUE §§3, 4.2.
**Mapping:** T08; Q-SEC-03/09, Q-DB-02/06.
**Layer/profiles:** production L2/L3 authentication and SQLite fault bindings; N5.

Take a retained `LATE` penalty fixture. In separate isolated schedules make its
account bucket absent; its D1 bucket absent; either bucket unreadable/corrupt;
or supply stale/wrong-scope/wrong-key protected record evidence. Attempt genuine
local authentication on D1 with the current correct credential.

**Exact expected results:** the login fails closed as unavailable/incompatible,
issues no session/approval and grants no protected read/RPC authority. It does
not create a zero-failure replacement, reset the surviving bucket, delete the
damaged history or use another actor/device bucket. Unaffected account/admission,
credential, session and audit histories remain intact. No missing-state query is
treated as proof that an earlier writer could not still commit.

## LDEA-DATA-01 — inert throttle-coordinate compatibility slice

**Sources:** AUTH §Protected record compatibility. **Mapping:** Q-DB-02,
Q-SEC-07/09. **Layer:** DATA/codec only, independently reported.

With explicitly controlled synthetic key material, encode an allowed protected
`throttle` payload for branch A, `LATE`, dimension `device:D1`, schema/envelope 1
and revision 7. Keep the plaintext within 4,096 bytes. Reopen using the original
coordinates, then substitute actor, dimension (`account` or `device:D2`), scope,
record revision or table wire identity one at a time. Try invalid/empty payloads
and 4,097-byte plaintext through the supported codec boundary.

**Exact expected results:** the original coordinates round-trip the original
payload; substitutions cannot open it. Dimensions and explicit wire identities
remain distinct, without ordinal aliasing. Invalid/empty/over-budget payloads
reject without truncation. This result does not establish native custody, usable
provisioning, throttle enforcement, admission, login, transport or restart; those
require LDEA-01..06's genuine production boundaries.
