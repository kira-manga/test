# Frozen binding expectations for CCM v1.0.1

**Binding version1.0.0. All results NOT RUN.** These are targeted clarifications of existing CCM-01–CCM-11, not replacements for their unchanged oracles. Reuse their exact frozen original bytes, synthetic quantities and production prerequisites. All `sym:` values are runtime-bound and cannot be sent as production IDs/revisions. Required non-device integration remains required; arithmetic/controlled-port checks are supporting only.

## CCM-01/02/03/06/07 — exact incremental recognition

**Sources:** public binding; PUR §§4–5/9; DOM §§4.8/5/7; POL §1; QUAL §§2/5–7/10. **Layer:** required L2/L3/L5 plus the existing native profiles. Obtain current combined grant and sufficient full-original ceiling before each command. Select only exact eligible quantities.

| Frozen base fixture/action | Full raw claim used for ceiling | Exact new payable increment | Exact resulting facts |
| --- | --- | --- | --- |
| F-FULL: match24 accepted each | EGP240 | EGP240 | Matched24; one invoice identity, one payable allocation; recognized/due240, unmatched0. |
| F-ARRIVAL: no actual receipt | EGP240 | 0 | No positive match/allocation or payable. Saved original claim24/240 remains unmatched. |
| F-ARRIVAL: first accepted12 | EGP240 | EGP120 | First allocation12/120; cumulative recognized120; unmatched12/120. |
| F-ARRIVAL: next actual receipt12, select only remaining12 | EGP240 | EGP120 | Second distinct allocation12/120 on the same invoice identity; cumulative recognized240, not360/480; unmatched0. Original first result remains12/120. |
| F-QUALITY: each22-eligible variant | EGP240 | EGP220 | Matched22; raw claim24/240 remains;2/20 unresolved and unrecognized. No release/replacement/PO amendment. |
| F-CAPACITY: claim10, prior receipt billing18, select eligible6 | EGP100 | EGP60 | New claim matched6/60, unmatched4/40; prior18/180 unchanged; receipt cumulative billed24. |
| F-CAPACITY: two claims6 compete for remaining6 | EGP60 for each original | EGP60 from winner only | One allocation6, winner60; loser new payable0/claim6/60 preserved; cumulative billed24. |

Each successful combined command returns `purchasing.captured_invoice_matched_recognized`. Recovered same-operation results add zero allocation/payable. Exact accepted receipt capacity and remaining invoice claim capacity constrain every partial; current on-shelf stock is not invented as invoice billing capacity. Claim, ordered and actual received quantities/units remain distinct; historical12-unit conversion cannot become today's10-unit conversion.

Physical quantity/custody/reservation/value/cash changes from every command/retry/refusal are0. Synthetic physical cash remains EGP1000. Advances/settlements/credits stay0. “Due” here means remaining unpaid operational obligation, not a newly invented payment deadline. Partial recognition does not establish pre-dispute settlement eligibility.

## CCM-08/09 — combined grant, full-original limit and source-read gates

**Sources:** public binding; POL §§1–2; OWNER Master authority; INTAKE authority; DOM §§5–6; QUAL Q-SEC-05/06, Q-RES-01/02. **Layer:** required L2/L3/L5.

1. Capture-only, receiving-only, `PURCHASING_APPROVE`-only, legacy matching-only or combined-grant-absent actor: direct combined command refused; new allocation/payable0. No automatic grant is installed from another action.
2. Positive current combined grant with finite cap exactly equal to full raw claim: exact eligible command may commit. Cap one minor unit below full claim refuses with new allocation/payable0. Partial selection does not reduce the tested full-original amount: quality cap220 rejects raw240; capacity10 cap60 rejects raw100; arrival cap120 rejects raw240.
3. Explicit company-head no-ceiling setting plus otherwise sufficient current combined authority allows exact eligible work. Omitted/unresolved ceiling setting is never interpreted as unlimited; no financial effect is accepted from that assumption. Other configured action/scope/amount/percentage/category constraints still apply.
4. Source read requires all three `PURCHASING_READ`, `INVENTORY_QUANTITY_READ`, `INVENTORY_COST_READ` PERFORM grants. Omit/revoke each in turn, including stale Client state: protected read refused and no original bytes/cost data leak. With all three, return only the bounded authorized source projection and no original bytes. Original byte read/export is exercised separately under INTAKE, not inferred.
5. Real serialized grant/session revocation before commit yields0; authorized commit before revocation retains its exact original monetary result, then refuses new work. Stale heads/approvals/changed bodies follow unchanged CCM-09/10; original-result recovery remains an explicitly scoped distinct route.

No specific permission/configuration refusal code or request field shape is invented before the full public contract is published.

## CCM-05/10 — selected original qualification and immutability

**Sources:** public binding; INTAKE states/preservation; PUR §9; DOM §§2/5/7–8. **Layer:** required L2/L3/L5.

Use otherwise valid/current authority and exactly one failing source gate at a time:

| Input | Safe bound result; unchanged effects |
| --- | --- |
| No actual completed primary original selected | `purchasing.original_required`; no allocation/payable. Incomplete capture or a supplemental file is not the selected primary. |
| Selected original has a deliberately wrong expected revision against its actual completed record | `purchasing.original_revision_conflict`; no allocation/payable; never substitute a guessed revision. |
| Same-scope completed original selected but saved claim `sourceEvidenceId` points to another original, or exact supplier/reference/date association disagrees | `purchasing.original_association_mismatch`; no allocation/payable or claim rewrite. Normalized duplicate identity cannot repair the literal source association. |

A valid source passes only the separate invoice-source qualification. Preserve exact PDF bytes/hash/length, supplier original reference/date, immutable claim/source identity and `CAPTURED_AT_BRANCH`/unqualified capture history. Success event records actual original/revision, claim/line, approved PO/revision/allocation and accepted receipt/line/revision; missing or conflicting history cannot be an empty accepting registry. Cross-scope/corrupt/uncertain combined faults retain the unchanged CCM refusal/recovery invariants; full contract must bind their exact safe outcomes/precedence.

## CCM-04 — exact-only price exclusion without a future variance policy

**Sources:** public binding; PUR §5; POL §1; frozen CCM-04. **Layer:** required L2/L3/L5.

F-PRICE raw supplier claim is210, agreed PO basis200. Sufficient combined ceiling must cover210 even when only compliant line A is selected. Exact A10/100 may create payable100. B's claim5×22=110 versus agreement5×20=100 has price difference10: this exact-only command creates no B match/payable, and cannot substitute price20 or approve the10 variance. The B claim110 remains visible/unrecognized in this profile; do not relabel it as a permanently defined legal contested amount under a future policy. Price/tax/quantity variance approval, material thresholds and pre-dispute settlement remain unbound required work. No default tolerance is created by this narrow exact path.

## CCM-06/07/09/10/11 — duplicate identity, atomic recovery and presentation

**Sources:** public binding; PUR §§2/5/9; DOM §§4.8/5/7–8; INTAKE duplicates/non-effects; OWNER Master/device authority; QUAL §§7/9–10/12/14.

Keep one invoice identity across legitimate incremental partial allocations. The reused invoice guard also prevents a second full recognition when another captured original has the same local supplier invoice identity; both files/warnings and saved claims remain preserved. Neither check is a company-global offline uniqueness claim.

Inject failures before allocation/payable/result commit and after commit/before reply using actual production transactions/RPC. Expect all-or-none new business effects, exact original result/actor and zero retry increment. Full stays240; quality stays220 with raw240/unresolved20; arrival retains each original120 result while current cumulative source is240. Restart/coherent local restore retains each linkage and uncertainty/dispute, never source recapture or silent invoice approval.

CMP presentation uses these exact combined recognized amounts while retaining separate raw claim, PO agreement, receipt disposition and unresolved evidence. Source-read costs require the three current read grants; original bytes remain independently gated. No matching-only control, automatic settlement or “paid” state is introduced. All native/owner outcomes remain NOT RUN and central work remains held.
