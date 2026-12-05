# Immutable sales documents — frozen specification version 1

Version: **1**. Frozen on **4 November 2026**, before execution. Design review and
execution are pending. No case in this package is a passing result, owner
acceptance, implementation closure or production-readiness claim.

This package specifies the local, truthful, non-fiscal paid-sale document view and
marked reprint preparation required by [Issue #33](https://github.com/ukkera/kmp-apps/issues/33),
including LF-UI-05. The whole Issue remains incomplete. Its required document
identity, source snapshots, authority and recovery obligations remain in scope.

Use [cases.md](cases.md), [fixtures.json](fixtures.json) and
[requirements-map.md](requirements-map.md) together. Fixture names and field names
describe observable test data; they do not prescribe a production API, storage
schema or implementation algorithm.

## Boundaries

- Sales, pricing and payment supply the actual committed commercial, tender and
  allocation snapshots. A document view or reprint must preserve those snapshots.
- Preparing a view, export or reprint is not evidence of actual customer receipt
  or delivery. `CUSTOMER_RECEIPT` evidence and actual delivery dates must remain
  separate; an issue, view, copy, export or print timestamp cannot supply them.
- Peripheral routing, native adapters, paper output and unresolved physical
  printer effects belong to [Issue #41](https://github.com/ukkera/kmp-apps/issues/41).
  The local document boundary must still disclose uncertainty and never replay or
  reverse a committed sale or payment.
- Applicable fiscal identity, document series, legal fields, tax classifications,
  legal rounding and connector acceptance require approved company/regime
  contracts. [Issue #34](https://github.com/ukkera/kmp-apps/issues/34) and central
  implementation and verification remain held. No central or fiscal execution is
  authorized by this design.
- A copy's rendering can have a separate template or copy identity. It must not
  change the original commercial facts, original document identity or actors.

## Observable oracle

For every permitted full document, compare displayed or prepared content with the
exact source snapshot: company/branch identity, original document number and
internal identity, original operator and actual collector where applicable,
items/variants/modifiers, quantity and unit conversion, discounts and allocated
promoted paid values/terms, net/tax/charges, tenders/change, fulfillment type and
return/exchange references. Preserve the original business date and captured
timestamps when displayed; never derive them from current time.

Current Master device admission, branch-local employee/session, activated policy,
field scope, VIEW and print/export authority govern protected access. A global ID,
a previous preview, a cached grant, a company-administration login or permission
to inspect a limited return projection cannot grant another action.

For every view, reprint, export, rejection and recovery, independently observe the
sale/payment/cash/stock/entitlement state before and after. Those operations add
**zero** sales, collections, refunds, stock issues/reversals and consumed return
entitlements. Permitted document/copy/preparation records and append-only audit
can be created for an authorized action. Rejected actions create no successful
copy, export or preparation; denial audit may be appended. Existing unresolved
physical evidence remains preserved.

Money is exact EGP minor units represented as strings. Numeric expectations were
derived from the supplied synthetic quantities/rates/allocations, independently
of any production calculation. The illustrative 14% and explicitly supplied 0%
fixtures are mathematical inputs, not Egyptian product classifications or
production tax defaults. Every company name, timestamp, number, term and policy
value in the fixtures is explicitly supplied synthetic test data. Omission never
means permission to fabricate the same value in real data.

## Execution and evidence

The executor must establish the fixture through the real supported local
sales/pricing/payment, persistence and authority paths. An accepting history
default, an in-memory repository or an invented paid-sale snapshot cannot replace
the production boundary being tested. Read the resulting source and ledgers from
a fresh authorized connection and compare against the frozen independent values.
Do not weaken the oracle to fit a different observed implementation.

Cases name L2 local persistence/runtime, L3 protected adapter/real local RPC, L4
application workflow and L5 failure/security layers from the original quality
plan. Required non-device automation is separate from the deferred emulator,
simulator, physical-device and owner campaign in
[OWNER-DEVICE-VERIFICATION.md](../../requirements/OWNER-DEVICE-VERIFICATION.md).
Hardware runs belong to the selected supported adapter/OS campaign; a prepared
payload, screenshot or synthetic printer response does not prove paper output.

For applicable cases run the protected same-device Master adapter and admitted
clients on Windows, macOS, Android, iPhone and iPad. Record the actual supported
minimum OS, role pair, installation, fixture revision and network/fault schedule.
No minimum OS is invented here. Run local healthy-LAN and WAN-offline/no-standby
variants; central services are disconnected throughout this package. Run explicit
lost response, duplicate, stale policy, partition and restart variants where
listed. Platform runs not performed remain **NOT RUN** or **BLOCKED**, never PASS.

Each execution record must include case/version, exact tested revision, platform
and minimum OS, prerequisites, input/source identities, actions, observed source
and document contents, independent ledger deltas, audit references, status and
evidence/limitation. Unresolved source contracts are recorded below and in the
mapping; they are neither approved defaults nor passing variants.

## Unresolved contracts

| ID | Required clarification or prerequisite | Safe expectation until supplied |
| --- | --- | --- |
| U-01 | Approved company/branch business/display series, authority namespace rules, next-number allocation, exhaustion and recovery procedure; applicable legal numbering separately | Preserve supplied original identity and never reuse it. Do not invent a legal series, reset numbering from a clock or claim correct new numbering without an approved allocation contract. |
| U-02 | Versioned complete paid-sale document source contract, snapshot retention and integrity validation, and recovery of legacy/incomplete sources | No complete paid document/reprint success from absent, conflicting or unsupported required source facts. An incomplete projection may only be presented explicitly as incomplete under an approved access contract. |
| U-03 | Approved copy/reprint preparation and recovery contract, distinct copy identity, template version, audit/result identity, cancellation boundary and marker placement/text | A copy visibly means reprint and links to the unchanged original. Lost/uncertain effects are disclosed. No invented copy sequence, automatic new copy, sale or payment retry. |
| U-04 | Effective VIEW, print, export and field/related-record grants for full receipt, limited historical return view and each protected route; any special earlier-operation recovery grant | Enforce only explicitly activated scope. A view or limited return grant cannot imply print/export rights. No broad recovery privilege or omitted-limit acceptance. |
| U-05 | Company-specific required legal identity, actual fiscal regime, fields/rates/rounding, numbering, status wording and acceptance/correction references | Truthfully identify a local non-fiscal document and lack of fiscal evidence. Never infer acceptance, exemption or compliant tax identity from payment, printing or a tax-inclusive price. Central/fiscal verification remains held. |
| U-06 | Approved actual customer receipt/delivery evidence source, applicability and display rules; exact company charge/return terms when needed | Preserve supplied evidence separately. Missing evidence is missing; document issuance, rendering, printing and later copies cannot create a delivery date or return-policy promise. |
| U-07 | Approved protected offline-cache display, stale-view/export preparation and permission-refresh contract when Master is unreachable | No new authoritative permission, completed preparation or export is granted by a cache. Preserve authorized pending identities without independent financial finalization. |
| U-08 | Approved layouts, translations, numeral/date formatting, optional field presentation, page sizes and supported printer/template combinations | Preserve exact values, direction, field meaning, required content and visible reprint meaning. Do not invent a company label, timestamp, contact, policy or legal field to fill space. |
| U-09 | Approved document size/line limits, pagination/export completeness, byte bounds and stable error contracts | Complete means all permitted required content; otherwise explicit bounded refusal/incomplete outcome, never hidden truncation or false success. |
| U-10 | Supported local backup/migration compatibility and verified coverage of original identities, numbering, immutable sources and unresolved copy jobs | Disclose missing tails and preserve uncertainty. No automatic reallocation, fabricated original source or blind replay of unresolved physical effects. |

These unknowns do not prevent requirements-only review or independent integration
work with already approved source contracts. They prevent claiming the affected
behavior is satisfied without that contract and its required evidence. Corrections
to cases, fixtures or expected results require a separately reasoned version that
retains this version.
