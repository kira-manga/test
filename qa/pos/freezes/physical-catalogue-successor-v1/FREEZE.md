# Bounded physical catalogue successor freeze

Targeted host regression expectations for the physical catalogue successor
(`559004ad`, with dependency fix `2f51aa9f`). This is a small storage check, not
an Epic 3 acceptance campaign and not native/device qualification.

Frozen before test wiring/execution on 9 November 2026. The JVM harness uses
genuine JVM POSIX files for generation-zero naming/reopen and a clearly labelled
controlled native port for successor/fault scenarios. The controlled port stores
real production codec bytes; it is not presented as native qualification.

## Expected outcomes

| ID | Scenario | Expected outcome |
|---|---|---|
| PCAT-001 | Generation zero anchor/catalogue/slot bytes before and after a successor exists | Bytes are unchanged; generation-zero filenames remain `physical.catalogue-anchor-v1.enc`, `physical.catalogue-v1.enc`, `physical.journal-first-v1.enc`. Successor files use canonical `.g0001.enc` names. |
| PCAT-002 | Allocate exactly 129 lifetimes, close, then reopen existing-only | Allocation 129 is admitted in generation 1. `openExisting` serves both allocation 1 (generation 0) and allocation 129 (generation 1) without allocating. A repeated allocation ID is `IdentityConflict`; an unknown existing ID is `Held`. |
| PCAT-003 | Reopen a family whose generation 1 catalogue cell duplicates a generation 0 allocation ID | Open is `Held`, never `Opened`; every certainly opened native owner is closed. |
| PCAT-004 | Successor is partial, missing, gapped, or foreign | Open is `Held` and no opened owner is left claimed in every variant. |
| PCAT-005 | Failed multi-generation open plus an uncertain successor close | Open is `Held`. Every certainly closable owner is closed; the uncertain owner's claim is retained, not freed or reused. |
| PCAT-006 | Retirement with active continuation and capture references | Referenced journals remain owned and readable; unreferenced idle journals are closed. |
| PCAT-007 | Retirement after terminal continuation/capture references | Terminal references are retired first; all 128 journals then close and the owned map is empty. |

## Boundaries

- JVM host tests only; no Android/iOS/Apple execution, no device/peripheral,
  RPC, SQL, financial application, migration or owner acceptance.
- Android `withJournalDirectory` generation preservation and platform native
  calls are not executed here.
- A pass is bounded host evidence for these storage paths, not production
  readiness or whole-Epic acceptance.
