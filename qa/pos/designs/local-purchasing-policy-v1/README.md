# Local purchasing policy — candidate test specification

Version: **0.1.0-candidate**. Design state: **UNFROZEN**. Execution state: **NOT_RUN**.
All cases are proposed oracles pending review and contract binding. No application,
transport, database, central service or installed device has been exercised by this
specification. Artifact validation does not count as a business test.

## Scope and authority

This design covers company-scoped purchasing-policy publication intent, delivery,
atomic branch activation, current-policy enforcement, bounded approvals, protected
purchasing reads and durable retry/restart behavior. It uses original requirements
and synthetic local fixtures. It does not establish complete purchasing, receiving,
invoice, settlement, valuation, reporting or checkout acceptance.

Company-wide publication belongs to central administration. The branch master
validates and activates delivered policy and remains the sole local writer. A
company draft or publication record is not evidence of branch activation. Actual
central publication, central IAM and central dashboard/ACK verification are
**CENTRAL_HELD / NOT_RUN** until the owner separately authorizes that phase
[OD item 4; B §1; P §2]. Local candidates use an explicitly synthetic qualification
fixture for already-provisioned behavior. It must not create a new issuer, trust
format, fake central service or default production administrator.

The current activated policy governs fresh commands and protected queries. A
pending central revocation does not take effect at a disconnected master. Once
validated activation commits, an old token or client policy reference cannot
preserve revoked authority. A historical committed result is recovered rather than
re-executed under the new policy [C §1; B §§5.2–5.3].

## Requirement citation key

Line references below refer to the hashed original files in source-manifest.json.

| Key | Original source and relevant sections |
| --- | --- |
| OD | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), items 2–4 and mandatory test-design separation |
| C | [Company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1 L7–25; §2 L29–35; §7 L125–136; §8 L140–148 |
| P | [Purchasing design](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md), §1 L7–19; §2 L25–33; §3 L37–41; §8 L95–99; §9 L105–114 |
| O | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 L26–30; §11 L262–282; §12 L298–334 |
| B | [Domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §1 L13–23; §2.1–2.3 L31–64; §3 L70–76; §4.1 L91–101; §4.2 L111–115; §5 L272–311; §6 L324–329; §7 L335–347; §10 L389–395; §11 L411–417 |
| S | [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), CFG-02–08 L147–153; TAX-07 L123; REL-01–04/10 L131–140; PUR-04/10/16 L188/194/200; completion L215–219 |
| Q | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5 L30–125; Q-DB-03/04/06 L153–156; Q-BE-08/09 L175–176; Q-SEC-04/05/06/09 L190–195; Q-RES-01/02/04/09/12 L206–217; Q-UX-10 L264 |

Scenario links describe this design's contribution, not a claim that the entire
original scenario or engineering gate is covered or passed. Central-held cases
remain recorded in the inventory and cannot count toward local or central passes.

## Logical fixtures and observable assertions

fixtures.json defines business fixtures, not a production DTO, provisioning format,
policy DSL or trust envelope. Labels are stable within this candidate; synthetic
UUIDs identify entities and operations. Bind them through an approved public
contract before freezing. Revision strings and EGP minor-unit strings follow B
§2.1. No timestamp determines release order or authority.

Every case starts from its own reset fixture. BR-A2 uses its separately scoped B0-A2 equivalent where stated. Base B0 has POL-11 active at BR-A1,
10 custody/sellable units, zero reservations, expected drawer cash EGP 1,000.00,
supplier payable zero, and no approved purchase commitments or receipt/invoice/
settlement records. Existing stock/cash are established through qualified production setup with their
original ledger records retained. Movement counts below are new effects after
that fixture cut. Prepared requests are PendingApproval and cause no stock,
payable or payment effect. Approval creates an approved supplier commitment; it
is not receipt, invoice or payment [P §1].

The following named assertions apply wherever a case references them:

- **NE-POLICY:** active release identity, revision, purchasing rules, activated
  grants and existing history equal the pre-action snapshot. No successful local
  application result, activation journal event or applied-success outbox is added
  for the rejected request. Rejected/staged/conflict records may be retained.
- **NE-PURCHASE:** the target request retains its prior lifecycle/revision and
  approval-consumption state; approved commitments and branch allowances do not
  change. Custody/sellable quantity stays 10, reservation stays zero, drawer cash
  stays EGP 1,000.00, supplier payable stays zero, and no receipt, invoice,
  settlement, stock movement or cash movement is created. No committed purchasing
  result or business-success journal/outbox effect is added. A durable rejection
  result and security/rejection audit may be recorded; do not confuse those with
  business effects. If a case establishes earlier successful work, compare against
  that case's pre-action snapshot rather than resetting it to B0.
- **ONCE:** one logical activation or approved commitment, one original durable
  business result and its original actor/source identity; no second business effect
  on duplicate delivery, transport replay, recovery or outbox retransmission.
  Attempt/security audits and physical transmission counts may exceed one.
- **READ-CURRENT:** assertions use independently authorized read projections and,
  for L2, a fresh production database connection/process. Command return values
  alone are insufficient. Inspect active policy, request/approval state, operation
  result, journal, application-result outbox and protected views as applicable.

Exact business outcomes are specified in cases.md where the original contract is
determined. LPP-ACT-009 records the unresolved final catch-up oracle under C07.
Error families/status meanings
come from B §5. Literal wire codes, endpoints and localized wording require the
bindings below. A transport exception is not a conclusive business rejection.

## Required binding decisions before freeze

| ID | Missing public contract/prerequisite | Constraint already required |
| --- | --- | --- |
| C01 | Qualified synthetic provisioning/delivery entry point, company-origin verification and invalid-origin/manifest fixtures | Do not mint a new issuer or invent signatures/keys/hash canonicalization. Only authenticated, company/branch-scoped input may activate; invalid input preserves the old usable configuration. |
| C02 | Release component/dependency/schema manifest, stage/apply interface, automatic versus explicit application actor, and authorized application-result projection | Activation is atomic and ordered. Local validation/application must not confer central publication authority. Neither a staged component nor receipt of bytes proves activation. |
| C03 | Stable config.apply operation binding, original application outcome/revision representation, source identity and safe retry/result lookup | Same branch operation identity/content recovers one original outcome; changed semantic payload/actor conflicts or is denied. Separate immutable release identity from transient transport IDs. |
| C04 | Literal error codes, action-limit calculation contract, approval-consumption procedure, read/export/subscription APIs, invalidation events/cursors and safe revoked-user recovery projection | Fresh work uses current activated permissions; stale approvals cannot bypass them. Bind the zero-tax fixtures without adding a new business rule. Revoke protected cache/stream access after activation; another actor cannot adopt the operation. |
| C05 | Exact pending/applied/rejected UI/status surfaces and recovery navigation | Show only known intent/freshness. An offline master need not know an undelivered revision. A publication/ACK claim requires real authoritative evidence; central evidence remains held. |
| C06 | Treatment of already-approved, unfulfilled PO work when supplier/amount rules tighten | Preserve historical approved commitments and actors. This design does not invent grandfathering or cancellation of later receiving/settlement work; those transitions require a separate clarified oracle. |
| C07 | Multi-release offline catch-up after an intermediate release is no longer valid: meaning of validity, which trusted time/authority validates it, full-snapshot versus incremental dependencies, whether intermediate history may be staged without activation, and whether a newer complete release can skip intermediate activation | The cited originals require complete authenticated ordered activation and preservation of the old usable configuration; they do not specify release-expiry/skip/chain semantics. Do not invent validity timestamps or impose an expiry/cloud lease on an old still-valid provisioned configuration. C07 must define whether intermediate content is admissible for activation or verified history and whether the newer snapshot is independently eligible. LPP-ACT-009 remains conditional and cannot freeze until this behavior is agreed. |

Unresolved bindings must be resolved from requirements/approved behavior contracts,
not implementation explanations. A binding may identify the real boundary but must
not weaken a rejection, atomicity, current-access or retry assertion. A changed
business expectation requires a separately versioned rationale retaining this
candidate. Freeze cases, fixtures, binding decisions and hashes before execution.

## Execution matrix and evidence

Use L2 actual production Room/SQLite paths, L3 protected same-device adapter and
actual local RPC, L4 installed CMP UI, and L5 fault/race injection where assigned.
No L1-only or in-memory evidence can satisfy these local integration oracles.
Apply ALL-MASTER and applicable ALL-CLIENT profiles from Q §4.3; one-device runs
use the protected adapter. Role-change/lifecycle cases need explicit platform
variants. Simulator evidence does not qualify physical iPhone/iPad. Central cases
require CMP-ADMIN/CENTRAL but remain CENTRAL_HELD. Arabic RTL/English LTR and
touch/keyboard/shortcut variants use the same authorization outcomes where UI is
involved.

The case profile field uses original N1/N2/N3/N4/N5/N7 meanings in Q §4.2. Local
runs with synthetic policy input must disclose that real central service proof is
absent. Do not fake N0 central reachability. Inject before commit, after commit
before response, restart and lost ACK only at real boundaries, and retain the
schedule. A rejection must be independently observed without side effects.

For every eventual execution record exact tested revision/artifact, frozen design
and fixture hashes, platform roles, network/fault schedule, binding version,
original operation identities, pre/post authorized observations, actual outcome
and evidence. NOT_RUN, BLOCKED, CENTRAL_HELD, FAIL and unverified platform results
never count as passes. Owner manual acceptance and central authorization remain
separate from development verification.
