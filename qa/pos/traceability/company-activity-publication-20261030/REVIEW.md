# Company activity publication — scoped source review

30 October 2026. This review covers only the additive company publication
prerequisite in #14/#28/#51, not branch activation or FOOD workflow completion.

## Accepted source boundaries

- The activity publication owns a validated snapshot of its explicit activity
  set. Caller input and returned collections cannot mutate the stored value;
  structural equality/hash, copy and destructuring retain value semantics.
- The explicit serializer preserves the public v1 ordered definition and signed
  envelope. Duplicate/unknown/unsorted activities, noncanonical identities and
  revisions, repaired UTF-8 and noncanonical bytes are refused. Content and
  envelope bounds are independently 49,152 bytes.
- `COMPANY_ACTIVITY_PROFILE_V1` is appended to the original business-publication
  kind list with its own signing domain. Existing SKU/recipe names, domains and
  native founding/installation lifecycle are unchanged by this increment.
- Typed native proposal/review/output conversion binds the exact company,
  publication/profile identity, kind and canonical content. Syntax-valid signed
  data still requires the existing exact-content company signature verifier.
- Actual native prepare/review/head authentication/sign/retain/recover remains
  the original owner-controlled mechanism. No alternative root, accepting
  signature provider, employee grant or branch activation is introduced.
- New production behavior is common Kotlin. No platform-specific workflow,
  dependency fork, database migration, kitchen execution or order/stock/payment
  effect is added.

The initial mutable-set aliasing finding was corrected before verification;
scoped rereview accepted the snapshot and serializer correction. No remaining
bounded source finding was reported. Inspection does not prove runtime behavior
or unchanged old-format bytes.

## Required separate verification

Independent frozen codec/proposal slices, affected compilation and relevant
regressions must be executed and reported separately. Genuine native review and
signature authenticity, complete legacy fixtures, retention/restart/fault/backup,
current Master/persistence/admitted RPC, activity activation, blocked-unpaid
lineage and connected UI remain separate requirements. Native-unavailable support
must stay unavailable; publication alone is not authority for a FOOD operation.

Owner/device acceptance remains #61. Central implementation and verification are
held. See the execution record for actual results rather than treating this
source review as a pass of a whole acceptance case.

## Frozen harness review

The separate harness was reviewed against the frozen public cases before test
execution. All 23 embedded JSON literals match the independently frozen vectors;
16 activity sets and 65 insertion orders are enumerated without deriving expected
bytes from production encoders. Raw malformed UTF-8 reaches the byte decoders.
Collection tests preserve literal bytes, fields, equality, captured hashes and
original/comparison-key lookups after each fresh mutation.

The public proposal is tested only as a descriptive request. Owner-only action
and completed-output constructors are not fabricated or exposed. The verifier
callback only refuses: it checks exact forwarding, not Ed25519 authenticity.
Already-invalid padded records are tested for refusal, not valid-cap acceptance
or an unobservable pre-parser size guard. Remaining original-review, valid legacy,
cryptographic and actual native/runtime observations remain explicitly unbound.
