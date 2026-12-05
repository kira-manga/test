# Complete current-section export: frozen requirements cases

**RE32-DESIGN-v1 — ten independently derived cases; no whole-case pass.**
Cases, expectations and semantic fixtures retain their original frozen bytes.
`freeze.json` records the version and case/input checksums, not application build
qualification. Public behavior is in the [complete-section contract](../../contracts/LOCAL-REPORT-COMPLETE-SECTION-v2.md),
[page contract](../../contracts/LOCAL-BRANCH-REPORT-PAGE-v1.md) and
[audit/recovery contract](../../contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.1.md).

## Scope and limits

The ten cases cover legacy PAGE, root/terminal traversal, malformed cursors,
changed cuts, current authority, post-spool checks, page/byte bounds, original
identity/restart recovery and cancellation. They map focused portions of TAX-09,
CFG-05/06, REL-03/04/07/10 and UX-06/08, not entire original scenarios or reports.

The initial executable binding contains three passing L0 slices: null/default
coverage and cursor encoding, explicit complete query/identity round-trip, and
the original mathematical UTF-8/file-metadata size vectors. These are not source
traversal, real authorization, CSV-container bounds or native delivery tests.
All ten complete cases and their production persistence/admitted-RPC/native
layers remain NOT_RUN. The mathematical buffers are not business CSVs.

The [additive V2 supplement](supplement-v2/README.md) now binds literal CSV
fixtures. Ten separately reviewed production assembler methods / fourteen
controlled variants passed. [Actual execution and limits](../../traceability/report-complete-section-20261030/README.md)
remain distinct from all ten whole cases, which are still NOT_RUN.
V1 preserves its originally unresolved literal legacy/V2/native bindings; the
supplement resolves only its named prerequisites. Real native/RPC execution and
observed legacy compatibility goldens remain required.
Neither source presence nor compilation changes these outcomes.

Tracking: [#32](https://github.com/ukkera/kmp-apps/issues/32),
[#42](https://github.com/ukkera/kmp-apps/issues/42),
[#59](https://github.com/ukkera/kmp-apps/issues/59); owner/platform acceptance
remains separately in [#61](https://github.com/ukkera/kmp-apps/issues/61).
Central implementation and verification remain held.
