# Serial source cancellation — supplementary unit specification

Frozen version: **v1**, 2 November 2026. Execution status: **NOT RUN**.
Inputs, actions and expected outcomes below are frozen before execution. A correction
requires a separately justified new version; retain v1 and its eventual result.

## Requirement mapping

- [Owner directive](../../requirements/OWNER-DIRECTIVE.md), “Test-design separation
  (mandatory)”, bullets 3–7: requirements-only design, freeze before execution,
  production-path verification and cancellation coverage.
- [Serial source cancellation contract](../../contracts/local-serial-source-cancellation.md),
  paragraph beginning “When a suspending source read”: unchanged cancellation
  propagation, no normal preparation or source-unavailable admission, no later source
  reads, no mutation evaluation and no supplied-request mutation. The final paragraph
  preserves existing committed-effect and uncertain-native-operation recovery rules.
- [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md),
  §1 evidence states, §3 L1 and deterministic fault coordination, and §5 “Failure before
  commit”: this case provides only a supplementary unit lifecycle observation. It
  does not prove the original commit-boundary gate or accept any original business
  scenario.

## LSRC-CANCEL-001 — cancellation escapes source preparation unchanged

Layer: shared Kotlin unit contract at the public activation-preparation entry point.
Failure variant: the first reached suspending source read exits with cancellation
after entering suspension. No particular source order is assumed. Network: no network
or central service is needed. Each executed Kotlin target must be named separately;
an execution on one target cannot establish another target's behavior.

### Synthetic fixture and public observations

- `R` is a well-formed synthetic serial-activation request that reaches source
  preparation. Use `SYNTH-LSRC-001` for its requested serial wherever that public
  request carries one; all other required identifiers/data are synthetic. Its complete
  concrete public-field values must be fixed and recorded before execution. `R0` is
  the independent pre-call snapshot of every supplied public field, including nested
  collection contents. The lifecycle oracle applies to the entire request regardless
  of its public type; it does not assume an implementation-specific request schema.
- `C` is one dedicated `CancellationException` instance with message
  `SYNTH-LSRC-CANCEL-001` and no cause. Preserve that exact object for comparison.
- Publicly supplied source-read boundaries record entries. The first entered read
  waits at a deterministic barrier, then exits by throwing `C`. Other source reads
  have synthetic replies available and entry counters initially zero. None of those
  replies may be consumed in this case.
- Observe the caller's thrown object or normal return, the original request's public
  fields, all source-entry counters, and publicly exposed mutation/evaluation or
  business-decision boundaries. Start all observation counters at zero. Do not inspect
  private functions or infer an unobservable evaluation boundary from an exception.

### Actions

1. Construct `R`, capture `R0` and `C`, and initialize the public observers above.
2. Invoke the real public activation-preparation entry point with `R`. Wait until its
   first source read has entered the barrier; do not use timing sleeps as coordination.
3. Release that read with `C`. Capture the thrown object at the immediate calling
   suspension boundary so an unrelated job/await wrapper does not replace the object
   under observation.
4. Observe completion and counters, then read every supplied public request field
   again from the original `R`. Do not retry preparation or launch a mutation.

### Exact expected outcomes

| Observation | Expected result |
| --- | --- |
| Caller completion | Exceptional cancellation; observed object is reference-identical to `C`, with the same message and null cause |
| Normally returned preparation values/success completions | `0` |
| Source-unavailable admission or replacement business decision | `0` |
| Cancelled source entries | Exactly `1`; no normally returned source reply |
| Every other source entry | Exactly `0`, including after the cancelled call completes |
| Mutation evaluations and mutation actions | Exactly `0` at the publicly observable boundaries |
| Supplied request | Every public field and nested value equals `R0`; no added, removed, reordered, normalized or replaced supplied data |

All applicable observations above are required for a pass. If the public harness
cannot expose a required observation, record that verification gap; do not infer a
pass. Record the public entry point, concrete fixture, source boundaries, tested
revision, Kotlin target and actual outcome separately without changing this oracle.
No owner decision is outstanding for these supplementary expectations.

## Scope limits

Controlled unit source reads exercise cancellation propagation only. This case
provides no true native-source, Room/durable-storage, authority, business-commit,
rollback, process-restart or whole-workflow proof. It does not accept an existing
whole local serial-registration variant, replace its frozen requirements, authorize
native-source substitutes, or change recovery of earlier effects or uncertain native
operations. All such verification remains separate. No test has been executed and
no passing outcome is claimed here.
