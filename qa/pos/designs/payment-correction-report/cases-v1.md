# Frozen cases — version 1

All money below is EGP. `fixtures-v1.json` stores exact integer minor units
(100 minor units = 1 EGP). Each case starts independently. No case is executed.

## PCR-REP-01 — original close and linked cash explanation

**Sources:** original acceptance register, “Cash, shifts and custody”
`CASH-03/04/10`; “Payments, unpaid service and delivery” `PAY-10`; operational
specification §§4.2, 4.3 and 9; domain blueprint §§4.6/4.7.
**Layers/profiles:** L2/L3/L4; N1/N2. Fixture: `PCR-F-CASH10`.

1. Capture the submitted original close and its immutable cut. Open the next
   independently counted session. Obtain a branch report as the authorized
   reconciliation reader before the correction: linked correction count **0**.
2. Commit the fixture's linked 10.00 card→cash classification correction. Refresh
   through the actual local report path and separately reread original documents
   and ledgers from durable storage.
3. Assert exactly **1** distinct linked correction, amount **10.00**, original
   method card, corrected method cash, with the fixture's original payment,
   sale, close and collecting session references. Preserve the original cashier;
   identify the later correction actor/time separately.
4. The original close still shows opening **1,000.00**, cash received at its ledger
   cut **5,000.00**, change **400.00**, refunds **200.00**, pay-in **100.00**, pay-out
   **150.00**, safe drop **3,000.00**, expected **2,350.00**, count **2,360.00**,
   variance **+10.00**, retained float **500.00**, closing safe transfer **1,860.00**,
   and original tender classifications cash **4,600.00**/card **4,000.00**.
   Counts, cut, attestation and original records are unchanged.
5. Explain that the original cash was received in the original custody and was
   recorded as card. The fixture's **10.00** explanation accounts for the original
   **+10.00** variance; `10.00 − 10.00 = 0.00` is an explanatory residual, not a
   replacement for the submitted variance. Do not invent a new expected count,
   corrected submitted count, expense, employee debt or current collection.
6. Apply all common zero-effect assertions in the fixture. The next session's
   opening/expected cash stays **500.00** and new actual collections are **0.00**.

## PCR-REP-02 — exact fractional external reclassification

**Sources:** acceptance `PAY-01/03/10`, `TAX-09`; operational specification
§§4.1/4.2/9; domain blueprint §§4.6/4.7. Quality plan §2, invariants 3/5/6.
**Layers/profiles:** L2/L3/L4; N1/N2. Fixture: `PCR-F-EXT2735`.

1. Read the original close, then commit one linked **27.35** card→wallet correction
   and refresh the authorized local report.
2. Original classification totals stay available as cash **125.50**, card **99.99**,
   wallet **5.01**, sum **230.50**. The original expected/count **625.50** and
   variance **0.00** are unchanged.
3. The separate correction expresses card **−27.35**, wallet **+27.35**, total
   classification delta **0.00**. When the report exposes a separately identified
   combined reconciled classification, it must be cash **125.50**, card **72.64**,
   wallet **32.36**, sum **230.50**. These are exact conserved amounts, independent
   of the unresolved period policy; the case does not require a new aggregate view.
4. Paid sales remain **230.50**, sale count **3**, original collection count **4**,
   linked correction count **1**. The current session stays **100.00**. Apply all
   common zero-effect assertions; there is no external charge/refund request,
   fictional cash/change, bank-authorized claim or explanation of a cash variance
   that did not occur.

## PCR-REP-03 — source period, posting period and closing cut

**Sources:** acceptance `CASH-09/10`, `PAY-10`, `TAX-09`; operational specification
§§4/4.3/9; domain blueprint §§4.6/4.7/4.9. Quality plan `Q-RES-12`.
**Layers/profiles:** L2/L3/L4; N1/N2. Fixture: `PCR-F-CASH10`.

1. Use Cairo time and the fixture's 04:00 operational cutoff. The original payment
   at **2026-11-03 03:59:58 +02:00** belongs to business day **2026-11-02**, with
   actual/tax-document date **2026-11-03**. Its close is submitted at **03:59:59**.
   The later correction at **04:00:01** belongs to posting business day
   **2026-11-03**, with its source business day still **2026-11-02**.
2. Before the correction commits, the original close has **0** linked corrections;
   after a fresh report includes its committed source checkpoint, it has **1**.
   Source ID, source cashier/custody/date and later actor/date stay distinguishable.
   No event is inserted below the original closing cut or moved into the next
   cashier's original collections.
3. In a branch view containing both periods, discover that single correction
   exactly once, with **10.00** classified from card to cash and no new money.
   Original-collecting-session and later-posting-time filters must not silently
   relabel those facts. A next-session actual-collection view remains **0.00**.
4. Test selected period endpoints and their documented inclusion rule against
   the fixture timestamps; no omitted/duplicated correction across a complete
   partition. Exact category sums assigned to the separate periods are held
   pending `PCR-DEC-01`. Do not pass that policy decision by choosing one behavior
   during wiring. The immutable close and zero-effect assertions are unconditional.

## PCR-REP-04 — duplicate delivery, lost response and restart

**Sources:** acceptance `PAY-10`, `REL-02/04/10`; domain blueprint §§5.1/5.2/6;
quality plan `Q-RES-02/09`, §5 “Required command expansion for every business scenario”.
**Layers/profiles:** L2/L3/L5; N4/N5. Fixture: `PCR-F-EXT2735`.

1. Commit the correction, drop its response, retry the identical operation ID and
   payload, restart the local master/client, authenticate afresh and recover the
   original result. Also redeliver a report-change notification and repeat report
   refreshes. Observe **1** correction identity/row, not one row per notification,
   request or restarted collector. Original counts and PCR-REP-02 amounts persist.
2. Submit changed correction content under the same operation ID: reject as
   identity conflict; no second correction or changed amount. A different actor
   cannot adopt that operation merely by knowing its ID.
3. At an injected pre-commit storage failure, no committed correction or report
   success exists: original classification remains **125.50/99.99/5.01**, correction
   count **0**. At failure after durable commit, recover count **1** and the exact
   PCR-REP-02 linked adjustment. An unresolved result is not a successful zero-row
   reconciliation. All original documents and common zero effects remain intact;
   allowed rejection audit evidence is not a financial effect.

## PCR-REP-05 — report scope, related records and private fields

**Sources:** acceptance `OWN-02/03/07`, `TAX-07`, `CFG-03/06`; company policies
§§1/2; domain blueprint §§4.9/6; quality plan `Q-SEC-01/04/08`.
**Layers/profiles:** L2/L3/L4/L5; N1/N2. Both fixtures; reset between variants.

1. The explicitly granted branch reconciliation reader can see the required
   linked summary and variance explanation. The fixture denies raw payment
   references, private evidence, customer contact and export. Check the serialized
   report, linked drilldown, subscription update, safe error and cached UI against
   all private canaries: **0** occurrences. No unauthorized related-record fetch
   may reveal them. A summary read grant cannot implicitly grant export/download
   of raw details or evidence. Check ordinary UI sharing/notifications where exposed.
2. A current-session-only cashier on the next session gets only that authorized
   session summary (**500.00** for the cash fixture; **100.00** for the external
   fixture; new collections **0.00**). Guessing the other cashier's original close,
   payment, correction or evidence ID does not grant historical access.
3. Repeat through direct requests, drilldown, subscriptions and a privileged
   cursor/cache reused by another identity. Unauthenticated, kitchen-only,
   wrong-branch/company/organization and unadmitted/retired-device callers receive
   no protected report amount, correction row, payment detail or identifying error.
   A requested branch ID cannot override the authenticated account's scope.
4. Denied reads/exports change none of the business documents, counts or ledger
   balances. Security audit entries may be appended without private canaries.

## PCR-REP-06 — active authorization and sensitive cached views

**Sources:** acceptance `CFG-05/06`, `OWN-02`; company policies §§1/2; domain
blueprint §6; quality plan `Q-SEC-03/04/06`, `Q-NAV-06/07`.
**Layers/profiles:** L2/L3/L4/L5; N1/N2/N7. Fixture: `PCR-F-CASH10` plus its
synthetic local policy/session variants; no central service execution.

1. Under locally activated policy **1**, the granted reconciliation reader obtains
   the permitted corrected report. A recorded pending policy **2** is visibly
   pending, not already active; permission **1** remains the local authority.
2. Activate local policy **2**, which revokes the report grant. Requery, open a
   captured report/correction link, refresh an existing subscription, export and
   reuse the old scoped cursor: protected data is denied/invalidated with **0**
   protected frames or private-canary occurrences after activation. The old token
   does not preserve revoked authority. No fixed number of rejected audit entries
   is required; their business effect is **0**.
3. Independently expire/revoke the session, disable the account, retire the device
   and switch users on the same admitted device. Recheck the applicable authority
   before showing a protected report; keep original payment/correction attribution
   intact. A restored UI route is not continuing authorization.
4. Original close/count/variance, the **1** committed correction and all business
   balances remain unchanged by access loss. Revocation cannot retroactively make
   an already delivered authorized export unreadable; it must prevent new access.

## PCR-REP-07 — local freshness, partitions and recovery coverage

**Sources:** acceptance `PAY-01/10`, `REL-01/03/04/09`; company policies §§2/8;
domain blueprint §§4.9/6; quality plan `Q-RES-04/08/09/14`, §2 invariants 1/7/11.
**Layers/profiles:** L2/L3/L4/L5; N1/N2/N3/N4/N5. Fixture: `PCR-F-CASH10`.

1. With WAN unavailable and no standby, a current local master report includes
   **1** committed correction and the exact PCR-REP-01 facts. No bank/cloud call or
   remote acknowledgement gates the read. Local source freshness and pending
   remote synchronization are distinct; local success is not a central-total claim.
2. Capture a report checkpoint before the correction (**0** corrections), then
   commit the correction while dropping the client update. The old view identifies
   its actual checkpoint and incomplete/stale state; it cannot claim to include
   the correction. Refresh/pull through the real local path repairs the missed
   change to **1** correction without changing the original close. If reconciliation
   cannot reach the committed checkpoint, retain an explicit verification gap.
3. Partition the client from the master. Its captured data remains honestly stale
   and protected; it cannot present a new locally finalized correction/collection.
   On reconnection reauthenticate/recheck grants and refresh to the committed
   checkpoint. Current cash stays **500.00**, with actual collection delta **0.00**.
4. For a supported local backup/restore, a complete checkpoint after the correction
   restores **1** linked correction, original actors/documents/counts and exact
   amounts. A backup only from before the correction restores its actual earlier
   cut (**0** corrections) and discloses possible missing later evidence; it cannot
   claim a complete current report or rerun the old payment to fill a gap. Restore
   sessions require fresh authorization. Unsupported/unrun restoration stays a gap.

## Common observation and completion record

For every required variant, record case/version, actual local platform and role,
source revision, authenticated identity/grant, observed report/source checkpoint,
fresh durable original-document and ledger rereads, exact outcome, and verification
gaps. Observe zero effects in fixture `common_assertions`; do not infer them solely
from a command response or a report total. Mark report-period acceptance pending
`PCR-DEC-01`, and device/owner acceptance separately. No frozen expectation may be
weakened during executor wiring.
