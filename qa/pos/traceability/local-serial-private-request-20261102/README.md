# Private serial requester bridge — 2 November 2026

Scope: [#17](https://github.com/ukkera/kmp-apps/issues/17),
[#51](https://github.com/ukkera/kmp-apps/issues/51) and
[#12](https://github.com/ukkera/kmp-apps/issues/12). Source revision: containing commit.
This is an integrated implementation increment, not whole serial completion.

## Implemented and reviewed

- The actual Master endpoint authenticates the bearer/admitted peer before taking
  the original history owner's exclusion lock. Shared Room orchestration holds
  that lock across current protected authorization, complete SQL/native settlement
  and subsequent native work with no open Room frame.
- A closed purpose-19 request records one revision-zero authorization event. Exact
  request/dependency/fact bytes are reconstructed against actual retained native
  final decisions. Chronological actor authorization and immutable origin, image,
  lineage, current-row and tip joins remain mandatory; represented data grants no
  authority. Retagging a SQL header cannot conceal a native-bound serial origin.
- Native preparation checks target absence before retaining an original requester
  binding. Exact existing originals rejoin; unbound native originals cannot be
  adopted. Generic preparation/review/recovery refuses private serial originals,
  and generic retained lists omit them. STATUS is exact lookup-only, with no
  preparation/signing fallback.
- Preparation requires exact catalog administration. Private review/recovery and
  STATUS require the current eligible original actor and no matching recovery
  deny. Catalog removal alone does not prohibit original-result recovery. Native
  named-head signing remains separate from branch activation permission.
- The shared company catalog installs the serial gateway only when the genuine
  Master companion exists. Private origins are discovered through that companion,
  not a client actor map or generic native enumeration.
- Catalog-release source comparison excludes only the two private serial kinds
  omitted by its facade. The complete authenticated snapshot, generation and
  nonserial count/identity checks are unchanged. Serial authoring-source delivery
  rechecks activation permission after refreshing current policy.
- Source review found and corrected completed serial approval's early recovery
  before head authentication. The actual named head must authenticate even when
  returning an unchanged completed result; no signing or retention is repeated.
  Exact completed authority preparation retries now rejoin the original.
  Undelivered serial output copies are cleared on final refusal or abandonment;
  retained native originals and caller-owned inputs are not cleared.

Focused source and test-wiring reviews accepted the integration and corrections.
These findings are source review, not a reproduced exploit or native runtime pass.

## Actual automated outcomes

| Selection | Passing methods | Layer |
| --- | ---: | --- |
| Private request representation | 7 | L1 request grammar/buffer observations |
| Private origin/current policy capture | 10 | L1 substituted identity/policy/evidence observations |
| Authorization, projection/recovery, final binding regressions | 36 | Existing JVM unit regressions |
| Approval canonical frame, use binding, no-admission scheduling regressions | 36 | Existing bounded JVM regressions |
| Serial gateway/client-codec regressions | 34 | Existing bounded JVM adapter/codec tests |
| Catalog-release mapping and encrypted intent regressions | 10 | Existing mapping plus real encrypted client-journal tests; not Master/native storage |
| **Total** | **133** | **17 new +116 existing; zero failures/errors/skips** |

[Exact suite/method outcomes](jvm-results.json). The seven new security methods
initially **FAILED** before assertions: deterministic origin IDs used an uppercase
UUID variant nibble, violating the canonical lowercase identifier contract. The
production formatter was corrected; the same unchanged tests passed afterward.
This baseline is not a native security failure reproduction.

The coordinated selection also passed gateway JVM and database/gateway Android
production compilation, including dependent Android security/UI compilation.
The final Android-only head-authentication, exact completed-authority retry and
output-disposal corrections received a separate successful
`:core:security:compileAndroidMain` check. Common/JVM inputs did not change after
these 133 results; they are reused only for that unchanged scope. JVM tests do
not establish behavior of the Android-only corrections. No APK was packaged or
installed, and no emulator, device, native approval or RPC run is claimed.

From `apps/pos`, using JDK 21 and a configured Android SDK:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.localserialprivate.NativeSerialPrivateRequestRepresentationSlicesTest' \
  --tests 'com.ukkera.pos.security.AuthorizationTest' \
  --tests 'com.ukkera.pos.security.ProjectionAndRecoveryTest' \
  --tests 'com.ukkera.pos.security.ApprovalFinalBindingTest' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.LocalSerialPrivateOriginAndPolicySlicesTest' \
  --tests 'com.ukkera.pos.database.ApprovalHistoryCanonicalFrameSlicesTest' \
  --tests 'com.ukkera.pos.database.ApprovalHistoryUseBindingSlicesTest' \
  --tests 'com.ukkera.pos.database.independent.approvalretirementnoadmission.ApprovalRetirementNoAdmissionEndpointSchedulingTest' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.localserialregistration.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.catalogreleasesourcev1.*' \
  :adapters:app-gateway:compileKotlinJvm :core:database:compileAndroidMain \
  :adapters:app-gateway:compileAndroidMain --console=plain
./gradlew :core:security:compileAndroidMain --console=plain
```

## Remaining implementation and verification

The independently frozen [private-request v2 cases](../../designs/local-serial-private-request/v2/README.md)
contain 8 cases/48 variants. **All complete cases remain NOT_RUN.** The older v1
freeze is preserved, not reinterpreted. Unit assertion mappings and their limits
are in the security/database `independent/localserialprivate/README.md` files.

Actual native requester custody, same-owner Room settlement, current-authority
release/races, exact head authentication, disclosure/count vectors and restart
need genuine production integration. No authentic JVM native custody/current-schema
fixture is supplied by these tests; required non-device work remains
[#59](https://github.com/ukkera/kmp-apps/issues/59), not deferred manual acceptance.
All 21 whole serial cases/164 variants remain UNBOUND/NOT_RUN.

Qualified current/final/retained serial time, remaining native serial claims and
stock/configuration/arrival consumer installation remain unfinished. Other native
platform composition remains #56/#57. Android founding's preserved crash and
unknown durable outcome remain #55/#51; this change does not repair that failure.

STATUS records append-only protected access decisions per origin. The shared
retained-final ceiling remains 4096; capacity exhaustion refuses, never prunes
originals or returns a stale fallback. Capacity/liveness qualification is unverified.

Deferred installed/device variants: [#63](https://github.com/ukkera/kmp-apps/issues/63).
Owner acceptance: [#61](https://github.com/ukkera/kmp-apps/issues/61).
No Feature/Issue closure, owner-ready build or full local completion is claimed.
Central implementation and verification remain held.
