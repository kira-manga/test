# LAN Master and multiple Clients: readiness — 15 November 2026

**The complete requested workflow is not implemented and verified end to end.**
There is no recorded successful run of one real Master with multiple real Clients
in the current project evidence. Missing implementation and required production
integration remain alongside the separate unexecuted device campaign.

This is a source/backlog/evidence audit of application revision
`91fd8c2e340fdfe846764914a2eb7baf4114f04f`, with preceding documentation at
`472f2309b7d71961c74e9d7bef41a35e84287a88`. It adds no application code or test
execution and is not an independent source review or a device result.

## Capability boundary

| Requested capability | Present in source | Remaining / unverified |
|---|---|---|
| Create a Master and use a local Client | Authoritative command/read services, retained results, Android native composition and desktop service/IPC/setup paths | Complete native startup/admission/business integration and installed-platform qualification remain #49/#55/#56/#59. Compiling these paths does not establish a usable full LAN workflow. |
| Discover and connect Clients over LAN | Official P2pKit **0.8.0-rc12**, retained Host/Client owners, original-Master identity binding and explicit numeric endpoint connection | Automatic discovery through trusted selection is not established by the inspected application path. Native enrollment, association/transfer/recovery and protected serving remain #49. Discovery never grants trust. |
| Use business operations remotely | Explicit authentication and selected business RPC profiles, including retail orders, kitchen, stock transfers and reports | A connection defaults to authentication-only. Each profile exposes a restricted command/query set; remote sign-in does not attach every same-device business capability. Remaining profiles and actual admitted serving stay #48/#49. |
| Show a change automatically on other Clients | Request/response reads, controller state and explicit Refresh actions | No completed app-wide Master-commit notification, authorized snapshot/change-cursor catch-up and automatic Client projection-refresh path was found in the inspected production route. LF-CORE-08 remains under #16, with serving/session work in #49/#50. Local StateFlow observations do not establish cross-device synchronization. |
| Reliable simultaneous activity | Master-side atomic command and current-authority infrastructure; original-operation identity and result-retention paths | Required production multi-client conflict, retry, disconnect/reconnect, restart and convergence integration is unfinished. No simultaneous real-device result is recorded. |

Source anchors (paths relative to `apps/pos`):

- `ui/app/.../setup/LocalSetupLanContract.kt`: explicit interface/subnet/address/
  port, authentication-only default and selected workflow profiles.
- `adapters/local-rpc/.../LocalRpcOriginalClientOwner.kt`: explicit numeric
  connection to the qualified original Master.
- `adapters/local-rpc/.../LocalRpcRemoteDirectoryClient.kt`: fixed profile;
  unsupported command/query keys refuse instead of opening a general gateway.
- `core/database/.../LocalMasterClient.kt`: authentication, execute, lookup, read
  and availability observation; no business-change subscription port.
- `ui/app/.../LocalWorkflowController.kt` and `ui/LocalWorkflowScreens.kt`:
  request/response page loads and explicit Refresh.
- Desktop and Android `LocalSetupNativeServices`: remote business attachment is
  selected explicitly; otherwise the connection is authentication-only.

The intended topology is Master-mediated: Client A commits through the Master;
the Master provides authorized updates to Clients B/C. A separate Client-to-Client
mesh is not necessary for the requested shared business state.

## What the evidence actually demonstrates

| Evidence | Actual result | Limit |
|---|---|---|
| Compilation at the deposit increment | Affected desktop/Android source compiled; [exact commands/results](2026-11-15-container-deposits-store-verification.md) | No installed Windows/macOS/Android multi-device behavior follows from compilation. No new packages were produced by this audit. |
| [DR-A09 TCP wiring](../../../qa/pos/traceability/dra09-tcp-remaining-20261111/README.md) at `feca8d21` | Eight TCP methods passed using eleven fresh Host/Client pairs; eight in-memory methods also passed | Separate two-JVM Linux network-namespace pairs, not eleven simultaneous Clients. Synthetic trust/admission inputs; not native pairing or multiple physical devices. |
| [Room/TCP authentication renewal](../../../qa/pos/traceability/authentication-renewal-room-tcp-20261111/README.md) | Source-specific production Room/authentication and two-process official-SDK checks passed in the bounded recorded selections | Synthetic association/provisioning; not populated multi-client business convergence or installed native admission. |
| Later full TCP selection, [#88](https://github.com/ukkera/kmp-apps/issues/88) | Fourteen of fifteen methods passed; one retained-payload-bytes equality assertion failed | Unresolved. The shared transport counter does not by itself establish lost business data or an acceptable result. Earlier focused passes do not erase this failure. |
| Latest #82 required regression | 3,776 methods passed across six suites; fifteen opt-in TCP methods skipped | This was bounded deposit verification, not a new TCP pass, resolution of #88, full application regression or multi-client synchronization acceptance. |
| One real Master plus multiple installed Clients | **No successful run recorded** | #63/#90/#61 remain open. Android/Windows/macOS combinations, simultaneous updates and reconnect convergence are unverified. |

Historical results retain their original source, inputs, assertions, failures and
limits. No frozen expectation or historical record is changed by this audit.

## Priority and remaining work

**LAN Master/multiple-Client operation is the next priority, ahead of #83 deposit
gateway/UI and unrelated business breadth.** #82 and #87 remain complete for their
bounded scope; #83 remains Ready and queued. All original activities/platforms
remain in scope.

1. Complete the genuine admitted Master/Client application path under #16/#49,
   collaborating with #48, #14/#50 and #55/#56. Distinguish connection, device trust,
   employee sign-in and business access; qualify discovery/explicit selection.
2. Complete LF-CORE-08 shared synchronization under #16: protected consistent
   snapshots, durable change cursors, missed-notification catch-up, expired-cursor
   recovery and UI adoption. Preserve current Master authorization, original
   command identity and unresolved outcomes across #49/#50 boundaries.
3. Resolve #88 by investigation; finish the applicable production persistence/RPC
   checks under #59 and current-source regression under #89. Use the existing
   frozen requirements/cases; do not replace failures with weaker assertions.
   Official rc12 is already consumed and upstream #543 is closed.
4. Produce identifiable current native candidates and instructions under #43.
   Existing installation artifacts predate the latest #87/#82 source. Windows
   service installation and macOS signing/service requirements still apply.
5. Record a real LAN run with **one Master and at least two simultaneous Clients**,
   covering updates originating on different devices, conflicting activity,
   reconnect/catch-up and restart, across required Android/Windows/macOS roles.
   #63/#90/#61 own actual platform/owner execution; a missing implementation or
   failed required non-device check stays with its development owner.

Existing packages can support exploratory installation/connection checks only.
They are not a verified candidate for the entire requested synchronized workflow.
iPhone/iPad native integration and Apple compilation remain separate unfinished
work under #57/#78; neither is implicitly qualified by desktop/JVM results.
Central implementation/verification remain held.
