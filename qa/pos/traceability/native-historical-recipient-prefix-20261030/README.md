# Native historical recipient prefix — 30 October 2026

**#59 / #51 prerequisite; development incomplete, owner acceptance pending.**

Production application base: `22fc28efdef4e98ff8bac3e54f04b93b5330ee2b`.
The containing commit adds only instrumentation, frozen independent expectations
and verification records. No production code, wire format, schema or SDK changed.

## Actual source and review

The [instrumentation host](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/historicalrecipientv1/NativeHistoricalRecipientPrefixTest.kt)
and [observer](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/historicalrecipientv1/NativeHistoricalRecipientObserver.kt)
reuse genuine native allocation, original installation/ACK, security, catalog, stock,
cash and order services. The observer delegates the complete commerce registry,
including every command and current FOOD closure. Actual complete native startup
validation must finish before the Master becomes operational.

Focused source review accepted the current v2 wiring: original request/session/result
and cut binding; three actual scans with six primary CREATE null observations;
genuine late enrollment; Offer through the reopened current client; child refusal
followed by an owning query; old Offer refusal inside a new Offer callback; known
original replay; and actual owner retirement. Unknown work stays held and is never
reset or retried automatically. A namespace/request guard is not production
process-loss recovery.

## Independent expectations and limits

[Three supplemental v1 cases](../../freezes/historical-recipient-prefix/cases-v1.json)
were frozen before execution. [Case outcomes and missing obligations](TEST-MAP.csv)
are separate from the unchanged [original twelve cases](../../freezes/historical-recipient/cases-v1.json).
The native prefix is not BASE `REC-B / b.original / A7 / P4`; it requests initial
policy revision zero for a different query-only recipient.

- CREATE must remain known-absent before enrollment, after enrollment and after Offer.
- Later Offer targets the preexisting recipient, not the newly enrolled query-only
  account. The actor/login/P0 fields and repeated tuple are partially bound.
- Exact initial account revision remains **BLOCKED**: provisioning/lookup expose
  event ID only and the unchanged A fixture lacks the target-bound account-summary
  administration grant. No guessed revision, self-oracle or added grant is used.
- Borrowed/retained callbacks must not return null or a projection. The harness
  catches the observable broad argument-exception superclass, not a qualified
  exact refusal class/code. Offer callback-return-before-scan-close is unbound.
- Protected order equality is only partial READ_ONLY evidence. Complete business,
  stock/cash, work-index, native-history and security/session before/after census
  and diagnostic/secret assertions remain unbound.
- Normal close/reopen is not process termination/restart, actual admitted LAN RPC,
  Apple/Windows behavior or physical hardware acceptance.

All **three supplemental, twelve original and 29 reassignment whole cases remain
NOT_RUN**. Partial assertion execution, when reported, does not satisfy the missing
obligations or establish Feature completion or an owner-ready prototype.

## Verification

- Current v2 `:apps:android:assembleLocalTestingAndroidTest --offline --console=plain`:
  **exit 0 in 47 seconds**, with instrumentation Kotlin compilation genuinely executed.
  Earlier v1 assembly succeeded separately and is not evidence for the v2 source.
- Actual Android build-tools verified the application and current v2 test APK:
  valid matching single signer, isolated package identities, expected runner target,
  nondebuggable application and unchanged frozen native baseline fixture asset.
- The unchanged production application at `22fc28e` packaged successfully after
  a normal targeted correction of a D8 heap-exhaustion failure. This is an artifact
  result, not current setup/business/RPC behavior or a development-complete Feature.
- Native assertions: **NOT_RUN**. A corrected software-emulator launch reached adb
  and SystemServer, then suffered an OS permission-initialization watchdog restart
  and never completed boot within 600 seconds. No APK installation
  or application operation ran. [Actual runtime result](RUNTIME.md).

The containing commit retains the reviewed and compiled v2 test source. Private
signing inputs and a local build-heap override were not committed; no production
security or history restriction was bypassed.

Use [ordinary Android build/invocation instructions](../../../../docs/pos/BUILDING.md),
an isolated nondebuggable testing package and explicit supported protection profile.
The selected host requires `syntheticHistoricalRecipient=true` and
`keyProtection=OS_ISOLATED|SECURE_HARDWARE|STRONGBOX`. No protection fallback,
accepting verifier, reflected authority or fabricated native history is introduced.
Private signing material, synthetic credentials and raw logs remain local.
Manual acceptance is #61; central implementation and verification remain held.
