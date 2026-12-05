# Different-agent review and admission — required, not yet granted

This packet is authored by the former designer **after freeze**; the author cannot approve it.
Write any review/disposition in a new directory assigned by the lead. Do not alter this sealed
candidate or the frozen design. Corrections require a new wiring version preserving this one.

## Reviewer checks

1. Verify `SOURCE-SEAL.json`, `SHA256SUMS`, the complete frozen design manifest and unchanged
   actions/assertions/oracles/fixtures. Confirm there is no inferred expected value from source.
2. Review the two read-boundary exceptions and the compaction inventory limitation in
   `READ-INVENTORY.json`; explicitly accept/reject the wiring provenance. Do not retrospectively
   describe this executor as source-blind or perfectly allowlisted.
3. Confirm all 68 / 144 / 202 anchors, original 141-row references, required variants, ALL4,
   both modes, every platform/role/network/failure requirement and all 14 open dependencies
   survive. Five partial slices must never become four complete-case passes.
4. Review internal Room friend/source compilation feasibility without production, guard,
   visibility, registry or build-file edits. Source compatibility is **NOT_RUN**, not assumed.
   Actual generated KSP Room implementation and production crypto/security dependencies are
   required; no handwritten schema, SQL seed or substitute verifier is admissible.
5. Inspect every concrete native/run binding separately before use. This packet supplies none.
   Evidence hashes/DTOs/status enums cannot qualify roots, key custody, freshness, clocks,
   exclusive writer capacity, named-human approval, authenticated peers or OS supervision.
   Independently establish that the canonical DB path is the owner's bound storage instance;
   neither an absent file nor matching UUID fields establishes that native-to-file relationship.
6. Confirm exact F-PKG and BF-A01/A02/BF-A07 behavior decisions precede any valid/invalid native
   run. BF-A04's chosen policy remains unchanged; do not substitute constructor defaults or
   treat two duration checks as the five-failure/600-second policy. BF-A14 capacity is unresolved.
7. Verify fail-closed behavior for missing bindings, path aliases/preexisting DBs, uncertain
   storage, factory failure, cancellation and close failure. No deletion/reset or retry of an
   uncertain pool; process reaping must be actual and independently supervised.
8. Check observation retention/redaction: no raw secret, canary/hash-of-canary, token, signature,
   artifact content, provider exception text or transcript in emitted evidence. Preserve setup
   failures and earlier component observations. Native process kill may prevent a final return;
   an admitted runner must durably record progress/failures without claiming missing output passed.
9. Ensure the private harness return withholding and coroutine barrier are accurately labelled.
   Neither is a real lost LAN response, process restart, native load/capacity or power-fault proof.
10. Pin actual implementer ownership from evidence, full source manifest, compiler/runtime,
    native components, fixtures, network isolation and reviewed wiring for each future run.

## Lead admission remains separate

Even an accepting source review does not authorize compilation/integration/execution. The lead
must allocate the single heavy slot and a new isolated run directory, choose an explicitly
local-only command (never the historical full/central verifier), and state which slice inputs
and paths are admitted. No central services, real data/payments, package publication or network
dependency work are authorized by this packet.

An actual installed UI/transport runner, native artifact provider and synthetic data preparation
remain additional work, not hidden TODO implementations provided here. No readiness or full-case
acceptance can be inferred from compilation, a blocked setup, or these component observations.
