# Approval retirement and replacement checkpoint

Owners: [#52](https://github.com/ukkera/kmp-apps/issues/52),
[#13](https://github.com/ukkera/kmp-apps/issues/13),
[#51](https://github.com/ukkera/kmp-apps/issues/51).
Source: the commit containing this record, after `81097ac`.

## Integrated scope

- The Master records a separate immutable retirement event. The original issued
  approval is not rewritten; its existing issued/consumed format is preserved.
- Current requester authority and exact original business absence are checked at
  the serialized Master boundary. Retirement and consumption share that boundary.
- Fresh issuance requires every preceding approval for the operation to be
  permanently retired, unchanged and unconsumed. The supplied predecessor must
  identify the actual latest native-backed issuance, including after password work.
- Historical classification reads canonical capsule bytes bound to the native
  original intent, rather than trusting an editable SQL purpose or digest string.
  Missing/corrupt approval rows, tips, retirement evidence or lineage refuse.
- The shared encrypted client journal retains retirement uncertainty and all prior
  ceremonies. Replacement review, confirmation, approver authentication and business
  submission are explicit separate actions. Sixteen previous ceremonies and the
  current ceremony are retained without eviction.
- Shared controller/dialog handling fences stale callbacks and clears owned secrets.
  Native history purpose 18 is additive; no Room schema, table or trigger changed.

Separate source reviews identified missing predecessor enforcement, unbound
historical-purpose classification and a wrong intermediate chunk-digest comparison.
The inspected corrections resolve those source defects. Client/test-wiring review
also completed. Source review is not native or production acceptance.

## Automated verification

**136 focused JVM methods passed**, with zero failures, errors or skips: 27 new
ASR methods and 109 unchanged selected regressions. Affected Android production
compilation passed, including the actual local-testing application.

The first queue passed 23 security and 66 database methods, then stopped at test
compilation: two expected nonnull-ID lists did not infer the observed nullable-ID
list type. Explicit nullable list types preserve the same values/assertions. The
focused gateway/controller continuation then passed all 35 selected methods.
No frozen expectation or production behavior was changed to resolve that error.

Commands from `apps/pos`, with JDK 21:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.ApprovalTest' \
  --tests 'com.ukkera.pos.security.independent.approvalprovenancev1.*' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.ApprovalRetirementRepresentationTest' \
  --tests 'com.ukkera.pos.database.ApprovalHistory*Test' \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest'
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.approvalsafereplacement.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.arrivalapprovalclient.*' \
  :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.approvalsafereplacement.*' \
  --tests 'com.ukkera.pos.app.independent.arrivalapprovalclient.*'
```

The first command's passing tasks preceded the downstream compilation failure;
the second is the successful targeted continuation, not a rerun of those 89 tests.
An extra package-pattern filter in the initial queue selected no final-declaration
methods. The correct class selector subsequently passed all 12 methods:

```sh
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.ApprovalFinalBindingTest'
./gradlew :core:security:compileAndroidMain \
  :adapters:app-gateway:compileAndroidMain :ui:app:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin
```

The initial Android queue stopped because the Gradle garbage collector was
thrashing. Its completed security/database compilation was not called a whole
app pass. The targeted gateway/UI/app continuation succeeded. No application
behavior or security check was changed to resolve that build-tool failure.

The final security continuation also passed 35 separate serial representation
methods; [their result and limits](../local-serial-native-prerequisite-20261101/README.md)
are not counted as ASR methods. Only test comments/mappings and result documentation
changed after these runs; production code, test inputs and assertions did not.

The focused selectors cover the new eight-method retirement representation suite,
ten encrypted client-journal/gateway methods and nine shared-controller methods,
plus unchanged approval/history/arrival-client regressions. The database suite
uses inert event/evidence data; the client suite uses actual encrypted files and
reopen with controlled endpoint data; the controller suite uses controlled display
data. None supplies genuine Master/native authority or authentic business commits.

Frozen expectations:
[ASR v1](../../designs/approval-safe-replacement/README.md) and its unchanged
[arrival-client dependency](../../designs/arrival-approval-workflow/README.md).
Bindings and precise assertion limits are documented beside their tests.

## Remaining development and acceptance

- **Cross-session replacement is not implemented.** Retirement/recovery may use a
  fresh authorized session, but replacement with changed original session attribution
  refuses. A distinct immutable business-origin binding is needed; revoked historical
  credentials must never become current authority.
- After a durable retirement handoff, negative/nonterminal replies stay lookup-only.
  If retirement never commits, no conclusive nonretirement/retry-release contract
  currently resolves that hold. It must not be inferred from absence.
- Genuine current native/Master issuance, permanent fencing, consume/retire races,
  original business effects, restart and protected RPC integration remain unfinished
  under [#59](https://github.com/ukkera/kmp-apps/issues/59). Recovery-epoch history
  remains unsupported; existing same-epoch restrictions are not relaxed.
- All 16 whole ASR cases and 123 complete variants remain **NOT_RUN/UNBOUND**.
  Bounded method results cannot promote those cases to PASS.
- Deferred runtime/device tests remain [#63](https://github.com/ukkera/kmp-apps/issues/63);
  owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61).

No Feature closure, owner-ready APK or complete local-system claim. Central
implementation and verification remain held.
