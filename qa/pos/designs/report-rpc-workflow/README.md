# Current-document report RPC workflow requirements freeze

Version: REPORT-RPC-WORKFLOW-v1. Frozen: 4 November 2026.
**20 case groups: 5 portable supporting groups and 15 whole-workflow groups.
Every group and variant is NOT RUN.**

This bounded specification belongs to [#32](https://github.com/ukkera/kmp-apps/issues/32),
[#49](https://github.com/ukkera/kmp-apps/issues/49),
[#50](https://github.com/ukkera/kmp-apps/issues/50) and
[#59](https://github.com/ukkera/kmp-apps/issues/59). It covers the existing local
current-document report browser and PAGE/complete-current-section export through
genuine SDK RPC. It adds no period totals, date filters, alerts, source projections,
business commands or central service.

## Frozen scope

- Trusted application selection fixes REPORTS transport/session ownership and
  REPORTS_ONLY presentation before opening the session. Untrusted query/profile,
  request-key or response fields cannot select another registered route.
- Additive `pos.report.read/1`, `pos.report.execute/1` and
  `pos.report.lookup/1` retain the original bounded v1 request/result semantics.
  Read accepts the existing report query and export-metadata read; Execute accepts
  only the existing export command; Lookup concerns only the retained original
  export operation. Supplier and warehouse routes retain their existing behavior.
- Each protected operation and output uses the current authoritative Master
  employee, session, device admission and activated report-field/action grants.
  VIEW requires current report viewing authority. Report data for EXPORT requires
  both viewing and EXPORT. Begin/Finish/export-ID metadata require their current
  export authority and owner restrictions.
- REPORTS export metadata/status/operation Lookup, including writer-qualified
  absence, requires current EXPORT **and** current original-result recovery/owner
  authority. Possessing an operation ID or a cached grant is insufficient.
  Absence uses the actual original operation identity, without an invented
  export ID/body, and never authorizes reinvocation.
- Actual authenticated journal/device custody retains each original Begin/Finish
  operation identity and canonical request before dispatch. NeverReinvoke applies
  to uncertain mutation replies, cancellation and restart. Exact original-result
  Lookup and ACK cannot become new execution, adoption or file publication.
- Native chooser, private spool, publication and receipt must be genuine.
  Client-attested export metadata is not proof of durable file IO. An unknown
  native outcome remains uncertain; saved locally/audit acknowledgement pending
  remains distinct from no file.
- Lifecycle/revocation clears sensitive presentation and retires unauthorized
  capabilities while preserving protected originals and unresolved native evidence.

This REPORTS output rule is an explicit 4 November scope requirement. Older
generic audit-recovery descriptions and previous frozen cases are preserved.
This specification does not rewrite those original expectations or broaden
directory recovery.

## Files and immutability

[Cases](cases.md) fixes steps, assertions and expected outcomes.
[Fixtures](fixtures.json) fixes synthetic semantic inputs and independent
arithmetic. [Results](results.json) starts with no runs and no outcomes.

The versioned README, cases and fixtures are frozen before execution. A correction
requires a separately derived successor version with rationale and preservation
of this version. Harness wiring cannot change an expected result. Actual runs
belong in results/evidence with exact revision and named variant; keep failures,
blocked and unrun variants distinct. Structural document validation is not a test.

## Requirement citations

| Ref | Requirement source |
| --- | --- |
| SCOPE | Assigned REPORTS workflow scope and current-output authority clarification, 4 November 2026; #32/#49/#50/#59. |
| WF | [Completion and Master-authoritative access policy](../../../../docs/pos/planning/WORKFLOW.md). |
| BP | [Original blueprint](../../../../docs/pos/original-handoff/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §3 persistence/private material, §5 identity/commit/recovery, §6 explicit projections/cursors, §10 compatibility. |
| POLICY | [Original company policies](../../../../docs/pos/original-handoff/POS_COMPANY_POLICIES_AND_CATALOG.md), §1 current local activation and §2 report sensitivity/export separation. |
| OPS | [Original operations](../../../../docs/pos/original-handoff/POS_OPERATIONAL_SPECIFICATION.md), cash/report category separation and reporting scope. |
| SC | [Original scenarios](../../../../docs/pos/original-handoff/POS_ACCEPTANCE_SCENARIOS.md): TAX-07/09, CFG-05/06, REL-03/04/07/08/10, UX-06/08 as applicable. |
| Q | [Original quality gates](../../../../docs/pos/original-handoff/POS_TEST_AND_QUALITY_PLAN.md), §3 genuine layers, §9 Q-SEC-01/02/04/06/07/08/09, §10 resilience and §16 truthful evidence. |
| PAGE | [Existing current-document page behavior](../../contracts/LOCAL-BRANCH-REPORT-PAGE-v1.md), API/semantics and UI/export obligations. |
| COMPLETE | [Existing complete-current-section behavior](../../contracts/LOCAL-REPORT-COMPLETE-SECTION-v2.md), selection, two confirmations, CSV limits and recovery. |
| AUDIT | [Existing export audit behavior](../../contracts/LOCAL-REPORT-EXPORT-AUDIT-v1.1.md), original identity, states and real native sequence; REPORTS output authority follows SCOPE. |
| FREEZE | [Preserved complete-section expectations](../../freezes/report-complete-section-v1/expectations-v1.md) and [additive CSV expectations](../../freezes/report-complete-section-v1/supplement-v2/expectations-supplement-v2.md). |
| API | Data-contract declarations only: `LocalBranchReportContract.kt` and `LocalBranchReportExportContractV1.kt` in sales-store commonMain. |

## Verification boundary

RRP-001..005 are portable supporting groups. Controlled ports, codecs, selectors,
policy predicates, synthetic response sequences and receipts can prove only their
named portable assertions. They prove no native authority, admitted connection,
transaction, durable file, restart or whole workflow.

RRP-006..020 require actual production report/export services, current protected
Master state, actual admitted/authenticated official SDK RPC and genuine
journal/device custody. Persistence/restart assertions require the real applicable
production schema/driver and fresh connections/processes; native assertions require
observed destination bytes and the actual receipt owner. A fake Master, map
repository, fabricated token, synthetic authority owner or loopback surrogate
cannot satisfy these boundaries. Use barriers and saved failure schedules.

Required non-device production integration remains development work in #59.
Installed-app, emulator/simulator, physical OS/file-provider and hardware repeats
belong in [#63](https://github.com/ukkera/kmp-apps/issues/63), with owner acceptance
in [#61](https://github.com/ukkera/kmp-apps/issues/61). The five required platforms
are Windows, macOS, Android, iPhone and iPad; all agreed ordered Master/Client
pairs and protected same-device profiles remain required. The current destination
declarations cover DESKTOP_LOCAL_FILE and ANDROID_LOCAL_DOCUMENT. Missing genuine
Apple/native composition stays unverified; missing implementation and failed
required automation cannot be relabelled deferred device execution.

Use isolated synthetic local data. Healthy LAN with WAN unavailable must work
without central signaling/services for already provisioned participants. Add
lost/duplicate reply, partition, current policy activation and actual lifecycle/
storage/restart variants where named. Record the exact executed platform/role,
network and failure schedule; never promote another platform's pass.

Independent legacy wire/CSV byte references and precise original v1 RPC framing
must be bound before byte-compatibility execution. Reuse independently frozen
CSV vectors for exact file-size checks. Genuine custody, compatible production
fixtures, SDK admission, native destination observation and restart are execution
prerequisites, not passing results. No new legal, calendar or business policy is
selected by this design.
