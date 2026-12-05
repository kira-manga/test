# Ukkera POS manager overview

**POS development, debugging, tests, agents and installer builds remain paused.** All four workers finished. The source, dirty changes, branches/worktrees and original passing/failed evidence are preserved locally. This restructure starts no application work.

**Hierarchy:** Epic → capability parent → one deliverable task. Each task closes its own reviewed implementation, compilation, testing, integration, packaging or documentation scope. Required downstream work remains linked; child counts never imply product readiness. Central execution remains owner-held; device/owner acceptance is separate.

## Deliverable inventory — 16 November 2026

Leaf tasks only; parents and unrelated SDK history are excluded. This is a dated migration snapshot. The queues and native progress below remain live.

| Repository / scope | Done | Active | Review | Paused | Blocked | Ready / waiting | Open / remaining |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| [ukkera/kmp-apps](https://github.com/ukkera/kmp-apps/issues) | 26 | 0 | 14 | 5 | 57 | 154 | 230 |
| [p2pKit/P2pKit](https://github.com/p2pKit/P2pKit/issues) | 2 | 0 | 0 | 0 | 27 | 5 | 32 |

## Live manager queues

- [Completed deliverables](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aclosed%20label%3Apos%3Atask)
- [Current P0 deliverables](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Apos%3AP0)
- [Paused work](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Apos%3Apaused)
- [Ready after resume](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Apos%3Aready)
- [Awaiting review](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Apos%3Ain-review)
- [Concrete blockers](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Apos%3Ablocked)

**Platforms:** [Shared/Core](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Aplatform%3Ashared) · [Android](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Aplatform%3Aandroid) · [iOS / iPhone / iPad](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Aplatform%3Aios) · [Windows](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Aplatform%3Awindows) · [macOS](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Aplatform%3Amacos) · [Linux supporting host](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20is%3Aopen%20label%3Apos%3Atask%20label%3Aplatform%3Alinux).

**Work types:** [Implementation](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20label%3Apos%3Atask%20label%3Awork%3Aimplementation) · [Compilation](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20label%3Apos%3Atask%20label%3Awork%3Acompilation) · [Testing](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20label%3Apos%3Atask%20label%3Awork%3Atesting) · [Integration](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20label%3Apos%3Atask%20label%3Awork%3Aintegration) · [Packaging](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20label%3Apos%3Atask%20label%3Awork%3Apackaging) · [Documentation](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20label%3Apos%3Atask%20label%3Awork%3Adocumentation) · [Bug](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20label%3Apos%3Atask%20label%3Awork%3Abug) · [Review](https://github.com/ukkera/kmp-apps/issues?q=is%3Aissue%20label%3Apos%3Atask%20label%3Awork%3Areview).

## Epics and capability progress

These counts roll up all POS leaves, including build/installer infrastructure, in the source repository. Click an Epic for its native capability/task hierarchy. Owner/device cases are not implementation passes.

| Workstream | Done | Active | Blocked | Open / remaining |
|---|---:|---:|---:|---:|
| [Foundation, setup and access](https://github.com/ukkera/kmp-apps/issues/3) | 8 | 0 | 1 | 37 |
| [Catalog, inventory and purchasing](https://github.com/ukkera/kmp-apps/issues/4) | 5 | 0 | 0 | 20 |
| [Sales, pricing, cash and customer remedies](https://github.com/ukkera/kmp-apps/issues/5) | 2 | 0 | 0 | 22 |
| [Restaurant/café production and cross-activity fulfillment](https://github.com/ukkera/kmp-apps/issues/6) | 0 | 0 | 0 | 15 |
| [Reports, receipts and fiscal/accounting](https://github.com/ukkera/kmp-apps/issues/7) | 0 | 0 | 0 | 10 |
| [Resilience, backup and upgrade safety](https://github.com/ukkera/kmp-apps/issues/8) | 0 | 0 | 0 | 13 |
| [Shared UX and peripherals](https://github.com/ukkera/kmp-apps/issues/9) | 0 | 0 | 0 | 6 |
| [Automated quality and integration](https://github.com/ukkera/kmp-apps/issues/10) | 2 | 0 | 0 | 6 |
| [Central services — held until owner local approval](https://github.com/ukkera/kmp-apps/issues/11) | 0 | 0 | 0 | 0 |
| [Native Master and Client applications](https://github.com/ukkera/kmp-apps/issues/39) | 1 | 0 | 8 | 33 |
| [Device verification and owner acceptance](https://github.com/ukkera/kmp-apps/issues/61) | 0 | 0 | 44 | 44 |
| [Master/Client LAN communication](https://github.com/ukkera/kmp-apps/issues/93) | 4 | 0 | 0 | 11 |
| [Payment journals and financial recovery](https://github.com/ukkera/kmp-apps/issues/94) | 1 | 0 | 0 | 5 |
| [Installer and release infrastructure](https://github.com/ukkera/kmp-apps/issues/95) | 3 | 0 | 3 | 6 |

Central #11 retains four held capability parents; it has no authorized execution tasks. Tracker-access/housekeeping leaves sit directly under this overview. The auxiliary repository is for workflow execution only; closed moved entries there preserve history and are excluded from counts. SDK qualification is separately scoped under [its native hub](https://github.com/p2pKit/P2pKit/issues/538). Platform totals overlap when a task applies to more than one target.

## Examples of the scope split

- **#78 identity implementation is closed.** [Apple compilation #117](https://github.com/ukkera/kmp-apps/issues/117) remains open; native/device qualification stays with its platform tasks.
- **#65 recalled/expired-stock planner fix is closed.** Genuine original-history, later receiving and cold-recovery verification remains separately open under stock #19.
- **#86 is only safe-float history implementation.** Exchange history, deposit history and their actual cold tests are separate tasks under #51.
- **#55/#56/#57 and other former omnibus cards are capability parents.** Their source, compilation, native tests and installed execution have their own leaves.
- **The 25 ordered native Master/Client pairs and five protected same-device profiles have individual verification tasks.** None was marked passed by creating an issue.

## Exact paused resume queue

1. [Review/integrate saved parent fixes #105](https://github.com/ukkera/kmp-apps/issues/105).
2. [Stock reply/original-lookup timeout #103](https://github.com/ukkera/kmp-apps/issues/103) and [payment preparation/session attachment #104](https://github.com/ukkera/kmp-apps/issues/104).
3. [Verify concurrent stock transactions over genuine TCP](https://github.com/ukkera/kmp-apps/issues/111); [Verify the genuine remote supplier payment lifecycle](https://github.com/ukkera/kmp-apps/issues/112); [Verify unresolved financial operations across process restarts](https://github.com/ukkera/kmp-apps/issues/113); [Verify late FOOD refusal sources and cold recovery](https://github.com/ukkera/kmp-apps/issues/110).
4. Final scoped regression/compilation, then [Package a fresh signed Android candidate](https://github.com/ukkera/kmp-apps/issues/340), [Package a fresh signed Windows MSIX/MSI candidate](https://github.com/ukkera/kmp-apps/issues/341) and [Package fresh signed macOS ARM and Intel DMGs](https://github.com/ukkera/kmp-apps/issues/342). Existing infrastructure is reused; no build runs during this pause.

Known legacy financial ancestors, founding-actor additional-device history and foreign-Client catalogue custody remain explicit engineering tasks. Missing code and failed non-device checks have not been shifted into the manual campaign.

## Conventions and ownership

[Short task/closure conventions](https://github.com/ukkera/kmp-apps/blob/implement/ukkera-pos-local/docs/pos/planning/ISSUE-CONVENTIONS.md) · [Full work-type/platform inventory](https://github.com/ukkera/kmp-apps/blob/implement/ukkera-pos-local/docs/pos/planning/DELIVERABLE-INVENTORY.md) · [Original71-row foundation map](https://github.com/ukkera/kmp-apps/blob/implement/ukkera-pos-local/docs/pos/planning/E3-DELIVERABLE-MAP.csv) · [Existing build infrastructure](https://github.com/ukkera/kmp-apps/blob/implement/ukkera-pos-local/docs/pos/planning/BUILD-INFRASTRUCTURE.md).

[Create one bounded task](https://github.com/ukkera/kmp-apps/issues/new?template=blank&labels=pos%2Cpos%3Atask%2Cpos%3Alocal%2Cpos%3Adevelopment%2Cpos%3Aready%2Cwork%3Aimplementation%2Cplatform%3Ashared&type=Task&body=%23%23+Deliverable%0AOne+concrete+outcome.%0A%0A%23%23+Ownership+and+links%0ACapability+parent%3A+%23...+%28add+native+parent%29%0AActual+blocker%3A+...%0A%0A%23%23+Completion%0AOne+or+two+criteria+for+this+phase+only.%0A%0A%23%23+Evidence%0ARevision%2C+relevant+check+and+actual+result.+Select+the+applicable+work%2Fplatform+labels.). Short templates are on the authorized development branch; this prefilled link works without changing the default branch or merging. Use one work label and applicable platform labels; native parent is the workstream owner. Claim a task before assigning an agent. No one is currently executing POS development.

**Projects board:** #91 remains blocked by the token's missing `project` scope. Native hierarchy, dependencies, pinned overviews and filtered Issues views work now. No new workflow or duplicated manual checkbox tree was introduced. All POS issue tracking, including packaging, is in this repository; kira-manga/test only executes workflows and retains artifacts.
