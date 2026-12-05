# Frozen cases v1

All results: **NOT RUN**. Fixture IDs and case IDs below are stable. Source aliases
are defined in [README](README.md). Network profiles and layers use OQ §§3–4.

For every refusal, error or cancellation, assert zero accepting association
publication, zero new accepting physical login, zero new employee/session or
permission grant, and zero stock/financial effects. Do not create a new admission
or `DEVICE_ADMITTED` event, repair/delete existing original evidence, or disclose
private records/diagnostics. Legitimate retained recovery/cleanup evidence is not
erased. Association lookup is not an admission dispatch.

## Supporting slices

### MRPA-S01 — Missing association and supplied DATA

- Layer/slice: L1, `missing-association`; F-DATA, F-NULL; N2; no actual transport.
- Sources: PA / Observable requirements, bullets 1–5 and 7; AD / Entry and
  authority, Retry/interruption/recovery; OT / T08; OQ / Q-SEC-01/09.
- Inputs/actions: lookup the original tuple while the controlled association
  source returns no original evidence. Repeat with each F-DATA refusal variant,
  a supplied approval/admission/SDK descriptor, and caller `current=true`.
- Exact outcome: association unavailable and no accepting identity publication.
  Native P-256 device/key/fingerprint/scope remain unchanged; SDK X25519
  AppId/PeerId/fingerprint remain separate. No rename, substitution or DATA-based
  qualification. This covers refusal only; it does not prove which genuine
  native history check would reject a variant.

### MRPA-S02 — Ordinary source error

- Layer/slice: L1, `source-error`; F-DATA, F-ERROR; N2.
- Sources: ID / Required behavior, fail-closed errors; PA / Observable
  requirements, uncertain read/currentness; OB / §5.4; OQ / Q-SEC-08.
- Inputs/actions: the controlled association source throws an ordinary error
  containing the synthetic private diagnostic marker; attempt lookup/binding.
- Exact outcome: fail closed, no accepting association or physical binding.
  Public result/serialization contains no marker or source diagnostics. An error
  is neither a confirmed native rollback nor permission to create a replacement.
  No particular exception class or message text is mandated by the contracts.

### MRPA-S03 — Source cancellation

- Layer/slice: L1, `source-cancellation`; F-DATA, F-CANCEL; N2.
- Sources: ID / Required behavior, cancellation; AD / Retry/interruption/recovery;
  PA / Verification boundary; OQ / Q-RES-02.
- Inputs/actions: cancel while the controlled association-source call is pending;
  separately let that source report cancellation. No native writer is running.
- Exact outcome: cancellation propagates as cancellation, not success or an
  ordinary no-match result. No accepting publication or retained failed-binding
  credential copy. Existing original/recovery evidence is preserved. This case
  does not certify settlement or cancellation of host-owned work/cleanup.

### MRPA-S04 — Legacy identity-only fingerprint regression

- Layer/slice: L1, `legacy-identity`; F-LEGACY; N2; controlled principal/peer ports.
- Sources: PA / Observable requirements, legacy compatibility; ID / Required
  behavior; OT / T08; OS / OWN-01/02; OQ / Q-SEC-03/04/09.
- Inputs/actions: exercise the existing identity-only route with a controlled
  current original interactive principal and matching legacy peer fingerprint.
  Repeat with missing/changed fingerprint, absent principal, and changed original
  employee/session/generation/device/branch/admission revision. The new
  association source is unavailable throughout.
- Exact outcome: the matching baseline retains the route's bounded identity
  result and complete captured original identity. Every mismatch/absence refuses;
  no successor is rebound and no missing association converts refusal to success.
  Identity-only success creates no physical login or resource/disclosure grant.
  Credential observations use a private copy, never the caller-owned mutable
  object; failed binding releases its copy and outputs expose no secret.

### MRPA-S05 — Legacy physical fingerprint and exact-context regression

- Layer/slice: L1, `legacy-physical`; F-LEGACY, F-PHYSICAL; N3/N4 simulated inputs.
- Sources: PA / Observable requirements, exact physical login and compatibility;
  PH / Observable requirements, exact context/lifetime; ID / Required behavior;
  OT / T09; OQ / Q-SEC-01/04; Q-RES-04.
- Inputs/actions: exercise the existing physical compatibility route using the
  controlled original principal, exact legacy fingerprint, POS connection C_A
  and lifetime H_A. Repeat with missing/changed fingerprint, missing/conflicting
  context, and H_B/C_B using the same SDK key and generation as H_A. Present
  request-body IDs, discovery labels and a latest-fingerprint candidate as DATA.
- Exact outcome: matching controlled baseline retains only H_A/C_A and the
  unchanged original identity. Every mismatching attempt to use/adopt that
  binding refuses. Same key plus repeated generation never makes H_B equal H_A.
  DATA cannot supply missing physical provenance. No unscoped handler adopts
  the physical binding. This is not evidence of a genuine Host callback.

## Whole native requirements — pending integration

### MRPA-G01 — Genuine settled original association and refusal matrix

- Layer: L2/L3, F-GENUINE; N2/N4. Prerequisite: actual original operational
  Master, native original producer, protected settled consumed V2 admission,
  complete census/events/throttles and matching immutable native receipts.
- Sources: PA / Observable requirements, bullets 1–4; AD / Entry and authority,
  Atomic protected effects, completed recovery; OT / T08; OQ / Q-SEC-01/09.
- Actions/outcomes: exact canonical AppId/authenticated SDK PeerId/fingerprint
  yields an association retaining the complete unchanged native P-256 identity
  and separate SDK X25519 identity. Repeat F-DATA mismatches on this genuine
  baseline; absent/withdrawn/duplicate admissions, duplicate associations,
  missing/conflicting receipt/event/census history and unsupported history all
  yield unavailable, without repair or accepting fallback. Repeated exact lookup
  creates zero admission/throttle/event/session/business effects. A duplicate or
  corrupt state that cannot be introduced without fabricating native authority
  remains NOT RUN; a controlled DATA refusal is not its integration result.

### MRPA-G02 — Settlement and final original-owner/currentness boundary

- Layer: L2/L3/L5, F-GENUINE; N4/N5/N6.
- Sources: PA / Observable requirements, publication/currentness/retirement;
  AD / Atomic protected effects, Retry/interruption/recovery; MA; OS /
  REL-04/06/10; OQ / Q-RES-02/07/09.
- Actions/outcomes: hold actual native/storage settlement pending, including a
  visible protected row without final original settlement; association stays
  unavailable. Retire/withdraw the original authority before final publication,
  or make that read uncertain; publication remains unavailable despite caller
  flags or copied records. Original cancellation/lost response preserves intent
  and uncertainty and does not prove rollback. If durable admission wins before
  withdrawal, history remains once while subsequent use refuses currentness.

### MRPA-G03 — Actual Host origin, exact lifetime and current Master authority

- Layer: L2/L3/L5, F-GENUINE, F-PHYSICAL; N2/N3/N4/N7.
- Sources: PA / Observable requirements, bullets 5–7; PH / Observable
  requirements; ID / Required behavior; MA; OB / §§1, 4.2; OS / OWN-01/02/03,
  REL-03; OQ / Q-SEC-01/03/04/06/09; Q-RES-04.
- Actions/outcomes: actual official Host callback H_A/C_A plus genuine association
  and fresh original native employee/session checks can bind only that exact
  lifetime and unchanged original native identity. H_B with the same key and
  generation cannot adopt execution, control or private delivery for H_A.
  Supplied credentials/principal/scope/currentness hints, descriptor-only routes,
  unscoped handlers, stale grants and missing evidence never qualify the route.
  Association alone issues no employee/session, permission, disclosure fence or
  business commit permit. Protected reads/commands require fresh current Master
  resource checks; revoke while Client state/ACK is stale and observe refusal.
  Earlier committed results/actors and unresolved physical evidence stay intact.

### MRPA-G04 — Retirement, exact teardown and durable restart

- Layer: L2/L3/L5, F-GENUINE, F-PHYSICAL; N3/N4/N5/N6.
- Sources: PA / Observable requirements, closing/retirement; PH / retirement,
  cleanup and recovery requirements; AD / completed recovery/restart; ID /
  credential/lifetime requirements; OS / REL-04/08/09/10; OQ /
  Q-SEC-08/09; Q-RES-02/09/10/13.
- Actions/outcomes: retire H_A; local identity immediately stays unavailable and
  its private retained credential is released. Revoke the original SDK application
  session and close/await H_A, never select H_B. Cancellation does not interrupt
  owned cleanup; failed/incomplete close is not confirmed teardown. Repetition
  retains the same target/outcome and never restores identity. Restart the actual
  original Master/current-schema store: only consistent original retained native
  witness plus complete protected history can recover the same original evidence.
  No new admission, renewed authority, bearer resurrection, key cloning or
  automatic successor login. Missing/conflicting/unsupported history remains
  unavailable. Committed results and unresolved physical evidence are preserved;
  physical close does not prove nondelivery or undo/cancel host-owned work.

G01..G04 are unavailable to F-GENUINE until their genuine prerequisites exist;
all remain NOT RUN. A supplied DATA object or a passing S case cannot fill those
evidence slots. Device/owner execution has the separate boundary in README.
