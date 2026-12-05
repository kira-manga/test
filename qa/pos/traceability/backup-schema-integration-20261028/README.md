# Shared backup/schema integration — 28 October 2026

**SOURCE-REVIEWED AND COMPILED; backup/restore acceptance NOT_RUN.**
Task [#54](https://github.com/ukkera/kmp-apps/issues/54), Feature
[#36](https://github.com/ukkera/kmp-apps/issues/36) remain open.

- Shared callable `LocalBackupStore` now uses explicit current-creation and older
  compatible-read profiles. Retention preserves the newest verified archive per
  supported schema as well as configured retained generations and recovery pins.
- Room 7's generated identity and all 29 tables are represented: 23 scoped tables,
  six unscoped history tables. A native SQLite reader reuses the common physical
  row/key codec and checks bounded metadata, relationships and complete traversal.
- A complete native-history verifier is mandatory for Room 7 and **has no accepting
  implementation/default**. Structural SQL consistency is not native provenance.
- JVM Room 7 restore refuses before acquiring maintenance. Older-format read
  compatibility does not authorize migration. Host validation uses the configured
  exact profile; the original guarded legacy Room opener remains guarded.
- Schema 5/6 archive, manifest, pin and marker formats are unchanged. This statement
  follows source comparison, not an executed old-backup compatibility test.

## Actual verification and ownership

Author: `/root/backup_resume` (real Sol6.1/max). Separate source review/integration
and compile execution: `/root`. No new cases or expected results were authored.

```sh
cd apps/pos
python3 -B tools/compile_local.py --offline --no-build-cache \
  :adapters:recovery-store:compileKotlinJvm \
  :adapters:local-master-host:compileKotlin
```

**PASS, 36.54s**, both requested tasks executed. Before/after source snapshots match:
`2e773cfc7a814bef78e158fd7fba86f46050b459f2bcbad7579563880cba5f50`.
[Exact source and evidence hashes](EVIDENCE.json).

No adapter behavior, real backup, restore, native history/key recovery, RPC, UI or
device test ran here. The historical 55 core recovery regressions were **not rerun
or inherited** as evidence for these adapter changes. Existing independent
scope-v1 RSC-024/025/026/027/037/043 remain NOT_RUN. Their real production fixtures
cannot be replaced with invented keys, admission or an accepting history callback.

## Required next integration

1. Bind the shared full-history scanner, protected plaintext and retained-command
   verification to genuine native storage/recovery-key custody.
2. Preserve authenticated native anchor evidence in a recoverable package. The
   existing SQLite-plus-manifest archive alone does not recover that native anchor;
   do not clone the source device's private identity.
3. Implement recorded Room 7 quarantine/hold mutations, compatible recovery and
   migration, platform storage/maintenance adapters and administration UI.
4. Execute frozen real-persistence/RPC restore, corruption, wrong-key, cancellation,
   restart, retention and post-recovery business cases without weakening expectations.

This is not a usable current-schema backup feature or a full local testing build.
All local requirements stay in scope; no Issue/requirement is closed. Central
implementation and verification remain held.
