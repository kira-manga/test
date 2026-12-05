# Retail order revision clarification v2

Clarification version: `retail-order-rpc-workflow-revision-clarification-v2`.
State: **UNRESOLVED REQUIREMENT BINDING**. This is a requirements clarification
overlay, not a replacement fixture, implementation finding or executed test.
All frozen `retail-order-rpc-workflow-v1` files remain unchanged and NOT RUN.

The v1 assumption that a fresh order is created at revision **1** is unsupported
by the reviewed approved requirements. Its exact replacement revision **2** is
also not independently established: it was derived from that unsupported starting
value. No approved source establishing the first-created order revision was found.
This clarification supplies no alternative starting value or numeric increment.

The relevant approved sources establish narrower requirements:

- [Blueprint §2.1](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
  specifies `Revision / Sequence` as a "Bounded nonnegative 64-bit integer" with
  "Explicit increments and overflow rejection; never derive ordering from wall
  time." It does not specify the first order revision or a retail replacement's
  exact numeric increment.
- Blueprint §2.2 requires mutable aggregates to carry `revision`; §4.4 requires
  versioned order mutation; §5.2 requires expected-revision checks and original
  durable results. These do not supply an initial numeric value.
- [Retail contract, Fixed selection and exact existing formats](../../contracts/local-retail-order-rpc-workflow.md)
  preserves existing carrier versions and installed writers. Current authority and
  honest effects refuses stale revisions without changing order/stock/money.
  Original result and recovery retains the exact original association and outcome.
  None specifies first-create revision 1.
- [Architecture, order version/repricing rules](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md)
  requires expected order versions and explicit version increments when repricing.
  That is not a first-create revision rule or a numeric retail replacement rule.

Targeted revision searches also covered the approved operational specification,
company policies/catalog, acceptance register, quality plan, executable task
catalog, implementation plan and technology/library guide. The numerical company
price example 5→6 concerns an independently seeded company price revision, not the
first revision of a new order. No reviewed source converts it into a create rule.

Affected v1 exact order-revision checks are:

| Case | Unsupported or dependent binding |
| --- | --- |
| RO-S-04 | Fresh create revision 1 and replacement revision 2 |
| RO-S-05 | Revision-1 quote/refusal baseline when obtained from fresh CREATE-INPUT; the supplied stale 0/actual 1 pair cannot be derived from that create assumption |
| RO-S-06 | Literal revision-1 quote after the Stage/revocation sequence when obtained from fresh create |
| RO-S-07 | Duplicate original create result revision 1 |
| RO-S-08 | Applied-create revision 1 and applied-replace revision 2 as exact successful-result oracles |
| RO-S-09 | Original-create revision 1/current-replacement revision 2 as exact lookup oracles |
| RO-P-01 | Complete fresh create/replacement/reopen sequence at literal revisions 1/2 |
| RO-P-02 | Exact successor revision 2/forbidden revision 3 from the supplied starting revision 1; numeric replacement advance needs an approved existing-contract binding |
| RO-P-03 | Fresh original revision 1 and progressed order revision 2 across restart/recovery |

The presence of an unsupported exact-revision assertion prevents the affected
whole frozen case from being claimed qualified. Independently valid non-revision
sections may provide distinctly recorded bounded SUPPORT evidence; they do not
validate the unresolved exact-revision section. RO-S-01/02/03 contain no asserted
numeric first-create result revision, although a binding must not introduce that
assumption through shared setup or fixture helpers.

Independently chosen existing-state fixture revisions, such as the complex quote's
revision 4 and source/catalog 7/5→8/6, remain unchanged. A separately supplied
existing order at a supported revision can be a valid bounded fixture. It cannot
silently replace v1's fresh-create setup, redefine the frozen original request or
make the unsupported first-create oracle appear valid.

The quantities, prices, tax and effects remain exactly frozen: create net 2250,
tax 315, gross 2565; replacement net 1500, tax 210, gross 1710; competing replacement
net 3250, tax 455, gross 3705 EGP minor units; forbidden repriced original gross
5130. Stock/money baselines, canonical original identities and saved request bytes
are unchanged. A revision clarification never authorizes repricing, rekeying,
rewriting a retained original, automatic reinvocation or weakening refusal/ACK
validation.

Before exact result-revision SUPPORT checks are valid, obtain an approved
requirements/public-contract source for the initial revision and replacement
advance of each admitted existing writer/carrier family. That binding must also
preserve expected-revision refusals, original immutable result recovery and
compatibility. A source-defined difference between existing families must be
represented explicitly; there is no permission to invent one common value.

Do not obtain the new expected value by observing application source, tests or
execution and copying its result. After the contract is clarified, derive and
freeze a separately versioned exact oracle with its source/rationale, preserving
v1 and this unresolved clarification. This overlay neither supplies executable
replacement revisions nor changes the v1 runtime outcome records. No harness,
application, build, central service or Git operation was run.
