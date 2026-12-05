# Original policy-activation audit value

Scope: #51. This profile describes the immutable audit companion of an original
employee-policy activation, not the complete policy publication or native authority.
It supplements [policy authoring](LOCAL-EMPLOYEE-POLICY-AUTHORING.md) and
[protected authentication storage](LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md).
Original authorities: [ordered policy activation and retained identity](../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
and [complete recovery/security verification](../requirements/original/POS_TEST_AND_QUALITY_PLAN.md).

## Complete immutable audit content

The existing ordinary event profile is `ukkera.local-auth-event/v1`.
For the original native policy-activation lane, the complete event contains:

| Field | Required original value |
|---|---|
| `scope` | Original organization, company and branch IDs. |
| `eventId` | Original activation request ID. |
| `kind` | `POLICY_ACTIVATED`. |
| `targetId` | Original target employee ID. |
| `operatorId`, `sessionId` | Explicit null in this native-approval lane; the separately retained head authority is not fabricated as an employee session. |
| `accountRevision` | Exact protected account revision after the original activation. |
| `at` | Original monotonic observation: exact boot ID and elapsed milliseconds. |
| `contentDigest` | Original complete activation-request digest. |
| `revision` | Immutable event revision zero. |

The event does not embed the complete policy or its grant collections. Those
have their own retained definition, policy record and native source. Today's
policy or a later audit cannot replace this original companion. IDs, revisions,
timestamps and digests are DATA, not a native witness or permission grant.

Existing canonical storage framing, decimal-string integer representation,
explicit nulls, binding and strict decoding remain unchanged. A restored event
with the same complete values must match its original literal independently of
object allocation or deserialization. Different scope components, request,
kind, target, attribution, account revision, either timestamp component or
content digest cannot match that original. A non-event value or changed/noncanonical
original bytes cannot stand in for the complete expected event.

## Verification boundary

Synthetic event values, codec round trips and complete-value comparisons verify
only their bounded DATA assertions. They do not supply selected native history,
approved policy truth, actual protected rows, lineage, durable commit, settlement,
session revocation or restart. Original source selection, complete chronological
history, protected binding/digest, all original effects and actual native/driver
closure must independently succeed before recovery or authority is available.

Required non-device production integration remains #59. Installed platform and
restart variants remain #63; owner acceptance is #61. Missing or conflicting
native history stays unavailable. Central implementation and verification are held.
