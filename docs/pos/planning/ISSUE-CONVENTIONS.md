# Lightweight issue conventions

Owner-directed restructure, 16 November 2026. This replaces the older combined
per-issue completion rule. Original functional, security and verification
requirements are retained. [Manager overview](https://github.com/ukkera/kmp-apps/issues/2).

## Hierarchy and repository ownership

Use native GitHub relationships: **Epic → capability parent → deliverable task**.
An Epic communicates a workstream; a capability parent collects the required
outcomes; a leaf task has one objective and one completion condition. Promote a
large existing task to a parent rather than continuing to grow its acceptance list.
Keep original issue numbers, discussions, PR links and source-specific evidence.
Historical descriptions remain collapsed beneath the current concise scope.

| Repository | Owns | Does not claim |
|---|---|---|
| [ukkera/kmp-apps](https://github.com/ukkera/kmp-apps/issues/2) | POS source, capabilities, defects, automated/platform verification and owner acceptance | Queue changes or independent SDK implementation |
| [kira-manga/test](https://github.com/kira-manga/test/actions) | Workflow execution, signing/configuration and artifacts only; all POS issue tracking stays in ukkera/kmp-apps | A second POS backlog or latest POS behavior from an older package |
| [p2pKit/P2pKit](https://github.com/p2pKit/P2pKit/issues/538) | Library defects and its own protocol/native qualification | POS business correctness |

Track every POS deliverable, including workflow/installer infrastructure, in
`ukkera/kmp-apps`. Use `kira-manga/test` only for workflow execution/artifacts.
Library defects/qualification stay upstream; link them without duplicating issues.
The auxiliary build infrastructure is already established and must be reused.

## Closure belongs to the deliverable

| Work label | A task closes when | Separate downstream work |
|---|---|---|
| `work:implementation` | Named code is complete, reviewed, integrated and its specifically required implementation checks pass | Broader compilation, integration, packaging and devices |
| `work:review` | Review findings have a recorded disposition for the identified source | Unreviewed later changes |
| `work:compilation` | Named module/target compiles on the identified source/toolchain | Runtime, signing and installation |
| `work:testing` | Named unit/native test set runs and its result meets that task's criteria | Other suites/platforms and installed use |
| `work:integration` | Named real production-boundary scenario passes | Other scenarios, platforms and owner acceptance |
| `work:packaging` | Identified package, signature/metadata and provenance checks pass | Installed runtime and owner approval |
| `work:documentation` | Named usable record or reconciliation is reviewed and published | Unperformed implementation or tests |
| `work:bug` | Reproduced defect is fixed, reviewed, integrated and the relevant regression passes | Unrelated verification work |

A historical result-recording task can close when the truthful result and linked
defects are recorded, even if a test failed. A task whose objective is to **pass**
a scenario stays open when that scenario fails. Say which kind it is in the title.
A failing downstream integration creates or reopens a focused defect; it does not
silently erase a completed unrelated deliverable or turn the failure into a pass.

Close satisfied tasks promptly. A parent closes only when its complete defined
scope and required children are satisfied. **Development Complete** still requires
the whole required production/platform implementation, review and applicable
non-device checks, with no unresolved in-scope defects. Compilation alone is not
completion. Owner/device acceptance remains separately tracked under #61/#63.

## Small task card

Use four short sections: **Deliverable**, **Owner lane / links**, **Completion**
(usually one or two criteria), and **Evidence / blocker**. Add exact file ownership
only where parallel edits could conflict. Do not require nine administrative
sections, a source seal or repeated parent reports for a trivial change.

Split a card if it combines unrelated commands, several platforms, implementation
and a full campaign, or independently useful outcomes requiring different owners.
Do not create the same 16-step platform checklist for every feature: shared target
compilation can cover an identified integration batch; create feature-specific
verification only where its assertions actually differ.

## Status, classification and ownership

Reuse `pos:epic`, `pos:feature`, `pos:task` and native Feature/Task/Bug issue types
where available. Apply one work label to each leaf and the applicable platform
labels: `platform:shared`, `platform:android`, `platform:ios`, `platform:windows`,
`platform:macos`, `platform:linux`. iPad-specific cases remain separately named.
Do not label shared JVM compilation as five native runtime passes.

Every open leaf has exactly one execution status:

| Label | Meaning |
|---|---|
| `pos:ready` | Small enough and ready for pickup after any owner execution hold ends |
| `pos:not-started` | Waiting for a linked deliverable or selected final source |
| `pos:in-progress` | Actually claimed and running; name the owner/branch |
| `pos:in-review` | Submitted implementation/deliverable awaits scoped review |
| `pos:blocked` | A concrete named external prerequisite prevents this task |
| `pos:paused` | Owner intentionally paused the current work |

Closed is Done. Old `pos:verified` is transitional: close the task when its own
criteria are satisfied. `pos:central-held` remains a separate authorization hold.
The workstream parent is the default ownership lane; assign a person only when
actually claimed. Do not invent reviewers or claim an idle agent is working.

Use native **blocked-by/blocking** relationships for actual dependencies. Do not
make a finished implementation depend on future device testing. A missing required
code path is an implementation task; unavailable hardware is an execution blocker.

## Manager view and updates

The pinned #2 overview links live filtered leaf queues, capability parents, platform
queues and the auxiliary build/SDK trackers. Native sub-issue sections show live
completion; search-result counts show current open/closed/blocked work. A dated
migration table is an inventory snapshot, not a permanent synchronized percentage.
Count leaf deliverables separately from parents and do not infer product readiness
from task totals. Existing milestones group development and owner acceptance.

Update the task after a meaningful result, and its parent only when the parent's
summary/blocker changes. Keep evidence concise: revision, relevant command/test
level, actual outcome, limitations and linked defect. Private paths, raw logs,
keys, databases and coordination settings stay local. No new Actions workflow or
scheduled automation is required for this tracking system. GitHub Projects remains
an optional richer view once the access blocker in #91 is resolved.

For an occasional read-only inventory, run
`python3 scripts/pos/issue_status.py --output /tmp/pos-progress.md`. It reads native
Issue state/labels, excludes parents and unrelated SDK history, and starts no build,
workflow or mutation. Refresh a dated overview after meaningful milestones; live
search/native child progress remain authoritative between snapshots.
