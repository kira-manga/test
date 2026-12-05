# Account-disable/reset recovery and SDK build corrections

28 October 2026, 10:42 UTC. **INCOMPLETE / NOT OWNER-READY.**

Source `ad17d7d42f5931b7b41cb8146f6610ff58a07f80a30d1ddc0214e87955c08a27` (959 inputs; base `10ea8c9a7fe3ef3fadcfa279d22dea1fa4f8c306`)
passes gateway JVM, Desktop and Android Kotlin compilation in **410.036s**.
Before/after snapshots match. One actual-memory pause recovered without reducing
the **4 GiB free-disk / 6 GiB available-memory** reserves. No new independent
acceptance, regression or device pass is claimed for this combined source.

## Integrated source

- **Disable-account history:** actual original/native-enrolled operator and target,
  original cohost, genuine BEFORE account, revoke-all reduction, immutable audit,
  original/native final authority and full history/current/count/close joins.
- **Credential reset history:** chronological protected ACCOUNT images from the
  actual Android reader; founding credentials come from original C1, not today's
  census. Reset joins original authority, target prefix, actual new credential,
  exact revision/revocation transition and immutable audit. Credential-free
  enrolled enabled targets remain supported; no null credential authorizes an
  operator and no bearer is restored. Exact employee-seed routing is corrected.
- **SDK tooling:** included builds are observed at public `projectsLoaded`; AGP
  version uses strict public major/minor/micro/preview fields. Pins, schemas,
  unknown-owner rejection and runtime/central holds remain unchanged.

Ten app paths and three SDK tool paths are bound in [REVIEWED-SOURCE.json](REVIEWED-SOURCE.json).
Application author: `/root/opening_stock_delivery`; SDK author:
`/root/sdk_rpc_continuation`; separate source reviewer:
`/root/opening_stock_source_review`; lead integration/execution: `/root`.
Source review is not independent test design. No tests or expectations changed.

## Preserved failures and limitations

| Execution | Result |
| --- | --- |
| Earlier disable-only compilation | PASS316.211s, source f8911155… |
| Security regressions on that earlier cut | FAIL42.412s;139 executed,2 historical expectation failures |
| Separate database regression attempt | FAIL70.653s at test compilation; no database tests executed |
| First reset compilation attempt | Prelaunch actual-memory block; no Gradle/compilation |
| Current combined compilation | PASS410.036s; exact before/after source match |

The security assertions still enumerate five protected tables while the unchanged
production contract has ten. The old database harness calls a removed raw throttle
transaction callback. Both source/test pairs match base10ea8c9; no unsafe callback
was restored, test dropped or expected result weakened. They remain real
verification blockers. The memory preflight's uncaptured-source diagnostic does
not establish source drift. Earlier526 passing regressions are not transferred
to this new cut. [Exact records](SOURCE-AND-OWNERSHIP.json).

SDK producer attempts exposed and preserved three real failures: premature Gradle
lifecycle access, descriptive AGP version comparison, and the omitted actual
`:p2p-sample-rpc` Android owner. The first two corrections are integrated. The
third has a separate reviewed two-path proposal, not live yet. Failed ef6… source
was archived intact and a fresh exact2,482-file source copied; that new source is
now consumed by failed c7… and must be preserved before any later attempt.
No receipts, dependency binding, operational LAN/RPC or qualification is claimed.

## Full requirements remain

[REQUIREMENT-STATUS.csv](REQUIREMENT-STATUS.csv) preserves **105 features,141
original scenarios,79 gates**:318 local/mixed NOT_RUN,7 central-only deferred,zero
complete passes. All22 independent opening cases remain NOT_RUN without actual
native/provisioned fixtures. New lifecycle/cancellation independent designs and
execution remain missing; the implementer has not received independent oracles.

Latest signed APK remains the **older08:54 cut**, not this source: SHA256
`3be1a42273a3d0fbea8d2acb348fc357960f76990cb86b07b329b19e6ae19ad2`.
It is packaged only, not installed/run. See [testing limits](../../../../docs/pos/ANDROID-TESTING.md).
Cancellation history and the SDK owner fix remain separately staged. Complete
setup/login/checkout, device lifecycle, all four activity workflows, durable
Room/LAN/restart/backup/restore and independent/platform checks remain. Central
implementation **and verification HELD** until owner local testing/approval.
