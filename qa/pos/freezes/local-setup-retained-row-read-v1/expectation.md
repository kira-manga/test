# Retained setup row read / recovered setup references — frozen expectations v1

Scope: independent qualification of `ce406f7f` plus the corrected delta through
`2ae832a9`/`e4743839` (retained-row read, setup grant decoupling, recovered
committed references). Test-only. No native SAS pass, device result or production
authority claim. Existing persisted checkpoint bytes/codecs are unchanged.

## Frozen observable expectations

- **RRR-01 grant separation.** The retained-row read key is distinct from the
  saved-result read and checkpoint-detail read. Its requirement is
  `SETUP_CHECKPOINTS_READ`/`PERFORM`. A policy holding only `SETUP_RESULT_READ`
  PERFORM is denied; the exact checkpoint read grant is allowed.
- **RRR-02 ordered bounded paging.** 130 retained catalog rows produce pages of
  64, 64 and 2 rows. Results are strictly ascending by source identity, cursors
  are exclusive, no source repeats, and the page set is exactly the retained set.
- **RRR-03 exact reference projection.** Each row reference preserves the exact
  source identity plus kind-specific resource and original operation: catalog
  `skuId`/`catalogOperationId`, stock `receiptId`/`openingOperationId`, float
  `sessionId`/`openingOperationId`. Kind queries never mix row kinds.
- **RRR-04 fail-closed provenance.** A different query installation is denied.
  A changed saved original, a row bound to another original, a missing retained
  producer, a wrong schema or an undecodable payload fails the read instead of
  omitting the row.
- **RRR-05 cursor disclosure order.** An unknown cursor is not disclosed as
  invalid selection until the caller presents the authorization bound to that
  exact normalized read. Missing or differently bound authorization never yields
  `MasterReadInvalidSelection`.
- **RRR-06 per-kind capacity.** More than 1024 retained rows for one kind fails
  closed rather than truncating, repeating or returning a partial manifest.
- **RRR-07 gateway aggregation.** The actual setup gateway collects multi-page
  rows into exact retained references. Repeated sources, non-monotonic pages,
  a changed original binding and accumulated rows beyond 1024 make the whole read
  unavailable; no partial manifest is returned. Pages remain observations, not a
  readiness snapshot.
- **RRR-08 controller draft restore.** Explicit checkpoint reload replaces
  operator drafts with retained row references. An automatic post-commit refresh
  does not overwrite unsubmitted drafts. A committed row operation restores the
  exact journal source/resource/original operation; committed completion clears
  only its corresponding drafts. A terminal rejection preserves drafts. A
  pending/unknown result keeps the same operation identity and drafts and never
  mints a replacement. A committed row with no exact journal row is reported
  storage-uncertain and leaves drafts intact.
- **RRR-09 setup action grants.** `SETUP_CONFIGURATION_SETTLE`,
  `SETUP_CATALOG_IMPORT_SETTLE` and `SETUP_OPENING_SETTLE` at ADMINISTER expose
  the SETUP area and permit staging their actions; a PERFORM-only grant does
  neither. ACK and go-live remain stageable with their PERFORM grants without
  `SETUP_RESULT_READ`; the master decides current prerequisites and authority.
- **RRR-10 boundaries.** JVM tests use production handlers/read/gateway/
  controller paths over synthetic or controlled ports. Native receipt capture,
  real master authorization/commit, SAS/AOSF and devices remain unverified.

Frozen before test wiring/execution. Both catalog-store/read and gateway/
controller assertions are listed, but no outcome above is claimed until the
actual targeted commands are reported.
