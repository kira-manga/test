# Received retirement no-admission — bounded verification

Owners: [#13](https://github.com/ukkera/kmp-apps/issues/13),
[#52](https://github.com/ukkera/kmp-apps/issues/52) and
[#21](https://github.com/ukkera/kmp-apps/issues/21).
This commit builds on `4985d3b`; the evidence below applies to its production source,
not a full local-system acceptance result. Verification ran on 1–2 November 2026.

## Implemented and reviewed

- An explicit retirement stores a fresh invocation and monotone sequence before
  one direct dispatch. Only a response from the same live invocation, matching the
  entire saved original, can persist a received no-admission completion.
- Only actual prequeue refusal produces this result. Admitted work, generic
  failures, cancellation, lost replies and lookup absence remain uncertain.
- The shared gateway, journal and UI offer a separate explicit retirement retry
  after durable completion; they do not submit business, reissue or replace an
  approval. Retirement start clears the matching cached submit hint.
- Earlier same-approval completed attempts are append-only. Retries, terminal
  observations, replacement archives and journal reopening preserve them. Empty
  optional serialized defaults retain older representations without inventing an
  invocation or completion.

Source and test-wiring review accepted the scoped changes. Review resolved the
cached-submit presentation defect and the missing same-approval completion history.
Test-wiring corrections retain exact prior approval metadata, assert actual
post-return lookups and compare reconstructed request fields rather than object
identity. Controller wiring awaits actual work completion across encrypted storage I/O,
rather than treating scheduler advancement as persistence completion. These
corrections do not change frozen expectations.
This does not qualify remote transport, native grants or business acceptance.

## Actual automated results

| Verification | Actual result | Coverage boundary |
|---|---|---|
| Affected JVM and Android production compilation, including the local-testing Android app | PASS | Compilation only; no APK installation or launch. |
| New core representation/API-default tests | 6 passed; 0 failures/errors/skips | Exact binding, immutable inputs and conservative legacy/default behavior. |
| New endpoint scheduling tests | 6 passed; 0 failures/errors/skips | Actual queue/stop/cancellation over file-backed current Room, with refusal-only services and no native grant or business mutation. |
| Shared UI regressions | 17 passed; 0 failures/errors/skips | Nine ASR and eight arrival-controller methods on the final shared production source; controlled UI data, not Master/native authority. |
| New arrival gateway/journal tests | 10 passed; 0 failures/errors/skips | Real encrypted original PDF storage, durable prehandoff reopen, same-approval history, exact/copy/mismatch negatives, cancellation, stale completion CAS and conservative known-no-commit write cuts; controlled endpoint observations. |
| New shared controller-over-gateway tests | 4 passed; 0 failures/errors/skips | Explicit retry, passive reopen, stale submit hints, current-client refusal and post-durable lifecycle/other-entry delivery fences over the real gateway/journal. No native authority. |
| Existing gateway/journal regressions | 18 passed; 0 failures/errors/skips | Ten ASR and eight arrival-client methods; controlled endpoint observations and real encrypted journal storage. |

**Total: 61 distinct methods passed — 26 new and 35 regressions; zero failures,
errors or skips.** XML suite counts are 6 +6 core, 9 +8 shared UI, and
10 +4 new gateway/controller +10 +8 gateway regressions.

The initial core harness compilation failed because a refusal stub omitted the
required session revision. That signature was corrected without altering assertions;
the corrected run above passed. The first gateway test compilation also failed
before execution on ambiguous route/selection imports and nullable expected-history
list typing; those harness-only defects were corrected. A source-wiring review
also corrected the legacy full-queue expectation to its existing generic `Busy` response, not no-admission.
An earlier production/regression run was deliberately stopped before tests to fix
history loss; it has no passing result.

## Commands

From the POS Gradle root, using JDK 21:

```sh
./gradlew :ui:app:compileKotlinJvm :adapters:app-gateway:compileKotlinJvm \
  :adapters:app-gateway:compileAndroidMain :apps:android:compileLocalTestingKotlin
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.approvalretirementnoadmission.*'
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.approvalsafereplacement.*' \
  --tests 'com.ukkera.pos.app.independent.arrivalapprovalclient.*'
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.approvalretirementnoadmission.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.approvalsafereplacement.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.arrivalapprovalclient.*'
```

## Frozen specifications and remaining gaps

- [Generic ARNA v1](../../designs/approval-retirement-no-admission/README.md):
  manual-discount business/journal integration remains UNBOUND. The core methods
  cover only identified inert binding and refusal-only scheduling slices.
- [Arrival v1](../../designs/arrival-retirement-no-admission/README.md) remains
  unchanged and UNBOUND for its text-media fixture. The separate
  [arrival v2 correction](../../designs/arrival-retirement-no-admission-v2/rationale.md)
  supplies distinct genuine synthetic PDF originals for the same 24-/12-unit
  observations; it changes neither the eight case expectations nor their native
  authenticity requirements.
- A disabled controller tap during an active held retirement performs no lookup.
  That held-tap lookup subcase remains unsupported/unbound, not passed as a no-op.
  Post-return unresolved gateway requests can separately route authorized lookup.
- This is once-dispatched direct response ownership, not global attempt-ID
  deduplication. A refused duplicate cannot fence an earlier accepted delivery.
  Remote adapters must not manufacture an accepting result from decoded coordinates.
- Lost-negative recovery still needs genuine durable terminal disposition and a
  late-execution fence. Native issuance/consumption/retirement/business/current
  authority/race/restart and protected remote integration remain unverified in #59.
- The legacy authorization fixture still enters the schema-6-only `buildMasterRoom`
  path while current owned startup requires schema 7 and genuine native custody.
  JVM original-custody/exact-driver/startup composition is missing (#56/#51/#59);
  changing a schema number or injecting accepting authority is not a valid repair.
  The preserved 49 pre-assertion failures were not rerun or reclassified.
- No complete original ARNA/ARRNA/ASR/AAW case, Feature/Epic closure, owner-ready APK,
  device pass or local-product completion is claimed. Device campaign #63 and owner
  acceptance #61 remain separate. Central implementation and verification are held.

## Updated upstream dependency

[P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) is closed;
[#534](https://github.com/p2pKit/P2pKit/pull/534) merged the exact physical-session
APIs. [#535](https://github.com/p2pKit/P2pKit/pull/535) prepares rc9 but explicitly
keeps the latest published version at rc8 until remote publication is verified.
POS consumes rc8. This corrects the source-blocker status; it is not POS rc9
compatibility, native composition, callback/close or RPC acceptance evidence.
