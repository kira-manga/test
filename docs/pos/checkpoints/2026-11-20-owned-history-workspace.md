# Owned history workspace streaming and cleanup

The [workspace checks](https://github.com/ukkera/kmp-apps/issues/363) bind
the frozen CHB-W01 stream and selected CHB-W02 cuts to the genuine original
read owner. The Linux fixture uses software-backed native custody, production
Room, and the production encrypted temporary workspace.

The fixture streamed 1,048,589 bytes and checked each byte and EOF. Both
cancellation cuts occur after 32 completed chunks, once during append and once
during replay. Each cut left zero scratch directories after owned close. A
controlled directory-create refusal produced native unavailable and retained no
scratch directory. Fresh custody completed the full stream after each cut.
The original receipt and history digest survived the actual closed read and
the Master reopened operational.

The first run passed 35 distinct checks with zero failures, errors or skips.
These include the new native stream case, 32 existing cold-memory and membership
checks, and two existing G513 input checks. The successor added the controlled
create refusal and passed the same native case again. The [binding](../../../qa/pos/native-cold-workspace-stream-supporting-v1.json)
records the exact cuts and limitations.

The G513 input tests generate 32,832 original request bodies. Native execution
still needs actual paid originals and the frozen chronology bound to the real
writer. Larger cold histories, measured resource budgets and remaining in-flight
I/O and close faults stay open under [#280](https://github.com/ukkera/kmp-apps/issues/280).
