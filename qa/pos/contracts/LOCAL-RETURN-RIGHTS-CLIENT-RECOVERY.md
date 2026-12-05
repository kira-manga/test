# Return-rights client journal and original-result presentation

Scope: the shared application client recovery prerequisite for #35/#53/#40.
This is not native authoring/signing, activation authority, positive return
qualification or a new generic branch form. The existing
[activation contract](LOCAL-RETURN-RIGHTS-ACTIVATION.md) and
[publication contract](LOCAL-RETURN-RIGHTS-PUBLICATION.md) remain authoritative.

## Compatible command and client action

The existing `local.return-rights.activate` v1 command retains exactly the
canonical `expectedActiveRevision` decimal string and `signedPublication` JSON
string. A public request decoder and normalizer accept only that exact bounded
representation; normalization must refuse malformed or noncanonical bytes,
not repair them. Accepted bytes remain identical, including the exact inner
envelope. Syntax does not establish trust or authority.

The additive application action `RETURN_RIGHTS_ACTIVATE` belongs to Catalog and
maps to existing `CATALOG_ACTIVATE` / `ADMINISTER` permission. The old application
`CATALOG_ACTIVATE` action retains its `local.configuration.write` v1
company-SKU installation command and exact SKU target;
it cannot be relabelled as return-rights activation. Return-rights commands
match only the new action, with no action-approval selector. Other command/action
combinations and old journal representations are unchanged.

Shared client journal construction/validation must preserve the original actor,
device, branch, operation ID, command/version, canonical payload and semantic
digest. Original expected revision and signed envelope are never refreshed from
the current pointer, reparsed into a different request or resigned on retry.
The existing journal/lookup/submit/ACK workflow is reused. A generic branch
form cannot prepare this action: it returns `NOT_IMPLEMENTED` and creates no
journal entry or mutation. Native completed-output staging remains a separate
required integration; callers cannot supply signing authority through this action.

## Conservative continuation hint

The action's current permission hint targets the actual journal/session branch,
not the policy/publication ID, SKU, another branch or the mere existence of a
signature. The saved definition must have the same company as the original
journal/session scope. Missing command support, malformed saved input, mismatched
command/action/company or explicit branch-target denial cannot permit continuation.
Changing a client hint is not authoritative enforcement: the Master independently
validates the current session, device, permission and policy at protected operation
and commit boundaries. An already recorded result uses the existing separately
authorized original-operation recovery, not a new activation grant.

## Minimal original-result rendering

A recorded reply is documentary, not proof that a return is eligible. Before
presenting an activation outcome, join the exact canonical saved request to the
minimal result's company, publication, policy, company revision, signing key and
domain-prefixed content digest. The outer result code/committed flag must agree
with the inner result: committed corresponds only to the existing activated code
and the original expected local revision plus one; ordinary refusals have no
active revision. Overflow cannot be rendered as success. Existing reserved
signature-refusal syntax does not create a durable negative-trust producer:
only revision conflict, publication reuse and policy-sequence refusal currently
receive a validated ordinary-refusal presentation. Reserved signature refusal
retains the generic unvalidated receipt without policy navigation.

An accepted result offers a historical publication selector for a fresh protected
read. It contains no signed terms, continuing-rights notices or rule rows. A
refusal is explicitly not applied and creates no result-navigation record.
Malformed/mismatched results must not offer policy navigation or claim a specific
validated activation. Existing generic original-operation receipt information
may remain; it is not documentary policy content or legal eligibility.

All UI messages retain the documentary-only / no-stock-or-money distinction.
Selecting any resulting historical link rechecks current disclosure permission
through the existing protected reader. Closing or acknowledging a receipt never
grants policy disclosure, authoring or another activation.

## Verification boundaries

Independently freeze exact request bytes, command/action pairing, journal
round-trip/identity preservation, original CAS retention, permission-target and
result-identity/flag/refusal/malformed/overflow checks before execution. Bounded
codec/journal or controlled gateway checks do not qualify real native signing,
durable Master activation, SQLite admission, authenticated RPC, restart/restore,
revocation races, physical platforms or unchanged business ledgers. Those remain
separate required integration and owner-acceptance checks.

Authority: original blueprint §2.1, configuration CFG-05/06, RET-11/13 and
applicable session/security, duplicate/recovery and persistence requirements.
Central implementation and verification remain held.
