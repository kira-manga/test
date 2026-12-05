# Linux-host private SDK publication source — 28 October 2026

**#48: reviewed source correction and one-shot source-copy PASS; not SDK/application qualification.**

The previous actual producer `b5b904dc935f4559ae853a45496681e2` failed at
RPC Apple metadata. Its recipe/source/Git/output/error remain unchanged and consumed.
The separate diagnosis identified genuine Javadoc dependencies pulling unsupported
Apple metadata on Linux, not missing declarations in the transport Apple source.

## Exact bounded correction

- `gradle.properties`: `kotlin.native.enableKlibsCrossCompilation=false`, loaded
  before target configuration; pinned KGP uses actual host support instead of
  attempting unsupported cross-KLIB compilation.
- Private compile-repository init: on Linux, suppress **only** six unsupported
  Native main Dokka source sets in the four selected publication modules. Genuine
  supported docs, Javadoc artifacts, producer dependencies, metadata, native targets/
  API/C-interop declarations and warning/offline policy are retained. This does not
  qualify Apple builds or complete Desktop publication/runtime support.
- New normalized recipe `61dbf3d154db562f5e3e350d9de4baae11eed785c6b940cbd743e9fc1da7e427` retains all **645** input paths;
  exactly the two existing normalized records plus lineage change. Its full roster
  retains **2,482** SDK source files. No release/deployment/publish task is introduced.

## Review, execution and custody

Lead `/root` prepared the new fixed recipe/copy operation and integrated the nine
registration/tool targets. `/root/backup_resume` (Sol6.1/max) independently reviewed
the exact two policy drafts; `/root/unpriced_arrival_authority` (Sol6.1/max) separately
reviewed the new helper/manifest/pins and called resource/path utilities, finding no
concrete source blocker. That review did not inspect consumed SDK source/Git or
execute the helper; the actual operation checked those boundaries. Two earlier
helper calls failed at the thread limit, not successful approvals.

The **new** one-shot copy executed once: **PASS_SOURCE_MATERIALIZATION_NOT_QUALIFICATION**,
**23.487 seconds**, **7,121 written files** (2,482 source + 4,639 retained Git).
Before/after consumed source/Git remained identical. Destination source/Git, recipe,
proposal/utility identities and exclusions matched; 2 GiB available RAM / 4 GiB disk
abort policy and exclusive no-replay/failure-recording boundaries remain.
All Python syntax, deterministic recipe and instrumentation-pin checks passed.
[Exact source/operation/evidence hashes and ownership](EVIDENCE.json).

## Separate producer and open gates

A real offline producer was started separately as
`fd2555d3349448aa920e310851aea5c0`. **This source-copy record does not report its
outcome**; consult the subsequent producer evidence. Recipe/source become consumed
by that actual attempt; do not replay its materializer or producer. Pending binding
receipts remain null at integration. Source copying, docs scope and a future producer
success cannot substitute for consumer resolution, independent SDK/native/RPC
qualification, original admission, session cleanup or installed app acceptance.
No Issue closes. Central implementation and verification remain HELD.
