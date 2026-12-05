# Original Master SDK identity and new-device namespace

Scope: [#49](https://github.com/ukkera/kmp-apps/issues/49), with #48/#16;
3 November 2026, on top of `24f3bffcb9fa38f5a8f7f38600e4b30ac82d9cdb`.
The commit containing this record identifies the reviewed implementation.

## Integrated code and source review

- Shared `LocalMasterSdkOriginalV1` retains the complete original native allocation,
  application, acquisition identifier, four SDK transport values and exact name.
- The fresh Android initial-companion producer captures its actual unstarted
  official P2pKit before C1 approval, after durable binding/origin intentions.
  History record revision 6 requires this immutable original; revisions 2–5
  remain readable and cannot be backfilled or upgraded into revision 6.
- Current Master original reads use the serialized native/Room loan. HostClients
  qualification requires its actual branch namespace. Typed Host reconstruction
  compares the original transport values and name; neither read activates RPC.
- The common new-device editor derives the branch AppId. Shared direct calls and
  Android acquisition/signing/admission independently refuse incompatible new
  effects. Historical identity/document DATA stays unchanged and readable.
- Bounded source review accepted the finalized Master/namespace changes after
  correcting a missing shared Master-preparation check before intent retention.

This is a fresh native association, **not evidence of fresh SDK-key birth**.
Complete protected official identity storage may be reused; storage reset,
mismatched replacement and security-policy downgrade are not authorized.

## Confirmed automated results

The selected security JVM task completed **56 methods**, with zero failures,
errors or skips, for the saved Master and namespace sources:

| Suite | Methods | Coverage limit |
|---|---:|---|
| `LocalMasterOriginalDataSupportingSlicesTest` | 7 | Branch/default-name/canonical UUID helpers; empty and zero-filled malformed/oversized input rejection. |
| `RpcFactorySdkOriginalDataSupportingTest` | 7 | Existing Client original/name DATA regressions. |
| `RpcFactoryIdentityDataSlicesTest` | 5 | Existing four-field DATA comparisons. |
| `NativeSdkAssociationV1CodecBufferSlicesTest` | 7 | Existing Client codec/buffer regressions. |
| `NativeSdkAssociationV1DataSlicesTest` | 19 | Existing Client association DATA regressions. |
| `CatalogOriginalPublicationMembershipPortableSlicesTest` | 11 | Existing candidate/legacy membership codec regressions. |

Selection: `:core:security:jvmTest --tests '*LocalMasterOriginalDataSupportingSlicesTest*'
--tests '*RpcFactorySdkOriginalDataSupportingTest*'
--tests '*RpcFactoryIdentityDataSlicesTest*'
--tests '*NativeSdkAssociationV1CodecBufferSlicesTest*'
--tests '*NativeSdkAssociationV1DataSlicesTest*'
--tests '*CatalogOriginalPublicationMembershipPortableSlicesTest*'`.

An aggregate compilation invocation stopped because the Gradle daemon reported
garbage-collector thrashing, after the security selection completed. That failed
invocation is not recorded as a successful build. The focused retry of `:adapters:app-gateway:compileKotlinJvm` and
`:adapters:app-gateway:compileAndroidMain` completed **BUILD SUCCESSFUL**.
Affected security/database/local-RPC JVM and Android tasks completed in the
aggregate invocation; gateway dependencies and the changed shared UI compiled
in the successful retry. This is module compilation, not an APK/runtime result.
The focused gateway invocation also completed **BUILD SUCCESSFUL**:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*NewDeviceBranchNamespaceSupportingTest*' \
  --tests '*FreshDevicePairingWorkflowControlledTest*' \
  --tests '*LocalFreshDevicePairingIntentBoundaryTest*' --console=plain
```

JUnit XML reports **37 methods, zero failures/errors/skips**: seven new
namespace supporting methods, 23 existing controlled pairing lifecycle methods
and seven existing intent-journal boundary methods. The new methods check fixed
namespace derivation, invalid/direct-call refusal, review without effects and
exact controlled pending-intent recovery/refusal. They do not render the editor
or exercise actual native authority.

The positive lifecycle carrier now uses the exact namespace formula for its
unchanged frozen scope; capabilities/names/assertions remain unchanged. The
separate `NewDeviceBranchNamespaceV1Carrier` records this input composition.
The formerly arbitrary AppId is retained for historical journal/read/refusal
coverage. These new-carrier outcomes do not relabel previous results.
Bounded gateway harness review accepted the frozen inputs/assertions and
controlled entry observations, with no concrete wiring/oracle defect found.
Preparation-guard isolation, completed historical/follow-on/Master/native variants
and rendered editor behavior remain verification gaps.

Earlier, before namespace edits, affected common/Android compilation and 38
existing identity/codec methods passed. Those earlier results do not verify the
later namespace changes.

## Frozen expectations and verification gaps

- [Master original v1 and DATA supplement](../../designs/master-original-identity/README.md):
  12 original whole cases and 10 DATA whole cases remain **NOT RUN**.
- [New-device namespace v1](../../designs/new-device-branch-namespace/README.md):
  six whole cases remain **NOT RUN**. Supporting variants do not pass whole cases.
- The seven new security methods do not verify a valid Master-original round trip,
  its exact four-field/name matching, defensive copies or revision-6 transitions.
  Existing candidate codec tests are not genuine legacy native/golden evidence.
- Native signatures, custody, force/readback, actual close, persistence, admission,
  LAN/RPC, races and process restart have not been executed for this change.

Remaining implementation: retained operational Master hosting/handoff, qualified
Client SelectedHosts/original Master pin, approved operational LAN, application
activation and protected remote business ingress/disclosure (#49/#50). Genuine
non-device schema-7/native persistence/admission/RPC/restart needs #56 → #59;
those are development requirements, not deferred manual checks.

Device campaign #63 and owner acceptance #61 remain separate and unpassed.
No Feature closure, refreshed APK, installed-runtime pass or production-readiness
claim. Central implementation and verification remain held.
