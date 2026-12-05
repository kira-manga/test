# Preparing a Master and multiple Client manual test run

**No current candidate has passed the complete LAN campaign or owner acceptance.**
Preparation, compilation, packaging, automated tests and actual device results are
separate records. Known development failures remain development failures.

The existing [LAN v1 manual plan](../../../qa/pos/designs/lan-master-client-v1/manual-plan.md)
orders setup, two separate device admissions, employee authentication, simultaneous
business activity, automatic updates, conflicts, reconnect, Master/Client restart
and final data reconciliation. Its 68 cases and separately versioned
[44 supplemental cases](../../../qa/pos/designs/lan-master-client-v2/cases.json)
retain their unchanged fixtures, actions, assertions and limits. The
[complete manual catalog](README.md) covers every completed feature as well as
unfinished scope; unfinished workflows are recorded as blocked.

Use one actual Master and at least two simultaneously connected Clients on the
same LAN. Record Android, Windows and macOS combinations separately; repeat with
each supported Master platform. Device identity, native providers, OS version,
installer checksum, source revision and the actual fault timings belong in each
run record. Discovery and initial selection must use the approved original Master.
Use disposable synthetic businesses and the frozen fixture values.

From `apps/pos`, prepare a new local run directory:

```sh
python3 tools/prepare_lan_manual_test_pack.py --output /path/to/new-test-run
```

Optional `--android`, `--macos` and `--windows` arguments identify the actual
installer files by checksum. Binaries are not copied. Missing installers remain
explicitly missing. The organizer checks the versioned LAN artifact hashes, copies
the original manual material and every normative contract recorded by the two
design freezes, and creates 290 separate LAN variant rows from the
112 cases. Every generated result starts `NOT_RUN`. A working tree is recorded as
such; its current Git head does not identify all uncommitted application changes.

Read the generated `START-HERE.md` and `candidate.json`, then follow the unchanged
manual plan and fixtures. Record actual observations in `LAN-RESULTS.csv` and the
full catalog's result template. Keep previous failures and use a new directory
for each candidate or campaign. A blocked setup prevents dependent positive
claims, while independent checks can continue. Do not turn a missing workflow,
failed automation, skipped test or unavailable installer into a device-test pass.

This organizer is implementation-authored. It creates no new independent oracle
and performs no application, network, installer or device test. Current delivery
state remains in [CURRENT-STATUS](../CURRENT-STATUS.md) and
[the live tracker](https://github.com/ukkera/kmp-apps/issues/2).
