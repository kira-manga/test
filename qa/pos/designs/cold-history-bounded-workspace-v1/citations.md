# Requirement citations — cold-history-bounded-workspace-v1

Frozen version: 1. Status: specified, not executed. This mapping concerns required public behavior and expected outcomes; it is not implementation, native-provider qualification or runtime evidence.

## Source anchors

| Anchor | Approved source and section | Required behavior used here |
| --- | --- | --- |
| C1 | [Local retail customer-receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md), “Public write contract,” “Success, failure and recovery,” “Protected read contract,” and “Required verification” | Genuine paid RETAIL originals; exact original unit/quantity; immutable sold provenance despite entitlement changes; CAS; fixed observation time/Cairo; 1–32 portions per request, 256 original portions/64 events per head, 8 KiB request/64 KiB aggregate; durable event/head/result/audit/outbox; original-operation recovery under current access; unsupported/unavailable distinct from absence; no extra money/stock/entitlement/refund effects. |
| C2 | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2, 3, 5.1–5.4, 6–8 | Stable canonical IDs and exact quantities/money; original actor/snapshot preservation; no cascade deletion of historical facts; current authoritative transaction checks; exact original result recovery; bounded authorized queries; tombstones/invalidation; complete journal/recovery cut; history is evidence rather than instructions to replay side effects; current authority is independent of an old epoch or cursor. |
| C3 | [Technology/library guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), structured-concurrency cancellation paragraph and §§7.1–7.3, 8 | Cancellation cannot become success; database/result/audit/outbox atomicity; fresh-process original recovery; explicit storage failure; protected/encrypted storage through qualified facilities; no plaintext/in-memory security fallback; bounded streaming/recovery and paginated projections; no whole receipt lifetime loaded into memory. |
| C4 | [Android compatibility directive](../../requirements/OWNER-ANDROID-COMPATIBILITY.md), native storage, preserved identities/recovery and runtime-verification bullets | API 24+ genuine storage/native security; final-component symlink refusal, atomic close-on-exec, observable identities/flags/locks/ownership; streaming bounded enumeration with explicit invalid/excess-name refusal; native close failure unproved and no consumed-close retry; original protected state remains usable across supported restart without resets or fabricated hardware evidence. |
| C5 | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2, 4.2–4.3, 8–8.1, 10; [company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1–2, 5; [approved elapsed return windows](../../requirements/OWNER-RETURN-ELAPSED-WINDOWS.md), rules 1–5 | Original ownership/custody; exact cash received/change/safe transfer accounting; submitted closing reports immutable; original sold allocations and remaining entitlement tracked separately; accepted return consumes entitlement while actual external refund remains due; inspected sellable restock distinct from refund; timely authoritative claims survive later processing; unresolved evidence is retained; future prices do not rewrite originals. |
| C6 | [Master authority directive](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets | Current Master account/session/device/admission/permission/policy enforcement, including stale disconnected Clients, missed notifications, existing sessions, reconnect/restart and requests in progress. Historical authority or a previous Client grant cannot authorize current release. |
| C7 | Assigned public acceptance criteria for #51, recorded by this design | Cumulative ordinary history alone must not make supported individual commands or complete restart unavailable. Private temporary storage may be used while preserving independent event↔lineage↔original-command/current/census closure, exact earlier originals, tombstone-aware BEFORE, current authority, the same original native read and real close, confidentiality and clean cancellation/failure. Prefix/forged authority/serialized accepting proof/missing-history acceptance, raised per-sale limits, repeated effects, truncation and original-evidence modification are prohibited. These are explicit increment criteria; the original documents do not specify their native layout or algorithm. |
| C8 | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–7, 9–10, 13 | Independently calculated exact ledger/original oracles; real L2/L3 persistence/communication; N2/N3/N4/N5/N7 variants; deterministic barriers rather than sleeps; storage/tenancy/revocation/recovery integrity; stable bounded queries/transfers and cleanup; platform-specific working-resource budgets established before growth; journal scale profiles and provisional restart reference. |
| C9 | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and independent-verification requirements; [device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), all bullets | Frozen/versioned requirements-only expectations before execution; actual production integration and separate device/owner acceptance; exact revision/outcomes/gaps; unrun, blocked, failed and central-deferred checks are not PASS. Central work remains held. |

Original scenario IDs below refer to [the acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md). Quality gate IDs refer to the quality plan named in C8.

## Case traceability

| Case | Original scenarios | Applicable engineering gates | Source anchors |
| --- | --- | --- | --- |
| CHB-I01 | REL-01, REL-04, REL-07, REL-10; receipt-source local part of RET-01/04 | Q-DB-02/04/07, Q-SEC-02, Q-RES-09, Q-PERF-06/07 | C1–C4, C7–C9 |
| CHB-I02 | PAY-03/04, RET-04/09, REL-04; CASH-03/05 source accounting | Q-DB-03/04, Q-RES-02, Q-SEC-09 | C1–C3, C5, C7, C9 |
| CHB-I03 | OWN-02/03/10, REL-03 | Q-SEC-03/04/06/09, Q-RES-04 | C1–C2, C6–C9 |
| CHB-I04 | REL-04/09/10; unavailable-evidence part of RET-01 | Q-DB-02/06/09, Q-SEC-07/09, Q-RES-08/09 | C1–C4, C7–C9 |
| CHB-I05 | REL-04/08/09 | Q-DB-02, Q-SEC-09, Q-RES-02/09 | C2, C4, C7–C9 |
| CHB-I06 | REL-04/07/10 | Q-DB-04/06, Q-SEC-01/07/09 | C3–C4, C7–C9 |
| CHB-I07 | REL-01/04 | Q-DB-07/09, Q-SEC-07, Q-PERF-06/07 | C2–C4, C7–C9 |
| CHB-I08 | REL-10, REL-04 | Q-DB-06/09, Q-RES-02/09, Q-SEC-07/08 | C2–C4, C7–C9 |
| CHB-W01 | Local confidentiality/recovery obligations supporting OWN-02 and REL-10 | Q-DB-09, Q-SEC-07/08, Q-PERF-06 | C3–C4, C7–C9 |
| CHB-W02 | Storage/cancellation obligations supporting REL-10 | Q-DB-06/09, Q-SEC-07/08 | C3–C4, C7–C9 |

These mappings mark affected obligations, not complete coverage of every referenced scenario. The fixture's simple cash/safe/return seed is not the full cash, return or disaster-recovery campaign.

## Independent arithmetic

Posted money uses EGP minor units with no floating-point tolerance. Each sale is 1 × 1,200 + 2 × 350 = 1,900; original inventory issue is 1 × 500 + 2 × 100 = 700. Checkpoints are even, so cash/external sale counts are each N/2. Cash received is 2,000 × N/2 = 1,000N; change 100 × N/2 = 50N; net cash/external collected are each 950N. Safe transfer moves existing custody, not revenue. One timely returned A restores quantity 1/value 500 and consumes A entitlement 1; it creates refund due 1,200 with no payout.

Opening inventory value is 500,010 × 500 + 1,000,020 × 100 = 350,007,000. At checkpoint N: on-hand A = 500,011−N; B = 1,000,020−2N; inventory value = 350,007,500−700N. Original sale snapshots still total cost 700N; net issued inventory value is 700N−500. Recorded receipt quantities are A N−1/B 2N−2, because sale 1 has none. N−2 ordinary heads plus sale 2's one head yield N−1 heads; N−2 ordinary events plus sale 2's two yield N events; 2(N−2)+3 yields 2N−1 event-portion entries.

The sale/receipt transaction lower bounds at 250,000/500,000 sales reach 500,000/1,000,000 retained journal transactions. Those match only the history component of the original P1/P2 starting profiles. The fixture does not contain their full SKU, Client, open-order, workload mix or throughput populations and cannot claim complete P1/P2 qualification. Original §13 expressly treats its capacity/timing numbers as provisional engineering targets rather than measured capacity or platform-removal limits.

## Explicit unresolved bindings and design limits

The approved inputs do not give concrete native event/lineage/census entry encoding, an eligible tombstoned nonfinancial key, a workspace API, or numeric platform memory/handle/temporary-disk budgets. This design freezes their required observable relationships and refusal behavior. Before running the affected case, bind its inputs to an already-supported documented public contract and freeze a qualified resource profile. These bindings must not be reverse-engineered into weaker expected results. If a needed public contract/profile is unavailable, record the exact gap; no synthetic accepting authority or guessed native layout is allowed.

The same-read/real-close and saved-proof tests require an actual supported native observation/fault boundary. A fault that fails only authentication cannot independently prove a later semantic closure predicate. A workspace-only nondevice pass cannot establish native file flags, original-read closure, durable business integration or hardware policy. All cases remain specified and unexecuted; runtime and device qualification remain unverified.

Minimum Android cases are API 24 and API 31+ under C4. Other exact minimum OS/provider combinations remain a qualified matrix binding. Installed-device, physical protection/power-loss, 24/72-hour soak, full 141-scenario traceability, owner acceptance and central work remain separate. Earlier protected evidence and frozen outcomes are preserved; a correction after execution begins requires a separately justified version retaining v1.
