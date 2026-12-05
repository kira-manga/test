# Desktop pairing target close outcome

One verified failure boundary of [#274](https://github.com/ukkera/kmp-apps/issues/274).
On c4686e781, the first close reported a key-provider failure. The second
returned success because the Desktop pairing target set its local closed flag
before native cleanup. The previous cleanup also released the target's file
lock after the key close failed.

The Desktop target now retains the original close failure and reports it on
every subsequent close without repeating a native close. The exact unresolved
key and dependent lock stay owned. Known successful close releases the lock.
The same cleanup path covers failure during target preparation or reopening.

The supporting regression uses real Desktop target files and file locking
with an injected software-key close failure. It observes one native close
attempt, the same error for both callers, denial of original access and
reopening, and unaffected close and reopening of a separate target. The
failed pre-fix run and its original files are preserved.

80 focused security, database and RPC checks passed with zero failures,
errors or skips. Desktop compiled. On the same code a genuine isolated Master
and two paired Clients ran discovery, refused a different-key Host, signed in,
received the live update and confirmed all four process closes. The read-only
census contained only the four intended Master command results.

Platform-native provider failure, additional exact SDK teardown cases and
pending retirement-waiter verification remain separately open in #274.
