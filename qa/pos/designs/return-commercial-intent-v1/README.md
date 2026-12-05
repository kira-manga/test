# Documentary commercial intent — supplement v1

Freeze status: **READY**. Date: 2 November 2026. Tracking: #53 under #27.
Actual outcomes: **NOT RUN**; tested revision: none.

This narrow supplement has 8 cases: 2 unit/serialization and 6 genuine
integration cases. It references the independent numeric oracles in
`return-submission-timing-v1`; it adds no replacement timing vectors or changed
expectations to that freeze.

## Observable contract

The only assigned new field names are the boolean QUALIFY intent
`recordOriginalCommercialTiming` and nullable documentary
`originalCommercialTiming`. Other request, assessment and nested observation
layouts are not specified here.

- Omitted intent and explicit boolean false have the same legacy canonical
  request. Default false is omitted from its canonical representation. True is
  distinguishable and belongs to the original operation intent.
- The shared application reviews that intent before staging/dispatch. Retry,
  restart and history retain it; an older implementation's rejection of true
  does not authorize silently retrying false or changing the original operation.
- Absent/null `originalCommercialTiming` is default omitted in assessment and
  protected projection serialization. Legacy absent-observation profiles retain
  their existing canonical bytes.
- A populated observation is PENDING-only and separately labelled original
  commercial timing. It is not eligibility, `remedyDueAt`, defect resolution,
  refund approval or a stock operation.
- Its duration, receipt event/UTC start/explicit timezone, original submission
  operation/time, exact inclusive expiry and WITHIN/OUTSIDE/UNAVAILABLE comparison
  match genuine captured original sources. Customer-entered `claimedAt` and
  later processing do not replace original Master intake. The audit timestamp
  does not independently prove a legally accurate device clock.
- Missing/untrusted sources, missing periods, unresolved partial delivery and
  unsupported timing stay PENDING without fabricated deadlines or effects.
  Original promises and other applicable rights survive an outside observation.

An opt-in may retain documentary timing according to the assigned public
contract. Presence for every complete supported opt-in source set is not
specified by its wording; this is an explicit gap. When an observation is
produced, every exactness and safety assertion below is mandatory. An absent
observation cannot be reported as passing the populated-observation variant.

## Bindings and gaps

| Bindable frozen assertion | Unassigned binding |
| --- | --- |
| Omission/false byte equality; true distinguishability; stable original intent | Full supported legacy canonical golden/profile and canonicalization entry point |
| Nullable/default omission for assessment and protected projection | Detailed result/projection/nested observation layout and serializer profile |
| PENDING-only source-consistent documentary values | Whether every complete supported opt-in must populate the field; supported populated/UNAVAILABLE profile |
| Genuine source/history reproduction and original intake | Registered local QUALIFY/intake/history/recovery paths and supported exact clock/source fixtures |
| Pending source gaps and no invented deadline/eligibility/effects | Unsupported range/precision representation; partial-delivery/applicable-policy resolution |
| Reviewed/staged intent and protected display | Shared UI review/staging/history surfaces and permitted projection/role fixtures |

The fixture JSON records semantic variations and source recipes, not invented
canonical wire goldens. Executors bind public production serializers, local
storage/runtime and protected transport/history paths without changing expected
bytes, facts or effects to fit an implementation. A missing binding remains
BLOCKED or NOT RUN; it does not pass by using a manually trusted record, signed
assertion, mock result or in-memory repository.

## Execution requirements

U01/U02 exercise actual public canonical serialization/projection boundaries.
I01–I06 additionally require genuine L2 production persistence/runtime; recovery
variants require L3 protected same-device/LAN communication. I01/I02/I06 require
L4 shared application review/history/display observations. Use synthetic local
provisioning and actual sale/receipt/period/intake paths with central absent.
Read committed results/history and relevant ledgers independently from a fresh
connection or authorized public query.

Reuse existing timing-vector/platform/fault prerequisites where referenced.
Required non-device production checks remain required. Windows, macOS, Android,
iPhone and iPad client/Master and the applicable installed-platform campaign
remain separately recorded under #61; unavailable device runs are unverified.
No central verification is authorized by this supplement.

Record case/variant, exact revision, fixture/profile, platform/network, original
operation intent, independent source/history facts, canonical byte equality or
observation, unchanged ledgers, actual outcome and evidence. All results here
remain NOT RUN. Corrections require a separately justified new version.

Files: [cases.md](cases.md), [fixtures.json](fixtures.json),
[source-manifest.json](source-manifest.json).
