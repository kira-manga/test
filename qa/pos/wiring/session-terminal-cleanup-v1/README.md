# Terminal session cleanup v1 — focused JVM wiring

**Status: bounded methods PASS.** Six UI-runtime and four client-gateway methods
passed on the production revision recorded in
[terminal-cleanup results](../../traceability/session-terminal-cleanup-20261101/README.md).
Every complete frozen STC case and its required variants remains **NOT_RUN**.
Passing these methods would establish only the bounded slices below, not a
whole-case PASS, development closure or owner acceptance.

## Frozen authority

The unchanged actions, assertions and expected outcomes come from
`qa/pos/freezes/session-terminal-cleanup-v1/{README.md,cases.md,fixtures.json}`,
**FROZEN v1, 1 November 2026**. The fixture file retains its original
`1.0-candidate` authoring label; the harness does not rewrite it or create a
replacement fixture packet. Both test packages read the frozen files directly
from the checkout and require the frozen README marker.

## Executable bindings and limits

- UI methods use the real runtime, navigator, Koin root and entry scopes,
  ViewModels, private draft holders and workflow controllers. Session replies,
  private query replies and saved-operation display metadata are controlled
  samples. No employee provisioning, Master authorization or business execution
  is synthesized as an integration result.
- Entry disposal is driven through production `closeResources`. A separate
  disposable ViewModel-store owner drops its reference before attempting clear;
  failed disposal is followed by exact entry cleanup through the real registered
  root after that owner is gone. This binds the ownership-removal schedule, not
  mounted Nav3/Compose disposal or rendered-frame observation. Ordinary root
  store teardown is attempted; a failed clear is not called completed release.
- Gateway methods reuse real JVM encrypted file-backed credential and intent
  journals. After gateway retirement and worker joining, they close the original
  readers and reopen new production readers. Immutable, secret-free credential
  identity/phase/revision observations are compared. These are real client
  journal IO observations, not durable Master-session, SQLite-ledger or actual
  authoritative-issuance verification.
- The gateway client returns controlled authentication/current-session samples
  and explicit protected-business refusals. Its logout reply is unavailable.
  Neither the gateway samples nor the controlled UI replacement establish
  genuine B authentication, confirmed Master revocation or current B grants.
- Required cleanup faults are synthetic negative callbacks attached normally
  to real lifetime holders. Gateway wiring uses read-only JVM reflection into
  the real `EndpointSession` fields `physicalSession` and `physicalEpoch`.
  No production field is replaced and no positive native capability is created.
- Overlap schedules use latch barriers and owned synchronous denial callers.
  Bounded waits are harness safeguards, not business deadlines or proof of
  completed cleanup/native closure. UI mutation remains on its test dispatcher.
- The original F-STC-RETAIL payment body and physical evidence are absent from
  the gateway's empty intent journal. UI pending-operation DTOs contain only
  controlled display metadata. Neither is evidence of original payment,
  refund, food or unresolved-operation preservation. Zero newly dispatched
  mutation calls is not a zero-delta Master-ledger assertion.

## Method-to-case slices

UI selector:
`com.ukkera.pos.app.independent.sessionterminalv1.TerminalUiFrozenSlicesTest`
(`:ui:app:jvmTest`). Each bounded method below is **PASS**; complete cases remain **NOT_RUN**.

| Method | Frozen cases | Bounded observation |
| --- | --- | --- |
| `stcS12_failedNegativeHolderStillClearsBothPrivateEntriesAndDeniesSuccessor` | S12 | Failed negative callback does not skip later callbacks or two real private entry/root cleanups; retired local UI access and controlled successor delivery remain denied. |
| `stcS05S12S14S15_droppedEntryOwnerFailureStillClearsOtherHoldersAndRetriesExactEntry` | S05, S12, S14, S15 | External entry owner drops its store before failed disposal. An Error is observable; all four draft-holder cleanups and root-scope close are attempted. Terminal/root retries reach the exact retained failed entry after the original owner is gone, then release its failed callback only when that synthetic fault resolves. |
| `stcS12S15_terminalNavigationErrorHidesPrivateRootAndNeverInvokesPlatformExit` | S12, S15 | Exit-workspace and close-host Error variants clear private presentation, fence the old token and do not invoke the platform-exit callback. |
| `stcS03S08_latePrivateReplyAndOldCallbacksCannotChangeControlledReplacementGuard` | S03, S08 | Held old private reply and stale controller/navigation callbacks cannot alter a controlled replacement's state or critical guard. |
| `stcS05_oldEntryDisposalCannotRemoveFreshCriticalGuardOrReplayItsAction` | S05 | Delayed production disposal closes the removed entry scope; old guard removal/callbacks cannot remove the fresh critical guard or replay an action. The controlled human session stays current. |
| `stcS11S13S14S15_shutdownRetainsFailedExactHolderAndRetriesItWithoutLateRevival` | S11, S13, S14, S15 | Failed shutdown retains and retries the same negative callback; held private reply cannot revive presentation. Resolving that same synthetic fault permits cleanup, not reopening of the closed runtime. |

Gateway selector:
`com.ukkera.pos.app.gateway.independent.sessionterminalv1.TerminalGatewayFrozenSlicesTest`
(`:adapters:app-gateway:jvmTest`). Each bounded method below is **PASS**; complete cases remain **NOT_RUN**.

| Method | Frozen cases | Bounded observation |
| --- | --- | --- |
| `stcS12_failedEpochDenialStillAttemptsLaterExactHoldersAndRetainsCredentials` | S12 | Nested epoch failure does not skip later epoch/session callbacks. Old adapters dispatch no protected calls; blocked successor request creates no client-authentication change. Original controlled credential rows survive encrypted-reader reopening. |
| `stcS13S14S15_gatewayShutdownRetriesTheSameErrorHolderAndRetainsReopenedCredentials` | S13, S14, S15 | Shutdown Error does not skip safe callbacks; unrelated success cannot erase the error. Repeated close retries the exact target; explicit synthetic-fault resolution and reopening preserve client credential rows without reopening the closed gateway. |
| `stcS04S11_overlappingSuccessfulDenialKeepsSuccessorBlockedUntilTheLastDrainReturns` | S04, S11 | One synchronous close succeeds while the first denial is held. Old capabilities and successor delivery stay denied with no client-authentication change until all controlled drains complete. Later client availability is not successor authentication or native authority. |
| `stcS04S11S13_lateFailureRetainsExactCustodyAfterAnOverlappingSuccessfulClose` | S04, S11, S13 | First denial fails after another caller succeeds and removes the active attachment. Successor delivery remains denied; subsequent gateway shutdown still invokes the exact retained callback. Reopened controlled credential rows remain unchanged. |

These are **L1/white-box slices**, with the separately identified real encrypted
client-journal IO. The S14 mappings cover exact-holder retry/resolution only,
not its fresh, genuinely authenticated B successor or native-release assertions.

## Still unbound

All full-case obligations remain unchanged: actual provisioned Master
authentication and current grants; revocation/rotation/attempt persistence;
genuine protected same-device/RPC behavior and independent healthy-client
service continuity; original retail/refund/food operation identity, physical
evidence, ledgers, outboxes and recovery; UI subscription/wait/media release,
scoped caches, rendered private-frame and installed privacy surfaces; native
provider closure, exclusive ownership/fencing, Master stop/transfer and platform
hosting behavior. Stress counts and all platform/network/language variants are
also unrun. STC-D01–D09 require their own actual installed-platform observations.
Central implementation and verification remain held.

Any later execution record must identify the tested revision, frozen version,
actual method/variant, outcome and residual obligations. Failures and partial
assertions must remain visible; a narrower green method cannot replace or weaken
the complete frozen expectation.
