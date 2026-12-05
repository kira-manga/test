# Optional supplier directory reference — frozen V2 cases

**Version 1.0.0 · 6 November 2026 · FROZEN before execution · NOT RUN.**
Case-version identity: `SUPPLIER-REFERENCE-V2-CASES-1.0.0`.
[fixtures.json](fixtures.json) supplies exact synthetic values, semantic inputs and
case IDs. It is not an invented wire/storage grammar. No application, native,
RPC, device or owner test has run; tested revision/evidence are unassigned.

## Sources and bounded scope

- **R2-V/W/A/R/B:** [supplier reference V2](../../contracts/LOCAL-SUPPLIER-REFERENCE-V2.md),
  “Reference value”, “Write and compatibility behavior”, “Master authority and effects”,
  “RPC and shared application”, “Verification boundary”.
- **S1-S/A/D/C:** [existing supplier workflow](../../contracts/local-supplier-rpc-workflow-v1.md),
  “Scope and availability”, “Identity and current authority”, “Data and persistence”,
  “Compatibility and verification”. Its complete obligations remain unchanged.
- **D2/D4/D5/D10:** [original domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
  §§2.1–2.3, 4.8, 5.2–5.4, 10. **C1/C2/C8:** [original company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md),
  §§1, 2, 8. Scenario/gate IDs refer to the [original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md)
  and [quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md).
- [Owner independent verification](../../requirements/OWNER-DIRECTIVE.md) and
  [separate device campaign](../../requirements/OWNER-DEVICE-VERIFICATION.md) apply.

This addition tests one optional supplier **directory** reference, not invoice/item
references, tax/contact fields, purchasing/payment execution, uniqueness or central
publication. No new uniqueness rule is inferred. Broader original supplier scenarios
and all 141 business scenarios remain required; these cases do not complete them.

## Common fixture, binding and invariant

Use independent synthetic resets and actual production supplier creation/update,
current local employee grants, original retained Master/Client and exact physical
admission. `LEGACY` is a genuine V1 supplier with no recorded reference. `CURRENT`
is a genuine V2 supplier with `LITERAL`; its ID/names/active state are separate facts.
Bind generated IDs, actual storage/aggregate revisions, original time, result and
native producer identities through their existing public owners. Never manufacture
history, force counter values or substitute an in-memory intent owner.

A present reference is **1–256 UTF-16 code units**, valid surrogate pairing, with
original string = normalized key and marker `EXACT_V1`. Preserve zeros, case,
spaces and Unicode exactly. A non-null zero-length reference is invalid; an empty
**editor** produces explicit null. A nonempty space remains a recorded literal.
No name-only control-character restriction is copied to this reference.

Record fresh authorized directory/result/history and stock/payable/cash observations
before and after. Successful edits change only one logical supplier mutation and
its ordinary original result/audit/outbox; no stock, invoice, payable, payment or
cash movement is created. Rejected/stale/unauthorized attempts cause **zero supplier
or stock/payable/cash effects**. Retries never duplicate the original mutation or
its documentary identities. Authorized security/refusal diagnostics may append;
this is not permission to change original actors/results or earlier records.

**Required non-device integration:** actual production services/storage/current
Master authorization, fresh durable readback, protected same-device path **and**
genuine admitted `SUPPLIERS` RPC on the retained physical attachment. L2/L3/L5 use
real native custody/lifetime/intent owners; controlled ports, codec tests and UI
models are supporting only. N1/N2 local-LAN/WAN-absent profiles are primary;
N3 disconnect, N4 duplicate/lost reply/races and N5 storage faults apply below.
No stand-in central service is permitted. Missing production/native composition is
development work, not deferred device execution.

## Cases

### SREF2-001 — absence, exact literals and UTF-16 limits

**Layers:** supporting L1 codec/value; required L2/L3. **Sources:** R2-V/W, S1-D/C,
D2; UX-01 (bounded setup), Q-DB-02, Q-UX-01/02. **Variants:** N1/N2, both paths.

Independently create V2 with explicit null and with every `valid_values` vector.
Null means not recorded, never a value synthesized from ID/names. Each present
value's current detail, durable record and original V2 result equal its exact
original/key/marker oracle. Test one space, leading/trailing zeros/case/spacing,
Arabic/Latin/emoji, distinct NFC/NFD strings, 256 BMP/ASCII units, 128 valid pairs
and a pair ending at unit256. Do not count scalar values instead of UTF-16 units.

Each `invalid_values` vector refuses before any supplier effect: present-empty,
257 units and unpaired/reversed surrogates. No truncation, replacement character,
implicit normalization or accepting null. Malformed units are expressed through
an existing strict value/codec/admitted input boundary, not imaginary device typing.
With valid 160-BMP-character names per language and `ESCAPE256`, retain all literal
escaping through measured finite outer encoding; an insufficient installed profile
is a qualification gap, not a smaller reference limit or complete empty success.

### SREF2-002 — full-state set, names-only preserve, replace and explicit clear

**Layers:** supporting L1 form/state; required L2/L3. **Sources:** R2-V/W/A/R,
S1-D, D5; CFG-03, Q-DB-02/03, Q-UX-01/02. **Variants:** N1/N2.

At `LEGACY`'s actual current CAS revision, V2 full-state edit sets `LITERAL`, keeping
ID/names/active. Reopen the V2 edit form: it preloads the actual exact value. Change
only names/active to fixture `edited_names`/false and submit that preloaded value:
reference stays `LITERAL`, not null. A separate fresh full-state edit replaces it
with `MIXED`; its original result contains `MIXED`. Submit explicit null to clear:
current reference is not recorded, other submitted full-state facts remain exact.

An empty editor maps to explicit V2 null; one space maps to present `SPACE`.
Every accepted step uses a new operation and actual expected storage revision.
No V2 omitted-field behavior is invented; all these edits specify value or null.
Earlier original results retain the reference/names/active from their own cut.

### SREF2-003 — V1 bytes and omission are not V2 clear

**Layers:** supporting L1 strict grammar; required L2/L3/L5. **Sources:** R2-W,
S1-D/C, D5/D10; REL-04, Q-DB-02/03, Q-RES-02/09. **Variants:** N1/N2/N4.

Before the compatible reference transition, freeze genuinely retained original V1
canonical business request/result bytes and immutable supplier/operation originals,
plus the unchanged V1 field grammar. After V2 is available, old records remain
readable without rewrite and old originals/result bodies remain byte-for-byte equal.
Reference information is not appended to a V1 request/reply/original shape. Adding
an unrecognized reference member to a strict V1 body refuses, not silent ignore.

Now perform a genuine V1 names/active update on `CURRENT`, **omitting** reference
as the old grammar requires. Names/active change to `edited_names`/false; the
actual prior `LITERAL` reference remains in the supplier. A later V2 clear does
not reinterpret that earlier V1 preservation effect or decorate its old result.
Cold reconstruction must use its genuine prior supplier record, not today's null.
This is pre-transition byte preservation plus qualified legacy grammar. It is
**not** an old-binary migration/wire-golden result unless that binary is actually
exercised. The assigned contracts supply no literal V1 grammar/goldens: binding
those unchanged originals/grammar before the transition is an explicit prerequisite,
never a golden chosen from later output. Opaque transport-incarnation bytes are
not substituted for canonical original business bytes.

### SREF2-004 — optimistic CAS and concurrent set versus clear

**Layers:** supporting L1; required L2/L3/L5. **Sources:** R2-W/A, S1-D, D5;
REL-10, Q-DB-03, Q-RES-01/02. **Variants:** N1/N2/N4; both serial orders and barrier.

From `CURRENT` at recorded storage revision r0, submit distinct original operations
with otherwise identical full state: set `MIXED` versus explicit null, both expecting
r0. Exactly one commits; loser is `REVISION_CONFLICT` with no partial supplier effect.
Set-first yields current `MIXED`; clear-first yields no recorded reference. The race
permits exactly these two states, never a merge, lost names/active or two commits.
Fresh detail matches the winner's committed revision; storage and aggregate revision
bindings are not assumed interchangeable. Retry winner at its original r0: only its
same original result. A fresh stale-r0 edit cannot masquerade as that retry.

### SREF2-005 — literal payload identity and immutable original result

**Layers:** supporting L1; required L2/L3/L5. **Sources:** R2-V/W/A, S1-D,
D5; REL-04, Q-DB-03, Q-RES-02. **Variants:** N1/N2/N4.

Commit original SET `LITERAL`, then a distinct fresh replacement `MIXED` and clear.
Lookup and resend SET identically twice with its original ID/actor/revision/payload:
return its original COMMITTED result containing `LITERAL`, while current remains
cleared. No mutation, rekey or newly priced/current-directory result is substituted.
Reuse SET's ID changing only reference to null, trimmed/case-changed text or one
extra space: `OPERATION_PAYLOAD_MISMATCH`, no effect. Independently commit `NFC`;
reuse that ID with `NFD`: mismatch despite visually similar text. Same operation
under another actor cannot be adopted or disclose the protected original result.

### SREF2-006 — independent grants, scope and revocation fence

**Layers:** required L2/L3/L5; supporting L1. **Sources:** R2-A, S1-A, D2/D5,
C1/C2; OWN-01/02, CFG-03/05/06, Q-SEC-01/04/06/09. **Variants:** both paths, N1/N2/N4.

Run fixture `authority_variants` independently: purchasing-read without administration
allows current read but denies edit; administration without read does not authorize
private directory read; read/admin without original recovery grant does not authorize
original-result lookup. Another employee may read the shared directory if currently
granted, but cannot adopt the original actor's pending/result identity. Wrong scope,
unadmitted/revoked device, expired/revoked session or disabled account fails closed.
No cached UI grant, discovery, READY or claimed actor field supplies authority.

Use ordered barriers: revoke mutation authority before actual writer admission →
no supplier edit; revoke read/recovery/session/device access after initial checking
but before protected output commit → no private reference/result disclosure. If an
edit durably committed before revocation, retain it and its original actor/result;
revocation denies disclosure/fresh work, not invented rollback. Current recovery
permission may resolve the same original after reauthentication, never new work.

### SREF2-007 — supplier-only version support and no fallback write

**Layers:** supporting L1 codec/selection; required L2/L3/L5. **Sources:** R2-R,
S1-S/A/C, D10; OWN-01, CFG-03, Q-SEC-01/09, Q-DB-02. **Variants:** N1/N2/N3/N4.

Apply `capability_variants`: reference-editing requires both V2 command/read support,
selected before request. V1-only or partial support blocks the new form; it does
not show a known absent reference from a shape unable to expose it. When V2 is
chosen, denial/failure/malformed response/missing required support causes **zero V1
fallback writes**, no partial private projection and no synthetic success.
Pending V1/V2 commands keep their exact original form/version/payload for recovery,
even after supported versions change. Unsupported recovery remains unavailable,
not downgrade, rekey or a guessed authoritative absence. V2 remains restricted to
`SUPPLIERS`; unrelated warehouse/catalog/financial profiles are neither advertised
nor enabled by grants. Preserve V1 page 1–50/name bounds/continuation and truthful
observed branch revision; do not present different page cuts as one immutable report.

### SREF2-008 — durable client uncertainty, cancellation, acknowledgement and reopen

**Layers:** required L2/L3/L5. **Sources:** R2-A/R, S1-A/D/C, D5;
OWN-02, REL-03/04/10, Q-DB-03/06, Q-RES-02/09, Q-SEC-04/09.
**Variants:** N3/N4/N5, actual protected path and admitted RPC.

Durably stage an original V1 or V2 request in its exact actor/device/branch owner
before dispatch. Lose the reply after genuine Master commit, or cancel/disconnect
while the outcome is uncertain. Retain original ID/version/digest/actor/payload and
OUTCOME_UNKNOWN; no assumed rejection/absence, rollback or new request. An ACK of
an undisplayed unknown result cannot erase that pending evidence. Orderly-close
and reopen Client/Master with fresh native handles, original keys/history and no
automatic login. Authenticate the original current authorized employee; real lookup
recovers the same original result, and two identical resends produce no extra edit.

Display and acknowledge only that original under current controls permission;
immutable Master history remains. A stale ACK for it cannot clear a later separately
staged original intent under the existing permitted workflow. Client intent storage
unavailability is actionable/unavailable, never an accepting empty journal or
borrowed cohost credential journal. Only a genuine current authoritative lookup
can establish absence; decoder/transport/cancellation state cannot do so.

### SREF2-009 — atomic native persistence and original-source refusal

**Layers:** required L2/L3/L5. **Sources:** R2-W/A/B, S1-D/C, D5/D10;
REL-04/10, Q-DB-02/03/06, Q-RES-02/09. **Variants:** N4/N5, each applicable native driver.

Fault a disposable synthetic production transaction before durable commit: no prefix
supplier/name/active/reference change or orphan successful result/effect/audit/outbox
may commit. Authorized refusal/security diagnostics follow the common invariant.
After a genuine commit, lost output/restart retains the complete original cut once.
Fresh native reopen reconstructs exact original V1-preserving and V2-setting/clearing
results/effects from original inputs and genuine prior records, not today's directory.

After confirmed close, make required original/prior/native proof unreadable/corrupt,
or present an unknown/mismatched supplier schema or inconsistent EXACT_V1 value/key.
The dependent read/history/reconstruction fails truthfully: no accepting absent
reference, legacy fallback, complete empty history, repair or destructive reset.
If all conclusive outcome proof is unavailable, original recovery remains unresolved;
an accessible conclusive proof invalidates that fault setup, not this oracle.
Restore coherent evidence access: recover the same pre-fault original result/actor/
reference/revision with no new edit. Do not prescribe whole-branch degraded policy.

### SREF2-010 — bilingual shared forms and current versus original views

**Layers:** supporting shared L1/UI semantics; required production-bound application
binding; installed/device campaign separate. **Sources:** R2-R, S1-S/C, C8;
OWN-02, Q-UX-01/02/03, Q-NAV-06/07. **Variants:** English/Arabic, LTR/RTL, compact/expanded.

With supported V2/current read+admin authority, show reference separately from names,
ID and active state; preserve `LITERAL`/`MIXED` exactly during preload, text entry,
names-only submit, empty clear and space-only submit. After clear, current detail
shows not recorded while an earlier original SET result still shows its own exact
reference, clearly labeled original. No current result is relabeled historical.
Unsupported/denied/malformed paths keep the form blocked and make no names-only
fallback write. Account switch/logout/revocation removes private drafts/results;
a protected frame requires new current validation, not automatic login.

If optional current-page reference filtering is enabled, compare exact key alongside
unchanged name search; fixture names contain no whole reference string. Exact literal
query matches the on-page reference; trimming/case/NFC normalization cannot manufacture
an exact-key match. An off-page reference search claims neither whole-directory absence
nor completeness/uniqueness/cross-branch coverage. If not enabled, record only that
optional filter as not applicable; required form/detail behavior is not waived.

## Separate device campaign

- **SREF2-D01:** bind 001/002/006/007/010 to installed shared English/Arabic forms,
  input methods, text scaling and current access on Windows/macOS/Android/iPhone/iPad.
  Android API24+ remains required. Record established minimum OS for other platforms,
  actual build/OS/device and prerequisites; never invent a minimum. Emulator and iOS
  simulator runs are separate from physical iPhone/iPad evidence.
- **SREF2-D02:** bind 003/005/006/008/009 to actual native Master/Client storage/keys,
  retained admitted physical RPC and lifecycle/close/reopen on required platform roles.
  Mobile background/manual-lock/force-stop/reopen and desktop native-close controls
  use each supported hosting contract. Simulated lifetime callbacks or missing native
  composition do not qualify that platform. Owner confirmation remains separate.

All **SREF2-001–010/D01–D02 are NOT RUN**. Record selected contracts, exact genuine V1
pre-transition bytes/grammar, native producer/intent/history bindings, supported OS,
revision and actual per-layer outcome before claiming execution. No required business
ambiguity remains in these bounded values; unassigned wire/native bindings are explicit
execution gaps, not permission to derive expected fields from code. Preserve this
version before any correction. Central implementation/verification remains held.
