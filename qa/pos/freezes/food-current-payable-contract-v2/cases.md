# FOOD current payable — public contract boundary cases v2

All outcomes: **NOT_RUN**. Design: **SOURCE_STABLE**. References C1, V1R and V1C
resolve through [README.md](README.md). Required layers identify distinct evidence,
not execution already performed. All production fixture bindings remain **UNBOUND**.

## Frozen logical inputs

Use the isolated synthetic F0/F1/F2 relationships from V1C. `O` is the current
authorized owner's open, uncollected FOOD order with only never-sent unpaid work.
Amounts below are final integer minor EGP, with no discounts, added tax or charges.

| State | Committed facts | Current amount | Preserved original economics |
| --- | --- | --- | --- |
| F0 at revision r0 | Batch A: P1/P2, one serving each at 11,000 | 22,000 | A = 22,000 |
| F1 at revision r1 | F0; stable operation C cancels only P2, unpaid and never sent | 11,000 | A = 22,000 |
| F1-new-catalog at r1 | F1; current catalog price becomes 14,000; no Add | 11,000 | A = 22,000 |
| F2 at revision r2 | F1-new-catalog; stable operation N adds P3/P4 in B at 14,000 each | 39,000 | A = 22,000; B = 28,000 |
| FZ at revision rz | A lawful open eligible empty check with the F0 original batch and both servings validly cancelled before send or collection | 0 | A = 22,000 |

`r0`, `r1`, `r2` and `rz` name committed logical revisions, not proposed wire
fields or literal version numbers. Bind actual production revisions while
preserving their state relationships. Do not assume FZ can be obtained by a
cancellation that actually closes the order.

`Q(O,p)` is the existing bounded Order selector for O and admitted page p.
`M(EGP,n)` denotes the existing valid Money representation of n minor EGP.
`G1(S,p)` is an independently bound valid version1 result for state S/page p.
`G2(S,p,x)` retains G1's existing food/kitchen/delivery meanings at that same
order/revision and supplies mandatory `currentUnpaidPayable:x`. It is a logical
fixture recipe, not a proposed JSON encoding. Bind public wire fixtures before C
execution; never treat these symbols as supplied production payloads.

Shared assertions for every successful production read:

- The current amount belongs to O and the accompanying committed revision, from
  one current Master read and the complete order. It is separate from historical
  original economics and never estimated from visible rows or a current catalog.
- Original quotation/batch identities, quantities, amounts, prices, recorded times
  and genuine source references remain intact. Existing financial observations
  remain intact, subject only to C1's optional proven-case advisory clearance.
- A read produces no reservation, issue, task, stock movement, payment, collection,
  refund, financial lock or authority grant. Existing effects in boundary fixtures
  are preserved; only new effects caused by the read must be zero.
- Refusal releases no successful protected monetary projection and performs no
  repair or business mutation. A previously displayed historical quote cannot
  become a refreshed current amount or a different-revision combined success.

## FCPV2-001 — mandatory nullable field and retained optionality

**Sources/layers:** C1 compatible protected read; C.

**Input:** Bind valid existing food/kitchen/delivery values for F2. For each of the
four combinations of kitchen absent/present and delivery absent/present, decode
and encode a version2 frame with `currentUnpaidPayable:M(EGP,39000)`; repeat with
explicit `currentUnpaidPayable:null`. Keep every other bound field unchanged.

**Expected:** All eight valid variants are accepted. Known Money retains its exact
currency and minor amount. Null retains unavailable/not-applicable meaning. A
version2 encoder includes the mandatory field even when its value is null.
Existing optional field absence/presence retains its version1 meaning. A codec
round trip cannot by itself prove either Money value was authorized by the Master.

**UNBOUND:** Concrete canonical frames, Money representation and byte-order
requirements, if any, in the existing public wire contract.

## FCPV2-002 — strict absence, unknown fields and malformed values

**Sources/layers:** C1 missing/unknown/malformed fields refuse; C.

**Input:** Starting with the bound valid F2 version2 frame, independently apply:
(a) remove `currentUnpaidPayable`; (b) remove required `food`; (c) add the previously
absent top-level field `unexpectedCurrentPayableField:true`; (d) replace the Money
token by a token disallowed by the existing Money representation; (e) remove one
required constituent from that valid Money token; (f) replace one existing valid
constituent with a value disallowed by its public contract. All unrelated bytes
and values are unchanged. The disallowed token and constituent mutations must be
bound from the existing Money contract, not guessed.

**Expected:** Every mutation refuses. A missing nullable field is not decoded as
null, zero or an old historical quote. Unknown/malformed input is not normalized,
partially accepted or displayed as successful current economics. Explicit null
from FCPV2-001 remains accepted and is not conflated with missing or malformed.

**UNBOUND:** Existing Money constituent names, invalid-token literals and refusal
payload. Cases (d)–(f) cannot execute until those exact public bindings exist.

## FCPV2-003 — version1 and legacy exact compatibility

**Sources/layers:** C1 preserved version1/legacy shapes and behavior; C, M.

**Input:** Use independent canonical pre-version2 request/result fixtures for each
supported version1 and legacy FOOD read, including null/absent/present existing
optional fields and existing financial/advisory observations. Repeat actual reads
of F0, F1 and F2 at the respective old protocol versions.

**Expected:** Each old request/result preserves its exact existing wire shape and
behavior. No `currentUnpaidPayable` field or new selector parameter is inserted
into an old result. Existing values, optionality and advisory/financial meanings
are unchanged. A version2 nullable-field requirement is not retroactively applied
to old frames. A V1 historical observation cannot be relabelled current payable.

**UNBOUND:** Independent old golden frames and actual old-read bindings. New
version2 encoder output is not an independent compatibility baseline.

## FCPV2-004 — registry advertisement and absent-version negotiation

**Sources/layers:** C1 explicitly advertised version2 and unknown on absence; C, M, P.

**Input:** Observe the actual production registry. Separately bind negotiation
fixtures for read key `sales.food.check-kitchen.read` with (a) versions {1,2},
(b) only {1}, and (c) that key absent. Request Q(O,p) for F2. Existing historical
economics are A = 22,000 and B = 28,000 in all three fixtures.

**Expected:** The actual registry explicitly advertises version2. Fixture (a)
selects version2 with the unchanged Order selector and produces current 39,000
EGP only after a valid protected read. Fixtures (b)/(c) leave current amount
unknown/not available. An old read, if otherwise admitted for its own existing
purpose, supplies only its historical/legacy meanings; neither 50,000 nor a
page-local 11,000/14,000 is substituted as current. Unsupported version2 cannot
be presumed from a local codec definition or a historical quote.

**UNBOUND:** Actual registry query, selected-request observation and admitted
legacy behavior when the entire key is absent.

## FCPV2-005 — an advertised failed version2 read has no fallback

**Sources/layers:** C1 no failed-version fallback or separate-cut combination; C, P, M.

**Input:** Advertise {1,2}; retain an old successful V1 observation of O at r0 with
A = 22,000. Set current production state F2/r2. Independently make the selected
version2 read fail by (a) transport failure before a complete reply, (b) protected
read refusal, and (c) a reply missing `currentUnpaidPayable`. Offer an otherwise
readable V1/legacy path and old cached original economics.

**Expected:** No failure selects a lower-version or legacy fallback for current
economics. No current amount is synthesized from cache, old quote or visible
rows. A successful r0 historical result cannot be combined with an r2 amount or
represented as a newly coherent version2 check. Current is unknown/unavailable
or the read is refused. If a permitted retry occurs, it remains a fresh admitted
version2 read with one coherent successful cut; it is not a version downgrade.

**UNBOUND:** Fault hooks, refusal/transport signals, request trace and permitted
same-version retry policy. No fixed automatic retry count is invented.

## FCPV2-006 — known eligible amounts preserve original economics

**Sources/layers:** C1 eligible recomputation; V1C FCUP-001–005; M, W.

**Input:** Read F0, then durably commit C and read F1, activate the 14,000 catalog
without an Add and reread, then durably commit N and read F2. Independently read
the lawfully bound FZ fixture, keeping it open, uncollected and eligible.

**Expected:** Version2 current amounts are respectively M(EGP,22000),
M(EGP,11000), M(EGP,11000), M(EGP,39000), and M(EGP,0). A remains 22,000 throughout;
B is absent before N and is exactly 28,000 after N. F2's historical contributions
sum to 50,000 without creating a new public aggregate field. Known zero in FZ
does not mean paid, waived, refunded or permission to collect. No current catalog
replacement rewrites or reprices saved A.

**UNBOUND:** Genuine production setup, cancellation/Add results and lawful FZ.

## FCPV2-007 — English/Arabic distinguish known, history, zero and unknown

**Sources/layers:** C1 shared owner-check presentation; V1C FCUP-001–006; P, W.

**Input:** In both English and Arabic, render bound successful version2 reads for
F0, F1, F2 and FZ; render an accepted unavailable projection with explicit null;
repeat the absent-version and failed-read situations of FCPV2-004/005.

**Expected:** F0 identifies current 22,000 and historical original 22,000 as
separate economic meanings even though they agree. F1 identifies current 11,000
and historical A 22,000. F2 identifies current 39,000, separate from historical
A 22,000/B 28,000; an aggregate historical display, if present, is 50,000 and is
explicitly historical. FZ displays known current zero in EGP. Null, absent-version
and failed reads never display numeric zero or any other estimated current total;
they show unknown/not available or a read refusal. No supported platform sums its
visible rows to estimate current. Presentation triggers no Send or money action.

**UNBOUND:** Exact wording/render identifiers and actual shared-check/platform
bindings. The existing v1 platform evidence remains NOT_RUN.

## FCPV2-008 — outside-scope money is null, with policy observations intact

**Sources/layers:** C1 narrow projection and unchanged financial observations;
V1C FCUP-012; M, P, W.

**Input:** Bind six separate authentic, authorized, source/history-closed fixtures
with existing quotation economics: (a) at least one sent portion, including a
page containing only never-sent rows; (b) collection-locked money; (c) paid money;
(d) unknown money; (e) closed work, including an empty closed check; (f) an actual
unresolved charge decision. Read each using version2. Each fixture's charge and
settlement observations are captured independently before the read.

**Expected:** Every accepted version2 result contains explicit
`currentUnpaidPayable:null`, not zero, a never-sent subset total or money collected.
Existing charge decisions, collection/refund facts and locks remain intact. No
sent cancellation implies an automatic waiver/refund or subtracts 11,000 merely
because preparation changed. A null projection authorizes no collection. If
authority/source closure independently fails, refuse the read rather than use
null to conceal that failure as a successful verified response.

**UNBOUND:** Lawful boundary-state creation and their existing financial contracts.
Their other monetary amounts are deliberately not invented by this freeze.

## FCPV2-009 — bounded pages retain complete-order amount and identity

**Sources/layers:** C1 complete order/one revision; V1C FCUP-006/009; M, P.

**Input:** Read F2/r2 with admitted page size one, first showing P1, separately P3
and P4; repeat an admitted small-page traversal. Preserve Q(O,p)'s existing
selector encoding. The visible active rows contribute 11,000, 14,000 and 14,000
respectively. Every read has source/history closure for the complete order.

**Expected:** Each success carries the same O/r2 identity and current
M(EGP,39000). The portion page remains bounded and does not replace the whole-order
amount with 11,000, 14,000, 25,000 or 28,000. Original A/B facts remain 22,000/28,000
with full closure despite off-page members. A new committed revision is separately
identified and cannot be silently paired with an older page as one same-cut read.

**UNBOUND:** Literal page/cursor/revision representations and empty-tail behavior.

## FCPV2-010 — wrong order, revision or currency cannot become a success

**Sources/layers:** C1 accompanying owned order/revision and genuine closure;
V1C FCUP-009/010/014; M, P.

**Input:** In isolated synthetic fault fixtures, independently make:
(a) Q(O,p)'s successful-looking protected result belong to distinct order OX,
whose current amount happens to also be 39,000; (b) an O/r2 current amount be
paired with O/r1 food/history, or O/r2 food with O/r1 current 11,000;
(c) the F2 current or required pricing lookup use an otherwise valid Money token
denominated in admitted currency X, where X differs from the genuine EGP originals.
All other values are valid. Do not alter preserved genuine original evidence.

**Expected:** Refuse release/display as a coherent current-payable check for O/r2
in every variant. Matching numerical values do not prove order identity. Mixed
revisions are not resolved by selecting one component or refreshing another read.
Wrong currency is not relabelled EGP or converted implicitly. No mismatched order
detail is disclosed through a successful response. Unrelated business state and
originals are unchanged.

**UNBOUND:** Native isolated fault/result-injection hooks, request/revision identity
binding and admitted alternative currency literal. A codec-only test cannot
establish these cross-record or authority assertions.

## FCPV2-011 — off-page missing history causes refusal, not partial or null

**Sources/layers:** C1 genuine source/history closure before release;
V1C FCUP-011/014; M.

**Input:** In separate isolated F2 fault fixtures, make a required original
quotation/price/source fact for off-page P4 missing, malformed or bound to the
wrong original identity, while the first page P1 remains readable. Request Q(O,p)
using version2. Leave all preserved genuine artifacts untouched.

**Expected:** Refuse the protected whole-order economic read. No successful
M(EGP,11000), M(EGP,25000), M(EGP,0), cached unproved M(EGP,39000) or apparently
verified null replaces failed closure. No source repair, fallback or page-local
sum occurs. This differs from an authentic closed or unknown-money fixture in
FCPV2-008 whose source/history closure succeeds and yields explicit null.

**UNBOUND:** Lawful synthetic fault custody and native read failures.

## FCPV2-012 — cancellation retries and refusals preserve the correct V2 state

**Sources/layers:** C1 ordinary unpaid pre-send recomputation; V1C FCUP-007;
M, W.

**Input:** (a) Replay C after F2, including recovery of its lost reply.
(b) From F1, submit a fresh cancellation of two eligible one-serving quantities
when only one remains. (c) From F2/r2, submit a fresh cancellation with stale
expected revision r1. Read version2 after each settled result.

**Expected:** (a) Recover C's original result without a second reduction:
current remains 39,000, A 22,000, B 28,000. (b) Refuse excessive cancellation and
retain current 11,000/A 22,000; never produce negative 11,000 or zero by clamping.
(c) Refuse stale mutation and retain current 39,000/A 22,000/B 28,000. Refused
commands do not rewrite originals or create stock/settlement effects. These
expectations do not grant sent, paid or closed work the unpaid pre-send rule.

**UNBOUND:** Cancellation wire/operation/revision binding and durable retry hooks.

## FCPV2-013 — advisory clearance is optional only for a proven eligible case

**Sources/layers:** C1 known recomputation and existing financial observations;
V1C FCUP-012; C, M.

**Input:** Read genuine eligible F1 in V1 and V2. Bind an existing advisory, if
present, attributable solely to known unpaid pre-send recomputation. Separately
read an authentic unresolved-charge fixture from FCPV2-008(f), with its existing
financial decision/observation captured before either read.

**Expected:** V1 preserves its exact existing advisory behavior. V2 may clear an
advisory caused solely by proven eligible recomputation; clearing it is permitted,
not mandatory. F1 current remains known 11,000 in either permitted V2 advisory
state. Actual unresolved charge work has null current and intact existing
financial observations. Source/history or authority failure cannot be classified
as proven eligibility to clear a decision or release an amount.

**UNBOUND:** Existing advisory representation and fixture attribution. No new
flag name or mandatory false value is invented.

## FCPV2-014 — protected informational read changes neither grants nor business state

**Sources/layers:** C1 current employee/session/device/owner authority and no
effects/authorization; V1C shared assertions and FCUP-010; M, W.

**Input:** Read F2 as its current authorized owner. Independently repeat with a
different ordinary employee, revoked session, invalid current device/authority
or superseded ownership; supply no overriding grant. Exercise admitted direct-ID,
subscription and cached-client paths. For an independently bound action currently
denied by its required Send/collection/payment/stock authority or prerequisites,
repeat the identical action request after a successful current-payable read.

**Expected:** Only currently admitted owner reads disclose 39,000 and genuine
original economics. Invalid current authority refuses disclosure, including from
old cache/subscription grants. All reads create zero new reservations, issues,
tasks, stock/money effects or financial locks. The previously denied action stays
denied without business effects; a displayed current amount or known zero cannot
supply its missing authority/prerequisites. Required existing audit/read records
are not treated as financial effects.

**UNBOUND:** Current authority/handoff/cache fixtures, denied-action contract and
native effect observations. This freeze defines no new command permission policy.
