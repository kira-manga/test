# Native cold-history scalability — frozen v1

Design ID: cold-history-bounded-workspace-v1. Cases, fixture rules and expected outcomes are frozen before wiring. Status: specified, not executed. See [fixtures.json](fixtures.json) for exact quantities and [citations.md](citations.md) for authority and limits.

The acceptance condition is that complete, valid ordinary history remains usable after a same-Master close/reopen or process restart as it grows. Each individual command must remain within its existing supported limits. Private temporary storage is permitted; it cannot replace independent event, lineage, original-command, current-state and complete-census verification, current Master authorization, or the actual original native read and proved close.

## Common fixture and oracle

Use a synthetic, already provisioned same-branch RETAIL environment with genuine production persistence, native protection and Master enforcement. WAN and standby are unavailable (N2); local qualification provisioning does not claim central enrollment. Use the protected same-device adapter and repeat the protected read/recovery cases through genuine admitted Client–Master communication with N3/N4 faults. Credentials and device keys are generated locally and never published.

The history factory creates 500,000 distinct small paid sales, stopping at 1,000, 10,000, 250,000 and 500,000. Grow the same history between these checkpoints; retain every earlier original. Every sale contains A × 1 and B × 2, whole base units, two portions, payable 1,900 EGP minor units and original issue cost 700. Odd sales collect cash 2,000 with change 100; even sales record external tender 1,900. Five thousand sales form one business day. Opening stock is A 500,010 and B 1,000,020; opening drawer float is 10,000 minor units. Completed days submit an exact closing count of 4,760,000, retain/recount float 10,000 and transfer/acknowledge customer cash 4,750,000 to the synthetic safe once. An incomplete day remains open. These are real seed effects, not effects of cold verification.

Sale 1 has no receipt observation. Sale 2 has two distinct genuine observations: first A × 1 and B × 1, then B × 1. Every sale from 3 onward has one full observation. Sale 2's A is timely returned and inspected sellable; its 1,200 external refund remains due and unpaid. Thus the original sold A × 1 is still documentary evidence although A's remaining return entitlement is zero. Receipt writes themselves change no money, stock, sale, entitlement, refund or kitchen state.

Before the first request, freeze the concrete canonical UUID roster, normalized request bytes, trusted test-clock schedule and expected logical effects. Logical fixture labels are not wire identifiers. The independent oracle derives every quantity/amount from this specification; production calculations must not generate expected numbers. Preserve original request/result/evidence bytes for equality checks, separately from the independently expected business values. The expected roster is comparison data and cannot be supplied as an accepting proof to production.

Semantic cardinalities are exact: at checkpoint N there are N sales, N−1 receipt heads, N receipt events and 2N−1 event-portion entries. At least 2N distinct committed journal transactions arise from the sale-finalization and receipt commands. Additional setup, collection, closing, return and configuration transactions must appear in the predeclared complete roster. Do not assume native file counts, event amplification, names, indexes or physical layout from these semantic counts. Bind the complete expected native universe through the applicable public persistence/encoding contract; a missing mapping cannot become a census PASS.

Define S(N) as every expected value in expected_rungs plus the immutable originals, full committed operation/result roster, audit actors, pending obligations and durable outbox identities. Every refused, cancelled or read-only variant below requires business delta zero relative to its S(N). A known committed original never becomes NOT_RECORDED because verification failed. Denial releases zero protected fields. Success must have a matching canonical committed envelope and actual original payload; an unknown, denied, held or unproved result is never success.

## Integration cases

### CHB-I01 — Complete history at each cold checkpoint

Layer: L2/L3/L5; N2/N5. Anchors: REL-01/04/07/10; Q-DB-02/04/07, Q-SEC-02, Q-RES-09, Q-PERF-06/07; C1/C2/C3/C4 in citations.

At each checkpoint, quiesce writers, actually close the production native store, discard process-scoped caches and reopen the same authorized Master. Repeat with process termination and fresh-process startup; record the two variants separately. Start without WAN. Authenticate afresh before any protected release. Verify the entire expected census and every event↔lineage↔original-command relationship through the original native read and its real closure; a final counter or a bounded prefix is insufficient. Stream oracle comparison if necessary.

Expected: valid history is available and the still-active Master can serve local work. S(N) is exact; all earlier originals remain byte-identical and correctly attributed. Sale 1 returns explicit NotRecorded(original), head revision 0, genuine paid Finalize and sold A 1/B 2. Sale 2 returns revision 2/event count 2, cumulative A 1/B 2 and the second event as latest, while its first event remains independently readable. Return remaining A 0/B 2 and refund due 1,200 stay separate from original sold quantities. No size-only refusal, prefix acceptance, truncation, lost outbox, new key, epoch reset, alternate writer or financial/stock replay is permitted.

### CHB-I02 — Earlier original retry, lost reply and subsequent ordinary sale

Layer: L2/L3/L5; N2/N4/N5. Rungs: 10,000 and 500,000. Anchors: PAY-03/04, RET-04/09, REL-04; Q-RES-02, Q-SEC-09; C1/C2/C5.

After CHB-I01's cold conditions, replay sale 2's first receipt operation with its exact original body and actor. Drop the response, terminate/restart and recover the same operation again. Also replay its second operation and an early Finalize original. Submit the first operation with changed quantity, observed time, zone, expected revision or actor, one difference per attempt; use authenticated identities with the separately required scope so an unintended identity adoption is never allowed.

Expected: matching recovery returns the actual earlier original, not the latest head result: first receipt revision 1, A 1/B 1, receivedAt 2026-08-01T08:00:05.100Z, Cairo, recordedAt 2026-08-01T08:00:05.200Z. The current head remains revision 2 with A 1/B 2 and two events. Body changes under the still-authorized original actor require an original-identity/content conflict. A changed actor conflicts or is denied under the applicable original-recovery access rule. None creates an event or business effect. Original Finalize payable stays 1,900/cost 700 and original actor stays unchanged.

Then perform exactly one new normal cash sale and one full receipt using new identities, still within unchanged per-command limits. Expected delta: one sale, one receipt head/event, A −1, B −2, payable +1,900, original issue cost +700, cash received +2,000/change +100/net +1,900, active drawer +1,900. Refund due remains 1,200. At N = 500,000, final on-hand is A 10/B 18, inventory value 6,800 and active drawer 11,900. Finally activate a permitted future price revision for A; earlier original payable/refund allocation and receipt evidence remain unchanged. Prepare this case independently; never undo accepted effects to reuse a baseline.

### CHB-I03 — Current authority after restart and during verification

Layer: L2/L3/L5; N2/N3/N7. Rungs: 10,000 and 500,000. Anchors: OWN-02/03/10; Q-SEC-03/04/06/09; C1/C2/C6.

Use a stale Client that misses notifications and retains an existing RPC connection. Independently test current receipt-record permission removal, session revocation, account disable, and device retirement. Attempt old original recovery, Head/Event reads, and a fresh write. For the race variant, pause immediately before the final authoritative access decision; atomically activate revocation on the Master before releasing the barrier. A saved historical grant, old session, cursor, recovered record or prior successful verification supplies no current authority.

Expected: every no-longer-authorized operation is denied, returns no protected original/head/event fields and has zero business delta. This is enforced at the Master even when the Client UI is stale. Reauthenticate/re-admit only through the supported path and explicitly restore the required current permission; permitted original recovery then returns the unchanged original with no new effects. A RETURN_LOOKUP-only reader may receive only the permitted documentary projection. Denied RECORD must not silently fall back to RETURN_LOOKUP. Record the distinct denial family for each variant; do not invent a new machine code.

### CHB-I04 — Closure contradictions cannot hide behind a large valid tail

Layer: L2/L5 native integrity integration. Rung: 10,000; repeat missing-early-original and equal-count-census-substitution at 500,000. Anchors: Q-DB-02/06/09, Q-SEC-07/09, Q-RES-08/09; C2/C3/C4/C7.

Run each closure_faults entry independently. Keep all original durable artifacts untouched. Inject the specified missing, contradictory or foreign read observation at an available production storage fault boundary, preserving its real native security/lifecycle checks. If constructing a valid boundary fixture is unsupported, retain that variant as unrun/blocked; do not edit original evidence or substitute a mocked accepting verifier.

Expected for every fault: history is unavailable/recovery-required, canonical committed acceptance count zero, no protected fabricated original, no NotRecorded fallback and business delta zero. In particular, correct latest totals and matching total counts cannot compensate for an earlier missing event/lineage/command, a mismatched current head or an omitted-plus-extra identity pair. The same unfaulted original history remains usable after fault removal and fresh reopen. An earlier crypto refusal is valid negative evidence, but does not by itself qualify an unreached semantic closure predicate.

### CHB-I05 — Tombstone-aware BEFORE and exact originals

Layer: L2/L5 native persistence contract; N2/N5. Fixture: tombstone_sequence plus 10,000 unrelated ordinary sales. Anchors: Q-DB-02, Q-SEC-09, Q-RES-02/09; C2/C4/C7.

Use a supported synthetic nonfinancial native key K: create V1; append sales 1–1,000; tombstone K; append 1,001–2,000; create the new live V2 at K using a new original operation/record identity; append through 10,000; close and restart. The same logical key is not reuse of a deleted business DomainId. Do not invent receipt-event/head deletion or a new business command to create this fixture.

Expected: current K is V2. BEFORE(create V1) is absent; BEFORE(tombstone) is exactly V1; BEFORE(create V2) is absent because the immediate predecessor is the tombstone. Every earlier original remains its original command/result. Returning V1 as BEFORE(create V2), discarding the tombstone, or accepting a recreated command based on V1 is a failure even when current V2 is correct. The contradictory BEFORE variant is unavailable with zero business delta. No public eligible key/fixture seam means this native case remains unresolved; a domain-only model is supplemental evidence.

### CHB-I06 — Original native read and actual closure

Layer: L2/L5 native lifecycle; N5. Rung: 10,000. Anchors: Q-DB-04/06, Q-SEC-01/07/09; C3/C4/C7.

Run read_close_faults separately. Establish the genuinely opened directory/file identities, final-component symlink refusal, ownership/lock checks and atomic close-on-exec through OS observations on applicable platforms. Consume the original native read completely and observe its actual close. Challenge premature EOF after a valid prefix, read failure after partial consumption, unproved close, metadata/read identity mismatch, close belonging to another opened read, and saved/serialized prior verification data presented in place of the live read. Use only a documented public boundary; do not add a public proof-import route for a test.

Expected: only the fully verified original read with proved closure may support acceptance. Every challenged replacement remains unproved/unavailable, business delta zero; no saved object, decoded copy, length/count or different handle supplies accepting native evidence. Attempt a consumed close once; never retry it against a reused handle. A legitimately closed but unproved outcome stays unproved. Normal reopen of the untouched original then gives S(N).

### CHB-I07 — Bounded working resources over growing complete history

Layer: L2/L5; all four rungs. Anchors: Q-DB-07/09, Q-SEC-07, Q-PERF-06/07; C2/C3/C4/C8.

Use one frozen qualified platform resource profile for all rungs: peak working managed/native bytes, outstanding read/buffer/queue bounds, owned handles and an explicit private temporary-disk allowance. Measure native and managed usage separately; keep durable-store bytes separate from verification workspace. Repeat ten close/reopen/teardown cycles per rung after warm-up. Verify full S(N) in every cycle. Compare each command's existing published limits before and after the campaign.

Expected: every full-history run stays within the same working-memory/queue/handle bound, independent of cumulative ordinary record count. Private temporary bytes may increase with the complete history within the declared storage allowance. After each complete teardown, owned temporary files and handles are zero, and retained resource counts return to the frozen designed bound; no monotonic scope leak or unbounded listing occurs. An invalid/excess native name is explicitly refused at its declared boundary, never truncated into an accepted census. Per-command limits stay unchanged. Record startup time; the provisional ≤60 s P1 target is a reference only unless the full qualified P1 profile is present. Missing public resource budgets block the numeric resource verdict; functional passes cannot be called a bounded-resource PASS.

### CHB-I08 — Cancellation, private storage exhaustion and failure cleanup

Layer: L2/L5; N2/N5. Rung: 10,000; temporary-capacity failure also at 500,000. Anchors: REL-10; Q-DB-06/09, Q-RES-02/09; C2/C3/C4/C8.

Independently cancel at native consumption, workspace append, workspace replay and before final verification release. Inject temporary-create denial, temporary-write disk-full, temporary-read failure, workspace close failure and original-native close failure. No application/test action touches other datasets. Keep the original durable store and earlier snapshots unchanged.

Expected: cancellation propagates as cancellation; storage failures are explicitly unavailable/unproved, never committed, ready-to-serve proof or evidence absence. Existing committed transactions remain committed and unreplayed; business delta zero. Owned resources are actually cleaned once with confidential boundaries preserved. If close cannot be proved, report the unresolved closure and do not claim successful cleanup or retry the consumed handle. Restore capacity/remove the fault and use a fresh owned context: complete verification must recover S(N), including earlier originals/tombstone closure, without a replacement key, reset, new operation or alternate authority.

## Focused nondevice workspace subset

These cases qualify only an existing public production temporary-storage boundary. They are required nondevice integration where that boundary is available, and supplemental to the native history cases. An in-memory store, codec or controlled fake cannot establish production workspace, native close or business integration. A missing seam is a recorded gap.

### CHB-W01 — Streaming content and private lifecycle

Layer: nondevice L2 workspace; N5. Anchors: Q-DB-09, Q-SEC-07/08, Q-PERF-06; C3/C4/C8.

Create one owned production workspace and stream 1,048,589 bytes as 128 chunks of 8,192 plus a final 13. At absolute byte offset i, expected byte is i modulo 251. Replay through the same production boundary; independently verify every byte and exact EOF. Attempt access from an unauthorized OS/application identity, where supported; exercise account change while an old result is pending. Inspect only safe scoped diagnostics/exports for synthetic private content leakage. Close and tear down.

Expected: exact bytes/order/length, no accepted partial prefix, access denial outside the authorized protection boundary and no old content delivered to the next account. Original encrypted-record and nonexportable-key guarantees remain intact; the workspace uses its applicable approved protection rather than exposing a plaintext fallback. No secrets/private contents appear in diagnostics/exports. After proved teardown, owned files/handles are zero and resource usage returns to the predeclared bound. Lack of a qualified second identity is an unexecuted confidentiality variant.

### CHB-W02 — Partial write/read cancellation and faults

Layer: nondevice L2 workspace; N5. Anchors: Q-DB-06/09, Q-SEC-07/08; C3/C4/C8.

Use W01's exact stream. Cancel or inject write failure after 32 accepted full chunks (262,144 bytes); separately fail/cancel during replay after those bytes. Repeat create denial and close-unproved variants. Follow each conclusive cleanup with a fresh owned workspace and W01's complete successful stream.

Expected: no successful complete/replay result for the partial stream; cancellation remains cancellation, failure remains failure, cleanup has no accepting evidence and no file/handle leak when actually proved. A close-unproved variant cannot claim a clean close or retry a consumed handle. Fresh workspace succeeds only from its own complete content and actual lifecycle; no retained prefix, saved proof, old authority or cross-instance handle may satisfy it.

## Execution limits and reporting

Each case records exact revision, public boundary mapping, platform/minimum OS, fixture/ID binding, qualified protection/resource profile, network/fault schedule, observed statuses/values, lifecycle observations and PASS/FAIL/BLOCKED/UNRUN. Freeze the concrete inputs and budget binding before the first run. An expectation change requires a separately justified version preserving v1; execution cannot weaken it to fit a result.

Nondevice integration and device campaigns are separate. Repeat applicable native cases on Android API 24 and API 31+, supported Windows/macOS native providers and iOS/iPadOS native storage. Exact desktop/iOS minimum versions depend on the qualified supported matrix and remain explicitly unbound here. Emulators/simulators may provide their own observations; physical key protection, real power loss, device lifecycle, peripherals and owner acceptance remain separate. Central implementation/verification are deferred, not passed.

This focused design does not establish the complete 141-scenario local system, full P1/P2 load mixes, 24/72-hour soak, backlog throughput, disaster replacement, all return timing/category policies, hardware qualification or owner acceptance. It defines native semantic closure and observable outcomes without specifying internal layout, algorithms or a new workspace API. Missing resource budgets, public native census/lineage mappings or a supported tombstone fixture must remain visible verification gaps.
