# Signed Android report/installer testing candidate — 4 November 2026

Production source: [`dc4c6cfb`](https://github.com/ukkera/kmp-apps/commit/dc4c6cfb5caec8b476e92c5b89cd2c24101bb5e5).
Scope: #43/#55 under #39; deferred installed execution is #63 and owner acceptance #61.

## Actual result

Ordinary application and instrumentation assemblies passed:

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --console=plain
```

Both APKs use the existing private testing certificate through standard Gradle
signing. No signing-key rotation, debug application or substitute production service.

| Check | Actual result |
| --- | --- |
| Application | 32,771,748 bytes; `com.ukkera.pos.local.testing`; nondebuggable |
| Instrumentation | 2,515,340 bytes; `com.ukkera.pos.local.testing.test`; targets the actual testing app with `androidx.test.runner.AndroidJUnitRunner` |
| Declared OS | Both minSdk24 / targetSdk37 |
| Signatures | Each has one valid v2 signer; same certificate across app/test and the previous verified pair |
| ZIP/stored-native alignment | Standard `zipalign -c -P 16 4` passed for both APKs |
| Installation/launch/runtime | **NOT RUN in this checkpoint** |

Standard `apksigner verify --verbose --print-certs`, `aapt dump badging` and the
instrumentation manifest confirmed these identities. The unchanged compatible
instrumentation output was reused by Gradle and is byte-identical to its prior
verified pair; this adds no report/installer runtime cases. APK ABI set remains
arm64-v8a, armeabi-v7a, x86 and x86_64. ZIP alignment does not qualify ELF/runtime
page-size compatibility or behavior across every supported Android OS.

## Scope and qualification limits

The application contains the integrated [report RPC source/automated evidence](../report-rpc-workflow-20261104/README.md)
and [staged installer source/host evidence](../android-installer-staged-authentication-20261104/README.md).
No native founding-crash repair, actual admitted RPC, authoritative business
persistence, revocation/race/restart or complete API24+ compatibility is established
by packaging. No owner-ready or development-complete prototype claim; #55/#51/#59
and wider business/platform implementation remain unfinished.

## Device execution

Use the isolated testing application and synthetic data only. Install the app and
optional test APK with ordinary ADB or Android's installer. A fresh installation
uses actual setup to choose company/installer/branch credentials; no default test
account or preseeded business data is included. Preserve unresolved originals and
use existing recovery rather than resetting retained native state.

Execute the relevant #63 checklists/frozen cases and record actual OS, source,
steps and outcome. Owner acceptance remains #61. Windows/macOS/iPhone/iPad native
composition is not delivered by these Android packages. Central implementation
and verification remain held. Earlier APKs/failures retain their historical outcomes.
