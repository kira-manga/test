# Stock administration authority composition — 10 November 2026

## Demonstrated defect and production correction

[Predecessor native run42848054092](https://github.com/kira-manga/test/actions/runs/42848054092)
started one method and completed none. It retained `LocalStockRejected` at the
exact-instance check in `LocalStockRepository.receivingAuthority`, reached by
`currentReceivingInputs` / `StockAdminHandler.propose` during opening-stock.
[Preserved outcome and exact inputs](../android-opening-stock-native-boundary-20261110/native-results.json).
No opening-stock reply or rollback was established. That original stays unresolved.

Production registry installed `stockAuthority` on the repository while passing
`configuration` to `LocalStockHandlers`, which also owns relational administration.
Source `5f1fc29f` passes the same already-installed bridge to both. Its legacy reads
still delegate to the same configuration owner. Current/retained source checks,
exact-instance enforcement, permissions, original request/result identities,
mandatory unknown-outcome exclusion and actual-close requirements are unchanged.
No provider, accepting default, format, schema or authority is introduced.

## Executed checks and exact package

At clean `5f1fc29f6b8a591e1b0a922c2c7ca3cfb08f0f28`, the existing catalogue and
inventory regression passed: **72 suites, 581 tests, zero failures/errors/skips**.
Both iOS catalogue klib targets compiled. [Command/result and XML hashes](check-results.json).
This does not execute Apple runtime or original custody.

Clean signed production packaging and fatal lint passed (**372 tasks, 38 executed,
two from cache**). Matching signed executor compilation passed (**263 tasks, 23
executed, two from cache**). [Exact compilation/package checks](package-check-results.json),
[application metadata](package-metadata.json), [executor metadata](executor-metadata.json)
and [pair hashes/sizes/signer](apk-pair.json). Executor bytes are unchanged from the
predecessor; no test input, assertion, fixture, expected outcome or pass gate changed.

Application SHA-256: `b7f08d090addae99c7401046a3da2563e62f0cb05b3ed4d076987a17ca2a8d61`.
Executor SHA-256: `b1af41c090088ab11ebfb40c898ecb8e132a55f9d2dcb464170beef8e9988e0a`.

## Bounded native successor

Auxiliary `f49db55e3fb0f171684b2ed81e4de46b8804714b` contains the exact source
and both verified APKs. One changed-source [cold AOT successor42851886175](https://github.com/kira-manga/test/actions/runs/42851886175)
was dispatched on API35 x86_64: **failed, one started / zero completed/passed**. It uses a fresh disposable synthetic
fixture. The original shared **30,000-ms** native work budget remains unchanged,
without renewal, extension or splitting. Passed lifecycle segments were not rerun.
No replacement/retry of the predecessor's unresolved original is authorized.

No native workflow pass, independent review, full financial/LAN/platform/Epic or
owner acceptance is claimed. A further failure must retain its actual evidence;
there will be no unchanged rerun.


## Actual native result

Both downloaded APKs match the recorded source-bound pair. The successor returned
recorded replies for opening-stock, custodian/drawer setup, drawer open, order
creation and collection-begin. The unchanged executor also completed its frozen
C0 protected-economics check. This supports the authority composition correction
on that actual path; it does not establish the whole native method.

The next failure is `LocalStockRejected` in `verifyLine`, during retained stock
validation after the recorded Begin. The signed SKU has domain catalogue and SKU
revision zero, valid under the public nonnegative `Revision` contract; this stock
verifier incorrectly demanded revision at least one. No physical Start was
observed. The process subsequently ended with OS signal9, with zero completed
methods. [Exact result, progress and retained-file hashes](native-results.json).
The domain-revision correction is the next production task, with all source and
signature checks retained. Prior failures and unresolved originals stay preserved.
