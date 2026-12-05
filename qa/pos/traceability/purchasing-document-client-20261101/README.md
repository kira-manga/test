# Purchasing documentary client integration — 1 November 2026

Owning work: [#52](https://github.com/ukkera/kmp-apps/issues/52),
[#21](https://github.com/ukkera/kmp-apps/issues/21),
[#51](https://github.com/ukkera/kmp-apps/issues/51).
This checkpoint builds on `8de8294`; the source and tests are in this commit.

## Connected production path

- Shared entry imports an exact original, saves it into encrypted actor/device-owned
  client custody, lists retained sources, and explicitly transfers/resumes saved
  Begin/slot/Complete requests to the actual endpoint.
- Reviewed attachment completion retry preserves the closed stale refusal and
  original source. It requires fresh matching lookup and current attach permission;
  saves a distinct completion before archiving its predecessor; and recovers only
  the immediate retained child after local reply loss. Sending remains separate.
  Reviewed actual revision R is valid after a refused submitted R+1: local numeric
  ordering cannot replace the Master's current CAS decision.
- Protected original download reconstructs and verifies every slot and the whole
  original before output, and rechecks current authoritative read/export access
  after reconstruction and destination selection.
- Android injects actual SAF file descriptors and Activity-result launchers. Export
  success requires confirmed close and complete bounded readback equality. Failed
  cleanup is latched and rechecked at later destination admission/use.
- Documentary drafts/selected bytes are entry-private; lifecycle/session/entry
  changes destroy input and fence late callbacks. They are not saved-state or
  attachment continuation. Documentary capture grants no stock, invoice, payment
  or arrival evidence qualification.

## Source review

Separate source reviews accepted the assigned shared source/transfer/download,
gateway/custody, UI and Android native adapter boundaries. Review resolved
failed-output cleanup and post-picker admission gaps before compilation. The
reviewed retry preserves exact original refusal, lookup agreement, durable
child-before-predecessor archive, immediate-child-only replay and separate send.
Source acceptance does not establish native/runtime acceptance.

## Executed verification

JDK 21, JVM host tests; Android production compilation, not installed execution.

```text
:adapters:app-gateway:compileKotlinJvm
:adapters:app-gateway:compileAndroidMain
:ui:app:compileAndroidMain
:apps:android:compileLocalTestingKotlin
```

The first compilation found an invalid cross-module nullable smart cast in the
attachment retry mapper. The explicit null check fixed it; the same affected
production compilation then succeeded. No failed test result is reclassified.

```text
:adapters:app-gateway:jvmTest
--tests com.ukkera.pos.app.gateway.independent.documentaryclientv2.*
--tests *CatalogReleaseFrozenEncryptedIntentSlicesTest*
--tests *ReturnRightsClientRecoveryCodecJournalTest*
--tests *sessionterminalv1*

:ui:app:jvmTest
--tests com.ukkera.pos.app.independent.documentaryclientv2.*
--tests *Navigation*
--tests *SessionTerminal*
--tests *LocalWorkflowControllerTest*
```

| Executed suite | Methods | Failures / errors / skips |
| --- | ---: | --- |
| Gateway documentary source / encrypted custody / transfer / retry / download | 32 (5 / 8 / 9 / 3 / 7) | 0 / 0 / 0 |
| Gateway catalog-release / return-rights journal / terminal regressions | 13 (4 / 5 / 4) | 0 / 0 / 0 |
| Shared documentary draft / controller-host slices | 21 (9 / 12) | 0 / 0 / 0 |
| Selected UI regressions: kitchen board / original recovery / receipt acknowledgment / terminal cleanup | 5 (1 / 1 / 2 / 1) | 0 / 0 / 0 |

**71 executed methods passed: 53 new bounded documentary methods and 18 selected
regressions.** Selectors describe the actual run; they do not imply execution of
an entire navigation, session, or business acceptance campaign.

The unchanged [DI2 v2 cases](../../freezes/purchasing-documentary-intake-v2/cases-v2.md)
and [fixtures](../../freezes/purchasing-documentary-intake-v2/fixtures-v2.json)
are wired without altered expected outcomes. Both resource copies are byte-identical.
Detailed slice bindings are in the gateway and UI test READMEs.

## Coverage limits and unfinished work

- Real encrypted JVM files/reopen are exercised with controlled custody keys and
  endpoint replies. This is not genuine Master/native owner/history/RPC acceptance.
  UI gateway/file/session seams are scripted, not native output or fresh Z ledgers.
- The fixed-901 DI2 retry slice executes encrypted journal append, gateway
  immediate-child save replay and separate transfer. The later additive PCR1
  binding exercises the fresh generated-identity save branch: six new bounded
  methods and three unchanged retry regressions passed, with zero failures/errors/
  skips. [Later results and exact limits](../approval-documentary-retry-20261101/README.md).
  These additional results do not change the earlier 71-method run or qualify
  complete Master/native/history/revocation acceptance.
- All complete DI2 cases and native/runtime variants remain NOT_RUN. Required
  genuine non-device production integration remains #59. No emulator/device run
  was attempted for this checkpoint. Deferred execution is #63; owner acceptance #61.
- Client custody currently retains four sources per employee on this device, at
  most 16 completion attempts per source, without purge. This is a real finite
  implementation limit, not full paging/duplicate/capacity campaign acceptance.
- SAF provider/lifecycle/native close/deletion/restart behavior is unexecuted.
  Home while external DocumentsUI is foreground is not reliably observable;
  provider calls can block until returning; the cleanup latch is process-local.
- Genuine Desktop/iOS document/native ownership composition remains #56/#57.
- #52 still lacks complete qualified action/product/requester/approver/document/
  media/purpose/retention matching. Arrival policy/attachment authority stays
  unavailable; no captured document or unqualified policy silently grants rights.

No #52/#21 closure, owner-ready APK, whole local completion, owner acceptance or
production-readiness claim. Central implementation and verification remain held.
