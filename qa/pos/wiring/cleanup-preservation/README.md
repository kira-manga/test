# Cleanup-preservation executor

Independent executor: `/root/cleanup_executor`. Implementer: `/root`. Independent
requirements-only designer: `/root/cleanup_test_design`.

Oracles are exclusively the unchanged
[`cleanup-preservation-v1`](../../freezes/cleanup-preservation-v1) freeze. These
scripts do not design tests, alter expectations, build or execute the app, open a
database, create an account, invoke a payment, run a device tool or use a network.
Only Python standard-library inspection and read-only Git plumbing are used.

## Published evidence and local-only packets

See [RESULTS.md](RESULTS.md) for the completed executor handoff: CP001/002
structural passes, CP003–014 blocked, zero runtime executions. The lead continues
solo after collecting that handoff; no new helper is assigned. A lead integrity
check is not independent result approval or business verification.

Git contains the reusable scripts/plan, concise handoff/access/correction records,
binding manifests, run manifests/summaries and additive original141 observations.
The two runs' original141 files are byte-identical; only the final copy is
published, with both original member hashes retained in their run manifests.
The `.gitignore` retains large inventories, raw review/tool copies, per-assertion
details and expanded runtime matrices **locally in their sealed locations**;
it does not delete or alter them. Both initial and corrected runs are preserved.
A manifest can name local-only members absent from a fresh clone. Do not run an
incomplete historical packet or replace its missing bytes; obtain the exact
original inputs or produce a new binding/run and report missing prerequisites.

## Reproduce

From the repository root, after the lead supplies an exact saved candidate:

```sh
PYTHONDONTWRITEBYTECODE=1 python3 qa/pos/wiring/cleanup-preservation/prepare.py \
  --candidate FULL_SAVED_CANDIDATE \
  --output qa/pos/wiring/cleanup-preservation/bindings/UNIQUE_BINDING --freeze

# Save the emitted binding digest BEFORE running any case portion.
PYTHONDONTWRITEBYTECODE=1 python3 qa/pos/wiring/cleanup-preservation/execute.py \
  --binding qa/pos/wiring/cleanup-preservation/bindings/UNIQUE_BINDING \
  --binding-sha256 EXACT_EMITTED_BINDING_SHA256 \
  --output qa/pos/wiring/cleanup-preservation/runs/UNIQUE_RUN
```

No existing output directory can be overwritten. Binding inputs, source
inventories, wiring bytes and the independent freeze are rechecked before any
case portion executes. Results refer to the exact saved Git blobs, not an assumed
clean working tree or newer documentation. A changed source/corpus/plan requires
a new binding and run. A wiring defect is retained in its original packet, never
silently repaired inside a sealed run.

`prepare.py` without `--freeze` is inventory only and cannot authorize execution.
It records all baseline local-POS source/configuration, old QA and original19,
schemas, reviews and every existing ignored `qa/pos/executions` file. Historical
databases/binaries are hashed as opaque evidence only, not opened or adopted as
this suite's fixture. No current unfrozen/paused design is read.

## Interpretation

- CP001 checks archive/oracle retention, not 141 business outcomes.
- CP002 is a relational baseline-to-candidate **source-review** check, using the
  separately authored core/workflow/applied-union reviews and exact source map.
  Its baseline row does not claim that pre-cleanup names were already removed.
- CP003 byte-preservation observations do not establish a complete approved
  durable-contract/golden/reader-range corpus or execute decoders/migrations.
  Incomplete conjunctive assertions remain `BLOCKED`, not partial passes.
- All CP004–014 business/integration assertions and required platform/network
  rows remain `BLOCKED` absent actual authorized production paths, frozen
  baseline fixtures, installed artifacts and fault/device profiles. Exact
  expected strings and fixture inputs remain visible, unchanged. No source or
  compiler result substitutes for those observations.
- The original141 observation file is additive. It never writes or resets any
  historical original state. Core25 ordered pairs and five single-device roles
  remain explicit; Linux does not stand in for Windows/macOS or physical devices.
- Ignored historical evidence is deliberately not committed. On another machine,
  missing original bytes block that preservation slice; they are not regenerated.

Central implementation/testing stays held. These results cannot approve the
complete local POS, physical/fiscal/payment qualification, or owner readiness.
Lead owns the single heavy-build slot and all Git operations. Raw command logs
belong only under `apps/pos/.workspace/cleanup-20261026/executor/`.
