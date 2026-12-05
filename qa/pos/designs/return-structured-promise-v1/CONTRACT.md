# Behavior-only candidate: original optional return-promise day extension v1

This specifies the assigned technical field extension, with the original business
requirements cited below. It introduces no new owner legal decision. It is a
candidate for the existing original optional retail commercial promise and its
capture data, independent of any application implementation.

## 1. Boundary and names

The existing original promise gains exactly these optional day fields:

| Exact name | Declared reason and meaning | Authoring range |
| --- | --- | --- |
| `changeOfMindReceiptWindowDays` | Explicit original commercial receipt-window duration for change of mind | Integer 14–2147483647, or unspecified |
| `defectiveReceiptWindowDays` | Explicit original commercial receipt-window duration for defective/damaged goods | Integer 30–2147483647, paired with the resolution field, or unspecified |
| `defectiveResolutionDays` | Explicit covered defective-goods resolution duration | Integer 1–7, paired with the defective receipt-window field, or unspecified |

The existing promise identity, revision, category and literal English/Arabic fields
are retained, without a renamed identity, inferred category or replacement text.
The new names distinguish receipt windows from covered resolution duration; no
generic `days` member or text-derived reason is substituted. The new fields do
not turn a category label into evidence that a product qualifies for a legal
category or exception.

The assigned upper day bound matches the positive signed-32-bit period
representation in `LOCAL-RETURN-RIGHTS-PUBLICATION` §Version-one public wire
boundary, lines 86–90. This candidate does not select a legal upper period.
A different engineering width needs a versioned clarification before these
bound vectors are executed.

## 2. Presence and validation

For authoring input, a missing member and a null member mean unspecified. Neither
means zero, unlimited, a default statutory period, a denial, or permission to
derive a period from another field. The following presence table is exhaustive
after missing/null normalization; `C`, `D` and `R` mean specified valid values of
the three fields in the order above.

| C | D | R | Expected authoring outcome |
| --- | --- | --- | --- |
| No | No | No | Valid literal-only original promise; all new output members omitted |
| Yes | No | No | Valid change-of-mind-only explicit promise |
| No | Yes | Yes | Valid defect pair; no inferred change-of-mind period |
| Yes | Yes | Yes | Valid explicit values for both reasons |
| No | Yes | No | Reject; incomplete defect pair |
| No | No | Yes | Reject; incomplete defect pair |
| Yes | Yes | No | Reject; incomplete defect pair |
| Yes | No | Yes | Reject; incomplete defect pair |

Validate the pair even when the other reason is valid. Negative, zero, below-minimum,
fractional, wrong-typed and out-of-range values are refused. No coercion from a
string, boolean, array or object is allowed. A null paired with a specified
counterpart is an incomplete pair and is refused. Null in both defect members is
unspecified, and both are omitted from canonical output.

Failures create no new original signed promise or completed capture descriptor,
and do not mutate an earlier original promise, signature, descriptor or policy
identity. Any audit/refusal recording must follow the pre-existing host boundary;
this candidate does not invent a durable refusal producer or external result code.
Authoring/capture of these documentary fields alone creates no sale, return claim,
entitlement consumption, stock, tender, refund, drawer movement, customer balance
or physical action.

## 3. Literal terms and category are documentary

English/Arabic terms retain their exact code points under the existing host's
literal-text contract. Digits, dates, apparent deadlines, the words "return" or
"defect", embedded JSON-looking fragments, Arabic numerals and contradictory
prose do not populate or modify any new structured field. This candidate performs
no textual consistency or legal interpretation check. It does not erase the
literal terms when explicit values are supplied.

The original category is retained exactly, including significant code spelling
and leading zeros allowed by its existing contract. This extension adds no
wildcard category, category default, category classifier or category migration.
An apparently ordinary-retail category with no explicit periods remains
unspecified. An apparently exceptional category does not, by itself, prove
exception applicability or suppress a defect/merchant-fault remedy.

Authority: company-policy §5, lines 65–80; blueprint §2.1, line 41 and §4.3,
line 130; publication scope, lines 3–6 and §Published definition, lines 36–40.

## 4. Canonical scalar and compatibility obligations

New specified day values are JSON integers, with positive canonical decimal
spelling: `14`, `30`, `7`, not quoted strings, fractions or exponent spellings.
New unspecified members are absent, never written as JSON null. No alias, duplicate
new member or alternate casing supplies a new value. These are member/scalar
requirements, not a fabricated whole-host signing format.

Original domain identities use the blueprint's canonical lowercase UUID contract.
Original revisions remain decimal JSON strings for nonnegative bounded 64-bit
values, including `"9007199254740993"` and `"9223372036854775807"`. They do not
become JSON numbers when the new integer day fields are added. Identity and
revision retention must be exact; the extension adds no clock-based identity
or policy ordering rule.

When all new values are unspecified, the same original input must encode exactly
as the pre-extension format did, using the original member order, scalar
rules, literal escape rules and signature wrapper. A retained signed source is
not re-encoded merely to satisfy this assertion: its exact original bytes must
survive. A compatible reader may expose an unspecified in-memory extension while
preserving the original encoded representation and original hash/signature.

No existing literal-only promise is backfilled from current rights, a later promise,
category names, quoted words or legal baselines. Old readers and operation-result
formats remain available under the original versioned compatibility contract.
An unsupported participant must not silently drop explicit values and continue
as though it captured the full new promise. Exact version/capability negotiation
remains U-HOST.

The canonical position/order of newly present members in the original host, raw
signed-null reader acceptance, signing domain and complete envelope remain
U-HOST/U-RAW-NULL/U-SIGN. The strict canonical representation of the separate
RETURN_RIGHTS publication is not transplanted into another purpose. In particular,
its rule nulls do not authorize adding null members to this original promise.

Authority: blueprint §§2.1/2.2, lines 31–42/50–54 and §10, lines 389–393;
publication §§Version-one public wire boundary/Authority, lines 65–67, 96–113.

## 5. Original signed source and capture preservation

For a valid explicit original promise, the original signed publication material
retains all present day fields, identity/revision/category and literal terms. A
quote-capture descriptor of that original promise retains those same values and
the correct original source identity. A current bare policy pointer or a newer
revision is not a replacement for the captured content.

Once captured, later mutation of an authoring input, creation of a newer promise,
activation of shorter/longer later documentary rights, retry, restart or supported
restore must not rewrite the original content or its retained signed source.
If a newer original promise is legitimately authored, a new capture may refer
to it under the existing host rules; earlier captures still retain their original
version and values. Missing/corrupt original source evidence is unavailable/pending,
not permission to reconstruct it from the current policy.

For the frozen numeric fixture, original values are change of mind `45`, defect
receipt `60`, defect resolution `3`. Later values `14`, `30`, `7` cannot replace
them. Later values `90`, `90`, `1` also cannot rewrite the original. These examples
freeze preservation, not a min/max-combination eligibility formula.

The capture's semantic operation identity includes explicit day values when present.
An identical original-operation retry recovers the same original result; changing
one value under that operation is a semantic conflict. An atomic capture/update
race may expose one complete permitted original version, never a mixture of
identity/revision/text/category/days from different sources. The original host's
actual authoring/capture transaction boundary and exposed errors remain U-SIGN.

Authority: company-policy §5, lines 80–84; operational §8.1, lines 198–202;
blueprint §§2.2/3/5.1/5.2/10, lines 52/76/274/279–283/391–393;
RET-01/09/13; publication §Authority, lines 128–138 and activation scope, lines 3–6.

## 6. Explicitly unbound legal and operational meaning

This candidate does not choose whether a receipt window counts elapsed 24-hour
periods or local calendar days, whether receipt or claim day is included, the
cutoff hour, the resolution start event, DST/timezone conversion, extensions,
tolling, warranty or continuing-rights precedence. It emits no calculated legal
deadline. Order creation, quote time, signing time, policy-source access date and
fiscal date never substitute for actual customer receipt evidence.

A structured duration is documentary data, not proof of the customer's received
quantity/time/timezone, original sale/portion, unused entitlement, actual category
classification, verified exception, inspection, approved remedy, or physical
refund. Literal-only originals remain retained and unqualified; missing evidence
must not become a blanket denial or positive qualification. Current lawful rights
remain separate and are not erased by the original promise's missing or elapsed
commercial period.

Authority: company-policy §5, lines 65–82; operational §8.1, lines 198–210;
RET-11/12/13; publication §Authority, lines 132–138; activation scope, lines 3–6.

## 7. Frozen verification and permissible wiring

Cases and fixture values in this directory freeze v1 semantic inputs, member
representations, assertions and expected outcomes. No application execution has
occurred. An executor may bind the fixture roles to real production constructors,
codec/storage/capture paths and admitted communication without weakening these
oracles. It must inspect independent read views and retained source bytes for
preservation, not only the command's own response.

U-HOST and U-LEGACY-GOLDEN prevent claiming complete whole-wire compatibility.
U-SIGN prevents claiming a new signing/permission ceremony. Resolving them needs
assigned behavior-only material and a separately versioned fixture/profile before
execution. U-LEGAL/U-JOIN cannot be filled by implementer convention.

Authority: independent test-design rules §§Permitted design inputs/Required test
specification; OWNER-DIRECTIVE §Test-design separation; quality-plan §§3/5/7/9/10;
OWNER-DEVICE-VERIFICATION, lines 6–26.
