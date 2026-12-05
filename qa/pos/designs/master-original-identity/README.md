# Master original transport identity and pin

Frozen specification **v1.0.0**. Execution state: **NOT RUN** for every case and
variant. The freeze manifest binds this document, `cases-v1.md` and
`fixtures-v1.json`; it contains no application results.

This focused prerequisite supports local Master/Client identity, admission and
restart work. It covers genuinely acquired original SDK transport identity,
retained display name and host pin, incomplete/mismatched-original rejection,
ownership, cancellation and actual native closure. Acquisition's position within
installation/onboarding is unspecified, including any checkpoint called C1.
Master appointment, branch provisioning and employee permission remain separate.

## Requirement references

References below use the preserved originals in `qa/pos/requirements/original`.
Line numbers identify this archived revision, alongside the named section/gate.

| Ref | Original requirement and exact location | Applicable observable rule |
| --- | --- | --- |
| R1 | [Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), foundation gate table lines 66–71; §4 lines 77–88 | Genuine protected identity survives approved same-master restart; Android initializes protected identity once; unavailable keys produce explicit recovery. Final platform minima require qualification. |
| R2 | [Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), §8 lines 163–176 | One runtime owns the host; secure transport uses durable pinned identity; discovery is advisory; endpoint change preserves identity; provider failure has no permissive/plaintext/in-memory fallback. |
| R3 | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §9 Q-SEC-01/02/07/08/09/10, lines 183–196 | Wrong/changed/retired identity, malformed/partial inputs and wrong scope reject; provisioned startup works without WAN; genuine crypto and secret-free diagnostics. |
| R4 | [Production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §4.1 lines 142–150; §18.1 lines 459–479 | Unplanned restart restores the same device identity and epoch after role/storage checks; human logout/UI lifetime is separate; intentional stop and retirement survive reopening; exclusive runtime/storage ownership. |
| R5 | [Production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §5 lines 156–168; [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §1 lines 14–23 and §3 device/enrollment row, line 97 | Device identity/display profile is separate from employee/session/authority; paired-only access is narrow; no private key in public device records. |
| R6 | [Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), lifetime table lines 113–125, §7.2 line 151 and §11 lines 207–214; [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), Q-DI-01/02 lines 241–242, Q-PERF-06 line 287 | Explicit owners release listeners/jobs/resources; cancellation is propagated except an established durable handoff; never turn cancellation into success; native verification and leak checks remain distinct from mocked evidence. |
| R7 | [Production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §18.3 lines 493–508, §18.4 line 516; [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), Q-RES-04/06/07/10 lines 209–215 | Replacement needs named delegated approval and old-writer isolation; new identity is durably trusted; no private identity-key cloning or bearer-token revival. |
| R8 | [Company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §7 lines 125–136; [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §1 line 23 | Trusted initial enrollment is separate from ordinary offline restart. Authenticated offline first-install provisioning requires its own qualification. |
| R9 | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3–5 lines 46–60, 66–71, 86–125; §14 lines 297–305 | Required layers, synthetic fixtures, network/fault variants, platform roles and denied operations' unchanged business state. |
| R10 | [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01/02/03 lines 30–32, REL-01/03/04/06/07 lines 131–137, CFG-03/04/05 lines 148–150 | Branch/user separation, offline Master authority, original recovery, retired-master isolation and explicit delegated permissions. |

[Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory
separation bullets, permits clearly identified synthetic qualification
provisioning for already-provisioned local behavior. Central implementation and
verification remain held. [Owner device-verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md)
keeps non-device integration, runtime campaigns and owner acceptance distinct.

## Frozen observation contract

- `I0`: the first genuine public transport identity obtained from the selected
  official SDK and its production protected platform provider. `P0`: the exact
  public host pin/key fingerprint associated with that identity. `N0`: the first
  accepted display name, with no intervening authorized rename.
- Capture public values through the supported native acquisition path. Store
  observations separately from these frozen fixture definitions. Later real
  encrypted peer authentication must identify the same `I0` and validate `P0`.
  A fabricated UUID, application signing certificate, standalone signature test
  or matching mock string cannot establish transport identity.
- Compare the public identity/key/pin using the contract's actual canonical
  representation. Preserve the accepted `N0` exactly. No algorithm, key length,
  fingerprint encoding, serialization format or storage ordering is prescribed.
- **Never-networked** for MOI-01 means the fresh protected profile has no prior
  SDK host/client startup, listener, discovery, peer session or network-derived
  identity. Acquisition runs with WAN/LAN unavailable, and observation must
  distinguish absence of networking from denied attempted networking. Interface
  denial alone cannot establish that the SDK never started networking.
- Never-networked acquisition is this suite's assigned standalone prerequisite.
  R1/R3 establish protected identity and offline startup; the originals do not
  name a start-free identity API or an installation checkpoint for acquisition.
  An unavailable supported public path is a disclosed prerequisite gap, never
  permission to substitute another identity or claim native success.
- `S0` is an independently qualified native signing-key observation. The suite
  does not require `S0` and `I0` to differ: their roles require separate proof.
  A key that signs a challenge is insufficient unless it is also the actual
  identity authenticated by the selected transport.
- Data-only tokens in `fixtures-v1.json` are opaque equality-model inputs. They
  can verify comparison/reporting rules at L0/L1. All SDK, protected persistence,
  authentication, ownership and close claims require genuine native L2/L3/L5
  execution; installed/application and physical variants add L4/L6 evidence.
- Every rejected protected operation exposes no protected rows and causes zero
  business, trust, appointment or permission deltas. A rejection audit/diagnostic
  may be appended under policy. It must contain no credentials/private keys.

## Platforms, variants and independent numeric derivations

Run applicable native cases with Windows, macOS, Android, iPhone and iPad as
Master surfaces. Exercise every required Client surface for pin/session cases;
document risk-based pair selection for wider transport variants. Same-device
cases use the protected authenticated adapter. Desktop service accounts,
Android application/service contexts and the iOS active-app context must use
their real protected providers and lifetime rules. Debug/release and installed
native-provider behavior require separate records.

| Bound or variant | Independent derivation and limit of the claim |
| --- | --- |
| Authoritative owners | At most **1** active writer/host for the branch; rejection adds **0**. Concurrent read-only identity requests may coalesce or fail explicitly. R2/R4 do not require a lock on every read-only getter. |
| Restart identity/epoch | Successful same-master restarts have exactly **1** distinct identity and pin. With fixture epoch 7, ordinary restart remains **7**; a properly authorized next-epoch replacement is **8 = 7 + 1**. This does not prescribe the first production epoch. |
| Rejected effects | Stock adjustment fixture starts at 10; rejected `+1` leaves **10 + 0 = 10**. An independently reset authorized control leaves **10 + 1 = 11**. Sales/cash/role/trust/appointment deltas are **0** in rejection variants. |
| Platform pairs | **5 Master surfaces × 5 Client surfaces = 25** ordered pairs. R9 §4.3 explicitly requires all 25 for the wider candidate login/sale/return/close workflow; it does not impose all 25 on every identity subcase. Physical iPhone and iPad remain separate. |
| Original Android candidate floor | `max(CMP API 21, Room3 API 23, P2pKit API 24) = API 24`, starting with arm64. The eventual official dependency/security graph may raise this floor. |
| Original iOS candidate floor | `max(CMP iOS 14, P2pKit iOS 14, ordinary Kotlin 2.4 link minimum iOS 15) = iOS 15`, absent a documented qualified override; arm64 iPhone and iPad. |
| Desktop original candidates | Windows 10 x86-64 and macOS 13 arm64 are starting candidates; Windows arm64 is additional when the full graph supports it. Final minima, providers and packaging remain qualified facts. |
| Restart duration | Q-PERF-07 gives a **provisional 60 s** full ready-to-serve bound at P1 after launch/healthy storage. No separate identity-acquisition/cancellation deadline is specified. Do not apply this P1 target to an unqualified fixture or omit safety to meet it. |

Required profiles: N1/N2 WAN outage/no standby; N3 endpoint change, multicast
unavailable, partition and reconnect; N4 duplicate/lost response/concurrent
requests; N5 process termination, key lock/unavailability, storage failure and
partial persistence; N6 stopped/retired/replaced state. LAN permission denial
and revocation are separate from identity-storage availability. Physical mobile
lock/background/force-stop/reopen and installed desktop closure have their own
runtime campaign records.

## Unspecified policy and contract facts

| ID | Unspecified fact | Fixed safety/reporting expectation |
| --- | --- | --- |
| U1 | Exact public SDK acquisition API and its no-network prerequisites; acquisition's onboarding checkpoint | Record the actual supported path and the never-networked proof. No post-C1 ordering assumption, invented SDK format or fabricated original. |
| U2 | Fingerprint algorithm/encoding, name grammar/normalization, complete public descriptor schema, renamed-name recovery policy | Compare the genuine captured values. A name-only change/absence does not establish a different cryptographic identity; missing original name prevents claiming exact-name recovery. The remedy and whether naming alone gates service are unspecified. |
| U3 | First installation without central connectivity and authenticated package format | Synthetic already-provisioned local fixtures have explicit scope. Fresh identity acquisition alone grants no branch appointment or financial permission. |
| U4 | Exact cancellation error type and the durable handoff point of identity initialization | Report cancellation truthfully; release owned resources; never regenerate an already retained original. Crash/cancel recovery cannot weaken protected trust. |
| U5 | Final supported OS/CPU, native provider, locked-device key accessibility, disposal/resource budget and bounded wait values | Record qualified facts per variant. An unavailable protected key gives explicit recovery/unavailable state; a network timeout never grants replacement authority. No invented resource count or millisecond limit. |
| U6 | Minimal pre-login procedures and public typed error-code names | Protected read/write denial and zero effects are fixed. Wire actual documented procedures/codes without inventing a broad bootstrap grant. |

## Execution and version discipline

Inputs, actions and assertions are frozen before wiring/execution. Capture-first
native values are bindings to the genuine first observation, not replaceable
expected outputs. Hashes in `freeze-v1.json` bind the specification; changes need
a separately derived v2 rationale retaining v1 and its results.

For each case/variant record layer, actual source/dependency/artifact revision,
OS/minimum OS/CPU, protected provider/context, network/fault prerequisites,
captured public original, independent before/after observations, outcome and
remaining gaps. Native closure needs observed release/unavailability plus safe
reopen; a mocked close counter is insufficient. Keep credentials and raw
operational transcripts out of published evidence.

Unrun, blocked, failed, invalidated and deferred runtime evidence remain separate
from PASS. Data-only equality checks cannot close a native integration gate.
This prerequisite suite does not establish full workflow completion, central
registration, owner acceptance or deployment readiness.
