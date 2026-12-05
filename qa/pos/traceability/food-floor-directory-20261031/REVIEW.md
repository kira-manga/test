# Floor/table directory review

Scope: the bounded configuration foundation of [#29](https://github.com/ukkera/kmp-apps/issues/29),
LF-ORDER-03, under [#6](https://github.com/ukkera/kmp-apps/issues/6).
Source review is not production execution or Feature acceptance.

## Corrections identified in source review

Paths below are relative to `apps/pos`.

| Finding | Evidence and impact | Correction |
|---|---|---|
| Detached page snapshots | `ui/app/.../LocalFoodWorkflowContracts.kt`: the sealed snapshot dispatch omitted all three floor/table bodies, preventing compilation and detached list snapshots. | Added the three branches, copying list containers. |
| Refresh from first page | `ui/app/.../LocalWorkflowController.kt`: floor/table selectors retained the current keyset cursor on Refresh. Earlier rows could remain hidden. | Reset both directory cursors to null while retaining the selected floor. |
| Disabled configuration input | `adapters/app-gateway/.../LocalFoodFloorWorkflow.kt`: the proposed input kind did not exist; simply using a required checkbox would also reject false. | Use the existing optional CHECKBOX so explicit false is submitted. |
| Closed scalar-only form | The same gateway initially checked only nonempty lines, allowing an empty unexpected line group. | Refuse any line group, lines or record reference, unsupported form version and unused scalar input. |
| Dedicated-permission navigation | `LocalEndpointBranchGateway.kt` omitted the new grants from navigation; renewed floor-only accounts could be trapped at an unauthorized MyChecks review. | Add navigation-only ORDERS hints. Permit an explicit directory attachment review only without preserved input and with existing entry, draft, busy, physical and frozen-operation guards. Each Master read still authorizes independently. |
| Canonical retained write order | `adapters/catalog-store/.../LocalFoodFloorSources.kt` and native effect comparison checked positional writes, while the kernel sorts by kind/ID. TABLE writes put the version before the table, unlike the initial helper. Genuine table producers would be refused on later validation. | Canonical-sort the two expected changes in `foodFloorApply`, matching kernel persistence and retained decoding. Keep exact two-write/full-field checks; no generic history bypass. |

## Reviewed boundaries

- Configuration and read services, RPC-facing contracts, form preparation and UI
  behavior are shared in `commonMain`. No new platform-specific business copy.
- Separate explicit configuration/read permissions are appended without changing
  old action ordinals or adding default grants. Native installation policy accepts
  the two literal new tags; old signed bytes are not rewritten.
- CAS uses the selected definition's storage revision. Current authorization binds
  the actual target revision independently of caller-supplied stale input.
- Real configuration effects are proposed to the existing atomic Master kernel,
  not independently committed. Protected reads contain only definitions and the
  current parent floor from one read cut.
- Committed originals compare canonical request/result and complete literal writes.
  Rejected originals use only the closed six-code configuration lane, original
  requirement, genuine native BEFORE sources, exact resources and metadata closure.
  No supplied record or current grant establishes historical authority.
- Recorded UI results must match the saved command/action, original operation and
  actor, exact target/revision and committed/rejected code. No physical Start or
  fabricated domain revision is accepted as a floor result.
- Enabled/disabled means configuration only. Occupancy, bill access, assignment,
  moves, guests/seats and conserving split/merge remain unfinished #29 scope.

## Verification boundary

Independent [frozen expectations](../../freezes/food-floor-directory-v1/FREEZE.md)
contain 29 whole cases. Bounded codec, handler, gateway and controller checks must
be distinguished from genuine Master/SQLite, admitted RPC, current-authority
races, restart/fault/backup and installed-platform acceptance. Unbound encodings,
unexecuted integration and owner/device tests do not count as passing results.

## Frozen-harness review and actual bounded results

Separate mapping review accepted six test files and 24 supporting methods. The
capacity refusal now uses the exact extra table ID with valid bound fields, not
an invalid extrapolated layout. The stale fragment commits 7→8 before using old
7; its same-input proposal is explicitly not the frozen different-second-input
action. Neither correction changes a frozen expected result.

The reviewed harness passed all 24 bounded methods, alongside 339 selected
regressions. Exact method/expectation boundaries are in
[slice-method-results.csv](slice-method-results.csv). Source and harness review
do not qualify native producer/history, authority, persistence, RPC or restart.
All 29 whole cases remain NOT_RUN. The separate five-case native supplement was
independently reviewed/frozen unchanged and remains NOT_RUN.
