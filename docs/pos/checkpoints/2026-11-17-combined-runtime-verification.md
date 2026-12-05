# Combined runtime verification — 17 November 2026

> **Scope update — 18 November 2026:** the owner confirms development-only status,
> no production deployment and no historical production payment data. Recovery of
> nonexistent production V1/V2 records is not applicable; #107 closes for its
> implemented and verified supported ancestor scope. Existing formats, genuine
> development fixtures, current unresolved-operation recovery and REL-08 remain
> required. See [the compatibility scope decision](../planning/DEVELOPMENT-ONLY-COMPATIBILITY.md).
> The source-specific results and earlier blocker text below are preserved as history;
> they are not changed into new test passes. Packages/runtime bytes are unchanged.

Reviewed source: `46b89828ea133d9d5f7f802f2fa5546bbe3c31a6` on
`implement/ukkera-pos-local`. Production code is unchanged since `70c87400`;
subsequent changes contain documentation and test-only connection diagnostics.

The final combined command completed successfully. Its selected module tests were
executed afresh, followed by five sequential genuine process scenarios. These are
**self-authored supporting tests, NOT independent or complete frozen-case acceptance**.
The process fixtures use Linux SOFTWARE native custody, synthetic data and the
ordinary production authentication, Room, RPC, business and journal services.

## Selected module results

| Module | Passed | Existing opt-in skips | Failures/errors |
|---|---:|---:|---:|
| Database | 1,205 | 15 | 0 |
| Local RPC | 243 | 0 | 0 |
| Sales store | 629 | 0 | 0 |
| Inventory store | 183 | 0 | 0 |
| Catalogue store | 401 | 0 | 0 |
| Sales domain | 161 | 0 | 0 |
| Selected gateway recovery/journal checks | 102 | 0 | 0 |
| **Total** | **2,924** | **15** | **0** |

There were 2,939 total methods across 367 suites. The opt-in skips remain skips;
they are not passing tests. Process-runner results below are separate from JUnit
counts. Android LocalTesting and desktop compilation were up-to-date against the
same production sources previously compiled successfully; this does not claim
that cached compilation executed afresh.

## Genuine process scenarios

Cash and stock values below are recorded integer minor units unless an explicit
currency amount is given.

| Scenario | Observed result |
|---|---|
| Master + two Clients, stock and cold replay | Exact original results, retries, changed-body/stale conflicts and contention passed. Three actual zero-total sales ended at stock 0/value 0/reserved 0, with each own cash ledger 100000. All three processes confirmed close; existing-only native Master reopened OPERATIONAL and recovered the same originals and cardinalities. |
| Master + two Clients, supplier payment | UNKNOWN recovery, fixed linked resolution, exact retries, foreign-original denial, live SAFE observations and one payout passed. Cash 77200 and original cardinalities were inspected only after all three native closes. |
| Master + two Clients, concurrent cash | Both independent ledgers ended at 111400. Same-original replay/lookup, changed-body conflict and stale refusal passed; all three processes confirmed close. |
| Two continuously mounted Client sessions | Both original UI subscriptions observed three separately retained Master updates: six update markers. All three processes confirmed close. |
| Master + one Client, financial process restart | UNKNOWN original was durable before real Client SIGKILL137. Existing-only Client restart, fresh authentication and Master restart preserved the original identity and unresolved evidence. Linked resolution/application produced one payout and cash 772 EGP; surviving/restarted owners confirmed native close. |

No authorization timeout or DeadlineExceeded was recorded in the stock case.
Its maximum observed read-authentication duration was 3.331338 seconds. This is a
measurement on this topology, not a latency guarantee for real hardware or other
histories. No deadline or current-authority condition was relaxed.

Separate checks on identical production code passed:

- Metadata partition/reconnect, automatic updates during the cut, coherent missed
  update catch-up, exact original lookup, Client/Master JVM restarts, fresh current
  authority and all seven native closes. See the
  [connection investigation](2026-11-17-connection-refusal-investigation.md).
- Actual foreign-Client native force/readback followed by SIGKILL before ACK,
  existing-only same-ID three-process recovery, exact-result and denial controls,
  one payout and further native Master cold reopen. See the
  [native-resolution checkpoint](2026-11-17-foreign-client-native-resolution.md).
- The unchanged FOOD original, wrong-literal Pending and fresh AlreadyApplied
  cases, with exact originals/retries/current authority, money cardinalities and
  OPERATIONAL cold reopen. See the
  [FOOD checkpoint](2026-11-17-food-refusal-cold-verification.md).

## Remaining requirements

[Legacy-history #107](https://github.com/ukkera/kmp-apps/issues/107) remains blocked
for retired V1/V2 positive physical reservation-source qualification. Current V3
journals, a source digest or caller-created backing cannot establish that original
authority. A genuine original build/native issuer and complete historical source
fixture are needed. Whether an old deployed dataset exists remains unanswered;
no requirement is silently waived. Modern verified mixed-history support is retained.

The historical intermittent POS post-partition `NotConnected` cause remains
**unproven**. Current recovery passes; the corrected 14-second SDK partition control
also reconnects. Healthy duplicate-identity refusal is a separate observed SDK
mechanism and is not a diagnosis of the historical POS failures. No speculative
production transport patch was added.

These results do not complete every financial route, whole frozen LAN/retention,
real installed-platform/key-policy, iOS, peripheral or owner campaign. SOFTWARE-key
simulated cold boots are distinguished from actual OS/key-process restart. Product
Development Complete and Owner Acceptance Complete are not claimed. Preserve
uncertain originals and use synthetic data for the separate test-installer campaign.
