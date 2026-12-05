# Same-Host trust refresh and explicit readmission — 19 November 2026

POS consumes official [P2pKit `0.8.0-rc13`](https://github.com/p2pKit/P2pKit/releases/tag/v0.8.0-rc13) and invokes the running Host's public [`reloadTrustFromStore()`](https://github.com/p2pKit/P2pKit/blob/v0.8.0-rc13/docs/rpc/security-and-deployment.md#refresh-host-trust-after-an-external-commit) after the complete native trust transaction. Withdrawal closes the removed peer while unchanged connections and application scopes survive. A failed reload retires the retained owner; it cannot silently reconstruct a serving Host or retain withdrawn pins. Startup-only stale-set reconstruction remains separate.

The unchanged genuine Master/two-Client pending-payment readmission scenario now passes. Client2 remains Current on its same connection through Client1's withdrawal and readmission. Client1 closes its original role/journals/target, reopens the same target existing-only, completes fresh authorized readmission and signs in on a new published binding. Its old protected sessions remain revoked, and its exact pending payment/Start originals survive. UNKNOWN application, linked native PAID resolution, exact retries, foreign-original denial, both automatic UI updates and all three native closes pass. Independent final read-only ledger observation confirms cash 77,200 minor units and one payout of 22,800, with one original/result/effect set per operation.

Two further integration failures were selected and corrected before that pass:

- Native readmission source qualification repeated the complete custody/journal proof for each decrypted protected row inside an already guarded bounded task. Both private callers now retain per-row keys, AEAD, original watchdog and retirement checks while the complete fresh custody/pin proof remains before and after the task, before delivery. The original 16-row/128-chunk/1-MiB limits and native deadline are unchanged.
- The RPC trust projection accepted only initial revision-zero receipts. It now joins every actual native terminal receipt and immutable admission event, validates the exact predecessor lineage and complete current protected census, then selects the latest admitted original. Missing, duplicate, cyclic, changed or unjoined origins fail closed. Descriptive receipt commitments do not grant membership.

Primary source review covers owner cancellation/settlement, actual receipt eligibility, canonical predecessor and current-census comparison, and disposal on failed native postcheck. No journal/wire/schema, signing identity, employee permission, native/SDK deadline or original financial ID changes.

## Verification

- Unchanged `lan-device-readmission-supporting-v1.0.0`: complete genuine TCP pass, all 22 required markers, including final ledger and confirmed closes.
- Two new actual native/SDK/Room trust tests: repeated r0/r1/r2/r3/r4 reinstatement and distinct replacement, exact pins/originals and operational existing-only cold reopen. Sixteen existing readmission DATA tests also pass.
- Final combined checkpoint: **2,126 passed, zero failures/errors, 39 classified skips** across 259 suites. Security: 589 passed / 24 native-OS skips; database: 1,271 passed / 15 TCP opt-in skips; full RPC: 243 passed; focused readmission UI: 23 passed.
- `:apps:android:compileLocalTestingKotlin` and `:apps:desktop:compileKotlin` passed on the same production/test source.

The native-OS skips are Mac Keychain and Windows DPAPI/AES checks; TCP skips are the existing `RoomAuthenticationTcpFrozenSlicesTest` and `Dra09TcpNamespaceSupportingTest`. They are not passes. The genuine readmission process scenario ran separately with its exact checked-in mapping and unchanged assertions.

Focused reproduction from `apps/pos`:

```sh
./gradlew :core:database:jvmTest --tests '*DeviceReadmissionRpcTrustNativeSupportingTest'
./gradlew :adapters:local-rpc:jvmTest
```

The original RUI process harness is `LanGenuineProcessEndpoint` / `LanGenuineProcessExecutor`, using [`lan-device-readmission-supporting-v1.json`](../../../qa/pos/lan-device-readmission-supporting-v1.json). The new native projection cases use [`rpc-readmission-trust-native-supporting-v1.json`](../../../qa/pos/rpc-readmission-trust-native-supporting-v1.json).

New native/process evidence is self-authored, **NOT independent**, on Linux SOFTWARE custody/key stand-ins. It is not an installed Android/Windows/macOS, hardware-key, nine-pair, whole frozen campaign or owner-acceptance result. The two simple device-history cold tests alone do not establish mixed financial readmission cold qualification. Subsequent [#278 four-stage process verification](2026-11-19-device-trust-cold-history.md) now covers that named shared scope on the same production source. The historical intermittent post-partition `NotConnected` cause remains unproven. Previously delivered installers predate this increment and are unchanged.

Earlier failed rc12 whole-Host reconstruction, rc13 exit-70 native source attempts and revision-zero projection failure remain preserved as history; none counts as passing evidence. The specific native exclusion enum for those exit-70 attempts was not observed; the read-only profile exposed redundant custody work.
