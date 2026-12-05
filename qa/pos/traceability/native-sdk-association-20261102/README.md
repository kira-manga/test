# Native-device / official SDK association — 2 November 2026

Scope: [#49](https://github.com/ukkera/kmp-apps/issues/49) → #16 → #3.
This is a pairing prerequisite, not completed device admission or remote POS RPC.

## Implementation

- Shared immutable V2 DATA records the complete original native target, installed
  application and official SDK AppId/PeerId/fingerprint/QR. Parsing is bounded and
  canonical; it grants no custody, admission, session or employee permission.
- The actual Android target owns an official **P2pKit 0.8.0-rc10** instance,
  unstarted with `RejectUnknown` and reconnection disabled. Original acquisition
  and signing intent precede native-signed immutable association sidecars.
- New signing compares the actual Kit with the exact retained identity. A
  reconstructed mismatch is refused and its owned resources must close; it cannot
  replace the original. Completed recovery returns retained DATA without
  construction, new signing or renewed authority. Unknown outcomes remain unknown.
- Separate V2 definition/proof/signature domains include the complete association
  before fresh named-head approval. Absent-association V1 encoders and historical
  originals are preserved. Native and SDK fingerprints are never substituted.
- The existing shared Room pairing bridge retains V2 through protected preparation
  and revalidation. Android forwards it through the existing original-owner work,
  not a second Master or an accepting provider.
- Exact SDK cleanup requires successful awaited `stop()` plus terminal `Stopped`.
  A constructor that returns no Kit cannot prove partial-resource closure;
  incomplete close cannot release native custody as successfully closed.

[Observable contract](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md) ·
[Frozen v1 cases](../../freezes/native-sdk-association-v1/cases.md) ·
[Original frozen fixtures](../../freezes/native-sdk-association-v1/fixtures.json).

## Verification

Separate common, Android, Room/service-bridge and corrected test-wiring reviews
found no remaining actionable defect within their reviewed scope. The V1/V2
capture remains exact through initial preparation and retained qualification;
original SDK acquisition/preparation IDs join the protected admission census.

Production compilation passed:

```sh
cd apps/pos
./gradlew :core:security:compileCommonMainKotlinMetadata \
  :core:security:compileAndroidMain :core:database:compileKotlinJvm \
  :core:database:compileAndroidMain :adapters:local-rpc:compileKotlinJvm \
  --console=plain
```

Focused JVM execution of
`com.ukkera.pos.security.independent.sdkassociationv1.*` passed **26 methods**
(19 DATA +7 codec/buffer), zero failures/errors/skips. The first run failed all
26 methods at `Domain ID must be a canonical lowercase UUID`, before descriptor
assertions: opaque fixture labels had been passed as wire IDs. The corrected
harness maps the 17 declared labels injectively to canonical synthetic UUIDs;
frozen inputs, equality/collision expectations and SDK text are unchanged. The
initial failure remains preserved, not rewritten as a pass.

The compatible selections also passed **36 RPC regressions** (19 identity +17
physical-session) and **5 existing `CurrentIdentityTest` methods**, zero
failures/errors/skips. These results are distinct from the 26 new methods; no
native/RPC integration result is inferred from them.

The first application-compilation attempt stopped with
`Gradle build daemon has been stopped: since the JVM garbage collector is thrashing`.
The targeted retry passed `:apps:android:compileLocalTestingKotlin`, including
affected dependency compilation. No APK assembly, installation or Android
runtime execution was performed for this increment. Earlier failure evidence
is preserved.

Commands for the focused checks (from `apps/pos`):

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.sdkassociationv1.*' \
  :apps:android:compileLocalTestingKotlin --console=plain
./gradlew :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.identityv1.*' \
  --tests 'com.ukkera.pos.rpc.independent.physicalsession.*' --console=plain
```

This increment is over `3e4443473e8c764a38531fd101c9748577c70408`.
Common metadata compilation is not an Apple binary/framework or runtime result.

## Remaining development and verification

The frozen 28 whole cases remain **NOT RUN**. Bounded DATA tests cannot establish
native custody/signatures/retention, actual Kit correspondence, successful or
failed native cleanup, admission consumption/history, authenticated callbacks,
current Master authority, LAN effects or restart. Whole-wire/digest goldens and
an otherwise-valid exact 16,384-byte fixture remain unbound. A padded oversized
rejection does not isolate the size guard from other malformed-input rejection.

Original admission consumption/capture/history, attachment of admitted remote
peers to the same Master, and scoped host/client/lifecycle production integration
remain #49/#50. Required non-device persistence/RPC integration remains #59;
Windows/macOS and Apple native composition remain #56/#57. Deferred installed
execution is #63; owner acceptance is #61. No Feature closure, owner-ready APK or
production-readiness claim. Central implementation and verification remain held.
