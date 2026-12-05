# E3-002 v3 — Existing-only automatic startup

**Status:** frozen specification, all runtime cases **NOT RUN**. This directory is a
requirements-only design for the shared coordinator's automatic reopen of an existing
retained Master and for the ownership and retirement of handles acquired by that path.
It contains no application result and makes no implementation, native, device or owner
acceptance claim.

## 1. Objective and boundary

The subject is the automatic entry `reopenRetainedMaster()` on a fresh
`LocalSetupCoordinator` with no admitted work, no retained native owner and the initial
route-selection presentation. The specification freezes:

- how an established launch record is read and classified as data;
- when a valid `RUN` record may attempt to open the original existing native target;
- target identity comparison over the twelve ordered original coordinates;
- binding reread and refusal;
- the exact Master/context and Client/action identities;
- all `OPERATIONAL` and non-operational Master modes;
- the C9 nullable definition/receipt policy and the distinct thrown-setup-read hold;
- publication eligibility when the record, currentness, mode or retirement state changes
  while a call is held;
- ownership of every returned target/Master/Client;
- non-intentional retirement, late target/Master/Client handles, admitted-startup-work
  drain, ingress denial, waiter cancellation, confirmed and unconfirmed cleanup, and
  repeated requests;
- the distinct initial-no-owner and protected-RUN presentations, and the difference
  between conservative UI denial and confirmed native withdrawal/close.

It does **not** authorize or test new setup, authentication, LAN/native platform
features, employee login, installation, acknowledgement, enrollment, key or credential
generation, pending-write recovery, generic retirement redesign, or the later
employee-policy/business-commit revocation campaign. Retirement is the non-intentional
`requestRetirement(intentional = false)` path only.

All Android phone/tablet, iPhone/iPad, Windows and macOS roles remain required product
platforms. Their native, installed, lifecycle and owner acceptance evidence is separate
and is not inferred from this controlled-port layer.

## 2. Why this v3 exists

This is the separately versioned correction required after the independent review of v2.
v2 is preserved at `qa/pos/designs/foundation-existing-only-startup-v2/`, immutable
commit `bd953295978552c32c52a6c184ce631ae82f0484`. It is **NOT APPROVED / NOT MERGED** and
is not effective through cross-reference. v3 corrects eight public-contract findings
without using application behavior:

1. **Presentation.** `VIEW-INITIAL-NO-OWNER` is now confined to absent/STOP/read-error/
   unresolved records and their repeats. Every automatic RUN rejection, failure or held
   checkpoint uses `VIEW-RUN-PROTECTED` (`routeSelection=false`, `locked=true`,
   disconnected, no private content/session/unlock/secret exposure). Positive publication
   uses `VIEW-RUN-PUBLISHED`. Confirmed retirement and UI-cleared-unconfirmed states are
   distinct. A cleared UI is never proof of native withdrawal/close; no public
   `UNCONFIRMED` enum is invented.
2. **Withdrawal.** `WD-NONE` is replaced by `WD-FORBIDDEN` (no acquired token) and
   `WD-NOT-REQUIRED` (zero or more defensive pre-publication withdrawal/denial calls
   allowed with the same actual acquired lifecycle token). Publication is not a
   prerequisite. Published retirement uses `WD-MATCHING-OWNER`; if a withdrawal call occurs, it
   must use the exact published owner, and no exact count or lower bound is frozen. If no
   call is observed, the correlation path is `UNVERIFIED-WITHDRAWAL-CORRELATION`. A throw
   is not confirmation, and an unrelated lifecycle owner fails.
3. **Close schedules.** The old fixture-selected close-dispatch field, forced concurrent/serial enum,
   close-pattern list and six enumerated permutations are removed. Controlled close
   ports respond to whichever actual close production enters; serial and concurrent
   production are both permitted. Actual order is evidence only. No test requires an
   unentered close after another owner fails/throws; every unconfirmed owner remains
   accounted.
4. **Repeat requests.** Each acquired owner has lifecycle-wide attempt/confirmation
   counts of at most one. A repeat may admit the remaining FIRST close of another
   acquired owner; it may not duplicate the failed/uncertain owner/descriptor. A later
   first close cannot make an unconfirmed owner CLOSED. D8-02.V02 and D8-04 are corrected.
5. **Waiter cancellation and settlement.** D8-01 now holds the FIRST actual entered
   suspend-close (whichever owner), positively observes its return withheld, the shared
   retirement `Deferred` pending and a separate waiter actually suspended, cancels only
   that waiter, verifies cleanup is still alive, then releases the real close and
   independently observes cleanup/retirement. Startup settlement must be positively bound
   by a real finite startup Job/Deferred or terminal public event; immediate `Unit`
   return, scheduler idleness, timeout expiry and a held close are insufficient. If no
   real binding exists, the variant is `UNVERIFIED-SETTLEMENT`, not PASS.
6. **C9 nullable setup policy.** Owner decision 8 November 2026 / Issue #72:
   “Allow reconnection after native validation.” Under the same valid native
   identity/binding, `OPERATIONAL` Master and current original Client, all four
   definition/receipt present-or-absent combinations permit reconnection. The non-null
   `LocalOriginalInstallationSetup` and company remain the public shape. A thrown setup
   read remains held without fallback. The old definition-required/receipt-optional reading is retired.
7. **Acquired handoff/drain.** New D7-07 holds `openTarget`, requests retirement, records
   lifecycle ingress refusal and actual denial calls, releases the late exact target,
   captures/closes it with zero progression to Master/Client/publication, and requires a
   positive `G-STARTUP-DRAIN` checkpoint. Late Master/Client obligations remain. A held
   close alone is not proof of drain. Owners returned versus calls still in flight are
   distinguished; teardown on assertion failure adds no production retry or false
   confirmation.
8. **Public metadata.** `connectClient`, `publishClient` and `withdrawClient` are declared
   on `LocalSetupNativeServices`, not `LocalSetupCoordinator`. The old nonexistent
   C0 coverage reference is removed. The `stop` builder is registered. The 34
   launch-record vectors, UUID values, byte lengths and hashes are unchanged.

See `RATIONALE.md` for the finding-by-finding correction and precedence. See
`coverage.md` for the complete effective inventory and clause trace.

## 3. Allowed contract sources and exact citations

Only the following inputs were used. The behavior contract D1–D10 and C0–C9 was supplied
as the controlling observable contract; C9 is the owner decision dated 8 November 2026.

| Ref | Source and exact section |
| --- | --- |
| `AGENTS` | `AGENTS.md`: scope/source integrity; architecture and correctness; builds; completion and verification; published information. |
| `QA-AGENTS` | `qa/pos/AGENTS.md`: permitted design inputs; required test specification; freeze/version; local provenance; owner acceptance separation. |
| `WORKFLOW` | `docs/pos/planning/WORKFLOW.md`: development completion versus owner acceptance; independent automated quality; meaningful updates; evidence rules. |
| `OWNER-DIRECTIVE` | `qa/pos/requirements/OWNER-DIRECTIVE.md`: local completion scope; test-design separation (lines 12–17); independent verification and evidence (lines 18–22); platform obligations (line 20). |
| `OWNER-MASTER-AUTHORITY` | `qa/pos/requirements/OWNER-MASTER-AUTHORITY.md`: current authoritative Master state; Client UI is not authority; production integration versus controlled-port observation. |
| `OWNER-DEVICE-VERIFICATION` | `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md`: implementation closure versus separate deferred runtime testing; unrun/blocked/failed are distinct, not PASS. |
| `MANIFEST` | `qa/pos/requirements/original-manifest.json`: inventory/hashes of the original requirements archive; confirms the original documents below. |
| `ARCH` | `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`: §1 items 14 and 16; §4.1 (mobile master operating contract); §18.1 (screen close versus branch stop; restart rows); §18.5 (crash/shutdown/reconnection); §18.7 (returning old master and backup restoration); §23 (observable states: same-master restart, mobile reopen, intentional stop, old-master return). |
| `DOMAIN` | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`: §2.1 `DomainId` canonical lower-case UUID contract; §8 `MasterAssignment`, `MasterLifecycleState`, `MasterHandover`, recovery records. |
| `TEST-PLAN` | `POS_TEST_AND_QUALITY_PLAN.md`: §1 evidence states; §2 non-negotiable invariants 1, 8 and 10; §3 L1/L2/L5 layers and harness rules (latches/barriers, saved failures); §4.3 platform roles; §5 command variants; §16 evidence format and verdict rules. |
| `ACCEPTANCE` | `POS_ACCEPTANCE_SCENARIOS.md`: REL-01 (one-device offline/local continuity), REL-05 (interrupted handover), REL-06 (replaced master returns retired/isolated), REL-07 (mobile master lock/background/force-stop/reopen; only still-active role), UX-04 (single mobile master, no recurring wizard/cloud lease), UX-06 (unknown response preserves original operation; no automatic new charge/issue). |
| `TECH-GUIDE` | `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md`: §4 platform host matrix and mobile lifecycle; §11 library completion evidence: "Run tests against the implementation boundary they claim to verify." |
| `CONTRACT` | Supplied behavior-only contract D1–D10 and C0–C9. C9: owner decision 8 November 2026 / Issue #72, “Allow reconnection after native validation.” |

The v2 predecessor design files were read only at the immutable commit above as assigned
independent input material. No application source, implementation-derived tests, build
output, runtime evidence, review explanations, other designs/frozen fixtures, old Issue
implementation-inventory sections or other original documents were used. Separately
protected, paused or frozen material was neither read nor modified.

## 4. Layer, harness and evidence label

**Layer label:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state qualification plus
L5-style deterministic failure/race scheduling under controlled public ports.

- **Real objects in execution:** the actual `LocalSetupCoordinator` and
  `LocalMasterLaunchRecord` from the task's base revision, constructed only through
  existing public API.
- **Controlled ports:** launch-record storage read, native target open, target context
  binding, Master open, setup read, Client connect/currentness, publish/withdraw, owner
  denial methods, close calls, deterministic scheduler and presentation observation.
  Controlled ports model exact synthetic bytes, results, object identities, barriers and
  confirmed/failed closes.
- **Not L2:** no real Room/SQLite/DAO, no fresh production connection, no real durable
  record storage, no fsync/journal/key truth.
- **Not L3:** no real P2pKit, LAN, central services or production RPC.
- **Not L4:** no installed application or complete user workflow.
- **Not L6:** no emulator/simulator/physical device, OS lifecycle, service supervision,
  printer, scanner or owner acceptance.

A scripted native response qualifies only the coordinator's consumption. It does not
prove real native authorization, safe absence, persistence, SDK admission or installed
platform behavior. A native refusal does not prove safe absence. No test-side capability
may be forged.

## 5. Assumptions and open questions

These are explicit so that none silently changes a frozen expectation. If lead review
determines that one is a different contract fact, a separately versioned v4 is required;
v3 expectations are not edited in place.

1. **Launch-record read shape.** The real launch-record read path returns caller-owned
   bytes or `null` for observed absence, and an exception is uncertainty (C0). The exact
   storage API name is bound by the executor from the existing public boundary; no hidden
   encoder or substitute parser is introduced.
2. **UUID policy.** The twelve canonical UUIDs are ordinary non-nil synthetic values.
   Canonical shape, distinctness and order are frozen. Nil/version/variant policy beyond
   canonical shape is outside this task (C0).
3. **C9 nullable setup fields.** `LocalOriginalInstallationSetup` is non-null and contains
   a company plus nullable `definition` and `receipt` fields (C4, C9). All four
   present/absent combinations are valid and permit reconnection after the native/
   currentness/lifecycle validation. There is no remaining “required nullable field”
   predicate. Company absence is not representable in the public non-null shape and is
   not manufactured into a scene. A thrown read is the distinct held scene (D4-04).
4. **Native failure taxonomy.** Only the D1 problem tags `AUTOMATIC_REOPEN_STOPPED` and
   `AUTOMATIC_REOPEN_UNAVAILABLE` are asserted. Native target/Master/binding/Client
   failures are recorded as thrown failures or opaque `Unresolved(reason)` aliases. No
   new public error string, HTTP status or exception taxonomy is invented (D10).
5. **Intentional retirement.** Only `requestRetirement(intentional = false)` is in scope.
   The intentional-stop branch and the generic cleanup redesign are out of scope.
6. **Absent forbidden-effect hooks.** Company/provisioner creation, installation,
   setup-definition creation, acknowledgement, enrollment, pending-write recovery,
   key/credential generation and employee login are forbidden. If the real public port
   does not expose a method for one of them, the executor records the actual port
   inventory under `REVIEW-IF-ABSENT`; no inert probe, reflection or widened constructor
   is added. The absence of a hook is a fixture-binding limitation, not an invented
   implementation blocker.
7. **Pre-publication defensive withdrawal/denial.** The contract permits, but does not
   require, a defensive withdrawal/denial before publication. `WD-NOT-REQUIRED` therefore
   allows zero or more such calls. Any call must use the same actual acquired lifecycle
   token; an unrelated lifecycle owner fails. If the execution revision exposes no
   observable pre-publication token, the defensive path is recorded `UNVERIFIED` rather
   than forced. Published retirement uses `WD-MATCHING-OWNER`; if a withdrawal call
   occurs, it must use the matching published owner. No exact count or lower bound is
   frozen; an absent call leaves the correlation path `UNVERIFIED`.
8. **`isCurrent()` failure.** A throwing `isCurrent()` is not specified by C3. It is not
   tested in v3; if encountered during execution, it is recorded as unverified and the
   expectations are not fitted to it.
9. **Action enumeration.** The exact `LocalOriginalClientJournalAction` identity
   `REOPEN_EXISTING` is frozen. `ENROLL_FIRST_CLIENT`, `CONTINUE_FIRST_CLIENT` and any
   recovery-write action are forbidden. Other enum members are not enumerated or guessed.
10. **Presentation observation.** `locked`, `localClientConnected` and the route-selection
    view are the public presentation facts named by C7. “No private content”, “no employee
    session”, “no private unlock” and “no secret material exposure” are observed through
    the real presentation state and actual service calls, not through a new public field.
    The RUN-protected profile freezes `locked=true` at RUN checkpoints; the initial
    no-owner profile freezes `locked=false`; a cleared UI is a separate, non-confirming
    fact. If the real public boundary exposes no corresponding observation, it is
    recorded as a review limitation, not fabricated.
11. **Observation logging.** The log covers every public/controlled-port call and every
    test-side property observation. Coordinator-internal reads of a `StateFlow.value` or
    cached state are not directly instrumentable without substituting an implementation;
    D6's changed-input cases prove freshness behaviorally instead. No arbitrary internal
    read count is invented, consistent with C2.
12. **Close reporting.** The exact public surface that reports retirement CLOSED is bound
    to the real coordinator's existing observable lifecycle. Where only the
    `Deferred<Unit>` is available, normal completion plus every actual close confirmation
    is the positive observation. No new `UNCONFIRMED` connection enum or invented result
    type is introduced.
13. **Absence report tag.** D1 says absence performs no native acquisition/publication but
    does not name an absence report tag. The test asserts absence is not
    `AUTOMATIC_REOPEN_STOPPED` and records any other report; it does not invent a new
    absence tag.
14. **Startup settlement binding.** C3 supplies no startup completion `Deferred`. The
    executor must bind a real finite startup Job/Deferred or terminal public event. If the
    execution revision exposes none, the affected startup-settlement assertion is
    `UNVERIFIED-SETTLEMENT` and the variant cannot be counted as PASS. No new public
    completion method or inert probe is added.
15. **Close order.** Production may close target/Master/Client serially or concurrently.
    The controlled ports do not select or constrain the order. Actual observed order is
    evidence; unexecuted permutations are not enumerated as passing runs.

## 6. Required execution and acceptance evidence

A separate executor may wire the frozen cases to the real coordinator and controlled
ports only after lead review. Each executed variant must record:

- the exact source revision and fixture version;
- the real `LocalSetupCoordinator` and `LocalMasterLaunchRecord` construction path;
- the actual public-port inventory and the controlled-port script binding;
- the deterministic gate/scheduler schedule and every test-side mutation;
- the observation log (method enter/return/throw, object aliases, exact identities,
  actual counts, test-side versus production hint writes);
- the ownership ledger for every returned target/Master/Client, with states
  `NO_OWNER`, `CALL_IN_FLIGHT`, `HELD`, `CLOSE_ENTERED`, `CLOSE_CONFIRMED`,
  `CLOSE_UNCONFIRMED`;
- presentation observations and all service/denial calls;
- the positive startup-settlement binding, or `UNVERIFIED-SETTLEMENT`;
- worker/owner release and join evidence on both success and failure;
- limitations, unverified hooks and any open question above.

Acceptance of this specification itself requires the static checks in `coverage.md` to
pass and the lead to recompute the fixtures. Runtime acceptance is separate: no runtime,
native, device or owner pass is asserted by this directory. Every runtime case/variant is
`NOT RUN` until separately executed. Unrun, blocked, failed and invalidated evidence
remain distinct and never count as passing.

## 7. Immutable-version policy

`qa/pos/designs/foundation-existing-only-startup-v3/` is frozen as v3. Its files are not
edited after integration. A correction requires a new independently derived version with
its own rationale; earlier versions and their execution records are retained unchanged.
Expected values are never fitted to implementation behavior, and an executor limitation
does not weaken a frozen expectation; it is recorded as unverified or blocked. The
rejected v1 and the superseded v2 are not read, reused, modified or reactivated as
effective specifications.

## 8. Non-claims

This design performs no application build or test, no Gradle/native/SDK execution, no
central service, device, simulator or emulator run, no deployment or release, and no
Actions/workflow trigger. It does not claim real persistence, real LAN or P2P transport,
native authority, installed platform behavior, owner acceptance or product readiness.
