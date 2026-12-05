# iOS installed identity native boundary — independent test design v1

- Frozen version: `v1`
- Frozen at: 2026-11-09
- Designer: independent test sub-agent
- Implementer: root (production change is not authored by this design)
- Executor: independent test sub-agent (controlled common/JVM); root for any actual Apple runner
- Status: FROZEN before application source, implementation tests, diffs, reviews or existing
  execution evidence were inspected.

## 1. Scope

This design qualifies the owner-approved iOS installed-application identity boundary for a
same-Apple-Team-ID + same-Bundle-ID update/replacement. It is a focused, TEST-ONLY
qualification. It does not design or alter production behavior, build configuration,
credentials, central services or release state.

Owner directive used verbatim as the governing requirement:

> same Apple Team ID + Bundle ID iOS update/replacement accepted only with native
> code-signature verification and all existing custody/security enforced.

The frozen behavior contract supplied with the assignment:

1. Accepted binding/preparation DATA requires an exact expected target **and** a current
   active full-app native observation.
2. Arbitrary serialized bytes alone cannot create an accepted/approved binding.
3. Retained evidence cannot preserve acceptance after native currentness is lost.
4. Simulator, extensions and unknown contexts are never accepted.
5. Historical P1-pending APIs remain refused.
6. Policy acceptance re-observes the native marker on each acceptance and does not rely on
   a public callback or notification acknowledgement.

## 2. Requirement anchors

| Anchor | Relevant requirement |
| --- | --- |
| `qa/pos/requirements/OWNER-DIRECTIVE.md:10-20` | Real local identity/device enrollment; original requirements remain authoritative; no fake central service or insecure default; test design separation and frozen expectations. |
| `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md:6-26` | Independent requirements-only design, frozen expectations and real persistence/authority remain mandatory; simulator/device runs are a separate campaign; unrun/failed are not PASS. |
| `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md:81,148,156` | Device admission maintains a protected device identity; launch reads durable identity/assignment/state before admitting writes; a device identity identifies the admitted application/device, not the employee. |
| `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md:461,560` | Master replacement/epoch and standby preparation use the selected device identity and approved membership; readiness is explicit. |
| `qa/pos/requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md:71,151,153,166` | Device identity and service secrets survive approved same-master restart in protected storage; never clone private device identity or revive tokens; pinned device identity is durable trust. |
| `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md:187,215,218` | Q-SEC-01 wrong/changed device identity; Q-RES-10 no old private-key cloning; Q-RES-13 incompatible app/update preserves pending work without corrupting records. |
| `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md:302,315` | Platform signing/package checks are platform-specific; unsigned local validation must be labelled unsigned and never presented as production signing proof. |
| `qa/pos/requirements/original/POS_AGENT_TASKS.md:240` | Platform-specific signing/package configuration and installed launch/update behavior must be verified; unsigned validation remains labelled unsigned. |
| `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md:138` | REL-08 software upgrade with pending work requires compatible recovery/migration and no lost financial/stock evidence. |
| `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:97,353` | Device/DeviceEnrollment keeps device identity separate from user identity; MasterAssignment binds selected device identity, epoch and predecessor/authority evidence. |
| `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md:26` | Branch-local account identity is independent of device identity; branch scope comes from the authenticated account, not client input. |
| `qa/pos/requirements/original/POS_IMPLEMENTATION_PLAN.md:177` | Signing credentials are external facts; record actual artifact identity rather than faking credential-bearing success. |

## 3. Behaviour under test

The test subject is the common policy boundary that decodes/accepts iOS installed identity
binding or preparation data and the policy-acceptance path that revalidates that binding.
Observable outcomes are:

- an accepted binding/preparation artifact (or its public accepted-state readback), or a
  semantic refusal with no accepted artifact;
- the exact team/bundle target recorded in the accepted artifact;
- the observation context (`fullApp`, `appExtension`, `simulator`, `unknown`) and
  currentness (`currentActive`, `retainedStale`, `absent`) used for the decision;
- no side effects on rejection: no new accepted binding, no approved/current policy flip,
  and no mutation of existing custody/security or previously committed results.

A semantic refusal may be represented by the implementation's public refusal result or a
typed refusal exception. The frozen expectation is refusal plus absence of acceptance and
side effects; a particular message string is not frozen.

## 4. Test layers

| Layer | Description | Claim limit |
| --- | --- | --- |
| Controlled common/JVM | Deterministic observation provider injected into the common policy/binding code, with real serialization and policy decision paths. Covers all frozen cases except where a platform context is unavailable. | Proves policy behavior under controlled synthetic currentness. **Not** native code-signature proof and not an Apple-platform result. |
| iOS simulator native negative | If the repository already exposes an iOS test target, call the native observation bridge on a simulator and assert that a simulator observation is classified non-full-app and refused. | Negative context classification only. A simulator run is not native device signing proof and cannot establish a positive installed-device result. |
| Actual Apple device | Out of scope for this sub-agent. Root/owner campaign runs it. | Unrun here; never reported as PASS. |

The controlled common/JVM run is the only execution planned by this sub-agent. The native
simulator file may be added only after the freeze is committed and only if it is a new test
file requiring no build-configuration change. If it cannot run locally it is reported as
`NOT RUN` with the reason.

## 5. Fixtures and vocabulary

- Expected target `ET(teamId, bundleId)`:
  - `ET-A` = `teamId="TEAM123456"`, `bundleId="com.ukkera.pos"`.
  - `ET-B` = `teamId="TEAM999999"`, `bundleId="com.ukkera.pos"`.
  - `ET-C` = `teamId="TEAM123456"`, `bundleId="com.ukkera.pos.other"`.
  - `ET-D` = `teamId="TEAM123456"`, `bundleId="com.ukkera.pos.widget"`.
- Native observation `NO(teamId, bundleId, context, currentness, origin)`:
  - contexts: `FULL_APP`, `APP_EXTENSION`, `SIMULATOR`, `UNKNOWN`;
  - currentness: `CURRENT_ACTIVE`, `RETAINED_STALE`, `ABSENT`;
  - origin: `NATIVE_BRIDGE` or `SERIALIZED_BYTES`.
- Candidate binding/preparation DATA is opaque serialized input. In controlled tests it may
  be produced by the real serializer; it is never treated as native evidence merely because
  it decodes.
- Fixed controlled observation IDs are deterministic per case so repeated runs are stable.

## 6. Frozen cases

Detailed cases are in
`qa/pos/freezes/ios-installed-identity-native-boundary-v1/CASES.md` and the machine-readable
`cases.json` in the same directory. Stable IDs are `IOSID-01` through `IOSID-17`.

Summary:

| Group | IDs | Behaviour |
| --- | --- | --- |
| Positive acceptance | IOSID-01..03 | Binding, preparation and update/replacement accepted only with exact `ET` plus current active `FULL_APP` native observation. |
| Target/evidence gating | IOSID-04..11 | Team/bundle mismatch, missing expected target, missing observation, stale observation, arbitrary bytes, retained acceptance after loss, public-callback claim versus native re-observation. |
| Historical API refusal | IOSID-12 | Pre-P1 pending APIs stay refused. |
| Context refusal | IOSID-13..15 | Simulator, extension and unknown contexts refused. |
| Custody and no-side-effect | IOSID-16..17 | Valid identity does not bypass existing custody/security refusal; rejected attempts preserve prior accepted state and committed results. |

## 7. Explicit non-claims

- A controlled/JVM pass is not an Apple code-signature verification result.
- A simulator refusal is not evidence that a physical device accepts or rejects any target.
- No test in this design authorises release, central integration, live migration, real
  financial operation or deployment.
- An unrun, blocked or failed case is never recorded as PASS.

## 8. Unresolved owner decisions / wiring latitude

- The exact public refusal error category or message is not specified. Wiring may assert a
  stable public category in addition to the frozen semantic refusal, but may not weaken it.
- Whether preparation is a distinct public operation from binding acceptance is resolved
  during wiring without changing the required exact-target plus current-full-app condition.
- The particular existing custody/security precondition used for IOSID-16 is selected from
  the supported public fixture during wiring. The frozen expectation remains: identity
  evidence does not bypass the refusal and no custody state is mutated.
- Update versus replacement entry points are mapped to the public operation(s) during wiring;
  both must follow the same target, observation, context and currentness rules.

## 9. Design-isolation attestation

Before this freeze was committed, the designer read only these allowed inputs:

- `AGENTS.md`;
- `qa/pos/AGENTS.md`;
- `qa/pos/requirements/OWNER-DIRECTIVE.md`;
- `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md`;
- `qa/pos/requirements/original-manifest.json`;
- the original requirement files cited in section 2, all under
  `qa/pos/requirements/original/` (the excluded `BACKEND_ARCHITECTURE_REVIEW.md` and
  `backend-review/generator-verification.json` were not read);
- the assignment message's owner directive and explicit behavior contract.

No application source, implementation diff, build log, implementation-derived test,
implementation review or existing execution evidence was read before this freeze. The
designer did list directory names under `qa/pos/designs`, `qa/pos/freezes` and `qa/pos/wiring`
to avoid output-name collisions; no design/freeze/execution file contents were read. Git log
subjects were visible and were not used as test expectations. The freeze is committed before
any source or test inspection; the subsequent executor phase may inspect source to wire the
frozen cases without changing expectations.
