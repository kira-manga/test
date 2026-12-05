# Local current-document reports over RPC

Scope: #32/#49/#50. Connect the existing current-document report browser and
PAGE/complete-current-section export workflow to the actual original local
Master/Client. This does not add period totals, alerts, new report projections,
company aggregation or central functionality.

## Fixed profile and existing contracts

An explicit immutable REPORTS attachment uses the existing shared authentication,
session and authenticated actor/device/branch intent custody. Register separate
`pos.report.read/1`, `pos.report.execute/1` and `pos.report.lookup/1` procedures on
the actual original Host/Client, reusing version-1 typed carriers, bounded wire
sizes and NeverReinvoke behavior. Supplier/warehouse routes and stored meanings
remain compatible; no detached RPC facade or maintained library fork is used.

The registered profile, not untrusted request fields, fixes the allowed workflow:

- `sales.branch-report.read/1`: existing current-document sections, bounded
  keyset pages, VIEW or separately authorized EXPORT and exact projection.
- `sales.branch-report-export.read/1`: an existing export's retained metadata.
- `sales.branch-report-export/1`: existing Begin/Finish originals and recovery.

Configuration, directory, physical, enrollment, arbitrary reads/commands and
other profile originals cannot acquire report authority through these routes.
REPORTS_ONLY presentation exposes only the actual report/export workflow; Client
navigation and cached grants are not the authoritative enforcement boundary.

## Current Master enforcement

The Master independently validates current employee, session, admitted device,
activated policy, actual query/resource requirements and original ownership at
operation and private-disclosure boundaries. Use the existing report handlers'
field/view/export requirements, source cuts and cursor rules. VIEW is never an
EXPORT grant. Query/projection echo, row families and honest source freshness
remain validated by the shared workflow. Sales, collections, cash and refunds
remain distinct; current documents do not become invented period totals.

Revocation is enforced without waiting for Client notification or acknowledgement.
Late private output from a retired connection is not delivered. Previously
committed results are preserved; revocation is not rollback, authoritative
absence or permission to submit a replacement original.

## Export and recovery

Export metadata/status and original Lookup require current EXPORT plus current
original-result recovery authority and the original owner. Metadata reads bind
recovery to the visible record's authentic last operation; a filtered NotFound
requires branch-scoped current recovery authority and does not disclose another
owner's record. Writer-qualified absent Lookup binds only the original operation
and digest, without inventing an export ID/body. No recovery path evaluates or
replays Begin/Finish or replaces the source cut.

Save each exact immutable Begin/Finish operation in the genuine authenticated
intent journal before dispatch. Actual Master result, audit and outbox effects
must remain atomic. Recovery uses the same saved operation/digest and current
original owner; a successor actor/connection cannot adopt another original.
Lost replies, cancellation and failed retention preserve uncertainty and do not
cause reinvocation. Acknowledgement clears only the exact retained terminal result.

Use actual native file/receipt delivery adapters. Publication uncertainty is
preserved and cannot be promoted to successful durable output. PAGE remains the
default; COMPLETE_CURRENT_SECTION_V2 traverses one current source cut within the
existing limits and retains its explicit non-period coverage. A client-attested
publication receipt is not proof that a physical file remains durable.

## Verification boundary

Source review and focused unit/non-device production integration remain required.
Codecs, controlled ports and compilation alone cannot qualify genuine native
custody, current Master authority, admitted RPC, atomic persistence or restart.
Preserve independent frozen expectations and distinguish bounded support from
whole-workflow execution. Platform composition remains #55/#56/#57 and genuine
production integration #59. Deferred runtime is #63; owner acceptance is #61.
Central implementation and verification remain held.
