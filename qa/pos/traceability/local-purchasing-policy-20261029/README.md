# Original purchasing-policy retention

**29 October 2026 — reviewed and compiled prerequisite; receiving remains incomplete.**
Scope: [#52](https://github.com/ukkera/kmp-apps/issues/52),
[#21](https://github.com/ukkera/kmp-apps/issues/21) and
[#51](https://github.com/ukkera/kmp-apps/issues/51).
[Exact sources and results](EVIDENCE.json).

## Integrated boundary

- The existing original native company owner exposes its authenticated, issued
  purchasing-policy envelopes. Prepared/signing-intent records do not grant trust;
  no new issuer, root, accepting verifier or central service is introduced.
- Shared services retain the complete canonical envelope and an active pointer
  through the actual master transaction, with current employee authorization,
  original operation identity, result/effects/audit/outbox and exact history joins.
  Activation and reads are registered in the commerce registry. Android supplies
  trust from the same original owner before opening Room/history.
- This profile explicitly returns **UNQUALIFIED_SELECTORS**. It does not activate
  operational receiving rights, change employee grants, accept documents, receive
  stock, recognize an invoice or pay a supplier. Missing native trust refuses.
- The native structural policy cross-check is shared in `commonMain`; native keys,
  authenticated ledger acquisition and lifetime custody remain platform adapters.

Separate source review found and resolved cancellation incorrectly retiring shared
policy trust. Ordinary caller cancellation now propagates without revoking another
operation's authority. Actual outside-slot native failure uses existing whole-owner
denial before trust retirement. No blocking source finding remained in the bounded
change; cancellation and concurrent retirement were **not runtime-tested**.

## Verification

| Check | Actual result |
|---|---|
| `:adapters:catalog-store:compileKotlinJvm` | Executed successfully |
| `:apps:android:compileLocalTestingKotlin` | Executed successfully |
| Before/after compilation source snapshots | Matched |
| Unit, native persistence, RPC, retry/restart and race tests for this increment | NOT_RUN |
| Apple compilation/native integration and installed-device checks | NOT_RUN |

After compilation, one trailing empty line was removed from the extracted Android
helper file; all preceding Kotlin bytes are identical. The exact compiled and
integrated hashes are recorded separately. No redundant build or new behavioral
result is inferred from that formatting correction. External dependency/toolchain
bytes were not comprehensively fingerprinted.

The [independent purchasing specification](../../designs/local-purchasing-policy-v1/README.md)
contains **28 UNFROZEN / NOT_RUN candidates**, not executed tests. It requires
qualified provisioning/delivery fixtures and stable activation, enforcement,
result and recovery contracts. None is a complete test of this narrower retention
profile. No synthetic accepting trust or reduced pass variant was substituted.

## Remaining development

- Genuine product-revision qualification, documentary intake/matching and positive
  arrival/inspection/cost-pending flows; UI/delivery and operational policy use.
- Complete release catch-up: activation currently requires the first or immediate
  predecessor. An expired missed predecessor can block progress; skip/history-only
  admission semantics remain unresolved, not silently invented.
- Native reopening of persisted policy-unavailable/stale/duplicate rejections.
  The new history producer supports committed legacy activation originals only.
  Unsupported histories retain a hold rather than being accepted without proof.
- Genuine JVM/Apple native policy custody and required production persistence/RPC
  fixtures, independent test binding/freeze and behavioral execution.

No Feature is Development Complete and no owner-ready build is established by this
increment. Owner acceptance remains separate in #61. Central implementation and
verification remain held.
