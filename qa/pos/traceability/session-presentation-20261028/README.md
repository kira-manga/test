# Shared session presentation — 28 October 2026

**#50 / Feature #14 / Epic #3: integrated, source-reviewed, compiled; full acceptance NOT_RUN.**

## Source and ownership

Base `6cb3d9bb926dc7fc06653a15dac52e3823771be2` plus the twelve exact
commonMain source postimages in [EVIDENCE.json](EVIDENCE.json). Lead `/root`
implemented and integrated; `/root/session_continuity_review` separately reviewed
the candidate and found a deferred employee-denial cleanup race. Lead corrected
it; `/root/backup_resume` (Sol6.1/max) separately reviewed the three changed
files/direct ownership boundaries without a remaining blocker. The other nine
files matched the initial review. Two other review calls failed at the thread
limit; no approval is attributed to those failures. Original archives remain intact.

The increment adds presentation-only attachment identities, retires stale adapters,
controllers and private projections, and retains safe same-entry drafts/original
pending request IDs across a legitimate refresh. Navigation clears departing entry
state synchronously, including rapid away/back; child-card disposal alone does not
own the draft. Employee DENIED clears both configuration holders and transient
secrets. Separate company-head authentication refusal clears the approval secret,
not the employee session or original reviewed request. Physical acknowledgment
keeps its captured original gateway; no automatic retry/submission is introduced.

## Actually executed

From `apps/pos`:

```sh
python3 -B tools/compile_local.py --offline --no-build-cache \
  :ui:app:compileKotlinJvm :adapters:app-gateway:compileKotlinJvm \
  :apps:desktop:compileKotlin :apps:android:compileLocalTestingKotlin
python3 -B tools/verify_local.py --offline --jvm-regression-modules ui/app
```

- Compilation **PASS_LOCAL_COMPILE_ONLY_NOT_ACCEPTANCE**, 222.854 seconds.
- Selected UI JVM regression **PASS**, 47.977 seconds; **45 tests, zero failures,
  errors or skips**. Historical regressions were not changed or newly designated
  independent tests. No held central backend task was run.
- Both runs retain matching before/after source fingerprint
  `43aa26fc29869fc4c46d3193a24ce5e148b7b679518c0515fd8e0c8c28b12a60`.
  Exact commands, outcomes, source/log/JUnit hashes and retained local evidence
  paths are in the JSON. These byte cuts are not continuous OS attestation.

## Not established

The live `LocalEndpointBranchGateway.EndpointSession` still has its original fixed
adapters and does **not** implement the replacement-attachment publication contract.
Full SDK/scoped-serving/admission, durable refresh, confirmed close/reconnect and
real native/RPC acceptance are unfinished. This UI increment does not close #50.
The fresh source-isolated `/root/session_presentation_independent_design` packet
is still being designed; it is not frozen or executed at this record. The intended
SKU/head-proof fixture requires a public-schema binding, not invented payloads.
No installed Android, Apple/Desktop runtime, backup or complete business case was
executed. All 318 local/mixed full requirement rows remain NOT_RUN and seven
central-only rows deferred; zero complete requirement acceptance passes is not
zero implemented functionality. No Issue closure or owner-ready claim. Central
implementation and verification remain HELD.
