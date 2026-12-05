# Frozen cases — PENDING return-history compatibility v1

Every case and variant is **NOT RUN**. IDs and expectations below are frozen.

## Requirement references

| Reference | Allowed requirement/contract section | Obligation used |
| --- | --- | --- |
| TASK | Assigned observable compatibility requirement | Exact old PENDING profile; no backfill or fallback from failed required-source matching; preserve original request/result/revisions/before/writes/resources. |
| OD | `requirements/OWNER-DIRECTIVE.md`, test-design separation | Independent frozen expectations, genuine production integration, honest unrun status and recovery coverage. |
| BP-H | Original `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§2.1–2.2, 5.1–5.4, 10 | Exact original values/attribution, canonical semantic identity, durable original-result recovery, current access, supported historical representations and non-destructive compatibility. |
| CP | Original `POS_COMPANY_POLICIES_AND_CATALOG.md` §5 | Preserve original promised/applicable rights and underlying transaction; no current-source replacement of original evidence. |
| OP | Original `POS_OPERATIONAL_SPECIFICATION.md` §§5, 8.1 | Master-owned transitions, original snapshots/entitlement, recover original operations, independent claim and physical/financial effects. |
| CT | `contracts/LOCAL-RETURN-COMMERCIAL-TIMING.md`, optional request and retained history paragraphs | Omitted/default-false intent preserves legacy history; optional observation reproduces exact original sources and remains PENDING. |
| PR | `contracts/LOCAL-RETAIL-RETURN-PROMISE.md`, literal-only and descriptor paragraphs | Absent periods stay unknown; existing canonical bytes/digests remain unchanged; exact original promise binding. |
| CR | `contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md`, success/recovery and protected reads | Immutable original receipt event/time/zone and paid provenance; current access; unavailable/inconsistent evidence cannot become proved absence. |
| RA | `contracts/LOCAL-RETURN-RIGHTS-ACTIVATION.md`, atomic persistence/recovery | Exact retained signed source/activation producer; historical publication survives replacement; current access; unavailable/corrupt state cannot become absence. |
| RP | `contracts/LOCAL-RETURN-RIGHTS-PUBLICATION.md`, authority/retained sources | Genuine installed native trust and exact domain/scope; syntax or a pointer grants no authority. |
| EW | `requirements/OWNER-RETURN-ELAPSED-WINDOWS.md` rules 1–3, required tests | Elapsed 24-hour days, inclusive expiry and original authoritative submission; later processing cannot replace it. |
| Q | Original `POS_TEST_AND_QUALITY_PLAN.md` §§2–5, 7, 9–10 | Independent ledger/history reads; Q-DB-02/03/08, Q-SEC-06/09 and Q-RES-02/09/13. |

Original business coverage is bounded support for RET-01/09/11/13,
REL-04/08/09 and CFG-05/06. These four cases do not complete those whole scenarios.

## Common prerequisites and exact oracle

Use the fixed logical originals `L`, `S0` and `S1` from `fixtures.json`. A genuine
original producer must establish each profile and its complete durable result
before the tested change. `L` is established as a real historical no-source,
no-observation profile; failed modern lookup is never its evidence of origin.
`S0` and `S1` are established with their exact qualified source references;
`S1` additionally retains the explicitly requested timing observation.

For each original, freeze the opaque canonical request/result and all retained
history anchors listed in the fixture. Preserve their exact bytes and order;
use each original's own complete producer/result facts, not a convenient latest
pointer or reconstructed partial document. Observations come from fresh protected
reads and independent committed business-state views. Compare before/after every
listed no-effect counter and balance; compare original revisions, writes and
resource/dependency identities exactly. Baseline captures and later observed
outputs are separate evidence artifacts. No oracle is computed from the candidate
recovery result.

The baseline already contains the original documentary commit. Successful replay
adds **zero** qualification commits, receipt events, activations, entitlement
consumption, stock/money movements or new authority. A refusal/unavailable result
adds zero business effects and preserves all original protected evidence. Existing
unresolved audit/outbox work retains its original identity and content; ordinary
authorized delivery/recovery cannot generate a second business action.

## RPHC-01 — Legacy original remains exact after capabilities/evidence appear

- **References:** TASK, BP-H, CP, CT, PR, Q; RET-01/09/13, REL-08.
- **Layers:** controlled contracts/data; genuine #59 persistence/recovery; #63
  platform upgrade/reopen variants; #61 history inspection.
- **Setup:** Commit `L` under its supported historical profile. Its exact original
  request omits the optional timing member; qualified-source references and the
  optional observation are absent in the genuine original profile.
- **Action:** In a disposable continuation, make valid captured commercial terms,
  paid original/portion, complete customer receipt and signed rights available.
  Enable the newer documentary qualification capability. Reopen `L`, replay its
  exact original operation/body/actor, restart, then reopen/replay again.
- **Expected:** Every authorized recovery yields the same original PENDING
  result and exact original request/result/history anchors. No source references,
  timing observation, null placeholder, inferred duration or revised assessment
  are backfilled into `L`. Its original dependency/before/write/resource profile
  is unchanged. All no-effect values remain exactly the fixture baseline.
- **Variant RPHC-01-F:** An already supported historical default-false original
  uses its own authentic canonical representation and the same equality oracle.
  It is admitted only if that historical writer genuinely accepted that form;
  do not manufacture a legacy accepted request from a rejected new field.

## RPHC-02 — Source-bound originals recover their retained facts, not today's

- **References:** TASK, BP-H, CP, CT, CR, RA, RP, EW, Q; RET-09/11/13,
  REL-04/08/09.
- **Layers:** controlled contracts/data; genuine #59 Master/storage/native-trust
  history; #63 restart/upgrade variants; #61 documentary-history inspection.
- **Setup:** Commit `S0` and `S1` with genuine source/producer facts. Preserve the
  historical signed policy and receipt event even after current pointers advance.
- **Action:** Replace current policy/catalog pointers with the fixed newer
  fixture facts without altering the retained originals. Advance processing time
  to `2026-11-03T00:00:00Z`; recover each original after a lost response, then
  after process restart/supported history upgrade using the same original intent.
- **Expected:** Authorized recovery returns each original's exact PENDING result,
  source references, producer facts and history anchors. `S0` still has no optional
  observation. `S1` still records 21 days = 504 hours = 1,814,400 seconds;
  receipt `2026-10-01T08:00:00Z`, explicit `Africa/Cairo`, original submission
  `2026-10-22T08:00:00Z`, inclusive expiry `2026-10-22T08:00:00Z`, and WITHIN.
  Neither today's 14-day commercial period nor later processing/submission time
  changes those fields. The retained historical rights need not equal the current
  pointer. Exact byte equality and every no-effect assertion hold.

## RPHC-03 — Required-source/profile failure never enables legacy fallback

- **References:** TASK, BP-H, CR, RA, RP, CT, Q; RET-01/13, REL-09;
  Q-DB-02, Q-SEC-09, Q-RES-09.
- **Layers:** bounded controlled corruption/source fixtures; genuine #59
  production-source validation on disposable copies; applicable #63 variants.
- **Setup:** Keep the genuine `S0`/`S1` original anchor captures outside the
  disposable faulty copy. Apply exactly one fixed mutation per variant below.
- **Actions/variants:**

| Variant | Single mutation or source condition |
| --- | --- |
| RPHC-03-P | Required exact captured-promise source is missing, or its exact digest/identity no longer matches. Run missing and conflicting variants separately. |
| RPHC-03-C | Required original customer-receipt event or its authentic paid-sale/head/event producer chain is missing/inconsistent. Run each removed or conflicting fact separately. |
| RPHC-03-R | Required historical signed rights/activation source is missing, has changed signed content, has wrong company/branch binding, or native trust is negative/unknown. Run each separately. |
| RPHC-03-F | A foreign sale/portion or foreign receipt/activation with otherwise plausible dates replaces the required reference. Use the fixed foreign IDs. |
| RPHC-03-H | A disposable stored bundle drops its required reference/timing, or changes one canonical result, revision, before-state, ordered write or resource/dependency anchor. Mutate one anchor at a time. |

- **Expected:** Recovery refuses or reports honest source/history unavailability
  under the applicable public boundary. It does not report successful recovery
  through `L`'s no-source/no-timing profile, return a fabricated PENDING success,
  use another source, repair the original, or erase evidence. No trusted negative
  signature producer is invented; the rights contract's unsupported negative
  proof remains a non-durable source hold. Every baseline business value remains
  exact and the untouched original anchor capture remains intact. Exact QUALIFY
  recovery refusal wire code is an unresolved mapping, not permission to accept
  a fallback result. `S0` requires its qualified sources even without timing.

## RPHC-04 — Original retry identity and current disclosure authority survive

- **References:** TASK, BP-H, CT, CR, RA, Q; REL-04/08, CFG-05/06;
  Q-SEC-06/09, Q-RES-02/13.
- **Layers:** controlled original-identity variants; genuine #59 protected
  Master/recovery/auth/storage and admitted communication; applicable #63/#61.
- **Setup:** Use each genuine original. Retain its immutable actor and byte
  anchors while changing only the separately authorized current session state.
- **Action/variants:** Replay the original after a lost response and restart.
  Attempt the same operation with a changed optional-timing intent or different
  actor. Remove current protected disclosure/recovery access and try original-ID
  reopen/replay directly; then restore permitted access using a fresh valid
  session and recover the original again. These are separate reset variants.
- **Expected:** Matching authorized retries reproduce the exact original;
  changed intent/actor conflicts or is denied, never becomes a new accepted
  profile under that identity. Removed access releases no protected history or
  source content and creates no session/grant/approval; previous committed facts
  remain immutable. Fresh permitted recovery returns the same original PENDING
  result, actor and anchors. An old result/source or cached grant supplies no
  current authority. All counters/balances remain the baseline and unresolved
  physical/financial actions are not repeated.

## Precise unresolved harness mappings

The allowed contracts do not publish the complete existing QUALIFY request/result
wire profile, canonical legacy/source-bound result members, qualification refusal
codes, or the projection/producer encoding of dependencies, before-state, writes,
resources and their revisions. They also do not identify the historical writer
versions/provisioning steps required to produce each genuine retained profile.
Those mappings remain **UNKNOWN**. Confirm the actual public contract and bind
opaque genuine originals before execution; never invent field names or reason
constants, fake a native signature, or turn a candidate output into its oracle.

The observable expectation is fixed: original-byte/history equality when genuine
original prerequisites and current access hold; honest refusal/unavailability
with no legacy fallback when a required original source/profile fails. The
mapping uncertainty is neither an implementation support claim nor a passing
test. Any clarification that changes these semantic expectations requires a new
independently derived specification version.
