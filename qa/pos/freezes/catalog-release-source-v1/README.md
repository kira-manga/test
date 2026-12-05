# Frozen catalog-release expectations

Version: **CSR-FROZEN-1**. Cases **CSR-001–026** and every variant remain **NOT_RUN**.
This freezes CSR-DESIGN-1 without changing inputs, actions or expected outcomes.
Supplied-content tests do not prove native ownership, authorized activation,
original recovery or communication. Deferred device execution belongs in #63;
missing implementation and required non-device integration remain development work.
Fresh activation advances beyond branch-active; it need not select the highest
published release. Fresh authoring uses the latest authenticated completed head.
No central implementation or verification is authorized.

---

# Catalog release source — proposed expectations v1

Design: **CSR-DESIGN-1**. Input contract: **CSR-CONTRACT-1 (proposed)**.
Stage: ready for independent review and freeze. Every case and variant is
**NOT_RUN**. This directory contains a specification and semantic fixtures, not
an executed test suite or authenticated native evidence.

## Scope and authority

The original requirements establish company-owned, versioned catalogs; explicit
valid product/variant data; scope checks; current Master permissions; atomic
configuration activation; durable operation identity; and preserved historical
snapshots. They also distinguish publication from branch application and permit
complete validated configuration catch-up.

CSR-CONTRACT-1 proposes the separate signed `CATALOG_RELEASE_V1` domain, exact
release/member coordinates, 1–64 member and 48 KiB bounds, release sequence from
zero, complete product provenance, the specific `CATALOG_ACTIVATE/ADMINISTER`
requirement and documentary-only activation. The original documents do not
specify that exact release format, name, member limit or native history protocol.
Cases citing CSR clauses verify the proposed contract; they do not silently
revise the original acceptance register. This is one local source → authoring →
activation → protected read/recovery workflow. It does not implement central
distribution or the separate purchasing approval/receiving workflow.

Signing establishes a publication, never a branch grant or activation. A native
owner and an authenticated branch employee remain separate authorities. A
matching source can describe an exact purchasing coordinate, but it cannot
qualify selectors, policy, approvals, evidence, old-PO freshness or receiving.

## Sources and citation keys

Paths below are relative to the repository. Hashes and original archive matches
are in [source-manifest.json](source-manifest.json).

| Key | Requirement source and relevant sections |
| --- | --- |
| CSR | `qa/pos/contracts/catalog-release-source.md`, CSR-01–10 |
| CAT | `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`, §1 current policy/scope; §3 relevant revisions and historical prices; §6 valid variants, identity/history; §7 setup/import isolation; §8 original-operation recovery |
| DOM | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, §§2.1–2.3 scalar/scope/uniqueness; §3 storage ownership; §§4.1/4.3 catalog/configuration/product boundaries; §§5.1–5.4 original operation/current transaction/result; §7 immutable journal; §8 coherent recovery; §10 compatible old readers |
| ARCH | `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`, §3.1 independent company catalogs; §7 current grants; §11 durable Master commit; §14 staged atomic activation; §§18.4/19 recovery/durability |
| ACC | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md`, TAX-01/02/07; CAT-01/08/09; CFG-03/05/06; REL-01–04/08–10; PUR-04/06/10/16; UX-01/06 |
| Q | `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md`, §§2–5; Q-DB-02/03/04/06/08/09/10; Q-SEC-01/02/04/06/07/09; Q-RES-01/02/04/08/09/10/12/13; §14 OS facts |
| OWNER | `qa/pos/requirements/OWNER-DIRECTIVE.md`, independent design, production integration, command/failure variants, no false readiness |
| DEVICE | `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md`, required non-device checks versus deferred runtime/owner acceptance |

ACC references identify local portions supported by this workflow. For example,
TAX-01/02 here require preservation of existing SKU/price state; these cases do
not establish complete pricing, stock, purchasing or all 141-scenario acceptance.

## Fixture interpretation

[fixtures.json](fixtures.json) is **semantic data, not a production wire schema**.
Its fixed UUIDs, names, revisions, valid combinations, money/stock quantities and
manifest order are synthetic input values. Product derivations use exact
replacement, never inferred revision or missing-field defaults. Each SKU body
expands its explicitly named complete product body.

Publication aliases such as `REL-0` and `SKU-BLUE-3` are identity variables.
A later executor must bind them to the IDs, canonical digests and immutable bytes
returned by actual authenticated native completion. A digest reference is an
equality relation to that exact original, not a fabricated hash or signature.
Fixtures contain no credential, signature, native observation, approval or
completion receipt. Dataset cardinality is not an observed completion count.

Release revisions 0–4, product revisions 0–2 and SKU revisions 0–4 are independent.
The content-only unrelated cursor example is 72. For production, capture the
actual branch cursor and active storage revision K before each operation, then
assert their exact expected relations: the cursor is unchanged; one successful
activation moves storage K → K+1. K=10 gives 11 after one activation and 12 after
two. Do not seed a fake native history or claim those examples are observed
production counters.

## Required layers and prerequisites

| Key | Required boundary |
| --- | --- |
| P-CONTENT | Supplied exact semantic bodies/relations through the public content contract. L1 can establish content validity/refusal, never native ownership, completion, current grants, durable activation or production communication. |
| P-NATIVE | Real authenticated native publication owner; genuine completed member originals; complete release history from its actual observation; head approval and uncertain-outcome handling. Bind aliases only from actual completions, retaining predecessor/member bytes. No manually assembled completion snapshot. |
| P-MASTER | Active authoritative Master; separate admitted device and enabled branch account; actual current `CATALOG_ACTIVATE/ADMINISTER` and permitted read/recovery grants. Establish exact current branch SKU copies through production paths. A pre-provisioned synthetic local qualification fixture must be identified honestly. |
| P-STORE | Actual production transaction/storage path and selected production SQLite driver. Inspect durable originals, active pointer, result, audit and outbox from a fresh connection. Capture K/cursor before the command. An in-memory substitute does not satisfy L2. |
| P-LAN | Protected same-device adapter and actual admitted client → Master P2pKit RPC over isolated LAN, with WAN unavailable. No loopback substitute, cached grant or fake service. |
| P-RESTORE | Supported local compatible backup/journal restore with genuine original completion cut, exact branch BEFORE sources and current authorized recovery access. Preserve historic artifacts; use newly created synthetic evidence only. Missing evidence cannot be manufactured. |

Content mutations may first be refused by native ownership. That is an actual
boundary result, not proof that a manually supplied snapshot was authenticated.
When an integration prerequisite cannot be produced through genuine production
paths, retain the relevant variant unverified; do not bypass the boundary.

All applicable L2/L3 cases require same-device and LAN variants, current
authorization, N2 (WAN/central unavailable and no standby), and their stated
race/failure profiles. N4 means duplicate/reorder/lost response/concurrency; N5
means process restart/storage failure; N7 means configuration/grant delay or
revocation. Central services are neither invoked nor replaced.

Record each eventual variant's exact implementation/dependency revision, actual
platform/driver, minimum OS, prerequisite result and evidence. Minimum OS/CPU
facts are **UNSPECIFIED_IN_REQUIREMENTS** (Q §14); establish them before runtime
execution. Windows, macOS, Android, iPhone and iPad roles remain required.
Installed/emulator/simulator/physical variants stay NOT_RUN and belong to the
separate runtime campaign; missing implementation or failed required non-device
integration remains development work. This design claims no completion total.

## Common oracles

- **CONTENT_VALID** means supplied content satisfies the named structural
  relation; it provides no authenticated source.
- **REFUSED** means a conclusive fresh operation does not activate. A known
  closed refusal retains its original result. **ADMISSION_HELD** means the
  required native/storage evidence is unavailable; it cannot be treated as
  authenticated empty history or a known authorization decision.
- **ZERO_DOMAIN_DELTA** requires unchanged immutable activated-release set and
  active pointer, SKU rows/bytes, catalog cursor, assortment, stock/reservations/
  carrying value, PO allowances, receipt/invoice state, cash and all other money.
  Safe refusal/result/audit bookkeeping is permitted, without fabricated native
  evidence or leakage. It is not permission to append an activated original.
- **COMMITTED_DOCUMENTARY** requires exactly one new activated immutable release
  original, one K → K+1 active-pointer transition and one durable operation result,
  with its audit and outbox obligations committed atomically. No fixed raw
  audit/outbox/native-completion row count is assumed. SKU/cursor, assortment,
  stock, PO, invoice and money deltas are all zero.
- Original recovery compares captured original body/bytes, actor, operation ID,
  semantic digest, required authorization, effect ordering, result and resource
  dependencies exactly. A newer release or current SKU name cannot reinterpret
  that result. Current permitted recovery access is still required.

Cases, fixture meanings and expected relations must be frozen unchanged before
execution. A later requirement correction gets a separately versioned rationale,
retains this version and does not reclassify an unrun check as passing.

