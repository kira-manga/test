# Employee-policy activation — focused frozen v1

Specification status: `FROZEN`, 1 November 2026, from reviewed candidate v1.1.
Execution status: `NOT_RUN`; concrete execution bindings remain `UNBOUND`.

This candidate specifies seven small groups of observable local employee-policy
transitions. It covers complete scoped activation, invalid and stale requests,
reduced session concurrency, current Master permission checks, historical
authorization, bounded local delegation and original-operation recovery. It does
not replace the original scenario register or a broader recovery qualification.

`cases.md` and `fixtures.json` contain the expected business behavior. Fixture
labels and policy field labels are semantic descriptions, not new API names or a
claim that a production provisioning, fault or observation adapter exists.
`bindings.md` records the missing bindings and business decisions. Every result in
`outcomes.json` remains `NOT_RUN`; no tested revision or evidence is supplied.

The candidate can be frozen only with its current expectations and unresolved
items intact. An executor may bind supported production operations and independent
observations without changing the oracles. A changed oracle needs a separately
versioned rationale preserving this version. Self-consistency does not mean
execution-ready or verified behavior. This revision clarifies current-authentication
prerequisites, documentary actors, protected-read bindings and independent
rejection-case setup; the numeric oracles are unchanged.

## Authority and traceability

All original sources below are under `../../requirements/original/`.

| Short reference | Source and relevant sections |
| --- | --- |
| POL | `POS_COMPANY_POLICIES_AND_CATALOG.md` §§1–2: company head, explicit denies, bounded delegation, configured limits, current activated policy, protected historical reads |
| OPS | `POS_OPERATIONAL_SPECIFICATION.md` §2: branch identity, configured interactive-session concurrency and preserved pending operations |
| ARCH | `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §§5–9, 11, 14: identity, local administration, sessions, current permission checks, atomic commands and complete ordered activation |
| BLUEPRINT | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§1, 2.1–2.2, 4.1–4.2, 5.1–5.4, 6, 10: authority separation, revisions, activation/delegation, exact command identity, recovery access and retained policy history |
| ACCEPT | `POS_ACCEPTANCE_SCENARIOS.md`: OWN-01, OWN-10, CASH-06, CFG-01/02/03/05/06/08 and UX-06 |
| QUALITY | `POS_TEST_AND_QUALITY_PLAN.md` §§2–5, 9–10: L1/L2/local L3 boundaries, N1/N2/N4/N5/N7, Q-DB-03, Q-SEC-03/04/05/06/09 and Q-RES-01/02/09/10 |

The owner directive in `../../requirements/OWNER-DIRECTIVE.md` requires independent
design and actual production integration; it holds central work until separate
owner authorization. The three permitted behavior contracts are
`../../contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md`,
`../../contracts/LOCAL-SESSION-RENEWAL-IDENTITY-v1.md` and
`../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md`.

## Layers, platforms and conditions

The seven groups are candidates for L1 deterministic business checks where a pure
production entry point exists. Such a result cannot establish durable activation,
session lineage, current Master enforcement, network behavior or business
acceptance. L2 requires the actual production service and SQLite driver, with
fresh authoritative observations. Local L3 requires the protected same-device
adapter and real admitted-client LAN path. No central stack is authorized by this
candidate; authenticated administration intent must use an explicitly identified
synthetic local provisioning fixture and cannot establish real central publishing.

Run applicable L2/local L3 checks for Windows, macOS, Android, physical iPhone and
physical iPad master/client roles. Shared-domain execution on an available target
does not qualify another platform. For each case use N1 and N2 (WAN unavailable;
with and without a reachable optional standby), plus its listed N4/N5/N7 variant.
The central phase, owner manual acceptance and unexecuted platforms remain gaps.
The actual platform/driver/adapter execution record is B-PLATFORM `UNBOUND`.

Each case has separate L1, L2 and LOCAL_L3 outcome slots. The L1 slot is limited
to the pure assertions listed below. A bounded pure pass must not change the whole
case to PASS, satisfy its unexecuted durable/network assertions, or imply that an
unbound production policy-management path exists.

| Case | Bounded L1 candidate assertions only |
| --- | --- |
| EPF-01 | Declared predecessor ordering, complete snapshot values and target isolation semantics |
| EPF-02 | Input/revision/scope and operation-content rejection semantics; no durable-result claim |
| EPF-03 | Current configured-cap admission invariant and same-lineage refresh semantics; no proof of stored sessions, throttling or token rotation |
| EPF-04 | Separate stale-auth no-unauthorized-effect semantics and current-auth grant decisions, plus the three exact both-ceiling arithmetic rows |
| EPF-05 | Current RECORD/RETURN_LOOKUP policy matrix; no proof of persisted historical results |
| EPF-06 | Explicit delegation target/scope and tighter/excess ceiling decisions |
| EPF-07 | Permitted before/after authorization-cut semantics and stable original identity; no lost-response/restart proof |

All production Master enforcement, durable activation/session/receipt results and
the one restart remain in their corresponding L2/LOCAL_L3 slots. Whole-case
closure requires the applicable assertions at all claimed layers and retains
platform/manual gaps separately.

## Common observables

Each case resets its own synthetic fixture. Observe the exact employee, branch,
active complete policy, effective grants/limits, authorized interactive work-session
lineages and immutable issuance identities. Observe policy/result/audit facts and
receipt heads/events through an authorized independent read after the transaction,
not merely a client permission snapshot or success envelope.

Recipe references do not borrow another case's state, result or evidence. EPF-02
independently performs its own genuine activation12 before every rejection variant.
Specific ceiling or permission decisions require proved usable current
authentication under B-CURRENT-SESSION. Old-token/pre-cut-grant safety refusals
remain distinct from those decision oracles. Positive documentary readers are the
currently authenticated original subject under their applicable activated policy;
the switched-to peer does not inherit the subject's documentary grant.

For a refused activation, policy/session/business state is unchanged. A truthful
inbox rejection or security audit is permitted and must not be counted as an
activation or business effect. For a refused receipt write there is no new receipt
event, quantity, head increment or committed success. Refusals may retain a stable
rejection result/audit. Policy and receipt operations preserve the monetary and
stock baseline in `fixtures.json`. Authorization changes never rewrite prior
actors, paid amounts, original sold quantities or committed results.

The fixture's `11 → 12 → 13` sequence has explicit predecessor dependencies. It
tests consecutive application of that declared chain separately for each target;
it does not establish a universal requirement that every policy number increases
by exactly one. Revision-stream coordinates and exact session-survivor selection
remain `UNBOUND`.
