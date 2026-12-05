# Remote employee authentication — 4 November 2026

Source checkpoint: this commit, based on `0ca46ce2`. Owning work: [#49](https://github.com/ukkera/kmp-apps/issues/49), [#50](https://github.com/ukkera/kmp-apps/issues/50) and integration [#59](https://github.com/ukkera/kmp-apps/issues/59).

## Integrated scope

- Additive [`pos.auth.exchange/1`](../../contracts/local-rpc-authentication-exchange-v1.md) carries explicit LOGIN, REFRESH, CURRENT and LOGOUT through the retained original Host and selected-original Client. The existing `pos.session.current/1` stays unchanged. Official P2pKit **0.8.0-rc11** is consumed without a POS library fork.
- The Host admits an exact physical/device-only exchange; the real authentication service runs only after SDK deduplication admission. Successful private output attaches one immutable freshly verified employee/session identity to the Master revocation census without granting business authority to the exchange.
- The Client exposes a narrow `LocalAuthenticationService`, checks the exact action and approved branch/device, and uses one invocation attempt. Lost login/refresh delivery does not authorize retry; pending logout does not become a fictional confirmed revocation.
- Mutable request/response/result buffers have explicit ownership and disposal. Entered callbacks atomically claim decoded requests before suspension; ordinary expiry cannot destroy their inputs before service input copying. Terminal denial and drained cleanup still destroy owned inputs.

Production sources are in `apps/pos/adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/` (`LocalRpcAuthenticationWire`, `LocalRpcMasterAuthenticationIngress`, `LocalRpcRemoteAuthenticationService` and the retained owners), with native forwarding in `AndroidOriginalRpcClientOwner`. Shared fence/registry changes are in `apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/`.

## Review

Source review accepted the bounded Host and Client changes. A concrete request-expiry/input-copy race was found and corrected with atomic unclaimed/claimed/destroyed custody; focused source review accepted the correction. This is not a claim of an exploited or reproduced disclosure bypass. Final supporting-harness review preserved the independently frozen expectations.

## Executed checks

From `apps/pos/`, with JDK 21:

```sh
./gradlew :adapters:local-rpc:compileAndroidMain \
  :core:database:jvmTest --tests '*authenticationexchange.*' \
  --tests '*rpcsessionrevocation.*' \
  :adapters:local-rpc:jvmTest --console=plain
```

**BUILD SUCCESSFUL.** Final common/JVM and Android RPC production sources compiled. JUnit XML records **183 methods passed**, zero failures/errors/skips:

| Suite group | Passed methods | What was exercised |
|---|---:|---|
| RPC authentication codec | 31 | Strict request/response shapes, display-policy mapping and limits |
| RPC authentication ownership | 16 | Actual mutable-buffer custody, expiry/claim and terminal disposal |
| RPC Client codec custody | 9 | Concrete response transfer/refusal/cancellation/late-decode cleanup |
| RPC identity supporting | 23 | Legacy binding behavior with controlled verifier/native observations |
| Database authentication exchange fence (`commonTest`, JVM execution) | 16 | Actual fence with official SDK application-session objects; device/account invalidation and one-way identity attachment |
| Unchanged RPC module regressions | 88 | Existing factory, identity, physical-session, handoff, peer and LAN supporting behavior |

The historical fence tests use package `com.ukkera.pos.database`, not their directory name. The first command's `rpcsessionrevocation` selector matched none of them; it is not credited with running them. A separate focused command below covers the actual classes without rerunning the authentication suites.

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.LocalMasterRpcSessionRevocationSupportingTest' \
  --tests 'com.ukkera.pos.database.LocalMasterRpcSelectiveSessionInvalidationSupportingTest' \
  --console=plain
```

<!-- fence-regression-result -->
**BUILD SUCCESSFUL. 13 unchanged fence regressions passed** (seven session-revocation and six selective-invalidation methods), zero failures/errors/skips. Across both source-compatible runs, **196 distinct methods passed: 95 new authentication supporting methods and 101 unchanged regressions**. No source or test changes occurred between the runs.
<!-- /fence-regression-result -->

An earlier combined dependent-compilation invocation failed during compilation, not on a behavioral assertion. The subsequent targeted gateway JVM/Android compilation succeeded. The final corrected RPC sources are covered by the executed command above; no application APK, installed run or Apple build was performed for this increment.

## Frozen cases and limits

[Independent remote employee authentication design](../../designs/remote-employee-authentication/README.md), frozen **4 November 2026 at 02:01:03 UTC**, remains unchanged. These tests bind only supporting slices of **REMP-C01–C07**. Every whole C case and all required genuine **REMP-R01–R10** service/physical-RPC/protected-persistence cases remain **NOT RUN**. No supplied SDK application-session object proves native admission, actual Host callback origin, LAN delivery, authoritative SQLite writes or restart.

The Host retains at most **128 CURRENT originals** and **128 non-CURRENT originals** until exact physical close, with a separate shared maximum of **128 live fenced SDK sessions**. These are bounded refusals; unlimited polling or runtime availability is not established. The response is limited to the official SDK's **1 MiB** maximum; larger policies are not silently truncated or qualified as supported.

**Remaining implementation:** application authentication publication, genuine additional-device credential-journal custody, protected business/resource RPC and commit/disclosure fencing. Required production integration remains #59. Full #49/#50 scope is not complete and neither Issue closes on these supporting results. Deferred installed/native **REMP-Q01** stays in [#63](https://github.com/ukkera/kmp-apps/issues/63); owner **REMP-Q02** stays in [#61](https://github.com/ukkera/kmp-apps/issues/61). Neither has run. Central implementation and verification remain held.
