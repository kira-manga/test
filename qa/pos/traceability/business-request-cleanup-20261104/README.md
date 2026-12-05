# Business request cleanup — 4 November 2026

Owners: #49/#50, under #14/#16 and foundation #3. Source: the commit containing
this record, based on `914dc572c12779fb0aa93565e069c3d140e871c4`.

## Implemented correction

The common Read/Execute/Lookup request owner now distinguishes terminal use denial
from completed cleanup. A request denies new claims/borrows immediately but reports
completed cleanup only after every accepted synchronous borrowed copy returns and
both borrowed and retained buffers are wiped. `isDestroyed` retains its existing
terminal meaning; additive `isCleanupComplete` and cancellable `awaitCleanup()`
observe completion without cancelling the owner's cleanup.

The real decoded-request custody retains terminal-but-incomplete inputs against
its unchanged 256-input quota. Expiry at 30 seconds can retire only unclaimed
inputs. Shutdown closes an exact census, retires every unclaimed input before
waiting, then awaits every exact cleanup before releasing that census.

The Master ingress cleans successful claim owners within its noncancellable
callback boundary, including refused admission/capacity, before releasing callback
accounting. Failed claims cannot wipe another owner's request. Current Master
authorization, SDK scope revocation, original-result recovery and stored/wire
formats, limits and NeverReinvoke behavior remain unchanged. No SDK fork, accepting
native fallback or new retry permission was introduced.

## Review and verification

Source review accepted the final correction. Harness review found a queued-waiter
observation defect: a post-return pending check must advance the controlled scheduler
before observing suspension. The corrected helper now runs the actual waiter scheduler before each pending
assertion. Focused rereview accepted it and the eight-method rerun passed; the
initial run alone was not used as final proof of that assertion.

Normal Gradle commands from the POS build:

```text
:adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain
:core:database:jvmTest
  --tests '*LocalMasterRpcSupplierWireCodecSupportingTest'
  --tests '*LocalMasterRpcSelectiveSessionInvalidationSupportingTest'
  --tests '*LocalMasterRpcSessionRevocationSupportingTest'
:adapters:local-rpc:jvmTest
:adapters:local-rpc:jvmTest
  --tests 'com.ukkera.pos.rpc.independent.businesscleanup.*'
```

Final production JVM/Android compilation passed. The unchanged core database
regressions passed: supplier wire codec 22, selective invalidation 6, session
revocation 7; **35 methods, zero failures/errors/skips**. The initial complete
RPC suite passed **184 methods, zero failures/errors/skips**, including 176 existing
regressions and eight new supporting methods. The focused corrected-harness rerun
passed all **eight supporting methods, zero failures/errors/skips**. The unchanged
176 RPC and 35 database methods were not needlessly rerun.
Normal logs and XML reports were inspected; no installed-runtime result is claimed.

## Frozen inputs and coverage limits

[Version 1](../../designs/business-rpc-request-cleanup/README.md) is preserved and
unrun: its 32-byte fixtures cannot bind the existing 52-byte carrier. The
independently corrected [version 2](../../designs/business-rpc-request-cleanup-v2/README.md)
preserves its expectations and exact full-length copy/wipe assertions.

The new harness binds actual typed capture/serialization and request custody,
explicit synchronous borrow barriers, real waiter cancellation, a controlled clock
and read-only raw census/buffer observations. Seven methods bind supporting
assertions for 36 expanded IDs in BRC-001–005, three BRC-007 variants and BRC-010's
two capacity phases. One method binds only reduced initial/final BRC-011 portions
for nine IDs, holding three loans rather than all 256. It does not manufacture
progressive retention release by filtering completed entries or adding maintenance.

The full BRC-011/012 progressive physical-release expectations exceed the minimum
contract's optional early pruning and are not established by this binding. Other
unwired claim races, ingress refusal/accounting, owned-cleanup faults and Kotlin/Native
variants remain unqualified. The frozen 99-row ledger remains its NOT RUN snapshot;
supporting execution is reported separately, not as whole-case acceptance.

All genuine BRC-G01–G05 groups remain **NOT RUN**: admitted RPC/current Master/native
authority, protected persistence/effects/restart, installed platform/lifecycle and
owner acceptance. Required current-schema/native integration remains #56 → #59;
the previously recorded 20 lifetime-fixture failures were not rerun or resolved.
Android founding #55 and Apple #57 remain incomplete. No new APK or owner-ready
claim; #63 device tests and #61 owner acceptance remain separate. #49/#50 stay open
for genuinely unfinished production scope. Central implementation and verification
remain held.
