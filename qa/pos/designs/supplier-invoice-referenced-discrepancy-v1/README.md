# Referenced supplier invoice discrepancy — additive v1

**Frozen supporting specification 1.0 · 5 November 2026 · NOT RUN.**

This small addition covers an employee explicitly supplying a real existing
original PO line/branch-allocation reference as **documentary context**, while
recording different actual supplier goods. It does not change or replace
`../supplier-invoice-discrepancy-capture-v1/`. In particular, passing these cases
cannot satisfy or retire SIDC-02's no-allocation and no-PO variants. An existing
reference must not become mandatory for saving an otherwise valid unmatched claim.

## Requirement basis and boundary

Original `POS_PURCHASING_AND_RECEIVING_DESIGN.md` revision 1.1 §3 (lines 37–41)
separates PO commitments, receipts and invoices; §4 (55–59) requires approved
substitution for receiving and exact historical conversions; §5 (63–69) requires
saving the actual claim without automatic approval of material discrepancies;
§9 (103–114) separates guarded commands and requires authority, version checks,
durable identity and recovery. These requirements support retaining the original
reference **and** different actual terms without receiving or approving anything.

The already specified identity/scope/command contracts in
`POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§2.1–2.3 and 5 supply reference validation,
current authorization and immutable-retry rules. Names in the fixture are test
vocabulary, not proposed API fields, status enums or defaults.

A PO reference is not a receipt-invoice allocation, consumed allowance, approved
item mapping, PO amendment, received quantity, variance approval or settlement.
No receipt exists in this fixture. The claim stays unmatched/unapproved even when
its original reference is valid. Its amount may appear truthfully as a supplier
claim; this specification invents no tax/legal or general-ledger recognition rule.

**Public-contract binding needed:** identify how the shared entry records a
documentary original-commitment reference separately from actual goods and from
allocation consumption. The sources do not prescribe its fields. Never relabel a
receipt/billing-consumption parameter as documentary merely to make this variant
pass. If that distinction cannot be represented or observed, record the precise
contract gap rather than inventing a mapping. This is not a requirement blocker
to saving discrepant claims: purchasing §5 explicitly requires that behavior.

## Profiles, evidence and preservation

- **S:** L0/L1 input/decimal/identity checks are supporting only.
- **I:** required non-device shared-application/production authorization and
  persistence integration, through the protected same-device adapter and any
  exposed local RPC boundary under test; fresh independent invoice/ledger reads.
  Use synthetic local data, healthy local master, N1/N2; SIRD-03 adds N4 lost reply.
  No central implementation or verification is included.
- **D:** separate Windows/macOS/Android/iPhone/iPad master/client runtime campaign,
  Arabic/English and applicable touch/keyboard entry. Retain actual OS/minimum OS
  and role; do not guess unspecified platform minima. Supporting or non-device
  evidence is not device/owner acceptance.

Record actual assigned PO/line/allocation/product/invoice identities and revisions,
original actor, active authority/policy, operation identity and contract version.
Never predict ID assignment or revision increments. Compare actual persisted
identities with the original operation result; unresolved fixture labels are not
passing identity assertions. Rejections have no business effect; security audit
or durable rejection records are permitted.

`source-manifest.json` freezes README, cases and fixtures. All results remain
separate and NOT RUN until executed: report case/variant/profile, tested revision,
bindings, unchanged expectations, observations and evidence. The owner device
directive does not permit required integration defects to become deferred testing.
Corrections require a new version; preserve both this addition and the original
discrepancy-capture freeze.
