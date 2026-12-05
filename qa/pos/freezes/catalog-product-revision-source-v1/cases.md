# Catalog product revision source cases

Version `CPR-FROZEN-1`. **Every case and every variant below is `NOT_RUN` and `FROZEN`.** No application, gateway, storage, transport, central service or device test is claimed here.

## Execution and oracle contract

Use [fixtures.json](fixtures.json) and [behavior-contract.md](behavior-contract.md). Expand body templates by copying the complete base then replacing only the named fields. Resolve product aliases to their fixed UUIDs; category and axis values already contain explicit UUIDs. Native publication IDs/cuts, signature bytes and original results are captured exactly from the production boundary, not manufactured from labels.

L1 means pure/shared editor or gateway behavior with independently supplied input/oracle. L2 means actual native completed history plus production local database/driver/runtime. L3 means the real protected same-device adapter or authenticated local RPC. L4/L6 installed/device/peripheral runs are separately deferred below. L1 evidence cannot replace L2/L3. Product-body/version/variant assertions are specified semantic expectations ready for lead freeze; actual native/signature/compatibility bindings are prerequisites to integration execution. Unspecified catalog/procurement coordinates remain `UNBOUND`, without an invented accepting oracle.

For each refusal, compare the fresh post-state to the captured pre-state: effective activated catalog/product/SKU sources, completed business results, receipt/stock/cash/invoice/settlement records, PO consumption and operational outboxes. Operational deltas must be exactly zero. Preserve any **already legitimately completed root publication** byte-for-byte and keep its authentic signature true, even if it fails operational eligibility; add safe rejection/quarantine evidence as appropriate. Only a preparation/signing failure before root completion requires zero new completed root outputs. No case authorizes deletion of rejected-root evidence.

`N2` = WAN/central unavailable, no standby, healthy local Master/storage; `N4` = duplicate/reorder/lost reply/concurrent/stale input; `N5` = process/storage/migration fault; `N7` = delayed/invalid configuration/permission activation. Network variants are applicable to L2/L3; pure checks use deterministic inputs/schedules without pretending to exercise a network.

Citation keys: **C** = original company catalog; **B** = original domain blueprint; **P** = original purchasing design; **A** = original production architecture; **Q** = original quality plan; **S** = supplement rule. Their relative sources are in [source-manifest.json](source-manifest.json). A scenario reference is a coverage contribution, not a claim to complete its entire broader workflow.

## Case index

| ID | Focus | Required non-device layers | Original scenario/gate contribution | State |
| --- | --- | --- | --- | --- |
| CPR-001 | Genuine first product at revision 0 | L1, L2, L3 | CAT-01; Q-SEC-01, Q-DB-02 | NOT_RUN / FROZEN |
| CPR-002 | Unknown history cannot authorize revision 0 | L1, L2 | CAT-09; Q-DB-02, Q-RES-08 | NOT_RUN / FROZEN |
| CPR-003 | Exact body reuse keeps product revision | L1, L2 | CAT-01; Q-DB-02 | NOT_RUN / FROZEN |
| CPR-004 | Explicit body edit increments independently | L1, L2 | CAT-01; Q-DB-02 | NOT_RUN / FROZEN |
| CPR-005 | Same product/version across SKUs has one exact body | L1, L2, L3 | CAT-01; Q-DB-02, Q-SEC-07 | NOT_RUN / FROZEN |
| CPR-006 | Fresh regression/rewrite refusal | L1, L2, L3 | CAT-09; Q-RES-02 | NOT_RUN / FROZEN |
| CPR-007 | Complete signed body, names and ordered lists | L1, L2, L3 | CAT-01; Q-SEC-01, Q-SEC-07 | NOT_RUN / FROZEN |
| CPR-008 | Legacy absence readable, authority unavailable | L1, L2 | REL-08; Q-DB-02, Q-RES-13 | NOT_RUN / FROZEN |
| CPR-009 | Shared editor creates one explicit combination | L1, L2 | CAT-01; Q-UX-04 | NOT_RUN / FROZEN |
| CPR-010 | Invalid variant selection/parent refusal | L1, L2, L3 | CAT-01, CAT-08, PUR-06 | NOT_RUN / FROZEN |
| CPR-011 | Categories/typed attributes are metadata | L1, L2 | CAT-08; Q-DB-02 | NOT_RUN / FROZEN |
| CPR-012 | Captured mutation snapshot cannot change | L1, L2, L3 | UX-06; Q-RES-02, Q-NAV-03 | NOT_RUN / FROZEN |
| CPR-013 | Retained original re-review after newer publication | L1, L2, L3 | REL-04, REL-08; Q-RES-02 | NOT_RUN / FROZEN |
| CPR-014 | Root authenticity versus Master activation | L1, L2, L3 | TAX-07, CFG-05; Q-SEC-01, Q-SEC-06 | NOT_RUN / FROZEN |
| CPR-015 | Product source coordinates passed without inference | L1, L2, L3 | TAX-07, PUR-06; Q-DB-02 | NOT_RUN / FROZEN |
| CPR-016 | Original 12-unit receipt remains 24; future 10-unit receipt | L1, L2, L3 | CAT-02, STK-06, PUR-04 | NOT_RUN / FROZEN |
| CPR-017 | Rename/archive/new identity preserve original history | L1, L2 | CAT-09; Q-DB-02 | NOT_RUN / FROZEN |
| CPR-018 | Trusted actor/scope and protected projections | L1, L2, L3 | OWN-01, TAX-07, CFG-06 | NOT_RUN / FROZEN |
| CPR-019 | Current authorization serialized with commit | L1, L2, L3 | CFG-05; Q-SEC-06, Q-RES-01 | NOT_RUN / FROZEN |
| CPR-020 | Duplicate original recovery after newer versions | L1, L2, L3 | STK-06, PUR-04, REL-04 | NOT_RUN / FROZEN |
| CPR-021 | Changed payload/actor cannot adopt original | L1, L2, L3 | OWN-02, UX-06; Q-RES-02, Q-SEC-04 | NOT_RUN / FROZEN |
| CPR-022 | Failure before durable completion | L1, L2 | REL-10, PUR-16; Q-DB-03 | NOT_RUN / FROZEN |
| CPR-023 | Failure after completion, same-Master restart | L2, L3 | REL-04, PUR-16; Q-RES-09 | NOT_RUN / FROZEN |
| CPR-024 | Supported old readers/digest/restore compatibility | L0, L2, L3 | REL-08, REL-09, PUR-16; Q-DB-08, Q-RES-13 | NOT_RUN / FROZEN |
| CPR-025 | Boundary to whole arrival/old-PO/successor workflow | L1, L2, L3 after contract qualification | PUR-06, CAT-09; Q-RES-09 | NOT_RUN / FROZEN |

## Focused pure/shared/gateway cases

### CPR-001 — New product requires genuine authenticated empty history

Layer/profile: L1 + L2 + L3, N2. Sources: S01, S03, S08, S10; B §§2.1–2.3, 4.1, 4.3; C §6. Prerequisites: actual authenticated history/completion and signing adapters; no central service impersonation.

1. Reset `EMPTY_AUTHENTICATED` for the unused `P_NEW`; verify the qualified native history says authenticated known empty, not simply an empty UI list.
2. Prepare `S_NEW` with complete `NEW_0`, explicit `variantValues=[]`, unique SKU/barcode and the legitimate synthetic root signer. Capture the signed output and its actual completed native identity/cut.
3. Resolve it through the local validated source; attempt the allowed branch source-use action under the admitted device and current authorized B1 employee.

Exact assertions: product ID is exactly `P_NEW`'s UUID, product revision is string `0`, all complete fields equal `NEW_0`, and `variantValues` is present and empty. There is one completed root result for the original operation, and signature verification includes the product body. No fabricated product identity or revision is derived from `S_NEW`, its code, a catalog revision or wall time. Branch eligibility depends on the real activation/employee checks. Source preparation alone changes stock/cash/debt by zero.

### CPR-002 — Unavailable or used legacy history is not empty

Layer/profile: L1 + L2, N2/N5. Sources: S02, S03, S05, S07, S13; B §§3, 10; Q §§7, 10.

1. Independently reset each variant: `.A` unavailable history, `.B` unreadable history, `.C` unauthenticated history, `.D` partial/unverified completion, `.E` previously used legacy product identity with no additive body, `.F` authentic raw revision-7 root body without completed revision-0 baseline, `.G` history claiming revisions `0, 1, 3` with missing `2`.
2. In `.A–E`, request a new complete revision-0 definition for that same identity, also supplying `0` while asserting that no product-version row was returned. In `.F/G`, request product authority or a next edit using the claimed nonzero latest version.
3. Inspect preparation result, completed native history and operational source eligibility from fresh reads.

Exact assertions: none of `.A–E` yields revision-0 authority; `.F/G` yields no authority from the unsupported claimed version and cannot manufacture missing earlier completions. Missing/unavailable version stays unavailable, with the precise history/migration prerequisite exposed. If refusal precedes native root completion, zero new completed outputs. If a legitimately signed root output already exists, it remains immutable but cannot activate by pretending history was empty or complete. Effective catalog, stock, PO consumption, cash and business success all remain at baseline. `.E` requires controlled migration; no implicit first-version upgrade. No central import authority is invented for `.F/G`.

### CPR-003 — Reuse exact body without increment or identity recreation

Layer/profile: L1 + L2, N2. Sources: S01, S04, S06, S10; C §6; B §§2.2, 4.3.

1. Reset `LATEST_7_COMPLETED`; read exact `SHIRT_7` and original SKU publication/cut.
2. Reuse `P_SHIRT` unchanged for a new explicitly selected blue/s SKU, and separately republish an existing SKU with only an allowed SKU-level edit. Do not edit any complete product-body field.
3. Read completed product definition and all resulting SKU references.

Exact assertions: every reused product ID is exactly `P_SHIRT`; every product revision remains `7`; both names, category order, axis/value order, attributes and status equal `SHIRT_7`. No new product ID, product revision `0`, product revision `8`, SKU version `41` or catalog revision `101` is substituted. The distinct SKU stays a distinct SKU; no product-history rewrite or stock/cash effect. The actual SKU publication identity/version is captured separately without prescribing an unsupported catalog-ID mapping.

### CPR-004 — Explicit edit increments from latest completed product version

Layer/profile: L1 + L2, N2/N4. Sources: S01, S05, S11; B §§2.1–2.2, 4.3. Status activation effects beyond revision continuity are outside this case.

1. Independently reset `LATEST_7_COMPLETED` for `.A` name, `.B` category, `.C` axis/value, `.D` typed attribute and `.E` status edits, binding each explicit fixture version `0..7` to its genuine authenticated completed native output/cut.
2. Prepare the corresponding `SHIRT_8_*` template using latest native completed product revision `7`, while SKU native version is `41`, catalog example revision `101`, price revision `5` and UOM revision `2`.
3. Complete the permitted source mutation and read original and new versions through the qualified history path.

Exact assertions: edited product identity remains `P_SHIRT`; new product revision is exactly `8`; new complete body equals its specific template, original `SHIRT_7` remains exact. It is not `42`, `102`, `6`, `3`, `7` or a clock-derived number. Failed/uncompleted work cannot supply the base version. Metadata edits cause zero stock/cash/PO/invoice effects. `.E` verifies signed revision/content continuity only; it does not invent archive-availability cascades.

### CPR-005 — Same product/version across SKUs requires one exact complete body

Layer/profile: L1 + L2 + L3, N2/N4. Sources: S01, S06, S07; C §6; B §§2.2–2.3, 4.3.

1. Reset two completed originals: `S_BLUE_M` native version `41` and `S_BLACK_S` native version `12`, both referencing exact `SHIRT_7`.
2. Positive variant `.A`: provide the identical complete body for another permitted publication with its own valid selected values.
3. Negative variants `.B–G`: retain product ID/revision `P_SHIRT/7` but change respectively English name, Arabic name, categories, axes/values, typed attributes or status in a freshly authentic signed candidate.

Exact assertions: `.A` reuses product revision `7` and preserves each SKU's distinct identity/selection. Each genuinely different `.B–G` body is refused operational authority for same-version inconsistency. Old accepted bodies and any completed invalid-root candidate remain their original immutable evidence; no branch activation, receipt, stock, money or PO consumption follows refusal. No comparison excludes one name or a field because it is metadata.

### CPR-006 — Fresh regression/rewrite cannot overwrite current authority

Layer/profile: L1 + L2 + L3, N2/N4. Sources: S05–S07, S09; B §§5, 10; A §14.

1. Reset `LATEST_8_COMPLETED`, retaining the original `SHIRT_7` cut and authenticated output.
2. Submit a **fresh** publication/action `.A` with product revision `7`; `.B` with product revision `8` but a different complete name/body; `.C` with product revision `0` and the already used `P_SHIRT` identity. Sign candidates legitimately where testing the operational gate.
3. Separately read the retained original by its original identity/cut; do not route this historical read as a fresh publication.

Exact assertions: `.A–C` are refused current operational product authority; active product remains exact `SHIRT_8_NAME_EDIT` at `8`. Refusal preserves original and legitimately completed candidate root bytes/signature/history. No successful branch activation or business deltas. The original historical read remains available with exact `SHIRT_7`; rejection of fresh regression does not retroactively reject that original completed fact.

### CPR-007 — Complete authentication, literal names and signed ordering

Layer/profile: L1 + L2 + L3, N2/N4. Sources: S01, S06–S07, S10; B §§2.1, 5.4, 10; Q §9. Signature variants require the actual qualified canonical format.

1. Positive `.A`: sign `SHIRT_7` with English `Cotton shirt` and Arabic empty. Positive `.B`: from an independent latest-7 reset edit to English empty and Arabic `قميص قطني`, producing product revision `8`.
2. Preparation-refusal `.C`: both names empty; `.D`: English has exactly 161 ASCII characters; `.E`: Arabic has exactly 161 BMP characters. Boundary positives use exactly 160 characters with the other name empty.
3. Tamper `.F` a transmitted copy's authenticated coordinates and `variantValues` after signing, without replacing its signature or changing the retained native original. Fresh authentic same-version rewrite `.G`: reorder categories, reorder axes, reorder values inside an axis, or reorder typed attributes, one at a time.
4. New-body completeness `.H`: omit each required complete-body field one at a time. Keep the supported legacy-absence route separate in CPR-008.

Exact assertions: `.A/B` preserve both literal strings independently; no copying or defaulting one name into the other. Name boundary accepts 160 and refuses 161, and both-empty is refused. `.F` fails authentic-content verification, with no active effects. `.G` is changed signed content and cannot reuse the same product/version; list order is not sorted away. `.H` supplies no complete product-version authority. Preparation failures add no completed root output; legitimately completed candidates remain retained if the later operational gate refuses them.

### CPR-008 — Legacy additive absence preserves old canonical content

Layer/profile: L1 + L2, N2/N5. Sources: S02, S03, S10; B §10; Q §7. Prerequisite: actual supported old artifact/reader/digest fixture (`CPR-Q03`); no invented legacy version.

1. Load the supported original publication that lacks both `productDefinition` and `variantValues`; capture its exact original representation, signature result and native identity/cut.
2. Read/re-review it with the compatible new reader, then serialize through its retained original representation path.
3. Request product-revision authority for a new connected product-required operation, trying fallback values `0`, SKU version `41`, catalog revision `101` and `null` normalization. Separately use the same legacy **used identity** in a new-product creation flow.

Exact assertions: compatible historical reads succeed; original bytes/canonical content, signature meaning and identity/cut are unchanged. Both additive fields remain omitted in the old representation, rather than injected as null or empty collections. Product-version authority is unavailable; every fallback attempt and implicit revision-0 upgrade is refused. A complete new simple product instead has explicit `variantValues=[]`. No destructive rewrite, successful product-required effect or stock/money movement.

### CPR-009 — One explicit valid variant per SKU, no Cartesian generation

Layer/profile: L1 + L2, N2. Sources: S01, S04, S10; C §6; original CAT-01; Q §12.

1. Start the shared editor with authenticated `SHIRT_7` and its declared UUID color/size axes.
2. Select exactly blue/m for one new SKU; review and save once. Capture submitted SKU, product body and signed `variantValues`.
3. Reopen and explicitly select black/s for a second SKU. Inspect all resulting identities and the independent variant references.

Exact assertions: first review/save creates exactly one requested SKU for blue/m; second creates exactly one requested SKU for black/s. No blue/s or black/m SKU appears automatically, and no Cartesian batch is submitted. Both SKU references use exact `P_SHIRT/7` and exact body; variant values use the declared UUID axes in the captured signed order. Neither editor entry creates a new parent identity or increments an unchanged product. Stock/barcodes remain SKU-specific; no quantity or money is changed by source editing alone.

### CPR-010 — Invalid selection and parent mismatch refuse without rewriting

Layer/profile: L1 + L2 + L3, N2/N4. Sources: S01, S06–S07, S10; C §6; B §§2.2, 4.3; P §4.

1. Reset exact `SHIRT_7` plus its existing valid SKU publications.
2. Independently submit `.A` undeclared color `green`; `.B` absent required size in this selected clothing combination; `.C` a value associated with a foreign axis UUID; `.D` duplicate conflicting selection for color; `.E` another product's child selection while claiming `P_SHIRT`; `.F` scalar/null values instead of the declared selection structure.
3. Test editor/gateway refusal before completion, and the operational gate using any legitimately completed signed invalid candidate.

Exact assertions: no invalid combination becomes an operational source. Existing valid SKU/product body and selections remain exact. Pre-signing failures create no completed output; signed invalid-root evidence remains retained on operational refusal. No creation of an unselected substitute, renaming of another SKU, automatic parent reassignment, accepted receipt, released quantity or financial/PO effect. Wrong supplied goods require their separate explicit resolution, not this invalid selection being accepted.

### CPR-011 — Typed attributes and categories remain metadata

Layer/profile: L1 + L2, N2. Sources: S01, S05, S11; C §6; B §4.3.

1. Reset `SHIRT_7`, zero stock/cash/business deltas and configured typed metadata fields.
2. Read `wash_temperature` as exact Decimal `30`. Edit permitted category metadata and a permitted text note containing literal `stock.receive(100)`; make an explicit complete body edit to revision `8`.
3. Independently submit a value that violates its declared metadata type; inspect the refusal and unchanged valid source.

Exact assertions: Decimal `30` round-trips exactly as a typed decimal, not Money 30 or a binary approximation. Accepted category/text edits are stored/searchable metadata only, with product revision `8`; no stock operation, price release, invoice, PO approval or money operation is executed from their text. Stock/cash/PO deltas remain exactly zero. Type-invalid input is refused rather than converted into arbitrary behavior; original `SHIRT_7` remains retained.

### CPR-012 — Mutation snapshot preserves the original submitted body

Layer/profile: L1 + L2 + L3, N2/N4. Sources: S01, S09, S12; B §§4.2, 5.1–5.2; Q §5.

1. Review/prepare `SHIRT_7` and blue/m values for the original operation, retaining mutable editor inputs outside the captured snapshot. Use a deterministic barrier at observable snapshot capture.
2. Apply every later edit in `mutation_schedule`: change both names, append a category, change axis values, replace material and replace the editor selection with black/s. Also mutate/reorder the original input lists after capture.
3. Complete/read/re-review the original captured operation; separately inspect the newer draft.

Exact assertions: original snapshot and original request semantics still contain exact `SHIRT_7`, English `Cotton shirt`, Arabic empty, original ordered lists/Decimal 30 and blue/m values. It never gains the later names/category/green/linen/black-s edits. Original signature/digest is computed from and resolves the captured original content; it cannot silently follow mutated editor objects. New draft retains its separate edits without modifying the original operation or causing a duplicate save/stock/purchasing effect.

### CPR-013 — New publication cannot change retained original re-review

Layer/profile: L1 + L2 + L3, N2/N4. Sources: S01, S05, S07, S09, S12; B §§3, 5, 7, 10; original REL-04/08.

1. Complete original `S_BLUE_M/SHIRT_7`; capture its exact original native publication identity/cut, signed bytes, body, selected values and review snapshot.
2. Explicitly complete `SHIRT_8_NAME_EDIT` and an associated newer SKU publication. Confirm the new current product source is `P_SHIRT/8`.
3. Re-review the **original retained publication** by original identity/cut, including a reopen/restart variant. Repeat original review after later category/axis/attribute publications.

Exact assertions: original re-review is unchanged: same native identity/cut and signed bytes, authentic original signature, exact product ID/revision `P_SHIRT/7`, both original names, ordered metadata/axes and blue/m selection. It neither relabels to `8` nor fails solely because today's product is newer. Latest-source review separately shows the correct newer source. Historical re-review creates zero new publications/activations/receipt/stock/cash effects. Original and current remain distinguishable; no latest-version fallback is used.

## Local protected boundary and original recovery

### CPR-014 — Authentic root output is not branch operating authority

Layer/profile: L1 + L2 + L3, N2/N7. Sources: S07–S09; B §§1, 4.1, 5; A §§5, 7, 14; C §1.

1. Prepare a legitimately completed signed root output with valid body; capture its immutable native evidence.
2. Independently attempt branch activation/use with `.A` no employee session, `.B` inactive/retired/wrong Master context, `.C` valid root but wrong company/branch target, `.D` pending/unqualified or missing configuration dependency, `.E` stale current policy/device permission.
3. Restore a fully qualified local activation and authorized session for the positive control; use the same genuine source without manufacturing central state.

Exact assertions: genuine root authenticity remains true for the unmodified completed output in all variants. `.A–E` give no current operational eligibility, activation, stock, PO, money or successful branch result. Their exact root evidence is retained. Positive control succeeds only after actual local qualification/current authorization, recording the real active source. A published/pending record alone is not an applied branch record; missing notifications cannot grant authority.

### CPR-015 — Genuine source exposes distinct product coordinates

Layer/profile: L1 + L2 + L3, N2. Sources: S01–S04, S08–S09; B §§2.2, 4.1, 4.3; P §3. Catalog-ID integration remains `CPR-Q01`.

1. Resolve authentic active `S_BLUE_M`, native SKU version `41`, body `SHIRT_7`, catalog example revision `101` and price revision `5`.
2. Review the source passed to the connected purchasing/receiving consumer; capture SKU identity/native version, product body ID/revision, actual source cut and the catalog qualification state separately.
3. Tamper the requested product reference to another product or substitute revisions `41`, `101`, `5` or `0`; independently present a legacy/unqualified source.

Exact assertions: qualified product fields are exactly `P_SHIRT/7`, genuine source identity/cut and valid selected values; they are not calculated from another revision or a SKU code. No mismatch, legacy absence or unqualified catalog mapping supplies accepting product authority. Same-company catalog publication-ID binding is explicitly unqualified until `CPR-Q01`; no guessed policy/catalog field is accepted as proof. The case verifies the enabling source; final procurement commit integration remains dependent on its complete reference contract.

### CPR-016 — Conversion history and original source stay separate

Layer/profile: L1 + L2 + L3, N2/N4. Sources: C §6; P §§3–4; B §§3, 4.3, 4.8; original CAT-02/STK-06/PUR-04. Prerequisite: qualified receiving reference envelope, policy and real persistence (`CPR-Q04`).

1. Bind `PACK_LATEST_7_COMPLETED` to its actual native baseline/completions `0..7`. At the original approved source, post `PO_ORIGINAL`/`OP_ORIGINAL`: two cartons × 12 base units, all accepted/released, base cost EGP 2.00, no invoice/payment. Capture complete original source/body, UOM snapshot, result and IDs.
2. Publish the authorized **future** carton conversion of 10 units without editing the complete product body; create/approve a separate future PO and receive two cartons under that future conversion.
3. Read both receipts and original source from a fresh process; re-review the retained original publication and retry its original operation.

Exact assertions: original receipt stays exactly 24 units, 12/1 conversion and EGP 48.00 value; future receipt is exactly 20 units, 10/1 conversion and EGP 40.00. Combined stock is 44 units, EGP 88.00 carrying value and exact average cost EGP 2.00. Original product-body revision is retained; a SKU UOM edit alone cannot infer a product-body edit. Original review/retry stays original, with zero repeated receipt/stock effect. Invoice count 0, settlement count 0, cash delta 0. A new old-PO receipt after incompatible changes is not silently assigned an outcome here; see CPR-025.

### CPR-017 — Name, archive and new SKU do not erase used identity

Layer/profile: L1 + L2, N2. Sources: S01, S05, S07, S09; C §6; B §§3, 4.3, 10; P §6.

1. Start from a used original product/SKU/receipt and retained native cut.
2. Change the product's name through an explicit next product revision; separately archive it through the defined status mechanism. Create a genuinely distinct `P_SUCCESSOR/S_SUCCESSOR` under its own authenticated history, without migrating balances/references.
3. Read original receipt, product/SKU source, actor, UOM and history; attempt a casual identifier/base-unit/tracking rewrite or deletion of the used record.

Exact assertions: name change keeps original product identity with a new product revision; original receipt retains its original identity/name/UOM/body/version. Archive does not cascade-delete original signed output, receipt or recovery records. Successor is a distinct UUID/SKU and cannot automatically take original stock, refs or operation results. Casual rewriting/deletion is refused, with originals preserved. No successor graph, reassignment or approved migration behavior is invented; those remain separately qualified.

### CPR-018 — Scope and current principal come from trusted context

Layer/profile: L1 + L2 + L3, N2/N4. Sources: B §§1, 2.2–2.3, 5, 6; C §§1–2; A §§5, 7–8; original OWN-01/TAX-07/CFG-06.

1. Exercise every `authentication.denied_variants` entry through both protected same-device and applicable RPC source-use/receiving boundary.
2. From authorized B1, request foreign-company product, variant, catalog or supplier IDs, same-human B2 credentials, omitted/mismatching company scope, forged actor and client-supplied permission grants.
3. With quantity-only staff, request allowed scoped source/quantity projection, then protected cost/supplier fields/export through list, direct ID, related record and subscription paths.

Exact assertions: trusted actor remains `U_OPERATOR_B1` for an authorized command; forged actor/grants do not change it. Invalid admission/session/scope fails closed with zero operational effects and no foreign details in errors. Company C1 cannot reference C2's product/catalog/supplier, and the same human's B2 account grants no B1 access. Allowed quantity projection does not include protected cost/settlement/export data; denied direct/subscription routes cannot leak it. Completed original root evidence is preserved but provides no employee grant.

### CPR-019 — Revocation has one serialized relation to business commit

Layer/profile: L1 + L2 + L3, N2/N4/N7. Sources: B §5.2; C §1; A §7; Q-SEC-06/Q-RES-01.

1. Start an authorized connected product-source operation with a deterministic barrier before current authorization/commit.
2. `.A`: activate local denial/session or device revocation before that commit check, while dropping the UI notification. `.B`: independently commit durably first, then activate the same revocation.
3. Read result/effects and attempt fresh source-use/receiving work under the stale UI grant.

Exact assertions: `.A` rejects with zero business effects; `.B` keeps one original committed result/effect set with original actor/source. Both variants deny fresh unauthorized work after activation. No notification ACK, root signature, cached grant or pending central update decides the commit. Previously completed root/native evidence survives the denial. Central pending intent alone does not claim an already applied local revocation.

### CPR-020 — Matching original retry returns original result after newer versions

Layer/profile: L1 + L2 + L3, N2/N4/N5. Sources: S09, S12; B §§5.1–5.3, 7, 10; P §9; original STK-06/PUR-04/REL-04.

1. Durably complete `OP_ORIGINAL` at its genuine original source/cut; capture every `receiving.original_capture` coordinate and effect. Suppress the reply.
2. Complete newer product/SKU source mutations and active configuration changes. Re-authenticate the same original authorized account after reconnect/restart; retain original request content and operation ID.
3. Query then resubmit the matching original command over a new transport incarnation, including duplicate concurrent submissions.

Exact assertions: one `COMMITTED` original result, same original result/schema IDs, actor, source cut/body/revision, UOM, receipt/movement/outbox IDs and original journal cursor. If using the receiving fixture, quantity stays 24 and value EGP 48.00 before any separate future receipt. No revalidation against today's product converts this stored result to a fresh rejection or new transaction, and no new stock/money/PO effect occurs. Current authorization governs result access, without retagging its original actor.

### CPR-021 — Different payload or actor cannot adopt an original operation

Layer/profile: L1 + L2 + L3, N2/N4/N5. Sources: S09, S12; B §§4.2, 5.1–5.4, 7; A §8; original OWN-02/UX-06.

1. Complete/capture `OP_ORIGINAL`; restart. Under the original account reuse that ID while independently changing product ID/revision, SKU identity/version, variant values, UOM, amount, target revision or semantic action.
2. Under `U_OTHER_B1`, query or resubmit the original actor's command; also test Back/logout/new-user transition with a late original response and queued retry.
3. Use explicitly scoped `U_SUPERVISOR_B1` recovery permission to inspect/resolve only the original result.

Exact assertions: changed semantics produce payload conflict; unauthorized other actor gets access denial and cannot adopt/relabel/replay. Original result and all source/snapshot/effect IDs stay exact. Supervisor recovery preserves `U_OPERATOR_B1` as original actor and changes no stock/money/custody. Late original data never appears in the new user's private view; protected original pending evidence remains recoverable. No automatic new operation ID or latest-source substitution hides a conflict.

### CPR-022 — Failure before completion cannot advance authoritative version

Layer/profile: L1 + L2, N2/N5. Sources: S03, S05, S07, S12; B §5.2; Q-DB-03/Q-DB-06; original REL-10/PUR-16.

1. Reset latest completed product revision `7`; prepare explicit body edit to `8`, capturing original snapshot/operation ID.
2. Inject bounded failure at each meaningful pre-completion persistence boundary, including storage failure; restart and read genuine completed native history and business state from fresh connections.
3. Retry the same original operation after storage recovers. Separately test refusal **after** a legitimate root completion but before/at branch activation.

Exact assertions: pre-root-completion failure has no completed new root result; latest completed remains `7`; no false success/stock/money/PO effect. Retry uses original ID/snapshot and yields product revision `8`, not `9`. If root completed before later activation refusal, exact root output remains retained, signature true and pending/rejected activation explicit; no successful operational effect. No destructive reset or treating unreadable history as empty.

### CPR-023 — Completed original survives lost reply and same-Master restart

Layer/profile: L2 + L3, N2/N4/N5. Sources: S07–S09, S12; B §§5, 7–8; A §§4.1, 18; original REL-04/PUR-16.

1. At the verified durable completion barrier for original source and connected receipt operation, suppress reply and terminate the same Master/runtime. Retain the original client operation and source snapshot.
2. Reopen the still-active Master with healthy storage and no internet/standby; re-establish current authorized sessions without changing employee identity.
3. Read original native output/cut and query original operation before issuing any new work; retry original once.

Exact assertions: same authority/device/epoch resumes only after local role/recovery checks. Original signed body/cut, actor/result/receipt/UOM/movements/audit/outboxes remain exact and one effect set. Receiving fixture remains 24 units/EGP 48.00; no second receipt, PO consumption or cash movement. A later product publication cannot change original review. Intentionally stopped/retired or interrupted-handover startup does not silently become active; missing history is recovery-required, never default zero.

### CPR-024 — Supported old reader, digest and recovery paths preserve original evidence

Layer/profile: L0 + L2 + L3, N2/N5. Sources: S02, S09, S12; B §§8, 10; Q-DB-01/02/08/09/10, Q-RES-08/09/13. Prerequisite: approved retained golden formats/capability manifest (`CPR-Q02/Q03/Q07`).

1. For each actually supported earlier publication/result/snapshot/schema format, prepare retained old original source plus pending/committed original operation and a coherent protected recovery copy.
2. Apply its supported non-destructive migration/read/upcast path, then re-review source and recover/retry original operation using its original semantic content/digest version. Separately present an unsupported or truncated/corrupt format/copy.
3. Read immutable originals and new projections from a fresh process; validate activated source dependencies before enabling any mutable connected workflow.

Exact assertions: supported original identities, native cut, signed/hashed representation, omitted legacy fields, product-version availability state, operation ID/digest meaning, exact 24-unit snapshot and effect/outbox/actor identities remain unchanged. Read adaptation does not replace signed evidence or turn retry into a new effect. Unsupported/corrupt input is refused/explicit recovery-required without resetting storage or corrupting the prior usable state. Old tokens/private keys are not revived; no unsupported participant or incomplete catalog source is accepted for writes. This draft claims no historic migration or golden artifact exists.

### CPR-025 — Full arrival and fresh old-PO policy remain separately qualified

Layer/profile: L1 + L2 + L3 after public contract qualification, N2/N4/N5. Sources: C §6; P §§3–4, 6, 9; B §§4.8, 8; original PUR-06/CAT-09. Prerequisites: `CPR-Q01/Q04/Q05/Q06`; this is an explicitly unqualified integration case, not a pass.

1. Start an original approved PO/source with 24 units outstanding and either a later product edit, archive/status change, successor SKU, legacy version absence or unavailable catalog mapping.
2. Request a **fresh** receipt against the old approved commitment; separately record real wrong-SKU goods in the `wrong_sku_held_baseline`, then request sellable release while mislabeling them as the original SKU without an approved mapping/new line.
3. Inspect original commitment, retained source/receipt history, actual held-goods evidence and proposed resolution. Do not fill unknown freshness, successor graph or migration policy from current application behavior.

Firm exact assertions: wrong-SKU release is refused; supplier-owned held units remain 24, sellable units 0, original accepted PO units 0, original outstanding units 24, owned value EGP 0 and cash/settlement effects 0. Retain actual wrong-SKU identity and original commitment/source; no renaming, automatic substitution or deleting held evidence. Legacy/unqualified source cannot supply product-revision authority. **Not assigned:** final acceptance/refusal and reference encoding for a fresh old-PO receipt or a properly approved successor/migration. Resolve those explicit public contracts in a separately versioned whole purchasing/arrival design before freezing/executing the dependent path.

## Deferred platform/device variants

Every variant below is `NOT_RUN / FROZEN`. Carry the referenced case's unchanged actions and assertions into the separate runtime/device campaign. Exact minimum OS/build/device/peripheral versions are prerequisites to record, not values fabricated by this design. Missing production integration or failed required L1/L2/L3 remains implementation work.

| Variant ID | Roles/prerequisites | Cases and additional observable assertion |
| --- | --- | --- |
| CPR-D-WINDOWS | Qualified packaged Windows app/driver, protected same-device adapter and a real admitted client | CPR-009, 012–014, 018–023; UI close/logout preserves Master; original re-review/retry and native cut remain exact |
| CPR-D-MACOS | Qualified packaged macOS app/driver, required architecture and network permission | Same case expectations; packaged/native provider and restart actually work, with no competing writer |
| CPR-D-ANDROID | Qualified phone/tablet app/driver and Master/client roles, local-network permission and foreground service | Same case expectations after rotation/background/lock/force-stop/reopen; actual unavailable state and original recovery, active-Master screen policy |
| CPR-D-IPHONE | Physical qualified iPhone app/driver, native Master/client roles and local-network permissions; simulator tracked separately | Same case expectations under active-app hosting, lock/background/termination/reopen; original snapshot/body/cut remains exact |
| CPR-D-IPAD | Physical qualified iPad, compact/expanded/rotation/multitasking/keyboard, native Master/client roles | Same case expectations; iPhone result cannot replace iPad evidence; no retagged/duplicate editor save or operation |
| CPR-D-EMULATOR-SIMULATOR | Explicit Android emulator or iOS simulator/minimum OS/runtime and production providers | Record separately from physical devices; reuse unchanged cases without claiming physical hosting/peripheral qualification |
| CPR-D-PAIR-MASTER-CLIENT | Candidate ordered 5×5 Windows/macOS/Android/iPhone/iPad master/client pairs, actual authenticated LAN | CPR-014, 018–021, 023 critical paths, including signature/body/reference fidelity and original recovery; maintain a separate result for each of the 25 ordered pairs |
| CPR-D-AR-EN | Each required platform with Arabic RTL/English LTR, configured accessibility and touch/keyboard | CPR-007, 009–013, 018, 021; literal names, UUID/leading-zero codes, selected values and source version interpretation remain exact across language/input changes |
| CPR-D-SCANNER | Named qualified scanner adapter/OS; synthetic barcodes only | Source lookup preserves leading zeros and exact selected SKU/product; unknown/ambiguous code cannot create accepting authority; no duplicate save/receipt |

## Central-deferred variants and evidence prerequisites

`CPR-C-CATALOG-PUBLICATION` and `CPR-C-IAM-INGESTION` remain `NOT_RUN / FROZEN / CENTRAL_DEFERRED`: actual company IAM/publication, catalog publication-ID binding, branch application acknowledgement and ingestion of original immutable evidence. They are not exercised by an invented central authority. Local signed-origin validation, Master activation/refusal, actual source/history recovery and local protected communication remain required.

Before any execution, record frozen design/fixture version, published contract versions, exact tested revision, actual native history/signature/driver providers, network and platform role, original captured input/result/effect IDs, measured outcomes and limits. Preserve failed or unavailable variants separately; a structural document check is not a business test result.
