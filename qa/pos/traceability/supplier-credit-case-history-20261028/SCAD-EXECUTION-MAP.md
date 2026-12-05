# Supplier-credit execution binding — blocked, NOT_RUN

Executor `/root/supplier_credit_test_executor`; designer
`/root/supplier_credit_test_design`; supplier-credit implementer
`/root/supplier_credit_continuation`; lead `/root` owns integration, fixture
qualification, builds/tests, Git and notifications. Additional advance/settlement
work is assigned by the lead separately. This packet is an execution map, not a
new design, executable harness, fixture, acceptance result or production change.

The authoritative packet is
`qa/pos/designs/supplier-credit-adjustment-v1/{DESIGN.md,OWNER-QUESTIONS.md,manifest.json,FREEZE.json}`.
The exact three designer artifacts were frozen by the lead before this assignment;
the designer's original NOT_FROZEN text remains unchanged. All four read-only
SHA256 observations match FREEZE.json, including FREEZE SHA256
`fd92b2b5c033e4f06ce8597c803fb189c1f8bfec6d18fa52c2e2d163dca8bb20`.
The companion coverage.json copies the original case/scenario/gate/layer/profile
metadata directly. Original inputs and oracles remain in the frozen packet; this
executor supplies no independent expected values.

**All 12 families remain NOT_RUN. Zero complete cases or original scenarios have
passed.** No qualified production fixture was supplied or established. Following
the lead's explicit direction, no speculative support fragment or runner was
created. Missing features remain blockers; no case is excluded to fit the source.

## Concrete production bindings and blockers

Paths below are relative to apps/pos. Per-file read-only source hashes are in
staging-manifest.json; they are source observations, not a tested revision or
combined-source fingerprint. Rebind after the lead's final integration.

| ID | Actual binding / precise unmet prerequisite |
| --- | --- |
| B01 — original authority and fixture custody | `core/database/.../androidMain/.../AndroidSelfOwnedMasterService.kt:164`, `originalLocalClient()`, supplies the actual admitted `AndroidOriginalLocalClient` only after original native installation/history admission. It accepts no invented peer, path, key, clock or receipt. No qualified F-SCAD-AUTH or immutable F-SCAD-CORE history/UUID/operation mapping exists for this assignment. Existing uncertain device/company/key/request custody must be preserved. |
| B02 — real advances, actual payments and allocations | `adapters/catalog-store/.../LocalPurchasingContract.kt:13` exposes order approval, invoice recording and matching; `LocalPurchasingRecords.kt:62` has an UNSETTLED payable containing matched net/tax/match IDs. There is no live advance/payment-allocation producer for the frozen CORE cut. `adapters/sales-store/.../CashNonSaleMovementHandler.kt:160` expressly refuses new INVENTORY_SETTLEMENT with INVENTORY_SETTLEMENT_SOURCE_REQUIRED. A non-sale cash movement, expense or manually preseeded payable cannot supply A1/T1 history. This blocks CORE and the small/large/tax/settled fixture variants that require their own genuine money-allocation histories. |
| B03 — supplier-credit application lane | The observed live `LocalPurchasingProfile`, commands/reads, `LocalBranchCommerceRegistry` and purchasing history producer contain no supplier-credit/adjustment lane. The implementer's stage was not sealed/consumed by this executor. A later lane needs its real public command/codec, source/evidence/approval and allocation producer, current read/report projections, registered native history/recovery support and purchasing UI. Compilation of a stage cannot establish those workflows. |
| B04 — owned durable storage and independent observations | `core/database/.../RuntimeHistoryProfileV2.kt:20` sets owned Room version 7. `ProtectedLocalSchema.kt:36` rejects legacy master openers unless that version is 6; JVM `openLocalMasterService`/`openLocalMasterStore` therefore cannot lawfully create this fixture. `AndroidRuntimeHistoryStartup.kt:112` obtains the native owner's actual Room driver and uses `buildOwnedMasterRoom`. `DurableRoomProfile.kt:17` requires the production TRUNCATE/FULL file-backed profile. The available source binding for an independent observation of this owned profile is the qualified native read lifecycle: `SelfOwnedNativeHistoryCustody.openOriginalReadOnly()` and the full source-fixed traversal, actual close and exact post-close observation. That capability is not a UI/RPC or arbitrary-SQL test port. No qualified independent observer/restart fixture was supplied. Fresh public invoice reads alone are insufficient L2 evidence. |
| B05 — actual local boundaries and concurrent actors | `core/database/.../LocalMasterClient.kt:34` has execute/read/lookup; `LocalMasterEndpoint.kt:85` is the protected same-device supervised ingress. An interface implementation is not admitted LAN transport. K1/K2, their original employee identities and actual protected/admitted RPC connections have not been qualified for this suite. The genuine protected same-device endpoint can support its own L3 observations after qualification; a same-process client does not establish the separately required admitted-client RPC coverage, and fake transport cannot establish the required partition/source-race evidence. |
| B06 — controlled financial fault cuts | The endpoint documents cancellation/lost response as uncertainty and preserves the original operation identity. No qualified native/storage/OS fault binding with provable partially attempted writes, pre/post-commit cuts, response loss and process reap was supplied. Sleeps, timeout/spinner observations, generic mock failures or a new operation on retry cannot satisfy SCAD-09 or monetary overlays. |
| B07 — activated policy, approval and recovery actors | `LocalMasterClient.kt:91` exposes exact action preview/issue/lookup; `AndroidSelfOwnedMasterService.kt:154` exposes approval/administration only on the actual operational owner. These ports do not create P1/AP1/R1 grants, policy activation, device admission or employee journals. The frozen bounded grants, separate approval, revocation/account-switch histories and fresh scoped recovery sessions remain unqualified. Historical security/database fixture failures are retained and were not rerun or relabeled. |
| B08 — real return/cost history | F-SCAD-RETURN needs the original receipts, pinned old issue, actual dispatch, accepted claim and one linked variance. No qualified fixture/producer cut was supplied. Credit-only or fabricated zero stock cannot establish the required 250/300/50 distinction and immutable original history. |
| B09 — consistent restore with owned authority | `adapters/local-master-host/.../LocalMasterHostPorts.kt:40` pins the existing JVM host's backup configuration to schema 6; its maintenance and supervision ports require separately qualified named recovery and actual exclusive process custody. They are not an owned schema-7 restore route or writer-isolation proof. No compatible qualified recovery cut/target, original operation/outbox/claim coverage or continuing-write fixture exists for SCAD-11. A file copy or accepting runtime verifier is insufficient. |
| B10 — application/platform evidence | Installed purchasing UI, distinct paid/credit/due history and statement/report/cash observations, English/Arabic entry/display, all four activity profiles and each required platform/SQLite driver remain unexecuted. Android native qualification does not transfer to Windows/macOS/physical iPhone/iPad or hardware. |

## Exact 12-family execution inventory

The frozen NE rule at DESIGN.md:61 applies throughout. Preserve the additional
monetary duplicate/concurrency/pre/post-commit overlays at DESIGN.md:63–71 under
SCAD-02/03/08/12. The labels below identify existing design substeps; they do not
create new cases, change inputs or replace any assertion. coverage.json records
all original metadata and the complete frozen section reference for every family.

| Family / frozen section | Required binding and retained variants | Owner-dependent subset |
| --- | --- | --- |
| SCAD-01 — line 75 | Actual original invoice/receipt, prior advance, today's payment, agreed-source credit, fresh durable reread, two distinct subsequent cash settlements, separate statement/UI and unchanged stock/history/drawers. Use real purchasing/credit/settlement/cash APIs through the admitted master; B01–05/B10 block execution. | None of the CORE arithmetic is decision-blocked. |
| SCAD-02 — line 85 | The original three linked financial facts; original-invoice overwrite, posted-credit deletion and agreement-as-history-edit denials; upward-boundary duplicate/source/fault overlays. B01–07/B10. | Q-SCAD-01 label/type/input sign; explicit increase-in-payable arithmetic remains unchanged. |
| SCAD-03 — line 93 | All five denial groups; genuine unchanged AP1 approval offline; separately named bounded self-approval; exact credit-125 duplicate/source/fault overlays and original initiator/approver history. B01–07/B10. | Q-SCAD-04 exact mandatory evidence definition. Missing approval, unagreed source, changed binding, missing limits and ungranted self/manager authority remain unconditional denials. |
| SCAD-04 — line 101 | Every frozen cross-scope/device/session/quantity-only/central-service denial through direct mutation/read/recovery, lists/subscriptions/caches/export; adjustment without cash grant, then separately denied cash request. B01–05/B07/B10. | None. No central service is executed; local denials against those identities remain required. |
| SCAD-05 — line 109 | Original A1/T1 submission replay before/after credit; retained O5 duplicate transport/connections/restart; changed content/actor; second allocation of consumed N1; valid distinct N2; original-result/history conservation. B01–07/B10. | Q-SCAD-04 reference-only note duplication. Already-identified source conservation and operation identity are unconditional. |
| SCAD-06 — line 117 | Independent small-money credit; integer/display equality; large exact value through real storage/transport/read with no physical large payment; every frozen invalid-money input; original tax snapshot/current-config variant. B01–05/B07/B10. | Q-SCAD-01 upward-input sign/label and zero/signed variants; Q-SCAD-05 tax/cost policy. Small credit, large integer and listed invalid-input oracles remain unconditional. |
| SCAD-07 — line 129 | Saved actual K1/K2 schedules: same complete source; distinct sources with permitted serial/stale histories and explicit refreshed new request; credit versus separately evidenced cash settlement. B01–07. | Reference-only natural-key policy is not a reason to omit already-identified-source races. |
| SCAD-08 — line 137 | Before-arrival source with genuine eventual receipt/matching; genuine claim before invoice and later explicit allocation; accepted-return credit with one linked variance and immutable issue/dispatch; accepted-return monetary overlays. B01–08/B10. | Q-SCAD-03 pre-match/pre-invoice recognition timing; Q-SCAD-05 variance recognition timing. Original accepted-return 250/300/50 values and no invented stock/payment remain required. |
| SCAD-09 — line 147 | Request not reaching master; validation/pre-commit storage including meaningful partial-write/low-space cuts; committed lost reply; committed restart before reply; client Back/cancellation/termination while unknown; same-O9 recovery with WAN/standby absent and actual OS lifecycle evidence. B01–06/B10. | None. Lost response is not absence or reversal. |
| SCAD-10 — line 157 | Activated policy/session revocation before or after commit; unactivated intent distinction; changed/stale approval; lost reply then P1 sign-out/U1 sign-in; fresh scoped R1/AP1 lookup/recovery and original actor/approver retention; expired/revoked token denial. B01–07/B10. | None. Central intent/activation distinction is retained without running the held central phase. |
| SCAD-11 — line 167 | Actual coherent local cut with original A1/T1/credit/history, unresolved claim and pending outbox; qualified restore/old-writer isolation; original-ID lookup; genuine new continued-write credit; corrupt/truncated/wrong-key/wrong-branch denials; supported older copy with truthful missing-tail reconciliation. B01–04/B07/B09/B10. | None. Older-copy known-cut disclosure is not a zero-loss/current-balance pass. |
| SCAD-12 — line 177 | Exact-due credit/zero boundary and same-ID retry; excess source/residual, actual cash refund and later allocation; fully settled invoice source retention; separate refund/allocation duplicate/source/fault overlays with unresolved physical custody retained where required. B01–07/B10. | Q-SCAD-02 excess/residual/settled recognition model and follow-through. Exact credit-300/zero-due boundary is unconditional. |

## Lead execution handoff

F-SCAD-AUTH/CORE/SOURCE/UNMATCHED/RETURN remain **UNBOUND**, not synthetic UUID
assignments. No seed DB, private credentials, device/AVD reset, network/central
request, native/app execution, build/test, Git operation or change outside this
new executor directory occurred. No paused restoration design was consumed.

Actual read-only freeze verification command (from repository root):

```sh
sha256sum qa/pos/designs/supplier-credit-adjustment-v1/DESIGN.md qa/pos/designs/supplier-credit-adjustment-v1/OWNER-QUESTIONS.md qa/pos/designs/supplier-credit-adjustment-v1/manifest.json qa/pos/designs/supplier-credit-adjustment-v1/FREEZE.json
```

**Acceptance run command: unavailable / NOT_RUN.** There is no qualified
production fixture plus runnable harness consumer to invoke. No Gradle command
or native driver launch is proposed as if that path existed. The lead must first
qualify the original synthetic native authority and exact production seed history,
seal/integrate the actual credit/advance/settlement lane and compatible history
producers, and supply qualified independent observer/fault/transport bindings.
Then a separately assigned executor can wire the unchanged unambiguous variants
and publish exact lead-run commands; owner-dependent variants retain their
separately recorded decision/version gate.

All central implementation and verification remain HELD. The lead retains the
4 GiB disk / 6 GiB available-memory reserves and one-heavy-build ownership. This
stage has no generated binaries, database, test results or pass evidence.
