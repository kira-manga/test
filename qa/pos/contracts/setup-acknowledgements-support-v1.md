# Setup acknowledgement supporting contract v1

Owner-authorized implementation sequence, 9 November 2026: implement the E3-005
supporting capability before binding E3-003, then E3-004. This resolves the
supporting dependency inversion without closing any card or waiving its scope.
Apple qualification remains required at final acceptance. Original requirements,
existing independent OSR/AOSF cases and native undecided facts remain authoritative.

## Observable supporting behavior

1. Native installation completion, saved-result delivery acknowledgement, business
   go-live, read, login and RUN are distinct. None implicitly performs another.
   Delivery acknowledgement is an explicit voluntary product action. Go-live does
   not require delivery acknowledgement. An already-live original can receive ACK.
2. Protected setup read, delivery ACK and go-live each require a separate explicit
   current action grant. Append new permission actions without changing existing
   ordinals or expanding an existing grant. Use normal signed policy authoring /
   activation for legitimate provisioning. No manager, administrator, first actor,
   setup actor, central identity or UI flag gains authority by implication.
3. The responsible go-live actor is the currently authenticated local employee
   explicitly granted that action by current activated policy for the exact
   branch/device/session. Record that actor. No delegation or substitute actor is
   supported by this increment; existing exact-action approvals must not silently
   authorize it. Revocation and commit serialize in the existing master transaction.
4. Use existing operation identity, semantic digest, retained result and journal
   mechanisms. A retry of the same operation returns the original durable result;
   changed content conflicts. New operation IDs must not duplicate a prior setup
   ACK/go-live effect or replace its original actor/audit. A lost reply or unknown
   result never authorizes reinstall, import, new credentials or replacement owners.
5. Bind every action to the saved original installation, scope, environment and
   current master. The requester cannot supply readiness, history/custody proof,
   actor, permission, audit timestamp or replacement original as authority.
6. Go-live requires genuine native installation settlement and the actual required
   configuration/opening/import steps to be settled. Unknown/in-progress prerequisites
   refuse without committing go-live. If the existing production surface cannot
   prove a prerequisite, expose that precise unavailable binding and keep it held;
   do not substitute OPERATIONAL/RUN, a caller boolean or a mock readiness service.
7. Commit the acknowledgement fact, original actor attribution, retained result
   and audit atomically through real durable production storage. Rejection changes
   no setup/native/business state. Keep normal existing rejection-journal semantics;
   do not invent an additional rejection audit or new retention/archival policy.
8. Reading does not ACK or go live. Product ACK does not consume/delete the saved
   setup result or its product-level acknowledgement/audit evidence. Native delivery
   envelope lifetime/consumption remains undecided under OSR-I3/OSR-U1; this contract
   specifies neither retention nor consumption and neither may be reported as PASS.
   Disclose only the projection permitted by the read action; current authority is
   also required for retry/result recovery.
   Authority loss provides no read/recovery bypass or inference of absence.
9. Training/live and different branches/installations remain isolated. Go-live
   does not register centrally, prove health, sign in an employee, promote training,
   produce financial effects or qualify native APIs. No P1/native policy is decided.
10. Preserve existing Android bytes and storage/wire schemas. New grammar must use
    additive versioned profiles and fail closed for unknown/unsupported data. The
    whole E3-005 card retains all-platform scope and independent-test requirements.

## Required independent cases before execution

Separate test ownership must derive cases for current authority/revocation, exact
original/environment, distinct ACK/go-live/read behavior, duplicate/conflicting
requests, lost reply/restart, atomic failure, original actor preservation, unavailable
readiness and training/client isolation. Source-derived tests alone do not qualify
this capability. Unimplemented or unbound assertions stay blocked, never PASS.
