# Public native diagnostic publication — 11 November 2026

The desktop and main iOS packaging jobs already withheld publication when their
strict sanitizer/publisher failed. Fourteen other POS native-test/probe jobs still
uploaded their raw directories with `always()`. In particular, stock-native could
upload diagnostics after its in-place sanitizer failed. No existing secret
exposure was established by this source inspection.

## Change and preserved boundaries

All **17 upload steps across 16 POS workflows** now require their earlier
`public_safe` step to succeed and select only its separate
`build/pos-public-artifacts/` output. The 14 remaining jobs use
[`stage_native_diagnostics.py`](../../../../scripts/pos/stage_native_diagnostics.py)
to feed the existing strict publisher. The final directory appears only after
sanitization, hygiene validation and regenerated hashes succeed. Validation or I/O
failure withholds upload; original diagnostic/report/package inputs remain local.
The stock job collects its existing XML without sanitizing the originals in place.

Native-test artifacts contain sanitized text, selected source diagnostics and
JUnit XML. Raw HTML/JavaScript reports and Gradle binary result caches are outside
this profile. The Windows service probe retains its explicitly selected C# source
as validated text; compiled launchers remain excluded. Existing Android jobs keep
their explicitly selected APK input bytes unchanged, with SHA-256 values; copied
JSON input metadata is sanitized and is not promised byte-identical. Missing
sources/results/packages are recorded explicitly and never treated as test passes.
The observed snapshot marker must match the requested source revision. The
artifact records the actual harness revision and available workflow run metadata.

The configuration validator now checks upload gating/order, failure propagation
and exact public output paths for every POS workflow. Existing manual triggers,
repository guards, native commands, APK selectors, test assertions, matrices and
resource/native time budgets remain unchanged. No Actions dispatch, package
build/upload, installed execution, financial redispatch or visibility change was
performed. The auxiliary repository remains PUBLIC by owner instruction.

## Verification

Base: `71f55cf9fb89c119e0b784dcd6be006adbe03770` plus the exact source hashes in
[the preexecution binding](preexecution-source-binding.json).
[Results](results.json) identify those sources and every supporting check.

| Local supporting check | Observed result |
|---|---|
| Existing publication inputs/assertions from the [predecessor record](../review-followup-20261111/publication-check-results.json) | 10/10 passed unchanged |
| Native collector inputs: successful redaction/XML/probe-source/opaque package copying, explicit missing inputs, malformed/oversized/forbidden inputs, symlinks, source disagreement, duplicate/overlapping/existing destinations | 22/22 passed |
| Deliberately unsafe workflow configurations, including unconditional/raw upload, ignored gate failure, wrong output, traversal, missing/late gate | All 8 rejected |
| Existing execution steps/guards compared with the base across all workflows | 16/16 matched; stock's old in-place sanitizer/manifest is deliberately replaced, with its XML collection checked separately |
| Configuration validation | Passed shell/Python/YAML/XML/project/package/hygiene checks and all 17 upload boundaries |

Successful fixtures verified every emitted manifest/checksum entry and retained
all original input hashes. The package fixture is opaque synthetic bytes, **not a
real signed APK**. The checker does not authenticate packages; existing native
prechecks remain responsible for their original inputs. Rejected fixtures created
no new public output. An existing destination was preserved unchanged.

The first reproducible-checker attempt had a missing Python import and stopped
before its checks. That attempt is preserved locally. The import was corrected
without changing expected outcomes; the successor and final formatted source both
passed the 10 + 22 supporting checks and eight rejection checks. No application
failure or native-test result is inferred from that checker wiring error.

From the repository root, with a fresh local output directory:

```sh
scripts/pos/validate-config.sh
python3 scripts/pos/check_native_publication.py \
  --output-dir build/native-publication-checks \
  --baseline 71f55cf9fb89c119e0b784dcd6be006adbe03770
```

The checker retains its synthetic inputs and process diagnostics in the selected
local directory and refuses an existing one. It invokes the real collector,
sanitizer, publisher and workflow validator; it does not run POS/native tests.

These are implementer supporting checks, not independent design/review, complete
secret scanning, native/OS/signature execution, uploaded artifact inspection,
platform qualification or owner acceptance. An `always()` validation step can
publish sanitized failure diagnostics, so publication success never establishes
that the underlying job passed. No frozen expectation was modified. Employee
lifecycle/delegation/role defaults, full native composition and the remaining Epic
scope stay open; central work remains held.
