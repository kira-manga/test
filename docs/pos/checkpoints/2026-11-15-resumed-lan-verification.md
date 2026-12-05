# Resumed LAN verification and exploratory Android candidate

15 November 2026. Epic #3, #49/#50/#59 and delivery #43. The source is
`3e45c278c9aa3fc7bf666870b6055bc45cfcfcc9` plus the existing uncommitted LAN
integration and the corrections described below. This is not a clean-head test
or integrated-source completion claim.

## Compilation and package

The reported `LocalAdministrationCommand` unresolved reference is already fixed
by its explicit security import in `LocalCreationOnlyAdministrationGateway.kt`
at `3c6537e8`. The resumed work uses that existing newer source.

The pending ordinary POS Gradle `:apps:android:assembleLocalTesting` completed
successfully in 5m27s, including fatal lint. The assembled APK was signed with
the retained local testing key and checked with Android build-tools. Signature
verification, unchanged signer, nondebuggable isolated package
`com.ukkera.pos.local.testing`, minSdk24/targetSdk37 and 16-KiB ZIP alignment
passed. No previous artifact, credential, native original or failed result was
reset or replaced to obtain a passing check.

| Artifact | Bytes | SHA-256 |
|---|---:|---|
| `ukkera-pos-testing.apk` | 35,414,702 | `652d5d97a5daf8123adc6c69ce84ef1c32888ad66f12f0bec948d15cc8027f5d` |

This is an **exploratory application APK**, without a refreshed instrumentation
APK or installed/device result. It predates the resumed launch/profile/diagnostic
corrections below. The actual dirty build inputs and earlier signed candidate
are retained locally. No current Windows/macOS installer or physical Apple build
was produced by this continuation.

The existing manual organizer identified this exact APK and prepared 290 variant
rows from the unchanged 112 LAN cases, plus the existing complete manual catalog.
Every generated result remains `NOT_RUN`. See the
[LAN manual instructions](../manual-testing/LAN-TESTING.md).

## Gateway regression and source corrections

The full existing gateway regression initially reported **1,339 methods: 1,328
passed, 11 failed, zero errors/skips**. The failed XML and console result remain
preserved. Ten existing application-LAN attachment expectations rejected a
Master RUN write during transport-only Host activation. One payment-correction
expectation rejected broad-profile admission in its narrow typed handler.

The production corrections remove the transport-only RUN write; the separate
original-client/lifecycle action still owns Master restart consent. The LAN role
record remains separate and cannot authorize startup without the required
existing Master RUN record. Exact LAN payment-correction read/command keys now
select the existing `PAYMENT_CORRECTIONS` handler profile at read, authorization
and retained-original disclosure boundaries. The handler itself continues to
reject unrelated profiles. Canonical normalization, exact original/digest checks
and current Master permissions remain mandatory.

No existing test, independent expectation, frozen input or deadline changed.
Source inspection here is implementation-authored, **not independent review**.

## Session investigation

The preserved preceding genuine-process attempt reached both Clients' encrypted
journal sign-in/CURRENT and coherent CASH subscriptions. One Client adopted the
Master update; the other encountered `RpcFailure` during credential CURRENT and
ended its attachment as `AUTHORITY_UNAVAILABLE`. This is a failed convergence
run, with no confirmed-close or whole frozen LAN pass.

The resumed diagnostic adds only fixed RPC failure-kind, phase and execution-
evidence enums to existing opt-in JVM/Android failure reporting. Request IDs,
credentials, exception messages, private paths and payloads are excluded. It
does not change authentication, authority, retry or native cleanup behavior.

The next genuine-process attempt completed both Clients' four typed reads and
four authorized snapshots, followed by encrypted-journal sign-in/CURRENT and
coherent CASH subscriptions. It failed with `UNAVAILABLE` at the Host's
`RESOURCE_RETENTION` boundary as the Master began the new-drawer operation.
Neither live-update marker nor any confirmed-close/completed marker was recorded.
This attempt did not reproduce the preceding credential CURRENT exception, which
remains unresolved. Read-only original-history inspection verified the recorded
intent/chunk digests and found no outstanding write/capture frames.

Source review found redundant re-registration of a reused read resource under a
global epoch captured before fresh verification. Unrelated protected writes
advance that epoch while preserving the resource. The correction registers only
new read resources under that unchanged strict fence. Reuse still captures the
exact continuously retained resource, matches every original identity field
after the endpoint queue wait, and checks current protected query authority.
Retirement is irreversible and remains checked before/after protected work and
disclosure. This changes no session-fence semantics, credential invocation,
business-operation route, schema, identity, input, assertion or deadline.

## Verified regressions and remaining integration

The corrected full gateway suite passed **1,339 methods in 162 suites**, and the
full RPC suite passed **208 methods in 26 suites**, with zero failures, errors or
skips. Affected Android gateway/RPC and desktop application compilation passed
in that invocation (`BUILD SUCCESSFUL`, 9m08s).

The following protected-access/current-authority/lifetime/payment fixed-profile
selection passed **110 methods in eight suites**, zero failures/errors/skips,
before the failed genuine-process attempt described above.

After the reused-read correction, **151 database methods in 12 suites** and the
**208-method full RPC suite** passed with zero failures/errors/skips; affected
Android RPC compilation passed. The database selection includes the existing
selective revocation, resource cutoff, authentication-exchange, current-authority
and access-lifetime checks. Selections overlap; their counts are not additive.
The unchanged-input genuine-process follow-up failed (`BUILD FAILED`, 4m39s).
Both Clients completed the typed reads/snapshots and coherent encrypted-journal
UI subscriptions. Client1 adopted the Master drawer update; Client2 then failed
credential `CURRENT` with `DeadlineExceeded`, `AwaitingResponse` and
`MayHaveExecuted`. Its attachment became `AUTHORITY_UNAVAILABLE`, and the live
view ended with `SESSION_ENDED`. This identifies a thirty-second authentication
RPC timeout, without establishing its originating Host phase or root cause.
There is no full convergence or confirmed-close pass. Read-only inspection
verified all 28 original-history events and intent/chunk digests, with no
outstanding write/capture frames.

Whole LAN business/payment, conflict, reconnect/restart and frozen-retention
qualification remain open, including #88's preserved original failure. Real
platform/device execution stays in #63/#90 and owner acceptance in #61. Central
implementation and verification remain held.
