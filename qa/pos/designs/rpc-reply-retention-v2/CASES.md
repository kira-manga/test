# Frozen cases — v2.0.0

All rows are **NOT RUN**. Source keys and original gate mappings are fixed in
[SOURCES](SOURCES.md); exact fixtures, identities, layer meanings and barriers are
fixed in [fixtures.json](fixtures.json). Gaps refer to
[CONTRACT-GAPS](CONTRACT-GAPS.md).

## Common execution and oracle rules

- Run `T` rows through official public SDK APIs and real TCP in independent
  processes. `P` rows additionally use genuine production original identities,
  device admission, employee authentication, permissions, durable storage and
  existing application/business routes. A synthetic transport endpoint is not a
  production acceptance substitute.
- Use one Master plus two simultaneous Client processes for all `P` concurrency,
  revocation, reconnect and restart variants. Preserve a healthy control Client
  while faulting the other. Required platform/network expansions are in the
  fixture; each executed row names actual roles, driver, official artifact version
  and network. Unavailable variants stay explicitly unverified.
- A successful transport resend means exact original association, exact length
  and every byte of `B_A` (or the assigned variant), with `H(I_A)=1`. Observing a
  counter remain constant, receiving a generic success, getting a fresh reply
  under a new ID, or recovering a business result under a new RPC does not satisfy
  this oracle. Count public fixture handler entries independently of SDK memory
  diagnostics. Production effects are separately checked from fresh durable views.
- In `P`, every successful original result must meet the independent typed
  `R_A` fixture and its bound public byte codec. Transport-only actions leave one
  original order/result, quote 20,000 EGP minor, stock 10, cash 0, no reservation,
  issue, payment or paid sale; actor/device/branch and staged canonical body remain
  original. Rejected operations cause no business/native setup mutation or new
  original. Any publicly required security/rejection audit is identified separately.
  No second business result/commit/audit/outbox identity may replace or duplicate
  the first. A source-defined audit is not arbitrarily forbidden.
- Barriers must be positively observed at supported public or app-owned genuine
  storage boundaries. No private fields/reflection, SDK forks, forced source
  erasure, guessed packet boundaries, synthetic current grants or sleep-based race
  schedules. An unavailable required observer is a precise `BLOCKED` reason.
- When a terminal Receipt acknowledges application consumption, it must occur
  after exact original association/type validation and actual durable application
  acceptance. A callback return, in-memory flag, request destroy flag, product ACK,
  client-journal-only acknowledgement without SDK ordering, or output commitment
  alone does not prove that ordering. A separately defined terminal negative
  control is not silently treated as successful acceptance.
- Keep wire/cache lifetime, request-source cleanup, protected application storage,
  and durable business history as separate observations. No reply-cache count or
  release can establish financial rollback or original absence. No zeroization
  promise is inferred from logical release.
- Harness waits are 10 seconds for supporting events and 60 seconds for genuine
  integration events, as fixture deadlines only. Never use those values as reply
  TTL, product latency or cleanup SLO. Record the last observed barrier and elapsed
  time on timeout. Safety violations are failures; an unobservable cut or absent
  binding is blocked. A timeout is never a pass or proof of cleanup/absence.
- Every applicable race runs both listed deterministic schedules and two repeated
  same-original resend attempts where a resend remains allowed. Repetition is
  part of this fixed input, not retry-until-green. Preserve each failed schedule.

## RRV2-001 — retain the actual reply while required

**Layers/variants:** T, P; N0 and N1/N2; B_EMPTY, B_SHORT, B_A, B_BOUND
where the published descriptor permits each size without expanding limits.
**Sources:** RET, TG8, RETAIL; REL-03/04, Q-RES-02/04, Q-SEC-07.

Start fresh `I_A`. Let the public fixture handler return the assigned exact
payload once; hold the consumer at CONSUMER_ENTER before ACCEPT_COMMIT and emit
no terminal Receipt. Positively establish that this state is inside the public
required-retention window. Request two supported retransmissions of this same
original while keeping the same physical/application scope current.

**Expected:** each applicable delivery has the assigned exact bytes and original
association, `H(I_A)=1`; no accepted Receipt or release while this state requires
retention. P has exactly the original `R_A` business effect and no Client accepted
result before commit. Complete acceptance/Receipt only after these assertions.
**Required bindings:** GAP-01/02/03/05/06/08. Empty payload is a real empty
sequence, never null/error. Unsupported sizes remain explicitly blocked for the
applicable profile; no passing-size substitution is allowed.

## RRV2-002 — reply lost before consumer delivery

**Layers/variants:** T, P; N4 with physical lifetime kept current; B_A.
**Sources:** RET, TG8, DC5; REL-03/04, Q-RES-02/04.

After H_ENTER (and M_COMMIT in P), use a supported fault boundary to lose the first
terminal reply before CONSUMER_ENTER. Verify zero application acceptance and zero
terminal Receipt. Recover through two applicable retransmissions of exact `I_A`,
request/body unchanged. This is not a fresh call with the same business operation.

**Expected:** `B_A` on each permitted replay, `H(I_A)=1`, original result/effects
unchanged. Loss/timeout is unknown delivery, not proof of rollback, absence or
permission for a replacement original. No auto new mutation or ID. If the fault
retires P_A, classify it under RRV2-014 instead; it cannot count as same-lifetime
retention proof. **Bindings:** GAP-01/02/03/06/08.

## RRV2-003 — Receipt lost after durable acceptance

**Layers/variants:** T, P/A; N4; B_A. **Sources:** RET, RETAIL, DC5, EXCH1;
REL-03/04, Q-RES-02, Q-DB-03.

Deliver exact original, validate it and reach ACCEPT_COMMIT. Independently reopen
the Client protected store and verify the exact accepted original. Allow its
terminal Receipt but lose that control before the sender accepts it. While the
public contract still requires reply retention, replay exact `I_A` twice and then
allow a valid matching Receipt.

**Expected:** each applicable replay is exact original bytes, handler count 1;
duplicate delivery creates no second accepted application record/effect and no
second business commit. Receipt retry is bound to the same original, not another
request. Sender cleanup occurs only at the documented eligible boundary.
Client durable acceptance and Master result remain after cleanup. **Bindings:**
GAP-01/02/03/04/05/06/08.

## RRV2-004 — durable acceptance strictly precedes terminal Receipt

**Layers/variants:** P/A (T can support ordering only); N0/N5.
**Sources:** RET, RETAIL, DC5, ADOPT, SYNC; REL-03/04/10, Q-DB-03/04/06.

Run three isolated trials: (a) hold actual Client result storage at ACCEPT_WAIT;
(b) fail that write before commit with a genuine supported storage failure;
(c) let the write commit/read back, then complete matching consumption. Observe
official terminal Receipt commitment with an ordering observer independent of
the consumer's claimed success.

**Expected:** (a) accepted rows 0, terminal success Receipts 0 while held;
(b) accepted rows 0, terminal success Receipts 0, original stays recoverable,
storage error is not success; (c) exact accepted original rows 1 before its first
terminal Receipt. All trials preserve original Master result/effects. Do not call
the write successful from a callback flag or from an unforced cached read.
**Bindings:** GAP-01/06/08. No current official durable-consumer API means blocked
integration, not a waiver or a passing Client-only journal test.

## RRV2-005 — consumer failure before application acceptance

**Layers/variants:** T, P/A; N0/N4. **Sources:** RET, RETAIL, TG5, DC5;
REL-03/04/10, Q-RES-02/09, Q-DB-06.

At CONSUMER_ENTER and before any acceptance write is admitted, fail the consumer
with a fixed harness exception `RRV2_CONSUMER_FAILED`. Observe failure unchanged
at the application boundary. Inspect the durable store (accepted rows 0). Before
any documented terminal-abandonment/expiry boundary, attempt supported same-
original recovery while retention is still required. Then use a fresh current
authorized durable result lookup in P if transport recovery has legitimately ended.

**Expected:** no terminal successful-consumption Receipt, no false success,
no replacement mutation. Applicable replay yields exact original bytes with
handler count 1; durable lookup yields `R_A` without new effects. If the public
failure policy legitimately ends transport retention, that must be separately
specified and observed; durable lookup alone does not pass the replay assertion.
**Bindings:** GAP-01/03/04/06/08.

## RRV2-006 — consumer cancellation at explicit acceptance cuts

**Layers/variants:** T, P/A; N0/N4. **Sources:** RET, TG5, RETAIL, ADOPT,
PRIVATE; REL-03/04/10, Q-DB-03, Q-RES-02/09.

Run separate trials cancelling the waiting application coroutine: (a) at
CONSUMER_ENTER before an acceptance write is admitted; (b) after independently
confirmed ACCEPT_COMMIT but before terminal Receipt commitment. Do not use an
ambiguous in-flight write to choose the expected count. Propagate the caller's
cancellation; inspect durable state from another owner/process. Where the reply
remains required, request two applicable same-original retransmissions.

**Expected:** accepted rows are exactly 0 in (a), exactly 1 in (b). No successful
Receipt in (a); (b) may complete an already owned valid acceptance control only
under its published contract. Caller cancellation neither proves rollback nor
cancels required owned cleanup. Replays, where allowed, are exact original bytes
with `H=1`; no new original, actor or business effect. A later waiter gets only
the matching current original and cannot revive retired private UI.
**Bindings:** GAP-01/03/04/06/08.

## RRV2-007 — crash after durable application acceptance, before Receipt

**Layers/variants:** P/A; N5; actual separate Client process.
**Sources:** RET, RETAIL, DC2/DC5/DC8, LAN; REL-03/04/08/10,
Q-DB-03/04, Q-RES-02/09/10.

Hold terminal Receipt, confirm ACCEPT_COMMIT by an independent protected-store
read, then terminate C_A. C_B remains connected. Reopen C_A using its exact existing
native originals, without automatic login, new allocation or mutation dispatch.
Freshly authenticate the original employee and reconcile the stored accepted
result with authorized original lookup.

**Expected:** exactly one durable accepted `O_A` record survives, body/actor/result
unchanged; Master still has `R_A` and exactly one business effect. No requirement
that old transport cache survive the new physical lifetime. No original Receipt
or old callback may acknowledge/publish into a new unrelated request/audience.
**Bindings:** GAP-01/04/06/08; real protected persistence required.

## RRV2-008 — valid Receipt releases only eligible reply ownership

**Layers/variants:** T, P; N0/N4. **Sources:** RET, PHYS, REQUEST, SETUP;
REL-03/04, Q-SEC-07/08, Q-RES-02.

Start with required retained `I_A`, exact reply observed and actual application
acceptance committed. Deliver its first valid matching Receipt, wait on the
supported exact ownership-completion signal, and then deliver that same control
twice more through supported APIs. Attempt old-original replay only as allowed by
the published post-Receipt contract.

**Expected:** one eligible reply's logical retained custody ends once; completed
cleanup remains complete and does not revive on duplicate/stale control. Another
handler invocation is always forbidden for that same live NeverReinvoke original.
Post-Receipt reply/result/refusal must match GAP-04's exact contract; do not require
either continued cache retention or a guessed error code. Durable application
acceptance, business result, product ACK/history and original actors remain intact.
No heap-wipe inference from a counter returning to baseline. **Bindings:**
GAP-01/03/04/05/07/08.

## RRV2-009 — wrong original, wrong lifetime and other Client control

**Layers/variants:** T, P; N4; two simultaneous Clients; B_A/B_B.
**Sources:** RET, PHYS, AUTH, RETAIL; REL-03/04, Q-SEC-01/04/08/09.

Hold unaccepted I_A on C_A and separately accept I_B on C_B. Submit the supported
negative controls: I_B's Receipt to I_A, another procedure/version original with
matching UUID, altered body association, and same-key successor physical context.
Then send the genuine matching controls to their own originals.

**Expected:** no mismatched control acknowledges/releases I_A or reveals B_A to
C_B/successor; I_A remains recoverable with exact B_A while required. Each genuine
Receipt affects only its eligible exact original. `H(I_A)=H(I_B)=1`, B_B never
appears as B_A, private application records and durable operation IDs remain
separate. If an API cannot construct a negative control safely, its direct
variant is blocked; do not forge undocumented wire bytes. **Bindings:**
GAP-01/02/04/05/06/08.

## RRV2-010 — simultaneous delivery of the same original

**Layers/variants:** T, P; N4; independent worker calls and two Clients.
**Sources:** RET, LAN, DC5, QA2; REL-03/04, Q-RES-01/02, Q-DB-03.

Use a public same-original duplicate facility. Hold the first handler at H_ENTER,
admit two duplicate deliveries of identical I_A/body, release the first handler,
and keep acceptance/Receipt held. Separately issue I_B from the control Client.
Perform the two supported resends of I_A before ending retention.

**Expected:** H(I_A)=1 total; allowed I_A deliveries all have exact B_A (or R_A
in P), no partial/mixed reply. I_B can reach its permitted independent result;
no loss/alias of its state. The production operation O_A commits once. A second
fresh RPC for O_A can separately test durable idempotency but cannot replace this
same-original test. **Bindings:** GAP-01/02/03/06/08.

## RRV2-011 — retransmission versus Receipt/cleanup race

**Layers/variants:** T, P; N4; B_A plus simultaneously retained B_B.
**Sources:** RET, LAN, PHYS, DC5, QA2; REL-03/04,
Q-RES-01/02/11, Q-SEC-07.

After genuine application acceptance, run two public-barrier schedules:
(a) admit resend while custody is still required, hold its public send/ownership
completion, then admit valid Receipt/cleanup; (b) complete valid Receipt and exact
eligible cleanup, then request post-Receipt replay. A separate I_B remains held.

**Expected:** (a) every committed allowed I_A delivery is exactly B_A; cleanup
cannot claim completed custody while an accepted public loan/send still owns it
under GAP-07. (b) follows exact GAP-04 post-Receipt behavior, never reexecutes.
No corrupted prefix, replacement bytes, cross-original release or false cleanup
completion. H(I_A)=1; I_B still yields B_B while required. These are precise
serialized schedules, not a random sleep race. **Bindings:** GAP-01/04/05/06/07.

## RRV2-012 — authority loss wins before protected reply disclosure

**Layers/variants:** P/A; N0/N3/N7. **Sources:** AUTH, RETAIL, PHYS, EXCH1;
CFG-05, Q-SEC-04/06/08/09, Q-RES-01/02.

Commit O_A durably; hold before protected reply output commitment. Commit genuine
Master revocation/deny first, then release output. Separate reset trials cover
employee disable, session revoke, device retirement and exact result-recovery
deny. Keep stale Client grants/notifications and the old physical session present.
Attempt original retransmission and Lookup with that stale authority; also try E_B.

**Expected:** no protected R_A/B_A-equivalent private content, no successful
application adoption or accepting control from revoked authority; a bounded
public denial/unavailability without absence inference. O_A remains committed
with its original actor and no repeat effects. Following an explicit legitimate
restoration and fresh original-employee authentication with recovery access,
authorized durable lookup returns R_A. Cached reply/Receipt cannot become a
current grant. **Bindings:** GAP-01/06/08; disclosure bytes/code are fixed by
the exact selected public route, never localized string matching.

## RRV2-013 — output commitment wins before authority loss

**Layers/variants:** P/A; N0/N3/N7. **Sources:** AUTH, EXCH1, RETAIL, ADOPT,
SYNC, PHYS; CFG-05, Q-SEC-04/06/08, Q-RES-01/02.

Commit the authorized original output first at a positive public boundary, then
commit revocation and retire the application attachment before delayed delivery
or duplicate replay. Switch the interactive audience to E_B in one variant.

**Expected:** do not claim bytes lawfully committed first were never delivered or
retroactively rolled back. After AUTH_COMMIT, new protected output/recovery needs
current access; old controls cannot supply it. Delayed data cannot revive E_A's
retired interactive session, overwrite E_B private state or acknowledge another
original. Protected original result/evidence remains retained for permitted
recovery; no replayed business effects. Distinguish lawful prior output, actual
durable acceptance and remote Receipt in evidence. **Bindings:** GAP-01/06/08.

## RRV2-014 — reconnect is a new physical lifetime, not cache recovery

**Layers/variants:** P/A; N3/N4; same device/key, changed endpoint optional.
**Sources:** LAN, PHYS, DC2/DC5/DC8, ORIGINAL, INTENT;
REL-03/04/09, Q-RES-02/04/09/10, Q-SEC-09.

After M_COMMIT and lost reply, retire P_A and establish its genuine same-key
successor. Preserve O_A and canonical body locally. Exercise old callback/control
and old exact scope after successor publication. Freshly authenticate E_A on the
successor and explicitly recover O_A through authorized Lookup.

**Expected:** successor never adopts P_A/I_A's authority or private delivery;
old Receipt cannot target successor requests. Lookup returns original R_A with
unchanged business identity/effects. A transport cache need not persist across
lifetimes; a successful fresh lookup is not reported as retained-reply resend.
No automatic ENROLL, key/history replacement, new operation or Client writer.
C_B remains usable and sees authorized consistent state. **Bindings:**
GAP-01/06/08, genuine original recovery and production stores.

## RRV2-015 — Client restart with an unresolved unaccepted reply

**Layers/variants:** P/A; N5 at (a) before CONSUMER_ENTER and
(b) before acceptance write admission. **Sources:** LAN, RETAIL, DC2/DC5/DC8,
ORIGINAL, INTENT; REL-03/04/08/10, Q-RES-02/09/10, Q-DB-03/04.

Ensure C_A staged original identity/body before dispatch; commit O_A on M and
terminate C_A at the named cut. Restart using only its exact existing protected
originals. Inspect pending storage before any explicit reauthentication/recovery.

**Expected:** accepted rows 0, pending original O_A/body/actor still present;
no automatic login, replacement allocation, new operation or mutation replay.
After fresh genuine current authorization, original Lookup returns R_A and may
then be durably accepted once. Master business effect remains exactly once.
No claim about survival of the old in-memory reply or old SDK physical scope.
**Bindings:** GAP-06/08, actual protected driver/restart paths.

## RRV2-016 — Master restart after commit and before response

**Layers/variants:** P/A; N5; actual separate Master process.
**Sources:** LAN, DC2/DC5/DC8, RETAIL, ORIGINAL; REL-04/08/09/10,
Q-DB-03/04/06, Q-RES-02/09/10.

Independently establish M_COMMIT, prevent initial consumer delivery, then terminate
and restart M. Preserve authentic active Master assignment, exact native identity,
real production database and Client staged original. Freshly reconnect/authenticate
and use authorized Lookup of O_A. Do not invoke a replacement mutation.

**Expected:** exact typed R_A and original stored result representation under its
defined schema survive with original audit/journal/outbox association, actor and
one business effect. Old physical lifetime/cache survival is not assumed. A lost
reply or absent transport entry is never NOT_RECORDED business proof. Genuine
storage uncertainty reports unavailable/recovery-required, never empty success.
**Bindings:** GAP-06/08; native platform lifecycle variants remain separately unrun.

## RRV2-017 — exact physical retirement with reply/consumer still active

**Layers/variants:** T for transport, P/A for genuine teardown; N3/N5.
**Sources:** RET, PHYS, REQUEST, CURRENT2, ORIGINAL;
REL-03/04/10, Q-RES-04/11, Q-SEC-07.

Hold the consumer or supported accepted output ownership at its public barrier,
begin retirement/close of exact P_A, and cancel a temporary close waiter. Start
the independent C_B and, where permitted, the same-key successor. Release the
held exact work, then observe retained close/cleanup outcome again.

**Expected:** immediate denial of new old-lifetime use/publication; actual close
does not claim completion before its admitted work and required owned cleanup
settle. Cancellation of the waiter does not erase that work or its exact census.
Repeated close targets P_A and its retained outcome, never C_B/successor. Failed
or unknown cleanup stays incomplete/unavailable. No rollback/deletion of committed
O_A or its unresolved evidence. Reply release on retirement follows only the
published GAP-03/07 boundary, not an invented indefinite-cache rule.
**Bindings:** GAP-01/03/05/06/07/08.

## RRV2-018 — source cleanup cannot be inferred from reply delivery

**Layers/variants:** supporting public request-owner case plus P where publicly
observable; all existing Read/Execute/Lookup request types; N0/N5.
**Sources:** REQUEST, CARRIER, PHYS, RET; REL-03/04/10,
Q-SEC-07/08, Q-RES-11.

Use the supported 52-byte carrier. Hold one accepted public synchronous bearer
borrow, request retirement, and attempt a new borrow/callback claim. Cancel a
temporary awaitCleanup waiter while the accepted borrow is held. Separately
complete an eligible reply Receipt. Release the exact borrow and await exact
request cleanup from a new waiter. Use only public supported buffer observation;
credentials and raw buffers never enter published evidence.

**Expected:** new borrow/claim refused immediately; accepted borrowed copy stays
intact until its borrow returns and is cleared before that borrow finishes.
Caller credential copy remains unchanged. Request `isDestroyed` may be terminal
while `isCleanupComplete=false`; neither delivery nor Receipt changes that fact.
After all exact borrows return and owned buffers clear, isCleanupComplete and a
successful awaitCleanup identify completion. Cancelling a waiter does not cancel
owned cleanup. No claim/input from another request is erased; no business effect
is replayed. Do not apply the request decoder's 256/30-second policy to reply
retention. **Bindings:** GAP-06/07 for genuine callback exposure; public request
owner support alone does not establish genuine RPC cleanup or reply-buffer wiping.

## RRV2-019 — expiry and capacity cannot silently discard required replies

**Layers/variants:** T, P; N4/N5, slow consumers and two Clients.
**Sources:** RET, TG8, REQUEST, DC5; REL-03/04/10,
Q-SEC-07, Q-RES-02/11.

Bind the published reply-retention policy/window and finite quota K first. Hold
I_A in a state requiring retention; fill the remaining K-1 reply entries with
independently assigned originals and attempt K+1. Exercise the published expiry
cut from its own authority's clock, both with required accepted work held and
after documented clean terminal eligibility. Recheck I_A exact replay while
required and each other original's identity.

**Expected:** no accepting eviction/reinvocation or false cleanup of required or
unresolved entries. Capacity outcome follows the exact published bounded refusal
contract; no unbounded growth claim from a short run. Eligible reclamation affects
only eligible exact entries, and original business results remain durable. If no
public quota/expiry exists, keep those subvariants BLOCKED rather than choosing
K=256, a 30-second reply TTL or a diagnostic memory limit. Reclamation tests never
extend CURRENT-v2-only renewal to v1. **Bindings:** GAP-03/05/06/07/08/09.

## RRV2-020 — changed body cannot adopt or reinvoke an original

**Layers/variants:** T, P; N4/N5; exact changed request fixture.
**Sources:** RET, TG8, DC2/DC5, RETAIL; REL-03/04/08,
Q-RES-02, Q-SEC-09.

Hold I_A with its original exact reply. Reuse its original SDK identity with
changed request_A bytes (last byte ff becomes fe) through the supported negative
facility. Separately attempt business O_A with a three-unit selection instead
of the staged two-unit selection, then recover the unchanged original after
reconnect/restart under genuine current original-employee authority.

**Expected:** changed transport body cannot claim the retained original or cause
handler invocation 2. Changed business body is OPERATION_PAYLOAD_MISMATCH (or its
fixed documented typed identity-conflict projection), with no new order/result,
stock, cash or quote change: original quantity 2 and quote 20,000 persist. Original
authorized lookup still returns R_A; original bytes/body/actor are not rewritten.
Required rejection/security audit is separate. **Bindings:** GAP-01/02/08.

## RRV2-021 — wrong/malformed result and acceptance storage failure

**Layers/variants:** supporting app-consumer fixture, P/A only with an actual
supported production boundary; N4/N5. **Sources:** RET, RETAIL, DC5, AUTH;
REL-03/04/10, Q-DB-03/06, Q-SEC-07/08.

Before any application acceptance, supply separate fixed negative inputs through
the supported public result-consumer boundary: result for O_B instead of O_A,
wrong branch/actor association, incompatible result schema, and truncated B_A
(4,095 bytes rather than 4,096) for the opaque fixture. Separately make the exact
valid result's acceptance write fail before commit as in RRV2-004(b).

**Expected:** accepted original rows 0, terminal successful-consumption Receipts 0,
no paid-sale/success UI and no original body/owner adoption. No leaked unrelated
result or partial stored projection; pending authentic O_A and durable R_A survive
for authorized recovery. Shortened opaque result is never accepted as B_A.
Do not forge authenticated ciphertext or patch production code to induce this
case; unavailable official/public injection means a precisely blocked production
variant. Controlled consumer success/failure alone is supporting evidence.
**Bindings:** GAP-01/02/06/08.

## RRV2-022 — v1 originals versus expressly renewable CURRENT v2

**Layers/variants:** supporting public service/scope fixture plus required P;
N0/N4/N5. **Sources:** CURRENT2, EXCH1, AUTH, REQUEST;
CFG-05, Q-SEC-06/07, Q-RES-02/11.

Within one exact current physical lifetime, keep one original v1 exchange and
separate v2 CURRENT requests. Reach v2 published expiry with trials holding:
(a) accepted native authority check; (b) CURRENT handler; (c) exact scope revocation;
(d) owned input/private cleanup; (e) an unresolved/failed cleanup. Confirm that
quota cannot be reclaimed in each held trial. Then complete every required known-
clean condition in a separate trial and exercise the supported new v2 read after
reclamation. Retry v1 original after the same elapsed schedule.

**Expected:** no v2 accepting eviction while any required condition is pending,
uncertain or failed; old exact scope cannot adopt the replacement. After clean
reclamation, even a former v2 UUID is a new freshly authorized CURRENT read, not
recovery of the prior response. v1 original never receives time-based reissuance
or credential rotation from this rule. Version/action scopes and quotas cannot
alias; v2 rejects LOGIN/REFRESH/LOGOUT. This tests application scope/source lifetime
separately from actual SDK reply-custody observations. **Bindings:** GAP-01/03/06/09;
no private native-work counter or caller-supplied current grant.

## RRV2-023 — preserved original result and separate discrepancy evidence

**Layer:** mandatory evidence/reporting gate; no product execution claim from
this design. **Sources:** RET conditions 1–5, OWNER, DEVICE, QA2;
REL-03/04/10 and the mapped required engineering gates.

The executor identifies the existing original frozen suite/version/hash externally
to this designer, runs it unchanged on the tested candidate, and retains its
historical failure and current independent outcome. Run this v2 freeze separately.
Produce the required original-discrepancy investigation using actual attributed
observations of reply custody/lifecycle and other allocations. A claim that
temporary send buffers explain a counter needs evidence demonstrating that cause,
not a v2 pass or an unexamined theory.

**Expected:** original and v2 identity/outcome/evidence records are separate,
neither silently skipped nor overwritten. Every case names source/artifact
revision, actual layer/platform/network/fault schedule, original association,
observed exact bytes/results, positive barriers and missing observers. Preserve
FAIL/BLOCKED/NOT RUN distinctly. A positive overall #88 verdict requires the
original discrepancy understood/documented and relevant acceptance criteria
satisfied. Do not resolve #88 or claim full LAN verification from this suite.
**Binding:** GAP-10. This designer has not inspected the preserved original outputs
and makes no claim about their test names, exact counts or current cause.
