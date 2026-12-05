# POS planning

Start with the [live manager overview #2](https://github.com/ukkera/kmp-apps/issues/2)
and [issue conventions](ISSUE-CONVENTIONS.md). GitHub native hierarchy, dependencies
and leaf status/platform queues are the current backlog. Parent counts report task
progress; they do not report product readiness.

- [WORKFLOW.md](WORKFLOW.md): task closure versus full development/owner acceptance.
- [EXECUTION.md](EXECUTION.md): current pause and exact development resume order.
- [DECISIONS.md](DECISIONS.md): owner decisions and unresolved facts.
- [REQUIREMENT-ISSUE-MAP.csv](REQUIREMENT-ISSUE-MAP.csv): original requirement ownership.
- [Original requirements](../original-handoff/README.md) and [reviewed plan](../plan-review/): preserved scope.
- [START-HERE.md](../START-HERE.md): product and contributor entry point.

The 16-November restructure separates implementation, compilation, testing,
integration, packaging and actual platform/device verification into independently
closable deliverables. Existing oversized issues remain capability parents with
collapsed historical requirements/evidence; discussions and PR references are kept.
The earlier 71-row foundation register remains linked through the native tasks and
its migration map. No requirement or independent expectation is silently removed.

Development code belongs in `ukkera/kmp-apps` (`apps/pos`, separate from Queue).
Existing auxiliary build/workflow/signing infrastructure belongs in
[`kira-manga/test`](https://github.com/kira-manga/test/actions). Upstream library
work stays in [`p2pKit/P2pKit`](https://github.com/p2pKit/P2pKit/issues/538).
Central execution remains held; manual/device acceptance remains #61/#63.
