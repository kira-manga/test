# macOS SDK Keychain — retained supporting native failure

**Not qualified.** Both recorded native executions at source
`414556d73d5c0c19d0ccf17216ccd58dc52955dc` ran nine methods: **one factory-open
method passed, eight methods failed, zero errors/skips**. Real Keychain
creation/deletion returned **`-34018`** under the stock hosted JDK. A factory
object is not successful storage. These failures must not be reported as a
macOS native storage pass or moved into owner acceptance as passing evidence.

- [Run 42698099376](https://github.com/kira-manga/test/actions/runs/42698099376),
  auxiliary snapshot `dc0d6c9d9f33e0c54b397baae9aee607df8d07b0`,
  [artifact 13709778219](https://github.com/kira-manga/test/actions/runs/42698099376/artifacts/13709778219).
- [Run 42698157755](https://github.com/kira-manga/test/actions/runs/42698157755),
  same source/snapshot,
  [artifact 13709439260](https://github.com/kira-manga/test/actions/runs/42698157755/artifacts/13709439260).
- [Exact XML counts, method results and SHA-256](results.json). Downloaded XML
  was parsed locally. Both actual results are preserved; the duplicate dispatch
  is not additional scenario coverage or a retry justified by changed code.

The harness uses real `MacKeychainSecureIdentityStore`, real native Security
calls and synthetic namespaces only. It does not re-sign Java, add entitlements,
unlock a Keychain, alter production queries, enumerate existing records or
substitute file/in-memory storage. Failed cleanup deletes also remain failures.
The hosted machines are disposable. No production data, signing certificate or
Keychain credential was provided.

## Evidence and design limits

This is a supporting public-API diagnostic, not an independent acceptance
campaign. [Provenance limitation](../../designs/macos-sdk-keychain-store-native-v1/PROVENANCE-LIMIT.md)
records the source/harness knowledge that preceded the scaffold. The existing
Windows public-API harness was adapted, without its registry/DPAPI probe.
No native original, signing identity, at-rest isolation, cross-process/restart,
setup, Master/Client or owner-acceptance conclusion follows.

The observed stock-JDK context cannot provide successful data-protection
Keychain storage through the unchanged production query. Before a success rerun,
prepare a genuinely authorized signed application/JVM host with the correct
Keychain entitlement and usable unlocked context. The exact executable identity
and profile/group must be verified; do not broaden groups or reinterpret denied
access as absence. This is a prerequisite gap in addition to the separate opaque
STORAGE/PEPPER and native-history composition work. No source defect in the
Keychain provider's successful-storage path is established by these denied calls.

The prepared selector is:

```text
:core:security:jvmTest --tests com.ukkera.pos.security.independent.mackeychain.MacKeychainSecureIdentityStoreNativeTest
```

A normal Gradle test worker is a separate executable context; signing only the
outer installer does not prove that worker has the required entitlement. Keep
these failures until a qualified native host can execute the unchanged checks.
Unsigned DMG startup remains separately valid bounded evidence; it never invoked
this storage contract and does not repair this failure.
