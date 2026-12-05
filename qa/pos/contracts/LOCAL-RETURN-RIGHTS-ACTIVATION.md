# Local return-rights documentary activation

This is the protected local persistence boundary for #53/#35. It retains and
selects a company-signed documentary policy. It does not classify an actual sale,
grant refund entitlement, replace a sale-promised policy or create customer-delivery
evidence. Those separate requirements remain unchanged and incomplete.

## Public commands and reads

- Command `local.return-rights.activate`, version 1. Ordered request fields:
  `expectedActiveRevision` (canonical decimal string) and `signedPublication`
  (the complete exact canonical signed envelope from
  [the publication contract](LOCAL-RETURN-RIGHTS-PUBLICATION.md)).
  `signedPublication` is a JSON string containing that exact envelope, not an
  embedded object. The outer request is also canonical: no whitespace, reordered,
  unknown, duplicate or omitted fields or alternate scalar/escape spellings.
- Read `local.return-rights.read`, version 1. Ordered query fields: `kind`, `id`.
  `kind` is `CURRENT` (null ID) or `PUBLICATION` (canonical publication UUID).
  Current and direct historical reads are protected; an ID grants no access.
  The query uses the same strict canonical representation, including explicit
  JSON null for the current selector's ID.
- Initial absence requires expected active revision `"0"`; first local activation
  has active storage revision `"1"`. Each successful replacement increments the
  active storage revision once. Publication materializations stay at storage
  generation `"1"`, independently of company policy revision.
- The initial company policy revision may be `"0"`. A replacement must have the
  same policy ID and exactly the next company policy revision. Gaps, old/reordered
  policy versions and policy identity replacement are refused. Broader controlled
  policy-identity migration is not enabled by this initial local producer.

New commands and policy-content disclosure require the Master's current protected
`CATALOG_ACTIVATE`/`ADMINISTER` authority, employee, admitted device, live session
and branch scope. Employee authority permits branch activation, never company
signing. The signature must verify against genuine installed native company trust
for the exact RETURN_RIGHTS domain/content; wrong-company, invalid or unknown trust
cannot activate even when the employee is otherwise authorized.

## Atomic persistence and recovery

Activation retains the exact signed envelope, reference identity/digest, original
operation/actor, permission-policy revision and recorded time. The active pointer
and immutable publication row, publication/policy-version claims, durable result,
audit and outbox commit together under the existing Master transaction. They create
no stock, sale, tender, return, refund, physical action or customer balance.

Only a genuine missing pointer with no contradictory claims is initial absence.
Malformed, partial, wrong-scope or producerless state is unavailable, not permission
to recreate or overwrite it. Reads validate the signed source and exact retained
activation producer/writes/result before returning documentary content. A historical
publication remains readable after replacement; it must not be required to equal
the current pointer. Current authority is rechecked on every protected read/result
release. Recovery of a minimal original operation receipt uses the existing
separately authorized result-recovery policy, not a stale activation grant: it
validates current identity, scope and original ownership/delegation, honors explicit
recovery denial, and never returns signed policy content or permits another
activation. After activation permission is removed, current and historical
policy-content reads remain denied even if that narrow receipt is recoverable.
This preserves the blueprint mutation-path result recovery rather than introducing
an accepting or caller-appointed permission rule.

Same-operation identical retries recover the original durable result; changed
operation payloads retain the existing kernel conflict behavior. Reusing a
publication UUID under a different operation is refused, even for identical bytes;
the caller must recover the original operation rather than invent a new activation.
Stale CAS, invalid trust/scope, version gaps, corrupt sources and overflow leave the
previous activation and all business effects unchanged. Unknown/lost responses do
not authorize replacement signing or a new operation identity.

Applied result code: `return.rights.activated_documentary_only`, with policy and
publication IDs, active revision and the signed-definition reference. Ordinary
refusal codes distinguish `return.rights.revision_conflict`,
`return.rights.publication_already_used`, `return.rights.policy_sequence_required`
and `return.rights.signature_required`. A signature refusal is durably recorded
only if its original negative trust basis can itself be authentically retained
and replayed. The current boolean native verifier does not provide that proof;
negative or unknown trust therefore remains a non-durable `SOURCE_UNAVAILABLE`
hold, not a fabricated durable signature refusal or an activation. Completing a
verified negative-trust producer remains outstanding. Corrupt protected
storage/source is a real storage/unavailable failure, not a false successful or
absent result.

Read results explicitly distinguish `ABSENT`, `PUBLISHED`, `SOURCE_UNAVAILABLE`.
`PUBLISHED` includes the complete exact signed envelope and immutable activation
attribution. `ABSENT` and `SOURCE_UNAVAILABLE` include no policy or activation.
No result reports legal eligibility or a qualified return decision.

### Version-one result fields

Read JSON has ordered `status`, `activation` fields. `activation` is explicitly
null for `ABSENT`/`SOURCE_UNAVAILABLE`; for `PUBLISHED` it has ordered `scope`,
`reference`, `signedPublication`, `activeRevision`, `operationId`, `actorId`,
`permissionPolicyRevision`, `recordedAt`. `scope` is the actual ordered branch
scope (`organizationId`, `companyId`, `branchId`). IDs are canonical UUIDs;
revisions are canonical nonnegative decimal JSON strings; original active revision
is at least 1. `recordedAt` uses the existing canonical UTC instant scalar.
`signedPublication` retains the exact envelope as a JSON string.

The reference's ordered fields are `company`, `publicationId`, `policyId`,
`companyRevision`, `bodyDigest`, `signingKeyId`. `company` is the ordered
organization/company scope. `bodyDigest` is lowercase-hex SHA-256 of the exact
RETURN_RIGHTS domain plus canonical definition JSON, not the envelope or bare
JSON. The identity/revision/key tuple must match the retained signed envelope.
The mutation's minimal result has ordered `code`, `policyId`, `publicationId`,
`activeRevision`, `reference`; only the applied result has nonnull active revision.
It never contains signed terms. These results use strict canonical JSON as above.

## Acceptance obligations

Independent cases must cover initial/replacement/history, current-authority and
revocation races, exact signatures/scope, stale CAS and competing versions, duplicate
operations/publication IDs, lost response and retry, process restart, corrupt and
partial producer/state, bounded content and unchanged financial/stock/claim effects.
Codec/unit checks are not substitutes for genuine Master/SQLite/admitted RPC/native
trust integration. Unexecuted runtime layers remain unverified. Central distribution
and owner/device acceptance remain separate and are not claimed here.

Authority: original company-policy §5; operational §8.1; blueprint §§2.1/4.6;
RET-01/09/10/11/12/13, CFG-05/06 and local atomicity/recovery/security gates.
