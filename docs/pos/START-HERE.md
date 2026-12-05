# Ukkera POS — start here

This page is the entry point for any developer or AI agent taking over the POS. If a
document disagrees with GitHub, **GitHub wins**: the
[tracker #2](https://github.com/ukkera/kmp-apps/issues/2) is the live backlog and the
status of each task and feature is shown by its labels.

> The tracking restructure is complete. The owner resumed the preserved runtime
> fixes and three test installers. The four original workers finished; no new
> development agents are being launched. Current work and evidence are below.

## 1. What the product is

The POS is an offline-first point of sale for **restaurants, cafés, clothing shops and
supermarkets**. One shared Kotlin Multiplatform application runs as **Master** (the
authoritative branch server) or **Client** (a till, kitchen screen or manager device) on
**Windows, macOS, Android, iPhone and iPad**. Clients talk to the Master over the local
network through the official P2pKit library. A central company service is planned but
**held**: implementation and verification wait for owner local testing and separate
authorization.

The POS is an independent build in `apps/pos`. The Queue product in the same repository
is separate; do not touch it.

## 2. Read in this order

| # | Document | What you get |
|---|---|---|
| 1 | [AGENTS.md](../../AGENTS.md) | The binding contribution rules: branch, commits, scope, security and evidence |
| 2 | [CURRENT-STATUS.md](CURRENT-STATUS.md) | Integrated head, uncommitted work, blockers, unverified areas and next tasks |
| 3 | [planning/EXECUTION.md](planning/EXECUTION.md) | Roadmap: critical path, parallel streams and work that needs a Mac or devices |
| 4 | [planning/WORKFLOW.md](planning/WORKFLOW.md) | Status model, agent work loop, completion milestones and Master authority rules |
| 5 | [ARCHITECTURE.md](ARCHITECTURE.md) | Module map, how one operation flows, desktop hosting |
| 6 | [BUILDING.md](BUILDING.md) | Build and test commands per platform |
| 7 | [planning/DECISIONS.md](planning/DECISIONS.md) | Confirmed owner decisions, open questions and frozen contracts |

The detailed requirements are frozen in [original-handoff/](original-handoff/) and
[plan-review/](plan-review/). Topic guides (returns, cash closing, purchasing, inventory,
setup acknowledgements and others) sit next to this file. Use them when your task names
them.

## 3. GitHub structure

Use native **Epic → capability parent → deliverable task** relationships. The pinned
[#2 manager overview](https://github.com/ukkera/kmp-apps/issues/2) links live status,
work-type and platform queues, the build/workflow repository and SDK dependencies.
Original requirements, discussions, evidence and PR references are preserved.

Read [issue conventions](planning/ISSUE-CONVENTIONS.md). Implementation, compilation,
tests, integration, packaging and device verification close independently against
one bounded deliverable. Parent/product completion still retains all requirements.
Development and owner-acceptance milestones are separate; #61/#63 own actual manual
campaigns. GitHub Projects access is separately blocked in #91; the Issues views and
native hierarchy are usable now.

## 4. Picking the next task

1. Choose one ready leaf in the manager overview; check its native blockers and owner.
2. Claim it, set `pos:in-progress`, and name the owner/branch before editing shared files.
3. Do only that deliverable, run its relevant checks and record truthful source/results.
4. Coordinate POS source work on `development` and integrate reviewed, qualified
   changes into `main` through pull requests. Close only the genuinely satisfied
   task; link a separate defect or downstream task rather than indefinitely expanding it.

## 5. Rules that are easy to miss

- The Master enforces authority on every protected operation. Client UI state, cached
  grants and notification ACKs never grant anything.
- Use synthetic data only: no real money, live migrations or deployments.
- Never edit frozen or independent tests (`**/independent/**`, `original-handoff`). Label
  any test you write yourself as *Self-authored, NOT independent*.
- Follow root `AGENTS.md`: coordinate POS work on `development`, merge reviewed changes
  into `main` via pull requests, and use `kira-manga/test` for hosted builds, tests and
  installers. Keep Central (`#11`) held until explicit owner authorization.
- A passing build is not acceptance. Record what ran and what did not.
