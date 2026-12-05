# Purchasing rejection history — 29 October 2026

**Implemented, separately source-reviewed and compiled; native restart unverified.**
Owning work: [#51](https://github.com/ukkera/kmp-apps/issues/51) →
[#12](https://github.com/ukkera/kmp-apps/issues/12) →
[#3](https://github.com/ukkera/kmp-apps/issues/3), with purchasing [#52](https://github.com/ukkera/kmp-apps/issues/52)/[#21](https://github.com/ukkera/kmp-apps/issues/21).
[Exact source and results](EVIDENCE.json).

## Implemented

The shared native-history reader now has a closed path for original activation-v1
`purchasing.policy.stale_revision` and `purchasing.policy.publication_already_used`
results. It derives the refusal from authenticated original policy bytes and actual
BEFORE rows/claims, preserving live-handler precedence rather than rerunning the
handler or borrowing a current employee session.

Original founding or enrolled-employee interactive authorization, the complete
stored result/resources, and exactly five native application mutations must join:
operation (including result), journal, audit, upload and branch advance. Domain
writes, claims, additional jobs and a rejection deadline witness are forbidden.
Scanner lineage/event/mutation/proof accounting remains complete. The original
[retention services](../local-purchasing-policy-20261029/README.md), master access
rules, wire formats and native ownership are preserved.

## Actual verification

- Separate source review and integration review found no blocking finding in the
  exact nine-file cut.
- Catalog JVM and Android localTesting Kotlin compilation both **executed
  successfully** with matching before/after source snapshots.
- Unit, genuine native persistence/restart/result recovery, RPC, cancellation,
  concurrency, retired-trust and deadline behavior tests **NOT_RUN**. Compilation
  does not establish those outcomes or an installable current build.
- The existing 28 broader purchasing candidates remain **UNFROZEN / NOT_RUN**;
  their contract/native-fixture gaps are unchanged. No reduced passing case or
  synthetic authority was substituted.

## Remaining limits

All `POLICY_UNAVAILABLE` refusals remain unsupported, including missing/retired
trust and validity-based cases. Final-wall expiry of a tentative Apply remains
Deferred rollback, not a fabricated durable rejection. Release catch-up,
product/document qualification, positive receiving, operational policy use and
JVM/Apple native composition remain incomplete. Selectors remain explicitly
unqualified; no receiving or employee authority is introduced.

No Issue/Feature is development-complete from this increment. Owner/device
acceptance remains separate in #61; central implementation and verification remain
held pending actual owner local testing and separate authorization.
