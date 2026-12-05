# Local pricing original workflow — design v1

Status: **FROZEN v1 on 1 November 2026; NOT RUN**. Cases and fixture expectations
are preserved from the final requirements-only design. The fixture
`status` retains its original authoring label; it is not an execution result.
This directory specifies requirements and expected observations. It contains no execution evidence or completion claim.
`cases.md` has 18 portable cases and five separately tracked native/device cases;
`fixtures.json` contains synthetic business facts, exact arithmetic and unresolved
bindings. Logical labels are fixture references, not a production schema or API.
`C-STD-5` and `C-STD-6` label revisions 5 and 6 of the **same** stable company
price rule/context for COMP-FOOD/P-RED/V-RED/STANDARD. Their suffixes identify source
versions; they do not require changing stable rule, context, product or variant
identity. Bind supersession to that same relevant identity, not two unrelated
rules or contexts. `O-STD-5` and `O-STD-6` identify distinct accepted branch
changes bound to those respective versions of the same company price context.

The bounded workflow is authenticated company-price/policy receipt, validated
local activation, authorized branch override and inheritance/reset, current-price
selection, preserved originals, identity recovery and bounded retained history.
It includes one sale/return sentinel to establish that later catalog changes do
not rewrite money already promised or paid.

Receipt, staging and activation are distinct observations. An explicit activation
boundary does **not** prescribe a manual button or cashier approval: the original
automatic delivery path may perform that transition. A received or centrally
accepted intent is insufficient evidence of branch activation. Valid packages
must eventually activate through the authorized production path; invalid or
incomplete packages leave the previous complete configuration usable.

## Execution and freeze rules

- Freeze/version the cases, fixture facts, assertions and expectations before
  execution. Retain this version when a separately justified correction is needed.
- L1 means portable business/contract checks. L2 means actual production local
  persistence/runtime, read through a fresh production connection. L3-local means
  the production protected same-device adapter or authenticated local transport.
  In-memory repositories and command-return-only assertions cannot substitute for
  L2/L3 evidence. L1 success alone cannot close an integrated workflow.
- Bind procedure names, legitimate identities, storage drivers and envelopes to
  existing published production contracts. Binding may rename a logical fixture
  label; it cannot change its company, actor, source revision, amount, eligibility,
  expectations or operation identity semantics. No new wire format, signature,
  cryptographic algorithm or fabricated company authority is specified here.
- Package source/authentication input `B-RELEASE` must come from a qualified,
  explicitly identified synthetic local provisioning/release fixture accepted by
  the real production validation path. A bypass of source validation is a gap.
  If this input is unavailable, keep the affected receipt/activation integration
  variants UNBOUND; run concrete independent pricing rules where possible.
- Only synthetic local data may be used. Real central authoring/publication,
  central ingestion/reporting and central recovery verification remain
  **CENTRAL-DEFERRED** until separate owner authorization. They are not passes.
- Each mutator uses the common expansion in `cases.md`. Record actual production
  revision, environment, driver/adapter, original scenario/gate, evidence and
  actual result. Use NOT RUN, UNBOUND, BLOCKED, FAIL and PASS distinctly.
- Native/device cases have their own platform/minimum-OS/data prerequisites and
  unchanged expectations. Pending native or owner execution does not excuse
  missing production integration, known defects or failed required non-device
  checks. Portable checks do not establish physical custody or native lifecycle.

## Requirement source citations

All sources below are the archived original requirements or explicitly assigned
owner directives. Original source versions and hashes are registered in
[`original-manifest.json`](../../requirements/original-manifest.json). Section and
line references identify requirements, not a current implementation.

| Key | Original source section and lines | Contract used |
| --- | --- | --- |
| S-AUTH | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1, lines 5–25; [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §1, lines 9–23 | Company authority, separate branch accounts, action/scope grants, both ceilings, explicit deny, approval binding, activated policy and no self-elevation |
| S-REV | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §3, lines 40–50; [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §3, lines 37–47 | Exact relevant revision binding; 100/r5 → branch 120/r5 → company 150/r6; current source; unrelated overrides survive |
| S-RESET | [Architecture proposal](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §3.1, lines 89–107 and §22, line 701 | Separate company/branch price ownership, inheritance/reset, other branches intact and immutable historical receipts |
| S-ACT | [Architecture proposal](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §14, lines 354–386; [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §3, line 70; [Task requirements](../../requirements/original/POS_AGENT_TASKS.md), T24, lines 178–180 | Authenticated unique receipt, scope/version/dependency/schema validation, staging, atomic activation, invalid package reason, duplicate/out-of-order handling; no unnecessary manual cashier approval |
| S-CONTEXT | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §3, lines 39–43 and §4, lines 51–57; [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), PRC-01, line 159 | Explicit channel contexts, quantity/date/product/variant eligibility, declared priority, stable rule-ID tie-break and overlap preview |
| S-SNAPSHOT | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §3, lines 48–50; [Architecture proposal](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §15, lines 388–407; [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §3, line 47 | Preserve protected/quoted/paid/collection-locked originals; eligible draft repricing is separately configured and visible before collection |
| S-NUM | [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §2.1, lines 30–46; [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §10, lines 240–250 | EGP two minor digits, exact quantity/unit-price precision, bounded revisions, overflow rejection, default half-up posting and mixed inclusive/exclusive tax |
| S-OP | [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §2.1, line 32; §5.3–5.4, lines 287–311; [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §2, lines 28–42; §5, lines 110–125 | Original operation/actor, immutable committed result, deterministic recorded refusal, mismatch denial, truthful unknown/in-progress state and no repeated effects |
| S-READ | [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §6, lines 327–329; [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §8, lines 138–146; [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), Q-DB-07, line 157 | Scoped/redacted projection, stable indexed sort, count/byte bounds, consistent authorized snapshot/cut, expired-cursor recovery and bounded offline lists |
| S-RECOVERY | [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §8, lines 364–366 and §10, lines 389–393; [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), Q-DB-03/04/06/09/10, lines 153–160; Q-RES-02/08/09/10/13, lines 207–218 | All-or-none durability, coherent recovery including price dependencies/results, safe incompatible/corrupt refusal, fresh sessions and preserved original representation |
| S-SEC | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), Q-SEC-04/05/06/09, lines 190–195; Q-RES-01, line 206 | Permission/approval activation races, protected caches/cursors, original attribution after user change and authorized operation recovery after an approved authority change |
| S-RETURN | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §4, lines 57–59 and §5, lines 63–86; [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §3, line 50 | Same-branch original paid allocations, inspection, remaining entitlement and actual refund evidence separate from return acceptance |
| S-WEIGHT-COST | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §3, line 45 and §6, line 117; [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §7, line 194 | Supplier cost cannot publish a selling-price change; weighted/price-encoded barcode cannot silently bypass the current company price |
| S-PLATFORM | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §4.2–4.3, lines 86–108; §12, lines 250–266 | N0–N8 profiles, production drivers/adapters, all supported master/client platforms, native CMP administration, Arabic/English and hardware/assistive verification |
| S-SCALE | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §13, lines 268–291 | P2: 100,000 active SKUs, one million retained journal events, 250,000 queued events; justified indexes, bounded paging/memory and foreground progress; provisional performance targets |
| S-DIRECTIVE | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), independent verification and local/central boundary; [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), received 1 November 2026 | Requirements-only frozen design, genuine local integration, separate deferred native/device execution and central hold |

Scenario references in cases point to the [141 original acceptance
scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md). The relevant
original traceability rows are TAX-01/02/03/04/07, CFG-01/02/03/04/05/06/08,
PRC-01/02/06, CAT-03, STK-05, RET-09 and REL-01/03/04/07/08/09/10 in
[`POS_TEST_TRACEABILITY.csv`](../../requirements/original/POS_TEST_TRACEABILITY.csv).
This design covers the assigned workflow and applicable gates, not all 141 rows.

## Decisions and binding gaps

The following gaps are not permission to alter an oracle or label a check PASS.
Keep local implementation omissions distinct from missing native/owner inputs.

| ID | Required binding/decision | Effect |
| --- | --- | --- |
| B-RELEASE | Existing legitimate local synthetic company release/provisioning source, envelope and current production origin/scope/dependency validation contract | Receipt/authenticity and full activation integration are UNBOUND until available; do not emulate an unauthorized company server |
| B-PUBLIC | Existing production commands, reset entry point, history/read projections, published stable errors and operation-result recovery permission | Wiring prerequisite; an absent required production path is an implementation/integration gap |
| B-DRIVER | Selected actual production SQLite driver/durability/transport for each portable and native target | L2/L3 evidence must name it; JVM evidence does not establish other drivers |
| B-ORDER | Published ordering direction for an otherwise equal-priority stable rule-ID tie; effective-period endpoint inclusivity | LP-06 exact tie source and date-endpoint variants remain UNBOUND. LP-05 uses declared unequal priority or non-boundary instants and has concrete sources |
| B-DEVIATION | Any additional public branch-price-deviation contract: reference price, increase/decrease direction, per-unit versus aggregate limit and percentage meaning | LP-08 fixes original manual-discount arithmetic on an unpromoted current 100 unit. It does not invent a universal branch-override deviation formula. Add a separately frozen original/public-contract fixture for a further branch-deviation assertion |
| B-HISTORY | Existing stable history projection and consistent snapshot/cut/cursor representation, row/byte budget inputs and retained-record classifications | No wire high-water field is prescribed. The logical cut/current-source assertions remain mandatory; wiring cannot substitute a moving query while claiming fixed-cut completeness |
| B-RETENTION | Actual configured retention and locally accessible protected archive, plus original/public expiry route | Never invent a short price TTL or delete retained originals to pass paging; unresolved evidence is preserved. Journal cursor expiry must use the original safe snapshot route |
| B-NATIVE | Exact candidate builds, supported minimum OS per target, admitted devices, topology/lifecycle settings, approved barcode format, peripheral models and witnessed custody data | LP-N01–N05 remain NOT RUN/UNBOUND until bound; local policy/price expectations remain unchanged |
