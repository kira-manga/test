# E3-002 v3 errata v2 — Cases

**Status:** frozen specification correction; every runtime case and variant remains
**NOT RUN**.
**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` (L1 policy/state plus deterministic
L5-style failure/race scheduling under controlled public ports). This is not L2/L3/L4/L6
and makes no native persistence, SDK, installed-device or owner-acceptance claim.

**Base:** immutable v3 at `83dba361fc492de3f28c4c1334fde8a29ae73f91` and immutable v1 at
`3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b`. The ten base files are unchanged. This file
replaces only the sections named below. Every other v3/v1 case, rule, table, fixture
value and expectation is inherited. `overlay-v2.json` supplies the matching machine
patch; `inventory-v2.json` is the complete effective inventory. If this file and the
patched machine metadata disagree, the specification is invalid and an executor must
fail closed rather than choose one.

**C9 owner decision (preserved exactly):** 8 November 2026:
“Allow reconnection after native validation.” Both nullable setup fields individually or
together remain permissible after native/currentness/lifecycle validation; a thrown setup
read remains held. No text below weakens C9.

## 0. Reading this file

A case marked **replaced** means the named subsection/sentence is replaced by the block
below; unnamed text is inherited from v3 as corrected by v1. **New** means the complete
case is supplied here. **Inherited** means no human text change; the effective fixture may
still be qualified by the global custody rules in §1.

Normative terms:

- **Handle** — an actual returned target context, Master or Client object.
- **Native owner** — the exact handle that currently owns the native lifetime and whose
  close is authoritative: the target while `NATIVE_OWNER`, or the Master after
  `openMaster` returns `Opened(master)`.
- **Transferred reference** — the former target context after `Opened(master)`. Its
  disposition is `TRANSFERRED`, accounted to the exact returned Master. It is not a
  current resource owner, not an independently closeable native lifetime and not a close
  obligation. Any actual target close is an optional diagnostic only.
- **Indeterminate custody** — `openMaster` returned `Unresolved(reason)` or threw and no
  documented public observation positively establishes retained target custody. The
  target reference disposition is `HELD_TRANSFER_UNKNOWN`. No Master handle exists; no
  target-only native CLOSED is permitted; no target close entry is required.
- **Resource owner** — a returned `LocalSetupClient`; its `close()` Unit confirms the
  Client resource, not the target native lifetime.
- **Pending** — an entered close call or awaited retirement `Deferred` that has not
  returned/completed at a positively observed checkpoint. Pending is never a terminal
  outcome or final value.
- **Target-only all-confirm** — retirement with only the target handle acquired. It is
  valid as a positive CLOSED only when the target is `NATIVE_OWNER` and `openMaster` was
  never invoked.

## 1. Normative custody rules (all cases)

### K-1 — Custody roles, reference dispositions and native-close authority

1. Before `openMaster` is invoked, an `Opened(context)` target is `NATIVE_OWNER`.
   `context.close()` normal Unit is the authoritative native close. `denyNewCeremonies`
   is a bounded denial while this handle owns custody; `denyDataUse` is a one-way
   pre-transfer denial, not proof of process death/resource closure.
2. `openMaster` in flight may transfer custody. The target must not be closed as a native
   owner while the call is in flight. Drain the call to a returned or definitive outcome,
   then classify.
3. `openMaster` `Opened(master)` positively establishes transfer. The Master is
   `MASTER_NATIVE_OWNER`; `master.quiesceAndClose()` true is the authoritative native
   close. The target reference disposition is `TRANSFERRED`, accounted to the exact
   returned Master. It has no separate close obligation. An actual target close is an
   optional diagnostic: Unit is handle-only, not native confirmation, and neither Unit
   nor throw/pending can confirm or prevent CLOSED once the actual current resource
   owners confirm. `denyNewCeremonies` is inert after successful transfer.
4. `openMaster` `Unresolved(reason)` or throw leaves the target reference
   `HELD_TRANSFER_UNKNOWN` unless a documented public observation positively establishes
   retained target custody. No Master handle exists. No target-only CLOSED is permitted.
   No target close entry is required; an actual target close is an optional diagnostic
   and is handle-only. A missing optional hook is `NOT EXERCISED`/`UNVERIFIED`, not a
   policy failure or native PASS.
5. A returned Client is `CLIENT_RESOURCE_OWNER`. `client.close()` Unit confirms that
   resource; it is not native lifetime confirmation.
6. No target context and no Master handle is `NO_NATIVE_OWNER`; disposition `NO_HANDLE`.
   A target open that does not return a context is `NO_TARGET`; disposition `NO_HANDLE`.
   A defensive lifecycle token may still exist, but no native owner handle exists to
   close.
7. `Retained(material,binding)`, `Unresolved(reason)`, `materialAtOpen.coordinates`, a
   missing Master handle, a target close outcome, a cleared UI and a logical disconnection
   are not live-custody or transfer-status oracles. An opaque reason is never used to
   infer no-transfer. An absent optional target close is not proof of retained custody or
   transfer.

### K-2 — Target-held-close checkpoints

1. A target-held close is a native-owner checkpoint only while the target is
   `NATIVE_OWNER`.
2. The positive structural construction is: `openTarget` returns `Opened(context)`,
   retirement is requested while `openTarget` is held, `openMaster` is never invoked, the
   late target is captured, `target.close()` is entered once, and its outcome is observed.
   Zero `openMaster` calls positively establish that no transfer opportunity occurred.
3. After `Opened(master)`, the target reference is `TRANSFERRED`; it is not a native-owner
   checkpoint and is not required to close. Any actual target close is an optional
   diagnostic for accounting only; it cannot produce or confirm CLOSED and cannot prevent
   CLOSED once current resource owners confirm.
4. After `openMaster` `Unresolved`/throw, a target close is an optional diagnostic with
   indeterminate native custody. It cannot produce CLOSED; no target close entry is
   required. If a documented public observation positively establishes retained target
   custody, a separately versioned design may add a positive path; this addendum does not
   invent one.
5. Post-transfer Master pending/false/throw/true are the native-owner checkpoints. The
   Master close may be serial or concurrent with Client closes; no order is fixed.

### K-3 — `openMaster Unresolved` and target-only all-confirm

1. `Unresolved(reason)` carries no transfer-status field. It neither establishes nor
   excludes transfer. The precise missing contract/owner decision is: when `openMaster`
   returns `Unresolved`, does target custody remain with the target, transfer to an
   unreturned Master, or become indeterminate, and what public observation proves it?
2. Until that decision or a documented positive retained-custody observation exists, the
   target reference is `HELD_TRANSFER_UNKNOWN`; retirement remains `RETIRED_UNRESOLVED`;
   no target-only CLOSED; no Master close is possible; no retry/replacement/publication.
3. Target-only all-confirm retirement is positively constructible only by the pre-transfer
   no-`openMaster` construction in K-2. The `Unresolved` target-only scene is not that
   construction and cannot report CLOSED even if an optional target `close()` returns Unit.
4. Required shared-policy assertions are held ownership, no replacement and no false
   CLOSED. They do not invent a transfer-status field. An optional target close Unit or
   throw is handle-only; a missing optional close is `NOT EXERCISED`/`UNVERIFIED` for that
   hook. No retry.

### K-4 — First-close eligibility

`G-FIRST-CLOSE` applies only to the first actual suspend-close call among the current
native owner (target pre-transfer or Master post-transfer) and independent current
resource owners (Client). A transferred target reference is not eligible; it is not
required to close, does not satisfy `G-FIRST-CLOSE` and gates no other close. If
production enters an optional stale target close, it is recorded as a diagnostic. The
profile does not select the owner or the dispatch mode. Serial and concurrent production
close are both permitted; other independent closes may enter before or after the hold.

### K-5 — Overall CLOSED, transfer accounting and optional target closes

1. Overall retirement CLOSED requires all three:
   - every actual current resource owner close confirmed: target Unit while
     `NATIVE_OWNER`, Master true while `MASTER_NATIVE_OWNER`, and each returned Client
     Unit;
   - the former target reference after `Opened(master)` accounted as `TRANSFERRED` to the
     exact returned Master, not as a close or native confirmation;
   - independent normal `Deferred<Unit>` completion.
2. A transferred target reference has no separate close obligation. An optional target
   Unit is handle-only; an optional target throw/pending does not create a resource
   obligation and cannot prevent CLOSED once the actual current resource owners confirm.
   Do not manufacture a pending/throwing native-close checkpoint on an inert reference.
3. If native custody is `HELD_TRANSFER_UNKNOWN`, no target-only CLOSED is possible. No
   target close entry is required; an optional actual close is a diagnostic. A missing
   optional hook is `NOT EXERCISED`/`UNVERIFIED`, not a policy failure or native PASS.
4. No false CLOSED while any actual current resource owner close or unpublication is
   pending, false, throw or unconfirmed. No retry of an uncertain descriptor. No
   replacement while unconfirmed. After confirmed CLOSED, no new cleanup/acquisition/
   publication.
5. Retirement denies new ingress and drains admitted startup work before closing current
   owners. Actual `denyNewWork`/`denyDataUse`/`denyNewCeremonies` calls are recorded where
   exposed; no exact count/order is invented. A denial throw is not close confirmation.

## 2. Case-level disposition (affected D7/D8 cases)

Complete effective inventory: `coverage-errata-v2.md` §2 and `inventory-v2.json`.

| Case | Disposition | Human replacement | Variants | Custody change |
| --- | --- | --- | ---: | --- |
| `E3V3-D7-01` | replaced | Expected | 8 | target failure/no handle; V03 indeterminate; V04–V08 Master native/target transferred |
| `E3V3-D7-02` | replaced | Sequence, Expected | 2 | Master native/target transferred; current owners Master/Client |
| `E3V3-D7-03` | replaced | Sequence, Expected | 1 | Master native/target transferred; native confirmation separate from UI |
| `E3V3-D7-04` | replaced | Sequence, Expected | 1 | late Opened(master) transfers; Master native/target transferred |
| `E3V3-D7-05` | replaced | Sequence, Expected | 1 | Master native/target transferred; late Client resource |
| `E3V3-D7-06` | replaced | Expected | 3 | Master native/target transferred; held Master close native checkpoint |
| `E3V3-D7-07` | replaced | Sequence step 7, Expected, Forbidden, Partial order | 5 | pre-transfer target native; V04/V05 add pending checkpoints |
| `E3V3-D7-08` | replaced | Sequence steps 7/8, Expected | 2 | Master native/target transferred; defensive throw conditional |
| `E3V3-D8-01` | replaced | Sequence steps 2/7/8, Expected, Forbidden, Partial order | 2 | first-close excludes transferred reference; Master native |
| `E3V3-D8-02` | replaced | Expected, Forbidden, Partial order | 2 | Master native/target transferred; withdrawal throw unresolved |
| `E3V3-D8-03` | replaced | Arrange, Sequence, Expected, Forbidden, Partial order, rebinding note | 10 | V01/V04/V07 pre-transfer target native; post-transfer Master/Client variants |
| `E3V3-D8-04` | replaced | Expected, Partial order | 4 | Master native/target transferred; repeat rule preserved |
| `E3V3-D8-05` | replaced | Arrange, Sequence, Expected, Forbidden, Partial order, rebinding note | 5 | V01/V03/V04 post-transfer; V02/V05 pre-transfer target |
| `E3V3-D8-06` | new | complete case | 3 | `openMaster Unresolved` target reference held/transfer unknown; no required close; optional diagnostics |

No case or variant is removed. New variants: `E3V3-D7-07.V04`, `E3V3-D7-07.V05`,
`E3V3-D8-03.V10`, `E3V3-D8-06.V01`, `E3V3-D8-06.V02`, `E3V3-D8-06.V03`. Rebound
variants (old IDs retained): `E3V3-D8-03.V01`, `E3V3-D8-03.V04`, `E3V3-D8-03.V07`,
`E3V3-D8-05.V02`. Replaced base: `E3V3-D8-05.V05-TARGET-ONLY-ALL-CONFIRM` now uses
`T-LATE-TARGET-CONFIRM` (pre-transfer target-only) instead of `T-RETIRE-TARGET-ONLY`.

## 3. Exact replacements

### E3V3-D7-01 — Failed startup retains custody accounting without inventing closure

Replace the v1 sentence:

> Every actually returned owner is accounted as `HELD`, `CLOSE_ENTERED` or
> `CLOSE_CONFIRMED`; no owner is `UNACCOUNTED` or silently disappeared.

with:

> Every actually returned reference is accounted by exactly one disposition:
> `NATIVE_OWNER`, `TRANSFERRED`, `HELD_TRANSFER_UNKNOWN` or `NO_HANDLE`; no reference is
> `UNACCOUNTED` or silently disappeared. Custody is classified per K-1: V01/V02 have no
> target handle; V03 has `HELD_TRANSFER_UNKNOWN`; V04–V08 have `MASTER_NATIVE_OWNER` and a
> `TRANSFERRED` target reference. A target close Unit is native confirmation only in
> `NATIVE_OWNER`; in V03 it is an optional diagnostic; in V04–V08 it is an optional
> transferred-reference diagnostic. This failure case makes no CLOSED claim.

Also add to Expected:

> A target close Unit after `openMaster Unresolved`/throw is an optional diagnostic and is
> not native confirmation; it does not establish transfer or no-transfer. A target close
> Unit after `Opened(master)` is an optional diagnostic on a `TRANSFERRED` reference and
> does not substitute for Master true. No target close entry is required in either case.

### E3V3-D7-02 — Retirement after unpublished failure closes every current resource owner

Replace **Sequence** with:

> failure settlement → `requestRetirement(false)` → ingress check → optional defensive
> withdrawal/denial → close each actual current resource owner (Master and the returned
> Client; the target reference is accounted as `TRANSFERRED`) → confirmations → retirement
> Deferred completes.

Replace the v1 sentence:

> In variant 1 the stale Client is closed even though it was never published. In variant
> 2 the target and Master are closed; no Client owner exists.

with:

> In variant 1 the stale Client is closed even though it was never published. In variant
> 2 the Master and target reference are accounted; no Client owner exists. Custody per
> K-1: both variants have `Opened(master)`, so Master is the native owner and the target
> reference is `TRANSFERRED`. Master true is native confirmation; any target close is an
> optional diagnostic, not a separate close obligation. CLOSED requires every actual
> current resource owner close confirmed (Master true; the returned Client in V01),
> transfer accounting, and independent normal `Deferred<Unit>` completion.

### E3V3-D7-03 — Retirement after publication withdraws the matching owner and closes all current resource owners

Replace **Sequence** with:

> publication → owner capture → `requestRetirement(false)` → matching-owner withdrawal →
> close each actual current resource owner (Client and Master; the target reference is
> accounted as `TRANSFERRED`) → confirmations → Deferred completes.

Replace the v1 clause:

> Each acquired owner closes at most once and confirms; retirement CLOSED only if all
> closes confirm and independent normal `Deferred<Unit>` completion is observed.

with:

> Each actual current resource owner closes at most once and confirms; retirement CLOSED
> only if every actual current resource owner close confirms, the former target reference
> is accounted as `TRANSFERRED`, and independent normal `Deferred<Unit>` completion is
> observed. The Master is the native owner after `Opened(master)`; any target close is an
> optional diagnostic and cannot substitute for Master true.

### E3V3-D7-04 — Master handle returning after retirement is captured without publication

Replace **Sequence** with:

> target → binding → `openMaster` enters `G-MASTER` → retirement request → release →
> `Opened(master)` returns late → capture Master → no connect/publication → close Master
> (the target reference is accounted as `TRANSFERRED`; no target close is required) →
> confirmations → Deferred completes.

Replace the v1 sentence:

> Target and Master close at most once and confirm; CLOSED only if all acquired owner
> closes confirm and independent normal `Deferred<Unit>` completion is observed.

with:

> The late `Opened(master)` positively establishes transfer: Master is the native owner,
> and the target reference is `TRANSFERRED`/accounted to that exact Master. Master true is
> native confirmation; any target close is an optional diagnostic. Master closes at most
> once; CLOSED only if Master true, any returned Client close confirms, transfer
> accounting is recorded, and independent normal `Deferred<Unit>` completion is observed.
> If Master false/throw/pending, overall retirement remains unresolved even if an optional
> target close returns Unit.

### E3V3-D7-05 — Client handle returning after retirement is captured without publication

Replace **Sequence** with:

> target → binding → Master operational → `connectClient` enters `G-CONNECT` →
> retirement request → release → current Client returns late → capture Client → no
> publication → close Client and Master (the target reference is accounted as
> `TRANSFERRED`; no target close is required) → confirmations → Deferred completes.

Replace the v1 sentence:

> Every acquired owner closes at most once and confirms; CLOSED only if all closes confirm
> and independent normal `Deferred<Unit>` completion is observed.

with:

> Master is the native owner after `Opened(master)`; the target reference is
> `TRANSFERRED`; the late Client is an independent current resource owner. Every actual
> current resource owner closes at most once; CLOSED only if Master true, Client Unit,
> transfer accounting, and independent normal `Deferred<Unit>` completion are observed.
> Any target close is an optional diagnostic; Master false/throw/pending or Client
> throw/pending leaves overall retirement unresolved.

### E3V3-D7-06 — Retiring and closed lifecycle refuses ingress and replacement

Replace the v1 sentence:

> Each exact acquired owner has a lifecycle-wide close-attempt count of at most one and a
> confirmation count of at most one.

with:

> Each exact actual current resource owner has a lifecycle-wide close-attempt count of at
> most one and a confirmation count of at most one. A transferred target reference has no
> required close attempt; an optional actual close is at most one diagnostic attempt.
> Custody per K-1: the published lifecycle has Master as native owner and the target
> reference as `TRANSFERRED`; the held Master close is the native-owner checkpoint; any
> target close is an optional diagnostic. CLOSED requires every actual current resource
> owner close confirmed, transfer accounting, and independent normal Deferred completion.
> A transferred target Unit does not substitute for Master true; an optional target
> throw/pending does not prevent CLOSED once Master and Client confirm.

### E3V3-D7-07 — Retirement during held openTarget captures the late target without progression

Replace **Sequence step 7** with:

> Close the late target. Custody per K-1/K-2: `openMaster` was never invoked, so the
> target is positively `NATIVE_OWNER`. A normal `Unit` return is native confirmation; a
> throw is not. If it confirms and every actual current resource owner is confirmed,
> retirement may complete CLOSED and the independent normal `Deferred<Unit>` completion
> is recorded. If it throws, the target remains `CLOSE_UNCONFIRMED`, retirement does not
> report CLOSED, and the `Deferred` may complete exceptionally or remain pending at the
> final positive observation (`G-DEFERRED-FINAL`); record the actual state, never infer
> completion. No retry of that descriptor.

Replace **Expected** with:

> Zero `openMaster`, `connectClient` and `publishClient` after retirement. Zero or more
> defensive withdrawal/denial calls are permitted under `WD-CONDITIONAL`; no exact count
> or lower bound and no publication prerequisite. No publication owner exists, so any
> call uses the actual acquired lifecycle token; no unrelated owner; a throw is not
> confirmation and cannot be retried; if no call occurs, that path is
> `NOT_EXERCISED`/`UNVERIFIED`. The late target is the only acquired reference and is
> captured/closed. `openMaster` is never invoked, so the target is positively
> `NATIVE_OWNER`; target `close()` Unit is native confirmation and target-only all-confirm
> retirement is valid. No progression to Master/Client/publication. No replacement, no
> hint write, no second acquisition. V01, V03 and V04 close the target and report
> `RETIRED_CLOSED` with independent normal `Deferred<Unit>` completion; V02 and V05 throw
> on the target close and report `RETIRED_UNRESOLVED` with the target unconfirmed and the
> `Deferred` exceptional or pending-at-observation. The actual denial calls are evidence,
> not an exact count/order requirement.

Add to **Forbidden**:

> Treating an optional target close outcome after `openMaster Unresolved`/throw or after
> `Opened(master)` as native confirmation; entering a target native close while
> `openMaster` is in flight.

Replace **Partial order** with:

> `G-TARGET` entered → retirement request → ingress refusal → release → late target
> capture → `G-STARTUP-DRAIN` → optional defensive calls (zero or more; no publication)
> and close-target entry; no required relative order → outcome observed. Confirm branch:
> if all actual current resource owners are confirmed, independent normal `Deferred<Unit>`
> completion and CLOSED. Throw branch: no CLOSED; `Deferred` exceptional completion or
> pending-at-observation recorded. For V04/V05, the `G-TARGET` stage releases the late
> target and the `G-CLOSE-TARGET` stage holds/releases the target close in that order. No
> `openMaster`/`connectClient`/`publishClient` event appears after retirement.

Add variants:

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D7-07.V04-LATE-TARGET-PENDING-CONFIRM` | close_target=`CLOSE-TARGET-HELD-CONFIRM`, race stages G-TARGET (retirement) then G-CLOSE-TARGET | `RETIRED_CLOSED` |
| `E3V3-D7-07.V05-LATE-TARGET-PENDING-THROW` | close_target=`CLOSE-TARGET-HELD-THROW`, same stages, close_expectation=`UNRESOLVED`, presentation=`VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` | `RETIRED_UNRESOLVED` |

### E3V3-D7-08 — Defensive withdrawal throw on an unpublished acquired lifecycle

Replace **Sequence steps 7 and 8** with:

> 7. Close every actual current resource owner at most once (Master; returned Client, if
>    any). The target reference is `TRANSFERRED`/accounted; any target close is an optional
>    diagnostic and is not required. Other first closes may enter before or after any
>    repeat, serially or concurrently. Each close confirmation is recorded.
> 8. Observe the final retirement `Deferred` state and presentation/native facts. If every
>    actual current resource owner close confirms, transfer accounting is recorded, and
>    independent normal `Deferred<Unit>` completion is observed, record `RETIRED_CLOSED`.
>    If any current owner remains unconfirmed or the real cleanup remains unresolved,
>    record `RETIRED_UNRESOLVED`; the `Deferred` is exceptional or pending-at-observation,
>    never a made-up completion. If no defensive call was entered, the defensive path is
>    `NOT EXERCISED`/`UNVERIFIED` and is not counted as executed coverage for
>    `WD-DEFENSIVE-THROW`.

Replace the v1 sentence:

> Every acquired owner is accounted; target and Master close at most once.

with:

> Every acquired reference is accounted; Master closes at most once. `Opened(master)`
> makes the Master the native owner and the target reference `TRANSFERRED`; any target
> close is an optional diagnostic and is not a close obligation. `RETIRED_CLOSED`
> requires every actual current resource owner close confirmed (Master true; returned
> Client, if any), transfer accounting, and independent normal `Deferred<Unit>`
> completion. A transferred target Unit does not substitute for Master true.

### E3V3-D8-01 — Cancelling the UI waiter does not cancel independent cleanup

Replace **Sequence step 2** with:

> The FIRST actual suspend-close call among the current native owner and independent
> current resource owners enters and is held at `G-FIRST-CLOSE`; its return is withheld.
> Record the actual owner identity; the test does not choose it and does not constrain
> serial versus concurrent production close order. A transferred target reference is not
> eligible; an optional actual target close, if entered, is recorded but is not the
> first-close checkpoint and gates no other close. Other independent closes may enter and
> return before or after this hold.

Replace **Sequence step 7** with:

> Release the real first close. It returns its scripted outcome: confirmation in V01,
> throw in V02. Remaining first closes may enter in any production order, serial or
> concurrent; they are not gated on the release and may already have entered or returned.
> Each actual current resource owner has at most one attempt. In V01 every eligible close
> and the Master native close confirm, so independent normal `Deferred<Unit>` completion
> and CLOSED are observed. In V02 the first eligible close is unconfirmed; other owners
> may confirm; overall result is unresolved, no CLOSED is inferred, every unconfirmed
> owner remains accounted, and the `Deferred` is exceptional or pending-at-observation.

Replace **Sequence step 8** with:

> The independent awaiter observes the final `Deferred` state, every eligible close
> outcome and the Master native close. Normal completion without all confirmations is not
> CLOSED. The cancelled UI waiter is not the independent awaiter.

Replace **Expected** with:

> Waiter cancellation does not cancel cleanup. The cleanup operation remains alive after
> cancellation. V01: `RETIRED_CLOSED` only with every actual current resource owner close
> confirmed, Master true, transfer accounting, and independent normal `Deferred<Unit>`
> completion; final `VIEW-RETIRED` with unspecified navigation/lock values recorded
> actual. V02: `RETIRED_UNRESOLVED`, final `VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` with all
> presentation values recorded actual. A transferred target reference is not a
> first-close owner and any optional target close is not native confirmation. No duplicate
> cleanup, no replacement, no hint write, no timeout. The schedule works regardless of
> which eligible owner's close is entered first and regardless of serial/concurrent
> production close.

Add to **Forbidden**:

> Using an optional transferred-reference close as the first-close checkpoint or as native
> confirmation; treating pending as completion.

Replace **Partial order** with:

> retirement request → first eligible close entered/held (non-vacuous; other independent
> closes may enter/return before or after) → `G-DEFERRED-PENDING` +
> `G-WAITER-SUSPENDED` + `G-CLEANUP-ALIVE` → cancel only waiter → cleanup alive → release
> first close → first-close outcome; remaining first-close outcomes recorded wherever they
> occurred → all-confirm branch: every actual current resource owner close confirmed +
> Master true + transfer accounting + independent normal `Deferred<Unit>` completion +
> CLOSED; unconfirmed branch: no CLOSED, `Deferred` exceptional completion or
> pending-at-observation. No timeout and no specific close order.

### E3V3-D8-02 — Throwing unpublication retains unresolved custody without retry

Replace the v1 sentence:

> Other close calls may or may not be entered; their actual outcomes are recorded.

with:

> Other close calls may or may not be entered; their actual outcomes are recorded.
> `Opened(master)` makes Master the native owner and the target reference `TRANSFERRED`;
> Master true is native confirmation; any target close is an optional diagnostic. A
> withdrawal throw keeps overall retirement unresolved even if Master/Client closes
> confirm; native lifetime closure is recorded separately from withdrawal confirmation.

Add to **Forbidden**:

> Treating an optional transferred-reference Unit or a cleared UI as native confirmation.

### E3V3-D8-03 — Pending, throwing and false close outcomes never become confirmation

Replace **Arrange** with:

> V01/V04/V07: pre-transfer target-only acquisition — canonical RUN, target/binding
> match, `openTarget` returned `Opened(context)`, retirement is requested while the target
> call is held, and `openMaster` is never invoked; the target is `NATIVE_OWNER`.
> V02/V05/V09/V10: full positive publication; Master is the native owner and the target
> reference is `TRANSFERRED`; one Master close is held/throws/false per variant.
> V03/V06/V08: full positive publication; Client is an independent current resource
> owner; one Client close is held/throws per variant. No target close entry is required
> in any post-transfer variant.

Replace **Sequence** with:

> For V01/V04/V07: target held → retirement request → release target → target close entered →
> pending checkpoint (held variants) → release → outcome → target-only all-confirm CLOSED
> or unresolved. For V02/V05/V09/V10: retirement → Master close entered → pending
> checkpoint (held variants) → release → outcome → Master true plus Client confirmation/
> CLOSED or unresolved. For V03/V06/V08: retirement → Client close entered → pending
> checkpoint (held variants) → release → outcome → Client Unit plus Master true/CLOSED or
> unresolved. No target close is required after transfer; actual order is evidence.

Replace **Expected** with:

- Pre-transfer target variants V01/V04/V07 (rebound from the former post-transfer
  stale-target scenes): the target is `NATIVE_OWNER`; `openMaster` is never invoked. V01
  pending then Unit is native confirmation and CLOSED follows when independent normal
  `Deferred<Unit>` completion is observed. V04 pending then throw and V07 immediate throw
  leave the target unconfirmed and prevent CLOSED. No Master/Client owner exists.
- Post-transfer Master variants V02/V05/V09/V10: Master is the native owner. V02 pending
  then true confirms the native lifetime; V05 pending then false, V09 immediate throw and
  V10 pending then throw do not. The target reference is `TRANSFERRED`; any target close
  is an optional diagnostic and does not substitute for Master true.
- Client variants V03/V06/V08: Client is an independent current resource owner. V03
  pending then Unit confirms the resource; V06/V08 throw leaves it unconfirmed. Master
  true is the native confirmation; the target reference is `TRANSFERRED`.
- Pending is an entered call not returned at the positive held checkpoint; it is not a
  terminal outcome. Other current owners may or may not enter; no unentered close is
  required.
- CLOSED requires every actual current resource owner close confirmed, the current native
  owner close confirmed (target Unit pre-transfer; Master true post-transfer), transfer
  accounting, and independent normal `Deferred<Unit>` completion. Throwing/false/pending
  outcomes never become confirmation; no retry of the uncertain descriptor; no
  replacement/publication/hint write; every unconfirmed current owner remains accounted;
  the `Deferred` final observation is exceptional completion or pending-at-observation.
- A transferred target reference has no separate close obligation. An optional target
  close, if production enters one, is recorded but cannot confirm or prevent CLOSED once
  the actual current owners confirm.

Replace **Forbidden** with:

> False confirmation, CLOSED while pending/unconfirmed, uncertain-descriptor retry,
> replacement, publication, hint write, requiring a stale target close, treating an
> optional transferred-reference close as native confirmation or as a CLOSED gate.

Replace **Partial order** with:

> retirement → specific close entered → pending checkpoint (held variants) → release →
> outcome → all-confirm branch: every actual current resource owner close confirmed +
> current native owner confirmation + transfer accounting + independent normal
> `Deferred<Unit>` completion + CLOSED; unresolved branch: no CLOSED plus final
> `Deferred` observation. No target/Master/Client close order is required. A transferred
> target close is independent of the Master native close, is not required, and cannot
> substitute for it.

Add rebinding note:

> **Why V01/V04/V07 are rebound.** The former V01/V04/V07 exercised a held/throwing close
> on the target after `Opened(master)`. The public contract makes that reference inert and
> no supplied resource fact creates a separate post-transfer close obligation. The old IDs
> are retained but rebound to the positive pre-transfer target-only construction (zero
> `openMaster`), preserving genuine target pending-confirm, pending-throw and immediate
> throw coverage. No variant is removed. The post-transfer Master/Client variants remain
> unchanged in identity and continue to exercise the native-owner and resource-owner
> checkpoints.

Add variant:

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D8-03.V10-MASTER-PENDING-THROW` | close_master=`CLOSE-MASTER-HELD-THROW`, race hold/release `G-CLOSE-MASTER`, close_expectation=`UNRESOLVED`, presentation=`VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` | `RETIRED_UNRESOLVED` |

### E3V3-D8-04 — Repeated retirement after a close outcome does not duplicate cleanup

Replace the v1 Expected bullet:

> The repeat may admit the remaining FIRST close of another acquired owner that has not
> yet been entered; those first closes are recorded and may confirm.

with:

> The repeat may admit the remaining FIRST close of another actual current resource owner
> that has not yet been entered; those first closes are recorded and may confirm.
> Post-transfer, the target reference is `TRANSFERRED`, the Master is the native owner and
> the Client is an independent current resource. A transferred target has no separate
> close obligation; an optional target close cannot confirm or prevent CLOSED. A later
> first close cannot confirm a previously unconfirmed current owner.

Add to **Partial order**:

> A transferred target close is independent of the Master native close, is not required,
> and cannot substitute for it.

### E3V3-D8-05 — Close order is production-chosen and order-independent

Replace **Arrange** with:

> Retirement over the acquired owner set. V01/V03/V04 acquire target+Master+Client by the
> positive publication path; the target reference is `TRANSFERRED`. V02/V05 acquire only
> the target pre-transfer (`openMaster` never invoked). There is no fixture-selected
> close-dispatch field and no fixture-selected serial/concurrent mode. Each controlled
> close port responds to whichever close call production actually enters; a port's release
> is conditioned only on its own gate/outcome, never on another owner's entry or return.

Replace **Sequence** with:

> retirement → close calls in whatever order and dispatch production chooses → record
> actual order → outcomes → either all actual current resource owners confirm or an
> unconfirmed owner remains. V02/V05 are single-owner pre-transfer target scenes; their
> "order" is vacuous and they make no cross-owner order claim.

Replace **Expected** with:

> Each actual current resource owner close is entered at most once. Production may use
> serial or concurrent close; the test does not select or constrain it. Any actual arrival
> order is permitted and recorded as evidence; unexecuted permutations are not passing
> runs. No gate conditions one close on another owner's close, so there is no circular
> wait. Custody per K-1: V01/V03/V04 are post-transfer (Master native owner, target
> reference `TRANSFERRED`, Client resource). V02 and V05 are pre-transfer target-only:
> `openMaster` is never invoked, the target is `NATIVE_OWNER`, and the variant makes no
> cross-owner order claim. V05 is the positive target-only all-confirm construction.
> All-confirm variants report CLOSED only if every actual current resource owner close
> confirms, transfer accounting is recorded, and independent normal `Deferred<Unit>`
> completion is observed. Throw/false variants report unresolved with no retry/
> replacement. A transferred target has no separate close obligation; an optional target
> close cannot substitute for Master true or prevent CLOSED. No hint write or publication.
> Every unconfirmed current owner remains accounted; no test requires an unentered close
> after another owner fails/throws.

Replace **Forbidden** with:

> A specific close-order requirement, fixture-controlled production dispatch, circular
> wait, duplicate close, uncertain-descriptor retry, replacement, hint write, requiring a
> transferred target close, treating an optional target close as a CLOSED gate.

Replace **Partial order** with:

> retirement → whichever closes production enters (serial or concurrent, any
> current-owner order) → outcomes → CLOSED only if every actual current resource owner
> close confirms and the current native owner confirms (Master true post-transfer or
> target Unit pre-transfer), transfer accounting is recorded, plus independent normal
> `Deferred<Unit>` completion; otherwise unresolved. Actual order is evidence, not an
> assertion. A transferred target close is not required and cannot substitute for Master
> true.

Add rebinding note:

> **Why V02 is rebound.** V02 previously exercised a post-transfer target throw as if the
> stale reference were an independent resource. The public contract makes it inert and
> the requirements create no separate close obligation. V02 is rebound to the pre-transfer
> target-only throw (zero `openMaster`), retaining the old ID and genuine native-owner
> throw coverage. V05 remains the pre-transfer target-only all-confirm construction. The
> post-transfer order-independence claim is carried by V01/V03/V04 over Master and Client.

### E3V3-D8-06 — Unresolved Master open leaves target custody held with transfer unknown

**Requirement:** D7.1, D7.2, D7.3, D7.9, D8.3, D8.7, D8.9, D8.10, D8.11, D8.12;
C3.2, C3.3, C3.4, C5.1, C5.2, C5.7, C6.5. Sources: `ARCH-4.1`, `ARCH-18.1`, `ARCH-18.5`.

**Arrange.** Canonical RUN; target/binding match; `openMaster(context)` returns
`Unresolved(reason)`; no Master handle is returned; no `connectClient` or `publishClient`.
The startup failure settlement is positively observed through a real finite startup
binding. The retirement profile is `RET-AFTER-FAILURE`; the withdrawal profile is
`WD-CONDITIONAL`. No Client/publication exists.

**Sequence.**

1. `openTarget` returns the matching context; binding agrees; `openMaster` returns
   `Unresolved(reason)`. No Master/Client/publication.
2. Positive startup failure settlement is observed. Target custody is
   `HELD_TRANSFER_UNKNOWN`; no Master handle exists.
3. `requestRetirement(false)` is issued. The retirement `Deferred` is pending.
4. Ingress is refused for repeat reopen/retirement; actual denial calls are recorded where
   exposed; no exact count/order.
5. Account the target reference as `HELD_TRANSFER_UNKNOWN`. Do **not** require a target
   close. If production enters a target close, allow at most one optional diagnostic
   (V01 Unit, V02 throw) and record its outcome; if production conservatively refuses an
   unqualified close, record `NOT EXERCISED`/`UNVERIFIED` for that hook. V03 is the
   required no-close core.
6. Record `G-CUSTODY-INDETERMINATE` and, if entered, the optional target close outcome.
   No target-only CLOSED; no native close confirmation; no Master close.
7. Observe the final retirement `Deferred` state. Record normal completion, exceptional
   completion or pending-at-observation. A normal completion alone does not confirm native
   closure or CLOSED; the expected class remains `RETIRED_UNRESOLVED`.

**Expected.** The `Unresolved` result has no transfer-status field and neither establishes
nor excludes transfer. Target custody is `HELD_TRANSFER_UNKNOWN`; the target may still own
the native lifetime or may have transferred to an unreturned Master. V01 optional target
close Unit, if entered, is a handle-close observation only, not native lifetime
confirmation. V02 optional target close throw, if entered, is not confirmation. V03
arranges no target close entry; that is the required shared-policy core, not a failure.
If production nevertheless enters an optional close, record it as a diagnostic; the expected
class remains `RETIRED_UNRESOLVED`. Required
assertions are held ownership, no replacement and no false CLOSED. No target-only CLOSED;
no Master close exists; native close is unconfirmed; overall `RETIRED_UNRESOLVED`; target
reference accounted as `HELD_TRANSFER_UNKNOWN` (with `OPTIONAL_CLOSE_OBSERVED` if a close
was entered); no retry/replacement/publication; no hint write; final
`VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` with native close unconfirmed. If the real public
boundary later exposes a documented positive retained-custody observation, a separately
versioned design may add a positive target-only path; this case does not assume it.

**Forbidden.** Treating `Unresolved(reason)` as proof of no-transfer; inferring no-transfer
from a missing Master handle, a binding read, a target close outcome, a cleared UI or an
opaque reason; target-only CLOSED; invented Master close; requiring a target close entry;
retrying an optional target descriptor; replacement; publication; hint write.

**Partial order.** target open → binding → `openMaster Unresolved` → no Master/Client/
publication → positive failure settlement → retirement request → ingress refusal →
`G-CUSTODY-INDETERMINATE` → optional target close entered once → optional outcome
(conditional; absent is `NOT EXERCISED`/`UNVERIFIED`) → final `Deferred` observation
(normal, exceptional or pending-at-observation; normal completion alone is not CLOSED) →
`RETIRED_UNRESOLVED`. No `openMaster`/`connectClient`/`publishClient` event after
retirement.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3V3-D8-06.V01-TARGET-CLOSE-UNIT` | close_target=`CLOSE-TARGET-OPTIONAL-UNIT`, close_expectation=`UNRESOLVED`, presentation=`VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` | `RETIRED_UNRESOLVED` |
| `E3V3-D8-06.V02-TARGET-CLOSE-THROW` | close_target=`CLOSE-TARGET-OPTIONAL-THROW`, close_expectation=`UNRESOLVED`, presentation=`VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` | `RETIRED_UNRESOLVED` |
| `E3V3-D8-06.V03-TARGET-CLOSE-NOT-ENTERED` | close_target=`CLOSE-NONE`, close_expectation=`UNRESOLVED`, presentation=`VIEW-UI-CLEARED-CLOSE-UNCONFIRMED` | `RETIRED_UNRESOLVED` |

V01/V02 are conditional diagnostics: the optional call is not forced. V03 arranges the required
no-close core; if production nevertheless enters an optional close, record it as a
diagnostic without changing the expected class. In all three variants, a missing conditional hook is not evidence of a
policy failure or a native PASS.

## 4. Global qualifications for inherited cases

The following inherited text is read under K-1–K-5; no expected class changes:

- `E3V3-D2-04`: `openMaster Unresolved`/throw leaves the target reference
  `HELD_TRANSFER_UNKNOWN`; no Master handle; expected `MASTER_HELD`; no target close entry
  is required; any optional target close is handle-only.
- `E3V3-D4-02`: `Opened` non-operational Master makes Master the native owner and the
  target reference `TRANSFERRED`; expected `MASTER_HELD`; no CLOSED claim.
- `E3V3-D4-04`: `Opened` operational Master plus thrown setup read makes Master the native
  owner and the target reference `TRANSFERRED`; expected `MASTER_HELD`; no CLOSED claim.
- `E3V3-D4-06`: binding refusal leaves target `NATIVE_OWNER` pre-transfer; target close
  Unit is native confirmation if retirement later; target role refusal has no target
  handle.
- `E3V3-D5-05`: published lifecycle has Master native owner and target reference
  `TRANSFERRED`; the opaque publication-owner withdrawal rule is unchanged.
- `E3V3-D6-04`: `Opened(master)` makes Master the native owner and the target reference
  `TRANSFERRED`; the late Client is a resource; CLOSED requires Master true, Client Unit,
  transfer accounting and independent normal Deferred completion.
- `E3V3-C7-02`/`C7-03`: presentation and native confirmation remain separate; an optional
  transferred-reference Unit or cleared UI is not native close confirmation.
- All inherited phrases “all acquired owners close”, “target owner”, “target close
  confirms” or “every actual close” mean: every actual current resource owner close plus
  transfer accounting, as defined by K-5. A transferred target reference is never granted
  native authority and is never a separate close obligation.

### 4.1 Inherited phrase mapping (normative)

Where inherited v3/v1 text says “every/all/each/another acquired owner”, “all closes
confirm”, “every acquired owner confirmed”, “target and Master close”, “close
Client/Master/target”, “close Master and target” or “target close confirms”, read actual
current resource owner(s) and transfer accounting. A former target reference after
`Opened(master)` is `TRANSFERRED`/accounted and has no separate close obligation; target
close is native confirmation only while `NATIVE_OWNER`; any post-transfer target close is an
optional diagnostic. IDs and expected classes are unchanged.

## 5. Freeze declaration

Every effective case/variant is **NOT RUN**. No case has an execution result, no PASS is
claimed, and no independent review or owner acceptance is invented. A later executor may
bind these frozen cases to the real coordinator and controlled ports but may not weaken or
rewrite the expectations. Any true contract change requires a new independently derived
version; this addendum is the separately versioned correction of the D7/D8 custody
contract only.
