# Catalog unit authoring cases — candidate v1

Every case and every listed variant is `NOT_RUN`. Fixture notation and citations
are defined in `fixtures.json` and `README.md`. Outcomes describe observable
behavior, not a required internal algorithm or an implementation-specific error
name. A rejection must be observable as a rejection/conflict, never success.

## Common assertions

Use a fresh synthetic fixture for each variant. Unless a case explicitly asks
for an activation rejection, never submit activation. Compare business state
through independent read views before and after each step: active catalog stays
at revision `4` with the same active publication IDs; stock stays at scaled `24`,
scale `0`, reserved `0`; physical cash stays at EGP minor `50000`; the historical
receipt keeps scaled `24`, scale `0` and its original `12/1` conversion revision
`0`. New stock movements, money postings and activation submissions are all `0`.
Safe original/audit/rejection bookkeeping is allowed and is not a business effect.

Native originals used in fixtures must be produced by the original authorized
native owner. A controlled-port specimen is expressly not an authentic original.
Record an original's opaque proposal/action/key/signature identity once as a
fixture input; require byte-for-byte identity/content equality on every reuse.
No expected signature bytes are manufactured by this candidate.

## CUAE-001 — legacy omission preserves legacy content

**Sources:** AUTHOR-COMPAT, AUTH-VALUES, AUTH-WIRE, AUTH-VERIFY.
**Layer/variants:** L0 public codec; L1 draft/preview; separate L2/L3 recovery;
COMMON and NATIVE/JOURNAL, N0/N1/N2/N5.

Construct `F-LEGACY` through the shared programmatic draft with `unitDefinitions`
omitted and with conversions (a) omitted, (b) explicitly empty. Obtain preview,
canonical publication and recovered retained original.

Both variants preserve every legacy field and produce the exact
`legacy_publication_utf8` golden. `unitDefinitions` is absent from authenticated
publication content; no COUNT, code, precision or registry is invented for its
raw base-unit ID. Conversions are the legacy empty list. Recovery does not add
the extension, reinterpret a historical quantity or require historical content
to satisfy the new UI's mandatory entry fields. Common assertions hold.

## CUAE-002 — explicit base entry supports every declared dimension

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, AUTH-VALUES, ORIGINAL-CATALOG.
**Layer/variants:** L1 public input/preview and shared editor with controlled
ports; separate CMP-ADMIN editor checks, N0/N1/N2.

Enter `F-BASE-ONLY`. Independently repeat for COUNT, MASS, VOLUME, LENGTH, AREA
and DURATION, each at maximumScale `0`/SKU quantityScale `0` and maximumScale
`6`/SKU quantityScale `6` (12 variants). Request review.

Each locally valid input yields exactly its selected dimension and scales in
the preview and review, with one exact base definition and no conversions.
The selected dimension is never derived from the SKU name or unit code. Local
validity does not report activation, history completeness or uniqueness authority.
The COUNT/0 variant's canonical publication is exactly
`base_only_publication_utf8`. Common assertions hold.

## CUAE-003 — literal codes survive entry, review and native content

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, AUTH-WIRE, ORIGINAL-VALUES.
**Layer/variants:** L1 public input/preview; CMP-ADMIN; separate native signed
content check, N0/N1/N2; English and Arabic.

Use each `literal_code_variants` specimen as the base unit code with fresh
synthetic identity. Keep the SKU's plain code `000012`. Prepare/review and, in
the separately executed native variant, obtain a completed approved original.

Unit `Code.original` and `Code.normalizedKey` both equal the exact input text;
normalization equals EXACT_V1. Leading zeros, Arabic letters, case and surrounding
spaces are retained exactly. The unit definition keeps the explicitly selected
COUNT dimension even for code `kg`. The SKU code remains the plain string
`000012`, not the unit Code object. Review and completed content expose the same
literal unit code. No trimming, numeric conversion or label-derived authority
occurs. Common assertions hold.

## CUAE-004 — mandatory base fields and canonical identities

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, ORIGINAL-QUALITY §5.
**Layer/variants:** L1 public input/editor validation; CMP-ADMIN, N0/N1/N2.

Start from `F-BASE-ONLY`; individually apply `invalid_base_variants`: missing or
empty ID, malformed ID, uppercase UUID, empty code, omitted dimension, unknown
dimension, or omitted maximum precision. Request review/prepare.

Each variant is rejected before completed content or staging. It supplies no
valid preview that conceals the missing field with a default. Correcting the
one field back to the fixture restores the exact locally valid preview; it
does not grant authority. Common assertions hold for every rejected attempt.

## CUAE-005 — precision bounds and SKU/base relationship

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, AUTH-ADMIT, ORIGINAL-VALUES.
**Layer/variants:** L1 public input/editor; CMP-ADMIN, N0/N1/N2.

Apply each `precision_variants` row to `F-BASE-ONLY` and request review.

Base maximumScale `-1` or `7`, SKU quantityScale `-1` or `7`, and SKU scale `3`
with base maximumScale `2` are rejected. Base maximumScale `2` with SKU scale
`2` is accepted locally with exact `2`/`2` values; base `6` with SKU `0` is
accepted locally with exact `6`/`0`. No precision is silently clamped or rounded.
The independent same-dimension/quantity gates remain required for actual use.
Common assertions hold.

## CUAE-006 — unit Code boundaries and EXACT_V1 invariant

**Sources:** AUTH-VALUES, AUTH-WIRE, ORIGINAL-QUALITY Q-SEC-07.
**Layer/variants:** L0/L1 public values/codec, COMMON.

Construct/parse each `code_value_variants` specimen as a unit definition, using
the explicitly encoded UTF-16 sequence when a specimen supplies code units.

One ASCII unit, exactly 256 ASCII units, and the valid two-unit surrogate pair
for U+1F600 are accepted unchanged. Zero or 257 UTF-16 units, a lone high/low
surrogate, EXACT_V1 unequal original/key, and an unknown normalization marker
are rejected. No repaired text or implicit unit-code normalization is returned.
These are unit Code tests; they do not broaden the SKU/barcode grammar.

## CUAE-007 — optional pack has exact independent definition and reduced rate

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, ORIGINAL-CATALOG; partial CAT-02.
**Layer/variants:** L1 draft/preview/editor with controlled ports; CMP-ADMIN;
separate native retained-content check, N0/N1/N2.

Enter `F-PACK`, including base code `000012`, source code `عبوة`, COUNT/0
definitions, distinct IDs and numerator `24`/denominator `2`. Request review.

Preview/review contains both exact definitions, the source ID differs from base,
and conversion ID is the fixture's distinct ID. Conversion revision is exactly
`0`, product/endpoints are exact, source is the pack and target is the base unit,
rate is exactly `12/1`, evidence is null. The rate means 12 base units per source
unit, not its reciprocal. Signed/staged content retains those values. Creating
this definition does not receive two cartons or move any stock. Common assertions hold.

## CUAE-008 — optional source may have its own supported precision

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, AUTH-ADMIT; partial CAT-03.
**Layer/variants:** L1 public input/editor; CMP-ADMIN, N0/N1/N2.

Use base COUNT maximumScale `0`, SKU quantityScale `0`, source COUNT
maximumScale `6`, and rate `12/1`. Request review. Repeat with source maximumScale
`-1` and `7`.

The `6` variant is locally accepted with source precision `6`, base precision
`0` and SKU precision `0`; source precision is not overwritten with the base's
precision. The `-1` and `7` variants are rejected without completed/staged
content. This entry test grants no promise that all later quantities are
representable at the destination scale. Common assertions hold.

## CUAE-009 — valid ratio boundaries normalize exactly

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, AUTH-ADMIT, ORIGINAL-VALUES.
**Layer/variants:** L1 public ratio/draft/editor, COMMON and CMP-ADMIN.

Independently enter every `valid_ratio_variants` numerator/denominator into
`F-PACK` and request review.

Each produces its listed exact reduced rate, revision `0` and unchanged
endpoints, without floating point, wrap or saturation. In particular,
`9223372036854775807/9223372036854775807` reduces to `1/1`,
`9223372036854775806/2` reduces to `4611686018427387903/1`, and `1/3` remains
`1/3`. A valid `1/3` ratio is not rejected simply because some future inputs
cannot be represented at base scale `0`. Actual quantity precision/overflow
checks remain separate. Common assertions hold.

## CUAE-010 — invalid ratio input never becomes a different valid rate

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, ORIGINAL-QUALITY §5/Q-SEC-07.
**Layer/variants:** L1 public input/editor, COMMON and CMP-ADMIN.

Apply every `invalid_ratio_variants` row to `F-PACK` and request review/prepare.

Zero, negative, fractional, absent and positive signed-64 overflow numerator or
denominator are rejected individually. `1.5` is not rounded/truncated to `1`;
`9223372036854775808` is not wrapped, saturated or converted through a lossy
numeric value. No completed original or staged content is produced for an
invalid draft. A correction to `24`/`2` yields exactly `12/1`. Common assertions hold.

## CUAE-011 — a partially entered optional pack is not silently discarded

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, ORIGINAL-QUALITY §5.
**Layer/variants:** L1 public input/editor; CMP-ADMIN, N0/N1/N2.

Enable source/pack entry and apply each `incomplete_pack_variants` omission to
`F-PACK`; request review/prepare. Then use a fresh draft with pack entry wholly
absent.

Every enabled incomplete pack is rejected; no apparently successful base-only
publication silently omits the entered pack. Completely absent pack entry is
locally valid and yields the exact base-only definition with empty conversions.
The new entry creates revision `0`; it presents no edit of a retained conversion
version. Common assertions hold.

## CUAE-012 — endpoints and dimensions are checked without invented evidence

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, AUTH-ADMIT, ORIGINAL-CATALOG;
partial CAT-03/CAT-08 and contract reference LF-CAT-03.
**Layer/variants:** L1 public draft/editor; separate L3 authoritative rejection,
N0/N1/N2/N7.

Apply `invalid_endpoint_variants` to `F-PACK`: source ID equals base ID; conversion
target differs from publication base ID; a fresh source ID lacks both an explicit
definition and any retained authenticated definition; or source MASS targets base COUNT. Include the cross-dimension
variant with only a syntactically valid evidence ID and no retained evidence.

The new authoring flow does not approve/stage these as a valid same-dimension
pack. Authoritative attempts, if separately submitted as malformed publications,
reject without changing the active catalog, stock or money. An ID, unit label or
evidence ID alone never supplies missing definitions or cross-dimension authority.
No universal mass/volume conversion is invented. Common assertions hold.

## CUAE-013 — review presents every exact definition and conversion value

**Sources:** AUTHOR-ENTRY, AUTH-VALUES, ORIGINAL-QUALITY Q-UX-02/Q-UX-09.
**Layer/variants:** CMP-ADMIN editor; English/Arabic, keyboard/touch, N0/N1/N2.

Enter `F-PACK-PRICE`, open review, and inspect the observable review projection
and user-visible full-value access. Compare against `review_pack_expected`.

Both full unit UUIDs, both literal codes, both dimensions, each maximumScale,
SKU quantityScale, conversion UUID, revision `0`, source/target IDs and
exact `12/1` rate are available without losing a value to abbreviation or
substitution. Labels may be localized; the literal codes/IDs and numeric meaning
remain exact. Base price remains EGP `7.50` per base unit. A pack label does not
turn that into a pack price, move stock or post payment. Common assertions hold.

## CUAE-014 — changed unit definition cannot reuse a retained original

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, AUTH-ADMIT, ORIGINAL-POLICY;
partial CAT-02/CAT-09, Q-SEC-05.
**Layer/variants:** L1 controlled original/review matching; separate L3 native
retention check, N0/N4/N5.

Retain completed original `O-PACK`. Keep all legacy SKU/price fields identical,
then separately change the base ID/code/dimension/maximumScale, source
ID/code/dimension/maximumScale, or omit the definitions entirely as specified
in `retained_unit_mutations`. Attempt to use the changed draft or changed review
as the content of `O-PACK` for approval/staging.

Each mismatch is rejected/conflicted; it cannot rewrite or substitute the
existing original. Recovery still returns the exact `O-PACK` definitions,
conversion and original opaque identity/content. The originally retained
publication remains available unchanged. Common assertions hold.

## CUAE-015 — changed conversion cannot reuse a retained original

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, AUTH-ADMIT, ORIGINAL-CATALOG;
partial CAT-02/CAT-09, Q-SEC-05/Q-RES-02.
**Layer/variants:** L1 controlled original/review matching; separate L3 native
retention check, N0/N4/N5.

Retain `O-PACK`. Keep all legacy fields and unit definitions identical. Apply
each `retained_conversion_mutations` change to conversion ID, revision,
source/target, rate, evidence or omission of the conversion. Attempt
approval/staging of the changed draft/review against the retained identity.

Every changed exact conversion content is rejected as a substitute for
`O-PACK`, including `12/1` changed to `10/1` at the retained version `0`.
Recovery returns original version `0`, endpoints and `12/1`. The historical
two-carton receipt remains 24 base units; the test does not construct a future
approved 10-unit document or use this new-entry flow to edit an existing version.
Common assertions hold.

## CUAE-016 — recovery uses retained content rather than editor substitutions

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, AUTH-VALUES/AUTH-ADMIT;
partial CAT-02/CAT-09, Q-DB-02/Q-RES-09.
**Layer/variants:** L1 controlled recovery; separate L2/L3/L5 actual durable/native
recovery, N0/N5; extended and legacy originals.

Retain `O-PACK` and, separately, `O-LEGACY`. Change current editor values/defaults
to another base definition, source code and `10/1` rate. Close/reopen the editor
and recover each original. Repeat after supported process restart.

`O-PACK` review and staged-content recovery show the fixture's full exact
definitions and version `0` rate `12/1`; no current field substitutes. `O-LEGACY`
stays extension-absent with no inferred registry or COUNT classification.
Original identity/actor is unchanged in both variants. Common assertions hold.

## CUAE-017 — controlled lifecycle has no implicit activation or business effect

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, AUTH-VERIFY, ORIGINAL-QUALITY §2/§5.
**Layer/variants:** L1 controlled ports only, N0; separate native/durable cases
CUAE-018–026 are required.

Use `F-PACK` with controlled native/journal ports. In three fresh variants stop
after prepare, after an explicitly completed head approval, and after staging
the controlled completed-output specimen.

Every observable proposal/review/content sent to these ports carries the exact
fixture definitions and conversion. Pending approval is not reported completed.
Only the explicitly completed specimen can be staged. Activation submissions
stay `0`, business-state deltas stay `0`, and no claim of authentic signing,
complete history, durable commit or actual RPC is made from these controlled
results. Common assertions hold at the exercised port.

## CUAE-018 — actual native prepare, head approval and staging remain separate

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, AUTH-SNAPSHOT/AUTH-VERIFY,
ORIGINAL-POLICY, Q-DB-03.
**Layer/variants:** L3 original native signing plus L2 actual employee journal;
NATIVE/JOURNAL, CMP-ADMIN, N0/N1/N2.

Using genuine provisioned native capability and a valid employee session,
prepare `F-PACK`; await the owner's separate native approval; then explicitly
stage the original completed output through the durable employee journal.
Inspect state after every step from independent views.

Before native completion, no completed output is staged. After completion,
the original's retained authenticated content equals the exact fixture
definitions/conversion, and native identity is recorded once. Staging creates
one durable staged record retaining that original identity/content. It submits
no activation and changes no stock, price basis, receipt or money. The UI
truthfully distinguishes preparation, approval/completion and staging. Mere
visible actions do not grant Master activation. Common assertions hold.

## CUAE-019 — head denial or cancellation produces no successful staged output

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, AUTH-SNAPSHOT, ORIGINAL-POLICY;
Q-SEC-05, ORIGINAL-QUALITY §5.
**Layer/variants:** L1 controlled ports; separate L3 native checks; N0/N1/N2.

For fresh `F-PACK` variants (a) cancel the draft/review before head approval,
(b) have the real head deny approval, (c) have native signing remain unresolved.
Attempt to advance/stage without a completed native original.

No variant is reported as an approved completed/staged publication. No invented
native output or implicit approval is used. The unresolved variant remains
unresolved; cancellation/denial may retain safe intent/audit bookkeeping. No
automatic signing retry, activation, stock or money effect occurs. Common
assertions hold.

## CUAE-020 — unavailable native capability/history has no accepting fallback

**Sources:** AUTHOR-COMPAT, AUTH-ADMIT/AUTH-SNAPSHOT/AUTH-VERIFY;
contract reference LF-CAT-03, Q-SEC-06/Q-RES-13.
**Layer/variants:** L1 controlled ports; separate L3 genuine native-history checks,
N0/N1/N2/N7.

Apply `unavailable_history_variants` to a syntactically valid `F-PACK`: absent
native capability; unavailable initial snapshot; failed refresh after a formerly
complete snapshot; absent ledger; unresolved signing intent; missing/truncated,
uncertain or conflicting history; or unavailable durable activated history.

Local editor validation may remain valid, but the missing boundary is visibly
unavailable/rejected rather than accepted through an empty registry or stale
completeness result. No caller-created "completed" native output is staged.
Definition-dependent authoritative activation attempts are denied with common
assertions intact. A previously held snapshot cannot grant current history or
permission. No fresh original/signing retry is invented to bypass uncertainty.

## CUAE-021 — head content approval never grants employee activation permission

**Sources:** AUTHOR-COMPAT, AUTH-ADMIT/AUTH-VERIFY, ORIGINAL-POLICY;
Q-SEC-06/Q-SEC-09.
**Layer/variants:** L3 current Master plus actual protected same-device and
admitted LAN RPC; N0/N1/N2/N7.

Retain/stage genuine `O-PACK` using allowed authoring actions. At explicit
activation, independently test (a) current employee lacks both CATALOG_ACTIVATE
and ADMINISTER, (b) current policy expressly denies the action, (c) session is
revoked, (d) session is expired, (e) permission was removed after review/staging
and its new policy is activated. Submit through direct authoritative paths.

Every activation attempt is denied despite genuine head approval and valid
content. The original/journal retains exact identity/content; no accepting
cached permission or UI check replaces current authorization. Active catalog
remains revision `4`, stock `24`, cash minor `50000`; business deltas are `0`.
Each path uses the current identity and policy, not another actor's authority.

## CUAE-022 — head authority and stale authoring session cannot be bypassed

**Sources:** AUTHOR-COMPAT, AUTH-ADMIT, ORIGINAL-POLICY;
Q-SEC-03/Q-SEC-05/Q-SEC-06.
**Layer/variants:** L1 controlled boundary; separate L3 actual session/native
policy checks, N0/N7.

Prepare `F-PACK`. In separate variants revoke the authoring session before its
next protected action, remove the intended approver's required native authority
before approval, or use an expired/stale session for the protected journal
action. Request the action requiring that now-invalid authority.

The protected action is denied; cached editor validation, the earlier review,
another session and an accepting fallback do not grant it. Existing originals
remain unchanged and cannot be reassigned to the replacement actor. No new
completed/staged success is fabricated. Revocation does not delete or rewrite
already completed originals. Common assertions hold.

## CUAE-023 — duplicate prepare/stage preserves the original and exact content

**Sources:** AUTHOR-COMPAT, AUTH-VERIFY, ORIGINAL-QUALITY §2/§5;
Q-RES-02/Q-DB-03.
**Layer/variants:** L1 controlled ports; separate L2/L3 actual native/journal;
N0/N4/N5.

Prepare/complete `O-PACK` and stage it with the original operation identity.
Repeat the same request/content before and after restart. Then repeat with the
same identity but a changed unit code or rate `10/1`.

Unchanged duplicates recover one original outcome and one durable staged
record with exact original content; no extra original is signed. Changed
content under the same identity is rejected, not staged as the original.
Activation submissions and business deltas remain `0`. Common assertions hold.

## CUAE-024 — lost head-approval response recovers the original, not a new signing

**Sources:** AUTHOR-COMPAT, AUTH-SNAPSHOT/AUTH-VERIFY, ORIGINAL-QUALITY §5;
Q-RES-02/Q-RES-09.
**Layer/variants:** L3 genuine native output plus L5 controlled response loss and
actual restart, N4/N5; supported platform lifecycle variants.

Prepare `F-PACK`, have native approval durably complete once, lose its response
before the editor receives it, then terminate/restart. Recover by the original
request/proposal identity before asking to stage. In a second variant keep the
native signing intent unresolved rather than completing it.

Completed variant recovers exactly the original completed output (one retained
original, same opaque identity/actor/content); subsequent staging stores that
same original once. The unresolved variant stays unresolved and cannot stage
success. Neither variant silently repeats signing or changes identity/payload
to bypass the lost response. No activation/business effects occur. Common
assertions hold.

## CUAE-025 — lost staging response and commit-boundary restart preserve identity

**Sources:** AUTHOR-COMPAT, AUTH-VERIFY, ORIGINAL-QUALITY §5;
Q-DB-02/Q-DB-03/Q-DB-04/Q-RES-02/Q-RES-09.
**Layer/variants:** L2 actual employee journal plus L3 native retention and L5
process/OS faults, N4/N5.

With genuine completed `O-PACK`, separately terminate before stage commit and
after durable stage commit/before response. Restart and recover the original
operation before any retry. Repeat for `O-LEGACY`.

Before-commit variant has no committed targeted staged record or false success;
the native original remains unchanged and a permitted retry can stage it once.
After-commit variant recovers exactly one targeted staged record with original
identity/content and outcome; retry does not sign again or create a second
record. Legacy extension absence and extended definitions survive unchanged.
No activation or business effect occurs. Common assertions hold.

## CUAE-026 — durable journal failure reports failure and keeps the native original

**Sources:** AUTHOR-COMPAT, AUTH-VERIFY, ORIGINAL-QUALITY §5;
Q-DB-03/Q-DB-06/Q-RES-09.
**Layer/variants:** L2 actual employee journal plus L3 native retention; N5
disk-full, read-only and failed-write/commit variants.

Retain genuine `O-PACK`; inject each storage failure while explicitly staging.
Inspect from a fresh independent durable read, then restore storage and recover
the original operation/content before a permitted retry.

No failed/noncommitted stage is reported successful. No partial staged content
or unsigned substitute is accepted. The original remains exact and recoverable;
permitted retry retains its identity and produces at most one committed staged
record. No new signing, activation, stock or payment occurs. Common assertions hold.

## CUAE-027 — scope mismatch cannot stage or activate another company's original

**Sources:** AUTHOR-COMPAT, AUTH-ADMIT, ORIGINAL-POLICY, ORIGINAL-QUALITY §5;
Q-SEC-01/Q-SEC-09.
**Layer/variants:** L3 actual journal/current Master and direct protected adapter/
admitted RPC, N0/N1/N2/N7.

Use the genuine `O-PACK` fixture and independently attempt a protected stage or
activation from a wrong company, wrong branch employee/device scope, or an
unauthenticated request. Related original IDs remain those of the fixture.

Every wrong-scope action is rejected without cross-scope publication/journal
substitution, authority inheritance or private-content exposure. The original
remains attributed to its real fixture actor and company. No accepting cached
projection or guessed ID grants permission. Common assertions hold.

## CUAE-028 — language and editor/session transitions retain exact values

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, ORIGINAL-QUALITY §5;
Q-UX-02/Q-SEC-04/Q-RES-09.
**Layer/variants:** CMP-ADMIN actual shared editor; English/Arabic; desktop resize,
Android rotation, iPhone/iPad supported background/reopen; N0/N5.

Enter `F-PACK` with its leading-zero base code and Arabic source code. Review,
change runtime language both ways, navigate back/forward and perform each
supported resize/rotation/background/reopen variant. After completion/recovery,
log out and sign in as a distinct synthetic employee.

For resumable transitions, the reviewed/recovered definition and conversion
values equal the original fixture exactly; numeric direction is still base
units per source unit. No transition signs, stages or activates a second time.
The new employee receives no previous user's private draft/authority and cannot
retag the original or its unresolved request as their own. Existing retained
originals retain exact content/actor. Common assertions hold. Actual OS lifecycle
and assistive/physical acceptance remain separately unverified until executed.

## CUAE-029 — an authenticated existing meaning cannot be changed by entry

**Sources:** AUTHOR-ENTRY, AUTHOR-COMPAT, AUTH-ADMIT, ORIGINAL-CATALOG;
partial CAT-02/CAT-09, contract reference LF-CAT-03.
**Layer/variants:** L1 local validity distinguishes authority; separate L3 real
complete native/durable history at authoritative admission, N0/N7.

Using genuinely retained complete fixture history, enter (a) the existing base
ID/code with exactly its original COUNT/0 meaning, (b) that ID with MASS instead,
(c) the retained normalized code with a different unit ID, (d) a legacy raw unit
ID that has no authenticated definition and a newly invented COUNT definition,
(e) a retained conversion version `0` with changed rate `10/1` or endpoints.

Variant (a) remains locally valid without claiming permission or completeness;
exact reuse alone is no authoritative success proof. Authoritative attempts
for (b)–(e) reject without reinterpretation, an empty-registry fallback or
historical rewrite. Current history must be genuinely complete and current at
the boundary; entering an ID is not evidence. Original receipt/conversion remain
24 base units and `12/1` revision `0`. Common assertions hold for rejections.

## CUAE-030 — pending or non-native content cannot stand in for a completed original

**Sources:** AUTHOR-COMPAT, AUTH-SNAPSHOT/AUTH-VERIFY, ORIGINAL-QUALITY §2/§5;
Q-SEC-09/Q-RES-02.
**Layer/variants:** L1 controlled boundary; separate L3 original native/journal
checks, N0/N4/N7.

Attempt staging with (a) a merely prepared/pending proposal, (b) editor-assembled
content with exact-looking definitions but no original completed native output,
(c) unsigned definitions attached to a legacy original as activation hints,
(d) a changed review carrying the same visible legacy fields as a completed
original. Compare with valid staging of genuine unchanged `O-PACK`.

All (a)–(d) are rejected as completed-original substitutes. Exact-looking text,
a bare signature or visible UI action supplies neither native completion nor
activation authority. The valid comparison can stage only the actual unchanged
completed original through the durable journal, leaving activation submissions
and business deltas at `0`. No retained original is rewritten. Common assertions hold.
