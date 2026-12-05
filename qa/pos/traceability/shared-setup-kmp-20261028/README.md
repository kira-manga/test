# Shared setup KMP checkpoint — 28 October 2026

**INCOMPLETE / NOT OWNER-READY.** [Exact sources, ownership and results](SOURCE-AND-OWNERSHIP.json).

The same source `7154d99064fb3ddaca4dc083b31a31c9a82da90996c1ba7d18bdbcb8607e97bb`
passed gateway JVM/Desktop/Android compilation (222.005s), the unchanged frozen
STOP-policy slice on JVM and Android host (51.388s), and 526 unchanged selected
pricing/inventory/sales/UI regressions (75.801s). All before/after source snapshots match.

The first two compiler failures are retained: `LocalInputLine.copy` was invalid
for a non-data class, then the moved coordinator needed explicit return types and
a calls-in-place lock contract. Both were corrected; no expectations were changed.

## Actual implementation and limits

- Setup/employee workflows, private state, uncertain recovery, durable intentional
  STOP and existing-only launch handling are now common. Android retains genuine
  acquisition/close ownership and supplies only the native seams.
- Common client publication fences stale sign-in and clears secrets. Role is
  presentation, not authority. Native owners must withdraw on actual invalidation.
- Opening allocations have paged review and explicit ZERO omissions. This does
  not remove the 16-positive-slice receipt bound or complete larger/later/bulk opening.
- Pairing preparation has exact known-unsigned recovery and symmetric ID reservation;
  this is not actual device admission or operational RPC.
- SDK 67 source/observer changes are integrated, but the real producer failed the
  Apple Int/UInt clock call. Consumed source/evidence are preserved. The d2 correction,
  native target/admission and common RPC work are not included in this tested cut.

## Independence, coverage and remaining work

The sole new method is unchanged executor wiring from independent frozen LCR-004
Variant C / ALCR-027 stopped-role expectations. Fake byte retention proves only
that common STOP-policy slice; full cases, actual disk/fsync, process restart,
Room/native/LAN and Android/iOS/Desktop integration remain **NOT_RUN/UNVERIFIED**.
Original designers and the separate wiring owner are recorded; no new oracle was
derived by the implementer. The 526 historical methods remain regressions, not
independent complete-workflow acceptance.

[The complete register](REQUIREMENT-STATUS.csv) retains 105 features, all 141
original scenarios and 79 gates: 318 local/mixed NOT_RUN, 7 central-only deferred,
zero complete requirement passes. No feature or local part of a mixed case is
dropped. Earlier two security expectations and the obsolete database throttle
fixture remain blockers; this selected run does not pass or conceal them.

No current-source APK or installed-device result is claimed. The last package is
the older 12:40 cut, not this refactor. Central implementation **and verification
remain HELD**. Use the current handoff for continuing staged work.
