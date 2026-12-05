# Frozen v1 — native bindings and fixed business oracles

All native bindings are **UNBOUND**. All executable outcomes are **NOT_RUN**.
NB-01–NB-06 are stable binding-step IDs, not completed application tests.
Source aliases are defined in [README.md](README.md).

## Fixed synthetic fixture

Run independent FOUNDER and ENROLLED instances: the original collector and own
receipt writer are respectively a genuinely initially provisioned branch account
and a genuinely subsequently enrolled branch account. Both require current valid
sessions, admitted devices and `CUSTOMER_RECEIPT_RECORD/PERFORM`. E1 and E2 below
are observation labels, not employee identities. Cross-owner variants require an
explicit current ANY_OWNER grant; enrollment or payment authority grants neither
that scope nor receipt-record permission (C; D§§4.1–4.2; M).

The two genuine original portions must have these exact base-unit quantities and
precision. No discounts, added charges/tax amounts, prior stock/cash movements,
returns or refunds enter this isolated arithmetic fixture. An authorized setup
unable to produce these exact originals/totals is UNBOUND, not a reason to rewrite
the expected numbers.

| Fixed expectation | UNIT original (scale 0) | WEIGHT original (kg, scale 3) |
| --- | --- | --- |
| Starting sellable stock | 30 unit | 12.500 kg |
| Original unit cost | EGP 10.00/unit | EGP 32.00/kg |
| Starting stock value | EGP 300.00 | EGP 400.00 |
| Sold quantity | 7 unit | 2.750 kg |
| Customer price | EGP 22.00/unit | EGP 80.00/kg |
| Sale amount contribution | EGP 154.00 | EGP 220.00 |
| Stock after genuine Finalize | 23 unit | 9.750 kg |
| Stock value after Finalize | EGP 230.00 | EGP 312.00 |
| E1 observation, expected head revision 0 | 2 unit | 0.650 kg |
| E2 observation, expected head revision 1 | 1 unit | 0.900 kg |
| Head after E2: cumulative observed | 3 unit | 1.550 kg |
| Head after E2: original quantity not observed | 4 unit | 1.200 kg |

The genuine sale and cash collection are **EGP 374.00**; opening float is
**EGP 100.00**; expected drawer cash is **EGP 474.00**. After E1 the head is
revision/event count **1/1**; after E2 it is **2/2**. Each success and refusal
preserves post-Finalize stock/valuation, sale/tender/cash, original sold quantities
and existing entitlement exactly. There are no receipt-produced financial,
inventory, return/refund or kitchen effects (C; O§8). These values were calculated
independently, not derived from a native response.

## Exactly which checks this recipe can bind

This is the complete bounded binding inventory, not a new broad test suite. Each
row is currently **UNBOUND / NOT_RUN** and becomes executable only after its
qualified native prerequisites and independent freeze/review are complete.

| Check | Candidate binding supplied |
| --- | --- |
| Genuine original/current actor | FOUNDER and ENROLLED instances; legitimate scope, separate account/device, actual collector, current own receipt-record access, genuine paid originals and proved initial NotRecorded/revision 0. |
| Two partial observations | Exact E1 and E2 inputs, actual-ID canonical sorting, distinct durable initiating operations, head/event counts 1/1 then 2/2, fixed cumulative and unobserved quantities. |
| Actual time and staged request | Genuine paid instant, explicit employee observation and Cairo zone fixed before first send, actual Master commit source, inclusive P ≤ O_i ≤ C_i and no timestamp/body/CAS replacement. No fixed-calendar/equality/spacing claim. |
| Original immutable recovery | Original-operation success recovery after separately qualified lost-response/restart faults, exact retained identities/times/versions, no extra event, fresh current access and actual same-Master epoch retention. This is not a fault harness or complete restore suite. |
| No business effects | Exact fixed stock/valuation/sale/tender/cash/entitlement comparator on receipt success and on independently specified refusals. This comparator does not itself bind a refusal's stimulus or temporal/capacity boundary. |

Concurrency, revocation races, cancellation, complete restore, protected read/UI
variants and capacity/boundary schedules still need their independently specified
cases and qualified executable bindings. This recipe neither substitutes for those
cases nor claims their coverage.

## Predeclared binding recipe

### NB-01 — legitimate branch and current authority

Use an isolated legitimately provisioned branch or a separately qualified
authenticated local provisioning source. Genuinely provision the founding account,
audit subsequent employee enrollment, establish admitted devices and current
grants, and retain the actual persisted active Master assignment. Record verified
scope/account/device mappings and the complete current activated account,
credential-lifecycle, admission, session, grant, policy and authority state through
qualified protected evidence; keep credentials out of published artifacts.
Historical collector/grant/policy evidence is not current authorization. Missing
trust, recovery prerequisites or safe evidence bindings remain UNBOUND (D§§1,
2.2, 4.1–4.2, 8; P§7; M).

### NB-02 — genuine native sale prerequisites

Configure the exact synthetic stock, prices/costs and float through authorized
native workflows. Genuinely collect and finalize the same-branch RETAIL sale;
verify actual collector, original sale/Finalize operation, paid instant and the two
complete normalized original portions. Do not synthesize paid/Finalize records,
change an unpaid release date or merge/split incompatible native portions to make
the fixture fit. Verify the fixed stock/money baseline from genuine committed
evidence before any receipt dispatch (C; D§5.2; O§8; P§7).

### NB-03 — bind generated identities and original head

Bind actual trusted organization/company/branch, account/device, sale and original
portion identities before dispatch. New DomainIds obey the generated canonical
lowercase UUID contract; StorageIds and existing shared directory identifiers need
verified mappings and must not all be assumed UUIDs (D§§2.1–2.2).

Use the closed RECORD/default read purpose to prove the genuine original and
`NotRecorded(original)` at head revision 0, not unavailable evidence or an orphan
head/event. Never fall back to RETURN_LOOKUP after RECORD denial. Sort request
portions by their actual canonical original IDs, not fixture label order (C).

### NB-04 — freeze each initiating request before its first send

Use the lawful native initiating application to generate and durably retain each
branch-unique OperationId. A predeclared literal is eligible only if the actual
public initiating API lawfully supports it and the generation, uniqueness and
pre-send durability contract is met. Otherwise bind the genuine generated value
for this candidate; any earlier literal assertion remains UNBOUND. No adapter
bypass is allowed. The same OperationId must not be reused with a different
semantic body or actor; lawful retry/restart recovery preserves the exact original
operation/body/actor under current authorized access (D§§2.1, 5.2; C).

For E1, the authorized employee explicitly attests the actual observed UTC instant
after genuine paid Finalize and explicitly confirms **Africa/Cairo**. Pin actual
sale/portions, units/scales, quantities, head revision 0, observation
`CUSTOMER_RECEIVED_AT_COUNTER`, actor and operation in the exact request before
dispatch. E2 uses the independently verified head revision 1 and its own genuine
observation, not an invented E1-plus-one-second timestamp. Its body and operation
are likewise fixed before its first dispatch. Lost replies, delayed submission,
restart or current-clock changes never replace either observation, zone or CAS.
Only the Master supplies each actual `recordedAt` (C; D§4.2; G§6).

### NB-05 — authoritative original time and independent success evidence

Before execution, qualify and name the authorized durable original-event,
operation-result and actual Master-commit evidence sources and fresh-connection
read method. Bind the genuine paid Finalize instant `P`, pre-dispatch employee
attestation `O_i` and original actual Master commit instant `C_i` for each event.
Require **P ≤ O_i ≤ C_i**, exact explicit Cairo zone, matching actual identities,
canonical committed success code/payload and the predeclared head/event quantities
and counts. Record the original `recordedAt = C_i` once from that qualified
authoritative evidence; never take a retry's wall-clock value as the original.

Verify atomic durable event/head/result/audit/outbox presence and unchanged fixed
business values from real production persistence. Corroborate returned success
with authorized fresh durable reads of the original event/result; a response echo,
client clock or numeric values copied from actual output is not a success oracle.
An unavailable/inconsistent/missing source is not `NotRecorded` or success. This
does not claim that database evidence proves a physical handover (C; D§5.2;
Q§§3, 7).

### NB-06 — exact immutable recovery under current access

Use the same original operation/body/actor after qualified lost-response/restart
faults. Re-establish genuine current sessions/admission/access where required;
never revive copied bearer tokens or promote historical authorization. An
authorized recovery must retain the original operation/event/result identities,
observed UTC time, Cairo zone, actual original `recordedAt`, quantities and origin
authority/version values exactly, with no added event or business effect.
Same-Master restart retains its actual epoch; qualified replacement requires its
approved new authority and preserves original history. Unauthorized recovery
releases no protected result. Bind fault boundaries and supported coherent local
restore before their affected checks; central stays held (C; D§§5.3, 7–8; M).

## Explicit UNBOUND items and preserved earlier assertions

| Item | Candidate limit / preservation rule |
| --- | --- |
| B-ID | Actual native mappings and lawful initiating API are UNBOUND. Earlier literal scope/employee/device/operation IDs cannot be silently substituted. |
| B-AUTH | Current state, grant activation/revocation and transaction-time checks are UNBOUND. Captured actual policy revisions/authority epochs do not satisfy earlier exact numbers such as 11/12 or 7/8. |
| B-ORIGINAL | Native original shape, complete paid evidence and collector mapping are UNBOUND. Incompatible portion shapes, actual-ID ordering or different exact units cannot silently weaken earlier fixture/ordering assertions. |
| B-TIME | Native paid/observed/commit sources are UNBOUND. Any earlier exact calendar instants, including January or October/November 2026, remain unchanged. Actual-time inequalities and exact retention are a new rule, not a pass for those literals. |
| B-EQUALITY | `O_i == C_i` cannot be guaranteed by fixing a future actual commit value before dispatch. `O_i == P` requires a genuine explicit attestation of that exact observation, not automatic inference from payment. These earlier equality checks remain UNBOUND if not genuinely established. |
| B-DATES | Same-day native observations do not establish earlier multi-date coverage; variable actual spacing does not establish a frozen one-second event schedule. |
| B-FUTURE | A future-time refusal-crossing check must still be demonstrably future at its first refusal and past at later retry, retaining the unchanged original operation/body and original durable refusal. A permanently invalid timestamp, artificial clock shift or replacement operation is not a substitute. This recipe does not bind that schedule. |
| B-WIRE/B-BYTES | Actual normalized wire/result/refusal bindings, exact 8 KiB request/64 KiB aggregate encodings and native portion/capacity boundaries are UNBOUND. Changing padding, encoding, sort order or native shape cannot silently relax earlier exact-boundary oracles. |
| B-FAULT | Actual commit/transport/termination/restore boundaries and supported protected recovery are UNBOUND; no controlled-port or arithmetic result establishes production restart evidence. |
| B-PLATFORM | Actual L2–L6 environments and Q§4.3 platform/role coverage are UNBOUND and NOT_RUN. Owner hands-on acceptance remains separate. |

Any adoption must retain earlier frozen results and use a separately versioned,
requirements-derived rationale. No automatic remapping, execution authorization
or passing result follows from this candidate.
