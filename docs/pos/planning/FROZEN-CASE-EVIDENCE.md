# Frozen POS cases and execution evidence

This index is pinned to published POS source
[`2351d965191d1cbe78e426b58112152557460da5`](https://github.com/ukkera/kmp-apps/commit/2351d965191d1cbe78e426b58112152557460da5).
It supports the inventory deliverable [#222](https://github.com/ukkera/kmp-apps/issues/222)
under [#58](https://github.com/ukkera/kmp-apps/issues/58).

## Find the frozen obligation

| Starting point | Exact lookup |
|---|---|
| Original feature, scenario or gate | Look up the ID in the [issue map](REQUIREMENT-ISSUE-MAP.csv) and the `REQUIREMENTS.csv` table in the [historical structural joins](../../../qa/pos/traceability/historical-v4/joins/). The table retains the original register and frozen definition references. |
| One of the original six-suite cases | Find the qualified `case_key` in `CASE-OWNERSHIP.csv` and `CASE-ASSERTION.csv` in the same structural joins. Open the full case reference for fixture, action sequence and variants. The [suite registry](../../../qa/pos/traceability/historical-v4/SUITE-REGISTRY.json) pins the six freezes. |
| Food handoff discovery | Join `FHD-REQUIREMENT-CASE.csv` and `FHD-CASE-ASSERTION.csv` by `case_key` in the [additive source cut](../../../qa/pos/traceability/current-23e532f-v1/). Open the [FHD freeze](../../../qa/pos/freezes/food-handoff-discovery-v1/FREEZE-MANIFEST.json) for the complete cases, six global invariants and the execution matrix. |
| Later independent case or supporting check | Find its case and version in the [tracked freezes](https://github.com/ukkera/kmp-apps/tree/2351d965191d1cbe78e426b58112152557460da5/qa/pos/freezes), the [contracts](https://github.com/ukkera/kmp-apps/tree/2351d965191d1cbe78e426b58112152557460da5/qa/pos/contracts), or the versioned [supporting specifications](https://github.com/ukkera/kmp-apps/tree/2351d965191d1cbe78e426b58112152557460da5/qa/pos). The freeze or specification governs which inputs, actions and variants apply. |
| Ordered role pair or protected same-device profile | Find the `profile_id` in [CURRENT-PLATFORM.csv](../../../qa/pos/traceability/current-23e532f-v1/CURRENT-PLATFORM.csv) and follow `frozen_ref` for the exact role and environment. Live verification is tracked in [#281](https://github.com/ukkera/kmp-apps/issues/281) and [#63](https://github.com/ukkera/kmp-apps/issues/63). |

The seven-suite structural cut has 699 case keys and 2,576 assertion keys.
It preserves 325 requirements (105 features, 141 original scenarios, 79 gates)
and 30 platform profiles. Follow its [structural reference allowlist](../../../qa/pos/traceability/current-23e532f-v1/STRUCTURAL-REFERENCES.json)
when reading older tables. Only central gates Q-BE-01 through Q-BE-07 are
central-only deferrals. The local obligations of Q-BE-08 through Q-BE-10 still apply.
Later freezes supplement this index. The seven-suite counts apply to the
seven-suite cut.

Use the ownership rows and the linked packet provenance to identify the design,
implementation, harness and actual execution roles. An assigned executor with
no observed execution leaves the execution role unfilled. Record `UNKNOWN`
where the full case owner is unestablished.

## Find and interpret an execution

The [traceability packet tree](https://github.com/ukkera/kmp-apps/tree/2351d965191d1cbe78e426b58112152557460da5/qa/pos/traceability)
retains source cuts, method results and previous failures. The
[wiring tree](https://github.com/ukkera/kmp-apps/tree/2351d965191d1cbe78e426b58112152557460da5/qa/pos/wiring)
retains harness bindings, including staged ones. See the
[source checkpoints](https://github.com/ukkera/kmp-apps/tree/2351d965191d1cbe78e426b58112152557460da5/docs/pos/checkpoints)
and the owning issue for reviewed results whose raw artifacts are retained
outside Git. Use both the evidence's application source and executed variant
when attributing an outcome. Report an unidentified outcome as unverified.

| Scope and recorded source | Result and remaining obligation |
|---|---|
| Combined six-suite partial cut, fingerprint `42b5051…` | 13 partial cases and 33 partial assertions, zero full passes. Exact slice and source ownership are in the [combined evidence cut](../../../qa/pos/traceability/current-42b5051-commerce-v1/README.md). |
| Seven-suite cut, fingerprint `23e532f…` | All 699 cases and 2,576 assertions are recorded as unrun on that cut. [Case status](../../../qa/pos/traceability/current-23e532f-v1/CURRENT-CASE.csv) · [Assertion status](../../../qa/pos/traceability/current-23e532f-v1/CURRENT-ASSERTION.csv) |
| Cleanup preservation, baseline `068fac7` and candidate `640e0e6` | CP001/002 passed structural checks. CP003–014 were blocked, with 24 variants and 86 assertions per revision preserved. [Execution results](../../../qa/pos/wiring/cleanup-preservation/RESULTS.md) |
| Food floor directory, integrated `3de0b0ba…`, and native supplement harness `0a6bf0f8…` | 24 bounded directory methods and 339 selected regressions passed. The supplement adds a passing catalog CAS slice and compiled Android harness. All 29 FFD and five NFFD whole cases remain unrun in these records. [Original case register](../../../qa/pos/traceability/food-floor-directory-20261031/case-status.csv) · [Native variant map](../../../qa/pos/traceability/native-food-floor-directory-20261031/TEST-MAP.csv) |
| Selected JVM/common regression, `d990ef97fcb3e3ce0aa3e87761116e8c247d69d0` | 5,832 passed, 56 explicitly skipped and zero failures or errors in the named tasks. Keep the classified platform/opt-in skips and exact command with this result. [Combined JVM evidence](../checkpoints/2026-11-18-combined-jvm-regression.md) |
| Public source `2351d965191d1cbe78e426b58112152557460da5` | The selected inventory, sales and core modules reported 838 passing methods. The supporting five-sale profile returned 52 original results and five receipts in each native reopen. Complete frozen execution and the thousand-sale run remain open. [Regression artifact](https://github.com/kira-manga/test/actions/runs/45481894645/artifacts/14962492188) · [Five-sale artifact](https://github.com/kira-manga/test/actions/runs/45481894645/artifacts/14962622505) |
| Frozen `LAN-B01` / `F-RETAIL` three-origin production binding (`#445` remediation) | Three-process (`master` + child `client1` + child `client2`, three distinct OS PIDs, three protected storage roots and key owners) real loopback OS TCP (`127.0.0.1` beneath official P2pKit `RpcHost`/`RpcClient` Noise + authenticated-v2) verification passes for all three independently reset origins (`M`, `C1`, `C2`) in `FrozenLanB01ThreeOriginConvergenceNativeSupportingTest` (`3/3` passed, `0` failed/skipped): exact `F-RETAIL` totals (`net=20,000`, `tax=2,800`, `payable=22,800`, cash tender `25,000`, change `2,200`, `sku-A=11/44,000`, `sku-B=9/54,000`, `issue_cost=10,000`, origin drawer `122,800`, other two drawers `100,000`), automatic live `readUpdates` convergence on both non-origin observers with zero manual Refresh/pull, `OWN_ONLY`/cost privacy enforcement, and cold Master reopen preservation. `FrozenProductionCasesRetainedServicesNativeSupportingTest` (`1/1` passed) is reconciled as a single-host retained-service supporting slice only (not a three-process `LAN-A06`/`LAN-B01`/`LAN-R03` closure). Three-process `LAN-A06`/`LAN-R03`, multi-interface/namespace TCP, and Windows/macOS/Android/iOS target-device qualification remain open under [#223](https://github.com/ukkera/kmp-apps/issues/223), [#63](https://github.com/ukkera/kmp-apps/issues/63), and [#61](https://github.com/ukkera/kmp-apps/issues/61). |
| Frozen `LAN-A06` & `LAN-R03` three-process real-TCP production binding (`#223` progress) | Three-process (`master` + child `client1` + child `client2`, three distinct OS PIDs, three protected storage roots and key owners) real loopback OS TCP (`127.0.0.1` beneath official P2pKit `RpcHost`/`RpcClient` Noise + authenticated-v2 with wire-level TCP outbound fault injection) verification passes in `FrozenLanA06AndR03ThreeProcessNativeSupportingTest` (`2/2` passed, `0` failed/skipped): **`LAN-A06`** verifies offline/lost-reply logout queueing (`UNRESOLVED` until Master revocation completes), immediate local session lock and stale pre-logout callback/payload isolation, Master-side pending-operation continuity across `C1` logout (`SALE_FINALIZE` committed once with exact `F-RETAIL` ledgers), `DEVICE_MOVE_REQUIRED` on active-session conflict + explicit device move (`actor-B` into `C1`), zero drawer transfer/closure, and zero impact on healthy `C2` (`OWN_ONLY` privacy preserved); **`LAN-R03`** verifies post-commit TCP reply drop on `SALE_FINALIZE`, full Master termination and offline cold reopen (`LAN_R03_LAUNCH_TO_READY_MS=2501`, well within the 60s target) retaining identical SDK original identity and single-writer exclusivity, `C1` recovery via original `operationId` (`NO_DUPLICATE` single sale/stock/cash debit), and `C2` convergence from pre-sale state to the exact committed `F-RETAIL` totals and ledgers. Multi-interface/network-namespace TCP qualification, remaining unbound frozen cases, and Windows/macOS/Android/iOS target-device qualification remain open under [#223](https://github.com/ukkera/kmp-apps/issues/223), [#63](https://github.com/ukkera/kmp-apps/issues/63), and [#61](https://github.com/ukkera/kmp-apps/issues/61). |
| Frozen `LAN-D01`, `LAN-D05` & `LAN-R01` three-process real-TCP production binding (`#223` progress) | Three-process (`master` + child `client1` + child `client2`, three distinct OS PIDs, three protected storage roots and key owners) real loopback OS TCP (`127.0.0.1` beneath official P2pKit `RpcHost`/`RpcClient` Noise + authenticated-v2 with wire-level TCP outbound partition control) verification passes in `FrozenLanD01D05R01ThreeProcessNativeSupportingTest` (`3/3` passed, `0` failed/skipped): **`LAN-D01`** verifies concurrent last-available-unit (`qty=1`) competition across `C1` and `C2` (exactly one wins and finalizes, the loser receives durable `REJECTED` shortage with zero collection/stock/cash impact, winner's active unfinalized reservation stays protected against re-probe, unavailable `QUARANTINE`-only stock refuses both clients, and cold Master reopen preserves `onHand=0` / exact winning cash drawer); **`LAN-D05`** verifies idempotency-conflict enforcement for same `operationId` with changed quantity, changed expected catalog revision, changed SKU/amount (`MutationReply.IdentityConflict`), different actor (`C2` actor-B receives zero-disclosure refusal with `!Recorded` and `!Found`), transport-only recovery across fresh TCP connection/session (`replayed=true`, exact original `sequence`/`result`, zero re-execution), and cold Master reopen preservation; **`LAN-R01`** verifies single-client wire-level outbound partition of `C1` (`Unresolved` offline submission, fail-closed `Unavailable` live read, zero offline finalization) while healthy `C2` completes a full `F-RETAIL` sale and `M` receives `+3` units of `SKU-A` (with automatic live `11 -> 14` convergence on `C2`), followed by `C1` partition heal, fresh-authority reconnect, recovery of its retained original `operationId`, convergence to `SKU-A=14` / `SKU-B=9` with `OWN_ONLY` privacy preserved, and cold Master reopen preservation. Multi-interface/network-namespace TCP qualification, remaining unbound frozen cases, and Windows/macOS/Android/iOS target-device qualification remain open under [#223](https://github.com/ukkera/kmp-apps/issues/223), [#63](https://github.com/ukkera/kmp-apps/issues/63), and [#61](https://github.com/ukkera/kmp-apps/issues/61). |

For a new result, preserve the version and stable case/assertion keys, record
which variants ran with the exact application revision and evidence link, and
retain any blocked, skipped or failed attempts. Record a fixture that stopped
before the assertion as blocked at the relevant stage. A compilation or a
passing slice leaves the remaining variants open. Whole-case acceptance requires
all required parts at the specified boundary.

The independent case inventory and outcomes retain their original bytes.
The [production fixture and execution task #223](https://github.com/ukkera/kmp-apps/issues/223)
owns outstanding binding and execution. Installed and owner checks remain under
[#63](https://github.com/ukkera/kmp-apps/issues/63) and [#61](https://github.com/ukkera/kmp-apps/issues/61).
