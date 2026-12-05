# E3-002 v3 errata v2 — Native target/Master custody, transfer accounting and optional target-close diagnostics

**Status:** frozen specification addendum; all runtime cases and variants **NOT RUN**.
This directory is an independently versioned correction of the D7/D8 ownership contract.
It is an addendum to the immutable v3 design and v3 errata v1, not a replacement copy.
It contains no application result and makes no implementation, native, device or
owner-acceptance claim.

**Base:**

- `qa/pos/designs/foundation-existing-only-startup-v3/` at immutable commit
  `83dba361fc492de3f28c4c1334fde8a29ae73f91`.
- `qa/pos/designs/foundation-existing-only-startup-v3-errata-v1/` at immutable commit
  `3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b`.
- Main contains both. The five v3 files and the five v1 files remain byte-for-byte
  unchanged. Their pins are in `overlay-v2.json.base` and are verified by `resolve.py`.

**Effective model:** immutable v3 fixtures → v1 overlay → v2 overlay → template/variant
resolution. The effective inventory is 41 cases / 168 variants. Every one is `NOT RUN`.

## 1. Why this addendum exists

The supplied public lifetime contract distinguishes a target context from an
independently closeable native lifetime:

- `SelfOwnedLocalSecurityContext` is a native factory bounded UI-facing handle. It owns
  no Room pool or employee session.
- `denyNewCeremonies` is a bounded denial while the handle still owns custody and is
  inert after successful transfer.
- `denyDataUse` is a one-way pre-transfer denial, not proof of process death or resource
  closure.
- `close`: “After transfer only the new owner may close the native lifetime; this stale
  handle is inert.”
- `readOriginalNativeBinding` returns `Retained(material,binding)` for the original
  N-only positive record or `Unresolved(reason)`; it is not live custody.
- `LocalSetupNativeServices.openMaster` receives the exact target context and returns
  `Opened(master)` or `Unresolved(reason)`. The `Unresolved` public result carries no
  explicit transfer-status field.

v3 and v1 correctly distinguished returned handles from calls in flight, but their D8
close cases still treated the target as an independently closeable native owner after a
positive publication, and D8-05 V05 treated a `Master Unresolved` target-only scene as an
all-confirm CLOSED. The first v2 proposal corrected the CLOSED fabrication but overreached
in the opposite direction: it required every stale target reference to receive its own
close and allowed a pending/throwing stale close to prevent CLOSED even after the actual
Master and independent Client had confirmed. Neither requirement is supported by the
supplied public contract or by a named original requirement. This revised addendum
withdraws that overreach.

The findings are:

1. **Target-held close is valid only pre-transfer.** After `openMaster` returns
   `Opened(master)`, the Master is the native owner. The former target reference is
   positively accounted as `TRANSFERRED` to that exact Master. It is not a current
   resource owner, not an independently closeable native lifetime and not a separate close
   obligation. `target.close()` Unit after transfer is at most an optional diagnostic
   observation; it cannot substitute for `master.quiesceAndClose() == true`.
2. **No original requirement or public resource fact creates a post-transfer target close
   obligation.** `DOMAIN-8` records exclusive local database/runtime ownership as a
   master lifecycle/authority fact; it does not make an inert target handle a resource.
   `ARCH-18.1` and `ARCH-18.5` require clean drain, resolution of in-flight work and
   retirement/isolation of the old master authority; they do not require a second close of
   a stale target reference. The public `close` fact expressly says only the new owner may
   close the native lifetime and the stale handle is inert. The prior “every stale target
   must close” rule is therefore withdrawn, not fitted to implementation behavior.
3. **`openMaster Unresolved` does not establish or exclude transfer.** It has no
   transfer-status field. Without a documented positive retained-custody observation,
   target custody is indeterminate. The target reference is `HELD_TRANSFER_UNKNOWN`; no
   target-only CLOSED is permitted and **no target close entry is required**. A missing
   Master handle, an opaque reason, a binding read, a target close outcome, a cleared UI
   or a conservative refusal to close is not proof of no-transfer.
4. **Positive target-only all-confirm is still constructible, but only pre-transfer.**
   The valid construction is: `openTarget` returns `Opened(context)`, retirement is
   requested while `openTarget` is held, `openMaster` is never invoked, the late target
   is captured, `target.close()` returns Unit, no Master/Client owner exists,
   `G-STARTUP-DRAIN` is observed, and independent normal retirement `Deferred`
   completion is observed. D7-07 V01/V03/V04, D8-03 V01 and D8-05 V05 exercise this
   construction.
5. **Transfer accounting is mandatory; stale-handle close accounting is not.** Every
   returned reference receives exactly one disposition: `NATIVE_OWNER`, `TRANSFERRED`,
   `HELD_TRANSFER_UNKNOWN` or `NO_HANDLE`. A `TRANSFERRED` reference is accounted through
   the exact returned Master; it must not disappear from the ledger and must not be
   counted as a target close or native confirmation. Actual current resource owners
   (the Master, each returned Client, or the pre-transfer target) are the close
   obligations.
6. **Indeterminate custody preserves optional close scripts without inventing a
   transfer-status field.** Required shared-policy assertions are held ownership, no
   replacement and no false CLOSED. If production enters a target close, its Unit/throw
   is an optional diagnostic and handle-only; if production conservatively refuses an
   unqualified close, that conditional hook is `NOT EXERCISED`/`UNVERIFIED`, not a policy
   failure or a native PASS.
7. **First-close checkpoints exclude transferred references.** D8-01's first actual
   suspend-close checkpoint applies to the current native owner (target pre-transfer,
   Master post-transfer) and independent current resource owners (Client). A transferred
   target reference has no required close and does not satisfy `G-FIRST-CLOSE`.

## 2. Adjudication answers

### 2.1 Which owner holds native close responsibility at each checkpoint?

| Checkpoint | Current native/resource owners | Target reference disposition | Evidence |
| --- | --- | --- | --- |
| `openTarget` in flight | None yet | `CALL_IN_FLIGHT` | No returned context |
| `openTarget` `Opened(context)`, before `openMaster` | Target context | `NATIVE_OWNER` | `target.close()` Unit is native confirmation |
| `openMaster` in flight | Indeterminate; transfer may occur | `TRANSFER_IN_FLIGHT` | Do not close target as native owner; drain the call |
| `openMaster` `Opened(master)` | Master; each returned Client | `TRANSFERRED`/accounted to the exact Master | `master.quiesceAndClose()` true is native confirmation; Client Unit is resource confirmation; any target close is optional diagnostic |
| `openMaster` `Unresolved(reason)` or throw | Indeterminate; no Master handle | `HELD_TRANSFER_UNKNOWN` | No target-only CLOSED; no required target close; optional actual close is handle-only |
| Target `close()` Unit while `NATIVE_OWNER` | Closed | `CLOSE_CONFIRMED` | Native lifetime confirmation |
| Target `close()` Unit while `TRANSFERRED` | Unchanged | `TRANSFERRED` | Optional diagnostic only; not native confirmation; cannot prevent CLOSED |
| Target `close()` Unit while `HELD_TRANSFER_UNKNOWN` | Unchanged | `HELD_TRANSFER_UNKNOWN` | Optional diagnostic; native closure unconfirmed |
| Master `quiesceAndClose()` true | Closed | Unchanged | Native lifetime confirmation |
| Master `quiesceAndClose()` false/throw/pending | Master unresolved | Unchanged | Not confirmation |
| Client `close()` Unit | Native lifetime unchanged | Unchanged | Client resource confirmation only |

The publication owner remains the opaque object captured from `publishClient`; it is not
assumed to be the target, Master or Client. Custody roles and reference dispositions are
test metadata, not new public APIs.

### 2.2 When can a target-held-close checkpoint be positively exercised?

Only while the target is `NATIVE_OWNER`:

- **Structural positive construction:** `openTarget` returned `Opened(context)` and
  `openMaster` was never invoked. Retirement is requested while `openTarget` is held, so
  the coordinator cannot proceed to `openMaster`; the late target is captured and closed.
  This is positively established by zero `openMaster` calls. D7-07 V01/V03/V04, D8-03
  V01/V04/V07 and D8-05 V02/V05 use it.
- **Conditional positive retained-custody observation:** after `openMaster`
  `Unresolved`/throw, a documented public observation (for example an effective
  `denyNewCeremonies` bounded denial under its declared semantics) may positively
  establish that the target still owns custody. The supplied public facts do not state
  an observable result for that method, so no runtime variant assumes it. If the
  execution revision exposes no such observation, the path is `UNVERIFIED-CUSTODY`, not
  PASS.
- **Post-transfer target close is not a native-owner checkpoint.** The former reference
  is `TRANSFERRED`; it is not required to close and cannot confirm or prevent CLOSED. The
  native checkpoint is the Master's `quiesceAndClose()` pending/false/throw/true.
- **Coverage:** D7-07 V01/V03/V04 (pre-transfer target confirm), V02/V05 (pre-transfer
  target throw/pending throw), D8-03 V01/V04/V07 (pre-transfer target pending confirm,
  pending throw, immediate throw), D8-05 V02/V05 (pre-transfer target throw/confirm),
  D8-03 V02/V05/V09/V10 (post-transfer Master pending confirm, pending false, throw,
  pending throw), D8-03 V03/V06/V08 (Client resource).

### 2.3 How is `openMaster Unresolved` covered when transfer is absent?

`Unresolved(reason)` neither establishes nor excludes transfer. The precise missing
contract/owner decision is:

> When `openMaster` returns `Unresolved`, does target custody remain with the target,
> transfer to an unreturned Master, or become indeterminate, and what public observation
> proves it? The supplied public result has no transfer-status field.

Until that decision or a documented positive retained-custody observation exists:

- The target reference is `HELD_TRANSFER_UNKNOWN`.
- No target-only CLOSED is permitted, even if an optional `target.close()` returns Unit.
- No Master close is possible because no Master handle was returned.
- No target close entry is required. If production enters one, record it once as an
  optional diagnostic: Unit/throw/pending is handle-only and not native confirmation. If
  production conservatively refuses an unqualified close, the hook is
  `NOT EXERCISED`/`UNVERIFIED`.
- Required shared-policy assertions are held ownership, no replacement and no false
  CLOSED. They do not invent a transfer-status field.
- Retirement remains `RETIRED_UNRESOLVED`; the native close is unconfirmed; the target
  reference is accounted; no retry, replacement or publication occurs.
- D8-06 V03 is the required no-close core; V01/V02 are optional actual-close diagnostics.
- The positive target-only all-confirm construction is the pre-transfer no-`openMaster`
  case (D7-07, D8-03 V01 and D8-05 V05), not the `Unresolved` case.

No fabricated confirmation or unknowable success is permitted. If the public boundary
later exposes a documented retained-custody observation, a new separately versioned
design may add a positive path; this addendum does not invent one.

### 2.4 Preserved properties

- Cancelling a UI waiter cannot cancel the independent cleanup operation.
- Each exact current resource owner has a lifecycle-wide close-attempt count of at most
  one and a confirmation count of at most one. A transferred reference has no required
  close attempt; an optional actual close is at most one diagnostic attempt.
- Serial and concurrent production close are both permitted; no fixture selects or
  freezes a close order or permutation.
- The first-close checkpoint excludes transferred target references and gates no other
  close.
- Retirement denies new ingress and drains admitted startup work before closing current
  owners; actual denial calls are recorded without an invented count/order.
- No replacement while any actual current resource owner or native custody is
  unconfirmed.
- No retry of a throw/false/pending/uncertain current-owner descriptor or withdrawal
  token; no retry of an optional target diagnostic.
- No publication after retirement; no production launch-hint write.

## 3. Exact precedence

1. Original requirements and the assigned behavior contract D1–D10/C0–C9 remain
   authoritative. C9 is the owner decision of 8 November 2026:
   “Allow reconnection after native validation.”
2. `cases-errata-v2.md` and `overlay-v2.json` are the effective correction of the D7/D8
   custody contract. The overlay is applied after the v1 overlay.
3. `cases-errata-v1.md` and `overlay.json` remain effective for all v1 corrections not
   explicitly superseded here.
4. The immutable v3 files remain effective for all unpatched values.
5. v2/v1 predecessor designs remain historical and are not effective through
   cross-reference.
6. If human replacement text and the patched machine metadata disagree, the
   specification is invalid; fail closed and do not choose the more convenient text.
7. Inherited v3/v1 phrases such as “every acquired owner”, “all closes confirm” or
   “target close confirms” are read through the global phrase mapping in
   `cases-errata-v2.md` §4.1 and `close_semantics.inherited_phrase_rule`: actual current
   resource owners plus transfer accounting, never a stale target close obligation.

## 4. Allowed inputs and exact citations

| Ref | Source and exact section |
| --- | --- |
| `AGENTS` | `AGENTS.md`: scope/source integrity; architecture and correctness; builds; completion and verification; published information. |
| `QA-AGENTS` | `qa/pos/AGENTS.md`: permitted design inputs; required test specification; freeze/version; local provenance; owner acceptance separation. |
| `WORKFLOW` | `docs/pos/planning/WORKFLOW.md`: development completion versus owner acceptance; independent automated quality; meaningful updates; evidence rules. |
| `OWNER-DIRECTIVE` | `qa/pos/requirements/OWNER-DIRECTIVE.md`: local completion scope; test-design separation; independent verification/evidence; platform obligations. |
| `OWNER-MASTER-AUTHORITY` | `qa/pos/requirements/OWNER-MASTER-AUTHORITY.md`: current Master authority; Client UI is not authority; controlled evidence separate. |
| `OWNER-DEVICE-VERIFICATION` | `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md`: implementation closure versus deferred runtime testing; unrun/blocked/failed are distinct. |
| `MANIFEST` | `qa/pos/requirements/original-manifest.json`: inventory/hashes; only the named originals below were read. |
| `ARCH` | `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`: §1 items 14/16; §4.1; §18.1/18.5/18.7; §23. |
| `DOMAIN` | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`: §2.1 canonical lower-case UUID contract; §8 authority/recovery records, including exclusive local database/runtime ownership. |
| `TEST-PLAN` | `POS_TEST_AND_QUALITY_PLAN.md`: §1 evidence states; §2 invariants; §3 layers/harness; §4.3 platform roles; §5 command variants; §16 evidence/verdict. |
| `ACCEPTANCE` | `POS_ACCEPTANCE_SCENARIOS.md`: REL-01/05/06/07; UX-04/06. |
| `TECH-GUIDE` | `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md`: §4 platform host design; §11 library completion evidence. |
| `V3` | Immutable v3 design at `83dba361fc492de3f28c4c1334fde8a29ae73f91`, all five files. |
| `V1` | Immutable v3-errata-v1 at `3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b`, all five files. |
| `CONTRACT` | Supplied behavior-only D1–D10 and C0–C9, plus the public lifetime facts quoted in §1. C9 is the owner decision of 8 November 2026. |

### 4.1 Re-adjudication of the stale-reference close objection

No named original requirement or public resource fact creates a separate target-owned
resource after positive complete transfer:

- `DOMAIN-8` treats exclusive local database/runtime ownership as master lifecycle and
  authority state. It does not create a per-reference close obligation.
- `ARCH-18.1` requires clean drain, runtime ownership recovery and intentional-stop
  handling; `ARCH-18.5` requires resolution of in-flight handlers and old-authority
  retirement. Neither requires a second close of an inert target reference.
- The public `close` fact is explicit: after transfer only the new owner may close the
  native lifetime; the stale handle is inert.
- `openMaster` `Opened(master)` positively establishes transfer to the exact returned
  Master. Accounting the former reference as `TRANSFERRED` satisfies no-abandonment
  without granting it native authority or manufacturing a pending/throwing close
  checkpoint.

The v2 requirement that a stale target close be attempted and that its throw/pending
prevent CLOSED is therefore corrected. Genuine target pending/throw/confirm coverage is
retained pre-transfer (zero `openMaster`); Master false/throw/pending/confirm coverage is
retained after positive transfer.

No application source, application tests, diffs, implementation branch, PR comments or
results, build/runtime evidence, other designers' local provenance, application workspace
records, earlier local work directories, issue bodies with implementation source
inventories, `BACKEND_ARCHITECTURE_REVIEW.md` or `backend-review/generator-verification.json`
were used. No Gradle, application, native, SDK, emulator, simulator, device, service or
deployment execution was performed.

## 5. Layer, harness and evidence label

**Layer label:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state qualification plus
L5-style deterministic failure/race scheduling under controlled public ports.

- Real objects in execution: actual `LocalSetupCoordinator` and
  `LocalMasterLaunchRecord` from the task base revision, through existing public API.
- Controlled ports: launch-record storage read, native target open, target context
  binding, Master open, setup read, Client connect/currentness, publish/withdraw, owner
  denial methods, close calls, deterministic scheduler and presentation observation.
- Not L2: no real Room/SQLite/DAO, fresh connection, fsync, WAL, migration or key truth.
- Not L3: no real P2pKit, LAN, central services or production RPC.
- Not L4: no installed application or complete user workflow.
- Not L6: no emulator/simulator/physical device, OS lifecycle, foreground service,
  peripheral or owner acceptance.

A scripted native response qualifies only the coordinator's consumption. It does not
prove real native authorization, safe absence, persistence, SDK admission or installed
platform behavior. A native refusal does not prove safe absence. No test-side capability
may be forged.

## 6. Resolver order and static status

The committed `resolve.py` is the independently executable static resolver. It:

1. verifies the five v3 and five v1 file pins;
2. parses strict JSON with duplicate-key rejection;
3. applies the v1 overlay (119 operations) with every precondition;
4. applies the v2 overlay (172 operations) with every precondition;
5. resolves every template/variant scene and every profile/event/gate reference;
6. rebuilds all 34 launch-record vectors, lengths and SHA-256 values;
7. checks the 12+12 coordinates and the 12 RUN / 12 target / 12 binding one-position
   deltas;
8. checks every case/variant ID, count, custody class, reference disposition, expected
   class, close expectation, presentation, withdrawal profile and inventory row;
9. checks the custody coverage, optional target-close conditional coverage, inherited
   acquired-owner phrase mapping, C9 combinations, presentation protections and forbidden
   effects;
10. reports `ERRORS=0 WARNINGS=0` or exits non-zero.

The actual static output is in `static-result.txt`. It is a design-file check, not an
application, runtime, native, device or owner result. All runtime cases/variants remain
`NOT RUN`.

## 7. Execution obligations

A separate executor may wire the frozen cases to the real coordinator and controlled
ports only after lead review. Each executed variant must record:

- exact source revision and fixture version;
- real `LocalSetupCoordinator`/`LocalMasterLaunchRecord` construction path;
- actual public-port inventory and controlled-port script binding;
- deterministic gate/scheduler schedule and every test-side mutation;
- observation log (method enter/return/throw, aliases, exact identities, actual counts,
  test-side versus production hint writes);
- ownership ledger for every returned reference with disposition `NATIVE_OWNER`,
  `TRANSFERRED`, `HELD_TRANSFER_UNKNOWN` or `NO_HANDLE`, and close state `NO_OWNER`,
  `CALL_IN_FLIGHT`, `HELD`, `CLOSE_ENTERED`, `CLOSE_CONFIRMED`, `CLOSE_UNCONFIRMED`,
  `OPTIONAL_CLOSE_OBSERVED`; a `TRANSFERRED` reference must not be counted as a target
  close or native confirmation;
- per-reference custody role `TARGET_NATIVE_OWNER`, `TARGET_TRANSFERRED_REFERENCE`,
  `TARGET_CUSTODY_INDETERMINATE`, `MASTER_NATIVE_OWNER`, `CLIENT_RESOURCE_OWNER` or
  `NO_NATIVE_OWNER`, and scene custody class `MASTER_NATIVE_TARGET_STALE`,
  `TARGET_NATIVE_PRE_TRANSFER`, `TARGET_CUSTODY_INDETERMINATE`, `NO_TARGET` or
  `NO_NATIVE_OWNER`;
- native-close confirmation separately from optional target close, handle accounting, UI
  clearing and logical disconnection;
- positive startup-settlement binding or `UNVERIFIED-SETTLEMENT`;
- release/join evidence for every worker/handle on success and failure;
- limitations, unverified hooks and any open question above.

A missing optional target close after transfer or indeterminate custody is recorded as
`NOT EXERCISED`/`UNVERIFIED` for that hook. It is not a policy failure, not a native PASS
and not a reason to force an unqualified close.

## 8. Freeze and non-claims

This directory is the frozen v3-errata-v2. The five v3 files and the five v1 files are
immutable and unchanged. Any further contract change requires a new independently derived
version with its own rationale; do not edit this addendum after integration and do not
reactivate v1/v2 through cross-reference. Expected values are never fitted to
implementation behavior.

Excluded and unverified: real Room/SQLite/DAO/storage schema, fresh connection,
transaction, fsync, WAL, migration, disk-full, crash or key truth (L2); real P2pKit, LAN
discovery/admission, RPC, central Go/MongoDB/auth services (L3); installed application,
full cashier/kitchen/admin workflow, screenshots or UI acceptance (L4); emulator/simulator
or physical Android phone/tablet, iPhone/iPad, Windows/macOS runs, OS lifecycle,
foreground service, screen-idle, force-stop, background suspension (L6); printers,
scanners, drawers, payment terminals, fiscal/accounting adapters; intentional retirement
(`intentional=true`), intentional-stop/administrator-stop behavior and generic cleanup
redesign; new setup, authentication, login, LAN, native platform functionality,
installation, acknowledgement, enrollment, key/credential generation or pending-write
recovery; employee-policy/business-commit revocation, permissions, sessions, RACK/RPC
business commands or later business revocation; native error strings/taxonomy beyond the
two D1 problem tags; `isCurrent()` throw; nil/version/variant UUID policy beyond canonical
shape; owner acceptance, product readiness, deployment, release or Actions/workflow
execution.

All Android phone/tablet, iPhone/iPad, Windows and macOS Master/Client obligations remain
for later work. This is controlled shared coordinator/record policy and lifecycle design,
not L2 genuine Room/SQLite/native acceptance. C9 does not permit reconnect after a thrown
setup read, invalid/unavailable binding, non-operational Master, stale Client, changed
hint or retirement.
