# Native-device and SDK association prerequisite — v1

Review candidate for #49/#16 and original F13. All cases are `NOT RUN`;
review/freeze and separate production wiring remain pending. This specification
does not establish device admission, RPC serving, development closure or owner
acceptance.

The native device signing key and SDK transport key remain distinct. Remote trust
requires the original native key owner to prove the complete original association,
the Master's independent verification, explicit head-approval coverage, original
admission/history, and the actual authenticated SDK callback. Stored association
evidence alone grants neither a live login nor employee or resource authority.

[cases.md](cases.md) contains 28 stable cases. [fixtures.json](fixtures.json)
contains synthetic semantic fixtures, independently specified variants and public
V2 syntax vectors. Opaque fixture labels identify facts; they are not proposed
signed envelopes, API names or native storage records. Public text/byte vectors
test DATA syntax and do not identify an authenticated Kit. A controlled fixture
result establishes only the bounded behavior it actually exercises.

## Case inventory

| Case | Behavior |
| --- | --- |
| NSA-001 | Complete authenticated original association |
| NSA-002 | Distinct native and SDK identities |
| NSA-003 | Untrusted claims cannot supply association |
| NSA-004 | Actual original SDK callback evidence is required |
| NSA-005 | Every original context fact must match |
| NSA-006 | Complete head approval and admission/history must join |
| NSA-007 | Legacy signed originals remain unchanged and insufficient |
| NSA-008 | DATA, association, admission and employee authority stay separate |
| NSA-009 | Current original native and employee authority is rechecked |
| NSA-010 | A same-key successor cannot adopt the old physical binding |
| NSA-011 | Advisory network changes do not select another identity |
| NSA-012 | Original context and intent survive before signing |
| NSA-013 | Unknown signing outcomes cannot re-sign or adopt replacements |
| NSA-014 | Completed recovery returns exact retained original evidence |
| NSA-015 | Missing protected state cannot adopt a new SDK identity |
| NSA-016 | Same-operation concurrency and retries preserve one original |
| NSA-017 | Cancellation and errors refuse without private disclosure |
| NSA-018 | Local custody does not attest a remote device's protection |
| NSA-019 | V2 preserves complete exact original descriptor facts |
| NSA-020 | All seven original IDs are pairwise distinct |
| NSA-021 | The complete V2 descriptor has a 16 KiB byte bound |
| NSA-022 | AppId uses exact nonblank UTF-8 within 255 bytes |
| NSA-023 | PeerId requires canonical authenticated v2 Base32 text |
| NSA-024 | Official fingerprint/QR syntax and exact fingerprint equality |
| NSA-025 | Invalid framing or encoding cannot normalize to the original |
| NSA-026 | Mutating returned buffers cannot alter retained descriptor state |
| NSA-027 | Syntactically valid SDK facts must match the actual Kit |
| NSA-028 | V2 is additive to unchanged V1 and precedes fresh head approval |

## Normative sources

| Reference | Source section |
| --- | --- |
| A-KEY | [Association contract: Two distinct identities](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md#two-distinct-identities), lines 10–18 |
| A-CTX | [Association contract: Complete original context](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md#complete-original-context), lines 22–33 |
| A-REC | [Association contract: Persistence and recovery](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md#persistence-and-recovery), lines 37–53 |
| A-LIVE | [Association contract: Current authority and exact physical lifetime](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md#current-authority-and-exact-physical-lifetime), lines 57–65 |
| A-V2-FACTS | [Association contract: Additive V2 descriptor profile](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md#additive-v2-descriptor-profile), lines 69–75 |
| A-V2-SYNTAX | [Association contract: Additive V2 descriptor profile](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md#additive-v2-descriptor-profile), lines 77–91 |
| A-V2-USE | [Association contract: Additive V2 descriptor profile](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md#additive-v2-descriptor-profile), lines 93–98 |
| A-GAP | [Association contract: Boundaries requiring a separate concrete profile](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md#boundaries-requiring-a-separate-concrete-profile), lines 102–111 |
| P-BIND | [Physical-session contract: Observable requirements](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md#observable-requirements), lines 12–25 |
| P-RET | [Physical-session contract: Observable requirements](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md#observable-requirements), lines 26–33 |
| P-BOUND | [Physical-session contract: Evidence boundary](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md#evidence-boundary), lines 41–45 |
| I-BIND | [Identity contract: Required behavior](../../contracts/LOCAL-RPC-IDENTITY-v1.md#required-behavior), lines 12–36 |
| I-BOUND | [Identity contract: Verification boundary](../../contracts/LOCAL-RPC-IDENTITY-v1.md#verification-boundary), lines 40–46 |
| O-ID | [Original architecture §5: Device connection and employee identity](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md#5-device-connection-and-employee-identity), lines 156–168 |
| O-HIST | [Original blueprint §10: Versioning, migrations and compatibility](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md#10-versioning-migrations-and-compatibility), lines 389–393 |
| O-LAN | [Original technology guide §8: P2pKit and typed transport integration](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md#8-p2pkit-and-typed-transport-integration), lines 163–176 |
| O-SEC | [Original quality plan §9: Authentication, tenancy and transport security](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md#9-authentication-tenancy-and-transport-security), Q-SEC-01…10, lines 183–198 |
| O-PROFILE | [Original quality plan §4: Fixtures, platform roles and execution profiles](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md#4-fixtures-platform-roles-and-execution-profiles), lines 66–108 |
| O-LAYER | [Original quality plan §3: Test pyramid and harness contracts](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md#3-test-pyramid-and-harness-contracts), lines 46–60 |
| O-SCENARIO | [Original acceptance scenario register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01…03, REL-03/08/09, CFG-05/06 and UX-06 |
| O-DEVICE | [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), lines 6–26 |

The assigned RPC contracts identify original F13 as their scope. This design maps
that requirement together with the named original security gates and supporting
business scenarios; it does not claim complete coverage of any business scenario.

The older `0.8.0-rc8` pin in the identity contract is historical. Use a suitable
matching official core/LAN/RPC release; matching official rc10 is an authorized
candidate. A POS-maintained SDK fork or unscoped substitute does not qualify.

## Layers and execution boundary

- L1 controlled identity/context fixtures may exercise semantic matching and
  refusal, with their result explicitly limited to that seam.
- V2 syntax and returned-buffer cases require the actual public descriptor
  decoding/encoding boundary. They establish DATA behavior only; no source or
  runtime inspection has been performed for this specification.
- L2 recovery cases require the real protected native retention/persistence path.
- L3 integration requires the genuine native signing/admission path, matching
  official SDK authenticated callbacks, and current Master authority/history.
  An in-memory peer/admission repository cannot supply this evidence.
- Installed Windows, macOS, Android, iPhone and iPad client/master roles retain
  their separate platform qualification. Minimum OS/CPU and concrete native
  providers are unresolved here and must be recorded before those runs. A JVM or
  simulator result does not establish native device custody or physical acceptance.

Central work remains held. Required non-device production integration belongs to
#59, deferred installed-device execution to #63 and owner acceptance to #61. No
case in this directory has been executed.

## Unresolved concrete-profile rules

The V2 profile specifies the purpose/domain, original fact set, 16,384-byte
descriptor limit, 255-byte exact nonblank AppId, canonical authenticated v2
PeerId, `p2f1-` fingerprint and `p2pkit:v2:` QR grammar. The fixtures include
explicit syntactic vectors. The complete serialized descriptor layout/framing and
descriptor digest algorithm/value remain unspecified; those whole-byte fixtures
remain unbound here.

A-GAP leaves the cryptographic proof envelope, protected retention layout, numeric
expiry and unknown-outcome status API unspecified. Also unspecified are the exact
public shape of complete requested native admission, head-approval coverage and
admission/history joins. These must be supplied by a compatible, independently
specified concrete profile; this design does not invent them.

The semantic rules below are specified, including refusal for known stale evidence,
preservation of an existing expiry, and retention of an unknown signing outcome.
Unspecified serialized bytes, expiry-edge durations, status codes and concrete crash
locations remain unbound. Freeze the compatible concrete fixtures and their
expected results separately before execution. Preserve this version if a
clarification requires a revised specification.
