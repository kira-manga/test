# Native FOOD floor/table directory harness

Scope: [#29](https://github.com/ukkera/kmp-apps/issues/29),
[#59](https://github.com/ukkera/kmp-apps/issues/59) and Android delivery
[#43](https://github.com/ukkera/kmp-apps/issues/43). **Runtime unverified; no
Feature closure or owner-ready prototype.** Production inputs are unchanged from
`3de0b0ba3dd888adaa32231a55dad39f1a4f8248`; this record's commit retains the
reviewed and tested new harness sources.

## Integrated bindings and review

The [Android harness](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/nativefoodfloordirectoryv1/)
uses actual original enrollment/installation, explicit floor grants, operational
Master/client and fresh authentication. It binds all 28 BASE producers, 11 exact
reads, distinct floor/table CAS/stale inputs, fixed-parent refusal and original
A/8 lookup/retry after confirmed close/reopen while current B remains revision 9.

Separate source/mapping review accepted the unchanged
[native supplement](../../freezes/native-food-floor-directory-v1/FREEZE.md).
Corrections retain acquired owner/client references until retirement validation
and compare stable original native material across acquisitions. Uncertain setup,
dispatch or close stays held; ephemeral credentials are destroyed. Each selected
case begins with its own original BASE; no automatic reset or all-case reuse.
[Invocation and isolation](../../../../docs/pos/BUILDING.md#native-floortable-directory-supplement)
and [five-case map](TEST-MAP.csv) preserve the qualification limits.

## Actual verification

- Ordinary Gradle application/test assembly and instrumentation Kotlin compilation
  **passed, exit 0**. The first dex heap-failed attempt remains unsuccessful;
  a targeted build configuration retry succeeded without production/security changes.
- Android build-tools verified both APK signatures: **valid matching single signer**,
  isolated app/test identities, correct runner/target and nondebuggable application.
  The packaged supplemental fixture is byte-identical to the unchanged freeze.
- The separately wired NFFD-003 catalog supporting method and 12 unchanged floor
  methods **passed: 13 tests, zero failures/errors/skips**.
  [Exact method outcomes](catalog-method-results.csv). All four frozen CAS inputs,
  results, revision vectors/counts and rejected-state readbacks are checked through
  actual handlers with the existing controlled synthetic unit fixture. This is
  **not native persistence/current-authority/RPC evidence**.

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android:assembleLocalTestingAndroidTest --console=plain

./gradlew :adapters:catalog-store:jvmTest \
  --tests '*NativeFoodFloorCasFrozenCatalogSlicesTest' \
  --tests '*FoodFloorDirectoryFrozenCatalogSlicesTest' --console=plain
```

APK outputs under `apps/pos/`:
`apps/android/build/outputs/apk/localTesting/android-localTesting.apk` and
`apps/android/build/outputs/apk/androidTest/localTesting/android-localTesting-androidTest.apk`.
Private signing inputs use the existing build instructions; keys, raw logs and
generated binaries are not repository uploads.

## Remaining verification and development

All **five whole NFFD cases and 29 original whole FFD cases remain NOT_RUN**.
No eligible running API31+ target is established. Retained boot diagnostics show
an Android permission-initialization watchdog termination before POS installation;
the stalled initialization's root cause remains unknown. No unchanged emulator
retry, installation or native business operation occurred in this increment.

Raw native history/audit/outbox, business sentinels, authority/revocation races,
admitted RPC, actual process/fault/backup restoration, installed UI and Apple/other
platform qualification remain missing. The original FFD-010 still lacks a concrete
second replacement binding; its existing same-input fragment is unchanged.
The new distinct-input method is explicitly the separately frozen NFFD-003
semantic slice, not an amendment or whole FFD-010 pass.

Occupancy, assignment/moves, guests/seats, conserving split/merge, positive kitchen
and complete delivery/COD remain unfinished. Owner acceptance stays in #61;
central implementation **and verification remain held**.
