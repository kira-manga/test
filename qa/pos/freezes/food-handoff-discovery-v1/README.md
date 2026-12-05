# Food handoff discovery v1 — independent additive design

**READY FOR LEAD FREEZE; NOT FROZEN; NO APPLICATION EXECUTION.**

Author: `/root/handoff_test_design`. Scope: normal restaurant/cafe recipient discovery, incoming offers, narrow responsibility inspection, original Offer/Accept/Cancel, ownership, settled-payment preservation and supervised recovery. This is not implementation evidence or a completion claim.

- **54 stable FHD cases**, with exact actions/assertions and original source citations; **53 original scenario references** and **46 engineering gates**. All **141 original scenarios** remain in `traceability.json`, unchanged and NOT_PASS.
- All original restaurant/cafe/clothing/supermarket/local business obligations and earlier frozen designs remain required. This package is additive only.
- **No blanket prior-payment exclusion:** restaurant settled partial collection and fully paid cafe unsent orders must remain transferable through the original authorized journey. A discovery `NOT_PRECOLLECTION` envelope does not pass those journeys.
- Original payment in progress is different: preserve the original operation/collector/lock and use explicit supervised resolution before ordinary transfer.
- Every read/rejection carries zero unauthorized business-effect assertions. Access/denial audit and cursor metadata are distinguished from ownership, money, stock and documents.
- A component/unit/mock/demo-only path cannot pass integration or E2E. Executors must use actual production services, persistence, auth and protected local/RPC paths.

## Read/freeze boundary

The sole assigned public contract is `../../contracts/LOCAL-FOOD-HANDOFF-DISCOVERY-v1.md`, SHA-256 `bbf8910c69c93515b454901b13686ded774a45e8bd8da9149499afcf16477bbe`. Exact allowed read paths/hashes are in `read-inventory.json`. Isolation is **instruction-enforced, not OS-sandboxed**. No application implementation, other suite, excluded review/evidence, Git, network, build/test execution or delegation was used.

**Lead must independently review/hash/version/freeze this package before executor access or wiring.** Record designer, implementer, executor and reviewer separately. Do not update expected results to fit code; create a separately designed version for requirements changes. Nine explicit owner questions are in `ambiguities.json`; their optional policies do not block freezing unconditional requirements.

## Package

| File | Purpose |
| --- | --- |
| `cases.json` | Normative stable IDs, concrete inputs/actions/assertions, original scenario/gate refs and no-effect invariants. |
| `fixtures.json` | New complete synthetic restaurant/cafe people/policies/recipes/prices/stock/custody/states, exact paging cohorts and safe provisioning boundary. |
| `calculations.json` | Independently computed numeric expectations and quantity conservation. |
| `manual-checklist.md` | Human-readable E2E/lifecycle checklist derived only from these frozen-ready cases, no execution results. |
| `execution-matrix.json` | Real-service/E2E/fault/restore/physical/capacity prerequisites, all supported platforms and offline variants. |
| `sources.json`, `traceability.json` | Original file/section/line/scenario/gate links, all141 original obligations retained. |
| `ambiguities.json`, `deferrals.json` | Explicit optional owner questions and central/external/environment NOT_PASS boundaries. |
| `ownership.json`, `read-inventory.json` | Author/implementer/executor separation and precise isolation/read attestation. |
| `manifest.json` | Final artifact/input hashes; lead freezes, designer does not. |

## Independently computed checkpoints

- Restaurant: two plain bowls + one extra-chicken, dine-in service10% of item net, synthetic tax14%: **401.28 EGP**. All kitchen issues: rice450g, chicken420g, oil30ml, cost123.00. Stock becomes5550g/5580g/970ml.
- Restaurant prior settled cash150.00: remaining251.28. Later cashier receives net cash100.00 + external151.28; old drawer1,150.00, new drawer800.00. Ownership changes, earlier collection does not.
- Cafe: plain latte57.00 + extra-shot latte68.40 = **125.40 EGP**. Paid-unsent reserves45g coffee/360ml milk/2cups, no ingredient issue. Actual send consumes once, cost36.50; old cash drawer625.40 unchanged by handoff.
-19 incoming target offers contain37 portions, total4,639.80 unpaid.2000-offer capacity cohort contains3999 portions, total501,474.60 unpaid; all unsent/unreserved.

## Important interpretation rules

Page limits are **at most20 / at most8**, not mandatory page filling. Stable traversal compares complete authorized business ID sets, not guessed implementation ordering or cursor construction. Clients continue after an empty page with continuation. Current permissions apply again at reads/mutations. Pending offers survive loss of continuations, restart and supported protocol evolution.

Exact revision values are captured from successful fixture setup/preceding operations; comparison is against that independent oracle, not discovery output itself. Stable original operation/offer IDs survive retry, actor switch and restore. Synthetic ID aliases may bind to production-generated IDs without changing their identity on retry.

Genuinely central-only work is DEFERRED_NOT_PASS. Mixed scenarios retain local login/session/permission, durable state, outbox, snapshot and prepared-copy recovery obligations. Missing historical producer, physical device, capacity limit or optional policy is an explicit prerequisite gap, not evidence that the implementation passed or failed.

## Case index

| ID | Profile | Required behavior |
| --- | --- | --- |
| FHD-001 | E2E | Restaurant waiter -> recipient discovery -> original acceptance -> split-tender collection |
| FHD-002 | E2E | Already fully paid cafe order, still unsent: transfer responsibility without recollection or reservation loss |
| FHD-003 | E2E | Restaurant settled partial payment can hand off; later collector receives only the remainder |
| FHD-004 | E2E | Cafe prepaid delivery: recipient responsibility differs from courier assignment |
| FHD-005 | E2E | Normal Offer -> Cancel UI cancels the offer, not the food order |
| FHD-006 | E2E | Account switch and device move cannot leak incoming offers or adopt unresolved commands |
| FHD-007 | E2E | Arabic/English recipient and incoming review are operable without duplicate confirmation |
| FHD-008 | E2E | Lost Offer/Accept/Cancel response exposes original-result recovery, not new intent |
| FHD-009 | E2E | Unknown cafe payment blocks ordinary transfer and can be resolved locally with bounded supervision |
| FHD-010 | E2E | Audited absent-owner reassignment is distinct from ordinary recipient acceptance |
| FHD-011 | E2E | Shift close does not silently transfer cash or unpaid responsibility |
| FHD-012 | E2E | New owner cancels food by original portion facts; handoff itself never reverses ingredients |
| FHD-013 | INT | Recipient discovery with no eligible accounts is read-only and final |
| FHD-014 | INT | Recipient page bounds, exact complete set and current account/policy revisions |
| FHD-015 | INT | Directory excludes disabled/denied/scoped service accounts and reflects activation |
| FHD-016 | INT | Recipient-directory wrong owner/branch/account/device direct requests fail closed |
| FHD-017 | INT | Incoming paging discovers exactly19 original offers, including compatible persisted history |
| FHD-018 | INT | Incoming is addressed-recipient-only, not owner access for bystanders |
| FHD-019 | INT | Responsibility inspection is minimal, current and not an alternate unrestricted order query |
| FHD-020 | INT | Discovery response discriminants, unique IDs and read-only shape |
| FHD-021 | INT | Malformed IDs/revisions/cursors and oversized input reject without mutation |
| FHD-022 | INT | Opaque continuation replay/tamper is not authority or a new offer |
| FHD-023 | FAULT | Permission/session activation invalidates private continuations and cached responsibility |
| FHD-024 | FAULT | Changes between pages require reauthorization; fresh refresh is complete |
| FHD-025 | FAULT | Lost/expired continuation needs refresh; business offers survive |
| FHD-026 | INT | Unavailable reasons carry no result data and cannot waive original paid-order workflow |
| FHD-027 | INT | Production Offer transaction records one durable pending offer and no transfer |
| FHD-028 | INT | Production Accept commits exactly one owner and revokes previous ordinary access |
| FHD-029 | INT | Cancel and intentional reoffer preserve terminal history and distinct business identity |
| FHD-030 | INT | Unauthorized, stale and post-accept Cancel cannot undo a handoff |
| FHD-031 | FAULT | TOCTOU: recipient selection and prior authorization do not authorize later mutations |
| FHD-032 | INT | Operation ID reuse with changed actor/payload rejects after retry/restart |
| FHD-033 | FAULT | Concurrent same-ID delivery and operation lookup have one conclusive result |
| FHD-034 | FAULT | Accept races Cancel: exactly one terminal decision |
| FHD-035 | FAULT | Competing offers/recipients cannot produce two accepted owners |
| FHD-036 | FAULT | Handoff races collection lock/payment without changing financial actor |
| FHD-037 | INT | Order edits and stale discovery/acceptance cannot target an obsolete revision |
| FHD-038 | FAULT | Pre-commit process/storage faults leave no partial Offer/Accept/Cancel |
| FHD-039 | FAULT | Post-commit/pre-response fault recovers original complete decision |
| FHD-040 | FAULT | Read/storage failures are explicit, not false empty completion or business cancellation |
| FHD-041 | INT | Pending and completed offers survive a cold local-only restart |
| FHD-042 | INT | Compatible discovery evolution retains valid original pending offers and decision readers |
| FHD-043 | RESTORE | Verified local restore preserves pending responsibility, paid facts and decision identity |
| FHD-044 | FAULT | 24-hour WAN/standby-free local handoff operation does not expire into cloud dependence |
| FHD-045 | FAULT | Partitioned client cannot independently accept or collect; reconnect recovers original intent |
| FHD-046 | INT | Pending central intent is distinct from activated local permissions |
| FHD-047 | INT | Reassignment/recovery approval is action/version/actor-bound; no self-elevation |
| FHD-048 | INT | After transfer, reports/receipt lookup preserve actual collectors without reopening private orders |
| FHD-049 | INT | Handoff cannot reprice committed food or rewrite pinned recipe/cost facts |
| FHD-050 | CAPACITY | Large authorized incoming traversal remains bounded and read cancellation cannot starve commands |
| FHD-051 | PHYSICAL | Physical mobile/desktop lifecycle retains pending handoff and reports actual master availability |
| FHD-052 | INT | Protected same-device adapter and actual LAN RPC enforce identical business boundaries |
| FHD-053 | FAULT | Stable terminal decisions cannot reappear as pending during query/retry races |
| FHD-054 | INT | Untrusted/retired device or stale authority cannot use discovery as trust or write permission |
