# Unpriced arrival retirement — received no-admission supplement

Version 2 freezes eight arrival-specific cases for #52, all NOT RUN. It adds a
concrete requester-origin unpriced Record fixture to the received no-admission
requirements. It does not replace or reinterpret the manual-discount fixture in
[the earlier supplement](../approval-retirement-no-admission/README.md); that
workflow's cases remain UNBOUND for arrival verification.

[Cases](cases.md), [fixtures](fixtures.json) and [freeze](freeze.json) are separate
from the earlier version. Bind fixture aliases to existing valid public types only
after freeze; preserve their equality/distinctness, quantity, document bytes,
source coordinates, original requester, selected rule and confirmation. These are
observable fixture values, not a proposed production API or persistence schema.

## Sources

| Key | Requirements and sections |
| --- | --- |
| R1–R7/RL | [No-admission retirement contract](../../contracts/LOCAL-APPROVAL-RETIREMENT-NO-ADMISSION.md), Observable requirements 1–7 and Explicit remaining limitation |
| A | [Unpriced arrival behavior](../../contracts/unpriced-arrival-direct-workflow.md), Physical meaning; Authorization and original evidence; Consistency and verification boundaries |
| PR | [Purchasing/receiving](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md), §§1–4 separate effects/authority/units/custody; §6 original custody; §§8–9 originals and command boundaries |
| O | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 original account; §4 cash custody; §11 receiving/invoice/payment separation |
| B | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§3/4.2 pending evidence; §§5.1–5.4 exact identity/recovery; §10 compatibility; §11 scenario families |
| P | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1 bound approval/current authority; §8 recovery |
| Q | [Test/quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3–5 layers/profiles/failure variants and case-specific Q-gates |
| OM/OV | [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md) and [deferred runtime verification](../../requirements/OWNER-DEVICE-VERIFICATION.md), all requirements |
| OD/OS | [Local verification directive](../../requirements/OWNER-DIRECTIVE.md), Test-design separation; [original manifest](../../requirements/original-manifest.json), source identity |

Original family mappings are PUR-01–16, CFG-01–08, REL-01–10 and UX-01–08 through
B §11. They are references, not individual-scenario or whole-Q-gate closure claims.

## Concrete scope and limits

The original action is Record, with 2 cartons × 12 units/carton = 24 observed units,
supplier-owned uninspected held custody, a single Separate purchasing approval rule
and explicit retention selection. One required PDF original delivery observation is
selected; zero optional documents are selected. No price, invoice or settlement
exists. Inspection is not passed by default. The original input is unapproved;
an issuance receipt is retained evidence, not approval consumption or current authority.

The physical observation and its captured original exist before retirement. This
fixture makes no successful non-Direct Record posting claim. The arrival contract
keeps Separate/NamedSelf business routes refused until genuine approval-consumption
and original-history integration exists. No-admission cannot change the selected
Separate route to Direct, fill missing integration or submit Record/Qualify/Reject/
Dispatch. No sellable stock, valuation, invoice, payable, payment, cash movement or
PO receipt allocation follows from retirement presentation or lookup.

Core evidence is bounded public representation/gateway/controller behavior plus
the real client journal and a fresh production-store connection. Controlled replies
do not prove endpoint admission/fencing. Supplied originals/receipts do not prove
genuine source/history authenticity; bind those through the existing supported
synthetic qualification sources or leave the variant UNBOUND. Source generation zero
is an exact coordinate, not a default for missing history. Hash agreement is not authority.

Use synthetic already-provisioned local data and deterministic finite schedules.
Core profiles are N1/N2; N3/N4/N5/N7 apply to interruptions, reply order, reopen and
current authority. Record actual target/driver/adapter and evidence boundary.
Unrun native/device cases stay unverified under OV. Central work remains held.
No new production routes, positive native business campaign, lost-negative service
or full replacement ceremony is required or claimed.

Exact response origin remains necessary even with equal supplied coordinates.
Lost negative, accepted work/cancellation, later rejected copies, lookup absence and
unconsumed issuance cannot be reinterpreted as received no-admission. Broader
whole/native/replay/lost-negative work remains UNBOUND.

Preserve these frozen inputs/outcomes. A correction needs a new independently
sourced version/rationale and retains the earlier expectation and observed result.

## Version 2 compatibility correction

See [rationale.md](rationale.md). The unchanged v1 fixture used text/plain and stays
UNBOUND for public arrival-media binding. This version supplies distinct complete
[original-A.pdf](original-A.pdf) and [original-B.pdf](original-B.pdf) fixtures:
A contains only A's 24-unit observation, B only B's 12-unit observation. Each Record
selects exactly one original. Their contents, sizes and digests differ.

PR §8 requires retained supplier documents and bounded durable evidence; B §4.9
requires attachment media type, byte size and hash. The permitted original sources
do not enumerate PDF/JPEG/PNG. Choosing application/pdf therefore corrects fixture
compatibility with the assigned observable supported-media constraint; it does not
claim those sources prohibit other formats. Exact PDF bytes remain synthetic and
provide no positive native originality, signed-rule authority or genuine history.
