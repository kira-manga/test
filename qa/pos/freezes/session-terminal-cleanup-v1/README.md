# Terminal session cleanup and application shutdown — expectations v1

This design specifies observable local behavior for terminal logout, account/root
replacement, revocation and application shutdown. It covers immediate access
invalidation, private state and subscription cleanup, cleanup/close failures,
late callbacks, and protected recovery of original unresolved operations.

Version: **FROZEN v1 on 1 November 2026**. All cases are **NOT RUN**.
Fixture authoring labels are not execution results. Cases, inputs and expectations are fixed in this version before
production bindings or execution. This directory contains expectations, not evidence
of implementation, storage-provider qualification or owner acceptance.

The terminal safety acceptance rule is: **a cleanup failure cannot establish
confirmed native closure or authorize a successor writer or session**. Clearing a
screen, a cancellation signal, an attempted close, a timeout or a disconnected
socket does not prove successful cleanup, transaction rollback, native closure
or authority retirement. The old user's local access remains invalidated even
when teardown fails.

Here, a successor replaces the terminating app/human-session scope or writer
owner. Independently authorized sessions on another live client continue under
the healthy Master's current policy.

Leaving a cashier UI, shutting down app-owned resources, intentionally stopping
branch service and transferring master authority are distinct observable actions.
Cashier logout/navigation and a desktop cashier-window close preserve the master
service. Mobile app suspension/termination has the platform's real hosting limits.
An explicit authorized branch stop persists its intentional-stop state. An
ordinary outage or app close does not appoint a replacement or retire the master.

## Requirement sources

Paths below are relative to `qa/pos`. Section citations in `cases.md` use these
short names. Original scenario IDs retain the meaning of the original register.

| Name | Source | Relevant authority |
| --- | --- | --- |
| DIR | `requirements/OWNER-DIRECTIVE.md` | Complete local workflows; independent frozen design; real persistence/communication; cancellation, restart, revocation and recovery |
| DEVICE-DIR | `requirements/OWNER-DEVICE-VERIFICATION.md` | Required non-device integration stays mandatory; separate unrun emulator/simulator/device/owner campaign |
| ARCH | `requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` | §§4–8, 10–12, 18–19, 23: session isolation, master independence, physical evidence and single authority |
| OPS | `requirements/original/POS_OPERATIONAL_SPECIFICATION.md` | §§1–2, 4: branch-local accounts, owner-private access, distinct cash custody and human sessions |
| BLUEPRINT | `requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` | §§1, 3, 4.2, 5.1–5.4, 6, 8: separate roots/token stores, protected pending work, original identity and recovery |
| QUALITY | `requirements/original/POS_TEST_AND_QUALITY_PLAN.md` | §§2–5, 7, 9–11, 13–14, 16; Q-SEC, Q-NAV, Q-DI, Q-IMG, Q-DB and Q-RES gates |
| ACCEPTANCE | `requirements/original/POS_ACCEPTANCE_SCENARIOS.md` | CASH-06/08, OWN-01/02/03, KIT-01/02, PAY-04/05/06, REL-01/03–10, CFG-05/06/07, UX-04/06/07 |
| TRACE | `requirements/original/POS_TEST_TRACEABILITY.csv` | Original scenario layers, role and network/failure obligations |
| RENEW | `contracts/LOCAL-SESSION-RENEWAL-IDENTITY-v1.md` | Existing API contract; authority and verification limits |
| AUTH-STORAGE | `contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md` | Credential-attempt boundary; protected record compatibility; verification boundaries |
| PHYSICAL | `contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md` | Business boundary; public interaction/recovery; financial/inventory invariants; verification boundary |

The original manifest identifies the requirements archive. This focused design
does not replace the 141-scenario register or any earlier frozen expectation.
Passing its cases alone does not pass a complete original scenario or local
readiness gate. A case's source mapping identifies exercised obligations and its
remaining platform, transport, business and owner obligations must stay visible.

## Test layers and separation

`STC-Snn` cases are shared lifecycle cases. Their controllable schedules do not
depend on emulator, simulator or physical hardware. Where L2/L3 is specified,
execute through actual production authentication, authorization, durable SQLite,
operation/recovery services and the protected same-device adapter. Add genuine
local RPC where the available non-device platform supports it. Deterministic
external lifecycle events and failure controls may coordinate the production
path; they cannot replace authentication, storage, business services or transport
with a demo, in-memory repository or an implementation-specific oracle.

L1 may check scheduling/state invariants, but cannot satisfy a case's L2/L3
requirements. Non-device L4 semantic checks may exercise the actual desktop UI;
installed-platform claims belong to the corresponding native case. L5 denotes
the specified adversarial schedule over the real boundaries, not another mocked
unit test.

`STC-Dnn` cases require the actual named platform/native provider, installed app,
OS lifecycle, packaged desktop service or physical device. An emulator/simulator
may supply its own execution record; it does not pass a physical case. Android,
iPhone and iPad are separate profiles. Windows and macOS each need their own
packaged runtime evidence. Record the actual minimum OS, OS version, architecture,
provider, device model and master/client role before execution. The allowed
requirements do not state exact minimum OS versions; inventing one is prohibited.

DEVICE-DIR permits pending runtime campaign execution to live in a separate
testing Issue. It does not move a shared lifecycle defect, missing integration,
failed required non-device test or upstream implementation dependency into that
campaign. Full frozen case expectations remain identical in both records.

## Common assertions

These assertions are part of every applicable case, not optional commentary.

1. **Immediate local denial.** After the accepted terminal boundary, no operation
   initiated through A's old interactive context may reveal new protected data,
   install credentials, publish a private projection, grant an approval or issue
   a new physical instruction. Back, tabs, cached routes and late callbacks show
   zero protected frames from the invalidated context. This does not recall data
   already legitimately disclosed or undo an already performed physical event.
2. **Current authority.** Protected direct reads, commands, subscriptions,
   exports and result lookups recheck actual Master authorization. Reachable
   logout revokes A's current session; offline/uncertain revocation is explicitly
   pending, never reported as confirmed. Paired-device or displayed permission
   hints cannot replace the employee check.
3. **Private isolation.** A's active token handles, permission snapshot, private
   screen/entry state, transient cart, private cursors/projections and private
   media are unavailable in the next ordinary UI. Correctly company/branch/
   revision-scoped shared catalog data may remain. Durable unresolved evidence
   stays protected and keeps its original actor, device, operation and captured
   historical session references.
4. **Teardown truth.** A successful cleanup releases every fixture-owned private
   resource. Failed or indeterminate cleanup remains unsuccessful; native close
   remains unconfirmed where any required close/cleanup has not conclusively
   succeeded; no successor session or writer is authorized. Later callbacks do
   not convert the failed result to success. Already safe unrelated cleanup may
   finish without erasing the protected journal.
5. **No business side effects from rejection/cleanup.** Unless an independently
   admitted original operation commits in the case's specified schedule, the
   delta in sales, collections, cash movements, stock/issues, receipts, tax,
   kitchen tasks, refund applications, liabilities and business outboxes is
   exactly zero. Logout/cleanup cannot close or transfer drawer custody. Allowed
   authentication revocation/attempt/audit updates are separate from business
   effects and must correspond only to the authoritative attempt or session.
6. **Exact original recovery.** Retry/recovery uses the same operation identity
   and semantic content. Current credentials may change only to actually
   authorized fresh credentials; historical actor/session/evidence fields do not.
   Changed actor or material payload under the same identity is denied/conflicted
   with zero business effect. A recovered result never instructs money movement
   or preparation again. Unknown, not-performed, physically performed and
   financially applied remain distinct.
7. **No fabricated security proof.** Diagnostics and exported evidence contain
   no password/verifier/bearer secret or unauthorized private/customer/margin
   value. Shared tests do not qualify an OS key provider, native close, screen
   capture protection, hardware fencing or device custody.

## Execution binding prerequisites

`fixtures.json` provides stable synthetic identities, baselines, independent
numeric expectations, resource probes and schedules. Required bindings:

| Binding | Required observable capability | Missing-binding treatment |
| --- | --- | --- |
| B-PROVISION | Provision separate branch-local accounts/admitted identities through authorized local qualification; installed real credential verifier and production auth services | BLOCKED at the affected production-service layer; no test-only authentication success |
| B-DURABLE | Observe committed Master sessions/rotation/revocation/attempt records, business ledgers/results, protected journal retention and outboxes from an independent fresh connection | BLOCKED; command return values or matching IDs alone cannot establish persistence |
| B-LIFECYCLE | Drive supported terminal/logout/root/shutdown actions and observe authorization, private UI, completion result and fixture resource lifetimes | BLOCKED if required behavior cannot be observed; no assumption that a screen disappearing proves release |
| B-FAULT | Publicly supported coordination/fault boundary for pre/post commit, delayed response/event, cleanup failure, cancellation and close uncertainty | BLOCKED for unavailable schedule; do not manufacture a PASS from an easier boundary |
| B-PRIVACY | Scoped private cache/media access and semantic/frame observation using synthetic canaries | BLOCKED at unobservable privacy surface; no heap/log dump containing secrets |
| B-NATIVE | Installed platform providers/runtime plus controlled native failure, OS lifecycle, close/ownership and packaged service observations | Native/device case remains NOT RUN or BLOCKED; shared fault delivery does not qualify the native provider |
| B-RECOVERY | Authorized same-original operation/revocation recovery and a qualified local independent snapshot where a restore case claims it | BLOCKED if absent; original records must not be rewritten to enable a shortcut |

Use barriers/events, not sleeps, to establish ordering. Record each chosen
schedule and observe its actual admitted/committed boundary. A lost reply never
proves no reservation/commit. Independent read/ledger observations determine
results. Timeout values are execution safeguards, not new business deadlines or
authority. Do not retry unchanged failing runtime configurations indefinitely.

Run local obligations in N1/N2, plus the case's N3–N8 variants. Original
`BASE-OFFLINE` also includes N0; its local healthy-LAN obligations may be observed
without central calls, but its genuinely central portions remain central-deferred.
Central implementation and verification remain held. A central root can be
checked for boundary isolation without logging into or constructing a central
service. A local result never claims the held central journey passed.

## Freeze and result records

Preserve this frozen version and any later independently derived correction
version; never edit a frozen outcome to fit production behavior. Record per-case and per-variant
NOT RUN, BLOCKED, FAIL, PASS or INVALIDATED, tested revision, actual dependencies,
fixture version, platform/OS, driver, network profile, schedule, actual outcomes,
redacted evidence and residual obligations. Do not overwrite an earlier failure
with a later platform's success.

Unresolved execution facts are the platform/minimum-OS qualification, installed
native fault/observation bindings and the owner's eventual device/peripheral
acceptance campaign. The requirements resolve the access, evidence, cleanup and
single-authority expectations; none of those facts authorizes weaker results.
