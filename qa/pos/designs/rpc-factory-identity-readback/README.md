# RPC factory identity readback — frozen v1

Frozen 3 November 2026. This specification covers the #48/#49 factory-identity
increment and supporting F13 boundaries. Every case is `NOT RUN`; this directory
contains acceptance requirements, fixtures and oracles, not execution evidence.

A factory-created official `RpcHost` or `RpcClient` exposes an immutable
`localIdentity` snapshot of its actual owned authenticated-v2 Kit: `appId`,
`peerId`, `fingerprint`, canonical app-bound `pairingQr`, and exact `deviceName`.
Construction and reading this snapshot do not start LAN or grant native/POS
admission. The snapshot stays exact and readable after the owner's actual close.

The existing V2 public native-association DATA retains **four** transport fields:
AppId, PeerId, fingerprint and QR. Its original correspondence check must compare
all four exactly. The native owner separately retains the original acquisition
device name and must compare it exactly with the actual factory snapshot. Do not
add a device-name field to V2 DATA or reinterpret its existing bytes. An otherwise
matching four-field descriptor with a different factory name fails the owner's
original-acquisition check.

Use matching suitable official core/LAN/RPC artifacts with the rc11 factory
contract. Record the exact official release, public source and resolved artifact
set before attributing SDK results. Historical rc8 selection in the original
identity contract does not authorize mixing versions, archived patch application
or a maintained POS SDK fork. This increment changes no lifetime, expiry, budget,
permission or cryptographic policy.

## Sources

| Key | Requirement and section |
| --- | --- |
| S-F | [Official immutable rc11 local-identity contract](https://github.com/p2pKit/P2pKit/blob/f4685604b726c0896711d437383accded235cba2/docs/rpc/local-identity.md): factory-owned `RpcHost.localIdentity` / `RpcClient.localIdentity`, five fields, exact explicit names, construction boundary and post-close readability; [upstream #540](https://github.com/p2pKit/P2pKit/issues/540). |
| S-N | [Native/SDK association](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md): Two distinct identities; Complete original context; Persistence and recovery; Additive V2 descriptor profile; Boundaries requiring a separate concrete profile. |
| S-P | [Physical session](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md): Observable requirements; Evidence boundary. |
| S-I | [Original login identity](../../contracts/LOCAL-RPC-IDENTITY-v1.md): Required behavior; Verification boundary. |
| S-O | [Owner directive](../../requirements/OWNER-DIRECTIVE.md): local scope and Test-design separation; [device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md). |
| S-T | [Original task catalog](../../requirements/original/POS_AGENT_TASKS.md): T08 device admission/local human authentication; T09 master hosting/RPC adapters. |
| S-Q | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md): §§2–5, Q-SEC-01/02/07/09/10, Q-RES-04/10/13, §14 and §16. |
| S-B | [Original scenario register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): OWN-01/02, REL-01/03/07/08, UX-05 and Completion evidence. |
| S-L | [Original technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md): §§2, 3, 4, 8 and 11; official-version qualification, distinct device/employee identity, advisory discovery and protected restart. |

F13 and #48/#49 are the assigned transport scope. T08/T09 and the listed original
scenarios/gates supply the original mapping; this bounded increment cannot roll
up those complete scenarios as passing.

## Frozen suite and execution boundaries

[cases.md](cases.md) and [fixtures.json](fixtures.json) are version 1. Freeze their
inputs, actions, assertions and expected results before wiring. A correction
requires an independently justified new version retaining this version's result.
Dynamic fixture capture is limited to the explicitly specified genuine original
identity and original native evidence; its later comparison oracle is fixed here.

| Layer | What a pass can establish | What remains outside that pass |
| --- | --- | --- |
| DATA, L0/L1 | Public descriptor decoding, original four-field correspondence and immutable returned data. | Actual Kit correspondence, native custody/admission, LAN, authoritative persistence and private serving. |
| Official factory, supporting L3 | Genuine released Host and Client construction/readback/close behavior against independently observed owned Kit facts. | POS admission, employee/resource authorization and a complete POS L3 workflow. |
| Native production, L3/L5 with Android installed execution | Original acquisition and reconstruction use actual owned Kit facts; exact separately retained name; mismatch refusal and owned cleanup. | Remote hardware attestation, other OS/device qualification and owner acceptance. |
| Owner/device, L4/L6 | Observed installed behavior on the recorded qualified device and unchanged cases. | Unrun platform pairs, hardware guarantees and central readiness. |

Controlled tuples, config copies and caller/discovery labels may exercise DATA
comparison only. Without genuine independent owned-Kit evidence, classify the
factory claim `BLOCKED` or `NOT RUN`. Public snapshots/signatures never establish
native admission, a live physical session, private-serving readiness or hardware
key guarantees. Required non-device integration is #59; installed-device testing
is #63; owner acceptance is #61. Central work remains held.

Record case/variant, frozen version, fixture capture identity, exact tested
revision/artifacts, platform/minimum OS, roles, network/failure profile, observable
results and evidence. Keep `PASS`, `FAIL`, `BLOCKED`, `NOT RUN` and `INVALIDATED`
distinct. Supply no credentials or private key material in public evidence.

Factory execution requires genuine platform creation, approved `OrganizationLan`
and honestly characterized protected identity/application-owned durable trust
stores. Missing prerequisites block the whole factory case. The concrete native
proof/retention/unknown-outcome profile and canonical legacy fixture must be
identified before cases needing them can run. Existing approved policy values
remain authoritative; this increment requires only explicit-name fixtures.
