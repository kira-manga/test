# Native founding credential transfer v1

This host specification covers the established 32-byte salt and 32-byte
native-peppered verifier profile, exact nonnegative native metadata, independent
buffer ownership, owned scratch cleanup, terminal/idempotent clear and atomic
copy/use versus clear. All data is synthetic; verifier bytes are opaque fixtures,
not computed credentials.

- [cases.md](cases.md) defines eight stable cases, requirement citations,
  observations and exact expected outcomes.
- [fixtures.json](fixtures.json) contains complete byte inputs, malformed profile
  variants, metadata, mutations, cleanup bytes and concurrency variants.

Version: v1. Execution status: **NOT RUN**. Ready for a separate immutable freeze
before harness wiring/execution. Wiring must preserve these inputs and expected
results; corrections require a separately versioned rationale.

The pack establishes only host transfer-buffer behavior. It does not establish
Android/native crypto, OS metadata measurement, account/authentication, storage,
Room, RPC, permissions or business acceptance. Erasure needs observation of the
actual owned arrays. Invalid-admission refusal alone cannot establish the required
zero transient scratch copies; without a faithful copy/allocation observation,
that assertion remains explicitly unverified. Source review and runtime byte
observations must be reported separately.
