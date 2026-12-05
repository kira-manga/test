# Official RPC physical-session binding — 2 November 2026

Scope: #48/#49/#50. This increment does not complete production remote serving
or establish an owner-ready POS build.

## Implemented and reviewed

- Matching official P2pKit core/LAN/RPC **0.8.0-rc10** replaces rc8. Maven
  Central serves their POMs and target metadata; no POS-maintained SDK fork.
- Common `LocalRpcIdentityBinding` captures the actual SDK authentication
  context and delegates exact-capability/native POS admission to
  `LocalRpcPhysicalPeerProvenance`. SDK provenance alone never admits a device.
- Physical authentication, authorization and handler checks retain the exact
  original capability. Original and actual operation/destination contexts must
  match that same instance; equal fingerprints/generations do not adopt it.
- Retirement destroys the retained bearer, revokes the original SDK application
  session and awaits closure of that exact physical lifetime. Failed/incomplete
  cleanup stays observable and cannot revive the login or retarget a successor.
  Caller cancellation does not interrupt owned cleanup.
- Review corrected legacy scoped-callback compatibility when rc10 supplies new
  physical metadata, and added `@Throws(Exception::class)` for expected physical
  cleanup errors crossing Kotlin/Native's Swift boundary. Disconnect/currentness
  checks after suspension and disposable-secret cleanup were reviewed.

[Production source](../../../../apps/pos/adapters/local-rpc/src/commonMain/kotlin/com/ukkera/pos/rpc/LocalRpcIdentityBinding.kt) ·
[Observable contract](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md) ·
[Frozen v1 cases](../../designs/local-rpc-physical-session/cases.md) ·
[Narrow v1.1 unit-data clarification](../../designs/local-rpc-physical-session/UNIT-DATA-CLARIFICATION-v1.1.md).

## Verification

The full focused JVM selection passed **36 distinct methods: 19 unchanged
identity regressions and 17 new physical-session slices**, with zero
failures/errors/skips. Review then removed an unsupported cancelled-caller timing
assertion and an inert label comparison: pending owned cleanup remains verified
through the independent observer, while caller-label mutation is explicitly
unbound. The final affected **17-method selection passed**, with zero
failures/errors/skips.
Separate source and test-wiring reviews found no remaining blocking defect
within these bounded slices. The unchanged identity source and production binding retain the earlier compatible
19-method result; no other module's previous results are attributed to this source.

The first new-test run had **34 PASS / 2 FAIL**. Both failures came from the
synthetic retained-close exception being copied by JVM coroutine diagnostic
stack-trace recovery, breaking exact source-cause identity in fixture cleanup.
A dedicated synthetic exception opts out of that copying via public
`CopyableThrowable.createCopy() = null`. Exact-cause, original-target,
Incomplete/Closed and cancellation assertions remain; no global coroutine flag,
production change or frozen expected result was used to make the retry pass.
The failed run's log and XML are retained separately from the later successful run.

Common metadata and Android production-module compilation also passed on the
same production source, including the expected-error export correction. Later
changes were confined to JVM test wiring and documentation, so those compilation
results remain compatible. Common metadata is not an Apple binary/framework test.

```sh
./gradlew :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.identityv1.*' \
  --tests 'com.ukkera.pos.rpc.independent.physicalsession.*' --console=plain
./gradlew :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.physicalsession.*' --console=plain
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileAndroidMain --console=plain
```

These are **bounded JVM adapter/SDK-wrapper checks with synthetic capability,
close, principal and currentness inputs**, not actual authenticated callbacks,
native admission/closure, Master authority or business integration. The
[test mapping](../../../../apps/pos/adapters/local-rpc/src/jvmTest/kotlin/com/ukkera/pos/rpc/independent/physicalsession/README.md)
lists exact assertions and unbound surfaces. Actual methods/outcomes are in
[method-results.json](method-results.json). The source committed with this record
is the verified increment over `9f32f6232530d9cd098b36c7230b4a7e955ee3f3`.

## Remaining requirements

The official [physical-session API](https://github.com/p2pKit/P2pKit/blob/c22762af6c9a62728528d49ccca1fa4b28089712/docs/rpc/physical-session-provenance.md)
resolves closed upstream #531's supported-capability gap, not POS qualification.
Native provenance/admission, protected procedure registration, actual host/client
and lifecycle composition, selected profile equivalence, current Master resource
and commit/disclosure ordering, persistence/replay/restart and required non-device
production integration remain #48/#49/#50/#59.

Genuine public JVM host/client execution needs distinct approved network
contexts: official `OrganizationLan` rejects same-host private-address hairpin
and loopback connections. A controlled capability fixture is not a workaround
or genuine callback/LAN/native result. Common metadata compilation is not an
Apple native binary, linked framework or runtime test.

All complete physical-session cases and deeper native/Master/RPC obligations
remain NOT_RUN. Deferred installed/device execution belongs in #63; owner
acceptance remains #61. Central implementation and verification remain held.
