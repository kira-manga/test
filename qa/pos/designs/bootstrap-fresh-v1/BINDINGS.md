# Administrative amendment BF-AMEND-001 — explicit binding identities

Status: DESIGN_ONLY / NOT_RUN, before lead freeze. This amendment adds identity metadata only. It does not execute, freeze, re-design or weaken a test.

## Authoritative files

- cases.json remains byte-identical to the prior authoring version. Its ordered inputs_and_actions and observable_assertions remain the literal requirements.
- action-assertion-map.json is the designer-authored one-to-one binding map to those exact strings.
- action-assertion-map.schema.json defines structural schema version 1.
- amendment-001-prestate.json preserves every prior authoring hash and the prior authoring-manifest hash.
- amendment-validation.json records static equality/reference checks and full ID inventories; it is not test evidence.
- Updated authoring-manifest.json provides seal candidates. Only the lead may perform the separate freeze.

## Identifier contract

Each existing action receives an explicit unique action_id, for example BF-INS-001-ACT-001. Each whole observable assertion receives an explicit unique assertion_id, for example BF-INS-001-OBS-001. There are 144 action IDs and 202 assertion IDs across 68 cases.

These are assigned designer identities, not instructions for an executor to derive identity by array position. The source_index and source_pointer are audit locators into the pinned cases.json only. Executors read and store the explicit ID. Text is copied exactly; text_sha256 hashes UTF-8 bytes with no trailing newline or Unicode normalization.

For a future authorized design amendment: retain identities for retained requirements, do not renumber when reordered, never reuse a retired ID for a different requirement, and use new IDs plus a rationale/version for new or changed behavior. This pre-freeze amendment does not authorize future modification by an executor.

An action/assertion ID is NOT a domain OperationId, document ID, human session, authority epoch or fixture UUID. Business retries still use the original durable operation identity required by the case. Each execution observation binds the full run ID from README.md plus case_id and action_id/assertion_id; separate variants/devices/runs cannot overwrite one another.

One OBS ID covers the entire unchanged string, including all clauses. A result cannot pass by satisfying only one clause. Mandatory common oracles, fixtures, mode/platform/failure variants and all linked original obligations still apply; mapping identity does not narrow them.

## Public-contract dependencies

Each action records its unchanged case-level dependency union and public_contract_status. This is conservative prerequisite inheritance, not a claim that every existing literal is missing. The specified numeric/fixture inputs remain fixed. Where a public route, supported version, maximum, package proof, recovery mechanism or platform input is genuinely unspecified, the named ambiguity remains OPEN. Do not choose a literal/algorithm from implementation, silently skip the requirement, or reinterpret an expected result. Resolve only through the independent requirements/contract process; expectations changing in substance require a new design version.

## Required static validation beyond JSON shape

1. Map source_sha256 equals exact cases.json bytes and the pre-amendment source hash.
2. Exactly one mapped case per existing case, no missing/extra/duplicate case IDs.
3. Exactly one action and assertion entry per original string, in the existing source order; exact string equality and UTF-8 digest equality, with matching source_pointer.
4. Action and assertion IDs globally unique, stable, and bound to their case. Every status remains NOT_RUN.
5. Every action dependency equals its existing case dependency list, and all such references resolve to ambiguities.json.
6. Case fixtures, scenarios, gates, citation keys and common oracle IDs resolve to their independent source inventories. Preserve every original141-scope.csv source column unchanged.
7. cases.json, fixtures.json, ORACLES.md, ambiguities.json, original141-scope.csv, source/read inventories and manual checklist retain pre-amendment hashes.
8. Verify new authoring-manifest file lengths/hashes separately before lead freeze. Static validation never turns any case, action or assertion into an application pass.

## Isolation

Amendment reads were limited to this assigned output plus the already allowed original requirements used for static reference checking. No application/review/source/wiring/other-design reads, tests, builds, Git, network, central work or delegation occurred. This remains an instruction-enforced boundary, not an OS sandbox claim. After return to the lead, the designer is on HOLD.
