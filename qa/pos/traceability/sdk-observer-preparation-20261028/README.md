# SDK observer integration and retained producer failure

28 October 2026, 14:00 UTC. **INCOMPLETE / NOT OWNER-READY.**

Three tools changed on base `6bd9243b878912cdcd129bce3d4c511d9446fc14`;
no application source, test case, expected result or dependency admission changed.
[Exact ownership and file hashes](SOURCE-AND-OWNERSHIP.json).

## Integrated and executed

- Author `/root/sdk_rpc_continuation`; separate source reviewer
  `/root/opening_stock_source_review`; lead reviewer/integrator/executor `/root`.
- The observer now owns a public lenient ArtifactView, without changing consumer
  configurations or variant policy. Successful artifacts and explicit failures
  remain observed. Only completely classified, exact-owner optional CInterop
  no-variant failures can be distinguished; required native/provider/lock/checksum
  gates remain. This is not SDK or RPC qualification.
- Python AST parsing and `git diff --check` pass for the integrated tools.
- The separately reviewed source-preservation operation completed **once**:
  7,121 files / 102,328,391 copied bytes. The old consumed root, Git metadata,
  outputs and failures remain intact. This proves copying, not a successful build.
- The subsequent actual producer `0c52105d29f24dbabc436736c8678f3f`
  **FAILED**; command:
  `python3 -B tools/p2pkit_prepare.py producer --input-roots .workspace/sdk-producer-input-selection-20261028/INPUT-SELECTION.json`.
  It passed the earlier strict-Dokka-observation failure and reached genuine
  core Android/JVM publication tasks. Final status is
  `FAIL_PREPARATION_NOT_QUALIFICATION`, not a receipt or admitted SDK.

## Actual failures and corrections still required

1. `:p2p-core:compileIosMainKotlinMetadata`: retained
   `DisclosureClock.ios.kt` imports cannot resolve `mach_continuous_time`,
   `mach_timebase_info` and `mach_timebase_info_data_t`. Resolve the actual pinned
   native bindings; retain the suspend-inclusive clock and strict compiler. A
   simple namespace substitution has not been established as sufficient.
2. `tools/p2pkit_producer_observer.gradle:93`: deprecated
   `DomainObjectCollection.findAll(Closure)` is fatal under the preserved
   `warning-mode=fail`. Replace the deprecated call, not the warning gate.

The source is consumed again. Never rerun old materializers, erase generated
outputs or reuse it as fresh. The actual log, observers and failed finalization
are preserved under `.workspace/sdk-builds/45139a7fd28a4c5d7f415b08c71734ff18d1ce8de96cf544e624edb0330fa619/preparation/0c52105d29f24dbabc436736c8678f3f/`.
No automatic producer retry has been launched.

## Separate application review — not integrated

The eleven-file P256 pairing prerequisite in
`.workspace/device-pairing-preparation-delivery-20261028/seals/revision-001`
is **HOLD** after separate source review and lead review:

- **P1:** a known wrong-password refusal can leave expired
  `HEAD_CONSENT_INTENT` permanently blocking new pairings; the retained target
  also cannot answer a different action. Add explicit durable known-no-signature
  recovery without deleting originals, renewing expired consent or cancelling
  unknown signing. Evidence: company pairing lines110–126,246–259;
  installer authentication425–429; pairing wire243–258; target263–269.
- **P1:** existing employee/business preparation writers may accept IDs which
  collide with retained pairing IDs, then pairing registry reads reject the
  previously readable history. Correct bidirectional owned-ID reservation while
  preserving legitimate references and old histories. Evidence: registry472–483
  versus390–400/501–522; business preparation38–68; employee preparation123–128.

These are source findings, **not independently executed test results**. The author
is correcting an isolated successor; no pairing/admission/RPC acceptance follows.

## Unchanged application baseline and full scope

The saved `6bd9243` application baseline and its
[historical verification](../device-revocation-sdk-20261028/README.md) remain:
gateway JVM/Desktop/Android compiled; 526 selected regressions passed; signed
12:40 APK packaged only, not installed/run. No redundant app build was performed
for this tools-only change. The two historical security expectations and obsolete
database throttle fixture remain unresolved; no tests were weakened.

The [full requirement register](../device-revocation-sdk-20261028/REQUIREMENT-STATUS.csv)
is unchanged:105 features,141 original scenarios,79 gates;318 local/mixed NOT_RUN,
7 central-only DEFERRED_NOT_PASS,zero complete requirement passes. Real local RPC,
paired enrollment, native setup/login/business/restart, full activities,
backup/restore, independent integration and platform acceptance remain incomplete.
Central implementation **and verification HELD**.4GiB disk/6GiB available RAM;
one owned heavy operation. Private artifacts/raw logs remain uncommitted.
