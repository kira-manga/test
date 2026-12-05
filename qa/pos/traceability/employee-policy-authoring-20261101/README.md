# Shared employee-policy authoring — 1 November 2026

Owning scope: #13/#15/#40; native integration #51/#59. This source change is
based on `47400b1db5aced21b37b5720542caba12503b37c`; the commit containing this
record identifies the integrated production and test sources.

## Implemented and reviewed

The shared setup screen connects complete replacement-policy entry, exact native
preparation/review, separate named-company-head approval, separate activation
confirmation and original-only inspection/recovery. Review includes the employee,
predecessor/successor, every grant/limit/delegation ceiling, session cap, throttle
scalar and nullable approval policy. English/Arabic labels are provided. Human
money/percentage values supplement the existing explicitly labelled raw units.

Reusable workflow/state belongs in `commonMain`; Android supplies thin existing
native-owner delegates. No schema, policy-engine, RPC format, approval lifetime
or native security guard changed. Master/native services remain authoritative.
Caller head buffers clear on rejection and dispatch paths; stale-owner replies
cannot publish policy/success into another owner's presentation.

Source review found an undispatched-activation recovery dead end. After a busy
admission, only a fresh fully joined native APPROVED recovery can restore this
same original's explicit activation confirmation. It never automatically
resubmits or renews authority. Native signing/dispatch/pending/terminal phases
remain held or original-lookup-only. Corrected source review was accepted.

## Automated evidence

Affected UI/gateway JVM and Android production compilation and Android application
Kotlin compilation completed successfully. A prior compilation attempt stopped
for Gradle GC thrashing; it reported no source error and remains a separate failed
build result. Normal corrected build logs are retained.

The initial frozen-v1 JVM run completed with **exit 1**: UI 75 methods,
50 reported passing / 25 failing, zero errors or skips. The 20 existing
regressions passed. Of the 55 new methods, seven public-data and eighteen rendered
methods failed before intended behavior could be checked: the supplied public
example and valid fixtures incorrectly used `ORDER_READ/READ`. The actual public
verb is `PERFORM`; `ORDER_READ` is the action. Gateway execution did not run
because the UI task failed first.

Do not treat the initial new negative-test passes as constraint verification:
invalid baseline construction masked fourteen intended grant rejections and
contaminated six other grant negatives. Original sources/results remain retained.
This is a specification defect, not proof of an application security defect.

[Immutable v1](../../freezes/employee-policy-authoring-v1/README.md) remains unchanged.
A separately independently derived [v2 correction](../../freezes/employee-policy-authoring-v2/rationale.md)
changes only twelve valid grant verbs, retaining every original business/numeric
expectation and unsupported READ as rejection subruns. The corrected full public
contract is captured in [v2](../../freezes/employee-policy-authoring-v2/LOCAL-EMPLOYEE-POLICY-AUTHORING.md).
The original authoring-contract example remains historical; the explicit
[public vocabulary](../../contracts/LOCAL-EMPLOYEE-POLICY-VOCABULARY.md) resolves it.

Corrected v2 execution completed normally: **63 methods passed, zero failures,
errors or skips**: 33 public-data/input, 24 rendered Compose and six coordinator
early-admission methods. The focused Gradle batch exited 0 in 2m 8s. All original
61 methods remain, plus two distinct malformed-permission public-input methods.
The 20 unchanged regressions passed separately in the initial run on the same
production source/configuration; they were not rerun or counted in this batch.

[Actual method results](RESULTS.json) · [174-vector matrix](VECTOR-MAP.csv) ·
[Exact partial assertions and limitations](BINDINGS.json) · [Review](REVIEW.md).
The mapping has 57 partially bound and 117 wholly unbound vectors. No whole
vector/group is passed. The two malformed-permission public-input subruns passed;
complete controlled-owner/native rejection obligations remain NOT_RUN.

Both freezes retain 45 groups / 174 named vectors: 26/113 controlled, 14/56
production and 5/5 owner-platform. Specification counts are not passing tests.
No genuine native, production SQLite/RPC/restart or owner-platform result follows
from these controlled checks.

## Still required

- Positive native preparation/signing/activation, current Master authorization,
  persisted grant/session-cap consequences, revoke/commit races and exact outcomes.
- Genuine original native custody/current-schema storage, restart/restore and
  admitted local RPC; official P2pKit #531 remains a protected remote dependency.
- The previous 49 authorization fixture failures occur before assertions at the
  legacy schema-6 opener versus current owned schema 7. They do not verify the
  policy engine; no accepting replacement builder was introduced.
- The editor requires explicit employee/revision because a current-policy directory
  is not available through this setup port. Unknown preparation without a native
  reference stays held; unresolved cold signing may lack a full display definition.
- Installed-platform/RTL/accessibility/native lifecycle and owner acceptance.
  No new APK or complete-platform claim follows from compilation or controlled UI.

All original requirements and 141 scenarios remain authoritative. Whole/native
outcomes remain NOT_RUN unless explicitly executed in a later result record.
**Development incomplete; not owner-ready; central implementation and verification held.**
