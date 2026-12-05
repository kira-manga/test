# Local route restoration supplement v1

Frozen version **1.0**, 29 October 2026. All three cases are **NOT_RUN**;
tested production revision and execution evidence are absent.

This focused supplement covers local route/checkpoint restoration while current
employee, company, branch, device, session and activated permission state change.
It adds representative schedules to the original scenario register; it does not
complete any original scenario or engineering gate by itself.

| Case | Observable boundary | Original scenarios and gates |
| --- | --- | --- |
| LRR-001 | Route-only persistence, authentication quarantine and current scoped reads | OWN-01/02/03, CFG-06; Q-NAV-01/06/07, Q-SEC-04/08 |
| LRR-002 | An authorization result becomes obsolete during an awaited route check; withdrawal followed by grant | CFG-05/06; Q-SEC-06, Q-NAV-03/06 |
| LRR-003 | Multiple referenced-route checks span a policy, session or device change | CFG-05, OWN-02; Q-SEC-01/03/06, Q-NAV-03/06/07 |

`cases.json` freezes action order, observations, citations and expected results.
`fixtures.json` freezes synthetic identities, policy states, checkpoint contents
and private-data markers. Its labels describe test inputs, rather than production
routes, methods, permission constants, status enums or serialized formats.

The withdrawn state in LRR-002 is private transient UI draft and navigation history.
Later permission grants and late restoration replies cannot restore that state.
Fresh deliberate entry into a permitted durable record requires current authority
and a fresh authorized read. The fixture contains no unresolved financial work;
these cases assign no recovery rights or change historical business evidence.

## Execution requirements

Use the actual CMP presentation, production local authentication/protected-read
boundary and durable checkpoint save/reopen path. Required evidence combines
local persistence/service integration with rendered application behavior and the
ordered race schedules: original quality-plan layers L2/L3/L4/L5. A reducer or
hand-written restoration substitute cannot supply that evidence.

Repeat the applicable cases on Windows, macOS, Android, iPhone and iPad local
master/client profiles. Start with WAN unavailable and a healthy provisioned local
authority; repeat delayed-completion schedules over the protected same-device
boundary and supported paired LAN. Native lifecycle/device results remain
unverified until executed on their actual profile.

The following public bindings are unknown and must be recorded before execution:

- Registry-approved local root/tab/route serialization and supported checkpoint
  save, reopen and restoration actions, including the private draft observation.
- Supported provisioning and activation of the fixture's current employee,
  company/branch, session, device-admission and permission states.
- Supported observations/barriers for authentication, referenced-entity validation
  and protected-read completion, including delivery of a real earlier reply after
  the current state changes. Schedules constrain action/completion order without
  prescribing sequential, parallel or combined validation.
- Complete rendered-frame and Back/history observations, current-session validity,
  private-state absence and fresh authorized read results. Exact UI wording and
  production status names remain unspecified; semantic outcomes are fixed.
- A baseline/readback of business records sufficient to establish zero added
  sale, payment, stock, cash-custody or approval effects from restoration and reads.

Missing bindings are execution prerequisites. Keep the cases NOT_RUN until wired;
record a concrete blocked run if a required production observation is unavailable.
There are no new unresolved owner policy decisions in this supplement. Central
implementation and verification remain deferred.

## Requirement authority and freeze

The citation register in `cases.json` points to original requirements and the
assigned behavior-only local read/authentication contracts. The route quarantine
and no-protected-frame expectations come from the original technology guide §5
and Q-NAV-06; current grants and sensitive-cache withdrawal come from company
policy §§1–2 and Q-SEC-06; stale response isolation comes from architecture §8 and
Q-NAV-03. Draft/history non-resurrection is the derived observable consequence of
that withdrawal and invalidation of obsolete private navigation/UI work.

Freeze covers these three files, every case, fixture, input, assertion and expected
outcome. Corrections require a separately versioned, independently derived
rationale and preservation of this version. SHA256 seals and permitted-input
attestation are retained locally. No application or service execution is claimed.
