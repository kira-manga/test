# Signed Android local-testing build — 1 November 2026

**Artifact verification only; local development incomplete; owner acceptance pending.**

Source: `0d8887691a04bc4d24ba9a78aefa5853db3634ed`. The tracked POS source
was unchanged during assembly and artifact inspection. Subsequent source changes
are not included or verified by these APKs.

## Actual build and inspection

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --offline --console=plain
```

The actual build completed successfully. Both APKs passed `apksigner verify`
with one valid v2 signer, matching the preserved `323ab58` pair. `aapt` verified
package/minimum SDK/target SDK and the runtime test runner's application target.
Signing material and APK binaries are not committed.

| Artifact | Application | Runtime tests |
|---|---|---|
| Package | `com.ukkera.pos.local.testing` | `com.ukkera.pos.local.testing.test` |
| Version code/name | `1` / `0.1.0-local-testing` | Not declared |
| minSdk / targetSdk | 24 /37 | 24 /37 |
| Bytes | 28,808,460 | 2,515,148 |
| SHA-256 | `e386f49147864e8365e6e9697e97c7937dee9b5b05c9c526f5b4bce849a07c3b` | `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a` |

The runtime test manifest targets `com.ukkera.pos.local.testing` through
`androidx.test.runner.AndroidJUnitRunner`. Matching signatures support an ordinary
update of matching installed packages; no update of these APKs was actually run.

## Limits and next verification

- **Installation, launch, native setup/enrollment/authentication, business workflows,
  persistence/restart, admitted RPC and owner testing: NOT_RUN on these artifacts.**
- The separate [retained API24 existing-key startup failure](../android-api24-compatibility-20261031/README.md)
  used older `323ab58` APKs. It neither verifies nor establishes a failure in these
  newer artifacts. Its `STATE_UNCERTAIN` custody cause remains unresolved.
- [API31 framework readiness failures](../android-api31-native-runtime-20261031/README.md)
  remain independent runtime blockers. Assembly/minSdk24 do not establish complete
  API24+ functionality or stable emulator execution.
- Shared return-rights authoring is included, with its
  [bounded JVM verification and whole-case gaps](../return-rights-authoring-20261031/README.md).
  Genuine native signing/activation and installed-platform acceptance remain unverified.
- No Feature completion, owner-ready build, product acceptance or central authorization
  is claimed. Central implementation and verification remain held.
