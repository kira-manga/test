# Paired-device actor allocation ledger format — characterization v1

Frozen 12 November 2026, before the ledger moves from Android-only code into the
shared JCA source set (Android and desktop). Developer-authored (**not
independent**, owner instruction). Expected values were rendered by
`render_expected.py` directly from the byte layout, not by running the Kotlin
implementation. Harness: `adapters/app-gateway/src/jvmTest/.../PairedActorAllocationFrozenTest.kt`.

Synthetic inputs only: scope/device `…000011`–`…000014`, device binding
commitment `0123456789abcdef` ×4, actors `…000021`/`…000023`, allocations
`…000022`/`…000024`.

| ID | Expected observable |
|---|---|
| PAA-01 | Ledger journal/key IDs derive from the device binding only: `4987d816-df10-38b9-b54e-79c6a205af50` / `bafad834-0a52-566d-541b-9c40932bd770`. |
| PAA-02 | Actor records derive their journal ID, key ID and binding commitment exactly as rendered (sequence 1 and 2). |
| PAA-03 | Empty ledger encodes to 373 bytes, SHA-256 `28d74b43…cb7e46`; the two-record ledger to 837 bytes, SHA-256 `c07fb9e8…6accfe`. |
| PAA-04 | Decoding returns the exact state; one trailing byte or a different device binding is refused. |
| PAA-05 | Revision gaps, sequence gaps, duplicate actors, altered record bindings, reserved-identifier reuse and swapped ledger journal/key IDs are refused. |

Passing preserves Android persisted bytes across the move. It does not qualify
native key custody, Master Current, actor authorization or owner acceptance.
