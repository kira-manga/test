# Android installer staged authentication — 4 November 2026

Scope: #55/#51. Android platform parent: #39. Source: the commit containing this record, following
report RPC `d34beb782efe4bf20074dfd95ca2d6543bed263d`.

## Integrated implementation

Original installer issuance now uses three sequential ordinary native admissions:

1. Retain and read back the failed-attempt reservation before derivation.
2. Perform the existing real PBKDF2/native HMAC using independently owned scratch.
3. Freshly authenticate the retained reservation/account, complete authentication,
   sign and retain the same original grant, and perform existing authenticated readback.

No approval or password is delivered between stages. Only admitted derivation
copies the password; owned inputs clear before delivery. Exact original action,
bootstrap identity, account/credential/delegation revision and boot remain checked.
Atomic one-use preparation transfer and synchronized scratch prevent substitution.
Abandonment does not erase retained failed-attempt penalties or reservations.
Retained recovery returns the already committed historical grant, not replacement
authority. Existing signing/readback, 600,000-round derivation, 30-second native
budgets and 300-second original action expiry remain unchanged; no stage renews
that original expiry or rearms a running operation.

These changes remain Android-native custody/key/lifecycle work. Shared security
and issuance policy are not duplicated into a new platform-specific business layer.

## Review and verification

Source review covered admitted task factories, ownership/erasure, one-use transfer,
fresh account/action verification, penalties, unchanged expiry and final signing/
readback. Host harness review preserved primary failures if worker cleanup fails.

Affected security Android and Android application Kotlin compilation passed.
**16 Android host methods passed**, zero failures/errors/skips: eight new installer
scratch methods and eight unchanged founding-transfer regressions. The coordinated
report/platform batch completed successfully, followed by the corrected focused
report run; these results do not measure native execution.

```sh
./gradlew :core:security:testAndroidHostTest \
  --tests '*installerattempttransferv1.*' --tests '*foundingtransferv1.*' \
  :adapters:app-gateway:compileAndroidMain :apps:android:compileLocalTestingKotlin \
  :apps:desktop:compileKotlin
```

The host selection and compilation tasks ran within the single coordinated batch
recorded in [report RPC verification](../report-rpc-workflow-20261104/README.md);
this is not a second independent execution.

[Eight supporting host methods](../../../../apps/pos/core/security/src/androidHostTest/kotlin/com/ukkera/pos/security/independent/installerattempttransferv1/AndroidLocalInstallerAttemptTransferV1HostTest.kt)
wire unchanged [IAT v1 fixtures and schedules](../../designs/installer-attempt-transfer/README.md).
They inspect actual owned-array references, caller-copy independence, erasure,
terminal refusal and five latch-controlled schedules without sleeps. The tested
scratch helper is unchanged production code; it is not a native reservation,
derived credential, approval or grant. Invalid-admission transient-copy counts
are unobservable here; the schedules are not exhaustive interleaving coverage.
Frozen full-group ledgers remain NOT RUN rather than claiming complete acceptance.

## Remaining qualification

Actual native reservation/KDF/HMAC/signing/persistence, admission and close races,
measured budget fit, restart and retained-grant recovery (IAT-N001–N005) remain
unverified. No historical founding-crash cause or repair is claimed by host tests
or compilation. #55/#51 remain open for their wider unfinished platform/setup scope
and unresolved founding behavior. Device execution is #63; owner acceptance is
#61, neither passed. No emulator retries or new APK are part of this checkpoint.
Central implementation and verification remain held.
