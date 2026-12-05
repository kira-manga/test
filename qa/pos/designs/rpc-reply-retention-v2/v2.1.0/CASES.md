# Supplemental cases — frozen v2.1.0

All 12 cases are **NOT RUN**. They supplement the retained 23 RRV2 cases and
original frozen test. They use exact base payload/result fixtures and the new
[observation definitions](observations.json). `OBS` section references are to
the newly assigned [behavior contract](../../../contracts/rpc-reply-retention-observation-v2.md);
other source keys and original gates are mapped in [v2.0.0](../SOURCES.md).

Each applicable case has **separate U and I outcomes**. U is ordinary runtime;
I is the expressly authorized read-only diagnostic run of unmodified official
artifacts. Public byte/result assertions run in U. Direct ownership assertions
use public diagnostics if sufficient, otherwise I; absent ordinary visibility
is reported honestly and not replaced with a global-counter inference. Record
observer scheduling/ownership effects, exact original equality, eligibility
settings/age/capacity, barriers and all actual omissions. No payload pinning or
private state mutation is permitted. Unsupported cuts remain explicit gaps.

T proves the bounded SDK property; P/A retains genuine production admission,
employee auth, protected native originals, real storage and existing routes.
P concurrency/reconnect/restart uses one Master and two simultaneous independent
Client processes over actual TCP. Exact fixture bytes, H=1 and original association
are conjunctive assertions. Fresh durable R_A/no-extra-effect reads are additional.
No product TTL/latency or post-Receipt replay result is invented. All waits retain
their harness-only meaning. Follow the original reporting gate even if these pass.

## RRV21-001 — direct retained body and two same-live-call recoveries

**Layers:** T and P; N0/N1/N2, U/I. **Original relation:** RRV2-001/002.
**Sources:** OBS Eligible result and direct observation; RET, TG8, RETAIL;
REL-03/04, Q-RES-02/04, Q-SEC-07.

Use original live call I_A, one eligible completed reply and no application
acceptance/ReceiptApplied. At S1 directly attribute its actual body to I_A and
compare exact B_A. Recover using that original call's supported route twice,
with acceptance held and no legitimate expiry/eviction. Observe H independently
and sample body custody after each recovery's actual send owners settle.

**Expected:** both recovery deliveries are exactly 4,096 bytes, byte i = i mod
256, same original I_A; H(I_A)=1 total. Body is PRESENT while still required;
ReceiptApplied=false. A transient Global delta has no fixed expected value here
and cannot substitute for these observations. P has one unchanged R_A effect,
zero accepted Client records until commit. Repeat valid B_EMPTY/B_SHORT/B_BOUND
variants only when supported by the bound existing descriptor; no budget expansion.
**Remaining bindings:** G21-01/02/03/04.

## RRV21-002 — initially denied Success later recovers on the same call

**Layers:** P/A; T may support control semantics but cannot qualify auth;
N0/N7, U/I. **Original relation:** RRV2-012.
**Sources:** OBS Eligible result and direct observation / Reconnection, restart
and authority; AUTH, PHYS, RETAIL; CFG-05, Q-SEC-06/08/09, Q-RES-02.

After the original business result/reply becomes eligible, commit a genuine
temporary protected-disclosure deny before its initial Success output. Keep the
actual employee/session/device/physical original and live call eligible. Observe
the denied attempt, then restore the exact permission through genuine current
policy activation. Recover twice through that same live call after fresh actual
current access checks. Do not substitute a new call, session tuple or Lookup.

**Expected:** denial discloses no protected payload, creates no substitute grant,
does not promise application acceptance or apply Receipt; directly attributed
Body stays PRESENT within the required interval. After access is genuinely
permitted, exact original R_A/fixture payload recovers with no handler reinvocation
and unchanged original actor/effects. No automatic actor adoption or new business
operation. Explicit physical replacement is a different case. **Bindings:**
G21-01/02/03/04; do not simulate Master access with a caller boolean.

## RRV21-003 — acceptance barrier and genuine durable write failure

**Layers:** P/A; supporting T ordering separately; N0/N5, U/I.
**Original relation:** RRV2-004/021. **Sources:** OBS Acceptance, acknowledgment
and cleanup; RETAIL, DC5, ADOPT, SYNC; REL-03/04/10, Q-DB-03/04/06.

Run separate trials (a) hold genuine Client write before commit, (b) fail it before
commit, and (c) commit/read it back successfully. At each named cut record Accept,
ReceiptAttempt, ReceiptApplied and exact Body separately. Only (c) proceeds to
successful matching Receipt and actual final cleanup.

**Expected:** (a)/(b) accepted rows 0, ReceiptApplied=false, Body PRESENT while
required, no falsely durable/terminal consumption claim. An authorization attempt
alone proves neither application nor release. (c) has exactly one matching
durable accepted record before ReceiptApplied=true. After genuine applied Receipt
and all actual remaining owners settle, the body is RELEASED; durable accepted
record and original Master R_A remain. No source-buffer or product-ACK inference.
**Bindings:** G21-01/02/03/04.

## RRV21-004 — Receipt attempt denied, then genuinely applied

**Layers:** P/A, T supporting only; N0/N7, U/I.
**Original relation:** RRV2-003/008/012. **Sources:** OBS Acceptance,
acknowledgment and cleanup; AUTH, PHYS, RETAIL; CFG-05,
Q-SEC-06/08/09, Q-RES-01/02.

Deliver the original and commit exact durable application retention once. Before
Receipt application, genuinely deny its current protected control access while
retaining the same eligible physical/session/live call. Attempt that matching
Receipt. Positively observe authorization attempt and failed/nonapplication;
sample Body. Restore actual current control access legitimately, exercise the
same original recovery where needed, then allow a genuine matching Receipt.

**Expected:** first ReceiptAttempt is observed, ReceiptApplied=false, Body stays
PRESENT; no release from attempt alone. Same-original recovery, if performed,
returns exact original with H=1 and accepted record count remains 1. Later actual
ReceiptApplied=true permits body release once all real owners settle. No authority
from the earlier Client ACK, cached grant or diagnostic observer. R_A remains
durable and unchanged. If this supported denial cut cannot be established, it
stays blocked; a generic control exception is not evidence of nonapplication.
**Bindings:** G21-01/02/03/04.

## RRV21-005 — applied acknowledgment versus remaining body owners

**Layers:** T, P; N0/N4, U/I. **Original relation:** RRV2-008/011.
**Sources:** OBS Acceptance, acknowledgment and cleanup; PHYS, REQUEST;
REL-03/04, Q-RES-02/11, Q-SEC-07.

Run separate public-barrier schedules after genuine durable acceptance:
(a) no remaining in-flight body owner at Receipt application;
(b) an already accepted send/loan still owns the exact original body when Receipt
applies, then that owner settles. Attribute every held owner positively; do not
hold a diagnostic reference to create the condition. Sample body at S4 and S5.

**Expected:** genuine applied Receipt is distinguished from attempt in both.
(a) shows ended result-body custody; (b) may remain STILL_OWNED_BY_IN_FLIGHT_WORK
only while a real accepted owner remains, and shows RELEASED after all settle.
Required metadata/tombstones may remain without counting as retained result
bodies. No false release while an owner remains, no later handler reinvocation
of the live original, and durable business/application results stay intact.
No physical heap wipe or fixed cleanup latency is asserted. **Bindings:**
G21-01/02/03; precise ownership attribution is required, not Global baseline.

## RRV21-006 — two original bodies have independent lifecycles

**Layers:** T, P; two simultaneous Clients; N0/N4, U/I.
**Original relation:** RRV2-009/010. **Sources:** OBS Acceptance,
acknowledgment and cleanup; LAN, PHYS, AUTH;
REL-03/04, Q-RES-01/02, Q-SEC-01/04/08.

Hold completed I_A=B_A and I_B=B_B unaccepted, below recorded capacity and expiry.
At S1 directly attribute both bodies. Commit/acknowledge I_A only, wait for its
actual owners to settle, and sample both. Recover I_B twice using its original
live call before accepting/acknowledging it. Finally complete I_B normally.

**Expected:** I_A body RELEASED after its applied Receipt/owners settle; I_B body
PRESENT until its own applied acknowledgment and exact B_B on both recoveries.
H(I_A)=H(I_B)=1; B_A never aliases B_B, no wrong-original release or private
cross-Client adoption. After I_B's own genuine completion its body releases too.
Global may change from unrelated sends; no fixed aggregate assertion is substituted
for either body's state. P results/effects and accepted associations stay exact.
**Bindings:** G21-01/02/03/04.

## RRV21-007 — recovery/acknowledgment race with deterministic cuts

**Layers:** T, P; N4, U/I. **Original relation:** RRV2-010/011.
**Sources:** OBS Eligible result / Acceptance, acknowledgment and cleanup;
LAN, QA2, DC5; REL-03/04, Q-RES-01/02/11.

Run (a) supported same-original recovery is admitted while body required, its
actual accepted ownership is held, then matching Receipt genuinely applies;
(b) Receipt applies and eligible body ownership settles before another supported
recovery attempt. Keep I_B unacknowledged as an isolation control. Use positively
observed public boundaries and read-only attribution, never mutation of private
state or sleeps. Record instrumentation scheduling effects separately.

**Expected:** (a) any allowed committed recovery has exact B_A, H=1, and actual
owners are accounted for through final release. (b) never reinvokes the original;
its post-Receipt returned marker/reply is not guessed in this design. Body release
and metadata are distinguished; I_B remains PRESENT and recoverable as B_B.
No partial payload, cross-release, double acceptance or extra business effect.
**Bindings:** G21-01/02/03 plus G21-05 for an exact post-Receipt outcome assertion.

## RRV21-008 — consumer failure/cancellation does not manufacture Receipt

**Layers:** T, P/A; N0/N4, U/I. **Original relation:** RRV2-005/006/007.
**Sources:** OBS Acceptance, acknowledgment and cleanup; TG6, RETAIL,
PRIVATE; REL-03/04/10, Q-DB-03/06, Q-RES-02/09.

Run separate eligible live-call trials throwing `RRV2_CONSUMER_FAILED` or cancelling
the consumer at CONSUMER_ENTER before any acceptance write is admitted. Inspect
durable store and direct Body. Keep the original call eligible, then recover it
twice with actual current access. In a third trial, cancel only after actual
Accept commit but before matching Receipt application.

**Expected:** pre-write failure/cancel accepted rows 0, ReceiptApplied=false,
Body PRESENT while required, unchanged failure/cancellation at caller boundary;
applicable recovery exact original bytes with H=1. Post-commit trial has accepted
rows 1; cancellation is not rollback and does not promise Receipt application.
No new original/actor, false success, automatic financial retry or discarded
unresolved evidence. Any legitimate later terminal/retirement boundary is
separately identified, not called successful consumption. **Bindings:**
G21-01/02/03/04; no requirement to keep an explicitly terminated call alive.

## RRV21-009 — protected output and Receipt race with authority change

**Layers:** P/A; N0/N3/N7, U/I. **Original relation:** RRV2-012/013.
**Sources:** OBS Reconnection, restart and authority / Acceptance,
acknowledgment and cleanup; AUTH, PHYS, RETAIL, EXCH1, ADOPT;
CFG-05, Q-SEC-04/06/08/09, Q-RES-01/02.

Run output schedules (a) genuine revocation before protected output commitment;
(b) protected output commitment before revocation, with delayed consumer delivery
to a retired application audience. Separately run current control denial before
Receipt application as RRV21-004. Keep committed O_A independently observable.

**Expected:** (a) no protected disclosure; retained eligible body alone supplies
no current authority. (b) do not erase lawful prior output or claim it was remote
acceptance; late delivery cannot revive retired UI or populate E_B private state.
ReceiptAttempt is not ReceiptApplied; denied control leaves required eligible
body retained. O_A/history remain durable with original actor and no duplicated
effects. Fresh permitted original recovery needs actual current Master access.
**Bindings:** G21-01/02/03/04; retirement ending the call is classified separately.

## RRV21-010 — recovery within a live call versus connection/process replacement

**Layers:** P/A (T may support live-call distinction); N3/N5, U/I.
**Original relation:** RRV2-014/015/016. **Sources:** OBS Reconnection,
restart and authority; LAN, DC2/DC5/DC8, PHYS, ORIGINAL, INTENT;
REL-03/04/08/09/10, Q-RES-02/04/09/10, Q-SEC-09.

Run distinct reset trials: (a) interrupted delivery where the actual Host and
same eligible physical/session/live original call remain current; (b) explicit
same-key physical replacement that ends the old calls; (c) Client process restart
before acceptance; (d) Master process restart after durable commit/before reply.
Preserve staged O_A/body/actor in every P trial, with C_B as control.

**Expected:** only (a) can qualify same-live-call retained-body recovery, with
exact bytes/H=1. (b)–(d) never recreate/adopt old transport capability or Receipt
into a successor. After genuine trusted reattachment/fresh authentication,
authorized durable Lookup returns original R_A and one business effect. Original
native identities, pending body and actors remain; no automatic ENROLL, new
financial operation, bearer resurrection or Client writer. Old cache need not
survive restart. Record genuinely unavailable native variants, not fake passes.
**Bindings:** G21-01/03/04.

## RRV21-011 — separately attributed counter-discrepancy evidence

**Layer:** reporting gate plus actual U/I runs; no assumed cause.
**Original relation:** RRV2-023 and unchanged original counter assertion.
**Sources:** OBS Discrepancy evidence; RET conditions 1–5, OWNER;
REL-03/04/10, Q-SEC-07, Q-RES-02/11.

The separate executor identifies/runs the original frozen test unchanged and
retains its historical failure and fresh outcome. In a separate I run at the
originally relevant boundaries where reproducible, record exact result-body
custody, other actual temporary allocations/owners/releases and Global samples.
Independently record original U, supplemental U and supplemental I outcomes and
instrumentation effects. Do not read source arithmetic as a runtime reproduction.

**Expected:** every attribution names actual original/lifecycle/sample boundaries;
metadata, body and temporary sends remain separate. A proposed explanation is
established only by its real evidence, with missing reproduction/instrumentation
limits explicit. Neither v2.1.0 PASS, counter arithmetic nor failure to reproduce
under changed scheduling proves the historical cause. No original failure is
overwritten/skipped, and no #88/full-LAN completion follows absent documented
discrepancy understanding and satisfied relevant acceptance criteria.
**Binding:** G21-06; the designer has not inspected the original failure/algorithm.

## RRV21-012 — cancellation-safe exact cleanup without payload pinning

**Layers:** T, P; N3/N5, U/I. **Original relation:** RRV2-017/018.
**Sources:** OBS Acceptance, acknowledgment and cleanup; PHYS, REQUEST,
CARRIER, CURRENT2, ORIGINAL; REL-03/04/10, Q-SEC-07/08, Q-RES-04/11.

Hold a genuine accepted source borrow/send owner at a supported boundary; begin
exact owner close/cleanup, cancel only its temporary waiter, then reobserve the
same exact cleanup and release the held work. Record source request cleanup,
actual body ownership and physical cleanup separately. A successor and C_B must
remain independent. The observer itself must hold no payload owner/pinning handle
through the cleanup sample; record how that is ensured.

**Expected:** no new old-lifetime use/publication, no completed drain while
required exact owned work remains, and cancellation of a waiter does not cancel
owned cleanup. Final body release requires the applicable genuine terminal/
retirement eligibility plus settled remaining owners; request cleanup requires
its own complete borrow/clear conditions. Metadata/stopped flags are insufficient.
Failed/unknown cleanup remains incomplete, never a new authority/replacement
original or rollback of committed R_A. If the observer cannot exclude self-pinning
or name the real held owner, direct release evidence is invalid, not PASS.
**Bindings:** G21-01/02/03/04.
