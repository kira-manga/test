# Kitchen station routing-input verification

For #30, #42 and #59. Production source base: `4f1f0c9f029ef8f26d0bcddaf3f7858cec92b777`; the exact tested source/configuration input digest and individual source pins are in [EVIDENCE.json](EVIDENCE.json).

## Actual result

**Eight selected JVM methods passed**, with zero failures, errors or skips. Source, configuration and frozen expectations remained unchanged throughout execution. Separate sealed harness review and lead review accepted the input/assertion bindings before execution. No Android/full-application build was repeated for this commonTest-only increment.

| Frozen input family | Executed bounded assertions | Mapped unit subrows |
|---|---|---:|
| KRT-P01 | Exact station request keys/UTF-8 bytes; malformed raw requests through the real registered normalizer; invalid DomainId construction | 17 |
| KRT-P02 | Exact Boolean values and invalid-response refusal without fallback | 11 |
| KRT-P03 | Distinct existing FOOD profiles, operation IDs and decoded whole-portion fields/revisions | 5 |
| KRT-P04 | Actual permission constructor target bounds, defaults and input variants | 13 |
| KRT-P05 | Existing queryDigest syntax and independently specified identity relations | 13 |

[Assertion bindings](ASSERTION-BINDINGS.json) retain all 59 subrows, their unchanged frozen fixture references, assertions and limits. The [release freeze](../../freezes/kitchen-station-routing-inputs-v1/FREEZE.json) selected only P01–P05 before wiring/execution. Its retained candidate documents still say NOT_FROZEN/NOT_RUN; those immutable annotations are not updated execution records. This record supplies the new bounded outcomes, without accepting the broader candidate.

## Unverified scope

- Raw normalization throws or returns bytes; this run does not observe the outer `INVALID_INPUT` result channel, protected profile/default-branch effects or current Master authorization.
- FOOD codecs and frozen task-tuple input alignment do not observe a displayed task, canonical durable saved body, original actor, staging/retry history or real stock effects.
- Permission construction and query digests are not device admission, current eligibility, activated-policy authority or revocation enforcement.
- S01–S03, B01, I01 and I02 remain unaccepted, unwired and NOT_RUN. Genuine Master/native-history/SQLite/admitted-RPC, restart and installed-platform workflows remain NOT_RUN.
- **Zero complete original acceptance scenarios or Features are accepted by this increment.** Owner/manual acceptance is separate; central implementation and verification remain held.

The earlier [station-access correction evidence](../kitchen-station-access-20261029/README.md) remains source-specific. Its 13-method result is not added to these eight as a full-case or product completion count.
