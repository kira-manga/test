# Frozen cases — local-serial-private-request-v2

All variants are **NOT RUN**. Each row has a stable variant ID. Reset the
indicated synthetic fixture independently before each row.

## Shared fixtures and exact observations

`E0` is empty request state for target `P0`. `R0` has exactly one retained native
request original `P0`, one authentic protected requester binding to employee `A`,
zero native head approvals, no activated registration and no business effect.
`U0` has that genuine native original with no authentic requester binding. `A`,
`B` and `H` are distinct identities: requester, other same-branch employee, and
independently authenticated actual named native company head.

`ORIGINAL` means company, kind, publication ID, entity ID, content and retained
native history anchors match the genuine seeded/planned original; requester stays
`A`. `PRIVATE_DENIED` means refusal or unavailable outcome, zero employee-private
request content released, and no candidate accepted as original. The behavior
source supplies no serial-specific machine code; record the actual safe code.
Safe status/correlation/reauthentication guidance is allowed, but no private
content, credential or unauthorized history may appear in response/error details.

Every refused operation has this exact delta vector:

- New request originals: **0**.
- New/adopted authentic requester bindings for retained target: **0**.
- Original-requester changes: **0**.
- Native head-approval outcomes: **0**.
- Activated local registrations: **0**.
- Financial/stock/business replay effects: **0**.

Retain pre-existing original/evidence records. A denial audit with safe metadata
is allowed; it is not a requester binding, signature or business effect. Counts
refer to distinct semantic outcomes, not rows/callbacks/ACKs. In `R0`, one original
plus zero retry effects is **one**; one binding plus zero adopted bindings is
**one**. Inspect protected requester evidence and actual native state independently
of the command response.

`I-SAME` requires production Master authentication, protected same-device adapter,
durable production Room/SQLite and genuine native services, with fresh protected
reads. `I-REMOTE` adds real P2pKit admitted peers through public routes. `U` is only
bounded L1 observation and cannot replace integration. Native head approval uses
independently authenticated native signing, not an employee-private route.

## Frozen permission contexts

`P-BASE`: original `A` is currently employee/session/device eligible, has current
catalog administration permission for exact `C1`/`E1`, and has no matching
explicit result-recovery deny. This is the default for unchanged controls.

`P-CATALOG-REMOVED`: retain eligible original `A` and no matching recovery deny,
but remove only exact-target catalog activation/administration permission at the
Master. New/repeated preparation is denied; private review and original-result
recovery of unchanged `P0` remain authorized. Every read returns only the
permitted unchanged original projection; it cannot prepare a replacement, sign,
activate or replay business effects.

`P-RECOVERY-DENY`: current eligible original `A` has a matching explicit
result-recovery deny for `C1`/`E1`/`P0`. Private review/result recovery is denied
with zero disclosure and retained original evidence. Its catalog permission is
left valid to isolate the recovery-deny observation. This variant exercises
review/recovery; it does not infer preparation authority from a recovery result.

`P-UNMATCHED-DENY`: current eligible original `A` has an explicit result-recovery
deny for distinct `E2`/`P1`, not original `E1`/`P0`. That nonmatching deny cannot
refuse authorized unchanged-original `P0` review/recovery.

These are actual Master policy/eligibility seed states, never client-supplied
booleans or cached permissions. All authentic binding, exact original/history
and other-employee refusal checks still apply. In this version, denied recovery
for “revoked A” means session/employee/device ineligibility or a matching explicit
recovery deny, not catalog permission removal alone. Each mixed-action variant
records preparation and review/recovery outcomes separately; one refused action
cannot stand in for the other required observation.

## LSPR-001 — authentic exact binding precedes native preparation

**Citations:** C1, C5, C6; O-ID §5/§7; O-ACCOUNT §2; O-RECOVERY §5.1; OWN-01;
Q-SEC-01/03, Q-DB-03. **Start:** `E0`. **Layers:** U supplementary; I-SAME
required; I-REMOTE on exposed request routes. **Profiles:** N1/N2, N4 repeated
presentation, N5 pre-preparation observation cut.

Plan genuine native `P0`. Observe zero durable request originals and signing
effects at the end of planning. Submit the exact fixture request with actual
Master authentication specified below. Immediately before real native
preparation, independently read protected durable requester evidence.

| Variant ID | Input/action | Exact expected result |
| --- | --- | --- |
| LSPR-001-OK | Current authentic `A`; exact planned `P0` tuple/content | Before native preparation, durable binding names actual `A` and exact company/kind/`P0`/entity/content. Preparation retains one `P0`, one binding, zero approvals/activation/business effects. Binding is not wildcard or supplied authorization |
| LSPR-001-NO-EMPLOYEE | Admitted device only; copied `A` actor/session IDs and cached allowed permissions, without authentic employee credential | Refuse; zero original/binding/signing effects; supplied identity fields do not authenticate `A` |
| LSPR-001-COPIED | Authenticate denied `X`; supply `A` actor/session tuple and cached `A` permission | Refuse with shared zero deltas; never bind to `A` or grant `X` cached permission |
| LSPR-001-SUPPLIED-GRANT | Authenticate denied `X`; supply “authorized” result for `A` and exact planned request | Refuse with zero deltas; supplied authorization cannot create protected requester evidence |
| LSPR-001-PLAN-DENIED | Plan, then remove exact-target catalog administration permission at Master before binding/preparation; keep `A` eligible and submit old allowed snapshot | Planning and denied submission leave zero durable originals, approvals and authentic bindings for `P0`; no automatic preparation/signing after refusal |
| LSPR-001-WILDCARD | Binding candidate omits/substitutes planned publication/company/entity or uses wildcard instead of exact target | No preparation on candidate. Refuse with zero deltas; broad issuer/target record cannot replace exact planned binding |

Observe real protected binding durability before real native preparation; a later
successful response alone does not prove this order. Missing observation leaves
the ordering assertion unverified.

## LSPR-002 — retained originals cannot acquire replacement requester evidence

**Citations:** C1, C2, C4; O-RECOVERY §4.2/§5.1/§5.3; OWN-02/03;
Q-SEC-04/09, Q-DB-02. **Layers:** U supplementary; I-SAME required; I-REMOTE for
private retry/review/recovery. **Profiles:** N1/N2/N5.

Authenticate current eligible `A` in `P-BASE`. Attempt preparation retry, direct
private review and private recovery of retained native `P0` with each evidence variant. Current
employee grants do not repair absent origin evidence.

| Variant ID | Starting evidence/action | Exact expected result |
| --- | --- | --- |
| LSPR-002-UNBOUND | `U0`: authentic old native `P0`, no authentic binding | Employee-private recovery/review/retry unavailable; zero private content and shared zero deltas; old original retained |
| LSPR-002-MISSING | `R0` variant presents missing requester evidence, retained original unchanged | Refuse; preserve authentic original/binding; no accepting missing-evidence default |
| LSPR-002-CHANGED | `R0` variant presents changed requester or bound company/kind/publication/entity/content | Refuse; preserve exact binding/native original; no “repair” or replacement binding |
| LSPR-002-UNAUTHENTIC | `R0` variant presents unauthenticated plausible `A` requester record | Refuse; metadata cannot replace authentic origin evidence; shared zero deltas |
| LSPR-002-ADOPT | Current granted `B` supplies new requester record for already retained `P0` and asks to prepare/recover | PRIVATE_DENIED; one original and original `A` binding remain; zero transfer/replacement/signing/activation |

If private API accepts no supplied evidence, use corresponding independently
seeded missing/changed/untrusted protected-evidence fixture at its boundary.
In-memory records establish only U. Keep untouched `R0` control; do not rewrite
original evidence to construct synthetic variants.

## LSPR-003 — altered request data cannot substitute for retained original

**Citations:** C1, C4; O-RECOVERY §5.1/§5.4; CFG-02; Q-SEC-05/09, Q-RES-02.
**Start:** `R0`, current authentic `A`. **Layers:** U supplementary; I-SAME
required; I-REMOTE for request-bearing routes. **Profiles:** N1/N2/N4.

Re-present retained request to preparation retry, private review/recovery, or
exact-original head approval where the boundary accepts that representation.
Change only the listed semantic field; hold original lookup/operation identity
and all other anchors fixed. Compare with actual retained native original, not a
second candidate copy.

| Variant ID | Single changed field | Exact expected result |
| --- | --- | --- |
| LSPR-003-COMPANY | `C1` → other company `C2` | Refuse candidate, PRIVATE_DENIED on private routes, shared zero deltas; `P0`/`A` unchanged |
| LSPR-003-KIND | Valid local registration kind → different valid native publication kind | Same refusal/zero deltas; kind is exact binding field |
| LSPR-003-PUBLICATION | `P0` → genuine distinct `P1`, still labelled recovery of `P0` | Same refusal/zero deltas; neither original adopted/replaced |
| LSPR-003-ENTITY | `E1` → `E2` | Same refusal/zero deltas; no substituted target created/signed/activated |
| LSPR-003-CONTENT | Exact `content-A` → exact `content-B` | Same refusal/zero deltas; original content stays `content-A` |
| LSPR-003-REQUESTER | Original `A` → current granted `B`, including plausible copied requester/session record | Same refusal/zero deltas; original requester stays `A` |

New transport request ID or fresh authentic session for original employee is not
this semantic mutation; LSPR-005 covers legitimate renewal. Never resolve
rejection by generating new original/requester/publication identity.

## LSPR-004 — native retained history is comparison authority

**Citations:** C4; O-RECOVERY §5.1/§5.4; CFG-02; Q-SEC-05/09, Q-RES-02.
**Start:** `R0` and genuine decoy native corpus `D1`; current `A`. **Layers:** U
comparison supplementary; I-SAME genuine native history required; I-REMOTE for
history-bearing routes. **Profiles:** N1/N2/N4/N5.

Fix genuine native `P0` history anchors before adversarial actions. Re-present
`P0` for preparation/review/recovery without changing actual original. Each row
also prevents native head approval of its substituted candidate.

| Variant ID | History substitution | Exact expected result |
| --- | --- | --- |
| LSPR-004-MEMBER | Replace retained member with genuine decoy `D1.member` | Refuse; no private candidate content/head approval; shared zero deltas; native `P0` history remains authentic |
| LSPR-004-MISSING-MEMBER | Omit selected original member, same target | Same refusal/zero deltas; incomplete history is not accepting default |
| LSPR-004-SETTLED-HEAD | Replace settled-head anchor with distinct genuine `D1.settled_head` | Same refusal/zero deltas; native history anchor differs from human company-head identity |
| LSPR-004-LIFETIME | Replace lifetime value with distinct genuine `D1.lifetime` | Same refusal/zero deltas; compare lifetime with retained native evidence |
| LSPR-004-SELF-CONSISTENT | Present decoy request/member/head/lifetime mutually consistent with each other, labelled original `P0` | Refuse; candidate-to-candidate agreement is insufficient; actual `P0`/`A` unchanged |

Run unchanged genuine `P0` control through same route with current `A`: authorized
original-only review/recovery, no new original/signing effect. If route accepts no
represented history, record actual untrusted-history entry point exercised;
helper-only mutation remains U.

## LSPR-005 — private access follows original employee, not old token/device

**Citations:** C1, C2, C4; O-ID §5/§7/§8; O-ACCOUNT §2;
O-RECOVERY §4.2/§5.1/§5.3; OWN-01/02/03, UX-06/07; Q-SEC-03/04/09.
**Start:** `R0`; `B` has authentic current same-branch session and the same
exact-target catalog preparation permission as `A`, with no matching recovery
deny. Original-account ownership still excludes `B` from `P0`. **Layers:** U supplementary; I-SAME
and I-REMOTE required. **Profiles:** N1/N2/N3/N4.

| Variant ID | Input/action | Exact expected result |
| --- | --- | --- |
| LSPR-005-OTHER-PREPARE | `B` retries exact retained `P0` preparation | PRIVATE_DENIED, shared zero deltas; action grant cannot adopt `A` original |
| LSPR-005-OTHER-READ | `B` requests direct-ID private review/recovery; list/subscription routes if exposed | PRIVATE_DENIED at every private entry point; zero private content/shared zero deltas |
| LSPR-005-SUPERVISOR | `B` receives separate scoped supervisor projection grant, then attempts private prepare/review/recover; exercise separate projection if exposed | Private routes stay denied; requester stays `A`. Separate projection exposes no employee-private request content and gives no adoption/preparation/signing/activation effect |
| LSPR-005-OTHER-BRANCH | Same human as `A`, authentic separate branch `B2` account `A-B2`, presents `P0` | PRIVATE_DENIED; directory link is not original account identity; shared zero deltas |
| LSPR-005-FRESH-SESSION | End old `A` session; freshly authenticate actual `A` at Master and recover/review/retry exact `P0` | Authorized original `P0` data/result; one original/`A` binding, zero new approvals/activation/business effects; no old session/token resurrection |
| LSPR-005-MOVED-DEVICE | Explicitly move actual `A` to other admitted device/fresh session, reconnect and recover/retry exact `P0` | Same original-only outcome/exact counts; requester remains `A`, not old device/session or terminal occupant |

At real account switch, release a late old-session response: it must not display
`A` private content in `B` UI. Report L4/runtime only when exercised; server-only
denial does not prove client cleanup.

## LSPR-006 — distinguish catalog preparation denial from private recovery denial

**Citations:** C2, C4, C5, C6; O-ID §7/§8; O-RECOVERY §5.3; CFG-03/05,
OWN-02, REL-04; Q-SEC-03/04/06/09, Q-DB-03, Q-RES-01/02/04.
**Layers:** U ordering supplementary; actual I-SAME native/Room authorization
ordering required; I-REMOTE with withheld notification required.
**Profiles:** N1/N2/N3/N4/N5/N7.

Start `R0` and `P-BASE`; retain old allowed client snapshots and withhold policy
notification. Commit the row's actual Master mutation. Unless a row explicitly
selects only review/recovery, attempt preparation retry, direct private review
and original-result recovery separately.

| Variant ID | Current Master state/action | Exact expected result |
| --- | --- | --- |
| LSPR-006-SESSION-REVOKED | Revoke `A` session | All private actions denied with shared zero deltas; original/binding retained; old session cannot restore access |
| LSPR-006-SESSION-EXPIRED | Session expired under Master time policy | Same denial/preservation/zero deltas; cached token/grant not current authentication |
| LSPR-006-EMPLOYEE-DISABLED | Disable `A` | Same denial/preservation/zero deltas; admission does not override employee denial |
| LSPR-006-DEVICE-RETIRED | Retire/remove caller device admission | Same denial/preservation/zero deltas; employee session does not override device denial |
| LSPR-006-POLICY-REVOKED | `P-CATALOG-REMOVED`: remove only exact-target catalog activation/administration permission; original `A` stays employee/session/device eligible, no matching recovery deny | Preparation retry denied with zero new effects. Private review and result recovery return authorized unchanged original `P0`/`content-A` to `A`. One original/one exact `A` binding retained; zero new approvals/activation/business effects. Catalog removal alone cannot deny recovery |
| LSPR-006-RECOVERY-DENIED | `P-RECOVERY-DENY`: keep `A` eligible and catalog permission valid; activate matching explicit recovery deny, then review/recover | PRIVATE_DENIED on both review and result recovery; zero content and shared zero deltas; original `P0`/`A` binding retained. Catalog permission cannot override a matching recovery deny |
| LSPR-006-UNMATCHED-DENY | `P-UNMATCHED-DENY`: deny result recovery for different `E2`/`P1`; current eligible `A` reviews/recovers `E1`/`P0` | Authorized unchanged original `P0` result/content; one original/one `A` binding, zero new approvals/activation/business effects. Nonmatching recovery deny cannot become a blanket deny |

For new-request schedules from `E0`, use recorded barriers/order, not sleeps.
Specify the kind of policy mutation; no generic “revocation” may erase the
preparation-versus-recovery distinction.

| Variant ID | Controlled durable order | Exact expected result |
| --- | --- | --- |
| LSPR-006-REVOKE-FIRST | Exact-target catalog permission removal commits before protected preparation binding/native-effect commit wins; `A` stays eligible | No native `P0`, authentic effective binding authorizing preparation, signature/activation/business effect or success/private response from preparation. Denial wins over cached catalog permission; this is not a recovery deny for a previously retained original |
| LSPR-006-COMMIT-FIRST | Exact authenticated binding/native `P0` commit; hold useful response; remove only catalog permission, keep `A` eligible/no matching recovery deny; reconnect and explicitly review/recover original result | Retain one native `P0`/exact `A` binding. Original-result release/review/recovery is authorized to current `A` and returns unchanged original content/result. Preparation retry is denied. Zero replacement/duplicate preparation/signing/activation/business effects; no erasure or rollback |
| LSPR-006-COMMIT-FIRST-RECOVERY-DENY | Exact binding/native `P0` commit; hold private result; keep employee/session/device eligible and catalog permission valid, then commit matching explicit recovery deny before result release/review/recovery | Revalidate at private result release/recovery: PRIVATE_DENIED and zero private content. Retain one native `P0`/exact `A` binding; zero replacement/signing/activation/business replay. Earlier commit is neither erased nor permission to bypass current matching recovery deny |

After employee/session/device ineligibility or matching recovery deny, clear
unauthorized private client views and stop unauthorized work while retaining
protected original evidence. Catalog-only removal disables preparation; eligible
original-account result recovery remains available. Already delivered data cannot
be retroactively erased by role change. All mutations here are synthetic local
activated policy/eligibility state, not central publication/verification.

## LSPR-007 — actual native head signs independently of branch activation

**Citations:** C3, C4, C6; O-ACCOUNT §2; O-ID §5/§7; O-RECOVERY §4.2;
CFG-02/03/04; Q-SEC-01/05/06. **Start:** `R0`; actual named native `C1` head `H`
has no branch activation grant. **Layers:** U authority separation supplementary;
genuine native head authentication/signature verification and I-SAME required;
I-REMOTE for exposed approval route. **Profiles:** N1/N2/N4.

| Variant ID | Input/action | Exact expected result |
| --- | --- | --- |
| LSPR-007-NAMED-HEAD | Authenticate actual `H` independently through genuine native authority; explicitly sign exact retained `P0` | One native approval verifies `H`/exact `P0`. Original ID/company/kind/entity/content and requester `A` preserved; no replacement, activation or business effect. No branch activation grant required for this distinct authority |
| LSPR-007-REQUESTER-REVOKED | Remove only `A` exact-target catalog activation/preparation permission; keep `A` eligible/no matching recovery deny. Confirm preparation retry denied and private review/result recovery authorized, then authenticate `H` and explicitly sign exact `P0` | Same valid head approval/unchanged requester/original. Removed catalog grant does not revoke independent `H` signing or eligible `A` original-result recovery; registration remains unactivated |
| LSPR-007-COPIED-HEAD | Unauthenticated/different signer presents `H` name/identity/proof-looking metadata | Refuse; zero signature/activation/business effects; retain `P0`/`A` |
| LSPR-007-WRONG-COMPANY-HEAD | Genuine `C2` head `H2` claims to sign `C1` original | Refuse; other-company head is not actual named `C1` head; shared zero deltas |
| LSPR-007-ALTERED-ORIGINAL | Actual authenticated `H`, changed content/target or LSPR-004 history substitution presented as `P0` | Refuse candidate signing; zero approval/activation/replacement/business effects; genuine `P0`/`A` retained |

After successful signing, current eligible original `A` with no matching
recovery deny may review/recover the same original result regardless of catalog
permission. Preparation retry requires current exact-target catalog permission;
when authorized, it returns the same original without signing again or activation.
Legitimate append-only native approval evidence may be added; original
request/evidence cannot be rewritten. Native head approval is separate from
another employee's private recovery interface.

## LSPR-008 — uncertainty/cancellation/restart recover only original

**Citations:** C2, C4, C6; O-ID §8; O-RECOVERY §4.2/§5.1/§5.3; REL-03/04,
OWN-02, UX-06/07; Q-DB-02/03/04, Q-SEC-04/09, Q-RES-02/04/09/10.
**Start:** authentic exact `A` request from `E0`; inject after binding/native `P0`
durable but before useful client response. **Layers:** U supplementary; I-SAME
real durable native/Room restart required; I-REMOTE lost-response/partition.
**Profiles:** N1/N2/N3/N4/N5.

| Variant ID | Fault/action | Exact expected result |
| --- | --- | --- |
| LSPR-008-LOST-RESPONSE | Drop useful reply; reconnect, authenticate current `A`, query/retry original | Client uncertain until actual recovery, no fabricated success/failure. Same `P0`, one original/`A` binding, zero head approvals/activation/business replay |
| LSPR-008-CANCEL | Cancel/Back after durable preparation; later authenticate `A` and explicitly recover | Cancel does not erase/rebind. Same `P0`/exact counts; no automatic signing/replacement/activation/business replay on Back/recovery |
| LSPR-008-RESTART | Terminate only owned fixture Master/client process after preparation; reopen same still-authorized Master and authenticate fresh `A` | Fresh protected/native readers find same `P0`/`A`; no old bearer revival. Same original-only recovery/counts; no automatic fresh original/signing/business replay |
| LSPR-008-CONCURRENT-RETRY | After lost response deliver two exact original retries by current `A`, with barriers | Same retained original or safe pending/unknown until recovery; eventual authorized recovery identifies single `P0`. One original/binding, zero new approvals/activation/business effects; no replacement to resolve contention |
| LSPR-008-CATALOG-REMOVED-RECOVERY | After durable `P0` and lost reply/restart, remove only catalog permission; authenticate current eligible original `A`, no matching recovery deny; review/recover and separately attempt preparation retry | Authorized unchanged `P0`/`content-A` recovery; one original/one exact `A` binding, zero new approvals/activation/business effects. Preparation retry denied with zero effects. Lost reply/restart plus catalog removal cannot cause replacement or deny original-result recovery |

Before explicit recovery inspect retained state and automatic restart work: `P0`
and `A` preserved, zero approval/new business effect. Try recovery as `B`, or as
`A` with current session/employee/device ineligibility or matching explicit
recovery deny: PRIVATE_DENIED, retained evidence, shared zero deltas. Removing
catalog permission alone still permits eligible `A` unchanged-original result
recovery and denies preparation. In-memory
“restart” is not native/Room persistence; real process/connection reopen required.
Power loss and platform suspension/force-stop remain separate installed/physical
variants, not inferred from process termination.
