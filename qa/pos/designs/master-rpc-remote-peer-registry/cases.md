# Remote-peer registry cases — frozen v2

All cases and listed variants are **NOT RUN**. Source keys, layer suffixes,
network profiles and fixture definitions are in `README.md` and `fixtures.json`.
Each case starts from a fresh qualified synthetic original unless its steps
explicitly retain a lifetime/history. `Z` means zero additional admission rows,
throttle rows, `DEVICE_ADMITTED` events, employee sessions, stock quantity and
money effects for attachment/lookup/refusal itself. A separately named genuine
admission or local revocation retains its own required effects.

## RPR-001 — Qualified original association preserves every identity

- **References:** R3 Observable requirements; R5 Atomic protected effects and
  Follow-on scope; R6 §§1, 2.2, 4.2; T08/T09; Q-SEC-01/02.
- **Layers/profiles:** `N`, `H`, `I`; N0/N1/N2; all supported Master/client
  platform families, installed repetition in `D`.
- **Fixture/actions:** Use `F-BASE`. Obtain A's actual original native V2 consent,
  protected consumed admission and settled original witness. Observe the genuine
  authenticated callback for A at retained Host H0/SDK lifetime LA0/POS CA0.
  Look up the exact `(APP0, PA, FPA)` tuple and bind the existing original
  employee/session context. Probe identity before any private operation.
- **Expected:** Native setup has admissions `2→3`, throttles `4→6`, and A-request
  admission events `0→1`; originals agree with complete protected history. The
  returned association is exactly `(organization O0, company CO0, branch B0,
  root R0, installation I0, device DA, native P-256 key NKA, SDK PA/FPA)`.
  Physical identity is H0/LA0/CA0; employee/session is UA/SA0. Neither key
  descriptor is changed or substituted. One known qualified binding can publish
  that identity. Attachment/lookup has `Z` and returns no new permission or token.
  A successful `N` result alone cannot supply the Host or private-use result.

## RPR-002 — Public DATA cannot mint qualified association

- **References:** R3 Observable requirements; R5 Entry and authority and Retry,
  interruption and recovery; Q-SEC-01/09; T08.
- **Layers/profiles:** `S`, then `N/I` for direct production refusal; N0/N2.
- **Fixture/actions:** From `F-DATA`, independently offer (a) approval DATA only,
  (b) caller-supplied admitted row, (c) parsed SDK descriptor only, (d) copied
  settled certificate/history without its original producer, (e) legacy
  absent-association V1 evidence, and (f) caller flag `current=true`. Each trial
  otherwise supplies A's public tuple but has no qualified retained original.
- **Expected:** All six trials yield zero accepting associations and zero
  qualified physical bindings; `Z`. No private identity/record/token is disclosed.
  DATA remains DATA; none of these observations establishes native qualification.

## RPR-003 — Exact canonical AppId, PeerId and fingerprint are mandatory

- **References:** R3 Observable requirements; R4 Observable requirements;
  Q-SEC-01/09; OWN-01.
- **Layers/profiles:** `S`, `N/H/I`; N0/N2/N3.
- **Fixture/actions:** Independently alter one `F-BASE` lookup field: another
  branch AppId, a noncanonical representation of APP0, another SDK PeerId,
  missing SDK fingerprint, changed SDK fingerprint, or NKA's native descriptor
  substituted for the SDK descriptor. Attempt lookup and physical adoption.
- **Expected:** Six refusals/unavailable outcomes; zero accepting association
  for the changed tuple, zero adopted binding and `Z`. Existing A/C originals
  remain unchanged. A matching native key or discovery label cannot compensate
  for any missing/mismatched SDK identity component.

## RPR-004 — Complete consistent native and protected history is required

- **References:** R3 Observable requirements; R5 Entry and authority and Retry,
  interruption and recovery; Q-SEC-01/09; Q-RES-09.
- **Layers/profiles:** `S`, genuine `N/I` refusal; N0/N5.
- **Fixture/actions:** Use the seven `F-HISTORY` variants: absent admission,
  withdrawn device, duplicate association history, incomplete admission census,
  conflicting original admission event, unsupported history/schema, and
  uncertain protected/native read. Probe A's otherwise exact tuple.
- **Expected:** Each variant is unavailable/refused with zero accepting
  association and `Z`. Do not repair/delete history or use a partial witness,
  row or copied certificate as an accepting fallback. Retained original
  identifiers, event history and uncertainty remain available to the permitted
  recovery owner without private RPC disclosure.

## RPR-005 — Publication waits for actual original settlement

- **References:** R3 Observable requirements; R5 Atomic protected effects and
  Retry, interruption and recovery; Q-RES-02/09; REL-04.
- **Layers/profiles:** `S` supporting gates, genuine `N/I`; N4/N5.
- **Fixture/actions:** Use `F-SETTLEMENT`. In separate bounded schedules hold
  (a) native/driver settlement after a row may be visible, (b) durable commit
  before confirmation, and (c) original witness/history reconciliation. Probe
  association while each boundary is unresolved. In a separate positive run,
  release the genuine original settlement and perform a fresh current lookup.
- **Expected:** At all three unresolved checkpoints accepting association count
  is zero; visible DATA is not success and absence is not known rollback.
  Preserve the same original request and its uncertainty. After genuine settled
  success and final currentness, the fresh lookup returns only A's original
  unchanged identity. No new original request, extended expiry, admission,
  throttle reset or admission event is created by lookup. Interrupted cases
  retain unknown/unavailable state rather than an invented PASS.

## RPR-006 — Callback origin must be the retained original Host

- **References:** R3/R4 Observable requirements; R5 Entry and authority;
  Q-SEC-01/09; T09.
- **Layers/profiles:** `S` origin controls and genuine `H/I`; N0/N3/N6.
- **Fixture/actions:** Use `F-ORIGINS`. Compare the actual H0 callback with
  (a) a callback stand-in carrying matching descriptors, (b) a genuine callback
  from another Host H1 with copied public branch labels, and (c) a discovery or
  request-body claim naming H0. Attempt to adopt A's association into each.
- **Expected:** Only genuine current H0 provenance for the exact retained LA0
  is eligible. Three imitation/wrong-origin variants publish zero identities,
  adopt zero bindings and have `Z`. Public descriptor equality cannot make H1
  or a body claim the original Host. Supporting callback controls alone do not
  prove genuine H0 provenance.

## RPR-007 — Missing or conflicting physical context refuses adoption

- **References:** R4 Observable requirements; R3 Observable requirements;
  Q-SEC-01/09; T09.
- **Layers/profiles:** `S`, genuine `H/I`; N0/N3.
- **Fixture/actions:** Offer A's genuine native association through (a) an
  unscoped handler, (b) a descriptor-only entry point, (c) a physical context
  without trusted POS connection evidence, or (d) a callback whose authenticated
  peer/connection conflicts with the requested association.
- **Expected:** All four variants refuse physical adoption and private identity
  publication; zero accepted binding and `Z`. None chooses a “latest” matching
  fingerprint, body connection ID or generation to fill missing evidence.
  Existing identity-only compatibility checks retain their own refusal result.

## RPR-008 — Same-key reconnection with repeated generation is a new lifetime

- **References:** R4 Observable requirements; R3 Observable requirements;
  Q-SEC-01/09; Q-RES-04; REL-03.
- **Layers/profiles:** `S`, genuine `H/I`; N3/N4/N5.
- **Fixture/actions:** Retain A's original binding at H0/LA0/CA0, then create
  genuine same-key successor LA1/CA1 with identical PA/FPA and equal displayed
  generation `G-REPEATED` on both lifetimes; no numeric SDK generation/lifetime
  requirement is assumed. Submit through LA1 using the original LA0 binding, retained
  credential context and a body naming CA0. Separately retire LA0.
- **Expected:** LA1 differs from LA0 despite equal key and generation. Old binding
  adoption/private delivery to LA1 has zero acceptance/disclosure and `Z`.
  Retirement targets LA0 and its original application session exactly; LA1
  receives zero close/revoke actions from that retirement. If new access is
  attempted on LA1, it requires its own exact origin/context and fresh original
  local authentication; this case grants no successor or recovery permission.

## RPR-009 — Interleaved peers keep their own native and physical identity

- **References:** R3/R4 Observable requirements; R6 §§1, 2.2, 4.2;
  Q-SEC-01/04/09; OWN-01/03.
- **Layers/profiles:** `S`, genuine `H/I`; N0/N4.
- **Fixture/actions:** Hold the genuine A callback while C's callback is
  authenticated, then resume A. A is H0/LA0/CA0/DA/NKA/PA/FPA/UA/SA0;
  C is H0/LC0/CC0/DC/NKC/PC/FPC/UC/SC0. Probe both. Repeat with each body's
  connection or employee field claiming the other's context.
- **Expected:** Exactly two known qualified original routes, each publishing
  only its own captured tuple. Cross-context body claims cannot switch peer,
  native identity, employee or branch; conflicting requested access is refused.
  Cross-publication and unauthorized records count zero. Attachment has `Z`;
  chronological arrival does not overwrite either original with the other.

## RPR-010 — Current Master authority does not follow cached Client approval

- **References:** R3/R4 Observable requirements; R5 Entry and authority;
  R6 §§1, 5.2; Q-SEC-09; Q-RES-07; REL-06.
- **Layers/profiles:** `S`, genuine `N/I`; N2/N6.
- **Fixture/actions:** Cache A's previously qualified association and Client
  “active/current” view. Retire or withdraw the actual original Master before
  a fresh association/private operation check, leaving Client DATA unchanged.
  Repeat with copied public records and a caller `current=true` assertion.
- **Expected:** Zero fresh accepting associations/identity publications and
  zero authorized new private operation/disclosure; `Z`. The retired original
  cannot resume as writer. Cached Client claims or another owner cannot restore
  it. Committed history and recovery evidence remain retained; currentness is
  established by the original protected owner, not the caller.

## RPR-011 — Fresh employee, session, device and branch checks refuse revocation

- **References:** R4/R3 Observable requirements; R6 §§1, 4.2, 5.4;
  Q-SEC-03/04/06/09; OWN-01/02; T08; R10 §2.
- **Layers/profiles:** `S`, genuine `N/I`; N0/N2/N7.
- **Fixture/actions:** After A's successful original binding, independently
  disable UA, revoke SA0, expire SA0, withdraw DA, alter requested branch, or
  remove the protected evidence needed for DA. Keep Client's old valid view.
  For each, probe fresh employee identity and direct private use. Advance
  expiry at `t == expiry` and `t > expiry`; use actual protected changes for
  non-time variants.
- **Expected:** Each invalid variant publishes zero freshly authorized employee
  identities, discloses zero private records and issues zero replacement sessions.
  The branch/domain action has no effects; tokens or association alone do not
  grant access. Device withdrawal/absent admission also produces no accepting
  native association. Employee-only revocation is not reinterpreted as device
  admission deletion. Preexisting effects and original attribution remain.

## RPR-012 — Fresh identity is separate from current resource permission

- **References:** R4 Observable requirements; R6 §§1, 4.1, 6;
  Q-SEC-06/08; CFG-05/06/07; OWN-03/07.
- **Layers/profiles:** `S`, genuine `I`; N2/N7.
- **Fixture/actions:** In `F-PERMISSION`, keep A/UA/SA0 current and quantity read
  allowed. Atomically activate protected policy P11 denying cost/margin/export
  while Client caches P10's former grant. Probe identity, quantity-only read,
  direct hidden-field read/export and subscription/delivery recheck. A pending
  unactivated central intent is a separate fixture, not activation evidence.
- **Expected:** Identity qualification alone grants zero protected resource
  permissions. Under active P11, quantity-only SKU Q returns sellable quantity
  `12`, with zero cost/margin/credential fields. Direct denied field/export/
  delivery yields zero unauthorized records/bytes; `Z`. Current local policy,
  rather than Client P10, controls each attempt. Pending-only intent remains
  explicitly pending and does not invent activation or waive current local
  access checks. This bounded probe is partial CFG-05/06/07 evidence.

## RPR-013 — Repeated/concurrent lookup does not mutate a qualified original

- **References:** R3 Observable requirements; R5 Retry, interruption and
  recovery; R6 §4.2; Q-RES-02; T08/T09.
- **Layers/profiles:** `S`, genuine `N/I`; N0/N4.
- **Fixture/actions:** With stable current A history, issue two simultaneous
  read-only lookups of APP0/PA/FPA and then one retry after its response is lost.
  Do not dispatch another admission or request a second physical attachment.
- **Expected:** All three completed current lookups resolve the same DA/NKA/
  original native request; there is one original association history, not three
  new originals. Admission/throttle/admission-event/session deltas are zero,
  existing penalties unchanged and stock/money deltas zero. A lookup which
  actually becomes uncertain is unavailable, not silently accepted. Duplicate
  association history continues to fail under RPR-004; this case defines no
  duplicate-attachment acknowledgement behavior.

## RPR-014 — Withdrawal at publication has explicit currentness boundaries

- **References:** R3 Observable requirements; R5 Atomic protected effects;
  R6 §5.2; Q-SEC-06/09; Q-RES-01.
- **Layers/profiles:** `S` schedule controls, genuine `N/I`; N4/N7.
- **Fixture/actions:** Use two schedules at identifiable original publication
  boundaries: (a) device/Master withdrawal becomes current before final
  qualification/publication; (b) admission durably settles first, then device
  withdrawal becomes current before subsequent association/private use.
- **Expected:** Schedule (a) publishes zero accepting associations/private
  identities. In (b), original committed admission/event/throttle history is
  preserved exactly, with no duplicate admission, while every later use after
  withdrawal refuses association/private identity. Both have zero association-
  induced stock/money effects. A pre-withdrawal observation cannot qualify a
  later use; uncertain ordering is unresolved rather than a claimed win.

## RPR-015 — Refusing one peer does not poison another qualified original

- **References:** R3/R4 Observable requirements; Q-SEC-01/07;
  Q-RES-04; REL-03.
- **Layers/profiles:** `S`, genuine `H/I`; N0/N3/N4.
- **Fixture/actions:** Keep C's current genuine binding active. On a separate
  physical attempt offer A's mismatched fingerprint or missing original
  admission, receive refusal, then probe C through its retained original LC0.
- **Expected:** Invalid attempt has zero accepted bindings/disclosure and `Z`.
  C still resolves exactly DC/NKC/PC/FPC/LC0/CC0/UC/SC0 and performs its current
  permitted quantity read. No cleanup/refusal adopts or retires C, and no
  invalid A claim consumes C's protected identity or admission evidence.

## RPR-016 — Cancellation during uncertainty never becomes qualification

- **References:** R3 Verification boundary; R5 Retry, interruption and recovery;
  R4 Observable requirements; Q-RES-02; REL-04.
- **Layers/profiles:** `S`, genuine `N/I`; N4/N5.
- **Fixture/actions:** Hold genuine original settlement/currentness unresolved,
  begin association lookup, then cancel the caller before a qualified result
  can be returned. Preserve the retained original. In a separate run permit
  genuine settlement to complete, then make a new fresh lookup of the same
  original after verifying actual protected outcome.
- **Expected:** The cancelled/unresolved attempt has zero accepting result and
  zero private identity disclosure; it is not reported as native success or
  known rollback. Preserve original request/expiry/history/uncertainty with no
  implicit redispatch, re-signing or penalty reset. Caller cancellation alone
  proves no committed-effect outcome. The separate later lookup may qualify
  only the same actually settled/current original; its result does not convert
  the cancelled attempt into PASS or establish cross-lifetime access.

## RPR-017 — Retirement revokes and closes only the captured original lifetime

- **References:** R4 Observable requirements; R3 Observable requirements;
  Q-SEC-03/04/09; OWN-02; UX-07.
- **Layers/profiles:** `S`, genuine `H/I`; N0/N3/N5/N6.
- **Fixture/actions:** Start with A's retained login/credential copy and original
  SDK application session AS_A0 at LA0. Create distinct same-key LA1. Begin
  retirement of the LA0 original; observe local unavailability before actual
  SDK teardown finishes, then observe its retained teardown result.
- **Expected:** The original local login irreversibly becomes unavailable;
  retained credential ownership changes `1→0` without logging credential bytes.
  Original AS_A0 is revoked and only LA0 is closed/awaited. LA1 has zero
  retirement actions/identity inheritance. Further LA0 identity publication is
  zero. Confirmed closure is recorded only after genuine SDK confirmation;
  closing/open/incomplete states are distinct. `Z` and preserved business/
  recovery evidence apply; retirement does not cancel Host-owned business work.

## RPR-018 — Cancelled/repeated retirement retains target and failed outcome

- **References:** R4 Observable requirements; R3 Verification boundary;
  Q-SEC-03; Q-RES-04; REL-03.
- **Layers/profiles:** `S`, genuine `H/I`; N3/N5.
- **Fixture/actions:** Cancel the retirement caller while LA0 teardown is owned.
  Invoke retirement two more times while LA1 exists. Run separately with
  confirmed LA0 close, explicit SDK close failure, and incomplete/unknown close.
- **Expected:** Three retirement calls retain LA0/AS_A0 as the sole target;
  owned cleanup is not interrupted by caller cancellation. Credential ownership
  remains zero and identity unavailable. Repeated calls may reobserve the same
  SDK-owned outcome; they cannot target LA1 or create a replacement lifetime.
  Failure/incomplete results remain failure/incomplete, never success or
  restored login. For confirmed close, record the genuine confirmed outcome.
  No assumption about an unspecified deadline or number of SDK observations is
  substituted for these target/outcome assertions.

## RPR-019 — Refusal/retirement preserve committed and unresolved evidence

- **References:** R4/R3 Observable requirements; R5 Retry, interruption and
  recovery; R6 §5.3; Q-RES-02/09; REL-04; OWN-02; UX-07.
- **Layers/profiles:** `S` supporting record controls, genuine `I` protected
  history comparison; N4/N5/N6.
- **Fixture/actions:** Retain one committed original operation/result and one
  unresolved original operation/physical outcome belonging to UA. Refuse an
  invalid association and retire LA0. Read retained evidence through an already
  qualified, explicitly authorized recovery owner; no successor grant is used.
- **Expected:** Retained committed count stays `1`, unresolved count stays `1`,
  original actor UA and stable operation IDs/payloads are unchanged. Existing
  stock/money effects have zero delta from refusal/retirement. Closing LA0 is
  neither rollback nor proof of no delivery. No cross-lifetime private delivery,
  new business execution or disclosure permission is inferred. This case
  preserves evidence; it does not independently qualify full recovery behavior.

## RPR-020 — Restart preserves admission history, never the old physical grant

- **References:** R5 Retry, interruption and recovery; R3/R4 Observable
  requirements; R6 §4.2; Q-SEC-03/09; Q-RES-02/10;
  REL-04/09; T08/T09.
- **Layers/profiles:** Genuine `N/H/I`; N3/N5; required installed `D` variants.
- **Fixture/actions:** Restart the same still-authorized original Master after
  A's durable settled admission while retaining its original identifiers and
  stored protected history. Present old H0/LA0/CA0/bearer DATA to a new Host
  callback/lifetime. Separately recover admission read-only and establish new
  actual physical/local authentication under the current original owner.
- **Expected:** Native A association/history/counts remain exactly those of
  the same retained original; no new admission dispatch/event, expiry extension,
  credential/throttle reset or identity cloning. Old physical context/token DATA
  grants zero new binding/private disclosure and zero revived employee sessions.
  New access needs genuine new Host/lifetime evidence and fresh original local
  session checks. Unsupported/missing/conflicting recovery remains unavailable.
  Admission recovery alone cannot revive the old Host or connection grant.

## RPR-021 — No inheritance across original owner, root, branch or environment

- **References:** R3/R4 Observable requirements; R5 Entry and authority;
  R6 §§1, 2.2; Q-SEC-01/09; OWN-01; REL-06.
- **Layers/profiles:** `S`, genuine `N/H/I`; N0/N2/N6.
- **Fixture/actions:** Use A's retained original evidence with each changed
  original in `F-CROSS`: another protected owner, root, installation, branch/
  company/organization, and synthetic training versus qualification environment.
  Preserve matching copied SDK descriptors where possible.
- **Expected:** All five cross-original trials produce zero adopting association,
  employee identity, private disclosure or mutation. `Z`; no permissions,
  sessions, admission/throttle history or connection ownership are inherited.
  Historical originals remain preserved and another approved Master still
  requires its own current protected ownership and actual original context.

## RPR-022 — Unauthenticated attempts cannot create qualified peer pollution

- **References:** R3/R4 Observable requirements; R7 §9;
  Q-SEC-01/07; Q-RES-04; Q-PERF-06; T09.
- **Layers/profiles:** `S`, genuine `H/I`; N0/N3/N4.
- **Fixture/actions:** Start with no qualified remote physical binding and enough
  previously available capacity for one legitimate peer. Submit eight attempts:
  each of absent native admission, forged callback DATA, missing fingerprint
  and wrong AppId twice. Then submit one genuinely qualified A original under
  the same otherwise healthy fixture. Repeat one bounded burst after retirement.
- **Expected:** Eight refused attempts create zero qualified binding, identity,
  employee session, admission or private disclosure. They cannot consume the
  previously available qualified-peer slot. The genuine A probe succeeds as
  the no-burst baseline does, yielding exactly one known qualified original
  route and `Z`. Retirement returns that route's qualified identity count `1→0`;
  the second burst remains zero. Record bounded resource observations without
  asserting an undocumented memory number or forbidding SDK handshake tracking.

## RPR-023 — Explicit capacity boundary has independent arithmetic

- **References:** R7 §§9, 13; Q-SEC-07; Q-PERF-06; R3/R4.
- **Layers/profiles:** `S`, genuine `H/I`; N0/N4. **Definition conditional on U1;
  NOT RUN until a public qualified-peer capacity requirement is supplied.**
- **Fixture/actions:** Only if the separately specified observable limit is
  configurable to `C=2`, use `F-CAPACITY`: three independently admitted/authenticated
  peers A/C/D, four device admissions and three branch accounts. Qualify A and C,
  request D as `C+1`, retire A's exact original, then make a new independently
  authorized D physical attempt. Do not invoke replacement-Master authority.
- **Expected conditional arithmetic:** Qualified route count `0→1→2`; at full
  capacity the third attempt is safely refused, count remains `2`, with zero
  unauthorized disclosure or protected/business effects. Retirement yields `1`;
  fresh D qualification yields `2`. No unauthenticated identity occupies a slot,
  and rejected D does not inherit A. The frozen `2` is a test fixture, not a
  claimed supported client limit. Overflow ordering/priority and exact refusal
  code remain U1/U2; no implementation-derived behavior can complete this oracle.

## RPR-024 — Sensitive data is redacted from every exposed surface

- **References:** R6 §§3, 4.2, 5.4, 6; Q-SEC-03/08;
  CFG-06/07; OWN-02/07.
- **Layers/profiles:** `S` sentinel handling, genuine `I`, installed `D` UI/
  app-switcher/notification repetition; N0/N4/N7.
- **Fixture/actions:** Use `F-REDACTION`'s unusable labelled sentinels. Exercise
  accepting quantity lookup, wrong-identity refusal, uncertain storage/history,
  revocation and teardown failure. Observe six surface groups: protocol
  response/errors; diagnostic/audit text; analytics/crash output; rendered
  private/cache UI; app-switcher/screenshot surface; notification/export surface.
  For actual protected values inspect presence safely without publishing bytes.
- **Expected:** Occurrences of unauthorized credential/private-key/token/PIN/
  customer/cost/margin values across every observed surface are zero. Quantity
  read discloses exactly its authorized `12` and safe SKU projection; accepting
  association does not expose secrets. Refusal details expose no unrestricted
  records or stack traces. Public descriptors are not arbitrarily treated as
  secrets, but they cannot be substituted for credentials or authority. Unrun
  platform surfaces remain NOT RUN even if protocol redaction passes.

## RPR-025 — Native, actual Host and current authoritative RPC compose

- **References:** R1 local scope and independent integration; R2;
  R3 Verification boundary; R4 Evidence boundary; R5 Follow-on scope;
  R6 §§1, 5.2, 6; Q-SEC-01/02/06/09; T08/T09.
- **Layers/profiles:** `I` requires separately recorded genuine `N` and `H`
  qualifications; N0/N1/N2/N3. Installed `D` is separate.
- **Fixture/actions:** From the same original F-BASE, qualify real settled
  admission, real H0 authenticated scoped LA0/CA0, and original UA/SA0. Through
  real protected RPC read SKU Q's quantity from current-schema authoritative
  storage. Attempt denied cost read and same request through forged/wrong Host
  or successor lifetime. Change the Master policy and repeat direct RPC while
  the Client keeps the cached former grant.
- **Expected:** Genuine original quantity route returns exact sellable quantity
  `12`, zero cost/margin/credential fields and unchanged protected counts/stock/
  money. Denied/wrong-Host/successor/revoked-authority requests disclose zero
  private records and cause zero effects. Evidence separately names native
  settlement, original Host callback, exact physical context, actual protected
  persistence and fresh current Master decision. A scripted DTO/service callback
  or copied row cannot fill any missing genuine layer. No central dependency or
  substitute Master is introduced. This result, if later executed, proves the
  stated read/refusal composition and leaves business commit, platform/device
  campaign and owner acceptance distinctly unverified.

## RPR-026 — Supplied invalid credential cannot adopt a bound employee

- **References:** R12 supplied credential and fresh verification requirements;
  R4 Observable requirements; R6 §4.2; Q-SEC-03/04/09; OWN-02; T08.
- **Layers/profiles:** `S` shape/codec/refusal support, genuine `N/H/I`;
  N0/N2/N3/N7.
- **Fixture/actions:** Retain A's genuine current H0/LA0/CA0 binding to UA/SA0/
  AS_A0. Make self-session identity requests with six independently varied
  credentials: missing, malformed/invalid, expired, revoked, different original
  UC/SC0/DC/LC0 credential, and a credential replaced by caller actor/device/
  branch/connection assertions. The exact physical A tuple remains unchanged.
- **Expected:** All six attempts return zero successful self-session identities,
  disclose zero private identity fields and issue zero employee/SDK application
  sessions or grants. None adopts cached UA/SA0/AS_A0 because DA matches. Fresh
  Master verification concerns the supplied original credential, not a cached
  binding or Client flag. Verification-owned credential copies are zero at
  completion, including refusal/error; credential values never appear in
  request rendering or diagnostics. No secret bytes are recorded as evidence.
  `Z` applies. Codec/redaction success alone proves no native or Host behavior.

## RPR-027 — Valid self-session reuses only its original SDK session

- **References:** R12 original application session and result requirements;
  R3/R4 Observable requirements; R6 §§1, 4.2, 6;
  Q-SEC-03/04/08/09; T08/T09.
- **Layers/profiles:** `S` result-shape/redaction support, genuine `N/H/I`;
  N0/N1/N2/N3/N4.
- **Fixture/actions:** Use `F-SELF`. Supply A's actual original valid access
  credential on H0/LA0/CA0 twice, with fresh Master checks each time. Observe the
  original SDK application session AS_A0. Repeat using same-key successor
  LA1/CA1 and original LA0 credential/binding, without a new authorized login.
- **Expected:** Both genuine original requests resolve the same AS_A0; new SDK
  application/employee session count is zero. Each valid result contains exactly
  the eight allowed identity groups and values: organization O0, company CO0,
  branch B0, actor UA, device DA, original session SA0, original returned
  generation GEN_A0 and original admission revision `0`. GEN_A0 is the genuine
  original value, not a guessed numeric SDK lifetime or authority. No native
  private key, bearer, refresh secret, permission/grant or additional protected
  record is returned. Verification-owned credential copies are zero at each
  completion. Successor adoption has zero accepted identity/disclosure and `Z`;
  equal SDK key/generation cannot reuse AS_A0. The eight-identity result itself
  gives zero business/disclosure permission beyond this authorized self read.

## RPR-028 — Self identity rechecks current authority through disclosure

- **References:** R12 invocation/handler/control/disclosure and original Host
  closing requirements; R4 Observable requirements; R6 §§1, 4.2, 5.2, 6;
  Q-SEC-03/06/08/09; CFG-05/07; REL-06.
- **Layers/profiles:** `S` boundary/codec/redaction controls, genuine `N/H/I`;
  N4/N5/N6/N7; installed `D` repetitions are separate.
- **Fixture/actions:** From valid F-SELF, separately activate actual SA0/UA/device
  revocation before (a) invocation, (b) handler, (c) control and (d) disclosure
  authorization. Client keeps former grant and a notification acknowledgement.
  Two further schedules begin original H0 closure before new publication,
  then retain an explicit failed/incomplete cleanup outcome. Keep original
  committed/unresolved evidence in F-EVIDENCE.
- **Expected:** All four revocation-boundary runs disclose zero successful
  self-result/private identity fields after authoritative revocation, with zero
  new session/grant/business effects. Earlier qualification, Client cache or
  acknowledgement does not authorize later handler/control/disclosure. Both
  original-Host closing/failed-cleanup runs deny new publication; failed/incomplete
  cleanup remains unavailable and cannot become confirmed closure or revive
  UA/SA0. Verification-end or ownership retirement leaves zero owned credential
  copies. Existing committed count `1`, unresolved count `1` and original actor
  UA remain unchanged. Supporting controls alone do not prove genuine revocation,
  Host closing, native history or protected persistence.
