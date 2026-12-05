# Setup closure retirement — supporting STC wiring

Prepared on 11 November 2026 before execution. The independent frozen expectations
remain [STC-S04/S05](../freezes/session-terminal-cleanup-v1/cases.md): retired
contexts cannot disclose private presentation, old callbacks cannot reopen a
successor, and original protected pending records remain intact. Existing retained
row recovery expectations in [RR2-04/05](../freezes/local-setup-retained-row-read-v2/expectation.md)
remain unchanged.

The implementer added three bounded controller methods in
`LocalSetupClosureRetainedDraftSupportingTest` using its existing controlled
session and gateway fixture. They exercise immediate draft/result retirement,
retired callbacks, a delayed response from a cancelled provider, the successor's
in-flight busy flag, retained original ID and stale navigation input. The original
five methods keep all assertions/expected values; their draft-edit calls now pass
the actual fixture navigation token. Deferred hooks affect only the three added
methods. No frozen packet, expected outcome, production provider or durable
storage is replaced.

This is implementer harness wiring to existing independent expectations, not a
new independent review or full STC qualification. Native storage, master commit,
actual revocation, process restart, complete private-canary census and owner
acceptance remain outside these controlled slices. No execution result is claimed
in this pre-execution record.
