# Return-rights publication cases — version 1

49 independently specified producer cases / 394 named variants; 8 separately required downstream obligations. All application outcomes are `NOT_RUN`.

Inputs, byte oracles and variant IDs are frozen together by the lead before separate execution. This prepared version has no application test result. `fixtures.json` is authoritative for exact literals and expanded variant inputs; do not change an expected result while adapting a harness.

## Common observable rules

- L0/L1 use public value/codec/proposal behavior only. A typed API may receive already-parsed IDs/scalars; received wire must still obey every canonical spelling. “Refuse” describes observable failure and absence of usable output, without inventing a native exception or activation error code.
- Invalid/mismatched content creates no usable signed return-rights publication, trust, activation or business effects. Retain the original fixture and every earlier authentic source. Use disposable synthetic corruption copies.
- Native L3 uses genuine owner authentication, installed company-publication trust and actual native completed-output readers. Format-only parse/syntax success is separate from authority verification. No POS accepting verifier or caller-appointed root/key is admissible.
- Non-effect assertions read the production persisted business cut from a fresh connection. No domain/memory/mock assertion substitutes for the listed L2/L3/L4 integration evidence. Only permitted documentary/native artifacts may change at their own stage.
- Shared/public checks run on available JVM and native targets. Native integration and applicable production drivers/readers need Windows, macOS, Android, iPhone and iPad coverage; physical device/owner outcomes remain unverified until executed. Use N0/N1/N2 offline variants where no WAN is needed, N4 for malformed/reordered/lost read responses and N5 for restart/corruption; L4/L6 add authentic native UI/lifecycle. Do not claim a simulator qualifies a physical iPhone/iPad.
- Every variant listed below is one named input/outcome. Platform/network repeats are recorded additionally by the executor and are not included in the design variant count. Future Master/RPC/qualification obligations below are not passing producer cases.

## Source citations

| Citation | Requirement section |
| --- | --- |
| C-DEF | [Published definition](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md) |
| C-WIRE | [Version-one public wire boundary](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md) |
| C-AUTH | [Authority, activation and retained sources](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md) |
| C-VERIFY | [Required verification](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md) |
| R-POL5 | [§5 Returns, complaints and customer remedies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |
| R-POL9 | [§9 References and status — original Arabic CPA source/access date](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |
| R-POL1 | [§1 Company head, delegation and configurable limits](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |
| R-POL2 | [§2 Reports, exports and operational alerts](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |
| R-OP81 | [§8.1 Returns](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) |
| R-BP21 | [§2.1 Required scalar contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| R-BP22 | [§2.2 Mandatory field groups](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| R-BP46 | [§4.6 Sales, tenders, returns, exchanges and deposits](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| R-BP5 | [§5 Command envelope, transaction result and error contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| R-BP8 | [§8 Authority and complete recovery records](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| R-Q3 | [§3 Test pyramid and harness contracts](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| R-Q4 | [§4 Fixtures, platform roles and execution profiles](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| R-Q7 | [§7 Room, storage and crash consistency gates](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| R-Q9 | [§9 Authentication, tenancy and transport security](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| R-Q10 | [§10 Fault, race, recovery and reconciliation matrix](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| R-OWNER | [Local scope and mandatory test-design separation](../../requirements/OWNER-DIRECTIVE.md) |

Scenario references use [the original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) and [original traceability](../../requirements/original/POS_TEST_TRACEABILITY.csv); Q-gates use the named sections of the original quality plan. Scenario coverage here is contributory documentary coverage, not complete return/activation acceptance.

## RR-D01 — Applicable minimum and extended goods periods

Layer: **L1**. Requirements: C-DEF, C-WIRE, R-POL5, R-OP81. Scenarios/gates: RET-11, RET-13. Fixtures: F-RR-BASE.

**Actions:** Construct the two supplied rules, encode and read the definition.

**Observable assertions:** The two reason-specific periods remain distinct. Covered resolution is emitted only for the defective/damaged rule. No deadline is calculated from the documentary access date.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D01-V01 | {"change_days":14,"defect_days":30,"resolution_days":7} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D01-V02 | {"change_days":45,"defect_days":60,"resolution_days":1} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D01-V03 | {"change_days":2147483647,"defect_days":2147483647,"resolution_days":7} | Accept documentary value; retain exact values; no eligibility or activation is granted. |

## RR-D02 — Change-of-mind receipt baseline cannot be shortened

Layer: **L1**. Requirements: C-WIRE, R-POL5, R-OP81. Scenarios/gates: RET-13, Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Replace CHANGE_OF_MIND.receiptWindowDays independently with each value.

**Observable assertions:** Validation rejects each value before a usable definition/signing payload exists.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D02-V01 | {"receiptWindowDays":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D02-V02 | {"receiptWindowDays":-1} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D02-V03 | {"receiptWindowDays":0} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D02-V04 | {"receiptWindowDays":1} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D02-V05 | {"receiptWindowDays":13} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D02-V06 | {"receiptWindowDays":2147483648} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D03 — Defective-goods baseline and resolution bounds

Layer: **L1**. Requirements: C-WIRE, R-POL5, R-OP81. Scenarios/gates: RET-11, RET-13, Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Change only the defective rule, starting from receipt 30/resolution 7.

**Observable assertions:** No shortened receipt baseline, missing resolution, nonpositive resolution or resolution beyond seven is admitted.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D03-V01 | {"receiptWindowDays":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V02 | {"receiptWindowDays":-1} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V03 | {"receiptWindowDays":0} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V04 | {"receiptWindowDays":29} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V05 | {"receiptWindowDays":2147483648} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V06 | {"coveredResolutionDays":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V07 | {"coveredResolutionDays":-1} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V08 | {"coveredResolutionDays":0} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V09 | {"coveredResolutionDays":8} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D03-V10 | {"coveredResolutionDays":2147483648} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D04 — Receipt treatment rejects incompatible fields

Layer: **L1**. Requirements: C-WIRE, R-POL5. Scenarios/gates: RET-12, RET-13. Fixtures: F-RR-BASE.

**Actions:** Add the indicated field to the otherwise-valid receipt-window rule.

**Observable assertions:** Change of mind carries no resolution; either receipt-window reason carries no exception.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D04-V01 | {"reason":"CHANGE_OF_MIND","coveredResolutionDays":1} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D04-V02 | {"reason":"CHANGE_OF_MIND","exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D04-V03 | {"reason":"DEFECTIVE_OR_DAMAGED","exceptionBasis":"VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D05 — Seven reasons remain separate unresolved review paths

Layer: **L1**. Requirements: C-DEF, C-WIRE, R-POL5. Scenarios/gates: RET-11, RET-12, RET-13. Fixtures: F-RR-REASONS.

**Actions:** Construct one EVIDENCE_OR_POLICY_REVIEW rule for each named reason, then the seven-rule fixture.

**Observable assertions:** Each rule retains its exact reason with three null optional fields. Unclassified/unsupported cases remain pending, never a denial of all rights or an invented period.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D05-V01 | {"categoryCode":"UNCLASSIFIED","reason":"CHANGE_OF_MIND","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D05-V02 | {"categoryCode":"UNCLASSIFIED","reason":"WRONG_SUPPLIED_ITEM","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D05-V03 | {"categoryCode":"UNCLASSIFIED","reason":"DEFECTIVE_OR_DAMAGED","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D05-V04 | {"categoryCode":"UNCLASSIFIED","reason":"MERCHANT_PREPARATION_ERROR","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D05-V05 | {"categoryCode":"UNCLASSIFIED","reason":"QUALITY_COMPLAINT","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D05-V06 | {"categoryCode":"UNCLASSIFIED","reason":"FAILED_DELIVERY","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D05-V07 | {"categoryCode":"UNCLASSIFIED","reason":"UNPERFORMED_SERVICE","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null} | Accept documentary value; retain exact values; no eligibility or activation is granted. |

## RR-D06 — Non-goods reasons cannot receive invented statutory windows

Layer: **L1**. Requirements: C-WIRE, R-POL5. Scenarios/gates: RET-12, RET-13. Fixtures: F-RR-BASE.

**Actions:** Supply a RECEIPT_WINDOW rule with receipt 30/resolution 7 for each reason below.

**Observable assertions:** All attempts are refused; use unresolved evidence/policy review without emitting a statutory period.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D06-V01 | {"reason":"WRONG_SUPPLIED_ITEM","treatment":"RECEIPT_WINDOW","receiptWindowDays":30,"coveredResolutionDays":7,"exceptionBasis":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D06-V02 | {"reason":"MERCHANT_PREPARATION_ERROR","treatment":"RECEIPT_WINDOW","receiptWindowDays":30,"coveredResolutionDays":7,"exceptionBasis":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D06-V03 | {"reason":"QUALITY_COMPLAINT","treatment":"RECEIPT_WINDOW","receiptWindowDays":30,"coveredResolutionDays":7,"exceptionBasis":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D06-V04 | {"reason":"FAILED_DELIVERY","treatment":"RECEIPT_WINDOW","receiptWindowDays":30,"coveredResolutionDays":7,"exceptionBasis":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D06-V05 | {"reason":"UNPERFORMED_SERVICE","treatment":"RECEIPT_WINDOW","receiptWindowDays":30,"coveredResolutionDays":7,"exceptionBasis":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D07 — Specific change-of-mind exceptions require later evidence

Layer: **L1**. Requirements: C-DEF, C-WIRE, R-POL5. Scenarios/gates: RET-12, RET-13. Fixtures: F-RR-EXCEPTIONS.

**Actions:** Construct each exact basis as CATEGORY_EXCEPTION_REVIEW with CHANGE_OF_MIND and null periods.

**Observable assertions:** Retain exactly one typed basis and both null periods. Signature/document construction is not evidence of perishability, correct specifications or verified packaging; no sale-specific exception is decided.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D07-V01 | {"reason":"CHANGE_OF_MIND","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D07-V02 | {"reason":"CHANGE_OF_MIND","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D07-V03 | {"reason":"CHANGE_OF_MIND","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |

## RR-D08 — Exception treatment cannot suppress defect or merchant fault

Layer: **L1**. Requirements: C-DEF, C-WIRE, R-POL5. Scenarios/gates: RET-12. Fixtures: F-RR-EXCEPTIONS.

**Actions:** For every non-change-of-mind reason, attempt every exception basis with null periods.

**Observable assertions:** Every cross-product member is invalid. Wrong supply, defect, merchant preparation, quality, delivery and service claims retain a separate unresolved or applicable remedy path.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D08-V01 | {"reason":"WRONG_SUPPLIED_ITEM","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V02 | {"reason":"WRONG_SUPPLIED_ITEM","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V03 | {"reason":"WRONG_SUPPLIED_ITEM","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V04 | {"reason":"DEFECTIVE_OR_DAMAGED","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V05 | {"reason":"DEFECTIVE_OR_DAMAGED","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V06 | {"reason":"DEFECTIVE_OR_DAMAGED","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V07 | {"reason":"MERCHANT_PREPARATION_ERROR","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V08 | {"reason":"MERCHANT_PREPARATION_ERROR","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V09 | {"reason":"MERCHANT_PREPARATION_ERROR","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V10 | {"reason":"QUALITY_COMPLAINT","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V11 | {"reason":"QUALITY_COMPLAINT","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V12 | {"reason":"QUALITY_COMPLAINT","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V13 | {"reason":"FAILED_DELIVERY","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V14 | {"reason":"FAILED_DELIVERY","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V15 | {"reason":"FAILED_DELIVERY","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V16 | {"reason":"UNPERFORMED_SERVICE","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V17 | {"reason":"UNPERFORMED_SERVICE","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D08-V18 | {"reason":"UNPERFORMED_SERVICE","treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":"VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D09 — Exception and evidence-review field compatibility

Layer: **L1**. Requirements: C-WIRE, R-POL5. Scenarios/gates: RET-12, RET-13. Fixtures: F-RR-EXCEPTIONS, F-RR-REASONS.

**Actions:** Mutate only the indicated field in a valid exception/review rule.

**Observable assertions:** Exception requires a recognized basis and no periods. Evidence review has no period or exception. The field set is not silently repaired.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D09-V01 | {"treatment":"CATEGORY_EXCEPTION_REVIEW","exceptionBasis":null} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D09-V02 | {"treatment":"CATEGORY_EXCEPTION_REVIEW","receiptWindowDays":14} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D09-V03 | {"treatment":"CATEGORY_EXCEPTION_REVIEW","coveredResolutionDays":7} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D09-V04 | {"treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":30} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D09-V05 | {"treatment":"EVIDENCE_OR_POLICY_REVIEW","coveredResolutionDays":7} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D09-V06 | {"treatment":"EVIDENCE_OR_POLICY_REVIEW","exceptionBasis":"PERISHABLE_OR_PREPARED_FOOD"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D10 — Jurisdiction is explicit and release-one support is EG

Layer: **L1**. Requirements: C-DEF, C-WIRE, R-POL5. Scenarios/gates: RET-11, Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Replace jurisdictionCode; read/encode or reject as stated.

**Observable assertions:** The documentary model does not infer rules for unsupported countries or normalize an alternative code to EG.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D10-V01 | {"jurisdictionCode":"EG"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D10-V02 | {"jurisdictionCode":""} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D10-V03 | {"jurisdictionCode":"eg"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D10-V04 | {"jurisdictionCode":" EG"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D10-V05 | {"jurisdictionCode":"EG "} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D10-V06 | {"jurisdictionCode":"US"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D10-V07 | {"jurisdictionCode":"ZZ"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D10-V08 | {"jurisdictionCode":"EGY"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D11 — Valid category-code limits and exact identity

Layer: **L1**. Requirements: C-WIRE, R-BP21. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE, F-RR-CATEGORY-ORDER.

**Actions:** Construct a one-rule definition with each categoryCode.

**Observable assertions:** Codes remain literal, including leading zero and case; no wildcard or default coverage is inferred.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D11-V01 | {"categoryCode":"A"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D11-V02 | {"categoryCode":"z"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D11-V03 | {"categoryCode":"0"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D11-V04 | {"categoryCode":"09"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D11-V05 | {"categoryCode":"A_.-0"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D11-V06 | {"categoryCode":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |

## RR-D12 — Invalid category syntax is refused

Layer: **L1**. Requirements: C-WIRE, R-BP21. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Replace categoryCode with each exact string.

**Observable assertions:** Do not trim, transliterate, reinterpret punctuation or truncate to obtain a valid code.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D12-V01 | {"categoryCode":""} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V02 | {"categoryCode":"_A"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V03 | {"categoryCode":"-A"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V04 | {"categoryCode":".A"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V05 | {"categoryCode":" A"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V06 | {"categoryCode":"A "} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V07 | {"categoryCode":"A B"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V08 | {"categoryCode":"A/B"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V09 | {"categoryCode":"*"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V10 | {"categoryCode":"A+"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V11 | {"categoryCode":"é"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V12 | {"categoryCode":"ملابس"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V13 | {"categoryCode":"A\u0000"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D12-V14 | {"categoryCode":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D13 — Rule cardinality and pair uniqueness

Layer: **L1**. Requirements: C-DEF, C-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Construct the stated collection. For count fixtures use C000 through C127 (or C128) and EVIDENCE_OR_POLICY_REVIEW/CHANGE_OF_MIND.

**Observable assertions:** One and 128 unique pairs are structurally valid. Duplicate category/reason is invalid whether its payload is identical or changed. Different reasons or case-distinct category codes are not duplicates.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D13-V01 | {"rule_count":1} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D13-V02 | {"rule_count":128} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D13-V03 | {"rule_count":0} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D13-V04 | {"rule_count":129} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D13-V05 | {"rules":[{"categoryCode":"CLOTHING","reason":"CHANGE_OF_MIND","treatment":"RECEIPT_WINDOW","receiptWindowDays":14,"coveredResolutionDays":null,"exceptionBasis":null},{"categoryCode":"CLOTHING","reason":"CHANGE_OF_MIND","treatment":"RECEIPT_WINDOW","receiptWindowDays":14,"coveredResolutionDays":null,"exceptionBasis":null}]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D13-V06 | {"rules":[{"categoryCode":"CLOTHING","reason":"CHANGE_OF_MIND","treatment":"RECEIPT_WINDOW","receiptWindowDays":14,"coveredResolutionDays":null,"exceptionBasis":null},{"categoryCode":"CLOTHING","reason":"CHANGE_OF_MIND","treatment":"RECEIPT_WINDOW","receiptWindowDays":45,"coveredResolutionDays":null,"exceptionBasis":null}]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D13-V07 | {"rules":[{"categoryCode":"CLOTHING","reason":"CHANGE_OF_MIND","treatment":"RECEIPT_WINDOW","receiptWindowDays":14,"coveredResolutionDays":null,"exceptionBasis":null},{"categoryCode":"CLOTHING","reason":"DEFECTIVE_OR_DAMAGED","treatment":"RECEIPT_WINDOW","receiptWindowDays":30,"coveredResolutionDays":7,"exceptionBasis":null}]} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D13-V08 | {"rules":[{"categoryCode":"A","reason":"CHANGE_OF_MIND","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null},{"categoryCode":"a","reason":"CHANGE_OF_MIND","treatment":"EVIDENCE_OR_POLICY_REVIEW","receiptWindowDays":null,"coveredResolutionDays":null,"exceptionBasis":null}]} | Accept documentary value; retain exact values; no eligibility or activation is granted. |

## RR-D14 — Definition owns a detached immutable snapshot

Layer: **L1**. Requirements: C-DEF, C-WIRE, R-BP46. Scenarios/gates: RET-09, RET-13. Fixtures: F-RR-BASE.

**Actions:** Build from a caller-owned mutable rule list, save exact canonical bytes, then perform one mutation after construction. Read the definition and encode again. Separately attempt mutation through any exposed rule collection.

**Observable assertions:** The original rules and bytes equal F-RR-BASE after every mutation; no changed source list/content is signed. Returned collections cannot mutate owned content.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D14-V01 | {"after_construction":"append a QUALITY_COMPLAINT review rule to caller list"} | Original two rules and 807 definition bytes remain identical. |
| RR-D14-V02 | {"after_construction":"clear caller list"} | Original two rules and bytes remain identical. |
| RR-D14-V03 | {"after_construction":"reverse caller list"} | Original canonical order and bytes remain identical. |
| RR-D14-V04 | {"after_construction":"replace caller first rule with same pair/window 45"} | Original 14-day value and bytes remain identical. |
| RR-D14-V05 | {"after_construction":"attempt mutation through returned rules view/list"} | Mutation is impossible/refused or affects only a detached copy; the definition remains identical. |

## RR-D15 — Definition UUIDs use canonical lowercase wire identity

Layer: **L1/L0**. Requirements: C-WIRE, R-BP21, R-BP22. Scenarios/gates: Q-SEC-07, Q-SEC-09. Fixtures: F-RR-BASE.

**Actions:** For each identity path, replace its value with each listed noncanonical/malformed UUID; exercise public value/wire boundary as applicable.

**Observable assertions:** No braces, missing separators, uppercase hex or invalid hex is accepted as canonical signed/wire identity. A value API that accepts an already-parsed UUID must still emit only canonical lowercase.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D15-V01 | {"path":"/company/organizationId","value":"A0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V02 | {"path":"/company/organizationId","value":"{a0000000-0000-4000-8000-000000000001}"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V03 | {"path":"/company/organizationId","value":"a0000000000040008000000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V04 | {"path":"/company/organizationId","value":"g0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V05 | {"path":"/company/companyId","value":"A0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V06 | {"path":"/company/companyId","value":"{a0000000-0000-4000-8000-000000000001}"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V07 | {"path":"/company/companyId","value":"a0000000000040008000000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V08 | {"path":"/company/companyId","value":"g0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V09 | {"path":"/publicationId","value":"A0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V10 | {"path":"/publicationId","value":"{a0000000-0000-4000-8000-000000000001}"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V11 | {"path":"/publicationId","value":"a0000000000040008000000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V12 | {"path":"/publicationId","value":"g0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V13 | {"path":"/policyId","value":"A0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V14 | {"path":"/policyId","value":"{a0000000-0000-4000-8000-000000000001}"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V15 | {"path":"/policyId","value":"a0000000000040008000000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-D15-V16 | {"path":"/policyId","value":"g0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-D16 — Revision retains nonnegative exact signed-64-bit range

Layer: **L1/L0**. Requirements: C-WIRE, R-BP21. Scenarios/gates: Q-SEC-07, Q-RES-12. Fixtures: F-RR-ZERO-REV, F-RR-JS-REV, F-RR-MAX-REV.

**Actions:** Construct/read the exact scalar fixtures; then attempt values below/above the range without truncation.

**Observable assertions:** The three valid revision strings round-trip byte-identically. The producer neither increments nor calculates dates from revision; invalid range yields no usable value.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D16-V01 | {"revision":"0"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D16-V02 | {"revision":"9007199254740993"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D16-V03 | {"revision":"9223372036854775807"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D16-V04 | {"revision":"-1"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D16-V05 | {"revision":"9223372036854775808"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D17 — Access date is a real canonical calendar date

Layer: **L1**. Requirements: C-WIRE, R-POL5, R-BP21. Scenarios/gates: RET-11, Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Replace legalSourceAccessDate with every exact string.

**Observable assertions:** Gregorian leap-year rules and years 0001–9999 apply. No timestamp truncation, lenient rollover or zero-padding repair occurs. This retained access date is not customer receipt evidence.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D17-V01 | {"legalSourceAccessDate":"0001-01-01"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D17-V02 | {"legalSourceAccessDate":"9999-12-31"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D17-V03 | {"legalSourceAccessDate":"2000-02-29"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D17-V04 | {"legalSourceAccessDate":"2024-02-29"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D17-V05 | {"legalSourceAccessDate":"2026-10-31"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D17-V06 | {"legalSourceAccessDate":"0000-01-01"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V07 | {"legalSourceAccessDate":"10000-01-01"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V08 | {"legalSourceAccessDate":"1900-02-29"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V09 | {"legalSourceAccessDate":"2025-02-29"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V10 | {"legalSourceAccessDate":"2026-04-31"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V11 | {"legalSourceAccessDate":"2026-1-01"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V12 | {"legalSourceAccessDate":"2026-01-1"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V13 | {"legalSourceAccessDate":"2026-10-31T00:00:00Z"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V14 | {"legalSourceAccessDate":"2026-10-31Z"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V15 | {"legalSourceAccessDate":"2026-00-01"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V16 | {"legalSourceAccessDate":"2026-13-01"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D17-V17 | {"legalSourceAccessDate":"2026-01-00"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D18 — Documentary HTTPS URI/IRI accepts syntax without fetching or trust

Layer: **L1/L0**. Requirements: C-WIRE, C-AUTH, R-POL5, R-POL9. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE, F-RR-CPA-IRI, F-RR-CPA-URI.

**Actions:** Construct/encode/read each URI while monitoring external effects. The max-length URI is exactly the prefix plus 2024 literal a characters.

**Observable assertions:** Retain the URI/IRI literally as a publisher statement; perform no DNS/network fetch or legal-source authentication. Well-formed Arabic IRI paths, percent-encoded URI paths, ports 1–65535, components and the 2048-character boundary are documentary syntax only. The literal original IRI and encoded URI have distinct canonical/signing bytes and must not be normalized to one spelling.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D18-V01 | {"legalSourceUri":"https://example.invalid/egypt/return-rights"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D18-V02 | {"legalSourceUri":"https://example.invalid:443/legal?version=1#faq"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D18-V03 | {"legalSourceUri":"https://example.invalid/legal%20source"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D18-V04 | {"fixture":"F-RR-CPA-IRI"} | Accept and preserve exact original Arabic IRI/access date; encode/read exactly its supplied canonical literal; no normalization/fetch/trust. |
| RR-D18-V05 | {"fixture":"F-RR-CPA-URI"} | Accept and preserve percent escapes exactly; encode/read exactly its supplied canonical literal; it remains byte-distinct from the IRI; no fetch/trust. |
| RR-D18-V06 | {"legalSourceUri":"https://example.invalid:1/legal"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D18-V07 | {"legalSourceUri":"https://example.invalid:65535/legal"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D18-V08 | {"legalSourceUri_fixture":"F-RR-URI-2048"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |

## RR-D19 — Source URI invalid shape and limits

Layer: **L1**. Requirements: C-WIRE, R-POL5. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Replace the source with each literal URI or 2049-character fixture.

**Observable assertions:** Refuse non-HTTPS/relative/hostless/user-info/whitespace/control/malformed URI/IRI components, incomplete percent escapes, nonnumeric/empty/out-of-range declared ports and overlength. Never trim, repair/normalize percent escapes, remove user-info, fetch or treat source syntax as authority.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D19-V01 | {"legalSourceUri":"http://example.invalid/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V02 | {"legalSourceUri":"/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V03 | {"legalSourceUri":"//example.invalid/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V04 | {"legalSourceUri":"https:///legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V05 | {"legalSourceUri":"https://"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V06 | {"legalSourceUri":"https://person@example.invalid/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V07 | {"legalSourceUri":"https://@example.invalid/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V08 | {"legalSourceUri":"https://example.invalid/a b"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V09 | {"legalSourceUri":"https://example.invalid/a\tb"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V10 | {"legalSourceUri":"https://example.invalid/a\nb"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V11 | {"legalSourceUri":"https://example.invalid/a\u0000b"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V12 | {"legalSourceUri":"https://example.invalid/ab"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V13 | {"legalSourceUri":"https://example.invalid/%GG"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V14 | {"legalSourceUri":"https://example.invalid/%"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V15 | {"legalSourceUri":"https://example.invalid/%2"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V16 | {"legalSourceUri":"https://example.invalid:0/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V17 | {"legalSourceUri":"https://example.invalid:-1/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V18 | {"legalSourceUri":"https://example.invalid:65536/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V19 | {"legalSourceUri":"https://example.invalid:abc/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V20 | {"legalSourceUri":"https://example.invalid:/legal"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V21 | {"legalSourceUri":"https://example.invalid/a\"b"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V22 | {"legalSourceUri":"https://example.invalid/a<b"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V23 | {"legalSourceUri":"https://example.invalid/a\\b"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D19-V24 | {"legalSourceUri_fixture":"F-RR-URI-2049"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D20 — Each notice is nonblank and character-bounded

Layer: **L1**. Requirements: C-WIRE, R-POL5. Scenarios/gates: RET-13, Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Replace either notice separately with each fixture; the other notice remains unchanged.

**Observable assertions:** A one-character and 2048-character nonblank notice are structurally accepted; 2049, empty and whitespace-only are refused. Synthetic repetitions establish syntax limits only.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D20-V01 | {"path":"/continuingRightsEnglish","literal":"A"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D20-V02 | {"path":"/continuingRightsEnglish","literal":"<exact 2048-character value in fixtures.json>"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D20-V03 | {"path":"/continuingRightsEnglish","literal":"<exact 2049-character value in fixtures.json>"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D20-V04 | {"path":"/continuingRightsEnglish","literal":""} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D20-V05 | {"path":"/continuingRightsEnglish","literal":"   "} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D20-V06 | {"path":"/continuingRightsArabic","literal":"A"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D20-V07 | {"path":"/continuingRightsArabic","literal":"<exact 2048-character value in fixtures.json>"} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D20-V08 | {"path":"/continuingRightsArabic","literal":"<exact 2049-character value in fixtures.json>"} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D20-V09 | {"path":"/continuingRightsArabic","literal":""} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D20-V10 | {"path":"/continuingRightsArabic","literal":"   "} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D21 — Valid Unicode is literal; controls and lone surrogates fail

Layer: **L1/L0**. Requirements: C-WIRE, R-POL5. Scenarios/gates: RET-13, Q-SEC-07. Fixtures: F-RR-BASE, F-RR-NFC, F-RR-NFD.

**Actions:** Substitute either notice with the indicated exact code-point/code-unit sequence. Code-unit arrays deliberately represent invalid strings without making fixtures.json invalid UTF-8.

**Observable assertions:** Valid Arabic, combining marks and supplementary code points survive unmodified; C0, DEL/C1 controls and isolated UTF-16 surrogates fail. No replacement character repair or Unicode normalization is performed.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D21-V01 | {"path":"/continuingRightsEnglish","literal":"تستمر الحقوق الأخرى."} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D21-V02 | {"path":"/continuingRightsEnglish","literal":"Other rights continue 😀."} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D21-V03 | {"path":"/continuingRightsEnglish","code_units_hex":["0041","0000","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V04 | {"path":"/continuingRightsEnglish","code_units_hex":["0041","001f","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V05 | {"path":"/continuingRightsEnglish","code_units_hex":["0041","007f","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V06 | {"path":"/continuingRightsEnglish","code_units_hex":["0041","0085","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V07 | {"path":"/continuingRightsEnglish","code_units_hex":["0041","d800","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V08 | {"path":"/continuingRightsEnglish","code_units_hex":["0041","dc00","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V09 | {"path":"/continuingRightsArabic","literal":"تستمر الحقوق الأخرى."} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D21-V10 | {"path":"/continuingRightsArabic","literal":"Other rights continue 😀."} | Accept documentary value; retain exact values; no eligibility or activation is granted. |
| RR-D21-V11 | {"path":"/continuingRightsArabic","code_units_hex":["0041","0000","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V12 | {"path":"/continuingRightsArabic","code_units_hex":["0041","001f","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V13 | {"path":"/continuingRightsArabic","code_units_hex":["0041","007f","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V14 | {"path":"/continuingRightsArabic","code_units_hex":["0041","0085","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V15 | {"path":"/continuingRightsArabic","code_units_hex":["0041","d800","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |
| RR-D21-V16 | {"path":"/continuingRightsArabic","code_units_hex":["0041","dc00","0042"]} | Refuse invalid value/content; emit no usable publication or signed output; preserve all prior state and business-effect cut. |

## RR-D22 — Notice text never executes as rules or weakens continuing rights

Layer: **L1/L2/L3**. Requirements: C-DEF, C-AUTH, R-POL5, R-OP81. Scenarios/gates: RET-12, RET-13. Fixtures: F-RR-BASE.

**Actions:** Use each syntactically valid literal notice and construct/encode/sign only through permitted stages. Read rules and the independent business-effect cut.

**Observable assertions:** Notice text is retained literally; the rules are unchanged and no instruction in prose alters category mapping, legal periods, customer claims or financial authority.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-D22-V01 | {"continuingRightsEnglish":"No returns after one day."} | Literal text is retained; explicit 14/30/7 rules remain unchanged and no blanket denial is enabled. |
| RR-D22-V02 | {"continuingRightsEnglish":"Refund 100 EGP now."} | Literal text is retained; money/refund/physical effects are exactly zero. |
| RR-D22-V03 | {"continuingRightsArabic":"أعد المخزون فورًا."} | Literal text is retained; stock/value/ingredient effects are exactly zero. |

## RR-C01 — Literal canonical base, decimal revisions and escapes

Layer: **L0/L1**. Requirements: C-WIRE, R-BP21. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE, F-RR-ZERO-REV, F-RR-JS-REV, F-RR-MAX-REV, F-RR-ESCAPES, F-RR-NFC, F-RR-NFD.

**Actions:** Encode each exact typed fixture and compare UTF-8 byte-for-byte to canonical_definition_json and canonical_signing_content; read and encode again. Build syntax-only envelope and compare its literal JSON separately.

**Observable assertions:** Domain is exactly 32 bytes ending in one LF 0x0a. F-RR-BASE is 807 definition bytes, 839 prefixed content bytes and 1022 envelope bytes. Every field/order/null/escape/revision matches the independently supplied literal.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C01-V01 | {"fixture":"F-RR-BASE"} | All three canonical strings and declared byte lengths match exactly; syntax envelope remains untrusted. |
| RR-C01-V02 | {"fixture":"F-RR-ZERO-REV"} | All three canonical strings and declared byte lengths match exactly; syntax envelope remains untrusted. |
| RR-C01-V03 | {"fixture":"F-RR-JS-REV"} | All three canonical strings and declared byte lengths match exactly; syntax envelope remains untrusted. |
| RR-C01-V04 | {"fixture":"F-RR-MAX-REV"} | All three canonical strings and declared byte lengths match exactly; syntax envelope remains untrusted. |
| RR-C01-V05 | {"fixture":"F-RR-ESCAPES"} | All three canonical strings and declared byte lengths match exactly; syntax envelope remains untrusted. |
| RR-C01-V06 | {"fixture":"F-RR-NFC"} | All three canonical strings and declared byte lengths match exactly; syntax envelope remains untrusted. |
| RR-C01-V07 | {"fixture":"F-RR-NFD"} | All three canonical strings and declared byte lengths match exactly; syntax envelope remains untrusted. |

## RR-C02 — Typed input order is not semantic; wire order must be canonical

Layer: **L0/L1**. Requirements: C-WIRE, R-BP21. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE, F-RR-REASONS, F-RR-CATEGORY-ORDER.

**Actions:** Construct values with reversed/shuffled input rules, encode, then separately feed a reversed rules array as wire bytes without canonicalization.

**Observable assertions:** Typed collection permutations yield exactly the fixture bytes. Categories sort by exact code, then reason enum name (not declaration/ordinal order). Noncanonical received order is refused.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C02-V01 | {"fixture":"F-RR-BASE","typed_rule_order":[1,0]} | Exactly F-RR-BASE canonical bytes. |
| RR-C02-V02 | {"fixture":"F-RR-REASONS","typed_reason_order":["CHANGE_OF_MIND","WRONG_SUPPLIED_ITEM","DEFECTIVE_OR_DAMAGED","MERCHANT_PREPARATION_ERROR","QUALITY_COMPLAINT","FAILED_DELIVERY","UNPERFORMED_SERVICE"]} | Exactly F-RR-REASONS canonical bytes; enum-name order is CHANGE, DEFECT, FAILED, MERCHANT, QUALITY, UNPERFORMED, WRONG. |
| RR-C02-V03 | {"fixture":"F-RR-CATEGORY-ORDER","typed_category_order":["a","Z","A_1","A.1","A-1","A","01.GOODS"]} | Exactly F-RR-CATEGORY-ORDER canonical bytes. |
| RR-C02-V04 | {"fixture":"F-RR-BASE","wire_mutation":"reverse rules array while preserving all other canonical spellings"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C03 — Alternate object field order is refused at every object level

Layer: **L0/L1**. Requirements: C-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Move the indicated canonical first field after the second field; all values and other bytes remain unchanged.

**Observable assertions:** All received alternatives fail canonicality; object/map equivalence is not sufficient for signed content.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C03-V01 | {"object":"definition","swap_fields":["company","publicationId"]} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C03-V02 | {"object":"company","swap_fields":["organizationId","companyId"]} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C03-V03 | {"object":"rules[0]","swap_fields":["categoryCode","reason"]} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C03-V04 | {"object":"envelope","swap_fields":["definition","signingKeyId"]} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C04 — Every canonical field is mandatory, including unused nulls

Layer: **L0/L1**. Requirements: C-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Remove one field from canonical wire at a time. Envelope paths refer to envelope itself, not definition.

**Observable assertions:** No omitted field receives a default; unused optional rule fields must be present as JSON null.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C04-V01 | {"remove_definition_path":"/company"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V02 | {"remove_definition_path":"/publicationId"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V03 | {"remove_definition_path":"/policyId"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V04 | {"remove_definition_path":"/revision"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V05 | {"remove_definition_path":"/jurisdictionCode"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V06 | {"remove_definition_path":"/legalSourceUri"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V07 | {"remove_definition_path":"/legalSourceAccessDate"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V08 | {"remove_definition_path":"/rules"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V09 | {"remove_definition_path":"/continuingRightsEnglish"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V10 | {"remove_definition_path":"/continuingRightsArabic"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V11 | {"remove_definition_path":"/company/organizationId"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V12 | {"remove_definition_path":"/company/companyId"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V13 | {"remove_definition_path":"/rules/0/categoryCode"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V14 | {"remove_definition_path":"/rules/0/reason"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V15 | {"remove_definition_path":"/rules/0/treatment"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V16 | {"remove_definition_path":"/rules/0/receiptWindowDays"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V17 | {"remove_definition_path":"/rules/0/coveredResolutionDays"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V18 | {"remove_definition_path":"/rules/0/exceptionBasis"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V19 | {"remove_envelope_path":"/definition"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V20 | {"remove_envelope_path":"/signingKeyId"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C04-V21 | {"remove_envelope_path":"/signatureHex"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C05 — Unknown and duplicate fields are refused

Layer: **L0/L1**. Requirements: C-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Insert one unknown field or repeat the indicated field literally at each level. A duplicate with the same value is still a duplicate.

**Observable assertions:** No ignore-unknown, first-wins or last-wins decode path yields a valid publication.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C05-V01 | {"level":"definition","insert_field":"extra","value":null} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C05-V02 | {"level":"company","insert_field":"extra","value":null} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C05-V03 | {"level":"rules[0]","insert_field":"extra","value":null} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C05-V04 | {"level":"envelope","insert_field":"extra","value":null} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C05-V05 | {"level":"definition","repeat_exact_field":"revision"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C05-V06 | {"level":"company","repeat_exact_field":"companyId"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C05-V07 | {"level":"rules[0]","repeat_exact_field":"receiptWindowDays"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C05-V08 | {"level":"envelope","repeat_exact_field":"signatureHex"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C06 — Whitespace, BOM and trailing material are noncanonical

Layer: **L0/L1**. Requirements: C-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Apply each byte mutation independently to canonical definition or envelope; the one allowed LF belongs only to the signing domain prefix.

**Observable assertions:** No leading/trailing/interfield whitespace, BOM, multiple JSON documents or incomplete frame is accepted.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C06-V01 | {"wire_byte_mutation":"prepend byte 20"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C06-V02 | {"wire_byte_mutation":"append byte 20"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C06-V03 | {"wire_byte_mutation":"insert byte 20 after the first colon"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C06-V04 | {"wire_byte_mutation":"prepend byte 09"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C06-V05 | {"wire_byte_mutation":"append byte 0a"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C06-V06 | {"wire_byte_mutation":"insert LF after first comma"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C06-V07 | {"wire_byte_mutation":"prepend bytes efbbbf"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C06-V08 | {"wire_byte_mutation":"append literal {}"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C06-V09 | {"wire_byte_mutation":"remove final closing brace"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C07 — Revision wire uses only canonical decimal strings

Layer: **L0/L1**. Requirements: C-WIRE, R-BP21. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** Replace the revision token using the exact JSON token text shown, without parsing/canonicalizing before the reader.

**Observable assertions:** Reject numeric revision, signs, leading zeros, whitespace, exponent/decimal spellings, negative or overflow. Valid maximum/precision-boundary strings are in RR-C01/RR-D16.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C07-V01 | {"revision_json_token":"0"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V02 | {"revision_json_token":"1"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V03 | {"revision_json_token":"9007199254740993"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V04 | {"revision_json_token":"\"00\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V05 | {"revision_json_token":"\"01\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V06 | {"revision_json_token":"\"+1\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V07 | {"revision_json_token":"\"-0\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V08 | {"revision_json_token":"\"-1\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V09 | {"revision_json_token":"\"1.0\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V10 | {"revision_json_token":"\"1e0\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V11 | {"revision_json_token":"\" 1\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V12 | {"revision_json_token":"\"1 \""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C07-V13 | {"revision_json_token":"\"9223372036854775808\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C08 — Period and enum wire syntax is typed and exact

Layer: **L0/L1**. Requirements: C-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE, F-RR-EXCEPTIONS.

**Actions:** Replace one token in an otherwise-canonical fixture; do not interpret alternate spellings as the enum/int.

**Observable assertions:** Periods are positive signed-32-bit JSON integers with canonical integer spelling. Exact enum names are case-sensitive; no unknown reason/treatment/basis is guessed.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C08-V01 | {"path":"/rules/0/receiptWindowDays","json_token":"\"14\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V02 | {"path":"/rules/0/receiptWindowDays","json_token":"14.0"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V03 | {"path":"/rules/0/receiptWindowDays","json_token":"1.4e1"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V04 | {"path":"/rules/0/receiptWindowDays","json_token":"0"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V05 | {"path":"/rules/0/receiptWindowDays","json_token":"-1"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V06 | {"path":"/rules/0/receiptWindowDays","json_token":"2147483648"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V07 | {"path":"/rules/1/coveredResolutionDays","json_token":"7.0"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V08 | {"path":"/rules/0/reason","json_token":"\"change_of_mind\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V09 | {"path":"/rules/0/reason","json_token":"\"OTHER\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V10 | {"path":"/rules/0/treatment","json_token":"\"DENY_ALL\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C08-V11 | {"fixture":"F-RR-EXCEPTIONS","path":"/rules/0/exceptionBasis","json_token":"\"OPENED\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C09 — Alternative escape spellings and Unicode normalization fail canonical identity

Layer: **L0/L1**. Requirements: C-WIRE, R-BP21. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE, F-RR-ESCAPES, F-RR-NFC, F-RR-NFD.

**Actions:** Change only the named JSON escape spelling; separately compare the independently canonical NFC and NFD fixtures.

**Observable assertions:** Only exact fixture spelling is accepted. Raw permitted Unicode stays raw; quotes/backslashes use their canonical JSON escapes. NFC/NFD are both valid literals but must not be silently collapsed or treated as identical signing content.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C09-V01 | {"fixture":"F-RR-BASE","replace_first_literal":"ت","with_json_bytes":"\\u062a"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C09-V02 | {"fixture":"F-RR-BASE","replace_first_notice_O_with_json_bytes":"\\u004f"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C09-V03 | {"fixture":"F-RR-BASE","replace_uri_slash_with_json_bytes":"\\/"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C09-V04 | {"fixture":"F-RR-ESCAPES","replace_first_quote_escape_with_json_bytes":"\\u0022"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C09-V05 | {"fixture":"F-RR-ESCAPES","replace_first_backslash_escape_with_json_bytes":"\\u005c"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C09-V06 | {"fixtures":["F-RR-NFC","F-RR-NFD"]} | Both canonical forms are accepted as distinct literal values; their canonical/signing bytes differ. |

## RR-C10 — Malformed UTF-8 and escaped surrogate input cannot be repaired

Layer: **L0/L1**. Requirements: C-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-BASE.

**Actions:** At the first notice character insert the stated raw byte sequence, or substitute the stated JSON string token, preserving outer framing.

**Observable assertions:** Decode fails without replacement decoding, truncated code points, overlong sequences or surrogate acceptance; no usable signed output is produced.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C10-V01 | {"notice_utf8_insertion_hex":"d8"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C10-V02 | {"notice_utf8_insertion_hex":"d841"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C10-V03 | {"notice_utf8_insertion_hex":"c0af"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C10-V04 | {"notice_utf8_insertion_hex":"eda080"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C10-V05 | {"notice_utf8_insertion_hex":"f4908080"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C10-V06 | {"notice_utf8_insertion_hex":"00"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C10-V07 | {"notice_json_token":"\"A\\ud800B\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C10-V08 | {"notice_json_token":"\"A\\udc00B\""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C11 — Independent signing-content and envelope byte ceilings

Layer: **L0/L1**. Requirements: C-DEF, C-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RR-ENVELOPE-BELOW, F-RR-ENVELOPE-AT, F-RR-ENVELOPE-ABOVE, F-RR-CONTENT-BELOW, F-RR-CONTENT-AT, F-RR-CONTENT-ABOVE.

**Actions:** Expand each exact recipe; assert the independently stated byte count, then invoke definition/signing-content and envelope operations separately. Do not substitute character count or raw definition length for the domain-prefixed limit.

**Observable assertions:** 49152 bytes is included; 49153 is rejected. F-RR-CONTENT-AT has raw definition 49120 bytes and prefixed content 49152, but its 49335-byte envelope must still fail. Size fixtures satisfy rule/code/notice limits independently.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C11-V01 | {"size_recipe":"F-RR-ENVELOPE-BELOW"} | Accept canonical definition/content; accept syntax-only envelope within 49152 bytes; no trust. |
| RR-C11-V02 | {"size_recipe":"F-RR-ENVELOPE-AT"} | Accept canonical definition/content; accept syntax-only envelope within 49152 bytes; no trust. |
| RR-C11-V03 | {"size_recipe":"F-RR-ENVELOPE-ABOVE"} | Accept canonical definition/content; refuse oversized envelope independently; no signed output or business effects. |
| RR-C11-V04 | {"size_recipe":"F-RR-CONTENT-BELOW"} | Accept canonical definition/content; refuse oversized envelope independently; no signed output or business effects. |
| RR-C11-V05 | {"size_recipe":"F-RR-CONTENT-AT"} | Accept canonical definition/content; refuse oversized envelope independently; no signed output or business effects. |
| RR-C11-V06 | {"size_recipe":"F-RR-CONTENT-ABOVE"} | Refuse definition/signing content; refuse oversized envelope independently; no signed output or business effects. |

## RR-C12 — Signed-envelope syntax is exact and separately untrusted

Layer: **L0/L1**. Requirements: C-WIRE, C-AUTH. Scenarios/gates: Q-SEC-07, Q-SEC-10. Fixtures: F-RR-BASE.

**Actions:** Build/read canonical envelope with each indicated key/signature mutation; run authority verification separately.

**Observable assertions:** Exactly 128 lowercase hex characters and canonical UUID key ID pass syntax only. Neither all-zero nor all-f signature grants authority. Malformed forms cannot yield a usable envelope.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C12-V01 | {"signatureHex":"00000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000"} | Syntax passes; trust verification refuses for the synthetic uninstalled key; zero effects. |
| RR-C12-V02 | {"signatureHex":"ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"} | Syntax passes; trust verification refuses for the synthetic uninstalled key; zero effects. |
| RR-C12-V03 | {"signatureHex":"0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V04 | {"signatureHex":"000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V05 | {"signatureHex":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V06 | {"signatureHex":"gggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggggg"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V07 | {"signatureHex":""} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V08 | {"signatureHex":" 0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V09 | {"signingKeyId":"A0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V10 | {"signingKeyId":"{a0000000-0000-4000-8000-000000000001}"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V11 | {"signingKeyId":"a0000000000040008000000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |
| RR-C12-V12 | {"signingKeyId":"g0000000-0000-4000-8000-000000000001"} | Refuse noncanonical wire bytes; do not normalize, silently reserialize/resign, trust or activate them; preserve the effect cut. |

## RR-C13 — Envelope/byte inputs cannot mutate retained definition or output

Layer: **L1**. Requirements: C-DEF, C-WIRE. Scenarios/gates: RET-09, RET-13. Fixtures: F-RR-BASE.

**Actions:** Decode from caller-owned definition/envelope byte arrays or construct a syntax envelope; save canonical results, mutate source buffers, then read/encode again. Mutate a returned byte array separately if exposed.

**Observable assertions:** Owned definition/envelope fields remain literal and byte-identical; a returned mutable buffer cannot alter later output. This assertion covers public input/output ownership, without requiring an unexposed cache implementation.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-C13-V01 | {"mutate_after_decode":"set first byte of source definition buffer to 00"} | Decoded value still encodes to F-RR-BASE exactly. |
| RR-C13-V02 | {"mutate_after_decode":"set first signature source byte to ff"} | Retained syntax envelope still encodes to its original literal JSON exactly. |
| RR-C13-V03 | {"mutate_after_encode":"set first byte of returned canonical byte array to 00"} | A subsequent encode returns original bytes; owned value unchanged. |

## RR-N01 — Native proposal binds exact company, IDs and domain/content

Layer: **L1/L3**. Requirements: C-WIRE, C-AUTH, R-BP22. Scenarios/gates: Q-SEC-05, Q-SEC-09. Fixtures: F-RR-BASE, F-RR-NATIVE.

**Actions:** Construct a native return-rights proposal from F-RR-BASE, review its publicly observable binding, then attempt the listed mismatches without changing the signed definition.

**Observable assertions:** A valid proposal targets the exact organization/company/publication/policy identity and exact DOMAIN + canonical JSON; it remains untrusted/unactivated until the genuine ceremony. A mismatch cannot be completed as the original publication.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N01-V01 | {"definition":"F-RR-BASE","domain_utf8_hex_suffix":"0a"} | Proposal binding and all 839 signing-content bytes match exactly; no signature/trust/activation yet. |
| RR-N01-V02 | {"proposal_organizationId":"10000000-0000-4000-8000-000000000002"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N01-V03 | {"proposal_companyId":"20000000-0000-4000-8000-000000000002"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N01-V04 | {"proposal_publicationId":"30000000-0000-4000-8000-000000000002"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N01-V05 | {"proposal_policyId":"40000000-0000-4000-8000-000000000002"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N01-V06 | {"proposal_content_mutation":"replace receipt 14 with 45 but retain original proposed binding"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |

## RR-N02 — Proposal construction cannot confer owner authority

Layer: **L1/L3**. Requirements: C-AUTH, R-POL1, R-BP22. Scenarios/gates: Q-SEC-05, Q-SEC-10. Fixtures: F-RR-BASE, F-RR-NATIVE.

**Actions:** Construct/review a well-formed proposal using each caller context. Attempt native completion only through the actual ceremony.

**Observable assertions:** A caller-provided owner/root/key/verifier assertion creates no trust, native signature, activation or authorization. Only independently authenticated original owner can produce a completed signature.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N02-V01 | {"caller_context":"admitted device only"} | Proposal is documentary only; native completion refuses. |
| RR-N02-V02 | {"caller_context":"nonowner caller presents a claimed owner ID/root/key"} | Claim does not appoint authority; native completion refuses. |
| RR-N02-V03 | {"caller_context":"caller attempts to appoint an always-accept verifier"} | Production POS/native authority path supplies no caller-appointed accepting trust; completion/verification cannot be authorized this way. |

## RR-N03 — Native review reader rejects wrong kind/scope/identity

Layer: **L3**. Requirements: C-WIRE, C-AUTH, R-BP22. Scenarios/gates: Q-SEC-05, Q-SEC-09. Fixtures: F-RR-BASE, F-RR-NATIVE.

**Actions:** Ask the return-rights review reader to consume each foreign or mismatched proposal. Names below denote publication purposes, not invented native enum spellings.

**Observable assertions:** No mismatched review is exposed as a return-rights publication for the requested binding. Correctly bound review remains documentary and must not activate POS policy.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N03-V01 | {"review_binding":"original return-rights proposal"} | Only exact bound documentary review is returned; no activation. |
| RR-N03-V02 | {"review_kind":"SKU"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N03-V03 | {"review_kind":"food"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N03-V04 | {"review_kind":"activity"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N03-V05 | {"review_mismatched_field":"organizationId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N03-V06 | {"review_mismatched_field":"companyId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N03-V07 | {"review_mismatched_field":"publicationId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N03-V08 | {"review_mismatched_field":"policyId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |

## RR-N04 — Completed-output reader rejects wrong kind/scope/identity

Layer: **L3**. Requirements: C-WIRE, C-AUTH, R-BP22. Scenarios/gates: Q-SEC-09, Q-SEC-10. Fixtures: F-RR-NATIVE.

**Actions:** Complete a genuine synthetic owner publication, then invoke the return-rights completed-output reader with each binding/purpose variant.

**Observable assertions:** Only the authentic completed output matching all requested IDs/kind is readable as this publication. Syntactic envelope/proposal input is not a completed native producer.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N04-V01 | {"completed_binding":"authentic return-rights output"} | Canonical signed envelope is returned for exact scope/IDs; genuine installed trust verifies exact content; activation and positive qualification remain absent. |
| RR-N04-V02 | {"completed_kind":"SKU"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N04-V03 | {"completed_kind":"food"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N04-V04 | {"completed_kind":"activity"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N04-V05 | {"completed_mismatched_field":"organizationId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N04-V06 | {"completed_mismatched_field":"companyId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N04-V07 | {"completed_mismatched_field":"publicationId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N04-V08 | {"completed_mismatched_field":"policyId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N04-V09 | {"completed_input":"F-RR-BASE syntax-only envelope"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |

## RR-N05 — Genuine signing uses independently authenticated original owner

Layer: **L3/L4/L6**. Requirements: C-AUTH, R-POL1, R-Q9. Scenarios/gates: Q-SEC-03, Q-SEC-05, Q-SEC-10. Fixtures: F-RR-BASE, F-RR-NATIVE.

**Actions:** Use genuine native owner authentication/keys for the synthetic company; request completion from each distinct principal. No POS verifier stand-in or caller seed key is permitted.

**Observable assertions:** Only original local company owner completion yields Ed25519 output under the installed company-return-rights endorsement. Retain actual ceremony-produced key/signature bytes in execution evidence; do not predeclare a passing signature.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N05-V01 | {"principal":"independently authenticated original owner of exact company"} | One authentic native completed publication; key ID canonical lowercase UUID, signature exactly 128 lowercase hex, native installed trust verifies 839 exact signing bytes; no activation or business effects. |
| RR-N05-V02 | {"principal":"unauthenticated"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N05-V03 | {"principal":"branch_cashier"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N05-V04 | {"principal":"branch_manager"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N05-V05 | {"principal":"company_administrator_without_original_owner_status"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N05-V06 | {"principal":"owner_of_other_company"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N05-V07 | {"principal":"device_identity_only"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |

## RR-N06 — Domain separation prevents reuse of other publication endorsement

Layer: **L3**. Requirements: C-AUTH, C-WIRE, R-BP21, R-Q9. Scenarios/gates: Q-SEC-09, Q-SEC-10. Fixtures: F-RR-BASE, F-RR-NATIVE.

**Actions:** Use authentic signatures/endorsements for the named existing purposes, or sign the specified wrong content through a genuine authorized test ceremony for that content where the native boundary permits it; verify as return rights.

**Observable assertions:** No other domain/key-purpose endorsement or alternate domain/content validates as company return rights. Do not change historical native purpose domains/bytes to fabricate fixtures.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N06-V01 | {"signature_purpose":"SKU"} | Authentic existing-purpose output remains readable through its own reader but refuses return-rights trust. |
| RR-N06-V02 | {"signature_purpose":"food"} | Authentic existing-purpose output remains readable through its own reader but refuses return-rights trust. |
| RR-N06-V03 | {"signature_purpose":"activity"} | Authentic existing-purpose output remains readable through its own reader but refuses return-rights trust. |
| RR-N06-V04 | {"signed_content_variant":"canonical definition JSON only"} | Return-rights trust refuses; exact DOMAIN + F-RR-BASE remains the sole expected content. |
| RR-N06-V05 | {"signed_content_variant":"ASCII ukkera.company-return-rights/v1 followed by literal backslash+n and canonical JSON"} | Return-rights trust refuses; exact DOMAIN + F-RR-BASE remains the sole expected content. |
| RR-N06-V06 | {"signed_content_variant":"ukkera.company-return-rights/v2 + LF + canonical JSON"} | Return-rights trust refuses; exact DOMAIN + F-RR-BASE remains the sole expected content. |
| RR-N06-V07 | {"signed_content_variant":"Ukkera.company-return-rights/v1 + LF + canonical JSON"} | Return-rights trust refuses; exact DOMAIN + F-RR-BASE remains the sole expected content. |

## RR-N07 — Trust binds exact company/key endorsement and signed identity

Layer: **L3**. Requirements: C-AUTH, C-WIRE, R-BP22, R-Q9. Scenarios/gates: Q-SEC-01, Q-SEC-09, Q-SEC-10. Fixtures: F-RR-BASE, F-RR-NATIVE.

**Actions:** Start with a genuine completed return-rights output. Use foreign endorsed keys or mutate one signed content/envelope field without a corresponding authentic owner signature.

**Observable assertions:** All verification attempts fail. Signature syntax, UUID uniqueness and key possession cannot substitute for exact installed company/purpose trust.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N07-V01 | {"key_endorsement":"return-rights owner key for other company"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N07-V02 | {"key_endorsement":"owner key for company in unrelated organization"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N07-V03 | {"key_endorsement":"same-company key endorsed only for SKU purpose"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N07-V04 | {"tamper_signed_field":"/company/companyId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N07-V05 | {"tamper_signed_field":"/publicationId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N07-V06 | {"tamper_signed_field":"/policyId"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N07-V07 | {"tamper_signed_field":"/revision","replacement":"2"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N07-V08 | {"tamper_signed_field":"/continuingRightsEnglish","replacement":"Changed notice."} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N07-V09 | {"tamper_signature":"flip one lower-hex nibble, retaining 128-character syntax"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |

## RR-N08 — Corrupt/partial native completed sources fail closed

Layer: **L3/L5**. Requirements: C-WIRE, C-AUTH, C-VERIFY, R-Q7, R-Q9. Scenarios/gates: Q-SEC-07, Q-DB-02, Q-DB-06. Fixtures: F-RR-NATIVE.

**Actions:** From a completed genuine source, independently truncate bytes, corrupt canonical content/signature, remove retained producer or replace the source reference with a foreign authentic producer. Exercise the actual completed-output reader.

**Observable assertions:** No corrupt/partial/bare/foreign source is accepted. Preserve original authentic source and earlier readable historical data in the isolated fixture; corruption injection targets a disposable copy, not original evidence.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N08-V01 | {"source_fault":"remove final source/envelope byte"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N08-V02 | {"source_fault":"replace one canonical definition byte"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N08-V03 | {"source_fault":"flip one signature byte"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N08-V04 | {"source_fault":"retain envelope but remove its authentic completed-producer binding"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |
| RR-N08-V05 | {"source_fault":"retain apparent same publication pointer but reference authentic other-company producer"} | Refuse authority verification/disclosure as applicable; syntax is not trust; no signed return-rights output or activation is created. |

## RR-N09 — Completed output survives restart and repeat reads unchanged

Layer: **L3/L5**. Requirements: C-AUTH, C-VERIFY, R-BP8, R-Q7, R-Q10. Scenarios/gates: REL-04, REL-08, Q-RES-02, Q-RES-09, Q-DB-04. Fixtures: F-RR-NATIVE.

**Actions:** Save the actual authentic completed producer and exact signed bytes; close/restart the native reader/runtime or interrupt only the output-read response. Reauthenticate as required and recover/read the same completed identity.

**Observable assertions:** Repeat/recovered reads return original completed bytes, key/signature/IDs and retained producer; no re-signing, new publication ID or business re-execution is inferred. This case tests completed-source reads; it does not invent a native signing-command idempotency protocol.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N09-V01 | {"schedule":"two reads of the same completed identity"} | Both outputs are byte-identical to original completed source; zero additional effects. |
| RR-N09-V02 | {"schedule":"complete durably, close/restart, authenticate, read same identity"} | Original completed output recovers byte-identically; zero additional effects. |
| RR-N09-V03 | {"schedule":"complete durably, lose read response, repeat read of same identity"} | Original completed output is read; no re-sign or replacement publication. |

## RR-N10 — Native incomplete/cancelled signing cannot fabricate completion

Layer: **L3/L4/L5**. Requirements: C-AUTH, C-VERIFY, R-Q9. Scenarios/gates: Q-SEC-03, Q-SEC-05. Fixtures: F-RR-BASE, F-RR-NATIVE.

**Actions:** Cancel authentication/review before completion or interrupt before an authentic completed output is durably available. Attempt completed-output read and POS trust/activation use.

**Observable assertions:** No completed return-rights source or success is reported without an authentic completed producer. A physically produced but not durably resolved signature, if the ceremony exposes such a state, is pending/unknown until recovery proves its exact producer; no fresh signing/re-execution is assumed.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N10-V01 | {"schedule":"cancel before independent owner authentication"} | No completed output; no trust/activation/business effect. |
| RR-N10-V02 | {"schedule":"cancel reviewed proposal before native completion"} | No completed output; proposal remains documentary only. |
| RR-N10-V03 | {"schedule":"interrupt with no authentic completed-output evidence"} | Reader refuses absent/incomplete source; unresolved state is not reported as completed. Record native ceremony capability and actual boundary. |

## RR-N11 — History disclosure rechecks current authority

Layer: **L3/L4/L5**. Requirements: C-AUTH, R-POL1, R-POL2, R-Q9. Scenarios/gates: CFG-05, CFG-06, Q-SEC-04, Q-SEC-06. Fixtures: F-RR-NATIVE, F-RR-EFFECT-CUT.

**Actions:** Read as an authorized principal, then logout/change user/revoke current disclosure authority and attempt direct review/completed-history recovery. Native identity checks and POS protected disclosure checks must use their genuine current boundaries.

**Observable assertions:** Prior read, proposal or cached grant confers no current disclosure authority; no unauthorized sensitive output or company crossover is returned. Historical bytes/producer remain preserved, and authorized fresh recovery remains possible. No unspecified permission name is assumed.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N11-V01 | {"change":"original principal logs out; no authenticated replacement"} | Protected disclosure refuses; retained producer/bytes and business cut unchanged. |
| RR-N11-V02 | {"change":"different admitted device user without disclosure authority"} | Protected disclosure refuses and cache does not leak previous company output; originals remain. |
| RR-N11-V03 | {"change":"applicable current disclosure authority is revoked/activated through its existing real boundary"} | Direct/history recovery rechecks authority and refuses unauthorized disclosure; stored history is not deleted. |

## RR-N12 — Existing publication purposes and native ledger remain readable

Layer: **L3**. Requirements: C-AUTH, C-WIRE, R-BP21. Scenarios/gates: REL-08, Q-DB-02, Q-SEC-10. Fixtures: F-RR-NATIVE-LEGACY.

**Actions:** Retain synthetic authentic original SKU/food/activity and original native ledger bytes; use their existing readers before and after one genuine return-rights signing ceremony.

**Observable assertions:** Each existing purpose retains its exact bytes, identity, domain/key endorsement and own-reader outcome. Adding return rights cannot reinterpret old bytes as this purpose, overwrite the old ledger or endorse the new purpose with an old purpose-only key.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N12-V01 | {"existing_source_kind":"SKU"} | Existing own-reader output and original ledger bytes remain byte-identical; return-rights reader refuses wrong kind. |
| RR-N12-V02 | {"existing_source_kind":"food"} | Existing own-reader output and original ledger bytes remain byte-identical; return-rights reader refuses wrong kind. |
| RR-N12-V03 | {"existing_source_kind":"activity"} | Existing own-reader output and original ledger bytes remain byte-identical; return-rights reader refuses wrong kind. |
| RR-N12-V04 | {"existing_source_kind":"original_native_ledger"} | Existing own-reader output and original ledger bytes remain byte-identical; return-rights reader refuses wrong kind. |

## RR-N13 — Every documentary producer stage has zero business effects

Layer: **L2/L3/L4**. Requirements: C-DEF, C-AUTH, R-POL5, R-OP81, R-BP46. Scenarios/gates: RET-01, RET-02, RET-09, RET-12, RET-13. Fixtures: F-RR-BASE, F-RR-EXCEPTIONS, F-RR-EFFECT-CUT, F-RR-NATIVE.

**Actions:** Record a fresh durable independent effect cut, execute exactly one indicated stage, then read every listed business projection/ledger and original promised-policy bytes from a fresh connection.

**Observable assertions:** Delta is exactly zero for sold/received/returned entitlement quantities, refundable value, stock/carrying value, drawer cash, refund obligations, ingredient issue/restoration, physical actions, sale snapshots and activation. Documentary/native publication artifacts may be produced only by their authorized stage.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N13-V01 | {"action":"value_and_codec"} | After the action, original sale bytes, promised-policy literals/identity, entitlement quantity/money, stock quantity/value, cash, refund obligations, physical-action jobs and prior branch activation are byte/value-identical to the baseline. |
| RR-N13-V02 | {"action":"proposal_construct"} | After the action, original sale bytes, promised-policy literals/identity, entitlement quantity/money, stock quantity/value, cash, refund obligations, physical-action jobs and prior branch activation are byte/value-identical to the baseline. |
| RR-N13-V03 | {"action":"native_review"} | After the action, original sale bytes, promised-policy literals/identity, entitlement quantity/money, stock quantity/value, cash, refund obligations, physical-action jobs and prior branch activation are byte/value-identical to the baseline. |
| RR-N13-V04 | {"action":"genuine_native_signing"} | After the action, original sale bytes, promised-policy literals/identity, entitlement quantity/money, stock quantity/value, cash, refund obligations, physical-action jobs and prior branch activation are byte/value-identical to the baseline. |
| RR-N13-V05 | {"action":"completed_output_read"} | After the action, original sale bytes, promised-policy literals/identity, entitlement quantity/money, stock quantity/value, cash, refund obligations, physical-action jobs and prior branch activation are byte/value-identical to the baseline. |
| RR-N13-V06 | {"action":"refused_foreign_source"} | After the action, original sale bytes, promised-policy literals/identity, entitlement quantity/money, stock quantity/value, cash, refund obligations, physical-action jobs and prior branch activation are byte/value-identical to the baseline. |

## RR-N14 — Producer alone cannot positively qualify any sale or exception

Layer: **L1/L2/L3/L4**. Requirements: C-AUTH, C-DEF, R-POL5, R-OP81, R-BP46. Scenarios/gates: RET-01, RET-02, RET-10, RET-11, RET-12, RET-13. Fixtures: F-RR-BASE, F-RR-EXCEPTIONS, F-RR-BUSINESS.

**Actions:** Supply even a genuinely trusted completed publication while independently removing each actual qualification join. Attempt only an exposed assessment/qualification route if one exists; otherwise inspect that producer output contains no affirmative qualification/entitlement.

**Observable assertions:** No positive eligibility, blanket denial, entitlement or refund is enabled. Missing/unresolved evidence remains pending; return-posting scope remains same-selling-branch. A longer period or signed exception cannot supply missing facts.

| Stable variant ID | Exact input/action (full literal in fixtures.json) | Expected outcome |
| --- | --- | --- |
| RR-N14-V01 | {"missing_join":"original_sale"} | No positive return qualification; unresolved evidence remains pending; original entitlement/stock/money/sale/promised policy unchanged. |
| RR-N14-V02 | {"missing_join":"original_portion"} | No positive return qualification; unresolved evidence remains pending; original entitlement/stock/money/sale/promised policy unchanged. |
| RR-N14-V03 | {"missing_join":"promised_policy_identity"} | No positive return qualification; unresolved evidence remains pending; original entitlement/stock/money/sale/promised policy unchanged. |
| RR-N14-V04 | {"missing_join":"applicable_current_rights"} | No positive return qualification; unresolved evidence remains pending; original entitlement/stock/money/sale/promised policy unchanged. |
| RR-N14-V05 | {"missing_join":"actual_category_classification"} | No positive return qualification; unresolved evidence remains pending; original entitlement/stock/money/sale/promised policy unchanged. |
| RR-N14-V06 | {"missing_join":"actual_received_quantity"} | No positive return qualification; unresolved evidence remains pending; original entitlement/stock/money/sale/promised policy unchanged. |
| RR-N14-V07 | {"missing_join":"actual_customer_received_time"} | No positive return qualification; unresolved evidence remains pending; original entitlement/stock/money/sale/promised policy unchanged. |
| RR-N14-V08 | {"missing_join":"actual_received_timezone"} | No positive return qualification; unresolved evidence remains pending; original entitlement/stock/money/sale/promised policy unchanged. |

## Separate downstream business and integration obligations

These obligations remain required for #53 and related local return/activation scope. They identify observable requirements, not an invented executable activation protocol. A separate assigned contract/design must freeze exact Master activation and qualification input/results before those layers run. No obligation is counted as a producer case/variant.

### RR-OB01 — Separate protected Master activation

Layers: L2/L3/L4/L5. Requirements: C-AUTH, R-POL1, R-BP5. Scenarios/gates: CFG-05, Q-SEC-05, Q-SEC-06, Q-RES-01.

A separate Master command requires current CATALOG_ACTIVATE/ADMINISTER permission, current session/device/Master authority and exact expected active-policy revision. Initial absence uses expected revision 0; an existing activation uses its actual revision. Producer/signature/proposal creation does not call or imply this command.

Future activation command/wire/result contract and independent cases remain required. This version defines no new activation error codes or revision-increment formula.

### RR-OB02 — Activation validation and atomic retained materialization

Layers: L2/L3/L5. Requirements: C-AUTH, R-BP5, R-Q7. Scenarios/gates: Q-DB-03, Q-DB-06, Q-SEC-09.

Inside the protected transaction validate exact company scope, canonical native signature, publication uniqueness and policy-version continuity. Insert immutable materialization once at storage generation 1 with authentic activation producer; advance a separate current pointer atomically and retain prior policies, operation/result/actor. Wrong scope/signature, changed duplicate, conflict, overflow or corrupt/partial sources preserve prior activation and create no business effects.

Requires actual Master/production persistence and independently frozen activation vectors; documentary/native cases alone cannot satisfy this obligation.

### RR-OB03 — Activation retry, races, cancellation, restart and disclosure

Layers: L2/L3/L4/L5. Requirements: C-AUTH, C-VERIFY, R-BP5, R-BP8, R-Q10. Scenarios/gates: REL-04, REL-08, CFG-05, CFG-06, Q-RES-01, Q-RES-02, Q-RES-09.

Use original stable operation/payload/actor; lost response and matching duplicate recover original result without reactivation. Changed payload conflicts. Serialize competing revisions and revocation with commit; cancelled/uncommitted work creates no activation. Restart/history revalidates authentic retained producer/content/scope and current disclosure permission. Reject bare pointers and source references.

Requires a specified actual activation/recovery interface; no producer-case pass can substitute for these transaction/failure outcomes.

### RR-OB04 — Actual sale/portion/receipt-evidence qualification join

Layers: L2/L3/L4. Requirements: C-AUTH, R-POL5, R-OP81, R-BP46. Scenarios/gates: RET-01, RET-10, RET-11.

Join actual original sale/portion, promised-policy identity, applicable rights and protected category/reason classification with actual customer received quantity/time/timezone. Receipt photographs, order creation dates, legal-source access dates, operator-selected categories and trusted documentary signatures do not supply these joins. Missing evidence stays pending.

Transaction-backed qualification source and its positive decision contract remain separately required; none is enabled by this producer.

### RR-OB05 — Measure claims from actual customer receipt and retain deadlines

Layers: L2/L3/L4/L5. Requirements: R-POL5, R-OP81, R-BP21, R-BP46. Scenarios/gates: RET-11, Q-RES-12.

F-RR-BUSINESS has order created 2026-09-01T07:00:00Z, customer receipt 2026-09-11T07:00:00Z, change claim 2026-09-24T07:00:00Z and defect claim 2026-10-10T07:00:00Z, timezone Africa/Cairo. Elapsed receipt-to-claim intervals are exactly 13 and 29 days; order-to-claim intervals are 23 and 39 days. Retain actual timezone, quantity and policy/version; claim/deadline recording remains separate from inspection, approval and actual refund.

The producer computes no eligibility/deadline. Exact inclusive cutoff/timezone-change decision conventions must be specified in the later qualification contract rather than guessed here.

### RR-OB06 — Promised policy, commercial extensions and other rights survive changes

Layers: L2/L3/L4. Requirements: C-DEF, C-AUTH, R-POL5, R-OP81, R-BP46. Scenarios/gates: RET-09, RET-12, RET-13.

Existing sale-promised literals/identity remain immutable, without parsing/backfill from this publication. An earlier 45-day commercial promise is not shortened by a later 14-day documentary rule; defect/merchant-fault or continuing rights are not erased by exception statements, ordinary limits, shorter current commercial settings or expiry of an ordinary window. Original tax/price/discount/cost allocations remain original.

Requires actual receipt/claim/qualification and downstream financial paths, including protected retained evidence; no text interpretation in the producer can satisfy it.

### RR-OB07 — Separate same-branch entitlement, inspection and actual refund

Layers: L2/L3/L4/L5. Requirements: R-POL5, R-OP81, R-BP46. Scenarios/gates: RET-01, RET-02, RET-03, RET-04, RET-08, RET-09, RET-10, RET-12.

Validate local original snapshot and remaining entitlement offline at selling branch; reject cross-branch posting. Acceptance consumes one entitlement even while refund is pending. Inspection controls sellable/quarantine/waste disposition; prepared food never restores ingredients automatically. Actual cash/external refund evidence and original tender/paid allocations remain separate from a documentary rights statement; no customer balance is created.

Requires real return/inspection/refund transaction and admitted RPC/E2E coverage; this design deliberately contains no positive posting command.

### RR-OB08 — Complete platform, admitted RPC and recovery evidence

Layers: L2/L3/L4/L5/L6. Requirements: R-OWNER, R-Q3, R-Q4, R-Q7, R-Q9, R-Q10. Scenarios/gates: REL-01, REL-03, REL-09, Q-DB-04, Q-DB-09, Q-DB-10, Q-SEC-02, Q-RES-08, Q-RES-10.

Run relevant production SQLite drivers, protected same-device adapter and genuine admitted RPC with N0/N1/N2, N3/N4/N5/N7 failures. Preserve authentic producer, policy history, receipt evidence and original operations through supported backup/restore, while invalidating old sessions and not cloning private identity keys. All required Windows/macOS/Android/iPhone/iPad roles and owner device tests remain honestly unverified until actually run.

Central work remains held; isolated local provisioning is synthetic and does not claim central registration, central distribution, owner acceptance or device qualification.

## Owner decisions and unresolved boundaries

No owner decision is needed to freeze or execute the documentary/value/codec/native-binding cases. The public domain clarification is recorded explicitly: `v1` is followed by one LF byte (`0a`). The 48 KiB recipes use BMP characters so their results do not depend on supplementary-character counting conventions.

Later activation result codes, revision-update details, positive qualification interfaces and exact day-cutoff conventions are not specified by this producer contract. Define them through a separate public behavior contract before freezing those downstream cases; none blocks this producer design. A real native signing/recovery capability that is unavailable must be reported unrun/blocked with its concrete boundary, never replaced with a success stand-in.
