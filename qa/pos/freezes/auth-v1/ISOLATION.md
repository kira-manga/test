# Independent designer isolation attestation — auth v1

- Designer identity: `/root/qa_auth`, acting only as an independent requirements-based test designer.
- Assigned output boundary: `/root/projects/ukkera/ukkera-pos-independent-qa/designs/auth-v1/`.
- Date: 24 October 2026.
- Implementer: not identified to designer; must be recorded independently by lead.
- Executor: not assigned here; execution cannot be inferred from design/document validation.

## Inputs and isolation

I first read this workspace's `AGENTS.md` and `requirements/OWNER-DIRECTIVE.md`. I then read only the allowed original requirements, the original manifest, expressly assigned behavior-only public read contracts/provenance, and my own output. Exact read paths/scopes are in `read-manifest.json`.

I did **not** inspect the application checkout, application source/diffs/tests/build logs, implementation mirrors, plan-review workspace, existing implementation evidence, backend code review or generator verification, or implementer reasoning/messages. References inside original requirements to prohibited material were not followed. Seeing excluded filenames/hashes inside the allowed original manifest is not inspection of their contents.

I did not execute application code, tests, builds, dependencies, Git, remote/network calls or central services. I did not delegate. Local shell/Python was used solely to read allowlisted requirements, author JSON/Markdown, compute input/output hashes and structurally validate my own design. These authoring checks are not a test harness and not product evidence. No implementation/harness source file was authored.

Lead supplied only assignment/requirements decisions, allowlisted contract paths and a requirements-only correction: public read v1's blanket human-only session phrase conflicted with required narrow KDS/kiosk service sessions. I raised that conflict without implementation input. Lead preserved v1 and published v1.1/provenance; cases use v1.1 and preserve narrow services. This clarification did not remove any required capability.

The approved synthetic local fixture and signed synthetic activation artifacts do not claim real central registration or operate a fake central server. All source expectations, independent arithmetic, actors, rejected-operation non-effects and failure variants were selected before execution.

## Limits of isolation

This is **instruction-enforced isolation in a shared filesystem**, not an OS sandbox. I do not claim process/container or cryptographic separation from the application. The attestation describes actual reads/actions, not a stronger access control that did not exist.

The lead must freeze/version this draft before wiring/execution. Neither an implementer nor executor may weaken expectations to fit current code. Changes require a separately designed, preserved new version with rationale. Record designer/implementer/executor and exact tested source/environment separately.

## Status

73 planned cases (27 business E2E, 46 production integration), every one `NOT_RUN`. Original scenario/gate mappings are coverage intentions with explicit auth-only and central/hardware limits, not passes. Structural validation proves only document integrity. No local readiness, release completion, hardware qualification or real central behavior has been verified by this designer.
