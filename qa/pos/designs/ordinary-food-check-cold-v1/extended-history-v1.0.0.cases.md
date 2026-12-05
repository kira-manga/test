# Supporting extended ordinary history — 257 unused suppliers

**Adjunct version 1.0.0 · 6 November 2026 · FROZEN before source binding/execution · NOT RUN.**
This supports **OFC-COLD-101/102, base v1.1.0**, without changing [cases.md](cases.md)
or [fixtures.json](fixtures.json). [Adjunct fixtures](extended-history-v1.0.0.fixtures.json)
define the exact expandable IDs/inputs and assertions.

The supporting workload is exactly **257 distinct successful local supplier
creations per Restaurant/Café profile**, satisfying the requested minimum of 257.
This number is an explicit workload parameter; originals require authority and
durable history/recovery, rather than a numerical 257 boundary. It introduces
no FOOD or whole-procurement qualification.

## Original authority and exact workload

[Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
§4.8 permits local supplier additions with delegated/preallocated identity or
pending company publication. [Purchasing specification](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md)
§§2,9 requires the branch Master and ordinary current authorization, stable
operation IDs and durable results/audit/outboxes. [Company policy](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md)
§1 requires activated current grants; a manager role, pairing or client grant is
insufficient. No central-publication success is inferred.

Before this workload, the already-provisioned local branch has a named active
administrator, non-revoked current session, admitted correct-branch device and
activated company delegation covering the **exact 257 preallocated unused supplier
identities** and metadata creation/read/original-result recovery. Restaurant uses
administrator UUID ending 000034; Café uses the separately specified synthetic
administrator ending 000054. This extra authority fixture does not change the
base check creator, owner, earlier actors or their permissions. No pending
central intent, omitted ceiling or default authority qualifies.

For integer i from 1 through 257, in increasing order:

| Exact input | Restaurant | Café |
| --- | --- | --- |
| Supplier UUID | b70e0001-0000-4000-8000- plus i padded to 12 decimal digits | b70e0002-0000-4000-8000- plus i padded to 12 decimal digits |
| Operation UUID | b70f0001-0000-4000-8000- plus i padded to 12 decimal digits | b70f0002-0000-4000-8000- plus i padded to 12 decimal digits |
| Supplier reference | SUP-R- plus i padded to 4 digits | SUP-C- plus i padded to 4 digits |
| Display name | Synthetic unused supplier R followed by one space and i padded to 4 digits | Synthetic unused supplier C followed by one space and i padded to 4 digits |

Every target supplier starts **absent**. Each request is an ordinary production
metadata addition, using the unchanged profile's trusted organization/company/
branch and the current administrator actor. Other optional inputs are omitted:
no tax/contact/legal identifier, product mapping, purchase, receipt, invoice,
opening obligation, stock/value allocation, payment or settlement is invented.

Save the original request/operation identity, submit that distinct creation once,
await its original durable **COMMITTED** result, and read its new authorized
membership before proceeding. No repeated updates, import/batch replacement,
shared business dependency or in-memory success substitutes for these 257
creations. Missing/rejected/unknown results do not count; preserve prior commits
and reject without command effects or recover unknown work under its original ID.

After step i, generated supplier IDs 1..i are present exactly once and future
generated IDs remain absent. After step 257, the exact new membership set and 257
original semantic operations/results exist. Previously existing unrelated
suppliers are unchanged. After cold reopen, each new supplier's exact reference,
name, original actor/operation/committed revision remains recoverable through
current authorized fresh directory/result views. Enumerate bounded pages as needed;
neither a single truncated page nor cached display proves the complete set.

## Supporting cases and protected results

**OFC-COLD-EXT-HIST-001 — Long history before OFC-COLD-101 preservation checkpoint.**
Prepare/assert the original R or C seed and authority fixture. Complete all 257
creations/results, then reassert the target preservation checkpoint without FOOD
mutation. Execute the original genuine orderly native close/reopen/authenticated
observations unchanged, plus current administrator supplier membership/result
readback. R stays **300 payable/outstanding, quantity 4, two lines, three issued
portions/tasks**; C stays **360, quantity 5, two lines, five issued portions/tasks**.

**OFC-COLD-EXT-HIST-002 — Long history before OFC-COLD-102's last edit.**
Complete all 257 creations/results **before** the unchanged one-item target edit.
Then run original variant I or U. I has **no unrelated business mutation after
the target commit**, then genuinely closes/reopens. U performs only the original
later unrelated check, then closes/reopens. No supplier creation/update occurs
after the target edit. R target stays **330, quantity 5, three lines**; C target
stays **440, quantity 6, three lines**. U's unrelated check stays R **60/quantity 2**
or C **160/quantity 2**, owned by the other cashier with no task/issue/tender.

For both cases, all 257 suppliers/results survive exactly once, while the base
check and every protected business outcome remain unchanged: original line/
portion/task/ownership/table identities and relationships; quotes/catalog prices;
preparation/fulfillment/status; earlier actors; stock quantities/reservations/
issued quantities/value/cost; cash/tenders/refunds/paid sale; and prior pending
work identities. Only ordinary supplier directory metadata and its original
audit/journal/outbox may be added. Logical business assertions prescribe no
physical storage row/job layout.

R available ingredients remain bread 8, meat 1,200 g, tea 98 g and cups 19.
C remains coffee 946 g, milk 4,400 ml, cups 17, bread 16 and cheese 920 g.
Collection/cash effect/refund due/paid-sale finalizations remain zero, collection
Unpaid, with the same active Master device and epoch **7**. Supplier administration
never reattributes the check to its administrator.

References for both: original [A](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md)
REL-04 and OWN-03 (also REL-01 for EXT-HIST-001); [Q](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md)
Q-DB-02/03/04 and Q-RES-09; D §§2.1,2.2,3,4.8,5.1–5.4,6;
Purchasing §§2,9; Company §1; [P](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md)
§§7,11,18.1,19; Q §§2,3,4.1,5,7,10.

## Binding, layers and explicit gaps

Bind independently to the actual ordinary local supplier-administration path,
current delegated/preallocated-identity checks, native durable close/reopen and
fresh protected reads. No sources or implementation algorithms were inspected.
Originals do not specify exact mandatory supplier wire fields; if the real public
contract cannot accept this basic metadata, record the required concrete
clarification. Do not silently add fabricated legal/contact data or a financial
dependency. A missing/broken supplier-authority/create/result path is a real
prerequisite gap, not a successful 257-creation workload.

Required L1 specification/authority/no-effect values and actual non-device L2
production persistence/runtime and L3 protected same-device/official P2pKit LAN
paths remain required. Keep original N1/N2 and all relevant Master/client platform
variants. Deferred L4/L6 emulator/simulator/device/owner runs remain distinct
NOT RUN/BLOCKED/FAIL until actually executed, per the [owner directive](../../requirements/OWNER-DEVICE-VERIFICATION.md).

Central implementation/verification remains held. No publication, global
cross-branch uniqueness, supplier procurement/settlement, new FOOD workflow or
whole-system readiness is established by this supporting history. The original
v1.1.0 freeze and all broader obligations remain retained, unexecuted and required.

