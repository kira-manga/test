# Paired actor-intent disposition — supplementary test design v1

This frozen, requirements-derived supplement covers the explicit device credential
and employee actor-intent opening selections in #49/#50. It preserves the existing
supplier workflow freeze and does not qualify another business profile.

The inputs and observable outcomes are in [cases.md](cases.md) and
[fixtures.json](fixtures.json). [source-manifest.json](source-manifest.json) records
the frozen version and content hashes. Every case and variant is **NOT RUN**.
Implementation revision, execution evidence and owner acceptance are unset.

## Requirements and evidence boundaries

The principal oracle is
[Explicit paired-device actor-intent disposition](../../contracts/local-paired-actor-intent-disposition-v1.md),
especially **Independent immutable selections**, **Opening and refusal rules** and
**Verification**. The supplement also preserves
[authentication custody and lifetime](../../contracts/local-application-authentication-attachment-v1.md),
[supplier identity and persistence](../../contracts/local-supplier-rpc-workflow-v1.md),
and the original account, operation, journal and recovery requirements.

| Label | Required boundary | Qualification limit |
| --- | --- | --- |
| SUPPORT | Shared production selection/classification behavior with explicitly non-authoritative observations and controlled ports | Supports action, count, selection, compatibility and retirement assertions only; cannot prove native absence, authentication, keys, persistence, RPC or closure |
| NATIVE / RPC / STORE | Genuine protected complete device ledger, actual retained approved original connection, fresh actual Master Current, original native actor storage and production persistence | Required genuine integration where the production runtime supports non-device execution; a fabricated ledger, manually trusted Current DTO or memory journal is insufficient |
| DEVICE | Installed/emulator/simulator/physical application and the genuine platform adapters | Deferred execution in #63; absent implementation remains development work, and a simulator cannot qualify physical protection |
| OWNER | Owner hands-on acceptance | Separate #61; frozen design and automated evidence are not acceptance |

SUPPORT is additional evidence, never an alternative passing route for a native
case. Record the actual revision, official SDK version, platform/minimum OS,
declared protection profile, driver, original ownership, finite timeout and saved
fault schedule with execution. Native variants must record independently observed
durable state. Android API24 and API31+ are explicit verification profiles; capture
the declared supported desktop/iOS profiles rather than inventing minimums.
Central implementation and verification remain held.

## Common rules

- Use only isolated synthetic identities and qualified original provisioning.
  No approval, complete-ledger absence or Master identity is supplied by caller
  fields, cached grants, a missing file or a controlled callback.
- `A` and `B` are different branch employees on the same admitted device `D`.
  `X` is an immutable original actor allocation; `O` is original pending or
  committed business evidence. They are not session or transport request IDs.
- SUPPORT uses synthetic capacities 1 and 3 to exercise boundary arithmetic.
  These values are not a production capacity or business scope limit. Native
  cases capture the actual declared finite capacity `C` and authenticated count
  `n`; absence of that prerequisite is NOT RUN/BLOCKED, not permission to guess.
- A pure classification decision has **zero actual allocation, key, file, lock,
  head, supplier, stock or money effects**, including a decision permitting new
  enrollment. Native authorization and ordering remain separate requirements.
- Native enrollment creates exactly one original allocation when it succeeds.
  The number of files or keys used by that original is not specified here. Assert
  no actor key/file/lock/head attempt before complete allocation persistence and
  readback; do not invent a one-file layout or a new format.
- Rejected opening has zero new/replacement actor allocation and zero actor
  creation. Required authentication/security audit transactions are separate;
  do not assert that the whole branch journal or credential history is unchanged.
  Preserve all original keys, allocations and unresolved business evidence.
- Use barriers at complete-ledger authentication, fresh Current, accepted
  allocation write, durable allocation/readback, first actor resource attempt,
  publication and retirement. Cancellation or an uncertain write does not prove
  absence. Accepted original work remains owned until it settles.
- Freeze inputs and assertions before execution. Any correction needs a separately
  derived next version and rationale; retain v1 and earlier outcomes.

## Original mapping and preserved questions

| Original anchors | Supplement's contribution |
| --- | --- |
| OWN-01/02/07/10; CFG-03/06/07 | Separate employee/device identity, current authority and private original recovery |
| REL-04/09/10; PUR-16 | Original allocation/intents across uncertainty, restart and rejected opening without unrelated effects |
| Q-DB-02/04/10; Q-SEC-01/02/03/04/06/08/09; Q-RES-01/02/09 | Genuine native custody, original keys/history, fresh identity, races and preserved evidence |

These anchors are boundary references, not complete execution of their original
business scenarios. Supplier Q01–Q05 remain as frozen in the existing supplier
design. This supplement supplies no name, revision/no-op, inactive-filter, numeric
wire/lifetime or unsupported-platform policy. Its new opening oracle comes only
from the explicit paired actor-intent behavior contract.
