# Return submission timing — frozen specification v1

Freeze status: **READY**. Specification date: 2 November 2026. Tracking: #53 under
#27; unresolved applicable-policy facts: #60; device/owner campaign: #61.
Execution status: **NOT RUN**. No tested application revision or passing outcome
is claimed. This freeze contains 21 cases and 13 finite numeric vectors.

The scope is an exact observation of elapsed return timing and preservation of
the original submission evidence. It does not decide a product's legal category,
remedy, delivery allocation, inspection, refund authority or applicable policy.

## Frozen observable contract

Use these mathematical names only as test-oracle notation:

- `A`: the approved receipt/delivery starting instant, genuinely linked to the
  original selling-branch sale and exact returned portion.
- `D`: the captured, configurable duration for the period being observed.
  Each configured day is exactly 86,400 elapsed seconds.
- `E = A + D`: the exact expiry instant, including its fractional second.
- `S`: the original Master-recorded return intake submission instant.
- `C`: a customer-entered claimed time; `Q`: a later qualification/processing time.

Given a supported, established period and genuine unambiguous evidence, `S <= E`
is within that elapsed window and `S > E` is outside it. The expiry is inclusive
to the nanosecond. Store closing, business-day cutoff, civil-calendar addition,
display timezone, `C` and `Q` do not replace `A`, `E` or `S`.

Once durably recorded, `S` is immutable. Qualification, retries, duplicate
delivery, session changes, supported restart, migration and recovery retain that
same original record and instant. A prior client assertion or a failed attempt
without recovered genuine Master evidence cannot manufacture an earlier `S`.
Validation, a parseable timestamp, a well-shaped record or a valid signature
alone does not establish that receipt/delivery or submission actually occurred.

When an original ordinary commercial period is captured in machine-readable
form and genuine unambiguous receipt/submission evidence exists, the bounded
commercial observation identifies the original duration, receipt start, exact
expiry, original Master submission and within/outside/unsupported timing. It is
clearly labelled **original commercial timing**. Unknown applicable policy keeps
the qualification **PENDING**, including an observation that is within the
commercial window. That observation grants no acceptance, money, stock or
entitlement effect. Missing period/evidence and unresolved defective or
partial-delivery rules remain PENDING without invented deadlines.

An outside-window observation does not erase a claim, original promise,
unresolved obligation or other applicable rights. Existing intact historical
records and original policy/receipt/operation evidence are not silently rewritten
to provide missing facts. Current Master authorization and exact original sale,
portion and remaining entitlement still govern protected business operations.

## Binding boundaries

| Boundary | Frozen expectation that can be bound | Contract information still unbound |
| --- | --- | --- |
| B1 — arithmetic | Elapsed seconds/nanoseconds, inclusive comparison and the 13 exact vectors | Callable interface, actual temporal encoding/precision and declared supported range |
| B2 — original submission | One genuine immutable Master intake record; `C` and `Q` never replace `S`; retry/restart preserves it | Registered intake/recovery commands, public record/read projection, exact clock sampling point and clock evidence contract |
| B3 — original source | Match genuine local sale/portion, approved receipt history and captured original commercial period; shape/signature alone grants no fact | Supported genuine receipt/delivery recording route, original-period encoding, unambiguous source/history lookup and evidence-provenance rules |
| B4 — pending observation | Original-commercial label, exact supported observation, PENDING qualification and zero business effects | Public response/UI projection and unsupported-timing representation; no field names, enum values or wire shape are prescribed here |
| B5 — safe range failure | No wrapped/saturated deadline or inferred eligibility; historical evidence remains intact | Exact product input bounds and encoding. The two signed-64 nanosecond reference vectors do not declare the product's storage type or limits |
| B6 — recovery/authorization | Stable original identity/actor/evidence, real durable recovery, current authorization, no duplicate effects | Supported historical versions, backup path, permission/recovery projections and installed-platform prerequisites |
| B7 — policy | Preserve claims and original promises; unknown applicable policy stays PENDING | Actual legal/category/reason facts, defective-product rules, partial-delivery allocation and admissible configuration bounds |

The behavioral assertions are frozen. A missing binding is an execution blocker,
not permission to add an authorizing constructor, supply a fake source, substitute
asserted dates, invent a production output or weaken an expected result. Bindings
may connect these assertions to documented public interfaces without changing the
oracles. A specification change requires a new version with retained v1 evidence.

## Execution layers and finite variants

Cases U01–U06 are L1 timing/projection specifications. They prove arithmetic and
selection of a supplied original instant; they do not authenticate source data or
prove that an application captured submission evidence. Fixture JSON keys and
conceptual terms such as PENDING/within/outside are oracle metadata, not proposed
RPC, database or UI fields or required production status codes.

Cases I01–I12 require L2 genuine production persistence and local runtime.
Communication/retry variants additionally use L3 genuine protected same-device
and LAN paths. I01–I03 and I11 also require L4 source/history/UI observations.
An in-memory repository, reducer-only test, mocked command result, manually
constructed trusted record or signed test envelope is insufficient evidence.
Read committed records and affected ledgers from a fresh independent connection
or authorized public history query after each action.

Use synthetic provisioned local accounts, sales, actual receipt/delivery history
and explicit original period snapshots. Exercise ordinary local paths with WAN
and central absent; central implementation/verification remains held. P01–P03
retain pending policy expectations and never count as eligibility passes.

The finite platform profile is Windows, macOS, Android, iPhone and iPad as Master
and client. Required non-device production-driver/runtime checks remain required;
record each actually exercised target. The installed same-device profile has
five platform cases. The critical LAN intake/recovery/UI profile uses the 25
ordered Master/client pairs required by the original quality plan. Emulators,
simulators, physical devices, OS lifecycle and owner runs are tracked separately
under #61; unexecuted variants remain NOT RUN. Document the actual platform,
minimum OS, prerequisites, unchanged steps and expected results before that run.

Network/fault variants are limited to the ones assigned in cases.md: healthy
local Master without WAN, disconnected client, duplicate/concurrent delivery,
lost reply, pre/post-commit termination, later permission activation, supported
upgrade and supported backup/restore. Coordinate fault schedules with explicit
commit barriers and bounded observation; elapsed sleeps are not an oracle.

For each executed variant retain the exact revision, fixture and case IDs,
platform/network profile, original record identity/actor, independently read
timestamps and period/history references, observed qualification/label, ledger
and entitlement deltas, outcome and evidence reference. Distinguish NOT RUN,
BLOCKED, FAIL and PASS. Compilation, unit totals and this READY freeze do not
establish integration, device qualification or owner acceptance.

## Contents

- [cases.md](cases.md): 6 unit, 12 genuine integration and 3 pending-policy cases.
- [fixtures.json](fixtures.json): 13 independent numeric vectors and bounded
  synthetic integration recipes.
- [source-manifest.json](source-manifest.json): requirement mapping and freeze
  artifact digests.
