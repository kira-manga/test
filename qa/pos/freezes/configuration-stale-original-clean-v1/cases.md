# Cases — configuration-stale-original-clean-v1

All 22 groups and all 34 public-handler fixture rows are `NOT_RUN`.
Expectations are `READY_FOR_FREEZE`; public production binding and native
original custody are `UNBOUND`.

Every group maps to #35/#51 and
[LOCAL-CONFIGURATION-STALE-ORIGINAL.md](../../contracts/LOCAL-CONFIGURATION-STALE-ORIGINAL.md).
The source section column uses that document's headings.
[OWNER-DEVICE-VERIFICATION.md](../../requirements/OWNER-DEVICE-VERIFICATION.md)
governs execution/closure separation; [AGENTS.md](../../AGENTS.md) governs
independent derivation and preservation of expected results.

## Shared setup and public-handler assertions

For CFG-001–CFG-017, establish only the fixture's synthetic BEFORE target in an
isolated local branch. Absence means no target record, no storage/domain revision
and no original target authorizer. A present record includes the exact names,
flags, storage/domain revisions and original `authorizedBy` in the fixture.
All names and IDs are valid, and unrelated validation/capacity rules are
satisfied. The Master independently validates the interactive employee's current
session/device/branch and ADMINISTER plus the target-specific permission at
execution.

Submit the exact `command` through the production public
`local.configuration.write` v1 handler. Use its existing canonical codec;
never convert a domain revision into a storage expectation in the test driver.
The original authorization must bind the fixture's branch, actor, target,
previous domain revision (0 for absence), exact semantic command payload,
original operation identity, reason `local.configuration`, and no
monetary/base/owner limit.

Apply these assertions to every literal fixture:

1. Compare CAS against the fixture's `expectedCAS`, including null versus
   nonnull. Present storage 1 corresponds to domain 0.
2. Compare the entire `LocalConfigurationResultV1` to `expected.result`,
   including code, id and revision. Stale refusal has
   `configuration.stale_revision, null, null`. Retirement refusal has
   `warehouse.controlled_retirement_required, null, null`. Successful results
   contain the exact target id and the next domain revision.
3. Read the resulting target independently: existence, full names/flags,
   storage revision and domain revision must equal `expected.target`.
   Successful writes store the requested definition; refusals preserve the
   complete BEFORE target or its absence.
4. Compare `expected.resultResources` as an exact set. It contains only
   AUTHORIZATION(original actor), AUTHORIZATION(target), AUTHORIZATION(original
   BEFORE authorizedBy) when present, and STOCK(target) for warehouse only.
   Equal AUTHORIZATION identities collapse; STOCK remains a different resource
   kind even with the same UUID. Extra, missing, wildcard and unrelated resources
   fail the expectation.
5. Refusals create no target/business aggregate writes, claims or domain jobs,
   approval or final deadline. Compare synthetic business state and durable
   business-effect observations with BEFORE; checking only the response fails
   to establish this assertion. Successful controls are configuration writes,
   not retained-refusal recovery cases.
6. Keep operation identity and original-authorizer dependencies exact. Public
   semantic equality does not prove authentic native refusal-byte or mutation
   custody; CFG-018–CFG-022 supply those separate obligations.

The layer is the real public handler with observable local storage/resource
effects. Network is local only, with central services held. Supported host
platform/minimum OS and concrete handler binding remain `UNBOUND`; wiring
cannot replace the handler with a copied decision model. No business requirement
or permission choice is unresolved for this layer.

## Finite public-handler matrix

W, T and S denote warehouse, tender and supplier. `d/s` denotes domain/storage
revision, not result field ordering. All literal values and exact resource sets
are in [fixtures.json](fixtures.json).

| Group | Literal fixture parameters | Action and exact expected observation | Contract source section |
| --- | --- | --- | --- |
| CFG-001 | W, T, S; absent target, null CAS | Create the exact valid definition; applied with d/s 0/1. Supplier uses Arabic-only names. | Requests and decisions |
| CFG-002 | W d/s 6/7; T 4/5; S 1/2; matching storage CAS | Update exact names/flags; applied with W 7/8, T 5/6, S 2/3. Result revision is 7, 5 or 2, respectively. | Requests and decisions |
| CFG-003 | W, T, S; present d/s 3/4, null CAS | Stale refusal; result id/revision null and target d/s remains 3/4. Null never matches presence. | Requests and decisions |
| CFG-004 | W, T, S; absent target, CAS 0 | Stale refusal; target remains absent. Absence authorization's previous domain 0 does not make numeric storage CAS 0 valid. | Requests and decisions |
| CFG-005 | W, T, S; d/s 9/10, CAS 9 | Stale refusal despite expectation equaling domain revision; d/s remains 9/10. | Requests and decisions |
| CFG-006 | W, T, S; d/s 1/2, CAS 3 | Stale refusal for an expectation ahead of storage; d/s remains 1/2. | Requests and decisions |
| CFG-007 | W, T, S; d/s 8/9, CAS 1 | Stale refusal for a nonadjacent older expectation; d/s remains 8/9. | Requests and decisions |
| CFG-008 | W requested active=false; d/s 5/6, CAS 2 | Retirement-required takes precedence over stale CAS; requested names/active flag never replace BEFORE. | Requests and decisions; Bounded recovery and immutable originals |
| CFG-009 | W requested active=false; d/s 4/5, CAS 5 | Matching CAS still returns retirement-required; unchanged target. | Requests and decisions |
| CFG-010 | W requested active=false; absent, null CAS | An ordinary write cannot create an inactive warehouse; retirement-required and absence preserved. | Requests and decisions |
| CFG-011 | T requested active=false; d/s 2/3, CAS 1 | Stale refusal; tender inactivity and changed kind/terminal/reference flags do not override stale-storage refusal. | Requests and decisions |
| CFG-012 | S requested active=false; d/s 3/4, CAS 2 | Stale refusal; supplier inactivity does not override stale-storage refusal. | Requests and decisions |
| CFG-013 | T requested active=false; d/s 3/4, CAS 4 | Valid matching update applies exact inactive definition and flags; result revision 4, resulting d/s 4/5. | Requests and decisions |
| CFG-014 | S requested active=false; d/s 5/6, CAS 6 | Valid matching update applies exact inactive definition; result revision 6, resulting d/s 6/7. | Requests and decisions |
| CFG-015 | S d/s 9223372036854775805/9223372036854775806; exact matching CAS | Applied with domain 9223372036854775806 and storage 9223372036854775807, the signed-64-bit maximum. No rounding, overflow or swapped result revision. | Requests and decisions |
| CFG-016 | T d/s 9007199254740992/9007199254740993; CAS 9007199254740992 | Exact decimal distinction above binary floating-point integer precision yields stale refusal and unchanged revisions. | Requests and decisions |
| CFG-017 | A actor=target W; B actor=original authorizer T; C target=original authorizer S; D all three equal W; all d/s 10/11, CAS 10 | Stale refusal. Exact resource sets have 3, 2, 2 and 2 entries respectively; the warehouse STOCK resource remains distinct. Ordinary distinct-role fixtures cover the fifth equality partition. | Authority and affected resources |

Numeric expectations were selected from the contract's independent invariants:
creation d/s 0/1; a successful update adds exactly one to each; refusal adds
zero. CFG-015 and CFG-016 use decimal strings and exact signed-integer reasoning,
not floating-point calculations. These do not specify behavior for a write
requiring storage revision beyond the signed-64-bit maximum.

## Native recovery groups and public obligations

These cases use the public local recovery/result-release route and authentic
production durable custody. The route, host platform/minimum OS, genuine
originals and canonical bytes are `UNBOUND`; all are `NOT_RUN`.
Fixture JSON is a semantic oracle, never an authentic original or a replacement
for durable storage.

For each supported baseline, obtain the original through the actual Master
command pipeline with synthetic local data. Preserve the complete authentic
original BEFORE state, authorization, canonical request, literal refusal bytes,
resource set and earlier read dependencies. Establish all five original
nonbusiness mutations individually: operation/result, journal, audit, ordinal-0
journal-upload outbox and branch advance. Their literal ownership, BEFORE/AFTER
images, hashes, sequence and epoch must close against every earlier dependency.
Five counted rows alone are insufficient. No aggregate writes, claims, domain
jobs, approval or final deadline may exist.

| Group | Finite variants / actions | Frozen expected observation | Contract source section |
| --- | --- | --- | --- |
| CFG-018 | Supported stale W/T/S from CFG-005; later authorized name/flag update with distinct actor/operation, exact literal later definitions in fixtures. Also numeric-CAS original absence from CFG-004 followed by genuine creation. Later warehouse retirement requires a separately bound genuine authorized controlled-retirement route. Recover after the later edit. | Return byte-identical original stale result with original resource set and original BEFORE-authorizer dependency. Original absence/presence and original decision never follow current target state. Later target remains unchanged by recovery. Original custody immutable; no new decision/business effects. | Authority and affected resources; Bounded recovery and immutable originals |
| CFG-019 | For each supported W/T/S baseline: identical duplicate operation/request; lost local reply after durable refusal commit; process restart after durable commit before retrieval. | Same exact original refusal bytes/resources after each variant; no second decision, target edit, original operation or second original five-mutation bundle. Persistence must survive real process reopen; transport simulation alone is insufficient. | Bounded recovery and immutable originals |
| CFG-020 | Independently invalid current session/device, missing ADMINISTER, missing subtype permission, wrong branch at new execution. After a genuine original, independently lose session/device/permission/branch access before protected release; restore valid access separately. Original binding mismatches are branch, target, previous domain, semantic payload, operation identity, reason or forbidden limits. | Unauthorized execution cannot apply/authorize a new operation. Unauthorized release discloses no protected original result. Permission loss cannot erase an uncertain original or make history empty. Valid restored current access releases only byte-identical original results whose complete original proof also validates. Invalid bindings never authorize recovery. | Authority and affected resources; Bounded recovery and immutable originals |
| CFG-021 | Eight bounded challenge classes below, applied to disposable derived candidates from an authentic baseline. | Invalid/uncertain candidates are never accepted as authentic supported originals. Missing/uncertain history stays held, never an empty accepting source. No protected result from invalid proof, rewrite, reclassification or business effects. Preserve authentic baseline originals. | Bounded recovery and immutable originals |
| CFG-022 | Genuine inactive-warehouse retirement refusals from CFG-008–CFG-010; one genuinely authenticated other refusal code/subtype when bound; mixed supported and unsupported/uncertain history. | Genuine unsupported refusal stays held/unsupported: never accepted, rewritten or labeled malformed merely because unsupported. Original bytes survive. Filtering unsupported/uncertain history must not produce empty acceptance. No new business effects. | Bounded recovery and immutable originals |

CFG-020's protected-output and no-authorization assertions are exact. The
assigned contract does not name transport authorization-refusal codes; no
invented code is frozen here. CFG-022's other-code variant needs an authenticated
genuine native specimen, not a fabricated result string. These are binding gaps,
not permission to loosen supported stale-result expectations.

CFG-021 challenge parameters are finite classes, each changing one dimension:

| Class | Parameters |
| --- | --- |
| Missing/uncertain history | Original BEFORE, authorization, canonical request, exact refusal, resources or earlier read dependency absent/uncertain. |
| BEFORE mismatch | Existence, exact definition, storage revision, domain revision or original authorizedBy. |
| Authorization mismatch | CFG-020's branch/target/domain/payload/operation/reason/limit bindings. |
| Bytes mismatch | Canonical request bytes or exact refusal bytes changed. |
| Resource mismatch | Missing required, unrelated extra, wildcard, current instead of original authorizer, or incorrect duplicate collapse. |
| Five rows with wrong custody | Mutation ownership, a BEFORE/AFTER image or a hash. |
| Ordering/dependency mismatch | Sequence, epoch or any earlier read dependency fails closure. |
| Forbidden effects | Aggregate write, claim, domain job, approval, final deadline or extra decision mutation. |

Keep the genuine original immutable when producing a challenged candidate. A
synthetically assembled five-row bundle cannot satisfy the authentic baseline.
Do not accept supported cases merely because current target data can explain
the same refusal, or because only supported entries remain after discarding
unknown history.

## Execution record requirements

Each eventual result records case/fixture/version, tested implementation
revision, production handler/recovery binding, platform/minimum OS, synthetic
data prerequisites, network/failure variant, unchanged assertions and actual
evidence. Use separate `NOT_RUN`, `BLOCKED`, `FAIL` and `PASS` outcomes.
Non-device failure or missing implementation stays a failure/gap; it cannot be
renamed deferred device testing. Deferred emulator/simulator/physical-device
and owner/peripheral testing remains separate. Central services remain held.
