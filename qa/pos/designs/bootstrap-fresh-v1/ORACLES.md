# Common frozen oracles, fixtures and execution expansion

All statuses are NOT_RUN. Money below is integer EGP minor units (100 minor = EGP 1); quantities are exact decimal strings. Tax/charges/limits are SYNTHETIC explicit configuration, not merchant/legal defaults. These numbers were derived here from requirements and fixture arithmetic, never from application output.

## O-01: independent observations and rejected no-effects

At each mutating boundary take an authorized baseline, execute, then read through a new independent committed-state view. Check logical records, original actor, operation identity/result, cash, stock/value, reservations, entitlement, policy/authority revision, audit and destination-scoped outbox. Do not use the system's calculated totals as the expected oracle.

Rejected command: zero new sale/payment/refund/stock/cash/opening/supplier/authority/grant effect; zero consumed entitlement or receipt number; zero business-effect outbox or physical peripheral action; no partial active configuration/import. Prior committed facts remain byte/semantically stable. A safe denial audit, throttle counter, stable rejection result, protected diagnostic or discarded staging row is allowed/required as appropriate; distinguish these from business mutation. Do not demand a completely unchanged database or journal when security auditing is required. A rejected POS command never reverses an external physical payment.

Pre-commit failure: either no command effects or a provable durable commit recovered under the same ID. No success without durable effects. Post-commit/lost-reply: exactly the original committed effects and original actor; same logical IDs/totals; no new physical instruction. Different payload or actor with the same ID must not overwrite/re-execute. Count logical effects, not arbitrary implementation-specific table rows.

Read denial: no protected fields in list/direct ID/subscription/export/cached render/error/diagnostic. A hidden button is not evidence. No returned caller-supplied role/actor/branch is trusted. Paired device, human, service, recovery and central-principal contexts are distinct.

## O-02: mandatory variants

Each cases.json variant profile is expanded into explicit run records before execution. The actions/numbers of the case are the payload; do not replace them with a trivial no-op.

| Profile | Required variants and observations |
| --- | --- |
| MUT | V0 valid exact result; V1 direct unauthorized/unauthenticated/wrong branch-company-organization-owner request; V2 zero/negative/overprecision/overflow/missing related ID as applicable; V3 stale revision/approval/policy; V4 same ID and payload serial retry, changed payload under same ID, then same retry after restart; V5 two simultaneous same-ID submissions and two distinct conflicting IDs; V6 cancellation before submission, during unresolved request, and after durable commit; V7 failure before commit and after commit before reply; V8 lost request/reply/reordered duplicate plus fresh operation lookup; V9 logout/switch/permission revocation/process restart during pending work. Apply O-01 to every denial. Distinct-ID conflicts get a serializable result, not automatic transport deduplication. |
| AUTH | Bad credential/wrong account/device/scope; expiry/reset/disable/revocation; restart-persistent throttle; concurrent and lost refresh replies; offline logout; account move; late responses after switch; no invented operation-ID contract for login. Exact auth policy below. |
| READ | Authorized projection; unauthorized direct ID/list/export/subscription/cache/error paths; revoked/stale cursor/token; malformed/oversized input; reconnect/new session; no protected flash. |
| LIFE | Cold no-WAN start; ordinary UI logout/close; crash/reopen; explicit stop/resume; two simultaneous launchers; missing key/storage/permission; active versus stopped/draining/sealed/retired/recovery role; same versus approved new epoch. |
| BACKUP | Valid coherent copy/restore; missing/truncated/tampered/wrong-key/wrong-scope/wrong-mode/incompatible copy; duplicate chunks/ACK loss; resume/cancel; failure before and after durable transition; explicit delegation/revocation; independent device/key/session; known stale cut and unknown tail. |
| MANUAL | Named physical platform, language, role, device/peripheral, denial/revocation and restart; witnessed exact business reconciliation. Emulator/build-only evidence does not pass. |

Not every AUTH/read action has a business operation ID; the public contract must identify its rotation/session/idempotency mechanism (BF-A04/A07). No test may fail a valid implementation merely for different candidate procedure names. Semantic outcomes and conserved values remain fixed.

Inputs for V2: Money 0, -1 when a positive amount is required; minor "9223372036854775808"; quantity "-1", "0", "0.0000001" when precision allows at most six digits; fractional serialized count "1.5"; wrong currency USD; invalid unit kg for a unit-only SKU; NaN/infinity/exponent abuse; malformed/empty domain ID; missing branch; existing other-branch related ID. Barcode leading zeros are VALID. A counted zero float can be legitimate if explicitly supported; never conflate that with a negative float. Test zero float separately and resolve its supported contract; no invented positivity rule for opening cash.

Cancellation is not rollback after commit. Cancelled UI/navigation cannot delete an original payment, issue, import or opening. Unsupported rollback has to explain recovery; no hidden second ID. Fault points: before authenticated dispatch, after validation, during transaction, after durable commit before response, before/after client receipt, before/after backup chunk checkpoint, and before/after handover seal/activation. Use barriers/fault schedules, not sleeps. Without a reliable injection surface mark the variant unexecuted rather than weaken the point.

## O-03: platforms, networks, modes and activity coverage

- ALL4 = restaurant, cafe, clothing, supermarket, separate company profiles under one synthetic organization. No restaurant-only rollup.
- ALL-MASTER/ALL-CLIENT = Windows, macOS, Android, physical iPhone, physical iPad. Verify each production SQLite driver/secret store. Core login → stock check → sale → same-branch return → drawer close has all 25 ordered master/client pairs, plus one-device protected-adapter runs on each master.
- N1 = no WAN/central, healthy LAN/master. N2 = N1 plus no standby. N3 = only one client partitioned while another continues; no central fallback. N4 = duplicate/reorder/lost reply/concurrency. N5 = process/OS/storage faults. N6 = local transfer/recovery/old-master isolation. N7 = already-authenticated synthetic configuration/revocation package, not a fake central server. N8 = simulated peripheral fault; real hardware has a separate L6 run.
- N0 connected-central variants are CENTRAL_HOLD, not substituted by a localhost fake service. Local network reachability can be healthy without central reachability.
- Every financial MUT uses N2, N4 and N5 at minimum. Applicable revoked-session/mode-boundary checks cannot be dropped.
- REAL-INSTALL cases use the actual onboarding artifact. Downstream track substitutions must be labelled PREPROVISIONED-QUALIFICATION, never pass installation.
- TRAIN and SYNTHETIC-LIVE each require actual production persistence/services. At least one RPC client and one protected local adapter per activity exercise mode denial and recovery; full critical pairing matrix remains required.

## O-04: versioned identity/authority fixture

Fixture F-ID-v1: O-QA holds C-REST/R1,R2; C-CAFE/C1,C2; C-CLOTH/T1,T2; C-SUPER/S1,S2. O-OTHER/C-OTHER/X1 provides hostile foreign references. Each principal/account is branch-specific.

Human Hana QA has a different account, verifier and grant set in every branch (in R1 cashier; in R2 quantity-reader only). Omar QA is the second cashier, owns a separate drawer. Nadia QA is the named delegated local setup/account/device administrator and recovery approver for the named branch and target only. Mina QA is a manager with bounded discount approval but NO master replacement delegation. KDS-QA is station-only service identity. A central company-head proof in a package is NOT a usable branch employee session. Handoff/receipt history uses human accounts, not device owners.

Each branch uses M-A current master, C-A/C-B clients, M-B approved optional target, D-U unadmitted, D-R retired and D-X foreign device. Generate/protect keys through the production identity facility; never copy private keys. Static IDs in fixtures.json are synthetic aliases, not a prescription for predictable production IDs.

Explicit qualification auth policy: one interactive session per account; access lifetime 900 seconds; renewable work lifetime 43,200 seconds, then local re-login; throttle after five consecutive wrong credentials for 600 seconds, reset through authorized local recovery; refresh rotation enabled. These are chosen synthetic configurable values, not hardcoded original requirements. BF-A04 blocks exact time/count variants if the public supported policy cannot express them; security invariants still cannot be waived. Credentials entered during activation are distinct non-production canaries; no preset credential is shipped in the offline package.

Explicit qualification permission policy: cashier sale/own drawer/same-branch ordinary return; no catalog publication/users/manage/recovery/cost export. Mina discount approval ceiling EGP 20 AND 10 percent, no self-approval. Named Hana may self-approve ONLY EGP 5 discount AND 5 percent; no write-off/policy/recovery. Nadia setup grant cannot grant herself company-wide reports. Missing optional discount approval limit stays UNCONFIGURED, never unlimited. Tax rate 0, no service/delivery charge for numeric setup fixtures; legal/fiscal capability remains unqualified.

## O-05: opening fixture F-OPEN-v1 (independent per activity)

All have EGP, Africa/Cairo, business-day cutoff 04:00, English and Arabic, explicit synthetic legal identity marked NOT_FISCALLY_QUALIFIED; no actual customer data. Input quantities are counted physical fixture quantities, not copied from an app-derived balance.

| Activity | Opening lines, exact unit costs | Expected stock value, minor | Logical stock identities |
| --- | --- | ---: | --- |
| Restaurant | bread 10 units × EGP 2; meat 1,500 g × EGP 0.04/g | 8,000 | bread, meat |
| Cafe | beans 2,500 g × EGP 0.40/g; milk 6,000 mL × EGP 0.02/mL; cups 30 × EGP 2 | 118,000 | beans, milk, cups |
| Clothing | selected blue-S 4 × EGP 125; blue-M 3 × EGP 150 | 95,000 | blue-S, blue-M only; no red-S |
| Supermarket | rice 12.5 kg × EGP 30/kg; bottles 24 × EGP 5 | 49,500 | rice, bottle |

Hana counted drawer opening = 100,000 minor; Omar separate drawer = 50,000. Their cash is not pooled. Opening supplier obligation = 30,000 minor under source MIG-OPEN-SUP-001, no invoice/receipt/purchase/payment fabricated. Zero sales/revenue/tenders/refunds and zero new purchase documents. Every imported logical source and opening record appears once after retry/resume; audit/source IDs preserved. Across the four separately scoped branches stock value sums 270,500 minor; opening cash 600,000 and migrated supplier obligations 120,000. This sum is an independent oracle, NOT permission for a cashier to read consolidated financial data.

Restaurant burger requires one bread + 150 g meat, sale EGP 100. Cafe coffee requires 20 g beans + 200 mL milk + one cup, sale EGP 60. Clothing blue-S sale EGP 200. Rice sale EGP 40/kg, bottle sale EGP 10. Prices tax-exclusive at configured 0%; no promotions or other fees. All merchant-defect food refunds below are explicitly authorized remedies, not assumptions about change-of-mind food returns.

Import source IDs and batch/operation IDs are stable independent of line order, transport incarnation, window reopen and local process restart. Same source under a different new import ID must not create a second opening. A deliberate adjustment is a new authorized ledger adjustment, not a replayed opening.

## O-06: TRAIN and LIVE comparison fixture F-FLOW-v1

Each row starts from its own F-OPEN state, with Omar untouched and no prior sale. Exercise through real installed UI and real production APIs/storage. Cash amounts below are received, change actually given and refund actually paid. Then counted close of Hana at the exact expected cash: variance zero; retain exactly EGP 100 and transfer the remaining actual cash to safe under one transfer ID/acknowledgement.

| Activity | Sale/fulfillment/refund actions | Stock after flow | Sale/refund/remaining entitlement (minor) | Hana before closing disposition / transfer |
| --- | --- | --- | --- | --- |
| Restaurant | Two burgers; send both; start/ready/serve; receive 25,000, give 5,000 change; refund ONE served portion 10,000 | bread 8; meat 1,200 g; no refund ingredient restoration | sale 20,000; refund 10,000; entitlement one portion 10,000 | 110,000 / 100,000 |
| Cafe | One coffee; send/start/ready/serve; receive 10,000, change 4,000; refund full 6,000 | beans 2,480 g; milk 5,800 mL; cups 29; no restock | sale 6,000; refund 6,000; entitlement zero | 100,000 / 90,000 |
| Clothing | One blue-S; receive 25,000, change 5,000; inspect and return sellable, refund 20,000 | blue-S 4; blue-M 3 | sale 20,000; refund 20,000; entitlement zero | 100,000 / 90,000 |
| Supermarket | Rice 0.75 kg + two bottles; receive 10,000, change 5,000; return ONE bottle sellable, refund 1,000 | rice 11.75 kg; bottles 23 | sale 5,000; refund 1,000; entitlement rice 0.75 kg/3,000 plus one bottle/1,000 | 104,000 / 94,000 |

Restaurant issued cost = 1,600 minor; Cafe = 1,400. Supermarket sale cost = 3,250, returned cost 500, remaining stock value 46,750. Clothing full return restores original value 95,000. Total sales minus refunds is respectively 10,000, 0, 0 and 4,000; cash closing is NOT mistaken for that revenue. Closed drawer retained custody is 10,000 in each branch; safe transfer is not revenue/expense.

Run the whole flow in TRAIN, switch to a separately provisioned clean SYNTHETIC-LIVE F-OPEN root, and assert LIVE remains exactly F-OPEN (zero sale/return/cash collection, original openings and stock). Then execute a fresh LIVE flow and compare to the same independent table. Do not copy TRAIN transactions, receipt counters, cash sessions, permits, pending operations, imports or backups into LIVE. Shared use of production behavior is verified by the executor's wiring/evidence, not inferred from visually similar screens.

## O-07: rich coherent backup fixture F-RICH-v1

Use a SYNTHETIC-LIVE restaurant branch with explicit recipe + packaged retail + non-stock service + deposit + purchasing capabilities. Other activities repeat baseline restore with F-FLOW. F-RICH is not a claim that all activity defaults enable every capability. Establish every listed state through real commands/configuration before backup, with a persistent stable ID per action.

1. Start F-OPEN restaurant; additionally open PACK with 10 units at cost 2,000 minor each and five tracked reusable containers at explicit zero opening cost (synthetic donated-container source). PACK selling price initially 5,000. Bread/meat initial stock value 8,000; PACK 20,000; containers zero; total 28,000.
2. Hana sells two PACK for 10,000, plus a separately receipt-linked refundable deposit of 500 (one entitlement, explicit deposit policy). Issue one tracked reusable container: branch on-hand 4, customer custody 1, cost zero; do not hide physical custody behind a non-stock SKU. Receive actual cash 10,500, no change. Deposit is a liability, not item revenue or a customer wallet.
3. Accept return of ONE sold PACK as sellable; restore original cost 2,000. Refund 5,000 remains DUE, with no actual payout. Remaining original goods entitlement = one PACK/5,000; deposit entitlement remains one/500. Create a pending exchange plan for replacement priced 8,000, restricted earmarked offset 5,000 and residual 3,000. Do NOT finalize replacement, consume offset, pay out or issue stock; cancellation must preserve refund due.
4. Send two burgers. Start portion A then cancel it as after-start waste; verify portion B never started and cancel before start. Bread 9, meat 1,350 g; one retained issue/waste cost 800, one exact reversal; no duplicate negative issue.
5. Create one paid-unsent burger at 10,000 with explicit external success attestation. Reserve bread 1 and meat 150 g, without issue. No cash effect.
6. Sell one PACK for 5,000 by external tender and fully commit, but lose the response. Keep original client operation/actor; one committed sale/issue only. Its print job is explicitly unknown, not automatically safe to replay.
7. Reserve one more PACK for a separate locked payable of 5,000 with protected external-payment evidence marked OUTCOME_UNKNOWN; no successful tender/final sale asserted for it. Ordinary expiry cannot release this reservation as if payment were definitely absent.
8. Fulfill a separate explicitly configured non-stock service for 30,000; collect cash 10,000 then record unpaid incident 20,000. This is authorized already-fulfilled unpaid service, not a configured credit tender. No recipe or PACK issue.
9. Park a separate draft for two PACK at the original total 10,000; explicitly hand off Hana → Omar. No reservation/payment for that draft. Original creator stays Hana, current owner Omar.
10. Receive 24 PUR units at cost 1,000: 22 inspected/accepted and owned, two damaged supplier-owned in hold. Supplier invoice claim 24,000, disputed portion 2,000, uncontested 22,000. No settlement; no automatic hold release. Preserve distinct original opening obligation 30,000.
11. Close Omar's untouched drawer: expected and counted 50,000, variance 0, retain 10,000, send 40,000 safe transfer with ACK LOST. Submitted closing immutable; transfer custody unresolved pending one acknowledgement.
12. Activate an authenticated synthetic price release: PACK company revision 5/price 5,000, branch override 6,000 against 5 superseded by company revision 6/price 7,000. Create protected earlier snapshots before that activation. They remain original; new eligible price is 7,000. No central service is involved in this design.
13. Keep locally committed business outboxes unacknowledged, pending print/refund/payment states and their actor/source IDs. Record every actual checkpoint cut. No arbitrary retry counter may discard them.

Exact coherent checkpoint:
- bread on-hand 9, reserved 1, available 8; meat on-hand 1,350 g, reserved 150, available 1,200.
- PACK on-hand 8, reserved 1, available 7; PUR sellable 22, supplier-owned hold 2, physical custody 24. Reusable containers: branch on-hand 4, customer custody 1, remaining deposit entitlement one/500.
- owned stock value = 7,200 + 16,000 + 22,000 = 45,200 minor. Opening 28,000 + accepted receipts 22,000 - retained kitchen cost 800 - net PACK sale cost 4,000 = 45,200.
- Hana cash = 100,000 + 10,500 + 10,000 = 120,500. Omar retained cash 10,000; safe-in-transit 40,000. Total physical custody = 170,500. External tender does not enter these figures.
- committed external attestations 15,000 (paid-unsent 10,000 + lost-reply retail 5,000); separate potential 5,000 outcome-unknown is not counted as confirmed.
- refund due 5,000, actually paid 0; restricted pending exchange offset 5,000, residual 3,000, not spendable balance; unpaid incident 20,000; deposit liability/eligible amount 500.
- source opening supplier obligation 30,000; invoice claim 24,000, dispute 2,000, actual payment 0. Do not erase dispute or call the 2,000 unquestionably payable.
- original receipt/policy/cost/actor, owner transition, submitted cash count, service incident, operation results, authority chain, ordered cut, outbox state and numbering all preserved.

The backup must restore ALL this coherent state, not only aggregate sales. Epoch/cursor numeric values are recorded as exact references at a controlled cut because the public command partition determines sequence increments; never invent an expected table row count or adopt an app-derived cash/stock total. Recovered matching operations must return the original logical IDs and values even if epoch/transport/session changes. A recovered absent tail is an explicit reconciliation exception, never implicit permission to replay physical money.

## O-08: after-restore exact continuation

On a valid restored F-RICH checkpoint with new identity and fresh Hana session, leave unknown PACK reservation/refund/deposit/incident unchanged. Sell ONE available PACK at current 7,000 for cash received 10,000/change 3,000. PACK becomes on-hand 7/reserved 1/available 6; Hana cash 127,500. Return exactly that new PACK inspected sellable and actually refund 7,000: PACK returns to 8/1/7, Hana cash 120,500, original earlier refund due still 5,000. Recovered original counts/actors remain unchanged.

Attempt ordinary close while unknown collection remains: do not silently finalize it, expire reservation, or move it to a new shift. Resolve through the documented scoped recovery workflow or show a controlled exception. Then count Hana 120,500, retain 10,000 and transfer 110,500 with one acknowledgement. Variance zero. Earlier Omar safe transfer remains its distinct 40,000 ID until acknowledged. Never combine them or invent revenue.

Baseline all-activity restored continuations separately run O-06; their exact numbers do not combine with F-RICH.

## O-09: authority, backup and manual safety

Backup target stays non-authoritative until approved activation. Possessing a backup, generic manager role, heartbeat failure, changed IP, copied database or new cloud epoch is not appointment. Same-master process restart preserves device identity/epoch; actual authorized replacement creates a new epoch, target private identity and fresh sessions. Source retirement or real operational isolation is a prerequisite. Software cannot remotely fence a never-contacted isolated old master; record actual manual isolation and keep it until controlled return.

A valid backup is authenticated/encrypted, coherent with WAL/journal, complete at a disclosed cut, protected under approved key recovery and on independent usable storage. A second file on the only master's disk is not independent recovery. Corrupt/incomplete/wrong-key/cross-scope/wrong-mode restore leaves the prior usable target state intact and admits no writer. Cancellation never publishes a partial snapshot as recoverable. Large transfer boundaries and memory limits require BF-A09/A14.

After restore, old bearer tokens are invalid, copied source private key absent, named accounts/usable protected credential recovery preserved, original actors unchanged. Never include raw secrets in ordinary export, logs, diagnostics, notifications or fiscal/sync payloads. Do not claim absence of key cloning from different display names alone: verify actual public fingerprints and protected-key provenance.

Without independent usable data and safe retirement, replacement does not promise lossless continuity. Disclose checkpoint age and potential missing tail. A local full restore/reconnection/sale/return/close rehearsal is mandatory; a successful job result is insufficient.

## O-10: catalog authority in a local-only install

F-PKG supplies authenticated preauthorized company catalog/profile/grant definitions and explicitly allocated synthetic branch import namespaces. Wizard import validates and applies authorized material locally; it does not independently publish arbitrary company-wide data. Unauthorized global publication remains rejected/pending and CENTRAL_HOLD. An executor cannot prepopulate catalog tables to pass wizard import or invent a fake central acceptance.
