# CURRENT renewal — 4 November 2026

Owners: #49/#50; foundation #3. Source revision: the commit containing this record,
based on `74420fb32efda40ac5cc5d388701c0aacc0bf1f3`. These results apply to the final
source/test changes in that commit, not later revisions or installed binaries.

## Source finding and correction

Source review confirmed that version-1 expired CURRENT originals remain until
physical Closed and consume the Host-global 128-read quota. The application's
15-second polling schedule can exhaust that quota on a persistent attachment.
**This exhaustion was not reproduced on an installed runtime.**

The additive [CURRENT v2 contract](../../contracts/local-rpc-authentication-current-v2.md)
and actual Host/Client source now provide `pos.auth.exchange/2` for CURRENT only:

- LOGIN/REFRESH/LOGOUT and the existing v1 CURRENT route remain version 1, with
  unchanged wire fields/limits, NeverReinvoke policy and physical-lifetime tombstones.
  A new Client selects v2 CURRENT without automatic v1 fallback.
- Version, exact physical connection, UUID/body and exact scope identity isolate
  originals. Live entries cannot restart; old scopes cannot adopt replacements.
- Expired v2 reads reclaim only after known-clean accepted work, handler completion,
  exact scope revocation and owned private-buffer cleanup. Running/uncertain work,
  unsettled authority checks, claimed decoded inputs and failed cleanup remain held.
- `LocalMasterEndpoint.currentAfterExecutionSettles` uses real CurrentWork and waits
  for its actual input cleanup; registration delegates only to that genuine endpoint.
- Request cleanup denies claims before wiping but publishes completed cleanup only
  after both wipes. Claim-owner cleanup precedes callback drain; failed claims cannot
  wipe another owner. Shutdown awaits every exact decoded input before clearing its census.

All new reusable behavior is in commonMain. No stored schema, credential or business
command format changed, and no library fork or accepting native fallback was added.

## Review

Source review accepted the final routing, settlement, scope, retention and cleanup
changes. Two found request-cleanup races were corrected before final verification:
early DESTROYED publication and callback drain preceding owned-input wiping.
Harness review accepted its frozen-input wiring and stated qualification limits.
These concurrency cuts were source-reviewed, **not runtime-reproduced by the new tests**.

## Automated verification

Final coordinated Gradle task selection:

```text
:core:database:compileKotlinJvm :core:database:compileAndroidMain
:adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain
:apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
:adapters:local-rpc:jvmTest
:core:database:jvmTest
  --tests '*LocalMasterRpcSessionRevocationSupportingTest'
  --tests '*LocalMasterRpcSelectiveSessionInvalidationSupportingTest'
```

**BUILD SUCCESSFUL.** Database/RPC JVM and Android compilation, Android application
Kotlin compilation and Desktop Kotlin compilation passed on the final source.

| Executed test selection | Methods | Failures / errors / skips |
|---|---:|---:|
| Complete local-rpc JVM suite | 176 | 0 / 0 / 0 |
| Master selective invalidation and session revocation supporting regressions | 13 | 0 / 0 / 0 |
| **Total** | **189** | **0 / 0 / 0** |

Nine methods are new; 180 are existing regressions. New methods use the
[frozen v2 specification](../../designs/authentication-current-renewal-v2/README.md):

- Five eligibility methods exercise 126 frozen row slices: S003 96, S004 8,
  S005 9, S008 5 and S010 8, against the actual production retention predicate.
- Four codec/ownership methods exercise four Client route selections; v1/v2
  schema/limit/retry parity and controlled Denied/Busy encoding equality; one
  terminal Client request-disposal row; and eight separately decoded ownership rows.
- Exact synthetic sentinels are preserved. They are not issued credentials or
  evidence of native authentication. These are **partial supporting assertions,
  not 164 completed variants** or genuine quota/retention acceptance.

Normal Gradle logs and XML reports were inspected. An earlier dependent compilation
attempt did not finish; the final successful run supersedes it for these unchanged
requirements, without rewriting prior records.

## Remaining work and limits

Host action rejection, missing-v2 execution, live dedup/body binding, real quota
cycling, stale-scope callbacks, v1 tombstones, accepted native cancellation/authority
checks, revocation/reclamation and private publication were not executed by the new
supporting harness. All eight whole ACR2 RPC/STORE groups remain **NOT RUN**.
Genuine current-schema native/RPC/persistence/restart integration still needs
#56 → #59; Apple #57 and Android founding #55 remain incomplete. The previously
recorded 20 database lifetime-fixture failures were not rerun or resolved here.

A separate source review found analogous cleanup/claim/drain defects in the existing
business request owner/custody/ingress; that correction remains development work in
#49/#50. This record does not claim that business cleanup has been corrected.

No new APK, installation, emulator, hardware or owner acceptance was verified.
Earlier packages at `1b2b9ffa` predate both the actor-opening and CURRENT corrections.
Device execution belongs in #63; owner acceptance stays #61. #49/#50 remain open
for unfinished implementation and required genuine integration, not deferred devices.
Central implementation and verification remain held.
