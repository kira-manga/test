# Shared password KMP checkpoint — 28 October 2026

**INCOMPLETE / NOT OWNER-READY.** [Exact ownership and evidence](SOURCE-AND-OWNERSHIP.json).

Source `ac518677d35afb6ac935ef8135586b590b7d9ca12888c19ffd59ab2706206420`:

- **PASS:** eight unchanged portable password regressions on JVM and Android host,
  plus the unchanged JVM reflection case: 17 executions, 93.776s.
- **PASS:** production gateway JVM, Desktop and Android local-testing compilation,
  372.278s. Both runs have matching before/after source snapshots.

`ProtectedLocalPasswordHasher` now owns input/binding checks, bounded two-slot
admission, compatible credential-v1 framing, protected-HMAC workflow, verification,
rehash decisions and buffer ownership. Android/JVM retain JCA/entropy adapters;
iOS retains CommonCrypto/entropy. Public constructors and stored credentials are
compatible. A separate source reviewer checked the extraction before execution.

The eight cases were relocated without changing their inputs/assertions/expected
results; their original designer is historical/unknown. Real native crypto with a
synthetic pepper is **not** OS-key qualification or new independent acceptance.
iOS, protected storage, process recovery and installed devices remain unverified.
The two earlier security table-expectation failures and obsolete database throttle
fixture are not fixed, weakened or passed by this focused selection.

The d2 SDK UInt-clock correction and exact instrumentation pins are integrated.
Fresh source materialization completed once. Real producer `83629f948e944789a93bcfe419bc512d`
then stopped at **HOST_MEMORY_RESERVE** during Apple compilation. Its source,
outputs and failure remain intact; no SDK receipts or operational RPC were obtained.
Do not rerun the materializer or reuse this consumed tree as fresh source.

Common backup orchestration, genuine admission/policy-codec reuse, shared SDK
ownership/RPC and UI attachment replacement are separate staged work, not this
verified cut. Automatic challenge-readback versus initial RPC routing remains an
explicit SDK integration gap; no fabricated session or forced-login shortcut is accepted.

[The full register](REQUIREMENT-STATUS.csv) retains 105 features, all 141 original
scenarios and 79 gates: 318 local/mixed NOT_RUN, seven central-only deferrals, zero
complete requirement passes. No local obligation is dropped. No new APK or device
run is claimed. Central implementation **and verification remain HELD**.
