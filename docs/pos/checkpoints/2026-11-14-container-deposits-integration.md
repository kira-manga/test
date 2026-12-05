# Container deposits: source integration and blocked acceptance — 14 November 2026

[#82](https://github.com/ukkera/kmp-apps/issues/82) remains **Blocked**, not
Development Complete. The command/source implementation is integrated for review;
the required sale → collect → partial/full refund store workflow has not passed.
Desktop native SKU publication (#87) and its genuine fixture binding are the
concrete development prerequisite. This is not a deferred owner/device test.

## Source and review

Source revision: `dcb6d3fc228e6c20c16cdf7f6e9a25b962e7bb59` on `implement/ukkera-pos-local`, based on
`053ba90a` (application baseline `7c4334f3`). The earlier saved WIP `7a08e544` was
reviewed and selectively integrated with corrections; the original checkpoint and
failed executions remain historical evidence.
The commands below executed the working source subsequently committed at that
revision; source/test bytes were unchanged between execution and commit. This is
not a second clean-head rerun.

The source provides the shared domain entitlement/cash transitions, bounded
`sales.deposit.write` / `sales.deposit.read` v1, optional signed SKU terms and the
catalog source wired through the existing branch registry. See
[the API and V1 limits](../CONTAINER-DEPOSITS.md).

The implementing agent's source review found and corrected:

- Command composition needed the existing `CommerceCommandHandler` loan to read
  verified original-sale evidence. The raw handler registration was insufficient.
- Signed terms and signed absence must join the immutable publication to its
  retained original installer; today's catalog cannot replace either. The source
  now reuses the existing bounded publication-history join.
- Reads needed both deposit lookup and bounded sale pagination. One complete
  deposit per page preserves its bounded refund history without an unbounded
  multi-deposit reply.
- Existing entitlement reads/refunds now join retained collect/refund originals,
  actor, canonical input, semantic/result digests, deposit writes and exact claims.
- A genuine V2 company could not reopen: a null business-publication selection
  incorrectly required issuer-only custody. Reobservation now verifies absence
  against the same original cut and genuine V2 company/root continuity. Nonempty
  or pending publication observations still refuse; no publication authority or
  accepting default was introduced. This bounded startup correction also relates
  to #56; it does not implement #87.

This is an implementer source review, **not an independent review**. Supporting
checks are **Self-authored, NOT independent**. The original frozen CAT-10 outcome
remains unchanged; no new independently frozen acceptance design is claimed.
No original handoff, frozen design or sealed evidence was changed. A pre-existing
test-helper exhaustiveness error for `Tender.ExchangeOffset` was repaired by
retaining the helper's rejection path, without accepting another tender variant.

## Executed module and compilation checks

From `apps/pos`, using JDK 21, the Gradle wrapper and a configured Android SDK:

```sh
./gradlew --no-daemon --max-workers=1 \
  :domain:sales:jvmTest :adapters:sales-store:jvmTest \
  :adapters:catalog-store:jvmTest :adapters:app-gateway:compileKotlinJvm \
  :apps:desktop:compileKotlin :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin --continue
```

The invocation completed **BUILD SUCCESSFUL**, exit 0. All three test tasks
executed; their JUnit XML totals are:

| Suite | Tests | Failures | Errors | Skips |
|---|---:|---:|---:|---:|
| Domain sales | 149 | 0 | 0 | 0 |
| Sales-store | 603 | 0 | 0 | 0 |
| Catalog-store | 401 | 0 | 0 | 0 |

The **1,153 passing methods** include four deposit domain, five deposit codec and
three optional-publication compatibility/constraint checks. Existing catalog
goldens remain unchanged. Gateway JVM, desktop, affected shared Android and
Android local-testing app compilation passed; compilation is not behavior
acceptance. Existing warnings remain; no Apple compilation or Windows/macOS
native execution was performed.

## Focused native startup regression

```sh
./gradlew --no-daemon --max-workers=1 \
  :core:database:jvmTest \
  --tests '*DesktopMasterReopenV2Test*' \
  --tests '*DesktopMasterInstallationV2EndToEndTest*' \
  --tests '*DepositStoreIntegrationTest*' \
  :core:security:jvmTest \
  --tests '*DesktopMasterPlatformV2EndToEndTest*' \
  --tests '*DesktopProvisionerV2FrozenTest*' --continue
```

**BUILD SUCCESSFUL**, exit 0. Actual JUnit XML: database **2 passed, 7 skipped**;
security **9 passed**, zero failures/errors. The new reopen regression verifies
real founding/install/ACK, closed-scan reopen, sign-in, normalized stock
initialization and exact-operation replay. Its publication verifier always
rejects; it supplies no missing native publication authority. Existing installation,
platform and provisioner cases passed unchanged.

These **11 passing methods** are bounded startup/custody regressions. The seven
skips are the blocked deposit cases, not seven additional passes. This selection
is not the full database/security regression or the combined application campaign
(#89); the known unrelated Dra09 failure remains #88.

## Required deposit integration: actual failure and remaining work

A bare SQLite fixture refused normalized mutation with `WRITER_NOT_QUALIFIED`.
It was replaced with the actual desktop V2 company/head founding, original
preparation, first-account installation/ACK, closed-history scan/reopen and real
authentication path. The fixture uses isolated synthetic data, Linux POSIX OS
seams and software keys; it does not qualify Windows DPAPI or macOS Keychain.

After the reopen correction, the focused store execution reached and committed
normalized stock initialization. It then **failed before any deposit assertion**:
`InstallCompanySku` returned `Deferred(CURRENT_SOURCE_UNAVAILABLE)` because the
desktop owner supplies no original native business-publication source. JCA
signature verification alone is not that source. The failure is preserved; it
has not become a pass because startup progressed further.

Seven proposed store-flow methods remain explicitly disabled and reported as
skipped: collect/replay/partial/full refund; stale/excess/duplicate/current-session
refusals; original terms after catalog replacement and verifier loss; signed
absence; insufficient cash; missing/tampered publication; legacy quote refusal.
Their inputs/assertions remain in source for genuine binding. **None is a passing
deposit integration result.** The last failure, earlier writer/startup failures
and build diagnostics remain in local untracked evidence, not published logs.

To finish #82:

1. Implement #87's genuine desktop native business-publication support, preserving
   head approval, custody, original history and fail-closed recovery.
2. Bind the fixture's SKU/unit publication to that real ceremony; enable the
   preserved cases and execute the actual normalized sale/deposit/refund flow.
3. Resolve resulting defects, complete required independent expectations/review
   and non-device acceptance, then reassess #82 and the #83 handoff.

#83 still owns gateway/forms/publication UI/report/cash-close presentation. #86
owns deposit restart-history production; integrated command bytes are available
but no deposit cold-restart qualification follows. Container inventory and fiscal
mapping remain outside this V1 increment. No complete CAT-10, admitted-RPC,
physical payment, deposit restart, installed-device or owner acceptance is
claimed. #61/#63 retain their separate acceptance campaigns. Central
implementation and verification remain held.
