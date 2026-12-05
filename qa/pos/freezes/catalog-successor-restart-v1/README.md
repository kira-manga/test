# Catalog successor and restart acceptance candidate

Candidate version: `1`. Every case and variant is `NOT_RUN`. This specification
is a candidate for freezing before a separate executor binds it to production
paths; it is neither an execution report nor a completion claim.

The focused behavior is an approved local catalog revision 1 followed by a valid
higher revision 2 of the same SKU, product, base unit, tracking and fulfillment.
The unit definitions remain exact. The product-specific carton conversion moves
from version 1 (`12/1`) to version 2 (`10/1`), and the synthetic standard price
moves from EGP `3.25` to `4.10` per base unit. Original native company publication
outputs, receiving receipts and customer sale snapshots remain unchanged after
the successor, duplicate requests, lost responses and restarts.

Read [cases.md](cases.md) with [fixtures.json](fixtures.json). The
[scenario-map.csv](scenario-map.csv) records original scenarios and gates;
[sources.json](sources.json) identifies the requirements used. A row maps the
part of a scenario covered here. It does not close the entire scenario or gate.

The price objects in the fixture are semantic business inputs, not an invented
`LocalPublishedSkuV1.prices` wire schema. EGP uses integer minor-unit postings.
This fixture explicitly selects zero synthetic tax, no discounts and no charges;
it establishes no real product's legal tax treatment. Literal price wire binding
is unavailable from the assigned contract. An executor may map semantic fields
to the public production types but must retain every value and assertion. This
candidate contains no price-encoder golden or prediction of signing bytes.

Exact arithmetic is independently specified: two original cartons are
`2 × 12 = 24` base units; a later pair is `2 × 10 = 20`; one old carton sells for
`12 × 3.25 = 39.00` EGP; one new carton sells for `10 × 4.10 = 41.00` EGP.
Prices, quantity precision and conversion versions are asserted separately from
totals. A mixed old/new snapshot is invalid even if an accidental total happens
to agree in another fixture.

Both receiving versions use the same exact acquisition basis, EGP `2.00` per
base unit: EGP `24.00` per old carton and EGP `20.00` per new carton. The receipts
are inspected, owned sellable stock; no supplier settlement or cash payment is
invoked by receiving. The original operational specification §11 supplies the
versioned stock-cost rule. Exact semantic price equality does not impose an
unassigned decimal wire spelling or trailing-zero display format.

No trusted original or activation history may be manufactured by a Client.
Extended definitions must be within the real original native owner's
authenticated publication. For retention assertions only, capture the original
native proposal bytes, action/key IDs and signature once, after checking the
independently prescribed semantic content and authenticated origin. Subsequent
reads must equal that captured immutable output exactly. This capture does not
derive a price, quantity, conversion or admission oracle from production code.

## Execution boundaries

Business acceptance requires real durable Master storage, its actual authority
checks, an independent committed-state read, and the original native owner's
history. The protected same-device adapter and real Client–Master RPC are separate
required variants. Pure value/reducer checks may support this candidate but do
not satisfy those boundaries. No application code, build, service, platform test
or hardware test has been run for this candidate.

Use isolated synthetic local data only. Exercise the local parts of original
N1/N2, N3/N4, N5 and N7 with healthy local authority and WAN/central unavailable;
the central phase remains held. Do not create a fake central service. Required
central-only, physical-device and owner-manual obligations retain separate
unverified status. The wider catalog/receiving/quoting/collection/restoration
requirements in #17, unit-authority prerequisite #62 and owner acceptance #61
remain open beyond this focused specification.

Use `L2` real persistence, `L3` native owner/authority and transport, `L4` actual
application workflows, and `L5` fault/concurrency execution as assigned per case.
Run applicable L2 cases against each production SQLite driver and critical
restart/permission variants with Windows, macOS, Android, physical iPhone and
physical iPad as Master. Cover those platforms as admitted Clients and the
native company administration app. Cross-platform coverage uses the original
quality plan's explicit critical recovery/role-change requirements; a JVM pass
or simulator run cannot qualify physical iPhone/iPad. Physical power/OS lifecycle
experiments remain separate L6 records. All unexecuted variants remain `NOT_RUN`.

[execution-boundaries.json](execution-boundaries.json) records this split for
each stable case. Bounded public value/codec or isolated admission checks may use
inert semantic fixtures and the applicable frozen arithmetic/rejection oracles.
They cannot stand in for original native completion, current Master policy,
durable history, RPC, concurrent commit, restart or application acceptance.
Unavailable genuine boundaries remain unexecuted or blocked in the run record.

## Frozen-value and evidence rules

Before execution, version and freeze cases, fixture values, assertions and
expected states together. The executor records the frozen version, tested source
revision, environment/platform roles, fault schedule, observed outcome,
independent state/evidence references and gaps. Keep earlier outcomes and
versions. Never change an expectation to match production behavior; a correction
needs a separately derived rationale and a new version. Completion evidence must
include failure/restart variants, not only return values or successful builds.

Activation rejection leaves the active catalog, original outputs/documents,
stock and money at the named baseline. Safe rejected-request/audit bookkeeping
may append; its count is not specified as a business effect. No rejection or
read-only snapshot read may silently create/retry a native signing operation.
Actual operation-result reads are subject to current authorization. Revoking
activation permission alone does not assert removal of an independent result
read grant; revoking an entire session supplies the definite no-disclosure case.

## Remaining public-contract details

- `U-WIRE-01`: literal price wire types/encoding and procedure field names are not
  supplied. This limits wire-golden binding, not the frozen semantic outcomes.
- `U-AUTH-01`: if only activation permission is removed while a result-read grant
  remains, the exact status/projection returned by a duplicate activation call
  has no assigned observable definition. Fresh activation denial and separately
  authorized original-result recovery are frozen; this ambiguous projection is
  not asserted as a pass or rejection.
- `U-HISTORY-01`: exact public native original-recovery and refresh procedure
  names are not assigned. The executor must use their real public supported
  paths, or record an unavailable binding as blocked. A read-only snapshot read
  never substitutes for a signing/recovery action.
- `LF-CAT-03` is named by the assigned catalog contract but is absent from the
  allowed original requirements archive. This candidate covers the contract's
  retained local unit-authority behavior and does not invent a broader gate.

Design-isolation and execution ownership provenance is retained locally outside
the published candidate.
