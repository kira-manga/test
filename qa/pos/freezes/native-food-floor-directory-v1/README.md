# Original native FOOD directory supplement

Version `native-food-floor-directory.1.0-draft`, `READY_FOR_FREEZE`; all five
cases are `NOT_RUN` and not frozen. This is a bounded #29 / #59 supplement for
real native directory behavior within parent #6. It does not qualify whole FOOD floor/table
directory acceptance, LF-ORDER-03, an original scenario/Q-gate, or local readiness.
The existing `food-floor-directory-v1` literal scope, inputs, assertions and
whole-case `NOT_RUN` outcomes remain unchanged. Central work remains held;
owner/device acceptance remains separate in #61.

## Requirement mapping

| Key | Assigned requirement source |
| --- | --- |
| S-NATIVE | [Native qualification contract](../../contracts/LOCAL-NATIVE-FLOOR-QUALIFICATION.md), “Original setup and identity,” “Directory exercise,” “Evidence boundary” |
| S-DIR | [Directory contract](../../contracts/LOCAL-FOOD-FLOOR-DIRECTORY.md), “Observable configuration,” “Mutation and authority,” “Read and application behavior,” “Public application binding” |
| S-OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory independent production verification |
| S-ID | [Original domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.3, 4.1–4.2 and 4.4: admitted scope, separate identities, stable IDs/revisions and table/order separation |
| S-RESULT | Original domain blueprint, §§5.1–5.4, 6, 7 and 10: original actor/input/operation, protected reads, original durable result and preserved history |
| S-FOOD | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2, 5, 6 and 11: branch-local identity, master validation and the complete FOOD baseline |
| S-TASKS | [Original tasks](../../requirements/original/POS_AGENT_TASKS.md), T05, T08, T15 and T29: production storage, original enrollment/authentication, floor/table scope and isolated setup |
| S-QA | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–10, 14 and 16: independent readback, real adapters, applicable variants and honest outcome records |
| S-SCEN | [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), “Identity, order ownership and table/bill operations,” local reliability scenarios REL-01/04/07, and UX-04 |
| S-REF | Explicitly assigned requirements-derived [directory fixtures](../food-floor-directory/fixtures.json), BASE and named mutation values; [cases](../food-floor-directory/cases.md), shared oracles and FFD-002/010/011/016/021; [source mapping](../food-floor-directory/README.md). These are references, not native execution evidence. |

Case links to OWN-01/02/03, REL-01/04/07, UX-04 and Q-DB/Q-SEC/Q-RES gates are
partial requirement links only. The supplement does not cover their whole
triggers, variants or expected outcomes. Q-UX-07 and the 141-scenario rollup
remain unqualified.

## Native scope and actor capture

For every independently initialized case, complete actual original local company
enrollment, branch issuance and native installation using synthetic facts. The
public `SelfOwnedCompanyFactsV1`, `SelfOwnedBranchFactsV1` and `LocalProvisioner`
behavior accepts company/person/login/protection facts and root/branch naming;
it supplies no arbitrary organization/company/branch identity import or reset.
Use its genuine allocation. The scope in the earlier semantic fixture must not
be injected, substituted or represented as the native allocation.

Capture the exact nonsecret organization/company/branch IDs from original
allocation, the actual installed/admitted device identity, and the actual active
branch-local employee identity obtained through original setup or genuine
employee enrollment and authenticated session. Capture the original setup actor
separately where exposed. A company person, employee, device and service identity
are not interchangeable even when one person performs all steps.

Install explicit current `FLOOR_CONFIGURE/ADMINISTER` grants at each exercised
target and branch `FLOOR_READ/PERFORM` through the actual authorized original
account/enrollment workflow. Retain the nonsecret activated-policy association.
No role title, cached grant, supplied actor or synthetic authority record proves
these preconditions. Record successful local authentication and its actual
employee/device/scope association; keep credential and token material private.

The frozen relation is identity equality, not a predicted generated UUID:
allocation = installation = authenticated effective scope = each native request
association = each protected response association = reopened installation.
All producer/retry/recovery associations retain the original employee and
operation ID. DTOs that omit scope/actor/operation fields need the actual
protected envelope/session or supported observation binding; do not add invented
fields to a DTO or infer an actor from the fixture label.

## Exact fixture boundary

[fixtures.json](fixtures.json) retains the BASE directory IDs, literal English/
Arabic input, layout order, active state, parent IDs and operation-ID recipe.
Create each definition at revision 1 and replace by exact per-definition CAS
through its final revision, in the listed parent-first sequence. There are
`7 + 3 + 11 + 2 + 5 = 28` actual successful producer commands. No injected row,
generated history, skipped revision or accepting default qualifies BASE.

NFFD-002–005 each starts from its own genuine BASE installation. NFFD-001 is the
setup verification used for that installation; NFFD-002 may reuse its unchanged
installation. Mutation cases must not inherit another case's changed state.
They repeat original allocation and real producer setup rather than cloning or
resetting a protected store. Native scope/actor values are captured once per
case and retained throughout it. Supplemental operation IDs are fixed in this
version and distinct from BASE producer IDs.

## Execution and unresolved bindings

These are a handful of production integration cases: Android native persistent
runtime with its production SQLite driver, actual original setup/authentication,
and protected same-device Master commands/reads. Baseline N1/N2 has no WAN,
central service or standby dependency. NFFD-005 adds confirmed native close/
reopen and fresh authentication, not merely a cache/controller recreation.
Identify the exact source revision, runtime/driver, Android target and observed
network/lifecycle conditions when eventually executed. No application execution
has occurred for this design.

| Binding/gap | Required fact and present status |
| --- | --- |
| N-B01 | `UNBOUND`: exact supported original setup/enrollment inputs, private synthetic protection material, native allocation/policy/session observation and production harness bindings. Missing genuine setup or required identity observation blocks the affected native case. |
| N-B02 | `UNBOUND`: actual original-operation result lookup/correlation and supported native close/reopen observations. A saved-looking DTO or reopened in-memory object is insufficient; missing either blocks NFFD-005. |
| N-B03 | `UNBOUND`: raw native retained-history/schema, independent producer/prior-source proof format, historical actor/input/result projection and audit/outbox observation. The expected logical counts/identity relations remain required; producer replies and directory readback do not execute raw-history or atomicity proof. |
| N-B04 | `UNBOUND`: exact canonical command/read/result/history bytes, public golden fixtures, unlisted authority/mismatch refusal codes and installation-policy/action-tag compatibility bytes. DTO names and generated encodings do not establish these oracles. |
| N-B05 | `UNBOUND`: whole-case business sentinel preparation and observations. The original bill IDs/owners/amounts, cash `100000` minor, bread `10`, meat `1500` g and zero business-effect assertions remain unchanged and unexecuted. Directory-only equality cannot establish stock/money/ownership/kitchen/payment/drawer/receipt safety. |
| N-B06 | `UNBOUND`/unexecuted: admitted P2pKit RPC, client-master partitions, lost response and commit faults, cancellation, races/revocation, authority replacement, power/process termination, backup/restore, migrations and history compatibility. Confirmed ordinary close/reopen does not qualify these variants. |
| N-B07 | `UNBOUND`/unexecuted: installed shared UI/editor/guard flows, complete FOOD occupancy/assignment/moves/guests/seats/split/merge, all other required native drivers/master-client platforms, physical devices/peripherals and owner acceptance. |

Every read/rejection still has the full directory contract's no-business-effect
obligation. The bounded cases specify exact directory-state observations;
unbound historical/atomic/sentinel assertions must be reported separately as
unexecuted, never implied by those observations. If a required observation is
missing, record the affected assertion as blocked. Any eventual result may claim
only its actually observed named assertions; neither those assertions nor this
supplement can turn an original whole FFD case into a pass.

Freeze/version the cases, exact inputs, identity relations and expected results
before execution. Binding must preserve them; a correction requires an
independently derived new version retaining the old outcome. No executor or
harness may adapt the expectations to an implementation. All cases and gaps
remain `NOT_RUN`; this draft itself supplies no production evidence.
