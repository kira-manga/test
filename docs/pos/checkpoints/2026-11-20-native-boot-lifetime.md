# Native boot and lifetime compatibility

Android retains its numeric boot representation and original installation
policy bytes. The shared desktop profiles retain typed Windows and macOS
boot identities. The ordered boot ledger keeps its exact ordinal on the same
boot and advances once on a genuinely new one. Conflicting and rolled-back
chains refuse. The desktop observers check the current kernel boot on both
sides of elapsed-time sampling and retire on an unavailable or regressing
observation. They do not derive boot identity from a process or wall clock.

On `8ce4f66cd`, all 44 unchanged compatibility and recovery checks passed.
The selected cases include Android legacy vectors, typed desktop boot chains,
software-native existing-only reopen, bounded throttle recovery after a
controlled boot change and refusal of stale authentication. Android security
compilation was up to date for the same source.

This verifies the named shared format and lifetime implementation. Native OS
reboots and installed owner testing remain separate, as does native iPhone/iPad
composition. No production or frozen test source changed. [Issue #230](https://github.com/ukkera/kmp-apps/issues/230)
· [Native target work](https://github.com/ukkera/kmp-apps/issues/248)
