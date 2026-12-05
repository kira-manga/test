# LAN authentication, delivery and process recovery — 16 November 2026

Reviewed integration on `implement/ukkera-pos-local`, based on `60be6335`.
This checkpoint qualifies the bounded scenarios below. Development Complete and
whole POS/device/owner acceptance are **not reached**. Existing installers still
contain `3d7b4ca4`; no installers or Actions were built for this integration.

## Changes and review

- Preserve the existing CURRENT result-candidate fence. After fresh authentication,
  retained CURRENT reuse now checks the exact SDK/physical owner and original
  identity without verifying the same bearer a second time in that callback.
- New LAN resource bindings obtain identity and the actual access/work expiry from
  one protected current-session read. The result is consumable once by the exact
  credentials and awaiting callback. Subsequent resource and result authorization
  still performs fresh current checks.
- Token verification and protected LAN projection, retained-result or capacity
  checks now share the same actual IMMEDIATE writer transaction. They retain
  native history, employee/session/device/policy checks, exact original identity,
  typed result proof and final peer/lifetime checks after native cleanup. No
  execution/financial commit path or native key-possession rule is relaxed.
- Ordinary READ reply correlation retains exact selector, identity, policy,
  authorization and payload bindings without treating an unrelated global journal
  advance as a changed projection. Snapshot/Pull/Batch retain strict cursor cuts.
- Each permitted fresh read attempt receives a new owned request carrier. The
  official serializer destroys encoded carriers; reusing one previously broke
  recovery after an undelivered read. Existing read-only attempt limits remain;
  Execute, Lookup and physical operations acquire no automatic replay.
- Interactive physical attachment waits for the actual cold journal-redelivery
  owner to settle and close, then repeats admission. Unknown close remains held.
  Previously, signing in during that ownership window permanently omitted the
  payment service from that UI session and recovery returned NOT_CONFIGURED.
- Registered-employee native import replay distinguishes the recording Master's
  device from the authorized remote Client. Genuine native admission origins,
  captured digest and chronological authority remain mandatory. This does not
  supply the separate founding-account additional-device supervisor proof (#108).

The payment harness observes existing Safe metadata: an active own cash-session
screen correctly does not list drawers. Payment mapping 1.0.8 corrected that
observable; 1.0.9 moves the unchanged independent native SQL assertions after all
three actual owners close, avoiding an observer-only SQLite exclusion failure.
The financial restart runner likewise inspects its ledger after native close.
Earlier failed inputs/results are preserved. These are self-authored supporting
tests, **not independent** frozen-case or device qualification.

## Combined regression and compilation

| Scope | Passed | Existing opt-in skips | Failures / errors |
|---|---:|---:|---:|
| Core database | 1,197 | 15 | 0 |
| RPC | 243 | 0 | 0 |
| Sales store | 613 | 0 | 0 |
| Inventory store | 183 | 0 | 0 |
| Catalog store | 401 | 0 | 0 |
| Sales domain | 149 | 0 | 0 |
| Selected gateway recovery/journal/cache | 101 | 0 | 0 |
| **Total** | **2,887** | **15** | **0** |

The gateway selection includes two genuine native cohost financial cold-recovery
cases. It is not the full gateway or FOOD campaign. The 15 skips are the existing
opt-in `RoomAuthenticationTcpFrozenSlicesTest` and `Dra09TcpNamespaceSupportingTest`
methods. Android `:apps:android:compileLocalTestingKotlin` and desktop
`:apps:desktop:compileKotlin` passed. Compilation does not establish native runtime.

## Genuine process scenarios

All use real production RPC, protected Room/history, paired identities and retained
journals in separate JVMs and isolated network namespaces. Linux software key/OS
stand-ins are explicit. Production source is identical across the final combined
run and payment 1.0.9 follow-up; that follow-up changed observation plumbing only.

| Scenario | Actual result |
|---|---|
| Two mounted authenticated Clients | PASS: both automatically observed three separate Master commits; six observations and three confirmed closes |
| Concurrent cash | PASS: two simultaneous counted pay-ins, exact replay/lookup, changed-body/stale refusals; each cash balance 111,400 minor units; one effect per original |
| Supplier payment over M/C1/C2 TCP | PASS: UNKNOWN capture/import/recovery, linked paid resolution, exact retries, foreign-original denial, cash 77,200 and one payout; both live updates and all closes; independent ledger checked after close |
| Partition/catch-up and metadata restarts | PASS: other Client updates during partition, reconnect/fresh authentication/catch-up/exact lookup, Client and existing-only Master restarts, locked before sign-in; seven confirmed closes |
| Unresolved supplier process recovery | PASS: actual Client SIGKILL exit 137 after durable pending original, fresh Client recovery, graceful Master exit/fresh JVM, same unresolved original and linked resolution; exact retries, cash 77,200 and one payout |
| Concurrent normalized stock — live | PASS: independent finalizers, exact originals/retries, stale refusal and last-stock contention; three zero-value sales, stock/value zero, unchanged cash 100,000 per Client, exact effect counts and three closes |
| Same stock history — fresh Master cold open | **FAIL:** actual existing-only Master returns UNRESOLVED for a rejected `sales.collection.stock/2` original; authorization/stock producer joins are missing |

The stock task therefore remains failed overall (#111). The final combined build
also retained the earlier payment observer SQLite-BUSY failure; payment 1.0.9
subsequently passed the whole case without production changes. Do not relabel the
original failed build as successful.

Five-second SDK authorization and native/physical deadlines are unchanged. Two
stock READ Success checks still reached that boundary and refused; bounded fresh
read recovery completed the live scenario. No universal latency bound is claimed.

## Remaining implementation and qualification

- [#351](https://github.com/ukkera/kmp-apps/issues/351): cold normalized refusal replay needs a finite typed proof for stale
  `ReplaceUnlockedOrder` and the actual losing last-stock `Begin`, including
  genuine earlier registered-device admission and exact native BEFORE/refusal
  effects. Existing order-reassignment proof is not applicable. Do not change the
  cold verifier's OPERATIONAL expectation or add an accepting key-only profile.
- [#107](https://github.com/ukkera/kmp-apps/issues/107) remains unimplemented:
  required legacy order/collection/return/exchange cash-work ancestors lack whole
  native BEFORE producer joins. Current finite CASH/configuration/financial
  support must not be mistaken for those joins.
- [#108](https://github.com/ukkera/kmp-apps/issues/108),
  [#109](https://github.com/ukkera/kmp-apps/issues/109) and
  [#110](https://github.com/ukkera/kmp-apps/issues/110) retain founding-account
  additional-device supervisor proof, foreign-Client catalogue policy/custody and
  broader FOOD/refusal/cold qualification respectively.
- Earlier intermittent NotConnected refusals occurred on **post-partition
  reconnect**, not initial connection. The final metadata and financial restart
  cases pass. Production-shaped bounded reconnect does not prove the original
  POS-specific cause; a bare-SDK experiment did not establish it either.
- Paid retail/refund/FOOD breadth, whole frozen LAN/retention, installed platforms,
  hardware keys/peripherals and owner acceptance remain with their existing tasks.
  The supplier SIGKILL occurs after a durable pending boundary; the Master restart
  is graceful. These do not establish power-loss durability or a Master SIGKILL.

Preserved native files, test inputs, source hashes, complete commands, XML and failed
and successful process logs are retained locally. Source and all POS Issues remain
in `ukkera/kmp-apps`; existing packaging/workflow execution remains in
`kira-manga/test` for the later installer stage.
