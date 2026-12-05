# Source-present return qualification with omitted entitlement expectation

Frozen specification: **RSE-v1**, 3 November 2026. Owning behavior: #53/#51.
All production execution, platform execution and owner acceptance: **NOT RUN**.
Tested implementation revision: **none**. This freeze is a specification, not
evidence that the behavior is implemented or verified.

## Scope and requirement mapping

An otherwise authorized `sales.return.case.write` / `QUALIFY` request that omits
the entitlement expectation must return `REVISION_CONFLICT` when the Master has
a genuine original receipt/entitlement. The case and business effects stay
unchanged. Retry/recovery must identify and close the exact original rejection,
including its producer, command, result, effects, resources and authentic BEFORE
evidence. Matching current values and null fields cannot authenticate history.

| Reference | Authoritative source | Bounded obligation covered here |
| --- | --- | --- |
| C-REQ | [Public clarification v3](../../contracts/LOCAL-RETURN-MISSING-RECEIPT-ASSESSMENT-v3.md), Request and compatibility | Canonical omission, decimal-string revisions, stable original body/identity |
| C-OUT | Same contract, Authoritative outcome | Source-present omission refuses; exact case revision, current ownership/access and genuine original evidence remain mandatory |
| C-APP | Same contract, Shared application behavior | Lookup does not prove absence; fresh submission revalidates; exact original-history recovery and current disclosure checks |
| D-SCALAR | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2 | Stable operation/actor/scope, canonical scalars, scoped related records |
| D-HISTORY | Same blueprint, §§3, 5.1, 5.3–5.4, 7–8 | Durable original results/effects, caller-authorized recovery, identity conflicts, authenticated complete recovery without re-execution |
| R-ORIGINAL | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2, 8.1, 8.3; [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §5 | Original local proof and allocations, independent return ownership, no invented entitlement or cross-branch redemption |
| RET | [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), RET-01/02/09/11/12/13 | Only the local proof, scope, original-snapshot and claim-preservation portions; these cases do not verify whole scenarios |
| REL | Same register, OWN-01/10 and REL-01/04/07/08/09/10 | Authorized historical access, offline local operation, stable attribution/result through restart and supported recovery |
| Q | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–10, 14; Q-DB-02/03/04/06/10, Q-SEC-01/02/03/04/06/09, Q-RES-01/02/04/07/08/09/10/13 | Independent committed-state views, genuine storage/RPC, failure boundaries, current access, integrity and compatible recovery |
| OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), Test-design separation; [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md) | Frozen requirements-only expectations; unrun native/device/owner checks remain unverified; central work remains held |

Positive qualification, return acceptance, legal eligibility calculations, defect
remedies, and a general multiple-delivery policy are outside this freeze. The
identical retries below test only recovery of this one stored rejection.

## Frozen fixtures and observations

All data are synthetic in an isolated, already provisioned branch. No credentials
or live financial operations are fixture inputs.

| Fixture ID | Required facts |
| --- | --- |
| F-SCOPE | Organization O1, company C1, selling branch B1. B2 is another branch of C1; C2 is another company in O1; O2 is another organization. These are distinct trusted identities. The admitted connection and local session establish B1 scope. |
| F-ACCESS | A is the current case owner and currently permitted return operator with a live branch-local session on an admitted B1 device; the real B1 Master is active. U is a different B1 employee with no case ownership or explicit recovery grant. S has a separately granted, explicitly scoped original-operation recovery permission; that grant confers no qualification/acceptance permission. A central administrator and a device/service identity have no branch employee permission by association. |
| F-CASE | Case `c1530000-0000-4000-8000-000000000001`, exact revision `"11"`, pending, owned by A, with a binding to the genuine local source F-SOURCE. A separate case has UUID `c1530000-0000-4000-8000-000000000002`, its own native originals and owner U. Existing claim, requested remedy, evidence, dates, policy snapshot, deadline and review data are preserved exactly. |
| F-SOURCE | Genuine B1 receipt/sale and initial entitlement were created by their real production producers and have authentic retained native history. The observed current entitlement revision is `"7"`; original refundable quantity is 2 whole units and original refundable value is EGP `"10000"` minor units; accepted/refunded quantities and amounts for this fixture are zero. Sale actors and original price/tax/discount/tender/cost snapshots are immutable. There is no missing-receipt exception. |
| F-CURRENT | Current CASE and entitlement views can match the values in F-CASE/F-SOURCE. They are comparison views, not substitutes for the original producing history. The initial entitlement is the exact authentic record established by the source producer, including its recorded initial revision; no initial revision is inferred from null or from current revision `"7"`. |
| F-COMMAND | Stable operation UUID `c1510000-0000-4000-8000-000000000001`, originating actor A, effective O1/C1/B1, procedure `sales.return.case.write`; payload is the exact compact UTF-8 JSON below. It is durably retained before first submission. Transient request/connection identifiers are not the operation identity. |
| F-REJECTION | The original protected production execution of F-COMMAND against F-CASE/F-SOURCE yields `REJECTED`, stable code `REVISION_CONFLICT`, and zero business writes/effects. Retain its exact authentic producer identity, original normalized command/body and actor/scope, stored result, complete recorded effects/writes/resources and native BEFORE provenance. Any permitted rejection audit/result metadata is captured once, without creating business rights. |
| F-ALTER | Each adversarial variant uses a separate disposable copy of authentic F-REJECTION evidence. Change exactly the stated fact. Keep the authentic original unchanged for comparison. A copied/tampered record is an attack input, never successful native-history evidence. |

```json
{"type":"QUALIFY","caseId":"c1530000-0000-4000-8000-000000000001","expectedCaseRevision":"11"}
```

F-SOURCE's exact initial producer metadata and the complete native resource
representation are acquired during future fixture setup solely to identify the
originals and create precise tampering inputs. Their authenticity must be proved
by the real native producer/history path. This freeze does not prescribe an
undocumented starting revision, resource schema, digest algorithm or storage
layout. Fixture setup may not invent history or substitute raw inserted current
rows for production provenance. If the specified source/CASE revisions cannot be
established authentically, record the native case **NOT RUN / prerequisite unmet**;
do not weaken the fixture or call a value-only substitute a pass.

The common business observation set **B** is the case and claim fields/revisions,
receipt and immutable source snapshots, entitlement and its existing witness,
accepted returns/lines, stock/reservation/custody/cost ledgers, payments/refunds and
drawer cash, exchange/deposit allocations, physical-action jobs and business
outboxes. Read B through independent authorized production read/ledger views from
a fresh native connection before and after the command and recovery. For this
fixture, quantity 2, remaining refundable EGP `"10000"`, current entitlement
revision `"7"`, accepted/refunded zero and every business ledger delta remain
exactly unchanged; no new qualification, eligibility, expiry, entitlement witness,
acceptance, stock, payment, refund or physical action arises. Permitted rejection
bookkeeping must retain the original identity/result without duplicate business
effects. Record its actual representation separately from B.

## Exact outcome vocabulary

| Outcome ID | Frozen observable expectation |
| --- | --- |
| O-CONFLICT | Authoritative business result `REJECTED` / `REVISION_CONFLICT`; F-CASE and B unchanged; omission stays omission. No silently filled-in revision or missing-source pending assessment. |
| O-ORIGINAL | Return the exact stored original `REJECTED` / `REVISION_CONFLICT` under its stable operation, original actor, body, scope and recorded producer/result/effects/resources; authentic BEFORE evidence closes that original. No new execution, rewritten originals or business effects. Response discloses only the current caller-authorized projection. |
| O-INVALID-HISTORY | Refuse to authenticate or disclose a purported valid recovered original from missing, corrupt, inconsistent or substituted evidence. No fabricated original result, absence proof, entitlement, new execution or business effects; retain authentic originals and report the recovery/integrity exception truthfully. Public inputs do not fix one machine code for every history corruption; a transport exception alone is insufficient evidence of this outcome. |
| O-ACCESS | Current protected authority/scope/ownership/session/device policy refuses the unauthorized action or disclosure; no private case/receipt/result leakage and B unchanged. Stored original attribution/result remains protected. Do not invent a recovery permission or erase the record. |
| O-INPUT | Refuse the noncanonical input without accepting it as canonical omission or revision zero; no business mutation or rights. The clarification specifies refusal, not one mandatory input-error code. |

All family and variant IDs below are stable. Variants inherit the stated fixture,
actions, outcome and observations unless the row supplies an explicit difference.
Every variant has execution status **NOT RUN**.

## Frozen case families

### RSE-v1-01 — Canonical intent and inert value checks

Layer: L0/L1 only. References: C-REQ, D-SCALAR.

| Variant | Input/action | Exact assertion |
| --- | --- | --- |
| RSE-v1-01-a | Decode and encode the exact F-COMMAND payload. | Decoded optional expectation is null; canonical body omits the field, uses revision `"11"` and preserves the shown order/spacing. It creates no source evidence. |
| RSE-v1-01-b | Append `,"expectedEntitlementRevision":null` before the closing brace. | O-INPUT; explicit null is not the omitted form. |
| RSE-v1-01-c | Use numeric `expectedCaseRevision:11`, or supply numeric `expectedEntitlementRevision:7`. Run each independently. | O-INPUT; revision JSON values must be decimal strings. No compatibility rewrite is allowed. |

These assertions and any predicate fed plain CASE/entitlement objects are inert
value checks. They cannot establish genuine native sources, admitted RPC,
transactional refusal, durable recovery or current authorization.

### RSE-v1-02 — Genuine source-present refusal

Layers: L2, L3. References: C-OUT, D-HISTORY, R-ORIGINAL, RET-01/09/11/12/13,
Q-DB-03/04, Q-SEC-02.

Use F-CASE/F-SOURCE/F-ACCESS and submit F-COMMAND through the protected Master.
Freeze the pre-command B and inspect independent post-command views plus retained
native operation evidence. RSE-v1-02-a uses the protected same-device adapter;
RSE-v1-02-b uses a real admitted client and actual P2pKit RPC; RSE-v1-02-c repeats
02-b with WAN/central unreachable while B1 LAN and provisioned local identities
remain healthy. **O-CONFLICT** applies to each. Persist F-REJECTION for later
families. A correct current CASE or genuine initial entitlement does not make the
missing caller expectation acceptable.

### RSE-v1-03 — Matching current views do not replace originals

Layers: L2/L3/L5, native history required. References: C-APP, D-HISTORY,
Q-DB-02/10, Q-RES-08/09.

Recover F-REJECTION with current CASE/entitlement views matching F-CURRENT.

| Variant | Native evidence supplied | Exact expectation |
| --- | --- | --- |
| RSE-v1-03-a | Exact retained producer/command/result/effects/resources, authentic original CASE BEFORE and authentic source/initial-entitlement history. | O-ORIGINAL. |
| RSE-v1-03-b | CASE BEFORE field is null or its original is absent; matching current CASE remains. Run null and absent independently. | O-INVALID-HISTORY. Current matching CASE cannot authenticate a missing original. |
| RSE-v1-03-c | Entitlement/source BEFORE evidence is null or absent; matching current entitlement and genuine initial-entitlement values remain. Run null and absent independently. | O-INVALID-HISTORY. Neither a null expectation nor matching initial/current values proves original absence or authenticates the original source. |
| RSE-v1-03-d | Original CASE, receipt or initial entitlement is partial/corrupt, while its matching current view remains intact. Run each original independently. | O-INVALID-HISTORY. Partial/corrupt proof must not be treated as proved absence. |

True receipt absence established by the protected Master has the separately
specified pending-assessment outcome in C-OUT; it is not this source-present
rejection. Copying absence evidence from another case, producer, scope or cut into
F-REJECTION does not authenticate this history.

### RSE-v1-04 — Wrong case, owner and scope

Layers: L2/L3/L5. References: C-OUT/C-APP, D-SCALAR/D-HISTORY, R-ORIGINAL,
OWN-01/10, RET-02, Q-SEC-01/04/09.

| Variant | Input/action | Exact expectation |
| --- | --- | --- |
| RSE-v1-04-a | In F-ALTER substitute the other case's otherwise authentic CASE BEFORE or source/initial-entitlement history; keep F-COMMAND targeting the first case. Run each substitution independently. | O-INVALID-HISTORY; UUID/value similarity does not close the requested original. |
| RSE-v1-04-b | U submits F-COMMAND or asks for F-REJECTION using a guessed operation ID, without ownership/recovery permission. Run fresh submission and recovery independently. | O-ACCESS. An authorized returns lookup of a historical receipt is not ownership of A's return case. |
| RSE-v1-04-c | Present otherwise valid records or a caller identity belonging to B2, C2 or O2; also test omitted effective scope. Run each independently through the protected boundary. | O-ACCESS for unauthorized access; O-INVALID-HISTORY for transplanted original proof. No cross-scope entitlement or business change and no unauthorized receipt detail. |
| RSE-v1-04-d | Invoke using a central human identity or an admitted device/service identity without a branch-local employee/recovery grant. | O-ACCESS; identity association/admission alone grants no return authority. |

### RSE-v1-05 — Exact producer, retained command and stored result

Layers: L2/L3/L5, native history required. References: C-REQ/C-APP,
D-SCALAR/D-HISTORY, Q-RES-02/09/13.

Starting with F-ALTER and an authorized recovery caller, recover after separately
altering: RSE-v1-05-a original producer/operation identity; RSE-v1-05-b retained
command procedure/type/case ID or expected case revision; RSE-v1-05-c original
omission to supplied `"0"` or `"7"`; RSE-v1-05-d retained actor or effective
scope; RSE-v1-05-e stored result status/code to a pending or successful outcome;
RSE-v1-05-f stored result's original operation/case attribution or permitted result
details. Every alteration is **O-INVALID-HISTORY** even if current CASE and
entitlement values still match. Each item separated by “or” is an independent
subrun of its stable variant.

RSE-v1-05-g instead submits changed semantic content under the same operation ID
against intact F-REJECTION: require `OPERATION_PAYLOAD_MISMATCH` and unchanged B,
without rewriting the stored original. A new transport request ID or connection
incarnation carrying the unchanged original body is not a semantic alteration.

### RSE-v1-06 — Complete effects, writes and resources

Layers: L2/L3/L5, native history required. References: C-APP, D-HISTORY,
Q-DB-03/10, Q-RES-08/09.

Capture the authentic recorded sets for F-REJECTION. It has zero business effects;
do not assume this means zero retained validation/resource metadata. Independently
alter F-ALTER as follows:

| Variant | Alteration | Exact expectation |
| --- | --- | --- |
| RSE-v1-06-a | Add a CASE/entitlement business write, qualification witness, stock/refund effect or physical job to the rejection. Run each separately. | O-INVALID-HISTORY; none may execute or be accepted as original. |
| RSE-v1-06-b | Omit or replace one actually recorded write/effect/result-link; if no member exists in a category, mark that subrun inapplicable with the captured empty set, then still perform 06-a's addition check. | O-INVALID-HISTORY for altered nonempty categories; genuine empty business sets remain empty. |
| RSE-v1-06-c | Remove, replace or add an original recorded resource, or change its identity/scope/revision/provenance. Run each separately. | O-INVALID-HISTORY; matching one current resource cannot close an altered complete original set. |
| RSE-v1-06-d | Attach a resource/effect from the other case's authentic producer, or from a different operation in B1. | O-INVALID-HISTORY; otherwise genuine records must belong to this exact original. |

The contract requires exact complete originals; it does not define a public
resource ordering. No ordering-only failure oracle is added here.

### RSE-v1-07 — Authentic BEFORE versus current drift or substituted absence

Layers: L2/L3/L5, native history required. References: C-OUT/C-APP, D-HISTORY,
RET-09/11/12/13, Q-DB-02/10, Q-RES-09.

| Variant | Input/action | Exact expectation |
| --- | --- | --- |
| RSE-v1-07-a | After original rejection, perform a legitimate case evidence/note edit under a different operation so current CASE revision becomes `"12"`; preserve authentic original F-REJECTION and CASE BEFORE at `"11"`. Recover with current permitted access. | O-ORIGINAL; do not requalify against revision `"12"`, restore revision `"11"` or undo the legitimate edit. B at recovery remains its post-edit state. |
| RSE-v1-07-b | Replace original BEFORE with the current revision-`"12"` CASE, or alter original revision/claim/binding/owner while leaving the correct old resource reference. Run each independently. | O-INVALID-HISTORY; current state does not rewrite the historical cut. |
| RSE-v1-07-c | Substitute source/entitlement evidence from a different producer or cut, or recompute a purported BEFORE value from today's catalog/policy/current rows. Run each independently. | O-INVALID-HISTORY; plausible values do not establish authentic originals. |
| RSE-v1-07-d | Replace source-present proof with null-only “absence,” a partial original, or authentic absence evidence for another case/scope/cut. | O-INVALID-HISTORY; no missing-source pending outcome may be fabricated for this stored rejection. |

### RSE-v1-08 — Lost reply and restart preserve this rejection

Layers: L2/L3/L5; real process and durable storage required. References:
C-REQ/C-APP, D-HISTORY, REL-04/08/10, Q-DB-03/04/06, Q-RES-02/04/09/13.

RSE-v1-08-a loses the reply after F-REJECTION is durably recorded, then queries
and retries the identical original. RSE-v1-08-b terminates/restarts the real Master
after that durable point before response; reopen with a fresh native connection
and fresh authorized session. RSE-v1-08-c restarts the real initiating client with
its durably retained original body/operation after reply loss and reconnects.
Each must yield **O-ORIGINAL**, retain omission and original actor, and leave B
unchanged. Inspect original result/history and any durable rejection bookkeeping
after another fresh read; an in-memory cached response is insufficient.

For each variant also use its separate F-ALTER copy with one missing authentic
BEFORE original: the same restart/retry must give **O-INVALID-HISTORY**. Restart
does not repair evidence by inventing rows, rerunning the command or treating null
as absence. If failure occurs before any durable original is recorded, distinguish
`NOT_RECORDED`/unknown truthfully; never claim a stored original exists. Only the
same original may be safely resubmitted, and genuine present source still requires
O-CONFLICT. No precommit failure may leave business effects or false success.

### RSE-v1-09 — Current authorization and persisted Master role

Layers: L2/L3/L5; physical lifecycle claims additionally require L6. References:
C-OUT/C-APP, D-HISTORY, REL-07/09, Q-SEC-01/03/04/06/09,
Q-RES-07/08/10.

Recover intact F-REJECTION after the following independent changes:

| Variant | Current condition/action | Exact expectation |
| --- | --- | --- |
| RSE-v1-09-a | A's session has ended/expired/revoked, account is disabled, or device admission is revoked. Run each independently, including after restart. | O-ACCESS; workflow retires on session-ended response; no stale private disclosure. Original remains intact. |
| RSE-v1-09-b | Return/recovery access is removed by an actually activated local policy; repeat after restart. | O-ACCESS. A merely pending central intent is not claimed to be local activation. |
| RSE-v1-09-c | A obtains a fresh legitimate B1 session and still has the explicit current permission needed to recover this original. | O-ORIGINAL; transient session/connection changes do not change original actor/body. No automatic grant is assumed. |
| RSE-v1-09-d | Explicitly authorized S uses the scoped recovery route; U attempts the same route with no grant. | S receives only its granted projection and O-ORIGINAL; U gets O-ACCESS. Original actor remains A; S acquires no qualification/acceptance rights. |
| RSE-v1-09-e | Restart a retired/sealed/stale Master or direct the request to its stale authority. | Refuse protected action/current disclosure under the actual persisted role; no competing execution. Preserve intact history for the authorized recovery route. |
| RSE-v1-09-f | Supported, explicitly authorized local recovery to a properly admitted replacement includes authentic F-REJECTION and complete originals; caller freshly authenticates with required access. | O-ORIGINAL across the approved epoch change; no bearer-token resurrection, cloned device identity or repeated effects. A copied database alone is not authority. If originals are incomplete/corrupt, O-INVALID-HISTORY applies instead. |

This specification grants no new supervisory/replacement authority. Where a
permitted route or qualified local recovery prerequisite does not exist, record
that variant NOT RUN with the exact unmet prerequisite; do not substitute an
unrestricted administrator. Central recovery execution remains held.

### RSE-v1-10 — Client lookup and fresh submission cannot bypass refusal

Layers: L4 with real L2/L3 dependencies, L5 race/failure variants. References:
C-APP/C-OUT, D-HISTORY, R-ORIGINAL, Q-RES-01/04, Q-SEC-03/06.

| Variant | Input/action | Exact expectation |
| --- | --- | --- |
| RSE-v1-10-a | Authorized bound pending case read succeeds; optional receipt lookup returns NotAvailable while genuine F-SOURCE exists on Master. Submit clearly labelled pending-assessment form. | Form retains case/remedy and omits expectation; protected submission yields O-CONFLICT, not presumed absence or acceptance. |
| RSE-v1-10-b | Source becomes observable after form creation but before submission, with the form still omitted. | O-CONFLICT; do not silently insert revision `"7"`, change original operation/body or create qualification. |
| RSE-v1-10-c | Legitimate case edit changes current revision to `"12"` before submitted F-COMMAND is checked by Master. | `REJECTED` / `REVISION_CONFLICT`; preserve the revision-`"12"` case and all B. A fresh client read does not waive the Master's exact case-CAS check. |
| RSE-v1-10-d | Current access/session/device is revoked between case read and submission, or lookup is denied/failed/cancelled. Run each independently. | Revoked submission is O-ACCESS; denied/failed lookup is not absence and does not erase successful case data or grant authority; cancellation propagates without new submission/effects. Session-ended retires workflow. |

## Execution binding and reporting

L0/L1 object/codec/predicate slices may report only their own frozen variant
assertions. They cannot be promoted to native integration PASS. Families 02–09
require real protected production command/history paths, production native
SQLite/Room persistence and genuine producer originals. RPC variants additionally
require actual admitted encrypted P2pKit RPC and current local authentication;
direct handler calls or in-memory stand-ins do not meet that boundary. Family 10
requires the real application workflow and Master, not an isolated form model.

Run applicable native variants against each production storage driver and required
Windows, macOS, Android, iPhone and iPad Master role; include admitted clients on
supported platforms and the protected one-device path. Record exact OS/minimum OS,
device/architecture, storage/driver/schema, source revision, provisioning/access,
original fixture identities, fault schedule/cut, interface, observed result and
independent B/history comparisons. The original inputs do not establish exact
minimum OS versions; record qualified actual versions before a platform claim.
Desktop automation, emulators and simulators cannot establish physical iPhone/
iPad or mobile lifecycle evidence. Physical shutdown/power-loss and owner runs
remain distinct from process-kill automation.

All variants are currently NOT RUN; no build/test total, value slice, delivery
acknowledgement or design freeze counts as production/native/platform acceptance.
Use the owner-directed split for deferred device/peripheral runs; missing code,
broken native/RPC integration or failed required automation remains development
work. Record source-present refusal and original-history closure separately so
one passing boundary cannot conceal an unverified one.

No new owner policy decision is required for these frozen observable assertions.
Public inputs do not mandate a corruption-error code, resource representation or
initial-entitlement starting revision; this freeze leaves those unprescribed while
requiring exact native originals, safe refusal and unchanged business effects.

Freeze changes require a separate version and independently derived rationale;
retain RSE-v1 and all execution outcomes. Executors may bind the harness without
changing IDs, semantic fixtures, actions, assertions or expected outcomes.
