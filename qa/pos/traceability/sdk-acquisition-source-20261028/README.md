# SDK acquisition source — 28 October 2026

Task [#48](https://github.com/ukkera/kmp-apps/issues/48), Feature [#16](https://github.com/ukkera/kmp-apps/issues/16). **SOURCE PREPARATION ONLY; SDK/RPC NOT QUALIFIED.**

## Implemented

The two scoped-session factory cleanup paths now preserve the first non-Exception
failure; an actual cleanup non-Exception supersedes only an ordinary failure.
Cleanup remains noncancellable, and no public suppressed/cause chain is added.
The original session remains caller-owned; this is not confirmed-close evidence.
The exported SDK patch and exact new source recipe are committed under
`apps/pos/integrations/p2pkit/`; ordinary POS runtime code is unchanged in this cut.

Recipe `43ad6f4356e7cdf0c149f9cca5af2bef00e50f012d79a95bf0f49492f90f5bb1`
retains all previous 644 normalized inputs and adds the genuinely changed file
(**645 total**). The complete 2,482-file source inventory is not reduced. Nine
reviewed registration/tool targets were selectively integrated after verifying
all preimages. Materialized registration remains null; no receipt is invented.

## Actual checks and ownership

- Fixed one-shot source materialization: **PASS, 25.172 seconds**, 2,482 source
  files + 4,639 actual retained Git files = 7,121 writes. Full source/Git/mode
  before/after comparisons passed; consumed d2 source and Git remained unchanged.
- Python syntax, JSON parsing, exact live postimages and instrumentation pins:
  **PASS/MATCH**. Actual read-only binding loader reports
  `UNBOUND_NOT_EXECUTED_NOT_A_LOCAL_PRODUCTION_DEPENDENCY` with all holds retained.
- Implementers: initial proposal `/root/sdk_resume`; corrected source recipe,
  materializer and integration `/root`. Separate semantic/source reviewer:
  `/root/backup_resume`, actual Sol6.1/max. Three concrete copy-helper findings
  were corrected. **Final peer re-review failed at the provider token limit**;
  those final corrections were lead-reviewed, not independently approved.
- No new tests or expected results were authored. Source copying and pin checks
  are preparation evidence, **not SDK compilation, native/RPC qualification,
  application integration tests or whole-case independent acceptance**.

[Exact hashes, source identities, roles and limits](EVIDENCE.json). Raw machine-local
artifacts remain in `apps/pos/.workspace/sdk-acquisition-custody-20261028/`.
The initial builder's pre-write KeyError, inert intermediate proposal and consumed
d2 producer failure are retained. No old source operation was replayed.

## Next boundary

Run the fixed producer with the actual eight-root selection under the shared lock,
2 GiB available RAM/4 GiB disk reserves and offline strict dependencies. Preserve
any failure. Only actual producer/resolve receipts may support a later separately
reviewed compile binding; they still do not authorize sensitive RPC/native service
qualification. Continue #49/#50/#51/#55 and genuine production acceptance #59.
No Issue/requirement is closed; no owner-ready APK is claimed. Central remains held.
