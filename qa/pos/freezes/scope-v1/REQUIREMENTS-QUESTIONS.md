# Genuine owner/deployment questions

These are unresolved external facts in the original requirements, not proposed exclusions or reasons to stop unblocked local work. The local branch architecture, all four activities, five platform roles, branch-local accounts, same-branch returns, company price priority, cash/stock rules, native administration, and optional standby are already settled. No implementation question is being sent to the owner.

## RQ-FISCAL — Actual launch companies and fiscal obligations

**Question:** Which legal entities, registrations, invoice/e-receipt document regimes, product/service tax classifications and legal submission/outage rules apply to the intended launch companies?

- **Recommended now:** Continue local tests with clearly synthetic, explicitly versioned tax/document policies; retain actual fiscal submission and legal-compliance qualification as unverified until the owner supplies the launch facts and authorizes the relevant later sandbox work.
- **When available:** Supply the launch classification/configuration facts through the appropriate secure process and separately authorize the real official sandbox qualification. Do not put credentials in this design or ordinary notifications.

An inclusive-price checkbox and the illustrative 14% example are not legal classification or fiscal acceptance. Local receipt/correction numbering, exact tax allocation, durable submission state and accounting source mappings remain required now.

**Sources:** `requirements/original/POS_OPEN_DECISIONS_REVIEW.md` §3; `POS_OPERATIONAL_SPECIFICATION.md` §10; `POS_TEST_AND_QUALITY_PLAN.md` §14.

## RQ-DEVICES — Named hands-on hardware and peripheral profiles

**Question:** Which actual Windows/macOS/Android/iPhone/iPad devices, OS versions/CPU architectures, LAN topology and printer/scanner/scale/drawer models/interfaces will be available for owner testing and eventual deployment?

- **Recommended:** Use the accepted five platform roles and the original provisional qualification profiles while gathering named physical devices; explicitly leave missing physical/profile checks unverified.
- **If legacy/specific hardware is mandatory:** Name those exact devices/OS/interfaces so compatibility can be measured and documented rather than assumed from one library's minimum version.

This does not authorize dropping a platform, claiming physical iPhone/iPad evidence from a simulator, assuming every peripheral works on every OS, or treating manual weight entry as proof of a scale adapter. The 25 ordered two-device role pairs and five separate protected one-device profiles remain in the design.

**Sources:** `POS_OPEN_DECISIONS_REVIEW.md` introduction and §3; `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md` §4; `POS_TEST_AND_QUALITY_PLAN.md` §§4.3,14.

## RQ-LOAD — Real branch workload beyond provisional capacity profiles

**Question:** What branch/client counts, active SKU counts, daily/peak activity, retained history and maximum expected offline backlog characterize the intended businesses?

- **Recommended:** Continue with the already accepted P0/P1/P2, 24-hour offline and 72-hour mixed-soak profiles; treat measured results as named-profile evidence, not universal capacity promises.
- **If supplied:** Add the actual higher/different business mixes as separately versioned workload fixtures and qualify them without weakening stock/money/single-writer safety.

No additional owner decision is needed to start the provisional profiles. A missed target must be measured and resolved or honestly reported, not converted into an invented functional scope reduction.

**Sources:** `POS_OPEN_DECISIONS_REVIEW.md` §3; `POS_TEST_AND_QUALITY_PLAN.md` §13.

## RQ-INTEGRATIONS — Specifically required external or legacy systems

**Question:** Are any named accounting, ecommerce, delivery-marketplace or legacy-data integrations mandatory for the intended launch, beyond the specified local operational accounting export and manual external-payment attestation?

- **Recommended:** Verify the specified local source documents, exports, supplier subledger and synthetic external-payment recording now; do not invent third-party connectors or bank authorization.
- **If a connector is mandatory:** Name its system, business obligation and authorized qualification environment for a separately specified integration. Preserve all existing local acceptance requirements.

No direct bank integration, full statutory general ledger, payroll or unrestricted marketplace product is implied by the original POS baseline. Conversely, complete local supplier/cash/cost records and accounting export are not excluded.

**Sources:** `POS_OPEN_DECISIONS_REVIEW.md` §3; `POS_OPERATIONAL_SPECIFICATION.md` §§9,11; `POS_PURCHASING_AND_RECEIVING_DESIGN.md` §1.

## RQ-RETENTION — Applicable long-term local evidence and recovery retention

**Question:** What actual longest promised warranty/commercial return terms and mandatory financial/evidence retention periods apply to the launch catalog and entities?

- **Recommended until supplied:** Preserve all synthetic qualification history and unresolved evidence; test configurable local/archive retrieval and never delete pending financial, remedy or unacknowledged recovery evidence on a short retry/age timeout.
- **When supplied:** Freeze the actual legal/commercial retention and backup-rotation policy with local storage sizing; add boundary tests for the longest applicable window and unresolved claims.

The initial category-specific 14/30-day baseline does not erase continuing rights or establish a universal financial retention period. Original receipts/serials/allocations needed for promised offline remedies must stay locally accessible, including via a protected local archive.

**Sources:** `POS_OPEN_DECISIONS_REVIEW.md` §4/T07; `POS_COMPANY_POLICIES_AND_CATALOG.md` §5; `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §19.

## Not an open owner question: initial provisioning while central work is held

`requirements/OWNER-DIRECTIVE.md` already permits a clearly identified synthetic local qualification provisioning fixture for **already-provisioned** behavior, and prohibits a fake central service or insecure default production administrator. This design uses that permission, without claiming trusted initial central registration. Actual local employee activation/reset/disable, sessions/revocation, device admission, permissions and recovery access must still run through production paths. An authenticated offline first-install product is described as a separate deployment option in the original requirements; it is neither silently assumed nor required to replace the held central phase. Real initial central registration and the real central recovery source remain explicitly deferred until owner approval, not passed.
