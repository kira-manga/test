# Original coroutines descriptor binding — 29 October 2026

**Source-reviewed increment; SDK/RPC qualification incomplete.**
Owning work: [#48](https://github.com/ukkera/kmp-apps/issues/48) →
[#16](https://github.com/ukkera/kmp-apps/issues/16) →
[#3](https://github.com/ukkera/kmp-apps/issues/3).
[Exact source hashes and results](EVIDENCE.json).

## Implemented

The original core JVM compiler-input gate now requires one complete authenticated
`kotlinx-coroutines-core:1.11.0` → `kotlinx-coroutines-core-jvm:1.11.0`
descriptor chain. The observer records original selected variants, physical
owners, typed attributes/capabilities, variant-specific requested dependencies and
default artifacts at the existing compiler/deferred-enumeration boundaries.

The collector derives descriptor identity from complete original checksum-admitted
metadata and its JSON location, not diagnostic display names. It joins the exact
bridge, original locked selections and complete declared files to the actual
compiler libraries. The child publication header does not change its physical
owner. Missing, ambiguous or unsupported evidence refuses. Both initial observer
publication and later loading require the gate. Existing instrumentation pins are
unchanged; this is not an accepting SDK receipt.

## Review and actual checks

- Separate source review found no blocking finding in this bounded increment.
  Original metadata/checksums and pinned Gradle result-path semantics were
  inspected, not executed as a producer.
- Python AST parsing and Groovy source parse/conversion **passed** on the recorded
  before/after source hashes. The observer body was not evaluated.
- One run of the unchanged **41 synthetic assertion slices** reported
  **40 PASS, 1 FAIL, 0 ERROR; exit 1; zero whole-case passes**. Only three source
  seals were rebound. Cases, fixtures, runner and expected results were unchanged.

### Important fixture limitation

`001-finalization` expects ACCEPT but failed because the unchanged fixture lacks
the earlier mandatory `requiredCompileInputs` record. `002-c1-only`,
`003-omit-module` and `003-smaller-module` also stop at that same missing-caller
guard. Their recorded REJECT outcomes **do not verify the intended omission or
substitution checks**, fix the historical failures, or exercise the new descriptor
matcher. No original caller was fabricated and no gate was bypassed.

The 18 full-case records remain one FAILED/PARTIAL, 14 PARTIAL and three
NOT_RUN/BLOCKED. The prior [38 PASS / 3 FAIL record](../sdk-resolved-edges-20261029/README.md)
is preserved separately, not rewritten as a current pass.

## Remaining development

A genuine positive original-caller/descriptor fixture and actual new-gate
behavior are still unverified. Other original consumers/descriptors/project/local
byte obligations, actual Gradle/getter/lifecycle/process checks and qualified
artifacts/RPC remain required. No SDK producer, application build, native/RPC
integration or owner/device test ran in this increment. No Feature or Issue is
development-complete from these results. Central implementation and verification
remain held.
