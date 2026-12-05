# Native-device and SDK association cases — v1

All 28 cases are `NOT RUN`. Reference names resolve in [README.md](README.md).
Inputs and variants are defined in [fixtures.json](fixtures.json). Descriptions
refer to observable behavior, not a required implementation API or algorithm.

## Shared observations

For every case, retain independently observable original native and SDK public
identities, original branch/Master/application/pairing-action/target context, head
coverage, native admission/history, and the actual callback lifetime where present.
Observe admission and employee-session changes through authoritative protected
reads, and protected operation effects through the Master, rather than trusting
a claimed association or RPC return value.

`REFUSE` means the attempted trust/binding/protected action is unavailable, with no
new admission, employee session, protected business effect, resource disclosure,
successor adoption or silent context change. Existing original evidence remains
unchanged. It does not prohibit a properly scoped security audit or retained
failure/unknown evidence. A rejection before signing creates no signing attempt;
an unknown signing case asserts no *additional* signing attempt and does not
assert that the first attempt produced no signature.

`AVAILABLE` means the Master verifies the complete original association; it grants
only that prerequisite. `UNKNOWN` is a semantic outcome, not a prescribed status
code. These words do not define a wire/API profile.

For NSA-019…028, successful descriptor decoding returns only exact public DATA.
An invalid V2 syntax/profile input is rejected at that public boundary. A changed
fact that remains syntactically canonical may decode as different DATA, but cannot
be normalized, substituted or trusted as the original. These added cases are
derived only from the assigned public V2 descriptor section.

For every listed parameter variant, reset the fixture and change only the named
fact unless the case explicitly gives a multi-step schedule. Required L2/L3 runs
use real protected persistence/native/SDK/Master boundaries. Controlled L1 runs,
if provided, are separate bounded evidence. Unsupported concrete encodings or
missing integration surfaces remain unbound rather than being replaced by accepting
test seams.

## NSA-001 — Complete authenticated original association

**References:** A-KEY, A-CTX, A-LIVE, P-BIND, I-BIND, O-ID, O-LAN.
**Mapping:** F13, Q-SEC-01/02; prerequisite of OWN-01. **Layer:** L3; optional L1
matching evidence is separately labeled. **Profiles:** P-PRODUCTION, N1 and N2;
Windows/macOS/Android/iPhone/iPad Master and client roles.

**Fixture and actions:** Start `complete_original` with distinct native/SDK keys,
complete authenticated association, explicit complete head coverage, joined original
admission/history, current protected native admission and the actual original SDK
callback. Have the Master verify the association, then request an original login
binding with the independently current employee identity.

**Exact expectations:** The association is AVAILABLE for precisely `original_context`.
The login binding retains precisely `original_principal` and `sdk_original`.
Neither key descriptor is rewritten into the other. There is no replacement
pairing action, key, application, branch or Master. The same result is available
with WAN/central and optional standby absent. This case creates no financial
command and establishes no resource grant by its identity result.

**Unbound detail:** Concrete proof bytes, complete requested-admission shape and
production verification entry points require the separate profile.

## NSA-002 — Distinct native and SDK identities

**References:** A-KEY, A-CTX, O-ID. **Mapping:** F13, Q-SEC-01.
**Layer:** L3; optional L1. **Profiles:** N1; `identity_substitution_variants`.

**Fixture and actions:** Start `complete_original`. Independently substitute a
reformatted native fingerprint for the SDK identity, a reformatted SDK fingerprint
for the native descriptor, or equal display labels for actual authenticated owner
association. Ask the Master to verify using the substituted evidence.

**Exact expectations:** REFUSE in every variant. Public native and SDK descriptors
retain their respective original key identities. Formatting or label equality
creates no authenticated association and no newly admitted device.

## NSA-003 — Untrusted claims cannot supply association

**References:** A-KEY, A-CTX, P-BIND, I-BIND, O-LAN, O-SEC.
**Mapping:** F13, Q-SEC-01. **Layer:** L3; optional L1.
**Profiles:** N1/N3/N4; `untrusted_claim_variants`.

**Fixture and actions:** Start `native_proof_absent` with plausible original labels
and otherwise current employee/admission context. Supply purported association
through an RPC body, discovery announcement, employee login label, client permission
hint, caller-selected peer record, latest-fingerprint lookup or generation alone.
Request association verification and original login binding.

**Exact expectations:** REFUSE. No supplied claim substitutes for authenticated
proof from the original native key owner or the actual authenticated callback.
The Master does not join unrelated records simply because their strings match.
No signing or admission occurs to make the missing proof appear valid.

## NSA-004 — Actual original SDK callback evidence is required

**References:** A-KEY, A-LIVE, P-BIND, I-BIND. **Mapping:** F13, Q-SEC-01.
**Layer:** L3 with genuine SDK contexts; optional L1 is bounded context evidence.
**Profiles:** N1/N3/N5; `sdk_callback_variants`.

**Fixture and actions:** Retain the completed original association. Attempt login
binding with absent callback evidence, descriptor-only evidence, an unscoped
handler, a callback authenticated as another SDK identity, a callback for another
SDK application, or a no-longer-current original lifetime.

**Exact expectations:** REFUSE in every variant. Persisted key association does
not create a live connection. No handler adopts a physical login through an
unscoped or descriptor-only entry. The captured original descriptors and lifetime
remain unchanged; no latest or successor callback is substituted.

## NSA-005 — Every original context fact must match

**References:** A-CTX, A-KEY, P-BIND, I-BIND, O-ID, O-SEC.
**Mapping:** F13, OWN-01, Q-SEC-01/09. **Layer:** L3; optional L1.
**Profiles:** N1/N4; `original_context_variants`.

**Fixture and actions:** Start `complete_original`. Keep the original proof and
change one requested/context fact: branch, Master authority, SDK application,
native target device, native target key, SDK authenticated transport identity,
pairing action or any fact in the complete original requested admission. Also
omit each required context fact in turn. Use unchanged display labels in the
mismatch variants and ask for verification/trust under the altered context.

**Exact expectations:** REFUSE for each mismatch or omission. Evidence stays tied
to `original_context`; no field is rebound, defaulted, inferred from the employee
or discovery, or supplied by a newer request. There is no new authorized ceremony,
signature, admission or side effect under the rejected context.

**Unbound detail:** The concrete profile must enumerate the admission's complete
public facts before running its per-field mutation variants.

## NSA-006 — Complete head approval and admission/history must join

**References:** A-CTX, A-REC. **Mapping:** F13, Q-SEC-01/09.
**Layer:** L2/L3 with authoritative history and native admission.
**Profiles:** N1/N4/N5; `approval_history_variants`.

**Fixture and actions:** Start `complete_original`. Independently remove head
approval, omit SDK-key coverage from the original approval, substitute approval
for another original context, remove admission/history, retain conflicting
authenticated evidence, or provide unjoined otherwise matching evidence. In a
separate sequence, add an SDK public key after an old approval that did not cover
it, then request remote trust under that approval.

**Exact expectations:** REFUSE in every variant and after the later SDK-key supply.
The old approval never gains coverage, and matching copied rows do not create the
missing authenticated join. Original approvals, native admission and descriptors
remain unchanged. No implicit amendment, signature or new admission repairs the
gap. A decoded public object or valid signature alone remains insufficient.

**Unbound detail:** Exact approval-envelope and history-join representation is a
concrete-profile prerequisite; no join algorithm is prescribed here.

## NSA-007 — Legacy signed originals remain unchanged and insufficient

**References:** A-REC, A-CTX, O-HIST. **Mapping:** F13, REL-08, Q-SEC-09.
**Layer:** L2/L3. **Profiles:** N1/N5; `legacy_original`.

**Fixture and actions:** Retain an original signed native pairing/admission whose
format has no sufficient native/SDK association evidence. Read it, restart the
local protected runtime, recover it, and attempt association verification and
remote login binding. Supply a later SDK key and matching discovery descriptor,
then repeat.

**Exact expectations:** REFUSE before and after the later public data. Every
previous signed native descriptor, pairing/admission original and retained
representation is exactly unchanged across read/restart/recovery. No accepting
default, reinterpretation, rewrite, newly signed original or automatic replacement
ceremony is introduced. Historical local behavior is not redefined by this case.

**Unbound detail:** Real legacy bytes and compatible native readers must be frozen
in a separate profile before byte-preservation execution; opaque fixture labels
are not historic cryptographic artifacts.

## NSA-008 — DATA, association, admission and employee authority stay separate

**References:** A-CTX, A-LIVE, P-BIND, I-BIND, O-ID, O-SEC.
**Mapping:** F13, OWN-03, CFG-06, Q-SEC-01. **Layer:** L3.
**Profiles:** N1; `authority_separation_variants`.

**Fixture and actions:** Independently attempt a protected login/action with:
(a) SDK-authenticated DATA and a decoded association object/signature but no native
admission; (b) a completed association but no current protected native admission;
(c) an admitted associated device but no employee session; (d) a current original
physical employee binding but no permission to read the protected resource.

**Exact expectations:** (a) and (b) REFUSE admission/login and disclose no resource;
(c) REFUSE the protected employee operation; (d) the Master denies the requested
resource. Minimal prelogin procedures remain only those independently allowed by
policy. DATA, signature decoding and a successful identity check produce no new
admission, employee permission, resource grant or business effect.

## NSA-009 — Current original native and employee authority is rechecked

**References:** A-LIVE, P-BIND, I-BIND, O-ID, O-SEC.
**Mapping:** F13, OWN-01/02, CFG-05, Q-SEC-03/04/06/09.
**Layer:** L3 with current authoritative principal/native state.
**Profiles:** N1/N7; `current_identity_variants`.

**Fixture and actions:** Establish `complete_original` and its original binding.
Before the next authorization attempt, independently make original native evidence
absent, revoked, retired, expired or stale; change admission revision; disable or
revoke the original employee/session; change employee, session, device, branch,
generation or purpose; make the authoritative principal source unavailable; or
retire/replace the original Master authority. Reauthorize using the old binding.

**Exact expectations:** REFUSE after each authoritative change. A different current
principal is not a rebind, and a stored association never overrides revocation or
current Master resource policy. Original identity/evidence is preserved; no new
session or successor association is created. A pending central policy message
alone has no authority; for a locally activated resource denial, the Master denies
the affected resource even when the original identity itself remains valid.

**Unbound detail:** Numeric expiry boundaries and native currentness representation
require the concrete profile. Known-expired and known-stale semantic variants are
specified without assigning durations.

## NSA-010 — A same-key successor cannot adopt the old physical binding

**References:** A-LIVE, P-BIND, I-BIND. **Mapping:** F13, OWN-02, Q-SEC-01/04.
**Layer:** L3 with two genuine authenticated SDK lifetimes.
**Profiles:** N3/N4/N5; `sdk_successor` and `successor_variants`.

**Fixture and actions:** Bind to `sdk_original`. End or make unavailable its exact
lifetime and establish `sdk_successor` with the same key/fingerprint/application
and repeated generation. Attempt the old binding using the successor callback,
latest-peer lookup, descriptor equality or a request that still names the original
lifetime. Repeat after old-binding retirement and runtime restart.

**Exact expectations:** REFUSE every adoption attempt. The binding still names
only `sdk_original`; equal key, generation and application do not make lifetimes
equal. A retired binding does not become live. Original evidence is retained as
required, and the refusal neither grants nor closes/revokes an unrelated successor
on the theory that it is the original. A separately authenticated new login is
outside this old-binding action and must meet all current requirements.

## NSA-011 — Advisory network changes do not select another identity

**References:** A-KEY, A-CTX, A-LIVE, O-LAN, P-BIND.
**Mapping:** F13, REL-03, Q-SEC-01/02. **Layer:** L3 with genuine LAN/SDK contexts.
**Profiles:** N1/N2/N3; `network_variants`.

**Fixture and actions:** With the genuine original lifetime still current, change
only discovery/display/endpoint metadata and recheck the original binding. In
separate variants, advertise another identity at the old endpoint, deny discovery
while a paired manual endpoint is available, or disconnect the original lifetime
and present a same-key successor. WAN/central and standby remain unavailable.

**Exact expectations:** Metadata-only changes leave the exact original association
and current binding identity unchanged. Another advertised identity cannot become
Master or target. Manual endpoint use retains the same independently verified
pinned identity and admission requirements. After a real original-lifetime loss,
the old binding refuses; endpoint availability does not revive it or elect an
alternative writer. A supported new login, if separately performed, requires its
own actual authenticated lifetime and current original admission.

## NSA-012 — Original context and intent survive before signing

**References:** A-REC, A-CTX. **Mapping:** F13, Q-SEC-01.
**Layer:** L2/L3 with real protected signing retention and native key owner.
**Profiles:** N1/N5; `new_original` and `pre_sign_variants`.

**Fixture and actions:** Prepare one separately authorized original ceremony.
Observe protected retention after original context/signing intent is durably
recorded and before the irreversible signing attempt. Restart at that boundary.
In separate runs, make the intent/context retention fail before it becomes durable
and attempt to proceed.

**Exact expectations:** On a retained pre-sign boundary, all `original_context`
facts and the original signing intent survive restart exactly. Failed retention
causes REFUSE with zero signing attempts, no completed association and no admission.
No irreversible signing precedes the retained original intent. The continuation
or status API for the retained pre-sign state remains unspecified.

**Unbound detail:** A supported observation/crash boundary and protected retention
profile are required; no layout or implementation step name is prescribed.

## NSA-013 — Unknown signing outcomes cannot re-sign or adopt replacements

**References:** A-REC, A-CTX. **Mapping:** F13, Q-SEC-01/09; N4/N5 failure gates.
**Layer:** L2/L3 with actual native signing boundary and protected recovery.
**Profiles:** N4/N5; `unknown_signing_variants`.

**Fixture and actions:** Start `new_original`. Record original intent, let one
irreversible signing attempt begin, then make its outcome unknown through lost
response, caller cancellation, process termination or retained unknown outcome.
Retry/recover the same original after restart. Present a new SDK peer/key,
application or pairing-action proposal while the original remains unknown.

**Exact expectations:** While no exact retained completed original evidence is
available, retain UNKNOWN and every original context fact. Across all retry/recovery
actions, additional signing attempts are exactly 0; implicit replacement pairing
actions, associations and trusted identity adoptions are exactly 0. Do not infer
that no signature was produced, report completed association/admission, renew
expiry or adopt the new proposal. Preserve unresolved original evidence. No
unknown-outcome API or eventual-resolution guarantee is invented here.

## NSA-014 — Completed recovery returns exact retained original evidence

**References:** A-REC, A-LIVE, I-BIND. **Mapping:** F13, REL-08, Q-SEC-09.
**Layer:** L2/L3. **Profiles:** N4/N5; `complete_original` and `completed_recovery_variants`.

**Fixture and actions:** Recover/retry an already completed original association
after response loss and restart. In separate variants, recover it after the original
has become expired, consumed or retired; supply a new SDK identity/application or
changed pairing context with the recovery request.

**Exact expectations:** Successful evidence recovery returns exactly the retained
original evidence and original context, including its original expiry. Additional
signing attempts, replacements and expiry renewals are each 0. No expired, consumed
or retired original becomes usable for new effects. A retargeting recovery request
refuses that changed-context request; it cannot change the retained original.
Evidence recovery alone does not provide current admission or a live login.

**Unbound detail:** Exact retained bytes and expiry/status representation require
the compatible frozen profile; the equality and no-renewal expectations remain.

## NSA-015 — Missing protected state cannot adopt a new SDK identity

**References:** A-REC, A-CTX, A-LIVE, P-RET. **Mapping:** F13, REL-09, Q-SEC-01/09.
**Layer:** L2/L3. **Profiles:** N3/N5; `incomplete_recovery_variants`.

**Fixture and actions:** Independently recover with an incomplete original, absent
protected signing record, missing original native key custody or missing protected
admission/history. Leave public keys, matching copied records and discovery peers
available, and attempt retry/restart/recovery using them. Include construction of
an owned SDK instance that obtains a different identity while the original protected
SDK state is unavailable.

**Exact expectations:** No completed association or remote trust is reported from
those public remnants. Additional signing attempts, trusted replacement identity
adoptions and implicit replacement pairing actions are exactly 0. A newly
constructed different SDK identity is refused before trusted admission, connection
or private serving; its owned resources are closed. The retained original association
is exactly unchanged, and original-identity recovery is never reported from that
construction. Any retained unknown original remains unknown rather than becoming
proof of no signature or success. A failed/incomplete owned close cannot be reported
as confirmed closure and cannot restore trust.

## NSA-016 — Same-operation concurrency and retries preserve one original

**References:** A-REC, A-CTX. **Mapping:** F13, Q-SEC-01/09.
**Layer:** L2/L3 with durable protected state. **Profiles:** N4/N5;
`same_operation_variants`.

**Fixture and actions:** For a retained completed original, concurrently retry the
same pairing operation, including one request naming an altered target/context.
Repeat with a retained unknown original and after restart. Preserve the same
original operation identity for every retry; use explicit bounded schedules.

**Exact expectations:** Completed same-context recovery returns only the same
original retained evidence. Unknown same-context recovery remains UNKNOWN.
Altered-context use cannot substitute or update any original fact. All additional
signing attempts, trusted successor identity adoptions, implicit pairing actions,
expiry renewals and new admission effects are 0. An independently authorized
separate ceremony is a separate scope;
no same-operation retry allocates it implicitly.

## NSA-017 — Cancellation and errors refuse without private disclosure

**References:** I-BIND, A-CTX, A-REC, O-SEC.
**Mapping:** F13, Q-SEC-01/08. **Layer:** L3; optional bounded L1.
**Profiles:** N4/N5; `verification_failure_variants`.

**Fixture and actions:** During verification/binding before signing, independently
cancel the caller or inject an unavailable/error result from the trusted native,
SDK/currentness or authoritative-principal boundary. Request error/diagnostic data.
Cancellation after an irreversible signing attempt belongs to NSA-013 instead.

**Exact expectations:** Cancellation propagates. Local boundary errors fail closed
with REFUSE and no accepting fallback, private diagnostic, retained caller secret
or newly admitted state. No signing occurs in these pre-sign variants. Original
evidence remains unchanged. Public error/diagnostic observations contain neither
credentials/private keys nor unauthorized principal or association internals.
Exact error codes and redacted message text are unbound.

## NSA-018 — Local custody does not attest a remote device's protection

**References:** A-KEY, A-LIVE, A-GAP, P-BOUND, I-BOUND, O-SEC, O-LAYER.
**Mapping:** F13, Q-SEC-01/10. **Layer:** L3 plus separately identified installed
native qualification. **Profiles:** P-PRODUCTION; `custody_claim_variants`.

**Fixture and actions:** Supply otherwise valid exact association/callback evidence
alongside unsupported assertions about the remote device's hardware protection,
OS or key nonexportability. Separately remove required local native custody/provider
availability and attempt the protected path.

**Exact expectations:** Association verification establishes only the authenticated
original key/SDK relation and current authority it actually verifies; unsupported
remote-protection assertions establish no fact or additional grant. Missing
required protected local native custody/provider causes REFUSE, with no permissive
trust, plaintext or in-memory identity fallback. Controlled labels or keys cannot
be reported as native custody, genuine callback, admission-consumption, durable
Master or installed-device evidence. Concrete platform providers/minima and their
installed runs remain separately unverified until supplied and executed.

## NSA-019 — V2 preserves complete exact original descriptor facts

**References:** A-V2-FACTS, A-V2-SYNTAX, A-V2-USE. **Mapping:** F13, Q-SEC-01.
**Layer:** public descriptor contract; L3 separately proves native/actual-Kit use.
**Profiles:** `v2_descriptor_original`; platform families retain identical public
contract expectations.

**Fixture and actions:** Decode an otherwise canonical V2 descriptor containing
the exact named purpose, original acquisition/preparation IDs, complete native
target admission/key descriptor, original installed-application facts, and exact
SDK AppId/PeerId/fingerprint/canonical QR. Independently alter each fact using a
different otherwise valid value and repeat a comparison against the original.

**Exact expectations:** The canonical original decodes as DATA with every original
fact exactly preserved. No trimming, normalization, inference or accepting absent
association default occurs. A changed valid descriptor remains different DATA;
it never compares or reconstructs as the retained original. Decoding itself makes
no admission, signature, employee session or trusted Kit correspondence claim.
Re-encoding the unchanged canonical original preserves exactly its captured bytes
and digest. Every named captured field is retained in the encoded/digested subject:
a one-field change cannot reuse the original encoded subject/digest as proof of
unchanged original identity. Exact fresh digest values require the separate public
digest profile; no digest algorithm is assumed here.

**Unbound detail:** The whole descriptor encoding, complete native descriptor and
installed-application fact layout remain unspecified. Do not invent omitted native
facts or serialize opaque semantic references as a proposed production envelope.

## NSA-020 — All seven original IDs are pairwise distinct

**References:** A-V2-FACTS. **Mapping:** F13, Q-SEC-01.
**Layer:** public descriptor contract. **Profiles:** `v2_distinct_id_variants`.

**Fixture and actions:** First use the seven distinct original acquisition,
preparation, organization, company, branch, device and native-key IDs. Then reset
for each of the 21 unordered pairs and make exactly those two IDs equal, retaining
all other facts and canonical field syntax.

**Exact expectations:** The distinct baseline meets the ID-distinctness rule.
Every one of the 21 collisions is rejected as a V2 descriptor. No ID is rewritten,
defaulted or inferred to make the collision distinct. Rejections have zero signing,
admission, employee-session, trusted connection or private-serving effects.

**Independent count:** Seven distinct ID positions yield 7 × 6 ÷ 2 = 21 pairs.

## NSA-021 — The complete V2 descriptor has a 16 KiB byte bound

**References:** A-V2-FACTS. **Mapping:** F13, Q-SEC-01.
**Layer:** public descriptor byte boundary. **Profiles:** `v2_descriptor_size_variants`.

**Fixture and actions:** Present an otherwise valid canonical whole descriptor of
16,384 bytes, then one of 16,385 bytes. In every positive variant all field rules,
including AppId's separate byte limit, remain satisfied. Measure the complete
encoded descriptor, not a character count or one field's length.

**Exact expectations:** The 16,384-byte valid descriptor is accepted as DATA;
16,385 bytes is rejected. Oversized input is not truncated into a valid original
and creates no trusted/signing/admission effects. Appending ignored filler cannot
produce the positive boundary fixture because trailing bytes are invalid.

**Independent calculation:** 16 KiB = 16 × 1,024 = 16,384 bytes.
**Unbound detail:** Exact otherwise-valid whole descriptor bytes require the public
layout/profile. If no legitimate field fixture realizes the positive boundary,
record that input as unbound; do not fabricate padding or a permissive serializer.

## NSA-022 — AppId uses exact nonblank UTF-8 within 255 bytes

**References:** A-V2-SYNTAX. **Mapping:** F13, Q-SEC-01.
**Layer:** public descriptor contract. **Profiles:** `v2_app_id_variants`.

**Fixture and actions:** Independently supply 255 ASCII bytes; 127 copies of
U+00E9 followed by ASCII `a` (255 UTF-8 bytes); 256 ASCII bytes; 128 copies of
U+00E9 (256 UTF-8 bytes); empty, spaces-only and tab-only strings. Also decode
nonblank values containing leading/trailing spaces and the separate strings
U+00E9 and U+0065 U+0301.

**Exact expectations:** Nonblank 255-byte values are accepted as exact DATA;
256-byte values and blank values are rejected. Valid leading/trailing spaces
remain exact rather than trimmed. The composed and decomposed strings remain
different exact AppIds. No Unicode normalization, case folding or character-count
substitute makes one AppId the original or gives it Kit correspondence.

**Independent calculation:** U+00E9 uses two UTF-8 bytes: 127 × 2 + 1 = 255;
128 × 2 = 256. Exact concrete values/recipes appear in the fixture.

## NSA-023 — PeerId requires canonical authenticated v2 Base32 text

**References:** A-V2-SYNTAX, A-V2-USE. **Mapping:** F13, Q-SEC-01.
**Layer:** public descriptor contract. **Profiles:** `v2_peer_id_vectors`.

**Fixture and actions:** Decode the synthetic canonical vector
`p2id2-aaaqeayeaudaocajbifqydiob4ibceqtcqkrmfyydenbwha5dypq`, whose 52-character
payload represents bytes `00`…`1f`. Independently substitute a different prefix,
uppercase text, padding, a 51/53-character payload, an invalid Base32 character,
leading/trailing whitespace, or the same payload ending in `r` instead of `q`.

**Exact expectations:** The canonical vector satisfies PeerId syntax and is
preserved exactly as DATA. Every invalid/noncanonical variant is rejected rather
than lowercased, trimmed, re-padded or normalized to the original. The final-`r`
variant is rejected even though discarding its residual bits would produce the
same 32 bytes. A valid v2 string does not prove an actual authenticated Kit.

**Independent calculation:** 32 bytes contain 256 bits; 52 Base32 characters
contain 260 bits. The four residual bits must be zero, so the last lowercase
Base32 character is `a` or `q`. The full PeerId text is 6 + 52 = 58 ASCII bytes.

## NSA-024 — Official fingerprint/QR syntax and exact fingerprint equality

**References:** A-V2-SYNTAX, A-V2-USE. **Mapping:** F13, Q-SEC-01.
**Layer:** public descriptor contract. **Profiles:** `v2_fingerprint_qr_variants`.

**Fixture and actions:** Use `p2f1-` followed by 52 `a` characters and the exact
canonical QR `p2pkit:v2:p2a1-` + 52 `a` characters + `:p2f1-` + 52 `a` characters.
Independently supply wrong prefixes/version, uppercase or padded digest text,
wrong digest length/alphabet/residual bits, changed separators, omitted/extra QR
parts or a canonical QR with a different fingerprint. Compare exact public values.

**Exact expectations:** The exact canonical pair meets descriptor syntax only.
Malformed/noncanonical syntax and QR/descriptor fingerprint inequality are
rejected; no silent canonicalization or replacement makes them equal. Matching
canonical strings still supply no actual Kit, admission or employee authority.
All-a values are syntactic examples and authenticate no peer. Fingerprint and
app-binding digest payloads each have 52 lowercase unpadded Base32 characters
encoding 32 bytes with zero residual bits. The example fingerprint is 57 ASCII
bytes; the QR is 10 + 57 + 1 + 57 = 125 ASCII bytes. The AppId-to-app-binding
algorithm is not specified and is not inferred from these example values.

## NSA-025 — Invalid framing or encoding cannot normalize to the original

**References:** A-V2-FACTS, A-V2-SYNTAX. **Mapping:** F13, Q-SEC-01.
**Layer:** public descriptor byte boundary. **Profiles:** `v2_invalid_encoding_variants`.

**Fixture and actions:** Starting from a valid V2 original with exact domain
`original-native-device-sdk-identity-data/v2`, independently supply
malformed UTF-8 in a required text field, one trailing byte, a purpose differing
from the exact V2 purpose, a different descriptor domain, or a noncanonical field
encoding. Also change one field to another syntactically valid value.

**Exact expectations:** Invalid UTF-8, trailing bytes, wrong purpose/domain and
noncanonical encodings are rejected as V2 rather than converted into the original.
A changed canonical field can remain different DATA but cannot be adopted or
reconstructed as the original. No decoder silently ignores trailing content,
inserts replacement characters, changes case or treats a V1 purpose as V2.
Rejections create no trust, signature, admission or private-serving effects.

**Unbound detail:** Malformed UTF-8 byte vectors, exact purpose/domain mutations and
public text grammar are specified. Their whole-descriptor placement and other
canonical native field encodings await the compatible public layout.

## NSA-026 — Mutating returned buffers cannot alter retained descriptor state

**References:** A-V2-USE. **Mapping:** F13, Q-SEC-01.
**Layer:** actual public descriptor buffer/encoding boundary.
**Profiles:** `v2_returned_buffer_variants`; repeat native-supported public boundaries.

**Fixture and actions:** Retain a valid original descriptor and its original
semantic facts/encoded bytes. Retrieve each supported returned byte buffer.
Independently overwrite its first byte, its last byte, or every byte; then read
the descriptor facts and retrieve/encode its bytes again. Repeat after decoding
and recovery when those public descriptor views are available.

**Exact expectations:** Mutating caller-held returned bytes never changes retained
descriptor facts or subsequent original bytes. New reads/encodings still return
the exact original descriptor. No acquisition/preparation ID, native descriptor,
SDK field, head-approved subject or original identity changes as a result. This
case asserts observable immutability, not array-reference identity or a copy
implementation. Whole descriptor bytes remain unbound until their layout is supplied.

## NSA-027 — Syntactically valid SDK facts must match the actual Kit

**References:** A-V2-USE, A-V2-SYNTAX. **Mapping:** F13, Q-SEC-01.
**Layer:** L3 genuine native acquisition and reconstruction with actual official Kit.
**Profiles:** `v2_actual_kit_mismatch_variants`; Windows/macOS/Android/iPhone/iPad.

**Fixture and actions:** Provide otherwise valid canonical descriptor DATA whose
AppId, PeerId or QR differs from the actual Kit. For QR variants, keep descriptor
fingerprint and QR fingerprint equal to each other while both differ from the
Kit, so syntax/equality alone succeeds. Exercise both original native acquisition
and reconstruction. Include equal normalized labels with different exact AppIds.

**Exact expectations:** Public DATA decoding does not assert correspondence.
Acquisition/reconstruction refuses every mismatch before trusted use. No trusted
admission, connection or private serving, replacement adoption, original rewrite
or original-recovery success is obtained from syntactically valid mismatching
facts. A controlled Kit label cannot establish this L3 result; the actual Kit's
exact facts are required. Complete native envelope/admission consumption remains
unbound and is not replaced by an accepting public descriptor.

## NSA-028 — V2 is additive to unchanged V1 and precedes fresh head approval

**References:** A-V2-FACTS, A-V2-USE. **Mapping:** F13, Q-SEC-01.
**Layer:** public descriptor contract and separate native/head L3 history boundary.
**Profiles:** `legacy_original`, `v2_fresh_head_variants`.

**Fixture and actions:** Retain an absent-association V1 original and its exact
bytes. Prepare the separate V2 full definition with complete original association
before its fresh full-definition head approval. Read both originals, mutate a
returned V2 buffer, and independently supply V2 SDK fields only after an old head
approval or change a V2 association fact after fresh approval.

**Exact expectations:** V1 original bytes remain exactly unchanged and acquire no
association defaults. The fresh V2 approval subject contains the complete new
association before approval; subsequent field supply/change cannot become part of
that original approval. The V2 purpose never reinterprets or overwrites V1.
Public DATA and buffer mutation produce no admission or approval coverage.

**Unbound detail:** Exact V1 bytes, full native-definition/head envelopes and
approval observation require separately frozen compatible public fixtures.
