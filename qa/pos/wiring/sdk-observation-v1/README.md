# SDK observation harness for frozen specification 1.0.0

Frozen definition status: **NOT RUN**. This harness wires collector and selected
component assertion slices from the unchanged 18-case specification in
`qa/pos/freezes/sdk-observation-v1/cases.json`. Execution outcomes are separate
records; publishing this definition does not reset failures or complete any case.

This wiring targets artifact schema **4** and
`producer-artifact-view-observation-v4` for synthetic execution only. Its source
seals now include the mandatory original compiler/descriptor gates. Earlier v3/v4
records retain their own source/mapping seals and outcomes; they are not rewritten
or used as results for these new bytes. Both earlier runs had 38 passing slices,
three failing slices and zero whole-case passes. Current results and limits are
recorded separately in [the descriptor-binding verification record](../../traceability/sdk-coroutines-selection-20261029/README.md).

**Fixture compatibility:** the unchanged finalization fixtures do not supply the
mandatory original core compiler inputs. The `001-finalization` ACCEPT control
and the three omission/substitution projections therefore encounter that earlier
gate before the new descriptor matcher. A rejection there does not verify the
intended omission/descriptor behavior. Preserve those inputs and expectations;
do not bypass the gate or fabricate an original caller to make a control pass.

The runner seals only the immutable normative `cases.json`, not the freeze's
documentation README. It also checks the four reviewed SDK tool hashes before
loading the collector. Expected results and synthetic bytes come from the exact
unchanged frozen cases; `mapping.json` identifies each supported slice and every
remaining case obligation. A changed case or source seal stops execution rather
than changing the oracle. Existing slice outcomes remain preserved separately.

Run from the repository root after review:

```sh
python3 qa/pos/wiring/sdk-observation-v1/run.py \
  --design qa/pos/freezes/sdk-observation-v1 \
  --app-root apps/pos \
  --results <new-private-ignored-run-directory>
```

The results directory must be new and have private, non-writable-by-others
ancestors. Synthetic evidence and diagnostics stay there. Do not commit or upload
that directory. The command performs no build, starts no producer or other process,
sends no signals, and never accesses the real SDK preparation/source/output tree.
Synthetic receipt-shaped files are created only beneath each new variant's
isolated fixture root. They cannot be used for SDK qualification.

Each slice has its own fixture and result. A failing slice returns a nonzero
command exit. All frozen assertions, expected outcomes and common assertions are
retained verbatim in the result. A slice result is distinct from a case result:
cases remain PARTIAL, FAILED/PARTIAL, or NOT_RUN/BLOCKED; none becomes PASS. Every
process and actual-Gradle variant remains unrun. Successful controls mean only
that the selected collector/parser function accepted the synthetic input.

The production `Capture` class is used for byte-integrity component slices with
a small synthetic filesystem adapter for its descriptor interface. This does not
qualify the production verifier adapter, races, process ownership or publication.
The runner directly invokes `json_object`, `producer_artifact_observation`,
`producer_observer_finalization`, and `Capture.file`; finalization also validates
the complete candidate journal. It never calls preparation,
receipt publication, source materialization, resolution or binding registration.

## Successful-edge format mapping

Each v4 resolution includes `resolvedDependencies`. A successful edge has exactly
`fromComponent`, `requested`, `selectedComponent`, boolean `constraint` and
string-valued `selectedVariantAttributes`. The fixed F-SEMANTIC M-A-to-M-B
relationship is supplied in both C1 and R1 using the existing synthetic module
identities. Its declared synthetic selected-variant attributes reuse the existing
compile/runtime caller attribute values, without changing any caller attributes,
fixture bytes, counts or expectations. Those values are format inputs, not proof
of an actual original selected variant or its required artifacts.

No root/module/runtime-only edge is inferred from artifact or selected-component
lists. F-SCHEDULE and the explicit late row specify no resolved relationship;
their empty edge lists leave graph binding unverified rather than establishing a
clean complete graph. The source orders five-field edges canonically, retains
multiplicity and includes them in before/after graph identity. This synthetic
harness does not execute those original public graph snapshots.

Required gaps are explicit in `mapping.json`:

- The explicit frozen M-A-to-M-B relation can now be represented, but complete
  original graph, requested-selector and selected-variant identity/attribute
  authority remain unbound. Synthetic attribute equality is not real selection.
- Project/local artifacts have identity/count evidence, not their exact byte
  inputs. Frozen nine-artifact and 18-byte assertions cannot be claimed from the
  five observed module occurrences or the five fixture files alone.
- These synthetic fixtures supply no independent original required-inventory/byte
  authority. Omission and shorter-substitute slices retain the frozen rejecting
  expectations; acceptance by the selected function is reported as a failing
  slice and a coverage/binding gap. It does not prove a whole-collector defect;
  original-operation parent gates remain unbound. No failure diagnostic is added
  to force rejection.
- The nested semantic schedule must be bound to original resolution operations
  separately. A multiplicity projection does not execute that schedule or prove
  absence of listener reentrancy.
- Only the JSON parser's exact public byte bound has a feasible B/B+1 slice here.
  Its bound remains 16,777,216 bytes and overflow is exactly one further byte.
  V4 adds a 200,000 successful-edge total and a 220,000 combined public-dependency
  graph-snapshot bound; those and other families remain blocked without valid
  original/public mappings. No new bound test or guessed original inventory is
  introduced by this adaptation.
- Optional input authority, historical original evidence, live process/identifier
  reuse, exact cleanup and a fresh unconsumed original operation remain unbound.

All 41 slice definitions and their frozen assertion indexes/expectations are
unchanged. In particular, `002-c1-only`, `003-omit-module` and
`003-smaller-module` still require **REJECT**. New graph fields do not manufacture
an independent required inventory, alter an artifact obligation or add a failure
flag to force those outcomes. The old-schema slice retains its schema-2 projection;
historical v3 readability/outcomes are separate from that limited check.

Post-production damaged, reordered and duplicated evidence keeps the original
candidate/journal/exit references fixed and calls the finalization validator with
production byte capture. A trusted-byte rejection does not additionally prove the
parser's event-order logic. The late-work variant explicitly supplies new
producer-origin journal records while retaining the earlier candidate bytes; it
does not create a replacement successful candidate or a new run.

Dependency observation, whole-SDK, RPC, native/provider/package/device and complete
application/business qualification are all **NOT ESTABLISHED**. Central
implementation and verification remain **HELD**.
