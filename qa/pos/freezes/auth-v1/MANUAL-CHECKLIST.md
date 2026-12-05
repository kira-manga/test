# Local authentication, permissions and setup — manual checklist

**DRAFT — not frozen, not executed, not a readiness certificate.**
Designer `/root/qa_auth`; implementer and executor must be recorded separately. The frozen `cases.json` is the complete oracle, including variants and no-side-effect assertions. The table below is the owner-facing workflow checklist, not a replacement for production integration.

## Prepare each independent run

1. Lead freezes/version-stamps these requirements, cases and fixtures **before execution**. Keep every earlier version.
2. Executor records exact source/build/artifact/configuration/schema and fixture identity. Install the real application and real local master persistence/transport paths; no demo/in-memory substitute.
3. Use disposable synthetic accounts/data only. Choose `qa-local-qualification-auth-v1`, not live company data. Initial qualification trust is explicitly synthetic; subsequent logins, enrollment, policies and business commands use production paths.
4. Obtain disposable fixture credentials through protected local setup. Do not put passwords, tokens, private keys or terminal transcripts into evidence/Telegram.
5. Block WAN/central/public signaling/telemetry. No real central stack or fake central. Normal baseline is healthy local master/LAN with **no standby**. For partition variants isolate only the nominated client.
6. Each numeric fixture starts independently. Money is EGP minor units, synthetic tax zero where stated. Recipe/return/stock permissions are explicit fixtures, not negative-stock or credit bypasses.
7. Record platform/device/OS/master/client role. Windows/macOS/Android/physical iPhone/physical iPad are required; unavailable combinations remain unverified. Simulator/compile evidence cannot pass a physical case.

### Run record

- Case/variant: ____  Designer: `/root/qa_auth`  Implementer: ____  Executor: ____
- Frozen design hash/version: ____  Source revision/dirty identity: ____
- Artifact hash/schema/protocol/policy/fixture: ____
- OS/device/driver/master/client/adapter: ____  Network/fault schedule: ____
- Observed UI + independent ledger/security result: ____
- Evidence reference (redacted): ____  Verdict `NOT_RUN / PASS / FAIL / BLOCKED`: ____
- Exact blocker or failing assertion: ____

A missing feature/harness/hardware is not a pass. A screenshot alone does not prove authorization or a committed effect. Rejected actions must leave business balances/ownership/entitlement/authority unchanged; safe audit/throttling entries are allowed.

## Feature-by-feature business rehearsals

| Done | Frozen case | Perform and verify |
|---|---|---|
| [ ] | E001 | Fresh unprovisioned launch without WAN. Try login/setup/checkout/master appointment. No default admin, discovered-device trust or username-only privilege. Cancel/restart remains non-authoritative/resumable. |
| [ ] | E002 | Explicit qualification fixture → real administrator login → local cashier enrollment/activation → real cash sale/return/close. One shirt 100.00: stock 10→9→10; drawer 1,000.00→1,100.00→1,000.00; close variance zero. No real central-registration claim or recurring cloud requirement. |
| [ ] | E003 | Authorized local employee create/activate/reset offline. Directory-only account cannot log in. Cashier cannot reset another account or create B2 account with B1 authority. Old credential no longer works after completed reset; identity/history preserved. |
| [ ] | E004 | Same person at two branches signs in with two separate accounts. B1 token/credential/permissions/orders/drawer never carry to B2; C2/O2 data cannot leak by company selector/recent route. |
| [ ] | E005 | Explicitly move A between admitted devices; cancel and lose response variants. Default one interactive session; same account ID, original order/unknown-operation IDs and drawer custody. No duplicate float/automatic close/transfer. |
| [ ] | E006 | Unknown account and wrong credential show equivalent safe failure. Synthetic 3-failure/60-second throttle survives master restart and alternate device/clock rollback. No password in diagnostics. |
| [ ] | E007 | Synthetic access 120 seconds/work-session 900 seconds: expired access cannot act; local refresh rotates; expired work session reauthenticates locally, not in cloud. No cash-custody change. |
| [ ] | E008 | Lose A external 100.00 payment reply; Back/logout; B signs in; release late response. B sees none of A private data; protected A evidence survives. Recover one original sale, stock9, cash unchanged1,000.00. No “charge again” automatic path. |
| [ ] | E009 | Switch native branch/company administration realms while central unavailable. Branch identity does not become company-head identity; drafts are not published/applied. Wrong-realm caches/routes do not flash. Real central workflow remains deferred. |
| [ ] | E010 | B attempts A active/parked order via list/search/reference/recent view. Denied without data/mutation. A may use own order until accepted transfer; stale cached access disappears after transfer. |
| [ ] | E011 | KDS sees assigned preparation task, not prices/customer/finance; courier sees necessary assigned delivery, not unrelated clients/payments. Unattended identity cannot collect/approve. Revoke/reassign and verify private projection invalidation. |
| [ ] | E012 | A offers B handoff; before acceptance A owns. B accepts twice/lost reply: one transition, creator/earlier collector remain A, no transfer of earlier cash. Unknown payment blocks ordinary reattribution. |
| [ ] | E013 | Reassignment denied without explicit grant/reason, even manager title. Authorized M reassigns A→B with audit; prior100.00 remains A drawer1,100.00 and B drawer500.00. |
| [ ] | E014 | Both discount caps: 500.00 base/40.00 discount allowed, 40.01 denied; 100.00 base/10.00 allowed, 10.01 denied. Missing limit is not infinity; unrelated checkout works. Explicit no monetary ceiling still respects percentage/scope/deny. |
| [ ] | E015 | M authenticates approval inside A flow for two100.00 lines,20.00 discount. Total180.00, stock8, A drawer1,180.00; A remains collector, M approver. Edit lines/reason/version invalidates proof. Logout A leaves master serving. |
| [ ] | E016 | Only explicitly named S can self-approve granted20.00/10% action. Same role on another account cannot. No implied write-off, policy edit or master recovery. M cannot grant self company-wide reports. |
| [ ] | E017 | Quantity-only operator sees10 units, not cost20.00/value200.00/margin80.00/supplier300.00. Report reading does not enable export or other-company data. Revoke and check cache/app-switcher/notification privacy. |
| [ ] | E018 | Active policy10 remains authoritative while known new intent is pending. Real local verifier activates complete signed synthetic11 once; invalid/incomplete remains unapplied. Old session/cursor cannot keep revoked rights; no fake central publication/delivery proof. |
| [ ] | E019 | Retry local payment/low-stock alert and notification open. One logical delivery/ack; removed recipient cannot reopen protected data. Ack never resolves payment or creates stock/money; lock-screen totals redacted. |
| [ ] | E020 | Interrupt/resume setup after catalog/stock/openings. Two SKUs, quantities10/5, value350.00, opening supplier250.00, float1,000.00, sales0. Retry original IDs does not duplicate; invalid preview row has actionable correction. |
| [ ] | E021 | Training sale100.00 → return100.00 → close1,000.00; go live in isolated qualification namespace. Live stock/cash/numbering/queues unchanged by training, no training fiscal/live-sync record; cross-namespace replay denied. |
| [ ] | E022 | Clothing does not need kitchen; optional absent standby does not block. Required account/trust/route gaps are specific, not false completion. EGP/Africa-Cairo/policy/cutoff visible. Central recovery untested is reported honestly, not a recurring local cloud lock. |
| [ ] | E023 | Host cashier logout and desktop window close do not stop qualified master service. Physical mobile notice/idle, manual lock/background/force-stop/reopen truthful. Reopen only valid role; intentional stop/retirement respected; no auto-promotion. |
| [ ] | E024 | Kill while on private order/cost report. Reopen at auth; wrong-user/denied/deleted/bad route or canceled validation never flashes private frame. Late callbacks/Back/tab/notification cannot bypass guard; unresolved evidence retained. |
| [ ] | E025 | Generic manager/backup possession cannot replace master. Named R authenticates protected target-bound local recovery. New target uses its own identity/fresh sessions; old tokens fail; original cashier/operation/custody survive. Missing-tail/old-authority isolation explicit. |
| [ ] | E026 | Arabic RTL/English LTR: touch, Enter/shortcut/key repeat/scanner suffix use identical login/approval/confirmation rules. Language change preserves amounts. No password sent to search field or duplicate hidden submit. |
| [ ] | E027 | B limited lookup of A historical200.00 receipt, return one100.00 unit from B drawer. Stock9, remaining1/100.00, B drawer400.00, A drawer1,200.00 unchanged. New return belongs B; old history remains A; lookup cannot browse A active orders. |

All E-numbers above mean `QA-AUTH-E###`. Use exact actions/assertions/variants in `cases.json`; do not change the expected amount based on observed output.

## Required integration evidence before calling a feature verified

Run through **both** the protected same-device adapter and real P2pKit RPC with actual production persistence. Read results from a fresh authorized connection/process. UI-only and domain-only tests are insufficient.

| Integration group | Frozen cases | Critical evidence |
|---|---|---|
| Admission/identity/credentials | I001–I007, I046 | Real pre-login allowlist, pairing replay/fingerprint checks, device revoke, account uniqueness/activation, offline sign-in, restart-persistent throttle, non-disclosure, qualified salted verifier/secret store. |
| Session lifecycle | I008–I015 | Atomic sign-in/move/rotation; exact expiry; reset/logout/disable/revocation; lost response/cancel/restart; old token/actor/realm/scope tampering refused. |
| Capability/approval/current policy | I016–I024 | Current grant on every path, deny and ceiling precedence, missing/no-ceiling distinction, operation/digest-bound proof, atomic consumption, named self-approval, stale approver revocation, complete local package activation, honest draft status. |
| Projections/ownership/recovery | I025–I034 | Raw serialized field redaction; alert recipients; owner/cursor/cache restrictions; handoff/payment races; composite ownership; limited return; protected original operation recovery; private generation teardown; host independence; fixed business invariants cannot be overridden. |
| Setup/training/recovery/security | I035–I042, I046 | Stable import/opening IDs; environment separation; optional package qualification; encrypted restore/new identity; bounded malformed requests;24h N2 local auth/sale/return; secret-free diagnostics; archived users do not erase actors. |
| Public typed read gateway | I043–I045 | Named versioned query only, separate query/command IDs, coherent branch revision/pagination, explicit error not empty-success, current human/service scope, no provisional/private response after cancel/storage failure/revocation/context loss or retired service. |

- [ ] Precommit failure: no business effects/false success; physical external-payment evidence remains protected.
- [ ] Postcommit/lost response: original result and actor recovered, no repeated money/stock/ticket.
- [ ] Duplicate request: original ID/payload gives one effect; changed payload or actor refused.
- [ ] Concurrent request: one valid serialized outcome at ownership/session/policy/approval boundary.
- [ ] Restart: real durable state, revocation/throttling and unresolved evidence survive.
- [ ] Logout/cancellation: clear private UI; never equate request cancellation with business rollback.
- [ ] Permission activation: commands/reads/stream/export/cache recheck current authority.
- [ ] Evidence records exact revision/device/adapter/failure schedule and all failed/skipped variants.

## Do not mark these complete from local fixture evidence

Real central onboarding/admin login/publication/distribution/ingestion/remote reports or notifications; live fiscal compliance; actual provider payments; absent hardware; complete master fencing/backup coverage; full dependency/license/vulnerability review; all other original business workflows. See `OPEN-QUESTIONS.md` and coverage limits in `cases.json`.
