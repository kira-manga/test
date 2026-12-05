# FOOD floor/table directory verification design

Version `1.0-draft`, status `READY_FOR_SEMANTIC_FREEZE`; every case is `NOT RUN` and
unfrozen. This is the bounded directory foundation of #29 / LF-ORDER-03, parent
#6. It specifies expected behavior, not implementation or completion evidence.

The foundation supplies persisted branch floor/table definitions, protected
configuration and reads, stable definition selection and real configuration
editors. Selection opens a definition and its current floor. It grants no access
to a bill. Enabled/disabled is configuration state; it is not free/occupied,
fulfillment readiness or an ownership grant.

Original managed occupancy, assignments, order/table moves, optional guests and
seats, handoff and conserving compatible bill split/merge remain required,
unfinished #29 scope. This design does not test their successful execution or
qualify the complete restaurant rehearsal. It changes no original order-reference
requirement. Central implementation and verification remain held.

## Requirement sources

Source references below are stable section/scenario references. Cases cite these
keys and applicable original scenario/gate IDs. Original documents remain
authoritative; the assigned contract bounds this foundation.

| Key | Requirement and source |
| --- | --- |
| S-BOUND | [Assigned local contract](../../contracts/LOCAL-FOOD-FLOOR-DIRECTORY.md), “Observable configuration,” “Mutation and authority,” “Read and application behavior,” and “Public application binding” |
| S-OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory test-design separation: production persistence/RPC, business E2E, retries, concurrency, failures, revocation and restore |
| S-T15 | [Original tasks](../../requirements/original/POS_AGENT_TASKS.md), T15: floor/table layout/status and selection; movement is not ownership or stock/payment replay; permissions and leave guards |
| S-FOOD | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §6 and §11: dine-in tables, restaurant baseline and Arabic/English usability; §5 final persistent-transition rule |
| S-ID | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.3: stable IDs, revisions, scope/relations and real constraints; §4.4 Table/Order separation |
| S-CMD | Domain blueprint, §§5.1–5.4 and §7: original actor/input/operation ID, atomic durable outcome/audit/outbox, safe errors, original-result recovery |
| S-READ | Domain blueprint, §6: protected projections, bounded reads, current authorization, invalidation and consistent cuts |
| S-HISTORY | Domain blueprint, §§2.2, 7 and 10: captured actors, original versions/results, retained history, supported non-destructive recovery/migration |
| S-PERM | [Company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1; [production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §§7, 9, 14 and 16: current Master authority, explicit denies, no implicit grants, branch layout ownership and private projection retirement |
| S-UX | Company policies/catalog, §8; original [acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01/02/03, REL-01/03/04/07/10, CFG-03/04/05 and UX-05/06 |
| S-QA | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–12: layers, independent outcome reads, platform/network variants and gates |

OWN-01/02/03, REL-01/03/04/07/10, CFG-03/04/05 and UX-05/06 are **partial
coverage links** for directory-related assertions. Their other obligations and
the 141-scenario rollups do not become passed through this design. Q-UX-07 remains
the broader restaurant rehearsal requirement.

## Bound behavior and outstanding bindings

The contract fixes literal names (at least one nonblank, at most 160 UTF-16 units
per language, no U+0000–001F/U+007F), layout order 0–9999, retained caps 16 floors
and 100 tables, disjoint IDs, fixed table parent, no delete, disabled configuration
browsing/selection, per-definition creation revision 1 and one increment per
successful update. It fixes current `FLOOR_CONFIGURE` / `ADMINISTER` at the target
and separate branch `FLOOR_READ` / `PERFORM`. No existing grant implies either.

Public DTO/codec names and the six listed configuration refusals are bound.
The assigned public cursor clarification fixes limits 1–20, refusal of invalid
limits, and `nextAfter=null` on a terminal page; a nonnull cursor is the last
returned definition ID only when another page exists.
Cases use them where the contract determines the mapping. The following exact
technical facts remain `UNBOUND`; missing facts cannot be replaced by source
inspection or a guessed expected value.

| Binding | Still required before the affected assertion is frozen/executable |
| --- | --- |
| B-01 | Canonical command/read/result wire bytes, protocol/version framing and independently supplied golden fixtures; DTO names do not establish these bytes |
| B-02 | Exact malformed-input, authority/session/device, operation-ID/payload/actor mismatch and duplicate-creation refusal bindings not enumerated by the contract; ambiguous refusal mapping stays unbound |
| B-03 | Retained-history/native schema format, producer/prior-source proof contract and supported old-history/backup compatibility fixtures; successful round-trip of supplied text is not provenance |
| B-04 | Existing installation-policy/action-tag public compatibility fixtures, exact appended identities/ordinals and unsupported-tag encoding; original policies must remain denied where grants are absent |
| B-05 | Resolved: limits 1–20 and terminal/nonterminal cursor behavior are bound. Exact invalid-limit/cursor and non-disclosing authority refusal codes/shapes remain part of B-02 |
| B-06 | Public fixture provisioning, operation-recovery and fault/revocation/restore harness bindings to actual production paths; exact UI automation selectors/guard controls beyond the named public actions |

The numeric/data oracles in [cases.md](cases.md) and [fixtures.json](fixtures.json)
are ready for freezing independently of these missing encodings. FFD-001–020,
025/026/028/029 form the ready semantic subset; unknown-code assertions require
refusal/no effect rather than invented code equality. FFD-021–024/027 preserve
required production/history/compatibility outcomes with their exact execution
bindings explicitly outstanding. Neither subset has been run. The lead must
record the exact frozen subset/version before execution. Binding must preserve
these inputs and outcomes; a changed expectation needs a separately versioned,
requirements-derived rationale retaining the old version.

## Required execution and evidence

L0/L1 codec, form and controller assertions support this feature. They cannot
qualify L2 actual production Room/SQLite transactions, L3 protected same-device
adapter and admitted P2pKit RPC, L4 installed-app journeys, or L5 restart/fault/
concurrency/current-authority results. Use independently read committed state,
original-result recovery and historical evidence, not only a returned success or
a mocked call. Seed retained versions through actual accepted producer commands;
an injected dictionary of version-shaped records cannot satisfy history proof.

Run applicable cases on each production SQLite driver and required master/client
platform: Windows, macOS, Android, physical iPhone and physical iPad. The protected
same-device adapter is required for one-device operation. Use actual admitted LAN
RPC for two-device operation, with WAN/central and standby unavailable (N1/N2),
partitions (N3), duplicate/reordered/lost delivery and races (N4), persistence/OS
failure (N5), and locally activated permission changes (local N7 obligation).
Do not run a central service to qualify this bounded task. Physical OS/power,
accessibility and owner acceptance remain separately recorded when unexecuted.

Save case/version, exact synthetic fixture, source revision, production adapter/
driver, platform roles, network profile, reproducible fault/race schedule,
observed IDs/revisions/counts/actors, result and evidence reference. No domain-only
result, unrun integration, blocked binding or compilation counts as a pass.
Owner/device acceptance is separate in #61 and does not waive required automation.

All cases share the no-effect oracle in cases.md. Rejection may retain a normal
durable rejected-command result and permitted security/diagnostic evidence; it
cannot create a successful configuration version/outbox effect or mutate orders,
owners, preparation, stock, payments, drawers or receipts.
