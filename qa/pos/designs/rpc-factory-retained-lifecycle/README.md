# Retained RPC factory lifecycle — v1

Frozen v1, 3 November 2026 — FROZEN_NOT_RUN. Every case is NOT_RUN.

This concise #49 addition covers the reusable application-owned factory around a genuine official RPC role before networking. It adds only missing ownership, profile, uncertain acquisition and whole-factory teardown observations. The existing [factory identity readback v1](../rpc-factory-identity-readback/README.md) remains unchanged and supplies all identity values, exact-name, mismatch and immutable-readback oracles.

## Retained owner contract

The returned capability retains the original application-owned role and descriptive identity. It exposes neither a raw RpcHost/RpcClient nor networking, invitation, enrollment or serving operations. A short caller's completion/cancellation is distinct from ending the legitimate application/service owner. Every construction uses an explicit approved LAN policy and a genuinely qualified protected identity profile.

First acquisition captures actual original factory facts; reconstruction checks the actual new owner against the genuine retained source snapshot and separately retained exact name before networking or trusted continuation. An unavailable original cannot silently become a fresh acquisition. Construction and readback grant no native admission, employee/service permission or POS business authority.

Acquisition or close uncertainty is retained. Cancellation, timeout, exception or lost handoff never proves that no owned resource exists or that close succeeded. There is no automatic new factory/identity attempt to hide that uncertainty. Owned cleanup keeps the exact original target; caller cancellation cannot abandon it. Repeated close may reobserve the same retained outcome; it cannot create a replacement or turn failure into confirmed teardown.

## Requirement sources

| Key | Behavior source |
| --- | --- |
| F | [Pinned rc11 local identity contract](https://github.com/p2pKit/P2pKit/blob/f4685604b726c0896711d437383accded235cba2/docs/rpc/local-identity.md): actual owned snapshot before networking, exact AppId/protected store/name, close on mismatch. |
| R | [Pinned official RPC contract](https://github.com/p2pKit/P2pKit/blob/f4685604b726c0896711d437383accded235cba2/docs/rpc/README.md): Architecture and reuse; Platform wiring and host setup; Notifications and lifecycle. Dedicated owned Kit/scopes, qualified platform stores, explicit LAN, parent-owned cleanup and retained close failures. |
| E | [Existing frozen factory cases](../rpc-factory-identity-readback/cases.md) and [fixtures](../rpc-factory-identity-readback/fixtures.json): RFIR-SDK-01/03/04, RFIR-NATIVE-01/02 and relevant existing fixtures. No identity DATA or physical-session oracle is replaced. |
| T | [Original technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md) §§3/4/7.2/8: protected store failures, original identity, explicit LAN, application/service ownership and truthful mobile availability. |
| Q | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§2–5/14, Q-SEC-01/02/08/10 and Q-RES-02/04/10: genuine boundary evidence, isolated profiles, cancellation/restart, platform roles and no accepting fallback. |
| B | [Original work packages](../../requirements/original/POS_AGENT_TASKS.md) T08/T09 and [scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) OWN-02, REL-01/03/04/07/08: separate device/user identity, original recovery and legitimate runtime lifetime. |
| O | [Owner verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md): required non-device integration and separate installed/owner campaigns; blocked/unrun are not passes. |

The retained-owner/no-networking-surface and no-automatic-retry expectations above define the bounded factory workflow. They prescribe observable behavior, not a class name, scope algorithm, proof envelope or implementation.

## Layer and freeze limits

Use actual matching official factories, genuine protected stores, approved LAN and independent owned-resource evidence. Actual production factory composition is required for a POS factory-integration result; genuine direct SDK execution is supporting evidence. SDK-only observations cannot pass the retained-owner public-surface or orchestration requirements. Controlled role/cleanup callbacks cannot prove real native closure. No result here establishes Schema7/native original consumption, durable Master admission, HostClients/SelectedHosts or a Master pin.

cases.md and fixtures.json are FROZEN_NOT_RUN version 1 as of 3 November 2026, before harness wiring. Preserve every input/action/assertion/expected result; corrections require a separately justified version retaining this one. Execution results belong separately.

Record exact application/artifact revisions, platform/minimum OS, role, original target, fault schedule, independent observations and actual outcome. Missing genuine observation, approved profile, API or platform means BLOCKED; unrun remains NOT_RUN. Required non-device factory integration is #59, installed runtime #63 and owner acceptance #61. Central work remains held.

Native original/master-source integration and Master pin policy remain unresolved. The concrete public factory acquisition/close outcome API and qualified close-observation method must be identified before their cases execute; no enum, proof status or success receipt is invented.
