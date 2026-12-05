# Original local SDK-bound device admission — design v1

Scope: #49 → #16 → #3. Version **1.0.0**, ready for freezing before wiring or execution. **Every case and variant is NOT RUN.** This specification makes no implementation, native qualification, test-pass or owner-acceptance claim.

The subject is the first revision-zero admission of one new device on the actual original operational branch Master. The complete original V2 native P-256 / official SDK X25519 association and fresh named-head consent exist before consumption. Generic provisioning, a replacement Master, broader re-admission, subsequent LAN/RPC connection, employee login and private serving are outside this design. Later protected changes appear only as competing cuts or retained-history recovery fixtures.

## Sources and citations

Case citations use the following aliases and the named source sections. Original scenario references are partial requirement mappings; this admission suite does not complete their wider business workflows.

| Alias | Authoritative input |
| --- | --- |
| A | [LOCAL-ORIGINAL-DEVICE-ADMISSION.md](../../contracts/LOCAL-ORIGINAL-DEVICE-ADMISSION.md): Entry and authority; Atomic protected effects; Retry, interruption and recovery; Follow-on scope and verification |
| N | [LOCAL-NATIVE-SDK-ASSOCIATION.md](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md): Two distinct identities; Complete original context; Persistence and recovery; Current authority and exact physical lifetime; Additive V2 descriptor profile; Boundaries requiring a separate concrete profile |
| R | [LOCAL-RPC-PHYSICAL-SESSION.md](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md): Observable requirements; Evidence boundary |
| T | [POS_AGENT_TASKS.md](../../requirements/original/POS_AGENT_TASKS.md): T08 — device admission and local human authentication |
| B | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md): §1 authorities; §2.1 identifiers/time; §3 persistence ownership; §4.1 enrollment; §4.2 credentials/approvals; §5.2 execution sequence; §5.3 result/recovery; §8 complete recovery records |
| Q | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md): §2 invariants; §3 layers; §5 command expansion; §7 Q-DB gates; §9 Q-SEC gates; §10 Q-RES gates; §14 OS matrix |
| S | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): OWN-01; CFG-02/03/04; REL-04/10, and their original [traceability rows](../../requirements/original/POS_TEST_TRACEABILITY.csv) |
| P | [POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md): §5 device identity versus employee identity; [POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md): §4 platform floor and §8 official SDK integration |
| O | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md): local scope and mandatory independent design; [OWNER-DEVICE-VERIFICATION.md](../../requirements/OWNER-DEVICE-VERIFICATION.md): required non-device integration versus deferred runtime execution |

[fixtures.json](fixtures.json) preserves the relevant original archive hashes from [original-manifest.json](../../requirements/original-manifest.json). The new contracts are public behavior inputs, rather than test results.

## Layers and execution boundaries

| Label | Required evidence and limit |
| --- | --- |
| DATA | L0/L1 synthetic public-data validation. Controlled keys, decoded certificates, descriptors and permits establish only their stated DATA assertions. They cannot establish native ownership, actual Kit correspondence, durable admission or settlement. |
| INTEGRATION | Required L2/L3/L5 non-device production integration: the actual original native producer and target key owner, actual suitable official Kit identity, actual protected Master runtime, real Room/SQLite production driver, durable commit and actual native/driver settlement. Observe state from a fresh independent read connection and retained original native evidence. A substituted owner, permit, repository or cleanup callback cannot satisfy this layer. |
| INSTALLED | The unchanged applicable cases on actual installed Android, Apple and Desktop adapters. Emulator/simulator/physical execution is separately tracked in #63; owner acceptance is #61. These runs remain NOT RUN here. Missing adapters, known defects or failed required non-device integration cannot be moved into this lane. |

Each INTEGRATION case runs with synthetic, already-provisioned local state, WAN/central unavailable and optional standby absent. Duplicate/concurrent submissions are exercised at the protected admission entry without starting LAN/RPC. Apply original N4/N5/N7 fault ideas to local dispatch, storage and current protected authority; there is no fake central service. Use barriers or saved schedules at observable effect boundaries, never sleeps as race coordination.

Create each independent fixture before capturing its original authority/context. Do not copy a bound Master or its native custody to create another accepting owner. A fresh fixture is a separate original ceremony; retries within a case retain the same original. For every run record case/variant, exact production revision and official SDK version, selected driver/durability policy, platform/OS, original public references, schedule, observed state and outcome. Keep secrets and raw native/database material out of published evidence.

## Shared fixture and oracles

`F-ODA-BASE` has exactly two existing protected admissions, three existing branch accounts (enabled cashier, disabled account, scoped service account), six existing account/device throttles and two existing admission audit events. Each account has its own retained credential/policy state. The requested target is new, revision zero, with no prior admission, request, key or event collision.

All immutable fields in `original_context` are semantic capture references, not an invented native or wire encoding. The frozen fixture procedure acquires native-generated facts before the relevant attempt and retains them unchanged. Execution records those captures as run inputs; an admission result never generates or replaces its own expected facts. Capture the complete actual approved definition and census, including any profile-defined fields beyond the listed minimum. Recapture must compare that same complete original definition in the protected transaction.

Successful first admission has these exact deltas:

| Observable | Before | After |
| --- | --- | --- |
| Protected admissions | 2 | 3; exactly one new target admission with the original revision-zero definition |
| Account/device throttles | 6 | 9; one fresh target throttle for each of the three existing accounts |
| Original target request's `DEVICE_ADMITTED` events | 0 | 1 immutable event joined to this request/action/target |
| Existing admission audit events | 2 | 2 unchanged; total admission events becomes 3 |
| Existing throttle failure counts | 3, 2, 5, 1, 1, 4 | Identical on their original account/device rows |
| Fresh target throttle failure counts | No rows | 0, 0, 0; other initial fields follow the concrete public throttle profile |
| Account/credential/effective-policy replacement; new employee session or business grant | 0 | 0 |
| Stock, cash, financial and business-record changes | 0 | 0 |

`NoNewAdmission` means no target admission, no new target throttle and no successful `DEVICE_ADMITTED` event for this request, with all pre-existing protected/business facts preserved. A separately required refusal audit may exist; it must not masquerade as admission. This predicate applies after conclusive refusal or actual unused/no-child/rollback settlement. It must **not** be inferred while commit or cleanup is unresolved.

`CompletedOriginal` requires durable protected effects **and** confirmed exact original native/driver settlement. Completed recovery joins the retained native final witness with complete chronological protected admission/event/throttle history and returns that original result read-only. Neither a response, a SQL row nor a witness alone satisfies this oracle. Uncertain cases retain their original intent and are reconciled to one allowed final history; no early zero-effect assertion is substituted for uncertainty.

## Profile facts still requiring specification

These gaps are explicit execution constraints, not guessed expectations. Wiring must supply compatible public mappings without weakening [cases.md](cases.md).

| ID | Unspecified fact and effect |
| --- | --- |
| U-01 | The cryptographic proof envelope, native retention layout, native final witness/settlement interface and unknown-outcome status API are not prescribed by N. Freeze their compatible concrete public profile before asserting byte-level proof or status-code boundaries. |
| U-02 | Original expiry duration, authoritative clock rules and equality at the expiry instant are not prescribed. Use the captured deadline and clearly earlier/later instants. No duration or inclusive/exclusive equality rule is invented. |
| U-03 | The complete census/history schema is not enumerated. Capture the actual original approved semantic definition; document which account/security facts it includes. Concurrent addition of a branch account must obey that definition and create a fresh throttle for every account existing at the permitted serialized admission cut. The design does not guess whether an unrelated account creation changes the approved census. |
| U-04 | Fresh-throttle timestamp/backoff fields and expiry constants are unspecified. Zero failed attempts is the fresh fixture expectation; retain actual earlier penalty facts exactly. Do not invent lockout durations or accepting defaults for missing history. |
| U-05 | Final product minimum OS/CPU and concrete adapter/fault interfaces require the compatibility profile. Android API24 and API31+ are required admission variants; Apple/Desktop minimums remain explicit until selected. Original component floors/candidates are not a passed product matrix. |

If a profile cannot express or observe a required boundary, report the affected case unavailable with the missing fact. A DATA substitute is not a passing INTEGRATION variant. Freeze cases, fixtures, assertions, source references and profile mappings before separate execution; any oracle correction requires a retained, separately versioned rationale. Central implementation and verification remain held.
