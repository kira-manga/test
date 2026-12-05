# Native supplier workflow — cases v1

Frozen 2026-11-05 with [fixture v1](fixtures.json) and the [scope/binding
rules](README.md). **Every case, variant and platform profile: NOT RUN.**

Source keys below resolve to exact files/sections in README §5. `P` is protected
same-device production integration; `R` is a separately evidenced additional
Client/RPC run; `D` is installed/device acceptance. Product enum names, RPC method
names, ACK envelopes and scheduler states are not supplied by these case IDs.
Use actual supported typed actions, preserving the stated semantic outcomes.

## Common evidence and no-effect oracle

For each operation inspect the actual committed supplier view, original result,
captured actor/scope/semantic identity and required audit/journal/outbox history
from fresh authorized reads/connections. Count business identities, not callback
or transport-attempt totals. Record native/operation bindings before using them.

`ZERO_UNRELATED` always means zero newly created orders/sales, payments,
cash movements/drawer openings, stock movements/reservations, goods receipts,
POs/allocations, supplier invoices/settlements/advances/credits, opening supplier
obligations and fiscal documents. Monetary/stock quantity/value deltas are exactly
zero. Setup may create its authorized native/security/setup records; that is not
a purchase, sales receipt, supplier opening balance or automatically live branch.

An unavailable/denied operation discloses no partial unauthorized supplier/private
result, changes no supplier name/active flag/count and does not overwrite any
earlier committed result. Security denial/read audits may be appended. Do not
assert a fixed total for those independent events or undocumented storage rows.

## NSUP-01 — One genuine original, from setup to recovered supplier

**Layer/profile:** P L2/L3; R separate L3; D separate L4/L6. **Network:** N2.
**Fixture:** F-NATIVE-SUPPLIER, initially no suppliers or business documents.
**References:** UX-01/04/06/07; OWN-01/02; REL-04/07; CFG-07; PUR-01/02;
Q-DB-02/03/04/05, Q-SEC-03/04/09, Q-RES-02/09/10, Q-NAV-06/07,
Q-DI-02, Q-UX-06. ARCH §§5–8/11/18.1/18.5/19; DOMAIN
§§1/2.1/3/4.1–4.2/4.8/5–7; POLICY §7; SUP all headings; AUTH.

1. Perform the actual approved synthetic native provisioning/setup path. Capture
   `O,C,B,M,D,E` only from that genuine creation/activation. Reobserve the saved
   setup checkpoint/result through the supported resume/observation action.
   **Expect:** exact same originals, one setup history, supplier count 0,
   `ZERO_UNRELATED`, and no interactive employee session created merely by setup.
   Neither absent WAN nor absent standby triggers another setup or cloud lease.
2. If a supported explicit setup-result delivery ACK exists, invoke it only after
   observing that original result and record its real response. Reobserve setup.
   **Expect:** no new identity/setup business effects or employee grant. Do not
   infer business go-live. If its public contract is absent, record this specific
   observation as NOT RUN/unspecified as README §2 requires; do not fake an ACK.
3. Explicitly authenticate `E` with its genuine branch-local synthetic credential.
   Require durable credential custody and fresh Master Current before interactive
   publication. Capture `SESSION_1`. **Expect:** actual issued employee/device/
   branch identity and activated fixture grants; no inherited central or device
   business authority. Password/tokens do not appear in ordinary intent/draft,
   business result, audit or export. The credential value is not fixture output.
4. Through the named protected supplier page, request page size **1**, no cursor.
   **Expect:** real empty result, zero entries, explicit no-more continuation and
   an observed branch cut `B0`; not a stand-in for an unavailable storage/service.
   Capture the actual command's current expected-storage revision `R0` separately.
5. Prepare `K_CREATE` durably under exact `E,D,B`, with `R0`, names
   `{en: "Atlas Supplies", ar: "مستلزمات أطلس"}`, active **true**. Capture its
   real operation ID/semantic identity before dispatch; then dispatch once.
   **Expect:** committed result only after actual Master commit. Capture `S1`
   and immutable `RESULT_CREATE`, including its original affected revisions.
   Exactly one supplier creation and one
   original resolved operation/result; required original business audit/journal/
   outbox obligations are durable. `S1` belongs to the trusted `O,C,B` scope.
6. Independently request page size 1 and detail `S1` with current read authority.
   **Expect:** page has exactly `S1`, explicit no-more continuation and real branch
   cut; detail has the exact two create names and active=true. Supplier count 1.
   Immediately before the next valid command, capture its genuine current
   expected-storage revision `R1`; do not reuse a now-stale revision merely
   because it appeared in the earlier create result.
7. Prepare new `K_UPDATE` with `S1`, current `R1`, names
   `{en: "Atlas Supplies East", ar: "مستلزمات أطلس الشرقية"}`, active **false**;
   dispatch through the same production workflow. **Expect:** one update of `S1`,
   no second supplier, immutable `RESULT_UPDATE`/`R2`, and `R1` no longer a valid
   current optimistic revision. Fresh detail shows exactly the update values.
8. Prepare new `K_STALE` targeting `S1` with the saved **R1**, names
   `{en: "Stale Supplier Name", ar: "اسم مورد قديم"}`, active **true**.
   **Expect:** original optimistic-revision refusal, durably recoverable as that
   original refused result; no partial name/flag change, supplier count still 1.
   Do not silently substitute R2, retry as a new command or perform last-write-wins.
9. With current recovery permission and original ownership, explicitly look up
   `K_CREATE`, `K_UPDATE` and `K_STALE`. **Expect:** each own original committed/
   refused semantic result and original IDs/actors/revisions. `K_CREATE` does not
   acquire the update's revisions. If its result includes supplier fields they
   retain the original create values; the independent **current** detail remains
   the updated inactive supplier. Capture `RESULT_STALE` for later comparison.
10. Duplicate the exact saved `K_CREATE` input, then exact `K_UPDATE` and
    `K_STALE`, using the permitted original-operation route and fresh authority.
    **Expect:** those same original results, despite their now-stale target
    revisions; zero additional supplier creations/updates. A transport dedupe
    cache or an updated current supplier projection is not the original result.
11. Display the authorized original `RESULT_UPDATE`; explicitly acknowledge that
    displayed original through the supplier workflow. **Expect:** only its
    appropriate displayed item is cleared, not another original or unresolved
    intent. The original result/audit/outbox and supplier remain durable. Repeat
    the acknowledgement: no business effect and no clearing of another item.
12. Log out/lock the application. **Expect:** immediate loss of interactive/private
    access, pending revocation handled truthfully, and no implicit Master stop.
    Separately close the case-owned application/runtime resources through their
    actual supported lifecycle and await confirmed closure. Record which action
    stopped runtime resources; do not issue an intentional business service-stop
    and then expect its persisted stop flag to be ignored. Reopen the **same**
    originals. **Expect:** no automatic employee login, same `O,C,B,M,D,E`,
    original keys/history, no new authority epoch from ordinary restart, no
    replacement empty store and no automated supplier resubmission.
13. Explicitly reauthenticate `E`, freshly Current-verify `SESSION_2` and perform
    fresh detail and original lookups under its current independent grants.
    **Expect:** same `S1`, exact updated inactive values, exact original results
    and original operation actor/device/branch/digest. The old session/binding is
    not revived or relabelled; current recovery is a new authoritative lookup,
    not replay of an old queued response. An acknowledged display may stay cleared
    while its durable original remains available through authorized lookup.

**Exact final business result:** supplier count **1**; supplier creations **1**;
supplier updates **1**; resolved original supplier operations **3** (two committed,
one optimistic refusal); duplicates/recovery/ACK/reopen add **0** supplier effects.
All three original result identities are unchanged. `ZERO_UNRELATED` throughout.
This is not a full setup, PO, sales, backup-restore or remote transport acceptance.

## NSUP-02 — Authentication, independent grants and original ownership

**Layer/profile:** P L2/L3; R separately. **Network:** N2/N7.
**Fixture:** independent clones of the *procedure*, not files/keys, reaching
NSUP-01 step 9; make each listed policy change through genuine authorized local
activation. Other employee/branch identities must also be genuinely provisioned.
**References:** OWN-01/02; CFG-03/05/06; REL-03; Q-SEC-01/03/04/06/09.
ARCH §§5–8; DOMAIN §§2.2/4.2/5.2–5.4/6; POLICY §§1–2; SUP
**Identity and current authority**; READ; AUTH; OWNER Master-authority directive.

| Independent variant/action | Exact expected result |
| --- | --- |
| Admitted/ready device but no successful employee authentication; then failed local login | No supplier page/detail, mutation or original private result. No session becomes interactive from pairing or the denied exchange. Supplier count/values and all originals unchanged. |
| Authenticate E with **read only**; attempt update and own-original lookup | Supplier read succeeds within its scope; mutation and recovery each refuse their missing independent permission. No update, no private original-result disclosure and no grant inferred from login/read. |
| Authenticate E with **supplier administration only**; attempt page/detail and own-original lookup | Both reads and recovery refuse; the administrative grant cannot supply purchasing-read/recovery. Existing result/history unchanged. |
| E keeps a valid current login but **no supplier grants** | Account/branch/status may remain available under their own authority; all supplier operations/private projections refuse. No fabricated business gateway or healthy empty supplier success. |
| Same device signs out E and authenticates genuine `E_OTHER` with ordinary supplier grants but no supervisor recovery grant; issue E's original lookup/duplicate | Clear E's ordinary private UI. Preserve E's protected unresolved/history; deny adopting/disclosing E's original. Caller-supplied E/branch/session fields cannot convert E_OTHER into E. No relabelled operation or additional supplier effect. |
| Genuine separately provisioned `B_OTHER/E_BRANCH_OTHER` attempts access to M's B-scoped supplier/original via direct request or wrong-scope target | No inherited B permission/session, no cross-branch supplier/private result, no mutation in either branch. User-provided branch text or a known real S1 cannot establish authority. |

Refusals may use the safe error families in DOMAIN §5.4; do not require hidden
record details, a particular transport exception or a fabricated empty page.
**Final:** same supplier count 1/updated values and three original results per
fixture; **zero** accepted additional supplier mutations and `ZERO_UNRELATED`.

## NSUP-03 — Real concurrent originals, optimistic conflict and semantic mismatch

**Layer/profile:** P L2/L3/L5; R separately. **Network:** N2/N4.
**Fixture:** variant 1 starts with K_CREATE durably prepared after NSUP-01 step 4
but **before its first dispatch**; variants 2–3 independently reach step 6.
**References:** REL-04/10; PUR-04 (shared command invariant only);
Q-DB-03/05, Q-RES-01/02. DOMAIN §§5.1–5.4/7; SUP
**Data and persistence**; QUALITY §5.

1. **Same original concurrently:** arrange two first attempts of exactly `K_CREATE`
   with its original payload/actor/revision, using real fresh current authority.
   Include duplicate arrival after the original response-path cache is gone.
   **Expect:** one S1, one original create result and one logical set of original
   business effects/audit/journal/outbox obligations, not one per attempt.
2. **Changed semantic input under the same ID:** resend saved `K_CREATE` but flip
   active to false, without changing its operation ID. **Expect:** semantic
   mismatch/conflict (or access refusal if authority is independently invalid),
   not a new update/success. Original create result/actor/digest stays unchanged.
   In this authorized variant, final supplier is the original active=true values.
3. **Two different originals compete:** prepare `K_RACE_A` and `K_RACE_B` with
   distinct IDs and the same saved current R1. A requests the fixture's race-A
   names/active=true; B requests race-B names/active=false. Release both across a
   recorded barrier at the actual production commit boundary.
   **Expect exactly one of two enumerated outcomes:** A commits and B has an
   optimistic refusal, final names=A/active=true; **or** B commits and A has an
   optimistic refusal, final names=B/active=false. There is no mixed-language
   result, two successful updates, last-write-wins second update or partial loser.
   Look up both originals and retry the loser unchanged: the original refusal
   stays refused, not a delayed update against a refreshed revision.

Variant 3 final: supplier count **1**; total accepted supplier effects **2**
(one create, one update); three resolved original supplier results (create,
winner, loser). Loser effect count **0**. All variants: `ZERO_UNRELATED`.
Use barriers/observable durable cuts, not sleeps or a stub returning chosen codes.

## NSUP-04 — Lost original delivery, restart, fresh lookup and precise ACK

**Layer/profile:** P L2/L3/L5; R separately. **Network:** N2 plus N3/N4/N5.
**Fixture:** NSUP-01 through durable preparation of K_CREATE, before dispatch.
**References:** OWN-02; REL-03/04/07/10; UX-06; CFG-07; PUR-16 (recovery
principle only); Q-DB-02/03/04, Q-SEC-04/09, Q-RES-02/04/09/10,
Q-NAV-06/07. ARCH §§8/11/18.1/18.5; DOMAIN §§4.2/5.1–5.4/7;
SUP **Identity and current authority**, **Data and persistence**; AUTH; PHYS.

1. Dispatch K_CREATE. Confirm the actual durable Master cut independently, then
   prevent client consumption of its result. Run separate variants for **lost
   response** and **received but undecodable result** at boundaries that actually
   decode results (R, or a P boundary with a real codec). Do not invent a codec
   layer in a direct protected adapter. **Expect:** one committed
   supplier at the Master; local delivery remains uncertain, with the exact
   original discoverable in its genuine intent owner. Neither failure proves
   rejection or authoritative absence; no replacement supplier operation is made.
2. Close/terminate and reopen the supported case-owned application/runtime
   lifetimes without deleting their stores or selecting a replacement native
   owner. **Expect:** same originals/history and no automatic employee login or
   supplier resubmission. Observe uncertainty before explicit recovery.
3. Explicitly authenticate E afresh, persist its issued credential under the same
   device/branch owner and freshly verify Current. Reject a delayed old-session
   queued reply as current publication; it cannot revive the old attachment or
   erase the unresolved original merely because its bytes decode.
4. Explicitly look up the saved K_CREATE with fresh current recovery authority.
   **Expect:** exact original committed result/S1/actor/digest/revision and one
   supplier. A new session permits a new authorized lookup, not rebinding the old
   session/physical delivery. If that lookup is itself lost, keep uncertainty;
   do not infer absence or automatically issue a new create.
5. Display that genuinely recovered original. Attempt acknowledgement of an
   unrelated original before acknowledging K_CREATE itself. **Expect:** wrong
   acknowledgement cannot clear K_CREATE or another unresolved operation. Correct
   explicit ACK clears only its appropriate displayed original, never the Master
   original business history/outbox. Repeating the ACK adds zero business effects.
6. Reopen again and explicitly log in before fresh lookup. **Expect:** acknowledged
   display state does not resurrect an interactive session or discard authoritative
   result history; exact original result remains recoverable within current grants.

**Final:** supplier count **1**, create effects **1**, original create result
**1**, additional supplier effects from retries/lookup/ACK/reopen **0**;
`ZERO_UNRELATED`. No claim of an actual remote receipt from output commitment.

## NSUP-05 — Storage failures cannot be success or fabricated absence

**Layer/profile:** P L2/L3/L5; R separately. **Network:** N2/N5.
**Fixture:** independent prefix ending immediately before K_CREATE preparation.
**References:** REL-04/10; UX-06; Q-DB-02/03/04/06, Q-RES-02/09.
DOMAIN §§3/4.2/5.2–5.4/7; ARCH §11; SUP **Data and persistence**; AUTH
**Authentication and custody**; QUALITY §§2/7/10.

| Real failure cut | Exact expected outcome |
| --- | --- |
| Genuine intent-owner storage cannot durably stage the original before first dispatch | No dispatch of unstaged mutation and no claimed success. Master supplier count/effects remain 0. Preserve any genuinely recorded uncertainty; missing files do not authorize a replacement empty intent history. |
| Actual Master transaction fails before durable commit, with rollback/completion settling before the independent check | Supplier count/effects 0; no committed result or orphan committed business audit/outbox/effect subset. Client has no false success. Only a fresh qualified authoritative lookup may establish absence; an unresolved handler must not be permanently cached as absent. |
| Master durably commits, but genuine client intent/result storage fails before retaining the returned result | Supplier count/create effects 1 and original result/audit/outbox durable at Master. Client reports unavailability/uncertainty, preserves original history and follows NSUP-04 fresh original lookup after store recovery. It does not roll back the supplier or claim a clean unused journal. |

Where a current authoritative lookup genuinely establishes absence, continuation
may submit only that same saved original if the existing public workflow permits
it. Do not weaken its initial-dispatch/continuation checks, inject caller-generated
absence, or require resubmission when the production contract does not authorize
it. A later permitted first commit then yields one supplier/result/effect set.
All cuts retain original actor/semantic identity and `ZERO_UNRELATED`.

## NSUP-06 — Interrupted setup, native custody refusal and confirmed close

**Layer/profile:** P genuine native L2/L3/L5; R additional custody separately;
D for OS/physical lifecycle. **Network:** N2/N5.
**Fixture:** independent fresh synthetic native allocations; no historical or
other fixture's files/keys are reused. Preserve interrupted allocation in place.
**References:** UX-01/04; REL-07/09/10; Q-DB-02/05/06/10,
Q-SEC-03/08/09, Q-RES-09/10, Q-UX-06. DOMAIN §§1/3/4.1–4.2;
ARCH §§18.1/18.5/19; SUP **Data and persistence**; AUTH
**Authentication and custody**, **Lifetime and retirement**,
**Explicit native credential disposition**; PHYS **Observable requirements**.

1. Interrupt legitimate setup after an actual saved checkpoint/original is
   established but before final observation. Resume through its supported action.
   **Expect:** same saved original identities/checkpoint/result and no second
   native allocation or duplicate setup/business effects. Capture a fact only
   when genuine durable creation has established it; do not invent an unseen ID.
2. Against a retained existing original, make its case-owned native history/key
   access absent, corrupt or unavailable via a bounded real storage failure.
   Attempt existing-only reopen. **Expect:** truthful refusal/recovery-required
   behavior; no new key, replacement credential/intent history, empty successful
   supplier page or automatic login. Uncertain original remains owned/discoverable.
   A different genuine owner with similar display names is not a matching reopen.
3. R only, where the public additional-device choice exists: `ENROLL` of an
   existing/uncertain allocation refuses; `REOPEN` does not create missing history;
   `RECOVER` completes only that original's genuine native-fenced pending write.
   Retain the selected disposition on retry. A missing choice is transport-only,
   not silent enrollment/authentication. Do not demand these action names of an
   unrelated same-device setup API or invent a pending-write proof.
4. Start actual owned close; interrupt its caller or cause native close to remain
   incomplete. **Expect:** interactive/new protected work is unavailable; unknown
   close is not confirmed closure, does not authorize a replacement owner and
   does not discard pending operations/credentials before cleanup settles.
   Reobserve/retry only the same exact close target. After actual confirmed close,
   reopen the original through its allowed path, then explicitly reauthenticate.
   In R, teardown never closes a same-key successor in place of the captured
   physical lifetime. Local login retirement remains irreversible if close failed.

**Exact business effects:** setup-only variants keep supplier/business counts 0.
If variant 4 starts from the NSUP-04 committed/pending original, that same one
supplier/result survives and no new supplier effect occurs. `ZERO_UNRELATED`.
No full backup restore, hardware key portability or power-loss claim is made.

## NSUP-07 — Current authority fences commit and private delivery

**Layer/profile:** P L2/L3/L5; R separately with real physical/output ordering.
**Network:** N2/N7, optionally N3 for missed notification.
**Fixture:** NSUP-01 through step 6; authorized independent policy/session
administrator. E's UI deliberately misses the notification; its cached grant is
not changed to make the assertion succeed.
**References:** CFG-03/05/06/07; OWN-02; Q-SEC-04/06/09, Q-RES-01/02.
ARCH §§7–8/11; DOMAIN §§5.2–5.4/6; POLICY §§1–2; SUP **Identity and
current authority**; READ; AUTH **Disclosure and acceptance**; OWNER.

| Barrier/order using genuine activated authority | Exact observable outcome |
| --- | --- |
| Read is in flight; revoke purchasing-read before private output commitment | No private supplier fields/partial page/detail reaches the now-unauthorized response owner. Supplier/result/business effects unchanged. Identity/status is not silently promoted to supplier-read authority. |
| Mutation prepared/authorized but not committed; revoke E's session before the business commit boundary | No new supplier update/partial names/flag effects from that attempt. Stale cached policy and an existing RPC session cannot authorize commit. Original created supplier remains active=true with create names. |
| Mutation commits first, then all supplier grants are revoked before its private result output commits | Exactly one update remains durable with its original actor/result/audit/outbox; no undo. Old in-flight delivery, duplicate/control and explicit original lookup disclose no now-unauthorized private result. After legitimate recovery grant restoration and fresh current authentication, explicit lookup returns that exact committed result without another update. |
| Original lookup is in flight; remove its current recovery grant before private output commitment | No original private result or partial recovery projection is disclosed, even if E still has purchasing-read or administration. Original committed result remains durable and attributed to E. |

For an output already committed while authorized, later revocation is not a
retroactive undelivery or a remote receipt. Record the actual boundary/order; do
not choose a passing schedule by observing the winner after the fact. Current
device/session denial must likewise prevent new protected execution/disclosure;
a transport reconnect alone is not fresh authority.

**Counts:** denied read/lookup/precommit mutation add **0** supplier effects.
Commit-first variant has supplier count **1**, total supplier effects **2** (one
create, one update), irrespective of withheld delivery/recovery. `ZERO_UNRELATED`.

## NSUP-08 — Small precise names/pages and truthful malformed boundaries

**Layer/profile:** P L2/L3; R separately, including actual outer codec limits.
**Network:** N2, N4 for malformed delivery, N7 for revision change.
**References:** CFG-06; REL-10; Q-DB-07 (bounded correctness, not P2 performance),
Q-SEC-07/08. DOMAIN §§2.1/5.4/6; SUP **Data and persistence**,
**Compatibility and verification**; READ.

1. Independently create a supplier with an English name of exactly **160 ASCII
   `A` characters**, fixture Arabic name, active=true. **Expect:** accepted valid
   boundary; one supplier, exact untruncated name and one original result/effect.
2. On independent pristine variants, use **161 ASCII `A` characters**, or
   `Atlas\u000aSupplies` with an actual U+000A control character. **Expect:** safe
   input refusal/unavailability, supplier count/effects 0, no partial row/name
   truncation, no false successful empty result. No durable business rejection
   record is demanded for a malformed request never admitted for execution.
3. Create S1 and S2 legitimately with the two fixture name pairs, active=true.
   Request pages of size **1**, following the returned continuation exactly.
   With no supplier/policy change, **expect:** exactly two unique supplier IDs
   across two nonempty pages, each bounded to one entry, truthful reported branch
   cuts, explicit continuation after page 1 and explicit completion after
   page 2. No invented ordering rule; the stable server order cannot omit/repeat
   either supplier. Both detail records have their exact fixture names/IDs. An
   unchanged cut must actually be coherent; a genuine intervening security/audit
   transaction is not suppressed or hidden to manufacture equal revision numbers.
4. Repeat from a fresh first page, but commit one legitimate update before using
   its continuation. **Expect:** a changed revision explicitly reported on the
   next page, or truthful stale/expired-cursor refusal with a fresh-query route.
   A documented genuinely retained same-cut snapshot is also coherent only if
   independent evidence verifies that both pages remain at that original cut;
   an old revision label on new supplier data is not such evidence.
   Never label the mixed cuts one immutable unchanged report or return empty
   complete success to hide the change.
5. Submit page sizes **0** and **51**, malformed supplier identity and an unsupported
   query version through actual boundary validation. **Expect:** bounded safe
   refusal/unavailability, no private partial result, no supplier/business effect.
   Do not silently clamp an invalid bound or advertise unsupported capability.
   On genuine stored-data/decoder failure use the same no-empty-success rule;
   a decoder failure is not authenticated absence or a permitted retry identity.

`ZERO_UNRELATED` for every variant. Supplier mutation counts are exactly the
explicit valid creates/one revision-change update; all reads/refusals add zero.
R records actual complete encoded byte length/finite limit without changing the
160-character domain limit, truncating data or treating DTO decoding as authority.
This bounded case is not a load test or qualification of every codec variant.
