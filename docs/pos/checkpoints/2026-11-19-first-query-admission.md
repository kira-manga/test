# First-query admission during concurrent Master writes — 19 November 2026

Issue: [#360](https://github.com/ukkera/kmp-apps/issues/360), child of
[shared authentication #50](https://github.com/ukkera/kmp-apps/issues/50).
The owning issue records the exact integrated commit on `implement/ukkera-pos-local`.
This is primary review and self-authored supporting qualification, **not independent
or installed-device acceptance**.

## Defect and fix

A genuine Master/two-Client TCP timing probe selected `RESOURCE_EPOCH_CHANGED` in
`authenticateChangesOwned`. An actual protected Master drawer-metadata commit and
owner logout completed after the Client's native binding read, before new query
resource retention. The global epoch rejected the still-current Client identity.
The deterministic equivalent refused in about 1.06 seconds, within the unchanged SDK
deadline. Historical refresh runs04/05 lacked guard telemetry; their exact failed
guard is not retrospectively established.

New READ/Changes scope admission now stages the exact SDK object and immutable
identity as **denial-only** metadata. Its authenticated resource identity stays
absent. The registry then performs a fresh protected native binding read on the
same credentials/physical original and consumes its one-use result on the actual
awaiting coroutine. Only a matching principal can complete the candidate.
Relevant employee/session/device/policy mutations retire it before protected writes;
earlier mutations are observed by the fresh native writer read. Pending candidates
cannot serve data or promote identity/exchange scopes.

The old strict epoch APIs, 128-entry census, existing CURRENT result fix, persisted
and wire formats, SDK/native deadlines and permission checks remain unchanged.
Failure/cancellation uses the existing unpublished-scope cleanup. The query and its
Invoke/Execute/Success boundaries still enforce current original authority. The
extra native check applies only to a new query scope; retained scopes keep their
existing path. No authority cache, supplied verification verdict, epoch resampling,
automatic retry or timeout increase was introduced.

## Verification

- **51 database methods passed:** 15 new query-candidate controls, 12 existing
  authentication-candidate, 6 selective-invalidation, 7 session-revocation and 11 supplier
  resource-cutoff methods. These use genuine SDK objects with controlled DATA;
  they do not perform native authentication or prove whole frozen cases.
- **All 243 RPC methods passed.**
- **49 current-authority methods passed:** 17 authorization, 12 atomicity and 20 lifetime
  cases. These retain their actual Room/controlled-environment limits.
- **One complete genuine TCP scenario passed**, using frozen
  `qa/pos/first-ui-query-refresh-stress-supporting-v1.0.2.json`: the exact unrelated
  metadata-write window; three actual Client1 Current/refresh versus Client2 first
  CASH-query rounds; normal refresh; reply loss after independently observed Master
  commit; explicit same-original recovery/re-login; unchanged Client2 original;
  native encrypted UI refresh; both automatic Master updates; all three application
  closes, opaque gate close and executor completion. All 32 required markers were
  read back. There was no probe timeout or epoch refusal.
- Android `:apps:android:compileLocalTestingKotlin` and desktop
  `:apps:desktop:compileKotlin` passed.

The 343 methods above had **zero failures, errors or skips**. The genuine process case
is separate from those method counts. Actual loaded production class locations and
hashes were observed before ceremonies; tested source matches the integrated code.

The controlled expectations were frozen before implementation in
`qa/pos/query-resource-admission-supporting-v1.json`. Matching session/account,
credential, admission, policy and unknown cuts deny completion; pending capture,
retargeting, foreign registration/SDK object, scope promotion, retirement and census
exhaustion are covered. Old epoch rejection remains tested.

## Preserved failures and limits

Earlier stress v1.0.0 passed. v1.0.1 completed all three query rounds, both updates and
both Client closes, then its opaque sidecar's final 180-second stop wait expired
before Master close. v1.0.2 aligns **only that sidecar final wait** to the existing
600-second whole-process envelope; application barriers and native/SDK/call deadlines
are unchanged. The final successful run confirmed Master close about 193 seconds
after the intentional reply cut. The default renewal-only mode retains its original
180-second stop wait. Old source, inputs, failed results and native originals remain
preserved.

The test-only logger observer controls timing of one actual callback and actual
protected metadata commits. It supplies no identity, currentness, native service,
authorization or result. Opt-in flags and exact mapping checks keep this mode off
by default. Linux SOFTWARE key custody is a native-platform stand-in; no hardware-key,
whole frozen campaign, installed platform, nine-device-pair or owner acceptance is
claimed. Other new-operation/identity admission paths are unchanged.

SDK complete-store reload [#266](https://github.com/ukkera/kmp-apps/issues/266) /
[P2pKit#560](https://github.com/p2pKit/P2pKit/issues/560) and the historical intermittent
post-partition `NotConnected` remain separate. Delivered test installers predate
this runtime increment; their exact sources and device limits remain in
[INSTALL-AND-TEST](../INSTALL-AND-TEST.md).
