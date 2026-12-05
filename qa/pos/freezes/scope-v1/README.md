# Independent scope-v1 design

Requirements-only, local-phase design; **nothing executed against the POS**.

| Artifact | Contents |
|---|---|
| `traceability.json` / `.csv` | Exactly141 original scenarios;123 LOCAL,18 MIXED,0 CENTRAL_ONLY. Every scenario retains local checks. |
| `feature-register.json` |105 required/configurable local feature groups and all79 original engineering gates:62 LOCAL,10 MIXED,7 CENTRAL_ONLY. |
| `resilience-cases.json` |70 independent resilience/native/business rehearsal designs, explicit inputs/actions/assertions, fixtures,25 ordered physical master/client pairs and5 protected one-device profiles. All72 locally applicable Q-gates have case anchors; anchors are not execution coverage. |
| `REQUIREMENTS-QUESTIONS.md` | Only unresolved launch/deployment facts; no invented exclusions or reopened settled decisions. |
| `read-manifest.json` / `ISOLATION.md` | Exact reads and instruction-enforced isolation attestation. |
| `design-validation.json` | Structural/oracle-arithmetic validation only, **not application evidence**. |

All scenario/gate/case/feature/pair statuses are `NOT_EXECUTED`. Tested revision and actual evidence are blank. Mixed central obligations and actual external/hardware qualification remain explicit. Actual central registration, central recovery, central management/ingestion/reporting and real external submissions have not been simulated as passes.

`assemble-design.py` and the other `.py` files assemble declarative design data; they are **not runnable POS tests**. Within this isolated workspace, `python3 designs/scope-v1/assemble-design.py` regenerates the JSON/CSV and validates their requirement inventory. Do not run regeneration against a frozen version; the lead freezes and versions artifacts before any execution.

Business case authorship is independent from implementation. Executors later need actual production service/database/RPC/UI bindings, named hardware, build/revision manifests and preserved per-variant results. No feature-completion or local-readiness claim follows from these counts.
