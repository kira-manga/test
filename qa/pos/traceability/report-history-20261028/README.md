# Report-export history increment — 28 October 2026

**Bounded implementation; NOT native restart, file publication or full acceptance.**
Owning Task [#51](https://github.com/ukkera/kmp-apps/issues/51), Feature
[#32](https://github.com/ukkera/kmp-apps/issues/32), Epic
[#7](https://github.com/ukkera/kmp-apps/issues/7). All remain open.

The live export-audit writer and native historical comparison now use the same
common producer. The registry includes committed employee Begin/Finish history.
It requires genuine native BEFORE sources and the exact earlier retained original;
core still verifies authorization, deadline, ordered effects, resources and the
journal/audit/outbox. EXPORT authority, owner claims and V1 stored/result formats
remain. Rejected histories and unsupported native profiles remain held.

## Actual evidence

Application fingerprint in both runs:
`0d1576996c7e938daf508326e7d3ed752ec4b7c23057e292d3569f92609b5003`
(1,008 captured inputs; before/after snapshots equal).

| Check from `apps/pos` | Result |
|---|---|
| `python3 -B tools/compile_local.py --offline --no-build-cache :adapters:sales-store:compileKotlinJvm :adapters:catalog-store:compileKotlinJvm` | PASS, 107.6s |
| `python3 -B tools/verify_local.py --offline --jvm-regression-modules adapters/sales-store domain/sales` | PASS, 42.414s; 33 sales-store + 75 sales regressions; zero failures/errors/skips |

The captured tree also contained the backup worker's then-partial common-source
edits, outside these selected dependencies. **This is not a whole-tree build or
recovery-store result, nor a claim that the eventual commit has the entire tested
tree fingerprint.** The five report source hashes match the captured files exactly.
[Machine-readable source/evidence/ownership](EVIDENCE.json) pins both checks.

- Implementation/integration/execution: lead `/root`.
- Separate source review: `/root/sdk_resume` (real Sol6.1/max); no blocking source
  hazard reported. Review explicitly did not execute or accept native behavior.
- Regressions: existing historical tests, unchanged; original independent design
  attribution is not established and is not invented.
- Independent acceptance designer: `/root/qa_export_fresh`, fresh requirements-only
  packet `report-export-fresh-v1.1-amendment-1`. Existing freeze hashes all match.
  No new cases, assertions or expected outcomes were authored or changed here.

## Acceptance still required

RXF-002/024/029/032/033/035/050/061/083 remain **NOT_RUN as whole cases**; source
review and historical regressions do not execute their native/business assertions.
Genuine production/RPC fixtures, native files, restart/termination, authorization
changes and unsupported histories need execution and, where absent, implementation.
Export remains one bounded page of at most five rows; broader reports remain work
under #32. No APK, attached-device check, installed app or platform acceptance was
produced by this increment.

The existing [complete requirements/Issue map](../../../../docs/pos/planning/REQUIREMENT-ISSUE-MAP.csv)
retains 105 LF features, all 141 scenarios and 79 gates. No complete requirement
status changes: 318 local-applicable NOT_RUN, seven central-only deferrals, zero
complete passes. Central implementation and verification remain held.
