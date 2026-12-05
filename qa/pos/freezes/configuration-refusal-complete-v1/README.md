# Complete configuration-refusal recovery extension

Version: `configuration-refusal-complete-v1`; scope #35/#51, warehouse,
external tender and supplier only. This separate extension follows
[LOCAL-CONFIGURATION-REFUSAL-RECOVERY.md](../../contracts/LOCAL-CONFIGURATION-REFUSAL-RECOVERY.md)
and the unchanged request/authority/custody requirements of
[LOCAL-CONFIGURATION-STALE-ORIGINAL.md](../../contracts/LOCAL-CONFIGURATION-STALE-ORIGINAL.md).

The earlier stale-only design's **CFG-022 retirement-unsupported recovery
expectation is historical and superseded** for warehouse retirement by this
explicit capability extension. Its frozen files remain unchanged. Genuine
unsupported subtypes/history continue to remain held.

[cases.md](cases.md) defines 12 bounded groups; [fixtures.json](fixtures.json)
provides 21 literal public-handler fixtures and four separate native recovery
obligations. The semantic inputs, assertions and expected results are
`READY_FOR_FREEZE`. Every case is `NOT_RUN`; public wiring and genuine native
original custody are `UNBOUND`. Synthetic fixture JSON is never native proof.

Freeze this version before separate wiring/execution. Record tested revision,
platform/minimum OS, actual binding and outcome without weakening these oracles.
Required non-device implementation/integration failures cannot be deferred to
device testing in #63. Follow
[OWNER-DEVICE-VERIFICATION.md](../../requirements/OWNER-DEVICE-VERIFICATION.md)
and [AGENTS.md](../../AGENTS.md). Central services remain held. No new owner
decision is needed to freeze these semantics; platform and authentic-custody
binding gaps remain explicit.
