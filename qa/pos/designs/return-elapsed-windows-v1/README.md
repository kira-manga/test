# Elapsed return windows — frozen design v1

Design state: **READY**. Version: `return-elapsed-windows-v1`. All application
tests are **NOT RUN**; no candidate revision or application outcome is claimed.
READY means that the requirements-derived cases and exact oracles are frozen for
review and execution. Specification and execution gaps remain explicit below.
Production integration binding is **UNBOUND** pending the genuine approved
submission/qualification sources and policy prerequisites; native execution is
also unbound. These states do not reduce the exact timing assertions.

This design covers the approved 2 November 2026 timing convention for #53 under
#27. It does not decide a claim's legal eligibility, category, delivery allocation,
inspection, refund authority or policy applicability. Unresolved applicable policy
facts remain in #60. Central execution remains deferred under the owner directive.

## Frozen artifacts

- `cases.md`: stable case IDs, requirement citations, layers, variants, actions and
  observable results.
- `fixtures.json`: exact UTC/epoch fixtures, decimal integer arithmetic and
  before/at/after vectors. Numeric epoch fields use decimal strings.
- `source-manifest.json`: relative requirement-source identities and artifact
  digests. It deliberately contains no archived machine paths or execution logs.

Preserve this version before wiring an executor. A changed expectation requires a
separately derived version and rationale; retain these files and their old results.
An executor may adapt transport names to the real compatible contract, but may not
change instants, durations, evidence prerequisites or expected business effects.

## Timing oracle

For an **approved** start UTC instant `S`, an applicable approved positive period
`d`, and a verified authoritative submission UTC instant `T`:

`E = S + d × 86,400 seconds`, preserving the fractional part of `S` exactly.

`T <= E` is within that ordinary time window; `T > E` is outside it. The vectors
use submissions at or after `S`, so they make no rule for submissions before
customer receipt. A day is exactly 24 elapsed hours. Civil dates, closing time,
business-day cutoff, device timezone and later qualification time do not replace
`S`, `T` or `E`.

`WITHIN_WINDOW`, `OUTSIDE_WINDOW`, `PENDING_EVIDENCE`, `PENDING_POLICY`,
`INVALID_INPUT` and `ARITHMETIC_RANGE_ERROR` are **test-oracle labels**, not proposed
production API codes. WITHIN_WINDOW satisfies only the timing predicate. Outside
an ordinary window is not a denial of every warranty, defect or other continuing
right. Pending cases preserve the claim/evidence workflow without granting positive
eligibility. A safe refusal audit or a separately authorized claim record is not a
stock, money or entitlement effect.

Missing/untrusted evidence produces no authoritative positive time result. An
unrepresentable calculation must be reported explicitly, with no wrapped, clamped,
saturated or fallback deadline used to grant eligibility. The bounded-arithmetic
fixtures declare their synthetic representation; they do not prescribe production
timestamp storage.

## Source keys used in the cases

| Key | Source and sections |
| --- | --- |
| OW | `requirements/OWNER-RETURN-ELAPSED-WINDOWS.md`, numbered decisions 1–5 and required-test paragraphs |
| OD | `requirements/OWNER-DIRECTIVE.md`, local scope and Test-design separation |
| CP | `requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`, §5 Returns, complaints and customer remedies; §7 setup step 1 |
| OP | `requirements/original/POS_OPERATIONAL_SPECIFICATION.md`, §4 business-day timestamps; §5 independent dimensions; §8.1 returns; §8.3 selling-branch boundary |
| DB | `requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, §§2.1–2.2 scalars/provenance; §4.4 portions/fulfillment; §4.6 sales/claims/entitlement; §§5.2–5.4 transaction/recovery/error semantics |
| AS | `requirements/original/POS_ACCEPTANCE_SCENARIOS.md`, RET-01/02/03/04/09/10/11/12/13, REL-01/03/04/08/09/10 and CFG-05/06 |
| QP | `requirements/original/POS_TEST_AND_QUALITY_PLAN.md`, §§2–7,9–10 and applicable gates named in the cases |
| TR | `requirements/original/POS_TEST_TRACEABILITY.csv`, the corresponding original scenario rows |
| CR | `contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md`, Scope and authority, Public write contract, Success/failure/recovery, Protected read contract, Required verification |
| RP | `contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md`, Published definition, Version-one public wire boundary, Authority/activation/retained sources, Required verification |

OW approves elapsed time and inclusive expiry. CP/OP still require real original
sale/portion, promised/applicable rights, receipt evidence, unused entitlement and
current authority. CR explicitly does not select a latest date for an ambiguous
partial return or install positive qualification. RP is documentary and explicitly
requires a later transaction-backed join. This design preserves those distinctions.

## Execution layers and evidence

L1 timing/guard cases use the frozen numbers without application-derived oracles.
They cannot establish production source/history integration.

L2 integration uses real production transactions and each production SQLite driver;
read committed source/history, operation results and ledgers from a fresh connection.
L3 uses the protected same-device adapter and genuine admitted local RPC, current
authorization and local durable storage. Use synthetic provisioned local data; do
not substitute a reducer, in-memory repository, accepting verifier or fake central
service for the boundary being tested. L4 uses the installed application workflow.
L5 applies the specified deterministic races/fault schedules to those real paths.

Use N0 plus N1/N2 healthy local-master offline profiles for applicable local cases;
N3 partition, N4 retry/reordering/concurrency, N5 failure/restart and N7 activated
configuration/revocation variants are assigned in `cases.md`. N0 does not authorize
central execution: local checks may use a healthy LAN while central remains held.
Do not turn a blocked mixed scenario into a central-only deferral.

Run applicable shared checks on supported JVM/native targets and L2 checks on each
production driver. Integration roles remain ALL-MASTER/ALL-CLIENT: Windows, macOS,
Android, iPhone and iPad. Native lifecycle/physical iPhone/iPad and owner acceptance
are separate unverified campaigns. Preserve the original critical 25 ordered
master/client-pair requirement; a JVM or simulator pass cannot replace it.

Record case/vector, frozen version/hash, exact tested revision, schema/protocol and
policy/tz-data versions, environment, observed semantic result, independent durable
read evidence and gaps. Never infer acceptance from a build or a codec/value pass.

## Explicit specification and wiring gaps

| ID | Gap and frozen treatment |
| --- | --- |
| G-SUBMISSION | The permitted contracts do not name a return-submission producer, its authoritative timestamp source, first-submission/commit boundary or protected read schema. Integration must join a genuinely auditable authoritative submission. A customer date, client draft, dispatch time or later processing time cannot fill this gap. The timing vectors assume an already approved authoritative `T`, without choosing a channel policy. |
| G-START | No delivery-start/allocation policy is approved for ambiguous multi-date/partial receipts, undelivered quantities, corrections, courier/COD, unpaid release, FOOD/service or packaging. A single approved `S` is an explicit fixture premise, never an inferred latest/head/payment date. Ambiguous claims remain pending. |
| G-POLICY | Classification, defect rules, continuing rights and the join to original promises/applicable protected policy are not fully defined by these two documentary producers. Literal sale promises must not be parsed/backfilled. A period or signed publication alone does not grant eligibility. Unresolved cases remain pending. |
| G-PRECISION | The original UTC scalar does not declare wire subsecond precision or an instant range. Millisecond and nanosecond semantic oracles are exact. Unsupported representations require an explicit compatible refusal or a separately versioned precision decision; rounding an after-boundary submission into eligibility fails. An unsupported nanosecond integration vector remains unverified, never a pass. |
| G-RANGE | No production instant maximum/minimum is declared in the permitted contracts. Synthetic signed-64 tick ranges freeze checked-arithmetic semantics. Real serializer/storage limit fixtures must be independently concretized and frozen before execution once that public range is available. |
| G-ACCEPT | The permitted contracts intentionally do not specify positive qualification/acceptance command names, its permission or durable assessment schema. I-10's acceptance race requires the genuine separate production path and all independently approved non-timing prerequisites. Do not create accepting authority to make it runnable. |
| G-DST-DISPLAY | DST fixtures freeze UTC arithmetic and retained zone identity. Exact local clock projections depend on the separately qualified timezone rules; no transition schedule or offset is promoted into a delivery-start rule. Record the actual timezone-data version when executing. |

Unresolved gaps are not observed implementation defects: production source was not
assessed for this design. Execution status remains NOT RUN until an executor records
actual results. A missing public prerequisite blocks its dependent assertion without
weakening the frozen result or granting eligibility.
