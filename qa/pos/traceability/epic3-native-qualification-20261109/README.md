# Epic 3 native qualification — 9 November 2026

Epic #3 remains open. Compilation, controlled policy tests, native execution,
package startup, production composition and owner acceptance are separate claims.
Central work remains held. No original security gate or historical wire/schema
format is relaxed by this campaign.

## Latest native refresh — 10 November 2026

[Exact source-bound refresh](../native-build-refresh-20261110/README.md):
`5b6cefe7`, desktop run `42756458982` passes all three package/startup jobs;
iOS run `42756459264` passes **464 simulator methods**, exact-PID iPhone startup
and unsigned Release archive. Updated artifact IDs/checksums are in the
[installation handoff](../../../../docs/pos/INSTALL-AND-TEST.md). All 139 downloaded
manifest entries verify. Earlier rows below retain their original exact source.
The separate Android original-read diagnostic for `5b6cefe7` still completed no
method; it remains [failed evidence](../android-original-ack-acquisition-20261109/immutable-source-native-results.json).

## Source-bound integrated evidence

| Check | Source / input | Actual result |
| --- | --- | --- |
| Final full security JVM suite | `1ccf7955`, includes Windows namespace monitor production fix | **433 methods: 423 passed, 10 Windows-native cases explicitly skipped on Linux**; zero failures/errors. Windows execution is separate; skips are not native passes |
| Approved iOS policy | `2a86af91`, `2a94561b` (independently frozen IOSID-01–17) | **17 controlled JVM methods passed**; [independent review](../ios-identity-policy-review-20261109/README.md) identifies partial frozen semantics; no full native/custody qualification |
| Sales store JVM | `ea411f75`; sales production source unchanged since `27917704` | **585 tests, 75 suites, zero failures/errors/skips**; includes eight catalogue successor methods over a controlled native port and a genuine JVM POSIX naming/reopen slice |
| Gateway + local RPC JVM | `f71044b8` | **1,291 + 208 = 1,499 methods**, zero failures/errors/skips |
| Protected-storage outcome correction | `4bbf4ec5` | **50/50 passed**: issuance 18, persistent throttle 32; independent successor classification, unchanged state/rollback assertions |
| Historical v4 migration fixtures | `a6b032b2` | **28/28 passed**, after retired-opener fixture repair; no production adoption/migration added |
| Final full database JVM suite | `1ccf7955` | **1,061 tests, 95 suites, zero failures/errors/skips**; real TCP namespace fixture enabled; [fixture corrections and XML bindings](../database-historical-fixture-wiring-20261109/README.md) |
| Focused historical/current fixture correction | `1ccf7955` | **20/20 passed**; unchanged historical v4 expectations on the real v4 target, separately seeded controlled schema-7 kernel |
| Full database historical checkpoint | `a3480b80`, relevant test source | **1,061 methods / 2 failures**: unsupported legacy-to-owned fixture open and retired public-opener fixture. This remains a failed historical run; subsequent fixture corrections have their own results |
| Official rc12 bridge over in-memory transport | `d45c2f3e` | **29/29** focused DR-A09/acceptance/FOOD methods; real official SDK, explicitly test-only transport/association inputs |
| Official rc12 over real TCP | `1576c6de` | **1/1 passed** in two JVMs and two Linux network namespaces, unchanged strict OrganizationLan; [exact scope](../dra09-two-endpoint-tcp-20261109/README.md). No POS bridge/native custody/enrollment acceptance inferred |
| Exact PR77 Apple compilation | `6fcd4e80` | **Four required Apple tasks passed**, 87 tasks executed on macOS ARM64/Xcode 26.6; [source binding](../pr77-exact-apple-compilation-20261109/README.md). Remaining startup branches are unqualified |
| Android native I/O | Unchanged signed app/test pair below | **9/9 executions**, N18/N19/N20 once on each API 24/35/37, [run 42679197914](https://github.com/kira-manga/test/actions/runs/42679197914) |
| Android original-key slices | Same signed pair; harness `4bc278ae` | **6/6 selector executions** across API 24/35/37, including process absence then existing-only invocation; **SOFTWARE / OS_ISOLATED**, [exact limits](../android-original-key-slices-20261109/README.md) |
| Android original ACK acquisition | Retained predecessors and provider-IV correction `6e00be27` | Earlier acquisition failed with `STATE_UNCERTAIN`; corrected acquisition returned, then the single-selector successor failed during Room open before ACK; [failure records and exact scope](../android-original-ack-acquisition-20261109/README.md). Original ACK read/reopen is not qualified |
| Android current app startup | App `afc7f369` | API 37 install/launch/PID smoke passed, [run 42679806853](https://github.com/kira-manga/test/actions/runs/42679806853) |
| Windows ordinary-account SDK identity store | `9e63887c`, native logon into a fresh nonadministrator profile | **10/10, zero failures/errors/skips**; genuine HKCU/DPAPI, matching unchanged OS-known owner and production DACL checks; [source-bound execution](../windows-standard-profile-native-20261109/README.md). No original/history or STORAGE/PEPPER key-provider qualification |
| Windows x64 MSI refresh | `35441670` | Packaging, extraction/architecture and packaged startup smoke **passed**, [run 42689314277](https://github.com/kira-manga/test/actions/runs/42689314277). Includes DPAPI envelope/namespace serialization fixes; startup alone does not qualify those fixes |
| macOS ARM64/x64 DMGs | `f71044b8` | Both packages, mount/content/architecture checks and packaged startup smoke **passed**, [run 42679207040](https://github.com/kira-manga/test/actions/runs/42679207040) |
| Apple simulator and optimized device archive | `038c115e`, snapshot `e260f21a` | **464 native simulator methods passed**: types 52, security 337, pricing 75; Swift/Xcode simulator app, exact-PID smoke and unsigned Release device archive **passed**, [run 42680343828](https://github.com/kira-manga/test/actions/runs/42680343828) |
| Apple device-only Debug archive | `e8cedcf5`, snapshot `4764259c` | Unsigned Debug archive **passed**, [run 42688767829](https://github.com/kira-manga/test/actions/runs/42688767829); simulator and Kotlin tests intentionally not repeated |

The Apple simulator launch returned PID **68874**; the retained process census
contains that exact PID after the startup interval. Native security includes one
passing `IosSimulatorNativeBoundaryV1Test` negative slice: no accepted identity or
native signing evidence on that simulator. The conditional classifier assertion
and separate positive device/custody obligations retain their limits in the
[iOS review addendum](../ios-identity-policy-review-20261109/README.md).

The Release, Debug and refreshed Windows artifact manifests were downloaded and
all **88, 20 and 15** listed files respectively matched their recorded byte sizes
and SHA-256 values. Build success does not turn unsigned archives into installable
physical-device applications.

Additional final native results:

- [iOS exact-group signing configuration](../ios-exact-keychain-signing-config-20261109/README.md):
  source `2f0605e0`, native Xcode resolves Debug/Release entitlements, unchanged
  bundle ID and iPhone/iPad families. Configuration only; no new build/signing
  or positive Keychain/identity execution.

- [macOS SDK Keychain diagnostic](../macos-sdk-keychain-native-20261109/README.md):
  source `414556d7`, nine methods per run, **one factory-open pass/eight failures**
  (`-34018`). Stock hosted JVM access was refused. This is supporting evidence
  with an explicit design-provenance limit, not native storage qualification.
  The denied context requires a genuinely entitled signed host before rerunning.

- [Windows SDK-store execution](../windows-dpapi-native-execution-20261109/README.md):
  run `42695387189`, source `65473f59`, **10/10 passed, zero skips**, against real
  HKCU/DPAPI. The disposable hosted administrative account required owner-only
  setup; the original owner and unchanged DACL were verified after restoration.
  No ordinary nonadministrator-profile, other-user ACL or cross-process claim.
- [iPad existing-artifact startup](../ipad-artifact-startup-20261109/README.md):
  run `42695966324`, harness `3e8bec5b`, exact simulator package from `038c115e`.
  On iOS 26.5 iPad Simulator, original PID `2662` survived five seconds and the
  entry screen rendered. No rebuild, interaction or full iPad-role qualification.

## Exact Android inputs

The application is nondebuggable `com.ukkera.pos.local.testing`, minSdk 24,
34,202,286 bytes. Application source is
`afc7f369c866f1e74581c683fdb7a336beb24e9e`; SHA-256:

```text
773aa6b0ee98475dfb8d32b579a1e2d3f352879f19f23cdd84142e40558891d7
```

Instrumentation source is `896c1c17bdf7d20f39003d5981cdf98515f85d03`,
5,034,308 bytes; SHA-256:

```text
f57c5ae141cf417711ce1af1ad9b27de7b37a8cc1fc94511ed2539ebb6f7f743
```

The retained public signer certificate SHA-256 is:

```text
54f974f83a806bd08dfebd647615e31c3c11866ba9f81a78774aee544dc9e08f
```

The workflow checked source, both sizes/hashes, signer agreement across schemes,
and actual emulator SDK before installing. Artifacts retain both APKs, the pair
manifest and native/crash logs. No financial/enrollment qualification is inferred.

## Retained failures and corrections

- Security `ebfe6a13`: 423 methods, 26 frozen-packet inventory failures. `fb96988e`
  restores exact historical bytes and moves current P1 approval to its separate
  successor. The unchanged assertions then pass; the failed run stays failed.
- Database runs with 53, seven and two failures remain historical. Outcome
  classification and historical fixture corrections are source-specific, not
  retroactive passes or permission to adopt owned history from legacy files.
- Desktop `42674230113` built/smoked the MSI but failed artifact finalization;
  `afc7f369` repaired the summary and later Windows packaging passes.
- macOS `42677165202` rejected leading-zero `0.1.0`. `63f28bf7` selects macOS
  package version `1.0.0`; corrected ARM64/x64 jobs pass. Windows stays `0.1.0`.
- Android `42677655890` failed signature-report parsing before instrumentation.
  `63f28bf7` accepts actual build-tools 37 scheme labels while requiring one
  signer and exact certificate agreement. Nine subsequent native I/O passes are
  from the corrected harness, with no oracle relaxation.
- Apple `42674222745` had 463 simulator passes and a simulator app, but optimized
  device linking exhausted heap. `d5d4b294` / `038c115e` adjust the isolated Release
  linker resources and stop the disposable simulator first. The later **successful**
  Release job above closes that build failure. Debug is an additional test archive.
- Windows native-store runs have separately preserved profile initialization,
  known-folder redirection, owner/DACL setup and PowerShell argument-parsing
  failures. None is a passing native-store result. The owner-only executor uses
  the actual hosted account/known folder, retains production ownership/DACL
  guards, restores the original directory owner and verifies unchanged DACL.
  It does not claim ordinary nonadministrator-profile or other-user ACL coverage.

## Remaining production and acceptance scope

The complete desktop/iOS native original/history owner and setup/Master/Client
composition remain production work. Required opaque persistent storage AES/HMAC
custody primitives are not supplied by the currently qualified native profiles;
raw-key export, wrapped-byte stand-ins and accepting defaults are prohibited.
Windows strict durable report-name publication remains refused. Financial
SQLite/journal/audit/outbox capacity reservation remains unresolved. The physical
catalogue successor is finite (128 generations × 128 immutable slots), with 128
active ownership slots; it is not unlimited lifetime capacity.

These are production dependencies, not merely owner/device testing gaps. Physical
Apple signing/provisioning, positive installed identity/custody, full pairing and
native POS bridge/application TCP workflows, peripherals, crash/power-loss and
owner acceptance also remain open. The bounded two-namespace TCP result above
must not be represented as complete genuine installed LAN acceptance.

## Obtainable packages

| Package | Artifact | Bytes | SHA-256 |
| --- | --- | --- | --- |
| Windows x64 MSI, refreshed | [13707405198](https://github.com/kira-manga/test/actions/runs/42689314277/artifacts/13707405198) | 86,569,756 | `f1e1793cd716194346e925e94a6274645a072204a08e564b21f461a78f24fe47` |
| macOS ARM64 DMG | [13701379955](https://github.com/kira-manga/test/actions/runs/42679207040/artifacts/13701379955) | 96,365,594 | `009d9041a8f552b2e385085e3cf87280adb3d29803c17fc67029b0f623293b75` |
| macOS x64 DMG | [13703125856](https://github.com/kira-manga/test/actions/runs/42679207040/artifacts/13703125856) | 98,097,259 | `63594d0d77e2f2308a2ded21e34a002ba853ce04aca26e570e7f5f9648122d13` |
| iOS ARM64 Simulator app ZIP | [13706096880](https://github.com/kira-manga/test/actions/runs/42680343828/artifacts/13706096880) | 25,615,381 | `512c42221b66fdbe9e005ad5aed0784a576a6add9a7d0abf828dfe30285a9504` |
| iOS unsigned Release archive ZIP | Same Apple artifact | 27,538,448 | `22302c427c1d61dd7843b23bd97464066d89cdafab4faef56c81228acae392e8` |
| iOS unsigned Debug archive ZIP | [13706303743](https://github.com/kira-manga/test/actions/runs/42688767829/artifacts/13706303743) | 30,555,030 | `51fae2442b336fcf40359845291f185b642994c1b462e70e5e776906811c0619` |

The earlier Windows artifact `13700134143` remains preserved historical evidence;
it predates the Windows store fixes and is superseded for new installation.
Hosted artifacts expire after 14 days. Packages/manifests are retained in the
ignored local testing-build directory, never committed. The auxiliary repository
was restored **private** on 9 November 2026. A separate repository GET verified
`private: true` and `visibility: private`; repository access is required for
artifact downloads. The original repository visibility was not changed.

Use [installation and the manual checklist](../../../../docs/pos/INSTALL-AND-TEST.md)
for the exact tested builds and honest bootstrap limits. The
[packaging runbook](../../../../docs/pos/NATIVE-PACKAGING-HANDOFF.md) retains build
commands and signing boundaries. No merge, Epic completion or owner acceptance
is established by this record.
