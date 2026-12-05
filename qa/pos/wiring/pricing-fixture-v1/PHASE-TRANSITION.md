# pricing-fixture-v1 — source-aware executor transition

Status: **STAGING ONLY / NOT RUN / REQUIRES INDEPENDENT AUDIT AND LEAD FREEZE**.
Recorded 2026-10-24, before the pricing-specific production-interface reads.

- Executor/wiring author: `/root/qa_auth` (already source-exposed from earlier
  commerce execution diagnostics; not an independent pricing designer).
- Frozen requirements-only fixture designer: `/root/qa_pricing_fixture`.
- Original commerce requirements-only designer: `/root/qa_commerce`.
- Application implementer: not the fixture designer; exact source inventory and
  implementation ownership must be bound in the later execution receipt.
- Original plan: `/root/projects/ukkera/ukkera-pos-agent-handoff-2026-10-21`.
- Lead `/root` froze the semantic fixture at
  `2026-10-24T14:28:14.164087+00:00`. The external freeze receipt controls; the
  designer's internal draft/executor fields are preserved verbatim, not edited.

## Scope and authority

Only the assigned frozen `designs/pricing-fixture-v1` and four assigned public
`contracts/TAX01-INDEPENDENT-*-v1.json` extracts supply cases, inputs, assertions,
numeric expectations and variant obligations. Production source is inspected
solely for binding those semantics to real local interfaces and durable storage.
No implementation observation may become an oracle or justify a weakened input.

This is the permitted execution exception in `wiring/AGENTS.md` and
`executions/AGENTS.md`, not a claim of OS-enforced designer isolation. This
source-exposed executor cannot author a new source-blind fixture amendment.
No unrelated bootstrap-designer artifacts are read.

Writes are limited to this binding directory and
`ukkera-pos/.workspace/next-cut/independent-pricing-fixture-wiring-v1` (lead's
explicit corrected path). No production,
live harness/build-file, original design, failure receipt or traceability edit.
No subagents. LOCAL ONLY; central work and N0 central claims remain HELD.

## Execution hold

No application execution, build, probe, test, import/AST/syntax execution,
network, dependency retrieval, signing or key-generation execution is authorized
by this proposal stage. Filesystem reads, static JSON extraction/hashing and
staged source writing only. Real signature/key/trust/credential materialization
is a separately reviewed step; no placeholder signature, accept-all verifier,
default production key, master-held signing key or successful-auth stand-in is
permitted. Lead explicitly reconfirmed the static-only hold. Lead must separately authorize any cryptographic materialization,
then independent audit, a lead freeze, and the sole execution slot precede an
application run.

Original COM-TAX-01-I/E actions and all 13 per-mutator variants remain intact;
V-VALID and the five separately labelled TAX01-FIX-S01..S05 also remain. A
protected direct endpoint component observation is not real LAN, installed UI,
native driver/platform or restore qualification. Missing capability stays
BLOCKED/NOT RUN (or a preserved observed FAIL), never an inferred PASS.

Original commerce inventory stays 268 cases / 890 assertions. Nothing here
imports acceptance or changes the preserved failed commerce/auth evidence.

## Pinned independent authority

| Input | SHA-256 |
|---|---|
| `designs/pricing-fixture-v1/FREEZE-MANIFEST.json` | `7a977f18abc183e7f289a4338a44a2522f41f50bc7fbf7ebe1965e8c588edc31` |
| `designs/pricing-fixture-v1/fixture.json` | `ed3823cd8e07fdc19ee315bf2b2665ce0d4f7afa51f58a460d1b8a7dd8b55384` |
| `designs/pricing-fixture-v1/RATIONALE.md` | `749c63699a39393fa1fe9e2042d882e96c0ba5ceaa1621efa63234bd8f5f31f6` |
| `contracts/TAX01-INDEPENDENT-FIXTURE-INPUT-v1.json` | `71dffc4d0d3744c761a15422aa17be4b3141823e3a4ccf87ca40f2942da9cacf` |
| `contracts/TAX01-INDEPENDENT-FIXTURES-v1.json` | `7dfa36f7f0de1236443a85fdbce47c8f8419ed9d0d0f91744dfa7c6a26b4eb35` |
| `contracts/TAX01-INDEPENDENT-VARIANT-MATRIX-v1.json` | `375798af0df187fb79125998e17ee919daa166d27ff7d32b9843773f55f03561` |
| `contracts/TAX01-INDEPENDENT-IDS-v1.json` | `1deffdba89d1407d3433a736b3cc62be5dac55d8833af5b9581b65b343761760` |

Hashes were checked by filesystem SHA-256 on 2026-10-24. A later execution must
recheck them, bind an immutable full application source/build manifest and
materialized public artifact hashes, and never treat this static note as a run.
