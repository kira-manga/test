# Immutable sales documents — requirements mapping, version 1

Version 1 is frozen before execution. Every mapped case is **NOT RUN**. Coverage
means specified observable assertions, not implementation, execution or acceptance.
This package is the assigned #33 local document subset; it does not close the
owning scenarios' sales/pricing/payment/returns/peripheral/central scope.

## Sources

All original references below are the preserved original requirement documents,
not later implementation reviews, derived tests or execution evidence.

| Key | Requirement source and cited sections |
| --- | --- |
| I33 | [Issue #33](https://github.com/ukkera/kmp-apps/issues/33), assigned current behavior-only scope: immutable content/identity/marked reprints, LF-UI-05, commercial/tender/allocation source fidelity, current Master permissions, and separation from #41/#34. |
| O | [POS_OPERATIONAL_SPECIFICATION.md](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 identity/ownership/actual actors, §3 protected snapshots, §4 cash/change/business dates, §§6–7 actual payment/fulfillment and unknown results, §8 same-branch original receipt/returns, §10 pricing/tax/charges/receipt contents and fiscal separation. |
| B | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §1 authorities/training, §§2.1–2.2 exact scalar/identity/time/tenant/actor contracts, §3 immutable snapshots and protected caches, §4.1 grants, §4.3 quantity/unit/price/tax definitions, §4.6 immutable sales/tenders/refunds/links, §4.9 document/number/copy/job semantics, §§5.1–5.4 durable operations/authorization/recovery/errors, §6 protected bounded projections, §8 coherent local recovery, §10 versioning/migration compatibility. Candidate names are used only for their required observable semantics. |
| P | [POS_COMPANY_POLICIES_AND_CATALOG.md](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1 activated permission/approval policy, §2 protected view/export/field scope, §§3–4 pricing/promotion allocations and disclosed terms, §5 actual customer receipt/evidence/return snapshots, §6 archived product/unit history, §8 Arabic/English/recovery/printing UX. |
| A | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), original stable scenario IDs mapped below. The source register states specified, not executed. |
| Q | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §2 non-negotiable invariants, §3 L2–L6 layers, §§4–5 synthetic profiles/action variants, §6 exact allocations, §7 Q-DB gates, §9 Q-SEC gates, §10 Q-RES gates, §12 Q-UX gates, §14 platform/peripheral/fiscal campaign. |
| T | [POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), §7.1 observable transaction/print separation and immutable historical snapshots only. No current source, SDK behavior or implementation outcome is a design input. |
| D1 | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), local complete scope, independent frozen design, synthetic data, actual persistence/communication, retry/concurrency/restart/permission/recovery and central hold. |
| D2 | [OWNER-DEVICE-VERIFICATION.md](../../requirements/OWNER-DEVICE-VERIFICATION.md), mandatory full implementation/security and required non-device evidence remain separate from unrun emulator/simulator/physical/owner checks; central remains held. |

## Required content and fidelity

| Requirement | Exact source | Frozen cases |
| --- | --- | --- |
| Company/branch identity, original unique document number, operator/actual collector | I33 LF-UI-05; O §§2, 10; B §§2.2, 4.6, 4.9 | IRD-01, IRD-06, IRD-07, IRD-10, IRD-25 |
| Items/variants/modifiers, quantity, exact original unit conversion, leading-zero identifiers | I33 LF-UI-05; O §§3, 10; B §§2.1, 3, 4.3; P §6 | IRD-01, IRD-04, IRD-07, IRD-23 |
| Discounts, allocated promoted paid values and original terms | I33 LF-UI-05; O §10; P §§4–5; B §2.1 | IRD-02, IRD-03, IRD-05, IRD-09 |
| Net/tax/payable, explicit channel charges, no double inclusive tax | I33 LF-UI-05; O §10; B §§2.1, 4.6 | IRD-01, IRD-02, IRD-04, IRD-05 |
| Recorded tenders, actual cash received/change, external attestation meaning | I33 LF-UI-05; O §§4, 7, 10; B §4.6; P §8 | IRD-01, IRD-08, IRD-09, IRD-18 |
| Fulfillment type and separately authorized return/exchange links | I33 LF-UI-05; O §§6–8, 10; B §4.6 | IRD-01, IRD-09, IRD-14, IRD-26 |
| Unpaid check, paid/authorized zero-payable, refund and reprint remain distinct | I33 LF-UI-05; O §§7, 10; B §4.6 | IRD-08, IRD-09, IRD-10, IRD-18 |
| Original identity/snapshot survives catalog/account edits, archive, migration and recovery | I33; O §3; B §§2.1–2.2, 3, 4.9, 8; P §§1, 4–6 | IRD-06, IRD-07, IRD-20, IRD-21, IRD-22 |
| Distinct visibly marked traceable reprint; copies preserve original source/number | I33; O §10; P §8; B §4.9 | IRD-10, IRD-11, IRD-12, IRD-18, IRD-19, IRD-23, IRD-24 |
| No view/copy/export or printer outcome replays/reverses sale/payment/stock | I33/#41 boundary; P §8; B §§4.9, 5.2; T §7.1 | Z in every case; IRD-11, IRD-18, IRD-19, IRD-20, IRD-21 |
| Current Master VIEW/print/export/action/field/session/device/related scope | I33; P §§1–2; B §§2.2, 4.1, 5, 6 | IRD-13, IRD-14, IRD-15, IRD-16, IRD-17, IRD-25 |
| Missing source/configuration/evidence is explicit, never invented history/default permission | I33; O §§3, 8, 10; B §§2, 3, 5.4, 8; P §§1, 5 | IRD-08, IRD-13, IRD-21, IRD-22, IRD-24, IRD-26 |
| Arabic/English RTL/LTR, amounts/codes/accessibility and copy meaning | I33; O §11; P §8; Q §12 | IRD-01, IRD-04, IRD-10, IRD-19, IRD-23, IRD-24 |
| Truthful fiscal state, legal numbering unapproved, no inference from payment/print | I33/#34 boundary; O §10; B §4.9; Q §14 | IRD-01, IRD-06, IRD-18, IRD-22, IRD-26; U-01/U-05 |
| Actual customer receipt/delivery evidence/date distinct from issue/copy/print | O §§4, 8, 10; P §5; B §§2.1, 4.6 | IRD-09, IRD-18, IRD-22, IRD-26; U-06 |

## Original business-scenario references

Each row identifies the document-related projection or effect assertion only.
Original scenarios retain all their other obligations; none is satisfied by this
design alone.

| Original scenario | Document assertion | Frozen cases |
| --- | --- | --- |
| CASH-06 | Logout/device changes preserve cash custody and original receipt attribution | IRD-16 |
| OWN-01/OWN-02/OWN-03/OWN-07 | Branch/user/device/owner/task projection isolation | IRD-13, IRD-14, IRD-16 |
| OWN-04 | Original creator and earlier payment actors survive later handoff | IRD-01, IRD-07 |
| OWN-10 | Limited authorized historical return lookup with original ownership/history and new links | IRD-09, IRD-13, IRD-14 |
| STK-05/CAT-02 | Original exact weighted/pack quantities and codes survive later definitions | IRD-04 |
| PAY-02/PAY-04 | Insufficient/unknown payment cannot produce false paid receipt or another charge | IRD-08, IRD-18, IRD-20 |
| PAY-03 | Tender/change/cash applied amounts are exact and separate | IRD-01 |
| PAY-05/PAY-11 | Unpaid obligation is not paid receipt or excluded credit/balance workaround | IRD-08 |
| PAY-10/PAY-13 | Later tender correction/dispute is separate; original history is not rewritten | IRD-07, IRD-09 |
| RET-01/RET-02 | Local retained original receipt and authorized same-selling-branch projection | IRD-14, IRD-21 |
| RET-04/RET-05/RET-06 | Refund due/unknown/actual payout, restricted exchange links and residuals are distinct | IRD-09 |
| RET-09/RET-11 | Original allocations and actual customer delivery evidence/date are preserved | IRD-03, IRD-07, IRD-09, IRD-26 |
| TAX-03/TAX-04/TAX-05/TAX-06 | Protected source prices, exact tax/discount/charges and original allocation fidelity | IRD-01, IRD-02, IRD-03, IRD-04, IRD-05, IRD-07 |
| TAX-07 | Shared organization never gives cross-company document access | IRD-14 |
| TAX-08 | Display actual separate fiscal evidence without duplicate/revised sale; central connector execution excluded | IRD-26; U-05 |
| REL-01/REL-03/REL-07 | Healthy offline Master work versus disconnected client/mobile availability | IRD-17 |
| REL-04/REL-08/REL-09/REL-10 | Same original source/identity across restart, compatible migration and supported recovery; explicit gaps | IRD-06, IRD-20, IRD-21, IRD-22 |
| CFG-02 | Altered source/version cannot reuse stale approval or accepted operation | IRD-25 |
| CFG-05/CFG-06/CFG-08 | Activated grants, protected fields/export, no omitted-limit permission | IRD-13, IRD-14, IRD-15, IRD-22 |
| PRC-03 | Disclosed allocated paid value per promoted unit and historical terms | IRD-03, IRD-05, IRD-09 |
| PUR-15 | Documents preserve original historical sales/closing facts after later cost changes | IRD-07; no purchasing execution covered |
| UX-04/UX-05/UX-06/UX-07 | Local operation without standby, input/RTL, session transitions and original recovery identity | IRD-16, IRD-17, IRD-19, IRD-23 |
| UX-08 | Sale commit distinct from printer failure; marked reprint does not create second sale | IRD-10, IRD-11, IRD-12, IRD-18, IRD-19, IRD-26 |

## Applicable engineering gates

| Original gate | Frozen observable scope | Cases |
| --- | --- | --- |
| Q-DB-02/Q-DB-08 | Original row identity, relationships, exact totals/null rules and compatible migration; safe refusal of unsupported history | IRD-06, IRD-21, IRD-22 |
| Q-DB-03/Q-DB-04/Q-DB-06 | All-or-none durable preparation/result, fresh process recovery and truthful I/O failure | IRD-11, IRD-20 |
| Q-DB-07 | Stable bounded authorized receipt pages and complete output | IRD-24 |
| Q-DB-09/Q-DB-10 | Supported coherent local backup/restore, integrity/scope and fresh security identity | IRD-21 |
| Q-SEC-01/Q-SEC-02 | Admitted authorized Master path and local offline communication | IRD-14, IRD-17 |
| Q-SEC-04/Q-SEC-09 | User/cache isolation, foreign/training/stale scope rejection and permitted stable recovery | IRD-11, IRD-14, IRD-16, IRD-21, IRD-25 |
| Q-SEC-05/Q-SEC-06 | Stale/changed source approval and actual activated revocation at protected boundaries | IRD-15, IRD-25 |
| Q-SEC-07/Q-SEC-08 | Bounded malformed/oversize refusal, protected fields, no sensitive errors/export leakage | IRD-13, IRD-14, IRD-24, IRD-25 |
| Q-RES-01/Q-RES-02 | One valid activation/preparation order and original matching duplicate/retry result | IRD-11, IRD-12, IRD-15, IRD-20 |
| Q-RES-04 | Partitioned client cannot finalize independently; reconnect checks authority/pending result | IRD-17 |
| Q-RES-08/Q-RES-09/Q-RES-10/Q-RES-14 | Disclosed recovery coverage, original source/jobs/attribution and no old token/identity resurrection | IRD-21 |
| Q-RES-11/Q-RES-12 | Known print uncertainty preserved through restart/backpressure; clock changes never duplicate document identity | IRD-06, IRD-18, IRD-21 |
| Q-UX-01/Q-UX-02/Q-UX-03 | Translation/direction/exact amount/code reading, visible copy meaning and accessible practical controls | IRD-04, IRD-10, IRD-19, IRD-23, IRD-24 |
| Q-UX-05 | Rapid touch/key/scanner input, uncertainty and navigation never duplicate submissions | IRD-19 |
| Q §14 platform/peripheral/fiscal matrix | Explicit deferred named OS/hardware observations; no payload-as-paper or payment-as-fiscal acceptance | IRD-18, IRD-23, IRD-26; unrun, separate campaign |

## Unresolved contract mapping

| Unknown | Affected cases | Readiness boundary |
| --- | --- | --- |
| U-01 numbering/namespace/exhaustion | IRD-06, IRD-12, IRD-21, IRD-22, IRD-26 | Existing supplied identity invariants specified; exact new business/legal-number allocation requires an approved contract. |
| U-02 complete immutable source | IRD-01–IRD-09, IRD-20–IRD-22, IRD-25 | No invented posted facts; production source prerequisites must be satisfied before execution. |
| U-03 copy/preparation/recovery/cancellation | IRD-10–IRD-12, IRD-15–IRD-21, IRD-24–IRD-25 | Copy marking, original preservation and no business replay remain mandatory; exact copy/result/cancellation mechanics require public contract. |
| U-04 current action/field/related/recovery authority | IRD-01, IRD-08–IRD-17, IRD-24–IRD-25 | Only explicitly activated grants; limited lookup never grants full copy/export. |
| U-05 legal/fiscal company facts | IRD-01, IRD-06, IRD-08, IRD-22, IRD-26 | Local non-fiscal truthfulness specified; fiscal/central implementation and verification held. |
| U-06 actual customer evidence/terms/charge applicability | IRD-02–IRD-03, IRD-09, IRD-22, IRD-26 | No inferred customer receipt/date or invented policy; supplied synthetic examples remain test inputs. |
| U-07 unreachable-Master cache policy | IRD-16–IRD-17 | No new authority/completed prep/export from cache; exact permitted prior view requires approval. |
| U-08 rendering/translation/template/optional fields | IRD-01–IRD-10, IRD-13, IRD-18–IRD-19, IRD-22–IRD-26 | Semantic fidelity and visible reprint are specified; exact approved formatting/template remains unresolved. |
| U-09 complete bounded output/size/errors | IRD-19, IRD-24 | Never hidden truncation or false output completion; actual limits/contracts must be supplied. |
| U-10 supported source/identity/number/job recovery | IRD-06, IRD-20–IRD-22 | No blind replay/default repair; actual compatible local recovery coverage required. |

The full #33 implementation scope, required non-device checks, outstanding
peripheral and central dependencies, and owner acceptance remain separate.
Unrun, blocked, failed and central-held obligations are never recorded as passes.
