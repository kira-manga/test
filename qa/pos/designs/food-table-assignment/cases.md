# FTA-v1 cases

All 40 cases and their variants are frozen and NOT RUN. Fixture aliases resolve
to the exact IDs and state in [fixtures.json](fixtures.json). Source references,
C0/R0, platform roles, profiles and binding gaps are defined in [README.md](README.md).
Each case requires its stated real boundary; an unbound path cannot be counted PASS.

## FTA-001 — Protected observation is read-only

Requirements: TA-OBS, FD-READ, BLUE-6, OP-2; OWN-03; Q-SEC-06, Q-NAV-06.
Layer: L2/L3, then L4. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N1/N2/N3.
Fixture: F-UNASSIGNED and F-ASSIGNED, independent variants.

Read the owner's existing check/binding; browse floors, tables and direct table
detail; refresh, open the assignment form and restore navigation. Unassigned is
reported only for F-UNASSIGNED's genuine absent binding. F-ASSIGNED reports the
actual table A/binding revision 1. Definition selection retains its ID/revision
and the exact parent from that read cut. No action here creates an operation or
binding, updates a revision, exposes another owner's bill, or alters C0. A
directory row's configured/active status makes no free/occupied assertion.

## FTA-002 — First explicit assignment

Requirements: TA-OBS/ELIG/DEST/EXPECT/REV/CONS, OP-5/6, T15; KIT-01/02, OWN-03.
Layer: L2/L3; application variant L4. Platforms: ALL-MASTER/ALL-CLIENT.
Profiles: N0/N1/N2/N4. Fixture: F-UNASSIGNED, restaurant and café variants.

Owner A explicitly submits OP-FTA-002 for order storage 12, destination floor
main/storage 3, table A/storage 7, with no binding expectation. One typed binding
to table A/floor main is committed at revision 1. The food order remains storage
12 and exactly C0. Reopen storage and the protected check read: the same binding
and original result are present. No new check is created.

## FTA-003 — Move to a different table on the same floor

Requirements: TA-EXPECT/DEST/REV/CONS, BLUE-4, T15; KIT-01/02, OWN-03.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N1/N2/N4.
Fixture: F-ASSIGNED.

Submit OP-FTA-003 for order 12/binding 1, floor main 3/table C 13. The association
becomes table C/floor main revision 2. Original table A remains a definition and
the old binding's actual producer/source remains immutable. Order storage stays
12. C0, including bread 8, meat 1,200 g, payable 37,620 and collected 10,000,
remains exact. Moving does not create an ownership offer or kitchen job.

## FTA-004 — Move across active floors; financial/preparation variants

Requirements: TA-ELIG/DEST/REV/CONS, OP-5/6, BLUE-4; KIT-01/02/09, TAX-03, PRC-01.
Layer: L2/L3, then L4. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N1/N2/N4.
Fixtures: F-ASSIGNED; separately F-PAID-UNSENT, F-UNCERTAIN-COLLECTION and
F-CATALOG-CHANGED, each with the same source binding 1.

Submit OP-FTA-004 for order 12/binding 1, floor upper 5/table B 11. Binding becomes
table B/floor upper revision 2; food order storage remains 12. Primary payable is
37,620, collected 10,000, remaining 27,620; collector drawer 110,000 and owner
drawer 50,000 remain. Paid-unsent retains collected 37,620/remaining 0, drawer
137,620, bread/meat/tea on-hand 10/1,500 g/10, reserved 2/300 g/1 and available
8/1,200 g/9, with no tasks/issues. Uncertain collection retains the original
pending external attempt of exactly 27,620; confirmed collection remains 10,000
and no new payment is instructed.
Changed current prices/recipe retain the old 10,000 net/1,400 tax per portion and
original 150 g meat allocation per burger. All variants satisfy their exact C0.

## FTA-005 — Move off a legitimately retired source

Requirements: TA-DEST/REV/CONS/REC, FD-CONFIG, BLUE-4; KIT-02, OWN-03.
Layer: L2/L3/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4/N7.
Fixture: F-RETIRED-SOURCE.

Establish the binding's actual original producer while source table/floor were
active, then retire table before floor through the legitimate configuration
commands. Source is now table retired storage 4/floor retired storage 2, inactive;
binding is still revision 1. Submit OP-FTA-005 with the valid destination upper
5/B 11, order 12/binding 1. It commits binding B/upper revision 2. Source
retirement is not a refusal or an automatic rollback. The retired definitions and
original producer/source survive; C0 is unchanged.

## FTA-006 — A distinct same-destination command advances only the binding

Requirements: TA-REV/CONS, BLUE-5; KIT-02, PRC-01; Q-RES-02, Q-DB-03.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4.
Fixture: F-ASSIGNED.

Submit new OP-FTA-006 for order 12/binding 1, main 3/A 7. Destination is already
the source. It succeeds with binding A/main revision 2, while food order storage
is still 12 and C0 is unchanged. This is an explicit different command. Exact
retry of this operation returns revision 2, not 3; it does not replay preparation.

## FTA-007 — A configured table is not exclusive or another order's grant

Requirements: TA-DEST/CONS, FD-READ, OP-2, BLUE-4; OWN-03; Q-UX-07, Q-DB-03.
Layer: L2/L3, then L4. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4.
Fixture: F-SHARED-TABLE.

Another owner's independent check is already bound to B at revision 1. Owner A
moves their own check from A/1 to upper 5/B 11 with OP-FTA-007. Own binding becomes
B/2. The other check and its binding 1 remain unchanged; no occupancy-capacity
refusal is invented. Directory selection reveals no other check/owner/payment
data. A direct read/edit of the other owner's check still refuses ordinary access.
C0 and the other check's frozen quantities/amounts remain exact.

## FTA-008 — Legacy labels and seat notes do not create association authority

Requirements: TA-OBS/CONS, FD-READ, OP-2; OWN-03; Q-NAV-06, Q-SEC-06.
Layer: L2/L3/L4. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N1/N4.
Fixture: F-LEGACY-LABEL.

The service reference is exactly “Table 07”; matching table names also exist in
another branch. Seat notes include frozen surrounding spaces and Arabic/English.
Read, refresh and reopen: the actual typed binding is absent. No label lookup or
seat note manufactures a managed binding. Explicit OP-FTA-008 selects main 3/A 7
and commits revision 1; the original service reference/seat notes and C0 stay
byte-for-byte/literal-value equivalent. Renaming/rendering never redirects the ID.

## FTA-009 — Eligibility cannot create or repurpose a check

Requirements: TA-ELIG/OBS/CONS, OP-5/6, BLUE-5; OWN-03; Q-SEC-07.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4.
Fixtures: F-INELIGIBLE variants: TAKEAWAY, DELIVERY, work-closed, handoff-pending,
existing non-food retail check and genuinely missing order.

Submit each variant's OP-FTA-009 against a genuine active main 3/A 7. Every
command refuses with R0. Existing orders/owner/handoff/financial/preparation state
remain unchanged; missing order remains missing. No new DINE_IN check, channel
conversion, closure reversal or implicit handoff is created.

## FTA-010 — Unknown and wrong-kind destination IDs refuse

Requirements: TA-DEST/EXPECT, FD-CONFIG, BLUE-5; OWN-03; Q-SEC-07.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4.
Fixture: F-ASSIGNED.

Submit independent OP-FTA-010 variants with missing table, missing floor, floor
main used as table ID, or the legacy name used instead of a definition ID. None
is real destination proof. R0 leaves binding A/1 and order storage 12; no
definition/order is created or redirected to an example row. Refusal details are
safe; exact wire/error codes remain U-API/U-ERROR.

## FTA-011 — Real IDs must have the exact selected parent

Requirements: TA-DEST/EXPECT, FD-CONFIG/READ, BLUE-5; OWN-03; Q-DB-03.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4.
Fixture: F-ASSIGNED.

Select real B/11 with main/3 instead of its upper/5, then independently C/13 with
upper/5 instead of main/3. Both commands refuse R0; binding A/1 and order 12 stay.
The handler cannot infer/correct a different parent and commit under the supplied
operation. Protected table detail's exact current parent is the observation source.

## FTA-012 — Disabled destinations and forged active hints refuse

Requirements: TA-DEST, FD-CONFIG, MASTER; OWN-03; Q-SEC-07, Q-DB-03.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4/N7.
Fixture: F-ASSIGNED with destination disabled table/main active floor; separately
retired table/retired floor.

Submit OP-FTA-012 using the exact frozen IDs/revisions. Authoritative table active
is false; in the retired-floor variant both are false. R0 leaves A/1 and C0. A
stale Client projection or supplied “active” hint cannot override definitions.
Disabled definitions remain configuration, not eligible/free destinations. No
invalid active-child/inactive-parent configuration is treated as a valid fixture.

## FTA-013 — Branch, company and organization boundaries

Requirements: TA-DEST/OBS, MASTER, OP-2, BLUE-5; OWN-01, TAX-07; Q-SEC-01/09.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4/N7.
Fixture: F-SCOPE.

Try real active table/floor from the other restaurant branch, the café company,
and the unrelated organization. Try a branch-A account with a branch-B routing
hint and the same human's separate branch-B account against the branch-A check.
Every direct mutation refuses R0 with no foreign detail/owner disclosure. The
branch-A binding remains A/1 and food order 12; no grant/custody crosses scope.

## FTA-014 — Current owner required despite directory/admin grants

Requirements: TA-OBS, MASTER, OP-2, BLUE-4/6; OWN-03; Q-SEC-06.
Layer: L2/L3; L4 stale cached-page variant. Platforms: ALL-MASTER/ALL-CLIENT.
Profiles: N0/N4/N7. Fixture: F-ASSIGNED, other employee B is not current owner.

Give B current ORDER_EDIT/PERFORM, FLOOR_READ/PERFORM and FLOOR_CONFIGURE/ADMINISTER
but no ownership transition. Direct assignment, check/binding direct reads,
subscriptions and stale cached ordinary editor access to A's check refuse or
retire protected presentation. Mutation is R0: owner A, original creator and
collector P are unchanged, binding A/1/order 12 remain. Directory grants cannot
expose the check or authorize a handoff.

## FTA-015 — Current ORDER_EDIT/PERFORM is an independent requirement

Requirements: TA-OBS, MASTER, POLICY; OWN-03; Q-SEC-06.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N7.
Fixture: F-ASSIGNED, current owner A.

Independently remove ORDER_EDIT, deny PERFORM, supply only FLOOR_READ, supply only
FLOOR_CONFIGURE/ADMINISTER, and use an unknown/missing grant. Each direct assignment
refuses R0. A Client “allowed” flag, menu visibility or older policy version does
not supply authority. A/1, order 12 and C0 remain. No permission is supplied by default.

## FTA-016 — Identity/admission/session state is checked on the Master

Requirements: TA-OBS, MASTER, OP-2, BLUE-5; OWN-01/03; Q-SEC-01/03/06.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4/N7.
Fixture: F-AUTH variants: no authenticated employee, admitted-only connection,
unadmitted/retired device, expired/revoked session, disabled account and limited KDS role.

Use the otherwise valid OP-FTA-016 command with Client fields claiming owner A and
permission. Current trusted state wins. Every invalid variant refuses R0, with
safe reauthentication/access guidance and no private record/credential leak.
Neither device admission alone nor a kitchen projection grants ordinary check editing.

## FTA-017 — Stale grants after disconnected revocation never authorize fresh work

Requirements: TA-OBS, MASTER, POLICY, OP-2; OWN-03; Q-SEC-03/06, Q-RES-04.
Layer: L2/L3/L5, then L4. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N3/N4/N7.
Fixture: F-ASSIGNED/F-AUTH.

Activate ORDER_EDIT denial, session revocation, account disable or device retirement
before the mutation. Cover an existing RPC session, missed notification, Client
disconnected during change, reconnect and restart retaining stale UI/token state.
Submit fresh OP-FTA-017 with previously captured observations. Every variant
refuses R0 on the Master; A/1/order 12 remain. Known unauthorized UI clears its
private state, but enforcement is proven by the direct request too.

## FTA-018 — In-progress authorization and commit serialize with revocation

Requirements: TA-OBS/REC, MASTER, POLICY; OWN-03; Q-RES-01, Q-SEC-06, Q-DB-03.
Layer: L2/L3/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N4/N7.
Fixture: F-ASSIGNED. Coordinate real barriers, not sleep timing.

OP-FTA-018 moves order 12/binding 1 to upper 5/B 11. In schedule R-FIRST, activated
revocation wins before authoritative commit: refusal/R0, A/1. In C-FIRST, durable
commit wins before revocation: original success B/2 remains and is not undone.
After revocation fresh commands refuse. Only an authorized original-result route
may recover C-FIRST's exact result; it supplies no current permission for new work.
Both schedules preserve C0 and original actor A.

## FTA-019 — Pending/accepted handoff defeats stale assignment authority

Requirements: TA-OBS/ELIG/REC, MASTER, OP-2; OWN-03/04; Q-RES-01, Q-SEC-06.
Layer: L2/L3/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N4/N7.
Fixture: F-ASSIGNED with legitimate separately qualified ownership transition.

Start handoff before assignment commit: even while A remains owner, pending
handoff causes refusal. In the accepted-before-commit variant B is actual owner;
A's stale assignment refuses. Also use a fresh observed order revision with A's
stale owner claim so owner checking is not inferred solely from a version conflict.
Preserve the legitimate new owner/handoff and its actual order revision; assignment
does not undo it. Binding stays A/1, no further ownership change occurs, and
historical creator/collector/preparation actors and financial values are unchanged.

## FTA-020 — Every revision expectation is exact, including genuine absence

Requirements: TA-EXPECT/REV/CONS, BLUE-5; OWN-03; Q-RES-01, Q-DB-03.
Layer: L2/L3. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N0/N4.
Fixtures: F-ASSIGNED and F-UNASSIGNED, independent variants.

For actual order 12 submit order expectation 11. For actual binding 1 submit
expectation 2 or no binding expectation. For genuinely absent binding submit
expectation 1. Each refuses R0; an existing binding remains A/1 and absence remains
absence. A legitimate independent order edit advancing actual storage to 13 also
defeats an old expectation 12; preserve that edit/revision 13. The gateway cannot
silently fetch and substitute a new expectation.

## FTA-021 — Concurrent moves cannot both replace the same binding revision

Requirements: TA-EXPECT/REV/CONS, BLUE-5; OWN-03; Q-RES-01, Q-DB-03.
Layer: L2/L3/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profile: N4.
Fixture: F-ASSIGNED; two legitimate same-owner sessions only if expressly provisioned.

Submit OP-FTA-021-B to upper 5/B 11 and OP-FTA-021-C to main 3/C 13, both order
12/binding 1. Force B-FIRST: B succeeds at revision 2; C refuses without replacing
B. Force C-FIRST: C succeeds at 2; B refuses without replacing C. A simultaneous
schedule must equal exactly one of these serial outcomes. Food order storage
stays 12 in both: association CAS, not an order rewrite, prevents the lost update.
Retry winner returns its original 2; retry loser cannot refresh itself into revision 3.

## FTA-022 — Stale destination observation requires explicit fresh selection

Requirements: TA-EXPECT/DEST, FD-READ/CONFIG; OWN-03; Q-RES-01, Q-DB-03.
Layer: L2/L3/L5, then L4. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N4/N7.
Fixture: F-ASSIGNED.

Capture upper 5/B 11. In separate schedules legitimately change active B to
storage 12 (name/layout change), or active upper to storage 6. OP-FTA-022 using old
5/11 refuses R0, A/1/order 12. A late old read cannot overwrite the refreshed
selection. Explicitly read current versions and submit new OP-FTA-022-FRESH:
table-change variant upper 5/B 12; floor-change variant upper 6/B 11. It succeeds
B/2 with C0. Original rejected operation/input/result remains original.

## FTA-023 — Destination retirement races have a durable serial outcome

Requirements: TA-DEST/EXPECT/CONS/REC, FD-CONFIG; OWN-03; Q-RES-01, Q-DB-03.
Layer: L2/L3/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N4/N7.
Fixture: F-ASSIGNED; legitimate retire B 11→12 inactive, then upper 5→6 inactive.

OP-FTA-023 captured upper 5/B 11. RETIRE-FIRST refuses/R0 and leaves A/1. In
MOVE-FIRST it commits B/2 while destination was active/current; later legitimate
retirement does not clear, redirect or increment that binding. Both final
configuration states are B inactive/storage 12 and upper inactive/storage 6.
Both preserve order 12/C0; no table availability/ownership/payment replay follows
the configuration change. A newly submitted command to the retired destination refuses.

## FTA-024 — Read failure is never interpreted as first-assignment absence

Requirements: TA-OBS/EXPECT/REC, FD-READ; OWN-03; Q-NAV-06, Q-SEC-06.
Layer: L2/L3/L4/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N3/N4/N7.
Fixture: F-ASSIGNED.

Fail/deny/truncate the protected binding read, deliver an old empty read late, or
retire the session during read. The UI must show unavailable/recovery/auth state,
not claim an unassigned check or resurrect a former private page/grant. Attempting
a first-assignment command with no binding expectation against actual A/1 refuses
R0. Authoritative re-read after valid access returns A/1/order 12; no association
was created by the failed observation.

## FTA-025 — Exact original retry across duplicate delivery

Requirements: TA-REV/REC/CONS, BLUE-5; KIT-02, REL-04; Q-RES-02, Q-DB-03.
Layer: L2/L3/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profile: N4.
Fixture: F-ASSIGNED.

Submit OP-FTA-025 to upper 5/B 11 with order 12/binding 1. Duplicate concurrently,
retry after response, reconnect under a new valid session/transport request ID
for the same actor, then reopen storage and retry captured input. Every authorized
matching retry returns the exact original B/2 result, despite now-stale binding
expectation 1. Binding never becomes 3, order never becomes 13, and C0 is exact.
Transient connection credentials are not a new semantic business request.

## FTA-026 — Same operation ID with altered semantic input cannot replace its result

Requirements: TA-REC/CONS, BLUE-5, MASTER; KIT-02, REL-04; Q-RES-02, Q-SEC-09.
Layer: L2/L3/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N4/N5.
Fixture: F-ASSIGNED; first commit OP-FTA-026 to B/2.

Reuse OP-FTA-026 with C instead of B, changed floor/revision, changed order/binding
expectation, another order, or another originating actor. Each conflicting/unauthorized
request refuses R0; B/2 and original result/actor/request remain. Reopen and recover
the identical original input: original B/2 is still available through an authorized
route. No mismatch is hidden by creating an operation ID or association revision.

## FTA-027 — Lost committed reply and same-Master restart recover the original

Requirements: TA-REC/CONS, BLUE-5; REL-04, KIT-02, PAY-04; Q-RES-02, Q-DB-03/04.
Layer: L2/L3/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N4/N5.
Fixtures: F-ASSIGNED and F-UNCERTAIN-COLLECTION, separately.

Commit OP-FTA-027 to B/2, drop its reply before the Client receives it, terminate
and restart the same authoritative Master. The Client keeps original identity,
payload and unknown state, then uses authorized lookup/retry. Recovered outcome
is exact original success B/2, actor A, order 12; required closure is durable and
C0 remains. The pending external attempt stays 27,620/unknown with confirmed
10,000; no second table command, payment, issue or ticket is created.

## FTA-028 — Lost request/partition and in-flight lookup use the original operation

Requirements: TA-REC/OBS, BLUE-5, OWNER; REL-03/04; Q-RES-04, Q-RES-02.
Layer: L2/L3/L5, then L4. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N3/N4.
Fixture: F-ASSIGNED.

Drop OP-FTA-028 before Master receipt: A/1/order 12 remain and the Client cannot
claim success/absence or write locally. After a valid authoritative lookup,
resubmit the same original input/ID; once committed the final binding is B/2.
Separately hold the original handler in flight and race result lookup/retry.
A temporary not-recorded/in-progress observation cannot become a permanent
rejection while that handler can commit. Final original result is B/2 exactly
once; the healthy Master continues serving other Clients and no writer is promoted.

## FTA-029 — Storage fault/commit cuts are atomic and honestly reported

Requirements: TA-CONS/REC, BLUE-5, OWNER; REL-10/04, KIT-02; Q-DB-03/04/06.
Layer: L2/L3/L5 using genuine production storage. Platforms: ALL-MASTER.
Profiles: N4/N5. Fixture: F-ASSIGNED.

Inject I/O/full-storage/process failure at each meaningful binding/result/audit/
history/outbox write before durable commit. A confirmed precommit rollback leaves
A/1/order 12 with no partial success closure or C0 effect. Retry original
OP-FTA-029 after recovery can commit exactly B/2. In a separately confirmed
postcommit/pre-response cut, result/binding/required closure all reopen as original
B/2; Client uncertainty cannot be reported as rollback. No false success from an
undurable write and no accepting in-memory history substitute is allowed.

## FTA-030 — Logout/account switch preserves protected unresolved identity

Requirements: TA-REC, MASTER, OP-2, POLICY; OWN-02, CASH-06; Q-SEC-04, Q-NAV-07.
Layer: L2/L3/L4/L5. Platforms: ALL-MASTER/ALL-CLIENT. Profiles: N3/N4/N5/N7.
Fixture: F-ASSIGNED; commit OP-FTA-030 to B/2 and lose the response.

Lock/logout/revoke A, then sign B into that device. Clear A's private table/order
page, tokens and cached grant. Secure original operation/request identity remains
attributed to A; B receives no ordinary order/result access merely by knowing the
ID. A qualified explicitly authorized recovery route obtains original B/2 without
retagging A or historical collector P. Fresh unauthorized work still refuses.
Cash drawers remain 110,000/50,000 and human logout does not transfer their custody.

## FTA-031 — Form edits, Back, duplicate input and stale callbacks cannot replay

Requirements: TA-OBS/REC/CONS, T15, POLICY; REL-03/04, OWN-02; Q-NAV-03–07, Q-UX-05.
Layer: L4 with real L2/L3 boundary; L5 response schedules. Platforms: ALL-CLIENT.
Profiles: N0/N3/N4/N5. Fixture: F-ASSIGNED.

Before explicit submit, change selection then cancel/Back: A/1 remains. Submit
OP-FTA-031 to B with 12/1/5/11, lose/delay response, replace editor text with C,
resize/recompose, Back/tab-switch and restart. Recovery retains original B input
and produces B/2; editor C never rewrites it. Busy/dirty/unknown leave guards
preserve the original operation and never imply cancellation of a durable commit.
Touch/key-repeat/stale completion callbacks cause one logical submit or exact-ID
duplicates only: no binding 3, unrelated protected frame or C0 change.

## FTA-032 — Provisioned offline and one-device operation uses real authority

Requirements: TA-OBS/CONS, MASTER, PLATFORM, OWNER; REL-01/03, UX-04; Q-SEC-02,
Q-RES-03/04. Layer: L2/L3, then L4. Platforms: ALL-MASTER/ALL-CLIENT.
Profiles: N0/N1/N2. Fixture: F-ASSIGNED, already provisioned synthetic local branch.

Run OP-FTA-032 to upper 5/B 11 under WAN outage and absent standby, including
startup without WAN and real admitted P2pKit LAN. Also run one-device protected
same-device gateway. Every healthy authorized path commits original B/2/order 12
with C0; no central/standby acknowledgement or cloud refresh is required. Repeat
current-owner/permission refusal via both gateways. No independent Client writer
or unsupported loopback substitutes for the one-device adapter.

## FTA-033 — Each required host role reports its actual lifecycle availability

Requirements: TA-REC/CONS, MASTER, PLATFORM, DEVICE; REL-07/04, CASH-06; Q-RES-04,
Q-NAV-07. Layer: L2/L3 native reopen and L4/L6 actual platform lifecycle.
Platforms: Windows/macOS/Android/iPhone/iPad as Master, with admitted Client.
Profiles: N3/N4/N5. Fixture: F-ASSIGNED; OP-FTA-033 valid move to B.

Close/logout desktop cashier UI while the qualified background Master serves:
no custody/binding rollback or service stop is inferred. Android service denial,
force-stop and reopening use the real hosting contract. iPhone/iPad background,
manual lock and termination report Master unavailable; no Client claims a commit
while the host cannot serve. Reopening recovers only an actually current active
role/session and the original operation. Confirmed precommit cut starts A/1;
confirmed durable cut recovers B/2/order 12/C0. Never claim simulator evidence as
physical hosting acceptance. Record U-OS and actual unrun/deferred variants.

## FTA-034 — English/Arabic and accessible selection preserve identity and truth

Requirements: TA-OBS/CONS, FD-READ, POLICY, PLATFORM; OWN-03; Q-UX-01–04,
Q-NAV-10. Layer: L4/L6. Platforms: ALL-CLIENT compact/expanded; iPhone/iPad gesture variants.
Profiles: N0/N3/N4. Fixtures: F-ASSIGNED/F-LEGACY-LABEL.

Switch English/Arabic at runtime, browse/scroll equal names, use keyboard/touch,
large text and supported assistive paths; resize/rotate and cancel a Back gesture.
Names/fallback/RTL/LTR render the selected real ID and the current association;
amounts/references/selection never change interpretation or persist a move.
Explicit F-ASSIGNED submission selects upper 5/B 11 and obtains B/2;
F-LEGACY-LABEL selects main 3/A 7 and obtains A/1. Order storage stays 12.
Error/unknown notices give a safe next action and cannot claim
unassigned/free/paid merely because a read failed or the language changed. Exact
notice keys are U-ERROR; C0 and private-state isolation remain mandatory.

## FTA-035 — Coherent local restore preserves result and actual source closure

Requirements: TA-REC/CONS, BLUE-8/5, DEVICE; REL-09/04; Q-DB-09/10,
Q-RES-08–10, Q-SEC-09. Layer: L2/L3/L5. Platforms: ALL-MASTER/native storage.
Profiles: N5 plus supported local backup/optional standby recovery. No central execution.
Fixture: F-RESTORE-COMPLETE and separately F-RESTORE-BEFORE-COMMIT.

Capture a genuine coherent supported checkpoint after OP-FTA-035 commits B/2.
Restore through the actual authorized local path; fresh target identity/sessions
do not revive old bearer tokens. Authorized original lookup/retry yields exact
original B/2, order 12, actor A, prior A/1 source and original operation/result;
C0 remains. An approved routing/authority change is not itself a changed payload.
A checkpoint before commit cannot claim the missing result/tail was preserved;
show explicit coverage/unknown reconciliation and never automatically create a
new command, duplicate binding revision, stock issue, cash collection or ticket.

## FTA-036 — Missing/invalid producer or BEFORE proof cannot qualify a move

Requirements: TA-DEST/REC, BLUE-5/8, MASTER; REL-04/09; Q-DB-03, Q-SEC-09.
Layer: L2/L3/L5 with actual retained history/native persistence.
Platforms: ALL-MASTER/native storage. Profiles: N4/N5. Fixture: F-ASSIGNED.

Require F-ASSIGNED's actual original revision-1 producer and BEFORE resources.
Keep the actual current association A/1. Separately fault its required retained
producer/BEFORE proof: miss/substitute that proof, use an unrelated producer with
identical displayed values, omit authoritative authorization or supply a
self-attested native source. Attempt OP-FTA-036 to upper 5/B 11. Invalid proof
must fail safely/R0: A/1/order 12/C0 unchanged, no fabricated success/history.
Restore/reopen may not synthesize the missing producer or accept by default.
Exact malformed input/retained-byte fixtures remain U-HISTORY and U-WIRE: until
publicly bound and actually executed, this required case is UNBOUND/NOT RUN.

## FTA-037 — Same operation identity cannot authenticate conflicting result data

Requirements: TA-CLIENT/EXPECT/REC, BLUE-5, OWNER; REL-03/04; Q-RES-02, Q-SEC-07.
Layer: L2/L3/L5 with genuine original-operation retention/recovery; supporting
codec checks do not substitute. Platforms: ALL-CLIENT. Profiles: N4/N5.
Fixture: F-RESULT-CONFLICT; original OP-FTA-037 selected order 12/binding 1/upper 5/B 11.

The Master has committed original B/2 but its true response is initially withheld.
Deliver a typed success claiming that same operation identity with, separately,
another order ID, C/main destination IDs, changed observed order/floor/table
revision, wrong predecessor binding expectation, or resulting binding revision 3.
A matching transport operation ID alone cannot make any variant valid. Reject
the conflicting result before accepted-result retention, acknowledgement or
pending retirement. The original request and unresolved operation remain exact;
accepted-result count and ACK count are zero. No false table C/3 success is shown,
no new operation/replay is created, and actual authoritative B/2/order 12/C0 remain.
Exact typed/byte encodings are U-API/U-WIRE; the correlation oracle is fixed.

## FTA-038 — Only saved assignment form version 1 can restore

Requirements: TA-CLIENT/EXPECT/REC, BLUE-5, OWNER; REL-03/04; Q-SEC-07,
Q-NAV-06/07. Layer: L2/L3/L4 persistence/restore. Platforms: ALL-CLIENT.
Profiles: N4/N5. Fixture: F-SAVED-FORM, independent version variants.

Save the exact form version 1 for order 12/binding 1, upper 5/B 11 and original
operation identity. On supported restoration with unchanged observations it
retains those exact values, without submitting a command. Stored versions 0, 2
or an unknown version refuse restoration; missing/unparseable version does too.
They cannot be coerced into version 1, rebound to fresh revisions, or dispatched.
Actual A/1/order 12/C0 remain unless the original unresolved operation had already
committed, in which case its separate protected recovery identity survives.
Unsupported editor data does not discard a pending operation or imply rollback.
Exact persisted bytes/parser entry point are U-API/U-WIRE.

## FTA-039 — Restoration pins compare every revision by equality

Requirements: TA-CLIENT/EXPECT/REC, FD-READ, BLUE-5; REL-03/04; Q-NAV-03/06.
Layer: L2/L3/L4/L5. Platforms: ALL-CLIENT. Profiles: N4/N5/N7.
Fixture: F-SAVED-FORM; independently advance actual order 12→13, upper 5→6,
B 11→12, or binding 1→2 through legitimate production changes.

Restore/rebind the captured 12/1/5/11 form. Each unequal current revision refuses
that saved selection, even when displayed IDs/names and destination content are
otherwise identical. Equality of only table ID or operation ID is insufficient;
there is no implicit “current is newer” acceptance or new expectation substitution.
The original saved/request values stay 12/1/5/11. No command is dispatched by
restore/read/rebinding. Independent current changes and their histories remain;
C0 is unchanged by restoration. A same-destination newer binding revision 2 is
also unequal to captured 1. Actual absence cannot match captured binding 1,
and a saved absent expectation cannot match actual binding 1. Fresh explicit
selection/new operation is distinct from recovery of the original pending request.

## FTA-040 — A conflicting result cannot acknowledge or retire the unresolved original

Requirements: TA-CLIENT/REC, BLUE-5, OWNER; REL-03/04, OWN-02; Q-RES-02,
Q-NAV-03/07. Layer: L2/L3/L4/L5 with durable original-operation journal.
Platforms: ALL-CLIENT. Profiles: N4/N5/N7. Fixture: F-RESULT-CONFLICT.

Commit OP-FTA-040 to B/2, drop the true result and deliver a conflicting
same-operation result as in FTA-037. Attempt acknowledgement, leave/restart and
account switch. The unvalidated result is not retained as accepted; it does not
produce ACK or retire/replace the original pending request. Original identity,
actor A and selected 12/1/5/11 survive protected recovery; other users get no grant.
Then deliver the authorized exact original B/2 result: validate it first, retain
that original and permit its intended acknowledgement/pending retirement once.
Late conflicting or duplicate delivery cannot replace the validated result,
increment binding to 3, re-open retired work or replay C0 effects. Actual B/2 and
order 12 remain. Exact ACK API/result bytes are U-API/U-WIRE.
