# LAN Master and simultaneous Clients — supplemental design 2.0.0

Status: **FROZEN EXPECTATIONS, NOT EXECUTED; LIMITED RECEIVED-CONTEXT ISOLATION**.

This supplement contains 44 requirements-derived cases. The separate
[LAN 1.0.0 freeze](../lan-master-client-v1/freeze.json), its artifacts and its
unexecuted results remain unchanged. This supplement adds expectations from the
explicitly assigned public synchronization v2 and observation-limits contracts;
it does not replace the original snapshot, pull, authority or performance gates.

The 44-case oracle corpus and fixtures were authored before unsolicited
implementation explanations were received. They were preserved byte for byte
after those receipts. Formal freeze and the first recorded hashes followed the
first receipt; no pre-receipt hash or stronger received-context isolation is claimed.
Only mechanical manifest, structure, reference, preservation and arithmetic
checks followed preservation. Actual timestamps and the isolation limitation
are recorded in the freeze and private local provenance. This is not a claim of
independent review, execution or acceptance.

| Stable cases | Count | Assigned behavior covered |
| --- | ---: | --- |
| LAN2-T01–T08 | 8 | Time-only projected changes, exact Unchanged conditions, current authorization, automatic convergence and preserved work |
| LAN2-B01–B14 | 14 | One-time coherent bounded batch, request order, authority, refusals and exact count/byte/requirement bounds |
| LAN2-U01–U10 | 10 | Dynamic dependencies, complete coherent reacquisition, atomic durable adoption, late lifetimes and native evidence variants |
| LAN2-R01–R12 | 12 | Retained observation limits, immutable concurrent calls, bounded capacity disclosure, polling and lifetime resource accounting |

[cases.json](cases.json) preserves inputs, actions, expected results, dependency
references, original scenario/gate citations and NOT_RUN fields.
[fixtures.json](fixtures.json) records the independent numeric fixtures and
boundary vectors. [binding-questions.md](binding-questions.md) indexes unresolved
observable bindings already identified by the cases. [freeze.json](freeze.json)
records artifact and input identities and the scope of design-only checks.

Concrete selectors, native clock/storage fault bindings and reachable typed
boundary fixtures still need evidence from their public behavior contracts.
Executor wiring must preserve these expectations and record unresolved bindings
as gaps. Individual same-revision reads do not substitute for the assigned
same-observedAt batch obligation. The cases retain separate native platform
evidence requirements; shared semantic coverage alone does not establish them.

The assigned physical-observation document remains a proposal and is used only
to identify questions and gaps. Its status and retirement policy remain
unresolved. This supplement freezes no expected distributed physical success.

The 25-Client resource calculation is arithmetic only. It is not a performance,
heap, platform or owner-acceptance result. Existing v1 timing and capacity gates
remain applicable; no new owner latency promise is invented here. No application
code, production service, Gradle task, native runtime or harness was executed for
this freeze. All behavioral outcomes remain unverified.
