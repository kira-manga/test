# Shared arrival approval client — 1 November 2026

Scope: [#52](https://github.com/ukkera/kmp-apps/issues/52),
[#21](https://github.com/ukkera/kmp-apps/issues/21),
[#13](https://github.com/ukkera/kmp-apps/issues/13) and
[#51](https://github.com/ukkera/kmp-apps/issues/51).
Baseline: `2520a5f`. The commit containing this record includes the tested changes.

## Implementation and source review

- Shared non-Direct Record/Qualify/Reject/Dispatch selections can stage an original
  command for approval. The actual endpoint must provide the approval capability;
  an unrelated endpoint cannot be substituted.
- The shared controller reviews the saved operation, complete rule selectors and
  original coordinates, then requires explicit confirmation and the approver's
  own authentication. Requester/session/drawer attribution is not replaced.
- Android/JVM encrypted client journals retain the Master preview, confirmed
  digest and original approval ID before issuance. Unknown issuance remains
  lookup-only, including an observed `NotRecorded`. A known no-issuance refusal
  may return to confirmation only after a matching fresh preview, using the same ID.
- Issued receipt coordinates cannot change; observed consumption is monotonic.
  Original business-result lookup precedes approval reconciliation. The base
  unapproved command cannot execute; approval issuance never submits the business
  operation automatically.
- Navigation, attachment replacement, session lifecycle and parent-work gates
  fence stale presentation callbacks. Caller and queued-job password copies are
  cleared; UI/controller bounds match the gateway's 4–1024-character range.
  Immutable UI strings and OS/IME buffers are not promised erased.
- Complete rule metadata is projected without truncation. Legacy nullable fields
  remain omitted, retaining old serialization/input-identity behavior.

Bounded source review accepted the UI/controller after parent-gate corrections;
gateway, journal transitions, native persistence and test wiring were subsequently
reviewed. No remaining concrete defect was found within that reviewed increment.
This is not native authority or complete business integration evidence.

## Automated verification

**91 focused JVM methods passed; zero failures, errors or skips.**

| Module | New client methods | Selected regressions | Total |
|---|---:|---:|---:|
| ui/app | 8 controller/lifecycle | 0 | 8 |
| app-gateway | 8 gateway/encrypted-journal | 10 identity/session | 18 |
| inventory-store | 0 | 32 direct-arrival | 32 |
| catalog-store | 0 | 33 route/documentary/direct-arrival | 33 |

The single invocation completed successfully in 4m01s, from the POS Gradle root
with JDK 21. No failed invocation or retry occurred. Frozen expectations were
unchanged.

```sh
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.arrivalapprovalclient.*' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.arrivalapprovalclient.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.unpricedarrivaldirectv2.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionterminalv1.*' \
  :adapters:inventory-store:jvmTest \
  --tests 'com.ukkera.pos.inventory.store.independent.unpricedarrivaldirectv2.*' \
  :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.arrivalapproval.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.unpricedarrivaldirectv2.*'
```

Affected Android production compilation **passed** in 3m13s:

```sh
./gradlew :adapters:app-gateway:compileAndroidMain \
  :ui:app:compileAndroidMain :apps:android:compileLocalTestingKotlin
```

This includes the actual local-testing app composition. No APK packaging,
installation, startup, enrollment or business runtime pass is claimed.

## Evidence boundaries and remaining work

The new tests use the actual shared controller/gateway and real AES-GCM durable
JVM client storage/reopen. Master current-source/read/absence observations, client
preview/receipt/result values and native owner/key observations are controlled
data. No restricted Master preview/receipt is manufactured. The tests do not
prove genuine positive Master issuance/consumption, native history, business
commit/CAS, revocation races, process restart, protected RPC or financial effects.

- All seven complete [AAW cases](../../designs/arrival-approval-workflow/cases.md)
  and eight [OH cases](../../designs/action-approval-original-history/cases.md)
  remain **NOT_RUN / UNBOUND**, including the genuine positive workflow.
- Already-issued expired/revoked approval replacement still requires conclusive
  Master retirement/current disposition. Historical lookup alone cannot justify
  replacing the approval ID; no workaround is added.
- Genuine serial-registration originals, required positive non-device integration
  [#59](https://github.com/ukkera/kmp-apps/issues/59), native composition #56/#57
  and the Android company-founding crash/durable outcome remain incomplete.
- Official [P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) blocks dependent
  protected remote RPC only; no POS-maintained library fork is introduced.
- Device campaign #63 and owner acceptance #61 remain separate and unpassed.
  No Feature/Epic closure, owner-ready APK or full local completion is claimed.
  Central implementation and verification remain held.
