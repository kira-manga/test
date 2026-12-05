# Original Master DATA supplement v1.0.0

Frozen additive DATA specification; every case/variant is **NOT RUN**. The
[identity v1](README.md) and its freeze remain unchanged. This supplement uses
the expressly assigned [public DATA contract](../../contracts/master-original-data-v1.md):
immutable original, lines 11–34; history compatibility, lines 38–47; verification
boundaries, lines 51–55. Original UUID/scoping and test-isolation requirements
remain applicable: [Blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
§2 line 31 and §1; [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md)
§§3–5, Q-SEC-01/07/09 and Q-RES-10.

## Inputs, scope and fixed arithmetic

[data-fixtures-v1.json](data-fixtures-v1.json) fixes standards-valid synthetic
UUID/text inputs and dynamic public capture bindings. Synthetic values make no
native custody claim. `A0` is a complete genuine original allocation, composed
by the separate executor; `S0` is its valid actual authenticated-v2 public SDK
snapshot. Its PeerId, fingerprint and canonical QR must be validated with the
public SDK format/parser, never supplied as invented opaque tokens. `O0` combines
the acquisition ID, complete `A0`, native descriptor, four public SDK values and
exact acquired name. Capture and retain these public inputs before exercising
the DATA comparisons/mutations. `O1` is an independently valid other original;
it uses its own allocation/snapshot and has no copied private keys.

Data-only L0/L1 tests cover values, framing, copying, equality and successor
relations. JVM/native-target execution does not establish key custody, genuine
acquisition, durable history writes, no networking, close, restart, peer trust or
employee authority. Genuine first-record authentication/retention needs a native
production fixture and its separate L2/L3/L5 or L4/L6 evidence; compose that with
MOI-01/02/03/06/09/11 rather than relabeling DATA success.

Independent calculations: `16 × 1024 = 16,384` bytes; first oversized input is
`16,385`. Branch AppId has `24 + 3 separators + 3 × 36 = 135` ASCII/UTF-8 bytes.
Default name has `7 + 36 = 43` bytes. The 255-byte name fixtures use
`127 × 2 + 1`, `85 × 3`, and `63 × 4 + 3`. Acquisition collision tests cover each
of the **12** reserved IDs; no acquisition may equal any of them. Revision 6 is
tested against **4** legacy revisions (2, 3, 4, 5). A single mismatch in any of
the **4** transport comparison fields is false; name equality is independent.

## Frozen cases

### MOID-01 — Complete immutable DATA and defensive copies

**Layer/ref:** DATA L0/L1; contract lines 11–15, 24–30.

Construct/decode complete valid `O0`; read all eight contracted components and
wire bytes twice. Mutate every byte of the first returned wire array, then read
again and decode the unmodified baseline. If a public constructor accepts caller
arrays, mutate those after construction too. Repeat acquisition-ID collision
against each actual `A0` reserved ID; present a different complete allocation
with the retained original.

**Expected:** Values and canonical baseline remain unchanged; each wire access
is a defensive copy. All original components survive round-trip exactly.
Acquisition collision/incomplete or inconsistent original rejects with no
partial original. Candidate DATA supplies no native authentication, custody,
repair or appointment authorization. No format/field ordering is inferred.

### MOID-02 — Exact four-field comparison, separate exact name

**Layer/ref:** DATA L1; contract lines 32–34.

Use the valid `S0` public tuple. Compare all four unchanged fields, then separately
substitute a valid other branch AppId, `S1` PeerId, `S1` fingerprint, and `S1`
canonical QR, keeping the other three supplied comparison arguments unchanged.
Separately compare the retained name with itself, a changed name, and added
leading/trailing space. Verify name comparisons do not alter transport comparison.

**Expected:** All four exact values gives true; each of the four single-field
differences gives false, even when the supplied field is independently valid.
Exact retained name gives true; each different name gives false. Four-field
equality stays true for the original tuple regardless of the separate name
comparison result. No comparison establishes possession, trust or permission.

### MOID-03 — Branch namespace and retained/default name

**Layer/ref:** DATA L0/L1; contract lines 17–22; original Blueprint §2.

Use the fixed canonical scope UUIDs and device/acquisition IDs in the fixture.
Compute AppId independently. Compose valid other device/acquisition DATA in the
same branch, then valid DATA in another branch/company/organization. Build a
fresh default name from each device UUID. Reconstruct `O0` while a caller offers
`Replacement Label` as a new default. Try upper-case UUID text or a wrong scope
AppId for the retained allocation.

**Expected:** Same branch AppId is exactly the fixed 135-byte string for both
devices/acquisitions. Each changed scope has its correspondingly different
formula-derived AppId. Device/acquisition changes alone never change AppId.
Default name is exactly `Master <deviceUuid>`; reconstruction retains acquired
name byte-for-byte. Noncanonical/wrong-scope original DATA rejects. Existing
Client formats remain unchanged.

### MOID-04 — UTF-8 byte bounds, Unicode and exact preservation

**Layer/ref:** DATA L0/L1; contract lines 24–30.

Compose internally consistent candidate DATA using each valid name input in the
fixture: one ASCII character; 255 ASCII characters; the three independently
computed 255-byte multibyte names; leading/trailing spaces around nonblank text;
NFC `é` and NFD `e` plus combining acute. Independently try 256-byte/258-byte
names, empty/ASCII-space-only text, lone Unicode surrogates, each C0/C1 code point
and each listed Unicode Bidi_Control code point. Test invalid UTF-8 wire text
when the public framing permits a precisely bounded field mutation.

**Expected:** Valid names at or below 255 bytes preserve exact text/bytes;
leading/trailing spaces persist. NFC and NFD remain different values/encodings.
Over-limit, blank, forbidden controls, invalid Unicode/UTF-8 reject without
trimming, replacement characters, truncation or partial DATA. A wrong branch
AppId still rejects even if its text is at/below 255 bytes; the text cap does not
authorize arbitrary AppIds. AppId control/Unicode/oversize failures also reject.

### MOID-05 — Authenticated-v2 and canonical QR consistency

**Layer/ref:** DATA L0/L1; contract lines 27–30.

Use `S0` validated with the actual public SDK grammar/parser. Replace its QR with
an independently valid `S1` QR whose parsed fingerprint differs; retain `S0`'s
fingerprint. Try malformed/empty QR and any independently documented noncanonical
encoding of the same QR value. Present a valid existing Client/legacy public
identity under the Master DATA profile when it fails authenticated-v2 syntax.

**Expected:** Valid matching canonical authenticated-v2 input is preserved.
Fingerprint/QR mismatch, malformed or noncanonical QR, and wrong public identity
syntax reject with no incomplete original. Existing Client input retains its own
format meaning outside this Master profile. Exact grammar/variant encodings need
U1; invented invalid keys are never a valid-positive fixture.

### MOID-06 — Canonical framing, size, truncation and trailing bytes

**Layer/ref:** DATA L0/L1; contract lines 29–30.

For complete canonical wire baseline `B0` of length `L ≤ 16,384`, decode then
re-encode and compare bytes. Try every proper prefix of lengths `0..L-1`; append
one `00` byte, one `FF` byte and a second `B0`; supply 16,385 bytes. At exactly
16,384 bytes try a malformed/padded candidate. Once public framing is specified,
also mutate domain/revision/canonical length representations and supply declared
lengths outside the documented bounds or inconsistent with payload.

**Expected:** Valid canonical `B0` round-trips exactly. Every truncated, appended,
oversized, wrong-domain, malformed/noncanonical candidate rejects without partial
original. Exactly 16,384 is a size ceiling, not acceptance of arbitrary padding;
no valid exactly-at-ceiling record is asserted unless one exists under the public
format. Canonical-format correctness beyond these properties needs U1; simple
encoder/decoder agreement alone cannot establish an independent framing oracle.

### MOID-07 — Revision 6 requires the complete same-allocation original

**Layer/ref:** DATA history L0/L1; native first-record prerequisite separate.
Contract lines 38–47.

Use a real original native fixture for a valid first revision-6 history record
with `O0/A0`. Independently present revision 6 with no original, partial original
or an internally valid `O1` bound to another allocation. Construct/decode valid
candidate original DATA without native first-record production evidence.

**Expected:** Structurally valid revision 6 includes complete original bound to
its own allocation. Missing/partial/cross-allocation original rejects. DATA
construction/decoding cannot authenticate the first native record or authorize
repair. A native positive first-record result requires genuine production
authentication; it is not a DATA passing outcome.

### MOID-08 — Successor retains exact original; no replacement/downgrade

**Layer/ref:** DATA successor relation L1; durable retention L2 separate.
Contract lines 43–47.

From authenticated native-fixture predecessor H6 containing `O0/A0`, exercise an
otherwise valid successor preserving `O0` byte-for-byte. Independently change
each of the eight original components, drop original, supply internally valid
other `O1`, and downgrade to each legacy revision 2–5. Use U3's independently
specified valid lifecycle/capacity transition for the positive composition.

**Expected:** Otherwise valid successor retains exact original values and bytes.
Any addition/change/drop/replacement or 6→2/3/4/5 downgrade rejects; an
internally valid alternative original does not bypass preservation. Rejection
leaves predecessor DATA/model state unchanged; no native durable-write claim is
made. Actual retention preservation is separately observed through production.

### MOID-09 — Legacy absence is unsupported; never add or upgrade to 6

**Layer/ref:** DATA compatibility/successor relation L0/L1; contract lines 6–7,
38–45.

Preserve valid native history fixtures for each revision 2, 3, 4 and 5. Attempt
original-dependent Master profile reconstruction, then successor revision 6
with newly constructed complete original. Repeat with a purported new genuine
original: provenance does not waive legacy-upgrade prohibition. Compare existing
history/Client golden bytes before and after DATA operations.

**Expected:** Legacy absence means unsupported original-dependent profile,
never proof that acquisition did not happen. Every 2/3/4/5→6 upgrade/addition
rejects and preserves previous bytes/state. No automatic backfill, regeneration,
repair authorization or rewrite of Client/legacy formats. No universal prohibition
on unrelated supported legacy reading is inferred.

### MOID-10 — Original-preservation composes with existing guards

**Layer/ref:** DATA history guard relation L1; contract lines 43–47.

Using an independently specified existing guard fixture, cross otherwise valid
and invalid lifecycle/capacity/history transitions with exact `O0` preservation
and a valid-but-different `O1`. For each existing guard violation keep all
original bytes unchanged. For original replacement keep other guards satisfied.

**Expected:** Acceptance requires both existing guards and exact original
preservation. Original preservation never permits a lifecycle/capacity/history
violation; satisfying prior guards never permits original replacement. Rejecting
either leaves predecessor model state unchanged. Concrete guard fields/bounds
and independently valid/invalid schedules are U3; this relational specification
does not fabricate guard coverage or native durability results.

## Explicit unresolved facts and freeze discipline

| Gap | Required public fact; fixed boundary |
| --- | --- |
| U1 | Complete authenticated-v2/QR grammar and Original DATA domain/revision/framing/length schema. Use valid actual public SDK snapshots; no guessed field offsets or alternate QR encodings. Raw size/prefix/trailing rejection remains fixed. |
| U2 | Complete allocation twelve-ID field list and native descriptor schema/consistency rules. Executor composes genuine original allocation/native snapshot; fixed synthetic scope/text data supplies no custody. No inferred field ordering or new identifier names. |
| U3 | Public existing lifecycle/capacity/history guard list, fields/bounds and valid successor schedules. Preserve all guards; concrete boundary cases await requirements-only inputs, never production acceptance used as an oracle. |
| U4 | Whether DEL U+007F is included in the intended C0/C1 exclusion. Required sets here are C0 U+0000–001F and C1 U+0080–009F; DEL policy is not silently invented. Unicode Bidi_Control exclusion includes the twelve fixture-listed points. |

Cases, exact synthetic inputs, dynamic capture rules and expected outcomes are
frozen by `data-freeze-v1.json` before execution. Keep captured fixture revisions
and actual results separately. Resolve a gap with a separately versioned
requirements-derived supplement; retain this version and earlier outcomes.
Unrun/blocked/deferred/failed checks remain distinct from PASS. Platform-native
or physical evidence uses actual OS/minimum OS and appropriate source/artifact
revisions; DATA evidence never fills the native gates or owner acceptance.
