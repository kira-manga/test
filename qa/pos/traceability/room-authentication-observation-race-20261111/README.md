# Stored-authentication observation races — 11 November 2026

This test-only successor wires the existing
[STC-S10/S11](../../freezes/session-terminal-cleanup-v1/cases.md) auth/client
observables to genuine Room authentication and the public client root. It adds
controlled scheduling barriers around actual endpoint results. No Current or
Denied response is fabricated, and production code and frozen expectations are
unchanged. [Declared source/observable binding](preexecution-binding.json).

One schedule commits genuine logout after credential acquisition but before the
workflow's second current-session observation. The other additionally cancels
the UI caller after the second real Denied result is observed but before delivery.
Both check the old root's local lifecycle **before any additional endpoint call**
can conceal a missed retirement, then verify token denial, an independent account,
the grouped service and selected business rows. No financial request is submitted.

The earlier [four-method actual-auth record](../room-authentication-client-retirement-20261111/README.md)
retains its exact execution source and separate full-database/TCP results. This
successor changes only test fixture visibility and optional delivery scheduling,
and adds two supporting methods. It does not supersede earlier XML/source hashes.

## Execution

The declared selection completed successfully on **11 November 2026** in
**1m49s**: **six methods / two suites, zero failures/errors/skips**. Both new
observation/cancellation race methods and all four original stored-authentication
methods passed. Source and frozen-input hashes still matched the pre-execution
binding; relevant sources did not change during execution. The original four
method bodies/wrapper and all production/dependency files are unchanged.

Tested source is `ec99a2490a25f92261a9530ede35d68d332b9cd9` plus the exact
new race class and optional test-fixture gates declared in the binding.
[results.json](results.json) retains command, method names and XML hashes.
Raw reports remain local. This is a focused run; the earlier **1,073-method**
full database and separate **ten-method** TCP results remain bound to their
earlier source. No full-database or native/package rerun is claimed here.

From `apps/pos`, using the project JDK 21 toolchain:

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationObservationRaceFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationClientRetirementFrozenSlicesTest' \
  --console=plain
```

The observation gates are opt-in test-only scheduling; the unchanged four
methods exercise the ordinary path. Inner `finally` blocks release held delivery
even if an assertion fails. The cancellation variant deliberately lets the true
Room denial reach the gateway despite caller cancellation; it does not establish
that a transport must deliver a response canceled before it is observed.

The controlled schema-7 fixture, synthetic initial provisioning/JCA keys/peers/
clocks and empty intent journal remain. Delivery barriers are controlled test
scheduling, not a qualified transport. Complete STC fixtures, populated private
resources/financial originals, native custody/history, RPC authentication,
crash/restart, platform and owner acceptance remain unqualified. No native budget,
authority, journal/wire/schema, production service or financial identity changes.
