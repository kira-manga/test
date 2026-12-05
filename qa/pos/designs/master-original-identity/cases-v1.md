# Frozen cases v1.0.0

All cases and all variants: **NOT RUN**. Definitions, sources and shared
zero-effect assertions are in [README.md](README.md); immutable fixture inputs
are in [fixtures-v1.json](fixtures-v1.json). Each variant starts from an
independent synthetic fixture. Public acquisition/close APIs and injected fault
points are wired later without changing these observable expectations.

## MOI-01 — Genuine original from a never-networked profile

**Scope/layer:** Native L2/L5; installed L4 and physical L6 variants.
**Trace:** R1/R3/R5/R8; Q-SEC-02/10, REL-01 prerequisite.

1. Use F-FRESH, real protected platform facilities and the selected official SDK.
   Keep WAN/LAN unavailable; verify no earlier host/client startup, discovery,
   listener or session for this profile. Submit `Master Alpha` as the display
   name through the supported public acquisition path; capture accepted `N0`.
2. Acquire/capture the genuine original public `I0` and associated `P0` without
   starting networking. Independently observe network startup/activity and
   protected persistence. Do not supply a made-up identity or signing certificate.
3. Repeat acquisition with no rename or provisioning change.

**Exact expectations:** One retained original; second successful observation
returns the same `I0`, `P0`, `N0`. No network startup/activity occurs, no branch
appointment/session/business effect is created, and no private key/secret appears
in public output. A missing genuine supported path is an explicit prerequisite
gap; signing-only or blocked attempted networking cannot count as this proof.
Acquisition may be attempted before or after a supported setup checkpoint; this
case imposes no C1 ordering. Actual peer authentication is proven in MOI-03.

## MOI-02 — Recover exact retained values across restart

**Scope/layer:** Native protected persistence L2/L5; installed L4/L6.
**Trace:** R1/R2/R4/R8; REL-04/07, Q-SEC-02, Q-RES-02.

1. From F-ORIGINAL, obtain `I0/P0/N0`, create the clearly synthetic approved
   B1 assignment at epoch 7, and admit/trust C0 through approved local provisioning.
2. Close the owning acquisition resource if separate, terminate the process, then
   relaunch with WAN unavailable and no cashier logged in. Restore from the same
   genuine protected store. Repeat for orderly close, forced kill and loss of
   response after retention; do not reset or clone the store between restarts.
3. Read identity/name/pin and appointment from independent durable/public views;
   reconnect the previously trusted client and inspect authenticated peer identity.

**Exact expectations:** Successful recovery equals `I0/P0/N0`; epoch remains 7;
one authority is present after required local checks. Previous client pin remains
valid, UI remains subject to human login, and no central renewal or repeated
wizard is required. A changed RPC incarnation changes none of these original
values. If actual key availability blocks startup, MOI-06 applies instead of
fabricated success. Loss of response never creates a second original.

## MOI-03 — Signing proof and transport identity proof

**Scope/layer:** Genuine native provider plus real encrypted P2pKit L3/L5.
**Trace:** R1/R2/R3/R5; Q-SEC-01/02/10.

1. Capture the never-networked `I0/P0` from MOI-01. Separately obtain `S0` from
   a genuine native signing key and verify a synthetic challenge signature.
2. Start approved synthetic B1 hosting and connect C0 using the exact captured
   `P0`; inspect the actual authenticated peer identity and protected procedure.
3. Substitute an independently generated unrelated signing key/pin for the
   expected transport pin, retaining the same endpoint/display name.

**Exact expectations:** Actual peer identity is `I0`, and genuine `P0` succeeds
only for that identity. Unrelated signing proof/pin is rejected: no protected
result, trust replacement or business effect. `S0 != I0` is not an assertion;
shared native facilities are allowed when actual transport identity is proven.
Package-signing, metadata-only and mocked-handshake results remain separate.

## MOI-04 — Endpoint change and durable pin selection

**Scope/layer:** Real native transport/trust L2/L3/L5.
**Trace:** R2/R3/R7; Q-SEC-01/02, Q-RES-04, REL-03.

1. Trust `I0/P0` for B1 on C0; restart C0 to verify durable trust.
2. Move the same Master to a different allowed LAN endpoint; use discovery and
   the paired manual/numeric fallback with multicast unavailable. Keep WAN absent.
3. At the former endpoint, expose a separately created real peer `I1/P1` using
   the same display name. Also advertise it as the apparent available Master.

**Exact expectations:** Same `I0/P0` may reconnect under its new endpoint. C0
does not adopt `I1/P1`, replace its durable selection/pin, or appoint another
writer because of address/name/discovery/timeout. Until the selected Master is
reachable, protected operations stay unavailable and pending evidence remains.
Authorized trust replacement is exercised separately in MOI-11.

## MOI-05 — Wrong, replaced, missing and partial original

**Scope/layer:** Data-only comparison L0/L1; genuine storage/transport L2/L3/L5.
**Trace:** R1/R2/R3/R4/R5; Q-SEC-01/07/09, REL-04/06.

1. Independently reset F-ORIGINAL for each matrix variant below. Retain the
   original reference `I0/P0/N0` and approved B1 epoch 7.
2. Present the variant through its actual public recovery/trust boundary. For
   native variants use an independently acquired genuine `I1/P1`; tokens only
   exercise the data comparison. Attempt a protected read and stock `+1`.
3. Inspect public recovery claims, durable original/trust/appointment and stock.

| Input variant | Exact expectation |
| --- | --- |
| `I1/P0`, `I0/P1`, `I1/P1` substituted for the retained original | No claim of recovering `I0/P0`; no authentication/operational use as the selected original; no implicit trust/appointment replacement; stock stays 10. |
| Original identity absent; pin absent; both absent; truncated/partial original; inconsistent identity/pin | No claim of complete original recovery and no protected use of guessed/default/newly generated identity; explicit unavailable/recovery/setup resolution; retained valid evidence preserved; stock stays 10. |
| Another real peer reuses `N0`, endpoint or company/branch labels | Name/address/labels grant no identity, pairing, employee or writer authority; deny protected use, with stock 10 and original trust unchanged. |
| Original name changed to `Master Beta` with no authorized rename, or original name absent, while `I0/P0` remain valid | Cannot claim exact `N0` recovery. Name-only financial gating and repair policy are U2; a label never authenticates a different identity or replaces the valid pin. |

For the data-only equality oracle, complete exact original is true only for all
three matching model fields. This reporting oracle does not invent a production
descriptor format or make the display name a cryptographic credential.

## MOI-06 — Protected-key and partial-retention failure

**Scope/layer:** Genuine native protected store L2/L5; OS key-access L6 variants.
**Trace:** R1/R2/R3/R4/R6; REL-10, Q-SEC-01/07, Q-RES-08.

1. With F-ORIGINAL retained, independently inject key unavailable/locked,
   permission-denied/read-only storage, missing/corrupt retained identity and
   interruption leaving partial identity/trust state. Relaunch offline.
2. Separately interrupt F-FRESH before a complete original is retained and retry
   when its real storage prerequisite is restored. Observe any retained facts.

**Exact expectations:** An established original that cannot be verified produces
explicit unavailable/recovery; no new empty authoritative branch, substituted
identity, permissive trust or plaintext/in-memory fallback. No protected
operation/business effect occurs. A genuinely retained `I0/P0` is never replaced
because delivery was lost or partial metadata remains. For a fresh profile with
no retained original, qualified initial acquisition may subsequently complete;
the earlier failure is never reported as successful original acquisition. No
fixed partial-record format or write order is imposed.

## MOI-07 — Ownership and concurrent callers

**Scope/layer:** Native acquisition/runtime L2/L3/L5.
**Trace:** R2/R4/R6; Q-DI-01/02, REL-04, Q-RES-06.

1. Race two acquisition/start callers for the same F-ORIGINAL branch/profile
   using barriers. Observe genuine original, native host and writer ownership.
2. Dispose/cancel one caller while the other valid owner is active. Repeat with
   two independent synthetic profiles to detect shared-global leakage.

**Exact expectations:** Successful original observations all equal `I0/P0/N0`;
at most one active B1 writer/host. Read-only requests may coalesce or return an
explicit busy/failure state. A losing/cancelled acquisition must not close or
retire another caller's live host, delete its original or undo its trust.
Independent profiles retain their own genuine originals/trust. No unsupported
requirement of exclusive read-only identity handles is inferred.

## MOI-08 — Cancellation before/after retention

**Scope/layer:** Data-only cancellation contract L1; native lifecycle/store L2/L5.
**Trace:** R2/R4/R6; Q-DI-02, REL-04/10.

1. Using owned acquisition resources, cancel before acquisition completes, while
   acquisition/storage is blocked, and after a genuinely retained original but
   before its response. Record the actual durable handoff evidence for each run.
2. Observe response classification and actual release, then retry offline.
   Repeat with an already live borrowed Master context.

**Exact expectations:** Cancellation is never converted into fabricated success.
Before any complete retained handoff there is no claimed complete original or
authority. After genuine retention, retry recovers the same original/pin/name;
cancelled delivery does not regenerate or erase it. Owned transient resources
release; borrowed live Master remains available. Partial/unverifiable state
follows MOI-06. Exact exception class and durable handoff point are U4; neither
allows weakening these assertions or assuming transaction rollback.

## MOI-09 — Actual native close and subsequent reuse

**Scope/layer:** Native SDK/provider/resource L2/L3/L5; installed L4/L6.
**Trace:** R1/R2/R4/R6; Q-DI-02, Q-PERF-06, REL-07.

1. Acquire through an owned isolated native resource, then request its actual
   disposal. If it hosts a test endpoint, attempt a fresh encrypted connection;
   inspect attributed native endpoints/handles/listeners/jobs independently.
2. Repeat close, reacquire from protected storage, and explicitly start again.
   Repeat acquisition/disposal cycles after warm-up, observing retained resources.
3. Dispose an acquisition view that borrows a separately owned active Master.

**Exact expectations:** Close completion corresponds to release of that owned
resource, no fresh session on its closed test host, and no accumulating retained
resources beyond the recorded designed bound. Repeated close is safe. Reopen
recovers `I0/P0/N0` and can serve after explicit permitted start, with no stale
occupancy or duplicate host. Borrowed Master stays available. A close-method
counter, cancelled wrapper job or successful compilation alone is insufficient.
No exact native-handle count or universal close deadline is specified.

## MOI-10 — Human UI lifetime and mobile availability

**Scope/layer:** Protected adapter/real transport L3, application L4, physical L6.
**Trace:** R4/R5/R6/R10; OWN-02, REL-01/03/07, Q-SEC-04, Q-DI-02.

1. Run F-ACTIVE; log out/switch employee A to B, navigate and dispose the UI's
   connection. Observe original identity and the separately owned branch host.
2. On installed desktop close the cashier window. On Android test service
   continuity subject to OS permissions; on physical iPhone/iPad test manual
   lock, background, termination and reopening.

**Exact expectations:** Logout/navigation/desktop UI close preserve authorized
Master `I0/P0` and epoch 7; A's private session/UI data does not become B's.
Android availability reflects actual service state; iOS suspended/terminated
hosting is unavailable. Clients show truthfully disconnected/recovering status
and cannot finalize independently. Reopening recovers only the still-active
original after local checks, reapplying the mobile notice/idle policy. No
unconditional mobile keep-alive or human permission from service identity.

## MOI-11 — Intentional stop, retirement and approved replacement

**Scope/layer:** Durable role/trust L2, real reconnect L3/L5; application L4/L6.
**Trace:** R2/R4/R7/R10; REL-06/07, Q-RES-04/06/07/10, CFG-03/04.

1. From F-ACTIVE perform an authorized intentional stop, then restart/reopen.
   Independently repeat with a durably retired/replaced old Master.
2. Attempt replacement using an ordinary cashier, generic undelegated manager,
   discovered peer or backup alone. Inspect writer/trust/appointment state.
3. Under genuine synthetic delegated authority, complete the approved
   old-writer isolation/new-target workflow with independently acquired `I1/P1`.
   Trust the authorized new identity durably; reconnect clients with fresh local
   employee sessions; reopen the old device offline.

**Exact expectations:** Original identity may remain readable, but stopped/retired
state grants no operational serving/writes and is not silently reversed.
Unauthorized replacement has zero trust/appointment/business delta. Approved
replacement uses its own `I1/P1` and next epoch 8 only after required authority
checks/isolation; no private identity-key cloning or token revival. Old writer
remains retired/isolated. Same display name/address does not transfer trust.
This case verifies the identity prerequisite, not full checkpoint content.

## MOI-12 — Device trust and employee permission remain distinct

**Scope/layer:** Data permission model L1; real P2pKit and protected adapter L3;
application L4 and adversarial L5 variants.
**Trace:** R2/R3/R5/R10; OWN-01/02/03, CFG-03/05, Q-SEC-01/04/06/09.

1. Independently reset stock 10 for every variant. Use trusted `C0`, an unadmitted
   client, a retired client, paired-only C0 with no human login, employee B without
   `stock.adjust`, revoked/expired A, wrong-branch employee, and central-admin
   credentials at the branch boundary. Try a protected stock/order read and
   stock `+1` by direct request, including body-supplied employee A impersonation.
2. For a separate control, use trusted C0 plus active B1 employee A with currently
   activated explicit `stock.adjust`; submit the approved `+1` exactly once.
3. Activate revocation/deny for A, retaining the paired client and Master identity;
   repeat the protected request. Repeat through the protected same-device adapter.

**Exact expectations:** Admission-only and wrong/revoked/scope/permission variants
receive no protected rows and stock stays 10; sales/cash/roles/trust/appointment
remain unchanged. Only policy-defined narrow bootstrap may be available before
login. The authorized independent control has stock 11 and audit actor A, not
the terminal/display profile or supplied impersonation. Activated revocation
rejects despite unchanged `I0/P0` and device trust. Both adapters enforce the
same authority. Offline central policy intent becomes effective only at actual
validated local activation. Exact procedure/error-code wiring is U6.
