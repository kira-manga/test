# Shared Fulfillment handover connection

**29 October 2026 — integrated, source-reviewed and regression-checked; incomplete development scope.**
Tracking: [#40](https://github.com/ukkera/kmp-apps/issues/40) →
[#9](https://github.com/ukkera/kmp-apps/issues/9), with business obligations in
[#31](https://github.com/ukkera/kmp-apps/issues/31) →
[#6](https://github.com/ukkera/kmp-apps/issues/6).

The existing Fulfillment tab now connects to protected owner-food reads through
`MyChecks`, `Check` and `Collection`, reusing the shared controller, UI and durable
command journal. It offers the existing Serve and PaidPickup paths. FOOD menus,
kitchen actions, responsibility transfers, payments, refunds and claims retain
their separate workflows.

Separate source review identified and corrected a dine-in Pickup affordance.
Pickup presentation now checks the current owned order, exact collection link and
order storage revision, open work and absence of pending handoff; only counter/
takeaway retain Pickup. Existing finalized-paid/ready/not-handed-over rules,
protected staging and master authorization still apply. Dine-in Serve remains
independent of collection. Read/source/permission failure cannot become an empty
successful page with an actionable form.

**63 unchanged UI/navigation/session methods passed**, with zero failures, errors
or skips. Gateway JVM, Android localTesting and Desktop compilation executed and
passed. Production source/configuration inputs remained unchanged during the run.
[Exact sources, suite results and verification limits](EVIDENCE.json).

These regressions do not exercise the new successful gateway eligibility path.
The 11 independently designed whole presentation cases remain UNFROZEN / NOT_RUN;
a bounded version is being prepared without removing their unresolved clauses.
Genuine Master/Room/admitted-RPC, restart, duplicate/unknown-result, stock/money and
native lifecycle checks remain NOT_RUN. A controlled UI page is not evidence that
the gateway calculated eligibility correctly.

Generic courier assignment/dispatch/delivery, COD/change/remittance, failed
delivery, abandoned pickup, exceptional retail release and supplied-unpaid
incident workflows remain required and incomplete. No Issue/Feature completion
or owner-ready build is established. This commonMain increment changes no schema,
wire command or persisted operation identity. Owner acceptance remains separate;
central implementation and verification remain held.
