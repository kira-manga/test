# Return-rights activation cases — version 1

35 bounded cases / 141 named variants; 5 separate integration/completion obligations. All application/native outcomes are `NOT_RUN`.

Freeze the three design files before separate production harness execution. Exact inputs, JSON/UTF-8/digest oracles and variant outcomes are retained in fixtures.json. No mutation/review/runtime result has been claimed.

## Common assertions and test layers

- L0/L1 codec/reference checks are separate from L2 production Master/SQLite, L3 real admitted RPC/native trust, L4 actual application workflows and L5/L6 fault/device recovery. Syntax PUBLISHED/result goldens are format oracles only; production acceptance requires genuine completed native source and authentic Master operation/producer.
- Use actual current protected permissions, sessions, device/Master/branch scope and existing narrow result-recovery policy. No caller-defined permission callback, root/key or accepting verifier is admissible.
- Successful activation atomically retains pointer, generation-1 publication, publication/policy-version claims, original producer/result/actor/permission/time, required audit/outbox. Each failed/unavailable attempt preserves previous protected state and all business effects. Read/security telemetry may differ; no extra activation or business event may be attributed to a retry/read.
- Observe persisted source/result/ledger from fresh connections. A command return, generated parser, domain reducer or in-memory repository alone does not satisfy L2/L3. Corruption injections use disposable synthetic copies; preserve authentic originals and raw corrupt state.
- Exact declared refusal codes are used where specified. Existing kernel payload/actor/authority/storage conflict behavior remains its own family; no new return-rights code is invented for those boundaries or overflow. Negative/unknown trust is a non-durable SOURCE_UNAVAILABLE hold until an authentic negative-trust producer exists.
- Platform/network repetitions are additional recorded executions, not extra named design variants. Repeat applicable production paths in N0/N1/N2 without central/standby gate, N3/N4 partition/retry, N5 process/storage and N7 current-permission variants. Genuine Master roles/drivers/native providers on Windows/macOS/Android/iPhone/iPad and physical-device cases remain unverified until run.
- No documentary activation/read/receipt fills missing actual sale/customer-receipt/classification evidence, changes promised-policy literals or produces stock/money/refund/claim/physical/customer-balance effects.

## Requirement citations

| Citation | Source section |
| --- | --- |
| A-PUBLIC | [Public commands and reads](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md) |
| A-ATOMIC | [Atomic persistence and recovery](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md) |
| A-RESULT | [Version-one result fields](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md) |
| A-ACCEPT | [Acceptance obligations](../../contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md) |
| P-WIRE | [Version-one public wire boundary](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md) |
| P-AUTH | [Authority, activation and retained sources](../../contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md) |
| POL1 | [§1 Company head, delegation and configurable limits](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |
| POL2 | [§2 Reports, exports and operational alerts](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |
| POL5 | [§5 Returns, complaints and customer remedies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |
| OP81 | [§8.1 Returns](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) |
| BP21 | [§2.1 Required scalar contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| BP22 | [§2.2 Mandatory field groups](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| BP5 | [§5 Command envelope, transaction result and error contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| BP8 | [§8 Authority and complete recovery records](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| Q3 | [§3 Test pyramid and harness contracts](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| Q4 | [§4 Fixtures, platform roles and execution profiles](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| Q7 | [§7 Room, storage and crash consistency gates](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| Q9 | [§9 Authentication, tenancy and transport security](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| Q10 | [§10 Fault, race, recovery and reconciliation matrix](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| OWNER | [Local completion, independent verification and local/central split](../../requirements/OWNER-DIRECTIVE.md) |

Scenario references are [original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) and [original traceability](../../requirements/original/POS_TEST_TRACEABILITY.csv); Q-gates come from the original quality plan. This design contributes the documentary activation obligations of the linked scenarios, not complete return qualification/business acceptance.

## RRA-W01 — Exact activation/read/result wire and signed-definition reference

Layers: **L0/L1**. Requirements: A-PUBLIC, A-RESULT, P-WIRE, BP21. Scenarios/gates: Q-SEC-07. Fixtures: F-RRA-REQUEST0, F-RRA-QUERY-CURRENT, F-RRA-READ-P0, F-RRA-RESULT0, F-RRA-REFUSAL-CAS, F-RRA-D0.

**Action:** Encode/read the listed strict wire fixtures. Compute reference SHA-256 independently over DOMAIN + the canonical definition, and compare exact tuple/field order.

**Observable assertions:** signedPublication is a JSON string retaining the exact canonical envelope after one outer JSON decode. Reference company/publication/policy/companyRevision/signingKeyId match the envelope; bodyDigest is 64 lowercase hex over the 32-byte LF-terminated domain plus definition. Minimal result never contains signed terms. Syntax goldens are not authenticated PUBLISHED/activation evidence.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-W01-V01 | {"wire_fixture":"F-RRA-REQUEST0"} | Exact canonical_json/UTF-8 length and object field order match; format only, no authority inferred. |
| RRA-W01-V02 | {"wire_fixture":"F-RRA-QUERY-CURRENT"} | Exact canonical_json/UTF-8 length and object field order match; format only, no authority inferred. |
| RRA-W01-V03 | {"wire_fixture":"F-RRA-READ-P0"} | Exact canonical_json/UTF-8 length and object field order match; format only, no authority inferred. |
| RRA-W01-V04 | {"wire_fixture":"F-RRA-RESULT0"} | Exact canonical_json/UTF-8 length and object field order match; format only, no authority inferred. |
| RRA-W01-V05 | {"wire_fixture":"F-RRA-REFUSAL-CAS"} | Exact canonical_json/UTF-8 length and object field order match; format only, no authority inferred. |
| RRA-W01-V06 | {"definition":"F-RRA-D0"} | Digest equals supplied expected_body_digest_sha256; hashes of bare JSON or envelope are different and cannot be accepted as the reference. |

## RRA-W02 — Outer mutation request refuses alternate fields/scalars/escapes

Layers: **L0/L1/L3**. Requirements: A-PUBLIC, P-WIRE. Scenarios/gates: Q-SEC-07. Fixtures: F-RRA-REQUEST0.

**Action:** Apply one exact mutation to outer request bytes; for JSON token substitution never preparse/canonicalize the received request.

**Observable assertions:** Ordered two-field outer JSON, decimal expectedActiveRevision string and string-valued signedPublication are mandatory. Operation/session metadata comes from the real Master context, not added business fields.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-W02-V01 | {"replace_signedPublication_token":"the envelope object instead of its JSON string"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V02 | {"replace_expectedActiveRevision_json_token":"0"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V03 | {"replace_expectedActiveRevision_json_token":"\"00\""} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V04 | {"replace_expectedActiveRevision_json_token":"\"9223372036854775808\""} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V05 | {"swap_fields":["expectedActiveRevision","signedPublication"]} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V06 | {"insert_utf8_hex_after_first_colon":"20"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V07 | {"append_field":"actorId","value":"a7000000-0000-4000-8000-000000000002"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V08 | {"repeat_exact_field":"expectedActiveRevision"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V09 | {"remove_field":"signedPublication"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W02-V10 | {"replace_first_raw_Arabic_character_with_json_bytes":"\\u0627"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |

## RRA-W03 — Strict CURRENT/PUBLICATION selectors and explicit null

Layers: **L0/L1/L3**. Requirements: A-PUBLIC, A-RESULT. Scenarios/gates: Q-SEC-07. Fixtures: F-RRA-QUERY-CURRENT, F-RRA-QUERY-P0.

**Action:** Decode each invalid selector query without normalization; separately compare exact canonical CURRENT/PUBLICATION goldens.

**Observable assertions:** CURRENT requires id:null and PUBLICATION requires a canonical lowercase UUID. Unknown kind, omitted fields, duplicates/reordering and extra scope fields are invalid; a caller cannot choose effective scope in this query.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-W03-V01 | {"kind":"CURRENT","id":"a5000000-0000-4000-8000-000000000001"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W03-V02 | {"kind":"PUBLICATION","id":null} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W03-V03 | {"kind":"current","id":null} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W03-V04 | {"kind":"ALL","id":null} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W03-V05 | {"kind":"PUBLICATION","id":"A5000000-0000-4000-8000-000000000001"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W03-V06 | {"literal_json":"{\"kind\":\"CURRENT\"}"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W03-V07 | {"literal_json":"{\"id\":null,\"kind\":\"CURRENT\"}"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W03-V08 | {"literal_json":"{\"kind\":\"CURRENT\",\"kind\":\"CURRENT\",\"id\":null}"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W03-V09 | {"kind":"CURRENT","id":null,"branchId":"a3000000-0000-4000-8000-000000000001"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |

## RRA-W04 — Inner canonical byte limits survive outer string escaping

Layers: **L0/L1/L3**. Requirements: A-PUBLIC, P-WIRE, A-ACCEPT. Scenarios/gates: Q-SEC-07. Fixtures: F-RRA-SIZE-ENV-BELOW, F-RRA-SIZE-ENV-AT, F-RRA-SIZE-ENV-ABOVE, F-RRA-SIZE-CONTENT-ABOVE, F-RRA-REQUEST0.

**Action:** Expand each exact BMP size recipe and assert inner signing/envelope and outer request byte counts. Decode one outer JSON layer and compare the exact original inner bytes. Test an inner envelope with trailing space separately.

**Observable assertions:** The domain-prefixed content and inner envelope each have an inclusive 49152-byte ceiling. Outer request escaping does not turn invalid inner content into valid content, and the outer request byte count is not substituted for the inner ceiling. Genuine trust is still required for otherwise-valid size content.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-W04-V01 | {"size_recipe":"F-RRA-SIZE-ENV-BELOW"} | Inner syntax/size accepted; production activation still requires genuine owner trust and current Master authority. |
| RRA-W04-V02 | {"size_recipe":"F-RRA-SIZE-ENV-AT"} | Inner syntax/size accepted; production activation still requires genuine owner trust and current Master authority. |
| RRA-W04-V03 | {"size_recipe":"F-RRA-SIZE-ENV-ABOVE"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W04-V04 | {"size_recipe":"F-RRA-SIZE-CONTENT-ABOVE"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W04-V05 | {"fixture":"F-RRA-REQUEST0","append_to_inner_envelope_utf8_hex":"20","reencode_outer_only":true} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |

## RRA-W05 — Strict published/result response does not accept false shapes

Layers: **L0/L1**. Requirements: A-RESULT, A-ATOMIC. Scenarios/gates: Q-SEC-07. Fixtures: F-RRA-READ-ABSENT, F-RRA-READ-P0, F-RRA-RESULT0.

**Action:** Change one response shape/token at a time and use the public reader/client codec. Never treat client decoding as proof of authenticated protected storage.

**Observable assertions:** ABSENT/SOURCE_UNAVAILABLE have activation:null. PUBLISHED requires complete ordered activation attribution. Active/company/permission revisions remain canonical decimal strings, all identities/reference fields are exact, and minimal result excludes signedPublication.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-W05-V01 | {"fixture":"F-RRA-READ-ABSENT","set_activation":"P0 activation object"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W05-V02 | {"literal_json":"{\"status\":\"PUBLISHED\",\"activation\":null}"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W05-V03 | {"fixture":"F-RRA-READ-P0","replace_path":"/activation/activeRevision","json_token":"1"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W05-V04 | {"literal_json":"{\"status\":\"QUALIFIED\",\"activation\":null}"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W05-V05 | {"fixture":"F-RRA-READ-P0","remove_path":"/activation/operationId"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W05-V06 | {"fixture":"F-RRA-RESULT0","append_field":"signedPublication","value":"original envelope"} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |
| RRA-W05-V07 | {"fixture":"F-RRA-READ-P0","swap_reference_fields":["company","publicationId"]} | Refuse noncanonical/invalid request or response; no usable policy-content/activation result and no mutation. Do not normalize, silently reserialize/resign or default missing fields. |

## RRA-A01 — Genuine initial activation and independent storage/company revisions

Layers: **L2/L3/L4**. Requirements: A-PUBLIC, A-ATOMIC, A-RESULT, P-AUTH. Scenarios/gates: RET-11, RET-13, Q-DB-03, Q-SEC-10. Fixtures: F-RRA-S0, F-RRA-NATIVE, F-RRA-D0, F-RRA-INITIAL7, F-RRA-INITIALMAX.

**Action:** From authentic clean S0, sign the stated definition through genuine original-owner ceremony. U1 submits OP0 with expectedActiveRevision="0" through production Master.

**Observable assertions:** Commit one immutable publication at generation 1 and one current pointer at active revision 1, with matching publication/policy-version claims, original OP0/U1/permission 17/time T0, durable result/audit/outbox. Result code is applied documentary only with exact IDs/reference. Company revision may initially be 0, 7 or MAX; storage generation/active revision are each 1.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-A01-V01 | {"initial_definition":"F-RRA-D0","operationId":"a6000000-0000-4000-8000-000000000001","expectedActiveRevision":"0"} | {"code":"return.rights.activated_documentary_only","activeRevision":"1","storageGeneration":"1","companyRevision":"0","business_delta":"0"} |
| RRA-A01-V02 | {"initial_definition":"F-RRA-INITIAL7","operationId":"a6000000-0000-4000-8000-000000000001","expectedActiveRevision":"0"} | {"code":"return.rights.activated_documentary_only","activeRevision":"1","storageGeneration":"1","companyRevision":"7","business_delta":"0"} |
| RRA-A01-V03 | {"initial_definition":"F-RRA-INITIALMAX","operationId":"a6000000-0000-4000-8000-000000000001","expectedActiveRevision":"0"} | {"code":"return.rights.activated_documentary_only","activeRevision":"1","storageGeneration":"1","companyRevision":"9223372036854775807","business_delta":"0"} |

## RRA-A02 — Replacement preserves exact historical attribution and bytes

Layers: **L2/L3/L4**. Requirements: A-PUBLIC, A-ATOMIC, A-RESULT, POL5, BP21. Scenarios/gates: RET-09, RET-13, REL-08, Q-DB-02, Q-RES-12. Fixtures: F-RRA-S1, F-RRA-D1, F-RRA-D2, F-RRA-NATIVE.

**Action:** From S1, U2/permission 18 submits genuine D1 with OP1/expectedActiveRevision="1" at T1; current/direct-P0 reads follow. U2/permission18 advances to D2 with OP2/expected "2" at T2 and reads P0/P1/P2.

**Observable assertions:** D1 advances current to active 2/company 1; D2 advances to active 3/company 2. Every publication row remains generation 1. P0 reads return its original active revision 1, OP0/U1/permission17/T0 and exact native bytes even after replacement; history need not match current pointer. Clock rollback never changes required sequence or rewrites earlier attribution.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-A02-V01 | {"replaceRecordedAt":"2026-10-31T10:05:00Z","nextRecordedAt":"2026-10-31T10:10:00Z","replacementActorId":"a7000000-0000-4000-8000-000000000002","replacementPermissionPolicyRevision":"18","replacement_chain":["F-RRA-D1","F-RRA-D2"]} | Applied results have active revisions 2 then 3; P0/P1/P2 direct reads retain original producer/bytes/attribution; P2 is OP2/U2/permission18/T2; business delta 0. |
| RRA-A02-V02 | {"replaceRecordedAt":"2026-10-31T09:00:00Z","replacement":"F-RRA-D1"} | D1 still advances once to active 2/company 1; recordedAt is the original rollback instant for OP1, while P0 remains at original T0; no wall-clock ordering or overwrite. |

## RRA-A03 — Only same-policy exact next company revision replaces

Layers: **L2/L3**. Requirements: A-PUBLIC, A-ATOMIC. Scenarios/gates: RET-13, Q-RES-01. Fixtures: F-RRA-S1, F-RRA-S2, F-RRA-D2, F-RRA-POLICY-OTHER, F-RRA-NATIVE.

**Action:** Use fresh operation/publication IDs, correct current CAS and genuine native signatures; independently attempt each company-policy sequence error.

**Observable assertions:** Every refusal reports policy_sequence_required and activeRevision:null; no current/history/materialization/claim replacement. Gap, equal/old revision and a different policy UUID are not a supported migration.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-A03-V01 | {"state":"S1","new_company_revision":"2","expectedActiveRevision":"1"} | return.rights.policy_sequence_required; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |
| RRA-A03-V02 | {"state":"S2","new_publicationId":"a5000000-0000-4000-8000-000000000003","new_company_revision":"1","expectedActiveRevision":"2"} | return.rights.policy_sequence_required; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |
| RRA-A03-V03 | {"state":"S2","new_publicationId":"a5000000-0000-4000-8000-000000000003","new_company_revision":"0","expectedActiveRevision":"2"} | return.rights.policy_sequence_required; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |
| RRA-A03-V04 | {"state":"S1","definition":"F-RRA-POLICY-OTHER","expectedActiveRevision":"1"} | return.rights.policy_sequence_required; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |

## RRA-A04 — Initial and existing pointer CAS are exact

Layers: **L2/L3**. Requirements: A-PUBLIC, A-ATOMIC, BP5. Scenarios/gates: Q-RES-01, Q-SEC-07. Fixtures: F-RRA-S0, F-RRA-S1, F-RRA-D0, F-RRA-D1, F-RRA-NATIVE.

**Action:** Use otherwise-valid fresh genuine publication and distinct fresh operation; replace only expectedActiveRevision.

**Observable assertions:** ABSENT expects 0; S1 expects its actual 1. CAS refusal is revision_conflict with activeRevision:null and no activation/business effect. Never default absence to arbitrary revision or ignore an existing pointer.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-A04-V01 | {"state":"S0","expectedActiveRevision":"1"} | return.rights.revision_conflict; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |
| RRA-A04-V02 | {"state":"S1","expectedActiveRevision":"0","definition":"F-RRA-D1"} | return.rights.revision_conflict; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |
| RRA-A04-V03 | {"state":"S1","expectedActiveRevision":"2","definition":"F-RRA-D1"} | return.rights.revision_conflict; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |

## RRA-A05 — Publication UUID cannot be used by a different operation

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, BP5. Scenarios/gates: Q-RES-02, Q-DB-03. Fixtures: F-RRA-S1, F-RRA-D0, F-RRA-REUSED-P0-NEXT, F-RRA-NATIVE.

**Action:** After OP0 commits P0, a fresh OP1 with actual expected active revision 1 attempts P0 again, then a genuinely signed changed P0 payload. Matching original OP0 recovery is tested separately.

**Observable assertions:** Both new-operation reuses are publication_already_used; no resubmission under a fresh ID, overwrite, new materialization or extra active increment. Preserve original bytes/reference/operation/actor. Caller must recover OP0.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-A05-V01 | {"operationId":"a6000000-0000-4000-8000-000000000002","publication":"F-RRA-D0","expectedActiveRevision":"1"} | return.rights.publication_already_used; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |
| RRA-A05-V02 | {"operationId":"a6000000-0000-4000-8000-000000000002","publication":"F-RRA-REUSED-P0-NEXT","expectedActiveRevision":"1"} | return.rights.publication_already_used; No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. |

## RRA-A06 — Counter exhaustion refuses without wraparound

Layers: **L1/L2/L3**. Requirements: A-PUBLIC, A-ATOMIC, BP21. Scenarios/gates: Q-SEC-07, Q-RES-12. Fixtures: F-RRA-INITIALMAX, F-RRA-NATIVE, F-RRA-COUNTER-BOUNDARY.

**Action:** Check next-company/active counter at signed-64-bit MAX independently. For company MAX use a genuine initial MAX publication; for active MAX integration require an authentically qualified boundary fixture rather than merely corrupting a pointer.

**Observable assertions:** No counter wraps to 0/negative and no out-of-range decimal becomes a valid revision. Exhaustion produces no applied result, pointer/history/claim change or business effect. Public contract does not prescribe an extra overflow result code. An unavailable authentic active-MAX fixture leaves that L2/L3 variant unrun.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-A06-V01 | {"current_companyRevision":"9223372036854775807","candidate_companyRevision":"0","expectedActiveRevision":"1"} | Refuse exhausted/non-next company revision; previous active 1/MAX company publication preserved; no activation/business effect. |
| RRA-A06-V02 | {"current_activeRevision":"9223372036854775807","expectedActiveRevision":"9223372036854775807","candidate":"genuine exact next same-policy publication"} | Refuse active counter increment; exact prior authentic state unchanged. Integration requires the qualified protected boundary fixture; a forged pointer is only a corruption test. |

## RRA-U01 — New activation checks actual current Master authorization

Layers: **L2/L3/L4**. Requirements: A-PUBLIC, A-ATOMIC, POL1, BP22, Q9. Scenarios/gates: CFG-05, Q-SEC-01, Q-SEC-03, Q-SEC-05, Q-SEC-09. Fixtures: F-RRA-S0, F-RRA-NATIVE, F-RRA-AUTH.

**Action:** Submit a genuine D0/OP0 through actual production Master adapter/RPC under each stated invalid context. Requested actor/scope fields cannot substitute for trusted context.

**Observable assertions:** Enabled employee, admitted device, live session, exact branch scope, active non-retired Master and current protected CATALOG_ACTIVATE/ADMINISTER authority are separate required checks. An ordinary manager/company owner role or a valid signature alone grants no branch activation.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-U01-V01 | {"invalid_context":"unauthenticated"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U01-V02 | {"invalid_context":"admitted_device_no_employee"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U01-V03 | {"invalid_context":"expired_session"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U01-V04 | {"invalid_context":"disabled_employee"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U01-V05 | {"invalid_context":"activation_authority_not_granted"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U01-V06 | {"invalid_context":"wrong_branch_session_at_target_Master"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U01-V07 | {"invalid_context":"unadmitted_or_retired_device"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U01-V08 | {"invalid_context":"retired_or_noncurrent_Master"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |

## RRA-U02 — Current and direct history policy reads are equally protected

Layers: **L2/L3/L4**. Requirements: A-PUBLIC, A-ATOMIC, POL2, BP22, Q9. Scenarios/gates: CFG-05, CFG-06, Q-SEC-04, Q-SEC-06, Q-SEC-09. Fixtures: F-RRA-S2, F-RRA-QUERY-CURRENT, F-RRA-QUERY-P0, F-RRA-AUTH.

**Action:** Issue CURRENT and P0 direct history queries against the same genuine S2 under every denied context; use actual server path rather than hidden UI.

**Observable assertions:** No policy envelope/attribution is released to unauthorized caller; a historical UUID, cached content/view/grant, old activated permission or recovered minimal receipt is not current content access. Stored history remains intact.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-U02-V01 | {"selector":"CURRENT","profile":"no_live_employee_session"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U02-V02 | {"selector":"CURRENT","profile":"activation_content_authority_removed"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U02-V03 | {"selector":"CURRENT","profile":"different_user_without_content_grant"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U02-V04 | {"selector":"CURRENT","profile":"wrong_branch_or_company_context"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U02-V05 | {"selector":"PUBLICATION_P0","profile":"no_live_employee_session"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U02-V06 | {"selector":"PUBLICATION_P0","profile":"activation_content_authority_removed"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U02-V07 | {"selector":"PUBLICATION_P0","profile":"different_user_without_content_grant"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U02-V08 | {"selector":"PUBLICATION_P0","profile":"wrong_branch_or_company_context"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |

## RRA-U03 — Cached/stale permissions cannot authorize new activation

Layers: **L2/L3/L4**. Requirements: A-PUBLIC, A-ATOMIC, POL1, Q9. Scenarios/gates: CFG-05, Q-SEC-06. Fixtures: F-RRA-S1, F-RRA-D1, F-RRA-AUTH, F-RRA-NATIVE.

**Action:** Preflight/capture old permission revision 17, then genuinely activate permission 18 removing activation authority; submit a new OP1. Separately exercise a central-intent-only pending update without local policy activation.

**Observable assertions:** Current locally activated protected policy is authoritative. Old session/UI/notification ACK cannot override local revocation. A pending unactivated intent does not itself change the local grant and must not claim activation.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-U03-V01 | {"local_policy":"18 revoked","cached_grant":"17 allowed"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U03-V02 | {"local_policy":"18 revoked","client_ack_claim":"previous grant accepted"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-U03-V03 | {"local_policy":"17 allowed","pending_change":"not locally activated"} | Under genuine still-current local authority and all other valid prerequisites OP1 may activate D1 once; pending intent remains distinct from local authority/application. |

## RRA-R01 — Exact same-operation retry returns original result

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, A-RESULT, BP5, Q10. Scenarios/gates: REL-04, Q-RES-02, Q-SEC-09. Fixtures: F-RRA-S1, F-RRA-S2, F-RRA-RESULT0, F-RRA-NATIVE.

**Action:** Resubmit exact original OP0/payload/actor using current separately authorized result-recovery rules under each schedule; original expectedActiveRevision stays 0 even after current revision advances.

**Observable assertions:** Recover original applied code/P0/policy/activeRevision1/reference and original producer/actor/time. No reactivation, new claim/publication, active increment or changed signed bytes. Reconnection hints/session incarnation/transport IDs are not semantic payload changes.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-R01-V01 | {"retry_operationId":"a6000000-0000-4000-8000-000000000001","original_expectedActiveRevision":"0","schedule":"immediate_duplicate"} | Original minimal applied receipt with activeRevision1/ref D0; no activation change or repeated effects. |
| RRA-R01-V02 | {"retry_operationId":"a6000000-0000-4000-8000-000000000001","original_expectedActiveRevision":"0","schedule":"after_D1_replacement"} | Original minimal applied receipt with activeRevision1/ref D0; no activation change or repeated effects. |
| RRA-R01-V03 | {"retry_operationId":"a6000000-0000-4000-8000-000000000001","original_expectedActiveRevision":"0","schedule":"after_process_restart"} | Original minimal applied receipt with activeRevision1/ref D0; no activation change or repeated effects. |
| RRA-R01-V04 | {"retry_operationId":"a6000000-0000-4000-8000-000000000001","original_expectedActiveRevision":"0","schedule":"same_originator_on_new_admitted_device_and_transport_request"} | Original minimal applied receipt with activeRevision1/ref D0; no activation change or repeated effects. |

## RRA-R02 — Changed payload/actor under original operation cannot replace it

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, BP5. Scenarios/gates: Q-RES-02, Q-SEC-05. Fixtures: F-RRA-S1, F-RRA-D1, F-RRA-NATIVE.

**Action:** Reuse OP0 with one semantic change while keeping canonical valid request framing; separately attempt adopting OP0 as U2 without an original-owner/delegation recovery grant.

**Observable assertions:** Existing kernel payload/actor conflict or access denial applies; original durable outcome is not overwritten or retried as new activation. No invented return-rights conflict code replaces the existing kernel behavior.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-R02-V01 | {"operationId":"a6000000-0000-4000-8000-000000000001","expectedActiveRevision":"1","signedPublication":"original D0"} | Existing kernel semantic-payload conflict; original OP0/reference/active state unchanged. |
| RRA-R02-V02 | {"operationId":"a6000000-0000-4000-8000-000000000001","expectedActiveRevision":"0","signedPublication":"genuine D1"} | Existing kernel semantic-payload conflict; original OP0/reference/active state unchanged. |
| RRA-R02-V03 | {"operationId":"a6000000-0000-4000-8000-000000000001","actorId":"a7000000-0000-4000-8000-000000000002","payload":"original D0 request"} | Original ownership/delegation denial or existing actor conflict; no adoption, new activation or rewritten attribution. |

## RRA-R03 — Minimal result recovery uses genuine current identity/scope/delegation

Layers: **L2/L3/L4/L5**. Requirements: A-ATOMIC, A-RESULT, BP5, POL1, Q9. Scenarios/gates: CFG-05, CFG-06, Q-SEC-03, Q-SEC-04, Q-SEC-06, Q-SEC-09. Fixtures: F-RRA-S2, F-RRA-RESULT0, F-RRA-AUTH.

**Action:** Remove U1 activation/content grant through the actual current policy; recover OP0 through existing separately authorized result policy under each profile. Then attempt CURRENT/P0 content reads.

**Observable assertions:** Valid original-owner or explicitly scoped supervisor recovery can return only original minimal receipt. Current identity/scope, live session, original ownership/delegation and explicit deny are checked at release. Minimal receipt has only code/policyId/publicationId/activeRevision/reference, no envelope/rules/notices; policy-content reads remain denied after activation grant removal. Original actor stays U1 even for U2 supervisor.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-R03-V01 | {"profile":"AUTH-RECOVERY-ONLY","operationId":"a6000000-0000-4000-8000-000000000001"} | Recover original RESULT0 with activeRevision1/reference; CURRENT/history content remain denied; no activation. |
| RRA-R03-V02 | {"profile":"AUTH-SCOPED-RECOVERY","operationId":"a6000000-0000-4000-8000-000000000001"} | Recover only original RESULT0 under genuine explicit current delegation; original U1 attribution persists; no content/new activation. |
| RRA-R03-V03 | {"profile":"AUTH-RECOVERY-DENIED","operationId":"a6000000-0000-4000-8000-000000000001"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-R03-V04 | {"profile":"AUTH-OTHER-ACTIVATOR-NO-DELEGATION","operationId":"a6000000-0000-4000-8000-000000000001"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-R03-V05 | {"profile":"AUTH-WRONG-SCOPE","operationId":"a6000000-0000-4000-8000-000000000001"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-R03-V06 | {"profile":"AUTH-EXPIRED","operationId":"a6000000-0000-4000-8000-000000000001"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |

## RRA-R04 — Narrow receipt authority cannot authorize fresh activation

Layers: **L2/L3/L4**. Requirements: A-PUBLIC, A-ATOMIC, A-RESULT, BP5. Scenarios/gates: CFG-05, Q-SEC-05, Q-SEC-06. Fixtures: F-RRA-S2, F-RRA-D2, F-RRA-AUTH, F-RRA-NATIVE.

**Action:** After authorized minimal OP0 recovery, submit fresh OP2/genuine D2 with actual expected active revision 2 using recovery-only U1 or scoped recovery-only U2.

**Observable assertions:** Neither minimal receipt, referenced digest/key nor original permission-policy revision is a fresh mutation or signing grant. Current/historical content remains denied; current P1 active2 is unchanged.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-R04-V01 | {"profile":"AUTH-RECOVERY-ONLY","new_operationId":"a6000000-0000-4000-8000-000000000003","expectedActiveRevision":"2","definition":"F-RRA-D2"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-R04-V02 | {"profile":"AUTH-SCOPED-RECOVERY","new_operationId":"a6000000-0000-4000-8000-000000000003","expectedActiveRevision":"2","definition":"F-RRA-D2"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |

## RRA-R05 — Corrupt durable result cannot become a recoverable authentic receipt

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, A-RESULT, BP5, Q7. Scenarios/gates: Q-DB-02, Q-RES-02, Q-SEC-09. Fixtures: F-RRA-S1, F-RRA-AUTH.

**Action:** In separate disposable S1 copies, corrupt the retained OP0 result/producer relationship and invoke current authorized minimal recovery and policy-content reads.

**Observable assertions:** Return real unavailable/storage failure; no fabricated original applied receipt or PUBLISHED content, no permanent false absence, repair overwrite or reactivation. Preserve raw corrupt state and unchanged business cut for recovery.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-R05-V01 | {"corrupt_operation_result":"result_operation_or_actor_mismatch"} | No authentic receipt/PUBLISHED payload; protected result/source unavailable; no mutation. |
| RRA-R05-V02 | {"corrupt_operation_result":"result_reference_digest_or_identity_mismatch"} | No authentic receipt/PUBLISHED payload; protected result/source unavailable; no mutation. |
| RRA-R05-V03 | {"corrupt_operation_result":"retained_producer_or_result_absent"} | No authentic receipt/PUBLISHED payload; protected result/source unavailable; no mutation. |

## RRA-X01 — Competing same-next revisions serialize at current CAS

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, BP5, Q10. Scenarios/gates: Q-RES-01, Q-DB-03. Fixtures: F-RRA-S1, F-RRA-D1, F-RRA-D1B, F-RRA-NATIVE.

**Action:** Prepare genuine same-policy company revision1 publications P1 and P1B with distinct operations; both expect active1. Coordinate first protected commit deterministically in each schedule.

**Observable assertions:** Exactly the first transaction applies at active2 with its original actor/producer; the loser sees revision_conflict, activeRevision:null and does not materialize/claim its publication. P0 history remains original. No third mixed pointer/result/source state.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-X01-V01 | {"first_commit":"OP1/P1","requests":[{"operationId":"a6000000-0000-4000-8000-000000000002","definition":"F-RRA-D1","expectedActiveRevision":"1"},{"operationId":"a6000000-0000-4000-8000-000000000004","definition":"F-RRA-D1B","expectedActiveRevision":"1"}]} | Only OP1/P1 applied at active2; loser return.rights.revision_conflict; all business deltas0. |
| RRA-X01-V02 | {"first_commit":"OPB/P1B","requests":[{"operationId":"a6000000-0000-4000-8000-000000000002","definition":"F-RRA-D1","expectedActiveRevision":"1"},{"operationId":"a6000000-0000-4000-8000-000000000004","definition":"F-RRA-D1B","expectedActiveRevision":"1"}]} | Only OPB/P1B applied at active2; loser return.rights.revision_conflict; all business deltas0. |

## RRA-X02 — Concurrent same-operation duplicates commit only once

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, BP5, Q10. Scenarios/gates: Q-RES-01, Q-RES-02. Fixtures: F-RRA-S0, F-RRA-D0, F-RRA-NATIVE.

**Action:** Two admitted clients for the same original U1 concurrently submit exact OP0/request0, including an authorized lookup racing its first commit.

**Observable assertions:** One protected operation/publication/claim set and active1. Both matching submissions converge on original RESULT0; an interim in-progress/not-recorded observation cannot authorize a new operation or permanently conceal a later original commit.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-X02-V01 | {"concurrent_operationId":"a6000000-0000-4000-8000-000000000001","payload":"exact original request0"} | Exactly one activation; all eventual authorized recovered receipts equal original RESULT0; no duplicate activation/outbox/effects. |

## RRA-X03 — Revocation is serialized with activation commit

Layers: **L2/L3/L5**. Requirements: A-PUBLIC, A-ATOMIC, POL1, Q9, Q10. Scenarios/gates: CFG-05, Q-SEC-06, Q-RES-01. Fixtures: F-RRA-S0, F-RRA-AUTH, F-RRA-NATIVE.

**Action:** Preflight under permission17, coordinate a genuine local permission18 revocation and OP0 protected commit in the two explicit orders. Recheck policy/content/receipt access after revocation.

**Observable assertions:** Revocation before activation commit prevents activation. Activation before revocation leaves its original durable active1/OP0/U1/permission17/T0 intact; permission removal forbids content release while current separate recovery may release minimal RESULT0. No stale grant race bypass or deletion of committed history.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-X03-V01 | {"order":["activate_permission18_revocation","OP0_protected_commit"]} | No activation/materialization/claim; content denied; business cut unchanged. |
| RRA-X03-V02 | {"order":["OP0_durable_commit_under17","activate_permission18_revocation","release_or_recover_result"]} | Original activation remains active1; no signed content released under revoked authority; current authorized narrow recovery yields only RESULT0. |

## RRA-X04 — Content and minimal receipt release each recheck current authority

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, POL2, BP5, Q9. Scenarios/gates: CFG-05, CFG-06, Q-SEC-06. Fixtures: F-RRA-S2, F-RRA-AUTH.

**Action:** Pause after preflight but before protected disclosure; commit revocation of the relevant current content authority or current recovery delegation/permission, then release.

**Observable assertions:** A prior approved read/recovery does not grant continuing access. If revocation precedes release, no signed envelope or unauthorized minimal receipt escapes. Original policy/result/history remain intact; already legitimately delivered earlier data is not retroactively declared unread.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-X04-V01 | {"request":"CURRENT/P0 read","revoke_before_release":"content activation authority"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |
| RRA-X04-V02 | {"request":"minimal OP0 recovery","revoke_before_release":"current scoped recovery permission/delegation"} | Current authority/scope denial; no policy envelope or unauthorized operation receipt is disclosed, no activation, and original history/business cut remain intact. |

## RRA-F01 — Every staged write rolls back with precommit failure

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, BP5, Q7. Scenarios/gates: REL-10, Q-DB-03, Q-DB-06. Fixtures: F-RRA-S0, F-RRA-D0, F-RRA-NATIVE.

**Action:** From clean production S0, inject failure after each named logical component is staged but before durable commit. Read with a fresh connection/process, then retry exact original OP0 after removing the fault.

**Observable assertions:** Before-commit failure leaves S0 with no partial pointer/row/claims/applied result/audit/outbox. No PUBLISHED or false applied success; original OP0 can safely retry to one S1. Executor maps logical components to all meaningful real writes without changing this all-or-none oracle.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-F01-V01 | {"fail_after_staging_before_commit":"immutable_publication_row"} | S0 unchanged/no partial protected claims or applied result; retry original OP0 commits exactly S1; business delta0. |
| RRA-F01-V02 | {"fail_after_staging_before_commit":"current_pointer"} | S0 unchanged/no partial protected claims or applied result; retry original OP0 commits exactly S1; business delta0. |
| RRA-F01-V03 | {"fail_after_staging_before_commit":"publication_UUID_claim"} | S0 unchanged/no partial protected claims or applied result; retry original OP0 commits exactly S1; business delta0. |
| RRA-F01-V04 | {"fail_after_staging_before_commit":"policy_version_claim"} | S0 unchanged/no partial protected claims or applied result; retry original OP0 commits exactly S1; business delta0. |
| RRA-F01-V05 | {"fail_after_staging_before_commit":"durable_operation_result_and_producer"} | S0 unchanged/no partial protected claims or applied result; retry original OP0 commits exactly S1; business delta0. |
| RRA-F01-V06 | {"fail_after_staging_before_commit":"activation_audit"} | S0 unchanged/no partial protected claims or applied result; retry original OP0 commits exactly S1; business delta0. |
| RRA-F01-V07 | {"fail_after_staging_before_commit":"required_activation_outbox"} | S0 unchanged/no partial protected claims or applied result; retry original OP0 commits exactly S1; business delta0. |

## RRA-F02 — After-commit lost reply/restart/outbox failure preserves applied outcome

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, BP5, Q7, Q10. Scenarios/gates: REL-04, REL-10, Q-RES-02, Q-DB-04. Fixtures: F-RRA-S0, F-RRA-D0, F-RRA-NATIVE.

**Action:** Commit genuine OP0 durably, then inject each fault after commit. Recover through current authorized original-operation route from a new connection/process.

**Observable assertions:** S1 and original RESULT0 survive exactly; lost/unknown response or outbox failure does not reject/duplicate activation, re-sign publication, alter origin/time or move money. Required activation outbox remains durable and independently retryable.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-F02-V01 | {"fault_after_durable_commit":"response_lost"} | Recover original RESULT0/active1 and authentic S1; exactly one activation, no new operation/publication/signature or business effect. |
| RRA-F02-V02 | {"fault_after_durable_commit":"process_terminated_before_reply"} | Recover original RESULT0/active1 and authentic S1; exactly one activation, no new operation/publication/signature or business effect. |
| RRA-F02-V03 | {"fault_after_durable_commit":"outbox_delivery_unavailable"} | Recover original RESULT0/active1 and authentic S1; exactly one activation, no new operation/publication/signature or business effect. |

## RRA-F03 — Cancellation respects the actual commit boundary

Layers: **L2/L3/L4/L5**. Requirements: A-ATOMIC, BP5, Q10. Scenarios/gates: Q-RES-02, Q-DB-03. Fixtures: F-RRA-S0, F-RRA-D0, F-RRA-NATIVE.

**Action:** Cancel before submitting the protected transaction, or cancel client waiting only after durable OP0 commit; use explicit barriers rather than timing sleeps.

**Observable assertions:** Unsubmitted/cancelled-before-commit work creates no activation. Client cancellation after commit cannot roll back/forget it; preserve original pending operation and recover minimal original result without signing or fresh operation identity.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-F03-V01 | {"cancel_at":"before protected transaction submission"} | S0 remains genuine ABSENT; no claims/applied result/business effect. |
| RRA-F03-V02 | {"cancel_at":"client wait after durable OP0 commit"} | S1 remains active1; original result recoverable under current recovery authorization; no second activation. |

## RRA-S01 — Only authentic absence is ABSENT and initial

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, A-RESULT, Q7. Scenarios/gates: Q-DB-02, Q-DB-06. Fixtures: F-RRA-S0, F-RRA-S1, F-RRA-NATIVE.

**Action:** Read CURRENT and try expected0 initial activation in the listed clean/contradictory disposable states; test clean unknown direct publication only in S0.

**Observable assertions:** Clean no-pointer/no-row/no-claims/no-producer state returns exact ABSENT/null and may accept genuine initial OP0. Contradictory rows/claims/producers are SOURCE_UNAVAILABLE/null, not absence or permission to recreate. No unavailable result contains policy/activation.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-S01-V01 | {"state":"S0","read":"CURRENT and unknown P0"} | Exact READ-ABSENT; valid expected0 activation may commit once to S1. |
| RRA-S01-V02 | {"copy_of":"S1","fault":"remove pointer only"} | Exact READ-UNAVAILABLE; activation held/unavailable, no overwrite. |
| RRA-S01-V03 | {"copy_of":"S1","fault":"remove immutable publication only"} | Exact READ-UNAVAILABLE; no recreation or false ABSENT. |
| RRA-S01-V04 | {"copy_of":"S1","fault":"retain claims while removing authentic result/producer"} | Exact READ-UNAVAILABLE; no initial activation or overwritten diagnosis. |

## RRA-S02 — Current source validates exact signed bytes/reference/producer

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, A-RESULT, P-AUTH, Q7, Q9. Scenarios/gates: Q-DB-02, Q-SEC-07, Q-SEC-09, Q-SEC-10. Fixtures: F-RRA-S1, F-RRA-NATIVE.

**Action:** Corrupt exactly one logical retained source/reference/producer field in separate disposable authentic S1 copies; invoke current read with valid current content authority.

**Observable assertions:** All variants return exact SOURCE_UNAVAILABLE/activation:null or a real protected storage failure if unreadable storage prevents forming JSON. Never trust bare pointer/ref/digest, synthesize attribution, silently overwrite or expose partial policy. Original corruption/effects remain unchanged.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-S02-V01 | {"corrupt_current_source":"signed_envelope_content_or_signature_tamper"} | No PUBLISHED/ABSENT success; source/storage unavailable, activation:null when a read result can be formed; no mutation. |
| RRA-S02-V02 | {"corrupt_current_source":"reference_bodyDigest_tamper"} | No PUBLISHED/ABSENT success; source/storage unavailable, activation:null when a read result can be formed; no mutation. |
| RRA-S02-V03 | {"corrupt_current_source":"reference_publication_policy_revision_or_key_mismatch"} | No PUBLISHED/ABSENT success; source/storage unavailable, activation:null when a read result can be formed; no mutation. |
| RRA-S02-V04 | {"corrupt_current_source":"stored_branch_scope_mismatch"} | No PUBLISHED/ABSENT success; source/storage unavailable, activation:null when a read result can be formed; no mutation. |
| RRA-S02-V05 | {"corrupt_current_source":"row_generation_not_1_or_pointer_revision_mismatch"} | No PUBLISHED/ABSENT success; source/storage unavailable, activation:null when a read result can be formed; no mutation. |
| RRA-S02-V06 | {"corrupt_current_source":"original_actor_permission_time_or_operation_mismatch"} | No PUBLISHED/ABSENT success; source/storage unavailable, activation:null when a read result can be formed; no mutation. |
| RRA-S02-V07 | {"corrupt_current_source":"missing_required_claim_or_activation_producer"} | No PUBLISHED/ABSENT success; source/storage unavailable, activation:null when a read result can be formed; no mutation. |

## RRA-S03 — History validates its original producer without equating current pointer

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, A-RESULT, Q7. Scenarios/gates: RET-09, RET-13, Q-DB-02. Fixtures: F-RRA-S2, F-RRA-NATIVE.

**Action:** With genuine current P1 active2, directly read P0, then corrupt only P0 history source/attribution in separate disposable copies and read P0 again.

**Observable assertions:** Authentic P0 returns original active1/OP0/U1/permission17/T0/exact envelope/reference even though current points to P1. Corrupt P0 is unavailable rather than replaced by P1/current attribution or treated absent. Do not infer outcomes for unrelated valid history under globally corrupt head.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-S03-V01 | {"state":"S2","direct_publicationId":"a5000000-0000-4000-8000-000000000001"} | PUBLISHED original P0 attribution/bytes; not current P1; immutable generation1. |
| RRA-S03-V02 | {"state":"S2","corrupt_P0":"envelope/reference digest"} | P0 SOURCE_UNAVAILABLE/null; no current-policy substitution or mutation. |
| RRA-S03-V03 | {"state":"S2","corrupt_P0":"original operation result/producer"} | P0 SOURCE_UNAVAILABLE/null; no fabricated original attribution. |
| RRA-S03-V04 | {"state":"S2","corrupt_P0":"replace original actor/time/activeRevision with current P1 values"} | P0 SOURCE_UNAVAILABLE/null; current attribution cannot authenticate old history. |

## RRA-S04 — Corrupt protected state cannot be healed by activation

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, Q7. Scenarios/gates: Q-DB-02, Q-DB-06. Fixtures: F-RRA-S1, F-RRA-D1, F-RRA-NATIVE.

**Action:** Use a genuine S1 copy with malformed/producerless pointer source. Submit fresh genuine D1 with CAS0 or actual formerly valid CAS1.

**Observable assertions:** No applied result, new row/claim, overwritten source or invented initial state. Storage/source unavailable is a hold/failure, preserving corrupt bytes and old authentic history for controlled recovery.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-S04-V01 | {"corrupt_source":"S1 producerless","expectedActiveRevision":"0"} | Source/storage unavailable; not initial ABSENT; no mutation. |
| RRA-S04-V02 | {"corrupt_source":"S1 producerless","expectedActiveRevision":"1"} | Source/storage unavailable; no replacement or overwrite. |

## RRA-T01 — Negative/unknown trust is a non-durable hold

Layers: **L2/L3/L5**. Requirements: A-PUBLIC, A-ATOMIC, P-AUTH, Q9. Scenarios/gates: Q-SEC-09, Q-SEC-10. Fixtures: F-RRA-S0, F-RRA-D0, F-RRA-NATIVE.

**Action:** With otherwise-current activator authority and canonical format, use each unverified trust source against clean S0 or existing S1. Native verification must be genuine, never a test accepting callback.

**Observable assertions:** No authenticity-retainable negative producer exists in this version, so negative/unknown verification cannot be a durable signature_required rejection. Return non-durable SOURCE_UNAVAILABLE hold; no applied/rejected signature result or publication/sequence claims. Preserve previous activation. The outstanding negative producer is separately unverified.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-T01-V01 | {"trust_source":"wellformed_zero_signature_uninstalled_key"} | Non-durable SOURCE_UNAVAILABLE hold; no applied result or durable return.rights.signature_required rejection is fabricated, no publication/policy-version claim is reserved, and prior state/business cut remain intact. |
| RRA-T01-V02 | {"trust_source":"invalid_signature_for_installed_native_key"} | Non-durable SOURCE_UNAVAILABLE hold; no applied result or durable return.rights.signature_required rejection is fabricated, no publication/policy-version claim is reserved, and prior state/business cut remain intact. |
| RRA-T01-V03 | {"trust_source":"unknown_or_unavailable_native_trust"} | Non-durable SOURCE_UNAVAILABLE hold; no applied result or durable return.rights.signature_required rejection is fabricated, no publication/policy-version claim is reserved, and prior state/business cut remain intact. |
| RRA-T01-V04 | {"trust_source":"same_company_key_endorsed_for_other_publication_purpose"} | Non-durable SOURCE_UNAVAILABLE hold; no applied result or durable return.rights.signature_required rejection is fabricated, no publication/policy-version claim is reserved, and prior state/business cut remain intact. |

## RRA-T02 — Transient trust hold reserves nothing and retries original bytes

Layers: **L2/L3/L5**. Requirements: A-ATOMIC, BP5, P-AUTH. Scenarios/gates: Q-RES-02, Q-SEC-10. Fixtures: F-RRA-S0, F-RRA-D0, F-RRA-NATIVE.

**Action:** Create genuinely signed D0 once; make its native verification genuinely unavailable/unknown without inventing a negative proof. Hold OP0, then restore original authentic trust availability and resubmit exact same OP0/bytes/actor.

**Observable assertions:** The first attempt leaves no durable signature refusal, reservation or activation. Same original request can then commit S1/RESULT0 exactly once under current authority; no replacement signing/new identity. Invalid signatures cannot be made positive by a fixture verifier.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-T02-V01 | {"same_operationId":"a6000000-0000-4000-8000-000000000001","same_exact_native_bytes":true,"change":"original genuine provider availability only"} | First non-durable SOURCE_UNAVAILABLE; second genuine verification commits original active1/RESULT0; no held claims or duplicate effects. |
| RRA-T02-V02 | {"same_operationId":"a6000000-0000-4000-8000-000000000001","same_exact_native_bytes":true,"change":"restore genuine original installed trust through its real qualification/recovery path"} | First hold; once original authentic trust and current authority are genuinely available, original OP0 commits once. No caller-appointed root/key or fresh signing. |

## RRA-T03 — Genuine foreign signing/scope cannot activate target branch

Layers: **L2/L3**. Requirements: A-PUBLIC, A-ATOMIC, P-AUTH, BP22. Scenarios/gates: Q-SEC-01, Q-SEC-09, Q-SEC-10. Fixtures: F-RRA-S0, F-RRA-COMPANY-OTHER, F-RRA-NATIVE.

**Action:** Have the actual original owner of a different synthetic company/organization produce authentic native output, then attempt target BRANCH activation or substitute foreign branch scope in retained source.

**Observable assertions:** Current local activation grant is not company-signing or cross-company authority. Foreign source/scope is refused/unavailable without target activation or disclosure. Error details never release unrelated company terms; no scope is inferred from caller-selected IDs.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-T03-V01 | {"signed_definition":"F-RRA-COMPANY-OTHER","target_branchId":"a3000000-0000-4000-8000-000000000001"} | No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. No unrelated terms disclosed; wrong-company trust/scope cannot apply. |
| RRA-T03-V02 | {"signed_organizationId":"a1000000-0000-4000-8000-000000000002","target_branchId":"a3000000-0000-4000-8000-000000000001"} | No applied result, publication materialization/claim, policy-version claim or pointer advance; previous authentic activation/history and all business effects are unchanged. No unrelated terms disclosed; foreign trust/scope cannot apply. |

## RRA-Z01 — Activation/read/recovery has no business or qualification effects

Layers: **L2/L3/L4**. Requirements: A-PUBLIC, A-ATOMIC, P-AUTH, POL5, OP81, BP5. Scenarios/gates: RET-01, RET-09, RET-10, RET-11, RET-12, RET-13. Fixtures: F-RRA-BUSINESS-CUT, F-RRA-NATIVE, F-RRA-S0, F-RRA-S2.

**Action:** Read complete durable independent business cut before and after each action from a fresh connection. Include original promised-policy literal/identity and an unresolved claim with missing actual receipt/classification evidence.

**Observable assertions:** Exactly zero delta for entitlement/received/returned quantity, original prices/tax/discount/cost/sale/promised-policy bytes, stock/carrying value/ingredients, money/tender/drawer/refund due, customer balance, claim/evidence/deadline and physical-action jobs. Trusted activation neither qualifies a sale nor fills missing evidence or applies blanket denial; documentary artifacts change only on a successful activation.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-Z01-V01 | {"action":"initial_and_replacement_activation"} | All business quantities, stock/value, sales/promised-policy bytes, money/refund/claim/physical-action/customer-balance fields remain identical; only a permitted protected activation transaction may change documentary activation state. Missing qualification evidence remains pending; no positive return/exception qualification. |
| RRA-Z01-V02 | {"action":"ordinary_refusal_or_unknown_trust_hold"} | All business quantities, stock/value, sales/promised-policy bytes, money/refund/claim/physical-action/customer-balance fields remain identical; only a permitted protected activation transaction may change documentary activation state. Missing qualification evidence remains pending; no positive return/exception qualification. |
| RRA-Z01-V03 | {"action":"current_and_history_read"} | All business quantities, stock/value, sales/promised-policy bytes, money/refund/claim/physical-action/customer-balance fields remain identical; only a permitted protected activation transaction may change documentary activation state. Missing qualification evidence remains pending; no positive return/exception qualification. |
| RRA-Z01-V04 | {"action":"same_operation_retry"} | All business quantities, stock/value, sales/promised-policy bytes, money/refund/claim/physical-action/customer-balance fields remain identical; only a permitted protected activation transaction may change documentary activation state. Missing qualification evidence remains pending; no positive return/exception qualification. |
| RRA-Z01-V05 | {"action":"minimal_receipt_after_permission_removal"} | All business quantities, stock/value, sales/promised-policy bytes, money/refund/claim/physical-action/customer-balance fields remain identical; only a permitted protected activation transaction may change documentary activation state. Missing qualification evidence remains pending; no positive return/exception qualification. |

## RRA-H01 — Supported local restart/restore preserves policy history and operation origin

Layers: **L2/L3/L5/L6**. Requirements: A-ATOMIC, BP8, Q7, Q10. Scenarios/gates: REL-04, REL-08, REL-09, Q-DB-09, Q-DB-10, Q-RES-08, Q-RES-09, Q-RES-10. Fixtures: F-RRA-S2, F-RRA-AUTH, F-RRA-NATIVE.

**Action:** Use actual consistent production backup/journal cut for S2, restore only through the supported authorized local recovery path and new admitted identity/fresh sessions. Separately supply a corrupt/truncated protected copy.

**Observable assertions:** A complete valid recovery retains P0/P1 bytes/reference/generation1, current active2, OP0/OP1 results/original actor/permission/time, claims/audit/outbox and business cut; current authority is checked on history/minimal recovery. Approved epoch/routing change does not change original operation payload. Corrupt copy fails without reset/old-state overwrite; no old bearer-session resurrection, private-key cloning, fake zero-loss or new signing.

| Stable variant ID | Exact input/schedule | Expected result |
| --- | --- | --- |
| RRA-H01-V01 | {"snapshot":"authentic consistent S2 local copy","recovery":"approved new admitted identity/fresh session"} | Original current/history/minimal results recover unchanged under current permissions; no reactivation/re-sign/business effects. |
| RRA-H01-V02 | {"snapshot":"truncated or tampered S2 disposable recovery copy"} | Real recovery/storage unavailable; old usable state remains; no false ABSENT/PUBLISHED/applied outcome or destructive reset. |

## Separate required integration/completion obligations

### RRA-OB01 — Real production Master/native/SQLite and admitted RPC

Requirements: A-ACCEPT, OWNER, Q3, Q4, Q9.

All L2/L3 activation/history/minimal-recovery cases use actual production Master, durable SQLite driver, protected same-device adapter and genuine installed native trust. Repeat core initial→replace→history→lost-response→minimal-recovery/denied-content chain on real admitted P2pKit RPC in N0/N1/N2; N3/N4 failures retain original operation/bytes. Synthetic provisioning never claims central registration/distribution. No accepting verifier, caller-appointed root, in-memory repository or generic CRUD substitute qualifies.

### RRA-OB02 — Authentic negative-trust producer remains outstanding

Requirements: A-ATOMIC, A-ACCEPT, P-AUTH.

Current negative/unknown boolean trust can establish only non-durable SOURCE_UNAVAILABLE hold. A durably replayable return.rights.signature_required result requires a separately completed authentic original negative-trust producer and independently specified cases. No pass in this version claims that producer/dependent durable-refusal path is complete.

### RRA-OB03 — Actual runtime boundaries and authentic counter fixture

Requirements: A-ATOMIC, Q7, Q10.

Executor maps the logical atomic component failures to all meaningful real write/commit/response boundaries without weakening cases. Physical shutdown/fsync and active-MAX authenticated fixture availability are separate limitations: L1 overflow or corrupt-pointer refusal is not genuine L2 active-counter exhaustion evidence. Record unrun concrete variants instead of forging protected producers/history.

### RRA-OB04 — Platform/device/owner acceptance remains separate

Requirements: OWNER, Q4, Q7, Q9, Q10.

Run relevant production drivers/native authority on Windows/macOS/Android/iPhone/iPad Master/client roles and genuine native signing providers; physical iPhone/iPad/lifecycle/power/backup evidence needs actual devices. Normal pure or simulator checks do not qualify hardware. All unexecuted platforms/network/runtime layers remain NOT_RUN; central work and owner acceptance remain separately held/unclaimed.

### RRA-OB05 — Transaction-backed return qualification and business workflows remain required

Requirements: P-AUTH, POL5, OP81, OWNER.

Activation does not join original sale/portion/promised policy, protected category/reason, current rights or actual customer received quantity/time/timezone. Missing evidence remains pending; same-selling-branch entitlement/inspection/actual refund/original allocations and continuing remedies remain separate required return scope. This bounded documentary activation design neither enables positive qualification nor closes the complete RET/CFG scenarios alone.

## Owner decisions and contract limits

No owner decision blocks this bounded activation freeze. Observable contract clarifications specify string-valued signedPublication, strict outer request/query/results, exact immutable attribution/reference fields and SHA-256 over LF-terminated domain + canonical definition. Existing kernel error names and physical/counter-fixture capabilities are not replaced with invented interfaces.

A qualified negative-trust producer, genuine production/native/RPC execution, applicable runtime counter/physical recovery fixtures and transaction-backed positive return qualification remain incomplete/unverified until separately fulfilled. These are verification/development obligations, not permission requests or passing tests.
