# Terminal cleanup cases — expectations v1

All cases are **NOT RUN**, version **FROZEN v1, 1 November 2026**.
Use the common assertions and bindings in `README.md` and the exact baselines in
`fixtures.json`. Each independently reset variant is a distinct execution record.
No application, service, build, native provider or device has been executed by
this specification. Semantic outcomes below do not require an invented public
API enum or internal algorithm.

For shared cases, `LOCAL` means the real production path on a non-device runner:
L2 durable SQLite/auth/recovery and L3 protected same-device adapter, with genuine
supported local RPC where available. L4 is an additional real desktop UI semantic
check where stated. The corresponding native case must separately qualify the
installed platform. Platform role variants retain the same actor/device bindings
captured when their fixtures are provisioned; no existing record is rewritten.

## Shared lifecycle cases

### STC-S01 — Reachable logout ends access and preserves the master

**Layer/variants:** LOCAL + L4/L5; master-hosted cashier UI and admitted client;
N1/N2. **Fixture:** F-STC-AUTH, F-STC-PRIVATE. **Sources:** ARCH §§4, 7–8, 10;
OPS §§2, 4.1; QUALITY Q-SEC-03/04, Q-NAV-07, Q-DI-02; CASH-06, OWN-02, UX-07.

Sign A in, open the fixture private resources and record the one active master
and A's open drawer. Invoke supported logout while the Master is reachable. From
the moment logout is accepted, invoke an A private read, edit and collection
through the old UI context and independently submit A's old access/refresh token.
Observe cleanup and fresh durable session/revocation records.

**Expected:** Local A access is invalid immediately; the old context returns no
protected result or new instruction. Reachable authoritative logout revokes the
current A session and neither old token authorizes further protected work or
renewal. Successful cleanup leaves all fixture private resource counts zero and
A private canary occurrences/protected old frames zero. Master writer count is
one and its device/epoch remain unchanged. A's drawer/cash session remains open
with the exact original custodian and cash amount. Business deltas are zero.
An independently authorized second client still reads/works through that Master.

### STC-S02 — Offline logout is immediate locally and honest remotely

**Layer/variants:** LOCAL + L4/L5; N3 during logout, N1/N2 after reconnect; lost
revocation response N4. **Fixture:** F-STC-AUTH, F-STC-PRIVATE. **Sources:** ARCH
§8, §§18.1/18.5; AUTH-STORAGE credential-attempt boundary; QUALITY Q-SEC-04,
Q-RES-04, Q-NAV-07; OWN-02, REL-03, UX-06.

Partition only A's client before logout; keep the Master and another client
healthy and the provisioned session unexpired. Log out, restart the client using
its durable private storage, and reconnect. Repeat with revocation committed but
its acknowledgement lost. Observe revocation intent and the Master's actual state.

**Expected:** Local A access/private presentation closes immediately and stays
closed after restart. The first partitioned variant reports remote revocation
pending; with delivery prevented and expiry not reached, the Master's original
unrevoked record is retained, not falsely reported revoked. Necessary durable
revocation/recovery intent survives client restart. Reconnect rechecks authority
and resolves that intent; after confirmed revocation both old tokens fail. A lost
acknowledgement remains unresolved until actual authoritative observation resolves
it. No cloud login, automatic new authentication attempt, duplicate business
operation or alternative writer appears. B does not inherit A's private state.

### STC-S03 — Account and authentication-root replacement isolate the next user

**Layer/variants:** LOCAL + L4/L5; N1/N2, delayed old events N4. **Fixture:**
F-STC-AUTH, F-STC-PRIVATE. **Sources:** ARCH §8; OPS §2; BLUEPRINT §§1, 3, 4.2, 6;
QUALITY Q-SEC-04, Q-NAV-06/07/09, Q-DI-02; OWN-01/02/03, UX-06.

With A's private screens, transient cart, cached order, permission snapshot and
subscriptions open, replace the authenticated root or switch account. Request B
login during cleanup and after successful cleanup. Exercise Back, tabs, saved
route restoration and direct A order IDs in B's resulting ordinary UI.

**Expected:** During cleanup no successor B session is installed. After successful
cleanup, B requires genuine local authentication and receives only B's actual
permissions and workspace. A tokens/snapshot/cart/private routes/cursors/results
are absent from that workspace; A protected-frame and private-canary counts are
zero through every transition. B's own order is available; A active-order
list/direct-ID/edit/subscription/cache access is denied with zero mutations.
Historical A operations/cash custody remain attributed to A. Root replacement
does not stop the Master or create a second writer.

### STC-S04 — Concurrent denial callers cannot reopen the terminating context

**Layer/variants:** LOCAL + L4/L5; N1/N2, N4 concurrent delivery; both successful
cleanup and cleanup held/failing. **Fixture:** F-STC-AUTH, F-STC-PRIVATE,
F-STC-LIFECYCLE. **Sources:** ARCH §§7–8; BLUEPRINT §§5.2–5.4, 6; QUALITY §§2, 5,
Q-SEC-04/06, Q-NAV-03/07; OWN-02/03, CFG-06, UX-06.

Use a barrier after terminal invalidation while teardown has not completed.
Release simultaneous callers: A's old UI read/edit/collect; an old private
subscription/cursor request; B's guessed A direct-ID/result request; admitted-only
unauthenticated access; and a successor-login/root request. Give each attempted
business mutation a distinct synthetic operation identity. Repeat with one
required cleanup failure. Keep an unrelated authorized second-client read live.
Old-context calls are checked at the immediate local barrier; independent direct
old-bearer requests are additionally checked after actual Master revocation has
committed. Before that remote boundary, report the actual pending authority
state as in S02 rather than claim instantaneous remote revocation.

**Expected:** Every invalid old-context/protected caller is denied, discloses zero
private A fields and commits zero business effects under every ordering. The
concurrent denied callers do not authenticate one another, install B, refresh A,
clear the terminal state or authorize a writer. The successor stays blocked until
all required cleanup succeeds; no durable successor issuance is created by that
blocked request. Denial responses do not contain A private data or
credential material. Original protected pending records remain intact. The
unrelated authorized client's read succeeds against the unchanged sole Master.

### STC-S05 — Entry removal releases its scope without ending the human session

**Layer/variants:** LOCAL + L4/L5; N1/N2, old disposal delivered late N4.
**Fixture:** F-STC-PRIVATE, F-STC-AUTH. **Sources:** QUALITY Q-NAV-03/09,
Q-DI-02; ARCH §§4, 8; OWN-02, UX-06 (entry-scope boundary only).

Remove/reset one A private entry while retaining another permitted A entry.
Reenter through the supported route, then deliver the old entry's queued response
and registration-disposal event. Establish a new critical-operation leave guard
and invoke Back before completing its required decision.

**Expected:** The removed entry's own coroutines/observers/registrations/resources
end; the retained permitted entry and current A session remain valid. Reentry has
a fresh or correctly authorized restored scope. Old callbacks do not mutate the
new entry or replay its action; disposal of an old registration cannot remove the
new guard. Back follows the new guard once, revealing no protected old frame.
No master stop, drawer transition or business mutation is caused by removal.

### STC-S06 — Scoped cache and media cleanup cannot expose A to B

**Layer/variants:** LOCAL + L4/L5; N1/N2 offline cache reads, N4 late image result;
actual native cache/provider qualification remains STC-D05. **Fixture:**
F-STC-PRIVATE. **Sources:** ARCH §§3.1, 8; BLUEPRINT §§1, 3, 6; QUALITY
Q-SEC-04/06/08, Q-IMG-01/02/03; OWN-02/03, CFG-06.

Load the synthetic private canaries into supported projections/media caches and
load the scoped shared catalog. Complete terminal account/root replacement.
Under B, try offline cached order/media access, old cursor/URL/cache-key reuse,
and another branch/company's catalog. Deliver the old private media result late.

**Expected:** B receives zero A private canaries from memory, disk, projections,
media, errors or late results. The correct shared catalog may remain available
only under its exact organization/company/branch/revision scope. Other scope
catalog entries cannot be reused as B's permitted data. The old private cursor
does not confer authorization. A pending recovery journal is retained protected,
not moved into B's cache. Cleanup/cache failure uses STC-S12 failure expectations;
it never authorizes successor access merely because a UI field was cleared.

### STC-S07 — Successful cleanup releases private resources and keeps shared work

**Layer/variants:** LOCAL + L4/L5; N1/N2, duplicate dispose N4. **Fixture:**
F-STC-PRIVATE, F-STC-AUTH. **Sources:** ARCH §8; QUALITY Q-NAV-09, Q-DI-02,
Q-IMG-02; OWN-02, UX-07.

Open the three fixture private subscriptions, two entry registrations, one
payment UI wait and one private media request through supported production
workflows. Complete terminal cleanup while the separate client's permitted
subscription and application/master service remain active. Repeat teardown
notifications and reenter with a genuinely authenticated next user.

**Expected:** After successful cleanup the counts of each of those A-owned
resource classes are exactly zero. Their ended lifetimes do not reopen after
duplicate disposal/callbacks. The unrelated subscription remains active and the
sole master remains usable. Reentry creates only the new user's intended
resources, without orphan collectors or duplicate actions. Resource release is
observed, not inferred from a cancellation-method call or screen disappearance.

### STC-S08 — Late responses and events cannot publish into a successor

**Layer/variants:** LOCAL + L4/L5; N4 deterministic reordered delivery; N1/N2.
**Fixture:** F-STC-PRIVATE, F-STC-RETAIL, F-STC-REFUND, F-STC-LIFECYCLE.
**Sources:** ARCH §8; BLUEPRINT §§4.2, 5.1–5.3; PHYSICAL public interaction/
recovery; AUTH-STORAGE credential-attempt boundary; QUALITY Q-NAV-03/07,
Q-SEC-04, Q-RES-02; OWN-02, PAY-04, UX-06.

Hold each old A callback class independently: private query, subscription page,
image completion, navigation/approval completion, credential-verification/login
reply, and physical-observation/business-result reply. Accept terminal cleanup;
deliver each callback before cleanup completes, after it completes, and after B
has genuinely logged in. Include duplicate and reversed reply/event order.

**Expected:** No callback installs A credentials/permissions, publishes A private
data, changes B's state/guard, navigates B to A's protected route or grants a new
instruction. Old UI result waits stay ended. A durably accepted original
observation/result may be retained under its original protected identity; that
does not make it visible to B or label B its actor. A canceled/lost login wait
does not prove durable reservation/completion absent and does not authorize an
automatic fresh attempt. Actual retained auth/session state must be observed;
no successful login is fabricated from a late claimed match.

### STC-S09 — Terminal cleanup races with renewal without identity rebinding

**Layer/variants:** LOCAL + L5; N1/N2, N4 lost/reordered refresh reply; LOCAL + L4
for credential installation observation. **Fixture:** F-STC-AUTH, F-STC-RETAIL,
F-STC-LIFECYCLE. **Sources:** RENEW existing API and authority limits; ARCH §§7–8;
BLUEPRINT §4.2; QUALITY Q-SEC-03/04, Q-RES-02, Q-NAV-03/07; OWN-02, PAY-04.

Capture the pending retail operation under A's original session, admit refresh,
and accept logout/root replacement before publication of the refresh reply.
Run known rollback-before-commit, committed-rotation-before-lost-reply and
indeterminate-storage schedules separately. Deliver original/successor replies
in both orders. Inspect actual durable Master issuance/rotation/revocation.

**Expected:** In rollback, no successor issuance exists and original durable
state is retained subject to separately actual revocation. In committed rotation,
both token identities rotate in one transaction to the successor issuance; old
tokens cease authorization, employee/device/branch lineage is unchanged and the
work deadline remains exactly 28,800,000 elapsed milliseconds. No successor token
is installed into a terminated UI. Reachable resolved logout revokes the actual
current issuance; an unobserved/lost/uncertain result is not called renewal or
revocation success. Indeterminate commit stays unresolved until durable recovery
determines its state. No unrelated second work session or automatic new attempt
is inferred. The pending operation keeps the original captured session/actor/
device/evidence and has zero repeated business effects or physical instructions.

### STC-S10 — Current invalidation prevents continuing protected work

**Layer/variants:** LOCAL + L4/L5; N1/N2, lost invalidation event N4, activation N7.
**Fixture:** F-STC-AUTH, F-STC-PRIVATE. **Sources:** ARCH §§7–8; BLUEPRINT §6;
AUTH-STORAGE credential-attempt boundary; QUALITY Q-SEC-03/04/06,
Q-NAV-07, Q-DI-02; OWN-02/03, CFG-05/06.

Separately invalidate the current session through revocation, account disable,
admission revocation or expiry at the provisioned access deadline. Attempt fresh
protected calls without a delivered UI notification; then observe terminal
cleanup. Separately activate removal of A's private-report grants while leaving
unrelated allowed account rights intact.

**Expected:** The Master's current invalidated identity denies new protected
work even if UI hints or notifications are stale. Its terminal human/entry scopes
end and A private state cannot continue publishing. For report-only permission
withdrawal, reads/exports/subscriptions/cached report presentation lose access at
actual atomic local activation; unrelated rights are not invented or erased by
the specification. Pending central intent alone is not activation. Original
already committed effects/attribution and protected unresolved evidence remain.
No denied operation's financial/stock delta exists.

### STC-S11 — Overlapping terminal requests and caller cancellation are safe

**Layer/variants:** LOCAL + L4/L5; N4 overlapping requests, N5 interrupted caller.
**Fixture:** F-STC-AUTH, F-STC-PRIVATE, F-STC-LIFECYCLE. **Sources:** ARCH §8,
§18.1; PHYSICAL public recovery; AUTH-STORAGE cancellation boundary; QUALITY
Q-NAV-03/07/09, Q-DI-02, Q-RES-02; OWN-02, UX-06.

Race logout, root/account replacement and shutdown or revocation while cleanup
is held. Cancel one caller's UI wait; deliver duplicate terminal requests and
simultaneous STC-S04 denial callers. Release each supported cleanup outcome once.

**Expected:** There is one terminal lifecycle for the captured old context,
without competing successors, duplicate private observers or repeated business
execution. Accepted terminal invalidation is not undone by cancellation of a
caller wait. Required cleanup continues to its conclusive or explicitly
unsuccessful result; the canceled wait does not establish completion/rollback.
Every denial caller remains denied. Successful teardown releases each owned
lifetime once; duplicate old disposal cannot affect the next scope. If any
required step fails, STC-S12 applies to the combined result.

### STC-S12 — One cleanup failure does not skip later independent cleanup

**Layer/variants:** LOCAL + L4/L5; N5 supported fault binding; N1/N2 with concurrent
STC-S04 denial callers. **Fixture:** F-STC-PRIVATE, F-STC-LIFECYCLE plus protected
pending operation from F-STC-RETAIL. **Sources:** ARCH §8, §§18.1/18.5; BLUEPRINT
§§3, 4.2; QUALITY Q-DI-02, Q-NAV-07/09, Q-SEC-04, Q-DB-05/06; OWN-02,
REL-10, UX-06; terminal safety acceptance rule.

Run independent variants F01–F07, one for each listed cleanup failure site.
Invalidate A first; make the chosen required cleanup fail. Allow every other
independent safe cleanup operation to return a conclusive success. Then request
B login/root activation or a successor runtime/writer, and deliver old callbacks.
Observe the required cleanup outcomes and retained journal independently.

**Expected:** A local access remains invalid; overall cleanup is unsuccessful,
native close is unconfirmed and successor session/writer authorization is false.
The blocked successor request produces no new durable authentication issuance.
Every later independent safe cleanup operation is actually attempted, even after
the chosen failure; its successful resource lifetime ends. No failing operation
is silently relabeled successful or replaced by a UI disappearance. A failed
resource may remain retained but cannot publish private data or authorize action.
The failure is observable using safe diagnostics/status without secrets. The
original protected operation/evidence is not deleted or retagged. All concurrent
invalid callers are denied with zero business effects. The healthy separate
client and Master continue under their existing authority. No cleanup error
alone grants stop/transfer/replacement authority.

### STC-S13 — A late success signal cannot confirm failed cleanup or close

**Layer/variants:** LOCAL + L4/L5; N4 late/duplicate completion; N5 failure/close
uncertainty. **Fixture:** F-STC-LIFECYCLE, F-STC-PRIVATE. **Sources:** ARCH §8,
§§18.1/18.3/18.5; QUALITY Q-NAV-03/09, Q-DI-02, Q-DB-05; OWN-02, REL-05/06;
terminal safety acceptance rule.

After one required cleanup or close has failed/returned indeterminate, deliver a
late successful unrelated resource callback, old teardown-complete event, stale
runtime-start reply or duplicate close reply. Request a successor while the
failed/unknown obligation remains unresolved. Repeat after another independent
cleanup has subsequently succeeded but the original required failure remains.

**Expected:** Cleanup/close stays unsuccessful/unconfirmed; the successful
independent step does not certify the missing one. No successor session/writer
starts and no held authority/storage ownership is treated as released merely
because close was invoked. A's access stays invalid and all late private
publication is ignored. Resolution requires actual conclusive fulfillment of
each required obligation, not a scalar ID match, timeout or unrelated callback.

### STC-S14 — Explicit cleanup recovery allows one fresh successor only

**Layer/variants:** LOCAL + L4/L5; N1/N2, N4 stale disposal; N5 initial failure.
**Fixture:** F-STC-LIFECYCLE, F-STC-PRIVATE, F-STC-RETAIL. **Sources:** ARCH §8,
§18.1; BLUEPRINT §§4.2, 5.3; QUALITY Q-NAV-03/07/09, Q-DI-02, Q-DB-05;
OWN-02, PAY-04, UX-06.

Begin from STC-S12's retained failed state. Through supported explicit recovery,
resolve the failed required cleanup/close and independently verify all required
release outcomes. Authenticate B locally, then deliver A's old callbacks and old
registration-disposal notification. Repeat the recovery request.

**Expected:** B is admitted only after actual complete cleanup, under one fresh
B session with B permissions. Confirmed native close is reported only if its
required native obligations were actually observed fulfilled. Duplicate recovery
does not start a second successor/writer or delete B's guard/resources. A's
protected operation, historical session and evidence remain unchanged; no
automatic retry or money/stock effect is produced by cleanup recovery. No
unbounded automatic retry loop is required or accepted as evidence.

### STC-S15 — App shutdown reports each close boundary truthfully

**Layer/variants:** LOCAL + L5; N5; client app, embedded master app, and desktop
cashier UI/service separation modeled by their public ownership boundaries.
Native proof remains STC-D01/D04. **Fixture:** F-STC-LIFECYCLE, F-STC-PRIVATE,
F-STC-AUTH. **Sources:** ARCH §§4/4.1, 18.1/18.5, 23; BLUEPRINT §8; QUALITY
Q-DI-02, Q-DB-04/05/06; CASH-06, REL-04/07/10, UX-07.

Request application shutdown. Independently run each close outcome listed in
F-STC-LIFECYCLE: conclusive success, failure before release, reported error after
partial native release, indeterminate outcome, and no completion within the
observation bound. In a failure variant also let later independent safe cleanup
attempts succeed. Request a duplicate shutdown and a successor open concurrently.

**Expected:** Accepted shutdown invalidates the terminating local human context
and denies new work through it. App-owned private resources are released on
success. Only conclusive full cleanup/close reports completed closure; every
other variant reports unsuccessful/unconfirmed closure, permits no successor
session/writer and preserves original pending evidence and unresolved ownership.
Later independent cleanup attempts occur and cannot hide the failed obligation.
Closing only a desktop cashier UI preserves its master service. Shutting down an
embedded runtime safely drains admitted work and makes real service unavailability
visible; it does not retire the appointment, change epoch or automatically
promote another device. Ordinary shutdown does not fabricate the separate
authorized intentional-stop action. Duplicate shutdown never causes competing
writers, duplicate business effects or a false close confirmation.

### STC-S16 — Shutdown at the commit boundary preserves the exact original result

**Layer/variants:** LOCAL + L5; N4/N5; F-STC-LIFECYCLE precommit_shutdown and
postcommit_shutdown. **Fixture:** F-STC-RETAIL. **Sources:** ARCH §§11–12,
18.1/18.5, 19; BLUEPRINT §§5.1–5.3; PHYSICAL public recovery; QUALITY Q-DB-03/04,
Q-RES-02/09; PAY-04, REL-04/10, UX-06.

Preserve A's original synthetic external observation, admit its business record
and initiate app/runtime shutdown at a controlled known precommit or known
postcommit-before-reply boundary. Reopen permitted same-master storage through
the production recovery path and inspect from a fresh connection. Recover only
the exact original operation under actual current authorization.

**Expected:** Known precommit rollback has exactly the fixture
`expected_before_commit_or_rejected` ledger values; original physical evidence
remains retained, not reported reversed/not-performed. Known postcommit has
exactly `expected_committed`: one 300.00 sale/external collection, two stock units
issued once, stock 8/value 320.00, issue cost 80.00, drawer 1,000.00, one receipt,
tax zero for this synthetic fixture, original A actor/session and durable
operation/audit/outbox. Lost reply does not create an additional operation or
charge. Indeterminate commit is separately unresolved until authoritative
recovery identifies the actual state; it is not guessed as either outcome.
Shutdown/close failure does not change a committed result to rollback or admit a
successor writer before ownership/close safety is conclusive.

### STC-S17 — UI exit, deliberate branch stop and master replacement stay distinct

**Layer/variants:** LOCAL + L4/L5; N1/N2, N5 reopen; N6 interrupted role state.
**Fixture:** F-STC-AUTH, F-STC-LIFECYCLE. **Sources:** ARCH §§18.1–18.3,
18.5–18.7, 23; BLUEPRINT §8; QUALITY Q-DB-05, Q-RES-05/06/07; CASH-06,
REL-05/06/07, UX-07.

Attempt branch stop/transfer/recovery with B and an ordinary manager without the
specific delegation; exit/logout the cashier UI separately. Run a genuine
delegated intentional branch stop with safely drained original work. Reopen
separately from active, intentionally stopped, retired, sealed-handover,
pre-seal-interrupted, recovery-required and unavailable-exclusive-owner states.

**Expected:** Unauthorized stop/transfer/recovery is denied with zero role,
epoch or business changes. Cashier logout/window exit alone preserves service.
A genuine intentional stop persists and is shown with authorized start/transfer
options; supervision does not undo it. An ordinary active healthy same-master
reopen retains device/epoch and can resume after local checks without cloud or
cashier login to run the backend. Retired/sealed/recovery-required/ownership-
unavailable states admit zero new writes; a pre-seal interruption follows safe
persisted continuation/abort, not an unapproved replacement. No failed native
close or health timeout appoints a successor. Cash custody and original pending
actors/evidence remain exact. Native OS/platform execution remains STC-D09.

### STC-S18 — Terminal transitions preserve physical observation and liability

**Layer/variants:** LOCAL + L4/L5; logout, account/root replacement and shutdown;
N1/N2, N3/N4 lost reply, N5 restart/failure. **Fixtures:** F-STC-RETAIL,
F-STC-REFUND, F-STC-FOOD. **Sources:** PHYSICAL all business/recovery/invariant
sections; ARCH §§8, 10–12, 18.4–18.5; BLUEPRINT §§3, 4.2, 5.3; QUALITY Q-SEC-04,
Q-RES-02/09; CASH-06/08, KIT-01/02, PAY-04/05/06, OWN-02, UX-06/07.

For each terminal event retain an already displayed original instruction and
report separately confirmed physical performance, explicit not-performed, and
unknown outcome. Hold/drop its business reply. Observe the protected records
after terminal transition/reopen and B login. Also retain the already-prepared
food fixture and the existing accepted-return refund liability.

**Expected:** The original operation/instruction/observation amount, currency,
tender, target, actor, device, interactive presentation and captured historical
session remain identical. B inherits no original instruction, private result or
financial permission. Confirmed physical observation does not by itself imply
financial application; only actual authoritative committed state yields the
fixture committed result. Not-performed and unknown remain distinct from
confirmed performance and neither authorizes an automatic new instruction.
Unknown refund retains due 100.00, actual payout zero, drawer 1,000.00 and the
already accepted return/stock effect exactly once; a committed original reported
refund instead has actual external payout 100.00 and due zero exactly once.
Already prepared food retains bread 8, meat 1,200 g, two tasks, one original
ingredient issue costing 40.00, check 300.00, cash collection 100.00, A drawer
1,100.00, unpaid incident 200.00 and automatic shortage zero. No cleanup or send
retry restores/duplicates that issue. A separately authorized later collection
is its own new operation: B's current drawer gains 200.00, incident becomes zero,
A drawer remains 1,100.00, and new sale/issue counts are zero. This case verifies
terminal retention, not a complete payment/return/kitchen acceptance campaign.

### STC-S19 — Original recovery needs actual current authorization

**Layer/variants:** LOCAL + L4/L5; N1/N2, N4 same-ID retries/concurrent recovery,
N5 reopen; N6 approved authority change only with genuine prequalified recovery.
**Fixture:** F-STC-AUTH, F-STC-RETAIL, F-STC-REFUND. **Sources:** BLUEPRINT
§§4.2, 5.1–5.4, 8; RENEW existing API; PHYSICAL public recovery; ARCH §§8,
18.3–18.4; QUALITY Q-SEC-04/09, Q-RES-02/10; OWN-02, PAY-04, REL-04/09.

After terminal cleanup attempt recovery as B ordinarily, admitted-only identity,
A old bearer, A genuinely reauthenticated with a new current session, and the
explicit scoped supervisor. Repeat the exact original operation and then each
material same-identity change in F-STC-RETAIL. Race two authorized original-result
recoveries; deliver the recovered result into a now-invalidated UI context.

**Expected:** Ordinary B/admitted-only/invalid bearer access is denied without
private disclosure or business mutation. Actual authorized A/supervisor recovery
returns only its permitted original result/projection, preserving A's historical
actor/device/session/custody; supervisor recovery has its own permission/reason/
audit, without becoming original collector. Exact same original content returns
one original outcome with zero additional charge, stock, tax, receipt, task,
cash-ledger or refund effect. Material changed actor/content under that ID is
denied/conflicted with zero effects, never silently forked under another ID.
A permitted new authority routing context is not itself semantic mismatch, but
needs actual approved authority and fresh authorized sessions. Recovery never
revives A's old credentials or republishes into an invalidated UI.

### STC-S20 — Restart retains protected facts without token or throttle reset

**Layer/variants:** LOCAL + L5; N5 clean/failed app close and same-process-family
reopen; N3 client offline; native key/storage proof remains STC-D04/D06.
**Fixture:** F-STC-AUTH, F-STC-RETAIL, F-STC-LIFECYCLE. **Sources:** AUTH-STORAGE
credential-attempt and compatibility boundaries; BLUEPRINT §§3, 4.2, 8; ARCH
§§8, 18.4/18.7, 19; QUALITY Q-DB-02/06/10, Q-SEC-03/04, Q-RES-09/10;
OWN-02, REL-04/09/10.

From each conclusive or unresolved close variant reopen the real durable stores.
Inspect retained revocation/archive/audit and pending original operation facts;
keep the independently provisioned throttle baseline without a new authoritative
attempt. Attempt route/credential resurrection from local restoration. Include
unreadable/corrupt storage refusal at the supported public boundary.

**Expected:** The human UI begins at authentication, not a protected old frame or
bearer credential revived from an archive/recovery fact. Protected original
records/relationships and unresolved outcomes survive compatible reopen; corrupt
or unreadable storage fails closed without resetting accounts, throttle, history
or backlog. With no new authoritative attempt, both failed-attempt dimensions
remain 3 and their retained delay is not reset or credited elapsed wall time from
a new boot. These checks do not assert that copying encrypted records qualifies
the OS key provider. Unresolved close/ownership still blocks successor writer/
session activation until actual recovery satisfies its obligations.

### STC-S21 — Repeated teardown and stale work stay bounded

**Layer/variants:** LOCAL + L4/L5; N4 deterministic stress, N1/N2. **Fixture:**
F-STC-PRIVATE, F-STC-LIFECYCLE. **Sources:** QUALITY Q-NAV-03/09, Q-DI-02,
Q-IMG-02, Q-PERF-06; ARCH §8; OWN-02, UX-06.

Run 100 independently completed A/B terminal cycles, each opening and releasing
the fixture's private resources. Submit 100,000 stale callback/navigation/action
attempts belonging to ended contexts in a saved deterministic schedule. Include
duplicate terminal signals and old registration disposal after fresh reentry.

**Expected:** After every completed cycle all fixture private resource counts
return to zero and only intended current resources remain. Maximum simultaneous
master writers is one; protected old-context frames, old business reexecutions
and private A values in B ordinary UI are zero. Queue/history/resource retention
does not grow with stale submissions or completed cycles beyond its documented
bounded live-state allowance. Measure actual retained resources; a single heap
sample or mocked disposal count is insufficient. This shared check supplies no
physical iOS/native-memory qualification.

### STC-S22 — Branch/company and local/central roots separate private authority

**Layer/variants:** LOCAL + L4/L5; N1/N2, N4 old response; only local scope and
unauthenticated central-root boundary are exercised. **Fixture:** F-STC-AUTH,
F-STC-PRIVATE. **Sources:** ARCH §§3.1, 4, 8; BLUEPRINT §§1, 3; QUALITY
Q-SEC-04/09, Q-NAV-06/07; OWN-01/02, CFG-06; DIR central hold.

Leave A's local branch root for another branch/company or the unauthenticated
central-administration root through supported context selection. Deliver A's old
private result, cached route and cursor; return to local branch operation. Do not
start a central service or perform central authentication/verification.

**Expected:** The previous private subscriptions/screen/cache state are
invalidated before successor private access; root isolation survives late data.
Directory linkage, organization membership, device admission, a cached permission
hint or central-root selection grants no branch checkout authority. Returning to
branch operation requires its actual separate authorized local identity; another
branch requires its separate enabled branch account. No cross-company/branch
catalog/private reuse or business mutation is caused by switching roots. The
held central login/publication journey remains central-deferred, not PASS.

## Native and device execution cases

These cases retain the shared outcomes and add their real platform boundaries.
They may be separately deferred under DEVICE-DIR, with actual NOT RUN/BLOCKED/
FAIL/PASS records. Each needs the actual supported minimum OS, package,
architecture, device/provider and role; those facts are presently unqualified in
this design. Physical iPhone and iPad need independent records.

### STC-D01 — Packaged Windows and macOS cashier-window shutdown

**Layer/platform/profile:** L4/L6; separate Windows and macOS installed package/
supervised service runs; N1/N2, N5 close/reopen. **Fixture:** F-STC-AUTH,
F-STC-PRIVATE, F-STC-RETAIL. **Sources:** ARCH §§4, 18.1/18.5, 23; QUALITY §14,
Q-DB-05, Q-DI-02; CASH-06, OWN-02, REL-04, UX-07.

Log A out and close the actual cashier window while another admitted client
uses the supervised Master. Reopen the cashier UI; separately request the
authorized branch-service stop. **Expected:** Window/logout cleanup satisfies
STC-S01/S03/S07; the qualified master process remains live with its original
device/epoch, accepted operations and cash custody. UI reopening starts at
authentication with no private flash. The deliberate service stop instead drains,
persists intentional stop and truthfully disconnects clients. Packaged native
loading/OS-local authentication/service ownership must actually work on each OS;
one desktop build cannot pass the other profile.

### STC-D02 — Android hosting logout and real service lifecycle

**Layer/platform/profile:** L4/L6; actual supported phone and tablet/OS/OEM
profiles; N1/N2, N3/N5 background, manual lock, swipe-away, force-stop/reopen.
**Fixture:** F-STC-AUTH, F-STC-PRIVATE, F-STC-RETAIL. **Sources:** ARCH §§4.1,
18.1/18.5, 23; QUALITY §14, Q-DI-02, Q-SEC-08; REL-07, UX-04/07.

Activate a real Android Master, observe its operating notice, role/health,
foreground service/notification and foreground idle prevention. Log A out while
another client observes service, then exercise each real OS event independently.
**Expected:** Logout clears A private scopes without deliberately stopping the
Master. Service continuity is reported only when actually observed under that
OS/OEM restriction; unavailability is visible, original operations retained and
no client/standby promoted. Reopen recovers only the still-active permitted role,
same device/epoch, after local checks, without cloud or cashier login to run it.
Hosting-awake policy applies only while hosting and is released on role stop/
retirement. Force-stop is not falsely called an explicit authorized retirement.

### STC-D03 — Physical iPhone and iPad active-app hosting boundaries

**Layer/platform/profile:** L4/L6; separately named physical iPhone and iPad,
actual minimum/current iOS/iPadOS; N1/N2, N3/N5 lock/background/termination/reopen.
**Fixture:** F-STC-AUTH, F-STC-PRIVATE, F-STC-RETAIL. **Sources:** ARCH §§4.1,
18.1/18.5, 23; QUALITY §§4.3, 14, Q-DI-02; REL-07, UX-04/07.

Activate the actual in-app Master and observe notice, role health and active-app
idle prevention. Log A out while the app remains active; separately switch apps,
manually lock, terminate and reopen. **Expected:** Active-app cashier logout has
the shared cleanup/isolation result while the backend continues. Real suspension/
termination interrupts hosting as the OS actually imposes; clients show actual
disconnected/recovering state and retain original work, without promotion.
Reopen resumes only a still-active unrestricted same-device role, with original
epoch, after local recovery/ownership/role checks. No background keep-alive or
automatic OS relaunch is fabricated. iPhone evidence does not pass iPad.

### STC-D04 — Actual native close failure and exclusive ownership

**Layer/platform/profile:** L2/L3/L6; every shipped native provider/OS profile;
N5 supported native failure, N6 only prequalified role workflow. **Fixture:**
F-STC-LIFECYCLE, F-STC-RETAIL. **Sources:** ARCH §§18.1/18.3/18.5/18.7; BLUEPRINT
§8; QUALITY Q-DB-04/05/06, Q-RES-05/07; REL-05/06/10; terminal safety rule.

Using a real qualified native fault/observation environment, repeat STC-S12/S15
against actual installed close/storage/transport resources. While a required
close fails, partially releases or remains unknown, request a successor session
and launch/open a competing writer under supported application controls. Allow
later independent safe cleanup attempts. **Expected:** Old interactive access
stays invalid, failed close is not confirmed and no successor session/writer is
authorized. Later independent cleanup is attempted without certifying the missing
close. Sole-writer/authority safety and original durable results/evidence persist.
Close confirmation requires actual native release observations and complete
cleanup, not a mocked close call or disconnected socket. An unavailable safe
native fault binding is BLOCKED; shared injected failure is not native evidence.

### STC-D05 — Native secrets, private media and OS privacy surfaces

**Layer/platform/profile:** L4/L6; each actual platform secret/media provider and
installed app; N1/N2, N4 late media, N5 cleanup failure. **Fixture:** F-STC-PRIVATE,
F-STC-AUTH. **Sources:** AUTH-STORAGE protected-record compatibility; BLUEPRINT
§3; QUALITY Q-SEC-04/08/10, Q-IMG-01/03; OWN-02, CFG-06/07.

Repeat terminal user switching and supported native cleanup faults. Inspect
active UI, app switcher, permitted screenshot surface, notifications/lock screen,
copied data, diagnostics and real private memory/disk media access using only
synthetic canaries and safe secret-presence observations. **Expected:** Zero A
private canaries/unauthorized customer or margin fields appear to B or public
surfaces; no bearer/password/verifier enters diagnostics/exports. Native active
secret removal and scoped media cleanup are actually observed. If removal fails,
access is invalid, closure unconfirmed and successor admission blocked as S12;
the protected journal remains retained. No platform crypto/device-custody claim
is inferred solely from ciphertext or JVM storage tests.

### STC-D06 — Real process/OS shutdown and durable original-operation recovery

**Layer/platform/profile:** L2/L3/L4/L6; every required Master OS/device/driver;
N1/N2, N4/N5 actual process kill, OS shutdown and power interruption separately.
**Fixture:** F-STC-RETAIL, F-STC-REFUND, F-STC-LIFECYCLE. **Sources:** ARCH
§§18.1/18.4/18.5, 19; BLUEPRINT §8; PHYSICAL public recovery; QUALITY
Q-DB-03/04/06/10, Q-RES-02/09/10; PAY-04, REL-04/09/10, UX-06.

Execute the actual native equivalents of S16/S18/S20 at documented commit
boundaries with synthetic physical observations; perform supported reopen and
fresh-authorized recovery. **Expected:** Known rollback/commit/unknown outcomes
retain the exact frozen ledger values and original evidence, no repeated charge/
refund/issue and no token resurrection. Actual filesystem/flush/device limitations
are recorded; process-kill evidence alone does not prove power-loss durability.
No successor writer starts before recovery and exclusive ownership checks.
If a shutdown prevented clean drain, the result remains a recovery observation,
not a fabricated successful native close. No real bank transaction is initiated.

### STC-D07 — Installed navigation/OS callbacks never flash the old private root

**Layer/platform/profile:** L4/L6; all installed clients, physical iPhone/iPad
separately; Arabic RTL/English LTR; N4 stale callbacks, N5 background/detach.
**Fixture:** F-STC-PRIVATE, F-STC-LIFECYCLE. **Sources:** QUALITY Q-NAV-03/04/05/
06/07/09/10, Q-DI-02; ARCH §8; OWN-02, UX-06.

Run S03/S05/S08 during supported Android Back/predictive Back, iOS Back/swipe,
Desktop Escape/Back, toolbar and programmatic completion. Include cold/process
recreation, gesture cancellation and background/lock/detach during transition.
**Expected:** All methods yield the same permitted terminal/guard result once,
zero old protected frames and no stale action replay or new-user private-state
mutation. Cold restoration starts at authentication and validates any route-only
quarantine after actual login; invalid/unauthorized/interrupted restoration fails
closed. Old disposal cannot remove the new guard. Native gesture/rendering proof
requires actual platform execution; common state tests alone do not pass it.

### STC-D08 — Actual local communication retains terminal isolation offline

**Layer/platform/profile:** L3/L4/L6; required admitted client/Master platforms;
one-device protected adapter and separate-device genuine P2pKit LAN; N1/N2,
N3/N4 reconnect/lost reply. **Fixture:** F-STC-AUTH, F-STC-RETAIL, F-STC-PRIVATE.
**Sources:** ARCH §§4, 7–8, 18.5; QUALITY §§4.3, 14, Q-SEC-02/04, Q-RES-04;
OWN-02, REL-01/03/04, UX-06/07.

Repeat S01/S02/S03/S19 over the actual installed local transport with WAN blocked
and no standby. After account switch/reconnect, recover only permitted original
work and perform a separate authorized local operation. **Expected:** Current
auth/private isolation and exact-original recovery hold over the real boundary;
no cloud lease/login/provider or hidden public relay is required for provisioned
LAN operation. One-device service uses its protected local adapter. A partition
cannot confer client financial finalization/replacement authority. Original
platform-pair campaign obligations remain; one successful pair does not pass all.

### STC-D09 — Native reopen respects stop, retirement and interrupted handover

**Layer/platform/profile:** L2/L3/L4/L6; each required Master platform; N1/N2,
N5/N6; controlled prequalified local lifecycle/recovery states only. **Fixture:**
F-STC-AUTH, F-STC-LIFECYCLE, F-STC-RETAIL. **Sources:** ARCH §§4.1, 18.1/18.3/
18.5/18.7, 19; BLUEPRINT §8; QUALITY Q-DB-05/10, Q-RES-05/07/10;
REL-05/06/07/09.

After actual shutdown/termination reopen each frozen role-state variant from S17,
including intentional stop, retired/sealed authority and storage/exclusive-owner
failure. **Expected:** Only still-active healthy locally authorized same-master
state resumes, with its original device/epoch and fresh human authentication as
required. Intentional stop is respected; retired/sealed/recovery-required/
ownership-unavailable states write nothing. Handover resumes or safely aborts
only under its actual persisted authorized stage. A native close failure,
heartbeat loss, discovery or copied database never authorizes a new writer.
Historical pending facts survive and old bearer/device keys are not cloned into
valid successor identities. Full hardware retirement/restore rehearsal remains
separate from these reopen observations.

## Coverage and residual obligations

The original scenario references above are a crosswalk for terminal boundaries,
not replacement scenario rows. CASH-06 keeps physical cash custody; OWN-02/03
retain private state/access and original attribution; PAY-04/UX-06 retain unknown
physical evidence and exact retry; UX-07 preserves backend independence; REL-04/
07/10 keep restart/lifecycle/durability; REL-05/06/09 keep single authority and
nonresurrection. CFG-05/06/07 retain current access and privacy obligations. All
applicable original layers, role combinations and failure profiles still apply.

The pending device campaign must retain these exact steps/expectations, real
minimum OS/provider/device prerequisites and actual implementation/revision links
before results are recorded. Missing production lifecycle/observation/fault
bindings or failing shared integration remain implementation work; they are not
deferred device success. Central-only journeys, complete feature business
campaigns, signing/distribution/fiscal/real peripheral and owner acceptance are
outside this terminal specification and remain explicitly unverified here.
