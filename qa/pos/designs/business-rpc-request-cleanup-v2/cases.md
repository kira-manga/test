# Frozen cases — version 2.0

All expanded IDs and results are in [results.csv](results.csv); every result is
NOT RUN. Exact fixture constants and expansion axes are in
[fixtures.json](fixtures.json). `T` is Read (`R`), Execute (`E`) or Lookup (`L`).
Paired cases also expand over each independently captured peer type `P`.

## Shared fixture and observation rules

C-52 requires exactly 52 bytes for every Read/Execute/Lookup carrier. All
copy/content/clear assertions in every template apply to all 52 byte positions.
A prefix comparison or transformed shorter input cannot satisfy an assertion.
The 15 templates, barriers, expected statuses and 99 case variants are preserved
from version 1.0; only the independently specified carrier length is corrected.

Caller A contains exactly 52 bytes of `0x41`; caller B contains exactly 52 bytes
of `0x42`. Mutation of caller A, where requested, replaces its bytes with
`0x43`. A cleared witnessed owned copy contains 52 zero bytes. All credentials
are synthetic. `C0` denotes equal existing public request coordinates; `I000`
through `I255` denote exact distinct retained request identities. Equality of
coordinates never means equality of request objects or cleanup ownership.

Fresh requests are live: `isDestroyed=false`, `isCleanupComplete=false`.
Retirement is terminal use denial. While an accepted borrow remains held,
`isDestroyed=true` is compatible with `isCleanupComplete=false` and a pending
`awaitCleanup()`. Successful cleanup waits and `isCleanupComplete=true` mean all
accepted borrows have returned and owned copies have been cleared. No assertion
substitutes `isDestroyed` for completed cleanup.

`BORROW_ENTERED(n)` is emitted by an entered synchronous borrow body, after its
synthetic contents are checked. That body cannot return before the separate
`BORROW_RELEASE(n)` barrier. Inspect its witnessed alias immediately after
`BORROW_RETURNED(n)` or `BORROW_THREW(n)`. No suspended borrow body is assumed:
the coordinating actor explicitly releases the blocked synchronous body.

`READY(actor)`/`GO` launch competing public operations only after every actor is
ready. Record actual claim results, retirement returns, retained admission
results and cleanup/wait/drain outcomes. A pending check requires the task to
have entered the operation and reached its observable waiting state under the
controlled scheduler. It is not inferred from absence of output after a sleep.

Borrow refusal means the borrow body runs zero times. Failed claims produce
zero claimant-work entries. Callback denial/fault/cancellation never becomes a
business success because cleanup succeeds. Inspect all exact request references
and caller arrays at each checkpoint; record identities and booleans without
logging credential contents. Supporting callback work/disclosure counters are
controlled witnesses, not proof of genuine business authorization.

Every case ends by retiring/awaiting each remaining live owned request. Fault
cases retain their failed state and do not invent an unspecified recovery path.

<a id="brc-001"></a>

## BRC-001 — caller copy and independent peer

- Axes: `T × P` (nine cases). Fixture: request A of type T captures caller A;
  independent request B of type P captures caller B at the same C0 coordinates.
- Actions: mutate caller A to `0x43`; borrow each request; return both borrows;
  retire/await A; borrow B again before retiring B.
- Expected: A borrows 52 `0x41` bytes; B borrows 52 `0x42` bytes. Borrowed copies
  are distinct from callers and each other, and are zero at return. Retiring A
  completes A only; B remains live and its later borrow still returns `0x42`.
  Caller A stays `0x43`, caller B stays `0x42`. Final cleanup completes both.
- Layer/mapping: supporting L1; C-B/C-C, O-I, Q-S (Q-SEC-08), T-R (T32).

<a id="brc-002"></a>

## BRC-002 — terminal invalidation during an accepted borrow

- Axes: T (three cases). Fixture: one live request with caller A.
- Actions: hold borrow 1 at BORROW_ENTERED; retire the request; enter a cleanup
  waiter; attempt a new borrow and callback claim; inspect borrow 1; release it.
- Expected before release: `isDestroyed=true`, `isCleanupComplete=false`;
  cleanup wait pending; new borrow body count 0; claim false. Borrow 1 remains
  exactly `0x41` throughout its held body. At return its copy is zero, then the
  wait succeeds and cleanup is complete. Caller A remains `0x41`.
- Layer/mapping: supporting L1/L5; C-B, O-I, Q-3, T-R (T32).

<a id="brc-003"></a>

## BRC-003 — two accepted borrows and return ordering

- Axes: T × `normal|first_throws` (six cases). Fixture: distinct borrow copies
  1 and 2 from one request, both held at their entry barriers.
- Actions: retire; enter a waiter; release borrow 1, normally or with the exact
  synthetic fault `BORROW_FIXTURE_FAULT`; keep borrow 2 held; then release 2.
- Expected at first return/fault: copy 1 is zero; copy 2 remains `0x41`;
  `isCleanupComplete=false`; waiter pending. The first fault is preserved as a
  fault, not converted to success. After return 2, both copies are zero and the
  cleanup wait succeeds. Caller A remains `0x41`.
- Layer/mapping: supporting L1/L5; C-B, O-I, Q-3, T-R (T32).

<a id="brc-004"></a>

## BRC-004 — empty retirement and repeated completed waits

- Axes: T (three cases). Fixture: live request with no accepted borrow.
- Actions: retire twice; successfully await cleanup three times; attempt a
  claim and borrow after each completed wait.
- Expected: terminal and complete are both true after initial retirement;
  repeated retirement/waits are safe. Every later claim is false; every later
  borrow body count is 0. Caller A remains `0x41`; no private work/disclosure.
- Layer/mapping: supporting L1; C-B/C-C, O-I, T-R (T32).

<a id="brc-005"></a>

## BRC-005 — cancellation of a cleanup waiter

- Axes: T (three cases). Fixture: held borrow; retired request; waiters W1/W2
  both observably awaiting cleanup.
- Actions: cancel W1; inspect owner/W2/borrow; release the borrow; await with W3.
- Expected: W1 exits cancelled, not successful. Owner cleanup is unaffected:
  complete false, W2 pending and held copy `0x41` before release. The copy is
  zero at return; W2 and W3 successfully observe completed cleanup. Caller A
  remains `0x41`; cancelling W1 creates no new claim/use authority.
- Layer/mapping: supporting L1/L5; C-B, O-I, Q-3, T-R (T32).

<a id="brc-006"></a>

## BRC-006 — two callbacks claiming one exact request

- Axes: T (three cases). Fixture: one decoded request; callbacks C1/C2 reach
  READY before GO. Hold the successful claimant's borrow/work at entry.
- Actions: release both claims; let the loser finish refusal while the winner
  remains held; inspect the exact request; then release/finish the winner.
- Expected: exactly one claim true and one false; either callback may win.
  Loser work/disclosure count is 0 and its refusal does not retire/clear the
  winner's request. While held, the winner's request remains live and copy
  `0x41` intact. Winner completion cleans that exact request; no later claim.
- Layer/mapping: supporting L1/L5; C-C, O-I, Q-3, T-R (T09/T32).

<a id="brc-007"></a>

## BRC-007 — expiry boundary and claim/expiry ordering

- Axes: T × `pre_threshold|expiry_first|claim_first|concurrent` (12 cases).
  Fixture: retained input captured at monotonic 0 ms; synthetic caller A.
- `pre_threshold`: run ordinary reaping at 29,999 ms. Expected: unclaimed
  request stays live/retained and a borrow is permitted. Return that borrow;
  advance to 30,000 ms and reap. It is then retired and completes cleanup.
- `expiry_first`: at 30,000 ms reap an unclaimed request before claiming.
  Expected: terminal/complete true, claim false, work/disclosure count 0.
- `claim_first`: claim before reaping; hold the claimant's borrow; reap at
  30,000 and 60,000 ms. Expected: age never retires/takes the claimed request;
  it remains retained, live and `0x41` intact. Owner use remains available
  until its own retirement. Only claimant completion releases cleanup.
- `concurrent`: at 30,000 ms release claim and reaping through READY/GO.
  Exactly two outcomes are allowed: successful claim owns the still-live
  retained request until its cleanup; or expiry retires first and claim fails
  without work. No successful claim may have its held copy cleared by expiry.
- Layer/mapping: supporting L1/L5; C-B/C-C/C-D, O-I, Q-3, Q-S (Q-SEC-07).

<a id="brc-008"></a>

## BRC-008 — every successful claimant owns cleanup

- Axes: T × `admission_denied|capacity_unavailable|work_fault|caller_cancelled|
  cleanup_cancelled` (15 cases). Fixture: successful exact claim plus a
  previously accepted borrow held under that owner's custody.
- Actions: produce the selected controlled exit cause; begin owned cleanup;
  enter a cleanup/drain observation before releasing the held borrow. For
  `cleanup_cancelled`, cancel the caller only after cleanup waiting is observed.
- Expected while held: retirement denies later claims/borrows; terminal true,
  complete false; held copy `0x41`; cleanup cannot be reported finished. Release
  makes the copy zero and the successful claimant finishes that exact cleanup.
  Denied/unavailable variants perform zero business work/disclosure. Fault
  retains `WORK_FIXTURE_FAULT`; cancelled variants retain cancellation. No
  cause becomes business success or destroys an independent request.
- Layer/mapping: supporting L1/L5; C-B/C-C/C-D, O-I, Q-3, T-R (T09/T32).

<a id="brc-009"></a>

## BRC-009 — equal coordinates do not resurrect an old request

- Axes: T × P (nine cases). Fixture: independent requests A(T)/B(P), same C0,
  separate caller A/B credentials. Successfully claim and complete A.
- Actions: claim/borrow A again; successfully claim B; hold B's borrow; retire
  A again while B is held; inspect B; finish B's own cleanup.
- Expected: A remains terminal/complete; A claim false and borrow body 0,
  regardless of B's existence. B can own only B; A's repeated retirement never
  clears B's `0x42` copy. No A disclosure/work resumes. B clears at its return;
  both caller arrays remain unchanged and both exact cleanups complete.
- Layer/mapping: supporting L1/L5; C-B/C-C/C-D, O-I, Q-S (Q-SEC-08).

<a id="brc-010"></a>

## BRC-010 — exact capacity includes incomplete terminal inputs

- Axes: T (three cases). Each case executes the following two independent
  fixture phases, with exactly 256 retained inputs and an input-257 attempt.
- Old-input phase: claim I001..I255; leave I000 unclaimed with a held accepted
  borrow. Reap at 29,999 ms: I000 remains live. Reap at 30,000 ms: I000 becomes
  terminal/incomplete. Reap at 60,000 ms: all 256 remain retained; input 257
  is refused, work/disclosure count 0. Release I000; after completed-cleanup
  maintenance/admission recheck, retained count is 255 and one replacement
  input is accepted, restoring 256. Other claimed inputs remain unaffected.
- Young-input phase: reset to 256 claimed retained inputs at age 0; hold an
  I000 borrow and retire I000. Input 257 is refused while I000 is incomplete.
  Release at 1,000 ms; explicit completed-cleanup maintenance/admission recheck
  permits exactly one replacement before the expiry threshold. Count returns
  to 256. No background-pruning timing is asserted.
- Expected in both phases: no active copy is force-cleared; caller arrays stay
  intact; no completed-cleanup signal precedes the last accepted return.
- Layer/mapping: supporting L1/L5; C-B/C-D, O-I, Q-S (Q-SEC-07), Q-R (Q-RES-11).

<a id="brc-011"></a>

## BRC-011 — final shutdown waits for an exact retained census

- Axes: T × `all_unclaimed|all_claimed|alternating` (nine cases). Fixture:
  256 retained inputs, rotated R/E/L beginning with T, each with a held borrow.
  Claimed/unclaimed counts are respectively 0/256, 256/0 or 128/128.
- Actions: retire decoder and begin final shutdown at age 0; try input 257;
  inspect every exact request; release unclaimed borrows one at a time;
  retire each claimed request while its borrow stays held; release those
  borrows one at a time.
- Expected initially: input 257 refused; retained count 256; final shutdown
  pending. Unclaimed requests become terminal/incomplete; claimed requests
  remain live/incomplete. Every held copy stays `0x41`. Each completed unclaimed
  cleanup releases exactly its identity, leaving 0, 256 or 128 retained
  claimed inputs. Claimed retirement alone releases none. Each final claimed
  return clears its copy and releases exactly one identity. Only after all
  256 exact cleanups complete may final shutdown succeed with count 0.
- Layer/mapping: supporting L1/L5; C-B/C-C/C-D, O-I, Q-3, T-R (T09/T32).

<a id="brc-012"></a>

## BRC-012 — retained admission racing decoder retirement

- Axes: T × `admission_first|retirement_first|concurrent` (nine cases).
  Fixture: 255 claimed retained inputs, one free slot; candidate input X of T.
- `admission_first`: admit/claim X and hold its borrow before decoder
  retirement. Expected: census includes X (256 total); final shutdown stays
  pending after the other 255 owners finish, with exactly X retained.
- `retirement_first`: observe decoder retirement return, then attempt X.
  Expected: refusal, no X work/disclosure or accepted borrow; initial census
  remains 255 and may drain only after those 255 exact owners finish.
- `concurrent`: release X admission and retirement through READY/GO. X is
  either refused, or exactly retained and accounted for until completed
  cleanup. If an accepted X is retired before claim, claim must fail and X
  must complete cleanup before successful release. If claim succeeds first,
  hold X's borrow: shutdown must await its owner. Never admit a new retained
  input after observed retirement; never report success while accepted X's
  cleanup is incomplete. Release X only through its exact owner's cleanup.
- Layer/mapping: supporting L1/L5; C-C/C-D, O-I, Q-3, T-R (T09/T32).

<a id="brc-013"></a>

## BRC-013 — failed cleanup remains retained

- Axes: T (three cases). Fixture: one retained input; a declared controlled
  owned-cleanup fault `CLEANUP_FIXTURE_FAULT`, distinguishable from cancelling
  a waiter. The fault binding must be recorded before execution.
- Actions: request retirement; observe failed owned cleanup; request final
  shutdown; inspect exact retained identity and subsequent shutdown outcome.
- Expected: terminal true, complete false; the failed exact request remains
  retained (count 1). Neither failed cleanup nor shutdown reports successful
  release. Later claim/borrow is refused and private work/disclosure count 0.
  A cancelled waiter alone must not be used to manufacture this owner fault.
  No retry/recovery behavior absent from the contract is assumed.
- Layer/mapping: supporting L1/L5; C-B/C-D, O-I, T-R (T32).

<a id="brc-014"></a>

## BRC-014 — accepted callback accounting includes owned cleanup

- Axes: T × `cancel_during_work|cancel_during_cleanup` (six cases). Fixture:
  one accepted successful claimant with a held accepted borrow; count 1.
- Actions: stop callback admission and begin callback drain; cancel at the
  selected observable work/cleanup checkpoint; hold the borrow through the
  claimant's cleanup; then release it.
- Expected while held: accepted accounting cannot be released, drain remains
  pending, request complete false, copy `0x41`. Cancellation cannot stop owned
  cleanup or create business success. Only after return/zeroing/completed
  cleanup may accounting become 0 and drain succeed. Original cancellation
  remains the callback outcome; no new claims/use/disclosure are permitted.
- Layer/mapping: supporting L1/L5; C-B/C-C/C-D, O-I, Q-3, T-R (T09/T32).

<a id="brc-015"></a>

## BRC-015 — refused successful claims still prevent false release

- Axes: T × `admission_denied|capacity_unavailable` (six cases). Fixture:
  successful claimant, a held accepted borrow, controlled admission refusal;
  no accepted business callbacks after refusal.
- Actions: begin the claimant's exact cleanup; retire decoder and request final
  shutdown while the owned borrow remains held; then release the borrow.
- Expected: refusal performs zero business work/disclosure. Zero accepted
  business callbacks does not imply empty custody: exact retained count 1,
  terminal true, complete false, copy `0x41`, final shutdown pending. Borrow
  return clears the copy; claimant completes cleanup; retained count becomes
  0 and final shutdown may succeed. Caller A remains `0x41`.
- Layer/mapping: supporting L1/L5; C-B/C-C/C-D, O-I, Q-3, T-R (T09/T32).
