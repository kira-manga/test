# Application LAN attachment — frozen cases v1

Scope: explicit application Start/Connect in #49/#50. Every case is `NOT RUN`.
This specification freezes observable behavior, not SDK implementation details.

## Sources and coverage

- **L1–L7:** [application LAN contract](../../contracts/local-application-lan-attachment.md), numbered clauses 1–7.
- **H1–H6:** [Master Host handoff](../../contracts/master-rpc-host-handoff-v1.md), numbered clauses 1–6.
- **T-native, T-single, T-boundary:** [selected-Master trust](../../contracts/client-selected-master-trust-v1.md), Existing-only native handoff, Single selected original, Verification boundary.
- **O-authority:** [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets.
- **O-device:** [device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), implementation closure and deferred runtime testing bullets.
- **A:** original `POS_ACCEPTANCE_SCENARIOS.md`: REL-01, REL-03, REL-07, UX-06, UX-07. These are partial mappings; the following cases do not complete their business workflows.
- **Q:** original `POS_TEST_AND_QUALITY_PLAN.md`: §§2–3; §4.2 N1–N5; Q-SEC-01/02, Q-RES-04, Q-DI-01/02, Q-NAV-07; §§14/16.
- **G:** original `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md`: §§4, 6, 8 and 11, explicit Host, physical/numeric LAN, identity pinning and service ownership.

## Harness and result rules

`fixtures.json` supplies synthetic selections, opaque identity symbols and bounded scripts.
Use the production application validation and shared retained attachment paths with
controlled native/SDK contract ports. The symbolic readbacks and transport observations
exercise composition only: they are neither native approval nor real Host/Client success.
Do not invent signed evidence, weaken native verification, supply UI trust pins or substitute
a permissive production trust store to wire a case. An unwired case remains `NOT RUN` or
`BLOCKED`, with the exact missing boundary recorded.

Use deterministic barriers at admitted original read, construction, target close and LAN
open/observation. No timing sleeps or retry-until-green. Record public owner/resource identity,
status, published endpoint and contract-port events, including entry and confirmed completion
of close. Counters refer to one independent case/variant, never a cumulative suite.

The event vocabulary is descriptive, not a proposed application API:
`retain`, `HostOriginal.read`, `ClientOriginal.read`, `ApprovedMaster.read`, `target.fence`,
`target.close.enter/confirmed`, `HostFactory.create`, `ClientFactory.create`, `LAN.open`,
`LAN.observe`, `LAN.close.enter/confirmed`, `factory.close.enter/confirmed`, `custody.release`.
Also observe attempted install/recreate/reopen, old-target ceremonies, gateway/session/admission/
permission publication and launch-record writes. A returned value alone is insufficient when
its transport observation or required close is still pending.

For every refused input/selection, assert no new LAN open, factory, native transfer/close,
Master install/recreate/reopen, trust import/repair/sign, authority publication or launch-record
mutation. Preserve any already retained owner/resource/selection unchanged. Read-only validation
is not a business mutation. Each matrix row is an independent variant; do not take a Cartesian
product. Direct application requests must be covered, not only disabled UI controls.

## Shared validation cases

| ID | Frozen fixtures and actions | Exact expected result and effects | Sources / mappings |
| --- | --- | --- | --- |
| ALAN-V01 | Use `policy_counts` with otherwise valid selections. Independently submit one CIDR, 64 CIDRs, missing CIDRs, empty CIDRs, 65 CIDRs, and each `bad_cidrs` value. Hold any subsequent acquisition. | Counts 1 and 64 satisfy this guard only. Missing/0/65 and malformed/non-private policy refuse. No default inferred from the physical address. Refusal has the no-effects assertions above. Valid input may become retained/pending; it is not actual listening/connected. | L1/L4; Q-SEC-01/02, G §8 |
| ALAN-V02 | Independently substitute each `local_address_variants` into the selected physical address and each `endpoint_address_variants` into Connect. | Only the canonical numeric approved-subnet addresses marked `eligible` satisfy this guard. DNS, loopback, public, malformed/ambiguous numeric forms and private addresses outside the explicit subnet refuse. No DNS/discovery lookup or endpoint correction. | L1; Q-SEC-01/02, G §8 |
| ALAN-V03 | Independently use `interface_variants` with the same approved address. | Explicit eligible physical Wi-Fi and Ethernet satisfy this guard. Missing, VPN, cellular, loopback and unqualified interfaces refuse. A matching IP cannot supply missing physical eligibility. No automatic interface selection. | L1; Q-SEC-02, G §§4/8 |
| ALAN-V04 | Independently use `listener_ports` for Start and `endpoint_ports` for Connect. | Listener 0, 1 and 65535 are eligible; -1 and 65536 refuse. Client endpoint 1 and 65535 are eligible; -1, 0 and 65536 refuse. Port 0 is not replaced with a guessed port or persisted default. Actual assigned-port publication is ALAN-C02. | L1/L2; Q-SEC-02 |

## Shared composition cases

| ID | Frozen fixtures and actions | Exact expected result and effects | Sources / mappings |
| --- | --- | --- | --- |
| ALAN-C01 | Start on each `master_refusals` lifetime. For missing/mismatched/legacy/uncertain original, let existing-only read return the corresponding failure; also exercise initial Kit retained and earlier initial Kit creation with no current handle. Repeat the same request. | Refuse; zero Host factory and LAN opens. No Master install, recreation, reopening, original capture/repair or substitution. Initial/partial Kit history cannot become eligible because its handle is null. Same failed owner remains retained; repeating cannot trigger replacement acquisition. | L2/L4; H2/H4; REL-01, Q-DI-01 |
| ALAN-C02 | On `master_existing`, Start `host_zero`; hold Host original read. Join an identical request, then report the exact original, exact ready factory and actual listening at `actual_host_endpoint`. | `retain` precedes first original read. Both requests share one owner, one original acquisition, one Host factory and one LAN open. Use the exact existing Master and original/name; no new Master. READY before LAN observation is not listening. Only actual listening publishes port 42017; it never publishes 0 or a guessed port. Master teardown/Room-history/key close counts stay zero. | L2/L4/L6; H1/H3/H4; REL-01, Q-DI-01/02 |
| ALAN-C03 | Connect `client_primary` on `target_a/action_a`. Script two existing-only native originals; independently hold each read and actual target close. Then return the exact matching Client factory and controlled connected observation. Attempt a new ceremony on the old target after transfer. | Retain exact target, action, selection and owner before acquisition. Both native reads finish before `target.fence`/`target.close.enter`; each original read once. `target.close.confirmed` precedes Client factory creation; neither a close request nor reported stopped state is confirmation. Exactly one reconstructed Client preserves complete original identity/name and original Master selection. One LAN open for the exact selected endpoint; old target admits zero new ceremonies after transfer. No second target or factory. | L3/L4; T-native/T-single; Q-SEC-01, G §8 |
| ALAN-C04 | Use `client_read_refusals`: target original missing, approved-Master evidence missing, either read failed, or discovery/UI fingerprint present without native evidence. Repeat Connect; offer the UI fingerprint as substitute evidence through the exposed application request if representable. | No factory, LAN open or selected-trust publication. No native fence/close caused by the failed transfer; successful completion of both originals was absent. Native UI DATA, discovery or caller pins cannot repair evidence. Zero repeat import/sign/repair and zero replacement acquisition; retain failed selection. Never add a pins/trust argument solely to run this test. | L1/L3/L4; T-native/T-single; Q-SEC-01 |
| ALAN-C05 | Independently inject `client_binding_mismatches`: approved original from another target/action, changed target original, wrong scope/device/key/branch AppId. Separately use `factory_identity_mismatches` after the correct actual target close. | Preconstruction mismatches refuse without replacement, native transfer or LAN open. Complete actual factory identity/name mismatch gives one factory attempt, zero LAN opens/publications, and cleanup of that exact returned role. No copied fingerprint, SDK cache or earlier READY can authorize use. Unconfirmed cleanup retains custody. | L3/L4; T-native/T-single; Q-SEC-01, O-authority |
| ALAN-C06 | For Host and Client, join an identical pending/active selection. Independently try each `conflicting_selections` after the first is retained: another policy/interface/address/listener, another endpoint, another target, another pairing action; include Host port 0 followed by requested 42017. | Identical requests use the same owner/acquisition. Every conflicting selection refuses before new acquisition; existing selection and eventual endpoint remain unchanged. No new factory/open/target, election or retarget. Requested 42017 differs from retained requested 0 even when the actual assigned port is 42017. | L3/L4; H1/H4, T-single; REL-03, Q-RES-04 |
| ALAN-C07 | For each role independently, cancel waiter A or lose delivery after admission at the bounded `waiter_stages`; waiter B joins the exact retained request. Release the same barrier and provide the scripted observation. | A's cancellation is not success and not actual close. Admitted work survives; B observes the same owner/result. At most one original acquisition, factory and LAN open, with the same target/action. No replacement on lost delivery and no publication before actual transport observation. | L4/L5; H4/H5, T-native; UX-06, Q-DI-02 |
| ALAN-C08 | With an admitted request, then again with a controlled active transport, independently remove the button waiter, dispose/recompose the UI, lock or log out. Retained service/setup scope remains current. | No cancellation of owned acquisition, duplicate attachment, implicit SDK/native/LAN close, Master teardown or replacement. An identical request rejoins the same owner. These shared events do not prove OS background availability; native availability changes must be reported truthfully in qualification. | L5; H3/H5; REL-07, UX-07, Q-DI-02, Q-NAV-07 |
| ALAN-C09 | Use `failure_scripts`: definitive construction/open failure; admitted construction with outcome unknown; LAN/factory close with confirmation withheld. Repeat the retained selection and attempt a conflict. | Definitive failure is unavailable, not active. Unknown construction/cleanup cannot be reported as confirmed closed or replaced. Both retries preserve custody and cause zero replacement acquisition/factory/open. Pending work remains pending; uncertain cleanup is distinguishable. Actual cleanup confirmation, when later supplied, is required for release; no reset to a usable fresh lifetime. | L4/L6; H4/H5, T-native; Q-DI-02 |
| ALAN-C10 | For each role, retire at `retirement_stages`, including actual Client target-close pending. Attempt another request; then deliver each late result and hold each applicable exact-role/native/LAN close confirmation. | Retirement denies new work immediately. Drain the same admitted acquisition; zero endpoint/connected publication after retirement, including late successful open. No factory before actual Client target close. Any exact resource returned late must be actually closed before its custody releases. While close is unconfirmed, close remains pending/unknown and release count is zero. No second acquisition; no Master teardown/native-history/key release caused by LAN retirement. | L4/L5; H5/H6, T-native; Q-DI-02, REL-07 |
| ALAN-C11 | From a controlled active attachment, issue LAN-only close twice; hold then confirm exact cleanup. Repeat the original request and try a different selection after confirmed close. | One owned cleanup; before confirmation no false closed/released result. Confirmed close is terminal for that attachment; subsequent requests cannot reopen or reset it. The existing Master service/history remains authoritative and alive, with zero teardown/install/recreate/reopen events. Client original target cannot resume ceremonies. | L4/L5/L7; H3/H5/H6, T-native; REL-01, UX-07 |
| ALAN-C12 | Independently script pending acquisition, factory READY without LAN observation, actual listening/connected, definite unavailable transport, unknown cleanup and confirmed closed. Refresh twice; then drop transport and supply another discovery endpoint. | All six contract states remain distinct. Actual active status requires listening/connected observation of this exact transport. Two explicit Refresh calls reobserve that same transport without creating/opening/reconnecting it. No automatic refresh loop, retarget or master election after loss. Another discovered endpoint does not change the retained endpoint or trust. | L4/L6; T-single; REL-03/07, Q-RES-04, G §8 |
| ALAN-C13 | On Start and Connect, move through controlled actual transport status with no employee authentication. Observe exposed output and authority/launch sinks; close and simulate a fresh shared application scope with no approved LAN selection. | Zero authenticated business gateways, employee sessions/grants, device-admission changes, protected business effects or trust changes from attachment alone. Zero LAN consent/configuration/endpoint/pin additions to the launch record. Fresh scope cannot auto-open LAN from prior UI/launch data; it requires new explicit approved selection. This is shared composition only, not persistence/restart or Master business-enforcement evidence. | L1/L6/L7; T-boundary, O-authority; REL-03, Q-SEC-01/02 |

## Separate native and actual-LAN qualifications

All rows below are `NOT RUN`. They are required qualifications, not controlled-test passes
and not permission to defer missing implementation or failed non-device tests. Attach exact
revision, platform/minimum OS, prerequisites, unchanged steps, observations and verdict on
execution. Use isolated synthetic provisioning; central implementation/verification stays held.

| ID / layer | Prerequisites and unchanged actions | Expected result / qualification boundary | Mapping |
| --- | --- | --- | --- |
| ALAN-Q01 / real native integration | Provision an existing operational Master with authentic current record6/allocation/branch originals. Also use a fresh retained initial Kit and prior-creation/null-handle lifetime. Perform Start, duplicate, logout and LAN close. | Genuine existing-only recovery/yield and exact official Host reconstruction; fresh/partial-created lifetime refuses without repair. Operational Master/history/custody survives LAN-only close. Controlled ALAN-C01/02 cannot establish native yield, ownership, history or persistence. Required non-device portion belongs to #59; installed runs to #63. | L2/L7, H2/H3/H6 |
| ALAN-Q02 / real native integration | Complete a genuine approved original pairing on the exact retained fresh target/action using supported native custody/signatures. Connect; vary wrong target/action/original evidence; hold/observe actual old-target cleanup where feasible. | Authentic same-owner readback, both originals before fencing, actual exact target close before official Client reconstruction, exact singleton original-Master trust and no UI-pin substitution. Old ceremonies stop. No supplied fixture proves signatures, native approval or durable trust. #59 native integration and #63 platform runs remain separate. | L3, T-native/T-single |
| ALAN-Q03 / actual LAN | Two qualified app instances on explicit eligible physical Wi-Fi/Ethernet and numeric approved subnets. Run Start with 0, Connect to observed port, explicit Refresh, WAN absent at startup, peer isolation/packet loss and LAN permission denial/revocation. | Actual assigned port, secure original-identity connection, no public service prerequisite, truthful loss/unavailable/unknown status, and no reconnect/retarget/writer election or insecure fallback. Exercise API24 and API31+ Android separately and each supported desktop/iPhone/iPad role; record actual minimum OS instead of guessing it. JVM control observations are not LAN or installed/native qualification. | L1/L2/L6; REL-01/03, Q-SEC-01/02, Q-RES-04, G §§4/8 |
| ALAN-Q04 / native lifecycle | On supported service/setup ownership, perform lock/logout/UI disposal, background, process termination/reopen, retirement during acquisition and cleanup failure/uncertainty. Observe actual resources and registration/lease release. | Actual availability truthfully reflects OS constraints; no late publication; exact cleanup completes before custody/native participant release, while LAN-only close preserves Master authority. Unknown cleanup retains ownership. Simulator/emulator results do not establish physical lifecycle. Native/non-device gaps remain #59 obligations where runnable; device campaign is #63. | L4/L5/L7; H5/H6; REL-07, Q-DI-02, G §4 |
| ALAN-Q05 / durable restart and authority | Inspect actual persistent launch records before/after explicit LAN attachment. Terminate/reopen without renewed consent. Separately exercise real authenticated protected operations with missing/revoked employee/session/device authority. | No persisted LAN consent/configuration or automatic LAN restart; Master remains primary current enforcement point and attachment never provides employee/business authority. Genuine production persistence/enforcement cannot be inferred from ALAN-C13 sinks. Owner acceptance is #61 and remains unclaimed. | L6/L7, O-authority; REL-03/07, Q-SEC-01/06 |

## Execution and decisions

Record each case/variant as `NOT RUN`, `PASS`, `FAIL` or `BLOCKED`, with exact revision,
fixture v1, controlled/real boundary, command, expected versus actual event order/counts,
status and side effects. Keep failures and unrun variants; a parent row is not PASS unless
all its required variants pass. Never rewrite this freeze to fit an implementation.
Corrections require a separately versioned requirements rationale preserving v1 and its result.

No new owner decision is needed for these shared cases. IPv6 policy syntax/eligibility,
real interface enumeration, final supported OS/ABI and platform permissions must be qualified
against the chosen official policy/platform combination; this v1 does not invent IPv6 acceptance
or minimum versions beyond the explicitly required Android profiles. Positive native, actual
LAN, durable restart and owner acceptance remain unverified until their own execution.
