# Frozen expectations — CCJR-v1

Every case is **NOT_RUN**. Citations use the aliases in [`README.md`](README.md).
Use [`fixtures.json`](fixtures.json), fresh independent attempts and exact integer
minor-unit arithmetic: `100000 + 500000 - 40000 - 20000 + 10000 - 15000 - 300000
= 235000`; `236000 - 235000 = 1000`; `236000 - 50000 = 186000`.

## Common oracle

For every genuine rejected command, establish the specified refusal from the actual
canonical request, original trusted actor/authorization and genuine native BEFORE.
Keep its operation ID, type/version, semantic content, stable native code, permitted
message arguments, original time/deadline and complete original auth/read/resource
closure. Rejection produces **zero business effects**: no count/recount append or
overwrite, delivery/ACK, closing/review transition, ownership change, cash/tender/stock
posting or new business side-effect job. Durable rejection/result/audit bookkeeping
is allowed; inspect it separately from business effects.

Existing immutable ledger cut, count IDs/amounts/denominations/actors/reasons,
delivery/retained amounts, transfer/ACK identity and custody status remain exactly
as BEFORE. Recovered rejection is still the original rejection, never a committed
close or evidence that an actual payment/delivery was undone. Inspect fresh durable
reads; a response string alone cannot satisfy the oracle.

For corrupted or incomplete history, fail closed: do not accept it as a valid
rejection, apply any business effects, partially restore it, repair its identity,
invent originals or dispatch its jobs. Preserve the last valid durable state and
the corrupt/missing-evidence status for controlled recovery. This is distinct from
a faithful REJECTED result and from an operation genuinely NOT_RECORDED/unknown.

## Native command families

Each row requires a real canonical command and a native rejection capture. Grant
its correct actor all unrelated prerequisites, use a current correct revision and
eliminate unrelated failing guards. Frozen expected refusal meaning is exact;
code binding/overlapping precedence stays subject to the README wiring rule.

| No. / ID | Fixture and input/action | Exact expected refusal and preserved outcome | Layers; references |
| --- | --- | --- | --- |
| 1 / **CCJR-001** | `BeginClosing` on SUBMITTED S1, ordinary close flow. | A submitted report cannot be ordinarily reopened/closed again; preserve S1 and its report/cut/count/transfer/ACK. Recover the native rejected result. | DATA + NATIVE; F LF-CASH-04; O §4.3; A CASH-09/10; Q Q-RES-02. |
| 2 / **CCJR-002** | `CancelClosing` on SUBMITTED S1. | Safe cancellation is limited to Closing before submission; no Open transition or deletion of count/delivery/ACK/report. | DATA + NATIVE; F LF-CASH-04; O §4.3; A CASH-10. |
| 3 / **CCJR-003** | `RecordClosingCount` on SUBMITTED S1, proposed actual count 230000. | Submitted original actual count cannot be overwritten or ordinarily recounted; C1=235500 and C2=236000, original reasons and +1000 final variance remain. | DATA + NATIVE; F LF-CASH-04; O §4.3; A CASH-04/10. |
| 4 / **CCJR-004** | `DeliverCountedClose` on CLOSING_NO_COUNT; request claims counted disposition using expected ledger cash. | A counted delivery cannot invent an actual count/disposition from expected cash; no count, transfer, retained float or receipt is created. | DATA + NATIVE; F LF-CASH-03/04; O §4.3; A CASH-04/05/11. |
| 5 / **CCJR-005** | `SubmitCountedClose` on CLOSING_NO_COUNT. | An actual counted closing report cannot be submitted without its genuine count; no count, disposition, transfer, ACK or submitted report is invented. | DATA + NATIVE; F LF-CASH-04; O §4.3; D §4.7; A CASH-04/05. |
| 6 / **CCJR-006** | Authorized E_R `Review` on OPEN S1, with no submitted close/variance report. | Review cannot manufacture a submitted closing/count/disposition; S1 remains Open and no review/adjustment/business posting appears. | DATA + NATIVE; F LF-CASH-04; O §4.3; A CASH-10. |
| 7 / **CCJR-007** | Retained canonical `SubmitClose`, if callable, on CLOSING_DELIVERED; attempts to replace count with 230000 or create another disposition. | Legacy submission cannot overwrite/bypass C1/C2 or T1. Preserve C2=236000, retained 50000, T1=186000 and unresolved receipt; zero second transfer or false ACK. Legal legacy behavior without existing counted artifacts is outside this case. | DATA + NATIVE; F LF-CASH-03/04; O §4.3; A CASH-04/05/11; D §§5.1,10. |

## Retention, identity and tampering

8. **CCJR-008 — Count/delivery/ACK control.** Build SUBMITTED and REVIEWED_NEXT_SHIFT by genuine allowed native operations, including original count C1 and recount C2/reason, actual T1 and real designated-custodian E_S `ReceiveSafe` ACK under that same transfer identity. Recover rejection rows without executing those historical operations: all originals remain byte/content equivalent and appear exactly once; expected 235000, count 236000, variance +1000, retained 50000, transfer 186000, external tender 400000 separate. **DATA + NATIVE;** O §§4.2–4.3; A CASH-03/04/05/10/11; Q Q-RES-09.

9. **CCJR-009 — Original BEFORE versus current state.** Capture a genuine rejection while E_A lacks an expressly required permission/ownership or while the command's singular state guard fails; subsequently change only the current state/policy so a new permitted command could succeed. The faithful original history remains a valid rejection derived from its original BEFORE; no current-session authorization call, historical handler invocation or business effect occurs during validation. A new command uses its own ID. **DATA + NATIVE;** D §§5.1–5.3,7; P §1; W Master-authoritative access; Q Q-SEC-06.

10. **CCJR-010 — Lost response/duplicate/restart.** For 001–007 lose the original conclusive rejection response, restart and retry from a permitted freshly authenticated route with the same branch/actor/content/operation ID and a new transport request/connection. Return the same stored rejection exactly once; no new count, close, review, transfer, ACK or business job. **DATA + NATIVE + LIVE;** A CASH-06/08/11, REL-04; D §§5.1–5.3,7; Q Q-RES-02, Q-DB-03.

11. **CCJR-011 — False refusal on a lawful BEFORE.** Supply a purported rejection whose genuine original BEFORE and fully authorized canonical input meet all business prerequisites. Empty effects, a well-formed envelope and a plausible error code do not prove a refusal: history must fail closed. Also substitute an unrelated operation's authentic BEFORE for the rejected operation's original. **DATA + NATIVE;** D §§5.2–5.4,7; Q §§2,5.

12. **CCJR-012 — Canonical bytes and content.** Change one retained canonical byte while retaining the original content binding/identity, then vary count, reason, disposition, expected revision and operation ID separately. Reject mismatched or malformed retained evidence; do not normalize it into another accepted historical operation. A faithfully changed transient transport ID/routing incarnation alone does not change the canonical semantic identity. **DATA; native provenance separately required;** D §§2.1,5.1,7,10; Q Q-RES-02, Q-SEC-07/09.

13. **CCJR-013 — Command type/version.** Re-label a retained `RecordClosingCount` request/result as `SubmitCountedClose`, `Review`, another type or an unsupported version; swap typed payload/result forms without changing the outer ID. Fail closed on type/content incompatibility even with no mutations. Retained supported historical schemas remain readable through explicit compatible bindings. **DATA;** D §§2.1,5.1,5.4,10; Q Q-SEC-07.

14. **CCJR-014 — Original auth and distinct identities.** Replace/omit original actor, effective branch, admission, session/policy/approval evidence or its required revision; substitute E_B/E_R/FND for E_A, and E_A for FND. Fail closed; founding authority and enrolled-employee authorization cannot be interchanged. A separately legal FND operation retains FND's own origin/authority and never borrows E_A's employee session or custody. **DATA + NATIVE;** D §§1–3,5.1–5.3; P §1; A OWN-01/02; Q Q-SEC-01/03/04/05/09.

15. **CCJR-015 — Owner and scope.** Change/omit D1's historical custodian/owner, use D2, or change branch/company/organization references in the command or required related resource while preserving the other fields. Fail closed on the incomplete or mismatched closure; a manager/report grant does not silently become original drawer ownership. **DATA + NATIVE;** O §§2,4.1; D §§2.2,4.7,6; P §§1–2; A CASH-02, OWN-01/02; Q §9.

16. **CCJR-016 — Action binding.** Replace the original required counted-close/review action with another allowed action, omit a required action or add a permissive generic action to circumvent the actual denial. Fail closed; preserve the exact original action/approval binding, not a plausible grant for another operation. **DATA + NATIVE;** P §1; D §§5.1–5.2; Q Q-SEC-05/06.

17. **CCJR-017 — Amount/currency binding.** Change a bound actual count, retained amount, delivery amount or approval-limit amount independently; substitute expected 235000 for actual 236000, change T1=186000, or use zero/missing amount or another currency to evade an applicable limit. Fail closed on mismatch/invalid binding; no forged balancing movement, revenue, expense or employee debt. Bind the exact action-specific monetary permission meaning during wiring; do not assume every action has the same limit. **DATA + NATIVE;** O §§4.2–4.3; P §1; D §§2.1,4.7,5.1; A CASH-03/04/05; Q Q-SEC-05.

18. **CCJR-018 — Mutation/business-job tamper.** Add a cash movement, count/recount, close/review transition, ownership mutation, transfer/ACK, resource revision change or business side-effect job to a rejected record; alternatively alter an original immutable count/delivery/ACK. Fail closed on every variant, with no partial application. Genuine permitted rejection/audit bookkeeping remains separate. **DATA + NATIVE;** D §§4.7,5.2–5.3,7; A CASH-04/05/10/11; Q Q-DB-03.

19. **CCJR-019 — Rejection code/result tamper.** Substitute a different plausible refusal code, an unknown code, altered safe arguments/related reference, COMMITTED or an incompatible result type. Fail closed if the result no longer matches the independently demonstrated original refusal and authorized details. This case establishes exact original-result fidelity, not precedence among multiple failing guards. **DATA + NATIVE;** D §§5.3–5.4,7; Q §§2,5.

20. **CCJR-020 — Read/resource closure.** Remove or change an original expected resource/revision, existence/absence proof or authorized historical read; add an unrelated resource, conflicting duplicate or substitute a current projection. Fail closed on incomplete, contradictory or altered original closure. A subset, accepting empty default or broad superset does not prove the original rejection. **DATA + NATIVE;** D §§2.2,5.1–5.2,6–8; P §2; Q §§5,9; W Master-authoritative access.

21. **CCJR-021 — Deadline/original time.** Where the canonical command/evidence carries a deadline, remove or extend it, replace the native original evaluation instant, or reuse another operation's time. Fail closed on alteration. Faithful rejection history remains evaluated against its original time/BEFORE even after the current clock passes the bound deadline; recovery time cannot invent a refusal or turn the rejection into success. Native timeout without a conclusive recorded result is not fabricated into a rejection. **DATA + NATIVE;** D §§2.1,5.1–5.3,7; Q §§5,10.

22. **CCJR-022 — Missing originals.** Omit the canonical original request, genuine native BEFORE, original auth/read/resource closure, referenced count/delivery/ACK or required historical contract reader. Fail closed and retain an explicit recovery gap; never synthesize the missing fact from current ledger totals, a UI cache, denial flag or today's credentials. **DATA + NATIVE;** D §§3,7–8,10; A REL-08/09; Q Q-RES-08/09.

## Live recovery and disclosure

23. **CCJR-023 — Interrupted recovery/startup.** Interrupt loading/validation before and after each meaningful recovery boundary, then reopen the actual native store/runtime. Preserve the last valid cut and original rejected result or expose the precise unresolved/gap status; no partial reconstructed close, count, T1/ACK, stale token resurrection or business-job replay. Never call a historical handler to repair the gap. **NATIVE + LIVE;** A CASH-08/11, REL-04/08/09/10; D §§7–8,10; Q Q-DB-03, Q-RES-08/09.

24. **CCJR-024 — Current disclosure/revocation.** After a faithful rejection is durably retained, expire/revoke E_A's current session, disable the account, revoke the relevant current read/recovery grant or device admission, then use protected same-device and direct RPC result/history reads. Deny unauthorized release and sensitive detail; the underlying original history remains intact and is not rejudged against that current session. An expressly authorized, personally authenticated E_R recovery route may release only its permitted projection/audit while preserving E_A's original actor/custody. **NATIVE + LIVE;** D §§5.3–5.4,6; P §2; A OWN-02; Q Q-SEC-01/03/04/06; W Master-authoritative access.

25. **CCJR-025 — Physical delivery/ACK uncertainty.** Use CLOSING_DELIVERED or SUBMITTED_RECEIPT_PENDING and lose/duplicate the real E_S `ReceiveSafe` response. Recover T1 once and keep custody explicitly unresolved until real matching receipt is established; retrying any rejected counted/legacy close cannot erase delivery, manufacture ACK or receive the money twice. A genuine late receipt appends custody/ACK evidence after submission without rewriting the original report/count. After actual ACK or a correctly opened later shift, preserve its original identity/actor and do not let rejection restore the earlier unresolved state or change the old close. **NATIVE + LIVE;** F LF-CASH-03/04; O §§4.2–4.3; A CASH-05/08/10/11; Q Q-RES-02/09.

26. **CCJR-026 — Closing/payment race.** Race closing cut with a real payment/cash mutation; freeze the schedule and compare independent ledger reads. Payment is included before the one valid cut or is rejected after it; no uncounted post-cut movement. Recover the losing command's original rejection without using the eventual current state to produce another outcome or repeat payment. **NATIVE + LIVE;** F LF-CASH-04; O §4.3; A CASH-08/09; Q Q-RES-01/02, Q-DB-03.

27. **CCJR-027 — No conclusive native rejection.** Interrupt before durable conclusive result or remove genuinely unavailable original tail evidence under an approved local restore fixture. Report IN_PROGRESS/NOT_RECORDED/OUTCOME_UNKNOWN or a controlled missing-tail exception as actually established, never a manufactured REJECTED record. Preserve the original ID/actor and physical evidence; no new close/delivery/payment ID or fictitious financial rollback is authorized by absence. **NATIVE + LIVE;** D §§5.2–5.3,7–8; A CASH-08, REL-03/09/10; Q Q-DB-03, Q-RES-04/08/09.

28. **CCJR-028 — Canonical counted receipt rejection.** Use real `ReceiveSafe` after S1 submission, with independent variants: (a) E_B has the receive-action grant but T1's designated recipient is E_S; (b) authorized E_S supplies a stale transfer/receipt revision; (c) authorized E_S supplies current revisions under a new operation ID after T1 is already acknowledged. Demonstrate each native refusal from its genuine BEFORE and retain its exact original result/closure, without selecting overlapping-guard precedence. Wrong recipient, stale revision and attempted second acknowledgement produce no receiving-custody credit, second physical action, ACK or mutation of original count/delivery/close report. Rejection recovery after a later correctly opened S2 preserves S1 and S2 exactly. Retry of the actual successful receipt under its original ID recovers its original ACK; it cannot be rewritten as a new rejection or a second receipt. **DATA + NATIVE + LIVE;** F LF-CASH-03/04; O §§4.2–4.3; D §§4.7,5.1–5.3,7; A CASH-05/10/11; Q Q-RES-02, Q-DB-03.

Before execution, record for every case: frozen version, layer, canonical binding,
native provenance where required, revision, platform/driver/route/profile, actual
outcome and remaining UNBOUND variants. Do not weaken this freeze during wiring.
