# Frozen password throttle over Room and TCP — 11 November 2026

Status: **17 methods / 5 suites passed, zero failures, errors or skips** at clean
source `275cd268`. `BUILD SUCCESSFUL in 6m 33s`.
[Exact source, command, XML hashes and method inventory](results.json).
This is a supporting execution of named frozen observables, not completion of
REMP-R03/R04 or native authentication qualification.

## Frozen expectations and executor wiring

The unchanged [remote employee authentication v1 cases](../../designs/remote-employee-authentication/cases.md)
and [fixtures](../../designs/remote-employee-authentication/fixtures.json) supply
REMP-R03's wrong-password refusal and REMP-R04's exact `wrong_password_schedule`,
`throttle_policy` and final valid-match time. The
[pre-execution binding](preexecution-binding.json) records their hashes, the
preserved auth-v1 fixture/wiring inputs and executor source hashes before execution.
No new independent oracle or review is claimed.

The new `rempR04_frozenPasswordDelayScheduleOverTcpAndRoom` executor:

- Supplies the frozen one-free-failure policy and controlled monotonic observations
  to the existing auth-v1 stored-service fixture. Existing scenarios retain their
  original policy, clock and assertions. Actor/device roles use that existing
  fixture; this is not execution of every remote-authentication fixture variant.
- Makes six real wrong-password LOGIN calls through the production v1 wire codecs,
  official rc12 authenticated/encrypted strict `OrganizationLan` TCP and actual
  grouped Room authentication service. The password differs from the actual
  random fixture password; the real PBKDF2/HMAC verifier computes each outcome.
- Freshly reads both protected account and account-device throttle buckets after
  each failure. Expected delays are exactly **0, 1000, 2000, 4000, 8000, 8000 ms**,
  with the frozen completion times, failure counts and no active attempt.
- Calls LOGIN immediately before each positive-delay deadline. The response is
  denied, both buckets retain one millisecond, the recorded failure count stays
  unchanged, and the delegating verifier counter proves no additional expensive
  verification occurred. Refused calls leave A with no session records.
- Makes each next attempt exactly at the frozen eligibility boundary. A real valid
  password at **123000 ms** succeeds; both active failure counts/delays clear, one
  session is active and pre-existing protected audit event IDs remain present.

The existing parent assertions also check exact current identity/policy, unrelated
accounts and exact business-table preservation. They require both endpoint exit
codes and pass markers; Host success follows confirmed grouped-service close.
The new hasher wrapper only counts calls and delegates unchanged results. All
changes are under `src/jvmTest` plus evidence; production authentication, storage,
schema, authority and native budget are unchanged.

## Execution

| Selection | Methods | Failures / errors / skips |
| --- | ---: | --- |
| `RoomAuthenticationTcpFrozenSlicesTest` | 5 | 0 / 0 / 0 |
| `AuthV1StoredServiceFrozenSlicesTest` | 1 | 0 / 0 / 0 |
| `RoomAuthenticationClientRetirementFrozenSlicesTest` | 4 | 0 / 0 / 0 |
| `RoomAuthenticationObservationRaceFrozenSlicesTest` | 2 | 0 / 0 / 0 |
| `RoomAdministrationClientRetirementFrozenSlicesTest` | 5 | 0 / 0 / 0 |
| **Total at this source revision** | **17** | **0 / 0 / 0** |

These are one new method and sixteen existing regressions, not seventeen new
cases. The five TCP methods each create distinct disposable Host/Client network
namespaces and a veth pair. No authentication executor veth remained after the
run. Prior results were retained before execution. XML/stdout, the report and
build log are retained locally; their hashes are recorded here. Successful
executor cleanup removed temporary TCP endpoint directories, so their pass
markers are evidenced by the executed parent assertions, not separately retained
endpoint files. No fixture database, raw log or credential material is published.

From `apps/pos`, with JDK 21, the configured Android toolchain and a disposable
Linux executor capable of network namespaces/veth:

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.AuthV1StoredServiceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationClientRetirementFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationObservationRaceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' \
  --console=plain
```

Without the opt-in, TCP methods explicitly skip and establish no TCP result.
Non-failing Kotlin warnings and Gradle deprecations remain. No rerun was required
for an application/test failure; evidence collection was corrected to account for
the executor's automatic temporary-directory cleanup.

## Limits and remaining work

The bootstrap, provisioning, JCA storage/pepper keys, monotonic clock and pinned
SDK-peer-to-fixture admission mapping remain controlled test dependencies. The
new time-control procedure is test-only. This does not qualify the actual POS
native authentication ingress, physical-peer registry, enrollment/admission,
original Host/Client owner, remote authentication owner or native provider.

The other REMP-R03 failure variants, REMP-R04 device-switch/captured-attempt
variants, v2 CURRENT renewal, lost replies, restart/boot discontinuity, installed
credential adoption/private UI retirement, native key custody, financial/cash
custody and complete platform composition remain unverified or unfinished. The
prior [TCP/Room record](../authentication-room-tcp-slices-20261111/README.md)
retains its separate source runs and failures; no cross-run total is promoted to
one-source qualification. No new independent review was performed.

#49/#50/#59 and Epic #3 remain open. Central remains held; the auxiliary repository
stays PUBLIC. The original unsplit 30,000-ms native budget and retained financial
and renewal unknowns are unchanged. No Actions, package or native campaign ran.
