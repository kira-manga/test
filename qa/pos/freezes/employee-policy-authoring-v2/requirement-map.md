# Requirement mapping — candidate v2

The new EPA IDs supplement the original register. Original IDs are citations,
not renamed cases or completion verdicts. Coverage below is limited to employee
policy authoring and the affected local authority/recovery behavior.

## Source keys

| Key in cases | Source sections |
| --- | --- |
| PC | [Assigned public contract](../../contracts/LOCAL-EMPLOYEE-POLICY-AUTHORING.md): User journey; Failure and recovery; Verification; Existing public policy fields; Scope and grant value representation |
| PV | [Assigned public vocabulary](../../contracts/LOCAL-EMPLOYEE-POLICY-VOCABULARY.md), all bullets; [corrected authoring example candidate](LOCAL-EMPLOYEE-POLICY-AUTHORING.md), Scope and grant value representation |
| OWNER-MASTER | [Owner Master-authority directive](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets |
| OWNER | [Owner local-completion directive](../../requirements/OWNER-DIRECTIVE.md), Local scope and Test-design separation |
| COMPANY | [Original company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1–2, 7–8 |
| OPERATIONAL | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 |
| DOMAIN | [Original domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 4.2, 5.2–5.4, 8 |
| QUALITY | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–12, 14, 16 |
| Original scenario IDs | [Original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), Identity; Runtime; Company permissions; Setup/interface sections |

## Original business requirements affected

| Original ID | Original requirement relevant here | EPA coverage and limit |
| --- | --- | --- |
| OWN-01 | Require a separate enabled B account; no inherited A permissions, drawer or orders | C05/C12/C23, P02/P09; exact branch/subject and no cross-branch identity inheritance |
| OWN-02 | Clear A's private UI/tokens; retain protected unresolved operations attributed to A | C19–C25, P11/P12/P13; policy/secret/history isolation |
| OWN-03 | Deny ordinary access through list, direct ID, subscription and cached projection | P08; affected real ORDER_READ projections only |
| CASH-06 | Human session changes do not close, transfer or duplicate cash custody | C21, P09/P14; no custody fiction from policy/session/presentation changes |
| CFG-01 | Enforce both ceilings on master command and approval; changing the UI/request cannot bypass either | C01/C05/C09/C12/C15, P03/P08; exact EGP minor and basis-point bounds |
| CFG-02 | Reject stale approval and request a valid grant; original cashier/approver identities preserved | C04/C08/C09/C12/C13/C15/C16, P02/P03/P06/P07 |
| CFG-03 | Reject escalation; explicit deny and company ceiling win; audit the attempt | C01/C05/C06/C08/C12/C16, P02/P03/P04/P08; no new role engine or universal delegation grant |
| CFG-04 | Permit only that bounded action; no implicit self-approval for cash write-off, policies or master recovery | C06/C11/C12/C13, P03/P10; {DISCOUNT} never becomes policy/recovery self-approval |
| CFG-05 | Enforce current local policy until activation, then recheck sessions, queries, subscriptions and cached views | C16/C18, P01/P04/P07/P08/P09/P14; actual local activation, stale Client and lost ACK |
| CFG-06 | Server filters/denies according to company-head grants; viewing quantities does not grant costs/export | P08 affected access only; full report/cost/export feature coverage is outside this design |
| CFG-08 | Do not interpret omission as unlimited authority; show setup/action resolution without blocking unrelated routine checkout | C02/C06/P08 and fixture missing_monetary_limit; no asserted validator location or new unlimited default |
| REL-03 | No independent financial finalization; preserve private drafts and unresolved evidence | C10/C17, P07/P08/P14; no alternative authority after partition |
| REL-04 | Original operation/result and actors recovered; outboxes remain durable | C10/C14/C17/C18/C25, P04/P05/P07/P13/P14; scoped native policy history |
| REL-07 | Notice/idle policy applied; actual availability reported; reopening recovers only its still-active role | C21/P12/P14 and M01–M05; actual platform hosting remains separate |
| REL-08 | Compatible recovery/migration; stable operation IDs and no lost financial/stock evidence | P13; compatible policy/history migration scope |
| REL-09 | Verify coherent checkpoint, accounts/policies/orders/locks/custody/entitlements; disclose gaps; no stale bearer-token resurrection | P13 local policy/security/history subset; central recovery remains deferred |
| REL-10 | No false success; committed result recoverable or no effects | P05; genuine atomic activation/storage failure |
| UX-04 | Healthy provisioned branch continues without recurring wizard/cloud lease | P01/P10/P14; native provisioned local operation with N2 |
| UX-05 | Correct labels/layout/price interpretation and focus; shortcuts preserve identical quantity, authorization and confirmation rules | C01/P01/M01–M05; complete policy/revision review and explicit decisions |
| UX-06 | Preserve original actor/operation and recovery status; no automatic new charge, stock issue or preparation ticket | C10/C14/C17–C19/C22–C25, P05/P12/P13; no replacement policy operation |
| UX-07 | Cashier remains collector; logout clears private UI but master backend continues | C11/C13/C21, P01/P03/P09/P12/P14 and M01–M05 |

## Engineering obligations

Cases cite exact gates in their source fields. Principal obligations are Q-DB-01,
02, 03, 04, 05, 06, 08, 09, 10 for native persistence/history; Q-SEC-02, 03, 04, 05,
06, 07, 08, 09 for genuine local transport, current authorization, input bounds
and secret isolation; Q-RES-01, 02, 04, 08, 09, 10, 12, 13 for original identities,
serializable cuts and recovery; Q-NAV-01, 03, 04, 05, 06, 07, 09, 10 for protected
presentation/lifecycle; and Q-UX-01, 02, 03 plus QUALITY §14 for installed language,
accessibility and platform acceptance.

A scoped test reference does not close the entire original scenario or gate.
The whole original register, full backup/recovery, report/export and physical
platform obligations need their complete feature evidence.

## Vocabulary-only v2 correction

PV supplies the admitted verb codes and exact `ORDER_READ/PERFORM` pairing.
COMPANY §1 supplies distinct performing/requesting/approving/administering
abilities; §2 separates read and export authority. DOMAIN §4.1 preserves actions,
allow/deny, scope and report grants. These original sources describe permission
semantics, not a literal `READ` verb. All existing EPA mappings and original
assertions are retained. `READ` is retained only as rejection input within the
existing C05/P02 unknown-permission vectors; no read, export or role grant is added.
