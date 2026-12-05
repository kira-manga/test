# Pending finalization diagnostic on source99 — 11 November 2026

One diagnostic-only [run42965755534](https://github.com/kira-manga/test/actions/runs/42965755534)
used application source `99e8ba9e74b41406871d398193aaeaac1adac71d`, the exact retained
source51 executor3213c7a0, and auxiliary snapshot991dfadd. The APK pair, assertions
and original unsplit shared30,000-ms native work budget are unchanged. The
auxiliary repository remains public. [Dispatch](native-dispatch.json),
[actual outcome](android-native-results.json),
[bounded managed analysis](managed-analysis.json).

**FAILED: one started, zero completed methods.** Successful native capture became
a durable original, the same-ID import result was recovered without replacement
dispatch, protected C1/C2 economics matched and financial application returned
`RECORDED`. Finalization remained `DISPATCH_PENDING` before signal9. Its outcome,
final native close and cold reopens are unobserved; no cleanup entries were
recorded. Preserve these known originals/application and unresolved finalization
identities, plus every earlier unknown original. No exit cause, rollback or
controlled speedup is established.

The fixed synthetic pending-finalization record triggered one five-second ART
managed-stack sample at10,000µs intervals on exact PID4265. It retained305,241 bytes,
SHA256 `8845740ab6522905e6b5dc65f86404f750fd0f9aac6fc5566cccfa1474a3e5fd`:
10,326 records, zero reconstructed stack mismatches. Observation was read-only;
private request/result bytes were not retained by the sampler. This is diagnostic
managed-stack evidence, not native instruction coverage or a performance benchmark.

Selected **overlapping inclusive** worker CPU observations:

| Managed method | µs |
| --- | ---: |
| Native retail import `verifyExisting` | 3,902,682 |
| Financial `NormalizedPaymentTraversal.requireOne` | 3,853,456 |
| `LocalStockRepository.requireRelationalProducer` | 3,765,979 |
| `StockReadProducerProof.inspectComplete` | 3,735,736 |
| `PaymentStreamedSources.qualify` | 2,020,659 |
| `LocalStockPaymentObservations.requireOriginalStock` | 1,745,320 |

Do not sum inclusive times: these stacks overlap. The sample observes original
verification while finalization is pending; it does not establish that the
finalization handler has started. It supports inspecting repeated immutable stock
root proofs within one financial graph node. It does not qualify a candidate fix,
whole COS-001, native platform composition, independent source review or owner
acceptance. The original failed run and exact inputs remain retained.
