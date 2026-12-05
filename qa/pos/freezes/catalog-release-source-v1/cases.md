# CSR-DESIGN-1 cases

Every case and every listed variant is **NOT_RUN**. Citation keys, prerequisite
keys, platform requirements and common outcomes are defined in
[README.md](README.md); exact fixture relations are in
[fixtures.json](fixtures.json). Oracle labels describe semantics, not newly
invented public error codes. Every mutating refusal includes ZERO_DOMAIN_DELTA.
Each case starts in an isolated synthetic fixture; no earlier case's outcome is
assumed. L1 and L2/L3 results are separate variants and cannot substitute for
one another.

## CSR-001 — Separate release identity and unchanged SKU/cursor domains

- Refs: CSR-01/07/10; CAT §3/§6; DOM §§2.1/4.1/4.3; ARCH §3.1; ACC TAX-01/02/07.
- Layer/variants: L1 supplied content; L2+L3 same-device/LAN, N2.
- Prerequisites: P-CONTENT; P-NATIVE/P-MASTER/P-STORE/P-LAN for integration; B0, REL-0.
- Actions: use REL-0's own publication identity/release revision 0. Substitute SKU-BLUE-3's publication identity/revision 3 or the unrelated cursor example 72 as a release coordinate. Capture existing completed SKU bytes/cursor before authoring and activation.
- Expected: only the distinct release coordinate can identify REL-0. Product revision 2, SKU revision 3 and release revision 0 remain distinct. Substitutions are REFUSED. Successful documentary activation leaves the exact SKU bytes, prior publication kinds/purposes, cursor, existing price state and other-company catalog unchanged.
- Status: NOT_RUN.

## CSR-002 — Bounded complete manifest and exact order

- Refs: CSR-02; DOM §§2.1/6; Q §5, Q-SEC-07; ACC CAT-01/08.
- Layer/variants: L1; L3 genuine authoring for schema-valid 1/64 members; N2.
- Prerequisites: P-CONTENT; P-NATIVE for authenticated variants; manifest_bounds and byte_bounds.
- Actions: independently supply 0, 1, 64 and 65 distinct members. Read REL-0/REL-1/REL-2 in their declared order. Apply the exact opaque 49,152/49,153-byte size probes.
- Expected: 1 and 64 satisfy member cardinality; 0 and 65 fail. REL-0 names resolve to [Blue shirt / M, Black shirt / L, Cotton bag]; REL-1 to [Cotton bag, natural, Black shirt / L, Blue shirt / M]; REL-2 to [Blue shirt / M, Cotton bag, natural, Black shirt / L]. Commas in names do not create another member. Manifest identities/order are retained, never sorted or deduplicated. The 49,152-byte probe passes only the byte-limit check; it is not valid release content. 49,153 bytes exceeds 48 KiB and is refused before expensive ownership work. No fake signed maximum-size body is required.
- Status: NOT_RUN.

## CSR-003 — Exact member identities, revisions and digests

- Refs: CSR-02/05/09; DOM §§2.1/2.2/4.3; ACC TAX-07/CAT-01; Q Q-SEC-07.
- Layer/variants: L1; L2+L3 same-device/LAN, N2.
- Prerequisites: P-CONTENT/P-NATIVE/P-MASTER/P-STORE/P-LAN; REL-0 and member_mutations.
- Actions: apply each single-field mutation independently: missing coordinate, wrong publication/digest/SKU ID/SKU revision/product ID/product revision, duplicate SKU identity or duplicate publication identity.
- Expected: REFUSED, with no partial manifest/current source or activation. A coordinate is checked against its exact original, not a same-name SKU, latest revision or another digest. Duplicate SKU-BLUE-3/SKU-BLUE-4 members cannot be made distinct by their different publication IDs.
- Status: NOT_RUN.

## CSR-004 — Complete valid product body and nongapped provenance

- Refs: CSR-02/04; CAT §6; DOM §4.3; ACC CAT-01/08/09.
- Layer/variants: L1 supplied content; L3 actual native boundary; N2.
- Prerequisites: P-CONTENT/P-NATIVE; product_mutations, product_bodies and sku_publications.
- Actions: resolve SKU-BLUE-3 and SKU-BLACK-2 to the same exact SHIRT-P2 body. Independently test omitted/legacy product body, absent variant data, invalid M/BLACK combination, conflicting body under SHIRT-P2, conflicting product revisions and SHIRT-P0 → SHIRT-P2 with missing P1 provenance.
- Expected: the valid pair pins product revision 2 although SKU revisions are 3 and 2. Every negative variant cannot qualify a release member. No product revision/body is inferred from names, SKU counters or neighboring members. Existing valid catalog remains usable and tracked stock is unchanged. Native refusal is recorded honestly; supplied content alone does not prove genuine native provenance.
- Status: NOT_RUN.

## CSR-005 — Genuine completion and authenticated known-empty genesis

- Refs: CSR-02/03/04/05; DOM §§2.3/4.1/5.2; ARCH §3.1; Q Q-SEC-01/02.
- Layer/variants: L3 genuine native ownership; N2.
- Prerequisites: P-NATIVE; new isolated catalog with actual release history known empty after successful authenticated observation, and actual completed members.
- Actions: prepare revision 0/no predecessor from that observation. Compare a draft/uncompleted member, an unowned publication, a supplied signed-looking body without original completion membership, and another catalog's completed history.
- Expected: only actual completed member originals plus the actual known-empty release sequence permit genesis authoring. Supplied content/draft/foreign history never supplies completion. The native owner controls approval. Publishing remains separate from activation. No fixture asserts a completed native count.
- Status: NOT_RUN.

## CSR-006 — Full independent release history from zero

- Refs: CSR-03/06; DOM §§2.1/4.1; ARCH §14; Q Q-RES-12/13.
- Layer/variants: L1 relations; L3 native history; N2/N4/N7.
- Prerequisites: P-CONTENT/P-NATIVE; release_history, history_mutations and scalar_mutations.
- Actions: verify REL-0 → REL-1 → REL-2 → REL-3 → REL-4 using each exact predecessor publication/revision/digest. Independently test a nonzero genesis, absent predecessor, missing intermediate release, +2 successor, duplicate version, rewritten identity/content, wrong predecessor ID/revision/digest and company/catalog identity change.
- Expected: only a full nongapped unambiguous sequence from 0 qualifies. Every mutation is REFUSED/held for missing actual evidence, without using branch cursor or product/SKU counters as predecessor evidence. Negative/overflowing scalar input fails without wraparound. The large scalar probe is content-only; it is not a fabricated huge completed history.
- Status: NOT_RUN.

## CSR-007 — Refreshed authoring preserves retained draft

- Refs: CSR-04; DOM §1/§5.2; CAT §6; Q §5.
- Layer/variants: L3 real owner; N2/N4.
- Prerequisites: P-NATIVE; draft_rel_1 and actual REL-0 head.
- Actions: retain the exact draft for revision 1/predecessor REL-0. Before its head approval, complete a real successor through the native owner. Also complete a newer SKU body while a retained draft explicitly names an older completed body.
- Expected: refreshed history does not sign a stale predecessor as a valid new successor. The retained draft's bytes, identities, predecessor and members remain exact; no silent rewrite to revision 2 or latest SKU occurs. A newer SKU alone is not permission to replace an explicitly retained member. Any allowed older member still needs its exact genuine original and matching activated branch copy at activation.
- Status: NOT_RUN.

## CSR-008 — Uncertain signing and independent-owner ambiguity

- Refs: CSR-04/05/08; DOM §5.3/§7; Q Q-RES-02.
- Layer/variants: L3+L5; N2/N4/N5.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE; real native head approval and separately authorized native owners where supported.
- Actions: lose a signing response, cancel/reopen before its outcome is known, then resolve that same native outcome. Separately, two independent native roots complete distinct revision-1 publications against REL-0.
- Expected: uncertainty retains the original draft/approval identity and does not fabricate completion or automatically publish a replacement. In the root-race variant, refreshed preflight is not asserted to serialize independent roots. If two completed successors exist, fresh Master activation refuses the resulting duplicate-version ambiguity; any prior committed documentary original remains unchanged.
- Status: NOT_RUN.

## CSR-009 — Current Master grants and trusted scope

- Refs: CSR-05/09; CAT §1; DOM §§2.2/5.2/5.3; ARCH §7; ACC TAX-07/CFG-03/06; Q Q-SEC-01/06.
- Layer/variants: L2+L3 direct same-device/LAN; N2/N7.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; principal_variants, REL-0.
- Actions: activate/read through real boundaries with current authorized branch account; repeat unauthenticated, admitted-device-only, disabled/revoked session, no required grant, client-claimed grant, company-admin identity alone, wrong branch/company/catalog and unauthorized related ID.
- Expected: current authorized branch operation alone can commit. Every unauthorized variant refuses and exposes no protected original/member/result. Native ownership or pairing does not grant employee authority. Client-cached grants do not override current Master state.
- Status: NOT_RUN.

## CSR-010 — Grant revocation serializes with commit and protected result

- Refs: CSR-05/08/09; DOM §5.2/5.3; ARCH §7; ACC CFG-05/REL-04; Q Q-SEC-06/Q-RES-01.
- Layer/variants: L2+L3+L5; N2/N4/N7.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; valid REL-0; actual local policy revocation.
- Actions: schedule revocation commit before activation commit and the opposite order. Lose notification/ACK; attempt new activation and protected read/result recovery after revocation.
- Expected: revocation-first refuses activation. Activation-first preserves one original committed result/actor/effects, then refuses fresh unauthorized operations. Reads/results require current permitted Master access, including an explicitly authorized recovery projection where applicable. Lost hints cannot preserve revoked rights; central intent is not simulated.
- Status: NOT_RUN.

## CSR-011 — Unavailable source never becomes known empty

- Refs: CSR-04/05/08; DOM §§5.3/5.4/8; ACC REL-09/10; Q Q-DB-06/Q-RES-08.
- Layer/variants: L2+L3; N2/N5.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE; exact supplied REL-0 and native_source_variants.
- Actions: fail native history/member access before authoring or inside activation; compare authenticated known-empty history with unreadable/missing/closed source. Reopen while the source is still unavailable.
- Expected: required unavailable evidence is ADMISSION_HELD with ZERO_DOMAIN_DELTA. It cannot authorize a genesis, grant, known-empty read or valid member. Reopening does not manufacture an observation. A later genuine observation may resolve a still-unclosed operation; it cannot alter a separately closed refusal.
- Status: NOT_RUN.

## CSR-012 — Same-transaction completion membership and exact branch copies

- Refs: CSR-05/09; DOM §5.2; Q Q-RES-01/Q-SEC-06; ACC CAT-01/TAX-02.
- Layer/variants: L2+L3+L5; N2/N4.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; B0, B1, REL-0/REL-1.
- Actions: activate REL-1 against B0 (BAG-0), then against matching B1 (BAG-1). Schedule branch SKU activation or native membership becoming unavailable after preflight but before release transaction.
- Expected: B0 mismatch refuses REL-1; exact B1 can commit. Transaction-time evidence governs: a preflight match cannot authorize changed/missing completion membership or a newer/different currently activated SKU body. No partial release or stale current member is installed.
- Status: NOT_RUN.

## CSR-013 — First latest activation and full-snapshot catch-up

- Refs: CSR-06/07; DOM §4.1; ARCH §14; ACC REL-02; Q Q-RES-01.
- Layer/variants: L2+L3; N2/N4/N7.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; full real history and B2/B3.
- Actions: first activate REL-2 from no active release with exact B2 members. Independently activate REL-0, update current copies to B3, then activate REL-3 directly, skipping branch activation of REL-1/REL-2.
- Expected: first activation installs release revision 2 after full 0→1→2 chain verification and moves K→K+1. Replacement installs revision 3 and moves its current K→K+1. REL-3 has exactly [SKU-BAG-1, SKU-BLUE-4], not a union/delta retaining BLACK. Skipped releases do not receive fictitious activation results. Earlier activated original remains immutable; documentary/history dependencies are retained. Stock/assortment, including BLACK, do not change.
- Status: NOT_RUN.

## CSR-014 — Fresh stale/same-version/used publication refusal

- Refs: CSR-03/06/08; DOM §§5.2/5.4; ARCH §14; Q §5.
- Layer/variants: L2+L3; N2/N4/N7.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; REL-3 active.
- Actions: submit a new operation for REL-2, REL-3 again, or a distinct publication claiming release revision 3. Contrast retry of the original completed REL-3 operation.
- Expected: all fresh stale/same-version/used-publication operations refuse with ZERO_DOMAIN_DELTA; duplicate native versions also fail sequence qualification. An authorized exact original retry returns its original stored outcome rather than applying the fresh-operation freshness rule.
- Status: NOT_RUN.

## CSR-015 — Exact CAS and concurrent activation

- Refs: CSR-05/06; DOM §5.2; Q Q-RES-01/Q-DB-03.
- Layer/variants: L2+L3+L5; N2/N4.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; REL-2 active, B3, REL-3 and REL-4.
- Actions: submit stale expected storage K-1. Race two fresh operations for REL-3/REL-4 with the same exact current K; run each controlled commit order.
- Expected: stale CAS refuses even if source/content is valid. Exactly the first eligible transaction commits, creating one activated original and one K→K+1 transition; the loser refuses without another activation. Winner-A order yields REL-3; winner-B yields REL-4. Retry returns each operation's original authorized result. K=10 example yields 11, never 12 from the two competing submissions.
- Status: NOT_RUN.

## CSR-016 — Signing is separate; successful effects are documentary

- Refs: CSR-05/07/10; DOM §§3/5.2; ARCH §§11/14; ACC PUR-04/10; Q Q-DB-03.
- Layer/variants: L2+L3; N2.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; B0/domain_baseline.
- Actions: complete native REL-0 without activating it; observe branch state. Then activate it with current grant/CAS.
- Expected: signing alone makes no branch activation/effects. Activation is COMMITTED_DOCUMENTARY: exact REL-0 immutable original and separate pointer, durable result/audit/outbox before success. Product/SKU/cursor rows and every domain_baseline quantity/value/allowance/invoice/money field are unchanged. No PO allowance, receipt, payment or stock authority is created.
- Status: NOT_RUN.

## CSR-017 — Crash, lost reply, cancellation and reopen

- Refs: CSR-07/08; DOM §5.2/5.3; ARCH §§11/19; ACC REL-04/10/UX-06; Q Q-DB-03/04/06/Q-RES-02.
- Layer/variants: L2+L3+L5; N2/N4/N5.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; REL-0 and original_capture_fields.
- Actions: fail each meaningful durable write before commit; separately terminate after commit/before reply, drop reply, cancel client wait, logout and reopen. Query/retry the same original operation.
- Expected: precommit failure exposes no durable partial activation or false success. After commit, an authorized fresh connection/process recovers exactly one original result/original/pointer transition and durable obligations. Client cancellation/logout never undoes committed state or creates a second activation. OUTCOME_UNKNOWN is resolved through the original ID, with no native or domain effect repeated.
- Status: NOT_RUN.

## CSR-018 — Original identity across duplicate/mutated retries

- Refs: CSR-08; DOM §§2.1/5.1–5.3/7; ACC REL-04/08/UX-06; Q Q-RES-02/Q-SEC-04/09.
- Layer/variants: L2+L3; N2/N4/N5.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; an actual completed activation or closed refusal; original_capture_fields.
- Actions: retry identical operation/payload before and after restart, with changed transport request/session routing; mutate release coordinate, expected CAS, manifest order/body or actor under the same operation ID. Switch logged-in account.
- Expected: permitted identical retry returns the exact original result with no repeated effects. Any semantic/actor mutation conflicts or is access-denied, never executes a replacement. Transport/session changes do not retag historic actor. A new user sees only a current expressly authorized recovery projection.
- Status: NOT_RUN.

## CSR-019 — Closed refusal preserves exact original BEFORE sources

- Refs: CSR-08; DOM §§5.2/5.3/7; ACC REL-04/09; Q Q-RES-02/09.
- Layer/variants: L2+L3+L5; N2/N4/N5.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-RESTORE; REL-0 active with B0; genuine completed REL-1 cut.
- Actions: close REF-1 for REL-1 because B0 names BAG-0. Capture original cut, exact B0 BEFORE bodies, required grant, operation/digest/actor/result/effect order/dependencies. Later activate BAG-1 and complete newer releases; reopen/recover/retry REF-1.
- Expected: the original refusal remains exact and creates no activated original or pointer transition, even though a new operation might now satisfy REL-1. Recovery uses the original completed cut and BAG-0 BEFORE source, never current BAG-1 or a newly invented native observation.
- Status: NOT_RUN.

## CSR-020 — Apply recovery uses exact original cut and BEFORE

- Refs: CSR-08; DOM §§7/8/10; ARCH §§18.4/19; ACC REL-04/08/09/PUR-16; Q Q-RES-09/13.
- Layer/variants: L2+L3+L5; N2/N5.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-RESTORE; actual REL-0 activation from B0 and original_capture_fields.
- Actions: preserve its genuine completion cut and exact B0 BEFORE dependencies. Later complete REL-1–4 and activate newer SKU/release state. Recover original Apply from supported durable result/journal/backup through the production recovery path.
- Expected: exact original REL-0 body/member order/names, actor/operation/digest, authorization requirement, ordered effects, result and dependencies survive. Do not rerun it as fresh activation or reinterpret it as REL-4. Recovery reconstructs only the stored original committed effects; it introduces no second operation/native publication/domain effect and does not clobber a legitimately newer active pointer.
- Status: NOT_RUN.

## CSR-021 — Missing historical evidence cannot reopen an original

- Refs: CSR-08; DOM §§5.4/7/8; ARCH §18.4; ACC REL-09; Q Q-RES-08/09.
- Layer/variants: L2+L3; N2/N5.
- Prerequisites: P-MASTER/P-STORE/P-RESTORE; original Apply and closed-refusal records created in their respective fixtures.
- Actions: make the required original completed cut or exact original branch BEFORE source unavailable during recovery. Offer current complete native history/current SKU body as a replacement.
- Expected: required historical evidence remains unavailable; current data cannot substitute for original evidence. No fabricated observation, accepting default, new activation or changed original result/body is produced. Preserve the prior durable original and disclose the recovery gap.
- Status: NOT_RUN.

## CSR-022 — Immutable originals and compatible retained history

- Refs: CSR-01/07/08; CAT §6; DOM §§3/7/10; ARCH §14; ACC REL-08/09/CAT-09; Q Q-DB-02/08/09.
- Layer/variants: L2+L3; N2/N5.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-RESTORE; actual REL-0 then REL-3 activations and captured raw originals.
- Actions: compare originals after rename/new release/retry/reopen and supported compatibility recovery. Attempt replacement/delete/normalization of old original through each exposed ordinary mutation path.
- Expected: original native SKU/release bytes and retained documentary coordinates are exact; names/history are not overwritten. Ordinary mutation cannot rewrite/delete an original needed for recovery. Active pointer is separate from immutable originals. No destructive fallback, synthesized predecessor or old-token/private-key resurrection is accepted.
- Status: NOT_RUN.

## CSR-023 — Exact protected current read versus stale membership

- Refs: CSR-09; DOM §§5.3/6; ARCH §7; ACC CFG-05/06/TAX-02; Q Q-SEC-06.
- Layer/variants: L2+L3; N2/N7.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; REL-0 active and B0.
- Actions: authorized current read of REL-0/BLUE-3. Activate BAG-1 alone, leaving release pointer REL-0. Then activate matching REL-1; later activate REL-3, whose manifest excludes BLACK. Repeat without current read access.
- Expected: initial source matches the active immutable original and exact current branch copy. BAG-1 makes REL-0's bag membership stale: no current matching source is returned for that stale membership. Historical REL-0 coordinates remain retained. REL-1 restores exact current matching source; REL-3 provides only its listed bag/blue members, never BLACK by product/name inference. Unauthorized reads/results fail closed.
- Status: NOT_RUN.

## CSR-024 — Purchasing reference is the release's own exact coordinate

- Refs: CSR-01/09/10; DOM §§2.2/4.1/4.3/4.8; ACC TAX-07/PUR-06.
- Layer/variants: L1; L2+L3 same-device/LAN, N2.
- Prerequisites: P-CONTENT/P-NATIVE/P-MASTER/P-STORE/P-LAN; REL-0/B0 and purchasing_mutations.
- Actions: bind PurchasingCatalogReferenceV1 to REL-0's own publication/revision 0 and BLUE SKU 3/product SHIRT 2. Substitute SKU publication/revision, cursor, wrong release revision, product-only same-name reference, omitted member, mismatching current SKU or foreign catalog.
- Expected: only the exact release coordinate and exact manifest/authenticated activated member coordinates can describe this source. All substitutions refuse/unavailable with ZERO_DOMAIN_DELTA. The valid result describes source membership only, never purchasing policy/receiving approval.
- Status: NOT_RUN.

## CSR-025 — Source creates no selector/policy/receiving authority

- Refs: CSR-07/10; CAT §1/§6; DOM §4.8; ACC PUR-04/06/10/16; Q §2.
- Layer/variants: L1 source boundary; L2+L3 production boundary, N2.
- Prerequisites: P-CONTENT/P-NATIVE/P-MASTER/P-STORE/P-LAN; valid source, purchasing_boundary and domain_baseline.
- Actions: provide an exact release source to existing purchasing envelopes, category-only selector, employee approval/evidence request, old PO reference or arrival attachment request. Sign/activate later releases and repeat.
- Expected: envelopes remain UNQUALIFIED_SELECTORS; arrival policy/attachment stays unavailable until the separate complete matching workflow exists. Category, approval, evidence, policy validity, old-PO freshness and receiving rights are not inferred. PO remaining allowance stays 7; stock/reservations/value, invoice due 7,000 EGP minor and cash 100,000 EGP minor remain exact. Historical PO/source coordinates are retained without making them current authority.
- Status: NOT_RUN.

## CSR-026 — Real local adapter/RPC and offline delivery equivalence

- Refs: CSR-05/07/08/09; DOM §5.1/§6; ARCH §§7/11; ACC REL-01/03/04; Q Q-SEC-01/02/Q-RES-02/04, §4.3.
- Layer/variants: required L2+L3, with L5 transport faults; same-device and real LAN; N2/N3/N4/N5.
- Prerequisites: P-NATIVE/P-MASTER/P-STORE/P-LAN; valid REL-0 and current/denied grant fixtures.
- Actions: cold-start already provisioned local components with WAN/central/standby unavailable. Activate/read over protected same-device adapter and admitted LAN RPC in independent fixtures. Partition client, duplicate/truncate/reorder messages and lose postcommit reply; reconnect and recover original operation.
- Expected: both actual production paths enforce identical current authority/CAS/source and documentary effects. Partitioned client cannot activate from cache; pending original identity is retained. Malformed delivery produces no partial activation; duplicate/reconnect recovers one original result. No cloud, unsupported loopback or in-memory boundary supplies authority/evidence.
- Status: NOT_RUN.
