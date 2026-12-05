# Stored authentication service reopen — 11 November 2026

Status: **two corrected supporting methods passed**, zero failures, errors or skips,
at clean `b0565610`; `BUILD SUCCESSFUL in 1m 53s`. The first selection at clean
`65323d0a` ran 19 methods: **17 existing passes and two new executor failures**.
Both failures are preserved. These are **19 distinct methods with passing latest
outcomes across two source runs**, not a single 19-method passing execution.
[Exact attempts, commands, report hashes and retained observations](results.json).

## Requirement boundary

The unchanged [remote employee authentication v1 REMP-R10](../../designs/remote-employee-authentication/cases.md)
and [local authentication persistence contract](../../contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md)
require retained protection across reopening, no old-credential revival, refusal
of same-boot rollback and no elapsed-time credit on a new boot. The existing
[frozen delay schedule](../../designs/remote-employee-authentication/fixtures.json)
supplies the controlled policy, failure times and exact delays. The
[pre-execution binding](preexecution-binding.json) retains input/source hashes.
This is execution wiring of those observables, not a new independent design or
full qualification of REMP-R10.

The fixture now separates grouped-service construction from initial provisioning.
Initial startup still performs the same synthetic trust/device/account ceremony.
`reopenStoredService` is available only after confirmed actual service close; it
opens a new Room/service instance on the retained schema-7 file and authority,
without calling the seed, admission, account-provisioning or initial-login paths.
The provisioning ceremony remains closed. Synthetic keys remain in the same JVM.
Old synthetic peers retire; new connection identities and a new synthetic issuer
observation belong to the new service. These are not native registration proofs.
Existing fixture configuration and assertions remain unchanged by default.

## Executed observables

`rempR10_retainedDelayAuditAndOldBearersAcrossServiceReopen`:

- Completes the six frozen real wrong-password attempts through the actual grouped
  authentication service and JVM password verifier, leaving an 8000-ms hold in
  both protected throttle dimensions.
- Confirms close and reopens the same file. Fresh protected reads preserve account,
  policy, credential configuration, admission, session/issuance metadata and hashes,
  audit IDs and both retained buckets. No provisioning reset occurs.
- Refuses B's previously issued access/refresh credentials on both its old
  synthetic connection ID and a fresh connection. B had a working, unexpired
  session before close; retained records do not become current bearer authority.
- Refuses A before the retained deadline without another verifier call. A valid
  password at the frozen equality boundary succeeds; active failure counts and
  delay clear, current-session reading succeeds and previous audit IDs remain.

`rempR10_rollbackAndNewBootCannotCreditRetainedDelay`:

- Builds the same retained hold through real failed verification, then closes and
  reopens with a controlled same-boot observation one millisecond earlier.
  Authentication is non-accepting, no verifier call occurs and protection is not
  reset or shortened.
- Closes and reopens again with a fresh synthetic boot coordinate at elapsed zero.
  The first denied attempt retains the full 8000-ms hold; it receives no credit
  from the previous boot. A correct password is denied at 7999 ms without another
  verifier call and succeeds at 8000 ms. Protected audit IDs remain present.

Both methods compare business tables before and after; no business mutation is
performed. Retained journals show **two confirmed service closes** for the first
method and **three** for the second. The fixture databases, journals, XML and
reports remain local; published hashes identify them without uploading databases,
keys or raw logs. Ephemeral synthetic key bytes are not an OS restart fixture.

## Initial failures and executor correction

The initial run passed the five TCP methods and twelve existing stored-service,
retirement and observation-race methods. Both new methods failed:

1. A denied retry preserved both holds/counters but advanced internal row revisions
   from 12 to 13. The executor had also required byte-for-byte state-object equality
   after that retry. REMP-R10 does not prohibit recording a denied observation.
2. The unproven rollback observation returned `Unavailable`; the executor had
   required the literal application `Denied` variant. REMP-R10 requires refusal,
   not that particular response variant for an unproven clock.

The [correction binding](executor-correction-binding.json) preserves the failed
source/report/log hashes and both executor versions. It replaces only these extra
mapping assumptions: bucket key, failures, clock, delay and attempt remain exactly
checked while storage revision may advance; rollback must be non-accepting, with
no verifier call and protection retained. Later eligible success is still required.
No frozen expected value, production source, stored format or native budget changed.
The two methods then passed on the focused rerun. No independent new review is
claimed, and the earlier failures have not been reclassified as passes.

From `apps/pos`, JDK 21 and the configured Android toolchain, the initial selection was:

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationReopenFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.AuthV1StoredServiceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationClientRetirementFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationObservationRaceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' \
  --console=plain
```

The corrected rerun selected only the two changed methods:

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationReopenFrozenSlicesTest' --console=plain
```

The initial five TCP methods require disposable Linux network namespaces/veth and
explicit opt-in. The two new methods use actual local Room/service reopen, not TCP.
Non-failing compiler warnings and Gradle deprecations remain.

## Remaining scope

This does not execute an OS-process restart, real reboot, wall-clock jump, crash or
power-loss schedule. Storage/pepper keys, provisioning, issuer/boot observations
and peer registrations remain synthetic. Actual native history ownership, production
RPC ingress/registry/Host/Client, installed app lifecycle and native key custody
remain unqualified or unfinished. Revoked/expired/archived bearers and unresolved
exchange-intent variants beyond the old-issuer checks above remain unverified.
No complete REMP-R10, platform, Epic or owner acceptance claim is made.

#49/#50/#59 and Epic #3 remain open. Central is held. The auxiliary repository stays
PUBLIC. Original financial/renewal unknowns and the unsplit native 30,000-ms budget
remain unchanged. No Actions, package, native runtime campaign or deployment ran.
