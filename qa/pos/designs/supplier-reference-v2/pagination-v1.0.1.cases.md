# Supplier reference V2 — complete-row pagination supplement

**Version 1.0.1 · 6 November 2026 · FROZEN before execution · NOT RUN.**
Identity: `SUPPLIER-REFERENCE-V2-PAGINATION-CASES-1.0.1`.
Exact synthetic inputs and semantic oracles are in
[pagination-v1.0.1.fixtures.json](pagination-v1.0.1.fixtures.json).

## Source, selection and execution boundary

**R2-P:** [supplier reference V2](../../contracts/LOCAL-SUPPLIER-REFERENCE-V2.md),
“RPC and shared application”, paragraph beginning “Version 2 pages retain the
requested 1–50 row limit as a maximum”. **R2-V/W/A/B:** its “Reference value”,
“Write and compatibility behavior”, “Master authority and effects”, and
“Verification boundary”. Original scenario/gate references retain the partial
mapping in [base cases 1.0.0](cases.md); none is declared fully verified here.

Select base `SUPPLIER-REFERENCE-V2-CASES-1.0.0` plus
[original-result clarification 1.0.1](clarification-v1.0.1.md) **and this pagination
supplement 1.0.1**. Existing base files, IDs, vectors and other expectations are unchanged.
This supplement adds only SREF2-P01–P04. It does not define a new sorting rule,
wire/store schema, byte overhead, snapshot protocol or V1 pagination behavior.

Required non-device L2/L3/L5 uses genuine production supplier creation, native
storage/fresh readback, current Master authorization, the protected same-device
path and genuinely admitted `SUPPLIERS` RPC. Pure codecs/ports/UI models are
supporting L1 only. Every application/native/RPC case remains **NOT RUN**;
tested revision/evidence are unassigned. Central remains **HELD**.

## Revision from preserved pagination 1.0.0

[Pagination cases 1.0.0](pagination-v1.0.0.cases.md) and
[fixtures 1.0.0](pagination-v1.0.0.fixtures.json) remain preserved but are not selected.
R2-P defines continuation after the last emitted ID, not portability across a changed
requested maximum. Version 1.0.1 therefore requires same-max continuation/retry,
retains independent 1/2/50 traversals, and permits changed-max cursor reuse only
when separately qualified by an existing public contract. It also makes the
already-intended unfiltered traversal and every complete one-row/detail qualification
explicit. Case IDs, 53 rows, literal vectors and numeric limits remain unchanged.
No earlier version has application execution evidence.

## Exact fixture and pre-execution bindings

Create 53 distinct active suppliers through genuine V2 commands in an otherwise
empty synthetic branch. Use an unfiltered current-branch list with all fixture rows
eligible under current read authority. Bind creation-owned IDs before any browse. Fixture rows
reference exact 160-character BMP/escaped name vectors and 256-UTF-16-unit escaped,
Arabic, emoji-pair or end-pair references. Each present reference has identical
original/key and marker `EXACT_V1`. Repeated names/references are intentional;
no uniqueness rule is added. Use independent resets for each traversal/variant.

Bind the existing qualified V2 page/detail descriptor, actual supported serialized
payload limit **B**, its byte-counting boundary/outer encoding, existing ordering,
opaque continuation interpretation and terminal signal **before** page comparison.
Do not derive grammar, overhead or expected values from truncated/current output.
No numeric B, comparator or cursor bytes are invented by this specification.

For the forced-short variant, qualify a supported profile in which every complete
fixture row in a one-row page, including required metadata/continuation, and every
complete detail fits B, but the complete next 50 eligible rows exceed B. Measure from complete fixture
values and the qualified descriptor, not by blessing a smaller returned value.
That variant must emit 1–49 complete rows. The contract does **not** require the
largest fitting prefix. If 50 complete rows fit B, do not demand a short page.
Missing short-variant qualification is an explicit execution coverage gap; a
profile unable to browse/detail a legal row is a development qualification gap,
not a smaller domain limit, accepting empty success or deferred device pass.

Only stable-directory traversals have an exact whole-set oracle. Every page/detail
reports its actual observed branch revision; storage revision is not substituted.
Changed cuts must not be presented as one immutable report. Page/detail reads and
retries cause zero supplier/stock/invoice/payable/payment/cash mutations. Authorized
security/refusal diagnostics are allowed, not original/evidence rewrites.

## SREF2-P01 — maximum legal values, complete rows and finite payload

**Sources:** R2-P/V/A/B; OWN-01, Q-DB-02, Q-UX-02.
**Layers:** supporting L1; required L2/L3. **Variants:** N1/N2, both protected paths,
ordinary supported B and qualified forced-short B.

On the stable 53-row fixture, request V2 maximum 50. The successful page contains
1–50 complete eligible rows and its measured actual serialized payload is at most
B. Under forced-short qualification it contains 1–49, not 50, zero rows or a
truncated final row. Every emitted ID/names/active/reference equals that fixture
row exactly, including all escapes, pairs, original/key/marker; no replacement,
trimming or implicit Unicode normalization. Row count is a maximum, not a promise
to fill 50. Continue from the last emitted ID, not the last candidate considered.

Request maximum 1 and 2: each nonterminal successful page emits respectively 1,
or 1–2, complete rows. Maximum 0 and 51 refuse with no partial private data or
business effect; the original 1–50 bound is not relaxed to fit bytes. Genuine
empty-directory reset permits a truthful terminal empty page. An overlarge page
with eligible unreturned rows is never that empty-directory result.

## SREF2-P02 — exhaustive traversal, complete detail and truthful terminal

**Sources:** R2-P/V/A; OWN-01, Q-DB-02, Q-UX-02.
**Layers:** supporting L1; required L2/L3. **Variants:** N1/N2, maximum 1/2/50,
both protected paths, qualified finite B.

For each independent stable reset, start without a continuation and follow genuine
continuations until the existing qualified terminal signal. Across forward-progress
pages, the multiset of emitted supplier IDs equals all 53 bound fixture IDs exactly:
53 distinct IDs, zero omissions, duplicates or extras. Each row remains exact.
The next continuation, when present, means after **that page's last emitted ID**;
a short page is not exhaustion and must not skip unreturned rows. Do not assume a
numeric cursor or an ordering not established by the existing public owner.

Maximum 1 requires 53 nonempty progress pages; maximum 2 allows 27–53; maximum 50
allows 2–53. These are independently calculated bounds, not fill mandates. A
terminal empty probe is permitted only after all 53 rows have been emitted and
only if the existing qualified grammar requires that probe. An empty success while
an eligible remainder exists fails the case. Terminal/completeness cannot be
inferred merely from row count being below the requested maximum.

Read every emitted supplier through genuine V2 detail with fresh authorized native
readback. ID, complete names, active and reference original/key/marker equal its
fixture row; legal long/escaped details fit the supported detail bound without
truncation, absent/default replacement or accepting complete-empty detail. Detail
and list observations use their actual current cuts, not a historical result label.

## SREF2-P03 — last-emitted cursor, uncertain delivery and native reopen

**Sources:** R2-P/A/B; OWN-01/02, Q-DB-02, Q-RES-09, Q-SEC-01/09.
**Layers:** supporting L1; required L2/L3/L5. **Variants:** N3/N4, both paths,
qualified forced-short page, genuine native close/reopen.

Obtain a nonterminal short page of n complete rows (1–49) at maximum 50. Save its
actual continuation meaning after the nth/last **emitted** ID. Resume that cursor
with the same requested maximum 50. The stable progress chain emits every remaining
fixture row exactly once and none of the prior n; no cursor derived from requested
50, discarded candidates or response byte position may skip rows. All resumed
rows/details remain complete and byte-bounded. Independent maximum 1/2/50 traversals
remain required by P02. Changed-max reuse of a cursor is not required here; test it
only if an existing public cursor contract separately qualifies it before execution.
Do not invent cursor portability or infer it from a successful later response.

Lose a subsequent page reply or cancel/disconnect before its result is confirmed.
Do not advance the confirmed cursor from an unknown/undecodable page. Retry with
the legitimate last confirmed cursor under current authority; intentional replay
observations are not appended as extra forward-progress pages. Reads create no
supplier mutation or replacement business command. A cursor alone grants no access.

Actually close native handles and reopen the genuine retained storage/keys and
admitted attachment; reauthenticate under current read authority. Resume a saved
legitimate cursor if the existing workflow retains it, or explicitly start a new
traversal. Do not invent durable read-cursor storage or automatic login. Fresh
list/detail still contains the exact long/escaped fixture rows, not an empty
replacement store. Any unsupported/failed path stays truthful and does not use a
V1 response to pretend it disclosed a V2 reference.

## SREF2-P04 — V1 shapes/limits remain their qualified original contract

**Sources:** R2-P/W/A/B; OWN-01, Q-DB-02.
**Layers:** supporting L1 compatibility; required L2/L3.
**Variants:** N1/N2, both paths; genuine V1 pre-transition read qualification.

Before the compatible transition, retain the genuine original V1 page/detail
requests, field grammar and supported limits on an independently seeded 53-row V1
branch with the same exact valid names, no reference member and active=true. After
the transition, qualified V1 reads retain their unchanged shape, 1–50 limits and
original pagination semantics; the V2 byte-aware behavior is not silently imposed
on the old format. No reference member is appended to V1 page/detail bodies.
Maximum 0/51 still refuses; metadata carries actual observed branch revisions,
not obsolete captured revision values.

Also V1-read the V2 fixture under the unchanged qualified V1 projection: names/ID/
active remain complete and no V2 reference is injected into that shape. Fresh V2
detail still proves each original literal reference exists unchanged; V1 inability
to expose it is not authoritative absence. Pre-transition V1 grammar/limits are a
binding prerequisite, never a golden selected from later output. This is not an
old-binary execution/migration claim unless that binary is actually exercised.

## Separate installed/device and owner campaign

SREF2-P01–P04 retain Windows/macOS/Android/iPhone/iPad Master/Client roles and the
base genuine native/RPC prerequisites. Android API24+ remains required; other OS
floors must be established, not invented. Installed/emulator/iOS-simulator/physical
results and physical iPhone/iPad evidence are separate in #63; owner acceptance is
#61. Missing native composition, required non-device integration or a valid-row
payload qualification is development work, not a deferred passing device case.
All four supplement cases are **NOT RUN**. Preserve this version before correction.
