# Frozen candidate cases — structured original promise v1

Every case starts `NOT RUN`. A listed `UNBOUND` prerequisite is not a pass or an
authorization to choose a host/legal rule. The fixture names refer to
[fixtures.json](fixtures.json); technical assertions refer to numbered sections
of [CONTRACT.md](CONTRACT.md). This is a specification, not executable evidence.

## Shared fixture and assertion rules

The base fixture contains synthetic original identity, revision, category and
English/Arabic terms. Those are semantic roles, not invented host field names.
The three new extension member names are exact public names. An executor binds
base roles to the existing original promise inputs and does not alter their values.

For successful data cases, assert the exact listed new values, absence of every
unspecified new member, and exact equality of each base original role. Do not
search raw JSON text to detect members: literal terms may themselves contain the
new field names. An integer day is distinct from a revision string.

For every rejected case, assert: no new completed signed original or captured
descriptor; original signed bytes/source identity, earlier descriptor and its
values unchanged; no sale/claim/return/entitlement/stock/tender/refund/drawer/balance
or physical-action effect. The existing audit/refusal policy is not overridden.
For pure L1 rejection this means no produced valid value/signed material; L2/L3
assert these results through independent committed reads.

For publication/capture success, the documentary record itself may be created
under its existing authorized boundary; the same listed business-effect deltas
are all exactly zero. This candidate does not execute a sale or return merely
to demonstrate these fields.

## Data validation and member representation

| Stable ID | Fixture, input/action | Exact observable assertion and expected result | Layer; variants | Original mapping |
| --- | --- | --- | --- | --- |
| RSP-V1-D01 | `F-BASE` + `V-ABSENT`; author original promise without new fields | Valid original value. All three new members absent. Identity, revision `"5"`, category `007.RETAIL`, and both literal strings exactly retained. No 14/30/7 defaults. No qualified-return result. | L1; shared JVM/native targets | RET-13; blueprint §4.3:130; Q-SEC-07 |
| RSP-V1-D02 | `V-NULL`; author with three explicit null input values | Same semantic outcome as D01; canonical output omits all three new members, while original members are retained unchanged. This does not bind raw already-signed-null acceptance. | L1; U-RAW-NULL for signed reader | RET-13; CONTRACT §§2/4; Q-SEC-07 |
| RSP-V1-D03 | `V-CHANGE-MIN` (`14` only) | Valid; change-of-mind member is integer `14`; both defect members absent. No inferred defect receipt or resolution period. | L1 | RET-11/13; company-policy §5:67/80; publication:86–90 |
| RSP-V1-D04 | `V-DEFECT-MIN` (`30`,`7` pair only) | Valid; defective receipt integer `30`, resolution integer `7`; change-of-mind member absent. No inferred change-of-mind period. | L1 | RET-11/12/13; company-policy §5:65–80 |
| RSP-V1-D05 | `V-ORIGINAL` (`45`,`60`,`3`) | Valid; retain exact integer values `45`,`60`,`3` with the exact original base roles. No rounding, conversion or literal rewriting. | L1 | RET-13; blueprint §4.3:130 |
| RSP-V1-D06 | `V-MAX-DAYS`; author `2147483647`,`2147483647`,`1` | Valid within the assigned signed-32-bit day representation. Canonical numeric members have exact decimal digit spelling; original revision remains a string. No date arithmetic or duration-to-milliseconds overflow operation is performed by capture. | L0/L1; CONTRACT §1 | Q-SEC-07; publication:88–90; blueprint §2.1 |
| RSP-V1-D07 | Every `P-*` presence vector, including null counterpart variants | Exactly the vector's `VALID`/`REJECT` outcome. Valid output contains exactly the listed specified fields; invalid defect pairing refuses the whole promise, even when change of mind is valid. | L1; exhaustive presence matrix | RET-13; CONTRACT §2; Q-SEC-07 |
| RSP-V1-D08 | Every `I-C-*` invalid change-of-mind vector | `13`, `0`, `-1`, and `2147483648` all reject. No lowering to 14, clearing to null, clamping, partial acceptance or writes. | L1 + actual authoring L2/L3 where exposed | RET-13; company-policy §5:67/80; Q-SEC-07 |
| RSP-V1-D09 | Every `I-D-*` invalid defective receipt vector, with resolution `3` | `29`, `0`, `-1`, and `2147483648` all reject. Resolution alone is not retained and no valid original is produced. | L1 + actual authoring L2/L3 | RET-11/13; Q-SEC-07 |
| RSP-V1-D10 | Every `I-R-*` invalid resolution vector, with defective receipt `60` | `0`, `-1`, `8`, and `2147483647` all reject. No expanding the covered resolution period to fit a newer policy and no discarding the supplied receipt field. | L1 + actual authoring L2/L3 | RET-11/13; company-policy §5:67/80; publication:86–90 |
| RSP-V1-D11 | `I-TYPE-*` in each of the three new slots; other slots use valid pairing values | Quoted digit strings, boolean, array, object and fractional values with otherwise-valid magnitude reject; null follows D02/D07 rather than coercion. No textual parsing. | L1; L3 malformed request where exposed | Q-SEC-07; blueprint §2.1:34–44 |
| RSP-V1-D12 | `M-*` exact member spelling vectors | Canonical emitted specified members use the exact names and integer spellings shown. Unspecified members are omitted. Duplicate new members, alternate-name aliases and alternate scalar spellings cannot be silently accepted as canonical equivalents. Full host refusal/error/position is U-HOST; no whole-envelope PASS is inferred. | L0/L1; raw signed host U-HOST | Q-SEC-07; blueprint §§2.1/10; publication §Version-one public wire boundary |
| RSP-V1-D13 | `F-REVISION-*`; valid original ID; `V-ORIGINAL` | Revisions `"0"`, `"9007199254740993"`, `"9223372036854775807"` preserve every digit as strings. Numeric revision, negative, leading-plus/zero alternate spelling and overflow are not silently coerced into a valid new original. Existing historical bytes still follow C01/C02. | L0/L1; original new-authoring scalar boundary | Q-SEC-07; blueprint §2.1:31–34 |
| RSP-V1-D14 | `F-ID-*`; `V-ORIGINAL`; new-authoring original identity slot | Valid canonical lowercase UUID is preserved. Malformed or uppercase new identity input does not create a new valid original under the blueprint scalar rule. Adding integer fields neither converts nor replaces existing IDs. | L0/L1; historical compatibility is separate | Q-SEC-07; blueprint §2.1:31 and §2.2:50–54 |
| RSP-V1-D15 | `F-TEXT-NUMBERS`; `V-ABSENT`; repeat with `V-ORIGINAL` | Literal English/Arabic code points stay exact in both runs. First run has no structured members, despite prose promising numbers/dates. Second has exactly `45`,`60`,`3`, despite differing prose. Embedded names/JSON-looking text do not create members. | L1 | RET-13; company-policy §5:65/80; publication scope:3–6 |
| RSP-V1-D16 | `F-CATEGORY-OTHER`; repeat D01/D05 without changing existing category inputs | Retain exact permitted category spelling; no inferred periods, category rewrite, universal coverage, legal exception, claim denial or automatic eligibility. The extension validates only its explicit field constraints. | L1; existing host category validity prerequisite | RET-11/12/13; company-policy §5:69–80; publication:135–138 |
| RSP-V1-D17 | Author `V-ORIGINAL`; after successful value/signed capture, mutate caller-owned input map to `V-LATER-SHORTER` and replace base text/category | Previously produced original/snapshot remains exactly base plus `45`,`60`,`3`; caller mutation cannot alter its content, original signature input or quote descriptor. | L1; genuine L2 capture in P01 | RET-13; blueprint §3:76; Q-DB-02 |
| RSP-V1-D18 | Draft successor to `V-ORIGINAL`; clear both defect fields with null, then clear change of mind; also try clearing only one defect field | New value with both defect fields unspecified is valid and omits the pair; clearing all produces unspecified extension. Clearing only one defect field rejects. Every prior original/descriptor remains `45`,`60`,`3`. No original backfill/removal. | L1; L2 if persistent drafts exist | RET-13; CONTRACT §§2/5; Q-DB-02 |

## Original signed material, capture and retained history

These cases require the genuine pre-existing original publication/capture boundary.
U-SIGN prevents inventing its domain, authoring permission or action. An accepting
verifier or substituted documentary rights publication does not satisfy them.
Only field preservation/capture behavior is being checked; native authority
qualification belongs to its separate contract and campaign.

| Stable ID | Fixture, input/action | Exact observable assertion and expected result | Layer; variants | Original mapping |
| --- | --- | --- | --- | --- |
| RSP-V1-P01 | Author and retain original `F-BASE` + `V-ORIGINAL` through existing original signed publication; capture it into an original quote descriptor | Authentic original source and resulting descriptor both retain identity, revision `"5"`, category, literals and integers `45`,`60`,`3`. Descriptor source identity is the original source, never later current pointer. Independently read retained signed bytes and descriptor. Business-effect deltas all zero. | L1 field round trip; genuine L2/L3 capture; N0/N1/N2; U-SIGN/U-HOST binding | RET-01/09/13; blueprint §3:76, §4.6; Q-DB-02/03; Q-SEC-02 |
| RSP-V1-P02 | P01 original retained; create/activate separate later documentary rights represented by `V-LATER-SHORTER` (`14`,`30`,`7`) | Original source/descriptor remain exactly `45`,`60`,`3`, original identity/revision/text/category/signature bytes unchanged. Later policy is a distinct retained input; no rewriting or selecting it as the original promise. No eligibility/composed deadline result. | Genuine L2/L3; N0/N1/N2/N7; lawful later rights setup is separate prerequisite | RET-13; company-policy §5:80; publication:132–138; activation:3–6 |
| RSP-V1-P03 | As P02, later values `V-LATER-LONGER` (`90`,`90`,`1`) | Original remains `45`,`60`,`3`. Later applicable rights are not erased, but this data capture chooses no min/max precedence formula or legal decision. No new return/refund/stock effects. | Genuine L2/L3; N0/N1/N2/N7 | RET-13; company-policy §5:78–82; publication:135–138 |
| RSP-V1-P04 | Author an allowed successor original revision `"6"`, `V-LATER-SHORTER`; capture a new quote using it after an earlier P01 capture | Earlier source/descriptor still revision `"5"`, `45`,`60`,`3`. The separately captured successor has revision `"6"`, `14`,`30`,`7` and its own genuine source identity under existing host rules. No mixture or rewriting of either. Exact successor identity/migration rules U-HOST. | L2/L3; N7; existing permitted successor prerequisite | RET-09/13; blueprint §§2.2/3/10; Q-DB-02 |
| RSP-V1-P05 | Capture an original descriptor with retained source identity/revision/category but a field set or literal from another source | Refuse mismatched source/content or hold unavailable under existing host rule. No completed descriptor with a mixed original; no overwritten prior source or business effects. Exact external result code U-SIGN. | L2/L3; N4/N7; original source binding prerequisite | RET-13; blueprint §§2.2/3/5; Q-SEC-09 |
| RSP-V1-P06 | Remove/corrupt original source after P01 in an isolated test store; leave a newer current policy available | No reconstructed original from current policy, literal parsing or defaults. Read/capture unavailable/pending under original host contract; exact earlier bytes/identity must not be overwritten. Repair/recovery policy and result code U-SIGN. | L2/L3; N5/N7; synthetic corruption only | RET-01/13; operational §8.1:202; Q-DB-02/06; Q-RES-09 |
| RSP-V1-P07 | `F-TIME`; capture `V-ORIGINAL` without actual customer receipt evidence, while order/signing/quote/source-access dates exist | Descriptor retains durations `45`,`60`,`3` as documentary data. No computed legal date, receipt time, received quantity, timezone, positive eligibility or refund authority is fabricated from those other timestamps. All U-LEGAL conventions remain unresolved. | L1; L2/L3 applicable read/capture | RET-11/13; company-policy §5:65; publication:135–138; Q-RES-12 |

## Compatibility, retries, race and recovery

| Stable ID | Fixture, input/action | Exact observable assertion and expected result | Layer; variants | Original mapping |
| --- | --- | --- | --- | --- |
| RSP-V1-C01 | `F-BASE` + `V-ABSENT`; compare same original input before/after extension with an independently frozen authentic legacy host golden | New unspecified members omitted. Every original member, field order, literal escaping, encoded bytes, signature input/domain/envelope and descriptor representation equals the frozen old bytes exactly. No invented host example. Whole-byte execution is `UNBOUND_INPUT` until U-LEGACY-GOLDEN/U-HOST is resolved before execution. | L0/L1 compatibility; L2 migration as C02 | RET-13; blueprint §10:389–393; Q-DB-02; Q-RES-13 |
| RSP-V1-C02 | Retain authentic literal-only original and quote; supported upgrade/read/restart/restore, with later explicit/current policies present | Original retained signed bytes/digest/identity and literal-only descriptor unchanged. New fields remain unspecified/omitted; no 14/30/7/45/60/3 backfill, no re-signing/upcast overwrite, no automatic qualification. Historical reader remains compatible. Golden input prerequisite U-LEGACY-GOLDEN. | Genuine L2; every production SQLite driver; N5/N6/N7; restore prerequisite separate | RET-01/13; operational §8.1:202; blueprint §10; Q-DB-01/02/08; Q-RES-09/13 |
| RSP-V1-C03 | `F-OPERATION`; P01 submit twice identically; lose committed response, retry same original operation after reconnect/restart | Exactly one original durable capture/result/source relation. Recover identical original identity/revision/literals/category/`45`,`60`,`3` and original actor; no replacement signing or new operation required. No extra business effects. | Genuine L2/L3; N1/N2/N3/N4/N5 | RET-01/13; blueprint §2.1:32, §5.1:274; Q-RES-02; Q-DB-03 |
| RSP-V1-C04 | Same operation as C03; change only one explicit field (`45`→`46`, or `60`→`61`, or `3`→`4`), or add a previously absent field | Existing original semantic-payload conflict; no adoption of changed input and no second descriptor/source. Original `45`,`60`,`3`/absence and actor retained. External host error mapping U-SIGN, but refusal/no mutation is fixed. | Genuine L2/L3; each field, N4/N5 | RET-13; blueprint §§2.1/5:32/274/279; Q-RES-02; Q-SEC-09 |
| RSP-V1-C05 | Barrier-controlled race: capture whole old revision `"5"` + `V-ORIGINAL` versus allowed update to whole revision `"6"` + `V-LATER-SHORTER` | Allowed descriptor set is exactly complete old original or complete successor according to existing transaction ordering. Forbidden: old revision with new days, new revision with old days, mixed category/literals/identity, partial pair. Already committed captures never change afterward. No duplicated business effects. | Genuine L2/L3; N4/N7; host update transaction prerequisite U-SIGN | RET-13; blueprint §5.2:280–283; Q-RES-01; Q-DB-03 |
| RSP-V1-C06 | Fail before each meaningful original capture write/commit; separate fail after commit before response; retry from fresh connection/process | Before commit: no completed original/capture/result success, prior originals unchanged. After commit: one complete original descriptor/result retained, retry returns it exactly, including all three values and actor. No partial original or duplicated effects. Existing original-source authoring boundary U-SIGN. | Genuine L2/L3; N4/N5; production SQLite driver | RET-13; Q-DB-03/04/06; Q-RES-02 |
| RSP-V1-C07 | Restart and supported protected restore of both P01 structured original and C02 literal-only original | Structured original still exact `45`,`60`,`3`; legacy still unspecified. Original identity/revision/category/literals/signed bytes, descriptor and operation identities survive to measured recovery cut. Incomplete tail is explicit; never reconstructed from newer policy or silently declared complete. | Genuine L2/L3; N5/N6; restore campaign prerequisite | RET-01/13; Q-DB-02/08/09; Q-RES-08/09/13 |
| RSP-V1-C08 | Older/incompatible participant receives a new explicitly structured promise | It must not report a successful full capture after dropping new explicit members. Exact negotiation/refusal profile requires U-HOST and new independently frozen wire fixtures. No downgrade/re-signing of the retained new source to force acceptance. | L0/L3; N4/N7; `UNBOUND` host capability | blueprint §10:389–393; Q-RES-13 |
| RSP-V1-C09 | Wrong company/branch/original source ID or changed user/session uses existing capture/read route | Existing current source/route authorization is enforced; no completed unauthorized descriptor/source disclosure or cross-scope relation. Original retained data unchanged. Original signing/authoring action and exact grant remain U-SIGN; CATALOG_ACTIVATE is not borrowed from later rights activation. | L2/L3; protected same-device + admitted RPC, N3/N7; `UNBOUND` original route inventory | CFG-05/06; blueprint §2.2:50–54; Q-SEC-04/06/09 |

## Authoring interface candidate

| Stable ID | Fixture, input/action | Exact observable assertion and expected result | Layer; variants | Original mapping |
| --- | --- | --- | --- | --- |
| RSP-V1-U01 | Existing authoring UI with original literal terms; enter D03/D04/D05; try D08/D09/D10/D07; clear as D18; use both languages | Explicit fields distinguish receipt-window days and covered defect-resolution days. Invalid input cannot produce a completed original/capture and gives an actionable validation result. Clearing is visibly unspecified; no hidden statutory defaults or numeric extraction from literal text. Original literal terms remain unchanged. Exact screen/action is U-SIGN; no native authority claim. | L4; ALL-CLIENT/CMP-ADMIN where original route belongs; Arabic/English/RTL/accessibility, resize/back/account switch; `NOT RUN`/`UNBOUND` route | T28B; CFG-08; Q-UX-01/02/03/04; Q-SEC-04 |

## Platform, network and execution accounting

- L0/L1: shared JVM and available native targets; compare scalar/member vectors
  deterministically. No platform qualification follows from one JVM result.
- L2: actual production SQLite driver and retained-original/capture path, fresh
  connection/read views. All applicable Windows/macOS/Android/iPhone/iPad master
  profiles remain distinct. Data-only fixtures create no financial transaction.
- L3: genuine protected same-device adapter and admitted client RPC where the
  original capture route exists. BASE-OFFLINE is N0/N1/N2; N3 client partition,
  N4 lost/duplicated/reordered/truncated delivery, N5 commit/restart/storage faults
  and N7 current-policy changes apply to the listed rows. Provisioned local
  capture never becomes a central service test or a new native authority ceremony.
- L4/native/physical runtime rows remain unverified until their actual run, with
  platform/minimum OS and original route profile recorded by the separate campaign.
  The minimum OS values are U-HOST, not guessed from dependency documents.
- Use barriers or saved schedules for races; no sleep/retry-until-green oracle.
  Executor outcomes distinguish `PASS`, `FAIL`, `NOT RUN`, `BLOCKED`, `UNBOUND`
  and central-deferred. No aggregate original RET-01/09/11/12/13 or Q-gate PASS
  is inferred from passing only this optional-field boundary.

Source references are resolved in [source-manifest.json](source-manifest.json).
Owner acceptance, sale/portion qualification, claim/refund execution, native
authority and central verification remain separate and unclaimed.
