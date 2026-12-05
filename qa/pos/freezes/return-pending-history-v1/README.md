# Return pending assessment and original history — specification v1

Status: **FROZEN / NOT RUN**. The matching immutable version is
`qa/pos/freezes/return-pending-history-v1/`. Artifact digests are in
`source-manifest.json`. This specification supports the bounded local work in
#53/#51; it does not complete returns, those Issues, or any of the 141 original
acceptance scenarios. Central implementation and execution remain deferred.

## Bounded public contract

`sales.return.case.write` v1 exposes `RECORD`, `APPEND_RECEIPT_EVIDENCE`,
`QUALIFY(caseId, expectedCaseRevision, expectedEntitlementRevision)` and `ACCEPT`.
An authorized intake records a claim even without a receipt. The case retains
asserted facts, claimed date, condition, requested remedy, timezone and any
original receipt binding. Appended photographs and asserted dates remain
evidence claims; a literal bilingual sale promise is preserved but is not a
trusted delivery record or a qualification decision.

QUALIFY has these distinct observable outcomes when no genuine qualification
source is available:

| Prerequisite | Decision | Stage | Reason | Review target |
| --- | --- | --- | --- | --- |
| No asserted sale/portion/quantity/evidence binding | No new decision; refuse | Unchanged | `RECEIPT_BINDING_REQUIRED` | No new decision target |
| Asserted binding exists; genuine original receipt is absent | `ASSESSMENT_PENDING` | `PENDING` | `ORIGINAL_RECEIPT_REQUIRED` | `EVIDENCE_OR_POLICY_REVIEW` |
| Complete genuine original receipt is bound | `ASSESSMENT_PENDING` | `PENDING` | `QUALIFICATION_SOURCE_REQUIRED` | `EVIDENCE_OR_POLICY_REVIEW` |

Both pending outcomes have no eligibility or expiry finding, no accepted return,
and no physical, refund, money, stock or entitlement effect. They preserve the
claim and continuing rights. ACCEPT without a genuine qualified decision refuses
`QUALIFIED_DECISION_REQUIRED`. A receipt-binding prerequisite does not decide
legal eligibility or enable the exceptional receiptless acceptance workflow.
Positive qualification, accepted returns and advanced entitlement histories that
are unsupported remain unavailable; accepting defaults are prohibited.

For a previously committed receipt-bound pending decision, recovery uses complete
authentic immutable original sale, quote, capture and initial entitlement
provenance from the selling branch and original finalized sale. Later current
entitlement or permission values cannot serve as original evidence. Missing,
corrupt, mismatched and wrong-source inputs cannot be repaired or invented.
An intact stored result is preserved even when its disclosure or reconstruction
must be refused. Current Master authorization governs fresh actions and every
disclosure; historical authorization never grants access now. An authorized
recovery keeps the original operation, actors, reasons, case, receipt, evidence
and promised policy unchanged.

Fresh missing-receipt assessment in RPH-02 and authentic reconstruction of the
previously receipt-bound result in RPH-10 are distinct operations. A missing
original permits no invention of evidence for either. An unavailable recovery
does not retrospectively deny the recorded claim or erase an intact result.

## Layers and execution binding

The `RPH-01`–`RPH-14` cases in `cases.md` require the actual protected endpoint,
production runtime and durable storage. Each needs L2 assertions from a fresh
storage connection and L3 coverage through both the protected same-device adapter
and real admitted-client local RPC. The designated L4 workflows additionally
need the actual application. In-memory repositories, mocked authorization,
training services and scalar snapshots do not satisfy these cases.

`RPH-V01`–`RPH-V04` are separately eligible L1 decision/value assertions only if a
documented pure boundary can be bound without altering their input meaning. Their
synthetic booleans and revision numbers authenticate nothing and cannot satisfy
any whole-case endpoint, original-history, persistence, RPC or application case.
An unavailable pure boundary is reported as unavailable, never fabricated.

Use `fixtures.json` exactly. Revision/cut aliases such as `R_INTAKE`, `R_EVIDENCE`,
`R_PENDING` and `E_INITIAL` must be captured from independently constructed
fixture cuts. Do not infer a production starting revision or increment. Bind
generated IDs once to the supplied fixture aliases and retain the binding with
the run. Separate copies isolate every case; negative operations compare against
the cut immediately before the attempted operation. Capture real checkout
originals, including their immutable provenance; writing a plausible synthetic
row or asserting `authentic=true` is insufficient.

Fixture `inherits` means take the named fixture and replace each explicitly
overridden field in full. Resolve named references and aliases before wiring;
retain the resolved input with the run. Food identity overrides apply to its
sale/quote/capture/portion/receipt/case/operation identifiers. Other isolated case
copies use their own storage and retain the frozen aliases. Evidence content is
an exact synthetic scalar; G1 includes construction of a bounded synthetic image
carrying that text if the real evidence surface requires image bytes.

Execute local variants N0, N1 and N2 (healthy LAN, WAN unavailable, and WAN
unavailable without standby), plus each case's N3–N7 variants. A disconnected
client cannot finalize. No central lookup or acknowledgement is required for
ordinary same-branch local behavior. Required master/client roles remain Windows,
macOS, Android, iPhone and iPad, with each production storage driver. Simulator or
JVM results do not qualify untested native platforms or physical lifecycle.

## Construction gaps and reporting

| Gap | Required binding; no substitute allowed |
| --- | --- |
| G1 | Concrete request/response fields, authenticated permissions and evidence-binding schema for the four public actions; preserve the frozen semantic values. |
| G2 | The documented `expectedEntitlementRevision` value for an asserted binding with no genuine receipt. Do not assume zero, null, an unlimited grant or fabricated initial entitlement. `RPH-02` remains construction-blocked until this is supplied. |
| G3 | Real sale/quote/capture and initial-entitlement provenance constructors and read surfaces. Their absence blocks full original-history execution, not the independent assertions. |
| G4 | Exact error codes for stale revisions, scope/authentication denial, invalid history and unsupported histories are not supplied. The frozen outcome is refusal/unavailability with the stated unchanged state; bind documented codes separately without substituting a success. |
| G5 | A supported coherent local restore/fault harness and fresh authorized recovery/disclosure path. Unsupported advanced entitlement histories remain unexecuted; do not fabricate accepted-return provenance to make them available. |
| G6 | A separately exposed pure boundary, required platform/runtime/RPC availability and L4 intake/review/recovery flows. Missing surfaces remain explicitly unverified. |

No unresolved owner business choice is assumed by this bounded contract. Unknown
construction details and missing execution environments are gaps, not passes.
Record case/version, fixture and alias binding, exact tested revision, layer,
platform/driver/role, network/fault cut, observed outcome and effect comparisons.
Publish concise outcomes and gaps; keep operational attribution separately.
Preserve this v1 and any failed outcome. A changed oracle needs a new version and
requirements-based rationale. Full RET-01/02/03/04/09/10/11/12/13 behavior, the rest
of the original 141 scenarios and all applicable quality gates remain required.
