# Local physical tender and observation — public behavior, version 1

This is an intended observable behavior contract for independent requirements-based
test design. It describes no implementation, internal algorithm, source change,
known failure, harness, existing test, or expected numeric fixture. It does not
authorize central work or change the original business scope.

Authority: the original 21 October handoff, especially
`POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §§1, 5–12, 18–22;
`POS_OPERATIONAL_SPECIFICATION.md` cash, order, payment, return and food sections;
`POS_ACCEPTANCE_SCENARIOS.md`; `POS_TEST_AND_QUALITY_PLAN.md`; and the owner's
24 October local-completion/independent-verification directive.

## Business boundary

- The branch's one active local master authorizes and durably records branch
  business. A local UI on the master and an admitted separate local client use
  the same business authority. Healthy local operation does not need WAN,
  central login/lease, a standby acknowledgement or a bank API.
- Cash changes hands physically. Electronic charges/refunds are performed on an
  external terminal/service and recorded as the authorized employee's attestation
  and reference. The POS must not execute a real bank charge/refund in testing.
- The UI must distinguish an instruction to perform a new physical action,
  retained employee observation, acknowledged business record, actual financial
  application, uncertain outcome and outstanding liability. A saved record,
  pending response or successful lookup is not an instruction to perform money
  movement again. Observation and application may be pending independently.
- All restaurants, cafés, clothing and supermarkets remain in scope. Food
  preparation/fulfillment, cash collection, refunds, stock and charge decisions
  retain their original separate meanings. A narrower available activity is not
  permission to waive the others.

## Public local interaction and recovery semantics

- New physical collection/refund instructions require a genuine currently
  authorized original interactive employee/device session, appropriate amount/
  scope/target permissions, and the applicable current business preconditions.
  Displayed permission hints alone confer no authority.
- The system must provide durable local recording for the contemplated action
  before instructing the operator to perform it. Known inability to retain the
  required observation means no new instruction. It must not falsely label a
  completed or uncertain physical action as not performed because later POS
  storage or communication failed.
- A displayed instruction belongs to its original operation, amount, currency,
  tender, document, employee, device and interactive presentation. Retry, result
  recovery, reconnect, relogin, token refresh, user switching or delayed delivery
  must not silently turn it into a fresh instruction or rebind it to another user.
- A reported physical outcome is preserved under its original identity. Successful,
  failed/not-performed and unknown outcomes must remain distinct. A later resolution
  of an unknown outcome is linked to the original fact and must not overwrite the
  original history or authorize repetition of the physical action.
- Retention/re-delivery of an already captured original observation survives loss
  of the originating employee's interactive session. This does not revive revoked
  credentials, grant current financial action permission or disclose private
  results to a new employee. Supervisor/recovery activity needs its own actual
  authorization and preserves original attribution.
- The exact same business operation can be retried/recovered without duplicate
  money, stock, allocation, liability, receipt, tax, kitchen or cash-ledger effects.
  A reused identity with materially changed content cannot masquerade as the
  original. Independent permitted operations must remain concurrent within the
  original serialization, inventory and cash-custody rules.
- Cancelling a UI wait or losing a response does not prove that accepted work was
  cancelled or absent. Pending work remains discoverable after process restart
  and normal offline reopen. A new user must not inherit the old user's pending
  instruction, credentials or private presentation.
- Safety/permission withdrawal prevents uncommitted publication and further new
  action; it cannot recall information already legitimately disclosed or undo an
  actual physical event. Tests must distinguish those observable boundaries rather
  than require retroactive cancellation of real-world effects.

## Financial and inventory invariants

Use the original rules for supported tenders, split/partial collection, cash
change, actual refunds, original-sale entitlement, taxes, rounding and same-branch
returns. Card/electronic records do not enter drawer cash. Closing and financial
reports must expose unresolved obligations rather than invent zero balances.
An unpaid/unknown event cannot become a paid sale by recovery alone, and a refund
due cannot become an actual payout without the authorized observed outcome.
No credit/wallet/loyalty or cross-branch return capability is introduced.

## Verification boundary

Independently derive concrete cases, synthetic inputs and numeric expected
outcomes from the requirements. Include high-level UI/business journeys AND
integration through actual production services, durable persistence and real
local communication. Include the owner's requested cancellation, concurrency,
duplicate/lost-response, process-restart, offline, revocation, capacity and backup-
restoration conditions where applicable. Implementation substitutes and isolated
rules are not full workflow evidence; distinguish each permitted layer.

Name the original scenarios/gates exercised and the exact residual obligations.
Do not declare a platform/hardware path verified without execution. Central-only
obligations stay deferred, not passed; mixed scenarios retain their local duties.
Where the original specification leaves a business decision unresolved, record
it explicitly instead of choosing an outcome to fit software. Freeze/version
the independent cases before any executor reads implementation or runs them.
