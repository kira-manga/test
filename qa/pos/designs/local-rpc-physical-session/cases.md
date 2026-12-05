# Frozen cases — physical-session v1

Status: **FROZEN v1; all cases NOT RUN**. Inputs are in `fixtures.json`.

## Oracle conventions

`L-A` and `L-B` name different SDK-owned physical lifetimes; their labels are
not serialization fields, lookup keys or authority. `X-A` and `X-B` are contexts
whose association with those lifetimes must come from the SDK's real callback in
a genuine run. Both lifetimes deliberately have the same peer fingerprint and
SDK generation. `S-A0` is the original employee authentication session;
`S-A1` is its rotated issuance identity, not a new unrelated work-session
lineage. POS session generation and SDK generation are distinct fields.

Controlled fixtures may expose currentness, principal and close completion
outcomes to isolate a boundary. They cannot authenticate a native peer, fabricate
an SDK callback capability or prove real revocation/commit ordering. A genuine
run must create only SDK-permitted lifetimes and schedules. If the real SDK
retires `L-A` when `L-B` appears, retain the original callback context and assert
refusal; do not force the old connection to remain current.

"Refuse" means no accepting identity or private handler/resource access, no
private payload release and zero new order, sale, tender/cash, stock, preparation
or operation-result effects from the rejected request. Security audit/revocation
and required cleanup are not business mutations. No denied request may repeat or
retag an existing operation. Evidence contains no bearer contents, credential
values, private exception details or unauthorized business data.

"Confirmed close" means the SDK/native outcome confirms teardown of `L-A`.
"Failed/incomplete" preserves the actual failed or unconfirmed outcome; it
is never a synonym for confirmed. Local unavailable state does not establish
physical closure. These are semantic assertions, not invented API enum names.

All scheduling points below require an explicit observable barrier or bounded
completion condition; a sleep or retry-until-green is not a race oracle.

## PHS-01 — verified original callback context

- **Sources:** PHYSICAL Observable requirements 1–5; IDENTITY Required behavior
  2–6; ARCH §§5, 7; QUALITY Q-SEC-01/02/03.
- **Layer/profile:** L1 bounded identity; required L3 real callback/native/LAN.
  All supported targets; N1/N2.
- **Fixture/actions:** Use `original`, verified interactive `S-A0`, trusted `X-A`
  for `L-A`, matching admitted device/branch/peer and a positive 30-second SDK
  bound. Establish the binding and repeat an identity attempt using `X-A` while
  original credentials and qualified native evidence are current.
- **Expected:** The exact original identity may be returned. Its employee,
  session, device, branch, POS generation, admission revision and physical
  lifetime remain those captured at binding. No business result or private
  resource permission follows merely from this check. No cloud prerequisite.

## PHS-02 — missing or conflicting physical binding evidence

- **Sources:** PHYSICAL Observable requirements 1–2, 5; IDENTITY Required
  behavior 2, 5–6; ARCH §5; QUALITY Q-SEC-01/04/09.
- **Layer/profile:** L1; required L3 association evidence. All targets; N1/N2.
- **Fixture/actions:** Independently attempt binding for every
  `binding_refusal_variants` entry: absent callback lifetime; absent trusted
  peer; different fingerprint; `L-A` paired with the peer/context of same-key
  successor `L-B`; descriptor-only evidence; body/discovery evidence only.
- **Expected for every variant:** Refuse. No live bounded login or retained
  owned credential remains from the failed binding; caller-owned credentials
  remain caller-owned. Correct body IDs, labels or repeated generation cannot
  repair missing/conflicting trusted evidence. Rejected business deltas are zero.

## PHS-03 — same-key, repeated-generation successor isolation

- **Sources:** PHYSICAL Observable requirements 2–4; IDENTITY Required behavior
  3, 5–6; TECH §8; QUALITY Q-SEC-01/04/09, Q-RES-04.
- **Layer/profile:** L1 exact-context boundary; required L3/L5 genuine callback
  reconnect. All targets; N3/N4.
- **Fixture/actions:** Bind `S-A0` to `X-A/L-A`. Produce `X-B/L-B`, with the same
  admitted device key, fingerprint and SDK generation as `L-A`. For each
  `successor_attempts` entry use the original binding with `X-B`: identity check,
  original request execution, private result delivery, and control/status access.
  Include bodies naming all original IDs and a latest-peer descriptor naming B.
- **Expected:** Every successor attempt refuses adoption of the original bound
  login, request and disclosure/control context. The binding remains original;
  no permission/recovery grant or private payload passes to B. If A is now
  native-noncurrent, A also refuses. A separately authorized fresh B login is
  independent and cannot inherit A's pending operation or delivery rights.

## PHS-04 — exact scoped handler and operation context

- **Sources:** PHYSICAL Observable requirements 1, 3, 5; IDENTITY Required
  behavior 1, 8; ARCH §§5, 7; QUALITY Q-SEC-01/04/06.
- **Layer/profile:** L1 access boundary; required L3 real scoped registration and
  private handler dispatch. All targets; N1/N2/N4.
- **Fixture/actions:** With a binding for `X-A/L-A`, independently attempt entry
  using each `handler_refusal_variants` entry: no scoped login; no physical
  context; descriptor-only legacy/device entry; original scoped login plus
  `X-B`; operation originally captured under `X-A` with delivery/control context
  `X-B`. Use otherwise valid original IDs and a valid employee credential.
- **Expected:** No such entry can access/adopt the physical login or enter its
  private handler. A legacy/unscoped surface may be absent; if exposed, it must
  be ineligible for adoption. Zero private disclosure and rejected business
  deltas. Exact `X-A` entry still requires its current original identity and
  independent current Master resource checks; scoping does not supply them.

## PHS-05 — retained credentials and immutable original employee login

- **Sources:** IDENTITY Required behavior 3, 5, 7; PHYSICAL Observable
  requirements 4, 6; QUALITY Q-SEC-03/04/08.
- **Layer/profile:** L1 ownership boundary; L3 retention/privacy qualification.
  All targets; N1/N2.
- **Fixture/actions:** Bind from caller-owned mutable synthetic credential
  storage. After binding, change that caller storage and caller-side employee,
  session and scope labels to the successor fixture. Attempt authorization with
  exact `X-A`; the authoritative source still validates the captured original.
  Observe source-input ownership without recording secret bytes. Retire A.
- **Expected:** Source calls never receive the caller's mutable secret object.
  The successful check, if all original authority is current, names `S-A0` and
  employee A, not caller-edited labels or B. The private retained copy is
  nonserializable/redacted and released on retirement. Retirement does not
  overwrite caller-owned storage. The original binding never changes identity.

## PHS-06 — recheck current original principal on every attempt

- **Sources:** IDENTITY Required behavior 3, 5; PHYSICAL Observable requirement
  4; ARCH §7; BLUEPRINT §4.2; QUALITY Q-SEC-03/04/06/09.
- **Layer/profile:** L1 identity checks; required L2/L3 actual Master session
  registry and native integration. All targets; N1/N2/N7.
- **Fixture/actions:** Start each variant with a valid binding for `X-A/L-A` and
  one successful original check. Apply one `principal_refusal_variants` change
  in the current authoritative source, then attempt again with original context
  and all original body IDs. Independently test null, revoked session, disabled
  employee, expired session, wrong-purpose service credential, changed employee,
  session, device, branch, POS generation or admission revision.
- **Expected for every variant:** Refuse after the changed state is effective.
  Old positive results/permission hints do not preserve authority. A returned
  successor identity is a mismatch, not a rebind. Rejected business/disclosure
  deltas are zero. Retirement or refusal never rewrites historical actors.

## PHS-07 — finite bound and qualified native currentness

- **Sources:** IDENTITY Required behavior 4–6; PHYSICAL Observable requirements
  2, 4; QUALITY Q-SEC-01/03, Q-RES-04/12.
- **Layer/profile:** L1 trusted-clock/currentness boundary; required L3 native
  expiry and continuity. All targets; N1/N2/N3.
- **Fixture/actions:** Independently reject `invalid_sdk_bounds`: unspecified,
  zero, negative and infinite. With a valid 30-second SDK bound, exercise
  `currentness_refusal_variants`: missing current native evidence, changed peer,
  changed lifetime, native-not-current, and continuity-not-qualified. Finally
  use the two finite `expiry_windows` without changing captured identity.
- **Expected:** Every invalid bound or unqualified currentness attempt refuses;
  the SDK's infinite default is never inherited. In the native-first window,
  time 19 is eligible for an identity check and time 20 refuses (native expiry),
  even though the SDK deadline is 30. In the SDK-first window, time 29 is
  eligible and time 30 refuses even if native expiry is 60. These eligibility
  assertions still confer no resource permission. Deadlines are trusted fixture
  states, not body timestamps or invented native clock APIs.

## PHS-08 — fresh identity is insufficient for current resource authority

- **Sources:** PHYSICAL Observable requirement 4; IDENTITY Required behavior 8;
  ARCH §7; OPS §2; acceptance OWN-03, CFG-05/06; QUALITY Q-SEC-06.
- **Layer/profile:** Required L2 production Master policy/resource authorization
  and independent reads; required L3 protected RPC boundary. All Master/client
  targets; N1/N2/N7.
- **Fixture/actions:** Keep `S-A0`, `X-A/L-A` and original identity current. A
  protected original owner/resource action is initially permitted. Apply a
  current local policy deny for it, without altering employee/session/device/
  branch/admission identity. After activation, perform a fresh identity check
  and request the denied resource through direct ID/read or operation entry.
- **Expected:** Identity may remain valid; resource access/operation is denied
  by the current Master. No cached permission, client hint or successful check
  overrides the deny. No unauthorized fields or business mutations. A lost UI
  notification cannot preserve rights. Already committed original effects and
  actors remain intact. A mocked policy/source result is insufficient evidence.

## PHS-09 — renewal and account switch preserve original context/evidence

- **Sources:** RENEWAL Existing API contract and Authority and verification
  limits; PHYSICAL Observable requirements 3–4, 8; ARCH §§7–8; BLUEPRINT §4.2;
  acceptance OWN-02, CASH-06, UX-06/07; QUALITY Q-SEC-03/04, Q-RES-02/10.
- **Layer/profile:** Required L2 durable Master rotation/session and pending
  records; L3 callback/native, L4 UI generation isolation. All targets; N2/N4/N5.
- **Fixture/actions:** Independently use `session_transition_variants`:
  successful S-A0→S-A1 rotation; lost/ambiguous refresh reply; A logout followed
  by B login on the same admitted device. Keep A's unresolved original operation
  in the protected journal. Attempt to use A's binding with the successor
  employee/session or `X-B`, including late original replies/events.
- **Expected:** No transition adopts A's binding. Known rotation changes both
  token/session issuance identities transactionally but retains employee A,
  device, branch and the original 60-second work deadline/lineage; authoritative
  durable records must prove it. Original pending operation/actor/session
  evidence stays pinned to S-A0. Ambiguous refresh is not successful renewal and
  cannot trigger automatic business repeat. B sees B's permitted workspace;
  A's private UI/tokens and late events do not appear under B. No new sale,
  stock/cash effect or custody transfer. Fresh sessions/contexts alone grant no
  cross-lifetime recovery of A's original operation.

## PHS-10 — immediate irreversible retirement before closure completion

- **Sources:** PHYSICAL Observable requirements 6–7; IDENTITY Required behavior
  6–7; ARCH §8; QUALITY Q-SEC-03/04/08.
- **Layer/profile:** L1 owned-cleanup boundary; required L3 genuine SDK session
  revocation/close. All targets; N1/N2/N5.
- **Fixture/actions:** Bind A, request retirement and hold the exact native
  close outcome pending using a declared observable fixture. Once retirement is
  accepted, attempt original identity/handler/delivery/control access while
  closure is still pending. Observe retained credential ownership and original
  SDK application-session authority before releasing close completion.
- **Expected:** Local A is irreversibly unavailable, with no retained owned
  credential copy, before any physical closure confirmation. Original SDK
  application-session authority is revoked rather than left accepting while
  close awaits completion. All new original access refuses. Pending close is
  reported as pending/closing/incomplete, never confirmed. Caller-owned secrets
  remain caller-owned. A pending or failed close cannot restore local identity.

## PHS-11 — confirmed close targets only the captured lifetime

- **Sources:** PHYSICAL Observable requirements 2–3, 6–7; IDENTITY Required
  behavior 3, 6; QUALITY Q-SEC-01/04/09, Q-RES-04.
- **Layer/profile:** L1 target/outcome boundary; required L3/L5 real close
  acknowledgement with reconnect. All targets; N3/N4.
- **Fixture/actions:** Capture `L-A` and then obtain same-key/repeated-generation
  `L-B`. Retire A with `confirmed_original` close outcome. Observe the exact
  lifetime addressed and acknowledged by the SDK/native result. Retire A again
  and let the SDK reobserve its retained cleanup outcome.
- **Expected:** Confirmed teardown names `L-A`; no latest-fingerprint lookup or
  repeated generation substitutes B. B is not targeted/closed/revoked by A's
  retirement. Repeated retirement remains directed at A and does not start a
  replacement lifetime or create a live login. Only an actual exact-A confirmed
  outcome permits a confirmed-close claim. Do not impose a fabricated SDK call
  count: repeated observation of the same owned outcome is allowed.

## PHS-12 — failed, missing or incomplete native close stays distinct

- **Sources:** PHYSICAL Observable requirements 6–7; IDENTITY Required behavior
  6; QUALITY Q-SEC-01/03, Q-RES-04/10.
- **Layer/profile:** L1 failure/outcome boundary; required L3 genuine close
  failure/acknowledgement semantics. All targets; N3/N5.
- **Fixture/actions:** Independently retire A using each
  `unconfirmed_close_variants`: retained terminal close failure; open/closing
  without confirmation at the bounded observation point; B independently
  confirmed closed while A remains unconfirmed. Repeat retirement and authorize
  again. Keep B independently present where supported.
- **Expected:** A remains locally retired with its copy erased and original SDK
  application session revoked. Actual failure stays failed; absence of exact-A
  confirmation stays incomplete/open/closing as observed. None becomes confirmed
  merely because a local function returned or A disappeared from discovery.
  Repeat retirement retains the exact target and reobserves the actual retained
  outcome; it does not switch to B or resurrect A. Terminal-failure fixtures
  continue to report failure. B's confirmation cannot confirm A's teardown.

## PHS-13 — caller cancellation does not interrupt owned retirement cleanup

- **Sources:** PHYSICAL Observable requirements 6–7; IDENTITY Required behavior
  6–7; QUALITY Q-SEC-03/04, N5 and §3 scheduler rules.
- **Layer/profile:** L1 cancellation ownership; required L3 SDK/native cleanup.
  All targets; N3/N5.
- **Fixture/actions:** Request A retirement; after the retirement target is
  accepted, cancel the caller while exact-A close is pending. Independently use
  `cleanup_after_caller_cancellation`: eventual confirmed A close and retained
  terminal close failure. Release the declared outcome and reobserve retirement
  from another caller.
- **Expected:** Caller cancellation cannot interrupt owned credential erasure,
  original SDK application-session revocation or exact-A native cleanup. Local A
  never revives. The independent observer sees the actual retained result:
  confirmed in the first variant; failed/incomplete in the second. No different
  target or accepting fallback. This case does not claim that caller cancellation
  before a retirement request is accepted creates an owned retirement operation.

## PHS-14 — authorization/binding cancellation and private local failures

- **Sources:** IDENTITY Required behavior 6–7; PHYSICAL Observable requirements
  4, 6–7; ARCH §6; QUALITY Q-SEC-03/08, §3.
- **Layer/profile:** L1 error/secret boundary; L3 production error disclosure.
  All targets; N1/N2/N5.
- **Fixture/actions:** Independently cancel an in-progress authoritative binding
  check, cancel an in-progress authorization check on A, and raise a private
  local source/currentness error. In the failed-binding variant observe its
  retained credential ownership; after an existing binding is retired observe
  erasure and refusal again. Inspect public typed result/diagnostic output.
- **Expected:** Cancellation propagates and is not converted to an accepting
  identity or successful result. Local errors fail closed and expose no private
  source diagnostic or bearer. A failed binding releases its owned retained
  copy; caller-owned secret is neither transferred nor erased by that failure.
  An already retired binding remains unavailable. This does not invent an
  automatic retirement requirement for every transient source error; owned
  cleanup, once retirement is accepted, follows PHS-10 through PHS-13.

## PHS-15 — retirement preserves committed and unresolved originals

- **Sources:** PHYSICAL Observable requirement 8; RENEWAL Existing API contract;
  ARCH §§7–8; BLUEPRINT §4.2; acceptance CASH-06, PAY-04, REL-03/04, UX-06/07;
  QUALITY §5, Q-RES-02/09/10.
- **Layer/profile:** Required L2 real production operation/result, cash/stock,
  journal/audit/outbox and fresh independent reads; L3/L5 native close plus lost
  reply/restart; L4 UI isolation. All targets; N2/N3/N4/N5.
- **Fixture/actions:** Independently prepare `business_originals` variants:
  one EGP 100 cash sale of one unit committed with reply lost, and actual EGP 100
  payment attestation with no known committed POS outcome. Retire A under both
  confirmed and failed/incomplete close outcomes; log in B/reconnect/restart
  through the supported local path. Inspect original evidence and totals;
  attempt automatic resubmission/retagging under B and verify it is disallowed.
- **Expected, committed-original variant:** From EGP 1,000 drawer opening and
  stock 10, the one committed sale leaves cash EGP 1,100 (100,000 + 10,000 =
  110,000 minor units), stock 9 (10 − 1), exactly one sale/tender/result and
  original employee A/S-A0/device/operation attribution. Closing A causes zero
  further business deltas and no rollback/relabelled collection.
- **Expected, physically-paid-unresolved variant:** The protected original
  operation, actor, historical session and EGP 100 attestation remain unresolved
  until a valid original/scoped recovery path establishes its outcome. The
  fixture's known precommit ledger stays cash EGP 1,000, stock 10, zero sale and
  no invented committed result. Actual payment evidence is not erased or used
  to instruct another charge. No automatic business repeat under B.
- **Expected for both:** Closure does not prove that an earlier response was
  undelivered, cancel host-owned business work or discard pending physical/
  operation evidence. The Master remains available for unrelated authorized
  work. Native retirement grants B no cross-lifetime recovery permission.
  Durable outcomes are established by real Master reads, not callback return
  values, an in-memory journal or a successful close alone.

## Required deeper genuine-native/RPC verification

These are required evidence slots in addition to controlled cases. Each is
`NOT RUN`; lack of its prerequisite is `BLOCKED`, never a controlled-test PASS.

| Slot | Cases / original gates | Prerequisites and unchanged required assertions |
| --- | --- | --- |
| NATIVE-ASSOCIATION | PHS-01–04, 07; Q-SEC-01/02/04/09 | Genuine official SDK authenticated callbacks, real protected POS native admission and durable device trust. Create original and same-key successor through supported SDK transitions, including a repeated-generation boundary where supported. Observe exact callback/lifetime association and refusal; descriptors, body IDs and controlled peer seams prove neither admission nor currentness. If a repeated generation cannot be produced, retain that specific variant as unrun/blocked and separately verify ordinary genuine reconnect. |
| NATIVE-RETIREMENT | PHS-10–14; Q-SEC-01/03/04, Q-RES-04/10 | Real original SDK application session and exact physical close/await result; a supported close-failure or delayed-confirmation condition. Local erasure/refusal and original SDK revocation hold while native close is pending or failed. Caller cancellation cannot stop owned cleanup; repeat retirement remains exact-A. Confirmed versus failed/incomplete must be observed from actual native outcome, including same-key successor isolation. |
| MASTER-AUTHORITY | PHS-06, 08–09, 15; Q-SEC-03/04/06, Q-RES-02/09/10 | Real production Master registry, rotation lineage, policy activation, resource checks, durable pending/result/audit/ledger records and independent committed reads. Each new protected attempt checks current original authority; changed identity is refused. Identity/currentness/close success cannot establish permission, lineage, persistence or recovery rights. |
| COMMIT-DISCLOSURE-ORDER | PHS-03–04, 08, 10–15; Q-SEC-06/09, Q-RES-01/02 | Real protected request, transaction/result and outbound-delivery paths with explicit revocation/commit/dispatch barriers. If revocation wins the required authorization cut, refuse new unauthorized effects/disclosure. If an original business result was already committed, retain that result once with original attribution. Observe actual SDK revocation and current Master resource ordering; closing a connection alone does not prove nondelivery or authorize rollback. No acceptance fallback or sensitive serving claim without this evidence. |
| RPC-REPLAY-RESTART | PHS-03–04, 09, 11–15; Q-SEC-02/07/08/09, Q-RES-02/04/09/13 | Actual authenticated LAN RPC, scoped private registrations and durable production operations. Exercise duplicated/reordered/truncated delivery, original IDs with changed payload, lost response/status/control, reconnect and process restart. Preserve one original outcome/effect/actor, refuse successor adoption and unauthorized error/status disclosure, and keep malformed/denied requests effect-free. A transport request ID is not a durable operation ID. |
| PLATFORM-INSTALLATION | Applicable cases; QUALITY §§4.3, 14; REL-01/03/07, UX-06/07 | Named Windows/macOS/Android/iPhone/iPad packages, native provider, supported minimum OS/architecture, Master/client roles, local-network permission/denial, lifecycle and reconnect prerequisites. Preserve the same identity/cleanup/evidence assertions through the platform's supported lifecycle. Physical iPhone/iPad qualify separately; emulator/simulator/physical campaigns are #63 and owner acceptance #61. Pending execution is not product readiness. |

Minimum OS/device/provider selection, legally constructible SDK native fixtures,
actual exact-close evidence, typed-result mappings and production persistence/
ordering hooks must be recorded before their execution. This freeze grants no
native authority, SDK fault API, remote serving or central activity. No missing
observable contract prevents the bounded design; missing genuine prerequisites
must be reported in the appropriate evidence slot.
