# Session refresh and lost-reply integration — 19 November 2026

The named shared refresh qualification in [#256](https://github.com/ukkera/kmp-apps/issues/256)
passed one complete genuine process scenario and its focused controls. This is not
a claim that the complete local system or every authentication campaign passed.
The intermittent first UI query refusal remains an open defect in
[#360](https://github.com/ukkera/kmp-apps/issues/360), under #50 and blocking #268.

## Observed behavior

The separately frozen, **Self-authored, NOT independent**
[REN v1.0.3 input](../../../qa/pos/authentication-renewal-tcp-supporting-v1.0.3.json)
uses the existing genuine Master/two-Client executor. Each application has its own
process, native original and SDK identity. The actual protected Master Room store
and native encrypted Client journals are used. A fourth
process in the isolated switch only forwards opaque TCP bytes; it has no SDK,
credential, principal or business service. Native platform facts use explicitly
SOFTWARE Linux stand-ins, not installed Android/Windows/macOS qualification.

The passing scenario checked:

- Concurrent Client 1 refresh requests produced one successor. Both secret hashes
  and issued identity changed; the actual current view retained the exact original
  work deadline and actor/device/branch. Old access and refresh tokens were refused.
- The Master independently read its protected account/session records. After a
  further rotation committed, the TCP gate closed before forwarding its reply.
  Client 1 obtained uncertainty, no successor credentials and no safe rollback claim.
- Explicit same-original transport recovery confirmed old-role closure, then fresh
  password sign-in. The old auth source could not adopt the new credentials. The
  Master retained four exact issued sessions with one active session; the lost
  rotation remained recorded and revoked. No automatic refresh retry occurred.
- Client 2 stayed Current on its original session. Real native Client credential
  journals then supported UI refresh, a fresh attachment and a protected read.
- Both UI subscriptions automatically observed the actual Master drawer commit.
  All three application/native closes, the opaque gate close and executor completion
  were checked after execution.

Authentication and retention decisions are unchanged from the source baseline
`82414524`. Production changes add only fixed-name refusal diagnostics. Default
fixture behavior is preserved; the renewal extension requires its exact mapping
and explicit opt-in.

## Focused checks

| Check | Passing methods |
|---|---:|
| Native authentication rotation/logout/existing-only cold state | 1 |
| Room old Client retirement controls | 4 |
| RPC immutable identity and CURRENT retention controls | 28 |
| UI session/refresh and stored-credential compatibility controls | 20 |

All **53** passed with zero failures, errors or skips. Controls include bounded
DATA/scripted-provider cases; they are not additional genuine process scenarios.
The native cold case uses the same in-memory SOFTWARE key owner, not cross-process
key recovery or a physical reboot. The control run preceded a diagnostic-only
extension; the subsequent genuine run compiled and passed that extension.

## Failures retained and remaining work

Frozen v1.0.0 used a locally assigned proxy address, which the official SDK correctly
rejects. V1.0.1 moved the proxy to the isolated switch; its adapter then failed to
capture a documented transport-retirement exception after the observed commit.
V1.0.2 reached all refresh/recovery/UI checks but incorrectly waited for an unchanged
initial page from an updates-only stream. V1.0.3 mounts the normal initial UI read
before collecting changes. Earlier mappings, inputs, failures and originals remain
preserved; no financial, deadline, update or shutdown expectation was removed.

Two v1.0.3 runs also exposed the intermittent first-query refusal in #360. A later
complete pass does **not** prove its root cause or resolution. Its original
`RESOURCE_RETENTION` stage did not distinguish epoch, capacity, SDK retirement or
registry refusal. Added diagnostics now cover identity-only and resource paths;
no failed guard fired in the passing run. Investigate that defect next.

Full independent REMP/ACR campaigns, physical platforms and owner testing remain
separate obligations. Readmission's live trust-store blocker #266/SDK #560 and the
historical unproven post-partition `NotConnected` cause are separate. Delivered
installers predate this test/telemetry change; no installer rebuild ran here.

## Reproduction

On an explicitly disposable Linux host with network-namespace capability, register
a Gradle `JavaExec` in an init script for `:core:database` using its JVM **test**
compilation output and runtime dependency files. Select main class
`com.ukkera.pos.database.LanGenuineProcessExecutor`, set environment
`POS_DISPOSABLE_TCP_NAMESPACE=true`, system properties `ukkera.lan.singleNic=true`
and `ukkera.lan.authenticationRenewalSupporting=true`, and pass the absolute path to
the v1.0.3 mapping above. Depend on `jvmTestClasses`. Ordinary Gradle dependencies
and the official SDK are used; no alternate service or source-copy build is needed.
