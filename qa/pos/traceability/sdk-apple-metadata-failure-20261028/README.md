# SDK Apple metadata producer failure — 28 October 2026

**Actual result: FAIL_PREPARATION_NOT_QUALIFICATION. #48 remains open/blocked.**

Source correction/registration commit: `596c0a5f97214eb262b0f94030ba884d134920f0`.
Recipe: `43ad6f4356e7cdf0c149f9cca5af2bef00e50f012d79a95bf0f49492f90f5bb1`.
Actual producer: `b5b904dc935f4559ae853a45496681e2`, 22:42:17–22:47:19 UTC.
The fixed offline producer exited 1. Gradle reported **BUILD FAILED in 3m 41s**,
114 executed tasks, at `:p2p-rpc:compileAppleMainKotlinMetadata`.

`RpcPlatformIos.kt` cannot resolve transport `iosManualIp`/`lan`. Both declarations
exist in transport's `appleMain`; transport's native/Apple/iOS metadata and
`p2pkit_nw` Cinterop tasks were skipped on Linux while RPC Apple compilation ran.
The concrete build/publication boundary is being diagnosed; no correction has
been selected or executed at this record. Do not invent missing APIs, strip Apple
requirements, substitute artifacts or relabel this as a memory-reserve failure.

The source-copy PASS in the [earlier record](../sdk-acquisition-source-20261028/README.md)
is historical source materialization only. It is not a successful SDK producer,
resolver receipt or platform/RPC qualification. The 43ad recipe is now consumed:
preserve its source/output/failure and do not replay either operation. The older
d2 source and failure also remain protected. No reserve pause was recorded.

[Exact result, ownership, retained-file hashes and source anchors](EVIDENCE.json).
Raw logs/observers stay in ignored local evidence, not Git. Pending binding
receipts remain null; SDK/sensitive RPC and central work remain held. No new
application tests, independent case pass, installed APK or Issue closure follows.
Lead `/root` executed the producer; `/root/backup_resume` separately reviewed the
SDK semantic correction. The final copy-helper re-review previously failed at the
provider limit and is not retroactively approved. Shared-session #50 source work
continues independently; this SDK failure does not pause all local development.
