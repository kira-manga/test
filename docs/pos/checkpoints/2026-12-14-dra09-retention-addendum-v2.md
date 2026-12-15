# DR-A09 Reply Retention Addendum V2 & `#88` Resolution — 14 December 2026

This checkpoint documents the closure of [#88](https://github.com/ukkera/kmp-apps/issues/88) under the
owner-approved [OWNER-RPC-RETENTION-ADDENDUM.md](../../../qa/pos/requirements/OWNER-RPC-RETENTION-ADDENDUM.md)
without modifying, weakening, skipping, or reclassifying the original frozen
`Dra09OfficialRpcBridgeSupportingTest`, `Dra09TcpNamespaceSupportingTest`, or the historical `DR-A09-03`
failure record.

## 1. Root Cause of the Shared `retainedPayloadBytes` Counter Discrepancy

As mathematically proven in [2026-11-15-lan-retention-investigation.md](2026-11-15-lan-retention-investigation.md),
official P2pKit (`0.8.0-rc12`) accounts for **both** (a) the Host's cached terminal reply body AND
(b) transient RPC writer / protocol outbound send allowances inside the single `retainedPayloadBytes`
diagnostic counter:

- **Historical TCP discrepancy (`359,583 -> 250,033`, exact delta `109,550 B`)**:
  `2 × wire(15,357) + 1,024 = 31,738 B` (RPC writer allowance) `+`
  `4 × wire(15,357) + 16,384 = 77,812 B` (protocol send allowance) `= 109,550 B` exact.
- **Intermittent CI loopback timing observations in hosted run `49164862006`**:
  - Attempt 1 (`job 151242004116`) failed on
    `dra0904BridgeAcceptanceFailureWithholdsReceiptAndKeepsOriginalRecoverable`
    (`Dra09OfficialRpcBridgeSupportingTest.kt:195`).
  - Attempt 2 (`job 151260489455`) failed on
    `dra0903BridgeWithoutConsumerWithholdsReceiptAndReturnsValidatedData`
    (`Dra09OfficialRpcBridgeSupportingTest.kt:171`) with `expected:<251071> but was:<250033>` —
    an exact delta of **`1,038 B`** (transient send-allowance tail releasing asynchronously after
    `bridge.execute(...)` returned, cleared on attempt 3).

The POS bridge (`LocalMasterClientRpcBridgeV1`) and official P2pKit `callWithAcceptance` do **not**
prematurely transmit a Receipt or evict cached reply bodies when acceptance is withheld or fails; the
observed drop is strictly transient send-allowance accounting inside P2pKit's shared counter. Any future
upstream separation into distinct `cachedReplyBytes` vs `inFlightSendAllowanceBytes` belongs in
`p2pKit/P2pKit` per `AGENTS.md`.

## 2. Separately Versioned Addendum Verification (`Dra09ReplyRetentionAddendumV2SupportingTest`)

Per `OWNER-RPC-RETENTION-ADDENDUM.md`:
1. Original frozen `Dra09OfficialRpcBridgeSupportingTest` and `Dra09TcpNamespaceSupportingTest` under
   `**/independent/**` remain **100% untouched** (zero lines altered).
2. `Dra09ReplyRetentionAddendumV2SupportingTest` wires real official P2pKit Host/Client + Noise +
   `callWithAcceptance` to a real Room v10 `AtomicMasterStore` (`StoreFixture`) across all three
   tests, warming connected-Host session/transport leases (`~234 KiB` non-reply-body floor) via a
   fail-closed `lookup` before sampling `baselineBytes`, and verifies:
   - **Withheld Receipt retention, fail-closed lookup & cold Master reopen**: waits for transient send
     allowances to settle, proves `quiescentRetained - baselineBytes >= 4,096 + 4,096 B` (permanent
     `RpcHostRequestRecorder` allowance plus the cached serialized reply body, ruling out premature
     eviction against the ~234 KiB Host floor), holds `1,500 ms` confirming strictly constant retained
     bytes, verifies unknown `OperationId` returns `LookupReply.AbsentAtCurrentWriter` and revoked
     actor returns `LookupReply.Deferred(AUTHORIZATION_DENIED)`, verifies live `lookup` recovers the
     exact committed result with zero re-execution (`executeCount == 1`), and closes/reopens the
     on-disk Room v10 `master.db` confirming post-reopen recovery preserves the exact committed record.
   - **Receipt-isolated cached reply-body release**: runs with real `StoreFixture`/`AtomicMasterStore`
     backing, waits for send-allowance quiescence *inside* the acceptance callback before Receipt is
     sent (`quiescentBeforeReceipt - baselineBytes >= 4,096 + 4,096 B`), then verifies transmitting
     official Receipt releases the full single serialized reply body (`± 1,024 B`) leaving only the
     permanent `4,096 B` `RpcHostRequestRecorder` allowance above `baselineBytes`.
   - **Concurrent body-accounting isolation**: executes acknowledged, withheld, and failed-acceptance
     calls concurrently behind a quiescence barrier while all three serialized reply bodies are
     retained above `baselineBytes + 3 × 4,096 B` (`allThreeBodiesAboveRecorder >= 12,288 B`), releases
     only the acknowledged Receipt, proves `ackReleasedDelta` matches a **single** reply body lease
     (`expectedSingleBodyBytes ± 1,024 B`, both lower- and upper-bounded so 0-, 2-, or 3-body eviction
     fails closed) while `remainingTwoBodiesAboveRecorder` retains **both** unacknowledged serialized
     reply bodies (`2 × ackReleasedDelta ± 1,024 B`, constant across a `1,000 ms` hold), and recovers
     both unacknowledged operations from durable Room v10 state with zero re-execution. Note that
     `retainedRecords` retains completed call tombstones even after Receipt releases a reply body, so
     body release/retention is proved via baseline-subtracted settled `retainedPayloadBytes` deltas.

## 3. Verification Boundary & Limitations

- **Scope qualified here**: Non-device hosted JVM qualification on `kira-manga/test` (`pos-targeted-ci.yml`).
  Initial merge PR `#719` (`e6acb2f1c0`) passed hosted run `49203251793` (`18/18` jobs); follow-up
  audit remediations (`#720` and baseline-subtracted body-accounting follow-up) back all three tests
  with real `StoreFixture`/`AtomicMasterStore`, cold reopen, quiescence barriers, and baseline-adjusted
  single-body / remaining-body bounds.
- **Known test-environment boundaries**:
  - `Dra09ReplyRetentionAddendumV2SupportingTest` runs over `Dra09OfficialRpcFixture` in-memory loopback
    (`transportReconnect = false`) with real Room v10 persistence (`StoreFixture` / `AtomicMasterStore`).
  - `Dra09TcpNamespaceSupportingTest` requires Linux network-namespace opt-in
    (`POS_DISPOSABLE_TCP_NAMESPACE=true`) and is explicitly skipped (`8/8`) in standard hosted
    `pos-targeted-ci.yml` runs.
  - Multi-device real-LAN retransmission/reconnect and owner acceptance remain tracked separately in
    [#61](https://github.com/ukkera/kmp-apps/issues/61) and [#63](https://github.com/ukkera/kmp-apps/issues/63);
    hosted JVM completion is **Development Complete**, not Owner Acceptance Complete.
