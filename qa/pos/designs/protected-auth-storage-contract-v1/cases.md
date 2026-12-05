# Frozen cases — protected local authentication storage v1

Every case starts independently from the referenced synthetic seed. Replays inside
a case intentionally keep the same request identity; all fresh attempts use the
next fixture identity. Time remains fixed through reservation, verification and
completion unless an action explicitly advances it. Required adapters and meanings
of logical state/counts are in [README.md](README.md).

Sources:

- **LASC**: [Local authentication persistence public contract](../../contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md), headings “Credential-attempt boundary”, “Throttle policy and clocks”, “Protected record compatibility” and “Verification boundaries and requirements anchors”.
- **OPS**: [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) §2 “Accounts, ownership and everyday access”.
- **BLUE**: [Domain/persistence blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §1, §2.1/2.2, §3, §4.2, §5.2/5.3/5.4 and §8.
- **QUALITY**: [Test and quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §2–4, §7, §9 and §10, using the named gates below.
- **POLICY**: [Company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §1–2.
- **ACCEPT**: [Original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), named rows below.
- **OWNER**: [Local completion directive](../../requirements/OWNER-DIRECTIVE.md), local durable production-path verification and cancellation/restart requirements.

## LAS-001 — Offline credentials and history survive a real storage restart

**Anchors:** OPS §2; BLUE §1/3/4.2/8; LASC “Credential-attempt boundary” and
“Protected record compatibility”; ACCEPT REL-01/04/07/09; QUALITY Q-SEC-03,
Q-DB-02/04, Q-RES-09/10. **Layer/variants:** L2/L3/L5, N2/N5; protected local adapter.

**Seed/actions:** F-AUTH-STORAGE, P-AUTH-1, account A1/device D1, boot A, elapsed 1000.
Submit wrong credential with R1: one wrong result. At elapsed 2000 submit the real
correct credential with R2. Revoke/logout that issued session through the supported
local path. Close/terminate the service and every original database connection;
reopen the same durable storage at elapsed 3000, same boot, without WAN/standby.
Before fresh login, attempt the revoked bearer through protected validation. Then
submit the same correct local credential with fresh R3.

**Exact observations:** Before fresh R3, enabled A1, activated policy, D1 admission,
original issuance identity and its revocation remain; reopening creates **0** new
session or approval identities. The revoked bearer is denied. R3 is verified by the
installed verifier and succeeds offline with a distinct new session identity for
A1/branch A/D1. Totals are **2** session issuance identities, **2** successful login
outcomes, **1** retained revocation fact, **1** active interactive session, **0**
approvals and **0** outstanding attempts. Account/D1 failed-attempt delay is **0** after the valid completions; historical
wrong-attempt facts are not fabricated away and a counter reset is not assumed.
The first issuance is never reused as the new identity. Raw credentials/tokens are excluded from reported evidence.

**Bindings:** BQ-01/03/07. Same-process fresh reads supplement, not replace, restart.

## LAS-002 — Protected v1 compatibility, scope binding, damage and privacy

**Anchors:** BLUE §2.2/3/4.2; LASC “Protected record compatibility” and
“Credential-attempt boundary”; ACCEPT OWN-01; QUALITY Q-DB-02/06/10,
Q-SEC-03/07/08/10. **Layer/variants:** L2, N2/N5; storage-only qualification.

**Seed/actions:** Use legitimate schema-1 records created through the provisioned
production paths plus requirement-derived valid v1 compatibility vectors from
BQ-02. Exercise every explicit profile in `protectedProfiles`; throttle coordinates
are A1 plus `account` and A1 plus `device:<D1 canonical UUID>`. Reopen and read each
record under its original coordinates; profile selection must survive an input
listing with reversed profile order. In independent damaged-copy arms, retain the
original and (a) flip bit 0 of the final ciphertext octet with nonce/tag unchanged;
(b) move the intact envelope to a different profile, key reference, organization,
company, branch, actor/session/event identity, throttle dimension or revision;
(c) remove, corrupt, make unreadable or make stale **one** existing throttle bucket.
No damaged copy is a new provisioned bucket.

For every profile, submit empty payload, schema-invalid payload, and a payload of
`maximumPlaintextBytes + 1`. A valid exact-maximum payload is also required where
BQ-02 establishes a valid representable payload at that length. Scan ordinary
public records/exports and diagnostics, and the durable master storage including
its journal/WAL, for the fixture's plaintext credentials, verifier material and
issued bearer values without exporting those values.

**Exact observations:** All ten original wire identities remain distinct; schema
**1**, envelope **1**, AES-256-GCM, nonce **12 bytes** and tag **16 bytes** remain
compatible. An intact original opens only at its authenticated coordinates.
Every substitution/tamper/wrong-key arm fails closed with **0** plaintext returned,
**0** session/approval issuances and preserved original state. A missing, corrupt,
unreadable or stale throttle bucket prevents a fresh unprotected attempt; the
other bucket is not reset and expensive verification calls are **0**. Empty,
invalid and oversized writes are rejected with **0** successful replacement writes
and **0** truncation. Oversized lengths, in profile order, are **262145, 1048577,
16385, 4097, 4097, 4097, 4097, 4097, 4097, 16385 bytes**. Plaintext secret occurrence
counts in ordinary diagnostics/public records/exports and raw master storage are
**0**. Authorized encrypted recovery is not an ordinary plaintext export.

**Bindings:** BQ-01/02/07. Valid payload grammar/AAD vectors are prerequisites;
these assertions do not require a new raw-record public endpoint or qualify an OS
key provider. Damaged-record arms must not be replaced by an empty in-memory store.

## LAS-003 — Two durable throttle dimensions follow exact exponential backoff

**Anchors:** OPS §2; BLUE §4.2; LASC “Credential-attempt boundary” and
“Throttle policy and clocks”; QUALITY Q-SEC-03, Q-DB-02.
**Layer/variants:** L2/L3, N2; F-AUTH-STORAGE/P-AUTH-1, A1/D1, boot A.

**Actions and exact outcomes:** Each row's failure uses the next fresh request and
the installed verifier's wrong result. Clock is fixed at its listed completion.
After every row, observe both committed protections from a fresh connection and
make its denied probe using R6, R7, R8 and R9 respectively (never the next failure
identity R2/R3/R4 or the valid-match identity R5). Each denied probe invokes
expensive verification **0** times,
issues **0** sessions/approvals and does not create a new wrong-credential completion.

| Completed wrong attempt | Completion elapsed ms | Account completed wrong failures | A1/D1 completed wrong failures | Delay in each dimension ms | Earliest eligible elapsed ms | Denied probe elapsed ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| R1 | 1000 | 1 | 1 | 1000 | 2000 | 1999 |
| R2 | 2000 | 2 | 2 | 2000 | 4000 | 3999 |
| R3 | 4000 | 3 | 3 | 4000 | 8000 | 7999 |
| R4 | 8000 | 4 | 4 | 4000 | 12000 | 11999 |

At elapsed **12000**, the real correct credential with R5 is eligible. Its durable
completion clears failed-attempt delay in both dimensions to **0**,
consumes the one reservation, and produces **1** session issuance and **1**
successful login outcome. Approvals remain **0**. Observed timing and fresh stored
protection must agree; the capped fourth delay is **4000**, not **8000**.

**Bindings:** BQ-01/04 for method/error mapping only. No default policy is assumed.

## LAS-004 — Device switching preserves account protection and foreign scopes isolate

**Anchors:** OPS §2; BLUE §1/2.2/4.2; LASC “Credential-attempt boundary” and
“Protected record compatibility”; POLICY §1; ACCEPT OWN-01; QUALITY Q-SEC-01/03/04.
**Layer/variants:** L2/L3, N2; F-AUTH-STORAGE/P-AUTH-1, boot A.

**Seed/actions:** A1/D1 fails at **1000**. A1 switches to admitted D2 and tries its
correct credential at **1999**; this is denied by retained account protection.
At **2000**, A1/D2 completes a wrong credential with R3; at that same fixed elapsed
value, correctly authenticate distinct B1 on D1 with R4. Then advance to **3999**
and try A1/D1 correctly with R5. The first two requests are R1/R2 respectively.
In independent negative arms, request branch B/restaurant company/other organization using A1's
account credential or token and an appropriately admitted foreign connection; a
client-supplied target cannot convert A1 into another local account. The default
same-human branch-B account A2 is disabled. In a separate positive arm, use the
explicit enabled A2 seed and A2's own distinct credential on DB.

**Exact observations:** After the A1/D2 wrong completion, account A1 has **2**
completed wrong failures and **2000 ms** delay, eligible at **4000**; A1/D2 has
**1** failure and **1000 ms** delay, eligible at **3000**; A1/D1 retains **1** failure
and its original **2000** deadline. Both A1 probes are denied with **0** verifier
calls/issuances. B1/D1 succeeds with **1** B1-scoped issuance and does not change
A1's protection. At **4000**, a genuine A1/D1 match with R6 clears delay in the
account and A1/D1 dimensions; it does not clear/rewrite A1/D2's separate record or
its **1** failed-completion history. A1/D2's delay has already elapsed at **3000**.

Foreign/disabled-account arms return **0** foreign sessions/approvals or private
records, change **0** money/stock/order/drawer records, and inherit **0** A1 grants.
The enabled-A2 arm yields **1** B-scoped A2 session using A2's credential/policy;
no A1 orders, drawer or permissions become A2's. All target scopes remain distinct.

**Bindings:** BQ-01/04. Foreign negative requests exercise direct service paths,
not only UI controls; unrelated failed-login audit cardinality is not invented.

## LAS-005 — Delay uses suspend-inclusive elapsed time and retained boot identity

**Anchors:** BLUE §2.1; LASC “Throttle policy and clocks”; QUALITY Q-SEC-03,
Q-RES-12. **Layer/variants:** L2/L3/L5, N2; each arm independently begins after
one P-AUTH-1 A1/D1 wrong completion at elapsed **1000**, deadline **2000**, boot A.

**Actions/exact outcomes:**

1. Advance wall time by **72 hours** while elapsed is **1999**. A correct request
   remains denied, with **0** verifier calls and **0** issuances. In a separate arm,
   move wall time back **72 hours**, resume after suspension with elapsed **2000**,
   and authenticate correctly: **1** issuance, **1** successful outcome and both
   failed-attempt delays cleared. A stored counter reset is not assumed. The elapsed
   value includes suspension.
2. Roll back same-boot elapsed from **1000** to **999**. Deny before verification;
   **0** issuances and the retained **1** completed wrong failure per dimension.
   A rollback cannot create zero protection or credit negative elapsed time.
3. Reopen on boot B at elapsed **0**, advancing wall time **7 days**. The immediate
   correct request remains denied with **0** verifier calls/issuances; each
   dimension retains its **1** completed wrong failure. No wall-clock elapsed time
   is credited toward the retained delay, and no fresh zero bucket is provisioned.

**Bindings:** BQ-01/04/05. Later eligibility after a boot change or rollback needs
the precise retained-delay/recovery rule. v1 freezes the immediate denial rather
than inventing a new-boot deadline. Counter-ceiling exhaustion is not claimed here.

## LAS-006 — Installed verification and one-use attempt identity control completion

**Anchors:** OPS §2; BLUE §4.2/5.2; LASC “Credential-attempt boundary” and
“Throttle policy and clocks”; QUALITY Q-SEC-03/05/09.
**Layer/variants:** L2/L3, N2/N4; independent F-AUTH-STORAGE/P-AUTH-1 arms at elapsed **1000**.

**Actions/exact outcomes:**

1. Submit A1's wrong credential. If any supported input allows an untrusted claimed
   MATCH, include that claim without altering the installed verifier. Its actual
   wrong result yields **1** wrong completion per relevant dimension, **1000 ms**
   delay, **0** session/approval issuances and **0** successful outcomes. A claimed
   match can never replace installed verification. Do not invent a MATCH field.
2. Make the installed verifier genuinely unavailable. No successful outcome or
   issuance is returned; wrong-password outcomes remain **0**. Protection imposes
   at least **1000 ms** delay, so a fresh request at **1999** invokes verification
   **0** times and issues **0** sessions/approvals. Its exact later eligibility and
   non-password protection representation require BQ-05.
3. With a genuine A1/D1 match, complete the same attempt once, replay its supported
   completion capability where one is exposed, and duplicate/retry its original
   request identity. Exactly **1** session identity and **1** successful outcome
   exist; no replay creates a second session, approval or successful issuance.
4. If the supported lifecycle supplies completion capabilities, reserve separate
   A1/D1 and B1/D2 attempts. Supply the unchanged A1 capability to the distinct B1
   captured attempt, including copied scalar labels where supported. B1 receives
   **0** issuances/successful outcomes; the operation cannot change A1's actor,
   device, scope or lifetime. Matching scalar labels never transplant a permit.

**Bindings:** BQ-01/03/04/05. Capability/claim subvariants need supported public
bindings; they cannot be implemented by exposing a private helper for the test.
No assertion invents whether an invalid transfer consumes the original capability.

## LAS-007 — Captured match cannot survive loss of current authority

**Anchors:** BLUE §1/5.2/8; OPS §2; LASC “Credential-attempt boundary”; POLICY §1;
ACCEPT REL-06/CFG-02; QUALITY Q-SEC-01/03/05/09, Q-RES-01/07.
**Layer/variants:** L2/L3/L5, N2/N7; independent F-AUTH-STORAGE/P-AUTH-1 arms.

**Seed/actions:** Complete one A1/D1 wrong attempt at **1000**. At **2000**, durably
reserve a correct A1/D1 attempt and let the installed verifier produce a genuine
match, holding its delivery before authoritative completion. Commit one of these
supported local authority changes, observe its durable current state, then resume:

| Variant | Current change |
| --- | --- |
| A | Disable A1. |
| B | Activate A1's replacement credential, using the distinct fixture replacement password. |
| C | Activate P-AUTH-2, replacing the captured authentication policy. |
| D | Revoke D1's admission. |
| E | Durably retire the active writer. |
| F | A supported relevant credential/policy/admission/account/master generation changes, including a replaced admission with the same scalar device identity where actually supported; exact operations require BQ-06. |

**Exact observations:** The old captured match never returns successful login or
approval: old-attempt session issuances **0**, approval issuances **0**, successful
authentication outcomes **0**. The known durable authority change remains exactly
current after rejection/reopen; completion cannot overwrite it, adopt another
actor/device/branch, or become a valid attempt in the replacement lifetime. A
retired writer remains retired on reopen with **0** new writes authorized by the
old attempt. Successful-match throttle clearing is not reported or committed for
this stale attempt. Any required invalidation penalty is separate from success;
its exact non-password protection state is a BQ-05/06 binding, not an invented reset.

**Bindings:** BQ-01/03/04/05/06. Do not replace actual local authority changes with
fabricated central responses or raw database edits. Resume only after the change's
actual local durable activation, not when a pending package is merely announced.

## LAS-008 — Activated permission replaces stale session and approval authority

**Anchors:** BLUE §5.2; OPS §2; POLICY §1–2; ACCEPT CFG-01/02/03/05/06;
QUALITY Q-SEC-05/06. **Layer/variants:** L2/L3/L5, N2/N7; F-PERMISSION.

**Seed/actions:** Under P-PERM-1, authenticate approver M through the installed
verifier. Its protected cost query returns the fixture cost **5000 EGP minor**.
M separately authenticates and obtains one bounded approval for A1's manual
**1000 EGP minor** discount on DOC1, revision **1**, payable **10000 EGP minor**,
reason `fixture discount`; the configured ceilings are **2000 minor** and **20%**.
Prepare P-PERM-2 as pending but not activated; the same query still returns the
current P-PERM-1 cost and reports current/pending versions truthfully. Then activate
P-PERM-2 atomically. Reuse the stale session for the protected query; try applying
the P-PERM-1 approval to DOC1 and requesting a fresh approval under the revoked
permissions, through actual service paths.

**Exact observations:** Once P-PERM-2 activates, the protected cost query returns
**0** cost records and **0** cost values. The old approval authorizes **0** discount
applications, and the fresh denied approval produces **0** new approval identities.
DOC1 payable remains **10000**, applied discount **0**, actual cash change **0** and
stock change **0**. The existing original approval/history remains with its original
A1 requestor/M approver; neither actor changes. Token references to version 1 confer
**0** current authority. A denied read/export reveals no hidden cost via error detail.
A merely pending P-PERM-2 does not claim enforcement before local activation.

**Bindings:** BQ-01/04/06. Actual query/permission/command identities are binding
questions. Only the defined fixture policy is required; no missing limit becomes
unlimited and no real central service is run to manufacture activation evidence.

## LAS-009 — Reservation failures roll back both dimensions; pre-admission cancellation is empty

**Anchors:** LASC “Credential-attempt boundary”; BLUE §5.2; OWNER cancellation
requirements; QUALITY Q-DB-03/06. **Layer/variants:** L2/L3/L5, N2/N5.

**Seed/actions:** Fresh F-AUTH-STORAGE/P-AUTH-1 A1/D1 at elapsed **1000**; both protections
start at **0**, no unresolved attempt or issuance. In the first arm cancel the
caller before admission. In independent other arms submit a wrong-credential
request and inject a provable failure before reservation commit: before the first
write and after each meaningful write that could affect either throttle dimension
or that reservation's durable state. Close original connections and reopen.

**Exact observations:** Pre-admission cancellation changes **0** protected records,
creates **0** attempts/issuances/outcomes and invokes verification **0** times.
Every known-before-commit reservation fault restores the exact pre-transaction
protected snapshot: both protections **0**, unresolved attempts **0**, sessions
**0**, approvals **0**, successful outcomes **0**. It never leaves one provisioned
bucket changed while the other remains fresh. Expensive verification invocations
are **0**, because durable reservation did not succeed. No success is returned;
a known rollback is distinguishable from uncertain storage outcome.

**Bindings:** BQ-01/03/04. Fault schedules are sequential and reproducible. A fault
that cannot prove pre-commit status belongs to LAS-011's uncertainty oracle.

## LAS-010 — Completion write failure preserves reservation and rolls back the success bundle

**Anchors:** LASC “Credential-attempt boundary”; BLUE §4.2/5.2; QUALITY
Q-DB-03/06; ACCEPT REL-10. **Layer/variants:** L2/L3/L5, N2/N5.

**Seed/actions:** Complete one P-AUTH-1 A1/D1 wrong attempt at **1000**; reserve a
real correct attempt at **2000**, then capture its durable reserved snapshot S.
The installed verifier produces a genuine match. Independently fail completion
provably before commit after each meaningful success-bundle write: throttle clear,
actual session/refresh issuance writes when present, approval issuance in a
separately authorized approval arm, authentication audit and any completion result.
Reopen the actual database through a fresh process/connection.

**Exact observations:** Every arm returns no successful login/approval. Its durable
post-fault state equals S for the complete transaction: **0** new session identities,
**0** new approval identities and **0** successful outcomes; the original unresolved
reservation and earlier protected history remain. No success throttle clearing,
partial issuance or unaudited successful issuance persists. In a login arm the
reservation count is still **1**, not a fresh zero-attempt account. Both dimensions
have the same rollback boundary. A safe failure diagnostic cannot pretend success.

**Bindings:** BQ-01/03/04. This case does not infer from caller cancellation that
rollback occurred, and does not invent that a rolled-back completion capability
may be reused. Capability consumption/recovery is BQ-04; do not start a fresh guess
merely because the response was an error.

## LAS-011 — Committed/uncertain completion, cancellation and lost response do not duplicate

**Anchors:** LASC “Credential-attempt boundary” and “Protected record compatibility”;
BLUE §4.2/5.2/5.3; OWNER; ACCEPT REL-04/10; QUALITY Q-DB-03/04/06,
Q-RES-02/09/10. **Layer/variants:** L2/L3/L5, N2/N4/N5.

**Seed/actions:** Use LAS-010's reserved snapshot S at elapsed **2000**. In one arm
allow a genuine matching completion to commit durably, suppress its response and
cancel the waiting caller. Reopen at **3000**, then recover/retry the same supported
request identity. In separate arms inject genuine commit uncertainty; the caller
cannot know whether the full transaction reached durable storage. Reopen before
any fresh attempt and recover the original identity. A supported local revocation
then checks retained issuance/revocation/archive history across another reopen.

**Exact observations:** In the known-committed/lost-response/cancelled arm there is
exactly **1** session issuance identity, **1** successful outcome, **0** outstanding
attempts and **0** failed-attempt delay in both completed account/device
dimensions. No assertion invents whether their stored failure counters are reset.
Every retry/recovery retains that original issuance and creates **0** duplicate
sessions/approvals or second successful issuance. Caller cancellation never claims
that those durable effects are absent.

Every genuinely uncertain response is unresolved/storage-uncertain, with **0**
fabricated successful responses and **0** assertions of confirmed rollback. Fresh
storage after reopening must be exactly one of the frozen complete states:

| Durable state | New session identities | New approval identities (login arm) | Successful outcomes | Outstanding attempt identities |
| --- | ---: | ---: | ---: | ---: |
| Complete retained S, no success commit | 0 | 0 | 0 | 1 |
| Complete success bundle | 1 | 0 | 1 | 0 |

Read these committed-cut states before any separate startup reconciliation. The
first row retains S's protection/history exactly; the second clears both relevant
failed-attempt delays, without inventing failure-counter reset semantics. Any mixed
state fails. Where the fault schedule establishes the actual durable branch, only that row is expected. Outcome
recovery cannot create a new issuance to hide uncertainty. After explicit local
revocation, the old bearer is denied across reopen while the original issuance and
revocation/archive facts remain; reopening creates **0** replacement bearer sessions
from history. A permitted future fresh authentication must use a fresh identity.

**Bindings:** BQ-01/03/04/07. The acceptable uncertain states do not permit a success
response before a conclusive durable commit or an invented new session on retry.
No requirement is invented to replay plaintext bearer values in a lost response.

## LAS-012 — A retained interrupted/expired attempt never becomes a free guess

**Anchors:** OPS §2; BLUE §4.2; LASC “Credential-attempt boundary” and
“Throttle policy and clocks”; OWNER; QUALITY Q-SEC-03, Q-DB-04/06, Q-RES-12.
**Layer/variants:** L2/L3/L5, N2/N4/N5; fresh F-AUTH-STORAGE/P-AUTH-1 at elapsed **1000**.

**Seed/actions:** In the restart arm, durably reserve A1/D1's attempt, pause before
verification finishes, lose its response/cancel the caller, and terminate the
actual process while the attempt remains unresolved. Reopen the same storage at
elapsed **1000**, same boot, before starting any fresh credential attempt. Recover
its original identity and probe a fresh D1/D2 request while the retained outcome
is still unresolved. Repeat the immediate restart on boot B with wall time advanced
**7 days**.

In the separate timeout arm, keep the original service/lifetime active. Reserve
at **1000**, obtain a genuine installed-verifier match but hold result delivery.
The captured timeout is **5000 ms**, so its deadline is **6000**. Observe the retained
attempt at **5999** without completing it, then deliver the captured match at
**6000**, after the attempt has reached expiry.

**Exact observations:** The durable reservation initially contains exactly **1**
original attempt identity. Actual reopening retains that attempt/history rather
than treating storage as zero-attempt provisioning. A startup may classify it as
interrupted/invalid; v1 does not require it to remain a current completable attempt.
Before resolution, cancellation/lost response/reopen/device switching authorizes
**0** fresh unprotected attempts, **0** session/approval issuances and **0**
successful outcomes. The immediate new-boot probe cannot gain zero protection by
wall-clock credit. No original permit acquires the new process/master lifetime.

At **5999**, the timeout arm's captured deadline is still **6000**. At **6000**, the
expired attempt cannot issue a session/approval from that delayed match: issuances
**0**, successful outcomes **0**. Its protection/history cannot be erased or the
expired identity recycled into a fresh current attempt. The exact post-interruption
classification, non-password protection count and next eligible timestamp require
BQ-05; v1 does not assert that restart keeps a reservation outstanding until 6000
or that all later guesses are denied indefinitely. Those timing/state subvariants
are binding-blocked, not passing.

**Bindings:** BQ-01/03/04/05. Actual process termination and retained production
storage are mandatory; a new in-memory service seeded with zero state is invalid.
