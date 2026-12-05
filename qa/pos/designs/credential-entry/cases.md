# Credential entry — frozen specification V1

Frozen 3 November 2026. Stable case IDs: **CEN-V1-001–CEN-V1-009**.
Inputs, assertions and expected outcomes below are frozen before execution.
Every case and every listed variant is **NOT RUN**. Tested revision: none.
Execution results must be recorded separately; a correction requires a new
version and retains this specification and earlier results.

This is a focused qualification of shared credential-input bounds, shared
runtime entry and entry presentation. A controlled refusing gateway establishes
dispatch behavior only. Authentication, employee approval, device admission,
Master policy, native integration, central verification and owner acceptance
remain separate requirements.

## Requirement references

The entry references identify the existing bullets under **Local credential
entry**, in their published order:

| Reference | Source section and requirement |
| --- | --- |
| E1 | Bullet 1: exact transient account/password/name edits; no truncation, trimming, normalization or retained earlier edit; password masking and exclusion from routes, persistent state and diagnostics |
| E2 | Bullet 2: nonblank account, at most 128 Kotlin UTF-16 code units; password 1–256 code units |
| E3 | Bullet 3: enrollment shares those bounds; supported name nonblank and at most 120 code units, unsupported name empty |
| E4 | Bullet 4: invalid input has no dispatch, enrollment identity generation or accepted-session replacement; overlong fields invalid; buttons and keyboard share validation |
| E5 | Bullet 5: correction restores eligibility; enrollment input changes clear previous consent; sign-in account changes clear device-move confirmation |
| E6 | Bullet 6: actual shared runtime enforces bounds before its gateway; submitted credential buffers cleared on every return/cancellation path; no plaintext credential retained in a result |
| R-AUTH | **POS operational specification**, §2, “Accounts, ownership and everyday access”; **POS domain and contract blueprint**, §4.2, “Local authentication and approvals”; **POS agent tasks**, T08, family AUTH |
| R-IDENTITY | **POS acceptance scenarios**, “Identity, order ownership and table/bill operations”, OWN-01 and OWN-02 |
| R-SHARED | **POS technology, dependency and platform implementation guide**, §1, points 2 and 5: shared Kotlin/Compose behavior and typed gateway boundary |
| R-QUALITY | **POS test and quality plan**, §1 and §3: separate evidence layers; §9: Q-SEC-01, Q-SEC-03, Q-SEC-04, Q-SEC-07 and Q-SEC-08 |
| R-ISOLATION | **Owner directive — local completion and independent verification**, “Test-design separation”: frozen independent expectations, actual production paths and truthful unrun/device status |
| E-PRESENTATION-C1 | **Entry-presentation clarification**, 3 November 2026: invalid feedback accurately describes entry limits and no request sent; identifier-only enrollment still permits clearing a nonempty name draft |

These cases contribute partial AUTH, OWN-01/OWN-02 and security-gate coverage.
They cannot close those scenarios or gates. In particular, zero rejected-entry
dispatch does not establish trusted pairing or unauthorized-procedure defenses
under Q-SEC-01. No numeric LF identity label is supplied by the cited original
sections, so no additional original scenario ID is asserted here.

## Fixed scalar fixtures and observation rules

All values are fictional. `A(n)` is exactly `n` repetitions of the ASCII scalar
`a`; `P(n)` repeats `p`; `N(n)` repeats `n`. `R(n)` repeats U+1F680 ROCKET
exactly `n` times. Each rocket occupies two UTF-16 code units. Concatenation
preserves order and every code unit. The table spellings `\t`, `\r`, `\n` and
`\uXXXX` mean the corresponding characters, not literal backslash text.

Enrollment has two explicit capability variants: **name supported** and
**name unsupported**. Use `N(1)` for an otherwise-valid supported name, and
`""` for an unsupported name unless a case supplies a different value. Direct
support tests exercise both branches. Runtime/UI evidence must identify the
actual configured capability; an unavailable variant remains unverified.

For runtime cases, invoke the **actual shared runtime entry**, bypassing UI
submission guards. A reimplementation of its validation or a test-only runtime
does not satisfy these cases. The gateway alone is controlled: it compares
received values while handling the call, then refuses, throws the specified
safe failure, or suspends for cancellation. It never authenticates or creates
an employee/session. Record comparison outcomes, not received passwords.

Start runtime/session-preservation checks with a synthetic previously accepted
session, observable through the runtime's session surface. Reset this fixture
and all call/identity counters before each independent variant. This baseline
is test provisioning, not evidence of successful authentication. Supply any
otherwise-required explicit enrollment consent or device-move confirmation
currently and deliberately; unrelated missing consent must not mask bounds.
No central connection or real account is used.

Observe all authentication/enrollment gateway calls and enrollment identity
creation attempts. Identity creation includes an attempted allocation even
if the identity is later discarded. For invalid input the exact expected
counts are **0 calls, 0 creation attempts, 0 submitted identities**.

Retain a caller-visible reference to every submitted mutable credential buffer
solely to inspect clearing. For a fixed-length UTF-16 buffer every former
credential element must be U+0000 after termination; for byte storage every
former credential byte must be 0. A resizable consumed buffer must be empty,
with its former readable backing content cleared. Clearing a different copy
while leaving the submitted buffer readable fails. Results must contain no
credential-bearing value or buffer reference. This checks observable submitted
buffer clearing, without claiming erasure of unrelated immutable strings.
An unavailable observation surface is a verification gap, not a pass inferred
from a return value.

Predicate cases are shared support tests. Runtime cases are shared-entry
integration checks against the actual entry, with the limited gateway above.
UI cases require evidence through the real entry callbacks, rendered fields
and keyboard actions. Keep desktop JVM, Android, iPhone/iPad and macOS
observations separate; a run on one target does not verify another or native
credential handling. Keep installed-device/owner evidence separate from direct
support and runtime results. Each exercised failure/return/cancellation variant
is recorded separately. All variants start NOT RUN.

## CEN-V1-001 — shared account/password boundaries

**Status: NOT RUN. Layer: shared support.** References: E2–E4, E6, R-AUTH,
R-SHARED; Q-SEC-07.

Apply the shared sign-in support predicate and the shared enrollment support
predicate independently to each row. Enrollment uses an otherwise-valid name
for its capability. The frozen expected result is dispatch eligibility for
these bounds; it does not grant authentication or enrollment approval.

| Row | Account | Password | Account/password units | Expected eligibility |
| --- | --- | --- | --- | --- |
| B01 | `""` | `P(1)` | 0 / 1 | false |
| B02 | `" \t\r\n"` | `P(1)` | 4 / 1 | false |
| B03 | `A(1)` | `P(1)` | 1 / 1 | true |
| B04 | `A(127)` | `P(255)` | 127 / 255 | true |
| B05 | `A(128)` | `P(256)` | 128 / 256 | true |
| B06 | `A(129)` | `P(1)` | 129 / 1 | false |
| B07 | `A(1)` | `""` | 1 / 0 | false |
| B08 | `A(1)` | `P(257)` | 1 / 257 | false |
| B09 | `" cedar.fx "` | `" "` | 10 / 1 | true |

Expect exactly the table verdict for both operations and both enrollment-name
capabilities. In particular, the password's lower bound is length one, not
nonblank. Direct predicate evaluation provides no evidence of dispatch counts,
buffer clearing, rendered invalidity, edited-value retention or IME behavior.

## CEN-V1-002 — enrollment display-name capability and boundaries

**Status: NOT RUN. Layer: shared support.** References: E3–E4, E6, R-AUTH;
Q-SEC-07.

Use account `A(1)`, password `P(1)` and evaluate enrollment support for each row.

| Row | Name capability | Display name | UTF-16 units | Expected eligibility |
| --- | --- | --- | --- | --- |
| D01 | supported | `""` | 0 | false |
| D02 | supported | `" \t\r\n"` | 4 | false |
| D03 | supported | `N(1)` | 1 | true |
| D04 | supported | `N(119)` | 119 | true |
| D05 | supported | `N(120)` | 120 | true |
| D06 | supported | `N(121)` | 121 | false |
| D07 | unsupported | `""` | 0 | true |
| D08 | unsupported | `N(1)` | 1 | false |
| D09 | unsupported | `" "` | 1 | false |

Expect exactly the table verdict. An unsupported name must be empty, rather
than merely blank. Test the unsupported-name runtime condition directly even
when its UI exposes no display-name field.

## CEN-V1-003 — UTF-16 upper bounds and Unicode preservation inputs

**Status: NOT RUN. Layer: shared support.** References: E1–E4, E6, R-SHARED;
Q-SEC-07.

For the field named below, use the supplied value and otherwise-valid minimum
fixtures. Exercise account/password rows in both sign-in and enrollment.
Display-name rows apply to supported enrollment. The decomposed row uses that
value for account/password and for the name when supported.

| Row | Field | Exact value | Independent unit calculation | Expected eligibility |
| --- | --- | --- | --- | --- |
| U01 | account | `R(64)` | 64 × 2 = 128 | true |
| U02 | account | `R(64) + "a"` | 128 + 1 = 129 | false |
| U03 | password | `R(128)` | 128 × 2 = 256 | true |
| U04 | password | `R(128) + "p"` | 256 + 1 = 257 | false |
| U05 | display name | `R(60)` | 60 × 2 = 120 | true |
| U06 | display name | `R(60) + "n"` | 120 + 1 = 121 | false |
| U07 | account/password/supported name | `"e\u0301"` | 1 + 1 = 2 | true |

These expectations count code units, not visible symbols or graphemes. U07
must remain the two-unit decomposed spelling in forwarding/edit checks; its
one-unit composed form `"\u00E9"` is a different edited value. This predicate
case alone does not prove preservation or forwarding.

## CEN-V1-004 — real shared runtime rejects before gateway or identity creation

**Status: NOT RUN. Layer: actual shared runtime entry.** References: E2–E4,
E6, R-AUTH, R-IDENTITY, R-SHARED; Q-SEC-07, partial Q-SEC-01/04.

Submit every false row in CEN-V1-001 and the account/password false rows in
CEN-V1-003 to sign-in and enrollment directly. Submit every false row in
CEN-V1-002 and U06 directly to enrollment in its specified capability.
Allocate fresh submitted buffers for each row. Disable real networking and
make any gateway invocation an observed test failure. Use the frozen table
verdicts as the oracle, independently of any support predicate result.

For every individual invocation, expect:

1. Observable invalid-input rejection, with no success/authenticated result.
2. Authentication calls **0**; enrollment calls **0**.
3. Enrollment identity creation attempts **0** and submitted identities **0**.
4. The previously accepted session and its generation unchanged; no accepted
   employee/session replacement or enrollment side effect.
5. Every submitted credential buffer cleared when the invocation terminates;
   no credential-bearing value or buffer in the result.

Correct an invalid oversized value to its exact valid upper boundary using a
fresh buffer, then use CEN-V1-005's refusing-gateway procedure: eligibility must
recover and one matching call must occur. No real authentication is attempted.
A test of only the support predicate cannot satisfy this runtime case.

## CEN-V1-005 — eligible input is forwarded exactly to a refusing gateway

**Status: NOT RUN. Layer: actual shared runtime entry.** References: E1–E3,
E5–E6, R-AUTH, R-SHARED; Q-SEC-03/07/08 (partial).

Invoke sign-in and enrollment independently for each row. For unsupported-name
enrollment replace the table name with `""`; sign-in has no name payload.
Provide current required consent/confirmation. The controlled gateway compares
the exact received scalars while handling the call and returns a credential-free
refusal. It performs no registration or authentication.

| Row | Account | Password | Supported display name |
| --- | --- | --- | --- |
| V01 | `A(1)` | `P(1)` | `N(1)` |
| V02 | `A(128)` | `P(256)` | `N(120)` |
| V03 | `" cedar.fx "` | `" "` | `" Cedar "` |
| V04 | `R(64)` | `R(128)` | `R(60)` |
| V05 | `"e\u0301"` | `"e\u0301"` | `"e\u0301"` |

Expect **1** call to the selected operation and **0** to the other. The gateway
must receive every supplied code unit in the same order, including whitespace
and decomposed Unicode; unsupported name remains exactly empty. No truncation,
trim, normalization, earlier-value substitution or automatic second call is
allowed. Observe a refusal rather than a success or accepted enrollment.
The accepted synthetic session remains unchanged. After return, every submitted
credential buffer is cleared and no result retains a credential value/reference.

The contract does not specify a refusal message/code or valid-enrollment retry
identity lifecycle; those are outside this case's oracle. The exact forwarding
assertions and call counts do not depend on a particular error-message spelling.

## CEN-V1-006 — runtime failure and cancellation clear submitted credentials

**Status: NOT RUN. Layer: actual shared runtime entry with bounded failure
injection.** References: E6, R-AUTH, R-QUALITY; Q-SEC-03/08 (partial).

For both operations use account `"cedar.failure.fx"`, password
`"cedar-test-secret-73!"` and supported name `"Cedar Test"` or unsupported name
`""`. Provide current required consent/confirmation. Run these independently:

| Variant | Action | Exact expected observations |
| --- | --- | --- |
| F01 | Gateway receives the valid input, then throws a safe synthetic failure without credential content | One selected-operation call, zero other-operation calls; failure/error termination rather than success; accepted session unchanged; all submitted buffers cleared after termination; no credential value/reference in a returned failure or propagated exception |
| F02 | Gateway receives the valid input and suspends; cancel the invocation while it is suspended, then await cancellation completion | One selected-operation call, zero other-operation calls; invocation canceled rather than successful; accepted session unchanged; all submitted buffers cleared when cancellation completes; no credential retained in a result/exception |

In F02, do not release the gateway before cancellation completes. Afterwards
release it with the same safe refusal used in CEN-V1-005, and drain the bounded
test scheduler: there must be no additional call or accepted-session change.
The sentinel password must not appear in serialized result/error fields.
No wall-clock race or unbounded wait is an acceptable cancellation schedule.
Together with CEN-V1-004/005 this covers exercised rejection, refusal, thrown
failure and in-flight cancellation; other return paths need separate evidence.

## CEN-V1-007 — real field edits retain oversized and exact values

**Status: NOT RUN. Layer: shared UI callbacks and rendered entry.** References:
E1–E3, E4, R-SHARED; Q-SEC-07/08 (partial).

Start each exposed field at its valid minimum. Through its actual edit callback,
replace account with `A(129)`, password with `P(257)` and supported name with
`N(121)`, one field per independent variant. Repeat the crossing using U02,
U04 and U06. Observe state after the callback and the rendered entry afterward.

Expect the entire new value in transient state, with its exact code-unit count
and content. The field is visibly invalid; it neither retains the prior edit
nor silently clamps to the upper bound. Account/name render the edited content
through ordinary field presentation; the password remains masked. A display
field's viewport may scroll without changing the underlying content.

Correct each oversized edit to its exact valid upper boundary. Expect exact
corrected state and removal of that field's bounds-invalid condition. Independently
edit to V03's whitespace-bearing and V05's decomposed values: retain exact state
without trimming or normalization. No edit alone dispatches an operation.
Inspect the existing route/save-state/diagnostic observation surfaces during
these actions for password-bearing values; none may be persisted or emitted.
Missing observation surfaces remain gaps rather than inferred protection.

A direct call to a support predicate, a reducer or the runtime does not establish
that the field's real callback retains the edit, that masking is rendered, or
that invalid feedback is shown. Keep those observations separately recorded.

**Additive frozen clarification V1-C1, reference E-PRESENTATION-C1:** begin with
enrollment's transient name `N(1)`, then receive identifier-only/name-unsupported
status through the public entry-status flow. The real UI must still offer a way
to edit/clear this nonempty draft. While it is nonempty, enrollment remains
invalid and creates **0** calls and **0** request identities. Clearing through
the real edit callback produces exactly `""`, restoring name-bound eligibility
without restoring previous consent or dispatching. No silent name replacement
is permitted. In English and Arabic entry presentation, where supported, invalid
feedback describes entry limits and that no request was sent; it must not imply
that a gateway already rejected a document. No exact message wording is frozen.

V1-C1 adds this presentation variant before any execution. Its rationale is the
clarified observable behavior plus E1/E3/E4/E5: exact retained edits and an empty
unsupported name require a usable correction action. All earlier V1 fixtures
and expected outcomes remain unchanged and NOT RUN; V1-C1 is also NOT RUN.

## CEN-V1-008 — submit and IME share the entry bounds

**Status: NOT RUN. Layer: rendered shared UI submission and installed keyboard
variants.** References: E4–E6, R-SHARED; Q-SEC-07 (partial).

On each entry, ensure it is idle and all unrelated prerequisites are met. Enter
B01, B02, B06, B07, B08, U02 and U04 independently through real fields. Supported
enrollment additionally uses D01, D02, D06 and U06. Inspect button eligibility,
attempt the button action through the real UI, then attempt its actual IME
submission action as an independent reset variant.

Each invalid variant has a non-dispatchable button and **0** selected-operation
calls, **0** other-operation calls and **0** enrollment identity creation attempts.
IME submission also makes **0** calls and creates **0** identities. Oversized
edits remain exact in state after either attempt. The accepted session remains
unchanged; an enabled keyboard action cannot bypass validation.

Correct to B05 and, for supported enrollment, D05. With current required explicit
consent/confirmation, button submission and IME submission independently become
eligible and each sends **1** matching call to the refusing gateway with exact
values; there is **0** call to the other operation. The refusal grants no access.

A direct invocation of the IME handler can verify that handler's dispatch guard
but cannot establish delivery from a real OS keyboard. Record separately actual
keyboard delivery, callback handling, button eligibility and rendered invalidity.
Unavailable installed keyboard/platform variants remain NOT RUN.

## CEN-V1-009 — edits invalidate stale enrollment or device-move consent

**Status: NOT RUN. Layer: real shared UI edit/confirmation interaction.**
References: E5, E4, R-AUTH, R-IDENTITY; Q-SEC-04 (partial).

Enrollment: begin with valid fixtures and explicitly granted consent. Change
account, password and supported name in independent variants, including a change
to an oversized value followed by correction. Expect consent cleared immediately
on the first change and still absent after correction. A whitespace-only change
or switching between decomposed `"e\u0301"` and composed `"\u00E9"` is an input
change even when the displayed text looks similar. Changing it back must not
restore stale consent. Repeated callback delivery of the identical value is
not an input change; no stronger behavior is specified for that no-op.

Sign-in: begin with explicitly granted device-move confirmation. Change the
account, including the same whitespace/Unicode and oversized-then-corrected
variants. Expect confirmation cleared on the change and not restored by correction
or by changing back. This case imposes no additional sign-in password-change
confirmation rule.

In both flows, correction restores the bounds predicate's eligibility, while
previous confirmation remains cleared. Editing alone makes **0** gateway calls
and creates **0** enrollment identities, with the accepted session unchanged.
Any confirmation-required dispatch needs a new explicit action. A predicate-only
test cannot establish the actual edit-to-consent interaction.

## Verification gaps and decisions

No additional owner decision is needed to define the stated entry bounds.
Capability availability and missing buffer/session/UI observation surfaces must
be recorded as verification gaps without changing the expected outcomes.
The original installed-device and owner-acceptance campaigns remain separate.
This freeze contains no executed result, tested revision, successful enrollment,
authentication, native security qualification or central acceptance claim.
