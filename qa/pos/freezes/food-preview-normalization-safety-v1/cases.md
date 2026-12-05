# Cases — FOOD preview normalization safety v1

Every case and variant is **NOT_RUN**. Exact transforms are in fixtures.json.
There is no implementation-derived oracle or successful application execution.

## Base and exact transform boundary

C_CREATE/C_ADD are byte copies from the **existing** public typed Create/Add codec
using the preserved FAR fixture. Preview encoding remains those exact bytes.
Existing codec output is the canonical binding, never an invented wrapper JSON.
A separate token view constructs mutations; the production preview normalizer
cannot generate its own expected output. Independent SHA-256 hashes canonical
bytes. Each mutation resets to C. No valid Create/Add/Send is submitted.

JSON_WS uses only bytes 20/09/0a/0d: prefix/suffix that four-byte sequence and insert
it after {, [, colon or comma punctuation outside quoted strings. Token/string bytes
stay unchanged; positive payload must fit the existing 16384-byte limit. Quoted
string escaping is tracked independently when constructing input, including escaped
quotes/backslashes. Non-JSON whitespace is not formatting.

Every rejected/query action has ZERO order/line/recipe/quote/stock/reservation/issue/
task/payment/cash/business-result/outbox deltas. Common byte assertions alone cannot
prove durable effects; actual Master/storage cuts remain required and UNBOUND.
No missing authentic source, current authority or saved-work guard is waived.

## FPN-V1-01 — valid formatting gives exact canonical bytes

**Variants:** CREATE-JSON-WS, ADD-JSON-WS. **Layer:** common/public normalizer+codec.

Apply JSON_WS to the canonical Create and Add. Fresh preview normalization returns
exact original C; fields/typed numeric values/list order/notes remain identical.
Repeat normalization: the exact same C results. The decoded genuine Available
requestDigest, if its real boundary is bound, is independent SHA-256(C), never the
raw whitespace-expanded digest. No whitespace is removed from inside strings.

## FPN-V1-02 — malformed/raw/bound input refuses without repair

**Variants:** SPLIT-NUMBER, SPLIT-NULL, TRAILING-COMMA, MISSING-COMMA,
UNTERMINATED-STRING, INVALID-ESCAPE, UTF8-BAD-CONTINUATION, UTF8-OVERLONG,
NONJSON-NBSP, NONJSON-VT, RAW-OVER-BOUND, ITEM-NOTE-OVER-BOUND,
ESCAPED-CONTROL-NOTE, REVISION-CONTENT-SPACE. **Layer:** common/public raw boundary;
real protocol size/UTF-8 rejection remains separate required acceptance.

Replace expectedOrderRevision value with raw 1 0, or the second portion lineId value
with raw n ull: both are invalid JSON tokens. Refuse; do not join tokens into 10/null.
Delete the portion-separating comma, add a trailing comma, remove the first item's
closing note quote, or replace its note with raw JSON string containing illegal
backslash-q: refuse without adding punctuation, closing strings or sanitizing escapes.

Replace the first note-content ASCII n byte by hex c328 or c0af. Each is malformed
UTF-8, not an allowed replacement-character string; refuse before success. Prefix
UTF-8 NBSP c2a0 or vertical-tab 0b outside JSON: refuse without treating them as
format whitespace. Pad raw C with leading ASCII spaces to exactly **16385 bytes**:
refuse even though trimming could produce a short canonical request.

Set raw note to exactly 241 ASCII x characters or JSON escape keep\u0001: refuse
without clipping/removing controls. Replace canonical revision string with "7 ":
refuse the noncanonical numeric string rather than trimming/coercing it to 7.
No normalized payload, fabricated typed request, partial price or zero-success
projection is emitted. Every variant preserves all business state.

## FPN-V1-03 — fields, note content, list and values survive

**Variants:** UNKNOWN-FIELD, REQUIRED-FIELD-MISSING, STRING-CONTENT,
LIST-ORDER, NUMERIC-VALUES. **Layer:** common/public normalizer+codec.

Add unknown forgedActorId or remove required expectedOrderRevision: refuse, never
drop the unknown field or fill 7 from context/defaults. No claimed actor is authority.

C_NOTE has the exact frozen note with embedded quotes/backslash, doubled/trailing
ASCII spaces, U+00A0 between no/salt and Arabic content. JSON_WS(C_NOTE) normalizes
to C_NOTE, not the original note. Code points and supplied string content remain
exact; no trim/Unicode-space collapse, escaping damage or note deletion.

C_REVERSED reverses the two portions and retains their common line anchor as a batch
member; normalization returns C_REVERSED preserving supplied order. C_VALUES has
expectedOrderRevision **8** and both quantities **2**. Normalization returns those
values exactly; never rebase/clamp to original 7/1. Their canonical SHA-256 digests
differ from C_ADD. Typed validity here is not current revision/source authorization
or a promised price; the genuine Master remains responsible for fresh checks.

## FPN-V1-04 — existing strict codec and saved/history bytes stay stable

**Variants:** CANONICAL-COMPATIBILITY, HISTORY-FORMATTING-UNBOUND.
**Layer:** common strict decoder; durable preservation needs real integration.

Existing strict decode continues accepting untouched C_CREATE/C_ADD, with
encode(decode(C)) byte-equal C. It continues refusing all malformed FPN-V1-02 inputs
and the unknown/missing-field inputs in FPN-V1-03. Fresh preview normalization must
not rewrite saved/mutation/history request bytes, digest/operation identity or
historical expected values. Compare actual preserved canonical bytes independently
before/after a real preview; no saved business operation is executed in this design.

No explicit prior public formatting-only history policy was supplied. Its acceptance
or refusal remains **UNBOUND / NOT_RUN**; never invent either policy from current
preview behavior. Bind a genuine preserved fixture and existing public rule before
asserting that historical variant. A missing required fixture does not pass.

## Requirement map and limits

| Public input / section | Cases | Frozen requirement |
| --- | --- | --- |
| FAR public-contract.md: selection codec/digest and strict UTF-8 JSON | FPN-V1-01..03 | Existing typed canonical bytes, JSON whitespace only, no coercion/unknown keys/list sorting |
| FAR public-contract.md: note/quantity/byte bounds | FPN-V1-02/03 | 240-note/16384-byte bounds, no controls or numeric/string repair |
| FAR cases.md / requirement-map.md: FAR-V1-01/06/07 | FPN-V1-01..04 | Canonical profile, genuine protected result and zero effects; saved work remains separate |
| Original POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md §2.1 | FPN-V1-02..04 | Canonical decimal strings, exact values, versioned hash and historical identity |
| Original POS_TEST_AND_QUALITY_PLAN.md §9 Q-SEC-07; §3 | FPN-V1-02..04 | Malformed/oversized/partial/duplicate-field safety, genuine layer distinction |
| OWNER-DIRECTIVE.md: independent frozen tests and real production verification | All | Requirements-only oracles, NOT_RUN/UNBOUND never PASS |

Original paths resolve under qa/pos/requirements/original; FAR paths under
qa/pos/freezes/food-advisory-route-independent-v1. Required shared JVM/native targets
and real native Master/client/SQLite/RPC paths stay individually NOT_RUN. N1/N2 are
local baselines; N4 raw/truncated delivery applies to real boundary binding. Central
remains deferred. This small freeze does not complete a whole scenario/gate, full
FOOD workflow, saved/history/RPC/native platform or owner acceptance.
