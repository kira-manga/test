# Company activity publication — independent cases v1

Design version: `company-activity-publication-v1-design-1`. All cases are **NOT RUN**.
This specification covers the publication prerequisite of #14/#28/#51. It does
not establish branch activation, operational source proof, kitchen support, order
lineage, employee authority or local-product acceptance.

## Requirement references and outcome vocabulary

- **CAP**: `qa/pos/contracts/company-activity-publication.md`, “Required observable
  behavior”, “Additive v1 public wire contract” and “Next integration boundaries”.
- **ARCH**: original `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §3.1 (company/activity
  ownership), §§5–7 (device/employee/session/permission separation).
- **BLUE**: original `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §1 (administration and
  branch identities), §2.1 (UUID/revision/content scalars), §2.2 (trusted tenant
  relationships), §3 (protected storage), §4.1 (CompanyPosProfile and publication
  versus activation), §10 (versioning and original signed/hashed evidence).
  CompanyPosProfile is in **§4.1**, not the transport-envelope §5.1.
- **QUALITY**: original `POS_TEST_AND_QUALITY_PLAN.md` §§2–5 (invariants, layers,
  synthetic fixtures, profiles, assertion matrix), §7 (Q-DB gates), §9 (Q-SEC),
  §10 (Q-RES), §14 (OS/packaging/physical matrix), §15 (independent review).
- **SCENARIOS**: original `POS_ACCEPTANCE_SCENARIOS.md`: TAX-07; OWN-01/02;
  CFG-02/03/04/05/08; REL-04/07/08/09/10; KIT-01/02; UX-03/06/07.
  These are supporting trace references, **not full scenario coverage claims**.
- **OWNER**: `qa/pos/requirements/OWNER-DIRECTIVE.md`, independent design,
  actual production-path integration, central hold and honest execution status.
- **FOOD**: `qa/pos/requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md`: authorized,
  clearly blocked unpaid FOOD drafts/Add are allowed when kitchen sending is
  unavailable; no issue/payment; Send requires applicable kitchen support.

“Refuse” means no accepted typed publication/envelope or authenticated native
result. “Unavailable” means no native preparation/signing/recovery success through
an alternative authority. These are required observable categories, not invented
error-code spellings. Grammar-only decoding may produce a syntax-valid structure;
it must never imply trusted authentication.

Every native/runtime case inspects independent committed read views and exact
retained bytes. Publication/security audit state may change through the genuine
lifecycle; **business effects are always checked separately**. A codec case cannot
prove the absence of database/RPC/business effects.

## Frozen inputs and independent numeric expectations

`fixtures.json` contains literal ordered compact JSON and exact domain-content
strings for the codec cases. Actual LF is one `0a` byte. The domain prefix is
35 bytes. Every UUID string is 36 ASCII bytes. Revision maximum is
`9223372036854775807` (19 digits); `9007199254740993` must remain exact.

All valid activity subsets form **16** canonical classes. Enumerating distinct
insertion orders gives **65** inputs: 1 empty + 4 singletons + 12 pairs +
24 triples + 24 four-element orders. The encoder must map each input to its
fixture's literal bytes; the decoder accepts only the declared canonical order.

| Golden | Definition bytes | Domain-content bytes | Syntax-only envelope bytes |
| --- | ---: | ---: | ---: |
| G-EMPTY | 257 | 292 | 472 |
| G-CLOTHING | 267 | 302 | 482 |
| G-FOOD | 276 | 311 | 491 |
| G-ALL | 301 | 336 | 516 |
| G-MAX | 319 | 354 | 534 |

The largest valid v1 record is therefore **354 content bytes / 534 envelope
bytes**, below the independent **49,152-byte** caps. A valid v1 record at the cap
cannot be constructed from these field contracts. Boundary fixtures at 49,151
and 49,152 deliberately contain trailing bytes and must refuse as noncanonical;
49,153 must refuse for size before parsing. Do not mislabel an invalid padded
record as a positive size-boundary fixture.

The 128 zero-character signature in codec fixtures is **syntax only**. Genuine
native tests require actual original-owner qualification, its public key identity
and endorsement, and independent Ed25519 verification of the frozen content.
Generated native identities bind symbols in a separately frozen fixture manifest;
they do not replace or weaken the fixed codec vectors.

## Codec and contract cases

### CAP-001 — Canonical representation of every supported set

- Layer: L1 codec/contract; JVM and applicable shared/native test targets.
- Sources: CAP v1/unique set; ARCH §3.1; BLUE §2.1, §4.1; TAX-07;
  Q-SEC-07. Fixture: all S-00…S-15 vectors and 65 insertion orders.
- Actions: encode each typed set with explicit O1/C1/P1/F1/revision 0; compare
  against its independently supplied literal content; decode that literal.
- Expected: exactly 16 byte representations, lexical order CAFE, CLOTHING,
  RESTAURANT, SUPERMARKET; same scope/IDs/revision/activities after decode.
  Each of the 65 encodings equals its corresponding golden, including empty.
  No unit outcome constitutes native authentication or company enablement.

### CAP-002 — Explicit empty and company separation

- Layer: L1 bound-decoding; L2/L3 native confirmation in CAP-017/CAP-024.
- Sources: CAP explicit empty/no inheritance; ARCH §3.1; BLUE §2.2/§4.1;
  TAX-07, Q-SEC-06/09. Fixtures: G-EMPTY, G-CLOTHING, G-FOOD.
- Actions: decode O1/C1 empty and O1/C2 CAFE+RESTAURANT independently; request
  bound C1 results with a valid C2 publication; omit C1 activities separately.
- Expected: C1 empty is exactly zero enabled company activities in the decoded
  profile; C2 remains exactly its own two activities. C2 is never a C1 fallback.
  Omitted activities refuses; it is not converted to empty, inherited activities
  or an all-enabled profile. Unbound grammar may decode a valid C2 record; bound
  review for C1 must refuse it.

### CAP-003 — Unknown, duplicate and malformed activities

- Layer: L1 raw-byte decoding and representable typed input validation.
- Sources: CAP exact identities/uniqueness/no repair; BLUE §2.1; Q-SEC-07.
- Inputs: all invalid activity values/types/duplicate arrays in fixtures.
- Expected: every raw duplicate, unknown enum, whitespace/case variant, null,
  number, object and scalar instead of array refuses. Duplicate lists must not
  be accepted through silently deduplicating raw-wire input. Existing valid
  vectors still decode unchanged; no partial subset is returned on failure.

### CAP-004 — Required fields, duplicate keys and extra fields

- Layer: L1; native rejected-input confirmation CAP-017.
- Sources: CAP no defaults/extra fields/canonical grammar; BLUE §2.2;
  CFG-08, Q-SEC-07.
- Inputs/actions: omit, null and change the JSON type of every required
  definition/company/envelope path. Duplicate each required key with equal and
  different values. Add the listed unknown keys at all three containers.
- Expected: refuse every mutation. No scope/profile/publication/revision/key
  identity inferred from a caller, active screen, previous record or fixture.
  Explicit revision 0 and explicit [] remain valid and distinguishable from omission.

### CAP-005 — UUID and revision exactness

- Layer: L1; all platforms/targets with a production codec.
- Sources: CAP UUID/decimal-string contract; BLUE §2.1; Q-SEC-07.
- Inputs: invalid UUID strings/types at organization, company, publication,
  profile and signing-key paths; valid/invalid revisions listed in fixtures.
- Expected: lowercase UUID strings parse exactly; format/case/length/whitespace
  mutations refuse. Revision strings 0, 1, 9007199254740993 and
  9223372036854775807 remain identical, with no floating-point rounding.
  Numeric JSON revision, sign, leading zero, decimal/exponent, whitespace and
  9223372036854775808 refuse. No assumption about nil/non-v4 UUID business policy
  is made beyond the declared canonical UUID grammar.

### CAP-006 — Canonical definition bytes and exact prefix

- Layer: L1; definition and domain-content decoders.
- Sources: CAP ordered compact JSON/domain/LF; BLUE §2.1/§10; Q-SEC-07.
- Actions: use each noncanonical-definition recipe on a valid literal;
  independently alter the prefix/LF and try reversed activity array order.
- Expected: refuse wrong key order, nested key order, whitespace, equivalent
  ASCII escapes, BOM, suffix LF/NUL/second object and wrong/missing/doubled LF.
  Equivalent semantic inputs encode to the golden; equivalent **noncanonical
  wire bytes refuse**. Domain content is exactly prefix+definition, while the
  envelope embeds only the definition object.

### CAP-007 — Strict strings and raw UTF-8

- Layer: L1 raw-byte decoding; native ingestion confirmation CAP-017.
- Sources: CAP strict strings/UTF-8; BLUE §2.1; Q-SEC-07.
- Inputs: 80, c080, e282, e228a1, eda080 and f4908080 hex byte sequences at
  identity/enum positions; unpaired surrogate/control/NUL string variants.
- Expected: refuse stray continuation, overlong encoding, truncated sequence,
  bad continuation, encoded surrogate and code point above U+10FFFF. No
  replacement U+FFFD, byte skipping, normalization or whitespace/case repair.
  Feed raw bytes directly; a repairing test pre-decoder invalidates this case.
  A valid UTF-8 string still must satisfy the separate UUID/enum grammar.

### CAP-008 — Independent content and envelope size caps

- Layer: L1 cap/decoder contract; L3 exposed native boundary, N4/N5.
- Sources: CAP 49,152-byte independent caps/before parsing; Q-SEC-07.
- Inputs: G-MAX; all seven size recipes in fixtures, including the 50,436-byte
  envelope with overlong key identity. Content and envelope counts are independent.
- Expected: G-MAX content 354 and syntax envelope 534 pass their grammar layers.
  49,151/49,152 padded content/envelopes refuse noncanonical bytes, never succeed.
  Each 49,153-byte vector and the 50,436-byte envelope refuses at the size guard
  before parser/native approval/signature work. Verify this through an approved
  boundary observation, not only a generic rejection of already invalid bytes.
  No unbounded allocation/read or business effects; runtime proof is separate.
  A direct guard observation unavailable to the harness remains an explicit gap.

### CAP-009 — Typed review/output binds the whole expected record

- Layer: L1 context-aware decoder; L3 actual native output CAP-017.
- Sources: CAP exact review/output binding; ARCH §3.1; BLUE §2.2; TAX-07,
  Q-SEC-05/09.
- Actions: bind review to G-CLOTHING scope/publication/profile/domain/content,
  then alter one listed context field at a time. Re-encode the altered definition
  canonically so rejection cannot rely solely on malformed syntax.
- Expected: wrong organization, company, publication, profile, domain, revision
  or activity content refuses the original review binding. Matching canonical
  content decodes to its exact fields. Correct signature syntax or a matching
  outer company alone does not satisfy a mismatched inner record.

### CAP-010 — Domain separation in both directions

- Layer: L1 typed codec binding; L3 genuine native proof in CAP-017.
- Sources: CAP distinct activity domain/old formats; BLUE §2.1/§10;
  TAX-07, Q-SEC-09.
- Inputs: all domain confusions in fixtures, using independently frozen valid
  legacy SKU/recipe/founding/installation examples.
- Expected: activity under SKU/recipe and SKU/recipe under activity refuse.
  Founding/installation are never reinterpreted as activity publications.
  Their existing valid decoder/domain combinations remain unchanged.
  Repeat with valid, separately authenticated signatures from the wrong domain;
  malformed-signature rejection alone is insufficient domain-separation evidence.

### CAP-011 — Canonical signed-envelope syntax is not authentication

- Layer: L1 envelope grammar and authentication classification.
- Sources: CAP envelope keys/UUID/128 lowercase hex/no syntax authority;
  Q-SEC-07/10.
- Actions: parse fixed syntax-only envelopes; mutate key order, definition,
  key identity, missing/duplicate/extra keys, whitespace/BOM/trailing bytes and
  each signature-syntax recipe.
- Expected: matching syntax-only vectors may decode as data and re-encode to
  their literal envelope bytes, with no trusted-authenticated result or grant.
  All syntax mutations refuse. A 128-character lowercase-hex string cannot
  itself establish a trusted signer. A combined verifying boundary must reject
  a known invalid signature even when its envelope is fully canonical.

### CAP-012 — Ed25519 authenticity and key/content tampering

- Layer: L1 independent cryptographic binding plus L3 real native enforcement.
- Sources: CAP Ed25519/exact content/original native endorsement;
  BLUE §1/§2.1; Q-SEC-09/10.
- Fixture: genuine K1 public verification material and native-signed content,
  frozen separately before execution; no private key in design/evidence.
- Actions: independently verify the correct signature over exact prefix+JSON;
  try definition-only message, changed canonical scope/profile/revision/set,
  valid hex signature-bit mutation, unknown K2 identity and a caller root.
- Expected: the correct original-owner signature verifies over exactly the
  frozen content. Every altered message/key/signature fails trusted binding;
  a self-created valid key/signature is not the original native authority.
  Recovery/output authentication checks endorsement/key identity as well as
  Ed25519 validity. A primitive unit pass does not prove native enforcement.

### CAP-013 — Existing codec formats retain exact bytes and meaning

- Layer: L1 compatibility; durable/native follow-up CAP-022.
- Sources: CAP unchanged SKU/recipe/founding/installation/retained formats;
  BLUE §10; REL-08, Q-DB-02/08, Q-RES-13.
- Fixture: disposable synthetic legacy vectors frozen with their existing
  domain, exact bytes, decoded meaning, identity and public verification proof
  **before** the activity-feature run; no archived protected artifacts.
- Expected: existing decoder/encoder and activity-domain addition leave every
  valid old record's meaning and bytes exact. No re-prefixing, schema/default
  upgrade, key reordering or changed signing message. Invalid activity records
  are never “repaired” through a legacy fallback. Missing old-format fixture
  binding remains unverified, rather than invented legacy test history.

## Native, persistence, recovery and operational-boundary cases

### CAP-014 — Actual original owner lifecycle

- Layer: L3 genuine native owner plus L2 durable storage; L4 native company UI.
  Platforms: each supported native-owner platform; N0, qualified local N1/N2.
- Sources: CAP prepare/review/separate head authentication/sign/retain/recover;
  BLUE §1/§3; CFG-03/04, Q-SEC-10, OWNER.
- Fixture/actions: genuine original O1/C1 owner; prepare/review the independently
  frozen C1 content; separately authenticate H1; sign; retain; recover by exact
  publication identity through the existing native lifecycle.
- Expected: displayed/reviewed company, P1/F1/revision/activities equal frozen
  values. Signature verifies independently over exact activity content, key
  identity is the actual original native key, endorsement remains original.
  Fresh durable read/recovery returns the identical bytes and identity.
  No employee account/grant, new root, branch release, order/stock/payment or
  kitchen capability results. A helper-created key is not this case.

### CAP-015 — No alternate company authority

- Layer: L3 protected native calls and L4 direct/UI routes; N0/N7.
- Sources: CAP no caller root/employee grant/reusable approval; ARCH §§5–7;
  BLUE §1; OWN-01, CFG-03/04/08, Q-SEC-01/05/09.
- Actors: no head login, E1, branch manager, admitted-only device, H2 for C2,
  unrelated-organization head; caller-supplied “approved”/“verified” values or
  roots on any exposed boundary that accepts such inputs.
- Expected: none prepares/signs a trusted C1 publication without the genuine
  current C1 owner/head lifecycle. Organization membership, employee grants,
  paired devices, manager approval and cached UI state do not create authority.
  Refusals preserve original retained records and all business baseline values.
  A nonexistent public alternate-authority input is recorded as inapplicable,
  never invented as a successful test of an imaginary API.

### CAP-016 — Review, approval, cancellation and current authority

- Layer: L3/L4 native lifecycle; N4/N5/N7.
- Sources: CAP separately authenticated review/no reusable approval;
  ARCH §7; CFG-02/03, Q-SEC-05/06, Q-RES-02.
- Actions: review C1/P1/F1 content, then change scope/publication/profile/
  revision/set, cancel head authentication, present an earlier approval,
  switch head account or revoke current preparation/signing authority before
  the protected action. Repeat with duplicate taps/lost response.
- Expected: no fresh trusted signature for changed/unreviewed content or absent
  current head authentication. Approval for one content/company never authorizes
  another publication. Cancellation produces no falsely retained success.
  A durable original result remains exact; retries recover that result through
  the permitted existing route and do not relabel actors or repeat business work.
  Original-result disclosure after revocation is an unresolved separate policy.

### CAP-017 — Native scope/domain/key/output tamper matrix

- Layer: L3 actual native preparation, review and recovered-output decoding;
  N4/N7. Repeats CAP-002/004/007/009/010/012 at a genuine boundary.
- Sources: CAP exact company/publication/profile/domain/content/key binding;
  ARCH §3.1; BLUE §2.2; TAX-07, Q-SEC-07/09.
- Actions: deliver canonical-but-wrong tenant/IDs/content, valid wrong-company
  or wrong-domain signatures, changed key identity, malformed UTF-8, and
  mismatched native output against a reviewed expected content.
- Expected: every mismatch refuses trusted C1 output; syntax-valid other-company
  data remains other-company data. No wrong record enters C1 retained storage,
  C1 review output, caches or activated branch configuration. Original retained
  evidence and business baseline remain exact. Scope checks are exercised
  directly, rather than inferred from hidden/disabled UI controls.

### CAP-018 — Missing native support stays unavailable

- Layer: L3/L4 each Windows/macOS/Android/iPhone/iPad profile; N1/N2/N5.
- Sources: CAP missing support/unavailable; BLUE §1; QUALITY §14; OWNER.
- Actions: use unsupported/missing native owner/key/authentication/retention
  capability or genuinely unavailable service; try prepare/sign/recover.
- Expected: truthful unavailable state, with no generated helper root,
  accepting signature/approval source, mock administrator or alternate branch
  operational writer. Pure codec functionality may remain available as data
  processing but cannot satisfy native authority. Required positive native
  behavior on an unavailable platform remains a verification/development gap.

### CAP-019 — Exact durable retention, restart and recovery

- Layer: L2 production native persistence/driver plus L3 recovery; N5,
  supported qualified local N1/N2; REL-04/09.
- Sources: CAP exact retain/recover; BLUE §3/§10; Q-DB-02/04/09,
  Q-RES-02/08/09/10.
- Actions: retain P1, close all connections, terminate/restart the process;
  read from a fresh connection and recover through the genuine owner path.
  Repeat supported encrypted recovery/backup restoration with its actual
  prerequisites and fresh authentication.
- Expected: exact domain bytes, envelope bytes, company/P1/F1/revision/set,
  original key/endorsement and historical attribution survive. No re-signing
  or rewriting the recovered publication into a new format. No bearer-token
  resurrection or raw device-key cloning. No independent usable recovery copy
  is reported honestly; it is not a passed restore.

### CAP-020 — Interrupted retention, unknown response and duplicate identities

- Layer: L2/L3 native persistence faults; N4/N5.
- Sources: CAP retained exact identity/content; BLUE §10; REL-04/10;
  Q-DB-03/06, Q-RES-02.
- Actions: inject failure before retention, during writes, after durable
  retention/before response and during recovery. Reopen/query the original
  identity; repeat identical requests and race same identity/different content.
- Expected: old valid records remain usable; new retained publication is either
  absent or the complete exact record, never a truncated accepted record.
  No falsely durable success. Uncertain client result remains explicit until
  original recovery resolves it; no overwriting an original retained identity
  with different content. Preserve legitimate already committed results.
  Exact duplicate-return/conflict vocabulary follows the existing lifecycle
  and must be bound before execution; no new revision-ordering policy is assumed.

### CAP-021 — Tampered recovery and wrong authority

- Layer: L2/L3 genuine recovery with disposable synthetic copies; N5.
- Sources: CAP original native authority/exact recovery; BLUE §3/§10;
  REL-09, Q-DB-10, Q-RES-08/10.
- Actions: corrupt/truncate retained content/envelope, change scope/key/
  signature/domain or recover a C2 copy as C1; use unavailable/wrong verification
  material. Preserve an independent known-good copy.
- Expected: corrupted or mismatched material refuses trusted recovery; no
  accepting default/root and no partial overwrite of the old usable C1 state.
  A syntax-valid forged envelope remains unauthenticated. Original checkpoint
  coverage is reported, with no fabricated successful or zero-loss recovery.
  Business baseline is unchanged.

### CAP-022 — Native/durable coexistence with legacy records

- Layer: L2/L3 real retention/recovery, supported upgrade path; N5.
- Sources: CAP old bytes/meanings; BLUE §10; REL-08/09,
  Q-DB-01/02/08, Q-RES-13.
- Actions: retain frozen synthetic SKU/recipe and founding/installation evidence
  before adding activity publication; add P1; restart and recover each type
  using its original public lifecycle. Test a supported synthetic schema upgrade.
- Expected: each preexisting record keeps exact bytes, domain, meaning, key
  endorsement and identity; new activity remains distinct. No destructive reset,
  old-reader fallback that reinterprets activity, or historical rewrite.
  There is no claimed historical production migration fixture if none exists.

### CAP-023 — Native account and OS lifecycle

- Layer: L3/L4; physical L6 separately on actual Windows/macOS/Android/
  iPhone/iPad devices. N5, relevant N1/N2.
- Sources: CAP genuine current lifecycle; BLUE §1/§3; OWN-02, REL-07,
  UX-06/07; Q-SEC-03/04/06, Q-RES-10; QUALITY §14.
- Actions: logout/switch head or employee context after preparation/review/
  retention; mobile background/lock/termination and desktop process/service
  close/restart. Reopen and freshly authenticate an authorized owner.
- Expected: no stale callback/approval signs new content, no cross-account
  protected content leak or inherited cashier authority. Original retained
  evidence/actors survive and authorized recovery is exact. Availability follows
  actual platform lifecycle; a terminated process is not shown as available.
  Simulator/JVM results do not replace physical native evidence.

### CAP-024 — Publication never causes operational activation or business effects

- Layer: L2/L3 authoritative Master/persistence read views, L4 observable state;
  N0/N1/N2/N4/N5/N7.
- Sources: CAP no activation/order/stock/payment/kitchen/grant; BLUE §4.1;
  ARCH §3.1/§7; TAX-07, CFG-05, Q-SEC-06, QUALITY §2.
- Fixture: exact frozen business baseline in fixtures, plus unchanged company/
  branch grants, branch applied-release and active-master assignment.
- Actions: prepare, review, authenticate, sign, decode, retain, recover, retry
  and reject each publication; publish C1 RESTAURANT and explicit empty separately.
- Expected deltas attributable to publication: orders 0, tasks 0, paid minor 0,
  cash postings 0, bread 0, meat grams 0, reservations 0, stock issues 0,
  grants 0, branch applied-release changes 0, master assignment changes 0.
  Initial bread remains 10 and meat 1,500 g. Kitchen support remains unavailable;
  neither signed RESTAURANT nor [] supplies branch activation or sale authority.
  Read actual committed state, not only return values/mock call counters.

### CAP-025 — Required FOOD workflow boundary is separate evidence

- Layer: future L4/L3/L2 production application+Master workflow, separately
  frozen/executed; N1/N2/N7. **Not satisfied by publication-unit/native tests.**
- Sources: FOOD; CAP next boundaries; ARCH §7; BLUE §4.1; KIT-01/02;
  OWNER actual workflow requirement.
- Preconditions/actions: genuine current company activity and independently
  activated branch/source proof; valid employee/session/device. With kitchen
  sending support unavailable, save a clearly blocked unpaid FOOD draft and
  Add valid items. Try Send; separately remove company/branch or employee authority.
- Expected: authorized blocked draft/Add persist as clearly unpaid/blocked,
  with no stock issue or payment attributable to those operations. Send refuses
  while applicable kitchen support is absent. Missing company/branch/employee/
  session/device/source authority still refuses protected work; a signed
  publication alone never supplies those prerequisites.
  When an independently authorized kitchen implementation is supported,
  its own frozen full workflow must prove issue/task/payment guards; this design
  neither implements nor credits that downstream acceptance.
  Existing-check draining and broader payment/original-result policies are not invented.

### CAP-026 — Activity subset preserves the broader profile

- Layer: L1 subset wire strictness; future L2/L4 broader-profile integration.
- Sources: CAP additive-subset statement; BLUE §4.1 CompanyPosProfile;
  ARCH §3.1; TAX-07.
- Fixture/actions: company profile retains EGP, locale defaults, tax identity
  reference and active policy release, then prepares/retains activity subset.
  Try adding those broader fields to the activity-v1 definition as extra keys.
- Expected: extra v1 wire fields refuse; publishing the subset does not delete,
  reset or claim implementation of the broader profile requirements. Existing
  frozen full-profile values are unchanged. A successful activity codec cannot
  close missing currency/locale/tax/policy/profile integration requirements.

### CAP-027 — Constructed content survives caller collection changes

- Layer: L1 public publication/envelope construction and decoding; L3 genuine
  native review/signing confirmation, N4. No particular collection implementation
  or mutation-exception type is prescribed.
- Sources: CAP constructed-content/equality/hash stability; CAP canonical/bound
  native review; BLUE §2.1/§10; CFG-02, Q-SEC-05.
- Fixtures: M-CLOTHING, M-EMPTY and M-ALL in fixtures, each starting from its
  literal golden. Construct a publication, signed-envelope data and native
  review as applicable from a caller-owned activity collection.
- Actions: freeze each record's fields, literal expected canonical bytes,
  equality comparisons against original frozen comparison values, hash value
  and hash-map/set lookup result. Change the original caller collection; then
  attempt clear/add/remove on activity collections returned from publication,
  envelope definition and native review. Use a fresh record for each variant.
- Expected: constructed scope/P1/F1/revision/activity set, domain-content bytes,
  envelope bytes, equality results and hash value remain exactly unchanged.
  Lookup using the original constructed key still succeeds. A returned mutation
  may refuse or affect only the caller's detached value; it must not alter the
  constructed record or related review/envelope. Hash integers are not guessed.
  All bytes still equal G-CLOTHING/G-EMPTY/G-ALL, respectively.
  Genuine signing after attempted collection changes authenticates exactly the
  originally reviewed bytes, never caller-added activities. Signing/storage/
  branch/business effects remain governed by CAP-014/CAP-024; an L1 stability
  pass does not establish native review or current authority.

## Execution requirements and unresolved decisions

Freeze this version, literal codec fixtures, native/legacy fixture bindings and
expected read snapshots before execution. Executors may bind production public
adapters/paths; they may not alter expected bytes, weaken refusals or count
unavailable/blocked/unrun/central-deferred checks as passing. Record tested
revision, platform/driver/role, network/fault profile, actual observations and
evidence separately. Use production persistence and actual native security paths;
only primitive/grammar assertions belong at L1.

Unresolved boundaries:

1. Publication revision ordering/conflict policy beyond bounded syntax, and
   lifecycle-specific status/retry vocabulary. Preserve immutable identity/content;
   do not invent latest-revision branch activation.
2. Activity disable/branch restriction/draining of existing checks.
3. Nonmonetary original-result disclosure after permission revocation.
4. Existing native lifecycle recovery prerequisites/platform support and exact
   legacy-format fixture bindings; these need public fixture manifests.
5. Nil/non-v4 canonical UUID business validity is not explicitly decided.

Where actual company-head authentication requires held central infrastructure,
mark that variant **CENTRAL DEFERRED**. Do not create a fake central owner or
waive original authority checks. Platform/device tests remain **UNVERIFIED**
until actually run. None of these bounded cases establishes whole local-system
or owner acceptance.
