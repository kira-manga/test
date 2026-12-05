# Opening supplier documentary boundary cases

Version **1.0.0**, frozen before execution. Every case and variant is **NOT_RUN**.
Exact identities, amounts, changes and byte fixtures are in `inputs-v1.json` and
`fixtures-v1.json`; their frozen values are part of this specification.

## Requirement references

| Reference | Assigned source and section | Requirement used |
| --- | --- | --- |
| R1 | `qa/pos/contracts/OPENING-SUPPLIER-DOCUMENTARY-BEHAVIOR.md`, Observable contract, bullets 1–2 | Actual original; valid UTF-8 `text/plain`, 1–4,096 bytes; exact whitespace/newlines/Unicode; unsupported or malformed input refused |
| R2 | Same contract, bullets 3 and 5 | Master-derived byte size and capture metadata; full entry, saved-intent review, authorized read and original recovery; ordered presentation preserves exact original |
| R3 | Same contract, bullet 6 | Every draft-field change withdraws confirmation; confirm/save have no financial effect; Back/cancel before submission creates no debt |
| R4 | Same contract, bullet 7 and final amount paragraph | Current authoritative purchasing/cost access; separate recovery authority; frozen A/B/C total 2,800.00 EGP; no purchase/receipt/sale/revenue/stock/cash effects |
| R5 | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, §§3, 4.8, 4.9, 11 | Retained source document and attachment identity; explicit opening obligation; required evidence before affected success; truthful verification coverage |
| R6 | `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`, §7 item 5 and §8 | Explicit opening obligations; resumable setup; Arabic/English and identical confirmation rules |
| R7 | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md`, UX-01, UX-02, UX-05 and Completion evidence | Stable setup, opening effects separated from sales, language/input behavior, exact revision/environment/outcome evidence |
| R8 | `qa/pos/requirements/OWNER-DIRECTIVE.md`, Test-design separation; `qa/pos/AGENTS.md`, Required test specification | Freeze independent inputs/oracles; real production integration evidence; unrun or incomplete checks are not passes |

Original scenario mapping is **UX-01/UX-02** for all cases and **UX-05** for
presentation/language variants. Applicable engineering obligations are the
independent frozen-design and production-path evidence requirements in R8.

## Common fixture, layers and observations

Use the exact common synthetic scope, existing suppliers and authorized actor in
`inputs-v1.json`. Begin each variant with a freshly reset, wholly synthetic local
dataset. Reusing the fixed fixture identities in permanent branch history is
not a valid reset. The document source identity is nonblank, below 128 characters
and contains no controls. No live supplier, account, document or central service
is used.

Supply the actual operator-entered original text, never the fixture pathname or
an identifier in its place. Files below are exact input carriers, not a mandated
product file-intake flow. No statement format, photograph, signature verification,
truth-of-claim test, semantic classifier or path-content classifier is required.
Deliver malformed encodings only through an actual supported public intake boundary;
absence of such a boundary is an unexecuted gap, not permission to add a product
flow or accept a replacement-decoded string. A fixed `text/plain` interface need
not expose the unsupported-media variant; record that variant's boundary gap.

Target two production UI/integration variants: a Desktop Master UI in English
and an Android Client UI in Arabic connected to the actual local Master over a
healthy LAN. Central connectivity is unavailable after legitimate synthetic
local provisioning. Switch English/Arabic at the entry and saved-review stages
of accepted-input cases. A missing supported platform, public observation surface
or required permission is a recorded verification gap. Additional platforms,
hardware, process termination, transport faults and backup restoration retain
their separate qualification obligations.

The layers are the shared application entry and saved-intent review, the
authoritative Master document read, and the authorized original-recovery surface.
An executor may wire these observations to actual production paths; a helper,
mock or reducer-only result cannot establish this supplement's integration pass.
This design does not prescribe an endpoint, storage layout or chunk algorithm.

**Exact-retention oracle E:** for every original-body value, take its full ordered
parts, excluding UI labels, and join them without inserted separators. The result
must encode to exactly the frozen fixture bytes. Every readable part must contain
valid Unicode; a supplementary character must not become isolated surrogate halves
or replacement characters. These fixtures contain no U+FFFD. No trimming,
normalization, newline conversion, translation, prefix-only retention or ellipsis
substitution satisfies E. Neither a part count nor a part length is prescribed.

**No-posting oracle N:** until explicit submission, and for every refusal, the
opening payable delta is **0 minor units**; purchase, goods receipt, sale, revenue,
stock quantity/value, cash and tender effects are **zero**. Confirmation/save may
retain a private draft or intent but cannot create a posted obligation or successful
posting result. Refusals must not create a debt-linked successful capture or posting
journal/outbox entry; a harmless validation record is not prohibited. An already
saved valid original must remain byte-identical.

**Accepted-input journey J:** enter the selected original with the frozen metadata
and inspect E in shared entry. Confirm and save; inspect E and exact metadata in
saved-intent review and assert N. Following separate execution/posting authorization,
submit the frozen operation once and observe its authorized Master read and original
recovery after closing/reopening private presentation. Both must satisfy E. Master
byte size equals the fixture byte count; source identity, original evidence UUID,
reference, date, amount and terms are unchanged. Capture identity remains associated
with this obligation and supplier; asynchronous upload is a separate state and cannot
replace local content. The valid opening amount is **125075 EGP minor units** with
zero purchase/receipt/sale/revenue/stock/cash effects. This bounded guard does not
qualify the complete posting transaction or remaining opening workflow.

The original A/B/C amounts stay **125075 + 55270 + 99655 = 280000 EGP minor units**.
Each reset variant is an independent document experiment, not an additional debt
in that shared original scenario. Existing business expectations remain unchanged.

## Frozen cases

| Stable ID | Inputs and actions | Exact expected results | References |
| --- | --- | --- | --- |
| OSD-BND-01 | Independently perform J with `ascii-1` (raw `58` hex, `X`, 1 byte), then `ascii-4096` (4,096 bytes, numbered source memo, retained spacing and final `END ORIGINAL 000010` line). | Both valid originals accepted; E at every J stage; Master sizes exactly **1** and **4096**. The complete maximum-length original, including its final newline, remains readable. N before submission. | R1–R8; UX-01/02/05 |
| OSD-BND-02 | Perform J with `unicode-4096`: 4,096 UTF-8 bytes, 4,081 scalar values, 4,084 UTF-16 code units. Supplementary markers are U+1F642, U+1F680 and U+1F600; the tail contains Arabic, precomposed `é`, decomposed `e` + U+0301 and final LF. Inspect every actual presentation boundary. | Accepted with Master size **4096**. E preserves all marker code points and their order, Arabic, both distinct accent encodings and final LF. Every readable part is valid Unicode. No surrogate splitting, U+FFFD substitution or normalization at entry/review/read/recovery or language change. N before submission. | R1–R8; UX-01/02/05 |
| OSD-BND-03 | Perform J with `whitespace-newlines`, exactly **148** bytes. Use the frozen raw file, whose start is space/tab/CR/LF and whose end is space/tab. Interior data includes lone CR, LF, CRLF, blank lines, tabs, trailing spaces, leading-zero reference `000007`, Arabic and both accent forms. | Accepted with Master size **148**. E retains each individual whitespace/newline byte and both accent encodings. The original starts/ends with the same whitespace, preserves leading zeros and is unchanged by Arabic/English presentation. N before submission. | R1–R8; UX-01/02/05 |
| OSD-BND-04 | Independently offer the six frozen refusal variants: empty (0 bytes); isolated continuation byte `80`; overlong `C0 AF`; truncated supplementary sequence `F0 9F 99`; surrogate encoding `ED A0 BD ED B8 80`; and the valid one-byte file declared as `application/pdf`. Offer them at shared intake. Also attempt replacing a saved, valid `ascii-4096` intent with each invalid candidate before submission. | Each returns **REFUSED_SAFE**: visible refusal, no successful capture/post, no repaired or substituted original. A malformed byte sequence cannot be accepted by replacement decoding. Empty and unsupported media cannot be accepted as a document. Previously saved valid bytes and metadata remain intact. N for every attempt. No particular message text/error code is required. | R1–R5, R7–R8; UX-01/02 |
| OSD-BND-05 | Independently offer `ascii-4097` and `unicode-4097`: each is its valid 4,096-byte counterpart plus a final ASCII `!`. The Unicode candidate has only **4085 UTF-16 code units**, below 4,096. Repeat as a replacement of a saved valid original before submission. | Both return **REFUSED_SAFE** based on their exact **4097-byte** size. The Unicode candidate cannot pass through character/code-unit counting. No 4,096-byte prefix is silently retained or posted. The earlier saved original and metadata remain byte-identical. N throughout. | R1–R5, R7–R8; UX-01/02 |
| OSD-BND-06 | For each of the eight single-field changes in `inputs-v1.json`, start independently with confirmed `ascii-4096`: supplier, evidence UUID, source identity, reference, date, amount, terms or actual document. First edit after shared-entry confirmation. Then, in a separate reset, confirm/save, open saved review, return to draft editing and apply the same single change. Restore the original value without confirming again. End the entry subtrial with Back and the review subtrial with cancel, before submission. | After every edit, **CONFIRMATION_WITHDRAWN** is observable and the previous confirmation cannot authorize posting. The changed value is shown in any retained draft/review; original content changes only for the document variant. Restoring the old value does not recreate the withdrawn confirmation. Save alone cannot post. Back/cancel creates **no debt**. N across both subtrials and all eight fields. No operation-ID policy before submission is inferred. | R1–R8; UX-01/02/05 |

The supplementary-character fixture coordinates are adversarial design choices:
high/low surrogate positions 1023/1024, 2047/2048 and 3071/3072 (zero-based UTF-16).
They were selected independently using quarter-cap coordinates, without observing
any presentation implementation. They specify input text only. Actual parts of
any other lengths must satisfy the same E oracle.

## Execution records and decisions

No owner clarification is needed for these retention, bound, refusal or withdrawal
oracles. The public contract does not specify the product digest algorithm, rendered
part size/count or refusal message/code; this supplement makes no such requirement.
Fixture SHA-256 values freeze design assets and are not expected product digests.

Record exact tested revision, fixture hash, platform/role, language, network state,
authorization, every J stage or refusal/withdrawal observation, side-effect deltas,
and evidence in a separate result record. A partial stage or unavailable platform is
an explicit gap, not a case pass. All 20 frozen initial variant outcomes are
**NOT_RUN** in `outcomes-v1.json`. General business, durable-persistence, concurrency,
lost-response/retry, permission-revocation and RPC qualification remain separate.
