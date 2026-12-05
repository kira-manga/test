# Local serial registration — cases and finite variants

Frozen version: **local-serial-registration-v1**. All case/variant/journey execution is
**NOT_RUN**; every production target/native success prerequisite is
**UNBOUND**. Exact original/native inputs are not manufactured by this packet.

A case oracle applies to every listed variant. Variant-specific expectations
are additional, not replacements. `CONDITIONAL_POSITIVE` is a mandatory
positive expectation only after genuinely binding its prerequisites; before
then it is unrun/unbound. Other variants do not assert an exact implementation
error enum or invalidity precedence. ZERO is the complete independent business
delta vector in `fixtures.json`; administrative effects remain separately checked.

## Requirement and target indexes

Source keys below resolve to exact original documents/sections or the
expressly assigned D1 clauses in `fixtures.json.sources`. LF-CAT-06 is only
a current coverage label with unavailable original source, not an original ID.

| Target | Required observable boundary (all UNBOUND) |
| --- | --- |
| RT-01 | Authorized catalog lookup and serial-registration draft navigation |
| RT-02 | Genuine original local company/native serial-authority designation and completion |
| RT-03 | Own actual original company-native head authentication |
| RT-04 | Native registration signing/completion and exact-original inspection |
| RT-05 | Separate protected Master registration activation with current employee and CAS |
| RT-06 | Authorized current catalog/SKU/native-membership inspection |
| RT-07 | Protected original-operation result lookup and same-original resubmission |
| RT-08 | Client durable pending-original navigation, Back/logout/restart and account isolation |
| RT-09 | Protected serial identity/history and applicable stock/custody/return reads |
| RT-10 | Actual native persistence, consistent recovery and lifecycle boundary |
| RT-11 | Explicit receiving/inspection release with original serial evidence |
| RT-12 | Current Master permission/session/device/writer activation or revocation |

## Cases

### LSR-01 — Scoped local origin; allocation or absence is not serial authority

- Sources: C-6, B-2.3, B-4.5, T-11, D1-A, D1-D, O-INDEPENDENT.
- Gates: Q-SEC-01, Q-SEC-09.
- Fixtures: F-LSR-SCOPE, F-LSR-IDENTITY, F-LSR-BUSINESS.
- Required targets: RT-01, RT-02, RT-05, RT-06 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Prepare the named scope/origin variant without inventing native proof.
2. Request designation/registration and a separate protected activation if the UI permits it.
3. Inspect native-origin qualification and current activated catalog independently.

**Invariant assertions for every variant**

- Missing/unproved authority never yields qualified serial activation or a company-wide uniqueness claim.
- A branch purchase/code allocation, permission, company ID or local pre-check is not the D1 completed origin.
- Refusal or an explicitly unqualified pending state is acceptable where the contract does not select a UI/error subtype; success/qualified/active is not.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-01.a — No serial-authority origin | {"authority_origin":"ABSENT"} | No qualified activation; retained draft/pending state is visibly unqualified. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-01.b — Branch allocation only | {"evidence":"BRANCH_ALLOCATION_ONLY"} | No qualified activation or substitution of allocation for qualified serial namespace. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-01.c — Locally asserted founding/company identity | {"evidence":"REQUESTED_IDS_AND_CLAIM_ONLY"} | Matching requested IDs do not establish genuine original local founding or issuer authority. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-01.d — Origin prepared but not completed | {"authority_origin":"PREPARATION_ONLY"} | Preparation is not completed authority and cannot qualify any consumer. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-01.e — Imported/external/central company | {"company_kind":"IMPORTED_EXTERNAL_OR_CENTRAL"} | D1 local routing is not an imported/central-company registration pass; positive lane unsupported/UNBOUND. Business delta ZERO; NOT_RUN. | UNSUPPORTED_OPEN; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-01.f — Another branch proposes its own issuer | {"issuer":"INDEPENDENT_SECOND_BRANCH_ISSUER"} | No second/independent branch authority is granted. Other-branch positive namespace use remains unsupported/UNBOUND. Business delta ZERO; NOT_RUN. | UNSUPPORTED_OPEN; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-02 — One permanent root-endorsed authority, including uncertain preparation

- Sources: B-2.1, B-2.3, B-5.2, B-5.3, B-7, D1-A.
- Gates: Q-RES-01, Q-RES-02, Q-DB-03, Q-DB-04.
- Fixtures: F-LSR-SCOPE, F-LSR-AUTH, F-LSR-PENDING.
- Required targets: RT-02, RT-04, RT-07, RT-10 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Use the genuine original company-native designation boundary where bound.
2. Apply the reservation/completion/uncertainty variant and attempt a second designation.
3. Recover the same original designation and independently inspect the permanent reserved issuer and completion state.

**Invariant assertions for every variant**

- Exactly one issuer is permanently reserved, including an uncertain first preparation; absence of a reply is not release/reallocation.
- Only a separately completed immutable root-endorsed origin can qualify registration consumers.
- No reassignment, replacement, independent issuer or mutable founding/company/issuer identity is accepted.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-02.a — Actual original head receives the sole completed origin | {"designation":"ACTUAL_ORIGINAL_NATIVE_HEAD"} | With genuine founding/root endorsement, complete one immutable exact-bound origin and permanently reserve that one authority. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-LOCAL-FOUNDING, PRQ-NATIVE-HEAD-AUTH (bindings UNBOUND) |
| LSR-02.b — Second different issuer after completion | {"second_designation":"DIFFERENT_ISSUER"} | Reject the second authority; preserve the exact completed first origin. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN (bindings UNBOUND) |
| LSR-02.c — Second issuer after uncertain preparation | {"first_preparation":"OUTCOME_UNKNOWN","second_designation":"DIFFERENT_ISSUER"} | Do not free the reserved authority or accept a second issuer; recover only the original preparation. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-LOCAL-FOUNDING, PRQ-NATIVE-FAILURES; FS-RESERVATION-UNKNOWN (bindings UNBOUND) |
| LSR-02.d — Same original designation retry | {"retry":"SAME_ORIGINAL_OPERATION_AND_BINDING"} | Resolve the one original reservation/completion without another authority or changed identity. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-LOCAL-FOUNDING, PRQ-NATIVE-FAILURES; FS-RESERVATION-UNKNOWN (bindings UNBOUND) |
| LSR-02.e — Issuer reassignment/replacement | {"change":"REPLACE_RESERVED_HEAD_OR_ISSUER"} | Refuse reassignment/replacement; original reserved identity is permanent. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN (bindings UNBOUND) |
| LSR-02.f — Root endorsement absent/incomplete | {"root_endorsement":"ABSENT_OR_INCOMPLETE"} | No completed qualified authority origin and no qualified registration consumption. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-02.g — Same issuer with changed founding/company binding | {"change":"FOUNDING_OR_COMPANY_IDENTITY"} | Refuse changed immutable origin binding even when issuer identity text matches. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN (bindings UNBOUND) |

### LSR-03 — Every consumer requires genuine namespace and exact completed originals

- Sources: B-2.2, B-4.5, B-5.2, D1-A, D1-B, D1-D.
- Gates: Q-SEC-01, Q-SEC-09, Q-DB-02.
- Fixtures: F-LSR-IDENTITY, F-LSR-HISTORY, F-LSR-SKU.
- Required targets: RT-04, RT-05, RT-06, RT-09 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Where available, obtain a genuine native completed origin/registration for the baseline; otherwise mark that prerequisite UNBOUND.
2. Replace only the specified membership/original observation with the invalid candidate; do not construct an accepting proof.
3. Try signing/completion, separate activation and fresh consuming use through protected production paths.

**Invariant assertions for every variant**

- Equal DTO fields, an isolated signature or matching company IDs never substitute for genuine namespace and exact completed original membership.
- No invalid candidate becomes qualified/active or creates stock/invoice/money.
- Known valid originals and original serial/custody history remain intact; proof failure is not destructive reset.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-03.a — DTO with equal fields only | {"replacement":"EQUAL_FIELDS_DTO_ONLY"} | Refuse qualified consumption despite all displayed fields matching the claimed original. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-03.b — Signature only | {"replacement":"SIGNATURE_ONLY_NO_EXACT_COMPLETED_ORIGINAL"} | Refuse qualified consumption; signature presence is not native namespace/original membership. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-03.c — Company-ID equality only | {"replacement":"MATCHING_COMPANY_ID_ONLY"} | Refuse qualified consumption; equality of company identifiers grants nothing. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-03.d — Foreign/unbound namespace | {"replacement":"FOREIGN_OR_UNBOUND_NATIVE_NAMESPACE"} | Refuse qualification under this company origin; do not adopt foreign/imported namespace as D1 authority. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-03.e — Incomplete registration publication | {"replacement":"PREPARED_NOT_COMPLETED_REGISTRATION"} | Incomplete registration is not an exact completed original and cannot activate/use. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-03.f — Genuine namespace but wrong completed original | {"replacement":"DIFFERENT_COMPLETED_REGISTRATION"} | Refuse the mismatched original; matching namespace alone is insufficient. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-03.g — Genuine exact completed originals | {"replacement":"NONE_GENUINE_NATIVE_ORIGINALS"} | With all genuine current prerequisites, exact namespace/original membership can qualify; no DTO fallback is used. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |

### LSR-04 — Exactly one nonempty serial per whole positive unit

- Sources: A-CAT04, A-CAT08, A-PUR06, C-6, B-2.1, B-4.3, P-4, D1-D.
- Gates: Q-SEC-07, Q-DB-03.
- Fixtures: F-LSR-IDENTITY, F-LSR-SKU, F-LSR-BUSINESS.
- Required targets: RT-01, RT-04, RT-05, RT-11 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Enter the exact decimal quantity and serial array shown for the variant.
2. Perform capability/input validation and attempt protected activation/receiving release without bypassing qualified authority.
3. Read current valid catalog, custody/sellable stock and rejection details independently.

**Invariant assertions for every variant**

- Reject every nonpositive/fractional quantity, missing/empty serial, count mismatch or repeated exact serial in one multiunit input.
- Do not silently round quantities, invent serials, trim leading zeros or convert codes to numbers.
- A whole-unit/cardinality-eligible input is not namespace, signing, membership, time or activation authority; absent native prerequisites remain UNBOUND.
- Invalid inputs do not activate invalid catalog capabilities or release sellable stock; original usable catalog/custody remains intact.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-04.a — Zero units | {"quantity":"0","serial_codes":[],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.b — Negative units | {"quantity":"-1","serial_codes":["000AbC-07"],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.c — One half unit | {"quantity":"0.5","serial_codes":["000AbC-07"],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.d — One and a half units | {"quantity":"1.5","serial_codes":["000AbC-07","000AbC-08"],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.e — One plus one millionth | {"quantity":"1.000001","serial_codes":["000AbC-07"],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.f — Missing required serial | {"quantity":"1","serial_codes":[],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.g — Empty required serial | {"quantity":"1","serial_codes":[""],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.h — Too few serials | {"quantity":"2","serial_codes":["000AbC-07"],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.i — Too many serials | {"quantity":"1","serial_codes":["000AbC-07","000AbC-08"],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.j — Duplicate exact serial in two units | {"quantity":"2","serial_codes":["000AbC-07","000AbC-07"],"numeric_and_cardinality_eligible":false} | Reject invalid serial quantity/identity before activation or sellable release; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.k — One whole unit | {"quantity":"1","serial_codes":["000AbC-07"],"numeric_and_cardinality_eligible":true} | Numeric and cardinality eligibility only: exactly 1 distinct nonempty serials for 1 whole units. Qualified registration/activation still requires genuine native prerequisites. Business delta ZERO; NOT_RUN. | INPUT_ELIGIBLE_ONLY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.l — Two whole units | {"quantity":"2","serial_codes":["000AbC-07","000AbC-08"],"numeric_and_cardinality_eligible":true} | Numeric and cardinality eligibility only: exactly 2 distinct nonempty serials for 2 whole units. Qualified registration/activation still requires genuine native prerequisites. Business delta ZERO; NOT_RUN. | INPUT_ELIGIBLE_ONLY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-04.m — Three whole units | {"quantity":"3","serial_codes":["000AbC-07","000AbC-08","000AbC-09"],"numeric_and_cardinality_eligible":true} | Numeric and cardinality eligibility only: exactly 3 distinct nonempty serials for 3 whole units. Qualified registration/activation still requires genuine native prerequisites. Business delta ZERO; NOT_RUN. | INPUT_ELIGIBLE_ONLY; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-05 — Exact code and serialId permanent uniqueness across all SKUs in one authority namespace

- Sources: A-CAT04, C-6, B-2.1, B-2.3, B-4.5, D1-B.
- Gates: Q-RES-01, Q-RES-02, Q-DB-03.
- Fixtures: F-LSR-IDENTITY, F-LSR-DISTINCT, F-LSR-HISTORY.
- Required targets: RT-04, RT-05, RT-09 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. First obtain the genuinely completed baseline registration in its actual D1 authority namespace; no synthetic active seed substitutes.
2. Request the new identity variant, using a fresh operation/publication only where semantically appropriate.
3. Inspect permanent identity membership and exact raw codes across both SKUs, with concurrent duplicate paths where applicable.

**Invariant assertions for every variant**

- Within this one actual authority namespace, exact code and serialId each remain permanently unique across SKUs, not per SKU.
- A legal successor is the same permanent registration identity, not an allocation of its serial/code to a second identity.
- Case and leading zeros are exact identity. A search-normalization key cannot collapse, rewrite or reassign that D1 identity.
- No global/inter-namespace/other-branch uniqueness pass is inferred from this scoped contract.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-05.a — Same exact code; fresh serialId; same SKU | {"code":"000AbC-07","serial_id":"FRESH","sku":"SAME"} | Reject the second identity: exact code already permanently belongs to the original registration. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-05.b — Same exact code on another SKU | {"code":"000AbC-07","serial_id":"FRESH","sku":"OTHER"} | Reject across SKUs; uniqueness is not per SKU. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-05.c — Same serialId; different code | {"serial_id":"ORIGINAL","code":"000AbC-08","sku":"SAME"} | Reject the second identity: serialId is permanent even with a different code. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-05.d — Same serialId on another SKU | {"serial_id":"ORIGINAL","code":"000AbC-08","sku":"OTHER"} | Reject across SKUs; another code/SKU does not free or reassign serialId. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-05.e — Same serial/code assigned to another SKU | {"serial_id":"ORIGINAL","code":"000AbC-07","sku":"OTHER"} | Reject changed SKU identity; preserve original serial/code/SKU binding. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-05.f — Distinct case with fresh identity | {"serial_id":"FRESH","code":"000abc-07","sku":"OTHER"} | Under genuine qualified prerequisites, exact case makes this a different code; a fresh serialId/registration may qualify without altering 000AbC-07. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-05.g — Distinct leading-zero string with fresh identity | {"serial_id":"FRESH","code":"0AbC-07","sku":"OTHER"} | Under genuine qualified prerequisites, 0AbC-07 differs from 000AbC-07; preserve both raw identities without numeric/zero folding. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-05.h — Same string in a different/imported namespace | {"namespace":"OTHER_OR_IMPORTED","code":"000AbC-07"} | Inter-namespace/other-branch positive policy is unsupported/UNBOUND, not a guessed uniqueness pass or accepted local authority. Business delta ZERO; NOT_RUN. | UNSUPPORTED_OPEN; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-06 — Permanent identity tuple, exact raw representation and predecessor history

- Sources: C-6, B-2.1, B-2.2, B-4.3, B-4.5, P-6, D1-B, D1-C.
- Gates: Q-DB-02, Q-RES-09.
- Fixtures: F-LSR-IDENTITY, F-LSR-DISTINCT, F-LSR-HISTORY.
- Required targets: RT-01, RT-04, RT-05, RT-09, RT-10 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Read the genuine completed identity tuple and original history if bound, including raw code/SKU/barcode values.
2. Attempt the named in-place/successor change through every exposed protected path, including import/edit/direct request.
3. Reload through a fresh connection and permitted UI in Arabic and English; compare exact original bytes/values and history.

**Invariant assertions for every variant**

- registrationId, serialId, exact code, SKU identity and authority namespace never change across successors.
- Exact code 000AbC-07, SKU code 000SKU-AbC and barcode 00012345 retain case/leading zeros; updating display name is not permission to change identity.
- No deletion, expiry, disablement, failed successor or recovery releases identities or mutates earlier completed originals/posted receipt provenance.
- Existing stock/receipt/sold-serial/return-entitlement facts are preserved, not guessed from an absent successful fixture.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-06.a — Change stable registrationId | {"change":"registrationId"} | Refuse a changed permanent registration identity; retain original history. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-06.b — Change serialId | {"change":"serialId"} | Refuse serialId replacement even when code/SKU stay equal. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-06.c — Change only code case | {"old_code":"000AbC-07","new_code":"000abc-07"} | Refuse changing this identity code; exact original case remains 000AbC-07. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-06.d — Strip leading zeros | {"old_code":"000AbC-07","new_code":"0AbC-07"} | Refuse changing this identity code; leading zeros are permanent raw identity. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-06.e — Change SKU or namespace | {"change":"SKU_OR_AUTHORITY_NAMESPACE"} | Refuse cross-SKU/namespace successor or in-place rewrite; original binding persists. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-06.f — Expiry/archive attempts reuse | {"change":"REUSE_EXPIRED_OR_ARCHIVED_IDENTITY"} | Refuse reassignment/reuse; permanent identity is not released by expiry/archive. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-06.g — Draft raw-value round trip without claiming completion | {"raw":["000AbC-07","000SKU-AbC","00012345"],"views":["Arabic","English","restart"]} | Exact raw strings survive draft serialization/persistence/presentation; no qualified original or activation is fabricated. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-07 — Successor keeps registrationId and uses a fresh publication with exact predecessor +1

- Sources: B-2.1, B-5.2, B-7, D1-B, D1-C, D1-D.
- Gates: Q-RES-01, Q-RES-02, Q-DB-03.
- Fixtures: F-LSR-SUCCESSOR, F-LSR-IDENTITY, F-LSR-SKU, F-LSR-TIME.
- Required targets: RT-04, RT-05, RT-06, RT-09 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Establish genuine completed publications through revision 3; symbolic fixture values alone are not predecessor proof.
2. Submit the successor variant with stable registration tuple and inspect exact native predecessor/current Master CAS.
3. Read the completed/activated successor and all old originals independently.

**Invariant assertions for every variant**

- A valid successor retains registrationId/serialId/code/SKU/namespace, has a fresh publicationId and uses the exact immediate completed predecessor.
- For the declared predecessor revision 3, the only next completed revision is 4 (3 + 1); skipped/stale/same revisions are not successors.
- Only qualification interval or a genuinely later native publication of the same SKU may change, with current Master CAS and qualified SKU membership.
- Earlier completed publication originals remain immutable; an incomplete preparation or equal DTO is not predecessor authority.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-07.a — Change interval only with genuine immediate predecessor | {"stable_registration_id":true,"fresh_publication_id":true,"predecessor_revision":"3","successor_revision":"4","changed_field":"QUALIFICATION_INTERVAL"} | With genuine current prerequisites, complete/activate one legal successor revision 4; preserve revision 3 and the permanent identity. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-07.b — Pin later publication of same SKU | {"changed_field":"LATER_SAME_SKU_PUBLICATION","predecessor_revision":"3","successor_revision":"4"} | With actual qualified later same-SKU native publication and current CAS, permit this legal successor; permanent SKU/serial identity stays unchanged. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-07.c — Reuse predecessor publicationId | {"publication_id":"SAME_AS_PREDECESSOR"} | Reject successor publication identity reuse; each successor needs a fresh publicationId. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-07.d — Use an older completed ancestor | {"predecessor_revision":"2","successor_revision":"3","current_completed_revision":"3"} | Reject stale predecessor/current CAS; do not branch history or overwrite current completed revision 3. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-07.e — Use incomplete or DTO predecessor | {"predecessor":"PREPARED_ONLY_OR_EQUAL_DTO"} | Reject; predecessor must be the exact immediate completed native original. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-07.f — Skip or repeat next revision | {"current_completed_revision":"3","attempted_successor_revisions":["3","5"]} | Reject both revision 3 and 5 as next successors; exact next completed revision is 4. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-07.g — Change SKU rather than same-SKU publication | {"changed_field":"DIFFERENT_SKU"} | Reject permanent SKU change even if another SKU is serialized/active. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-07.h — Missing/stale current Master CAS | {"CAS":"ABSENT_OR_STALE"} | No activation/overwrite under missing/stale current expected state; preserve completed originals and refresh/recover explicitly. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |

### LSR-08 — Fresh qualification uses actual qualified time and a half-open interval; expiry preserves facts

- Sources: B-2.1, B-4.5, B-7, C-6, P-6, D1-B, D1-C.
- Gates: Q-RES-12, Q-RES-09, Q-DB-02.
- Fixtures: F-LSR-TIME, F-LSR-HISTORY, F-LSR-IDENTITY.
- Required targets: RT-05, RT-06, RT-09, RT-10 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Obtain genuine completed registration and qualified actual authoritative time, or leave those prerequisites UNBOUND.
2. Attempt a fresh activation/use at each exact interval observation; separately examine prior immutable facts after expiry.
3. Change Client wall time/hints without changing actual authoritative time and recheck qualification.

**Invariant assertions for every variant**

- Fresh activation/use is qualified exactly when validFrom <= actual authorized authoritative time and validUntil is absent or actual time < validUntil.
- Unknown/unqualified actual time grants nothing; Client wall clock, request timestamps or display equality are not authoritative time.
- Expiry blocks fresh qualification but does not reassign code/serialId, erase originals or rewrite historical stock/invoice/sale/return facts.
- Native actual time source/precision is UNBOUND; these exact UTC fixture instants are interval inputs, not a fabricated qualified clock.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-08.a — Before validFrom | {"valid_from":"2031-04-05T12:00:00Z","valid_until":"2031-04-05T13:00:00Z","actual_time_if_genuinely_qualified":"2031-04-05T11:59:59Z","interval_eligible":false} | Interval condition is false; no fresh qualified activation/use, and historical facts/identity remain unchanged. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-08.b — Exactly validFrom | {"valid_from":"2031-04-05T12:00:00Z","valid_until":"2031-04-05T13:00:00Z","actual_time_if_genuinely_qualified":"2031-04-05T12:00:00Z","interval_eligible":true} | Interval condition is true; with all genuine current prerequisites, permit fresh qualified activation/use. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-08.c — Inside interval | {"valid_from":"2031-04-05T12:00:00Z","valid_until":"2031-04-05T13:00:00Z","actual_time_if_genuinely_qualified":"2031-04-05T12:30:00Z","interval_eligible":true} | Interval condition is true; with all genuine current prerequisites, permit fresh qualified activation/use. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-08.d — Exactly validUntil | {"valid_from":"2031-04-05T12:00:00Z","valid_until":"2031-04-05T13:00:00Z","actual_time_if_genuinely_qualified":"2031-04-05T13:00:00Z","interval_eligible":false} | Interval condition is false; no fresh qualified activation/use, and historical facts/identity remain unchanged. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-08.e — After validUntil | {"valid_from":"2031-04-05T12:00:00Z","valid_until":"2031-04-05T13:00:00Z","actual_time_if_genuinely_qualified":"2031-04-05T13:00:01Z","interval_eligible":false} | Interval condition is false; no fresh qualified activation/use, and historical facts/identity remain unchanged. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-08.f — No validUntil, after validFrom | {"valid_from":"2031-04-05T12:00:00Z","valid_until":null,"actual_time_if_genuinely_qualified":"2031-04-05T13:00:01Z","interval_eligible":true} | Interval condition is true; with all genuine current prerequisites, permit fresh qualified activation/use. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-08.g — Unknown actual time | {"actual_time":"UNKNOWN","client_hint":"2031-04-05T12:30:00Z"} | No fresh qualified activation/use; a Client hint cannot repair unknown actual authoritative time. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-08.h — Unqualified actual time source | {"actual_time_source":"UNQUALIFIED","displayed_time":"2031-04-05T12:30:00Z"} | No fresh qualification even when a displayed timestamp is inside the interval. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-08.i — Expiry with prior genuine facts | {"actual_time":"2031-04-05T13:00:01Z","prior_fact_state":"GENUINELY_COMMITTED"} | Deny fresh qualification; preserve exact prior originals, serial identity, sold/receipt/custody facts and remaining entitlements without expiry-driven stock rewrite. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-ACTUAL-TIME, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |

### LSR-09 — Own actual original native-head signing is separate from branch employee authority

- Sources: C-1, B-2.2, B-4.2, B-5.2, P-1, D1-A, D1-D.
- Gates: Q-SEC-01, Q-SEC-05, Q-SEC-09.
- Fixtures: F-LSR-AUTH, F-LSR-IDENTITY, F-LSR-SCOPE, F-LSR-BUSINESS.
- Required targets: RT-03, RT-04, RT-05, RT-09 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Use the specified genuine or missing native-head authentication state; do not manufacture a native identity or proof.
2. Request registration signing/completion, without issuing a separate Master activation or receiving/invoice/payment command.
3. Independently inspect the completed/endorsed administrative original, active catalog, original actor and the business non-effect vector.

**Invariant assertions for every variant**

- Only the one actual original company-native head/issuer using its own real head authentication can sign in this D1 origin.
- Branch grants, role names, shared human identity, service credentials or claimed head IDs do not substitute for native head authentication.
- Successful signing/registration is an administrative original, not automatic Master activation and not stock, invoice, debt, payment or cash movement.
- Native-head signer attribution and original requesting employee attribution stay truthful and separate; no actor/cash-custody switch.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-09.a — Genuine own original native-head authentication | {"head_auth":"ACTUAL_OWN_ORIGINAL_NATIVE_HEAD","separate_master_activation":false} | With genuine completed origin and own native-head authentication, sign/complete the registration original only; no automatic activation and business delta ZERO. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-HEAD-AUTH, PRQ-NATIVE-SKU (bindings UNBOUND) |
| LSR-09.b — Branch activation/administer grant only | {"head_auth":"ABSENT","branch_grant":"CATALOG_ACTIVATE/ADMINISTER"} | Refuse native-head signing; branch activation/administer authority is not head signing authority. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-09.c — Same human signed in only as branch employee | {"head_auth":"ABSENT","same_human_link":true} | Refuse native-head signing; a directory/human link does not authenticate the native head. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-09.d — Claimed matching head ID without real head authentication | {"head_auth":"CLAIMED_ID_ONLY"} | Refuse signing; claimed identity equality grants nothing. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-09.e — Another native head/issuer | {"head_auth":"OTHER_COMPANY_OR_REPLACEMENT_HEAD"} | Refuse signing under the permanently reserved original authority; no replacement/reassignment. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN (bindings UNBOUND) |
| LSR-09.f — Revoked/invalid native-head authentication | {"head_auth":"REVOKED_OR_INVALID"} | Refuse signing with invalid actual native-head authentication; do not default to a branch approver. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-09.g — Real own head auth but branch activation permission revoked | {"head_auth":"ACTUAL_OWN_ORIGINAL_NATIVE_HEAD","branch_activation_grant":"REVOKED"} | With genuine native origin/authentication, head signing remains a separate native act; it grants no branch activation. Master activation is denied under revoked employee authority; business delta ZERO. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-HEAD-AUTH, PRQ-NATIVE-SKU (bindings UNBOUND) |
| LSR-09.h — Sign while goods are physically held | {"separate_receiving_or_invoice_or_payment":false,"physically_held_units":"2"} | Even a genuinely completed signature/registration leaves the two held units, zero sellable stock and EGP 125000 minor-unit drawer cash unchanged; no invoice/debt/payment is inferred. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-HEAD-AUTH, PRQ-NATIVE-SKU, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |

### LSR-10 — Separate activation requires current local employee, genuine serialized SKU and native originals

- Sources: A-CAT08, C-1, C-6, B-4.3, B-5.2, D1-B, D1-C, D1-D, O-MASTER.
- Gates: Q-SEC-05, Q-SEC-06, Q-SEC-09, Q-DB-03.
- Fixtures: F-LSR-AUTH, F-LSR-SKU, F-LSR-IDENTITY, F-LSR-TIME, F-LSR-HISTORY.
- Required targets: RT-04, RT-05, RT-06, RT-12 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Obtain genuine completed namespace/registration/SKU originals where required; do not equate DTO/signature presence with membership.
2. Make an explicit separate Master activation request using current employee authority and expected current Master state.
3. Read current qualified activation, prior usable catalog, native membership and original result from fresh independent views.

**Invariant assertions for every variant**

- Signing and activation are separate; no signature/head identity alone publishes an operational activation.
- Activation requires current local employee/session/device/writer authority for CATALOG_ACTIVATE/ADMINISTER under the activated policy, not a cached grant.
- The SKU must actually be qualified, active, serialized and whole-unit, with genuine exact native SKU/registration membership and valid actual-time qualification.
- Invalid candidates never replace the prior valid catalog; registration activation does not create physical stock/invoice/payment effects.
- When every genuine positive prerequisite is bound, a legal activation must succeed once: blanket refusal is not a passing positive case.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-10.a — All genuine prerequisites and explicit current activation | {"head_registration_original":"GENUINELY_COMPLETED","current_employee_activation_authority":"VALID","separate_activation":true} | Apply one qualified activation through current Master CAS, return its durable original result and preserve immutable originals; business delta ZERO. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-10.b — Signature only; no explicit activation | {"head_signature":"PRESENT","separate_activation":false} | No Master activation is inferred from signing or registration completion; business delta ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-10.c — Authorized local employee is not the native head | {"employee":"CURRENT_AUTHORIZED_LOCAL_EMPLOYEE_NOT_HEAD","native_originals":"GENUINELY_COMPLETED"} | With all genuine prerequisites and the scoped current activation grant, allow separate activation by the employee without switching them to native-head identity. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER (bindings UNBOUND) |
| LSR-10.d — No local employee/session | {"employee":"ABSENT"} | No protected Master activation; native origin/head proof does not replace a current local employee. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-10.e — Only stale cached activation permission | {"grant":"CLIENT_CACHE_ONLY_MASTER_REVOKED"} | Deny fresh activation under current Master state; missed notifications or ACKs grant nothing. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION; FS-REVOKE-FIRST (bindings UNBOUND) |
| LSR-10.f — Actual SKU inactive | {"sku_active":false} | Reject activation for inactive SKU; preserve previous usable catalog. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU (bindings UNBOUND) |
| LSR-10.g — SKU not serialized or permits fractional serial units | {"sku":"NON_SERIALIZED_OR_FRACTIONAL_SERIAL_CAPABILITY"} | Reject invalid capability/eligibility before activation; existing valid catalog remains usable. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-10.h — Matching SKU DTO without native membership | {"sku_evidence":"MATCHING_DTO_ONLY"} | Reject; active/serialized DTO fields alone are not actual qualified native SKU membership. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-10.i — Wrong native SKU publication/original | {"sku_evidence":"DIFFERENT_EXACT_NATIVE_PUBLICATION"} | Reject wrong original/publication membership; do not silently pin a different SKU or stale publication. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-10.j — Registration original incomplete or unqualified | {"registration_evidence":"INCOMPLETE_OR_UNQUALIFIED"} | No activation under incomplete/unqualified namespace/registration, even when employee and SKU DTO appear valid. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-10.k — Genuine head auth but no current branch activation grant | {"head_auth":"GENUINE","employee_activation_grant":"ABSENT"} | Deny protected Master activation; native head authentication is not branch employee authority. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-NATIVE-HEAD-AUTH (bindings UNBOUND) |
| LSR-10.l — Invalid candidate with genuine prior usable catalog | {"candidate":"INVALID_FRACTIONAL_SERIAL","prior_catalog":"GENUINELY_VALID"} | Reject candidate before activation; authorized reads/use of the prior valid catalog remain available and unchanged. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |

### LSR-11 — Current Master authority and scope defeat stale grants and identity shortcuts

- Sources: C-1, B-2.2, B-5.2, B-5.4, B-8, Q-2, Q-9, O-MASTER, D1-D.
- Gates: Q-SEC-01, Q-SEC-03, Q-SEC-04, Q-SEC-06, Q-SEC-09, Q-DB-05.
- Fixtures: F-LSR-AUTH, F-LSR-SCOPE, F-LSR-PENDING.
- Required targets: RT-05, RT-06, RT-07, RT-12 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N3, N4, N5, N6, N7; platform/device execution NOT_RUN.

**Actions**

1. Use a direct protected request with the indicated wrong/current-authority state, not only a disabled UI button.
2. Keep an earlier cached Client grant/RPC connection while applying authoritative revocation or requested wrong scope.
3. Observe fresh-operation denial, permitted error detail, isolated private state and separately scoped historical-result recovery.

**Invariant assertions for every variant**

- Fresh activation/protected access needs actual current admitted device, enabled local employee, valid session, activated permission and active writer.
- Company admin, service identity, cached role, stale RPC connection or notification acknowledgement does not confer local employee authority.
- Cross-tenant/environment/branch identifiers are not trusted merely because they parse or match an unrestricted cached record.
- Fresh denial never rewrites a prior original result. Historical lookup requires a separate current caller-authorized route, not resurrected old tokens.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-11.a — Account Disabled | {"current_authority_state":"ACCOUNT_DISABLED","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.b — Session Expired | {"current_authority_state":"SESSION_EXPIRED","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.c — Session Revoked | {"current_authority_state":"SESSION_REVOKED","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.d — Permission Denied | {"current_authority_state":"PERMISSION_DENIED","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.e — Device Unadmitted | {"current_authority_state":"DEVICE_UNADMITTED","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.f — Device Retired | {"current_authority_state":"DEVICE_RETIRED","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.g — Writer Not Active | {"current_authority_state":"WRITER_NOT_ACTIVE","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.h — Wrong Branch | {"current_authority_state":"WRONG_BRANCH","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.i — Wrong Company | {"current_authority_state":"WRONG_COMPANY","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.j — Wrong Organization | {"current_authority_state":"WRONG_ORGANIZATION","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.k — Wrong Environment | {"current_authority_state":"WRONG_ENVIRONMENT","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.l — Central Human Without Local Employee | {"current_authority_state":"CENTRAL_HUMAN_WITHOUT_LOCAL_EMPLOYEE","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-11.m — Service Without Employee | {"current_authority_state":"SERVICE_WITHOUT_EMPLOYEE","client_cache":"EARLIER_VALID_GRANT"} | Deny the unauthorized fresh protected operation without qualified activation, business mutation or unrestricted private data. Preserve originals for explicitly authorized recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-12 — Exact completed content cannot be edited under an old signing/original reference

- Sources: C-1, B-2.1, B-4.2, B-5.1, B-5.2, D1-B, D1-C, D1-D.
- Gates: Q-SEC-05, Q-SEC-09, Q-RES-02.
- Fixtures: F-LSR-IDENTITY, F-LSR-SUCCESSOR, F-LSR-TIME, F-LSR-HISTORY.
- Required targets: RT-04, RT-05, RT-09 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Where bound, capture the genuine exact completed native original before any candidate edit.
2. Change only the named semantic content while retaining the old original/signing reference.
3. Attempt completion/activation; inspect rejection, prior originals and current Master state independently.

**Invariant assertions for every variant**

- An old completed original/signing reference authorizes only its exact completed content and scope.
- Changing permanent tuple is prohibited; changing legal interval or same-SKU publication requires a fresh legal successor, exact predecessor and current CAS.
- No mutable accepting default, recomputed fabricated proof or last-write-wins can repair changed content.
- Prior originals, actor attribution and the ZERO business vector remain intact.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-12.a — Change code or serialId after signing | {"changed_semantic_field":"CODE_OR_SERIAL_ID"} | Reject immutable identity/content mismatch under the old original. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-12.b — Change company/namespace/SKU scope | {"changed_semantic_field":"COMPANY_NAMESPACE_OR_SKU"} | Reject scope/permanent-binding mismatch; no cross-scope native consumption. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-12.c — Change publicationId or revision | {"changed_semantic_field":"PUBLICATION_ID_OR_REVISION"} | Reject using old original as proof of a different publication/revision. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-12.d — Change exact predecessor | {"changed_semantic_field":"COMPLETED_PREDECESSOR"} | Reject old proof on changed predecessor; no history branching. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-12.e — Change qualification interval | {"changed_semantic_field":"VALID_FROM_OR_VALID_UNTIL"} | Do not accept edited interval under old original; only a fresh legal successor can update it. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-12.f — Change pinned same-SKU publication | {"changed_semantic_field":"PINNED_SKU_PUBLICATION"} | Do not accept edited publication under old original; later same-SKU pin requires a fresh completed successor/current CAS. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU (bindings UNBOUND) |
| LSR-12.g — Partial content/proof missing | {"changed_semantic_field":"MISSING_BOUND_CONTENT_OR_ORIGINAL"} | Fail closed; missing proof/content is not an accepting historical/native default. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-13 — Save original operation and attribution durably before any state-changing send

- Sources: B-2.1, B-4.2, B-5.1, B-5.3, C-8, Q-5, D1-A.
- Gates: Q-RES-02, Q-SEC-04, Q-DB-03, Q-DB-06.
- Fixtures: F-LSR-PENDING, F-LSR-IDENTITY, F-LSR-AUTH.
- Required targets: RT-01, RT-04, RT-05, RT-07, RT-08, RT-10 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Initiate one designation/signing/activation operation through the appropriate genuine boundary; capture original operationId/actor/exact semantic request at its safe checkpoint.
2. Apply the durable-save/navigation/send variant before any new state-changing send.
3. Restart/re-enter as the permitted original account; independently inspect the durable pending original and actual transport history.

**Invariant assertions for every variant**

- The initiating application durably saves the original operationId, originating account and exact canonical semantic request before first state-changing send.
- Durable-save failure prevents first send; a missing saved identity is not reconstructed as a known previously sent operation.
- Unknown/in-progress work and permanent authority reservation are not silently deleted, retagged or replaced by fresh operation/publication identities.
- Navigation recovery remains original-account scoped; merely clearing a screen is not resolving the original operation.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-13.a — Durable original save fails | {"save":"FAIL_BEFORE_DURABLE"} | No state-changing send escapes; show recoverable save failure without fabricated pending-original success. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES; FS-SAVE-FAILURE (bindings UNBOUND) |
| LSR-13.b — Saved original; crash before send | {"save":"DURABLE","send":"NOT_STARTED"} | Restart restores exact same original operation/actor/request; safe resume uses only that saved original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION; FS-SAVED-NOT-SENT (bindings UNBOUND) |
| LSR-13.c — Back/close on unresolved request | {"outcome":"UNKNOWN_OR_IN_PROGRESS","navigation":"BACK_OR_CLOSE"} | Warn/preserve genuine pending work and expose original recovery; do not silently mark it rejected, complete or safe to replace. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-13.d — Repeated click while original unresolved | {"outcome":"UNKNOWN_OR_IN_PROGRESS","input":"DOUBLE_CLICK"} | No fresh operation/publication/designation bypass; retain or recover the one original request. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-13.e — Cancellation while authority preparation uncertain | {"outcome":"UNCERTAIN_AUTHORITY_PREPARATION","input":"CANCEL"} | Cancellation cannot free/reassign the permanent reserved authority or erase original uncertainty; recover that same original preparation. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES; FS-RESERVATION-UNKNOWN (bindings UNBOUND) |

### LSR-14 — Same original operation returns one original; changed payload/actor cannot overwrite it

- Sources: B-2.1, B-5.1, B-5.2, B-5.3, B-7, D1-B, D1-C, Q-10.
- Gates: Q-RES-02, Q-SEC-04, Q-SEC-09, Q-DB-03.
- Fixtures: F-LSR-PENDING, F-LSR-IDENTITY, F-LSR-SUCCESSOR, F-LSR-HISTORY.
- Required targets: RT-04, RT-05, RT-07, RT-09 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Obtain the named genuinely persisted original outcome; a synthetic COMMITTED row is not acceptable.
2. Send duplicate/retry/conflicting requests with the indicated stable branch operationId and actor/semantic contents.
3. Read original result, completed identity/publication, activation and administrative/business effect counts independently.

**Invariant assertions for every variant**

- Same branch operationId, original actor and semantic payload returns the one stored original outcome with no repeated effects.
- Same operationId with changed payload or actor is conflict/access denial and never overwrites or silently forks the original.
- Transport request ID, fresh connection, current credential and approved routing epoch may change without becoming a new semantic command.
- Result recovery after expiry/revocation/replacement is historical recovery under fresh scoped authority, not fresh qualification or actor reassignment.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-14.a — Duplicate of genuinely committed activation | {"original_result":"GENUINELY_COMMITTED","retry":"SAME_ID_ACTOR_PAYLOAD"} | Return the exact one original committed result; completed publication/activation count does not increase. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER; FS-SAME-OP-RACE (bindings UNBOUND) |
| LSR-14.b — Duplicate of deterministic input rejection | {"original_input":{"quantity":"0","serial_codes":[]},"retry":"SAME_ID_ACTOR_PAYLOAD"} | Return the same recorded deterministic rejection where recorded; no activation or business effects and no reinterpretation as a new valid input. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION; FS-SAME-OP-RACE (bindings UNBOUND) |
| LSR-14.c — Same operationId with changed semantic payload | {"retry":"SAME_ID_CHANGED_CODE_SKU_INTERVAL_OR_REVISION"} | Reject operation-payload conflict; unchanged original remains the only outcome. No automatic fresh ID. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |
| LSR-14.d — Same operationId adopted by another actor | {"retry":"SAME_ID_DIFFERENT_EMPLOYEE"} | Deny/conflict without leaking unrestricted private request or changing original actor; a scoped supervisor may only recover the allowed original projection. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-14.e — Approved epoch/connection change with fresh authorized recovery | {"retry":"SAME_SEMANTICS_NEW_ROUTING_EPOCH_AND_CONNECTION","caller":"FRESH_AUTHORIZED_ORIGINAL_RECOVERY"} | Recover the exact copied genuine original result without epoch-induced payload mismatch or repeated effects; no old-token resurrection. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-HISTORICAL-FACTS; FS-LOST-RESPONSE (bindings UNBOUND) |
| LSR-14.f — Same operationId but newly signed successor | {"retry":"SAME_ID_DIFFERENT_PUBLICATION_OR_SUCCESSOR"} | Reject semantic conflict; a newly signed candidate does not rewrite the old original operation or publication. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION (bindings UNBOUND) |

### LSR-15 — Concurrent successor/current-permission activation has one legal serialized outcome

- Sources: B-2.3, B-5.2, C-1, D1-A, D1-B, D1-C, D1-D, O-MASTER.
- Gates: Q-RES-01, Q-DB-03, Q-SEC-06.
- Fixtures: F-LSR-SUCCESSOR, F-LSR-AUTH, F-LSR-TIME, F-LSR-HISTORY.
- Required targets: RT-02, RT-04, RT-05, RT-07, RT-12 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Coordinate the specified production requests with controlled barriers, not sleeps or retry-until-green.
2. For the legal positive race, genuinely bind the same immediate predecessor/current CAS, eligible intervals and all native/current-authority prerequisites.
3. Read one completed canonical history, current activation, original results and business totals independently.

**Invariant assertions for every variant**

- Two otherwise legal different successors against one immediate completed predecessor/current CAS cannot both become accepted competing successors/activations.
- With healthy genuinely bound prerequisites, one legal successor wins and the other conflicts; neither may overwrite the predecessor or branch completed history.
- Revocation and commit obey one permitted serialized order: revoke first denies fresh commit; genuine durable commit first preserves its original result after later revocation.
- Authority/origin failure never produces a winner by accepting defaults. All registration-only business deltas remain ZERO.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-15.a — Two legal fresh successors from revision 3 | {"predecessor_revision":"3","two_distinct_fresh_publication_ids":true,"both_otherwise_legal":true} | Under genuinely qualified healthy prerequisites exactly one legal completed/current successor revision 4 is accepted; the other reports conflict. Revision 3 stays immutable; no two competing revision-4 originals. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER; FS-TWO-CAS (bindings UNBOUND) |
| LSR-15.b — Same original operation delivered concurrently | {"request_identity":"SAME_ORIGINAL_OPERATION"} | One original result/effect only; both matching replies/recovery projections refer to that original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER; FS-SAME-OP-RACE (bindings UNBOUND) |
| LSR-15.c — Revocation activated before commit | {"serial_order":"MASTER_REVOCATION_BEFORE_COMMIT"} | Deny fresh activation; preserve prior native/committed originals with no new activation. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION; FS-REVOKE-FIRST (bindings UNBOUND) |
| LSR-15.d — Durable commit before later revocation; response lost | {"serial_order":"DURABLE_COMMIT_BEFORE_MASTER_REVOCATION"} | Preserve exactly one original committed result and permit only freshly scoped authorized recovery; no fresh activation grant or replay. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER; FS-COMMIT-FIRST (bindings UNBOUND) |
| LSR-15.e — Two candidates with missing/incomplete origin | {"origin":"MISSING_OR_INCOMPLETE"} | Neither candidate gets qualified activation or a competing authority; preserve unqualified pending/original state. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-16 — Lost replies and NOT_RECORDED use safe same-original serialized recovery

- Sources: B-2.1, B-5.2, B-5.3, B-5.4, B-7, D1-A, D1-C, Q-10.
- Gates: Q-RES-02, Q-RES-04, Q-DB-03, Q-DB-04.
- Fixtures: F-LSR-PENDING, F-LSR-HISTORY, F-LSR-SUCCESSOR.
- Required targets: RT-02, RT-04, RT-05, RT-07, RT-08 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N3, N4, N5, N6, N7; platform/device execution NOT_RUN.

**Actions**

1. Apply the named request/commit/reply schedule to a genuinely saved original request.
2. Observe original lookup status from the current authorized authoritative path.
3. Recover or safely resubmit only the same original through the serialized protocol, preserving original native/actor identity and all uncertainty.

**Invariant assertions for every variant**

- COMMITTED/REJECTED/IN_PROGRESS/NOT_RECORDED/transport OUTCOME_UNKNOWN are distinct; absence is not conclusive proof that an earlier handler cannot still commit.
- NOT_RECORDED permits safe same-original resubmission through the serialized identity protocol; this packet does not impose an unrelated lookup-only rule.
- Unknown or in-progress work never permits a fresh designation/registration/publication/operation identity to hide uncertainty.
- Genuine durable result recovery preserves original content/actor and has no repeated administrative or stock/invoice/payment effects.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-16.a — Commit durable, response lost | {"status_at_client":"OUTCOME_UNKNOWN","actual_original":"GENUINELY_COMMITTED"} | Recover the exact stored COMMITTED result once; no repeated completion/activation or business effects. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER; FS-LOST-RESPONSE (bindings UNBOUND) |
| LSR-16.b — Rejected original, response lost | {"original_input":{"quantity":"0","serial_codes":[]},"status_at_client":"OUTCOME_UNKNOWN"} | Recover the genuine deterministic REJECTED original where recorded; preserve rejected input and ZERO effects. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION; FS-LOST-RESPONSE (bindings UNBOUND) |
| LSR-16.c — NOT_RECORDED while original handler can still resolve | {"lookup":"NOT_RECORDED","earlier_handler":"MAY_STILL_COMMIT"} | Keep the original identity/actor/request and safely resubmit that same original under serialized deduplication. At most one original outcome/effect; no new-ID inference from absence. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER; FS-NOT-RECORDED-RACE (bindings UNBOUND) |
| LSR-16.d — Known IN_PROGRESS | {"lookup":"IN_PROGRESS"} | Preserve original pending state; bounded lookup/recovery, no fresh competing operation/publication or qualified success claim. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-16.e — Partition gives transport unknown | {"client_master_network":"PARTITIONED","lookup":"UNAVAILABLE"} | Retain exact durable original/attribution; no cached activation, independent writer, rejected/success default or fresh-ID retry. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-16.f — Correct business input only after stable rejection | {"old_original":"GENUINELY_REJECTED","new_input":"EXPLICITLY_CORRECTED"} | Keep the old rejected original immutable. Only after explicit resolution/refreshed state may a corrected semantic request use a new operation/publication as appropriate; absent native authority still does not activate. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-17 — Restart/logout/account switch and compatible recovery preserve original identity privately

- Sources: C-8, B-4.2, B-5.3, B-7, B-8, Q-5, Q-9, Q-10, D1-B, O-MASTER.
- Gates: Q-SEC-04, Q-SEC-09, Q-RES-08, Q-RES-09, Q-RES-10, Q-RES-13.
- Fixtures: F-LSR-PENDING, F-LSR-AUTH, F-LSR-HISTORY.
- Required targets: RT-07, RT-08, RT-09, RT-10 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N3, N4, N5, N6, N7; platform/device execution NOT_RUN.

**Actions**

1. Persist a genuine pending or completed original, then apply the restart/account/recovery variant.
2. Restore only through authorized consistent native recovery where needed; re-establish target identity and current sessions.
3. Inspect permitted recovery projection, private navigation state, original attribution and disclosed missing coverage.

**Invariant assertions for every variant**

- Restart or logout does not erase/retag original operation, permanent serial identity, completed predecessor or unresolved reservation.
- A different user cannot see/adopt another account private draft/full pending payload merely through route/process restoration.
- A scoped supervisor recovery permission yields only the authorized original projection/audit, without actor/custody reassignment.
- No old bearer token/device-key cloning or fabricated complete recovery tail; incompatibility/corruption leaves known usable originals intact.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-17.a — Original account fresh authorized restart | {"caller":"ORIGINAL_ACCOUNT_FRESH_AUTHORIZED"} | Restore exact original pending/result projection and recover same identity, with no repeated effects. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-17.b — Different account without scoped recovery | {"caller":"OTHER_ACCOUNT_NO_RECOVERY_GRANT"} | No private draft/full original payload exposure, no operation adoption/actor change and no fresh execution. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-17.c — Explicit scoped supervisor recovery | {"caller":"FRESH_EXPLICIT_SCOPED_SUPERVISOR"} | Return only the permitted original recovery projection with truthful audit; retain original actor and identity. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-17.d — Restored stale bearer/session | {"caller":"COPIED_OR_REVOKED_OLD_TOKEN"} | No authority resurrection; require genuine fresh admission/session and permitted original recovery. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-17.e — Recovery copy missing native/operation tail | {"recovery_copy":"CONSISTENT_BUT_OLDER_MISSING_TAIL"} | Disclose actual missing coverage and preserve known original uncertainty; do not recreate or claim lossless native completion/activation. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-HISTORICAL-FACTS, PRQ-NATIVE-FAILURES; FS-RESTORE-MISSING-TAIL (bindings UNBOUND) |
| LSR-17.f — Unsupported schema/protocol or interrupted update | {"recovery":"INCOMPATIBLE_OR_INTERRUPTED"} | Actionable incompatibility/recovery state; preserve pending originals and prior usable state, no destructive reset or accepting defaults. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-17.g — Private route restored under another login | {"route":"RESTORED_PRIVATE_ORIGINAL_ENTRY","caller":"OTHER_ACCOUNT"} | Quarantine/revalidate restored route; no private original screen flash or adoption before authorized current account/scope validation. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |

### LSR-18 — Native storage/crash uncertainty is honest and each command boundary is atomic

- Sources: B-5.2, B-5.3, B-5.4, B-7, B-8, Q-7, D1-A, D1-B, D1-D.
- Gates: Q-DB-02, Q-DB-03, Q-DB-04, Q-DB-06, Q-DB-09, Q-DB-10.
- Fixtures: F-LSR-PENDING, F-LSR-HISTORY, F-LSR-BUSINESS.
- Required targets: RT-02, RT-04, RT-05, RT-07, RT-10 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N6, N7; platform/device execution NOT_RUN.

**Actions**

1. Choose one genuine command boundary (origin completion, registration completion or Master activation); do not collapse separate commands into a fictional transaction.
2. Inject exactly the named actual native storage failure/termination and restart with a fresh production connection.
3. Independently inspect committed originals, activation/result/audit/outbox and preserved earlier facts/uncertainty.

**Invariant assertions for every variant**

- One command publishes a durable result and its required effects/audit/outbox all-or-none; no durable success before actual durable completion.
- A signing/native original completed by an earlier separate command is preserved when later activation fails; activation rollback must not erase earlier originals.
- Native uncertainty is reported as unknown/recovery-required where no conclusive result exists, not fabricated rejection/success or an empty authority reservation.
- Recovery uses the same saved original and genuine native history; no destructive fallback, erased backlog, reassigned serial/issuer or repeated stock/invoice/payment.
- Actual power/device shutdown and production-driver durability need separate platform execution; artifact checks cannot qualify them.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-18.a — Before first durable command write | {"failure_boundary":"BEFORE_COMMAND_WRITES","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |
| LSR-18.b — After identity write before command commit | {"failure_boundary":"AFTER_IDENTITY_WRITE_BEFORE_COMMIT","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |
| LSR-18.c — During native publication completion | {"failure_boundary":"ACTUAL_NATIVE_COMPLETION_BOUNDARY","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |
| LSR-18.d — After activation write before result/audit/outbox commit | {"failure_boundary":"ACTIVATION_WRITTEN_COMMAND_NOT_DURABLE","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |
| LSR-18.e — Failed durability/fsync acknowledgement | {"failure_boundary":"FAILED_OR_UNCERTAIN_DURABILITY_ACK","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |
| LSR-18.f — Disk full/read-only | {"failure_boundary":"DISK_FULL_OR_READ_ONLY","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |
| LSR-18.g — Corrupt page/storage API failure | {"failure_boundary":"CORRUPT_PAGE_OR_STORAGE_API_FAILURE","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |
| LSR-18.h — After durable commit before response | {"failure_boundary":"DURABLE_COMMIT_RESPONSE_LOST","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |
| LSR-18.i — Interrupted consistent snapshot/restore | {"failure_boundary":"SNAPSHOT_OR_RESTORE_INTERRUPTED","command_boundary":"SELECT_ONE_ACTUAL_BOUND_ORIGIN_REGISTRATION_OR_ACTIVATION"} | Fresh native read must show either the one actual durable command outcome with its complete required effects or no conclusive commit with preserved original uncertainty. Prior completed originals remain intact; business delta ZERO; safe recovery uses the same original. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS; FS-STORAGE-BOUNDARY (bindings UNBOUND) |

### LSR-19 — Corrupt/incomplete proof or history fails closed without destroying known originals

- Sources: B-2.1, B-2.3, B-5.4, B-7, B-8, Q-7, D1-A, D1-B, D1-C.
- Gates: Q-DB-02, Q-DB-09, Q-DB-10, Q-SEC-09, Q-RES-08, Q-RES-09.
- Fixtures: F-LSR-HISTORY, F-LSR-IDENTITY, F-LSR-TIME, F-LSR-PENDING.
- Required targets: RT-02, RT-04, RT-05, RT-09, RT-10 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N6, N7; platform/device execution NOT_RUN.

**Actions**

1. Retain the actual known usable original/history before corruption; where a genuine original is unavailable mark the prerequisite UNBOUND.
2. Apply the one invalid native proof/history/restore variant through the real boundary without inventing an accepting replacement.
3. Attempt fresh qualification/use and inspect the unchanged known original state, permanent reservations and disclosed unknown gaps.

**Invariant assertions for every variant**

- Incomplete/corrupt/unbound native origin, registration, linkage or actual time grants no fresh qualification.
- Proof absence is not an accepting DTO/signature/default, replacement issuer or permission to erase known serial/custody originals.
- Invalid restore leaves previous usable state intact; missing-tail recovery truthfully preserves uncertainty rather than inventing completed records.
- Do not clone keys, revive bearer tokens, fabricate native proof/time or weaken original expected results to make recovery pass.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-19.a — Truncated/tampered authority origin | {"invalid_observation":"AUTHORITY_ORIGIN_TRUNCATED_OR_TAMPERED"} | Fail closed for fresh qualification/activation; preserve every known original/permanent reservation and previous usable state. Report actual integrity/coverage uncertainty; no fabricated authority/native original and business delta ZERO. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-19.b — Wrong founding/company/issuer origin binding | {"invalid_observation":"ORIGIN_WRONG_IMMUTABLE_BINDING"} | Fail closed for fresh qualification/activation; preserve every known original/permanent reservation and previous usable state. Report actual integrity/coverage uncertainty; no fabricated authority/native original and business delta ZERO. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-19.c — Incomplete/corrupt completed-registration history | {"invalid_observation":"REGISTRATION_CHAIN_GAP_OR_CORRUPTION"} | Fail closed for fresh qualification/activation; preserve every known original/permanent reservation and previous usable state. Report actual integrity/coverage uncertainty; no fabricated authority/native original and business delta ZERO. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-19.d — Equal identifiers without authentic original linkage | {"invalid_observation":"IDENTIFIERS_EQUAL_ORIGINAL_LINKAGE_MISSING"} | Fail closed for fresh qualification/activation; preserve every known original/permanent reservation and previous usable state. Report actual integrity/coverage uncertainty; no fabricated authority/native original and business delta ZERO. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-19.e — Missing/invalid actual-time qualification | {"invalid_observation":"ACTUAL_TIME_PROOF_OR_SOURCE_UNQUALIFIED"} | Fail closed for fresh qualification/activation; preserve every known original/permanent reservation and previous usable state. Report actual integrity/coverage uncertainty; no fabricated authority/native original and business delta ZERO. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-19.f — Corrupt/truncated/wrong-key recovery package | {"invalid_observation":"INVALID_RECOVERY_PACKAGE"} | Fail closed for fresh qualification/activation; preserve every known original/permanent reservation and previous usable state. Report actual integrity/coverage uncertainty; no fabricated authority/native original and business delta ZERO. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-19.g — Missing protected credentials/native trust | {"invalid_observation":"PROTECTED_AUTHENTICATION_OR_TRUST_MISSING"} | Fail closed for fresh qualification/activation; preserve every known original/permanent reservation and previous usable state. Report actual integrity/coverage uncertainty; no fabricated authority/native original and business delta ZERO. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-19.h — Attempt accepting default/reset after native history loss | {"invalid_observation":"NATIVE_HISTORY_LOSS_THEN_DEFAULT_OR_RESET"} | Fail closed for fresh qualification/activation; preserve every known original/permanent reservation and previous usable state. Report actual integrity/coverage uncertainty; no fabricated authority/native original and business delta ZERO. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION, PRQ-NATIVE-FAILURES, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |

### LSR-20 — Registration is not receipt/invoice/payment; invalid serial release and return keep original trace

- Sources: A-CAT04, A-PUR06, C-6, B-4.5, P-1, P-4, P-6, P-9, D1-B, D1-D.
- Gates: Q-DB-03, Q-RES-09.
- Fixtures: F-LSR-BUSINESS, F-LSR-IDENTITY, F-LSR-HISTORY.
- Required targets: RT-04, RT-05, RT-09, RT-11 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Where required, establish an explicit genuine held-custody or original sold-serial fact in an isolated production fixture; signing never creates this baseline.
2. Run the named registration-only or invalid release/return request without invoice/settlement/sale side commands.
3. Read custody, sellable stock, original receipt/SKU/UOM/serial, original sold serial/entitlement and invoice/money independently.

**Invariant assertions for every variant**

- Signing/registration/activation creates no physical receipt, sellable stock, supplier invoice/obligation/payment, customer sale/refund or cash movement.
- Two genuinely held supplier-owned units stay held and nonsellable when required serial/whole-unit/SKU/inspection requirements fail; custody is not silently erased.
- Posted receipt/SKU/UOM/serial provenance and original sold serial/remaining entitlement cannot be rewritten by registration repair or a wrong-serial return.
- This packet only covers these refusal/separation/trace portions; full valid receiving/return, lot/inspection resolution and other CAT-08 capabilities remain separate required scope.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-20.a — Physical custody 2; registration completed only | {"held_units":"2","explicit_receiving_release":false,"explicit_invoice_or_payment":false} | Held units remain 2, sellable units 0, drawer cash EGP 125000 minor and all invoice/payment deltas ZERO; no automatic receipt/release from registration. Business delta ZERO; NOT_RUN. | CONDITIONAL_POSITIVE; PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-20.b — Missing serial for held whole units | {"held_units":"2","release_quantity":"2","serial_codes":["000AbC-07"]} | Reject invalid release; physical held units stay 2, sellable units stay 0 and all business deltas ZERO. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-20.c — Duplicate serial for held whole units | {"held_units":"2","release_quantity":"2","serial_codes":["000AbC-07","000AbC-07"]} | Reject duplicate identity release; preserve held custody and original trace, no sellable stock or money effect. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-20.d — Fractional serialized release | {"held_units":"2","release_quantity":"1.5","serial_codes":["000AbC-07","000AbC-08"]} | Reject fractional serialized release without rounding; held units stay 2 and sellable stock/money remain unchanged. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-20.e — Wrong SKU/serial mapping on original receipt | {"receipt_sku":"ORIGINAL_SKU","new_mapping":"DIFFERENT_SKU_OR_SERIAL"} | No casual receipt/serial provenance rewrite or sellable release; require explicit authorized resolution outside this registration packet. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |
| LSR-20.f — Return serial differs from original sold serial | {"sold_serial":"000AbC-07","returned_serial":"000AbC-08"} | Reject wrong-serial return and leave original sale/serial/remaining entitlement and money/stock unchanged; no invented successful sold-serial fixture. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION, PRQ-HISTORICAL-FACTS (bindings UNBOUND) |

### LSR-21 — Bounded typed input and compatible versions fail safely without coercing identity

- Sources: B-2.1, B-5.1, B-5.4, Q-5, Q-9, Q-10, D1-B, D1-C.
- Gates: Q-SEC-07, Q-RES-13.
- Fixtures: F-LSR-IDENTITY, F-LSR-PENDING, F-LSR-SUCCESSOR.
- Required targets: RT-01, RT-04, RT-05, RT-07 (UNBOUND).
- Layers: L1, L2, L3, L4, L5; roles: ALL-MASTER, ALL-CLIENT, CMP-ADMIN.
- Profiles: N0, N1, N2, N4, N5, N7; platform/device execution NOT_RUN.

**Actions**

1. Send the malformed typed/versioned request directly through each actual protected boundary in scope.
2. For size/depth/count/overflow, bind the published contract limit first; no arbitrary assumed limit is an oracle.
3. Inspect safe error, resource boundedness, preserved pending/original state and lack of activation/effects.

**Invariant assertions for every variant**

- Codes remain original strings, not numeric coercions; invalid quantities/revisions/IDs/frames are rejected safely.
- Payload and collection/depth/number bounds come from the actual qualified public contract; missing bound remains UNBOUND rather than guessed.
- Unsupported schema/protocol does not reset history, accept missing native fields or discard pending work.
- Errors contain only permitted structured detail, not credentials, signing material, unrestricted private records or raw stack traces.

| Variant | Inputs / action distinction | Exact expected observation | Kind / genuine prerequisites / schedule |
| --- | --- | --- | --- |
| LSR-21.a — Numeric serial/code instead of original string | {"code_json_value":12345} | Reject typed identity input; do not convert to a string/code or infer missing leading zeros. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-21.b — Fractional revision or malformed domain identifier | {"revision":"3.5","serial_id":"NOT_A_VALID_DOMAIN_ID"} | Reject invalid typed revision/identity before mutation; no rounding or default identifier. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-21.c — Nonfinite/exponent-abusive quantity | {"quantities":["NaN","Infinity","1e1000000"]} | Reject invalid exact quantity safely; no approximate/nonfinite quantity or unbounded processing. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-21.d — Missing required native/permanent fields | {"registration_id":null,"serial_id":null,"namespace_original":null} | Fail closed; missing identity/original fields are not accepting defaults. Business delta ZERO; NOT_RUN. | REFUSAL; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-21.e — Oversize/deep/duplicate-field/truncated input | {"payload":"EXCEEDS_BOUND_ACTUAL_CONTRACT_OR_INVALID_FRAME","actual_contract_limits":null} | Reject malformed/over-bound input before unbounded work/mutation. Actual limits and transport framing remain UNBOUND until qualified contract binding. Business delta ZERO; NOT_RUN. | BOUND_LIMIT_UNBOUND; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-21.f — Next publication revision exceeds declared maximum | {"predecessor_revision":"ACTUAL_DECLARED_MAXIMUM","successor_revision":"MAXIMUM_PLUS_ONE","actual_maximum":null} | Reject checked revision overflow before completion/activation; never wrap/reuse revision or change permanent identity. Actual bound remains UNBOUND. Business delta ZERO; NOT_RUN. | BOUND_LIMIT_UNBOUND; PRQ-PRODUCTION (bindings UNBOUND) |
| LSR-21.g — Incompatible version with genuine pending original | {"contract_or_schema":"UNSUPPORTED","pending_original":"GENUINELY_SAVED"} | Actionable compatibility refusal/recovery state with exact pending original retained; no default native proof/reset/replay. Business delta ZERO; NOT_RUN. | RECOVERY; PRQ-PRODUCTION (bindings UNBOUND) |

## Failure schedules

### FS-RESERVATION-UNKNOWN

1. Begin the one authority designation through the real native boundary.
2. Lose the preparation/completion response at a supported uncertain boundary.
3. Attempt a second issuer/designation and restart before recovering the original.
4. Recover the original preparation only; inspect permanent reservation and completed-origin status independently.

### FS-SAVE-FAILURE

1. Fail client durable original-save before a state-changing send.
2. Observe whether any state-changing transport request escaped.
3. Restart and inspect the actual durable pending store without inventing an original identity.

### FS-SAVED-NOT-SENT

1. Durably save original operation, actor and exact semantic payload.
2. Terminate before first state-changing send.
3. Restart, authenticate the original permitted account and resume only that saved original.

### FS-SAME-OP-RACE

1. Start two requests with the same branch operationId/actor/semantic payload.
2. Coordinate first submissions at the production serialized identity boundary.
3. Read durable original result and all administrative/business effects from a fresh independent connection.

### FS-TWO-CAS

1. Read one genuine immediate completed predecessor and current Master CAS state.
2. Prepare two different fresh publications against that same predecessor/current state.
3. Release both requests together at a controlled production barrier.
4. Inspect native completed originals, current activation and preserved predecessor history independently.

### FS-REVOKE-FIRST

1. Stage request while Client holds an earlier valid grant.
2. Activate permission/session revocation on the authoritative Master.
3. Only then enter the registration activation writer transaction.
4. Inspect denial/no activation while preserving any previously committed original facts.

### FS-COMMIT-FIRST

1. Genuinely complete the authorized operation durably before revocation.
2. Lose the reply; then activate revocation.
3. Use fresh expressly scoped authorized original-result recovery, without granting fresh activation.
4. Verify one unchanged original result and no repeated effects.

### FS-NOT-RECORDED-RACE

1. Hold an earlier original request before its conclusive serialized result.
2. Perform an authorized lookup that currently reports NOT_RECORDED.
3. Resubmit only the durably saved same original operation through the serialized protocol.
4. Release the earlier request and retry; inspect at most one original effect/result, never treating absence as conclusive non-commit.

### FS-LOST-RESPONSE

1. Execute the original operation through genuine current authority.
2. Commit its result/effects/audit/outbox durably, then drop the response.
3. Restart Client and perform authorized original lookup/safe same-original recovery.
4. Inspect the stored original outcome from a fresh independent read; no new operation identity or replayed effect.

### FS-STORAGE-BOUNDARY

1. Inject one configured failure at the specified actual durable write/commit boundary.
2. Terminate/restart the affected process and use a fresh production connection.
3. Observe actual persisted originals, pending records, result, activation, audit/outbox and business vector.
4. Classify committed/rejected/in-progress/unknown honestly; do not reset, erase evidence or synthesize a durable success.

### FS-RESTORE-MISSING-TAIL

1. Keep the genuinely known original/pending request and a consistent older recovery copy.
2. Restore only through authorized non-authoritative native recovery with disclosed coverage.
3. Re-establish target identity and fresh authorized sessions.
4. If the operation/native completion tail is absent, preserve uncertainty and reconciliation; do not assign a new identity or replay unavailable effects.

## Whole-application journeys

### LSR-J1 — Unqualified request, refusal, Back/restart and same-original recovery

- Cases: LSR-01, LSR-04, LSR-10, LSR-13, LSR-16, LSR-17.
- Targets: RT-01, RT-05, RT-06, RT-07, RT-08 (UNBOUND).
- Genuine prerequisites: PRQ-PRODUCTION (UNBOUND).
- Execution: NOT_RUN, all five applicable Master/Client platforms; actual minimum OS/device and production binding required.

1. Authorized employee opens serial-registration draft from catalog lookup.
2. Enter exact 000AbC-07 / 000SKU-AbC / 00012345 and an invalid fractional or missing-serial input.
3. Attempt without completed namespace authority; no qualified activation or stock/invoice/payment.
4. Back/close/restart retains genuine saved pending original and exact raw values.
5. Fresh original-account recovery resolves only the same original; corrected input after a stable rejection is explicit new semantic work, not a bypass for unknown work.

**Exact expected:** No qualified success under invalid input/unproved namespace; exact private durable original retained, prior valid catalog/custody intact and business delta ZERO.

### LSR-J2 — Genuine sole origin, own head registration, then separate authorized Master activation

- Cases: LSR-02, LSR-03, LSR-05, LSR-07, LSR-08, LSR-09, LSR-10, LSR-15.
- Targets: RT-02, RT-03, RT-04, RT-05, RT-06, RT-09, RT-12 (UNBOUND).
- Genuine prerequisites: PRQ-LOCAL-FOUNDING, PRQ-NATIVE-HEAD-AUTH, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-NATIVE-SKU, PRQ-ACTUAL-TIME, PRQ-CURRENT-MASTER, PRQ-PRODUCTION (UNBOUND).
- Execution: NOT_RUN, all five applicable Master/Client platforms; actual minimum OS/device and production binding required.

1. Establish genuine new original local founding and permanently reserve/complete the one actual root-endorsed native-head authority.
2. Head uses own real native authentication to complete the exact native registration original; branch grants do not substitute.
3. Observe no automatic activation/stock/invoice/payment from signing or registration.
4. A current authorized local employee separately requests activation of exact genuine originals/active serialized whole-unit SKU at qualified actual time under current Master CAS.
5. Complete a legal successor with stable registration tuple, fresh publication and exact predecessor revision +1; conflicting concurrent successor cannot branch accepted history.

**Exact expected:** Once all genuine native prerequisites are bound, legal registration and separate activation each succeed once with immutable originals and business delta ZERO. Without them this journey is UNBOUND/NOT_RUN, never a fabricated positive or blanket-refusal pass.

### LSR-J3 — Lost reply, revocation/account switch, historical expiry and integrity-preserving recovery

- Cases: LSR-06, LSR-08, LSR-11, LSR-14, LSR-15, LSR-16, LSR-17, LSR-18, LSR-19, LSR-20.
- Targets: RT-05, RT-07, RT-08, RT-09, RT-10, RT-12 (UNBOUND).
- Genuine prerequisites: PRQ-PRODUCTION, PRQ-FOUNDED-ORIGIN, PRQ-NATIVE-REGISTRATION, PRQ-HISTORICAL-FACTS, PRQ-NATIVE-FAILURES (UNBOUND).
- Execution: NOT_RUN, all five applicable Master/Client platforms; actual minimum OS/device and production binding required.

1. Save a genuine original, complete it durably, lose its reply and then activate current Master revocation.
2. Restart/switch accounts: no private-route flash, adoption, stale-token authority or fresh activation.
3. Fresh expressly scoped authorized recovery returns only the exact original result without repeated effects; NOT_RECORDED can safely resubmit only that saved original under serialized deduplication.
4. After interval expiry, deny fresh qualification but retain permanent identity and genuine historical receipt/sold-serial/entitlement facts.
5. Reject corrupt/incomplete restore or disclose missing native/operation tail without reset, fabricated proof or issuer/serial reassignment.

**Exact expected:** One preserved original outcome/history, truthful unknown coverage and strict current recovery scope; no repeated completion/activation/stock/invoice/payment and no expiry-driven rewrite.

## Explicit unresolved/native prerequisites

- **U-01 — UNBOUND:** Genuine native local founding, original head/root identity, immutable completed authority origin and permanent uncertain reservation. No accepting provisioning fixture, branch-allocation substitute, guessed native output or replacement issuer.
- **U-02 — UNBOUND:** Actual completed native registration/SKU originals, exact membership and predecessor references; native initial-publication contract. Positive/successful-predecessor cases require real originals. D1 successor revision +1 and permanent tuple are resolved; initial native revision/encoding/bounds are not guessed.
- **U-03 — UNBOUND:** Actual native-head authentication and current Master employee/session/device/writer/CAS bindings. No synthetic credential, DTO/ID equality, branch role or notification ACK is an authority substitute.
- **U-04 — UNBOUND:** Actual authorized authoritative time source, qualification and supported native precision. D1 half-open boundary is resolved. Unknown/unqualified actual time grants nothing; exact input instants are not a qualified clock.
- **U-05 — UNSUPPORTED_UNBOUND:** Other-branch/imported/external/central namespace positive lanes and inter-namespace uniqueness. Outside chosen D1 positive routing. No guessed positive or company-wide/global guarantee; central work held.
- **U-06 — UNBOUND:** Native failure schedules, consistent recovery, prior usable catalog and actual physical custody/sale/return originals. Do not seed successful native/business rows or fabricate completeness, lossless coverage or physically held units.
- **U-07 — UNBOUND:** Published typed payload/depth/count/revision maxima, native formats and exact public status/route mapping. Freeze semantic refusal/conflict invariants, not guessed production names, encoding, precedence or numeric limits.
- **U-08 — ORIGINAL_SOURCE_UNAVAILABLE:** LF-CAT-06 assigned current coverage label. Not found in the permitted original archive; never cite it as an original scenario or count it among the 141 originals.

No unbound/unsupported/unrun item is a passing test. Full CAT-04,
nonserial CAT-08, full PUR-06 and wider platform/device/owner acceptance
remain separately required. Preserve frozen inputs/oracles during wiring.
