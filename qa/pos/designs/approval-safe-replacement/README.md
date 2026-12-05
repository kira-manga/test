# Safe inline approval replacement — v1

Additive requirements-derived specification for the existing #52/#13 local
approval and purchasing workflows. **FROZEN EXPECTATIONS; all cases and variants
NOT_RUN; production bindings UNBOUND.** This packet preserves
`arrival-approval-workflow-v1`; it does not revise that packet or claim application
execution, implementation completion, runtime qualification or owner acceptance.

Replacement changes the authorizing approval only. The original business operation,
requester, original session/drawer attribution, exact normalized business content,
target/dependency revisions and pinned rule/publication/requester-policy revisions
stay unchanged. Old issuance receipts and their original evidence remain immutable.
A newly authenticated current transport session may authorize recovery or retirement;
it does not replace the operation's historical session or resurrect old credentials.

`cases.md` fixes observable cases, actions and assertions. `fixtures.json` fixes
semantic inputs, finite variants, schedules and numeric outcomes. `FREEZE.json`
binds their bytes before execution. The assigned earlier packet is a hash-pinned
fixture dependency: its complete original document bytes, manifests, exact business
actions and genuine-authority prerequisites remain required. Fixture labels and
outcome labels are specification vocabulary, not production DTOs, native proofs,
error codes or prescribed storage layouts.

## Source mapping

| Ref | Source and exact sections | Applicable original scenarios/gates |
| --- | --- | --- |
| R1 | `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`, §1 and §8 | CFG-02/03/04/05; own approver authentication, current activated policy, bound grant, cashier identity, original-operation recovery |
| R2 | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, §§2.1–2.2, 4.2, 4.9, 5.1–5.4, 7–8 | Stable operation/content/actor, pending client record, one result, current admission/permissions, immutable history, disclosed recovery gaps |
| R3 | `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md`, §§2, 4.1, 12 | OWN-01/02; CASH-06; separate account/device identity, approving user's own authentication, preserved drawer/cash session |
| R4 | `qa/pos/requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md`, §§1–4, 6, 8–9 | PUR-01/03/04/06/11/16; physical custody, exact UOM, separate invoice/payment, original supplier evidence, one atomic posting |
| R5 | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md`, Cash; Identity; Runtime/recovery; Company permissions; Purchasing tables | CASH-06; OWN-01/02; CFG-02/03/04/05; PUR-01/03/04/06/11/16; REL-03/04/08/09/10 |
| R6 | `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md`, §§2–5, 7, 9–12, 14 | Q-DB-02/03/04/06/09/10; Q-SEC-01/03/04/05/06/09; Q-RES-01/02/04/08/09/10/12/13; Q-NAV-03/04/06/07; Q-UX-01/02/03/05 |
| F1 | `qa/pos/designs/arrival-approval-workflow/README.md`, Whole-case prerequisites; Explicit unbound lanes; `cases.md`, AAW-01–07; frozen `fixtures.json` | Preserved 24 A/6 B → qualify 10 A → reject 4 A → dispatch 3 A; Separate and both NamedSelf routes; current consume checks, single use, immutable joins, held unknown departure |
| D1 | Scoped replacement behavior in the next section, assigned for #52/#13 on 1 November 2026 | Permanent retirement, conclusive non-commit, explicit review/issue/submit separation, latest-approval selection and exact 16-previous-ceremony bound |
| O1 | `qa/pos/requirements/OWNER-DIRECTIVE.md`, Local scope and mandatory test-design separation; `OWNER-DEVICE-VERIFICATION.md`, complete directive | Independent frozen oracles, genuine non-device persistence/communication, separate #63 runtime/#61 owner lanes; central work remains held |

D1 defines the requested replacement behavior. The original documents require
bound approvals, current authority and safe original-operation recovery; they do
not independently specify a retirement API or the numeric ceremony-retention bound.
Those details are not presented as quotations from the original requirements.

## Scoped replacement behavior (D1)

1. Expiry/revocation observations do not permanently retire an approval. Cached
   time, permission denial, missing notifications, an old receipt, a submitted flag
   or an absent lookup result never authorize replacement.
2. Retirement is the requester's explicit cancellation of that requester's exact
   unconsumed approval. The current Master must validate current REQUEST authority
   for the bound original operation and current admitted session/device. APPROVE,
   PERFORM, an approver role or a receipt alone grants no retirement authority.
3. A replacement gate requires an authoritative durable permanent fence against
   every later consumption of the selected old approval **and** conclusive absence
   of business commit at the same serialized authoritative boundary. Consumption
   and permanent retirement cannot both win. Retirement preserves the original
   receipt/evidence and neither issues an approval nor submits business work.
4. After the gate, the requester explicitly begins a new review of the unchanged
   original input. Normal current REQUEST checks and the approver's own current
   authentication/APPROVE checks apply. New issuance has a distinct approval and
   issuance identity; the original business identity is preserved. The requester
   must separately submit the business action. Issuance or recovery never submits it.
5. Unknown issuance, business or retirement fate remains lookup-only under its
   saved original identities. Preserve evidence and do not mint a new identity from
   absence. A later unknown/retained business result takes precedence over a prior
   retirement receipt; a committed original is recovered once, without replacement.
6. Only the latest selected issued approval's exact current authoritative
   disposition can authorize its next explicit replacement. AP0's retirement
   cannot retire/replace AP1. Each previous retired receipt remains append-only.
7. Changing the rule, publication, requester-policy revision or any other pinned
   business input is not in-place approval replacement. Refuse the mutation. A
   separately reviewed new business request requires a conclusively safe original
   business disposition; no automatic new request is permitted by this packet.
8. Durable client retention permits **16 previous archived ceremonies** per
   original, plus the separately retained current issued/retired ceremony. At 15
   previous, explicit begin after confirmed current retirement archives the current
   receipt as the 16th and opens one review. At 16 previous, current retirement is
   still permitted in its existing slot, but begin refuses before a new archive,
   preview, identity or issuance. Preserve all previous and current receipts; never
   truncate, purge or create a new business operation to escape the bound. Capacity
   is a retention constraint and supplies no security authority.

## Whole-case oracle and binding boundary

Every target case starts from genuine prior prerequisite actions in F1 and a real
issued approval obtained from the approving person's own authentication. Pin the
original business fields from independent protected prior reads before approval;
never derive expected fields from the proof being tested. For each target action,
the earlier committed prerequisites remain unchanged. Count logical target origins,
not private database rows. Read current authority, issuance, retirement, original
business outcome, document/retention joins and durable client recovery through
fresh authorized production views, including fresh connections and process restart.

All non-business stages and refusals leave the prior custody cut unchanged and
add zero business consumption, movement, qualification, financial or business
outbox origins. After a separately explicit business submit, F1's exact next cut
and one original result/audit/journal/outbox join are required. A is 24 originally;
B is 6. The full journey ends with A 14 uninspected held/6 passed held/1 rejected
held/3 dispatched, B 6 uninspected held, and 27 held units. Every stage remains
`UNPRICED_UNRESOLVED` with the fixed regular-stock/money vector in the fixtures.
Unknown physical departure remains explicitly unresolved; it is never dispatched
again merely because a lookup is absent.

Required applicable L1/L2/L3/L5 and non-device application integration use actual
production authentication/approval/retirement/business handlers, durable client
storage, production SQLite drivers, protected one-device adapter and genuine
supported local RPC. Pure reducer, projection or carrier tests cannot pass a whole
case. BASE-OFFLINE is N0/N1/N2; N3/N4/N5/N6/N7 add the saved fault profiles.
No central service is substituted for the held central phase.

Production issuance/retirement/lookup projections, normalized wire/digest codec,
expiry time source/precision/equality boundary, native secure sessions/storage,
current grant/history readers and transport error mapping remain **UNBOUND**.
Bind public behavior-only contracts before execution without changing semantic
equal/different fields or expected outcomes. No TTL, equality-at-expiry default,
approving interactive-session continuity rule, native signature or ID algorithm is
invented. The retirement receipt must actually prove D1's fence and non-commit;
the fixture is not that proof.

Installed Android emulator, iOS simulator, physical Windows/macOS/Android/iPhone/
iPad Master/Client and peripheral/owner variants remain NOT_RUN in the separate
runtime/acceptance campaigns. Use all five protected one-device roles and the 25
ordered Master/Client pairs for critical recovery/permission/lifecycle variants.
Actual minimum OS/CPU/driver/device is UNBOUND. Pending native execution does not
waive required non-device integration or unresolved implementation defects. This
packet establishes frozen expectations only; central implementation and
verification remain held.
