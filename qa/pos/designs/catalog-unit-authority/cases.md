# Local unit authority — twelve candidate groups

Version: **candidate-v3, not frozen**. All groups and their variants are **NOT_RUN**.
U denotes the assigned [public contract](../../contracts/LOCAL-CATALOG-UNIT-AUTHORITY.md);
original requirement aliases and gates are in [requirements-mapping.md](requirements-mapping.md).
Fixtures are in [fixtures.json](fixtures.json); symbolic keys outside the specified
canonical wire fixture are specification labels, not proposed DTO fields or APIs.

## Observation and layer rules

For rejection, active publication/definitions, existing immutable history, stock,
reservations, inventory value, sales, supplier obligations and cash have zero business
delta. Safe original rejection/audit/result bookkeeping may remain. Preview or snapshot
reads create no original, signing retry or activation. Preserve actor and operation
identity on every actual mutating boundary.

L1-V is public value/codec behavior. L1-A is isolated authority validation against
explicit controlled history inputs. L2 is actual durable production storage from a
fresh connection. L3-N is the original native owner's real history/snapshot boundary;
L3-M is protected same-device/admitted-client current Master command/read behavior.
L4 is the real workflow; L6 is physical lifecycle/peripheral verification. These are
separate run records; L1 success never proves native history or a production command.

N0 is the baseline; N1/N2 are WAN outage with healthy local Master and optional standby
absent/present; N3 is client/Master partition; N4 is duplicate, stale, lost-response or
concurrent delivery; N5 is restart/storage failure; N6 is stale/retired authority; N7
is incomplete, conflicting, delayed or revoked history/configuration. Applicable L2
drivers and L3-M roles on Windows, macOS, Android, iPhone and iPad remain required.
Do not claim physical iPhone/iPad, actual power loss or any native driver from L1 data.

## CUA-01 — exact immutable unit meaning at the public value boundary

**Source:** U Signed definitions and compatible values; D §2.1, §4.3; A CAT-03/08.  
**Layer/profiles:** L1-V; direct malformed decode variants where a public reader is bound.  
**Fixtures:** F-CUA-UNIT-VALUES, F-CUA-IDENTITIES.

Construct independent CatalogUnit values with each specified dimension COUNT, MASS,
VOLUME, LENGTH, AREA and DURATION and scales zero/six. Preserve exact canonical
lowercase UUID, code fields, dimension and maximumScale. Empty/noncanonical/uppercase
UUIDs and scales -1/7 are rejected; a valid UUID alone grants no authority.

For EXACT_V1, `000012`, ` g ` and `G` retain exact original/key text. Do not trim,
case-fold or turn the leading-zero string into a number. Different original/key text
is invalid. Accept the one-UTF-16-unit and 256-unit boundaries, including 128 paired
U+1F600 scalars (256 UTF-16 units). Reject empty text, 257 UTF-16 units and unpaired
high/low surrogates. Returned/captured value fields cannot acquire a different meaning
through a caller mutation; completed original immutability is additionally CUA-05.
These independent values are not an authority registry assembled from conflicting IDs.

## CUA-02 — positive signed-64 ratios, exact revision and endpoint identity

**Source:** U Signed definitions and compatible values; D §2.1.  
**Layer/profiles:** L1-V; canonical rate reader binding is recorded independently.  
**Fixtures:** F-CUA-RATES, F-CUA-CONVERSION.

Positive component construction 24/2 yields reduced canonical `12/1`; 1/3 remains
`1/3`; MAX/MAX yields `1/1`, where MAX is 9223372036854775807. Reject zero/negative
components, including -12/-1 despite its positive mathematical quotient, and a
component 9223372036854775808. At a canonical wire boundary do not admit `24/2`,
`12/01`, `+12/1` or whitespace-padded spelling as the signed canonical `12/1`.
Construction normalization is separate from accepting noncanonical signed bytes.

Preserve conversion ID, source/target IDs, revision and nullable evidence ID exactly.
Revision zero and MAX are valid nonnegative value boundaries; -1 or MAX+1 is invalid.
Source and target must be different. Target-to-publication-base and exact product
binding are contextual admission checks in CUA-07/10; no label can infer them.

## CUA-03 — independently fixed legacy bytes and authenticated extension content

**Source:** U Canonical publication fixture contract and compatible values; D §10.  
**Layer/profiles:** L1-V; new/strict-old reader subruns remain separate.  
**Fixture:** F-CUA-CODEC.

Encode the fully specified simple legacy publication with absent returnPromise and
absent unitDefinitions. Output must equal `legacyCanonicalUtf8` byte for byte: exact
prefix, one LF, defined compact field order/defaults, no terminal LF and neither
absent field. A new reader reads it with unknown unit authority; it does not inject
COUNT, inherited definitions or an empty registry. Re-encoding retains every byte.
`catalogRevision` and `skuRevision` are exactly the canonical decimal JSON strings
`"1"`, preserving numeric value one. Numeric tokens, objects, leading-zero strings
and exponent strings are not interchangeable canonical Revision wire values.
`quantityScale` remains an integer token, and flags remain JSON booleans.
Publication SKU `code` is exactly the plain JSON string `"000012"`, not a nested unit
`Code` object or a number. Preserve its leading zeros and existing 1–96 visible-ASCII
grammar; unit-definition code follows the separate exact UTF-16 `Code` contract.

Encode the sibling value with its one specified unit definition. Output equals
`extendedCanonicalUtf8` exactly, with unitDefinitions after legacy fields and the
declared unit/Code member order. An explicitly present empty list encodes
`unitDefinitions:[]`; it is not field absence or proof of resolved base authority.
New definition-dependent production admission with an unresolved required base
definition is refused; codec acceptance of the empty list cannot authorize it.
Changing the unit's maximumScale changes signed canonical content; unsigned hints
cannot substitute it (actual rejection CUA-10). A strict old reader must retain old
publication readability; it is not required to accept this extension.

Reject unknown fields or invalid values in a bound reader. The fixtures are literal
independent golden inputs, not `canonicalPublication` output used to bless itself.
Sibling codec values are not permission to upgrade a previously used legacy raw ID.

## CUA-04 — snapshot unavailable states and read-only native ownership

**Source:** U Read-only native snapshot boundary; D §1, §3; A REL-04.  
**Layer/profiles:** bounded read-boundary assertions, separately L3-N actual native owner;
N0/N5/N7.  
**Fixture:** F-CUA-SNAPSHOT.

`currentCompletedSnapshot()` and its equivalent trust read are unavailable/null
initially, with absent ledger, after a failed refresh or while an original signing
intent is unresolved. Repeating either read never signs, retries that intent, creates
an original, acknowledges it as completed or activates the branch. The original intent
and existing completed originals remain unchanged. No employee-supplied object can
become an original-native-owner snapshot.

After a successful complete native refresh with resolved originals, a present snapshot
has the exact company/root identity, nonnegative observed generation and immutable
completed original outputs from the fixture. Returning a present empty accepting
registry for a failed/missing/uncertain read is invalid. A bounded controlled boundary
run is not real native persistence/read verification.

## CUA-05 — defensive snapshot lists, proposal content and signature buffers

**Source:** U Read-only native snapshot boundary and signed definitions.  
**Layer/profiles:** bounded snapshot integrity, separately L3-N real native read; N0/N7.  
**Fixtures:** F-CUA-SNAPSHOT, F-CUA-CODEC.

Obtain snapshot S1 at fixture generation seven. Attempt to clear/replace its returned
completed-publication list, alter nested unit-definition lists, replace proposal
content or alter returned signature/content buffers, wherever those representations
are publicly mutable. A mutation may be refused or affect only a copy. A second read,
without any owner/history change, still contains the original company, root and generation,
proposal, action/key IDs, units and exact signature/content bytes. Native retained
data and previously completed original bytes cannot change through caller access.

After the actual owner advances or becomes unavailable, S1 still describes its old
immutable content but cannot prove current history/permission for a new operation.
No getter mutation, reconstruction or employee hint can promote S1 to fresh authority.

## CUA-06 — both complete histories are required; legacy meaning is not invented

**Source:** U Authoritative admission and immutable history; D §3, §4.1, §5.2; A CAT-08/09.  
**Layer/profiles:** L1-A isolated admission; separately L2/L3-N/L3-M actual histories;
N5/N7.  
**Fixture:** F-CUA-HISTORY.

With complete authenticated native history N1/N2 and durable activated history A1,
the otherwise valid successor is eligible under the specified checks. Independently
remove/unavailable/truncate either required history, leave unresolved original intent,
use a wrong company/root, or present conflicting native/activated facts. Refuse new
definition-dependent admission; do not reinterpret those states as a complete empty
registry. The existing active A1 and receipt R1 stay unchanged.

A captured good snapshot followed by failed refresh cannot admit the successor using
the old completeness result. An authenticated legacy original L0 lacks definitions
for raw unit ID U-legacy; proposing COUNT (or another dimension) for that already-used
raw ID is refused. L0 bytes and existing historical quantities remain unchanged.
This guard does not invent a dimension or revoke separate legacy base-only/history
continuity. Company-local completeness is not company-global identity allocation.

## CUA-07 — defined meaning and conversion versions are immutable

**Source:** U Authoritative admission and immutable history; D §4.3, §10; A CAT-02/08/09.  
**Layer/profiles:** L1-A; separately L2/L3-N/L3-M admission; N4/N7.  
**Fixtures:** F-CUA-HISTORY, F-CUA-MEANING.

Against authenticated prior definitions, reject the same unit ID with a changed code,
dimension or maximumScale. Reject an already-used normalized code naming a different
unit ID, even if its proposed dimension/scale look compatible. Reobserving exactly
the same meaning in a valid historical/successor original does not create a conflict.

Existing conversion C1/revision 1 binds product A, carton→piece and 12/1. Reject a
revision-1 rate of 10/1, changed product or changed endpoint. Properly approved future
revision 2 retains that product/endpoints and may use 10/1. Reject source=target,
unresolved base/source IDs, target different from the publication base, SKU precision
above its base-unit precision or a stale/incompatible predecessor/version. Acceptance
requires all other signature/scope/history/permission checks, not numeric validity alone.
Original R1 remains 24 pieces at conversion revision 1; future version does not rewrite it.

## CUA-08 — signed Quantity values and exact same-dimension conversion

**Source:** U Quantity and authoritative admission; D §2.1; A CAT-03/08, STK-05.  
**Layer/profiles:** L1-V/L1-A; separately current production use in CUA-11.  
**Fixture:** F-CUA-QUANTITIES.

Quantity values retain exact unitId, signed scaled-64 integer and scale 0–6. MIN, zero
and MAX are valid signed storage values; business-input zero/negative remains rejected.
Reject scale -1/7 or a scaled integer outside [-9223372036854775808, 9223372036854775807].

For authenticated MASS definitions gram (maximumScale 3)→kilogram (6), 1125 grams at
1/1000 is exactly 1.125 kg; 0.001 grams is exactly 0.000001 kg. Input 0.0001 grams
exceeds source precision and is refused. For a MASS portion (source precision zero)
at 1/3, three portions give exactly one kg; one portion is not representable within
destination scale six and is refused without posting 0.333333. The ratio itself is
not invalid merely because some quantities are unrepresentable. Input 0.3 portions
is refused for source precision even though its mathematical result is exactly 0.1 kg.

For COUNT scale zero and rate 2/1, scaled input 4611686018427387903 gives exact
9223372036854775806; input MAX would produce 18446744073709551614 and is refused as
destination overflow. Never wrap, saturate, round or use floating tolerance. A quantity
whose unitId differs from the conversion source is refused. Reference destination
scaled values in the fixtures are arithmetic oracles, not an invented output
normalization policy; every accepted returned Quantity must have the exact expected
value, correct target ID and permitted scale.

## CUA-09 — an evidence ID does not authorize cross-dimension admission

**Source:** U Authoritative admission and immutable history; C §6; D §4.3; A CAT-03/08.  
**Layer/profiles:** L1-A; separately L2/L3-N/L3-M actual retained evidence; N0/N7.  
**Fixture:** F-CUA-EVIDENCE.

Propose litres→kilograms at 4/5 with no evidence, an evidence ID alone, another
product's retained evidence, wrong endpoints/rate or unbound applicable conditions.
Refuse admission; no unit inference, universal kg/litre rule or signature-only bypass.
Keep active catalog, historical snapshots, stock and money unchanged.
Real retained evidence must bind the exact product, endpoints, rate and conditions
before this cross-dimension path can be admitted. This supplement asserts the negative
fixtures; it does not convert the broad required evidenced mass/volume workflow into
an excluded feature or claim that positive workflow implemented.

## CUA-10 — actual atomic activation rechecks current Master authority

**Source:** U Authoritative admission and verification boundaries; C §1; D §4.1, §5.2–5.4;
A CAT-08, CFG-05; T Q-DB-03, Q-SEC-06/09.  
**Layer/profiles:** required L2/L3-N/L3-M, separately L4; N0/N1/N2/N4/N5/N6/N7.  
**Fixture:** F-CUA-ACTIVATION; production command/result/read projections **UNKNOWN**.

Given genuine completed native N2 with unit definitions inside its authenticated
canonical publication, complete histories, compatible predecessor and current
admitted device/employee/session with CATALOG_ACTIVATE/ADMINISTER, activate A2 durably.
A fresh authoritative read has future conversion revision 2 at 10/1. Existing stock
24, inventory value EGP 48, receipt R1 at 24/revision 1 and cash zero do not change.
Application result and active persisted content agree; draft/UI intent is insufficient.

Independently reject missing current grant, revoked/expired session, disabled employee,
unadmitted device, wrong company/branch, stale/retired Master, invalid signature,
unsigned appended definitions, conflicting/incomplete dependencies or changed content
under the existing signature. Signature/company-head approval does not grant employee
activation. Recheck activated permission/history at the serialized commit, not only
when showing a button. Pre-commit failure leaves A1 and all business state; no mixed
active definition/history/result commit is permitted. Actual durable/native/RPC
evidence remains unrun even if isolated validator variants pass.

## CUA-11 — actual current use sees one fresh consistent authority history

**Source:** U Authoritative admission and verification boundaries; C §3; D §5.2;
A CAT-02/03, STK-05; T Q-RES-01, Q-SEC-06/09.  
**Layer/profiles:** required L2/L3-N/L3-M and L4; N0/N1/N2/N4/N7.  
**Fixtures:** F-CUA-ACTIVATION, F-CUA-CURRENT-USE; current-use binding **UNKNOWN**.

After A2, actual newly admitted definition-dependent use of two cartons uses exact
product/endpoints/revision 2 and gives 20 pieces; A1 gave 24. A saved client conversion,
labels or old snapshot cannot supply current authority. If current required history
is unavailable/conflicting after failed refresh, refuse a new definition-dependent
operation rather than using old completeness. Legacy base-only/history continuity and
previously committed results are separate and are not silently reclassified.

Race A2 activation against a new current-unit operation: only an identified serial
result is valid—24 at active A1, or 20 at active A2. An explicitly stale expected-version
request may be refused if that bound public command requires it; do not count an
arbitrary failure as a valid race. No mixed product/unit/rate/version or accepting
registry assembled from different history generations is valid. Recheck policy at
the actual commit; preserve any earlier permitted committed result unchanged.
Real quote/collection/sale effects and the protected 12/EGP-60 snapshot remain the
broad CUP-09/13 obligations, not a passing pure quantity helper.

## CUA-12 — lost reply and restart recover the original activation without signing

**Source:** U Verification boundaries and native snapshot boundary; D §5.2–5.3, §7–8;
A REL-04/08; T Q-DB-02/03/04, Q-RES-02/09.  
**Layer/profiles:** required L2/L3-N/L3-M, L4 recovery; L6 physical shutdown separate;
N3/N4/N5/N7.  
**Fixture:** F-CUA-ACTIVATION; operation/result recovery binding **UNKNOWN**.

Use stable operation O2 and original actor for A2. Interrupt before business/result
commit: A1 remains, no successful activation or business delta. Independently interrupt
after A2 durable commit but before response: client keeps O2 as unknown/pending, and
an authorized fresh-process lookup/retry of O2 returns the original A2 result. There
is one logical activation with the same content, actor, native original action/key IDs
and signature; no new signing intent/original is created to resolve a lost reply.
Stock 24/value EGP 48/cash zero and R1 at 24/revision 1 stay unchanged.

Duplicate same payload returns the same result. O2 with changed semantic publication
content is rejected without replacement activation. Restart retains durable activated
history/results; initially unavailable native snapshot does not authorize new
definition-dependent operations until a complete refresh, nor require re-signing or
re-activation of A2. Previously committed authorized result recovery remains distinct.
Preserve journal/audit/outboxes with the committed result. None of this follows from
an immutable value, codec, in-memory authority check or a completed snapshot getter.
