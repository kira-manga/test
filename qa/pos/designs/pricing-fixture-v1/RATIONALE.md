# TAX-01 synthetic fixture detail — pricing-fixture-v1

**Designer:** `/root/qa_pricing_fixture`, fresh requirements-only independent designer.  
**Implementer/executor:** none assigned by this design.  
**State:** `DRAFT_READY_FOR_LEAD_FREEZE`; **NOT RUN**. HOLD before source exposure.  
**Artifact:** `/root/projects/ukkera/ukkera-pos-independent-qa/designs/pricing-fixture-v1/fixture.json`  
**SHA-256:** `ed3823cd8e07fdc19ee315bf2b2665ce0d4f7afa51f58a460d1b8a7dd8b55384`.

This is an additive semantic input specification, not an implementation, runnable credential/package bundle, execution record, or permission to start the central phase. The lead freezes/version-controls the design after review. Original TAX-01 and this amendment remain unexecuted.

## What stays unchanged

The four assigned public extracts are incorporated by exact hash. Both `COM-TAX-01-I` and `COM-TAX-01-E`, their original numeric outcomes, all mandatory variants, platform/driver/mode requirements, and local/central/physical distinctions remain authoritative. No source freeze or other designer's directory was inspected.

| Original step | Identity retained | Required result |
| --- | --- | --- |
| 1: M sets 120.00 based on 5 | `48d04fdf-2b0e-5190-a5fc-25e225a1f7bc` | Effective **12000** minor; company base stays 10000/r5 |
| 2: M activates authentic local r6 input | `f4d2fb56-69aa-5be9-96ae-b8241264e7dc` | Actual atomic local activation; effective **15000** minor/r6 |
| 3: M submits a new old-base edit | `fb0a007d-ea03-5ad3-8a0b-8891ee72d6a9` | Conflict/superseded, never restore12000; history retained |
| 4: A queries SKU-P | No mutation ID | Authorized current price **15000**, without privileged fields |

Completing the fixture's unit/context/reason bindings does not authorize changing these semantic actions. Exact retry means the same initially bound body/actor/operation ID, not merely the same transport request. A recovered step-1 result can correctly describe the original12000 while the **current** price is15000; recovery must not reactivate the old override.

## Synthetic choices and their authority

Requirements mandate scoped company policy, bounded explicit permissions, exact relevant revisions, authenticated activation, and truthful current-versus-pending state. They do not supply launch merchants' numeric limits or actual credentials. The lead raised no requirements-only objection to the following **synthetic** instantiation; that is not merchant-policy approval.

| Detail chosen here | Reason / source |
| --- | --- |
| Existing O1/C1/C1-B1, actors M/A/B, separate A2; new aliases are deterministic under the supplied TAX-01 UUID rule | Preserve `BASE-v1` and frozen identity rule; blueprint §§1–2; no reused account across branches |
| One plain/default SKU-P variant; count unit EA; price per exactly1 EA; whole-unit quantity; EGP minor scale2, exact unit-price precision up to8 | Removes unit/variant ambiguity without changing100/120/150; blueprint §§2.1,4.3 |
| STANDARD context, one enabled TAKEAWAY channel, no channel-price override, promotions or charges; stated UTC half-open period, Africa/Cairo timezone | Explicit synthetic eligibility, not inferred merchant channels/hours; company policies §3 |
| EXCLUSIVE zero-rate `SYNTHETIC-NONFISCAL` tax; no tax-law claim | Shared frozen default plus an explicit inclusion choice; operational §10 |
| Company branch-edit caps50.00 EGP **AND**40%; M caps30.00 EGP **AND**25% | Finite settings, not hardcoded business constants; company policies §1 |
| Cap basis is absolute exact per-unit change from the current activated relevant **company** price, before tax/charges/promotions | Explicit synthetic comparison convention; never silently substitute stale company price, previous branch override, price total or rounded cents |
| M has direct bounded perform permission, no approval/administer/self-approval rights; separate authenticated-package activation permission | Direct performance is not self-approval or company-authoring authority; company policies §1; architecture §§9,14 |
| Explicit B denial, absent A mutation grant, constrained Q recovery of only the original three operation IDs | Denial/default-deny and preserved original actor; blueprint §§4.2,5.3,6 |
| Existing protected snapshots preserved; new lines use current prices | Original operational §3/company policies §3 default; S05 makes this non-vacuous independently |

None of these synthetic values selects real merchant limits, fiscal treatment, operating hours, named company delegations, actual signing custodians, or hardware. Those are launch configuration/owner facts. No unresolved owner business decision blocks this isolated semantic design. Concrete crypto/wire/credential material remains an explicit **execution prerequisite**, not an excuse to guess what current code supports.

### Independent arithmetic

- 100.00/120.00/150.00 EGP correspond to10000/12000/15000 minor units.
- Step1: `abs(12000−10000)=2000`; `2000/10000=20%`. Both company and M caps permit it.
- Step3, measured against **current** company r6: `abs(12000−15000)=3000`; `3000/15000=20%`. Both caps still permit the amount, but **base5 must fail against current6**. Stale revision is not accidentally hidden by a numeric permission denial.
- M's numeric interval at company100 is75–125 EGP; at company150 it is120–180 EGP. These intervals do not waive authentication, scope, policy or revision checks.
- 125.01 at r5 violates only M's25% ceiling;180.01 at r6 violates only M's30.00 amount ceiling.125.00000001 must not be rounded down to pass. Exact ratios, not binary floating tolerances, are the oracle.
- The company100→150 release is **not a branch override**. Its50% base-price change is authenticated company authority; M's25% and the company40% **branch-edit** ceilings cannot block original step2 or turn M into its author.
- Catalog120→150 creates no30.00 cash/revenue posting. With one unit, zero tax/discounts/charges, quote values are exactly the same minor values.

The extra current-r6 override at120 in S01 is expressly a **new** operation based on6. It never substitutes for original stale step3.

## Trust and binding prerequisites

The positive input is a complete authentic **local synthetic** package, with a separately provisioned active C1 signing authority, matching organization/company/branch/environment, exact context/unit/tax/policy dependencies, and a real signature over its bound content. Release names, hashes alone, or `trusted=true` cannot establish authenticity. M's delivery permission does not permit authoring, resigning, editing anchors or force-applying a rejected package. H remains a central identity, not a local cashier session.

The originals specify authenticated origin and validation, not a signature wire encoding or algorithm. The lead explicitly confirmed the separation: freeze the semantic trust requirements here; later bind actual algorithms/bytes only through an independently reviewed public mapping **before execution**, without consulting implementation for weaker outcomes. Therefore this design intentionally contains **no fabricated public keys, signatures, bearer tokens, passwords or successful-verification claim**.

Before execution, materialize and freeze:

1. Every semantic alias and action field's public wire/UI mapping, canonical representation, compound command boundaries/child IDs, actual compatible schema/protocol IDs, and concrete bounded input variants.
2. Exact authentic package bytes and payload/dependency hashes; real public keys/fingerprints/signatures, trust/revocation records, and the qualified verifier binding. Negative artifacts must have the specified real trust/signature defect, not a mocked failure flag.
3. Authorized isolated provisioning identity and usable local credential verifiers, protected per-account secret inputs and real local sessions. Logical credential references here are not usable credentials.
4. Actual production persistence/driver, protected same-device route, separate real LAN client route, coherent local backup/recovery prerequisites and fault cuts armed before dispatch. Missing prerequisites mean NOT RUN/BLOCKED, never a fake-adapter pass.

At C0, r6 is merely an available qualification artifact outside the active app. A package not received cannot become an invented pending/applicable central fact. During a genuine incomplete/staged cut, r5/12000 remains active; after durable authenticated activation, r6/15000 is current. Normal automatic activation is not burdened with a new manual cashier-approval rule.

## Additions are labelled, not silently appended to original cases

| Supplement | Independent purpose |
| --- | --- |
| `TAX01-FIX-S01` | Finite AND-cap boundaries, exact subcent comparison, and explicitly authorized **new** current-r6 edit |
| `TAX01-FIX-S02` | Explicit deny, forged limits, self-elevation, unconfigured-not-unlimited setting |
| `TAX01-FIX-S03` | Genuine tamper/untrusted/revoked/expired/wrong-scope/incomplete/dependency/reordered/environment package failures |
| `TAX01-FIX-S04` | Actual locally activated grant/account revocation, protected reads/caches, narrowly granted recovery without actor adoption |
| `TAX01-FIX-S05` | Separately guarded inventory/cash/sale prelude proving old posted and collection-locked12000 snapshots survive r6 while a new draft is15000 |

Every supplement has stable case/action identity rules, source/scenario/gate references, fixtures, independently stated expected values, layers and inherited environments. Original mutation IDs are reused **only** when intentionally invoking the original unchanged action. Supplemental outcomes do not change the original scenario or count as passes. S05 has its own reset: its stock/cash/documents never become hidden prerequisites in the empty baseline. Its synthetic cash input is not hardware/bank verification.

All13 frozen per-mutator variants remain, including denial, stale state, repeated delivery/body mismatch, pre/post-commit faults, UI/session transitions, partitions, races and restore. Rejected step3 is not given a fabricated positive commit. Original `V-VALID` and the full generic matrix are also retained. Every rejection preserves earlier accepted state, with no new business mutation/job; safe rejection/inbox/audit records and existing protected evidence may remain. Protected queries and fresh committed persistence reads are both required; privileged QA reads cannot substitute for proving application access denial.

## Exact read provenance

Authority is the original handoff at `/root/projects/ukkera/ukkera-pos-agent-handoff-2026-10-21`, read **only through** the allowed mirrored original requirements. Each original file below matched the provided manifest SHA-256. The four public contract hashes matched the lead's assignments. Searches/selected sections or full-file reads all count as reads; the complete input-path inventory follows.

| Exact input read path | SHA-256 |
| --- | --- |
| `/root/projects/ukkera/ukkera-pos-independent-qa/AGENTS.md` | `ed29f85aa0a14b887d5af4e7f2022340a4ec2691f31ecb524e4cadbee6bc94a6` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/OWNER-DIRECTIVE.md` | `57944df26ae7823f4cc95cefe07eaa2247ce46f04ac1f0a4078455972ef4649d` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original-manifest.json` | `526024d836052fdb9afc65c0bfd5386f4321844abfebbdac2de9b44578a31cf8` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/contracts/TAX01-INDEPENDENT-FIXTURE-INPUT-v1.json` | `71dffc4d0d3744c761a15422aa17be4b3141823e3a4ccf87ca40f2942da9cacf` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/contracts/TAX01-INDEPENDENT-FIXTURES-v1.json` | `7dfa36f7f0de1236443a85fdbce47c8f8419ed9d0d0f91744dfa7c6a26b4eb35` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/contracts/TAX01-INDEPENDENT-VARIANT-MATRIX-v1.json` | `375798af0df187fb79125998e17ee919daa166d27ff7d32b9843773f55f03561` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/contracts/TAX01-INDEPENDENT-IDS-v1.json` | `1deffdba89d1407d3433a736b3cc62be5dac55d8833af5b9581b65b343761760` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_ACCEPTANCE_SCENARIOS.md` | `7200e4c06b0b1e045dd06deb0db99cc88383a05d9413fe10f415c98cfea1023b` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md` | `439aa019060d9c3d9a987732b077e74917c3fb9e87462547decd2c52f76adb60` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_OPERATIONAL_SPECIFICATION.md` | `51b27996aea30fd61514e2fb58bc568e489d45c30541c166d0015d4d93412530` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` | `0c847fab4cb9f84bf6b247e25ec56282f35a8ca19d4ea88981b210fe2b931b61` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_TEST_AND_QUALITY_PLAN.md` | `5a5b945435ef939ecc33c4e18c92bf1b92b8f67536807df9ccf25768527458ee` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_OPEN_DECISIONS_REVIEW.md` | `504b450c9c4f24fe3fba1fee0441b69a734a915d95a1ea29aab2de21bafce0a4` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` | `3ebcb32ffa8a7bd2f50911471efe44067293193c6350ef53744ef6c00768744d` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md` | `a93c23e7a3c152e7ab16d3a00c5a337aa9af1c7dd5256f893610e7040e9ef6ba` |
| `/root/projects/ukkera/ukkera-pos-independent-qa/requirements/original/POS_TEST_TRACEABILITY.csv` | `1b3c1f2d5e35b4968e8a0e6153af6d082f316775609f5c18331c68c2f8e89532` |

Own output read for static design-data checking: `/root/projects/ukkera/ukkera-pos-independent-qa/designs/pricing-fixture-v1/fixture.json` (final hash above). JSON parsing and comparison against the assigned public extraction found the original action fields, numeric expectations and all13 variant lists unchanged in both cases. These are **artifact consistency checks only**, not application/test executions. Intermediate draft hashes changed during authorship; only the lead may freeze the final version. No other filesystem input was consulted. Task/allowlist assignments and the lead's requirements-only clarifications were conversational instructions, not implementation evidence.

## Isolation attestation and hold

I read the local AGENTS.md first and followed its designer allowlist. I did not inspect `/root/projects/ukkera/ukkera-pos`, `/root/projects/ukkera/ukkera-pos-plan-review`, source mirrors, diffs, tests, build logs, QA execution/wiring/other-design directories, or implementer reasoning. I did not read the excluded `BACKEND_ARCHITECTURE_REVIEW.md` or `backend-review/generator-verification.json`; their manifest entries/links are not content evidence. No Git, network, build, application/test execution or delegation was performed. Writes were confined to `designs/pricing-fixture-v1`.

This is **instruction-enforced separation, not an OS sandbox**. Actual central authoring/publication/delivery/verification remains held pending owner approval. Physical-platform/power/peripheral evidence remains unverified until actually observed. I will remain on **HOLD before any source exposure** after delivering this design for lead freeze.
