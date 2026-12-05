# LAN foundation implementation plan

As of 15 November 2026. [Tracker #2](https://github.com/ukkera/kmp-apps/issues/2)
remains authoritative. This plan executes the owner's
[LAN directive](../../qa/pos/requirements/OWNER-LAN-MASTER-CLIENT.md); it is not a
claim of implementation completion or physical-device acceptance.

**#83 and unrelated POS feature development remain queued until required LAN
verification and the owner's final device testing.** Shared/native LAN work,
dependency repairs, source review, production automation and current native
candidate preparation proceed without waiting for physical interaction.

## Authority and record ownership

| Record or boundary | Owner and invariant | Integration owner |
|---|---|---|
| Branch business state, retained command result, audit, journal and outbox | One appointed Master; effects/result/history advance atomically before success. No Client-side writer or duplicate retry identity. | #12/#16/#49 |
| Company/head approval and admitted device identity | Original native custody and actual signed pairing ceremony; discovery, HELLO and request fields grant nothing. | #15/#16/#49/#55/#56 |
| Employee/session/device/policy access | Current Master state at execution, read and result delivery; serialize revocation with commit. | #14/#50/#49 |
| Discovery candidates and explicit Master selection | Retained SDK owner; candidate claims are untrusted, selection matches approved original Master, numeric fallback preserves trust. | #16/#49 |
| Authorized typed snapshot/change cut | Master transaction; normalized selector and current authority at the same coherent branch cut. Old private cursors are progress data, never access grants. | #16 LF-CORE-08, #49/#50 |
| Client projection and cursor | Protected native Client store; one durable atomic application before UI publication. Discard incomplete mixed-cut pagination. | #50/#55/#56 |
| Pending business request and recorded reply | Original Client identity and durable intent journal; retain original actor/operation/digest through disconnect and restart. | #49/#50 |
| Physical payment/observation evidence | Actual Master and Client native journal owners and original physical invocation; no reconstructed object capability, new action after unknown Start, or invented rollback. | #49/#50/#59 |
| Test expectations and historical outcomes | Versioned requirement-derived designs; original frozen tests/failures remain unchanged and visible. | #42/#58/#59/#88 |
| Native candidate and actual device result | Exact source/artifact identity; installed/platform/owner results recorded separately from compilation. | #43/#63/#90/#61 |

Reusable decisions and protocol policy stay in `commonMain`. Platforms supply real
network observations, protected files/keys, service lifecycle and hardware adapters.
Existing command IDs, wire formats and schema versions remain stable; new LAN
protocols are additive and versioned.

## Dependency-ordered work

1. **Production path inventory and public contract.** Trace existing setup/pairing,
   SDK ownership, current authorization, every required remote business family,
   native physical custody and Client UI path. Correct stale documentation rather
   than replacing functioning components. Freeze independent end-to-end assertions
   before their executors run. Record concrete missing adapters and dependencies.
2. **Trusted discovery and native continuity (#49/#55/#56).** Expose official SDK
   discovery/advertising through reviewed native interface selection. Preserve
   document-based approval, original trust and opaque current candidates. Complete
   genuine connection replacement, confirmed close and restart/reconnect settings.
3. **Explicit remote business access (#48/#49/#50).** Add closed LAN business
   procedures and typed handler opt-ins; normalize and authorize every exact body.
   Retained-result disclosure uses immutable original provenance and current rights.
   Bind actual approval/document/physical capabilities separately; an authenticated
   transport is not a substitute for any of them.
4. **Automatic synchronization (#16 LF-CORE-08/#50).** Integrate protected typed
   snapshots/pulls, strict same-cut continuation, bounded durable cursor catch-up,
   protected atomic Client projection adoption and automatic current-screen updates.
   Repair missed notifications by pulling; preserve forms and uncertain originals.
   [Public synchronization contract](../../qa/pos/contracts/lan-master-client-synchronization-v1.md),
   [coherent observation supplement](../../qa/pos/contracts/lan-master-client-synchronization-v2.md),
   [observation limits](../../qa/pos/contracts/lan-change-observation-limits-v1.md)
   and [discovery contract](../../qa/pos/contracts/lan-master-discovery-v1.md).
5. **Complete physical and lifecycle integration (#49/#50/#59).** Remote sale
   capture must retain genuine native evidence on both devices, and must not
   serialize same-object local Start capabilities. Verify uncertain Start/reply,
   cancellation, revocation, replacement, reconnect and Master/Client restart.
6. **Combined production verification (#59/#89), including #88.** Run actual
   provisioner/admission/current-schema persistence through real TCP with one
   Master and multiple independent Client processes. Preserve failed/skipped cases;
   investigate and repair required failures. Existing synthetic-trust transport
   slices remain supporting evidence. The independently versioned
   [retention directive](../../qa/pos/requirements/OWNER-RPC-RETENTION-ADDENDUM.md)
   does not replace or waive the original frozen retention test.
7. **Current candidates and owner campaign (#43/#63/#90/#61).** Build/sign/check
   native artifacts where actual tooling and signing custody permit, publish exact
   feature/limit/build identities and provide the one-Master/two-Client manual plan.
   Complete all independent source and automated work before handing over physical
   steps. Unavailable native tooling and unperformed device assertions stay explicit.

## Required evidence before a readiness claim

Source review must cover current authority/disclosure, races, retained ownership,
resource bounds, data integrity and recovery. Automated evidence must cover genuine
admission, multiple simultaneous processes, business effects and automatic views,
conflicts/idempotency, missed updates and restart convergence. Compilation, unit
tests, production integration and real-device outcomes are separate results.

An installable artifact alone is not the milestone. Required non-device failures,
missing implementation, blocked genuine admission or missing remote physical
custody remain development gaps. iOS-native work is tracked separately unless a
shared LAN dependency needs it. Central implementation/verification remain held.
