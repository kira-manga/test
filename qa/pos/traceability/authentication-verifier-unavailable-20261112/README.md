# Verifier unavailability through Room and TCP — 12 November 2026

Status: **21 methods / 6 suites passed, zero failures, errors or skips**, at clean
source `91089d1a`; `BUILD SUCCESSFUL in 3m 15s`. This is one new supporting
REMP-R03 method and twenty existing authentication methods, executed in one source
run. [Exact command, revision, method inventory and report/log hashes](results.json).
No new independent design or review is claimed.

## Frozen behavior and executor boundary

The unchanged [remote-authentication cases](../../designs/remote-employee-authentication/cases.md)
and [fixtures](../../designs/remote-employee-authentication/fixtures.json) define
REMP-R03's unavailable-verifier refusal, protection of existing records and delay
of at least the initial policy value. Existing REMP-R04 and the
[persistence behavior contract](../../contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md)
define retained protection, pre-deadline refusal, eligibility and valid-match
reset. [Pre-execution binding](preexecution-binding.json) retains those inputs,
auth-v1 inputs and executor hashes. No independent frozen file, production source,
public wire format or storage schema was changed.

Only the existing **synthetic pepper port** gains a negative availability control.
Protected storage remains available. When unavailable, that port returns
`PepperMacResult.Unavailable(KEY_UNAVAILABLE)` without a tag. Its normal path still
uses the existing real JCA HMAC key; restoring it never installs a replacement tag,
credential, Match result or accepting verifier. All defaults remain available for
existing scenarios. The control is under `jvmTest` and is not a production API.

The actual `JvmLocalPasswordHasher`/shared verifier runs its real PBKDF2 before
observing the unavailable HMAC port. Instrumentation counts and observes the real
delegated result unchanged. The production authentication codec, grouped Room
service and official P2pKit `0.8.0-rc12` strict `OrganizationLan` TCP run in separate
disposable JVM network namespaces. Native-admission mapping, provisioning, ephemeral
JCA keys and monotonic observations remain synthetic.

## What the new method checks

`rempR03_unavailablePepperCannotMatchOrResetProtectionOverTcpAndRoom`:

- Supplies account A's actual valid fixture password through the admitted TCP
  Client while only its synthetic pepper port is unavailable. The delegated
  verifier reports `PasswordFailure.KEY_UNAVAILABLE`; the public service returns
  `LocalAuthenticationResult.Unavailable`, with no credentials or session issuance.
- Fresh protected Room reads show both provisioned throttle dimensions settled
  without an active attempt. Their failure counters stay at the baseline: an
  unavailable verifier is not counted as a wrong password. Each retained delay is
  **at least** the frozen initial delay. No exact unavailable-provider penalty is
  invented; the executor reads the actual retained delay before advancing time.
- Checks no target session/issuance, retained credential presence/revision and
  current policy, unchanged unrelated B/M account facts, retained historical audit
  and the existing business-table preservation baseline.
- Restores the same synthetic HMAC port without changing Room protection. A valid
  password retry at the same instant remains `THROTTLED` with no verifier call.
  Another retry one millisecond before the retained deadline also remains blocked.
- Advances the controlled clock to the observed retained deadline. The real
  verifier now matches, the service issues exactly one active A session, both
  dimensions clear their delay, CURRENT resolves the issued identity/policy and
  historical audit remains retained. No synthetic Match or credential is supplied.

Five stage-labelled protected snapshots and one actual confirmed grouped-close
record are retained for this scenario. All **seven** TCP fixtures independently
recorded `REAL_GROUPED_SERVICE_CLOSED`; their observation/database hashes are in
`results.json`. Raw logs, databases, operational paths and machine configuration
remain local. Ephemeral JCA keys make that ciphertext unsuitable as a reusable
native-restart fixture.

The other twenty methods cover the existing login/current/logout, refresh,
same-physical renewal binding, explicit move, wrong-device refresh, complete
wrong-password/device-switch schedule, service close/reopen and controlled
client/administration retirement/output-race slices. They retain their original
assertions. Passing these methods does not qualify every semantic of their parent
frozen cases.

## Reproduction

Use JDK 21 and the configured POS toolchain. The TCP executor requires Linux
network-namespace/veth permissions and explicit disposable-execution opt-in; without
that opt-in it skips. This run used the ordinary shared build gate. Run from
`apps/pos`:

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationReopenFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.AuthV1StoredServiceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationClientRetirementFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationObservationRaceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' \
  --console=plain
```

The execution source was committed and clean before the run. Relevant raw results
and fixtures were retained locally before publication of this bounded report.
No failure occurred in this increment's execution. Older failed runs retain their
own original evidence and source boundaries.

## Remaining scope

This is supporting REMP-R03/R04 execution, **not full case or native qualification**.
Missing/corrupt/unreadable account, throttle and admission variants, all disabled/
reset/revocation races, actual provider/key lifetime failure, genuine commit
ambiguity and end-to-end duplicate issuance/approval behavior are not established.
Credential presence/revision is observed; this slice does not independently compare
all credential payload bytes. Business-table state is the existing controlled
baseline, not a populated financial/custody campaign.

Production native ingress/registry/original Host and Client owners, client journal
adoption, OS process crash/reboot, installed platform behavior and owner acceptance
remain unverified or unfinished. Desktop/Apple original/history/runtime and exact
STORAGE/PEPPER providers, financial capacity and remaining employee/permission
workflows remain development work. Test-port availability control supplies none
of those missing capabilities. They are not relabelled deferred device testing.

#13/#49/#50/#59 and Epic #3 stay OPEN. Central remains held; original unknown
financial/native outcomes and the unsplit 30,000-ms budget remain preserved. The
auxiliary repository stays PUBLIC. No Actions, native package/installed execution
or new subagents were used for this increment.
